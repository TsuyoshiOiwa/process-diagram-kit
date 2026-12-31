package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Rect;

/**
 * 配線対象の図形。自動配線の経路が通ってはいけない領域を持つ要素で、接続点を持てるかどうかで
 * 2 つの型に分ける (ADR-0006 決定1)。
 *
 * <ul>
 *   <li>{@link Node} -- 接続点を持てる矩形 (タスク・イベント・ゲートウェイなどの本体)。
 *       {@link Endpoint#nodeId()} が解決するのはこの型だけである。</li>
 *   <li>{@link Obstacle} -- 接続点を持てない禁止領域 (外部ラベル、Pool・Lane の見出しなど)。</li>
 * </ul>
 *
 * <p>種類を型で分けることで、ラベルや見出しの ID を接続先に指定しても、文字列の一致だけで受理されて
 * その要素の辺に配線されることがない。そのエッジは {@code INVALID_ENDPOINT} として理由とともに返る。
 * 何を接続先にできるかは呼び出し側 (application) が決めて渡す。routing は「接続点を持てるか」だけを知る。
 *
 * <p>本体 {@link #body()} と余白 {@link #margin()} は別に持つ (ADR-0006 決定2)。呼び出し側は余白を矩形に
 * 加算しない。余白は図形の四周への一様な幅で、経路が本体から最低限離れる距離 (最低保証距離、硬い制約) である。
 * 禁止領域は {@link #forbidden()} の 1 箇所で計算する。
 */
public sealed interface RoutingShape permits Node, Obstacle {

    /**
     * 本体。
     *
     * @return ノードなら図形の矩形、禁止領域ならラベル・見出しの矩形。図全体の座標系
     */
    Rect body();

    /**
     * 余白 (px)。
     *
     * @return 余白。有限で 0 以上
     */
    double margin();

    /**
     * 禁止領域。本体を上下左右に {@link #margin()} だけ広げた矩形。経路はこの領域の内部を通ってはいけない
     * (境界に触れるだけはよい)。ただし接続元・接続先については、接続点から指定方向へ直進して抜けるまでの
     * 区間に限って通過を許容する (ADR-0006 決定4)。
     *
     * <p>呼び出すたびに新しい矩形を作る。図形数 × 辺数の回数呼ばないこと。要求ごとに図形について 1 回だけ
     * 計算し、辺間で使い回す。
     *
     * @return 禁止領域 (= 本体 + 余白)。呼ぶたびに新しい矩形
     */
    default Rect forbidden() {
        return body().expand(margin());
    }

    /**
     * 診断文言に使う要素ID。{@link RoutingRequest} 内では種類をまたいで一意である
     * ({@code Node} と {@code Obstacle} に同じ ID を指定することはできない)。
     *
     * @return 診断文言に使う要素ID。{@link Node} は {@link NodeId#value()}、{@link Obstacle} は {@code id}
     */
    String diagnosticId();
}
