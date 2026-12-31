package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.SelfOverlapAnalyzer.Finding;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.SelfOverlapAnalyzer.Kind;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.SelfOverlapAnalyzer.Report;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 自己重複の分類を手書きの点列で試す (計画 09a-6)。プロセスを起動しない。
 * 正の長さの重複 (隣接する逆走、離れた区間の重複) と、点接触・直交する自己交差・再訪・順方向の分割・重複頂点を分ける。
 */
class SelfOverlapAnalyzerTest {

    private static Point p(double x, double y) {
        return new Point(x, y);
    }

    private static Polyline route(double... xy) {
        Point[] points = new Point[xy.length / 2];
        for (int i = 0; i < points.length; i++) {
            points[i] = p(xy[2 * i], xy[2 * i + 1]);
        }
        return Polyline.of(points);
    }

    /** 所見を「種類 区間-区間 長さ」に並べる (位置は別に確かめる)。 */
    private static List<String> findings(Report report) {
        return report.findings().stream()
                .map(f -> f.kind() + " " + f.segmentA() + "-" + f.segmentB() + " len=" + f.length()).toList();
    }

    @Test
    void 重ならない経路は所見なし() {
        // 直線上に頂点がある (VIA の点を頂点として保持した形)。順方向の分割で、重複ではない
        Report straight = SelfOverlapAnalyzer.analyze(route(100, 110, 250, 110, 400, 110));
        assertEquals(List.of("FORWARD_SPLIT 0-1 len=0.0"), findings(straight));
        assertTrue(straight.clean());
        assertEquals(0, straight.bends());

        Report detour = SelfOverlapAnalyzer.analyze(route(100, 110, 175, 110, 175, 130, 250, 130, 325, 130, 325, 110, 400, 110));
        assertEquals(List.of("FORWARD_SPLIT 2-3 len=0.0"), findings(detour), "迂回は自分自身と重ならない (頂点 (250,130) は分割)");
        assertTrue(detour.clean());
        assertEquals(4, detour.bends());
    }

    @Test
    void 隣接する区間の逆走は折り返し位置と共通区間の長さを出す() {
        // 10 まで行って 3 まで戻る。共通区間 [3, 10] の長さ 7
        Report report = SelfOverlapAnalyzer.analyze(route(0, 0, 10, 0, 3, 0));

        assertEquals(List.of("REVERSAL 0-1 len=7.0"), findings(report));
        Finding reversal = report.findings().get(0);
        assertTrue(reversal.position().contains("折り返し Point[x=10.0, y=0.0]"), reversal.position());
        assertTrue(reversal.position().contains("y=0.0 x∈[3.0, 10.0]"), reversal.position());
        assertEquals(1, report.overlaps());
        assertEquals(7, report.overlappedLength(), 0);
        assertEquals(1, report.bends(), "方向転換も折れに数える");
    }

    @Test
    void 始点まで戻る逆走は完全な重複になる() {
        // (0,0) → (10,0) → (0,0) → (0,5)。折り返して全長が重なり、次の区間の始点が最初の区間の始点に触れ、(0,0) を再訪する
        Report report = SelfOverlapAnalyzer.analyze(route(0, 0, 10, 0, 0, 0, 0, 5));

        assertEquals(List.of("REVERSAL 0-1 len=10.0", "POINT_CONTACT 0-2 len=0.0", "REVISIT 1--1 len=0.0"), findings(report));
        assertEquals(10, report.overlappedLength(), 0);
        assertEquals(1, report.count(Kind.REVISIT));
    }

