package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.layout.EdgeSpec;

import java.util.List;
import java.util.Objects;

/**
 * FIXED 検査のゲート ({@link FixedGate#check(FixedGateInput)}) の入力。配線計画、明示方向の有無を引くための辺の
 * 配置指定、図 ID を持つ (ADR-0022 決定2 の工程 4)。
 *
 * <p><b>明示方向の有無の対応付けは辺 ID で行う。</b>{@link RoutingPlan.FixedGroup} は {@code PlacedEdge} (両端の
 * 接続点と絶対点列) を持つが、利用者が接続方向を明示したかどうかは持たない (layout は解決済みの向きだけを返し、
 * 明示と自動決定を区別しない)。明示の有無は {@link EdgeSpec#sourceSide()} / {@link EdgeSpec#targetSide()} が
 * null かどうかで判別する。{@code edgeSpecs} には layout へ渡した辺の配置指定 ({@code LayoutInput.edges()}) を
 * そのまま渡す。FIXED の辺と同じ ID の {@link EdgeSpec} を、その辺の明示方向の有無を持つものとして使う。
 * 解決済みモデル (diagram) が実装されたあとも、layout とこのゲートが同じ {@link EdgeSpec} を参照する。
 *
 * <p><b>FIXED の辺ごとに {@link EdgeSpec} が要る。</b>配置計画の FIXED のグループに現れる辺と同じ ID の
 * {@link EdgeSpec} が {@code edgeSpecs} になければ、明示方向の有無を決められないので
 * {@link FixedGate#check(FixedGateInput)} は {@link IllegalArgumentException} を投げる (0 や「未指定」で補わない)。
 * FIXED でない辺 (AUTO・VIA) の指定や、配置結果に残っていない辺の指定は無視する。
 *
 * <p>この型は不変で、{@code edgeSpecs} は不変コピーを持つ (呼び出し側のリストを後から変更しても影響しない)。
 * {@code plan} は {@link RoutingPlanner#plan(RoutingPlanInput)} が返した不変の計画をそのまま参照する。
 *
 * @param diagramId 図の ID。空白でない。検査の診断の図 ID に使う
 * @param plan      配線計画。{@link RoutingPlan#fixedGroups()} だけを使う (探索グループは見ない)
 * @param edgeSpecs 辺の配置指定。layout へ渡したものと同じリスト。FIXED の辺ごとに同じ ID の指定がなければならない
 */
public record FixedGateInput(String diagramId, RoutingPlan plan, List<EdgeSpec> edgeSpecs) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code diagramId}、{@code plan}、{@code edgeSpecs}、または {@code edgeSpecs} の要素が null の場合
     * @throws IllegalArgumentException {@code diagramId} が空白の場合
     */
    public FixedGateInput {
        diagramId = requireNonBlank(diagramId, "diagramId");
        Objects.requireNonNull(plan, "plan");
        Objects.requireNonNull(edgeSpecs, "edgeSpecs");
        for (EdgeSpec spec : edgeSpecs) {
            Objects.requireNonNull(spec, "edgeSpecs must not contain null");
        }
        edgeSpecs = List.copyOf(edgeSpecs);
    }

    private static String requireNonBlank(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }
}
