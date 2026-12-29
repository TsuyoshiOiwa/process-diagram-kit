package io.github.tsuyoshioiwa.pdk.validation;

import io.github.tsuyoshioiwa.pdk.geometry.Intersections;
import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.FixedRoute;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.Obstacle;
import io.github.tsuyoshioiwa.pdk.routing.RouteConstraints;
import io.github.tsuyoshioiwa.pdk.routing.RoutingShape;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import io.github.tsuyoshioiwa.pdk.validation.FixedRouteDiagnostic.Code;
import io.github.tsuyoshioiwa.pdk.validation.FixedRouteDiagnostic.End;
import io.github.tsuyoshioiwa.pdk.validation.FixedRouteValidationResult.EdgeValidation;

/**
 * FIXED の固定経路を、AUTO の配線を始める前に検査する。
 *
 * <p>斜線と直角以外の折れを許容し、点列を補正・削除・再配線しない。経路の成立条件と明示方向の矛盾は ERROR、
 * 禁止領域の内部への侵入は WARNING として、図 ID・辺 ID・安定した検査コード・重大度・原因を返す。
 * 禁止領域への侵入だけの辺は描画可能とし、ERROR がある辺は描画対象から除き、ほかの辺の検査は続ける。
 *
 * <p>禁止領域は {@link RoutingShape#forbidden()} (= 本体 + 余白) を要求について一度だけ計算し、全辺で使い回す。
 * 判定は {@link Intersections#crossesInterior} と {@link RouteConstraints#forbiddenAreas} /
 * {@link RouteConstraints#firstEffectiveSegment} を再利用し、{@code routing.libavoid} には依存しない。
 * ELK は起動しない。
 */
public final class FixedRouteValidator {

    /**
     * 接続点と辺、および経路の端点と確定した接続点を比較する許容誤差 (px)。既存の
     * {@code EndpointValidator.TOLERANCE} と同じ値。ただし ELK 応答用の端点補正は FIXED に適用せず、
     * 点列は変更しない (比較だけに使う)。
     */
    public static final double ENDPOINT_TOLERANCE = 1e-6;

    /** 斜線の向きの連続性で許容する、正規化した変位ベクトルの外積の誤差 (16 ulp)。 */
    private static final double CONTINUITY_ULP_FACTOR = 16.0;

    private FixedRouteValidator() {
    }

    /**
     * 固定経路を検査する。入力の固定経路順に結果を返す。
     *
     * @param request 図 ID、入力順の固定経路、辺 ID ごとの接続情報、図形一覧
     * @return 辺ごとの診断と描画対象の固定経路。警告だけの辺は描画可能
     * @throws NullPointerException {@code request} が null の場合
     */
    public static FixedRouteValidationResult validate(FixedRouteValidationRequest request) {
        java.util.Objects.requireNonNull(request, "request");
        List<RouteConstraints.ForbiddenArea> areas = RouteConstraints.forbiddenAreas(request.shapes());
        Map<NodeId, Node> nodesById = new LinkedHashMap<>();
        Map<NodeId, RouteConstraints.ForbiddenArea> areasByNodeId = new LinkedHashMap<>();
        Set<String> obstacleIds = new LinkedHashSet<>();
        for (RouteConstraints.ForbiddenArea area : areas) {
            if (area.shape() instanceof Node node) {
                nodesById.put(node.id(), node);
                areasByNodeId.put(node.id(), area);
            } else if (area.shape() instanceof Obstacle obstacle) {
                obstacleIds.add(obstacle.diagnosticId());
            }
        }

        List<EdgeValidation> results = new ArrayList<>();
        for (FixedRoute fixedRoute : request.fixedRoutes()) {
            FixedRouteConnection connection = request.connections().get(fixedRoute.edgeId());
            List<FixedRouteDiagnostic> diagnostics = validateOne(
                    request.diagramId(), fixedRoute, connection, nodesById, areasByNodeId, obstacleIds, areas);
            results.add(new EdgeValidation(fixedRoute, diagnostics));
        }
        return new FixedRouteValidationResult(request.diagramId(), results);
    }

