package io.github.tsuyoshioiwa.pdk.layout;

/**
 * 辺の配線方式 (ADR-0002 決定1)。
 *
 * <p>AUTO は全経路を自動配線する。VIA は必須通過点を指定してその間を自動配線する。FIXED は全折れ点を指定し、自動配線の対象外になる。
 *
 * <p>layout は routing に依存しないため、この列挙を独自に持つ。application が routing の対応する値へ変換する。
 */
public enum RoutingMode {
    /** 全経路を自動配線する。指定点列は持たない。 */
    AUTO,
    /** 必須通過点を指定してその間を自動配線する。 */
    VIA,
    /** 全折れ点を指定する。 */
    FIXED
}
