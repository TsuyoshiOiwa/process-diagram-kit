package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.application.RoutingPlan.RoutingGroup;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.EdgeRouter;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RouteWarning;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * グループ実行。配線計画の探索グループ (AUTO・VIA) を順に {@link EdgeRouter} に渡し、結果と失敗を集約する
 * (ADR-0021 決定1・2、ADR-0022 決定2 の工程 5 と決定4、ADR-0023 決定2・3)。
 *
 * <p><b>呼び出し回数と順序。</b>{@link RoutingPlan#groups()} の順 (最小辺 ID の辞書順) に、空でない要求のグループを
 * それぞれ 1 回だけ {@link EdgeRouter#route} に渡す。グループの要求 ({@link RoutingGroup#request()}) をそのまま渡す。
 * 1 グループが 1 グラフであり、VIA の再探索 (routing の内部で最大 16 起動) はこの呼び出し回数には数えない。
 * 探索グループがなければ (FIXED だけ、辺なし) ルーターを呼ばない。FIXED は探索に入っていないので呼び出しに関係しない
 * (FIXED を探索結果の不足として扱わない)。
 *
 * <p><b>停止規則 (失敗の単位で決める)。</b>
 * <ul>
 *   <li>{@link RoutingResult.Failed} (グラフ全体の失敗) -- それまでの診断を保持し、失敗したグループの全辺 ID を対象とする
 *       ERROR 1 件を追加して即時中断する。後続グループは呼ばない。原因 (TIMEOUT、EXECUTABLE_MISSING など) で
 *       継続可否を分けない (ADR-0021 決定2、ADR-0023 決定3)。</li>
 *   <li>{@link RoutingResult.Completed} -- グラフの処理が完了したことを表し、全辺の成功を意味しない。辺ごとの結果を辺 ID で
 *       対応付け、成功した経路と警告、辺単位の失敗 ({@code RouteResult.Failed}) を集めて次のグループへ進む
 *       (辺失敗だけなら最後まで実行する。失敗の種別で継続規則を変えない)。</li>
 * </ul>
 * 全グループが終わったとき (または中断したとき) に ERROR が 1 件でもあれば、確定経路は公開しない (空を返す)。
 * WARNING だけなら経路を返す。未実行のグループの辺に診断を作らない。整列は呼び出し側が最後に 1 回行う。
 *
 * <p><b>ルーターの応答の対応付け。</b>{@code Completed} の結果は位置ではなく辺 ID で対応させる (返却順には依らない。
 * グループ内の診断の並びは要求の辺の順になる)。応答が要求をカバーしない場合 (要求した辺の結果がない、要求にない辺 ID の
 * 結果がある) や null が返った場合は {@link EdgeRouter} の契約違反である。図の内容の不成立ではないので例外にする
 * (黙って辺を省いた経路を公開しない)。
 *
 * <p><b>期限、並列、リトライ。</b>この実行器は全体の期限を設けない (各呼び出しにはルーターの実装のプロセス期限が適用される。
 * グループ数は有限である)。グループは直列に 1 つずつ実行し、並列に起動しない。独自のリトライ、失敗した辺の代替経路もしない。
 * ルーターが投げた例外はそのまま伝える (グラフ全体の失敗に変換しない)。
 *
 * <p>状態を持たず、外部プロセスもファイルも使わない (外部プロセスはルーターの実装が起動する)。複数スレッドから呼べる
 * (同時に使う {@link EdgeRouter} の実装のスレッド安全性はその実装に従う)。入力の計画を変更しない。
 * 診断の文言は作らず、routing の文言を {@link Diagnostics} で引き継ぐだけである。
 */
public final class RoutingExecutor {

    private RoutingExecutor() {
    }

    /**
     * 配線計画の探索グループを順に実行し、診断と確定経路を集める。
     *
     * @param input 配線計画とルーター
     * @return 配線の診断 (収集順。整列は呼び出し側で)、確定経路 (辺 ID の辞書順。ERROR があれば空)、
     *         {@link RoutingExecutionResult#aborted()} (グラフ全体の失敗で後続グループを実行しなかったか)
     * @throws NullPointerException {@code input} が null の場合、ルーターが null を返した場合
     * @throws IllegalArgumentException ルーターが {@link RoutingResult.Completed} を返したのに、要求した辺の結果が欠けているか、
     *         要求にない辺 ID の結果を含む場合 (ルーターの実装の契約違反)
     */
    public static RoutingExecutionResult execute(RoutingExecutionInput input) {
        Objects.requireNonNull(input, "input");
        List<BuildDiagnostic> diagnostics = new ArrayList<>();
        Map<EdgeId, Polyline> routes = new HashMap<>();
        boolean aborted = false;
        for (RoutingGroup group : input.plan().groups()) {
            RoutingRequest request = group.request();
            if (request.edges().isEmpty()) {
                // 空の要求は呼ばない (配線計画の結果にはない。手で組んだ計画でも呼び出し回数を「非空のグループの数」に保つ)
                continue;
            }
            RoutingResult result = Objects.requireNonNull(input.router().route(request), "router returned null");
            if (result instanceof RoutingResult.Failed failed) {
                // グラフ全体の失敗は 1 件。それまでの診断は保持し、後続グループは呼ばない (ADR-0021 決定2、ADR-0023 決定3)
                diagnostics.add(Diagnostics.fromRoutingFailure(failed, edgeIds(request)));
                aborted = true;
                break;
            }
            collect((RoutingResult.Completed) result, request, diagnostics, routes);
        }
        // ERROR が 1 件でもあれば確定経路を公開しない (ADR-0021 決定2)。WARNING だけなら経路を返す
        return new RoutingExecutionResult(diagnostics, Diagnostics.hasErrors(diagnostics) ? Map.of() : routes, aborted);
    }

    /**
     * グラフが完了した結果を辺 ID で対応付け、経路と診断を集める。グループ内の診断の並びは要求の辺の順 (辺 ID の辞書順) で、
     * ルーターの返却順には依らない。結果が重複することはない ({@link RoutingResult.Completed} の構築時検査) なので、
     * 要求の各辺に結果があり、要求にない辺 ID が結果にあれば、要求をちょうどカバーする。
     */
    private static void collect(RoutingResult.Completed completed, RoutingRequest request,
                                List<BuildDiagnostic> diagnostics, Map<EdgeId, Polyline> routes) {
        String group = request.edges().get(0).edgeId().value();
        Set<EdgeId> requested = new HashSet<>();
        for (RouteRequest edge : request.edges()) {
            requested.add(edge.edgeId());
        }
        Map<EdgeId, RouteResult> byId = new HashMap<>();
        List<String> foreign = new ArrayList<>();
        for (RouteResult routeResult : completed.results()) {
            byId.put(routeResult.edgeId(), routeResult);
            if (!requested.contains(routeResult.edgeId())) {
                foreign.add(routeResult.edgeId().value());
            }
        }
        List<String> missing = new ArrayList<>();
        for (RouteRequest edge : request.edges()) {
            if (!byId.containsKey(edge.edgeId())) {
                missing.add(edge.edgeId().value());
            }
        }
        if (!foreign.isEmpty()) {
            throw new IllegalArgumentException(
                    "routing result of group " + group + " contains edges not in the request: " + foreign);
        }
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException(
                    "routing result of group " + group + " is missing results for edges: " + missing);
        }
        for (RouteRequest edge : request.edges()) {
            RouteResult routeResult = byId.get(edge.edgeId());
            switch (routeResult) {
                case RouteResult.Failed failed -> diagnostics.add(Diagnostics.fromRouteFailure(failed));
                case RouteResult.Routed routed -> {
                    // 経路はルーターが返した点列そのまま (正規化もコピーもしない)
                    routes.put(routed.edgeId(), routed.route());
                    for (RouteWarning warning : routed.warnings()) {
                        diagnostics.add(Diagnostics.fromRouteWarning(warning));
                    }
                }
            }
        }
    }

    /** 要求に含まれていた全辺 ID (要求の並び順)。グラフ全体の失敗の対象にする。 */
    private static List<EdgeId> edgeIds(RoutingRequest request) {
        List<EdgeId> ids = new ArrayList<>(request.edges().size());
        for (RouteRequest edge : request.edges()) {
            ids.add(edge.edgeId());
        }
        return ids;
    }
}
