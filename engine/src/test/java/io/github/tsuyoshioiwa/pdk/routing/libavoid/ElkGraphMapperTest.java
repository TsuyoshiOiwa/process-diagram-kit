package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFixtures;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import org.eclipse.elk.alg.libavoid.options.LibavoidOptions;
import org.eclipse.elk.core.options.CoreOptions;
import org.eclipse.elk.core.options.EdgeRouting;
import org.eclipse.elk.core.options.PortSide;
import org.eclipse.elk.graph.ElkEdge;
import org.eclipse.elk.graph.ElkEdgeSection;
import org.eclipse.elk.graph.ElkGraphFactory;
import org.eclipse.elk.graph.ElkNode;
import org.eclipse.elk.graph.ElkPort;
import org.eclipse.elk.graph.util.ElkGraphUtil;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link ElkGraphMapper} の変換。ネイティブ実行ファイルは起動しない。 */
class ElkGraphMapperTest {

    private static final double OFFSET = LibavoidEdgeRouter.COORDINATE_OFFSET;

    @Test
    void 注釈は識別子つきのノードになり事前拡張して平行移動される() {
        RoutingRequest request = RoutingFixtures.annotationCase();
        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);

        List<ElkNode> children = mapped.root().getChildren();
        assertEquals(3, children.size());
        // 図形の入力順 (A、B、注釈) のままノードになる
        assertEquals(List.of("A", "B", "NOTE-001003"),
                children.stream().map(ElkNode::getIdentifier).toList());
        ElkNode a = children.get(0);
        assertEquals("A", a.getIdentifier());
        assertEquals(0 + OFFSET, a.getX());
        assertEquals(80 + OFFSET, a.getY());
        assertEquals(100, a.getWidth());
        assertEquals(60, a.getHeight());
        ElkNode annotation = children.get(2);
        assertEquals("NOTE-001003", annotation.getIdentifier());
        // ノードの余白 0 なのでバッファ 0.5。注釈の余白 4 は 4 だけ事前拡張して渡す (余白込みの [186, 90, 128, 40])
        assertEquals(186 + OFFSET, annotation.getX());
        assertEquals(90 + OFFSET, annotation.getY());
        assertEquals(128, annotation.getWidth());
        assertEquals(40, annotation.getHeight());
        assertEquals(0, annotation.getPorts().size(), "端点にならない注釈にはポートがない");
        // ルートは内容を囲む大きさにする (ELK は配線後にルートを広げ得るが、子は動かさない)
        assertEquals(500 + OFFSET, mapped.root().getWidth());
        assertEquals(140 + OFFSET, mapped.root().getHeight());
    }

    @Test
    void ルートはマイクロレイアウトを省き直交配線とデバッグなしを指定する() {
        RoutingRequest request = RoutingFixtures.controlCase();
        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);

        assertTrue(mapped.root().getProperty(LibavoidOptions.OMIT_NODE_MICRO_LAYOUT));
        assertEquals(EdgeRouting.ORTHOGONAL, mapped.root().getProperty(LibavoidOptions.EDGE_ROUTING));
        assertFalse(mapped.root().getProperty(CoreOptions.DEBUG_MODE));
        assertNull(mapped.root().getParent());
    }

    @Test
    void 接続可ノードは本体を渡しポートは本体の辺に置く() {
        // 余白 4 の A・B。余白込み矩形 [-4, 76, 108, 68] を渡すと端点がその辺へ動く (06 A-08) ので、本体を渡す
        Node a = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 4, true);
        Node b = new Node(new NodeId("B"), new Rect(400, 80, 100, 60), 4, true);
        RoutingRequest request = new RoutingRequest(List.of(a, b), List.of(RoutingFixtures.EDGE_F1), List.of());

        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);

        ElkNode elkA = mapped.root().getChildren().get(0);
        assertEquals(0 + OFFSET, elkA.getX(), "ノードは本体を渡す");
        assertEquals(80 + OFFSET, elkA.getY());
        assertEquals(100, elkA.getWidth());
        assertEquals(60, elkA.getHeight());
        assertEquals(100, elkA.getPorts().get(0).getX(), "ポートは本体の右端");
        assertEquals(30, elkA.getPorts().get(0).getY());
        ElkNode elkB = mapped.root().getChildren().get(1);
        assertEquals(400 + OFFSET, elkB.getX());
        assertEquals(100, elkB.getWidth());
        assertEquals(0, elkB.getPorts().get(0).getX(), "ポートは本体の左端");
    }

    @Test
    void 探索用バッファはポートを持つtrueのノードの最大余白に0_5を加えた値になる() {
        Node margin2 = new Node(new NodeId("A"), new Rect(0, 0, 10, 10), 2, true);
        Node margin4 = new Node(new NodeId("B"), new Rect(0, 0, 10, 10), 4, true);
        Node annotation20 = new Node(new NodeId("NOTE-001003"), new Rect(0, 0, 10, 10), 20, true);
        Node passable20 = new Node(new NodeId("POOL-001001"), new Rect(0, 0, 10, 10), 20, false);
        RouteRequest aToB = new RouteRequest(new EdgeId("F1"), port(margin2, 10, 5, Side.EAST), port(margin4, 0, 5, Side.WEST));
        RouteRequest aToPassable = new RouteRequest(new EdgeId("F1"), port(margin2, 10, 5, Side.EAST),
                port(passable20, 0, 5, Side.WEST));

        // 余白がすべて 0 なら 0.5 (既定値 4 には依存しない)。注釈は端点にならないのでバッファには入らない
        assertEquals(0.5, ElkGraphMapper.shapeBufferDistance(RoutingFixtures.annotationCase().nodes(),
                RoutingFixtures.annotationCase().edges()));
        // ポートを持つ true のノードの最大の余白 + 0.5。小さいノードは最大値に合わせて離される
        assertEquals(4.5, ElkGraphMapper.shapeBufferDistance(List.of(margin2, margin4), List.of(aToB)));
        // 端点にならない true の図形の余白はバッファに含めず、事前拡張で表す (06 B-06)
        assertEquals(4.5, ElkGraphMapper.shapeBufferDistance(List.of(margin4, annotation20), List.of(
                new RouteRequest(new EdgeId("F1"), port(margin4, 10, 5, Side.EAST), port(margin4, 10, 5, Side.EAST)))));
        // false のノードの余白は、端点になってもバッファに含めない (ADR-0020 決定3)
        assertEquals(2.5, ElkGraphMapper.shapeBufferDistance(List.of(margin2, passable20), List.of(aToPassable)),
                "true 側 (余白 2) の最大余白で決まる。false の余白 20 は数えない");
        // ポートを持つ true のノードがなければ 0.5
        assertEquals(0.5, ElkGraphMapper.shapeBufferDistance(List.of(annotation20), List.of()));
        assertEquals(0.5, ElkGraphMapper.shapeBufferDistance(List.of(passable20), List.of(aToPassable)));
        assertEquals(0.5, ElkGraphMapper.shapeBufferDistance(List.of(), List.of()));
    }

    @Test
    void 探索用バッファは0以下にならない() {
        // 0 を指定すると server が異常終了した (06 A-12)。アダプターが 0 以下を渡さないことをここで保証し、異常終了は起こさない
        Node node = new Node(new NodeId("A"), new Rect(0, 0, 1, 1), 0, true);
        RouteRequest loop = new RouteRequest(new EdgeId("F1"), port(node, 1, 0, Side.EAST), port(node, 1, 0, Side.EAST));
        for (double margin : new double[] {0, 1e-9, 0.25, 4, 20, 1e6}) {
            double buffer = ElkGraphMapper.shapeBufferDistance(
                    List.of(new Node(new NodeId("A"), new Rect(0, 0, 1, 1), margin, true)), List.of(loop));
            assertTrue(buffer > 0, "余白 " + margin + " のバッファ " + buffer);
            assertEquals(margin + 0.5, buffer, 1e-9);
        }
        assertTrue(ElkGraphMapper.shapeBufferDistance(List.of(), List.of()) > 0);
    }

    @Test
    void 禁止領域は余白とGがバッファを超える分だけ事前拡張する() {
        assertEquals(4, ElkGraphMapper.preExpansion(4, 0.5), "余白 4、バッファ 0.5");
        assertEquals(16, ElkGraphMapper.preExpansion(20, 4.5), "余白 20、バッファ 4.5 (06 B-06)");
        assertEquals(0, ElkGraphMapper.preExpansion(2, 4.5), "余白が接続可ノードの最大余白より小さければ拡張しない");
        assertEquals(0, ElkGraphMapper.preExpansion(0, 0.5));
        assertEquals(0, ElkGraphMapper.preExpansion(4, 4.5), "余白 + G = バッファ");
        assertEquals(1, ElkGraphMapper.preExpansion(5, 4.5));
    }

    @Test
    void 余白20の注釈を追加してもバッファは4_5のままで注釈だけ事前拡張する() {
        // A・B の余白 4、離れた場所に余白 20 の注釈 [600, 0, 40, 40] (06 B-06)。端点にならない true の図形
        Node a = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 4, true);
        Node b = new Node(new NodeId("B"), new Rect(400, 80, 100, 60), 4, true);
        RoutingRequest without = new RoutingRequest(List.of(a, b), List.of(RoutingFixtures.EDGE_F1), List.of());
        Node far = new Node(new NodeId("NOTE-001003"), new Rect(600, 0, 40, 40), 20, true);
        RoutingRequest with = new RoutingRequest(List.of(a, b, far), List.of(RoutingFixtures.EDGE_F1), List.of());

        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(with, with.edges(), OFFSET);

        assertEquals(4.5, mapped.root().getProperty(LibavoidOptions.SHAPE_BUFFER_DISTANCE));
        assertEquals(4.5, ElkGraphMapper.toElk(without, without.edges(), OFFSET).root()
                .getProperty(LibavoidOptions.SHAPE_BUFFER_DISTANCE), "注釈の追加でバッファは変わらない");
        ElkNode elkFar = mapped.root().getChildren().get(2);
        // 16 だけ事前拡張: x は 600 − 16 = 584、y は 0 − 16 = −16、寸法は 40 + 32 = 72
        assertEquals(584 + OFFSET, elkFar.getX(), "余白 20 + G 0.5 − バッファ 4.5 = 16 だけ事前拡張");
        assertEquals(-16 + OFFSET, elkFar.getY());
        assertEquals(72, elkFar.getWidth());
        assertEquals(72, elkFar.getHeight());
        // 接続可ノードは事前拡張しない
        assertEquals(100, mapped.root().getChildren().get(0).getWidth());
        assertEquals(60, mapped.root().getChildren().get(0).getHeight());
    }

    @Test
    void 余白20のfalseの図形を追加してもバッファは4_5のままで本体は登録しない() {
        // 同じ矩形を false にすると、余白 20 はバッファにも事前拡張にも使われない (ADR-0020 決定3)。
        // 端点にならない false のノードは探索用の矩形に登録せず、仮想要素も作らない (ADR-0020「影響と検証事項」)
        Node a = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 4, true);
        Node b = new Node(new NodeId("B"), new Rect(400, 80, 100, 60), 4, true);
        Node farPassable = new Node(new NodeId("POOL-001002"), new Rect(600, 0, 40, 40), 20, false);
        RoutingRequest with = new RoutingRequest(List.of(a, b, farPassable), List.of(RoutingFixtures.EDGE_F1), List.of());

        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(with, with.edges(), OFFSET);

        assertEquals(4.5, mapped.root().getProperty(LibavoidOptions.SHAPE_BUFFER_DISTANCE), "true 側 (A・B の余白 4) で決まる");
        assertEquals(List.of("A", "B"), mapped.root().getChildren().stream().map(ElkNode::getIdentifier).toList(),
                "false の本体も仮想要素もグラフにない");
        // ルートの大きさは true の図形だけで決まる (B の右端 500、下端 140)
        assertEquals(500 + OFFSET, mapped.root().getWidth());
        assertEquals(140 + OFFSET, mapped.root().getHeight());
    }

    @Test
    void 注釈はバッファが確保する分を差し引いた残りを事前拡張する() {
        // 05 の fixtures: ノードの余白 0 なのでバッファ 0.5。注釈の余白 4 は 4 だけ事前拡張して渡す
        // (libavoid に渡る矩形は余白込み矩形 [186, 90, 128, 40])
        assertEquals(0.5, ElkGraphMapper.shapeBufferDistance(RoutingFixtures.annotationCase().nodes(),
                RoutingFixtures.annotationCase().edges()));
        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(RoutingFixtures.annotationCase(),
                RoutingFixtures.annotationCase().edges(), OFFSET);
        ElkNode annotation = mapped.root().getChildren().get(2);
        assertEquals(186 + OFFSET, annotation.getX());
        assertEquals(90 + OFFSET, annotation.getY());
        assertEquals(128, annotation.getWidth());
        assertEquals(40, annotation.getHeight());
    }

    @Test
    void 注釈を辺の端点にするとポートは本体の辺に置かれ余白はバッファで表す() {
        // 注釈 (true、余白 4) を接続先にする。ポートを持つノードは事前拡張できないので本体を渡し、余白はバッファに入る
        RouteRequest toAnnotation = new RouteRequest(RoutingFixtures.F3, RoutingFixtures.PORT_A, RoutingFixtures.PORT_ANNOTATION_WEST);
        RoutingRequest request = new RoutingRequest(RoutingFixtures.annotationCase().nodes(), List.of(toAnnotation), List.of());

        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);

        assertEquals(4.5, mapped.root().getProperty(LibavoidOptions.SHAPE_BUFFER_DISTANCE), "ポートを持つ true のノード (A 余白 0、注釈 余白 4) の最大");
        ElkNode annotation = mapped.root().getChildren().get(2);
        assertEquals(190 + OFFSET, annotation.getX(), "端点になるノードは本体を渡す (事前拡張しない)");
        assertEquals(94 + OFFSET, annotation.getY());
        assertEquals(120, annotation.getWidth());
        assertEquals(32, annotation.getHeight());
        assertEquals(1, annotation.getPorts().size());
        assertEquals(0, annotation.getPorts().get(0).getX(), "ポートは本体の WEST 辺 (x = 190) 上。余白込みの左端 186 ではない");
        assertEquals(16, annotation.getPorts().get(0).getY());
        assertEquals(PortSide.WEST, annotation.getPorts().get(0).getProperty(CoreOptions.PORT_SIDE));
    }

    @Test
    void 通過可能なノードの本体はElkNodeにせず使う接続点にだけ仮想要素を置く() {
        // false の Pool [−100, −50, 600, 450] (余白 40 は使わない) の EAST 辺上の接続点 (500, 100) から true の Task へ出る辺。
        // Pool の本体は登録しない。接続点には VIA の A-line を応用した仮想要素 (東西のピンなので幅 0 × 高さ 1 の縦線、
        // 指定側 (EAST) のピン 1 つ) を置き、辺はそのピンに接続する (ADR-0020「影響と検証事項」)
        Node pool = new Node(new NodeId("POOL-001001"), new Rect(-100, -50, 600, 450), 40, false);
        Node task = new Node(new NodeId("TSK-001017"), new Rect(200, 200, 100, 60), 0, true);
        Endpoint poolEast = new Endpoint(new NodeId("POOL-001001"), new Point(500, 100), Side.EAST);
        Endpoint taskWest = new Endpoint(new NodeId("TSK-001017"), new Point(200, 230), Side.WEST);
        RoutingRequest request = new RoutingRequest(List.of(pool, task),
                List.of(new RouteRequest(new EdgeId("F1"), poolEast, taskWest)), List.of());

        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);

        assertEquals(0.5, mapped.root().getProperty(LibavoidOptions.SHAPE_BUFFER_DISTANCE),
                "false の余白 40 は数えない。仮想要素の余白も 0。true の余白 0 + G");
        List<ElkNode> children = mapped.root().getChildren();
        assertEquals(List.of("TSK-001017", "__end__POOL-001001#EAST#500.0,100.0"),
                children.stream().map(ElkNode::getIdentifier).toList(), "Pool の本体はなく、 true の Task のあとに仮想要素が 1 つ");
        ElkNode dummy = children.get(1);
        // 縦線 [500, 99.5, 0, 1]。中心が接続点。余白 40 で広げない
        assertEquals(500 + OFFSET, dummy.getX());
        assertEquals(99.5 + OFFSET, dummy.getY());
        assertEquals(0, dummy.getWidth());
        assertEquals(1, dummy.getHeight());
        assertEquals(1, dummy.getPorts().size(), "指定側のピンだけ");
        ElkPort pin = dummy.getPorts().get(0);
        assertEquals(0, pin.getX(), "ピンは縦線の EAST 辺の中央。ノード相対で x = 0、y = 0.5");
        assertEquals(0.5, pin.getY());
        assertEquals(PortSide.EAST, pin.getProperty(CoreOptions.PORT_SIDE));
        assertEquals(500 + OFFSET, dummy.getX() + pin.getX(), "server に渡る絶対位置は接続点を平行移動したもの");
        assertEquals(100 + OFFSET, dummy.getY() + pin.getY());
        // 辺は仮想要素のピンを接続元にする
        ElkEdge f1 = mapped.edges().get(new EdgeId("F1"));
        assertSame(pin, f1.getSources().get(0));
        assertEquals("TSK-001017", ((ElkPort) f1.getTargets().get(0)).getParent().getIdentifier());
        // ルートは true の図形と仮想要素を囲む (仮想要素の右端 500、Task の下端 260)
        assertEquals(500 + OFFSET, mapped.root().getWidth());
        assertEquals(260 + OFFSET, mapped.root().getHeight());
    }

    @Test
    void 仮想要素の寸法とピンは接続点の向きで決まる_四方向() {
        // 東西の接続点は幅 0 × 高さ 1 の縦線、南北の接続点は幅 1 × 高さ 0 の横線。両軸 0 にはしない。
        // ピンは指定側の辺の中央 1 つで、座標は接続点そのもの
        Node pool = new Node(new NodeId("POOL-001001"), new Rect(0, 0, 600, 400), 0, false);
        Endpoint north = new Endpoint(new NodeId("POOL-001001"), new Point(300, 0), Side.NORTH);
        Endpoint east = new Endpoint(new NodeId("POOL-001001"), new Point(600, 200), Side.EAST);
        Endpoint south = new Endpoint(new NodeId("POOL-001001"), new Point(300, 400), Side.SOUTH);
        Endpoint west = new Endpoint(new NodeId("POOL-001001"), new Point(0, 200), Side.WEST);
        Node task = new Node(new NodeId("TSK-001017"), new Rect(800, -300, 100, 60), 0, true);
        Endpoint taskPort = new Endpoint(new NodeId("TSK-001017"), new Point(800, -270), Side.WEST);
        RoutingRequest request = new RoutingRequest(List.of(pool, task), List.of(
                new RouteRequest(new EdgeId("N"), north, taskPort),
                new RouteRequest(new EdgeId("E"), east, taskPort),
                new RouteRequest(new EdgeId("S"), south, taskPort),
                new RouteRequest(new EdgeId("W"), west, taskPort)), List.of());

        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);

        List<ElkNode> children = mapped.root().getChildren();
        assertEquals(List.of("TSK-001017", "__end__POOL-001001#NORTH#300.0,0.0", "__end__POOL-001001#EAST#600.0,200.0",
                "__end__POOL-001001#SOUTH#300.0,400.0", "__end__POOL-001001#WEST#0.0,200.0"),
                children.stream().map(ElkNode::getIdentifier).toList(), "辺の入力順で最初に現れた順");
        double[][] expected = {
                {299.5, 0, 1, 0, 0.5, 0},      // NORTH: 横線 [299.5, 0, 1, 0]、ピン (0.5, 0)
                {600, 199.5, 0, 1, 0, 0.5},    // EAST: 縦線 [600, 199.5, 0, 1]、ピン (0, 0.5)
                {299.5, 400, 1, 0, 0.5, 0},    // SOUTH: 横線、ピン (0.5, 0)
                {0, 199.5, 0, 1, 0, 0.5}};     // WEST: 縦線、ピン (0, 0.5)
        Side[] sides = {Side.NORTH, Side.EAST, Side.SOUTH, Side.WEST};
        for (int i = 0; i < 4; i++) {
            ElkNode dummy = children.get(i + 1);
            String label = "仮想要素 " + sides[i];
            assertEquals(expected[i][0] + OFFSET, dummy.getX(), label + " の x");
            assertEquals(expected[i][1] + OFFSET, dummy.getY(), label + " の y");
            assertEquals(expected[i][2], dummy.getWidth(), label + " の幅");
            assertEquals(expected[i][3], dummy.getHeight(), label + " の高さ");
            assertTrue(dummy.getWidth() > 0 || dummy.getHeight() > 0, label + " は両軸 0 ではない");
            assertEquals(1, dummy.getPorts().size(), label + " のピンは 1 つ");
            ElkPort pin = dummy.getPorts().get(0);
            assertEquals(expected[i][4], pin.getX(), label + " のピンの x");
            assertEquals(expected[i][5], pin.getY(), label + " のピンの y");
            assertEquals(PortSide.valueOf(sides[i].name()), pin.getProperty(CoreOptions.PORT_SIDE), label + " のピンの向き");
        }
        // ピンの絶対位置 (平行移動後) は接続点を平行移動したもの
        double[][] points = {{300, 0}, {600, 200}, {300, 400}, {0, 200}};
        for (int i = 0; i < 4; i++) {
            ElkNode dummy = children.get(i + 1);
            ElkPort pin = dummy.getPorts().get(0);
            assertEquals(points[i][0] + OFFSET, dummy.getX() + pin.getX(), sides[i] + " のピンの絶対 x");
            assertEquals(points[i][1] + OFFSET, dummy.getY() + pin.getY(), sides[i] + " のピンの絶対 y");
        }
    }

    @Test
    void 同じ接続点を共有する辺は1つの仮想要素と1つのピンを共有し向きが違えば別になる() {
        // 2 辺が同じ接続点 (POOL の WEST (0, 200)) を共有 → 仮想要素 1 つ、ピン 1 つを両方の辺が使う。
        // 本体の左上角 (0, 0) は WEST と NORTH のどちらの辺にも属す。向きが違えば別の接続点なので別の仮想要素になる
        Node pool = new Node(new NodeId("POOL-001001"), new Rect(0, 0, 600, 400), 0, false);
        Node a = new Node(new NodeId("A"), new Rect(-300, 100, 100, 60), 0, true);
        Node b = new Node(new NodeId("B"), new Rect(-300, 300, 100, 60), 0, true);
        Node c = new Node(new NodeId("C"), new Rect(-100, -300, 100, 60), 0, true);
        Node d = new Node(new NodeId("D"), new Rect(-300, -60, 100, 60), 0, true);
        Endpoint shared = new Endpoint(new NodeId("POOL-001001"), new Point(0, 200), Side.WEST);
        Endpoint cornerWest = new Endpoint(new NodeId("POOL-001001"), new Point(0, 0), Side.WEST);
        Endpoint cornerNorth = new Endpoint(new NodeId("POOL-001001"), new Point(0, 0), Side.NORTH);
        RoutingRequest request = new RoutingRequest(List.of(pool, a, b, c, d), List.of(
                new RouteRequest(new EdgeId("F1"), new Endpoint(new NodeId("A"), new Point(-200, 130), Side.EAST), shared),
                new RouteRequest(new EdgeId("F2"), new Endpoint(new NodeId("B"), new Point(-200, 330), Side.EAST), shared),
                new RouteRequest(new EdgeId("F3"), new Endpoint(new NodeId("C"), new Point(-50, -240), Side.SOUTH), cornerNorth),
                new RouteRequest(new EdgeId("F4"), new Endpoint(new NodeId("D"), new Point(-200, -30), Side.EAST), cornerWest)),
                List.of());

        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);

        List<ElkNode> children = mapped.root().getChildren();
        assertEquals(List.of("A", "B", "C", "D",
                "__end__POOL-001001#WEST#0.0,200.0", "__end__POOL-001001#NORTH#0.0,0.0", "__end__POOL-001001#WEST#0.0,0.0"),
                children.stream().map(ElkNode::getIdentifier).toList(), "辺の入力順で最初に現れた順。角は向きごとに別");
        ElkNode west = children.get(4);
        ElkNode north = children.get(5);
        ElkNode corner = children.get(6);
        assertEquals(0, west.getWidth(), "WEST の接続点は縦線");
        assertEquals(1, west.getHeight());
        assertEquals(0, north.getHeight(), "NORTH の接続点は横線 [−0.5, 0, 1, 0]");
        assertEquals(1, north.getWidth());
        assertEquals(-0.5 + OFFSET, north.getX());
        assertEquals(0, corner.getWidth(), "角の WEST も縦線 [0, −0.5, 0, 1]");
        assertEquals(1, corner.getHeight());
        assertEquals(-0.5 + OFFSET, corner.getY());
        assertEquals(1, west.getPorts().size(), "F1 と F2 は同じピンを共有");
        ElkPort pin = west.getPorts().get(0);
        assertSame(pin, mapped.edges().get(new EdgeId("F1")).getTargets().get(0));
        assertSame(pin, mapped.edges().get(new EdgeId("F2")).getTargets().get(0));
        assertEquals(1, north.getPorts().size());
        assertEquals(PortSide.NORTH, north.getPorts().get(0).getProperty(CoreOptions.PORT_SIDE));
        assertEquals(1, corner.getPorts().size());
        assertEquals(PortSide.WEST, corner.getPorts().get(0).getProperty(CoreOptions.PORT_SIDE));
        assertEquals(0, corner.getPorts().get(0).getX());
        assertEquals(0.5, corner.getPorts().get(0).getY());
    }

    @Test
    void 仮想要素の内部IDは接続点から決まり利用者のIDと衝突したら別名になる() {
        // 希望名 __end__{ノード ID}#{向き}#{x},{y}。利用者のノードが同じ名なら ~1 (IdIssuer)
        Node pool = new Node(new NodeId("POOL-001001"), new Rect(0, 0, 600, 400), 0, false);
        Endpoint west = new Endpoint(new NodeId("POOL-001001"), new Point(0, 200), Side.WEST);
        Node a = new Node(new NodeId("A"), new Rect(-300, 170, 100, 60), 0, true);
        RouteRequest f1 = new RouteRequest(new EdgeId("F1"), new Endpoint(new NodeId("A"), new Point(-200, 200), Side.EAST), west);
        assertEquals("__end__POOL-001001#WEST#0.0,200.0", EndpointDummy.preferredName(west));
        RoutingRequest plain = new RoutingRequest(List.of(pool, a), List.of(f1), List.of());
        assertEquals(List.of("A", "__end__POOL-001001#WEST#0.0,200.0"),
                ElkGraphMapper.toElk(plain, plain.edges(), OFFSET).root().getChildren().stream().map(ElkNode::getIdentifier).toList());

        Node user = new Node(new NodeId("__end__POOL-001001#WEST#0.0,200.0"), new Rect(-600, 600, 50, 50), 0, true);
        Node userAlias = new Node(new NodeId("__end__POOL-001001#WEST#0.0,200.0~1"), new Rect(-600, 700, 50, 50), 0, true);
        RoutingRequest collision = new RoutingRequest(List.of(pool, user, userAlias, a), List.of(f1), List.of());
        List<ElkNode> children = ElkGraphMapper.toElk(collision, collision.edges(), OFFSET).root().getChildren();
        assertEquals(List.of("__end__POOL-001001#WEST#0.0,200.0", "__end__POOL-001001#WEST#0.0,200.0~1", "A",
                "__end__POOL-001001#WEST#0.0,200.0~2"), children.stream().map(ElkNode::getIdentifier).toList(),
                "~1 も利用済みなので ~2");
        assertEquals(0, children.get(3).getWidth(), "別名の仮想要素も縦線");
        assertEquals(1, children.get(3).getPorts().size());
    }

    @Test
    void 仮想要素は配線する辺の端点にだけ作り探索用バッファと事前拡張には入らない() {
        // 端点になる false (余白 20) と端点にならない false (余白 30)、ポートを持つ true (余白 4) と持たない true (余白 20)
        Node pool = new Node(new NodeId("POOL-001001"), new Rect(600, 100, 200, 100), 20, false);
        Node lane = new Node(new NodeId("LANE-001002"), new Rect(600, 400, 200, 100), 30, false);
        Node a = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 4, true);
        Node note = new Node(new NodeId("NOTE-001003"), new Rect(600, 0, 40, 40), 20, true);
        Endpoint poolWest = new Endpoint(new NodeId("POOL-001001"), new Point(600, 150), Side.WEST);
        RoutingRequest request = new RoutingRequest(List.of(pool, lane, a, note),
                List.of(new RouteRequest(new EdgeId("F1"), RoutingFixtures.PORT_A, poolWest)), List.of());

        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);

        // バッファはポートを持つ true (A、余白 4) だけで決まる。false の余白 20・30 と仮想要素は入らない
        assertEquals(4.5, mapped.root().getProperty(LibavoidOptions.SHAPE_BUFFER_DISTANCE));
        List<ElkNode> children = mapped.root().getChildren();
        assertEquals(List.of("A", "NOTE-001003", "__end__POOL-001001#WEST#600.0,150.0"),
                children.stream().map(ElkNode::getIdentifier).toList(), "端点にならない Lane には仮想要素もない");
        // 端点にならない true の注釈は「余白 20 + G 0.5 − B 4.5」= 16 だけ事前拡張。false の仮想要素は広げない
        assertEquals(584 + OFFSET, children.get(1).getX());
        assertEquals(72, children.get(1).getWidth());
        ElkNode dummy = children.get(2);
        assertEquals(600 + OFFSET, dummy.getX(), "仮想要素は幅 0 × 高さ 1 のまま (余白 20 を広げない)");
        assertEquals(149.5 + OFFSET, dummy.getY());
        assertEquals(0, dummy.getWidth());
        assertEquals(1, dummy.getHeight());
        // true だけの同じ図形 (A 余白 4 → B 余白 4 を true にする) ならバッファは 20.5。false だから入らない
        Node poolTrue = new Node(new NodeId("POOL-001001"), new Rect(600, 100, 200, 100), 20, true);
        RoutingRequest asTrue = new RoutingRequest(List.of(poolTrue, a),
                List.of(new RouteRequest(new EdgeId("F1"), RoutingFixtures.PORT_A, poolWest)), List.of());
        assertEquals(20.5, ElkGraphMapper.shapeBufferDistance(asTrue.nodes(), asTrue.edges()));
        assertEquals(4.5, ElkGraphMapper.shapeBufferDistance(request.nodes(), request.edges()));
    }

    @Test
    void 接続点は親ノードの相対座標のポートになり向きはPortSideに変換される() {
        RoutingRequest request = RoutingFixtures.controlCase();
        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);
        ElkNode a = mapped.root().getChildren().get(0);
        ElkNode b = mapped.root().getChildren().get(1);

        assertEquals(1, a.getPorts().size());
        ElkPort portA = a.getPorts().get(0);
        assertEquals(100, portA.getX(), "A の右端はノード相対で x = 100");
        assertEquals(30, portA.getY(), "接続点 y = 110 はノード上端 80 からの相対で 30");
        assertEquals(0, portA.getWidth());
        assertEquals(0, portA.getHeight());
        assertEquals(PortSide.EAST, portA.getProperty(CoreOptions.PORT_SIDE));

        ElkPort portB = b.getPorts().get(0);
        assertEquals(0, portB.getX());
        assertEquals(30, portB.getY());
        assertEquals(PortSide.WEST, portB.getProperty(CoreOptions.PORT_SIDE));

        // server に渡る絶対位置 (ノード位置 + ポート相対位置) は入力を平行移動したものと一致する
        assertEquals(100 + OFFSET, a.getX() + portA.getX());
        assertEquals(110 + OFFSET, a.getY() + portA.getY());
        assertEquals(400 + OFFSET, b.getX() + portB.getX());
        assertEquals(110 + OFFSET, b.getY() + portB.getY());
    }

    @Test
    void 同じ接続点を共有する辺は1つのポートを共有する() {
        RoutingRequest request = RoutingFixtures.samePortCase();
        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);

        ElkNode a = mapped.root().getChildren().get(0);
        assertEquals(1, a.getPorts().size(), "F1 と F2 は A の同じ接続点から出る");
        ElkNode c = mapped.root().getChildren().get(2);
        assertEquals(1, c.getPorts().size());
        assertEquals(PortSide.NORTH, c.getPorts().get(0).getProperty(CoreOptions.PORT_SIDE));
        assertEquals(50, c.getPorts().get(0).getX());
        assertEquals(0, c.getPorts().get(0).getY());
    }

    @Test
    void 辺はポート間のエッジになり入力順の対応表を持つ() {
        RoutingRequest request = RoutingFixtures.samePortCase();
        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);

        assertEquals(List.of(RoutingFixtures.F1, RoutingFixtures.F2), List.copyOf(mapped.edges().keySet()));
        ElkEdge f1 = mapped.edges().get(RoutingFixtures.F1);
        assertEquals("F1", f1.getIdentifier());
        assertInstanceOf(ElkPort.class, f1.getSources().get(0));
        assertInstanceOf(ElkPort.class, f1.getTargets().get(0));
        ElkPort source = (ElkPort) f1.getSources().get(0);
        ElkPort target = (ElkPort) f1.getTargets().get(0);
        assertEquals("A", source.getParent().getIdentifier());
        assertEquals("B", target.getParent().getIdentifier());
        ElkEdge f2 = mapped.edges().get(RoutingFixtures.F2);
        assertSame(source, f2.getSources().get(0), "同一ポート");
        assertEquals("C", ((ElkPort) f2.getTargets().get(0)).getParent().getIdentifier());
    }

    @Test
    void 図形にないノードの接続点は変換時に拒否する() {
        RouteRequest bad = new RouteRequest(RoutingFixtures.F3, RoutingFixtures.PORT_UNKNOWN_NODE,
                RoutingFixtures.PORT_B);
        RoutingRequest withBad = new RoutingRequest(RoutingFixtures.controlCase().nodes(), List.of(bad), List.of());

        assertThrows(IllegalArgumentException.class, () -> ElkGraphMapper.toElk(withBad, withBad.edges(), OFFSET));
    }

    @Test
    void 経路は最初のセクションから読み平行移動を戻す() {
        RoutingRequest request = RoutingFixtures.annotationCase();
        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);
        ElkEdge edge = mapped.edges().get(RoutingFixtures.F1);
        ElkEdgeSection section = ElkGraphUtil.createEdgeSection(edge);
        section.setStartLocation(100 + OFFSET, 110 + OFFSET);
        var bendPoint = ElkGraphFactory.eINSTANCE.createElkBendPoint();
        bendPoint.setX(143 + OFFSET);
        bendPoint.setY(110 + OFFSET);
        section.getBendPoints().add(bendPoint);
        section.setEndLocation(400 + OFFSET, 110 + OFFSET);

        ElkGraphMapper.RouteRead route = ElkGraphMapper.readRoute(edge, OFFSET);

        assertEquals(new ElkGraphMapper.RouteRead.Present(
                Polyline.of(new Point(100, 110), new Point(143, 110), new Point(400, 110))), route);
    }

    @Test
    void セクションがなければ欠落() {
        RoutingRequest request = RoutingFixtures.annotationCase();
        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);

        assertEquals(new ElkGraphMapper.RouteRead.Missing(),
                ElkGraphMapper.readRoute(mapped.edges().get(RoutingFixtures.F1), OFFSET));
    }

    @Test
    void セクションが2つ以上あれば重複として読み取る() {
        // server は全コネクタを 1 回ずつ出力する。2 つ以上は経路探索の失敗ではなくプロトコルの問題 (ADR-0012 決定9)
        RoutingRequest request = RoutingFixtures.annotationCase();
        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);
        ElkEdge edge = mapped.edges().get(RoutingFixtures.F1);
        ElkGraphUtil.createEdgeSection(edge).setStartLocation(100 + OFFSET, 110 + OFFSET);
        ElkGraphUtil.createEdgeSection(edge).setStartLocation(100 + OFFSET, 110 + OFFSET);

        assertEquals(new ElkGraphMapper.RouteRead.Duplicated(2), ElkGraphMapper.readRoute(edge, OFFSET));
    }

    @Test
    void 有限でない座標は読み取り時に拒否する() {
        RoutingRequest request = RoutingFixtures.annotationCase();
        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);
        ElkEdge edge = mapped.edges().get(RoutingFixtures.F1);
        ElkEdgeSection section = ElkGraphUtil.createEdgeSection(edge);
        section.setStartLocation(100 + OFFSET, 110 + OFFSET);
        section.setEndLocation(Double.NaN, 110 + OFFSET);

        assertThrows(IllegalArgumentException.class, () -> ElkGraphMapper.readRoute(edge, OFFSET));
    }

    @Test
    void 位置のスナップショットはビット単位で違いを報告する() {
        RoutingRequest request = RoutingFixtures.annotationCase();
        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);
        ElkGraphMapper.GeometrySnapshot before = mapped.beforeLayout();

        assertTrue(before.differenceFrom(ElkGraphMapper.GeometrySnapshot.of(mapped.root())).isEmpty(), "変わっていなければ空");

        ElkNode annotation = mapped.root().getChildren().get(2);
        annotation.setX(annotation.getX() + 1);
        ElkGraphMapper.Moved moved = before.differenceFrom(ElkGraphMapper.GeometrySnapshot.of(mapped.root())).orElseThrow();
        assertEquals("NOTE-001003", moved.node().value(), "変わったノードの ID は型付きで返す (理由の文字列に埋め込まない)");
        assertTrue(moved.detail().startsWith("位置・寸法が変わった: "), moved.detail());
        annotation.setX(annotation.getX() - 1);

        ElkPort portB = mapped.root().getChildren().get(1).getPorts().get(0);
        portB.setX(-0.0);
        ElkGraphMapper.Moved portMoved = before.differenceFrom(ElkGraphMapper.GeometrySnapshot.of(mapped.root())).orElseThrow();
        assertEquals("B", portMoved.node().value());
        assertTrue(portMoved.detail().contains("ポート"), "0.0 と -0.0 の違いも検出する: " + portMoved.detail());
        portB.setX(0.0);

        mapped.root().getChildren().get(1).getPorts().clear();
        ElkGraphMapper.Moved countMoved = before.differenceFrom(ElkGraphMapper.GeometrySnapshot.of(mapped.root())).orElseThrow();
        assertEquals("ポート数が変わった", countMoved.detail());
    }

    /** {@code node} の {@code side} 側の辺上の点 ({@code x}, {@code y}) にある接続点。 */
    private static Endpoint port(Node node, double x, double y, Side side) {
        return new Endpoint(node.id(), new Point(x, y), side);
    }
}
