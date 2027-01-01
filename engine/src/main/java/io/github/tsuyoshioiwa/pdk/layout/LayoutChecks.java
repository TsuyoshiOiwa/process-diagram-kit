package io.github.tsuyoshioiwa.pdk.layout;

import java.util.List;
import java.util.Objects;

/** layout パッケージ内で使う入力値の検証。 */
final class LayoutChecks {

    private LayoutChecks() {
    }

    static String requireNonBlank(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }

    static void requireNonBlankOrNull(String value, String name) {
        if (value != null) {
            requireNonBlank(value, name);
        }
    }

    static void requireFinite(double value, String name) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException(name + " must be finite but was " + value);
        }
    }

    static void requirePositive(double value, String name) {
        requireFinite(value, name);
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive but was " + value);
        }
    }

    /** null でない要素だけを許し、不変コピーを返す。 */
    static <T> List<T> copy(List<T> list, String name) {
        Objects.requireNonNull(list, name);
        for (T element : list) {
            Objects.requireNonNull(element, name + " must not contain null");
        }
        return List.copyOf(list);
    }
}
