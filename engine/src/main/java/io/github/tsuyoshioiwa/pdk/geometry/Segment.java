package io.github.tsuyoshioiwa.pdk.geometry;

import java.util.Objects;

/**
 * 始点と終点を結ぶ線分。折れ線の 1 区間。
 *
 * <p>始点と終点が同じ長さ 0 の線分も許す (外部ライブラリの出力に含まれ得るため)。
 * この型は業務プロセスやBPMNについて知らない。
 *
 * @param from 始点
 * @param to   終点
 */
public record Segment(Point from, Point to) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code from} または {@code to} が null の場合
     */
    public Segment {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
    }

    /**
     * 座標値から線分を作る。
     *
     * @param x1 始点の X 座標 (px)
     * @param y1 始点の Y 座標 (px)
     * @param x2 終点の X 座標 (px)
     * @param y2 終点の Y 座標 (px)
     * @return ({@code x1}, {@code y1}) を始点、({@code x2}, {@code y2}) を終点とする線分
     * @throws IllegalArgumentException 座標が有限でない場合 ({@link Point} の構築時)
     */
    public static Segment of(double x1, double y1, double x2, double y2) {
        return new Segment(new Point(x1, y1), new Point(x2, y2));
    }

    /**
     * 始点と終点が同じ (長さ 0) か。
     *
     * @return 両端の座標が完全に一致すれば {@code true}。許容値は置かない (ADR-0008 決定1)
     */
    public boolean isDegenerate() {
        return from.x() == to.x() && from.y() == to.y();
    }
}
