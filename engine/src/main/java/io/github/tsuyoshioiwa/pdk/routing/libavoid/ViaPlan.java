package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 配線する VIA の辺の展開計画 (ADR-0011 決定6、ADR-0012 決定6〜8)。内部 ID の対応表と、方向候補から 1 試行のグラフを
 * 作る。対応表は要求について 1 回だけ作り、再探索の各試行で同じものを使う。
 *
 * <p>対応は型付きの鍵で持つ。区間は {@link SegmentKey}(元の辺 ID, 区間番号)、仮想要素は {@link DummyKey}(元の辺 ID,
 * 必須点番号)。元の ID と番号への復元はこの対応表だけを使い、文字列の分解 ({@code #} で割る、{@code __via__} で始まるか
 * 見る) で生成物を判定しない (利用者がこれらの文字を ID に使えるため、ADR-0011 決定4・7)。
 *
 * <p>通過可能なノード ({@link Node#obstacle()} が false) の接続点の仮想要素 ({@link EndpointDummy}) も同じ発行器で
 * 発行し、対応表 {@code endpointDummies} で元の接続点に戻す。こちらは方向候補に依存しないので要求で 1 回だけ作り、
 * 全試行で同じものを使う (ADR-0020「影響と検証事項」)。
 *
 * <p>希望名は区間が {@code {元の辺 ID}#{k}}、仮想要素が {@code __via__{元の辺 ID}#{i}}、接続点の仮想要素が
 * {@code __end__{ノード ID}#{向き}#{x},{y}}。元の ID と接続点から決まるので、同一入力では常に同じ希望名になり、
 * 利用者の ID と衝突した生成物だけが {@code ~n} の別名になる。
 *
 * <p>1 試行のグラフ ({@link Graph}) は、送った分割辺を内部 ID で引ける表も持つ。復元 ({@code ViaRouting.restore}) は
 * その表を使い、候補から区間を計算し直さない (12a R4)。再探索の試行では主軸規則と違う候補で送ることがあり、
 * 計算し直すと両端のピンの辺が送信内容と一致しない。
 */
final class ViaPlan {

    /** 区間の対応キー。元の辺 ID と区間番号 (0 から必須点数まで)。 */
    record SegmentKey(EdgeId edgeId, int index) {
    }

    /** 仮想要素の対応キー。元の辺 ID と必須点番号。 */
    record DummyKey(EdgeId edgeId, int viaIndex) {
    }

    /**
     * 1 試行のグラフ。図形は元の図形 (要求の {@code nodes()}) で、仮想要素と辺をここに持つ。
     *
     * @param endpointDummies 通過可能なノードの接続点の仮想要素。入力順 (辺ごとに接続元・接続先) で最初に現れた順。
     *                        試行ごとに同じ
     * @param dummies         必須点の仮想要素。入力順、辺ごとに必須点番号順
     * @param edges           通常辺・分割辺。入力順 (VIA の辺はその位置で区間に展開)。これが送信内容
     * @param segments        分割辺の内部 ID → 区間。試行で 1 回だけ作る表。復元は {@link #segment(EdgeId)} で引き、
     *                        候補 (両端のピンの辺を含む) を計算し直さない
     */
    record Graph(List<EndpointDummy> endpointDummies, List<ViaDummy> dummies, List<RouteRequest> edges,
            Map<EdgeId, Segment> segments) {
        Graph {
            endpointDummies = List.copyOf(endpointDummies);
            dummies = List.copyOf(dummies);
            edges = List.copyOf(edges);
            segments = Collections.unmodifiableMap(new LinkedHashMap<>(segments));
        }

        /** 内部 ID の分割辺。{@link #edges()} の同じ {@code RouteRequest} を返す。AUTO の辺はない。 */
        Segment segment(EdgeId internalId) {
            Segment segment = segments.get(internalId);
            if (segment == null) {
                throw new IllegalStateException("no segment for edge " + internalId.value());
            }
            return segment;
        }
    }

    /** 区間の内部の姿。{@code index} は 0 から。 */
    record Segment(int index, EdgeId segmentId, RouteRequest request) {
    }

    static final String DUMMY_PREFIX = "__via__";
    static final String SEPARATOR = "#";

    private final List<RouteRequest> viaEdges;
    private final Map<SegmentKey, EdgeId> segmentIds;
    private final Map<EdgeId, SegmentKey> segmentsByInternalId;
    private final Map<DummyKey, NodeId> dummyIds;
    private final Map<NodeId, DummyKey> dummiesByInternalId;
    private final List<EndpointDummy> endpointDummies;
    private final Map<NodeId, Endpoint> endpointsByInternalId;

    private ViaPlan(List<RouteRequest> viaEdges, Map<SegmentKey, EdgeId> segmentIds, Map<DummyKey, NodeId> dummyIds,
            List<EndpointDummy> endpointDummies) {
        this.viaEdges = List.copyOf(viaEdges);
        this.segmentIds = Collections.unmodifiableMap(new LinkedHashMap<>(segmentIds));
        this.dummyIds = Collections.unmodifiableMap(new LinkedHashMap<>(dummyIds));
        Map<EdgeId, SegmentKey> bySegment = new HashMap<>();
        segmentIds.forEach((key, id) -> bySegment.put(id, key));
        Map<NodeId, DummyKey> byDummy = new HashMap<>();
        dummyIds.forEach((key, id) -> byDummy.put(id, key));
        this.segmentsByInternalId = Map.copyOf(bySegment);
        this.dummiesByInternalId = Map.copyOf(byDummy);
        this.endpointDummies = List.copyOf(endpointDummies);
        Map<NodeId, Endpoint> byEndpointDummy = new HashMap<>();
        for (EndpointDummy dummy : endpointDummies) {
            byEndpointDummy.put(dummy.id(), dummy.endpoint());
        }
        this.endpointsByInternalId = Map.copyOf(byEndpointDummy);
    }

    /**
     * 計画を作る。プロセスを起動しない。
     *
     * <p>発行手順 (ADR-0011 決定6)。(a) 図形の名前空間へ宣言された図形 ID と全入力の端点参照 ID (拒否する辺の未定義参照も
     * 含む。戻り値は見ない)、辺の名前空間へ AUTO・VIA・FIXED の辺 ID (拒否する辺も含む) を予約する。宣言の重複は
     * {@link RoutingRequest} が既に拒否している。(b) 各生成物の希望名を、入力順 (辺ごとに必須点番号順の仮想要素、区間番号順の
     * 区間) に発行する。結果は順に依存しない。事前拒否した辺の分は作らないが、その ID は予約済み。
     * (c) 配線する辺の両端のうち通過可能なノードを指す接続点に、接続点ごとに仮想要素を発行する
     * ({@link EndpointDummy#issue})。
     *
     * @param request 元の要求
     * @param active  配線する辺 (起動前検査を通った AUTO と VIA)。入力順
     */
    static ViaPlan build(RoutingRequest request, List<RouteRequest> active) {
        IdIssuer issuer = new IdIssuer();
        for (Node node : request.nodes()) {
            issuer.reserveShape(node.id().value());
        }
        for (RouteRequest edge : request.edges()) {
            issuer.reserveEdge(edge.edgeId().value());
            issuer.reserveShape(edge.source().nodeId().value());
            issuer.reserveShape(edge.target().nodeId().value());
        }
        for (var fixed : request.fixedRoutes()) {
            issuer.reserveEdge(fixed.edgeId().value());
        }
        List<RouteRequest> viaEdges = active.stream().filter(RouteRequest::isVia).toList();
        Map<SegmentKey, EdgeId> segmentIds = new LinkedHashMap<>();
        Map<DummyKey, NodeId> dummyIds = new LinkedHashMap<>();
        for (RouteRequest edge : viaEdges) {
            EdgeId edgeId = edge.edgeId();
            int n = edge.viaPoints().size();
            for (int i = 0; i < n; i++) {
                String issued = issuer.issueShape(DUMMY_PREFIX + edgeId.value() + SEPARATOR + i);
                dummyIds.put(new DummyKey(edgeId, i), new NodeId(issued));
            }
            for (int k = 0; k <= n; k++) {
                String issued = issuer.issueEdge(edgeId.value() + SEPARATOR + k);
                segmentIds.put(new SegmentKey(edgeId, k), new EdgeId(issued));
            }
        }
        return new ViaPlan(viaEdges, segmentIds, dummyIds, EndpointDummy.issue(request.nodes(), active, issuer));
    }

    /** 配線する VIA の辺。入力順。 */
    List<RouteRequest> viaEdges() {
        return viaEdges;
    }

    /** 通過可能なノードの接続点の仮想要素。入力順 (辺ごとに接続元・接続先) で最初に現れた順。なければ空。 */
    List<EndpointDummy> endpointDummies() {
        return endpointDummies;
    }

    /** 内部 ID が接続点の仮想要素なら、それが表す元の接続点。元の図形・必須点の仮想要素は空。 */
    Optional<Endpoint> endpointOf(NodeId internalId) {
        return Optional.ofNullable(endpointsByInternalId.get(internalId));
    }

    /** 辺 {@code edge} の区間 {@code index} の内部 ID。 */
    EdgeId segmentId(EdgeId edge, int index) {
        return segmentIds.get(new SegmentKey(edge, index));
    }

    /** 辺 {@code edge} の必須点 {@code viaIndex} の仮想要素の内部 ID。 */
    NodeId dummyId(EdgeId edge, int viaIndex) {
        return dummyIds.get(new DummyKey(edge, viaIndex));
    }

    /** 内部 ID が区間ならその鍵。AUTO の辺や元の図形は空。 */
    Optional<SegmentKey> segmentOf(EdgeId internalId) {
        return Optional.ofNullable(segmentsByInternalId.get(internalId));
    }

    /** 内部 ID が仮想要素ならその鍵。元の図形は空。 */
    Optional<DummyKey> dummyOf(NodeId internalId) {
        return Optional.ofNullable(dummiesByInternalId.get(internalId));
    }

    /** 候補 0 (主軸規則) の組。辺ごと。 */
    Map<EdgeId, List<ThroughDirection>> axisCandidates() {
        Map<EdgeId, List<ThroughDirection>> candidates = new LinkedHashMap<>();
        for (RouteRequest edge : viaEdges) {
            candidates.put(edge.edgeId(), ThroughDirection.axisRule(ViaPreflight.waypoints(edge)));
        }
        return candidates;
    }

    /**
     * 1 試行のグラフを作る。通常辺・分割辺を 1 つのグラフにまとめ、辺は入力順 (VIA の辺はその位置で区間に展開) に並べる。
     * 図形は元のまま ({@link Graph} に含めない。呼び出し側が要求の {@code nodes()} を使う)。分割辺はこの試行の
     * 候補 {@code candidates} で決まり (両端のピンの辺が候補に依存する)、内部 ID で引ける表にも入れる。
     * 通過可能なノードの接続点の仮想要素は候補に依存しないので、計画のものをそのまま渡す。
     *
     * @param active     配線する辺 (AUTO と VIA)。入力順
     * @param candidates VIA の辺ごとの方向候補
     */
    Graph expand(List<RouteRequest> active, Map<EdgeId, List<ThroughDirection>> candidates) {
        List<ViaDummy> dummies = new ArrayList<>();
        List<RouteRequest> edges = new ArrayList<>();
        Map<EdgeId, Segment> segments = new LinkedHashMap<>();
        for (RouteRequest edge : active) {
            if (edge.viaPoints().isEmpty()) {
                edges.add(edge);
                continue;
            }
            List<ThroughDirection> directions = candidates.get(edge.edgeId());
            int n = edge.viaPoints().size();
            for (int i = 0; i < n; i++) {
                dummies.add(dummy(edge, i, directions.get(i)));
            }
            for (int k = 0; k <= n; k++) {
                Segment segment = segment(edge, k, directions);
                segments.put(segment.segmentId(), segment);
                edges.add(segment.request());
            }
        }
        return new Graph(endpointDummies, dummies, edges, segments);
    }

    private Segment segment(RouteRequest edge, int k, List<ThroughDirection> directions) {
        int n = edge.viaPoints().size();
        // 区間 k の始点は元の接続点か必須点 k−1 の出発ピン、終点は必須点 k の到着ピンか元の接続点
        Endpoint from = k == 0 ? edge.source() : pin(edge, k - 1, directions.get(k - 1).departure);
        Endpoint to = k == n ? edge.target() : pin(edge, k, directions.get(k).arrival);
        return new Segment(k, segmentId(edge.edgeId(), k), new RouteRequest(segmentId(edge.edgeId(), k), from, to));
    }

    private ViaDummy dummy(RouteRequest edge, int viaIndex, ThroughDirection direction) {
        NodeId id = dummyIds.get(new DummyKey(edge.edgeId(), viaIndex));
        return ViaDummy.of(id, edge.viaPoints().get(viaIndex), direction)
                .orElseThrow(() -> new IllegalStateException("unsupported dummy for " + edge.edgeId().value()
                        + " via " + viaIndex + " (" + direction.label() + ")"));
    }

    /** 必須点 {@code viaIndex} の {@code side} 側のピン。座標は必須点そのもの。 */
    private Endpoint pin(RouteRequest edge, int viaIndex, Side side) {
        NodeId id = dummyIds.get(new DummyKey(edge.edgeId(), viaIndex));
        return new Endpoint(id, edge.viaPoints().get(viaIndex), side);
    }
}
