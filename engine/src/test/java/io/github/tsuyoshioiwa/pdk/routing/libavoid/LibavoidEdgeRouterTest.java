package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.EdgeRouter;
import io.github.tsuyoshioiwa.pdk.routing.FixedRoute;
import io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFixtures;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import org.eclipse.elk.alg.libavoid.options.LibavoidOptions;
import org.eclipse.elk.alg.libavoid.server.LibavoidServerException;
import org.eclipse.elk.graph.ElkEdge;
import org.eclipse.elk.graph.ElkEdgeSection;
import org.eclipse.elk.graph.ElkGraphFactory;
import org.eclipse.elk.graph.ElkNode;
import org.eclipse.elk.graph.util.ElkGraphUtil;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link LibavoidEdgeRouter} の変換・検証・結果の組立。ネイティブ実行ファイルは起動せず、
 * ELK のレイアウト呼び出しを偽物に置き換えて経路を差し込む。
 * 実プロセスを呼ぶ結合試験は {@link LibavoidEdgeRouterIntegrationTest}。
 */
class LibavoidEdgeRouterTest {

    private static final double OFFSET = LibavoidEdgeRouter.COORDINATE_OFFSET;

    /** ELK のレイアウト呼び出しの偽物。経路をエッジのセクションに書き込む (server の応答に相当)。 */
    private static final class FakeServer implements ElkLayoutInvoker {
        final Map<String, List<double[]>> routes = new HashMap<>();
        final List<ElkNode> roots = new ArrayList<>();
        Consumer<ElkNode> afterRouting;
        int invocations;

        @Override
        public void layout(ElkNode root) {
            invocations++;
            roots.add(root);
            for (ElkNode child : root.getChildren()) {
                for (ElkEdge edge : ElkGraphUtil.allOutgoingEdges(child)) {
                    List<double[]> points = routes.get(edge.getIdentifier());
                    if (points == null) {
                        continue;
                    }
                    ElkEdgeSection section = ElkGraphUtil.createEdgeSection(edge);
                    double[] first = points.get(0);
                    section.setStartLocation(first[0] + OFFSET, first[1] + OFFSET);
                    for (int i = 1; i < points.size() - 1; i++) {
                        var bendPoint = ElkGraphFactory.eINSTANCE.createElkBendPoint();
                        bendPoint.setX(points.get(i)[0] + OFFSET);
                        bendPoint.setY(points.get(i)[1] + OFFSET);
                        section.getBendPoints().add(bendPoint);
                    }
                    double[] last = points.get(points.size() - 1);
                    section.setEndLocation(last[0] + OFFSET, last[1] + OFFSET);
                }
            }
            if (afterRouting != null) {
                afterRouting.accept(root);
            }
        }
    }

    private static List<double[]> straight(double x1, double y1, double x2, double y2) {
        return List.of(new double[] {x1, y1}, new double[] {x2, y2});
    }

    @Test
    void ELK_Libavoidのクラスが依頼解決されている() throws ClassNotFoundException {
        Class<?> provider = Class.forName("org.eclipse.elk.alg.libavoid.LibavoidLayoutProvider");
        Class<?> server = Class.forName("org.eclipse.elk.alg.libavoid.server.LibavoidServer");

        assertEquals("org.eclipse.elk.core.AbstractLayoutProvider", provider.getSuperclass().getName());
        assertEquals("org.eclipse.elk.alg.libavoid.server.LibavoidServer", server.getName());
    }

