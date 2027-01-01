package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link RouteConstraints} の出口規則と接続方向の判定 (ADR-0006 決定4)。幾何だけで、配線エンジンは使わない。
 * 入力と期待値は 06 の追加検証 B-01、B-02、A-05、A-06、A-09 と同じ (docs/plans/06-obstacle-review.md §2.2)。
 *
 * <p>座標系は左上原点。A は [0, 80, 100, 60] (右端 100、接続点 (100, 110) EAST)、B は [400, 80, 100, 60]
 * (左端 400、接続点 (400, 110) WEST)。余白 4 の禁止領域は A が [-4, 76, 108, 68]、B が [396, 76, 108, 68]。
 * 図形はすべて true (通過禁止)。true / false の切り替えは「通過可否」の節。
 */
class RouteConstraintsTest {

    private static final Rect A_BODY = new Rect(0, 80, 100, 60);
    private static final Rect B_BODY = new Rect(400, 80, 100, 60);
    /** 余白 4 の A・B。 */
    private static final Node A4 = new Node(new NodeId("A"), A_BODY, 4, true);
    private static final Node B4 = new Node(new NodeId("B"), B_BODY, 4, true);
    /** 余白 0 の A・B。 */
    private static final Node A0 = new Node(new NodeId("A"), A_BODY, 0, true);
    private static final Node B0 = new Node(new NodeId("B"), B_BODY, 0, true);
    private static final Endpoint A_EAST = new Endpoint(new NodeId("A"), new Point(100, 110), Side.EAST);
    private static final Endpoint B_WEST = new Endpoint(new NodeId("B"), new Point(400, 110), Side.WEST);
    private static final RouteConstraints.DirectionViolation SOURCE_NORTH =
            new RouteConstraints.DirectionViolation(RouteConstraints.End.SOURCE, Side.EAST, Side.NORTH);
    private static final RouteConstraints.DirectionViolation SOURCE_SOUTH =
            new RouteConstraints.DirectionViolation(RouteConstraints.End.SOURCE, Side.EAST, Side.SOUTH);
    private static final RouteConstraints.DirectionViolation SOURCE_WEST =
            new RouteConstraints.DirectionViolation(RouteConstraints.End.SOURCE, Side.EAST, Side.WEST);
    private static final RouteConstraints.DirectionViolation TARGET_SOUTH =
            new RouteConstraints.DirectionViolation(RouteConstraints.End.TARGET, Side.WEST, Side.SOUTH);
    private static final RouteConstraints.DirectionViolation TARGET_NORTH =
            new RouteConstraints.DirectionViolation(RouteConstraints.End.TARGET, Side.WEST, Side.NORTH);
    private static final RouteConstraints.DirectionViolation TARGET_WEST =
            new RouteConstraints.DirectionViolation(RouteConstraints.End.TARGET, Side.WEST, Side.WEST);

    /** 05 のラベルありケースで実プロセスが返した経路。 */
    private static final String LEGIT = "100,110 143,110 143,86 357,86 357,110 400,110";
    /** LEGIT を逆向きにたどる経路 (B の WEST から A の EAST へ)。 */
    private static final String LEGIT_REVERSED = "400,110 357,110 357,86 143,86 143,110 100,110";
    /** A の右端と B の左端にぴったり沿って走る経路。EAST を指定したのに NORTH へ出る。 */
    private static final String HUGGING = "100,110 100,84 400,84 400,110";
    /** 出たあとに A の余白の帯 (100 < x < 104) に再侵入する経路。本体には入らない。 */
    private static final String REENTRY = "100,110 143,110 143,100 102,100 102,86 357,86 357,110 400,110";
    /** ポートから A の本体へ逆走する経路。 */
    private static final String REVERSE = "100,110 100,84 60,84 60,60 400,60 400,110";
    /** 同一直線上に経由点がある経路。 */
    private static final String COLLIN = "100,110 102,110 150,110 400,110";

    // ---- レビューの 7 経路 (B-01)。正常 3、違反 4 ----

    @Test
    void レビュー1_直進して抜ける経路は違反なし() {
        assertViolations(List.of(A4, B4), "100,110 150,110", List.of(), List.of());
    }

