package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;

import java.util.Objects;

/**
 * 配置済みラベルの 1 行。図形ラベル ({@link PlacedLabel}) と辺ラベル ({@link PlacedEdgeLabel}) で共用する。
 *
 * <p>scene は {@code start} をベースライン上の描画開始点として {@code text} を描き、改行位置を再計算しない (ADR-0017 決定5)。
 * 座標は図全体の座標系で、グリッドに再整列しない。空の行は空文字列で表す。空白だけの行の送り幅は 0 より大きいが、
 * インクを持たないため {@link PlacedLabel#ink()} には入らない。
 *
 * @param text  行の文字列。折り返しで分割した行は元の段落の部分文字列で、文字を削除しない。null は不可
 * @param start ベースライン上の描画開始点
 */
public record LabelLine(String text, Point start) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code text} または {@code start} が null の場合
     */
    public LabelLine {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(start, "start");
    }
}
