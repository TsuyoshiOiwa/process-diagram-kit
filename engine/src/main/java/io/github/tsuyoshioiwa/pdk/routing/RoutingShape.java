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
 */
public sealed interface RoutingShape permits Node, Obstacle {

    /**
     * 図全体の座標系における、経路が通ってはいけない領域。
     */
    Rect bounds();

    /**
     * 診断文言に使う要素ID。{@link RoutingRequest} 内では種類をまたいで一意である
     * ({@code Node} と {@code Obstacle} に同じ ID を指定することはできない)。
     */
    String diagnosticId();
}
