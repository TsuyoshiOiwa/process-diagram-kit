package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaOrderChecker.HitKind;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaOrderChecker.Verdict;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 通過順の判定器を手書きの点列で試す (計画 09-1)。プロセスを起動しない。
 * 線分途中の点、逆順、途中の 1 点欠落、複数回同じ線分を通る場合を含める。
 */
class ViaOrderCheckerTest {

    private static Point p(double x, double y) {
        return new Point(x, y);
    }

    private static Verdict check(Polyline route, Point... vias) {
        return ViaOrderChecker.check(route, List.of(vias));
    }

    @Test
    void 直線上の点は線分の途中として通過する() {
        Polyline route = Polyline.of(p(100, 110), p(400, 110));

        Verdict verdict = check(route, p(250, 110));

        assertTrue(verdict.passed());
        assertEquals(List.of(HitKind.MID_SEGMENT), verdict.hits().stream().map(h -> h.kind()).toList());
        assertEquals(List.of(), verdict.explicitVertices());
        assertEquals(List.of(0), verdict.midSegment());
        assertEquals(150, verdict.hits().get(0).arcPosition(), 0, "始点からの道のり");
    }

    @Test
    void 折れ点は頂点として明示されている() {
        Polyline route = Polyline.of(p(100, 110), p(250, 110), p(250, 60), p(400, 60));

        Verdict verdict = check(route, p(250, 110), p(250, 60));

        assertTrue(verdict.passed());
        assertEquals(List.of(HitKind.VERTEX, HitKind.VERTEX), verdict.hits().stream().map(h -> h.kind()).toList());
        assertEquals(List.of(0, 1), verdict.explicitVertices());
        assertEquals(150, verdict.hits().get(0).arcPosition(), 0);
        assertEquals(200, verdict.hits().get(1).arcPosition(), 0);
    }

    @Test
    void 頂点と線分途中を混ぜて通過する() {
        Polyline route = Polyline.of(p(100, 110), p(143, 110), p(143, 89.5), p(357, 89.5), p(357, 110), p(400, 110));

        Verdict verdict = check(route, p(143, 110), p(250, 89.5), p(400, 110));

        assertTrue(verdict.passed());
        assertEquals(List.of(HitKind.VERTEX, HitKind.MID_SEGMENT, HitKind.VERTEX),
                verdict.hits().stream().map(h -> h.kind()).toList());
    }

    @Test
    void 逆順は失敗にする() {
        // 経路は (250,110) のあと (250,60) を通る。指定を逆にすると失敗
        Polyline route = Polyline.of(p(100, 110), p(250, 110), p(250, 60), p(400, 60));

        Verdict reversed = check(route, p(250, 60), p(250, 110));

        assertFalse(reversed.passed());
        assertEquals(0, reversed.hits().get(0).index());
        assertEquals(HitKind.VERTEX, reversed.hits().get(0).kind(), "最初の指定点自体は経路上にある");
        assertEquals(HitKind.NOT_FOUND, reversed.hits().get(1).kind(), "2 番目は最初の指定点より前にあるので未通過");
        assertEquals(200, reversed.hits().get(0).arcPosition(), 0, "150 (横) + 50 (縦)");
    }

    @Test
    void 降順に並べた指定点を経路が昇順に通っていても失敗にする() {
        // V04 の鏡像。X の降順 (300 → 200) を指定し、経路は X = 200 を先に通る
        Polyline route = Polyline.of(p(100, 110), p(200, 110), p(200, 60), p(300, 60), p(400, 110));

        Verdict verdict = check(route, p(300, 60), p(200, 110));

        assertFalse(verdict.passed());
        assertEquals(List.of(1), verdict.missing());
    }

    @Test
    void 途中の1点が欠けても失敗にする() {
        Polyline route = Polyline.of(p(100, 110), p(250, 110), p(400, 110));

        Verdict verdict = check(route, p(200, 110), p(250, 120), p(300, 110));

        assertFalse(verdict.passed());
        assertEquals(List.of(1, 2), verdict.missing(), "欠落のあとの指定点は照合しない");
        assertEquals(10, verdict.hits().get(1).deviation(), 0, "経路までの最短距離 (生の値)");
        assertEquals(0, verdict.hits().get(2).deviation(), 0,
                "照合していない指定点にも最短距離を出す。0 なら経路上にあるが順序が崩れて未通過");
    }

