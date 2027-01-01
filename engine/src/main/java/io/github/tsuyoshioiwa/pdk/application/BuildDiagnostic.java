package io.github.tsuyoshioiwa.pdk.application;

import java.util.List;
import java.util.Objects;

/**
 * 図のビルド中に各工程が返す診断の共通型 (ADR-0023 決定1)。重大度、発生工程、コード、対象、原因を持つ。
 *
 * <p>各パッケージは固有の診断型を維持し、application が {@link Diagnostics} でこの型へ変換する。エラーと警告は
 * 1 つのリストで返し、表示順は {@link Diagnostics#sorted(List)} で整列する (ADR-0023 決定4)。
 * 呼び出し側は {@link #severity()}、{@link #phase()}、{@link #code()} で分岐し、{@link #message()} には依存しない。
 * 人向けの文面や JSON への整形は cli が担当する。
 *
 * <p>図の内容の不成立は例外ではなくこの型で返す。コンストラクタが例外を投げるのは呼び出し側の誤り (null、空白) だけである。
 *
 * <p>この型は不変で、複数スレッドから同じインスタンスを使える。
 *
 * @param severity  重大度。{@link Severity#ERROR} か {@link Severity#WARNING} (INFO はない)
 * @param phase     発生工程。{@link Phase} の宣言順が工程順
 * @param code      発生元のコードの名前 ({@code Enum.name()})。各パッケージのコード一覧は application に複製しない。
 *                  発生工程は {@code phase} から識別できる。null と空白は認めない
 * @param targetIds 作図者が原本で追跡できる出現 ID・辺 ID。対象を先頭に、関連対象を元の順で続ける
 *                  (例: FIXED 検査なら辺 ID、次に侵入した図形の ID)。対象を特定できなければ空。
 *                  グループ専用の ID、仮想ノードや分割辺の内部 ID (VIA の区間、仮想要素) は入れない。
 *                  <b>並びには役割がある (先頭が対象) ので、1 件の診断の中では並べ替えない</b>
 *                  (整列は診断どうしの比較だけ)。不変コピーを持ち、null 要素は認めない
 * @param message   原因の説明。変換元の文言 (message、reason) をそのまま引き継ぐ。null と空白は認めない
 */
public record BuildDiagnostic(Severity severity, Phase phase, String code, List<String> targetIds, String message) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code severity}、{@code phase}、{@code code}、{@code targetIds}、{@code message} の
     *         いずれかが null の場合、または {@code targetIds} に null が含まれる場合
     * @throws IllegalArgumentException {@code code} または {@code message} が空白の場合
     */
    public BuildDiagnostic {
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(phase, "phase");
        code = requireNonBlank(code, "code");
        targetIds = List.copyOf(Objects.requireNonNull(targetIds, "targetIds"));
        message = requireNonBlank(message, "message");
    }

    /**
     * この診断が ERROR か。リスト全体に ERROR があるかは {@link Diagnostics#hasErrors(List)} で調べる。
     *
     * @return {@link #severity()} が {@link Severity#ERROR} なら true
     */
    public boolean isError() {
        return severity == Severity.ERROR;
    }

    private static String requireNonBlank(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }
}
