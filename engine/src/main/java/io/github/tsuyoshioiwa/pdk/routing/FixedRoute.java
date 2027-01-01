package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Polyline;

import java.util.Objects;

/**
 * 利用者が全折れ点を指定した固定経路 (配線方式 FIXED)。{@link RoutingRequest#fixedRoutes()} に渡す型。
 *
 * <p>自動配線はこの経路を変更しない。固定経路は AUTO の {@code edges} には加えず、配線を通さない。FIXED は検査のみ
 * とし、ほかの辺 (AUTO・VIA) の探索にも障害物にも入れない (ADR-0020 決定2)。{@code LibavoidEdgeRouter} は
 * {@code fixedRoutes} を配線に使わない (ADR-0003 決定7)。
 *
 * <p><b>検査は配線の前に行う。</b> この型は辺 ID と点列だけを持つので、接続先や接続方向の指定有無は分からない。
 * 経路が成立するかは、両端の接続情報を添えた {@code validation.FixedEdge} を {@code validation.FixedRouteValidator}
 * に渡して検査する (ADR-0009)。
 *
 * @param edgeId エッジのID
 * @param route  始点・折れ点・終点を順に並べた経路
 */
public record FixedRoute(EdgeId edgeId, Polyline route) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code edgeId} または {@code route} が null の場合
     */
    public FixedRoute {
        Objects.requireNonNull(edgeId, "edgeId");
        Objects.requireNonNull(route, "route");
    }
}
