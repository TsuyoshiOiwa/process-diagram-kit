package io.github.tsuyoshioiwa.pdk.validation;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.Obstacle;
import io.github.tsuyoshioiwa.pdk.routing.RoutingShape;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 固定経路の端ごとの検査 (パッケージ私有、ADR-0010)。接続先の解決、指定辺上の判定、始点・終点の一致、
 * 明示方向の矛盾を担当する。余白からの退出と禁止領域への侵入は {@link FixedIntrusionChecker}。
 * 診断は呼び出し側のリストに検査の順で追加し、点列は変更しない。ELK を起動せず、{@code routing.libavoid} に
 * 依存しない。
 *
 * <h2>角の接続点と明示方向</h2>
 * 角の接続点は隣接する 2 つの辺のどちらにも属す ({@link Endpoint#isOnEdge(Rect)} は指定された {@code side} を
 * 優先する)。利用者が明示した方向を優先するが、明示方向で元の配置の不整合を隠さない。そこで解決済みの辺は常に
 * 必須とし、明示方向が解決済みの辺と違うときは明示方向の辺も必須とする。同じノード ID・同じ位置で明示方向を
 * 持つ {@link Endpoint} を作って {@code isOnEdge} で検査する (元の {@link Endpoint} は書き換えない)。
 * 両方の辺に属すれば {@link FixedEnd#effectiveSide()} (明示方向) を採用し、必要な辺に属さなければ
 * {@code FIXED_END_OFF_EDGE} を 1 件返す。同じ原因から方向の不一致を重ねて報告しない。
 *
 * <h2>明示方向の矛盾</h2>
 * 明示した端だけ、最初 (最後) の有効区間が指定辺の外側へ向かうかを検査する。始点は順方向、終点は逆方向
 * (「終点から直前の点へ」) に読む。EAST は dx &gt; 0、WEST は dx &lt; 0、NORTH は dy &lt; 0、SOUTH は dy &gt; 0。
 * 傾きの大きさは問わない。未指定の端には報告しない。解決できない端には辺上の判定をしないが、明示方向と経路の
 * 矛盾は独立に判定できるので報告する。
 */
final class FixedEndChecker {

    private FixedEndChecker() {
    }

    /**
     * 端 1 つの解決結果。
     *
     * @param end      どちらの端か
     * @param fixedEnd 辺の端の接続情報。明示方向と {@link FixedEnd#effectiveSide()} をここから読む
     * @param node     解決できた {@link Node}。できなければ null
     * @param offEdge  接続点が必要な辺の少なくとも 1 つに属さなかった ({@code FIXED_END_OFF_EDGE} を返した)
     */
    record EndState(EdgeEnd end, FixedEnd fixedEnd, Node node, boolean offEdge) {

        static EndState unresolved(EdgeEnd end, FixedEnd fixedEnd) {
            return new EndState(end, fixedEnd, null, false);
        }

        /** 接続先が解決できたか。できなければ余白からの退出の許容もない。 */
        boolean resolved() {
            return node != null;
        }
    }

    /**
     * 接続先を解決し、指定辺上にあることを確認する。検査の順は「接続先の解決」→「辺上の判定」。
     *
     * <ol>
     *   <li>{@code nodesById} になければ、図形の一覧に同じ ID の {@link Obstacle} があるかで
     *       {@code FIXED_END_NOT_CONNECTABLE} と {@code FIXED_END_UNRESOLVED} を分ける。辺上の判定はしない。</li>
     *   <li>解決済みの辺 ({@link Endpoint#side()}) で {@link Endpoint#isOnEdge(Rect)} (本体矩形)。明示方向が
     *       解決済みの辺と違えば、明示方向の {@link Endpoint} でも検査する。</li>
     *   <li>不成立の辺があれば {@code FIXED_END_OFF_EDGE} を 1 件返す。対象の端・ノード ID・座標・解決済みの辺・
     *       明示方向と不成立の辺を文言に含める。</li>
     * </ol>
     *
     * @param diagramId 図の ID
     * @param edge      検査中の辺
     * @param end       どちらの端か
     * @param shapes    図形の一覧 ({@link Obstacle} の判定に使う)
     * @param nodesById {@link Node} を ID で引ける表
     * @param found     診断を追加するリスト
     * @return 端の解決結果
     */
    static EndState resolveAndLocate(String diagramId, FixedEdge edge, EdgeEnd end,
            List<? extends RoutingShape> shapes, Map<NodeId, Node> nodesById, List<Diagnostic> found) {
        FixedEnd fixedEnd = end == EdgeEnd.SOURCE ? edge.source() : edge.target();
        Endpoint endpoint = fixedEnd.endpoint();
        NodeId nodeId = endpoint.nodeId();
        Node node = nodesById.get(nodeId);
        if (node == null) {
            boolean notConnectable = shapes.stream()
                    .anyMatch(s -> s instanceof Obstacle && s.diagnosticId().equals(nodeId.value()));
            found.add(notConnectable
                    ? notConnectable(diagramId, edge.edgeId(), end, nodeId)
                    : unresolved(diagramId, edge.edgeId(), end, nodeId));
            return EndState.unresolved(end, fixedEnd);
        }
        // 解決済みの辺は必須。明示方向が違えば明示方向の辺も必須 (元の Endpoint は書き換えない)
        List<Side> failed = new ArrayList<>(2);
        if (!endpoint.isOnEdge(node.body())) {
            failed.add(endpoint.side());
        }
        Optional<Side> explicit = fixedEnd.explicitDirection();
        if (explicit.isPresent() && explicit.get() != endpoint.side()
                && !new Endpoint(nodeId, endpoint.position(), explicit.get()).isOnEdge(node.body())) {
            failed.add(explicit.get());
        }
        if (!failed.isEmpty()) {
            found.add(offEdge(diagramId, edge.edgeId(), end, endpoint, node, failed, explicit));
            return new EndState(end, fixedEnd, node, true);
        }
        return new EndState(end, fixedEnd, node, false);
    }

    /** 固定経路の始点・終点が確定した接続点に一致するか。補正はしない ({@link Endpoint#matches})。 */
    static void checkMatch(String diagramId, FixedEdge edge, EdgeEnd end, Point actual, List<Diagnostic> found) {
        Endpoint endpoint = end == EdgeEnd.SOURCE ? edge.source().endpoint() : edge.target().endpoint();
        if (endpoint.matches(actual)) {
            return;
        }
        String label = end == EdgeEnd.SOURCE ? "始点" : "終点";
        String of = end == EdgeEnd.SOURCE ? "接続元" : "接続先";
        Point expected = endpoint.position();
        found.add(Diagnostic.of(DiagnosticCode.FIXED_ROUTE_ENDPOINT_MISMATCH, diagramId, edge.edgeId(), Optional.of(end),
                List.of(), "辺 " + edge.edgeId().value() + " の" + label + " (" + actual.x() + ", " + actual.y() + ") が"
                        + of + "の接続点 (" + expected.x() + ", " + expected.y() + ") に一致しない"));
    }

    /**
     * 明示した端だけ、最初 (最後) の有効区間が明示方向の外側へ向かうかを検査する。
     * 指定辺が不成立の端 ({@link EndState#offEdge()}) には同じ原因として報告しない。未指定の端には報告しない。
     *
     * @param effective  始点から順方向の、または終点から逆方向の最初の長さ 0 でない区間
     */
    static void checkDirection(String diagramId, FixedEdge edge, EndState state, Segment effective,
            List<Diagnostic> found) {
        Optional<Side> explicit = state.fixedEnd().explicitDirection();
        if (explicit.isEmpty() || state.offEdge()) {
            return;
        }
        double dx;
        double dy;
        if (state.end() == EdgeEnd.SOURCE) {
            dx = effective.to().x() - effective.from().x();
            dy = effective.to().y() - effective.from().y();
        } else {
            // 終点から直前の点へ (表示する変位と同じ向き)
            dx = effective.from().x() - effective.to().x();
            dy = effective.from().y() - effective.to().y();
        }
        Side side = explicit.get();
        if (!FixedRouteValidator.outward(side, dx, dy)) {
            found.add(direction(diagramId, edge.edgeId(), state.end(), side, dx, dy));
        }
    }

    private static Diagnostic unresolved(String diagramId, EdgeId edgeId, EdgeEnd end, NodeId nodeId) {
        String label = end == EdgeEnd.SOURCE ? "接続元" : "接続先";
        return Diagnostic.of(DiagnosticCode.FIXED_END_UNRESOLVED, diagramId, edgeId, Optional.of(end),
                List.of(nodeId.value()), "辺 " + edgeId.value() + " の" + label + "のノード " + nodeId.value()
                        + " が接続可能な図形にない");
    }

    private static Diagnostic notConnectable(String diagramId, EdgeId edgeId, EdgeEnd end, NodeId nodeId) {
        String label = end == EdgeEnd.SOURCE ? "接続元" : "接続先";
        return Diagnostic.of(DiagnosticCode.FIXED_END_NOT_CONNECTABLE, diagramId, edgeId, Optional.of(end),
                List.of(nodeId.value()), "辺 " + edgeId.value() + " の" + label + "の要素 " + nodeId.value()
                        + " は接続点を持てない要素 (接続できない禁止領域) を指している");
    }

    /**
     * 接続点が必要な辺に属さない旨の診断。文言は「辺 F1 の接続元の接続点 (x, y) がノード A の EAST 辺上にない
     * (解決済みの辺 NORTH、明示方向 EAST)」。不成立の辺が 2 つなら「EAST、WEST 辺上」。
     */
    private static Diagnostic offEdge(String diagramId, EdgeId edgeId, EdgeEnd end, Endpoint endpoint, Node node,
            List<Side> failed, Optional<Side> explicit) {
        String label = end == EdgeEnd.SOURCE ? "接続元" : "接続先";
        Point p = endpoint.position();
        List<String> sides = failed.stream().map(Enum::name).toList();
        String direction = "解決済みの辺 " + endpoint.side() + "、"
                + (explicit.isPresent() ? "明示方向 " + explicit.get() : "明示なし");
        return Diagnostic.of(DiagnosticCode.FIXED_END_OFF_EDGE, diagramId, edgeId, Optional.of(end),
                List.of(node.id().value()), "辺 " + edgeId.value() + " の" + label + "の接続点 (" + p.x() + ", " + p.y()
                        + ") がノード " + node.id().value() + " の " + String.join("、", sides) + " 辺上にない ("
                        + direction + ")");
    }

    private static Diagnostic direction(String diagramId, EdgeId edgeId, EdgeEnd end, Side side, double dx, double dy) {
        String label = end == EdgeEnd.SOURCE ? "接続元" : "接続先";
        String how = end == EdgeEnd.SOURCE ? "始点から" : "終点から直前の点へ";
        return Diagnostic.of(DiagnosticCode.FIXED_DIRECTION_MISMATCH, diagramId, edgeId, Optional.of(end), List.of(),
                "辺 " + edgeId.value() + " の" + label + "は " + side + " へ出るよう明示されているが、経路は" + how
                        + " (" + dx + ", " + dy + ") へ進み " + condition(side) + " を満たさない");
    }

    /** 明示方向の許容条件の文言。 */
    private static String condition(Side side) {
        return switch (side) {
            case EAST -> "dx > 0";
            case WEST -> "dx < 0";
            case NORTH -> "dy < 0";
            case SOUTH -> "dy > 0";
        };
    }
}
