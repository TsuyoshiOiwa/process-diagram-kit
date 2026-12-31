package io.github.tsuyoshioiwa.pdk.layout;

import java.util.Objects;

/**
 * 図形 (タスク、ゲートウェイ、イベントなど) の配置指定。
 *
 * <p>位置は中心を表す。{@link LayoutPosition.Absolute} は図の直下だけで使う。ラベルは任意で、図形につき高々 1 つ。
 * ラベルが図形本体の位置・寸法を変えることはない (ADR-0015 決定3、ADR-0017 決定1)。
 *
 * @param id       出現ID。空白でない
 * @param parentId 所属するコンテナの出現ID。図の直下なら null
 * @param position 中心の位置
 * @param shape    形状
 * @param size     確定寸法
 * @param label    ラベルの解決済みの内容と配置指定。ラベルがなければ null
 */
public record ShapeSpec(String id, String parentId, LayoutPosition position, ShapeKind shape, LayoutSize size,
                        LabelSpec label) {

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

    /**
     * ラベルのない図形を作る。
     *
     * @param id       出現ID。空白でない
     * @param parentId 所属するコンテナの出現ID。図の直下なら null
     * @param position 中心の位置
     * @param shape    形状
     * @param size     確定寸法
     * @throws NullPointerException {@code id}、{@code position}、{@code shape}、{@code size} が null の場合
     * @throws IllegalArgumentException {@code id} が空白、または {@code parentId} が空白の場合
     */
    public ShapeSpec(String id, String parentId, LayoutPosition position, ShapeKind shape, LayoutSize size) {
        this(id, parentId, position, shape, size, null);
    }
}
