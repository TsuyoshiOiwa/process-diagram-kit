package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.layout.LayoutResult;

import java.util.Map;
import java.util.Objects;

/**
 * 配線計画 ({@link RoutingPlan}) の入力。配置結果と、解決済みの図のモデルが持つ属性のうち配線に必要なもの
 * (図形・コンテナと辺の z、図形・コンテナの余白) を出現 ID・辺 ID で対応付けたもの (ADR-0022 決定1)。
 *
 * <p>diagram が参照と属性の上書りを解決した図のモデルを返し、application がその属性を配置結果と ID で対応付ける。
 * z と余白は {@link LayoutResult} に複製せず、この型の写像で渡す。layout は z を受け取らず、余白を加算しない
 * (ADR-0017 決定5)。
 *
 * <p><b>欠落は補わない。</b>配置結果に残ったすべての出現 (コンテナと図形) は {@code shapeZ} と {@code shapeMargin} の
 * 両方に、配置結果に残ったすべての辺は {@code edgeZ} に、それぞれエントリを持たなければならない。欠けていれば
 * {@link RoutingPlanner#plan(RoutingPlanInput)} が {@link IllegalArgumentException} を投げる。z を 0 で、余白を
 * 既定値で補わない (型の既定値は registry の設計が決め、解決済みモデルに反映されているはずのものだからである)。
 * 配置結果にない ID のエントリは無視する (配置結果に残った出現だけを {@code Node} にする)。
 *
 * <p>この型は不変で、3 つの写像は不変コピーを持つ (呼び出し側の写像を後から変更しても影響しない)。
 *
 * @param layout      配置結果。診断があってはならない (配置の不成立があるときは配線を計画せず、配置診断で止まる。ADR-0022 決定4)
 * @param shapeZ      出現 ID → z。コンテナと図形で 1 つの名前空間。障害物の判定 {@code shape.z > flow.z} に使う (ADR-0018 決定1)
 * @param shapeMargin 出現 ID → 余白 (px)。有限で 0 以上。{@link io.github.tsuyoshioiwa.pdk.routing.Node#margin()} にそのまま渡す
 * @param edgeZ       辺 ID → z。FIXED を含むすべての辺に必要 (FIXED の検査も同じ選別規則を使う。ADR-0020 決定3)
 */
public record RoutingPlanInput(
        LayoutResult layout,
        Map<String, Integer> shapeZ,
        Map<String, Double> shapeMargin,
        Map<String, Integer> edgeZ) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code layout}、写像、または写像のキー・値が null の場合
     */
    public RoutingPlanInput {
        Objects.requireNonNull(layout, "layout");
        shapeZ = Map.copyOf(Objects.requireNonNull(shapeZ, "shapeZ"));
        shapeMargin = Map.copyOf(Objects.requireNonNull(shapeMargin, "shapeMargin"));
        edgeZ = Map.copyOf(Objects.requireNonNull(edgeZ, "edgeZ"));
    }
}
