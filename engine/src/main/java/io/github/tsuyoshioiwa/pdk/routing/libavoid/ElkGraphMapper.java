package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import org.eclipse.elk.alg.libavoid.options.LibavoidOptions;
import org.eclipse.elk.core.options.CoreOptions;
import org.eclipse.elk.core.options.EdgeRouting;
import org.eclipse.elk.graph.ElkEdge;
import org.eclipse.elk.graph.ElkEdgeSection;
import org.eclipse.elk.graph.ElkNode;
import org.eclipse.elk.graph.ElkPort;
import org.eclipse.elk.graph.util.ElkGraphUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * {@link RoutingRequest} と ELK のグラフ ({@code ElkNode}、{@code ElkPort}、{@code ElkEdge}) を相互に変換する。
 * ELK 固有の型はこのクラス内に閉じる (ADR-0001)。変換の規則 (true の図形は 1 つの {@code ElkNode}、ポートを持てるのは
 * 辺の端点になる true の {@link Node} と仮想要素、余白は探索用バッファで表す、座標系全体を平行移動する、マイクロレイアウトは
 * 省く) と、ELK 0.12.2 の実動作で確認した事項は {@code docs/design/engine/routing/libavoid.md}
 * 「ELK のグラフへの変換」「探索用バッファ」にまとめている。
 *
 * <p>{@link Node#obstacle()} が false のノード (通過可能な Pool など) の本体は探索用の矩形に登録しない
 * (ADR-0020「影響と検証事項」)。本体を渡すと探索が本体を避けて、Pool の内部を横切る経路が見つからなくなるためである。
 * そのノードを指す辺の端は、使う接続点にだけ置いた仮想要素 ({@link EndpointDummy}。VIA の A-line を応用した退化した線と
 * ピン 1 つ) に接続する。辺の端点にならない false のノードは仮想要素も作らない。false のノードの余白は探索用バッファにも
 * 事前拡張にも加えない (ADR-0020 決定3)。復元と検証は元の辺の ID と座標で行うので、このクラスは辺の ID を変えない。
 */
final class ElkGraphMapper {

    /** 配線の前後で変わったノードと、ID を含まない説明 (ADR-0011 決定7)。 */
    record Moved(NodeId node, String detail) {
    }

    /** ELK の {@code layout()} 前後で比較する、ノードとポートの現在位置。 */
    record GeometrySnapshot(Map<String, double[]> nodes, Map<String, List<double[]>> ports) {

        static GeometrySnapshot of(ElkNode root) {
            Map<String, double[]> nodes = new LinkedHashMap<>();
            Map<String, List<double[]>> ports = new LinkedHashMap<>();
            for (ElkNode node : root.getChildren()) {
                nodes.put(node.getIdentifier(), new double[] {node.getX(), node.getY(), node.getWidth(), node.getHeight()});
                List<double[]> portPositions = new ArrayList<>();
                for (ElkPort port : node.getPorts()) {
                    portPositions.add(new double[] {port.getX(), port.getY(), port.getWidth(), port.getHeight()});
                }
                ports.put(node.getIdentifier(), portPositions);
            }
            return new GeometrySnapshot(Collections.unmodifiableMap(nodes), Collections.unmodifiableMap(ports));
        }

        /** {@code other} と違う要素の説明。一致していれば空。ビット単位で比較し、{@code -0.0} の違いも検出する。 */
        Optional<Moved> differenceFrom(GeometrySnapshot other) {
            for (String id : nodes.keySet()) {
                double[] before = nodes.get(id);
                double[] after = other.nodes.get(id);
                if (after == null || !bitsEqual(before, after)) {
                    return Optional.of(new Moved(new NodeId(id),
                            "位置・寸法が変わった: " + describe(after) + " (配線前 " + describe(before) + ")"));
                }
                List<double[]> beforePorts = ports.get(id);
                List<double[]> afterPorts = other.ports.get(id);
                if (afterPorts == null || beforePorts.size() != afterPorts.size()) {
                    return Optional.of(new Moved(new NodeId(id), "ポート数が変わった"));
                }
                for (int i = 0; i < beforePorts.size(); i++) {
                    if (!bitsEqual(beforePorts.get(i), afterPorts.get(i))) {
                        return Optional.of(new Moved(new NodeId(id),
                                "ポート " + i + " の位置が変わった: " + describe(afterPorts.get(i))
                                        + " (配線前 " + describe(beforePorts.get(i)) + ")"));
                    }
                }
            }
            return Optional.empty();
        }

        private static boolean bitsEqual(double[] a, double[] b) {
            if (a.length != b.length) {
                return false;
            }
            for (int i = 0; i < a.length; i++) {
                if (Double.doubleToLongBits(a[i]) != Double.doubleToLongBits(b[i])) {
                    return false;
                }
            }
            return true;
        }

        private static String describe(double[] values) {
            if (values == null) {
                return "なし";
            }
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < values.length; i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(values[i]);
            }
            return sb.append(']').toString();
        }
    }

    /**
     * 変換結果のグラフ。
     *
     * @param root         ELK のルートノード。子として true の図形、通過可能なノードの接続点の仮想要素、VIA の仮想要素を
     *                     この順で持つ。false のノードの本体はない
     * @param edges        エッジIDと ELK のエッジの対応。配線対象の辺の順序を保つ
     * @param beforeLayout 配線前のノード・ポートの位置
     */
    record Mapped(ElkNode root, Map<EdgeId, ElkEdge> edges, GeometrySnapshot beforeLayout) {
    }

    /**
     * 配線後のエッジから読み取った経路。
     *
     * <p>server は全コネクタを 1 回ずつ出力するので、セクション 0 個 (欠落) も 2 個以上 (重複) も経路探索の失敗ではなく
     * アダプターかプロトコルの問題である。どちらもグラフ全体の失敗にする (ADR-0012 決定9、ADR-0013 決定2)。
     */
    sealed interface RouteRead permits RouteRead.Present, RouteRead.Missing, RouteRead.Duplicated {

        /** 経路が 1 つあった。 */
        record Present(Polyline route) implements RouteRead {
        }

        /** セクションがない (応答にエッジが欠落した状態)。 */
        record Missing() implements RouteRead {
        }

        /** セクションが 2 つ以上ある。 */
        record Duplicated(int sections) implements RouteRead {
        }
    }

    private ElkGraphMapper() {
    }

    /**
     * 探索の最小すき間 G (px)。要求余白に加算して探索用バッファにする。探索時に要求余白へ G を加えることで、
     * 経路が禁止領域の境界付近を通ったときの丸め誤差による誤検出を、検証に許容を置かずに抑制する
     * (ADR-0006 決定6。06 C-05、C-07)。G は探索用の調整値であり、返却経路の最低離隔距離として保証しない。
     */
    static final double SEARCH_GAP = 0.5;

    /**
     * 探索用バッファ B (px)。{@code shapeBufferDistance} に指定する。辺の端点になる (ポートを持つ) ノードのうち
     * {@link Node#obstacle()} が true のものの「余白 + G」の最大値。該当するノードがなければ G。
     * 常に正 (0 を指定すると server が異常終了することがある。06 A-12)。
     *
     * <p>バッファはグラフ全体に一律で (ELK 0.12.2 にはノード単位の余白を渡す手段がない。06 B-08)。
     * ポートを持つノードは事前拡張すると端点が余白込み矩形の辺へ動くので渡せず (06 A-08)、バッファで余白を
     * 一律に確保する。ポートを持たない true のノードは {@link #preExpansion} で事前拡張するので、バッファには含めない。
     * 離れた場所の図形の大きな余白をバッファに反映させると他の場所の通過を妨げるからである (06 B-06)。
     * false のノードの余白は数えない (ADR-0020 決定3)。仮想要素 (VIA の必須点、通過可能なノードの接続点) は余白 0 で、
     * 元の図形だけから計算する (ADR-0012 決定6)。
     *
     * @param nodes 元の図形。探索用バッファはここだけから計算する
     * @param edges このグラフで配線する辺。両端のノード ID が「ポートを持つノード」を決める
     */
    static double shapeBufferDistance(List<Node> nodes, List<RouteRequest> edges) {
        Set<NodeId> withPorts = portNodeIds(edges);
        double maxMargin = 0;
        for (Node node : nodes) {
            if (node.obstacle() && withPorts.contains(node.id())) {
                maxMargin = Math.max(maxMargin, node.margin());
            }
        }
        return maxMargin + SEARCH_GAP;
    }

    /**
     * ポートを持たない true のノードを libavoid に渡すときの事前拡張量 (px)。「余白 + G」がバッファ B を超える分だけ。
     * 余白がポートを持つ true のノードの最大余白以下なら 0 (バッファがその分を確保する)。
     */
    static double preExpansion(double margin, double buffer) {
        return Math.max(0, margin + SEARCH_GAP - buffer);
    }

    /**
     * true の図形を libavoid に渡す矩形。ポートを持つノードは本体、ポートを持たない true のノードは事前拡張した本体
     * (クラスの説明)。false のノードは探索用の矩形に登録しないので、このメソッドの対象ではない (余白はどこにも使わない)。
     */
    static Rect elkRect(Node node, boolean withPorts, double buffer) {
        if (!node.obstacle() || withPorts) {
            return node.body();
        }
        return node.body().expand(preExpansion(node.margin(), buffer));
    }

    /** このグラフの辺の両端が指すノード ID の集合 (ポートを持つノード)。 */
    private static Set<NodeId> portNodeIds(List<RouteRequest> edges) {
        Set<NodeId> ids = new HashSet<>();
        for (RouteRequest edge : edges) {
            ids.add(edge.source().nodeId());
            ids.add(edge.target().nodeId());
        }
        return ids;
    }

    /**
     * 要求の {@code edges} を ELK のグラフに変換する (VIA の仮想要素はない)。通過可能なノードの接続点の仮想要素は
     * ここで発行する (内部 ID は要求の図形 ID との衝突を避ける)。本番は {@link ViaPlan} が発行したものを
     * {@link #toElk(List, List, List, List, double)} に渡す。
     */
    static Mapped toElk(RoutingRequest request, List<RouteRequest> edges, double offset) {
        IdIssuer issuer = new IdIssuer();
        for (Node node : request.nodes()) {
            issuer.reserveShape(node.id().value());
        }
        return toElk(request.nodes(), EndpointDummy.issue(request.nodes(), edges, issuer), List.of(), edges, offset);
    }

    /**
     * 配線対象の辺を ELK のグラフに変換する。探索用バッファ ({@code shapeBufferDistance}) は
     * {@link #shapeBufferDistance} の値に明示する (既定値 4 には依存しない)。
     *
     * <p>子ノードは、元の図形のうち true のもの (入力順)、通過可能なノードの接続点の仮想要素、VIA の仮想要素、の順。
     * false のノードの本体は登録しない。ルートの大きさは true の図形と接続点の仮想要素を囲む大きさにする
     * (ELK は配線後にルートを広げ得るが、子は動かさない。VIA の仮想要素は必須点の位置に置かれ、図形の外に出ることが
     * あるが、従来どおり大きさには含めない)。
     *
     * @param nodes     元の図形。true のものだけノードにする。探索用バッファはここだけから計算する
     * @param endpoints 通過可能なノードの接続点の仮想要素。図形のあとにノードに変換する。余白 0、本体をそのまま渡す
     * @param dummies   VIA の仮想要素。接続点の仮想要素のあとにノードに変換する。余白 0、本体をそのまま渡す
     *                  ({@code Node} の検査を緩めて通すのではない。ADR-0012 決定6)
     * @param edges     配線する辺 (AUTO の辺と VIA の区間)。順序は保持
     * @param offset    座標系全体に加える平行移動量
     */
    static Mapped toElk(List<Node> nodes, List<EndpointDummy> endpoints, List<ViaDummy> dummies, List<RouteRequest> edges,
            double offset) {
        Objects.requireNonNull(nodes, "nodes");
        Objects.requireNonNull(endpoints, "endpoints");
        Objects.requireNonNull(dummies, "dummies");
        Objects.requireNonNull(edges, "edges");

        ElkNode root = ElkGraphUtil.createGraph();
        // 既定では ELK がポート座標を書き換える (0.0 → -0.0) のので、マイクロレイアウトを省く
        root.setProperty(LibavoidOptions.OMIT_NODE_MICRO_LAYOUT, true);
        root.setProperty(LibavoidOptions.EDGE_ROUTING, EdgeRouting.ORTHOGONAL);
        root.setProperty(CoreOptions.DEBUG_MODE, false);
        double buffer = shapeBufferDistance(nodes, edges);
        root.setProperty(LibavoidOptions.SHAPE_BUFFER_DISTANCE, buffer);

        // ポートの親はここから引く (辺の端点になる true のノード、または通過可能なノードの接続点の仮想要素)
        Set<NodeId> withPorts = portNodeIds(edges);
        Map<NodeId, ElkNode> nodesById = new LinkedHashMap<>();
        Map<Endpoint, ElkNode> endpointNodes = new LinkedHashMap<>();
        Set<String> identifiers = new HashSet<>();
        Bounds bounds = new Bounds();
        for (Node node : nodes) {
            if (!node.obstacle()) {
                // 通過可能なノードの本体は登録しない。辺の端は接続点の仮想要素 (endpoints) に接続する
                continue;
            }
            Rect rect = elkRect(node, withPorts.contains(node.id()), buffer);
            ElkNode elkNode = createNode(root, node.id().value(), rect, offset, identifiers);
            nodesById.put(node.id(), elkNode);
            bounds.extend(rect, offset);
        }
        for (EndpointDummy dummy : endpoints) {
            // 退化した線 (0×1 または 1×0) をそのまま渡す。ピンは接続点上に置くので端点は接続点に一致する
            Rect body = dummy.body();
            ElkNode node = createNode(root, dummy.id().value(), body, offset, identifiers);
            endpointNodes.put(dummy.endpoint(), node);
            bounds.extend(body, offset);
        }
        for (ViaDummy dummy : dummies) {
            // 退化した線 (0×1 または 1×0) をそのまま渡す。ピンは必須点上に置くので端点は必須点に一致する (09 V01)
            ElkNode node = createNode(root, dummy.id().value(), dummy.body(), offset, identifiers);
            nodesById.put(dummy.id(), node);
        }
        root.setDimensions(bounds.maxX, bounds.maxY);

        Map<Endpoint, ElkPort> ports = new LinkedHashMap<>();
        Map<EdgeId, ElkEdge> mappedEdges = new LinkedHashMap<>();
        for (RouteRequest edge : edges) {
            ElkPort source = portFor(edge.source(), offset, nodesById, endpointNodes, ports);
            ElkPort target = portFor(edge.target(), offset, nodesById, endpointNodes, ports);
            ElkEdge elkEdge = ElkGraphUtil.createSimpleEdge(source, target);
            elkEdge.setIdentifier(edge.edgeId().value());
            mappedEdges.put(edge.edgeId(), elkEdge);
        }
        return new Mapped(root, Collections.unmodifiableMap(mappedEdges), GeometrySnapshot.of(root));
    }

    /** ルートの大きさ (平行移動後)。子の右端・下端の最大値。 */
    private static final class Bounds {
        private double maxX = 0;
        private double maxY = 0;

        void extend(Rect rect, double offset) {
            maxX = Math.max(maxX, rect.right() + offset);
            maxY = Math.max(maxY, rect.bottom() + offset);
        }
    }

    private static ElkNode createNode(ElkNode root, String identifier, Rect rect, double offset, Set<String> identifiers) {
        ElkNode node = ElkGraphUtil.createNode(root);
        node.setIdentifier(identifier);
        node.setLocation(rect.x() + offset, rect.y() + offset);
        node.setDimensions(rect.width(), rect.height());
        if (!identifiers.add(identifier)) {
            throw new IllegalArgumentException("duplicate shape id: " + identifier);
        }
        return node;
    }

    /**
     * 接続点をポートにする。同じ接続点 (ノード ID・位置・向き) は 1 つのポートを共有する。
     * 通過可能なノードを指す接続点は、その接続点の仮想要素のピンになる (仮想要素にポートを 1 つ作り、共有する)。
     * それ以外は、接続点が属する true のノードの辺上にポートを置く。
     */
    private static ElkPort portFor(Endpoint endpoint, double offset, Map<NodeId, ElkNode> nodesById,
            Map<Endpoint, ElkNode> endpointNodes, Map<Endpoint, ElkPort> ports) {
        ElkPort existing = ports.get(endpoint);
        if (existing != null) {
            return existing;
        }
        ElkNode node = endpointNodes.containsKey(endpoint) ? endpointNodes.get(endpoint) : nodesById.get(endpoint.nodeId());
        if (node == null) {
            // 呼び出し側で EndpointValidator が検証済みであることを前提とする
            throw new IllegalArgumentException("node not found among the request's nodes: " + endpoint.nodeId().value());
        }
        ElkPort port = ElkGraphUtil.createPort(node);
        // ポートは親ノードの相対座標で渡す。平行移動後の絶対座標から、同じく平行移動されたノード位置を引く。
        port.setLocation(endpoint.position().x() + offset - node.getX(),
                endpoint.position().y() + offset - node.getY());
        port.setDimensions(0, 0);
        port.setProperty(CoreOptions.PORT_SIDE, toPortSide(endpoint.side()));
        ports.put(endpoint, port);
        return port;
    }

    private static org.eclipse.elk.core.options.PortSide toPortSide(Side side) {
        return switch (side) {
            case NORTH -> org.eclipse.elk.core.options.PortSide.NORTH;
            case EAST -> org.eclipse.elk.core.options.PortSide.EAST;
            case SOUTH -> org.eclipse.elk.core.options.PortSide.SOUTH;
            case WEST -> org.eclipse.elk.core.options.PortSide.WEST;
        };
    }

    /**
     * 配線後のエッジから経路を読み取る。最初のセクションの始点・折れ点・終点を並べ、平行移動を戻す。
     * セクションがなければ {@link RouteRead.Missing}、2 つ以上あれば {@link RouteRead.Duplicated}
     * (ADR-0012 決定9)。
     *
     * @throws IllegalArgumentException 座標が有限でない場合
     */
    static RouteRead readRoute(ElkEdge edge, double offset) {
        List<ElkEdgeSection> sections = edge.getSections();
        if (sections.isEmpty()) {
            return new RouteRead.Missing();
        }
        if (sections.size() >= 2) {
            return new RouteRead.Duplicated(sections.size());
        }
        ElkEdgeSection section = sections.get(0);
        List<Point> points = new ArrayList<>(section.getBendPoints().size() + 2);
        points.add(new Point(section.getStartX() - offset, section.getStartY() - offset));
        section.getBendPoints().forEach(bp -> points.add(new Point(bp.getX() - offset, bp.getY() - offset)));
        points.add(new Point(section.getEndX() - offset, section.getEndY() - offset));
        return new RouteRead.Present(new Polyline(points));
    }
}
