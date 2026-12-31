package io.github.tsuyoshioiwa.pdk.layout;

import java.util.List;

/**
 * layout への入力。diagram が参照を解決した図のモデルのうち、配置に必要な部分。
 *
 * <p>リストは不変コピーを持つ。配置は ID と親子関係だけから決まり、リストの順序に依存しない。
 *
 * @param containers コンテナの配置指定
 * @param shapes     図形の配置指定
 * @param edges      辺の配置指定
 */
public record LayoutInput(List<ContainerSpec> containers, List<ShapeSpec> shapes, List<EdgeSpec> edges) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException リスト、またはその要素が null の場合
     */
    public LayoutInput {
        containers = LayoutChecks.copy(containers, "containers");
        shapes = LayoutChecks.copy(shapes, "shapes");
        edges = LayoutChecks.copy(edges, "edges");
    }
}