    @Test
    void 離れた区間の同方向と逆方向の重複を区間番号と範囲で出す() {
        // (0,0) → (10,0) → (10,1) → (0,1) → (0,0) → (6,0)。最後の区間は最初の区間と同方向に [0, 6] だけ重なる
        Report same = SelfOverlapAnalyzer.analyze(route(0, 0, 10, 0, 10, 1, 0, 1, 0, 0, 6, 0));
        assertEquals(List.of("POINT_CONTACT 0-3 len=0.0", "OVERLAP_SAME 0-4 len=6.0", "REVISIT 3--1 len=0.0"), findings(same));
        assertTrue(same.findings().get(1).position().startsWith("同方向 y=0.0 x∈[0.0, 6.0]"), same.findings().get(1).position());
        assertTrue(same.findings().get(1).position().contains("完全"), "後の区間 (長さ 6) はすべて前の区間に含まれる");

        // どちらも完全には覆われない部分重複。(0,0) → (10,0) → (10,5) → (7,5) → (7,0) → (15,0)。最後の区間は [7, 10] だけ重なる
        Report partial = SelfOverlapAnalyzer.analyze(route(0, 0, 10, 0, 10, 5, 7, 5, 7, 0, 15, 0));
        assertEquals(List.of("CROSSING 0-3 len=0.0", "OVERLAP_SAME 0-4 len=3.0", "CROSSING 1-4 len=0.0"), findings(partial),
                "(7,0): 区間 3 の終点。(10,0): 最後の区間が区間 1 の始点を横切る");
        assertTrue(partial.findings().get(1).position().startsWith("同方向 y=0.0 x∈[7.0, 10.0]"), partial.findings().get(1).position());
        assertFalse(partial.findings().get(1).position().contains("完全"), "部分重複");

        // (0,0) → (10,0) → (10,1) → (5,1) → (5,0) → (0,0)。最後の区間は最初の区間と逆方向に [0, 5] だけ重なる
        Report opposite = SelfOverlapAnalyzer.analyze(route(0, 0, 10, 0, 10, 1, 5, 1, 5, 0, 0, 0));
        assertEquals(List.of("CROSSING 0-3 len=0.0", "OVERLAP_OPPOSITE 0-4 len=5.0", "REVISIT 4--1 len=0.0"), findings(opposite));
        assertTrue(opposite.findings().get(1).position().startsWith("逆方向 y=0.0 x∈[0.0, 5.0]"), opposite.findings().get(1).position());

        // 完全な重複。(0,0) → (10,0) → (10,1) → (0,1) → (0,0) → (10,0) → (10,2)。区間 5 は区間 0 と全長が重なる
        Report full = SelfOverlapAnalyzer.analyze(route(0, 0, 10, 0, 10, 1, 0, 1, 0, 0, 10, 0, 10, 2));
        Finding overlap = full.findings().stream().filter(f -> f.kind() == Kind.OVERLAP_SAME && f.segmentA() == 0).findFirst()
                .orElseThrow();
        assertEquals(10, overlap.length(), 0);
        assertTrue(overlap.position().endsWith("(完全)"), overlap.position());
    }

    @Test
    void 点接触と直交する自己交差と再訪は正の長さの重複に数えない() {
        // (0,0) → (10,0) → (10,10) → (0,10) → (0,0)。最後の区間は最初の区間の始点に触れるだけ
        Report contact = SelfOverlapAnalyzer.analyze(route(0, 0, 10, 0, 10, 10, 0, 10, 0, 0));
        assertEquals(List.of("POINT_CONTACT 0-3 len=0.0", "REVISIT 3--1 len=0.0"), findings(contact));
        assertEquals(0, contact.overlaps(), "正の長さの重複ではない");
        assertEquals(1, contact.count(Kind.POINT_CONTACT));
        assertEquals(1, contact.count(Kind.REVISIT));
        assertTrue(contact.clean());

        // (0,0) → (10,0) → (10,10) → (5,10) → (5,-5)。最後の区間は最初の区間の内部を横切る
        Report crossing = SelfOverlapAnalyzer.analyze(route(0, 0, 10, 0, 10, 10, 5, 10, 5, -5));
        assertEquals(List.of("CROSSING 0-3 len=0.0"), findings(crossing));
        assertEquals("Point[x=5.0, y=0.0]", crossing.findings().get(0).position());
        assertTrue(crossing.clean());
        // 同一直線上で 1 点だけ触れる離れた区間は、下の V09 の往復 (区間 0 と 2、区間 0 と 3) で確かめる
    }

    @Test
    void 同一直線の順方向への分割と重複頂点は重複に数えない() {
        Report split = SelfOverlapAnalyzer.analyze(route(0, 0, 5, 0, 10, 0));
        assertEquals(List.of("FORWARD_SPLIT 0-1 len=0.0"), findings(split));
        assertEquals("Point[x=5.0, y=0.0]", split.findings().get(0).position());
        assertTrue(split.clean());
        assertEquals(0, split.bends(), "無駄な頂点は折れではない");

        Report duplicate = SelfOverlapAnalyzer.analyze(route(0, 0, 5, 0, 5, 0, 10, 0));
        assertEquals(List.of("FORWARD_SPLIT 0-2 len=0.0", "DUPLICATE_VERTEX 1--1 len=0.0"), findings(duplicate),
                "長さ 0 の区間は透過し、両側の区間を隣接として扱う");
        assertTrue(duplicate.clean());

        // 折れ点での重複頂点。(0,0) → (5,0) → (5,0) → (5,10)
        Report bendDuplicate = SelfOverlapAnalyzer.analyze(route(0, 0, 5, 0, 5, 0, 5, 10));
        assertEquals(List.of("DUPLICATE_VERTEX 1--1 len=0.0"), findings(bendDuplicate));
        assertEquals(1, bendDuplicate.bends(), "長さ 0 の区間を挟んだ折れは 1 回");
    }

