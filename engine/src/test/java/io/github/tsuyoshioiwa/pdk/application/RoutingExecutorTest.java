package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.application.RoutingPlan.RoutingGroup;
import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.layout.ConnectionPoint;
import io.github.tsuyoshioiwa.pdk.layout.LayoutResult;
import io.github.tsuyoshioiwa.pdk.layout.PlacedContainer;
import io.github.tsuyoshioiwa.pdk.layout.PlacedEdge;
import io.github.tsuyoshioiwa.pdk.layout.PlacedShape;
import io.github.tsuyoshioiwa.pdk.layout.RoutingMode;
import io.github.tsuyoshioiwa.pdk.layout.ShapeKind;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.EdgeRouter;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RouteWarning;
import io.github.tsuyoshioiwa.pdk.routing.RouteWarningKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * グループ実行を偽の {@link EdgeRouter} でプロセスなしに試験する (ADR-0021 決定1・2、ADR-0022 決定2 の工程 5 と決定4、
 * ADR-0023 決定2・3)。偽のルーターは呼ばれた要求を記録し、呼び出しごとに脚本化した応答を返す。期待値は手計算で、
 * 本番コードから生成していない。
 *
 * <p>共通例 P2 (docs/plans/14-15-implementation-plan.md) は P1 の図形に 3 辺を加えて組む。図形は
 * {@code RoutingPlannerTest} と同じ。Pool P [200, 100, 400, 300] (コンテナ、z = −100)、注釈 N [650, 100, 60, 20] (−15、
 * 端点にならない)、Task T [0, 200, 100, 60] と U [700, 200, 100, 60] (ともに 0)、余白は 4。T.EAST (100, 230)、
 * T.SOUTH (50, 260)、U.WEST (700, 230)、P.WEST (200, 250)。
 *
 * <p>要求 1 [flow-001, flow-004] は flow-004 だけ NO_ROUTE (flow-001 は警告つきで成功)、要求 2 [flow-003, flow-005] は
 * TIMEOUT、要求 3 [flow-006, flow-007] は未実行。呼び出しは 2 回、ERROR は TIMEOUT、NO_ROUTE の順に 2 件。
 */
class RoutingExecutorTest {

    private static final String FLOW_001 = "flow-001";
    private static final String FLOW_002 = "flow-002";
    private static final String FLOW_003 = "flow-003";
    private static final String FLOW_004 = "flow-004";
    private static final String FLOW_005 = "flow-005";
    private static final String FLOW_006 = "flow-006";
    private static final String FLOW_007 = "flow-007";
    /** 要求にない辺 ID (ルーターの契約違反の試験だけが使う)。 */
    private static final String FLOW_009 = "flow-009";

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
    private static final ConnectionPoint P_WEST = ConnectionPoint.at(P_BODY, Side.WEST);

    private static final String REVISIT_REASON = "辺「flow-001」が Point[x=250.0, y=60.0] を再訪する (初回は必須点 0、再訪は区間 2)";
    private static final String TIMEOUT_REASON = "配線処理がタイムアウトしました。";
    private static final String NO_ROUTE_REASON = "経路が返らない";

