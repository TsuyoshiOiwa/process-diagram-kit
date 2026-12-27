package io.github.tsuyoshioiwa.pdk.geometry;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RectTest {

    /** PoC の Gateway 外部ラベル「公開可否判断」の矩形と余白。 */
    private static final Rect LABEL = new Rect(190, 94, 120, 32);
    private static final double MARGIN = 4;

    @Test
    void 右端と下端は始点に寸法を加えた値() {
        assertEquals(310, LABEL.right());
        assertEquals(126, LABEL.bottom());
    }

    @Test
    void 余白4を含む禁止領域はXが186から314_Yが90から130() {
        Rect padded = LABEL.expand(MARGIN);

        assertEquals(186, padded.x());
        assertEquals(90, padded.y());
        assertEquals(314, padded.right());
        assertEquals(130, padded.bottom());
    }

    @Test
    void 余白を加えても元の矩形は変わらない() {
        LABEL.expand(MARGIN);

        assertEquals(new Rect(190, 94, 120, 32), LABEL);
    }

    @Test
    void containsは境界を含む() {
        assertTrue(LABEL.contains(new Point(190, 94)));
        assertTrue(LABEL.contains(new Point(310, 126)));
        assertTrue(LABEL.contains(new Point(250, 110)));
        assertFalse(LABEL.contains(new Point(310, 126.5)));
        assertFalse(LABEL.contains(new Point(189.9, 110)));
    }

    @Test
    void 負の幅と高さと負の余白は拒否する() {
        assertThrows(IllegalArgumentException.class, () -> new Rect(0, 0, -1, 10));
        assertThrows(IllegalArgumentException.class, () -> new Rect(0, 0, 10, -1));
        assertThrows(IllegalArgumentException.class, () -> LABEL.expand(-1));
    }

    @Test
    void 非有限値は拒否する() {
        assertThrows(IllegalArgumentException.class, () -> new Rect(Double.NaN, 0, 10, 10));
        assertThrows(IllegalArgumentException.class, () -> new Rect(0, 0, Double.POSITIVE_INFINITY, 10));
        assertThrows(IllegalArgumentException.class, () -> new Point(1, Double.NaN));
    }

    @Test
    void 点間の距離() {
        Point a = new Point(100, 110);
        Point b = new Point(400, 110);

        assertEquals(300, a.distanceTo(b));
        assertEquals(5, new Point(0, 0).distanceTo(new Point(3, 4)));
    }
}