    @Test
    void V03の逆順の経路は折り返しと同方向の重複と交差を持つ() {
        // 09 の実測。(100,110) → (168,110) → (168,60) → (350,60) → (150,60) → (332,60) → (332,110) → (400,110)
        Report report = SelfOverlapAnalyzer.analyze(route(100, 110, 168, 110, 168, 60, 350, 60, 150, 60, 332, 60, 332, 110, 400, 110));

        assertEquals(List.of(
                "CROSSING 1-3 len=0.0",          // (168,60): 区間 1 の終点、区間 3 の内部
                "CROSSING 1-4 len=0.0",          // (168,60): 区間 4 の内部
                "REVERSAL 2-3 len=182.0",        // 折り返し (350,60)、共通 y=60 [168, 350]
                "OVERLAP_SAME 2-4 len=164.0",    // 同方向 y=60 [168, 332]
                "CROSSING 2-5 len=0.0",          // (332,60): 区間 2 の内部、区間 5 の始点
                "REVERSAL 3-4 len=182.0",        // 折り返し (150,60)、共通 y=60 [150, 332]
                "CROSSING 3-5 len=0.0"),         // (332,60): 区間 3 の内部
                findings(report));
        assertEquals(3, report.overlaps());
        assertEquals(182 + 164 + 182, report.overlappedLength(), 0);
        assertEquals(4, report.count(Kind.CROSSING));
        assertEquals(0, report.count(Kind.REVISIT));
        assertEquals(6, report.bends());
    }

    @Test
    void V04の入力だけからの方向は折り返しが2つある() {
        // 09 の実測 (W>W, E>E)。(100,110) → (200,110) → (200,60) → (300,60) → (250,60) → (250,160) → (200,160)
        // → (300,160) → (300,110) → (400,110)。09 は「自己重複 2」と数えた
        Report heuristic = SelfOverlapAnalyzer.analyze(route(100, 110, 200, 110, 200, 60, 300, 60, 250, 60, 250, 160,
                200, 160, 300, 160, 300, 110, 400, 110));
        assertEquals(List.of(
                "REVERSAL 2-3 len=50.0",    // (300,60) で折り返す
                "CROSSING 2-4 len=0.0",     // (250,60): 区間 4 の始点が区間 2 の内部にある
                "CROSSING 4-6 len=0.0",     // (250,160): 区間 4 の終点が区間 6 の内部にある
                "REVERSAL 5-6 len=50.0"),   // (200,160) で折り返す
                findings(heuristic));
        assertEquals(2, heuristic.overlaps(), "09 の countSelfOverlaps と同じ 2");
        assertEquals(100, heuristic.overlappedLength(), 0);
        assertEquals(2, heuristic.count(Kind.CROSSING), "09 は数えていなかった直交する交差");
        assertEquals(8, heuristic.bends());
    }

    @Test
    void V04の手動の方向は折り返しがないが自分自身を3回横切る() {
        // 09 の実測 (E>W, W>E)。(100,110) → (300.5,110) → (300.5,60) → (300,60) → (199.5,60) → (199.5,160) → (200,160)
        // → (300,160) → (300,110) → (400,110)。09 は「最初の区間が最後の区間と 0.5 だけ重なる、自己重複 1」
        Report manual = SelfOverlapAnalyzer.analyze(route(100, 110, 300.5, 110, 300.5, 60, 300, 60, 199.5, 60, 199.5, 160,
                200, 160, 300, 160, 300, 110, 400, 110));
        assertEquals(List.of(
                "CROSSING 0-4 len=0.0",       // (199.5,110): 区間 4 が最初の区間を横切る
                "CROSSING 0-7 len=0.0",       // (300,110): 区間 7 の終点
                "OVERLAP_SAME 0-8 len=0.5",   // 同方向 y=110 [300, 300.5]
                "CROSSING 1-8 len=0.0",       // (300.5,110): 区間 1 の始点が最後の区間の内部
                "FORWARD_SPLIT 2-3 len=0.0",  // (300,60) で同じ向きに分割
                "FORWARD_SPLIT 5-6 len=0.0"), // (200,160)
                findings(manual));
        assertEquals(1, manual.overlaps());
        assertEquals(0.5, manual.overlappedLength(), 0);
        assertEquals(3, manual.count(Kind.CROSSING));
        assertEquals(2, manual.count(Kind.FORWARD_SPLIT));
    }

