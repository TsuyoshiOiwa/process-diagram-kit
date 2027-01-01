package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.layout.EdgeLabelPattern;
import io.github.tsuyoshioiwa.pdk.layout.EdgeLabelSpec;

import java.util.List;
import java.util.Objects;

/**
 * 辺ラベルの解決済みの文字条件と配置パターン ({@link BuildInput#edgeLabels()} の値)。確定経路を除いた
 * {@link EdgeLabelSpec} であり、配線が確定したあとに {@link #spec(String, List)} で経路を組み合わせる
 * (ADR-0019 決定2、ADR-0022 決定3)。
 *
 * <p>diagram が 型 → 個別の辺 の上書きを解決した文字列・フォントサイズ・行高倍率・折返し幅と、選択した配置パターンの
 * 内容を受け取る。layout と同じく、型の検索や既定値の補完はせず、パターン名も知らない。折返し幅は明示されたときだけ
 * 使う ({@code wrapWidth} が null なら折り返さない)。
 *
 * <p>値の検査は {@link EdgeLabelSpec} と同じ規則で、入力の時点で拒否する (配線の後、外部プロセスを起動したあとに
 * 例外にならないようにする)。0 以下は呼び出し側の誤りである (図形ラベルの {@code LabelSpec} が 0 以下を診断で返すのとは
 * 分ける)。
 *
 * <p>この型は不変で、複数スレッドから同じインスタンスを使える。
 *
 * @param text       表示文字列。明示改行 (CRLF、LF、CR) と空白はそのまま扱う。空文字は空 1 行のラベル
 * @param fontSize   フォントサイズ (図内px)。0 より大きい有限値
 * @param lineHeight 行の高さの倍率。行の高さは {@code fontSize × lineHeight} (図内px)。0 より大きい有限値
 * @param wrapWidth  折返し幅 (図内px)。null なら折り返さない (既定)。指定するなら 0 より大きい有限値
 * @param pattern    配置パターン
 */
public record EdgeLabelCondition(String text, double fontSize, double lineHeight, Double wrapWidth,
                                 EdgeLabelPattern pattern) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code text} または {@code pattern} が null の場合
     * @throws IllegalArgumentException {@code fontSize}、{@code lineHeight}、{@code wrapWidth} (null でないとき) が
     *         有限でないか 0 以下の場合
     */
    public EdgeLabelCondition {
        Objects.requireNonNull(text, "text");
        requirePositive(fontSize, "fontSize");
        requirePositive(lineHeight, "lineHeight");
        if (wrapWidth != null) {
            requirePositive(wrapWidth, "wrapWidth");
        }
        Objects.requireNonNull(pattern, "pattern");
    }

    /**
     * この条件と確定経路から、辺ラベル配置の入力を作る。経路の点は変更しない ({@link EdgeLabelSpec} が不変コピーを持つ)。
     *
     * @param edgeId 辺 ID
     * @param route  確定経路。始点・折れ点・終点を順に並べた点列 (図全体の座標系)。2 点以上
     * @return 辺 ID と経路を組み合わせた辺ラベル配置の入力
     * @throws NullPointerException {@code edgeId}、{@code route}、{@code route} の要素が null の場合
     * @throws IllegalArgumentException {@code edgeId} が空白の場合、{@code route} が 2 点未満の場合
     */
    public EdgeLabelSpec spec(String edgeId, List<Point> route) {
        return new EdgeLabelSpec(edgeId, route, text, fontSize, lineHeight, wrapWidth, pattern);
    }

    private static void requirePositive(double value, String name) {
        if (!Double.isFinite(value) || value <= 0) {
            throw new IllegalArgumentException(name + " must be finite and positive but was " + value);
        }
    }
}
