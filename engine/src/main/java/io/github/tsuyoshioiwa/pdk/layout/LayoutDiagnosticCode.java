package io.github.tsuyoshioiwa.pdk.layout;

/** layout の診断コード。文言ではなくこの値で識別する。 */
public enum LayoutDiagnosticCode {
    /** 図形 (コンテナと図形) または辺の ID が重複している。重複した ID の要素はすべて配置しない。 */
    DUPLICATE_ID,
    /** 親のある要素を絶対位置で配置しようとした。親のある要素はグリッド座標で配置する。 */
    INVALID_POSITION,
    /** 寸法が 0 以下。 */
    INVALID_SIZE,
    /** 親参照が循環している。 */
    PARENT_CYCLE,
    /** 親、辺の両端、または点列の基準が配置されていない。 */
    UNKNOWN_PARENT,
    /** 接続元または接続先の図形が配置されていない。 */
    UNKNOWN_SHAPE,
    /** 点列の基準コンテナが配置されていない。 */
    UNKNOWN_FRAME,
    /** 計算した座標が有限値で表せない。 */
    UNREPRESENTABLE_COORDINATE
}
