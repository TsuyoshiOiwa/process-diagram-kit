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
import io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.AutoInput;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.DummyKey;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.DummyShape;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.EdgeReport;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.EndpointProblem;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.EndpointRejection;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.Input;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.ItemResult;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.Options;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.Plan;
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
 *
 * <p>09c-1 (C01〜C07) は元の辺の端点を仮想ノードを加える前に元の図形だけで検査し、解決できない辺 (未定義の ID、接続できない
 * 禁止領域、辺上にない接続点) だけを起動前に拒否することを確かめる。09c-2 (C08) は ID の契約差 (現行 {@code RoutingRequest}
 * は図形と辺を別々に検査、試作は一つの集合で拒否) を記録し、09c-3 (C09) は V12x を元のグリッド順の混列入力で
 * {@code runOrdered} に渡す。結果書は docs/plans/09c-via-review.md。
 */
@Tag("integration")
class ViaMixedSpikeTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    /** 端点にならない注釈 (true)。09 の試作では Gateway 外部ラベルとしたが、ラベルは障害物にならない (ADR-0019 決定1)。 */
    private static final Node ANNOTATION = new Node(new NodeId("NOTE-001003"), new Rect(190, 94, 120, 32), 4, true);
    private static final List<Node> ANNOTATED = List.of(NODE_A, NODE_B, ANNOTATION);
    private static final RouteRequest F1 = new RouteRequest(new EdgeId("F1"), A_EAST, B_WEST);
    private static final ViaSpec V2 = spec(DummyShape.VERTICAL_LINE, via("V2", A_EAST, B_WEST, p(250, 60)), THROUGH_RIGHT);
    /** 注釈本体の内部。どの向きでも通れない。 */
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
            RunResult excluded = ViaCandidateA.run(ANNOTATED, vias, List.of(F1), List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
            // 比較対象。起動前検査なし (09 の実測)。V3 の区間もグラフに入る
            RunResult included = ViaCandidateA.run(ANNOTATED, vias, List.of(F1), List.of(F4),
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
            assertTrue(v3.outcome().detail().contains("NOTE-001003"));
            assertEquals(Status.OK, v2.outcome().status(), () -> describe(excluded, v2));
            assertInstanceOf(RouteResult.Routed.class, excluded.autoResults().get(0));
            assertEquals(1, excluded.processStarts(), "残りの辺を 1 グラフで配線 (起動 1 回)");
            assertEquals(3 + 1, excluded.requests().get(0).nodes().size(), "元の図形 3 + V2 の仮想要素 1 (V3 の分はない)");
            assertEquals(3, excluded.requests().get(0).edges().size(), "F1 + V2 の 2 区間");
            // 比較対象 (検査なし) では V3 の 2 区間がグラフに入り、探索のあと再検証で拒否される (09 の V11 と同じ)
            EdgeReport v3Included = included.viaEdges().stream().filter(e -> e.spec().edge().edgeId().value().equals("V3")).findFirst().orElseThrow();
            assertEquals(Status.INPUT_CONTRADICTION, v3Included.outcome().status());
            assertFalse(v3Included.outcome().beforeLaunch());
            assertEquals(2, v3Included.segments().size(), "2 区間とも応答がある");
            assertEquals(List.of("NOTE-001003"), v3Included.reverify().crossedIds());
            assertEquals(4 + 1, included.requests().get(0).nodes().size(), "元の図形 3 + 仮想要素 2");
            assertEquals(1 + 4, included.requests().get(0).edges().size(), "F1 + V2 の 2 区間 + V3 の 2 区間");
            // 除外の前後で V2 と F1 の経路を比べる (対照)
            rows.put(order + " V2 route preflight vs no preflight", ViaCandidateA.describePoints(v2.joined()) + " | " + ViaCandidateA.describePoints(v2In(included).joined()));
            rows.put(order + " F1 route preflight vs no preflight", outcome(excluded.autoResults().get(0)) + " | " + outcome(included.autoResults().get(0)));
            // FIXED は fixedRoutes に渡され、点列は変わらない。試作の経路を通さない
            assertEquals(List.of(F4), excluded.requests().get(0).fixedRoutes(), "固定経路は要求にそのまま渡す");
            assertEquals(List.of(F4), included.requests().get(0).fixedRoutes());
            assertEquals(FIXED_ROUTE, F4.route());
            assertEquals(6, F4.route().points().size());
            assertEquals(ElkGraphMapper.shapeBufferDistance(ANNOTATED, excluded.requests().get(0).edges()), excluded.buffer());
        }
        // すべての VIA が起動前検査で拒否され、AUTO もなければ起動 0 回。ルーターに要求を渡さない
        RunResult allRejected = ViaCandidateA.run(ANNOTATED, List.of(V3_BAD), List.of(), List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        rows.put("all rejected", summary(allRejected));
        assertEquals(0, allRejected.processStarts(), "全辺が事前拒否なら起動 0 回");
        assertTrue(allRejected.requests().isEmpty());
        assertEquals(1, allRejected.viaEdges().size());
        assertEquals(Status.INPUT_CONTRADICTION, allRejected.viaEdges().get(0).outcome().status());
        assertFalse(allRejected.graphFailed(), "制約違反・方式未対応と、グラフ全体の失敗は別");
        assertEquals(RoutingResult.Completed.class, allRejected.graphResult().getClass());
        // AUTO だけ残れば AUTO のために 1 回だけ起動する
        RunResult autoOnly = ViaCandidateA.run(ANNOTATED, List.of(V3_BAD), List.of(F1), List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        assertEquals(1, autoOnly.processStarts());
        assertEquals(3, autoOnly.requests().get(0).nodes().size(), "仮想要素はない");
        print("09a-7 mixed", rows);
    }

    private static EdgeReport v2In(RunResult run) {
        return run.viaEdges().stream().filter(e -> e.spec().edge().edgeId().value().equals("V2")).findFirst().orElseThrow();
    }

    // ---- 09b-3 AUTO と VIA の入力順を一つの列で検証する ----

    /** (250,140)。注釈の余白 (下端 130) の外で、A・B の直線 (y=110) より 30px 下。もう一つの正常な VIA。 */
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
            RunResult run = ViaCandidateA.runOrdered(ANNOTATED, order.inputs(), List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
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
            assertTrue(v3.outcome().detail().contains("NOTE-001003"));

            // 実際に送った要求。V3 の仮想要素と区間はグラフにない。FIXED は要求に含まれ、点列は変わらない。起動は 1 回
            assertEquals(1, run.processStarts(), "残りの辺を 1 グラフで配線 (起動 1 回)");
            assertEquals(1, run.requests().size());
            RoutingRequest request = run.requests().get(0);
            assertEquals(List.of("A", "B", "NOTE-001003", "__via__V2#0"), request.nodes().stream().map(n -> n.id().value()).toList(),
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
        RunResult b06 = ViaCandidateA.runOrdered(ANNOTATED, orders.get(0).inputs(), List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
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
        RunResult plain = ViaCandidateA.runOrdered(ANNOTATED, inputs, List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        RunResult reversed = ViaCandidateA.runOrdered(ANNOTATED, inputs, List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT, reversedResponse);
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
            RunResult run = ViaCandidateA.runOrdered(ANNOTATED, inputs, List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), mock.timeout(),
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
        RunResult run = ViaCandidateA.runOrdered(ANNOTATED, inputs, List.of(F4), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);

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
        Node top = new Node(new NodeId("T"), new Rect(220, -200, 60, 100), 0, true);
        Node bottom = new Node(new NodeId("U"), new Rect(220, 300, 60, 100), 0, true);
        List<Node> shapes = List.of(NODE_A, NODE_B, top, bottom);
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
        assertEquals(4 + 2, run.requests().get(0).nodes().size(), "仮想要素は辺ごとに別 (__via__E1#0 と __via__E2#0)");
        assertEquals(List.of("A", "B", "T", "U", "__via__E1#0", "__via__E2#0"),
                run.requests().get(0).nodes().stream().map(n -> n.id().value()).toList());
    }

    @Test
    void 同じ辺の非連続の再訪_始点との一致_は入力としては拒否せず結果を記録する() {
        List<Node> shapes = List.of(NODE_A, NODE_B);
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
        return run.requests().get(0).nodes().stream().map(n -> n.id().value()).toList();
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
            RunResult run = ViaCandidateA.runOrdered(ANNOTATED, List.of(new ViaInput(V2), new AutoInput(auto)), List.of(F4),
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
            assertEquals(List.of("A", "B", "NOTE-001003", "__via__V2#0"), shapeIds(run));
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
            Node userShape = new Node(new NodeId(collision ? "__via__V2#0" : "X9"), new Rect(600, 600, 10, 10), 0, true);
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
        Node first = new Node(new NodeId("__via__V2#0"), new Rect(600, 600, 10, 10), 0, true);
        Node alternative = new Node(new NodeId("__via__V2#0~1"), new Rect(600, 620, 10, 10), 0, true);
        List<Node> shapes = List.of(NODE_A, NODE_B, first, alternative);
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
            // 入力順: V2 (正常な VIA) → AUTO (ID は V2#0 または F9) → 事前拒否される VIA (ID は V2#1 または V8)。点 (250,110) は注釈内部
            RouteRequest auto = new RouteRequest(new EdgeId(collision ? "V2#0" : "F9"), A_EAST, B_WEST);
            ViaSpec rejected = spec(DummyShape.VERTICAL_LINE, via(collision ? "V2#1" : "V8", A_EAST, B_WEST, p(250, 110)), THROUGH_RIGHT);
            RunResult run = ViaCandidateA.runOrdered(ANNOTATED, List.of(new ViaInput(V2), new AutoInput(auto), new ViaInput(rejected)),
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
            assertEquals(List.of("A", "B", "NOTE-001003", "__via__V2#0"), shapeIds(run), "事前拒否の仮想要素はない");
            assertEquals(collision ? List.of("区間 V2#0 → V2#0~1", "区間 V2#1 → V2#1~1") : List.of(), run.plan().renamed());
            assertEquals(1, run.plan().segmentsByEdge().size(), "区間を作るのは配線する V2 だけ (事前拒否の辺の分はない)");
            routes.add(viaRoute(run, V2_ID));
            routes.add(autoRoute(run, auto.edgeId()));
        }
        assertEquals(routes.get(0), routes.get(2), "V2 の点列は対照と同じ");
        assertEquals(routes.get(1), routes.get(3), "AUTO の点列は対照と同じ");
        print("09b-4 B14 collision + pre-rejection", rows);
    }

    /**
     * 元の入力自体の重複は例外で拒否する。プロセスを起動しない。同種の重複 (図形どうし、AUTO・VIA・FIXED の辺どうし、
     * AUTO と FIXED) は現行 {@code RoutingRequest} と同じ規則で拒否する。図形と辺が同名の場合は現行と異なり、試作は
     * 拒否する (09c-2 の契約差。C08 で表にする。方針は計画 10 で決める)。
     */
    @Test
    void 元の入力のIDの重複は入力契約で拒否する() {
        Options options = Options.graph(DummyShape.VERTICAL_LINE);
        ViaSpec v2OtherPoint = spec(DummyShape.VERTICAL_LINE, via("V2", A_EAST, B_WEST, p(250, 140)), THROUGH_RIGHT);
        record Case(String what, List<Node> shapes, List<Input> inputs, List<FixedRoute> fixed) {
        }
        List<Case> cases = List.of(
                new Case("VIA と AUTO が同じ ID", ANNOTATED, List.of(new ViaInput(V2), new AutoInput(new RouteRequest(new EdgeId("V2"), A_EAST, B_WEST))), List.of()),
                new Case("VIA どうしが同じ ID", ANNOTATED, List.of(new ViaInput(V2), new ViaInput(v2OtherPoint)), List.of()),
                new Case("VIA と FIXED が同じ ID", ANNOTATED, List.of(new ViaInput(V2)), List.of(new FixedRoute(new EdgeId("V2"), FIXED_ROUTE))),
                new Case("AUTO と FIXED が同じ ID", ANNOTATED, List.of(new AutoInput(F1)), List.of(new FixedRoute(new EdgeId("F1"), FIXED_ROUTE))),
                new Case("FIXED どうしが同じ ID", ANNOTATED, List.of(new ViaInput(V2)), List.of(new FixedRoute(new EdgeId("F4"), FIXED_ROUTE), new FixedRoute(new EdgeId("F4"), FIXED_ROUTE))),
                new Case("図形どうしが同じ ID", List.of(NODE_A, NODE_B, new Node(new NodeId("A"), new Rect(600, 600, 10, 10), 0, true)), List.of(new ViaInput(V2)), List.of()),
                new Case("事前拒否される辺でも同じ ID は拒否", ANNOTATED, List.of(new ViaInput(V3_BAD), new AutoInput(new RouteRequest(new EdgeId("V3"), A_EAST, B_WEST))), List.of()));
        for (Case c : cases) {
            IllegalArgumentException rejected = assertThrows(IllegalArgumentException.class,
                    () -> ViaCandidateA.runOrdered(c.shapes(), c.inputs(), c.fixed(), options, TIMEOUT), c.what());
            assertTrue(rejected.getMessage().contains("duplicate") || rejected.getMessage().contains("edge id used both"), c.what() + ": " + rejected.getMessage());
            assertThrows(IllegalArgumentException.class, () -> ViaCandidateA.plan(c.shapes(), c.inputs(), c.fixed(), options, Set.of()), c.what() + " (plan)");
        }
        // 同種の重複は現行の名前空間 (RoutingRequest) と同じ規則であることの対照。図形と辺が同名の場合は異なる (C08)
        assertThrows(IllegalArgumentException.class, () -> new RoutingRequest(ANNOTATED, List.of(F1, F1), List.of()));
        assertThrows(IllegalArgumentException.class, () -> new RoutingRequest(ANNOTATED, List.of(F1), List.of(new FixedRoute(new EdgeId("F1"), FIXED_ROUTE))));
    }

    // ---- 09c-1 元の辺の端点を仮想ノードを加える前に元の図形だけで検査する ----

    /** 09c §1 の V2。A の EAST (100,110) → B の WEST (400,110) を (250,110) で通る。仮想ノードの既定の内部 ID は __via__V2#0。 */
    private static final ViaSpec V2_LINE = spec(DummyShape.VERTICAL_LINE, via("V2", A_EAST, B_WEST, p(250, 110)), THROUGH_RIGHT);
    /** V2 の仮想ノードの既定の内部 ID。元の図形にはない。0x1 の仮想ノードの EAST/WEST ピンは (250,110) に置かれる。 */
    private static final NodeId DUMMY_ID = new NodeId("__via__V2#0");
    private static final Endpoint DUMMY_EAST = new Endpoint(DUMMY_ID, p(250, 110), Side.EAST);
    private static final Endpoint DUMMY_WEST = new Endpoint(DUMMY_ID, p(250, 110), Side.WEST);
    /** 余白 0 の A・B だけ。09c §1 の再現と同じ図形。 */
    private static final List<Node> PLAIN = List.of(NODE_A, NODE_B);
    private static final Options LINE = Options.graph(DummyShape.VERTICAL_LINE);

    /** 辺 ID ごとの 1 辺 1 結果を引く。 */
    private static ItemResult itemOf(RunResult run, String edgeId) {
        return run.results().stream().filter(r -> r.edgeId().value().equals(edgeId)).findFirst().orElseThrow();
    }

    /**
     * C01〜C04。未定義の端点参照を AUTO／VIA × 始点／終点で再現する。終点は WEST。別の正常な V2 (仮想ノードが同名・同位置)
     * を同居させる。修正前は V2 の仮想ノード追加後の検査を通って、AUTO は Routed、VIA は OK になった (09c §1)。
     * 修正後は不正な辺だけが起動前に失敗し、V2 は成功し、送信内容に不正辺由来の要素がない。
     */
    @Test
    void C01_C04_未定義参照の辺だけ起動前に拒否し_同居するV2は成功する() {
        // 不正な辺 4 種。AUTO は F、VIA は VX (必須点 (300,110) は V2 の点とは別)
        record Bad(String id, Input input, boolean via, boolean source) {
        }
        List<Bad> bads = List.of(
                new Bad("C01 AUTO 始点", new AutoInput(new RouteRequest(new EdgeId("F"), DUMMY_EAST, B_WEST)), false, true),
                new Bad("C02 AUTO 終点", new AutoInput(new RouteRequest(new EdgeId("F"), A_EAST, DUMMY_WEST)), false, false),
                new Bad("C03 VIA 始点", new ViaInput(spec(DummyShape.VERTICAL_LINE, via("VX", DUMMY_EAST, B_WEST, p(300, 110)), THROUGH_RIGHT)), true, true),
                new Bad("C04 VIA 終点", new ViaInput(spec(DummyShape.VERTICAL_LINE, via("VX", A_EAST, DUMMY_WEST, p(300, 110)), THROUGH_RIGHT)), true, false));
        // 対照。V2 単独。不正な AUTO 単独 (仮想ノードがないので現行ルーターが起動前に拒否)
        RunResult v2Only = ViaCandidateA.runOrdered(PLAIN, List.of(new ViaInput(V2_LINE)), List.of(), LINE, TIMEOUT);
        RunResult fOnly = ViaCandidateA.runOrdered(PLAIN, List.of(bads.get(0).input()), List.of(), LINE, TIMEOUT);
        Map<String, String> rows = new LinkedHashMap<>();
        Polyline v2Route = v2Only.results().get(0).via().joined();
        rows.put("control V2 alone", summary(v2Only) + " | req=" + ViaVerificationSpikeTest.describeRequest(v2Only) + " | route=" + ViaCandidateA.describePoints(v2Route));
        rows.put("control F alone (no dummy node)", summary(fOnly) + " | " + fOnly.autoResults().get(0));
        rows.put("before fix (09c §1, 3bdcbe9)", "validate on [A, B]: Optional[ノード __via__V2#0 が接続可能な図形にない] | runOrdered [V2, F]: starts=1 results=[V2:OK F=Routed] "
                + "req shapes=[A, B, __via__V2#0] edges=[F, V2#0, V2#1] | F=(250.0, 110.0) → (400.0, 110.0) (誤接続) | runOrdered [F, V2]: results=[F=Routed V2:OK] | F alone: starts=0 results=[F=Failed]");
        assertEquals(List.of("V2:OK"), described(v2Only));
        assertEquals(0, fOnly.processStarts(), "仮想ノードがなければ現行ルーターも拒否する");
        assertEquals(RouteFailureKind.INVALID_ENDPOINT, ((RouteResult.Failed) fOnly.autoResults().get(0)).kind());

        for (Bad bad : bads) {
            Endpoint expectedEndpoint = bad.source() ? DUMMY_EAST : DUMMY_WEST;
            for (boolean badFirst : new boolean[] {true, false}) {
                List<Input> inputs = badFirst ? List.of(bad.input(), new ViaInput(V2_LINE)) : List.of(new ViaInput(V2_LINE), bad.input());
                RunResult run = ViaCandidateA.runOrdered(PLAIN, inputs, List.of(), LINE, TIMEOUT);
                String expected = bad.via() ? "VX:INVALID_ENDPOINT" : "F=Failed";
                rows.put(bad.id() + (badFirst ? " bad first" : " bad last"), summary(run) + " | req=" + ViaVerificationSpikeTest.describeRequest(run)
                        + " | renamed=" + run.plan().renamed() + " | rejected=" + run.plan().endpointRejections());
                // 不正な辺だけ失敗し、元の位置に返る。V2 は成功
                assertEquals(badFirst ? List.of(expected, "V2:OK") : List.of("V2:OK", expected), described(run), bad.id());
                assertEquals(inputs, run.results().stream().map(ItemResult::input).toList(), bad.id());
                assertFalse(run.graphFailed(), bad.id());
                // 記録。元の辺 ID、始点か終点か、原因 (未定義)、既存の検査の理由。端点は元の入力のまま
                assertEquals(List.of(bad.input().edgeId()), run.plan().invalidEndpointEdgeIds(), bad.id());
                assertEquals(1, run.plan().endpointRejections().size(), bad.id());
                EndpointRejection rejection = run.plan().endpointRejections().get(0);
                assertEquals(bad.source(), rejection.source(), bad.id());
                assertEquals(EndpointProblem.UNDEFINED, rejection.problem(), bad.id());
                assertEquals(expectedEndpoint, rejection.endpoint(), bad.id());
                assertTrue(rejection.reason().contains("__via__V2#0") && rejection.reason().contains("接続可能な図形にない"), rejection.reason());
                String expectedDetail = "辺 " + bad.input().edgeId().value() + " の" + (bad.source() ? "始点" : "終点") + ": " + rejection.reason();
                ItemResult item = run.results().get(badFirst ? 0 : 1);
                assertFalse(item.ok(), bad.id());
                if (bad.via()) {
                    assertEquals(Status.INVALID_ENDPOINT, item.via().outcome().status(), bad.id());
                    assertTrue(item.via().outcome().beforeLaunch(), "起動前");
                    assertTrue(item.via().segments().isEmpty(), "仮想要素・区間を作らない");
                    assertEquals(expectedDetail, item.via().outcome().detail());
                    assertEquals(List.of(), run.viaEdges().stream().filter(e -> e.spec().edge().edgeId().equals(bad.input().edgeId()))
                            .flatMap(e -> e.segments().stream()).toList(), "調査用の報告にも区間はない");
                } else {
                    RouteResult.Failed failed = assertInstanceOf(RouteResult.Failed.class, item.auto(), bad.id());
                    assertEquals(RouteFailureKind.INVALID_ENDPOINT, failed.kind(), "現行ルーターのエッジ単位の失敗と同じ種別");
                    assertEquals(expectedDetail, failed.reason());
                }
                // 送信内容に不正辺由来の要素がない。V2 の仮想ノードの既定の内部 ID __via__V2#0 は端点参照として予約済みなので別名
                assertEquals(1, run.processStarts(), bad.id());
                assertEquals(1, run.requests().size(), bad.id());
                RoutingRequest request = run.requests().get(0);
                assertEquals(List.of("A", "B", "__via__V2#0~1"), shapeIds(run), bad.id() + ": 不正辺の仮想要素はない。V2 の仮想ノードは別名");
                assertEquals(List.of("V2#0", "V2#1"), edgeIds(run), bad.id() + ": 不正辺 (AUTO は辺、VIA は区間) は送らない");
                for (RouteRequest sent : request.edges()) {
                    assertFalse(sent.source().nodeId().equals(DUMMY_ID) || sent.target().nodeId().equals(DUMMY_ID), bad.id() + ": 送信する辺の端点に未定義参照はない");
                }
                assertEquals(List.of("仮想要素 __via__V2#0 → __via__V2#0~1"), run.plan().renamed(), bad.id());
                assertEquals(new NodeId("__via__V2#0~1"), run.plan().dummyIds().get(new DummyKey(V2_ID, 0)), bad.id());
                assertEquals(1, run.plan().segmentsByEdge().size(), bad.id());
                assertTrue(run.plan().dummies().stream().noneMatch(d -> d.id().equals(DUMMY_ID)), bad.id() + ": 予約した名前の仮想ノードはない");
                // V2 の結果は対照 (V2 単独) と同じ。元の図形は不変
                assertEquals(v2Route, itemOf(run, "V2").via().joined(), bad.id());
                assertEquals(PLAIN, run.originalShapes(), bad.id());
                assertTrue(run.notes().stream().anyMatch(n -> n.contains("端点が元の図形に解決できない") && n.contains(bad.input().edgeId().value())),
                        run.notes().toString());
            }
        }
        print("09c-1 C01-C04 undefined endpoint reference", rows);
    }

    /**
     * C05。生成 ID の元の候補と ~1 が既存 ID または未定義参照に一致するとき、再採番は決定的で誤接続がない。
     * 実在する同名の通常ノードへの正当な参照は有効。既存 ID に一致する場合の再採番は B12・B13 で確認済み。
     */
    @Test
    void C05_生成IDの候補が未定義参照に一致したら決定的に再採番し_実在するノードへの参照は有効() {
        Map<String, String> rows = new LinkedHashMap<>();
        // (a) 実在する同名の通常ノード。図形 __via__V2#0 は利用者のノードで、AUTO F の終点はその本体の WEST 辺上。正当な参照
        Node userNode = new Node(DUMMY_ID, new Rect(600, 600, 10, 10), 0, true);
        Endpoint userWest = new Endpoint(DUMMY_ID, p(600, 605), Side.WEST);
        List<Input> inputsA = List.of(new AutoInput(new RouteRequest(new EdgeId("F"), A_EAST, userWest)), new ViaInput(V2_LINE));
        RunResult a = ViaCandidateA.runOrdered(List.of(NODE_A, NODE_B, userNode), inputsA, List.of(), LINE, TIMEOUT);
        rows.put("(a) real node __via__V2#0", summary(a) + " | req=" + ViaVerificationSpikeTest.describeRequest(a) + " | renamed=" + a.plan().renamed());
        assertEquals(List.of("F=Routed", "V2:OK"), described(a), "実在するノードへの参照は有効。予約だけで拒否しない");
        assertTrue(a.plan().endpointRejections().isEmpty());
        assertEquals(List.of("A", "B", "__via__V2#0", "__via__V2#0~1"), shapeIds(a), "利用者の図形はそのまま。仮想ノードは別名");
        assertEquals(List.of("F", "V2#0", "V2#1"), edgeIds(a));
        assertEquals(new NodeId("__via__V2#0~1"), a.plan().dummyIds().get(new DummyKey(V2_ID, 0)));
        assertEquals(1, a.processStarts());

        // (b) 未定義参照 __via__V2#0 と最初の別名 __via__V2#0~1。両方とも元の図形にない。仮想ノードは ~2 になる
        Endpoint altRef = new Endpoint(new NodeId("__via__V2#0~1"), p(250, 120), Side.EAST);
        List<Input> inputsB = List.of(new AutoInput(new RouteRequest(new EdgeId("F1"), DUMMY_EAST, B_WEST)), new ViaInput(V2_LINE),
                new AutoInput(new RouteRequest(new EdgeId("F2"), altRef, B_WEST)));
        Set<String> signatures = new HashSet<>();
        Plan last = null;
        for (int i = 0; i < 10; i++) {
            last = ViaCandidateA.plan(PLAIN, inputsB, List.of(), LINE, Set.of());
            signatures.add(last.toString());
        }
        assertEquals(1, signatures.size(), "同一入力なら再採番は常に同じ");
        assertEquals(new NodeId("__via__V2#0~2"), last.dummyIds().get(new DummyKey(V2_ID, 0)), "元の候補も ~1 も未定義参照として予約済みなので ~2");
        assertEquals(List.of("仮想要素 __via__V2#0 → __via__V2#0~2"), last.renamed());
        assertEquals(List.of(new EdgeId("F1"), new EdgeId("F2")), last.invalidEndpointEdgeIds());
        assertEquals(List.of(EndpointProblem.UNDEFINED, EndpointProblem.UNDEFINED), last.endpointRejections().stream().map(EndpointRejection::problem).toList());
        RunResult b = ViaCandidateA.runOrdered(PLAIN, inputsB, List.of(), LINE, TIMEOUT);
        rows.put("(b) undefined refs __via__V2#0 and ~1", summary(b) + " | req=" + ViaVerificationSpikeTest.describeRequest(b) + " | renamed=" + b.plan().renamed());
        assertEquals(last, b.plan());
        assertEquals(List.of("F1=Failed", "V2:OK", "F2=Failed"), described(b));
        assertEquals(List.of("A", "B", "__via__V2#0~2"), shapeIds(b));
        assertEquals(List.of("V2#0", "V2#1"), edgeIds(b));
        assertTrue(b.requests().get(0).nodes().stream().noneMatch(s -> s.id().value().equals("__via__V2#0") || s.id().value().equals("__via__V2#0~1")),
                "予約した名前の仮想ノードはない。未定義参照の受け先にならない");
        assertEquals(1, b.processStarts());

        // (c) 未定義の端点参照が区間の既定の内部 ID と同じ文字列 (V2#0)。予約集合は 1 つなので区間 0 が別名になる
        List<Input> inputsC = List.of(new AutoInput(new RouteRequest(new EdgeId("F3"), new Endpoint(new NodeId("V2#0"), p(250, 110), Side.EAST), B_WEST)),
                new ViaInput(V2_LINE));
        RunResult c = ViaCandidateA.runOrdered(PLAIN, inputsC, List.of(), LINE, TIMEOUT);
        rows.put("(c) undefined ref equals segment default id V2#0", summary(c) + " | req=" + ViaVerificationSpikeTest.describeRequest(c) + " | renamed=" + c.plan().renamed());
        assertEquals(List.of("F3=Failed", "V2:OK"), described(c));
        assertEquals(List.of("A", "B", "__via__V2#0"), shapeIds(c));
        assertEquals(List.of("V2#0~1", "V2#1"), edgeIds(c));
        assertEquals(List.of("区間 V2#0 → V2#0~1"), c.plan().renamed());
        assertEquals(new EdgeId("V2#0~1"), c.plan().segmentIds().get(new SegmentKey(V2_ID, 0)));
        assertEquals(1, c.processStarts());
        print("09c-1 C05 id reservation vs endpoint references", rows);
    }

    /**
     * C06。元の図形にない ID への接続 (09c-1 当時は接続できない禁止領域への接続。どのノードも接続先になれるようになって
     * 発生しなくなったので未定義 ID に移行。ADR-0020 決定1・3)、辺外の点、向きの不整合、同一ノードを共有する正常辺。
     * 原因別の診断を返し、正常辺の順序と件数を維持する。
     */
    @Test
    void C06_原因別の診断_未定義ID_辺外_同一ノード共有_正常辺の順序と件数を維持() {
        // 元の図形にないノード ID を指す端点。位置はどこでも未定義として拒否される
        Endpoint unknownWest = new Endpoint(new NodeId("Z"), p(190, 110), Side.WEST);
        // A の本体 [0,80,100,60] の EAST 辺は x=100, y∈[80,140]。y=150 は辺外
        Endpoint aOffEdge = new Endpoint(new NodeId("A"), p(100, 150), Side.EAST);
        // 位置は本体の右端だが向きが NORTH (NORTH 辺は y=80)
        Endpoint aWrongSide = new Endpoint(new NodeId("A"), p(100, 110), Side.NORTH);
        RouteRequest fUnknown = new RouteRequest(new EdgeId("F_unknown"), unknownWest, B_WEST);
        RouteRequest fOff = new RouteRequest(new EdgeId("F_off"), aOffEdge, B_WEST);
        RouteRequest fWrongSide = new RouteRequest(new EdgeId("F_side"), A_EAST, aWrongSide);
        RouteRequest fBoth = new RouteRequest(new EdgeId("F_both"), unknownWest, aOffEdge);
        RouteRequest share1 = new RouteRequest(new EdgeId("S1"), A_EAST, B_WEST);
        RouteRequest share2 = new RouteRequest(new EdgeId("S2"), A_EAST, B_WEST);
        ViaSpec vUnknown = spec(DummyShape.VERTICAL_LINE, via("V_unknown", unknownWest, B_WEST, p(250, 110)), THROUGH_RIGHT);
        ViaSpec vOff = spec(DummyShape.VERTICAL_LINE, via("V_off", A_EAST, aOffEdge, p(250, 110)), THROUGH_RIGHT);
        // 対照。同じ接続点を共有する 2 辺だけ
        RunResult control = ViaCandidateA.runOrdered(ANNOTATED, List.of(new AutoInput(share1), new AutoInput(share2)), List.of(), LINE, TIMEOUT);
        assertEquals(List.of("S1=Routed", "S2=Routed"), described(control), "同じノードを共有する辺は拒否しない");

        List<Input> inputs = List.of(new AutoInput(fUnknown), new AutoInput(share1), new ViaInput(vUnknown), new AutoInput(fOff),
                new AutoInput(share2), new ViaInput(vOff), new AutoInput(fWrongSide), new AutoInput(fBoth));
        RunResult run = ViaCandidateA.runOrdered(ANNOTATED, inputs, List.of(), LINE, TIMEOUT);
        Map<String, String> rows = new LinkedHashMap<>();
        rows.put("results", summary(run) + " | req=" + ViaVerificationSpikeTest.describeRequest(run));
        for (ItemResult item : run.results()) {
            rows.put("  " + item.describe(), item.via() != null ? item.via().outcome().detail() : String.valueOf(item.auto()));
        }
        // 元の順序と件数。正常辺 (S1, S2) は Routed
        assertEquals(List.of("F_unknown=Failed", "S1=Routed", "V_unknown:INVALID_ENDPOINT", "F_off=Failed", "S2=Routed",
                "V_off:INVALID_ENDPOINT", "F_side=Failed", "F_both=Failed"), described(run));
        assertEquals(inputs, run.results().stream().map(ItemResult::input).toList());
        assertEquals(8, run.results().size());
        // 原因別の診断。入力順、辺ごとに始点→終点。F_both は両端で 2 件
        List<EndpointRejection> rejections = run.plan().endpointRejections();
        record Expected(String edge, boolean source, EndpointProblem problem, String reasonPart) {
        }
        List<Expected> expected = List.of(
                new Expected("F_unknown", true, EndpointProblem.UNDEFINED, "接続可能な図形にない"),
                new Expected("V_unknown", true, EndpointProblem.UNDEFINED, "接続可能な図形にない"),
                new Expected("F_off", true, EndpointProblem.OFF_EDGE, "辺上にない"),
                new Expected("V_off", false, EndpointProblem.OFF_EDGE, "辺上にない"),
                new Expected("F_side", false, EndpointProblem.OFF_EDGE, "辺上にない"),
                new Expected("F_both", true, EndpointProblem.UNDEFINED, "接続可能な図形にない"),
                new Expected("F_both", false, EndpointProblem.OFF_EDGE, "辺上にない"));
        assertEquals(expected.size(), rejections.size());
        for (int i = 0; i < expected.size(); i++) {
            EndpointRejection r = rejections.get(i);
            assertEquals(expected.get(i).edge(), r.edgeId().value(), "#" + i);
            assertEquals(expected.get(i).source(), r.source(), "#" + i);
            assertEquals(expected.get(i).problem(), r.problem(), "#" + i);
            assertTrue(r.reason().contains(expected.get(i).reasonPart()), "#" + i + ": " + r.reason());
        }
        assertEquals(List.of("F_unknown", "V_unknown", "F_off", "V_off", "F_side", "F_both"),
                run.plan().invalidEndpointEdgeIds().stream().map(EdgeId::value).toList());
        // 理由には要素 ID・座標・向きが出る
        assertTrue(rejections.get(0).reason().contains("ノード Z が接続可能な図形にない"), rejections.get(0).reason());
        assertTrue(rejections.get(2).reason().contains("(100.0, 150.0)") && rejections.get(2).reason().contains("ノード A"), rejections.get(2).reason());
        assertTrue(rejections.get(4).reason().contains("NORTH"), rejections.get(4).reason());
        assertEquals(unknownWest, rejections.get(0).endpoint(), "端点は元の入力のまま");
        // 両端とも不正な辺は「始点 / 終点」を並べる (現行ルーターの endpointProblem と同じ形)
        RouteResult.Failed both = assertInstanceOf(RouteResult.Failed.class, itemOf(run, "F_both").auto());
        assertEquals(RouteFailureKind.INVALID_ENDPOINT, both.kind());
        assertTrue(both.reason().startsWith("辺 F_both の始点: ") && both.reason().contains(" / 辺 F_both の終点: "), both.reason());
        for (String id : List.of("F_unknown", "F_off", "F_side")) {
            assertEquals(RouteFailureKind.INVALID_ENDPOINT, ((RouteResult.Failed) itemOf(run, id).auto()).kind(), id);
        }
        for (String id : List.of("V_unknown", "V_off")) {
            assertEquals(Status.INVALID_ENDPOINT, itemOf(run, id).via().outcome().status(), id);
            assertTrue(itemOf(run, id).via().outcome().beforeLaunch(), id);
            assertTrue(itemOf(run, id).via().segments().isEmpty(), id);
        }
        // 正常辺は 2 辺とも配線され、対照と同じ点列。送信内容に不正辺由来の要素がない
        assertEquals(1, run.processStarts());
        assertEquals(List.of("S1", "S2"), edgeIds(run));
        assertEquals(List.of("A", "B", "NOTE-001003"), shapeIds(run), "不正辺の仮想要素はない");
        assertEquals(control.results().get(0).auto(), itemOf(run, "S1").auto(), "共有辺 1 は対照と同じ");
        assertEquals(control.results().get(1).auto(), itemOf(run, "S2").auto(), "共有辺 2 は対照と同じ");
        assertEquals(6, run.autoResults().size(), "調査用の AUTO の列は元の 6 辺 (拒否 4 + 正常 2)、入力順");
        assertEquals(List.of("F_unknown", "S1", "F_off", "S2", "F_side", "F_both"), run.autoResults().stream().map(RouteResult::edgeId).map(EdgeId::value).toList());
        // V_unknown・V_off の必須点 (250,110) は注釈の禁止領域の内部でもある。端点が解決しないことを優先し、
        // 起動前検査の INPUT_CONTRADICTION にはしない (現行ルーターも端点を先に検証する)。上書きしたことは記録に残す
        assertTrue(run.notes().stream().anyMatch(n -> n.startsWith("起動前検査の理由より端点の不成立を優先した辺") && n.contains("V_unknown") && n.contains("V_off")),
                run.notes().toString());
        assertEquals(2, run.viaEdges().size());
        assertFalse(run.graphFailed());
        print("09c-1 C06 diagnostics by cause", rows);
    }

    /**
     * C07。全件拒否は起動 0 回で全辺の個別失敗を入力順で返す。拒否とグラフ障害の併発は全体失敗だけを返し、
     * 事前拒否分を含め公開用の個別結果は返さない (調査用の記録とは区別する)。
     */
    @Test
    void C07_全件拒否は起動0回で個別失敗_拒否とグラフ障害の併発は全体失敗だけ() {
        Map<String, String> rows = new LinkedHashMap<>();
        RouteRequest f = new RouteRequest(new EdgeId("F"), DUMMY_EAST, B_WEST);
        ViaSpec vx = spec(DummyShape.VERTICAL_LINE, via("VX", DUMMY_EAST, B_WEST, p(300, 110)), THROUGH_RIGHT);
        // (1) 全件拒否 (端点)。AUTO と VIA の両順。起動 0 回、各失敗を入力順で返す
        for (boolean autoFirst : new boolean[] {true, false}) {
            List<Input> inputs = autoFirst ? List.<Input>of(new AutoInput(f), new ViaInput(vx)) : List.<Input>of(new ViaInput(vx), new AutoInput(f));
            RunResult run = ViaCandidateA.runOrdered(PLAIN, inputs, List.of(F4), LINE, TIMEOUT);
            rows.put("all rejected " + (autoFirst ? "[F, VX]" : "[VX, F]"), summary(run) + " | notes=" + run.notes());
            assertEquals(autoFirst ? List.of("F=Failed", "VX:INVALID_ENDPOINT") : List.of("VX:INVALID_ENDPOINT", "F=Failed"), described(run));
            assertEquals(inputs, run.results().stream().map(ItemResult::input).toList());
            assertEquals(0, run.processStarts(), "起動 0 回");
            assertTrue(run.requests().isEmpty(), "ルーターに要求を渡さない");
            assertTrue(run.plan().dummies().isEmpty());
            assertTrue(run.plan().segmentsByEdge().isEmpty());
            assertEquals(RoutingResult.Completed.class, run.graphResult().getClass(), "制約違反・端点不正と、グラフ全体の失敗は別");
            assertTrue(run.results().stream().noneMatch(ItemResult::ok));
            assertEquals(List.of(F4), run.fixedRoutes(), "FIXED は不変で結果には含まれない");
            assertEquals(1, run.results().stream().filter(r -> r.via() != null).count());
            assertEquals(1, run.results().stream().filter(r -> r.auto() != null).count());
        }
        // (2) 端点の拒否 (AUTO F) + 起動前検査の拒否 (V3) + グラフ障害の模擬 → 全体失敗だけ
        List<Input> inputs = List.of(new AutoInput(f), new ViaInput(V3_BAD), new ViaInput(V2));
        record Mock(String id, UnaryOperator<ElkLayoutInvoker> decorator, RoutingFailureKind kind, int starts) {
        }
        List<Mock> mocks = List.of(
                new Mock("abnormal exit", inner -> root -> {
                    throw new LibavoidServerException("Libavoid error: libavoid-server: orthogonal.cpp:1561: Assertion 'result.second' failed. "
                            + "Process terminated with exit value 134");
                }, RoutingFailureKind.ABNORMAL_EXIT, 0),
                new Mock("protocol error (segment dropped)", inner -> root -> {
                    inner.layout(root);
                    for (ElkEdge edge : root.getContainedEdges()) {
                        if ("V2#1".equals(edge.getIdentifier())) {
                            edge.getSections().clear();
                        }
                    }
                }, RoutingFailureKind.PROTOCOL_ERROR, 1));
        for (Mock mock : mocks) {
            RunResult run = ViaCandidateA.runOrdered(ANNOTATED, inputs, List.of(F4), LINE, TIMEOUT, mock.decorator());
            rows.put(mock.id(), "graph=" + ((RoutingResult.Failed) run.graphResult()).kind() + " | results=" + run.describeResults()
                    + " | via=[" + run.viaEdges().stream().map(e -> e.spec().edge().edgeId().value() + ":" + e.outcome().status()).toList()
                    + "] auto=" + run.autoResults() + " | starts=" + run.processStarts() + " | notes=" + run.notes());
            assertEquals(mock.kind(), ((RoutingResult.Failed) run.graphResult()).kind());
            assertEquals(mock.starts(), run.processStarts());
            // 公開を想定した個別結果は、事前拒否分 (INPUT_CONTRADICTION、INVALID_ENDPOINT) も含めて返さない
            assertTrue(run.results().isEmpty(), "全体の失敗だけを返す");
            assertEquals(List.of(Status.INPUT_CONTRADICTION, Status.GRAPH_FAILED), run.viaEdges().stream().map(e -> e.outcome().status()).toList());
            // 調査用の記録には、端点拒否の AUTO と起動前検査の拒否が残る
            assertEquals(1, run.autoResults().size());
            assertEquals(RouteFailureKind.INVALID_ENDPOINT, ((RouteResult.Failed) run.autoResults().get(0)).kind());
            assertEquals(List.of(new EdgeId("F")), run.plan().invalidEndpointEdgeIds());
            assertTrue(run.notes().stream().anyMatch(n -> n.contains("V3") && n.contains("F") && n.contains("同時")), run.notes().toString());
            assertEquals(List.of(F4), run.fixedRoutes());
        }
        // (3) 端点の拒否だけで送信対象が V2 だけでも同じ
        RunResult solo = ViaCandidateA.runOrdered(PLAIN, List.of(new AutoInput(f), new ViaInput(V2_LINE)), List.of(), LINE, TIMEOUT,
                mocks.get(1).decorator());
        rows.put("endpoint rejection only + graph failure", "graph=" + ((RoutingResult.Failed) solo.graphResult()).kind() + " | results=" + solo.describeResults()
                + " | auto=" + solo.autoResults() + " | notes=" + solo.notes());
        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, ((RoutingResult.Failed) solo.graphResult()).kind());
        assertTrue(solo.results().isEmpty());
        assertEquals(1, solo.autoResults().size());
        assertTrue(solo.notes().stream().anyMatch(n -> n.contains("[F]") && n.contains("同時")), solo.notes().toString());
        print("09c-1 C07 all rejected / rejection + graph failure", rows);
    }

    // ---- 09c-2 ID の契約差を記録する ----

    /**
     * C08。図形と辺が同名の場合と、同種の重複の場合について、現行 {@code RoutingRequest} の生成と試作 {@code plan} の挙動を
     * 並べて記録する。現行は図形と辺を別々に検査し、試作は一つの集合で拒否する。表は結果書に残し、方針は計画 10 で決める。
     * 試作固有の拒否をここで期待値として固定しない (挙動の記録と、差が 2 種類だけであることの確認)。
     */
    @Test
    void C08_図形と辺が同名の場合と同種の重複_現行RoutingRequestと試作planの挙動を並べて記録する() {
        Options options = LINE;
        Node obstacleX = new Node(new NodeId("X"), new Rect(600, 600, 10, 10), 0, true);
        Node obstacleA = new Node(new NodeId("A"), new Rect(600, 600, 10, 10), 0, true);
        RouteRequest edgeA = new RouteRequest(new EdgeId("A"), A_EAST, B_WEST);
        RouteRequest edgeX = new RouteRequest(new EdgeId("X"), A_EAST, B_WEST);
        ViaSpec viaA = spec(DummyShape.VERTICAL_LINE, via("A", A_EAST, B_WEST, p(250, 110)), THROUGH_RIGHT);
        ViaSpec v2OtherPoint = spec(DummyShape.VERTICAL_LINE, via("V2", A_EAST, B_WEST, p(250, 140)), THROUGH_RIGHT);
        record Case(String what, List<Node> shapes, List<Input> inputs, List<RouteRequest> autos, List<FixedRoute> fixed,
                boolean requestAccepts, boolean planAccepts) {
        }
        List<Case> cases = List.of(
                // 図形と辺が同名 (異種)。現行は受理、試作は拒否
                new Case("Node A + AUTO 辺 A", List.of(NODE_A, NODE_B), List.of(new AutoInput(edgeA)), List.of(edgeA), List.of(), true, false),
                new Case("注釈 X + AUTO 辺 X", List.of(NODE_A, NODE_B, obstacleX), List.of(new AutoInput(edgeX)), List.of(edgeX), List.of(), true, false),
                new Case("Node A + FIXED A", List.of(NODE_A, NODE_B), List.of(), List.of(), List.of(new FixedRoute(new EdgeId("A"), FIXED_ROUTE)), true, false),
                // 同種の重複。両方とも拒否
                new Case("Node A + 注釈 A (図形どうし)", List.of(NODE_A, obstacleA), List.of(), List.of(), List.of(), false, false),
                new Case("AUTO 辺 F1 が 2 本", ANNOTATED, List.of(new AutoInput(F1), new AutoInput(F1)), List.of(F1, F1), List.of(), false, false),
                new Case("FIXED F4 が 2 本", ANNOTATED, List.of(), List.of(), List.of(F4, F4), false, false),
                new Case("AUTO 辺 F1 + FIXED F1", ANNOTATED, List.of(new AutoInput(F1)), List.of(F1), List.of(new FixedRoute(new EdgeId("F1"), FIXED_ROUTE)), false, false),
                // VIA を含む重複。現行には VIA がないので、VIA を AUTO とみなした場合の比較
                new Case("Node A + VIA 辺 A (VIA は現行にない)", List.of(NODE_A, NODE_B), List.of(new ViaInput(viaA)), List.of(edgeA), List.of(), true, false),
                new Case("VIA V2 が 2 本 (VIA は現行にない)", ANNOTATED, List.of(new ViaInput(V2), new ViaInput(v2OtherPoint)), List.of(), List.of(), true, false),
                new Case("VIA V2 + FIXED V2 (VIA は現行にない)", ANNOTATED, List.of(new ViaInput(V2)), List.of(), List.of(new FixedRoute(new EdgeId("V2"), FIXED_ROUTE)), true, false),
                // 同種 (FIXED どうし) は VIA の有無に関係なく同じ
                new Case("VIA V2 + FIXED F4 + FIXED F4", ANNOTATED, List.of(new ViaInput(V2)), List.of(), List.of(F4, F4), false, false));
        Map<String, String> rows = new LinkedHashMap<>();
        int differences = 0;
        for (Case c : cases) {
            String request;
            boolean requestAccepted;
            try {
                new RoutingRequest(c.shapes(), c.autos(), c.fixed());
                request = "受理";
                requestAccepted = true;
            } catch (IllegalArgumentException e) {
                request = "拒否: " + e.getMessage();
                requestAccepted = false;
            }
            String plan;
            boolean planAccepted;
            try {
                ViaCandidateA.plan(c.shapes(), c.inputs(), c.fixed(), options, Set.of());
                plan = "受理";
                planAccepted = true;
            } catch (IllegalArgumentException e) {
                plan = "拒否: " + e.getMessage();
                planAccepted = false;
            }
            rows.put(c.what(), "RoutingRequest=" + request + " | plan=" + plan);
            assertEquals(c.requestAccepts(), requestAccepted, c.what() + " (RoutingRequest)");
            assertEquals(c.planAccepts(), planAccepted, c.what() + " (plan)");
            if (requestAccepted != planAccepted) {
                differences++;
            }
        }
        // 差があるのは「図形と辺が同名」の 3 条件だけ (VIA を AUTO とみなすと 6 条件)。同種の重複は同じ
        assertEquals(6, differences, "差の数");
        print("09c-2 C08 ID contract differences", rows);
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

    /**
     * V12x (09a-7)。10×10・119 辺。C09 では元の {@code grid.edges} を順に AUTO または VIA に変換した入力列を
     * {@code runOrdered} に渡し、119 辺 (VIA 8、AUTO 111) の順序が毎回元のグリッドと一致することを確かめる。
     * 水平だけのセット (E0〜E7) と縦横・複数点のセット (E0〜E3、E9、E19、E29、E39) × 余白 0・4 × 元の経路上・経路外。
     */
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
                    Map<EdgeId, ViaSpec> viaById = new LinkedHashMap<>();
                    for (GridVia gv : vias) {
                        RouteRequest original = grid.edges().stream().filter(e -> e.edgeId().equals(gv.edgeId())).findFirst().orElseThrow();
                        viaById.put(gv.edgeId(), new ViaSpec(new ViaEdge(gv.edgeId(), original.source(), original.target(), gv.vias()), gv.sides(),
                                gv.sides().stream().map(ViaCandidateA::lineFor).toList()));
                    }
                    // C09。元の grid.edges を順に AUTO または VIA に変換した入力列。VIA を先頭にまとめる旧ラッパー (run) は使わない
                    List<Input> inputs = new ArrayList<>(grid.edges().size());
                    for (RouteRequest edge : grid.edges()) {
                        ViaSpec spec = viaById.get(edge.edgeId());
                        inputs.add(spec == null ? new AutoInput(edge) : new ViaInput(spec));
                    }
                    List<Input> orderedInputs = List.copyOf(inputs);
                    List<Integer> viaPositions = new ArrayList<>();
                    for (int i = 0; i < orderedInputs.size(); i++) {
                        if (orderedInputs.get(i) instanceof ViaInput) {
                            viaPositions.add(i);
                        }
                    }
                    assertEquals(grid.edges().size(), orderedInputs.size());
                    assertEquals(8, viaPositions.size(), "VIA は 8 本");
                    assertEquals(grid.edges().size() - 8, orderedInputs.size() - viaPositions.size(), "AUTO は 111 本");
                    // 混在していること。縦横混在のセットは VIA の間に AUTO がある (E0〜E3、E9、E19、E29、E39)。水平だけのセットは
                    // 先頭 8 本 (E0〜E7) が VIA で、このセットに限っては旧ラッパーと同じ列になる
                    if (set.equals("mixed")) {
                        assertEquals(List.of(0, 1, 2, 3, 9, 19, 29, 39), viaPositions, "AUTO を挟んで混在する");
                    } else {
                        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7), viaPositions);
                    }
                    List<ViaSpec> specs = new ArrayList<>(viaById.values());
                    List<RouteRequest> rest = grid.edges().stream().filter(e -> !viaById.containsKey(e.edgeId())).toList();

                    // 同一 JVM から 10 回 (要求ごとに新規プロセス)。全反復で全辺の結果件数・ID・順序・成功・失敗・点列を比べる
                    List<RunResult> runs = new ArrayList<>();
                    List<Long> millis = new ArrayList<>();
                    for (int i = 0; i < 10; i++) {
                        RunResult run = ViaCandidateA.runOrdered(grid.nodes(), orderedInputs, List.of(), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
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
                    System.out.println("via 09c-3 C09 V12x: margin=" + margin + " " + (onRoute ? "on-route" : "off-route") + " set=" + set
                            + " vias=" + specs.stream().mapToInt(s -> s.edge().viaPoints().size()).sum() + " points on " + specs.size() + " edges"
                            + " of " + grid.edges().size() + " viaPositions=" + viaPositions
                            + " | statuses(run1)=" + statuses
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
                    // 不変条件 (全反復・全辺)。C09: 結果の列は元のグリッド (grid.edges) の 119 辺の ID と順序に一致
                    List<EdgeId> gridIds = grid.edges().stream().map(RouteRequest::edgeId).toList();
                    assertEquals(119, gridIds.size());
                    for (RunResult run : runs) {
                        assertEquals(specs.size(), run.viaEdges().size(), "元の VIA の辺ごとに 1 件");
                        assertEquals(rest.size(), run.autoResults().size(), "残りの AUTO の辺ごとに 1 件");
                        assertEquals(specs.stream().map(s -> s.edge().edgeId()).toList(),
                                run.viaEdges().stream().map(e -> e.spec().edge().edgeId()).toList(), "ID は入力順");
                        assertEquals(rest.stream().map(RouteRequest::edgeId).toList(), run.autoResults().stream().map(RouteResult::edgeId).toList());
                        assertEquals(specs.size() + rest.size(), grid.edges().size());
                        // 各回で元 ID 列と照合。119 辺 (VIA 8、AUTO 111) の順序は毎回元のグリッドと一致する
                        assertEquals(orderedInputs, run.inputs(), "入力列は元のグリッド順のまま");
                        assertEquals(gridIds, run.results().stream().map(ItemResult::edgeId).toList(), "結果の列は元の 119 辺、グリッド順");
                        assertEquals(orderedInputs, run.results().stream().map(ItemResult::input).toList(), "各結果は元の入力を指す");
                        assertEquals(viaPositions, positionsOf(run.results(), true), "VIA の位置は毎回同じ");
                        assertEquals(grid.edges().size(), run.results().size());
                        assertTrue(run.results().stream().allMatch(ItemResult::ok), "すべて成功: " + run.describeResults());
                        assertEquals(1, run.processStarts(), "1 グラフ = 1 起動");
                        assertEquals(ElkGraphMapper.shapeBufferDistance(grid.nodes(), run.requests().get(0).edges()), run.buffer());
                        assertFalse(run.graphFailed(), "グラフ全体の失敗はない");
                        assertTrue(run.plan().endpointRejections().isEmpty(), "グリッドの端点はすべて元の図形に解決する");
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

    /** 1 辺 1 結果の列のうち VIA (または AUTO) の位置 (0 から)。 */
    private static List<Integer> positionsOf(List<ItemResult> results, boolean via) {
        List<Integer> positions = new ArrayList<>();
        for (int i = 0; i < results.size(); i++) {
            if ((results.get(i).via() != null) == via) {
                positions.add(i);
            }
        }
        return positions;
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
