package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * 経路が必須通過点を指定順に通ったかを判定する (ADR-0012 決定10)。点の集合の一致では判定せず、経路の始点から
 * 終点へ前進しながら、各指定点が経路上のどの位置にあるかで照合する。連結後の VIA の経路 (元の辺・元の図形での
 * 再検証のあと) に使い、通過しなければその辺の {@code UNSATISFIABLE_CONSTRAINT} にする。
 *
 * <p>規則。
 * <ul>
 *   <li>指定点 i は、指定点 i−1 より「後」にある経路上の点でなければならない。逆順は失敗になる。</li>
 *   <li><b>位置は元の線分番号と線分上の進行位置で比べる。</b> 進行位置は、水平・垂直の区間では動く座標そのもの
 *       (進行方向に増えるよう符号を揃えたもの)、斜線では始点からの距離である。始点からの道のり
 *       ({@code arcPosition}) は報告にだけ使い、前後の判定には使わない。道のりは加算の丸めで別の通過が同じ値に
 *       なり、短い区間が長さ 0 に見えることがある (1e16 付近)。</li>
 *   <li>指定点は返却点列の頂点 (明示されている) か、区間の途中 (線分の内部) のどちらでもよい。頂点は元の点との
 *       完全一致で決める。減算後の内積やパラメータ t が 0 や 1 に丸まることだけでは端点とみなさない (C01)。</li>
 *   <li>線分上にあるかは、外積が正確に 0 で、かつ X・Y ともに両端の閉区間内にあることで判定する。区間の端は
 *       閉じた区間に含め、端の外は 1 ULP でも未通過にする。</li>
 *   <li>隣接する区間の共通頂点は一度だけ数える。頂点は前の区間の終点として数え、次の区間の始点では数え直さない。</li>
 *   <li>同一の線分を複数回通る経路では、同じ線分上の指定点でも通過ごとに別の位置として数える。</li>
 *   <li>長さ 0 の区間は通過とみなさない (前進がない)。長さは両端の座標の一致で判定する。長さ 0 でない区間が
 *       一つもない経路はすべて未通過。</li>
 *   <li>一致は座標の完全一致で判定し、許容値を置かない。端点補正の 1e-6 を必須点に自動適用しない。
 *       {@link Polyline#ORTHOGONAL_TOLERANCE} 内の微小な傾きも斜線として扱い、理想の水平・垂直線上の点を
 *       線上へ投影しない。一致しなかった指定点には、経路までの最短距離 (生の値) を添える。</li>
 *   <li><b>符号付きゼロ (−0.0 と +0.0) は同じ座標として扱う</b> (09b-2)。座標の一致、同じ線分上の前後
 *       (進行位置が数値として等しければ同じ位置)、挿入時の並べ替え、{@link SelfOverlapAnalyzer} の再訪判定で
 *       意味を揃える。{@link Double#compare} は −0.0 と +0.0 を順序づけるので前後の判定には使わない。
 *       点の値そのもの (元の点列、利用者の指定値) は書き換えない。正の微小な移動は 0 とみなさない。</li>
 * </ul>
 *
 * <p>配線エンジンに依存しない判定で、{@code RouteConstraints} (接続方向・出口規則・禁止領域) と併用する。
 */
final class ViaOrderChecker {

    private ViaOrderChecker() {
    }

    /** 指定点と経路の関係。 */
    enum HitKind {
        /** 返却点列の頂点として明示されている (区間の端点と一致)。 */
        VERTEX,
        /** 区間の内部を通っている (点列には現れない)。 */
        MID_SEGMENT,
        /** 経路上にない (前進した位置にも見つからない)。{@code deviation} に最短距離を出す。 */
        NOT_FOUND
    }

    /**
     * 指定点 1 個の照合結果。
     *
     * @param index         何番目の指定点か
     * @param via           指定点の座標
     * @param kind          関係
     * @param segmentIndex  通っている元の区間の番号。未通過なら −1
     * @param along         元の区間上の進行位置。水平・垂直の区間では動く座標そのもの (進行方向に増えるよう符号を
     *                      揃える)。斜線では始点からの距離。同じ区間上の通過はこの値で前後を比べる。未通過なら NaN
     * @param arcPosition   始点からの道のり (px)。報告用。未通過なら NaN
     * @param deviation     経路までの最短距離 (生の値。一致していれば 0)
     */
    record ViaHit(int index, Point via, HitKind kind, int segmentIndex, double along, double arcPosition, double deviation) {
    }

    /**
     * 判定結果。
     *
     * @param passed   すべての指定点が順序どおり通過したら true
     * @param hits     指定点ごとの照合。入力順
     * @param samePass 連続する同一地点を「同じ通過」で済ませる規則で判定したか (下記)
     */
    record Verdict(boolean passed, List<ViaHit> hits, boolean samePass) {

        /** 未通過の指定点の番号。 */
        List<Integer> missing() {
            List<Integer> missing = new ArrayList<>();
            for (ViaHit hit : hits) {
                if (hit.kind() == HitKind.NOT_FOUND) {
                    missing.add(hit.index());
                }
            }
            return missing;
        }

        /** 頂点として明示されている指定点の番号。 */
        List<Integer> explicitVertices() {
            List<Integer> vertices = new ArrayList<>();
            for (ViaHit hit : hits) {
                if (hit.kind() == HitKind.VERTEX) {
                    vertices.add(hit.index());
                }
            }
            return vertices;
        }

        /** 線分の内部で通っている指定点の番号。 */
        List<Integer> midSegment() {
            List<Integer> mid = new ArrayList<>();
            for (ViaHit hit : hits) {
                if (hit.kind() == HitKind.MID_SEGMENT) {
                    mid.add(hit.index());
                }
            }
            return mid;
        }
    }

    /** 既定の規則。連続する同一地点も、それぞれ前進を伴う別の通過を要求する。 */
    static Verdict check(Polyline route, List<Point> vias) {
        return check(route, vias, false);
    }

    /**
     * @param route    返却された経路 (補正していない点列)
     * @param vias     指定順の必須通過点
     * @param samePass 連続する同一地点を 1 回の通過で済ませる規則で判定するか。既定は false
     */
    static Verdict check(Polyline route, List<Point> vias, boolean samePass) {
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(vias, "vias");
        List<Segment> segments = route.segments();
        double[] cum = cumulativeDistances(segments);

        List<ViaHit> hits = new ArrayList<>(vias.size());
        // 直前の通過位置。最初の指定点は始点でもよいので、始点より前から始める
        int cursorSegment = -1;
        double cursorAlong = 0;
        for (int v = 0; v < vias.size(); v++) {
            Point via = vias.get(v);
            ViaHit hit = find(segments, cum, via, v, cursorSegment, cursorAlong, samePass);
            hits.add(hit);
            if (hit.kind() == HitKind.NOT_FOUND) {
                // 残りは照合せず未通過にする (順序が崩れたことを隠さない)。最短距離だけ出す
                for (int rest = v + 1; rest < vias.size(); rest++) {
                    Point restVia = vias.get(rest);
                    hits.add(new ViaHit(rest, restVia, HitKind.NOT_FOUND, -1, Double.NaN, Double.NaN,
                            nearestDistance(segments, restVia)));
                }
                break;
            }
            cursorSegment = hit.segmentIndex();
            cursorAlong = hit.along();
        }
        boolean passed = hits.size() == vias.size() && hits.stream().noneMatch(h -> h.kind() == HitKind.NOT_FOUND);
        return new Verdict(passed, List.copyOf(hits), samePass);
    }

    /** 頂点ごとの道のり。{@code cum[i]} は頂点 i の位置。報告にだけ使う (前後の判定には使わない)。 */
    private static double[] cumulativeDistances(List<Segment> segments) {
        double[] cum = new double[segments.size() + 1];
        for (int i = 0; i < segments.size(); i++) {
            cum[i + 1] = cum[i] + travel(segments.get(i));
        }
        return cum;
    }

    /** {@code cursor} より後 ({@code samePass} なら以降) の最初の通過位置を探す。 */
    private static ViaHit find(List<Segment> segments, double[] cum, Point via, int index, int cursorSegment,
            double cursorAlong, boolean samePass) {
        boolean startCounted = false; // より前の長さ 0 でない区間があり、始点がその終点として数え済みか
        for (int s = 0; s < segments.size(); s++) {
            Segment segment = segments.get(s);
            if (!hasLength(segment)) {
                continue; // 長さ 0 の区間は通過としない
            }
            Double along = alongOn(segment, via);
            if (along == null) {
                continue;
            }
            boolean atEnd = samePoint(via, segment.to());
            if (!atEnd && samePoint(via, segment.from()) && startCounted) {
                // 始点は前の (長さ 0 でない) 区間の終点と同じ頂点。そこで数えているのでここでは数えない
                startCounted = true;
                continue;
            }
            startCounted = true;
            boolean after = samePass
                    ? Position.compare(s, along, cursorSegment, cursorAlong) >= 0
                    : Position.compare(s, along, cursorSegment, cursorAlong) > 0;
            if (!after) {
                continue; // この通過は cursor より前。次の区間 (または同じ線分の次の通過) を見る
            }
            boolean vertex = atEnd || samePoint(via, segment.from());
            double arc = cum[s] + travel(segment, segment.from(), via);
            return new ViaHit(index, via, vertex ? HitKind.VERTEX : HitKind.MID_SEGMENT, s, along, arc, 0);
        }
        return new ViaHit(index, via, HitKind.NOT_FOUND, -1, Double.NaN, Double.NaN, nearestDistance(segments, via));
    }

    /** 2 つの通過位置の前後。区間番号、次に進行位置。 */
    private static final class Position {
        static int compare(int segmentA, double alongA, int segmentB, double alongB) {
            if (segmentA != segmentB) {
                return Integer.compare(segmentA, segmentB);
            }
            // 同じ線分上では数値として等しければ同じ位置 (09b-2)。Double.compare は -0.0 と +0.0 を順序づけるので、
            // 同じ地点を 2 回通ったことにしてしまう。別の線分での再訪は上で区別される
            if (alongA == alongB) {
                return 0;
            }
            return Double.compare(alongA, alongB);
        }

        /** {@link #compare} と同じ前後関係での並べ替え (挿入時の進行順)。 */
        static Comparator<ViaHit> order() {
            return (a, b) -> compare(a.segmentIndex(), a.along(), b.segmentIndex(), b.along());
        }
    }

    /**
     * {@code via} が区間上にあるときの進行位置。外積が正確に 0 で、X・Y ともに両端の閉区間内にあるときだけ。
     * 水平・垂直の区間では動く座標そのもの (進行方向に増えるよう符号を揃える) を返すので、区間内の別の点と
     * 減算の丸めで同值にならない。斜線では始点からの距離。区間上になければ空。
     */
    static Double alongOn(Segment segment, Point via) {
        Point from = segment.from();
        Point to = segment.to();
        double ax = to.x() - from.x();
        double ay = to.y() - from.y();
        if (ax == 0 && ay == 0) {
            return null; // 長さ 0 の区間には進行位置がない
        }
        double bx = via.x() - from.x();
        double by = via.y() - from.y();
        if (ax * by - ay * bx != 0) {
            return null; // 線上にない。直交する区間では座標の完全一致と等価
        }
        // 両端の閉区間。元の座標で比べ、減算後の内積や t が 0・1 に丸まることで端点とみなさない
        if (via.x() < Math.min(from.x(), to.x()) || via.x() > Math.max(from.x(), to.x())
                || via.y() < Math.min(from.y(), to.y()) || via.y() > Math.max(from.y(), to.y())) {
            return null;
        }
        if (ay == 0) {
            return ax >= 0 ? via.x() : -via.x(); // 水平
        }
        if (ax == 0) {
            return ay >= 0 ? via.y() : -via.y(); // 垂直
        }
        return Math.hypot(bx, by); // 斜線
    }

    /**
     * 線分途中を通った指定点を、照合した通過位置 (元の線分番号・進行位置) に基づいて経路を動かさずに点列へ
     * 保持する (計画 §4、09a-2)。元の点列を先頭から一度たどって再構築し、線分途中の指定点だけをその区間の
     * 進行順で挟む。既存の頂点・重複点は削除せず、別の通過には挿入しない。幾何 (形状・長さ) は変わらない。
     *
     * @return 指定点を頂点として持つ経路
     * @throws IllegalArgumentException 未通過の指定点がある場合。一部だけ挿入した点列は返さない
     */
    static Polyline insertOnRoute(Polyline route, List<Point> vias) {
        Verdict verdict = check(route, vias);
        if (!verdict.passed()) {
            throw new IllegalArgumentException("未通過の必須点 " + verdict.missing() + " があるので点列に保持できない: "
                    + route.points());
        }
        List<Segment> segments = route.segments();
        // 区間ごとの線分途中の指定点を (進行位置, 点) で持ち、進行順に並べる
        List<List<ViaHit>> perSegment = new ArrayList<>(segments.size());
        for (int s = 0; s < segments.size(); s++) {
            perSegment.add(new ArrayList<>());
        }
        for (ViaHit hit : verdict.hits()) {
            if (hit.kind() == HitKind.MID_SEGMENT) {
                perSegment.get(hit.segmentIndex()).add(hit);
            }
        }
        List<Point> original = route.points();
        List<Point> points = new ArrayList<>(original.size() + vias.size());
        points.add(original.get(0));
        for (int s = 0; s < segments.size(); s++) {
            List<ViaHit> inside = perSegment.get(s);
            if (inside.size() > 1) {
                inside.sort(Position.order()); // 順序判定と同じ前後関係。数値として同じ位置は並べ替えない
            }
            for (ViaHit hit : inside) {
                points.add(hit.via());
            }
            points.add(original.get(s + 1));
        }
        return new Polyline(points);
    }

    /** 指定点 1 個の版。{@link #insertOnRoute(Polyline, List)} と同じ規則。 */
    static Polyline insertOnRoute(Polyline route, Point via) {
        return insertOnRoute(route, List.of(via));
    }

    /** {@code segments} までの {@code point} の最短距離 (生の値)。長さ 0 の区間は点として扱う。 */
    static double nearestDistance(List<Segment> segments, Point point) {
        double best = Double.POSITIVE_INFINITY;
        for (Segment segment : segments) {
            best = Math.min(best, distanceToSegment(segment, point));
        }
        return best == Double.POSITIVE_INFINITY ? Double.NaN : best;
    }

    /** {@code point} から経路までの最短距離 (生の値)。 */
    static double nearestDistance(Polyline route, Point point) {
        return nearestDistance(route.segments(), point);
    }

    /**
     * 区間までの距離。水平・垂直の区間では動く座標を両端に挟んだ点までの距離を直接計算し、投影の丸めで
     * 端の外の点が距離 0 にならないようにする。斜線と長さ 0 の区間は射影で求める。
     */
    private static double distanceToSegment(Segment segment, Point p) {
        Point from = segment.from();
        Point to = segment.to();
        double ax = to.x() - from.x();
        double ay = to.y() - from.y();
        if (ay == 0 && ax != 0) {
            return Math.hypot(clamp(p.x(), from.x(), to.x()) - p.x(), p.y() - from.y());
        }
        if (ax == 0 && ay != 0) {
            return Math.hypot(p.x() - from.x(), clamp(p.y(), from.y(), to.y()) - p.y());
        }
        double len2 = ax * ax + ay * ay;
        double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, (ax * (p.x() - from.x()) + ay * (p.y() - from.y())) / len2));
        return Math.hypot(from.x() + t * ax - p.x(), from.y() + t * ay - p.y());
    }

    /** {@code value} を {@code a} と {@code b} の閉区間に挟んだ値。 */
    private static double clamp(double value, double a, double b) {
        return Math.max(Math.min(a, b), Math.min(Math.max(a, b), value));
    }

    /** 区間に長さがあるか。両端の座標の一致で判定する (道のりや成分の差は使わない)。 */
    private static boolean hasLength(Segment segment) {
        return !samePoint(segment.from(), segment.to());
    }

    /** 区間の長さ。水平・垂直は動く成分の差、斜線はユークリッド距離。 */
    private static double travel(Segment segment) {
        return travel(segment, segment.from(), segment.to());
    }

    /** 区間上の {@code point} までの道のり。区間の長さと同じ計算なので、挿入の前後で道のりは同じ値になる。 */
    private static double travel(Segment segment, Point from, Point point) {
        double ax = segment.to().x() - segment.from().x();
        double ay = segment.to().y() - segment.from().y();
        if (ay == 0) {
            return Math.abs(point.x() - from.x());
        }
        if (ax == 0) {
            return Math.abs(point.y() - from.y());
        }
        return Math.hypot(point.x() - from.x(), point.y() - from.y());
    }

    /** {@code a} と {@code b} が座標として一致するか。許容値なし。 */
    private static boolean samePoint(Point a, Point b) {
        return a.x() == b.x() && a.y() == b.y();
    }
}
