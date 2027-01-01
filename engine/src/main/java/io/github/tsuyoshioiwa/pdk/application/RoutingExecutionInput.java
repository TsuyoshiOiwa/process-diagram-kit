package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.routing.EdgeRouter;

import java.util.Objects;

/**
 * グループ実行 ({@link RoutingExecutor#execute(RoutingExecutionInput)}) の入力。配線計画の探索グループと、
 * グループごとに呼ぶ {@link EdgeRouter} を持つ (ADR-0021 決定1・2、ADR-0022 決定2 の工程 5)。
 *
 * <p><b>ルーターは呼び出し側が差し替えられる。</b>この入力は特定の {@link EdgeRouter} の実装に依存しない。
 * 呼び出し側は実プロセスを使う実装を渡しても、呼ばれた要求と返す応答を記録する偽の実装を渡してもよい
 * (試験は偽のルーターで、呼び出しの回数・順序と停止の制御を検証する)。実行器は
 * {@link RoutingPlan#groups()} の各グループの {@link RoutingPlan.RoutingGroup#request()} をそのまま
 * {@link EdgeRouter#route} に渡す (要求を組み直さず、コピーもしない)。
 *
 * <p>この型は不変で、複数スレッドから同じインスタンスを使える。{@code plan} は
 * {@link RoutingPlanner#plan(RoutingPlanInput)} が返した不変の計画をそのまま参照する。
 *
 * @param plan   配線計画。{@link RoutingPlan#groups()} だけを使う ({@link RoutingPlan#fixedGroups()} と
 *               {@link RoutingPlan#edgeObstacles()} は見ない。FIXED の経路は FIXED 検査のゲートが別に返す)
 * @param router 空でない探索グループごとに 1 回呼ぶルーター。null は認めない
 */
public record RoutingExecutionInput(RoutingPlan plan, EdgeRouter router) {

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code plan} または {@code router} が null の場合
     */
    public RoutingExecutionInput {
        Objects.requireNonNull(plan, "plan");
        Objects.requireNonNull(router, "router");
    }
}
