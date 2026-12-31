package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;

import java.util.List;
import java.util.Objects;

/**
 * 配置済みの辺。
 *
 * <p>両端の接続点と外向きは解決済みで、routing へ未設定のまま渡ることはない。指定点列は図全体の座標系に変換し、
 * 通過する順序を保つ。探索済みの経路は含まない。
 *
 * @param id       辺ID
 * @param sourceId 接続元の出現ID
 * @param targetId 接続先の出現ID
 * @param source   接続元の接続点と外向き
 * @param target   接続先の接続点と外向き
 * @param mode     配線方式
 * @param points   指定点列の絶対座標。VIA は必須通過点、FIXED は全折れ点、AUTO は空
 */
public record PlacedEdge(String id, String sourceId, String targetId, ConnectionPoint source,
                         ConnectionPoint target, RoutingMode mode, List<Point> points) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code source}、{@code target}、{@code mode}、{@code points}、
     *                              または {@code points} の要素が null の場合
     */
    public PlacedEdge {
        LayoutChecks.requireNonBlank(id, "id");
        LayoutChecks.requireNonBlank(sourceId, "sourceId");
        LayoutChecks.requireNonBlank(targetId, "targetId");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(mode, "mode");
        points = List.copyOf(points);
    }
}
