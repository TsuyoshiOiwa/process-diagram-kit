package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;
import io.github.tsuyoshioiwa.pdk.geometry.Side;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * 経路が自分自身と重なっているかを分類する (ADR-0012 決定12)。libavoid は連結後の 1 辺を知らないので、VIA の区間を
 * つないだ経路が重なっても nudge で解消されない。「必須点を指定順に通過したか」 ({@link ViaOrderChecker}) とは
 * 別の判定である。許容値を置かず、座標の完全一致で判定する。AUTO の辺には適用しない (ADR-0012 の制約11)。
 *
 * <p>呼び出し側 ({@link ViaRouting}) は、正の長さの重複 ({@link Kind#REVERSAL}、{@link Kind#OVERLAP_SAME}、
 * {@link Kind#OVERLAP_OPPOSITE}) を再探索の対象とし、解消しなければその辺の失敗にする。{@link Kind#POINT_CONTACT}、
 * {@link Kind#CROSSING}、{@link Kind#REVISIT} は警告 ({@code RouteWarning}) にする。
 *
 * <p>分類。
 * <table>
 *   <tr><th>種類</th><th>内容</th><th>正の長さの重複に数えるか</th></tr>
 *   <tr><td>{@link Kind#REVERSAL}</td><td>隣接する区間の逆走。折り返しの位置と共通区間の長さを返す</td><td>数える</td></tr>
 *   <tr><td>{@link Kind#OVERLAP_SAME} / {@link Kind#OVERLAP_OPPOSITE}</td>
 *       <td>離れた区間の部分・完全重複。区間番号、同方向・逆方向、重複範囲</td><td>数える</td></tr>
 *   <tr><td>{@link Kind#POINT_CONTACT}</td><td>離れた区間が 1 点で触れる</td><td>別集計</td></tr>
 *   <tr><td>{@link Kind#CROSSING}</td><td>自己交差 (少なくとも片方の内部で交わる。直交する区間どうしのほか、斜線を含む組)</td><td>別集計</td></tr>
 *   <tr><td>{@link Kind#REVISIT}</td><td>同じ頂点をもう一度訪れる</td><td>別集計</td></tr>
 *   <tr><td>{@link Kind#FORWARD_SPLIT}</td><td>同一直線の順方向への分割 (無駄な頂点)</td><td>数えない</td></tr>
 *   <tr><td>{@link Kind#DUPLICATE_VERTEX}</td><td>重複頂点 (長さ 0 の区間)</td><td>数えない</td></tr>
 * </table>
 *
 * <p>区間の向きは座標の完全一致で分ける (09b-1)。X・Y ともに両端が等しい区間は長さ 0、どちらか一方だけが
 * 等しい区間は厳密な水平・垂直、両方とも変わる区間は斜線である ({@link Polyline#isOrthogonal()} は 1e-6 の
 * 許容値で斜線を直交とみなすが、ここでは使わない)。水平・垂直どうしは動く座標の閉区間で判定する。
 * 斜線を含む組は元の端点で判定する。共線なら重なりの両端を求めて線分上の実際の長さを返し、非共線なら
 * 正の長さの重複に数えない (隣接する区間は通常の折れ、離れた区間は点接触か自己交差)。
 *
 * <p>共線性・交差の判定に許容値は置かない。外積は元の座標そのものを正確に ({@link java.math.BigDecimal})
 * で計算し、符号だけを使う。差分や積を double で計算すると、共線な点列が丸めで非共線に、またその逆に
 * なることがあるためである。交点の座標は記録用の表示値で、分類には使わない。
 *
 * <p>所見の位置は {@link Finding} に座標と頂点の添字で持たせる。呼び出し側 ({@link ViaRouting}) は表示文字列を
 * 照合・解析せず、添字と区間の開始位置から元の区間と必須点を特定する (12a R2)。頂点の一致は座標の完全一致
 * ({@code ==} なので ±0.0 は同じ) で決め、許容値は置かない。
 */
final class SelfOverlapAnalyzer {

    private SelfOverlapAnalyzer() {
    }

    enum Kind {
        REVERSAL, OVERLAP_SAME, OVERLAP_OPPOSITE, POINT_CONTACT, CROSSING, REVISIT, FORWARD_SPLIT, DUPLICATE_VERTEX
    }

    /** 区間の向き (09b-1)。長さ 0 の区間は {@link #analyze} の最初に除かれる。 */
    private enum Orientation {
        /** Y が両端で等しい。 */
        HORIZONTAL,
        /** X が両端で等しい。 */
        VERTICAL,
        /** X・Y ともに両端で変わる。直交許容値内の微小な傾きも含む。 */
        DIAGONAL
    }

    /**
     * 1 つの所見。
     *
     * @param kind        種類
     * @param segmentA    区間番号 (小さい方)。頂点の所見は始点の側
     * @param segmentB    区間番号 (大きい方)。頂点だけの所見は −1
     * @param length      重複の長さ (正の長さの重複だけ)。それ以外は 0
     * @param position    折り返しの位置、接触点、交点、再訪点。重複は範囲の文字列。表示用
     * @param point       所見の位置の座標。接触点・交点・折り返し点・再訪点・重複頂点。離れた区間の重複
     *                    ({@link Kind#OVERLAP_SAME}、{@link Kind#OVERLAP_OPPOSITE}) と、交点を表示できない自己交差は null
     * @param vertices    所見の位置にある頂点の添字 (連結後の点列。昇順、重複なし)。接触点・交点はそれと一致する両区間の端点、
     *                    折り返しは折り返し頂点、重複は重複範囲 (閉区間) の中にある両区間の端点、再訪は再訪頂点、
     *                    重複頂点はその両端。なければ空
     * @param firstVisit  再訪で、初めて訪れた頂点の添字。それ以外は −1
     */
    record Finding(Kind kind, int segmentA, int segmentB, double length, String position, Point point,
            List<Integer> vertices, int firstVisit) {

        Finding {
            vertices = List.copyOf(vertices);
        }

        boolean positiveOverlap() {
            return kind == Kind.REVERSAL || kind == Kind.OVERLAP_SAME || kind == Kind.OVERLAP_OPPOSITE;
        }
    }

    /**
     * @param findings 所見。区間番号の順
     * @param bends    折れ数 (進行方向が変わった頂点。長さ 0 の区間は読み飛ばす)
     */
    record Report(List<Finding> findings, int bends) {

        /** 正の長さの重複 (逆走・離れた重複) の件数。 */
        int overlaps() {
            return (int) findings.stream().filter(Finding::positiveOverlap).count();
        }

        /** 正の長さの重複の長さの合計 (組ごと。同じ区間が複数の組で数えられるときは重複して加算する)。 */
        double overlappedLength() {
            return findings.stream().filter(Finding::positiveOverlap).mapToDouble(Finding::length).sum();
        }

        int count(Kind kind) {
            return (int) findings.stream().filter(f -> f.kind() == kind).count();
        }

        /** 正の長さの重複がないか。 */
        boolean clean() {
            return overlaps() == 0;
        }

        /** 記録用の概要。 */
        String summary() {
            return "overlaps=" + overlaps() + " (len " + overlappedLength() + ") pointContacts=" + count(Kind.POINT_CONTACT)
                    + " crossings=" + count(Kind.CROSSING) + " revisits=" + count(Kind.REVISIT)
                    + " forwardSplits=" + count(Kind.FORWARD_SPLIT) + " duplicateVertices=" + count(Kind.DUPLICATE_VERTEX)
                    + " bends=" + bends;
        }
    }

    static Report analyze(Polyline route) {
        Objects.requireNonNull(route, "route");
        List<Segment> all = route.segments();
        List<Point> points = route.points();
        List<Finding> findings = new ArrayList<>();

        // 重複頂点 (長さ 0 の区間) は重複に数えない。組の判定からは除く (間にあるものは透過する)
        List<Integer> effective = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            Segment segment = all.get(i);
            if (same(segment.from(), segment.to())) {
                findings.add(new Finding(Kind.DUPLICATE_VERTEX, i, -1, 0, segment.from().toString(), segment.from(),
                        List.of(i, i + 1), -1));
            } else {
                effective.add(i);
            }
        }

        // 同じ頂点の再訪。隣接する頂点 (同じ位置の連続) は再訪としない。初回の頂点を添字で持つ。
        // キーは符号付きゼロを正規化した座標 (-0.0 + 0.0 = +0.0)。Point の等価は Double.equals なので、
        // 正規化しないと (0,0) と (-0.0,0) が別の頂点になる (09b-2)
        Map<Point, Integer> firstSeen = new HashMap<>();
        for (int v = 0; v < points.size(); v++) {
            Point point = points.get(v);
            Point key = new Point(point.x() + 0.0, point.y() + 0.0);
            boolean adjacentDuplicate = v > 0 && same(points.get(v - 1), point);
            Integer first = firstSeen.putIfAbsent(key, v);
            if (first != null && !adjacentDuplicate) {
                findings.add(new Finding(Kind.REVISIT, Math.max(0, v - 1), -1, 0, point.toString(), point, List.of(v), first));
            }
        }

        int bends = 0;
        for (int e = 1; e < effective.size(); e++) {
            Segment before = all.get(effective.get(e - 1));
            Segment after = all.get(effective.get(e));
            if (direction(before) != direction(after)) {
                bends++;
            }
        }

        for (int a = 0; a < effective.size(); a++) {
            for (int b = a + 1; b < effective.size(); b++) {
                int i = effective.get(a);
                int j = effective.get(b);
                boolean adjacent = b == a + 1;
                findings.addAll(compare(all.get(i), all.get(j), i, j, adjacent));
            }
        }
        // 区間番号の順。頂点だけの所見 (segmentB が負) は同じ区間番号の組のあとに置く
        findings.sort((x, y) -> x.segmentA() != y.segmentA() ? Integer.compare(x.segmentA(), y.segmentA())
                : Integer.compare(key(x.segmentB()), key(y.segmentB())));
        return new Report(List.copyOf(findings), bends);
    }

    private static int key(int segmentB) {
        return segmentB < 0 ? Integer.MAX_VALUE : segmentB;
    }

    /**
     * 区間 {@code i} と {@code j} (i < j) の関係。隣接する区間の共通頂点だけは所見にしない。
     * 水平・垂直どうしは動く座標の閉区間で、斜線を含む組は元の端点で判定する (09b-1)。
     */
    private static List<Finding> compare(Segment s, Segment t, int i, int j, boolean adjacent) {
        Orientation sOrientation = orientation(s);
        Orientation tOrientation = orientation(t);
        if (sOrientation == Orientation.DIAGONAL || tOrientation == Orientation.DIAGONAL) {
            return compareOnEndpoints(s, t, i, j, adjacent);
        }
        if (sOrientation != tOrientation) {
            Point meeting = perpendicularMeeting(s, t, sOrientation == Orientation.HORIZONTAL);
            if (meeting == null || adjacent) {
                return List.of(); // 交わらない。隣接する直交は通常の折れ
            }
            boolean interior = inside(s, meeting) || inside(t, meeting);
            return List.of(new Finding(interior ? Kind.CROSSING : Kind.POINT_CONTACT, i, j, 0, meeting.toString(), meeting,
                    verticesAt(s, t, i, j, meeting), -1));
        }
        // 同じ向き (水平どうし、または垂直どうし)
        if (sOrientation == Orientation.HORIZONTAL) {
            if (s.from().y() != t.from().y()) {
                return List.of();
            }
            return collinear(s, t, i, j, adjacent, true);
        }
        if (s.from().x() != t.from().x()) {
            return List.of();
        }
        return collinear(s, t, i, j, adjacent, false);
    }

    /** 区間の向き。両端の座標の完全一致で決める。長さ 0 の区間は VERTICAL になるが、組の判定には入らない。 */
    private static Orientation orientation(Segment segment) {
        if (segment.from().x() == segment.to().x()) {
            return Orientation.VERTICAL;
        }
        return segment.from().y() == segment.to().y() ? Orientation.HORIZONTAL : Orientation.DIAGONAL;
    }

    /**
     * 斜線を含む組。共線なら重なりの両端を求めて線分上の長さを返す。非共線なら正の長さの重複に数えず、
     * 隣接する区間は何も所見にせず、離れた区間は端点の共有を点接触、内部での交わりを自己交差にする。
     */
    private static List<Finding> compareOnEndpoints(Segment s, Segment t, int i, int j, boolean adjacent) {
        if (collinearExactly(s, t)) {
            return overlapOnLine(s, t, i, j, adjacent);
        }
        if (adjacent) {
            return List.of(); // 共通頂点だけで接する。通常の折れ
        }
        Point shared = sharedEndpoint(s, t);
        if (shared != null) {
            return List.of(new Finding(Kind.POINT_CONTACT, i, j, 0, shared.toString(), shared, verticesAt(s, t, i, j, shared), -1));
        }
        if (intersectExactly(s, t)) {
            // 端点を共有しないで交わるので、交点は少なくとも片方の内部にある。片方の端点がもう片方の内部にあれば、
            // 交点はその頂点 (座標は元のまま)。そうでなければ交点は表示用の計算値で、頂点ではない
            Point atVertex = endpointInInterior(s, t);
            Point crossing = atVertex != null ? atVertex : intersection(s, t);
            return List.of(new Finding(Kind.CROSSING, i, j, 0,
                    crossing != null ? crossing.toString() : "区間 " + s + " と " + t, crossing,
                    atVertex != null ? verticesAt(s, t, i, j, atVertex) : List.of(), -1));
        }
        return List.of();
    }

    /** 片方の端点がもう片方の内部にあるとき、その端点。なければ null (両方は共有端点として先に扱われる)。 */
    private static Point endpointInInterior(Segment s, Segment t) {
        if (onInterior(t.from(), s)) {
            return t.from();
        }
        if (onInterior(t.to(), s)) {
            return t.to();
        }
        if (onInterior(s.from(), t)) {
            return s.from();
        }
        if (onInterior(s.to(), t)) {
            return s.to();
        }
        return null;
    }

    /** {@code point} が区間の内部 (両端は除く) にあるか。同一直線上にあることは正確な外積で判定し、許容値は置かない。 */
    private static boolean onInterior(Point point, Segment segment) {
        return !same(point, segment.from()) && !same(point, segment.to())
                && orientationSign(segment.from(), segment.to(), point) == 0
                && Math.min(segment.from().x(), segment.to().x()) <= point.x()
                && point.x() <= Math.max(segment.from().x(), segment.to().x())
                && Math.min(segment.from().y(), segment.to().y()) <= point.y()
                && point.y() <= Math.max(segment.from().y(), segment.to().y());
    }

    /**
     * 区間 {@code i} (頂点 i, i+1) と区間 {@code j} (頂点 j, j+1) の端点のうち {@code point} と同じ座標の頂点の添字。
     * 昇順、重複なし。隣接する区間の共有頂点は 1 つに数える。
     */
    private static List<Integer> verticesAt(Segment s, Segment t, int i, int j, Point point) {
        Set<Integer> vertices = new TreeSet<>();
        if (same(s.from(), point)) {
            vertices.add(i);
        }
        if (same(s.to(), point)) {
            vertices.add(i + 1);
        }
        if (same(t.from(), point)) {
            vertices.add(j);
        }
        if (same(t.to(), point)) {
            vertices.add(j + 1);
        }
        return List.copyOf(vertices);
    }

    /**
     * 同一直線上の区間 {@code i} と区間 {@code j} の端点のうち、{@code xAxis} なら X、そうでなければ Y の座標が重複範囲
     * {@code [lo, hi]} (閉区間) にある頂点の添字。昇順、重複なし。共線なので座標が等しければ同じ点。
     */
    private static List<Integer> verticesInRange(Segment s, Segment t, int i, int j, double lo, double hi, boolean xAxis) {
        Set<Integer> vertices = new TreeSet<>();
        if (inRange(project(s.from(), xAxis), lo, hi)) {
            vertices.add(i);
        }
        if (inRange(project(s.to(), xAxis), lo, hi)) {
            vertices.add(i + 1);
        }
        if (inRange(project(t.from(), xAxis), lo, hi)) {
            vertices.add(j);
        }
        if (inRange(project(t.to(), xAxis), lo, hi)) {
            vertices.add(j + 1);
        }
        return List.copyOf(vertices);
    }

    private static boolean inRange(double coordinate, double lo, double hi) {
        return lo <= coordinate && coordinate <= hi;
    }

    /**
     * 同一直線上の 2 区間 (斜線を含む)。{@code s} の変化が大きい軸に射影して重なりを求める。非退化な直線上では
     * この射影は単調なので、重なりの両端は元の頂点のいずれかになり、長さはその 2 点間の距離である。
     */
    private static List<Finding> overlapOnLine(Segment s, Segment t, int i, int j, boolean adjacent) {
        boolean xAxis = Math.abs(s.to().x() - s.from().x()) >= Math.abs(s.to().y() - s.from().y());
        double sFrom = project(s.from(), xAxis);
        double sTo = project(s.to(), xAxis);
        double tFrom = project(t.from(), xAxis);
        double tTo = project(t.to(), xAxis);
        double sLo = Math.min(sFrom, sTo);
        double sHi = Math.max(sFrom, sTo);
        double tLo = Math.min(tFrom, tTo);
        double tHi = Math.max(tFrom, tTo);
        double lo = Math.max(sLo, tLo);
        double hi = Math.min(sHi, tHi);
        boolean sameDirection = (sTo > sFrom) == (tTo > tFrom);
        if (hi > lo) {
            Point start = endpointAt(s, t, lo, xAxis);
            Point end = endpointAt(s, t, hi, xAxis);
            double length = Math.hypot(end.x() - start.x(), end.y() - start.y());
            String range = start + " → " + end;
            List<Integer> vertices = verticesInRange(s, t, i, j, lo, hi, xAxis);
            if (adjacent && !sameDirection) {
                return List.of(new Finding(Kind.REVERSAL, i, j, length, "折り返し " + s.to() + " 共通 " + range, s.to(), vertices, -1));
            }
            boolean full = hi - lo == sHi - sLo || hi - lo == tHi - tLo;
            return List.of(new Finding(sameDirection ? Kind.OVERLAP_SAME : Kind.OVERLAP_OPPOSITE, i, j, length,
                    (sameDirection ? "同方向 " : "逆方向 ") + range + (full ? " (完全)" : ""), null, vertices, -1));
        }
        if (hi == lo) {
            Point touch = endpointAt(s, t, lo, xAxis);
            List<Integer> vertices = verticesAt(s, t, i, j, touch);
            if (adjacent && sameDirection) {
                return List.of(new Finding(Kind.FORWARD_SPLIT, i, j, 0, touch.toString(), touch, vertices, -1));
            }
            return List.of(new Finding(Kind.POINT_CONTACT, i, j, 0, touch.toString(), touch, vertices, -1));
        }
        return List.of();
    }

    private static double project(Point point, boolean xAxis) {
        return xAxis ? point.x() : point.y();
    }

    /** 射影座標が {@code coordinate} に等しい、{@code s} または {@code t} の端点。共線なので一致する端点は同じ点。 */
    private static Point endpointAt(Segment s, Segment t, double coordinate, boolean xAxis) {
        if (project(s.from(), xAxis) == coordinate) {
            return s.from();
        }
        if (project(s.to(), xAxis) == coordinate) {
            return s.to();
        }
        if (project(t.from(), xAxis) == coordinate) {
            return t.from();
        }
        return t.to();
    }

    /**
     * 2 区間が同一直線上にあるか。片方の両端がもう片方の直線上にあることで判定する。外積は元の座標を
     * 正確に計算する (許容値なし)。
     */
    private static boolean collinearExactly(Segment s, Segment t) {
        return orientationSign(s.from(), s.to(), t.from()) == 0 && orientationSign(s.from(), s.to(), t.to()) == 0;
    }

    /** 2 区間が (端点を含めて) 交わるか。非共線の組に使う。符号は正確な外積で、許容値なし。 */
    private static boolean intersectExactly(Segment s, Segment t) {
        int a = orientationSign(s.from(), s.to(), t.from());
        int b = orientationSign(s.from(), s.to(), t.to());
        int c = orientationSign(t.from(), t.to(), s.from());
        int d = orientationSign(t.from(), t.to(), s.to());
        return a != b && c != d; // 片方の両端がもう片方の直線をまたぐ (端点が直線上にある場合を含む)
    }

    /**
     * {@code p} から見て {@code q} と {@code r} の向き。(q − p) × (r − p) の符号。負 (右回り)、0 (同一直線)、
     * 正 (左回り)。座標をそのまま {@link java.math.BigDecimal} に展開して計算するので、差分・積・差の丸めが
     * 符号を変えることがない。
     */
    static int orientationSign(Point p, Point q, Point r) {
        BigDecimal px = new BigDecimal(p.x());
        BigDecimal py = new BigDecimal(p.y());
        BigDecimal qx = new BigDecimal(q.x());
        BigDecimal qy = new BigDecimal(q.y());
        BigDecimal rx = new BigDecimal(r.x());
        BigDecimal ry = new BigDecimal(r.y());
        return qx.subtract(px).multiply(ry.subtract(py)).subtract(qy.subtract(py).multiply(rx.subtract(px))).signum();
    }

    /** 2 区間が共有する端点 (座標の完全一致)。なければ空 (null)。 */
    private static Point sharedEndpoint(Segment s, Segment t) {
        if (same(s.from(), t.from()) || same(s.from(), t.to())) {
            return s.from();
        }
        if (same(s.to(), t.from()) || same(s.to(), t.to())) {
            return s.to();
        }
        return null;
    }

    /**
     * 交わる 2 区間の交点 (記録用の表示値)。分類には使わない。平行に近い組で分母が 0 に丸まる場合は座標を
     * 表示できないので null を返し、呼び出し側は組だけを示す。
     */
    private static Point intersection(Segment s, Segment t) {
        double sx = s.to().x() - s.from().x();
        double sy = s.to().y() - s.from().y();
        double tx = t.to().x() - t.from().x();
        double ty = t.to().y() - t.from().y();
        double denominator = sx * ty - sy * tx;
        if (denominator != 0) {
            double u = ((t.from().x() - s.from().x()) * ty - (t.from().y() - s.from().y()) * tx) / denominator;
            double x = s.from().x() + u * sx;
            double y = s.from().y() + u * sy;
            if (Double.isFinite(x) && Double.isFinite(y)) {
                return new Point(x, y);
            }
        }
        return null;
    }

    /**
     * 同一直線上の 2 区間 (水平・垂直どうし)。{@code horizontal} なら X、そうでなければ Y の閉区間が重なるか。
     * 斜線を含む組は {@link #overlapOnLine} を使う。
     */
    private static List<Finding> collinear(Segment s, Segment t, int i, int j, boolean adjacent, boolean horizontal) {
        double sLo = horizontal ? Math.min(s.from().x(), s.to().x()) : Math.min(s.from().y(), s.to().y());
        double sHi = horizontal ? Math.max(s.from().x(), s.to().x()) : Math.max(s.from().y(), s.to().y());
        double tLo = horizontal ? Math.min(t.from().x(), t.to().x()) : Math.min(t.from().y(), t.to().y());
        double tHi = horizontal ? Math.max(t.from().x(), t.to().x()) : Math.max(t.from().y(), t.to().y());
        double lo = Math.max(sLo, tLo);
        double hi = Math.min(sHi, tHi);
        boolean sameDirection = direction(s) == direction(t);
        String axis = horizontal ? "x" : "y";
        String line = horizontal ? "y=" + s.from().y() : "x=" + s.from().x();
        if (hi - lo > 0) {
            String range = line + " " + axis + "∈[" + lo + ", " + hi + "]";
            List<Integer> vertices = verticesInRange(s, t, i, j, lo, hi, horizontal);
            if (adjacent && !sameDirection) {
                return List.of(new Finding(Kind.REVERSAL, i, j, hi - lo, "折り返し " + s.to() + " 共通 " + range, s.to(), vertices, -1));
            }
            return List.of(new Finding(sameDirection ? Kind.OVERLAP_SAME : Kind.OVERLAP_OPPOSITE, i, j, hi - lo,
                    (sameDirection ? "同方向 " : "逆方向 ") + range
                            + (hi - lo == sHi - sLo || hi - lo == tHi - tLo ? " (完全)" : ""), null, vertices, -1));
        }
        if (hi == lo) {
            // 1 点で触れる。隣接する順方向の分割は無駄な頂点、それ以外は点接触
            Point touch = horizontal ? new Point(lo, s.from().y()) : new Point(s.from().x(), lo);
            List<Integer> vertices = verticesAt(s, t, i, j, touch);
            if (adjacent && sameDirection) {
                return List.of(new Finding(Kind.FORWARD_SPLIT, i, j, 0, touch.toString(), touch, vertices, -1));
            }
            return List.of(new Finding(Kind.POINT_CONTACT, i, j, 0, touch.toString(), touch, vertices, -1));
        }
        return List.of();
    }

    /** 垂直な区間と水平な区間の交点。交わらなければ空。{@code sHorizontal} は {@code s} が水平か。 */
    private static Point perpendicularMeeting(Segment s, Segment t, boolean sHorizontal) {
        Segment h = sHorizontal ? s : t;
        Segment v = sHorizontal ? t : s;
        double x = v.from().x();
        double y = h.from().y();
        if (x < Math.min(h.from().x(), h.to().x()) || x > Math.max(h.from().x(), h.to().x())
                || y < Math.min(v.from().y(), v.to().y()) || y > Math.max(v.from().y(), v.to().y())) {
            return null;
        }
        return new Point(x, y);
    }

    /** {@code point} が区間の内部にあるか (端点ではない)。 */
    private static boolean inside(Segment segment, Point point) {
        return !same(point, segment.from()) && !same(point, segment.to());
    }

    private static Side direction(Segment segment) {
        return facing(segment.from(), segment.to());
    }

    /** {@code from} から見て {@code to} がある方向。成分の大きい軸。等しければ水平を優先。 */
    private static Side facing(Point from, Point to) {
        double dx = to.x() - from.x();
        double dy = to.y() - from.y();
        if (Math.abs(dx) >= Math.abs(dy)) {
            return dx > 0 ? Side.EAST : Side.WEST;
        }
        return dy > 0 ? Side.SOUTH : Side.NORTH;
    }

    private static boolean same(Point a, Point b) {
        return a.x() == b.x() && a.y() == b.y();
    }
}
