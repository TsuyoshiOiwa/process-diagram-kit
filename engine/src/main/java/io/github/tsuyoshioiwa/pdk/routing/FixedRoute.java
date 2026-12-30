package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Polyline;

import java.util.Objects;

/**
 * 利用者が全折れ点を指定した固定経路 (配線方式 FIXED)。自動配線の回避対象として {@link RoutingRequest#fixedRoutes()}
 * に渡す型。
 *
 * <p>自動配線はこの経路を変更しない。設計上は、他の辺はこの経路との重複や交差を極力避け、硬い禁止には
 * しない (ADR-0002 決定4。線同士の交差を完全に禁じると配線不能になり得るため)。現行の
 * {@code LibavoidEdgeRouter} はこの経路を配線に渡さないため、回避はしない (下記)。固定経路は AUTO の
 * {@code edges} には加えず、配線を通さない。
 *
 * <p><b>検査は配線の前に行う。</b> この型は辺 ID と点列だけを持つので、接続先や接続方向の指定有無は分からない。
 * 経路が成立するか、明示した接続方向と矛盾しないか、禁止領域 (本体 + 余白) を通らないかを検査するときは、
 * 両端の接続情報を添えた {@code validation.FixedEdge} を {@code validation.FixedRouteValidator} に渡す
 * (ADR-0009)。この検査は斜線と任意の角度の折れを許容し、禁止領域への侵入は警告として報告して描画を続ける。
 * 経路の補正・削除・再配線は行わない。AUTO の配線結果が必要な線同士の交差の検査 (Scene 幾何検査) とは別の段階である。
 *
 * <p>固定経路を配線エンジンに渡さない (ADR-0003 決定7。server プロトコルに固定経路を指定する指令がなく、
 * 細い矩形にすると交差まで禁じられる)。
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
