package io.github.tsuyoshioiwa.pdk.layout;

/**
 * ラベルの垂直揃え (ADR-0017 決定2)。
 *
 * <p>全行の行ボックス (行の高さ × 行数) を配置領域に揃える。行ボックスの合計が領域の高さを超えるときも同じ計算を使い、
 * はみ出しても位置を戻さない。
 */
public enum VerticalAlignment {
    /** 先頭行の行ボックスを配置領域の上端に揃える。 */
    TOP,
    /** 行ボックスの合計を配置領域の中央に揃える。 */
    CENTER,
    /** 最終行の行ボックスを配置領域の下端に揃える。 */
    BOTTOM
}
