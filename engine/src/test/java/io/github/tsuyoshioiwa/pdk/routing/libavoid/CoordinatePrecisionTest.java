package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * server のテキスト出力の桁数 (有効数字 6 桁) が座標に与える影響を机上で評価する (計画 09a-5)。プロセスを起動しない。
 * 実プロセスでの確認は {@link ViaVerificationSpikeTest} が行い、この模擬と読み取り値が一致することを確かめる。
 *
 * <p>前提 (09 §2・§3.3 でソースと実測から確認)。Java は座標に {@code +1000} して server に渡し、server は
 * {@code cout} の既定の精度 (有効数字 6 桁) で座標を書く。正確に半分の値は偶数へ丸まる (1060.125 → {@code 1060.12})。
 * Java はその文字列を {@code parseDouble} で読み、{@code −1000} して戻す。文字列そのものは観測していないので、
 * ここでの文字列は推定である。
 *
 * <p>6 桁で保たれるのは「平行移動後の値の有効数字が 6 桁以内に収まる座標」だけ。小数点以下の桁数ではなく、整数部の
 * 桁数と小数部の桁数の和で決まる。整数部が 3 桁 (100〜999) なら小数 3 桁まで、4 桁 (1000〜9999) なら 2 桁まで
 * (ただし 0.125 のような 3 桁で収まるものは 1234.125 = 7 桁になり失われる)、5 桁なら 1 桁まで、6 桁なら整数だけ。
 */
class CoordinatePrecisionTest {

    /** 現行の平行移動量 ({@code LibavoidEdgeRouter.COORDINATE_OFFSET})。 */
    static final double OFFSET = LibavoidEdgeRouter.COORDINATE_OFFSET;

    /** 端点補正の許容 ({@code Endpoint.TOLERANCE})。これを超えるずれは AUTO でも VIA でも失敗になる。 */
    static final double SNAP = 1e-6;

    /**
     * 1 座標の往復。原座標 → 平行移動 → 6 桁 → 読み取り → 平行移動を戻す。
     *
     * @param original 原座標
     * @param offset   平行移動量
     * @param shifted  平行移動後の値
     * @param restored 読み取って戻した値
     * @param text     server が書いたと推定される文字列
     */
    record RoundTrip(double original, double offset, double shifted, double restored, String text) {

        double error() {
            return Math.abs(restored - original);
        }

        /** 元の座標そのものに一致するか (許容値なし)。 */
        boolean exact() {
            return restored == original;
        }

        /** 端点補正 (1e-6) の内側で一致するか。6 桁で保たれた座標は加算の丸めで 1e-13 程度ずれることがある。 */
        boolean kept() {
            return error() <= SNAP;
        }

        String describe() {
            return original + " → " + shifted + " → '" + text + "' → " + restored + " (誤差 " + error() + ")"
                    + (exact() ? " 一致" : kept() ? " 補正の内側" : " 補正の外側");
        }
    }

    /** server の出力を模擬した往復。有効数字 6 桁、半分は偶数へ丸める。 */
    static RoundTrip roundTrip(double original, double offset) {
        double shifted = original + offset;
        BigDecimal six = new BigDecimal(shifted).round(new MathContext(6, RoundingMode.HALF_EVEN)).stripTrailingZeros();
        String text = six.toPlainString(); // %g は末尾の 0 を書かない。1e6 以上は指数になるが、parseDouble は同じ値を返す
        double restored = Double.parseDouble(text) - offset;
        return new RoundTrip(original, offset, shifted, restored, text);
    }

    /** 平行移動後に 6 桁で保たれるか。配線前に判定できる拒否条件の候補 (許容は端点補正と同じ 1e-6)。 */
    static boolean representable(double original, double offset) {
        return roundTrip(original, offset).kept();
    }

