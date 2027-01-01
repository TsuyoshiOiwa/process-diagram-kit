package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.layout.ContainerSpec;
import io.github.tsuyoshioiwa.pdk.layout.EdgeLabelPattern;
import io.github.tsuyoshioiwa.pdk.layout.EdgeLabelPlacer;
import io.github.tsuyoshioiwa.pdk.layout.EdgeLabelResult;
import io.github.tsuyoshioiwa.pdk.layout.EdgeLabelSpec;
import io.github.tsuyoshioiwa.pdk.layout.EdgeSpec;
import io.github.tsuyoshioiwa.pdk.layout.LayoutDiagnostic;
import io.github.tsuyoshioiwa.pdk.layout.LayoutDiagnosticCode;
import io.github.tsuyoshioiwa.pdk.layout.LayoutInput;
import io.github.tsuyoshioiwa.pdk.layout.LayoutPosition;
import io.github.tsuyoshioiwa.pdk.layout.LayoutResult;
import io.github.tsuyoshioiwa.pdk.layout.LayoutSize;
import io.github.tsuyoshioiwa.pdk.layout.PlacedEdgeLabel;
import io.github.tsuyoshioiwa.pdk.layout.PointSpec;
import io.github.tsuyoshioiwa.pdk.layout.RoutingMode;
import io.github.tsuyoshioiwa.pdk.layout.ShapeKind;
import io.github.tsuyoshioiwa.pdk.layout.ShapeSpec;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.EdgeRouter;
import io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RouteWarning;
import io.github.tsuyoshioiwa.pdk.routing.RouteWarningKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ビルドの入口をプロセスなしで試験する (ADR-0022 決定2 の工程 3〜6、決定4、ADR-0023 決定4)。図形配置は本物の
 * {@code LayoutEngine} (入力は解決済み相当の {@code LayoutInput})、配線は偽の {@link EdgeRouter} (呼ばれた要求を記録し、
 * 呼び出し順に脚本化した応答を返す)、辺ラベル配置は本物の {@code EdgeLabelPlacer} を包んで呼び出し回数と点列を記録する
 * 境界で確認する。期待値は手計算で、本番コードから生成していない。
 *
 * <p>共通例 P1 (docs/plans/14-15-implementation-plan.md) を {@code LayoutInput} から組む。Pool P [200, 100, 400, 300]
 * (コンテナ、z = −100、左上 (200, 100))、注釈 N [650, 100, 60, 20] (z = −15、中心 (680, 110)、端点にならない)、Task T
 * [0, 200, 100, 60] と U [700, 200, 100, 60] (ともに z = 0、中心 (50, 230)、(750, 230))、余白は 4 (型の既定値は未決。仮置き)。
 * 未指定の接続方向は layout が決める: T から出る辺は T.EAST (100, 230)、U に入る辺は U.WEST (700, 230)、P に入る辺は
 * P.WEST (200, 250)。禁止領域は T が [-4, 196, 108, 68]、U が [696, 196, 108, 68]、N が [646, 96, 68, 28]。
 *
 * <p>flow-001 (AUTO、z = −10、T → P、障害物 {T, U})、flow-002 (FIXED、−20、T → U、折れ点 (400, 180)、{N, T, U})、
 * flow-003 (AUTO、−20、T → U、{N, T, U})、flow-004 (VIA、−15、T → U、必須点 (400, 230)、{T, U})。探索グループは
 * [flow-001, flow-004]、[flow-003] の 2 つ。
 *
 * <p>辺ラベルの期待値の由来は {@code EdgeLabelLayoutTest} と設計書「配置の計算」: 文字列「承認」をフォントサイズ 12、
 * 行高倍率 1 で置くと送り幅 24、行ボックスの高さ 12。水平線分 (中点 (mx, my)) の上側 (既定のパターン、間隔 4) なら
 * 領域は Rect(mx − 12, my − 16, 24, 12)。{@code AUTO} は最長線分 (同長なら始点に近い方) を選ぶ。
 */
class BuildPipelineTest {

    private static final String DIAGRAM = "D1";

    private static final String FLOW_001 = "flow-001";
    private static final String FLOW_002 = "flow-002";
    private static final String FLOW_003 = "flow-003";
    private static final String FLOW_004 = "flow-004";
    private static final String FLOW_005 = "flow-005";
    private static final String FLOW_006 = "flow-006";
    private static final String FLOW_007 = "flow-007";
    /** 入力にない辺 ID (入力の検査の試験だけが使う)。 */
    private static final String FLOW_009 = "flow-009";

    private static final String P = "P";
    private static final String N = "N";
    private static final String T = "T";
    private static final String U = "U";

    private static final String INTRUSION = "FIXED_FORBIDDEN_AREA_INTRUSION";
    private static final String DIRECTION_MISMATCH = "FIXED_DIRECTION_MISMATCH";
    private static final String DIAGONAL = "EDGE_LABEL_DIAGONAL_SEGMENT";
    private static final String INSUFFICIENT = "EDGE_LABEL_INSUFFICIENT_SPACE";
    private static final String NO_SEGMENT = "EDGE_LABEL_NO_USABLE_SEGMENT";

    private static final String REVISIT_REASON = "辺「flow-004」が Point[x=250.0, y=60.0] を再訪する (初回は必須点 0、再訪は区間 2)";
    private static final String TIMEOUT_REASON = "配線処理がタイムアウトしました。";
    private static final String NO_ROUTE_REASON = "経路が返らない";

    /** 診断の比較に使う要約 (重大度、工程、コード、対象)。文言は各パッケージのものなので、ここでは比較しない。 */
    private record D(Severity severity, Phase phase, String code, List<String> targetIds) {

        static D error(Phase phase, String code, String... targets) {
            return new D(Severity.ERROR, phase, code, List.of(targets));
        }

        static D warning(Phase phase, String code, String... targets) {
            return new D(Severity.WARNING, phase, code, List.of(targets));
        }

        static D of(BuildDiagnostic diagnostic) {
            return new D(diagnostic.severity(), diagnostic.phase(), diagnostic.code(), diagnostic.targetIds());
        }

        static List<D> all(List<BuildDiagnostic> diagnostics) {
            assertTrue(diagnostics.stream().noneMatch(d -> d.message().isBlank()), "文言は空白でない");
            return diagnostics.stream().map(D::of).toList();
        }
    }

    /** 偽のルーター。呼ばれた要求を記録し、呼び出し順に脚本の応答を返す。脚本を使い切った後に呼ばれたら失敗させる。 */
    private static final class FakeRouter implements EdgeRouter {

        private final List<RoutingRequest> requests = new ArrayList<>();
        private final List<Function<RoutingRequest, RoutingResult>> script;

        @SafeVarargs
        FakeRouter(Function<RoutingRequest, RoutingResult>... steps) {
            this.script = List.of(steps);
        }

        @Override
        public RoutingResult route(RoutingRequest request) {
            int call = requests.size();
            requests.add(request);
            if (call >= script.size()) {
                throw new AssertionError((call + 1) + " 回目の呼び出しはないはず (辺 " + edgeIds(request) + ")");
            }
            return script.get(call).apply(request);
        }

        int calls() {
            return requests.size();
        }

        /** 呼ばれた要求ごとの辺 ID の列。 */
        List<List<String>> calledEdgeIds() {
            return requests.stream().map(BuildPipelineTest::edgeIds).toList();
        }
    }

    /**
     * 辺ラベル配置の境界。本物の {@code EdgeLabelPlacer} で配置し、渡された入力を記録する。{@code overrides} に辺 ID が
     * あればその関数の結果を返す (不成立や別の辺の結果を再現するため)。
     */
    private static final class RecordingLabeler implements EdgeLabeler {

