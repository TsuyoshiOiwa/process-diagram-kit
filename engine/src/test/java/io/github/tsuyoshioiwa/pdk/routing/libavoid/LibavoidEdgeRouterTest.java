package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.FixedRoute;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFixtures;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 自動配線の対象がない要求の扱いと、ひな型の確認。ネイティブ実行ファイルは起動しない。
 * 実プロセスを呼ぶ結合試験は配線を実装する段階で別に作る。
 *
 * <p>edges が空の要求の期待値は配線処理を実装した後も変わらない。
 * 非空要求の期待値はひな型の間だけ有効で、配線処理を実装した時点で変わる (テストのコメント参照)。
 */
class LibavoidEdgeRouterTest {

    @Test
    void 空の要求は結果なしのCompletedを返す() {
        RoutingResult result = new LibavoidEdgeRouter().route(
                new RoutingRequest(List.of(), List.of(), List.of()));

        assertEquals(List.of(), completed(result).results());
    }

    @Test
    void 固定経路だけなら結果に加えず元の固定経路も変えない() {
        FixedRoute fixed = new FixedRoute(
                new EdgeId("F2"), Polyline.of(new Point(100, 140), new Point(400, 140)));
        RoutingRequest request = new RoutingRequest(
                List.of(RoutingFixtures.OBSTACLE_A, RoutingFixtures.OBSTACLE_B),
                List.of(),
                List.of(fixed));

        RoutingResult result = new LibavoidEdgeRouter().route(request);

        // 固定経路は呼び出し元が保持し、結果一覧には追加しない
        assertEquals(List.of(), completed(result).results());
        assertEquals(List.of(fixed), request.fixedRoutes());
    }

    @Test
    void 障害物だけなら結果なしのCompletedを返す() {
        RoutingRequest request = new RoutingRequest(
                List.of(RoutingFixtures.OBSTACLE_A, RoutingFixtures.OBSTACLE_B, RoutingFixtures.LABEL),
                List.of(),
                List.of());

        RoutingResult result = new LibavoidEdgeRouter().route(request);

        assertEquals(List.of(), completed(result).results());
    }

    @Test
    void null要求は拒否する() {
        assertThrows(NullPointerException.class, () -> new LibavoidEdgeRouter().route(null));
    }

    @Test
    void 自動配線の対象がある要求は未実装を明示する() {
        // 非空要求を空の成功に変換しておらず、障害物と固定経路が空でも edges があれば早期リターンしない。
        // 配線処理を実装した時点で UnsupportedOperationException は投げられなくなり、
        // 期待値は F1 の結果を1件持つ Completed に変わる (実プロセスを起動するようになるので、確認は結合試験で行う)。
        // そのときも「results が空の Completed にならない」ことは変わらない
        assertThrows(UnsupportedOperationException.class,
                () -> new LibavoidEdgeRouter().route(RoutingFixtures.labelCase()));
        assertThrows(UnsupportedOperationException.class, () -> new LibavoidEdgeRouter().route(
                new RoutingRequest(List.of(), List.of(RoutingFixtures.EDGE_F1), List.of())));
    }

    @Test
    void ELK_Libavoidのクラスが依存解決されている() throws ClassNotFoundException {
        Class<?> provider = Class.forName("org.eclipse.elk.alg.libavoid.LibavoidLayoutProvider");
        Class<?> server = Class.forName("org.eclipse.elk.alg.libavoid.server.LibavoidServer");

        assertEquals("org.eclipse.elk.core.AbstractLayoutProvider", provider.getSuperclass().getName());
        assertEquals("org.eclipse.elk.alg.libavoid.server.LibavoidServer", server.getName());
    }

    /** グラフ全体の失敗ではなく完了として返っていることを確認して返す。 */
    private static RoutingResult.Completed completed(RoutingResult result) {
        return assertInstanceOf(RoutingResult.Completed.class, result);
    }
}