    @Test
    void 同じ線分を複数回通る経路では通過ごとに数える() {
        // (0,0) → (10,0) → (0,0) → (10,0)。x = 5 は道のり 5・15・25 の 3 回通る
        Polyline route = Polyline.of(p(0, 0), p(10, 0), p(0, 0), p(10, 0));

        Verdict three = check(route, p(5, 0), p(5, 0), p(5, 0));

        assertTrue(three.passed());
        assertEquals(List.of(5.0, 15.0, 25.0),
                three.hits().stream().map(ViaOrderChecker.ViaHit::arcPosition).toList());

        Verdict four = check(route, p(5, 0), p(5, 0), p(5, 0), p(5, 0));

        assertFalse(four.passed(), "4 回目の通過はない");
        assertEquals(List.of(3), four.missing());
    }

    @Test
    void 同じ線分を往復する経路では逆順の指定も成立する() {
        // 判定は X の大小ではなく、経路上の前後で行う。(0,0) → (10,0) → (0,0) は x = 7 を道のり 7 と 13 で通る
        Polyline route = Polyline.of(p(0, 0), p(10, 0), p(0, 0));

        Verdict forward = check(route, p(3, 0), p(7, 0));

        assertTrue(forward.passed(), "3 (道のり 3) → 7 (道のり 7)");
        assertEquals(List.of(3.0, 7.0), forward.hits().stream().map(ViaOrderChecker.ViaHit::arcPosition).toList());

        Verdict reversed = check(route, p(7, 0), p(3, 0));

        assertTrue(reversed.passed(), "7 (道のり 7) → 3 (道のり 17)。戻りで通るので逆順も成立する");
        assertEquals(List.of(7.0, 17.0), reversed.hits().stream().map(ViaOrderChecker.ViaHit::arcPosition).toList());
    }

    @Test
    void 連続する同一地点は前進を伴う別の通過を要求する() {
        // 経路は (250,110) を 1 回しか通らない
        Polyline once = Polyline.of(p(100, 110), p(250, 110), p(250, 60), p(400, 60));

        Verdict strict = check(once, p(250, 110), p(250, 110));

        assertFalse(strict.passed(), "既定の規則では 2 回目の通過がないので失敗");
        assertEquals(List.of(1), strict.missing());

        Verdict samePass = ViaOrderChecker.check(once, List.of(p(250, 110), p(250, 110)), true);

        assertTrue(samePass.samePass());
        assertEquals(List.of(HitKind.VERTEX, HitKind.VERTEX), samePass.hits().stream().map(h -> h.kind()).toList(),
                "同じ通過で済ませる規則では、頂点は 2 つの区間 (道のり 150 と 150) に属すので成立する");
        assertTrue(samePass.passed());
    }

    @Test
    void 始点と終点に一致する指定点は通過できる() {
        Polyline route = Polyline.of(p(100, 110), p(400, 110));

        Verdict verdict = check(route, p(100, 110), p(250, 110), p(400, 110));

        assertTrue(verdict.passed());
        assertEquals(List.of(HitKind.VERTEX, HitKind.MID_SEGMENT, HitKind.VERTEX),
                verdict.hits().stream().map(h -> h.kind()).toList());
        assertEquals(0, verdict.hits().get(0).arcPosition(), 0, "始点は道のり 0");
        assertEquals(300, verdict.hits().get(2).arcPosition(), 0, "終点は道のり 300");
    }

    @Test
    void 長さ0の区間だけの経路は何も通過しない() {
        Polyline degenerate = Polyline.of(p(250, 110), p(250, 110), p(250, 110));

        Verdict verdict = check(degenerate, p(250, 110));

        assertFalse(verdict.passed());
        assertEquals(HitKind.NOT_FOUND, verdict.hits().get(0).kind());
        assertEquals(0, verdict.hits().get(0).deviation(), 0, "点は一致しているが前進がない");
    }

