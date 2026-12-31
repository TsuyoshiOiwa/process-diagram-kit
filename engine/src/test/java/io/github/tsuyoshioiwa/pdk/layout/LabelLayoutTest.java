package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 図形ラベルの計測・折り返し・配置を {@link LayoutEngine#layout} を通して確認する。
 *
 * <p>期待値の由来。フォントは JAR に同梱する IPAゴシック (原本 fonts/opentype/ipafont-gothic/ipag.ttf)。
 * OpenJDK 21.0.2 で読み出した値は次のとおり。
 *
 * <ul>
 *   <li>上昇量 0.8798828125em (hhea 3604/4096)、下降量 0.1201171875em (492/4096)。和は 1em。</li>
 *   <li>送り幅は全角 1em、半角 (英数字、空白) 0.5em。12px では 12 と 6。</li>
 *   <li>'あ' のインク (ベースラインの始点基準) は 12px で (1.25, −9.46875, 9.4375, 9.875)。24px で (2.5, −18.9375, 18.890625, 19.734375)。
 *       'A' は 12px で (0.25, −9.015625, 5.5, 8.40625)。輪郭の座標は 1/64 px 単位で量子化されるため、インクは {@link #INK_TOLERANCE} 内で比較する。</li>
 * </ul>
 *
 * <p>配置領域の絶対座標、行の開始X、ベースライン間隔はフォントに依らない整数の計算で、厳密に比較する。
 */
class LabelLayoutTest {

    /** 12px の上昇量。3604 / 4096 × 12。 */
    private static final double ASCENT_12 = 10.55859375;
    /** インクの比較許容 (px)。Java2D の輪郭座標の量子化 1/64 より少し大きくする。 */
    private static final double INK_TOLERANCE = 1.0 / 32;
    private static final double EPSILON = 1e-9;

    /** 40×40 の図形。中心 (120, 120) → 本体 (100, 100, 40, 40)。 */
    private static final LayoutSize BODY = new LayoutSize(40, 40);
    private static final LayoutPosition CENTER = new LayoutPosition.Absolute(new Point(120, 120));
    /** 本体の内側の配置領域。絶対座標では (100, 100, 120, 40)。 */
    private static final Rect INSIDE = new Rect(0, 0, 120, 40);
    private static final Rect INSIDE_ABSOLUTE = new Rect(100, 100, 120, 40);

    private final LayoutEngine engine = new LayoutEngine();

    private static LabelSpec label(String text, double fontSize, double lineHeight, boolean wrap, Rect area,
                                   HorizontalAlignment horizontal, VerticalAlignment vertical) {
        return new LabelSpec(text, fontSize, lineHeight, wrap, area, horizontal, vertical);
    }

    private static LabelSpec label(String text, double fontSize, double lineHeight, boolean wrap, Rect area) {
        return label(text, fontSize, lineHeight, wrap, area, HorizontalAlignment.LEFT, VerticalAlignment.TOP);
    }

    private static LabelSpec label(String text, boolean wrap, Rect area) {
        return label(text, 12, 1, wrap, area);
    }

    /** labels.md の配置パターンの例 (Event の外部配置)。 */
    private static LabelSpec bottom(String text) {
        return label(text, 12, 1, false, new Rect(-40, 48, 120, 40), HorizontalAlignment.CENTER, VerticalAlignment.TOP);
    }

    private static LabelSpec top(String text) {
        return label(text, 12, 1, false, new Rect(-40, -48, 120, 40), HorizontalAlignment.CENTER, VerticalAlignment.BOTTOM);
    }

    private static ShapeSpec shape(String id, LayoutPosition position, LabelSpec label) {
        return new ShapeSpec(id, null, position, ShapeKind.CIRCLE, BODY, label);
    }

    private static LayoutResult layout(LayoutEngine engine, List<ShapeSpec> shapes, List<EdgeSpec> edges) {
        return engine.layout(new LayoutInput(List.of(), shapes, edges));
    }

    private static PlacedShape placed(LayoutResult result, String id) {
        return result.shapes().stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow();
    }

    private static PlacedEdge edge(LayoutResult result, String id) {
        return result.edges().stream().filter(e -> e.id().equals(id)).findFirst().orElseThrow();
    }

    /** 図形 s を 1 つ置き、そのラベルを返す。診断がないことも確認する。 */
    private PlacedLabel place(LabelSpec label) {
        LayoutResult result = layout(engine, List.of(shape("s", CENTER, label)), List.of());
        assertFalse(result.hasDiagnostics(), result.diagnostics().toString());
        PlacedLabel placed = placed(result, "s").label();
        assertNotNull(placed);
        return placed;
    }

    private static List<String> texts(PlacedLabel label) {
        return label.lines().stream().map(LabelLine::text).toList();
    }

    private static double startX(PlacedLabel label, int index) {
        return label.lines().get(index).start().x();
    }

    private static double baseline(PlacedLabel label, int index) {
        return label.lines().get(index).start().y();
    }

    private static void assertInk(Rect expected, Rect actual) {
        assertNotNull(actual);
        assertEquals(expected.x(), actual.x(), INK_TOLERANCE);
        assertEquals(expected.y(), actual.y(), INK_TOLERANCE);
        assertEquals(expected.width(), actual.width(), INK_TOLERANCE);
        assertEquals(expected.height(), actual.height(), INK_TOLERANCE);
    }

    private static List<String> codes(LayoutResult result) {
        return result.diagnostics().stream().map(d -> d.code() + ":" + d.subjectId()).toList();
    }

    @Test
    void ラベルがあっても図形の矩形と接続点は変わらない() {
        LabelSpec label = bottom("開始");
        ShapeSpec other = new ShapeSpec("t", null, new LayoutPosition.Absolute(new Point(300, 120)),
                ShapeKind.RECTANGLE, BODY);
        List<EdgeSpec> edges = List.of(new EdgeSpec("e", "s", "t", null, null, RoutingMode.AUTO, List.of()));

        LayoutResult plain = layout(engine, List.of(shape("s", CENTER, null), other), edges);
        LayoutResult labeled = layout(engine, List.of(shape("s", CENTER, label), other), edges);

        assertFalse(plain.hasDiagnostics());
        assertFalse(labeled.hasDiagnostics());
        assertNull(placed(plain, "s").label());
        assertNotNull(placed(labeled, "s").label());
        assertEquals(placed(plain, "s").bounds(), placed(labeled, "s").bounds());
        assertEquals(new Rect(100, 100, 40, 40), placed(labeled, "s").bounds());
        assertEquals(edge(plain, "e").source(), edge(labeled, "e").source());
        assertEquals(edge(plain, "e").target(), edge(labeled, "e").target());
        assertEquals(placed(plain, "t").bounds(), placed(labeled, "t").bounds());
        // ラベルは本体の外 (下) に置かれ、本体の矩形を変えない。
        assertEquals(148, placed(labeled, "s").label().area().y());
    }

    @Test
    void 同じ文字列の別出現は互いに影響しない() {
        ShapeSpec second = shape("second", new LayoutPosition.Absolute(new Point(300, 120)), top("開始"));

        LayoutResult before = layout(engine, List.of(shape("first", CENTER, bottom("開始")), second), List.of());
        LayoutResult after = layout(engine, List.of(shape("first", CENTER, top("開始")), second), List.of());

        assertFalse(before.hasDiagnostics());
        assertFalse(after.hasDiagnostics());
        assertEquals(placed(before, "second").label(), placed(after, "second").label());
        assertEquals(placed(before, "first").bounds(), placed(after, "first").bounds());
        // 同じ文字列と同じパターンなら、ラベルの内容は本体からの相対位置で等しい (絶対座標は出現ごとに違う)。
        assertEquals(relativeLabel(placed(after, "second")), relativeLabel(placed(after, "first")));
        // top: 相対 (−40, −48, 120, 40)、CENTER なので開始X は −40 + (120 − 24) / 2 = 8。
        // BOTTOM なので先頭行ボックスの上端は −48 + 40 − 12 = −20、ベースラインは −20 + 上昇量。
        assertEquals("PlacedLabel[area=Rect[x=-40.0, y=-48.0, width=120.0, height=40.0], "
                        + "lines=[LabelLine[text=開始, start=Point[x=8.0, y=-9.44140625]]], "
                        + "ink=Rect[x=9.140625, y=-19.37890625, width=22.296875, height=10.875]]",
                relativeLabel(placed(after, "first")));
        // リストの順序を逆にしても結果は等しい。
        assertEquals(after, layout(engine, List.of(second, shape("first", CENTER, top("開始"))), List.of()));
    }

    /** ラベルを図形本体の左上からの相対座標に戻す。 */
    private static String relativeLabel(PlacedShape shape) {
        PlacedLabel label = shape.label();
        Rect body = shape.bounds();
        StringBuilder out = new StringBuilder("PlacedLabel[area=Rect[x=").append(label.area().x() - body.x())
                .append(", y=").append(label.area().y() - body.y())
                .append(", width=").append(label.area().width()).append(", height=").append(label.area().height())
                .append("], lines=[");
        for (int i = 0; i < label.lines().size(); i++) {
            LabelLine line = label.lines().get(i);
            out.append(i > 0 ? ", " : "").append("LabelLine[text=").append(line.text()).append(", start=Point[x=")
                    .append(line.start().x() - body.x()).append(", y=").append(line.start().y() - body.y()).append("]]");
        }
        out.append("], ink=");
        if (label.ink() == null) {
            out.append("null");
        } else {
            out.append("Rect[x=").append(label.ink().x() - body.x()).append(", y=").append(label.ink().y() - body.y())
                    .append(", width=").append(label.ink().width()).append(", height=").append(label.ink().height())
                    .append("]");
        }
        return out.append("]").toString();
    }

    @Test
    void 外部配置の例は設計書の絶対矩形と一致する() {
        PlacedLabel b = place(bottom("開始"));
        assertEquals(new Rect(60, 148, 120, 40), b.area());
        assertEquals(List.of("開始"), texts(b));
        // CENTER: 60 + (120 − 24) / 2。TOP、行高 12 = 上昇量 + 下降量なのでベースラインは上端 + 上昇量。
        assertEquals(108, startX(b, 0), EPSILON);
        assertEquals(148 + ASCENT_12, baseline(b, 0), EPSILON);

        PlacedLabel t = place(top("開始"));
        assertEquals(new Rect(60, 52, 120, 40), t.area());
        assertEquals(108, startX(t, 0), EPSILON);
        // BOTTOM: 先頭行ボックスの上端は 52 + 40 − 12。
        assertEquals(80 + ASCENT_12, baseline(t, 0), EPSILON);
    }

    @Test
    void ラベルをグリッドに再整列しない() {
        LabelSpec spec = label("あ", 12, 1.25, false, new Rect(7.5, 9.25, 120, 40), HorizontalAlignment.LEFT,
                VerticalAlignment.TOP);
        LayoutResult result = layout(engine, List.of(
                shape("s", new LayoutPosition.Absolute(new Point(121.5, 120)), spec)), List.of());

        // 本体 (101.5, 100, 40, 40) + 相対 (7.5, 9.25) = (109, 109.25)。行の位置も丸めない。
        assertEquals(new Rect(109, 109.25, 120, 40), placed(result, "s").label().area());
        assertEquals(109, startX(placed(result, "s").label(), 0), EPSILON);
        assertEquals(109.25 + 1.5 + ASCENT_12, baseline(placed(result, "s").label(), 0), EPSILON);
    }

    @Test
    void 折り返しが有効なときだけ狭い幅で分割し_明示改行はどちらでも保つ() {
        Rect narrow = new Rect(0, 0, 23, 40);

        assertEquals(List.of("承認", "申請"), texts(place(label("承認\n申請", false, narrow))));
        assertEquals(List.of("承", "認", "申", "請"), texts(place(label("承認\n申請", true, narrow))));
        // 幅が行の送り幅 (24) と同じなら、折り返しが有効でも分割しない。
        assertEquals(List.of("承認", "申請"), texts(place(label("承認\n申請", true, new Rect(0, 0, 24, 40)))));
    }

    @Test
    void 幅が送り幅と同じなら収まり_狭いと分割する() {
        assertEquals(List.of("承認"), texts(place(label("承認", true, new Rect(0, 0, 24, 40)))));
        assertEquals(List.of("承", "認"), texts(place(label("承認", true, new Rect(0, 0, 23.999, 40)))));
        // 単独でも超える文字は 1 行に置いて必ず先に進む (幅 5 < 全角 12)。
        assertEquals(List.of("承", "認", "申", "請"), texts(place(label("承認申請", true, new Rect(0, 0, 5, 40)))));
        // 空白も他の文字と同じに扱い、削除しない。"A " は 12 で収まり、"A A" は 18 > 17 で最後の A の前で改行する。
        assertEquals(List.of("A ", "A"), texts(place(label("A A", true, new Rect(0, 0, 17, 40)))));
    }

    @Test
    void 連続改行と末尾改行と空白を保持し_補助文字を分断しない() {
        assertEquals(List.of("a", "", "b", ""), texts(place(label("a\n\nb\n", false, INSIDE))));
        assertEquals(List.of("a", "b", "c"), texts(place(label("a\r\nb\rc", false, INSIDE))));
        assertEquals(List.of("", ""), texts(place(label("\n", false, INSIDE))));
        assertEquals(List.of("", "a"), texts(place(label("\na", false, INSIDE))));
        assertEquals(List.of(" a b "), texts(place(label(" a b ", false, INSIDE))));
        // 𠮷 (U+20BB7) はサロゲートペア。幅 12 なら各文字が 1 行で、ペアの途中で分断しない。
        assertEquals(List.of("𠮷", "野", "家"), texts(place(label("𠮷野家", true, new Rect(0, 0, 12, 40)))));
        assertEquals(List.of("𠮷", "野", "家"), texts(place(label("𠮷野家", true, new Rect(0, 0, 5, 40)))));

        // 分割した行を連結すると元の各段落に戻る (段落ごとに少なくとも 1 行を消費する)。
        // 幅 13 では全角 (12) が 1 文字ずつ、"A " と "B " (12) が収まり、次の文字で改行する。
        String text = "承認申請\n𠮷野家\nA B C\n";
        List<String> lines = texts(place(label(text, true, new Rect(0, 0, 13, 40))));
        assertEquals(List.of("承", "認", "申", "請", "𠮷", "野", "家", "A ", "B ", "C", ""), lines);
        List<String> paragraphs = List.of(text.split("\n", -1));
        int index = 0;
        for (String paragraph : paragraphs) {
            StringBuilder restored = new StringBuilder(lines.get(index++));
            while (restored.length() < paragraph.length()) {
                restored.append(lines.get(index++));
            }
            assertEquals(paragraph, restored.toString());
        }
        assertEquals(index, lines.size());
    }

    @Test
    void 整列は水平3種と垂直3種で計算通り() {
        String text = "承認\n申請\n却下";
        for (HorizontalAlignment horizontal : HorizontalAlignment.values()) {
            for (VerticalAlignment vertical : VerticalAlignment.values()) {
                PlacedLabel label = place(label(text, 12, 1, false, INSIDE, horizontal, vertical));
                String name = horizontal + "/" + vertical;
                double x = switch (horizontal) {
                    case LEFT -> 100;
                    case CENTER -> 100 + (120 - 24) / 2;
                    case RIGHT -> 100 + 120 - 24;
                };
                double firstTop = switch (vertical) {
                    case TOP -> 100;
                    case CENTER -> 100 + (40 - 36) / 2;
                    case BOTTOM -> 100 + 40 - 36;
                };
                assertEquals(List.of("承認", "申請", "却下"), texts(label), name);
                for (int i = 0; i < 3; i++) {
                    assertEquals(x, startX(label, i), EPSILON, name);
                    assertEquals(firstTop + i * 12 + ASCENT_12, baseline(label, i), EPSILON, name);
                }
            }
        }
        // 行ごとに送り幅が違う ("承認" は 24、"A" は 6)。RIGHT は右端で揃え、ベースラインは行ごとに一定間隔。
        PlacedLabel mixed = place(label("承認\nA", 12, 1, false, INSIDE, HorizontalAlignment.RIGHT, VerticalAlignment.TOP));
        assertEquals(List.of(196.0, 214.0), List.of(startX(mixed, 0), startX(mixed, 1)));
        assertEquals(12, baseline(mixed, 1) - baseline(mixed, 0), EPSILON);
    }

    @Test
    void 領域を超えても全文を返し_診断は0件() {
        // 5 行 × 12 = 60 > 高さ 40。CENTER なら先頭行ボックスの上端は 100 + (40 − 60) / 2 = 90、最終行の下端は 150。
        PlacedLabel tall = place(label("一\n二\n三\n四\n五", 12, 1, false, INSIDE, HorizontalAlignment.CENTER,
                VerticalAlignment.CENTER));
        assertEquals(5, tall.lines().size());
        assertEquals(90 + ASCENT_12, baseline(tall, 0), EPSILON);
        assertEquals(90 + 4 * 12 + ASCENT_12, baseline(tall, 4), EPSILON);
        assertTrue(tall.ink().y() < 100 && tall.ink().bottom() > 140);

        // 1 行 72 > 幅 40。LEFT / CENTER / RIGHT ではみ出し方が変わり、位置を戻さない。
        Rect narrow = new Rect(0, 0, 40, 40);
        String wide = "承認申請却下";
        assertEquals(100, startX(place(label(wide, 12, 1, false, narrow, HorizontalAlignment.LEFT, VerticalAlignment.TOP)), 0), EPSILON);
        assertEquals(84, startX(place(label(wide, 12, 1, false, narrow, HorizontalAlignment.CENTER, VerticalAlignment.TOP)), 0), EPSILON);
        assertEquals(68, startX(place(label(wide, 12, 1, false, narrow, HorizontalAlignment.RIGHT, VerticalAlignment.TOP)), 0), EPSILON);
        assertEquals(List.of(wide), texts(place(label(wide, 12, 1, false, narrow, HorizontalAlignment.RIGHT, VerticalAlignment.TOP))));
    }

    @Test
    void フォントサイズで再計測し_行高倍率はベースライン間隔に反映される() {
        PlacedLabel s12 = place(label("あ", 12, 1, false, INSIDE, HorizontalAlignment.CENTER, VerticalAlignment.TOP));
        PlacedLabel s24 = place(label("あ", 24, 1, false, INSIDE, HorizontalAlignment.CENTER, VerticalAlignment.TOP));
        assertEquals(100 + (120 - 12) / 2, startX(s12, 0), EPSILON);
        assertEquals(100 + (120 - 24) / 2, startX(s24, 0), EPSILON);
        assertEquals(100 + ASCENT_12, baseline(s12, 0), EPSILON);
        assertEquals(100 + 2 * ASCENT_12, baseline(s24, 0), EPSILON);
        assertInk(new Rect(154 + 1.25, 100 + ASCENT_12 - 9.46875, 9.4375, 9.875), s12.ink());
        assertInk(new Rect(148 + 2.5, 100 + 2 * ASCENT_12 - 18.9375, 18.890625, 19.734375), s24.ink());

        // 行高倍率 1: 行の高さ 12 = 上昇量 + 下降量。ベースライン間隔は 12。
        PlacedLabel lh1 = place(label("あ\nあ", 12, 1, false, INSIDE));
        assertEquals(100 + ASCENT_12, baseline(lh1, 0), EPSILON);
        assertEquals(12, baseline(lh1, 1) - baseline(lh1, 0), EPSILON);
        // 行高倍率 1.5: 行の高さ 18。余った 6 を上下に等分し、先頭のベースラインは +3。間隔は 18。
        PlacedLabel lh15 = place(label("あ\nあ", 12, 1.5, false, INSIDE));
        assertEquals(100 + 3 + ASCENT_12, baseline(lh15, 0), EPSILON);
        assertEquals(18, baseline(lh15, 1) - baseline(lh15, 0), EPSILON);
        // 実描画領域は全行のインクを囲む (2 行分なので高さは 12 + 9.875)。
        assertInk(new Rect(100 + 1.25, 100 + ASCENT_12 - 9.46875, 9.4375, 12 + 9.875), lh1.ink());
        assertInk(new Rect(100 + 1.25, 100 + 3 + ASCENT_12 - 9.46875, 9.4375, 18 + 9.875), lh15.ink());
    }

    @Test
    void 空白を含む行で送り幅と実描画領域を区別する() {
        // "A " の送り幅は 12 (末尾の空白が寄与)。RIGHT なので開始X は 100 + 120 − 12。インクは A だけで右端は 213.75。
        PlacedLabel trailing = place(label("A ", 12, 1, false, INSIDE, HorizontalAlignment.RIGHT, VerticalAlignment.TOP));
        assertEquals(208, startX(trailing, 0), EPSILON);
        assertInk(new Rect(208 + 0.25, 100 + ASCENT_12 - 9.015625, 5.5, 8.40625), trailing.ink());
        assertTrue(trailing.ink().right() < startX(trailing, 0) + 12);

        // " A" の送り幅も 12。インクは空白の 6 の後から始まる。
        PlacedLabel leading = place(label(" A", 12, 1, false, INSIDE, HorizontalAlignment.LEFT, VerticalAlignment.TOP));
        assertEquals(100, startX(leading, 0), EPSILON);
        assertInk(new Rect(106.25, 100 + ASCENT_12 - 9.015625, 5.5, 8.40625), leading.ink());

        // 空白だけの行は行高に数え、インクの集約から外す。
        PlacedLabel blank = place(label("あ\n \n", 12, 1, false, INSIDE));
        assertEquals(3, blank.lines().size());
        assertEquals(List.of("あ", " ", ""), texts(blank));
        assertInk(new Rect(101.25, 100 + ASCENT_12 - 9.46875, 9.4375, 9.875), blank.ink());
    }

    @Test
    void 空文字と空白だけのラベルはインクを持たない() {
        PlacedLabel empty = place(label("", 12, 1, false, INSIDE, HorizontalAlignment.CENTER, VerticalAlignment.CENTER));
        assertEquals(List.of(""), texts(empty));
        assertNull(empty.ink());
        assertEquals(INSIDE_ABSOLUTE, empty.area());
        assertEquals(160, startX(empty, 0), EPSILON);
        assertEquals(100 + (40 - 12) / 2 + ASCENT_12, baseline(empty, 0), EPSILON);

        PlacedLabel blank = place(label(" \n　", true, INSIDE));
        assertEquals(List.of(" ", "　"), texts(blank));
        assertNull(blank.ink());
    }

    @Test
    void ラベルの値が0以下だとINVALID_SIZEで_その図形だけ配置しない() {
        LayoutResult result = layout(engine, List.of(
                shape("font", CENTER, label("あ", 0, 1, false, INSIDE, HorizontalAlignment.LEFT, VerticalAlignment.TOP)),
                shape("line", CENTER, label("あ", 12, 0, false, INSIDE, HorizontalAlignment.LEFT, VerticalAlignment.TOP)),
                shape("width", CENTER, label("あ", 12, 1, false, new Rect(0, 0, 0, 40), HorizontalAlignment.LEFT,
                        VerticalAlignment.TOP)),
                shape("height", CENTER, label("あ", 12, 1, false, new Rect(0, 0, 120, 0), HorizontalAlignment.LEFT,
                        VerticalAlignment.TOP)),
                shape("other", CENTER, null)), List.of());

        assertEquals(List.of("INVALID_SIZE:font", "INVALID_SIZE:height", "INVALID_SIZE:line", "INVALID_SIZE:width"),
                codes(result));
        assertEquals(List.of("other"), result.shapes().stream().map(PlacedShape::id).toList());
        assertTrue(result.diagnostics().get(0).message().contains("フォントサイズ 0.0"));
        assertTrue(result.diagnostics().get(1).message().contains("高さ 0.0"));
        assertTrue(result.diagnostics().get(2).message().contains("行高倍率 0.0"));
        assertTrue(result.diagnostics().get(3).message().contains("幅 0.0"));
    }

    @Test
    void ラベルの座標や行の位置が有限でないときはUNREPRESENTABLE_COORDINATE() {
        // 本体は有限 (1e308 ± 40 は 1e308 に等しい) だが、配置領域の原点が本体から離れて無限大になる。
        ShapeSpec far = shape("far", new LayoutPosition.Absolute(new Point(1e308, 0)),
                label("あ", 12, 1, false, new Rect(1e308, 0, 120, 40), HorizontalAlignment.LEFT, VerticalAlignment.TOP));
        // 行の高さ 1e200 × 1e200 がオーバーフローする。
        ShapeSpec huge = shape("huge", CENTER,
                label("あ", 1e200, 1e200, false, INSIDE, HorizontalAlignment.LEFT, VerticalAlignment.TOP));

        LayoutResult result = layout(engine, List.of(far, huge), List.of());

        assertEquals(List.of("UNREPRESENTABLE_COORDINATE:far", "UNREPRESENTABLE_COORDINATE:huge"), codes(result));
        assertTrue(result.shapes().isEmpty());
    }

    @Test
    void 同梱フォントを読めないときはFONT_UNAVAILABLEで_ラベルのない図形は配置する() {
        int[] calls = {0};
        LayoutEngine broken = new LayoutEngine(() -> {
            calls[0]++;
            throw new FontUnavailableException("資源 /fonts/ipag.ttf がクラスパスに見つからない");
        });
        List<EdgeSpec> edges = List.of(new EdgeSpec("e", "a", "c", null, null, RoutingMode.AUTO, List.of()));

        LayoutResult result = layout(broken, List.of(
                shape("a", CENTER, bottom("開始")),
                shape("b", CENTER, top("終了")),
                shape("c", CENTER, null)), edges);

        assertEquals(List.of("FONT_UNAVAILABLE:a", "FONT_UNAVAILABLE:b", "UNKNOWN_SHAPE:e"), codes(result));
        assertEquals(List.of("c"), result.shapes().stream().map(PlacedShape::id).toList());
        assertEquals(new Rect(100, 100, 40, 40), placed(result, "c").bounds());
        assertTrue(result.diagnostics().get(0).message().contains("資源 /fonts/ipag.ttf がクラスパスに見つからない"));
        assertEquals("FONT_UNAVAILABLE　", result.diagnostics().get(0).display().substring(0, "FONT_UNAVAILABLE　".length()));
        // 1 回の配置で読み込みは 1 回だけ (図形ごとに試みない)。
        assertEquals(1, calls[0]);
    }

    @Test
    void ラベルのない図形だけならフォントを読み込まない() {
        int[] calls = {0};
        LayoutEngine never = new LayoutEngine(() -> {
            calls[0]++;
            throw new FontUnavailableException("使われない");
        });

        LayoutResult result = layout(never, List.of(shape("a", CENTER, null),
                shape("b", new LayoutPosition.Absolute(new Point(300, 120)), null)),
                List.of(new EdgeSpec("e", "a", "b", Side.EAST, Side.WEST, RoutingMode.FIXED, List.of())));

        assertFalse(result.hasDiagnostics());
        assertEquals(2, result.shapes().size());
        assertEquals(1, result.edges().size());
        assertEquals(0, calls[0]);
    }

    @Test
    void 壊れたフォントを別のフォントで代替しない() {
        byte[] broken = "this is not a TrueType font".getBytes(StandardCharsets.UTF_8);
        LayoutEngine corrupt = new LayoutEngine(
                () -> BundledFont.load(new ByteArrayInputStream(broken), "broken.ttf"));

        LayoutResult result = layout(corrupt, List.of(shape("s", CENTER, bottom("開始"))), List.of());

        assertEquals(List.of("FONT_UNAVAILABLE:s"), codes(result));
        assertTrue(result.shapes().isEmpty());
        assertTrue(result.diagnostics().get(0).message().contains("broken.ttf"), result.diagnostics().get(0).message());
    }

    @Test
    void 診断の優先順は図形本体と同じで_ラベルは本体の寸法より後に調べる() {
        // 本体の寸法が 0 なら本体の INVALID_SIZE が先 (1 図形 1 診断)。
        LayoutResult bodyFirst = layout(engine, List.of(new ShapeSpec("s", null, CENTER, ShapeKind.CIRCLE,
                new LayoutSize(0, 40), label("あ", 0, 1, false, INSIDE, HorizontalAlignment.LEFT, VerticalAlignment.TOP))),
                List.of());
        assertEquals(List.of("INVALID_SIZE:s"), codes(bodyFirst));
        assertTrue(bodyFirst.diagnostics().get(0).message().startsWith("寸法は 0 より大きい"));

        // 親不明はラベルの値より先。
        LayoutResult parentFirst = layout(engine, List.of(new ShapeSpec("s", "nowhere", new LayoutPosition.Grid(1, 1),
                ShapeKind.CIRCLE, BODY, label("あ", 0, 1, false, INSIDE, HorizontalAlignment.LEFT, VerticalAlignment.TOP))),
                List.of());
        assertEquals(List.of("UNKNOWN_PARENT:s"), codes(parentFirst));
    }
}
