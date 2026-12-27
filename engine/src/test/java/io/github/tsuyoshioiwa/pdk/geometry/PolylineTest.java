package io.github.tsuyoshioiwa.pdk.geometry;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PolylineTest {

    private static final Point A_PORT = new Point(100, 110);
    private static final Point B_PORT = new Point(400, 110);

    @Test
    void 始点と終点を返す() {
        Polyline route = Polyline.of(A_PORT, new Point(150, 110), new Point(150, 80), B_PORT);

        assertEquals(A_PORT, route.start());
        assertEquals(B_PORT, route.end());
        assertEquals(4, route.points().size());
    }

    @Test
    void 水平と垂直の区間だけなら直交() {
        // ラベル [190,94,120,32] を上側に迂回する経路の例
        Polyline detour = Polyline.of(A_PORT, new Point(150, 110), new Point(150, 80),
                new Point(350, 80), new Point(350, 110), B_PORT);

        assertTrue(detour.isOrthogonal());
        assertTrue(Polyline.of(A_PORT, B_PORT).isOrthogonal());
    }

    @Test
    void 斜めの区間があれば直交ではない() {
        assertFalse(Polyline.of(A_PORT, new Point(250, 60), B_PORT).isOrthogonal());
        assertFalse(Polyline.of(A_PORT, new Point(150, 110), new Point(350, 80), B_PORT).isOrthogonal());
    }

    @Test
    void 許容誤差以内のずれは直交とみなす() {
        Polyline almostVertical = Polyline.of(new Point(150, 110), new Point(150 + 1e-9, 80));

        assertTrue(almostVertical.isOrthogonal());
    }

    @Test
    void 区間は隣接する点の組で不変() {
        Polyline detour = Polyline.of(A_PORT, new Point(150, 110), new Point(150, 80));

        assertEquals(List.of(Segment.of(100, 110, 150, 110), Segment.of(150, 110, 150, 80)), detour.segments());
        assertEquals(List.of(Segment.of(100, 110, 400, 110)), Polyline.of(A_PORT, B_PORT).segments());
        assertThrows(UnsupportedOperationException.class, () -> detour.segments().clear());
    }

    @Test
    void 点列は不変で始点と終点の2点を必須とする() {
        List<Point> mutable = new ArrayList<>(List.of(A_PORT, B_PORT));
        Polyline route = new Polyline(mutable);
        mutable.clear();

        assertEquals(List.of(A_PORT, B_PORT), route.points());
        assertThrows(UnsupportedOperationException.class, () -> route.points().add(A_PORT));
        assertThrows(IllegalArgumentException.class, () -> new Polyline(List.of(A_PORT)));
        assertThrows(IllegalArgumentException.class, () -> new Polyline(List.of()));
        assertThrows(NullPointerException.class, () -> new Polyline(null));
    }
}
