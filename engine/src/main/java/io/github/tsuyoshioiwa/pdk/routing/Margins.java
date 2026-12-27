package io.github.tsuyoshioiwa.pdk.routing;

/** routing パッケージ内で使う余白の検証。 */
final class Margins {

    private Margins() {
    }

    /** 余白が有限で 0 以上であることを確かめ、その値を返す。 */
    static double requireValid(double margin) {
        if (!Double.isFinite(margin)) {
            throw new IllegalArgumentException("margin must be finite but was " + margin);
        }
        if (margin < 0) {
            throw new IllegalArgumentException("margin must be >= 0 but was " + margin);
        }
        return margin;
    }
}
