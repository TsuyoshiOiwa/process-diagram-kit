package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Rect;

import java.util.Objects;

/**
 * 自動配線の経路が通ってはいけない領域 (硬い制約)。
 *
 * <p>ノード本体、ラベル、Pool・Lane の見出しなどを指定する。接続点を持つノードもここに含める
 * (辺は自分の接続点の外側だけを使う)。余白は呼び出し側で1回だけ加算して渡す。
 * Pool・Lane の内部は配線に使うため、コンテナ全体は登録しない。
 *
 * <p>固定経路は硬い制約にしない。交差まで禁じると配線不能になり得るため、{@link FixedRoute} として
 * 分けて渡す。
 *
 * @param id     診断文言に使う要素ID。{@link RoutingRequest} 内で一意
 * @param bounds 図全体の座標系における領域
 */
public record Obstacle(String id, Rect bounds) {

    public Obstacle {
        id = Identifiers.requireNonBlank(id, "id");
        Objects.requireNonNull(bounds, "bounds");
    }
}
