package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoutingResultTest {

    private static final RouteResult ROUTED_F1 = new RouteResult.Routed(
            RoutingFixtures.F1, Polyline.of(new Point(100, 110), new Point(400, 110)));
    private static final RouteResult FAILED_F2 = new RouteResult.Failed(
            new EdgeId("F2"), RouteFailureKind.NO_ROUTE, "経路が返らない");
    private static final RouteResult FAILED_F3 = new RouteResult.Failed(
            new EdgeId("F3"), RouteFailureKind.UNSUPPORTED_CONSTRAINT, "mode: via は未対応");

    @Test
    void 全辺成功() {
        RoutingResult result = new RoutingResult.Completed(List.of(ROUTED_F1));

        assertEquals("全辺成功", describe(result));
    }

    @Test
    void 一部失敗() {
        RoutingResult result = new RoutingResult.Completed(List.of(ROUTED_F1, FAILED_F2));

        assertEquals("一部失敗: [F2]", describe(result));
    }

    @Test
    void 全辺が経路探索に失敗() {
        RoutingResult result = new RoutingResult.Completed(List.of(FAILED_F2, FAILED_F3));

        assertEquals("全辺失敗: [F2, F3]", describe(result));
    }

    @Test
    void グラフ全体の失敗はエッジの数に関係なく1件() {
        RoutingResult result = new RoutingResult.Failed(
                RoutingFailureKind.EXECUTABLE_MISSING, "libavoid-server が見つからない");

        assertEquals("配線失敗 (EXECUTABLE_MISSING): libavoid-server が見つからない", describe(result));
    }

    /** default を書かない switch。サブタイプを追加し忘れるとコンパイルエラーになる。 */
    private static String describe(RoutingResult result) {
        return switch (result) {
            case RoutingResult.Completed(var results) -> {
                List<String> failed = results.stream()
                        .filter(RouteResult.Failed.class::isInstance)
                        .map(r -> r.edgeId().value())
                        .toList();
                if (failed.isEmpty()) {
                    yield "全辺成功";
                }
                yield failed.size() == results.size()
                        ? "全辺失敗: " + failed
                        : "一部失敗: " + failed;
            }
            case RoutingResult.Failed(var kind, var reason) -> "配線失敗 (" + kind + "): " + reason;
        };
    }

    @Test
    void エッジ単位の成否はレコードパターンで判別できる() {
        String routed = switch (ROUTED_F1) {
            case RouteResult.Routed(var edgeId, var route, var warnings) -> edgeId.value() + ": " + route.points().size() + "点";
            case RouteResult.Failed(var edgeId, var kind, var reason) -> edgeId.value() + ": " + kind;
        };
        String failed = switch (FAILED_F2) {
            case RouteResult.Routed(var edgeId, var route, var warnings) -> edgeId.value() + ": " + route.points().size() + "点";
            case RouteResult.Failed(var edgeId, var kind, var reason) -> edgeId.value() + ": " + kind;
        };

        assertEquals("F1: 2点", routed);
        assertEquals("F2: NO_ROUTE", failed);
        assertTrue(ROUTED_F1 instanceof RouteResult.Routed(var id, var route, var warnings) && id.value().equals("F1"));
    }

    @Test
    void 結果は要求と同じ順序でエッジIDで引ける() {
        RoutingResult.Completed completed = new RoutingResult.Completed(List.of(FAILED_F2, ROUTED_F1));

        assertEquals(List.of(new EdgeId("F2"), RoutingFixtures.F1),
                completed.results().stream().map(RouteResult::edgeId).toList());
        assertEquals(Optional.of(ROUTED_F1), completed.find(RoutingFixtures.F1));
        assertEquals(Optional.empty(), completed.find(new EdgeId("F9")));
        assertInstanceOf(RouteResult.Failed.class, completed.find(new EdgeId("F2")).orElseThrow());
    }

    @Test
    void エッジごとの結果は1件で不変() {
        assertThrows(IllegalArgumentException.class,
                () -> new RoutingResult.Completed(List.of(ROUTED_F1, ROUTED_F1)));

        List<RouteResult> mutable = new ArrayList<>(List.of(ROUTED_F1));
        RoutingResult.Completed completed = new RoutingResult.Completed(mutable);
        mutable.clear();
        assertEquals(List.of(ROUTED_F1), completed.results());
        assertThrows(UnsupportedOperationException.class, () -> completed.results().clear());
    }

    @Test
    void 結果一覧自体がnullなら拒否する() {
        // 例外を投げるのが明示的な検査か List.copyOf かには依存せず、例外の型だけを確認する
        assertThrows(NullPointerException.class, () -> new RoutingResult.Completed(null));
    }

    @Test
    void 結果一覧内のnull要素を拒否する() {
        // List.of は null を渡した時点で例外を投げるので、assertThrows の外でリストを作る
        List<RouteResult> withNull = Arrays.asList(ROUTED_F1, null);

        assertThrows(NullPointerException.class, () -> new RoutingResult.Completed(withNull));
    }

    @Test
    void 失敗は種別と空白でない理由を持つ() {
        assertEquals(RouteFailureKind.NO_ROUTE, ((RouteResult.Failed) FAILED_F2).kind());
        assertEquals(RoutingFailureKind.ABNORMAL_EXIT,
                new RoutingResult.Failed(RoutingFailureKind.ABNORMAL_EXIT, "exit=139").kind());
        assertThrows(IllegalArgumentException.class,
                () -> new RouteResult.Failed(RoutingFixtures.F1, RouteFailureKind.NO_ROUTE, " "));
        assertThrows(IllegalArgumentException.class,
                () -> new RoutingResult.Failed(RoutingFailureKind.TIMEOUT, ""));
        assertThrows(NullPointerException.class,
                () -> new RouteResult.Failed(RoutingFixtures.F1, null, "x"));
    }

    @Test
    void 失敗の種別は発生単位で分かれている() {
        // グラフ全体: 処理自体が完了しなかった原因
        assertEquals(5, RoutingFailureKind.values().length);
        // エッジ単位: 処理は完了し、そのエッジだけが得られなかった原因
        assertEquals(4, RouteFailureKind.values().length);
    }
}
