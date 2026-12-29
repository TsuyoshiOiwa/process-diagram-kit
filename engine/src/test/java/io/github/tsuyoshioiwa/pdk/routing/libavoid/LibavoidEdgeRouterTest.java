package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.EdgeRouter;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.FixedRoute;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.Obstacle;
import io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFixtures;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingShape;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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

    /** {@code "x,y x,y ..."} の点列を、偽のサーバーが返す経路の形にする。 */
    private static List<double[]> polyline(String points) {
        return java.util.Arrays.stream(points.trim().split("\\s+"))
                .map(token -> token.split(","))
                .map(xy -> new double[] {Double.parseDouble(xy[0]), Double.parseDouble(xy[1])})
                .toList();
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
                RoutingFixtures.controlCase().shapes(), List.of(), List.of());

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
                List.of(RoutingFixtures.NODE_A, RoutingFixtures.NODE_B),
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
                List.of(RoutingFixtures.NODE_A, RoutingFixtures.NODE_B, RoutingFixtures.LABEL),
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

    // ---- 本体と余白の分離 (ADR-0006 決定2)。検証は要求された余白 (forbidden() = 本体 + 余白) で行い、接続点は本体の辺で判定する ----

    /** 余白 4 の A。禁止領域は [-4, 76, 108, 68] (右端 104)。 */
    private static final Node NODE_A_MARGIN_4 = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 4);
    /** 余白 4 の B。禁止領域は [396, 76, 108, 68] (左端 396)。 */
    private static final Node NODE_B_MARGIN_4 = new Node(new NodeId("B"), new Rect(400, 80, 100, 60), 4);

    @Test
    void ラベルの余白の帯だけを通る経路も侵入として検出する() {
        // y = 92 はラベルの本体 [190, 94, 120, 32] の外側だが、余白 4 を含む禁止領域 [186, 90, 128, 40] の内側
        FakeServer server = new FakeServer();
        server.routes.put("F1", List.of(new double[] {100, 110}, new double[] {143, 110}, new double[] {143, 92},
                new double[] {357, 92}, new double[] {357, 110}, new double[] {400, 110}));

        RouteResult.Failed f1 = edgeFailure(new LibavoidEdgeRouter(server, Duration.ofSeconds(1))
                .route(RoutingFixtures.labelCase()));

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f1.kind());
        assertEquals("経路が障害物の内部を通る: [GTW-001002.label]", f1.reason());
    }

    @Test
    void 余白4のノードの本体上の接続点は受理され始点と終点が接続点に一致する() {
        // 変更前は余白を加えた矩形の辺と比べていたので、本体の辺上の正しい接続点が配線前に弾かれていた (06 A-01、A-02)。
        // 始点側 (A) と終点側 (B) の両方で確かめる。余白 4 のノードの本体から出る最初の区間と本体に入る最後の区間は
        // 出口規則で許容されるので、直線はそのまま成功する。
        FakeServer server = new FakeServer();
        server.routes.put("F1", straight(100, 110, 400, 110));
        RoutingRequest request = new RoutingRequest(List.of(NODE_A_MARGIN_4, NODE_B_MARGIN_4),
                List.of(RoutingFixtures.EDGE_F1), List.of());

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request));

        RouteResult.Routed f1 = assertInstanceOf(RouteResult.Routed.class, completed.results().get(0),
                () -> "余白 4 のノードの本体上の接続点は受理される: " + completed.results().get(0));
        assertEquals(new Point(100, 110), f1.route().start(), "始点は A の本体の EAST 辺上の接続点");
        assertEquals(new Point(400, 110), f1.route().end(), "終点は B の本体の WEST 辺上の接続点");
        assertEquals(Polyline.of(new Point(100, 110), new Point(400, 110)), f1.route());
        assertEquals(1, server.invocations, "配線対象として外部プロセスを起動する");
        // グラフに渡るノードのポートは本体の辺上 (A は x = 100、B は x = 0)。余白の外周ではない
        ElkNode a = server.roots.get(0).getChildren().get(0);
        ElkNode b = server.roots.get(0).getChildren().get(1);
        assertEquals(100, a.getPorts().get(0).getX(), "A の右端は本体で x = 100");
        assertEquals(0, b.getPorts().get(0).getX(), "B の左端は本体で x = 0");
    }

    // ---- 出口規則と接続方向 (ADR-0006 決定4)。判定は RouteConstraints、理由の文言は RouteValidator ----

    /** A の右端と B の左端にぴったり沿って走る経路 (06 HUGGING)。EAST を指定したのに NORTH へ出る。 */
    private static final List<double[]> HUGGING = List.of(new double[] {100, 110}, new double[] {100, 84},
            new double[] {400, 84}, new double[] {400, 110});
    /** 05 のラベルありケースで実プロセスが返した経路 (06 LEGIT)。 */
    private static final List<double[]> LEGIT = List.of(new double[] {100, 110}, new double[] {143, 110},
            new double[] {143, 86}, new double[] {357, 86}, new double[] {357, 110}, new double[] {400, 110});
    private static final String SOURCE_DIRECTION = "接続元 A の EAST 辺から出ていない (最初の区間の向き: NORTH)";
    private static final String TARGET_DIRECTION = "接続先 B の WEST 辺から入っていない (最後の区間の向き: SOUTH)";

    @Test
    void 余白4のノードから正しく出て正しく入る迂回経路は誤検出しない() {
        // 余白込み矩形をそのまま検証に使うと LEGIT も [A, B] になった (06 A-06)
        FakeServer server = new FakeServer();
        server.routes.put("F1", LEGIT);
        RoutingRequest request = new RoutingRequest(List.of(NODE_A_MARGIN_4, NODE_B_MARGIN_4, RoutingFixtures.LABEL),
                List.of(RoutingFixtures.EDGE_F1), List.of());

        RouteResult.Routed f1 = routed(new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request));

        assertEquals(LEGIT.size(), f1.route().points().size(), "点列は削除・並べ替えしない");
    }

    @Test
    void 余白4で帯の中で折れる経路はAの侵入として拒否する() {
        FakeServer server = new FakeServer();
        // (100,110) → (102,110) → (102,150)。帯 (100 < x < 104) の中で SOUTH へ折れる (06 B-01 の 3 番)
        server.routes.put("F1", List.of(new double[] {100, 110}, new double[] {102, 110}, new double[] {102, 150},
                new double[] {350, 150}, new double[] {350, 110}, new double[] {400, 110}));
        RoutingRequest request = new RoutingRequest(List.of(NODE_A_MARGIN_4, NODE_B_MARGIN_4),
                List.of(RoutingFixtures.EDGE_F1), List.of());

        RouteResult.Failed f1 = edgeFailure(new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request));

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f1.kind());
        assertEquals("経路が障害物の内部を通る: [A]", f1.reason());
    }

    @Test
    void 余白0でも境界に沿って走る経路は両端の向き違反で検出する() {
        // 余白 0 では本体の内部を通らないので、従来は検出できなかった (06 A-05)
        FakeServer server = new FakeServer();
        server.routes.put("F1", HUGGING);

        RouteResult.Failed f1 = edgeFailure(new LibavoidEdgeRouter(server, Duration.ofSeconds(1))
                .route(RoutingFixtures.controlCase()));

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f1.kind());
        assertEquals(SOURCE_DIRECTION + " / " + TARGET_DIRECTION, f1.reason());
    }

    @Test
    void 余白4で境界に沿って走る経路は両端の向き違反とA_Bの侵入になる() {
        FakeServer server = new FakeServer();
        server.routes.put("F1", HUGGING);
        RoutingRequest request = new RoutingRequest(List.of(NODE_A_MARGIN_4, NODE_B_MARGIN_4),
                List.of(RoutingFixtures.EDGE_F1), List.of());

        RouteResult.Failed f1 = edgeFailure(new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request));

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f1.kind());
        assertEquals(SOURCE_DIRECTION + " / " + TARGET_DIRECTION + " / 経路が障害物の内部を通る: [A, B]", f1.reason());
    }

    @Test
    void 第三者の辺が帯を横切るとその図形だけを理由に出す() {
        // D [82, 0, 40, 40] の SOUTH (102, 40) から E [82, 180, 40, 40] の NORTH (102, 180) への直線。
        // x = 102 は A (余白 4) の右の帯を縦断する。A はこの辺の接続ノードではないので出口規則の許容はない (06 A-09)
        FakeServer server = new FakeServer();
        server.routes.put("F2", straight(102, 40, 102, 180));
        Node d = new Node(new NodeId("D"), new Rect(82, 0, 40, 40), 0);
        Node e = new Node(new NodeId("E"), new Rect(82, 180, 40, 40), 0);
        RouteRequest f2 = new RouteRequest(RoutingFixtures.F2,
                new Endpoint(new NodeId("D"), new Point(102, 40), Side.SOUTH),
                new Endpoint(new NodeId("E"), new Point(102, 180), Side.NORTH));
        RoutingRequest request = new RoutingRequest(List.of(NODE_A_MARGIN_4, d, e), List.of(f2), List.of());

        RouteResult.Failed failed = edgeFailure(new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request));

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, failed.kind());
        assertEquals("経路が障害物の内部を通る: [A]", failed.reason());
    }

    @Test
    void 第三者の辺が帯に触れないなら余白4の図形は理由に出ない() {
        // x = 104 は A の余白込みの禁止領域 [-4, 76, 108, 68] の右端と一致。触れるだけなので侵入にしない
        FakeServer server = new FakeServer();
        server.routes.put("F2", straight(104, 40, 104, 180));
        Node d = new Node(new NodeId("D"), new Rect(84, 0, 40, 40), 0);
        Node e = new Node(new NodeId("E"), new Rect(84, 180, 40, 40), 0);
        RouteRequest f2 = new RouteRequest(RoutingFixtures.F2,
                new Endpoint(new NodeId("D"), new Point(104, 40), Side.SOUTH),
                new Endpoint(new NodeId("E"), new Point(104, 180), Side.NORTH));
        RoutingRequest request = new RoutingRequest(List.of(NODE_A_MARGIN_4, d, e), List.of(f2), List.of());

        RouteResult.Routed routed = routed(new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request));

        assertEquals(Polyline.of(new Point(104, 40), new Point(104, 180)), routed.route());
    }

    @Test
    void 経路探索に失敗した退化した直線は端点不一致と侵入を理由に返す() {
        // 始点・終点が図形の中心にずれた直線 (50,110)→(450,110)。余白 4 の A・B。向きは合っているので向き違反にはしない
        FakeServer server = new FakeServer();
        server.routes.put("F1", straight(50, 110, 450, 110));
        RoutingRequest request = new RoutingRequest(List.of(NODE_A_MARGIN_4, NODE_B_MARGIN_4),
                List.of(RoutingFixtures.EDGE_F1), List.of());

        RouteResult.Failed f1 = edgeFailure(new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request));

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f1.kind());
        assertEquals("始点 Point[x=50.0, y=110.0] が接続元 Point[x=100.0, y=110.0] に一致しない"
                + " / 終点 Point[x=450.0, y=110.0] が接続先 Point[x=400.0, y=110.0] に一致しない"
                + " / 経路が障害物の内部を通る: [A, B]", f1.reason());
    }

    // ---- 有効な区間がない経路 (07a-1)。全区間の始点と終点が一致する応答は、端点が接続点に一致していても受け入れない ----

    private static final String NO_EFFECTIVE_SEGMENT = "経路に長さ 0 でない区間がない (接続方向を確認できない)";

    /** A の EAST (100, 110) から同じポートに戻る自己ループ F1。 */
    private static final RouteRequest SELF_LOOP = new RouteRequest(RoutingFixtures.F1, RoutingFixtures.PORT_A,
            RoutingFixtures.PORT_A);

    @Test
    void 同じポートに戻る自己ループの長さ0の応答はUNSATISFIABLE_CONSTRAINT() {
        // 始点・終点は接続点に一致するので、端点の一致だけでは弾けない (07 の実装では Routed として返っていた)
        FakeServer server = new FakeServer();
        server.routes.put("F1", straight(100, 110, 100, 110));
        RoutingRequest request = new RoutingRequest(List.of(RoutingFixtures.NODE_A), List.of(SELF_LOOP), List.of());

        RouteResult.Failed f1 = edgeFailure(new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request));

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f1.kind());
        assertEquals(NO_EFFECTIVE_SEGMENT, f1.reason());
        assertEquals(1, server.invocations, "辺単位の失敗なのでグラフ全体の失敗にはしない");
    }

    @Test
    void 余白4のノードに戻る自己ループの長さ0の応答も同じ理由で弾く() {
        // 接続点 (100, 110) は余白の帯 (100 < x < 104) の中だが、侵入 ID は作らない
        FakeServer server = new FakeServer();
        server.routes.put("F1", straight(100, 110, 100, 110));
        RoutingRequest request = new RoutingRequest(List.of(NODE_A_MARGIN_4), List.of(SELF_LOOP), List.of());

        RouteResult.Failed f1 = edgeFailure(new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request));

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f1.kind());
        assertEquals(NO_EFFECTIVE_SEGMENT, f1.reason());
    }

    @Test
    void 端点補正で全点が一致する応答も長さ0として弾く() {
        // A の右端は 100.1。応答の両端は許容誤差 (1e-6) 内で接続点からずれており、補正すると全点が (100.1, 30) に一致する
        FakeServer server = new FakeServer();
        server.routes.put("F1", straight(100.1000004, 30, 100.0999996, 30));
        RouteRequest loop = new RouteRequest(RoutingFixtures.F1, FRACTIONAL_A_EAST, FRACTIONAL_A_EAST);
        RoutingRequest request = new RoutingRequest(List.of(FRACTIONAL_A), List.of(loop), List.of());

        RouteResult.Failed f1 = edgeFailure(new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request));

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f1.kind());
        assertEquals(NO_EFFECTIVE_SEGMENT, f1.reason());
    }

    @Test
    void 別ノードへの辺の長さ0の応答は終点不一致に続けて長さ0を理由に返す() {
        FakeServer server = new FakeServer();
        server.routes.put("F1", straight(100, 110, 100, 110));

        RouteResult.Failed f1 = edgeFailure(new LibavoidEdgeRouter(server, Duration.ofSeconds(1))
                .route(RoutingFixtures.controlCase()));

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f1.kind());
        assertEquals("終点 Point[x=100.0, y=110.0] が接続先 Point[x=400.0, y=110.0] に一致しない / "
                + NO_EFFECTIVE_SEGMENT, f1.reason());
    }

    // ---- 同じノードの両端での折り返し (07a-2)。不正 2 系統と正常辺を混在させ、辺ごとの種別・理由・順序を固定する ----

    @Test
    void 自己ループの帯の中での折り返しと長さ0の応答だけを辺単位で弾き正常な辺は点列を保って返す() {
        // A (余白 4、禁止領域の右端 104) の EAST (100, 110) から出る 4 辺を 1 回の呼び出しで配線する。
        // F1 は B (余白 4) への直線 (先頭・途中・末尾に重複点)、F2 は境界 (104) で折り返す自己ループ、
        // F3 は帯の中 (102) で折り返す自己ループ、F4 は長さ 0 の自己ループ。F2〜F4 は同じポートを共有する。
        FakeServer server = new FakeServer();
        server.routes.put("F1", polyline("100,110 100,110 150,110 150,110 400,110 400,110"));
        server.routes.put("F2", polyline("100,110 104,110 100,110"));
        server.routes.put("F3", polyline("100,110 102,110 100,110"));
        server.routes.put("F4", polyline("100,110 100,110"));
        RouteRequest loop = new RouteRequest(RoutingFixtures.F2, RoutingFixtures.PORT_A, RoutingFixtures.PORT_A);
        RouteRequest fold = new RouteRequest(RoutingFixtures.F3, RoutingFixtures.PORT_A, RoutingFixtures.PORT_A);
        RouteRequest degenerate = new RouteRequest(new EdgeId("F4"), RoutingFixtures.PORT_A, RoutingFixtures.PORT_A);
        RoutingRequest request = new RoutingRequest(List.of(NODE_A_MARGIN_4, NODE_B_MARGIN_4),
                List.of(RoutingFixtures.EDGE_F1, loop, fold, degenerate), List.of());

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request));

        assertEquals(List.of(RoutingFixtures.F1, RoutingFixtures.F2, RoutingFixtures.F3, new EdgeId("F4")),
                completed.results().stream().map(RouteResult::edgeId).toList(), "結果は入力の辺の順序");
        // F1: 重複点を削除・並べ替えせずそのまま返す
        RouteResult.Routed f1 = assertInstanceOf(RouteResult.Routed.class, completed.results().get(0),
                () -> "F1 " + completed.results().get(0));
        assertEquals(Polyline.of(new Point(100, 110), new Point(100, 110), new Point(150, 110), new Point(150, 110),
                new Point(400, 110), new Point(400, 110)), f1.route(), "点列は短縮しない");
        // F2: 境界に達してからの折り返しは正当
        RouteResult.Routed f2 = assertInstanceOf(RouteResult.Routed.class, completed.results().get(1),
                () -> "F2 " + completed.results().get(1));
        assertEquals(Polyline.of(new Point(100, 110), new Point(104, 110), new Point(100, 110)), f2.route());
        // F3: 帯の中での折り返し
        RouteResult.Failed f3 = assertInstanceOf(RouteResult.Failed.class, completed.results().get(2));
        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f3.kind());
        assertEquals("経路が障害物の内部を通る: [A]", f3.reason());
        // F4: 有効な区間がない
        RouteResult.Failed f4 = assertInstanceOf(RouteResult.Failed.class, completed.results().get(3));
        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f4.kind());
        assertEquals(NO_EFFECTIVE_SEGMENT, f4.reason());
        assertEquals(1, server.invocations, "辺単位の失敗は他の辺の配線を妨げない");
    }

    // ---- 経路の検証で線分を作るのは経路ごとに 1 回 
    // ---- 検証は全障害物で同じ線分リストを使い回すので、検出・ID の並び・重複なし・境界接触の結果が変わらないことを固定する ----

    /** A の EAST から B の WEST へ、上に迂回する F1 の応答。(100,110) → (160,110) → (160,60) → (340,60) → (340,110) → (400,110)。 */
    private static final Polyline DETOUR_ROUTE = Polyline.of(new Point(100, 110), new Point(160, 110),
            new Point(160, 60), new Point(340, 60), new Point(340, 110), new Point(400, 110));
    /** [330, 90, 20, 10]。後半の縦線 (340,60)→(340,110) が内部を通る。 */
    private static final Obstacle LATE = new Obstacle("late", new Rect(330, 90, 20, 10), 0);
    /** [210, 40, 20, 20]。水平線 (160,60)→(340,60) が下辺 (y = 60) に触れるだけ。 */
    private static final Obstacle TOUCH = new Obstacle("touch", new Rect(210, 40, 20, 20), 0);
    /** [150, 100, 20, 20]。最初の 2 線分 (100,110)→(160,110) と (160,110)→(160,60) が同じ矩形の内部を通る。 */
    private static final Obstacle CORNER = new Obstacle("corner", new Rect(150, 100, 20, 20), 0);

    /** F1 を {@link #DETOUR_ROUTE} で応答する偽のサーバー。 */
    private static FakeServer detourServer() {
        FakeServer server = new FakeServer();
        server.routes.put("F1", DETOUR_ROUTE.points().stream().map(p -> new double[] {p.x(), p.y()}).toList());
        return server;
    }

    /** ノード A・B の後ろに追加の障害物をこの順で並べた、F1 (A の EAST → B の WEST) の要求。 */
    private static RoutingRequest detourRequest(Obstacle... extraObstacles) {
        List<RoutingShape> shapes = new ArrayList<>(List.of(RoutingFixtures.NODE_A, RoutingFixtures.NODE_B));
        shapes.addAll(List.of(extraObstacles));
        return new RoutingRequest(shapes, List.of(RoutingFixtures.EDGE_F1), List.of());
    }

    @Test
    void 複数の障害物を検出したら入力順で各IDを1回だけ理由に並べる() {
        // 障害物は A、B、late、touch、corner の順。経路上に現れる順 (corner は最初の 2 線分、late は 4 番目の線分)
        // とは逆にして、線分を外側にしたループへ入れ替わると並びが変わるようにする。
        RouteResult.Failed f1 = edgeFailure(new LibavoidEdgeRouter(detourServer(), Duration.ofSeconds(1))
                .route(detourRequest(LATE, TOUCH, CORNER)));

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f1.kind());
        // 2 線分が通る corner も 1 回だけ。下辺に触れるだけの touch と、始点・終点が載る A・B は入らない。
        assertEquals("経路が障害物の内部を通る: [late, corner]", f1.reason());
    }

    @Test
    void 侵入したIDの並びは経路上の順序ではなく障害物の入力順に従う() {
        RouteResult.Failed f1 = edgeFailure(new LibavoidEdgeRouter(detourServer(), Duration.ofSeconds(1))
                .route(detourRequest(CORNER, TOUCH, LATE)));

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f1.kind());
        assertEquals("経路が障害物の内部を通る: [corner, late]", f1.reason());
    }

    @Test
    void 境界に触れる障害物だけなら同じ経路を成功としてそのまま返す() {
        // late と corner を除く。線分を障害物間で使い回しても、触れるだけの接触は侵入にならない。
        RouteResult.Routed f1 = routed(new LibavoidEdgeRouter(detourServer(), Duration.ofSeconds(1))
                .route(detourRequest(TOUCH)));

        assertEquals(DETOUR_ROUTE, f1.route(), "点列は変わらない");
    }

    // ---- ELK への変換と探索用バッファ (ADR-0006 決定6)。libavoid には本体を渡し、余白は shapeBufferDistance で表す ----

    /** 離れた場所にある余白 20 の禁止領域 [600, 0, 40, 40]。 */
    private static final Obstacle FAR_MARGIN_20 = new Obstacle("far", new Rect(600, 0, 40, 40), 20);

    @Test
    void 探索用バッファには接続可ノードの最大余白に0_5を加えた値を明示する() {
        // 余白 0 なら 0.5 (ELK の既定値 4 には依存しない。0 は server が異常終了するので渡さない)
        assertEquals(0.5, bufferOf(RoutingFixtures.labelCase()));
        // 余白 4 なら 4.5
        assertEquals(4.5, bufferOf(new RoutingRequest(List.of(NODE_A_MARGIN_4, NODE_B_MARGIN_4),
                List.of(RoutingFixtures.EDGE_F1), List.of())));
        // 余白 20 のラベルを追加しても、バッファは接続可ノードの最大余白で決まるので 4.5 のまま
        assertEquals(4.5, bufferOf(new RoutingRequest(List.of(NODE_A_MARGIN_4, NODE_B_MARGIN_4, FAR_MARGIN_20),
                List.of(RoutingFixtures.EDGE_F1), List.of())));
        // 余白 2 と 4 のノードが混ざれば最大値
        Node margin2 = new Node(new NodeId("C"), new Rect(400, 300, 100, 60), 2);
        assertEquals(4.5, bufferOf(new RoutingRequest(List.of(margin2, NODE_A_MARGIN_4, NODE_B_MARGIN_4),
                List.of(RoutingFixtures.EDGE_F1), List.of())));
        assertEquals(2.5, bufferOf(new RoutingRequest(List.of(margin2, RoutingFixtures.NODE_B),
                List.of(new RouteRequest(RoutingFixtures.F1, RoutingFixtures.PORT_C_NORTH, RoutingFixtures.PORT_B)),
                List.of())), "最大が 2 なら 2.5 (経路の内容は問わない。バッファの設定値だけを見る)");
    }

    @Test
    void 接続可ノードは余白を加えず本体をlibavoidに渡す() {
        FakeServer server = new FakeServer();
        server.routes.put("F1", straight(100, 110, 400, 110));
        RoutingRequest request = new RoutingRequest(List.of(NODE_A_MARGIN_4, NODE_B_MARGIN_4, FAR_MARGIN_20),
                List.of(RoutingFixtures.EDGE_F1), List.of());

        new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request);

        List<ElkNode> children = server.roots.get(0).getChildren();
        // A は余白込みの [-4, 76, 108, 68] ではなく本体 [0, 80, 100, 60]
        assertEquals(0 + OFFSET, children.get(0).getX());
        assertEquals(80 + OFFSET, children.get(0).getY());
        assertEquals(100, children.get(0).getWidth());
        assertEquals(60, children.get(0).getHeight());
        // 離れた禁止領域は「余白 20 + G 0.5 − バッファ 4.5」= 16 だけ事前拡張 (600 − 16 = 584、40 + 32 = 72)
        assertEquals(584 + OFFSET, children.get(2).getX());
        assertEquals(72, children.get(2).getWidth());
    }

    @Test
    void 余白込み矩形を渡したときのように端点がずれた応答は受け入れない() {
        // 余白込み矩形を libavoid に渡すと、始点は (100,110) から (104,110) へ、終点は (400,110) から (396,110) へ動いた
        // (06 A-08)。アダプターは本体を渡すので、このような応答は検証を素通りせず端点不一致として失敗する
        FakeServer server = new FakeServer();
        server.routes.put("F1", straight(104, 110, 396, 110));
        RoutingRequest request = new RoutingRequest(List.of(NODE_A_MARGIN_4, NODE_B_MARGIN_4),
                List.of(RoutingFixtures.EDGE_F1), List.of());

        RouteResult.Failed f1 = edgeFailure(new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request));

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f1.kind());
        assertTrue(f1.reason().contains("始点 Point[x=104.0, y=110.0]"), f1.reason());
        assertTrue(f1.reason().contains("終点 Point[x=396.0, y=110.0]"), f1.reason());
    }

    /** F1 を配線したときに ELK のルートへ指定した探索用バッファ。 */
    private static double bufferOf(RoutingRequest request) {
        FakeServer server = new FakeServer();
        server.routes.put("F1", LEGIT);
        new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request);
        Double buffer = server.roots.get(0).getProperty(LibavoidOptions.SHAPE_BUFFER_DISTANCE);
        assertNotNull(buffer, "shapeBufferDistance を明示する");
        return buffer;
    }

    // ---- 小数座標の復元誤差。座標系を平行移動して戻すと、端点の小数座標に丸め誤差が生じる ----

    /** A: [0, 0, 100.1, 60]。右端が小数で、平行移動から戻すと丸め誤差が生じる。 */
    private static final Node FRACTIONAL_A = new Node(new NodeId("A"), new Rect(0, 0, 100.1, 60), 0);
    /** B: [400, 0, 100, 60]。 */
    private static final Node FRACTIONAL_B = new Node(new NodeId("B"), new Rect(400, 0, 100, 60), 0);
    /** A の EAST (100.1, 30)。 */
    private static final Endpoint FRACTIONAL_A_EAST = new Endpoint(new NodeId("A"), new Point(100.1, 30), Side.EAST);
    /** B の WEST (400, 30)。 */
    private static final Endpoint FRACTIONAL_B_WEST = new Endpoint(new NodeId("B"), new Point(400, 30), Side.WEST);

    /** A の EAST から B の WEST への辺 1 本。 */
    private static RoutingRequest fractionalCase() {
        return new RoutingRequest(List.of(FRACTIONAL_A, FRACTIONAL_B),
                List.of(new RouteRequest(RoutingFixtures.F1, FRACTIONAL_A_EAST, FRACTIONAL_B_WEST)), List.of());
    }

    /** 結果が Completed なら、最初の辺の結果を返す。 */
    private static RouteResult firstResult(RoutingResult result) {
        return assertInstanceOf(RoutingResult.Completed.class, result, () -> "配線が完了しなかった: " + result)
                .results().get(0);
    }

    /** 最初の辺が配線されていればその経路を返す。 */
    private static RouteResult.Routed routed(RoutingResult result) {
        RouteResult first = firstResult(result);
        return assertInstanceOf(RouteResult.Routed.class, first, () -> "経路が得られなかった: " + first);
    }

    /** 最初の辺が辺単位の失敗ならそれを返す。 */
    private static RouteResult.Failed edgeFailure(RoutingResult result) {
        RouteResult first = firstResult(result);
        return assertInstanceOf(RouteResult.Failed.class, first, () -> "辺単位の失敗ではなかった: " + first);
    }

    @Test
    void 復元した始点の小数誤差は接続点に合わせて直線を受け入れる() {
        FakeServer server = new FakeServer();
        // 平行移動後の座標系で (1100.1, 1030) → (1400, 1030)。戻すと始点 X は 100.1 + 1000 - 1000 =
        // 100.09999999999991 となり、A の右端 (100.1) より内側に落ちる。
        server.routes.put("F1", straight(100.1, 30, 400, 30));

        RouteResult.Routed f1 = routed(new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(fractionalCase()));

        assertEquals(new Point(100.1, 30), f1.route().start(), "始点は要求の Point に一致");
        assertEquals(new Point(400, 30), f1.route().end(), "終点は要求の Point に一致");
        assertEquals(Polyline.of(new Point(100.1, 30), new Point(400, 30)), f1.route());
    }

    @Test
    void 逆向きの辺では終点側の小数誤差を補正する() {
        FakeServer server = new FakeServer();
        // B の WEST (400, 30) から A の EAST (100.1, 30) へ。誤差が生じるのは終点。
        RouteRequest reverse = new RouteRequest(RoutingFixtures.F1, FRACTIONAL_B_WEST, FRACTIONAL_A_EAST);
        RoutingRequest request = new RoutingRequest(List.of(FRACTIONAL_A, FRACTIONAL_B), List.of(reverse), List.of());
        server.routes.put("F1", straight(400, 30, 100.1, 30));

        RouteResult.Routed f1 = routed(new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request));

        assertEquals(new Point(400, 30), f1.route().start());
        assertEquals(new Point(100.1, 30), f1.route().end(), "終点は要求の Point に一致");
    }

    @Test
    void Y軸方向の小数座標でも始点を補正する() {
        // T: [0, 0, 100, 100.1] の下端が小数。U: [0, 400, 100, 100]。
        Node top = new Node(new NodeId("T"), new Rect(0, 0, 100, 100.1), 0);
        Node bottom = new Node(new NodeId("U"), new Rect(0, 400, 100, 100), 0);
        RouteRequest edge = new RouteRequest(RoutingFixtures.F1,
                new Endpoint(new NodeId("T"), new Point(50, 100.1), Side.SOUTH),
                new Endpoint(new NodeId("U"), new Point(50, 400), Side.NORTH));
        FakeServer server = new FakeServer();
        // 平行移動後は (1050, 1100.1) → (1050, 1400)。戻すと始点 Y は 100.09999999999991。
        server.routes.put("F1", straight(50, 100.1, 50, 400));

        RouteResult.Routed f1 = routed(new LibavoidEdgeRouter(server, Duration.ofSeconds(1))
                .route(new RoutingRequest(List.of(top, bottom), List.of(edge), List.of())));

        assertEquals(new Point(50, 100.1), f1.route().start(), "始点は要求の Point に一致");
        assertEquals(new Point(50, 400), f1.route().end());
    }

    @Test
    void 許容差を超えて外へずれた始点は補正せず端点不一致で失敗する() {
        FakeServer server = new FakeServer();
        // 始点だけを外側へ 0.00001px ずらす。直交は保たれ、A の内部も通らない。
        server.routes.put("F1", straight(100.10001, 30, 400, 30));

        RouteResult.Failed f1 = edgeFailure(
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(fractionalCase()));

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f1.kind());
        assertTrue(f1.reason().contains("始点"), f1.reason());
        assertFalse(f1.reason().contains("障害物"), "失敗の原因は端点不一致だけ: " + f1.reason());
    }

    @Test
    void 補正後も途中の障害物への内部侵入は検出する() {
        FakeServer server = new FakeServer();
        server.routes.put("F1", straight(100.1, 30, 400, 30));
        // 直線 (y = 30) が途中で横切る障害物 [200, 20, 20, 20]。
        Obstacle middle = new Obstacle("mid", new Rect(200, 20, 20, 20), 0);
        RoutingRequest request = new RoutingRequest(List.of(FRACTIONAL_A, FRACTIONAL_B, middle),
                fractionalCase().edges(), List.of());

        RouteResult.Failed f1 = edgeFailure(new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request));

        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, f1.kind());
        assertTrue(f1.reason().contains("mid"), f1.reason());
        assertFalse(f1.reason().contains("A"), "補正した始点は A の境界上で、A の内部は通らない: " + f1.reason());
    }

    @Test
    void 補正で元の非直交応答を隠さない() {
        FakeServer server = new FakeServer();
        // 両端は許容誤差 (1e-6) 内で接続点に一致するが、線分は Y 方向へ 0.0000016px 傾いている。
        // 端点だけ合わせれば直交に見えるので、補正の前に元の応答を検査する。
        server.routes.put("F1", straight(100.1, 30.0000008, 400, 29.9999992));

        RoutingResult result = new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(fractionalCase());

        RoutingResult.Failed failed = assertInstanceOf(RoutingResult.Failed.class, result,
                () -> "グラフ全体の失敗ではなかった: " + result);
        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, failed.kind());
    }

    @Test
    void 補正後に水平垂直でなくなる点列は成功として返さない() {
        // 要求された終点は始点から Y 方向へ 0.0000022px ずれており、直交判定の許容誤差 (1e-6) を超える。
        Endpoint tiltedTarget = new Endpoint(new NodeId("B"), new Point(400, 30.0000022), Side.WEST);
        RoutingRequest request = new RoutingRequest(List.of(FRACTIONAL_A, FRACTIONAL_B),
                List.of(new RouteRequest(RoutingFixtures.F1, FRACTIONAL_A_EAST, tiltedTarget)), List.of());
        FakeServer server = new FakeServer();
        // 応答は両端とも許容誤差内にあり、線分は水平 (ずれ 0.0000006px)。
        // 端点を要求の座標に合わせると直交しなくなるので、成功として返さない。
        server.routes.put("F1", straight(100.1, 30.0000008, 400, 30.0000014));

        RoutingResult result = new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request);

        RoutingResult.Failed failed = assertInstanceOf(RoutingResult.Failed.class, result,
                () -> "グラフ全体の失敗ではなかった: " + result);
        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, failed.kind());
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
        RoutingRequest request = new RoutingRequest(RoutingFixtures.controlCase().shapes(),
                List.of(RoutingFixtures.EDGE_F3_UNKNOWN_NODE), List.of());

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request));

        RouteResult.Failed f3 = assertInstanceOf(RouteResult.Failed.class, completed.results().get(0));
        assertEquals(RouteFailureKind.INVALID_ENDPOINT, f3.kind());
        assertTrue(f3.reason().contains("Z"), f3.reason());
        assertEquals(0, server.invocations, "配線する辺がなければ起動しない");
    }

    // ---- 接続できない要素 (ラベル) を接続先にした場合。種類は型 (Node / Obstacle) で区別し、理由で区別して返す ----

    @Test
    void ラベルを接続先にするとINVALID_ENDPOINTで理由に要素IDを出す() {
        // 変更前はラベルの ID が文字列として一致すれば受理され、ラベルの WEST 辺に配線されていた (06 A-03)。
        FakeServer server = new FakeServer();
        server.routes.put("F3", straight(100, 110, 186, 110));
        RoutingRequest request = new RoutingRequest(RoutingFixtures.labelCase().shapes(),
                List.of(RoutingFixtures.EDGE_F3_TO_LABEL), List.of());

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request));

        RouteResult.Failed f3 = assertInstanceOf(RouteResult.Failed.class, completed.results().get(0));
        assertEquals(RoutingFixtures.F3, f3.edgeId());
        assertEquals(RouteFailureKind.INVALID_ENDPOINT, f3.kind());
        assertTrue(f3.reason().startsWith("接続先: "), f3.reason());
        assertTrue(f3.reason().contains("GTW-001002.label"), f3.reason());
        assertTrue(f3.reason().contains("接続点を持てない"), f3.reason());
        assertEquals(0, server.invocations, "配線する辺がなければ起動しない");
    }

    @Test
    void ラベルを指す接続点が辺上になくても接続点を持てないことが理由に出る() {
        // (190, 110) はラベルの WEST 辺 (x = 186) 上にない。「辺上にない」ではなく「接続点を持てない要素」を先に報告する (06 A-04)。
        FakeServer server = new FakeServer();
        RouteRequest edge = new RouteRequest(RoutingFixtures.F3, RoutingFixtures.PORT_A, RoutingFixtures.PORT_ON_LABEL_OFF_EDGE);
        RoutingRequest request = new RoutingRequest(RoutingFixtures.labelCase().shapes(), List.of(edge), List.of());

        RouteResult.Failed f3 = (RouteResult.Failed) assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request)).results().get(0);

        assertEquals(RouteFailureKind.INVALID_ENDPOINT, f3.kind());
        assertTrue(f3.reason().contains("接続点を持てない"), f3.reason());
        assertTrue(f3.reason().contains("GTW-001002.label"), f3.reason());
        assertFalse(f3.reason().contains("辺上にない"), f3.reason());
        assertEquals(0, server.invocations);
    }

    @Test
    void ラベルへの辺が混在していても正常な辺だけを配線する() {
        // F1 (A → B) は正常、F3 (A → ラベル) は接続先が接続点を持てない。F3 はグラフに渡さず、F1 だけを 1 回の呼び出しで配線する。
        FakeServer server = new FakeServer();
        server.routes.put("F1", List.of(new double[] {100, 110}, new double[] {143, 110}, new double[] {143, 86},
                new double[] {357, 86}, new double[] {357, 110}, new double[] {400, 110}));
        server.routes.put("F3", straight(100, 110, 186, 110));
        RoutingRequest request = new RoutingRequest(RoutingFixtures.labelCase().shapes(),
                List.of(RoutingFixtures.EDGE_F1, RoutingFixtures.EDGE_F3_TO_LABEL), List.of());

        RoutingResult.Completed completed = assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request));

        assertEquals(List.of(RoutingFixtures.F1, RoutingFixtures.F3),
                completed.results().stream().map(RouteResult::edgeId).toList());
        assertInstanceOf(RouteResult.Routed.class, completed.results().get(0));
        RouteResult.Failed f3 = assertInstanceOf(RouteResult.Failed.class, completed.results().get(1));
        assertEquals(RouteFailureKind.INVALID_ENDPOINT, f3.kind());
        assertEquals(1, server.invocations);
        ElkNode root = server.roots.get(0);
        assertEquals(List.of("A", "B", "GTW-001002.label"),
                root.getChildren().stream().map(ElkNode::getIdentifier).toList(), "図形は入力順でノードになる");
        assertEquals(1, root.getChildren().get(0).getPorts().size(), "A のポートは F1 の分だけ");
        assertEquals(0, root.getChildren().get(2).getPorts().size(), "ラベルのノードにはポートを作らない");
    }

    @Test
    void 図形にないノードと接続点を持てない要素を両端に指定したら理由を区別して返す() {
        FakeServer server = new FakeServer();
        RouteRequest edge = new RouteRequest(RoutingFixtures.F3, RoutingFixtures.PORT_UNKNOWN_NODE, RoutingFixtures.PORT_ON_LABEL);
        RoutingRequest request = new RoutingRequest(RoutingFixtures.labelCase().shapes(), List.of(edge), List.of());

        RouteResult.Failed f3 = (RouteResult.Failed) assertInstanceOf(RoutingResult.Completed.class,
                new LibavoidEdgeRouter(server, Duration.ofSeconds(1)).route(request)).results().get(0);

        assertEquals(RouteFailureKind.INVALID_ENDPOINT, f3.kind());
        assertTrue(f3.reason().startsWith("接続元: ノード Z が接続可能な図形にない"), f3.reason());
        assertTrue(f3.reason().contains(" / 接続先: 要素 GTW-001002.label は接続点を持てない"), f3.reason());
        assertEquals(0, server.invocations);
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
