package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;
import io.github.tsuyoshioiwa.pdk.layout.EdgeLabelResult;
import io.github.tsuyoshioiwa.pdk.layout.EdgeLabelWarning;
import io.github.tsuyoshioiwa.pdk.layout.EdgeLabelWarningCode;
import io.github.tsuyoshioiwa.pdk.layout.LabelLine;
import io.github.tsuyoshioiwa.pdk.layout.LayoutDiagnostic;
import io.github.tsuyoshioiwa.pdk.layout.LayoutDiagnosticCode;
import io.github.tsuyoshioiwa.pdk.layout.PlacedEdgeLabel;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RouteWarning;
import io.github.tsuyoshioiwa.pdk.routing.RouteWarningKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import io.github.tsuyoshioiwa.pdk.validation.Diagnostic;
import io.github.tsuyoshioiwa.pdk.validation.DiagnosticCode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 各工程の診断の変換と表示順の整列をプロセスなしで試験する (ADR-0023 決定1・3・4)。
 * 共通例 P2 (要求 1 は flow-004 だけ NO_ROUTE、要求 2 は TIMEOUT、要求 3 は未実行) は
 * docs/plans/14-15-implementation-plan.md。
 */
class DiagnosticsTest {

    private static final String DIAGRAM = "D1";

    /** VIA で実際に返る文言の例 (LibavoidEdgeRouterViaTest、docs/design/engine/routing/via.md)。内部 ID (区間 {@code V2#n}、別名 {@code ~n}、仮想要素 {@code __via__…}) は出ない。 */
    private static final String VIA_CROSSING =
            "辺「V2」の区間 0 と区間 1 が Point[x=300.0, y=80.0] で交差する";
    private static final String VIA_REVISIT =
            "辺「V2」が Point[x=250.0, y=60.0] を再訪する (初回は必須点 0、再訪は区間 2)";
    private static final String VIA_GRAPH_FAILURE = "応答に辺「V2」の区間 1 の経路がない";
    private static final String VIA_EDGE_FAILURE =
            "区間 1: 始点 Point[x=251.0, y=60.0] が接続元 Point[x=250.0, y=60.0] に一致しない";

    private static final EdgeId V2 = new EdgeId("V2");
    private static final Polyline TWO_POINTS = Polyline.of(new Point(100, 110), new Point(400, 110));

    // ---------------------------------------------------------------- 整列 (ADR-0023 決定4)

    @Test
    void 整列はseverityを最優先する_WARNINGは先の工程でもERRORの後になる() {
        BuildDiagnostic warningAtLayout = diag(Severity.WARNING, Phase.LAYOUT, "FIXED_FORBIDDEN_AREA_INTRUSION",
                List.of("a"), "あ");
        BuildDiagnostic errorAtOutput = diag(Severity.ERROR, Phase.OUTPUT, "Z_CODE", List.of("z"), "ん");

        assertEquals(List.of(errorAtOutput, warningAtLayout), Diagnostics.sorted(List.of(warningAtLayout, errorAtOutput)));
        assertEquals(List.of(errorAtOutput, warningAtLayout), Diagnostics.sorted(List.of(errorAtOutput, warningAtLayout)));
    }

    @Test
    void 整列はphaseを宣言順で比較し_アルファベット順にはしない() {
        // アルファベット順なら OUTPUT、EDGE_LABEL_LAYOUT、RENDER が先になる組。宣言順 (工程順) では後ろ
        List<BuildDiagnostic> input = List.of(
                diag(Severity.ERROR, Phase.OUTPUT, "A", List.of(), "同一"),
                diag(Severity.ERROR, Phase.ROUTING, "Z", List.of(), "同一"),
                diag(Severity.ERROR, Phase.EDGE_LABEL_LAYOUT, "A", List.of(), "同一"),
                diag(Severity.ERROR, Phase.SCENE, "Z", List.of(), "同一"),
                diag(Severity.ERROR, Phase.RENDER, "A", List.of(), "同一"));
        assertTrue("EDGE_LABEL_LAYOUT".compareTo("ROUTING") < 0, "前提: アルファベット順だと EDGE_LABEL_LAYOUT が先");
        assertTrue("OUTPUT".compareTo("ROUTING") < 0, "前提: アルファベット順だと OUTPUT が先");
        assertTrue("RENDER".compareTo("SCENE") < 0, "前提: アルファベット順だと RENDER が先");

        List<String> expected = List.of("ROUTING", "EDGE_LABEL_LAYOUT", "SCENE", "RENDER", "OUTPUT");
        assertEquals(expected, Diagnostics.sorted(input).stream().map(d -> d.phase().name()).toList());
        assertEquals(expected, Diagnostics.sorted(reversed(input)).stream().map(d -> d.phase().name()).toList());
    }

    @Test
    void 整列はphaseが同じならtargetIdsを先頭から辞書順で比較する() {
        BuildDiagnostic b = diag(Severity.ERROR, Phase.ROUTING, "T", List.of("b"), "同一");
        BuildDiagnostic ac = diag(Severity.ERROR, Phase.ROUTING, "T", List.of("a", "c"), "同一");
        // 先頭の ID で決まる (短い方が先ではない)
        assertEquals(List.of(ac, b), Diagnostics.sorted(List.of(b, ac)));
    }

