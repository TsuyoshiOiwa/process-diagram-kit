package io.github.tsuyoshioiwa.pdk.layout;

/**
 * 配置前に確定した寸法。型が与え、layout は内容で変えない (ADR-0015 決定3)。
 *
 * <p>0 以下の寸法は {@link LayoutEngine} が診断として返す。有限でない値はここで拒否する。
 *
 * @param width  幅 (px)。有限値
 * @param height 高さ (px)。有限値
 */
public record LayoutSize(double width, double height) {

    /**
     * コンストラクタ。
     *
     * @throws IllegalArgumentException {@code width} または {@code height} が有限でない場合
     */
    public LayoutSize {
        LayoutChecks.requireFinite(width, "width");
        LayoutChecks.requireFinite(height, "height");
    }
}