    /** 診断の比較に使う要約 (重大度、コード、対象)。文は routing のもので、P2 では完全一致でも比べる。 */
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
            assertTrue(diagnostics.stream().allMatch(d -> d.phase() == Phase.ROUTING), "phase はすべて ROUTING");
            assertTrue(diagnostics.stream().noneMatch(d -> d.message().isBlank()), "文言は空白でない");
            return diagnostics.stream().map(D::of).toList();
        }
    }

    /**
     * 偽のルーター。呼ばれた要求を記録し、呼び出し順に脚本の応答を返す。脚本を使い切った後に呼ばれたら失敗させる
     * (「呼ばれないはずのグループが呼ばれた」を検出する)。
     */
    private static final class FakeRouter implements EdgeRouter {

        private final List<RoutingRequest> requests = new ArrayList<>();
        private final List<Function<RoutingRequest, RoutingResult>> script;

        @SafeVarargs
        FakeRouter(Function<RoutingRequest, RoutingResult>... steps) {
            this.script = List.of(steps);
        }

        @Override
        public RoutingResult route(RoutingRequest request) {
            int call = requests.size();
            requests.add(request);
            if (call >= script.size()) {
                throw new AssertionError((call + 1) + " 回目の呼び出しはないはず (辺 " + edgeIds(request) + ")");
            }
            return script.get(call).apply(request);
        }

        int calls() {
            return requests.size();
        }

        /** 呼ばれた要求ごとの辺 ID の列。 */
        List<List<String>> calledEdgeIds() {
            return requests.stream().map(RoutingExecutorTest::edgeIds).toList();
        }
    }

    /** 呼び出しにかかわらず固定の応答を返す。 */
    private static Function<RoutingRequest, RoutingResult> returns(RoutingResult response) {
        return request -> response;
    }

    /** 要求の各辺を警告なしの成功として、要求の順に返す。経路は {@code routes} から辺 ID で引く。 */
    private static Function<RoutingRequest, RoutingResult> allRouted(Map<EdgeId, Polyline> routes) {
        return request -> completed(request.edges().stream()
                .map(edge -> (RouteResult) new RouteResult.Routed(edge.edgeId(), routes.get(edge.edgeId())))
                .toList());
    }

    /** {@link #allRouted} と同じ結果を逆順で返す (EdgeRouter の契約の「入力と同じ順序」をわざと破る)。 */
    private static Function<RoutingRequest, RoutingResult> allRoutedReversed(Map<EdgeId, Polyline> routes) {
        return request -> {
            List<RouteResult> results = new ArrayList<>(request.edges().stream()
                    .map(edge -> (RouteResult) new RouteResult.Routed(edge.edgeId(), routes.get(edge.edgeId())))
                    .toList());
            Collections.reverse(results);
            return completed(results);
        };
    }

    private static RoutingResult.Completed completed(List<RouteResult> results) {
        return new RoutingResult.Completed(results);
    }

    private static RoutingResult.Completed completed(RouteResult... results) {
        return completed(List.of(results));
    }

    private static RouteResult.Routed routed(String edgeId, Map<EdgeId, Polyline> routes, RouteWarning... warnings) {
        return new RouteResult.Routed(new EdgeId(edgeId), routes.get(new EdgeId(edgeId)), List.of(warnings));
    }

    private static RouteResult.Failed failed(String edgeId, RouteFailureKind kind, String reason) {
        return new RouteResult.Failed(new EdgeId(edgeId), kind, reason);
    }

    private static RoutingResult.Failed graphFailed(RoutingFailureKind kind) {
        return new RoutingResult.Failed(kind, kind + " の理由");
    }

    private static RouteWarning warning(String edgeId, RouteWarningKind kind, String reason) {
        return new RouteWarning(new EdgeId(edgeId), kind, reason);
    }

    /** 辺 ID ごとに異なる経路 (y を番号で変える)。辺と経路の取り違えが検出できるようにする。 */
    private static Map<EdgeId, Polyline> routes(String... edgeIds) {
        Map<EdgeId, Polyline> routes = new LinkedHashMap<>();
        for (int i = 0; i < edgeIds.length; i++) {
            routes.put(new EdgeId(edgeIds[i]), Polyline.of(new Point(0, 10 * i), new Point(100, 10 * i)));
        }
        return routes;
    }

    private static List<String> edgeIds(RoutingRequest request) {
        return request.edges().stream().map(edge -> edge.edgeId().value()).toList();
    }

    private static List<String> edgeIds(Map<EdgeId, Polyline> routes) {
        return routes.keySet().stream().map(EdgeId::value).toList();
    }

    private static Set<String> targets(List<BuildDiagnostic> diagnostics) {
        Set<String> ids = new HashSet<>();
        diagnostics.forEach(d -> ids.addAll(d.targetIds()));
        return ids;
    }

    // ---------------------------------------------------------------- テストデータ (P1 の図形)

    private static PlacedShape rectangle(String id, Rect body) {
        return new PlacedShape(id, null, body, ShapeKind.RECTANGLE);
    }

    private static PlacedEdge auto(String id, String source, ConnectionPoint from, String target, ConnectionPoint to) {
        return new PlacedEdge(id, source, target, from, to, RoutingMode.AUTO, List.of());
    }

    private static PlacedEdge via(String id, String source, ConnectionPoint from, String target, ConnectionPoint to,
                                  List<Point> points) {
        return new PlacedEdge(id, source, target, from, to, RoutingMode.VIA, points);
    }

    private static PlacedEdge fixed(String id, String source, ConnectionPoint from, String target, ConnectionPoint to,
                                    List<Point> points) {
        return new PlacedEdge(id, source, target, from, to, RoutingMode.FIXED, points);
    }

    /** P1 の図形と辺から配線計画を組む。余白は 4 (型の既定値は未決。仮置き)。 */
    private static RoutingPlan plan(List<PlacedEdge> edges, Map<String, Integer> edgeZ) {
        Map<String, Integer> shapeZ = new LinkedHashMap<>();
        shapeZ.put(P, -100);
        shapeZ.put(N, -15);
        shapeZ.put(T, 0);
        shapeZ.put(U, 0);
        Map<String, Double> margins = new LinkedHashMap<>();
        for (String id : List.of(P, N, T, U)) {
            margins.put(id, 4.0);
        }
        LayoutResult layout = new LayoutResult(
                List.of(new PlacedContainer(P, null, P_BODY)),
                List.of(rectangle(N, N_BODY), rectangle(T, T_BODY), rectangle(U, U_BODY)),
                edges, List.of());
        return RoutingPlanner.plan(new RoutingPlanInput(layout, shapeZ, margins, edgeZ));
    }

    /** 辺 ID → z を順に組む。 */
    private static Map<String, Integer> z(Object... pairs) {
        Map<String, Integer> z = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            z.put((String) pairs[i], (Integer) pairs[i + 1]);
        }
        return z;
    }

    /** 探索グループの辺 ID の列 (グループ間は最小辺 ID 順)。 */
    private static List<List<String>> groupIds(RoutingPlan plan) {
        return plan.groups().stream().map(group -> edgeIds(group.request())).toList();
    }

    private static PlacedEdge flow001() {
        return auto(FLOW_001, T, T_SOUTH, P, P_WEST);                 // z = −10 → {T, U}
    }

    private static PlacedEdge flow002Fixed() {
        return fixed(FLOW_002, T, T_EAST, U, U_WEST, List.of(new Point(400, 180)));
    }

    private static PlacedEdge flow003() {
        return auto(FLOW_003, T, T_EAST, U, U_WEST);                  // z = −20 → {N, T, U}
    }

    private static PlacedEdge flow004Via() {
        return via(FLOW_004, T, T_EAST, U, U_WEST, List.of(new Point(400, 230)));   // z = −15 → {T, U} (P の内部を通る)
    }

    private static PlacedEdge flow005() {
        return auto(FLOW_005, U, U_WEST, T, T_EAST);                  // z = −20 → {N, T, U}
    }

    private static PlacedEdge flow006() {
        return auto(FLOW_006, T, T_EAST, U, U_WEST);                  // z = 10 → {} (すべて通過可能)
    }

    private static PlacedEdge flow007() {
        return auto(FLOW_007, U, U_WEST, T, T_EAST);                  // z = 10 → {}
    }

    /** P2 の図。P1 に flow-005 (z = −20)、flow-006・flow-007 (z = 10) を加える。 */
    private static RoutingPlan p2() {
        RoutingPlan plan = plan(List.of(flow001(), flow002Fixed(), flow003(), flow004Via(), flow005(), flow006(), flow007()),
                z(FLOW_001, -10, FLOW_002, -20, FLOW_003, -20, FLOW_004, -15, FLOW_005, -20, FLOW_006, 10, FLOW_007, 10));
        assertEquals(List.of(List.of(FLOW_001, FLOW_004), List.of(FLOW_003, FLOW_005), List.of(FLOW_006, FLOW_007)),
                groupIds(plan), "前提: 探索グループは 3 つ (P2 の要求 1、2、3)");
        assertEquals(List.of(List.of(FLOW_002)),
                plan.fixedGroups().stream().map(group -> group.edgeIds().stream().map(EdgeId::value).toList()).toList(),
                "前提: flow-002 は FIXED のグループ");
        return plan;
    }

    // ---------------------------------------------------------------- 受入 1. 共通例 P2

    @Test
    void 共通例P2_呼び出しは2回で要求3は呼ばれず_整列後のERRORはTIMEOUT_次にNO_ROUTE_未実行グループは0件_先行するWARNINGは保持_経路は公開しない() {
        Map<EdgeId, Polyline> routes = routes(FLOW_001);
        FakeRouter router = new FakeRouter(
                // 要求 1: flow-001 は警告つきで成功、flow-004 だけ NO_ROUTE
                returns(completed(
                        routed(FLOW_001, routes, warning(FLOW_001, RouteWarningKind.REVISIT, REVISIT_REASON)),
                        failed(FLOW_004, RouteFailureKind.NO_ROUTE, NO_ROUTE_REASON))),
                // 要求 2: グラフ全体が TIMEOUT。要求 3 は未実行 (脚本にないので呼ばれれば失敗する)
                returns(new RoutingResult.Failed(RoutingFailureKind.TIMEOUT, TIMEOUT_REASON)));
        RoutingPlan plan = p2();

        RoutingExecutionResult result = RoutingExecutor.execute(new RoutingExecutionInput(plan, router));

        // 呼び出しは 2 回。要求は計画のグループのものと同じ順序・同じインスタンス
        assertEquals(2, router.calls(), "呼び出しは 2 回 (要求 1、要求 2)。要求 3 は呼ばれない");
        assertEquals(List.of(List.of(FLOW_001, FLOW_004), List.of(FLOW_003, FLOW_005)), router.calledEdgeIds());
        for (int i = 0; i < 2; i++) {
            RoutingGroup group = plan.groups().get(i);
            assertSame(group.request(), router.requests.get(i), "要求は組み直さず計画のものをそのまま渡す");
        }
        assertTrue(result.aborted(), "要求 2 がグラフ全体の失敗なので中断した");

        // 収集順: グループ 1 (flow-001 の警告、flow-004 の失敗) → グループ 2 (TIMEOUT 1 件、対象は全辺 ID の昇順)
        List<BuildDiagnostic> expectedCollected = List.of(
                new BuildDiagnostic(Severity.WARNING, Phase.ROUTING, "REVISIT", List.of(FLOW_001), REVISIT_REASON),
                new BuildDiagnostic(Severity.ERROR, Phase.ROUTING, "NO_ROUTE", List.of(FLOW_004), NO_ROUTE_REASON),
                new BuildDiagnostic(Severity.ERROR, Phase.ROUTING, "TIMEOUT", List.of(FLOW_003, FLOW_005), TIMEOUT_REASON));
        assertEquals(expectedCollected, result.diagnostics(), "文言は routing のものを引き継ぐ。整列はしない");

        // 整列は呼び出し側が 1 回。ERROR は TIMEOUT (対象 flow-003、flow-005)、NO_ROUTE (対象 flow-004) の順 (ADR-0023 決定4)
        List<BuildDiagnostic> shown = Diagnostics.sorted(result.diagnostics());
        assertEquals(List.of(
                D.error("TIMEOUT", FLOW_003, FLOW_005),
                D.error("NO_ROUTE", FLOW_004),
                D.warning("REVISIT", FLOW_001)), D.all(shown));
        assertEquals(List.of("TIMEOUT", "NO_ROUTE"),
                shown.stream().filter(BuildDiagnostic::isError).map(BuildDiagnostic::code).toList(), "ERROR は 2 件");
        assertTrue(Diagnostics.hasErrors(result.diagnostics()));

        // 未実行のグループ (flow-006、flow-007) と FIXED (flow-002) に診断を作らない。対象は要求 1・2 の辺 ID だけ
        assertEquals(Set.of(FLOW_001, FLOW_003, FLOW_004, FLOW_005), targets(result.diagnostics()));
        assertEquals(Map.of(), result.routes(), "ERROR があるので確定経路を公開しない (成功した flow-001 も)");
    }

    // ---------------------------------------------------------------- 受入 2. 停止規則

    @Test
    void 先頭グループの全体失敗なら呼び出しは1回で中断する_診断は1件で原因種別ごとに同じ扱い_経路は空() {
        for (RoutingFailureKind kind : RoutingFailureKind.values()) {
            FakeRouter router = new FakeRouter(returns(graphFailed(kind)));

            RoutingExecutionResult result = RoutingExecutor.execute(new RoutingExecutionInput(p2(), router));

            assertEquals(1, router.calls(), kind + ": 先頭グループで止まり、後続は呼ばない");
            assertEquals(List.of(D.error(kind.name(), FLOW_001, FLOW_004)), D.all(result.diagnostics()),
                    kind + ": グラフ全体の失敗は 1 件、対象は失敗したグループの全辺 ID (辺の数だけ作らない)");
            assertEquals(kind + " の理由", result.diagnostics().get(0).message(), kind.toString());
            assertTrue(result.aborted(), kind + ": 中断した");
            assertEquals(Map.of(), result.routes(), kind + ": 経路は公開しない");
        }
    }

    @Test
    void 最後のグループの全体失敗でも全グループは呼ばれ_中断として_それまでの辺失敗と警告を保持する() {
        Map<EdgeId, Polyline> routes = routes(FLOW_001, FLOW_003, FLOW_004, FLOW_005, FLOW_006, FLOW_007);
        FakeRouter router = new FakeRouter(
                allRouted(routes),                                                    // 要求 1 は全辺成功
                returns(completed(                                                    // 要求 2 は flow-003 だけ失敗、flow-005 は警告つきで成功
                        failed(FLOW_003, RouteFailureKind.INVALID_ENDPOINT, "接続点が不正"),
                        routed(FLOW_005, routes, warning(FLOW_005, RouteWarningKind.SELF_CROSSING, "自己交差")))),
                returns(graphFailed(RoutingFailureKind.PROTOCOL_ERROR)));            // 要求 3 がグラフ全体の失敗

        RoutingExecutionResult result = RoutingExecutor.execute(new RoutingExecutionInput(p2(), router));

        assertEquals(3, router.calls(), "全体失敗は最後のグループなので全グループを呼ぶ");
        assertEquals(List.of(
                D.error("INVALID_ENDPOINT", FLOW_003),
                D.warning("SELF_CROSSING", FLOW_005),
                D.error("PROTOCOL_ERROR", FLOW_006, FLOW_007)), D.all(result.diagnostics()),
                "直前までの辺失敗と警告を保持し、全体失敗は 1 件を追加する (ADR-0021 決定2)");
        assertTrue(result.aborted(), "最後のグループでも全体失敗なら中断");
        assertEquals(Map.of(), result.routes());
    }

    @Test
    void 辺失敗だけなら最後まで実行する_全グループが呼ばれ_辺失敗を集約し_経路は公開しない() {
        Map<EdgeId, Polyline> routes = routes(FLOW_001, FLOW_003, FLOW_004, FLOW_005, FLOW_006, FLOW_007);
        FakeRouter router = new FakeRouter(
                // 要求 1 は全辺が失敗 (Completed + Failed のみ)。それでも次のグループへ進む
                returns(completed(
                        failed(FLOW_001, RouteFailureKind.NO_ROUTE, "a"),
                        failed(FLOW_004, RouteFailureKind.UNSATISFIABLE_CONSTRAINT, "b"))),
                // 要求 2 は警告つきの成功と失敗の混在。結果はあえて失敗を先に返す
                returns(completed(
                        failed(FLOW_005, RouteFailureKind.INVALID_ENDPOINT, "d"),
                        routed(FLOW_003, routes, warning(FLOW_003, RouteWarningKind.POINT_CONTACT, "c")))),
                allRouted(routes));                                                   // 要求 3 は全辺成功

        RoutingExecutionResult result = RoutingExecutor.execute(new RoutingExecutionInput(p2(), router));

        assertEquals(3, router.calls(), "辺失敗だけなら全グループを実行する");
        assertFalse(result.aborted(), "グラフ全体の失敗はないので中断しない");
        // 収集順はグループ → 要求の辺の順 (辺 ID の辞書順)。ルーターの返却順 (flow-005 が先) には引きずられない
        assertEquals(List.of(
                D.error("NO_ROUTE", FLOW_001), D.error("UNSATISFIABLE_CONSTRAINT", FLOW_004),
                D.warning("POINT_CONTACT", FLOW_003), D.error("INVALID_ENDPOINT", FLOW_005)),
                D.all(result.diagnostics()));
        // 整列は呼び出し側。ERROR が先で、targetIds の先頭の ID で flow-001 < flow-004 < flow-005 (code より先に比べる)
        assertEquals(List.of(
                D.error("NO_ROUTE", FLOW_001), D.error("UNSATISFIABLE_CONSTRAINT", FLOW_004),
                D.error("INVALID_ENDPOINT", FLOW_005), D.warning("POINT_CONTACT", FLOW_003)),
                D.all(Diagnostics.sorted(result.diagnostics())));
        assertEquals(Map.of(), result.routes(), "ERROR が 1 件でもあれば確定経路を公開しない (成功した辺も)");
    }

    @Test
    void 辺失敗の種別で継続規則を変えない_どの種別でも次のグループを呼ぶ() {
        Map<EdgeId, Polyline> routes = routes(FLOW_001, FLOW_003, FLOW_004, FLOW_005, FLOW_006, FLOW_007);
        for (RouteFailureKind kind : RouteFailureKind.values()) {
            FakeRouter router = new FakeRouter(
                    returns(completed(failed(FLOW_001, kind, "x"), routed(FLOW_004, routes))),
                    allRouted(routes), allRouted(routes));

            RoutingExecutionResult result = RoutingExecutor.execute(new RoutingExecutionInput(p2(), router));

            assertEquals(3, router.calls(), kind + ": 辺単位の失敗では止まらない");
            assertEquals(List.of(D.error(kind.name(), FLOW_001)), D.all(result.diagnostics()), kind.toString());
            assertFalse(result.aborted(), kind.toString());
            assertEquals(Map.of(), result.routes(), kind + ": ERROR なので経路は空");
        }
    }

    @Test
    void 全成功なら診断なしで全経路を辺ID順に返す_中断しない() {
        Map<EdgeId, Polyline> routes = routes(FLOW_001, FLOW_003, FLOW_004, FLOW_005, FLOW_006, FLOW_007);
        FakeRouter router = new FakeRouter(allRouted(routes), allRouted(routes), allRouted(routes));

        RoutingExecutionResult result = RoutingExecutor.execute(new RoutingExecutionInput(p2(), router));

        assertEquals(3, router.calls());
        assertEquals(List.of(), result.diagnostics());
        assertFalse(Diagnostics.hasErrors(result.diagnostics()));
        assertFalse(result.aborted());
        assertEquals(List.of(FLOW_001, FLOW_003, FLOW_004, FLOW_005, FLOW_006, FLOW_007), edgeIds(result.routes()),
                "全辺の経路を辺 ID の辞書順に");
        routes.forEach((id, route) -> assertSame(route, result.routes().get(id), id.value() + " はルーターの点列そのもの"));
    }

    @Test
    void 警告だけなら経路を公開し_警告は種別と文言を保って残る() {
        Map<EdgeId, Polyline> routes = routes(FLOW_001, FLOW_003, FLOW_004, FLOW_005);
        RoutingPlan plan = plan(List.of(flow001(), flow003(), flow004Via(), flow005()),
                z(FLOW_001, -10, FLOW_003, -20, FLOW_004, -15, FLOW_005, -20));
        assertEquals(List.of(List.of(FLOW_001, FLOW_004), List.of(FLOW_003, FLOW_005)), groupIds(plan), "前提: 2 グループ");
        FakeRouter router = new FakeRouter(
                returns(completed(
                        routed(FLOW_001, routes,
                                warning(FLOW_001, RouteWarningKind.REVISIT, "再訪"),
                                warning(FLOW_001, RouteWarningKind.POINT_CONTACT, "点接触")),
                        routed(FLOW_004, routes))),
                returns(completed(
                        routed(FLOW_003, routes),
                        routed(FLOW_005, routes, warning(FLOW_005, RouteWarningKind.SELF_CROSSING, "自己交差")))));

        RoutingExecutionResult result = RoutingExecutor.execute(new RoutingExecutionInput(plan, router));

        assertEquals(List.of(
                D.warning("REVISIT", FLOW_001), D.warning("POINT_CONTACT", FLOW_001), D.warning("SELF_CROSSING", FLOW_005)),
                D.all(result.diagnostics()), "収集順はグループ → 辺 → 警告の並び");
        assertEquals(List.of("再訪", "点接触", "自己交差"),
                result.diagnostics().stream().map(BuildDiagnostic::message).toList(), "文言は引き継ぐ");
        assertFalse(result.aborted());
        assertEquals(List.of(FLOW_001, FLOW_003, FLOW_004, FLOW_005), edgeIds(result.routes()), "WARNING だけなら経路を返す");
        routes.forEach((id, route) -> assertSame(route, result.routes().get(id)));
    }

    @Test
    void 探索グループがなければルーターを呼ばない_FIXEDだけと辺なしなら空の結果_空の要求のグループも呼ばない() {
        FakeRouter fixedOnly = new FakeRouter(returns(completed()));
        RoutingExecutionResult onlyFixed = RoutingExecutor.execute(
                new RoutingExecutionInput(plan(List.of(flow002Fixed()), z(FLOW_002, -20)), fixedOnly));
        assertEquals(List.of(), onlyFixed.diagnostics());
        assertEquals(Map.of(), onlyFixed.routes());
        assertFalse(onlyFixed.aborted());

        FakeRouter noEdges = new FakeRouter(returns(completed()));
        RoutingExecutionResult empty = RoutingExecutor.execute(new RoutingExecutionInput(plan(List.of(), Map.of()), noEdges));
        assertEquals(List.of(), empty.diagnostics());
        assertEquals(Map.of(), empty.routes());
        assertFalse(empty.aborted());

        // 手で組んだ計画: 空の要求のグループ (先頭と末尾) は呼ばず、非空のグループだけ 1 回
        Node node = new Node(new NodeId(T), T_BODY, 4, true);
        RoutingRequest nonEmpty = plan(List.of(flow003()), z(FLOW_003, -20)).groups().get(0).request();
        RoutingRequest emptyRequest = new RoutingRequest(List.of(node), List.of(), List.of());
        RoutingPlan handBuilt = new RoutingPlan(Map.of(),
                List.of(new RoutingGroup(List.of(), Set.of(), emptyRequest),
                        new RoutingGroup(List.of(new EdgeId(FLOW_003)), Set.of(T, U), nonEmpty),
                        new RoutingGroup(List.of(), Set.of(), emptyRequest)), List.of());
        Map<EdgeId, Polyline> routes = routes(FLOW_003);
        FakeRouter router = new FakeRouter(allRouted(routes));

        RoutingExecutionResult result = RoutingExecutor.execute(new RoutingExecutionInput(handBuilt, router));

        assertEquals(0, fixedOnly.calls(), "FIXED だけなら呼ばない");
        assertEquals(0, noEdges.calls(), "辺がなければ呼ばない");
        assertEquals(1, router.calls(), "空の要求のグループは呼ばない");
        assertSame(nonEmpty, router.requests.get(0));
        assertEquals(List.of(FLOW_003), edgeIds(result.routes()));
        assertEquals(List.of(), result.diagnostics());
        assertFalse(result.aborted());
    }

    @Test
    void FIXEDが混在する計画でもFIXEDを探索結果の不足として扱わない_要求にも経路にも診断にも現れない() {
        Map<EdgeId, Polyline> routes = routes(FLOW_001, FLOW_003, FLOW_004);
        // P1: flow-002 (FIXED) と AUTO・VIA 3 本。グループは [flow-001, flow-004]、[flow-003]
        RoutingPlan plan = plan(List.of(flow001(), flow002Fixed(), flow003(), flow004Via()),
                z(FLOW_001, -10, FLOW_002, -20, FLOW_003, -20, FLOW_004, -15));
        assertEquals(List.of(List.of(FLOW_001, FLOW_004), List.of(FLOW_003)), groupIds(plan), "前提");

        FakeRouter allGood = new FakeRouter(allRouted(routes), allRouted(routes));
        RoutingExecutionResult success = RoutingExecutor.execute(new RoutingExecutionInput(plan, allGood));

        assertEquals(2, allGood.calls());
        assertEquals(List.of(List.of(FLOW_001, FLOW_004), List.of(FLOW_003)), allGood.calledEdgeIds(),
                "FIXED はどの要求にも入っていない (計画の要求をそのまま渡す)");
        assertEquals(List.of(), success.diagnostics(), "FIXED の経路がなくても診断にならない");
        assertEquals(List.of(FLOW_001, FLOW_003, FLOW_004), edgeIds(success.routes()), "経路は探索した辺だけ");
        assertFalse(success.aborted());

        // 探索辺が 1 本失敗しても、診断の対象はその辺だけで FIXED は現れない
        FakeRouter oneFailed = new FakeRouter(
                returns(completed(routed(FLOW_001, routes), failed(FLOW_004, RouteFailureKind.NO_ROUTE, "x"))),
                allRouted(routes));
        RoutingExecutionResult failed = RoutingExecutor.execute(new RoutingExecutionInput(plan, oneFailed));

        assertEquals(List.of(D.error("NO_ROUTE", FLOW_004)), D.all(failed.diagnostics()));
        assertEquals(Map.of(), failed.routes());
        assertFalse(failed.aborted(), "辺失敗だけなので中断しない");
    }

    // ---------------------------------------------------------------- 受入 3. 返却順と経路の対応

    @Test
    void ルーターの返却順を入力と変えても_辺IDと経路が正しく対応し_診断の並びは変わらない() {
        Map<EdgeId, Polyline> routes = routes(FLOW_001, FLOW_003, FLOW_004);
        // 3 辺が同じ集合 {T, U} で 1 グループ [flow-001, flow-003, flow-004]
        RoutingPlan plan = plan(List.of(flow001(), flow003(), flow004Via()), z(FLOW_001, -10, FLOW_003, -10, FLOW_004, -15));
        assertEquals(List.of(List.of(FLOW_001, FLOW_003, FLOW_004)), groupIds(plan), "前提: 1 グループ 3 辺");
        // 入力順 [flow-001, flow-003, flow-004] に対して、逆順と先頭を末尾へ回す順で返す
        Function<RoutingRequest, RoutingResult> rotated = request -> completed(
                routed(FLOW_004, routes), routed(FLOW_001, routes), routed(FLOW_003, routes));
        List<Function<RoutingRequest, RoutingResult>> orders = List.of(allRouted(routes), allRoutedReversed(routes), rotated);

        RoutingExecutionResult expected = null;
        for (Function<RoutingRequest, RoutingResult> order : orders) {
            FakeRouter router = new FakeRouter(order);
            RoutingExecutionResult result = RoutingExecutor.execute(new RoutingExecutionInput(plan, router));

            assertEquals(1, router.calls());
            assertEquals(List.of(FLOW_001, FLOW_003, FLOW_004), edgeIds(result.routes()), "経路は辺 ID 順に列挙");
            routes.forEach((id, route) -> assertSame(route, result.routes().get(id),
                    id.value() + " → 自分の経路 (返却順に依らない)"));
            if (expected == null) {
                expected = result;
            } else {
                assertEquals(expected, result, "返却順が違っても同じ結果");
            }
        }

        // 診断がある場合も、並びは要求の辺の順 (辺 ID 辞書順) で、返却順に依らない
        List<Function<RoutingRequest, RoutingResult>> withFailure = List.of(
                request -> completed(routed(FLOW_001, routes, warning(FLOW_001, RouteWarningKind.REVISIT, "再訪")),
                        failed(FLOW_003, RouteFailureKind.NO_ROUTE, "x"), routed(FLOW_004, routes)),
                request -> completed(routed(FLOW_004, routes), failed(FLOW_003, RouteFailureKind.NO_ROUTE, "x"),
                        routed(FLOW_001, routes, warning(FLOW_001, RouteWarningKind.REVISIT, "再訪"))),
                request -> completed(failed(FLOW_003, RouteFailureKind.NO_ROUTE, "x"),
                        routed(FLOW_001, routes, warning(FLOW_001, RouteWarningKind.REVISIT, "再訪")),
                        routed(FLOW_004, routes)));
        List<D> expectedDiagnostics = List.of(D.warning("REVISIT", FLOW_001), D.error("NO_ROUTE", FLOW_003));
        for (Function<RoutingRequest, RoutingResult> order : withFailure) {
            RoutingExecutionResult result = RoutingExecutor.execute(new RoutingExecutionInput(plan, new FakeRouter(order)));
            assertEquals(expectedDiagnostics, D.all(result.diagnostics()), "flow-001 (警告) が flow-003 (失敗) より先");
            assertEquals(Map.of(), result.routes());
        }
    }

    @Test
    void 経路の写像は辺IDの辞書順に並べる_呼び出しの順ではない() {
        // グループは最小辺 ID 順で [flow-001, flow-005] ({T, U})、[flow-003] ({N, T, U})。
        // 呼び出しの順に積むと flow-001、flow-005、flow-003 になるが、写像は flow-001、flow-003、flow-005 で並べる
        Map<EdgeId, Polyline> routes = routes(FLOW_001, FLOW_003, FLOW_005);
        RoutingPlan plan = plan(List.of(flow003(), flow005(), flow001()), z(FLOW_001, -10, FLOW_003, -20, FLOW_005, -10));
        assertEquals(List.of(List.of(FLOW_001, FLOW_005), List.of(FLOW_003)), groupIds(plan), "前提: グループの並び");
        FakeRouter router = new FakeRouter(allRouted(routes), allRouted(routes));

        RoutingExecutionResult result = RoutingExecutor.execute(new RoutingExecutionInput(plan, router));

        assertEquals(List.of(FLOW_001, FLOW_003, FLOW_005), edgeIds(result.routes()),
                "呼び出しの順 (flow-001、flow-005、flow-003) でなく辺 ID の辞書順");
        assertEquals(routes, result.routes());

        // 辞書順は String.compareTo (数値順でない)。結果型自体が並べる
        Polyline route = Polyline.of(new Point(0, 0), new Point(1, 1));
        Map<EdgeId, Polyline> shuffled = new HashMap<>();
        shuffled.put(new EdgeId("flow-9"), route);
        shuffled.put(new EdgeId("flow-10"), route);
        shuffled.put(new EdgeId("flow-11"), route);
        assertEquals(List.of("flow-10", "flow-11", "flow-9"),
                edgeIds(new RoutingExecutionResult(List.of(), shuffled, false).routes()));
    }

    // ---------------------------------------------------------------- 契約 (ルーターの応答、例外、不変性)

    @Test
    void 要求した辺の結果が欠けた応答はルーターの契約違反として拒否する() {
        Map<EdgeId, Polyline> routes = routes(FLOW_001, FLOW_003, FLOW_004, FLOW_005);
        // 要求 1 の flow-004 の結果がない
        FakeRouter missingFirst = new FakeRouter(returns(completed(routed(FLOW_001, routes))));
        IllegalArgumentException first = assertThrows(IllegalArgumentException.class,
                () -> RoutingExecutor.execute(new RoutingExecutionInput(p2(), missingFirst)));
        assertEquals("routing result of group flow-001 is missing results for edges: [flow-004]", first.getMessage());
        assertEquals(1, missingFirst.calls(), "例外なので後続グループは呼ばない");

        // 2 番目のグループでの欠落。文言はそのグループの先頭の辺 ID
        FakeRouter missingSecond = new FakeRouter(allRouted(routes), returns(completed(routed(FLOW_003, routes))));
        IllegalArgumentException second = assertThrows(IllegalArgumentException.class,
                () -> RoutingExecutor.execute(new RoutingExecutionInput(p2(), missingSecond)));
        assertEquals("routing result of group flow-003 is missing results for edges: [flow-005]", second.getMessage());

        // 複数の欠落はすべて挙げる。結果なしの Completed も 1 辺以上の要求に対しては欠落
        FakeRouter empty = new FakeRouter(returns(completed()));
        IllegalArgumentException all = assertThrows(IllegalArgumentException.class,
                () -> RoutingExecutor.execute(new RoutingExecutionInput(p2(), empty)));
        assertEquals("routing result of group flow-001 is missing results for edges: [flow-001, flow-004]", all.getMessage());
    }

    @Test
    void 要求にない辺IDを含む応答はルーターの契約違反として拒否する() {
        Map<EdgeId, Polyline> routes = routes(FLOW_001, FLOW_003, FLOW_004, FLOW_005, FLOW_009);
        FakeRouter foreign = new FakeRouter(returns(completed(
                routed(FLOW_001, routes), routed(FLOW_004, routes), routed(FLOW_009, routes))));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> RoutingExecutor.execute(new RoutingExecutionInput(p2(), foreign)));
        assertEquals("routing result of group flow-001 contains edges not in the request: [flow-009]", e.getMessage());
        assertEquals(1, foreign.calls());

        // 要求にない辺と欠落が同時にあれば、要求にない辺を先に報告する
        FakeRouter both = new FakeRouter(returns(completed(routed(FLOW_001, routes), routed(FLOW_009, routes))));
        IllegalArgumentException mixed = assertThrows(IllegalArgumentException.class,
                () -> RoutingExecutor.execute(new RoutingExecutionInput(p2(), both)));
        assertEquals("routing result of group flow-001 contains edges not in the request: [flow-009]", mixed.getMessage());
    }

    @Test
    void ルーターがnullを返したり例外を投げたりしたら_そのまま伝える() {
        EdgeRouter nullRouter = request -> null;
        NullPointerException nullReturned = assertThrows(NullPointerException.class,
                () -> RoutingExecutor.execute(new RoutingExecutionInput(p2(), nullRouter)));
        assertEquals("router returned null", nullReturned.getMessage());

        FakeRouter throwing = new FakeRouter(request -> {
            throw new IllegalStateException("boom");
        });
        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> RoutingExecutor.execute(new RoutingExecutionInput(p2(), throwing)));
        assertEquals("boom", thrown.getMessage(), "グラフ全体の失敗に変換せずそのまま伝える");
        assertEquals(1, throwing.calls());
    }

    @Test
    void nullとnull要素を拒否する() {
        RoutingPlan plan = p2();
        EdgeRouter router = new FakeRouter(returns(completed()));

        assertThrows(NullPointerException.class, () -> RoutingExecutor.execute(null));
        assertThrows(NullPointerException.class, () -> new RoutingExecutionInput(null, router));
        assertThrows(NullPointerException.class, () -> new RoutingExecutionInput(plan, null));

        assertThrows(NullPointerException.class, () -> new RoutingExecutionResult(null, Map.of(), false));
        assertThrows(NullPointerException.class,
                () -> new RoutingExecutionResult(Arrays.asList((BuildDiagnostic) null), Map.of(), false));
        assertThrows(NullPointerException.class, () -> new RoutingExecutionResult(List.of(), null, false));
        Map<EdgeId, Polyline> nullKey = new HashMap<>();
        nullKey.put(null, Polyline.of(new Point(0, 0), new Point(1, 1)));
        assertThrows(NullPointerException.class, () -> new RoutingExecutionResult(List.of(), nullKey, false));
        Map<EdgeId, Polyline> nullValue = new HashMap<>();
        nullValue.put(new EdgeId(FLOW_001), null);
        assertThrows(NullPointerException.class, () -> new RoutingExecutionResult(List.of(), nullValue, false));
    }

    @Test
    void 結果は不変で_入力の計画は変わらず_ルーターには計画の要求と同じインスタンスを渡す() {
        Map<EdgeId, Polyline> routes = routes(FLOW_001, FLOW_003, FLOW_004, FLOW_005);
        RoutingPlan plan = plan(List.of(flow001(), flow003(), flow004Via(), flow005()),
                z(FLOW_001, -10, FLOW_003, -20, FLOW_004, -15, FLOW_005, -20));
        List<RoutingGroup> groupsBefore = List.copyOf(plan.groups());
        FakeRouter router = new FakeRouter(allRouted(routes), allRouted(routes));
        RoutingExecutionInput input = new RoutingExecutionInput(plan, router);

        RoutingExecutionResult result = RoutingExecutor.execute(input);

        assertSame(plan, input.plan(), "計画はそのまま参照する");
        assertEquals(groupsBefore, plan.groups(), "計画のグループは変わらない");
        for (int i = 0; i < router.calls(); i++) {
            assertSame(groupsBefore.get(i).request(), router.requests.get(i), "要求のコピーを作らない");
            assertEquals(groupsBefore.get(i).edgeIds().stream().map(EdgeId::value).toList(), edgeIds(router.requests.get(i)));
        }
        assertThrows(UnsupportedOperationException.class, () -> result.diagnostics().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.routes().clear());
        assertThrows(UnsupportedOperationException.class,
                () -> result.routes().put(new EdgeId(FLOW_009), Polyline.of(new Point(0, 0), new Point(1, 1))));
        assertNull(result.routes().get(new EdgeId(FLOW_009)));
        assertSame(result.routes().get(new EdgeId(FLOW_001)), result.routes().get(new EdgeId(FLOW_001)));
        routes.forEach((id, route) -> assertSame(route, result.routes().get(id), "経路はルーターの Polyline と同じインスタンス"));
    }
}