    @Test
    void 整列はtargetIdsの共通部分が同じなら短い方を先にする() {
        BuildDiagnostic a = diag(Severity.ERROR, Phase.ROUTING, "T", List.of("a"), "同一");
        BuildDiagnostic ab = diag(Severity.ERROR, Phase.ROUTING, "T", List.of("a", "b"), "同一");
        BuildDiagnostic empty = diag(Severity.ERROR, Phase.ROUTING, "T", List.of(), "同一");

        assertEquals(List.of(a, ab), Diagnostics.sorted(List.of(ab, a)));
        assertEquals(List.of(empty, a, ab), Diagnostics.sorted(List.of(ab, empty, a)));
    }

    @Test
    void 整列はtargetIdsの第2IDで決まる() {
        BuildDiagnostic ac = diag(Severity.ERROR, Phase.ROUTING, "T", List.of("a", "c"), "同一");
        BuildDiagnostic ab = diag(Severity.ERROR, Phase.ROUTING, "T", List.of("a", "b"), "同一");
        BuildDiagnostic abd = diag(Severity.ERROR, Phase.ROUTING, "T", List.of("a", "b", "d"), "同一");

        assertEquals(List.of(ab, abd, ac), Diagnostics.sorted(List.of(ac, abd, ab)));
        assertEquals(List.of(ab, abd, ac), Diagnostics.sorted(List.of(abd, ab, ac)));
    }

    @Test
    void 整列はtargetIdsが両方空ならcodeで決める_空は空でないより先() {
        BuildDiagnostic emptyB = diag(Severity.ERROR, Phase.ROUTING, "B", List.of(), "同一");
        BuildDiagnostic emptyA = diag(Severity.ERROR, Phase.ROUTING, "A", List.of(), "同一");
        BuildDiagnostic nonEmpty = diag(Severity.ERROR, Phase.ROUTING, "A", List.of("a"), "同一");

        assertEquals(List.of(emptyA, emptyB), Diagnostics.sorted(List.of(emptyB, emptyA)));
        assertEquals(List.of(emptyB, nonEmpty), Diagnostics.sorted(List.of(nonEmpty, emptyB)), "空はどの ID より先");
    }

    @Test
    void 整列はcodeだけが違うときcodeの辞書順にする() {
        BuildDiagnostic segment = diag(Severity.ERROR, Phase.FIXED_VALIDATION, "FIXED_ROUTE_NO_SEGMENT",
                List.of("F1"), "同一");
        BuildDiagnostic direction = diag(Severity.ERROR, Phase.FIXED_VALIDATION, "FIXED_DIRECTION_MISMATCH",
                List.of("F1"), "同一");

        assertEquals(List.of(direction, segment), Diagnostics.sorted(List.of(segment, direction)));
        assertEquals(List.of(direction, segment), Diagnostics.sorted(List.of(direction, segment)));
    }

    @Test
    void 整列は前の項目が後の項目に勝つ_phase_targetIds_code_messageの順で() {
        // phase は targetIds に勝つ (LAYOUT の ["z"] が ROUTING の ["a"] より先)
        BuildDiagnostic layoutZ = diag(Severity.ERROR, Phase.LAYOUT, "Z", List.of("z"), "ん");
        BuildDiagnostic routingA = diag(Severity.ERROR, Phase.ROUTING, "A", List.of("a"), "あ");
        assertEquals(List.of(layoutZ, routingA), Diagnostics.sorted(List.of(routingA, layoutZ)));

        // targetIds は code と message に勝つ (["a"] の Z が ["b"] の A より先)
        BuildDiagnostic bCodeA = diag(Severity.ERROR, Phase.ROUTING, "A", List.of("b"), "あ");
        BuildDiagnostic aCodeZ = diag(Severity.ERROR, Phase.ROUTING, "Z", List.of("a"), "ん");
        assertEquals(List.of(aCodeZ, bCodeA), Diagnostics.sorted(List.of(bCodeA, aCodeZ)));

        // code は message に勝つ (A の「ん」が Z の「あ」より先)
        BuildDiagnostic codeA = diag(Severity.ERROR, Phase.ROUTING, "A", List.of("a"), "ん");
        BuildDiagnostic codeZ = diag(Severity.ERROR, Phase.ROUTING, "Z", List.of("a"), "あ");
        assertEquals(List.of(codeA, codeZ), Diagnostics.sorted(List.of(codeZ, codeA)));
    }

    @Test
    void 整列はcodeまで同じならmessageの辞書順にする() {
        // 応 (U+5FDC) < 配 (U+914D)
        BuildDiagnostic timeout = diag(Severity.ERROR, Phase.ROUTING, "TIMEOUT", List.of(), "配線処理がタイムアウトしました。");
        BuildDiagnostic noAnswer = diag(Severity.ERROR, Phase.ROUTING, "TIMEOUT", List.of(), "応答がありませんでした。");

        assertEquals(List.of(noAnswer, timeout), Diagnostics.sorted(List.of(timeout, noAnswer)));
    }

    @Test
    void 整列は同一の診断を減らさず_順序を安定させる() {
        BuildDiagnostic x = diag(Severity.ERROR, Phase.ROUTING, "NO_ROUTE", List.of("flow-004"), "経路が返らない");
        BuildDiagnostic y = diag(Severity.ERROR, Phase.ROUTING, "TIMEOUT", List.of("flow-003", "flow-005"), "配線処理がタイムアウトしました。");
        List<BuildDiagnostic> expected = List.of(y, x, x);

        assertEquals(expected, Diagnostics.sorted(List.of(x, y, x)));
        assertEquals(expected, Diagnostics.sorted(List.of(x, x, y)));
        assertEquals(expected, Diagnostics.sorted(List.of(y, x, x)));
        assertEquals(3, Diagnostics.sorted(List.of(x, x, y)).size(), "同一の診断を 1 つにまとめない");
    }