    // レビューの 7 経路は B の接続点 (400, 110) まで達しない断片なので、最後の区間が EAST に進まないものは
    // 接続先の向きの違反 (TARGET) にもなる。B-01 の表の侵入 ID に加えて、ここでは向きも固定する。

    @Test
    void レビュー2_帯の境界で方向転換できる() {
        assertViolations(List.of(A4, B4), "100,110 104,110 104,150", List.of(), List.of(TARGET_SOUTH));
    }

    @Test
    void レビュー3_帯の中で方向転換するとAを検出する() {
        assertViolations(List.of(A4, B4), "100,110 102,110 102,150", List.of("A"), List.of(TARGET_SOUTH));
    }

    @Test
    void レビュー4_指定方向と違う向きに出るとAの侵入と向き違反になる() {
        assertViolations(List.of(A4, B4), "100,110 100,150", List.of("A"), List.of(SOURCE_SOUTH, TARGET_SOUTH));
    }

    @Test
    void レビュー5_逆行するとAの侵入と向き違反になる() {
        assertViolations(List.of(A4, B4), "100,110 90,110", List.of("A"), List.of(SOURCE_WEST, TARGET_WEST));
    }

    @Test
    void レビュー6_抜けたあとに再侵入するとAを検出する() {
        // 最後の区間は WEST に進むので、接続先の向きの違反にもなる
        assertViolations(List.of(A4, B4), "100,110 150,110 102,110", List.of("A"), List.of(TARGET_WEST));
    }

    @Test
    void レビュー7_同一直線上の経由点を挟んで抜けられる() {
        assertViolations(List.of(A4, B4), "100,110 102,110 104,110 150,110", List.of(), List.of());
    }

    // ---- 06 の固定入力 (B-01、B-02、A-05、A-06) ----

    @Test
    void 実プロセスが返した正常な経路は出口区間を誤検出しない() {
        // 余白込み矩形をそのまま検証に使うと LEGIT も [A, B] になった (A-06)
        assertViolations(List.of(A4, B4), LEGIT, List.of(), List.of());
        assertViolations(List.of(A4, B4, RoutingFixtures.ANNOTATION), LEGIT, List.of(), List.of());
    }

    @Test
    void 逆向きの辺の正常な経路も違反なし() {
        RouteRequest reversed = new RouteRequest(new EdgeId("F1"), B_WEST, A_EAST);

        RouteConstraints.Violations found = RouteConstraints.check(reversed, route(LEGIT_REVERSED),
                RouteConstraints.forbiddenAreas(List.of(A4, B4)));

        assertTrue(found.isEmpty(), found.toString());
    }

    @Test
    void 境界に沿って走る経路は両端で向き違反になり余白があればAとBも検出する() {
        assertViolations(List.of(A4, B4), HUGGING, List.of("A", "B"), List.of(SOURCE_NORTH, TARGET_SOUTH));
    }

    @Test
    void 余白0でも境界に沿って走る経路は向き違反で検出する() {
        // 余白 0 では本体の内部を通らないので、従来は検出できなかった (A-05)
        assertViolations(List.of(A0, B0), HUGGING, List.of(), List.of(SOURCE_NORTH, TARGET_SOUTH));
    }

    @Test
    void 抜けたあとの帯への再侵入を検出する() {
        assertViolations(List.of(A4, B4), REENTRY, List.of("A"), List.of());
    }

    @Test
    void 本体への逆走はAとBの侵入になり両端で向き違反になる() {
        assertViolations(List.of(A4, B4), REVERSE, List.of("A", "B"), List.of(SOURCE_NORTH, TARGET_SOUTH));
    }

    @Test
    void 同一直線上に経由点がある出口を誤検出しない() {
        // 最初と最後の区間だけを除外する規則では [A] になった (B-02)
        assertViolations(List.of(A4, B4), COLLIN, List.of(), List.of());
    }

    // ---- 長さ 0 の区間、自己ループ、余白の重なり ----

    @Test
    void 長さ0の最初と最後の区間は読み飛ばす() {
        assertViolations(List.of(A4, B4), "100,110 100,110 150,110", List.of(), List.of());
        assertViolations(List.of(A4, B4), "100,110 150,110 400,110 400,110", List.of(), List.of());
        assertViolations(List.of(A4, B4), "100,110 100,110 102,110 102,110 104,110 150,110", List.of(), List.of());
    }

