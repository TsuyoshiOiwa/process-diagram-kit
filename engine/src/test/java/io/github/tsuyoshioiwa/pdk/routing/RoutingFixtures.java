package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;

import java.util.List;

/**
 * pdk-engine-dev スキルが定める PoC のテストデータ。左上原点、単位はpx。矩形は [x, y, 幅, 高さ]。
 * 図形は本体 {@code body} と余白 {@code margin} を別に持つ (ADR-0006 決定2)。余白は矩形に加算しない。
 * 図形はすべて {@link Node} で、{@code obstacle} がこの要求で禁止領域を作るかどうかを表す (ADR-0020 決定3)。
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

    /** A (辺の端点になるノード)。本体 [0, 80, 100, 60]、余白 0、通過禁止。 */
    public static final Node NODE_A = new Node(NODE_ID_A, NODE_A_BODY, 0, true);
    /** B (辺の端点になるノード)。本体 [400, 80, 100, 60]、余白 0、通過禁止。 */
    public static final Node NODE_B = new Node(NODE_ID_B, NODE_B_BODY, 0, true);
    /** C (辺の端点になるノード)。本体 [400, 300, 100, 60]、余白 0、通過禁止。同一ポートから出る別の辺の接続先に使う。 */
    public static final Node NODE_C = new Node(NODE_ID_C, NODE_C_BODY, 0, true);

    /**
     * 注釈 (端点にならない true の図形) の本体 [190, 94, 120, 32]。PoC のテストデータと同じ位置・寸法。
     * ラベルは障害物にならない (ADR-0019 決定1) ので、回避の試験には注釈を使う (ADR-0018 決定2 の例)。
     */
    public static final Rect ANNOTATION_BODY = new Rect(190, 94, 120, 32);
    /** 注釈の余白。上下左右に各 4px。 */
    public static final double ANNOTATION_MARGIN = 4;
    /** 注釈の ID。 */
    public static final NodeId ANNOTATION_ID = new NodeId("NOTE-001003");
    /** 注釈 (端点にならない true の図形)。本体 [190, 94, 120, 32]、余白 4、通過禁止。 */
    public static final Node ANNOTATION = new Node(ANNOTATION_ID, ANNOTATION_BODY, ANNOTATION_MARGIN, true);
    /** 注釈の禁止領域 (forbidden() と等しい)。[186, 90, 128, 40]。X は 186〜314、Y は 90〜130。 */
    public static final Rect ANNOTATION_BOUNDS = ANNOTATION.forbidden();

    /**
     * A と B の間を完全に塞ぐ壁 [100, 80, 300, 60]。2 つの接続点はこの壁の左端・右端に載る。余白 0、通過禁止。
     * 端点にならない true の図形。
     */
    public static final Node WALL = new Node(new NodeId("GTW-001002.wall"), new Rect(100, 80, 300, 60), 0, true);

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
    /**
     * 注釈の本体の WEST 辺上の接続点 (190, 110)。注釈の左端は x = 190。どのノードも接続点を持てるので、
     * この辺は配線できる (ADR-0020 決定1)。
     */
    public static final Endpoint PORT_ANNOTATION_WEST = new Endpoint(ANNOTATION_ID, new Point(190, 110), Side.WEST);
    /**
     * 注釈を指すが、点が注釈の本体の WEST 辺 (x = 190) 上にない接続点 (186, 110)。186 は余白込みの左端。
     * 通過可否にかかわらず辺上の判定は行うので、この辺は INVALID_ENDPOINT になる。
     */
    public static final Endpoint PORT_ANNOTATION_OFF_EDGE = new Endpoint(ANNOTATION_ID, new Point(186, 110), Side.WEST);

    public static final RouteRequest EDGE_F1 = new RouteRequest(F1, PORT_A, PORT_B);
    /** F1 と同じ接続点 (A の右側) から C の上側へ出る辺。 */
    public static final RouteRequest EDGE_F2_FROM_SAME_PORT = new RouteRequest(F2, PORT_A, PORT_C_NORTH);
    public static final RouteRequest EDGE_F3_OFF_EDGE = new RouteRequest(F3, PORT_A_OFF_EDGE, PORT_B);
    public static final RouteRequest EDGE_F3_UNKNOWN_NODE = new RouteRequest(F3, PORT_A, PORT_UNKNOWN_NODE);
    /** A から注釈への辺。注釈の本体の WEST 辺上の接続点なので配線できる。 */
    public static final RouteRequest EDGE_F3_TO_ANNOTATION = new RouteRequest(F3, PORT_A, PORT_ANNOTATION_WEST);
    /** A から注釈への辺。接続先が注釈の本体の WEST 辺上にないので INVALID_ENDPOINT になる。 */
    public static final RouteRequest EDGE_F3_TO_ANNOTATION_OFF_EDGE = new RouteRequest(F3, PORT_A, PORT_ANNOTATION_OFF_EDGE);

    private RoutingFixtures() {
    }

    /** 障害物なしの対照ケース。ノード A・B だけ。 */
    public static RoutingRequest controlCase() {
        return new RoutingRequest(List.of(NODE_A, NODE_B), List.of(EDGE_F1), List.of());
    }

    /** 注釈を独立した (端点にならない) 障害物にしたケース。 */
    public static RoutingRequest annotationCase() {
        return new RoutingRequest(List.of(NODE_A, NODE_B, ANNOTATION), List.of(EDGE_F1), List.of());
    }

    /** 同一ポート (A の右側) から 2 本出るケース。F1 は B へ、F2 は C へ。注釈あり。 */
    public static RoutingRequest samePortCase() {
        return new RoutingRequest(List.of(NODE_A, NODE_B, NODE_C, ANNOTATION),
                List.of(EDGE_F1, EDGE_F2_FROM_SAME_PORT), List.of());
    }

    /** {@link #samePortCase()} の辺の入力順を入れ替えたもの。 */
    public static RoutingRequest samePortCaseReversedEdges() {
        return new RoutingRequest(List.of(NODE_A, NODE_B, NODE_C, ANNOTATION),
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
        Node left = new Node(new NodeId("L"), new Rect(-100, -10, 80, 20), 0, true);
        Node right = new Node(new NodeId("R"), new Rect(20, -10, 80, 20), 0, true);
        Endpoint from = new Endpoint(new NodeId("L"), new Point(-20, 0), Side.EAST);
        Endpoint to = new Endpoint(new NodeId("R"), new Point(20, 0), Side.WEST);
        return new RoutingRequest(List.of(left, right), List.of(new RouteRequest(F1, from, to)), List.of());
    }
}
