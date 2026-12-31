package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LayoutConnectionTest {

    private final LayoutEngine engine = new LayoutEngine();

    /** 中心 (cx, cy)、寸法 (w, h) の矩形を図の直下に置く。 */
    private static ShapeSpec shape(String id, double cx, double cy, double w, double h) {
        return new ShapeSpec(id, null, new LayoutPosition.Absolute(new Point(cx, cy)), ShapeKind.RECTANGLE,
                new LayoutSize(w, h));
    }

    private static LayoutResult run(List<ShapeSpec> shapes, EdgeSpec edge) {
        LayoutResult result = new LayoutEngine().layout(new LayoutInput(List.of(), shapes, List.of(edge)));
        assertFalse(result.hasDiagnostics());
        return result;
    }

    private static ConnectionPoint source(LayoutResult result) {
        return result.edges().get(0).source();
    }

    private static ConnectionPoint target(LayoutResult result) {
        return result.edges().get(0).target();
    }

    private static void assertPoint(ConnectionPoint point, Side side, double x, double y) {
        assertEquals(side, point.side());
        assertEquals(new Point(x, y), point.point());
    }

    @Test
    void 明示された辺は外接矩形の辺の中央に置く() {
        List<ShapeSpec> shapes = List.of(shape("a", 100, 100, 160, 80), shape("b", 400, 100, 160, 80));

        assertPoint(source(run(shapes, new EdgeSpec("n", "a", "b", Side.NORTH, null, RoutingMode.AUTO, List.of()))),
                Side.NORTH, 100, 60);
        assertPoint(source(run(shapes, new EdgeSpec("s", "a", "b", Side.SOUTH, null, RoutingMode.AUTO, List.of()))),
                Side.SOUTH, 100, 140);
        assertPoint(source(run(shapes, new EdgeSpec("e", "a", "b", Side.EAST, null, RoutingMode.AUTO, List.of()))),
                Side.EAST, 180, 100);
        assertPoint(source(run(shapes, new EdgeSpec("w", "a", "b", Side.WEST, null, RoutingMode.AUTO, List.of()))),
                Side.WEST, 20, 100);
        assertPoint(target(run(shapes, new EdgeSpec("t", "a", "b", null, Side.SOUTH, RoutingMode.AUTO, List.of()))),
                Side.SOUTH, 400, 140);
    }

    @Test
    void ひし形と円も外接矩形の辺の中央を使う() {
        List<ShapeSpec> shapes = List.of(
                new ShapeSpec("d", null, new LayoutPosition.Absolute(new Point(100, 100)), ShapeKind.DIAMOND,
                        new LayoutSize(80, 80)),
                new ShapeSpec("c", null, new LayoutPosition.Absolute(new Point(400, 100)), ShapeKind.CIRCLE,
                        new LayoutSize(40, 40)));

        LayoutResult result = run(shapes, new EdgeSpec("e", "d", "c", Side.EAST, Side.WEST, RoutingMode.AUTO,
                List.of()));

        assertPoint(source(result), Side.EAST, 140, 100);
        assertPoint(target(result), Side.WEST, 380, 100);
    }

    @Test
    void AUTOは左右に並んだ図形を東と西で結ぶ() {
        LayoutResult result = run(List.of(shape("a", 100, 100, 160, 80), shape("b", 400, 100, 160, 80)),
                new EdgeSpec("e", "a", "b", null, null, RoutingMode.AUTO, List.of()));

        assertPoint(source(result), Side.EAST, 180, 100);
        assertPoint(target(result), Side.WEST, 320, 100);
    }

    @Test
    void AUTOは上下に並んだ図形を南と北で結ぶ() {
        LayoutResult result = run(List.of(shape("a", 100, 100, 160, 80), shape("b", 100, 400, 160, 80)),
                new EdgeSpec("e", "a", "b", null, null, RoutingMode.AUTO, List.of()));

        assertPoint(source(result), Side.SOUTH, 100, 140);
        assertPoint(target(result), Side.NORTH, 100, 360);
    }

    @Test
    void 斜め45度の同点では_どの斜め位置でも横方向を選ぶ() {
        // 正方形 80×80 を 100 ずつ斜めに並べる。接続点から見た参照点が東 (西) と南 (北) の同点になる
        assertPoint(source(run(List.of(shape("a", 100, 100, 80, 80), shape("b", 200, 200, 80, 80)),
                new EdgeSpec("e", "a", "b", null, null, RoutingMode.AUTO, List.of()))), Side.EAST, 140, 100);
        assertPoint(target(run(List.of(shape("a", 100, 100, 80, 80), shape("b", 200, 200, 80, 80)),
                new EdgeSpec("e", "a", "b", null, null, RoutingMode.AUTO, List.of()))), Side.WEST, 160, 200);
        assertPoint(source(run(List.of(shape("a", 100, 100, 80, 80), shape("b", 200, 0, 80, 80)),
                new EdgeSpec("e", "a", "b", null, null, RoutingMode.AUTO, List.of()))), Side.EAST, 140, 100);
        assertPoint(source(run(List.of(shape("a", 100, 100, 80, 80), shape("b", 0, 200, 80, 80)),
                new EdgeSpec("e", "a", "b", null, null, RoutingMode.AUTO, List.of()))), Side.WEST, 60, 100);
        assertPoint(source(run(List.of(shape("a", 100, 100, 80, 80), shape("b", 0, 0, 80, 80)),
                new EdgeSpec("e", "a", "b", null, null, RoutingMode.AUTO, List.of()))), Side.WEST, 60, 100);
    }

    @Test
    void 横長の図形で右下の相手には南を選び_角を横切らない() {
        // a は 160×80 (中心 (0, 0))。b の中心 (60, 50) は a の右下で、x の範囲内。東から進むと右下の角を横切る
        LayoutResult result = run(List.of(shape("a", 0, 0, 160, 80), shape("b", 60, 50, 20, 20)),
                new EdgeSpec("e", "a", "b", null, null, RoutingMode.AUTO, List.of()));

        assertPoint(source(result), Side.SOUTH, 0, 40);
    }

    @Test
    void 横長の図形で右斜め上の折れ点には北を選び_最初の線分は外向きになる() {
        // 折れ点 (70, -65) は a の右上で、x の範囲内。東から進むと図形の内部へ戻る
        List<ShapeSpec> shapes = List.of(shape("a", 0, 0, 160, 80), shape("b", 400, 0, 160, 80));

        LayoutResult result = run(shapes, new EdgeSpec("e", "a", "b", null, null, RoutingMode.FIXED, List.of(
                new PointSpec(null, new LayoutPosition.Absolute(new Point(70, -65))))));

        assertPoint(source(result), Side.NORTH, 0, -40);
        Point bend = result.edges().get(0).points().get(0);
        assertTrue(bend.y() < result.edges().get(0).source().point().y());
    }

    @Test
    void 参照点が真下よりなら南を選ぶ() {
        LayoutResult result = run(List.of(shape("a", 100, 100, 160, 80), shape("b", 110, 300, 160, 80)),
                new EdgeSpec("e", "a", "b", null, null, RoutingMode.AUTO, List.of()));

        assertPoint(source(result), Side.SOUTH, 100, 140);
    }

    @Test
    void VIAは最初と最後の必須点を参照して_設計書の接続点になる() {
        LayoutInput input = new LayoutInput(
                List.of(new ContainerSpec("shop", null, new LayoutPosition.Absolute(new Point(100, 80)),
                        new LayoutSize(900, 600)),
                        new ContainerSpec("upper", "shop", new LayoutPosition.Grid(2, 2), new LayoutSize(800, 200)),
                        new ContainerSpec("lower", "shop", new LayoutPosition.Grid(4, 16), new LayoutSize(760, 200))),
                List.of(
                        new ShapeSpec("check", "upper", new LayoutPosition.Grid(21, 5), ShapeKind.DIAMOND,
                                new LayoutSize(80, 80)),
                        new ShapeSpec("retry", "lower", new LayoutPosition.Grid(19, 5), ShapeKind.RECTANGLE,
                                new LayoutSize(160, 80))),
                List.of(new EdgeSpec("again", "check", "retry", null, null, RoutingMode.VIA,
                        List.of(new PointSpec("shop", new LayoutPosition.Grid(23, 14))))));

        LayoutResult result = engine.layout(input);

        assertPoint(source(result), Side.SOUTH, 560, 260);
        assertPoint(target(result), Side.NORTH, 560, 460);
    }

    @Test
    void 必須点のないVIAはAUTOと同じ向きになる() {
        List<ShapeSpec> shapes = List.of(shape("a", 100, 100, 160, 80), shape("b", 400, 100, 160, 80));

        ConnectionPoint via = source(run(shapes,
                new EdgeSpec("v", "a", "b", null, null, RoutingMode.VIA, List.of())));
        ConnectionPoint auto = source(run(shapes,
                new EdgeSpec("a", "a", "b", null, null, RoutingMode.AUTO, List.of())));

        assertEquals(auto, via);
    }

    @Test
    void FIXEDは最初と最後の折れ点を参照する() {
        List<ShapeSpec> shapes = List.of(shape("a", 100, 100, 100, 50), shape("b", 400, 100, 100, 50));

        LayoutResult result = run(shapes, new EdgeSpec("e", "a", "b", null, null, RoutingMode.FIXED, List.of(
                new PointSpec(null, new LayoutPosition.Absolute(new Point(100, 300))),
                new PointSpec(null, new LayoutPosition.Absolute(new Point(400, 300))))));

        assertPoint(source(result), Side.SOUTH, 100, 125);
        assertPoint(target(result), Side.SOUTH, 400, 125);
    }

    @Test
    void 折れ点のないFIXEDは接続点間が最短の組を選ぶ() {
        List<ShapeSpec> horizontal = List.of(shape("a", 100, 100, 100, 50), shape("b", 400, 100, 100, 50));
        assertPoint(source(run(horizontal, new EdgeSpec("h", "a", "b", null, null, RoutingMode.FIXED, List.of()))),
                Side.EAST, 150, 100);
        assertPoint(target(run(horizontal, new EdgeSpec("h", "a", "b", null, null, RoutingMode.FIXED, List.of()))),
                Side.WEST, 350, 100);

        List<ShapeSpec> vertical = List.of(shape("a", 100, 100, 100, 50), shape("b", 100, 300, 100, 50));
        assertPoint(source(run(vertical, new EdgeSpec("v", "a", "b", null, null, RoutingMode.FIXED, List.of()))),
                Side.SOUTH, 100, 125);
        assertPoint(target(run(vertical, new EdgeSpec("v", "a", "b", null, null, RoutingMode.FIXED, List.of()))),
                Side.NORTH, 100, 275);
    }

    @Test
    void 自己ループは方式によらず南と北を使い_両端が同じ点にならない() {
        // 100×50 の矩形。中心を参照すると縦の辺の方が「内側へ戻る」度合いが小さく、折れ点のない FIXED の最短の組 (距離 50) と同じになる
        List<ShapeSpec> self = List.of(shape("a", 100, 100, 100, 50));

        LayoutResult auto = run(self, new EdgeSpec("l", "a", "a", null, null, RoutingMode.AUTO, List.of()));
        assertPoint(source(auto), Side.SOUTH, 100, 125);
        assertPoint(target(auto), Side.NORTH, 100, 75);

        LayoutResult fixed = run(self, new EdgeSpec("l", "a", "a", null, null, RoutingMode.FIXED, List.of()));
        assertEquals(source(auto), source(fixed));
        assertEquals(target(auto), target(fixed));
    }

    @Test
    void 明示された辺と折れ点の方向が矛盾しても修正しない() {
        List<ShapeSpec> shapes = List.of(shape("a", 100, 100, 100, 50), shape("b", 400, 100, 100, 50));

        LayoutResult result = run(shapes, new EdgeSpec("e", "a", "b", Side.NORTH, null, RoutingMode.FIXED, List.of(
                new PointSpec(null, new LayoutPosition.Absolute(new Point(100, 300))))));

        assertPoint(source(result), Side.NORTH, 100, 75);
        assertPoint(target(result), Side.WEST, 350, 100);
    }

    @Test
    void 自己ループで終端だけ明示なら始端はその辺を避ける() {
        List<ShapeSpec> self = List.of(shape("a", 100, 100, 100, 50));

        LayoutResult result = run(self, new EdgeSpec("l", "a", "a", null, Side.EAST, RoutingMode.AUTO, List.of()));

        assertPoint(target(result), Side.EAST, 150, 100);
        assertPoint(source(result), Side.SOUTH, 100, 125);
    }

    @Test
    void 明示された両端が同じ辺の自己ループはそのまま返す() {
        List<ShapeSpec> self = List.of(shape("a", 100, 100, 100, 50));

        LayoutResult result = run(self,
                new EdgeSpec("l", "a", "a", Side.EAST, Side.EAST, RoutingMode.AUTO, List.of()));

        assertPoint(target(result), Side.EAST, 150, 100);
        assertEquals(result.edges().get(0).source(), result.edges().get(0).target());
    }

    @Test
    void 折れ点のないFIXED自己ループで両端に同じ辺を明示したらそのまま返し_他の図形も配置する() {
        // 両端を明示したら候補は評価しない。自己ループでも同じ辺を除外しない (13f R1)。矛盾は validation が検査する
        List<ShapeSpec> shapes = List.of(shape("a", 100, 100, 100, 50), shape("b", 400, 100, 100, 50));

        LayoutResult result = run(shapes,
                new EdgeSpec("e", "a", "a", Side.EAST, Side.EAST, RoutingMode.FIXED, List.of()));

        assertPoint(source(result), Side.EAST, 150, 100);
        assertPoint(target(result), Side.EAST, 150, 100);
        assertEquals(List.of("a", "b"), result.shapes().stream().map(PlacedShape::id).toList());
    }

    @Test
    void 折れ点のないFIXED自己ループで片端だけ明示したら_他端は別の辺を選ぶ() {
        // 東 (150, 100) から南 (100, 125) と北 (100, 75) は同距離 (75)。南を先に選ぶ
        List<ShapeSpec> self = List.of(shape("a", 100, 100, 100, 50));

        LayoutResult sourceExplicit = run(self,
                new EdgeSpec("e", "a", "a", Side.EAST, null, RoutingMode.FIXED, List.of()));
        assertPoint(source(sourceExplicit), Side.EAST, 150, 100);
        assertPoint(target(sourceExplicit), Side.SOUTH, 100, 125);

        LayoutResult targetExplicit = run(self,
                new EdgeSpec("e", "a", "a", null, Side.EAST, RoutingMode.FIXED, List.of()));
        assertPoint(source(targetExplicit), Side.SOUTH, 100, 125);
        assertPoint(target(targetExplicit), Side.EAST, 150, 100);
    }
}
