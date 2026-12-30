package io.github.tsuyoshioiwa.pdk.routing;

/**
 * 配線するエッジを識別するID。要求と結果を突き合わせる鍵になるため、空白は認めない。
 *
 * @param value エッジのID。null と空白のみは認めない。予約語・禁止文字はなく、比較は {@link String#equals} だけである
 *            (ADR-0011 決定2〜4)
 */
public record EdgeId(String value) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code value} が null の場合
     * @throws IllegalArgumentException {@code value} が空白 ({@code String#isBlank()}) の場合
     */
    public EdgeId {
        value = Identifiers.requireNonBlank(value, "value");
    }
}
