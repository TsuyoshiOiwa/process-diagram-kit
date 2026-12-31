package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Side;

import java.util.List;
import java.util.Objects;

/**
 * 辺の配置指定。
 *
 * <p>両端は図形またはコンテナ (Pool・Lane) の出現IDを参照する (ADR-0020 決定1)。型ごとの接続可否属性や業務上の接続制約は
 * 設けない。参照先が配置されていなければ配置時に {@code UNKNOWN_SHAPE} になる。図形と辺の ID 空間は別々で
 * (ADR-0011 決定1)、同じ文字列を両方に使える。配線方式と点列の関係は ADR-0002 決定1 に従い、AUTO は点列を持たない。
 * FIXED が折れ点を持たないことは許す。
 *
 * @param id         辺ID。空白でない
 * @param sourceId   接続元の出現ID。図形またはコンテナ。空白でない
 * @param targetId   接続先の出現ID。図形またはコンテナ。空白でない
 * @param sourceSide 接続元の接続方向。null なら layout が決める
 * @param targetSide 接続先の接続方向。null なら layout が決める
 * @param mode       配線方式
 * @param points     指定点列。VIA は必須通過点、FIXED は全折れ点、AUTO は空。通過する順序
 */
public record EdgeSpec(String id, String sourceId, String targetId, Side sourceSide, Side targetSide,
                       RoutingMode mode, List<PointSpec> points) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code id}、{@code sourceId}、{@code targetId}、{@code mode}、{@code points}、
     *                              または {@code points} の要素が null の場合
     * @throws IllegalArgumentException ID が空白の場合、または AUTO に点列がある場合
     */
    public EdgeSpec {
        LayoutChecks.requireNonBlank(id, "id");
        LayoutChecks.requireNonBlank(sourceId, "sourceId");
        LayoutChecks.requireNonBlank(targetId, "targetId");
        Objects.requireNonNull(mode, "mode");
        points = LayoutChecks.copy(points, "points");
        if (mode == RoutingMode.AUTO && !points.isEmpty()) {
            throw new IllegalArgumentException("AUTO must not have points but edge " + id + " has " + points.size());
        }
    }
}
