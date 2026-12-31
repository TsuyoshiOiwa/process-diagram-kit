package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.routing.Endpoint;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * 配線エンジンの座標の出力精度 (有効 6 桁、半分は偶数へ) を模擬する (ADR-0012 決定11)。
 *
 * <p>server は平行移動後の座標を {@code cout} の既定の精度で書く。座標の絶対値が 10 倍になるごとに表現可能な刻みも
 * 10 倍になるので、原座標によっては 6 桁で戻らない (例: 60.125 → 1060.125 → {@code 1060.12} → 60.11999999999989、
 * ずれ 0.005)。必須点はこの判定を起動前に行い、戻らなければその辺だけを拒否する。丸めはしない。
 * ELK 0.12.2 はノード位置もポートの相対位置も {@code Double.toString} で書くので、丸めは server の出力の 1 回だけである
 * (仮想要素の半寸法 ±0.5 は判定を変えない)。
 */
final class CoordinatePrecision {

    private static final MathContext SIX_SIGNIFICANT_DIGITS = new MathContext(6, RoundingMode.HALF_EVEN);

    private CoordinatePrecision() {
    }

    /**
     * 1 座標の往復。
     *
     * @param original 元の座標
     * @param shifted   平行移動後の座標
     * @param text      server が書く文字列 (6 桁)
     * @param restored  読み取り後に平行移動を戻した座標
     */
    record RoundTrip(double original, double shifted, String text, double restored) {

        /** 往復でのずれ。 */
        double error() {
            return Math.abs(restored - original);
        }

        /** 端点補正の許容 ({@link Endpoint#TOLERANCE}) の内側で一致するか。6 桁で保たれた座標も加算の丸めでずれ得る。 */
        boolean kept() {
            return error() <= Endpoint.TOLERANCE;
        }
    }

    /** server の出力を模擬した往復。有効数字 6 桁、半分は偶数へ丸める。 */
    static RoundTrip roundTrip(double original, double offset) {
        double shifted = original + offset;
        BigDecimal six = new BigDecimal(shifted).round(SIX_SIGNIFICANT_DIGITS).stripTrailingZeros();
        // %g は末尾の 0 を書かない。1e6 以上は指数になるが、parseDouble は同じ値を返す
        String text = six.toPlainString();
        double restored = Double.parseDouble(text) - offset;
        return new RoundTrip(original, shifted, text, restored);
    }

    /** 平行移動後に 6 桁で保たれるか。配線前に判定できる拒否条件 (許容は端点補正と同じ 1e-6)。 */
    static boolean representable(double original, double offset) {
        return roundTrip(original, offset).kept();
    }
}
