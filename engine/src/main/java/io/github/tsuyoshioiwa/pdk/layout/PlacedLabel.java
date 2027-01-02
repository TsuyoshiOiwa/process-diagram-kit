package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Rect;

import java.util.List;
import java.util.Objects;

/**
 * 配置済みの図形ラベル。
 *
 * <p>図形本体、配置領域、実描画領域を区別する (ADR-0017 決定5)。配置領域は図形本体の左上を原点とする相対矩形を
 * 図全体の座標に移したもので、クリップには使わない。実描画領域は各行のインクが占める矩形を囲む最小の軸平行矩形で、
 * 配置領域で切り取らず、配線の余白も含めない。見出しを含むラベルは配線の障害物にしない (ADR-0019 決定1)。
 *
 * <p>ラベルが領域を超えても全文を行として返し、診断は出さない (ADR-0017 決定3)。座標は有限値で、グリッドに再整列しない。
 *
 * @param area  配置領域。図全体の座標系
 * @param lines 行の並び。上から順に 1 行以上
 * @param ink   実描画領域。図全体の座標系。全行にインクがなければ (空文字、空白のみ) null
 */
public record PlacedLabel(Rect area, List<LabelLine> lines, Rect ink) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code area}、{@code lines}、または {@code lines} の要素が null の場合
     * @throws IllegalArgumentException {@code lines} が空の場合
     */
    public PlacedLabel {
        Objects.requireNonNull(area, "area");
        lines = LayoutChecks.copy(lines, "lines");
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("lines must not be empty");
        }
    }
}