    @Test
    void 整列は入力を変更せず_入力と共有しない不変のリストを返す() {
        BuildDiagnostic z = diag(Severity.ERROR, Phase.ROUTING, "Z", List.of("z"), "同一");
        BuildDiagnostic a = diag(Severity.ERROR, Phase.ROUTING, "A", List.of("a"), "同一");
        List<BuildDiagnostic> input = new ArrayList<>(List.of(z, a));

        List<BuildDiagnostic> sorted = Diagnostics.sorted(input);

        assertEquals(List.of(z, a), input, "入力の順序は変わらない");
        assertEquals(List.of(a, z), sorted);
        assertNotSame(input, sorted);
        assertThrows(UnsupportedOperationException.class, sorted::clear);
        assertEquals(List.of(), Diagnostics.sorted(List.of()));
    }

    @Test
    void 比較は5項目をこの順で使い_どの入力順からも同じ結果になる() {
        List<BuildDiagnostic> set = List.of(
                diag(Severity.WARNING, Phase.LAYOUT, "W", List.of("a"), "同一"),
                diag(Severity.ERROR, Phase.ROUTING, "TIMEOUT", List.of("flow-003", "flow-005"), "配線処理がタイムアウトしました。"),
                diag(Severity.ERROR, Phase.ROUTING, "NO_ROUTE", List.of("flow-004"), "経路が返らない"),
                diag(Severity.ERROR, Phase.ROUTING, "UNSATISFIABLE_CONSTRAINT", List.of("flow-001", "T", "U"), "同一"),
                diag(Severity.ERROR, Phase.ROUTING, "INVALID_ENDPOINT", List.of("flow-001", "T", "U"), "同一"),
                diag(Severity.ERROR, Phase.LAYOUT, "UNKNOWN_PARENT", List.of("flow-001"), "同一"),
                diag(Severity.ERROR, Phase.ROUTING, "TIMEOUT", List.of(), "応答がありませんでした。"),
                diag(Severity.ERROR, Phase.ROUTING, "TIMEOUT", List.of(), "配線処理がタイムアウトしました。"));
        // 手計算: ERROR → WARNING。ERROR は LAYOUT、ROUTING の順。ROUTING 内は targetIds ([], [flow-001,T,U], [flow-003,flow-005], [flow-004])。
        // [] 同士は message (応 U+5FDC < 配 U+914D)。[flow-001,T,U] 同士は code (I < U で INVALID_ENDPOINT が先)
        List<Integer> expectedOrder = List.of(5, 6, 7, 4, 3, 1, 2, 0);
        List<BuildDiagnostic> expected = expectedOrder.stream().map(set::get).toList();

        for (List<BuildDiagnostic> permutation : permutations(set)) {
            assertEquals(expected, Diagnostics.sorted(permutation));
        }

        // 比較の整合性 (反対称性と推移性)。List.sort の安定性に頼らない完全順序であること
        for (BuildDiagnostic left : set) {
            for (BuildDiagnostic right : set) {
                int lr = Diagnostics.DISPLAY_ORDER.compare(left, right);
                int rl = Diagnostics.DISPLAY_ORDER.compare(right, left);
                assertEquals(Integer.signum(lr), -Integer.signum(rl), left + " / " + right);
                assertEquals(left.equals(right), lr == 0);
                for (BuildDiagnostic other : set) {
                    if (lr < 0 && Diagnostics.DISPLAY_ORDER.compare(right, other) < 0) {
                        assertTrue(Diagnostics.DISPLAY_ORDER.compare(left, other) < 0, "推移性: " + left + " / " + other);
                    }
                }
            }
        }
    }

    @Test
    void 整列は1件の診断のtargetIdsの並びを変えない() {
        // 侵入した図形の ID は図形の入力順 (N3、L1)。 辞書順 (L1、N3) に並べ替えない。辺 ID が先頭のまま
        BuildDiagnostic intrusion = Diagnostics.fromValidation(Diagnostic.of(
                DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, DIAGRAM, new EdgeId("F2"), Optional.empty(),
                List.of("N3", "L1"), "辺 F2 が禁止領域 N3、L1 を通過しています。指定経路は変更しません。"));
        BuildDiagnostic other = Diagnostics.fromValidation(Diagnostic.of(
                DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, DIAGRAM, new EdgeId("F1"), Optional.empty(),
                List.of("Z9"), "辺 F1 が禁止領域 Z9 を通過しています。指定経路は変更しません。"));

        List<BuildDiagnostic> sorted = Diagnostics.sorted(List.of(intrusion, other));

        assertEquals(List.of("F1", "Z9"), sorted.get(0).targetIds());
        assertEquals(List.of("F2", "N3", "L1"), sorted.get(1).targetIds(), "関連対象の並びは元の順序のまま");
    }

    // ---------------------------------------------------------------- 変換 (ADR-0023 決定1・3)

