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
 */
class RouteConstraintsTest {

    private static final Rect A_BODY = new Rect(0, 80, 100, 60);
    private static final Rect B_BODY = new Rect(400, 80, 100, 60);
    /** 余白 4 の A・B。 */
    private static final Node A4 = new Node(new NodeId("A"), A_BODY, 4);
    private static final Node B4 = new Node(new NodeId("B"), B_BODY, 4);
    /** 余白 0 の A・B。 */
    private static final Node A0 = new Node(new NodeId("A"), A_BODY, 0);
    private static final Node B0 = new Node(new NodeId("B"), B_BODY, 0);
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
        assertViolations(List.of(A4, B4, RoutingFixtures.LABEL), LEGIT, List.of(), List.of());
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
    void 接続元と接続先が同じノードなら両端の許容を合わせて使い途中の再侵入は検出する() {
        // A の EAST (100,110) から出て A の WEST (0,110) に戻る自己ループ
        Endpoint aWest = new Endpoint(new NodeId("A"), new Point(0, 110), Side.WEST);
        RouteRequest loop = new RouteRequest(new EdgeId("loop"), A_EAST, aWest);
        List<RouteConstraints.ForbiddenArea> areas = RouteConstraints.forbiddenAreas(List.of(A4));

        // 出口 (100→120) と入口 (-20→0) は帯を直進する。上の水平線は禁止領域の上端 (y = 76) より上
        assertTrue(RouteConstraints.check(loop, route("100,110 120,110 120,70 -20,70 -20,110 0,110"), areas)
                .isEmpty());
        // 帯の中 (100 < x < 104、76 < y < 144) で折れ返す区間がある
        RouteConstraints.Violations reentry = RouteConstraints.check(loop,
                route("100,110 120,110 120,100 102,100 -20,100 -20,110 0,110"), areas);
        assertEquals(List.of("A"), reentry.crossedIds());
        assertTrue(reentry.directions().isEmpty(), "両端の向きは正しい");
    }

    @Test
    void 余白が重なった対向ポートの直接接続は両端の出口規則を独立に評価して許容する() {
        // B を [102, 80, 100, 60] に置く。A の禁止領域の右端 104 と B の禁止領域の左端 98 が 6px 重なる
        Node bNear = new Node(new NodeId("B"), new Rect(102, 80, 100, 60), 4);
        RouteRequest edge = new RouteRequest(new EdgeId("F1"), A_EAST,
                new Endpoint(new NodeId("B"), new Point(102, 110), Side.WEST));

        RouteConstraints.Violations found = RouteConstraints.check(edge, route("100,110 102,110"),
                RouteConstraints.forbiddenAreas(List.of(A4, bNear)));

        assertTrue(found.isEmpty(), found.toString());
    }

    // ---- 第三者の辺 (A-09) ----

    @Test
    void 第三者の辺が帯を横切るとその図形を検出する() {
        // D [82, 0, 40, 40] の SOUTH (102, 40) から E [82, 180, 40, 40] の NORTH (102, 180) への直線。
        // x = 102 は A の右の帯 (100 < x < 104) を縦断する
        Node d = new Node(new NodeId("D"), new Rect(82, 0, 40, 40), 0);
        Node e = new Node(new NodeId("E"), new Rect(82, 180, 40, 40), 0);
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
    void 禁止領域は図形の入力順で各図形について一度だけ作る() {
        List<RouteConstraints.ForbiddenArea> areas = RouteConstraints.forbiddenAreas(
                List.of(A4, RoutingFixtures.LABEL, B4));

        assertEquals(List.of("A", "GTW-001002.label", "B"),
                areas.stream().map(RouteConstraints.ForbiddenArea::diagnosticId).toList());
        assertEquals(new Rect(-4, 76, 108, 68), areas.get(0).forbidden());
        assertEquals(RoutingFixtures.LABEL_BOUNDS, areas.get(1).forbidden());
        assertEquals(new Rect(396, 76, 108, 68), areas.get(2).forbidden());
        assertEquals(A4, areas.get(0).shape());
        assertThrows(UnsupportedOperationException.class, () -> areas.clear());
        assertThrows(NullPointerException.class,
                () -> new RouteConstraints.ForbiddenArea(null, new Rect(0, 0, 1, 1)));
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

    // ---- 07a 有効な区間がない経路 (docs/plans/07a-route-constraints-fix.md §1、§2 の 07a-1) ----
    // 始点・終点とも A の EAST ポート (100, 110)。余白 4 の禁止領域 [-4, 76, 108, 68] の右端は 104。
    // 期待値は計画の表から固定し、本番判定からは生成しない。

    /** 始点・終点とも A の EAST (100, 110) に戻る自己ループ。 */
    private static final RouteRequest SELF_LOOP = new RouteRequest(new EdgeId("loop"), A_EAST, A_EAST);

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
        List<List<? extends RoutingShape>> cases = List.of(
                List.<RoutingShape>of(A4, B4), List.<RoutingShape>of(A0, B0));
        for (List<? extends RoutingShape> shapes : cases) {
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
        return RouteConstraints.check(SELF_LOOP, route(points), RouteConstraints.forbiddenAreas(List.of(a)));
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

    private static void assertViolations(List<RoutingShape> shapes, String points, List<String> crossedIds,
            List<RouteConstraints.DirectionViolation> directions) {
        RouteRequest edge = new RouteRequest(new EdgeId("F1"), A_EAST, B_WEST);
        RouteConstraints.Violations found = RouteConstraints.check(edge, route(points),
                RouteConstraints.forbiddenAreas(shapes));

        assertEquals(crossedIds, found.crossedIds(), points + " の侵入図形");
        assertEquals(directions, found.directions(), points + " の向き違反");
        assertEquals(crossedIds.isEmpty() && directions.isEmpty(), found.isEmpty());
    }
}
