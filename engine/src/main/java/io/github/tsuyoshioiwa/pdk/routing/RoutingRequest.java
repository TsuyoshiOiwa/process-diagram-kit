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
 * <p>辺同士の重複や交差、平行する辺の間隔、同じ接続点から出る辺の整理、固定経路との干渉は
 * 辺の間の関係である。そのため配線はエッジ1本ずつではなく、グラフ (図) 単位で依頼する。
 * この境界は特定の配線エンジンの仕様には依存しない。
 *
 * <p>図形と固定経路は共有情報なので、エッジごとに持たせずここに置く。図形は接続点を持てる
 * {@link Node} と持たない {@link Obstacle} を1つのリストで渡す (ADR-0006 決定1)。
 * 両者で ID の名前空間は1つ ({@link RoutingShape#diagnosticId()}) である。図形は本体と余白を別に持ち
 * ({@link RoutingShape#body()}、{@link RoutingShape#margin()})、呼び出し側は余白を矩形に加算しない。
 *
 * <p>構築時には呼び出し側の誤りだけを拒否する (null、空白のID、種類をまたぐ重複する図形ID、
 * 重複するエッジID、自動配線と固定経路の両方に含まれるエッジ)。個々のエッジの接続点が正しいかは
 * 配線処理が判定し、そのエッジだけの失敗として返す。
 *
 * <p>図形の ID と辺の ID は別々の名前空間である。{@link Node} {@code A} と {@link EdgeId} {@code A} は共存する。
 * 予約語はなく、比較は {@link String#equals} だけである (ADR-0011 決定1〜4)。
 *
 * @param shapes      自動配線の辺が通ってはいけない領域を持つ図形。接続点を持つノードを含む。不変。
 *                    {@code Node} だけ、{@code Obstacle} だけのリストも渡せる
 * @param edges       自動配線するエッジ。AUTO と VIA ({@link RouteRequest#viaPoints()} が空でない辺) を混在させられる。
 *                    結果はこの順序で1件ずつ返る。不変
 * @param fixedRoutes 自動配線の対象外の固定経路。設計上は他の辺の回避対象 (ADR-0002 決定10) だが、
 *                    現行の {@code LibavoidEdgeRouter} は配線に使わず、指定しても配線結果は変わらない
 *                    (ADR-0003 決定7)。エッジ ID の重複検査には使う。不変
 */
public record RoutingRequest(
        List<? extends RoutingShape> shapes,
        List<RouteRequest> edges,
        List<FixedRoute> fixedRoutes) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException リスト、またはその要素が null の場合
     * @throws IllegalArgumentException 図形 ID が種類をまたいで重複している場合、{@code edges} 内のエッジ ID が
     *         重複している場合、{@code edges} と {@code fixedRoutes} の両方に同じエッジ ID がある場合、
     *         {@code fixedRoutes} 内のエッジ ID が重複している場合
     */
    public RoutingRequest {
        shapes = immutableCopy(shapes, "shapes");
        edges = immutableCopy(edges, "edges");
        fixedRoutes = immutableCopy(fixedRoutes, "fixedRoutes");

        Set<String> shapeIds = new HashSet<>();
        for (RoutingShape shape : shapes) {
            if (!shapeIds.add(shape.diagnosticId())) {
                throw new IllegalArgumentException("duplicate shape id: " + shape.diagnosticId());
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
     * 接続点を持てる図形 ({@link Node}) だけを ID で引く写像を返す。{@link Obstacle} は含まれないので、
     * {@link Endpoint#nodeId()} が接続できない要素に解決することはない (ADR-0006 決定1)。
     * 順序は {@link #shapes()} の並び、内容は変更できない。呼び出すたびに組み立てるので、
     * 辺ごとではなく配線 (要求) ごとに 1 回呼ぶこと。
     *
     * @return 接続点を持てる図形だけを ID で引く写像。不変
     */
    public Map<NodeId, Node> nodesById() {
        Map<NodeId, Node> nodes = new LinkedHashMap<>();
        for (RoutingShape shape : shapes) {
            if (shape instanceof Node node) {
                nodes.put(node.id(), node);
            }
        }
        return Collections.unmodifiableMap(nodes);
    }

    private static <T> List<T> immutableCopy(List<? extends T> list, String name) {
        Objects.requireNonNull(list, name);
        for (T element : list) {
            Objects.requireNonNull(element, name + " must not contain null");
        }
        return List.copyOf(list);
    }
}
