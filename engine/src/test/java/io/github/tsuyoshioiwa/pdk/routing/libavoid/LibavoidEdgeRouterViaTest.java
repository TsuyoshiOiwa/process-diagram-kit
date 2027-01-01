package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.EdgeRouter;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.FixedRoute;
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
import org.eclipse.elk.alg.libavoid.server.LibavoidServerException;
import org.eclipse.elk.graph.ElkEdge;
import org.eclipse.elk.graph.ElkGraphFactory;
import org.eclipse.elk.graph.ElkNode;
import org.eclipse.elk.graph.util.ElkGraphUtil;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 本番の {@link LibavoidEdgeRouter#route} に VIA を混在させた場合の復元・再検査・再探索・結果の組み立て。
 * ネイティブ実行ファイルは起動せず、ELK のレイアウト呼び出しを試行ごとに脚本化した偽物に置き換えて経路を差し込む
 * (受入試験 P01・P03・P05〜P10 のうち、送信内容・異常応答・起動数を制御する単体試験)。
 * 実プロセスを呼ぶ結合試験は {@link LibavoidEdgeRouterViaIntegrationTest}。
 */
class LibavoidEdgeRouterViaTest {

    private static final double OFFSET = LibavoidEdgeRouter.COORDINATE_OFFSET;
    private static final Duration TIMEOUT = Duration.ofSeconds(1);

    private static final Node A = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 0, true);
    private static final Node B = new Node(new NodeId("B"), new Rect(400, 80, 100, 60), 0, true);
    private static final Node A4 = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 4, true);
    private static final Node B4 = new Node(new NodeId("B"), new Rect(400, 80, 100, 60), 4, true);
    private static final Node ANNOTATION = new Node(new NodeId("NOTE-001003"), new Rect(190, 94, 120, 32), 4, true);
    private static final Endpoint A_EAST = new Endpoint(new NodeId("A"), new Point(100, 110), Side.EAST);
    private static final Endpoint B_WEST = new Endpoint(new NodeId("B"), new Point(400, 110), Side.WEST);

    private static final List<Node> PLAIN = List.of(A, B);
    private static final List<Node> ANNOTATED = List.of(A, B, ANNOTATION);

    /** ELK のレイアウト呼び出しの偽物。呼び出し回数ごとに異なる応答を返せる (再探索の試行に対応)。 */
    private static final class ScriptedServer implements ElkLayoutInvoker {
        final List<Map<String, List<double[]>>> script = new ArrayList<>();
        final List<Consumer<ElkNode>> afterRouting = new ArrayList<>();
        final List<ElkNode> roots = new ArrayList<>();
        int invocations;

        @Override
        public void layout(ElkNode root) {
            int k = invocations++;
            roots.add(root);
            Map<String, List<double[]>> routes = k < script.size() ? script.get(k) : Map.of();
            for (ElkNode child : root.getChildren()) {
                for (ElkEdge edge : ElkGraphUtil.allOutgoingEdges(child)) {
                    List<double[]> points = routes.get(edge.getIdentifier());
                    if (points == null) {
                        continue;
                    }
                    ElkGraphUtil.createEdgeSection(edge);
                    write(edge.getSections().get(0), points);
                }
            }
            if (k < afterRouting.size() && afterRouting.get(k) != null) {
                afterRouting.get(k).accept(root);
            }
        }

        private static void write(org.eclipse.elk.graph.ElkEdgeSection section, List<double[]> points) {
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

        /** 同じ応答を {@code trials} 回繰り返す。 */
        ScriptedServer repeat(Map<String, List<double[]>> routes, int trials) {
            for (int i = 0; i < trials; i++) {
                script.add(routes);
            }
            return this;
        }
    }

    // ---- 経路の材料 ----

    private static List<double[]> pts(double... xy) {
        List<double[]> points = new ArrayList<>();
        for (int i = 0; i < xy.length; i += 2) {
            points.add(new double[] {xy[i], xy[i + 1]});
        }
        return points;
    }

    private static List<double[]> of(Point... points) {
        List<double[]> result = new ArrayList<>();
        for (Point point : points) {
            result.add(new double[] {point.x(), point.y()});
        }
        return result;
    }

    /** A の EAST (100,110) から B の WEST (400,110) へ、必須点 (vx, vy) のところで折り返して自己重複する連結経路。 */
    private static List<double[]> overlapRoute(double vx, double vy) {
        return pts(100, 110, 141, 110, 141, vy, vx, vy, 141, vy, 141, 110, 400, 110);
    }

    /** 同じ必須点を直進して通る (clean な) 連結経路。 */
    private static List<double[]> cleanRoute(double vx, double vy) {
        return pts(100, 110, 141, 110, 141, vy, vx, vy, vx + 109, vy, vx + 109, 110, 400, 110);
    }

    /** 必須点 (vx, vy) の通過後、障害物 C [vx+50, vy−10, 20, 20] の内部を横切る連結経路。 */
    private static List<double[]> crossingRoute(double vx, double vy) {
        return pts(100, 110, 141, 110, 141, vy, vx, vy, vx + 109, vy, vx + 109, 110, 400, 110);
    }

    private static final List<double[]> F1_LEGIT = pts(100, 110, 145, 110, 145, 86, 355, 86, 355, 110, 400, 110);
    /** 経路探索に失敗したとき libavoid が返す退化した直線の形。端点不一致と A・B の侵入で Failed になる。 */
    private static final List<double[]> F1_DEGENERATE = pts(50, 110, 450, 110);

    /**
     * 連結経路を必須点で分割し、区間 {@code id#k} の応答にする。AUTO はそのまま {@code id}。
     *
     * @param joined 元の辺 ID → 連結後の経路
     */
    private static Map<String, List<double[]>> responses(RoutingRequest request, Map<String, List<double[]>> joined) {
        Map<String, List<double[]>> routes = new HashMap<>();
        for (RouteRequest edge : request.edges()) {
            List<double[]> route = joined.get(edge.edgeId().value());
            if (route == null) {
                continue;     // 応答に欠落させる
            }
            if (edge.viaPoints().isEmpty()) {
                routes.put(edge.edgeId().value(), route);
                continue;
            }
            List<Integer> cuts = new ArrayList<>();
            cuts.add(0);
            for (Point via : edge.viaPoints()) {
                int index = indexOf(route, via);
                assertTrue(index >= 0, "連結経路が必須点 " + via + " を通る: " + describe(route));
                cuts.add(index);
            }
            cuts.add(route.size() - 1);
            for (int k = 0; k < cuts.size() - 1; k++) {
                routes.put(edge.edgeId().value() + "#" + k, new ArrayList<>(route.subList(cuts.get(k), cuts.get(k + 1) + 1)));
            }
        }
        return routes;
    }

    private static int indexOf(List<double[]> route, Point via) {
        for (int i = 0; i < route.size(); i++) {
            if (route.get(i)[0] == via.x() && route.get(i)[1] == via.y()) {
                return i;
            }
        }
        return -1;
    }

    private static String describe(List<double[]> route) {
        StringBuilder sb = new StringBuilder();
        for (double[] p : route) {
            sb.append('(').append(p[0]).append(',').append(p[1]).append(") ");
        }
        return sb.toString();
    }

    private static RouteRequest via(String id, double... xy) {
        List<Point> vias = new ArrayList<>();
        for (int i = 0; i < xy.length; i += 2) {
            vias.add(new Point(xy[i], xy[i + 1]));
        }
        return new RouteRequest(new EdgeId(id), A_EAST, B_WEST, vias);
    }

    private static RouteRequest auto(String id) {
        return new RouteRequest(new EdgeId(id), A_EAST, B_WEST);
    }

    private static RoutingRequest request(List<Node> shapes, RouteRequest... edges) {
        return new RoutingRequest(shapes, List.of(edges), List.of());
    }

    private static RoutingResult.Completed completed(RoutingResult result) {
        return assertInstanceOf(RoutingResult.Completed.class, result, () -> "配線が完了しなかった: " + result);
    }

    private static RoutingResult.Failed graphFailure(RoutingResult result) {
        return assertInstanceOf(RoutingResult.Failed.class, result, () -> "グラフ全体の失敗ではなかった: " + result);
    }

    private static RouteResult.Routed routed(RoutingResult result, int index) {
        return assertInstanceOf(RouteResult.Routed.class, completed(result).results().get(index),
                () -> "経路が得られなかった: " + completed(result).results().get(index));
    }

    private static RouteResult.Failed failed(RoutingResult result, int index) {
        return assertInstanceOf(RouteResult.Failed.class, completed(result).results().get(index),
                () -> "辺単位の失敗ではなかった: " + completed(result).results().get(index));
    }

    private static List<String> edgeIds(RoutingResult result) {
        return completed(result).results().stream().map(r -> r.edgeId().value()).toList();
    }

    private static List<String> sentNodeIds(ScriptedServer server, int trial) {
        return server.roots.get(trial).getChildren().stream().map(ElkNode::getIdentifier).toList();
    }

    /** ELK グラフに作成した順でエッジの ID を並べる (libavoid に渡る順序)。 */
    private static List<String> sentEdgeIds(ScriptedServer server, int trial) {
        List<String> ids = new ArrayList<>();
        for (ElkEdge edge : server.roots.get(trial).getContainedEdges()) {
            ids.add(edge.getIdentifier());
        }
        return ids;
    }

    // ---- P03 空列は AUTO。連続重複・端点一致・始点や終点を途中で通る点は起動前に拒否 ----

    @Test
    void 空列はAUTOとして扱う_P03() {
        ScriptedServer server = new ScriptedServer();
        server.script.add(Map.of("F9", pts(100, 110, 400, 110)));

        RoutingResult result = new LibavoidEdgeRouter(server, TIMEOUT).route(request(PLAIN, auto("F9")));

        RouteResult.Routed f9 = routed(result, 0);
        assertEquals(Polyline.of(new Point(100, 110), new Point(400, 110)), f9.route());
        assertEquals(List.of(), f9.warnings());
        assertEquals(List.of("A", "B"), sentNodeIds(server, 0), "仮想要素はない");
        assertEquals(1, server.invocations);
    }

    @Test
    void 連続同一致点は起動前に拒否し起動しない_P03() {
        ScriptedServer server = new ScriptedServer();

        RoutingResult result = new LibavoidEdgeRouter(server, TIMEOUT).route(request(PLAIN, via("V2", 250, 110, 250, 110)));

        RouteResult.Failed v2 = failed(result, 0);
        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, v2.kind());
        assertEquals("必須点 1 Point[x=250.0, y=110.0] が必須点 0 と同じ地点にある", v2.reason());
        assertEquals(0, server.invocations, "起動 0 回");
    }

    @Test
    void 始点や終点と同じ地点の必須点は起動前に拒否する_P03() {
        ScriptedServer server = new ScriptedServer();
        LibavoidEdgeRouter router = new LibavoidEdgeRouter(server, TIMEOUT);

        assertEquals("必須点 0 Point[x=100.0, y=110.0] が始点と同じ地点にある",
                failed(router.route(request(PLAIN, via("V2", 100, 110))), 0).reason());
        assertEquals("必須点 0 Point[x=400.0, y=110.0] が終点と同じ地点にある",
                failed(router.route(request(PLAIN, via("V2", 400, 110))), 0).reason());
        assertEquals("必須点 1 Point[x=400.0, y=110.0] が終点と同じ地点にある",
                failed(router.route(request(PLAIN, via("V2", 250, 60, 400, 110))), 0).reason());
        // S → A → S → T、S → T → A → T
        assertEquals("必須点 1 Point[x=100.0, y=110.0] が始点と同じ地点にある",
                failed(router.route(request(PLAIN, via("V2", 250, 60, 100, 110))), 0).reason());
        assertEquals("必須点 0 Point[x=400.0, y=110.0] が終点と同じ地点にある",
                failed(router.route(request(PLAIN, via("V2", 400, 110, 250, 110))), 0).reason());
        assertEquals(0, server.invocations, "すべて起動 0 回");
    }

    @Test
    void 自ノードの本体内部の必須点は起動前に拒否する_P03() {
        ScriptedServer server = new ScriptedServer();

        RouteResult.Failed v2 = failed(new LibavoidEdgeRouter(server, TIMEOUT).route(request(PLAIN, via("V2", 50, 110))), 0);

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, v2.kind());
        assertEquals("必須点 0 Point[x=50.0, y=110.0] がノード A の本体 Rect[x=0.0, y=80.0, width=100.0, height=60.0] の内部にある", v2.reason());
        assertEquals(0, server.invocations);
    }

    @Test
    void 有効6桁で保持できない座標の必須点は起動前に拒否する_P04() {
        ScriptedServer server = new ScriptedServer();
        RoutingRequest request = request(PLAIN, via("V2", 250.25, 60.125));

        RouteResult.Failed v2 = failed(new LibavoidEdgeRouter(server, TIMEOUT).route(request), 0);

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, v2.kind());
        assertTrue(v2.reason().startsWith("必須点 0 の座標 (250.25, 60.125) は配線エンジンの出力精度 (有効 6 桁) で保持できない"), v2.reason());
        assertEquals(0, server.invocations);
        assertEquals(List.of(new Point(250.25, 60.125)), request.edges().get(0).viaPoints(), "座標は丸めない");
    }

    // ---- P07 AUTO・VIA の交互入力、一部拒否、全件拒否 (09b B06〜B08、09c C07) ----

    @Test
    void AUTOとVIAを混在させ結果は元の入力順で1辺1結果を返す_P07_B06() {
        ScriptedServer server = new ScriptedServer();
        server.script.add(responses(request(ANNOTATED, via("V2", 250, 60), auto("F1"), via("V3", 250, 110)),
                Map.of("V2", cleanRoute(250, 60), "F1", F1_LEGIT)));
        FixedRoute f4 = new FixedRoute(new EdgeId("F4"), Polyline.of(new Point(100, 140), new Point(400, 140)));
        // V3 の必須点 (250,110) は注釈の本体内部 → 起動前拒否
        RoutingRequest request = new RoutingRequest(ANNOTATED, List.of(via("V2", 250, 60), auto("F1"), via("V3", 250, 110)), List.of(f4));

        RoutingResult.Completed completed = completed(new LibavoidEdgeRouter(server, TIMEOUT).route(request));

        assertEquals(List.of("V2", "F1", "V3"), edgeIds(completed), "結果は入力の辺の順序");
        RouteResult.Routed v2 = assertInstanceOf(RouteResult.Routed.class, completed.results().get(0));
        assertEquals(Polyline.of(new Point(100, 110), new Point(141, 110), new Point(141, 60), new Point(250, 60),
                new Point(359, 60), new Point(359, 110), new Point(400, 110)), v2.route(), "区間 0 から 1 の順に連結。共有端だけをまとめ、必須点は頂点");
        assertEquals(List.of(), v2.warnings());
        assertInstanceOf(RouteResult.Routed.class, completed.results().get(1));
        RouteResult.Failed v3 = failed(completed, 2);
        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, v3.kind());
        assertEquals("必須点 0 Point[x=250.0, y=110.0] が図形 NOTE-001003 の禁止領域 Rect[x=186.0, y=90.0, width=128.0, height=40.0] の内部にある",
                v3.reason());
        assertEquals(1, server.invocations, "起動 1 回、再探索なし");
        assertEquals(List.of("A", "B", "NOTE-001003", "__via__V2#0"), sentNodeIds(server, 0), "拒否した V3 の仮想要素はない");
        assertEquals(List.of("V2#0", "V2#1", "F1"), sentEdgeIds(server, 0), "通常辺・分割辺を 1 つのグラフに。入力順 (VIA はその位置で区間に展開)");
        assertEquals(List.of(f4), request.fixedRoutes(), "FIXED は不変で結果には含めない");
    }

    @Test
    void 入力順を変えても結果の順序は入力に従う_P07_B07_B08() {
        RouteRequest v2 = via("V2", 250, 60);
        RouteRequest f1 = auto("F1");
        RouteRequest v3 = via("V3", 250, 110);
        Map<String, List<double[]>> routes = Map.of("V2", cleanRoute(250, 60), "F1", F1_LEGIT);

        ScriptedServer reversed = new ScriptedServer();
        reversed.script.add(responses(request(ANNOTATED, v3, f1, v2), routes));
        assertEquals(List.of("V3", "F1", "V2"), edgeIds(new LibavoidEdgeRouter(reversed, TIMEOUT).route(
                new RoutingRequest(ANNOTATED, List.of(v3, f1, v2), List.of()))));
        assertEquals(List.of("A", "B", "NOTE-001003", "__via__V2#0"), sentNodeIds(reversed, 0));
        assertEquals(List.of("F1", "V2#0", "V2#1"), sentEdgeIds(reversed, 0), "V3 は送らないので F1 が先頭");

        ScriptedServer fFirst = new ScriptedServer();
        fFirst.script.add(responses(request(ANNOTATED, f1, v2, v3), routes));
        assertEquals(List.of("F1", "V2", "V3"), edgeIds(new LibavoidEdgeRouter(fFirst, TIMEOUT).route(
                new RoutingRequest(ANNOTATED, List.of(f1, v2, v3), List.of()))));
        assertEquals(List.of("F1", "V2#0", "V2#1"), sentEdgeIds(fFirst, 0));
    }

    @Test
    void 全件拒否なら起動0回で失敗を入力順に返す_P07_C07() {
        ScriptedServer server = new ScriptedServer();
        RouteRequest bad1 = via("V6", 250, 110);       // 注釈本体内部
        RouteRequest bad2 = new RouteRequest(new EdgeId("F3"), A_EAST_OFF_EDGE, B_WEST);   // 接続点が辺上にない
        RouteRequest bad3 = via("V3", 250, 92);        // 注釈余白内部

        RoutingResult.Completed completed = completed(new LibavoidEdgeRouter(server, TIMEOUT).route(
                new RoutingRequest(ANNOTATED, List.of(bad1, bad2, bad3), List.of())));

        assertEquals(List.of("V6", "F3", "V3"), edgeIds(completed));
        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, failed(completed, 0).kind());
        assertEquals(RouteFailureKind.INVALID_ENDPOINT, failed(completed, 1).kind(), "AUTO も VIA と同じ端点検査");
        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, failed(completed, 2).kind());
        assertEquals(0, server.invocations, "起動 0 回");
    }

    /** A の EAST 辺から外れた接続点 (100, 60)。 */
    private static final Endpoint A_EAST_OFF_EDGE = new Endpoint(new NodeId("A"), new Point(100, 60), Side.EAST);

    // ---- 端点の不成立は必須点より先。仮想要素は未定義参照の受け先にならない (09c C01〜C04、10 I06) ----

    @Test
    void 未定義参照の辺だけ起動前に拒否し同居するVIAは成功する_P01_C01_C04_I06() {
        // 始点または終点が未定義の __via__V2#0 (V2 の仮想要素の希望名と同じ文字列) を指す AUTO / VIA を V2 に混ぜる。
        // 予約により仮想要素は __via__V2#0~1 になり、未定義参照が仮想要素に接続されることはない
        Endpoint undefinedEast = new Endpoint(new NodeId("__via__V2#0"), new Point(250, 110), Side.EAST);
        Endpoint undefinedWest = new Endpoint(new NodeId("__via__V2#0"), new Point(250, 110), Side.WEST);
        RouteRequest v2 = via("V2", 250, 110);
        List<RouteRequest> bads = List.of(
                new RouteRequest(new EdgeId("F"), undefinedEast, B_WEST),
                new RouteRequest(new EdgeId("F"), A_EAST, undefinedWest),
                new RouteRequest(new EdgeId("VX"), undefinedEast, B_WEST, List.of(new Point(300, 110))),
                new RouteRequest(new EdgeId("VX"), A_EAST, undefinedWest, List.of(new Point(300, 110))));
        for (RouteRequest bad : bads) {
            for (boolean viaFirst : new boolean[] {true, false}) {
                ScriptedServer server = new ScriptedServer();
                List<RouteRequest> edges = viaFirst ? List.of(v2, bad) : List.of(bad, v2);
                RoutingRequest request = new RoutingRequest(PLAIN, edges, List.of());
                server.script.add(responses(request, Map.of("V2", pts(100, 110, 250, 110, 400, 110))));

                RoutingResult.Completed completed = completed(new LibavoidEdgeRouter(server, TIMEOUT).route(request));

                assertEquals(edges.stream().map(e -> e.edgeId().value()).toList(), edgeIds(completed), "元の順序");
                RouteResult.Failed f = failed(completed, viaFirst ? 1 : 0);
                assertEquals(RouteFailureKind.INVALID_ENDPOINT, f.kind(), bad.edgeId().value());
                assertTrue(f.reason().startsWith(bad.source().equals(undefinedEast) ? "接続元: ノード __via__V2#0 が接続可能な図形にない"
                        : "接続先: ノード __via__V2#0 が接続可能な図形にない"), f.reason());
                assertInstanceOf(RouteResult.Routed.class, completed.results().get(viaFirst ? 0 : 1), "V2 は成功する");
                assertEquals(1, server.invocations);
                assertEquals(List.of("A", "B", "__via__V2#0~1"), sentNodeIds(server, 0), "仮想要素は別名。不正辺の区間・ポートはない");
                assertEquals(List.of("V2#0", "V2#1"), sentEdgeIds(server, 0));
                ElkNode dummy = server.roots.get(0).getChildren().get(2);
                assertEquals(2, dummy.getPorts().size(), "V2 の分のピン 2 つだけ");
            }
        }
    }

    @Test
    void 端点の不成立は必須点の不成立より先に返す_P01_C06() {
        // VIA の始点が未定義で、必須点も注釈 (true) の禁止領域の内部。端点 (INVALID_ENDPOINT) が必須点 (UNSATISFIABLE) より先
        RouteRequest vx = new RouteRequest(new EdgeId("VX"), new Endpoint(new NodeId("Z"), new Point(10, 10), Side.EAST), B_WEST,
                List.of(new Point(250, 110)));
        ScriptedServer server = new ScriptedServer();
        RoutingRequest request = new RoutingRequest(ANNOTATED, List.of(vx), List.of());

        RouteResult.Failed failed = failed(new LibavoidEdgeRouter(server, TIMEOUT).route(request), 0);

        assertEquals(RouteFailureKind.INVALID_ENDPOINT, failed.kind());
        assertTrue(failed.reason().startsWith("接続元: ノード Z が接続可能な図形にない"), failed.reason());
        assertEquals(0, server.invocations);
    }

    @Test
    void 両端とも不正なら両方の理由を並べる_P01_C06() {
        // 接続元は A の辺上にない点、接続先は注釈 (true) の余白込みの左端で本体の WEST 辺 (x = 190) 上にない点。
        // 通過可否にかかわらず辺上の判定は行うので、両端とも「辺上にない」理由で拒否する (旧試験は接続先を「接続点を持てない要素」としていた)
        Endpoint offEdge = new Endpoint(new NodeId("A"), new Point(100, 60), Side.WEST);
        Endpoint offAnnotation = new Endpoint(new NodeId("NOTE-001003"), new Point(186, 110), Side.WEST);
        RouteRequest vx = new RouteRequest(new EdgeId("VX"), offEdge, offAnnotation, List.of(new Point(250, 60)));
        ScriptedServer server = new ScriptedServer();

        RouteResult.Failed failed = failed(new LibavoidEdgeRouter(server, TIMEOUT).route(request(ANNOTATED, vx)), 0);

        assertEquals(RouteFailureKind.INVALID_ENDPOINT, failed.kind());
        assertEquals("接続元: 接続点 (100.0, 60.0) がノード A Rect[x=0.0, y=80.0, width=100.0, height=60.0] の WEST 辺上にない"
                + " / 接続先: 接続点 (186.0, 110.0) がノード NOTE-001003 Rect[x=190.0, y=94.0, width=120.0, height=32.0] の WEST 辺上にない",
                failed.reason());
        assertEquals(0, server.invocations);
    }

    // ---- 通過可否 (ADR-0020 決定3)。同じ矩形を true / false で切り替えると、VIA 必須点の所属 (起動前検査の (d)) と
    //      連結後の再検証だけが切り替わる。端点の検査は変わらない ----

    /** 注釈と同じ矩形 [190, 94, 120, 32]、余白 4。{@code obstacle} だけが違う。 */
    private static Node annotation(boolean obstacle) {
        return new Node(new NodeId("NOTE-001003"), new Rect(190, 94, 120, 32), 4, obstacle);
    }

    @Test
    void 同じ矩形をtrueからfalseに切り替えると必須点がその内部にあっても起動前に拒否されず配線できる() {
        // V2 の必須点 (250,110) は注釈の本体内部。true なら起動前拒否、false なら同じ入力が配線できる
        RouteRequest v2 = via("V2", 250, 110);

        ScriptedServer blocking = new ScriptedServer();
        blocking.script.add(Map.of("V2#0", pts(100, 110, 250, 110), "V2#1", pts(250, 110, 400, 110)));
        RoutingRequest blockingRequest = new RoutingRequest(List.of(A, B, annotation(true)), List.of(v2), List.of());
        RouteResult.Failed rejected = failed(new LibavoidEdgeRouter(blocking, TIMEOUT).route(blockingRequest), 0);

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, rejected.kind());
        assertEquals("必須点 0 Point[x=250.0, y=110.0] が図形 NOTE-001003 の禁止領域 Rect[x=186.0, y=90.0, width=128.0, height=40.0] の内部にある",
                rejected.reason());
        assertEquals(0, blocking.invocations, "起動前に拒否");

        ScriptedServer passable = new ScriptedServer();
        passable.script.add(Map.of("V2#0", pts(100, 110, 250, 110), "V2#1", pts(250, 110, 400, 110)));
        RoutingRequest passableRequest = new RoutingRequest(List.of(A, B, annotation(false)), List.of(v2), List.of());
        RouteResult.Routed routed = routed(new LibavoidEdgeRouter(passable, TIMEOUT).route(passableRequest), 0);

        assertEquals(Polyline.of(new Point(100, 110), new Point(250, 110), new Point(400, 110)), routed.route(),
                "false なら注釈の本体を通って直進できる。必須点は頂点");
        assertEquals(1, passable.invocations);
    }

    @Test
    void 同じ矩形をtrueからfalseに切り替えると連結後の再検証の侵入だけが消える() {
        // 起動前検査を通る必須点 (250,60) で、連結後の経路が注釈の余白の帯 (y = 92、x ∈ (186, 250)) を横切る場合
        RouteRequest v2 = via("V2", 250, 60);
        Map<String, List<double[]>> script = Map.of("V2#0", pts(100, 110, 141, 110, 141, 92, 250, 92, 250, 60),
                "V2#1", pts(250, 60, 359, 60, 359, 110, 400, 110));

        ScriptedServer blocking = new ScriptedServer();
        blocking.script.add(script);
        RouteResult.Failed rejected = failed(new LibavoidEdgeRouter(blocking, TIMEOUT)
                .route(new RoutingRequest(List.of(A, B, annotation(true)), List.of(v2), List.of())), 0);
        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, rejected.kind());
        assertEquals("経路が障害物の内部を通る: [NOTE-001003]", rejected.reason(), "連結後の経路が true の注釈の帯を通る");

        ScriptedServer passable = new ScriptedServer();
        passable.script.add(script);
        RouteResult.Routed routed = routed(new LibavoidEdgeRouter(passable, TIMEOUT)
                .route(new RoutingRequest(List.of(A, B, annotation(false)), List.of(v2), List.of())), 0);
        assertEquals(Polyline.of(new Point(100, 110), new Point(141, 110), new Point(141, 92), new Point(250, 92),
                new Point(250, 60), new Point(359, 60), new Point(359, 110), new Point(400, 110)), routed.route());
    }

    @Test
    void 注釈の本体の辺上にない接続点はtrueでもfalseでもVIAの起動前に拒否する() {
        // 接続点の検査は通過可否にかかわらない (ADR-0020 決定1・3)。必須点 (250,110) が注釈の内部かどうかより先に端点を返す
        Endpoint offAnnotation = new Endpoint(new NodeId("NOTE-001003"), new Point(186, 110), Side.WEST);
        for (Node note : List.of(annotation(true), annotation(false))) {
            ScriptedServer server = new ScriptedServer();
            RouteRequest toOff = new RouteRequest(new EdgeId("VX"), A_EAST, offAnnotation, List.of(new Point(250, 110)));
            RouteResult.Failed failed = failed(new LibavoidEdgeRouter(server, TIMEOUT)
                    .route(new RoutingRequest(List.of(A, B, note), List.of(toOff), List.of())), 0);

            assertEquals(RouteFailureKind.INVALID_ENDPOINT, failed.kind(), note.toString());
            assertTrue(failed.reason().startsWith("接続先: 接続点 (186.0, 110.0) がノード NOTE-001003"), failed.reason());
            assertEquals(0, server.invocations);
        }
    }

    // ---- 区間の応答欠落 (10 I06、09b B10)。ルーターは構造化した失敗を返し、VIA 層が対応表で元の辺と区間番号に戻す ----

    @Test
    void 区間の応答欠落は元の辺IDと区間番号でグラフ全体の失敗にする_P01_P06_I06() {
        // VIA V2 と AUTO V2#1。区間 1 の希望名 V2#1 は AUTO の辺 ID と衝突するので V2#1~1 になる。V2#1~1 を欠落させる
        RouteRequest v2 = via("V2", 250, 60);
        RouteRequest collision = auto("V2#1");
        RoutingRequest request = new RoutingRequest(PLAIN, List.of(v2, collision), List.of());
        ScriptedServer server = new ScriptedServer();
        server.script.add(Map.of("V2#0", pts(100, 110, 141, 110, 141, 60, 250, 60), "V2#1~1", pts(250, 60, 359, 60, 359, 110, 400, 110)));
        server.script.add(Map.of("V2#0", pts(100, 110, 141, 110, 141, 60, 250, 60), "V2#1", F1_LEGIT));

        // 1 回目: 利用者の AUTO 辺 V2#1 が欠落
        RoutingResult.Failed first = graphFailure(new LibavoidEdgeRouter(server, TIMEOUT).route(request));
        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, first.kind());
        assertEquals("応答に辺「V2#1」の経路がない", first.reason(), "AUTO の辺は元の ID のまま");

        // 2 回目: 区間 V2#1~1 が欠落
        RoutingResult.Failed second = graphFailure(new LibavoidEdgeRouter(server, TIMEOUT).route(request));
        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, second.kind());
        assertEquals("応答に辺「V2」の区間 1 の経路がない", second.reason());
        assertFalse(second.reason().contains("~"), "別名は理由に出さない: " + second.reason());
    }

    @Test
    void 区間の別名が連番を飛ばしても理由は同じになる_P01_I06() {
        // VIA V2、AUTO V2#1、AUTO V2#1~1 の 3 本。区間 1 の希望名 V2#1 は ~1 も使用済みなので V2#1~2 になる
        RouteRequest v2 = via("V2", 250, 60);
        RoutingRequest request = new RoutingRequest(PLAIN, List.of(v2, auto("V2#1"), auto("V2#1~1")), List.of());
        ScriptedServer server = new ScriptedServer();
        server.script.add(Map.of("V2#0", pts(100, 110, 141, 110, 141, 60, 250, 60), "V2#1", F1_LEGIT, "V2#1~1", F1_LEGIT));

        RoutingResult.Failed failed = graphFailure(new LibavoidEdgeRouter(server, TIMEOUT).route(request));

        assertEquals("応答に辺「V2」の区間 1 の経路がない", failed.reason(), "内部 ID V2#1~2 も別名があったことも出さない");
        assertEquals(List.of("V2#0", "V2#1~2", "V2#1", "V2#1~1"), sentEdgeIds(server, 0), "入力順。区間は V2#0, V2#1~2");

        // 利用者の辺 V2#1~1 が欠落した場合は内部 ID が V2#1~1 のまま (対応表にない) なので元の ID で書く
        ScriptedServer other = new ScriptedServer();
        other.script.add(Map.of("V2#0", pts(100, 110, 141, 110, 141, 60, 250, 60), "V2#1~2", pts(250, 60, 359, 60, 359, 110, 400, 110), "V2#1", F1_LEGIT));
        assertEquals("応答に辺「V2#1~1」の経路がない",
                graphFailure(new LibavoidEdgeRouter(other, TIMEOUT).route(request)).reason());
    }

    @Test
    void セクションが2つ以上の区間はグラフ全体の失敗にする_P06() {
        ScriptedServer server = new ScriptedServer();
        server.script.add(Map.of("V2#0", pts(100, 110, 141, 110, 141, 60, 250, 60), "V2#1", pts(250, 60, 359, 60, 359, 110, 400, 110)));
        server.afterRouting.add(root -> {
            for (ElkNode child : root.getChildren()) {
                for (ElkEdge edge : ElkGraphUtil.allOutgoingEdges(child)) {
                    if (edge.getIdentifier().equals("V2#1")) {
                        ElkGraphUtil.createEdgeSection(edge);
                    }
                }
            }
        });

        RoutingResult.Failed failed = graphFailure(new LibavoidEdgeRouter(server, TIMEOUT).route(request(PLAIN, via("V2", 250, 60))));

        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, failed.kind());
        assertEquals("応答に辺「V2」の区間 1 の経路が 2 つある", failed.reason());
        assertEquals(1, server.invocations);
    }

    // ---- ADR-0013 決定2。区間の局所検査の違反の分類は AUTO 辺と同じ ----

    @Test
    void 区間の補正前の非直交はグラフ全体の失敗にする_P06() {
        ScriptedServer server = new ScriptedServer();
        server.script.add(Map.of("V2#0", pts(100, 110, 141, 110, 141, 60, 250, 60), "V2#1", pts(250, 60, 359, 61, 359, 110, 400, 110)));

        RoutingResult.Failed failed = graphFailure(new LibavoidEdgeRouter(server, TIMEOUT).route(request(PLAIN, via("V2", 250, 60))));

        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, failed.kind());
        assertEquals("辺「V2」の区間 1 の経路が水平・垂直でない: [Point[x=250.0, y=60.0], Point[x=359.0, y=61.0], "
                + "Point[x=359.0, y=110.0], Point[x=400.0, y=110.0]]", failed.reason());
    }

    @Test
    void 区間の補正後の非直交もグラフ全体の失敗にする_P06() {
        // 区間 1 の始点は許容 (5e-7) 内でピンからずれており、生の点列は直交に見える。端点をピンに合わせると傾く
        ScriptedServer server = new ScriptedServer();
        server.script.add(Map.of("V2#0", pts(100, 110, 141, 110, 141, 60, 250, 60),
                "V2#1", pts(250, 60.0000005, 250.000002, 60.0000011, 359.000002, 60.0000011, 359.000002, 110, 400, 110)));

        RoutingResult.Failed failed = graphFailure(new LibavoidEdgeRouter(server, TIMEOUT).route(request(PLAIN, via("V2", 250, 60))));

        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, failed.kind());
        assertTrue(failed.reason().startsWith("辺「V2」の区間 1 の経路が水平・垂直でない: [Point[x=250.0, y=60.0], "), failed.reason());
    }

    @Test
    void 区間の有限でない座標はグラフ全体の失敗にする_P06() {
        ScriptedServer server = new ScriptedServer();
        server.script.add(Map.of("V2#0", pts(100, 110, 141, 110, 141, 60, 250, 60), "V2#1", pts(250, 60, Double.NaN, 60, 400, 110)));

        RoutingResult.Failed failed = graphFailure(new LibavoidEdgeRouter(server, TIMEOUT).route(request(PLAIN, via("V2", 250, 60))));

        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, failed.kind());
        assertTrue(failed.reason().startsWith("辺「V2」の区間 1 の経路に有限でない座標が含まれる: x must be finite but was NaN"), failed.reason());
    }

    @Test
    void 区間の両端がポートに一致しなければその辺だけの失敗にして補線しない_P06() {
        // 区間 1 が (251, 60) から始まる。区間 0 の終点 (250, 60) と離れていても線で埋めない
        ScriptedServer server = new ScriptedServer();
        server.script.add(Map.of("V2#0", pts(100, 110, 141, 110, 141, 60, 250, 60), "V2#1", pts(251, 60, 359, 60, 359, 110, 400, 110)));

        RoutingResult.Completed completed = completed(new LibavoidEdgeRouter(server, TIMEOUT).route(request(PLAIN, via("V2", 250, 60))));

        RouteResult.Failed v2 = failed(completed, 0);
        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, v2.kind());
        assertEquals("区間 1: 始点 Point[x=251.0, y=60.0] が接続元 Point[x=250.0, y=60.0] に一致しない", v2.reason());
        assertEquals(1, server.invocations, "辺単位の失敗なので他の辺があれば続行する");
    }

    @Test
    void 区間に長さ0でない区間がなければその辺だけの失敗にする_P06() {
        ScriptedServer server = new ScriptedServer();
        server.script.add(Map.of("V2#0", pts(100, 110, 141, 110, 141, 60, 250, 60), "V2#1", pts(250, 60, 250, 60, 250, 60), "F1", F1_LEGIT));

        RouteResult.Failed v2 = failed(new LibavoidEdgeRouter(server, TIMEOUT).route(request(PLAIN, via("V2", 250, 60), auto("F1"))), 0);

        assertEquals("区間 1: 終点 Point[x=250.0, y=60.0] が接続先 Point[x=400.0, y=110.0] に一致しない / 経路に長さ 0 でない区間がない (接続方向を確認できない)",
                v2.reason(), "AUTO と同じ文言と順 (端点不一致、長さ 0)");
    }

    @Test
    void 仮想要素が動いていたらグラフ全体の失敗にし仮想要素を元の辺と必須点番号で書く_P06() {
        ScriptedServer server = new ScriptedServer();
        server.script.add(Map.of("V2#0", pts(100, 110, 141, 110, 141, 60, 250, 60), "V2#1", pts(250, 60, 359, 60, 359, 110, 400, 110)));
        server.afterRouting.add(root -> {
            ElkNode dummy = root.getChildren().get(2);
            dummy.setX(dummy.getX() + 1);
        });

        RoutingResult.Failed failed = graphFailure(new LibavoidEdgeRouter(server, TIMEOUT).route(request(PLAIN, via("V2", 250, 60))));

        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, failed.kind());
        assertTrue(failed.reason().startsWith("配線エンジンがノードの位置・寸法を変更した: 辺「V2」の必須点 0 (仮想要素)の位置・寸法が変わった: "), failed.reason());
        assertFalse(failed.reason().contains("__via__"), "内部 ID は出さない: " + failed.reason());
    }

    // ---- V07。帯の中の必須点は区間の局所検査で落とさず、連結後の出口規則で決める ----

    @Test
    void 余白4の帯の中を直進する必須点は通れる_P02_V07() {
        ScriptedServer server = new ScriptedServer();
        server.script.add(Map.of("V2#0", pts(100, 110, 102, 110), "V2#1", pts(102, 110, 400, 110)));

        RouteResult.Routed v2 = routed(new LibavoidEdgeRouter(server, TIMEOUT).route(request(List.of(A4, B4), via("V2", 102, 110))), 0);

        assertEquals(Polyline.of(new Point(100, 110), new Point(102, 110), new Point(400, 110)), v2.route());
        assertEquals(List.of(), v2.warnings());
        assertEquals(1, server.invocations);
    }

    @Test
    void 余白4の帯の中で折れが必要な必須点は連結後にAの侵入として拒否する_P03_V07() {
        // (102,112)。第 2 区間は A の帯の中から始まるので、区間単位で検査すると誤って [A] になる。連結後の出口規則で判定する
        ScriptedServer server = new ScriptedServer();
        server.script.add(Map.of("V2#0", pts(100, 110, 102, 110, 102, 112), "V2#1", pts(102, 112, 104, 112, 104, 110, 400, 110)));

        RouteResult.Failed v2 = failed(new LibavoidEdgeRouter(server, TIMEOUT).route(request(List.of(A4, B4), via("V2", 102, 112))), 0);

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, v2.kind());
        assertEquals("経路が障害物の内部を通る: [A]", v2.reason());
        assertEquals(1, server.invocations, "再検証違反は再探索の対象外");
    }

    @Test
    void 連結後の経路が第三者の禁止領域を横切ればその辺だけの失敗にする_P03() {
        ScriptedServer server = new ScriptedServer();
        server.script.add(responses(request(ANNOTATED, via("V2", 250, 60)), Map.of("V2", pts(100, 110, 141, 110, 141, 60, 250, 60, 250, 110, 400, 110))));

        RouteResult.Failed v2 = failed(new LibavoidEdgeRouter(server, TIMEOUT).route(request(ANNOTATED, via("V2", 250, 60))), 0);

        assertEquals("経路が障害物の内部を通る: [NOTE-001003]", v2.reason(), "元の図形だけの禁止領域で再検証する");
    }

    @Test
    void 連結後の接続方向の違反もその辺だけの失敗にする() {
        // 区間 0 が A から NORTH へ出る。区間単位では見ない接続方向を連結後に検出する
        ScriptedServer server = new ScriptedServer();
        server.script.add(Map.of("V2#0", pts(100, 110, 100, 60, 250, 60), "V2#1", pts(250, 60, 359, 60, 359, 110, 400, 110)));

        RouteResult.Failed v2 = failed(new LibavoidEdgeRouter(server, TIMEOUT).route(request(PLAIN, via("V2", 250, 60))), 0);

        assertEquals("接続元 A の EAST 辺から出ていない (最初の区間の向き: NORTH)", v2.reason());
    }

    // ---- P05 点接触・自己交差・再訪は警告。正の長さの自己重複は失敗 (ADR-0012 決定12・14) ----

    @Test
    void 自己交差だけの経路は成功し警告を返す_P05() {
        // (300,110)→(300,50) の縦線と (200,80)→(350,80) の横線が (300,80) で交差する。正の長さの重複はない
        ScriptedServer server = new ScriptedServer();
        RouteRequest v2 = via("V2", 250, 50);
        server.script.add(responses(request(PLAIN, v2),
                Map.of("V2", pts(100, 110, 300, 110, 300, 50, 250, 50, 200, 50, 200, 80, 350, 80, 350, 110, 400, 110))));

        RouteResult.Routed routed = routed(new LibavoidEdgeRouter(server, TIMEOUT).route(request(PLAIN, v2)), 0);

        assertEquals(List.of(RouteWarningKind.SELF_CROSSING), routed.warnings().stream().map(RouteWarning::kind).toList());
        assertEquals("辺「V2」の区間 0 と区間 1 が Point[x=300.0, y=80.0] で交差する", routed.warnings().get(0).reason());
        assertEquals(9, routed.route().points().size(), "点列はそのまま");
        assertEquals(1, server.invocations, "警告は再探索しない");
    }

    @Test
    void 再訪と点接触は警告になり頂点は必須点番号で示す_P05() {
        // (200,110) をもう一度訪れる (再訪)。区間 0 の縦線と再訪後の縦線が (200,110) で点接触する
        ScriptedServer server = new ScriptedServer();
        RouteRequest v2 = via("V2", 250, 60);
        server.script.add(responses(request(PLAIN, v2), Map.of("V2", pts(100, 110, 200, 110, 200, 60, 250, 60, 300, 60, 300, 110,
                200, 110, 200, 140, 350, 140, 350, 110, 400, 110))));

        RouteResult.Routed routed = routed(new LibavoidEdgeRouter(server, TIMEOUT).route(request(PLAIN, v2)), 0);

        List<RouteWarningKind> kinds = routed.warnings().stream().map(RouteWarning::kind).toList();
        assertEquals(1, kinds.stream().filter(k -> k == RouteWarningKind.REVISIT).count(), kinds.toString());
        assertEquals(4, kinds.stream().filter(k -> k == RouteWarningKind.POINT_CONTACT).count(), kinds.toString());
        RouteWarning revisit = routed.warnings().stream().filter(w -> w.kind() == RouteWarningKind.REVISIT).findFirst().orElseThrow();
        assertEquals("辺「V2」が Point[x=200.0, y=110.0] を再訪する (初回は区間 0、再訪は区間 1)", revisit.reason(),
                "再訪点は必須点ではないので、初回と再訪の通過位置を区間番号で示す");
        assertEquals(1, server.invocations);
    }

    @Test
    void 再訪点が必須点なら番号を添える_P05() {
        // S → A → B → … → A → T の形。A (200,110) が再訪され、A は必須点 0。正の長さの重複はない
        ScriptedServer server = new ScriptedServer();
        RouteRequest v2 = via("V2", 200, 110, 250, 60);
        server.script.add(responses(request(PLAIN, v2), Map.of("V2", pts(100, 110, 200, 110, 200, 60, 250, 60, 300, 60, 300, 110,
                200, 110, 200, 140, 350, 140, 350, 110, 400, 110))));

        RouteResult.Routed routed = routed(new LibavoidEdgeRouter(server, TIMEOUT).route(request(PLAIN, v2)), 0);

        RouteWarning revisit = routed.warnings().stream().filter(w -> w.kind() == RouteWarningKind.REVISIT)
                .filter(w -> w.reason().contains("Point[x=200.0, y=110.0]")).findFirst().orElseThrow();
        assertEquals("辺「V2」が Point[x=200.0, y=110.0] を再訪する (初回は必須点 0、再訪は区間 2)", revisit.reason(),
                "初回は必須点 0、再訪は必須点ではないので区間で示す");
    }

    // ---- 12a R2 所見から必須点・区間を添字で追跡する。表示文字列の照合はしない ----

    /** 1 本の VIA の連結経路を、必須点のある頂点の位置 {@code viaVertices} で区間に分ける。同一座標の必須点があるときに使う。 */
    private static Map<String, List<double[]>> splitAt(String id, List<double[]> joined, int... viaVertices) {
        Map<String, List<double[]>> routes = new HashMap<>();
        int[] cuts = new int[viaVertices.length + 2];
        cuts[0] = 0;
        System.arraycopy(viaVertices, 0, cuts, 1, viaVertices.length);
        cuts[cuts.length - 1] = joined.size() - 1;
        for (int k = 0; k < cuts.length - 1; k++) {
            assertTrue(cuts[k] < cuts[k + 1], "区間 " + k + " は長さ 0 でない: " + describe(joined));
            routes.put(id + "#" + k, new ArrayList<>(joined.subList(cuts[k], cuts[k + 1] + 1)));
        }
        return routes;
    }

    /** (100,110) → (200,110) → (200,60) → (250,60) → (300,60) → (300,110) → (200,110) → (200,140) → (350,140) → (350,110) → (400,110)。 */
    private static final List<double[]> REVISIT_200 = pts(100, 110, 200, 110, 200, 60, 250, 60, 300, 60, 300, 110, 200, 110, 200, 140,
            350, 140, 350, 110, 400, 110);

    @Test
    void 再訪が同一座標の別の必須点なら再訪側の必須点番号を示す_P05() {
        // 必須点 0 と必須点 2 が同じ座標 (200,110) (非連続なので起動前拒否されない)。再訪は必須点 2 の頂点で起きる
        RouteRequest v2 = via("V2", 200, 110, 250, 60, 200, 110);
        ScriptedServer server = new ScriptedServer();
        server.script.add(splitAt("V2", REVISIT_200, 1, 3, 6));     // 必須点 0 は頂点 1、必須点 1 は頂点 3、必須点 2 は頂点 6

        RouteResult.Routed routed = routed(new LibavoidEdgeRouter(server, TIMEOUT).route(request(PLAIN, v2)), 0);

        RouteWarning revisit = routed.warnings().stream().filter(w -> w.kind() == RouteWarningKind.REVISIT).findFirst().orElseThrow();
        assertEquals("辺「V2」が Point[x=200.0, y=110.0] を再訪する (初回は必須点 0、再訪は必須点 2)", revisit.reason(),
                "同じ座標でも、初回は必須点 0、再訪は必須点 2 と区別する");
        assertEquals(List.of(new Point(100, 110), new Point(200, 110), new Point(200, 60), new Point(250, 60), new Point(300, 60),
                new Point(300, 110), new Point(200, 110), new Point(200, 140), new Point(350, 140), new Point(350, 110),
                new Point(400, 110)), routed.route().points(), "点列はそのまま。必須点 0 (頂点 1) と必須点 2 (頂点 6) は別の頂点");
        assertEquals(1, server.invocations);
    }

    @Test
    void 符号付きゼロの必須点も同じ座標として初回の必須点番号を示す_P05() {
        // 必須点 0 の y は -0.0。再訪頂点は +0.0 で、座標としては同じ地点 (-0.0 == 0.0)。許容値は置かない
        RouteRequest v2 = via("V2", 250, -0.0);
        List<double[]> joined = pts(100, 110, 141, 110, 141, 0, 250, -0.0, 300, 0, 300, 140, 250, 140, 250, 0, 250, -10, 359, -10,
                359, 110, 400, 110);
        ScriptedServer server = new ScriptedServer();
        server.script.add(splitAt("V2", joined, 3));

        RouteResult.Routed routed = routed(new LibavoidEdgeRouter(server, TIMEOUT).route(request(PLAIN, v2)), 0);

        assertEquals(Double.toString(-0.0), Double.toString(routed.route().points().get(3).y()), "必須点の頂点は指定値のまま");
        RouteWarning revisit = routed.warnings().stream().filter(w -> w.kind() == RouteWarningKind.REVISIT).findFirst().orElseThrow();
        assertEquals("辺「V2」が Point[x=250.0, y=0.0] を再訪する (初回は必須点 0、再訪は区間 1)", revisit.reason());
    }

    @Test
    void 必須点での折り返しはその必須点番号を示す_P05() {
        // 必須点 1 (250,140) に西から到着して折り返す (区間 1 の末尾と区間 2 の冒頭、長さ 50)。n = 2 なので 15 代替の後に上限到達
        RouteRequest v2 = via("V2", 250, 60, 250, 140);
        RoutingRequest request = request(PLAIN, v2);
        ScriptedServer server = new ScriptedServer();
        server.repeat(responses(request, Map.of("V2", pts(100, 110, 141, 110, 141, 60, 250, 60, 300, 60, 300, 100, 200, 100,
                200, 140, 250, 140, 200, 140, 200, 170, 359, 170, 359, 110, 400, 110))), 20);

        RouteResult.Failed v2Failed = failed(new LibavoidEdgeRouter(server, TIMEOUT).route(request), 0);

        assertEquals(16, server.invocations);
        assertEquals("経路が自己重複する: 逆走 (区間 1 と区間 2、折り返し Point[x=250.0, y=140.0] 共通 y=140.0 x∈[200.0, 250.0]、"
                + "長さ 50.0、必須点 1) / 対向ポートの代替候補を 15 回試したが採用に至らなかった (上限到達)", v2Failed.reason());
    }

    @Test
    void 必須点を含まない重複には必須点番号を付けない_P05() {
        // 折り返し (必須点 0) のほかに、(141,60) 〜 (141,110) の逆方向の重複がある。後者の頂点 (1,2,4,5) は必須点ではない
        RouteRequest v1 = via("V1", 250, 60);
        RoutingRequest request = request(PLAIN, v1);
        ScriptedServer server = new ScriptedServer();
        server.repeat(responses(request, Map.of("V1", overlapRoute(250, 60))), 10);

        RouteResult.Failed v1Failed = failed(new LibavoidEdgeRouter(server, TIMEOUT).route(request), 0);

        assertEquals("経路が自己重複する: 逆方向の重複 (区間 0 と区間 1、逆方向 x=141.0 y∈[60.0, 110.0] (完全)、長さ 50.0), "
                + "逆走 (区間 0 と区間 1、折り返し Point[x=250.0, y=60.0] 共通 y=60.0 x∈[141.0, 250.0]、長さ 109.0、必須点 0)"
                + " / 対向ポートの代替候補を 3 回試したが採用に至らなかった (候補なし)", v1Failed.reason());
    }

    @Test
    void 必須点での点接触は必須点番号を示す_P05() {
        // 必須点 0 (250,60) を通ったあと、(250,140) から戻って同じ地点をもう一度通る (再訪、頂点 7)。
        // 戻りの縦線 (区間 1) は区間 0 の終点・区間 1 の始点の両方に (250,60) で触れるので、点接触 4 件はすべて必須点 0 の
        // 頂点で起きる。2 件は「区間 0 と区間 1」、2 件は戻りの縦線と再訪後の縦線の「区間 1」
        RouteRequest v2 = via("V2", 250, 60);
        ScriptedServer server = new ScriptedServer();
        server.script.add(splitAt("V2", pts(100, 110, 141, 110, 141, 60, 250, 60, 300, 60, 300, 140, 250, 140, 250, 60, 250, 40,
                359, 40, 359, 110, 400, 110), 3));

        RouteResult.Routed routed = routed(new LibavoidEdgeRouter(server, TIMEOUT).route(request(PLAIN, v2)), 0);

        assertEquals(List.of(
                "辺「V2」の区間 0 と区間 1 が Point[x=250.0, y=60.0] で点接触する (必須点 0)",
                "辺「V2」の区間 0 と区間 1 が Point[x=250.0, y=60.0] で点接触する (必須点 0)",
                "辺「V2」の区間 1 が Point[x=250.0, y=60.0] で点接触する (必須点 0)",
                "辺「V2」の区間 1 が Point[x=250.0, y=60.0] で点接触する (必須点 0)",
                "辺「V2」が Point[x=250.0, y=60.0] を再訪する (初回は必須点 0、再訪は区間 1)"),
                routed.warnings().stream().map(RouteWarning::reason).toList(), "警告の種別・件数・順序は変えない");
        assertEquals(List.of(RouteWarningKind.POINT_CONTACT, RouteWarningKind.POINT_CONTACT, RouteWarningKind.POINT_CONTACT,
                RouteWarningKind.POINT_CONTACT, RouteWarningKind.REVISIT), routed.warnings().stream().map(RouteWarning::kind).toList());
        assertEquals(1, server.invocations);
    }

    // ---- P08 再探索 (ADR-0012 決定13、ADR-0013 決定1・3・4)。脚本化した追跡 S1〜S6、R1〜R5 (結果書 11 §5.4・§8) ----

    private static final Node C_AT_60 = new Node(new NodeId("C"), new Rect(300, 50, 20, 20), 0, true);
    private static final Node C_AT_200 = new Node(new NodeId("C"), new Rect(300, 190, 20, 20), 0, true);

    @Test
    void 初回失敗辺が混在しても再探索対象の辺が解消すれば採用する_S1_Q8() {
        // F1 成功、V1 自己重複、V2 成功、V3 出口規則違反 (再探索の対象外)。試行 2 で V1 が解消 → 採用。V3 の失敗は採用条件に入らない
        RouteRequest f1 = auto("F1");
        RouteRequest v1 = via("V1", 250, 60);
        RouteRequest v2 = via("V2", 250, 140);
        RouteRequest v3 = via("V3", 250, 200);
        RoutingRequest request = new RoutingRequest(List.of(A, B, C_AT_200), List.of(f1, v1, v2, v3), List.of());
        ScriptedServer server = new ScriptedServer();
        server.script.add(responses(request, Map.of("F1", F1_LEGIT, "V1", overlapRoute(250, 60), "V2", cleanRoute(250, 140),
                "V3", crossingRoute(250, 200))));
        server.script.add(responses(request, Map.of("F1", F1_LEGIT, "V1", cleanRoute(250, 60), "V2", cleanRoute(250, 140),
                "V3", crossingRoute(250, 200))));

        RoutingResult.Completed completed = completed(new LibavoidEdgeRouter(server, TIMEOUT).route(request));

        assertEquals(List.of("F1", "V1", "V2", "V3"), edgeIds(completed));
        assertInstanceOf(RouteResult.Routed.class, completed.results().get(0));
        assertInstanceOf(RouteResult.Routed.class, completed.results().get(1), "試行 2 の V1");
        assertInstanceOf(RouteResult.Routed.class, completed.results().get(2));
        RouteResult.Failed v3Failed = failed(completed, 3);
        assertEquals("経路が障害物の内部を通る: [C]", v3Failed.reason(), "対象外の辺は公開した試行の結果のまま。診断を付けない");
        assertEquals(2, server.invocations, "Q8 と同じ 2 起動");
    }

    @Test
    void 保護辺が退行した試行は採用せず全員を進めて次の試行を採用する_S3() {
        RouteRequest f1 = auto("F1");
        RouteRequest v1 = via("V1", 250, 60);
        RoutingRequest request = request(PLAIN, f1, v1);
        ScriptedServer server = new ScriptedServer();
        server.script.add(responses(request, Map.of("F1", F1_LEGIT, "V1", overlapRoute(250, 60))));
        server.script.add(responses(request, Map.of("F1", F1_DEGENERATE, "V1", cleanRoute(250, 60))));     // AUTO-1 退行
        server.script.add(responses(request, Map.of("F1", F1_LEGIT, "V1", cleanRoute(250, 60))));

        RoutingResult.Completed completed = completed(new LibavoidEdgeRouter(server, TIMEOUT).route(request));

        assertInstanceOf(RouteResult.Routed.class, completed.results().get(0), "試行 3 の F1");
        assertInstanceOf(RouteResult.Routed.class, completed.results().get(1), "試行 3 の V1");
        assertEquals(3, server.invocations, "S3: 試行 3 を採用");
    }

    @Test
    void 一部だけ改善すれば継続し使い切りで候補なし_最良の試行を公開する_S2() {
        // retryTargets 3 辺。試行 2: 1 辺 clean。試行 3〜4: 2 辺 clean、V3 は不変 → 候補なし (起動 4 回)。試行 3 (clean 2) を公開
        RouteRequest v1 = via("V1", 250, 60);
        RouteRequest v2 = via("V2", 250, 140);
        RouteRequest v3 = via("V3", 250, 200);
        RoutingRequest request = request(PLAIN, v1, v2, v3);
        ScriptedServer server = new ScriptedServer();
        server.script.add(responses(request, Map.of("V1", overlapRoute(250, 60), "V2", overlapRoute(250, 140), "V3", overlapRoute(250, 200))));
        server.script.add(responses(request, Map.of("V1", cleanRoute(250, 60), "V2", overlapRoute(250, 140), "V3", overlapRoute(250, 200))));
        server.script.add(responses(request, Map.of("V1", cleanRoute(250, 60), "V2", cleanRoute(250, 140), "V3", overlapRoute(250, 200))));
        server.script.add(responses(request, Map.of("V1", cleanRoute(250, 60), "V2", cleanRoute(250, 140), "V3", overlapRoute(250, 200))));

        RoutingResult.Completed completed = completed(new LibavoidEdgeRouter(server, TIMEOUT).route(request));

        assertEquals(4, server.invocations, "S2: 起動 4 回で候補なし");
        assertInstanceOf(RouteResult.Routed.class, completed.results().get(0), "試行 3 の V1 と V2 は成功として返る");
        assertInstanceOf(RouteResult.Routed.class, completed.results().get(1));
        RouteResult.Failed v3Failed = failed(completed, 2);
        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, v3Failed.kind());
        assertTrue(v3Failed.reason().startsWith("経路が自己重複する: "), v3Failed.reason());
        assertTrue(v3Failed.reason().contains("逆走 (区間 0 と区間 1、"), v3Failed.reason());
        assertTrue(v3Failed.reason().endsWith(" / 対向ポートの代替候補を 3 回試したが採用に至らなかった (候補なし)"), v3Failed.reason());
        assertFalse(v3Failed.reason().contains("clean だった"), "V3 は clean だった試行がないので (c) は省く: " + v3Failed.reason());
    }

    @Test
    void 代替候補を使い切れば候補なしで試行1を公開する_S4() {
        // n = 1 の 3 代替すべて自己重複 → 起動 4 回で候補なし。試行 1 (clean 0) を公開
        RoutingRequest request = request(PLAIN, via("V1", 250, 60));
        ScriptedServer server = new ScriptedServer();
        server.repeat(responses(request, Map.of("V1", overlapRoute(250, 60))), 10);

        RoutingResult.Completed completed = completed(new LibavoidEdgeRouter(server, TIMEOUT).route(request));

        assertEquals(4, server.invocations);
        RouteResult.Failed v1 = failed(completed, 0);
        assertTrue(v1.reason().contains("逆走 (区間 0 と区間 1、折り返し Point[x=250.0, y=60.0]"), v1.reason());
        assertTrue(v1.reason().contains("長さ 109.0"), v1.reason());
        assertTrue(v1.reason().contains("逆方向の重複 (区間 0 と区間 1、"), v1.reason());
        assertTrue(v1.reason().endsWith(" / 対向ポートの代替候補を 3 回試したが採用に至らなかった (候補なし)"), v1.reason());
    }

    @Test
    void 必須点数が多ければ起動数16で上限到達になる_S5() {
        // n = 3 (63 代替)。すべて自己重複 → 起動 16 回で上限到達
        RouteRequest v1 = via("V1", 250, 60, 300, 60, 350, 60);
        RoutingRequest request = request(PLAIN, v1);
        ScriptedServer server = new ScriptedServer();
        server.repeat(responses(request, Map.of("V1", pts(100, 110, 141, 110, 141, 60, 250, 60, 300, 60, 350, 60, 300, 60,
                300, 50, 390, 50, 390, 110, 400, 110))), 20);

        RoutingResult.Completed completed = completed(new LibavoidEdgeRouter(server, TIMEOUT).route(request));

        assertEquals(16, server.invocations, "起動数の上限 (初回を含む)");
        RouteResult.Failed failed = failed(completed, 0);
        assertTrue(failed.reason().endsWith(" / 対向ポートの代替候補を 15 回試したが採用に至らなかった (上限到達)"), failed.reason());
    }

    @Test
    void pendingと退行の混在ではpendingの辺だけを進める_S6() {
        // 試行 2: V1 clean、V2 自己重複、AUTO-1 退行 → pending の V2 だけ進める。試行 3: 全 clean、退行なし → 採用
        RouteRequest f1 = auto("F1");
        RouteRequest v1 = via("V1", 250, 60);
        RouteRequest v2 = via("V2", 250, 140);
        RoutingRequest request = request(PLAIN, f1, v1, v2);
        ScriptedServer server = new ScriptedServer();
        server.script.add(responses(request, Map.of("F1", F1_LEGIT, "V1", overlapRoute(250, 60), "V2", overlapRoute(250, 140))));
        server.script.add(responses(request, Map.of("F1", F1_DEGENERATE, "V1", cleanRoute(250, 60), "V2", overlapRoute(250, 140))));
        server.script.add(responses(request, Map.of("F1", F1_LEGIT, "V1", cleanRoute(250, 60), "V2", cleanRoute(250, 140))));

        RoutingResult.Completed completed = completed(new LibavoidEdgeRouter(server, TIMEOUT).route(request));

        assertEquals(3, server.invocations, "S6: 試行 3 を採用");
        assertTrue(completed.results().stream().allMatch(r -> r instanceof RouteResult.Routed));
    }

    @Test
    void 再探索対象が自己重複以外の理由で失敗したらその失敗理由を返し自己重複の所見を付けない_R1() {
        // V1・V2・V3 が自己重複。試行 2: V1・V2 clean、V3 は出口規則違反 → V3 だけ進める。試行 3〜5: V3 自己重複 → 候補なし (起動 5 回)。
        // 試行 2 (clean 2) を公開。V3 は「経路が障害物の内部を通る: [C] / … 3 回 … (候補なし)」
        RouteRequest v1 = via("V1", 250, 60);
        RouteRequest v2 = via("V2", 250, 140);
        RouteRequest v3 = via("V3", 250, 200);
        RoutingRequest request = new RoutingRequest(List.of(A, B, C_AT_200), List.of(v1, v2, v3), List.of());
        ScriptedServer server = new ScriptedServer();
        server.script.add(responses(request, Map.of("V1", overlapRoute(250, 60), "V2", overlapRoute(250, 140), "V3", overlapRoute(250, 200))));
        server.script.add(responses(request, Map.of("V1", cleanRoute(250, 60), "V2", cleanRoute(250, 140), "V3", crossingRoute(250, 200))));
        server.repeat(responses(request, Map.of("V1", cleanRoute(250, 60), "V2", cleanRoute(250, 140), "V3", overlapRoute(250, 200))), 5);

        RoutingResult.Completed completed = completed(new LibavoidEdgeRouter(server, TIMEOUT).route(request));

        // 擬似コード (結果書 11 §5.1) に沿うと、n = 1 の V2・V3 は試行 4 で 3 代替を使い切り、試行 5 は起動しない。
        // 結果書 §5.4 の表の「起動 5 回」は試行番号 (打ち切りの k) に対応し、起動数は 4 である (12 の結果書に記録)
        assertEquals(4, server.invocations, "R1: 起動 4 回で候補なし");
        assertInstanceOf(RouteResult.Routed.class, completed.results().get(0));
        assertInstanceOf(RouteResult.Routed.class, completed.results().get(1));
        assertEquals("経路が障害物の内部を通る: [C] / 対向ポートの代替候補を 3 回試したが採用に至らなかった (候補なし)",
                failed(completed, 2).reason());
    }

    @Test
    void 試行回数は辺ごとに数える_R2() {
        // V1 (n = 1) は試行 4 で使い切り、V2 (n = 2) だけ試行 16 まで進む → 上限到達 (起動 16 回)。V1「3 回」、V2「15 回」
        RouteRequest v1 = via("V1", 250, 60);
        RouteRequest v2 = via("V2", 250, 60, 250, 140);
        RoutingRequest request = request(PLAIN, v1, v2);
        List<double[]> overlap2 = pts(100, 110, 141, 110, 141, 60, 250, 60, 141, 60, 141, 110, 141, 140, 250, 140, 141, 140, 141, 110, 400, 110);
        ScriptedServer server = new ScriptedServer();
        server.repeat(responses(request, Map.of("V1", overlapRoute(250, 60), "V2", overlap2)), 20);

        RoutingResult.Completed completed = completed(new LibavoidEdgeRouter(server, TIMEOUT).route(request));

        assertEquals(16, server.invocations);
        assertTrue(failed(completed, 0).reason().endsWith(" / 対向ポートの代替候補を 3 回試したが採用に至らなかった (上限到達)"),
                failed(completed, 0).reason());
        assertTrue(failed(completed, 1).reason().endsWith(" / 対向ポートの代替候補を 15 回試したが採用に至らなかった (上限到達)"),
                failed(completed, 1).reason());
    }

    @Test
    void 初回成功のVIAが再探索中に自己重複を出せば退行として採用しない_R3() {
        // V1・V2 が対象、VIA-3 と AUTO-1 は保護辺。試行 2: V1・V2 clean、V3 自己重複 (退行) → 全員を進める。試行 3 を採用
        RouteRequest f1 = auto("F1");
        RouteRequest v1 = via("V1", 250, 60);
        RouteRequest v2 = via("V2", 250, 140);
        RouteRequest v3 = via("V3", 250, 200);
        RoutingRequest request = request(PLAIN, f1, v1, v2, v3);
        ScriptedServer server = new ScriptedServer();
        server.script.add(responses(request, Map.of("F1", F1_LEGIT, "V1", overlapRoute(250, 60), "V2", overlapRoute(250, 140), "V3", cleanRoute(250, 200))));
        server.script.add(responses(request, Map.of("F1", F1_LEGIT, "V1", cleanRoute(250, 60), "V2", cleanRoute(250, 140), "V3", overlapRoute(250, 200))));
        server.script.add(responses(request, Map.of("F1", F1_LEGIT, "V1", cleanRoute(250, 60), "V2", cleanRoute(250, 140), "V3", cleanRoute(250, 200))));

        RoutingResult.Completed completed = completed(new LibavoidEdgeRouter(server, TIMEOUT).route(request));

        assertEquals(3, server.invocations, "R3: 試行 2 を採用せず試行 3 を採用");
        RouteResult.Routed v3Routed = assertInstanceOf(RouteResult.Routed.class, completed.results().get(3));
        assertEquals(List.of(), v3Routed.warnings(), "V3 の自己重複が Routed として漏れない (試行 3 は clean)");
        assertTrue(completed.results().stream().allMatch(r -> r instanceof RouteResult.Routed));
    }

    @Test
    void cleanだった不採用の試行に退行がなければその根拠を書く_R5() {
        // 試行 2: V1 clean、V2 自己重複 → V2 だけ進める。試行 3〜5: V1 自己重複、V2 clean → V1 だけ進める。V1 は試行 5 で使い切り → 候補なし (起動 5 回)。
        // 試行 2 (clean 1、早い試行) を公開
        RouteRequest v1 = via("V1", 250, 60);
        RouteRequest v2 = via("V2", 250, 140);
        RoutingRequest request = request(PLAIN, v1, v2);
        ScriptedServer server = new ScriptedServer();
        server.script.add(responses(request, Map.of("V1", overlapRoute(250, 60), "V2", overlapRoute(250, 140))));
        server.script.add(responses(request, Map.of("V1", cleanRoute(250, 60), "V2", overlapRoute(250, 140))));
        server.repeat(responses(request, Map.of("V1", overlapRoute(250, 60), "V2", cleanRoute(250, 140))), 10);

        RoutingResult.Completed completed = completed(new LibavoidEdgeRouter(server, TIMEOUT).route(request));

        assertEquals(5, server.invocations, "R5: 起動 5 回で候補なし");
        assertInstanceOf(RouteResult.Routed.class, completed.results().get(0), "試行 2 の V1 は clean");
        RouteResult.Failed v2Failed = failed(completed, 1);
        assertTrue(v2Failed.reason().contains(" / 対向ポートの代替候補を 2 回試したが採用に至らなかった (候補なし)"
                + " / 試行 3 でこの辺は clean だったが採用できなかった (他の再探索対象辺が未解消)"), v2Failed.reason());
        assertFalse(v2Failed.reason().contains("保護辺の退行"), "退行のない試行に「保護辺の退行」と書かない: " + v2Failed.reason());
    }

    @Test
    void 複数のVIAが同時に自己重複を出せば並列に進める_Q4() {
        // E1・E2 が同時失敗。試行 2: 両方重複。試行 3: E2 clean。試行 4: E1 clean → 採用 (4 起動)
        RouteRequest e1 = via("E1", 250, 60);
        RouteRequest e2 = via("E2", 250, 140);
        RoutingRequest request = request(PLAIN, e1, e2);
        ScriptedServer server = new ScriptedServer();
        server.script.add(responses(request, Map.of("E1", overlapRoute(250, 60), "E2", overlapRoute(250, 140))));
        server.script.add(responses(request, Map.of("E1", overlapRoute(250, 60), "E2", overlapRoute(250, 140))));
        server.script.add(responses(request, Map.of("E1", overlapRoute(250, 60), "E2", cleanRoute(250, 140))));
        server.script.add(responses(request, Map.of("E1", cleanRoute(250, 60), "E2", cleanRoute(250, 140))));

        RoutingResult.Completed completed = completed(new LibavoidEdgeRouter(server, TIMEOUT).route(request));

        assertEquals(4, server.invocations, "Q4 と同じ 4 起動");
        assertTrue(completed.results().stream().allMatch(r -> r instanceof RouteResult.Routed));
    }

    @Test
    void cleanなVIAは代替候補を生成せず起動1回で終わる_P08() {
        ScriptedServer server = new ScriptedServer();
        RouteRequest v2 = via("V2", 250, 60);
        server.script.add(responses(request(PLAIN, v2), Map.of("V2", cleanRoute(250, 60))));

        completed(new LibavoidEdgeRouter(server, TIMEOUT).route(request(PLAIN, v2)));

        assertEquals(1, server.invocations);
        assertEquals(List.of("V2#0", "V2#1"), sentEdgeIds(server, 0));
    }

    @Test
    void 試行2以降は最初の代替候補で起動し主軸規則の組は再実行しない_P08() {
        // カーソルが進むたびに仮想要素の向き (ピンの辺) が変わる。試行 1 W>E、試行 2 E>W、試行 3 N>S (n = 1 の列挙順)
        RouteRequest v1 = via("V1", 250, 60);
        RoutingRequest request = request(PLAIN, v1);
        ScriptedServer server = new ScriptedServer();
        server.repeat(responses(request, Map.of("V1", overlapRoute(250, 60))), 10);

        new LibavoidEdgeRouter(server, TIMEOUT).route(request);

        assertEquals(4, server.invocations);
        List<List<String>> portSides = new ArrayList<>();
        List<Rect> bodies = new ArrayList<>();
        for (ElkNode root : server.roots) {
            ElkNode dummy = root.getChildren().get(2);
            bodies.add(new Rect(dummy.getX() - OFFSET, dummy.getY() - OFFSET, dummy.getWidth(), dummy.getHeight()));
            List<String> sides = new ArrayList<>();
            dummy.getPorts().forEach(port -> sides.add(port.getProperty(org.eclipse.elk.core.options.CoreOptions.PORT_SIDE).toString()));
            portSides.add(sides);
        }
        assertEquals(List.of(List.of("WEST", "EAST"), List.of("EAST", "WEST"), List.of("NORTH", "SOUTH"), List.of("SOUTH", "NORTH")),
                portSides, "試行 1 は主軸規則、試行 2〜4 は代替 1〜3。主軸規則の組は再実行しない");
        assertEquals(List.of(new Rect(250, 59.5, 0, 1), new Rect(250, 59.5, 0, 1), new Rect(249.5, 60, 1, 0), new Rect(249.5, 60, 1, 0)),
                bodies, "ピンの向きに応じた退化した線 (A-line)");
    }

    // ---- 12a R1 正の長さの自己重複を含む VIA 辺を成功として公開しない (ADR-0012 決定12・13) ----
    //
    // 試行 1 で自己重複以外の理由で失敗した辺 (excludedEdges) も試行 2 以降には含まれる。後続の試行で端点が揃って
    // 代わりに自己重複が出ると、採用試行でも最良試行でも Routed として公開されていた。

    /** V2 (必須点 (250,160)) の連結経路。区間 0 の末尾 (150,160) → (250,160)、区間 1 の冒頭 (250,160) → (200,160) の長さ 50 の逆走。 */
    private static final List<double[]> V2_REVERSAL_50 = pts(100, 110, 141, 110, 141, 160, 150, 160, 250, 160, 200, 160, 200, 110,
            400, 110);

    /** V2 の試行 1 の連結経路。要求終点 (400,110) に対して (390,110) を返し、区間 1 の両端不一致で辺単位の失敗になる。 */
    private static final List<double[]> V2_ENDPOINT_MISMATCH = pts(100, 110, 141, 110, 141, 160, 150, 160, 250, 160, 200, 160, 200, 110,
            390, 110);

    private static void assertOverlapOnlyFailure(RouteResult.Failed failed, String message) {
        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, failed.kind(), message);
        assertTrue(failed.reason().startsWith("経路が自己重複する: 逆走 (区間 0 と区間 1、折り返し Point[x=250.0, y=160.0]"),
                message + ": " + failed.reason());
        assertTrue(failed.reason().contains("長さ 50.0"), message + ": " + failed.reason());
        assertFalse(failed.reason().contains("対向ポートの代替候補"), "対象外の辺には再探索の回数を付けない: " + failed.reason());
        assertFalse(failed.reason().contains("試行 "), "対象外の辺には不採用の理由も付けない: " + failed.reason());
    }

    @Test
    void 初回に自己重複以外で失敗した辺が再探索で自己重複に変われば採用試行でも失敗として公開する_R1() {
        // V1: 自己重複 → 解消 (retryTarget)。V2: 試行 1 は応答の終点不一致 (対象外)、試行 2 は端点が揃うが長さ 50 の逆走
        RouteRequest v1 = via("V1", 250, 60);
        RouteRequest v2 = via("V2", 250, 160);
        RoutingRequest request = request(PLAIN, v1, v2);
        ScriptedServer server = new ScriptedServer();
        server.script.add(responses(request, Map.of("V1", overlapRoute(250, 60), "V2", V2_ENDPOINT_MISMATCH)));
        server.script.add(responses(request, Map.of("V1", cleanRoute(250, 60), "V2", V2_REVERSAL_50)));

        RoutingResult.Completed completed = completed(new LibavoidEdgeRouter(server, TIMEOUT).route(request));

        assertEquals(2, server.invocations, "試行 2 で V1 が解消 → 採用。V2 の方向候補は進めない");
        assertEquals(List.of("WEST", "EAST"), portSides(server, 1), "V2 の必須点は試行 2 でも主軸規則のまま");
        assertInstanceOf(RouteResult.Routed.class, completed.results().get(0), "V1 は解消して成功");
        assertOverlapOnlyFailure(failed(completed, 1), "V2 は失敗");
    }

    @Test
    void 最良試行を公開するときも対象外の辺に生じた自己重複は失敗にする_R1() {
        // retryTargets は V1・V3。V2 は試行 1 が終点不一致 (対象外)。試行 2 で V1 だけ解消、以降は改善なし →
        // 起動 4 回で候補なし。試行 2 (clean 1) を公開する
        RouteRequest v1 = via("V1", 250, 60);
        RouteRequest v2 = via("V2", 250, 160);
        RouteRequest v3 = via("V3", 250, 200);
        RoutingRequest request = request(PLAIN, v1, v2, v3);
        Map<String, List<double[]>> first = Map.of("V1", overlapRoute(250, 60), "V2", V2_ENDPOINT_MISMATCH,
                "V3", overlapRoute(250, 200));
        Map<String, List<double[]>> later = Map.of("V1", cleanRoute(250, 60), "V2", V2_REVERSAL_50, "V3", overlapRoute(250, 200));
        ScriptedServer server = new ScriptedServer();
        server.script.add(responses(request, first));
        server.script.add(responses(request, later));
        server.repeat(responses(request, later), 3);

        RoutingResult.Completed completed = completed(new LibavoidEdgeRouter(server, TIMEOUT).route(request));

        assertEquals(4, server.invocations, "試行 3〜4 は V3 だけ進め、試行 5 は進められず起動しない (候補なし)");
        assertInstanceOf(RouteResult.Routed.class, completed.results().get(0), "V1 は試行 2 で clean");
        assertOverlapOnlyFailure(failed(completed, 1), "V2 は対象外でも自己重複なら失敗");
        RouteResult.Failed v3Failed = failed(completed, 2);
        assertTrue(v3Failed.reason().contains("逆走 (区間 0 と区間 1、"), v3Failed.reason());
        assertTrue(v3Failed.reason().endsWith(" / 対向ポートの代替候補を 3 回試したが採用に至らなかった (候補なし)"), v3Failed.reason());
    }

    @Test
    void 対象外の辺が公開試行でcleanになれば成功で返す_R1_対照() {
        // 同じ流れで V2 が試行 2 で clean になれば、V2 は警告なしの Routed になる
        RouteRequest v1 = via("V1", 250, 60);
        RouteRequest v2 = via("V2", 250, 160);
        RouteRequest v3 = via("V3", 250, 200);
        RoutingRequest request = request(PLAIN, v1, v2, v3);
        Map<String, List<double[]>> later = Map.of("V1", cleanRoute(250, 60), "V2", cleanRoute(250, 160), "V3", overlapRoute(250, 200));
        ScriptedServer server = new ScriptedServer();
        server.script.add(responses(request, Map.of("V1", overlapRoute(250, 60), "V2", V2_ENDPOINT_MISMATCH,
                "V3", overlapRoute(250, 200))));
        server.script.add(responses(request, later));
        server.repeat(responses(request, later), 3);

        RoutingResult.Completed completed = completed(new LibavoidEdgeRouter(server, TIMEOUT).route(request));

        assertEquals(4, server.invocations, "同じく起動 4 回で候補なし、試行 2 を公開");
        RouteResult.Routed v2Routed = routed(completed, 1);
        assertEquals(Polyline.of(new Point(100, 110), new Point(141, 110), new Point(141, 160), new Point(250, 160),
                new Point(359, 160), new Point(359, 110), new Point(400, 110)), v2Routed.route());
        assertEquals(List.of(), v2Routed.warnings());
        assertInstanceOf(RouteResult.Routed.class, completed.results().get(0));
        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, failed(completed, 2).kind(), "V3 は不変");
    }

    /** {@code trial} 回目の起動で送った仮想要素 (children の最後) のピンの辺。作成順。 */
    private static List<String> portSides(ScriptedServer server, int trial) {
        ElkNode dummy = server.roots.get(trial).getChildren().get(server.roots.get(trial).getChildren().size() - 1);
        List<String> sides = new ArrayList<>();
        dummy.getPorts().forEach(port -> sides.add(port.getProperty(org.eclipse.elk.core.options.CoreOptions.PORT_SIDE).toString()));
        return sides;
    }

    // ---- 12a R4 復元は試行で送った分割辺 (Graph の表) を EdgeId で引く ----

    @Test
    void 復元は試行で送った分割辺を使い主軸と異なる候補でも両端の辺が送信内容と一致する_R4() {
        // 区間の局所検査は座標だけを見るので、経路の成否だけでは方向の取り違えを検出できない。復元が使う分割辺の
        // 両端の Side を送信内容と比べる。V1 の主軸規則は W>E、試行 2 の代替 1 は E>W
        RouteRequest v1 = via("V1", 250, 60);
        RoutingRequest request = request(PLAIN, v1);
        ViaPlan plan = ViaPlan.build(request, List.of(v1));
        Map<EdgeId, List<ThroughDirection>> trial2 = new HashMap<>(plan.axisCandidates());
        trial2.put(v1.edgeId(), List.of(ThroughDirection.EAST_TO_WEST));
        ViaPlan.Graph graph = plan.expand(List.of(v1), trial2);
        ViaPlan.Segment s0 = graph.segment(plan.segmentId(v1.edgeId(), 0));
        ViaPlan.Segment s1 = graph.segment(plan.segmentId(v1.edgeId(), 1));
        assertEquals(Side.EAST, s0.request().target().side(), "送信内容: 区間 0 の終点は EAST ピン");
        assertEquals(Side.WEST, s1.request().source().side(), "送信内容: 区間 1 の始点は WEST ピン");

        // 試行 2 の応答。ピンの向きは座標に影響しないので、点列は主軸規則のときと同じでよい
        List<double[]> joined = cleanRoute(250, 60);
        Map<EdgeId, RoutePair> routes = new HashMap<>();
        routes.put(s0.segmentId(), new RoutePair(polyline(joined.subList(0, 4)), polyline(joined.subList(0, 4))));
        routes.put(s1.segmentId(), new RoutePair(polyline(joined.subList(3, 7)), polyline(joined.subList(3, 7))));
        ScriptedServer server = new ScriptedServer();

        ViaRouting.EdgeOutcome outcome = new ViaRouting(new LibavoidEdgeRouter(server, TIMEOUT), request)
                .restore(v1, plan, graph, routes);

        ViaRouting.EdgeOutcome.Routed restored = assertInstanceOf(ViaRouting.EdgeOutcome.Routed.class, outcome);
        assertTrue(restored.clean(), "復元は送信内容と同じ分割辺で局所検査を通り、連結できる");
        assertEquals(polyline(joined), restored.route());
        assertEquals(0, server.invocations, "復元だけでは起動しない");
    }

    private static Polyline polyline(List<double[]> points) {
        Point[] array = new Point[points.size()];
        for (int i = 0; i < array.length; i++) {
            array[i] = new Point(points.get(i)[0], points.get(i)[1]);
        }
        return Polyline.of(array);
    }

    // ---- P09 初回・再探索時の通信異常、時間切れ、異常終了と事前拒否の併発 ----

    private static ScriptedServer failingAt(int trial, RuntimeException failure) {
        ScriptedServer server = new ScriptedServer();
        while (server.afterRouting.size() <= trial) {
            server.afterRouting.add(null);
        }
        server.afterRouting.set(trial, root -> {
            throw failure;
        });
        return server;
    }

    @Test
    void 再探索中にプロセスが異常終了したら初回の成功を捨てて全体失敗を返す_P09() {
        RouteRequest v1 = via("V1", 250, 60);
        RoutingRequest request = request(PLAIN, v1);
        ScriptedServer server = failingAt(1, new LibavoidServerException("No output from the Libavoid process. stderr: "));
        server.script.add(responses(request, Map.of("V1", overlapRoute(250, 60))));
        server.script.add(Map.of());

        RoutingResult.Failed failed = graphFailure(new LibavoidEdgeRouter(server, TIMEOUT).route(request));

        assertEquals(RoutingFailureKind.ABNORMAL_EXIT, failed.kind(), "期限内の応答なしは異常終了");
        assertEquals(2, server.invocations, "試行 2 で失敗して打ち切り");
    }

    @Test
    void プロセス期限を過ぎれば再探索中もTIMEOUTになる_P09() {
        RouteRequest v1 = via("V1", 250, 60);
        RoutingRequest request = request(PLAIN, v1);
        ScriptedServer server = failingAt(2, new LibavoidServerException("No output from the Libavoid process. stderr: "));
        server.repeat(responses(request, Map.of("V1", overlapRoute(250, 60))), 3);

        RoutingResult.Failed failed = graphFailure(new LibavoidEdgeRouter(server, Duration.ZERO).route(request));

        assertEquals(RoutingFailureKind.TIMEOUT, failed.kind(), "期限 0 なので経過時間が期限以上");
        assertEquals(3, server.invocations);
    }

    @Test
    void 初回の通信異常と事前拒否の併発では全体失敗だけを返す_P09_B10() {
        // V3 は起動前拒否。試行 1 で起動失敗 → 個別結果なし (V3 の拒否も公開結果には現れない)
        RouteRequest v2 = via("V2", 250, 60);
        RouteRequest v3 = via("V3", 250, 110);
        RoutingRequest request = new RoutingRequest(ANNOTATED, List.of(v3, v2), List.of());
        ScriptedServer server = failingAt(0, new LibavoidServerException("Failed to start libavoid server process."));

        RoutingResult.Failed failed = graphFailure(new LibavoidEdgeRouter(server, TIMEOUT).route(request));

        assertEquals(RoutingFailureKind.START_FAILED, failed.kind());
        assertEquals(1, server.invocations);
    }

    @Test
    void 各試行にプロセス期限を設定する_P09() {
        RouteRequest v1 = via("V1", 250, 60);
        RoutingRequest request = request(PLAIN, v1);
        ScriptedServer server = new ScriptedServer();
        server.repeat(responses(request, Map.of("V1", overlapRoute(250, 60))), 10);

        new LibavoidEdgeRouter(server, TIMEOUT).withProcessTimeout(Duration.ofMillis(2500)).route(request);

        for (ElkNode root : server.roots) {
            assertEquals(2500, root.getProperty(org.eclipse.elk.alg.libavoid.options.LibavoidOptions.PROCESS_TIMEOUT));
        }
    }

    // ---- P10 VIA を扱えない EdgeRouter 実装はその辺だけ UNSUPPORTED_CONSTRAINT を返す ----

    @Test
    void VIAを扱わない実装はVIAの辺だけUNSUPPORTED_CONSTRAINTを返す_P10() {
        EdgeRouter autoOnly = request -> {
            List<RouteResult> results = new ArrayList<>();
            for (RouteRequest edge : request.edges()) {
                if (edge.isVia()) {
                    results.add(new RouteResult.Failed(edge.edgeId(), RouteFailureKind.UNSUPPORTED_CONSTRAINT, "未対応"));
                } else {
                    results.add(new RouteResult.Routed(edge.edgeId(), Polyline.of(edge.source().position(), edge.target().position())));
                }
            }
            return new RoutingResult.Completed(results);
        };

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                autoOnly.route(request(PLAIN, via("V2", 250, 60), auto("F1"))));

        assertEquals(List.of("V2", "F1"), edgeIds(completed));
        assertEquals(RouteFailureKind.UNSUPPORTED_CONSTRAINT, failed(completed, 0).kind());
        assertInstanceOf(RouteResult.Routed.class, completed.results().get(1));
    }
}
