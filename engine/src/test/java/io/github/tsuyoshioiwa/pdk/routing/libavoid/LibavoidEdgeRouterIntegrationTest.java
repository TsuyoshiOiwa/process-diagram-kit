package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Intersections;
import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFixtures;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingShape;
import org.eclipse.elk.alg.libavoid.options.LibavoidOptions;
import org.eclipse.elk.graph.ElkNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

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

    /**
     * 辺1本の結果のうち、反復間で比べるもの。成功は始点・全折れ点・終点の点列を丸めず順序も含めて持ち、
     * 失敗は種別だけを持つ。理由の文言は反復ごとに変わり得るので比較外。
     */
    private sealed interface EdgeOutcome permits EdgeOutcome.Routed, EdgeOutcome.Failed {

        static EdgeOutcome of(RouteResult result) {
            return switch (result) {
                case RouteResult.Routed routed -> new Routed(routed.route().points());
                case RouteResult.Failed failed -> new Failed(failed.kind());
            };
        }

        record Routed(List<Point> points) implements EdgeOutcome {
        }

        record Failed(RouteFailureKind kind) implements EdgeOutcome {
        }
    }

    /** 1 回の配線結果のうち、反復間で比べるもの。辺ごとの {@link EdgeOutcome} を入力と同じ順序で持つ。 */
    private record IterationSnapshot(Map<EdgeId, EdgeOutcome> outcomes) {

        IterationSnapshot {
            outcomes = Collections.unmodifiableMap(new LinkedHashMap<>(outcomes));
        }

        static IterationSnapshot of(RoutingResult.Completed completed) {
            Map<EdgeId, EdgeOutcome> outcomes = new LinkedHashMap<>();
            for (RouteResult result : completed.results()) {
                outcomes.put(result.edgeId(), EdgeOutcome.of(result));
            }
            return new IterationSnapshot(outcomes);
        }

        int routedCount() {
            return (int) outcomes.values().stream().filter(EdgeOutcome.Routed.class::isInstance).count();
        }

        int failedCount() {
            return outcomes.size() - routedCount();
        }

        /** 失敗辺の種別と件数。失敗がなければ空。 */
        Map<RouteFailureKind, Integer> failureKinds() {
            Map<RouteFailureKind, Integer> kinds = new EnumMap<>(RouteFailureKind.class);
            for (EdgeOutcome outcome : outcomes.values()) {
                if (outcome instanceof EdgeOutcome.Failed(var kind)) {
                    kinds.merge(kind, 1, Integer::sum);
                }
            }
            return kinds;
        }

        String summary() {
            return "routed=" + routedCount() + " failed=" + failedCount()
                    + (failureKinds().isEmpty() ? "" : " " + failureKinds());
        }

        /**
         * 結果の内容からの指紋。別の実行・環境と記録を照合するためだけに使い、合否には使わない
         * (反復間の比較は {@link #differencesFrom} が点列そのもので行う)。
         */
        String fingerprint() {
            StringBuilder content = new StringBuilder();
            for (Map.Entry<EdgeId, EdgeOutcome> entry : outcomes.entrySet()) {
                content.append(entry.getKey().value()).append('=').append(entry.getValue()).append('\n');
            }
            return Integer.toHexString(content.toString().hashCode());
        }

        /** 別の反復と辺ごとに比べ、差異のある辺の説明 (EdgeId、初回、今回) を返す。一致していれば空。 */
        List<String> differencesFrom(IterationSnapshot other) {
            List<String> differences = new ArrayList<>();
            for (Map.Entry<EdgeId, EdgeOutcome> entry : outcomes.entrySet()) {
                EdgeOutcome current = other.outcomes.get(entry.getKey());
                if (!entry.getValue().equals(current)) {
                    differences.add(entry.getKey().value() + ": 初回=" + entry.getValue() + " 今回=" + current);
                }
            }
            return differences;
        }
    }

    /** 配線 1 回の測定値。{@code millis} は {@code route()} の所要時間で、成否の集計は終了時刻を取ったあとに付ける。 */
    private record Measurement(long millis, IterationSnapshot snapshot) {

        @Override
        public String toString() {
            return millis + "ms " + snapshot.summary();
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
        // ラベルは本体 [190, 94, 120, 32] を「余白 4 + G 0.5 − バッファ 0.5」= 4 だけ事前拡張して渡す
        assertNodeIs(children.get(2), "GTW-001002.label", 186, 90, 128, 40);
        // 探索用バッファは「接続可ノードの最大余白 (0) + 0.5」。既定値 4 ではない
        assertEquals(0.5, root.getProperty(LibavoidOptions.SHAPE_BUFFER_DISTANCE), "shapeBufferDistance");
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
    void 同一JVMで同じ要求を10回配線すると辺ごとの結果が初回と一致する() {
        // 上の反復は 1 辺だけなので、複数辺のグラフで結果が揺れる退行を見落とす。
        // ここでは複数辺のグラフを同じ JVM で初回込み 10 回配線し、成功辺の点列と失敗辺の種別を辺ごとに比べる。
        // 比較範囲は同一環境・同一実行中に限る。別 OS 用の期待点列は作らず、実行時間を合否に含めない。
        final int iterations = 10;
        RoutingRequest request = gridCase(10, 10);
        List<EdgeId> expectedIds = request.edges().stream().map(RouteRequest::edgeId).toList();
        // 既定の実プロセス。プールの破棄は route() が要求ごとに行うので、反復の途中で close() しない。
        LibavoidEdgeRouter router = new LibavoidEdgeRouter();

        IterationSnapshot first = routeChecked(router, request, expectedIds, 1);
        assertTrue(first.routedCount() > 1, () -> "初回に複数の Routed がない: " + first.summary());

        Set<IterationSnapshot> distinct = new HashSet<>();
        distinct.add(first);
        for (int iteration = 2; iteration <= iterations; iteration++) {
            IterationSnapshot current = routeChecked(router, request, expectedIds, iteration);
            distinct.add(current);
            List<String> differences = first.differencesFrom(current);
            assertTrue(differences.isEmpty(),
                    iteration + " 回目: 初回と結果が違う辺が " + differences.size() + " 本\n" + String.join("\n", differences));
        }
        // 05c 向けの記録: 反復回数、入力規模、結果の種類数、実行環境。指紋は別の実行・環境との照合用で、合否には使わない。
        System.out.println("repeatability (same JVM, fresh process per request): grid 10x10 nodes="
                + request.shapes().size() + " edges=" + request.edges().size() + ", iterations=" + iterations
                + ", distinct results=" + distinct.size() + ", " + first.summary()
                + ", first fingerprint=" + first.fingerprint() + ", " + environment());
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
        RoutingRequest empty = new RoutingRequest(RoutingFixtures.controlCase().shapes(), List.of(), List.of());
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
        // 主張はない。所要時間と辺ごとの成否 (成功数・失敗数と種別) を試験レポートに残す (README §6 に転記)。
        RoutingRequest label = RoutingFixtures.labelCase();
        RoutingRequest grid10 = gridCase(10, 10);
        RoutingRequest grid20 = gridCase(20, 20);
        LibavoidEdgeRouter router = new LibavoidEdgeRouter();

        List<Measurement> labelRuns = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            labelRuns.add(measure(router, label));
        }
        List<Measurement> grid10Runs = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            grid10Runs.add(measure(router, grid10));
        }
        List<Measurement> grid20Runs = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            grid20Runs.add(measure(router, grid20));
        }
        System.out.println("performance (fresh process per request): label 1 edge=" + labelRuns
                + ", grid 10x10 edges=" + grid10.edges().size() + " " + grid10Runs
                + ", grid 20x20 edges=" + grid20.edges().size() + " " + grid20Runs);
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

    /**
     * 配線 1 回の所要時間と辺ごとの成否を測る。計測区間は {@code route()} だけにして、集計は終了時刻を取ったあとに行う。
     * グラフ全体の失敗は集計せず試験失敗とする。
     */
    private static Measurement measure(LibavoidEdgeRouter router, RoutingRequest request) {
        long start = System.nanoTime();
        RoutingResult result = router.route(request);
        long elapsed = (System.nanoTime() - start) / 1_000_000;

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class, result,
                () -> "配線が完了しなかった: " + result);
        return new Measurement(elapsed, IterationSnapshot.of(completed));
    }

    /**
     * 配線して、反復のたびに成立つべき条件を確認する。完了していること、結果の ID 列が入力と同じこと
     * (欠落・重複・順序違いの検出。件数は要求から取る)、成功数と失敗数の合計が要求辺数に等しいこと、全辺が失敗していないこと。
     */
    private static IterationSnapshot routeChecked(LibavoidEdgeRouter router, RoutingRequest request,
            List<EdgeId> expectedIds, int iteration) {
        RoutingResult result = router.route(request);

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class, result,
                () -> iteration + " 回目が完了しなかった: " + result);
        assertEquals(expectedIds, completed.results().stream().map(RouteResult::edgeId).toList(),
                () -> iteration + " 回目: 結果の ID 列が入力と違う (欠落・重複・順序違い)");
        IterationSnapshot snapshot = IterationSnapshot.of(completed);
        assertEquals(expectedIds.size(), snapshot.routedCount() + snapshot.failedCount(),
                () -> iteration + " 回目: 成功数と失敗数の合計が要求辺数と違う: " + snapshot.summary());
        assertTrue(snapshot.routedCount() > 0, () -> iteration + " 回目: 全辺が失敗した: " + snapshot.summary());
        return snapshot;
    }

    /** 試験レポートに残す実行環境。 */
    private static String environment() {
        return "os=" + System.getProperty("os.name") + " " + System.getProperty("os.version") + " "
                + System.getProperty("os.arch") + ", java=" + System.getProperty("java.vendor") + " "
                + System.getProperty("java.version");
    }

    /** グリッドに並べたノードをジグザグに結び、固定シードの長距離辺を加えたグラフ。 */
    static RoutingRequest gridCase(int cols, int rows) {
        List<Node> nodes = new ArrayList<>();
        List<Rect> rects = new ArrayList<>();
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                rects.add(new Rect(1000 + c * 300, 1000 + r * 200, 100, 60));
            }
        }
        for (int i = 0; i < rects.size(); i++) {
            nodes.add(new Node(new NodeId("N" + i), rects.get(i), 0));
        }
        List<RouteRequest> edges = new ArrayList<>();
        int edgeCount = 0;
        for (int i = 0; i + 1 < rects.size(); i++) {
            Rect s = rects.get(i);
            Rect t = rects.get(i + 1);
            boolean sameRow = s.y() == t.y();
            edges.add(new RouteRequest(new EdgeId("E" + edgeCount++),
                    new Endpoint(new NodeId("N" + i), new Point(s.x() + (sameRow ? 100 : 50), s.y() + (sameRow ? 30 : 60)),
                            sameRow ? Side.EAST : Side.SOUTH),
                    new Endpoint(new NodeId("N" + (i + 1)), new Point(t.x() + (sameRow ? 0 : 50), t.y() + (sameRow ? 30 : 0)),
                            sameRow ? Side.WEST : Side.NORTH)));
        }
        Random random = new Random(42);
        for (int k = 0; k < cols * rows / 5; k++) {
            int si = random.nextInt(rects.size());
            int ti = random.nextInt(rects.size());
            if (si == ti) {
                continue;
            }
            Rect s = rects.get(si);
            Rect t = rects.get(ti);
            edges.add(new RouteRequest(new EdgeId("E" + edgeCount++),
                    new Endpoint(new NodeId("N" + si), new Point(s.x() + 50, s.y() + 60), Side.SOUTH),
                    new Endpoint(new NodeId("N" + ti), new Point(t.x() + 50, t.y()), Side.NORTH)));
        }
        return new RoutingRequest(nodes, edges, List.of());
    }

    private static RouteResult.Routed route(RoutingRequest request, Duration timeout) {
        RoutingResult result = new LibavoidEdgeRouter().withProcessTimeout(timeout).route(request);
        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class, result,
                () -> "配線が完了しなかった: " + result);
        assertEquals(1, completed.results().size());
        return assertInstanceOf(RouteResult.Routed.class, completed.results().get(0),
                () -> "経路が得られなかった: " + completed.results().get(0));
    }

    /** 始点・終点が接続点に一致し、全区間が水平・垂直で、どの図形の禁止領域 (本体 + 余白) の内部も通らないこと。 */
    private static void assertValid(RoutingRequest request, RouteResult.Routed routed) {
        RouteRequest edge = request.edges().stream()
                .filter(e -> e.edgeId().equals(routed.edgeId())).findFirst().orElseThrow();
        Polyline route = routed.route();
        assertEquals(edge.source().position().x(), route.start().x(), EPS, edge.edgeId().value() + " の始点 x");
        assertEquals(edge.source().position().y(), route.start().y(), EPS, edge.edgeId().value() + " の始点 y");
        assertEquals(edge.target().position().x(), route.end().x(), EPS, edge.edgeId().value() + " の終点 x");
        assertEquals(edge.target().position().y(), route.end().y(), EPS, edge.edgeId().value() + " の終点 y");
        assertTrue(route.isOrthogonal(), edge.edgeId().value() + " の全区間が水平・垂直: " + route.points());
        for (RoutingShape shape : request.shapes()) {
            assertFalse(Intersections.crossesInterior(route, shape.forbidden()),
                    edge.edgeId().value() + " が図形 " + shape.diagnosticId() + " の禁止領域の内部を通る: " + route.points());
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
