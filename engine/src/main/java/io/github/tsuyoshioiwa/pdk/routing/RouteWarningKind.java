package io.github.tsuyoshioiwa.pdk.routing;

/**
 * 配線に成功した経路に対する警告の種別 (ADR-0012 決定14)。経路は制約を満たしているが、見た目上注意が必要な状態。
 * 呼び出し側はこの値で分岐し、{@link RouteWarning#reason()} の文言には依存しない。
 *
 * <p>正の長さの自己重複 (隣接区間の逆走、離れた区間の重なり) は警告ではなく、そのエッジの失敗
 * ({@link RouteFailureKind#UNSATISFIABLE_CONSTRAINT}) になる。隣接区間の共有頂点、直線上の必須点 (順方向への分割)、
 * 重複頂点は警告にしない。
 */
public enum RouteWarningKind {

    /** 離れた区間が 1 点で触れている。 */
    POINT_CONTACT,

    /** 経路が自分自身と交差している (少なくとも片方の内部で交わる)。 */
    SELF_CROSSING,

    /** 同じ頂点をもう一度訪れている (非連続の再訪)。 */
    REVISIT
}
