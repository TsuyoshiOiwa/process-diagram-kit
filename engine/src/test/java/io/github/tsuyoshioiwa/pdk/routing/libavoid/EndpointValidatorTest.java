package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.Obstacle;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFixtures;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link EndpointValidator}。接続点はノードの本体の辺上になければならず、余白の外周は本体の辺ではない
 * (ADR-0006 決定2。06 A-01、A-02)。
 */
class EndpointValidatorTest {

    /** A の本体 [0, 80, 100, 60] に余白 4 を加えると [-4, 76, 108, 68]。右端は 104、上端は 76。 */
    private static final Rect BODY = new Rect(0, 80, 100, 60);
    private static final NodeId ID = new NodeId("A");

    @Test
    void 余白4のノードでも本体の辺上の接続点は受理する() {
        Node node = new Node(ID, BODY, 4);
        RoutingRequest request = new RoutingRequest(List.of(node), List.of(), List.of());

        assertTrue(validate(request, ID, 100, 110, Side.EAST).isEmpty(), "右端 x = 100");
        assertTrue(validate(request, ID, 100, 80, Side.NORTH).isEmpty(), "上端 y = 80 (角)");
        assertTrue(validate(request, ID, 50, 140, Side.SOUTH).isEmpty(), "下端 y = 140");
        assertTrue(validate(request, ID, 0, 110, Side.WEST).isEmpty(), "左端 x = 0");
    }

    @Test
    void 余白の外周は本体の辺と誤認しない() {
        // 変更前は余白を加えた矩形を渡していたので、本体の辺上の正しい接続点が 4px ずれて弾かれていた
        Node node = new Node(ID, BODY, 4);
        RoutingRequest request = new RoutingRequest(List.of(node), List.of(), List.of());

        String east = validate(request, ID, 104, 110, Side.EAST).orElseThrow();
        String west = validate(request, ID, -4, 110, Side.WEST).orElseThrow();
        String north = validate(request, ID, 50, 76, Side.NORTH).orElseThrow();
        String south = validate(request, ID, 50, 144, Side.SOUTH).orElseThrow();

        for (String reason : List.of(east, west, north, south)) {
            assertTrue(reason.contains("辺上にない"), reason);
            assertTrue(reason.contains("Rect[x=0.0, y=80.0, width=100.0, height=60.0]"), "本体の矩形を理由に出す: " + reason);
            assertFalse(reason.contains("Rect[x=-4.0"), "余白込みの矩形を出さない: " + reason);
        }
    }

    @Test
    void 余白の外周より外側に置いた接続点の指定辺は弾く() {
        Node node = new Node(ID, BODY, 4);
        RoutingRequest request = new RoutingRequest(List.of(node), List.of(), List.of());

        // EAST と指定したのに、x は余白の外周 (104) よりさらに外側
        assertTrue(validate(request, ID, 105, 110, Side.EAST).isPresent());
        // EAST 辺の範囲 (y は 80〜140) の外
        assertTrue(validate(request, ID, 100, 144, Side.EAST).isPresent(), "余白の外周の角。本体の EAST 辺上ではない");
        // 本体の辺上にあっても向きが違えば弾く
        assertTrue(validate(request, ID, 100, 110, Side.SOUTH).isPresent());
    }

    @Test
    void 余白が小数でも本体の辺で判定する() {
        Node node = new Node(ID, BODY, 0.25);
        RoutingRequest request = new RoutingRequest(List.of(node), List.of(), List.of());

        assertTrue(validate(request, ID, 100, 110, Side.EAST).isEmpty());
        assertTrue(validate(request, ID, 100.25, 110, Side.EAST).isPresent(), "余白の外周は本体の辺ではない");
    }

    @Test
    void 余白0のノードは従来どおり本体の辺で判定する() {
        RoutingRequest request = RoutingFixtures.controlCase();

        assertTrue(validate(request, RoutingFixtures.NODE_ID_A, 100, 110, Side.EAST).isEmpty());
        assertTrue(validate(request, RoutingFixtures.NODE_ID_A, 100, 60, Side.EAST).isPresent());
    }

    @Test
    void 許容誤差内のずれは受理する() {
        Node node = new Node(ID, BODY, 4);
        RoutingRequest request = new RoutingRequest(List.of(node), List.of(), List.of());

        assertTrue(validate(request, ID, 100 + 5e-7, 110, Side.EAST).isEmpty(), "1e-6 未満");
        assertTrue(validate(request, ID, 100 + 5e-5, 110, Side.EAST).isPresent(), "1e-6 を超える");
    }

    private static Optional<String> validate(RoutingRequest request, NodeId nodeId, double x, double y, Side side) {
        Endpoint endpoint = new Endpoint(nodeId, new Point(x, y), side);
        return EndpointValidator.validate(endpoint, request.nodesById(), request.shapes());
    }
}
