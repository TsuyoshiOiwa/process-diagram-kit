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
 * ELK 固有の型はこのクラス内に閉じる (ADR-0001)。
 *
 * <p>変換の規則 (ELK 0.12.2 の実動作で確認)。
 * <ul>
 *   <li>{@link RoutingShape} ({@link Node}、{@link Obstacle}) は 1 つの {@code ElkNode} にする。クラスタは使わない。
 *       ポートを持てるのは {@link Node} だけである。</li>
 *   <li>{@link Node} は本体 {@code body()} を渡し、ポートは本体の辺上に置く。{@link Obstacle} は余白込みの
 *       禁止領域 {@code forbidden()} を渡す。探索用バッファ ({@code shapeBufferDistance}) は ELK の既定値のまま。</li>
 *   <li>{@code Endpoint} はノードに属する {@code ElkPort} にする。ポート座標は親ノードの相対座標に直し、
 *       {@code Side} は {@code PortSide} に変換する。同じ接続点を共有する辺は 1 つのポートを共有する。</li>
 *   <li>{@code RouteRequest} はポート間の {@code ElkEdge} にする。1 グラフを 1 回の {@code layout()} にまとめる。</li>
 *   <li>座標系全体を {@code offset} だけ平行移動する。ルートに親がないとき ELK は原点に幅 0 のダミーノードを
 *       4 つ書き、libavoid はその周囲 (バッファ込みで約 8×8px) を障害物として扱う。原点付近の配線が
 *       不自然に迂回するのを避けるため、内容を原点から十分離す。結果は平行移動について不変だった。</li>
 *   <li>ノードのマイクロレイアウト (ポート位置・寸法の再計算) は省略する。既定ではポート座標が
 *       書き換えられる (例: {@code 0.0 → -0.0}) ため。</li>
 * </ul>
 */
final class ElkGraphMapper {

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
        Optional<String> differenceFrom(GeometrySnapshot other) {
            for (String id : nodes.keySet()) {
                double[] before = nodes.get(id);
                double[] after = other.nodes.get(id);
                if (after == null || !bitsEqual(before, after)) {
                    return Optional.of("ノード " + id + " の位置・寸法が変わった: " + describe(after) + " (配線前 " + describe(before) + ")");
                }
                List<double[]> beforePorts = ports.get(id);
                List<double[]> afterPorts = other.ports.get(id);
                if (afterPorts == null || beforePorts.size() != afterPorts.size()) {
                    return Optional.of("ノード " + id + " のポート数が変わった");
                }
                for (int i = 0; i < beforePorts.size(); i++) {
                    if (!bitsEqual(beforePorts.get(i), afterPorts.get(i))) {
                        return Optional.of("ノード " + id + " のポート " + i + " の位置が変わった: "
                                + describe(afterPorts.get(i)) + " (配線前 " + describe(beforePorts.get(i)) + ")");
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
     * @param root            ELK のルートノード。子として各図形を持つ
     * @param edges           エッジIDと ELK のエッジの対応。配線対象の辺の順序を保つ
     * @param beforeLayout    配線前のノード・ポートの位置
     */
    record Mapped(ElkNode root, Map<EdgeId, ElkEdge> edges, GeometrySnapshot beforeLayout) {
    }

    private ElkGraphMapper() {
    }

    /**
     * 配線対象の辺だけを ELK のグラフに変換する。
     *
     * @param request 配線要求。{@code shapes()} をノードに変換する
     * @param edges   配線する辺 ({@code request.edges()} の部分列、ただし順序は保持)
     * @param offset  座標系全体に加える平行移動量
     */
    static Mapped toElk(RoutingRequest request, List<RouteRequest> edges, double offset) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(edges, "edges");

        ElkNode root = ElkGraphUtil.createGraph();
        root.setProperty(LibavoidOptions.OMIT_NODE_MICRO_LAYOUT, true);
        root.setProperty(LibavoidOptions.EDGE_ROUTING, EdgeRouting.ORTHOGONAL);
        root.setProperty(CoreOptions.DEBUG_MODE, false);

        // 接続点を持てる図形だけ。ポートの親はここから引くので、ラベルや見出しが接続先になることはない
        Map<NodeId, ElkNode> nodesById = new LinkedHashMap<>();
        Set<String> identifiers = new HashSet<>();
        double maxX = 0;
        double maxY = 0;
        for (RoutingShape shape : request.shapes()) {
            // 接続可ノードは本体を渡す (ポートは本体の辺上に置く。余白込みの矩形を渡すと端点がその辺へ動く)。
            // 禁止領域は余白込みの禁止領域を渡す。
            Rect rect = shape instanceof Node ? shape.body() : shape.forbidden();
            ElkNode node = ElkGraphUtil.createNode(root);
            node.setIdentifier(shape.diagnosticId());
            node.setLocation(rect.x() + offset, rect.y() + offset);
            node.setDimensions(rect.width(), rect.height());
            if (!identifiers.add(shape.diagnosticId())) {
                throw new IllegalArgumentException("duplicate shape id: " + shape.diagnosticId());
            }
            if (shape instanceof Node connectable) {
                nodesById.put(connectable.id(), node);
            }
            maxX = Math.max(maxX, rect.right() + offset);
            maxY = Math.max(maxY, rect.bottom() + offset);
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
     * セクションがなければ空 (応答にエッジが欠落した状態)。
     *
     * @throws IllegalArgumentException 座標が有限でない場合
     */
    static Optional<Polyline> readRoute(ElkEdge edge, double offset) {
        List<ElkEdgeSection> sections = edge.getSections();
        if (sections.isEmpty()) {
            return Optional.empty();
        }
        ElkEdgeSection section = sections.get(0);
        List<Point> points = new ArrayList<>(section.getBendPoints().size() + 2);
        points.add(new Point(section.getStartX() - offset, section.getStartY() - offset));
        section.getBendPoints().forEach(bp -> points.add(new Point(bp.getX() - offset, bp.getY() - offset)));
        points.add(new Point(section.getEndX() - offset, section.getEndY() - offset));
        return Optional.of(new Polyline(points));
    }
}
