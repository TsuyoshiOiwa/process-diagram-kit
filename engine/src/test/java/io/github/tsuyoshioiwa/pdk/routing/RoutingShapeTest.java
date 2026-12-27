package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 図形の本体と余白の分離と、禁止領域 {@code forbidden()} (ADR-0006 決定2)。 */
class RoutingShapeTest {

    private static final Rect BODY = new Rect(190, 94, 120, 32);
    private static final NodeId ID = new NodeId("N");

    @Test
    void 余白0の禁止領域は本体に等しい() {
        Node node = new Node(ID, BODY, 0);
        Obstacle obstacle = new Obstacle("O", BODY, 0);

        assertEquals(BODY, node.body());
        assertEquals(0, node.margin());
        assertEquals(BODY, node.forbidden());
        assertEquals(BODY, obstacle.body());
        assertEquals(0, obstacle.margin());
        assertEquals(BODY, obstacle.forbidden());
    }

    @Test
    void 正の小数の余白も本体に加算される() {
        Node node = new Node(ID, BODY, 0.25);
        Obstacle obstacle = new Obstacle("O", BODY, 0.25);

        assertEquals(0.25, node.margin());
        assertEquals(new Rect(189.75, 93.75, 120.5, 32.5), node.forbidden());
        assertEquals(new Rect(189.75, 93.75, 120.5, 32.5), obstacle.forbidden());
    }

    @Test
    void 余白4の禁止領域はXが186から314_Yが90から130() {
        // PoC の Gateway 外部ラベル「公開可否判断」[190, 94, 120, 32] と余白 4
        Obstacle label = new Obstacle("GTW-001002.label", BODY, 4);

        assertEquals(new Rect(186, 90, 128, 40), label.forbidden());
        assertEquals(186, label.forbidden().x());
        assertEquals(90, label.forbidden().y());
        assertEquals(314, label.forbidden().right());
        assertEquals(130, label.forbidden().bottom());
        // 余白込みの矩形から本体を復元するのではなく、本体をそのまま持つ
        assertEquals(new Rect(190, 94, 120, 32), label.body());
    }

    @Test
    void forbiddenを呼んでも本体と余白は変わらない() {
        Node node = new Node(ID, BODY, 4);

        Rect first = node.forbidden();
        Rect second = node.forbidden();

        assertEquals(first, second, "同じ図形からは同じ禁止領域が得られる");
        assertNotSame(first, second, "呼び出すたびに新しい矩形を作るので、要求ごとに 1 回だけ計算して使い回す");
        assertEquals(BODY, node.body());
        assertEquals(4, node.margin());
    }
    @Test
    void 不正な余白を拒否する() {
        double[] invalid = {-0.001, -4, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
        for (double margin : invalid) {
            IllegalArgumentException node = assertThrows(IllegalArgumentException.class, () -> new Node(ID, BODY, margin),
                    "Node 余白 " + margin);
            IllegalArgumentException obstacle = assertThrows(IllegalArgumentException.class,
                    () -> new Obstacle("O", BODY, margin), "Obstacle 余白 " + margin);
            assertTrue(node.getMessage().contains("margin"), node.getMessage());
            assertTrue(obstacle.getMessage().contains("margin"), obstacle.getMessage());
        }
    }

    @Test
    void 診断IDはノードならノードID_禁止領域ならそのID() {
        Node node = new Node(new NodeId("TSK-001017"), BODY, 0);
        Obstacle obstacle = new Obstacle("GTW-001002.label", BODY, 4);

        assertEquals("TSK-001017", node.diagnosticId());
        assertEquals("GTW-001002.label", obstacle.diagnosticId());
    }
}
