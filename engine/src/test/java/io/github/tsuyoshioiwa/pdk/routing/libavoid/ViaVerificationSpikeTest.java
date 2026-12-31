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
import io.github.tsuyoshioiwa.pdk.routing.RouteConstraints;
import io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingShape;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.DummyShape;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.EdgeReport;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.JointReport;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.Options;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.PortSides;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.RunResult;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.Status;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.ViaSpec;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaOrderChecker.HitKind;
import org.eclipse.elk.graph.ElkNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaFeasibilitySpikeTest.print;
import static io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaFeasibilitySpikeTest.shortDescribe;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaFeasibilitySpikeTest.outcome;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 計画 09a の実プロセスでの調査。通過順の判定器を修正したあと (09a-2)、A-line (退化した線 + 対向ピン) の適用範囲を
 * 縦方向 (D01〜D04)、水平・垂直の混在 (M01〜M04) で確かめる。結果書は docs/plans/09a-via-review.md。
 *
 * <p>既知の異常終了を起こす組合せ (0×0、0×1 の N/S、1×0 の W/E) は起動前検査で除外し、ここでは起動しない。
 * 試作 {@link ViaCandidateA#run} の既定 (起動前検査あり) を使い、プロセス期限は 10 秒。
 */
@Tag("integration")
class ViaVerificationSpikeTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    /** 右に進む (D01)。A=[0,80,100,60]、B=[400,80,100,60]。A の EAST (100,110) → B の WEST (400,110)。 */
    static final Node NODE_A = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 0);
    static final Node NODE_B = new Node(new NodeId("B"), new Rect(400, 80, 100, 60), 0);
    static final Endpoint A_EAST = new Endpoint(new NodeId("A"), new Point(100, 110), Side.EAST);
    static final Endpoint B_WEST = new Endpoint(new NodeId("B"), new Point(400, 110), Side.WEST);
    /** 下に進む (D03)。A=[80,0,60,100]、B=[80,400,60,100]。A の SOUTH (110,100) → B の NORTH (110,400)。 */
    static final Node NODE_TOP = new Node(new NodeId("T"), new Rect(80, 0, 60, 100), 0);
    static final Node NODE_BOTTOM = new Node(new NodeId("U"), new Rect(80, 400, 60, 100), 0);
    static final Endpoint T_SOUTH = new Endpoint(new NodeId("T"), new Point(110, 100), Side.SOUTH);
    static final Endpoint U_NORTH = new Endpoint(new NodeId("U"), new Point(110, 400), Side.NORTH);

    static final PortSides THROUGH_RIGHT = new PortSides(Side.WEST, Side.EAST);   // 西から来て東へ出る
    static final PortSides THROUGH_LEFT = new PortSides(Side.EAST, Side.WEST);    // 東から来て西へ出る
    static final PortSides THROUGH_DOWN = new PortSides(Side.NORTH, Side.SOUTH);  // 北から来て南へ出る
    static final PortSides THROUGH_UP = new PortSides(Side.SOUTH, Side.NORTH);    // 南から来て北へ出る

    static Point p(double x, double y) {
        return new Point(x, y);
    }

    static Node withMargin(Node node, double margin) {
        return new Node(node.id(), node.body(), margin);
    }

    static List<RoutingShape> margin(List<RoutingShape> shapes, double margin) {
        List<RoutingShape> result = new ArrayList<>();
        for (RoutingShape shape : shapes) {
            result.add(shape instanceof Node node ? withMargin(node, margin)
                    : new Obstacle(shape.diagnosticId(), shape.body(), margin));
        }
        return result;
    }

    static ViaEdge via(String id, Endpoint source, Endpoint target, Point... points) {
        return new ViaEdge(new EdgeId(id), source, target, List.of(points));
    }

    static ViaSpec spec(DummyShape dummy, ViaEdge edge, PortSides... sides) {
        return new ViaSpec(edge, dummy, List.of(sides));
    }

    /** 現行ルーターで 1 辺を AUTO 配線し、経路を返す。失敗なら理由を返す。 */
    static String auto(List<? extends RoutingShape> shapes, Endpoint source, Endpoint target) {
        RoutingResult result = new LibavoidEdgeRouter(ElkLayoutInvoker.DEFAULT, TIMEOUT)
                .route(new RoutingRequest(shapes, List.of(new RouteRequest(new EdgeId("AUTO"), source, target)), List.of()));
        if (result instanceof RoutingResult.Completed completed && completed.results().get(0) instanceof RouteResult.Routed routed) {
            return ViaCandidateA.describePoints(routed.route());
        }
        return result.toString();
    }

    // ---- 09a-1 縦方向の A-line ----

    /** 方向ごとの入力。基準経路は同じ図形・両端・余白の AUTO の対照と一致することを確認する。 */
    record Direction(String id, String heading, List<RoutingShape> nodes, Endpoint source, Endpoint target,
            Point onLine, Point offLine, DummyShape dummy, PortSides sides, Polyline baseline) {
    }

    static List<Direction> directions() {
        return List.of(
                new Direction("D01", "右", List.of(NODE_A, NODE_B), A_EAST, B_WEST, p(250, 110), p(250, 130),
                        DummyShape.VERTICAL_LINE, THROUGH_RIGHT,
                        Polyline.of(p(100, 110), p(250, 110), p(400, 110))),
                new Direction("D02", "左", List.of(NODE_A, NODE_B), B_WEST, A_EAST, p(250, 110), p(250, 130),
                        DummyShape.VERTICAL_LINE, THROUGH_LEFT,
                        Polyline.of(p(400, 110), p(250, 110), p(100, 110))),
                new Direction("D03", "下", List.of(NODE_TOP, NODE_BOTTOM), T_SOUTH, U_NORTH, p(110, 250), p(130, 250),
                        DummyShape.HORIZONTAL_LINE, THROUGH_DOWN,
                        Polyline.of(p(110, 100), p(110, 250), p(110, 400))),
                new Direction("D04", "上", List.of(NODE_TOP, NODE_BOTTOM), U_NORTH, T_SOUTH, p(110, 250), p(130, 250),
                        DummyShape.HORIZONTAL_LINE, THROUGH_UP,
                        Polyline.of(p(110, 400), p(110, 250), p(110, 100))));
    }

    @Test
    void D01_D04_四方向のA_line_余白0と4_直線上と20pxずらし() {
        Map<String, String> rows = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();
        int ok = 0;
        for (Direction direction : directions()) {
            for (double m : new double[] {0, 4}) {
                List<RoutingShape> shapes = margin(direction.nodes(), m);
                String control = auto(shapes, direction.source(), direction.target());
                rows.put(direction.id() + " margin " + m + " AUTO (control)", control);
                for (Point viaPoint : List.of(direction.onLine(), direction.offLine())) {
                    boolean onLine = viaPoint.equals(direction.onLine());
                    ViaEdge edge = via("V", direction.source(), direction.target(), viaPoint);
                    RunResult run = ViaCandidateA.run(shapes, List.of(spec(direction.dummy(), edge, direction.sides())), List.of(),
                            Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
                    EdgeReport report = run.viaEdges().get(0);
                    String row = direction.id() + " margin " + m + " " + (onLine ? "on-line" : "off-line") + " " + viaPoint
                            + " " + direction.dummy().label() + " " + ViaCandidateA.describeSides(List.of(direction.sides()));
                    rows.put(row, describe(run, report));
                    // 構造の不変条件と成立条件。すべての行を記録してからまとめて判定する
                    check(problems, shortDescribe(run, report),
                            () -> assertEquals(1, run.processStarts(), "起動 1 回"),
                            () -> assertEquals(ElkGraphMapper.shapeBufferDistance(shapes), run.buffer(), "B は元の図形から計算した値"),
                            () -> assertFalse(run.graphFailed(), "有効な寸法と方向でグラフ全体が失敗した: " + run.graphResult()),
                            () -> assertEquals(Status.OK, report.outcome().status(), "A-line で通過する"),
                            () -> assertTrue(report.reverify() != null && report.reverify().isEmpty(), "元の両端・元の図形で再検証して違反なし"),
                            () -> assertEquals(List.of(HitKind.VERTEX), report.order().hits().stream().map(h -> h.kind()).toList(), "必須点は頂点"),
                            () -> assertEquals(edge.source().position(), report.joined().start(), "始点は元の接続点"),
                            () -> assertEquals(edge.target().position(), report.joined().end(), "終点は元の接続点"),
                            () -> assertTrue(report.joined().isOrthogonal(), "水平・垂直"),
                            () -> assertEquals(0, report.joints().get(0).rawEndDeviation(), "生の接合ずれ (終点) 0"),
                            () -> assertEquals(0, report.joints().get(0).rawStartDeviation(), "生の接合ずれ (始点) 0"),
                            () -> assertEquals(0, report.joints().get(0).rawJointGap(), "生の隔たり 0"),
                            () -> assertTrue(report.joints().get(0).exactRawJoint(), "生の値で接合点が一致"),
                            () -> assertTrue(report.orderOnRaw().passed(), "補正の前の生の点列でも通過順が成立"),
                            onLine
                                    ? () -> assertEquals(direction.baseline(), report.joined(), "直線上の点は基準経路に頂点を挟んだ形")
                                    : () -> assertEquals(ViaCandidateA.length(direction.baseline()) + 40, report.length(), 0,
                                            "20px ずらした点は往復 40px の迂回"));
                    if (report.ok()) {
                        ok++;
                    }
                }
            }
        }
        print("09a-1 D01-D04", rows);
        assertTrue(problems.isEmpty(), () -> "不成立の行がある:\n" + String.join("\n", problems));
        assertEquals(16, ok, "4 方向 × 余白 2 × 点 2 のすべてで成立");
    }

    /** 起動前検査は方式未対応の組合せをプロセスを起動する前に拒否する。 */
    @Test
    void 起動前検査_0x0_と退化した軸側のピンは起動しない() {
        List<RoutingShape> shapes = List.of(NODE_A, NODE_B);
        Map<String, String> rows = new LinkedHashMap<>();
        record Bad(String label, DummyShape dummy, PortSides sides) {
        }
        List<Bad> bad = List.of(
                new Bad("0x0 W>E", DummyShape.POINT, THROUGH_RIGHT),
                new Bad("0x1 N>S", DummyShape.VERTICAL_LINE, THROUGH_DOWN),
                new Bad("0x1 W>E は有効 (対照)", DummyShape.VERTICAL_LINE, THROUGH_RIGHT),
                new Bad("1x0 W>E", DummyShape.HORIZONTAL_LINE, THROUGH_RIGHT),
                new Bad("1x0 N>S は有効 (対照)", DummyShape.HORIZONTAL_LINE, THROUGH_DOWN),
                new Bad("1x1 W>S", DummyShape.UNIT, new PortSides(Side.WEST, Side.SOUTH)));
        for (Bad item : bad) {
            boolean expectedRejection = ViaCandidateA.unsupportedDummy(item.dummy(), item.sides()).isPresent();
            RunResult run = ViaCandidateA.run(shapes, List.of(spec(item.dummy(), via("V", A_EAST, B_WEST, p(250, 110)), item.sides())),
                    List.of(), Options.graph(item.dummy()), TIMEOUT);
            EdgeReport report = run.viaEdges().get(0);
            rows.put(item.label(), report.outcome() + " | starts=" + run.processStarts());
            if (expectedRejection) {
                assertEquals(Status.UNSUPPORTED_DUMMY, report.outcome().status(), item.label());
                assertTrue(report.outcome().beforeLaunch());
                assertEquals(0, run.processStarts(), item.label() + " はプロセスを起動しない");
                assertTrue(report.segments().isEmpty());
                assertEquals(0, run.requests().size(), "ルーターに要求を渡さない");
            } else {
                assertEquals(1, run.processStarts(), item.label());
                assertTrue(report.segments().size() == 2, "2 区間の応答がある");
            }
        }
        print("09a-1 preflight", rows);
    }

    /** 複数の検証をまとめて実行し、失敗を {@code problems} に集める (すべての行を記録してから判定するため)。 */
    @SafeVarargs
    static void check(List<String> problems, String context, Runnable... assertions) {
        for (Runnable assertion : assertions) {
            try {
                assertion.run();
            } catch (AssertionError | RuntimeException e) {
                problems.add(context + " | " + e.getMessage());
            }
        }
    }

    // ---- 09a-3 水平・垂直を混在させる ----

    /** D03 を右へ 500px 平行移動したもの (D01 と重ならない配置)。T=[580,0,60,100]、U=[580,400,60,100]。 */
    static final List<RoutingShape> SHIFTED_VERTICAL = List.of(
            new Node(new NodeId("T2"), new Rect(580, 0, 60, 100), 0),
            new Node(new NodeId("U2"), new Rect(580, 400, 60, 100), 0));
    static final Endpoint T2_SOUTH = new Endpoint(new NodeId("T2"), new Point(610, 100), Side.SOUTH);
    static final Endpoint U2_NORTH = new Endpoint(new NodeId("U2"), new Point(610, 400), Side.NORTH);

    @Test
    void M01_右方向と下方向を同じグラフで_1回の起動で両方向() {
        List<RoutingShape> shapes = new ArrayList<>(List.of(NODE_A, NODE_B));
        shapes.addAll(SHIFTED_VERTICAL);
        ViaSpec right = spec(DummyShape.VERTICAL_LINE, via("R", A_EAST, B_WEST, p(250, 110)), THROUGH_RIGHT);
        ViaSpec down = spec(DummyShape.HORIZONTAL_LINE, via("D", T2_SOUTH, U2_NORTH, p(610, 250)), THROUGH_DOWN);
        Map<String, String> rows = new LinkedHashMap<>();

        RunResult run = ViaCandidateA.run(shapes, List.of(right, down), List.of(), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);

        rows.put("M01 R (right, 0x1 W>E)", describe(run, run.viaEdges().get(0)));
        rows.put("M01 D (down, 1x0 N>S)", describe(run, run.viaEdges().get(1)));
        rows.put("M01 internal request", describeRequest(run));
        print("09a-3 M01", rows);
        assertEquals(1, run.processStarts(), "1 グラフ = 1 起動");
        assertEquals(2, run.viaEdges().size(), "元の辺ごとに 1 件、入力順 (R, D)");
        assertEquals(List.of(new EdgeId("R"), new EdgeId("D")), run.viaEdges().stream().map(e -> e.spec().edge().edgeId()).toList());
        for (EdgeReport report : run.viaEdges()) {
            assertEquals(Status.OK, report.outcome().status(), () -> report.outcome().detail());
            assertEquals(Polyline.of(report.spec().edge().source().position(), report.spec().edge().viaPoints().get(0),
                    report.spec().edge().target().position()), report.joined(), "直進");
            assertEquals(0, report.joints().get(0).rawJointGap(), 0);
        }
        // 内部のグラフには仮想要素 2 個 (0x1 と 1x0) と区間 4 本がある
        assertEquals(6, run.requests().get(0).shapes().size(), "元の図形 4 + 仮想要素 2 (余白 0)");
        assertEquals(List.of("A", "B", "T2", "U2", "__via__R#0", "__via__D#0"),
                run.requests().get(0).shapes().stream().map(RoutingShape::diagnosticId).toList());
        assertEquals(List.of("R#0", "R#1", "D#0", "D#1"),
                run.requests().get(0).edges().stream().map(e -> e.edgeId().value()).toList());
        assertEquals(4, run.requests().get(0).edges().size(), "区間 4 本");
        assertEquals(ElkGraphMapper.shapeBufferDistance(shapes), run.buffer());
    }

    /** 混在の入力。D01 の両端 (A の EAST → B の WEST) を使い、点ごとに方向を変える。 */
    record Mixed(String id, Endpoint source, Endpoint target, List<Point> vias, List<DummyShape> dummies, List<PortSides> sides) {
        ViaSpec spec() {
            return new ViaSpec(via("V", source, target, vias.toArray(Point[]::new)), sides, dummies);
        }
    }

    static final List<Mixed> MIXED = List.of(
            // 右へ (160,110)、下へ (220,170)
            new Mixed("M02", A_EAST, B_WEST, List.of(p(160, 110), p(220, 170)),
                    List.of(DummyShape.VERTICAL_LINE, DummyShape.HORIZONTAL_LINE), List.of(THROUGH_RIGHT, THROUGH_DOWN)),
            // 右へ (160,110)、下へ (220,170)、右へ (320,220)
            new Mixed("M03", A_EAST, B_WEST, List.of(p(160, 110), p(220, 170), p(320, 220)),
                    List.of(DummyShape.VERTICAL_LINE, DummyShape.HORIZONTAL_LINE, DummyShape.VERTICAL_LINE),
                    List.of(THROUGH_RIGHT, THROUGH_DOWN, THROUGH_RIGHT)),
            // M02 の逆順。始終点を入れ替え、通過方向も反転 (上へ、左へ)
            new Mixed("M04a", B_WEST, A_EAST, List.of(p(220, 170), p(160, 110)),
                    List.of(DummyShape.HORIZONTAL_LINE, DummyShape.VERTICAL_LINE), List.of(THROUGH_UP, THROUGH_LEFT)),
            // M03 の逆順。左へ (320,220)、上へ (220,170)、左へ (160,110)
            new Mixed("M04b", B_WEST, A_EAST, List.of(p(320, 220), p(220, 170), p(160, 110)),
                    List.of(DummyShape.VERTICAL_LINE, DummyShape.HORIZONTAL_LINE, DummyShape.VERTICAL_LINE),
                    List.of(THROUGH_LEFT, THROUGH_UP, THROUGH_LEFT)));

    @Test
    void M02_M04_1辺内で水平と垂直を切り替える_逆順と方向の反転() {
        Map<String, String> rows = new LinkedHashMap<>();
        for (double m : new double[] {0, 4}) {
            List<RoutingShape> shapes = margin(List.of(NODE_A, NODE_B), m);
            rows.put("AUTO control margin " + m, auto(shapes, A_EAST, B_WEST));
            for (Mixed mixed : MIXED) {
                RunResult run = ViaCandidateA.run(shapes, List.of(mixed.spec()), List.of(), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
                EdgeReport report = run.viaEdges().get(0);
                rows.put(mixed.id() + " margin " + m + " " + mixed.spec().describe(), describe(run, report)
                        + " | reverify=" + (report.joined() == null ? "-" : reverify(report.spec().edge(), report.joined(), shapes))
                        + " | bends=" + (report.joined() == null ? "-" : bends(report.joined())));
                // 元の辺ごとに 1 件、起動 1 回、B は不変、連結後に元の図形で再検証して違反なし、全点が指定順に頂点
                assertEquals(1, run.processStarts());
                assertEquals(ElkGraphMapper.shapeBufferDistance(shapes), run.buffer());
                assertEquals(Status.OK, report.outcome().status(), () -> mixed.id() + ": " + describe(run, report));
                assertTrue(report.reverify().isEmpty(), report.outcome().detail());
                assertEquals(mixed.vias().size() + 1, report.segments().size(), "区間は点数 + 1");
                for (JointReport joint : report.joints()) {
                    assertEquals(0, joint.rawJointGap(), 0, "生の接合ずれ 0");
                    assertTrue(joint.exactRawJoint());
                    assertEquals(HitKind.VERTEX, joint.hitKind(), "必須点 " + joint.viaIndex() + " は頂点");
                }
                assertEquals(report.joints().size(), report.order().explicitVertices().size());
                int previous = -1;
                for (Point viaPoint : mixed.vias()) {
                    int index = report.joined().points().indexOf(viaPoint);
                    assertTrue(index > previous, "必須点は指定順に点列に現れる: " + viaPoint);
                    previous = index;
                }
                assertEquals(mixed.source().position(), report.joined().start());
                assertEquals(mixed.target().position(), report.joined().end());
                assertTrue(report.joined().isOrthogonal());
                assertTrue(report.orderOnRaw().passed(), "補正の前の生の点列でも成立");
            }
        }
        print("09a-3 M02-M04", rows);
    }

    /** {@code run} がルーターに渡した要求の図形 ID と辺 ID (仮の ID は内部だけにあることを確認するため)。 */
    static String describeRequest(RunResult run) {
        if (run.requests().isEmpty()) {
            return "要求なし";
        }
        RoutingRequest request = run.requests().get(0);
        return "shapes=" + request.shapes().stream().map(RoutingShape::diagnosticId).toList()
                + " edges=" + request.edges().stream().map(e -> e.edgeId().value()).toList()
                + " fixed=" + request.fixedRoutes().size();
    }

    // ---- 09a-6 自己重複の検出と扱い ----

    /** 09 の 3 条件 (V03 の逆順、V04、V09 の往復) を実プロセスで再現し、「通過順」と「自己重複」を別々に記録する。 */
    @Test
    void 実測経路の自己重複を分類する_通過順とは別集計() {
        List<RoutingShape> labeled = List.of(NODE_A, NODE_B, new Obstacle("GTW-001002.label", new Rect(190, 94, 120, 32), 4));
        List<RoutingShape> plain = List.of(NODE_A, NODE_B);
        Map<String, String> rows = new LinkedHashMap<>();

        ViaEdge v3Reversed = via("V3", A_EAST, B_WEST, p(350, 60), p(150, 60));
        ViaEdge v4 = via("V4", A_EAST, B_WEST, p(300, 60), p(200, 160));
        ViaEdge v4Manual = v4; // 同じ点列に手動の方向 (E>W, W>E) を指定する
        ViaEdge v9 = via("V9", A_EAST, B_WEST, p(250, 110), p(300, 110), p(250, 110));

        record Case(String id, List<RoutingShape> shapes, ViaSpec spec, int expectedOverlaps, boolean expectedClean) {
        }
        List<Case> cases = List.of(
                new Case("V03 reversed (heuristic W>E, W>E)", labeled, new ViaSpec(v3Reversed, ViaCandidateA.heuristicSides(v3Reversed)), 3, false),
                new Case("V04 heuristic (W>W, E>E)", plain, new ViaSpec(v4, ViaCandidateA.heuristicSides(v4)), 2, false),
                new Case("V04 manual (E>W, W>E)", plain, spec(DummyShape.VERTICAL_LINE, v4Manual,
                        new PortSides(Side.EAST, Side.WEST), THROUGH_RIGHT), 1, false),
                new Case("V09 round trip (W>E, W>W, E>E)", plain, spec(DummyShape.VERTICAL_LINE, v9,
                        THROUGH_RIGHT, new PortSides(Side.WEST, Side.WEST), new PortSides(Side.EAST, Side.EAST)), 3, false));

        for (Case item : cases) {
            RunResult run = ViaCandidateA.run(item.shapes(), List.of(item.spec()), List.of(), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
            EdgeReport report = run.viaEdges().get(0);
            SelfOverlapAnalyzer.Report overlaps = report.joined() == null ? null : SelfOverlapAnalyzer.analyze(report.joined());
            rows.put(item.id(), (report.ok() ? "OK" : report.outcome().status() + " " + report.outcome().detail())
                    + " | order passed=" + (report.order() != null && report.order().passed())
                    + " vertices=" + (report.order() == null ? "-" : report.order().explicitVertices())
                    + " | self-overlap " + (overlaps == null ? "-" : overlaps.summary())
                    + " | route=" + ViaCandidateA.describePoints(report.joined()));
            if (overlaps != null) {
                rows.put(item.id() + " findings", overlaps.findings().stream()
                        .map(f -> f.kind() + " " + f.segmentA() + "-" + f.segmentB() + " len=" + f.length() + " " + f.position()).toList().toString());
            }
            // 必須点は指定順に通過する (成功) が、描画上は自分自身と重なる。2 つの事実を別々に返す
            assertEquals(Status.OK, report.outcome().status(), item.id());
            assertTrue(report.order().passed(), item.id() + " は指定順に通過する");
            assertEquals(item.spec().edge().viaPoints().size(), report.order().explicitVertices().size());
            assertEquals(item.expectedOverlaps, overlaps.overlaps(), item.id() + " の正の長さの重複の件数");
            assertEquals(item.expectedClean, overlaps.clean(), item.id() + " の重複の有無");
            // 再検証 (元の図形・出口規則・接続方向) は満たしている。重複は現行の検証では検出されない
            assertTrue(report.reverify().isEmpty());
        }
        print("09a-6 self-overlap on measured routes", rows);
    }

    // ---- 09a-4 方向の自動決定規則を比較する ----

    /** 比較する入力。 */
    record RuleCase(String id, List<RoutingShape> shapes, ViaEdge edge, List<RouteRequest> autos) {
        int vias() {
            return edge.viaPoints().size();
        }
    }

    static List<RuleCase> ruleCases() {
        Obstacle label = new Obstacle("GTW-001002.label", new Rect(190, 94, 120, 32), 4);
        List<RoutingShape> plain = List.of(NODE_A, NODE_B);
        List<RoutingShape> labeled = List.of(NODE_A, NODE_B, label);
        RouteRequest f1 = new RouteRequest(new EdgeId("F1"), A_EAST, B_WEST);
        return List.of(
                new RuleCase("V01 (250,110) plain", plain, via("V", A_EAST, B_WEST, p(250, 110)), List.of()),
                new RuleCase("V02 (250,60) label above", labeled, via("V", A_EAST, B_WEST, p(250, 60)), List.of()),
                new RuleCase("V02' (250,160) label below", labeled, via("V", A_EAST, B_WEST, p(250, 160)), List.of()),
                new RuleCase("V03 (150,60),(350,60) label", labeled, via("V", A_EAST, B_WEST, p(150, 60), p(350, 60)), List.of()),
                new RuleCase("V03 reversed", labeled, via("V", A_EAST, B_WEST, p(350, 60), p(150, 60)), List.of()),
                new RuleCase("V04 (300,60),(200,160) plain", plain, via("V", A_EAST, B_WEST, p(300, 60), p(200, 160)), List.of()),
                new RuleCase("V09 round trip (250,110),(300,110),(250,110)", plain,
                        via("V", A_EAST, B_WEST, p(250, 110), p(300, 110), p(250, 110)), List.of()),
                new RuleCase("V09 vertical (250,60),(250,110) plain", plain, via("V", A_EAST, B_WEST, p(250, 60), p(250, 110)), List.of()),
                new RuleCase("D01 right", List.of(NODE_A, NODE_B), via("V", A_EAST, B_WEST, p(250, 110)), List.of()),
                new RuleCase("D02 left", List.of(NODE_A, NODE_B), via("V", B_WEST, A_EAST, p(250, 110)), List.of()),
                new RuleCase("D03 down", List.of(NODE_TOP, NODE_BOTTOM), via("V", T_SOUTH, U_NORTH, p(110, 250)), List.of()),
                new RuleCase("D04 up", List.of(NODE_TOP, NODE_BOTTOM), via("V", U_NORTH, T_SOUTH, p(110, 250)), List.of()),
                new RuleCase("M02 (160,110),(220,170)", plain, via("V", A_EAST, B_WEST, p(160, 110), p(220, 170)), List.of()),
                new RuleCase("M03 3 points", plain, via("V", A_EAST, B_WEST, p(160, 110), p(220, 170), p(320, 220)), List.of()),
                new RuleCase("V10-like AUTO F1 + VIA (250,60) label", labeled, via("V", A_EAST, B_WEST, p(250, 60)), List.of(f1)));
    }

    /** 1 候補の評価。 */
    record Candidate(String rule, List<PortSides> sides, Status status, boolean ok, SelfOverlapAnalyzer.Report overlaps,
            double length, int bends, String autoRoutes, int starts, long nanos) {

        /** 選択の順。OK、正の長さの重複が少ない、交差・点接触・再訪が少ない、短い。同点は列挙順。 */
        boolean betterThan(Candidate other) {
            if (ok != other.ok) {
                return ok;
            }
            if (!ok) {
                return false;
            }
            int a = overlaps.overlaps();
            int b = other.overlaps().overlaps();
            if (a != b) {
                return a < b;
            }
            int pa = overlaps.count(SelfOverlapAnalyzer.Kind.CROSSING) + overlaps.count(SelfOverlapAnalyzer.Kind.POINT_CONTACT)
                    + overlaps.count(SelfOverlapAnalyzer.Kind.REVISIT);
            int pb = other.overlaps.count(SelfOverlapAnalyzer.Kind.CROSSING) + other.overlaps.count(SelfOverlapAnalyzer.Kind.POINT_CONTACT)
                    + other.overlaps.count(SelfOverlapAnalyzer.Kind.REVISIT);
            if (pa != pb) {
                return pa < pb;
            }
            return length < other.length;
        }

        String brief() {
            return status + (overlaps == null ? "" : " ov=" + overlaps.overlaps() + "/x=" + overlaps.count(SelfOverlapAnalyzer.Kind.CROSSING)
                    + "/p=" + overlaps.count(SelfOverlapAnalyzer.Kind.POINT_CONTACT) + "/r=" + overlaps.count(SelfOverlapAnalyzer.Kind.REVISIT))
                    + " len=" + length + " bends=" + bends + " starts=" + starts + " " + nanos / 1_000_000 + "ms";
        }
    }

    @Test
    void 方向規則を比較する_09の規則_主軸規則_対向ポートの全探索() {
        Map<String, String> rows = new LinkedHashMap<>();
        int heuristicFoldbacks = 0;
        int heuristicBends = 0;
        int axisThrough = 0;
        int axisBest = 0;
        int heuristicBest = 0;
        int cases = 0;
        int okCases = 0;
        for (RuleCase item : ruleCases()) {
            List<RoutingShape> shapes = item.shapes();
            // 対照。AUTO だけ (VIA なし)
            RunResult control = item.autos().isEmpty() ? null
                    : ViaCandidateA.run(shapes, List.of(), item.autos(), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
            String controlAutos = control == null ? "" : describeAutos(control);
            // 対照。AUTO の正解経路から選ぶ方式 (09 の sidesFromBaselineRoute)。点が経路上にない場合は使えない
            String baselineRule = "-";
            if (item.vias() == 1 && item.autos().isEmpty()) {
                String autoRoute = auto(shapes, item.edge().source(), item.edge().target());
                try {
                    Polyline baseline = parse(autoRoute);
                    PortSides sides = ViaCandidateA.sidesFromBaselineRoute(baseline, item.edge().viaPoints().get(0));
                    baselineRule = ViaCandidateA.describeSides(List.of(sides)) + " " + lineFor(sides).label();
                } catch (IllegalArgumentException notOnRoute) {
                    baselineRule = "使えない (AUTO の経路上にない)";
                }
            }

            // 1. 09 の規則 (入力だけ)。方向ごとに仮想要素を決める。直交する辺は線では表せないので正方形
            List<PortSides> heuristicSides = ViaCandidateA.heuristicSides(item.edge());
            List<DummyShape> heuristicDummies = new ArrayList<>();
            for (PortSides sides : heuristicSides) {
                switch (ViaCandidateA.pattern(sides)) {
                    case THROUGH -> heuristicDummies.add(ViaCandidateA.lineFor(sides));
                    case FOLDBACK -> {
                        heuristicFoldbacks++;
                        // 折り返しはピンの軸では判定できる (W>W は縦線)。線で走らせて折り返しの経路を記録する
                        heuristicDummies.add(sides.arrival() == Side.WEST || sides.arrival() == Side.EAST
                                ? DummyShape.VERTICAL_LINE : DummyShape.HORIZONTAL_LINE);
                    }
                    case BEND -> {
                        heuristicBends++;
                        heuristicDummies.add(DummyShape.UNIT);
                    }
                }
            }
            Candidate heuristic = evaluate("09 heuristic", item, heuristicSides, heuristicDummies, controlAutos);
            // 2. 主軸規則
            List<PortSides> axisSides = ViaCandidateA.axisSides(item.edge());
            List<DummyShape> axisDummies = axisSides.stream().map(ViaCandidateA::lineFor).toList();
            axisThrough += axisSides.stream().filter(s -> ViaCandidateA.pattern(s) == ViaCandidateA.SidePattern.THROUGH).count();
            Candidate axis = evaluate("axis", item, axisSides, axisDummies, controlAutos);
            // 3. 対向ポート 4 方向の全探索 (4^n。n ≤ 3 なので最大 64 通り。上限に達したら打ち切る)
            long searchStart = System.nanoTime();
            int launches = 0;
            List<Candidate> all = new ArrayList<>();
            for (List<PortSides> combo : ViaCandidateA.throughCombinations(item.vias())) {
                if (all.size() >= 64) {
                    rows.put(item.id() + " search", "打ち切り (64 通り上限)");
                    break;
                }
                Candidate each = evaluate("search", item, combo, combo.stream().map(ViaCandidateA::lineFor).toList(), controlAutos);
                launches += each.starts();
                all.add(each);
            }
            long searchNanos = System.nanoTime() - searchStart;
            Candidate best = all.stream().reduce((a, b) -> b.betterThan(a) ? b : a).orElseThrow();
            cases++;
            if (axis.sides().equals(best.sides())) {
                axisBest++;
            }
            if (heuristic.sides().equals(best.sides())) {
                heuristicBest++;
            }
            long okCount = all.stream().filter(c -> c.ok).count();
            if (okCount == all.size()) {
                okCases++;
            }
            rows.put(item.id() + " | 09 heuristic " + ViaCandidateA.describeSides(heuristicSides) + " " + ViaCandidateA.patterns(heuristicSides),
                    heuristic.brief() + " | auto " + heuristic.autoRoutes());
            rows.put(item.id() + " | axis " + ViaCandidateA.describeSides(axisSides), axis.brief() + " | auto " + axis.autoRoutes());
            rows.put(item.id() + " | baseline (AUTO route)", baselineRule);
            rows.put(item.id() + " | search 4^" + item.vias() + "=" + all.size() + " ok=" + okCount,
                    "best " + ViaCandidateA.describeSides(best.sides()) + " " + best.brief() + " | launches=" + launches + " " + searchNanos / 1_000_000
                            + "ms | auto control " + controlAutos);
            if (item.vias() == 1) {
                rows.put(item.id() + " | search detail", all.stream().map(c -> ViaCandidateA.describeSides(c.sides()) + ":" + c.brief()).toList().toString());
            }
            // 不変条件。どの候補も元の辺ごとに 1 件、起動は 1 回 (起動前検査で拒否されれば 0 回)、B は元の図形から
            for (Candidate each : all) {
                assertEquals(each.starts(), 1, () -> item.id() + " " + ViaCandidateA.describeSides(each.sides()));
            }
        }
        print("09a-4 direction rules", rows);
        // 入力だけから決まる分類の件数。手書きで数えた値
        assertEquals(6, heuristicFoldbacks,
                "09 の規則が同じ側への折り返しを選ぶ点: V03 の逆順 2 点、V04 の 2 点、V09 の往復 2 点");
        assertEquals(3, heuristicBends,
                "09 の規則が直交する辺 (軸不整合) を選ぶ点: V09 vertical の 2 点 (W>S, N>E)、M03 の 1 点 (W>N)。線では走らない");
        assertEquals(Arrays.stream(ruleCases().toArray(RuleCase[]::new)).mapToInt(RuleCase::vias).sum(), axisThrough, "主軸規則は常に直進");
        assertEquals(12, axisBest, "主軸規則の選択が全探索の最良候補と一致する件数 (V03 の逆順、V04、V09 の往復では一致しない)");
        assertEquals(10, heuristicBest, "09 の規則の選択が全探索の最良候補と一致する件数 (直交する辺を除く)");
        // 全探索ですべての候補が OK。どの向きでも「成立」するので、長さや折れで選ぶ規則が必要
        assertEquals(15, okCases, "全探索で全候補が OK の入力数");
    }

    /** 候補不足による失敗と幾何上の不可能を分ける。全候補が同じ理由で失敗するとき、配線の前に判別できるか。 */
    @Test
    void 全候補が不成立のとき_幾何上の不可能と方式の構造的な失敗を分ける() {
        Obstacle label = new Obstacle("GTW-001002.label", new Rect(190, 94, 120, 32), 4);
        List<RoutingShape> labeled = List.of(NODE_A, NODE_B, label);
        List<RoutingShape> plain = List.of(NODE_A, NODE_B);
        Map<String, String> rows = new LinkedHashMap<>();

        record FailureCase(String id, List<RoutingShape> shapes, ViaEdge edge, Map<Status, Integer> expected, String expectedClass) {
        }
        List<FailureCase> cases = List.of(
                new FailureCase("impossible: via inside the label (250,110)", labeled, via("V", A_EAST, B_WEST, p(250, 110)),
                        Map.of(Status.INPUT_CONTRADICTION, 4), "幾何上の不可能。起動前検査で全候補が拒否される (起動 0 回)"),
                new FailureCase("source port: via at (100,110)", plain, via("V", A_EAST, B_WEST, p(100, 110)),
                        Map.of(Status.OK, 2, Status.EMPTY_SEGMENT, 1, Status.REVERIFY_FAILED, 1),
                        "向きによる。E>W は帯への再侵入で再検証拒否、W>W は長さ 0、N>S と S>N は A の右端に沿って接続点を再訪する経路で「成立」"),
                new FailureCase("consecutive same point (250,110)x2", plain, via("V", A_EAST, B_WEST, p(250, 110), p(250, 110)),
                        Map.of(Status.OK, 12, Status.EMPTY_SEGMENT, 4),
                        "向きによる。4 通りは長さ 0 の区間、12 通りは点の周りを一周する経路 (自己重複・再訪つき) で「成立」する"));
        Map<String, Map<Status, Integer>> lastStatuses = new LinkedHashMap<>();
        for (FailureCase item : cases) {
            Map<Status, Integer> statuses = new TreeMap<>();
            int launches = 0;
            List<String> okRoutes = new ArrayList<>();
            for (List<PortSides> combo : ViaCandidateA.throughCombinations(item.edge().viaPoints().size())) {
                RunResult run = ViaCandidateA.run(item.shapes(),
                        List.of(new ViaSpec(item.edge(), combo, combo.stream().map(ViaCandidateA::lineFor).toList())), List.of(),
                        Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
                EdgeReport report = run.viaEdges().get(0);
                launches += run.processStarts();
                statuses.merge(report.outcome().status(), 1, Integer::sum);
                assertEquals(1, run.viaEdges().size());
                if (report.ok()) {
                    okRoutes.add(ViaCandidateA.describeSides(combo) + " len=" + report.length() + " "
                            + SelfOverlapAnalyzer.analyze(report.joined()).summary() + " " + ViaCandidateA.describePoints(report.joined()));
                }
            }
            rows.put(item.id(), "statuses=" + statuses + " launches=" + launches + " → " + item.expectedClass());
            okRoutes.forEach(r -> rows.put(item.id() + " OK", r));
            lastStatuses.put(item.id(), statuses);
        }
        print("09a-4 failure classification", rows);
        for (FailureCase item : cases) {
            assertEquals(item.expected(), lastStatuses.get(item.id()), item.id() + " の候補ごとの結果");
        }
    }

    private static DummyShape lineFor(PortSides sides) {
        return ViaCandidateA.lineFor(sides);
    }

    private static Candidate evaluate(String rule, RuleCase item, List<PortSides> sides, List<DummyShape> dummies, String controlAutos) {
        ViaSpec spec = new ViaSpec(item.edge(), sides, dummies);
        long start = System.nanoTime();
        RunResult run = ViaCandidateA.run(item.shapes(), List.of(spec), item.autos(), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        long nanos = System.nanoTime() - start;
        EdgeReport report = run.viaEdges().get(0);
        SelfOverlapAnalyzer.Report overlaps = report.joined() == null ? null : SelfOverlapAnalyzer.analyze(report.joined());
        String autos = describeAutos(run);
        assertEquals(1, run.viaEdges().size());
        if (report.ok()) {
            assertEquals(ElkGraphMapper.shapeBufferDistance(item.shapes()), run.buffer());
            assertTrue(report.reverify().isEmpty());
            assertTrue(report.order().passed());
        }
        // 他辺への影響。AUTO の経路が対照 (VIA なし) と同じか
        String autoNote = controlAutos.isEmpty() ? "" : (autos.equals(controlAutos) ? "auto 不変 " + autos : "auto 変化 " + autos + " (対照 " + controlAutos + ")");
        return new Candidate(rule, sides, report.outcome().status(), report.ok(), overlaps, report.length(),
                report.joined() == null ? -1 : overlaps.bends(), autoNote, run.processStarts(), nanos);
    }

    private static String describeAutos(RunResult run) {
        return run.autoResults().stream().map(r -> r.edgeId().value() + "=" + outcome(r)).toList().toString();
    }

    /** 記録用の点列文字列を Polyline に戻す (対照の AUTO の経路)。失敗なら例外。 */
    private static Polyline parse(String described) {
        if (!described.startsWith("(")) {
            throw new IllegalArgumentException("not a route: " + described);
        }
        List<Point> points = new ArrayList<>();
        for (String part : described.split(" → ")) {
            String[] xy = part.replaceAll("[()]", "").split(", ");
            points.add(p(Double.parseDouble(xy[0]), Double.parseDouble(xy[1])));
        }
        return new Polyline(points);
    }

    // ---- 09a-5 AUTO と VIA の座標精度 ----

    /** ELK のグラフを取っておく invoker。生の経路 (端点補正の前) を読むため。 */
    private static final class Capture implements ElkLayoutInvoker {
        ElkNode root;

        @Override
        public void layout(ElkNode root) {
            this.root = root;
            ElkLayoutInvoker.DEFAULT.layout(root);
        }
    }

    /** 1 つの座標について、VIA と AUTO で読み取った生の値と模擬を比べる。 */
    record PrecisionProbe(String what, double original, boolean expectKept) {
    }

    @Test
    void 座標精度_6有効桁で保たれる座標と失われる座標を実プロセスで確認する() {
        Map<String, String> rows = new LinkedHashMap<>();
        // VIA。A の EAST (100,110) から B の WEST への直線上の必須点 x。B は十分右に置く
        List<PrecisionProbe> viaProbes = List.of(
                new PrecisionProbe("250.25 (09 V08)", 250.25, true),
                new PrecisionProbe("250.125 (正確に半分)", 250.125, false),
                new PrecisionProbe("-99.875 (09 の制御)", -99.875, true),
                new PrecisionProbe("-99.8765433 (09 の AUTO のポート)", -99.8765433, false),
                new PrecisionProbe("0.125 (09 V08 原点)", 0.125, false),
                new PrecisionProbe("-0.99 (帯 [100,1000) の 0.001)", -0.99, true),
                new PrecisionProbe("0.001 (帯 [1000,10000) は 0.01)", 0.001, false),
                new PrecisionProbe("0.01", 0.01, true),
                new PrecisionProbe("9000.1 (帯 [10000,100000) は 0.1)", 9000.1, true),
                new PrecisionProbe("9000.01", 9000.01, false),
                new PrecisionProbe("99001 (帯 [100000,1e6) は 1)", 99001, true),
                new PrecisionProbe("99000.5 (正確に半分は偶数へ)", 99000.5, false));
        for (PrecisionProbe probe : viaProbes) {
            double bx = Math.max(400, Math.ceil(probe.original()) + 100);
            List<RoutingShape> shapes = List.of(
                    new Node(new NodeId("L"), new Rect(-400, 80, 100, 60), 0), new Node(new NodeId("R"), new Rect(bx, 80, 100, 60), 0));
            Endpoint from = new Endpoint(new NodeId("L"), new Point(-300, 110), Side.EAST);
            Endpoint to = new Endpoint(new NodeId("R"), new Point(bx, 110), Side.WEST);
            RunResult run = ViaCandidateA.run(shapes, List.of(spec(DummyShape.VERTICAL_LINE, via("V", from, to, p(probe.original(), 110)), THROUGH_RIGHT)),
                    List.of(), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
            EdgeReport report = run.viaEdges().get(0);
            CoordinatePrecisionTest.RoundTrip simulated = CoordinatePrecisionTest.roundTrip(probe.original(), LibavoidEdgeRouter.COORDINATE_OFFSET);
            String actual = report.segments().isEmpty() ? "区間なし"
                    : "生の接合 x=" + report.segments().get(0).raw().end().x() + " dev=" + report.segments().get(0).rawEndDeviation();
            rows.put("VIA x=" + probe.original(), simulated.describe() + " | 実測 " + actual + " | " + report.outcome().status());
            assertEquals(simulated.kept(), probe.expectKept(), "模擬と手書きの期待: " + simulated.describe());
            if (!report.segments().isEmpty()) {
                assertEquals(simulated.restored(), report.segments().get(0).raw().end().x(), 0,
                        "読み取った生の値は模擬と一致 (文字列は推定、読み取り値は実測)");
                assertEquals(simulated.error(), report.segments().get(0).rawEndDeviation(), 1e-12, "生のずれは模擬と一致");
            }
            if (probe.expectKept()) {
                assertEquals(Status.OK, report.outcome().status(), () -> "保たれる座標: " + report.outcome().detail());
                assertEquals(0, report.joints().get(0).rawJointGap(), 0, "生の隔たり 0");
            } else {
                assertEquals(Status.ENDPOINT_MISMATCH, report.outcome().status(), () -> "失われる座標: " + report.outcome().detail());
                assertFalse(report.ok());
            }
        }

        // AUTO。L [-200,-30,w,60] の EAST (−200+w, 0) から R [100,-30,100,60] の WEST (100,0)。幅でポート x を変える
        for (PrecisionProbe probe : List.of(
                new PrecisionProbe("100.1 → ポート −99.9", -99.9, true),
                new PrecisionProbe("100.125 → ポート −99.875", -99.875, true),
                new PrecisionProbe("100.01 → ポート −99.99", -99.99, true),
                new PrecisionProbe("100.1234567 → ポート −99.8765433", -99.8765433, false))) {
            // 幅 = ポート x + 200。L の EAST ポートが probe.original() になる
            Node l = new Node(new NodeId("L"), new Rect(-200, -30, probe.original() + 200, 60), 0);
            Endpoint from = new Endpoint(new NodeId("L"), new Point(probe.original(), 0), Side.EAST);
            Endpoint to = new Endpoint(new NodeId("R"), new Point(100, 0), Side.WEST);
            Capture capture = new Capture();
            RoutingResult result = new LibavoidEdgeRouter(capture, TIMEOUT)
                    .route(new RoutingRequest(List.of(l, new Node(new NodeId("R"), new Rect(100, -30, 100, 60), 0)),
                            List.of(new RouteRequest(new EdgeId("AUTO"), from, to)), List.of()));
            CoordinatePrecisionTest.RoundTrip simulated = CoordinatePrecisionTest.roundTrip(probe.original(), LibavoidEdgeRouter.COORDINATE_OFFSET);
            double rawStart = capture.root == null ? Double.NaN
                    : ((ElkGraphMapper.RouteRead.Present) ElkGraphMapper.readRoute(capture.root.getContainedEdges().get(0), LibavoidEdgeRouter.COORDINATE_OFFSET)).route().start().x();
            rows.put("AUTO " + probe.what(), simulated.describe() + " | 実測 生の始点 x=" + rawStart + " | " + outcome(first(result)));
            assertEquals(simulated.kept(), probe.expectKept());
            assertEquals(simulated.restored(), rawStart, 0, "読み取った生の始点は模擬と一致");
            if (probe.expectKept()) {
                assertInstanceOf(RouteResult.Routed.class, first(result), "端点補正の内側なら AUTO は成功");
            } else {
                assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, ((RouteResult.Failed) first(result)).kind(),
                        "1e-6 を超えるずれは AUTO でも失敗になる (利用者の座標を丸めて通さない)");
            }
        }

        // 中心ポート。幅の半分が 0.05 刻み (保たれる) と 0.0625 刻み (失われる)
        for (PrecisionProbe probe : List.of(new PrecisionProbe("幅 100.1 → 中心 1050.05", 1050.05, true),
                new PrecisionProbe("幅 100.125 → 中心 1050.0625", 1050.0625, false))) {
            Node top = new Node(new NodeId("T"), new Rect(1000, -30, probe.original() - 1000, 60), 0);
            Endpoint from = new Endpoint(new NodeId("T"), new Point(probe.original(), 30), Side.SOUTH);
            Endpoint to = new Endpoint(new NodeId("U"), new Point(probe.original(), 400), Side.NORTH);
            Capture capture = new Capture();
            RoutingResult result = new LibavoidEdgeRouter(capture, TIMEOUT).route(new RoutingRequest(
                    List.of(top, new Node(new NodeId("U"), new Rect(1000, 400, 100, 60), 0)),
                    List.of(new RouteRequest(new EdgeId("AUTO"), from, to)), List.of()));
            CoordinatePrecisionTest.RoundTrip simulated = CoordinatePrecisionTest.roundTrip(probe.original(), LibavoidEdgeRouter.COORDINATE_OFFSET);
            double rawStart = ((ElkGraphMapper.RouteRead.Present) ElkGraphMapper.readRoute(capture.root.getContainedEdges().get(0), LibavoidEdgeRouter.COORDINATE_OFFSET)).route().start().x();
            rows.put("AUTO center " + probe.what(), simulated.describe() + " | 実測 生の始点 x=" + rawStart + " | " + outcome(first(result)));
            assertEquals(simulated.kept(), probe.expectKept());
            assertEquals(simulated.restored(), rawStart, 0);
            assertEquals(probe.expectKept(), first(result) instanceof RouteResult.Routed);
        }
        print("09a-5 coordinate precision", rows);
    }

    /** 1 辺の要求の結果。グラフ単位の失敗なら例外 (この試験では起きない)。 */
    private static RouteResult first(RoutingResult result) {
        return assertInstanceOf(RoutingResult.Completed.class, result).results().get(0);
    }

    // ---- 記録用 ----

    /** 経路の折れ数 (進行方向が変わった頂点の数)。長さ 0 の区間は読み飛ばす。 */
    static int bends(Polyline route) {
        var segments = route.segments();
        int bends = 0;
        Side previous = null;
        for (var segment : segments) {
            if (segment.from().equals(segment.to())) {
                continue;
            }
            Side current = ViaCandidateA.facing(segment.from(), segment.to());
            if (previous != null && current != previous) {
                bends++;
            }
            previous = current;
        }
        return bends;
    }

    /** 連結後の経路を元の辺と元の図形で再検証した結果を文字列にする (記録用)。 */
    static String reverify(ViaEdge edge, Polyline route, List<RoutingShape> shapes) {
        RouteConstraints.Violations violations = RouteConstraints.check(
                new RouteRequest(edge.edgeId(), edge.source(), edge.target()), route, RouteConstraints.forbiddenAreas(shapes));
        return violations.isEmpty() ? "なし" : violations.toString();
    }

    /** 生の接合座標・指定点との差・結果の点列・B・成否を並べる。 */
    static String describe(RunResult run, EdgeReport report) {
        StringBuilder sb = new StringBuilder();
        sb.append(report.outcome().status());
        if (!report.outcome().detail().isEmpty()) {
            sb.append(" [").append(report.outcome().detail()).append(']');
        }
        sb.append(" | route=").append(ViaCandidateA.describePoints(report.joined()));
        if (report.order() != null) {
            sb.append(" | order passed=").append(report.order().passed())
                    .append(" vertices=").append(report.order().explicitVertices())
                    .append(" mid=").append(report.order().midSegment());
        }
        if (!report.joints().isEmpty()) {
            sb.append(" | rawJoints=");
            for (int k = 0; k < report.joints().size(); k++) {
                JointReport joint = report.joints().get(k);
                sb.append('(').append(k).append(": end=").append(report.segments().get(k).raw().end())
                        .append(" start=").append(report.segments().get(k + 1).raw().start())
                        .append(" dev=").append(joint.rawEndDeviation()).append('/').append(joint.rawStartDeviation())
                        .append(" gap=").append(joint.rawJointGap()).append(" exact=").append(joint.exactRawJoint()).append(')');
            }
        }
        if (report.orderOnRaw() != null) {
            sb.append(" | orderOnRaw passed=").append(report.orderOnRaw().passed());
        }
        sb.append(" | segs=");
        for (var segment : report.segments()) {
            sb.append(segment.segment().segmentId().value()).append('=');
            sb.append(segment.rawAvailable() ? ViaCandidateA.describePoints(segment.raw()) : "なし");
            segment.routerRejection().ifPresent(r -> sb.append(" {router: ").append(r).append('}'));
            sb.append(' ');
        }
        sb.append("| starts=").append(run.processStarts()).append(" B=").append(run.buffer())
                .append(" (orig B=").append(run.bufferOfOriginalShapes()).append(')')
                .append(' ').append(run.nanos() / 1_000_000).append("ms");
        if (run.graphResult() instanceof RoutingResult.Failed failed) {
            sb.append(" | graph=").append(failed.kind());
        }
        if (!run.notes().isEmpty()) {
            sb.append(" | notes=").append(run.notes());
        }
        return sb.toString();
    }
}