    @Test
    void 長さ0の区間を挟んでも向きの判定は最初と最後の有効区間で行う() {
        assertViolations(List.of(A0, B0), "100,110 100,110 100,84 400,84 400,110 400,110", List.of(),
                List.of(SOURCE_NORTH, TARGET_SOUTH));
    }

    @Test
    void 抜けたあとの長さ0の点が帯の中にあれば再侵入として検出する() {
        assertViolations(List.of(A4, B4), "100,110 150,110 102,110 102,110", List.of("A"),
                List.of(new RouteConstraints.DirectionViolation(RouteConstraints.End.TARGET, Side.WEST, Side.WEST)));
    }

    @Test
    void 接続元と接続先が同じノードでも両端が境界に達していれば出口と入口を許容し途中の再侵入は検出する() {
        // A の EAST (100,110) から出て A の WEST (0,110) に戻る自己ループ
        Endpoint aWest = new Endpoint(new NodeId("A"), new Point(0, 110), Side.WEST);
        RouteRequest loop = new RouteRequest(new EdgeId("loop"), A_EAST, aWest);
        List<RouteConstraints.ForbiddenArea> areas = RouteConstraints.forbiddenAreas(List.of(A4));

        // 出口 (100→120) は A の右の境界 (104) を、入口 (-20→0) は左の境界 (-4) を越えている。上の水平線は
        // 禁止領域の上端 (y = 76) より上
        assertTrue(RouteConstraints.check(loop, route("100,110 120,110 120,70 -20,70 -20,110 0,110"), areas)
                .isEmpty());
        // 帯の中 (100 < x < 104、76 < y < 144) で折れ返る区間がある
        RouteConstraints.Violations reentry = RouteConstraints.check(loop,
                route("100,110 120,110 120,100 102,100 -20,100 -20,110 0,110"), areas);
        assertEquals(List.of("A"), reentry.crossedIds());
        assertTrue(reentry.directions().isEmpty(), "両端の向きは正しい");
    }

    @Test
    void 余白が重なった対向ポートの直接接続は両端の出口規則を独立に評価して許容する() {
        // B を [102, 80, 100, 60] に置く。A の禁止領域の右端 104 と B の禁止領域の左端 98 が 6px 重なる
        Node bNear = new Node(new NodeId("B"), new Rect(102, 80, 100, 60), 4, true);
        RouteRequest edge = new RouteRequest(new EdgeId("F1"), A_EAST,
                new Endpoint(new NodeId("B"), new Point(102, 110), Side.WEST));

        // どちらの走査も相手のポートで終わり、自分の禁止領域の境界 (A は 104、B は 98) には達しない。
        // 異なるノードの直接接続には境界への到達を要求しない (ADR-0006 決定8)
        RouteConstraints.Violations found = RouteConstraints.check(edge, route("100,110 102,110"),
                RouteConstraints.forbiddenAreas(List.of(A4, bNear)));

        assertTrue(found.isEmpty(), found.toString());
    }

    // ---- 第三者の辺 (A-09) ----

    @Test
    void 第三者の辺が帯を横切るとその図形を検出する() {
        // D [82, 0, 40, 40] の SOUTH (102, 40) から E [82, 180, 40, 40] の NORTH (102, 180) への直線。
        // x = 102 は A の右の帯 (100 < x < 104) を縦断する
        Node d = new Node(new NodeId("D"), new Rect(82, 0, 40, 40), 0, true);
        Node e = new Node(new NodeId("E"), new Rect(82, 180, 40, 40), 0, true);
        RouteRequest thirdParty = new RouteRequest(new EdgeId("F2"),
                new Endpoint(new NodeId("D"), new Point(102, 40), Side.SOUTH),
                new Endpoint(new NodeId("E"), new Point(102, 180), Side.NORTH));
        Polyline straight = route("102,40 102,180");

        RouteConstraints.Violations withMargin = RouteConstraints.check(thirdParty, straight,
                RouteConstraints.forbiddenAreas(List.of(A4, d, e)));
        assertEquals(List.of("A"), withMargin.crossedIds(), "A の余白 4 の帯を通る");
        assertTrue(withMargin.directions().isEmpty());

        // 余白 0 では x = 102 は本体の外なので、検証は通る (仕様上は許容)
        RouteConstraints.Violations marginZero = RouteConstraints.check(thirdParty, straight,
                RouteConstraints.forbiddenAreas(List.of(A0, d, e)));
        assertTrue(marginZero.isEmpty(), marginZero.toString());
    }

