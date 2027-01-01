package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Node} の本体と余白の分離、禁止領域 {@code forbidden()} (ADR-0006 決定2)、{@code obstacle} の保持
 * (ADR-0020 決定3)。旧 {@code RoutingShapeTest} を {@code Node} の 1 型にまとめたもの。
 */
class NodeTest {

    private static final Rect BODY = new Rect(190, 94, 120, 32);
    private static final NodeId ID = new NodeId("N");

    @Test
    void 余白0の禁止領域は本体に等しい() {
        Node node = new Node(ID, BODY, 0, true);

        assertEquals(BODY, node.body());
        assertEquals(0, node.margin());
        assertEquals(BODY, node.forbidden());
    }

    @Test
    void 正の小数の余白も本体に加算される() {
        Node node = new Node(ID, BODY, 0.25, true);

        assertEquals(0.25, node.margin());
        assertEquals(new Rect(189.75, 93.75, 120.5, 32.5), node.forbidden());
    }

    @Test
    void 余白4の禁止領域はXが186から314_Yが90から130() {
        // 注釈 [190, 94, 120, 32] と余白 4 (PoC のテストデータと同じ矩形)
        Node annotation = new Node(new NodeId("NOTE-001003"), BODY, 4, true);

        assertEquals(new Rect(186, 90, 128, 40), annotation.forbidden());
        assertEquals(186, annotation.forbidden().x());
        assertEquals(90, annotation.forbidden().y());
        assertEquals(314, annotation.forbidden().right());
        assertEquals(130, annotation.forbidden().bottom());
        // 余白込みの矩形から本体を復元するのではなく、本体をそのまま持つ
        assertEquals(new Rect(190, 94, 120, 32), annotation.body());
    }

    @Test
    void forbiddenを呼んでも本体と余白は変わらない() {
        Node node = new Node(ID, BODY, 4, true);

        Rect first = node.forbidden();
        Rect second = node.forbidden();

        assertEquals(first, second, "同じ図形からは同じ禁止領域が得られる");
        assertNotSame(first, second, "呼び出すたびに新しい矩形を作るので、要求ごとに 1 回だけ計算して使い回す");
        assertEquals(BODY, node.body());
        assertEquals(4, node.margin());
    }

    @Test
    void 不正な余白はobstacleの真偽にかかわらず拒否する() {
        double[] invalid = {-0.001, -4, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
        for (double margin : invalid) {
            for (boolean obstacle : new boolean[] {true, false}) {
                IllegalArgumentException rejection = assertThrows(IllegalArgumentException.class,
                        () -> new Node(ID, BODY, margin, obstacle), "余白 " + margin + " obstacle " + obstacle);
                assertTrue(rejection.getMessage().contains("margin"), rejection.getMessage());
            }
        }
    }

    @Test
    void nullのIDと本体を拒否する() {
        assertThrows(NullPointerException.class, () -> new Node(null, BODY, 0, true));
        assertThrows(NullPointerException.class, () -> new Node(ID, null, 0, true));
    }

    @Test
    void obstacleは図形の属性ではなく要求ごとの判定結果をそのまま保持する() {
        Node passable = new Node(ID, BODY, 4, false);
        Node blocking = new Node(ID, BODY, 4, true);

        assertFalse(passable.obstacle());
        assertTrue(blocking.obstacle());
        assertEquals(ID, passable.id());
        assertEquals("N", passable.id().value(), "診断に使う ID はノード ID の文字列");
        // 同じ矩形・余白でも判定が違えば別の値として等しくない
        assertNotSame(passable, blocking);
        assertEquals(passable, new Node(ID, BODY, 4, false));
    }
}
