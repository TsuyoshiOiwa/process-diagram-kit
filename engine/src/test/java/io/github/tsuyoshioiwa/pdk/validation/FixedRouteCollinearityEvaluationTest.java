package io.github.tsuyoshioiwa.pdk.validation;

import io.github.tsuyoshioiwa.pdk.geometry.Intersections;
import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 同一直線判定の評価 (docs/plans/08a-fixed-route-refinement.md §6「同一直線判定の比較」、ADR-0010)。
 * 現行の外積による相対許容 {@link FixedRouteValidator#COLLINEARITY_TOLERANCE} (1e-9) を基準にし、
 * 「座標差の誤差伝播 (ULP) に基づく方式」を比較対象として同じ入力で比べる。比較版はこの試験だけに置き、
 * 本番の判定を機械的に置き換えない。結果は {@code engine/README.md} に記録する。
 *
 * <p>方向の外向き成分、端点一致、矩形内部への侵入には、どちらの許容値も使っていないことを確認する。
 *
 * <p>08a のレビューで、通常の図の座標でも 1e-4 px 程度の短い区間があると現行の相対許容が丸め誤差を折れと誤る
 * (WARNING になる) ことが見つかった。誤判定の条件は「座標の大きさ」だけでなく「変位に対する丸め誤差の相対値」
 * (変位 &lt; ulp(座標) / 1e-9) である。アルゴリズムは変えず、再現を試験に置いて記録する (ADR-0010 適用条件)。
 */
class FixedRouteCollinearityEvaluationTest {

    private static final String DIAGRAM = "D1";
    private static final Node A = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 4);
    private static final Node B = new Node(new NodeId("B"), new Rect(400, 80, 100, 60), 4);
    private static final Endpoint P = new Endpoint(new NodeId("A"), new Point(100, 110), Side.EAST);
    private static final Endpoint Q = new Endpoint(new NodeId("B"), new Point(400, 110), Side.WEST);

    /** 倍精度の丸めの単位 (2^-52)。積と差の丸めを見積もるのに使う。 */
    private static final double EPS = Math.pow(2, -52);

    @Test
    void 計画の表_2e_9のずれは現行は診断なしで比較版は折れになる() {
        // (100,110) → (102,110) → (106,110.000000002) → Q。3 点目だけ 2e-9 ずれている
        Polyline route = route("100,110 102,110 106,110.000000002 400,110");
        List<Segment> segments = route.segments();
        Segment first = segments.get(0);
        Segment second = segments.get(1);

        // 現行: 相対許容。角度で約 5e-10 rad < 1e-9 なので同一直線。診断なし
        assertTrue(current(first, second), "現行は同一直線とみなす");
        FixedRouteValidator.Result result = validate(List.of(A, B), edge(F1(), route));
        assertEquals(List.of(), result.diagnostics(), "現行は診断なし");

        // 比較版: ずれ 2e-9 は座標 110 の丸め誤差 (ulp ≈ 1.4e-14) の 10^5 倍なので折れ
        assertFalse(byErrorPropagation(first, second), "比較版は折れとみなす");

        // 比較版で走査がここで止まると、第 2 区間が A の帯 (右端 104) の内部を通るので警告になる。
        // その 3 つの事実を確認する (走査自体は複製しない)
        assertTrue(strictlyInside(second.from(), A.forbidden()), "(102,110) は帯の中なので走査は第 1 区間で止まらない");
        assertTrue(Intersections.crossesInterior(second, A.forbidden()), "第 2 区間 (102→106) は帯の内部を通る");
        assertEquals(104.0, A.forbidden().right(), 0.0, "禁止領域の右端");

        // 差の原因: 現行は「角度」で判定し 1e-9 rad 以下を丸めとみなす。比較版は「その座標であり得る丸め誤差」で判定する。
        // 2e-9 px は目視できないが、座標 110 の倍精度の丸め (1.4e-14) よりはるかに大きい
        double deviation = 110.000000002 - 110.0;
        double angle = Math.abs(deviation) / 4.0;
        assertTrue(deviation > 1e-9 && deviation < 3e-9, "ずれは約 2e-9: " + deviation);
        assertTrue(angle < FixedRouteValidator.COLLINEARITY_TOLERANCE, "角度は許容内: " + angle);
        assertTrue(deviation / Math.ulp(110.0) > 1e5, "丸め誤差の 10^5 倍以上: " + deviation / Math.ulp(110.0));
    }

    @Test
    void F02_F03_小数の同一直線_逆行は正常な直進と折れ_折り返しを同じに区別する() {
        // F02: 傾き -10 が正確に等しい (外積 0)。どちらも同一直線
        Polyline f02 = route("100,110 101,100 110,10 400,110");
        assertTrue(both(f02.segments().get(0), f02.segments().get(1)), "F02 第 1・第 2 区間");

        // F03: 傾きが -1 から -0.25 に変わる。どちらも折れ
        Polyline f03 = route("100,110 102,108 110,106 400,110");
        assertFalse(either(f03.segments().get(0), f03.segments().get(1)), "F03 第 1・第 2 区間");

        // 小数座標の同一直線。変位 (0.2, -0.2) と (0.6, -0.6) は倍精度で正確でないが、どちらも同一直線
        Node a = new Node(new NodeId("A"), new Rect(0, 80, 100.1, 60), 4);
        Endpoint p = new Endpoint(new NodeId("A"), new Point(100.1, 110.2), Side.EAST);
        Polyline decimal = route("100.1,110.2 100.3,110.0 100.9,109.4 110.9,99.4 400,110");
        Segment d1 = decimal.segments().get(0);
        Segment d2 = decimal.segments().get(1);
        assertTrue(current(d1, d2));
        assertTrue(byErrorPropagation(d1, d2));
        assertEquals(List.of(), validate(List.of(a, B), new FixedEdge(F1(), decimal,
                FixedEnd.explicit(p, Side.EAST), FixedEnd.explicit(Q, Side.WEST))).diagnostics());

        // 同一直線上の逆行 (折り返し)。内積が負なのでどちらも「同方向」ではない
        Polyline reverse = route("100,110 102,110 101,110 110,110 400,110");
        assertFalse(either(reverse.segments().get(0), reverse.segments().get(1)), "逆行");
    }

    @Test
    void 平行移動と拡大縮小でも同じ傾向で拡大縮小時は本体と余白も合わせる() {
        // 平行移動 (+1000, +1000)。ずれは同じ 2e-9。座標の ulp は 2.3e-13 に増えるが結論は同じ
        Polyline shifted = route("1100,1110 1102,1110 1106,1110.000000002 1400,1110");
        assertTrue(current(shifted.segments().get(0), shifted.segments().get(1)));
        assertFalse(byErrorPropagation(shifted.segments().get(0), shifted.segments().get(1)));

        // 小数の同一直線の平行移動。丸め誤差は増えるが、どちらも同一直線
        Polyline decimalShifted = route("1100.1,1110.2 1100.3,1110.0 1100.9,1109.4 1110.9,1099.4 1400,1110");
        assertTrue(both(decimalShifted.segments().get(0), decimalShifted.segments().get(1)), "平行移動した小数");

        // 拡大 (×10)。本体・余白・接続点も 10 倍にする
        Node a10 = new Node(new NodeId("A"), new Rect(0, 800, 1000, 600), 40);
        Node b10 = new Node(new NodeId("B"), new Rect(4000, 800, 1000, 600), 40);
        Endpoint p10 = new Endpoint(new NodeId("A"), new Point(1000, 1100), Side.EAST);
        Endpoint q10 = new Endpoint(new NodeId("B"), new Point(4000, 1100), Side.WEST);
        Polyline scaled = route("1000,1100 1020,1100 1060,1100.00000002 4000,1100");
        FixedEdge scaledEdge = new FixedEdge(F1(), scaled, FixedEnd.explicit(p10, Side.EAST), FixedEnd.explicit(q10, Side.WEST));
        assertTrue(current(scaled.segments().get(0), scaled.segments().get(1)), "角度は同じなので現行は同一直線");
        assertFalse(byErrorPropagation(scaled.segments().get(0), scaled.segments().get(1)));
        assertEquals(List.of(), validate(List.of(a10, b10), scaledEdge).diagnostics(), "現行は診断なし");

        // 縮小 (÷10)。本体 [0, 8, 10, 6]、余白 0.4。現行も比較版も同じ結論 (角度は不変)
        Node a01 = new Node(new NodeId("A"), new Rect(0, 8, 10, 6), 0.4);
        Node b01 = new Node(new NodeId("B"), new Rect(40, 8, 10, 6), 0.4);
        Endpoint p01 = new Endpoint(new NodeId("A"), new Point(10, 11), Side.EAST);
        Endpoint q01 = new Endpoint(new NodeId("B"), new Point(40, 11), Side.WEST);
        Polyline shrunk = route("10,11 10.2,11 10.6,11.0000000002 40,11");
        assertTrue(current(shrunk.segments().get(0), shrunk.segments().get(1)));
        assertEquals(List.of(), validate(List.of(a01, b01), new FixedEdge(F1(), shrunk,
                FixedEnd.explicit(p01, Side.EAST), FixedEnd.explicit(q01, Side.WEST))).diagnostics());
    }

    @Test
    void 短い区間では相対許容も誤差伝播も同じに折れと判定する() {
        // 1e-7 px の区間。傾きの差 1e-3 rad はどちらも折れ (丸め誤差 1.4e-14 より大きい)
        Polyline bent = route("100,110 100.0000001,110 100.0000002,110.0000000001 400,110");
        assertFalse(either(bent.segments().get(0), bent.segments().get(1)));

        // 短くても正確に同一直線ならどちらも同一直線
        Polyline straight = route("100,110 100.0000001,110 100.0000002,110 400,110");
        assertTrue(both(straight.segments().get(0), straight.segments().get(1)));
    }

    @Test
    void 座標が大きいと相対許容は丸め誤差を折れと誤るが誤差伝播は同一直線とする() {
        // 座標 1e7 の ulp は 1.9e-9。変位 0.3 に対して相対 6e-9 > 1e-9 なので、現行は数学的に同一直線でも折れとみなす
        double base = 1e7;
        Point p0 = new Point(base + 0.1, base + 0.3);
        Point p1 = new Point(base + 0.4, base + 0.6);
        Point p2 = new Point(base + 0.7, base + 0.9);
        Segment s0 = new Segment(p0, p1);
        Segment s1 = new Segment(p1, p2);

        // 両者のずれが丸め誤差の範囲にあること (数学的には傾き 1 の直線)
        double cross = Math.abs((p1.x() - p0.x()) * (p2.y() - p1.y()) - (p1.y() - p0.y()) * (p2.x() - p1.x()));
        assertTrue(cross < 10 * Math.ulp(base), "外積は丸め誤差の範囲: " + cross);

        assertFalse(current(s0, s1), "現行の相対許容は座標 1e7 で誤警告になる");
        assertTrue(byErrorPropagation(s0, s1), "誤差伝播は座標の大きさに応じた許容になる");
        // 誤判定の条件は「座標の大きさ」だけでなく「変位に対する丸め誤差の相対値」。変位 |a| < ulp(座標) / 1e-9 で現れ始める。
        // 変位 1 px なら座標 4.5e6 px 以上だが、短い区間なら通常の座標でも起こる (次の試験)
        assertTrue(Math.ulp(1e7) / 0.3 > FixedRouteValidator.COLLINEARITY_TOLERANCE, "座標 1e7・変位 0.3 はしきい値の内側");
        assertTrue(Math.ulp(1e4) / 1.0 < FixedRouteValidator.COLLINEARITY_TOLERANCE, "座標 1e4・変位 1 px はしきい値の外側");
    }

    @Test
    void 通常の座標でも短い区間があると相対許容は丸め誤差を折れと誤る() {
        // 08a のレビューの再現。傾き 1 の直線に 0.0001 px の区間を挟む。始点は A の EAST、余白 4。
        //   始点 (base, 1100) → (base+0.0001, 1100.0001) → (base+10, 1110) → 終点 (base+300, 1100)
        // 指定した十進座標では始点から中間点 2 まで同一直線。同じ形を X 方向に 8000 px 平行移動すると結果が変わる
        FixedRouteValidator.Result at1000 = validate(shortSegmentShapes(1000), shortSegmentEdge(1000));
        FixedRouteValidator.Result at9000 = validate(shortSegmentShapes(9000), shortSegmentEdge(9000));

        assertEquals(List.of(), codes(at1000), "始点 X = 1000");
        assertEquals(List.of(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION), codes(at9000), "始点 X = 9000");
        assertEquals(1, at9000.drawable().size(), "WARNING なので描画対象に残る");
        assertFalse(at9000.hasErrors(), "ERROR にはならない");

        // 原因は変位の丸め誤差の相対値。座標 9000 の ulp は 1.8e-12 で、x 方向の変位の誤差 (-7.1e-13) と y 方向 (-2.5e-14) が
        // 違うので外積 6.8e-12 が残る。変位 1.4e-4 px に対して相対 3.4e-9 > 許容 1e-9 なので現行は折れとみなす
        List<Segment> at9000Segments = shortSegmentEdge(9000).route().segments();
        Segment first = at9000Segments.get(0);
        Segment second = at9000Segments.get(1);
        assertFalse(current(first, second), "現行は折れとみなす");
        assertTrue(byErrorPropagation(first, second), "比較版 (誤差伝播) は同一直線");
        List<Segment> at1000Segments = shortSegmentEdge(1000).route().segments();
        assertTrue(both(at1000Segments.get(0), at1000Segments.get(1)), "X = 1000 はどちらも同一直線");

        // しきい値は |a| < ulp(座標) / 1e-9。座標 1000 では 1.1e-4 px (変位 1.4e-4 px は 1.25 倍で外側)、9000 では 1.8e-3 px (内側)
        double displacement = Math.hypot(first.to().x() - first.from().x(), first.to().y() - first.from().y());
        assertTrue(displacement < Math.ulp(9000.0) / FixedRouteValidator.COLLINEARITY_TOLERANCE, "9000 はしきい値の内側");
        assertFalse(displacement < Math.ulp(1000.0) / FixedRouteValidator.COLLINEARITY_TOLERANCE, "1000 はしきい値の外側");
        // X = 1000 で外積が正確に 0 なのは x・y の丸めが偶然一致したためで、1.25 倍の余裕しかない
        assertEquals(0.0, cross(at1000Segments.get(0), at1000Segments.get(1)), 0.0, "X = 1000 の外積は 0");
        assertTrue(cross(first, second) > 0, "X = 9000 の外積は丸め誤差による");
    }

    @Test
    void 境界直前と境界上は同一直線判定を使わず座標の比較だけで分かれる() {
        // 余白 4 の禁止領域の右端は 104。102 は帯の中、104 は境界上、その 1 ULP 手前は帯の中
        Polyline inside = route("100,110 102,110 100,110");
        Polyline onBoundary = route("100,110 104,110 100,110");
        Polyline justBefore = Polyline.of(P.position(), new Point(Math.nextDown(104.0), 110), P.position());

        assertEquals(List.of(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION), codes(validate(List.of(A), selfLoop(inside))));
        assertEquals(List.of(), codes(validate(List.of(A), selfLoop(onBoundary))));
        assertEquals(List.of(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION), codes(validate(List.of(A), selfLoop(justBefore))),
                "1 ULP 手前は到達していない");

        // どの区間も外積 0 だが、戻る区間は逆行 (内積が負) なので「同方向」ではない。走査は折り返しで止まる。
        // 同一直線判定はどちらの方式でも同じで、境界の判定には関与しない
        assertFalse(either(inside.segments().get(0), inside.segments().get(1)), "逆行");
        assertFalse(either(onBoundary.segments().get(0), onBoundary.segments().get(1)), "逆行");
        assertTrue(both(inside.segments().get(0), inside.segments().get(0)), "同じ区間と比べれば同方向");
    }

    @Nested
    class 許容値を使わない判定 {

        @Test
        void 外向き成分_端点一致_矩形内部への侵入に同一直線の許容値を流用しない() {
            // 外向き: 1e-14 の成分でも外向き (許容なし)
            assertTrue(FixedRouteValidator.outward(Side.EAST, 1e-14, -1e6));
            assertFalse(FixedRouteValidator.outward(Side.EAST, 0, -1e6));
            assertFalse(FixedRouteValidator.outward(Side.EAST, -1e-14, -1e6), "負の成分は同一直線の許容で打ち消さない");

            // 端点一致: Endpoint.matches は Endpoint.TOLERANCE (1e-6)。同一直線の 1e-9 ではない
            Endpoint p = new Endpoint(new NodeId("A"), new Point(100, 110), Side.EAST);
            assertTrue(p.matches(new Point(100 + 5e-7, 110)));
            assertFalse(p.matches(new Point(100 + 5e-5, 110)));

            // 矩形内部: 許容を置かない。境界の 1 ULP 手前で止まっても、境界で止まっても、内部を通れば侵入。
            // 境界上を走るだけなら侵入しない (A の禁止領域の右端は 104)
            Rect forbidden = A.forbidden();
            assertEquals(104.0, forbidden.right(), 0.0);
            assertTrue(Intersections.crossesInterior(new Segment(new Point(103, 110), new Point(Math.nextDown(104.0), 110)), forbidden),
                    "1 ULP 手前で止まる区間も内部を通る");
            assertTrue(Intersections.crossesInterior(new Segment(new Point(103, 110), new Point(104, 110)), forbidden),
                    "境界で止まる区間も内部を通る");
            assertFalse(Intersections.crossesInterior(new Segment(new Point(104, 80), new Point(104, 130)), forbidden),
                    "境界上を走る区間は侵入しない");
        }
    }

    // ---- 比較対象 (試験コードのみ) ----

    /**
     * 座標差の誤差伝播に基づく同一直線・同方向の判定。各座標は丸められているので、変位 dx = to - from の誤差は
     * ulp(max(|from|, |to|)) 以下と見積もる。外積 ax*by - ay*bx の誤差は
     * |ax|*errBy + |ay|*errBx + |bx|*errAy + |by|*errAx と、積と差の丸れ (EPS × (|ax*by| + |ay*bx|) × 2) の和で抑える。
     * |外積| がこの界以下で内積が正なら同一直線上の同方向とみなす。許容は入力の座標の大きさに応じて変わる絶対値。
     */
    static boolean byErrorPropagation(Segment a, Segment b) {
        double ax = a.to().x() - a.from().x();
        double ay = a.to().y() - a.from().y();
        double bx = b.to().x() - b.from().x();
        double by = b.to().y() - b.from().y();
        if (ax * bx + ay * by <= 0) {
            return false;
        }
        double errAx = Math.ulp(Math.max(Math.abs(a.from().x()), Math.abs(a.to().x())));
        double errAy = Math.ulp(Math.max(Math.abs(a.from().y()), Math.abs(a.to().y())));
        double errBx = Math.ulp(Math.max(Math.abs(b.from().x()), Math.abs(b.to().x())));
        double errBy = Math.ulp(Math.max(Math.abs(b.from().y()), Math.abs(b.to().y())));
        double cross = Math.abs(ax * by - ay * bx);
        double bound = Math.abs(ax) * errBy + Math.abs(ay) * errBx + Math.abs(bx) * errAy + Math.abs(by) * errAx
                + 2 * EPS * (Math.abs(ax * by) + Math.abs(ay * bx));
        return cross <= bound;
    }

    // ---- helpers ----

    /** レビューの再現 (短い区間)。A は始点の左 100 px に置き、始点 (base, 1100) を EAST 辺上にする。B は終点の WEST。余白 4。 */
    private static List<io.github.tsuyoshioiwa.pdk.routing.RoutingShape> shortSegmentShapes(double base) {
        return List.of(new Node(new NodeId("A"), new Rect(base - 100, 1070, 100, 60), 4),
                new Node(new NodeId("B"), new Rect(base + 300, 1070, 100, 60), 4));
    }

    /** レビューの再現 (短い区間)。傾き 1 の直線に 0.0001 px の区間を挟む。両端の方向を明示する。 */
    private static FixedEdge shortSegmentEdge(double base) {
        Point start = new Point(base, 1100);
        Point end = new Point(base + 300, 1100);
        Polyline route = Polyline.of(start, new Point(base + 0.0001, 1100.0001), new Point(base + 10, 1110), end);
        return new FixedEdge(F1(), route, FixedEnd.explicit(new Endpoint(new NodeId("A"), start, Side.EAST), Side.EAST),
                FixedEnd.explicit(new Endpoint(new NodeId("B"), end, Side.WEST), Side.WEST));
    }

    /** 2 区間の変位の外積 (比較用)。 */
    private static double cross(Segment a, Segment b) {
        double ax = a.to().x() - a.from().x();
        double ay = a.to().y() - a.from().y();
        double bx = b.to().x() - b.from().x();
        double by = b.to().y() - b.from().y();
        return Math.abs(ax * by - ay * bx);
    }

    /** 現行の判定 (外積の相対許容 1e-9)。 */
    private static boolean current(Segment a, Segment b) {
        return FixedRouteValidator.sameDirection(a.to().x() - a.from().x(), a.to().y() - a.from().y(),
                b.to().x() - b.from().x(), b.to().y() - b.from().y());
    }

    private static boolean both(Segment a, Segment b) {
        return current(a, b) && byErrorPropagation(a, b);
    }

    private static boolean either(Segment a, Segment b) {
        return current(a, b) || byErrorPropagation(a, b);
    }

    private static boolean strictlyInside(Point point, Rect rect) {
        return point.x() > rect.x() && point.x() < rect.right() && point.y() > rect.y() && point.y() < rect.bottom();
    }

    private static EdgeId F1() {
        return new EdgeId("F1");
    }

    private static FixedEdge edge(EdgeId id, Polyline route) {
        return new FixedEdge(id, route, FixedEnd.explicit(P, Side.EAST), FixedEnd.explicit(Q, Side.WEST));
    }

    private static FixedEdge selfLoop(Polyline route) {
        return new FixedEdge(F1(), route, FixedEnd.explicit(P, Side.EAST), FixedEnd.explicit(P, Side.EAST));
    }

    private static FixedRouteValidator.Result validate(List<io.github.tsuyoshioiwa.pdk.routing.RoutingShape> shapes,
            FixedEdge... edges) {
        return FixedRouteValidator.validate(new FixedRouteValidator.Request(DIAGRAM, shapes, List.of(edges)));
    }

    private static List<DiagnosticCode> codes(FixedRouteValidator.Result result) {
        return result.diagnostics().stream().map(Diagnostic::code).toList();
    }

    private static Polyline route(String points) {
        String[] tokens = points.split("\\s+");
        Point[] parsed = new Point[tokens.length];
        for (int i = 0; i < tokens.length; i++) {
            String[] xy = tokens[i].split(",");
            parsed[i] = new Point(Double.parseDouble(xy[0]), Double.parseDouble(xy[1]));
        }
        return Polyline.of(parsed);
    }
}
