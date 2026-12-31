package io.github.tsuyoshioiwa.pdk.routing;

import java.util.Objects;

/**
 * 配線に成功した経路に対する警告 (ADR-0012 決定14)。経路は制約を満たしているが、点接触・自己交差・再訪の
 * いずれかがある。失敗 ({@link RouteResult.Failed}) ではなく {@link RouteResult.Routed#warnings()} に載る。
 *
 * <p>呼び出し側は {@link #kind()} で処理を分岐する。{@link #reason()} は診断のための文言であり、
 * 文言に依存した処理分岐はしない。文言は元のエッジIDと、関わる必須点番号・区間番号・位置を含む。
 *
 * @param edgeId 警告の対象のエッジID
 * @param kind   警告の種別
 * @param reason 警告の理由。空白でない
 */
public record RouteWarning(EdgeId edgeId, RouteWarningKind kind, String reason) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code edgeId}、{@code kind} または {@code reason} が null の場合
     * @throws IllegalArgumentException {@code reason} が空白の場合
     */
    public RouteWarning {
        Objects.requireNonNull(edgeId, "edgeId");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(reason, "reason");
        if (reason.isBlank()) {
            throw new IllegalArgumentException("reason must not be blank");
        }
    }
}
