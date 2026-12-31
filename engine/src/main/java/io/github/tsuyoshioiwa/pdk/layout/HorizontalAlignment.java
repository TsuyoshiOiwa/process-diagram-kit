package io.github.tsuyoshioiwa.pdk.layout;

/**
 * ラベルの水平揃え (ADR-0017 決定2)。
 *
 * <p>各行を行の送り幅で配置領域に揃える。送り幅が領域の幅を超えるときも同じ計算を使い、はみ出しても位置を戻さない。
 */
public enum HorizontalAlignment {
    /** 配置領域の左端で行を始める。 */
    LEFT,
    /** 行の送り幅を配置領域の中央に揃える。 */
    CENTER,
    /** 配置領域の右端で行を終える。 */
    RIGHT
}
