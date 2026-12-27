package io.github.tsuyoshioiwa.pdk.routing;

/**
 * エッジ1本単位の失敗の種別。配線処理自体は完了し、そのエッジの経路だけが得られなかった原因。
 *
 * <p>グラフ全体が完了しなかった原因は {@link RoutingFailureKind} に分ける。
 * 未対応の指定や充足できない制約を黙って無視しないために、種別を機械可読にする。
 */
public enum RouteFailureKind {

    /**
     * 経路探索の結果、このエッジの経路が見つからなかった。
     * 応答から結果が取得できなかった状態 (応答欠落) とは意味が異なる。扱いは ADR-0002 を参照。
     */
    NO_ROUTE,

    /**
     * 接続点が不正。例えばノードが図形にない、接続元・接続先が接続点を持てない要素
     * ({@link Obstacle}) を指している、接続点がノードの本体の指定の向きの辺上にない。
     */
    INVALID_ENDPOINT,

    /** 制約を充足する経路がない。例えば必須通過点が障害物の中にある、返った経路が禁止領域を横切る、接続方向に合わない。 */
    UNSATISFIABLE_CONSTRAINT,

    /**
     * 未対応の指定。例えば現バージョンで対応していない必須通過点 (VIA)。
     * routing が判定できない指定は、application が配線を呼ぶ前に判定し、同じ種別で集約する。
     */
    UNSUPPORTED_CONSTRAINT
}
