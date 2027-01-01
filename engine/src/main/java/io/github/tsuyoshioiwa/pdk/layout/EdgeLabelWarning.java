package io.github.tsuyoshioiwa.pdk.layout;

import java.util.Objects;

/**
 * 辺ラベル配置の警告。配置は続行し、入力を修正しない (ADR-0019 決定3)。
 *
 * <p>{@link LayoutDiagnostic} は配置の不成立 (要素を結果から除く) を表すのに対し、この型は配置した上での注意を表す。
 * 重大度は常に WARNING なので持たせない。呼び出し側は {@link #code()} で分岐し、文言に依存しない。
 *
 * @param code    警告の種類
 * @param edgeId  対象の辺 ID
 * @param message 文言。原因と、原因に関わる値 (線分、長さ、送り幅) を含む。対象自身の ID は {@link #display()} が別に出すため含めない
 */
public record EdgeLabelWarning(EdgeLabelWarningCode code, String edgeId, String message) {

    private static final String SEPARATOR = "　";

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code code} が null の場合
     * @throws IllegalArgumentException {@code edgeId} または {@code message} が空白の場合
     */
    public EdgeLabelWarning {
        Objects.requireNonNull(code, "code");
        LayoutChecks.requireNonBlank(edgeId, "edgeId");
        LayoutChecks.requireNonBlank(message, "message");
    }

    /**
     * 表示用の文字列。コード、全角空白、辺 ID を角括弧で囲んだもの、全角空白、文言の順 ({@link LayoutDiagnostic#display()} と同じ形式)。
     * 例: {@code EDGE_LABEL_INSUFFICIENT_SPACE　[e]　ラベルの最大送り幅 132.0 が…}。
     *
     * @return コード、辺 ID、文言をつないだ文字列
     */
    public String display() {
        return code + SEPARATOR + "[" + edgeId + "]" + SEPARATOR + message;
    }
}