    // ---- 接続方向だけの違反、許容される境界接触、図形と経路の対応 ----

    @Test
    void 余白0で本体の境界の外を迂回しても向きが違えば検出する() {
        // 接続元は SOUTH へ出て、接続先は WEST 辺に NORTH 向き (辺に沿って) 入る
        assertViolations(List.of(A0, B0), "100,110 100,150 400,150 400,110", List.of(),
                List.of(SOURCE_SOUTH, TARGET_NORTH));
    }

    @Test
    void 帯の外で折れて正しい辺から入る経路は許容する() {
        // EAST に出て、帯の外 (x = 105 > 104) で折れ、B は WEST から入る
        assertViolations(List.of(A4, B4), "100,110 105,110 105,86 357,86 357,110 400,110", List.of(), List.of());
    }

    @Test
    void 接続先の辺に沿って入る経路はBの帯の侵入と向き違反になる() {
        // 最後の区間 (400,86)→(400,110) は B の本体の WEST 辺上を走る。余白の帯 (396 < x < 504) の中で折れている
        assertViolations(List.of(A4, B4), "100,110 105,110 105,84 400,84 400,110", List.of("B"),
                List.of(TARGET_SOUTH));
    }

    @Test
    void 接続元と接続先のノードが図形になければ許容はなく向きだけ検査する() {
        // FIXED の固定経路を、辺の端点のノードを図形に含めずに検査する場合
        assertViolations(List.of(), LEGIT, List.of(), List.of());
        assertViolations(List.of(), HUGGING, List.of(), List.of(SOURCE_NORTH, TARGET_SOUTH));
    }

    @Test
    void 禁止領域はtrueの図形だけを図形の入力順で各図形について一度だけ作る() {
        List<RouteConstraints.ForbiddenArea> areas = RouteConstraints.forbiddenAreas(
                List.of(A4, RoutingFixtures.ANNOTATION, B4));

        assertEquals(List.of("A", "NOTE-001003", "B"),
                areas.stream().map(RouteConstraints.ForbiddenArea::diagnosticId).toList());
        assertEquals(new Rect(-4, 76, 108, 68), areas.get(0).forbidden());
        assertEquals(RoutingFixtures.ANNOTATION_BOUNDS, areas.get(1).forbidden());
        assertEquals(new Rect(396, 76, 108, 68), areas.get(2).forbidden());
        assertEquals(A4, areas.get(0).node());
        assertThrows(UnsupportedOperationException.class, () -> areas.clear());
        assertThrows(NullPointerException.class,
                () -> new RouteConstraints.ForbiddenArea(null, new Rect(0, 0, 1, 1)));
    }

    // ---- 通過可否 (ADR-0020 決定1・3)。同じ矩形を true / false で切り替えると、禁止領域の有無だけが変わる ----

    /** 注釈と同じ矩形 [190, 94, 120, 32]。{@code obstacle} だけが違う。 */
    private static Node annotation(boolean obstacle) {
        return new Node(new NodeId("NOTE-001003"), new Rect(190, 94, 120, 32), 4, obstacle);
    }

    @Test
    void falseの図形は余白にかかわらず禁止領域を作らない() {
        List<RouteConstraints.ForbiddenArea> areas = RouteConstraints.forbiddenAreas(
                List.of(A4, annotation(false), B4, new Node(new NodeId("POOL"), new Rect(-50, 0, 600, 400), 40, false)));

        assertEquals(List.of("A", "B"), areas.stream().map(RouteConstraints.ForbiddenArea::diagnosticId).toList(),
                "false の図形は余白 4 でも 40 でも入らない");
        assertEquals(A4, areas.get(0).node());
        assertEquals(new Rect(-4, 76, 108, 68), areas.get(0).forbidden());
        assertTrue(RouteConstraints.forbiddenAreas(List.of(annotation(false))).isEmpty());
    }

