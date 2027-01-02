package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.RecordingRouter;
import io.github.tsuyoshioiwa.pdk.geometry.Intersections;
import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.layout.ConnectionPoint;
import io.github.tsuyoshioiwa.pdk.layout.EdgeLabelPlacer;
import io.github.tsuyoshioiwa.pdk.layout.LayoutResult;
import io.github.tsuyoshioiwa.pdk.layout.PlacedEdge;
import io.github.tsuyoshioiwa.pdk.layout.PlacedEdgeLabel;
import io.github.tsuyoshioiwa.pdk.layout.PlacedShape;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.RouteConstraints;
import io.github.tsuyoshioiwa.pdk.routing.RouteConstraints.ForbiddenArea;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.FLOW_001;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.FLOW_002;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.FLOW_002_ROUTE;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.FLOW_003;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.FLOW_004;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.LABEL_TEXT;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.N;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.N_BODY;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.P;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.P_BODY;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.T;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.T_BODY;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.U;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.U_BODY;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.VIA;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.dump;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.input;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ビルドの入口を実際のプロセス (libavoid-server) で通す結合試験 (タスク 15j 手順 2・3)。図形配置は本物の
 * {@code LayoutEngine}、配線は本物の {@code LibavoidEdgeRouter} (呼ばれた要求を記録する境界で包む)、辺ラベル配置は
 * 本物の {@code EdgeLabelPlacer}。失敗の注入はここではしない (共通例 P2 はプロセスなしの
 * {@code BuildPipelineTest#共通例P2_辺失敗とグラフ失敗で辺ラベル配置は0回_整列後はTIMEOUT_NO_ROUTE_REVISIT_経路とラベルは公開しない}
 * が偽のルーターで確認している)。
 *
 * <p>共通例 P1 の実座標・各辺の物理的な成立条件・期待する経路は {@link BuildPipelineReproducibilityProbe} にまとめた
 * (別 JVM で起動する探針と同じ入力にするため)。Pool 外周への接続 (flow-001)、P 内部の横断 VIA (flow-004)、N を回避する
 * AUTO (flow-003)、FIXED (flow-002)、2 種類の障害物集合 {T, U} と {N, T, U}、AUTO・VIA・FIXED の辺ラベルを含む。
 *
 * <p>期待値は手計算で、本番コードから生成していない。ルーターの経路のうち flow-001・flow-004 は 15c の実測と同じ直交経路、
 * flow-003 は N のどちら側に迂回するかを固定しない (制約遵守だけを必須にし、実座標は記録する)。
 *
 * <p><b>保証対象と実測対象。</b>入力の列挙順に依らないことが契約で決まっているのは、配置結果 (ID 順)、辺ごとの障害物集合、
 * 探索グループの辺順 ({@link RoutingPlan})、整列後の診断、{@code routes()}・{@code labels()} の辺 ID 順。ルーターの
 * 経路の点列とラベルの位置は実測対象で、逆順入力との比較では検査せずに記録する。
 */
@Tag("integration")
class BuildPipelineIntegrationTest {

    private static final double EPS = 1e-6;

    /** 1 回のビルド。入力と、結果と、ルーターが受けた要求 (呼び出し順)。 */
    private record Run(BuildInput input, BuildResult result, List<RoutingRequest> requests, RoutingPlan plan) {

        PlacedEdge edge(String edgeId) {
            return result.layout().edges().stream().filter(e -> e.id().equals(edgeId)).findFirst()
                    .orElseThrow(() -> new AssertionError("配置結果に辺 " + edgeId + " がない"));
        }

        Polyline route(String edgeId) {
            return result.routes().get(new EdgeId(edgeId));
        }
    }

    private static Run run(boolean reversed) {
        RecordingRouter router = new RecordingRouter();
        BuildInput input = input(reversed, router, new EdgeLabelPlacer()::place);
        BuildResult result = BuildPipeline.run(input);
        RoutingPlan plan = RoutingPlanner.plan(
                new RoutingPlanInput(result.layout(), input.shapeZ(), input.shapeMargin(), input.edgeZ()));
        return new Run(input, result, List.copyOf(router.requests), plan);
    }

    // ---- 検査に使う小さな道具 (LibavoidEdgeRouterPassableIntegrationTest と同じ規則) ----

    private static boolean hasLength(Segment segment) {
        return segment.from().x() != segment.to().x() || segment.from().y() != segment.to().y();
    }

    /** 区間の進行方向 (東西南北)。 */
    private static Side direction(Segment segment) {
        double dx = segment.to().x() - segment.from().x();
        double dy = segment.to().y() - segment.from().y();
        return Math.abs(dx) >= Math.abs(dy) ? (dx > 0 ? Side.EAST : Side.WEST) : (dy > 0 ? Side.SOUTH : Side.NORTH);
    }

    private static Side opposite(Side side) {
        return switch (side) {
            case NORTH -> Side.SOUTH;
            case EAST -> Side.WEST;
            case SOUTH -> Side.NORTH;
            case WEST -> Side.EAST;
        };
    }

    private static Endpoint endpoint(String nodeId, ConnectionPoint connection) {
        return new Endpoint(new NodeId(nodeId), connection.point(), connection.side());
    }

    /** 配置済みの辺から配線要求の辺を組む (FIXED は探索に入らないので、検査のためにここで組む)。 */
    private static RouteRequest requestOf(PlacedEdge edge) {
        return new RouteRequest(new EdgeId(edge.id()), endpoint(edge.sourceId(), edge.source()),
                endpoint(edge.targetId(), edge.target()), edge.points());
    }

    /** 辺を含む探索グループの要求。FIXED なら null。 */
    private static RoutingRequest groupOf(Run run, String edgeId) {
        for (RoutingRequest request : run.requests()) {
            for (RouteRequest edge : request.edges()) {
                if (edge.edgeId().value().equals(edgeId)) {
                    return request;
                }
            }
        }
        return null;
    }

    /** 辺と同じ障害物集合のノード一覧。探索辺はグループの要求、FIXED は計画の FIXED グループから取る。 */
    private static List<Node> nodesOf(Run run, String edgeId) {
        RoutingRequest group = groupOf(run, edgeId);
        if (group != null) {
            return group.nodes();
        }
        for (RoutingPlan.FixedGroup fixed : run.plan().fixedGroups()) {
            if (fixed.edgeIds().stream().anyMatch(id -> id.value().equals(edgeId))) {
                return fixed.nodes();
            }
        }
        throw new AssertionError("辺 " + edgeId + " は探索グループにも FIXED グループにもない");
    }

    /**
     * 経路が接続点と接続方向を守り、true の図形の禁止領域 (余白込み) を通らないこと。始点・終点は接続点に一致し、
     * 最初の長さ 0 でない区間は接続元の辺の外向き、最後の長さ 0 でない区間は接続先の辺の外向きに進む。
     * 禁止領域は {@link RouteConstraints} で再検証する (ルーターとは別。FIXED の検査も同じ計算を共有する)。
     */
    private static void assertConnected(PlacedEdge placed, Polyline route, List<Node> nodes) {
        RouteRequest edge = requestOf(placed);
        String id = edge.edgeId().value();
        assertNotNull(route, id + " の確定経路がない");
        assertEquals(edge.source().position().x(), route.start().x(), EPS, id + " の始点 x は接続点");
        assertEquals(edge.source().position().y(), route.start().y(), EPS, id + " の始点 y は接続点");
        assertEquals(edge.target().position().x(), route.end().x(), EPS, id + " の終点 x は接続点");
        assertEquals(edge.target().position().y(), route.end().y(), EPS, id + " の終点 y は接続点");
        assertTrue(route.isOrthogonal(), id + " の全区間が水平・垂直: " + route.points());
        Segment first = route.segments().stream().filter(BuildPipelineIntegrationTest::hasLength).findFirst()
                .orElseThrow(() -> new AssertionError(id + " に長さ 0 でない区間がない: " + route.points()));
        Segment last = route.segments().stream().filter(BuildPipelineIntegrationTest::hasLength)
                .reduce((a, b) -> b).orElseThrow();
        assertEquals(placed.source().side(), direction(first), id + " の最初の有効線分は接続元の辺から出る: " + route.points());
        assertEquals(placed.target().side(), opposite(direction(last)),
                id + " の最後の有効線分は接続先の辺から入る: " + route.points());
        List<ForbiddenArea> areas = RouteConstraints.forbiddenAreas(nodes);
        RouteConstraints.Violations violations = RouteConstraints.check(edge, route, areas);
        assertTrue(violations.isEmpty(), () -> id + " の経路が制約に違反: " + violations + " " + route.points()
                + " 禁止領域 " + areas);
    }

    private static List<String> ids(Map<EdgeId, ?> byEdgeId) {
        return byEdgeId.keySet().stream().map(EdgeId::value).toList();
    }

    // ---------------------------------------------------------------- 手順 2. P1 を実プロセスで通す

    @Test
    void 共通例P1_実プロセスで全辺を配線し_端点_方向_禁止領域_必須点_固定経路_診断を検査する() {
        Run run = run(false);
        BuildResult result = run.result();
        LayoutResult layout = result.layout();

        // 前提: 配置は手計算どおり。コンテナに接続した端は外周矩形の辺の中央 (P.WEST = (200, 300))
        assertEquals(List.of(), layout.diagnostics(), "前提: P1 は配置診断なし");
        assertEquals(List.of(P), layout.containers().stream().map(c -> c.id()).toList());
        assertEquals(P_BODY, layout.containers().get(0).bounds());
        assertEquals(List.of(N, T, U), layout.shapes().stream().map(PlacedShape::id).toList(), "図形は ID 順");
        assertEquals(N_BODY, layout.shapes().get(0).bounds());
        assertEquals(T_BODY, layout.shapes().get(1).bounds());
        assertEquals(U_BODY, layout.shapes().get(2).bounds());
        assertEquals(List.of(FLOW_001, FLOW_002, FLOW_003, FLOW_004), layout.edges().stream().map(PlacedEdge::id).toList(),
                "辺は ID 順");
        PlacedEdge flow001 = run.edge(FLOW_001);
        PlacedEdge flow002 = run.edge(FLOW_002);
        PlacedEdge flow003 = run.edge(FLOW_003);
        PlacedEdge flow004 = run.edge(FLOW_004);
        assertEquals(new ConnectionPoint(new Point(50, 260), Side.SOUTH), flow001.source());
        assertEquals(new ConnectionPoint(new Point(200, 300), Side.WEST), flow001.target(), "Pool の WEST 辺の中央");
        assertEquals(new ConnectionPoint(new Point(50, 200), Side.NORTH), flow002.source());
        assertEquals(new ConnectionPoint(new Point(750, 200), Side.NORTH), flow002.target());
        assertEquals(List.of(new Point(50, 150), new Point(750, 150)), flow002.points(), "FIXED の折れ点 (始点・終点を含まない)");
        assertEquals(new ConnectionPoint(new Point(100, 230), Side.EAST), flow003.source());
        assertEquals(new ConnectionPoint(new Point(700, 230), Side.WEST), flow003.target());
        assertEquals(flow003.source(), flow004.source());
        assertEquals(flow003.target(), flow004.target());
        assertEquals(List.of(VIA), flow004.points(), "VIA の必須点");

        // 配線計画: 辺ごとの障害物集合とグループ (保証対象。入力の列挙順に依らない)
        RoutingPlan plan = run.plan();
        assertEquals(List.of(FLOW_001, FLOW_002, FLOW_003, FLOW_004), ids(plan.edgeObstacles()));
        assertEquals(Map.of(FLOW_001, List.of(T, U), FLOW_002, List.of(N, T, U), FLOW_003, List.of(N, T, U),
                FLOW_004, List.of(T, U)), obstaclesById(plan), "障害物の判定は shape.z > flow.z (N は flow-004 と z が等しい)");
        assertEquals(List.of(List.of(FLOW_001, FLOW_004), List.of(FLOW_003)),
                plan.groups().stream().map(g -> g.edgeIds().stream().map(EdgeId::value).toList()).toList(),
                "探索グループ [flow-001, flow-004]、[flow-003] (FIXED は探索に入れない)");
        assertEquals(List.of(List.of(T, U), List.of(N, T, U)),
                plan.groups().stream().map(g -> List.copyOf(g.obstacleIds())).toList());
        assertEquals(List.of(List.of(FLOW_002)),
                plan.fixedGroups().stream().map(g -> g.edgeIds().stream().map(EdgeId::value).toList()).toList());
        assertEquals(List.of(List.of(N, T, U)),
                plan.fixedGroups().stream().map(g -> List.copyOf(g.obstacleIds())).toList());

        // ルーターは空でない探索グループごとに 1 回、計画の順に呼ぶ。要求のノードは全出現を ID 順に並べ、
        // obstacle だけがグループごとに違う
        assertEquals(2, run.requests().size(), "呼び出しは 2 回 (1 組目、2 組目)");
        assertEquals(List.of(List.of(FLOW_001, FLOW_004), List.of(FLOW_003)),
                run.requests().stream().map(BuildPipelineReproducibilityProbe::edgeIds).toList(),
                "グループの辺順は [flow-001, flow-004]、[flow-003]");
        assertEquals(List.of(List.of(T, U), List.of(N, T, U)), obstaclesOf(run.requests()),
                "グループごとの障害物集合 {T, U} と {N, T, U}");
        for (RoutingRequest request : run.requests()) {
            assertEquals(List.of(N, P, T, U), request.nodes().stream().map(n -> n.id().value()).toList(),
                    "ノードは配置結果の全出現を ID 順に (通過可能な P も含む)");
            assertEquals(List.of(N_BODY, P_BODY, T_BODY, U_BODY), request.nodes().stream().map(Node::body).toList(),
                    "本体は配置結果の矩形そのまま");
            assertEquals(List.of(8.0, 40.0, 4.0, 4.0), request.nodes().stream().map(Node::margin).toList(),
                    "余白は解決済みモデルの値そのまま (P の 40 は探索には使われない)");
            assertEquals(List.of(), request.fixedRoutes(), "FIXED は探索要求に渡さない");
        }
        assertEquals(List.of(true, false, true, true), obstacleFlags(run.requests().get(1)), "2 組目は N も障害物");
        assertEquals(List.of(false, false, true, true), obstacleFlags(run.requests().get(0)), "1 組目は N を通過可能");

        // 禁止領域 (true の図形の余白込み矩形)。手計算: T [-4, 196, 108, 68]、U [696, 196, 108, 68]、N [472, 212, 76, 36]
        assertEquals(List.of(new Rect(-4, 196, 108, 68), new Rect(696, 196, 108, 68)),
                RouteConstraints.forbiddenAreas(run.requests().get(0).nodes()).stream().map(ForbiddenArea::forbidden).toList(),
                "1 組目の禁止領域は T・U だけ (P・N は false なので余白も入れない)");
        assertEquals(List.of(new Rect(472, 212, 76, 36), new Rect(-4, 196, 108, 68), new Rect(696, 196, 108, 68)),
                RouteConstraints.forbiddenAreas(run.requests().get(1).nodes()).stream().map(ForbiddenArea::forbidden).toList(),
                "2 組目の禁止領域は N・T・U");

        // 確定経路は配置に成功した全辺を過不足なく、辺 ID 順に持つ (欠落・二重登録なし。写像なので二重は構造上ない)
        assertEquals(List.of(FLOW_001, FLOW_002, FLOW_003, FLOW_004), ids(result.routes()),
                "配置済みの全辺の ID と一致する");
        assertEquals(layout.edges().stream().map(PlacedEdge::id).toList(), ids(result.routes()),
                "routes のキーは配置済みの全辺 ID と同じ集合・順序");

        // 各辺: 端点・方向・直交・禁止領域 (RouteConstraints で再検証)
        for (String edgeId : List.of(FLOW_001, FLOW_002, FLOW_003, FLOW_004)) {
            assertConnected(run.edge(edgeId), run.route(edgeId), nodesOf(run, edgeId));
        }

        // flow-001 (AUTO): Pool の WEST 辺の接続点に東から入る。15c と同じ経路
        assertEquals(Polyline.of(new Point(50, 260), new Point(50, 300), new Point(200, 300)), run.route(FLOW_001),
                "T.SOUTH から出て P.WEST (200, 300) で終わる");
        // flow-004 (VIA): 必須点を始点と終点の間の頂点として通り、P の本体の内部を横切る。N は障害物ではないので直進
        List<Point> points004 = run.route(FLOW_004).points();
        assertTrue(points004.indexOf(VIA) > 0 && points004.indexOf(VIA) < points004.size() - 1,
                "必須点は始点と終点の間の頂点: " + points004);
        assertEquals(Polyline.of(new Point(100, 230), VIA, new Point(700, 230)), run.route(FLOW_004),
                "P の内部を迂回なく直進 (N の本体を通る)");
        assertTrue(Intersections.crossesInterior(run.route(FLOW_004), P_BODY), "P の内部 (x ∈ (200, 600)) を横切る");
        // flow-003 (AUTO): 直線 y = 230 は N の禁止領域 [472, 212, 76, 36] を横切るので (前提)、N の外を迂回する。
        // どちら側に迂回するかは固定しない (禁止領域を通らないことは上の再検証で確認済み。実座標は記録)
        assertTrue(Intersections.crossesInterior(
                Polyline.of(new Point(100, 230), new Point(700, 230)), new Rect(472, 212, 76, 36)),
                "前提: 直線は N の禁止領域を通る");
        assertTrue(run.route(FLOW_003).points().size() > 2, "迂回するので折れ点がある: " + run.route(FLOW_003).points());
        // flow-002 (FIXED): 検査済みの元の点列と同一 (始点・折れ点・終点)。点は変えない
        assertEquals(FLOW_002_ROUTE, run.route(FLOW_002).points(), "FIXED の確定経路は元の点列");

        // 診断: ERROR なし、整列済み。今回は警告もない (VIA の再探索もない)
        assertFalse(result.hasErrors());
        assertEquals(List.of(), result.diagnostics(), "警告なし・ERROR なし");
        assertEquals(Diagnostics.sorted(result.diagnostics()), result.diagnostics(), "整列済み");

        // 記録: 実座標 (結果書に写す)
        System.out.println("P1 (実プロセス):\n" + dump(result, run.requests()));
    }

    /** 辺 ID → 障害物 ID の列 (比較用)。 */
    private static Map<String, List<String>> obstaclesById(RoutingPlan plan) {
        Map<String, List<String>> byId = new LinkedHashMap<>();
        for (Map.Entry<EdgeId, Set<String>> entry : plan.edgeObstacles().entrySet()) {
            byId.put(entry.getKey().value(), List.copyOf(entry.getValue()));
        }
        return byId;
    }

    private static List<List<String>> obstaclesOf(List<RoutingRequest> requests) {
        return requests.stream().map(r -> r.nodes().stream().filter(Node::obstacle).map(n -> n.id().value()).toList()).toList();
    }

    private static List<Boolean> obstacleFlags(RoutingRequest request) {
        return request.nodes().stream().map(Node::obstacle).toList();
    }

    // ---------------------------------------------------------------- 手順 2. 辺ラベル

    @Test
    void 共通例P1_辺ラベルは_AUTO_VIA_FIXEDとも確定経路から計測される() {
        Run run = run(false);
        BuildResult result = run.result();

        assertEquals(List.of(FLOW_001, FLOW_002, FLOW_004), ids(result.labels()), "ラベル付きの 3 辺だけ、辺 ID 順");
        assertEquals(List.of(), result.diagnostics(), "ラベルの警告・不成立なし");
        assertFalse(result.hasErrors());

        // 各ラベルの選択線分は、その辺の確定経路の線分そのもの (FIXED は元の点列、AUTO・VIA はルーターの経路)
        for (String edgeId : List.of(FLOW_001, FLOW_002, FLOW_004)) {
            PlacedEdgeLabel label = result.labels().get(new EdgeId(edgeId));
            List<Segment> segments = run.route(edgeId).segments();
            assertTrue(label.segmentIndex() < segments.size(), edgeId + " の選択線分の索引が経路の範囲内");
            assertEquals(segments.get(label.segmentIndex()), label.segment(), edgeId + " の選択線分は確定経路の線分");
            assertEquals(1, label.lines().size(), edgeId + " は 1 行");
            assertEquals(LABEL_TEXT, label.lines().get(0).text());
            assertTrue(label.area().contains(label.lines().get(0).start()), edgeId + " の行の開始点は領域の中 (ベースライン)");
        }

        // 期待値 (手計算)。「承認」は送り幅 24、行ボックスの高さ 12。水平線分 (中点 (mx, my)) の上側 (間隔 4) なら
        // 領域は Rect(mx − 12, my − 16, 24, 12)、行の開始点の x は mx − 12。AUTO は最長線分 (同長なら始点に近い方)
        PlacedEdgeLabel label001 = result.labels().get(new EdgeId(FLOW_001));
        // 経路 (50, 260) → (50, 300) → (200, 300)。長さ 50 と 150 → 索引 1、中点 (125, 300)
        assertEquals(1, label001.segmentIndex());
        assertEquals(new Segment(new Point(50, 300), new Point(200, 300)), label001.segment());
        assertEquals(new Rect(113, 284, 24, 12), label001.area());
        assertEquals(113, label001.lines().get(0).start().x(), EPS);

        PlacedEdgeLabel label002 = result.labels().get(new EdgeId(FLOW_002));
        // 経路 (50, 200) → (50, 150) → (750, 150) → (750, 200)。長さ 50, 700, 50 → 索引 1、中点 (400, 150)
        assertEquals(1, label002.segmentIndex());
        assertEquals(new Segment(new Point(50, 150), new Point(750, 150)), label002.segment());
        assertEquals(new Rect(388, 134, 24, 12), label002.area());
        assertEquals(388, label002.lines().get(0).start().x(), EPS);

        PlacedEdgeLabel label004 = result.labels().get(new EdgeId(FLOW_004));
        // 経路 (100, 230) → (400, 230) → (700, 230)。同長 300 → 始点に近い方、索引 0、中点 (250, 230)
        assertEquals(0, label004.segmentIndex());
        assertEquals(new Segment(new Point(100, 230), new Point(400, 230)), label004.segment());
        assertEquals(new Rect(238, 214, 24, 12), label004.area());
        assertEquals(238, label004.lines().get(0).start().x(), EPS);

        // 行の開始点の y は行ボックス (領域) の中で、上端より下・下端より上 (ベースライン。同梱フォントの計測で決まる。
        // 実測値は結果書と BuildPipelineReproducibilityProbe の出力に記録する)
        for (PlacedEdgeLabel label : List.of(label001, label002, label004)) {
            double baseline = label.lines().get(0).start().y();
            assertTrue(baseline > label.area().y() && baseline < label.area().bottom(),
                    () -> "ベースライン " + baseline + " は行ボックス " + label.area() + " の中");
        }
    }

    // ---------------------------------------------------------------- 手順 3. 入力を逆順にする

    @Test
    void 入力を逆順にしてもグループの辺順と診断は同じ_経路の点列とラベルは記録する() {
        Run normal = run(false);
        Run reversed = run(true);

        // 前提: 逆順にした入力は同じ中身で順序だけが逆
        assertEquals(List.of(U, T, N), reversed.input().layout().shapes().stream().map(s -> s.id()).toList());
        assertEquals(List.of(FLOW_004, FLOW_003, FLOW_002, FLOW_001),
                reversed.input().layout().edges().stream().map(e -> e.id()).toList());
        assertEquals(normal.input().shapeZ(), reversed.input().shapeZ());
        assertEquals(normal.input().edgeLabels(), reversed.input().edgeLabels());

        // 保証対象: グループの辺順 (ルーターが受けた要求と RoutingPlan)、配置結果、整列後の診断、辺 ID 順
        assertEquals(normal.requests(), reversed.requests(), "ルーターが受けた要求 (グループの辺順・ノード・障害物) は同じ");
        assertEquals(normal.plan(), reversed.plan(), "RoutingPlan (辺ごとの障害物集合・探索グループ・FIXED グループ) は同じ");
        assertEquals(normal.result().layout(), reversed.result().layout(), "配置結果は ID 順で入力の順序に依らない");
        assertEquals(normal.result().diagnostics(), reversed.result().diagnostics(), "整列後の診断は同じ");
        assertEquals(ids(normal.result().routes()), ids(reversed.result().routes()));
        assertEquals(ids(normal.result().labels()), ids(reversed.result().labels()));

        // 実測対象: 経路の点列とラベルの位置。検査せずに記録する (結果書に写す)
        boolean sameRoutes = normal.result().routes().equals(reversed.result().routes());
        boolean sameLabels = normal.result().labels().equals(reversed.result().labels());
        System.out.println("逆順入力: 経路の点列は「" + (sameRoutes ? "同じ" : "違う") + "」、ラベルは「"
                + (sameLabels ? "同じ" : "違う") + "」");
        if (!sameRoutes || !sameLabels) {
            System.out.println("逆順入力 (通常):\n" + dump(normal.result(), normal.requests()));
            System.out.println("逆順入力 (逆順):\n" + dump(reversed.result(), reversed.requests()));
        }
    }
}
