package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Rect;

import java.util.Objects;

/**
 * 接続点を持てる矩形 (ノード)。タスク・イベント・ゲートウェイなどの本体に使う。
 *
 * <p>{@link Endpoint#nodeId()} はこの型だけに解決する (ADR-0006 決定1)。接続点は本体 {@code body} の辺上に置き、
 * 自動配線の経路は禁止領域 {@code forbidden()} (= 本体 + 余白) の内部を通らない。辺は自分の接続点から
 * 指定方向へ直進して禁止領域を抜けるまでの区間に限って、自分の接続ノードの余白を通過できる。
 * Pool・Lane の内部は配線に使うため、コンテナ全体は登録しない。
 *
 * <p>余白は呼び出し側で矩形に加算しない。接続点は余白の外周ではなく本体の辺上に置く。
 *
 * @param id     ノードのID。{@link RoutingRequest} 内で一意 ({@link Obstacle} の ID を含む)
 * @param body   図全体の座標系における本体の矩形
 * @param margin 余白 (px)。有限で 0 以上。本体の四周への一様な幅
 */
public record Node(NodeId id, Rect body, double margin) implements RoutingShape {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code id} または {@code body} が null の場合
     * @throws IllegalArgumentException {@code margin} が有限でないか、負の場合
     */
    public Node {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(body, "body");
        margin = Margins.requireValid(margin);
    }

    @Override
    public String diagnosticId() {
        return id.value();
    }
}