        private final List<EdgeLabelSpec> specs = new ArrayList<>();
        private final Map<String, Function<EdgeLabelSpec, EdgeLabelResult>> overrides = new HashMap<>();
        private final EdgeLabeler real = new EdgeLabelPlacer()::place;

        @Override
        public EdgeLabelResult place(EdgeLabelSpec spec) {
            specs.add(spec);
            Function<EdgeLabelSpec, EdgeLabelResult> override = overrides.get(spec.edgeId());
            return override == null ? real.place(spec) : override.apply(spec);
        }

        List<String> edgeIds() {
            return specs.stream().map(EdgeLabelSpec::edgeId).toList();
        }

        RecordingLabeler failWith(String edgeId, LayoutDiagnosticCode code) {
            overrides.put(edgeId, spec -> new EdgeLabelResult(edgeId, null, List.of(),
                    new LayoutDiagnostic(code, edgeId, "辺ラベルを配置しない (" + code + ")")));
            return this;
        }
    }

    // ---------------------------------------------------------------- テストデータ (P1 を LayoutInput から組む)

    private static LayoutPosition.Absolute abs(double x, double y) {
        return new LayoutPosition.Absolute(new Point(x, y));
    }

    private static ContainerSpec pool() {
        return new ContainerSpec(P, null, abs(200, 100), new LayoutSize(400, 300));
    }

    private static ShapeSpec rectangle(String id, double centerX, double centerY, double width, double height) {
        return new ShapeSpec(id, null, abs(centerX, centerY), ShapeKind.RECTANGLE, new LayoutSize(width, height));
    }

    private static List<PointSpec> points(List<Point> points) {
        return points.stream().map(p -> new PointSpec(null, abs(p.x(), p.y()))).toList();
    }

    private static EdgeSpec auto(String id, String from, String to) {
        return new EdgeSpec(id, from, to, null, null, RoutingMode.AUTO, List.of());
    }

    private static EdgeSpec via(String id, String from, String to, Point... points) {
        return new EdgeSpec(id, from, to, null, null, RoutingMode.VIA, points(List.of(points)));
    }

    private static EdgeSpec fixed(String id, String from, String to, List<Point> points) {
        return new EdgeSpec(id, from, to, null, null, RoutingMode.FIXED, points(points));
    }

    private static EdgeSpec flow001() {
        return auto(FLOW_001, T, P);                                          // z = −10 → {T, U}
    }

    private static EdgeSpec flow002Fixed() {
        return fixed(FLOW_002, T, U, List.of(new Point(400, 180)));           // z = −20 → {N, T, U}
    }

    private static EdgeSpec flow003() {
        return auto(FLOW_003, T, U);                                          // z = −20 → {N, T, U}
    }

    private static EdgeSpec flow004Via() {
        return via(FLOW_004, T, U, new Point(400, 230));                      // z = −15 → {T, U} (P の内部を通る)
    }

    private static EdgeSpec flow005() {
        return auto(FLOW_005, U, T);                                          // z = −20 → {N, T, U}
    }

    private static EdgeSpec flow006() {
        return auto(FLOW_006, T, U);                                          // z = 10 → {} (すべて通過可能)
    }

    private static EdgeSpec flow007() {
        return auto(FLOW_007, U, T);                                          // z = 10 → {}
    }

    /** P1 の図形 (Pool・注釈・Task 2 つ) と辺。 */
    private static LayoutInput p1(List<EdgeSpec> edges) {
        return new LayoutInput(
                List.of(pool()),
                List.of(rectangle(N, 680, 110, 60, 20), rectangle(T, 50, 230, 100, 60), rectangle(U, 750, 230, 100, 60)),
                edges);
    }

    /** P1 の配置結果が手計算どおりであることの前提。 */
    private static void assertP1Placed(LayoutResult layout) {
        assertEquals(List.of(), layout.diagnostics(), "前提: P1 は配置診断なし");
        assertEquals(new Rect(200, 100, 400, 300), layout.containers().get(0).bounds());
        assertEquals(List.of(N, T, U), layout.shapes().stream().map(s -> s.id()).toList());
        assertEquals(new Rect(650, 100, 60, 20), layout.shapes().get(0).bounds());
        assertEquals(new Rect(0, 200, 100, 60), layout.shapes().get(1).bounds());
        assertEquals(new Rect(700, 200, 100, 60), layout.shapes().get(2).bounds());
    }

    /** P1 の出現の z。呼び出し側が追加の出現を渡せるようにする。 */
    private static Map<String, Integer> shapeZ(Object... extra) {
        Map<String, Integer> z = new LinkedHashMap<>();
        z.put(P, -100);
        z.put(N, -15);
        z.put(T, 0);
        z.put(U, 0);
        for (int i = 0; i < extra.length; i += 2) {
            z.put((String) extra[i], (Integer) extra[i + 1]);
        }
        return z;
    }

    /** 余白は 4 (型の既定値は未決。仮置き)。 */
    private static Map<String, Double> margins(Set<String> ids) {
        Map<String, Double> margins = new LinkedHashMap<>();
        for (String id : ids) {
            margins.put(id, 4.0);
        }
        return margins;
    }

