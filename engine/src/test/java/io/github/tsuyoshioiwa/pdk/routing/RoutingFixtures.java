package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;

import java.util.List;

/**
 * pdk-engine-dev スキルが定める PoC のテストデータ。左上原点、単位はpx。矩形は [x, y, 幅, 高さ]。
 * 図形は本体 {@code body} と余白 {@code margin} を別に持つ (ADR-0006 決定2)。余白は矩形に加算しない。
 */
public final class RoutingFixtures {

    public static final NodeId NODE_ID_A = new NodeId("A");
    public static final NodeId NODE_ID_B = new NodeId("B");
    public static final NodeId NODE_ID_C = new NodeId("C");

    /** A の本体: [0, 80, 100, 60] */
    public static final Rect NODE_A_BODY = new Rect(0, 80, 100, 60);
    /** B の本体: [400, 80, 100, 60] */
    public static final Rect NODE_B_BODY = new Rect(400, 80, 100, 60);
    /** C の本体: [400, 300, 100, 60] */
    public static final Rect NODE_C_BODY = new Rect(400, 300, 100, 60);

    /** A (接続できるノード)。本体 [0, 80, 100, 60]、余白 0。 */
    public static final Node NODE_A = new Node(NODE_ID_A, NODE_A_BODY, 0);
    /** B (接続できるノード)。本体 [400, 80, 100, 60]、余白 0。 */
    public static final Node NODE_B = new Node(NODE_ID_B, NODE_B_BODY, 0);
    /** C (接続できるノード)。本体 [400, 300, 100, 60]、余白 0。同一ポートから出る別の辺の接続先に使う。 */
    public static final Node NODE_C = new Node(NODE_ID_C, NODE_C_BODY, 0);

    /** Gateway の外部ラベル「公開可否判断」の本体 [190, 94, 120, 32]。 */
    public static final Rect LABEL_BODY = new Rect(190, 94, 120, 32);
    /** ラベルの余白。上下左右に各 4px。 */
    public static final double LABEL_MARGIN = 4;
    /** ラベル (接続できない禁止領域)。本体 [190, 94, 120, 32]、余白 4。 */
    public static final Obstacle LABEL = new Obstacle("GTW-001002.label", LABEL_BODY, LABEL_MARGIN);
    /** ラベルの禁止領域 (forbidden() と等しい)。[186, 90, 128, 40]。X は 186〜314、Y は 90〜130。 */
    public static final Rect LABEL_BOUNDS = LABEL.forbidden();

    /** A と B の間を完全に塞ぐ壁 [100, 80, 300, 60]。2 つの接続点はこの壁の左端・右端に載る。余白 0。 */
    public static final Obstacle WALL = new Obstacle("GTW-001002.wall", new Rect(100, 80, 300, 60), 0);

    public static final EdgeId F1 = new EdgeId("F1");
    public static final EdgeId F2 = new EdgeId("F2");
    public static final EdgeId F3 = new EdgeId("F3");

    /** A の右側の接続点 (100, 110)。 */
    public static final Endpoint PORT_A = new Endpoint(NODE_ID_A, new Point(100, 110), Side.EAST);
    /** B の左側の接続点 (400, 110)。 */
    public static final Endpoint PORT_B = new Endpoint(NODE_ID_B, new Point(400, 110), Side.WEST);
    /** C の上側の接続点 (450, 300)。 */
    public static final Endpoint PORT_C_NORTH = new Endpoint(NODE_ID_C, new Point(450, 300), Side.NORTH);

    /** A の EAST 辺から外れた接続点 (100, 60)。ノード A の上端は y = 80。 */
    public static final Endpoint PORT_A_OFF_EDGE = new Endpoint(NODE_ID_A, new Point(100, 60), Side.EAST);
    /** 図形に存在しないノード Z の接続点。 */
    public static final Endpoint PORT_UNKNOWN_NODE = new Endpoint(new NodeId("Z"), new Point(10, 10), Side.EAST);
    /** ラベル (接続できない禁止領域) の WEST 辺上の点を接続先にした接続点。ラベルの左端は x = 186。 */
    public static final Endpoint PORT_ON_LABEL = new Endpoint(new NodeId("GTW-001002.label"), new Point(186, 110), Side.WEST);
    /** ラベルを指し、点もラベルの WEST 辺上にない接続点 (190, 110)。 */
    public static final Endpoint PORT_ON_LABEL_OFF_EDGE = new Endpoint(new NodeId("GTW-001002.label"), new Point(190, 110), Side.WEST);

