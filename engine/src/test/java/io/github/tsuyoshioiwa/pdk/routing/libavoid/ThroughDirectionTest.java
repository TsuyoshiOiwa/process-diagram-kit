package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 主軸規則 (ADR-0012 決定7)、A-line の仮想要素 (決定6)、代替候補のカーソル (ADR-0013 決定1)。
 */
class ThroughDirectionTest {

    private static String labels(List<ThroughDirection> directions) {
        StringBuilder sb = new StringBuilder();
        for (ThroughDirection direction : directions) {
            if (!sb.isEmpty()) {
                sb.append(',');
            }
            sb.append(direction.label());
        }
        return sb.toString();
    }

    @Test
    void 主軸規則は前後の点の変位の主軸と符号で決め同値は水平を優先する() {
        // V03 (150,60)→(350,60)。点 0 の D = (250, −50)、点 1 の D = (250, 50)
        assertEquals("W>E,W>E", labels(ThroughDirection.axisRule(List.of(p(100, 110), p(150, 60), p(350, 60), p(400, 110)))));
        // V03 の逆順 (350,60)→(150,60)。点 0 の D = (50, −50)、点 1 の D = (50, 50) (同値は水平)
        assertEquals("W>E,W>E", labels(ThroughDirection.axisRule(List.of(p(100, 110), p(350, 60), p(150, 60), p(400, 110)))));
        // D03 (110,250)。D = (0, 300)
        assertEquals("N>S", labels(ThroughDirection.axisRule(List.of(p(110, 100), p(110, 250), p(110, 400)))));
        // D = (10, 100)
        assertEquals("N>S", labels(ThroughDirection.axisRule(List.of(p(0, 0), p(10, 100), p(20, 200)))));
        // D = (100, 50)
        assertEquals("W>E", labels(ThroughDirection.axisRule(List.of(p(0, 0), p(100, 50), p(200, 100)))));
        // D02 逆向きの辺。B WEST (400,110) → A EAST (100,110)、(250,110)。D = (−300, 0)
        assertEquals("E>W", labels(ThroughDirection.axisRule(List.of(p(400, 110), p(250, 110), p(100, 110)))));
        // D04 逆向き・垂直
        assertEquals("S>N", labels(ThroughDirection.axisRule(List.of(p(110, 400), p(110, 250), p(110, 100)))));
    }

    @Test
    void 前後の点が同じ位置なら到着方向に直進する() {
        // V09 の往復 (250,110),(300,110),(250,110)。点 1 の D = 0 → 到着方向 (50, 0) → W>E
        assertEquals("W>E,W>E,W>E", labels(ThroughDirection.axisRule(
                List.of(p(100, 110), p(250, 110), p(300, 110), p(250, 110), p(400, 110)))));
        // 垂直の往復 (110,250),(150,250),(110,250)。点 1 の D = 0 → 到着方向 (40, 0) → W>E
        assertEquals("N>S,W>E,N>S", labels(ThroughDirection.axisRule(
                List.of(p(110, 100), p(110, 250), p(150, 250), p(110, 250), p(110, 400)))));  // 点 0: D=(40,150)→N>S, 点 2: D=(−40,150)→S>N
    }

    @Test
    void 到着方向も0なら西から東に固定する_防御() {
        // 連続同一点 (起動前検査で拒否される)。D = 0、到着方向も 0 → W>E
        assertEquals("W>E,W>E", labels(ThroughDirection.axisRule(List.of(p(100, 110), p(250, 110), p(250, 110), p(400, 110)))));
    }

    @Test
    void 列挙順はWE_EW_NS_SN() {
        assertEquals(List.of("W>E", "E>W", "N>S", "S>N"),
                List.of(ThroughDirection.values()).stream().map(ThroughDirection::label).toList());
        assertEquals(ThroughDirection.WEST_TO_EAST, ThroughDirection.going(Side.EAST));
        assertEquals(ThroughDirection.SOUTH_TO_NORTH, ThroughDirection.going(Side.NORTH));
    }

    // ---- A-line (ADR-0012 決定6)。片方の寸法 0 の線と、退化していない軸側の対向ピン ----

    @Test
    void 水平通過は幅0x高さ1_垂直通過は幅1x高さ0でピンは必須点そのもの() {
        Point via = p(250, 60);
        for (ThroughDirection direction : ThroughDirection.values()) {
            Rect body = ThroughDirection.lineBody(via, direction);
            ViaDummy dummy = ViaDummy.of(new io.github.tsuyoshioiwa.pdk.routing.NodeId("d"), via, direction).orElseThrow();
            if (direction.horizontalPins()) {
                assertEquals(new Rect(250, 59.5, 0, 1), body, direction.label());
            } else {
                assertEquals(new Rect(249.5, 60, 1, 0), body, direction.label());
            }
            assertEquals(via, dummy.arrival().position(), "ピン座標は必須点そのもの");
            assertEquals(via, dummy.departure().position());
            assertEquals(direction.arrival, dummy.arrival().side());
            assertEquals(direction.departure, dummy.departure().side());
            assertTrue(dummy.isSupported(), "主軸規則の 4 方向はすべて方式の対象 " + direction.label());
        }
    }

