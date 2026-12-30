package io.github.tsuyoshioiwa.pdk.validation;

/**
 * 診断の重大度。
 *
 * <ul>
 *   <li>{@link #ERROR} -- 指定や経路が成立しない。対象の要素は正常な描画対象に含めない。自動修正しない。</li>
 *   <li>{@link #WARNING} -- 描画は続けられるが、利用者が確認すべき状態。対象の要素は元のまま描画対象に残す。</li>
 * </ul>
 *
 * <p>重大度は {@link DiagnosticCode#severity()} からだけ決まる (ADR-0010)。検査処理は {@link Diagnostic#of} で
 * 診断を生成し、コードと矛盾する重大度での生成は {@link Diagnostic} のコンストラクターが拒否する。
 * 呼び出し側が任意に上書きする経路はない。図全体の出力可否の判断は呼び出し側の責務である。
 */
public enum Severity {
    ERROR,
    WARNING
}
