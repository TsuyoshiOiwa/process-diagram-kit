package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFixtures;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link EndpointValidator}。接続点はノードの本体の辺上になければならず、余白の外周は本体の辺ではない
 * (ADR-0006 決定2。06 A-01、A-02)。通過可否 ({@code Node.obstacle()}) は判定に影響しない (ADR-0020 決定3)。
 */
class EndpointValidatorTest {

    /** A の本体 [0, 80, 100, 60] に余白 4 を加えると [-4, 76, 108, 68]。右端は 104、上端は 76。 */
    private static final Rect BODY = new Rect(0, 80, 100, 60);
    private static final NodeId ID = new NodeId("A");

    @Test
    void 余白4のノードでも本体の辺上の接続点は受理する() {
        Node node = new Node(ID, BODY, 4, true);
        RoutingRequest request = new RoutingRequest(List.of(node), List.of(), List.of());

        assertTrue(validate(request, ID, 100, 110, Side.EAST).isEmpty(), "右端 x = 100");
        assertTrue(validate(request, ID, 100, 80, Side.NORTH).isEmpty(), "上端 y = 80 (角)");
        assertTrue(validate(request, ID, 50, 140, Side.SOUTH).isEmpty(), "下端 y = 140");
        assertTrue(validate(request, ID, 0, 110, Side.WEST).isEmpty(), "左端 x = 0");
    }

    @Test
    void 余白の外周は本体の辺と誤認しない() {
        // 変更前は余白を加えた矩形を渡していたので、本体の辺上の正しい接続点が 4px ずれて弾かれていた
        Node node = new Node(ID, BODY, 4, true);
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
        Node node = new Node(ID, BODY, 4, true);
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
        Node node = new Node(ID, BODY, 0.25, true);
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
        Node node = new Node(ID, BODY, 4, true);
        RoutingRequest request = new RoutingRequest(List.of(node), List.of(), List.of());

        assertTrue(validate(request, ID, 100 + 5e-7, 110, Side.EAST).isEmpty(), "1e-6 未満");
        assertTrue(validate(request, ID, 100 + 5e-5, 110, Side.EAST).isPresent(), "1e-6 を超える");
    }

    // ---- 通過可否は接続可否ではない (ADR-0020 決定1・3)。false のノードも true と同じ規則で検査する ----

    /** 通過可能な Pool の本体 [-100, -50, 600, 450]。A・B を含む大きさ。 */
    private static final NodeId POOL = new NodeId("POOL-001001");

    @Test
    void falseのノードの本体の辺上の接続点はtrueのノードと同じように受理する() {
        Node pool = new Node(POOL, new Rect(-100, -50, 600, 450), 0, false);
        Node poolWithMargin = new Node(POOL, new Rect(-100, -50, 600, 450), 40, false);
        RoutingRequest request = new RoutingRequest(List.of(pool), List.of(), List.of());
        RoutingRequest withMargin = new RoutingRequest(List.of(poolWithMargin), List.of(), List.of());

        assertTrue(validate(request, POOL, -100, 100, Side.WEST).isEmpty(), "左端 x = −100");
        assertTrue(validate(request, POOL, 500, 100, Side.EAST).isEmpty(), "右端 x = 500");
        assertTrue(validate(request, POOL, 200, -50, Side.NORTH).isEmpty(), "上端 y = −50 (A・B を含む外周)");
        assertTrue(validate(request, POOL, 200, 400, Side.SOUTH).isEmpty(), "下端 y = 400");
        // 余白 40 を持っていても、false なので本体の辺で判定する (余白の外周 x = −140 を EAST と指定しても弾く)
        assertTrue(validate(withMargin, POOL, -100, 100, Side.WEST).isEmpty());
        String offMargin = validate(withMargin, POOL, -140, 100, Side.WEST).orElseThrow();
        assertTrue(offMargin.contains("辺上にない") && offMargin.contains("Rect[x=-100.0, y=-50.0, width=600.0, height=450.0]"),
                offMargin);
    }

    @Test
    void falseのノードでも辺上にない接続点と向きの不一致は拒否する() {
        Node pool = new Node(POOL, new Rect(-100, -50, 600, 450), 40, false);
        RoutingRequest request = new RoutingRequest(List.of(pool), List.of(), List.of());

        String insideBody = validate(request, POOL, -99, 100, Side.WEST).orElseThrow();
        assertTrue(insideBody.contains("辺上にない"), "本体の内部の点は辺上にない: " + insideBody);
        assertTrue(insideBody.contains("ノード POOL-001001"), "理由にはノード ID を出す: " + insideBody);
        assertTrue(validate(request, POOL, 501, 100, Side.EAST).isPresent(), "右端より外側");
        assertTrue(validate(request, POOL, 200, -90, Side.NORTH).isPresent(), "余白の外周 (y = −90) は本体の辺 (y = −50) ではない");
        assertTrue(validate(request, POOL, -100, 100, Side.EAST).isPresent(), "本体の辺上でも向きが違えば弾く");
        // 角の点は指定された side を優先する
        assertTrue(validate(request, POOL, -100, -50, Side.NORTH).isEmpty());
        assertTrue(validate(request, POOL, -100, -50, Side.WEST).isEmpty());
    }

    @Test
    void 図形にないIDはtrue_falseにかかわらず拒否し理由は1種類() {
        Node pool = new Node(POOL, new Rect(-100, -50, 600, 450), 0, false);
        RoutingRequest request = new RoutingRequest(List.of(RoutingFixtures.NODE_A, pool), List.of(), List.of());
        Map<NodeId, Node> nodesById = request.nodesById();

        // 未定義 ID は位置によらず拒否。理由は「接続可能な図形にない」の 1 種類 (通過可否で理由を分ける枝はない)
        assertEquals("ノード Z が接続可能な図形にない",
                EndpointValidator.validate(new Endpoint(new NodeId("Z"), new Point(10, 10), Side.EAST), nodesById).orElseThrow());
        assertEquals("ノード B が接続可能な図形にない",
                EndpointValidator.validate(new Endpoint(RoutingFixtures.NODE_ID_B, new Point(190, 110), Side.WEST), nodesById)
                        .orElseThrow(), "要求にないノード ID は、点がどこにあっても未定義として拒否");
        // 要求にあるノード (false を含む) は解決する
        assertTrue(EndpointValidator.validate(RoutingFixtures.PORT_A, nodesById).isEmpty());
        assertTrue(EndpointValidator.validate(new Endpoint(POOL, new Point(500, 100), Side.EAST), nodesById).isEmpty());
    }

    private static Optional<String> validate(RoutingRequest request, NodeId nodeId, double x, double y, Side side) {
        Endpoint endpoint = new Endpoint(nodeId, new Point(x, y), side);
        return EndpointValidator.validate(endpoint, request.nodesById());
    }
}
