package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 辺ラベル配置の入力・配置パターン・結果・警告の型の構築時検査と不変性。配置の振る舞いは {@link EdgeLabelLayoutTest}。 */
class EdgeLabelSpecTest {

    private static final List<Point> ROUTE = List.of(new Point(0, 0), new Point(100, 0));

    private static EdgeLabelSpec spec(String edgeId, List<Point> route, String text, double fontSize,
                                      double lineHeight, Double wrapWidth, EdgeLabelPattern pattern) {
        return new EdgeLabelSpec(edgeId, route, text, fontSize, lineHeight, wrapWidth, pattern);
    }

    private static EdgeLabelSpec spec(String text, Double wrapWidth) {
        return spec("e", ROUTE, text, 12, 1, wrapWidth, EdgeLabelPattern.DEFAULT);
    }

    private static PlacedEdgeLabel placed() {
        return new PlacedEdgeLabel(0, new Segment(new Point(0, 0), new Point(100, 0)), new Rect(0, -16, 24, 12),
                List.of(new LabelLine("承認", new Point(38, -5.44140625))), null);
    }

    @Test
    void 入力のnull_空白のID_2点未満の点列_0以下や非有限の値を拒否する() {
        assertThrows(NullPointerException.class, () -> spec(null, ROUTE, "あ", 12, 1, null, EdgeLabelPattern.DEFAULT));
        assertThrows(IllegalArgumentException.class, () -> spec(" ", ROUTE, "あ", 12, 1, null, EdgeLabelPattern.DEFAULT));
        assertThrows(NullPointerException.class, () -> spec("e", null, "あ", 12, 1, null, EdgeLabelPattern.DEFAULT));
        assertThrows(NullPointerException.class, () -> spec("e", Arrays.asList(new Point(0, 0), null), "あ", 12, 1, null,
                EdgeLabelPattern.DEFAULT));
        assertThrows(IllegalArgumentException.class,
                () -> spec("e", List.of(new Point(0, 0)), "あ", 12, 1, null, EdgeLabelPattern.DEFAULT));
        assertThrows(IllegalArgumentException.class,
                () -> spec("e", List.of(), "あ", 12, 1, null, EdgeLabelPattern.DEFAULT));
        assertThrows(NullPointerException.class, () -> spec("e", ROUTE, null, 12, 1, null, EdgeLabelPattern.DEFAULT));
        assertThrows(NullPointerException.class, () -> spec("e", ROUTE, "あ", 12, 1, null, null));

        for (double bad : new double[] {0, -1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> spec("e", ROUTE, "あ", bad, 1, null, EdgeLabelPattern.DEFAULT),
                    "fontSize " + bad);
            assertThrows(IllegalArgumentException.class, () -> spec("e", ROUTE, "あ", 12, bad, null, EdgeLabelPattern.DEFAULT),
                    "lineHeight " + bad);
            assertThrows(IllegalArgumentException.class, () -> spec("e", ROUTE, "あ", 12, 1, bad, EdgeLabelPattern.DEFAULT),
                    "wrapWidth " + bad);
        }
        // 0 以下のフォントサイズは図形ラベル (LabelSpec) では INVALID_SIZE になるが、辺ラベルでは構築時に拒否する。
        assertDoesNotThrow(() -> new LabelSpec("あ", 0, 1, false, new Rect(0, 0, 120, 40),
                HorizontalAlignment.LEFT, VerticalAlignment.TOP));

        // 空文字と折返しなし (null) は受理する。
        assertDoesNotThrow(() -> spec("", null));
        assertDoesNotThrow(() -> spec("あ", 24.0));
    }

    @Test
    void 点列は不変コピーで_元のリストを後から変えても影響しない() {
        List<Point> mutable = new ArrayList<>();
        mutable.add(new Point(0, 0));
        mutable.add(new Point(100, 0));
        EdgeLabelSpec spec = spec("e", mutable, "あ", 12, 1, null, EdgeLabelPattern.DEFAULT);
        mutable.clear();

        assertEquals(List.of(new Point(0, 0), new Point(100, 0)), spec.route());
        assertThrows(UnsupportedOperationException.class, () -> spec.route().clear());
        assertEquals("e", spec.edgeId());
        assertNull(spec.wrapWidth());
    }