    @Test
    void 同じ矩形をtrueからfalseに切り替えると第三者の図形への侵入だけが消える() {
        // A (余白 0) の EAST (100,110) から B (余白 0) の WEST (400,110) への直線。注釈 [190, 94, 120, 32] の本体を横切る。
        // 注釈はこの辺の接続ノードではないので出口規則の許容はない
        RouteRequest f1 = new RouteRequest(new EdgeId("F1"), A_EAST, B_WEST);
        Polyline straight = route("100,110 400,110");

        RouteConstraints.Violations blocking = RouteConstraints.check(f1, straight,
                RouteConstraints.forbiddenAreas(List.of(A0, B0, annotation(true))));
        RouteConstraints.Violations passable = RouteConstraints.check(f1, straight,
                RouteConstraints.forbiddenAreas(List.of(A0, B0, annotation(false))));

        assertEquals(List.of("NOTE-001003"), blocking.crossedIds(), "true なら本体を横切るので侵入");
        assertTrue(blocking.directions().isEmpty());
        assertTrue(passable.isEmpty(), "false なら同じ経路が違反にならない: " + passable);
    }

    @Test
    void falseの図形でも帯に触れる経路は侵入にならないがtrueなら余白の帯だけでも侵入になる() {
        // y = 92 は注釈の本体 [190, 94, 120, 32] の外側で、余白 4 を含む禁止領域 [186, 90, 128, 40] の内側
        Polyline throughMargin = route("100,110 143,110 143,92 357,92 357,110 400,110");

        assertEquals(List.of("NOTE-001003"), RouteConstraints.check(new RouteRequest(new EdgeId("F1"), A_EAST, B_WEST),
                throughMargin, RouteConstraints.forbiddenAreas(List.of(A4, B4, annotation(true)))).crossedIds());
        assertTrue(RouteConstraints.check(new RouteRequest(new EdgeId("F1"), A_EAST, B_WEST),
                throughMargin, RouteConstraints.forbiddenAreas(List.of(A4, B4, annotation(false)))).isEmpty());
    }

    @Test
    void 接続ノードがfalseでも接続方向は検査し本体の通過と再侵入は検査しない() {
        // A・B を false にする。HUGGING は EAST を指定したのに NORTH へ出るので、通過可否にかかわらず両端で向き違反。
        // 余白 4 の帯の中を走るが、false なので A・B は侵入にならない
        Node aPassable = new Node(new NodeId("A"), A_BODY, 4, false);
        Node bPassable = new Node(new NodeId("B"), B_BODY, 4, false);
        List<RouteConstraints.ForbiddenArea> none = RouteConstraints.forbiddenAreas(List.of(aPassable, bPassable));

        assertTrue(none.isEmpty());
        RouteConstraints.Violations hugging = RouteConstraints.check(
                new RouteRequest(new EdgeId("F1"), A_EAST, B_WEST), route(HUGGING), none);
        assertEquals(List.of(SOURCE_NORTH, TARGET_SOUTH), hugging.directions(), "向きは false でも検査する");
        assertEquals(List.of(), hugging.crossedIds(), "本体・余白の通過は false では検査しない");
        // 本体の内部を通る逆走 (REVERSE) も、false なら侵入にならない。向き違反だけ
        RouteConstraints.Violations reverse = RouteConstraints.check(
                new RouteRequest(new EdgeId("F1"), A_EAST, B_WEST), route(REVERSE), none);
        assertEquals(List.of(), reverse.crossedIds());
        assertEquals(List.of(SOURCE_NORTH, TARGET_SOUTH), reverse.directions());
        // 経路が A・B の本体を抜ける直接接続 (出口規則が不要) は違反なし
        assertTrue(RouteConstraints.check(new RouteRequest(new EdgeId("F1"), A_EAST, B_WEST), route(LEGIT), none).isEmpty());
    }

