package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Intersections;
import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.Obstacle;
import io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFixtures;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import org.eclipse.elk.graph.ElkNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ELK Libavoid が JAR 内蔵のネイティブ実行ファイル (libavoid-server) を実際に起動する結合試験。
 * 実行ファイルがない環境では起動できないため、失敗した場合は README の実行条件を確認する。
 * 幾何判定だけの単位試験は {@link IntersectionsTest} と {@link LibavoidEdgeRouterTest}。
 */
@Tag("integration")
class LibavoidEdgeRouterIntegrationTest {

    private static final double EPS = 1e-6;

    /** ELK の呼び出し回数を数え、渡されたグラフを記録する。配線自体は本物のプロセスで行う。 */
    private static final class RecordingInvoker implements ElkLayoutInvoker {
        private final List<ElkGraphMapper.GeometrySnapshot> beforeLayout = new ArrayList<>();
        private final List<ElkNode> roots = new ArrayList<>();

        @Override
        public void layout(ElkNode root) {
            roots.add(root);
            beforeLayout.add(ElkGraphMapper.GeometrySnapshot.of(root));
            ElkLayoutInvoker.DEFAULT.layout(root);
        }

        int invocations() {
            return roots.size();
        }
    }

    @Test
    void 対照ケース_ノードAとBだけ() {
        RoutingRequest request = RoutingFixtures.controlCase();

        RouteResult.Routed routed = route(request, Duration.ofSeconds(10));

        assertValid(request, routed);
        System.out.println("control: " + routed.route().points());
    }

    @Test
    void ラベルありケース_余白込み矩形の内部を通らない() {
        RoutingRequest request = RoutingFixtures.labelCase();

        RouteResult.Routed routed = route(request, Duration.ofSeconds(10));

        assertValid(request, routed);
        assertFalse(Intersections.crossesInterior(routed.route(), new Rect(186, 90, 128, 40)),
                "余白込み矩形 [186, 90, 128, 40] の内部を通ってはいけない: " + routed.route().points());
        System.out.println("label: " + routed.route().points());
    }

    @Test
    void 配線の前後でノードの位置と寸法が変わらない() {
        RecordingInvoker recorder = new RecordingInvoker();
        RoutingRequest request = RoutingFixtures.labelCase();

        RoutingResult result = new LibavoidEdgeRouter(recorder, Duration.ofSeconds(10)).route(request);

        assertInstanceOf(RoutingResult.Completed.class, result);
        assertEquals(1, recorder.invocations());
        ElkNode root = recorder.roots.get(0);
        assertEquals(1, recorder.beforeLayout.size());
        // ELK に渡したグラフ (配線前) は入力を平行移動したもの。配線後も同じであること。
        assertTrue(recorder.beforeLayout.get(0).differenceFrom(ElkGraphMapper.GeometrySnapshot.of(root)).isEmpty(),
                "配線でノードやポートが動いた");
        List<ElkNode> children = root.getChildren();
        assertEquals(3, children.size());
        assertNodeIs(children.get(0), "A", 0, 80, 100, 60);
        assertNodeIs(children.get(1), "B", 400, 80, 100, 60);
        assertNodeIs(children.get(2), "GTW-001002.label", 186, 90, 128, 40);
        // ポートは親ノードの相対座標で、接続点の位置そのもの
        assertEquals(100, children.get(0).getPorts().get(0).getX(), EPS);
        assertEquals(30, children.get(0).getPorts().get(0).getY(), EPS);
        assertEquals(0, children.get(1).getPorts().get(0).getX(), EPS);
        assertEquals(30, children.get(1).getPorts().get(0).getY(), EPS);
    }

    @Test
    void 同一入力を繰り返すと同じ経路になる() {
        RoutingRequest request = RoutingFixtures.labelCase();

        Polyline first = route(request, Duration.ofSeconds(10)).route();
        for (int i = 0; i < 3; i++) {
            assertEquals(first, route(request, Duration.ofSeconds(10)).route(), i + " 回目");
        }
    }