    @Test
    void 幅高さ0と退化した軸側のピンは方式の対象外() {
        // server はピンを「ポート中心 ÷ ノードの幅/高さ」の比率で置くので、0 で割ると NaN になり異常終了する (09 V01)
        assertFalse(ThroughDirection.supported(new Rect(0, 0, 0, 0), Side.WEST, Side.EAST), "幅・高さ 0");
        assertFalse(ThroughDirection.supported(new Rect(0, 0, 0, 1), Side.NORTH, Side.SOUTH), "幅 0 の N/S");
        assertFalse(ThroughDirection.supported(new Rect(0, 0, 1, 0), Side.WEST, Side.EAST), "高さ 0 の W/E");
        assertTrue(ViaDummy.of(new io.github.tsuyoshioiwa.pdk.routing.NodeId("d"), p(0, 0), ThroughDirection.WEST_TO_EAST).isPresent());
        assertTrue(ViaDummy.of(new io.github.tsuyoshioiwa.pdk.routing.NodeId("d"), p(0, 0), ThroughDirection.SOUTH_TO_NORTH).isPresent());
    }

    private static Point p(double x, double y) {
        return new Point(x, y);
    }

    // ---- カーソル (ADR-0013 決定1) ----

    private static List<ThroughDirection> dirs(String labels) {
        List<ThroughDirection> result = new ArrayList<>();
        for (String label : labels.split(",")) {
            for (ThroughDirection direction : ThroughDirection.values()) {
                if (direction.label().equals(label)) {
                    result.add(direction);
                }
            }
        }
        return result;
    }

    private static List<String> drain(CandidateCursor cursor) {
        List<String> result = new ArrayList<>();
        Optional<List<ThroughDirection>> next;
        while ((next = cursor.next()).isPresent()) {
            result.add(labels(next.get()));
        }
        assertEquals(Optional.empty(), cursor.next(), "使い切り後は空");
        assertFalse(cursor.hasNext());
        return result;
    }

    @Test
    void カーソルは主軸規則の組を除き列挙順で返す_n2() {
        // 候補 0 = W>E,W>E (辞書順の先頭)。代替は 1〜15
        CandidateCursor cursor = new CandidateCursor(dirs("W>E,W>E"));
        List<String> all = drain(cursor);

        assertEquals(15, all.size());
        assertEquals(List.of("W>E,E>W", "W>E,N>S", "W>E,S>N", "E>W,W>E"), all.subList(0, 4));
        assertEquals("S>N,S>N", all.get(14));
        assertFalse(all.contains("W>E,W>E"), "主軸規則の組は再実行しない");
    }

    @Test
    void 主軸候補が辞書順の先頭以外でも主軸を返さず4nマイナス1通りを列挙順で返す_R4() {
        assertEquals(List.of("W>E", "E>W", "S>N"), drain(new CandidateCursor(dirs("N>S"))));
        assertEquals(List.of("W>E", "E>W", "N>S"), drain(new CandidateCursor(dirs("S>N"))));
        assertEquals(15, drain(new CandidateCursor(dirs("N>S,W>E"))).size());
        assertEquals(63, drain(new CandidateCursor(dirs("S>N,N>S,E>W"))).size());
        // n = 2 主軸 N>S,W>E = 4 進で 20 (位置 8)。必須点 0 が最上位桁なので 0〜7, 9〜15 の順で返す
        List<String> two = drain(new CandidateCursor(dirs("N>S,W>E")));
        assertEquals(List.of("W>E,W>E", "W>E,E>W", "W>E,N>S", "W>E,S>N", "E>W,W>E", "E>W,E>W", "E>W,N>S", "E>W,S>N",
                "N>S,E>W"), two.subList(0, 9));
        assertFalse(two.contains("N>S,W>E"), "主軸規則の組は再実行しない");
    }

    @Test
    void hasNextは状態を変えない() {
        CandidateCursor cursor = new CandidateCursor(dirs("W>E"));
        assertTrue(cursor.hasNext());
        assertTrue(cursor.hasNext(), "呼んでも進まない");
        assertEquals("E>W", labels(cursor.next().orElseThrow()), "最初の代替は列挙順の先頭から");
        assertTrue(cursor.hasNext());
        assertEquals("N>S", labels(cursor.next().orElseThrow()));
        assertEquals("S>N", labels(cursor.next().orElseThrow()));
        assertFalse(cursor.hasNext());
    }

    @Test
    void 必須点数が多くても候補総数を算出せず逐次生成できる() {
        // n = 20 (4^20 ≈ 1.1 兆)。全列挙も全件保持もしないので、上限 16 回の分だけ生成できればよい
        List<ThroughDirection> axis = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            axis.add(ThroughDirection.WEST_TO_EAST);
        }
        CandidateCursor cursor = new CandidateCursor(axis);
        List<List<ThroughDirection>> generated = new ArrayList<>();
        for (int k = 0; k < 15; k++) {
            generated.add(cursor.next().orElseThrow());
        }
        assertEquals(15, generated.size());
        // 15 番目の代替は 4 進で 33 → 点 18 と点 19 が S>N、他は W>E
        List<ThroughDirection> fifteenth = generated.get(14);
        assertEquals(ThroughDirection.SOUTH_TO_NORTH, fifteenth.get(18));
        assertEquals(ThroughDirection.SOUTH_TO_NORTH, fifteenth.get(19));
        assertEquals(ThroughDirection.WEST_TO_EAST, fifteenth.get(17));
        assertTrue(cursor.hasNext(), "まだ続きがある (使い切らない)");
    }
}
