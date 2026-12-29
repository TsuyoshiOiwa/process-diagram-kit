package io.github.tsuyoshioiwa.pdk.validation;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;

import java.util.Objects;
import java.util.Optional;

/**
 * FIXED の辺の一端について、配置と接続方向の確定結果を保持する。
 *
 * <p>{@code position} と {@code side} は layout が確定した接続点と辺の向きである。{@code specifiedDirection} は
 * 利用者が明示した接続方向で、未指定なら空。両者を区別することで、方向が未指定の端に明示方向の矛盾を
 * 報告せず、指定がある端だけを経路の変位と照合できる。
 *
 * <p>固定点列から期待座標を作ったり、最寄りのノードを推定したりしない。接続点は {@link NodeId} が指す
 * ノードの本体の、{@code side} の辺上になければならない (許容誤差は
 * {@link FixedRouteValidator#ENDPOINT_TOLERANCE})。角のポートでは明示された方向を優先する。
 *
 * @param nodeId            接続先のノードID
 * @param position          確定した接続点の座標 (図全体の座標系)
 * @param side              layout が解決した辺の向き
 * @param specifiedDirection 利用者が明示した接続方向。未指定なら {@link Optional#empty()}
 */
public record FixedRouteEndpoint(NodeId nodeId, Point position, Side side, Optional<Side> specifiedDirection) {

    public FixedRouteEndpoint {
        Objects.requireNonNull(nodeId, "nodeId");
        Objects.requireNonNull(position, "position");
        Objects.requireNonNull(side, "side");
        specifiedDirection = Objects.requireNonNull(specifiedDirection, "specifiedDirection");
    }

    /** 明示方向なしの接続点を作る。 */
    public FixedRouteEndpoint(NodeId nodeId, Point position, Side side) {
        this(nodeId, position, side, Optional.empty());
    }

    /** 利用者が接続方向を明示したか。 */
    public boolean hasSpecifiedDirection() {
        return specifiedDirection.isPresent();
    }

    /**
     * 出口規則と接続方向の判定に使う辺。明示方向があればそれを優先し、なければ layout の解決結果を使う
     * (角のポートでも明示された side を優先する)。
     */
    public Side effectiveSide() {
        return specifiedDirection.orElse(side);
    }
}
