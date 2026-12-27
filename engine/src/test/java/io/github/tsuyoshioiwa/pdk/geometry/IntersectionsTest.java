package io.github.tsuyoshioiwa.pdk.geometry;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 線分と矩形の内部交差の判定。テストデータは PoC の Gateway 外部ラベル「公開可否判断」と
 * 余白 4px を含む禁止領域 [186, 90, 128, 40] (X は 186〜314、Y は 90〜130)。
 */
class IntersectionsTest {

    /** 余白込みの禁止領域。 */
    private static final Rect FORBIDDEN = new Rect(190, 94, 120, 32).expand(4);
    private static final Rect NODE_A = new Rect(0, 80, 100, 60);
    private static final Rect NODE_B = new Rect(400, 80, 100, 60);

    @Test
    void 負例_直線は禁止領域の内部を通る() {
        Segment straight = Segment.of(100, 110, 400, 110);

        assertTrue(Intersections.crossesInterior(straight, FORBIDDEN));
    }

    @Test
    void 正例_上に迂回する折れ線は通らない() {
        Polyline above = Polyline.of(new Point(100, 110), new Point(143, 110), new Point(143, 86),
                new Point(357, 86), new Point(357, 110), new Point(400, 110));

        assertFalse(Intersections.crossesInterior(above, FORBIDDEN));
        for (Segment segment : above.segments()) {
            assertFalse(Intersections.crossesInterior(segment, FORBIDDEN), segment.toString());
        }
    }

    @Test
    void 正例_下に迂回する折れ線も通らない() {
        Polyline below = Polyline.of(new Point(100, 110), new Point(143, 110), new Point(143, 134),
                new Point(357, 134), new Point(357, 110), new Point(400, 110));

        assertFalse(Intersections.crossesInterior(below, FORBIDDEN));
    }

    @Test
    void 境界に触れるだけなら交差しない() {
        // 上辺と左辺の上を走る線分
        assertFalse(Intersections.crossesInterior(Segment.of(186, 90, 314, 90), FORBIDDEN));
        assertFalse(Intersections.crossesInterior(Segment.of(186, 90, 186, 130), FORBIDDEN));
        // 角から外へ出る線分、外から角で終わる線分
        assertFalse(Intersections.crossesInterior(Segment.of(186, 90, 150, 90), FORBIDDEN));
        assertFalse(Intersections.crossesInterior(Segment.of(150, 54, 186, 90), FORBIDDEN));
        // 対角線が左上の角を 1 点だけ通って外に出る場合 (通過の前後とも矩形の外)
        assertFalse(Intersections.crossesInterior(Segment.of(222, 54, 150, 126), FORBIDDEN));
        // 下辺の下で終わる縦線
        assertFalse(Intersections.crossesInterior(Segment.of(250, 130, 250, 200), FORBIDDEN));
    }

    @Test
    void 境界から内部へ入る線分は交差する() {
        assertTrue(Intersections.crossesInterior(Segment.of(186, 110, 250, 110), FORBIDDEN));
        assertTrue(Intersections.crossesInterior(Segment.of(250, 80, 250, 140), FORBIDDEN));
        assertTrue(Intersections.crossesInterior(Segment.of(200, 100, 300, 120), FORBIDDEN), "内部の斜め線");
        assertTrue(Intersections.crossesInterior(Segment.of(100, 4, 300, 204), FORBIDDEN), "角を通過して内部へ入る斜め線");
        assertTrue(Intersections.crossesInterior(Segment.of(150, 54, 222, 126), FORBIDDEN), "左上の角を通過して内部へ入る斜め線");
    }

    @Test
    void 長さ0の線分は点として扱う() {
        assertTrue(Intersections.crossesInterior(Segment.of(250, 110, 250, 110), FORBIDDEN));
        assertFalse(Intersections.crossesInterior(Segment.of(186, 110, 186, 110), FORBIDDEN), "境界上の点");
        assertFalse(Intersections.crossesInterior(Segment.of(10, 10, 10, 10), FORBIDDEN));
    }

    @Test
    void 接続元と接続先の境界に触れる経路は侵入と誤判定しない() {
        // A の右側の接続点 (100, 110) から B の左側の接続点 (400, 110) への直線。
        // 始点は A の境界、終点は B の境界に載るが、どちらの内部も通らない。
        Polyline route = Polyline.of(new Point(100, 110), new Point(400, 110));

        assertFalse(Intersections.crossesInterior(route, NODE_A));
        assertFalse(Intersections.crossesInterior(route, NODE_B));
    }

    @Test
    void ノードの内部から始まる経路は検出する() {
        // 経路探索に失敗したとき libavoid が返す退化した直線の例。始点が A の内部にずれる。
        Polyline degenerate = Polyline.of(new Point(50, 110), new Point(450, 110));

        assertTrue(Intersections.crossesInterior(degenerate, NODE_A));
        assertTrue(Intersections.crossesInterior(degenerate, NODE_B));
    }

    @Test
    void 経路の折れ返しは区間ごとに判定する() {
        // 1 区間目は上辺の上を走り、右上の角から 2 区間目で内部に入る
        Polyline route = Polyline.of(new Point(186, 90), new Point(314, 90), new Point(300, 110));

        assertFalse(Intersections.crossesInterior(route.segments().get(0), FORBIDDEN));
        assertTrue(Intersections.crossesInterior(route.segments().get(1), FORBIDDEN));
        assertTrue(Intersections.crossesInterior(route, FORBIDDEN));
    }

    @Test
    void nullを拒否する() {
        assertThrows(NullPointerException.class, () -> Intersections.crossesInterior((Segment) null, FORBIDDEN));
        assertThrows(NullPointerException.class,
                () -> Intersections.crossesInterior(Segment.of(0, 0, 1, 1), null));
        assertThrows(NullPointerException.class, () -> Intersections.crossesInterior((Polyline) null, FORBIDDEN));
    }
}