    @Test
    void エッジが空ならプロセスを起動せず結果なしで完了する() {
        FakeServer server = new FakeServer();
        RoutingRequest request = new RoutingRequest(
                RoutingFixtures.controlCase().obstacles(), List.of(), List.of());

        RoutingResult result = new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request);

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class, result);
        assertEquals(List.of(), completed.results());
        assertEquals(0, server.invocations);
    }

    @Test
    void 固定経路だけのグラフでもプロセスを起動しない() {
        FakeServer server = new FakeServer();

        RoutingResult result = new LibavoidEdgeRouter(server, Duration.ofSeconds(1))
                .route(RoutingFixtures.fixedRoutesOnlyCase());

        assertEquals(List.of(), assertInstanceOf(RoutingResult.Completed.class, result).results());
        assertEquals(0, server.invocations);
    }

    @Test
    void 固定経路だけなら結果に加えず元の固定経路も変えない() {
        FixedRoute fixed = new FixedRoute(
                new EdgeId("F2"), Polyline.of(new Point(100, 140), new Point(400, 140)));
        RoutingRequest request = new RoutingRequest(
                List.of(RoutingFixtures.OBSTACLE_A, RoutingFixtures.OBSTACLE_B),
                List.of(),
                List.of(fixed));

        RoutingResult result = new LibavoidEdgeRouter().route(request);

        // 固定経路は呼び出し元が保持し、結果一覧には追加しない
        assertEquals(List.of(), assertInstanceOf(RoutingResult.Completed.class, result).results());
        assertEquals(List.of(fixed), request.fixedRoutes());
    }

    @Test
    void 障害物だけなら結果なしのCompletedを返す() {
        RoutingRequest request = new RoutingRequest(
                List.of(RoutingFixtures.OBSTACLE_A, RoutingFixtures.OBSTACLE_B, RoutingFixtures.LABEL),
                List.of(),
                List.of());

        RoutingResult result = new LibavoidEdgeRouter().route(request);

        assertEquals(List.of(), assertInstanceOf(RoutingResult.Completed.class, result).results());
    }

    @Test
    void 結果は入力の辺の順序で1件ずつ返す() {
        FakeServer server = new FakeServer();
        server.routes.put("F1", straight(100, 110, 400, 110));

        RoutingResult result = new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(RoutingFixtures.controlCase());

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class, result);
        assertEquals(List.of(new EdgeId("F1")),
                completed.results().stream().map(RouteResult::edgeId).toList());
        RouteResult.Routed f1 = assertInstanceOf(RouteResult.Routed.class, completed.results().get(0));
        assertEquals(Polyline.of(new Point(100, 110), new Point(400, 110)), f1.route(), "平行移動は戻されている");
    }

    @Test
    void 入力順で結果を組み立てる_同一ポートの2辺() {
        FakeServer server = new FakeServer();
        server.routes.put("F2", List.of(new double[] {100, 110}, new double[] {143, 110}, new double[] {143, 220},
                new double[] {450, 220}, new double[] {450, 300}));
        server.routes.put("F1", List.of(new double[] {100, 110}, new double[] {143, 110}, new double[] {143, 86},
                new double[] {357, 86}, new double[] {357, 110}, new double[] {400, 110}));

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(RoutingFixtures.samePortCase()));

        assertEquals(List.of(RoutingFixtures.F1, RoutingFixtures.F2),
                completed.results().stream().map(RouteResult::edgeId).toList());
        assertEquals(Polyline.of(new Point(100, 110), new Point(143, 110), new Point(143, 86), new Point(357, 86),
                new Point(357, 110), new Point(400, 110)), ((RouteResult.Routed) completed.results().get(0)).route());
        assertEquals(Polyline.of(new Point(100, 110), new Point(143, 110), new Point(143, 220), new Point(450, 220),
                new Point(450, 300)), ((RouteResult.Routed) completed.results().get(1)).route());
    }

    @Test
    void 境界に触れるだけの経路は受け入れる() {
        FakeServer server = new FakeServer();
        // 始点は A の境界、終点は B の境界。内部は通らない。
        server.routes.put("F1", straight(100, 110, 400, 110));

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(RoutingFixtures.controlCase()));

        assertInstanceOf(RouteResult.Routed.class, completed.results().get(0));
    }

    @Test
    void 障害物を横切る経路は黙って受け入れずUNSATISFIABLE_CONSTRAINT() {
        FakeServer server = new FakeServer();
        server.routes.put("F1", straight(100, 110, 400, 110));       // ラベル [186, 90, 128, 40] を横切る直線

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(RoutingFixtures.labelCase()));

        RouteResult.Failed f1 = assertInstanceOf(RouteResult.Failed.class, completed.results().get(0));
        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f1.kind());
        assertEquals(RoutingFixtures.F1, f1.edgeId());
        assertTrue(f1.reason().contains("GTW-001002.label"), f1.reason());
    }

    @Test
    void 接続点に一致しない経路もUNSATISFIABLE_CONSTRAINT() {
        FakeServer server = new FakeServer();
        // 経路探索に失敗したとき libavoid が返す退化した直線の形。始点・終点がずれ、ノード A・B の内部を通る。
        server.routes.put("F1", straight(50, 110, 450, 110));

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(RoutingFixtures.controlCase()));

        RouteResult.Failed f1 = assertInstanceOf(RouteResult.Failed.class, completed.results().get(0));
        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f1.kind());
        assertTrue(f1.reason().contains("始点"), f1.reason());
        assertTrue(f1.reason().contains("終点"), f1.reason());
        assertTrue(f1.reason().contains("A") && f1.reason().contains("B"), f1.reason());
    }

    @Test
    void 折れ線の途中で障害物に入る経路も検出する() {
        FakeServer server = new FakeServer();
        // 1 区間目がラベル [186, 90, 128, 40] の内部を通る。
        server.routes.put("F1", List.of(new double[] {100, 110}, new double[] {250, 110}, new double[] {250, 200},
                new double[] {350, 200}, new double[] {350, 110}, new double[] {400, 110}));

        RouteResult.Failed f1 = (RouteResult.Failed) assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(RoutingFixtures.labelCase())).results().get(0);

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f1.kind());
        assertTrue(f1.reason().contains("GTW-001002.label"), f1.reason());
    }

    @Test
    void ラベルを迂回する経路は受け入れる() {
        FakeServer server = new FakeServer();
        server.routes.put("F1", List.of(new double[] {100, 110}, new double[] {143, 110}, new double[] {143, 86},
                new double[] {357, 86}, new double[] {357, 110}, new double[] {400, 110}));

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(RoutingFixtures.labelCase()));

        assertEquals(6, assertInstanceOf(RouteResult.Routed.class, completed.results().get(0)).route().points().size());
    }

    @Test
    void 応答にエッジが欠落したらグラフ全体をPROTOCOL_ERRORにする() {
        FakeServer server = new FakeServer();
        server.routes.put("F1", straight(100, 110, 400, 110));       // F2 を返さない

        RoutingResult result = new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(RoutingFixtures.samePortCase());

        RoutingResult.Failed failed = assertInstanceOf(RoutingResult.Failed.class, result);
        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, failed.kind());
        assertTrue(failed.reason().contains("F2"), failed.reason());
    }

    @Test
    void 水平垂直でない経路はPROTOCOL_ERROR() {
        FakeServer server = new FakeServer();
        server.routes.put("F1", straight(100, 110, 400, 200));

        RoutingResult.Failed failed = assertInstanceOf(RoutingResult.Failed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(RoutingFixtures.controlCase()));

        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, failed.kind());
    }

    @Test
    void 有限でない座標を含む経路はPROTOCOL_ERROR() {
        FakeServer server = new FakeServer();
        server.routes.put("F1", straight(100, 110, Double.NaN, 110));

        RoutingResult.Failed failed = assertInstanceOf(RoutingResult.Failed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(RoutingFixtures.controlCase()));

        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, failed.kind());
        assertTrue(failed.reason().contains("F1"), failed.reason());
    }

    @Test
    void 配線でノードが動いていたらPROTOCOL_ERROR() {
        FakeServer server = new FakeServer();
        server.routes.put("F1", straight(100, 110, 400, 110));
        server.afterRouting = root -> root.getChildren().get(0).setX(root.getChildren().get(0).getX() + 1);

        RoutingResult.Failed failed = assertInstanceOf(RoutingResult.Failed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(RoutingFixtures.controlCase()));

        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, failed.kind());
        assertTrue(failed.reason().contains("A"), failed.reason());
    }

    @Test
    void 配線でポートが書き換えられていてもPROTOCOL_ERROR() {
        FakeServer server = new FakeServer();
        server.routes.put("F1", straight(100, 110, 400, 110));
        server.afterRouting = root -> root.getChildren().get(1).getPorts().get(0).setX(-0.0);

        RoutingResult.Failed failed = assertInstanceOf(RoutingResult.Failed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(RoutingFixtures.controlCase()));

        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, failed.kind());
        assertTrue(failed.reason().contains("ポート"), failed.reason());
    }

    @Test
    void 接続点が不正なエッジだけINVALID_ENDPOINTで他は配線する() {
        FakeServer server = new FakeServer();
        server.routes.put("F1", straight(100, 110, 400, 110));

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(RoutingFixtures.oneInvalidEndpointCase()));

        assertEquals(List.of(RoutingFixtures.F1, RoutingFixtures.F3),
                completed.results().stream().map(RouteResult::edgeId).toList());
        assertInstanceOf(RouteResult.Routed.class, completed.results().get(0));
        RouteResult.Failed f3 = assertInstanceOf(RouteResult.Failed.class, completed.results().get(1));
        assertEquals(RouteFailureKind.INVALID_ENDPOINT, f3.kind());
        assertTrue(f3.reason().contains("接続元"), f3.reason());
        assertTrue(f3.reason().contains("A"), f3.reason());
        assertTrue(f3.reason().contains("EAST"), f3.reason());
        assertEquals(1, server.invocations);
        // 不正なエッジはグラフに渡していない
        ElkNode a = server.roots.get(0).getChildren().get(0);
        assertEquals(1, a.getPorts().size(), "F1 のためのポートだけがある");
    }

    @Test
    void 障害物にないノードの接続点もINVALID_ENDPOINT() {
        FakeServer server = new FakeServer();
        RoutingRequest request = new RoutingRequest(RoutingFixtures.controlCase().obstacles(),
                List.of(RoutingFixtures.EDGE_F3_UNKNOWN_NODE), List.of());

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request));

        RouteResult.Failed f3 = assertInstanceOf(RouteResult.Failed.class, completed.results().get(0));
        assertEquals(RouteFailureKind.INVALID_ENDPOINT, f3.kind());
        assertTrue(f3.reason().contains("Z"), f3.reason());
        assertEquals(0, server.invocations, "配線する辺がなければ起動しない");
    }

    @Test
    void 両端が不正なら両方の理由を返す() {
        FakeServer server = new FakeServer();
        RoutingRequest request = new RoutingRequest(List.of(),
                List.of(new RouteRequest(RoutingFixtures.F3,
                        RoutingFixtures.PORT_A_OFF_EDGE, RoutingFixtures.PORT_UNKNOWN_NODE)), List.of());

        RouteResult.Failed f3 = assertInstanceOf(RouteResult.Failed.class, assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request)).results().get(0));

        assertEquals(RouteFailureKind.INVALID_ENDPOINT, f3.kind());
        assertTrue(f3.reason().startsWith("接続元: ") && f3.reason().contains(" / 接続先: "), f3.reason());
    }

    @Test
    void ELKの例外はグラフ全体の失敗に分類して個別結果を返さない() {
        FakeServer server = new FakeServer();
        server.afterRouting = root -> {
            throw new LibavoidServerException(
                    "Failed to start libavoid server process.");
        };

        RoutingResult.Failed failed = assertInstanceOf(RoutingResult.Failed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(RoutingFixtures.samePortCase()));

        assertEquals(RoutingFailureKind.START_FAILED, failed.kind());
    }

    @Test
    void プロセス期限は設定でき派生したインスタンスも同じ呼び出し先を使う() {
        FakeServer server = new FakeServer();
        server.routes.put("F1", straight(100, 110, 400, 110));
        LibavoidEdgeRouter router = new LibavoidEdgeRouter(server, Duration.ofSeconds(1))
                .withProcessTimeout(Duration.ofMillis(2500));

        RoutingResult result = router.route(RoutingFixtures.controlCase());

        assertEquals(2500, server.roots.get(0).getProperty(LibavoidOptions.PROCESS_TIMEOUT));
        assertEquals(1, server.invocations);
        assertInstanceOf(RoutingResult.Completed.class, result);
        assertThrows(NullPointerException.class, () -> router.route(null));
        assertThrows(NullPointerException.class, () -> router.withProcessTimeout(null));
        assertDoesNotThrow(router::close, "close は冪等で何もしない");
        assertDoesNotThrow(router::close);
    }

    @Test
    void 期限に負の値を渡しても0としてELKに渡す() {
        FakeServer server = new FakeServer();
        server.routes.put("F1", straight(100, 110, 400, 110));
        // ELK の processTimeout は int なので、Duration から変換するときに負値は 0 に揃える
        new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).withProcessTimeout(Duration.ofMillis(-5))
                .route(RoutingFixtures.controlCase());

        assertEquals(0, server.roots.get(0).getProperty(LibavoidOptions.PROCESS_TIMEOUT));
    }

    @Test
    void 公開APIの形() {
        LibavoidEdgeRouter router = new LibavoidEdgeRouter();

        assertEquals(Duration.ofMillis(10_000), LibavoidEdgeRouter.DEFAULT_PROCESS_TIMEOUT);
        assertInstanceOf(EdgeRouter.class, router);
        assertInstanceOf(AutoCloseable.class, router);
        assertDoesNotThrow(router::close, "何も配線していなければ後始末だけ");
    }
}
