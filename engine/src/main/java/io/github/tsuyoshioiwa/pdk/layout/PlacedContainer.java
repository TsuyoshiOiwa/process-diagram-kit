package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Rect;

import java.util.Objects;

/**
 * 配置済みのコンテナ。
 *
 * @param id       出現ID
 * @param parentId 親コンテナの出現ID。図の直下なら null
 * @param bounds   図全体の座標系における左上と寸法
 */
public record PlacedContainer(String id, String parentId, Rect bounds) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException いずれかの成分が null の場合
     */
    public PlacedContainer {
        LayoutChecks.requireNonBlank(id, "id");
        Objects.requireNonNull(bounds, "bounds");
    }
}
