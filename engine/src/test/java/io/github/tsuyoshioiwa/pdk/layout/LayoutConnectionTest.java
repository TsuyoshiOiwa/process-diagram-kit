package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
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

    /** 左上 (x, y)、寸法 (w, h) のコンテナを図の直下に置く。 */
    private static ContainerSpec container(String id, double x, double y, double w, double h) {
        return new ContainerSpec(id, null, new LayoutPosition.Absolute(new Point(x, y)), new LayoutSize(w, h));
    }

    /** 親 parent の左上を原点とするグリッド座標 (gx, gy) に左上を置く、寸法 (w, h) のコンテナ。 */
    private static ContainerSpec container(String id, String parent, int gx, int gy, double w, double h) {
        return new ContainerSpec(id, parent, new LayoutPosition.Grid(gx, gy), new LayoutSize(w, h));
    }

    private static LayoutResult run(List<ShapeSpec> shapes, EdgeSpec edge) {
        return run(List.of(), shapes, edge);
    }

    private static LayoutResult run(List<ContainerSpec> containers, List<ShapeSpec> shapes, EdgeSpec edge) {
        LayoutResult result = new LayoutEngine().layout(new LayoutInput(containers, shapes, List.of(edge)));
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

    @Test
    void コンテナの明示された辺は外周矩形の辺の中央に置く() {
        // 左上 (100, 100)、400×200 の Pool。東 (500, 200)、西 (100, 200)、南 (300, 300)、北 (300, 100)
        List<ContainerSpec> pool = List.of(container("pool", 100, 100, 400, 200));
        List<ShapeSpec> task = List.of(shape("task", 700, 200, 160, 80));

        assertPoint(source(run(pool, task, new EdgeSpec("n", "pool", "task", Side.NORTH, null, RoutingMode.AUTO, List.of()))),
                Side.NORTH, 300, 100);
        assertPoint(source(run(pool, task, new EdgeSpec("s", "pool", "task", Side.SOUTH, null, RoutingMode.AUTO, List.of()))),
                Side.SOUTH, 300, 300);
        assertPoint(target(run(pool, task, new EdgeSpec("w", "task", "pool", null, Side.WEST, RoutingMode.AUTO, List.of()))),
                Side.WEST, 100, 200);
        assertPoint(target(run(pool, task, new EdgeSpec("e", "task", "pool", null, Side.EAST, RoutingMode.AUTO, List.of()))),
                Side.EAST, 500, 200);
    }

    @Test
    void Poolの右辺中央と外のTaskを明示方向で双方向で結ぶ() {
        // Pool の右辺中央は (500, 200)。Task は Pool の右側の外、中心 (700, 200)、160×80 なので西辺の中央は (620, 200)
        List<ContainerSpec> pool = List.of(container("pool", 100, 100, 400, 200));
        List<ShapeSpec> task = List.of(shape("task", 700, 200, 160, 80));

        LayoutResult toTask = run(pool, task,
                new EdgeSpec("to-task", "pool", "task", Side.EAST, Side.WEST, RoutingMode.AUTO, List.of()));
        assertPoint(source(toTask), Side.EAST, 500, 200);
        assertPoint(target(toTask), Side.WEST, 620, 200);
        assertEquals("pool", toTask.edges().get(0).sourceId());
        assertEquals("task", toTask.edges().get(0).targetId());

        LayoutResult toPool = run(pool, task,
                new EdgeSpec("to-pool", "task", "pool", Side.WEST, Side.EAST, RoutingMode.AUTO, List.of()));
        assertPoint(source(toPool), Side.WEST, 620, 200);
        assertPoint(target(toPool), Side.EAST, 500, 200);
        assertEquals("task", toPool.edges().get(0).sourceId());
        assertEquals("pool", toPool.edges().get(0).targetId());

        // 配置結果では図形とコンテナの区別が保たれる。辺は ID でどちらかを指す
        assertEquals(List.of("pool"), toTask.containers().stream().map(PlacedContainer::id).toList());
        assertEquals(List.of("task"), toTask.shapes().stream().map(PlacedShape::id).toList());
        assertEquals(new Rect(100, 100, 400, 200), toTask.containers().get(0).bounds());
    }

    @Test
    void 方向未指定の端がコンテナなら図形と同じ評価で辺を選ぶ() {
        List<ContainerSpec> pool = List.of(container("pool", 100, 100, 400, 200));

        // 外の図形との間は明示した場合と同じ点になる。Pool は Task の中心 (700, 200) を参照して東、Task は Pool の中心 (300, 200) を参照して西
        LayoutResult outside = run(pool, List.of(shape("task", 700, 200, 160, 80)),
                new EdgeSpec("e", "pool", "task", null, null, RoutingMode.AUTO, List.of()));
        assertPoint(source(outside), Side.EAST, 500, 200);
        assertPoint(target(outside), Side.WEST, 620, 200);

        // 中の図形 (円、中心 (200, 200)、100×100) から Pool へ。図形は Pool の中心を参照して東 (250, 200)。
        // Pool は図形の中心 (200, 200) (内側) を参照し、すべての候補が内向きになるので最も内向きでない辺を選ぶ。
        // 西 (100, 200)、南 (300, 300)、北 (300, 100) は同点 (-100) で、西を先に選ぶ
        ShapeSpec event = new ShapeSpec("event", "pool", new LayoutPosition.Grid(5, 5), ShapeKind.CIRCLE,
                new LayoutSize(100, 100));
        LayoutResult inside = run(pool, List.of(event),
                new EdgeSpec("e", "event", "pool", null, null, RoutingMode.AUTO, List.of()));
        assertPoint(source(inside), Side.EAST, 250, 200);
        assertPoint(target(inside), Side.WEST, 100, 200);

        LayoutResult fromPool = run(pool, List.of(event),
                new EdgeSpec("e", "pool", "event", null, null, RoutingMode.AUTO, List.of()));
        assertPoint(source(fromPool), Side.WEST, 100, 200);
        assertPoint(target(fromPool), Side.EAST, 250, 200);
    }

    @Test
    void 入れ子のLaneからPoolへ接続する_座標は親配置後の絶対座標で二重に加算しない() {
        // pool は (100, 100, 400, 200)。lane は pool の Grid(1, 1) → 左上 (120, 120)、200×100。
        // task は lane の Grid(5, 2) → 中心 (120 + 20×5, 120 + 20×2) = (220, 160)、40×40
        List<ContainerSpec> containers = List.of(
                container("pool", 100, 100, 400, 200),
                container("lane", "pool", 1, 1, 200, 100));
        List<ShapeSpec> shapes = List.of(new ShapeSpec("task", "lane", new LayoutPosition.Grid(5, 2),
                ShapeKind.RECTANGLE, new LayoutSize(40, 40)));

        LayoutResult laneToPool = run(containers, shapes,
                new EdgeSpec("lane-to-pool", "lane", "pool", Side.EAST, Side.EAST, RoutingMode.AUTO, List.of()));
        // 結果の containers は ID 順 (lane, pool)
        assertEquals(new Rect(120, 120, 200, 100), laneToPool.containers().get(0).bounds());
        assertEquals(new Rect(200, 140, 40, 40), laneToPool.shapes().get(0).bounds());
        // lane の東辺中央は (120 + 200, 120 + 50) = (320, 170)。pool の左上をもう一度加えると (420, 270) になる
        assertPoint(source(laneToPool), Side.EAST, 320, 170);
        assertPoint(target(laneToPool), Side.EAST, 500, 200);
        assertEquals("lane", laneToPool.edges().get(0).sourceId());
        assertEquals("pool", laneToPool.edges().get(0).targetId());

        // task (200, 140, 40, 40) は Pool の中心 (300, 200) を参照して東 (240, 160)。
        // Pool は task の中心 (220, 160) を参照し、北 (300, 100) が最も内向きでない (西 -120、南 -140、北 -60)
        LayoutResult taskToPool = run(containers, shapes,
                new EdgeSpec("task-to-pool", "task", "pool", null, null, RoutingMode.AUTO, List.of()));
        assertPoint(source(taskToPool), Side.EAST, 240, 160);
        assertPoint(target(taskToPool), Side.NORTH, 300, 100);
    }

    @Test
    void コンテナ同士をAUTOと折れ点なしのFIXEDで結ぶ() {
        // 隣接する 2 つの Pool
        List<ContainerSpec> pools = List.of(container("left", 0, 0, 200, 100), container("right", 400, 0, 200, 100));
        LayoutResult auto = run(pools, List.of(),
                new EdgeSpec("auto", "left", "right", null, null, RoutingMode.AUTO, List.of()));
        assertPoint(source(auto), Side.EAST, 200, 50);
        assertPoint(target(auto), Side.WEST, 400, 50);

        // 同じ Pool 内の隣接する 2 つの Lane。west (120, 120, 160, 100)、east (300, 120, 160, 100)。
        // 折れ点なしの FIXED は接続点間が最短の組 (西の東 (280, 170) と東の西 (300, 170)、距離 20) を選ぶ
        List<ContainerSpec> lanes = List.of(
                container("pool", 100, 100, 400, 200),
                container("west", "pool", 1, 1, 160, 100),
                container("east", "pool", 10, 1, 160, 100));
        LayoutResult fixed = run(lanes, List.of(),
                new EdgeSpec("fixed", "west", "east", null, null, RoutingMode.FIXED, List.of()));
        // 結果の containers は ID 順 (east, pool, west)
        assertEquals(new Rect(300, 120, 160, 100), fixed.containers().get(0).bounds());
        assertEquals(new Rect(120, 120, 160, 100), fixed.containers().get(2).bounds());
        assertPoint(source(fixed), Side.EAST, 280, 170);
        assertPoint(target(fixed), Side.WEST, 300, 170);
    }

    @Test
    void 同一コンテナのループは方式によらず図形と同じ規則で決まる() {
        // 400×200 の Pool (100, 100)。中心 (300, 200) を参照すると縦の辺の方が「内側へ戻る」度合いが小さく、南 → 北になる
        List<ContainerSpec> pool = List.of(container("pool", 100, 100, 400, 200));

        LayoutResult auto = run(pool, List.of(),
                new EdgeSpec("auto", "pool", "pool", null, null, RoutingMode.AUTO, List.of()));
        assertPoint(source(auto), Side.SOUTH, 300, 300);
        assertPoint(target(auto), Side.NORTH, 300, 100);
        assertEquals("pool", auto.edges().get(0).sourceId());
        assertEquals("pool", auto.edges().get(0).targetId());

        LayoutResult fixed = run(pool, List.of(),
                new EdgeSpec("fixed", "pool", "pool", null, null, RoutingMode.FIXED, List.of()));
        assertEquals(source(auto), source(fixed));
        assertEquals(target(auto), target(fixed));

        // 折れ点あり。始端は最初の折れ点 (200, 400)、終端は最後の折れ点 (400, 400) を参照する。
        // 終端は南が最も向いているが、自己ループで始端に選んだ辺を除き、次点の東になる
        LayoutResult bent = run(pool, List.of(), new EdgeSpec("bent", "pool", "pool", null, null, RoutingMode.FIXED,
                List.of(new PointSpec(null, new LayoutPosition.Absolute(new Point(200, 400))),
                        new PointSpec(null, new LayoutPosition.Absolute(new Point(400, 400))))));
        assertPoint(source(bent), Side.SOUTH, 300, 300);
        assertPoint(target(bent), Side.EAST, 500, 200);

        // VIA。必須点は Pool を基準に Grid(15, 20) → (100 + 300, 100 + 400) = (400, 500)。両端ともこの点を参照する
        LayoutResult via = run(pool, List.of(), new EdgeSpec("via", "pool", "pool", null, null, RoutingMode.VIA,
                List.of(new PointSpec("pool", new LayoutPosition.Grid(15, 20)))));
        assertEquals(List.of(new Point(400, 500)), via.edges().get(0).points());
        assertPoint(source(via), Side.SOUTH, 300, 300);
        assertPoint(target(via), Side.EAST, 500, 200);

        // 終端だけ明示すれば始端はその辺を避ける
        LayoutResult targetExplicit = run(pool, List.of(),
                new EdgeSpec("explicit", "pool", "pool", null, Side.EAST, RoutingMode.AUTO, List.of()));
        assertPoint(target(targetExplicit), Side.EAST, 500, 200);
        assertPoint(source(targetExplicit), Side.SOUTH, 300, 300);
    }

    @Test
    void コンテナを基準にしたVIAとFIXEDの点は親配置後の左上を原点に一度だけ加算する() {
        // pool (100, 100, 400, 200)。lane は pool の Grid(1, 1) → 左上 (120, 120)、200×100。
        // lane を基準にした Grid(2, 3) の点は (120 + 40, 120 + 60) = (160, 180)。pool の左上を二重に加算すると (260, 280) になる
        List<ContainerSpec> containers = List.of(
                container("pool", 100, 100, 400, 200),
                container("lane", "pool", 1, 1, 200, 100));
        List<ShapeSpec> shapes = List.of(shape("task", 700, 200, 160, 80));

        LayoutResult via = run(containers, shapes, new EdgeSpec("via", "task", "lane", null, null, RoutingMode.VIA,
                List.of(new PointSpec("lane", new LayoutPosition.Grid(2, 3)))));
        assertEquals(List.of(new Point(160, 180)), via.edges().get(0).points());
        // 両端とも必須点 (160, 180) を参照する。始端 (task) は西 (620, 200)。
        // 終端 (lane) は必須点が内側なので最も内向きでない辺を選ぶ。西 (120, 170) と南 (220, 220) が同点 (-40) で、西を先に選ぶ
        assertPoint(source(via), Side.WEST, 620, 200);
        assertPoint(target(via), Side.WEST, 120, 170);

        // pool を基準にした Grid(20, 15) の点は (100 + 400, 100 + 300) = (500, 400)
        LayoutResult fixed = run(containers, shapes, new EdgeSpec("fixed", "pool", "task", null, null, RoutingMode.FIXED,
                List.of(new PointSpec("pool", new LayoutPosition.Grid(20, 15)),
                        new PointSpec(null, new LayoutPosition.Absolute(new Point(700, 400))))));
        assertEquals(List.of(new Point(500, 400), new Point(700, 400)), fixed.edges().get(0).points());
        // 始端 (pool) は最初の折れ点 (500, 400) を参照して南 (300, 300)。終端 (task) は最後の折れ点 (700, 400) を参照して南 (700, 240)
        assertPoint(source(fixed), Side.SOUTH, 300, 300);
        assertPoint(target(fixed), Side.SOUTH, 700, 240);
    }

    @Test
    void 折れ点のないFIXED自己ループでコンテナの両端に同じ辺を明示したらそのまま返し_他の要素も配置する() {
        // 両端を明示したら候補は評価しない。コンテナでも同じ辺を除外せず、例外で図全体の配置を止めない (13f R1)。矛盾は validation が検査する
        LayoutResult result = run(List.of(container("pool", 100, 100, 400, 200)), List.of(shape("task", 700, 200, 160, 80)),
                new EdgeSpec("e", "pool", "pool", Side.EAST, Side.EAST, RoutingMode.FIXED, List.of()));

        assertPoint(source(result), Side.EAST, 500, 200);
        assertPoint(target(result), Side.EAST, 500, 200);
        assertEquals(1, result.containers().size());
        assertEquals(1, result.shapes().size());
    }
}
