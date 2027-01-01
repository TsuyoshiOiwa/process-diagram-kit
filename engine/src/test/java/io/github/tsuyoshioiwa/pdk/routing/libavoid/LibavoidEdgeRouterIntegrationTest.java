package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Intersections;
import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.RouteConstraints;
import io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFixtures;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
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
    void 注釈ありケース_余白込み矩形の内部を通らない() {
        RoutingRequest request = RoutingFixtures.annotationCase();
        RecordingInvoker recorder = new RecordingInvoker();

        RouteResult.Routed routed = route(recorder, request, Duration.ofSeconds(10));

        assertValid(request, routed);
        assertFalse(Intersections.crossesInterior(routed.route(), RoutingFixtures.ANNOTATION_BOUNDS),
                "余白込み矩形 [186, 90, 128, 40] の内部を通ってはいけない: " + routed.route().points());
        assertEquals(0.5, bufferOf(recorder), "探索用バッファは「ポートを持つ true のノードの最大余白 0 + 0.5」");
        // 05 の記録は y = 86 (バッファ既定 4 = 余白 4 + 4)。バッファが 0.5 になって禁止領域の上端 90 − 0.5 = 89.5 になる (06 C-01)。
        // 上側に迂回するか下側に迂回するかは固定しないので、横線の y は記録するだけにする
        // 注釈の X 範囲 (186〜314) を横切る水平区間の y。05 の記録は 86、06 C-01 は 89.5
        System.out.println("annotation (margin 4, buffer " + bufferOf(recorder) + "): " + routed.route().points()
                + " horizontal y=" + horizontalYWithin(routed.route(), 186, 314) + " (05: y=86, 06 C-01: y=89.5)");
    }

    @Test
    void 配線の前後でノードの位置と寸法が変わらない() {
        RecordingInvoker recorder = new RecordingInvoker();
        RoutingRequest request = RoutingFixtures.annotationCase();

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
        // 注釈 (端点にならない true の図形) は本体 [190, 94, 120, 32] を「余白 4 + G 0.5 − バッファ 0.5」= 4 だけ事前拡張して渡す
        assertNodeIs(children.get(2), "NOTE-001003", 186, 90, 128, 40);
        // 探索用バッファは「ポートを持つ true のノードの最大余白 (0) + 0.5」。既定値 4 ではない
        assertEquals(0.5, root.getProperty(LibavoidOptions.SHAPE_BUFFER_DISTANCE), "shapeBufferDistance");
        // ポートは親ノードの相対座標で、接続点の位置そのもの
        assertEquals(100, children.get(0).getPorts().get(0).getX(), EPS);
        assertEquals(30, children.get(0).getPorts().get(0).getY(), EPS);
        assertEquals(0, children.get(1).getPorts().get(0).getX(), EPS);
        assertEquals(30, children.get(1).getPorts().get(0).getY(), EPS);
    }

    @Test
    void 同一入力を繰り返すと同じ経路になる() {
        RoutingRequest request = RoutingFixtures.annotationCase();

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
        // 反復回数、入力規模、結果の種類数、実行環境を記録する。指紋は別の実行・環境との照合用で、合否には使わない。
        System.out.println("repeatability (same JVM, fresh process per request): grid 10x10 nodes="
                + request.nodes().size() + " edges=" + request.edges().size() + ", iterations=" + iterations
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
        RoutingRequest empty = new RoutingRequest(RoutingFixtures.controlCase().nodes(), List.of(), List.of());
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

    // ---- ADR-0006: 本体と余白の分離、探索用バッファ (07-5)。公開の配線処理 (LibavoidEdgeRouter.route) を経由する ----
    // 06 の追加検証 A-13、B-03、B-06、C-02、C-03、C-05、C-07、C-09 は ElkGraphMapper を直接呼ぶ測定だった。
    // ここではルーター経由で同じ入力を流し、B の値と成功経路の制約遵守を確認する。経路の形そのものは記録にとどめる。

    /** A の本体 [x, 80, 幅, 60] に余白を付けたノード。 */
    private static Node nodeA(double x, double width, double margin) {
        return new Node(new NodeId("A"), new Rect(x, 80, width, 60), margin, true);
    }

    /** D・E の間を縦に結ぶ第三者の辺。D [px−20, 0, 40, 40] の SOUTH (px, 40) から E [px−20, 180, 40, 40] の NORTH (px, 180) へ。 */
    private static RoutingRequest thirdPartyAcross(double px, Node a) {
        Node d = new Node(new NodeId("D"), new Rect(px - 20, 0, 40, 40), 0, true);
        Node e = new Node(new NodeId("E"), new Rect(px - 20, 180, 40, 40), 0, true);
        RouteRequest edge = new RouteRequest(new EdgeId("F2"),
                new Endpoint(new NodeId("D"), new Point(px, 40), Side.SOUTH),
                new Endpoint(new NodeId("E"), new Point(px, 180), Side.NORTH));
        return new RoutingRequest(List.of(a, d, e), List.of(edge), List.of());
    }

    @Test
    void 第三者の辺は余白4の帯を避けて禁止領域の境界から0_5離れる() {
        // 06 A-13。直線 x = 102 は A (余白 4) の右の帯 (100 < x < 104) を縦断する。
        // 経路は A の禁止領域 [-4, 76, 108, 68] の右端 104 + 0.5 = 104.5 を通る。
        // A はこの辺の端点にならない true の図形なので、余白 4 + G 0.5 − バッファ 0.5 = 4 だけ事前拡張して渡し、
        // バッファには含めない (06 B-06。ポートを持つ true のノード (D・E、余白 0) の最大余白で決まる)。
        // 事前拡張した矩形の境界が禁止領域の境界なので、経路は禁止領域の境界から 0.5 離れる (同じ結果)
        RoutingRequest request = thirdPartyAcross(102, nodeA(0, 100, 4));
        RecordingInvoker recorder = new RecordingInvoker();

        RouteResult.Routed routed = route(recorder, request, Duration.ofSeconds(10));

        assertValid(request, routed);
        assertEquals(0.5, bufferOf(recorder), "探索用バッファはポートを持つノード (D・E) の最大余白 0 + 0.5。A の余白 4 は事前拡張で表す");
        assertEquals(104.5, verticalXInside(routed.route(), 76, 144), 1e-9,
                "A の禁止領域の Y 範囲 (76〜144) を通る縦線は境界から 0.5 離れる: " + routed.route().points());
        System.out.println("third party (A margin 4, pre-expanded by 4, buffer 0.5): " + routed.route().points());
    }

    @Test
    void 余白0の図形の横を通る第三者の辺はバッファ0_5の外なら迂回しない() {
        // 06 A-09 (余白 0)。x = 102 は A の本体から 2px 離れていてバッファ 0.5 の外なので、検証も探索もそのまま通る。
        // 既定のバッファ 4 では x = 104 まで押し出されて迂回していた。バッファ 0.5 では迂回しない
        RoutingRequest request = thirdPartyAcross(102, nodeA(0, 100, 0));
        RecordingInvoker recorder = new RecordingInvoker();

        RouteResult.Routed routed = route(recorder, request, Duration.ofSeconds(10));

        assertValid(request, routed);
        assertEquals(0.5, bufferOf(recorder));
        assertEquals(Polyline.of(new Point(102, 40), new Point(102, 180)), routed.route(), "バッファの外なので直線のまま");
        System.out.println("third party (A margin 0, buffer 0.5): " + routed.route().points());
    }

    @Test
    void 小数座標の本体の横を第三者の辺が通るとき禁止領域の境界から0_5離れ侵入と判定されない() {
        // 06 C-05、C-07。A の右端が小数 (幅 100.1 など、x = 0 と 0.1 の 2 通り)。探索上の距離を余白と同じ 4 にすると経路は
        // 禁止領域の境界にちょうど載り、12 例中 8 例が 1〜7 ULP 内側に落ちて侵入と判定された。
        // 余白 + 0.5 (A を 4 だけ事前拡張し、バッファ 0.5) にすると 12 例すべて境界から 0.5 離れる。検証に許容は置かない
        double[] widths = {100.1, 100.2, 100.3, 100.7, 100.01, 100.6};
        double[] xs = {0, 0.1};
        List<String> measured = new ArrayList<>();
        for (double x : xs) {
            for (double width : widths) {
                double right = x + width;
                RoutingRequest request = thirdPartyAcross(right + 2, nodeA(x, width, 4));
                String condition = "A x=" + x + " width=" + width + " (forbidden right " + (right + 4) + ")";

                RouteResult.Routed routed = route(request, Duration.ofSeconds(10));

                assertValid(request, routed);
                double routeX = verticalXInside(routed.route(), 76, 144);
                assertEquals(right + 4.5, routeX, 1e-9, condition + ": " + routed.route().points());
                measured.add(condition + " -> x=" + routeX + " distance=" + (routeX - (right + 4)));
            }
        }
        System.out.println("third party fractional (A margin 4, pre-expanded by 4, buffer 0.5), " + measured.size() + " cases:\n  "
                + String.join("\n  ", measured));
    }

    @Test
    void 余白0で隙間が1から10pxの対向ポートは直接接続でき隙間を第三者の辺も通過できる() {
        // 06 C-02。libavoid 0.3.1 はバッファ b に対して隙間が b 以上 2b 未満の 2 図形を直接接続できず、隙間が 2b 未満だと
        // 第三者の辺がその隙間を通らない。b = 0.5 なら 1 以上の整数の隙間は帯に入らない
        List<String> measured = new ArrayList<>();
        for (int gap = 1; gap <= 10; gap++) {
            // (1) 横に並べた対向ポートの直接接続。A [0, 80, 100, 60]、B [100 + 隙間, 80, 100, 60]
            Node a = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 0, true);
            Node b = new Node(new NodeId("B"), new Rect(100 + gap, 80, 100, 60), 0, true);
            RouteRequest direct = new RouteRequest(new EdgeId("direct"),
                    new Endpoint(new NodeId("A"), new Point(100, 110), Side.EAST),
                    new Endpoint(new NodeId("B"), new Point(100 + gap, 110), Side.WEST));
            RoutingRequest request = new RoutingRequest(List.of(a, b), List.of(direct), List.of());
            RecordingInvoker recorder = new RecordingInvoker();

            RouteResult.Routed connected = route(recorder, request, Duration.ofSeconds(10));

            assertValid(request, connected);
            assertEquals(0.5, bufferOf(recorder));
            assertEquals(Polyline.of(new Point(100, 110), new Point(100 + gap, 110)), connected.route(),
                    "隙間 " + gap + "px の直接接続は直線");

            // (2) 縦に並べた 2 図形の隙間を横切る第三者の辺。A [0, 80, 100, 60]、B [0, 140 + 隙間, 100, 60]。
            //     L の EAST (−20, 140 + 隙間/2) から R の WEST (220, 140 + 隙間/2) へ
            double y = 140 + gap / 2.0;
            Node top = new Node(new NodeId("T"), new Rect(0, 80, 100, 60), 0, true);
            Node bottom = new Node(new NodeId("U"), new Rect(0, 140 + gap, 100, 60), 0, true);
            Node l = new Node(new NodeId("L"), new Rect(-100, y - 20, 80, 40), 0, true);
            Node r = new Node(new NodeId("R"), new Rect(220, y - 20, 80, 40), 0, true);
            RouteRequest crossing = new RouteRequest(new EdgeId("crossing"),
                    new Endpoint(new NodeId("L"), new Point(-20, y), Side.EAST),
                    new Endpoint(new NodeId("R"), new Point(220, y), Side.WEST));
            RoutingRequest crossingRequest = new RoutingRequest(List.of(top, bottom, l, r), List.of(crossing), List.of());

            RouteResult.Routed passed = route(crossingRequest, Duration.ofSeconds(10));

            assertValid(crossingRequest, passed);
            assertEquals(Polyline.of(new Point(-20, y), new Point(220, y)), passed.route(),
                    "隙間 " + gap + "px の通過は直線 (y = " + y + ")");
            measured.add("gap=" + gap + " direct=" + connected.route().points().size() + " points, crossing="
                    + passed.route().points().size() + " points (y=" + y + ")");
        }
        System.out.println("gaps 1..10 (margin 0, buffer 0.5): " + String.join("; ", measured));
    }

    @Test
    void 余白0の10x10を同一JVMで10回配線すると毎回全辺が成功し制約を満たし結果が1種類になる() {
        // 06 C-03 は ElkGraphMapper を直接呼ぶ測定。ここではルーター経由で、バッファ 0.5 (既定 4 ではない) を確認する
        repeatedGrid(gridCase(10, 10, 0), 0.5, "grid 10x10 margin 0");
    }

    @Test
    void 余白4の10x10を同一JVMで10回配線すると毎回全辺が成功し制約を満たし結果が1種類になる() {
        // 06 C-09 は ElkGraphMapper を直接呼ぶ測定。余白 4 ならバッファ 4.5 で、経路はすべてのノードの禁止領域
        // (本体 + 4) の内部を通らず、出口規則と接続方向を満たす
        repeatedGrid(gridCase(10, 10, 4), 4.5, "grid 10x10 margin 4");
    }

    /**
     * 同じ JVM で 10 回配線する (要求ごとに新規プロセス)。毎回全辺が成功し、成功した経路が禁止領域・出口規則・
     * 接続方向を満たし、辺 ID ごとの返却点列が 1 種類になることを確認し、バッファの設定値と指紋を記録する。
     */
    private static void repeatedGrid(RoutingRequest request, double expectedBuffer, String label) {
        final int iterations = 10;
        List<EdgeId> expectedIds = request.edges().stream().map(RouteRequest::edgeId).toList();
        RecordingInvoker recorder = new RecordingInvoker();
        LibavoidEdgeRouter router = new LibavoidEdgeRouter(recorder, Duration.ofSeconds(10));

        IterationSnapshot first = routeChecked(router, request, expectedIds, 1);
        assertEquals(expectedIds.size(), first.routedCount(), () -> "初回に失敗した辺がある: " + first.summary());
        assertEquals(expectedBuffer, bufferOf(recorder, 0), "初回の探索用バッファ");
        assertAllRoutedSatisfyConstraints(request, first);
        Set<IterationSnapshot> distinct = new HashSet<>();
        distinct.add(first);
        for (int run = 2; run <= iterations; run++) {
            int iteration = run;
            IterationSnapshot current = routeChecked(router, request, expectedIds, iteration);
            assertEquals(expectedIds.size(), current.routedCount(),
                    () -> iteration + " 回目に失敗した辺がある: " + current.summary());
            assertEquals(expectedBuffer, bufferOf(recorder, iteration - 1), iteration + " 回目の探索用バッファ");
            assertAllRoutedSatisfyConstraints(request, current);
            distinct.add(current);
            List<String> differences = first.differencesFrom(current);
            assertTrue(differences.isEmpty(),
                    iteration + " 回目: 初回と結果が違う辺が " + differences.size() + " 本\n" + String.join("\n", differences));
        }
        System.out.println("repeatability (same JVM, fresh process per request, buffer " + expectedBuffer + "): " + label
                + " nodes=" + request.nodes().size() + " edges=" + request.edges().size() + ", iterations=" + iterations
                + ", distinct results=" + distinct.size() + ", " + first.summary()
                + ", first fingerprint=" + first.fingerprint() + ", " + environment());
    }

    /**
     * 追加計測の条件。対象経路から離れた位置に足す図形と、期待する探索用バッファ。
     * {@code edgeToFar} を true にすると、離れた図形を辺の端点 (ポートを持つノード) にする。
     */
    private record FarShape(String name, Node node, double expectedBuffer, boolean edgeToFar) {
    }

    @Test
    void 離れた図形の余白が探索用バッファと経路に与える影響を記録する() {
        // 06 B-06 の追加計測 (07-5)。A [0, 80, 100, 60]、B [0, 156, 100, 60] (本体間 16px)、余白 4。
        // 対向ポートの直接接続 (A の SOUTH (50,140) → B の NORTH (50,156)) と、隙間を横切る第三者の辺
        // (L の EAST (−20,148) → R の WEST (200,148)。L・R の余白は 4 以下) を別の要求で測る。
        // 対象経路から離れた [1000, 1000, 40, 40] に、本体寸法をそろえた図形を 1 つだけ加えて比較する。
        // 必須なのは B の値と、成功した経路の制約遵守。条件間の経路一致や探索成功は要求しない (記録する)。
        // 図形は 1 つの型 (Node) で、端点にならない true の図形は事前拡張、ポートを持つ true の図形はバッファで余白を表す。
        // false の図形の余白はどこにも使わない (ADR-0020 決定3)。旧試験の「接続可ノード 余白 20 (20.5)」と
        // 「接続できない禁止領域 余白 20 (4.5)」は、端点にならない true の図形 1 つにまとまり、バッファが膨らまない側 (4.5) になった。
        Node a = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 4, true);
        Node b = new Node(new NodeId("B"), new Rect(0, 156, 100, 60), 4, true);
        RouteRequest direct = new RouteRequest(new EdgeId("direct"),
                new Endpoint(new NodeId("A"), new Point(50, 140), Side.SOUTH),
                new Endpoint(new NodeId("B"), new Point(50, 156), Side.NORTH));
        Node l = new Node(new NodeId("L"), new Rect(-100, 128, 80, 40), 4, true);
        Node r = new Node(new NodeId("R"), new Rect(200, 128, 80, 40), 4, true);
        RouteRequest crossing = new RouteRequest(new EdgeId("crossing"),
                new Endpoint(new NodeId("L"), new Point(-20, 148), Side.EAST),
                new Endpoint(new NodeId("R"), new Point(200, 148), Side.WEST));
        Rect farBody = new Rect(1000, 1000, 40, 40);
        Node x4 = new Node(new NodeId("X"), farBody, 4, true);
        Node x20 = new Node(new NodeId("X"), farBody, 20, true);
        Node x20Passable = new Node(new NodeId("X"), farBody, 20, false);
        List<FarShape> variants = List.of(
                new FarShape("追加なし", null, 4.5, false),
                new FarShape("true 余白 4 (端点にならない)", x4, 4.5, false),
                new FarShape("true 余白 20 (端点にならない、事前拡張)", x20, 4.5, false),
                new FarShape("false 余白 20 (端点にならない)", x20Passable, 4.5, false),
                new FarShape("true 余白 20 (辺の端点、バッファに反映)", x20, 20.5, true),
                new FarShape("false 余白 20 (辺の端点、バッファに数えない)", x20Passable, 4.5, true));
        List<String> report = new ArrayList<>();
        for (FarShape variant : variants) {
            for (String kind : List.of("直接接続", "第三者の通過")) {
                boolean isDirect = kind.equals("直接接続");
                List<Node> shapes = new ArrayList<>(isDirect ? List.of(a, b) : List.of(a, b, l, r));
                List<RouteRequest> edges = new ArrayList<>();
                edges.add(isDirect ? direct : crossing);
                if (variant.node() != null) {
                    shapes.add(variant.node());
                }
                if (variant.edgeToFar()) {
                    // 離れた図形を辺の端点にする (X の WEST から、対象の図形の余白の外側の仮の接続点へ)。
                    // 対象の経路とは離れており、成否は記録するだけ
                    edges.add(new RouteRequest(new EdgeId("toFar"),
                            new Endpoint(new NodeId("X"), new Point(1000, 1020), Side.WEST),
                            new Endpoint(new NodeId("A"), new Point(50, 80), Side.NORTH)));
                }
                RoutingRequest request = new RoutingRequest(shapes, edges, List.of());
                RecordingInvoker recorder = new RecordingInvoker();
                RoutingResult result = new LibavoidEdgeRouter(recorder, Duration.ofSeconds(10)).route(request);
                double buffer = bufferOf(recorder);

                // B の値は必須。端点にならない図形の追加 (true は事前拡張、false は余白を使わない) で B は変わらない。
                // 端点になる true の図形の余白だけが B に反映され、false の端点の余白は数えない
                assertEquals(variant.expectedBuffer(), buffer, variant.name() + " / " + kind + " の探索用バッファ");

                String outcome;
                if (result instanceof RoutingResult.Completed completed) {
                    RouteResult first = completed.results().get(0);
                    if (first instanceof RouteResult.Routed routed) {
                        // 成功した経路は制約を満たすことも必須
                        assertValid(request, routed);
                        outcome = "Routed " + routed.route().points();
                    } else {
                        RouteResult.Failed failed = (RouteResult.Failed) first;
                        outcome = "Failed(" + failed.kind() + ") " + classifyFailure(failed.reason());
                    }
                } else {
                    RoutingResult.Failed failed = (RoutingResult.Failed) result;
                    outcome = "graph Failed(" + failed.kind() + ") " + failed.reason();
                }
                report.add(variant.name() + " | " + kind + " | B=" + buffer + " | " + outcome);
            }
        }
        System.out.println("far shape (A, B margin 4, body gap 16; far shape [1000, 1000, 40, 40]):\n  "
                + String.join("\n  ", report));
    }

    /** エッジ単位の失敗の理由を、「libavoid の探索失敗 (端点のずれた直線)」か「PDK が制約違反の経路を拒否」かに分ける。 */
    private static String classifyFailure(String reason) {
        boolean endpointMismatch = reason.contains("に一致しない");
        boolean constraintViolation = reason.contains("障害物の内部") || reason.contains("辺から出ていない")
                || reason.contains("辺から入っていない");
        String kind = endpointMismatch && !constraintViolation ? "[libavoid が端点のずれた直線を返した (探索失敗)]"
                : constraintViolation && !endpointMismatch ? "[PDK が制約に違反する経路を拒否した]"
                        : "[端点不一致と制約違反の両方]";
        return kind + " " + reason;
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
        RoutingRequest label = RoutingFixtures.annotationCase();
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

    /** グリッドに並べたノードをジグザグに結び、固定シードの長距離辺を加えたグラフ。ノードの余白は 0。 */
    static RoutingRequest gridCase(int cols, int rows) {
        return gridCase(cols, rows, 0);
    }

    /** {@link #gridCase(int, int)} のノードに余白を付けたもの。 */
    static RoutingRequest gridCase(int cols, int rows, double margin) {
        List<Node> nodes = new ArrayList<>();
        List<Rect> rects = new ArrayList<>();
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                rects.add(new Rect(1000 + c * 300, 1000 + r * 200, 100, 60));
            }
        }
        for (int i = 0; i < rects.size(); i++) {
            nodes.add(new Node(new NodeId("N" + i), rects.get(i), margin, true));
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
        return route(ElkLayoutInvoker.DEFAULT, request, timeout);
    }

    /** {@code invoker} を使って 1 辺の要求を配線する。呼び出し先を記録する invoker を渡せば、ELK への設定値を後から読める。 */
    private static RouteResult.Routed route(ElkLayoutInvoker invoker, RoutingRequest request, Duration timeout) {
        RoutingResult result = new LibavoidEdgeRouter(invoker, timeout).route(request);
        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class, result,
                () -> "配線が完了しなかった: " + result);
        assertEquals(1, completed.results().size());
        return assertInstanceOf(RouteResult.Routed.class, completed.results().get(0),
                () -> "経路が得られなかった: " + completed.results().get(0));
    }

    /** {@code recorder} が最後に受け取ったグラフに指定した探索用バッファ ({@code shapeBufferDistance})。 */
    private static double bufferOf(RecordingInvoker recorder) {
        return bufferOf(recorder, recorder.roots.size() - 1);
    }

    /** {@code recorder} の {@code index} 番目の呼び出しで渡したグラフに指定した探索用バッファ。 */
    private static double bufferOf(RecordingInvoker recorder, int index) {
        Double buffer = recorder.roots.get(index).getProperty(LibavoidOptions.SHAPE_BUFFER_DISTANCE);
        assertNotNull(buffer, "shapeBufferDistance を明示する");
        return buffer;
    }

    /** X 区間 {@code (xFrom, xTo)} と重なる水平区間の y 座標。複数あれば最初のもの。なければ NaN。 */
    private static double horizontalYWithin(Polyline route, double xFrom, double xTo) {
        for (Segment segment : route.segments()) {
            if (segment.from().y() != segment.to().y() || segment.from().x() == segment.to().x()) {
                continue;
            }
            double low = Math.min(segment.from().x(), segment.to().x());
            double high = Math.max(segment.from().x(), segment.to().x());
            if (low < xTo && high > xFrom) {
                return segment.from().y();
            }
        }
        return Double.NaN;
    }

    /**
     * Y 区間 {@code (yFrom, yTo)} と重なる縦の区間の x 座標。1 種類であることを確認して返す。
     * 縦の区間がなければ例外 (試験の前提が変わったことを表す)。
     */
    private static double verticalXInside(Polyline route, double yFrom, double yTo) {
        Set<Double> xs = new HashSet<>();
        for (Segment segment : route.segments()) {
            if (segment.from().x() != segment.to().x() || segment.from().y() == segment.to().y()) {
                continue;
            }
            double low = Math.min(segment.from().y(), segment.to().y());
            double high = Math.max(segment.from().y(), segment.to().y());
            if (low < yTo && high > yFrom) {
                xs.add(segment.from().x());
            }
        }
        assertEquals(1, xs.size(), () -> "Y 区間 (" + yFrom + ", " + yTo + ") を通る縦線は 1 本 (" + xs + "): " + route.points());
        return xs.iterator().next();
    }

    /**
     * 経路が配線の制約 (禁止領域 = 本体 + 余白の非通過、出口規則、接続方向) を満たすこと。
     * ルーターが Routed として返した経路を、ルーターとは別に {@link RouteConstraints} で再検証する。
     */
    private static void assertConstraintsHold(RoutingRequest request, RouteResult.Routed routed) {
        RouteRequest edge = request.edges().stream()
                .filter(e -> e.edgeId().equals(routed.edgeId())).findFirst().orElseThrow();
        RouteConstraints.Violations violations = RouteConstraints.check(edge, routed.route(),
                RouteConstraints.forbiddenAreas(request.nodes()));
        assertTrue(violations.isEmpty(),
                () -> edge.edgeId().value() + " の経路が制約に違反: " + violations + " " + routed.route().points());
    }

    /** 反復の 1 回分について、成功したすべての辺が制約を満たすこと。失敗した辺は {@link #routeChecked} が数える。 */
    private static void assertAllRoutedSatisfyConstraints(RoutingRequest request, IterationSnapshot snapshot) {
        for (RouteRequest edge : request.edges()) {
            EdgeOutcome outcome = snapshot.outcomes().get(edge.edgeId());
            if (outcome instanceof EdgeOutcome.Routed(var points)) {
                assertConstraintsHold(request, new RouteResult.Routed(edge.edgeId(), new Polyline(points)));
            }
        }
    }

    /**
     * 始点・終点が接続点に一致し、全区間が水平・垂直で、配線の制約 (他の図形の禁止領域 (本体 + 余白) の内部を通らない、
     * 自分の接続ノードの禁止領域は出口規則で許容される区間だけ通る、接続方向が一致) を満たすこと。
     * 制約は {@link RouteConstraints} で確認する (ルーターが Routed として返したものの再検証)。
     */
    private static void assertValid(RoutingRequest request, RouteResult.Routed routed) {
        RouteRequest edge = request.edges().stream()
                .filter(e -> e.edgeId().equals(routed.edgeId())).findFirst().orElseThrow();
        Polyline route = routed.route();
        assertEquals(edge.source().position().x(), route.start().x(), EPS, edge.edgeId().value() + " の始点 x");
        assertEquals(edge.source().position().y(), route.start().y(), EPS, edge.edgeId().value() + " の始点 y");
        assertEquals(edge.target().position().x(), route.end().x(), EPS, edge.edgeId().value() + " の終点 x");
        assertEquals(edge.target().position().y(), route.end().y(), EPS, edge.edgeId().value() + " の終点 y");
        assertTrue(route.isOrthogonal(), edge.edgeId().value() + " の全区間が水平・垂直: " + route.points());
        assertConstraintsHold(request, routed);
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
