package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Polyline;

import java.util.Objects;

/**
 * 利用者が全折れ点を指定した固定経路 (配線方式 FIXED)。
 *
 * <p>自動配線はこの経路を変更しない。他の辺はこの経路との重複や交差を極力避けるが、
 * 硬い禁止にはしない (線同士の交差を完全に禁じると配線不能になり得るため)。
 * 経路そのものの検査は配線の後で行う。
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
