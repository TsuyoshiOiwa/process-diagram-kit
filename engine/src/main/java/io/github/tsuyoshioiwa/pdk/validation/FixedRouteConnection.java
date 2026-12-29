package io.github.tsuyoshioiwa.pdk.validation;

import java.util.Objects;

/**
 * FIXED の辺の両端の接続情報。{@code FixedRoute(EdgeId, Polyline)} には含まれない接続先と明示方向を、
 * 辺 ID ごとにこの型で渡す。
 *
 * @param source 接続元
 * @param target 接続先
 */
public record FixedRouteConnection(FixedRouteEndpoint source, FixedRouteEndpoint target) {

    public FixedRouteConnection {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(target, "target");
    }
}
