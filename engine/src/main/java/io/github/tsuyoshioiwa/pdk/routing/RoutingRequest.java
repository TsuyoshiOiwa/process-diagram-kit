package io.github.tsuyoshioiwa.pdk.routing;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * グラフ単位の配線要求。
 *
 * <p>辺同士の重複や交差、平行する辺の間隔、同じ接続点から出る辺の整理は辺の間の関係である。そのため配線は
 * エッジ1本ずつではなく、グラフ (図) 単位で依頼する。この境界は特定の配線エンジンの仕様には依存しない。
 *
 * <p>図形と固定経路は共有情報なので、エッジごとに持たせずここに置く。図形はすべて {@link Node} で渡す
 * (ADR-0020 決定3)。辺の端点になる図形 (通過可否を問わない) と、端点にならない true の図形の両方を含める。
 * 図形は本体と余白を別に持ち ({@link Node#body()}、{@link Node#margin()})、呼び出し側は余白を矩形に加算しない。
 * 図形 ID は図形どうしで一意である。
 *
 * <p>1 つの要求の中で、経路が通ってはいけない図形 ({@link Node#obstacle()} が true) の集合は全辺で共通である。
 * 辺によって回避すべき図形が異なるときは、呼び出し側が集合ごとに要求を分ける (ADR-0021 決定1)。
 * 禁止領域の生成・VIA 必須点の検査・経路の侵入検査には true の {@link Node} だけを使い、端点の解決には全 {@link Node}
 * を使う (ADR-0020 決定3)。
 *
 * <p>構築時には呼び出し側の誤りだけを拒否する (null、空白のID、重複する図形ID、重複するエッジID、自動配線と固定経路の
 * 両方に含まれるエッジ)。個々のエッジの接続点が正しいかは配線処理が判定し、そのエッジだけの失敗として返す。
 *
 * <p>図形の ID と辺の ID は別々の名前空間である。{@link Node} {@code A} と {@link EdgeId} {@code A} は共存する。
 * 予約語はなく、比較は {@link String#equals} だけである (ADR-0011 決定1〜4)。
 *
 * @param nodes       配線対象の図形。辺の端点になる図形と、回避すべき図形を含む。不変。
 *                    各図形の {@link Node#obstacle()} が、この要求で禁止領域を作るかどうかを表す
 * @param edges       自動配線するエッジ。AUTO と VIA ({@link RouteRequest#viaPoints()} が空でない辺) を混在させられる。
 *                    結果はこの順序で1件ずつ返る。不変
 * @param fixedRoutes 自動配線の対象外の固定経路。FIXED は検査のみとし、探索にも障害物にも入れない
 *                    (ADR-0020 決定2)。{@code LibavoidEdgeRouter} は配線に使わず、指定しても配線結果は変わらない
 *                    (ADR-0003 決定7)。エッジ ID の重複検査には使う。不変
 */
public record RoutingRequest(
        List<Node> nodes,
        List<RouteRequest> edges,
        List<FixedRoute> fixedRoutes) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException リスト、またはその要素が null の場合
     * @throws IllegalArgumentException 図形 ID が重複している場合、{@code edges} 内のエッジ ID が重複している場合、
     *         {@code edges} と {@code fixedRoutes} の両方に同じエッジ ID がある場合、
     *         {@code fixedRoutes} 内のエッジ ID が重複している場合
     */
    public RoutingRequest {
        nodes = immutableCopy(nodes, "nodes");
        edges = immutableCopy(edges, "edges");
        fixedRoutes = immutableCopy(fixedRoutes, "fixedRoutes");

        Set<NodeId> nodeIds = new HashSet<>();
        for (Node node : nodes) {
            if (!nodeIds.add(node.id())) {
                throw new IllegalArgumentException("duplicate shape id: " + node.id().value());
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

    /**
     * 全 {@link Node} を ID で引く不変の {@link Map<NodeId, Node>}。端点の解決に使う。通過可否
     * ({@link Node#obstacle()}) にかかわらず全ノードを含むので、{@link Endpoint#nodeId()} は要求の図形のどれにでも
     * 解決できる (ADR-0020 決定1・3)。順序は {@link #nodes()} の並び。呼び出すたびに組み立てるので、
     * 辺ごとではなく配線 (要求) ごとに 1 回呼ぶこと。
     *
     * @return 全ノードを ID で引く写像。不変
     */
    public Map<NodeId, Node> nodesById() {
        Map<NodeId, Node> nodesById = new LinkedHashMap<>();
        for (Node node : nodes) {
            nodesById.put(node.id(), node);
        }
        return Collections.unmodifiableMap(nodesById);
    }

    private static <T> List<T> immutableCopy(List<? extends T> list, String name) {
        Objects.requireNonNull(list, name);
        for (T element : list) {
            Objects.requireNonNull(element, name + " must not contain null");
        }
        return List.copyOf(list);
    }
}