    @Test
    void エッジの入力順を入れ替えても辺ごとの経路は同じ() {
        RoutingResult forward = new LibavoidEdgeRouter().route(RoutingFixtures.samePortCase());
        RoutingResult reversed = new LibavoidEdgeRouter().route(RoutingFixtures.samePortCaseReversedEdges());

        RoutingResult.Completed a = assertInstanceOf(RoutingResult.Completed.class, forward);
        RoutingResult.Completed b = assertInstanceOf(RoutingResult.Completed.class, reversed);
        assertEquals(a.find(RoutingFixtures.F1).orElseThrow(), b.find(RoutingFixtures.F1).orElseThrow());
        assertEquals(a.find(RoutingFixtures.F2).orElseThrow(), b.find(RoutingFixtures.F2).orElseThrow());
        assertEquals(List.of(RoutingFixtures.F2, RoutingFixtures.F1),
                b.results().stream().map(RouteResult::edgeId).toList(), "結果は入力順");
    }

    @Test
    void 同一ポートから複数の辺を出せる() {
        RoutingRequest request = RoutingFixtures.samePortCase();

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter().route(request));

        assertEquals(2, completed.results().size());
        RouteResult.Routed f1 = assertInstanceOf(RouteResult.Routed.class, completed.results().get(0));
        RouteResult.Routed f2 = assertInstanceOf(RouteResult.Routed.class, completed.results().get(1));
        assertValid(request, f1);
        assertValid(request, f2);
        System.out.println("same port: F1=" + f1.route().points() + " F2=" + f2.route().points());
    }

    @Test
    void 固定経路だけのグラフと空のグラフはプロセスを起動しない() {
        RecordingInvoker recorder = new RecordingInvoker();
        LibavoidEdgeRouter router = new LibavoidEdgeRouter(recorder, Duration.ofSeconds(10));

        RoutingResult fixedOnly = router.route(RoutingFixtures.fixedRoutesOnlyCase());
        RoutingRequest empty = new RoutingRequest(RoutingFixtures.controlCase().obstacles(), List.of(), List.of());
        RoutingResult emptyResult = router.route(empty);

        assertEquals(List.of(), assertInstanceOf(RoutingResult.Completed.class, fixedOnly).results());
        assertEquals(List.of(), assertInstanceOf(RoutingResult.Completed.class, emptyResult).results());
        assertEquals(0, recorder.invocations(), "外部プロセスを起動してはいけない");
    }

    @Test
    void 経路がない場合は障害物を横切る直線を返さずUNSATISFIABLE_CONSTRAINTになる() {
        RoutingRequest request = RoutingFixtures.unsatisfiableCase();

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter().route(request));

        RouteResult.Failed f1 = assertInstanceOf(RouteResult.Failed.class, completed.results().get(0));
        assertEquals(RoutingFixtures.F1, f1.edgeId());
        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f1.kind());
        assertTrue(f1.reason().contains("GTW-001002.wall"), f1.reason());
    }

    @Test
    void 接続点が不正ならそのエッジだけINVALID_ENDPOINTになる() {
        RoutingRequest request = RoutingFixtures.oneInvalidEndpointCase();

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter().route(request));

        assertEquals(List.of(RoutingFixtures.F1, RoutingFixtures.F3),
                completed.results().stream().map(RouteResult::edgeId).toList());
        assertValid(request, assertInstanceOf(RouteResult.Routed.class, completed.results().get(0)));
        RouteResult.Failed f3 = assertInstanceOf(RouteResult.Failed.class, completed.results().get(1));
        assertEquals(RouteFailureKind.INVALID_ENDPOINT, f3.kind());
    }

    @Test
    void 原点を通る直線は迂回しない() {
        // ELK が原点に置くダミーノードの影響を受けないことを、平行移動ありで確かめる。
        RouteResult.Routed routed = route(RoutingFixtures.originCase(), Duration.ofSeconds(10));

        assertEquals(Polyline.of(new Point(-20, 0), new Point(20, 0)), routed.route());
    }

    @Test
    void プロセス期限を過ぎるとTIMEOUTになる() {
        // 10×10 のグリッド (119 辺) の配線には約 20ms かかる。期限 1ms では必ず期限に達する。
        RoutingRequest request = gridCase(10, 10);
        LibavoidEdgeRouter router = new LibavoidEdgeRouter().withProcessTimeout(Duration.ofMillis(1));

        long start = System.nanoTime();
        RoutingResult.Failed failed = assertInstanceOf(RoutingResult.Failed.class, router.route(request));
        long elapsedMillis = (System.nanoTime() - start) / 1_000_000;

        assertEquals(RoutingFailureKind.TIMEOUT, failed.kind());
        assertTrue(failed.reason().contains("1000") || failed.reason().contains("1ms"), failed.reason());
        System.out.println("timeout: " + elapsedMillis + "ms, reason=" + failed.reason());
    }

    @Test
    void 性能を記録する() {
        // 主張はない。所要時間を試験レポートに残す (README §6 に転記)。
        RoutingRequest label = RoutingFixtures.labelCase();
        RoutingRequest grid10 = gridCase(10, 10);
        RoutingRequest grid20 = gridCase(20, 20);
        LibavoidEdgeRouter router = new LibavoidEdgeRouter();

        List<Long> labelTimes = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            labelTimes.add(timeMillis(router, label));
        }
        List<Long> grid10Times = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            grid10Times.add(timeMillis(router, grid10));
        }
        List<Long> grid20Times = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            grid20Times.add(timeMillis(router, grid20));
        }
        System.out.println("performance (ms, fresh process per request): label 1 edge=" + labelTimes
                + ", grid 10x10 edges=" + grid10.edges().size() + " " + grid10Times
                + ", grid 20x20 edges=" + grid20.edges().size() + " " + grid20Times);
    }

    @Test
    void JAR内に実行ファイルが同梱されている() throws Exception {
        // ELK は LibavoidServer.class と同じクラスパスから /libavoid-server/<os> を読む。ここにあれば起動できる。
        String resource = "/libavoid-server/" + executableName();

        try (var in = getClass().getResourceAsStream(resource)) {
            assertNotNull(in, resource + " がクラスパスにない");
            byte[] header = in.readNBytes(4);
            if (resource.endsWith("-linux")) {
                assertEquals(0x7F, header[0] & 0xFF, "ELF マジック");
                assertEquals('E', header[1]);
                assertEquals('L', header[2]);
                assertEquals('F', header[3]);
            }
        }
        System.out.println("executable resource: " + resource);
    }

    /** LibavoidServer.resolveExecutable() と同じ規則で OS ごとのファイル名を選ぶ。 */
    private static String executableName() {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) {
            return "libavoid-server-win.exe";
        }
        if (os.contains("mac")) {
            return "libavoid-server-macos";
        }
        return "libavoid-server-linux";
    }

    private static long timeMillis(LibavoidEdgeRouter router, RoutingRequest request) {
        long start = System.nanoTime();
        RoutingResult result = router.route(request);
        long elapsed = (System.nanoTime() - start) / 1_000_000;
        assertInstanceOf(RoutingResult.Completed.class, result);
        return elapsed;
    }

    /** グリッドに並べたノードをジグザグに結び、固定シードの長距離辺を加えたグラフ。 */
    static RoutingRequest gridCase(int cols, int rows) {
        List<Obstacle> obstacles = new ArrayList<>();
        List<Rect> nodes = new ArrayList<>();
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                nodes.add(new Rect(1000 + c * 300, 1000 + r * 200, 100, 60));
            }
        }
        for (int i = 0; i < nodes.size(); i++) {
            obstacles.add(new Obstacle("N" + i, nodes.get(i)));
        }
        List<RouteRequest> edges = new ArrayList<>();
        int edgeCount = 0;
        for (int i = 0; i + 1 < nodes.size(); i++) {
            Rect s = nodes.get(i);
            Rect t = nodes.get(i + 1);
            boolean sameRow = s.y() == t.y();
            edges.add(new RouteRequest(new EdgeId("E" + edgeCount++),
                    new Endpoint(new NodeId("N" + i), new Point(s.x() + (sameRow ? 100 : 50), s.y() + (sameRow ? 30 : 60)),
                            sameRow ? Side.EAST : Side.SOUTH),
                    new Endpoint(new NodeId("N" + (i + 1)), new Point(t.x() + (sameRow ? 0 : 50), t.y() + (sameRow ? 30 : 0)),
                            sameRow ? Side.WEST : Side.NORTH)));
        }
        Random random = new Random(42);
        for (int k = 0; k < cols * rows / 5; k++) {
            int si = random.nextInt(nodes.size());
            int ti = random.nextInt(nodes.size());
            if (si == ti) {
                continue;
            }
            Rect s = nodes.get(si);
            Rect t = nodes.get(ti);
            edges.add(new RouteRequest(new EdgeId("E" + edgeCount++),
                    new Endpoint(new NodeId("N" + si), new Point(s.x() + 50, s.y() + 60), Side.SOUTH),
                    new Endpoint(new NodeId("N" + ti), new Point(t.x() + 50, t.y()), Side.NORTH)));
        }
        return new RoutingRequest(obstacles, edges, List.of());
    }

    private static RouteResult.Routed route(RoutingRequest request, Duration timeout) {
        RoutingResult result = new LibavoidEdgeRouter().withProcessTimeout(timeout).route(request);
        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class, result,
                () -> "配線が完了しなかった: " + result);
        assertEquals(1, completed.results().size());
        return assertInstanceOf(RouteResult.Routed.class, completed.results().get(0),
                () -> "経路が得られなかった: " + completed.results().get(0));
    }

    /** 始点・終点が接続点に一致し、全区間が水平・垂直で、どの障害物の内部も通らないこと。 */
    private static void assertValid(RoutingRequest request, RouteResult.Routed routed) {
        RouteRequest edge = request.edges().stream()
                .filter(e -> e.edgeId().equals(routed.edgeId())).findFirst().orElseThrow();
        Polyline route = routed.route();
        assertEquals(edge.source().position().x(), route.start().x(), EPS, edge.edgeId().value() + " の始点 x");
        assertEquals(edge.source().position().y(), route.start().y(), EPS, edge.edgeId().value() + " の始点 y");
        assertEquals(edge.target().position().x(), route.end().x(), EPS, edge.edgeId().value() + " の終点 x");
        assertEquals(edge.target().position().y(), route.end().y(), EPS, edge.edgeId().value() + " の終点 y");
        assertTrue(route.isOrthogonal(), edge.edgeId().value() + " の全区間が水平・垂直: " + route.points());
        for (Obstacle obstacle : request.obstacles()) {
            assertFalse(Intersections.crossesInterior(route, obstacle.bounds()),
                    edge.edgeId().value() + " が障害物 " + obstacle.id() + " の内部を通る: " + route.points());
        }
    }

    private static void assertNodeIs(ElkNode node, String id, double x, double y, double width, double height) {
        double offset = LibavoidEdgeRouter.COORDINATE_OFFSET;
        assertEquals(id, node.getIdentifier());
        assertEquals(x + offset, node.getX(), EPS, id + " の x");
        assertEquals(y + offset, node.getY(), EPS, id + " の y");
        assertEquals(width, node.getWidth(), EPS, id + " の幅");
        assertEquals(height, node.getHeight(), EPS, id + " の高さ");
    }
}
