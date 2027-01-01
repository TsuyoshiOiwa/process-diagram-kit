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
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 内部 ID の発行 (ADR-0011 決定6) と復元の対応表 (決定7)。受入試験 I01〜I06 のうち、発行器と計画だけで確かめられる部分。
 * ルーターを通す部分は {@link LibavoidEdgeRouterTest}。
 */
class ViaPlanTest {

    private static final Node A = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 0, true);
    private static final Node B = new Node(new NodeId("B"), new Rect(400, 80, 100, 60), 0, true);
    private static final Endpoint A_EAST = new Endpoint(new NodeId("A"), new Point(100, 110), Side.EAST);
    private static final Endpoint B_WEST = new Endpoint(new NodeId("B"), new Point(400, 110), Side.WEST);

    private static RouteRequest via(String id, Point... vias) {
        return new RouteRequest(new EdgeId(id), A_EAST, B_WEST, List.of(vias));
    }

    private static RouteRequest auto(String id) {
        return new RouteRequest(new EdgeId(id), A_EAST, B_WEST);
    }

    private static RoutingRequest request(List<Node> extra, List<RouteRequest> edges, List<FixedRoute> fixed) {
        List<Node> shapes = new ArrayList<>(List.of(A, B));
        shapes.addAll(extra);
        return new RoutingRequest(shapes, edges, fixed);
    }

    private static RoutingRequest request(List<RouteRequest> edges, List<FixedRoute> fixed) {
        return request(List.of(), edges, fixed);
    }

    /** 対応表の署名。区間と仮想要素の「元の鍵 → 内部 ID」を入力順に並べる。 */
    private static String signature(ViaPlan plan) {
        StringBuilder sb = new StringBuilder();
        for (RouteRequest edge : plan.viaEdges()) {
            for (int k = 0; k <= edge.viaPoints().size(); k++) {
                sb.append(edge.edgeId().value()).append('#').append(k).append("→").append(plan.segmentId(edge.edgeId(), k).value()).append(' ');
            }
            for (int i = 0; i < edge.viaPoints().size(); i++) {
                sb.append("__via__").append(edge.edgeId().value()).append('#').append(i).append("→")
                        .append(plan.dummyId(edge.edgeId(), i).value()).append(' ');
            }
        }
        return sb.toString();
    }

    @Test
    void 希望名は辺IDから決まり衝突しなければそのまま使う() {
        RoutingRequest request = request(List.of(via("V2", new Point(250, 60))), List.of());
        ViaPlan plan = ViaPlan.build(request, request.edges());

        assertEquals(new EdgeId("V2#0"), plan.segmentId(new EdgeId("V2"), 0));
        assertEquals(new EdgeId("V2#1"), plan.segmentId(new EdgeId("V2"), 1));
        assertEquals(new NodeId("__via__V2#0"), plan.dummyId(new EdgeId("V2"), 0));
        assertEquals(new ViaPlan.SegmentKey(new EdgeId("V2"), 1), plan.segmentOf(new EdgeId("V2#1")).orElseThrow());
        assertEquals(new ViaPlan.DummyKey(new EdgeId("V2"), 0), plan.dummyOf(new NodeId("__via__V2#0")).orElseThrow());
        assertTrue(plan.dummyOf(new NodeId("A")).isEmpty(), "元の図形は対応表にない");
        assertTrue(plan.segmentOf(new EdgeId("F1")).isEmpty(), "AUTO の辺は対応表にない");
    }

    @Test
    void 図形と辺は別々の名前空間で同名を受理する_I02() {
        // Node A と VIA 辺 A (10 の P1-a は AUTO 辺 A で実測。ここでは VIA 辺 A とその生成物で確認)。図形と辺が同じ
        // 文字列でも取り合いにならない (ADR-0011 決定1)
        RouteRequest viaA = via("A", new Point(250, 60));
        RoutingRequest request = request(List.of(viaA), List.of());
        ViaPlan plan = ViaPlan.build(request, List.of(viaA));

        assertEquals(new EdgeId("A#0"), plan.segmentId(new EdgeId("A"), 0), "区間 A#0 は辺の名前空間。Node A とは別の名前空間");
        assertEquals(new NodeId("__via__A#0"), plan.dummyId(new EdgeId("A"), 0), "仮想要素は図形の名前空間。Node A と衝突しない");
        assertEquals(List.of("__via__A#0"), plan.expand(List.of(viaA), plan.axisCandidates()).dummies().stream()
                .map(d -> d.id().value()).toList());
    }

    @Test
    void 生成物どうしは同じ名前空間で希望名が一致しない_I04() {
        // VIA F と VIA __via__F。区間 __via__F#0 (辺) と仮想要素 __via__F#0 (図形) は同じ文字列だが別々の名前空間なので取り合わない
        RouteRequest f = via("F", new Point(250, 60));
        RouteRequest viaViaF = via("__via__F", new Point(250, 140));
        ViaPlan forward = ViaPlan.build(request(List.of(f, viaViaF), List.of()), List.of(f, viaViaF));
        ViaPlan reversed = ViaPlan.build(request(List.of(viaViaF, f), List.of()), List.of(viaViaF, f));

        for (ViaPlan plan : List.of(forward, reversed)) {
            assertEquals(new EdgeId("__via__F#0"), plan.segmentId(new EdgeId("__via__F"), 0));
            assertEquals(new EdgeId("__via__F#1"), plan.segmentId(new EdgeId("__via__F"), 1));
            assertEquals(new NodeId("__via__F#0"), plan.dummyId(new EdgeId("F"), 0));
            assertEquals(new NodeId("__via____via__F#0"), plan.dummyId(new EdgeId("__via__F"), 0));
        }
        // 入力順を変えても各生成物の対応 (元の鍵 → 内部 ID) は同じ。並びだけが入力順に従う。別名 (~) は発生しない。
        // 署名の文字列は「元の鍵の文字列 → 内部 ID」で、区間と仮想要素を区別しないので 6 項目のうち 5 種類になる
        // (F の仮想要素 0 と __via__F の区間 0 はどちらも「__via__F#0 → __via__F#0」。別々の名前空間なので取り合わない)
        assertEquals(5, set(signature(forward)).size());
        assertEquals(set(signature(forward)), set(signature(reversed)));
        assertEquals("F#0→F#0 F#1→F#1 __via__F#0→__via__F#0 ", signature(forward).substring(0, "F#0→F#0 F#1→F#1 __via__F#0→__via__F#0 ".length()));
        assertTrue(signature(reversed).endsWith(" __via____via__F#0→__via____via__F#0 F#0→F#0 F#1→F#1 __via__F#0→__via__F#0 "), signature(reversed));
        assertFalse(signature(forward).contains("~"), "別名なし: " + signature(forward));
        assertFalse(signature(reversed).contains("~"));
    }

    private static java.util.Set<String> set(String signature) {
        return new java.util.HashSet<>(List.of(signature.trim().split(" ")));
    }

    @Test
    void 利用者のIDと衝突した生成物だけが決定的な別名になる_I03_I04() {
        // 図形 __via__V2#0 (利用者) と VIA V2 → 仮想要素は __via__V2#0~1。
        // AUTO 辺 V2#0 と V2#0~1 → 区間 0 の希望名 V2#0 は ~1 も使用済みなので ~2 (連番候補が使用済みなら飛ぶ)
        Node userDummy = new Node(new NodeId("__via__V2#0"), new Rect(600, 600, 10, 10), 0, true);
        RouteRequest v2 = via("V2", new Point(250, 60));
        RouteRequest collision0 = auto("V2#0");
        RouteRequest collision1 = auto("V2#0~1");
        RoutingRequest request = request(List.of(userDummy), List.of(v2, collision0, collision1), List.of());

        ViaPlan plan = ViaPlan.build(request, List.of(v2));

        assertEquals(new NodeId("__via__V2#0~1"), plan.dummyId(new EdgeId("V2"), 0));
        assertEquals(new EdgeId("V2#0~2"), plan.segmentId(new EdgeId("V2"), 0), "~1 も利用済みなので ~2");
        assertEquals(new EdgeId("V2#1"), plan.segmentId(new EdgeId("V2"), 1), "区間 1 の希望名 V2#1 は空いている");
    }

    @Test
    void 未定義参照も予約して仮想要素の受け先にならない_I06() {
        // AUTO F の始点が未定義の __via__V2#0 (250,110)。予約により仮想要素は __via__V2#0~1 になり、F の参照が仮想要素に
        // 解決されることはない (実在は起動前検査の端点検査だけで決まる。予約は衝突の回避だけ)
        RouteRequest f = new RouteRequest(new EdgeId("F"),
                new Endpoint(new NodeId("__via__V2#0"), new Point(250, 110), Side.EAST), B_WEST);
        RouteRequest v2 = via("V2", new Point(250, 110));
        RoutingRequest request = request(List.of(f, v2), List.of());

        ViaPlan plan = ViaPlan.build(request, List.of(v2));

        assertEquals(new NodeId("__via__V2#0~1"), plan.dummyId(new EdgeId("V2"), 0));
        assertEquals("__via__V2#0~1", plan.expand(List.of(v2), plan.axisCandidates()).dummies().get(0).id().value());
    }

    @Test
    void 予約は冪等で同じノードを複数の辺が参照しても拒否にならない_I04() {
        RouteRequest f1 = auto("F1");
        RouteRequest f2 = auto("F2");
        RouteRequest v2 = via("V2", new Point(250, 60));
        RoutingRequest request = request(List.of(f1, f2, v2), List.of());

        ViaPlan plan = ViaPlan.build(request, List.of(v2));

        assertEquals(new NodeId("__via__V2#0"), plan.dummyId(new EdgeId("V2"), 0), "A・B を 3 本が参照しても別名にならない");
        assertEquals(List.of(new EdgeId("F1"), new EdgeId("F2"), new EdgeId("V2#0"), new EdgeId("V2#1")),
                plan.expand(List.of(f1, f2, v2), plan.axisCandidates()).edges().stream().map(RouteRequest::edgeId).toList());
    }

    @Test
    void FIXEDの辺IDも辺の名前空間に予約される_I01() {
        // FIXED V2#1 があると、VIA V2 の区間 1 の希望名 V2#1 は別名になる (配線には渡さないが予約はする)
        RouteRequest v2 = via("V2", new Point(250, 60));
        FixedRoute fixed = new FixedRoute(new EdgeId("V2#1"), Polyline.of(new Point(100, 140), new Point(400, 140)));
        RoutingRequest request = request(List.of(v2), List.of(fixed));

        ViaPlan plan = ViaPlan.build(request, List.of(v2));

        assertEquals(new EdgeId("V2#0"), plan.segmentId(new EdgeId("V2"), 0));
        assertEquals(new EdgeId("V2#1~1"), plan.segmentId(new EdgeId("V2"), 1));
    }

    @Test
    void 拒否する辺のIDも予約されるが仮想要素と区間は作らない_I01() {
        // 起動前検査で拒否される V3 の ID は予約されるが、V3 の生成物はない
        RouteRequest v2 = via("V2", new Point(250, 60));
        RouteRequest v3 = via("V3", new Point(250, 60));
        RoutingRequest request = request(List.of(v2, v3), List.of());

        ViaPlan plan = ViaPlan.build(request, List.of(v2));

        assertEquals(List.of(v2), plan.viaEdges());
        assertTrue(plan.segmentOf(new EdgeId("V3#0")).isEmpty(), "V3 の区間はない");
    }

    @Test
    void 展開はA_lineでピンは必須点上に置く() {
        // 必須点 0 (250,60): D = P2 − P0 = (150, 30) → W>E。必須点 1 (250,140): D = P3 − P1 = (150, 50) → W>E。
        // 水平通過は幅 0 × 高さ 1 の縦線、ピン WEST/EAST は必須点そのもの
        RouteRequest v2 = via("V2", new Point(250, 60), new Point(250, 140));
        ViaPlan plan = ViaPlan.build(request(List.of(v2), List.of()), List.of(v2));

        ViaPlan.Graph graph = plan.expand(List.of(v2), plan.axisCandidates());

        assertEquals(2, graph.dummies().size());
        ViaDummy d0 = graph.dummies().get(0);
        assertEquals(new Rect(250, 59.5, 0, 1), d0.body());
        assertEquals(new Point(250, 60), d0.arrival().position());
        assertEquals(Side.WEST, d0.arrival().side());
        assertEquals(Side.EAST, d0.departure().side());
        ViaDummy d1 = graph.dummies().get(1);
        assertEquals(new Rect(250, 139.5, 0, 1), d1.body());
        assertEquals(Side.WEST, d1.arrival().side());
        assertEquals(Side.EAST, d1.departure().side());
        assertEquals(3, graph.edges().size(), "n = 2 → 3 区間");
        assertEquals(List.of(new EdgeId("V2#0"), new EdgeId("V2#1"), new EdgeId("V2#2")),
                graph.edges().stream().map(RouteRequest::edgeId).toList());
        assertEquals(A_EAST, graph.edges().get(0).source());
        assertEquals(d0.arrival(), graph.edges().get(0).target());
        assertEquals(d0.departure(), graph.edges().get(1).source());
        assertEquals(d1.arrival(), graph.edges().get(1).target());
        assertEquals(d1.departure(), graph.edges().get(2).source());
        assertEquals(B_WEST, graph.edges().get(2).target());
    }

    @Test
    void 垂直通過は幅1x高さ0の横線でピンはNORTH_SOUTH() {
        // T の SOUTH (50,100) → U の NORTH (50,400)、必須点 (50,250)。D = (0, 300) → N>S
        Node t = new Node(new NodeId("T"), new Rect(0, 0, 100, 100), 0, true);
        Node u = new Node(new NodeId("U"), new Rect(0, 400, 100, 100), 0, true);
        Endpoint tSouth = new Endpoint(new NodeId("T"), new Point(50, 100), Side.SOUTH);
        Endpoint uNorth = new Endpoint(new NodeId("U"), new Point(50, 400), Side.NORTH);
        RouteRequest v = new RouteRequest(new EdgeId("V"), tSouth, uNorth, List.of(new Point(50, 250)));
        ViaPlan plan = ViaPlan.build(new RoutingRequest(List.of(t, u), List.of(v), List.of()), List.of(v));

        ViaPlan.Graph graph = plan.expand(List.of(v), plan.axisCandidates());

        ViaDummy d0 = graph.dummies().get(0);
        assertEquals(new Rect(49.5, 250, 1, 0), d0.body());
        assertEquals(Side.NORTH, d0.arrival().side());
        assertEquals(Side.SOUTH, d0.departure().side());
        assertEquals(new Point(50, 250), d0.arrival().position());
        assertEquals(new Point(50, 250), d0.departure().position());
    }

    @Test
    void 展開は入力順に辺を並べVIAはその位置で区間に展開する() {
        RouteRequest v2 = via("V2", new Point(250, 60));
        RouteRequest f1 = auto("F1");
        RouteRequest v3 = via("V3", new Point(250, 140));
        ViaPlan plan = ViaPlan.build(request(List.of(v2, f1, v3), List.of()), List.of(v2, v3));

        ViaPlan.Graph graph = plan.expand(List.of(v2, f1, v3), plan.axisCandidates());

        assertEquals(List.of(new EdgeId("V2#0"), new EdgeId("V2#1"), new EdgeId("F1"), new EdgeId("V3#0"), new EdgeId("V3#1")),
                graph.edges().stream().map(RouteRequest::edgeId).toList());
        assertEquals(List.of("__via__V2#0", "__via__V3#0"), graph.dummies().stream().map(d -> d.id().value()).toList());
    }

    @Test
    void 対応表は同じ入力から常に同じになる_I05() {
        RouteRequest v2 = via("V2", new Point(250, 60));
        RouteRequest f1 = auto("F1");
        RouteRequest v3 = via("V3", new Point(250, 140), new Point(150, 140));

        Map<String, Integer> signatures = new LinkedHashMap<>();
        for (int i = 0; i < 10; i++) {
            ViaPlan plan = ViaPlan.build(request(List.of(v2, f1, v3), List.of()), List.of(v2, v3));
            signatures.merge(signature(plan), 1, Integer::sum);
        }
        assertEquals(1, signatures.size(), "反復で 1 種類: " + signatures);

        List<String> parallel = IntStream.range(0, 64).parallel().mapToObj(i -> {
            ViaPlan plan = ViaPlan.build(request(List.of(v2, f1, v3), List.of()), List.of(v2, v3));
            return signature(plan);
        }).distinct().toList();
        assertEquals(List.of(signatures.keySet().iterator().next()), parallel, "並列 (64) でも反復と同じ 1 種類");
        assertNotEquals("", parallel.get(0));
    }

    // ---- 12a R4 復元は試行で送った分割辺を使う ----

    @Test
    void グラフの分割辺はその試行の候補の向きを両端に持ちEdgeIdで引ける_R4() {
        // 必須点 0 (250,60) の主軸規則は W>E (D = P2 − P0 = (300, 0))。代替 1 (E>W) で展開すると、区間 0 の終点は
        // EAST ピン、区間 1 の始点は WEST ピンになる。復元はこの表を EdgeId で引くので主軸規則を計算し直さない
        RouteRequest v1 = via("V1", new Point(250, 60));
        RouteRequest f1 = auto("F1");
        ViaPlan plan = ViaPlan.build(request(List.of(v1, f1), List.of()), List.of(v1));
        assertEquals(List.of(ThroughDirection.WEST_TO_EAST), plan.axisCandidates().get(v1.edgeId()));
        Map<EdgeId, List<ThroughDirection>> alternatives = new LinkedHashMap<>();
        alternatives.put(v1.edgeId(), List.of(ThroughDirection.EAST_TO_WEST));

        ViaPlan.Graph graph = plan.expand(List.of(v1, f1), alternatives);

        ViaPlan.Segment s0 = graph.segment(plan.segmentId(v1.edgeId(), 0));
        ViaPlan.Segment s1 = graph.segment(plan.segmentId(v1.edgeId(), 1));
        assertEquals(0, s0.index());
        assertEquals(1, s1.index());
        assertEquals(A_EAST, s0.request().source());
        assertEquals(new Point(250, 60), s0.request().target().position());
        assertEquals(Side.EAST, s0.request().target().side(), "到着ピンは EAST");
        assertEquals(new Point(250, 60), s1.request().source().position());
        assertEquals(Side.WEST, s1.request().source().side(), "出発ピンは WEST");
        assertEquals(B_WEST, s1.request().target());
        // 送信する辺と復元で引く分割辺は同じ物。表にあるのは VIA の区間だけで、AUTO の辺はない
        assertEquals(List.of(new EdgeId("V1#0"), new EdgeId("V1#1"), new EdgeId("F1")),
                graph.edges().stream().map(RouteRequest::edgeId).toList());
        assertSame(graph.edges().get(0), s0.request());
        assertSame(graph.edges().get(1), s1.request());
        assertEquals(List.of(new EdgeId("V1#0"), new EdgeId("V1#1")), List.copyOf(graph.segments().keySet()));

        // 対照: 主軸規則 (W>E) で展開すれば WEST / EAST
        ViaPlan.Graph axis = plan.expand(List.of(v1, f1), plan.axisCandidates());
        assertEquals(Side.WEST, axis.segment(plan.segmentId(v1.edgeId(), 0)).request().target().side());
        assertEquals(Side.EAST, axis.segment(plan.segmentId(v1.edgeId(), 1)).request().source().side());
    }

    // ---- 通過可能なノード (obstacle が false) の接続点の仮想要素 (ADR-0020「影響と検証事項」) ----

    private static final Node POOL = new Node(new NodeId("POOL-001001"), new Rect(0, 0, 600, 400), 0, false);
    private static final Endpoint POOL_WEST = new Endpoint(new NodeId("POOL-001001"), new Point(0, 200), Side.WEST);
    private static final Endpoint POOL_NORTH = new Endpoint(new NodeId("POOL-001001"), new Point(300, 0), Side.NORTH);

    @Test
    void 通過可能なノードを指す配線する辺の接続点にだけ仮想要素を発行し対応表で元の接続点に戻す() {
        RouteRequest toPool = new RouteRequest(new EdgeId("F1"), A_EAST, POOL_WEST);
        RouteRequest v2 = via("V2", new Point(250, 60));
        RoutingRequest request = request(List.of(POOL), List.of(toPool, v2), List.of());

        ViaPlan plan = ViaPlan.build(request, List.of(toPool, v2));

        assertEquals(1, plan.endpointDummies().size(), "使う接続点 (POOL の WEST) に 1 つ。POOL は端点にならない辺はない");
        EndpointDummy dummy = plan.endpointDummies().get(0);
        assertEquals(new NodeId("__end__POOL-001001#WEST#0.0,200.0"), dummy.id(), "希望名は接続点 (ノード ID・向き・座標) から決まる");
        assertEquals(POOL_WEST, dummy.endpoint());
        assertEquals(new Rect(0, 199.5, 0, 1), dummy.body(), "東西のピンは幅 0 × 高さ 1 の縦線。中心が接続点");
        assertEquals(new Endpoint(dummy.id(), new Point(0, 200), Side.WEST), dummy.pin(), "ピンは指定側 (WEST) だけ。座標は接続点");
        assertEquals(Optional.of(POOL_WEST), plan.endpointOf(dummy.id()));
        assertTrue(plan.endpointOf(new NodeId("A")).isEmpty(), "元の図形は対応表にない");
        assertTrue(plan.endpointOf(plan.dummyId(new EdgeId("V2"), 0)).isEmpty(), "必須点の仮想要素とは別の対応表");
        assertTrue(plan.dummyOf(dummy.id()).isEmpty(), "接続点の仮想要素は必須点の対応表にはない");
        // VIA の表は従来どおり。配線する辺 (AUTO と VIA) から VIA だけを取り出す
        assertEquals(List.of(v2), plan.viaEdges());
        assertEquals(new NodeId("__via__V2#0"), plan.dummyId(new EdgeId("V2"), 0));
        assertEquals(new EdgeId("V2#0"), plan.segmentId(new EdgeId("V2"), 0));
        assertEquals(new EdgeId("V2#1"), plan.segmentId(new EdgeId("V2"), 1));

        ViaPlan.Graph graph = plan.expand(List.of(toPool, v2), plan.axisCandidates());
        assertEquals(plan.endpointDummies(), graph.endpointDummies(), "試行のグラフにそのまま渡す");
        assertEquals(List.of("__via__V2#0"), graph.dummies().stream().map(d -> d.id().value()).toList(),
                "必須点の仮想要素に接続点の仮想要素は数えない");
        assertEquals(List.of(new EdgeId("F1"), new EdgeId("V2#0"), new EdgeId("V2#1")),
                graph.edges().stream().map(RouteRequest::edgeId).toList(), "接続点の仮想要素は経路を分割しない");
        assertEquals(toPool, graph.edges().get(0), "辺は元の Endpoint (POOL の ID) のまま。復元は元の EdgeId と座標で行う");
    }

    @Test
    void 配線する辺に含まれない辺の接続点には仮想要素を作らない() {
        // F1 (A → POOL) は起動前検査で拒否されるとする。配線する辺が AUTO の F2 だけなら仮想要素はない
        RouteRequest toPool = new RouteRequest(new EdgeId("F1"), A_EAST, POOL_WEST);
        RouteRequest f2 = auto("F2");
        RoutingRequest request = request(List.of(POOL), List.of(toPool, f2), List.of());

        ViaPlan plan = ViaPlan.build(request, List.of(f2));

        assertTrue(plan.endpointDummies().isEmpty());
        assertTrue(ViaPlan.build(request, List.of()).endpointDummies().isEmpty(), "全辺が拒否なら何もない");
    }

    @Test
    void 同じ接続点は1つの仮想要素にまとめ向きが違えば別で並びは辺の入力順になる() {
        RouteRequest f1 = new RouteRequest(new EdgeId("F1"), A_EAST, POOL_WEST);
        RouteRequest f2 = new RouteRequest(new EdgeId("F2"), B_WEST, POOL_WEST);
        RouteRequest f3 = new RouteRequest(new EdgeId("F3"), A_EAST, POOL_NORTH);

        ViaPlan forward = ViaPlan.build(request(List.of(POOL), List.of(f1, f2, f3), List.of()), List.of(f1, f2, f3));
        assertEquals(List.of("__end__POOL-001001#WEST#0.0,200.0", "__end__POOL-001001#NORTH#300.0,0.0"),
                forward.endpointDummies().stream().map(d -> d.id().value()).toList(), "F1 と F2 は同じ接続点を 1 つにまとめる");
        assertEquals(new Rect(299.5, 0, 1, 0), forward.endpointDummies().get(1).body(), "南北のピンは幅 1 × 高さ 0 の横線");

        ViaPlan reversed = ViaPlan.build(request(List.of(POOL), List.of(f3, f2, f1), List.of()), List.of(f3, f2, f1));
        assertEquals(List.of("__end__POOL-001001#NORTH#300.0,0.0", "__end__POOL-001001#WEST#0.0,200.0"),
                reversed.endpointDummies().stream().map(d -> d.id().value()).toList());
        // 並びは入力順でも、接続点 → 内部 ID の対応は同じ
        assertEquals(forward.endpointOf(new NodeId("__end__POOL-001001#WEST#0.0,200.0")),
                reversed.endpointOf(new NodeId("__end__POOL-001001#WEST#0.0,200.0")));
        assertEquals(POOL_WEST, reversed.endpointOf(new NodeId("__end__POOL-001001#WEST#0.0,200.0")).orElseThrow());
    }

    @Test
    void 利用者のノードIDが接続点の仮想要素の希望名と衝突したら別名になる() {
        Node user = new Node(new NodeId("__end__POOL-001001#WEST#0.0,200.0"), new Rect(-600, 600, 10, 10), 0, true);
        RouteRequest toPool = new RouteRequest(new EdgeId("F1"), A_EAST, POOL_WEST);
        RouteRequest v2 = via("V2", new Point(250, 60));
        RoutingRequest request = request(List.of(POOL, user), List.of(toPool, v2), List.of());

        ViaPlan plan = ViaPlan.build(request, List.of(toPool, v2));

        assertEquals(new NodeId("__end__POOL-001001#WEST#0.0,200.0~1"), plan.endpointDummies().get(0).id(), "~1 は空いている");
        assertEquals(Optional.of(POOL_WEST), plan.endpointOf(new NodeId("__end__POOL-001001#WEST#0.0,200.0~1")));
        assertEquals(new NodeId("__via__V2#0"), plan.dummyId(new EdgeId("V2"), 0), "必須点の仮想要素 (`__via__`) は別名にならない");
        assertTrue(plan.endpointOf(new NodeId("__end__POOL-001001#WEST#0.0,200.0")).isEmpty(),
                "希望名の ID は利用者のノードのままで、対応表にはない");
    }
}
