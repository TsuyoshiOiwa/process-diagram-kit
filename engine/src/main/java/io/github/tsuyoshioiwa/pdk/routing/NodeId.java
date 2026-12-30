package io.github.tsuyoshioiwa.pdk.routing;

/**
 * 接続点が属するノードを識別するID。
 *
 * <p>routing では接続点を持てる図形を {@link Node} として渡すため、このIDは
 * {@link RoutingRequest#shapes()} に含まれる {@link Node} のIDと一致させる。
 * 接続できない禁止領域 ({@link Obstacle}) のIDと文字列が一致しても解決しない (ADR-0006 決定1)。
 *
 * @param value ノードのID。null と空白のみは認めない。予約語・禁止文字はなく、比較は {@link String#equals} だけである
 *            (ADR-0011 決定2〜4)
 */
public record NodeId(String value) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code value} が null の場合
     * @throws IllegalArgumentException {@code value} が空白 ({@code String#isBlank()}) の場合
     */
    public NodeId {
        value = Identifiers.requireNonBlank(value, "value");
    }
}
