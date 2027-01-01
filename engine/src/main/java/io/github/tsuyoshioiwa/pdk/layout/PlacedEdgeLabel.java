package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;

import java.util.List;
import java.util.Objects;

/**
 * 配置済みの辺ラベル ({@link EdgeLabelResult#label()})。
 *
 * <p>選択した線分、ラベル全体の領域、各行のベースライン上の描画開始点、実描画領域を図全体の座標系で返す
 * (ADR-0019 決定2)。scene・render は {@code lines} をそのまま描き、改行位置を再計算しない。
 *
 * <p>ラベル全体の領域は全行の行ボックス (送り幅 × 行の高さ) を囲む最小の軸平行矩形で、インクより大きくなることがある。
 * 行ボックスで中央揃えと配線との間隔を決めるため、実描画領域 ({@code ink}) と区別する。文字は横書きで回転しない。
 *
 * @param segmentIndex 選択した線分の索引。{@code EdgeLabelSpec.route} の第 {@code segmentIndex} 点とその次の点を結ぶ線分 (0 から数える)
 * @param segment      選択した線分
 * @param area         ラベル全体の領域。全行の行ボックスを囲む最小の軸平行矩形
 * @param lines        行の並び。上から順に 1 行以上
 * @param ink          実描画領域。全行にインクがなければ (空文字、空白のみ) null
 */
public record PlacedEdgeLabel(int segmentIndex, Segment segment, Rect area, List<LabelLine> lines, Rect ink) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code segment}、{@code area}、{@code lines}、または {@code lines} の要素が null の場合
     * @throws IllegalArgumentException {@code segmentIndex} が負の場合、または {@code lines} が空の場合
     */
    public PlacedEdgeLabel {
        if (segmentIndex < 0) {
            throw new IllegalArgumentException("segmentIndex must be >= 0 but was " + segmentIndex);
        }
        Objects.requireNonNull(segment, "segment");
        Objects.requireNonNull(area, "area");
        lines = LayoutChecks.copy(lines, "lines");
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("lines must not be empty");
        }
    }
}
