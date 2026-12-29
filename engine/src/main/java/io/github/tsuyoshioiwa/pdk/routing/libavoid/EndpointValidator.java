package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.Obstacle;
import io.github.tsuyoshioiwa.pdk.routing.RoutingShape;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 接続点が配線に渡せる形かを検証する。不正な接続点はそのエッジだけの失敗
 * ({@code INVALID_ENDPOINT}) にするため、配線を呼ぶ前に判定する。
 *
 * <p>libavoid-server はポートを「ノードの指定した辺上の、相対位置」として解釈する。向きと座標が
 * 合っていない接続点を渡すと、黙って別の位置に接続されてしまう。そのためここで拒否する。
 *
 * <p>{@link Endpoint#nodeId()} が解決するのは接続点を持てる {@link Node} だけである (ADR-0006 決定1)。
 * 解決できない場合は、接続できない禁止領域 ({@link Obstacle}) を指しているのか、図形のどこにもない ID なのかを
 * 理由で区別する。前者は要素の種類の指定の誤り、後者は図の指定か application の実装の誤りである。
 *
 * <p>接続点はノードの本体 ({@code Node.body()}) の辺上になければならない (ADR-0006 決定2)。余白は本体に
 * 含めない。余白を加えた矩形の辺と比べると、余白があるノードの正しい接続点まで弾かれる。
 * 判定は {@link Endpoint#isOnEdge(Rect)} に置き、FIXED の固定経路の検査 (validation) と同じ規則を使う。
 */
final class EndpointValidator {

    /** 座標比較の許容誤差 (px)。規則は {@link Endpoint#TOLERANCE} に置き、AUTO と FIXED で共通に使う。 */
    static final double TOLERANCE = Endpoint.TOLERANCE;

    private EndpointValidator() {
    }

    /**
     * 接続点を検証する。ノードが見つかれば、接続点がそのノードの本体の {@link Endpoint#side()} の辺上にあるかを
     * 確認する ({@link Endpoint#isOnEdge(Rect)}。許容誤差 {@link #TOLERANCE})。
     *
     * @param endpoint  検証する接続点
     * @param nodesById 接続点を持てる図形を ID で引いたもの ({@code RoutingRequest.nodesById()})
     * @param shapes    要求の図形の一覧。ノードが見つからないときに、接続できない要素を指しているかどうかの
     *                  確認にだけ使う
     * @return 不正な場合だけその理由。理由には指定された要素IDを含む。正しい場合は空
     */
    static Optional<String> validate(Endpoint endpoint, Map<NodeId, Node> nodesById,
            List<? extends RoutingShape> shapes) {
        NodeId nodeId = endpoint.nodeId();
        Node node = nodesById.get(nodeId);
        if (node == null) {
            return Optional.of(unresolvedReason(nodeId, shapes));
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

    /** 接続点を持てる図形の中に ID がないときの理由。接続できない禁止領域の ID か、どこにもない ID かを区別する。 */
    private static String unresolvedReason(NodeId nodeId, List<? extends RoutingShape> shapes) {
        for (RoutingShape shape : shapes) {
            if (shape instanceof Obstacle && shape.diagnosticId().equals(nodeId.value())) {
                return "要素 " + nodeId.value() + " は接続点を持てない要素 (接続できない禁止領域) を指している";
            }
        }
        return "ノード " + nodeId.value() + " が接続可能な図形にない";
    }
}
