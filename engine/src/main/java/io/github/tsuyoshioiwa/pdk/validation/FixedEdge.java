package io.github.tsuyoshioiwa.pdk.validation;

import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.FixedRoute;

import java.util.Objects;

/**
 * 配線前検査に渡す固定経路 (配線方式 FIXED) のエッジ 1 本。点列と両端の接続情報を持つ (ADR-0009)。
 *
 * <p>点列は利用者が指定したまま。検査は点を削除・並べ替え・補正しない。斜線と任意の角度の折れ、中間の重複点は
 * 検査対象外で、そのまま保持する。
 *
 * @param edgeId エッジの ID
 * @param route  始点・折れ点・終点を順に並べた固定経路
 * @param source 接続元
 * @param target 接続先
 */
public record FixedEdge(EdgeId edgeId, Polyline route, FixedEnd source, FixedEnd target) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException いずれかの引数が null の場合
     */
    public FixedEdge {
        Objects.requireNonNull(edgeId, "edgeId");
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(target, "target");
    }

    /**
     * 検査済みの固定経路を {@link io.github.tsuyoshioiwa.pdk.routing.RoutingRequest#fixedRoutes()} に渡すための型。
     * 同じエッジ ID と同じ点列を持つ {@link FixedRoute} を返す (点列はコピーしない)。FIXED は AUTO の
     * {@code edges} には加えない。FIXED は検査のみで、ほかの辺 (AUTO・VIA) の探索にも障害物にも入れない
     * (ADR-0020 決定2)。{@code LibavoidEdgeRouter} は {@code fixedRoutes} を配線に使わない (ADR-0003 決定7)。
     */
    public FixedRoute toFixedRoute() {
        return new FixedRoute(edgeId, route);
    }
}
