package io.github.tsuyoshioiwa.pdk.layout;

import java.util.Objects;

/**
 * 配置の診断。コードで識別し、文言に依存しない。
 *
 * <p>診断は違反を報告するだけで、入力を修正しない。続行・停止は application が決める (ADR-0016 決定8)。
 * 診断に対応する要素は {@link LayoutResult} に含まれない。
 *
 * @param code      診断コード
 * @param subjectId 対象の ID。コンテナと図形は出現ID、辺は辺ID
 * @param message   文言。対象の ID と原因を含む
 */
public record LayoutDiagnostic(LayoutDiagnosticCode code, String subjectId, String message) {

    private static final String SEPARATOR = "　";

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException いずれかの成分が null の場合
     * @throws IllegalArgumentException {@code subjectId} または {@code message} が空白の場合
     */
    public LayoutDiagnostic {
        Objects.requireNonNull(code, "code");
        LayoutChecks.requireNonBlank(subjectId, "subjectId");
        LayoutChecks.requireNonBlank(message, "message");
    }

    /**
     * 表示用の文字列。コード、全角空白、文言の順。
     *
     * @return コードと文言をつないだ文字列
     */
    public String display() {
        return code + SEPARATOR + message;
    }
}
