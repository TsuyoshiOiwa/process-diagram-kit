package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaOrderChecker.HitKind;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaOrderChecker.Verdict;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
                "同じ通過で済ませる規則では、同じ位置 (前の区間の終点) をもう一度使えるので成立する");
        assertTrue(samePass.passed());
        assertEquals(List.of(0, 0), samePass.hits().stream().map(ViaOrderChecker.ViaHit::segmentIndex).toList(),
                "共通頂点は 2 つの区間のどちらでもなく、前の区間の終点として一度だけ数える");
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

    // ---- 09a-2 誤受理 (C01) と挿入位置 (C02) の修正 ----

    /** C01。経路 9000 → 100、指定点 99.9999999999999。終点の 1 ULP 程度内側ではなく外側。 */
    @Test
    void C01_終点の外側にわずかに離れた点は頂点として受理しない() {
        Polyline route = Polyline.of(p(9000, 0), p(100, 0));
        Point via = p(99.9999999999999, 0);
        // 手書きの期待値。100 − 99.9999999999999 を倍精度で計算すると 9.947598300641403E-14 (100 の ULP 程度)
        double expectedDeviation = 9.947598300641403E-14;

        Verdict verdict = check(route, via);

        // 09 の実測 (修正前): VERTEX、距離 0、通過成功。via.x − 9000 が −8900.0 に丸まり、内積が len2 と一致したため
        assertFalse(verdict.passed(), "終点の外。通過にしてはいけない");
        assertEquals(HitKind.NOT_FOUND, verdict.hits().get(0).kind());
        assertEquals(-1, verdict.hits().get(0).segmentIndex());
        assertTrue(Double.isNaN(verdict.hits().get(0).arcPosition()));
        assertEquals(expectedDeviation, verdict.hits().get(0).deviation(), 0, "最短距離は正の生の値。丸めない");
    }

    @Test
    void C01の逆向き_始点の外側にわずかに離れた点は受理しない() {
        Polyline route = Polyline.of(p(100, 0), p(9000, 0));

        Verdict verdict = check(route, p(99.9999999999999, 0));

        assertFalse(verdict.passed());
        assertEquals(HitKind.NOT_FOUND, verdict.hits().get(0).kind());
        assertEquals(9.947598300641403E-14, verdict.hits().get(0).deviation(), 0);
    }

    @Test
    void C01の縦向き_終点の外側は受理しない() {
        Polyline route = Polyline.of(p(0, 9000), p(0, 100));

        Verdict verdict = check(route, p(0, 99.9999999999999));

        assertFalse(verdict.passed());
        assertEquals(HitKind.NOT_FOUND, verdict.hits().get(0).kind());
        assertEquals(9.947598300641403E-14, verdict.hits().get(0).deviation(), 0);
    }

    @Test
    void 端点ちょうどは頂点として通過する() {
        Polyline route = Polyline.of(p(9000, 0), p(100, 0));

        Verdict verdict = check(route, p(100, 0));

        assertTrue(verdict.passed());
        assertEquals(HitKind.VERTEX, verdict.hits().get(0).kind());
        assertEquals(0, verdict.hits().get(0).segmentIndex());
        assertEquals(8900, verdict.hits().get(0).arcPosition(), 0, "道のり 8900");
        assertEquals(0, verdict.hits().get(0).deviation(), 0);
    }

    @Test
    void 端点の1ULP内側は線分途中_1ULP外側は未通過() {
        Polyline route = Polyline.of(p(9000, 0), p(100, 0));
        Point inside = p(100.00000000000001, 0); // Math.nextUp(100.0)
        Point outside = p(99.99999999999999, 0); // Math.nextDown(100.0)
        assertEquals(100.0 + Math.ulp(100.0), inside.x(), 0, "手書きの値の確認");
        assertEquals(100.0 - Math.ulp(64.0), outside.x(), 0, "手書きの値の確認 (100 の下側の ULP は 2^-46)");

        Verdict in = check(route, inside);
        assertTrue(in.passed());
        assertEquals(HitKind.MID_SEGMENT, in.hits().get(0).kind(), "端点そのものではないので線分途中");
        assertEquals(0, in.hits().get(0).segmentIndex());
        // 道のりは 9000 − 100.00000000000001 = 8900 に丸まる。報告値であり、順序の判定には使わない
        assertEquals(8900.0, in.hits().get(0).arcPosition(), 0);

        Verdict out = check(route, outside);
        assertFalse(out.passed());
        assertEquals(HitKind.NOT_FOUND, out.hits().get(0).kind());
        assertEquals(1.4210854715202004E-14, out.hits().get(0).deviation(), 0, "100 − 99.99999999999999");
    }

    @Test
    void 道のりが同じに丸まる別の位置も元の座標で前後を判定する() {
        // 端点 1 ULP 内側 (道のり 8900 に丸まる) のあとに、端点そのもの (道のり 8900) を指定する。前者が先
        Polyline route = Polyline.of(p(9000, 0), p(100, 0));
        Point inside = p(100.00000000000001, 0);
        Point end = p(100, 0);

        Verdict forward = check(route, inside, end);
        assertTrue(forward.passed(), "1 ULP 内側 → 端点 の順は成立");
        assertEquals(List.of(HitKind.MID_SEGMENT, HitKind.VERTEX), forward.hits().stream().map(h -> h.kind()).toList());
        assertEquals(forward.hits().get(0).arcPosition(), forward.hits().get(1).arcPosition(), "道のりは同じに丸まる");

        Verdict reversed = check(route, end, inside);
        assertFalse(reversed.passed(), "端点 → 1 ULP 内側 は戻るので未通過");
        assertEquals(List.of(1), reversed.missing());
    }

    /** C02。経路 0 → 10 → 0、指定点 8 → 3。8 は往路、3 は復路。 */
    @Test
    void C02_同じ線分を往復する経路では照合した通過に挿入する() {
        Polyline route = Polyline.of(p(0, 0), p(10, 0), p(0, 0));

        Verdict before = check(route, p(8, 0), p(3, 0));
        assertEquals(List.of(HitKind.MID_SEGMENT, HitKind.MID_SEGMENT), before.hits().stream().map(h -> h.kind()).toList());
        assertEquals(List.of(0, 1), before.hits().stream().map(ViaOrderChecker.ViaHit::segmentIndex).toList(),
                "8 は往路 (区間 0)、3 は復路 (区間 1)");
        assertEquals(8, before.hits().get(0).arcPosition(), 0);
        assertEquals(17, before.hits().get(1).arcPosition(), 0, "10 + 7");

        Polyline kept = ViaOrderChecker.insertOnRoute(route, List.of(p(8, 0), p(3, 0)));

        // 09 の実測 (修正前): 0 → 3 → 8 → 10 → 0。3 が最初の区間 (0 → 8) に挿入され、復路ではない通過になった
        assertEquals(Polyline.of(p(0, 0), p(8, 0), p(10, 0), p(3, 0), p(0, 0)), kept);
        Verdict after = check(kept, p(8, 0), p(3, 0));
        assertEquals(List.of(HitKind.VERTEX, HitKind.VERTEX), after.hits().stream().map(h -> h.kind()).toList(),
                "再判定で両方とも頂点");
        assertEquals(List.of(0, 2), after.hits().stream().map(ViaOrderChecker.ViaHit::segmentIndex).toList(),
                "8 は区間 (0 → 8) の終点、3 は区間 (10 → 3) の終点");
        assertEquals(8, after.hits().get(0).arcPosition(), 0, "道のりは同じ");
        assertEquals(17, after.hits().get(1).arcPosition(), 0, "道のりは同じ");
        assertOriginalPointsKept(route, kept, p(8, 0), p(3, 0));
        assertEquals(20, ViaCandidateA.length(kept), 0, "長さは変わらない");
    }

    @Test
    void C02の逆向き_指定順を逆にすると両方が往路になる() {
        Polyline route = Polyline.of(p(0, 0), p(10, 0), p(0, 0));

        Verdict verdict = check(route, p(3, 0), p(8, 0));
        assertTrue(verdict.passed(), "3 も 8 も往路。指定順どおり");
        assertEquals(List.of(0, 0), verdict.hits().stream().map(ViaOrderChecker.ViaHit::segmentIndex).toList());
        assertEquals(List.of(3.0, 8.0), verdict.hits().stream().map(ViaOrderChecker.ViaHit::arcPosition).toList());

        Polyline kept = ViaOrderChecker.insertOnRoute(route, List.of(p(3, 0), p(8, 0)));
        assertEquals(Polyline.of(p(0, 0), p(3, 0), p(8, 0), p(10, 0), p(0, 0)), kept, "同じ区間では進行順に並べる");
        assertOriginalPointsKept(route, kept, p(3, 0), p(8, 0));
    }

    @Test
    void C02の逆向き_経路を逆にした場合も往路と復路を区別する() {
        // 経路 10 → 0 → 10。往路は X の降順。8 は往路 (道のり 2)、3 は往路 (道のり 7) と復路 (道のり 13) を通る
        Polyline route = Polyline.of(p(10, 0), p(0, 0), p(10, 0));

        Verdict bothOutbound = check(route, p(8, 0), p(3, 0));
        assertTrue(bothOutbound.passed(), "8 も 3 も往路。指定順どおり");
        assertEquals(List.of(0, 0), bothOutbound.hits().stream().map(ViaOrderChecker.ViaHit::segmentIndex).toList());
        assertEquals(List.of(2.0, 7.0), bothOutbound.hits().stream().map(ViaOrderChecker.ViaHit::arcPosition).toList());
        Polyline keptOutbound = ViaOrderChecker.insertOnRoute(route, List.of(p(8, 0), p(3, 0)));
        assertEquals(Polyline.of(p(10, 0), p(8, 0), p(3, 0), p(0, 0), p(10, 0)), keptOutbound);
        assertOriginalPointsKept(route, keptOutbound, p(8, 0), p(3, 0));

        // 3 → 8 は、3 が往路で 8 が復路
        Verdict outAndBack = check(route, p(3, 0), p(8, 0));
        assertTrue(outAndBack.passed());
        assertEquals(List.of(0, 1), outAndBack.hits().stream().map(ViaOrderChecker.ViaHit::segmentIndex).toList(),
                "3 は往路 (区間 0)、8 は復路 (区間 1)");
        assertEquals(List.of(7.0, 18.0), outAndBack.hits().stream().map(ViaOrderChecker.ViaHit::arcPosition).toList(),
                "3 は往路で 10 − 3、8 は復路で 10 + 8");
        Polyline keptOutAndBack = ViaOrderChecker.insertOnRoute(route, List.of(p(3, 0), p(8, 0)));
        assertEquals(Polyline.of(p(10, 0), p(3, 0), p(0, 0), p(8, 0), p(10, 0)), keptOutAndBack, "8 は復路に挿入する");
        assertOriginalPointsKept(route, keptOutAndBack, p(3, 0), p(8, 0));
    }

    @Test
    void 同一線分上の複数点を進行順に一括で挿入する() {
        Polyline route = Polyline.of(p(0, 0), p(10, 0));

        Polyline kept = ViaOrderChecker.insertOnRoute(route, List.of(p(2, 0), p(5, 0), p(8, 0)));
        assertEquals(Polyline.of(p(0, 0), p(2, 0), p(5, 0), p(8, 0), p(10, 0)), kept);
        assertEquals(List.of(0, 1, 2), check(kept, p(2, 0), p(5, 0), p(8, 0)).explicitVertices());
        assertOriginalPointsKept(route, kept, p(2, 0), p(5, 0), p(8, 0));

        // 進行順でない指定は 2 番目で未通過。一部だけ挿入した点列を返さない
        List<Point> outOfOrder = List.of(p(5, 0), p(2, 0), p(8, 0));
        assertEquals(List.of(1, 2), ViaOrderChecker.check(route, outOfOrder).missing());
        assertThrows(IllegalArgumentException.class, () -> ViaOrderChecker.insertOnRoute(route, outOfOrder));
    }

    @Test
    void 同一地点の再訪は通過ごとに別の位置へ挿入する() {
        // 経路 0 → 10 → 0。(8,0) は往路 (道のり 8) と復路 (道のり 12) の 2 回
        Polyline route = Polyline.of(p(0, 0), p(10, 0), p(0, 0));

        Verdict verdict = check(route, p(8, 0), p(8, 0));
        assertTrue(verdict.passed());
        assertEquals(List.of(0, 1), verdict.hits().stream().map(ViaOrderChecker.ViaHit::segmentIndex).toList());
        assertEquals(List.of(8.0, 12.0), verdict.hits().stream().map(ViaOrderChecker.ViaHit::arcPosition).toList());

        Polyline kept = ViaOrderChecker.insertOnRoute(route, List.of(p(8, 0), p(8, 0)));
        assertEquals(Polyline.of(p(0, 0), p(8, 0), p(10, 0), p(8, 0), p(0, 0)), kept, "両方の通過に頂点を作る");
        Verdict after = check(kept, p(8, 0), p(8, 0));
        assertEquals(List.of(HitKind.VERTEX, HitKind.VERTEX), after.hits().stream().map(h -> h.kind()).toList());
        assertEquals(List.of(8.0, 12.0), after.hits().stream().map(ViaOrderChecker.ViaHit::arcPosition).toList());
        assertOriginalPointsKept(route, kept, p(8, 0), p(8, 0));
    }

    @Test
    void 元の点列の重複頂点は削除せず保つ() {
        // (5,0) の重複頂点 (長さ 0 の区間) が途中にある
        Polyline route = Polyline.of(p(0, 0), p(5, 0), p(5, 0), p(10, 0));

        Verdict verdict = check(route, p(3, 0), p(7, 0));
        assertTrue(verdict.passed());
        assertEquals(List.of(0, 2), verdict.hits().stream().map(ViaOrderChecker.ViaHit::segmentIndex).toList(),
                "長さ 0 の区間は読み飛ばす");

        Polyline kept = ViaOrderChecker.insertOnRoute(route, List.of(p(3, 0), p(7, 0)));
        assertEquals(Polyline.of(p(0, 0), p(3, 0), p(5, 0), p(5, 0), p(7, 0), p(10, 0)), kept, "重複頂点 (5,0) はそのまま");
        assertOriginalPointsKept(route, kept, p(3, 0), p(7, 0));
    }

    @Test
    void 途中の欠落がある場合は一括挿入しない() {
        Polyline route = Polyline.of(p(0, 0), p(10, 0));
        List<Point> vias = List.of(p(2, 0), p(11, 0), p(8, 0));

        Verdict verdict = ViaOrderChecker.check(route, vias);
        assertEquals(List.of(1, 2), verdict.missing());
        assertEquals(1, verdict.hits().get(1).deviation(), 0, "11 は終点の外。距離 1");
        assertEquals(0, verdict.hits().get(2).deviation(), 0, "8 は経路上にあるが照合しない");

        assertThrows(IllegalArgumentException.class, () -> ViaOrderChecker.insertOnRoute(route, vias),
                "2 だけを挿入した点列を成功として返さない");
    }

    @Test
    void 全区間が長さ0の経路には挿入しない() {
        Polyline degenerate = Polyline.of(p(3, 0), p(3, 0));

        assertEquals(HitKind.NOT_FOUND, check(degenerate, p(3, 0)).hits().get(0).kind());
        assertThrows(IllegalArgumentException.class, () -> ViaOrderChecker.insertOnRoute(degenerate, List.of(p(3, 0))));
    }

    @Test
    void 道のりが丸まって同じ値になる別の通過も区別する() {
        // 1e16 の ULP は 2 なので、cum + 0.4 は 1e16 に丸まる。上りと下りの 2 回の通過は道のりが同じに見える
        Polyline route = Polyline.of(p(0, 0), p(1e16, 0), p(1e16, 1), p(1e16, 0));
        Point via = p(1e16, 0.4);

        Verdict twice = check(route, via, via);
        // 修正前: 2 回目は「道のりが前進しない」として未通過になった
        assertTrue(twice.passed(), "上り (区間 1) と下り (区間 2) の別の通過");
        assertEquals(List.of(1, 2), twice.hits().stream().map(ViaOrderChecker.ViaHit::segmentIndex).toList());
        assertEquals(twice.hits().get(0).arcPosition(), twice.hits().get(1).arcPosition(), "道のりは同じに丸まる (報告値)");

        Verdict thrice = check(route, via, via, via);
        assertFalse(thrice.passed(), "3 回目はない");
        assertEquals(List.of(2), thrice.missing());
    }

    @Test
    void 隣接する区間の共通頂点は一度だけ数える() {
        Polyline route = Polyline.of(p(100, 110), p(250, 110), p(250, 60), p(400, 60));

        Verdict bend = check(route, p(250, 110), p(250, 60));
        assertTrue(bend.passed());
        assertEquals(List.of(0, 1), bend.hits().stream().map(ViaOrderChecker.ViaHit::segmentIndex).toList(),
                "共通頂点 (250,110) は前の区間の終点として数える");
        assertEquals(List.of(150.0, 200.0), bend.hits().stream().map(ViaOrderChecker.ViaHit::arcPosition).toList());

        // 途中に長さ 0 の区間があっても同じ
        Polyline withDuplicate = Polyline.of(p(100, 110), p(250, 110), p(250, 110), p(250, 60), p(400, 60));
        Verdict duplicate = check(withDuplicate, p(250, 110), p(250, 110));
        assertFalse(duplicate.passed(), "厳密な前進では 2 回目はない");
        assertEquals(List.of(1), duplicate.missing());
        assertEquals(0, duplicate.hits().get(0).segmentIndex());
    }

    @Test
    void 直交許容値内の微小な斜線は線上へ投影しない() {
        // Polyline.isOrthogonal() は許容する傾き。判定器は座標の完全一致で判定し、許容値を使わない
        Polyline tilted = Polyline.of(p(0, 0), p(10, 1e-9));
        assertTrue(tilted.isOrthogonal(), "前提: 直交許容値 (1e-6) の内側");

        Verdict onIdealLine = check(tilted, p(5, 0));
        assertEquals(HitKind.NOT_FOUND, onIdealLine.hits().get(0).kind(), "理想の水平線上の点は斜線上にない");
        assertEquals(5e-10, onIdealLine.hits().get(0).deviation(), 0, "傾き 1e-9 の線分までの距離");

        Verdict onTilted = check(tilted, p(5, 5e-10));
        assertEquals(HitKind.MID_SEGMENT, onTilted.hits().get(0).kind(), "斜線そのものの上の点は通過する");
    }

    // ---- 09b-2 符号付きゼロで通過回数が増えないようにする ----

    private static final Point MINUS_ZERO_X = new Point(-0.0, 0.0);
    private static final Point PLUS_ZERO_X = new Point(0.0, 0.0);

    /** B03 (計画 09b §3)。(-1,0) → (1,0)、指定点 (-0.0,0) → (+0.0,0)。数値として同じ位置は 1 回しか通らない。 */
    @Test
    void B03_符号付きゼロだけが違う2点は同じ通過にする() {
        Polyline route = Polyline.of(p(-1, 0), p(1, 0));
        assertEquals("-0.0", Double.toString(MINUS_ZERO_X.x()), "手書きの値の確認");
        assertEquals("0.0", Double.toString(PLUS_ZERO_X.x()), "手書きの値の確認");
        assertEquals(-1, Double.compare(-0.0, 0.0), "前提: Double.compare は符号付きゼロを順序づける");

        Verdict strict = check(route, MINUS_ZERO_X, PLUS_ZERO_X);

        // 修正前の実測: 2 点とも MID_SEGMENT、道のり 1.0 のまま 2 点とも成功
        assertFalse(strict.passed(), "同じ位置を 2 回通ったことにしない");
        assertEquals(List.of(HitKind.MID_SEGMENT, HitKind.NOT_FOUND), kinds(strict));
        assertEquals(List.of(1), strict.missing(), "2 点目は未通過");
        assertEquals(1.0, strict.hits().get(0).arcPosition(), 0, "1 点目は道のり 1");
        assertEquals(0, strict.hits().get(1).deviation(), 0, "点は経路上にあるが前進がない");

        // samePass=true では同じ通過での一致を許容する
        Verdict samePass = ViaOrderChecker.check(route, List.of(MINUS_ZERO_X, PLUS_ZERO_X), true);
        assertTrue(samePass.passed());
        assertEquals(List.of(HitKind.MID_SEGMENT, HitKind.MID_SEGMENT), kinds(samePass));
        assertEquals(List.of(1.0, 1.0), arcs(samePass), "同じ通過");
    }

    /** B04 (計画 09b §3)。(-1,0) → (1,0) → (-1,0)。2 点目は戻りの区間で通る。 */
    @Test
    void B04_往復する経路では戻りの区間で2回目を通過する() {
        Polyline route = Polyline.of(p(-1, 0), p(1, 0), p(-1, 0));

        Verdict verdict = check(route, MINUS_ZERO_X, PLUS_ZERO_X);

        assertTrue(verdict.passed());
        assertEquals(List.of(HitKind.MID_SEGMENT, HitKind.MID_SEGMENT), kinds(verdict));
        assertEquals(List.of(0, 1), segmentIndices(verdict), "戻りの区間を使う");
        assertEquals(List.of(1.0, 3.0), arcs(verdict), "道のり 1 と 3");

        Polyline kept = ViaOrderChecker.insertOnRoute(route, List.of(MINUS_ZERO_X, PLUS_ZERO_X));
        assertEquals(List.of(p(-1, 0), MINUS_ZERO_X, p(1, 0), PLUS_ZERO_X, p(-1, 0)), kept.points(),
                "利用者の指定値 (-0.0 と +0.0) は書き換えない");
        assertEquals("-0.0", Double.toString(kept.points().get(1).x()), "手書きの値の確認");
        Verdict after = check(kept, MINUS_ZERO_X, PLUS_ZERO_X);
        assertEquals(List.of(HitKind.VERTEX, HitKind.VERTEX), kinds(after));
        assertEquals(List.of(1.0, 3.0), arcs(after), "道のりは同じ");
    }

    /** B05 (計画 09b §3)。(-1,0) → (0,0) → (1,0)。共通頂点を二重に数えない。 */
    @Test
    void B05_共通頂点を符号付きゼロで二重に数えない() {
        Polyline route = Polyline.of(p(-1, 0), p(0, 0), p(1, 0));

        Verdict strict = check(route, MINUS_ZERO_X, PLUS_ZERO_X);

        // 修正前の実測: 2 点とも VERTEX (区間 0 の終点)、道のり 1.0 で 2 点とも成功
        assertFalse(strict.passed());
        assertEquals(List.of(HitKind.VERTEX, HitKind.NOT_FOUND), kinds(strict));
        assertEquals(List.of(1), strict.missing());
        assertEquals(0, strict.hits().get(0).segmentIndex(), "1 点目は前の区間の終点として数える");
        assertEquals(1.0, strict.hits().get(0).arcPosition(), 0);

        Verdict samePass = ViaOrderChecker.check(route, List.of(MINUS_ZERO_X, PLUS_ZERO_X), true);
        assertTrue(samePass.passed());
        assertEquals(List.of(HitKind.VERTEX, HitKind.VERTEX), kinds(samePass));
        assertEquals(List.of(0, 0), segmentIndices(samePass), "共通頂点は前の区間の終点として一度だけ数える");
    }

    /** 符号の順序の交換、水平・垂直の正逆方向。 */
    @Test
    void 符号付きゼロは符号の順序と水平_垂直の正逆でも同じ規則になる() {
        Point minusZeroY = new Point(0, -0.0);
        Point plusZeroY = new Point(0, 0.0);
        // 符号の順序を交換
        assertFalse(check(Polyline.of(p(-1, 0), p(1, 0)), PLUS_ZERO_X, MINUS_ZERO_X).passed());
        // 水平の逆向き (X の降順)
        assertFalse(check(Polyline.of(p(1, 0), p(-1, 0)), PLUS_ZERO_X, MINUS_ZERO_X).passed());
        assertFalse(check(Polyline.of(p(1, 0), p(-1, 0)), MINUS_ZERO_X, PLUS_ZERO_X).passed());
        // 垂直 (下向き・上向き)
        assertFalse(check(Polyline.of(p(0, -1), p(0, 1)), minusZeroY, plusZeroY).passed());
        assertFalse(check(Polyline.of(p(0, 1), p(0, -1)), plusZeroY, minusZeroY).passed());
        assertFalse(check(Polyline.of(p(0, 1), p(0, -1)), minusZeroY, plusZeroY).passed());
        // 1 点だけ、または samePass=true なら成立する
        assertTrue(check(Polyline.of(p(1, 0), p(-1, 0)), PLUS_ZERO_X).passed());
        assertTrue(ViaOrderChecker.check(Polyline.of(p(0, -1), p(0, 1)), List.of(minusZeroY, plusZeroY), true).passed());
        assertTrue(ViaOrderChecker.check(Polyline.of(p(0, 1), p(0, -1)), List.of(plusZeroY, minusZeroY), true).passed());
    }

    /** 厳密前進で未通過のときは一括挿入も成功させない。 */
    @Test
    void 符号付きゼロで未通過の指定は一括挿入もしない() {
        Polyline route = Polyline.of(p(-1, 0), p(1, 0));
        List<Point> vias = List.of(MINUS_ZERO_X, PLUS_ZERO_X);

        assertEquals(List.of(1), ViaOrderChecker.check(route, vias).missing());
        assertThrows(IllegalArgumentException.class, () -> ViaOrderChecker.insertOnRoute(route, vias),
                "1 点だけ挿入した点列を返さない");
    }

    /** 正の微小な移動は 0 とみなさない。許容値は追加しない。 */
    @Test
    void 正の微小な前進は別の通過として数える() {
        Polyline route = Polyline.of(p(-1, 0), p(1, 0));
        double minPositive = Double.MIN_VALUE; // 4.9E-324

        assertTrue(check(route, new Point(0, 0), new Point(1e-300, 0)).passed(), "1e-300 の前進は 0 ではない");
        assertTrue(check(route, new Point(0, 0), new Point(minPositive, 0)).passed(), "最小の正の倍精度浮動小数点数も 0 ではない");
        assertTrue(check(route, MINUS_ZERO_X, new Point(minPositive, 0)).passed(), "-0.0 → +4.9E-324 は前進");
        assertTrue(check(route, new Point(-minPositive, 0), new Point(0, 0)).passed(), "-4.9E-324 → +0.0 は前進");
        assertEquals(List.of(1), check(route, new Point(0, 0), new Point(-0.0, 0)).missing(), "+0.0 → -0.0 は前進しない");
        assertEquals(List.of(2), check(route, new Point(0, 0), new Point(minPositive, 0), new Point(0, 0)).missing(),
                "戻る位置は通過しない");
    }

    private static List<HitKind> kinds(Verdict verdict) {
        return verdict.hits().stream().map(ViaOrderChecker.ViaHit::kind).toList();
    }

    private static List<Integer> segmentIndices(Verdict verdict) {
        return verdict.hits().stream().map(ViaOrderChecker.ViaHit::segmentIndex).toList();
    }

    private static List<Double> arcs(Verdict verdict) {
        return verdict.hits().stream().map(ViaOrderChecker.ViaHit::arcPosition).toList();
    }

    /** {@code kept} は、元の点列を先頭から一度たどった順で保ち、指定点は元の区間上にだけ現れる。 */
    private static void assertOriginalPointsKept(Polyline original, Polyline kept, Point... inserted) {
        List<Point> expected = original.points();
        List<Point> remaining = new ArrayList<>(List.of(inserted));
        int next = 0;
        for (Point point : kept.points()) {
            if (next < expected.size() && expected.get(next).equals(point)) {
                next++;
            } else {
                assertTrue(remaining.remove(point), "元の点でも挿入された指定点でもない点がある: " + point);
            }
        }
        assertEquals(expected.size(), next, "元の点列は先頭から一度たどった順で保たれる");
        assertTrue(remaining.isEmpty(), "挿入されなかった指定点がある: " + remaining);
        assertEquals(expected.size() + inserted.length, kept.points().size());
        assertEquals(ViaCandidateA.length(original), ViaCandidateA.length(kept), 0, "長さは変わらない");
        assertEquals(original.isOrthogonal(), kept.isOrthogonal());
    }
}
