package io.github.tsuyoshioiwa.pdk.validation;

/**
 * 診断の検査コード。文言ではなくこの値で安定して識別する。利用者や AI エージェントがコードで分岐できるよう、
 * 名前は変えない。
 *
 * <p>各コードの重大度はここで決まる (ADR-0010)。{@link Diagnostic#severity()} はこの値と同じであり、
 * 検査処理が重大度を個別に指定することはない。コードと矛盾する重大度での生成は拒否される。
 *
 * <p>{@code FIXED_} で始まるコードは固定経路 (配線方式 FIXED) の配線前検査 ({@link FixedRouteValidator})。
 * 経路として成立しない指定は ERROR で該当する辺を描画対象から除き、描画は続けられるが利用者が確認すべき状態は
 * WARNING で元の経路を描画対象に残す。
 */
public enum DiagnosticCode {

    // ---- 固定経路の検査 (ADR-0009)。この 6 つは ERROR ----

    /** 接続先のノード ID が、図形の一覧のどこにもない。対象の端とノード ID を返す。 */
    FIXED_END_UNRESOLVED(Severity.ERROR),
    /** 接続先の ID が接続点を持てない要素 (外部ラベル・見出しなどの禁止領域) を指している。対象の端と要素 ID を返す。 */
    FIXED_END_NOT_CONNECTABLE(Severity.ERROR),
    /**
     * 接続点がノードの本体の指定辺上にない。対象の端・ノード ID と、不成立の理由 (解決済みの辺・明示方向) を返す。
     * 角の接続点では、解決済みの辺と明示方向の両方で本体の辺上にあることを要求する (ADR-0010)。
     */
    FIXED_END_OFF_EDGE(Severity.ERROR),
    /** 固定経路の始点または終点が、確定した接続点に一致しない。対象の端・期待座標・実座標を返す。 */
    FIXED_ROUTE_ENDPOINT_MISMATCH(Severity.ERROR),
    /** 固定経路の全区間の長さが 0 で、有効な区間がない。向きも侵入も判定しない。 */
    FIXED_ROUTE_NO_SEGMENT(Severity.ERROR),
    /** 利用者が明示した接続方向と経路の最初 (最後) の変位が矛盾する。対象の端・指定方向・実際の変位を返す。 */
    FIXED_DIRECTION_MISMATCH(Severity.ERROR),

    // ---- 固定経路の検査。これは WARNING ----

    /** 固定経路が禁止領域 (本体 + 余白) の内部を通る。対象の図形 ID を図形の入力順で返す。経路は変更しない。 */
    FIXED_FORBIDDEN_AREA_INTRUSION(Severity.WARNING);

    private final Severity severity;

    DiagnosticCode(Severity severity) {
        this.severity = severity;
    }

    /** このコードの重大度。診断の重大度はここからだけ決まる。 */
    public Severity severity() {
        return severity;
    }
}