    @Test
    void 配置パターンの既定はAUTO_上_右_間隔4で_負や非有限の間隔とnullを拒否する() {
        assertEquals(new EdgeLabelPattern(EdgeLabelPattern.Selection.AUTO, EdgeLabelPattern.Horizontal.ABOVE,
                EdgeLabelPattern.Vertical.RIGHT, 4.0), EdgeLabelPattern.DEFAULT);
        assertEquals(4.0, EdgeLabelPattern.DEFAULT_GAP);

        assertThrows(NullPointerException.class,
                () -> new EdgeLabelPattern(null, EdgeLabelPattern.Horizontal.ABOVE, EdgeLabelPattern.Vertical.RIGHT, 4));
        assertThrows(NullPointerException.class,
                () -> new EdgeLabelPattern(EdgeLabelPattern.Selection.AUTO, null, EdgeLabelPattern.Vertical.RIGHT, 4));
        assertThrows(NullPointerException.class,
                () -> new EdgeLabelPattern(EdgeLabelPattern.Selection.AUTO, EdgeLabelPattern.Horizontal.ABOVE, null, 4));
        assertThrows(IllegalArgumentException.class,
                () -> new EdgeLabelPattern(EdgeLabelPattern.Selection.AUTO, EdgeLabelPattern.Horizontal.ABOVE,
                        EdgeLabelPattern.Vertical.RIGHT, -0.5));
        assertThrows(IllegalArgumentException.class,
                () -> new EdgeLabelPattern(EdgeLabelPattern.Selection.AUTO, EdgeLabelPattern.Horizontal.ABOVE,
                        EdgeLabelPattern.Vertical.RIGHT, Double.NaN));
        // 間隔 0 は配線に触れる配置として許す。
        assertDoesNotThrow(() -> new EdgeLabelPattern(EdgeLabelPattern.Selection.AUTO, EdgeLabelPattern.Horizontal.ABOVE,
                EdgeLabelPattern.Vertical.RIGHT, 0));
    }

    @Test
    void 列挙値は選択3種_水平2種_垂直2種_警告3種() {
        assertEquals(List.of("AUTO", "FIRST", "LAST"), names(EdgeLabelPattern.Selection.values()));
        assertEquals(List.of("ABOVE", "BELOW"), names(EdgeLabelPattern.Horizontal.values()));
        assertEquals(List.of("RIGHT", "LEFT"), names(EdgeLabelPattern.Vertical.values()));
        assertEquals(List.of("EDGE_LABEL_DIAGONAL_SEGMENT", "EDGE_LABEL_INSUFFICIENT_SPACE", "EDGE_LABEL_NO_USABLE_SEGMENT"),
                names(EdgeLabelWarningCode.values()));
    }

    @Test
    void 配置済み辺ラベルはnullと空の行リストと負の索引を拒否する() {
        List<LabelLine> lines = List.of(new LabelLine("承認", new Point(0, 0)));

        assertThrows(IllegalArgumentException.class, () -> new PlacedEdgeLabel(-1, new Segment(new Point(0, 0), new Point(1, 0)),
                new Rect(0, 0, 1, 1), lines, null));
        assertThrows(NullPointerException.class, () -> new PlacedEdgeLabel(0, null, new Rect(0, 0, 1, 1), lines, null));
        assertThrows(NullPointerException.class, () -> new PlacedEdgeLabel(0, new Segment(new Point(0, 0), new Point(1, 0)),
                null, lines, null));
        assertThrows(NullPointerException.class, () -> new PlacedEdgeLabel(0, new Segment(new Point(0, 0), new Point(1, 0)),
                new Rect(0, 0, 1, 1), null, null));
        assertThrows(NullPointerException.class, () -> new PlacedEdgeLabel(0, new Segment(new Point(0, 0), new Point(1, 0)),
                new Rect(0, 0, 1, 1), Arrays.asList(lines.get(0), null), null));
        assertThrows(IllegalArgumentException.class, () -> new PlacedEdgeLabel(0, new Segment(new Point(0, 0), new Point(1, 0)),
                new Rect(0, 0, 1, 1), List.of(), null));

        List<LabelLine> mutable = new ArrayList<>(lines);
        PlacedEdgeLabel placed = new PlacedEdgeLabel(0, new Segment(new Point(0, 0), new Point(1, 0)),
                new Rect(0, 0, 1, 1), mutable, null);
        mutable.clear();
        assertEquals(1, placed.lines().size());
        assertThrows(UnsupportedOperationException.class, () -> placed.lines().clear());
        assertNull(placed.ink());
    }