    @Test
    void 点列の途中の重複点は読み飛ばす() {
        Polyline route = Polyline.of(p(100, 110), p(250, 110), p(250, 110), p(400, 110));

        Verdict verdict = check(route, p(250, 110));

        assertTrue(verdict.passed());
        assertEquals(HitKind.VERTEX, verdict.hits().get(0).kind());
    }

    @Test
    void ずれが1e_9の点は一致とみなさず生の距離を返す() {
        // 端点補正の 1e-6 を必須点に自動適用しない (計画 §4)。距離は丸めずに、座標差そのものを返す
        Polyline route = Polyline.of(p(100, 110), p(400, 110));
        Point off = p(250, 110.000000001);
        double rawDifference = off.y() - 110; // 倍精度では 1e-9 と等しくない

        Verdict verdict = check(route, off);

        assertFalse(verdict.passed());
        assertEquals(HitKind.NOT_FOUND, verdict.hits().get(0).kind());
        assertEquals(rawDifference, verdict.hits().get(0).deviation(), 0, "丸めずに返す");
        assertTrue(rawDifference > 0 && rawDifference < 1e-6, "端点補正の許容 (1e-6) の内側でも一致とはしない: " + rawDifference);
    }

    @Test
    void 線分途中の点は経路を動かさずに点列へ保持できる() {
        // 計画 §4。線分途中で通過した指定点を点列に挿入しても、幾何 (長さ・直交性) は変わらない
        Polyline auto = Polyline.of(p(100, 110), p(143, 110), p(143, 89.5), p(357, 89.5), p(357, 110), p(400, 110));
        Point via = p(250, 89.5);

        Verdict before = check(auto, via);
        assertEquals(HitKind.MID_SEGMENT, before.hits().get(0).kind(), "挿入前は線分途中");
        assertEquals(0, auto.points().stream().filter(via::equals).count(), "点列には現れない");

        Polyline kept = ViaOrderChecker.insertOnRoute(auto, via);

        assertEquals(7, kept.points().size(), "点を 1 つ挟む");
        assertEquals(via, kept.points().get(3));
        assertTrue(kept.isOrthogonal());
        assertEquals(ViaCandidateA.length(auto), ViaCandidateA.length(kept), 0, "長さは変わらない");
        Verdict after = check(kept, via);
        assertEquals(HitKind.VERTEX, after.hits().get(0).kind(), "挿入後は頂点として明示される");
        assertEquals(before.hits().get(0).arcPosition(), after.hits().get(0).arcPosition(), 0, "道のりは同じ");
    }

    @Test
    void 斜めの区間にも同じ規則を適用する() {
        Polyline route = Polyline.of(p(0, 0), p(10, 10), p(20, 10));

        Verdict on = check(route, p(5, 5), p(15, 10));

        assertTrue(on.passed());
        assertEquals(List.of(HitKind.MID_SEGMENT, HitKind.MID_SEGMENT), on.hits().stream().map(h -> h.kind()).toList());

        Verdict off = check(route, p(5, 5.0000001));

        assertFalse(off.passed());
    }

    @Test
    void 通過位置は指定順で単調に前進する() {
        // 同じ線分上の 3 点。a (2) → b (5) → c (8) は成立。c から始めて a は戻れないので a の段階で未通過
        Polyline route = Polyline.of(p(0, 0), p(10, 0));
        Point a = p(2, 0);
        Point b = p(5, 0);
        Point c = p(8, 0);

        assertTrue(check(route, a, b, c).passed());
        Verdict back = check(route, c, a, b);
        assertFalse(back.passed());
        assertEquals(HitKind.MID_SEGMENT, back.hits().get(0).kind(), "c は通過する");
        assertEquals(List.of(1, 2), back.missing(), "a は c より前にあるので未通過。b は照合しない");
        assertFalse(check(route, a, c, b).passed(), "a → c のあと b は前にある");
    }
}
