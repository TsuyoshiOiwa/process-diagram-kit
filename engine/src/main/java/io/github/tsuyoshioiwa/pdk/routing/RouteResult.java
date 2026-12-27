package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Polyline;

import java.util.Objects;

/**
 * エッジ1本の配線結果。成功時は始点・折れ点・終点の順序付き座標列、失敗時はエッジIDと種別と理由。
 *
 * <p>失敗を直線や空の経路で表さない。受け取り側はパターンマッチで成功と失敗を区別する。
 * グラフ全体が完了しなかった場合はこの型ではなく {@link RoutingResult.Failed} になる。
 */
public sealed interface RouteResult permits RouteResult.Routed, RouteResult.Failed {

    /** 対象のエッジID。 */
    EdgeId edgeId();

    /**
     * 配線に成功したことを表す。
     *
     * @param edgeId エッジID
     * @param route  経路。始点は接続元、終点は接続先の接続点に一致する
     */
    record Routed(EdgeId edgeId, Polyline route) implements RouteResult {

        public Routed {
            Objects.requireNonNull(edgeId, "edgeId");
            Objects.requireNonNull(route, "route");
        }
    }

    /**
     * 配線に失敗したことを表す。
     *
     * @param edgeId エッジID
     * @param kind   失敗の種別
     * @param reason 失敗の理由。原因と対象を特定できる内容にする
     */
    record Failed(EdgeId edgeId, RouteFailureKind kind, String reason) implements RouteResult {

        public Failed {
            Objects.requireNonNull(edgeId, "edgeId");
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(reason, "reason");
            if (reason.isBlank()) {
                throw new IllegalArgumentException("reason must not be blank");
            }
        }
    }
}
