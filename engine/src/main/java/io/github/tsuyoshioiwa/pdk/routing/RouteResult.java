package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Polyline;

import java.util.List;
import java.util.Objects;

/**
 * エッジ1本の配線結果。成功時は始点・折れ点・終点の順序付き座標列と警告、失敗時はエッジIDと種別と理由。
 *
 * <p>失敗を直線や空の経路で表さない。受け取り側はパターンマッチで成功と失敗を区別する。
 * グラフ全体が完了しなかった場合はこの型ではなく {@link RoutingResult.Failed} になる。
 */
public sealed interface RouteResult permits RouteResult.Routed, RouteResult.Failed {

    /**
     * 対象のエッジID。
     *
     * @return この結果に対応する {@link RouteRequest#edgeId()} と同じ ID
     */
    EdgeId edgeId();

    /**
     * 配線に成功したことを表す。
     *
     * <p>VIA (必須通過点つき) のエッジでは、{@code route} は必須点を頂点として保持する。警告は経路が制約を
     * 満たしていることを妨げない (ADR-0012 決定14)。AUTO では警告は空である。
     *
     * @param edgeId   エッジID
     * @param route    経路。始点は接続元、終点は接続先の接続点に一致する。点列は不変で、正規化しない
     * @param warnings 警告。空もあり得る。不変
     */
    record Routed(EdgeId edgeId, Polyline route, List<RouteWarning> warnings) implements RouteResult {

        /**
         * 警告なしのコンストラクタ。{@code warnings} は空になる。
         *
         * @param edgeId エッジID
         * @param route  経路。始点は接続元、終点は接続先の接続点に一致する
         * @throws NullPointerException {@code edgeId} または {@code route} が null の場合
         */
        public Routed(EdgeId edgeId, Polyline route) {
            this(edgeId, route, List.of());
        }

        /**
         * コンストラクタ。
         *
         * @throws NullPointerException {@code edgeId}、{@code route} または {@code warnings} が null、
         *         または {@code warnings} に null が含まれる場合
         */
        public Routed {
            Objects.requireNonNull(edgeId, "edgeId");
            Objects.requireNonNull(route, "route");
            warnings = copyWarnings(warnings);
        }

        private static List<RouteWarning> copyWarnings(List<RouteWarning> warnings) {
            Objects.requireNonNull(warnings, "warnings");
            for (RouteWarning warning : warnings) {
                Objects.requireNonNull(warning, "warnings must not contain null");
            }
            return List.copyOf(warnings);
        }
    }

    /**
     * 配線に失敗したことを表す。
     *
     * @param edgeId エッジID
     * @param kind   失敗の種別。呼び出し側はこの値で分岐する
     * @param reason 失敗の理由。原因と対象を特定できる内容にする。診断のための文言であり、呼び出し側は
     *               この文言に依存した処理分岐をしない (文言は変わり得る)
     */
    record Failed(EdgeId edgeId, RouteFailureKind kind, String reason) implements RouteResult {

        /**
         * コンストラクタ。
         *
         * @throws NullPointerException {@code edgeId}、{@code kind} または {@code reason} が null の場合
         * @throws IllegalArgumentException {@code reason} が空白の場合
         */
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
