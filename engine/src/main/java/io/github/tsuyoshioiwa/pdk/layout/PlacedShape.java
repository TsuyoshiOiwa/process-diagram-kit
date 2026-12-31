package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Rect;

import java.util.Objects;

/**
 * 配置済みの図形。
 *
 * <p>寸法は配置前に確定した値で、ラベルの内容では変わらない (ADR-0015 決定3)。
 * ラベル領域、接続点と外向きは今後の区分で加える。
 *
 * @param id       出現ID
 * @param parentId 所属するコンテナの出現ID。図の直下なら null
 * @param bounds   図全体の座標系における外接矩形
 * @param shape    形状
 */
public record PlacedShape(String id, String parentId, Rect bounds, ShapeKind shape) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code bounds}、{@code shape} が null の場合
     */
    public PlacedShape {
        LayoutChecks.requireNonBlank(id, "id");
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(shape, "shape");
    }
}
