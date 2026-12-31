package io.github.tsuyoshioiwa.pdk.layout;

import java.util.Objects;

/**
 * 図形 (タスク、ゲートウェイ、イベントなど) の配置指定。
 *
 * <p>位置は中心を表す。{@link LayoutPosition.Absolute} は図の直下だけで使う。
 *
 * @param id       出現ID。空白でない
 * @param parentId 所属するコンテナの出現ID。図の直下なら null
 * @param position 中心の位置
 * @param shape    形状
 * @param size     確定寸法
 */
public record ShapeSpec(String id, String parentId, LayoutPosition position, ShapeKind shape, LayoutSize size) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code id}、{@code position}、{@code shape}、{@code size} が null の場合
     * @throws IllegalArgumentException {@code id} が空白、または {@code parentId} が空白の場合
     */
    public ShapeSpec {
        LayoutChecks.requireNonBlank(id, "id");
        LayoutChecks.requireNonBlankOrNull(parentId, "parentId");
        Objects.requireNonNull(position, "position");
        Objects.requireNonNull(shape, "shape");
        Objects.requireNonNull(size, "size");
    }
}
