package io.github.tsuyoshioiwa.pdk.layout;

/**
 * 図形の形状。
 *
 * <p>配置はどの形状でも外接矩形で行う。形状は接続点の候補 (矩形・円・ひし形の上下左右の中央) と scene の描画で使う。
 */
public enum ShapeKind {
    /** 角丸矩形を含む矩形。タスク、イベントの外枠など。 */
    RECTANGLE,
    /** ひし形。ゲートウェイ。 */
    DIAMOND,
    /** 円。 */
    CIRCLE
}
