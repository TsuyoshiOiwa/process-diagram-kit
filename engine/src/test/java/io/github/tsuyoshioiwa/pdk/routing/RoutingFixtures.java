package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;

import java.util.List;

/** pdk-engine-dev スキルが定める PoC のテストデータ。左上原点、単位はpx。矩形は [x, y, 幅, 高さ]。 */
public final class RoutingFixtures {

    public static final NodeId NODE_A = new NodeId("A");
    public static final NodeId NODE_B = new NodeId("B");
    public static final NodeId NODE_C = new NodeId("C");

    /** A: [0, 80, 100, 60] */
    public static final Obstacle OBSTACLE_A = new Obstacle("A", new Rect(0, 80, 100, 60));
    /** B: [400, 80, 100, 60] */
    public static final Obstacle OBSTACLE_B = new Obstacle("B", new Rect(400, 80, 100, 60));
    /** C: [400, 300, 100, 60]。同一ポートから出る別の辺の接続先に使う。 */
    public static final Obstacle OBSTACLE_C = new Obstacle("C", new Rect(400, 300, 100, 60));

    /** Gateway の外部ラベル「公開可否判断」[190, 94, 120, 32] に余白 4 を加えた禁止領域 [186, 90, 128, 40]。 */
    public static final Rect LABEL_BOUNDS = new Rect(186, 90, 128, 40);
    public static final Obstacle LABEL = new Obstacle("GTW-001002.label", LABEL_BOUNDS);

    /** A と B の間を完全に塞ぐ壁 [100, 80, 300, 60]。2 つの接続点はこの壁の左端・右端に載る。 */
    public static final Obstacle WALL = new Obstacle("GTW-001002.wall", new Rect(100, 80, 300, 60));

    public static final EdgeId F1 = new EdgeId("F1");
    public static final EdgeId F2 = new EdgeId("F2");
    public static final EdgeId F3 = new EdgeId("F3");

    /** A の右側の接続点 (100, 110)。 */
    public static final Endpoint PORT_A = new Endpoint(NODE_A, new Point(100, 110), Side.EAST);
    /** B の左側の接続点 (400, 110)。 */
    public static final Endpoint PORT_B = new Endpoint(NODE_B, new Point(400, 110), Side.WEST);
    /** C の上側の接続点 (450, 300)。 */
    public static final Endpoint PORT_C_NORTH = new Endpoint(NODE_C, new Point(450, 300), Side.NORTH);

    /** A の EAST 辺から外れた接続点 (100, 60)。ノード A の上端は y = 80。 */
    public static final Endpoint PORT_A_OFF_EDGE = new Endpoint(NODE_A, new Point(100, 60), Side.EAST);
    /** 障害物に存在しないノード Z の接続点。 */
    public static final Endpoint PORT_UNKNOWN_NODE = new Endpoint(new NodeId("Z"), new Point(10, 10), Side.EAST);

    public static final RouteRequest EDGE_F1 = new RouteRequest(F1, PORT_A, PORT_B);
    /** F1 と同じ接続点 (A の右側) から C の上側へ出る辺。 */
    public static final RouteRequest EDGE_F2_FROM_SAME_PORT = new RouteRequest(F2, PORT_A, PORT_C_NORTH);
    public static final RouteRequest EDGE_F3_OFF_EDGE = new RouteRequest(F3, PORT_A_OFF_EDGE, PORT_B);
    public static final RouteRequest EDGE_F3_UNKNOWN_NODE = new RouteRequest(F3, PORT_A, PORT_UNKNOWN_NODE);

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

    /** 同一ポート (A の右側) から 2 本出るケース。F1 は B へ、F2 は C へ。ラベルあり。 */
    public static RoutingRequest samePortCase() {
        return new RoutingRequest(List.of(OBSTACLE_A, OBSTACLE_B, OBSTACLE_C, LABEL),
                List.of(EDGE_F1, EDGE_F2_FROM_SAME_PORT), List.of());
    }

    /** {@link #samePortCase()} の辺の入力順を入れ替えたもの。 */
    public static RoutingRequest samePortCaseReversedEdges() {
        return new RoutingRequest(List.of(OBSTACLE_A, OBSTACLE_B, OBSTACLE_C, LABEL),
                List.of(EDGE_F2_FROM_SAME_PORT, EDGE_F1), List.of());
    }

    /** 壁が A・B の間を完全に塞ぎ、障害物を避けた経路が存在しないケース。 */
    public static RoutingRequest unsatisfiableCase() {
        return new RoutingRequest(List.of(OBSTACLE_A, OBSTACLE_B, WALL), List.of(EDGE_F1), List.of());
    }

    /** F1 は正常、F3 の接続元が A の EAST 辺上にないケース。 */
    public static RoutingRequest oneInvalidEndpointCase() {
        return new RoutingRequest(List.of(OBSTACLE_A, OBSTACLE_B),
                List.of(EDGE_F1, EDGE_F3_OFF_EDGE), List.of());
    }

    /** 自動配線する辺がなく、固定経路だけのケース。 */
    public static RoutingRequest fixedRoutesOnlyCase() {
        FixedRoute fixed = new FixedRoute(F1, Polyline.of(new Point(100, 110), new Point(400, 110)));
        return new RoutingRequest(List.of(OBSTACLE_A, OBSTACLE_B), List.of(), List.of(fixed));
    }

    /** 直線が原点 (0, 0) を通るケース。ELK が原点に置くダミーノードの影響を見る。 */
    public static RoutingRequest originCase() {
        Obstacle left = new Obstacle("L", new Rect(-100, -10, 80, 20));
        Obstacle right = new Obstacle("R", new Rect(20, -10, 80, 20));
        Endpoint from = new Endpoint(new NodeId("L"), new Point(-20, 0), Side.EAST);
        Endpoint to = new Endpoint(new NodeId("R"), new Point(20, 0), Side.WEST);
        return new RoutingRequest(List.of(left, right), List.of(new RouteRequest(F1, from, to)), List.of());
    }
}