    @Test
    void LayoutDiagnosticはLAYOUTのERRORとして対象IDと文言を保つ() {
        LayoutDiagnostic source = new LayoutDiagnostic(LayoutDiagnosticCode.UNKNOWN_PARENT, "s1",
                "親 `p` が配置されていないため配置しない");

        BuildDiagnostic converted = Diagnostics.fromLayout(source);

        assertEquals(new BuildDiagnostic(Severity.ERROR, Phase.LAYOUT, "UNKNOWN_PARENT", List.of("s1"),
                "親 `p` が配置されていないため配置しない"), converted);
        // 辺の診断 (UNKNOWN_SHAPE) は対象が辺 ID
        assertEquals(List.of("e1"), Diagnostics.fromLayout(new LayoutDiagnostic(LayoutDiagnosticCode.UNKNOWN_SHAPE, "e1",
                "接続元 `x` が配置されていない")).targetIds());
    }

    @Test
    void validationのDiagnosticはFIXED_VALIDATIONで重大度を引き継ぎ_辺IDを先頭に関連対象を元の順で続ける() {
        Diagnostic error = Diagnostic.of(DiagnosticCode.FIXED_END_OFF_EDGE, DIAGRAM, new EdgeId("F1"),
                Optional.empty(), List.of("A"), "辺 F1 の接続先 A の接続点が本体の辺上にない");
        Diagnostic warning = Diagnostic.of(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, DIAGRAM, new EdgeId("F2"),
                Optional.empty(), List.of("N3", "L1"), "辺 F2 が禁止領域 N3、L1 を通過しています。指定経路は変更しません。");
        Diagnostic noSubject = Diagnostic.of(DiagnosticCode.FIXED_DIRECTION_MISMATCH, DIAGRAM, new EdgeId("F3"),
                Optional.empty(), List.of(), "辺 F3 の接続元は EAST へ出るよう明示されているが、最初の変位が西向き");

        assertEquals(new BuildDiagnostic(Severity.ERROR, Phase.FIXED_VALIDATION, "FIXED_END_OFF_EDGE",
                List.of("F1", "A"), "辺 F1 の接続先 A の接続点が本体の辺上にない"), Diagnostics.fromValidation(error));
        assertEquals(new BuildDiagnostic(Severity.WARNING, Phase.FIXED_VALIDATION, "FIXED_FORBIDDEN_AREA_INTRUSION",
                List.of("F2", "N3", "L1"), "辺 F2 が禁止領域 N3、L1 を通過しています。指定経路は変更しません。"),
                Diagnostics.fromValidation(warning));
        assertEquals(new BuildDiagnostic(Severity.ERROR, Phase.FIXED_VALIDATION, "FIXED_DIRECTION_MISMATCH",
                List.of("F3"), "辺 F3 の接続元は EAST へ出るよう明示されているが、最初の変位が西向き"),
                Diagnostics.fromValidation(noSubject));
    }

    @Test
    void FIXEDの侵入警告はWARNINGのまま_ERRORに変換しない() {
        for (DiagnosticCode code : DiagnosticCode.values()) {
            BuildDiagnostic converted = Diagnostics.fromValidation(
                    Diagnostic.of(code, DIAGRAM, new EdgeId("F1"), Optional.empty(), List.of(), "原因"));

            assertEquals(code.severity() == io.github.tsuyoshioiwa.pdk.validation.Severity.ERROR
                    ? Severity.ERROR : Severity.WARNING, converted.severity(), code.name());
            assertEquals(code.name(), converted.code(), "コードは名前を文字列として引き継ぐ");
            assertEquals(Phase.FIXED_VALIDATION, converted.phase(), code.name());
        }
        assertEquals(Severity.WARNING, Diagnostics.fromValidation(Diagnostic.of(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION,
                DIAGRAM, new EdgeId("F1"), Optional.empty(), List.of(), "原因")).severity());
        assertFalse(Diagnostics.hasErrors(List.of(Diagnostics.fromValidation(Diagnostic.of(
                DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, DIAGRAM, new EdgeId("F1"), Optional.empty(), List.of(), "原因")))),
                "侵入の警告だけでは停止しない");
    }

    @Test
    void RouteResult_FailedはROUTINGのERRORとして辺IDとreasonを保つ() {
        RouteResult.Failed source = new RouteResult.Failed(new EdgeId("F2"), RouteFailureKind.NO_ROUTE, "経路が返らない");

        assertEquals(new BuildDiagnostic(Severity.ERROR, Phase.ROUTING, "NO_ROUTE", List.of("F2"), "経路が返らない"),
                Diagnostics.fromRouteFailure(source));
        for (RouteFailureKind kind : RouteFailureKind.values()) {
            assertEquals(kind.name(), Diagnostics.fromRouteFailure(new RouteResult.Failed(V2, kind, "理由")).code());
        }
    }

    @Test
    void RouteWarningはROUTINGのWARNINGとして辺IDとreasonを保つ() {
        RouteWarning source = new RouteWarning(V2, RouteWarningKind.SELF_CROSSING, VIA_CROSSING);

        assertEquals(new BuildDiagnostic(Severity.WARNING, Phase.ROUTING, "SELF_CROSSING", List.of("V2"), VIA_CROSSING),
                Diagnostics.fromRouteWarning(source));
        for (RouteWarningKind kind : RouteWarningKind.values()) {
            assertEquals(kind.name(), Diagnostics.fromRouteWarning(new RouteWarning(V2, kind, "理由")).code());
        }
    }

