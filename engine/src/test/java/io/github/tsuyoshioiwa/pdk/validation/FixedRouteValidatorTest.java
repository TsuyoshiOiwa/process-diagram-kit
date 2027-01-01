package io.github.tsuyoshioiwa.pdk.validation;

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
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link FixedRouteValidator} の回帰試験 (docs/plans/08-fixed-route-validation-v2.md §3、
 * docs/plans/08a-fixed-route-refinement.md §3)。幾何だけで、配線エンジン (ELK) は起動しない。
 *
 * <p>基準図は A = [0, 80, 100, 60]、B = [400, 80, 100, 60]、両方の余白 4。矩形は [x, y, 幅, 高さ]。余白 4 の禁止領域は
 * A が [-4, 76, 108, 68] (右端 104)、B が [396, 76, 108, 68] (左端 396)。P = (100, 110) は A の EAST、
 * Q = (400, 110) は B の WEST。各ケースは独立させ、記載がなければ他の図形は置かない。期待値は手書きの点列・
 * 重大度・対象 ID で、本番判定から生成していない。
 *
 * <p>角のポートと明示方向の扱い (A01〜A07、四隅、逆方向、片端だけの明示) を含む。辺ごとの結果と集計は
 * {@code FixedRouteResultTest}、重大度の一元化は {@code DiagnosticTest}、同一直線判定の比較は
 * {@code FixedRouteCollinearityEvaluationTest}。
 */
class FixedRouteValidatorTest {

    private static final String DIAGRAM = "D1";
    private static final Rect A_BODY = new Rect(0, 80, 100, 60);
    private static final Rect B_BODY = new Rect(400, 80, 100, 60);
    private static final Node A = new Node(new NodeId("A"), A_BODY, 4, true);
    private static final Node B = new Node(new NodeId("B"), B_BODY, 4, true);
    private static final Endpoint P = new Endpoint(new NodeId("A"), new Point(100, 110), Side.EAST);
    private static final Endpoint Q = new Endpoint(new NodeId("B"), new Point(400, 110), Side.WEST);
    private static final EdgeId F1 = new EdgeId("F1");
    private static final EdgeId F2 = new EdgeId("F2");
    private static final EdgeId F3 = new EdgeId("F3");
    private static final EdgeId F4 = new EdgeId("F4");

    /** 診断の比較に使う要約。文言は別途確認する。 */
    private record Expect(DiagnosticCode code, Severity severity, Optional<EdgeEnd> end, List<String> subjects) {
        static Expect error(DiagnosticCode code, EdgeEnd end, String... subjects) {
            return new Expect(code, Severity.ERROR, Optional.of(end), List.of(subjects));
        }

        static Expect error(DiagnosticCode code) {
            return new Expect(code, Severity.ERROR, Optional.empty(), List.of());
        }

        static Expect warning(DiagnosticCode code, String... subjects) {
            return new Expect(code, Severity.WARNING, Optional.empty(), List.of(subjects));
        }

        static Expect summarize(Diagnostic d) {
            return new Expect(d.code(), d.severity(), d.end(), d.subjectIds());
        }
    }

    // ---- 必須の回帰試験 F01〜F12 ----

    @Test
    void F01_斜めの退出と進入は診断なしで全点を保持する() {
        FixedEdge edge = explicit(F1, "100,110 250,40 400,110", P, Q);

        FixedRouteValidator.Result result = validate(List.of(A, B), edge);

        assertEquals(List.of(), result.diagnostics());
        assertEquals(List.of(edge), result.drawable());
        assertSame(edge, result.drawable().get(0));
        assertEquals(route("100,110 250,40 400,110"), result.drawable().get(0).route());
        assertFalse(result.hasErrors());
    }

    @Test
    void F02_急な斜線と同一直線上の中間点はEASTと整合し警告なし() {
        // (100,110)→(101,100) と (101,100)→(110,10) は同じ傾き (-10)。(101,100) は折れではない
        FixedEdge edge = explicit(F1, "100,110 101,100 110,10 400,110", P, Q);

        FixedRouteValidator.Result result = validate(List.of(A, B), edge);

        assertEquals(List.of(), result.diagnostics());
        assertEquals(List.of(edge), result.drawable());
        assertEquals(4, result.drawable().get(0).route().points().size());
    }