    @Test
    void V09の往復の経路は再訪と点接触と交差を持つ() {
        // 09 の実測。(100,110) → (250,110) → (300,110) → (250,110) → (275,110) → (275,109) → (350,109) → (350,110) → (400,110)
        Report report = SelfOverlapAnalyzer.analyze(route(100, 110, 250, 110, 300, 110, 250, 110, 275, 110, 275, 109,
                350, 109, 350, 110, 400, 110));

        assertEquals(List.of(
                "FORWARD_SPLIT 0-1 len=0.0",  // (250,110) で同じ向きに分割
                "POINT_CONTACT 0-2 len=0.0",  // (250,110): 区間 0 の終点と区間 2 の終点
                "POINT_CONTACT 0-3 len=0.0",  // (250,110): 区間 0 の終点と区間 3 の始点
                "REVERSAL 1-2 len=50.0",      // (300,110) で折り返す
                "OVERLAP_SAME 1-3 len=25.0",  // 同方向 [250, 275]
                "CROSSING 1-4 len=0.0",       // (275,110): 区間 4 の始点
                "REVERSAL 2-3 len=25.0",      // (250,110) で折り返す
                "CROSSING 2-4 len=0.0",       // (275,110): 区間 4 の始点が区間 2 の内部
                "REVISIT 2--1 len=0.0"),      // (250,110) をもう一度訪れる
                findings(report));
        assertEquals(3, report.overlaps());
        assertEquals(100, report.overlappedLength(), 0);
        assertEquals(1, report.count(Kind.REVISIT));
        assertEquals(2, report.count(Kind.POINT_CONTACT));
        assertEquals(2, report.count(Kind.CROSSING));
    }

    // ---- 09b-1 微小な斜線の自己重複 ----

    /** B01 (計画 09b §2)。Y が 1e-7 だけ違う往復は、直交許容値 (1e-6) の内側だが斜線である。 */
    @Test
    void B01_微小な斜線の往復は逆走として長さを実線上で返す() {
        Polyline route = route(0, 0, 10, 0.0000001, 0, 0);
        assertTrue(route.isOrthogonal(), "前提: 直交許容値 (1e-6) の内側");
        double expectedLength = Math.hypot(10, 1e-7);

        Report report = SelfOverlapAnalyzer.analyze(route);

        // 09a の実測 (修正前): REVISIT 1 件だけ。Y が等しくない区間をすべて垂直線として扱い、X が違うと何も見つからなかった
        assertEquals(List.of("REVERSAL 0-1 len=" + expectedLength, "REVISIT 1--1 len=0.0"), findings(report));
        Finding reversal = report.findings().get(0);
        assertTrue(reversal.position().contains("折り返し Point[x=10.0, y=1.0E-7]"), reversal.position());
        assertEquals(expectedLength, reversal.length(), 0, "重複長は hypot(10, 1e-7)。線分そのものの長さ");
        assertEquals(1, report.overlaps());
        assertEquals(expectedLength, report.overlappedLength(), 0);
        assertFalse(report.clean());
        assertEquals(1, report.count(Kind.REVISIT), "再訪は別に記録");
        assertEquals(1, report.bends(), "方向転換も折れに数える");
        assertEquals(List.of(p(0, 0), p(10, 1e-7), p(0, 0)), route.points(), "入力点列は不変");
    }

    /** B02 (計画 09b §2)。垂直線と、X が 1e-7 だけ違う斜線は共通端点 (0,10) だけで接する。 */
    @Test
    void B02_隣接する垂直線と微小な斜線は共通端点だけで接すると扱う() {
        Polyline route = route(0, 0, 0, 10, 0.0000001, 0);
        assertTrue(route.isOrthogonal(), "前提: 直交許容値 (1e-6) の内側");

        Report report = SelfOverlapAnalyzer.analyze(route);

        // 09a の実測 (修正前): REVERSAL 0-1 len=10.0。両方を垂直線とみなし、同じ X (= 0) の区間 [0, 10] が重なるとした
        assertEquals(List.of(), findings(report), "正の長さの重複はない。隣接する区間は通常の折れ");
        assertEquals(0, report.overlaps());
        assertTrue(report.clean());
        assertEquals(1, report.bends());
        assertEquals(List.of(p(0, 0), p(0, 10), p(1e-7, 0)), route.points(), "入力点列は不変");
    }

    /** B01 の X/Y 入替え、進行方向の反転、負座標。 */
    @Test
    void B01の入替え_反転_負座標も同じ判定になる() {
        double len = Math.hypot(10, 1e-7);
        // X/Y 入替え (縦方向の微小な斜線)
        Report swapped = SelfOverlapAnalyzer.analyze(route(0, 0, 0.0000001, 10, 0, 0));
        assertEquals(List.of("REVERSAL 0-1 len=" + len, "REVISIT 1--1 len=0.0"), findings(swapped));
        assertEquals(len, reportAt(swapped, 0).length(), 0);
        assertTrue(reportAt(swapped, 0).position().contains("折り返し Point[x=1.0E-7, y=10.0]"));

        // 進行方向の反転 (折り返し点が先)
        Report reversed = SelfOverlapAnalyzer.analyze(route(10, 1e-7, 0, 0, 10, 1e-7));
        assertEquals(List.of("REVERSAL 0-1 len=" + len, "REVISIT 1--1 len=0.0"), findings(reversed));
        assertTrue(reportAt(reversed, 0).position().contains("折り返し Point[x=0.0, y=0.0]"));

        // 負座標
        Report negative = SelfOverlapAnalyzer.analyze(route(-10, -1e-7, 0, 0, -10, -1e-7));
        assertEquals(List.of("REVERSAL 0-1 len=" + len, "REVISIT 1--1 len=0.0"), findings(negative));
        assertEquals(len, negative.overlappedLength(), 0);
    }