    @Test
    void VIAの失敗と警告を変換してもtargetIdsは元の辺IDだけ_内部IDや区間は混ざらない() {
        // 理由は「区間 1」を書くが、区間の内部 ID (V2#1、別名 ~n) や仮想要素 (__via__…) は対象にしない
        BuildDiagnostic edgeFailure = Diagnostics.fromRouteFailure(
                new RouteResult.Failed(V2, RouteFailureKind.UNSATISFIABLE_CONSTRAINT, VIA_EDGE_FAILURE));
        BuildDiagnostic warning = Diagnostics.fromRouteWarning(
                new RouteWarning(V2, RouteWarningKind.REVISIT, VIA_REVISIT));
        BuildDiagnostic graphFailure = Diagnostics.fromRoutingFailure(
                new RoutingResult.Failed(RoutingFailureKind.PROTOCOL_ERROR, VIA_GRAPH_FAILURE), List.of(V2));

        for (BuildDiagnostic converted : List.of(edgeFailure, warning, graphFailure)) {
            assertEquals(List.of("V2"), converted.targetIds());
            for (String id : converted.targetIds()) {
                assertFalse(id.contains("~"), "別名を出さない: " + id);
                assertFalse(id.contains("#"), "区間を出さない: " + id);
                assertFalse(id.contains("__via__"), "仮想要素を出さない: " + id);
            }
        }
        assertEquals(VIA_EDGE_FAILURE, edgeFailure.message(), "理由 (対象 ID と原因) は欠落しない");
        assertEquals(VIA_REVISIT, warning.message());
        assertEquals(VIA_GRAPH_FAILURE, graphFailure.message());
        assertTrue(warning.message().contains("V2"), "文言には元の辺 ID が残る");
    }

    @Test
    void RoutingResult_Failedは要求内の全辺IDを昇順にしたERROR1件にする_入力は変えない() {
        List<EdgeId> request = new ArrayList<>(List.of(new EdgeId("flow-005"), new EdgeId("flow-003"), new EdgeId("flow-001")));
        List<EdgeId> before = List.copyOf(request);
        RoutingResult.Failed source = new RoutingResult.Failed(RoutingFailureKind.TIMEOUT, "配線処理がタイムアウトしました。");

        BuildDiagnostic converted = Diagnostics.fromRoutingFailure(source, request);

        assertEquals(new BuildDiagnostic(Severity.ERROR, Phase.ROUTING, "TIMEOUT",
                List.of("flow-001", "flow-003", "flow-005"), "配線処理がタイムアウトしました。"), converted);
        assertEquals(before, request, "要求の辺 ID リストは並べ替えない");
        assertThrows(UnsupportedOperationException.class, converted.targetIds()::clear);
        // グループ専用の ID は設けない。辺の数だけ失敗を作らない (1 件)
        assertEquals(1, Diagnostics.fromRoutingResult(source, request).size());
        // 重複は 1 つにまとめる (RoutingRequest は重複を拒否するので、通常は起こらない)
        assertEquals(List.of("flow-003"),
                Diagnostics.fromRoutingFailure(source, List.of(new EdgeId("flow-003"), new EdgeId("flow-003"))).targetIds());
        // 辺 ID が渡されなければ対象は空 (対象を特定できない)
        assertEquals(List.of(), Diagnostics.fromRoutingFailure(source, List.of()).targetIds());
    }

    @Test
    void RoutingResult_Completedは辺ごとの失敗と警告を結果の順序で変換し_整列はしない() {
        RoutingResult.Completed completed = new RoutingResult.Completed(List.of(
                new RouteResult.Routed(new EdgeId("flow-001"), TWO_POINTS),
                new RouteResult.Routed(V2, TWO_POINTS, List.of(
                        new RouteWarning(V2, RouteWarningKind.SELF_CROSSING, VIA_CROSSING),
                        new RouteWarning(V2, RouteWarningKind.REVISIT, VIA_REVISIT))),
                new RouteResult.Failed(new EdgeId("flow-004"), RouteFailureKind.NO_ROUTE, "経路が返らない")));

        List<BuildDiagnostic> converted = Diagnostics.fromRoutingResult(completed,
                List.of(new EdgeId("flow-001"), V2, new EdgeId("flow-004")));

        assertEquals(List.of(
                new BuildDiagnostic(Severity.WARNING, Phase.ROUTING, "SELF_CROSSING", List.of("V2"), VIA_CROSSING),
                new BuildDiagnostic(Severity.WARNING, Phase.ROUTING, "REVISIT", List.of("V2"), VIA_REVISIT),
                new BuildDiagnostic(Severity.ERROR, Phase.ROUTING, "NO_ROUTE", List.of("flow-004"), "経路が返らない")), converted,
                "失敗より警告が先に現る (結果の順序)。整列は sorted で別に行う");
        assertThrows(UnsupportedOperationException.class, converted::clear);
        assertEquals(List.of(), Diagnostics.fromRoutingResult(new RoutingResult.Completed(List.of(
                new RouteResult.Routed(new EdgeId("flow-001"), TWO_POINTS))), List.of(new EdgeId("flow-001"))),
                "失敗も警告もなければ診断はない");
    }

