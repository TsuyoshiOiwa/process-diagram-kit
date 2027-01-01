package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;

import java.util.List;
import java.util.Objects;

/**
 * 辺ラベルの解決済みの文字条件と確定経路 ({@link EdgeLabelPlacer} の入力。ADR-0019 決定2、ADR-0022 決定3)。
 *
 * <p>配線が確定した後に作る。diagram が 型 → 個別の辺 の上書きを解決した文字列・フォントサイズ・行高倍率・折返し幅と、
 * 選択した配置パターンの内容を受け取る。layout は型の検索や既定値の補完をせず、パターン名も知らない。
 *
 * <p>折返し幅は明示されたときだけ折り返しに使う ({@code wrapWidth} が null なら明示改行だけを保持し、折り返さない)。
 * 線分の長さから折返し幅を決めることはしない。同じ文字列でも経路によって行数が変わると、実描画領域の高さが変わるためである。
 * この扱いは採択済みの ADR に規定がなく (ADR-0019 の未決定・検証事項)、採用案として実装している (未決)。
 *
 * <p>0 より大きいフォントサイズ・行高倍率・折返し幅が必要で、0 以下はここで拒否する (図形ラベルの {@link LabelSpec} が
 * 0 以下を {@link LayoutDiagnosticCode#INVALID_SIZE} として返すのとは分ける。辺ラベルは配置前に値が揃っている)。
 *
 * @param edgeId    辺 ID。診断の対象に使う
 * @param route     確定経路。始点・折れ点・終点を順に並べた点列 (図全体の座標系)。2 点以上。不変コピーを持つ
 * @param text      表示文字列。明示改行 (CRLF、LF、CR) と空白はそのまま扱う。空文字は空 1 行のラベル
 * @param fontSize  フォントサイズ (図内px)。0 より大きい有限値
 * @param lineHeight 行の高さの倍率。行の高さは {@code fontSize × lineHeight} (図内px)。0 より大きい有限値
 * @param wrapWidth 折返し幅 (図内px)。null なら折り返さない (既定)。指定するなら 0 より大きい有限値。
 *                  明示された幅だけで折り返し、線分の長さからは決めない (採用案。採択済みの ADR に規定がない)
 * @param pattern   配置パターン
 */
public record EdgeLabelSpec(String edgeId, List<Point> route, String text, double fontSize, double lineHeight,
                            Double wrapWidth, EdgeLabelPattern pattern) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code edgeId}、{@code route}、{@code route} の要素、{@code text}、{@code pattern} が null の場合
     * @throws IllegalArgumentException {@code edgeId} が空白の場合、{@code route} が 2 点未満の場合、
     *                                  {@code fontSize}、{@code lineHeight}、{@code wrapWidth} (null でないとき) が有限でないか 0 以下の場合
     */
    public EdgeLabelSpec {
        LayoutChecks.requireNonBlank(edgeId, "edgeId");
        route = LayoutChecks.copy(route, "route");
        if (route.size() < 2) {
            throw new IllegalArgumentException(
                    "route must contain at least a start and an end but was " + route.size());
        }
        Objects.requireNonNull(text, "text");
        LayoutChecks.requirePositive(fontSize, "fontSize");
        LayoutChecks.requirePositive(lineHeight, "lineHeight");
        if (wrapWidth != null) {
            LayoutChecks.requirePositive(wrapWidth, "wrapWidth");
        }
        Objects.requireNonNull(pattern, "pattern");
    }
}
