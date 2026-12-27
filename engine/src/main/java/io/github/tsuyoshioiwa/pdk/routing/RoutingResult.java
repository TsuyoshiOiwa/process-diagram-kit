package io.github.tsuyoshioiwa.pdk.routing;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * グラフ全体の配線結果。2階層に分けて、失敗の発生単位を区別する。
 *
 * <p>{@link Completed} は配線処理が完了したことを表し、個々のエッジの成功までは保証しない。
 * 実行ファイルの欠落などグラフ全体の失敗は {@link Failed} 1件で返し、エッジの数だけ並べない。
 *
 * <p>表せる状態は次のとおり。
 * <table>
 *   <tr><th>状態</th><th>結果</th></tr>
 *   <tr><td>全辺成功</td><td>Completed + Routed のみ</td></tr>
 *   <tr><td>一部失敗</td><td>Completed + Routed / Failed の混在</td></tr>
 *   <tr><td>全辺が経路探索に失敗</td><td>Completed + Failed のみ</td></tr>
 *   <tr><td>配線エンジン自体が異常終了</td><td>Failed</td></tr>
 * </table>
 */
public sealed interface RoutingResult permits RoutingResult.Completed, RoutingResult.Failed {

    /**
     * 配線処理が完了したことを表す。
     *
     * <p>{@link RoutingRequest#edges()} に含まれる各エッジについて、同じIDの結果をちょうど1件、
     * 入力と同じ順序で返す。入力に存在しないID、重複IDを結果に含めない。
     * 応答にエッジが欠落していても成功扱いにしない。欠落の扱いは ADR-0002 に従い、
     * 経路探索失敗を表すと確認できない限りグラフ全体の失敗にする。
     * {@link FixedRoute} はこの契約の対象外。
     *
     * @param results エッジごとの結果。不変
     */
    record Completed(List<RouteResult> results) implements RoutingResult {

        public Completed {
            results = immutableCopy(results);
            Set<EdgeId> seen = new HashSet<>();
            for (RouteResult result : results) {
                if (!seen.add(result.edgeId())) {
                    throw new IllegalArgumentException(
                            "duplicate result for edge: " + result.edgeId().value());
                }
            }
        }

        /** 指定したエッジの結果を返す。 */
        public Optional<RouteResult> find(EdgeId edgeId) {
            Objects.requireNonNull(edgeId, "edgeId");
            return results.stream().filter(r -> r.edgeId().equals(edgeId)).findFirst();
        }

        private static <T> List<T> immutableCopy(List<T> list) {
            Objects.requireNonNull(list, "results");
            for (T element : list) {
                Objects.requireNonNull(element, "results must not contain null");
            }
            return List.copyOf(list);
        }
    }

    /**
     * 配線処理自体が完了しなかったことを表す。
     *
     * @param kind   グラフ全体の失敗の種別
     * @param reason 失敗の理由。原因を特定できる内容にする
     */
    record Failed(RoutingFailureKind kind, String reason) implements RoutingResult {

        public Failed {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(reason, "reason");
            if (reason.isBlank()) {
                throw new IllegalArgumentException("reason must not be blank");
            }
        }
    }
}
