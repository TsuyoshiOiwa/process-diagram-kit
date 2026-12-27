package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Rect;

import java.util.Objects;

/**
 * 接続点を持てる矩形 (ノード)。タスク・イベント・ゲートウェイなどの本体に使う。
 *
 * <p>{@link Endpoint#nodeId()} はこの型だけに解決する (ADR-0006 決定1)。自動配線の経路はこの矩形の
 * 内部を通らず、辺は自分の接続点の外側だけを使う。Pool・Lane の内部は配線に使うため、
 * コンテナ全体は登録しない。
 *
 * @param id     ノードのID。{@link RoutingRequest} 内で一意 ({@link Obstacle} の ID を含む)
 * @param bounds 図全体の座標系における矩形
 */
public record Node(NodeId id, Rect bounds) implements RoutingShape {

    public Node {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(bounds, "bounds");
    }

    @Override
    public String diagnosticId() {
        return id.value();
    }
}
