package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Obstacle;

import java.util.Map;
import java.util.Optional;

/**
 * 接続点が配線に渡せる形かを検証する。不正な接続点はそのエッジだけの失敗
 * ({@code INVALID_ENDPOINT}) にするため、配線を呼ぶ前に判定する。
 *
 * <p>libavoid-server はポートを「ノードの指定した辺上の、相対位置」として解釈する。向きと座標が
 * 合っていない接続点を渡すと、黙って別の位置に接続されてしまう。そのためここで拒否する。
 */
final class EndpointValidator {

    /** 座標比較の許容誤差 (px)。 */
    static final double TOLERANCE = 1e-6;

    private EndpointValidator() {
    }

    /**
     * 接続点を検証する。
     *
     * @return 不正な場合だけその理由。正しい場合は空
     */
    static Optional<String> validate(Endpoint endpoint, Map<String, Obstacle> obstaclesById) {
        Obstacle node = obstaclesById.get(endpoint.nodeId().value());
        if (node == null) {
            return Optional.of("ノード " + endpoint.nodeId().value() + " が障害物に含まれない");
        }
        Rect bounds = node.bounds();
        Point position = endpoint.position();
        Side side = endpoint.side();
        boolean onEdge = switch (side) {
            case NORTH -> Math.abs(position.y() - bounds.y()) <= TOLERANCE
                    && position.x() >= bounds.x() - TOLERANCE && position.x() <= bounds.right() + TOLERANCE;
            case EAST -> Math.abs(position.x() - bounds.right()) <= TOLERANCE
                    && position.y() >= bounds.y() - TOLERANCE && position.y() <= bounds.bottom() + TOLERANCE;
            case SOUTH -> Math.abs(position.y() - bounds.bottom()) <= TOLERANCE
                    && position.x() >= bounds.x() - TOLERANCE && position.x() <= bounds.right() + TOLERANCE;
            case WEST -> Math.abs(position.x() - bounds.x()) <= TOLERANCE
                    && position.y() >= bounds.y() - TOLERANCE && position.y() <= bounds.bottom() + TOLERANCE;
        };
        if (!onEdge) {
            return Optional.of("接続点 (" + position.x() + ", " + position.y() + ") がノード " + endpoint.nodeId().value()
                    + " " + bounds + " の " + side + " 辺上にない");
        }
        return Optional.empty();
    }
}