    @Test
    void 接続ノードがfalseで第三者がtrueなら第三者の出口規則は適用されず侵入になる() {
        // A (false) から B (false) への辺が、true の注釈の禁止領域 [186, 90, 128, 40] の中で折れる。注釈はこの辺の
        // 接続ノードではないので出口規則の許容はなく、A・B が false でも注釈は侵入になる
        Polyline foldInside = route("100,110 250,110 250,100 300,100 300,110 400,110");
        RouteConstraints.Violations found = RouteConstraints.check(new RouteRequest(new EdgeId("F1"), A_EAST, B_WEST),
                foldInside, RouteConstraints.forbiddenAreas(List.of(
                        new Node(new NodeId("A"), A_BODY, 0, false), new Node(new NodeId("B"), B_BODY, 0, false),
                        annotation(true))));

        assertEquals(List.of("NOTE-001003"), found.crossedIds());
        assertTrue(found.directions().isEmpty());
    }

    @Test
    void 違反の一覧は不変で空ならisEmpty() {
        RouteConstraints.Violations none = RouteConstraints.Violations.NONE;

        assertTrue(none.isEmpty());
        assertFalse(none.noEffectiveSegment());
        assertEquals(List.of(), none.crossedIds());
        assertEquals(List.of(), none.directions());
        RouteConstraints.Violations found = new RouteConstraints.Violations(List.of("A"), List.of(SOURCE_NORTH), false);
        assertFalse(found.isEmpty());
        // 有効な区間がないことだけでも違反。isEmpty() と整合させる
        RouteConstraints.Violations noSegment = new RouteConstraints.Violations(List.of(), List.of(), true);
        assertFalse(noSegment.isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> found.crossedIds().add("B"));
        assertThrows(UnsupportedOperationException.class, () -> found.directions().clear());
        assertThrows(NullPointerException.class, () -> RouteConstraints.check(null, Polyline.of(
                new Point(0, 0), new Point(1, 1)), List.of()));
    }

    // ---- 07a 自己ループの折り返しと、有効な区間がない経路 (docs/plans/07a-route-constraints-fix.md §1、§2) ----
    // 始点・終点とも A の EAST ポート (100, 110)。余白 4 の禁止領域 [-4, 76, 108, 68] の右端は 104。
    // 表の X 座標の列はすべて Y = 110。期待値は計画の表から固定し、本番判定からは生成しない。
    // 実プロセスがこの形を返すことは前提にしない。

    @Test
    void 自己ループが禁止領域を抜ける前に折り返すとAの侵入になる() {
        // (100,110) → (102,110) → (100,110)。帯 (100 < x < 104) の中での折り返し
        RouteConstraints.Violations found = selfLoop(A4, "100,110 102,110 100,110");

        assertEquals(List.of("A"), found.crossedIds());
        assertEquals(List.of(), found.directions(), "出るのは EAST、入るのは WEST なので両端の向きは正しい");
        assertFalse(found.noEffectiveSegment());
        assertFalse(found.isEmpty());
    }

    @Test
    void 自己ループの折り返しに重複点を挟んでも同じくAの侵入になる() {
        // (100,110) → (102,110) → (102,110) → (100,110)
        RouteConstraints.Violations found = selfLoop(A4, "100,110 102,110 102,110 100,110");

        assertEquals(List.of("A"), found.crossedIds());
        assertEquals(List.of(), found.directions());
        assertFalse(found.noEffectiveSegment());
    }

    @Test
    void 自己ループが境界に達してから折り返すのは許容する() {
        // (100,110) → (104,110) → (100,110)。禁止領域の右端 104 に達している
        assertTrue(selfLoop(A4, "100,110 104,110 100,110").isEmpty());
    }

    @Test
    void 自己ループが同一直線上の中間点を挟んで境界に達するのは許容する() {
        // (100,110) → (102,110) → (104,110) → (102,110) → (100,110)
        assertTrue(selfLoop(A4, "100,110 102,110 104,110 102,110 100,110").isEmpty());
    }

    @Test
    void 自己ループが禁止領域の外で折り返すのは許容する() {
        // (100,110) → (110,110) → (100,110)
        assertTrue(selfLoop(A4, "100,110 110,110 100,110").isEmpty());
    }

