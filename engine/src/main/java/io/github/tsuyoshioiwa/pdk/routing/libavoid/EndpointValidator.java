package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;

import java.util.Map;
import java.util.Optional;

/**
 * 接続点が配線に渡せる形かを検証する。不正な接続点はそのエッジだけの失敗
 * ({@code INVALID_ENDPOINT}) にするため、配線を呼ぶ前に判定する。
 *
 * <p>libavoid-server はポートを「ノードの指定した辺上の、相対位置」として解釈する。向きと座標が
 * 合っていない接続点を渡すと、黙って別の位置に接続されてしまう。そのためここで拒否する。
 *
 * <p>{@link Endpoint#nodeId()} は要求の全 {@link Node} に解決する (ADR-0020 決定1・3)。通過可否
 * ({@link Node#obstacle()}) にかかわらず、ノードが見つかれば接続点がそのノードの本体の指定辺上にあることを
 * 確認する。辺上の判定は {@link Endpoint#isOnEdge(Rect)} (本体。余白は含めない) に委譲する。
 */
final class EndpointValidator {

    /** 座標比較の許容誤差 (px)。規則は {@link Endpoint#TOLERANCE} に置き、AUTO と FIXED で共通に使う。 */
    static final double TOLERANCE = Endpoint.TOLERANCE;

    private EndpointValidator() {
    }

    /**
     * 接続点を検証する。ノードが見つかれば、接続点がそのノードの本体の {@link Endpoint#side()} の辺上にあるかを
     * 確認する ({@link Endpoint#isOnEdge(Rect)}。許容誤差 {@link #TOLERANCE})。通過可否は判定に影響しない。
     *
     * @param endpoint  検証する接続点
     * @param nodesById 要求の全ノードを ID で引いたもの ({@code RoutingRequest.nodesById()})
     * @return 不正な場合だけその理由。理由には指定されたノード ID を含む。正しい場合は空
     */
    static Optional<String> validate(Endpoint endpoint, Map<NodeId, Node> nodesById) {
        NodeId nodeId = endpoint.nodeId();
        Node node = nodesById.get(nodeId);
        if (node == null) {
            return Optional.of("ノード " + nodeId.value() + " が接続可能な図形にない");
        }
        // 接続点は本体の辺上に置く。余白の外周 (forbidden()) ではない
        Rect body = node.body();
        if (!endpoint.isOnEdge(body)) {
            Point position = endpoint.position();
            return Optional.of("接続点 (" + position.x() + ", " + position.y() + ") がノード " + nodeId.value()
                    + " " + body + " の " + endpoint.side() + " 辺上にない");
        }
        return Optional.empty();
    }

    /**
     * 辺の両端を検証し、不正なら 1 つの理由にまとめる。両端とも不正なら「接続元: … / 接続先: …」の順。
     * AUTO と VIA で同じ規則で、元の図形だけの索引で判定する (ADR-0012 決定4 の手順 1。仮想要素を加える前に
     * 行うので、元の図形にない ID への参照が仮想要素の受け先になることはない)。
     *
     * @param edge      検証する辺
     * @param nodesById 要求の全ノードを ID で引いたもの (元の図形だけ)
     * @return 不正な場合だけその理由。正しい場合は空
     */
    static Optional<String> validateEdge(RouteRequest edge, Map<NodeId, Node> nodesById) {
        Optional<String> source = validate(edge.source(), nodesById);
        Optional<String> target = validate(edge.target(), nodesById);
        if (source.isPresent() && target.isPresent()) {
            return Optional.of("接続元: " + source.get() + " / 接続先: " + target.get());
        }
        return source.isPresent() ? Optional.of("接続元: " + source.get()) : target.map(t -> "接続先: " + t);
    }
}
