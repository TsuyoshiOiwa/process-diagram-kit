package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Side;

import java.util.Objects;

/**
 * エッジの端にあたる接続点。routing へ渡す時点で位置と向きが確定していること。
 *
 * <p>向きの扱いは層ごとに分ける。diagram では任意指定、未指定なら layout が決める。
 * routing は解決済みの値だけを受け持ち、角の接続点のような曖昧さを持ち込まない。
 *
 * <p>向きは「その接続点から出る方向」だけを表す。その後の経路 (例えばラベルの上を通る) は別の制約で、
 * この型には含めない。
 *
 * @param nodeId   接続点が属するノードのID。{@link RoutingRequest#obstacles()} 内のノードと一致させる
 * @param position 接続点の座標。図全体の座標系
 * @param side     接続点がノードのどの辺にあるか
 */
public record Endpoint(NodeId nodeId, Point position, Side side) {

    public Endpoint {
        Objects.requireNonNull(nodeId, "nodeId");
        Objects.requireNonNull(position, "position");
        Objects.requireNonNull(side, "side");
    }
}
