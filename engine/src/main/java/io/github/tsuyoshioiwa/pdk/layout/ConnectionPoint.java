package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;

import java.util.Objects;

/**
 * 辺の端の接続点と外向き。
 *
 * <p>接続点は図形の外接矩形の辺上に置く。向きは routing へ渡す時点で必須で (ADR-0002 決定6)、角の接続点の曖昧さを持たない。
 * layout は routing に依存しないためこの型を独自に持ち、application が routing の接続点へ変換する。
 *
 * @param point 図全体の座標系における接続点の位置
 * @param side  接続点のある辺と外向き
 */
public record ConnectionPoint(Point point, Side side) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code point} または {@code side} が null の場合
     */
    public ConnectionPoint {
        Objects.requireNonNull(point, "point");
        Objects.requireNonNull(side, "side");
    }

    /**
     * 矩形の指定辺の中央を接続点として返す。矩形・円・ひし形とも、外接矩形の上下左右の中央を初期候補にする
     * (13-layout-design.md §5)。コンテナ (Pool・Lane) の外周矩形も同じように扱う (ADR-0020 決定1)。
     *
     * @param bounds 図形またはコンテナの外接矩形
     * @param side   辺
     * @return 指定辺の中央に置いた接続点
     * @throws NullPointerException {@code bounds} または {@code side} が null の場合
     */
    public static ConnectionPoint at(Rect bounds, Side side) {
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(side, "side");
        double centerX = bounds.x() + bounds.width() / 2;
        double centerY = bounds.y() + bounds.height() / 2;
        return switch (side) {
            case NORTH -> new ConnectionPoint(new Point(centerX, bounds.y()), side);
            case SOUTH -> new ConnectionPoint(new Point(centerX, bounds.bottom()), side);
            case EAST -> new ConnectionPoint(new Point(bounds.right(), centerY), side);
            case WEST -> new ConnectionPoint(new Point(bounds.x(), centerY), side);
        };
    }
}
