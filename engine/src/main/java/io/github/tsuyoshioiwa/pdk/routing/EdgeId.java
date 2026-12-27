package io.github.tsuyoshioiwa.pdk.routing;

/**
 * 配線するエッジを識別するID。要求と結果を突き合わせる鍵になるため、空白は認めない。
 *
 * @param value エッジのID
 */
public record EdgeId(String value) {

    public EdgeId {
        value = Identifiers.requireNonBlank(value, "value");
    }
}
