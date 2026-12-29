package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.FixedRoute;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.Obstacle;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingShape;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.AutoInput;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.DummyKey;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.DummyShape;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.EdgeReport;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.Input;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.ItemResult;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.Options;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.PortSides;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.RunResult;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.SegmentKey;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.Status;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.ViaInput;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.ViaSpec;
import org.eclipse.elk.alg.libavoid.server.LibavoidServerException;
import org.eclipse.elk.graph.ElkEdge;
import org.eclipse.elk.graph.ElkNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

import static io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaFeasibilitySpikeTest.outcome;
import static io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaFeasibilitySpikeTest.print;
import static io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaVerificationSpikeTest.A_EAST;
import static io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaVerificationSpikeTest.B_WEST;
import static io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaVerificationSpikeTest.NODE_A;
import static io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaVerificationSpikeTest.NODE_B;
import static io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaVerificationSpikeTest.THROUGH_RIGHT;
import static io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaVerificationSpikeTest.describe;
import static io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaVerificationSpikeTest.p;
import static io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaVerificationSpikeTest.spec;
import static io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaVerificationSpikeTest.via;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 計画 09a-7 の実プロセスでの調査。AUTO・正常な VIA・通過不能な VIA・FIXED の混在で、失敗の切り分け (入力順、
 * 事前除外の前後、模擬応答) と再現性 (10×10 の VIA 混在、同一 JVM で各 10 回) を確認する。結果書は
 * docs/plans/09a-via-review.md。
 *
 * <p>09b-3 (B06〜B10) は AUTO と VIA を混在させた入力列 ({@code runOrdered}) で元の順序を確かめ、09b-4 (B11〜B14) は
 * 生成 ID が利用者の ID と衝突したときに内部で別名にして元の ID で結果を返すことを確かめる。結果書は
 * docs/plans/09b-via-review.md。09・09a の「生成 ID が衝突すれば起動しない」試験は新契約の試験に置き換えた。
 */
