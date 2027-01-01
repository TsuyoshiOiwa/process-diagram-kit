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
 *
 * <p>接続先はどの {@code Node} にも解決できるようになったので (ADR-0020 決定1・3)、未解決の端は
 * {@link #FIXED_END_UNRESOLVED} の 1 つで表す。
 */
public enum DiagnosticCode {

    // ---- 固定経路の検査 (ADR-0009)。この 5 つは ERROR ----

    /** 接続先のノード ID が、図形の一覧のどこにもない。{@code end} は対象の端、{@code subjectIds} はそのノード ID 1 件。 */
    FIXED_END_UNRESOLVED(Severity.ERROR),
    /**
     * 接続点がノードの本体の指定辺上にない。{@code end} は対象の端、{@code subjectIds} はノード ID 1 件。
     * 解決済みの辺・明示方向と不成立の辺は {@code message} に含める。
     * 角の接続点では、解決済みの辺と明示方向の両方で本体の辺上にあることを要求する (ADR-0010)。
     * 通過可否にかかわらず検査する (ADR-0020 決定1)。
     */
    FIXED_END_OFF_EDGE(Severity.ERROR),
    /** 固定経路の始点または終点が、確定した接続点に一致しない。{@code end} は対象の端、{@code subjectIds} は空。
     * 期待座標と実座標は {@code message} に含める。 */
    FIXED_ROUTE_ENDPOINT_MISMATCH(Severity.ERROR),
    /** 固定経路の全区間の長さが 0 で、有効な区間がない。向きも侵入も判定しない。{@code end} と {@code subjectIds} は空。 */
    FIXED_ROUTE_NO_SEGMENT(Severity.ERROR),
    /** 利用者が明示した接続方向と経路の最初 (最後) の変位が矛盾する。{@code end} は対象の端、{@code subjectIds} は空。
     * 指定方向と実際の変位は {@code message} に含める。 */
    FIXED_DIRECTION_MISMATCH(Severity.ERROR),

    // ---- 固定経路の検査。これは WARNING ----

    /** 固定経路が禁止領域 (本体 + 余白) の内部を通る。禁止領域は {@code Node.obstacle()} が true のノードだけが持つ。
     * {@code end} は空、{@code subjectIds} は侵入した図形 ID (図形の入力順、重複なし)。経路は変更しない。
     * ERROR と併発しても WARNING のまま。 */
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
