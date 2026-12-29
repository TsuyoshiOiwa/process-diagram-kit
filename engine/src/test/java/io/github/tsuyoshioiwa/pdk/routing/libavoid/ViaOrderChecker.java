package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 経路が必須通過点を指定順に通ったかを判定する (計画 09-1)。点の集合の一致では判定せず、経路の始点から終点へ
 * 前進しながら、各指定点が経路上のどの位置 (道のり) にあるかで照合する。
 *
 * <p>規則。
 * <ul>
 *   <li>指定点 i は、指定点 i−1 の位置より「後」にある経路上の点でなければならない。逆順は失敗になる。</li>
 *   <li>指定点は返却点列の頂点 (明示されている) か、区間の途中 (線分の内部) のどちらでもよい。</li>
 *   <li>同一の線分を複数回通る経路では、同じ線分上の指定点でも通過ごとに別の位置として数える。</li>
 *   <li>一致は座標の完全一致で判定し、許容値を置かない。端点補正の 1e-6 を必須点に自動適用しない。
 *       一致しなかった指定点には、経路までの最短距離 (生の値) を添える。</li>
 *   <li>長さ 0 の区間は通過とみなさない (前進がない)。長さ 0 でない区間が一つもない経路はすべて未通過。</li>
 * </ul>
 *
 * <p>試験用。本番の {@code RouteConstraints} からは独立した判定で、併用する (計画 §4)。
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
     * @param index      何番目の指定点か
     * @param via        指定点の座標
     * @param kind       関係
     * @param segmentIndex 通っている区間の番号。未通過なら −1
     * @param arcPosition 始点からの道のり (px)。未通過なら NaN
     * @param deviation  経路までの最短距離 (生の値。一致していれば 0)
     */
    record ViaHit(int index, Point via, HitKind kind, int segmentIndex, double arcPosition, double deviation) {
    }

    /**
     * 判定結果。
     *
     * @param passed      すべての指定点が順序どおり通過したら true
     * @param hits        指定点ごとの照合。入力順
     * @param samePass    連続する同一地点を「同じ通過」で済ませる規則で判定したか (下記)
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
        // 頂点ごとの道のり。cum[i] は頂点 i の位置
        double[] cum = new double[route.points().size()];
        for (int i = 0; i < segments.size(); i++) {
            cum[i + 1] = cum[i] + length(segments.get(i));
        }

        List<ViaHit> hits = new ArrayList<>(vias.size());
        double cursor = -1; // 最初の指定点は始点 (道のり 0) でもよい
        for (int v = 0; v < vias.size(); v++) {
            Point via = vias.get(v);
            ViaHit hit = find(route, segments, cum, via, v, cursor, samePass);
            hits.add(hit);
            if (hit.kind() == HitKind.NOT_FOUND) {
                // 残りは照合せず未通過にする (順序が崩れたことを隠さない)。最短距離だけ出す
                for (int rest = v + 1; rest < vias.size(); rest++) {
                    Point restVia = vias.get(rest);
                    hits.add(new ViaHit(rest, restVia, HitKind.NOT_FOUND, -1, Double.NaN, nearestDistance(route, restVia)));
                }
                break;
            }
            cursor = hit.arcPosition();
        }
        boolean passed = hits.size() == vias.size() && hits.stream().noneMatch(h -> h.kind() == HitKind.NOT_FOUND);
        return new Verdict(passed, List.copyOf(hits), samePass);
    }

    /** {@code cursor} より後 ({@code samePass} なら以降) の最初の通過位置を探す。 */
    private static ViaHit find(Polyline route, List<Segment> segments, double[] cum, Point via, int index,
            double cursor, boolean samePass) {
        for (int s = 0; s < segments.size(); s++) {
            Segment segment = segments.get(s);
            double len = cum[s + 1] - cum[s];
            if (len <= 0) {
                continue; // 長さ 0 の区間は通過としない
            }
            if (cum[s + 1] < cursor) {
                continue; // この区間はすべて cursor より前
            }
            Double t = parameterOn(segment, via);
            if (t == null) {
                continue;
            }
            double arc = cum[s] + t * len;
            boolean after = samePass ? arc >= cursor : arc > cursor;
            if (!after) {
                continue; // この通過は cursor より前。次の区間 (または同じ線分の次の通過) を見る
            }
            boolean vertex = t == 0 || t == 1;
            return new ViaHit(index, via, vertex ? HitKind.VERTEX : HitKind.MID_SEGMENT, s, arc, 0);
        }
        return new ViaHit(index, via, HitKind.NOT_FOUND, -1, Double.NaN, nearestDistance(route, via));
    }

    /**
     * {@code via} が線分上にあるときのパラメータ t ∈ [0, 1]。外積が正確に 0 で、線分の範囲内にあるときだけ。
     * 直交する区間では「外積 0」は座標の完全一致と等価。許容値は置かない。
     */
    private static Double parameterOn(Segment segment, Point via) {
        double ax = segment.to().x() - segment.from().x();
        double ay = segment.to().y() - segment.from().y();
        double bx = via.x() - segment.from().x();
        double by = via.y() - segment.from().y();
        double cross = ax * by - ay * bx;
        if (cross != 0) {
            return null;
        }
        double dot = ax * bx + ay * by;
        double len2 = ax * ax + ay * ay;
        if (dot < 0 || dot > len2) {
            return null;
        }
        return len2 == 0 ? null : dot / len2;
    }

    /**
     * 経路の線分途中を通っている {@code via} を、経路を動かさずに点列へ保持する (計画 §4)。{@code via} を含む区間の
     * 始点の直後に {@code via} を挟んだ新しい経路を返す。幾何は変わらない。{@code via} が経路上になければ例外。
     * 経路が頂点として既に持っているなら、そのままの点列を返す。
     */
    static Polyline insertOnRoute(Polyline route, Point via) {
        List<Point> points = route.points();
        List<Segment> segments = route.segments();
        for (int s = 0; s < segments.size(); s++) {
            Double t = parameterOn(segments.get(s), via);
            if (t == null) {
                continue;
            }
            if (t == 0 || t == 1) {
                return route; // 頂点として既にある
            }
            List<Point> inserted = new ArrayList<>(points.size() + 1);
            inserted.addAll(points.subList(0, s + 1));
            inserted.add(via);
            inserted.addAll(points.subList(s + 1, points.size()));
            return new Polyline(inserted);
        }
        throw new IllegalArgumentException("point " + via + " is not on the route " + points);
    }

    /** {@code point} から経路までの最短距離 (生の値)。長さ 0 の区間は点として扱う。 */
    static double nearestDistance(Polyline route, Point point) {
        double best = Double.POSITIVE_INFINITY;
        for (Segment segment : route.segments()) {
            best = Math.min(best, distanceToSegment(segment, point));
        }
        return best == Double.POSITIVE_INFINITY ? Double.NaN : best;
    }

    private static double distanceToSegment(Segment segment, Point p) {
        double ax = segment.to().x() - segment.from().x();
        double ay = segment.to().y() - segment.from().y();
        double bx = p.x() - segment.from().x();
        double by = p.y() - segment.from().y();
        double len2 = ax * ax + ay * ay;
        double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, (ax * bx + ay * by) / len2));
        double dx = segment.from().x() + t * ax - p.x();
        double dy = segment.from().y() + t * ay - p.y();
        return Math.hypot(dx, dy);
    }

    private static double length(Segment segment) {
        return Math.hypot(segment.to().x() - segment.from().x(), segment.to().y() - segment.from().y());
    }
}
