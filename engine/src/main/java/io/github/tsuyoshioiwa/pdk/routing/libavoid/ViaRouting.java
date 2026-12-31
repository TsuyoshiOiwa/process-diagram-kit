package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.RouteConstraints;
import io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RouteWarning;
import io.github.tsuyoshioiwa.pdk.routing.RouteWarningKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 1 要求の配線の進行 (ADR-0012、ADR-0013)。起動前検査、VIA の展開、試行 (起動) ごとの復元と再検査、再探索、結果の
 * 組み立てを担う。ELK への変換と起動は {@link LibavoidEdgeRouter#launch} に委譲する。
 *
 * <p>処理の流れ (擬似コードは結果書 11 §5.1)。
 * <ol>
 *   <li>起動前検査 (決定4)。元の図形だけで全辺の両端を検証し (AUTO も VIA も)、VIA は必須点を検証する。拒否した辺の
 *       仮想要素・区間は作らず送らない。全辺が拒否なら起動 0 回で {@code Completed}。</li>
 *   <li>展開 (決定6〜8)。有効な VIA を仮想要素と区間に展開し、AUTO と 1 つのグラフにまとめる。対応表は 1 回だけ作る。</li>
 *   <li>試行 1 (候補 0 = 主軸規則)。復元・再検査 (決定9・10)、通過順、自己重複 (決定12)。</li>
 *   <li>再探索 (決定13、ADR-0013 決定1・3・4)。試行 1 で「成功したが正の長さの自己重複がある」VIA 辺 (retryTargets) だけを
 *       対象にし、試行の前に advance の辺のカーソルを 1 つずつ進め、起動数 16 で打ち切る。採用条件は
 *       「retryTargets がすべて clean かつ保護辺の退行なし」。どの試行でもグラフ全体の失敗が起きたら個別結果を返さない。</li>
 *   <li>結果 (決定3)。事前拒否・成功・失敗を元の入力順序で 1 辺 1 結果に並べる。採用できなければ最良の試行を 1 つだけ
 *       公開し、辺を寄せ集めない。</li>
 * </ol>
 *
 * <p>用語。clean = 経路の検証に成功し、正の長さの自己重複がない状態。退行 = 保護辺が Failed になるか、保護対象の VIA 辺が
 * clean でなくなること (警告は数えない)。
 */
final class ViaRouting {

    /** {@code route()} 1 回あたりの起動数の上限 (初回を含む)。ADR-0012 決定13 (n = 2 の全列挙 1 + 15 に相当)。 */
    static final int MAX_LAUNCHES = 16;

    private static final String ROOT_REGRESSION = "保護辺の退行";
    private static final String ROOT_PENDING = "他の再探索対象辺が未解消";

    /**
     * 元の辺 1 本の、1 試行内での結果。
     */
    sealed interface EdgeOutcome {

        /**
         * 成功。
         *
         * @param route       連結後の経路。必須点は頂点として残る
         * @param warnings    点接触・自己交差・再訪の警告。AUTO では空
         * @param overlap     VIA の自己重複の解析。AUTO には自己重複の検査をしないので null (ADR-0012 の制約11)
         * @param partOffsets 区間 k の最初の点の、{@code route} の点列での位置。診断で所見を区間番号に結びつけるために使う
         */
        record Routed(Polyline route, List<RouteWarning> warnings, SelfOverlapAnalyzer.Report overlap, int[] partOffsets)
                implements EdgeOutcome {

            public Routed {
                warnings = List.copyOf(warnings);
                partOffsets = partOffsets.clone();
            }

            /** AUTO の成功。自己重複は検査しない。 */
            static Routed auto(Polyline route) {
                return new Routed(route, List.of(), null, new int[] {0});
            }

            /** 成功かつ正の長さの自己重複がないか。 */
            boolean clean() {
                return overlap == null || overlap.clean();
            }

            @Override
            public int[] partOffsets() {
                return partOffsets.clone();
            }
        }

        /** 配線後 (または復元時) の辺単位の失敗。常に {@code UNSATISFIABLE_CONSTRAINT}。 */
        record Failed(String reason) implements EdgeOutcome {
        }
    }

    /** 1 試行。グラフ全体の失敗なら {@code outcomes} は空。 */
    record Trial(Map<EdgeId, EdgeOutcome> outcomes, Optional<GraphFailure> failure) {

        boolean isClean(EdgeId edgeId) {
            return outcomes.get(edgeId) instanceof EdgeOutcome.Routed routed && routed.clean();
        }

        boolean isFailed(EdgeId edgeId) {
            return outcomes.get(edgeId) instanceof EdgeOutcome.Failed;
        }
    }

    /** この辺が clean だった不採用の試行のうち最初のものと、その試行で実際に成立した根拠 (ADR-0013 決定4)。 */
    record CleanOnce(int trial, List<String> roots) {
    }

    private final LibavoidEdgeRouter router;
    private final RoutingRequest request;
    private final Map<NodeId, Node> nodesById;
    private final List<RouteConstraints.ForbiddenArea> areas;

    ViaRouting(LibavoidEdgeRouter router, RoutingRequest request) {
        this.router = router;
        this.request = request;
        this.nodesById = request.nodesById();
        // 検証用の禁止領域は元の図形だけから、要求について 1 回だけ計算し、全辺・全試行で使い回す
        this.areas = RouteConstraints.forbiddenAreas(request.shapes());
    }

    RoutingResult route() {
        if (request.edges().isEmpty()) {
            return new RoutingResult.Completed(List.of());
        }

        // 1. 起動前検査 (ADR-0012 決定4)。元の図形だけの索引で全辺の両端を検証し、VIA は必須点を検証する
        Map<EdgeId, RouteResult> rejected = new LinkedHashMap<>();
        List<RouteRequest> active = new ArrayList<>();
        for (RouteRequest edge : request.edges()) {
            Optional<RouteResult> rejection = preflight(edge);
            if (rejection.isPresent()) {
                rejected.put(edge.edgeId(), rejection.get());
            } else {
                active.add(edge);
            }
        }
        if (active.isEmpty()) {
            return assemble(rejected, Map.of());     // 全辺が拒否なら起動 0 回
        }

        // 2. 展開計画。対応表は要求で 1 回。候補 0 = 主軸規則
        List<RouteRequest> viaEdges = active.stream().filter(RouteRequest::isVia).toList();
        ViaPlan plan = ViaPlan.build(request, viaEdges);
        Map<EdgeId, List<ThroughDirection>> combos = plan.axisCandidates();

        // 3. 試行 1
        Trial first = runTrial(plan, active, combos);
        if (first.failure().isPresent()) {
            return toFailure(first.failure().get(), plan);
        }

        List<EdgeId> retryTargets = new ArrayList<>();
        Set<EdgeId> protectedEdges = new HashSet<>();
        for (RouteRequest edge : active) {
            EdgeId id = edge.edgeId();
            if (first.isClean(id)) {
                protectedEdges.add(id);                 // 成功かつ自己重複なし (AUTO と VIA)。候補を替えない
            } else if (edge.isVia() && !first.isFailed(id)) {
                retryTargets.add(id);                   // 成功したが正の長さの自己重複がある VIA 辺
            }
            // 残りは excludedEdges (自己重複以外の理由で Failed)。再探索しない
        }
        if (retryTargets.isEmpty()) {
            return assemble(rejected, first.outcomes());
        }

        // 4. 再探索 (ADR-0012 決定13、ADR-0013 決定1・3・4)
        Map<EdgeId, CandidateCursor> cursors = new HashMap<>();
        Map<EdgeId, Integer> tried = new HashMap<>();
        for (EdgeId id : retryTargets) {
            cursors.put(id, new CandidateCursor(combos.get(id)));
            tried.put(id, 0);
        }
        Map<EdgeId, CleanOnce> cleanOnce = new HashMap<>();
        Trial best = first;                               // 退行のない試行のうち clean が最多、同数なら早い試行
        List<EdgeId> advance = retryTargets;
        String endKind = "上限到達";
        for (int k = 2; k <= MAX_LAUNCHES; k++) {
            // 試行の前に advance の辺だけを進める (進めなかった辺は前の試行と同じ組)
            boolean advancedAny = false;
            for (EdgeId id : advance) {
                Optional<List<ThroughDirection>> next = cursors.get(id).next();
                if (next.isPresent()) {
                    combos.put(id, next.get());
                    tried.merge(id, 1, Integer::sum);
                    advancedAny = true;
                }
            }
            if (!advancedAny) {
                endKind = "候補なし";                     // 1 辺も進められなければ試行 k を起動しない
                break;
            }
            Trial trial = runTrial(plan, active, combos);
            if (trial.failure().isPresent()) {
                return toFailure(trial.failure().get(), plan);   // 初回の成功も捨てる
            }
            List<EdgeId> pending = new ArrayList<>();
            for (EdgeId id : retryTargets) {
                if (!trial.isClean(id)) {
                    pending.add(id);
                }
            }
            List<EdgeId> regressed = new ArrayList<>();
            for (EdgeId id : protectedEdges) {
                // AUTO の保護辺は Failed だけ、VIA の保護辺は clean でなくなることも退行。AUTO は Routed なら常に clean なので同じ判定
                if (!trial.isClean(id)) {
                    regressed.add(id);
                }
            }
            List<String> roots = new ArrayList<>(2);
            if (!regressed.isEmpty()) {
                roots.add(ROOT_REGRESSION);
            }
            if (!pending.isEmpty()) {
                roots.add(ROOT_PENDING);
            }
            for (EdgeId id : retryTargets) {
                if (!pending.contains(id)) {
                    cleanOnce.putIfAbsent(id, new CleanOnce(k, List.copyOf(roots)));
                }
            }
            if (regressed.isEmpty() && cleanCount(trial, retryTargets) > cleanCount(best, retryTargets)) {
                best = trial;
            }
            if (pending.isEmpty() && regressed.isEmpty()) {
                return assemble(rejected, trial.outcomes());     // 採用
            }
            advance = pending.isEmpty() ? retryTargets : pending;
        }

        // 5. 上限到達または候補なし。最良の試行を 1 つだけ公開する
        Map<EdgeId, EdgeOutcome> published = new LinkedHashMap<>(best.outcomes());
        String reason = endKind;
        for (EdgeId id : retryTargets) {
            if (!best.isClean(id)) {
                published.put(id, new EdgeOutcome.Failed(
                        diagnose(best.outcomes().get(id), tried.get(id), Optional.ofNullable(cleanOnce.get(id)), reason)));
            }
        }
        return assemble(rejected, published);
    }

    /** 起動前検査。端点 (AUTO・VIA 共通) → 必須点 (VIA だけ)。1 辺 1 理由。 */
    private Optional<RouteResult> preflight(RouteRequest edge) {
        Optional<String> endpoint = EndpointValidator.validateEdge(edge, nodesById, request.shapes());
        if (endpoint.isPresent()) {
            return Optional.of(new RouteResult.Failed(edge.edgeId(), RouteFailureKind.INVALID_ENDPOINT, endpoint.get()));
        }
        if (!edge.isVia()) {
            return Optional.empty();
        }
        return ViaPreflight.check(edge, nodesById, request.shapes(), LibavoidEdgeRouter.COORDINATE_OFFSET)
                .map(rejection -> new RouteResult.Failed(edge.edgeId(), rejection.kind(), rejection.reason()));
    }

    /** 1 試行。グラフを作って起動し、AUTO は従来どおり検証し、VIA は復元して再検査する。 */
    private Trial runTrial(ViaPlan plan, List<RouteRequest> active, Map<EdgeId, List<ThroughDirection>> combos) {
        ViaPlan.Graph graph = plan.expand(active, combos);
        LaunchResult launch = router.launch(request.shapes(), graph);
        if (launch instanceof LaunchResult.Failed failed) {
            return new Trial(Map.of(), Optional.of(failed.failure()));
        }
        Map<EdgeId, RoutePair> routes = ((LaunchResult.Launched) launch).routes();
        Map<EdgeId, EdgeOutcome> outcomes = new LinkedHashMap<>();
        for (RouteRequest edge : active) {
            if (edge.isVia()) {
                outcomes.put(edge.edgeId(), restore(edge, plan, routes));
            } else {
                Polyline route = routes.get(edge.edgeId()).snapped();
                Optional<String> violation = RouteValidator.validate(edge, route, areas);
                outcomes.put(edge.edgeId(), violation.isPresent()
                        ? new EdgeOutcome.Failed(violation.get())
                        : EdgeOutcome.Routed.auto(route));
            }
        }
        return new Trial(outcomes, Optional.empty());
    }

    /**
     * VIA の辺を復元する (ADR-0012 決定9・10、ADR-0013 決定2)。区間の局所検査 → 連結と接合の確認 → 結合後の検査
     * (元の辺・元の図形で {@code RouteValidator.validate}) → 通過順 → 自己重複。違反はその辺だけの
     * {@code UNSATISFIABLE_CONSTRAINT}。
     */
    private EdgeOutcome restore(RouteRequest edge, ViaPlan plan, Map<EdgeId, RoutePair> routes) {
        int n = edge.viaPoints().size();
        List<Point> vias = edge.viaPoints();
        List<Polyline> raws = new ArrayList<>(n + 1);
        List<Polyline> snapped = new ArrayList<>(n + 1);
        for (int k = 0; k <= n; k++) {
            ViaPlan.Segment segment = plan.segment(edge, k);
            RoutePair pair = routes.get(segment.segmentId());
            Optional<String> local = RouteValidator.validateSegment(segment.request(), pair.snapped());
            if (local.isPresent()) {
                return new EdgeOutcome.Failed("区間 " + k + ": " + local.get());
            }
            raws.add(pair.raw());
            snapped.add(pair.snapped());
        }

        // 連結。共有端だけを 1 点にまとめ、必須点は頂点として残す。離れた区間を線で補完しない
        List<Point> points = new ArrayList<>(snapped.get(0).points());
        int[] partOffsets = new int[n + 1];     // 区間 k の最初の点の、連結後の点列での位置
        for (int k = 1; k <= n; k++) {
            Point previousEnd = points.get(points.size() - 1);
            Point start = snapped.get(k).start();
            int viaIndex = k - 1;
            if (!ViaPreflight.sameLocation(previousEnd, start)) {
                return new EdgeOutcome.Failed("必須点 " + viaIndex + " " + vias.get(viaIndex) + " で区間 " + (k - 1)
                        + " の終点 " + previousEnd + " と区間 " + k + " の始点 " + start + " が一致しない (生のずれ: 終点 "
                        + deviation(raws.get(k - 1).end(), vias.get(viaIndex)) + ", 始点 "
                        + deviation(raws.get(k).start(), vias.get(viaIndex)) + ", 隔たり "
                        + deviation(raws.get(k - 1).end(), raws.get(k).start()) + ")");
            }
            partOffsets[k] = points.size() - 1;
            points.addAll(snapped.get(k).points().subList(1, snapped.get(k).points().size()));
        }
        Polyline joined = new Polyline(points);

        // 結合後の検査。元の辺・元の図形で出口規則・接続方向・禁止領域を見る
        Optional<String> violation = RouteValidator.validate(edge, joined, areas);
        if (violation.isPresent()) {
            return new EdgeOutcome.Failed(violation.get());
        }
        ViaOrderChecker.Verdict order = ViaOrderChecker.check(joined, vias);
        if (!order.passed()) {
            return new EdgeOutcome.Failed(orderFailure(order));
        }
        SelfOverlapAnalyzer.Report overlap = SelfOverlapAnalyzer.analyze(joined);
        return new EdgeOutcome.Routed(joined, warnings(edge.edgeId(), vias, partOffsets, overlap), overlap, partOffsets);
    }

    private static String orderFailure(ViaOrderChecker.Verdict order) {
        List<String> missing = new ArrayList<>();
        for (ViaOrderChecker.ViaHit hit : order.hits()) {
            if (hit.kind() == ViaOrderChecker.HitKind.NOT_FOUND) {
                missing.add("必須点 " + hit.index() + " " + hit.via() + " (経路までの距離 " + hit.deviation() + ")");
            }
        }
        return "経路が必須点を指定順に通らない: " + String.join(", ", missing);
    }

    /** 点接触・自己交差・再訪を警告にする (ADR-0012 決定14)。隣接区間の共有頂点・直線上の分割・重複頂点は警告にしない。 */
    private static List<RouteWarning> warnings(EdgeId edgeId, List<Point> vias, int[] partOffsets,
            SelfOverlapAnalyzer.Report overlap) {
        List<RouteWarning> warnings = new ArrayList<>();
        String id = "辺「" + edgeId.value() + "」";
        for (SelfOverlapAnalyzer.Finding finding : overlap.findings()) {
            switch (finding.kind()) {
                case POINT_CONTACT -> warnings.add(new RouteWarning(edgeId, RouteWarningKind.POINT_CONTACT,
                        id + "の" + describeParts(finding, partOffsets) + " が " + finding.position() + " で点接触する"));
                case CROSSING -> warnings.add(new RouteWarning(edgeId, RouteWarningKind.SELF_CROSSING,
                        id + "の" + describeParts(finding, partOffsets) + " が " + finding.position() + " で交差する"));
                case REVISIT -> {
                    int viaIndex = viaIndexOf(finding.position(), vias);
                    warnings.add(new RouteWarning(edgeId, RouteWarningKind.REVISIT,
                            id + "が " + finding.position() + " を再訪する" + (viaIndex >= 0 ? " (必須点 " + viaIndex + ")" : "")));
                }
                default -> {
                }
            }
        }
        return warnings;
    }

    /** 正の長さの自己重複の所見 (ADR-0012 決定12。関わる区間番号・重複の範囲と長さ)。 */
    private static String overlapObservation(EdgeOutcome.Routed routed) {
        List<String> parts = new ArrayList<>();
        int[] partOffsets = routed.partOffsets();
        for (SelfOverlapAnalyzer.Finding finding : routed.overlap().findings()) {
            if (finding.positiveOverlap()) {
                parts.add(label(finding.kind()) + " (" + describeParts(finding, partOffsets) + "、" + finding.position()
                        + "、長さ " + finding.length() + ")");
            }
        }
        return "経路が自己重複する: " + String.join(", ", parts);
    }

    /** 所見の関わる区間。「区間 0」または「区間 0 と区間 2」。{@code segmentB} が負なら頂点だけの所見で区間は 1 つ。 */
    private static String describeParts(SelfOverlapAnalyzer.Finding finding, int[] partOffsets) {
        int a = partOf(finding.segmentA(), partOffsets);
        if (finding.segmentB() < 0) {
            return "区間 " + a;
        }
        int b = partOf(finding.segmentB(), partOffsets);
        return a == b ? "区間 " + a : "区間 " + a + " と区間 " + b;
    }

    /** 連結後の点列の線分 {@code segment} が属する区間の番号。 */
    private static int partOf(int segment, int[] partOffsets) {
        int k = partOffsets.length - 1;
        while (k > 0 && partOffsets[k] > segment) {
            k--;
        }
        return k;
    }

    /** 再訪点 {@code position} (所見の位置の文字列表現) と同じ座標の必須点があればその番号。違えば −1。 */
    private static int viaIndexOf(String position, List<Point> vias) {
        for (int i = 0; i < vias.size(); i++) {
            if (vias.get(i).toString().equals(position)) {
                return i;
            }
        }
        return -1;
    }

    private static String label(SelfOverlapAnalyzer.Kind kind) {
        return switch (kind) {
            case REVERSAL -> "逆走";
            case OVERLAP_SAME -> "同方向の重複";
            case OVERLAP_OPPOSITE -> "逆方向の重複";
            case POINT_CONTACT -> "点接触";
            case CROSSING -> "自己交差";
            case REVISIT -> "再訪";
            case FORWARD_SPLIT -> "直線上の分割";
            case DUPLICATE_VERTEX -> "重複頂点";
        };
    }

    private static double deviation(Point actual, Point requested) {
        return Math.hypot(actual.x() - requested.x(), actual.y() - requested.y());
    }

    /**
     * 最良の試行を公開するときの、clean でない retryTarget の理由 (ADR-0013 決定4)。(a) 公開した試行でのその辺の所見、
     * (b) 辺ごとの代替候補の試行回数と終わり方、(c) clean だった不採用の試行があればその試行と実際に成立した根拠、
     * を「 / 」でつなぐ。残余の候補数は出さない (候補総数を探索制御の前提にしないため)。
     */
    private static String diagnose(EdgeOutcome outcome, int tried, Optional<CleanOnce> cleanOnce, String endKind) {
        List<String> parts = new ArrayList<>(3);
        if (outcome instanceof EdgeOutcome.Failed failed) {
            parts.add(failed.reason());     // 自己重複以外の理由で失敗した辺に自己重複の所見を付けない
        } else {
            parts.add(overlapObservation((EdgeOutcome.Routed) outcome));
        }
        parts.add("対向ポートの代替候補を " + tried + " 回試したが採用に至らなかった (" + endKind + ")");
        cleanOnce.ifPresent(once -> parts.add("試行 " + once.trial() + " でこの辺は clean だったが採用できなかった ("
                + String.join("、", once.roots()) + ")"));
        return String.join(" / ", parts);
    }

    private static int cleanCount(Trial trial, List<EdgeId> retryTargets) {
        int count = 0;
        for (EdgeId id : retryTargets) {
            if (trial.isClean(id)) {
                count++;
            }
        }
        return count;
    }

    /** 結果を入力の辺の順序で並べる。事前拒否は元の位置に戻る。応答の並びは使わない (ADR-0002 決定5)。 */
    private RoutingResult.Completed assemble(Map<EdgeId, RouteResult> rejected, Map<EdgeId, EdgeOutcome> outcomes) {
        List<RouteResult> ordered = new ArrayList<>(request.edges().size());
        for (RouteRequest edge : request.edges()) {
            RouteResult result = rejected.get(edge.edgeId());
            if (result == null) {
                EdgeOutcome outcome = outcomes.get(edge.edgeId());
                if (outcome == null) {
                    throw new IllegalStateException("no result for edge " + edge.edgeId().value());
                }
                result = toRouteResult(edge.edgeId(), outcome);
            }
            ordered.add(result);
        }
        return new RoutingResult.Completed(ordered);
    }

    private static RouteResult toRouteResult(EdgeId edgeId, EdgeOutcome outcome) {
        if (outcome instanceof EdgeOutcome.Routed routed) {
            return new RouteResult.Routed(edgeId, routed.route(), routed.warnings());
        }
        return new RouteResult.Failed(edgeId, RouteFailureKind.UNSATISFIABLE_CONSTRAINT,
                ((EdgeOutcome.Failed) outcome).reason());
    }

    /** グラフ全体の失敗を公開する形にする。内部 ID は対応表で元に戻してから、ここでだけ文字列化する (ADR-0011 決定7)。 */
    RoutingResult.Failed toFailure(GraphFailure failure, ViaPlan plan) {
        return new RoutingResult.Failed(failure.kind(), switch (failure) {
            case GraphFailure.Process process -> process.reason();
            case GraphFailure.Moved moved -> "配線エンジンがノードの位置・寸法を変更した: "
                    + subject(describeNode(moved.node(), plan), "の") + moved.detail();
            case GraphFailure.MissingRoute missing -> "応答に" + subject(describeEdge(missing.edge(), plan), "の経路がない");
            case GraphFailure.DuplicatedRoute duplicated -> "応答に" + subject(describeEdge(duplicated.edge(), plan),
                    "の経路が " + duplicated.sections() + " つある");
            case GraphFailure.NonFinite nonFinite -> subject(describeEdge(nonFinite.edge(), plan),
                    "の経路に有限でない座標が含まれる: ") + nonFinite.message();
            case GraphFailure.NonOrthogonal nonOrthogonal -> subject(describeEdge(nonOrthogonal.edge(), plan),
                    "の経路が水平・垂直でない: ") + nonOrthogonal.points();
        });
    }

    /** 対象の説明に続く語を繋ぐ。番号で終わるときは読みやすさのため空白を置く (「区間 1 の」「必須点 0 (仮想要素) の」)。 */
    private static String subject(String described, String following) {
        boolean endsWithDigit = !described.isEmpty() && Character.isDigit(described.charAt(described.length() - 1));
        return described + (endsWithDigit ? " " : "") + following;
    }

    /** 内部 ID で示されたエッジ。区間なら「辺「V2」の区間 1」、元の辺なら「辺「F1」」。別名は出さない。 */
    private static String describeEdge(EdgeId internal, ViaPlan plan) {
        return plan.segmentOf(internal)
                .map(key -> "辺「" + key.edgeId().value() + "」の区間 " + key.index())
                .orElse("辺「" + internal.value() + "」");
    }

    /** 内部 ID で示されたノード。仮想要素なら「辺「V2」の必須点 0 (仮想要素)」、元の図形なら「ノード A」。 */
    private static String describeNode(NodeId internal, ViaPlan plan) {
        return plan.dummyOf(internal)
                .map(key -> "辺「" + key.edgeId().value() + "」の必須点 " + key.viaIndex() + " (仮想要素)")
                .orElse("ノード " + internal.value());
    }
}
