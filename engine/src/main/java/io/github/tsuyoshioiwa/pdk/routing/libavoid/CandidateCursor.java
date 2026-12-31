package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * 再探索の代替候補のカーソル (ADR-0012 決定13、ADR-0013 決定1)。1 つの VIA 辺に付き 1 つで、必須点ごとの方向を
 * 0〜3 の桁とする 4 進カウンタで {@code 4^n} 通りを列挙順 (各点の対向ポートを {@code W>E, E>W, N>S, S>N} の順、
 * 必須点番号を外側にした辞書順) で走査する。
 *
 * <p>{@link #next()} は主軸規則の組 (候補 0。試行 1 で使う) を除いた次の組を返し、主軸規則の組が辞書順の先頭でない
 * ときも、それが再び実行されることはない。{@link #hasNext()} は返す組が残っているかを返し、状態を変えない。
 * 使い切りは最上位桁の繰り上がしで判定し、候補総数は算出しない (必須点数に上限を設けないため。全列挙も全件の
 * メモリ保持もしない)。
 */
final class CandidateCursor {

    private final int[] axis;
    private final int[] current;
    private boolean started;
    private boolean exhausted;

    /** @param axisRule 主軸規則の組 (候補 0)。必須点数と同じ長さ */
    CandidateCursor(List<ThroughDirection> axisRule) {
        this.axis = new int[axisRule.size()];
        for (int i = 0; i < axis.length; i++) {
            axis[i] = axisRule.get(i).ordinal();
        }
        this.current = new int[axis.length];
    }

    /** 次の代替候補。使い切れば空。 */
    Optional<List<ThroughDirection>> next() {
        if (exhausted) {
            return Optional.empty();
        }
        if (!started) {
            started = true;             // current はすべて 0 (辞書順の先頭)
        } else if (!increment(current)) {
            exhausted = true;
            return Optional.empty();
        }
        if (Arrays.equals(current, axis) && !increment(current)) {
            exhausted = true;
            return Optional.empty();
        }
        return Optional.of(materialize(current));
    }

    /** 返す組が残っているか。状態を変えない。 */
    boolean hasNext() {
        if (exhausted) {
            return false;
        }
        int[] probe = current.clone();  // 未開始ならすべて 0
        if (started && !increment(probe)) {
            return false;
        }
        if (Arrays.equals(probe, axis) && !increment(probe)) {
            return false;
        }
        return true;
    }

    /** 1 ずつ進める (最下位桁は必須点 n−1)。最上位桁 (必須点 0) から繰り上がれば使い切りで false。 */
    private static boolean increment(int[] digits) {
        for (int i = digits.length - 1; i >= 0; i--) {
            if (digits[i] < ThroughDirection.values().length - 1) {
                digits[i]++;
                return true;
            }
            digits[i] = 0;
        }
        return false;
    }

    private static List<ThroughDirection> materialize(int[] digits) {
        List<ThroughDirection> result = new ArrayList<>(digits.length);
        for (int digit : digits) {
            result.add(ThroughDirection.values()[digit]);
        }
        return List.copyOf(result);
    }
}