    @Test
    void 余白0では本体の境界が禁止領域の境界なので帯への折り返しは起きない() {
        // 余白 0 の禁止領域は本体 [0, 80, 100, 60]。ポート (100, 110) は既に境界上で、(102, 110) は境界の外
        assertTrue(selfLoop(A0, "100,110 102,110 100,110").isEmpty());
        assertTrue(selfLoop(A0, "100,110 " + Math.nextUp(100.0) + ",110 100,110").isEmpty());
    }

    @Test
    void 四方向で境界上または境界の外で折り返す自己ループは許容する() {
        for (Side side : Side.values()) {
            Endpoint port = portOn(side);
            double boundary = boundaryOf(side);
            for (double along : new double[] {boundary, boundary + signOf(side) * 6}) {
                String label = side + " で " + along + " まで進んで折り返す";

                assertTrue(selfLoop(port, A4, foldAt(port, side, along)).isEmpty(), label);
            }
        }
    }

    @Test
    void 四方向で境界の手前で折り返す自己ループはAの侵入になる() {
        // 境界の 1 ULP 手前 (EAST では Math.nextDown(104.0)) も境界直前として扱う。両端の向きは正しいので侵入だけ
        for (Side side : Side.values()) {
            Endpoint port = portOn(side);
            double boundary = boundaryOf(side);
            double justBefore = signOf(side) > 0 ? Math.nextDown(boundary) : Math.nextUp(boundary);
            for (double along : new double[] {justBefore, boundary - signOf(side)}) {
                RouteConstraints.Violations found = selfLoop(port, A4, foldAt(port, side, along));
                String label = side + " で " + along + " まで進んで折り返す";

                assertEquals(List.of("A"), found.crossedIds(), label);
                assertEquals(List.of(), found.directions(), label);
                assertFalse(found.noEffectiveSegment(), label);
            }
        }
    }

    @Test
    void 同じノードの別ポートに戻る自己ループでも出口が境界に達しなければAを検出する() {
        // A の EAST (100,110) から出て A の SOUTH (50,140) に戻る。出口は帯の中 (x = 102) で折れて境界 (104) に達しない。
        // 入口 (50,150) → (50,140) は SOUTH に直進して境界 (144) を越えている
        Endpoint aSouth = new Endpoint(new NodeId("A"), new Point(50, 140), Side.SOUTH);
        RouteRequest loop = new RouteRequest(new EdgeId("loop"), A_EAST, aSouth);

        RouteConstraints.Violations found = RouteConstraints.check(loop,
                route("100,110 102,110 102,150 50,150 50,140"), RouteConstraints.forbiddenAreas(List.of(A4)));

        assertEquals(List.of("A"), found.crossedIds());
        assertEquals(List.of(), found.directions());
    }

    @Test
    void 有効な区間がない自己ループは違反になり架空の向きや侵入IDは作らない() {
        // 100 → 100、100 → 100 → 100。始点と終点は一致するので、端点の一致だけでは弾けない。
        // 余白 4 では接続点 (100, 110) は禁止領域 [-4, 76, 108, 68] の内部 (100 < 104) だが、侵入にはしない
        for (Node a : List.of(A4, A0)) {
            for (String points : List.of("100,110 100,110", "100,110 100,110 100,110")) {
                RouteConstraints.Violations found = selfLoop(a, points);

                assertTrue(found.noEffectiveSegment(), a + " " + points);
                assertEquals(List.of(), found.directions(), a + " " + points + " の向きは特定できないので作らない");
                assertEquals(List.of(), found.crossedIds(), a + " " + points + " の接続点は侵入にしない");
                assertFalse(found.isEmpty(), a + " " + points);
            }
        }
    }

    @Test
    void 有効な区間があれば重複点だけを違反にしない() {
        // 先頭・途中・末尾の重複点。余白 0 と 4 の両方で、有効な区間がある限り noEffectiveSegment にはしない
        List<List<Node>> cases = List.of(List.of(A4, B4), List.of(A0, B0));
        for (List<Node> shapes : cases) {
            for (String points : List.of("100,110 100,110 150,110", "100,110 150,110 400,110 400,110",
                    "100,110 100,110 102,110 102,110 104,110 150,110")) {
                RouteConstraints.Violations found = RouteConstraints.check(
                        new RouteRequest(new EdgeId("F1"), A_EAST, B_WEST), route(points),
                        RouteConstraints.forbiddenAreas(shapes));

                assertTrue(found.isEmpty(), shapes.get(0) + " " + points + " → " + found);
            }
        }
    }

