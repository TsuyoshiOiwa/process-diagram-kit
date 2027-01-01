package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.layout.EdgeLabelResult;
import io.github.tsuyoshioiwa.pdk.layout.LayoutEngine;
import io.github.tsuyoshioiwa.pdk.layout.LayoutResult;
import io.github.tsuyoshioiwa.pdk.layout.PlacedEdge;
import io.github.tsuyoshioiwa.pdk.layout.PlacedEdgeLabel;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * ビルドの入口。解決済み相当の入力から Scene 直前までの工程 (図形配置 → FIXED 検査 → 配線 → 辺ラベル配置) をひとつの
 * 呼び出しで実行し、Scene に渡す情報と整列済みの診断を返す (ADR-0022 決定2 の工程 3〜6、決定4)。
 *
 * <p><b>処理の順と停止条件。</b>工程ごとに検出できる診断をすべて集め、ERROR が 1 件でもあれば次の工程を呼ばない
 * (ADR-0022 決定4: 「成功した要素だけで後続へ進まない」)。WARNING だけなら次の工程へ進む。止まってもそれまでの診断は
 * 失われない。
 *
 * <table>
 *   <caption>工程と、ERROR があるときに呼ばないもの</caption>
 *   <tr><th>順</th><th>工程</th><th>呼ぶもの</th><th>ERROR があれば呼ばないもの</th></tr>
 *   <tr><td>3</td><td>図形配置</td><td>{@link LayoutEngine#layout}</td>
 *       <td>配線計画、FIXED 検査、ルーター、辺ラベル配置 (配置に成功した要素だけで進まない)</td></tr>
 *   <tr><td>4</td><td>配線計画と FIXED 検査</td><td>{@link RoutingPlanner#plan}、{@link FixedGate#check}</td>
 *       <td>ルーター、辺ラベル配置 ({@link FixedGateResult#proceeds()} が false。外部プロセスを起動しない)</td></tr>
 *   <tr><td>5</td><td>配線 (AUTO・VIA)</td><td>{@link RoutingExecutor#execute} (ルーター)</td>
 *       <td>辺ラベル配置 (辺失敗もグラフ全体の失敗も同じ。配線グループ内の即時中断は {@link RoutingExecutor} が行う)</td></tr>
 *   <tr><td>6</td><td>辺ラベル配置</td><td>{@link EdgeLabeler} (ラベル付きの辺ごとに 1 回)</td>
 *       <td>確定経路と辺ラベルの公開 (Scene へ進まない)</td></tr>
 * </table>
 *
 * <p><b>確定経路。</b>FIXED の経路は {@link FixedGateResult#routes()} (検査済みの元の点列)、AUTO・VIA の経路は
 * {@link RoutingExecutionResult#routes()} (ルーターが返した点列) から、辺 ID でまとめる。配置に成功した全辺を過不足なく
 * 持つ (FIXED を探索結果の不足として扱わない)。点列は変えない。
 *
 * <p><b>辺ラベル。</b>ラベル付きの辺 (AUTO・VIA・FIXED のいずれも) を辺 ID の辞書順に 1 回ずつ
 * {@link EdgeLabeler#place} に渡す。入力の点列はその辺の確定経路そのものである。警告は WARNING、不成立
 * ({@link EdgeLabelResult#failure()}) は ERROR に変換する ({@link Diagnostics#fromEdgeLabelResult})。不成立は
 * 配置できないので Scene へ進まない (配置に必須の情報が欠けたまま SVG を出力しない。ADR-0016 決定8)。
 * 配置できた辺だけが {@link BuildResult#labels()} に入る。
 *
 * <p><b>診断。</b>各工程の診断を変換して集め (収集順は工程の順)、最後に {@link Diagnostics#sorted} で 1 回だけ整列する。
 * ERROR が 1 件でもあれば確定経路と辺ラベルは公開しない (空)。WARNING だけなら全辺の経路を返す。
 *
 * <p><b>入力と diagram。</b>入力の形と diagram の接続点は {@link BuildInput} を参照。原本 (YAML) の読込、参照解決、
 * Scene の生成、Scene 幾何検査、SVG 出力はしない。返すのは Scene 直前までである。
 *
 * <p><b>例外は呼び出し側の誤りだけ。</b>null、入力の検査 ({@link BuildInput} のコンストラクタ)、z や余白の欠落
 * ({@link RoutingPlanner#plan})、FIXED の辺に対応する配置指定の欠落 ({@link FixedGate#check})、ルーターの応答の契約違反
 * ({@link RoutingExecutor#execute})、辺ラベル配置が null を返した場合や別の辺の結果を返した場合。図の内容の不成立
 * (配置の失敗、FIXED の形式、配線の失敗、ラベルの不成立) は例外ではなく {@link BuildResult#diagnostics()} で返る。
 *
 * <p><b>スレッド安全性。</b>状態を持たず (フィールドなし)、外部ライブラリもファイルも使わない。複数スレッドから呼べる
 * (同時に使う {@link io.github.tsuyoshioiwa.pdk.routing.EdgeRouter} と {@link EdgeLabeler} の実装のスレッド安全性はその実装に
 * 従う)。{@link LayoutEngine} は状態を持たない。入力のリストも写像も変更しない。呼び出しは同期・ブロッキング
 * (ルーターの実装が外部プロセスを起動する)。ビルド全体の期限は設けない (各呼び出しにはルーターの実装のプロセス期限が
 * 適用される)。
 */
public final class BuildPipeline {

    private BuildPipeline() {
    }

    /**
     * 図形配置から辺ラベル配置までを実行する。
     *
     * @param input 解決済み相当の入力と、差し替え可能な部品 (ルーター、辺ラベル配置)
     * @return 配置結果、辺 ID ごとの確定経路と辺ラベル (ERROR があれば空)、表示順に整列した診断
     * @throws NullPointerException {@code input} が null の場合、辺ラベル配置が null を返した場合
     * @throws IllegalArgumentException {@link RoutingPlanner#plan} (z・余白の欠落、重複 ID)、{@link FixedGate#check}
     *         (FIXED の辺に対応する配置指定の欠落・不整合)、{@link RoutingExecutor#execute} (ルーターの応答の契約違反)、
     *         または辺ラベル配置が渡した辺と別の辺 ID の結果を返した場合 (いずれも呼び出し側の誤り)
     * @throws IllegalStateException 配置に成功した辺の経路が FIXED と探索のどちらにもなく、または両方にある場合
     *         (配線計画と各工程の契約からは起こらない)
     */
    public static BuildResult run(BuildInput input) {
        Objects.requireNonNull(input, "input");
        List<BuildDiagnostic> collected = new ArrayList<>();

        // 工程 3. 図形配置。診断をすべて集め、ERROR が 1 件でもあれば次工程へ進まない (ADR-0022 決定4)
        LayoutResult layout = new LayoutEngine().layout(input.layout());
        collected.addAll(Diagnostics.fromLayout(layout.diagnostics()));
        if (Diagnostics.hasErrors(collected)) {
            return stopped(input, layout, collected);
        }

        // 工程 4. 辺ごとの障害物判定と FIXED の検査。明示方向の有無は layout へ渡した辺の配置指定から辺 ID で引く
        RoutingPlan plan = RoutingPlanner.plan(
                new RoutingPlanInput(layout, input.shapeZ(), input.shapeMargin(), input.edgeZ()));
        FixedGateResult fixed = FixedGate.check(
                new FixedGateInput(input.diagramId(), plan, input.layout().edges()));
        collected.addAll(fixed.diagnostics());
        if (!fixed.proceeds()) {
            // FIXED の形式や明示方向の ERROR。外部プロセスを起動しない (ADR-0022 決定4)
            return stopped(input, layout, collected);
        }

        // 工程 5. AUTO・VIA の配線。グループ内の即時中断は RoutingExecutor が行う
        RoutingExecutionResult routing = RoutingExecutor.execute(new RoutingExecutionInput(plan, input.router()));
        collected.addAll(routing.diagnostics());
        if (Diagnostics.hasErrors(routing.diagnostics())) {
            return stopped(input, layout, collected);
        }

        // 工程 6. 全辺の経路が確定したあとに、ラベル付きの辺を辺 ID の順に配置する
        Map<EdgeId, Polyline> routes = routes(layout, fixed.routes(), routing.routes());
        Map<EdgeId, PlacedEdgeLabel> labels = new LinkedHashMap<>();
        for (PlacedEdge edge : layout.edges()) {
            EdgeLabelCondition condition = input.edgeLabels().get(edge.id());
            if (condition == null) {
                continue;
            }
            EdgeId id = new EdgeId(edge.id());
            EdgeLabelResult result = Objects.requireNonNull(
                    input.labeler().place(condition.spec(edge.id(), routes.get(id).points())),
                    "labeler returned null");
            if (!edge.id().equals(result.edgeId())) {
                throw new IllegalArgumentException("labeler returned a result for edge " + result.edgeId()
                        + " but was asked for edge " + edge.id());
            }
            collected.addAll(Diagnostics.fromEdgeLabelResult(result));
            if (result.label() != null) {
                labels.put(id, result.label());
            }
        }
        // 辺ラベルの不成立は ERROR。配置に必須の情報が欠けたまま確定経路とラベルを公開しない
        if (Diagnostics.hasErrors(collected)) {
            return stopped(input, layout, collected);
        }
        return new BuildResult(input, layout, routes, labels, Diagnostics.sorted(collected));
    }

    /** 途中で止まった結果。確定経路と辺ラベルは公開せず、診断は整列して返す。 */
    private static BuildResult stopped(BuildInput input, LayoutResult layout, List<BuildDiagnostic> collected) {
        return new BuildResult(input, layout, Map.of(), Map.of(), Diagnostics.sorted(collected));
    }

    /**
     * FIXED の経路 (検査済みの元の点列) と AUTO・VIA の経路 (ルーターの点列) を辺 ID でまとめる。配置に成功した全辺を
     * 過不足なく持ち、辺 ID の辞書順に並べる。点列は変えない。FIXED を探索結果の不足として扱わない。
     */
    private static Map<EdgeId, Polyline> routes(LayoutResult layout, Map<EdgeId, Polyline> fixed,
                                                 Map<EdgeId, Polyline> searched) {
        Map<EdgeId, Polyline> routes = new LinkedHashMap<>(layout.edges().size());
        for (PlacedEdge edge : layout.edges()) {
            EdgeId id = new EdgeId(edge.id());
            Polyline fromFixed = fixed.get(id);
            Polyline fromSearch = searched.get(id);
            if (fromFixed != null && fromSearch != null) {
                throw new IllegalStateException("edge " + edge.id() + " is both FIXED and searched");
            }
            if (fromFixed == null && fromSearch == null) {
                throw new IllegalStateException("route of edge " + edge.id() + " is missing");
            }
            routes.put(id, fromFixed != null ? fromFixed : fromSearch);
        }
        return routes;
    }
}
