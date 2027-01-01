package io.github.tsuyoshioiwa.pdk.layout;

import java.util.Objects;

/**
 * 配置の診断。コードで識別し、文言に依存しない。
 *
 * <p>診断は違反を報告するだけで、入力を修正しない。続行・停止は application が決める (ADR-0016 決定8)。
 * 診断に対応する要素は {@link LayoutResult} に含まれない。
 *
 * <p>辺ラベル配置 ({@link EdgeLabelPlacer}) では、この型は配置の不成立 (フォントが読めない、座標を表せない) だけを表し、
 * {@link EdgeLabelResult#failure()} に入る。配置した上での注意は {@link EdgeLabelWarning} で返し、この型には入れない。
 *
 * @param code      診断コード
 * @param subjectId 対象の ID。コンテナと図形は出現ID、辺は辺ID
 * @param message   文言。原因と、原因に関わる参照先 (親、接続元・接続先、点列の基準) の ID を含む。
 *                  対象自身の ID は {@link #display()} が別に出すため含めない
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
     * 表示用の文字列。コード、全角空白、対象 ID を角括弧で囲んだもの、全角空白、文言の順。
     * 例: {@code UNKNOWN_PARENT　[a]　親 `missing` が配置されていないため配置しない}。
     * 同じ原因で複数の要素が不成立でも、この文字列だけで対象を区別できる。分岐には {@link #code()} を使う。
     *
     * @return コード、対象 ID、文言をつないだ文字列
     */
    public String display() {
        return code + SEPARATOR + "[" + subjectId + "]" + SEPARATOR + message;
    }
}