    private static List<FixedRouteDiagnostic> validateOne(
            String diagramId,
            FixedRoute fixedRoute,
            FixedRouteConnection connection,
            Map<NodeId, Node> nodesById,
            Map<NodeId, RouteConstraints.ForbiddenArea> areasByNodeId,
            Set<String> obstacleIds,
            List<RouteConstraints.ForbiddenArea> areas) {
        EdgeId edgeId = fixedRoute.edgeId();
        Polyline route = fixedRoute.route();
        List<FixedRouteDiagnostic> diagnostics = new ArrayList<>();

        ConnectionCheck source = checkConnection(
                diagramId, edgeId, connection.source(), End.SOURCE, nodesById, obstacleIds, diagnostics);
        ConnectionCheck target = checkConnection(
                diagramId, edgeId, connection.target(), End.TARGET, nodesById, obstacleIds, diagnostics);

        checkEndpointMismatch(diagramId, edgeId, route, source.endpoint(), End.SOURCE, diagnostics);
        checkEndpointMismatch(diagramId, edgeId, route, target.endpoint(), End.TARGET, diagnostics);

        Optional<Segment> sourceSegment = RouteConstraints.firstEffectiveSegment(route, true);
        Optional<Segment> targetSegment = RouteConstraints.firstEffectiveSegment(route, false);
        if (sourceSegment.isEmpty()) {
            diagnostics.add(new FixedRouteDiagnostic(diagramId, edgeId, Code.NO_EFFECTIVE_SEGMENT,
                    Optional.empty(), List.of(), "固定経路に長さ 0 でない区間がない"));
            return List.copyOf(diagnostics);
        }

        checkDirection(diagramId, edgeId, source.endpoint(), sourceSegment.get(), End.SOURCE, diagnostics);
        checkDirection(diagramId, edgeId, target.endpoint(), targetSegment.get(), End.TARGET, diagnostics);

        checkIntrusions(diagramId, edgeId, route, source, target, areasByNodeId, areas, diagnostics);
        return List.copyOf(diagnostics);
    }

    private static ConnectionCheck checkConnection(
            String diagramId,
            EdgeId edgeId,
            FixedRouteEndpoint endpoint,
            End end,
            Map<NodeId, Node> nodesById,
            Set<String> obstacleIds,
            List<FixedRouteDiagnostic> diagnostics) {
        String endName = end == End.SOURCE ? "接続元" : "接続先";
        String nodeId = endpoint.nodeId().value();
        Node node = nodesById.get(endpoint.nodeId());
        if (node == null) {
            if (obstacleIds.contains(nodeId)) {
                diagnostics.add(new FixedRouteDiagnostic(diagramId, edgeId, Code.NON_CONNECTABLE_SHAPE,
                        Optional.of(end), List.of(nodeId),
                        endName + "の要素 " + nodeId + " は接続点を持てない要素 (接続できない禁止領域) を指している"));
            } else {
                diagnostics.add(new FixedRouteDiagnostic(diagramId, edgeId, Code.UNKNOWN_NODE,
                        Optional.of(end), List.of(nodeId), endName + "のノード " + nodeId + " が接続可能な図形にない"));
            }
            return new ConnectionCheck(endpoint, Optional.empty(), false);
        }
        if (!onSide(node.body(), endpoint.position(), endpoint.side())) {
            diagnostics.add(new FixedRouteDiagnostic(diagramId, edgeId, Code.ENDPOINT_NOT_ON_SIDE,
                    Optional.of(end), List.of(nodeId),
                    "接続点 " + point(endpoint.position()) + " がノード " + nodeId + " " + node.body()
                            + " の " + endpoint.side() + " 辺上にない"));
            return new ConnectionCheck(endpoint, Optional.of(node), false);
        }
        return new ConnectionCheck(endpoint, Optional.of(node), true);
    }

    private static void checkEndpointMismatch(
            String diagramId,
            EdgeId edgeId,
            Polyline route,
            FixedRouteEndpoint endpoint,
            End end,
            List<FixedRouteDiagnostic> diagnostics) {
        Point actual = end == End.SOURCE ? route.start() : route.end();
        if (samePoint(actual, endpoint.position())) {
            return;
        }
        String endName = end == End.SOURCE ? "始点" : "終点";
        String connectionName = end == End.SOURCE ? "接続元" : "接続先";
        diagnostics.add(new FixedRouteDiagnostic(diagramId, edgeId, Code.ENDPOINT_MISMATCH,
                Optional.of(end), List.of(endpoint.nodeId().value()),
                endName + " " + point(actual) + " が" + connectionName + " " + endpoint.nodeId().value()
                        + " の確定位置 " + point(endpoint.position()) + " に一致しない"));
    }