    /** B02 の X/Y 入替え、進行方向の反転、負座標。いずれも共通端点だけで接する。 */
    @Test
    void B02の入替え_反転_負座標も正の長さの重複はない() {
        assertEquals(List.of(), findings(SelfOverlapAnalyzer.analyze(route(0, 0, 10, 0, 0, 0.0000001))), "X/Y 入替え");
        assertEquals(List.of(), findings(SelfOverlapAnalyzer.analyze(route(0.0000001, 0, 0, 10, 0, 0))), "進行方向の反転");
        assertEquals(List.of(), findings(SelfOverlapAnalyzer.analyze(route(-5, -5, -5, 5, -5.0000001, -5))), "負座標");
    }

    /** 斜めの部分重複。共線なら重なりの両端を頂点から取り、線分上の長さを返す。 */
    @Test
    void 斜めの部分重複は重なりの両端と線分上の長さを返す() {
        // 2 の冪で厳密に共線な点 (2^-20 ≈ 9.5e-7 < 直交許容値 1e-6)
        double t = Math.pow(2, -20);
        // 行き過ぎて戻る隣接区間。(0,0) → (8,t) → (4,t/2) → (4,10)。共通 x∈[4, 8]
        Polyline back = route(0, 0, 8, t, 4, t / 2, 4, 10);
        assertTrue(back.isOrthogonal(), "前提: 直交許容値の内側");
        Report backtrack = SelfOverlapAnalyzer.analyze(back);
        assertEquals(List.of("REVERSAL 0-1 len=" + Math.hypot(4, t / 2), "CROSSING 0-2 len=0.0"), findings(backtrack),
                "(4,t/2) は区間 0 の内部で、区間 2 の始点");
        assertEquals(Math.hypot(4, t / 2), backtrack.overlappedLength(), 0, "重なりの両端 (4,t/2) と (8,t) の距離");
        assertTrue(reportAt(backtrack, 0).position().contains("共通 Point[x=4.0, y=" + t / 2 + "] → Point[x=8.0, y=" + t + "]"));

        // 離れた区間の斜めの重複 (同方向、後の区間がすべて前の区間に含まれる)。
        // (0,0) → (8,t) → (8,10) → (2,10) → (2,t/4) → (5,5t/8)。最後の区間は区間 0 と同じ直線上にあり、x∈[2, 5] が重なる
        Polyline contained = route(0, 0, 8, t, 8, 10, 2, 10, 2, t / 4, 5, 5 * t / 8);
        Report full = SelfOverlapAnalyzer.analyze(contained);
        assertEquals(List.of("CROSSING 0-3 len=0.0", "OVERLAP_SAME 0-4 len=" + Math.hypot(3, 3 * t / 8)), findings(full),
                "(2,t/4) は区間 3 の終点で、区間 0 の内部");
        assertTrue(reportAt(full, 1).position().endsWith("(完全)"), "後の区間 (x∈[2,5]) はすべて区間 0 に含まれる");
        assertEquals(1, full.count(Kind.CROSSING), "点で触れる組は別集計");

        // 両方とも部分重複。(0,0) → (8,t) → (8,10) → (-2,10) → (-2,-t/4) → (5,5t/8)。共通 x∈[0, 5]
        Polyline partialRoute = route(0, 0, 8, t, 8, 10, -2, 10, -2, -t / 4, 5, 5 * t / 8);
        Report partial = SelfOverlapAnalyzer.analyze(partialRoute);
        assertEquals(List.of("OVERLAP_SAME 0-4 len=" + Math.hypot(5, 5 * t / 8)), findings(partial));
        assertFalse(reportAt(partial, 0).position().contains("完全"), "部分重複");
        assertTrue(reportAt(partial, 0).position().startsWith("同方向 Point[x=0.0, y=0.0] → Point[x=5.0, y=" + 5 * t / 8 + "]"),
                reportAt(partial, 0).position());
        assertEquals(1, partial.overlaps());
        assertEquals(Math.hypot(5, 5 * t / 8), partial.overlappedLength(), 0);
        assertEquals(4, partial.bends());
    }

