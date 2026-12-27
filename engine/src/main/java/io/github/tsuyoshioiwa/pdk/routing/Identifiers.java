package io.github.tsuyoshioiwa.pdk.routing;

import java.util.Objects;

/** routing パッケージ内で使うID文字列の検証。 */
final class Identifiers {

    private Identifiers() {
    }

    static String requireNonBlank(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }
}
