package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Endpoint#isOnEdge(Rect)} と {@link Endpoint#matches(Point)}。AUTO の配線前検証
 * ({@code routing.libavoid.EndpointValidator}) と FIXED の固定経路の検査 (validation) が同じ規則で使う (ADR-0009)。
 */
class EndpointTest {

    /** A の本体 [0, 80, 100, 60]。右端 100、上端 80。 */
    private static final Rect BODY = new Rect(0, 80, 100, 60);
    private static final NodeId A = new NodeId("A");

    @Test
    void 本体の指定辺上の点は辺上と判定する() {
        assertTrue(endpoint(100, 110, Side.EAST).isOnEdge(BODY));
        assertTrue(endpoint(0, 110, Side.WEST).isOnEdge(BODY));
        assertTrue(endpoint(50, 80, Side.NORTH).isOnEdge(BODY));
        assertTrue(endpoint(50, 140, Side.SOUTH).isOnEdge(BODY));
    }

    @Test
    void 角の点は隣接するどちらの辺にも属し指定された辺を優先する() {
        // (100, 80) は北東の角
        assertTrue(endpoint(100, 80, Side.EAST).isOnEdge(BODY));
        assertTrue(endpoint(100, 80, Side.NORTH).isOnEdge(BODY));
        assertFalse(endpoint(100, 80, Side.WEST).isOnEdge(BODY));
        assertFalse(endpoint(100, 80, Side.SOUTH).isOnEdge(BODY));
    }

    @Test
    void 辺の範囲の外や別の辺の上の点は弾く() {
        assertFalse(endpoint(100, 60, Side.EAST).isOnEdge(BODY), "EAST 辺の y の範囲 (80〜140) の外");
        assertFalse(endpoint(100, 110, Side.SOUTH).isOnEdge(BODY), "本体の辺上でも指定と違う辺");
        assertFalse(endpoint(104, 110, Side.EAST).isOnEdge(BODY), "余白の外周は本体の辺ではない");
    }

    @Test
    void 許容誤差は1e_6で座標は置き換えない() {
        assertTrue(endpoint(100 + 5e-7, 110, Side.EAST).isOnEdge(BODY), "1e-6 未満のずれは辺上");
        assertFalse(endpoint(100 + 5e-5, 110, Side.EAST).isOnEdge(BODY), "1e-6 を超えるずれは辺上でない");

        Endpoint p = endpoint(100, 110, Side.EAST);
        assertTrue(p.matches(new Point(100 + 5e-7, 110 - 5e-7)));
        assertFalse(p.matches(new Point(100 + 5e-5, 110)));
        assertFalse(p.matches(new Point(100, 110 + 5e-5)));
        assertEquals100(p);
    }

    @Test
    void nullを拒否する() {
        Endpoint p = endpoint(100, 110, Side.EAST);
        assertThrows(NullPointerException.class, () -> p.isOnEdge(null));
        assertThrows(NullPointerException.class, () -> p.matches(null));
    }

    private static void assertEquals100(Endpoint p) {
        assertTrue(p.position().x() == 100.0 && p.position().y() == 110.0, "matches は座標を変えない");
    }

    private static Endpoint endpoint(double x, double y, Side side) {
        return new Endpoint(A, new Point(x, y), side);
    }
}
