package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.Obstacle;
import io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RouteWarning;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingShape;
import org.eclipse.elk.graph.ElkNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 本番の {@link LibavoidEdgeRouter#route} に VIA を渡して実プロセス (libavoid-server) で配線する結合試験。
 * 受入試験 P02 (四方向・複数点・一直線・V07)、P03 の実プロセス部分 (再訪の再探索、境界、帯の中で折れが必要な点)、
 * P08 の Q1・Q4・Q8 (初回重複後の改善)、P11 (V12x の反復)。送信内容や異常応答を制御する単体試験は
 * {@link LibavoidEdgeRouterViaTest}。
 */
@Tag("integration")
class LibavoidEdgeRouterViaIntegrationTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private static final Node NODE_A = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 0);
    private static final Node NODE_B = new Node(new NodeId("B"), new Rect(400, 80, 100, 60), 0);
    private static final Node NODE_TOP = new Node(new NodeId("T"), new Rect(80, 0, 60, 100), 0);
    private static final Node NODE_BOTTOM = new Node(new NodeId("U"), new Rect(80, 400, 60, 100), 0);
    private static final Obstacle LABEL = new Obstacle("GTW-001002.label", new Rect(190, 94, 120, 32), 4);
    private static final Endpoint A_EAST = new Endpoint(new NodeId("A"), new Point(100, 110), Side.EAST);
    private static final Endpoint B_WEST = new Endpoint(new NodeId("B"), new Point(400, 110), Side.WEST);
    private static final Endpoint T_SOUTH = new Endpoint(new NodeId("T"), new Point(110, 100), Side.SOUTH);
    private static final Endpoint U_NORTH = new Endpoint(new NodeId("U"), new Point(110, 400), Side.NORTH);

    private static final List<RoutingShape> PLAIN = List.of(NODE_A, NODE_B);
    private static final List<RoutingShape> LABELED = List.of(NODE_A, NODE_B, LABEL);

    /** 起動回数を数え、配線は本物のプロセスで行う。 */
    private static final class CountingInvoker implements ElkLayoutInvoker {
        int invocations;

        @Override
        public void layout(ElkNode root) {
            invocations++;
            ElkLayoutInvoker.DEFAULT.layout(root);
        }
    }

    private static Node margin(Node node, double margin) {
        return new Node(node.id(), node.body(), margin);
    }

    private static RouteRequest via(EdgeId id, Endpoint source, Endpoint target, Point... vias) {
        return new RouteRequest(id, source, target, List.of(vias));
    }

    private static RouteRequest via(String id, Endpoint source, Endpoint target, Point... vias) {
        return via(new EdgeId(id), source, target, vias);
    }

    private static RoutingRequest request(List<RoutingShape> shapes, RouteRequest... edges) {
        return new RoutingRequest(shapes, List.of(edges), List.of());
    }

    private static Polyline route(double... xy) {
        List<Point> points = new ArrayList<>();
        for (int i = 0; i < xy.length; i += 2) {
            points.add(new Point(xy[i], xy[i + 1]));
        }
        return new Polyline(points);
    }

    private static RouteResult.Routed routedSingle(RoutingRequest request, CountingInvoker invoker) {
        RoutingResult result = new LibavoidEdgeRouter(invoker, TIMEOUT).route(request);
        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class, result, () -> "配線が完了しなかった: " + result);
        assertEquals(1, completed.results().size());
        return assertInstanceOf(RouteResult.Routed.class, completed.results().get(0), () -> "経路が得られなかった: " + completed.results().get(0));
    }

    /** VIA の経路が制約を満たし、必須点が頂点で、正の長さの自己重複がないこと。 */
    private static void assertCleanVia(RouteRequest edge, RouteResult.Routed routed) {
        assertEquals(edge.source().position(), routed.route().start());
        assertEquals(edge.target().position(), routed.route().end());
        assertTrue(ViaOrderChecker.check(routed.route(), edge.viaPoints()).passed(), "必須点を指定順に通る: " + routed.route());
        List<Point> points = routed.route().points();
        for (Point via : edge.viaPoints()) {
            assertTrue(points.contains(via) || points.stream().anyMatch(p -> p.x() == via.x() && p.y() == via.y()),
                    "必須点 " + via + " は頂点: " + routed.route());
        }
        SelfOverlapAnalyzer.Report overlap = SelfOverlapAnalyzer.analyze(routed.route());
        assertEquals(0, overlap.overlaps(), "正の長さの自己重複なし: " + overlap.summary() + " " + routed.route());
        assertTrue(routed.route().isOrthogonal());
    }

    // ---- P02 四方向 (D01〜D04)、複数点 (M02・M03)、一直線・ラベル回避 (V03)、帯の中の直進 (V07) ----

    @Test
    void 四方向とも必須点を頂点として直進する_D01_D04() {
        CountingInvoker invoker = new CountingInvoker();
        LibavoidEdgeRouter router = new LibavoidEdgeRouter(invoker, TIMEOUT);

        // D01 右
        RouteRequest d01 = via("D01", A_EAST, B_WEST, new Point(250, 110));
        RouteResult.Routed right = routedSingle(request(PLAIN, d01), invoker);
        assertEquals(route(100, 110, 250, 110, 400, 110), right.route());
        assertEquals(List.of(), right.warnings());
        assertCleanVia(d01, right);

        // D02 左 (逆向き)
        RouteRequest d02 = via("D02", B_WEST, A_EAST, new Point(250, 110));
        RouteResult.Routed left = routedSingle(request(PLAIN, d02), invoker);
        assertEquals(route(400, 110, 250, 110, 100, 110), left.route());
        assertCleanVia(d02, left);

        // D03 下
        RouteRequest d03 = via("D03", T_SOUTH, U_NORTH, new Point(110, 250));
        RouteResult.Routed down = routedSingle(request(List.of(NODE_TOP, NODE_BOTTOM), d03), invoker);
        assertEquals(route(110, 100, 110, 250, 110, 400), down.route());
        assertCleanVia(d03, down);

        // D04 上
        RouteRequest d04 = via("D04", U_NORTH, T_SOUTH, new Point(110, 250));
        RouteResult.Routed up = routedSingle(request(List.of(NODE_TOP, NODE_BOTTOM), d04), invoker);
        assertEquals(route(110, 400, 110, 250, 110, 100), up.route());
        assertCleanVia(d04, up);

        assertEquals(4, invoker.invocations, "各 1 起動、再探索なし");
    }

    @Test
    void 一辺内で水平と垂直を切り替える_複数点_M02_M03() {
        CountingInvoker invoker = new CountingInvoker();
        for (double m : new double[] {0, 4}) {
            List<RoutingShape> shapes = List.of(margin(NODE_A, m), margin(NODE_B, m));
            RouteRequest m02 = via("M02", A_EAST, B_WEST, new Point(160, 110), new Point(220, 170));
            RouteRequest m03 = via("M03", A_EAST, B_WEST, new Point(160, 110), new Point(220, 170), new Point(320, 220));

            RouteResult.Routed r02 = routedSingle(request(shapes, m02), invoker);
            RouteResult.Routed r03 = routedSingle(request(shapes, m03), invoker);

            assertCleanVia(m02, r02);
            assertCleanVia(m03, r03);
            System.out.println("via 12 P02 M02 margin=" + m + " " + r02.route() + " warnings=" + r02.warnings());
            System.out.println("via 12 P02 M03 margin=" + m + " " + r03.route() + " warnings=" + r03.warnings());
        }
        assertEquals(4, invoker.invocations, "各 1 起動。主軸規則の候補 0 で clean");
        // 備考: 結果書 11 §7 の M02・M03 (余白 0) の点列は 09a の手動方向 (W>E, N>S, …) の実測で、主軸規則 (候補 0) では
        // (160,110) が W>E、(220,170) も W>E になり別の経路になる。どちらも必須点を頂点として通り制約を満たす (12 の結果書)
    }

    @Test
    void ラベルを避けて通る複数点_V03() {
        CountingInvoker invoker = new CountingInvoker();
        RouteRequest v03 = via("V03", A_EAST, B_WEST, new Point(150, 60), new Point(350, 60));

        RouteResult.Routed routed = routedSingle(request(LABELED, v03), invoker);

        assertEquals(route(100, 110, 125, 110, 125, 60, 150, 60, 350, 60, 375, 60, 375, 110, 400, 110), routed.route());
        assertEquals(List.of(), routed.warnings());
        assertCleanVia(v03, routed);
        assertEquals(1, invoker.invocations);
    }

    @Test
    void 余白4の帯の中の必須点は直進すれば通る_V07() {
        List<RoutingShape> shapes = List.of(margin(NODE_A, 4), margin(NODE_B, 4));
        CountingInvoker invoker = new CountingInvoker();
        RouteRequest v07 = via("V07", A_EAST, B_WEST, new Point(102, 110));

        RouteResult.Routed routed = routedSingle(request(shapes, v07), invoker);

        assertEquals(route(100, 110, 102, 110, 400, 110), routed.route());
        assertEquals(List.of(), routed.warnings());
        assertCleanVia(v07, routed);
        assertEquals(1, invoker.invocations);
    }

    // ---- P03 実プロセス部分 ----

    @Test
    void 余白4の帯の中で折れが必要な必須点は再検証でAの侵入になる_V07() {
        List<RoutingShape> shapes = List.of(margin(NODE_A, 4), margin(NODE_B, 4));
        CountingInvoker invoker = new CountingInvoker();
        RouteRequest v07 = via("V07", A_EAST, B_WEST, new Point(102, 112));

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter(invoker, TIMEOUT).route(request(shapes, v07)));

        RouteResult.Failed failed = assertInstanceOf(RouteResult.Failed.class, completed.results().get(0));
        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, failed.kind());
        assertEquals("経路が障害物の内部を通る: [A]", failed.reason());
        assertEquals(1, invoker.invocations, "再検証違反は再探索しない");
    }

    @Test
    void 禁止領域の境界上の必須点は通れる_V06() {
        CountingInvoker invoker = new CountingInvoker();
        for (Point viaPoint : List.of(new Point(250, 90), new Point(250, 89.5))) {
            RouteRequest v = via("V", A_EAST, B_WEST, viaPoint);
            RouteResult.Routed routed = routedSingle(request(LABELED, v), invoker);
            assertCleanVia(v, routed);
        }
        assertEquals(2, invoker.invocations);
    }

    @Test
    void 非連続の再訪は初回に自己重複し再探索で解消する() {
        // S → A → B → A → T (200,110),(250,60),(200,110)。主軸規則 W>E,W>E,W>E で重複 2 → 代替 2 で重複 0 (Q1)
        CountingInvoker invoker = new CountingInvoker();
        RouteRequest v = via("V", A_EAST, B_WEST, new Point(200, 110), new Point(250, 60), new Point(200, 110));

        RouteResult.Routed routed = routedSingle(request(PLAIN, v), invoker);

        assertCleanVia(v, routed);
        assertEquals(3, invoker.invocations, "試行 3 (代替 2) を採用");
    }

    // ---- P08 初回重複後に改善する実入力 (Q1・Q4・Q8) ----

    @Test
    void V03の逆順は初回に自己重複し4起動目で解消する_Q1() {
        CountingInvoker invoker = new CountingInvoker();
        // Q1 は「1 辺のグラフ (A・B、余白 0、ラベルなし)」。ラベルありでは試行 3 で別の経路 (交差警告つき) が採用される
        RouteRequest v = via("V", A_EAST, B_WEST, new Point(350, 60), new Point(150, 60));

        RouteResult.Routed routed = routedSingle(request(PLAIN, v), invoker);

        assertCleanVia(v, routed);
        assertEquals(4, invoker.invocations, "代替 3 (W>E,S>N) で解消");
        System.out.println("via 12 P08 Q1 V03 reversed (plain) launches=" + invoker.invocations + " " + routed.route());
    }

    @Test
    void V04とV09の往復は3起動目で解消する_Q1() {
        CountingInvoker invoker = new CountingInvoker();
        RouteRequest v04 = via("V04", A_EAST, B_WEST, new Point(300, 60), new Point(200, 160));
        RouteResult.Routed r04 = routedSingle(request(PLAIN, v04), invoker);
        assertCleanVia(v04, r04);

        RouteRequest v09 = via("V09", A_EAST, B_WEST, new Point(250, 110), new Point(300, 110), new Point(250, 110));
        RouteResult.Routed r09 = routedSingle(request(PLAIN, v09), invoker);
        assertCleanVia(v09, r09);

        assertEquals(6, invoker.invocations, "各 3 起動 (代替 2)");
    }

    @Test
    void 複数のVIAが同時に自己重複すれば並列に進めて4起動で採用する_Q4() {
        // E1 = V03 の逆順、E2 = V04 を 300px 下に移したもの
        Node c = new Node(new NodeId("C"), new Rect(0, 380, 100, 60), 0);
        Node d = new Node(new NodeId("D"), new Rect(400, 380, 100, 60), 0);
        Endpoint cEast = new Endpoint(new NodeId("C"), new Point(100, 410), Side.EAST);
        Endpoint dWest = new Endpoint(new NodeId("D"), new Point(400, 410), Side.WEST);
        RouteRequest e1 = via("E1", A_EAST, B_WEST, new Point(350, 60), new Point(150, 60));
        RouteRequest e2 = via("E2", cEast, dWest, new Point(300, 360), new Point(200, 460));
        CountingInvoker invoker = new CountingInvoker();

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter(invoker, TIMEOUT).route(request(List.of(NODE_A, NODE_B, c, d), e1, e2)));

        assertEquals(List.of("E1", "E2"), completed.results().stream().map(r -> r.edgeId().value()).toList());
        assertCleanVia(e1, assertInstanceOf(RouteResult.Routed.class, completed.results().get(0)));
        assertCleanVia(e2, assertInstanceOf(RouteResult.Routed.class, completed.results().get(1)));
        assertEquals(4, invoker.invocations, "Q4 と同じ 4 起動");
    }

    @Test
    void 初回失敗辺と再探索対象と成功辺が混在しても対象の辺だけ再探索する_Q8() {
        // V1 = V03 の逆順 (自己重複 → 対象)、V2 = 帯の中で折れが必要な点 (出口規則違反 → 対象外)、F1 = AUTO (成功)
        Node c = new Node(new NodeId("C"), new Rect(0, 380, 100, 60), 4);
        Node d = new Node(new NodeId("D"), new Rect(400, 380, 100, 60), 4);
        Endpoint cEast = new Endpoint(new NodeId("C"), new Point(100, 410), Side.EAST);
        Endpoint dWest = new Endpoint(new NodeId("D"), new Point(400, 410), Side.WEST);
        RouteRequest v1 = via("V1", A_EAST, B_WEST, new Point(350, 60), new Point(150, 60));
        RouteRequest v2 = via("V2", cEast, dWest, new Point(102, 412));
        RouteRequest f1 = new RouteRequest(new EdgeId("F1"), A_EAST, B_WEST);
        CountingInvoker invoker = new CountingInvoker();

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter(invoker, TIMEOUT).route(request(List.of(NODE_A, NODE_B, c, d), v1, v2, f1)));

        assertEquals(List.of("V1", "V2", "F1"), completed.results().stream().map(r -> r.edgeId().value()).toList());
        assertCleanVia(v1, assertInstanceOf(RouteResult.Routed.class, completed.results().get(0)));
        RouteResult.Failed v2Failed = assertInstanceOf(RouteResult.Failed.class, completed.results().get(1));
        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, v2Failed.kind());
        assertTrue(v2Failed.reason().startsWith("経路が障害物の内部を通る: [C]"), v2Failed.reason());
        assertInstanceOf(RouteResult.Routed.class, completed.results().get(2));
        assertEquals(4, invoker.invocations, "Q8 と同じ 4 起動。V2 は対象外なので V1 だけ進める");
    }

    // ---- P11 09c C09 の V12x (10×10・119 辺、VIA 8・AUTO 111) を本番 API で反復 ----

    /** 1 辺 1 結果の列の署名 (ID・成否・点列・警告)。 */
    private static String signature(RoutingResult.Completed completed) {
        StringBuilder sb = new StringBuilder();
        for (RouteResult result : completed.results()) {
            sb.append(result.edgeId().value()).append('=');
            if (result instanceof RouteResult.Routed routed) {
                sb.append(routed.route().points().size()).append(':');
                for (Point point : routed.route().points()) {
                    sb.append(point.x()).append(',').append(point.y()).append(';');
                }
                for (RouteWarning warning : routed.warnings()) {
                    sb.append(warning.kind()).append(';');
                }
            } else {
                sb.append("Failed");
            }
            sb.append('|');
        }
        return sb.toString();
    }

    private static String outcome(RouteResult result) {
        return result instanceof RouteResult.Routed routed ? "Routed " + routed.route() : "Failed";
    }

    @Test
    void V12x_10x10の縦横複数点VIA混在_余白0と4_経路上と経路外_各10回() {
        for (double margin : new double[] {0, 4}) {
            for (boolean onRoute : new boolean[] {true, false}) {
                RoutingRequest grid = LibavoidEdgeRouterIntegrationTest.gridCase(10, 10, margin);
                // 対照。すべて AUTO で配線した経路
                RoutingResult.Completed baseline = assertInstanceOf(RoutingResult.Completed.class,
                        new LibavoidEdgeRouter(ElkLayoutInvoker.DEFAULT, TIMEOUT).route(grid));
                Map<EdgeId, RouteResult> baselineById = new java.util.HashMap<>();
                baseline.results().forEach(r -> baselineById.put(r.edgeId(), r));

                // 水平だけのセット (09 の V12) と縦横・複数点のセット (E0〜E3、E9、E19、E29、E39)。選び方は 09c C09 と同じ
                List<ViaMixedSpikeTest.GridVia> horizontal = ViaMixedSpikeTest.pickVias(grid, baseline, 8, false, onRoute);
                List<ViaMixedSpikeTest.GridVia> mixed = ViaMixedSpikeTest.mixedVias(grid, baseline, onRoute);
                assertEquals(8, horizontal.size());
                assertEquals(8, mixed.size());

                for (String set : new String[] {"horizontal", "mixed"}) {
                    List<ViaMixedSpikeTest.GridVia> vias = set.equals("horizontal") ? horizontal : mixed;
                    Map<EdgeId, List<Point>> viaById = new java.util.HashMap<>();
                    for (ViaMixedSpikeTest.GridVia gv : vias) {
                        viaById.put(gv.edgeId(), gv.vias());
                    }
                    // 元の grid.edges を順に AUTO または VIA に変換した入力列
                    List<RouteRequest> edges = new ArrayList<>(grid.edges().size());
                    List<Integer> viaPositions = new ArrayList<>();
                    for (int i = 0; i < grid.edges().size(); i++) {
                        RouteRequest original = grid.edges().get(i);
                        List<Point> points = viaById.get(original.edgeId());
                        if (points == null) {
                            edges.add(original);
                        } else {
                            edges.add(new RouteRequest(original.edgeId(), original.source(), original.target(), points));
                            viaPositions.add(i);
                        }
                    }
                    if (set.equals("mixed")) {
                        assertEquals(List.of(0, 1, 2, 3, 9, 19, 29, 39), viaPositions, "AUTO を挟んで混在する");
                    } else {
                        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7), viaPositions);
                    }
                    RoutingRequest request = new RoutingRequest(grid.shapes(), edges, List.of());

                    // 同一 JVM から 10 回 (要求ごとに新規プロセス)。全反復で ID・順序・成否・点列を比べる
                    List<RoutingResult.Completed> runs = new ArrayList<>();
                    List<Long> millis = new ArrayList<>();
                    List<Integer> launches = new ArrayList<>();
                    int totalVia = 0;
                    int warnings = 0;
                    for (int i = 0; i < 10; i++) {
                        CountingInvoker invoker = new CountingInvoker();
                        long start = System.nanoTime();
                        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                                new LibavoidEdgeRouter(invoker, TIMEOUT).route(request), () -> "グラフ全体の失敗 (margin=" + margin + ")");
                        millis.add((System.nanoTime() - start) / 1_000_000);
                        launches.add(invoker.invocations);
                        runs.add(completed);
                    }
                    RoutingResult.Completed first = runs.get(0);
                    Set<String> distinct = new HashSet<>();
                    for (RoutingResult.Completed run : runs) {
                        distinct.add(signature(run));
                        assertEquals(grid.edges().stream().map(RouteRequest::edgeId).toList(),
                                run.results().stream().map(RouteResult::edgeId).toList(), "119 辺の ID・順序は元のグリッドと一致");
                        for (RouteResult result : run.results()) {
                            assertInstanceOf(RouteResult.Routed.class, result, () -> "全辺 Routed: " + result);
                        }
                    }
                    long[] sorted = millis.stream().mapToLong(Long::longValue).sorted().toArray();
                    // 他辺への影響。VIA にしていない辺の経路が対照 (すべて AUTO) と変わるか
                    List<String> changed = new ArrayList<>();
                    for (RouteResult result : first.results()) {
                        if (!viaById.containsKey(result.edgeId()) && !outcome(baselineById.get(result.edgeId())).equals(outcome(result))) {
                            changed.add(result.edgeId().value());
                        }
                    }
                    for (RouteResult result : first.results()) {
                        if (viaById.containsKey(result.edgeId())) {
                            totalVia++;
                            warnings += ((RouteResult.Routed) result).warnings().size();
                            RouteRequest edge = edges.stream().filter(e -> e.edgeId().equals(result.edgeId())).findFirst().orElseThrow();
                            assertCleanVia(edge, (RouteResult.Routed) result);
                        }
                    }
                    System.out.println("via 12 P11 V12x: margin=" + margin + " " + (onRoute ? "on-route" : "off-route") + " set=" + set
                            + " vias=" + vias.stream().mapToInt(g -> g.vias().size()).sum() + " points on " + vias.size() + " edges of "
                            + grid.edges().size() + " viaPositions=" + viaPositions
                            + " | all Routed (VIA " + totalVia + ", warnings " + warnings + ")"
                            + " | launches/run=" + launches.stream().distinct().toList()
                            + " | ms median=" + (sorted[4] + sorted[5]) / 2 + " max=" + sorted[9]
                            + " | distinct signatures across 10 runs=" + distinct.size()
                            + " | other edges changed vs all-AUTO baseline=" + changed.size() + "/" + (grid.edges().size() - 8)
                            + (changed.isEmpty() ? "" : " " + changed));
                    assertEquals(1, distinct.size(), () -> "10 回で結果が 1 種類。違うのは " + distinct.size() + " 種類");
                    assertEquals(List.of(1), launches.stream().distinct().toList(), "初回で全 VIA が clean なので 1 起動");
                }
            }
        }
    }

    @Test
    void VIAを含む同じ要求を10回配線すると毎回同じ経路になる() {
        Node c = new Node(new NodeId("C"), new Rect(0, 380, 100, 60), 0);
        Node d = new Node(new NodeId("D"), new Rect(400, 380, 100, 60), 0);
        Endpoint cEast = new Endpoint(new NodeId("C"), new Point(100, 410), Side.EAST);
        Endpoint dWest = new Endpoint(new NodeId("D"), new Point(400, 410), Side.WEST);
        RoutingRequest request = new RoutingRequest(List.of(NODE_A, NODE_B, c, d, LABEL), List.of(
                via("V2", A_EAST, B_WEST, new Point(250, 60)),
                new RouteRequest(new EdgeId("F1"), A_EAST, B_WEST),
                via("E1", cEast, dWest, new Point(350, 360), new Point(150, 360))), List.of());

        Set<String> distinct = new HashSet<>();
        CountingInvoker invoker = new CountingInvoker();
        for (int i = 0; i < 10; i++) {
            RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                    new LibavoidEdgeRouter(invoker, TIMEOUT).route(request));
            assertTrue(completed.results().stream().allMatch(r -> r instanceof RouteResult.Routed), completed.results().toString());
            distinct.add(signature(completed));
        }
        assertEquals(1, distinct.size(), "再探索 (E1 は 4 起動) を含めて 10 回で 1 種類");
        assertEquals(40, invoker.invocations, "V2 1 + F1 (同グラフ) + E1 の再探索 4 = 各回 4 起動");
    }
}