    @Test
    void 結果は配置の有無と警告_不成立の組合せを検査する() {
        PlacedEdgeLabel placed = placed();
        EdgeLabelWarning noSegment = new EdgeLabelWarning(EdgeLabelWarningCode.EDGE_LABEL_NO_USABLE_SEGMENT, "e", "線分がない");
        EdgeLabelWarning short_ = new EdgeLabelWarning(EdgeLabelWarningCode.EDGE_LABEL_INSUFFICIENT_SPACE, "e", "足りない");
        LayoutDiagnostic fontFailure = new LayoutDiagnostic(LayoutDiagnosticCode.FONT_UNAVAILABLE, "e", "フォルト");

        assertDoesNotThrow(() -> new EdgeLabelResult("e", placed, List.of(), null));
        assertDoesNotThrow(() -> new EdgeLabelResult("e", placed, List.of(short_), null));
        assertDoesNotThrow(() -> new EdgeLabelResult("e", null, List.of(noSegment), null));
        assertDoesNotThrow(() -> new EdgeLabelResult("e", null, List.of(), fontFailure));

        // 配置していないのに理由がない。
        assertThrows(IllegalArgumentException.class, () -> new EdgeLabelResult("e", null, List.of(), null));
        assertThrows(IllegalArgumentException.class, () -> new EdgeLabelResult("e", null, List.of(short_), null));
        // 不成立や「線分がない」のときに配置している。
        assertThrows(IllegalArgumentException.class, () -> new EdgeLabelResult("e", placed, List.of(), fontFailure));
        assertThrows(IllegalArgumentException.class, () -> new EdgeLabelResult("e", placed, List.of(noSegment), null));
        // 対象 ID は結果の辺 ID と一致する。
        assertThrows(IllegalArgumentException.class,
                () -> new EdgeLabelResult("e", null, List.of(new EdgeLabelWarning(
                        EdgeLabelWarningCode.EDGE_LABEL_NO_USABLE_SEGMENT, "x", "線分がない")), null));
        assertThrows(IllegalArgumentException.class,
                () -> new EdgeLabelResult("e", null, List.of(), new LayoutDiagnostic(LayoutDiagnosticCode.FONT_UNAVAILABLE, "x", "フォント")));
        assertThrows(IllegalArgumentException.class, () -> new EdgeLabelResult(" ", placed, List.of(), null));
        assertThrows(NullPointerException.class, () -> new EdgeLabelResult("e", placed, null, null));
        assertThrows(NullPointerException.class, () -> new EdgeLabelResult("e", placed, Arrays.asList(short_, null), null));

        List<EdgeLabelWarning> mutable = new ArrayList<>();
        mutable.add(short_);
        EdgeLabelResult result = new EdgeLabelResult("e", placed, mutable, null);
        mutable.clear();
        assertEquals(1, result.warnings().size());
        assertThrows(UnsupportedOperationException.class, () -> result.warnings().clear());
        assertTrue(result.isPlaced());
        assertTrue(result.hasWarnings());
        assertNull(result.failure());
        EdgeLabelResult unplaced = new EdgeLabelResult("e", null, List.of(noSegment), null);
        assertTrue(!unplaced.isPlaced());
        assertTrue(!new EdgeLabelResult("e", placed, List.of(), null).hasWarnings());
    }

    @Test
    void 警告はnullと空白を拒否し_表示はコードと辺IDと文言をつなぐ() {
        assertThrows(NullPointerException.class,
                () -> new EdgeLabelWarning(null, "e", "文言"));
        assertThrows(IllegalArgumentException.class,
                () -> new EdgeLabelWarning(EdgeLabelWarningCode.EDGE_LABEL_INSUFFICIENT_SPACE, " ", "文言"));
        assertThrows(IllegalArgumentException.class,
                () -> new EdgeLabelWarning(EdgeLabelWarningCode.EDGE_LABEL_INSUFFICIENT_SPACE, "e", " "));

        EdgeLabelWarning warning = new EdgeLabelWarning(EdgeLabelWarningCode.EDGE_LABEL_INSUFFICIENT_SPACE, "e", "足りない");
        assertEquals("EDGE_LABEL_INSUFFICIENT_SPACE　[e]　足りない", warning.display());
    }

    private static List<String> names(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).toList();
    }
}
