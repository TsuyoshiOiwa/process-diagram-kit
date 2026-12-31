package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Rect;

import java.util.Objects;

/**
 * 配置済みの図形。
 *
 * <p>寸法は配置前に確定した値で、ラベルの内容では変わらない (ADR-0015 決定3)。ラベルがあっても
 * {@code bounds} と接続点はラベルのない同じ図形と一致する。ラベルの各行の位置と実描画領域は {@link PlacedLabel} にあり、
 * 配線の余白は含まない (ADR-0017 決定5)。
 *
 * @param id       出現ID
 * @param parentId 所属するコンテナの出現ID。図の直下なら null
 * @param bounds   図全体の座標系における外接矩形
 * @param shape    形状
 * @param label    配置済みのラベル。ラベルがなければ null
 */
public record PlacedShape(String id, String parentId, Rect bounds, ShapeKind shape, PlacedLabel label) {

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

    /**
     * ラベルのない図形を作る。
     *
     * @param id       出現ID。空白でない
     * @param parentId 所属するコンテナの出現ID。図の直下なら null
     * @param bounds   図全体の座標系における外接矩形
     * @param shape    形状
     * @throws NullPointerException {@code bounds}、{@code shape} が null の場合
     */
    public PlacedShape(String id, String parentId, Rect bounds, ShapeKind shape) {
        this(id, parentId, bounds, shape, null);
    }
}