@Tag("integration")
class ViaMixedSpikeTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final Obstacle LABEL = new Obstacle("GTW-001002.label", new Rect(190, 94, 120, 32), 4);
    private static final List<RoutingShape> LABELED = List.of(NODE_A, NODE_B, LABEL);
    private static final RouteRequest F1 = new RouteRequest(new EdgeId("F1"), A_EAST, B_WEST);
    private static final ViaSpec V2 = spec(DummyShape.VERTICAL_LINE, via("V2", A_EAST, B_WEST, p(250, 60)), THROUGH_RIGHT);
    /** ラベル本体の内部。どの向きでも通れない。 */
    private static final ViaSpec V3_BAD = spec(DummyShape.VERTICAL_LINE, via("V3", A_EAST, B_WEST, p(250, 110)), THROUGH_RIGHT);
    private static final Polyline FIXED_ROUTE = Polyline.of(p(100, 110), p(143, 110), p(143, 200), p(357, 200), p(357, 110), p(400, 110));
    private static final FixedRoute F4 = new FixedRoute(new EdgeId("F4"), FIXED_ROUTE);

    // ---- 混在と入力順 ----

    @Test
    void 混在_AUTO_正常VIA_通過不能VIA_FIXED_入力順を交互に() {
        Map<String, String> rows = new LinkedHashMap<>();
        // 元の入力順を V2 → F1 → V3 (VIA → AUTO → VIA) とし、逆も試す。この 09a の入口は VIA と AUTO を別々に受け、
        // それぞれ入力順を保つ。表示の「[V2, F1, V3]」は呼び出し元からは渡されていない (交互順は 09b-3 の B06〜B08 で
        // runOrdered により確認)。結果は元の辺ごとに 1 件
        for (boolean badFirst : new boolean[] {false, true}) {
            List<ViaSpec> vias = badFirst ? List.of(V3_BAD, V2) : List.of(V2, V3_BAD);
            // 起動前検査あり (既定)。通過不能な V3 は仮想要素ごとグラフから除外され、残りを配線する
            RunResult excluded = ViaCandidateA.run(LABELED, vias, List.of(F1), List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
            // 比較対象。起動前検査なし (09 の実測)。V3 の区間もグラフに入る
            RunResult included = ViaCandidateA.run(LABELED, vias, List.of(F1), List.of(F4),
                    Options.graph(DummyShape.VERTICAL_LINE).withoutPreflight(), TIMEOUT);

            String order = badFirst ? "[V3, F1, V2]" : "[V2, F1, V3]";
            rows.put(order + " preflight", summary(excluded));
            rows.put(order + " no preflight (09)", summary(included));
            // 元の辺ごとに 1 件、入力順。VIA は VIA の順、AUTO は AUTO の順。仮の ID は外へ出ない
            assertEquals(vias.stream().map(s -> s.edge().edgeId()).toList(),
                    excluded.viaEdges().stream().map(e -> e.spec().edge().edgeId()).toList());
            assertEquals(List.of(new EdgeId("F1")), excluded.autoResults().stream().map(RouteResult::edgeId).toList());
            assertEquals(vias.size() + 1, excluded.viaEdges().size() + excluded.autoResults().size(), "AUTO 1 + VIA 2 = 3 件");
            List<String> ids = new ArrayList<>();
            excluded.viaEdges().forEach(e -> ids.add(e.spec().edge().edgeId().value()));
            excluded.autoResults().forEach(r -> ids.add(r.edgeId().value()));
            for (String id : ids) {
                assertFalse(id.startsWith("__via__"), id);
                assertFalse(id.contains("#"), id);
            }
            // 通過不能な V3 だけが失敗。起動前に拒否され (区間なし)、V2 と F1 は成功する
            EdgeReport v3 = excluded.viaEdges().stream().filter(e -> e.spec().edge().edgeId().value().equals("V3")).findFirst().orElseThrow();
            EdgeReport v2 = excluded.viaEdges().stream().filter(e -> e.spec().edge().edgeId().value().equals("V2")).findFirst().orElseThrow();
            assertEquals(Status.INPUT_CONTRADICTION, v3.outcome().status());
            assertTrue(v3.outcome().beforeLaunch());
            assertTrue(v3.segments().isEmpty(), "仮想要素ごとグラフから除外するので区間がない");
            assertTrue(v3.outcome().detail().contains("GTW-001002.label"));
            assertEquals(Status.OK, v2.outcome().status(), () -> describe(excluded, v2));
            assertInstanceOf(RouteResult.Routed.class, excluded.autoResults().get(0));
            assertEquals(1, excluded.processStarts(), "残りの辺を 1 グラフで配線 (起動 1 回)");
            assertEquals(3 + 1, excluded.requests().get(0).shapes().size(), "元の図形 3 + V2 の仮想要素 1 (V3 の分はない)");
            assertEquals(3, excluded.requests().get(0).edges().size(), "F1 + V2 の 2 区間");
            // 比較対象 (検査なし) では V3 の 2 区間がグラフに入り、探索のあと再検証で拒否される (09 の V11 と同じ)
            EdgeReport v3Included = included.viaEdges().stream().filter(e -> e.spec().edge().edgeId().value().equals("V3")).findFirst().orElseThrow();
            assertEquals(Status.INPUT_CONTRADICTION, v3Included.outcome().status());
            assertFalse(v3Included.outcome().beforeLaunch());
            assertEquals(2, v3Included.segments().size(), "2 区間とも応答がある");
            assertEquals(List.of("GTW-001002.label"), v3Included.reverify().crossedIds());
            assertEquals(4 + 1, included.requests().get(0).shapes().size(), "元の図形 3 + 仮想要素 2");
            assertEquals(1 + 4, included.requests().get(0).edges().size(), "F1 + V2 の 2 区間 + V3 の 2 区間");
            // 除外の前後で V2 と F1 の経路を比べる (対照)
            rows.put(order + " V2 route preflight vs no preflight", ViaCandidateA.describePoints(v2.joined()) + " | " + ViaCandidateA.describePoints(v2In(included).joined()));
            rows.put(order + " F1 route preflight vs no preflight", outcome(excluded.autoResults().get(0)) + " | " + outcome(included.autoResults().get(0)));
            // FIXED は fixedRoutes に渡され、点列は変わらない。試作の経路を通さない
            assertEquals(List.of(F4), excluded.requests().get(0).fixedRoutes(), "固定経路は要求にそのまま渡す");
            assertEquals(List.of(F4), included.requests().get(0).fixedRoutes());
            assertEquals(FIXED_ROUTE, F4.route());
            assertEquals(6, F4.route().points().size());
            assertEquals(ElkGraphMapper.shapeBufferDistance(LABELED), excluded.buffer());
        }
        // すべての VIA が起動前検査で拒否され、AUTO もなければ起動 0 回。ルーターに要求を渡さない
        RunResult allRejected = ViaCandidateA.run(LABELED, List.of(V3_BAD), List.of(), List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        rows.put("all rejected", summary(allRejected));
        assertEquals(0, allRejected.processStarts(), "全辺が事前拒否なら起動 0 回");
        assertTrue(allRejected.requests().isEmpty());
        assertEquals(1, allRejected.viaEdges().size());
        assertEquals(Status.INPUT_CONTRADICTION, allRejected.viaEdges().get(0).outcome().status());
        assertFalse(allRejected.graphFailed(), "制約違反・方式未対応と、グラフ全体の失敗は別");
        assertEquals(RoutingResult.Completed.class, allRejected.graphResult().getClass());
        // AUTO だけ残れば AUTO のために 1 回だけ起動する
        RunResult autoOnly = ViaCandidateA.run(LABELED, List.of(V3_BAD), List.of(F1), List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        assertEquals(1, autoOnly.processStarts());
        assertEquals(3, autoOnly.requests().get(0).shapes().size(), "仮想要素はない");
        print("09a-7 mixed", rows);
    }

    private static EdgeReport v2In(RunResult run) {
        return run.viaEdges().stream().filter(e -> e.spec().edge().edgeId().value().equals("V2")).findFirst().orElseThrow();
    }

    // ---- 09b-3 AUTO と VIA の入力順を一つの列で検証する ----

    /** (250,140)。ラベルの余白 (下端 130) の外で、A・B の直線 (y=110) より 30px 下。もう一つの正常な VIA。 */
    private static final ViaSpec V5 = spec(DummyShape.VERTICAL_LINE, via("V5", A_EAST, B_WEST, p(250, 140)), THROUGH_RIGHT);

    /** 結果の列を「ID:状態」に並べる。返った列のまま比べ、試験側で並べ替えない。 */
    private static List<String> described(RunResult run) {
        return run.results().stream().map(ItemResult::describe).toList();
    }

    /** 正常な VIA は OK、事前拒否の VIA は起動前の INPUT_CONTRADICTION、AUTO は Routed か。 */
    private static void assertItem(ItemResult item, Status viaStatus, boolean beforeLaunch, boolean autoRouted) {
        if (viaStatus != null) {
            assertEquals(viaStatus, item.via().outcome().status(), item.describe());
            assertEquals(beforeLaunch, item.via().outcome().beforeLaunch());
            assertEquals(beforeLaunch, item.via().segments().isEmpty(), "起動前拒否なら区間がない");
        } else {
            assertEquals(autoRouted, item.auto() instanceof RouteResult.Routed, item.describe());
        }
    }

    /** B06〜B08。AUTO と VIA を交互に並べた元の順序で、各辺に 1 件の結果を返す。実プロセス。 */
    @Test
    void B06_B08_AUTO_とVIA_を交互に並べた入力順で各辺に1件の結果を返す() {
        record Order(String id, List<Input> inputs, List<String> expected) {
        }
        List<Order> orders = List.of(
                new Order("B06", List.of(new ViaInput(V2), new AutoInput(F1), new ViaInput(V3_BAD)),
                        List.of("V2:OK", "F1=Routed", "V3:INPUT_CONTRADICTION")),
                new Order("B07", List.of(new ViaInput(V3_BAD), new AutoInput(F1), new ViaInput(V2)),
                        List.of("V3:INPUT_CONTRADICTION", "F1=Routed", "V2:OK")),
                new Order("B08", List.of(new AutoInput(F1), new ViaInput(V2), new ViaInput(V3_BAD)),
                        List.of("F1=Routed", "V2:OK", "V3:INPUT_CONTRADICTION")));
        Map<String, String> rows = new LinkedHashMap<>();
        List<Polyline> routes = new ArrayList<>();
        for (Order order : orders) {
            RunResult run = ViaCandidateA.runOrdered(LABELED, order.inputs(), List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
            rows.put(order.id() + " " + run.describeResults(), ViaVerificationSpikeTest.describeRequest(run) + " | " + summary(run));

            // 元の入力ごとに 1 件、入力順。VIA の区間化・事前除外・分類順が変わっても、最後に元の列をたどって組み立てる
            assertEquals(order.expected(), described(run), order.id());
            assertEquals(order.inputs(), run.results().stream().map(ItemResult::input).toList(), "各結果は元の入力を指す");
            assertEquals(order.inputs(), run.inputs());
            assertEquals(3, run.viaEdges().size() + run.autoResults().size(), "調査用の報告は VIA 2 + AUTO 1");
            assertEquals(order.inputs().stream().filter(ViaInput.class::isInstance).map(Input::edgeId).toList(),
                    run.viaEdges().stream().map(e -> e.spec().edge().edgeId()).toList(), "調査用の VIA 報告も入力順");
            assertEquals(List.of(new EdgeId("F1")), run.autoResults().stream().map(RouteResult::edgeId).toList());

            // V2 は成功。V3 は起動前に拒否され、区間がない。F1 は配線される
            assertItem(run.results().get(order.inputs().indexOf(new ViaInput(V2))), Status.OK, false, false);
            assertItem(run.results().get(order.inputs().indexOf(new ViaInput(V3_BAD))), Status.INPUT_CONTRADICTION, true, false);
            assertItem(run.results().get(order.inputs().indexOf(new AutoInput(F1))), null, false, true);
            EdgeReport v3 = run.results().get(order.inputs().indexOf(new ViaInput(V3_BAD))).via();
            assertTrue(v3.outcome().detail().contains("GTW-001002.label"));

            // 実際に送った要求。V3 の仮想要素と区間はグラフにない。FIXED は要求に含まれ、点列は変わらない。起動は 1 回
            assertEquals(1, run.processStarts(), "残りの辺を 1 グラフで配線 (起動 1 回)");
            assertEquals(1, run.requests().size());
            RoutingRequest request = run.requests().get(0);
            assertEquals(List.of("A", "B", "GTW-001002.label", "__via__V2#0"), request.shapes().stream().map(RoutingShape::diagnosticId).toList(),
                    "V3 の仮想要素は送られない");
            assertEquals(List.of("F1", "V2#0", "V2#1"), request.edges().stream().map(e -> e.edgeId().value()).toList(),
                    "V3 の区間は送られない。仮の区間 ID は要求にだけ現れる");
            assertEquals(List.of(F4), request.fixedRoutes());
            assertEquals(FIXED_ROUTE, request.fixedRoutes().get(0).route());
            assertEquals(6, request.fixedRoutes().get(0).route().points().size());
            assertEquals(List.of(F4), run.fixedRoutes());
            assertFalse(run.graphFailed());
            // 経路は入力順によらない (同じ 3 辺を別の順で渡しても同じ点列)
            routes.add(run.results().get(order.inputs().indexOf(new ViaInput(V2))).via().joined());
            routes.add(((RouteResult.Routed) run.results().get(order.inputs().indexOf(new AutoInput(F1))).auto()).route());
        }
        assertEquals(routes.get(0), routes.get(2), "V2 の点列は入力順によらない");
        assertEquals(routes.get(1), routes.get(3), "F1 の点列は入力順によらない");

        // 結果の組み立ては写像の順序に依存しない。写像を逆順にして組み立て直しても同じ列になる
        RunResult b06 = ViaCandidateA.runOrdered(LABELED, orders.get(0).inputs(), List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        Map<EdgeId, EdgeReport> viaReports = new LinkedHashMap<>();
        Map<EdgeId, RouteResult> autoById = new LinkedHashMap<>();
        for (ItemResult item : Lists.reverse(b06.results())) {
            if (item.via() != null) {
                viaReports.put(item.edgeId(), item.via());
            } else {
                autoById.put(item.edgeId(), item.auto());
            }
        }
        assertEquals(b06.results(), ViaCandidateA.assemble(orders.get(0).inputs(), viaReports, autoById));
        assertEquals(List.of("V2:OK", "F1=Routed", "V3:INPUT_CONTRADICTION"),
                ViaCandidateA.assemble(orders.get(0).inputs(), viaReports, autoById).stream().map(ItemResult::describe).toList());
        print("09b-3 B06-B08 mixed order", rows);
    }

    /** テスト側のユーティリティ。リストを逆順にする。 */
    private static final class Lists {
        static <T> List<T> reverse(List<T> list) {
            List<T> copy = new ArrayList<>(list);
            java.util.Collections.reverse(copy);
            return copy;
        }
    }

    /** B09。正常 VIA → 正常 AUTO → 別の正常 VIA。模擬応答で ELK グラフの辺 (生の経路) の返却順を逆転させても元の順序。 */
    @Test
    void B09_正常なVIA_AUTO_VIA_はすべて成功し_返却順を逆転させても元の順序() {
        List<Input> inputs = List.of(new ViaInput(V2), new AutoInput(F1), new ViaInput(V5));
        // 配線のあとに ELK グラフの辺の並びを逆転させる。生の経路の読み取り順 (readRawRoutes) が逆になる
        UnaryOperator<ElkLayoutInvoker> reversedResponse = inner -> root -> {
            inner.layout(root);
            List<ElkEdge> reversed = new ArrayList<>(root.getContainedEdges());
            java.util.Collections.reverse(reversed);
            root.getContainedEdges().clear();
            root.getContainedEdges().addAll(reversed);
        };
        RunResult plain = ViaCandidateA.runOrdered(LABELED, inputs, List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        RunResult reversed = ViaCandidateA.runOrdered(LABELED, inputs, List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT, reversedResponse);
        Map<String, String> rows = new LinkedHashMap<>();
        rows.put("plain", plain.describeResults() + " | " + summary(plain));
        rows.put("reversed response", reversed.describeResults() + " | " + summary(reversed));
        rows.put("plain V2 / V5", ViaCandidateA.describePoints(plain.results().get(0).via().joined()) + " | "
                + ViaCandidateA.describePoints(plain.results().get(2).via().joined()));
        rows.put("reversed V2 / V5", ViaCandidateA.describePoints(reversed.results().get(0).via().joined()) + " | "
                + ViaCandidateA.describePoints(reversed.results().get(2).via().joined()));
        rows.put("request edge order", ViaVerificationSpikeTest.describeRequest(plain));

        for (RunResult run : List.of(plain, reversed)) {
            assertEquals(List.of("V2:OK", "F1=Routed", "V5:OK"), described(run));
            assertEquals(List.of(new EdgeId("V2"), new EdgeId("F1"), new EdgeId("V5")), run.results().stream().map(ItemResult::edgeId).toList());
            assertTrue(run.results().stream().allMatch(ItemResult::ok), run.describeResults());
            assertEquals(1, run.processStarts());
            assertFalse(run.graphFailed());
        }
        // 返却順を逆転させても、各辺の点列と結果の順序は同じ
        for (int i = 0; i < inputs.size(); i++) {
            ItemResult a = plain.results().get(i);
            ItemResult b = reversed.results().get(i);
            assertEquals(a.edgeId(), b.edgeId());
            if (a.via() != null) {
                assertEquals(a.via().joined(), b.via().joined());
                assertEquals(a.via().segments().size(), b.via().segments().size());
                assertEquals(a.via().segments().stream().map(s -> s.raw()).toList(), b.via().segments().stream().map(s -> s.raw()).toList(),
                        "生の経路も同じ");
            } else {
                assertEquals(((RouteResult.Routed) a.auto()).route(), ((RouteResult.Routed) b.auto()).route());
            }
        }
        print("09b-3 B09 reversed response", rows);
    }

    /** B10。事前拒否 VIA → AUTO → 正常 VIA でグラフ失敗を模擬。全体の失敗だけを返す。 */
    @Test
    void B10_事前拒否とグラフ失敗が同時に起きたら全体の失敗だけを返す() {
        List<Input> inputs = List.of(new ViaInput(V3_BAD), new AutoInput(F1), new ViaInput(V2));
        Map<String, String> rows = new LinkedHashMap<>();
        record Mock(String id, UnaryOperator<ElkLayoutInvoker> decorator, RoutingFailureKind kind, Duration timeout) {
        }
        List<Mock> mocks = List.of(
                new Mock("abnormal exit", inner -> root -> {
                    throw new LibavoidServerException("Libavoid error: libavoid-server: orthogonal.cpp:1561: Assertion 'result.second' failed. "
                            + "Process terminated with exit value 134");
                }, RoutingFailureKind.ABNORMAL_EXIT, TIMEOUT),
                new Mock("timeout", inner -> root -> {
                    try {
                        Thread.sleep(250); // 期限 100ms を超えてから「No output」の例外
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    throw new LibavoidServerException("No output from the Libavoid process. The process might have crashed.");
                }, RoutingFailureKind.TIMEOUT, Duration.ofMillis(100)),
                new Mock("protocol error (segment dropped)", inner -> root -> {
                    inner.layout(root);
                    for (ElkEdge edge : root.getContainedEdges()) {
                        if ("V2#1".equals(edge.getIdentifier())) {
                            edge.getSections().clear();
                        }
                    }
                }, RoutingFailureKind.PROTOCOL_ERROR, TIMEOUT));
        for (Mock mock : mocks) {
            RunResult run = ViaCandidateA.runOrdered(LABELED, inputs, List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), mock.timeout(),
                    mock.decorator());
            rows.put(mock.id(), "graph=" + ((RoutingResult.Failed) run.graphResult()).kind() + " | results=" + run.describeResults()
                    + " | via=[" + run.viaEdges().stream().map(e -> e.spec().edge().edgeId().value() + ":" + e.outcome().status()).toList()
                    + "] auto=" + run.autoResults().size() + " | notes=" + run.notes());
            // グラフ単位の分類を保持し、公開を想定した個別結果 (成功も「結果なし」も) は返さない
            assertEquals(mock.kind(), ((RoutingResult.Failed) run.graphResult()).kind());
            assertTrue(run.graphFailed());
            assertTrue(run.results().isEmpty(), "全体の失敗だけを返す");
            assertTrue(run.autoResults().isEmpty());
            // 調査用の報告には、事前拒否 (INPUT_CONTRADICTION、区間なし) とグラフ失敗 (GRAPH_FAILED) が残る
            assertEquals(List.of(Status.INPUT_CONTRADICTION, Status.GRAPH_FAILED),
                    run.viaEdges().stream().map(e -> e.outcome().status()).toList());
            assertTrue(run.viaEdges().get(0).outcome().beforeLaunch());
            assertTrue(run.viaEdges().get(0).segments().isEmpty());
            assertTrue(run.viaEdges().get(1).outcome().detail().startsWith(mock.kind().name()));
            assertTrue(run.viaEdges().get(1).segments().isEmpty());
            assertTrue(run.notes().stream().anyMatch(n -> n.contains("V3") && n.contains("同時")), "事前拒否と同時に起きたことを記録");
            assertEquals(List.of(F4), run.fixedRoutes());
        }
        // 模擬応答のうちプロセスを起動するもの (区間欠落) は起動 1 回。例外を投げるものは起動しない
        print("09b-3 B10 pre-rejection + graph failure", rows);
    }

    /** 処理対象がすべて事前拒否なら起動 0 回で完了し、各失敗を入力順で返す。固定経路を含む場合も内容は不変。 */
    @Test
    void すべて事前拒否のときは起動0回で失敗を入力順に返す_固定経路を含む() {
        ViaSpec v3Second = spec(DummyShape.VERTICAL_LINE, via("V6", A_EAST, B_WEST, p(300, 110)), THROUGH_RIGHT);
        List<Input> inputs = List.of(new ViaInput(v3Second), new ViaInput(V3_BAD));
        RunResult run = ViaCandidateA.runOrdered(LABELED, inputs, List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);

        assertEquals(List.of("V6:INPUT_CONTRADICTION", "V3:INPUT_CONTRADICTION"), described(run), "各失敗を入力順で");
        assertEquals(0, run.processStarts(), "起動 0 回");
        assertTrue(run.requests().isEmpty(), "ルーターに要求を渡さない");
        assertFalse(run.graphFailed(), "制約違反・方式未対応と、グラフ全体の失敗は別");
        assertEquals(RoutingResult.Completed.class, run.graphResult().getClass());
        // 固定経路を含む場合も、FIXED の ID・点列は不変で結果には含まれない
        assertEquals(List.of(F4), run.fixedRoutes());
        assertEquals(FIXED_ROUTE, run.fixedRoutes().get(0).route());
        assertEquals(2, run.results().size());
        assertTrue(run.results().stream().noneMatch(ItemResult::ok));
        System.out.println("via 09b-3 all rejected: " + run.describeResults() + " starts=" + run.processStarts());
    }

    static String summary(RunResult run) {
        StringBuilder sb = new StringBuilder();
        sb.append("starts=").append(run.processStarts());
        sb.append(" results=[").append(run.describeResults()).append(']');
        sb.append(" via=[");
        run.viaEdges().forEach(e -> sb.append(e.spec().edge().edgeId().value()).append(':').append(e.outcome().status()).append(' '));
        sb.append("] auto=[");
        run.autoResults().forEach(r -> sb.append(r.edgeId().value()).append('=').append(r instanceof RouteResult.Routed ? "Routed" : "Failed").append(' '));
        sb.append("] graph=").append(run.graphResult() instanceof RoutingResult.Failed f ? f.kind() : "Completed");
        sb.append(' ').append(run.nanos() / 1_000_000).append("ms");
        return sb.toString();
    }

    // ---- 共有必須点・再訪・始終点との一致・ID の衝突 ----

    @Test
    void 別の辺が同じ必須点を共有する_重複入力として拒否しない() {
        // E1 は水平 (A の EAST → B の WEST)、E2 は垂直 (T の SOUTH (250,−100) → U の NORTH (250,300))。両方が (250,110) を通る
        Node top = new Node(new NodeId("T"), new Rect(220, -200, 60, 100), 0);
        Node bottom = new Node(new NodeId("U"), new Rect(220, 300, 60, 100), 0);
        List<RoutingShape> shapes = List.of(NODE_A, NODE_B, top, bottom);
        ViaEdge e1 = via("E1", A_EAST, B_WEST, p(250, 110));
        ViaEdge e2 = via("E2", new Endpoint(new NodeId("T"), new Point(250, -100), Side.SOUTH),
                new Endpoint(new NodeId("U"), new Point(250, 300), Side.NORTH), p(250, 110));
        ViaSpec s1 = new ViaSpec(e1, ViaCandidateA.axisSides(e1), List.of(DummyShape.VERTICAL_LINE));
        ViaSpec s2 = new ViaSpec(e2, ViaCandidateA.axisSides(e2), List.of(DummyShape.HORIZONTAL_LINE));
        Map<String, String> rows = new LinkedHashMap<>();

        RunResult run = ViaCandidateA.run(shapes, List.of(s1, s2), List.of(), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);

        rows.put("shared via E1", describe(run, run.viaEdges().get(0)));
        rows.put("shared via E2", describe(run, run.viaEdges().get(1)));
        rows.put("shared via request", ViaVerificationSpikeTest.describeRequest(run));
        print("09a-7 shared via", rows);
        assertEquals(1, run.processStarts());
        assertEquals(2, run.viaEdges().size());
        for (EdgeReport report : run.viaEdges()) {
            // 共有点を機械的に重複入力とみなさない。起動前検査は INPUT_CONTRADICTION を返さない
            assertFalse(report.outcome().status() == Status.INPUT_CONTRADICTION, report.outcome().detail());
            assertFalse(report.outcome().status() == Status.UNSUPPORTED_DUMMY, report.outcome().detail());
        }
        assertEquals(4 + 2, run.requests().get(0).shapes().size(), "仮想要素は辺ごとに別 (__via__E1#0 と __via__E2#0)");
        assertEquals(List.of("A", "B", "T", "U", "__via__E1#0", "__via__E2#0"),
                run.requests().get(0).shapes().stream().map(RoutingShape::diagnosticId).toList());
    }

    @Test
    void 同じ辺の非連続の再訪_始点との一致_は入力としては拒否せず結果を記録する() {
        List<RoutingShape> shapes = List.of(NODE_A, NODE_B);
        Map<String, String> rows = new LinkedHashMap<>();
        // (200,110) → (250,60) → (250,110)。最後の点は 1 番目の点と同じではないが、辺は (250,110) を 1 度しか通らない。
        // 代わりに (200,110) → (250,60) → (200,110) とし、(200,110) を非連続に再訪する
        ViaEdge revisit = via("V", A_EAST, B_WEST, p(200, 110), p(250, 60), p(200, 110));
        ViaSpec revisitSpec = new ViaSpec(revisit, ViaCandidateA.axisSides(revisit), java.util.Collections.nCopies(3, DummyShape.VERTICAL_LINE));
        RunResult revisitRun = ViaCandidateA.run(shapes, List.of(revisitSpec), List.of(), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        EdgeReport revisitReport = revisitRun.viaEdges().get(0);
        rows.put("non-consecutive revisit " + revisitSpec.describe(), describe(revisitRun, revisitReport)
                + (revisitReport.joined() == null ? "" : " | overlap " + SelfOverlapAnalyzer.analyze(revisitReport.joined()).summary()));
        assertEquals(1, revisitRun.processStarts());
        assertFalse(revisitReport.outcome().status() == Status.INPUT_CONTRADICTION, "再訪を重複入力として事前拒否しない");

        // 始点との一致 (100,110)。主軸規則は W>E。09 の V09 と同じく A を一周してピンに入り、再検証で拒否される
        ViaEdge atSource = via("V", A_EAST, B_WEST, p(100, 110));
        ViaSpec atSourceSpec = new ViaSpec(atSource, ViaCandidateA.axisSides(atSource), List.of(DummyShape.VERTICAL_LINE));
        RunResult sourceRun = ViaCandidateA.run(shapes, List.of(atSourceSpec), List.of(), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        EdgeReport sourceReport = sourceRun.viaEdges().get(0);
        rows.put("via at source port " + atSourceSpec.describe(), describe(sourceRun, sourceReport));
        assertEquals(Status.REVERIFY_FAILED, sourceReport.outcome().status());
        assertEquals(List.of("A"), sourceReport.reverify().crossedIds());
        // 終点との一致 (400,110)。主軸規則は W>E なので、東のピン (400.5) から出て B を一周して西から入り直す。
        // 再検証で B への再侵入として拒否される (09 の V09 は W>W で第 2 区間が長さ 0 として EMPTY_SEGMENT)
        ViaEdge atTarget = via("V", A_EAST, B_WEST, p(400, 110));
        RunResult targetRun = ViaCandidateA.run(shapes, List.of(new ViaSpec(atTarget, ViaCandidateA.axisSides(atTarget), List.of(DummyShape.VERTICAL_LINE))),
                List.of(), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        EdgeReport targetReport = targetRun.viaEdges().get(0);
        rows.put("via at target port " + targetReport.spec().describe(), describe(targetRun, targetReport));
        assertEquals(Status.REVERIFY_FAILED, targetReport.outcome().status());
        assertEquals(List.of("B"), targetReport.reverify().crossedIds());
        print("09a-7 revisit and endpoint coincidence", rows);
    }

    // ---- 09b-4 生成 ID の衝突を内部で解消する ----
    // 09・09a の試験「仮の ID が利用者の ID (AUTO・FIXED・図形) と衝突したら起動しない」は、変更理由を明記して
    // 以下の新契約の試験 (B11〜B14、元の入力の重複の拒否) に置き換えた。理由: 生成 ID が 1 つ衝突すると全 VIA が
    // ID_COLLISION になり、正常な AUTO の結果も消えていた。利用者が有効な ID を選んだことだけで配線を失敗させない。

    private static final EdgeId V2_ID = new EdgeId("V2");
    private static final EdgeId V5_ID = new EdgeId("V5");

    private static List<String> shapeIds(RunResult run) {
        return run.requests().get(0).shapes().stream().map(RoutingShape::diagnosticId).toList();
    }

    private static List<String> edgeIds(RunResult run) {
        return run.requests().get(0).edges().stream().map(e -> e.edgeId().value()).toList();
    }

    private static Polyline viaRoute(RunResult run, EdgeId id) {
        return run.results().stream().filter(r -> r.edgeId().equals(id)).findFirst().orElseThrow().via().joined();
    }

    private static Polyline autoRoute(RunResult run, EdgeId id) {
        return ((RouteResult.Routed) run.results().stream().filter(r -> r.edgeId().equals(id)).findFirst().orElseThrow().auto()).route();
    }

    /** B11。VIA の ID が V2、AUTO の ID が V2#0 (V2 の区間 0 の既定の内部 ID と同じ)。対照は AUTO の ID が F9。 */
    @Test
    void B11_生成IDがAUTOのIDと衝突したら区間だけ別名にして両辺を元のIDで成功させる() {
        Map<String, String> rows = new LinkedHashMap<>();
        List<Polyline> routes = new ArrayList<>();
        for (boolean collision : new boolean[] {false, true}) {
            RouteRequest auto = new RouteRequest(new EdgeId(collision ? "V2#0" : "F9"), A_EAST, B_WEST);
            RunResult run = ViaCandidateA.runOrdered(LABELED, List.of(new ViaInput(V2), new AutoInput(auto)), List.of(F4),
                    Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
            String label = collision ? "collision" : "control  ";
            rows.put(label + " results", run.describeResults() + " | " + summary(run));
            rows.put(label + " request", ViaVerificationSpikeTest.describeRequest(run) + " | renamed=" + run.plan().renamed());
            rows.put(label + " routes", ViaCandidateA.describePoints(viaRoute(run, V2_ID)) + " | " + ViaCandidateA.describePoints(autoRoute(run, auto.edgeId())));

            // 両辺とも元の ID で成功し、結果は入力順
            assertEquals(List.of("V2:OK", auto.edgeId().value() + "=Routed"), described(run));
            assertEquals(List.of(V2_ID, auto.edgeId()), run.results().stream().map(ItemResult::edgeId).toList());
            assertEquals(1, run.processStarts(), "衝突しても起動する");
            assertFalse(run.graphFailed());
            // 実際に送った要求。AUTO は元の ID のまま。V2 の区間 0 は別名、区間 1 と仮想要素はそのまま
            assertEquals(List.of(auto.edgeId().value(), collision ? "V2#0~1" : "V2#0", "V2#1"), edgeIds(run));
            assertEquals(List.of("A", "B", "GTW-001002.label", "__via__V2#0"), shapeIds(run));
            assertEquals(List.of(F4), run.requests().get(0).fixedRoutes());
            // 対応表。区間は元の辺 ID と区間番号で引く
            assertEquals(new EdgeId(collision ? "V2#0~1" : "V2#0"), run.plan().segmentIds().get(new SegmentKey(V2_ID, 0)));
            assertEquals(new EdgeId("V2#1"), run.plan().segmentIds().get(new SegmentKey(V2_ID, 1)));
            assertEquals(new NodeId("__via__V2#0"), run.plan().dummyIds().get(new DummyKey(V2_ID, 0)));
            assertEquals(collision ? List.of("区間 V2#0 → V2#0~1") : List.of(), run.plan().renamed());
            // 復元結果。区間の ID は報告に論理名で現れ、仮の区間 ID は結果の ID に現れない
            assertTrue(run.results().stream().noneMatch(r -> r.edgeId().value().contains("~")));
            assertEquals(collision ? List.of("V2#0 → V2#0~1", "V2#1") : List.of("V2#0", "V2#1"),
                    run.viaEdges().get(0).segments().stream().map(s -> s.segment().label()).toList(),
                    "別名のときは「既定 → 別名」を記録する");
            routes.add(viaRoute(run, V2_ID));
            routes.add(autoRoute(run, auto.edgeId()));
        }
        // ID 以外の図形・経路条件はそろえてある。別名は経路に影響しない
        assertEquals(routes.get(0), routes.get(2), "V2 の点列は対照と同じ");
        assertEquals(routes.get(1), routes.get(3), "AUTO の点列は対照と同じ");
        print("09b-4 B11 segment id vs AUTO id", rows);
    }

    /** B12。図形 ID が __via__V2#0 (仮想要素の既定の内部 ID と同じ)、FIXED の ID が V2#1 (区間 1 の既定の内部 ID と同じ)。 */
    @Test
    void B12_生成IDが図形とFIXEDのIDと衝突したら仮IDを別名にして図形とFIXEDは不変にする() {
        Map<String, String> rows = new LinkedHashMap<>();
        List<Polyline> routes = new ArrayList<>();
        for (boolean collision : new boolean[] {false, true}) {
            Node userShape = new Node(new NodeId(collision ? "__via__V2#0" : "X9"), new Rect(600, 600, 10, 10), 0);
            FixedRoute fixed = new FixedRoute(new EdgeId(collision ? "V2#1" : "F8"), FIXED_ROUTE);
            RunResult run = ViaCandidateA.runOrdered(List.of(NODE_A, NODE_B, userShape), List.of(new ViaInput(V2)), List.of(fixed),
                    Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
            String label = collision ? "collision" : "control  ";
            rows.put(label + " results", run.describeResults() + " | " + summary(run));
            rows.put(label + " request", ViaVerificationSpikeTest.describeRequest(run) + " | renamed=" + run.plan().renamed());
            rows.put(label + " route", ViaCandidateA.describePoints(viaRoute(run, V2_ID)));

            assertEquals(List.of("V2:OK"), described(run));
            assertEquals(1, run.processStarts());
            // 図形の ID は不変。仮想要素だけ別名になり、衝突しない
            assertEquals(List.of("A", "B", userShape.id().value(), collision ? "__via__V2#0~1" : "__via__V2#0"), shapeIds(run));
            assertEquals(List.of(NODE_A, NODE_B, userShape), run.originalShapes(), "元の図形はそのまま");
            assertEquals(new NodeId(collision ? "__via__V2#0~1" : "__via__V2#0"), run.plan().dummyIds().get(new DummyKey(V2_ID, 0)));
            // FIXED の ID は区間に使わない。FIXED の ID・点列は不変で、結果には含まれない
            assertEquals(List.of("V2#0", collision ? "V2#1~1" : "V2#1"), edgeIds(run));
            assertEquals(new EdgeId(collision ? "V2#1~1" : "V2#1"), run.plan().segmentIds().get(new SegmentKey(V2_ID, 1)));
            assertEquals(List.of(fixed), run.requests().get(0).fixedRoutes());
            assertEquals(FIXED_ROUTE, run.requests().get(0).fixedRoutes().get(0).route());
            assertEquals(List.of(fixed), run.fixedRoutes());
            assertEquals(1, run.results().size());
            assertEquals(collision ? List.of("仮想要素 __via__V2#0 → __via__V2#0~1", "区間 V2#1 → V2#1~1") : List.of(), run.plan().renamed());
            routes.add(viaRoute(run, V2_ID));
        }
        assertEquals(routes.get(0), routes.get(1), "V2 の点列は対照と同じ");
        print("09b-4 B12 shape id and FIXED id", rows);
    }

    /** B13。最初の代替名も予約済み。複数の VIA を同時に指定。同一入力を 10 回変換して対応表と結果順が一致。 */
    @Test
    void B13_最初の代替名も予約済みなら再採番し_同一入力の変換は常に同じ対応表になる() {
        // 図形 __via__V2#0 (V2 の仮想要素の既定) と __via__V2#0~1 (最初の代替名) を利用者が使っている → 仮想要素は ~2
        Node first = new Node(new NodeId("__via__V2#0"), new Rect(600, 600, 10, 10), 0);
        Node alternative = new Node(new NodeId("__via__V2#0~1"), new Rect(600, 620, 10, 10), 0);
        List<RoutingShape> shapes = List.of(NODE_A, NODE_B, first, alternative);
        // 複数の VIA (V2、V5) と、AUTO の ID V2#0 (V2 の区間 0 の既定)、FIXED の ID __via__V5#0 (V5 の仮想要素の既定)
        List<Input> inputs = List.of(new ViaInput(V2), new AutoInput(new RouteRequest(new EdgeId("V2#0"), A_EAST, B_WEST)), new ViaInput(V5));
        List<FixedRoute> fixed = List.of(new FixedRoute(new EdgeId("__via__V5#0"), FIXED_ROUTE));
        Options options = Options.graph(DummyShape.VERTICAL_LINE);

        // 変換だけを 10 回。プロセスを起動しない
        Set<String> signatures = new HashSet<>();
        ViaCandidateA.Plan last = null;
        for (int i = 0; i < 10; i++) {
            last = ViaCandidateA.plan(shapes, inputs, fixed, options, Set.of());
            signatures.add(last.toString());
        }
        assertEquals(1, signatures.size(), "同一入力なら対応表は常に同じ");
        assertEquals(new NodeId("__via__V2#0~2"), last.dummyIds().get(new DummyKey(V2_ID, 0)), "最初の代替名も予約済みなので ~2");
        assertEquals(new EdgeId("V2#0~1"), last.segmentIds().get(new SegmentKey(V2_ID, 0)), "AUTO の V2#0 と衝突");
        assertEquals(new EdgeId("V2#1"), last.segmentIds().get(new SegmentKey(V2_ID, 1)));
        assertEquals(new NodeId("__via__V5#0~1"), last.dummyIds().get(new DummyKey(V5_ID, 0)), "FIXED の __via__V5#0 と衝突");
        assertEquals(new EdgeId("V5#0"), last.segmentIds().get(new SegmentKey(V5_ID, 0)));
        assertEquals(new EdgeId("V5#1"), last.segmentIds().get(new SegmentKey(V5_ID, 1)));
        assertEquals(List.of("仮想要素 __via__V2#0 → __via__V2#0~2", "区間 V2#0 → V2#0~1", "仮想要素 __via__V5#0 → __via__V5#0~1"),
                last.renamed(), "入力順 (V2 の点、V2 の区間、V5 の点、V5 の区間)");
        assertEquals(List.of("__via__V2#0~2", "__via__V5#0~1"), last.dummies().stream().map(Node::id).map(NodeId::value).toList());
        assertEquals(List.of(V2_ID, V5_ID), last.segmentsByEdge().keySet().stream().toList(), "区間は入力順");

        // 実行。対応表は変換だけの結果と同じ。結果は入力順で元の ID。要求には別名が現れる
        List<String> resultSignatures = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            RunResult run = ViaCandidateA.runOrdered(shapes, inputs, fixed, options, TIMEOUT);
            assertEquals(last, run.plan(), "実行時の対応表は変換だけの結果と同じ");
            assertEquals(List.of("V2:OK", "V2#0=Routed", "V5:OK"), described(run), "結果は入力順で元の ID");
            assertEquals(List.of(V2_ID, new EdgeId("V2#0"), V5_ID), run.results().stream().map(ItemResult::edgeId).toList());
            assertEquals(List.of("V2#0", "V2#0~1", "V2#1", "V5#0", "V5#1"), edgeIds(run), "AUTO は元の ID、V2 の区間 0 だけ別名");
            assertEquals(List.of("A", "B", "__via__V2#0", "__via__V2#0~1", "__via__V2#0~2", "__via__V5#0~1"), shapeIds(run),
                    "利用者の図形はそのまま。仮想要素は別名");
            assertEquals(fixed, run.requests().get(0).fixedRoutes());
            assertEquals(1, run.processStarts());
            resultSignatures.add(signature(run));
        }
        assertEquals(1, new HashSet<>(resultSignatures).size(), "3 回の結果 (全辺の ID・順序・成否・点列) は 1 種類");
        System.out.println("via 09b-4 B13: renamed=" + last.renamed() + " | results=" + resultSignatures.get(0).substring(0, Math.min(120, resultSignatures.get(0).length())) + "…");
    }

    /** B14。B11 に、禁止領域内の必須点を持つ別の VIA (ID は V2 の区間 1 の既定の内部 ID と同じ) を追加。 */
    @Test
    void B14_衝突するIDと事前拒否が混ざっても正常な辺は成功し_結果は入力順() {
        Map<String, String> rows = new LinkedHashMap<>();
        List<Polyline> routes = new ArrayList<>();
        for (boolean collision : new boolean[] {false, true}) {
            // 入力順: V2 (正常な VIA) → AUTO (ID は V2#0 または F9) → 事前拒否される VIA (ID は V2#1 または V8)。点 (250,110) はラベル内部
            RouteRequest auto = new RouteRequest(new EdgeId(collision ? "V2#0" : "F9"), A_EAST, B_WEST);
            ViaSpec rejected = spec(DummyShape.VERTICAL_LINE, via(collision ? "V2#1" : "V8", A_EAST, B_WEST, p(250, 110)), THROUGH_RIGHT);
            RunResult run = ViaCandidateA.runOrdered(LABELED, List.of(new ViaInput(V2), new AutoInput(auto), new ViaInput(rejected)),
                    List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
            String label = collision ? "collision" : "control  ";
            rows.put(label + " results", run.describeResults() + " | " + summary(run));
            rows.put(label + " request", ViaVerificationSpikeTest.describeRequest(run) + " | renamed=" + run.plan().renamed());

            // 当該辺だけ事前拒否。正常な AUTO・VIA は成功し、結果は入力順
            assertEquals(List.of("V2:OK", auto.edgeId().value() + "=Routed", rejected.edge().edgeId().value() + ":INPUT_CONTRADICTION"),
                    described(run));
            assertEquals(List.of(V2_ID, auto.edgeId(), rejected.edge().edgeId()), run.results().stream().map(ItemResult::edgeId).toList());
            assertItem(run.results().get(2), Status.INPUT_CONTRADICTION, true, false);
            assertEquals(1, run.processStarts());
            // 事前拒否した辺の ID も予約する。V2 の区間 1 の既定の内部 ID V2#1 は使わない
            assertEquals(List.of(auto.edgeId().value(), collision ? "V2#0~1" : "V2#0", collision ? "V2#1~1" : "V2#1"), edgeIds(run));
            assertEquals(List.of("A", "B", "GTW-001002.label", "__via__V2#0"), shapeIds(run), "事前拒否の仮想要素はない");
            assertEquals(collision ? List.of("区間 V2#0 → V2#0~1", "区間 V2#1 → V2#1~1") : List.of(), run.plan().renamed());
            assertEquals(1, run.plan().segmentsByEdge().size(), "区間を作るのは配線する V2 だけ (事前拒否の辺の分はない)");
            routes.add(viaRoute(run, V2_ID));
            routes.add(autoRoute(run, auto.edgeId()));
        }
        assertEquals(routes.get(0), routes.get(2), "V2 の点列は対照と同じ");
        assertEquals(routes.get(1), routes.get(3), "AUTO の点列は対照と同じ");
        print("09b-4 B14 collision + pre-rejection", rows);
    }

    /** 元の入力自体の重複は入力契約 (RoutingRequest と同じ) で拒否する。プロセスを起動しない。 */
    @Test
    void 元の入力のIDの重複は入力契約で拒否する() {
        Options options = Options.graph(DummyShape.VERTICAL_LINE);
        ViaSpec v2OtherPoint = spec(DummyShape.VERTICAL_LINE, via("V2", A_EAST, B_WEST, p(250, 140)), THROUGH_RIGHT);
        record Case(String what, List<RoutingShape> shapes, List<Input> inputs, List<FixedRoute> fixed) {
        }
        List<Case> cases = List.of(
                new Case("VIA と AUTO が同じ ID", LABELED, List.of(new ViaInput(V2), new AutoInput(new RouteRequest(new EdgeId("V2"), A_EAST, B_WEST))), List.of()),
                new Case("VIA どうしが同じ ID", LABELED, List.of(new ViaInput(V2), new ViaInput(v2OtherPoint)), List.of()),
                new Case("VIA と FIXED が同じ ID", LABELED, List.of(new ViaInput(V2)), List.of(new FixedRoute(new EdgeId("V2"), FIXED_ROUTE))),
                new Case("AUTO と FIXED が同じ ID", LABELED, List.of(new AutoInput(F1)), List.of(new FixedRoute(new EdgeId("F1"), FIXED_ROUTE))),
                new Case("FIXED どうしが同じ ID", LABELED, List.of(new ViaInput(V2)), List.of(new FixedRoute(new EdgeId("F4"), FIXED_ROUTE), new FixedRoute(new EdgeId("F4"), FIXED_ROUTE))),
                new Case("図形どうしが同じ ID", List.of(NODE_A, NODE_B, new Node(new NodeId("A"), new Rect(600, 600, 10, 10), 0)), List.of(new ViaInput(V2)), List.of()),
                new Case("事前拒否される辺でも同じ ID は拒否", LABELED, List.of(new ViaInput(V3_BAD), new AutoInput(new RouteRequest(new EdgeId("V3"), A_EAST, B_WEST))), List.of()));
        for (Case c : cases) {
            IllegalArgumentException rejected = assertThrows(IllegalArgumentException.class,
                    () -> ViaCandidateA.runOrdered(c.shapes(), c.inputs(), c.fixed(), options, TIMEOUT), c.what());
            assertTrue(rejected.getMessage().contains("duplicate") || rejected.getMessage().contains("edge id used both"), c.what() + ": " + rejected.getMessage());
            assertThrows(IllegalArgumentException.class, () -> ViaCandidateA.plan(c.shapes(), c.inputs(), c.fixed(), options, Set.of()), c.what() + " (plan)");
        }
        // 既存の名前空間 (RoutingRequest) と同じ規則であることの対照
        assertThrows(IllegalArgumentException.class, () -> new RoutingRequest(LABELED, List.of(F1, F1), List.of()));
        assertThrows(IllegalArgumentException.class, () -> new RoutingRequest(LABELED, List.of(F1), List.of(new FixedRoute(new EdgeId("F1"), FIXED_ROUTE))));
    }

    // ---- 模擬応答 ----

    @Test
    void 模擬応答_区間欠落_プロセス異常_タイムアウト_で元の分類を保つ() {
        ViaSpec v = spec(DummyShape.VERTICAL_LINE, via("V", A_EAST, B_WEST, p(250, 110)), THROUGH_RIGHT);
        Map<String, String> rows = new LinkedHashMap<>();

        // 1. 区間の欠落。配線後に区間 V#1 のセクションを捨てる
        RunResult missing = ViaCandidateA.run(List.of(NODE_A, NODE_B), List.of(v), List.of(F1), List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT,
                inner -> root -> {
                    inner.layout(root);
                    for (ElkEdge edge : root.getContainedEdges()) {
                        if ("V#1".equals(edge.getIdentifier())) {
                            edge.getSections().clear();
                        }
                    }
                });
        EdgeReport missingReport = missing.viaEdges().get(0);
        rows.put("missing segment", summary(missing) + " | V: " + missingReport.outcome());
        // 現行ルーターは完了した応答にエッジの経路がないときグラフ全体の PROTOCOL_ERROR にする (ADR-0002 決定5)。
        // その分類をそのまま返し、区間単位の「応答欠落」や制約違反にはしない。MISSING_RAW はルーターが検査しない
        // 場合のための予備の分類
        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, ((RoutingResult.Failed) missing.graphResult()).kind());
        assertTrue(((RoutingResult.Failed) missing.graphResult()).reason().contains("V#1"));
        assertEquals(Status.GRAPH_FAILED, missingReport.outcome().status());
        assertTrue(missingReport.outcome().detail().startsWith("PROTOCOL_ERROR"));
        assertTrue(missingReport.segments().isEmpty(), "個別の区間結果は作らない");
        assertTrue(missing.autoResults().isEmpty(), "他の AUTO の個別の成功も作らない");
        assertTrue(missing.results().isEmpty(), "09b-3: 公開を想定した個別結果も返さない");

        // 2. プロセス異常。ELK が LibavoidServerException を投げたことにする (終了コード 134 = abort)
        RunResult abnormal = ViaCandidateA.run(List.of(NODE_A, NODE_B), List.of(v), List.of(F1), List.of(), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT,
                inner -> root -> {
                    throw new LibavoidServerException("Libavoid error: libavoid-server: orthogonal.cpp:1561: Assertion 'result.second' failed. "
                            + "Process terminated with exit value 134");
                });
        EdgeReport abnormalReport = abnormal.viaEdges().get(0);
        rows.put("abnormal exit", summary(abnormal) + " | V: " + abnormalReport.outcome());
        assertEquals(RoutingFailureKind.ABNORMAL_EXIT, ((RoutingResult.Failed) abnormal.graphResult()).kind());
        assertEquals(Status.GRAPH_FAILED, abnormalReport.outcome().status(), "応答欠落や制約違反にせず、グラフ全体の失敗を返す");
        assertTrue(abnormalReport.outcome().detail().startsWith("ABNORMAL_EXIT"));
        assertTrue(abnormalReport.segments().isEmpty());
        assertTrue(abnormal.autoResults().isEmpty(), "個別の結果を作らない (「結果なし」の UNSATISFIABLE_CONSTRAINT も)");
        assertTrue(abnormal.results().isEmpty(), "09b-3");

        // 3. タイムアウト。期限 100ms に対し 250ms 待ってから「No output」の例外
        RunResult timeout = ViaCandidateA.run(List.of(NODE_A, NODE_B), List.of(v), List.of(F1), List.of(), Options.graph(DummyShape.VERTICAL_LINE),
                Duration.ofMillis(100), inner -> root -> {
                    try {
                        Thread.sleep(250);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    throw new LibavoidServerException("No output from the Libavoid process. The process might have crashed.");
                });
        EdgeReport timeoutReport = timeout.viaEdges().get(0);
        rows.put("timeout", summary(timeout) + " | V: " + timeoutReport.outcome());
        assertEquals(RoutingFailureKind.TIMEOUT, ((RoutingResult.Failed) timeout.graphResult()).kind());
        assertEquals(Status.GRAPH_FAILED, timeoutReport.outcome().status());
        assertTrue(timeoutReport.outcome().detail().startsWith("TIMEOUT"));
        assertTrue(timeout.autoResults().isEmpty());
        assertTrue(timeout.results().isEmpty(), "09b-3");
        print("09a-7 mocked responses", rows);
    }

    // ---- 10×10 の VIA 混在・再現性 ----

    /** グリッドの辺を VIA にするときの指定。辺 ID、必須点、方向。 */
    record GridVia(EdgeId edgeId, List<Point> vias, List<PortSides> sides) {
    }

    @Test
    void V12拡張_10x10の縦横複数点VIA混在_余白0と4_経路上と経路外_各10回() {
        for (double margin : new double[] {0, 4}) {
            for (boolean onRoute : new boolean[] {true, false}) {
                RoutingRequest grid = LibavoidEdgeRouterIntegrationTest.gridCase(10, 10, margin);
                // 対照。すべて AUTO で配線した経路
                RoutingResult.Completed baseline = assertInstanceOf(RoutingResult.Completed.class,
                        new LibavoidEdgeRouter(ElkLayoutInvoker.DEFAULT, TIMEOUT).route(grid));
                Map<EdgeId, RouteResult> baselineById = new LinkedHashMap<>();
                baseline.results().forEach(r -> baselineById.put(r.edgeId(), r));

                // 水平だけの対照 (09 の V12 と同じ選び方: 先頭 8 辺、1 点、区間の中点)
                List<GridVia> horizontal = pickVias(grid, baseline, 8, false, onRoute);
                // 縦横・複数点を含む 8 辺。水平 4 辺 (うち 1 辺は 2 点) と垂直区間 4 辺 (行をまたぐ E9、E19、E29、E39 の端)
                List<GridVia> mixed = mixedVias(grid, baseline, onRoute);
                assertEquals(8, horizontal.size());
                assertEquals(8, mixed.size());
                assertEquals(1, mixed.stream().filter(g -> g.vias().size() == 2).count(), "2 点の辺が 1 本");
                assertEquals(4, mixed.subList(4, 8).stream().filter(g -> g.sides().get(0).equals(
                        new PortSides(Side.NORTH, Side.SOUTH))).count(), "垂直区間は N>S (下向き)");

                for (String set : new String[] {"horizontal", "mixed"}) {
                    List<GridVia> vias = set.equals("horizontal") ? horizontal : mixed;
                    List<ViaSpec> specs = new ArrayList<>();
                    Set<EdgeId> viaIds = new HashSet<>();
                    for (GridVia gv : vias) {
                        RouteRequest original = grid.edges().stream().filter(e -> e.edgeId().equals(gv.edgeId())).findFirst().orElseThrow();
                        specs.add(new ViaSpec(new ViaEdge(gv.edgeId(), original.source(), original.target(), gv.vias()), gv.sides(),
                                gv.sides().stream().map(ViaCandidateA::lineFor).toList()));
                        viaIds.add(gv.edgeId());
                    }
                    List<RouteRequest> rest = grid.edges().stream().filter(e -> !viaIds.contains(e.edgeId())).toList();

                    // 同一 JVM から 10 回 (要求ごとに新規プロセス)。全反復で全辺の結果件数・ID・順序・成功・失敗・点列を比べる
                    List<RunResult> runs = new ArrayList<>();
                    List<Long> millis = new ArrayList<>();
                    for (int i = 0; i < 10; i++) {
                        RunResult run = ViaCandidateA.run(grid.shapes(), specs, rest, Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
                        runs.add(run);
                        millis.add(run.nanos() / 1_000_000);
                    }
                    RunResult first = runs.get(0);
                    Set<String> distinct = new HashSet<>();
                    for (RunResult run : runs) {
                        distinct.add(signature(run));
                    }
                    long[] sorted = millis.stream().mapToLong(Long::longValue).sorted().toArray();
                    long median = (sorted[4] + sorted[5]) / 2;
                    long max = sorted[9];
                    Map<Status, Integer> statuses = new LinkedHashMap<>();
                    first.viaEdges().forEach(e -> statuses.merge(e.outcome().status(), 1, Integer::sum));
                    // 他辺への影響。VIA にしていない辺の経路が対照 (すべて AUTO) と変わるか
                    List<String> changed = new ArrayList<>();
                    for (RouteResult result : first.autoResults()) {
                        if (!outcome(baselineById.get(result.edgeId())).equals(outcome(result))) {
                            changed.add(result.edgeId().value());
                        }
                    }
                    System.out.println("via 09a-7 V12x: margin=" + margin + " " + (onRoute ? "on-route" : "off-route") + " set=" + set
                            + " vias=" + specs.stream().mapToInt(s -> s.edge().viaPoints().size()).sum() + " points on " + specs.size() + " edges"
                            + " of " + grid.edges().size() + " | statuses(run1)=" + statuses
                            + " | starts/run=" + first.processStarts() + " B=" + first.buffer()
                            + " | ms median=" + median + " max=" + max + " | distinct signatures across 10 runs=" + distinct.size()
                            + " | other edges changed vs all-AUTO baseline=" + changed.size() + "/" + rest.size()
                            + " | graph=" + (first.graphFailed() ? "Failed" : "Completed"));
                    for (EdgeReport report : first.viaEdges()) {
                        System.out.println("via   " + report.spec().edge().edgeId().value() + " " + report.spec().describe()
                                + " | " + report.outcome().status() + " len=" + report.length()
                                + (report.joined() == null ? "" : " overlap " + SelfOverlapAnalyzer.analyze(report.joined()).summary())
                                + " | baseline=" + outcome(baselineById.get(report.spec().edge().edgeId())));
                    }
                    // 不変条件 (全反復・全辺)
                    List<EdgeId> expectedIds = new ArrayList<>();
                    specs.forEach(s -> expectedIds.add(s.edge().edgeId()));
                    rest.forEach(e -> expectedIds.add(e.edgeId()));
                    for (RunResult run : runs) {
                        assertEquals(specs.size(), run.viaEdges().size(), "元の VIA の辺ごとに 1 件");
                        assertEquals(rest.size(), run.autoResults().size(), "残りの AUTO の辺ごとに 1 件");
                        assertEquals(specs.stream().map(s -> s.edge().edgeId()).toList(),
                                run.viaEdges().stream().map(e -> e.spec().edge().edgeId()).toList(), "ID は入力順");
                        assertEquals(rest.stream().map(RouteRequest::edgeId).toList(), run.autoResults().stream().map(RouteResult::edgeId).toList());
                        assertEquals(specs.size() + rest.size(), grid.edges().size());
                        // 09b-3。1 辺 1 結果の列でも、全 119 辺の ID と順序が入力 (VIA の列 + 残りの AUTO の列) と同じ
                        assertEquals(expectedIds, run.results().stream().map(ItemResult::edgeId).toList(), "結果の列は元の 119 辺、入力順");
                        assertEquals(grid.edges().size(), run.results().size());
                        assertTrue(run.results().stream().allMatch(ItemResult::ok), "すべて成功: " + run.describeResults());
                        assertEquals(1, run.processStarts(), "1 グラフ = 1 起動");
                        assertEquals(ElkGraphMapper.shapeBufferDistance(grid.shapes()), run.buffer());
                        assertFalse(run.graphFailed(), "グラフ全体の失敗はない");
                        for (EdgeReport report : run.viaEdges()) {
                            assertFalse(report.spec().edge().edgeId().value().contains("__via__"));
                            if (report.ok()) {
                                assertTrue(report.reverify().isEmpty());
                                assertTrue(report.order().passed());
                                assertTrue(report.orderOnRaw().passed());
                            }
                        }
                    }
                    assertEquals(1, distinct.size(), () -> "10 回で結果が 1 種類。違うのは " + distinct);
                }
            }
        }
    }

    /** 辺 ID ごとの「状態 + 点列」の署名。1 辺 1 結果の列 (09b-3) と、調査用の VIA・AUTO の列 (全辺、入力順) を並べる。 */
    private static String signature(RunResult run) {
        StringBuilder sb = new StringBuilder();
        sb.append("results=").append(run.describeResults()).append("; via ");
        run.viaEdges().forEach(e -> sb.append(e.spec().edge().edgeId().value()).append('=').append(e.outcome().status()).append(' ')
                .append(ViaCandidateA.describePoints(e.joined())).append(';'));
        sb.append(" auto ");
        run.autoResults().forEach(r -> sb.append(r.edgeId().value()).append('=').append(outcome(r)).append(';'));
        return sb.toString();
    }

    /**
     * 先頭から数える {@code count} 本の辺を VIA にする。必須点は対照の成功経路上の直線区間の中点、またはそこから
     * 垂直に 20px ずらした点。{@code vertical} なら垂直な区間を優先する。グリッド (gridCase) には純粋な垂直辺が
     * なく、行をまたぐ辺 (E9、E19、…) は長い水平区間の両端に 70px 程度の垂直区間を持つ。そこを使う。
     * 区間の座標は server から読み取った値 (6 桁に丸め済み) なので、その中点も 6 桁で表せる点になる。
     */
    static List<GridVia> pickVias(RoutingRequest grid, RoutingResult.Completed baseline, int count, boolean vertical, boolean onRoute) {
        List<GridVia> result = new ArrayList<>();
        for (RouteRequest edge : grid.edges()) {
            if (result.size() >= count) {
                break;
            }
            if (vertical != edge.source().side().equals(Side.SOUTH)) {
                continue; // 行をまたぐ辺と長距離辺は SOUTH → NORTH
            }
            RouteResult.Routed routed = assertInstanceOf(RouteResult.Routed.class, baseline.find(edge.edgeId()).orElseThrow());
            Segment s = longestStraight(routed.route(), vertical);
            if (s == null || s.length() < 60) {
                continue;
            }
            Point via = onRoute ? representableOn(s) : s.offset(representableOn(s), 20);
            List<PortSides> sides = List.of(ViaCandidateA.through(s.direction()));
            result.add(new GridVia(edge.edgeId(), List.of(via), sides));
        }
        return result;
    }

    /**
     * 区間上の点で 6 桁で表せるもの。中点が表せなければ (E9 の垂直区間 (3750,1060)→(3750,1132.67) の中点
     * y=1096.335 は 7 桁)、中点に最も近い整数点が区間上にあればそれを使う。なければそのまま中点を返す
     * (ENDPOINT_MISMATCH として記録される)。
     */
    static Point representableOn(Segment s) {
        Point mid = s.mid();
        if (CoordinatePrecisionTest.representable(mid.x(), LibavoidEdgeRouter.COORDINATE_OFFSET)
                && CoordinatePrecisionTest.representable(mid.y(), LibavoidEdgeRouter.COORDINATE_OFFSET)) {
            return mid;
        }
        Point rounded = new Point(Math.round(mid.x()), Math.round(mid.y()));
        boolean on = rounded.x() >= Math.min(s.from().x(), s.to().x()) && rounded.x() <= Math.max(s.from().x(), s.to().x())
                && rounded.y() >= Math.min(s.from().y(), s.to().y()) && rounded.y() <= Math.max(s.from().y(), s.to().y())
                && (s.vertical() ? rounded.x() == s.from().x() : rounded.y() == s.from().y());
        return on ? rounded : mid;
    }

    /** 縦横・複数点を含む 8 辺。水平 4 辺 (E0〜E3 のうち 3 本は 1 点、1 本は同じ直線上の 2 点) と垂直 4 辺 (E9、E19、E29、E39)。 */
    static List<GridVia> mixedVias(RoutingRequest grid, RoutingResult.Completed baseline, boolean onRoute) {
        List<GridVia> horizontal = pickVias(grid, baseline, 4, false, onRoute);
        assertEquals(4, horizontal.size(), "水平な辺が 4 本選べる (E0〜E3)");
        // 1 本 (2 番目) を 2 点にする。同じ直線区間の 1/4 と 3/4 の位置 (on-route)、またはそこから 20px ずらす (off-route)。
        // 1/3 の位置 (1466.66…など) は 6 桁で表せず ENDPOINT_MISMATCH になるので、表せる点を選ぶ (09a-5)
        GridVia second = horizontal.get(1);
        RouteResult.Routed secondRoute = assertInstanceOf(RouteResult.Routed.class, baseline.find(second.edgeId()).orElseThrow());
        Segment s = longestStraight(secondRoute.route(), false);
        Point a = s.at(0.25);
        Point b = s.at(0.75);
        List<Point> two = onRoute ? List.of(a, b) : List.of(s.offset(a, 20), s.offset(b, 20));
        PortSides through = ViaCandidateA.through(s.direction());
        horizontal.set(1, new GridVia(second.edgeId(), two, List.of(through, through)));
        List<GridVia> vertical = pickVias(grid, baseline, 4, true, onRoute);
        assertEquals(List.of("E9", "E19", "E29", "E39"), vertical.stream().map(g -> g.edgeId().value()).toList(), "行をまたぐ垂直な辺");
        List<GridVia> mixed = new ArrayList<>(horizontal);
        mixed.addAll(vertical);
        return mixed;
    }

    /** 対照の経路の最長の直線区間。 */
    private record Segment(Point from, Point to) {
        boolean vertical() {
            return from.x() == to.x();
        }

        double length() {
            return Math.abs(to.x() - from.x()) + Math.abs(to.y() - from.y());
        }

        Point mid() {
            return at(0.5);
        }

        Point at(double t) {
            return new Point(from.x() + (to.x() - from.x()) * t, from.y() + (to.y() - from.y()) * t);
        }

        /** 進行方向に垂直に {@code d} ずらした点。 */
        Point offset(Point point, double d) {
            return from.y() == to.y() ? new Point(point.x(), point.y() + d) : new Point(point.x() + d, point.y());
        }

        Side direction() {
            return ViaCandidateA.facing(from, to);
        }
    }

    /** 対照の経路の最長の直線区間。{@code preferVertical} なら垂直な区間があればそれを優先する。 */
    private static Segment longestStraight(Polyline route, boolean preferVertical) {
        Segment best = null;
        for (var segment : route.segments()) {
            boolean vertical = segment.from().x() == segment.to().x();
            boolean straight = vertical || segment.from().y() == segment.to().y();
            if (!straight) {
                continue;
            }
            Segment candidate = new Segment(segment.from(), segment.to());
            if (best == null || candidate.length() > best.length() || (preferVertical && candidate.vertical() && !best.vertical())) {
                best = candidate;
            }
        }
        return best;
    }
}
