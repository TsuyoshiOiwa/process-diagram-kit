package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 配線後の辺ラベル配置 ({@link EdgeLabelPlacer#place}) を確認する。
 *
 * <p>期待値の由来。フォントは JAR に同梱する IPAゴシック。送り幅は全角 1em、半角 0.5em (12px では 12 と 6)。
 * 上昇量 0.8798828125em、下降量 0.1201171875em。行高倍率 1 では行の高さ = 上昇量 + 下降量 なので、
 * ベースラインは行ボックスの上端 + 上昇量 ({@link #ASCENT_12})。配置の規則は次のとおり (ADR-0019 決定2)。
 *
 * <ul>
 *   <li>水平線分: 各行の送り幅を線分の中点 X に中央揃え。行ボックスの集合 (行高 × 行数) の下端を中点 Y − 間隔 (ABOVE)、
 *       または上端を中点 Y + 間隔 (BELOW) に置く。</li>
 *   <li>垂直線分: 行ボックスの集合を中点 Y に中央揃え。各行の左端を中点 X + 間隔 (RIGHT)、または右端を中点 X − 間隔 (LEFT) に置く。</li>
 *   <li>ラベル全体の領域は行ボックスの集合を囲む矩形 (最大送り幅 × 行高 × 行数)。</li>
 * </ul>
 */
class EdgeLabelLayoutTest {

    /** 12px の上昇量。3604 / 4096 × 12。 */
    private static final double ASCENT_12 = 10.55859375;
    private static final double EPSILON = 1e-9;

    /** ADR-0019 決定2 の例。線分長は順に 100、100、150。 */
    private static final List<Point> EXAMPLE = List.of(new Point(0, 0), new Point(100, 0), new Point(200, 0),
            new Point(200, 150));
    /** EXAMPLE を逆にした点列。始点が (200, 150)、終点が (0, 0)。 */
    private static final List<Point> REVERSED = List.of(new Point(200, 150), new Point(200, 0), new Point(100, 0),
            new Point(0, 0));

    private final EdgeLabelPlacer placer = new EdgeLabelPlacer();

    private static EdgeLabelPattern pattern(EdgeLabelPattern.Selection selection, EdgeLabelPattern.Horizontal horizontal,
                                            EdgeLabelPattern.Vertical vertical, double gap) {
        return new EdgeLabelPattern(selection, horizontal, vertical, gap);
    }

    private static EdgeLabelSpec spec(List<Point> route, String text, EdgeLabelPattern pattern) {
        return new EdgeLabelSpec("e", route, text, 12, 1, null, pattern);
    }

    private static EdgeLabelSpec spec(List<Point> route, String text, double fontSize, Double wrapWidth,
                                      EdgeLabelPattern pattern) {
        return new EdgeLabelSpec("e", route, text, fontSize, 1, wrapWidth, pattern);
    }

    /** 配置に成功したことを確認して配置済みラベルを返す。 */
    private static PlacedEdgeLabel placed(EdgeLabelResult result) {
        assertNull(result.failure(), result.toString());
        assertNotNull(result.label(), result.toString());
        assertEquals("e", result.edgeId());
        return result.label();
    }

    private static List<String> codes(EdgeLabelResult result) {
        return result.warnings().stream().map(w -> w.code().name()).toList();
    }

    private static List<String> texts(PlacedEdgeLabel label) {
        return label.lines().stream().map(LabelLine::text).toList();
    }

    private static Point start(PlacedEdgeLabel label, int index) {
        return label.lines().get(index).start();
    }

    /** 水平線分 (y = ys、x ∈ [x1, x2]) に置いた 1 行ラベルの期待値。送り幅 24、行高 12。 */
    private static void assertAboveHorizontal(PlacedEdgeLabel label, double midX, double ys, double gap) {
        assertPoint(midX - 12, ys - gap - 12 + ASCENT_12, start(label, 0));
        assertEquals(new Rect(midX - 12, ys - gap - 12, 24, 12), label.area());
    }

    private static void assertPoint(double x, double y, Point actual) {
        assertEquals(x, actual.x(), EPSILON);
        assertEquals(y, actual.y(), EPSILON);
    }

    @Test
    void AUTOは最長線分を選び_垂直線分の右側に文字領域の中心を揃える() {
        PlacedEdgeLabel label = placed(placer.place(spec(EXAMPLE, "承認", EdgeLabelPattern.DEFAULT)));

        assertEquals(2, label.segmentIndex());
        assertEquals(new Segment(new Point(200, 0), new Point(200, 150)), label.segment());
        assertEquals(List.of("承認"), texts(label));
        // 間隔 4 なので開始X は 204。行ボックスの高さ 12 を中点 Y = 75 に中央揃えし、上端は 69。
        assertEquals(204, start(label, 0).x(), EPSILON);
        assertEquals(69 + ASCENT_12, start(label, 0).y(), EPSILON);
        assertEquals(new Rect(204, 69, 24, 12), label.area());
        assertEquals(75, label.area().y() + label.area().height() / 2, EPSILON);
        assertTrue(label.ink() != null && label.ink().x() > 200);
    }

    @Test
    void FIRSTは始点側の最初の線分を選び_水平線分の上側に中心を揃える() {
        PlacedEdgeLabel label = placed(placer.place(spec(EXAMPLE, "承認",
                pattern(EdgeLabelPattern.Selection.FIRST, EdgeLabelPattern.Horizontal.ABOVE, EdgeLabelPattern.Vertical.RIGHT, 4))));

        assertEquals(0, label.segmentIndex());
        assertEquals(new Segment(new Point(0, 0), new Point(100, 0)), label.segment());
        assertPoint(38, -16 + ASCENT_12, start(label, 0));
        assertEquals(new Rect(38, -16, 24, 12), label.area());
        assertEquals(50, label.area().x() + label.area().width() / 2, EPSILON);
        assertTrue(label.area().bottom() <= 0, "上側 (Y が小さい側) に置く");
    }

    @Test
    void LASTは終点側の最後の線分を選ぶ() {
        List<Point> route = List.of(new Point(0, 0), new Point(100, 0), new Point(100, 100), new Point(200, 100));

        PlacedEdgeLabel last = placed(placer.place(spec(route, "承認",
                pattern(EdgeLabelPattern.Selection.LAST, EdgeLabelPattern.Horizontal.ABOVE, EdgeLabelPattern.Vertical.RIGHT, 4))));
        assertEquals(2, last.segmentIndex());
        assertEquals(new Segment(new Point(100, 100), new Point(200, 100)), last.segment());
        assertAboveHorizontal(last, 150, 100, 4);

        PlacedEdgeLabel first = placed(placer.place(spec(route, "承認",
                pattern(EdgeLabelPattern.Selection.FIRST, EdgeLabelPattern.Horizontal.ABOVE, EdgeLabelPattern.Vertical.RIGHT, 4))));
        assertEquals(0, first.segmentIndex());
        assertEquals(new Segment(new Point(0, 0), new Point(100, 0)), first.segment());

        // 3 線分が同長 (100) なら AUTO は始点に近い方。
        PlacedEdgeLabel auto = placed(placer.place(spec(route, "承認", EdgeLabelPattern.DEFAULT)));
        assertEquals(0, auto.segmentIndex());
    }

    @Test
    void 点列を逆にしても上下左右は図上の方向になる() {
        // 逆順の最初の線分は (200, 150) → (200, 0) の垂直線分 (長さ 150)。右側は X が大きい側で、向きによらない。
        PlacedEdgeLabel right = placed(placer.place(spec(REVERSED, "承認", EdgeLabelPattern.DEFAULT)));
        assertEquals(0, right.segmentIndex());
        assertEquals(new Rect(204, 69, 24, 12), right.area());

        PlacedEdgeLabel left = placed(placer.place(spec(REVERSED, "承認",
                pattern(EdgeLabelPattern.Selection.AUTO, EdgeLabelPattern.Horizontal.ABOVE, EdgeLabelPattern.Vertical.LEFT, 4))));
        // 左側: 各行の右端を 200 − 4 に揃える。
        assertEquals(172, start(left, 0).x(), EPSILON);
        assertEquals(new Rect(172, 69, 24, 12), left.area());
        assertEquals(196, left.area().right(), EPSILON);

        // 逆順の最後の線分は (100, 0) → (0, 0) の水平線分 (始点から終点へ X が減る)。上側は Y が小さい側。
        PlacedEdgeLabel above = placed(placer.place(spec(REVERSED, "承認",
                pattern(EdgeLabelPattern.Selection.LAST, EdgeLabelPattern.Horizontal.ABOVE, EdgeLabelPattern.Vertical.RIGHT, 4))));
        assertEquals(2, above.segmentIndex());
        assertEquals(new Segment(new Point(100, 0), new Point(0, 0)), above.segment());
        assertEquals(new Rect(38, -16, 24, 12), above.area());

        PlacedEdgeLabel below = placed(placer.place(spec(REVERSED, "承認",
                pattern(EdgeLabelPattern.Selection.LAST, EdgeLabelPattern.Horizontal.BELOW, EdgeLabelPattern.Vertical.RIGHT, 4))));
        assertEquals(new Rect(38, 4, 24, 12), below.area());
        assertEquals(4 + ASCENT_12, start(below, 0).y(), EPSILON);

        // 逆順の FIRST は (200, 150) → (200, 0)、LAST は (100, 0) → (0, 0)。順方向の FIRST と LAST とは別の線分になる。
        assertEquals(0, placed(placer.place(spec(REVERSED, "承認",
                pattern(EdgeLabelPattern.Selection.FIRST, EdgeLabelPattern.Horizontal.ABOVE, EdgeLabelPattern.Vertical.RIGHT, 4)))).segmentIndex());
        assertEquals(2, placed(placer.place(spec(EXAMPLE, "承認",
                pattern(EdgeLabelPattern.Selection.LAST, EdgeLabelPattern.Horizontal.ABOVE, EdgeLabelPattern.Vertical.RIGHT, 4)))).segmentIndex());
    }

    @Test
    void 同長なら始点に近い線分を選ぶ() {
        assertEquals(0, placed(placer.place(spec(List.of(new Point(0, 0), new Point(100, 0), new Point(100, 100)),
                "承認", EdgeLabelPattern.DEFAULT))).segmentIndex());
        assertEquals(0, placed(placer.place(spec(List.of(new Point(0, 0), new Point(0, 100), new Point(100, 100)),
                "承認", EdgeLabelPattern.DEFAULT))).segmentIndex());
        // 逆順でも始点に近い方 (ここでは水平線分) を選ぶ。
        assertEquals(0, placed(placer.place(spec(List.of(new Point(100, 100), new Point(0, 100), new Point(0, 0)),
                "承認", EdgeLabelPattern.DEFAULT))).segmentIndex());
    }

    @Test
    void 間隔はパターンで指定し_既定は4() {
        PlacedEdgeLabel gap10 = placed(placer.place(spec(EXAMPLE, "承認",
                pattern(EdgeLabelPattern.Selection.AUTO, EdgeLabelPattern.Horizontal.ABOVE, EdgeLabelPattern.Vertical.RIGHT, 10))));
        assertEquals(210, start(gap10, 0).x(), EPSILON);
        // 垂直線分では間隔は X にだけ効き、Y は中点のまま。
        assertEquals(69, gap10.area().y(), EPSILON);

        PlacedEdgeLabel gap0 = placed(placer.place(spec(EXAMPLE, "承認",
                pattern(EdgeLabelPattern.Selection.FIRST, EdgeLabelPattern.Horizontal.ABOVE, EdgeLabelPattern.Vertical.RIGHT, 0))));
        assertEquals(new Rect(38, -12, 24, 12), gap0.area());
        assertEquals(4.0, EdgeLabelPattern.DEFAULT.gap());
    }

    @Test
    void 文字列やフォントサイズを変えても選択線分は変わらない() {
        List<Point> route = List.of(new Point(0, 0), new Point(100, 0), new Point(100, 100), new Point(100, 250));
        for (String text : List.of("", "あ", "承認", "承認してよいか確認する", "一\n二\n三\n四\n五")) {
            for (double fontSize : new double[] {8, 12, 24}) {
                EdgeLabelResult result = placer.place(spec(route, text, fontSize, null, EdgeLabelPattern.DEFAULT));
                // 第 3 線分 (150) が最長。垂直線分なので長文でも行ボックスの高さ (行数 × 行高) が 150 を超えなければ警告なし。
                assertEquals(2, placed(result).segmentIndex(), text + " " + fontSize);
            }
        }
        // 水平線分を長い垂直線分より優先させない (文字寸法で選択を変えない)。
        for (String text : List.of("承認", "承認してよいか確認する")) {
            EdgeLabelResult result = placer.place(spec(EXAMPLE, text, EdgeLabelPattern.DEFAULT));
            assertEquals(2, result.label().segmentIndex());
            assertEquals(List.of(), codes(result));
        }
        // 間隔や辺の選択 (ABOVE / BELOW、RIGHT / LEFT) も選択線分を変えない。
        assertEquals(2, placed(placer.place(spec(EXAMPLE, "承認",
                pattern(EdgeLabelPattern.Selection.AUTO, EdgeLabelPattern.Horizontal.BELOW, EdgeLabelPattern.Vertical.LEFT, 0)))).segmentIndex());
    }

    @Test
    void 長文は警告して中央に配置し_別の線分に変えない() {
        // 11 文字 (送り幅 132) > 線分長 100。両端から 16 ずつはみ出すが、全文を返して警告する。
        String longText = "承認してよいか確認する";
        EdgeLabelResult horizontal = placer.place(spec(List.of(new Point(0, 0), new Point(100, 0)), longText,
                EdgeLabelPattern.DEFAULT));
        PlacedEdgeLabel label = placed(horizontal);
        assertEquals(List.of("EDGE_LABEL_INSUFFICIENT_SPACE"), codes(horizontal));
        assertEquals(List.of(longText), texts(label));
        assertEquals(new Rect(-16, -16, 132, 12), label.area());
        assertEquals(50, label.area().x() + label.area().width() / 2, EPSILON);
        assertTrue(horizontal.warnings().get(0).message().contains("132.0"), horizontal.warnings().get(0).message());
        assertTrue(horizontal.warnings().get(0).message().contains("100.0"), horizontal.warnings().get(0).message());
        assertEquals("e", horizontal.warnings().get(0).edgeId());

        // 送り幅が線分長と等しければ不足にしない (両端の余白は導入しない)。
        EdgeLabelResult fits = placer.place(spec(List.of(new Point(0, 0), new Point(132, 0)), longText, EdgeLabelPattern.DEFAULT));
        assertEquals(List.of(), codes(fits));

        // 短い最初の線分と長い後続線分。FIRST を指定すれば最初の線分に置き、不足でも警告するだけで移動しない。
        List<Point> shortFirst = List.of(new Point(0, 0), new Point(20, 0), new Point(200, 0));
        EdgeLabelResult first = placer.place(spec(shortFirst, "承認",
                pattern(EdgeLabelPattern.Selection.FIRST, EdgeLabelPattern.Horizontal.ABOVE, EdgeLabelPattern.Vertical.RIGHT, 4)));
        assertEquals(0, placed(first).segmentIndex());
        assertEquals(List.of("EDGE_LABEL_INSUFFICIENT_SPACE"), codes(first));
        assertEquals(new Rect(-2, -16, 24, 12), first.label().area());
        assertEquals(10, first.label().area().x() + first.label().area().width() / 2, EPSILON);
        EdgeLabelResult auto = placer.place(spec(shortFirst, "承認", EdgeLabelPattern.DEFAULT));
        assertEquals(1, placed(auto).segmentIndex());
        assertEquals(List.of(), codes(auto));

        // 垂直線分では行ボックスの高さを行数で判定する。1 行の長文は線分に沿わないので不足にしない。
        EdgeLabelResult verticalLong = placer.place(spec(List.of(new Point(0, 0), new Point(0, 20)), longText,
                EdgeLabelPattern.DEFAULT));
        assertEquals(List.of(), codes(verticalLong));
        assertEquals(new Rect(4, 4, 132, 12), placed(verticalLong).area());

        EdgeLabelResult verticalTall = placer.place(spec(List.of(new Point(0, 0), new Point(0, 20)), "一\n二\n三",
                EdgeLabelPattern.DEFAULT));
        assertEquals(List.of("EDGE_LABEL_INSUFFICIENT_SPACE"), codes(verticalTall));
        assertEquals(new Rect(4, -8, 12, 36), placed(verticalTall).area());
        assertEquals(10, verticalTall.label().area().y() + verticalTall.label().area().height() / 2, EPSILON);
        assertTrue(verticalTall.warnings().get(0).message().contains("36.0"), verticalTall.warnings().get(0).message());
    }

    @Test
    void 明示改行は常に保ち_折返しは明示された幅のときだけ行う() {
        PlacedEdgeLabel explicit = placed(placer.place(spec(EXAMPLE, "承認\n申請", EdgeLabelPattern.DEFAULT)));
        assertEquals(List.of("承認", "申請"), texts(explicit));
        // 2 行 (高さ 24) を中点 Y = 75 に中央揃え。上端は 63。ベースライン間隔は 12。
        assertEquals(new Rect(204, 63, 24, 24), explicit.area());
        assertEquals(63 + ASCENT_12, start(explicit, 0).y(), EPSILON);
        assertEquals(75 + ASCENT_12, start(explicit, 1).y(), EPSILON);

        // 折返し幅を指定しなければ折り返さない (1 行)。垂直線分の右側では行の左端を中点 X + 間隔に揃えるので、領域は幅 48 で X から 204。
        PlacedEdgeLabel noWrap = placed(placer.place(spec(EXAMPLE, "承認申請", 12, null, EdgeLabelPattern.DEFAULT)));
        assertEquals(List.of("承認申請"), texts(noWrap));
        assertEquals(new Rect(204, 69, 48, 12), noWrap.area());

        // 幅 24 を明示すれば 2 行に折り返す。図形ラベルの幅による分割と同じ規則 (幅と送り幅が等しければ収める)。
        PlacedEdgeLabel wrapped = placed(placer.place(spec(EXAMPLE, "承認申請", 12, 24.0, EdgeLabelPattern.DEFAULT)));
        assertEquals(List.of("承認", "申請"), texts(wrapped));
        assertEquals(new Rect(204, 63, 24, 24), wrapped.area());
        assertEquals(List.of("承", "認", "申", "請"), texts(placed(placer.place(spec(EXAMPLE, "承認申請", 12, 23.0,
                EdgeLabelPattern.DEFAULT)))));
        // 明示改行と折返しの併用、連続改行と末尾改行の保持。
        assertEquals(List.of("承認", "", "申請", ""), texts(placed(placer.place(spec(EXAMPLE, "承認\n\n申請\n", 12, 24.0,
                EdgeLabelPattern.DEFAULT)))));

        // 折返し幅は線分長から決めない。短い線分でも幅 48 なら 1 行のままで、不足は警告で知らせる。
        EdgeLabelResult shortSegment = placer.place(spec(List.of(new Point(0, 0), new Point(10, 0)), "承認申請", 12, 48.0,
                EdgeLabelPattern.DEFAULT));
        assertEquals(List.of("承認申請"), texts(placed(shortSegment)));
        assertEquals(List.of("EDGE_LABEL_INSUFFICIENT_SPACE"), codes(shortSegment));
    }

    @Test
    void 空文字と空白だけのラベルはインクを持たない() {
        PlacedEdgeLabel empty = placed(placer.place(spec(EXAMPLE, "", EdgeLabelPattern.DEFAULT)));
        assertEquals(List.of(""), texts(empty));
        assertNull(empty.ink());
        assertEquals(new Rect(204, 69, 0, 12), empty.area());
        assertEquals(204, start(empty, 0).x(), EPSILON);

        PlacedEdgeLabel blank = placed(placer.place(spec(EXAMPLE, " ", EdgeLabelPattern.DEFAULT)));
        assertEquals(List.of(" "), texts(blank));
        assertNull(blank.ink());
        assertEquals(new Rect(204, 69, 6, 12), blank.area());
    }

    @Test
    void 直進する経由点は結合せず_2線分として長い方を選ぶ() {
        List<Point> straight = List.of(new Point(0, 0), new Point(50, 0), new Point(200, 0));

        PlacedEdgeLabel auto = placed(placer.place(spec(straight, "承認", EdgeLabelPattern.DEFAULT)));
        assertEquals(1, auto.segmentIndex());
        assertEquals(new Segment(new Point(50, 0), new Point(200, 0)), auto.segment());
        assertAboveHorizontal(auto, 125, 0, 4);

        PlacedEdgeLabel first = placed(placer.place(spec(straight, "承認",
                pattern(EdgeLabelPattern.Selection.FIRST, EdgeLabelPattern.Horizontal.ABOVE, EdgeLabelPattern.Vertical.RIGHT, 4))));
        assertEquals(0, first.segmentIndex());
        assertEquals(new Segment(new Point(0, 0), new Point(50, 0)), first.segment());
        assertAboveHorizontal(first, 25, 0, 4);

        // 垂直でも同じ。経由点をまたぐ長さ 150 を選ばず、第 2 線分 (100) を選ぶ。
        PlacedEdgeLabel vertical = placed(placer.place(spec(List.of(new Point(0, 0), new Point(0, 50), new Point(0, 150)),
                "承認", EdgeLabelPattern.DEFAULT)));
        assertEquals(1, vertical.segmentIndex());
        assertEquals(new Rect(4, 100 - 6, 24, 12), vertical.area());
    }

    @Test
    void 斜線は主軸で扱って配置し_警告する() {
        // 14a の例。第 1 線分は長さ √(200² + 50²) ≈ 206.2、第 2 線分は ≈ 111.8。AUTO は第 1 線分。
        List<Point> diagonal = List.of(new Point(100, 110), new Point(300, 60), new Point(400, 110));

        EdgeLabelResult result = placer.place(spec(diagonal, "承認", EdgeLabelPattern.DEFAULT));
        PlacedEdgeLabel label = placed(result);
        assertEquals(0, label.segmentIndex());
        assertEquals(new Segment(new Point(100, 110), new Point(300, 60)), label.segment());
        // |dx| = 200 ≥ |dy| = 50 なので水平線分として扱い、中点 (200, 85) の上 (ABOVE) に置く。文字は回転しない。
        assertEquals(List.of("EDGE_LABEL_DIAGONAL_SEGMENT"), codes(result));
        assertEquals(new Rect(188, 69, 24, 12), label.area());
        assertEquals(200, label.area().x() + label.area().width() / 2, EPSILON);
        EdgeLabelWarning warning = result.warnings().get(0);
        assertTrue(warning.message().contains("水平線分"), warning.message());
        assertTrue(warning.message().contains("上"), warning.message());
        assertTrue(warning.message().contains("Point[x=100.0, y=110.0]"), warning.message());
        assertEquals("EDGE_LABEL_DIAGONAL_SEGMENT　[e]　", warning.display().substring(0, "EDGE_LABEL_DIAGONAL_SEGMENT　[e]　".length()));

        // パターンが BELOW / LEFT を指定していれば、斜線でも図上の下 / 左に置く (上下左右は図上の方向)。
        PlacedEdgeLabel below = placed(placer.place(spec(diagonal, "承認",
                pattern(EdgeLabelPattern.Selection.AUTO, EdgeLabelPattern.Horizontal.BELOW, EdgeLabelPattern.Vertical.LEFT, 4))));
        assertEquals(new Rect(188, 89, 24, 12), below.area());

        // |dx| = 20 < |dy| = 200 なので垂直線分として扱い、右 (RIGHT) に置く。
        List<Point> steep = List.of(new Point(100, 100), new Point(120, 300));
        EdgeLabelResult steepResult = placer.place(spec(steep, "承認", EdgeLabelPattern.DEFAULT));
        PlacedEdgeLabel right = placed(steepResult);
        assertEquals(List.of("EDGE_LABEL_DIAGONAL_SEGMENT"), codes(steepResult));
        assertEquals(new Rect(114, 194, 24, 12), right.area());
        assertTrue(steepResult.warnings().get(0).message().contains("垂直線分"), steepResult.warnings().get(0).message());
        assertTrue(steepResult.warnings().get(0).message().contains("右"), steepResult.warnings().get(0).message());

        PlacedEdgeLabel left = placed(placer.place(spec(steep, "承認",
                pattern(EdgeLabelPattern.Selection.AUTO, EdgeLabelPattern.Horizontal.ABOVE, EdgeLabelPattern.Vertical.LEFT, 4))));
        assertEquals(new Rect(82, 194, 24, 12), left.area());
        assertEquals(106, left.area().right(), EPSILON);

        // 45° (|dx| = |dy|) は水平として扱う。斜線でも長さが足りなければ配置スペース不足も併せて返す。
        EdgeLabelResult fortyFive = placer.place(spec(List.of(new Point(0, 0), new Point(100, 100)), "承認",
                EdgeLabelPattern.DEFAULT));
        assertEquals(List.of("EDGE_LABEL_DIAGONAL_SEGMENT"), codes(fortyFive));
        assertEquals(new Rect(38, 34, 24, 12), placed(fortyFive).area());
        EdgeLabelResult both = placer.place(spec(List.of(new Point(0, 0), new Point(30, 30)), "承認してよいか確認する",
                EdgeLabelPattern.DEFAULT));
        assertEquals(List.of("EDGE_LABEL_DIAGONAL_SEGMENT", "EDGE_LABEL_INSUFFICIENT_SPACE"), codes(both));
    }

    @Test
    void 退化した線分は候補から外し_すべて退化なら配置しない() {
        assertEquals(1, placed(placer.place(spec(List.of(new Point(0, 0), new Point(0, 0), new Point(100, 0)), "承認",
                EdgeLabelPattern.DEFAULT))).segmentIndex());
        assertEquals(1, placed(placer.place(spec(List.of(new Point(0, 0), new Point(0, 0), new Point(100, 0)), "承認",
                pattern(EdgeLabelPattern.Selection.FIRST, EdgeLabelPattern.Horizontal.ABOVE, EdgeLabelPattern.Vertical.RIGHT, 4)))).segmentIndex());
        assertEquals(0, placed(placer.place(spec(List.of(new Point(0, 0), new Point(100, 0), new Point(100, 0)), "承認",
                pattern(EdgeLabelPattern.Selection.LAST, EdgeLabelPattern.Horizontal.ABOVE, EdgeLabelPattern.Vertical.RIGHT, 4)))).segmentIndex());
        assertEquals(2, placed(placer.place(spec(List.of(new Point(0, 0), new Point(100, 0), new Point(100, 0), new Point(0, 150)),
                "承認", EdgeLabelPattern.DEFAULT))).segmentIndex());

        EdgeLabelResult result = placer.place(spec(List.of(new Point(5, 5), new Point(5, 5), new Point(5, 5)), "承認してよいか確認する",
                EdgeLabelPattern.DEFAULT));
        assertFalse(result.isPlaced());
        assertNull(result.label());
        assertNull(result.failure());
        assertEquals(List.of("EDGE_LABEL_NO_USABLE_SEGMENT"), codes(result));
        assertEquals("e", result.warnings().get(0).edgeId());
        assertTrue(result.warnings().get(0).message().contains("線分"), result.warnings().get(0).message());
    }

    @Test
    void 行の位置と実描画領域は図形ラベルの計測と一致する() {
        // 辺ラベル: EXAMPLE の第 3 線分の右に 2 行。図形ラベル: 同じ開始Xと先頭行の上端になるように LEFT / TOP で置く。
        PlacedEdgeLabel edge = placed(placer.place(spec(EXAMPLE, "承認\n申請", 12, 24.0, EdgeLabelPattern.DEFAULT)));
        LabelSpec spec = new LabelSpec("承認\n申請", 12, 1, true, new Rect(204, 63, 24, 40),
                HorizontalAlignment.LEFT, VerticalAlignment.TOP);
        LayoutResult layout = new LayoutEngine().layout(new LayoutInput(List.of(),
                List.of(new ShapeSpec("s", null, new LayoutPosition.Absolute(new Point(20, 20)), ShapeKind.RECTANGLE,
                        new LayoutSize(40, 40), spec)), List.of()));
        assertFalse(layout.hasDiagnostics());
        PlacedLabel shape = layout.shapes().get(0).label();

        assertEquals(shape.lines(), edge.lines());
        assertEquals(shape.ink(), edge.ink());
        assertNotNull(edge.ink());
        assertEquals(2, edge.lines().size());
        assertEquals(new Rect(204, 63, 24, 24), edge.area());

        // インクは行ボックス (ラベル全体の領域) の内側にあり、両者を区別する。
        assertTrue(edge.ink().x() >= edge.area().x() && edge.ink().right() <= edge.area().right());
        assertTrue(edge.ink().y() >= edge.area().y() && edge.ink().bottom() <= edge.area().bottom());
    }

    @Test
    void 同梱フォントを読めないときはFONT_UNAVAILABLEを返し_線分がなければ読み込まない() {
        int[] calls = {0};
        EdgeLabelPlacer broken = new EdgeLabelPlacer(() -> {
            calls[0]++;
            throw new FontUnavailableException("資源 /fonts/ipag.ttf がクラスパスに見つからない");
        });

        EdgeLabelResult result = broken.place(spec(EXAMPLE, "承認", EdgeLabelPattern.DEFAULT));
        assertFalse(result.isPlaced());
        assertNull(result.label());
        assertEquals(List.of(), result.warnings());
        assertNotNull(result.failure());
        assertEquals(LayoutDiagnosticCode.FONT_UNAVAILABLE, result.failure().code());
        assertEquals("e", result.failure().subjectId());
        assertTrue(result.failure().message().contains("資源 /fonts/ipag.ttf がクラスパスに見つからない"));
        assertEquals(1, calls[0]);

        // 線分を選択する前にフォントは不要。配置可能な線分がなければ読み込まない。
        EdgeLabelResult none = broken.place(spec(List.of(new Point(5, 5), new Point(5, 5)), "承認", EdgeLabelPattern.DEFAULT));
        assertEquals(List.of("EDGE_LABEL_NO_USABLE_SEGMENT"), codes(none));
        assertNull(none.failure());
        assertEquals(1, calls[0]);
    }

    @Test
    void 位置を有限値で表せなければUNREPRESENTABLE_COORDINATEを返す() {
        EdgeLabelResult result = placer.place(spec(List.of(new Point(1e308, 0), new Point(1e308, 150)), "承認",
                EdgeLabelPattern.DEFAULT));

        assertFalse(result.isPlaced());
        assertNull(result.label());
        assertEquals(List.of(), result.warnings());
        assertNotNull(result.failure());
        assertEquals(LayoutDiagnosticCode.UNREPRESENTABLE_COORDINATE, result.failure().code());
        assertEquals("e", result.failure().subjectId());
    }

    @Test
    void 同じ入力から同じ結果になり_点列は入力を変えない() {
        List<Point> mutable = new ArrayList<>();
        mutable.add(new Point(0, 0));
        mutable.add(new Point(100, 0));
        mutable.add(new Point(200, 0));
        mutable.add(new Point(200, 150));
        EdgeLabelSpec spec = spec(mutable, "承認", EdgeLabelPattern.DEFAULT);
        List<Point> before = List.copyOf(mutable);

        EdgeLabelResult first = placer.place(spec);
        EdgeLabelResult second = new EdgeLabelPlacer().place(spec);

        assertEquals(first, second);
        assertEquals(before, mutable);
        assertEquals(before, spec.route());
        assertEquals("承認", spec.text());
        assertEquals(12, spec.fontSize());
        // 元のリストを後から変えても、保持する点列は変わらない。
        mutable.clear();
        assertEquals(before, spec.route());
        // 配置は点列を変えない (結果が持つ線分は入力の点と等しい)。
        assertEquals(new Segment(before.get(2), before.get(3)), first.label().segment());

        // 辺 ID はそのまま結果と警告に現れる。
        EdgeLabelSpec named = new EdgeLabelSpec("flow-001", EXAMPLE, "承認してよいか確認する", 12, 1, null,
                pattern(EdgeLabelPattern.Selection.FIRST, EdgeLabelPattern.Horizontal.ABOVE, EdgeLabelPattern.Vertical.RIGHT, 4));
        EdgeLabelResult namedResult = placer.place(named);
        assertEquals("flow-001", namedResult.edgeId());
        assertEquals("flow-001", namedResult.warnings().get(0).edgeId());
        assertTrue(namedResult.warnings().get(0).display().startsWith("EDGE_LABEL_INSUFFICIENT_SPACE　[flow-001]　"));
        assertThrows(NullPointerException.class, () -> placer.place(null));
    }
}