    @Test
    void リストの変換は入力を変更せず_入力と同じ順序の不変リストを返す() {
        List<LayoutDiagnostic> layoutInput = new ArrayList<>(List.of(
                new LayoutDiagnostic(LayoutDiagnosticCode.UNKNOWN_SHAPE, "e2", "接続元 `x` が配置されていない"),
                new LayoutDiagnostic(LayoutDiagnosticCode.DUPLICATE_ID, "a", "ID が重複しているため、該当する要素を配置しない")));
        List<Diagnostic> validationInput = new ArrayList<>(List.of(
                Diagnostic.of(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, DIAGRAM, new EdgeId("F9"), Optional.empty(), List.of(), "有効な区間がない"),
                Diagnostic.of(DiagnosticCode.FIXED_END_UNRESOLVED, DIAGRAM, new EdgeId("F1"), Optional.empty(), List.of("Z"), "接続先 Z がない")));

        List<BuildDiagnostic> layout = Diagnostics.fromLayout(layoutInput);
        List<BuildDiagnostic> validation = Diagnostics.fromValidation(validationInput);

        assertEquals(List.of("e2", "a"), layout.stream().map(d -> d.targetIds().get(0)).toList(), "入力の順序のまま (ID 順に並べない)");
        assertEquals(List.of("F9", "F1"), validation.stream().map(d -> d.targetIds().get(0)).toList());
        assertEquals(2, layoutInput.size());
        assertEquals(LayoutDiagnosticCode.UNKNOWN_SHAPE, layoutInput.get(0).code(), "入力は変更しない");
        assertEquals(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, validationInput.get(0).code());
        assertThrows(UnsupportedOperationException.class, layout::clear);
        assertThrows(UnsupportedOperationException.class, validation::clear);
        assertEquals(List.of(), Diagnostics.fromLayout(List.of()));
        assertEquals(List.of(), Diagnostics.fromValidation(List.of()));
    }

    // ---------------------------------------------------------------- 共通例 P2 (ADR-0023 決定3)

    @Test
    void 共通例P2_TIMEOUTが1件で対象は全辺_グループ専用IDなし_入力を逆にしても順序は同じ() {
        // 要求 1 [flow-001, flow-004]: flow-004 だけ NO_ROUTE。flow-001 は警告付きで成功 (先行する WARNING は保持する)
        RoutingResult request1 = new RoutingResult.Completed(List.of(
                new RouteResult.Routed(new EdgeId("flow-001"), TWO_POINTS, List.of(
                        new RouteWarning(new EdgeId("flow-001"), RouteWarningKind.REVISIT,
                                "辺「flow-001」が Point[x=250.0, y=60.0] を再訪する (初回は必須点 0、再訪は区間 2)"))),
                new RouteResult.Failed(new EdgeId("flow-004"), RouteFailureKind.NO_ROUTE, "経路が返らない")));
        // 要求 2 [flow-003, flow-005]: グラフ全体が TIMEOUT。要求 3 [flow-006, flow-007] は未実行 (結果がない)
        RoutingResult request2 = new RoutingResult.Failed(RoutingFailureKind.TIMEOUT, "配線処理がタイムアウトしました。");

        List<BuildDiagnostic> collected = new ArrayList<>();
        collected.addAll(Diagnostics.fromRoutingResult(request1, List.of(new EdgeId("flow-001"), new EdgeId("flow-004"))));
        collected.addAll(Diagnostics.fromRoutingResult(request2, List.of(new EdgeId("flow-003"), new EdgeId("flow-005"))));

        List<BuildDiagnostic> expected = List.of(
                new BuildDiagnostic(Severity.ERROR, Phase.ROUTING, "TIMEOUT", List.of("flow-003", "flow-005"), "配線処理がタイムアウトしました。"),
                new BuildDiagnostic(Severity.ERROR, Phase.ROUTING, "NO_ROUTE", List.of("flow-004"), "経路が返らない"),
                new BuildDiagnostic(Severity.WARNING, Phase.ROUTING, "REVISIT", List.of("flow-001"),
                        "辺「flow-001」が Point[x=250.0, y=60.0] を再訪する (初回は必須点 0、再訪は区間 2)"));
        assertEquals(expected, Diagnostics.sorted(collected), "TIMEOUT (対象 2 辺) が NO_ROUTE (対象 1 辺) より先 (flow-003 < flow-004)");
        assertEquals(expected, Diagnostics.sorted(reversed(collected)), "変換の入力を逆順にしても結果は同じ");
        assertEquals(3, collected.size(), "未実行の要求 3 に診断を足さない");

        List<BuildDiagnostic> sorted = Diagnostics.sorted(collected);
        assertEquals(2, sorted.stream().filter(BuildDiagnostic::isError).count(), "ERROR は 2 件");
        assertEquals(List.of("TIMEOUT", "NO_ROUTE"), sorted.stream().filter(BuildDiagnostic::isError).map(BuildDiagnostic::code).toList());
        Set<String> ids = new HashSet<>();
        sorted.forEach(d -> ids.addAll(d.targetIds()));
        assertEquals(Set.of("flow-001", "flow-003", "flow-004", "flow-005"), ids, "対象は要求内の辺 ID だけ (グループ専用 ID なし)");
    }

    @Test
    void hasErrorsはERRORを1件でも含めばtrue_警告だけや空ならfalse() {
        BuildDiagnostic error = diag(Severity.ERROR, Phase.ROUTING, "NO_ROUTE", List.of("flow-004"), "同一");
        BuildDiagnostic warning = diag(Severity.WARNING, Phase.FIXED_VALIDATION, "FIXED_FORBIDDEN_AREA_INTRUSION",
                List.of("flow-002", "N1"), "同一");

        assertTrue(Diagnostics.hasErrors(List.of(error)));
        assertTrue(Diagnostics.hasErrors(List.of(warning, warning, error)), "後ろにあっても true");
        assertFalse(Diagnostics.hasErrors(List.of(warning, warning)));
        assertFalse(Diagnostics.hasErrors(List.of()));
    }

