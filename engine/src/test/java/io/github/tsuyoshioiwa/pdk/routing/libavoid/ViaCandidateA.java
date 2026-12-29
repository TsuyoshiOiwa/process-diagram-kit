package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.RouteConstraints;
import io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingShape;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaOrderChecker.HitKind;
import org.eclipse.elk.alg.libavoid.options.LibavoidOptions;
import org.eclipse.elk.graph.ElkEdge;
import org.eclipse.elk.graph.ElkNode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 候補 A の試作 (計画 09-2)。必須通過点に仮想要素 (ダミーノード) を置き、元の辺を通過点ごとの区間に分けて、
 * 他の AUTO と同じグラフで現行ルーター ({@link LibavoidEdgeRouter}) に渡す。返却された区間を元の順で連結し、
 * 仮想要素を除く元の図形と元の両端で再検証する。
 *
 * <p>試験用。本番の {@code RouteRequest}・配線 API・依存版・プロセス管理は変えない。既存の座標の平行移動、
 * ポート位置の固定、要求ごとの新規プロセス、探索用バッファの計算は {@link LibavoidEdgeRouter} と
 * {@link ElkGraphMapper} のままである。
 *
 * <p>仮想要素の ID は {@code __via__{辺 ID}#{通過点番号}}、区間の ID は {@code {辺 ID}#{区間番号}}。
 * 利用者の ID と衝突したら処理を始めず {@link Status#ID_COLLISION} を返す。
 *
 * <p>区間の連結では、前の区間の終点と次の区間の始点が完全に一致したときだけ重複をまとめる。離れた区間を線で
 * 補完しない。一致しなければ {@link Status#JOINT_MISMATCH} にしてずれ (生の値) を返す。
 */
final class ViaCandidateA {

    private ViaCandidateA() {
    }

    /** 仮想要素の本体の寸法。中心を必須点に置く。 */
    record DummyShape(String label, double width, double height) {
        static final DummyShape POINT = new DummyShape("0x0", 0, 0);
        static final DummyShape VERTICAL_LINE = new DummyShape("0x1", 0, 1);
        static final DummyShape HORIZONTAL_LINE = new DummyShape("1x0", 1, 0);
        static final DummyShape TINY = new DummyShape("0.01x0.01", 0.01, 0.01);
        static final DummyShape UNIT = new DummyShape("1x1", 1, 1);
    }

    /** 必須点での到着側 (前の区間の終点) と出発側 (次の区間の始点) のポートの辺。 */
    record PortSides(Side arrival, Side departure) {
        static final PortSides THROUGH_EW = new PortSides(Side.WEST, Side.EAST);
        static final PortSides THROUGH_NS = new PortSides(Side.SOUTH, Side.NORTH);
    }

    enum Mode {
        /** すべての区間と他の AUTO を 1 つのグラフ (1 回の route、1 プロセス) で配線する。本命。 */
        GRAPH,
        /** 区間を 1 つずつ別の要求 (別プロセス) で配線する。失敗原因を切り分ける比較対象に限る (計画 09-3)。 */
        INDEPENDENT
    }

    record Options(DummyShape dummy, double dummyMargin, Mode mode) {
        static Options graph(DummyShape dummy) {
            return new Options(dummy, 0, Mode.GRAPH);
        }

        static Options independent(DummyShape dummy) {
            return new Options(dummy, 0, Mode.INDEPENDENT);
        }
    }

    record ViaSpec(ViaEdge edge, List<PortSides> sides) {
        ViaSpec {
            Objects.requireNonNull(edge, "edge");
            sides = List.copyOf(sides);
            if (sides.size() != edge.viaPoints().size()) {
                throw new IllegalArgumentException("sides must have one entry per via point: " + sides.size()
                        + " vs " + edge.viaPoints().size());
            }
        }
    }

    enum Status {
        OK, ID_COLLISION, INPUT_CONTRADICTION, MISSING_RAW, NON_FINITE, EMPTY_SEGMENT, ENDPOINT_MISMATCH, JOINT_MISMATCH,
        NON_ORTHOGONAL, REVERIFY_FAILED, VIA_ORDER_FAILED
    }

    record Outcome(Status status, String detail) {
        static final Outcome OK = new Outcome(Status.OK, "");
    }

    /** 元の辺の区間。{@code index} は 0 から。{@code endsAtVia} は終点が何番目の必須点か (最後の区間は −1)。 */
    record Segment(int index, EdgeId segmentId, RouteRequest request, int endsAtVia) {
    }

    record SegmentOutcome(Segment segment, RouteResult routerResult, Polyline raw, String rawProblem,
            Polyline snapped, double rawStartDeviation, double rawEndDeviation) {

        boolean rawAvailable() {
            return raw != null;
        }

        /** 現行ルーターがこの区間をエッジ単位で拒否した理由。受理していれば空。 */
        Optional<String> routerRejection() {
            if (routerResult instanceof RouteResult.Failed failed) {
                return Optional.of(failed.kind() + ": " + failed.reason());
            }
            return Optional.empty();
        }
    }

    /**
     * 必須点での接合の記録。
     *
     * @param rawEndDeviation   前の区間の生の終点と必須点の距離
     * @param rawStartDeviation 次の区間の生の始点と必須点の距離
     * @param rawJointGap       前の区間の生の終点と次の区間の生の始点の距離
     * @param exactRawJoint     生の値で接合点が完全に一致したか
     * @param hitKind           連結後の経路上で必須点が頂点か線分途中か未通過か
     * @param hitArc            連結後の経路の始点からの道のり
     */
    record JointReport(int viaIndex, Point via, double rawEndDeviation, double rawStartDeviation, double rawJointGap,
            boolean exactRawJoint, HitKind hitKind, double hitArc) {
    }

    record EdgeReport(ViaSpec spec, List<SegmentOutcome> segments, Outcome outcome, Polyline joined,
            RouteConstraints.Violations reverify, ViaOrderChecker.Verdict order, Polyline rawMerged,
            ViaOrderChecker.Verdict orderOnRaw, List<JointReport> joints, double length) {

        boolean ok() {
            return outcome.status() == Status.OK;
        }
    }

    record RunResult(Options options, List<? extends RoutingShape> originalShapes, List<ViaSpec> viaSpecs,
            List<RouteRequest> autoEdges, List<EdgeReport> viaEdges, List<RouteResult> autoResults,
            RoutingResult graphResult, int processStarts, double buffer, long nanos, List<String> notes) {

        /** 元の図形だけから計算した探索用バッファ。仮想要素が B を変えたかの比較用。 */
        double bufferOfOriginalShapes() {
            return ElkGraphMapper.shapeBufferDistance(originalShapes);
        }

        List<EdgeReport> okEdges() {
            return viaEdges.stream().filter(EdgeReport::ok).toList();
        }

        List<EdgeReport> failedEdges() {
            return viaEdges.stream().filter(e -> !e.ok()).toList();
        }
    }

    /** ELK の呼び出しを数え、渡されたグラフを取っておく。配線は本物のプロセスで行う。 */
    private static final class Recorder implements ElkLayoutInvoker {
        private final List<ElkNode> roots = new ArrayList<>();

        @Override
        public void layout(ElkNode root) {
            roots.add(root);
            ElkLayoutInvoker.DEFAULT.layout(root);
        }
    }

    /**
     * 候補 A を実行する。
     *
     * @param originalShapes 元の図形 (仮想要素を含まない)。再検証と B の比較に使う
     * @param viaSpecs       VIA の辺と、必須点ごとのポート方向
     * @param autoEdges      同じグラフで配線する他の AUTO の辺
     * @param options        仮想要素の形状・余白・モード
     * @param timeout        プロセス期限
     */
    static RunResult run(List<? extends RoutingShape> originalShapes, List<ViaSpec> viaSpecs,
            List<RouteRequest> autoEdges, Options options, Duration timeout) {
        Objects.requireNonNull(originalShapes, "originalShapes");
        Objects.requireNonNull(viaSpecs, "viaSpecs");
        Objects.requireNonNull(autoEdges, "autoEdges");
        Objects.requireNonNull(options, "options");
        List<String> notes = new ArrayList<>();

        // 1. 仮想要素と区間を作る。ID の衝突は処理の前に拒否する
        Set<String> userIds = new HashSet<>();
        for (RoutingShape shape : originalShapes) {
            userIds.add(shape.diagnosticId());
        }
        for (RouteRequest auto : autoEdges) {
            userIds.add(auto.edgeId().value());
        }
        for (ViaSpec spec : viaSpecs) {
            userIds.add(spec.edge().edgeId().value());
        }
        List<Node> dummies = new ArrayList<>();
        Map<EdgeId, List<Segment>> segmentsByEdge = new LinkedHashMap<>();
        List<String> collisions = new ArrayList<>();
        Set<String> generated = new HashSet<>();
        for (ViaSpec spec : viaSpecs) {
            ViaEdge edge = spec.edge();
            String prefix = edge.edgeId().value();
            List<Segment> segments = new ArrayList<>();
            for (int i = 0; i < edge.viaPoints().size(); i++) {
                String dummyId = "__via__" + prefix + "#" + i;
                Point via = edge.viaPoints().get(i);
                if (userIds.contains(dummyId) || !generated.add("node:" + dummyId)) {
                    collisions.add("仮想要素 ID " + dummyId);
                }
                dummies.add(new Node(new NodeId(dummyId), body(options.dummy(), via), options.dummyMargin()));
            }
            for (int k = 0; k <= edge.viaPoints().size(); k++) {
                EdgeId segmentId = new EdgeId(prefix + "#" + k);
                if (userIds.contains(segmentId.value()) || !generated.add("edge:" + segmentId.value())) {
                    collisions.add("区間 ID " + segmentId.value());
                }
                Endpoint from = k == 0 ? edge.source() : departurePort(edge, k - 1, spec, options.dummy());
                Endpoint to = k == edge.viaPoints().size() ? edge.target() : arrivalPort(edge, k, spec, options.dummy());
                segments.add(new Segment(k, segmentId, new RouteRequest(segmentId, from, to), k == edge.viaPoints().size() ? -1 : k));
            }
            segmentsByEdge.put(edge.edgeId(), List.copyOf(segments));
        }
        if (!collisions.isEmpty()) {
            List<EdgeReport> reports = new ArrayList<>();
            for (ViaSpec spec : viaSpecs) {
                reports.add(new EdgeReport(spec, List.of(), new Outcome(Status.ID_COLLISION, String.join(", ", collisions)),
                        null, null, null, null, null, List.of(), 0));
            }
            return new RunResult(options, originalShapes, viaSpecs, autoEdges, reports, List.of(), null, 0,
                    ElkGraphMapper.shapeBufferDistance(originalShapes), 0, notes);
        }

        List<RoutingShape> shapes = new ArrayList<>(originalShapes);
        shapes.addAll(dummies);

        // 2. 配線する。GRAPH は 1 回、INDEPENDENT は辺ごとに 1 回 (要求ごとに新規プロセス)
        List<RouteRequest> allSegments = viaSpecs.stream().flatMap(s -> segmentsByEdge.get(s.edge().edgeId()).stream())
                .map(Segment::request).toList();
        Recorder recorder = new Recorder();
        LibavoidEdgeRouter router = new LibavoidEdgeRouter(recorder, timeout);
        long start = System.nanoTime();
        RoutingResult graphResult = null;
        Map<EdgeId, RouteResult> results = new LinkedHashMap<>();
        if (options.mode() == Mode.GRAPH) {
            List<RouteRequest> edges = new ArrayList<>(autoEdges);
            edges.addAll(allSegments);
            graphResult = router.route(new RoutingRequest(shapes, edges, List.of()));
            if (graphResult instanceof RoutingResult.Completed completed) {
                for (RouteResult result : completed.results()) {
                    results.put(result.edgeId(), result);
                }
            } else {
                notes.add("グラフ全体の失敗: " + graphResult);
            }
        } else {
            List<RouteRequest> edges = new ArrayList<>(autoEdges);
            edges.addAll(allSegments);
            for (RouteRequest edge : edges) {
                RoutingResult each = router.route(new RoutingRequest(shapes, List.of(edge), List.of()));
                if (each instanceof RoutingResult.Completed completed && completed.results().size() == 1) {
                    results.put(edge.edgeId(), completed.results().get(0));
                } else {
                    notes.add(edge.edgeId() + " の単独配線が完了しなかった: " + each);
                }
            }
        }
        long nanos = System.nanoTime() - start;
        double buffer = recorder.roots.isEmpty() ? Double.NaN
                : recorder.roots.get(0).getProperty(LibavoidOptions.SHAPE_BUFFER_DISTANCE);

        // 3. 生の経路 (端点補正の前) を ELK のグラフから読む。補正が何を隠すかを記録するため
        Map<String, RawRoute> raws = readRawRoutes(recorder);

        // 4. 辺ごとに連結・再検証・通過順の判定
        List<RouteConstraints.ForbiddenArea> areas = RouteConstraints.forbiddenAreas(originalShapes);
        List<EdgeReport> reports = new ArrayList<>();
        for (ViaSpec spec : viaSpecs) {
            reports.add(joinAndVerify(spec, segmentsByEdge.get(spec.edge().edgeId()), results, raws, areas));
        }
        List<RouteResult> autoResults = new ArrayList<>();
        for (RouteRequest auto : autoEdges) {
            RouteResult result = results.get(auto.edgeId());
            autoResults.add(result != null ? result
                    : new RouteResult.Failed(auto.edgeId(), RouteFailureKind.UNSATISFIABLE_CONSTRAINT, "結果なし"));
        }
        return new RunResult(options, originalShapes, viaSpecs, autoEdges, reports, List.copyOf(autoResults),
                graphResult, recorder.roots.size(), buffer, nanos, List.copyOf(notes));
    }

    /** ELK のグラフから読んだ生の経路。セクションがなければ空。座標が有限でなければ問題。 */
    private record RawRoute(Polyline route, String problem) {
        static final RawRoute MISSING = new RawRoute(null, "セクションがない");
    }

    private static Map<String, RawRoute> readRawRoutes(Recorder recorder) {
        Map<String, RawRoute> raws = new LinkedHashMap<>();
        for (ElkNode root : recorder.roots) {
            for (ElkEdge edge : root.getContainedEdges()) {
                String id = edge.getIdentifier();
                if (raws.containsKey(id)) {
                    continue; // INDEPENDENT モードで同じ ID が複数のグラフに現れることはないが、最初のものを使う
                }
                if (edge.getSections().isEmpty()) {
                    raws.put(id, RawRoute.MISSING);
                    continue;
                }
                try {
                    raws.put(id, new RawRoute(ElkGraphMapper.readRoute(edge, LibavoidEdgeRouter.COORDINATE_OFFSET).orElse(null), null));
                } catch (IllegalArgumentException nonFinite) {
                    raws.put(id, new RawRoute(null, "有限でない座標: " + nonFinite.getMessage()));
                }
            }
        }
        return raws;
    }

    private static EdgeReport joinAndVerify(ViaSpec spec, List<Segment> segments, Map<EdgeId, RouteResult> results,
            Map<String, RawRoute> raws, List<RouteConstraints.ForbiddenArea> areas) {
        ViaEdge edge = spec.edge();
        List<SegmentOutcome> outcomes = new ArrayList<>();
        Outcome failure = null;
        for (Segment segment : segments) {
            RouteResult routerResult = results.get(segment.segmentId());
            RawRoute rawRoute = raws.get(segment.segmentId().value());
            if (rawRoute == null || rawRoute.route() == null) {
                outcomes.add(new SegmentOutcome(segment, routerResult, null, rawRoute == null ? "応答に区間がない" : rawRoute.problem(),
                        null, Double.NaN, Double.NaN));
                if (failure == null) {
                    boolean nonFinite = rawRoute != null && rawRoute.problem() != null && rawRoute.problem().contains("有限でない");
                    failure = new Outcome(nonFinite ? Status.NON_FINITE : Status.MISSING_RAW,
                            "区間 " + segment.segmentId().value() + ": " + (rawRoute == null ? "応答に区間がない" : rawRoute.problem())
                                    + routerRejection(routerResult));
                }
                continue;
            }
            Polyline raw = rawRoute.route();
            // 端点補正は現行ルーターと同じ規則 (RouteValidator.snapEndpoints、許容 1e-6)。区間の両端 (= 必須点を含む) に適用する。
            // 適用前の生のずれは rawStartDeviation / rawEndDeviation に残す
            Polyline snapped;
            try {
                snapped = RouteValidator.snapEndpoints(segment.request(), raw);
            } catch (IllegalArgumentException invalid) {
                outcomes.add(new SegmentOutcome(segment, routerResult, raw, "補正後の点列が不正: " + invalid.getMessage(), null,
                        deviation(raw.start(), segment.request().source().position()), deviation(raw.end(), segment.request().target().position())));
                if (failure == null) {
                    failure = new Outcome(Status.MISSING_RAW, "区間 " + segment.segmentId().value() + ": 補正後の点列が不正");
                }
                continue;
            }
            outcomes.add(new SegmentOutcome(segment, routerResult, raw, null, snapped,
                    deviation(raw.start(), segment.request().source().position()), deviation(raw.end(), segment.request().target().position())));
        }
        if (failure != null) {
            return new EdgeReport(spec, List.copyOf(outcomes), failure, null, null, null, null, null, List.of(), 0);
        }

        // 生の値での接合。すべての接合点が完全に一致したときだけ生のまま連結できる
        Polyline rawMerged = mergeRaw(outcomes);
        ViaOrderChecker.Verdict orderOnRaw = rawMerged == null ? null : ViaOrderChecker.check(rawMerged, edge.viaPoints());

        // 空区間・逆転・非直交の検出 (補正後の点列で)
        for (SegmentOutcome outcome : outcomes) {
            Polyline snapped = outcome.snapped();
            RouteRequest request = outcome.segment().request();
            if (snapped.points().stream().allMatch(p -> samePoint(p, snapped.start()))) {
                return report(spec, outcomes, new Outcome(Status.EMPTY_SEGMENT, "区間 " + outcome.segment().segmentId().value()
                        + " に長さ 0 でない区間がない"), null, null, rawMerged, orderOnRaw, List.of());
            }
            if (!request.source().matches(snapped.start()) || !request.target().matches(snapped.end())) {
                return report(spec, outcomes, new Outcome(Status.ENDPOINT_MISMATCH, "区間 " + outcome.segment().segmentId().value()
                        + " の端点が接続点に一致しない (始点 " + snapped.start() + " ≠ " + request.source().position()
                        + ", 終点 " + snapped.end() + " ≠ " + request.target().position() + ")"), null, null, rawMerged, orderOnRaw, List.of());
            }
            if (!outcome.raw().isOrthogonal() || !snapped.isOrthogonal()) {
                return report(spec, outcomes, new Outcome(Status.NON_ORTHOGONAL, "区間 " + outcome.segment().segmentId().value()
                        + " が水平・垂直でない: " + snapped.points()), null, null, rawMerged, orderOnRaw, List.of());
            }
        }

        // 連結。接合点の二重表現だけをまとめ、意味のある中間点は保つ
        List<Point> points = new ArrayList<>(outcomes.get(0).snapped().points());
        List<JointReport> joints = new ArrayList<>();
        for (int k = 1; k < outcomes.size(); k++) {
            Point previousEnd = points.get(points.size() - 1);
            Point start = outcomes.get(k).snapped().start();
            int viaIndex = k - 1;
            Point via = edge.viaPoints().get(viaIndex);
            SegmentOutcome before = outcomes.get(k - 1);
            SegmentOutcome after = outcomes.get(k);
            boolean rawExact = samePoint(before.raw().end(), after.raw().start());
            double gap = deviation(before.raw().end(), after.raw().start());
            joints.add(new JointReport(viaIndex, via, before.rawEndDeviation(), after.rawStartDeviation(), gap, rawExact,
                    HitKind.NOT_FOUND, Double.NaN));
            if (!samePoint(previousEnd, start)) {
                // 離れた区間を線で補完しない
                return report(spec, outcomes, new Outcome(Status.JOINT_MISMATCH, "必須点 " + viaIndex + " " + via + " で区間 "
                        + before.segment().segmentId().value() + " の終点 " + previousEnd + " と区間 " + after.segment().segmentId().value()
                        + " の始点 " + start + " が一致しない (生のずれ: 終点 " + before.rawEndDeviation() + ", 始点 "
                        + after.rawStartDeviation() + ", 隔たり " + gap + ")"), null, null, rawMerged, orderOnRaw, joints);
            }
            points.addAll(outcomes.get(k).snapped().points().subList(1, outcomes.get(k).snapped().points().size()));
        }
        Polyline joined = new Polyline(points);

        // 元の図形 (仮想要素を除く) と元の両端で再検証
        RouteRequest original = new RouteRequest(edge.edgeId(), edge.source(), edge.target());
        RouteConstraints.Violations violations = RouteConstraints.check(original, joined, areas);
        ViaOrderChecker.Verdict order = ViaOrderChecker.check(joined, edge.viaPoints());
        // 接合点の分類を確定する
        List<JointReport> classified = new ArrayList<>(joints.size());
        for (JointReport joint : joints) {
            var hit = order.hits().get(joint.viaIndex());
            classified.add(new JointReport(joint.viaIndex(), joint.via(), joint.rawEndDeviation(), joint.rawStartDeviation(),
                    joint.rawJointGap(), joint.exactRawJoint(), hit.kind(), hit.arcPosition()));
        }
        if (!violations.isEmpty()) {
            Optional<String> contradiction = inputContradiction(edge, originalShapesOf(areas));
            Status status = contradiction.isPresent() ? Status.INPUT_CONTRADICTION : Status.REVERIFY_FAILED;
            return report(spec, outcomes, new Outcome(status, (contradiction.isPresent() ? contradiction.get() + " / " : "") + describe(violations)),
                    joined, violations, rawMerged, orderOnRaw, classified);
        }
        if (!order.passed()) {
            return report(spec, outcomes, new Outcome(Status.VIA_ORDER_FAILED, "未通過の必須点 " + order.missing()), joined, violations, rawMerged, orderOnRaw, classified);
        }
        EdgeReport ok = report(spec, outcomes, Outcome.OK, joined, violations, rawMerged, orderOnRaw, classified);
        return new EdgeReport(ok.spec(), ok.segments(), ok.outcome(), ok.joined(), ok.reverify(), order, ok.rawMerged(), ok.orderOnRaw(),
                ok.joints(), ok.length());
    }

    private static EdgeReport report(ViaSpec spec, List<SegmentOutcome> outcomes, Outcome outcome, Polyline joined,
            RouteConstraints.Violations violations, Polyline rawMerged, ViaOrderChecker.Verdict orderOnRaw, List<JointReport> joints) {
        ViaOrderChecker.Verdict order = joined == null ? null : ViaOrderChecker.check(joined, spec.edge().viaPoints());
        double length = joined == null ? 0 : length(joined);
        return new EdgeReport(spec, outcomes, outcome, joined, violations, order, rawMerged, orderOnRaw, List.copyOf(joints), length);
    }

    /** 生の区間を連結できるのは、すべての接合点が完全に一致するときだけ。そうでなければ空。 */
    private static Polyline mergeRaw(List<SegmentOutcome> outcomes) {
        List<Point> points = new ArrayList<>(outcomes.get(0).raw().points());
        for (int k = 1; k < outcomes.size(); k++) {
            Point start = outcomes.get(k).raw().start();
            if (!samePoint(points.get(points.size() - 1), start)) {
                return null;
            }
            points.addAll(outcomes.get(k).raw().points().subList(1, outcomes.get(k).raw().points().size()));
        }
        return new Polyline(points);
    }

    private static String routerRejection(RouteResult result) {
        if (result instanceof RouteResult.Failed failed) {
            return " (現行ルーターの判定: " + failed.kind() + ": " + failed.reason() + ")";
        }
        return "";
    }

    private static String describe(RouteConstraints.Violations violations) {
        List<String> parts = new ArrayList<>();
        if (!violations.crossedIds().isEmpty()) {
            parts.add("経路が障害物の内部を通る: " + violations.crossedIds());
        }
        for (RouteConstraints.DirectionViolation direction : violations.directions()) {
            parts.add(direction.end() + " は " + direction.expected() + " のはずが " + direction.actual());
        }
        if (violations.noEffectiveSegment()) {
            parts.add("長さ 0 でない区間がない");
        }
        return String.join(" / ", parts);
    }

    private static List<RoutingShape> originalShapesOf(List<RouteConstraints.ForbiddenArea> areas) {
        List<RoutingShape> shapes = new ArrayList<>(areas.size());
        for (RouteConstraints.ForbiddenArea area : areas) {
            shapes.add(area.shape());
        }
        return shapes;
    }

    /**
     * 入力上の矛盾 (計画 §4)。必須点が、辺の両端のノード以外の図形の禁止領域 (本体 + 余白) の内部にあれば、
     * その点を通る経路は PDK の制約を満たせない (境界上は許容)。両端のノードの帯は出口規則で決まるので、ここでは
     * 判定しない (V07 の (102,110) は帯の中でも直進すれば通過できる)。
     */
    static Optional<String> inputContradiction(ViaEdge edge, List<? extends RoutingShape> shapes) {
        for (RoutingShape shape : shapes) {
            boolean own = shape instanceof Node node
                    && (node.id().equals(edge.source().nodeId()) || node.id().equals(edge.target().nodeId()));
            if (own) {
                continue;
            }
            Rect forbidden = shape.forbidden();
            for (int i = 0; i < edge.viaPoints().size(); i++) {
                Point via = edge.viaPoints().get(i);
                if (via.x() > forbidden.x() && via.x() < forbidden.right()
                        && via.y() > forbidden.y() && via.y() < forbidden.bottom()) {
                    return Optional.of("必須点 " + i + " " + via + " が図形 " + shape.diagnosticId()
                            + " の禁止領域 " + forbidden + " の内部にある");
                }
            }
        }
        return Optional.empty();
    }

    static double length(Polyline route) {
        double total = 0;
        for (var segment : route.segments()) {
            total += Math.hypot(segment.to().x() - segment.from().x(), segment.to().y() - segment.from().y());
        }
        return total;
    }

    /** {@code a} と {@code b} が座標として一致するか。許容値なし。 */
    static boolean samePoint(Point a, Point b) {
        return a.x() == b.x() && a.y() == b.y();
    }

    static double deviation(Point actual, Point requested) {
        return Math.hypot(actual.x() - requested.x(), actual.y() - requested.y());
    }

    /** 仮想要素の本体。中心を必須点に置く。 */
    static Rect body(DummyShape dummy, Point via) {
        return new Rect(via.x() - dummy.width() / 2, via.y() - dummy.height() / 2, dummy.width(), dummy.height());
    }

    /** 仮想要素の {@code side} 側のポートの位置。本体のその辺の中心 (0 寸法の軸では必須点そのもの)。 */
    static Point portPosition(DummyShape dummy, Point via, Side side) {
        return switch (side) {
            case NORTH -> new Point(via.x(), via.y() - dummy.height() / 2);
            case SOUTH -> new Point(via.x(), via.y() + dummy.height() / 2);
            case WEST -> new Point(via.x() - dummy.width() / 2, via.y());
            case EAST -> new Point(via.x() + dummy.width() / 2, via.y());
        };
    }

    private static Endpoint arrivalPort(ViaEdge edge, int viaIndex, ViaSpec spec, DummyShape dummy) {
        Point via = edge.viaPoints().get(viaIndex);
        return new Endpoint(dummyNodeId(edge, viaIndex), portPosition(dummy, via, spec.sides().get(viaIndex).arrival()),
                spec.sides().get(viaIndex).arrival());
    }

    private static Endpoint departurePort(ViaEdge edge, int viaIndex, ViaSpec spec, DummyShape dummy) {
        Point via = edge.viaPoints().get(viaIndex);
        return new Endpoint(dummyNodeId(edge, viaIndex), portPosition(dummy, via, spec.sides().get(viaIndex).departure()),
                spec.sides().get(viaIndex).departure());
    }

    static NodeId dummyNodeId(ViaEdge edge, int viaIndex) {
        return new NodeId("__via__" + edge.edgeId().value() + "#" + viaIndex);
    }

    /** 到着側は前の点の方向を向く辺、出発側は次の点の方向を向く辺。入力 (始点・必須点・終点) だけから決める。 */
    static List<PortSides> heuristicSides(ViaEdge edge) {
        List<Point> points = edge.waypoints();
        List<PortSides> sides = new ArrayList<>();
        for (int i = 1; i < points.size() - 1; i++) {
            sides.add(new PortSides(facing(points.get(i), points.get(i - 1)), facing(points.get(i), points.get(i + 1))));
        }
        return List.copyOf(sides);
    }

    /** {@code from} から見て {@code to} がある方向。成分の大きい軸。等しければ水平を優先。 */
    static Side facing(Point from, Point to) {
        double dx = to.x() - from.x();
        double dy = to.y() - from.y();
        if (Math.abs(dx) >= Math.abs(dy)) {
            return dx > 0 ? Side.EAST : Side.WEST;
        }
        return dy > 0 ? Side.SOUTH : Side.NORTH;
    }

    /**
     * 既知の経路 ({@code baseline}) 上にある必須点でのポート方向。その点を通る区間の向きから決める。
     * 経路を知ったうえでの指定になり、入力だけからは決まらない (計画 09-3)。判定器と同じ照合
     * ({@link ViaOrderChecker#alongOn}) を使い、共通頂点では前の区間の終点として数え、出発側は次の長さ 0 でない
     * 区間の向きにする。始点・終点との一致は方向が定まらないので例外。
     */
    static PortSides sidesFromBaselineRoute(Polyline baseline, Point via) {
        List<io.github.tsuyoshioiwa.pdk.geometry.Segment> segments = baseline.segments();
        for (int i = 0; i < segments.size(); i++) {
            io.github.tsuyoshioiwa.pdk.geometry.Segment segment = segments.get(i);
            if (ViaOrderChecker.alongOn(segment, via) == null) {
                continue; // 長さ 0 の区間、または点が区間上にない
            }
            Side forward = direction(segment);
            if (samePoint(via, segment.to())) {
                Side outgoing = directionOfNext(segments, i);
                if (outgoing == null) {
                    throw new IllegalArgumentException("必須点 " + via + " は経路の終点と一致するので出発方向がない");
                }
                return new PortSides(opposite(forward), outgoing);
            }
            if (samePoint(via, segment.from())) {
                throw new IllegalArgumentException("必須点 " + via + " は経路の始点と一致するので到着方向がない");
            }
            return new PortSides(opposite(forward), forward);
        }
        throw new IllegalArgumentException("必須点 " + via + " は経路上にない");
    }

    /** {@code index} の次の長さ 0 でない区間の向き。なければ空 (null)。 */
    private static Side directionOfNext(List<io.github.tsuyoshioiwa.pdk.geometry.Segment> segments, int index) {
        for (int j = index + 1; j < segments.size(); j++) {
            io.github.tsuyoshioiwa.pdk.geometry.Segment next = segments.get(j);
            if (!samePoint(next.from(), next.to())) {
                return direction(next);
            }
        }
        return null;
    }

    private static Side direction(io.github.tsuyoshioiwa.pdk.geometry.Segment segment) {
        return facing(segment.from(), segment.to());
    }

    private static Side opposite(Side side) {
        return switch (side) {
            case NORTH -> Side.SOUTH;
            case EAST -> Side.WEST;
            case SOUTH -> Side.NORTH;
            case WEST -> Side.EAST;
        };
    }

    /** 必須点 {@code n} 個について、到着側・出発側の 4×4 の組み合わせをすべて列挙する (16^n 通り)。 */
    static List<List<PortSides>> allCombinations(int viaCount) {
        if (viaCount == 0) {
            return List.of();
        }
        List<List<PortSides>> combos = new ArrayList<>();
        combos.add(List.of());
        for (int i = 0; i < viaCount; i++) {
            List<List<PortSides>> next = new ArrayList<>();
            for (List<PortSides> combo : combos) {
                for (Side arrival : Side.values()) {
                    for (Side departure : Side.values()) {
                        List<PortSides> extended = new ArrayList<>(combo);
                        extended.add(new PortSides(arrival, departure));
                        next.add(List.copyOf(extended));
                    }
                }
            }
            combos = next;
        }
        return List.copyOf(combos);
    }

    static String describeSides(List<PortSides> sides) {
        StringBuilder sb = new StringBuilder();
        for (PortSides portSides : sides) {
            if (!sb.isEmpty()) {
                sb.append(',');
            }
            sb.append(portSides.arrival().name().charAt(0)).append('>').append(portSides.departure().name().charAt(0));
        }
        return sb.toString();
    }

    static String describePoints(Polyline route) {
        if (route == null) {
            return "なし";
        }
        StringBuilder sb = new StringBuilder();
        for (Point point : route.points()) {
            if (!sb.isEmpty()) {
                sb.append(" → ");
            }
            sb.append('(').append(point.x()).append(", ").append(point.y()).append(')');
        }
        return sb.toString();
    }

    static RoutingFailureKind kindOf(RoutingResult result) {
        return result instanceof RoutingResult.Failed failed ? failed.kind() : null;
    }
}
