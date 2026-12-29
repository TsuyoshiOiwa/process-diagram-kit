package io.github.tsuyoshioiwa.pdk.validation;

import io.github.tsuyoshioiwa.pdk.geometry.Intersections;
import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.Obstacle;
import io.github.tsuyoshioiwa.pdk.routing.RouteConstraints;
import io.github.tsuyoshioiwa.pdk.routing.RoutingShape;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 固定経路 (配線方式 FIXED) の配線前検査 (ADR-0009)。配置と接続点が確定したあと、AUTO の配線を始める前に、
 * 利用者が指定した固定経路が成立するか、利用者の指定同士に矛盾がないかを検査する。
 *
 * <p>斜線と任意の角度の折れを許容する。禁止領域への侵入は利用者が確認できる警告として報告し、描画を続ける。
 * いずれの場合も経路を補正・削除・再配線しない。ELK を起動しない。{@code routing.libavoid} に依存しない。
 *
 * <h2>判定と重大度</h2>
 * <table>
 *   <tr><th>条件</th><th>重大度</th><th>コード</th></tr>
 *   <tr><td>接続先のノード ID が図形の一覧にない</td><td>ERROR</td><td>{@code FIXED_END_UNRESOLVED}</td></tr>
 *   <tr><td>接続先が接続点を持てない要素 (ラベル・見出し) を指す</td><td>ERROR</td><td>{@code FIXED_END_NOT_CONNECTABLE}</td></tr>
 *   <tr><td>接続点が指定辺 (本体矩形) の外にある</td><td>ERROR</td><td>{@code FIXED_END_OFF_EDGE}</td></tr>
 *   <tr><td>固定経路の始点・終点が確定した接続点に一致しない</td><td>ERROR</td><td>{@code FIXED_ROUTE_ENDPOINT_MISMATCH}</td></tr>
 *   <tr><td>全区間の長さが 0 (有効な区間がない)</td><td>ERROR</td><td>{@code FIXED_ROUTE_NO_SEGMENT}</td></tr>
 *   <tr><td>明示した接続方向と経路の最初 (最後) の変位が矛盾する</td><td>ERROR</td><td>{@code FIXED_DIRECTION_MISMATCH}</td></tr>
 *   <tr><td>ノード本体・ラベル・見出し・各余白の内部を通る</td><td>WARNING</td><td>{@code FIXED_FORBIDDEN_AREA_INTRUSION}</td></tr>
 *   <tr><td>禁止領域の境界に触れるだけ、境界上を進むだけ</td><td> (なし)</td><td></td></tr>
 * </table>
 *
 * <p>警告だけの辺は描画可能とする。診断リストが空かどうかで描画可否を決めず、ERROR がある辺だけを
 * {@link Result#drawable()} から除く。ERROR があっても他の検査は続け、独立した ERROR と WARNING を両方返す。
 * 図全体の出力可否はここでは決めない。
 *
 * <h2>経路の成立条件</h2>
 * <ul>
 *   <li>Node だけに接続できる。指定辺の判定は {@link Endpoint#isOnEdge(Rect)} (本体矩形、許容 {@link Endpoint#TOLERANCE})。
 *       AUTO と同じ規則である。</li>
 *   <li>始点・終点と接続点の一致は {@link Endpoint#matches} (許容 {@link Endpoint#TOLERANCE})。座標を置き換えない。
 *       ELK 応答用の端点補正 (routing.libavoid.RouteValidator.snapEndpoints) は FIXED に適用しない。</li>
 *   <li>始点から順に、終点からは逆順に、最初の長さ 0 でない区間を探す。なければ有効区間なしの ERROR を返し、
 *       向きも侵入も判定しない (派生診断を作らない)。長さ 0 は両端の座標の完全一致で判定する。</li>
 *   <li>{@link Polyline#isOrthogonal()} は合否判定に使わない。AUTO の主軸による方向判定も斜線には使わない。</li>
 * </ul>
 *
 * <h2>明示方向の判定</h2>
 * 各端点から経路の内側に向かって次の異なる点までの変位を使う (座標系は右が正の X、下が正の Y)。
 * 終点側では「終点の一つ前の有効な点 − 終点」とする。指定辺の外側へ進む成分があれば傾きの大きさを問わない。
 * 辺に沿う移動や内向きの移動は明示方向と矛盾する (ERROR)。方向が未指定の端には報告しない。
 *
 * <table>
 *   <tr><th>明示方向</th><th>許容条件</th></tr>
 *   <tr><td>EAST</td><td>dx &gt; 0</td></tr>
 *   <tr><td>WEST</td><td>dx &lt; 0</td></tr>
 *   <tr><td>NORTH</td><td>dy &lt; 0</td></tr>
 *   <tr><td>SOUTH</td><td>dy &gt; 0</td></tr>
 * </table>
 *
 * <h2>禁止領域への侵入</h2>
 * 禁止領域は {@link RoutingShape#forbidden()} (本体 + 余白) で、図ごとに {@link RouteConstraints#forbiddenAreas}
 * で一度計算し、全辺で再利用する。ラベル横断と余白侵入は同じ警告として扱う。
 * <ul>
 *   <li>第三者の図形は、全区間について禁止領域の内部との交差を検査する ({@link Intersections#crossesInterior})。
 *       斜線の両端が矩形の外でも途中で横断するケースを含める。境界・角への接触だけは除外する。</li>
 *   <li>自分の接続ノードでは、本体内部への侵入は必ず検出する。接続点から {@link Endpoint#side()} の外向きへ
 *       直進して禁止領域を抜けるまでの連続区間だけを許容し、斜めでも警告しない。退出前の折れ、退出後の再侵入は
 *       警告。</li>
 *   <li>直進の連続性は、最初の有効区間の変位と次の区間の変位が同一直線上の同方向であることで判定する
 *       (外積の大きさが {@link #COLLINEARITY_TOLERANCE} × |a| × |b| 以下、かつ内積が正)。同じ方角の範囲内でも
 *       傾きが変われば折れ、同一直線上でも逆行すれば折り返しとみなす。長さ 0 の区間と同一直線上の同方向の
 *       中間点は折れとみなさない。</li>
 *   <li>区間の先端が禁止領域の内部になければ (境界上か外)、そこで抜けたとみなす。斜めに別の辺から抜ける経路も
 *       成立した退出として扱う。</li>
 *   <li>接続元と接続先が同じノード (自己ループ) なら、抜けたとみなせた走査の直進区間だけを許容する
 *       (ADR-0008 決定2 と同じ)。異なるノードの余白が重なる直接接続には到達を要求しない (ADR-0006 決定8)。</li>
 *   <li>同じ辺・同じ図形への複数回の侵入、本体と余白への同時侵入、出口規則との重複は 1 つの警告にまとめる。
 *       図形 ID は図形の入力順、重複なし。</li>
 * </ul>
 *
 * <p>AUTO の {@link RouteConstraints#check} の違反を一括で WARNING に変換しない。あれは直交を前提に成分の大きい
 * 軸で向きを決めるので、斜線を誤検出する。必要な判定 (禁止領域の計算、内部交差、有効区間の走査、辺上の判定、
 * 接続点との一致) だけを共有し、向きと出口の走査はここに置き、重大度はここで決める。
 */
public final class FixedRouteValidator {

    /**
     * 2 つの変位が同一直線上とみなす許容。外積の大きさを |a| × |b| で割った値 (sin θ に等しい) の上限。
     * 1e-9 は約 1e-9 rad で、倍精度の丸め誤差 (座標 100 程度で 1e-14 程度のずれ) より十分大きく、
     * 目視できる折れ (0.01 rad 程度) より十分小さい。
     */
    public static final double COLLINEARITY_TOLERANCE = 1e-9;

    /** 区間を一切許容しないことを表す空の集合。 */
    private static final BitSet EMPTY = new BitSet();

    private FixedRouteValidator() {
    }

    /**
     * 固定経路を検査する。入力の辺の順に 1 本ずつ検査し、ERROR がある辺もそこで止めずに検査を続ける。
     *
     * @param request 図 ID、図形の一覧、入力順の固定経路
     * @return 描画可能な辺 (ERROR がない辺。入力順、元の {@link FixedEdge} のインスタンス) と全診断
     * @throws NullPointerException {@code request} が null の場合
     */
    public static Result validate(Request request) {
        Objects.requireNonNull(request, "request");
        // 検証用の禁止領域は図ごとに 1 回だけ計算し、全辺で使い回す
        List<RouteConstraints.ForbiddenArea> areas = RouteConstraints.forbiddenAreas(request.shapes());
        Map<NodeId, Node> nodesById = new LinkedHashMap<>();
        Map<NodeId, Rect> forbiddenByNodeId = new LinkedHashMap<>();
        for (RouteConstraints.ForbiddenArea area : areas) {
            if (area.shape() instanceof Node node) {
                nodesById.put(node.id(), node);
                forbiddenByNodeId.put(node.id(), area.forbidden());
            }
        }

        List<FixedEdge> drawable = new ArrayList<>();
        List<Diagnostic> diagnostics = new ArrayList<>();
        for (FixedEdge edge : request.edges()) {
            List<Diagnostic> found = check(request.diagramId(), edge, request.shapes(), nodesById,
                    forbiddenByNodeId, areas);
            diagnostics.addAll(found);
            if (found.stream().noneMatch(Diagnostic::isError)) {
                drawable.add(edge);
            }
        }
        return new Result(request.diagramId(), drawable, diagnostics);
    }

    /**
     * 固定経路の検査の入力。
     *
     * @param diagramId 図の ID。空白でない
     * @param shapes    図形の一覧。接続できる {@link Node} と接続できない {@link Obstacle}。入力順を保つ。
     *                  診断の図形 ID はこの順で並ぶ。種類をまたいで ID は一意
     * @param edges     入力順の固定経路。エッジ ID は一意
     */
    public record Request(String diagramId, List<? extends RoutingShape> shapes, List<FixedEdge> edges) {

        public Request {
            diagramId = requireNonBlank(diagramId, "diagramId");
            shapes = immutableCopy(shapes, "shapes");
            edges = immutableCopy(edges, "edges");

            Set<String> shapeIds = new HashSet<>();
            for (RoutingShape shape : shapes) {
                if (!shapeIds.add(shape.diagnosticId())) {
                    throw new IllegalArgumentException("duplicate shape id: " + shape.diagnosticId());
                }
            }
            Set<EdgeId> edgeIds = new HashSet<>();
            for (FixedEdge edge : edges) {
                if (!edgeIds.add(edge.edgeId())) {
                    throw new IllegalArgumentException("duplicate edge id in edges: " + edge.edgeId().value());
                }
            }
        }
    }

    /**
     * 固定経路の検査の結果。呼び出し側は {@link #drawable()} の経路をそのまま描画処理へ渡し、{@link #diagnostics()}
     * を表示する。警告だけの辺は描画対象に残る。
     *
     * @param diagramId   図の ID
     * @param drawable    ERROR がない辺。入力順。{@code Request.edges()} と同じインスタンスなので、点数・順序・座標は
     *                    入力と完全に一致する
     * @param diagnostics 全診断。辺の入力順、その中で検査の順 (接続先の解決、辺上の判定、始点・終点の一致、有効な区間、
     *                    明示方向、禁止領域への侵入)
     */
    public record Result(String diagramId, List<FixedEdge> drawable, List<Diagnostic> diagnostics) {

        public Result {
            diagramId = requireNonBlank(diagramId, "diagramId");
            drawable = immutableCopy(drawable, "drawable");
            diagnostics = immutableCopy(diagnostics, "diagnostics");
            Set<EdgeId> drawableIds = new HashSet<>();
            for (FixedEdge edge : drawable) {
                if (!drawableIds.add(edge.edgeId())) {
                    throw new IllegalArgumentException("duplicate edge id in drawable: " + edge.edgeId().value());
                }
            }
            for (Diagnostic diagnostic : diagnostics) {
                if (!diagramId.equals(diagnostic.diagramId())) {
                    throw new IllegalArgumentException(
                            "diagnostic for diagram " + diagnostic.diagramId() + " in result for " + diagramId);
                }
            }
        }

        /** ERROR がある辺の ID。入力順。これらの辺は正常な描画対象に含めない。 */
        public List<EdgeId> rejected() {
            Set<EdgeId> ok = new HashSet<>();
            for (FixedEdge edge : drawable) {
                ok.add(edge.edgeId());
            }
            List<EdgeId> rejected = new ArrayList<>();
            for (Diagnostic diagnostic : diagnostics) {
                if (diagnostic.isError() && !ok.contains(diagnostic.edgeId())
                        && !rejected.contains(diagnostic.edgeId())) {
                    rejected.add(diagnostic.edgeId());
                }
            }
            return List.copyOf(rejected);
        }

        /** 図全体に ERROR があるか。図の出力可否は呼び出し側が決める。 */
        public boolean hasErrors() {
            return diagnostics.stream().anyMatch(Diagnostic::isError);
        }

        /** 指定した辺の診断だけを返す。 */
        public List<Diagnostic> diagnosticsFor(EdgeId edgeId) {
            Objects.requireNonNull(edgeId, "edgeId");
            return diagnostics.stream().filter(d -> d.edgeId().equals(edgeId)).toList();
        }
    }

    // ---- 辺 1 本の検査 ----

    private static List<Diagnostic> check(String diagramId, FixedEdge edge, List<? extends RoutingShape> shapes,
            Map<NodeId, Node> nodesById, Map<NodeId, Rect> forbiddenByNodeId,
            List<RouteConstraints.ForbiddenArea> areas) {
        List<Diagnostic> found = new ArrayList<>();
        Polyline route = edge.route();
        // 線分は経路ごとに 1 回だけ作り、全図形で使い回す
        List<Segment> segments = route.segments();

        // 1. 接続先の解決。Node だけに接続できる
        Node sourceNode = resolve(diagramId, edge, EdgeEnd.SOURCE, nodesById, shapes, found);
        Node targetNode = resolve(diagramId, edge, EdgeEnd.TARGET, nodesById, shapes, found);
        // 2. 指定辺上。解決できた端だけ判定する (本体矩形)
        if (sourceNode != null && !edge.source().endpoint().isOnEdge(sourceNode.body())) {
            found.add(offEdge(diagramId, edge, EdgeEnd.SOURCE, sourceNode));
        }
        if (targetNode != null && !edge.target().endpoint().isOnEdge(targetNode.body())) {
            found.add(offEdge(diagramId, edge, EdgeEnd.TARGET, targetNode));
        }
        // 3. 始点・終点の一致。補正はしない
        if (!edge.source().endpoint().matches(route.start())) {
            found.add(mismatch(diagramId, edge, EdgeEnd.SOURCE, route.start()));
        }
        if (!edge.target().endpoint().matches(route.end())) {
            found.add(mismatch(diagramId, edge, EdgeEnd.TARGET, route.end()));
        }
        // 4. 有効な区間。始点から順に、終点からは逆順に、最初の長さ 0 でない区間を探す
        Optional<Segment> first = firstEffective(segments, true);
        Optional<Segment> last = firstEffective(segments, false);
        if (first.isEmpty() || last.isEmpty()) {
            // 向きも侵入も判定しない (架空の向きや侵入 ID を作らない)
            found.add(new Diagnostic(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, Severity.ERROR, diagramId,
                    edge.edgeId(), Optional.empty(), List.of(),
                    "辺 " + edge.edgeId().value() + " の固定経路に長さ 0 でない区間がない"));
            return found;
        }
        // 5. 明示方向。未指定の端には報告しない
        edge.source().explicitDirection().ifPresent(side -> {
            Point from = first.get().from();
            Point to = first.get().to();
            double dx = to.x() - from.x();
            double dy = to.y() - from.y();
            if (!outward(side, dx, dy)) {
                found.add(direction(diagramId, edge, EdgeEnd.SOURCE, side, dx, dy));
            }
        });
        edge.target().explicitDirection().ifPresent(side -> {
            // 終点の一つ前の有効な点 − 終点
            Point from = last.get().from();
            Point to = last.get().to();
            double dx = from.x() - to.x();
            double dy = from.y() - to.y();
            if (!outward(side, dx, dy)) {
                found.add(direction(diagramId, edge, EdgeEnd.TARGET, side, dx, dy));
            }
        });
        // 6. 禁止領域への侵入 (警告)
        List<String> crossed = crossedIds(edge, segments, areas, sourceNode, targetNode, forbiddenByNodeId);
        if (!crossed.isEmpty()) {
            found.add(new Diagnostic(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, Severity.WARNING, diagramId,
                    edge.edgeId(), Optional.empty(), crossed,
                    "辺 " + edge.edgeId().value() + " が禁止領域 " + String.join("、", crossed)
                            + " を通過しています。指定経路を維持します。"));
        }
        return found;
    }

    /** 接続点をノードに解決する。解決できなければ接続できない要素か、どこにもない ID かを理由で区別して null。 */
    private static Node resolve(String diagramId, FixedEdge edge, EdgeEnd end, Map<NodeId, Node> nodesById,
            List<? extends RoutingShape> shapes, List<Diagnostic> found) {
        Endpoint endpoint = end == EdgeEnd.SOURCE ? edge.source().endpoint() : edge.target().endpoint();
        NodeId nodeId = endpoint.nodeId();
        Node node = nodesById.get(nodeId);
        if (node != null) {
            return node;
        }
        String label = end == EdgeEnd.SOURCE ? "接続元" : "接続先";
        boolean notConnectable = shapes.stream()
                .anyMatch(s -> s instanceof Obstacle && s.diagnosticId().equals(nodeId.value()));
        if (notConnectable) {
            found.add(new Diagnostic(DiagnosticCode.FIXED_END_NOT_CONNECTABLE, Severity.ERROR, diagramId,
                    edge.edgeId(), Optional.of(end), List.of(nodeId.value()),
                    "辺 " + edge.edgeId().value() + " の" + label + "の要素 " + nodeId.value()
                            + " は接続点を持てない要素 (接続できない禁止領域) を指している"));
        } else {
            found.add(new Diagnostic(DiagnosticCode.FIXED_END_UNRESOLVED, Severity.ERROR, diagramId,
                    edge.edgeId(), Optional.of(end), List.of(nodeId.value()),
                    "辺 " + edge.edgeId().value() + " の" + label + "のノード " + nodeId.value()
                            + " が接続可能な図形にない"));
        }
        return null;
    }

    private static Diagnostic offEdge(String diagramId, FixedEdge edge, EdgeEnd end, Node node) {
        Endpoint endpoint = end == EdgeEnd.SOURCE ? edge.source().endpoint() : edge.target().endpoint();
        String label = end == EdgeEnd.SOURCE ? "接続元" : "接続先";
        Point p = endpoint.position();
        return new Diagnostic(DiagnosticCode.FIXED_END_OFF_EDGE, Severity.ERROR, diagramId, edge.edgeId(),
                Optional.of(end), List.of(node.id().value()),
                "辺 " + edge.edgeId().value() + " の" + label + "の接続点 (" + p.x() + ", " + p.y() + ") がノード "
                        + node.id().value() + " " + node.body() + " の " + endpoint.side() + " 辺上にない");
    }

    private static Diagnostic mismatch(String diagramId, FixedEdge edge, EdgeEnd end, Point actual) {
        Endpoint endpoint = end == EdgeEnd.SOURCE ? edge.source().endpoint() : edge.target().endpoint();
        String label = end == EdgeEnd.SOURCE ? "始点" : "終点";
        String of = end == EdgeEnd.SOURCE ? "接続元" : "接続先";
        Point expected = endpoint.position();
        return new Diagnostic(DiagnosticCode.FIXED_ROUTE_ENDPOINT_MISMATCH, Severity.ERROR, diagramId,
                edge.edgeId(), Optional.of(end), List.of(),
                "辺 " + edge.edgeId().value() + " の" + label + " (" + actual.x() + ", " + actual.y() + ") が"
                        + of + "の接続点 (" + expected.x() + ", " + expected.y() + ") に一致しない");
    }

    private static Diagnostic direction(String diagramId, FixedEdge edge, EdgeEnd end, Side side,
            double dx, double dy) {
        String label = end == EdgeEnd.SOURCE ? "接続元" : "接続先";
        String how = end == EdgeEnd.SOURCE ? "始点から" : "終点へ";
        return new Diagnostic(DiagnosticCode.FIXED_DIRECTION_MISMATCH, Severity.ERROR, diagramId, edge.edgeId(),
                Optional.of(end), List.of(), "辺 " + edge.edgeId().value() + " の" + label + "は " + side
                        + " へ出るよう明示されているが、経路は" + how + " (" + dx + ", " + dy + ") へ進み "
                        + condition(side) + " を満たさない");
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

    // ---- 有効な区間と向き ----

    /**
     * 順方向 ({@code forward}) は最初の、逆方向は最後の、長さ 0 でない区間。なければ空
     * (全区間が長さ 0。呼び出し側は有効区間なしの ERROR として扱う)。
     */
    private static Optional<Segment> firstEffective(List<Segment> segments, boolean forward) {
        for (int step = 0; step < segments.size(); step++) {
            Segment segment = segments.get(forward ? step : segments.size() - 1 - step);
            if (!segment.isDegenerate()) {
                return Optional.of(segment);
            }
        }
        return Optional.empty();
    }

    /** 変位 {@code (dx, dy)} に {@code side} の外向きの成分があるか。傾きの大きさは問わない。 */
    static boolean outward(Side side, double dx, double dy) {
        return switch (side) {
            case EAST -> dx > 0;
            case WEST -> dx < 0;
            case NORTH -> dy < 0;
            case SOUTH -> dy > 0;
        };
    }

    /**
     * 変位 {@code b} が変位 {@code a} と同一直線上の同方向か。外積の大きさが {@link #COLLINEARITY_TOLERANCE} ×
     * |a| × |b| 以下で、内積が正ならそうとみなす。同じ方角でも傾きが変われば偽、同一直線上でも逆行すれば偽。
     * 両方とも長さ 0 でない変位にだけ使う。
     */
    static boolean sameDirection(double ax, double ay, double bx, double by) {
        double cross = ax * by - ay * bx;
        double dot = ax * bx + ay * by;
        return dot > 0 && Math.abs(cross) <= COLLINEARITY_TOLERANCE * Math.hypot(ax, ay) * Math.hypot(bx, by);
    }

    // ---- 禁止領域への侵入 ----

    /**
     * 経路が禁止領域の内部を通った図形の ID。図形の入力順で各 1 回。自分の接続ノードの禁止領域だけ出口規則で
     * 許容された区間を除き、本体は常に検査する。他の図形は常に検査する。
     */
    private static List<String> crossedIds(FixedEdge edge, List<Segment> segments,
            List<RouteConstraints.ForbiddenArea> areas, Node sourceNode, Node targetNode,
            Map<NodeId, Rect> forbiddenByNodeId) {
        // 出口規則の走査。接続元は先頭から、接続先は末尾から逆向きに読む
        ExitScan fromSource = exitScan(segments, edge.source().endpoint().side(),
                sourceNode == null ? null : forbiddenByNodeId.get(sourceNode.id()), true);
        ExitScan fromTarget = exitScan(segments, edge.target().endpoint().side(),
                targetNode == null ? null : forbiddenByNodeId.get(targetNode.id()), false);

        List<String> crossed = new ArrayList<>();
        for (RouteConstraints.ForbiddenArea area : areas) {
            BitSet allowed = ownAreaAllows(area, sourceNode, targetNode, fromSource, fromTarget);
            // 自分の接続ノードの本体の内部は許容なしで常に禁止する
            boolean inside = allowed == null
                    ? crossesAnySegment(segments, area.forbidden(), EMPTY)
                    : crossesAnySegment(segments, area.forbidden(), allowed)
                            || crossesAnySegment(segments, area.shape().body(), EMPTY);
            if (inside) {
                crossed.add(area.diagnosticId());
            }
        }
        return crossed;
    }

    /**
     * 出口規則の走査。接続元 ({@code forward}) なら先頭から、接続先なら末尾から逆向きに読む。最初の長さ 0 でない
     * 区間が {@code outward} の外向きの成分を持てば、そこから最初の区間と同一直線上の同方向へ進む連続した区間を
     * 許容する (斜めでもよい)。区間の先端が禁止領域 {@code forbidden} の内部になければ抜けたとみなして
     * ({@link ExitScan#reached()}) 止まる。折れる・逆行するか、点列の端に達んで止まれば未到達。
     * 長さ 0 の区間は読み飛ばす (許容する)。最初の区間が外向きでなければ何も許容しない。
     * {@code forbidden} が null (接続先が解決できない) なら何も許容しない。
     */
    private static ExitScan exitScan(List<Segment> segments, Side outward, Rect forbidden, boolean forward) {
        BitSet allowed = new BitSet(segments.size());
        BitSet straight = new BitSet(segments.size());
        if (forbidden == null) {
            return new ExitScan(allowed, straight, false);
        }
        double refX = 0;
        double refY = 0;
        for (int step = 0; step < segments.size(); step++) {
            int index = forward ? step : segments.size() - 1 - step;
            Segment segment = segments.get(index);
            // 逆向きに読むときは、区間の終点を始点として進む
            Point from = forward ? segment.from() : segment.to();
            Point to = forward ? segment.to() : segment.from();
            if (segment.isDegenerate()) {
                allowed.set(index);
                continue;
            }
            double dx = to.x() - from.x();
            double dy = to.y() - from.y();
            if (straight.isEmpty()) {
                // 最初の有効な区間。外向きの成分がなければ何も許容しない
                if (!outward(outward, dx, dy)) {
                    break;
                }
                refX = dx;
                refY = dy;
            } else if (!sameDirection(refX, refY, dx, dy)) {
                // 折れ・逆行。この区間からは許容しない
                break;
            }
            straight.set(index);
            allowed.set(index);
            if (!strictlyInside(to, forbidden)) {
                return new ExitScan(allowed, straight, true);
            }
        }
        return new ExitScan(allowed, straight, false);
    }

    /**
     * 出口規則の走査結果。
     *
     * @param allowed  走査で許容した全区間 ({@code straight} と長さ 0 の区間)
     * @param straight 許容した区間のうち、接続点から指定方向へ直進した長さ 0 でない区間
     * @param reached  直進の先端が禁止領域の境界に達したか (内部になくなったか)。折れる・逆行するか、点列の端に
     *                 達んで止まれば false
     */
    private record ExitScan(BitSet allowed, BitSet straight, boolean reached) {
    }

    /**
     * {@code area} の図形が辺の接続元または接続先のノードなら、出口規則で許容された区間。そうでなければ null
     * (許容なし)。
     *
     * <p>接続元と接続先が異なるノードなら、それぞれの走査の許容をそのまま使う (異なるノードの直接接続に境界への
     * 到達は要求しない。ADR-0006 決定8)。同じノード (自己ループ) なら、抜けたとみなせた走査だけを許容する。
     * 未到達の走査の直進区間は検査に戻す (ADR-0008 決定2)。長さ 0 の区間は走査の成否に関係なく許容したままにする。
     */
    private static BitSet ownAreaAllows(RouteConstraints.ForbiddenArea area, Node sourceNode, Node targetNode,
            ExitScan fromSource, ExitScan fromTarget) {
        if (!(area.shape() instanceof Node node)) {
            return null;
        }
        boolean source = sourceNode != null && sourceNode.id().equals(node.id());
        boolean target = targetNode != null && targetNode.id().equals(node.id());
        if (!source && !target) {
            return null;
        }
        BitSet allowed = new BitSet();
        if (source) {
            allowed.or(fromSource.allowed());
        }
        if (target) {
            allowed.or(fromTarget.allowed());
        }
        if (source && target) {
            if (!fromSource.reached()) {
                allowed.andNot(fromSource.straight());
            }
            if (!fromTarget.reached()) {
                allowed.andNot(fromTarget.straight());
            }
        }
        return allowed;
    }

    /** 点が矩形の内部 (境界を含まない) にあるか。 */
    private static boolean strictlyInside(Point point, Rect rect) {
        return point.x() > rect.x() && point.x() < rect.right()
                && point.y() > rect.y() && point.y() < rect.bottom();
    }

    /** {@code segments} のうち許容されていないものの少なくとも 1 つが矩形の内部を通るか。 */
    private static boolean crossesAnySegment(List<Segment> segments, Rect forbidden, BitSet allowed) {
        for (int i = 0; i < segments.size(); i++) {
            if (!allowed.get(i) && Intersections.crossesInterior(segments.get(i), forbidden)) {
                return true;
            }
        }
        return false;
    }

    // ---- 共通の構築時検査 ----

    private static String requireNonBlank(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }

    private static <T> List<T> immutableCopy(List<? extends T> list, String name) {
        Objects.requireNonNull(list, name);
        for (T element : list) {
            Objects.requireNonNull(element, name + " must not contain null");
        }
        return List.copyOf(list);
    }
}
