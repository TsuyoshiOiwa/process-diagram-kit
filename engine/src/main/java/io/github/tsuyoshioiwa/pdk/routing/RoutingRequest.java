package io.github.tsuyoshioiwa.pdk.routing;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * グラフ単位の配線要求。
 *
 * <p>辺同士の重複や交差、平行する辺の間隔、同じ接続点から出る辺の整理、固定経路との干渉は
 * 辺の間の関係である。そのため配線はエッジ1本ずつではなく、グラフ (図) 単位で依頼する。
 * この境界は特定の配線エンジンの仕様には依存しない。
 *
 * <p>障害物と固定経路は共有情報なので、エッジごとに持たせずここに置く。
 *
 * <p>構築時には呼び出し側の誤りだけを拒否する (null、空白のID、重複するエッジID、
 * 自動配線と固定経路の両方に含まれるエッジ)。個々のエッジの接続点が正しいかは配線処理が判定し、
 * そのエッジだけの失敗として返す。
 *
 * @param obstacles   自動配線の辺が通ってはいけない領域。接続点を持つノードを含む。不変
 * @param edges       自動配線するエッジ。結果はこの順序で1件ずつ返る。不変
 * @param fixedRoutes 自動配線の対象外の固定経路。他の辺の回避対象として渡す。不変
 */
public record RoutingRequest(
        List<Obstacle> obstacles,
        List<RouteRequest> edges,
        List<FixedRoute> fixedRoutes) {

    public RoutingRequest {
        obstacles = immutableCopy(obstacles, "obstacles");
        edges = immutableCopy(edges, "edges");
        fixedRoutes = immutableCopy(fixedRoutes, "fixedRoutes");

        Set<String> obstacleIds = new HashSet<>();
        for (Obstacle obstacle : obstacles) {
            if (!obstacleIds.add(obstacle.id())) {
                throw new IllegalArgumentException("duplicate obstacle id: " + obstacle.id());
            }
        }

        Set<EdgeId> edgeIds = new HashSet<>();
        for (RouteRequest edge : edges) {
            if (!edgeIds.add(edge.edgeId())) {
                throw new IllegalArgumentException("duplicate edge id in edges: " + edge.edgeId().value());
            }
        }
        Set<EdgeId> fixedEdgeIds = new HashSet<>();
        for (FixedRoute fixed : fixedRoutes) {
            EdgeId edgeId = fixed.edgeId();
            if (edgeIds.contains(edgeId)) {
                throw new IllegalArgumentException(
                        "edge id used both in edges and fixedRoutes: " + edgeId.value());
            }
            if (!fixedEdgeIds.add(edgeId)) {
                throw new IllegalArgumentException("duplicate edge id in fixedRoutes: " + edgeId.value());
            }
        }
    }

    private static <T> List<T> immutableCopy(List<T> list, String name) {
        Objects.requireNonNull(list, name);
        for (T element : list) {
            Objects.requireNonNull(element, name + " must not contain null");
        }
        return List.copyOf(list);
    }
}