    /** 平行で離れた斜線、端点だけの接触。正の長さの重複に数えない。 */
    @Test
    void 平行で離れた斜線と端点だけの接触は重複に数えない() {
        double t = Math.pow(2, -20);
        // 傾きが同じで 1 だけ離れた斜線。交わらない
        Report parallel = SelfOverlapAnalyzer.analyze(route(0, 0, 8, t, 8, 1, 0, 1, 8, 1 + t));
        assertEquals(List.of(), findings(parallel));
        assertTrue(parallel.clean());

        // 最後の区間の終点が最初の区間の始点 (0,0) に触れるだけ。
        // 09a の実測 (修正前): 2 本とも垂直線 (X = 0) とみなし、OVERLAP_OPPOSITE 0-3 len=9.5367431640625E-7
        Report touch = SelfOverlapAnalyzer.analyze(route(0, 0, 8, t, 8, 10, 0, 10, 0, 0));
        assertEquals(List.of("POINT_CONTACT 0-3 len=0.0", "REVISIT 3--1 len=0.0"), findings(touch));
        assertEquals("Point[x=0.0, y=0.0]", reportAt(touch, 0).position());
        assertTrue(touch.clean());
        assertEquals(0, touch.overlappedLength(), 0);
    }

    /** 交わる斜線は自己交差として分類し、正の長さの重複に数えない。 */
    @Test
    void 交わる斜線は自己交差として分類し重複に数えない() {
        // (0,0) → (8,2^-20) と (0,1e-6) → (8,0) は互い違いに交わる。2 本とも直交許容値の内側
        double t = Math.pow(2, -20);
        Polyline route = route(0, 0, 8, t, 8, 1e-6, 0, 1e-6, 8, 0);
        assertTrue(route.isOrthogonal(), "前提: 直交許容値の内側");
        // 09a の実測 (修正前): 2 本とも垂直線 (X = 0) とみなし、Y の重なり [0, 2^-20] を OVERLAP_OPPOSITE 0-3 len=9.5367431640625E-7 に数えた
        Report report = SelfOverlapAnalyzer.analyze(route);
        assertEquals(List.of("CROSSING 0-3 len=0.0"), findings(report));
        assertEquals(1, report.count(Kind.CROSSING));
        assertTrue(report.clean(), "交差は正の長さの重複ではない");
    }

    /** 途中の重複頂点 (長さ 0 の区間) を挟んだ微小な斜線の往復も逆走になる。 */
    @Test
    void 途中の重複頂点を挟む微小な斜線の往復も逆走になる() {
        double t = Math.pow(2, -20);
        Polyline route = route(0, 0, 8, t, 8, t, 0, 0);

        Report report = SelfOverlapAnalyzer.analyze(route);

        assertEquals(List.of("REVERSAL 0-2 len=" + Math.hypot(8, t), "DUPLICATE_VERTEX 1--1 len=0.0", "REVISIT 2--1 len=0.0"),
                findings(report), "長さ 0 の区間は透過し、両側の区間を隣接として扱う");
        assertEquals(Math.hypot(8, t), report.overlappedLength(), 0);
        assertEquals(List.of(p(0, 0), p(8, t), p(8, t), p(0, 0)), route.points(), "入力点列は不変");
    }

    /**
     * 許容値なしの意味。10 進の見た目で共線に見える点でも、double として厳密に共線でなければ共線にしない。
     * 直交性の許容値 (1e-6) を重複判定の距離許容値に流用しない。
     */
    @Test
    void 十進で共線に見える点もdoubleとして厳密に共線でなければ重複に数えない() {
        // 2 の冪なら 3 点は厳密に共線
        assertEquals(0, SelfOverlapAnalyzer.orientationSign(p(0, 0), p(8, Math.pow(2, -20)), p(4, Math.pow(2, -21))));
        // (4,4e-8) は 0.4 × 1e-7 と厳密には等しくない double。正確な外積の符号は 0 でない (実測 1)。
        // double の外積 (10)(4e-8) − (1e-7)(4) は丸めで 0.0 になるので、double の計算では共線と誤る (実測)
        assertEquals(1, SelfOverlapAnalyzer.orientationSign(p(0, 0), p(10, 1e-7), p(4, 4e-8)));
        assertEquals(0.0, (10.0 - 0) * (4e-8 - 0) - (1e-7 - 0) * (4 - 0), "double の外積は 0 に丸まる");

        // 逆に、double の外積が 0 でも厳密には共線でない例 (探索で見つけた 1 つ)
        assertEquals(0.0, (0.3 - 0.1) * (1.1 - 0.2) - (2.0 - 0.2) * (0.2 - 0.1), "double の外積は 0 に丸まる");
        assertNotEquals(0, SelfOverlapAnalyzer.orientationSign(p(0.1, 0.2), p(0.3, 2.0), p(0.2, 1.1)));

        // (0,0) → (10,1e-7) → (4,4e-8) → (4,10)。隣接する 2 区間は厳密には非共線なので、通常の折れ扱いで重複に数えない。
        // 線分からの隔たりは 1e-23 の程度であっても、許容値を置いて共線にはしない
        Report report = SelfOverlapAnalyzer.analyze(route(0, 0, 10, 1e-7, 4, 4e-8, 4, 10));
        assertEquals(List.of(), findings(report));
        assertTrue(report.clean());
    }

