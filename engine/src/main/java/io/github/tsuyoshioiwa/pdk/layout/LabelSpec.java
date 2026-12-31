package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Rect;

import java.util.Objects;

/**
 * 図形ラベルの解決済みの内容と配置指定 (ADR-0017 決定1・2)。
 *
 * <p>diagram が型 → 具象要素 → 出現の上書きを解決した値を、選択した配置パターンの内容とともに受け取る。
 * layout は型の検索や既定値の補完をせず、配置パターン名も知らない。折り返しの真偽は解決済みで、明示した false を渡す。
 * 相対矩形と揃えは型が定義したパターンのままで、layout は個別に調整しない。
 *
 * <p>0 より大きいフォントサイズ・行高倍率・配置領域の幅と高さが必要である。有限でない値と負の幅・高さはここで拒否し、
 * 0 以下の値は {@link LayoutEngine} が {@link LayoutDiagnosticCode#INVALID_SIZE} として返す (図形の寸法と同じ分け方)。
 * 相対矩形の原点は外部配置のため負も許す。ラベルが領域を超えてもエラーにはしない。
 *
 * @param text       表示文字列。明示改行 (CRLF、LF、CR) と空白はそのまま扱い、削除しない。null は不可
 * @param fontSize   フォントサイズ (図内px)。有限値
 * @param lineHeight 行の高さの倍率。行の高さは {@code fontSize × lineHeight} (図内px)。有限値
 * @param wrap       自動折り返しの有無。有効なら行の送り幅が配置領域の幅を超える直前で改行する
 * @param area       図形本体の左上を原点とする配置領域。x、y は負も許す
 * @param horizontal 水平揃え
 * @param vertical   垂直揃え
 */
public record LabelSpec(String text, double fontSize, double lineHeight, boolean wrap, Rect area,
                        HorizontalAlignment horizontal, VerticalAlignment vertical) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code text}、{@code area}、{@code horizontal}、{@code vertical} が null の場合
     * @throws IllegalArgumentException {@code fontSize} または {@code lineHeight} が有限でない場合、
     *                                  または {@code area} の幅もしくは高さが有限でないか負の場合
     */
    public LabelSpec {
        Objects.requireNonNull(text, "text");
        LayoutChecks.requireFinite(fontSize, "fontSize");
        LayoutChecks.requireFinite(lineHeight, "lineHeight");
        Objects.requireNonNull(area, "area");
        Objects.requireNonNull(horizontal, "horizontal");
        Objects.requireNonNull(vertical, "vertical");
    }
}
