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
 * <p>{@code nodeId} が指す先は接続点を持てる矩形 ({@link Node}) に限る (ADR-0006 決定1)。外部ラベルや
 * 見出しのような接続できない禁止領域 ({@link Obstacle}) の ID は、文字列が一致しても解決せず、
 * そのエッジは {@link RouteFailureKind#INVALID_ENDPOINT INVALID_ENDPOINT} になる。
 *
 * @param nodeId   接続点が属するノードのID。{@link RoutingRequest#shapes()} 内の {@link Node} のIDと一致させる
 * @param position 接続点の座標。ノードの本体の辺上になければならない。図全体の座標系
 * @param side     接続点がノードの本体のどの辺にあるか。経路はここから外向きに出る
 */
public record Endpoint(NodeId nodeId, Point position, Side side) {

    public Endpoint {
        Objects.requireNonNull(nodeId, "nodeId");
        Objects.requireNonNull(position, "position");
        Objects.requireNonNull(side, "side");
    }
}