    /** 辺 ID → z を順に組む。 */
    private static Map<String, Integer> z(Object... pairs) {
        Map<String, Integer> z = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            z.put((String) pairs[i], (Integer) pairs[i + 1]);
        }
        return z;
    }

    private static Map<String, Integer> p1EdgeZ() {
        return z(FLOW_001, -10, FLOW_002, -20, FLOW_003, -20, FLOW_004, -15);
    }

    /** 辺ラベルの条件。既定は「承認」、フォントサイズ 12、行高倍率 1、折り返しなし、既定のパターン。 */
    private static EdgeLabelCondition label() {
        return label("承認", EdgeLabelPattern.DEFAULT);
    }

    private static EdgeLabelCondition label(String text, EdgeLabelPattern pattern) {
        return new EdgeLabelCondition(text, 12, 1, null, pattern);
    }

    /** 辺 ID → 辺ラベルの条件を順に組む (すべて既定の条件)。 */
    private static Map<String, EdgeLabelCondition> labels(String... edgeIds) {
        Map<String, EdgeLabelCondition> labels = new LinkedHashMap<>();
        for (String edgeId : edgeIds) {
            labels.put(edgeId, label());
        }
        return labels;
    }

    private static BuildInput input(LayoutInput layout, Map<String, Integer> shapeZ, Map<String, Integer> edgeZ,
                                    Map<String, EdgeLabelCondition> labels, EdgeRouter router, EdgeLabeler labeler) {
        return new BuildInput(DIAGRAM, layout, shapeZ, margins(shapeZ.keySet()), edgeZ, labels, router, labeler);
    }

    private static BuildInput p1Input(List<EdgeSpec> edges, Map<String, Integer> edgeZ,
                                      Map<String, EdgeLabelCondition> labels, EdgeRouter router, EdgeLabeler labeler) {
        return input(p1(edges), shapeZ(), edgeZ, labels, router, labeler);
    }

    private static BuildInput p1Input(Map<String, EdgeLabelCondition> labels, EdgeRouter router, EdgeLabeler labeler) {
        return p1Input(List.of(flow001(), flow002Fixed(), flow003(), flow004Via()), p1EdgeZ(), labels, router, labeler);
    }

    /** P1 の探索辺の経路。T.EAST (100, 230) から出て U.WEST (700, 230)・P.WEST (200, 250) で終わる直交経路。 */
    private static final Polyline ROUTE_001 = Polyline.of(new Point(100, 230), new Point(100, 180),
            new Point(200, 180), new Point(200, 250));
    private static final Polyline ROUTE_003 = Polyline.of(new Point(100, 230), new Point(700, 230));
    /** flow-004 の必須点 (400, 230) を通る。 */
    private static final Polyline ROUTE_004 = Polyline.of(new Point(100, 230), new Point(400, 230),
            new Point(400, 300), new Point(700, 300), new Point(700, 230));
    /** 検査済み FIXED の確定経路 (元の点列。始点・折れ点・終点)。 */
    private static final List<Point> FLOW_002_ROUTE = List.of(new Point(100, 230), new Point(400, 180), new Point(700, 230));

    /** P1 の探索グループ ([flow-001, flow-004]、[flow-003]) に、要求の各辺を警告なしの成功として要求の順に返す。 */
    private static FakeRouter p1Router() {
        Map<EdgeId, Polyline> routes = new LinkedHashMap<>();
        routes.put(new EdgeId(FLOW_001), ROUTE_001);
        routes.put(new EdgeId(FLOW_003), ROUTE_003);
        routes.put(new EdgeId(FLOW_004), ROUTE_004);
        return new FakeRouter(allRouted(routes), allRouted(routes));
    }

    /** 要求の各辺を警告なしの成功として、要求の順に返す。経路は {@code routes} から辺 ID で引く。 */
    private static Function<RoutingRequest, RoutingResult> allRouted(Map<EdgeId, Polyline> routes) {
        return request -> completed(request.edges().stream()
                .map(edge -> (RouteResult) new RouteResult.Routed(edge.edgeId(), routes.get(edge.edgeId())))
                .toList());
    }

    /** 呼び出しにかかわらず固定の応答を返す。 */
    private static Function<RoutingRequest, RoutingResult> returns(RoutingResult response) {
        return request -> response;
    }

    private static RoutingResult.Completed completed(List<RouteResult> results) {
        return new RoutingResult.Completed(results);
    }

    private static RoutingResult.Completed completed(RouteResult... results) {
        return completed(List.of(results));
    }

    private static RouteResult.Routed routed(String edgeId, Polyline route, RouteWarning... warnings) {
        return new RouteResult.Routed(new EdgeId(edgeId), route, List.of(warnings));
    }

    private static RouteResult.Failed failed(String edgeId, RouteFailureKind kind, String reason) {
        return new RouteResult.Failed(new EdgeId(edgeId), kind, reason);
    }

    private static RoutingResult.Failed graphFailed(RoutingFailureKind kind) {
        return new RoutingResult.Failed(kind, TIMEOUT_REASON);
    }

    private static RouteWarning warning(String edgeId, RouteWarningKind kind, String reason) {
        return new RouteWarning(new EdgeId(edgeId), kind, reason);
    }

    private static List<String> edgeIds(RoutingRequest request) {
        return request.edges().stream().map(edge -> edge.edgeId().value()).toList();
    }

    private static List<String> edgeIds(Map<EdgeId, ?> routes) {
        return routes.keySet().stream().map(EdgeId::value).toList();
    }

    // ---------------------------------------------------------------- 受入 1. 配置での停止と警告のみでの続行

    @Test
    void 図形2件の配置失敗で全配置診断を返し_配線計画もFIXED検査も探索も辺ラベル配置も呼ばない() {
        // X は親 nope が配置されていない (UNKNOWN_PARENT)、Y は寸法 0 (INVALID_SIZE)。ほかの要素は成立する
        LayoutInput layout = new LayoutInput(
                List.of(pool()),
                List.of(rectangle(N, 680, 110, 60, 20), rectangle(T, 50, 230, 100, 60), rectangle(U, 750, 230, 100, 60),
                        new ShapeSpec("X", "nope", new LayoutPosition.Grid(1, 1), ShapeKind.RECTANGLE, new LayoutSize(100, 60)),
                        rectangle("Y", 50, 230, 0, 0)),
                List.of(flow001(), flow002Fixed(), flow003(), flow004Via()));
        FakeRouter router = new FakeRouter();
        RecordingLabeler labeler = new RecordingLabeler();

        BuildResult result = BuildPipeline.run(input(layout, shapeZ("X", 0, "Y", 0), p1EdgeZ(),
                labels(FLOW_001, FLOW_002, FLOW_003, FLOW_004), router, labeler));

        // 配置診断は 2 件とも返る (文言は layout のもの)。整列は targetIds で X < Y
        assertEquals(List.of(
                new BuildDiagnostic(Severity.ERROR, Phase.LAYOUT, "UNKNOWN_PARENT", List.of("X"),
                        "親 `nope` が配置されていないため配置しない"),
                new BuildDiagnostic(Severity.ERROR, Phase.LAYOUT, "INVALID_SIZE", List.of("Y"),
                        "寸法は 0 より大きい必要があるため配置しない (幅 0.0、高さ 0.0)")), result.diagnostics());
        assertTrue(result.hasErrors());
        // 配置に成功した要素だけで後続へ進まない。FIXED 検査・探索・辺ラベル配置は呼ばれない
        assertEquals(0, router.calls(), "探索は 0 回");
        assertEquals(List.of(), labeler.edgeIds(), "辺ラベル配置は 0 回");
        assertEquals(Map.of(), result.routes(), "確定経路は公開しない");
        assertEquals(Map.of(), result.labels(), "辺ラベルは公開しない");
        // 配置結果は診断つきで持つ (配置に失敗した要素は含まれない)
        assertEquals(2, result.layout().diagnostics().size());
        assertEquals(List.of(N, T, U), result.layout().shapes().stream().map(s -> s.id()).toList());
    }

    @Test
    void FIXEDのERRORで探索0回_辺ラベル0回_配置診断はなくFIXED検査の診断だけを返す() {
        // flow-002 の接続元で SOUTH を明示するが、経路は T.SOUTH (50, 260) から右上へ出る → 方向の矛盾 (F04 相当)。
        // 経路は T の帯の中を右へ抜けるので T への侵入警告も出る (出口規則は外向きの退出だけを許す)
        EdgeSpec mismatch = new EdgeSpec(FLOW_002, T, U, Side.SOUTH, null, RoutingMode.FIXED, points(List.of(new Point(400, 180))));
        FakeRouter router = new FakeRouter();
        RecordingLabeler labeler = new RecordingLabeler();

        BuildResult result = BuildPipeline.run(p1Input(List.of(flow001(), mismatch, flow003(), flow004Via()), p1EdgeZ(),
                labels(FLOW_001, FLOW_002, FLOW_003, FLOW_004), router, labeler));

        assertEquals(0, router.calls(), "FIXED の ERROR なら外部プロセスを起動しない (探索 0 回)");
        assertEquals(List.of(), labeler.edgeIds(), "辺ラベル配置は 0 回");
        assertP1Placed(result.layout());
        assertEquals(List.of(
                D.error(Phase.FIXED_VALIDATION, DIRECTION_MISMATCH, FLOW_002),
                D.warning(Phase.FIXED_VALIDATION, INTRUSION, FLOW_002, T)), D.all(result.diagnostics()),
                "整列後は ERROR が先。配置 (LAYOUT) の診断はない");
        assertTrue(result.hasErrors());
        assertEquals(Map.of(), result.routes());
        assertEquals(Map.of(), result.labels());
    }

    @Test
    void 警告だけなら次工程へ進み_経路とラベルを公開する_FIXED侵入_VIAの警告_辺ラベルの不足() {
        // flow-002 は N の本体と P の内部を横切る (侵入警告。P は通過可能なので警告にならない)
        EdgeSpec crossing = fixed(FLOW_002, T, U, List.of(new Point(680, 110), new Point(680, 230)));
        // flow-003 のラベルは終点側の最後の線分 (10 px) に置くので不足警告になる
        Map<String, EdgeLabelCondition> labels = new LinkedHashMap<>();
        labels.put(FLOW_001, label());
        labels.put(FLOW_002, label());
        labels.put(FLOW_003, label("承認", new EdgeLabelPattern(EdgeLabelPattern.Selection.LAST,
                EdgeLabelPattern.Horizontal.ABOVE, EdgeLabelPattern.Vertical.RIGHT, 4)));
        labels.put(FLOW_004, label());
        Polyline route003 = Polyline.of(new Point(100, 230), new Point(690, 230), new Point(700, 230));
        Map<EdgeId, Polyline> routes = new LinkedHashMap<>();
        routes.put(new EdgeId(FLOW_001), ROUTE_001);
        routes.put(new EdgeId(FLOW_003), route003);
        routes.put(new EdgeId(FLOW_004), ROUTE_004);
        FakeRouter router = new FakeRouter(
                request -> completed(routed(FLOW_001, ROUTE_001),
                        routed(FLOW_004, ROUTE_004, warning(FLOW_004, RouteWarningKind.REVISIT, REVISIT_REASON))),
                allRouted(routes));
        RecordingLabeler labeler = new RecordingLabeler();

        BuildResult result = BuildPipeline.run(p1Input(List.of(flow001(), crossing, flow003(), flow004Via()), p1EdgeZ(),
                labels, router, labeler));

        assertEquals(List.of(List.of(FLOW_001, FLOW_004), List.of(FLOW_003)), router.calledEdgeIds(), "探索は 2 回");
        assertEquals(List.of(FLOW_001, FLOW_002, FLOW_003, FLOW_004), labeler.edgeIds(), "辺ラベル配置は 4 回 (辺 ID 順)");
        assertFalse(result.hasErrors(), "警告だけなので続行できる");
        // 整列後は工程順 (FIXED_VALIDATION → ROUTING → EDGE_LABEL_LAYOUT)、同じ工程なら targetIds の辞書順
        assertEquals(List.of(
                D.warning(Phase.FIXED_VALIDATION, INTRUSION, FLOW_002, N),
                D.warning(Phase.ROUTING, "REVISIT", FLOW_004),
                D.warning(Phase.EDGE_LABEL_LAYOUT, DIAGONAL, FLOW_002),
                D.warning(Phase.EDGE_LABEL_LAYOUT, INSUFFICIENT, FLOW_003)), D.all(result.diagnostics()));
        assertEquals(REVISIT_REASON, result.diagnostics().get(1).message(), "文言は routing のものを引き継ぐ");
        // 経路は FIXED の元の点列とルーターの点列。ラベルは 4 辺とも配置できた (警告でも配置は続行)
        assertEquals(List.of(FLOW_001, FLOW_002, FLOW_003, FLOW_004), edgeIds(result.routes()));
        assertEquals(List.of(new Point(100, 230), new Point(680, 110), new Point(680, 230), new Point(700, 230)),
                result.routes().get(new EdgeId(FLOW_002)).points());
        assertSame(ROUTE_001, result.routes().get(new EdgeId(FLOW_001)));
        assertSame(ROUTE_004, result.routes().get(new EdgeId(FLOW_004)));
        assertSame(route003, result.routes().get(new EdgeId(FLOW_003)));
        assertEquals(List.of(FLOW_001, FLOW_002, FLOW_003, FLOW_004), edgeIds(result.labels()));
        // flow-003 のラベルは索引 1 (長さ 10) の中点 (695, 230) の上: Rect(683, 214, 24, 12)
        assertEquals(1, result.labels().get(new EdgeId(FLOW_003)).segmentIndex());
        assertEquals(new Rect(683, 214, 24, 12), result.labels().get(new EdgeId(FLOW_003)).area());
    }

    // ---------------------------------------------------------------- 受入 2. 配線の失敗と成功時のラベル

    /** P2 の図。P1 に flow-005 (z = −20)、flow-006・flow-007 (z = 10) を加える。探索グループは 3 つ。 */
    private static BuildInput p2Input(Map<String, EdgeLabelCondition> labels, EdgeRouter router, EdgeLabeler labeler) {
        return p1Input(List.of(flow001(), flow002Fixed(), flow003(), flow004Via(), flow005(), flow006(), flow007()),
                z(FLOW_001, -10, FLOW_002, -20, FLOW_003, -20, FLOW_004, -15, FLOW_005, -20, FLOW_006, 10, FLOW_007, 10),
                labels, router, labeler);
    }

    @Test
    void 共通例P2_辺失敗とグラフ失敗で辺ラベル配置は0回_整列後はTIMEOUT_NO_ROUTE_REVISIT_経路とラベルは公開しない() {
        FakeRouter router = new FakeRouter(
                // 要求 1 [flow-001, flow-004]: flow-001 は警告つきで成功、flow-004 だけ NO_ROUTE
                returns(completed(
                        routed(FLOW_001, ROUTE_001, warning(FLOW_001, RouteWarningKind.REVISIT, REVISIT_REASON)),
                        failed(FLOW_004, RouteFailureKind.NO_ROUTE, NO_ROUTE_REASON))),
                // 要求 2 [flow-003, flow-005]: グラフ全体が TIMEOUT。要求 3 は未実行 (脚本にないので呼ばれれば失敗する)
                returns(graphFailed(RoutingFailureKind.TIMEOUT)));
        RecordingLabeler labeler = new RecordingLabeler();

        BuildResult result = BuildPipeline.run(p2Input(labels(FLOW_001, FLOW_003, FLOW_004, FLOW_005), router, labeler));

        assertEquals(List.of(List.of(FLOW_001, FLOW_004), List.of(FLOW_003, FLOW_005)), router.calledEdgeIds(),
                "呼び出しは 2 回 (要求 3 は呼ばれない)");
        assertEquals(List.of(), labeler.edgeIds(), "辺ラベル配置は開始しない");
        assertEquals(List.of(
                D.error(Phase.ROUTING, "TIMEOUT", FLOW_003, FLOW_005),
                D.error(Phase.ROUTING, "NO_ROUTE", FLOW_004),
                D.warning(Phase.ROUTING, "REVISIT", FLOW_001)), D.all(result.diagnostics()),
                "整列後は TIMEOUT、NO_ROUTE、REVISIT (ADR-0023 決定4)。先行する WARNING は保持する");
        assertEquals(TIMEOUT_REASON, result.diagnostics().get(0).message(), "グラフ全体の失敗は 1 件で文言は routing のもの");
        assertEquals(List.of("TIMEOUT", "NO_ROUTE"), result.diagnostics().stream().filter(BuildDiagnostic::isError)
                .map(BuildDiagnostic::code).toList(), "ERROR は 2 件");
        assertTrue(result.hasErrors());
        assertEquals(Map.of(), result.routes(), "成功した flow-001 も含めて確定経路は公開しない");
        assertEquals(Map.of(), result.labels());
    }

    @Test
    void 辺失敗だけでもグラフ失敗だけでも辺ラベル配置は0回() {
        Map<EdgeId, Polyline> routes = new LinkedHashMap<>();
        routes.put(new EdgeId(FLOW_001), ROUTE_001);
        routes.put(new EdgeId(FLOW_003), ROUTE_003);
        routes.put(new EdgeId(FLOW_004), ROUTE_004);
        // 辺失敗だけ: 全グループを実行するが、辺ラベル配置の前に止まる
        FakeRouter edgeFailure = new FakeRouter(
                returns(completed(routed(FLOW_001, ROUTE_001), failed(FLOW_004, RouteFailureKind.NO_ROUTE, NO_ROUTE_REASON))),
                allRouted(routes));
        RecordingLabeler labeler = new RecordingLabeler();
        BuildResult edgeFailed = BuildPipeline.run(p1Input(labels(FLOW_001, FLOW_003, FLOW_004), edgeFailure, labeler));

        assertEquals(2, edgeFailure.calls(), "辺失敗だけなら最後のグループまで実行する");
        assertEquals(List.of(), labeler.edgeIds(), "辺ラベル配置は 0 回");
        assertEquals(List.of(D.error(Phase.ROUTING, "NO_ROUTE", FLOW_004)), D.all(edgeFailed.diagnostics()));
        assertTrue(edgeFailed.hasErrors());
        assertEquals(Map.of(), edgeFailed.routes());
        assertEquals(Map.of(), edgeFailed.labels());

        // グラフ全体の失敗: 1 回で中断し、辺ラベル配置は 0 回
        FakeRouter graphFailure = new FakeRouter(returns(graphFailed(RoutingFailureKind.TIMEOUT)));
        RecordingLabeler labeler2 = new RecordingLabeler();
        BuildResult graphFailed = BuildPipeline.run(p1Input(labels(FLOW_001, FLOW_003, FLOW_004), graphFailure, labeler2));

        assertEquals(1, graphFailure.calls());
        assertEquals(List.of(), labeler2.edgeIds(), "辺ラベル配置は 0 回");
        assertEquals(List.of(D.error(Phase.ROUTING, "TIMEOUT", FLOW_001, FLOW_004)), D.all(graphFailed.diagnostics()));
        assertEquals(Map.of(), graphFailed.routes());
        assertEquals(Map.of(), graphFailed.labels());
    }

    @Test
    void 成功時はAUTO_VIA_FIXEDいずれのラベルも確定経路で計算する_点列はルーターの経路と元の点列と同一() {
        FakeRouter router = p1Router();
        RecordingLabeler labeler = new RecordingLabeler();

        BuildResult result = BuildPipeline.run(p1Input(labels(FLOW_001, FLOW_002, FLOW_003, FLOW_004), router, labeler));

        assertP1Placed(result.layout());
        assertEquals(2, router.calls());
        assertEquals(List.of(FLOW_001, FLOW_002, FLOW_003, FLOW_004), labeler.edgeIds(), "ラベル付きの辺を辺 ID 順に 1 回ずつ");
        assertFalse(result.hasErrors());
        // flow-002 は斜線の線分に置くので斜線の警告だけ (配置は続行)
        assertEquals(List.of(D.warning(Phase.EDGE_LABEL_LAYOUT, DIAGONAL, FLOW_002)), D.all(result.diagnostics()));

        // 辺ラベルに渡る点列 = 確定経路。FIXED は元の点列 (始点・折れ点・終点)、AUTO・VIA はルーターの返した経路と同一
        Map<EdgeId, Polyline> routes = result.routes();
        assertEquals(List.of(FLOW_001, FLOW_002, FLOW_003, FLOW_004), edgeIds(routes));
        assertEquals(FLOW_002_ROUTE, routes.get(new EdgeId(FLOW_002)).points(), "FIXED の経路は元の点列 (補正しない)");
        assertSame(ROUTE_001, routes.get(new EdgeId(FLOW_001)));
        assertSame(ROUTE_003, routes.get(new EdgeId(FLOW_003)));
        assertSame(ROUTE_004, routes.get(new EdgeId(FLOW_004)));
        for (EdgeLabelSpec spec : labeler.specs) {
            EdgeId id = new EdgeId(spec.edgeId());
            assertEquals(routes.get(id).points(), spec.route(), spec.edgeId() + " は自分の確定経路");
            for (int i = 0; i < spec.route().size(); i++) {
                assertSame(routes.get(id).points().get(i), spec.route().get(i), "点は同じインスタンス");
            }
            assertEquals("承認", spec.text());
        }
        assertEquals(FLOW_002_ROUTE, labeler.specs.get(1).route(), "FIXED のラベルは元の点列で計算する");

        // 配置位置の期待値 (手計算)。AUTO は最長線分 (同長なら始点に近い方)
        assertEquals(1, result.labels().get(new EdgeId(FLOW_001)).segmentIndex());   // 50, 100, 70 → 索引 1、中点 (150, 180)
        assertEquals(new Rect(138, 164, 24, 12), result.labels().get(new EdgeId(FLOW_001)).area());
        assertEquals(0, result.labels().get(new EdgeId(FLOW_002)).segmentIndex());   // 同長の斜線 2 つ → 索引 0、中点 (250, 205)
        assertEquals(new Rect(238, 189, 24, 12), result.labels().get(new EdgeId(FLOW_002)).area());
        assertEquals(0, result.labels().get(new EdgeId(FLOW_003)).segmentIndex());   // 中点 (400, 230)
        assertEquals(new Rect(388, 214, 24, 12), result.labels().get(new EdgeId(FLOW_003)).area());
        assertEquals(0, result.labels().get(new EdgeId(FLOW_004)).segmentIndex());   // 300, 70, 300, 70 → 索引 0、中点 (250, 230)
        assertEquals(new Rect(238, 214, 24, 12), result.labels().get(new EdgeId(FLOW_004)).area());
    }

    @Test
    void 経路は配置済みの全辺を過不足なく辺ID順に持つ_ラベルは配置できた辺だけ() {
        FakeRouter router = p1Router();
        RecordingLabeler labeler = new RecordingLabeler();

        BuildResult result = BuildPipeline.run(p1Input(labels(FLOW_002, FLOW_004), router, labeler));

        // 経路の写像のキー = 配置済みの全辺 ID (FIXED を探索結果の不足として扱わない。二重登録もない)
        assertEquals(result.layout().edges().size(), result.routes().size());
        assertEquals(result.layout().edges().stream().map(e -> new EdgeId(e.id())).toList(),
                List.copyOf(result.routes().keySet()));
        assertEquals(List.of(FLOW_001, FLOW_002, FLOW_003, FLOW_004), edgeIds(result.routes()), "辺 ID の辞書順");
        assertEquals(List.of(FLOW_002, FLOW_004), edgeIds(result.labels()), "ラベル付きの辺だけ");
        assertEquals(List.of(FLOW_002, FLOW_004), labeler.edgeIds());
    }

    @Test
    void 辺ラベルの不成立はERRORで_他の辺は配置を続けるが_経路とラベルは公開しない() {
        FakeRouter router = p1Router();
        RecordingLabeler labeler = new RecordingLabeler().failWith(FLOW_003, LayoutDiagnosticCode.FONT_UNAVAILABLE);

        BuildResult result = BuildPipeline.run(p1Input(labels(FLOW_002, FLOW_003, FLOW_004), router, labeler));

        assertEquals(List.of(FLOW_002, FLOW_003, FLOW_004), labeler.edgeIds(),
                "不成立の辺があっても検出できる診断をすべて集める (他の辺も配置する)");
        assertEquals(List.of(
                D.error(Phase.EDGE_LABEL_LAYOUT, "FONT_UNAVAILABLE", FLOW_003),
                D.warning(Phase.EDGE_LABEL_LAYOUT, DIAGONAL, FLOW_002)), D.all(result.diagnostics()),
                "不成立は 図形配置 (LAYOUT) と分けて EDGE_LABEL_LAYOUT の ERROR にする");
        assertEquals("辺ラベルを配置しない (FONT_UNAVAILABLE)", result.diagnostics().get(0).message(), "文言は layout のもの");
        assertTrue(result.hasErrors());
        assertEquals(Map.of(), result.routes(), "辺ラベルの不成立でも Scene へ進まないので経路は公開しない");
        assertEquals(Map.of(), result.labels());
    }

    @Test
    void 配置可能な線分がない辺はラベルを持たず警告だけ_経路は公開する() {
        // 長さ 0 の経路 (通常は届かない入力) をルーターが返したことにして、EDGE_LABEL_NO_USABLE_SEGMENT を再現する
        Polyline degenerate = Polyline.of(new Point(100, 230), new Point(100, 230));
        Map<EdgeId, Polyline> routes = new LinkedHashMap<>();
        routes.put(new EdgeId(FLOW_001), ROUTE_001);
        routes.put(new EdgeId(FLOW_003), degenerate);
        routes.put(new EdgeId(FLOW_004), ROUTE_004);
        FakeRouter router = new FakeRouter(allRouted(routes), allRouted(routes));
        RecordingLabeler labeler = new RecordingLabeler();

        BuildResult result = BuildPipeline.run(p1Input(labels(FLOW_003), router, labeler));

        assertEquals(List.of(FLOW_003), labeler.edgeIds());
        assertEquals(List.of(D.warning(Phase.EDGE_LABEL_LAYOUT, NO_SEGMENT, FLOW_003)), D.all(result.diagnostics()));
        assertFalse(result.hasErrors(), "配置できなくても警告 (配置した上での注意) なので続行できる");
        assertEquals(List.of(FLOW_001, FLOW_002, FLOW_003, FLOW_004), edgeIds(result.routes()), "経路は公開する");
        assertSame(degenerate, result.routes().get(new EdgeId(FLOW_003)));
        assertEquals(Map.of(), result.labels(), "配置できなかった辺はラベルを持たない");
    }

    // ---------------------------------------------------------------- 受入 3. 辺なし・FIXED のみ・ラベルなし・文言の変更

    @Test
    void 辺なしは全工程を素通りする_探索も辺ラベル配置も呼ばない() {
        FakeRouter router = new FakeRouter();
        RecordingLabeler labeler = new RecordingLabeler();
        BuildInput input = p1Input(List.of(), Map.of(), Map.of(), router, labeler);

        BuildResult result = BuildPipeline.run(input);

        assertP1Placed(result.layout());
        assertEquals(0, router.calls());
        assertEquals(List.of(), labeler.edgeIds());
        assertEquals(List.of(), result.diagnostics());
        assertFalse(result.hasErrors());
        assertEquals(Map.of(), result.routes());
        assertEquals(Map.of(), result.labels());
        assertSame(input, result.input(), "元モデルとの対応は入力をそのまま渡す");
    }

    @Test
    void FIXEDだけは探索0回でラベルは配置される() {
        FakeRouter router = new FakeRouter();
        RecordingLabeler labeler = new RecordingLabeler();

        BuildResult result = BuildPipeline.run(p1Input(List.of(flow002Fixed()), z(FLOW_002, -20),
                labels(FLOW_002), router, labeler));

        assertEquals(0, router.calls(), "自動配線の対象がなければルーターを呼ばない");
        assertEquals(List.of(FLOW_002), labeler.edgeIds());
        assertEquals(FLOW_002_ROUTE, labeler.specs.get(0).route(), "FIXED のラベルは元の点列で計算する");
        assertEquals(List.of(D.warning(Phase.EDGE_LABEL_LAYOUT, DIAGONAL, FLOW_002)), D.all(result.diagnostics()));
        assertFalse(result.hasErrors());
        assertEquals(List.of(FLOW_002), edgeIds(result.routes()));
        assertEquals(FLOW_002_ROUTE, result.routes().get(new EdgeId(FLOW_002)).points());
        assertEquals(List.of(FLOW_002), edgeIds(result.labels()));
    }

    @Test
    void ラベルなければ辺ラベル配置は0回_経路は全辺分返る() {
        FakeRouter router = p1Router();
        RecordingLabeler labeler = new RecordingLabeler();

        BuildResult result = BuildPipeline.run(p1Input(Map.of(), router, labeler));

        assertEquals(2, router.calls());
        assertEquals(List.of(), labeler.edgeIds(), "ラベル付きの辺がなければ呼ばない");
        assertEquals(List.of(), result.diagnostics(), "斜線の FIXED にラベルがなければ警告もない");
        assertFalse(result.hasErrors());
        assertEquals(List.of(FLOW_001, FLOW_002, FLOW_003, FLOW_004), edgeIds(result.routes()));
        assertEquals(Map.of(), result.labels());
    }

    @Test
    void ラベルの文字列を変えてもLayoutResultと配線要求は変わらない() {
        String longText = "承".repeat(60);   // 60 字 × 12 px = 720 px
        FakeRouter shortRouter = p1Router();
        FakeRouter longRouter = p1Router();
        RecordingLabeler shortLabeler = new RecordingLabeler();
        RecordingLabeler longLabeler = new RecordingLabeler();

        BuildResult shortResult = BuildPipeline.run(p1Input(labels(FLOW_001, FLOW_003), shortRouter, shortLabeler));
        Map<String, EdgeLabelCondition> longLabels = new LinkedHashMap<>();
        longLabels.put(FLOW_001, label(longText, EdgeLabelPattern.DEFAULT));
        longLabels.put(FLOW_003, label(longText, EdgeLabelPattern.DEFAULT));
        BuildResult longResult = BuildPipeline.run(p1Input(longLabels, longRouter, longLabeler));

        // 図形配置: 同じ LayoutResult (配置は ID と親子関係だけから決まり、辺ラベルの文言を見ない)
        assertEquals(shortResult.layout(), longResult.layout());
        assertP1Placed(longResult.layout());
        // 配線要求: ルーターに渡した要求 (配線計画のグループ) が同じ順序・同じ内容
        assertEquals(shortRouter.calledEdgeIds(), longRouter.calledEdgeIds());
        assertEquals(shortRouter.requests, longRouter.requests);
        // 配線計画 (障害物集合・グループ・FIXED のグループ) を同じ入力から組み直しても等しい
        assertEquals(RoutingPlanner.plan(new RoutingPlanInput(shortResult.layout(), shortResult.input().shapeZ(),
                        shortResult.input().shapeMargin(), shortResult.input().edgeZ())),
                RoutingPlanner.plan(new RoutingPlanInput(longResult.layout(), longResult.input().shapeZ(),
                        longResult.input().shapeMargin(), longResult.input().edgeZ())));
        // 経路も同じ。ラベルだけが違う (長文は線分長を超えるので不足警告になる)
        assertEquals(shortResult.routes(), longResult.routes());
        assertEquals(List.of(), shortResult.diagnostics());
        assertEquals(List.of(D.warning(Phase.EDGE_LABEL_LAYOUT, INSUFFICIENT, FLOW_001),
                D.warning(Phase.EDGE_LABEL_LAYOUT, INSUFFICIENT, FLOW_003)), D.all(longResult.diagnostics()),
                "720 px > 100 px (flow-001 の最長線分)、720 px > 600 px (flow-003)");
        assertNotEquals(shortResult.labels(), longResult.labels());
    }

    // ---------------------------------------------------------------- 契約 (整列・不変・例外)

    @Test
    void 診断は表示順に整列済みで不変_hasErrorsは診断から導く() {
        LayoutInput broken = new LayoutInput(List.of(pool()), List.of(rectangle("Y", 50, 230, 0, 0)), List.of());
        BuildInput input = input(broken, shapeZ("Y", 0), Map.of(), Map.of(), new FakeRouter(), new RecordingLabeler());

        BuildResult result = BuildPipeline.run(input);

        assertEquals(Diagnostics.sorted(result.diagnostics()), result.diagnostics());
        assertThrows(UnsupportedOperationException.class, () -> result.diagnostics().clear());
        assertTrue(result.hasErrors());
        assertTrue(result.diagnostics().stream().allMatch(BuildDiagnostic::isError));
    }

    @Test
    void 成功時の診断は表示順に整列済み_収集順とはROUTING内の並びが異なる() {
        // FIXED の侵入警告 (FIXED_VALIDATION)、配線の警告 (ROUTING)、辺ラベルの警告 (EDGE_LABEL_LAYOUT) を混ぜる
        EdgeSpec crossing = fixed(FLOW_002, T, U, List.of(new Point(680, 110), new Point(680, 230)));
        Map<String, EdgeLabelCondition> labels = new LinkedHashMap<>();
        labels.put(FLOW_002, label());
        labels.put(FLOW_003, label("承認", new EdgeLabelPattern(EdgeLabelPattern.Selection.LAST,
                EdgeLabelPattern.Horizontal.ABOVE, EdgeLabelPattern.Vertical.RIGHT, 4)));
        Polyline route003 = Polyline.of(new Point(100, 230), new Point(690, 230), new Point(700, 230));
        FakeRouter router = new FakeRouter(
                // グループ 1 [flow-001, flow-004] とグループ 2 [flow-003] に警告。収集順はグループの順なので flow-004 → flow-003
                request -> completed(routed(FLOW_001, ROUTE_001),
                        routed(FLOW_004, ROUTE_004, warning(FLOW_004, RouteWarningKind.REVISIT, REVISIT_REASON))),
                request -> completed(routed(FLOW_003, route003,
                        warning(FLOW_003, RouteWarningKind.POINT_CONTACT, "離れた区間が 1 点で触れている"))));

        BuildResult result = BuildPipeline.run(p1Input(List.of(flow001(), crossing, flow003(), flow004Via()), p1EdgeZ(),
                labels, router, new RecordingLabeler()));

        assertFalse(result.hasErrors(), "警告だけなので続行できる");
        assertEquals(2, router.calls(), "探索は 2 回");
        // 整列後は工程順 (FIXED_VALIDATION → ROUTING → EDGE_LABEL_LAYOUT)、同じ工程なら targetIds の辞書順
        List<D> shown = D.all(result.diagnostics());
        assertEquals(List.of(
                D.warning(Phase.FIXED_VALIDATION, INTRUSION, FLOW_002, N),
                D.warning(Phase.ROUTING, "POINT_CONTACT", FLOW_003),
                D.warning(Phase.ROUTING, "REVISIT", FLOW_004),
                D.warning(Phase.EDGE_LABEL_LAYOUT, DIAGONAL, FLOW_002),
                D.warning(Phase.EDGE_LABEL_LAYOUT, INSUFFICIENT, FLOW_003)), shown);
        // 収集順のまま返すことはない: ROUTING の 2 件はグループの順 (flow-004 → flow-003) に集まるが、表示順では入れ替わる
        assertNotEquals(List.of(D.warning(Phase.ROUTING, "REVISIT", FLOW_004),
                D.warning(Phase.ROUTING, "POINT_CONTACT", FLOW_003)),
                shown.stream().filter(d -> d.phase() == Phase.ROUTING).toList());
        assertEquals(List.of(FLOW_001, FLOW_002, FLOW_003, FLOW_004), edgeIds(result.routes()), "経路は全辺を公開する");
    }

    @Test
    void 辺ラベル配置がnullや別の辺の結果を返したら呼び出し側の誤りとして拒否する() {
        FakeRouter router = p1Router();
        BuildInput nullInput = p1Input(labels(FLOW_003), router, spec -> null);
        NullPointerException nullReturned = assertThrows(NullPointerException.class, () -> BuildPipeline.run(nullInput));
        assertEquals("labeler returned null", nullReturned.getMessage());
        assertEquals(2, router.calls(), "配線が成功したあとに呼ばれて検査する");

        RecordingLabeler wrong = new RecordingLabeler();
        wrong.overrides.put(FLOW_003, spec -> new EdgeLabelPlacer().place(
                new EdgeLabelSpec(FLOW_001, spec.route(), "承認", 12, 1, null, EdgeLabelPattern.DEFAULT)));
        IllegalArgumentException foreign = assertThrows(IllegalArgumentException.class,
                () -> BuildPipeline.run(p1Input(labels(FLOW_003), p1Router(), wrong)));
        assertEquals("labeler returned a result for edge flow-001 but was asked for edge flow-003", foreign.getMessage());
    }

    @Test
    void 入力のnull_空白の図ID_入力にない辺のラベル_条件の不正な値を拒否する() {
        LayoutInput layout = p1(List.of(flow001()));
        EdgeRouter router = new FakeRouter();
        EdgeLabeler labeler = new RecordingLabeler();
        Map<String, Integer> shapeZ = shapeZ();
        Map<String, Double> margins = margins(shapeZ.keySet());

        assertThrows(NullPointerException.class, () -> BuildPipeline.run(null));
        assertThrows(NullPointerException.class,
                () -> new BuildInput(null, layout, shapeZ, margins, Map.of(), Map.of(), router, labeler));
        assertThrows(IllegalArgumentException.class,
                () -> new BuildInput(" ", layout, shapeZ, margins, Map.of(), Map.of(), router, labeler));
        assertThrows(NullPointerException.class,
                () -> new BuildInput(DIAGRAM, null, shapeZ, margins, Map.of(), Map.of(), router, labeler));
        assertThrows(NullPointerException.class,
                () -> new BuildInput(DIAGRAM, layout, null, margins, Map.of(), Map.of(), router, labeler));
        assertThrows(NullPointerException.class,
                () -> new BuildInput(DIAGRAM, layout, shapeZ, null, Map.of(), Map.of(), router, labeler));
        assertThrows(NullPointerException.class,
                () -> new BuildInput(DIAGRAM, layout, shapeZ, margins, null, Map.of(), router, labeler));
        assertThrows(NullPointerException.class,
                () -> new BuildInput(DIAGRAM, layout, shapeZ, margins, Map.of(), null, router, labeler));
        assertThrows(NullPointerException.class,
                () -> new BuildInput(DIAGRAM, layout, shapeZ, margins, Map.of(), Map.of(), null, labeler));
        assertThrows(NullPointerException.class,
                () -> new BuildInput(DIAGRAM, layout, shapeZ, margins, Map.of(), Map.of(), router, null));
        Map<String, Integer> nullZ = new HashMap<>();
        nullZ.put(T, null);
        assertThrows(NullPointerException.class,
                () -> new BuildInput(DIAGRAM, layout, nullZ, margins, Map.of(), Map.of(), router, labeler));
        Map<String, EdgeLabelCondition> nullLabel = new HashMap<>();
        nullLabel.put(FLOW_001, null);
        assertThrows(NullPointerException.class,
                () -> new BuildInput(DIAGRAM, layout, shapeZ, margins, Map.of(), nullLabel, router, labeler));

        // 入力の辺にない辺 ID のラベルは、どの辺のものか決められないので拒否する
        IllegalArgumentException foreign = assertThrows(IllegalArgumentException.class,
                () -> new BuildInput(DIAGRAM, layout, shapeZ, margins, Map.of(), labels(FLOW_009), router, labeler));
        assertEquals("edge label of edge flow-009 is not in the layout input", foreign.getMessage());

        // 辺ラベルの条件の値は EdgeLabelSpec と同じ規則で入力の時点で拒否する (配線の後に例外にならない)
        assertThrows(NullPointerException.class, () -> new EdgeLabelCondition(null, 12, 1, null, EdgeLabelPattern.DEFAULT));
        assertThrows(NullPointerException.class, () -> new EdgeLabelCondition("承認", 12, 1, null, null));
        assertThrows(IllegalArgumentException.class, () -> new EdgeLabelCondition("承認", 0, 1, null, EdgeLabelPattern.DEFAULT));
        assertThrows(IllegalArgumentException.class, () -> new EdgeLabelCondition("承認", 12, -1, null, EdgeLabelPattern.DEFAULT));
        assertThrows(IllegalArgumentException.class, () -> new EdgeLabelCondition("承認", Double.NaN, 1, null, EdgeLabelPattern.DEFAULT));
        assertThrows(IllegalArgumentException.class, () -> new EdgeLabelCondition("承認", 12, 1, 0.0, EdgeLabelPattern.DEFAULT));
        assertThrows(IllegalArgumentException.class,
                () -> new EdgeLabelCondition("承認", 12, 1, Double.POSITIVE_INFINITY, EdgeLabelPattern.DEFAULT));
        assertEquals("", new EdgeLabelCondition("", 12, 1, null, EdgeLabelPattern.DEFAULT).text(), "空文字は受理");
    }

    @Test
    void 辺ラベルの条件は経路と組み合わせてEdgeLabelSpecを作る_点は変えない() {
        EdgeLabelCondition condition = new EdgeLabelCondition("承認\n申請", 12, 1.5, 24.0,
                new EdgeLabelPattern(EdgeLabelPattern.Selection.LAST, EdgeLabelPattern.Horizontal.BELOW,
                        EdgeLabelPattern.Vertical.LEFT, 10));
        List<Point> route = List.of(new Point(0, 0), new Point(100, 0));

        EdgeLabelSpec spec = condition.spec("e", route);

        assertEquals("e", spec.edgeId());
        assertEquals(route, spec.route());
        assertSame(route.get(0), spec.route().get(0));
        assertEquals("承認\n申請", spec.text());
        assertEquals(12, spec.fontSize());
        assertEquals(1.5, spec.lineHeight());
        assertEquals(24.0, spec.wrapWidth());
        assertEquals(new EdgeLabelPattern(EdgeLabelPattern.Selection.LAST, EdgeLabelPattern.Horizontal.BELOW,
                EdgeLabelPattern.Vertical.LEFT, 10), spec.pattern());
        assertThrows(IllegalArgumentException.class, () -> condition.spec("e", List.of(new Point(0, 0))));
        assertThrows(IllegalArgumentException.class, () -> condition.spec(" ", route));
    }

    @Test
    void 結果は不変で_経路のないラベルやERROR時の経路は持てず_写像は辺ID順に並ぶ() {
        BuildInput input = p1Input(Map.of(), new FakeRouter(), new RecordingLabeler());
        LayoutResult layout = new LayoutResult(List.of(), List.of(), List.of(), List.of());
        Polyline route = Polyline.of(new Point(0, 0), new Point(1, 1));
        EdgeId flow001 = new EdgeId(FLOW_001);
        // 本物の配置結果から配置済みラベルを 1 つ作る
        PlacedEdgeLabel label = new EdgeLabelPlacer().place(
                new EdgeLabelSpec(FLOW_001, route.points(), "承認", 12, 1, null, EdgeLabelPattern.DEFAULT)).label();
        BuildDiagnostic warning = new BuildDiagnostic(Severity.WARNING, Phase.ROUTING, "REVISIT", List.of(FLOW_001), "再訪");
        BuildDiagnostic error = new BuildDiagnostic(Severity.ERROR, Phase.LAYOUT, "INVALID_SIZE", List.of("Y"), "寸法");

        // ラベルは確定経路の上にだけ置ける
        IllegalArgumentException noRoute = assertThrows(IllegalArgumentException.class,
                () -> new BuildResult(input, layout, Map.of(), Map.of(flow001, label), List.of()));
        assertEquals("label of edge flow-001 has no route", noRoute.getMessage());
        // ERROR があるのに経路やラベルを持つ結果は作れない
        IllegalArgumentException withRoute = assertThrows(IllegalArgumentException.class,
                () -> new BuildResult(input, layout, Map.of(flow001, route), Map.of(), List.of(error)));
        assertEquals("routes and labels must be empty when diagnostics have errors", withRoute.getMessage());
        IllegalArgumentException withLabel = assertThrows(IllegalArgumentException.class,
                () -> new BuildResult(input, layout, Map.of(flow001, route), Map.of(flow001, label), List.of(error)));
        assertEquals(withRoute.getMessage(), withLabel.getMessage());

        assertThrows(NullPointerException.class, () -> new BuildResult(null, layout, Map.of(), Map.of(), List.of()));
        assertThrows(NullPointerException.class, () -> new BuildResult(input, null, Map.of(), Map.of(), List.of()));
        assertThrows(NullPointerException.class, () -> new BuildResult(input, layout, null, Map.of(), List.of()));
        assertThrows(NullPointerException.class, () -> new BuildResult(input, layout, Map.of(), null, List.of()));
        assertThrows(NullPointerException.class, () -> new BuildResult(input, layout, Map.of(), Map.of(), null));
        assertThrows(NullPointerException.class,
                () -> new BuildResult(input, layout, Map.of(), Map.of(), Arrays.asList((BuildDiagnostic) null)));
        Map<EdgeId, Polyline> nullValue = new HashMap<>();
        nullValue.put(flow001, null);
        assertThrows(NullPointerException.class, () -> new BuildResult(input, layout, nullValue, Map.of(), List.of()));
        Map<EdgeId, Polyline> nullKey = new HashMap<>();
        nullKey.put(null, route);
        assertThrows(NullPointerException.class, () -> new BuildResult(input, layout, nullKey, Map.of(), List.of()));
        Map<EdgeId, PlacedEdgeLabel> nullLabel = new HashMap<>();
        nullLabel.put(flow001, null);
        assertThrows(NullPointerException.class, () -> new BuildResult(input, layout, Map.of(flow001, route), nullLabel, List.of()));

        // 並びは辺 ID の辞書順 (呼び出しの順ではない。"flow-10" < "flow-11" < "flow-9")
        Map<EdgeId, Polyline> shuffled = new HashMap<>();
        shuffled.put(new EdgeId("flow-9"), route);
        shuffled.put(new EdgeId("flow-10"), route);
        shuffled.put(new EdgeId("flow-11"), route);
        BuildResult sorted = new BuildResult(input, layout, shuffled, Map.of(), List.of(warning));
        assertEquals(List.of("flow-10", "flow-11", "flow-9"), edgeIds(sorted.routes()));
        assertFalse(sorted.hasErrors(), "WARNING だけなら経路を持てる");
        assertThrows(UnsupportedOperationException.class, () -> sorted.routes().put(new EdgeId("x"), route));
        assertThrows(UnsupportedOperationException.class, () -> sorted.diagnostics().clear());
        BuildResult labeled = new BuildResult(input, layout, Map.of(flow001, route), Map.of(flow001, label), List.of(warning));
        assertEquals(List.of(FLOW_001), edgeIds(labeled.labels()), "WARNING だけならラベルも持てる");
        assertThrows(UnsupportedOperationException.class, () -> labeled.labels().clear());
    }
}