    @Test
    void 微小な正の長さの区間は有効な区間として扱う() {
        // 長さ 0 は両端の座標の一致だけで判定し、許容値で切り捨てない。表現できる最小の正の長さ (100 の 1 ULP、
        // 約 1.4e-14 px) で逆行する区間も長さ 0 として読み飛ばさず、接続方向の違反にする
        RouteConstraints.Violations found = selfLoop(A4, "100,110 " + Math.nextDown(100.0) + ",110");

        assertFalse(found.noEffectiveSegment());
        assertEquals(List.of(SOURCE_WEST), found.directions());
    }

    /** 始点・終点とも A の EAST (100, 110) の自己ループを、図形 {@code a} だけで検証した結果。 */
    private static RouteConstraints.Violations selfLoop(Node a, String points) {
        return selfLoop(A_EAST, a, points);
    }

    /** 始点・終点とも {@code port} に戻る自己ループを、図形 {@code a} だけで検証した結果。 */
    private static RouteConstraints.Violations selfLoop(Endpoint port, Node a, String points) {
        return RouteConstraints.check(new RouteRequest(new EdgeId("loop"), port, port), route(points),
                RouteConstraints.forbiddenAreas(List.of(a)));
    }

    /** A の本体 [0, 80, 100, 60] の {@code side} 側の辺の中央にある接続点。 */
    private static Endpoint portOn(Side side) {
        return switch (side) {
            case NORTH -> new Endpoint(new NodeId("A"), new Point(50, 80), Side.NORTH);
            case EAST -> A_EAST;
            case SOUTH -> new Endpoint(new NodeId("A"), new Point(50, 140), Side.SOUTH);
            case WEST -> new Endpoint(new NodeId("A"), new Point(0, 110), Side.WEST);
        };
    }

    /** 余白 4 の A の禁止領域 [-4, 76, 108, 68] の {@code side} 側の境界の座標 (外向きの軸)。 */
    private static double boundaryOf(Side side) {
        return switch (side) {
            case NORTH -> 76;
            case EAST -> 104;
            case SOUTH -> 144;
            case WEST -> -4;
        };
    }

    /** {@code side} の外向きに進むときの座標の符号。EAST・SOUTH は正、WEST・NORTH は負。 */
    private static int signOf(Side side) {
        return switch (side) {
            case NORTH, WEST -> -1;
            case EAST, SOUTH -> 1;
        };
    }

    /** {@code port} から {@code side} の外向きに、外向きの軸の座標が {@code along} になるまで進み、戻る点列。 */
    private static String foldAt(Endpoint port, Side side, double along) {
        Point p = port.position();
        boolean vertical = side == Side.NORTH || side == Side.SOUTH;
        String q = vertical ? p.x() + "," + along : along + "," + p.y();
        return p.x() + "," + p.y() + " " + q + " " + p.x() + "," + p.y();
    }

    // ---- helpers ----

    private static Polyline route(String points) {
        String[] tokens = points.split("\\s+");
        Point[] parsed = new Point[tokens.length];
        for (int i = 0; i < tokens.length; i++) {
            String[] xy = tokens[i].split(",");
            parsed[i] = new Point(Double.parseDouble(xy[0]), Double.parseDouble(xy[1]));
        }
        return Polyline.of(parsed);
    }

    private static void assertViolations(List<Node> shapes, String points, List<String> crossedIds,
            List<RouteConstraints.DirectionViolation> directions) {
        RouteRequest edge = new RouteRequest(new EdgeId("F1"), A_EAST, B_WEST);
        RouteConstraints.Violations found = RouteConstraints.check(edge, route(points),
                RouteConstraints.forbiddenAreas(shapes));

        assertEquals(crossedIds, found.crossedIds(), points + " の侵入図形");
        assertEquals(directions, found.directions(), points + " の向き違反");
        assertEquals(crossedIds.isEmpty() && directions.isEmpty(), found.isEmpty());
    }
}
