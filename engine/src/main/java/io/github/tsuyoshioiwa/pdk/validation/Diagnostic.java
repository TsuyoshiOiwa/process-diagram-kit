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
 * <p>重大度は {@link DiagnosticCode#severity()} からだけ決まる (ADR-0010)。検査処理は {@link #of} で生成する。
 * 重大度を引数に取るコンストラクターは、コードと矛盾する値を拒否する。呼び出し側が任意に上書きする経路はない。
 * {@link #severity()}、{@link #isError()}、{@link #display()} と描画可否
 * ({@link FixedRouteValidator.EdgeValidation#drawable()}) は同じ判定に従う。
 *
 * <p>診断は違反を報告するだけで、入力を修正しない。「経路を変更しないこと」と「描画対象に採るか」は別の判断で、
 * 後者は {@link FixedRouteValidator.Result} が辺ごとに返す。
 *
 * @param code       検査コード。文言ではなくこの値で識別する
 * @param severity   重大度。{@code code.severity()} と等しい
 * @param diagramId  図の ID
 * @param edgeId     エッジの ID
 * @param end        対象の端。端に関係しない検査 (有効な区間がない、禁止領域への侵入) では空
 * @param subjectIds 対象の要素 ID。図形の入力順。重複なし。対象がなければ空。不変コピーを持つ
 * @param message    原因。辺 ID と対象を含む、人が読める文言
 */
public record Diagnostic(DiagnosticCode code, Severity severity, String diagramId, EdgeId edgeId,
        Optional<EdgeEnd> end, List<String> subjectIds, String message) {

    /** 表示用の文面の区切り (全角スペース)。 */
    private static final String SEPARATOR = "\u3000";

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code code}、{@code severity}、{@code edgeId}、{@code end}、{@code subjectIds} が null の場合
     *         ({@code subjectIds} の要素が null の場合も含む)
     * @throws IllegalArgumentException {@code severity} が {@code code.severity()} と異なる場合、
     *         {@code diagramId} または {@code message} が空白の場合 ({@code diagramId} と {@code message} が null の場合は
     *         {@code NullPointerException})
     */
    public Diagnostic {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(severity, "severity");
        if (severity != code.severity()) {
            throw new IllegalArgumentException(
                    "severity " + severity + " contradicts the severity of code " + code + " (" + code.severity() + ")");
        }
        diagramId = requireNonBlank(diagramId, "diagramId");
        Objects.requireNonNull(edgeId, "edgeId");
        end = Objects.requireNonNull(end, "end");
        subjectIds = List.copyOf(Objects.requireNonNull(subjectIds, "subjectIds"));
        message = requireNonBlank(message, "message");
    }

    /**
     * 重大度を {@code code} から取得した診断を作る。検査処理はこちらを使い、重大度を個別に指定しない。
     *
     * @param code       検査コード
     * @param diagramId  図の ID。空白でない
     * @param edgeId     エッジの ID
     * @param end        対象の端。なければ空
     * @param subjectIds 対象の要素 ID。なければ空
     * @param message    原因。空白でない
     * @return 重大度が {@code code.severity()} の診断
     * @throws NullPointerException 引数または {@code subjectIds} の要素が null の場合
     * @throws IllegalArgumentException {@code diagramId} または {@code message} が空白の場合
     */
    public static Diagnostic of(DiagnosticCode code, String diagramId, EdgeId edgeId, Optional<EdgeEnd> end,
            List<String> subjectIds, String message) {
        return new Diagnostic(code, code.severity(), diagramId, edgeId, end, subjectIds, message);
    }

    /**
     * 表示用の 1 行。重大度、図、辺、原因をこの順で並べる。例:
     * {@code WARNING　図 D1 の辺 F1 が禁止領域 L1、N3 を通過しています。指定経路は変更しません。}
     *
     * <p>表示層 (cli) は未実装なので、現時点では呼び出し側がこの文面をそのまま出力する。
     * JSON への整形は cli が行う。
     */
    public String display() {
        return severity + SEPARATOR + "図 " + diagramId + " の" + message;
    }

    /** この診断が ERROR か。コードの重大度で決まる。 */
    public boolean isError() {
        return code.severity() == Severity.ERROR;
    }

    private static String requireNonBlank(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }
}
