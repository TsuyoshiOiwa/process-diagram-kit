package io.github.tsuyoshioiwa.pdk.validation;

/**
 * 診断の重大度。
 *
 * <ul>
 *   <li>{@link #ERROR} -- 指定や経路が成立しない。対象の要素は正常な描画対象に含めない。自動修正しない。</li>
 *   <li>{@link #WARNING} -- 描画は続けられるが、利用者が確認すべき状態。対象の要素は元のまま描画対象に残す。</li>
 * </ul>
 *
 * <p>重大度は検査ごとに検証処理が決める。図全体の出力可否の判断は呼び出し側の責務である。
 */
public enum Severity {
    ERROR,
    WARNING
}
