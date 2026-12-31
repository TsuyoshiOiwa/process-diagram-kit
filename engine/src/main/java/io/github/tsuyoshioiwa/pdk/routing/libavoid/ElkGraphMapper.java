package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.Obstacle;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingShape;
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
 * ELK 固有の型はこのクラス内に閉じる (ADR-0001)。変換の規則 (図形は 1 つの {@code ElkNode} でポートを持てるのは
 * {@link Node} と VIA の仮想要素だけ、余白は探索用バッファで表す、座標系全体を平行移動する、マイクロレイアウトは省く) と、
 * ELK 0.12.2 の実動作で確認した事項は {@code docs/design/engine/routing/libavoid.md}「ELK のグラフへの変換」
 * 「探索用バッファ」にまとめている。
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
     * @param root         ELK のルートノード。子として各図形と仮想要素を持つ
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
     * 探索用バッファ B (px)。{@code shapeBufferDistance} に指定する。接続可ノードの「余白 + G」の最大値。
     * 接続可ノードがなければ G。常に正 (0 を指定すると server が異常終了することがある。06 A-12)。
     *
     * <p>バッファはグラフ全体に一律で (ELK 0.12.2 にはノード単位の余白を渡す手段がない。06 B-08)。
     * 接続可ノードは事前拡張すると端点が余白込み矩形の辺へ動くので渡せず (06 A-08)、全ノード分の余白を
     * バッファで一律に確保する。離れた場所の禁止領域の大きな余白をバッファに反映させると他の場所の通過を
     * 妨げるので、禁止領域は {@link #preExpansion} で事前拡張してバッファには含めない (06 B-06)。
     * VIA の仮想要素は余白 0 で、元の図形だけから計算する (ADR-0012 決定6)。
     */
    static double shapeBufferDistance(List<? extends RoutingShape> shapes) {
        double maxMargin = 0;
        for (RoutingShape shape : shapes) {
            if (shape instanceof Node node) {
                maxMargin = Math.max(maxMargin, node.margin());
            }
        }
        return maxMargin + SEARCH_GAP;
    }

    /**
     * 接続できない禁止領域を libavoid に渡すときの事前拡張量 (px)。「余白 + G」がバッファ B を超える分だけ。
     * 余白が接続可ノードの最大余白以下なら 0 (バッファがその分を確保する)。
     */
    static double preExpansion(double margin, double buffer) {
        return Math.max(0, margin + SEARCH_GAP - buffer);
    }

    /** 図形を libavoid に渡す矩形。接続可ノードは本体、禁止領域は事前拡張した本体 (クラスの説明)。 */
    static Rect elkRect(RoutingShape shape, double buffer) {
        return switch (shape) {
            case Node node -> node.body();
            case Obstacle obstacle -> obstacle.body().expand(preExpansion(obstacle.margin(), buffer));
        };
    }

    /** 仮想要素のないグラフ (AUTO だけ)。{@link #toElk(List, List, List, double)} に仮想要素なしで渡す。 */
    static Mapped toElk(RoutingRequest request, List<RouteRequest> edges, double offset) {
        return toElk(request.shapes(), List.of(), edges, offset);
    }

    /**
     * 配線対象の辺を ELK のグラフに変換する。探索用バッファ ({@code shapeBufferDistance}) は
     * {@link #shapeBufferDistance} の値に明示する (既定値 4 には依存しない)。
     *
     * @param shapes  元の図形。ノードに変換する。探索用バッファはここだけから計算する
     * @param dummies VIA の仮想要素。図形のあとにノードに変換する。余白 0、本体をそのまま渡す
     *                ({@code Node} の検査を緩めて通すのではない。ADR-0012 決定6)
     * @param edges   配線する辺 (AUTO の辺と VIA の区間)。順序は保持
     * @param offset  座標系全体に加える平行移動量
     */
    static Mapped toElk(List<? extends RoutingShape> shapes, List<ViaDummy> dummies, List<RouteRequest> edges,
            double offset) {
        Objects.requireNonNull(shapes, "shapes");
        Objects.requireNonNull(dummies, "dummies");
        Objects.requireNonNull(edges, "edges");

        ElkNode root = ElkGraphUtil.createGraph();
        // 既定では ELK がポート座標を書き換える (0.0 → -0.0) のので、マイクロレイアウトを省く
        root.setProperty(LibavoidOptions.OMIT_NODE_MICRO_LAYOUT, true);
        root.setProperty(LibavoidOptions.EDGE_ROUTING, EdgeRouting.ORTHOGONAL);
        root.setProperty(CoreOptions.DEBUG_MODE, false);
        double buffer = shapeBufferDistance(shapes);
        root.setProperty(LibavoidOptions.SHAPE_BUFFER_DISTANCE, buffer);

        // ポートを持てる図形 (元の Node と仮想要素)。ポートの親はここから引く
        Map<NodeId, ElkNode> nodesById = new LinkedHashMap<>();
        Set<String> identifiers = new HashSet<>();
        double maxX = 0;
        double maxY = 0;
        for (RoutingShape shape : shapes) {
            Rect rect = elkRect(shape, buffer);
            ElkNode node = createNode(root, shape.diagnosticId(), rect, offset, identifiers);
            if (shape instanceof Node connectable) {
                nodesById.put(connectable.id(), node);
            }
            maxX = Math.max(maxX, rect.right() + offset);
            maxY = Math.max(maxY, rect.bottom() + offset);
        }
        for (ViaDummy dummy : dummies) {
            // 退化した線 (0×1 または 1×0) をそのまま渡す。ピンは必須点上に置くので端点は必須点に一致する (09 V01)
            ElkNode node = createNode(root, dummy.id().value(), dummy.body(), offset, identifiers);
            nodesById.put(dummy.id(), node);
        }
        root.setDimensions(maxX, maxY);

        Map<Endpoint, ElkPort> ports = new LinkedHashMap<>();
        Map<EdgeId, ElkEdge> mappedEdges = new LinkedHashMap<>();
        for (RouteRequest edge : edges) {
            ElkPort source = portFor(edge.source(), offset, nodesById, ports);
            ElkPort target = portFor(edge.target(), offset, nodesById, ports);
            ElkEdge elkEdge = ElkGraphUtil.createSimpleEdge(source, target);
            elkEdge.setIdentifier(edge.edgeId().value());
            mappedEdges.put(edge.edgeId(), elkEdge);
        }
        return new Mapped(root, Collections.unmodifiableMap(mappedEdges), GeometrySnapshot.of(root));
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

    private static ElkPort portFor(Endpoint endpoint, double offset, Map<NodeId, ElkNode> nodesById,
            Map<Endpoint, ElkPort> ports) {
        ElkPort existing = ports.get(endpoint);
        if (existing != null) {
            return existing;
        }
        ElkNode node = nodesById.get(endpoint.nodeId());
        if (node == null) {
            // 呼び出し側で EndpointValidator が検証済みであることを前提とする
            throw new IllegalArgumentException("node not found among connectable shapes: " + endpoint.nodeId().value());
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
