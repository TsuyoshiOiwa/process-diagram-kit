package io.github.tsuyoshioiwa.pdk.application;

/**
 * 診断の重大度 (ADR-0023 決定1)。{@link BuildDiagnostic#severity()} に入る。INFO は設けない。
 *
 * <ul>
 *   <li>{@link #ERROR} -- 次の工程へ進めない不成立。同じ工程で検出できる診断を集約した後、ERROR が 1 件でもあれば止まる
 *       (ADR-0022 決定4)。</li>
 *   <li>{@link #WARNING} -- 続行するが、作図者が確認すべき状態。</li>
 * </ul>
 *
 * <p>application 独自の型で、validation の {@code Severity} とは別である。{@link Diagnostics} が変換し、
 * 変換で重大度を ERROR へ昇格させない (FIXED の禁止領域への侵入は WARNING のまま)。
 *
 * <p>宣言順 (ERROR、WARNING) がそのまま表示順の第 1 項目になる (ADR-0023 決定4)。整列は {@link Diagnostics#DISPLAY_ORDER}。
 */
public enum Severity {
    /** 次の工程へ進めない不成立。ERROR が 1 件でもあれば、それまでの診断を保持して止まる (ADR-0022 決定4)。 */
    ERROR,
    /** 続行するが、作図者が確認すべき状態。 */
    WARNING
}