    @Test
    void V08の実測を読み取り値まで模擬する() {
        // 09 §3.3 の読み取り値。模擬が実測と一致することを確かめる (文字列は推定)
        assertEquals(249.99, roundTrip(249.995, OFFSET).restored(), 0, "0.01×0.01 の西ピン 1249.995 → 1249.99");
        assertEquals(60.11999999999989, roundTrip(60.125, OFFSET).restored(), 0, "(250.25, 60.125) の Y 1060.125 → 1060.12");
        assertEquals(250.25, roundTrip(250.25, OFFSET).restored(), 0, "(250.25, 60.125) の X 1250.25 は保たれる");
        assertEquals(0.12000000000000455, roundTrip(0.125, OFFSET).restored(), 0, "(0.25, 0.125) の Y 1000.125 → 1000.12");
        assertEquals(-99.87699999999995, roundTrip(-99.8765433, OFFSET).restored(), 0, "AUTO のポート x = −99.8765433 → 900.123");
        assertEquals(-99.89999999999998, roundTrip(-99.9, OFFSET).restored(), 0, "制御 x = −99.9 → 900.1");
        assertEquals(-99.875, roundTrip(-99.875, OFFSET).restored(), 0, "制御 x = −99.875 → 900.125 は一致");
        assertEquals("1060.12", roundTrip(60.125, OFFSET).text(), "正確に半分は偶数へ丸まる");
    }

    @Test
    void 平行移動後の絶対値の帯で保持できる刻みが変わる() {
        // 帯 (平行移動後) と、帯の中の基準点 (整数) に刻みを足したときに保つか。手書きの期待は有効数字の数
        // [100,1000) 基準 334 (3 桁): 1, 0.5, 0.25, 0.125, 0.1, 0.01 はすべて 6 桁以内
        // [1000,10000) 基準 1234 (4 桁): 0.125 だけ 7 桁 (1234.125) で失われる
        // [10000,100000) 基準 10234 (5 桁): 1, 0.5, 0.1 は保たれ、0.25, 0.125, 0.01 は失われる
        // [100000,1000000) 基準 100234 (6 桁): 整数だけ
        double[] steps = {1, 0.5, 0.25, 0.125, 0.1, 0.01};
        boolean[][] expected = {
                {true, true, true, true, true, true},
                {true, true, true, false, true, true},
                {true, true, false, false, true, false},
                {true, false, false, false, false, false}};
        double[] bases = {334, 1234, 10234, 100234};
        for (int b = 0; b < bases.length; b++) {
            final int band = b;
            StringBuilder row = new StringBuilder();
            for (int s = 0; s < steps.length; s++) {
                final int step = s;
                RoundTrip trip = roundTrip(bases[band] + steps[step] - OFFSET, OFFSET);
                row.append(steps[step]).append(trip.kept() ? " ○ " : " × (" + trip.text + ") ");
                assertEquals(expected[band][step], trip.kept(),
                        () -> "基準 " + bases[band] + " 刻み " + steps[step] + ": " + trip.describe());
            }
            System.out.println("precision   移動後 " + bases[b] + " + 刻み (原座標 " + (bases[b] - OFFSET) + " ±) | " + row);
        }
        // 境界の直前と直後。原座標 −900 (移動後 100) を境に 0.0001 から 0.001 になる
        assertTrue(roundTrip(-900.5 + 0.0001, OFFSET).kept(), "99.5001 は 6 桁");
        assertFalse(roundTrip(-900 + 0.0001, OFFSET).kept(), "100.0001 は 7 桁");
        assertTrue(roundTrip(-900 + 0.001, OFFSET).kept(), "100.001");
        // 原座標 0 (移動後 1000) を境に 0.001 から 0.01 になる
        assertTrue(roundTrip(-1 + 0.001, OFFSET).kept(), "999.001");
        assertFalse(roundTrip(0.001, OFFSET).kept(), "1000.001 は 7 桁");
        assertTrue(roundTrip(0.01, OFFSET).kept(), "1000.01");
        // 原座標 9000 (移動後 10000) を境に 0.01 から 0.1 になる
        assertTrue(roundTrip(8999 + 0.01, OFFSET).kept(), "9999.01");
        assertFalse(roundTrip(9000.01, OFFSET).kept(), "10000.01 は 7 桁");
        assertTrue(roundTrip(9000.1, OFFSET).kept(), "10000.1");
        // 原座標 99000 (移動後 100000) を境に 0.1 から 1 になる
        assertTrue(roundTrip(98999 + 0.1, OFFSET).kept(), "99999.1");
        assertFalse(roundTrip(99000.1, OFFSET).kept(), "100000.1 は 7 桁");
        assertFalse(roundTrip(99000.5, OFFSET).kept(), "100000.5 は偶数へ丸まり 100000");
        assertTrue(roundTrip(99001, OFFSET).kept(), "100001");
        // 負座標と原点。移動後が負になると絶対値で決まる
        assertFalse(roundTrip(-2000.125, OFFSET).kept(), "移動後 −1000.125 は 7 桁なので失われる");
        assertTrue(roundTrip(-1100.125, OFFSET).kept(), "-100.125 は 6 桁");
        assertTrue(roundTrip(0, OFFSET).kept(), "原点 → 1000");
    }

