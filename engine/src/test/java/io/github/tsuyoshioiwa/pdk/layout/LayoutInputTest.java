package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LayoutInputTest {

    private static final LayoutPosition.Grid GRID = new LayoutPosition.Grid(1, 1);
    private static final LayoutSize SIZE = new LayoutSize(10, 10);

    @Test
    void 空白のIDとnullを拒否する() {
        assertThrows(IllegalArgumentException.class,
                () -> new ContainerSpec(" ", null, GRID, SIZE));
        assertThrows(IllegalArgumentException.class,
                () -> new ContainerSpec("c", " ", GRID, SIZE));
        assertThrows(IllegalArgumentException.class,
                () -> new ShapeSpec(" ", null, GRID, ShapeKind.RECTANGLE, SIZE));
        assertThrows(NullPointerException.class,
                () -> new ShapeSpec("c", null, null, ShapeKind.RECTANGLE, SIZE));
        assertThrows(NullPointerException.class,
                () -> new ShapeSpec("c", null, GRID, null, SIZE));
        assertThrows(NullPointerException.class,
                () -> new ContainerSpec("c", null, GRID, null));
        assertThrows(NullPointerException.class, () -> new LayoutPosition.Absolute(null));
    }

    @Test
    void 寸法の非有限値を拒否する() {
        assertThrows(IllegalArgumentException.class, () -> new LayoutSize(Double.NaN, 10));
        assertThrows(IllegalArgumentException.class, () -> new LayoutSize(10, Double.POSITIVE_INFINITY));
        assertDoesNotThrow(() -> new LayoutSize(0, -1));
    }

    @Test
    void 絶対位置に基準コンテナは指定できない() {
        assertThrows(IllegalArgumentException.class,
                () -> new PointSpec("lane", new LayoutPosition.Absolute(new Point(1, 1))));
        assertThrows(IllegalArgumentException.class, () -> new PointSpec(" ", GRID));
        assertDoesNotThrow(() -> new PointSpec(null, new LayoutPosition.Absolute(new Point(1, 1))));
        assertDoesNotThrow(() -> new PointSpec("lane", GRID));
    }

    @Test
    void AUTOは点列を持てない() {
        assertThrows(IllegalArgumentException.class, () -> new EdgeSpec("e", "a", "b", null, null,
                RoutingMode.AUTO, List.of(new PointSpec(null, GRID))));
        assertDoesNotThrow(() -> new EdgeSpec("e", "a", "b", null, null, RoutingMode.VIA, List.of()));
        assertDoesNotThrow(() -> new EdgeSpec("e", "a", "b", null, null, RoutingMode.FIXED, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new EdgeSpec("e", " ", "b", null, null,
                RoutingMode.AUTO, List.of()));
        assertThrows(NullPointerException.class,
                () -> new EdgeSpec("e", "a", "b", null, null, null, List.of()));
    }

    @Test
    void 入力のリストは不変コピーで_null要素を拒否する() {
        List<ShapeSpec> shapes = new ArrayList<>();
        shapes.add(new ShapeSpec("a", null, GRID, ShapeKind.RECTANGLE, SIZE));
        LayoutInput input = new LayoutInput(List.of(), shapes, List.of());
        shapes.clear();

        assertEquals(1, input.shapes().size());
        assertThrows(UnsupportedOperationException.class, () -> input.shapes().clear());
        assertThrows(NullPointerException.class, () -> new LayoutInput(null, List.of(), List.of()));
        assertThrows(NullPointerException.class, () -> new LayoutInput(List.of(), listWithNull(), List.of()));
    }

    @Test
    void 辺の点列と結果のリストも不変コピーにする() {
        List<PointSpec> points = new ArrayList<>();
        points.add(new PointSpec(null, GRID));
        EdgeSpec edge = new EdgeSpec("e", "a", "a", Side.NORTH, Side.SOUTH, RoutingMode.VIA, points);
        points.clear();
        assertEquals(1, edge.points().size());

        LayoutResult result = new LayoutResult(
                List.of(new PlacedContainer("c", null, new Rect(0, 0, 1, 1))),
                List.of(new PlacedShape("a", null, new Rect(0, 0, 1, 1), ShapeKind.RECTANGLE)),
                List.of(new PlacedEdge("e", "a", "a", new ConnectionPoint(new Point(0, 0), Side.NORTH),
                        new ConnectionPoint(new Point(0, 0), Side.SOUTH), RoutingMode.VIA,
                        new ArrayList<>(List.of(new Point(0, 0))))),
                List.of(new LayoutDiagnostic(LayoutDiagnosticCode.UNKNOWN_FRAME, "e", "基準が不明")));
        assertThrows(UnsupportedOperationException.class, () -> result.edges().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.edges().get(0).points().add(new Point(1, 1)));
        assertThrows(UnsupportedOperationException.class, () -> result.containers().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.shapes().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.diagnostics().clear());
    }

    @Test
    void 診断と配置結果の空白とnullを拒否する() {
        assertThrows(IllegalArgumentException.class,
                () -> new LayoutDiagnostic(LayoutDiagnosticCode.DUPLICATE_ID, " ", "文言"));
        assertThrows(IllegalArgumentException.class,
                () -> new LayoutDiagnostic(LayoutDiagnosticCode.DUPLICATE_ID, "x", " "));
        assertThrows(NullPointerException.class,
                () -> new LayoutDiagnostic(null, "x", "文言"));
        assertThrows(IllegalArgumentException.class, () -> new PlacedShape(" ", null, new Rect(0, 0, 1, 1),
                ShapeKind.RECTANGLE));
        assertThrows(IllegalArgumentException.class,
                () -> new PlacedEdge("e", " ", "a", new ConnectionPoint(new Point(0, 0), Side.NORTH),
                        new ConnectionPoint(new Point(0, 0), Side.SOUTH), RoutingMode.AUTO, List.of()));
        assertThrows(NullPointerException.class,
                () -> new PlacedContainer("c", null, null));
    }

    @Test
    void 診断はコードと対象IDと文言を全角空白でつなぐ() {
        LayoutDiagnostic diagnostic = new LayoutDiagnostic(LayoutDiagnosticCode.INVALID_SIZE, "task", "寸法が 0");

        assertEquals("INVALID_SIZE　[task]　寸法が 0", diagnostic.display());
    }

    @Test
    void 列挙の値は設計の3方式と3形状() {
        assertEquals(3, RoutingMode.values().length);
        assertEquals(3, ShapeKind.values().length);
        assertEquals(20.0, LayoutEngine.GRID);
    }

    private static List<ShapeSpec> listWithNull() {
        List<ShapeSpec> list = new ArrayList<>();
        list.add(new ShapeSpec("a", null, GRID, ShapeKind.RECTANGLE, SIZE));
        list.add(null);
        return list;
    }
}
