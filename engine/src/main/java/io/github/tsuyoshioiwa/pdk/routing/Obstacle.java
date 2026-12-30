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
 * <p>経路は禁止領域 {@code forbidden()} (= 本体 + 余白) の内部を通らない。余白は呼び出し側で矩形に加算しない。
 *
 * <p>固定経路は硬い制約にしない。交差まで禁じると配線不能になり得るため、{@link FixedRoute} として
 * 分けて渡す。
 *
 * @param id     診断文言に使う要素ID。{@link RoutingRequest} 内で一意 ({@link Node} の ID を含む)
 * @param body   図全体の座標系における本体の矩形 (ラベルの描画領域、見出しの領域など)
 * @param margin 余白 (px)。有限で 0 以上。本体の四周への一様な幅
 */
public record Obstacle(String id, Rect body, double margin) implements RoutingShape {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code id} または {@code body} が null の場合
     * @throws IllegalArgumentException {@code id} が空白のみの場合、{@code margin} が有限でないか負の場合
     */
    public Obstacle {
        id = Identifiers.requireNonBlank(id, "id");
        Objects.requireNonNull(body, "body");
        margin = Margins.requireValid(margin);
    }

    @Override
    public String diagnosticId() {
        return id;
    }
}
