package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.application.RoutingPlan.FixedGroup;
import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.layout.ConnectionPoint;
import io.github.tsuyoshioiwa.pdk.layout.EdgeSpec;
import io.github.tsuyoshioiwa.pdk.layout.LayoutPosition;
import io.github.tsuyoshioiwa.pdk.layout.LayoutResult;
import io.github.tsuyoshioiwa.pdk.layout.PlacedContainer;
import io.github.tsuyoshioiwa.pdk.layout.PlacedEdge;
import io.github.tsuyoshioiwa.pdk.layout.PlacedShape;
import io.github.tsuyoshioiwa.pdk.layout.PointSpec;
import io.github.tsuyoshioiwa.pdk.layout.RoutingMode;
import io.github.tsuyoshioiwa.pdk.layout.ShapeKind;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.validation.FixedEdge;
import io.github.tsuyoshioiwa.pdk.validation.FixedRouteValidator.Request;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * FIXED 検査のゲートをプロセスなしで試験する (ADR-0020 決定3、ADR-0022 決定2 の工程 4 と決定4、ADR-0023 決定1)。
 * 期待値は手計算で、本番判定から生成していない。FIXED 検査そのものの期待値の由来は
 * {@code FixedRouteValidatorTest} (F01〜F12) と ADR-0010 の A01〜A05。
 *
 * <p>共通例 P1 (docs/plans/14-15-implementation-plan.md) の図形は {@code RoutingPlannerTest} と同じ。
 * Pool P [200, 100, 400, 300] (コンテナ、z = −100)、注釈 N [650, 100, 60, 20] (−15)、Task T [0, 200, 100, 60] と
 * U [700, 200, 100, 60] (ともに 0)、余白は 4。禁止領域は T が [-4, 196, 108, 68]、U が [696, 196, 108, 68]、
 * N が [646, 96, 68, 28]。T.EAST (100, 230)、T.SOUTH (50, 260)、U.WEST (700, 230)、U.SOUTH (750, 260)、
 * P.WEST (200, 250)、P.EAST (600, 250)、N.EAST (710, 110)。
 *
 * <p>もう 1 つの基準図は A = [0, 80, 100, 60]、B = [400, 80, 100, 60]、注釈 N1 (余白 4)。P = (100, 110) は A の EAST、
 * Q = (400, 110) は B の WEST。禁止領域は A が [-4, 76, 108, 68] (右端 104)、B が [396, 76, 108, 68] (左端 396)。
 */
class FixedGateTest {

    private static final String DIAGRAM = "D1";
    private static final String INTRUSION = "FIXED_FORBIDDEN_AREA_INTRUSION";
    private static final String DIRECTION_MISMATCH = "FIXED_DIRECTION_MISMATCH";
    private static final String NO_SEGMENT = "FIXED_ROUTE_NO_SEGMENT";
    private static final String UNRESOLVED = "FIXED_END_UNRESOLVED";
    private static final String OFF_EDGE = "FIXED_END_OFF_EDGE";

    // ---------------------------------------------------------------- 共通例 P1 の図形

    private static final String P = "P";
    private static final String N = "N";
    private static final String T = "T";
    private static final String U = "U";
    private static final Rect P_BODY = new Rect(200, 100, 400, 300);
    private static final Rect N_BODY = new Rect(650, 100, 60, 20);
    private static final Rect T_BODY = new Rect(0, 200, 100, 60);
    private static final Rect U_BODY = new Rect(700, 200, 100, 60);
    private static final ConnectionPoint T_EAST = ConnectionPoint.at(T_BODY, Side.EAST);
    private static final ConnectionPoint T_SOUTH = ConnectionPoint.at(T_BODY, Side.SOUTH);
    private static final ConnectionPoint U_WEST = ConnectionPoint.at(U_BODY, Side.WEST);
    private static final ConnectionPoint U_SOUTH = ConnectionPoint.at(U_BODY, Side.SOUTH);
    private static final ConnectionPoint P_WEST = ConnectionPoint.at(P_BODY, Side.WEST);
    private static final ConnectionPoint P_EAST = ConnectionPoint.at(P_BODY, Side.EAST);
    private static final ConnectionPoint N_EAST = ConnectionPoint.at(N_BODY, Side.EAST);

    // ---------------------------------------------------------------- A / B の図形

    private static final String A = "A";
    private static final String B = "B";
    private static final String N1 = "N1";
    private static final Rect A_BODY = new Rect(0, 80, 100, 60);
    private static final Rect B_BODY = new Rect(400, 80, 100, 60);
    private static final ConnectionPoint A_EAST = ConnectionPoint.at(A_BODY, Side.EAST);
    private static final ConnectionPoint B_WEST = ConnectionPoint.at(B_BODY, Side.WEST);

    /** 診断の比較に使う要約 (重大度、コード、対象)。文は validation のもので、ここでは比較しない。 */
    private record D(Severity severity, String code, List<String> targetIds) {

        static D error(String code, String... targets) {
            return new D(Severity.ERROR, code, List.of(targets));
        }

        static D warning(String code, String... targets) {
            return new D(Severity.WARNING, code, List.of(targets));
        }

        static D of(BuildDiagnostic diagnostic) {
            return new D(diagnostic.severity(), diagnostic.code(), diagnostic.targetIds());
        }

        static List<D> all(List<BuildDiagnostic> diagnostics) {
            assertTrue(diagnostics.stream().allMatch(d -> d.phase() == Phase.FIXED_VALIDATION),
                    "phase はすべて FIXED_VALIDATION");
            assertTrue(diagnostics.stream().noneMatch(d -> d.message().isBlank()), "文言は空白でない");
            return diagnostics.stream().map(D::of).toList();
        }
    }

