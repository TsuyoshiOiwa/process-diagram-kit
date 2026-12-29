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
}
