package io.github.tsuyoshioiwa.pdk.validation;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.FixedRoute;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.Obstacle;
import io.github.tsuyoshioiwa.pdk.routing.RoutingShape;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link FixedRouteValidator} の回帰試験 (docs/plans/08-fixed-route-validation-v2.md §3)。幾何だけで、配線エンジン
 * (ELK) は起動しない。
 *
 * <p>基準図は A = [0, 80, 100, 60]、B = [400, 80, 100, 60]、両方の余白 4。矩形は [x, y, 幅, 高さ]。余白 4 の禁止領域は
 * A が [-4, 76, 108, 68] (右端 104)、B が [396, 76, 108, 68] (左端 396)。P = (100, 110) は A の EAST、
 * Q = (400, 110) は B の WEST。各ケースは独立させ、記載がなければ他の図形は置かない。期待値は手書きの点列・
 * 重大度・対象 ID で、本番判定から生成していない。
 */
class FixedRouteValidatorTest {

    private static final String DIAGRAM = "D1";
    private static final Rect A_BODY = new Rect(0, 80, 100, 60);
    private static final Rect B_BODY = new Rect(400, 80, 100, 60);
    private static final Node A = new Node(new NodeId("A"), A_BODY, 4);
    private static final Node B = new Node(new NodeId("B"), B_BODY, 4);
    private static final Endpoint P = new Endpoint(new NodeId("A"), new Point(100, 110), Side.EAST);
    private static final Endpoint Q = new Endpoint(new NodeId("B"), new Point(400, 110), Side.WEST);
    private static final EdgeId F1 = new EdgeId("F1");
    private static final EdgeId F2 = new EdgeId("F2");
    private static final EdgeId F3 = new EdgeId("F3");
    private static final EdgeId F4 = new EdgeId("F4");

    /** 診断の比較に使う要約。文言は別途確認する。 */
    private record Expect(DiagnosticCode code, Severity severity, Optional<EdgeEnd> end, List<String> subjects) {
        static Expect error(DiagnosticCode code, EdgeEnd end, String... subjects) {
            return new Expect(code, Severity.ERROR, Optional.of(end), List.of(subjects));
        }

        static Expect error(DiagnosticCode code) {
            return new Expect(code, Severity.ERROR, Optional.empty(), List.of());
        }

        static Expect warning(DiagnosticCode code, String... subjects) {
            return new Expect(code, Severity.WARNING, Optional.empty(), List.of(subjects));
        }

        static Expect summarize(Diagnostic d) {
            return new Expect(d.code(), d.severity(), d.end(), d.subjectIds());
        }
    }

    // ---- 必須の回帰試験 F01〜F12 ----

    @Test
    void F01_斜めの退出と進入は診断なしで全点を保持する() {
        FixedEdge edge = explicit(F1, "100,110 250,40 400,110", P, Q);

        FixedRouteValidator.Result result = validate(List.of(A, B), edge);

        assertEquals(List.of(), result.diagnostics());
        assertEquals(List.of(edge), result.drawable());
        assertSame(edge, result.drawable().get(0));
        assertEquals(route("100,110 250,40 400,110"), result.drawable().get(0).route());
        assertFalse(result.hasErrors());
    }

    @Test
    void F02_急な斜線と同一直線上の中間点はEASTと整合し警告なし() {
        // (100,110)→(101,100) と (101,100)→(110,10) は同じ傾き (-10)。(101,100) は折れではない
        FixedEdge edge = explicit(F1, "100,110 101,100 110,10 400,110", P, Q);

        FixedRouteValidator.Result result = validate(List.of(A, B), edge);

        assertEquals(List.of(), result.diagnostics());
        assertEquals(List.of(edge), result.drawable());
        assertEquals(4, result.drawable().get(0).route().points().size());
    }