    @Test
    void nullとnull要素を拒否する() {
        List<BuildDiagnostic> withNull = Arrays.asList(diag(Severity.ERROR, Phase.ROUTING, "A", List.of(), "同一"), null);

        assertThrows(NullPointerException.class, () -> Diagnostics.fromLayout((LayoutDiagnostic) null));
        assertThrows(NullPointerException.class, () -> Diagnostics.fromLayout(Arrays.asList((LayoutDiagnostic) null)));
        assertThrows(NullPointerException.class, () -> Diagnostics.fromValidation((Diagnostic) null));
        assertThrows(NullPointerException.class, () -> Diagnostics.fromValidation(Arrays.asList((Diagnostic) null)));
        assertThrows(NullPointerException.class, () -> Diagnostics.fromRouteFailure(null));
        assertThrows(NullPointerException.class, () -> Diagnostics.fromRouteWarning(null));
        assertThrows(NullPointerException.class, () -> Diagnostics.fromRoutingFailure(
                new RoutingResult.Failed(RoutingFailureKind.TIMEOUT, "理由"), null));
        assertThrows(NullPointerException.class, () -> Diagnostics.fromRoutingFailure(
                new RoutingResult.Failed(RoutingFailureKind.TIMEOUT, "理由"), Arrays.asList(V2, null)));
        assertThrows(NullPointerException.class, () -> Diagnostics.fromRoutingResult(null, List.of()));
        assertThrows(NullPointerException.class, () -> Diagnostics.fromRoutingResult(
                new RoutingResult.Failed(RoutingFailureKind.TIMEOUT, "理由"), null));
        assertThrows(NullPointerException.class, () -> Diagnostics.fromRoutingResult(
                new RoutingResult.Completed(List.of()), Arrays.asList(V2, null)), "Completed でも辺 ID リストは検査する");
        assertThrows(NullPointerException.class, () -> Diagnostics.sorted(null));
        assertThrows(NullPointerException.class, () -> Diagnostics.sorted(withNull));
        assertThrows(NullPointerException.class, () -> Diagnostics.hasErrors(null));
        assertThrows(NullPointerException.class, () -> Diagnostics.hasErrors(withNull));
        assertThrows(NullPointerException.class, () -> Diagnostics.hasErrors(
                Arrays.asList(diag(Severity.ERROR, Phase.ROUTING, "A", List.of(), "同一"), null)),
                "ERROR が先に見つかっても null 要素を検査する");
        assertDoesNotThrow(() -> Diagnostics.fromRoutingResult(new RoutingResult.Completed(List.of()), List.of()));
        assertThrows(NullPointerException.class, () -> Diagnostics.fromEdgeLabelWarning(null));
        assertThrows(NullPointerException.class, () -> Diagnostics.fromEdgeLabelFailure(null));
        assertThrows(NullPointerException.class, () -> Diagnostics.fromEdgeLabelResult(null));
    }

    // ---------------------------------------------------------------- 変換 (辺ラベル配置)

    @Test
    void EdgeLabelWarningはEDGE_LABEL_LAYOUTのWARNINGとして辺IDと文言を保つ_全3種のコード名を引き継ぐ() {
        String diagonal = "索引 0 の線分 Point[x=100.0, y=110.0] → Point[x=300.0, y=60.0] が水平でも垂直でもないため 水平線分 として上に配置した。文字は回転しない";
        String insufficient = "ラベルの最大送り幅 132.0 が選択した線分 (索引 0、長さ 100.0) を超えるため、線分の中央に配置した";
        String noSegment = "確定経路に長さ 0 より大きい線分がないため辺ラベルを配置しない";

        assertEquals(new BuildDiagnostic(Severity.WARNING, Phase.EDGE_LABEL_LAYOUT, "EDGE_LABEL_DIAGONAL_SEGMENT",
                List.of("e"), diagonal), Diagnostics.fromEdgeLabelWarning(
                new EdgeLabelWarning(EdgeLabelWarningCode.EDGE_LABEL_DIAGONAL_SEGMENT, "e", diagonal)));
        assertEquals(new BuildDiagnostic(Severity.WARNING, Phase.EDGE_LABEL_LAYOUT, "EDGE_LABEL_INSUFFICIENT_SPACE",
                List.of("flow-004"), insufficient), Diagnostics.fromEdgeLabelWarning(
                new EdgeLabelWarning(EdgeLabelWarningCode.EDGE_LABEL_INSUFFICIENT_SPACE, "flow-004", insufficient)));
        assertEquals(new BuildDiagnostic(Severity.WARNING, Phase.EDGE_LABEL_LAYOUT, "EDGE_LABEL_NO_USABLE_SEGMENT",
                List.of("e"), noSegment), Diagnostics.fromEdgeLabelWarning(
                new EdgeLabelWarning(EdgeLabelWarningCode.EDGE_LABEL_NO_USABLE_SEGMENT, "e", noSegment)));
        assertEquals(3, EdgeLabelWarningCode.values().length, "コードが増えたらこの試験に追加する");
        assertFalse(Diagnostics.hasErrors(List.of(Diagnostics.fromEdgeLabelWarning(
                new EdgeLabelWarning(EdgeLabelWarningCode.EDGE_LABEL_DIAGONAL_SEGMENT, "e", diagonal)))),
                "辺ラベルの警告は ERROR に昇格しない (配置は続行する)");
    }

