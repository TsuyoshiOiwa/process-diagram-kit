package io.github.tsuyoshioiwa.pdk.layout;

import java.util.List;

/**
 * 配置の結果。
 *
 * <p>成立した要素だけを含む。不成立の要素は {@link diagnostics} に対応する診断があり、ここには含まれない。
 * 各リストは ID 順で、入力のリストの順序に依存しない。診断は対象ID順、同じ対象内ではコードの名前順。
 *
 * <p>辺の両端の ID ({@link PlacedEdge#sourceId()} / {@link PlacedEdge#targetId()}) は図形またはコンテナを指し、
 * {@code shapes} または {@code containers} のいずれかに同じ ID で現れる (ADR-0020 決定1)。
 *
 * @param containers 配置済みのコンテナ
 * @param shapes     配置済みの図形
 * @param edges      配置済みの辺の指定
 * @param diagnostics 診断。空なら配置はすべて成立している
 */
public record LayoutResult(List<PlacedContainer> containers, List<PlacedShape> shapes, List<PlacedEdge> edges,
                           List<LayoutDiagnostic> diagnostics) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException リスト、またはその要素が null の場合
     */
    public LayoutResult {
        containers = List.copyOf(containers);
        shapes = List.copyOf(shapes);
        edges = List.copyOf(edges);
        diagnostics = List.copyOf(diagnostics);
    }

    /**
     * 診断があるか。
     *
     * @return 診断が1件でもあれば true
     */
    public boolean hasDiagnostics() {
        return !diagnostics.isEmpty();
    }
}