    @Test
    void F03_Aの余白内で傾きが変わるとAの警告だけを出す() {
        // (102,108) は A の帯の中 (100 < x < 104)。そこで傾きが -1 から -0.25 に変わる
        FixedRouteValidator.Result result = validate(List.of(A, B),
                explicit(F1, "100,110 102,108 110,106 400,110", P, Q));

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")),
                summarize(result));
        assertEquals(List.of(F1), edgeIds(result.drawable()), "警告だけなので描画対象に残す");
    }

    @Test
    void F04_明示したEASTに沿って進まない始点は方向のERRORになり余白への侵入も検出する() {
        // 始点から (0, -50) へ進む。EAST は dx > 0 を要求する。(100, 60) までの区間は A の本体の EAST 辺上で
        // 余白の帯の中を走る
        FixedEdge edge = explicit(F1, "100,110 100,60 300,60 400,110", P, Q);

        FixedRouteValidator.Result result = validate(List.of(A, B), edge);

        assertEquals(List.of(
                Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.SOURCE),
                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")), summarize(result));
        assertEquals(List.of(), result.drawable(), "ERROR がある辺は描画対象に含めない");
        assertEquals(List.of(F1), result.rejected());
        // 実際の変位を報告する
        assertTrue(result.diagnostics().get(0).message().contains("(0.0, -50.0)"), result.diagnostics().get(0).message());
        assertTrue(result.diagnostics().get(0).message().contains("EAST"), result.diagnostics().get(0).message());
        // 直交性の診断はない (経路は直交しているが、判定には関係しない)
        assertTrue(result.diagnostics().stream().noneMatch(d -> d.code().name().contains("ORTHO")));
    }

    @Test
    void F05_始点の方向が未指定なら方向のERRORは出さずAの警告で描画を続ける() {
        // F04 と同じ接続点・同じ点列で、始点だけ方向を未指定にする
        FixedEdge edge = new FixedEdge(F1, route("100,110 100,60 300,60 400,110"),
                FixedEnd.unspecified(P), FixedEnd.explicit(Q, Side.WEST));

        FixedRouteValidator.Result result = validate(List.of(A, B), edge);

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")), summarize(result));
        assertEquals(List.of(edge), result.drawable());
        assertFalse(result.hasErrors());
    }

    @Test
    void F06_注釈の本体を横切ると注釈の警告一つで描画を続ける() {
        Node n1 = new Node(new NodeId("N1"), new Rect(190, 94, 120, 32), 4, true);

        FixedRouteValidator.Result result = validate(List.of(A, B, n1), explicit(F1, "100,110 400,110", P, Q));

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "N1")), summarize(result));
        assertEquals(1, result.diagnosticsFor(F1).size());
        assertEquals(List.of(F1), edgeIds(result.drawable()));
    }

    @Test
    void F07_注釈の余白だけを横切ってもF06と同じ警告種別になる() {
        // 本体 [190, 112, 120, 32] の上端は 112。y = 110 は余白の帯 (108 < y < 112) を通るだけ
        Node n1 = new Node(new NodeId("N1"), new Rect(190, 112, 120, 32), 4, true);

        FixedRouteValidator.Result result = validate(List.of(A, B, n1), explicit(F1, "100,110 400,110", P, Q));

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "N1")), summarize(result));
    }

    @Test
    void F08_注釈の境界上の通過は診断なし() {
        // 禁止領域の上端は 110。y = 110 は境界上
        Node n1 = new Node(new NodeId("N1"), new Rect(190, 114, 120, 32), 4, true);

        FixedRouteValidator.Result result = validate(List.of(A, B, n1), explicit(F1, "100,110 400,110", P, Q));

        assertEquals(List.of(), result.diagnostics());
    }

    @Test
    void F09_斜線の途中で第三者の本体を横断すると警告で元の点列を渡す() {
        // F01 の第 1 区間は x = 165 で y ≈ 79.7、x = 185 で y ≈ 70.3。N3 [165, 70, 20, 20] の内部を通る
        Node n3 = new Node(new NodeId("N3"), new Rect(165, 70, 20, 20), 0, true);
        Polyline original = route("100,110 250,40 400,110");
        FixedEdge edge = new FixedEdge(F1, original, FixedEnd.explicit(P, Side.EAST), FixedEnd.explicit(Q, Side.WEST));

        FixedRouteValidator.Result result = validate(List.of(A, B, n3), edge);

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "N3")), summarize(result));
        assertEquals(1, result.drawable().size());
        assertSame(original, result.drawable().get(0).route(), "元の点列をそのまま渡す");
    }

    @Test
    void F10_同じポートの折り返しは境界に達するかどうかで分かれる() {
        // 余白 4 の禁止領域の右端は 104。102 は帯の中、104 は境界上
        FixedEdge inside = selfLoop(F1, "100,110 102,110 100,110");
        FixedEdge onBoundary = selfLoop(F2, "100,110 104,110 100,110");

        FixedRouteValidator.Result result = validate(List.of(A), inside, onBoundary);

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")),
                summarize(result.diagnosticsFor(F1)));
        assertEquals(List.of(), result.diagnosticsFor(F2));
        assertEquals(List.of(inside, onBoundary), result.drawable(), "警告だけなので両方描画する");
    }

    @Test
    void F11_全点一致は有効区間なしのERRORで先頭末尾の重複点は全点保持する() {
        FixedEdge noSegment = selfLoop(F1, "100,110 100,110 100,110");
        FixedEdge duplicates = explicit(F2, "100,110 100,110 400,110 400,110", P, Q);

        FixedRouteValidator.Result result = validate(List.of(A, B), noSegment);

        assertEquals(List.of(Expect.error(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT)), summarize(result));
        assertEquals(List.of(), result.drawable());
        assertTrue(result.hasErrors());

        FixedRouteValidator.Result kept = validate(List.of(A, B), duplicates);
        assertEquals(List.of(), kept.diagnostics());
        assertEquals(4, kept.drawable().get(0).route().points().size(), "全点保持");
    }

    @Test
    void F12_未知ID_指定辺の外_始終点ずれをそれぞれ識別し自動修正しない() {
        Endpoint unknown = new Endpoint(new NodeId("Z"), new Point(10, 10), Side.EAST);
        FixedRouteValidator.Result unresolved = validate(List.of(A, B), explicit(F1, "10,10 400,110", unknown, Q));

        assertEquals(List.of(Expect.error(DiagnosticCode.FIXED_END_UNRESOLVED, EdgeEnd.SOURCE, "Z")),
                summarize(unresolved));
        assertEquals(List.of(), unresolved.drawable());

        // 未知 ID が図形の一覧のどのノードにもないことだけを報告する。接続点を持てない要素という区分はない (ADR-0020 決定3)。
        // 端点にならない注釈 (true) も、接続点が本体の辺上にあれば接続先になる。通過可否は侵入の警告だけに影響する
        Node n1 = new Node(new NodeId("N1"), new Rect(190, 94, 120, 32), 4, true);
        Endpoint onAnnotation = new Endpoint(new NodeId("N1"), new Point(310, 110), Side.EAST);
        FixedRouteValidator.Result toAnnotation = validate(List.of(A, B, n1), explicit(F2, "310,110 400,110", onAnnotation, Q));

        assertEquals(List.of(), summarize(toAnnotation), "注釈の本体の EAST 辺上なら接続先として成立する");
        assertEquals(List.of(F2), edgeIds(toAnnotation.drawable()));

        Endpoint offEdge = new Endpoint(new NodeId("A"), new Point(100, 60), Side.EAST);
        FixedRouteValidator.Result off = validate(List.of(A, B), explicit(F3, "100,60 400,110", offEdge, Q));

        assertEquals(List.of(Expect.error(DiagnosticCode.FIXED_END_OFF_EDGE, EdgeEnd.SOURCE, "A")), summarize(off));
        assertEquals(List.of(), off.drawable());

        FixedRouteValidator.Result mismatch = validate(List.of(A, B), explicit(F1, "101,110 399,110", P, Q));

        assertEquals(List.of(
                Expect.error(DiagnosticCode.FIXED_ROUTE_ENDPOINT_MISMATCH, EdgeEnd.SOURCE),
                Expect.error(DiagnosticCode.FIXED_ROUTE_ENDPOINT_MISMATCH, EdgeEnd.TARGET)), summarize(mismatch));
        String start = mismatch.diagnostics().get(0).message();
        assertTrue(start.contains("(101.0, 110.0)") && start.contains("(100.0, 110.0)"),
                "期待座標と実座標を報告する: " + start);
        assertEquals(List.of(), mismatch.drawable());
    }

    @Test
    void 接続先が解決できない端があっても他の検査は続けて独立した診断を返す() {
        // 未知のノード Z (10, 10) を接続元に、始点を (10, 110) にずらした経路。A の禁止領域を横切る
        Endpoint unknown = new Endpoint(new NodeId("Z"), new Point(10, 10), Side.EAST);
        FixedRouteValidator.Result result = validate(List.of(A, B), explicit(F1, "10,110 400,110", unknown, Q));

        assertEquals(List.of(
                Expect.error(DiagnosticCode.FIXED_END_UNRESOLVED, EdgeEnd.SOURCE, "Z"),
                Expect.error(DiagnosticCode.FIXED_ROUTE_ENDPOINT_MISMATCH, EdgeEnd.SOURCE),
                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")), summarize(result));
        assertEquals(List.of(F1), result.rejected());
    }

    // ---- 追加ケース ----

    @Test
    void 四方向で外向きは許容し辺に沿う移動と内向きは明示方向と矛盾する() {
        // 端から X へ進んで同じポートに戻る経路。明示するのは片端だけにして、端ごとに扱う
        for (Side side : Side.values()) {
            Endpoint port = portOn(side);
            for (EdgeEnd end : EdgeEnd.values()) {
                FixedEdge outward = oneWayExplicit(end, port, side, offset(port, side, +10, 0));
                FixedEdge tangent = oneWayExplicit(end, port, side, offset(port, side, 0, -10));
                FixedEdge inward = oneWayExplicit(end, port, side, offset(port, side, -10, 0));

                String label = side + " " + end;
                assertEquals(List.of(), summarize(validate(List.of(A), outward)), label + " 外向き");
                for (FixedEdge bad : List.of(tangent, inward)) {
                    List<Expect> found = summarize(validate(List.of(A), bad));

                    assertEquals(Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, end), found.get(0), label);
                    assertEquals(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A"), found.get(1),
                            label + " 帯または本体の中で折り返すので侵入にもなる");
                }
            }
        }
    }

    @Test
    void 斜めの外向きは傾きの大きさを問わず辺に沿う成分だけだと矛盾する() {
        // dx = 1, dy = -100 でも EAST。dx = 0, dy = -1 だと EAST ではない
        FixedEdge steep = explicit(F1, "100,110 101,10 400,110", P, Q);
        assertEquals(List.of(), summarize(validate(List.of(A, B), steep)));

        FixedEdge along = explicit(F2, "100,110 100,109 400,110", P, Q);
        List<Expect> found = summarize(validate(List.of(A, B), along));
        assertEquals(Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.SOURCE), found.get(0));
    }

    @Test
    void 終点だけが明示した方向と矛盾する場合を接続先の端として報告する() {
        // 接続元は未指定。Q の WEST へ明示的に入るべきところ、下 (400, 150) から辺に沿って入る
        FixedEdge edge = new FixedEdge(F1, route("100,110 300,110 300,150 400,150 400,110"),
                FixedEnd.unspecified(P), FixedEnd.explicit(Q, Side.WEST));

        FixedRouteValidator.Result result = validate(List.of(A, B), edge);

        assertEquals(List.of(
                Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.TARGET),
                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "B")), summarize(result));
        String message = result.diagnostics().get(0).message();
        assertTrue(message.contains("(0.0, 40.0)"), "終点から直前の点への変位を報告する: " + message);
        assertTrue(message.contains("終点から直前の点へ"), "説明の向きは表示する変位と一致させる: " + message);
    }

    @Test
    void 角のポートでは明示された辺を優先する() {
        // (100, 80) は A の北東の角。EAST にも NORTH にも属する
        Endpoint cornerEast = new Endpoint(new NodeId("A"), new Point(100, 80), Side.EAST);
        Endpoint cornerNorth = new Endpoint(new NodeId("A"), new Point(100, 80), Side.NORTH);

        // 斜め (dx > 0, dy < 0) はどちらの指定にも整合する
        assertEquals(List.of(), summarize(validate(List.of(A, B),
                explicit(F1, "100,80 110,70 400,110", cornerEast, Q))));
        assertEquals(List.of(), summarize(validate(List.of(A, B),
                explicit(F1, "100,80 110,70 400,110", cornerNorth, Q))));

        // 真右へ出る経路は EAST には整合し、NORTH には辺に沿う移動として矛盾する
        assertEquals(List.of(), summarize(validate(List.of(A, B),
                explicit(F2, "100,80 110,80 110,70 400,110", cornerEast, Q))));
        List<Expect> north = summarize(validate(List.of(A, B),
                explicit(F2, "100,80 110,80 110,70 400,110", cornerNorth, Q)));
        assertEquals(Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.SOURCE), north.get(0));
    }

    // ---- 08a-1 角のポートと入力不整合 (docs/plans/08a-fixed-route-refinement.md §3、ADR-0010) ----

    /** A の北東の角 (100, 80)。NORTH にも EAST にも属す。 */
    private static final Endpoint C_NORTH = new Endpoint(new NodeId("A"), new Point(100, 80), Side.NORTH);
    private static final Endpoint C_EAST = new Endpoint(new NodeId("A"), new Point(100, 80), Side.EAST);

    @Test
    void A01_A07_角のポートでは明示方向を優先し辺上にない指定はOFF_EDGEで他の検査は続ける() {
        // A の本体 [0, 80, 100, 60]、B は [400, 80, 100, 60]、余白は各 4。終点 Q = (400, 110)、WEST。
        // 「解決済み / 明示」。明示なしは Optional.empty()。期待値は計画の表から固定した
        record Case(String id, Endpoint source, Optional<Side> sourceDir, String points, List<Expect> expected) {
        }
        List<Case> cases = List.of(
                // 角から真右へ。診断なし。余白退出にも EAST を使用
                new Case("A01", C_NORTH, Optional.of(Side.EAST), "100,80 120,80 400,110", List.of()),
                // 角から真上へ。診断なし。余白退出にも NORTH を使用 (解決済みの EAST で走査すると誤警告になる)
                new Case("A02", C_EAST, Optional.of(Side.NORTH), "100,80 100,60 300,60 400,110", List.of()),
                // 右辺中央は北辺にないため OFF_EDGE。方向不一致 (dy < 0 で NORTH に整合) はそもそも立たない
                new Case("A03", P, Optional.of(Side.NORTH), "100,110 100,60 300,60 400,110",
                        List.of(Expect.error(DiagnosticCode.FIXED_END_OFF_EDGE, EdgeEnd.SOURCE, "A"))),
                // 右上角は西辺にないため OFF_EDGE。同じ原因の方向不一致 (dx = 20 は WEST でない) は重ねない。
                // 退出の走査は明示した WEST で行うので、帯を東へ横切る区間は警告になる
                new Case("A04", C_EAST, Optional.of(Side.WEST), "100,80 120,80 400,110",
                        List.of(Expect.error(DiagnosticCode.FIXED_END_OFF_EDGE, EdgeEnd.SOURCE, "A"),
                                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A"))),
                // 明示した EAST 辺上にあるが dx = 0。方向 ERROR と A の侵入 WARNING
                new Case("A05", C_NORTH, Optional.of(Side.EAST), "100,80 100,60 300,60 400,110",
                        List.of(Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.SOURCE),
                                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A"))),
                // 明示なし。A の WARNING のみ。描画可能
                new Case("A06", P, Optional.empty(), "100,110 100,60 300,60 400,110",
                        List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A"))),
                // 元の解決済みの辺 (NORTH) が不正。明示方向 (EAST) で元の配置不整合を隠さない
                new Case("A07", new Endpoint(new NodeId("A"), new Point(100, 110), Side.NORTH), Optional.of(Side.EAST),
                        "100,110 400,110", List.of(Expect.error(DiagnosticCode.FIXED_END_OFF_EDGE, EdgeEnd.SOURCE, "A"))));

        for (Case c : cases) {
            FixedEdge edge = new FixedEdge(F1, route(c.points()), new FixedEnd(c.source(), c.sourceDir()),
                    FixedEnd.explicit(Q, Side.WEST));
            FixedRouteValidator.Result result = validate(List.of(A, B), edge);

            assertEquals(c.expected(), summarize(result), c.id());
            assertEquals(c.expected().stream().noneMatch(e -> e.severity() == Severity.ERROR), result.drawable().size() == 1,
                    c.id() + " 描画可否は ERROR の有無で決まる");
            assertEquals(c.expected().stream().anyMatch(e -> e.severity() == Severity.ERROR), result.hasErrors(), c.id());
        }

        // OFF_EDGE の文言は対象の端・ノード ID・座標・解決済みの辺・明示方向と不成立の辺を含む
        Diagnostic a03 = validate(List.of(A, B), new FixedEdge(F1, route("100,110 100,60 300,60 400,110"),
                FixedEnd.explicit(P, Side.NORTH), FixedEnd.explicit(Q, Side.WEST))).diagnostics().get(0);
        assertEquals(EdgeEnd.SOURCE, a03.end().orElseThrow());
        assertEquals(List.of("A"), a03.subjectIds());
        String m03 = a03.message();
        assertTrue(m03.contains("(100.0, 110.0)") && m03.contains("ノード A") && m03.contains("解決済みの辺 EAST")
                && m03.contains("明示方向 NORTH") && m03.contains("NORTH 辺上にない"), m03);
        assertFalse(m03.contains("EAST 辺上にない"), "成立した解決済みの辺を不成立として報告しない: " + m03);

        Diagnostic a07 = validate(List.of(A, B), new FixedEdge(F1, route("100,110 400,110"),
                FixedEnd.explicit(new Endpoint(new NodeId("A"), new Point(100, 110), Side.NORTH), Side.EAST),
                FixedEnd.explicit(Q, Side.WEST))).diagnostics().get(0);
        assertTrue(a07.message().contains("NORTH 辺上にない") && a07.message().contains("解決済みの辺 NORTH")
                && a07.message().contains("明示方向 EAST"), a07.message());

        // 明示なしで解決済みの辺が不正なら「明示なし」
        Diagnostic plain = validate(List.of(A, B), new FixedEdge(F1, route("100,60 400,110"),
                FixedEnd.unspecified(new Endpoint(new NodeId("A"), new Point(100, 60), Side.EAST)),
                FixedEnd.explicit(Q, Side.WEST))).diagnostics().get(0);
        assertTrue(plain.message().contains("明示なし") && plain.message().contains("EAST 辺上にない"), plain.message());

        // 明示が解決済みの辺と同じなら両方を表示する (explicit() ヘルパーは明示付きで作る)
        Diagnostic same = validate(List.of(A, B), explicit(F1, "100,60 400,110",
                new Endpoint(new NodeId("A"), new Point(100, 60), Side.EAST), Q)).diagnostics().get(0);
        assertTrue(same.message().contains("解決済みの辺 EAST、明示方向 EAST"), same.message());

        // 両方の辺に属さない指定 (右辺の外側の点を EAST / WEST で明示) は 2 つの辺を不成立として報告する
        FixedEdge neither = new FixedEdge(F1, route("104,110 400,110"),
                FixedEnd.explicit(new Endpoint(new NodeId("A"), new Point(104, 110), Side.EAST), Side.WEST),
                FixedEnd.explicit(Q, Side.WEST));
        FixedRouteValidator.Result neitherResult = validate(List.of(A, B), neither);
        assertEquals(List.of(Expect.error(DiagnosticCode.FIXED_END_OFF_EDGE, EdgeEnd.SOURCE, "A")), summarize(neitherResult));
        assertTrue(neitherResult.diagnostics().get(0).message().contains("EAST、WEST 辺上にない"),
                neitherResult.diagnostics().get(0).message());
    }

    @Test
    void A01_A07_を逆方向にすると終点側で同じ判定になる() {
        // 経路を逆順にし、両端の接続情報と明示を入れ替える。期待値の端を SOURCE ↔ TARGET で反転する
        record Case(String id, Endpoint corner, Optional<Side> cornerDir, String points, List<Expect> expected) {
            Case reversed() {
                List<String> pts = List.of(points.split("\\s+"));
                List<String> rev = new ArrayList<>(pts);
                java.util.Collections.reverse(rev);
                List<Expect> flipped = expected.stream().map(e -> new Expect(e.code(), e.severity(),
                        e.end().map(end -> end == EdgeEnd.SOURCE ? EdgeEnd.TARGET : EdgeEnd.SOURCE), e.subjects())).toList();
                return new Case(id, corner, cornerDir, String.join(" ", rev), flipped);
            }
        }
        List<Case> cases = List.of(
                new Case("A01", C_NORTH, Optional.of(Side.EAST), "100,80 120,80 400,110", List.of()),
                new Case("A02", C_EAST, Optional.of(Side.NORTH), "100,80 100,60 300,60 400,110", List.of()),
                new Case("A03", P, Optional.of(Side.NORTH), "100,110 100,60 300,60 400,110",
                        List.of(Expect.error(DiagnosticCode.FIXED_END_OFF_EDGE, EdgeEnd.SOURCE, "A"))),
                new Case("A04", C_EAST, Optional.of(Side.WEST), "100,80 120,80 400,110",
                        List.of(Expect.error(DiagnosticCode.FIXED_END_OFF_EDGE, EdgeEnd.SOURCE, "A"),
                                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A"))),
                new Case("A05", C_NORTH, Optional.of(Side.EAST), "100,80 100,60 300,60 400,110",
                        List.of(Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.SOURCE),
                                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A"))),
                new Case("A06", P, Optional.empty(), "100,110 100,60 300,60 400,110",
                        List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A"))),
                new Case("A07", new Endpoint(new NodeId("A"), new Point(100, 110), Side.NORTH), Optional.of(Side.EAST),
                        "100,110 400,110", List.of(Expect.error(DiagnosticCode.FIXED_END_OFF_EDGE, EdgeEnd.SOURCE, "A"))));

        for (Case c : cases) {
            Case r = c.reversed();
            // 接続元は B の Q (WEST 明示)。接続先が角
            FixedEdge edge = new FixedEdge(F1, route(r.points()), FixedEnd.explicit(Q, Side.WEST),
                    new FixedEnd(r.corner(), r.cornerDir()));
            FixedRouteValidator.Result result = validate(List.of(A, B), edge);

            assertEquals(r.expected(), summarize(result), r.id() + " (逆方向)");
        }

        // 終点側の OFF_EDGE の文言は「接続先」
        Diagnostic reversedA03 = validate(List.of(A, B), new FixedEdge(F1, route("400,110 300,60 100,60 100,110"),
                FixedEnd.explicit(Q, Side.WEST), FixedEnd.explicit(P, Side.NORTH))).diagnostics().get(0);
        assertEquals(EdgeEnd.TARGET, reversedA03.end().orElseThrow());
        assertTrue(reversedA03.message().contains("接続先"), reversedA03.message());
    }

    @Test
    void 四隅の角で明示方向を採用し明示方向に沿わない退出は両端で矛盾する() {
        // A の本体 [0, 80, 100, 60] の四隅。解決済みの辺 s1、明示 s2 (隣接する辺)。両端とも同じ角に戻る自己ループ
        record Corner(Point point, Side northOrSouth, Side eastOrWest) {
        }
        List<Corner> corners = List.of(
                new Corner(new Point(100, 80), Side.NORTH, Side.EAST),
                new Corner(new Point(0, 80), Side.NORTH, Side.WEST),
                new Corner(new Point(100, 140), Side.SOUTH, Side.EAST),
                new Corner(new Point(0, 140), Side.SOUTH, Side.WEST));

        for (Corner c : corners) {
            // 明示するのは隣接する 2 辺のそれぞれ。もう一方を解決済みの辺にする
            for (Side explicitSide : List.of(c.northOrSouth(), c.eastOrWest())) {
                Side resolved = explicitSide == c.northOrSouth() ? c.eastOrWest() : c.northOrSouth();
                Endpoint corner = new Endpoint(new NodeId("A"), c.point(), resolved);
                String label = c.point() + " 解決済み " + resolved + " / 明示 " + explicitSide;

                // 明示方向へ 20px 出て戻る。診断なし (余白 4 を抜ける)
                Polyline outward = Polyline.of(c.point(), step(c.point(), explicitSide, 20), c.point());
                FixedRouteValidator.Result ok = validate(List.of(A), new FixedEdge(F1, outward,
                        FixedEnd.explicit(corner, explicitSide), FixedEnd.explicit(corner, explicitSide)));
                assertEquals(List.of(), summarize(ok), label + " 明示方向への退出");

                // 解決済みの辺に沿って 20px 出て戻る。明示方向には辺に沿う移動として両端で矛盾し、帯の中なので警告
                Polyline tangent = Polyline.of(c.point(), step(c.point(), resolved, 20), c.point());
                FixedRouteValidator.Result bad = validate(List.of(A), new FixedEdge(F1, tangent,
                        FixedEnd.explicit(corner, explicitSide), FixedEnd.explicit(corner, explicitSide)));
                assertEquals(List.of(
                        Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.SOURCE),
                        Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.TARGET),
                        Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")), summarize(bad), label + " 辺に沿う退出");
            }
        }
    }

    @Test
    void 片端だけ明示した場合は明示した端だけ方向を検査し未指定の端は解決済みの辺で退出を走査する() {
        // 北東の角 (100, 80)。解決済み NORTH、明示 EAST は接続元だけ。接続先は未指定 (解決済みの NORTH)
        Polyline loop = Polyline.of(C_EAST.position(), new Point(120, 80), C_EAST.position());

        // 接続元が EAST へ出るのは整合する。接続先は未指定なので方向は報告しない。
        // 退出の走査は接続元が EAST (明示)、接続先が NORTH (解決済み)。EAST から戻る区間は NORTH の退出ではないので警告
        FixedRouteValidator.Result sourceOnly = validate(List.of(A), new FixedEdge(F1, loop,
                FixedEnd.explicit(C_NORTH, Side.EAST), FixedEnd.unspecified(C_NORTH)));
        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")), summarize(sourceOnly));

        // 逆に接続先だけ EAST を明示すると、接続元は NORTH で走査して最初の区間が許容されない
        FixedRouteValidator.Result targetOnly = validate(List.of(A), new FixedEdge(F1, loop,
                FixedEnd.unspecified(C_NORTH), FixedEnd.explicit(C_NORTH, Side.EAST)));
        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")), summarize(targetOnly));

        // 未指定の端が辺に沿う方向へ進んでも方向の ERROR にはならない (報告するのは明示した端だけ)。
        // ただし接続先は未指定なので解決済みの EAST で退出を走査し、北から戻る区間は EAST の退出ではないので警告
        Polyline north = Polyline.of(C_EAST.position(), new Point(100, 60), C_EAST.position());
        FixedRouteValidator.Result unspecifiedAlong = validate(List.of(A), new FixedEdge(F1, north,
                FixedEnd.explicit(C_EAST, Side.NORTH), FixedEnd.unspecified(C_EAST)));
        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")), summarize(unspecifiedAlong),
                "方向の ERROR はない。未指定の端は解決済みの EAST で走査するので再進入は警告");

        // 両端を NORTH で明示すれば両端とも NORTH で走査し、診断なし
        FixedRouteValidator.Result bothNorth = validate(List.of(A), new FixedEdge(F1, north,
                FixedEnd.explicit(C_EAST, Side.NORTH), FixedEnd.explicit(C_EAST, Side.NORTH)));
        assertEquals(List.of(), summarize(bothNorth), "両端とも NORTH として退出する");

        // 接続元の明示だけが指定辺にない (右辺中央を NORTH で明示)。接続先の検査は続く
        Polyline pLoop = Polyline.of(P.position(), new Point(100, 60), P.position());
        FixedRouteValidator.Result offEdge = validate(List.of(A), new FixedEdge(F1, pLoop,
                FixedEnd.explicit(P, Side.NORTH), FixedEnd.unspecified(P)));
        assertEquals(List.of(Expect.error(DiagnosticCode.FIXED_END_OFF_EDGE, EdgeEnd.SOURCE, "A"),
                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")), summarize(offEdge),
                "退出の走査は明示した NORTH。帯を北へ抜けるので許容、(100,60) から (100,110) への再進入は EAST の退出ではないので警告");
    }

    @Test
    void 入力不整合の辺があっても他の辺の検査は止まらない() {
        // A03 (OFF_EDGE)、正常、A05 (方向 ERROR + 警告)、A07 (OFF_EDGE)、A06 (警告のみ)、正常 を混在させる
        FixedEdge a03 = new FixedEdge(F1, route("100,110 100,60 300,60 400,110"), FixedEnd.explicit(P, Side.NORTH),
                FixedEnd.explicit(Q, Side.WEST));
        FixedEdge ok1 = explicit(F2, "100,110 250,40 400,110", P, Q);
        FixedEdge a05 = new FixedEdge(F3, route("100,80 100,60 300,60 400,110"), FixedEnd.explicit(C_NORTH, Side.EAST),
                FixedEnd.explicit(Q, Side.WEST));
        FixedEdge a07 = new FixedEdge(F4, route("100,110 400,110"),
                FixedEnd.explicit(new Endpoint(new NodeId("A"), new Point(100, 110), Side.NORTH), Side.EAST),
                FixedEnd.explicit(Q, Side.WEST));
        FixedEdge a06 = new FixedEdge(new EdgeId("F5"), route("100,110 100,60 300,60 400,110"),
                FixedEnd.unspecified(P), FixedEnd.explicit(Q, Side.WEST));
        FixedEdge ok2 = explicit(new EdgeId("F6"), "100,110 150,110 150,150 350,150 350,110 400,110", P, Q);

        FixedRouteValidator.Result result = validate(List.of(A, B), a03, ok1, a05, a07, a06, ok2);

        assertEquals(List.of(
                Expect.error(DiagnosticCode.FIXED_END_OFF_EDGE, EdgeEnd.SOURCE, "A"),
                Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.SOURCE),
                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A"),
                Expect.error(DiagnosticCode.FIXED_END_OFF_EDGE, EdgeEnd.SOURCE, "A"),
                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")), summarize(result),
                "辺の入力順。診断のない辺 (F2, F6) も結果には残る");
        assertEquals(List.of(F2, new EdgeId("F5"), new EdgeId("F6")), edgeIds(result.drawable()),
                "正常辺 (F2, F6) と警告のみの辺 (F5) は描画を続ける");
        assertEquals(List.of(F1, F3, F4), result.rejected());
        assertEquals(6, result.edgeValidations().size(), "全入力辺に対し入力順にちょうど 1 件");
        assertEquals(List.of(), summarize(result.diagnosticsFor(F2)));
        assertEquals(List.of(), result.diagnosticsFor(new EdgeId("F6")));
        assertSame(ok1, result.edgeValidations().get(1).edge());
        assertSame(a03, result.edgeValidations().get(0).edge());
        assertFalse(result.edgeValidations().get(0).drawable());
        assertTrue(result.edgeValidations().get(1).drawable());
    }

    /** {@code from} から {@code side} の外向きに {@code px} だけ進んだ点。 */
    private static Point step(Point from, Side side, int px) {
        return switch (side) {
            case NORTH -> new Point(from.x(), from.y() - px);
            case EAST -> new Point(from.x() + px, from.y());
            case SOUTH -> new Point(from.x(), from.y() + px);
            case WEST -> new Point(from.x() - px, from.y());
        };
    }

    @Test
    void 小数座標で同一直線上の中間点は丸め誤差があっても折れとみなさない() {
        // A の幅を 100.1 にして、右端 (100.1) に接続点を置く。禁止領域の右端は 104.1。
        // 変位 (0.2, -0.2) と (0.6, -0.6) は倍精度では正確に 0.2, 0.6 にならないが、同一直線上の同方向である
        Node a = new Node(new NodeId("A"), new Rect(0, 80, 100.1, 60), 4, true);
        Endpoint p = new Endpoint(new NodeId("A"), new Point(100.1, 110.2), Side.EAST);

        FixedEdge straight = explicit(F1, "100.1,110.2 100.3,110.0 100.9,109.4 110.9,99.4 400,110", p, Q);

        assertEquals(List.of(), summarize(validate(List.of(a, B), straight)));

        // 3 番目の変位を (0.6, -0.5) にすると同じ方角 (右上) でも傾きが変わる。帯の中 (x < 104.1) なので A の警告
        FixedEdge bent = explicit(F2, "100.1,110.2 100.3,110.0 100.9,109.5 110,100 400,110", p, Q);

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")),
                summarize(validate(List.of(a, B), bent)));
    }

    @Test
    void 同一直線上の逆行は折り返しとして帯の中なら侵入になる() {
        // (100,110) → (102,110) → (101,110) → (110,110) → Q。102 から 101 へは逆向き (折り返し)。
        // そのあとの (101,110) → (110,110) は再び東向きだが、走査は逆行の時点で止まるので許容されない
        FixedRouteValidator.Result result = validate(List.of(A, B),
                explicit(F1, "100,110 102,110 101,110 110,110 400,110", P, Q));

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")), summarize(result));
    }

    @Nested
    class 同方向判定 {

        @Test
        void 外積と内積で同一直線上の同方向を判定する() {
            assertTrue(FixedRouteValidator.sameDirection(2, -2, 8, -8), "同じ傾きで進む");
            assertTrue(FixedRouteValidator.sameDirection(1, -10, 9, -90), "F02 と同じ傾きで進む");
            assertTrue(FixedRouteValidator.sameDirection(150, -70, 300, -140), "長さが違うだけ");
            // 逆行 (同一直線上で内積が負)
            assertFalse(FixedRouteValidator.sameDirection(2, 0, -2, 0));
            assertFalse(FixedRouteValidator.sameDirection(1, -10, -9, 90));
            // 同じ方角 (右上) でも傾きが違う
            assertFalse(FixedRouteValidator.sameDirection(2, -2, 8, -2));
            // 垂直
            assertFalse(FixedRouteValidator.sameDirection(0, -10, 10, 0));
        }

        @Test
        void 倍精度の丸め誤差は許容して目視できる折れは区別する() {
            double ax = 100.3 - 100.1;
            double ay = 110.0 - 110.2;
            double bx = 100.9 - 100.3;
            double by = 109.4 - 110.0;
            assertTrue(FixedRouteValidator.sameDirection(ax, ay, bx, by), "丸め誤差だけのずれ");
            assertFalse(FixedRouteValidator.sameDirection(ax, ay, bx, 109.5 - 110.0), "傾きが変わる");
            // 許容は相対。1e-9 rad 程度の折れは同一直線、1e-6 rad 程度の折れは折れとみなす
            assertTrue(FixedRouteValidator.sameDirection(1, 0, 1, 1e-10));
            assertFalse(FixedRouteValidator.sameDirection(1, 0, 1, 1e-6));
        }

        @Test
        void 外向きの成分は傾きの大きさを問わない() {
            assertTrue(FixedRouteValidator.outward(Side.EAST, 1e-14, -1e6));
            assertTrue(FixedRouteValidator.outward(Side.EAST, 1, -100));
            assertFalse(FixedRouteValidator.outward(Side.EAST, 0, -1));
            assertFalse(FixedRouteValidator.outward(Side.EAST, -1, 100));
            assertTrue(FixedRouteValidator.outward(Side.WEST, -1, 0));
            assertTrue(FixedRouteValidator.outward(Side.NORTH, 5, -0.1));
            assertTrue(FixedRouteValidator.outward(Side.SOUTH, 0, 0.1));
            assertFalse(FixedRouteValidator.outward(Side.SOUTH, 0, -0.1));
        }
    }

    @Test
    void 禁止領域の境界への一点接触と境界上の通過は診断なし() {
        // D [200, 100, 20, 20] の左下の角は (200, 120)。下辺は y = 120
        Node d = new Node(new NodeId("D"), new Rect(200, 100, 20, 20), 0, true);

        FixedEdge corner = explicit(F1, "100,110 200,120 300,120 400,110", P, Q);
        assertEquals(List.of(), summarize(validate(List.of(A, B, d), corner)));

        FixedEdge along = explicit(F2, "100,110 150,120 300,120 400,110", P, Q);
        assertEquals(List.of(), summarize(validate(List.of(A, B, d), along)));
    }

    @Test
    void 抜けたあとの帯への再侵入を検出する() {
        FixedEdge reentry = explicit(F1, "100,110 150,110 102,110 102,60 350,60 350,110 400,110", P, Q);

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")),
                summarize(validate(List.of(A, B), reentry)));
    }

    @Test
    void 余白が重なる別ノード間の直進は到達を要求せず許容する() {
        // B を [102, 80, 100, 60] に置く。A の禁止領域の右端 104 と B の左端 98 が重なる
        Node bNear = new Node(new NodeId("B"), new Rect(102, 80, 100, 60), 4, true);
        Endpoint qNear = new Endpoint(new NodeId("B"), new Point(102, 110), Side.WEST);

        FixedRouteValidator.Result result = validate(List.of(A, bNear), explicit(F1, "100,110 102,110", P, qNear));

        assertEquals(List.of(), result.diagnostics());
    }

    @Test
    void 同じ辺の同じ図形への複数回の侵入と本体と余白への同時侵入は一つにまとめる() {
        // (100,110) → (90,110) は本体の内部、(90,110) → (105,110) は本体と帯を通る。A は 1 回だけ
        FixedRouteValidator.Result result = validate(List.of(A, B), explicit(F1, "100,110 90,110 105,110 400,110", P, Q));

        assertEquals(List.of(
                Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.SOURCE),
                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")), summarize(result));
    }

    @Test
    void 複数の図形への侵入は図形の入力順で一つの警告にまとめる() {
        // A の帯の中で折れ、そのあと注釈 N1 [190, 94, 120, 32] を横切る
        Node n1 = new Node(new NodeId("N1"), new Rect(190, 94, 120, 32), 4, true);
        Node n3 = new Node(new NodeId("N3"), new Rect(165, 70, 20, 20), 0, true);
        FixedEdge edge = explicit(F1, "100,110 102,110 102,100 150,100 200,110 310,110 400,110", P, Q);

        FixedRouteValidator.Result result = validate(List.of(A, B, n1, n3), edge);

        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A", "N1")),
                summarize(result), "図形の入力順 (A, B, N1, N3)。経路上の順序ではない");
    }

    @Test
    void 正常_警告のみ_エラーの辺を混在させても順序と描画対象が定まる() {
        Node n1 = new Node(new NodeId("N1"), new Rect(190, 94, 120, 32), 4, true);
        Node n3 = new Node(new NodeId("N3"), new Rect(165, 70, 20, 20), 0, true);
        FixedEdge normal = explicit(F1, "100,110 150,110 150,150 350,150 350,110 400,110", P, Q);
        FixedEdge warning = explicit(F2, "100,110 400,110", P, Q);
        FixedEdge error = explicit(F3, "100,110 100,60 300,60 400,110", P, Q);
        FixedEdge selfLoop = selfLoop(F4, "100,110 102,110 100,110");

        FixedRouteValidator.Result result = validate(List.of(A, B, n1, n3), normal, warning, error, selfLoop);

        assertEquals(List.of(
                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "N1"),
                Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.SOURCE),
                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A"),
                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")), summarize(result));
        assertEquals(List.of(F1, F2, F4), edgeIds(result.drawable()), "正常辺と警告辺は描画を続ける");
        assertEquals(List.of(F3), result.rejected());
        assertTrue(result.hasErrors());
        assertEquals(List.of(
                Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.SOURCE),
                Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "A")),
                summarize(result.diagnosticsFor(F3)));
    }

    // ---- 08-4 警告の表示と描画継続 (テスト用の呼び出し側) ----

    @Test
    void 呼び出し側は警告を表示用の文面に整形し描画対象の点列を入力と完全一致で受け取る() {
        Node n1 = new Node(new NodeId("N1"), new Rect(190, 94, 120, 32), 4, true);
        Node n3 = new Node(new NodeId("N3"), new Rect(165, 70, 20, 20), 0, true);
        FixedEdge both = explicit(F1, "100,110 250,40 400,110", P, Q);
        FixedEdge ok = explicit(F2, "100,110 150,110 150,150 350,150 350,110 400,110", P, Q);

        FixedRouteValidator.Result result = validate(List.of(A, B, n1, n3), both, ok);

        // F01 の斜線は x ≈ 143 で y = 90 (N1 の禁止領域の上端) を下回り、N1 には触れない。
        // N3 [165, 70, 20, 20] の本体は横切る。表示層 (cli) は未実装なので、呼び出し側で文面を組み立てる。
        // 文言は「経路を変更しない」ことだけを述べる。描画対象に採るかは drawable() が別に返す (ADR-0010)。
        List<String> lines = result.diagnostics().stream().map(Diagnostic::display).toList();
        assertEquals(List.of("WARNING　図 D1 の辺 F1 が禁止領域 N3 を通過しています。指定経路は変更しません。"), lines);

        // 描画処理への受け渡し。点数・順序・座標が入力と完全一致
        List<List<Point>> handedOff = new ArrayList<>();
        for (FixedEdge edge : result.drawable()) {
            handedOff.add(new ArrayList<>(edge.route().points()));
        }
        assertEquals(List.of(both.route().points(), ok.route().points()), handedOff);
        assertEquals(List.of(F1, F2), edgeIds(result.drawable()));
    }

    @Test
    void 検査はFIXEDをAUTOのedgesに加えず固定経路の回避用の型は元の点列を保つ() {
        FixedEdge edge = explicit(F1, "100,110 250,40 400,110", P, Q);
        FixedRouteValidator.Result result = validate(List.of(A, B), edge);

        FixedRoute fixedRoute = result.drawable().get(0).toFixedRoute();
        assertEquals(F1, fixedRoute.edgeId());
        assertSame(edge.route(), fixedRoute.route(), "点列を作り直さない");
    }

    // ---- 型の構築時検査 ----

    @Nested
    class 型の検査 {

        @Test
        void FixedEnd_は明示方向と解決済みの辺が違っても生成を拒否せず検査用の方向は明示を優先する() {
            // 08a (ADR-0010)。生成時には本体矩形が分からず、正当な角の指定と辺上にない指定を区別できない。
            // 方向の不一致だけでは拒否しない。不整合は検査時に FIXED_END_OFF_EDGE として返す
            assertDoesNotThrow(() -> FixedEnd.explicit(P, Side.NORTH));
            assertDoesNotThrow(() -> FixedEnd.explicit(P, Side.WEST));
            assertTrue(FixedEnd.explicit(P, Side.NORTH).isDirectionExplicit());
            assertEquals(Optional.of(Side.NORTH), FixedEnd.explicit(P, Side.NORTH).explicitDirection());
            // 元の Endpoint は書き換えない
            assertEquals(Side.EAST, FixedEnd.explicit(P, Side.NORTH).endpoint().side());
            // 検査に使う方向は明示があれば明示、なければ解決済みの辺
            assertEquals(Side.NORTH, FixedEnd.explicit(P, Side.NORTH).effectiveSide());
            assertEquals(Side.EAST, FixedEnd.explicit(P, Side.EAST).effectiveSide());
            assertEquals(Side.EAST, FixedEnd.unspecified(P).effectiveSide());
            assertFalse(FixedEnd.unspecified(P).isDirectionExplicit());
            assertEquals(Optional.empty(), FixedEnd.unspecified(P).explicitDirection());
            // 構造上の不正 (null) は今も拒否する
            assertThrows(NullPointerException.class, () -> new FixedEnd(null, Optional.empty()));
            assertThrows(NullPointerException.class, () -> new FixedEnd(P, null));
            assertThrows(NullPointerException.class, () -> FixedEnd.explicit(null, Side.EAST));
            assertThrows(NullPointerException.class, () -> FixedEnd.explicit(P, null));
            assertThrows(NullPointerException.class, () -> FixedEnd.unspecified(null));
        }

        @Test
        void Request_は空白の図ID_null_重複する図形ID_重複するエッジIDを拒否する() {
            assertThrows(IllegalArgumentException.class,
                    () -> new FixedRouteValidator.Request(" ", List.of(A), List.of()));
            assertThrows(NullPointerException.class,
                    () -> new FixedRouteValidator.Request(DIAGRAM, null, List.of()));
            assertThrows(NullPointerException.class,
                    () -> new FixedRouteValidator.Request(DIAGRAM, List.of(A), null));
            assertThrows(NullPointerException.class,
                    () -> new FixedRouteValidator.Request(DIAGRAM, Arrays.asList(A, null), List.of()));
            assertThrows(IllegalArgumentException.class,
                    () -> new FixedRouteValidator.Request(DIAGRAM, List.of(A, new Node(new NodeId("A"), A_BODY, 0, true)), List.of()));
            FixedEdge edge = explicit(F1, "100,110 400,110", P, Q);
            assertThrows(IllegalArgumentException.class,
                    () -> new FixedRouteValidator.Request(DIAGRAM, List.of(A), List.of(edge, edge)));
            assertThrows(UnsupportedOperationException.class,
                    () -> new FixedRouteValidator.Request(DIAGRAM, List.of(A), List.of()).edges().clear());
        }

        @Test
        void Result_は他の図の診断_別の辺の診断_重複するエッジIDを拒否し公開する一覧は不変である() {
            // 08a (ADR-0010)。Result は辺ごとの結果から組む。診断は EdgeValidation の中に置く
            FixedEdge edge = explicit(F1, "100,110 400,110", P, Q);
            FixedRouteValidator.EdgeValidation ok = new FixedRouteValidator.EdgeValidation(edge, List.of());

            // 別の図の診断
            FixedRouteValidator.EdgeValidation foreignDiagram = new FixedRouteValidator.EdgeValidation(edge,
                    List.of(Diagnostic.of(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, "D2", F1, Optional.empty(), List.of(), "x")));
            assertThrows(IllegalArgumentException.class,
                    () -> new FixedRouteValidator.Result(DIAGRAM, List.of(foreignDiagram)));
            // 別の辺の診断 (EdgeValidation の段階で拒否)
            assertThrows(IllegalArgumentException.class, () -> new FixedRouteValidator.EdgeValidation(edge,
                    List.of(Diagnostic.of(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, DIAGRAM, F2, Optional.empty(), List.of(), "x"))));
            // 重複するエッジ ID
            assertThrows(IllegalArgumentException.class,
                    () -> new FixedRouteValidator.Result(DIAGRAM, List.of(ok, ok)));
            // 空白の図 ID と null
            assertThrows(IllegalArgumentException.class,
                    () -> new FixedRouteValidator.Result(" ", List.of(ok)));
            assertThrows(NullPointerException.class, () -> new FixedRouteValidator.Result(DIAGRAM, null));
            assertThrows(NullPointerException.class,
                    () -> new FixedRouteValidator.Result(DIAGRAM, Arrays.asList(ok, null)));

            // 公開する一覧は不変
            FixedRouteValidator.Result result = new FixedRouteValidator.Result(DIAGRAM, List.of(ok));
            assertThrows(UnsupportedOperationException.class, () -> result.edgeValidations().clear());
            assertThrows(UnsupportedOperationException.class, () -> result.drawable().clear());
            assertThrows(UnsupportedOperationException.class, () -> result.diagnostics().clear());
            assertThrows(UnsupportedOperationException.class, () -> result.rejected().clear());
            assertThrows(UnsupportedOperationException.class, () -> result.diagnosticsFor(F1).clear());
            assertThrows(UnsupportedOperationException.class, () -> ok.diagnostics().clear());
        }

        @Test
        void Diagnostic_はnullと空白を拒否し対象IDは不変で表示の文面は重大度_図_辺_原因の順に組む() {
            assertThrows(IllegalArgumentException.class,
                    () -> new Diagnostic(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, Severity.ERROR, "", F1,
                            Optional.empty(), List.of(), "x"));
            assertThrows(IllegalArgumentException.class,
                    () -> new Diagnostic(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, Severity.ERROR, DIAGRAM, F1,
                            Optional.empty(), List.of(), " "));
            assertThrows(NullPointerException.class,
                    () -> new Diagnostic(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, Severity.ERROR, DIAGRAM, F1,
                            null, List.of(), "x"));
            Diagnostic d = new Diagnostic(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, Severity.WARNING, DIAGRAM, F1,
                    Optional.empty(), List.of("N1", "N3"), "辺 F1 が禁止領域 N1、N3 を通過しています。指定経路を維持します。");
            assertEquals("WARNING　図 D1 の辺 F1 が禁止領域 N1、N3 を通過しています。指定経路を維持します。", d.display());
            assertFalse(d.isError());
            assertTrue(new Diagnostic(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, Severity.ERROR, DIAGRAM, F1,
                    Optional.empty(), List.of(), "x").isError());
            assertThrows(UnsupportedOperationException.class, () -> d.subjectIds().add("B"));
        }

        @Test
        void validate_はnullを拒否する() {
            assertThrows(NullPointerException.class, () -> FixedRouteValidator.validate(null));
        }

        @Test
        void 図形の一覧が空でも接続先が解決できないことだけを報告する() {
            FixedRouteValidator.Result result = validate(List.of(), explicit(F1, "100,110 400,110", P, Q));

            assertEquals(List.of(
                    Expect.error(DiagnosticCode.FIXED_END_UNRESOLVED, EdgeEnd.SOURCE, "A"),
                    Expect.error(DiagnosticCode.FIXED_END_UNRESOLVED, EdgeEnd.TARGET, "B")), summarize(result));
        }

        @Test
        void 固定経路がなければ診断も描画対象もない() {
            FixedRouteValidator.Result result = validate(List.of(A, B));

            assertEquals(List.of(), result.diagnostics());
            assertEquals(List.of(), result.drawable());
            assertFalse(result.hasErrors());
        }
    }

    // ---- 通過可否 (ADR-0020 決定1・3)。同じ矩形を true / false で切り替えると、侵入の警告だけが切り替わる ----

    /** 注釈と同じ矩形 [190, 94, 120, 32]、余白 4。{@code obstacle} だけが違う。 */
    private static Node annotation(boolean obstacle) {
        return new Node(new NodeId("N1"), new Rect(190, 94, 120, 32), 4, obstacle);
    }

    @Test
    void 同じ矩形をtrueからfalseに切り替えると固定経路の侵入警告だけが切り替わる() {
        // 本体を横切る直線と、余白の帯だけを通る直線 (F07 と同じ)。true なら N1 の警告 1 件、false なら診断なし
        FixedEdge crosses = explicit(F1, "100,110 400,110", P, Q);
        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "N1")),
                summarize(validate(List.of(A, B, annotation(true)), crosses)));
        assertEquals(List.of(), summarize(validate(List.of(A, B, annotation(false)), crosses)));
        assertEquals(List.of(crosses), validate(List.of(A, B, annotation(false)), crosses).drawable());

        Node bandTrue = new Node(new NodeId("N1"), new Rect(190, 112, 120, 32), 4, true);
        Node bandFalse = new Node(new NodeId("N1"), new Rect(190, 112, 120, 32), 4, false);
        FixedEdge band = explicit(F2, "100,110 400,110", P, Q);
        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "N1")),
                summarize(validate(List.of(A, B, bandTrue), band)));
        assertEquals(List.of(), summarize(validate(List.of(A, B, bandFalse), band)));

        // false に大きな余白を与えても警告は出ない
        assertEquals(List.of(), summarize(validate(List.of(A, B,
                new Node(new NodeId("N1"), new Rect(190, 94, 120, 32), 50, false)), crosses)));
    }

    @Test
    void 接続先がfalseでも辺上にない接続点_始終点のずれ_方向の矛盾_未知IDはtrueと同じERRORを返す() {
        // 通過可能な Pool の本体 [600, 0, 200, 100]、余白 40。両端を Pool にした固定経路で、端ごとの検査を確かめる
        Node pool = new Node(new NodeId("POOL-001001"), new Rect(600, 0, 200, 100), 40, false);
        List<Node> nodes = List.of(pool);
        Endpoint poolWest = new Endpoint(new NodeId("POOL-001001"), new Point(600, 50), Side.WEST);
        Endpoint poolEast = new Endpoint(new NodeId("POOL-001001"), new Point(800, 50), Side.EAST);

        // 本体の辺上にない (余白の外周 x = 560 を WEST と指定)
        Endpoint offEdge = new Endpoint(new NodeId("POOL-001001"), new Point(560, 50), Side.WEST);
        assertEquals(List.of(Expect.error(DiagnosticCode.FIXED_END_OFF_EDGE, EdgeEnd.TARGET, "POOL-001001")),
                summarize(validate(nodes, explicit(F1, "600,50 560,50", poolWest, offEdge))));

        // 本体の辺上だが経路の終点が一致しない (方向は未指定)
        FixedEdge mismatch = new FixedEdge(F2, route("600,50 800,60"), FixedEnd.unspecified(poolWest), FixedEnd.unspecified(poolEast));
        assertEquals(List.of(Expect.error(DiagnosticCode.FIXED_ROUTE_ENDPOINT_MISMATCH, EdgeEnd.TARGET)),
                summarize(validate(nodes, mismatch)));

        // 明示方向 (終点は EAST) と矛盾する進入 (上から入る)
        FixedEdge direction = new FixedEdge(F3, route("600,50 560,50 560,120 800,120 800,50"),
                FixedEnd.explicit(poolWest, Side.WEST), FixedEnd.explicit(poolEast, Side.EAST));
        assertEquals(List.of(Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.TARGET)),
                summarize(validate(nodes, direction)));

        // 未知 ID
        Endpoint unknown = new Endpoint(new NodeId("Z"), new Point(10, 10), Side.EAST);
        assertEquals(List.of(Expect.error(DiagnosticCode.FIXED_END_UNRESOLVED, EdgeEnd.TARGET, "Z")),
                summarize(validate(nodes, explicit(new EdgeId("F4"), "600,50 10,10", poolWest, unknown))));
    }

    @Test
    void falseの接続ノードの本体や余白を通る固定経路に侵入の警告は出ず有効区間の検査はtrueと同じ() {
        // Pool (false、余白 40) の WEST (600,50) から EAST (800,50) へ、本体を横切る固定経路。通過可なので警告なし
        Node pool = new Node(new NodeId("POOL-001001"), new Rect(600, 0, 200, 100), 40, false);
        Endpoint poolWest = new Endpoint(new NodeId("POOL-001001"), new Point(600, 50), Side.WEST);
        Endpoint poolEast = new Endpoint(new NodeId("POOL-001001"), new Point(800, 50), Side.EAST);
        // WEST から出て EAST から出る経路を、始点は WEST・終点は EAST へ出るよう明示すると両端で方向 ERROR。侵入の警告はない
        FixedEdge crosses = new FixedEdge(F1, route("600,50 800,50"),
                FixedEnd.explicit(poolWest, Side.WEST), FixedEnd.explicit(poolEast, Side.EAST));
        assertEquals(List.of(Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.SOURCE),
                Expect.error(DiagnosticCode.FIXED_DIRECTION_MISMATCH, EdgeEnd.TARGET)),
                summarize(validate(List.of(pool), crosses)), "方向は false でも検査する。本体の通過は検査しない");

        // 方向を未指定にすれば (WEST の始点から EAST へ出る経路でも) 方向の検査はなく、false の本体を横切っても診断なし。
        // 明示方向は解決済みの辺と違うと両方の辺上にあることを要求される (ADR-0010 決定1) ので、ここでは未指定にする
        FixedEdge straight = new FixedEdge(F2, route("600,50 800,50"), FixedEnd.unspecified(poolWest), FixedEnd.unspecified(poolEast));
        assertEquals(List.of(), summarize(validate(List.of(pool), straight)));
        assertEquals(List.of(straight), validate(List.of(pool), straight).drawable());

        // 長さ 0 の固定経路は false でも NO_SEGMENT
        FixedEdge noSegment = new FixedEdge(F3, route("600,50 600,50 600,50"),
                FixedEnd.unspecified(poolWest), FixedEnd.unspecified(poolWest));
        assertEquals(List.of(Expect.error(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT)), summarize(validate(List.of(pool), noSegment)));
    }

    @Test
    void 接続ノードがtrueで第三者がfalseなら第三者を横切っても警告にならない() {
        // A・B は true。間にある Pool (false) を横切る固定経路。A・B の帯は出口規則で許容され、Pool は警告にならない
        Node pool = new Node(new NodeId("POOL-001001"), new Rect(150, 60, 200, 100), 0, false);
        FixedEdge edge = explicit(F1, "100,110 400,110", P, Q);

        assertEquals(List.of(), summarize(validate(List.of(A, B, pool), edge)));
        // 同じ矩形が true なら、A・B の帯の許容はそのまま Pool の警告になる
        assertEquals(List.of(Expect.warning(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, "POOL-001001")),
                summarize(validate(List.of(A, B, new Node(new NodeId("POOL-001001"), new Rect(150, 60, 200, 100), 0, true)), edge)));
    }

    // ---- helpers ----

    private static FixedRouteValidator.Result validate(List<Node> nodes, FixedEdge... edges) {
        return FixedRouteValidator.validate(new FixedRouteValidator.Request(DIAGRAM, nodes, List.of(edges)));
    }

    /** 両端の接続方向を明示した辺。 */
    private static FixedEdge explicit(EdgeId edgeId, String points, Endpoint source, Endpoint target) {
        return new FixedEdge(edgeId, route(points), FixedEnd.explicit(source, source.side()),
                FixedEnd.explicit(target, target.side()));
    }

    /** 始点・終点とも同じポートに戻る自己ループ。両端の方向を明示する。 */
    private static FixedEdge selfLoop(EdgeId edgeId, String points) {
        return new FixedEdge(edgeId, route(points), FixedEnd.explicit(P, Side.EAST), FixedEnd.explicit(P, Side.EAST));
    }

    /** {@code port} から {@code next} へ進んで {@code port} に戻る 3 点の経路。{@code end} だけ方向を明示する。 */
    private static FixedEdge oneWayExplicit(EdgeEnd end, Endpoint port, Side side, Point next) {
        Polyline route = Polyline.of(port.position(), next, port.position());
        FixedEnd explicitEnd = FixedEnd.explicit(port, side);
        FixedEnd unspecifiedEnd = FixedEnd.unspecified(port);
        return end == EdgeEnd.SOURCE
                ? new FixedEdge(F1, route, explicitEnd, unspecifiedEnd)
                : new FixedEdge(F1, route, unspecifiedEnd, explicitEnd);
    }

    /** A の本体 [0, 80, 100, 60] の {@code side} 側の辺の中央にある接続点。 */
    private static Endpoint portOn(Side side) {
        return switch (side) {
            case NORTH -> new Endpoint(new NodeId("A"), new Point(50, 80), Side.NORTH);
            case EAST -> P;
            case SOUTH -> new Endpoint(new NodeId("A"), new Point(50, 140), Side.SOUTH);
            case WEST -> new Endpoint(new NodeId("A"), new Point(0, 110), Side.WEST);
        };
    }

    /**
     * {@code port} から {@code side} の外向きに {@code along}、辺に沿って (時計回りに) {@code across} だけ進んだ点。
     */
    private static Point offset(Endpoint port, Side along, int alongPx, int acrossPx) {
        double x = port.position().x();
        double y = port.position().y();
        return switch (along) {
            case NORTH -> new Point(x + acrossPx, y - alongPx);
            case EAST -> new Point(x + alongPx, y + acrossPx);
            case SOUTH -> new Point(x - acrossPx, y + alongPx);
            case WEST -> new Point(x - alongPx, y - acrossPx);
        };
    }

    private static List<Expect> summarize(FixedRouteValidator.Result result) {
        return summarize(result.diagnostics());
    }

    private static List<Expect> summarize(List<Diagnostic> diagnostics) {
        return diagnostics.stream().map(Expect::summarize).toList();
    }

    private static List<EdgeId> edgeIds(List<FixedEdge> edges) {
        return edges.stream().map(FixedEdge::edgeId).toList();
    }

    private static Polyline route(String points) {
        String[] tokens = points.split("\\s+");
        Point[] parsed = new Point[tokens.length];
        for (int i = 0; i < tokens.length; i++) {
            String[] xy = tokens[i].split(",");
            parsed[i] = new Point(Double.parseDouble(xy[0]), Double.parseDouble(xy[1]));
        }
        return Polyline.of(parsed);
    }
}
