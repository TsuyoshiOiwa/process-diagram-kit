package io.github.tsuyoshioiwa.pdk.geometry;

import java.util.Objects;

/**
 * 左上隅の座標と寸法で表す軸並行矩形。{@code [x, y, 幅, 高さ]}。
 *
 * <p>原点は左上、右が正のX、下が正のY、単位は図内のpx。幅と高さは0以上の有限値のみを受け付ける。
 * この型は業務プロセスやBPMNについて知らない。
 */
public record Rect(double x, double y, double width, double height) {

    public Rect {
        requireFinite(x, "x");
        requireFinite(y, "y");
        requireFinite(width, "width");
        requireFinite(height, "height");
        if (width < 0) {
            throw new IllegalArgumentException("width must be >= 0 but was " + width);
        }
        if (height < 0) {
            throw new IllegalArgumentException("height must be >= 0 but was " + height);
        }
    }

    /** 右端のX座標。 */
    public double right() {
        return x + width;
    }

    /** 下端のY座標。 */
    public double bottom() {
        return y + height;
    }

    /**
     * 上下左右に {@code margin} ずつ広げた矩形を返す。
     *
     * <p>配線の禁止領域に余白を加えるのは {@code RoutingShape.forbidden()} だけとする (ADR-0006 決定2)。
     * 呼び出し側で余白を矩形に重ねて加算しないこと。
     */
    public Rect expand(double margin) {
        requireFinite(margin, "margin");
        if (margin < 0) {
            throw new IllegalArgumentException("margin must be >= 0 but was " + margin);
        }
        return new Rect(x - margin, y - margin, width + 2 * margin, height + 2 * margin);
    }

    /**
     * 点が境界を含めて矩形内にあるかを返す。
     *
     * @throws NullPointerException {@code point} が null の場合
     */
    public boolean contains(Point point) {
        Objects.requireNonNull(point, "point");
        return point.x() >= x && point.x() <= right()
                && point.y() >= y && point.y() <= bottom();
    }

    private static void requireFinite(double value, String name) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException(name + " must be finite but was " + value);
        }
    }
}
