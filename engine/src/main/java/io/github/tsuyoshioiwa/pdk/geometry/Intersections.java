package io.github.tsuyoshioiwa.pdk.geometry;

import java.util.Objects;

/**
 * 線分と矩形の交差判定。交差したかどうかだけを計算し、その交差が許容されるかは判断しない。
 *
 * <p>「エッジは接続先ノードの境界に触れる」という正常な接触まで交差と報告すると誤検出になる。
 * そのためここでは「矩形の内部 (境界を含まない) を通ったか」だけを判定する。
 * 境界に触れるだけ、境界上を走るだけの場合は交差としない。許容接触を業務上の規則で判断するのは
 * 呼び出し側の責務である。
 *
 * <p>このクラスは業務プロセスやBPMNについて知らない。
 */
public final class Intersections {

    private Intersections() {
    }

    /**
     * 線分が矩形の内部を通るかを返す。
     *
     * <p>長さ 0 の線分は点として扱い、その点が矩形の内部にあれば {@code true}。
     *
     * @param segment 判定する線分
     * @param rect    判定する矩形。内部 (境界を含まない) を対象にする
     * @return 内部を通れば {@code true}。境界に触れるだけ、境界上を走るだけの場合は {@code false}
     * @throws NullPointerException 引数が null の場合
     */
    public static boolean crossesInterior(Segment segment, Rect rect) {
        Objects.requireNonNull(segment, "segment");
        Objects.requireNonNull(rect, "rect");
        double[] tx = interiorRange(segment.from().x(), segment.to().x(), rect.x(), rect.right());
        if (tx == null) {
            return false;
        }
        double[] ty = interiorRange(segment.from().y(), segment.to().y(), rect.y(), rect.bottom());
        if (ty == null) {
            return false;
        }
        // X と Y が同時に内部にある区間が正の長さをもつとき、線分は内部を通る。
        // 端点や角で触れるだけのときは下限と上限が一致するので交差としない。
        return Math.max(tx[0], ty[0]) < Math.min(tx[1], ty[1]);
    }

    /**
     * 折れ線の少なくとも 1 区間が矩形の内部を通るかを返す。区間ごとに {@link #crossesInterior(Segment, Rect)} で判定する。
     *
     * @param polyline 判定する折れ線
     * @param rect     判定する矩形。内部 (境界を含まない) を対象にする
     * @return 1 区間でも内部を通れば {@code true}。境界に触れるだけ、境界上を走るだけなら {@code false}
     * @throws NullPointerException 引数が null の場合
     */
    public static boolean crossesInterior(Polyline polyline, Rect rect) {
        Objects.requireNonNull(polyline, "polyline");
        for (Segment segment : polyline.segments()) {
            if (crossesInterior(segment, rect)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 線分 {@code from + t * (to - from)} ({@code 0 <= t <= 1}) の座標が開区間 {@code (low, high)} に入る
     * {@code t} の範囲を返す。該当する {@code t} がない (触れるだけを含む) 場合は {@code null}。
     */
    private static double[] interiorRange(double from, double to, double low, double high) {
        double delta = to - from;
        if (delta == 0) {
            return (from > low && from < high) ? new double[] {0, 1} : null;
        }
        double t1 = (low - from) / delta;
        double t2 = (high - from) / delta;
        double lo = Math.max(0, Math.min(t1, t2));
        double hi = Math.min(1, Math.max(t1, t2));
        return lo < hi ? new double[] {lo, hi} : null;
    }
}
