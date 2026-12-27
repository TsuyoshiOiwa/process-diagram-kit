package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RoutingRequestTest {

    @Test
    void 対照ケースとラベルありのケースを作れる() {
        RoutingRequest control = RoutingFixtures.controlCase();
        RoutingRequest withLabel = RoutingFixtures.labelCase();

        assertEquals(List.of(RoutingFixtures.OBSTACLE_A, RoutingFixtures.OBSTACLE_B), control.obstacles());
        assertEquals(3, withLabel.obstacles().size());
        assertEquals(new Rect(186, 90, 128, 40), withLabel.obstacles().get(2).bounds());
        assertEquals(List.of(RoutingFixtures.EDGE_F1), control.edges());
        assertEquals(List.of(), control.fixedRoutes());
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
                List.of(RoutingFixtures.OBSTACLE_A, RoutingFixtures.OBSTACLE_B),
                List.of(RoutingFixtures.EDGE_F1),
                List.of(fixed));

        assertEquals(List.of(fixed), request.fixedRoutes());
        assertEquals(List.of(RoutingFixtures.EDGE_F1), request.edges());
    }

    @Test
    void リストは不変のコピーを持つ() {
        List<Obstacle> obstacles = new ArrayList<>(List.of(RoutingFixtures.OBSTACLE_A));
        List<RouteRequest> edges = new ArrayList<>(List.of(RoutingFixtures.EDGE_F1));
        List<FixedRoute> fixed = new ArrayList<>();
        RoutingRequest request = new RoutingRequest(obstacles, edges, fixed);
        obstacles.clear();
        edges.clear();

        assertEquals(List.of(RoutingFixtures.OBSTACLE_A), request.obstacles());
        assertEquals(List.of(RoutingFixtures.EDGE_F1), request.edges());
        assertThrows(UnsupportedOperationException.class, () -> request.obstacles().clear());
        assertThrows(UnsupportedOperationException.class, () -> request.fixedRoutes().add(null));
    }

    @Test
    void 重複する障害物IDを拒否する() {
        assertThrows(IllegalArgumentException.class, () -> new RoutingRequest(
                List.of(RoutingFixtures.OBSTACLE_A, new Obstacle("A", new Rect(0, 0, 1, 1))),
                List.of(), List.of()));
    }

    @Test
    void 重複するエッジIDを拒否する() {
        RouteRequest sameId = new RouteRequest(RoutingFixtures.F1, RoutingFixtures.PORT_B, RoutingFixtures.PORT_A);

        assertThrows(IllegalArgumentException.class, () -> new RoutingRequest(
                List.of(), List.of(RoutingFixtures.EDGE_F1, sameId), List.of()));
    }

    @Test
    void 自動配線と固定経路の両方にあるエッジを拒否する() {
        FixedRoute alsoFixed = new FixedRoute(
                RoutingFixtures.F1, Polyline.of(new Point(100, 110), new Point(400, 110)));

        assertThrows(IllegalArgumentException.class, () -> new RoutingRequest(
                List.of(), List.of(RoutingFixtures.EDGE_F1), List.of(alsoFixed)));
    }

    @Test
    void 空白のIDとnullを拒否する() {
        assertThrows(IllegalArgumentException.class, () -> new EdgeId(" "));
        assertThrows(IllegalArgumentException.class, () -> new NodeId(""));
        assertThrows(IllegalArgumentException.class, () -> new Obstacle("", new Rect(0, 0, 1, 1)));
        assertThrows(NullPointerException.class, () -> new RoutingRequest(null, List.of(), List.of()));
        assertThrows(NullPointerException.class,
                () -> new RoutingRequest(List.of(RoutingFixtures.OBSTACLE_A, null), List.of(), List.of()));
        assertThrows(NullPointerException.class, () -> new Endpoint(null, new Point(1, 1), Side.NORTH));
        assertThrows(NullPointerException.class, () -> new Endpoint(new NodeId("A"), new Point(1, 1), null));
    }
}
