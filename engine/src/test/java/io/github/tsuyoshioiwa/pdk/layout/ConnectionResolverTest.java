package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConnectionResolverTest {

    /** 中心 (0, 0)、160×80。右 80、左 -80、上 -40、下 40。 */
    private static final Rect WIDE = new Rect(-80, -40, 160, 80);
    /** 中心 (0, 0)、80×80。 */
    private static final Rect SQUARE = new Rect(-40, -40, 80, 80);

    @Test
    void 図形の外側の参照点には_選んだ辺の接続点から参照点への線分が外向き成分を持つ() {
        double[] xs = {-300, -200, -120, -81, -79, 0, 79, 81, 120, 200, 300};
        double[] ys = {-200, -100, -60, -41, 0, 41, 60, 100, 200};
        int checked = 0;
        for (double x : xs) {
            for (double y : ys) {
                boolean outside = Math.abs(x) > 80 || Math.abs(y) > 40;
                if (!outside) {
                    continue;
                }
                ConnectionPoint point = ConnectionResolver.toward(WIDE, null, new Point(x, y), Set.of());
                double dx = x - point.point().x();
                double dy = y - point.point().y();
                double outward = switch (point.side()) {
                    case EAST -> dx;
                    case WEST -> -dx;
                    case SOUTH -> dy;
                    case NORTH -> -dy;
                };
                assertTrue(outward > 0, "reference (" + x + ", " + y + ") chose " + point.side());
                checked++;
            }
        }
        assertEquals(96, checked);
    }

    @Test
    void 横長の図形で右斜め上の折れ点には北を選ぶ() {
        // 東の接続点 (80, 0) から見ると折れ点は左上 (内側へ戻る)。北の接続点 (0, -40) から見ると右上 (外向き)
        ConnectionPoint point = ConnectionResolver.toward(WIDE, null, new Point(70, -65), Set.of());

        assertEquals(Side.NORTH, point.side());
        assertEquals(new Point(0, -40), point.point());
    }

    @Test
    void 図形の内側の参照点でも候補は返る() {
        ConnectionPoint point = ConnectionResolver.toward(WIDE, null, new Point(0, 0), Set.of());

        assertNotNull(point.side());
        assertEquals(Side.SOUTH, point.side());
    }

    @Test
    void 同点では東_西_南_北の順に選ぶ() {
        assertEquals(Side.EAST, ConnectionResolver.toward(SQUARE, null, new Point(100, 100), Set.of()).side());
        assertEquals(Side.EAST, ConnectionResolver.toward(SQUARE, null, new Point(100, -100), Set.of()).side());
        assertEquals(Side.WEST, ConnectionResolver.toward(SQUARE, null, new Point(-100, 100), Set.of()).side());
        assertEquals(Side.WEST, ConnectionResolver.toward(SQUARE, null, new Point(-100, -100), Set.of()).side());
    }

    @Test
    void 明示された辺を優先し_除いた辺は選ばない() {
        assertEquals(Side.SOUTH, ConnectionResolver.toward(SQUARE, Side.SOUTH, new Point(100, 0), Set.of()).side());
        assertEquals(Side.SOUTH, ConnectionResolver.toward(SQUARE, null, new Point(100, 100), Set.of(Side.EAST)).side());
        assertEquals(Side.WEST, ConnectionResolver.toward(SQUARE, null, new Point(-100, 100), Set.of(Side.EAST)).side());
        assertEquals(Side.SOUTH,
                ConnectionResolver.toward(SQUARE, null, new Point(100, 100), Set.of(Side.EAST, Side.WEST)).side());
        assertThrows(IllegalStateException.class,
                () -> ConnectionResolver.toward(SQUARE, null, new Point(100, 100),
                        Set.of(Side.EAST, Side.WEST, Side.SOUTH, Side.NORTH)));
    }

    @Test
    void 折れ点のないFIXEDの自己ループは同じ辺を除いた最短の組を選ぶ() {
        Rect rect = new Rect(50, 75, 100, 50);

        ConnectionResolver.Pair pair = ConnectionResolver.nearest(rect, null, rect, null, true);

        assertEquals(new ConnectionPoint(new Point(100, 125), Side.SOUTH), pair.source());
        assertEquals(new ConnectionPoint(new Point(100, 75), Side.NORTH), pair.target());
    }

    @Test
    void 折れ点のないFIXEDの自己ループで両端を明示したら_同じ辺でもその組を返す() {
        // 両端を明示したら除外しない。除外すると候補が残らず、例外で図全体の配置が止まる (13f R1)
        Rect rect = new Rect(50, 75, 100, 50);

        ConnectionResolver.Pair pair = ConnectionResolver.nearest(rect, Side.EAST, rect, Side.EAST, true);

        assertEquals(new ConnectionPoint(new Point(150, 100), Side.EAST), pair.source());
        assertEquals(new ConnectionPoint(new Point(150, 100), Side.EAST), pair.target());
    }

    @Test
    void 折れ点のないFIXEDの自己ループで片端だけ明示したら_他端はその辺を避けて最短を選ぶ() {
        // 東 (150, 100) から西は 100、南 (100, 125) と北 (100, 75) は 75 で同点。南を先に選ぶ
        Rect rect = new Rect(50, 75, 100, 50);

        ConnectionResolver.Pair sourceExplicit = ConnectionResolver.nearest(rect, Side.EAST, rect, null, true);
        assertEquals(new ConnectionPoint(new Point(150, 100), Side.EAST), sourceExplicit.source());
        assertEquals(new ConnectionPoint(new Point(100, 125), Side.SOUTH), sourceExplicit.target());

        ConnectionResolver.Pair targetExplicit = ConnectionResolver.nearest(rect, null, rect, Side.EAST, true);
        assertEquals(new ConnectionPoint(new Point(100, 125), Side.SOUTH), targetExplicit.source());
        assertEquals(new ConnectionPoint(new Point(150, 100), Side.EAST), targetExplicit.target());
    }
}