    @Test
    void F03_Aの余白内で傾きが変わるとAの警告だけを出す() {
        // (102,108) は A の帯の中 (100 < x < 104)。そこで傾きが -1 から -0.25 に変わる
        FixedRouteValidator.Result result = validate(List.of(A, B),
                explicit(F1, "100,110 102,108 110,106 400,110", P, Q));

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")),
                summarize(result));
        assertEquals(List.of(F1), edgeIds(result.drawable()), "警告だけなので描画対象に残す");
    }

    @Test
    void F04_明示したEASTに沿って進まない始点は方向のERRORになり余白への侵入も検出する() {
        // 始点から (0, -50) へ進む。EAST は dx > 0 を要求する。(100, 60) までの区間は A の本体の EAST 辺上で
        // 余白の帯の中を走る
        FixedEdge edge = explicit(F1, "100,110 100,60 300,60 400,110", P, Q);

        FixedRouteValidator.Result result = validate(List.of(A, B), edge);

        assertEquals(List.of(
                Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.SOURCE),
                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")), summarize(result));
        assertEquals(List.of(), result.drawable(), "ERROR がある辺は描画対象に含めない");
        assertEquals(List.of(F1), result.rejected());
        // 実際の変位を報告する
        assertTrue(result.diagnostics().get(0).message().contains("(0.0, -50.0)"), result.diagnostics().get(0).message());
        assertTrue(result.diagnostics().get(0).message().contains("EAST"), result.diagnostics().get(0).message());
        // 直交性の診断はない (経路は直交しているが、判定には関係しない)
        assertTrue(result.diagnostics().stream().noneMatch(d -> d.code().name().contains("ORTHO")));
    }

    @Test
    void F05_始点の方向が未指定なら方向のERRORは出さずAの警告で描画を続ける() {
        // F04 と同じ接続点・同じ点列で、始点だけ方向を未指定にする
        FixedEdge edge = new FixedEdge(F1, route("100,110 100,60 300,60 400,110"),
                FixedEnd.unspecified(P), FixedEnd.explicit(Q, Side.WEST));

        FixedRouteValidator.Result result = validate(List.of(A, B), edge);

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")), summarize(result));
        assertEquals(List.of(edge), result.drawable());
        assertFalse(result.hasErrors());
    }

    @Test
    void F06_ラベルの本体を横切るとラベルの警告一つで描画を続ける() {
        Obstacle label = new Obstacle("L1", new Rect(190, 94, 120, 32), 4);

        FixedRouteValidator.Result result = validate(List.of(A, B, label), explicit(F1, "100,110 400,110", P, Q));

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "L1")), summarize(result));
        assertEquals(1, result.diagnosticsFor(F1).size());
        assertEquals(List.of(F1), edgeIds(result.drawable()));
    }

    @Test
    void F07_ラベルの余白だけを横切ってもF06と同じ警告種別になる() {
        // 本体 [190, 112, 120, 32] の上端は 112。y = 110 は余白の帯 (108 < y < 112) を通るだけ
        Obstacle label = new Obstacle("L1", new Rect(190, 112, 120, 32), 4);

        FixedRouteValidator.Result result = validate(List.of(A, B, label), explicit(F1, "100,110 400,110", P, Q));

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "L1")), summarize(result));
    }

    @Test
    void F08_ラベルの境界上の通過は診断なし() {
        // 禁止領域の上端は 110。y = 110 は境界上
        Obstacle label = new Obstacle("L1", new Rect(190, 114, 120, 32), 4);

        FixedRouteValidator.Result result = validate(List.of(A, B, label), explicit(F1, "100,110 400,110", P, Q));

        assertEquals(List.of(), result.diagnostics());
    }

    @Test
    void F09_斜線の途中で第三者の本体を横断すると警告で元の点列を渡す() {
        // F01 の第 1 区間は x = 165 で y ≈ 79.7、x = 185 で y ≈ 70.3。N3 [165, 70, 20, 20] の内部を通る
        Node n3 = new Node(new NodeId("N3"), new Rect(165, 70, 20, 20), 0);
        Polyline original = route("100,110 250,40 400,110");
        FixedEdge edge = new FixedEdge(F1, original, FixedEnd.explicit(P, Side.EAST), FixedEnd.explicit(Q, Side.WEST));

        FixedRouteValidator.Result result = validate(List.of(A, B, n3), edge);

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "N3")), summarize(result));
        assertEquals(1, result.drawable().size());
        assertSame(original, result.drawable().get(0).route(), "元の点列をそのまま渡す");
    }

    @Test
    void F10_同じポートの折り返しは境界に達するかどうかで分かれる() {
        // 余白 4 の禁止領域の右端は 104。102 は帯の中、104 は境界上
        FixedEdge inside = selfLoop(F1, "100,110 102,110 100,110");
        FixedEdge onBoundary = selfLoop(F2, "100,110 104,110 100,110");

        FixedRouteValidator.Result result = validate(List.of(A), inside, onBoundary);

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")),
                summarize(result.diagnosticsFor(F1)));
        assertEquals(List.of(), result.diagnosticsFor(F2));
        assertEquals(List.of(inside, onBoundary), result.drawable(), "警告だけなので両方描画する");
    }

    @Test
    void F11_全点一致は有効区間なしのERRORで先頭末尾の重複点は全点保持する() {
        FixedEdge noSegment = selfLoop(F1, "100,110 100,110 100,110");
        FixedEdge duplicates = explicit(F2, "100,110 100,110 400,110 400,110", P, Q);

        FixedRouteValidator.Result result = validate(List.of(A, B), noSegment);

        assertEquals(List.of(Expect.error(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT)), summarize(result));
        assertEquals(List.of(), result.drawable());
        assertTrue(result.hasErrors());

        FixedRouteValidator.Result kept = validate(List.of(A, B), duplicates);
        assertEquals(List.of(), kept.diagnostics());
        assertEquals(4, kept.drawable().get(0).route().points().size(), "全点保持");
    }

    @Test
    void F12_未知ID_接続不可ID_指定辺の外_始終点ずれをそれぞれ識別し自動修正しない() {
        Endpoint unknown = new Endpoint(new NodeId("Z"), new Point(10, 10), Side.EAST);
        FixedRouteValidator.Result unresolved = validate(List.of(A, B), explicit(F1, "10,10 400,110", unknown, Q));

        assertEquals(List.of(Expect.error(DiagnosticCode.FIXED_END_UNRESOLVED, EdgeEnd.SOURCE, "Z")),
                summarize(unresolved));
        assertEquals(List.of(), unresolved.drawable());

        Obstacle label = new Obstacle("GTW-001002.label", new Rect(190, 94, 120, 32), 4);
        Endpoint onLabel = new Endpoint(new NodeId("GTW-001002.label"), new Point(186, 110), Side.WEST);
        FixedRouteValidator.Result notConnectable = validate(List.of(A, B, label),
                explicit(F2, "186,110 400,110", onLabel, Q));

        assertEquals(Expect.error(DiagnosticCode.FIXED_END_NOT_CONNECTABLE, EdgeEnd.SOURCE, "GTW-001002.label"),
                Expect.summarize(notConnectable.diagnosticsFor(F2).get(0)));
        assertEquals(List.of(F2), notConnectable.rejected());

        Endpoint offEdge = new Endpoint(new NodeId("A"), new Point(100, 60), Side.EAST);
        FixedRouteValidator.Result off = validate(List.of(A, B), explicit(F3, "100,60 400,110", offEdge, Q));

        assertEquals(List.of(Expect.error(DiagnosticCode.FIXED_END_OFF_EDGE, EdgeEnd.SOURCE, "A")), summarize(off));
        assertEquals(List.of(), off.drawable());

        FixedRouteValidator.Result mismatch = validate(List.of(A, B), explicit(F1, "101,110 399,110", P, Q));

        assertEquals(List.of(
                Expect.error(DiagnosticCode.FIXED_ROUTE_ENDPOINT_MISMATCH, EdgeEnd.SOURCE),
                Expect.error(DiagnosticCode.FIXED_ROUTE_ENDPOINT_MISMATCH, EdgeEnd.TARGET)), summarize(mismatch));
        String start = mismatch.diagnostics().get(0).message();
        assertTrue(start.contains("(101.0, 110.0)") && start.contains("(100.0, 110.0)"),
                "期待座標と実座標を報告する: " + start);
        assertEquals(List.of(), mismatch.drawable());
    }

    @Test
    void 接続先が解決できない端があっても他の検査は続けて独立した診断を返す() {
        // 未知のノード Z (10, 10) を接続元に、始点を (10, 110) にずらした経路。A の禁止領域を横切る
        Endpoint unknown = new Endpoint(new NodeId("Z"), new Point(10, 10), Side.EAST);
        FixedRouteValidator.Result result = validate(List.of(A, B), explicit(F1, "10,110 400,110", unknown, Q));

        assertEquals(List.of(
                Expect.error(DiagnosticCode.FIXED_END_UNRESOLVED, EdgeEnd.SOURCE, "Z"),
                Expect.error(DiagnosticCode.FIXED_ROUTE_ENDPOINT_MISMATCH, EdgeEnd.SOURCE),
                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")), summarize(result));
        assertEquals(List.of(F1), result.rejected());
    }

    // ---- 追加ケース ----

    @Test
    void 四方向で外向きは許容し辺に沿う移動と内向きは明示方向と矛盾する() {
        // 端から X へ進んで同じポートに戻る経路。明示するのは片端だけにして、端ごとに扱う
        for (Side side : Side.values()) {
            Endpoint port = portOn(side);
            for (EdgeEnd end : EdgeEnd.values()) {
                FixedEdge outward = oneWayExplicit(end, port, side, offset(port, side, +10, 0));
                FixedEdge tangent = oneWayExplicit(end, port, side, offset(port, side, 0, -10));
                FixedEdge inward = oneWayExplicit(end, port, side, offset(port, side, -10, 0));

                String label = side + " " + end;
                assertEquals(List.of(), summarize(validate(List.of(A), outward)), label + " 外向き");
                for (FixedEdge bad : List.of(tangent, inward)) {
                    List<Expect> found = summarize(validate(List.of(A), bad));

                    assertEquals(Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, end), found.get(0), label);
                    assertEquals(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A"), found.get(1),
                            label + " 帯または本体の中で折り返すので侵入にもなる");
                }
            }
        }
    }

    @Test
    void 斜めの外向きは傾きの大きさを問わず辺に沿う成分だけだと矛盾する() {
        // dx = 1, dy = -100 でも EAST。dx = 0, dy = -1 だと EAST ではない
        FixedEdge steep = explicit(F1, "100,110 101,10 400,110", P, Q);
        assertEquals(List.of(), summarize(validate(List.of(A, B), steep)));

        FixedEdge along = explicit(F2, "100,110 100,109 400,110", P, Q);
        List<Expect> found = summarize(validate(List.of(A, B), along));
        assertEquals(Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.SOURCE), found.get(0));
    }

    @Test
    void 終点だけが明示した方向と矛盾する場合を接続先の端として報告する() {
        // 接続元は未指定。Q の WEST へ明示的に入るべきところ、下 (400, 150) から辺に沿って入る
        FixedEdge edge = new FixedEdge(F1, route("100,110 300,110 300,150 400,150 400,110"),
                FixedEnd.unspecified(P), FixedEnd.explicit(Q, Side.WEST));

        FixedRouteValidator.Result result = validate(List.of(A, B), edge);

        assertEquals(List.of(
                Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.TARGET),
                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "B")), summarize(result));
        assertTrue(result.diagnostics().get(0).message().contains("(0.0, 40.0)"), "終点の一つ前の有効な点 − 終点");
    }

    @Test
    void 角のポートでは明示された辺を優先する() {
        // (100, 80) は A の北東の角。EAST にも NORTH にも属する
        Endpoint cornerEast = new Endpoint(new NodeId("A"), new Point(100, 80), Side.EAST);
        Endpoint cornerNorth = new Endpoint(new NodeId("A"), new Point(100, 80), Side.NORTH);

        // 斜め (dx > 0, dy < 0) はどちらの指定にも整合する
        assertEquals(List.of(), summarize(validate(List.of(A, B),
                explicit(F1, "100,80 110,70 400,110", cornerEast, Q))));
        assertEquals(List.of(), summarize(validate(List.of(A, B),
                explicit(F1, "100,80 110,70 400,110", cornerNorth, Q))));

        // 真右へ出る経路は EAST には整合し、NORTH には辺に沿う移動として矛盾する
        assertEquals(List.of(), summarize(validate(List.of(A, B),
                explicit(F2, "100,80 110,80 110,70 400,110", cornerEast, Q))));
        List<Expect> north = summarize(validate(List.of(A, B),
                explicit(F2, "100,80 110,80 110,70 400,110", cornerNorth, Q)));
        assertEquals(Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.SOURCE), north.get(0));
    }

    @Test
    void 小数座標で同一直線上の中間点は丸め誤差があっても折れとみなさない() {
        // A の幅を 100.1 にして、右端 (100.1) に接続点を置く。禁止領域の右端は 104.1。
        // 変位 (0.2, -0.2) と (0.6, -0.6) は倍精度では正確に 0.2, 0.6 にならないが、同一直線上の同方向である
        Node a = new Node(new NodeId("A"), new Rect(0, 80, 100.1, 60), 4);
        Endpoint p = new Endpoint(new NodeId("A"), new Point(100.1, 110.2), Side.EAST);

        FixedEdge straight = explicit(F1, "100.1,110.2 100.3,110.0 100.9,109.4 110.9,99.4 400,110", p, Q);

        assertEquals(List.of(), summarize(validate(List.of(a, B), straight)));

        // 3 番目の変位を (0.6, -0.5) にすると同じ方角 (右上) でも傾きが変わる。帯の中 (x < 104.1) なので A の警告
        FixedEdge bent = explicit(F2, "100.1,110.2 100.3,110.0 100.9,109.5 110,100 400,110", p, Q);

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")),
                summarize(validate(List.of(a, B), bent)));
    }

    @Test
    void 同一直線上の逆行は折り返しとして帯の中なら侵入になる() {
        // (100,110) → (102,110) → (101,110) → (110,110) → Q。102 から 101 へは逆向き (折り返し)。
        // そのあとの (101,110) → (110,110) は再び東向きだが、走査は逆行の時点で止まるので許容されない
        FixedRouteValidator.Result result = validate(List.of(A, B),
                explicit(F1, "100,110 102,110 101,110 110,110 400,110", P, Q));

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")), summarize(result));
    }

    @Nested
    class 同方向判定 {

        @Test
        void 外積と内積で同一直線上の同方向を判定する() {
            assertTrue(FixedRouteValidator.sameDirection(2, -2, 8, -8), "同じ傾きで進む");
            assertTrue(FixedRouteValidator.sameDirection(1, -10, 9, -90), "F02 と同じ傾きで進む");
            assertTrue(FixedRouteValidator.sameDirection(150, -70, 300, -140), "長さが違うだけ");
            // 逆行 (同一直線上で内積が負)
            assertFalse(FixedRouteValidator.sameDirection(2, 0, -2, 0));
            assertFalse(FixedRouteValidator.sameDirection(1, -10, -9, 90));
            // 同じ方角 (右上) でも傾きが違う
            assertFalse(FixedRouteValidator.sameDirection(2, -2, 8, -2));
            // 垂直
            assertFalse(FixedRouteValidator.sameDirection(0, -10, 10, 0));
        }

        @Test
        void 倍精度の丸め誤差は許容して目視できる折れは区別する() {
            double ax = 100.3 - 100.1;
            double ay = 110.0 - 110.2;
            double bx = 100.9 - 100.3;
            double by = 109.4 - 110.0;
            assertTrue(FixedRouteValidator.sameDirection(ax, ay, bx, by), "丸め誤差だけのずれ");
            assertFalse(FixedRouteValidator.sameDirection(ax, ay, bx, 109.5 - 110.0), "傾きが変わる");
            // 許容は相対。1e-9 rad 程度の折れは同一直線、1e-6 rad 程度の折れは折れとみなす
            assertTrue(FixedRouteValidator.sameDirection(1, 0, 1, 1e-10));
            assertFalse(FixedRouteValidator.sameDirection(1, 0, 1, 1e-6));
        }

        @Test
        void 外向きの成分は傾きの大きさを問わない() {
            assertTrue(FixedRouteValidator.outward(Side.EAST, 1e-14, -1e6));
            assertTrue(FixedRouteValidator.outward(Side.EAST, 1, -100));
            assertFalse(FixedRouteValidator.outward(Side.EAST, 0, -1));
            assertFalse(FixedRouteValidator.outward(Side.EAST, -1, 100));
            assertTrue(FixedRouteValidator.outward(Side.WEST, -1, 0));
            assertTrue(FixedRouteValidator.outward(Side.NORTH, 5, -0.1));
            assertTrue(FixedRouteValidator.outward(Side.SOUTH, 0, 0.1));
            assertFalse(FixedRouteValidator.outward(Side.SOUTH, 0, -0.1));
        }
    }

    @Test
    void 禁止領域の境界への一点接触と境界上の通過は診断なし() {
        // D [200, 100, 20, 20] の左下の角は (200, 120)。下辺は y = 120
        Obstacle d = new Obstacle("D", new Rect(200, 100, 20, 20), 0);

        FixedEdge corner = explicit(F1, "100,110 200,120 300,120 400,110", P, Q);
        assertEquals(List.of(), summarize(validate(List.of(A, B, d), corner)));

        FixedEdge along = explicit(F2, "100,110 150,120 300,120 400,110", P, Q);
        assertEquals(List.of(), summarize(validate(List.of(A, B, d), along)));
    }

    @Test
    void 抜けたあとの帯への再侵入を検出する() {
        FixedEdge reentry = explicit(F1, "100,110 150,110 102,110 102,60 350,60 350,110 400,110", P, Q);

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")),
                summarize(validate(List.of(A, B), reentry)));
    }

    @Test
    void 余白が重なる別ノード間の直進は到達を要求せず許容する() {
        // B を [102, 80, 100, 60] に置く。A の禁止領域の右端 104 と B の左端 98 が重なる
        Node bNear = new Node(new NodeId("B"), new Rect(102, 80, 100, 60), 4);
        Endpoint qNear = new Endpoint(new NodeId("B"), new Point(102, 110), Side.WEST);

        FixedRouteValidator.Result result = validate(List.of(A, bNear), explicit(F1, "100,110 102,110", P, qNear));

        assertEquals(List.of(), result.diagnostics());
    }

    @Test
    void 同じ辺の同じ図形への複数回の侵入と本体と余白への同時侵入は一つにまとめる() {
        // (100,110) → (90,110) は本体の内部、(90,110) → (105,110) は本体と帯を通る。A は 1 回だけ
        FixedRouteValidator.Result result = validate(List.of(A, B), explicit(F1, "100,110 90,110 105,110 400,110", P, Q));

        assertEquals(List.of(
                Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.SOURCE),
                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")), summarize(result));
    }

    @Test
    void 複数の図形への侵入は図形の入力順で一つの警告にまとめる() {
        // A の帯の中で折れ、そのあとラベル L1 [190, 94, 120, 32] を横切る
        Obstacle l1 = new Obstacle("L1", new Rect(190, 94, 120, 32), 4);
        Node n3 = new Node(new NodeId("N3"), new Rect(165, 70, 20, 20), 0);
        FixedEdge edge = explicit(F1, "100,110 102,110 102,100 150,100 200,110 310,110 400,110", P, Q);

        FixedRouteValidator.Result result = validate(List.of(A, B, l1, n3), edge);

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A", "L1")),
                summarize(result), "図形の入力順 (A, B, L1, N3)。経路上の順序ではない");
    }

    @Test
    void 正常_警告のみ_エラーの辺を混在させても順序と描画対象が定まる() {
        Obstacle l1 = new Obstacle("L1", new Rect(190, 94, 120, 32), 4);
        Node n3 = new Node(new NodeId("N3"), new Rect(165, 70, 20, 20), 0);
        FixedEdge normal = explicit(F1, "100,110 150,110 150,150 350,150 350,110 400,110", P, Q);
        FixedEdge warning = explicit(F2, "100,110 400,110", P, Q);
        FixedEdge error = explicit(F3, "100,110 100,60 300,60 400,110", P, Q);
        FixedEdge selfLoop = selfLoop(F4, "100,110 102,110 100,110");

        FixedRouteValidator.Result result = validate(List.of(A, B, l1, n3), normal, warning, error, selfLoop);

        assertEquals(List.of(
                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "L1"),
                Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.SOURCE),
                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A"),
                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")), summarize(result));
        assertEquals(List.of(F1, F2, F4), edgeIds(result.drawable()), "正常辺と警告辺は描画を続ける");
        assertEquals(List.of(F3), result.rejected());
        assertTrue(result.hasErrors());
        assertEquals(List.of(
                Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.SOURCE),
                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")),
                summarize(result.diagnosticsFor(F3)));
    }

    // ---- 08-4 警告の表示と描画継続 (テスト用の呼び出し側) ----

    @Test
    void 呼び出し側は警告を表示用の文面に整形し描画対象の点列を入力と完全一致で受け取る() {
        Obstacle l1 = new Obstacle("L1", new Rect(190, 94, 120, 32), 4);
        Node n3 = new Node(new NodeId("N3"), new Rect(165, 70, 20, 20), 0);
        FixedEdge both = explicit(F1, "100,110 250,40 400,110", P, Q);
        FixedEdge ok = explicit(F2, "100,110 150,110 150,150 350,150 350,110 400,110", P, Q);

        FixedRouteValidator.Result result = validate(List.of(A, B, l1, n3), both, ok);

        // F01 の斜線は x ≈ 143 で y = 90 (L1 の禁止領域の上端) を下回り、L1 には触れない。
        // N3 [165, 70, 20, 20] の本体は横切る。表示層 (cli) は未実装なので、呼び出し側で文面を組み立てる
        List<String> lines = result.diagnostics().stream().map(Diagnostic::display).toList();
        assertEquals(List.of("WARNING　図 D1 の辺 F1 が禁止領域 N3 を通過しています。指定経路を維持します。"), lines);

        // 描画処理への受け渡し。点数・順序・座標が入力と完全一致
        List<List<Point>> handedOff = new ArrayList<>();
        for (FixedEdge edge : result.drawable()) {
            handedOff.add(new ArrayList<>(edge.route().points()));
        }
        assertEquals(List.of(both.route().points(), ok.route().points()), handedOff);
        assertEquals(List.of(F1, F2), edgeIds(result.drawable()));
    }

    @Test
    void 検査はFIXEDをAUTOのedgesに加えず固定経路の回避用の型は元の点列を保つ() {
        FixedEdge edge = explicit(F1, "100,110 250,40 400,110", P, Q);
        FixedRouteValidator.Result result = validate(List.of(A, B), edge);

        FixedRoute fixedRoute = result.drawable().get(0).toFixedRoute();
        assertEquals(F1, fixedRoute.edgeId());
        assertSame(edge.route(), fixedRoute.route(), "点列を作り直さない");
    }

    // ---- 型の構築時検査 ----

    @Nested
    class 型の検査 {

        @Test
        void FixedEnd_明示した方向は解決済みの辺と一致しなければならない() {
            assertThrows(IllegalArgumentException.class, () -> FixedEnd.explicit(P, Side.NORTH));
            assertDoesNotThrow(() -> FixedEnd.explicit(P, Side.EAST));
            assertTrue(FixedEnd.explicit(P, Side.EAST).isDirectionExplicit());
            assertFalse(FixedEnd.unspecified(P).isDirectionExplicit());
            assertEquals(Optional.of(Side.EAST), FixedEnd.explicit(P, Side.EAST).explicitDirection());
            assertThrows(NullPointerException.class, () -> new FixedEnd(null, Optional.empty()));
            assertThrows(NullPointerException.class, () -> new FixedEnd(P, null));
        }

        @Test
        void Request_は空白の図ID_null_重複する図形ID_重複するエッジIDを拒否する() {
            assertThrows(IllegalArgumentException.class,
                    () -> new FixedRouteValidator.Request(" ", List.of(A), List.of()));
            assertThrows(NullPointerException.class,
                    () -> new FixedRouteValidator.Request(DIAGRAM, null, List.of()));
            assertThrows(NullPointerException.class,
                    () -> new FixedRouteValidator.Request(DIAGRAM, List.of(A), null));
            assertThrows(NullPointerException.class,
                    () -> new FixedRouteValidator.Request(DIAGRAM, Arrays.asList(A, null), List.of()));
            assertThrows(IllegalArgumentException.class,
                    () -> new FixedRouteValidator.Request(DIAGRAM, List.of(A, new Obstacle("A", A_BODY, 0)), List.of()));
            FixedEdge edge = explicit(F1, "100,110 400,110", P, Q);
            assertThrows(IllegalArgumentException.class,
                    () -> new FixedRouteValidator.Request(DIAGRAM, List.of(A), List.of(edge, edge)));
            assertThrows(UnsupportedOperationException.class,
                    () -> new FixedRouteValidator.Request(DIAGRAM, List.of(A), List.of()).edges().clear());
        }

        @Test
        void Result_は他の図の診断と重複する描画可能な辺を拒否する() {
            List<FixedEdge> edges = List.of(explicit(F1, "100,110 400,110", P, Q));
            Diagnostic foreign = new Diagnostic(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, Severity.ERROR, "D2", F1,
                    Optional.empty(), List.of(), "x");
            assertThrows(IllegalArgumentException.class,
                    () -> new FixedRouteValidator.Result(DIAGRAM, edges, List.of(foreign)));
            assertThrows(IllegalArgumentException.class,
                    () -> new FixedRouteValidator.Result(DIAGRAM, List.of(edges.get(0), edges.get(0)), List.of()));
            assertThrows(UnsupportedOperationException.class,
                    () -> new FixedRouteValidator.Result(DIAGRAM, edges, List.of()).drawable().clear());
        }

        @Test
        void Diagnostic_はnullと空白を拒否し対象IDは不変で表示の文面は重大度_図_辺_原因の順に組む() {
            assertThrows(IllegalArgumentException.class,
                    () -> new Diagnostic(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, Severity.ERROR, "", F1,
                            Optional.empty(), List.of(), "x"));
            assertThrows(IllegalArgumentException.class,
                    () -> new Diagnostic(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, Severity.ERROR, DIAGRAM, F1,
                            Optional.empty(), List.of(), " "));
            assertThrows(NullPointerException.class,
                    () -> new Diagnostic(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, Severity.ERROR, DIAGRAM, F1,
                            null, List.of(), "x"));
            Diagnostic d = new Diagnostic(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, Severity.WARNING, DIAGRAM, F1,
                    Optional.empty(), List.of("L1", "N3"), "辺 F1 が禁止領域 L1、N3 を通過しています。指定経路を維持します。");
            assertEquals("WARNING　図 D1 の辺 F1 が禁止領域 L1、N3 を通過しています。指定経路を維持します。", d.display());
            assertFalse(d.isError());
            assertTrue(new Diagnostic(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, Severity.ERROR, DIAGRAM, F1,
                    Optional.empty(), List.of(), "x").isError());
            assertThrows(UnsupportedOperationException.class, () -> d.subjectIds().add("B"));
        }

        @Test
        void validate_はnullを拒否する() {
            assertThrows(NullPointerException.class, () -> FixedRouteValidator.validate(null));
        }

        @Test
        void 図形の一覧が空でも接続先が解決できないことだけを報告する() {
            FixedRouteValidator.Result result = validate(List.of(), explicit(F1, "100,110 400,110", P, Q));

            assertEquals(List.of(
                    Expect.error(DiagnosticCode.FIXED_END_UNRESOLVED, EdgeEnd.SOURCE, "A"),
                    Expect.error(DiagnosticCode.FIXED_END_UNRESOLVED, EdgeEnd.TARGET, "B")), summarize(result));
        }

        @Test
        void 固定経路がなければ診断も描画対象もない() {
            FixedRouteValidator.Result result = validate(List.of(A, B));

            assertEquals(List.of(), result.diagnostics());
            assertEquals(List.of(), result.drawable());
            assertFalse(result.hasErrors());
        }
    }

    // ---- helpers ----

    private static FixedRouteValidator.Result validate(List<? extends RoutingShape> shapes, FixedEdge... edges) {
        return FixedRouteValidator.validate(new FixedRouteValidator.Request(DIAGRAM, shapes, List.of(edges)));
    }

    /** 両端の接続方向を明示した辺。 */
    private static FixedEdge explicit(EdgeId edgeId, String points, Endpoint source, Endpoint target) {
        return new FixedEdge(edgeId, route(points), FixedEnd.explicit(source, source.side()),
                FixedEnd.explicit(target, target.side()));
    }

    /** 始点・終点とも同じポートに戻る自己ループ。両端の方向を明示する。 */
    private static FixedEdge selfLoop(EdgeId edgeId, String points) {
        return new FixedEdge(edgeId, route(points), FixedEnd.explicit(P, Side.EAST), FixedEnd.explicit(P, Side.EAST));
    }

    /** {@code port} から {@code next} へ進んで {@code port} に戻る 3 点の経路。{@code end} だけ方向を明示する。 */
    private static FixedEdge oneWayExplicit(EdgeEnd end, Endpoint port, Side side, Point next) {
        Polyline route = Polyline.of(port.position(), next, port.position());
        FixedEnd explicitEnd = FixedEnd.explicit(port, side);
        FixedEnd unspecifiedEnd = FixedEnd.unspecified(port);
        return end == EdgeEnd.SOURCE
                ? new FixedEdge(F1, route, explicitEnd, unspecifiedEnd)
                : new FixedEdge(F1, route, unspecifiedEnd, explicitEnd);
    }

    /** A の本体 [0, 80, 100, 60] の {@code side} 側の辺の中央にある接続点。 */
    private static Endpoint portOn(Side side) {
        return switch (side) {
            case NORTH -> new Endpoint(new NodeId("A"), new Point(50, 80), Side.NORTH);
            case EAST -> P;
            case SOUTH -> new Endpoint(new NodeId("A"), new Point(50, 140), Side.SOUTH);
            case WEST -> new Endpoint(new NodeId("A"), new Point(0, 110), Side.WEST);
        };
    }

    /**
     * {@code port} から {@code side} の外向きに {@code along}、辺に沿って (時計回りに) {@code across} だけ進んだ点。
     */
    private static Point offset(Endpoint port, Side along, int alongPx, int acrossPx) {
        double x = port.position().x();
        double y = port.position().y();
        return switch (along) {
            case NORTH -> new Point(x + acrossPx, y - alongPx);
            case EAST -> new Point(x + alongPx, y + acrossPx);
            case SOUTH -> new Point(x - acrossPx, y + alongPx);
            case WEST -> new Point(x - alongPx, y - acrossPx);
        };
    }

    private static List<Expect> summarize(FixedRouteValidator.Result result) {
        return summarize(result.diagnostics());
    }

    private static List<Expect> summarize(List<Diagnostic> diagnostics) {
        return diagnostics.stream().map(Expect::summarize).toList();
    }

    private static List<EdgeId> edgeIds(List<FixedEdge> edges) {
        return edges.stream().map(FixedEdge::edgeId).toList();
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