    private static void checkDirection(
            String diagramId,
            EdgeId edgeId,
            FixedRouteEndpoint endpoint,
            Segment segment,
            End end,
            List<FixedRouteDiagnostic> diagnostics) {
        if (endpoint.specifiedDirection().isEmpty()) {
            return;
        }
        Side expected = endpoint.specifiedDirection().get();
        double dx = segment.to().x() - segment.from().x();
        double dy = segment.to().y() - segment.from().y();
        if (outward(Vector.delta(dx, dy), expected)) {
            return;
        }
        String endName = end == End.SOURCE ? "接続元" : "接続先";
        diagnostics.add(new FixedRouteDiagnostic(diagramId, edgeId, Code.DIRECTION_CONFLICT,
                Optional.of(end), List.of(endpoint.nodeId().value()),
                endName + " " + endpoint.nodeId().value() + " の指定方向 " + expected
                        + " と経路の変位 (dx=" + dx + ", dy=" + dy + ") が矛盾する"));
    }

    private static void checkIntrusions(
            String diagramId,
            EdgeId edgeId,
            Polyline route,
            ConnectionCheck source,
            ConnectionCheck target,
            Map<NodeId, RouteConstraints.ForbiddenArea> areasByNodeId,
            List<RouteConstraints.ForbiddenArea> areas,
            List<FixedRouteDiagnostic> diagnostics) {
        List<Segment> segments = route.segments();
        ExitScan sourceScan = scanExit(source, segments, true, areasByNodeId);
        ExitScan targetScan = scanExit(target, segments, false, areasByNodeId);
        boolean sameNode = source.endpoint().nodeId().equals(target.endpoint().nodeId());

        List<String> crossed = new ArrayList<>();
        for (RouteConstraints.ForbiddenArea area : areas) {
            boolean own = false;
            BitSet allowed = new BitSet();
            if (area.shape() instanceof Node node) {
                boolean sourceOwn = source.valid() && node.id().equals(source.endpoint().nodeId());
                boolean targetOwn = target.valid() && node.id().equals(target.endpoint().nodeId());
                own = sourceOwn || targetOwn;
                if (sourceOwn) {
                    allowed.or(sourceScan.allowed());
                }
                if (targetOwn) {
                    allowed.or(targetScan.allowed());
                }
                if (sameNode) {
                    if (sourceOwn && !sourceScan.reached()) {
                        allowed.andNot(sourceScan.straight());
                    }
                    if (targetOwn && !targetScan.reached()) {
                        allowed.andNot(targetScan.straight());
                    }
                }
            }

            boolean inside;
            if (own) {
                inside = crossesAny(segments, area.forbidden(), allowed)
                        || crossesAny(segments, area.shape().body(), new BitSet());
            } else {
                inside = crossesAny(segments, area.forbidden(), new BitSet());
            }
            if (inside) {
                crossed.add(area.diagnosticId());
            }
        }
        if (!crossed.isEmpty()) {
            String ids = String.join("、", crossed);
            diagnostics.add(new FixedRouteDiagnostic(diagramId, edgeId, Code.FORBIDDEN_AREA_INTRUSION,
                    Optional.empty(), crossed, "禁止領域 " + ids + " を通過しています。指定経路を維持します。"));
        }
    }

    private static ExitScan scanExit(
            ConnectionCheck connection,
            List<Segment> segments,
            boolean forward,
            Map<NodeId, RouteConstraints.ForbiddenArea> areasByNodeId) {
        if (!connection.valid()) {
            return new ExitScan(new BitSet(), new BitSet(), false);
        }
        FixedRouteEndpoint endpoint = connection.endpoint();
        RouteConstraints.ForbiddenArea ownArea = areasByNodeId.get(endpoint.nodeId());
        if (ownArea == null) {
            return new ExitScan(new BitSet(), new BitSet(), false);
        }
        Side side = endpoint.effectiveSide();
        Rect forbidden = ownArea.forbidden();
        BitSet allowed = new BitSet();
        BitSet straight = new BitSet();
        Vector previous = null;
        for (int step = 0; step < segments.size(); step++) {
            int index = forward ? step : segments.size() - 1 - step;
            Segment segment = segments.get(index);
            if (segment.isDegenerate()) {
                // 長さ 0 の区間は折れとみなさず、走査の成否に関係なく許容する
                allowed.set(index);
                continue;
            }
            Point from = forward ? segment.from() : segment.to();
            Point to = forward ? segment.to() : segment.from();
            Vector current = Vector.of(from, to);
            if (!outward(current, side)) {
                break;
            }
            if (previous != null && !sameDirection(previous, current)) {
                break;
            }
            allowed.set(index);
            straight.set(index);
            previous = current;
            if (reachedBoundary(to, forbidden)) {
                return new ExitScan(allowed, straight, true);
            }
        }
        return new ExitScan(allowed, straight, false);
    }

