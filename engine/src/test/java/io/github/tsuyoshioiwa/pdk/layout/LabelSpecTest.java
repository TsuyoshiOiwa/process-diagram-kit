package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LabelSpecTest {

    private static final LayoutPosition.Grid GRID = new LayoutPosition.Grid(1, 1);
    private static final LayoutSize SIZE = new LayoutSize(10, 10);
    private static final Rect BOTTOM = new Rect(-40, 48, 120, 40);

    private static LabelSpec label(String text, double fontSize, double lineHeight, boolean wrap, Rect area) {
        return new LabelSpec(text, fontSize, lineHeight, wrap, area, HorizontalAlignment.CENTER, VerticalAlignment.TOP);
    }

    @Test
    void ラベルのnullと非有限値を拒否する() {
        assertThrows(NullPointerException.class, () -> label(null, 12, 1, false, BOTTOM));
        assertThrows(NullPointerException.class, () -> label("a", 12, 1, false, null));
        assertThrows(NullPointerException.class,
                () -> new LabelSpec("a", 12, 1, false, BOTTOM, null, VerticalAlignment.TOP));
        assertThrows(NullPointerException.class,
                () -> new LabelSpec("a", 12, 1, false, BOTTOM, HorizontalAlignment.LEFT, null));
        assertThrows(IllegalArgumentException.class, () -> label("a", Double.NaN, 1, false, BOTTOM));
        assertThrows(IllegalArgumentException.class, () -> label("a", Double.POSITIVE_INFINITY, 1, false, BOTTOM));
        assertThrows(IllegalArgumentException.class, () -> label("a", 12, Double.NEGATIVE_INFINITY, false, BOTTOM));
    }

    @Test
    void 配置領域の負の幅と高さは拒否し_負の原点と0は構築できる() {
        assertThrows(IllegalArgumentException.class, () -> label("a", 12, 1, false, new Rect(0, 0, -1, 40)));
        assertThrows(IllegalArgumentException.class, () -> label("a", 12, 1, false, new Rect(0, 0, 120, -1)));
        // 外部配置のため負の原点は許す (labels.md の bottom と top の例)。
        assertDoesNotThrow(() -> label("a", 12, 1, false, BOTTOM));
        assertDoesNotThrow(() -> label("a", 12, 1, false, new Rect(-40, -48, 120, 40)));
        // 0 以下の値は型は受け入れ、LayoutEngine が INVALID_SIZE として返す (図形の寸法と同じ分け方)。
        assertDoesNotThrow(() -> label("a", 0, 0, false, new Rect(0, 0, 0, 0)));
        assertDoesNotThrow(() -> label("a", -1, -1, true, new Rect(0, 0, 120, 40)));
        assertDoesNotThrow(() -> label("", 12, 1, false, BOTTOM));
    }

    @Test
    void ラベルのない図形と配置済み図形を作れる() {
        ShapeSpec spec = new ShapeSpec("a", null, GRID, ShapeKind.RECTANGLE, SIZE);

        assertNull(spec.label());
        assertEquals(spec, new ShapeSpec("a", null, GRID, ShapeKind.RECTANGLE, SIZE, null));
        assertNull(new PlacedShape("a", null, new Rect(0, 0, 1, 1), ShapeKind.RECTANGLE).label());
    }

    @Test
    void 配置済みラベルと行はnullと空の行リストを拒否する() {
        LabelLine line = new LabelLine("あ", new Point(0, 0));

        assertThrows(NullPointerException.class, () -> new PlacedLabel(null, List.of(line), null));
        assertThrows(NullPointerException.class, () -> new PlacedLabel(BOTTOM, null, null));
        assertThrows(NullPointerException.class, () -> new PlacedLabel(BOTTOM, listWithNull(), null));
        assertThrows(IllegalArgumentException.class, () -> new PlacedLabel(BOTTOM, List.of(), null));
        assertThrows(NullPointerException.class, () -> new LabelLine(null, new Point(0, 0)));
        assertThrows(NullPointerException.class, () -> new LabelLine("あ", null));
    }

    @Test
    void 配置済みラベルの行リストは不変コピーで_インクなしはnullで表す() {
        List<LabelLine> lines = new ArrayList<>();
        lines.add(new LabelLine("あ", new Point(0, 0)));
        PlacedLabel placed = new PlacedLabel(BOTTOM, lines, null);
        lines.clear();

        assertEquals(1, placed.lines().size());
        assertThrows(UnsupportedOperationException.class, () -> placed.lines().clear());
        assertNull(placed.ink());
    }

    @Test
    void 揃えの列挙は水平3種と垂直3種() {
        assertEquals(List.of("LEFT", "CENTER", "RIGHT"),
                java.util.Arrays.stream(HorizontalAlignment.values()).map(Enum::name).toList());
        assertEquals(List.of("TOP", "CENTER", "BOTTOM"),
                java.util.Arrays.stream(VerticalAlignment.values()).map(Enum::name).toList());
    }

    private static List<LabelLine> listWithNull() {
        List<LabelLine> list = new ArrayList<>();
        list.add(new LabelLine("あ", new Point(0, 0)));
        list.add(null);
        return list;
    }
}
