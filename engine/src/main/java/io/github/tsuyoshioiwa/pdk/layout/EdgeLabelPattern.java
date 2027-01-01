package io.github.tsuyoshioiwa.pdk.layout;

import java.util.Objects;

/**
 * 辺ラベルの配置パターン (ADR-0019 決定2)。
 *
 * <p>どの線分に置くか ({@link Selection})、水平線分の上か下か ({@link Horizontal})、垂直線分の右か左か
 * ({@link Vertical})、配線と文字の間隔 ({@code gap}) を一組にした名前付きパターンの内容。registry が辺の型ごとに
 * 名前を付けて定義し、個別の辺はその名前を選ぶ (ADR-0017 決定1)。layout はパターン名を知らず、diagram が解決した
 * この値を受け取る (図形ラベルの {@link LabelSpec} が矩形と揃えだけを受け取るのと同じ)。
 *
 * <p>パターン内部の設定の個別上書きやオフセットによる微調整は導入しない。上下左右は図上の方向であり、点列の向き
 * (始点 → 終点か逆か) には依存しない。文字方向は横書きに固定する。
 *
 * @param selection  どの線分に置くか
 * @param horizontal 水平線分の上か下か
 * @param vertical   垂直線分の右か左か
 * @param gap        配線と文字の間隔 (図内px)。文字の行ボックスの端から線分までの距離。0 以上の有限値
 */
public record EdgeLabelPattern(Selection selection, Horizontal horizontal, Vertical vertical, double gap) {

    /** 既定の間隔 (図内px)。 */
    public static final double DEFAULT_GAP = 4.0;

    /** 既定のパターン。最長線分、水平は上、垂直は右、間隔は {@link #DEFAULT_GAP}。 */
    public static final EdgeLabelPattern DEFAULT = new EdgeLabelPattern(Selection.AUTO, Horizontal.ABOVE,
            Vertical.RIGHT, DEFAULT_GAP);

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code selection}、{@code horizontal}、{@code vertical} のいずれかが null の場合
     * @throws IllegalArgumentException {@code gap} が有限でないか負の場合
     */
    public EdgeLabelPattern {
        Objects.requireNonNull(selection, "selection");
        Objects.requireNonNull(horizontal, "horizontal");
        Objects.requireNonNull(vertical, "vertical");
        LayoutChecks.requireFinite(gap, "gap");
        if (gap < 0) {
            throw new IllegalArgumentException("gap must be >= 0 but was " + gap);
        }
    }

    /** どの線分にラベルを置くか (ADR-0019 決定2)。文字寸法や水平・垂直の優先度で選択を変えない。 */
    public enum Selection {
        /** 最長の線分。長さが等しければ始点に近い方。 */
        AUTO,
        /** 始点側の最初の線分。 */
        FIRST,
        /** 終点側の最後の線分。 */
        LAST
    }

    /** 水平線分に対する文字の位置。図上の方向で判定する。 */
    public enum Horizontal {
        /** 線分の上 (Y が小さい側)。 */
        ABOVE,
        /** 線分の下 (Y が大きい側)。 */
        BELOW
    }

    /** 垂直線分に対する文字の位置。図上の方向で判定する。 */
    public enum Vertical {
        /** 線分の右 (X が大きい側)。 */
        RIGHT,
        /** 線分の左 (X が小さい側)。 */
        LEFT
    }
}
