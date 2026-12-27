package io.github.tsuyoshioiwa.pdk.geometry;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SegmentTest {

    @Test
    void 座標値から線分を作る() {
        Segment segment = Segment.of(100, 110, 400, 110);

        assertEquals(new Point(100, 110), segment.from());
        assertEquals(new Point(400, 110), segment.to());
        assertFalse(segment.isDegenerate());
    }

    @Test
    void 始点と終点が同じなら長さ0() {
        assertTrue(new Segment(new Point(250, 110), new Point(250, 110)).isDegenerate());
        assertTrue(Segment.of(1, 1, 1, 1).isDegenerate());
    }

    @Test
    void nullと非有限値を拒否する() {
        assertThrows(NullPointerException.class, () -> new Segment(null, new Point(1, 1)));
        assertThrows(NullPointerException.class, () -> new Segment(new Point(1, 1), null));
        assertThrows(IllegalArgumentException.class, () -> Segment.of(Double.NaN, 0, 1, 1));
    }
}
