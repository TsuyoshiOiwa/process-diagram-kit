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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoutingRequestTest {

    @Test
    void 対照ケースと注釈ありのケースを作れる() {
        RoutingRequest control = RoutingFixtures.controlCase();
        RoutingRequest withAnnotation = RoutingFixtures.annotationCase();

        assertEquals(List.of(RoutingFixtures.NODE_A, RoutingFixtures.NODE_B), control.nodes());
        assertEquals(3, withAnnotation.nodes().size());
        assertEquals(RoutingFixtures.ANNOTATION, withAnnotation.nodes().get(2));
        // 注釈は本体 [190, 94, 120, 32] と余白 4 を別に持ち、禁止領域は従来の ANNOTATION_BOUNDS と一致する
        Node annotation = withAnnotation.nodes().get(2);
        assertEquals(new Rect(190, 94, 120, 32), annotation.body());
        assertEquals(4, annotation.margin());
        assertTrue(annotation.obstacle(), "端点にならない注釈は true の図形");
        assertEquals(RoutingFixtures.ANNOTATION_BOUNDS, annotation.forbidden());
        assertEquals(new Rect(186, 90, 128, 40), RoutingFixtures.ANNOTATION_BOUNDS);
        assertEquals(List.of(RoutingFixtures.EDGE_F1), control.edges());
        assertEquals(List.of(), control.fixedRoutes());
    }

    @Test
    void 図形は1つの型で通過可否はobstacleの真偽で区別できる() {
        List<Node> nodes = RoutingFixtures.annotationCase().nodes();

        assertEquals(List.of(Node.class, Node.class, Node.class), nodes.stream().map(Object::getClass).toList());
        assertEquals("A", nodes.get(0).id().value());
        assertEquals("NOTE-001003", nodes.get(2).id().value());
        assertTrue(nodes.get(0).obstacle() && nodes.get(2).obstacle());
        // 同じ矩形でも obstacle が違えば別の Node
        Node passable = new Node(RoutingFixtures.NODE_ID_A, RoutingFixtures.NODE_A_BODY, 0, false);
        assertFalse(passable.obstacle());
        assertNotEquals(RoutingFixtures.NODE_A, passable);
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
        List<Node> nodes = new ArrayList<>(List.of(RoutingFixtures.NODE_A));
        List<RouteRequest> edges = new ArrayList<>(List.of(RoutingFixtures.EDGE_F1));
        List<FixedRoute> fixed = new ArrayList<>();
        RoutingRequest request = new RoutingRequest(nodes, edges, fixed);
        nodes.clear();
        edges.clear();

        assertEquals(List.of(RoutingFixtures.NODE_A), request.nodes());
        assertEquals(List.of(RoutingFixtures.EDGE_F1), request.edges());
        assertThrows(UnsupportedOperationException.class, () -> request.nodes().clear());
        assertThrows(UnsupportedOperationException.class, () -> request.fixedRoutes().add(null));
    }

    @Test
    void 重複する注釈のIDを拒否する() {
        // 端点にならない true の図形も、図形 ID の名前空間は接続ノードと同じ 1 つ (ADR-0011 決定1)
        assertThrows(IllegalArgumentException.class, () -> new RoutingRequest(
                List.of(RoutingFixtures.ANNOTATION, new Node(RoutingFixtures.ANNOTATION_ID, new Rect(0, 0, 1, 1), 0, true)),
                List.of(), List.of()));
    }

    @Test
    void 重複するノードIDを拒否する() {
        assertThrows(IllegalArgumentException.class, () -> new RoutingRequest(
                List.of(RoutingFixtures.NODE_A, new Node(RoutingFixtures.NODE_ID_A, new Rect(0, 0, 1, 1), 0, true)),
                List.of(), List.of()));
    }

    @Test
    void obstacleの真偽が違っても同じIDを拒否する() {
        // 図形 ID は図形どうしで一意。同じ出現が true / false の 2 つとして同じ要求に入ることはない
        // (要求は障害物集合ごとに分ける。ADR-0021 決定1)
        assertTrue(shapeRejectionMessage(List.of(RoutingFixtures.NODE_A, new Node(new NodeId("A"), new Rect(0, 0, 1, 1), 0, false)))
                .contains("A"));
        assertTrue(shapeRejectionMessage(List.of(new Node(new NodeId("A"), new Rect(0, 0, 1, 1), 0, false), RoutingFixtures.NODE_A))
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
    void 接続先の写像は全ノードを図形の入力順で持つ() {
        Map<NodeId, Node> nodes = RoutingFixtures.samePortCase().nodesById();

        Map<NodeId, Node> expected = new LinkedHashMap<>();
        expected.put(RoutingFixtures.NODE_ID_A, RoutingFixtures.NODE_A);
        expected.put(RoutingFixtures.NODE_ID_B, RoutingFixtures.NODE_B);
        expected.put(RoutingFixtures.NODE_ID_C, RoutingFixtures.NODE_C);
        // 端点にならない注釈 (true) も入る。通過可否は接続可否ではない (ADR-0020 決定1・3)
        expected.put(RoutingFixtures.ANNOTATION_ID, RoutingFixtures.ANNOTATION);
        assertEquals(expected, nodes);
        assertEquals(List.of("A", "B", "C", "NOTE-001003"), nodes.keySet().stream().map(NodeId::value).toList());
        assertThrows(UnsupportedOperationException.class, () -> nodes.put(new NodeId("X"), RoutingFixtures.NODE_A));
    }

    @Test
    void 通過可能なノードも接続先の写像に入る() {
        Node pool = new Node(new NodeId("POOL-001001"), new Rect(-50, 0, 600, 400), 0, false);
        RoutingRequest request = new RoutingRequest(List.of(RoutingFixtures.NODE_A, pool), List.of(), List.of());

        assertEquals(RoutingFixtures.NODE_A, request.nodesById().get(RoutingFixtures.NODE_ID_A));
        assertEquals(pool, request.nodesById().get(new NodeId("POOL-001001")));
        assertEquals(List.of("A", "POOL-001001"), request.nodesById().keySet().stream().map(NodeId::value).toList());
    }

    @Test
    void 空白のIDとnullを拒否する() {
        assertThrows(IllegalArgumentException.class, () -> new EdgeId(" "));
        assertThrows(IllegalArgumentException.class, () -> new NodeId(""));
        assertThrows(NullPointerException.class, () -> new Node(null, new Rect(0, 0, 1, 1), 0, true));
        assertThrows(NullPointerException.class, () -> new Node(new NodeId("A"), null, 0, true));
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
        List<Node> nodes = Arrays.asList(RoutingFixtures.NODE_A, null);
        List<RouteRequest> edges = Arrays.asList(RoutingFixtures.EDGE_F1, null);
        List<FixedRoute> fixedRoutes = Arrays.asList(fixedRoute("F2", 140), null);

        assertThrows(NullPointerException.class, () -> new RoutingRequest(nodes, List.of(), List.of()));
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
    private static String shapeRejectionMessage(List<Node> nodes) {
        return assertThrows(IllegalArgumentException.class,
                () -> new RoutingRequest(nodes, List.of(), List.of())).getMessage();
    }
}
