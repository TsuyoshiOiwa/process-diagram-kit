package io.github.tsuyoshioiwa.pdk.layout;

import java.util.Objects;

/**
 * 辺の指定点 (VIA の必須通過点、FIXED の折れ点) の基準と位置。
 *
 * <p>点ごとに基準を持つ。区画をまたぐ点列で、点の所属を図形の近さで推測しない (13-layout-design.md §5)。
 *
 * @param frameId  基準コンテナの出現ID。null なら図の原点
 * @param position 位置。{@link LayoutPosition.Grid} なら基準の左上を原点とする。{@link LayoutPosition.Absolute} なら {@code frameId} は null
 */
public record PointSpec(String frameId, LayoutPosition position) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code position} が null の場合
     * @throws IllegalArgumentException {@code frameId} が空白の場合、または絶対位置に {@code frameId} が指定された場合
     */
    public PointSpec {
        LayoutChecks.requireNonBlankOrNull(frameId, "frameId");
        Objects.requireNonNull(position, "position");
        if (frameId != null && position instanceof LayoutPosition.Absolute) {
            throw new IllegalArgumentException(
                    "frameId must be null when position is Absolute but was " + frameId);
        }
    }
}
