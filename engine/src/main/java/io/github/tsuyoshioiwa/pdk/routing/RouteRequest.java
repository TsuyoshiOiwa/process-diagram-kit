package io.github.tsuyoshioiwa.pdk.routing;

import java.util.Objects;

/**
 * 自動配線 (配線方式 AUTO) で経路を求めるエッジ1本。
 *
 * <p>必須通過点 (配線方式 VIA) は将来の要件で、現時点ではこの型に含めない。
 * 対応する時点で {@code viaPoints} を追加し、アダプター内で変換する (ADR-0012 決定1)。
 * 現行実装は AUTO のみで、この型のエッジはすべて AUTO として扱われる。
 *
 * @param edgeId エッジのID
 * @param source 接続元
 * @param target 接続先
 */
public record RouteRequest(EdgeId edgeId, Endpoint source, Endpoint target) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code edgeId}、{@code source} または {@code target} が null の場合
     */
    public RouteRequest {
        Objects.requireNonNull(edgeId, "edgeId");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(target, "target");
    }
}