    @Test
    void EdgeLabelResult_failureはEDGE_LABEL_LAYOUTのERRORとして辺IDと文言を保つ_図形配置のLAYOUTとは分ける() {
        String font = "辺ラベルを計測するフォントを読み込めないため配置しない (資源 /fonts/ipag.ttf がクラスパスに見つからない)";
        String coordinate = "辺ラベルの位置を有限値で表せないため配置しない";
        LayoutDiagnostic fontFailure = new LayoutDiagnostic(LayoutDiagnosticCode.FONT_UNAVAILABLE, "e", font);
        LayoutDiagnostic coordinateFailure = new LayoutDiagnostic(LayoutDiagnosticCode.UNREPRESENTABLE_COORDINATE, "flow-004", coordinate);

        assertEquals(new BuildDiagnostic(Severity.ERROR, Phase.EDGE_LABEL_LAYOUT, "FONT_UNAVAILABLE", List.of("e"), font),
                Diagnostics.fromEdgeLabelFailure(fontFailure));
        assertEquals(new BuildDiagnostic(Severity.ERROR, Phase.EDGE_LABEL_LAYOUT, "UNREPRESENTABLE_COORDINATE",
                List.of("flow-004"), coordinate), Diagnostics.fromEdgeLabelFailure(coordinateFailure));
        assertTrue(Diagnostics.hasErrors(List.of(Diagnostics.fromEdgeLabelFailure(fontFailure))), "不成立は ERROR (Scene へ進まない)");

        // 同じ LayoutDiagnostic でも、図形配置の変換 (fromLayout) は LAYOUT になる。同じ型でも工程で使い分ける
        assertEquals(Phase.LAYOUT, Diagnostics.fromLayout(fontFailure).phase());
        assertEquals(Phase.EDGE_LABEL_LAYOUT, Diagnostics.fromEdgeLabelFailure(fontFailure).phase());
        assertEquals(new BuildDiagnostic(Severity.ERROR, Phase.EDGE_LABEL_LAYOUT, "FONT_UNAVAILABLE", List.of("e"), font),
                Diagnostics.fromEdgeLabelResult(new EdgeLabelResult("e", null, List.of(), fontFailure)).get(0));
    }

    @Test
    void EdgeLabelResultは警告を並び順に_不成立を後に変換し_整列はしない_配置できた辺は診断なし() {
        String diagonal = "索引 0 の線分 が水平でも垂直ではない";
        String insufficient = "ラベルの最大送り幅 132.0 が選択した線分 を超える";
        EdgeLabelResult warned = new EdgeLabelResult("e", new PlacedEdgeLabel(0,
                new Segment(new Point(0, 0), new Point(100, 0)),
                new Rect(-16, -16, 132, 12), List.of(new LabelLine("承認", new Point(-16, -4))), null), List.of(
                new EdgeLabelWarning(EdgeLabelWarningCode.EDGE_LABEL_DIAGONAL_SEGMENT, "e", diagonal),
                new EdgeLabelWarning(EdgeLabelWarningCode.EDGE_LABEL_INSUFFICIENT_SPACE, "e", insufficient)), null);

        List<BuildDiagnostic> converted = Diagnostics.fromEdgeLabelResult(warned);

        assertEquals(List.of(
                new BuildDiagnostic(Severity.WARNING, Phase.EDGE_LABEL_LAYOUT, "EDGE_LABEL_DIAGONAL_SEGMENT", List.of("e"), diagonal),
                new BuildDiagnostic(Severity.WARNING, Phase.EDGE_LABEL_LAYOUT, "EDGE_LABEL_INSUFFICIENT_SPACE", List.of("e"), insufficient)),
                converted, "警告は並び順 (斜線、次に不足)。整列はしない");
        assertThrows(UnsupportedOperationException.class, converted::clear);
        assertFalse(Diagnostics.hasErrors(converted), "配置した上での注意は WARNING のまま");

        // 配置できて警告もなければ診断なし
        assertEquals(List.of(), Diagnostics.fromEdgeLabelResult(new EdgeLabelResult("e", warned.label(), List.of(), null)));
        // 配置できなければ警告がなくても不成立の 1 件
        assertEquals(List.of(new BuildDiagnostic(Severity.ERROR, Phase.EDGE_LABEL_LAYOUT, "UNREPRESENTABLE_COORDINATE",
                        List.of("e"), "辺ラベルの位置を有限値で表せないため配置しない")),
                Diagnostics.fromEdgeLabelResult(new EdgeLabelResult("e", null, List.of(),
                        new LayoutDiagnostic(LayoutDiagnosticCode.UNREPRESENTABLE_COORDINATE, "e", "辺ラベルの位置を有限値で表せないため配置しない"))));
    }

    // ---------------------------------------------------------------- helpers

    private static BuildDiagnostic diag(Severity severity, Phase phase, String code, List<String> targetIds, String message) {
        return new BuildDiagnostic(severity, phase, code, targetIds, message);
    }

    private static <T> List<T> reversed(List<T> list) {
        List<T> reversed = new ArrayList<>(list);
        Collections.reverse(reversed);
        return reversed;
    }

    /** 全順列を返す (8 要素までで使う)。 */
    private static <T> List<List<T>> permutations(List<T> elements) {
        List<List<T>> result = new ArrayList<>();
        permute(new ArrayList<>(elements), 0, result);
        return result;
    }

    private static <T> void permute(List<T> current, int from, List<List<T>> result) {
        if (from == current.size() - 1) {
            result.add(List.copyOf(current));
            return;
        }
        for (int i = from; i < current.size(); i++) {
            Collections.swap(current, from, i);
            permute(current, from + 1, result);
            Collections.swap(current, from, i);
        }
    }
}
