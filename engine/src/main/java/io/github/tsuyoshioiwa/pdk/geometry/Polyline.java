package io.github.tsuyoshioiwa.pdk.geometry;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 始点・折れ点・終点を順に並べた折れ線。配線結果の経路を表す。
 *
 * <p>点列は不変で、最低でも始点と終点の2点を含む。連続する同じ点はそのまま保持する。
 *
 * @param points 始点・折れ点・終点を順に並べた点列。2 点以上。不変コピーを持つ
 */
public record Polyline(List<Point> points) {

    /** 直交判定で許容する誤差 (px)。外部ライブラリの出力には微小な誤差が含まれ得る。 */
    public static final double ORTHOGONAL_TOLERANCE = 1e-6;

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code points} またはその要素が null の場合
     * @throws IllegalArgumentException 点数が 2 未満の場合
     */
    public Polyline {
        Objects.requireNonNull(points, "points");
        points = List.copyOf(points);
        if (points.size() < 2) {
            throw new IllegalArgumentException(
                    "points must contain at least a start and an end but was " + points.size());
        }
    }

    /**
     * 点列から折れ線を作る。引数の配列はコピーされ、後から変更しても影響しない。
     *
     * @param points 始点・折れ点・終点を順に並べた点列。2 点以上
     * @return 点列から作った折れ線
     * @throws NullPointerException {@code points} またはその要素が null の場合
     * @throws IllegalArgumentException 点数が 2 未満の場合
     */
    public static Polyline of(Point... points) {
        Objects.requireNonNull(points, "points");
        return new Polyline(List.of(points));
    }

    /**
     * 始点。
     *
     * @return 点列の最初の点。点数は 2 以上なので常に存在する
     */
    public Point start() {
        return points.get(0);
    }

    /**
     * 終点。
     *
     * @return 点列の最後の点。点数は 2 以上なので常に存在する
     */
    public Point end() {
        return points.get(points.size() - 1);
    }

    /**
     * 隣接する点どうしを結ぶ区間の一覧。点数を n とすると n-1 区間。
     *
     * @return 区間の不変リスト。呼ぶたびに全線分を新しく作るので、辺数 × 図形数の回数呼ばず、経路ごとに 1 回だけ作って使い回す
     */
    public List<Segment> segments() {
        List<Segment> segments = new ArrayList<>(points.size() - 1);
        for (int i = 1; i < points.size(); i++) {
            segments.add(new Segment(points.get(i - 1), points.get(i)));
        }
        return List.copyOf(segments);
    }

    /**
     * すべての区間が水平または垂直かを返す。許容誤差は {@link #ORTHOGONAL_TOLERANCE}。
     *
     * @return 全区間が水平または垂直なら {@code true}。AUTO の応答の検査に使い、FIXED の検査では合否に使わない (ADR-0009 決定1)
     */
    public boolean isOrthogonal() {
        for (int i = 1; i < points.size(); i++) {
            Point from = points.get(i - 1);
            Point to = points.get(i);
            boolean vertical = Math.abs(from.x() - to.x()) <= ORTHOGONAL_TOLERANCE;
            boolean horizontal = Math.abs(from.y() - to.y()) <= ORTHOGONAL_TOLERANCE;
            if (!vertical && !horizontal) {
                return false;
            }
        }
        return true;
    }
}
