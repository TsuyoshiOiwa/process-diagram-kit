package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.layout.ConnectionPoint;
import io.github.tsuyoshioiwa.pdk.layout.LayoutDiagnostic;
import io.github.tsuyoshioiwa.pdk.layout.LayoutResult;
import io.github.tsuyoshioiwa.pdk.layout.PlacedContainer;
import io.github.tsuyoshioiwa.pdk.layout.PlacedEdge;
import io.github.tsuyoshioiwa.pdk.layout.PlacedShape;
import io.github.tsuyoshioiwa.pdk.layout.RoutingMode;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 配置結果と解決済みの属性から、辺ごとの障害物集合を求め、AUTO・VIA を配線要求のグループにまとめる
 * (ADR-0018 決定1・2、ADR-0020 決定1・3、ADR-0021 決定1、ADR-0023 決定2)。
 *
 * <p><b>障害物の判定。</b>辺ごとに、図形とコンテナの本体について {@code shape.z > flow.z} なら障害物とする
 * (ADR-0018 決定1・2)。辺と z が等しければ通過可能。接続元・接続先も例外にしない (ADR-0020 決定1)。
 * ラベル (見出しを含む) は対象にしない (ADR-0019 決定1)。辺を他の辺の障害物にしない (ADR-0020 決定2)。
 *
 * <p><b>グループ化。</b>AUTO・VIA の辺を、障害物の出現 ID 集合の完全一致でまとめる。z の値・端点・集合の件数では
 * 判定しない (ADR-0021 決定1)。空集合 (障害物なし) も 1 グループにする。FIXED は探索に入れず、同じ集合ごとに
 * {@link RoutingPlan.FixedGroup} として検査側に渡すデータにする。FIXED を探索辺にも障害物にも加えない。
 *
 * <p><b>順序。</b>グループ内は辺 ID の辞書順、グループ間は最小辺 ID の辞書順 ({@link String#compareTo})。
 * 入力の列挙順には依存しない。グループ専用の ID は設けない (ADR-0023 決定2)。
 *
 * <p><b>Node。</b>各グループの {@code nodes} は、配置結果に残ったすべての出現 (コンテナと図形) を出現 ID の辞書順に
 * 並べたもので、{@code obstacle} だけがグループごとに異なる。端点にならない通過可能な出現も含める (routing は
 * 端点にならない false のノードの本体も余白も使わない。含めても結果は変わらない)。グループごとに別の {@link Node}
 * を作るので、同じ出現の真偽がグループ間で違っても他の要求に漏れない。本体は配置結果の矩形そのまま、余白は
 * 解決済みモデルの値そのまま (layout もこのクラスも加算しない)。
 *
 * <p><b>保つもの。</b>{@link ConnectionPoint} は位置と方向をそのまま {@link Endpoint} へ、VIA の絶対点列は順序を
 * 保って {@link RouteRequest#viaPoints()} へ入れる。座標の丸め・並べ替え・点の削除はしない。
 *
 * <p><b>探索はしない。</b>{@code EdgeRouter.route} は呼び出し側が {@link RoutingPlan#groups()} の順に別途呼ぶ。
 * 外部プロセスもファイルも使わない。状態を持たず、複数スレッドから呼べる。入力のリストも写像も変更しない。
 */
public final class RoutingPlanner {

    private RoutingPlanner() {
    }

    /**
     * 配線計画を組み立てる。
     *
     * @param input 配置結果と解決済みの z・余白
     * @return 辺ごとの障害物集合、AUTO・VIA の探索グループ (実行順)、FIXED のグループ。いずれも不変で、入力のリストを変更も共有もしない
     * @throws NullPointerException {@code input} が null の場合
     * @throws IllegalArgumentException 配置結果に診断が残っている場合、配置結果に残った出現の z または余白、辺の z が
     *         写像にない場合、余白が有限でないか負の場合、配置結果の中で出現 ID または辺 ID が重複している場合
     *         (いずれも呼び出し側の誤り。図の内容の不成立はここへ来る前に診断として返されているはずである)
     */
    public static RoutingPlan plan(RoutingPlanInput input) {
        Objects.requireNonNull(input, "input");
        LayoutResult layout = input.layout();
        requireNoDiagnostics(layout);
        List<Occurrence> occurrences = occurrences(layout, input);

        // 1. 辺ごとの障害物集合。入力の列挙順に依らないよう、辺は ID で並べてから扱う (ADR-0018 決定1)
        List<PlacedEdge> edges = sortedEdges(layout);
        Map<EdgeId, Set<String>> edgeObstacles = new LinkedHashMap<>();
        Map<List<String>, List<PlacedEdge>> searchBuckets = new HashMap<>();
        Map<List<String>, List<PlacedEdge>> fixedBuckets = new HashMap<>();
        for (PlacedEdge edge : edges) {
            List<String> key = obstacleIds(occurrences, zOfEdge(input, edge.id()));
            edgeObstacles.put(new EdgeId(edge.id()), immutableSet(key));
            // 2. AUTO・VIA は集合の完全一致でまとめ、FIXED は探索から外す (ADR-0021 決定1、ADR-0020 決定2)
            Map<List<String>, List<PlacedEdge>> buckets = edge.mode() == RoutingMode.FIXED ? fixedBuckets : searchBuckets;
            buckets.computeIfAbsent(key, ignored -> new ArrayList<>()).add(edge);
        }

        // 3. グループごとの Node と要求。バケット内の辺は並べ替え済みの列から投入したので ID 順 (ADR-0023 決定2)
        return new RoutingPlan(edgeObstacles, searchGroups(searchBuckets, occurrences),
                fixedGroups(fixedBuckets, occurrences));
    }

    // ---- 出現 (コンテナと図形を同じ名前空間で扱う) ----

    private record Occurrence(String id, Rect body, int z, double margin) {
    }

    /** 配置結果に残ったコンテナと図形を、出現 ID の辞書順で返す。z と余白は解決済みモデルから引き、欠けていれば拒否する。 */
    private static List<Occurrence> occurrences(LayoutResult layout, RoutingPlanInput input) {
        List<Occurrence> occurrences = new ArrayList<>(layout.containers().size() + layout.shapes().size());
        Set<String> ids = new HashSet<>();
        for (PlacedContainer container : layout.containers()) {
            occurrences.add(occurrence(ids, container.id(), container.bounds(), input));
        }
        for (PlacedShape shape : layout.shapes()) {
            occurrences.add(occurrence(ids, shape.id(), shape.bounds(), input));
        }
        occurrences.sort(Comparator.comparing(Occurrence::id));
        return occurrences;
    }

    private static Occurrence occurrence(Set<String> ids, String id, Rect body, RoutingPlanInput input) {
        if (!ids.add(id)) {
            throw new IllegalArgumentException("duplicate shape id: " + id);
        }
        // z と余白は 0 や既定値で補わない。解決済みモデルに欠けているのは呼び出し側の誤りである
        Integer z = input.shapeZ().get(id);
        if (z == null) {
            throw new IllegalArgumentException("z of shape " + id + " is missing");
        }
        Double margin = input.shapeMargin().get(id);
        if (margin == null) {
            throw new IllegalArgumentException("margin of shape " + id + " is missing");
        }
        // Node.margin と同じ規則。グループが 0 件でも入力の誤りは拒否する
        if (!Double.isFinite(margin) || margin < 0) {
            throw new IllegalArgumentException("margin of shape " + id + " must be finite and non-negative but was " + margin);
        }
        return new Occurrence(id, body, z, margin);
    }

    // ---- 辺ごとの障害物集合とグループ ----

    /** 配置結果の辺を ID の辞書順に並べる (写してから並べるので入力は変わらない)。重複する ID は呼び出し側の誤りとして拒否する。 */
    private static List<PlacedEdge> sortedEdges(LayoutResult layout) {
        List<PlacedEdge> edges = new ArrayList<>(layout.edges());
        Set<String> ids = new HashSet<>();
        for (PlacedEdge edge : edges) {
            if (!ids.add(edge.id())) {
                throw new IllegalArgumentException("duplicate edge id: " + edge.id());
            }
        }
        edges.sort(Comparator.comparing(PlacedEdge::id));
        return edges;
    }

    private static int zOfEdge(RoutingPlanInput input, String edgeId) {
        Integer z = input.edgeZ().get(edgeId);
        if (z == null) {
            throw new IllegalArgumentException("z of edge " + edgeId + " is missing");
        }
        return z;
    }

    /**
     * 辺 {@code flowZ} にとって障害物となる出現の ID を辞書順で返す (グループ化のキーにもなるので不変)。
     * 接続元・接続先も例外にしない (ADR-0020 決定1)。
     */
    private static List<String> obstacleIds(List<Occurrence> occurrences, int flowZ) {
        List<String> ids = new ArrayList<>();
        for (Occurrence occurrence : occurrences) {
            // 等しい場合は通過可能 (ADR-0018 決定1)。同じ z の描画順に使う ID は判定に使わない
            if (occurrence.z() > flowZ) {
                ids.add(occurrence.id());
            }
        }
        return List.copyOf(ids);
    }

    private static List<RoutingPlan.RoutingGroup> searchGroups(Map<List<String>, List<PlacedEdge>> buckets,
            List<Occurrence> occurrences) {
        List<RoutingPlan.RoutingGroup> groups = new ArrayList<>(buckets.size());
        for (Map.Entry<List<String>, List<PlacedEdge>> bucket : buckets.entrySet()) {
            List<PlacedEdge> edges = bucket.getValue();
            List<EdgeId> edgeIds = new ArrayList<>(edges.size());
            List<RouteRequest> requests = new ArrayList<>(edges.size());
            for (PlacedEdge edge : edges) {
                edgeIds.add(new EdgeId(edge.id()));
                requests.add(toRouteRequest(edge));
            }
            // FIXED は探索辺にも障害物にも入れないので fixedRoutes は空 (ADR-0020 決定2)
            RoutingRequest request = new RoutingRequest(nodes(occurrences, bucket.getKey()), requests, List.of());
            groups.add(new RoutingPlan.RoutingGroup(edgeIds, immutableSet(bucket.getKey()), request));
        }
        // グループ間は最小辺 ID の辞書順 (ADR-0023 決定2)。バケットの列挙順には依存させない
        groups.sort(Comparator.comparing(group -> group.edgeIds().get(0).value()));
        return List.copyOf(groups);
    }

    private static List<RoutingPlan.FixedGroup> fixedGroups(Map<List<String>, List<PlacedEdge>> buckets,
            List<Occurrence> occurrences) {
        List<RoutingPlan.FixedGroup> groups = new ArrayList<>(buckets.size());
        for (Map.Entry<List<String>, List<PlacedEdge>> bucket : buckets.entrySet()) {
            List<PlacedEdge> edges = bucket.getValue();
            List<EdgeId> edgeIds = new ArrayList<>(edges.size());
            for (PlacedEdge edge : edges) {
                edgeIds.add(new EdgeId(edge.id()));
            }
            groups.add(new RoutingPlan.FixedGroup(edgeIds, edges, immutableSet(bucket.getKey()),
                    nodes(occurrences, bucket.getKey())));
        }
        groups.sort(Comparator.comparing(group -> group.edgeIds().get(0).value()));
        return List.copyOf(groups);
    }

    /** 配置結果の全出現を ID 順に Node にする。obstacle だけをこのグループの集合で決める。グループごとに別のインスタンスを作る。 */
    private static List<Node> nodes(List<Occurrence> occurrences, List<String> obstacleIds) {
        Set<String> obstacles = new HashSet<>(obstacleIds);
        List<Node> nodes = new ArrayList<>(occurrences.size());
        for (Occurrence occurrence : occurrences) {
            // 本体は配置結果の矩形そのまま、余白は解決済みモデルの値そのまま (加算しない)
            nodes.add(new Node(new NodeId(occurrence.id()), occurrence.body(), occurrence.margin(),
                    obstacles.contains(occurrence.id())));
        }
        return List.copyOf(nodes);
    }

    /** 接続点は位置と方向を保ち、点列は順序を保つ。座標の丸め・並べ替え・削除はしない。 */
    private static RouteRequest toRouteRequest(PlacedEdge edge) {
        return new RouteRequest(new EdgeId(edge.id()),
                toEndpoint(edge.sourceId(), edge.source()), toEndpoint(edge.targetId(), edge.target()), edge.points());
    }

    private static Endpoint toEndpoint(String occurrenceId, ConnectionPoint connectionPoint) {
        return new Endpoint(new NodeId(occurrenceId), connectionPoint.point(), connectionPoint.side());
    }

    private static void requireNoDiagnostics(LayoutResult layout) {
        // 配置に失敗した図形を欠いたまま配線を計画しない (ADR-0022 決定4)。呼び出し側は配置診断で止まる
        if (!layout.diagnostics().isEmpty()) {
            String shown = layout.diagnostics().stream()
                    .limit(3)
                    .map(LayoutDiagnostic::display)
                    .collect(Collectors.joining(", "));
            throw new IllegalArgumentException("layout has " + layout.diagnostics().size()
                    + " diagnostics; stop before planning routing: " + shown);
        }
    }

    /** 辞書順に並んだ ID の不変の集合 (列挙順も辞書順)。 */
    private static Set<String> immutableSet(List<String> sortedIds) {
        return Collections.unmodifiableSet(new LinkedHashSet<>(sortedIds));
    }
}
