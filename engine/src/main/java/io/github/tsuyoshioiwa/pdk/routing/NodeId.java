package io.github.tsuyoshioiwa.pdk.routing;

/**
 * 接続点が属するノードを識別するID。
 *
 * <p>routing では接続点を持つノードも {@link Obstacle} として渡すため、このIDは
 * {@link RoutingRequest#obstacles()} に含まれるノードのIDと一致させる。
 *
 * @param value ノードのID
 */
public record NodeId(String value) {

    public NodeId {
        value = Identifiers.requireNonBlank(value, "value");
    }
}