    /**
     * 辺 1 本のテストデータ。配置結果の辺 ({@link PlacedEdge}) と、そこへ配置されるはずの辺の配置指定
     * ({@link EdgeSpec}) を同じ引数から作る。{@code sourceSide} / {@code targetSide} が null なら利用者が明示していない
     * (layout が {@code from} / {@code to} の向きを決めた) ことを表す。
     */
    private record Flow(String id, String source, ConnectionPoint from, String target, ConnectionPoint to,
                        RoutingMode mode, List<Point> points, Side sourceSide, Side targetSide) {

        static Flow fixed(String id, String source, ConnectionPoint from, String target, ConnectionPoint to,
                          List<Point> points) {
            return new Flow(id, source, from, target, to, RoutingMode.FIXED, points, null, null);
        }

        /** 両端の接続方向を明示した FIXED。接続点は明示した辺の中央 (layout が明示を最優先するのと同じ)。 */
        static Flow fixedExplicit(String id, String source, Rect sourceBody, Side sourceSide, String target,
                                  Rect targetBody, Side targetSide, List<Point> points) {
            return new Flow(id, source, ConnectionPoint.at(sourceBody, sourceSide), target,
                    ConnectionPoint.at(targetBody, targetSide), RoutingMode.FIXED, points, sourceSide, targetSide);
        }

        static Flow auto(String id, String source, ConnectionPoint from, String target, ConnectionPoint to) {
            return new Flow(id, source, from, target, to, RoutingMode.AUTO, List.of(), null, null);
        }

        Flow withPoints(List<Point> other) {
            return new Flow(id, source, from, target, to, mode, other, sourceSide, targetSide);
        }

        Flow withTarget(ConnectionPoint other) {
            return new Flow(id, source, from, target, other, mode, points, sourceSide, targetSide);
        }

        PlacedEdge placed() {
            return new PlacedEdge(id, source, target, from, to, mode, points);
        }

        EdgeSpec spec() {
            List<PointSpec> specs = points.stream().map(p -> new PointSpec(null, new LayoutPosition.Absolute(p))).toList();
            return new EdgeSpec(id, source, target, sourceSide, targetSide, mode, specs);
        }
    }

    /** 図 1 つ分のテストデータ。配線計画とゲートの入力を同じ辺から組む。 */
    private record Figure(List<PlacedContainer> containers, List<PlacedShape> shapes, List<Flow> flows,
                          Map<String, Integer> shapeZ, double margin, Map<String, Integer> edgeZ) {

        List<PlacedEdge> placed() {
            return flows.stream().map(Flow::placed).toList();
        }

        List<EdgeSpec> specs() {
            return flows.stream().map(Flow::spec).toList();
        }

        Map<String, Double> margins() {
            Map<String, Double> margins = new LinkedHashMap<>();
            for (String id : shapeZ.keySet()) {
                margins.put(id, margin);
            }
            return margins;
        }

        RoutingPlan plan() {
            return RoutingPlanner.plan(new RoutingPlanInput(
                    new LayoutResult(containers, shapes, placed(), List.of()), shapeZ, margins(), edgeZ));
        }

        FixedGateInput input() {
            return new FixedGateInput(DIAGRAM, plan(), specs());
        }

        /** グループごとの辺 ID の列 (グループ間は最小辺 ID 順)。 */
        List<List<String>> fixedGroupIds() {
            return plan().fixedGroups().stream()
                    .map(g -> g.edgeIds().stream().map(EdgeId::value).toList()).toList();
        }
    }

    private static PlacedShape rectangle(String id, Rect body) {
        return new PlacedShape(id, null, body, ShapeKind.RECTANGLE);
    }

    /** P1 の図形 (Pool・注釈・Task 2 つ)。辺は呼び出し側が渡す。 */
    private static Figure p1(List<Flow> flows, Map<String, Integer> edgeZ) {
        List<PlacedContainer> containers = List.of(new PlacedContainer(P, null, P_BODY));
        List<PlacedShape> shapes = List.of(rectangle(N, N_BODY), rectangle(T, T_BODY), rectangle(U, U_BODY));
        Map<String, Integer> shapeZ = new LinkedHashMap<>();
        shapeZ.put(P, -100);
        shapeZ.put(N, -15);
        shapeZ.put(T, 0);
        shapeZ.put(U, 0);
        return new Figure(containers, shapes, flows, shapeZ, 4, edgeZ);
    }

    /** A・B と、注釈 ({@code annotation} が null なら置かない)。図形はすべて z = 0。 */
    private static Figure ab(Rect annotation, List<Flow> flows, Map<String, Integer> edgeZ) {
        List<PlacedShape> shapes = new ArrayList<>(List.of(rectangle(A, A_BODY), rectangle(B, B_BODY)));
        Map<String, Integer> shapeZ = new LinkedHashMap<>();
        shapeZ.put(A, 0);
        shapeZ.put(B, 0);
        if (annotation != null) {
            shapes.add(rectangle(N1, annotation));
            shapeZ.put(N1, 0);
        }
        return new Figure(List.of(), shapes, flows, shapeZ, 4, edgeZ);
    }

