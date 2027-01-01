package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Rect;

import java.util.Objects;

/**
 * 配線対象の図形 (ノード)。タスク・イベント・ゲートウェイなどの本体、Pool・Lane などのコンテナ、辺の端点にならない
 * 注釈などの図形を、型によらずこの 1 つの型で渡す (ADR-0020 決定1・3)。
 *
 * <p>{@link Endpoint#nodeId()} はこの型の ID に解決する。どの {@code Node} も接続点を持てる。接続点は本体 {@code body} の
 * 辺上に置き、指定方向から出る。通過可否 ({@code obstacle}) にかかわらず、接続点が本体の指定辺上にあることと、
 * 経路が接続方向を守ることは検査される。
 *
 * <p>{@code obstacle} は、この配線要求の中でこの図形の禁止領域 (本体 + 余白) の内部を経路が通ってはいけないかどうか。
 * 図形の型に固定する属性ではなく、辺と図形の z から呼び出し側 (application) が要求ごとに決める判定結果である
 * (ADR-0018 決定1、ADR-0020 決定3)。
 * <ul>
 *   <li>{@code true} -- 禁止領域 {@link #forbidden()} (= 本体 + 余白) の内部を通ってはいけない。辺は自分の接続点から
 *       指定方向へ直進して禁止領域を抜けるまでの区間に限って、自分の接続ノードの余白を通過できる (ADR-0006 決定4)。</li>
 *   <li>{@code false} -- 本体の内部の通過・再侵入が許され、余白は適用しない (禁止領域を作らない)。</li>
 * </ul>
 *
 * <p>余白は呼び出し側で矩形に加算しない。接続点は余白の外周ではなく本体の辺上に置く。余白は {@code obstacle} が
 * {@code true} のときだけ使うが、{@code false} でも有限で 0 以上でなければならない (入力の誤りは余白の使われ方にかかわらず拒否する)。
 *
 * @param id       ノードのID。{@link RoutingRequest} 内で一意
 * @param body     図全体の座標系における本体の矩形
 * @param margin   余白 (px)。有限で 0 以上。本体の四周への一様な幅。{@code obstacle} が {@code true} のときだけ適用する
 * @param obstacle この要求で禁止領域を作る (経路が本体 + 余白の内部を通ってはいけない) かどうか
 */
public record Node(NodeId id, Rect body, double margin, boolean obstacle) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code id} または {@code body} が null の場合
     * @throws IllegalArgumentException {@code margin} が有限でないか、負の場合 ({@code obstacle} の値にかかわらない)
     */
    public Node {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(body, "body");
        margin = Margins.requireValid(margin);
    }

    /**
     * 禁止領域。本体を上下左右に {@link #margin()} だけ広げた矩形。経路はこの領域の内部を通ってはいけない
     * (境界に触れるだけはよい)。ただし接続元・接続先については、接続点から指定方向へ直進して抜けるまでの
     * 区間に限って通過を許容する (ADR-0006 決定4)。
     *
     * <p>{@code obstacle} が {@code true} のノードにだけ使う。{@code false} のノードの余白は禁止領域にも探索用の
     * 計算にも加えない (ADR-0020 決定3)。呼び出すたびに新しい矩形を作る。図形数 × 辺数の回数呼ばないこと。
     * 要求ごとにノードについて 1 回だけ計算し ({@code RouteConstraints.forbiddenAreas})、辺間で使い回す。
     *
     * @return 禁止領域 (= 本体 + 余白)。呼ぶたびに新しい矩形
     */
    public Rect forbidden() {
        return body.expand(margin);
    }
}
