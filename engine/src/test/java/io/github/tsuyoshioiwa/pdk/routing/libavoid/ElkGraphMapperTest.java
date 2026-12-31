package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.Obstacle;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFixtures;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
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
import java.util.Optional;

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
    void 障害物は識別子つきのノードになり平行移動される() {
        RoutingRequest request = RoutingFixtures.labelCase();
        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);

        List<ElkNode> children = mapped.root().getChildren();
        assertEquals(3, children.size());
        // 図形の入力順 (A、B、ラベル) のままノードになる
        assertEquals(List.of("A", "B", "GTW-001002.label"),
                children.stream().map(ElkNode::getIdentifier).toList());
        ElkNode a = children.get(0);
        assertEquals("A", a.getIdentifier());
        assertEquals(0 + OFFSET, a.getX());
        assertEquals(80 + OFFSET, a.getY());
        assertEquals(100, a.getWidth());
        assertEquals(60, a.getHeight());
        ElkNode label = children.get(2);
        assertEquals("GTW-001002.label", label.getIdentifier());
        assertEquals(186 + OFFSET, label.getX());
        assertEquals(90 + OFFSET, label.getY());
        assertEquals(128, label.getWidth());
        assertEquals(40, label.getHeight());
        assertEquals(0, label.getPorts().size(), "接続できない禁止領域にはポートがない");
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
        Node a = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 4);
        Node b = new Node(new NodeId("B"), new Rect(400, 80, 100, 60), 4);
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
    void 探索用バッファは接続可ノードの最大余白に0_5を加えた値になる() {
        Node margin2 = new Node(new NodeId("A"), new Rect(0, 0, 10, 10), 2);
        Node margin4 = new Node(new NodeId("B"), new Rect(0, 0, 10, 10), 4);
        Obstacle label20 = new Obstacle("L", new Rect(0, 0, 10, 10), 20);

        // 余白がすべて 0 なら 0.5 (既定値 4 には依存しない)
        assertEquals(0.5, ElkGraphMapper.shapeBufferDistance(RoutingFixtures.labelCase().shapes()));
        // 最大の余白 + 0.5。小さいノードは最大値に合わせて離される
        assertEquals(4.5, ElkGraphMapper.shapeBufferDistance(List.of(margin2, margin4)));
        // 接続できない禁止領域の余白はバッファに含めない (06 B-06)
        assertEquals(4.5, ElkGraphMapper.shapeBufferDistance(List.of(margin4, label20)));
        // 接続可ノードがなければ 0.5
        assertEquals(0.5, ElkGraphMapper.shapeBufferDistance(List.of(label20)));
        assertEquals(0.5, ElkGraphMapper.shapeBufferDistance(List.of()));
    }

    @Test
    void 探索用バッファは0以下にならない() {
        // 0 を指定すると server が異常終了した (06 A-12)。アダプターが 0 以下を渡さないことをここで保証し、異常終了は起こさない
        for (double margin : new double[] {0, 1e-9, 0.25, 4, 20, 1e6}) {
            double buffer = ElkGraphMapper.shapeBufferDistance(
                    List.of(new Node(new NodeId("A"), new Rect(0, 0, 1, 1), margin)));
            assertTrue(buffer > 0, "余白 " + margin + " のバッファ " + buffer);
            assertEquals(margin + 0.5, buffer, 1e-9);
        }
        assertTrue(ElkGraphMapper.shapeBufferDistance(List.of()) > 0);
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
    void 余白20のラベルを追加してもバッファは4_5のままでラベルだけ事前拡張する() {
        // A・B の余白 4、離れた場所に余白 20 の禁止領域 [600, 0, 40, 40] (06 B-06)
        Node a = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 4);
        Node b = new Node(new NodeId("B"), new Rect(400, 80, 100, 60), 4);
        RoutingRequest without = new RoutingRequest(List.of(a, b), List.of(RoutingFixtures.EDGE_F1), List.of());
        Obstacle far = new Obstacle("far", new Rect(600, 0, 40, 40), 20);
        RoutingRequest with = new RoutingRequest(List.of(a, b, far), List.of(RoutingFixtures.EDGE_F1), List.of());

        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(with, with.edges(), OFFSET);

        assertEquals(4.5, mapped.root().getProperty(LibavoidOptions.SHAPE_BUFFER_DISTANCE));
        assertEquals(4.5, ElkGraphMapper.toElk(without, without.edges(), OFFSET).root()
                .getProperty(LibavoidOptions.SHAPE_BUFFER_DISTANCE), "禁止領域の追加でバッファは変わらない");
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
    void ラベルはバッファが確保する分を差し引いた残りを事前拡張する() {
        // 05 の fixtures: ノードの余白 0 なのでバッファ 0.5。ラベルの余白 4 は 4 だけ事前拡張して渡す
        // (libavoid に渡る矩形は従来の余白込み矩形 [186, 90, 128, 40] と同じ)
        assertEquals(0.5, ElkGraphMapper.shapeBufferDistance(RoutingFixtures.labelCase().shapes()));
        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(RoutingFixtures.labelCase(),
                RoutingFixtures.labelCase().edges(), OFFSET);
        ElkNode label = mapped.root().getChildren().get(2);
        assertEquals(186 + OFFSET, label.getX());
        assertEquals(90 + OFFSET, label.getY());
        assertEquals(128, label.getWidth());
        assertEquals(40, label.getHeight());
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
    void 障害物にないノードの接続点は変換時に拒否する() {
        RouteRequest bad = new RouteRequest(RoutingFixtures.F3, RoutingFixtures.PORT_UNKNOWN_NODE,
                RoutingFixtures.PORT_B);
        RoutingRequest withBad = new RoutingRequest(RoutingFixtures.controlCase().shapes(), List.of(bad), List.of());

        assertThrows(IllegalArgumentException.class, () -> ElkGraphMapper.toElk(withBad, withBad.edges(), OFFSET));
    }

    @Test
    void 接続できない禁止領域を指す接続点は変換時に拒否する() {
        // EndpointValidator を通らずに mapper を呼んだ場合でも、ラベルの ElkNode にポートは作れない
        RouteRequest bad = new RouteRequest(RoutingFixtures.F3, RoutingFixtures.PORT_A, RoutingFixtures.PORT_ON_LABEL);
        RoutingRequest withBad = new RoutingRequest(RoutingFixtures.labelCase().shapes(), List.of(bad), List.of());

        IllegalArgumentException rejection = assertThrows(IllegalArgumentException.class,
                () -> ElkGraphMapper.toElk(withBad, withBad.edges(), OFFSET));
        assertTrue(rejection.getMessage().contains("GTW-001002.label"), rejection.getMessage());
    }

    @Test
    void 経路は最初のセクションから読み平行移動を戻す() {
        RoutingRequest request = RoutingFixtures.labelCase();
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
        RoutingRequest request = RoutingFixtures.labelCase();
        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);

        assertEquals(new ElkGraphMapper.RouteRead.Missing(),
                ElkGraphMapper.readRoute(mapped.edges().get(RoutingFixtures.F1), OFFSET));
    }

    @Test
    void セクションが2つ以上あれば重複として読み取る() {
        // server は全コネクタを 1 回ずつ出力する。2 つ以上は経路探索の失敗ではなくプロトコルの問題 (ADR-0012 決定9)
        RoutingRequest request = RoutingFixtures.labelCase();
        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);
        ElkEdge edge = mapped.edges().get(RoutingFixtures.F1);
        ElkGraphUtil.createEdgeSection(edge).setStartLocation(100 + OFFSET, 110 + OFFSET);
        ElkGraphUtil.createEdgeSection(edge).setStartLocation(100 + OFFSET, 110 + OFFSET);

        assertEquals(new ElkGraphMapper.RouteRead.Duplicated(2), ElkGraphMapper.readRoute(edge, OFFSET));
    }

    @Test
    void 有限でない座標は読み取り時に拒否する() {
        RoutingRequest request = RoutingFixtures.labelCase();
        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);
        ElkEdge edge = mapped.edges().get(RoutingFixtures.F1);
        ElkEdgeSection section = ElkGraphUtil.createEdgeSection(edge);
        section.setStartLocation(100 + OFFSET, 110 + OFFSET);
        section.setEndLocation(Double.NaN, 110 + OFFSET);

        assertThrows(IllegalArgumentException.class, () -> ElkGraphMapper.readRoute(edge, OFFSET));
    }

    @Test
    void 位置のスナップショットはビット単位で違いを報告する() {
        RoutingRequest request = RoutingFixtures.labelCase();
        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);
        ElkGraphMapper.GeometrySnapshot before = mapped.beforeLayout();

        assertTrue(before.differenceFrom(ElkGraphMapper.GeometrySnapshot.of(mapped.root())).isEmpty(), "変わっていなければ空");

        ElkNode label = mapped.root().getChildren().get(2);
        label.setX(label.getX() + 1);
        ElkGraphMapper.Moved moved = before.differenceFrom(ElkGraphMapper.GeometrySnapshot.of(mapped.root())).orElseThrow();
        assertEquals("GTW-001002.label", moved.node().value(), "変わったノードの ID は型付きで返す (理由の文字列に埋め込まない)");
        assertTrue(moved.detail().startsWith("位置・寸法が変わった: "), moved.detail());
        label.setX(label.getX() - 1);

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
}
