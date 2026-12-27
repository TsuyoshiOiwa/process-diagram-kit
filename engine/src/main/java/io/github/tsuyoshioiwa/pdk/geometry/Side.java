package io.github.tsuyoshioiwa.pdk.geometry;

/**
 * 矩形の辺の向き。原点は左上で、上を NORTH、右を EAST、下を SOUTH、左を WEST とする。
 *
 * <p>layout (未指定の接続方向を決める) と routing (解決済みの向きを受け取る) の両方が使うため、
 * geometry に置く。外部ライブラリの同じ名前の列挙とはアダプターで変換する。
 */
public enum Side {
    NORTH, EAST, SOUTH, WEST
}
