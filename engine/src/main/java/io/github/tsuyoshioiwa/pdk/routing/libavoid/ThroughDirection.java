package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;

import java.util.ArrayList;
import java.util.List;

/**
 * 必須通過点での対向ポートの方向 (ADR-0012 決定7)。到着側と出発側が向かい合い、常に直進する。
 * 列挙順 ({@code W>E, E>W, N>S, S>N}) が再探索の代替候補の列挙順でもある (ADR-0013 決定1)。
 */
enum ThroughDirection {

    /** 西から入って東へ出る。 */
    WEST_TO_EAST(Side.WEST, Side.EAST, "W>E"),
    /** 東から入って西へ出る。 */
    EAST_TO_WEST(Side.EAST, Side.WEST, "E>W"),
    /** 北から入って南へ出る。 */
    NORTH_TO_SOUTH(Side.NORTH, Side.SOUTH, "N>S"),
    /** 南から入って北へ出る。 */
    SOUTH_TO_NORTH(Side.SOUTH, Side.NORTH, "S>N");

    /** 仮想要素の退化していない軸の寸法 (px)。幅 0 × 高さ 1、または幅 1 × 高さ 0 (ADR-0012 決定6)。 */
    static final double LINE_EXTENT = 1.0;

    /** 到着側のピンの辺 (前の区間の終点)。 */
    final Side arrival;
    /** 出発側のピンの辺 (次の区間の始点)。 */
    final Side departure;
    private final String label;

    ThroughDirection(Side arrival, Side departure, String label) {
        this.arrival = arrival;
        this.departure = departure;
        this.label = label;
    }

    /** ピンが WEST / EAST (水平に通過する点) か。このとき仮想要素は幅 0 × 高さ 1 の縦線になる。 */
    boolean horizontalPins() {
        return arrival == Side.WEST || arrival == Side.EAST;
    }

    /** {@code departure} の方向へ直進する対向ポート。 */
    static ThroughDirection going(Side departure) {
        return switch (departure) {
            case NORTH -> SOUTH_TO_NORTH;
            case EAST -> WEST_TO_EAST;
            case SOUTH -> NORTH_TO_SOUTH;
            case WEST -> EAST_TO_WEST;
        };
    }

    /** 方向を {@code W>E} 形式で表す。 */
    String label() {
        return label;
    }

    /**
     * 主軸規則 (ADR-0012 決定7)。点列 P0 = 始点、P1〜Pn = 必須点、P(n+1) = 終点について、必須点 i の方向を
     * D = P(i+1) − P(i−1) から決める。入力だけから決まり、常に直進する。
     *
     * <ul>
     *   <li>|Dx| ≥ |Dy| かつ Dx ≠ 0: Dx &gt; 0 なら W&gt;E、Dx &lt; 0 なら E&gt;W (同値は水平を優先)。</li>
     *   <li>|Dy| &gt; |Dx|: Dy &gt; 0 なら N&gt;S、Dy &lt; 0 なら S&gt;N。</li>
     *   <li>両軸とも 0 (前後の点が同じ位置、P → Q → P): 到着方向 P(i) − P(i−1) に直進する。</li>
     *   <li>到着方向も 0 (連続同一点): W&gt;E (防御。起動前検査で拒否されるので通常は到達しない)。</li>
     * </ul>
     *
     * @param waypoints 始点・必須点・終点を並べた点列 (必須点数 + 2 点)
     * @return 必須点ごとの方向。必須点と同じ長さ
     */
    static List<ThroughDirection> axisRule(List<Point> waypoints) {
        List<ThroughDirection> directions = new ArrayList<>(waypoints.size() - 2);
        for (int i = 1; i < waypoints.size() - 1; i++) {
            Point via = waypoints.get(i);
            double dx = waypoints.get(i + 1).x() - waypoints.get(i - 1).x();
            double dy = waypoints.get(i + 1).y() - waypoints.get(i - 1).y();
            if (dx == 0 && dy == 0) {
                dx = via.x() - waypoints.get(i - 1).x();
                dy = via.y() - waypoints.get(i - 1).y();
            }
            Side departure;
            if (Math.abs(dx) >= Math.abs(dy) && dx != 0) {
                departure = dx > 0 ? Side.EAST : Side.WEST;
            } else if (dy != 0) {
                departure = dy > 0 ? Side.SOUTH : Side.NORTH;
            } else {
                departure = Side.EAST;
            }
            directions.add(going(departure));
        }
        return List.copyOf(directions);
    }

    /**
     * 方向 {@code direction} で必須点 {@code via} を通るための仮想要素の本体 (中心を必須点に一致させる)。
     * 水平に通過する点 (ピン WEST / EAST) は幅 0 × 高さ 1、垂直に通過する点 (ピン NORTH / SOUTH) は幅 1 × 高さ 0。
     */
    static Rect lineBody(Point via, ThroughDirection direction) {
        // 到着側と出発側は向かい合うので、到着側の辺だけで縦線か横線かが決まる
        return lineBody(via, direction.arrival);
    }

    /**
     * ピンの辺が {@code pinSide} だけである点 {@code center} の線状仮想要素の本体 (中心を {@code center} に一致させる)。
     * 東西のピンは幅 0 × 高さ 1 の縦線、南北のピンは幅 1 × 高さ 0 の横線になる。
     * 通過可能なノードの接続点の仮想要素 ({@link EndpointDummy}) が使う。
     */
    static Rect lineBody(Point center, Side pinSide) {
        return pinSide == Side.WEST || pinSide == Side.EAST
                ? new Rect(center.x(), center.y() - LINE_EXTENT / 2, 0, LINE_EXTENT)
                : new Rect(center.x() - LINE_EXTENT / 2, center.y(), LINE_EXTENT, 0);
    }

    /**
     * 仮想要素の本体とピンの辺の組合せが方式の対象か (ADR-0012 決定6)。server はピンを「ポート中心 ÷ ノードの幅/高さ」の
     * 比率で置くので、幅・高さ 0、幅 0 の NORTH/SOUTH のピン、高さ 0 の WEST/EAST のピンは NaN になり異常終了する。
     * 主軸規則と {@link #lineBody} では生成されないので、これは防御である。
     */
    static boolean supported(Rect body, Side arrival, Side departure) {
        boolean pinsHorizontal = arrival == Side.WEST || arrival == Side.EAST
                || departure == Side.WEST || departure == Side.EAST;
        boolean pinsVertical = arrival == Side.NORTH || arrival == Side.SOUTH
                || departure == Side.NORTH || departure == Side.SOUTH;
        if (body.width() == 0 && body.height() == 0) {
            return false;
        }
        if (body.width() == 0 && pinsVertical) {
            return false;
        }
        return body.height() != 0 || !pinsHorizontal;
    }
}
