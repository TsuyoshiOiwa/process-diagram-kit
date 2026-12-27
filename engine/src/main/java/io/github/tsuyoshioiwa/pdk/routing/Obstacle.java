package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Rect;

import java.util.Objects;

/**
 * 接続点を持てない禁止領域 (硬い制約)。外部ラベル、Pool・Lane の見出しなどを指定する
 * (ADR-0006 決定1)。
 *
 * <p>接続点を持つノードは {@link Node} として渡す。この型の ID を {@link Endpoint#nodeId()} に指定しても
 * 解決せず、そのエッジは {@code INVALID_ENDPOINT} になる。
 * Pool・Lane の内部は配線に使うため、コンテナ全体は登録しない。
 *
 * <p>固定経路は硬い制約にしない。交差まで禁じると配線不能になり得るため、{@link FixedRoute} として
 * 分けて渡す。
 *
 * @param id     診断文言に使う要素ID。{@link RoutingRequest} 内で一意 ({@link Node} の ID を含む)
 * @param bounds 図全体の座標系における領域
 */
public record Obstacle(String id, Rect bounds) implements RoutingShape {

    public Obstacle {
        id = Identifiers.requireNonBlank(id, "id");
        Objects.requireNonNull(bounds, "bounds");
    }

    @Override
    public String diagnosticId() {
        return id;
    }
}