    /** 辺 ID → z を順に組む。 */
    private static Map<String, Integer> z(Object... pairs) {
        Map<String, Integer> z = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            z.put((String) pairs[i], (Integer) pairs[i + 1]);
        }
        return z;
    }

    private static List<String> edgeIdsOf(Map<EdgeId, Polyline> routes) {
        return routes.keySet().stream().map(EdgeId::value).toList();
    }

    private static Map<String, Node> nodesById(List<Node> nodes) {
        Map<String, Node> byId = new HashMap<>();
        for (Node node : nodes) {
            byId.put(node.id().value(), node);
        }
        return byId;
    }

    private static final Comparator<EdgeId> BY_VALUE = Comparator.comparing(EdgeId::value);

    // ---------------------------------------------------------------- 受入 1. 障害物集合ごとの検査

    @Test
    void 共通例P1_flow_002の要求はFixedGroupのNodeをそのまま使い_N_T_UがtrueでPがfalse() {
        Flow flow002 = Flow.fixed("flow-002", T, T_EAST, U, U_WEST, List.of(new Point(400, 180)));
        Figure figure = p1(List.of(flow002), z("flow-002", -20));
        RoutingPlan plan = figure.plan();
        FixedGateInput input = new FixedGateInput(DIAGRAM, plan, figure.specs());

        List<Request> requests = FixedGate.requests(input);

        assertEquals(1, requests.size(), "FIXED のグループは 1 つなので要求も 1 つ");
        Request request = requests.get(0);
        FixedGroup group = plan.fixedGroups().get(0);
        assertEquals(DIAGRAM, request.diagramId());
        assertEquals(Set.of(N, T, U), group.obstacleIds(), "前提: flow-002 (z = −20) の障害物集合 {N, T, U}");
        // nodes は FixedGroup のものをそのまま (true の障害物と false の接続対象の両方)。要素は同じインスタンス
        assertEquals(group.nodes(), request.nodes());
        for (int i = 0; i < group.nodes().size(); i++) {
            assertSame(group.nodes().get(i), request.nodes().get(i));
        }
        assertEquals(List.of(N, P, T, U), request.nodes().stream().map(node -> node.id().value()).toList());
        Map<String, Node> nodes = nodesById(request.nodes());
        assertTrue(nodes.get(N).obstacle(), "N: −15 > −20 (端点にならない注釈も障害物)");
        assertFalse(nodes.get(P).obstacle(), "P: −100 > −20 は偽 (通過可能な Pool)");
        assertTrue(nodes.get(T).obstacle(), "T: 0 > −20 (接続元も例外ではない)");
        assertTrue(nodes.get(U).obstacle(), "U: 0 > −20 (接続先も例外ではない)");
        assertEquals(1, request.edges().size());
        assertEquals("flow-002", request.edges().get(0).edgeId().value());
    }

    @Test
    void 共通例P1_flow_002は診断なしでゲートが開き_折れ点の前後に接続点を一度ずつ加えた経路を返す() {
        Point bend = new Point(400, 180);
        Flow flow002 = Flow.fixed("flow-002", T, T_EAST, U, U_WEST, List.of(bend));
        Figure figure = p1(List.of(flow002), z("flow-002", -20));

        FixedGateResult result = FixedGate.check(figure.input());

        assertEquals(List.of(), result.diagnostics());
        assertTrue(result.proceeds());
        assertEquals(List.of("flow-002"), edgeIdsOf(result.routes()));
        Polyline route = result.routes().get(new EdgeId("flow-002"));
        assertEquals(List.of(new Point(100, 230), new Point(400, 180), new Point(700, 230)), route.points(),
                "始点 → 折れ点 → 終点。折れ点 1 つなので 3 点 (端点を二重に挿入しない)");
        assertSame(T_EAST.point(), route.points().get(0), "始点は接続点そのもの");
        assertSame(bend, route.points().get(1), "折れ点は配置結果の点そのもの");
        assertSame(U_WEST.point(), route.points().get(2), "終点は接続点そのもの");
    }

    @Test
    void 共通例P1_Nの本体を横切るflow_002はNの警告だけを出し_Pの内部を通っても警告にならない() {
        // (100, 230) → (680, 110): x = 646 で y ≈ 117.0。N の禁止領域 [646, 96, 68, 28] の内部 (本体も) を通る。
        // 同じ区間は P [200, 100, 400, 300] の内部も通るが、P は false なので禁止領域を持たない
        Flow crossing = Flow.fixed("flow-002", T, T_EAST, U, U_WEST,
                List.of(new Point(680, 110), new Point(680, 230)));
        Figure figure = p1(List.of(crossing), z("flow-002", -20));

        FixedGateResult result = FixedGate.check(figure.input());

        assertEquals(List.of(D.warning(INTRUSION, "flow-002", N)), D.all(result.diagnostics()));
        assertTrue(result.proceeds(), "侵入の警告だけなので続行する");
        assertEquals(List.of(new Point(100, 230), new Point(680, 110), new Point(680, 230), new Point(700, 230)),
                result.routes().get(new EdgeId("flow-002")).points(), "警告でも点列は変更しない");
    }

    @Test
    void 共通例P1_接続元Tの余白の中で折れるflow_002はTの警告になる_端点の図形もtrueなら余白を検査する() {
        // (102, 230) は T の帯の中 (100 < x < 104)。そこで折れると退出の許容が外れる。
        // U には西から真直ぐ入るので U は警告にならない
        Flow bending = Flow.fixed("flow-002", T, T_EAST, U, U_WEST, List.of(
                new Point(102, 230), new Point(102, 260), new Point(690, 260), new Point(690, 230)));
        Figure figure = p1(List.of(bending), z("flow-002", -20));

        FixedGateResult result = FixedGate.check(figure.input());

        assertEquals(List.of(D.warning(INTRUSION, "flow-002", T)), D.all(result.diagnostics()));
        assertTrue(result.proceeds());
    }

    @Test
    void 異なるzのFIXED_2本が同じ図形の本体を横切ると_図形のzより下の辺だけに侵入警告が出る_警告の対象は辺だけ() {
        // F06 (注釈の本体を横切ると注釈の警告) を 2 辺で。N1 の z = 0、F1 の z = −1 (N1 は障害物)、F2 の z = 1 (すべて通過可能)
        Rect annotation = new Rect(190, 94, 120, 32);
        Flow f1 = Flow.fixedExplicit("F1", A, A_BODY, Side.EAST, B, B_BODY, Side.WEST, List.of());
        Flow f2 = Flow.fixedExplicit("F2", A, A_BODY, Side.EAST, B, B_BODY, Side.WEST, List.of());

        Figure lowerF1 = ab(annotation, List.of(f1, f2), z("F1", -1, "F2", 1));
        assertEquals(List.of(List.of("F1"), List.of("F2")), lowerF1.fixedGroupIds(), "前提: 集合が違うので 2 グループ");
        assertEquals(List.of(Set.of(A, B, N1), Set.of()),
                lowerF1.plan().fixedGroups().stream().map(FixedGroup::obstacleIds).toList(),
                "前提: F2 (z = 1) は A・B・N1 (z = 0) すべてを通過できる");
        FixedGateResult first = FixedGate.check(lowerF1.input());
        assertEquals(List.of(D.warning(INTRUSION, "F1", N1)), D.all(first.diagnostics()), "z = −1 の F1 だけが警告");
        assertTrue(first.proceeds());
        assertEquals(List.of("F1", "F2"), edgeIdsOf(first.routes()), "警告だけなので両方の経路を返す");
        assertEquals(List.of(new Point(100, 110), new Point(400, 110)), first.routes().get(new EdgeId("F2")).points());

        // z を入れ替える。同じ点列でも、今度は F2 だけが警告になる
        Figure lowerF2 = ab(annotation, List.of(f1, f2), z("F1", 1, "F2", -1));
        FixedGateResult swapped = FixedGate.check(lowerF2.input());
        assertEquals(List.of(D.warning(INTRUSION, "F2", N1)), D.all(swapped.diagnostics()), "警告の対象 (辺) だけが変わる");
        assertEquals(first.routes(), swapped.routes(), "経路は同じ");
        assertTrue(swapped.proceeds());
    }

    @Test
    void trueの図形の余白だけを横切るFIXEDは警告になり_通過可能な辺は同じ経路でも余白を検査しない() {
        // F07 (注釈の余白だけを横切る)。本体 [190, 112, 120, 32] の上端は 112、禁止領域の上端は 108。y = 110 は帯の中
        Rect annotation = new Rect(190, 112, 120, 32);
        Flow f1 = Flow.fixedExplicit("F1", A, A_BODY, Side.EAST, B, B_BODY, Side.WEST, List.of());
        Flow f2 = Flow.fixedExplicit("F2", A, A_BODY, Side.EAST, B, B_BODY, Side.WEST, List.of());

        FixedGateResult result = FixedGate.check(ab(annotation, List.of(f1, f2), z("F1", -1, "F2", 1)).input());

        assertEquals(List.of(D.warning(INTRUSION, "F1", N1)), D.all(result.diagnostics()),
                "F1 (z = −1) は N1 の余白を検査する。F2 (z = 1) は N1 が false なので余白を使わない");
        assertTrue(result.proceeds());
    }

    @Test
    void 通過可能なPoolを端点にするFIXEDはPoolの内部を通っても警告にならない_接続点の検査はfalseでも行う() {
        // P (z = −100) は flow-010 (z = −10) にとって通過可能。T.EAST から P の内部を横切って P.EAST の外周で終わる
        Flow through = Flow.fixed("flow-010", T, T_EAST, P, P_EAST, List.of());
        FixedGateResult passable = FixedGate.check(p1(List.of(through), z("flow-010", -10)).input());

        assertEquals(List.of(), passable.diagnostics(), "false の Pool は禁止領域を持たない");
        assertTrue(passable.proceeds());
        assertEquals(List.of(new Point(100, 230), new Point(600, 250)),
                passable.routes().get(new EdgeId("flow-010")).points(), "折れ点なしの FIXED は 2 点");

        // 接続点が P の EAST 辺上にない (x = 601)。通過可否にかかわらず辺上の判定はする (ADR-0020 決定1)
        Flow offEdge = through.withTarget(new ConnectionPoint(new Point(601, 250), Side.EAST));
        FixedGateResult off = FixedGate.check(p1(List.of(offEdge), z("flow-010", -10)).input());

        assertEquals(List.of(D.error(OFF_EDGE, "flow-010", P)), D.all(off.diagnostics()));
        assertFalse(off.proceeds(), "ERROR なので探索へ進まない");
        assertEquals(Map.of(), off.routes(), "ERROR があれば確定経路を返さない");
    }

    @Test
    void 障害物がないFIXEDは空集合のグループで検査し_侵入の警告は出ない_端点と方向の検査は同じに行う() {
        // すべての図形 (z ≤ 0) より前面の FIXED (z = 1)。A の余白の中で折れても警告にならない
        Flow bending = Flow.fixedExplicit("F1", A, A_BODY, Side.EAST, B, B_BODY, Side.WEST,
                List.of(new Point(102, 110), new Point(102, 60), new Point(300, 60)));
        Figure figure = ab(null, List.of(bending), z("F1", 1));
        assertEquals(List.of(Set.of()), figure.plan().fixedGroups().stream().map(FixedGroup::obstacleIds).toList(),
                "前提: 空集合のグループ");

        FixedGateResult result = FixedGate.check(figure.input());

        assertEquals(List.of(), result.diagnostics());
        assertTrue(result.proceeds());
        assertEquals(List.of("F1"), edgeIdsOf(result.routes()));

        // 禁止領域がなくても、明示方向との矛盾は ERROR
        Flow north = Flow.fixedExplicit("F1", A, A_BODY, Side.EAST, B, B_BODY, Side.WEST,
                List.of(new Point(100, 60), new Point(300, 60)));
        FixedGateResult mismatch = FixedGate.check(ab(null, List.of(north), z("F1", 1)).input());
        assertEquals(List.of(D.error(DIRECTION_MISMATCH, "F1")), D.all(mismatch.diagnostics()));
        assertFalse(mismatch.proceeds());
    }

    // ---------------------------------------------------------------- 受入 2. 診断の収集

    @Test
    void 複数の形式不成立と明示方向の矛盾を_1辺で複数_複数の辺とグループで同時に収集する() {
        // A / B は z = 0。z = −1 の辺は {A, B}、z = 1 の辺は空集合
        Flow f1 = Flow.fixedExplicit("F1", A, A_BODY, Side.EAST, B, B_BODY, Side.WEST,
                List.of(new Point(100, 60), new Point(300, 60)));                       // F04: 方向 SOURCE + A の警告
        Flow f2 = Flow.fixed("F2", A, A_EAST, A, A_EAST, List.of());                    // 自己ループ、全区間の長さ 0
        Flow f5 = new Flow("F5", A, A_EAST, B, B_WEST, RoutingMode.FIXED,
                List.of(new Point(400, 60)), null, Side.WEST);                          // 終点だけ WEST を明示、上から入る
        Flow f6 = Flow.fixedExplicit("F6", A, A_BODY, Side.EAST, B, B_BODY, Side.WEST,
                List.of(new Point(100, 60), new Point(300, 60)));                       // F1 と同じ点列だが空集合
        Flow f7 = new Flow("F7", "Z", new ConnectionPoint(new Point(300, 110), Side.EAST), B, B_WEST,
                RoutingMode.FIXED, List.of(new Point(300, 60)), Side.EAST, null);       // 未知のノード + 明示方向の矛盾
        Figure figure = ab(null, List.of(f1, f2, f5, f6, f7), z("F1", -1, "F2", -1, "F5", -1, "F6", 1, "F7", -1));
        assertEquals(List.of(List.of("F1", "F2", "F5", "F7"), List.of("F6")), figure.fixedGroupIds(),
                "前提: {A, B} のグループが先、空集合のグループが後");

        FixedGateResult result = FixedGate.check(figure.input());

        // 収集順はグループ (最小辺 ID 順) → 辺 ID 順 → 検査の順。ERROR がある辺でも止めず、他の辺も検査する
        assertEquals(List.of(
                D.error(DIRECTION_MISMATCH, "F1"), D.warning(INTRUSION, "F1", A),
                D.error(NO_SEGMENT, "F2"),
                D.error(DIRECTION_MISMATCH, "F5"), D.warning(INTRUSION, "F5", B),
                D.error(UNRESOLVED, "F7", "Z"), D.error(DIRECTION_MISMATCH, "F7"),
                D.error(DIRECTION_MISMATCH, "F6")), D.all(result.diagnostics()));
        assertEquals(6, result.diagnostics().stream().filter(BuildDiagnostic::isError).count());
        assertEquals(2, result.diagnostics().stream().filter(d -> d.severity() == Severity.WARNING).count());
        assertFalse(result.proceeds(), "ERROR が 1 件でもあれば探索へ進まない");
        assertEquals(Map.of(), result.routes(), "ERROR があれば確定経路を返さない (警告だけの辺も含めて)");

        // 整列は呼び出し側が 1 回行う。ERROR が先、同じ辺では対象のリスト順 (F7 は [F7] < [F7, Z])
        assertEquals(List.of(
                D.error(DIRECTION_MISMATCH, "F1"), D.error(NO_SEGMENT, "F2"), D.error(DIRECTION_MISMATCH, "F5"),
                D.error(DIRECTION_MISMATCH, "F6"), D.error(DIRECTION_MISMATCH, "F7"), D.error(UNRESOLVED, "F7", "Z"),
                D.warning(INTRUSION, "F1", A), D.warning(INTRUSION, "F5", B)),
                D.all(Diagnostics.sorted(result.diagnostics())));
    }

    @Test
    void 許される斜線と折れ点なしは診断なし_警告だけの辺は座標を変えずに経路として返す() {
        // F01: 斜めの退出と進入 (注釈 [190, 94, 120, 32] の帯 (y ≥ 90) には入らない。x = 186 で y ≈ 69.9)
        Point bend1 = new Point(250, 40);
        Flow diagonal = Flow.fixedExplicit("F1", A, A_BODY, Side.EAST, B, B_BODY, Side.WEST, List.of(bend1));
        // 折れ点なしの FIXED。両端は明示するが接続点は layout が解決したものと同じ
        Flow straight = Flow.fixedExplicit("F2", A, A_BODY, Side.EAST, B, B_BODY, Side.WEST, List.of());

        Figure noAnnotation = ab(null, List.of(diagonal, straight), z("F1", -1, "F2", -1));
        FixedGateResult clean = FixedGate.check(noAnnotation.input());

        assertEquals(List.of(), clean.diagnostics(), "斜線も折れ点なしも診断なし");
        assertTrue(clean.proceeds());
        Polyline f1 = clean.routes().get(new EdgeId("F1"));
        assertEquals(List.of(new Point(100, 110), new Point(250, 40), new Point(400, 110)), f1.points(), "斜線もそのまま");
        assertSame(bend1, f1.points().get(1));
        assertEquals(List.of(new Point(100, 110), new Point(400, 110)), clean.routes().get(new EdgeId("F2")).points(),
                "折れ点なしの FIXED は 2 点 (端点を二重に挿入しない)");

        // F06: 注釈の本体を横切ると警告 1 件で描画を続ける。F1 の斜線は帯に入らないので警告にならない
        Flow crossing = Flow.fixed("F3", A, A_EAST, B, B_WEST, List.of());
        Figure withAnnotation = ab(new Rect(190, 94, 120, 32), List.of(diagonal, crossing), z("F1", -1, "F3", -1));
        FixedGateResult warned = FixedGate.check(withAnnotation.input());

        assertEquals(List.of(D.warning(INTRUSION, "F3", N1)), D.all(warned.diagnostics()));
        assertTrue(warned.proceeds(), "警告だけなので続行する");
        assertEquals(List.of("F1", "F3"), edgeIdsOf(warned.routes()));
        Polyline f3 = warned.routes().get(new EdgeId("F3"));
        assertEquals(List.of(new Point(100, 110), new Point(400, 110)), f3.points(), "警告でも座標は変わらない");
        assertEquals(2, f3.points().size());
        assertEquals(clean.routes().get(new EdgeId("F1")), warned.routes().get(new EdgeId("F1")));
    }

    @Test
    void 折れ点が複数ならその順序と数を保つ() {
        List<Point> bends = List.of(new Point(100, 180), new Point(400, 180), new Point(400, 230));
        Flow flow = Flow.fixed("F1", A, A_EAST, B, B_WEST, bends);
        FixedGateResult result = FixedGate.check(ab(null, List.of(flow), z("F1", 1)).input());

        Polyline route = result.routes().get(new EdgeId("F1"));
        assertEquals(5, route.points().size(), "折れ点 3 つ + 始点 + 終点");
        assertEquals(bends, route.points().subList(1, 4), "折れ点は指定の順序のまま");
        for (int i = 0; i < bends.size(); i++) {
            assertSame(bends.get(i), route.points().get(i + 1));
        }
    }

    @Test
    void 明示方向は解決済みの向きと区別して渡す_角では明示方向を優先する() {
        // A の北東の角 (100, 80) は EAST にも NORTH にも属す。layout は EAST に解決し、利用者は NORTH を明示した
        ConnectionPoint cornerResolvedEast = new ConnectionPoint(new Point(100, 80), Side.EAST);
        Flow explicitNorth = new Flow("F1", A, cornerResolvedEast, B, B_WEST, RoutingMode.FIXED,
                List.of(new Point(100, 60), new Point(300, 60)), Side.NORTH, null);
        List<Request> requests = FixedGate.requests(ab(null, List.of(explicitNorth), z("F1", -1)).input());

        FixedEdge fixed = requests.get(0).edges().get(0);
        assertEquals(new Endpoint(new NodeId(A), new Point(100, 80), Side.EAST), fixed.source().endpoint(),
                "endpoint は配置で解決した向きのまま (書き換えない)");
        assertEquals(Optional.of(Side.NORTH), fixed.source().explicitDirection());
        assertTrue(fixed.source().isDirectionExplicit());
        assertEquals(Side.NORTH, fixed.source().effectiveSide(), "検査に使うのは明示方向");
        assertFalse(fixed.target().isDirectionExplicit(), "未指定の端");
        assertEquals(Optional.empty(), fixed.target().explicitDirection());
        assertEquals(Side.WEST, fixed.target().effectiveSide(), "未指定なら解決済みの辺");
        assertEquals(new Endpoint(new NodeId(B), new Point(400, 110), Side.WEST), fixed.target().endpoint());

        // ADR-0010 の A02 相当。明示方向 (NORTH) へ出て上へ抜ける正常な経路は診断なし
        FixedGateResult up = FixedGate.check(ab(null, List.of(explicitNorth), z("F1", -1)).input());
        assertEquals(List.of(), up.diagnostics());
        assertTrue(up.proceeds());

        // A05 相当。明示方向に沿わず東へ出る経路は方向の ERROR と A の警告 (解決済みの EAST でなく NORTH で走査する)
        Flow eastward = explicitNorth.withPoints(List.of(new Point(120, 80), new Point(300, 60)));
        FixedGateResult mismatch = FixedGate.check(ab(null, List.of(eastward), z("F1", -1)).input());
        assertEquals(List.of(D.error(DIRECTION_MISMATCH, "F1"), D.warning(INTRUSION, "F1", A)),
                D.all(mismatch.diagnostics()));
        assertFalse(mismatch.proceeds());
    }

    // ---------------------------------------------------------------- 受入 3. 素通りと FIXED のみ

    @Test
    void FIXEDがなければ素通りする_診断は0件でゲートが開き_経路は空() {
        // P1 から flow-002 を除いた AUTO・VIA だけの図
        Flow via = new Flow("flow-004", T, T_EAST, U, U_WEST, RoutingMode.VIA, List.of(new Point(400, 230)), null, null);
        List<Flow> searched = List.of(
                Flow.auto("flow-001", T, T_SOUTH, P, P_WEST),
                Flow.auto("flow-003", T, T_EAST, U, U_WEST),
                via);
        Figure figure = p1(searched, z("flow-001", -10, "flow-003", -20, "flow-004", -15));
        assertEquals(2, figure.plan().groups().size(), "前提: 探索グループは 2 つ");
        FixedGateResult result = FixedGate.check(figure.input());

        assertEquals(List.of(), result.diagnostics());
        assertTrue(result.proceeds(), "ゲートは開く");
        assertEquals(Map.of(), result.routes());

        // 辺なし
        FixedGateResult empty = FixedGate.check(p1(List.of(), Map.of()).input());
        assertEquals(List.of(), empty.diagnostics());
        assertTrue(empty.proceeds());
        assertEquals(Map.of(), empty.routes());
    }

    @Test
    void FIXEDだけで成功すれば探索なしで全経路を後続に渡せる() {
        Point bend = new Point(400, 180);
        Flow flow002 = Flow.fixed("flow-002", T, T_EAST, U, U_WEST, List.of(bend));
        // U.SOUTH (750, 260) → (750, 400) → (50, 400) → T.SOUTH (50, 260)。下から出て下から入る
        Flow flow005 = Flow.fixed("flow-005", U, U_SOUTH, T, T_SOUTH,
                List.of(new Point(750, 400), new Point(50, 400)));
        // P.WEST (200, 250) → T.EAST (100, 230)。z = 10 ですべての図形を通過できる
        Flow flow009 = Flow.fixed("flow-009", P, P_WEST, T, T_EAST, List.of());
        Figure figure = p1(List.of(flow002, flow005, flow009), z("flow-002", -20, "flow-005", -20, "flow-009", 10));
        assertEquals(List.of(), figure.plan().groups(), "前提: 探索する辺がない");
        assertEquals(List.of(List.of("flow-002", "flow-005"), List.of("flow-009")), figure.fixedGroupIds(),
                "前提: {N, T, U} と空集合");

        FixedGateResult result = FixedGate.check(figure.input());

        assertEquals(List.of(), result.diagnostics());
        assertTrue(result.proceeds());
        assertEquals(List.of("flow-002", "flow-005", "flow-009"), edgeIdsOf(result.routes()), "全 FIXED の経路を辺 ID 順に");
        assertEquals(List.of(new Point(100, 230), bend, new Point(700, 230)),
                result.routes().get(new EdgeId("flow-002")).points());
        assertEquals(List.of(new Point(750, 260), new Point(750, 400), new Point(50, 400), new Point(50, 260)),
                result.routes().get(new EdgeId("flow-005")).points());
        assertEquals(List.of(new Point(200, 250), new Point(100, 230)),
                result.routes().get(new EdgeId("flow-009")).points());
    }

    @Test
    void 経路は辺IDの辞書順に列挙し_診断はグループ順_辺ID順_検査順で集める_入力の順序に依らない() {
        // flow-000 (N.EAST (710, 110) → U.WEST (700, 230)) は N の帯を出られず (dx = −10)、U の帯にも上から入るので [N, U]
        Flow flow000 = Flow.fixed("flow-000", N, N_EAST, U, U_WEST, List.of());
        Flow flow009 = Flow.fixed("flow-009", P, P_WEST, T, T_EAST, List.of());
        Flow flow005 = Flow.fixed("flow-005", U, U_SOUTH, T, T_SOUTH,
                List.of(new Point(750, 400), new Point(50, 400)));
        // {N, T, U} = [flow-000, flow-009] が先、空集合 = [flow-005] が後。辺 ID は入れ替わる
        Figure figure = p1(List.of(flow000, flow009, flow005), z("flow-000", -30, "flow-009", -30, "flow-005", 10));
        assertEquals(List.of(List.of("flow-000", "flow-009"), List.of("flow-005")), figure.fixedGroupIds());

        FixedGateResult result = FixedGate.check(figure.input());

        assertEquals(List.of(D.warning(INTRUSION, "flow-000", N, U)), D.all(result.diagnostics()));
        assertTrue(result.proceeds());
        assertEquals(List.of("flow-000", "flow-005", "flow-009"), edgeIdsOf(result.routes()),
                "経路はグループの並び (flow-000, flow-009, flow-005) でなく辺 ID の辞書順");

        // 入力の列挙順と写像の格納順を逆にしても同じ結果
        List<Flow> reversedFlows = new ArrayList<>(figure.flows());
        Collections.reverse(reversedFlows);
        Map<String, Integer> reversedZ = new HashMap<>(z("flow-005", 10, "flow-009", -30, "flow-000", -30));
        FixedGateResult again = FixedGate.check(p1(reversedFlows, reversedZ).input());
        assertEquals(result, again);
    }

    // ---------------------------------------------------------------- 契約 (例外・不変性)

    @Test
    void FIXEDの辺に対応する配置指定がなければ拒否する_未指定で補わない() {
        Flow flow002 = Flow.fixed("flow-002", T, T_EAST, U, U_WEST, List.of());
        RoutingPlan plan = p1(List.of(flow002), z("flow-002", -20)).plan();
        List<EdgeSpec> withoutFixed = p1(List.of(), Map.of()).specs();

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> FixedGate.check(new FixedGateInput(DIAGRAM, plan, withoutFixed)));
        assertEquals("edge spec of FIXED edge flow-002 is missing", e.getMessage());
    }

    @Test
    void 配置指定が配置結果の辺と違えば拒否する_別の辺の明示方向を渡さない() {
        Flow flow002 = Flow.fixed("flow-002", T, T_EAST, U, U_WEST, List.of());
        RoutingPlan plan = p1(List.of(flow002), z("flow-002", -20)).plan();

        EdgeSpec otherTarget = new EdgeSpec("flow-002", T, P, null, Side.WEST, RoutingMode.FIXED, List.of());
        IllegalArgumentException target = assertThrows(IllegalArgumentException.class,
                () -> FixedGate.check(new FixedGateInput(DIAGRAM, plan, List.of(otherTarget))));
        assertEquals("edge spec of FIXED edge flow-002 connects T -> P (FIXED) but the placed edge connects T -> U (FIXED)",
                target.getMessage());

        EdgeSpec autoSpec = new EdgeSpec("flow-002", T, U, null, null, RoutingMode.AUTO, List.of());
        IllegalArgumentException mode = assertThrows(IllegalArgumentException.class,
                () -> FixedGate.check(new FixedGateInput(DIAGRAM, plan, List.of(autoSpec))));
        assertEquals("edge spec of FIXED edge flow-002 connects T -> U (AUTO) but the placed edge connects T -> U (FIXED)",
                mode.getMessage());

        EdgeSpec otherSource = new EdgeSpec("flow-002", U, U, null, null, RoutingMode.FIXED, List.of());
        IllegalArgumentException source = assertThrows(IllegalArgumentException.class,
                () -> FixedGate.check(new FixedGateInput(DIAGRAM, plan, List.of(otherSource))));
        assertTrue(source.getMessage().contains("connects U -> U"), source.getMessage());
    }

    @Test
    void FIXEDでない辺や配置結果にない辺の配置指定は無視する() {
        Flow flow002 = Flow.fixed("flow-002", T, T_EAST, U, U_WEST, List.of(new Point(400, 180)));
        Flow auto = Flow.auto("flow-003", T, T_EAST, U, U_WEST);
        EdgeSpec gone = new EdgeSpec("flow-009", P, T, null, Side.EAST, RoutingMode.FIXED,
                List.of(new PointSpec(null, new LayoutPosition.Absolute(new Point(150, 230)))));
        Figure figure = p1(List.of(flow002, auto), z("flow-002", -20, "flow-003", -20));

        FixedGateResult result = FixedGate.check(new FixedGateInput(DIAGRAM, figure.plan(),
                List.of(gone, auto.spec(), flow002.spec())));

        assertEquals(List.of(), result.diagnostics());
        assertEquals(List.of("flow-002"), edgeIdsOf(result.routes()));
    }

    @Test
    void 重複する配置指定のIDと_計画内で重複するFIXEDの辺IDを拒否する() {
        Flow flow002 = Flow.fixed("flow-002", T, T_EAST, U, U_WEST, List.of());
        Figure figure = p1(List.of(flow002), z("flow-002", -20));
        IllegalArgumentException spec = assertThrows(IllegalArgumentException.class,
                () -> FixedGate.check(new FixedGateInput(DIAGRAM, figure.plan(), List.of(flow002.spec(), flow002.spec()))));
        assertEquals("duplicate edge spec id: flow-002", spec.getMessage());

        // RoutingPlanner は重複を拒むので、通常は起こらない。手で組んだ計画での呼び出し側の誤り
        FixedGroup first = figure.plan().fixedGroups().get(0);
        FixedGroup second = new FixedGroup(first.edgeIds(), first.edges(), first.obstacleIds(), first.nodes());
        RoutingPlan duplicated = new RoutingPlan(figure.plan().edgeObstacles(), List.of(), List.of(first, second));
        IllegalArgumentException edge = assertThrows(IllegalArgumentException.class,
                () -> FixedGate.check(new FixedGateInput(DIAGRAM, duplicated, figure.specs())));
        assertEquals("duplicate FIXED edge id in plan: flow-002", edge.getMessage());
    }

    @Test
    void nullと空白を拒否する() {
        Flow flow002 = Flow.fixed("flow-002", T, T_EAST, U, U_WEST, List.of());
        Figure figure = p1(List.of(flow002), z("flow-002", -20));
        RoutingPlan plan = figure.plan();
        List<EdgeSpec> specs = figure.specs();

        assertThrows(NullPointerException.class, () -> FixedGate.check(null));
        assertThrows(NullPointerException.class, () -> FixedGate.requests(null));
        assertThrows(NullPointerException.class, () -> new FixedGateInput(null, plan, specs));
        assertThrows(IllegalArgumentException.class, () -> new FixedGateInput(" ", plan, specs));
        assertThrows(IllegalArgumentException.class, () -> new FixedGateInput("", plan, specs), "FIXED がなくても図 ID は要る");
        assertThrows(NullPointerException.class, () -> new FixedGateInput(DIAGRAM, null, specs));
        assertThrows(NullPointerException.class, () -> new FixedGateInput(DIAGRAM, plan, null));
        assertThrows(NullPointerException.class,
                () -> new FixedGateInput(DIAGRAM, plan, Arrays.asList(flow002.spec(), null)));

        assertThrows(NullPointerException.class, () -> new FixedGateResult(null, Map.of()));
        assertThrows(NullPointerException.class, () -> new FixedGateResult(Arrays.asList((BuildDiagnostic) null), Map.of()));
        assertThrows(NullPointerException.class, () -> new FixedGateResult(List.of(), null));
        Map<EdgeId, Polyline> nullKey = new HashMap<>();
        nullKey.put(null, Polyline.of(new Point(0, 0), new Point(1, 1)));
        assertThrows(NullPointerException.class, () -> new FixedGateResult(List.of(), nullKey));
        Map<EdgeId, Polyline> nullValue = new HashMap<>();
        nullValue.put(new EdgeId("F1"), null);
        assertThrows(NullPointerException.class, () -> new FixedGateResult(List.of(), nullValue));
    }

    @Test
    void 入力は変更せず不変コピーを持ち_結果は不変で_経路は同じインスタンスを返す() {
        Point bend = new Point(400, 180);
        Flow flow002 = Flow.fixed("flow-002", T, T_EAST, U, U_WEST, List.of(bend));
        Figure figure = p1(List.of(flow002), z("flow-002", -20));
        List<EdgeSpec> mutableSpecs = new ArrayList<>(figure.specs());
        FixedGateInput input = new FixedGateInput(DIAGRAM, figure.plan(), mutableSpecs);
        List<EdgeSpec> before = List.copyOf(mutableSpecs);
        mutableSpecs.clear();
        assertEquals(before, input.edgeSpecs(), "入力は不変コピーを持つ");
        assertThrows(UnsupportedOperationException.class, () -> input.edgeSpecs().clear());

        FixedGateResult result = FixedGate.check(input);

        assertThrows(UnsupportedOperationException.class, () -> result.routes().clear());
        assertThrows(UnsupportedOperationException.class,
                () -> result.routes().put(new EdgeId("flow-009"), Polyline.of(new Point(0, 0), new Point(1, 1))));
        assertThrows(UnsupportedOperationException.class, () -> result.diagnostics().clear());
        assertNull(result.routes().get(new EdgeId("flow-009")));
        assertSame(result.routes().get(new EdgeId("flow-002")), result.routes().get(new EdgeId("flow-002")));
        assertEquals(bend, result.routes().get(new EdgeId("flow-002")).points().get(1));
    }

    @Test
    void 経路の写像は辺IDの辞書順に並べる() {
        Polyline route = Polyline.of(new Point(0, 0), new Point(1, 1));
        Map<EdgeId, Polyline> shuffled = new HashMap<>();
        shuffled.put(new EdgeId("flow-9"), route);
        shuffled.put(new EdgeId("flow-10"), route);
        shuffled.put(new EdgeId("flow-11"), route);

        FixedGateResult result = new FixedGateResult(List.of(), shuffled);

        assertEquals(List.of("flow-10", "flow-11", "flow-9"), edgeIdsOf(result.routes()), "String.compareTo の辞書順");
        assertTrue(result.proceeds());
        assertTrue(BY_VALUE.compare(new EdgeId("flow-10"), new EdgeId("flow-11")) < 0, "前提: 辞書順は数値順でない");
    }
}
