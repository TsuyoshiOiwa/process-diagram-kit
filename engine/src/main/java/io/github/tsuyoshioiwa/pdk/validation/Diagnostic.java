package io.github.tsuyoshioiwa.pdk.validation;

import io.github.tsuyoshioiwa.pdk.routing.EdgeId;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 検証処理が返す診断 1 件。図 ID・辺 ID・検査コード・重大度・原因を含む (ADR-0009)。
 *
 * <p>対象の端 ({@link #end()}) と対象の要素 ID ({@link #subjectIds()}) は構造化して持つので、
 * {@link #message()} を解析しなくても追跡できる。{@code subjectIds} は検査ごとに意味が決まる。
 * 禁止領域への侵入なら侵入した図形 ID (図形の入力順、重複なし)、接続先の解決や辺上の判定ならノード ID か
 * 接続できない要素の ID、始点・終点の不一致や方向の矛盾、有効な区間がないことなら空である。
 *
 * <p>診断は違反を報告するだけで、入力を修正しない。
 *
 * @param code       検査コード。文言ではなくこの値で識別する
 * @param severity   重大度
 * @param diagramId  図の ID
 * @param edgeId     エッジの ID
 * @param end        対象の端。端に関係しない検査 (有効な区間がない、禁止領域への侵入) では空
 * @param subjectIds 対象の要素 ID。図形の入力順。重複なし。対象がなければ空
 * @param message    原因。辺 ID と対象を含む、人が読める文言
 */
public record Diagnostic(DiagnosticCode code, Severity severity, String diagramId, EdgeId edgeId,
        Optional<EdgeEnd> end, List<String> subjectIds, String message) {

    /** 表示用の文面の区切り (全角スペース)。 */
    private static final String SEPARATOR = "\u3000";

    public Diagnostic {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(severity, "severity");
        diagramId = requireNonBlank(diagramId, "diagramId");
        Objects.requireNonNull(edgeId, "edgeId");
        end = Objects.requireNonNull(end, "end");
        subjectIds = List.copyOf(Objects.requireNonNull(subjectIds, "subjectIds"));
        message = requireNonBlank(message, "message");
    }

    /**
     * 表示用の 1 行。重大度、図、辺、原因をこの順で並べる。例:
     * {@code WARNING　図 D1 の辺 F1 が禁止領域 L1、N3 を通過しています。指定経路を維持します。}
     *
     * <p>表示層 (cli) は未実装なので、現時点では呼び出し側がこの文面をそのまま出力する。
     * JSON への整形は cli が行う。
     */
    public String display() {
        return severity + SEPARATOR + "図 " + diagramId + " の" + message;
    }

    /** この診断が ERROR か。 */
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