    private static boolean outward(Vector vector, Side side) {
        return switch (side) {
            case EAST -> vector.dx() > 0;
            case WEST -> vector.dx() < 0;
            case NORTH -> vector.dy() < 0;
            case SOUTH -> vector.dy() > 0;
        };
    }

    /**
     * 2 つの変位ベクトルが同じ向きの同一直線上の移動か。長さ 0 の区間は呼び出し側で読み飛ばす。
     *
     * <p>外積は {@code Math.fma} で計算する。小数座標の減算で生じる誤差を吸収するため、各ベクトルの成分の
     * 誤差上限を端点座標の ulp から求め、外積の誤差上限 (4 項の伝播) と積の絶対値の和の 16 ulp の和を
     * 許容値にする。内積が正でなければ折り返しとして扱う。傾きが変われば外積が許容値を超え、同じ直線上でも
     * 逆行すれば内積が負になる。座標が 0 付近でも ulp は正の最小値なので、特別扱いしない。
     */
    private static boolean sameDirection(Vector first, Vector second) {
        if (first.dx() * second.dx() + first.dy() * second.dy() <= 0) {
            return false;
        }
        double product1 = first.dx() * second.dy();
        double product2 = first.dy() * second.dx();
        double cross = Math.fma(first.dx(), second.dy(), -product2);
        double propagated = first.errorX() * Math.abs(second.dy()) + Math.abs(first.dx()) * second.errorY()
                + first.errorY() * Math.abs(second.dx()) + Math.abs(first.dy()) * second.errorX();
        double productScale = Math.abs(product1) + Math.abs(product2);
        double tolerance = 4.0 * propagated + CONTINUITY_ULP_FACTOR * Math.ulp(productScale);
        return Math.abs(cross) <= tolerance;
    }

    private static boolean reachedBoundary(Point point, Rect forbidden) {
        return point.x() <= forbidden.x() || point.x() >= forbidden.right()
                || point.y() <= forbidden.y() || point.y() >= forbidden.bottom();
    }

    private static boolean crossesAny(List<Segment> segments, Rect rect, BitSet allowed) {
        for (int index = 0; index < segments.size(); index++) {
            if (!allowed.get(index) && Intersections.crossesInterior(segments.get(index), rect)) {
                return true;
            }
        }
        return false;
    }

    private static boolean onSide(Rect body, Point position, Side side) {
        return switch (side) {
            case NORTH -> Math.abs(position.y() - body.y()) <= ENDPOINT_TOLERANCE
                    && position.x() >= body.x() - ENDPOINT_TOLERANCE
                    && position.x() <= body.right() + ENDPOINT_TOLERANCE;
            case EAST -> Math.abs(position.x() - body.right()) <= ENDPOINT_TOLERANCE
                    && position.y() >= body.y() - ENDPOINT_TOLERANCE
                    && position.y() <= body.bottom() + ENDPOINT_TOLERANCE;
            case SOUTH -> Math.abs(position.y() - body.bottom()) <= ENDPOINT_TOLERANCE
                    && position.x() >= body.x() - ENDPOINT_TOLERANCE
                    && position.x() <= body.right() + ENDPOINT_TOLERANCE;
            case WEST -> Math.abs(position.x() - body.x()) <= ENDPOINT_TOLERANCE
                    && position.y() >= body.y() - ENDPOINT_TOLERANCE
                    && position.y() <= body.bottom() + ENDPOINT_TOLERANCE;
        };
    }

    private static boolean samePoint(Point actual, Point expected) {
        return Math.abs(actual.x() - expected.x()) <= ENDPOINT_TOLERANCE
                && Math.abs(actual.y() - expected.y()) <= ENDPOINT_TOLERANCE;
    }

    private static String point(Point point) {
        return "(" + point.x() + ", " + point.y() + ")";
    }

    private record ConnectionCheck(FixedRouteEndpoint endpoint, Optional<Node> node, boolean valid) {
    }

    private record ExitScan(BitSet allowed, BitSet straight, boolean reached) {
    }

    private record Vector(double dx, double dy, double errorX, double errorY) {

        static Vector of(Point from, Point to) {
            return new Vector(
                    to.x() - from.x(),
                    to.y() - from.y(),
                    Math.ulp(from.x()) + Math.ulp(to.x()),
                    Math.ulp(from.y()) + Math.ulp(to.y()));
        }

        static Vector delta(double dx, double dy) {
            return new Vector(dx, dy, 0, 0);
        }
    }
}
