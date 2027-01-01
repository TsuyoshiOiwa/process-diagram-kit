package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.layout.PlacedEdge;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 配線計画。辺ごとの障害物集合と、それからまとめた配線要求のグループ (ADR-0018 決定1・2、ADR-0020 決定1・3、
 * ADR-0021 決定1、ADR-0023 決定2)。{@link RoutingPlanner#plan(RoutingPlanInput)} が組み立てる。
 *
 * <p>探索はしない。呼び出し側が {@link #groups()} の順に {@code EdgeRouter.route} を呼び、FIXED は
 * {@link #fixedGroups()} を検査 ({@code FixedRouteValidator}) に渡す。FIXED は探索辺にも障害物にも入っていない
 * (ADR-0020 決定2)。
 *
 * <p>この型と内部の型は不変で、入力 ({@link RoutingPlanInput}) のリストや写像を変更も共有もしない。
 *
 * @param edgeObstacles 辺 ID → 障害物の出現 ID 集合。FIXED を含むすべての辺について持つ。辺 ID の辞書順に列挙される。不変
 * @param groups        AUTO・VIA の探索グループ。最小辺 ID の辞書順。自動配線の対象がなければ空。不変
 * @param fixedGroups   FIXED のグループ (同じ障害物集合の辺をまとめたもの)。最小辺 ID の辞書順。FIXED がなければ空。不変
 */
public record RoutingPlan(
        Map<EdgeId, Set<String>> edgeObstacles,
        List<RoutingGroup> groups,
        List<FixedGroup> fixedGroups) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code edgeObstacles}、そのキー・値、リスト、またはリストの要素が null の場合
     */
    public RoutingPlan {
        Map<EdgeId, Set<String>> obstacles = new LinkedHashMap<>();
        for (Map.Entry<EdgeId, Set<String>> entry : Objects.requireNonNull(edgeObstacles, "edgeObstacles").entrySet()) {
            obstacles.put(Objects.requireNonNull(entry.getKey(), "edgeObstacles key"),
                    Objects.requireNonNull(entry.getValue(), "edgeObstacles value"));
        }
        edgeObstacles = Collections.unmodifiableMap(obstacles);
        groups = immutableCopy(groups, "groups");
        fixedGroups = immutableCopy(fixedGroups, "fixedGroups");
    }

    /**
     * AUTO・VIA の探索グループ。同じ障害物集合を持つ辺を 1 グラフとして {@link RoutingRequest} にまとめたもの。
     * 1 グループにつき {@code EdgeRouter.route} を 1 回呼ぶ (ADR-0021 決定1)。
     *
     * @param edgeIds     グループ内の辺 ID。辞書順。{@code request.edges()} の辺 ID と同じ順序
     * @param obstacleIds このグループの辺が回避する出現 ID の集合。空もあり得る (障害物なし)。不変。列挙順は出現 ID の辞書順
     * @param request     グループの配線要求。{@code nodes} は配置結果の全出現を ID 順に並べ、{@code obstacle} だけを
     *                    この集合で設定したもの。{@code edges} は {@code edgeIds} の順。{@code fixedRoutes} は空
     */
    public record RoutingGroup(List<EdgeId> edgeIds, Set<String> obstacleIds, RoutingRequest request) {

        /**
         * コンストラクタ。
         *
         * @throws NullPointerException いずれかの成分、{@code edgeIds} の要素が null の場合
         */
        public RoutingGroup {
            edgeIds = immutableCopy(edgeIds, "edgeIds");
            // Set.copyOf は列挙順を保証しないので、渡された順序 (出現 ID の辞書順) を保つ不変の集合にする
            obstacleIds = immutableSet(obstacleIds);
            Objects.requireNonNull(request, "request");
        }

        /**
         * この要求の {@link Node} の並び。{@code request().nodes()} と同じリスト (配置結果の全出現、出現 ID の辞書順)。
         * グループごとに別のインスタンスで、同じ出現でもグループが違えば {@code obstacle} が違い得る。
         *
         * @return 要求のノード。不変
         */
        public List<Node> nodes() {
            return request.nodes();
        }
    }

    /**
     * FIXED のグループ。同じ障害物集合を持つ FIXED の辺をまとめ、検査 ({@code FixedRouteValidator}) に渡すデータを
     * 持つ。FIXED は探索に入れないので {@link RoutingRequest} は持たない (ADR-0020 決定2、ADR-0022 決定2)。
     *
     * <p>異なる障害物集合の FIXED を 1 つの禁止領域表で検査しないこと (ADR-0020 決定3)。このグループ単位で
     * {@code FixedRouteValidator.Request} を作れば、集合ごとに要求が分かれる。
     *
     * @param edgeIds     グループ内の辺 ID。辞書順。{@code edges} と同じ順序
     * @param edges       グループ内の {@link PlacedEdge}。{@code edgeIds} と同じ順序。両端の接続点と絶対点列は配置結果のまま
     * @param obstacleIds このグループの辺が回避する出現 ID の集合。空もあり得る。不変。列挙順は出現 ID の辞書順
     * @param nodes       検査に渡す {@link Node}。配置結果の全出現を出現 ID の辞書順に並べ、{@code obstacle} だけを
     *                    この集合で設定したもの。グループごとに別のインスタンス
     */
    public record FixedGroup(List<EdgeId> edgeIds, List<PlacedEdge> edges, Set<String> obstacleIds, List<Node> nodes) {

        /**
         * コンストラクタ。
         *
         * @throws NullPointerException いずれかの成分、リストの要素が null の場合
         */
        public FixedGroup {
            edgeIds = immutableCopy(edgeIds, "edgeIds");
            edges = immutableCopy(edges, "edges");
            obstacleIds = immutableSet(obstacleIds);
            nodes = immutableCopy(nodes, "nodes");
        }
    }

    private static <T> List<T> immutableCopy(List<? extends T> list, String name) {
        Objects.requireNonNull(list, name);
        for (T element : list) {
            Objects.requireNonNull(element, name + " must not contain null");
        }
        return List.copyOf(list);
    }

    /** 渡された集合を複製した不変の集合。列挙順は渡された順序を保つ (順序は呼び出し側が辞書順に整えて渡す)。 */
    private static Set<String> immutableSet(Set<String> ids) {
        Objects.requireNonNull(ids, "obstacleIds");
        return Collections.unmodifiableSet(new LinkedHashSet<>(ids));
    }
}
