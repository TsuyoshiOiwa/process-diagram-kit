package io.github.tsuyoshioiwa.pdk.geometry;

import java.util.Objects;

/**
 * 図内の2次元座標。
 *
 * <p>原点は左上、右が正のX、下が正のY、単位は図内のpx。座標値は有限値のみを受け付ける。
 * この型は業務プロセスやBPMNについて知らない。
 *
 * @param x X 座標 (px)。有限値
 * @param y Y 座標 (px)。有限値
 */
public record Point(double x, double y) {

    /**
     * コンストラクタ。
     *
     * @throws IllegalArgumentException {@code x} または {@code y} が有限でない場合
     */
    public Point {
        requireFinite(x, "x");
        requireFinite(y, "y");
    }

    /**
     * この点から {@code other} までのユークリッド距離を返す。
     *
     * @throws NullPointerException {@code other} が null の場合
     */
    public double distanceTo(Point other) {
        Objects.requireNonNull(other, "other");
        return Math.hypot(other.x - x, other.y - y);
    }

    private static void requireFinite(double value, String name) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException(name + " must be finite but was " + value);
        }
    }
}
