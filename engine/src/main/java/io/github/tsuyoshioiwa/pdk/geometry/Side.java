package io.github.tsuyoshioiwa.pdk.geometry;

/**
 * 矩形の辺の向き。原点は左上で、上を NORTH、右を EAST、下を SOUTH、左を WEST とする。
 *
 * <p>layout (未指定の接続方向を決める) と routing (解決済みの向きを受け取る) の両方が使うため、
 * geometry に置く。外部ライブラリの同じ名前の列挙とはアダプターで変換する。
 */
public enum Side {
    /** 上辺。外向きは Y の負方向。 */
    NORTH,
    /** 右辺。外向きは X の正方向。 */
    EAST,
    /** 下辺。外向きは Y の正方向。 */
    SOUTH,
    /** 左辺。外向きは X の負方向。 */
    WEST
}
