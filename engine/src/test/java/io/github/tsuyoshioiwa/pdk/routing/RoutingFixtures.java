package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;

import java.util.List;

/** pdk-engine-dev スキルが定める PoC のテストデータ。左上原点、単位はpx。 */
public final class RoutingFixtures {

    public static final NodeId NODE_A = new NodeId("A");
    public static final NodeId NODE_B = new NodeId("B");

    /** A: [0, 80, 100, 60] */
    public static final Obstacle OBSTACLE_A = new Obstacle("A", new Rect(0, 80, 100, 60));
    /** B: [400, 80, 100, 60] */
    public static final Obstacle OBSTACLE_B = new Obstacle("B", new Rect(400, 80, 100, 60));

    /** Gateway の外部ラベル「公開可否判断」[190, 94, 120, 32] に余白 4 を加えた禁止領域。 */
    public static final Obstacle LABEL = new Obstacle("GTW-001002.label", new Rect(190, 94, 120, 32).expand(4));

    public static final EdgeId F1 = new EdgeId("F1");

    /** A の右側の接続点 (100, 110)。 */
    public static final Endpoint PORT_A = new Endpoint(NODE_A, new Point(100, 110), Side.EAST);
    /** B の左側の接続点 (400, 110)。 */
    public static final Endpoint PORT_B = new Endpoint(NODE_B, new Point(400, 110), Side.WEST);

    public static final RouteRequest EDGE_F1 = new RouteRequest(F1, PORT_A, PORT_B);

    private RoutingFixtures() {
    }

    /** 障害物なしの対照ケース。ノード A・B だけ。 */
    public static RoutingRequest controlCase() {
        return new RoutingRequest(List.of(OBSTACLE_A, OBSTACLE_B), List.of(EDGE_F1), List.of());
    }

    /** ラベルを独立した非接続の障害物にしたケース。 */
    public static RoutingRequest labelCase() {
        return new RoutingRequest(List.of(OBSTACLE_A, OBSTACLE_B, LABEL), List.of(EDGE_F1), List.of());
    }
}
