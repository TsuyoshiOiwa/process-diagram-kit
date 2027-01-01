package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * グループ実行の結果 ({@link RoutingExecutor#execute(RoutingExecutionInput)})。探索グループ (AUTO・VIA) の配線の診断、
 * 確定した経路、中断の有無を持つ (ADR-0021 決定2、ADR-0023 決定3)。FIXED の経路はここに含まれず、
 * FIXED 検査のゲート ({@link FixedGateResult#routes()}) が別に返す。
 *
 * <p><b>経路の公開。</b>診断に ERROR が 1 件でもあれば {@link #routes()} は空である (確定経路を公開しない)。
 * 成功した辺があっても、失敗した辺を省いた図や直線で代替した図を後続が作らないようにするためである
 * (ADR-0021 決定2)。WARNING だけなら全辺の経路を返す。
 *
 * <p><b>中断。</b>{@link #aborted()} は、あるグループがグラフ全体の失敗 ({@link RoutingResult.Failed}) を返して、
 * それ以降のグループを実行しなかったときに {@code true} である。辺単位の失敗 ({@code RouteResult.Failed}) だけなら
 * 全グループを実行するので {@code false} である。中断は診断だけからは導けない (どちらの失敗も ROUTING の ERROR で、
 * コードを routing の列挙と照合しない限り区別できない。application はコードを解釈しない) ので、独立した成分として持つ。
 * 中断していれば診断に ERROR が 1 件以上ある (失敗したグループの分)。
 *
 * <p>この型は不変で、複数スレッドから同じインスタンスを使える。
 *
 * @param diagnostics 配線の診断 ({@link Phase#ROUTING})。辺単位の失敗 (ERROR)、成功した経路の警告 (WARNING)、
 *                    グラフ全体の失敗 (ERROR 1 件、対象は失敗したグループの全辺 ID) を集めたもの。並びは収集順
 *                    (グループは {@code RoutingPlan.groups()} の順、グループ内は要求の辺の順 = 辺 ID の辞書順、
 *                    辺の中は警告の並び順)。整列はしない (呼び出し側が集約の最後に {@link Diagnostics#sorted(List)} を
 *                    1 回呼ぶ)。不変。未実行のグループ・辺の診断は含まない
 * @param routes      探索 (AUTO・VIA) の確定経路。辺 ID → 点列 (ルーターが返した {@link Polyline} をそのまま)。
 *                    並びは辺 ID の辞書順。不変。ERROR が 1 件でもあれば空 (確定経路を公開しない)。FIXED と、
 *                    グループ全体が失敗した辺は含まない
 * @param aborted     グラフ全体の失敗で後続のグループを実行しなかったとき {@code true}
 */
public record RoutingExecutionResult(List<BuildDiagnostic> diagnostics, Map<EdgeId, Polyline> routes, boolean aborted) {

    /**
     * コンストラクタ。{@code routes} は辺 ID の辞書順に並べ替えて持つ。
     *
     * @throws NullPointerException {@code diagnostics}、{@code routes}、その要素・キー・値が null の場合
     */
    public RoutingExecutionResult {
        Objects.requireNonNull(diagnostics, "diagnostics");
        for (BuildDiagnostic diagnostic : diagnostics) {
            Objects.requireNonNull(diagnostic, "diagnostics must not contain null");
        }
        diagnostics = List.copyOf(diagnostics);
        Objects.requireNonNull(routes, "routes");
        List<EdgeId> ids = new ArrayList<>(routes.keySet());
        for (EdgeId id : ids) {
            Objects.requireNonNull(id, "routes must not contain null key");
            Objects.requireNonNull(routes.get(id), "routes must not contain null value");
        }
        ids.sort(Comparator.comparing(EdgeId::value));
        Map<EdgeId, Polyline> sorted = new LinkedHashMap<>();
        for (EdgeId id : ids) {
            sorted.put(id, routes.get(id));
        }
        routes = Collections.unmodifiableMap(sorted);
    }
}
