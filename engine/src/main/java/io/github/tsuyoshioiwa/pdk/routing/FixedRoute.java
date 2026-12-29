package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Polyline;

import java.util.Objects;

/**
 * 利用者が全折れ点を指定した固定経路 (配線方式 FIXED)。
 *
 * <p>FIXED は AUTO の {@code edges} に含めず、配線の変更を受けない。経路そのものの検査は、配置と接続点が
 * 確定した後、AUTO の配線を始める前に {@code validation.FixedRouteValidator} が行う。斜線と直角以外の
 * 折れを許容し、明示方向の矛盾と経路の成立条件違反は ERROR、禁止領域への侵入は WARNING として報告する。
 * 警告だけの辺は元の点列のまま描画に進み、ERROR がある辺は描画対象から除く。いずれの場合も経路を
 * 補正・削除・再配線しない。
 *
 * <p>他の辺はこの経路との重複や交差を極力避けるが、硬い禁止にはしない (線同士の交差を完全に禁じると
 * 配線不能になり得るため)。{@code RoutingRequest.fixedRoutes} では元の経路を保持する。
 *
 * @param edgeId エッジのID
 * @param route  始点・折れ点・終点を順に並べた経路
 */
public record FixedRoute(EdgeId edgeId, Polyline route) {

    public FixedRoute {
        Objects.requireNonNull(edgeId, "edgeId");
        Objects.requireNonNull(route, "route");
    }
}
