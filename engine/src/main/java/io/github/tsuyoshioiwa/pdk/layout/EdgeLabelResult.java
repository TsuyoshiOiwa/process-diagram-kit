package io.github.tsuyoshioiwa.pdk.layout;

import java.util.List;

/**
 * 1 辺の辺ラベル配置の結果 ({@link EdgeLabelPlacer#place(EdgeLabelSpec)})。
 *
 * <p>配置できれば {@code label} に位置を持つ。配置した上での注意 (斜線、配置スペース不足) は {@code warnings} に入り、
 * 配置は続行する (ADR-0019 決定3)。配置できなければ {@code label} は null で、理由は {@code warnings} の
 * {@link EdgeLabelWarningCode#EDGE_LABEL_NO_USABLE_SEGMENT} (確定経路に使える線分がない。通常は届かない入力) か、
 * {@code failure} (配置の不成立。フォントが読めない、座標を表せない) のどちらかで示す。
 *
 * <p>配置しなくても文字列は失われない。呼び出し側が {@link EdgeLabelSpec} を保持し、配置結果には位置がないだけである。
 *
 * @param edgeId   辺 ID。入力の {@link EdgeLabelSpec#edgeId()} と同じ
 * @param label    配置済みの辺ラベル。配置できなければ null
 * @param warnings 警告。発生順。空なら警告はない
 * @param failure  配置の不成立。なければ null。このとき {@code label} は null
 */
public record EdgeLabelResult(String edgeId, PlacedEdgeLabel label, List<EdgeLabelWarning> warnings,
                              LayoutDiagnostic failure) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code warnings} またはその要素が null の場合
     * @throws IllegalArgumentException {@code edgeId} が空白の場合、警告や不成立の対象 ID が {@code edgeId} と違う場合、
     *                                  成分の組合せが次の規則に反する場合: {@code failure} があれば {@code label} は null。
     *                                  {@code label} が null なら {@code failure} があるか、警告に
     *                                  {@link EdgeLabelWarningCode#EDGE_LABEL_NO_USABLE_SEGMENT} がある。{@code label} があれば
     *                                  {@code failure} は null で、警告に {@code EDGE_LABEL_NO_USABLE_SEGMENT} はない
     */
    public EdgeLabelResult {
        LayoutChecks.requireNonBlank(edgeId, "edgeId");
        warnings = LayoutChecks.copy(warnings, "warnings");
        boolean noSegment = false;
        for (EdgeLabelWarning warning : warnings) {
            if (!edgeId.equals(warning.edgeId())) {
                throw new IllegalArgumentException("warning edgeId " + warning.edgeId() + " must be " + edgeId);
            }
            noSegment |= warning.code() == EdgeLabelWarningCode.EDGE_LABEL_NO_USABLE_SEGMENT;
        }
        if (failure != null) {
            if (label != null) {
                throw new IllegalArgumentException("label must be null when failure is present");
            }
            if (!edgeId.equals(failure.subjectId())) {
                throw new IllegalArgumentException("failure subjectId " + failure.subjectId() + " must be " + edgeId);
            }
        }
        if (label == null) {
            if (failure == null && !noSegment) {
                throw new IllegalArgumentException(
                        "a missing label needs a failure or an EDGE_LABEL_NO_USABLE_SEGMENT warning");
            }
        } else if (noSegment) {
            throw new IllegalArgumentException("EDGE_LABEL_NO_USABLE_SEGMENT warning requires label to be null");
        }
    }

    /**
     * 配置できたか。
     *
     * @return {@code label} があれば true
     */
    public boolean isPlaced() {
        return label != null;
    }

    /**
     * 警告があるか。
     *
     * @return 警告が 1 件でもあれば true
     */
    public boolean hasWarnings() {
        return !warnings.isEmpty();
    }
}
