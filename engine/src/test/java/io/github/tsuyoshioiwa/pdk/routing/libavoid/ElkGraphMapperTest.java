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
    void 接続可ノードは本体を渡しポートは本体の辺に置く_禁止領域は余白込みで渡す() {
        // 余白 4 の A・B と、余白 20 の禁止領域 [600, 0, 40, 40]
        Node a = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 4);
        Node b = new Node(new NodeId("B"), new Rect(400, 80, 100, 60), 4);
        Obstacle far = new Obstacle("far", new Rect(600, 0, 40, 40), 20);
        RoutingRequest request = new RoutingRequest(List.of(a, b, far), List.of(RoutingFixtures.EDGE_F1), List.of());

        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);

        ElkNode elkA = mapped.root().getChildren().get(0);
        assertEquals(0 + OFFSET, elkA.getX(), "ノードは本体を渡す。余白込み矩形 [-4, 76, 108, 68] ではない");
        assertEquals(80 + OFFSET, elkA.getY());
        assertEquals(100, elkA.getWidth());
        assertEquals(60, elkA.getHeight());
        assertEquals(100, elkA.getPorts().get(0).getX(), "ポートは本体の右端");
        assertEquals(30, elkA.getPorts().get(0).getY());
        ElkNode elkFar = mapped.root().getChildren().get(2);
        assertEquals(580 + OFFSET, elkFar.getX(), "禁止領域は余白込み");
        assertEquals(-20 + OFFSET, elkFar.getY());
        assertEquals(80, elkFar.getWidth());
        assertEquals(80, elkFar.getHeight());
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

        Optional<Polyline> route = ElkGraphMapper.readRoute(edge, OFFSET);

        assertEquals(Optional.of(Polyline.of(new Point(100, 110), new Point(143, 110), new Point(400, 110))), route);
    }

    @Test
    void セクションがなければ空() {
        RoutingRequest request = RoutingFixtures.labelCase();
        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, request.edges(), OFFSET);

        assertTrue(ElkGraphMapper.readRoute(mapped.edges().get(RoutingFixtures.F1), OFFSET).isEmpty());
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
        assertTrue(before.differenceFrom(ElkGraphMapper.GeometrySnapshot.of(mapped.root())).orElseThrow()
                .contains("GTW-001002.label"));
        label.setX(label.getX() - 1);

        ElkPort portB = mapped.root().getChildren().get(1).getPorts().get(0);
        portB.setX(-0.0);
        assertTrue(before.differenceFrom(ElkGraphMapper.GeometrySnapshot.of(mapped.root())).orElseThrow()
                .contains("ポート"), "0.0 と -0.0 の違いも検出する");
        portB.setX(0.0);

        mapped.root().getChildren().get(1).getPorts().clear();
        assertTrue(before.differenceFrom(ElkGraphMapper.GeometrySnapshot.of(mapped.root())).orElseThrow().contains("ポート数"));
    }
}
