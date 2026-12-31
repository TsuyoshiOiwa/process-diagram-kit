package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;

import java.util.Objects;

/**
 * 配置指定。
 *
 * <p>{@link Absolute} は図全体の絶対位置で、コンテナでは左上、図形では中心を表す。20 の倍数へ丸めない。
 * {@link Grid} は親コンテナの左上を原点とする整数のグリッド座標で、間隔は縦横とも {@link LayoutEngine#GRID} 図内px。
 * 小数の黙示的な丸めはしない (ADR-0015 決定4、13-layout-design.md §4.1)。親のない要素では図の原点 (0, 0) が原点になる。
 * 端や接続点を再スナップしない。
 */
public sealed interface LayoutPosition permits LayoutPosition.Absolute, LayoutPosition.Grid {

    /**
     * 図全体の絶対位置。
     *
     * @param point 図全体の座標系における位置。コンテナでは左上、図形では中心
     */
    record Absolute(Point point) implements LayoutPosition {

        /**
         * コンストラクタ。
         *
         * @throws NullPointerException {@code point} が null の場合
         */
        public Absolute {
            Objects.requireNonNull(point, "point");
        }
    }

    /**
     * 親コンテナの左上を原点とする整数のグリッド座標。
     *
     * @param x グリッドの X 方向の整数。負も許す
     * @param y グリッドの Y 方向の整数。負も許す
     */
    record Grid(int x, int y) implements LayoutPosition {
    }
}
