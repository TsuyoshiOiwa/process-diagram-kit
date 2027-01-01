package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.FixedRoute;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.RouteConstraints;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.DummyShape;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.EdgeReport;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.ItemResult;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.JointReport;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.Mode;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.Options;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.PortSides;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.RunResult;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.Status;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaCandidateA.ViaSpec;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaOrderChecker.HitKind;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaOrderChecker.Verdict;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 計画 09 の実プロセスでの調査。候補 A (必須通過点を仮想要素に置き、元の辺を区間に分けて現行ルーターで配線する)
 * を V01〜V12 で試し、結果を標準出力に記録する。結果書は docs/plans/09-via-review.md。
 *
 * <p>合否に使うのは、構造の不変条件 (元の辺ごとの結果件数・ID・順序、FIXED の不変、生成 ID が利用者の ID と衝突しても
 * 内部で別名にして元の ID で結果を返すこと。09b-4)、幾何だけで決まる「成功にしてはいけない」ケース、判定器の逆順の検出、
 * そして本環境で再現した方式の成否である。経路の形そのものは記録にとどめる。本番の API に試作コードを混ぜない。
 * 試作は {@link ViaCandidateA} (テスト用の範囲) に隔離する。
 *
 * <p>タイムアウトはすべてプロセス期限 10 秒 ({@link #TIMEOUT})。0 サイズの仮想要素は server が異常終了し、ELK の
 * 失敗時の待機 (500ms) のために 1 回約 0.5〜1 秒かかる。
 */
@Tag("integration")
class ViaFeasibilitySpikeTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    /** 基準図 (計画 §3)。矩形は [x, y, 幅, 高さ]。 */
    static final Rect A_BODY = new Rect(0, 80, 100, 60);
    static final Rect B_BODY = new Rect(400, 80, 100, 60);
    /** 注釈 (端点にならない true の図形) の本体 [190, 94, 120, 32] と余白 4。09 の試作ではラベルとしたが、ラベルは障害物にならない (ADR-0019 決定1)。 */
    static final Rect ANNOTATION_BODY = new Rect(190, 94, 120, 32);
    static final double ANNOTATION_MARGIN = 4;
    static final Endpoint PORT_A = new Endpoint(new NodeId("A"), new Point(100, 110), Side.EAST);
    static final Endpoint PORT_B = new Endpoint(new NodeId("B"), new Point(400, 110), Side.WEST);

    static Node nodeA(double margin) {
        return new Node(new NodeId("A"), A_BODY, margin, true);
    }

    static Node nodeB(double margin) {
        return new Node(new NodeId("B"), B_BODY, margin, true);
    }

    static List<Node> shapes(double margin, boolean annotation) {
        List<Node> shapes = new ArrayList<>();
        shapes.add(nodeA(margin));
        shapes.add(nodeB(margin));
        if (annotation) {
            shapes.add(annotation());
        }
        return shapes;
    }

    /** 注釈 (端点にならない true の図形)。 */
    static Node annotation() {
        return new Node(new NodeId("NOTE-001003"), ANNOTATION_BODY, ANNOTATION_MARGIN, true);
    }

    static RouteRequest autoF1() {
        return new RouteRequest(new EdgeId("F1"), PORT_A, PORT_B);
    }

    static ViaEdge via(String id, Point... points) {
        return new ViaEdge(new EdgeId(id), PORT_A, PORT_B, List.of(points));
    }

    static ViaSpec spec(ViaEdge edge, PortSides... sides) {
        return new ViaSpec(edge, List.of(sides));
    }

    static Point p(double x, double y) {
        return new Point(x, y);
    }

    /** 現行ルーターで 1 辺を AUTO 配線し、経路を返す。失敗なら理由を返す。 */
    static String auto(List<Node> shapes, RouteRequest edge) {
        RoutingResult result = new LibavoidEdgeRouter(ElkLayoutInvoker.DEFAULT, TIMEOUT)
                .route(new RoutingRequest(shapes, List.of(edge), List.of()));
        if (result instanceof RoutingResult.Completed completed && completed.results().get(0) instanceof RouteResult.Routed routed) {
            return ViaCandidateA.describePoints(routed.route());
        }
        return result.toString();
    }

    // ---- 09-1 対照 ----

    @Test
    void 対照_同じ両端のAUTOを現行ルーターで配線する() {
        String control = auto(shapes(0, false), autoF1());
        String withAnnotation = auto(shapes(0, true), autoF1());
        String margin4 = auto(shapes(4, false), autoF1());
        System.out.println("via control: AUTO margin 0 no annotation = " + control);
        System.out.println("via control: AUTO with annotation (margin 4) = " + withAnnotation);
        System.out.println("via control: AUTO margin 4 no annotation = " + margin4);
        // 対照は経路が得られることだけを必須とする (VIA 変換が原因の失敗と分けるための基準)
        assertFalse(control.startsWith("Failed"), control);
        assertFalse(withAnnotation.startsWith("Failed"), withAnnotation);
        assertFalse(margin4.startsWith("Failed"), margin4);
        assertEquals("(100.0, 110.0) → (400.0, 110.0)", control);
    }

    // ---- 09-2 候補 A ----

    @Test
    void V01_注釈なし_直線上の点_幅高さ0は異常終了し縦線は通過する() {
        // 直線 (100,110)→(400,110) 上の (250,110)。正解の方向 W>E を手動指定
        List<Node> shapes = shapes(0, false);
        ViaSpec spec = spec(via("V1", p(250, 110)), PortSides.THROUGH_EW);
        Map<String, String> rows = new LinkedHashMap<>();

        // 幅・高さ 0 (ADR-0002 の候補そのもの)。server が異常終了する。起動前検査 (09a) は 0×0 を除外するので、
        // 09 の実測を再現するためだけに検査を無効にする
        RunResult point = ViaCandidateA.run(shapes, List.of(spec), List.of(), Options.graph(DummyShape.POINT).withoutPreflight(), TIMEOUT);
        rows.put("0x0 GRAPH W>E", describe(point, point.viaEdges().get(0)));
        assertInstanceOf(RoutingResult.Failed.class, point.graphResult(), "幅・高さ 0 の仮想要素でグラフ全体が失敗する");
        assertEquals(RoutingFailureKind.ABNORMAL_EXIT, ((RoutingResult.Failed) point.graphResult()).kind());
        assertTrue(point.viaEdges().get(0).outcome().status() != Status.OK);

        // 縦線 (幅 0・高さ 1)。ピンが有限になるのは W/E だけ
        for (Mode mode : Mode.values()) {
            RunResult line = ViaCandidateA.run(shapes, List.of(spec), List.of(), new Options(DummyShape.VERTICAL_LINE, 0, mode), TIMEOUT);
            EdgeReport report = line.viaEdges().get(0);
            rows.put("0x1 " + mode + " W>E", describe(line, report));
            assertTrue(report.ok(), () -> "縦線の仮想要素で直進が通過する: " + describe(line, report));
            assertEquals(Polyline.of(p(100, 110), p(250, 110), p(400, 110)), report.joined(), "余計な迂回がない。必須点は頂点として残る");
            assertEquals(List.of(HitKind.VERTEX), report.order().hits().stream().map(h -> h.kind()).toList());
            assertEquals(mode == Mode.GRAPH ? 1 : 2, line.processStarts(), "GRAPH は 1 回、INDEPENDENT は区間数 (2) の起動");
            assertEquals(ElkGraphMapper.shapeBufferDistance(shapes, line.requests().get(0).edges()), line.buffer(),
                    "仮想要素 (余白 0) は B を変えない");
        }

        // 横線 (幅 1・高さ 0) に W/E を指定すると、退化した軸側のピンが NaN になる
        RunResult horizontal = ViaCandidateA.run(shapes, List.of(spec), List.of(), Options.graph(DummyShape.HORIZONTAL_LINE).withoutPreflight(),
                TIMEOUT);
        rows.put("1x0 GRAPH W>E", describe(horizontal, horizontal.viaEdges().get(0)));
        assertEquals(RoutingFailureKind.ABNORMAL_EXIT, ViaCandidateA.kindOf(horizontal.graphResult()));

        // 微小な正寸法と 1×1。ポートが中心から離れ、接合が合わない
        RunResult tiny = ViaCandidateA.run(shapes, List.of(spec), List.of(), Options.graph(DummyShape.TINY), TIMEOUT);
        rows.put("0.01x0.01 GRAPH W>E", describe(tiny, tiny.viaEdges().get(0)));
        assertEquals(Status.ENDPOINT_MISMATCH, tiny.viaEdges().get(0).outcome().status());
        RunResult unit = ViaCandidateA.run(shapes, List.of(spec), List.of(), Options.graph(DummyShape.UNIT), TIMEOUT);
        rows.put("1x1 GRAPH W>E", describe(unit, unit.viaEdges().get(0)));
        assertEquals(Status.JOINT_MISMATCH, unit.viaEdges().get(0).outcome().status());
        assertEquals(1.0, unit.viaEdges().get(0).joints().get(0).rawJointGap(), 0, "隔たりは仮想要素の幅");

        print("V01", rows);
    }

    @Test
    void V01b_到着側と出発側の全組み合わせ_有限なのは4通りで通過するのも4通り() {
        List<Node> shapes = shapes(0, false);
        ViaEdge edge = via("V1", p(250, 110));
        Map<String, String> rows = new LinkedHashMap<>();
        Map<Status, Integer> lineCounts = new TreeMap<>();
        Map<Status, Integer> unitCounts = new TreeMap<>();
        for (List<PortSides> sides : ViaCandidateA.allCombinations(1)) {
            RunResult unit = ViaCandidateA.run(shapes, List.of(new ViaSpec(edge, sides)), List.of(), Options.graph(DummyShape.UNIT), TIMEOUT);
            unitCounts.merge(unit.viaEdges().get(0).outcome().status(), 1, Integer::sum);
            // 縦線で異常終了する 12 通りをすべて起こすと 1 回 0.5 秒かかる。代表 (N>S) だけ記録し、残りは割り引く
            boolean finite = sides.get(0).arrival() != Side.NORTH && sides.get(0).arrival() != Side.SOUTH
                    && sides.get(0).departure() != Side.NORTH && sides.get(0).departure() != Side.SOUTH;
            if (finite || sides.equals(List.of(new PortSides(Side.NORTH, Side.SOUTH)))) {
                // N>S は異常終了するので、09 の実測を再現するためだけに起動前検査を無効にする (09a では通常の試験で起動しない)
                Options options = finite ? Options.graph(DummyShape.VERTICAL_LINE)
                        : Options.graph(DummyShape.VERTICAL_LINE).withoutPreflight();
                RunResult line = ViaCandidateA.run(shapes, List.of(new ViaSpec(edge, sides)), List.of(), options, TIMEOUT);
                EdgeReport report = line.viaEdges().get(0);
                lineCounts.merge(report.outcome().status(), 1, Integer::sum);
                rows.put(ViaCandidateA.describeSides(sides) + " | 0x1: " + shortDescribe(line, report)
                        + " | 1x1: " + shortDescribe(unit, unit.viaEdges().get(0)), "");
            } else {
                lineCounts.merge(Status.GRAPH_FAILED, 1, Integer::sum);
            }
        }
        // 縦線: 有限な 4 通り (W/E × W/E) はすべて通過する (3 通りは迂回を伴う)。N/S を含む 12 通りは異常終了し、
        // グラフ単位の失敗として返る (09a-7。09 では応答欠落 MISSING_RAW に数えていた)
        assertEquals(Map.of(Status.OK, 4, Status.GRAPH_FAILED, 12), lineCounts);
        // 1×1: 同じ辺を両側に使う 4 通りはポートが一致するが中心を通らず、残る 12 通りは接合が合わない
        assertEquals(Map.of(Status.JOINT_MISMATCH, 12, Status.VIA_ORDER_FAILED, 4), unitCounts);
        print("V01b (16 combos, 0x1 NaN rows counted without running except N>S)", rows);
    }

    @Test
    void V02_注釈あり_上側の点_AUTOと比較する() {
        List<Node> shapes = shapes(0, true);
        ViaEdge edge = via("V1", p(250, 60));
        ViaSpec manual = spec(edge, PortSides.THROUGH_EW);
        Map<String, String> rows = new LinkedHashMap<>();
        rows.put("heuristic sides (input only)", ViaCandidateA.describeSides(ViaCandidateA.heuristicSides(edge)));
        RunResult line = ViaCandidateA.run(shapes, List.of(manual), List.of(), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        EdgeReport report = line.viaEdges().get(0);
        rows.put("0x1 GRAPH W>E", describe(line, report));
        assertTrue(report.ok(), () -> describe(line, report));
        assertEquals(Polyline.of(p(100, 110), p(143, 110), p(143, 60), p(250, 60), p(357, 60), p(357, 110), p(400, 110)), report.joined());
        RunResult unit = ViaCandidateA.run(shapes, List.of(manual), List.of(), Options.graph(DummyShape.UNIT), TIMEOUT);
        rows.put("1x1 GRAPH W>E", describe(unit, unit.viaEdges().get(0)));
        assertEquals(Status.JOINT_MISMATCH, unit.viaEdges().get(0).outcome().status());
        RunResult indep = ViaCandidateA.run(shapes, List.of(manual), List.of(), Options.independent(DummyShape.VERTICAL_LINE), TIMEOUT);
        rows.put("0x1 INDEPENDENT W>E", describe(indep, indep.viaEdges().get(0)));
        assertEquals(report.joined(), indep.viaEdges().get(0).joined(), "区間ごとの独立配線でも同じ経路");
        assertEquals(2, indep.processStarts());
        print("V02", rows);
    }

    @Test
    void V03_注釈あり_2点_順序と折れ_逆順は成功にしない() {
        List<Node> shapes = shapes(0, true);
        ViaEdge edge = via("V1", p(150, 60), p(350, 60));
        ViaSpec heuristic = new ViaSpec(edge, ViaCandidateA.heuristicSides(edge));
        Map<String, String> rows = new LinkedHashMap<>();
        rows.put("heuristic sides (input only)", ViaCandidateA.describeSides(heuristic.sides()));
        RunResult run = ViaCandidateA.run(shapes, List.of(heuristic), List.of(), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        EdgeReport report = run.viaEdges().get(0);
        rows.put("0x1 GRAPH", describe(run, report));
        assertTrue(report.ok(), () -> describe(run, report));
        assertEquals(List.of(0, 1), report.order().explicitVertices(), "2 点とも頂点として明示される");
        assertEquals(Polyline.of(p(100, 110), p(125, 110), p(125, 60), p(150, 60), p(350, 60), p(375, 60), p(375, 110), p(400, 110)),
                report.joined());
        // 逆順を指定すると別の経路になり、正順で得た経路を逆順の指定で判定すると失敗する
        ViaEdge reversed = via("V1", p(350, 60), p(150, 60));
        RunResult rev = ViaCandidateA.run(shapes, List.of(new ViaSpec(reversed, ViaCandidateA.heuristicSides(reversed))), List.of(),
                Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        rows.put("reversed spec 0x1", describe(rev, rev.viaEdges().get(0)));
        assertNotEquals(report.joined(), rev.viaEdges().get(0).joined(), "X の昇順に並べ替えない");
        Verdict forwardRouteWithReversedSpec = ViaOrderChecker.check(report.joined(), reversed.viaPoints());
        rows.put("judge forward route with reversed spec", "passed=" + forwardRouteWithReversedSpec.passed()
                + " missing=" + forwardRouteWithReversedSpec.missing());
        assertFalse(forwardRouteWithReversedSpec.passed(), "逆順の結果を成功にしない");
        // 同一 JVM で 10 回 (要求ごとに新規プロセス)。点列と成否が初回と一致するか
        Set<String> distinct = new HashSet<>();
        for (int i = 0; i < 10; i++) {
            RunResult each = ViaCandidateA.run(shapes, List.of(heuristic), List.of(), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
            distinct.add(each.viaEdges().get(0).outcome().status() + " " + ViaCandidateA.describePoints(each.viaEdges().get(0).joined()));
        }
        rows.put("repeatability 10x same JVM", "distinct=" + distinct.size());
        assertEquals(1, distinct.size(), "10 回中 1 種類");
        // 2 点の全組み合わせは 16^2 = 256 通り。縦線で有限なのは 4^2 = 16 通りだけなので、それだけを実行する
        int ok = 0;
        List<String> okSides = new ArrayList<>();
        for (Side a0 : new Side[] {Side.WEST, Side.EAST}) {
            for (Side d0 : new Side[] {Side.WEST, Side.EAST}) {
                for (Side a1 : new Side[] {Side.WEST, Side.EAST}) {
                    for (Side d1 : new Side[] {Side.WEST, Side.EAST}) {
                        RunResult each = ViaCandidateA.run(shapes, List.of(spec(edge, new PortSides(a0, d0), new PortSides(a1, d1))),
                                List.of(), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
                        if (each.viaEdges().get(0).ok()) {
                            ok++;
                            okSides.add(ViaCandidateA.describeSides(List.of(new PortSides(a0, d0), new PortSides(a1, d1))) + ":len="
                                    + each.viaEdges().get(0).length());
                        }
                    }
                }
            }
        }
        rows.put("finite 16 of 256 combos", "OK=" + ok + " " + okSides);
        print("V03", rows);
    }

    @Test
    void V04_注釈なし_Xの降順_方向選択で自己重複する() {
        List<Node> shapes = shapes(0, false);
        ViaEdge edge = via("V1", p(300, 60), p(200, 160));
        ViaSpec heuristic = new ViaSpec(edge, ViaCandidateA.heuristicSides(edge));
        Map<String, String> rows = new LinkedHashMap<>();
        rows.put("heuristic sides (input only)", ViaCandidateA.describeSides(heuristic.sides()));
        RunResult run = ViaCandidateA.run(shapes, List.of(heuristic), List.of(), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        EdgeReport report = run.viaEdges().get(0);
        rows.put("0x1 GRAPH " + ViaCandidateA.describeSides(heuristic.sides()), describe(run, report));
        assertEquals(Status.OK, report.outcome().status(), "指定順の通過・再検証は満たす");
        assertEquals(List.of(0, 1), report.order().explicitVertices());
        assertEquals(2, countSelfOverlaps(report.joined()), "入力だけからの方向 (W>W, E>E) は必須点で折り返し、区間どうしが重なる: " + describe(run, report));
        assertFalse(ViaOrderChecker.check(report.joined(), List.of(p(200, 160), p(300, 60))).passed(), "X で並べ替えた指定とは違う");
        // 2 点とも直進 (E>W, W>E) にすると折り返しがない。経路は回り道になる
        ViaSpec through = spec(edge, new PortSides(Side.EAST, Side.WEST), new PortSides(Side.WEST, Side.EAST));
        RunResult clean = ViaCandidateA.run(shapes, List.of(through), List.of(), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        EdgeReport cleanReport = clean.viaEdges().get(0);
        rows.put("0x1 GRAPH E>W,W>E (manual)", describe(clean, cleanReport) + " | selfOverlaps=" + countSelfOverlaps(cleanReport.joined()));
        assertEquals(Status.OK, cleanReport.outcome().status(), describe(clean, cleanReport));
        // 折り返しはないが、到着側のピンへ東から回り込む区間が仮想要素のバッファ (0.5) のぶんだけ最初の区間と重なる
        assertTrue(countSelfOverlaps(cleanReport.joined()) < countSelfOverlaps(report.joined()),
                "直進の組合せのほうが重なりが少ない: " + countSelfOverlaps(cleanReport.joined()) + " vs " + countSelfOverlaps(report.joined()));
        assertEquals(0.5, overlapLength(cleanReport.joined().segments().get(0), cleanReport.joined().segments().get(cleanReport.joined().segments().size() - 1)), 0,
                "重なりは仮想要素のバッファ分 (0.5)");
        // 折れの自然な向き (W>S, N>E) は、直交する辺のピンが必要なので縦線では表せない。正方形は中心を通らない
        RunResult unit = ViaCandidateA.run(shapes, List.of(spec(edge, new PortSides(Side.WEST, Side.SOUTH),
                new PortSides(Side.NORTH, Side.EAST))), List.of(), Options.graph(DummyShape.UNIT), TIMEOUT);
        rows.put("1x1 GRAPH W>S,N>E (manual bend)", describe(unit, unit.viaEdges().get(0)));
        assertEquals(Status.JOINT_MISMATCH, unit.viaEdges().get(0).outcome().status());
        assertEquals(Math.sqrt(0.5), unit.viaEdges().get(0).joints().get(0).rawJointGap(), 1e-12);
        RunResult tiny = ViaCandidateA.run(shapes, List.of(spec(edge, new PortSides(Side.WEST, Side.SOUTH),
                new PortSides(Side.NORTH, Side.EAST))), List.of(), Options.graph(DummyShape.TINY), TIMEOUT);
        rows.put("0.01x0.01 GRAPH W>S,N>E (manual bend)", describe(tiny, tiny.viaEdges().get(0)));
        assertEquals(Status.ENDPOINT_MISMATCH, tiny.viaEdges().get(0).outcome().status());
        print("V04", rows);
    }

    @Test
    void V05_注釈あり_本体内部と余白内部_いずれも成功にしない() {
        List<Node> shapes = shapes(0, true);
        Map<String, String> rows = new LinkedHashMap<>();
        // 起動前検査 (09a) はこの入力を配線の前に拒否する。ここでは探索結果と再検証の証拠を残すため、検査を無効にする
        for (Point via : List.of(p(250, 110), p(250, 92))) {
            RunResult run = ViaCandidateA.run(shapes, List.of(spec(via("V1", via), PortSides.THROUGH_EW)), List.of(),
                    Options.graph(DummyShape.VERTICAL_LINE).withoutPreflight(), TIMEOUT);
            EdgeReport report = run.viaEdges().get(0);
            rows.put(via + " 0x1 W>E", describe(run, report));
            assertFalse(report.ok(), () -> via + " を通る経路は成功にしてはいけない: " + describe(run, report));
            // 入力上の矛盾 (必須点が第三者の禁止領域の内部) として区分する。探索結果も禁止領域を横切るので再検証でも弾かれる
            assertEquals(Status.INPUT_CONTRADICTION, report.outcome().status(), () -> describe(run, report));
            assertTrue(report.outcome().detail().contains("NOTE-001003"), report.outcome().detail());
            assertEquals(List.of("NOTE-001003"), report.reverify().crossedIds());
        }
        // 幾何上の許容。(250,110) は注釈本体の内部、(250,92) は余白の帯の内部。どちらも PDK の制約を満たす経路は存在しない
        Polyline hypothetical = Polyline.of(p(100, 110), p(250, 110), p(250, 92), p(250, 110), p(400, 110));
        RouteConstraints.Violations geometry = RouteConstraints.check(new RouteRequest(new EdgeId("V1"), PORT_A, PORT_B), hypothetical,
                RouteConstraints.forbiddenAreas(shapes));
        rows.put("hypothetical straight-through route", "violations=" + geometry);
        assertEquals(List.of("NOTE-001003"), geometry.crossedIds());
        print("V05", rows);
    }

    @Test
    void V06_注釈あり_禁止領域の境界と探索バッファの差() {
        List<Node> shapes = shapes(0, true);
        Map<String, String> rows = new LinkedHashMap<>();
        for (double y : List.of(90.0, 89.5)) {
            Point viaPoint = p(250, y);
            // 幾何上の許容。指定点を通る水平な経路が PDK の制約 (境界に触れるだけはよい) を満たすか
            Polyline alongBoundary = Polyline.of(p(100, 110), p(143, 110), p(143, y), p(357, y), p(357, 110), p(400, 110));
            RouteConstraints.Violations geometry = RouteConstraints.check(new RouteRequest(new EdgeId("V1"), PORT_A, PORT_B), alongBoundary,
                    RouteConstraints.forbiddenAreas(shapes));
            Verdict order = ViaOrderChecker.check(alongBoundary, List.of(viaPoint));
            RunResult run = ViaCandidateA.run(shapes, List.of(spec(via("V1", viaPoint), PortSides.THROUGH_EW)), List.of(),
                    Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
            EdgeReport report = run.viaEdges().get(0);
            rows.put("(250, " + y + ")", "geometry: violations=" + geometry + " orderPassed=" + order.passed()
                    + " | search: " + describe(run, report));
            assertTrue(geometry.isEmpty(), () -> "幾何上は許容 (境界に触れるだけ、または外側): " + geometry);
            assertTrue(order.passed());
        }
        print("V06", rows);
    }

    @Test
    void V07_Aの余白4_出口直進中の点と余白内で折れが必要な点() {
        List<Node> shapes = shapes(4, false);
        Map<String, String> rows = new LinkedHashMap<>();
        // (102,110): A の余白の帯 (100 < x < 104) の中で直進する点。連結後の経路は出口規則を満たす
        RunResult straight = ViaCandidateA.run(shapes, List.of(spec(via("V1", p(102, 110)), PortSides.THROUGH_EW)), List.of(),
                Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        EdgeReport straightReport = straight.viaEdges().get(0);
        rows.put("(102,110) 0x1 W>E", describe(straight, straightReport));
        assertTrue(straightReport.ok(), () -> "帯の中でも直進すれば通過できる: " + describe(straight, straightReport));
        assertEquals(Polyline.of(p(100, 110), p(102, 110), p(400, 110)), straightReport.joined());
        // 区間単位の検査 (現行ルーター) は、A を接続ノードとしない第 2 区間が A の帯を通るとして拒否する。
        // 連結後の再検証 (元の辺 A→B) は出口規則で許容する。区間単位の結果だけを鵜呑みにできない
        assertTrue(straightReport.segments().get(1).routerRejection().isPresent(),
                "第 2 区間は現行ルーターでは UNSATISFIABLE_CONSTRAINT: " + straightReport.segments().get(1).routerRejection());
        // (102,112): 帯の中で折れが必要な点。連結後の再検証で A への再侵入として弾く
        RunResult bend = ViaCandidateA.run(shapes, List.of(spec(via("V1", p(102, 112)), PortSides.THROUGH_EW)), List.of(),
                Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        EdgeReport bendReport = bend.viaEdges().get(0);
        rows.put("(102,112) 0x1 W>E", describe(bend, bendReport));
        assertFalse(bendReport.ok(), () -> "帯の中で折れる経路は許容しない: " + describe(bend, bendReport));
        assertEquals(Status.REVERIFY_FAILED, bendReport.outcome().status());
        assertEquals(List.of("A"), bendReport.reverify().crossedIds());
        print("V07", rows);
    }

    @Test
    void V08_小数座標_座標変換前後の誤差と原点を通る配置() {
        List<Node> shapes = shapes(0, false);
        Map<String, String> rows = new LinkedHashMap<>();
        // (250.25, 60.125)。6 桁のテキスト出力で 1060.125 が丸まるか
        RunResult fractional = ViaCandidateA.run(shapes, List.of(spec(via("V1", p(250.25, 60.125)), PortSides.THROUGH_EW)), List.of(),
                Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        EdgeReport fractionalReport = fractional.viaEdges().get(0);
        rows.put("(250.25, 60.125) 0x1 W>E", describe(fractional, fractionalReport));
        // 原点を通る別配置。L [-200,-30,100,60] の EAST (-100,0) から R [100,-30,100,60] の WEST (100,0) へ。必須点は原点
        Node left = new Node(new NodeId("L"), new Rect(-200, -30, 100, 60), 0, true);
        Node right = new Node(new NodeId("R"), new Rect(100, -30, 100, 60), 0, true);
        Endpoint from = new Endpoint(new NodeId("L"), new Point(-100, 0), Side.EAST);
        Endpoint to = new Endpoint(new NodeId("R"), new Point(100, 0), Side.WEST);
        List<Node> originShapes = List.of(left, right);
        for (Point viaPoint : List.of(p(0, 0), p(0.25, 0.125))) {
            ViaEdge edge = new ViaEdge(new EdgeId("V1"), from, to, List.of(viaPoint));
            RunResult run = ViaCandidateA.run(originShapes, List.of(spec(edge, PortSides.THROUGH_EW)), List.of(),
                    Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
            EdgeReport report = run.viaEdges().get(0);
            rows.put("origin via " + viaPoint + " 0x1 W>E", describe(run, report));
        }
        // テキスト出力の桁数を直接確かめる。L の幅を小数にして、始点の生の値を読む
        for (double width : List.of(100.1, 100.125, 100.1234567)) {
            Node l = new Node(new NodeId("L"), new Rect(-200, -30, width, 60), 0, true);
            Endpoint f = new Endpoint(new NodeId("L"), new Point(-200 + width, 0), Side.EAST);
            RunResult probe = ViaCandidateA.run(List.of(l, right), List.of(spec(new ViaEdge(new EdgeId("V1"), f, to, List.of(p(0, 0))),
                    PortSides.THROUGH_EW)), List.of(), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
            String rawStart = probe.viaEdges().get(0).segments().isEmpty() ? "?"
                    : String.valueOf(probe.viaEdges().get(0).segments().get(0).raw().start().x());
            rows.put("text precision probe: EAST x=" + (-200 + width), "raw start x=" + rawStart
                    + " deviation=" + (probe.viaEdges().get(0).segments().isEmpty() ? "?" : probe.viaEdges().get(0).segments().get(0).rawStartDeviation())
                    + " status=" + probe.viaEdges().get(0).outcome().status());
        }
        print("V08", rows);
    }

    @Test
    void V09_重複点_連続_始終点と一致_非連続() {
        List<Node> shapes = shapes(0, false);
        Map<String, String> rows = new LinkedHashMap<>();
        List<List<Point>> specs = List.of(
                List.of(p(250, 110), p(250, 110)),           // 連続する同一点
                List.of(p(100, 110)),                        // 始点と一致
                List.of(p(400, 110)),                        // 終点と一致
                List.of(p(250, 110), p(250, 60), p(250, 110)), // 非連続の同一点 (戻ってくる)
                List.of(p(250, 110), p(300, 110), p(250, 110))); // 非連続の同一点 (往復)
        // 3 番目の指定は規則が N/S のピンを選び、異常終了する。09 の実測を再現するためだけに起動前検査を無効にする
        for (List<Point> vias : specs) {
            ViaEdge edge = via("V1", vias.toArray(Point[]::new));
            ViaSpec heuristic = new ViaSpec(edge, ViaCandidateA.heuristicSides(edge));
            RunResult run = ViaCandidateA.run(shapes, List.of(heuristic), List.of(), Options.graph(DummyShape.VERTICAL_LINE).withoutPreflight(),
                    TIMEOUT);
            EdgeReport report = run.viaEdges().get(0);
            String samePass = report.joined() == null ? "-"
                    : String.valueOf(ViaOrderChecker.check(report.joined(), vias, true).passed());
            rows.put(vias + " sides=" + ViaCandidateA.describeSides(heuristic.sides()), describe(run, report)
                    + " | judge samePass=" + samePass);
        }
        print("V09", rows);
    }

    @Test
    void V10_同一ポートからAUTOとVIA_別のVIA_FIXEDを加える() {
        List<Node> shapes = shapes(0, true);
        RouteRequest auto = autoF1();
        ViaSpec upper = spec(via("V2", p(250, 60)), PortSides.THROUGH_EW);
        ViaSpec lower = spec(via("V3", p(250, 160)), PortSides.THROUGH_EW);
        FixedRoute fixed = new FixedRoute(new EdgeId("F4"), Polyline.of(p(100, 110), p(143, 110), p(143, 200), p(357, 200), p(357, 110), p(400, 110)));
        Polyline fixedBefore = fixed.route();
        Map<String, String> rows = new LinkedHashMap<>();
        // 対照: AUTO だけ、AUTO + VIA 1 本
        RunResult control = ViaCandidateA.run(shapes, List.of(), List.of(auto), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        RunResult oneVia = ViaCandidateA.run(shapes, List.of(upper), List.of(auto), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        RunResult all = ViaCandidateA.run(shapes, List.of(upper, lower), List.of(auto), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        rows.put("AUTO alone", "F1=" + outcome(control.autoResults().get(0)) + " starts=" + control.processStarts());
        rows.put("AUTO + V2(250,60)", "F1=" + outcome(oneVia.autoResults().get(0)) + " | " + describe(oneVia, oneVia.viaEdges().get(0)));
        rows.put("AUTO + V2(250,60) + V3(250,160)", "F1=" + outcome(all.autoResults().get(0))
                + " | V2: " + shortDescribe(all, all.viaEdges().get(0))
                + " | V3: " + shortDescribe(all, all.viaEdges().get(1))
                + " | starts=" + all.processStarts() + " B=" + all.buffer() + " " + all.nanos() / 1_000_000 + "ms");
        // 元の辺ごとに 1 件、入力順 (AUTO, V2, V3)。仮の辺は結果に含めない
        assertEquals(3, 1 + all.viaEdges().size(), "元の辺 3 本に対して結果 3 件 (AUTO 1 + VIA 2)");
        assertEquals(List.of(new EdgeId("F1")), all.autoResults().stream().map(RouteResult::edgeId).toList());
        assertEquals(List.of(new EdgeId("V2"), new EdgeId("V3")), all.viaEdges().stream().map(e -> e.spec().edge().edgeId()).toList());
        assertEquals(1, all.processStarts(), "1 グラフ = 1 プロセス");
        // 他辺への影響。AUTO の経路が対照と同じか
        String controlRoute = outcome(control.autoResults().get(0));
        rows.put("other edge F1 vs control", controlRoute + " -> " + outcome(all.autoResults().get(0)));
        // FIXED は試作に渡さないので不変 (参照も点列も同じ)
        assertSame(fixedBefore, fixed.route());
        assertEquals(fixedBefore, fixed.route());
        assertEquals(6, fixed.route().points().size());
        print("V10", rows);
    }

    @Test
    void V11_通過可能なVIA_通過不能なVIA_正常なAUTOの混在() {
        List<Node> shapes = shapes(0, true);
        RouteRequest auto = autoF1();
        ViaSpec passable = spec(via("V2", p(250, 60)), PortSides.THROUGH_EW);
        // 通過不能。注釈本体の内部
        ViaSpec impassable = spec(via("V3", p(250, 110)), PortSides.THROUGH_EW);
        Map<String, String> rows = new LinkedHashMap<>();
        // 起動前検査 (09a) は V3 を配線の前に除外する。ここでは「区間の欠落はないが再検証で弾かれる」という 09 の証拠を
        // 残すため、検査を無効にする。除外する場合の比較は ViaVerificationSpikeTest (09a-7) に置く
        RunResult mixed = ViaCandidateA.run(shapes, List.of(passable, impassable), List.of(auto),
                Options.graph(DummyShape.VERTICAL_LINE).withoutPreflight(), TIMEOUT);
        RunResult withoutBad = ViaCandidateA.run(shapes, List.of(passable), List.of(auto), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        rows.put("mixed", "F1=" + outcome(mixed.autoResults().get(0))
                + " | V2: " + shortDescribe(mixed, mixed.viaEdges().get(0))
                + " | V3: " + shortDescribe(mixed, mixed.viaEdges().get(1))
                + " | starts=" + mixed.processStarts() + " " + mixed.nanos() / 1_000_000 + "ms");
        rows.put("without V3", "F1=" + outcome(withoutBad.autoResults().get(0)) + " | V2: " + shortDescribe(withoutBad, withoutBad.viaEdges().get(0)));
        // 失敗は局所化される。元の辺ごとに 1 件、入力順 (F1, V2, V3)。通過不能な V3 だけが失敗する
        assertEquals(3, 1 + mixed.viaEdges().size());
        assertTrue(mixed.viaEdges().get(0).ok(), shortDescribe(mixed, mixed.viaEdges().get(0)));
        assertEquals(Status.INPUT_CONTRADICTION, mixed.viaEdges().get(1).outcome().status());
        assertEquals(2, mixed.viaEdges().get(1).segments().size(), "区間の欠落はない (2 区間とも応答がある)");
        assertTrue(mixed.viaEdges().get(1).segments().stream().allMatch(s -> s.rawAvailable()));
        assertInstanceOf(RouteResult.Routed.class, mixed.autoResults().get(0), "AUTO は配線される");
        // 仮の辺 ID が結果に紛れ込まない
        List<EdgeId> ids = new ArrayList<>();
        ids.addAll(mixed.autoResults().stream().map(RouteResult::edgeId).toList());
        mixed.viaEdges().forEach(e -> ids.add(e.spec().edge().edgeId()));
        assertEquals(List.of(new EdgeId("F1"), new EdgeId("V2"), new EdgeId("V3")), ids);
        print("V11", rows);
    }

    /**
     * 生成 ID が利用者の ID と衝突しても、内部で別名にして処理を続ける (09b-4)。
     * 09・09a の試験は「生成 ID が 1 つでも衝突したら全 VIA を ID_COLLISION にして起動しない」ことを確認していた。
     * 利用者が有効な ID を選んだことだけで配線を失敗させないよう、契約を変えた。詳細な試験は
     * {@link ViaMixedSpikeTest} の B11〜B14。
     */
    @Test
    void IDが利用者のIDと衝突しても内部で別名にして処理を続ける() {
        List<Node> shapes = shapes(0, false);
        // 利用者の辺 ID "V1#0" は区間 0 の既定の内部 ID と同じ。図形 ID "__via__V1#0" は仮想要素の既定の内部 ID と同じ
        RouteRequest userEdge = new RouteRequest(new EdgeId("V1#0"), PORT_A, PORT_B);
        RunResult edgeCollision = ViaCandidateA.run(shapes, List.of(spec(via("V1", p(250, 110)), PortSides.THROUGH_EW)), List.of(userEdge),
                Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        assertEquals(Status.OK, edgeCollision.viaEdges().get(0).outcome().status(), "VIA は元の ID のまま成功");
        assertEquals(List.of("V1:OK", "V1#0=Routed"), edgeCollision.results().stream().map(ItemResult::describe).toList(), "結果は元の ID");
        assertEquals(1, edgeCollision.processStarts(), "衝突しても起動する");
        assertEquals(List.of("V1#0", "V1#0~1", "V1#1"), edgeCollision.requests().get(0).edges().stream().map(e -> e.edgeId().value()).toList(),
                "AUTO は元の ID。区間 0 だけ別名");
        List<Node> withUserShape = new ArrayList<>(shapes);
        withUserShape.add(new Node(new NodeId("__via__V1#0"), new Rect(600, 600, 10, 10), 0, true));
        RunResult shapeCollision = ViaCandidateA.run(withUserShape, List.of(spec(via("V1", p(250, 110)), PortSides.THROUGH_EW)), List.of(),
                Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        assertEquals(Status.OK, shapeCollision.viaEdges().get(0).outcome().status());
        assertEquals(1, shapeCollision.processStarts());
        assertEquals(List.of("A", "B", "__via__V1#0", "__via__V1#0~1"),
                shapeCollision.requests().get(0).nodes().stream().map(n -> n.id().value()).toList(), "図形の ID は不変。仮想要素だけ別名");
        // 衝突しない ID なら別名にしない (対照)
        RunResult noCollision = ViaCandidateA.run(shapes, List.of(spec(via("V1", p(250, 110)), PortSides.THROUGH_EW)),
                List.of(new RouteRequest(new EdgeId("F1"), PORT_A, PORT_B)), Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
        assertEquals(Status.OK, noCollision.viaEdges().get(0).outcome().status());
        assertEquals(1, noCollision.processStarts());
        assertEquals(List.of(), noCollision.plan().renamed());
        assertEquals(noCollision.viaEdges().get(0).joined(), edgeCollision.viaEdges().get(0).joined(), "ID の別名は経路に影響しない");
        assertEquals(((RouteResult.Routed) noCollision.autoResults().get(0)).route(),
                ((RouteResult.Routed) edgeCollision.autoResults().get(0)).route(), "AUTO の点列も同じ (ID の違いだけ)");
        System.out.println("via ID collision (09b-4): edge id -> " + edgeCollision.describeResults() + " renamed=" + edgeCollision.plan().renamed()
                + ", shape id -> " + shapeCollision.describeResults() + " renamed=" + shapeCollision.plan().renamed()
                + ", no collision -> " + noCollision.describeResults() + " renamed=" + noCollision.plan().renamed());
    }

    // ---- V12 ----

    /** グリッドの辺を VIA に置き換えるときの指定。 */
    record GridVia(EdgeId edgeId, Point via, PortSides sides, DummyShape dummy, boolean onRoute) {
    }

    @Test
    void V12_10x10の一部をVIAに置換_余白0と4_各10回() {
        for (double margin : List.of(0.0, 4.0)) {
            for (boolean onRoute : List.of(true, false)) {
                RoutingRequest grid = LibavoidEdgeRouterIntegrationTest.gridCase(10, 10, margin);
                // 対照。すべて AUTO で配線した経路を記録する
                RoutingResult baselineResult = new LibavoidEdgeRouter(ElkLayoutInvoker.DEFAULT, TIMEOUT).route(grid);
                RoutingResult.Completed baseline = assertInstanceOf(RoutingResult.Completed.class, baselineResult);
                assertEquals(grid.edges().size(), baseline.results().size());
                Map<EdgeId, RouteResult> baselineById = new LinkedHashMap<>();
                baseline.results().forEach(r -> baselineById.put(r.edgeId(), r));

                List<GridVia> vias = pickGridVias(grid, baseline, 8, onRoute);
                List<ViaSpec> specs = new ArrayList<>();
                Set<EdgeId> viaIds = new HashSet<>();
                for (GridVia via : vias) {
                    RouteRequest original = grid.edges().stream().filter(e -> e.edgeId().equals(via.edgeId())).findFirst().orElseThrow();
                    specs.add(new ViaSpec(new ViaEdge(via.edgeId(), original.source(), original.target(), List.of(via.via())), List.of(via.sides())));
                    viaIds.add(via.edgeId());
                }
                List<RouteRequest> rest = grid.edges().stream().filter(e -> !viaIds.contains(e.edgeId())).toList();

                // 同一 JVM で 10 回 (要求ごとに新規プロセス)。辺 ID ごとの点列・成否の種類数、成功辺数、起動数、時間を記録する
                Map<EdgeId, Set<String>> distinct = new LinkedHashMap<>();
                List<Long> millis = new ArrayList<>();
                int[] okCounts = new int[10];
                List<RunResult> runs = new ArrayList<>();
                for (int i = 0; i < 10; i++) {
                    RunResult run = ViaCandidateA.run(grid.nodes(), specs, rest, Options.graph(DummyShape.VERTICAL_LINE), TIMEOUT);
                    runs.add(run);
                    okCounts[i] = run.okEdges().size();
                    millis.add(run.nanos() / 1_000_000);
                    for (EdgeReport report : run.viaEdges()) {
                        distinct.computeIfAbsent(report.spec().edge().edgeId(), k -> new HashSet<>())
                                .add(report.outcome().status() + " " + ViaCandidateA.describePoints(report.joined()));
                    }
                    for (RouteResult result : run.autoResults()) {
                        distinct.computeIfAbsent(result.edgeId(), k -> new HashSet<>()).add(outcome(result));
                    }
                }
                int distinctKinds = (int) distinct.values().stream().filter(s -> s.size() > 1).count();
                List<Long> sorted = new ArrayList<>(millis);
                sorted.sort(Long::compare);
                long median = (sorted.get(4) + sorted.get(5)) / 2;
                long max = sorted.get(9);
                // 他辺への影響。VIA にしていない辺の経路が対照 (すべて AUTO) と変わるか
                RunResult first = runs.get(0);
                int changed = 0;
                for (RouteResult result : first.autoResults()) {
                    RouteResult base = baselineById.get(result.edgeId());
                    if (!outcome(base).equals(outcome(result))) {
                        changed++;
                    }
                }
                // 独立配線との比較 (1 回)。起動数と時間
                RunResult independent = ViaCandidateA.run(grid.nodes(), specs, rest, Options.independent(DummyShape.VERTICAL_LINE), TIMEOUT);
                // 対照 (すべて AUTO) の 10 回も同じ条件で測る
                List<Long> baselineMillis = new ArrayList<>();
                Set<String> baselineDistinct = new HashSet<>();
                for (int i = 0; i < 10; i++) {
                    long start = System.nanoTime();
                    RoutingResult each = new LibavoidEdgeRouter(ElkLayoutInvoker.DEFAULT, TIMEOUT).route(grid);
                    baselineMillis.add((System.nanoTime() - start) / 1_000_000);
                    baselineDistinct.add(outcome(((RoutingResult.Completed) each).results().get(0)));
                }
                List<Long> baselineSorted = new ArrayList<>(baselineMillis);
                baselineSorted.sort(Long::compare);
                Map<Status, Integer> firstStatuses = new TreeMap<>();
                first.viaEdges().forEach(e -> firstStatuses.merge(e.outcome().status(), 1, Integer::sum));
                System.out.println("via V12: margin=" + margin + " " + (onRoute ? "on-route" : "off-route") + " vias=" + vias.size()
                        + " of " + grid.edges().size() + " edges | statuses(run1)=" + firstStatuses
                        + " | okCounts=" + Arrays.toString(okCounts) + " | starts/run=" + first.processStarts() + " B=" + first.buffer()
                        + " | VIA graph ms median=" + median + " max=" + max + " | AUTO baseline ms median="
                        + (baselineSorted.get(4) + baselineSorted.get(5)) / 2 + " max=" + baselineSorted.get(9)
                        + " | distinct across 10 runs: edgesWithMultipleKinds=" + distinctKinds + " | other edges changed vs baseline=" + changed
                        + "/" + rest.size() + " | INDEPENDENT starts=" + independent.processStarts() + " ms=" + independent.nanos() / 1_000_000
                        + " ok=" + independent.okEdges().size());
                for (GridVia via : vias) {
                    EdgeReport report = first.viaEdges().stream().filter(e -> e.spec().edge().edgeId().equals(via.edgeId())).findFirst().orElseThrow();
                    System.out.println("via   " + via.edgeId().value() + " via=" + via.via() + " sides=" + ViaCandidateA.describeSides(List.of(via.sides()))
                            + " dummy=" + via.dummy().label() + " | " + shortDescribe(first, report)
                            + " | baseline=" + outcome(baselineById.get(via.edgeId())) + " | distinct=" + distinct.get(via.edgeId()).size());
                }
                // 不変条件。元の辺ごとに 1 件、ID は入力の部分列、起動は 1 回、B は元の図形から計算した値
                assertEquals(specs.size(), first.viaEdges().size());
                assertEquals(rest.size(), first.autoResults().size());
                assertEquals(1, first.processStarts());
                assertEquals(ElkGraphMapper.shapeBufferDistance(grid.nodes(), first.requests().get(0).edges()), first.buffer());
                assertEquals(specs.size() + rest.size(), grid.edges().size());
                assertEquals(specs.size() * 2 + rest.size(), independent.processStarts(),
                        "独立配線は区間ごと (VIA は 2 区間) と他の AUTO 1 辺ごとに 1 起動");
            }
        }
    }

    /** 長さ 60 以上の直線区間を持つ辺を先頭から {@code count} 本選ぶ。必須点は区間の中点 (on-route) か、そこから垂直に 20pxずらした点 (off-route)。 */
    static List<GridVia> pickGridVias(RoutingRequest grid, RoutingResult.Completed baseline, int count, boolean onRoute) {
        List<GridVia> result = new ArrayList<>();
        for (RouteRequest edge : grid.edges()) {
            if (result.size() >= count) {
                break;
            }
            RouteResult routeResult = baseline.find(edge.edgeId()).orElseThrow();
            if (!(routeResult instanceof RouteResult.Routed routed)) {
                continue;
            }
            for (Segment segment : routed.route().segments()) {
                boolean horizontal = segment.from().y() == segment.to().y();
                double length = Math.abs(horizontal ? segment.to().x() - segment.from().x() : segment.to().y() - segment.from().y());
                if (length < 60) {
                    continue;
                }
                Point mid = new Point((segment.from().x() + segment.to().x()) / 2, (segment.from().y() + segment.to().y()) / 2);
                Point via = onRoute ? mid
                        : horizontal ? new Point(mid.x(), mid.y() + 20) : new Point(mid.x() + 20, mid.y());
                // 方向は対照の経路 (その点を通る区間の向き) から決める。経路を知ったうえでの指定
                PortSides sides = ViaCandidateA.sidesFromBaselineRoute(routed.route(), mid);
                result.add(new GridVia(edge.edgeId(), via, sides, horizontal ? DummyShape.VERTICAL_LINE : DummyShape.HORIZONTAL_LINE, onRoute));
                break;
            }
        }
        return result;
    }

    // ---- 記録用 ----

    static String outcome(RouteResult result) {
        if (result instanceof RouteResult.Routed routed) {
            return ViaCandidateA.describePoints(routed.route());
        }
        return result.toString();
    }

    static String shortDescribe(RunResult run, EdgeReport report) {
        StringBuilder sb = new StringBuilder();
        sb.append(report.outcome().status());
        if (!report.outcome().detail().isEmpty()) {
            sb.append(" [").append(report.outcome().detail()).append(']');
        }
        sb.append(" len=").append(report.length());
        sb.append(" rawJoints=");
        for (JointReport joint : report.joints()) {
            sb.append('(').append(joint.rawEndDeviation()).append('/').append(joint.rawStartDeviation()).append(')');
        }
        sb.append(" starts=").append(run.processStarts());
        return sb.toString();
    }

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
            sb.append(" | joints(raw)=");
            for (JointReport joint : report.joints()) {
                sb.append('(').append(joint.viaIndex()).append(": end=").append(joint.rawEndDeviation())
                        .append(" start=").append(joint.rawStartDeviation()).append(" gap=").append(joint.rawJointGap())
                        .append(" exactRaw=").append(joint.exactRawJoint()).append(')');
            }
        }
        if (report.orderOnRaw() != null) {
            sb.append(" | orderOnRaw passed=").append(report.orderOnRaw().passed());
        }
        sb.append(" | segs=");
        for (var segment : report.segments()) {
            sb.append(segment.segment().segmentId().value()).append('=');
            if (segment.rawAvailable()) {
                sb.append(ViaCandidateA.describePoints(segment.snapped()));
            } else {
                sb.append("なし");
            }
            segment.routerRejection().ifPresent(r -> sb.append(" {router: ").append(r).append('}'));
            sb.append(' ');
        }
        sb.append("| starts=").append(run.processStarts()).append(" B=").append(run.buffer())
                .append(" (orig B=").append(run.bufferOfOriginalShapes()).append(')')
                .append(" ").append(run.nanos() / 1_000_000).append("ms");
        if (run.graphResult() instanceof RoutingResult.Failed failed) {
            sb.append(" | graph=").append(failed.kind()).append(": ").append(truncate(failed.reason()));
        }
        if (!run.notes().isEmpty()) {
            sb.append(" | notes=").append(run.notes());
        }
        return sb.toString();
    }

    private static String truncate(String reason) {
        int assertion = reason.indexOf("Assertion");
        return assertion < 0 ? reason : reason.substring(0, Math.min(reason.length(), assertion + 45)) + "…";
    }

    /** 経路が自分自身と重なる区間の数 (向きは問わない)。 */
    static int countSelfOverlaps(Polyline route) {
        List<Segment> segments = route.segments();
        int overlaps = 0;
        for (int i = 0; i < segments.size(); i++) {
            for (int j = i + 1; j < segments.size(); j++) {
                if (overlapLength(segments.get(i), segments.get(j)) > 0) {
                    overlaps++;
                }
            }
        }
        return overlaps;
    }

    static double overlapLength(Segment a, Segment b) {
        boolean aHorizontal = a.from().y() == a.to().y();
        boolean bHorizontal = b.from().y() == b.to().y();
        if (aHorizontal != bHorizontal) {
            return 0;
        }
        if (aHorizontal) {
            if (a.from().y() != b.from().y()) {
                return 0;
            }
            return Math.min(Math.max(a.from().x(), a.to().x()), Math.max(b.from().x(), b.to().x()))
                    - Math.max(Math.min(a.from().x(), a.to().x()), Math.min(b.from().x(), b.to().x()));
        }
        if (a.from().x() != b.from().x()) {
            return 0;
        }
        return Math.min(Math.max(a.from().y(), a.to().y()), Math.max(b.from().y(), b.to().y()))
                - Math.max(Math.min(a.from().y(), a.to().y()), Math.min(b.from().y(), b.to().y()));
    }

    static void print(String id, Map<String, String> rows) {
        System.out.println("via " + id + ":");
        rows.forEach((key, value) -> System.out.println("via   " + key + " | " + value));
    }
}
