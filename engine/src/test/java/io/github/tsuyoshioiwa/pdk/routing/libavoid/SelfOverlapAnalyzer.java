package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 経路が自分自身と重なっているかを分類する (計画 09a-6)。libavoid は連結後の 1 辺を知らないので、VIA の区間を
 * つないだ経路が重なっても nudge で解消されない。「必須点を指定順に通過したか」 ({@link ViaOrderChecker}) とは
 * 別の判定である。許容値を置かず、座標の完全一致で判定する。試験用。
 *
 * <p>分類。
 * <table>
 *   <tr><th>種類</th><th>内容</th><th>正の長さの重複に数えるか</th></tr>
 *   <tr><td>{@link Kind#REVERSAL}</td><td>隣接する区間の逆走。折り返しの位置と共通区間の長さを返す</td><td>数える</td></tr>
 *   <tr><td>{@link Kind#OVERLAP_SAME} / {@link Kind#OVERLAP_OPPOSITE}</td>
 *       <td>離れた区間の部分・完全重複。区間番号、同方向・逆方向、重複範囲</td><td>数える</td></tr>
 *   <tr><td>{@link Kind#POINT_CONTACT}</td><td>離れた区間が 1 点で触れる</td><td>別集計</td></tr>
 *   <tr><td>{@link Kind#CROSSING}</td><td>直交する自己交差 (少なくとも片方の内部で交わる)</td><td>別集計</td></tr>
 *   <tr><td>{@link Kind#REVISIT}</td><td>同じ頂点をもう一度訪れる</td><td>別集計</td></tr>
 *   <tr><td>{@link Kind#FORWARD_SPLIT}</td><td>同一直線の順方向への分割 (無駄な頂点)</td><td>数えない</td></tr>
 *   <tr><td>{@link Kind#DUPLICATE_VERTEX}</td><td>重複頂点 (長さ 0 の区間)</td><td>数えない</td></tr>
 * </table>
 *
 * <p>水平・垂直の経路を前提とする。斜線は扱わない (外積による交差判定は置かない)。
 */
final class SelfOverlapAnalyzer {

    private SelfOverlapAnalyzer() {
    }

    enum Kind {
        REVERSAL, OVERLAP_SAME, OVERLAP_OPPOSITE, POINT_CONTACT, CROSSING, REVISIT, FORWARD_SPLIT, DUPLICATE_VERTEX
    }

    /**
     * 1 つの所見。
     *
     * @param kind       種類
     * @param segmentA   区間番号 (小さい方)。頂点の所見は始点の側
     * @param segmentB   区間番号 (大きい方)。頂点だけの所見は −1
     * @param length     重複の長さ (正の長さの重複だけ)。それ以外は 0
     * @param position   折り返しの位置、接触点、交点、再訪点。重複は範囲の文字列
     */
    record Finding(Kind kind, int segmentA, int segmentB, double length, String position) {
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
                findings.add(new Finding(Kind.DUPLICATE_VERTEX, i, -1, 0, segment.from().toString()));
            } else {
                effective.add(i);
            }
        }

        // 同じ頂点の再訪。隣接する頂点 (同じ位置の連続) は再訪としない
        Set<String> seen = new HashSet<>();
        for (int v = 0; v < points.size(); v++) {
            Point point = points.get(v);
            String key = point.x() + "," + point.y();
            boolean adjacentDuplicate = v > 0 && same(points.get(v - 1), point);
            if (!seen.add(key) && !adjacentDuplicate) {
                findings.add(new Finding(Kind.REVISIT, Math.max(0, v - 1), -1, 0, point.toString()));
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

    /** 区間 {@code i} と {@code j} (i < j) の関係。隣接する区間の共通頂点だけは所見にしない。 */
    private static List<Finding> compare(Segment s, Segment t, int i, int j, boolean adjacent) {
        boolean sHorizontal = s.from().y() == s.to().y();
        boolean tHorizontal = t.from().y() == t.to().y();
        if (sHorizontal != tHorizontal) {
            Point meeting = perpendicularMeeting(s, t, sHorizontal);
            if (meeting == null || adjacent) {
                return List.of(); // 交わらない。隣接する直交は通常の折れ
            }
            boolean interior = inside(s, meeting) || inside(t, meeting);
            return List.of(new Finding(interior ? Kind.CROSSING : Kind.POINT_CONTACT, i, j, 0, meeting.toString()));
        }
        // 同じ向き (水平どうし、または垂直どうし)
        if (sHorizontal) {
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

    /** 同一直線上の 2 区間。{@code horizontal} なら X、そうでなければ Y の閉区間が重なるか。 */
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
            if (adjacent && !sameDirection) {
                return List.of(new Finding(Kind.REVERSAL, i, j, hi - lo, "折り返し " + s.to() + " 共通 " + range));
            }
            return List.of(new Finding(sameDirection ? Kind.OVERLAP_SAME : Kind.OVERLAP_OPPOSITE, i, j, hi - lo,
                    (sameDirection ? "同方向 " : "逆方向 ") + range
                            + (hi - lo == sHi - sLo || hi - lo == tHi - tLo ? " (完全)" : "")));
        }
        if (hi == lo) {
            // 1 点で触れる。隣接する順方向の分割は無駄な頂点、それ以外は点接触
            Point touch = horizontal ? new Point(lo, s.from().y()) : new Point(s.from().x(), lo);
            if (adjacent && sameDirection) {
                return List.of(new Finding(Kind.FORWARD_SPLIT, i, j, 0, touch.toString()));
            }
            return List.of(new Finding(Kind.POINT_CONTACT, i, j, 0, touch.toString()));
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

    private static io.github.tsuyoshioiwa.pdk.geometry.Side direction(Segment segment) {
        return ViaCandidateA.facing(segment.from(), segment.to());
    }

    private static boolean same(Point a, Point b) {
        return a.x() == b.x() && a.y() == b.y();
    }
}
