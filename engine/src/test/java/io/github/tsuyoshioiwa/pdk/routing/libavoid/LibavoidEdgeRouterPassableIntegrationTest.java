package io.github.tsuyoshioiwa.pdk.routing.libavoid;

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
import io.github.tsuyoshioiwa.pdk.routing.RouteConstraints;
import io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import org.eclipse.elk.alg.libavoid.options.LibavoidOptions;
import org.eclipse.elk.graph.ElkNode;
import org.eclipse.elk.graph.ElkPort;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 通過可能なノード ({@link Node#obstacle()} が false。Pool・Lane など) を辺の端点にして、本番の
 * {@link LibavoidEdgeRouter#route} を実プロセス (libavoid-server) で配線する結合試験 (ADR-0020「影響と検証事項」)。
 * false の本体は探索用の矩形に登録せず、使う接続点にだけ仮想要素を置く。Pool の外周への接続と、Pool の内部を横切る
 * 別の辺が同じグラフで成立すること、端点の位置と向きが保たれること、仮想要素の近くでの迂回量を確認する。
 * プロセスを起動しない試験は {@link ElkGraphMapperTest}、{@link ViaPlanTest}、{@link LibavoidEdgeRouterTest}。
 * 実行ファイルがない環境では起動できないため、失敗した場合は README の実行条件を確認する。
 */
@Tag("integration")
class LibavoidEdgeRouterPassableIntegrationTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final double EPS = 1e-6;

    /** ELK の呼び出し回数を数え、配線前後のグラフを記録する。配線自体は本物のプロセスで行う。 */
    private static final class Recorder implements ElkLayoutInvoker {
        final List<ElkNode> roots = new ArrayList<>();
        final List<ElkGraphMapper.GeometrySnapshot> beforeLayout = new ArrayList<>();

        @Override
        public void layout(ElkNode root) {
            roots.add(root);
            beforeLayout.add(ElkGraphMapper.GeometrySnapshot.of(root));
            ElkLayoutInvoker.DEFAULT.layout(root);
        }

        double buffer() {
            Double buffer = roots.get(0).getProperty(LibavoidOptions.SHAPE_BUFFER_DISTANCE);
            assertNotNull(buffer, "shapeBufferDistance を明示する");
            return buffer;
        }

        /** 配線の前後でノードとポートの位置・寸法がビット単位で同じこと。 */
        void assertGeometryUnchanged() {
            for (int i = 0; i < roots.size(); i++) {
                int trial = i + 1;
                assertTrue(beforeLayout.get(i).differenceFrom(ElkGraphMapper.GeometrySnapshot.of(roots.get(i))).isEmpty(),
                        () -> "試行 " + trial + " でノードやポートが動いた");
            }
        }

        List<String> childIds() {
            return roots.get(0).getChildren().stream().map(ElkNode::getIdentifier).toList();
        }

        ElkNode child(String identifier) {
            return roots.get(0).getChildren().stream().filter(n -> n.getIdentifier().equals(identifier)).findFirst()
                    .orElseThrow(() -> new AssertionError("グラフに " + identifier + " がない: " + childIds()));
        }

        int dummyCount() {
            return (int) roots.get(0).getChildren().stream().filter(n -> n.getIdentifier().startsWith("__end__")).count();
        }
    }

    /** 1 回の配線。 */
    private record Run(RoutingResult result, Recorder recorder) {
        RoutingResult.Completed completed() {
            return assertInstanceOf(RoutingResult.Completed.class, result, () -> "配線が完了しなかった: " + result);
        }

        RouteResult.Routed routed(EdgeId edgeId) {
            return assertInstanceOf(RouteResult.Routed.class, completed().find(edgeId).orElseThrow(),
                    () -> "辺 " + edgeId.value() + " が配線されなかった: " + completed().find(edgeId).orElseThrow());
        }
    }

    private static Run route(RoutingRequest request) {
        Recorder recorder = new Recorder();
        RoutingResult result = new LibavoidEdgeRouter(recorder, TIMEOUT).route(request);
        return new Run(result, recorder);
    }

    private static Node node(String id, Rect body, double margin, boolean obstacle) {
        return new Node(new NodeId(id), body, margin, obstacle);
    }

    private static Node passable(String id, Rect body, double margin) {
        return node(id, body, margin, false);
    }

    private static Node obstacle(String id, Rect body) {
        return node(id, body, 0, true);
    }

    private static Endpoint end(Node node, double x, double y, Side side) {
        return new Endpoint(node.id(), new Point(x, y), side);
    }

    private static RouteRequest edge(String id, Endpoint source, Endpoint target, Point... vias) {
        return new RouteRequest(new EdgeId(id), source, target, List.of(vias));
    }

    private static RoutingRequest request(List<Node> nodes, RouteRequest... edges) {
        return new RoutingRequest(nodes, List.of(edges), List.of());
    }

    private static Side opposite(Side side) {
        return switch (side) {
            case NORTH -> Side.SOUTH;
            case EAST -> Side.WEST;
            case SOUTH -> Side.NORTH;
            case WEST -> Side.EAST;
        };
    }

    private static boolean hasLength(Segment segment) {
        return segment.from().x() != segment.to().x() || segment.from().y() != segment.to().y();
    }

    /** 区間の進行方向 (東西南北)。 */
    private static Side direction(Segment segment) {
        double dx = segment.to().x() - segment.from().x();
        double dy = segment.to().y() - segment.from().y();
        return Math.abs(dx) >= Math.abs(dy) ? (dx > 0 ? Side.EAST : Side.WEST) : (dy > 0 ? Side.SOUTH : Side.NORTH);
    }

    private static double length(Polyline route) {
        double length = 0;
        for (Segment segment : route.segments()) {
            length += Math.abs(segment.to().x() - segment.from().x()) + Math.abs(segment.to().y() - segment.from().y());
        }
        return length;
    }

    /**
     * 経路が接続点と接続方向を守り、true の図形の禁止領域を通らないこと。始点・終点は接続点に一致し、最初の長さ 0 でない
     * 区間は接続元の辺の外向き、最後の長さ 0 でない区間は接続先の辺の外向きに進む (指定方向の逆から入る)。
     * 制約は {@link RouteConstraints} で再検証する (ルーターとは別)。
     */
    private static void assertConnected(RoutingRequest request, RouteRequest edge, RouteResult.Routed routed) {
        Polyline route = routed.route();
        String id = edge.edgeId().value();
        assertEquals(edge.source().position().x(), route.start().x(), EPS, id + " の始点 x は接続点");
        assertEquals(edge.source().position().y(), route.start().y(), EPS, id + " の始点 y は接続点");
        assertEquals(edge.target().position().x(), route.end().x(), EPS, id + " の終点 x は接続点");
        assertEquals(edge.target().position().y(), route.end().y(), EPS, id + " の終点 y は接続点");
        assertTrue(route.isOrthogonal(), id + " の全区間が水平・垂直: " + route.points());
        Segment first = route.segments().stream().filter(LibavoidEdgeRouterPassableIntegrationTest::hasLength).findFirst()
                .orElseThrow(() -> new AssertionError(id + " に長さ 0 でない区間がない: " + route.points()));
        Segment last = route.segments().stream().filter(LibavoidEdgeRouterPassableIntegrationTest::hasLength)
                .reduce((a, b) -> b).orElseThrow();
        assertEquals(edge.source().side(), direction(first), id + " の最初の有効線分は接続元の辺から出る: " + route.points());
        assertEquals(edge.target().side(), opposite(direction(last)), id + " の最後の有効線分は接続先の辺から入る: " + route.points());
        RouteConstraints.Violations violations = RouteConstraints.check(edge, route, RouteConstraints.forbiddenAreas(request.nodes()));
        assertTrue(violations.isEmpty(), () -> id + " の経路が制約に違反: " + violations + " " + route.points());
    }

    /** 経路が矩形の内部を通るか (Pool の内部の横断の確認に使う)。境界に触れるだけでは通らないとみなす。 */
    private static boolean crossesInterior(Polyline route, Rect rect) {
        return Intersections.crossesInterior(route, rect);
    }

    /** 診断の文言に内部 ID (接続点・必須点の仮想要素、別名) が出ないこと。 */
    private static void assertNoInternalIds(RoutingResult result) {
        switch (result) {
            case RoutingResult.Completed completed -> completed.results().forEach(r -> {
                if (r instanceof RouteResult.Failed failed) {
                    assertNoInternalId(failed.reason());
                } else if (r instanceof RouteResult.Routed routed) {
                    routed.warnings().forEach(w -> assertNoInternalId(w.reason()));
                }
            });
            case RoutingResult.Failed failed -> assertNoInternalId(failed.reason());
        }
    }

    private static void assertNoInternalId(String reason) {
        assertFalse(reason.contains("__end__"), "接続点の仮想要素の内部 ID が出ている: " + reason);
        assertFalse(reason.contains("__via__"), "必須点の仮想要素の内部 ID が出ている: " + reason);
    }

    // ---- 受入 1. 四方向の始点・終点、false 同士、true/false 混在 ----

    /** Pool [0, 0, 600, 400] (false)。四周の中央に接続点。外側に true のタスク 4 つ。 */
    private static final Node POOL = passable("POOL-001001", new Rect(0, 0, 600, 400), 0);
    private static final Node TASK_N = obstacle("TSK-N", new Rect(250, -200, 100, 60));
    private static final Node TASK_E = obstacle("TSK-E", new Rect(800, 170, 100, 60));
    private static final Node TASK_S = obstacle("TSK-S", new Rect(250, 600, 100, 60));
    private static final Node TASK_W = obstacle("TSK-W", new Rect(-300, 170, 100, 60));
    private static final Endpoint POOL_NORTH = end(POOL, 300, 0, Side.NORTH);
    private static final Endpoint POOL_EAST = end(POOL, 600, 200, Side.EAST);
    private static final Endpoint POOL_SOUTH = end(POOL, 300, 400, Side.SOUTH);
    private static final Endpoint POOL_WEST = end(POOL, 0, 200, Side.WEST);
    private static final List<Node> POOL_WITH_TASKS = List.of(POOL, TASK_N, TASK_E, TASK_S, TASK_W);

    @Test
    void 四方向の始点_Poolの各辺の中央から出る() {
        RoutingRequest request = request(POOL_WITH_TASKS,
                edge("N", POOL_NORTH, end(TASK_N, 300, -140, Side.SOUTH)),
                edge("E", POOL_EAST, end(TASK_E, 800, 200, Side.WEST)),
                edge("S", POOL_SOUTH, end(TASK_S, 300, 600, Side.NORTH)),
                edge("W", POOL_WEST, end(TASK_W, -200, 200, Side.EAST)));

        Run run = route(request);

        assertEquals(1, run.recorder.roots.size(), "再探索なし");
        for (RouteRequest e : request.edges()) {
            assertConnected(request, e, run.routed(e.edgeId()));
            System.out.println("passable start " + e.edgeId().value() + ": " + run.routed(e.edgeId()).route().points());
        }
        assertValidated(request, run);
    }

    @Test
    void 四方向の終点_Poolの各辺の中央に入る() {
        RoutingRequest request = request(POOL_WITH_TASKS,
                edge("N", end(TASK_N, 300, -140, Side.SOUTH), POOL_NORTH),
                edge("E", end(TASK_E, 800, 200, Side.WEST), POOL_EAST),
                edge("S", end(TASK_S, 300, 600, Side.NORTH), POOL_SOUTH),
                edge("W", end(TASK_W, -200, 200, Side.EAST), POOL_WEST));

        Run run = route(request);

        assertEquals(1, run.recorder.roots.size(), "再探索なし");
        for (RouteRequest e : request.edges()) {
            assertConnected(request, e, run.routed(e.edgeId()));
            System.out.println("passable end " + e.edgeId().value() + ": " + run.routed(e.edgeId()).route().points());
        }
        assertValidated(request, run);
    }

    @Test
    void false同士_PoolからLaneへ() {
        Node pool = passable("POOL-001002", new Rect(0, 0, 600, 400), 0);
        Node lane = passable("LANE-001003", new Rect(800, 0, 400, 400), 0);
        RouteRequest f1 = edge("F1", end(pool, 600, 200, Side.EAST), end(lane, 800, 200, Side.WEST));

        Run run = route(request(List.of(pool, lane), f1));

        assertConnected(request(List.of(pool, lane), f1), f1, run.routed(f1.edgeId()));
        assertEquals(Polyline.of(new Point(600, 200), new Point(800, 200)), run.routed(f1.edgeId()).route(), "直線");
        assertValidated(request(List.of(pool, lane), f1), run);
        assertEquals(2, run.recorder.dummyCount(), "Pool と Lane に 1 つずつ");
        assertEquals(List.of(), run.recorder.childIds().stream().filter(id -> !id.startsWith("__end__")).toList(),
                "true の図形はない");
    }

    @Test
    void true_false混在_TaskからPoolへ_PoolからTaskへ_TaskからTaskへ() {
        Node pool = passable("POOL-001001", new Rect(0, 0, 600, 400), 0);
        Node t1 = obstacle("TSK-001010", new Rect(250, -200, 100, 60));
        Node t2 = obstacle("TSK-001011", new Rect(800, 170, 100, 60));
        Node t3 = obstacle("TSK-001012", new Rect(1100, 170, 100, 60));
        RoutingRequest request = request(List.of(pool, t1, t2, t3),
                edge("F1", end(t1, 300, -140, Side.SOUTH), end(pool, 300, 0, Side.NORTH)),
                edge("F2", end(pool, 600, 200, Side.EAST), end(t2, 800, 200, Side.WEST)),
                edge("F3", end(t2, 900, 200, Side.EAST), end(t3, 1100, 200, Side.WEST)));

        Run run = route(request);

        for (RouteRequest e : request.edges()) {
            assertConnected(request, e, run.routed(e.edgeId()));
        }
        assertEquals(List.of("TSK-001010", "TSK-001011", "TSK-001012",
                "__end__POOL-001001#NORTH#300.0,0.0", "__end__POOL-001001#EAST#600.0,200.0"), run.recorder.childIds(),
                "true は本体、false は使う接続点の仮想要素だけ");
        assertValidated(request, run);
    }

    // ---- 受入 2. Pool への接続辺と Pool 内部を横切る辺を同じグラフで ----

    /**
     * 共通例 P1。Pool P [200, 100, 400, 300] (z = −100、false)、注釈 N (z = −15、false)、Task T [0, 200, 100, 60] と
     * U [700, 200, 100, 60] (z = 0、true)。T と U を P の左右外側に置く。1 組目の要求は flow-001 (AUTO、T → P 外周) と
     * flow-004 (VIA、T → U、P 内部の必須点 (400, 230) を通る)。障害物は {T, U} (N は flow-004 と z が等しい)。
     */
    private static final Node P1_POOL = passable("POOL-001001", new Rect(200, 100, 400, 300), 0);
    private static final Node P1_NOTE = passable("NOTE-001003", new Rect(650, 100, 60, 20), 0);
    private static final Node P1_T = obstacle("TSK-001017", new Rect(0, 200, 100, 60));
    private static final Node P1_U = obstacle("TSK-001018", new Rect(700, 200, 100, 60));
    private static final List<Node> P1_NODES = List.of(P1_POOL, P1_NOTE, P1_T, P1_U);
    private static final Point P1_VIA = new Point(400, 230);
    private static final RouteRequest FLOW_001 = edge("flow-001", end(P1_T, 50, 260, Side.SOUTH), end(P1_POOL, 200, 300, Side.WEST));
    private static final RouteRequest FLOW_004 = edge("flow-004", end(P1_T, 100, 230, Side.EAST), end(P1_U, 700, 230, Side.WEST), P1_VIA);

    @Test
    void 共通例P1_Poolへの接続辺とPool内部の必須点を通るVIAを同じグラフで配線する() {
        RoutingRequest request = request(P1_NODES, FLOW_001, FLOW_004);

        Run run = route(request);

        RouteResult.Routed flow001 = run.routed(FLOW_001.edgeId());
        RouteResult.Routed flow004 = run.routed(FLOW_004.edgeId());
        assertConnected(request, FLOW_001, flow001);
        assertConnected(request, FLOW_004, flow004);
        assertEquals(1, run.recorder.roots.size(), "再探索なし (1 起動)");
        // flow-004 は必須点を頂点として通り、P の本体の内部を横切る (P の左端 200 から右端 600 の間)
        List<Point> points = flow004.route().points();
        assertTrue(points.contains(P1_VIA), "必須点は頂点: " + points);
        assertTrue(crossesInterior(flow004.route(), P1_POOL.body()), "P の内部を横切る: " + points);
        assertEquals(List.of(), flow004.warnings());
        // flow-001 は P の WEST 辺の接続点 (200, 300) で終わる。P の本体はグラフになく、接続点の仮想要素だけがある
        assertEquals(List.of("TSK-001017", "TSK-001018", "__end__POOL-001001#WEST#200.0,300.0", "__via__flow-004#0"),
                run.recorder.childIds(), "true の図形、接続点の仮想要素、必須点の仮想要素。注釈 N (false、端点にならない) はない");
        assertEquals(0.5, run.recorder.buffer(), "ポートを持つ true (T・U、余白 0) の最大余白 + G");
        assertValidated(request, run);
        System.out.println("P1 flow-001: " + flow001.route().points() + " flow-004: " + points);
    }

    @Test
    void Poolへの接続辺とPool内部を横切るAUTO辺を同じグラフで配線する() {
        // P1 の flow-003 (AUTO、T → U、P の内部を通る直線) と flow-001 を同じ要求で
        RouteRequest flow003 = edge("flow-003", end(P1_T, 100, 230, Side.EAST), end(P1_U, 700, 230, Side.WEST));
        RoutingRequest request = request(P1_NODES, FLOW_001, flow003);

        Run run = route(request);

        assertConnected(request, FLOW_001, run.routed(FLOW_001.edgeId()));
        assertConnected(request, flow003, run.routed(flow003.edgeId()));
        assertEquals(Polyline.of(new Point(100, 230), new Point(700, 230)), run.routed(flow003.edgeId()).route(),
                "P の内部を横切る直線 (迂回なし)");
        assertValidated(request, run);
    }

    /**
     * 仮想要素の近くを通る別の辺。Pool [0, 0, 600, 400] の EAST ピン (600, 200) から辺 E が東へ出る。別の辺 X は Pool の
     * 中の TaskIn から上の TaskOut へ縦に抜け (NORTH 辺を横切る)、その直線はピンの d だけ左 (x = 600 − d) を通る。
     * 仮想要素は幅 0 × 高さ 1 で、バッファ B の分だけ離される。d が B 以上なら迂回なし、それより近いと左へ最大 2B。
     * 迂回量ゼロは保証しないので、ここでは記録し、失敗なしと制約遵守だけを必須とする。
     */
    private record Crossing(double d, double buffer, double detour) {
    }

    private static Crossing crossNearPin(double d, double poolMargin, double taskMargin) {
        Node pool = passable("POOL-001001", new Rect(0, 0, 600, 400), poolMargin);
        Node taskE = node("TSK-E", new Rect(800, 170, 100, 60), taskMargin, true);
        double x = 600 - d;
        Node taskIn = obstacle("TSK-IN", new Rect(x - 50, 300, 100, 60));
        Node taskOut = obstacle("TSK-OUT", new Rect(x - 50, -200, 100, 60));
        RouteRequest e = edge("E", end(pool, 600, 200, Side.EAST), end(taskE, 800, 200, Side.WEST));
        RouteRequest xEdge = edge("X", end(taskIn, x, 300, Side.NORTH), end(taskOut, x, -140, Side.SOUTH));
        RoutingRequest request = request(List.of(pool, taskE, taskIn, taskOut), e, xEdge);

        Run run = route(request);

        RouteResult.Routed routedE = run.routed(e.edgeId());
        RouteResult.Routed routedX = run.routed(xEdge.edgeId());
        assertConnected(request, e, routedE);
        assertConnected(request, xEdge, routedX);
        assertEquals(200, length(routedE.route()), EPS, "ピンから出る辺 E は直線: " + routedE.route().points());
        assertTrue(crossesInterior(routedX.route(), pool.body()), "X は Pool の NORTH 辺を横切る: " + routedX.route().points());
        double detour = length(routedX.route()) - 440;
        System.out.println("passable crossing d=" + d + " poolMargin=" + poolMargin + " taskMargin=" + taskMargin
                + " B=" + run.recorder.buffer() + " detour=" + detour + " X=" + routedX.route().points());
        assertValidated(request, run);
        return new Crossing(d, run.recorder.buffer(), detour);
    }

    @Test
    void 仮想要素の近くを通る別の辺の迂回量を記録する_バッファ0_5() {
        for (double d : new double[] {50, 10, 5, 2, 1, 0.5, 0}) {
            Crossing crossing = crossNearPin(d, 0, 0);
            assertEquals(0.5, crossing.buffer());
            assertTrue(crossing.detour() <= 1 + EPS, "d=" + d + " の迂回は左へ 0.5 (往復 1) 以内: " + crossing.detour());
        }
    }

    @Test
    void 仮想要素の近くを通る別の辺の迂回量を記録する_バッファ4_5() {
        // 余白 4 の true の Task が辺の端点になるとバッファは 4.5。仮想要素もこのバッファで離される
        for (double d : new double[] {10, 5, 4, 2, 1}) {
            Crossing crossing = crossNearPin(d, 0, 4);
            assertEquals(4.5, crossing.buffer());
            assertTrue(crossing.detour() <= 9 + EPS, "d=" + d + " の迂回は左へ 4.5 (往復 9) 以内: " + crossing.detour());
        }
    }

    @Test
    void 余白の大きなfalseでも仮想要素の迂回はバッファで決まる() {
        // false の余白 40 はバッファにも仮想要素にも使わない (ADR-0020 決定3)。迂回はバッファ 0.5 の分だけ
        Crossing crossing = crossNearPin(1, 40, 0);
        assertEquals(0.5, crossing.buffer());
        assertTrue(crossing.detour() <= 1 + EPS, "迂回 " + crossing.detour());
    }

    @Test
    void Poolの中のTaskからPoolの外周へとPoolの外へ_実図に近い形() {
        // Pool [0, 0, 800, 600] と Lane [0, 0, 800, 300] は false。Task 3 つと外の Event は true。
        Node pool = passable("POOL-001001", new Rect(0, 0, 800, 600), 0);
        Node lane = passable("LANE-001002", new Rect(0, 0, 800, 300), 0);
        Node k1 = obstacle("TSK-001010", new Rect(100, 100, 120, 60));
        Node k2 = obstacle("TSK-001011", new Rect(400, 100, 120, 60));
        Node k3 = obstacle("TSK-001012", new Rect(100, 400, 120, 60));
        Node event = obstacle("EVT-001013", new Rect(1000, 250, 60, 60));
        RoutingRequest request = request(List.of(pool, lane, k1, k2, k3, event),
                edge("f1", end(k1, 220, 130, Side.EAST), end(k2, 400, 130, Side.WEST)),
                edge("f2", end(k2, 460, 160, Side.SOUTH), end(k3, 160, 400, Side.NORTH)),
                edge("f3", end(k2, 520, 130, Side.EAST), end(event, 1000, 280, Side.WEST)),
                edge("f4", end(k3, 160, 460, Side.SOUTH), end(pool, 400, 600, Side.SOUTH)));

        Run run = route(request);

        for (RouteRequest e : request.edges()) {
            assertConnected(request, e, run.routed(e.edgeId()));
            System.out.println("passable realistic " + e.edgeId().value() + ": " + run.routed(e.edgeId()).route().points());
        }
        assertEquals(List.of("TSK-001010", "TSK-001011", "TSK-001012", "EVT-001013", "__end__POOL-001001#SOUTH#400.0,600.0"),
                run.recorder.childIds(), "Pool・Lane の本体はない");
        // f3 は Pool の EAST 辺 (x = 800) を y = 280 で横切って外へ出る。f4 は Lane の下の Task から Pool の SOUTH 辺へ出る
        assertTrue(crossesInterior(run.routed(new EdgeId("f3")).route(), pool.body()), "f3 は Pool の内部から外へ抜ける");
        assertValidated(request, run);
    }

    // ---- 受入 3. 同一ピンへの複数辺、自己ループ、既存 VIA 仮想要素との混在、true が 0 件、位置変化、内部 ID、プロセス異常 ----

    @Test
    void 同一ピンへの複数辺は1つの仮想要素と1つのポートを共有する() {
        Node pool = passable("POOL-001001", new Rect(0, 0, 600, 400), 0);
        Node a = obstacle("A", new Rect(-300, 100, 100, 60));
        Node b = obstacle("B", new Rect(-300, 300, 100, 60));
        Endpoint pin = end(pool, 0, 200, Side.WEST);
        RouteRequest f1 = edge("F1", end(a, -200, 130, Side.EAST), pin);
        RouteRequest f2 = edge("F2", end(b, -200, 330, Side.EAST), pin);
        RoutingRequest request = request(List.of(pool, a, b), f1, f2);

        Run run = route(request);

        assertConnected(request, f1, run.routed(f1.edgeId()));
        assertConnected(request, f2, run.routed(f2.edgeId()));
        ElkNode dummy = run.recorder.child("__end__POOL-001001#WEST#0.0,200.0");
        assertEquals(1, dummy.getPorts().size(), "2 辺が 1 つのピンを共有");
        ElkPort port = dummy.getPorts().get(0);
        List<org.eclipse.elk.graph.ElkEdge> edges = run.recorder.roots.get(0).getContainedEdges();
        assertSame(port, edges.get(0).getTargets().get(0));
        assertSame(port, edges.get(1).getTargets().get(0));
        assertEquals(1, run.recorder.dummyCount());
        assertValidated(request, run);
    }

    @Test
    void 角の接続点を東と北で指す2辺は別の仮想要素になる() {
        Node pool = passable("POOL-001001", new Rect(0, 0, 600, 400), 0);
        Node t1 = obstacle("TSK-001017", new Rect(800, -100, 100, 60));
        Node t2 = obstacle("TSK-001018", new Rect(650, -300, 100, 60));
        RouteRequest f1 = edge("F1", end(pool, 600, 0, Side.EAST), end(t1, 800, -70, Side.WEST));
        RouteRequest f2 = edge("F2", end(pool, 600, 0, Side.NORTH), end(t2, 700, -240, Side.SOUTH));
        RoutingRequest request = request(List.of(pool, t1, t2), f1, f2);

        Run run = route(request);

        assertConnected(request, f1, run.routed(f1.edgeId()));
        assertConnected(request, f2, run.routed(f2.edgeId()));
        assertEquals(2, run.recorder.dummyCount(), "同じ点でも向きが違えば別");
        assertEquals(0, run.recorder.child("__end__POOL-001001#EAST#600.0,0.0").getWidth(), "EAST は縦線");
        assertEquals(0, run.recorder.child("__end__POOL-001001#NORTH#600.0,0.0").getHeight(), "NORTH は横線");
        assertValidated(request, run);
    }

    @Test
    void 自己ループ_別々の接続点と同じ接続点() {
        Node pool = passable("POOL-001001", new Rect(0, 0, 600, 400), 0);
        // 別々の接続点: WEST (0, 200) → EAST (600, 200)。WEST から出て EAST 辺から入る
        RouteRequest westToEast = edge("L1", end(pool, 0, 200, Side.WEST), end(pool, 600, 200, Side.EAST));
        Run loop1 = route(request(List.of(pool), westToEast));
        assertConnected(request(List.of(pool), westToEast), westToEast, loop1.routed(westToEast.edgeId()));
        assertEquals(2, loop1.recorder.dummyCount());
        System.out.println("passable self-loop WEST->EAST: " + loop1.routed(westToEast.edgeId()).route().points());
        loop1.recorder.assertGeometryUnchanged();
        assertNoInternalIds(loop1.result());

        // WEST (0, 200) → SOUTH (300, 400)
        RouteRequest westToSouth = edge("L3", end(pool, 0, 200, Side.WEST), end(pool, 300, 400, Side.SOUTH));
        RoutingRequest request = request(List.of(pool), westToSouth);
        Run loop2 = route(request);
        assertConnected(request, westToSouth, loop2.routed(westToSouth.edgeId()));
        System.out.println("passable self-loop WEST->SOUTH: " + loop2.routed(westToSouth.edgeId()).route().points());
        loop2.recorder.assertGeometryUnchanged();
        assertNoInternalIds(loop2.result());
    }

    @Test
    void 同じ接続点に戻る自己ループはtrueのノードと同じくグラフ全体のPROTOCOL_ERRORになる() {
        // 実プロセスはポートから同じポートへの辺に 2 点未満の経路を返し、ELK が IllegalStateException を投げる
        // (「An edge retrieved from Libavoid has less than 2 points」)。アダプターはグラフ全体の PROTOCOL_ERROR にする。
        // false の接続点の仮想要素でも true のノードと同じ結果になる (仮想要素固有の失敗ではない)
        Node pool = passable("POOL-001001", new Rect(0, 0, 600, 400), 0);
        RouteRequest loop = edge("L2", end(pool, 0, 200, Side.WEST), end(pool, 0, 200, Side.WEST));
        Run passableLoop = route(request(List.of(pool), loop));
        RoutingResult.Failed failed = assertInstanceOf(RoutingResult.Failed.class, passableLoop.result());
        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, failed.kind(), failed.reason());
        assertTrue(failed.reason().contains("less than 2 points"), failed.reason());

        Node a = obstacle("A", new Rect(0, 80, 100, 60));
        RouteRequest trueLoop = edge("L", end(a, 100, 110, Side.EAST), end(a, 100, 110, Side.EAST));
        RoutingResult.Failed trueFailed = assertInstanceOf(RoutingResult.Failed.class, route(request(List.of(a), trueLoop)).result());
        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, trueFailed.kind(), trueFailed.reason());

        assertEquals(trueFailed.kind(), failed.kind());
        assertNoInternalIds(passableLoop.result());
        assertNoInternalIds(trueFailed);
    }

    @Test
    void 既存のVIA仮想要素との混在_必須点の仮想要素と接続点の仮想要素を同じグラフで() {
        // V2: A → B、必須点 (250, 110) (必須点の仮想要素)。F1: T → Pool の SOUTH (AUTO、接続点の仮想要素)
        Node pool = passable("POOL-001001", new Rect(0, 300, 600, 200), 0);
        Node a = obstacle("A", new Rect(0, 80, 100, 60));
        Node b = obstacle("B", new Rect(400, 80, 100, 60));
        Node t = obstacle("TSK-001017", new Rect(250, 600, 100, 60));
        RouteRequest v2 = edge("V2", end(a, 100, 110, Side.EAST), end(b, 400, 110, Side.WEST), new Point(250, 110));
        RouteRequest f1 = edge("F1", end(t, 300, 600, Side.NORTH), end(pool, 300, 500, Side.SOUTH));
        RoutingRequest request = request(List.of(pool, a, b, t), v2, f1);

        Run run = route(request);

        assertConnected(request, v2, run.routed(v2.edgeId()));
        assertConnected(request, f1, run.routed(f1.edgeId()));
        assertEquals(Polyline.of(new Point(100, 110), new Point(250, 110), new Point(400, 110)), run.routed(v2.edgeId()).route());
        assertEquals(1, run.recorder.roots.size(), "再探索なし");
        assertEquals(List.of("A", "B", "TSK-001017", "__end__POOL-001001#SOUTH#300.0,500.0", "__via__V2#0"),
                run.recorder.childIds(), "true の図形、接続点の仮想要素、必須点の仮想要素の順");
        assertValidated(request, run);
    }

    @Test
    void VIAの端が通過可能なノードの接続点でも配線できる() {
        // V1: T → Pool の WEST (0, 300)、必須点 (−100, 300)
        Node pool = passable("POOL-001001", new Rect(0, 0, 600, 400), 0);
        Node t = obstacle("TSK-001017", new Rect(-300, 170, 100, 60));
        RouteRequest v1 = edge("V1", end(t, -200, 200, Side.EAST), end(pool, 0, 300, Side.WEST), new Point(-100, 300));
        RoutingRequest request1 = request(List.of(pool, t), v1);
        Run run1 = route(request1);
        RouteResult.Routed routed1 = run1.routed(v1.edgeId());
        assertConnected(request1, v1, routed1);
        assertTrue(routed1.route().points().contains(new Point(-100, 300)), "必須点は頂点: " + routed1.route().points());
        assertEquals(List.of(), routed1.warnings());

        // V2: Pool の SOUTH (300, 400) → T、必須点 (−100, 500)
        Node pool2 = passable("POOL-001001", new Rect(0, 0, 600, 400), 0);
        Node t2 = obstacle("TSK-001018", new Rect(-300, 370, 100, 60));
        RouteRequest v2 = edge("V2", end(pool2, 300, 400, Side.SOUTH), end(t2, -250, 370, Side.NORTH), new Point(-100, 500));
        RoutingRequest request2 = request(List.of(pool2, t2), v2);
        Run run2 = route(request2);
        RouteResult.Routed routed2 = run2.routed(v2.edgeId());
        assertConnected(request2, v2, routed2);
        assertTrue(routed2.route().points().contains(new Point(-100, 500)), "必須点は頂点: " + routed2.route().points());
        assertEquals(List.of(), routed2.warnings());
        System.out.println("passable via V1: " + routed1.route().points() + " V2: " + routed2.route().points());
    }

    @Test
    void trueが0件の要求_PoolからLaneへ() {
        Node pool = passable("POOL-001001", new Rect(0, 0, 600, 400), 0);
        Node lane = passable("LANE-001002", new Rect(800, 100, 400, 200), 0);
        RouteRequest f1 = edge("F1", end(pool, 600, 200, Side.EAST), end(lane, 800, 200, Side.WEST));
        RoutingRequest request = request(List.of(pool, lane), f1);

        Run run = route(request);

        assertConnected(request, f1, run.routed(f1.edgeId()));
        assertEquals(Polyline.of(new Point(600, 200), new Point(800, 200)), run.routed(f1.edgeId()).route());
        assertEquals(0.5, run.recorder.buffer(), "ポートを持つ true がなければ G");
        assertEquals(2, run.recorder.childIds().size(), "グラフには仮想要素しかない");
        assertValidated(request, run);
    }

    @Test
    void 小数座標の接続点と余白40のfalse() {
        Node pool = passable("POOL-001001", new Rect(0, 0, 600.25, 400), 40);
        Node t = obstacle("TSK-001017", new Rect(800, 170, 100, 60));
        RouteRequest f1 = edge("F1", end(pool, 600.25, 200, Side.EAST), end(t, 800, 200, Side.WEST));
        RoutingRequest request = request(List.of(pool, t), f1);

        Run run = route(request);

        assertConnected(request, f1, run.routed(f1.edgeId()));
        assertEquals(Polyline.of(new Point(600.25, 200), new Point(800, 200)), run.routed(f1.edgeId()).route(), "余白 40 は使わない");
        assertEquals(0.5, run.recorder.buffer());
        assertValidated(request, run);
    }

    @Test
    void 拒否した辺の接続点には仮想要素を作らず正常な辺だけを配線する() {
        Node pool = passable("POOL-001001", new Rect(0, 0, 600, 400), 0);
        Node t = obstacle("TSK-001017", new Rect(800, 170, 100, 60));
        RouteRequest bad = edge("BAD", end(pool, 560, 200, Side.EAST), end(t, 800, 200, Side.WEST));
        RouteRequest f1 = edge("F1", end(pool, 600, 100, Side.EAST), end(t, 800, 200, Side.WEST));
        RoutingRequest request = request(List.of(pool, t), bad, f1);

        Run run = route(request);

        RouteResult.Failed rejected = assertInstanceOf(RouteResult.Failed.class, run.completed().results().get(0));
        assertEquals(RouteFailureKind.INVALID_ENDPOINT, rejected.kind());
        assertEquals("接続元: 接続点 (560.0, 200.0) がノード POOL-001001 Rect[x=0.0, y=0.0, width=600.0, height=400.0] の EAST 辺上にない",
                rejected.reason(), "理由は元のノード ID と本体");
        assertConnected(request, f1, run.routed(f1.edgeId()));
        assertEquals(List.of("TSK-001017", "__end__POOL-001001#EAST#600.0,100.0"), run.recorder.childIds(),
                "拒否した辺の接続点 (560, 200) には仮想要素がない");
        assertEquals(1, run.recorder.roots.size(), "正常な辺を 1 回の起動で配線");
        run.recorder.assertGeometryUnchanged();
        assertNoInternalIds(run.result());
    }

    @Test
    void 同じ要求を繰り返すと同じ経路になる() {
        RoutingRequest request = request(P1_NODES, FLOW_001, FLOW_004);
        Run first = route(request);
        Polyline flow001 = first.routed(FLOW_001.edgeId()).route();
        Polyline flow004 = first.routed(FLOW_004.edgeId()).route();
        for (int i = 0; i < 4; i++) {
            Run again = route(request);
            assertEquals(flow001, again.routed(FLOW_001.edgeId()).route(), (i + 2) + " 回目の flow-001");
            assertEquals(flow004, again.routed(FLOW_004.edgeId()).route(), (i + 2) + " 回目の flow-004");
        }
    }

    /** グラフ全体の失敗でないこと (プロセスの異常がないこと)、配線の前後でノードとポートが動かないこと、内部 ID が出ないこと。 */
    private static void assertValidated(RoutingRequest request, Run run) {
        RoutingResult.Completed completed = run.completed();
        assertEquals(request.edges().size(), completed.results().size(), "1 辺 1 結果");
        assertEquals(request.edges().stream().map(RouteRequest::edgeId).toList(),
                completed.results().stream().map(RouteResult::edgeId).toList(), "結果は入力順");
        completed.results().forEach(r -> assertInstanceOf(RouteResult.Routed.class, r, () -> "辺が配線されなかった: " + r));
        run.recorder.assertGeometryUnchanged();
        assertNoInternalIds(completed);
    }
}