    private static Finding reportAt(Report report, int index) {
        return report.findings().get(index);
    }

    // ---- 09b-2 符号付きゼロ ----

    /** 再訪の判定で符号付きゼロは同じ座標として扱う。(0,0) と (-0.0,0) は座標として等しい (-0.0 == 0.0)。 */
    @Test
    void 再訪の判定で符号付きゼロは同じ座標として扱う() {
        Point minusZero = p(-0.0, 0);
        assertEquals("-0.0", Double.toString(minusZero.x()), "手書きの値の確認");
        assertTrue(p(0, 0).equals(p(0, 0)) && !p(0, 0).equals(minusZero), "前提: Point の等価 (Double.equals) は符号付きゼロを区別する");

        // 09a の実測 (修正前): 文字列のキー "0.0,0.0" と "-0.0,0.0" が違い、REVERSAL だけになった
        Report report = SelfOverlapAnalyzer.analyze(route(0, 0, 10, 0, -0.0, 0));

        assertEquals(List.of("REVERSAL 0-1 len=10.0", "REVISIT 1--1 len=0.0"), findings(report));
        assertEquals(1, report.count(Kind.REVISIT));
        // 逆の順序でも同じ
        assertEquals(1, SelfOverlapAnalyzer.analyze(route(-0.0, 0, 10, 0, 0, 0)).count(Kind.REVISIT));
        // Y の符号付きゼロ
        assertEquals(1, SelfOverlapAnalyzer.analyze(route(0, 0, 0, 10, 0, -0.0)).count(Kind.REVISIT));
        // 長さ 0 の区間の判定も同じ意味 (-0.0 と 0.0 は一致)。 (0,0) → (-0.0,0) は長さ 0 の区間
        assertEquals(List.of("DUPLICATE_VERTEX 0--1 len=0.0"),
                findings(SelfOverlapAnalyzer.analyze(route(0, 0, -0.0, 0, 10, 0))));
    }

    // ---- 12a R2 所見の位置を頂点の添字と座標で持つ。ViaRouting が partOffsets で元の区間と必須点に結びつける ----

    @Test
    void 所見は位置の座標とそこにある頂点の添字を持つ() {
        // 隣接する逆走。重複範囲 [3, 10] の中にある頂点は、折り返し頂点 (区間 0 の終点、頂点 1) と戻りの終点 (頂点 2)
        Finding reversal = SelfOverlapAnalyzer.analyze(route(0, 0, 10, 0, 3, 0)).findings().get(0);
        assertEquals(p(10, 0), reversal.point(), "位置は折り返し点");
        assertEquals(List.of(1, 2), reversal.vertices());
        assertEquals(-1, reversal.firstVisit(), "再訪以外は −1");

        // 再訪。再訪頂点 2、初回の頂点 0。(0,0) → (10,0) → (0,0) → (0,5)
        Finding revisit = SelfOverlapAnalyzer.analyze(route(0, 0, 10, 0, 0, 0, 0, 5)).findings().get(2);
        assertEquals(Kind.REVISIT, revisit.kind());
        assertEquals(p(0, 0), revisit.point());
        assertEquals(List.of(2), revisit.vertices(), "所見の位置は再訪した頂点");
        assertEquals(0, revisit.firstVisit(), "初回は始点");

        // 離れた区間の点接触。(0,0) は区間 0 の始点 (頂点 0) であり区間 3 の終点 (頂点 4)
        Finding touch = SelfOverlapAnalyzer.analyze(route(0, 0, 10, 0, 10, 10, 0, 10, 0, 0)).findings().get(0);
        assertEquals(Kind.POINT_CONTACT, touch.kind());
        assertEquals(p(0, 0), touch.point());
        assertEquals(List.of(0, 4), touch.vertices(), "両方の区間の端点が同じ地点にあれば両方");

        // 順方向の分割。共有頂点は 1 つなので重複して数えない
        Finding split = SelfOverlapAnalyzer.analyze(route(0, 0, 5, 0, 10, 0)).findings().get(0);
        assertEquals(p(5, 0), split.point());
        assertEquals(List.of(1), split.vertices());

        // 両方の内部で交わる自己交差。交点はどの頂点でもない
        Finding crossing = SelfOverlapAnalyzer.analyze(route(0, 0, 10, 0, 10, 10, 5, 10, 5, -5)).findings().get(0);
        assertEquals(Kind.CROSSING, crossing.kind());
        assertEquals(p(5, 0), crossing.point());
        assertEquals(List.of(), crossing.vertices());

        // 片方の端点が他方の内部にある自己交差。その端点の頂点だけを持つ (直交・斜線とも同じ)
        assertEquals(List.of(4), SelfOverlapAnalyzer.analyze(route(0, 0, 10, 0, 10, 10, 5, 10, 5, 0)).findings().get(0).vertices(),
                "(5,0) は区間 3 の終点");
        double t = Math.pow(2, -20);
        Finding diagonal = SelfOverlapAnalyzer.analyze(route(0, 0, 8, t, 4, t / 2, 4, 10)).findings().get(1);
        assertEquals(Kind.CROSSING, diagonal.kind());
        assertEquals(List.of(2), diagonal.vertices(), "(4, t/2) は区間 2 の始点");

        // 重複頂点。両端 (頂点 1, 2) が同じ地点
        Finding duplicate = SelfOverlapAnalyzer.analyze(route(0, 0, 5, 0, 5, 0, 10, 0)).findings().get(1);
        assertEquals(Kind.DUPLICATE_VERTEX, duplicate.kind());
        assertEquals(p(5, 0), duplicate.point());
        assertEquals(List.of(1, 2), duplicate.vertices());
    }

