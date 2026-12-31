package io.github.tsuyoshioiwa.pdk.layout;

import java.util.Objects;

/**
 * コンテナ (Pool・Lane などの区画) の配置指定。
 *
 * <p>位置は左上を表す。このコンテナの左上が、子のグリッド座標の原点になる。親のあるコンテナは {@link LayoutPosition.Grid} で配置し、
 * 親を動かすと配下の出現が追従する。{@link LayoutPosition.Absolute} は図の直下 (外枠) だけで使う。
 *
 * <p>辺の接続元・接続先にも指定できる (ADR-0020 決定1)。配置後の外周矩形の辺の中央が接続点になり、決め方は図形と同じである。
 *
 * @param id       出現ID。空白でない
 * @param parentId 親コンテナの出現ID。図の直下なら null
 * @param position 位置
 * @param size     確定寸法
 */
public record ContainerSpec(String id, String parentId, LayoutPosition position, LayoutSize size) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code id}、{@code position}、{@code size} が null の場合
     * @throws IllegalArgumentException {@code id} が空白、または {@code parentId} が空白の場合
     */
    public ContainerSpec {
        LayoutChecks.requireNonBlank(id, "id");
        LayoutChecks.requireNonBlankOrNull(parentId, "parentId");
        Objects.requireNonNull(position, "position");
        Objects.requireNonNull(size, "size");
    }

    /** 位置が絶対位置か。 */
    boolean isAbsolute() {
        return position instanceof LayoutPosition.Absolute;
    }
}
