package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LayoutEngineTest {

    private final LayoutEngine engine = new LayoutEngine();

    /** 13-layout-design.md §3 の例 (出現ID、型、寸法は同じ)。 */
    private static LayoutInput example() {
        return new LayoutInput(
                List.of(
                        new ContainerSpec("shop", null, new LayoutPosition.Absolute(new Point(100, 80)),
                                new LayoutSize(900, 600)),
                        new ContainerSpec("upper", "shop", new LayoutPosition.Grid(2, 2), new LayoutSize(800, 200)),
                        new ContainerSpec("lower", "shop", new LayoutPosition.Grid(4, 16), new LayoutSize(760, 200))),
                List.of(
                        new ShapeSpec("first", "upper", new LayoutPosition.Grid(10, 5), ShapeKind.RECTANGLE,
                                new LayoutSize(160, 80)),
                        new ShapeSpec("check", "upper", new LayoutPosition.Grid(21, 5), ShapeKind.DIAMOND,
                                new LayoutSize(80, 80)),
                        new ShapeSpec("retry", "lower", new LayoutPosition.Grid(19, 5), ShapeKind.RECTANGLE,
                                new LayoutSize(160, 80))),
                List.of(
                        new EdgeSpec("proceed", "first", "check", null, null, RoutingMode.AUTO, List.of()),
                        new EdgeSpec("again", "check", "retry", Side.SOUTH, Side.NORTH, RoutingMode.VIA,
                                List.of(new PointSpec("shop", new LayoutPosition.Grid(23, 14))))));
    }

    private static Rect container(LayoutResult result, String id) {
        return result.containers().stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow().bounds();
    }

    private static Rect shape(LayoutResult result, String id) {
        return result.shapes().stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow().bounds();
    }

    private static PlacedEdge edge(LayoutResult result, String id) {
        return result.edges().stream().filter(e -> e.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void 設計書の例は42節の表と同じ座標になる() {
        LayoutResult result = engine.layout(example());

        assertFalse(result.hasDiagnostics());
        assertEquals(new Rect(100, 80, 900, 600), container(result, "shop"));
        assertEquals(new Rect(140, 120, 800, 200), container(result, "upper"));
        assertEquals(new Rect(180, 400, 760, 200), container(result, "lower"));
        assertEquals(new Rect(260, 180, 160, 80), shape(result, "first"));
        assertEquals(new Rect(520, 180, 80, 80), shape(result, "check"));
        assertEquals(new Rect(480, 460, 160, 80), shape(result, "retry"));
    }

    @Test
    void 上段と下段の中心Xは560に揃い_必須通過点は560_360になる() {
        LayoutResult result = engine.layout(example());

        assertEquals(560, shape(result, "check").x() + shape(result, "check").width() / 2);
        assertEquals(560, shape(result, "retry").x() + shape(result, "retry").width() / 2);
        assertEquals(List.of(new Point(560, 360)), edge(result, "again").points());
        assertEquals(RoutingMode.VIA, edge(result, "again").mode());
        assertEquals(List.of(), edge(result, "proceed").points());
    }

    @Test
    void 図形を1つ動かしても他の図形は動かない() {
        LayoutInput base = example();
        LayoutResult before = engine.layout(base);

        LayoutInput moved = new LayoutInput(base.containers(),
                List.of(new ShapeSpec("first", "upper", new LayoutPosition.Grid(5, 7), ShapeKind.RECTANGLE,
                        new LayoutSize(160, 80)), base.shapes().get(1), base.shapes().get(2)),
                base.edges());
        LayoutResult after = engine.layout(moved);

        assertEquals(new Rect(240 - 80, 260 - 40, 160, 80), shape(after, "first"));
        assertEquals(shape(before, "check"), shape(after, "check"));
        assertEquals(shape(before, "retry"), shape(after, "retry"));
    }

    @Test
    void 親を動かすと配下だけ追従し_他の区画と基準の点は動かない() {
        LayoutInput base = example();
        LayoutResult before = engine.layout(base);

        LayoutInput moved = new LayoutInput(
                List.of(base.containers().get(0),
                        new ContainerSpec("upper", "shop", new LayoutPosition.Grid(3, 2), new LayoutSize(800, 200)),
                        base.containers().get(2)),
                base.shapes(), base.edges());
        LayoutResult after = engine.layout(moved);

        assertEquals(new Rect(160, 120, 800, 200), container(after, "upper"));
        assertEquals(new Rect(280, 180, 160, 80), shape(after, "first"));
        assertEquals(new Rect(540, 180, 80, 80), shape(after, "check"));
        assertEquals(container(before, "lower"), container(after, "lower"));
        assertEquals(shape(before, "retry"), shape(after, "retry"));
        assertEquals(edge(before, "again").points(), edge(after, "again").points());
    }

    @Test
    void リストの順序を逆にしても結果は等しい() {
        LayoutInput input = example();

        LayoutResult result = engine.layout(new LayoutInput(reverse(input.containers()), reverse(input.shapes()),
                reverse(input.edges())));

        assertEquals(engine.layout(input), result);
    }

    @Test
    void コンテナを両端に含む辺もリストの順序を逆にしても結果は等しい() {
        LayoutInput input = new LayoutInput(
                List.of(new ContainerSpec("pool", null, new LayoutPosition.Absolute(new Point(100, 100)),
                        new LayoutSize(400, 200)),
                        new ContainerSpec("lane", "pool", new LayoutPosition.Grid(1, 1), new LayoutSize(200, 100))),
                List.of(new ShapeSpec("task", "lane", new LayoutPosition.Grid(5, 2), ShapeKind.RECTANGLE,
                        new LayoutSize(40, 40))),
                List.of(new EdgeSpec("a", "task", "pool", null, null, RoutingMode.AUTO, List.of()),
                        new EdgeSpec("b", "pool", "lane", null, null, RoutingMode.VIA,
                                List.of(new PointSpec("lane", new LayoutPosition.Grid(2, 3))))));

        LayoutResult result = engine.layout(new LayoutInput(reverse(input.containers()), reverse(input.shapes()),
                reverse(input.edges())));

        assertFalse(result.hasDiagnostics());
        assertEquals(2, result.containers().size());
        assertEquals(1, result.shapes().size());
        assertEquals(List.of("a", "b"), result.edges().stream().map(PlacedEdge::id).toList());
        assertEquals(engine.layout(input), result);
    }

    @Test
    void 結果と診断はID順で返す() {
        LayoutResult result = engine.layout(new LayoutInput(
                List.of(new ContainerSpec("z", null, new LayoutPosition.Absolute(new Point(0, 0)),
                        new LayoutSize(10, 10))),
                List.of(new ShapeSpec("b", null, new LayoutPosition.Grid(1, 1), ShapeKind.RECTANGLE,
                        new LayoutSize(10, 10))),
                List.of(new EdgeSpec("a", "b", "b", null, null, RoutingMode.FIXED, List.of()))));

        assertEquals("a", result.edges().get(0).id());
        assertEquals("b", result.shapes().get(0).id());
        assertEquals("z", result.containers().get(0).id());
    }

    @Test
    void 親のない図形のグリッド座標は図の原点が原点になる() {
        LayoutResult result = engine.layout(new LayoutInput(List.of(),
                List.of(new ShapeSpec("task", null, new LayoutPosition.Grid(10, 5), ShapeKind.RECTANGLE,
                        new LayoutSize(160, 80))), List.of()));

        assertEquals(new Rect(200 - 80, 100 - 40, 160, 80), shape(result, "task"));
        assertNull(result.shapes().get(0).parentId());
    }

    @Test
    void 外枠の絶対位置は20の倍数へ丸めない() {
        LayoutResult result = engine.layout(new LayoutInput(
                List.of(new ContainerSpec("frame", null, new LayoutPosition.Absolute(new Point(101.5, 83)),
                        new LayoutSize(900, 600))), List.of(), List.of()));

        assertEquals(new Rect(101.5, 83, 900, 600), container(result, "frame"));
    }

    @Test
    void 負のグリッド座標と最大の整数で有限な結果を返す() {
        LayoutResult result = engine.layout(new LayoutInput(
                List.of(new ContainerSpec("frame", null, new LayoutPosition.Absolute(new Point(1000, 1000)),
                        new LayoutSize(900, 600))),
                List.of(
                        new ShapeSpec("neg", "frame", new LayoutPosition.Grid(-5, -3), ShapeKind.RECTANGLE,
                                new LayoutSize(20, 20)),
                        new ShapeSpec("big", "frame", new LayoutPosition.Grid(Integer.MAX_VALUE, Integer.MAX_VALUE),
                                ShapeKind.RECTANGLE, new LayoutSize(20, 20))),
                List.of(new EdgeSpec("e", "neg", "big", null, null, RoutingMode.FIXED, List.of()))));

        assertFalse(result.hasDiagnostics());
        assertEquals(new Rect(900 - 10, 940 - 10, 20, 20), shape(result, "neg"));
        Rect big = shape(result, "big");
        assertEquals(1000 + LayoutEngine.GRID * Integer.MAX_VALUE - 10, big.x());
        assertEquals(1000 + LayoutEngine.GRID * Integer.MAX_VALUE - 10, big.y());
        assertTrue(Double.isFinite(big.right()) && Double.isFinite(big.bottom()));
    }

    @Test
    void 絶対位置の点と基準なしのグリッドの点を絶対座標に変換する() {
        LayoutResult result = engine.layout(new LayoutInput(List.of(),
                List.of(new ShapeSpec("a", null, new LayoutPosition.Grid(1, 1), ShapeKind.RECTANGLE,
                        new LayoutSize(20, 20))),
                List.of(new EdgeSpec("fixed", "a", "a", null, null, RoutingMode.FIXED, List.of(
                        new PointSpec(null, new LayoutPosition.Absolute(new Point(30.5, 41.25))),
                        new PointSpec(null, new LayoutPosition.Grid(2, 3)))))));

        assertEquals(List.of(new Point(30.5, 41.25), new Point(40, 60)), edge(result, "fixed").points());
    }

    @Test
    void 折れ点のないFIXEDと自分に戻る辺も配置する() {
        LayoutResult result = engine.layout(new LayoutInput(List.of(),
                List.of(new ShapeSpec("a", null, new LayoutPosition.Grid(1, 1), ShapeKind.RECTANGLE,
                        new LayoutSize(20, 20))),
                List.of(new EdgeSpec("loop", "a", "a", Side.EAST, Side.SOUTH, RoutingMode.FIXED, List.of()))));

        assertFalse(result.hasDiagnostics());
        assertEquals("a", edge(result, "loop").sourceId());
        assertEquals("a", edge(result, "loop").targetId());
        assertEquals(List.of(), edge(result, "loop").points());
    }

    @Test
    void 図形と辺は別の名前空間で_同じIDを使える() {
        LayoutResult result = engine.layout(new LayoutInput(List.of(),
                List.of(new ShapeSpec("x", null, new LayoutPosition.Grid(0, 0), ShapeKind.RECTANGLE,
                        new LayoutSize(20, 20))),
                List.of(new EdgeSpec("x", "x", "x", null, null, RoutingMode.AUTO, List.of()))));

        assertFalse(result.hasDiagnostics());
        assertEquals(1, result.shapes().size());
        assertEquals(1, result.edges().size());
    }

    @Test
    void 空の入力は空の結果になる() {
        LayoutResult result = engine.layout(new LayoutInput(List.of(), List.of(), List.of()));

        assertEquals(List.of(), result.containers());
        assertEquals(List.of(), result.shapes());
        assertEquals(List.of(), result.edges());
        assertEquals(List.of(), result.diagnostics());
    }

    private static <T> List<T> reverse(List<T> list) {
        List<T> reversed = new ArrayList<>(list);
        java.util.Collections.reverse(reversed);
        return reversed;
    }
}