    @Test
    void 重複の所見は重複範囲の中にある両区間の端点の頂点を持つ() {
        // (0,0) → (10,0) → (10,1) → (0,1) → (0,0) → (6,0)。最後の区間 [0, 6] は区間 0 に含まれる。
        // 区間 0 の端点は頂点 0 (0,0) だけが範囲内、頂点 1 (10,0) は範囲外。区間 4 は頂点 4 (0,0)、頂点 5 (6,0)
        Finding full = SelfOverlapAnalyzer.analyze(route(0, 0, 10, 0, 10, 1, 0, 1, 0, 0, 6, 0)).findings().get(1);
        assertEquals(Kind.OVERLAP_SAME, full.kind());
        assertNull(full.point(), "離れた区間の重複は 1 点ではない");
        assertEquals(List.of(0, 4, 5), full.vertices());

        // 部分重複 [7, 10]。区間 0 は頂点 1 (10,0)、区間 4 は頂点 4 (7,0) だけ
        Finding partial = SelfOverlapAnalyzer.analyze(route(0, 0, 10, 0, 10, 5, 7, 5, 7, 0, 15, 0)).findings().get(1);
        assertEquals(List.of(1, 4), partial.vertices());

        // 隣接する逆走も同じ規則。折り返し頂点 (頂点 1) と、戻りの終点 (頂点 2、重複範囲のもう一方の端)
        assertEquals(List.of(1, 2), SelfOverlapAnalyzer.analyze(route(0, 0, 10, 0, 3, 0)).findings().get(0).vertices());

        // 斜線の重複も射影軸で同じように決める。x∈[2, 5] は区間 4 の両端 (頂点 4, 5)。区間 0 の端点は範囲外
        double t = Math.pow(2, -20);
        Finding diagonal = SelfOverlapAnalyzer.analyze(route(0, 0, 8, t, 8, 10, 2, 10, 2, t / 4, 5, 5 * t / 8)).findings().get(1);
        assertEquals(Kind.OVERLAP_SAME, diagonal.kind());
        assertEquals(List.of(4, 5), diagonal.vertices());
    }

    @Test
    void 頂点の一致は符号付きゼロを同じ座標として扱う() {
        // 区間 0 の始点 (-0.0, 0) と区間 3 の終点 (0.0, 0.0)。== で比較するので同じ頂点とみなし、許容値は置かない
        Finding touch = SelfOverlapAnalyzer.analyze(route(-0.0, 0, 10, 0, 10, 10, 0, 10, 0, 0)).findings().get(0);
        assertEquals(Kind.POINT_CONTACT, touch.kind());
        assertEquals(List.of(0, 4), touch.vertices());

        // 再訪の初回も同じ (-0.0, 0) → (10, 0) → (0.0, 0.0)
        Finding revisit = SelfOverlapAnalyzer.analyze(route(-0.0, 0, 10, 0, 0, 0)).findings().get(1);
        assertEquals(Kind.REVISIT, revisit.kind());
        assertEquals(List.of(2), revisit.vertices());
        assertEquals(0, revisit.firstVisit());
    }
}