    @Test
    void 中心ポートや幅の半分が細かい刻みを作る() {
        // ノードの X が整数でも、幅の半分が 0.05 や 0.0625 になると、ポートの座標はその刻みになる
        record Width(double width, boolean expected) {
        }
        List<Width> widths = List.of(
                new Width(101, true),           // 中心は x + 50.5 → 1050.5
                new Width(100.1, true),         // x + 50.05 → 1050.05 (6 桁)
                new Width(100.125, false),      // x + 50.0625 → 1050.0625 (7 桁)
                new Width(100.01, false),       // x + 50.005 → 1050.005 (7 桁)
                new Width(100.001, false));     // x + 50.0005 → 1050.0005 (7 桁)
        for (int i = 0; i < widths.size(); i++) {
            Width width = widths.get(i);
            double portX = 1000 + width.width() / 2; // ノード X = 1000 (整数) の中心ポート
            RoundTrip trip = roundTrip(portX, OFFSET);
            assertEquals(widths.get(i).expected(), trip.kept(), () -> "幅 " + width.width() + ": " + trip.describe());
        }
        // 大きい座標では 0.5 刻みは保たれ (原座標 9000.5 → 10000.5)、0.25 刻みは失われる (10000.25)
        assertTrue(roundTrip(9000.5, OFFSET).kept(), "10000.5");
        assertFalse(roundTrip(9000.25, OFFSET).kept(), "10000.25");
    }

    @Test
    void 自動生成の座標は刻みを揃えれば保てる_利用者指定は事前に拒否するしかない() {
        // 0.5 刻みで自動生成した座標が保たれるのは原座標 9000 まで。0.01 刻みは原座標 0 まで。整数は 999000 まで。
        assertTrue(roundTrip(8999.5, OFFSET).kept(), "原座標 8999.5 → 9999.5");
        assertTrue(roundTrip(-0.99, OFFSET).kept(), "原座標 −0.99 → 999.01 (0.001 の帯)");
        assertFalse(roundTrip(1.001, OFFSET).kept(), "原座標 1.001 → 1001.001 は 7 桁");
        assertTrue(roundTrip(999000, OFFSET).kept(), "原座標 999000 → 1e+06");
        // 1e6 以上は指数表記になるが、整数なら parseDouble で戻る。7 桁の整数は丸まる
        assertEquals(1234560, roundTrip(1234560, OFFSET).restored(), 0);
        assertEquals(1234570, roundTrip(1234567, OFFSET).restored(), 0, "1234567 は 1.23557e+06 = 1235570 に丸まる");
        // 保たれた座標でも、加算の丸めで完全一致しないことがある (RouteValidator の説明と同じ)。補正の内側
        RoundTrip hundredOne = roundTrip(100.1, OFFSET);
        assertFalse(hundredOne.exact(), hundredOne.describe());
        assertTrue(hundredOne.kept(), "1100.1 → 100.09999999999991 は 1e-6 の内側");
    }

