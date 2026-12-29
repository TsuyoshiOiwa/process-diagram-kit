package io.github.tsuyoshioiwa.pdk.validation;

import io.github.tsuyoshioiwa.pdk.routing.EdgeId;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * FIXED の配線前検査で見つかった問題。
 *
 * <p>重大度は検査コードから決まる ({@link #severity()})。禁止領域への侵入だけが WARNING で、それ以外は
 * ERROR。対象の端は {@link #end()} に、侵入した図形 ID は {@link #elementIds()} に、メッセージを解析しなくても
 * 追跡できる形で保持する。図形 ID は図形の入力順で重複しない。
 *
 * @param diagramId   図のID
 * @param edgeId      辺のID
 * @param code        安定した検査コード
 * @param end         対象の端。経路全体の問題なら空
 * @param elementIds  対象の要素ID、または侵入した図形ID。入力順で重複しない
 * @param message     原因を表す文面
 */
public record FixedRouteDiagnostic(
        String diagramId,
        EdgeId edgeId,
        Code code,
        Optional<End> end,
        List<String> elementIds,
        String message) {

    /** 診断の重大度。ERROR の辺は正常な描画対象に含めない。WARNING だけの辺は描画を続ける。 */
    public enum Severity {
        ERROR,
        WARNING
    }

    /** 辺のどちらの端に問題があるか。 */
    public enum End {
        SOURCE,
        TARGET
    }

    /** 安定した検査コード。重大度はコードごとに固定する。 */
    public enum Code {
        /** 接続先のノード ID が図形のどこにもない。 */
        UNKNOWN_NODE(Severity.ERROR),
        /** 接続点を持てない要素 (接続できない禁止領域) を接続先に指定した。 */
        NON_CONNECTABLE_SHAPE(Severity.ERROR),
        /** 接続点がノードの本体の指定辺上にない。 */
        ENDPOINT_NOT_ON_SIDE(Severity.ERROR),
        /** 固定経路の始点または終点が確定した接続点と一致しない。 */
        ENDPOINT_MISMATCH(Severity.ERROR),
        /** 区間に長さがある区間が一つもない。有効な区間がない経路。 */
        NO_EFFECTIVE_SEGMENT(Severity.ERROR),
        /** 明示した接続方向と経路の変位が矛盾する。 */
        DIRECTION_CONFLICT(Severity.ERROR),
        /** 経路がノード本体・ラベル・見出し・余白の禁止領域の内部を通る。 */
        FORBIDDEN_AREA_INTRUSION(Severity.WARNING);

        private final Severity severity;

        Code(Severity severity) {
            this.severity = severity;
        }

        /** この検査コードの重大度。 */
        public Severity severity() {
            return severity;
        }
    }

    public FixedRouteDiagnostic {
        Objects.requireNonNull(diagramId, "diagramId");
        if (diagramId.isBlank()) {
            throw new IllegalArgumentException("diagramId must not be blank");
        }
        Objects.requireNonNull(edgeId, "edgeId");
        Objects.requireNonNull(code, "code");
        end = Objects.requireNonNull(end, "end");
        elementIds = List.copyOf(Objects.requireNonNull(elementIds, "elementIds"));
        for (String elementId : elementIds) {
            Objects.requireNonNull(elementId, "elementIds must not contain null");
        }
        Objects.requireNonNull(message, "message");
        if (message.isBlank()) {
            throw new IllegalArgumentException("message must not be blank");
        }
    }

    /** この診断の重大度。検査コードから決まる。 */
    public Severity severity() {
        return code.severity();
    }

    /**
     * 利用者向けの表示文面。禁止領域の警告は図・辺・図形 ID と、指定経路を維持することを示す。
     * 例: {@code WARNING　図 D1 の辺 F1 が禁止領域 L1、N3 を通過しています。指定経路を維持します。}
     */
    public String displayText() {
        if (code == Code.FORBIDDEN_AREA_INTRUSION) {
            return severity() + "　図 " + diagramId + " の辺 " + edgeId.value() + " が禁止領域 "
                    + String.join("、", elementIds) + " を通過しています。指定経路を維持します。";
        }
        return severity() + "　図 " + diagramId + " の辺 " + edgeId.value() + "：" + message;
    }
}