    public static final RouteRequest EDGE_F1 = new RouteRequest(F1, PORT_A, PORT_B);
    /** F1 と同じ接続点 (A の右側) から C の上側へ出る辺。 */
    public static final RouteRequest EDGE_F2_FROM_SAME_PORT = new RouteRequest(F2, PORT_A, PORT_C_NORTH);
    public static final RouteRequest EDGE_F3_OFF_EDGE = new RouteRequest(F3, PORT_A_OFF_EDGE, PORT_B);
    public static final RouteRequest EDGE_F3_UNKNOWN_NODE = new RouteRequest(F3, PORT_A, PORT_UNKNOWN_NODE);
    /** A からラベルへの辺。ラベルは接続できないので、この辺は INVALID_ENDPOINT になる。 */
    public static final RouteRequest EDGE_F3_TO_LABEL = new RouteRequest(F3, PORT_A, PORT_ON_LABEL);

    private RoutingFixtures() {
    }

    /** 障害物なしの対照ケース。ノード A・B だけ。 */
    public static RoutingRequest controlCase() {
        return new RoutingRequest(List.of(NODE_A, NODE_B), List.of(EDGE_F1), List.of());
    }

    /** ラベルを独立した非接続の障害物にしたケース。 */
    public static RoutingRequest labelCase() {
        return new RoutingRequest(List.of(NODE_A, NODE_B, LABEL), List.of(EDGE_F1), List.of());
    }

    /** 同一ポート (A の右側) から 2 本出るケース。F1 は B へ、F2 は C へ。ラベルあり。 */
    public static RoutingRequest samePortCase() {
        return new RoutingRequest(List.of(NODE_A, NODE_B, NODE_C, LABEL),
                List.of(EDGE_F1, EDGE_F2_FROM_SAME_PORT), List.of());
    }

    /** {@link #samePortCase()} の辺の入力順を入れ替えたもの。 */
    public static RoutingRequest samePortCaseReversedEdges() {
        return new RoutingRequest(List.of(NODE_A, NODE_B, NODE_C, LABEL),
                List.of(EDGE_F2_FROM_SAME_PORT, EDGE_F1), List.of());
    }

    /** 壁が A・B の間を完全に塞ぎ、障害物を避けた経路が存在しないケース。 */
    public static RoutingRequest unsatisfiableCase() {
        return new RoutingRequest(List.of(NODE_A, NODE_B, WALL), List.of(EDGE_F1), List.of());
    }

    /** F1 は正常、F3 の接続元が A の EAST 辺上にないケース。 */
    public static RoutingRequest oneInvalidEndpointCase() {
        return new RoutingRequest(List.of(NODE_A, NODE_B),
                List.of(EDGE_F1, EDGE_F3_OFF_EDGE), List.of());
    }

    /** 自動配線する辺がなく、固定経路だけのケース。 */
    public static RoutingRequest fixedRoutesOnlyCase() {
        FixedRoute fixed = new FixedRoute(F1, Polyline.of(new Point(100, 110), new Point(400, 110)));
        return new RoutingRequest(List.of(NODE_A, NODE_B), List.of(), List.of(fixed));
    }

    /** 直線が原点 (0, 0) を通るケース。ELK が原点に置くダミーノードの影響を見る。 */
    public static RoutingRequest originCase() {
        Node left = new Node(new NodeId("L"), new Rect(-100, -10, 80, 20), 0);
        Node right = new Node(new NodeId("R"), new Rect(20, -10, 80, 20), 0);
        Endpoint from = new Endpoint(new NodeId("L"), new Point(-20, 0), Side.EAST);
        Endpoint to = new Endpoint(new NodeId("R"), new Point(20, 0), Side.WEST);
        return new RoutingRequest(List.of(left, right), List.of(new RouteRequest(F1, from, to)), List.of());
    }
}
