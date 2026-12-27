package io.github.tsuyoshioiwa.pdk.routing;

/**
 * 接続点が属するノードを識別するID。
 *
 * <p>routing では接続点を持てる図形を {@link Node} として渡すため、このIDは
 * {@link RoutingRequest#shapes()} に含まれる {@link Node} のIDと一致させる。
 * 接続できない禁止領域 ({@link Obstacle}) のIDと文字列が一致しても解決しない (ADR-0006 決定1)。
 *
 * @param value ノードのID
 */
public record NodeId(String value) {

    public NodeId {
        value = Identifiers.requireNonBlank(value, "value");
    }
}
