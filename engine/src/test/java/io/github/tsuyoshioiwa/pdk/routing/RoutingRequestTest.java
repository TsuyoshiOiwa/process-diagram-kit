package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoutingRequestTest {

    @Test
    void 対照ケースとラベルありのケースを作れる() {
        RoutingRequest control = RoutingFixtures.controlCase();
        RoutingRequest withLabel = RoutingFixtures.labelCase();

        assertEquals(List.of(RoutingFixtures.NODE_A, RoutingFixtures.NODE_B), control.shapes());
        assertEquals(3, withLabel.shapes().size());
        assertEquals(RoutingFixtures.LABEL, withLabel.shapes().get(2));
        // ラベルは本体 [190, 94, 120, 32] と余白 4 を別に持ち、禁止領域は従来の LABEL_BOUNDS と一致する
        Obstacle label = (Obstacle) withLabel.shapes().get(2);
        assertEquals(new Rect(190, 94, 120, 32), label.body());
        assertEquals(4, label.margin());
        assertEquals(RoutingFixtures.LABEL_BOUNDS, label.forbidden());
        assertEquals(new Rect(186, 90, 128, 40), RoutingFixtures.LABEL_BOUNDS);
        assertEquals(List.of(RoutingFixtures.EDGE_F1), control.edges());
        assertEquals(List.of(), control.fixedRoutes());
    }

    @Test
    void ノードと禁止領域は同じ図形の一覧に混在できて別の型として区別できる() {
        List<? extends RoutingShape> shapes = RoutingFixtures.labelCase().shapes();

        assertInstanceOf(Node.class, shapes.get(0));
        assertInstanceOf(Obstacle.class, shapes.get(2));
        assertEquals("A", shapes.get(0).diagnosticId());
        assertEquals("GTW-001002.label", shapes.get(2).diagnosticId());
        assertEquals("A", RoutingFixtures.NODE_A.diagnosticId());
        assertEquals("A", RoutingFixtures.NODE_A.id().value());
    }

    @Test
    void 経路は始点と終点で接続点の向きを持つ() {
        RouteRequest edge = RoutingFixtures.EDGE_F1;

        assertEquals(new NodeId("A"), edge.source().nodeId());
        assertEquals(new Point(100, 110), edge.source().position());
        assertEquals(Side.EAST, edge.source().side());
        assertEquals(Side.WEST, edge.target().side());
    }

    @Test
    void 固定経路は自動配線と別に持てる() {
        FixedRoute fixed = new FixedRoute(
                new EdgeId("F2"), Polyline.of(new Point(100, 140), new Point(400, 140)));
        RoutingRequest request = new RoutingRequest(
                List.of(RoutingFixtures.NODE_A, RoutingFixtures.NODE_B),
                List.of(RoutingFixtures.EDGE_F1),
                List.of(fixed));

        assertEquals(List.of(fixed), request.fixedRoutes());
        assertEquals(List.of(RoutingFixtures.EDGE_F1), request.edges());
    }

    @Test
    void リストは不変のコピーを持つ() {
        List<RoutingShape> shapes = new ArrayList<>(List.of(RoutingFixtures.NODE_A));
        List<RouteRequest> edges = new ArrayList<>(List.of(RoutingFixtures.EDGE_F1));
        List<FixedRoute> fixed = new ArrayList<>();
        RoutingRequest request = new RoutingRequest(shapes, edges, fixed);
        shapes.clear();
        edges.clear();

        assertEquals(List.of(RoutingFixtures.NODE_A), request.shapes());
        assertEquals(List.of(RoutingFixtures.EDGE_F1), request.edges());
        assertThrows(UnsupportedOperationException.class, () -> request.shapes().clear());
        assertThrows(UnsupportedOperationException.class, () -> request.fixedRoutes().add(null));
    }

    @Test
    void 重複する障害物IDを拒否する() {
        assertThrows(IllegalArgumentException.class, () -> new RoutingRequest(
                List.of(RoutingFixtures.LABEL, new Obstacle("GTW-001002.label", new Rect(0, 0, 1, 1), 0)),
                List.of(), List.of()));
    }

    @Test
    void 重複するノードIDを拒否する() {
        assertThrows(IllegalArgumentException.class, () -> new RoutingRequest(
                List.of(RoutingFixtures.NODE_A, new Node(new NodeId("A"), new Rect(0, 0, 1, 1), 0)),
                List.of(), List.of()));
    }

    @Test
    void ノードと禁止領域で同じIDを拒否する() {
        // 診断の ID は種類をまたいで 1 つの名前空間。どちらを先に置いても、重複した ID を添えて拒否する
        assertTrue(shapeRejectionMessage(List.of(RoutingFixtures.NODE_A, new Obstacle("A", new Rect(0, 0, 1, 1), 0)))
                .contains("A"));
        assertTrue(shapeRejectionMessage(List.of(new Obstacle("A", new Rect(0, 0, 1, 1), 0), RoutingFixtures.NODE_A))
                .contains("A"));
    }

    @Test
    void 重複するエッジIDを拒否する() {
        RouteRequest sameId = new RouteRequest(RoutingFixtures.F1, RoutingFixtures.PORT_B, RoutingFixtures.PORT_A);

        String message = rejectionMessage(List.of(RoutingFixtures.EDGE_F1, sameId), List.of());

        assertTrue(message.contains("F1"), message);
        assertTrue(message.contains("edges"), message);
    }

    @Test
    void 固定経路内の重複するエッジIDを拒否する() {
        // edges は空なので、F2 は fixedRoutes 内だけで重複している。「両方にある」とは報告しない
        String message = rejectionMessage(List.of(), List.of(fixedRoute("F2", 140), fixedRoute("F2", 160)));

        assertTrue(message.contains("F2"), message);
        assertTrue(message.contains("fixedRoutes"), message);
        assertFalse(message.contains("edges"), message);
    }

    @Test
    void 自動配線と固定経路の両方にあるエッジを拒否する() {
        String message = rejectionMessage(List.of(RoutingFixtures.EDGE_F1), List.of(fixedRoute("F1", 110)));

        assertTrue(message.contains("F1"), message);
        assertTrue(message.contains("edges"), message);
        assertTrue(message.contains("fixedRoutes"), message);
    }

    @Test
    void 同じIDでも発生箇所が異なれば報告も異なる() {
        RouteRequest sameId = new RouteRequest(RoutingFixtures.F1, RoutingFixtures.PORT_B, RoutingFixtures.PORT_A);

        String inEdges = rejectionMessage(List.of(RoutingFixtures.EDGE_F1, sameId), List.of());
        String inFixedRoutes = rejectionMessage(List.of(), List.of(fixedRoute("F1", 140), fixedRoute("F1", 160)));
        String inBoth = rejectionMessage(List.of(RoutingFixtures.EDGE_F1), List.of(fixedRoute("F1", 110)));

        assertNotEquals(inEdges, inFixedRoutes);
        assertNotEquals(inEdges, inBoth);
        assertNotEquals(inFixedRoutes, inBoth);
    }

    @Test
    void 接続先の写像はノードだけを図形の入力順で持つ() {
        Map<NodeId, Node> nodes = RoutingFixtures.samePortCase().nodesById();

        Map<NodeId, Node> expected = new LinkedHashMap<>();
        expected.put(RoutingFixtures.NODE_ID_A, RoutingFixtures.NODE_A);
        expected.put(RoutingFixtures.NODE_ID_B, RoutingFixtures.NODE_B);
        expected.put(RoutingFixtures.NODE_ID_C, RoutingFixtures.NODE_C);
        assertEquals(expected, nodes);
        assertEquals(List.of("A", "B", "C"), nodes.keySet().stream().map(NodeId::value).toList());
        // ラベルは Obstacle なので、ID が同じ文字列でも接続先の写像には入らない
        assertFalse(nodes.containsKey(new NodeId("GTW-001002.label")));
        assertThrows(UnsupportedOperationException.class, () -> nodes.put(new NodeId("X"), RoutingFixtures.NODE_A));
    }

    @Test
    void 空白のIDとnullを拒否する() {
        assertThrows(IllegalArgumentException.class, () -> new EdgeId(" "));
        assertThrows(IllegalArgumentException.class, () -> new NodeId(""));
        assertThrows(IllegalArgumentException.class, () -> new Obstacle("", new Rect(0, 0, 1, 1), 0));
        assertThrows(NullPointerException.class, () -> new Node(null, new Rect(0, 0, 1, 1), 0));
        assertThrows(NullPointerException.class, () -> new Node(new NodeId("A"), null, 0));
        assertThrows(NullPointerException.class, () -> new Endpoint(null, new Point(1, 1), Side.NORTH));
        assertThrows(NullPointerException.class, () -> new Endpoint(new NodeId("A"), new Point(1, 1), null));
    }

    @Test
    void リスト自体がnullなら拒否する() {
        // 例外を投げるのが明示的な検査か List.copyOf かには依存せず、例外の型だけを確認する
        assertThrows(NullPointerException.class, () -> new RoutingRequest(null, List.of(), List.of()));
        assertThrows(NullPointerException.class, () -> new RoutingRequest(List.of(), null, List.of()));
        assertThrows(NullPointerException.class, () -> new RoutingRequest(List.of(), List.of(), null));
    }

    @Test
    void リスト内のnull要素を拒否する() {
        // List.of は null を渡した時点で例外を投げるので、assertThrows の外でリストを作る。
        // ラムダ内ではコンストラクターだけを呼び、例外が対象のリストに起因するように残りの引数は有効にする
        List<RoutingShape> shapes = Arrays.asList(RoutingFixtures.NODE_A, null);
        List<RouteRequest> edges = Arrays.asList(RoutingFixtures.EDGE_F1, null);
        List<FixedRoute> fixedRoutes = Arrays.asList(fixedRoute("F2", 140), null);

        assertThrows(NullPointerException.class, () -> new RoutingRequest(shapes, List.of(), List.of()));
        assertThrows(NullPointerException.class, () -> new RoutingRequest(List.of(), edges, List.of()));
        assertThrows(NullPointerException.class, () -> new RoutingRequest(List.of(), List.of(), fixedRoutes));
    }

    private static FixedRoute fixedRoute(String edgeId, int y) {
        return new FixedRoute(new EdgeId(edgeId), Polyline.of(new Point(100, y), new Point(400, y)));
    }

    /** 図形なしで要求を組み、拒否された場合の例外メッセージを返す。拒否されなければ assertThrows が失敗する。 */
    private static String rejectionMessage(List<RouteRequest> edges, List<FixedRoute> fixedRoutes) {
        return assertThrows(IllegalArgumentException.class,
                () -> new RoutingRequest(List.of(), edges, fixedRoutes)).getMessage();
    }

    /** 図形だけの要求を組み、拒否された場合の例外メッセージを返す。 */
    private static String shapeRejectionMessage(List<RoutingShape> shapes) {
        return assertThrows(IllegalArgumentException.class,
                () -> new RoutingRequest(shapes, List.of(), List.of())).getMessage();
    }
}