    @Test
    void 平行移動量を見直す案_内容を原点付近に寄せると解像度は図の大きさで決まる() {
        // 現行は +1000 で、原座標の帯がそのまま解像度を決める。内容の最小座標を 100 に寄せる平行移動なら、
        // 解像度は図の大きさ (最小座標からの距離) で決まる。原点のダミーノード (約 8×8) から離すので 100 は十分
        double minX = -200;
        double bboxOffset = 100 - minX;
        for (double original : new double[] {-99.8765433, 250.125, 0.125, 9000.01, 9000.125, 12000.5}) {
            RoundTrip current = roundTrip(original, OFFSET);
            RoundTrip bbox = roundTrip(original, bboxOffset);
            System.out.println("precision   " + original + ": 現行 " + (current.kept() ? "一致" : "誤差 " + current.error() + " (" + current.text + ")")
                    + " / 囲み枠基準 (最小座標 −200 → 100) " + (bbox.kept() ? "一致" : "誤差 " + bbox.error() + " (" + bbox.text + ")"));
        }
        // 囲み枠基準では 250.125 → 450.125、0.125 → 200.125、9000.01 → 9300.01 が保たれ (帯 [100,10000) の 6 桁)、
        // 9000.125 → 9300.125 は 7 桁で失われる。現行の +1000 では 250.125 と 9000.01 が失われる
        assertTrue(roundTrip(250.125, bboxOffset).kept(), "450.125");
        assertTrue(roundTrip(0.125, bboxOffset).kept(), "200.125");
        assertTrue(roundTrip(9000.01, bboxOffset).kept(), "9300.01");
        assertFalse(roundTrip(9000.125, bboxOffset).kept(), "9300.125 は 7 桁");
        assertFalse(roundTrip(-99.8765433, bboxOffset).kept(), "200.1234567 は 7 桁。細かい小数はどの平行移動でも失われる");
        // 平行移動量が整数のときは加算の丸めは 1 桁分だけ (100.1 + 300 − 300)。平行移動量が小数になるとさらに丸める
        RoundTrip integerOffset = roundTrip(100.1, 300);
        assertTrue(integerOffset.kept(), integerOffset.describe());
        RoundTrip fractionalOffset = roundTrip(100.1, 300.05);
        assertTrue(fractionalOffset.kept(), fractionalOffset.describe());
    }

    @Test
    void 表現できない座標は配線前に完全一致で判定できる() {
        // 拒否条件の候補: 平行移動後に 6 桁で戻らない座標。丸めの誤差は 0 (加算の丸めだけ、1e-13 程度) か
        // 半単位以上 (0.0005 など) のどちらかなので、端点補正と同じ 1e-6 で分かれる
        for (double original : new double[] {250.25, 250.1, 250.125, -99.8765433, 9000.1, 9000.01, 99001, 99000.5}) {
            RoundTrip trip = roundTrip(original, OFFSET);
            assertEquals(trip.kept(), representable(original, OFFSET), () -> trip.describe());
        }
        assertTrue(representable(250.25, OFFSET));
        assertFalse(representable(250.125, OFFSET));
        assertFalse(representable(-99.8765433, OFFSET));
        // 6 桁で保たれた座標の誤差は加算の丸めだけ。半単位未満の丸め誤差は生じない
        for (double original : new double[] {250.25, 250.1, 9000.1, 99001, -99.875}) {
            RoundTrip trip = roundTrip(original, OFFSET);
            assertTrue(trip.kept(), trip.describe());
            assertTrue(trip.error() < 1e-9, "保たれた座標の誤差は加算の丸めの桁: " + trip.describe());
        }
        for (double original : new double[] {250.125, 9000.01, 99000.5, -99.8765433}) {
            RoundTrip trip = roundTrip(original, OFFSET);
            assertFalse(trip.kept(), trip.describe());
            assertTrue(trip.error() >= 1e-4, "失われた座標の誤差は丸め単位の半分以上: " + trip.describe());
        }
    }
}
