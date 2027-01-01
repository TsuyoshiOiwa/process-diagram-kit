package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.layout.LayoutResult;
import io.github.tsuyoshioiwa.pdk.layout.PlacedEdgeLabel;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * ビルドの結果 ({@link BuildPipeline#run(BuildInput)})。Scene の生成に必要な情報 (元モデルとの対応、配置結果、辺 ID ごとの
 * 確定経路、辺ラベル配置結果) と、表示順に整列した診断を持つ (ADR-0022 決定2 の工程 3〜6)。
 *
 * <p><b>出力は Scene 直前まで。</b>Scene の生成、Scene 幾何検査、SVG の出力は行わない。{@link #hasErrors()} が
 * {@code false} でも、SVG が生成できることを意味しない (後続の工程は別途)。
 *
 * <p><b>ERROR があれば確定経路と辺ラベルを公開しない。</b>診断に ERROR が 1 件でもあれば {@link #routes()} と
 * {@link #labels()} は空である (失敗した辺を省いた図や直線で代替した図を後続が作らないようにする。ADR-0021 決定2、
 * ADR-0022 決定4)。WARNING だけなら続行でき、全辺の経路と配置できたラベルを返す。この規則はコンストラクタで検査する
 * (ERROR があるのに経路やラベルを持つ結果は作れない)。
 *
 * <p>この型は不変で、複数スレッドから同じインスタンスを使える。
 *
 * @param input       ビルドの入力。そのまま参照する。元モデルとの対応はここから出現 ID・辺 ID で引く
 *                    (描画専用属性は呼び出し側が解決済みモデルから受け取る)
 * @param layout      図形配置の結果。配置で止まったときは診断つきの配置結果をそのまま持つ (配置に失敗した要素は含まれない)
 * @param routes      辺 ID → 確定経路 (始点・折れ点・終点)。FIXED は検査済みの元の点列、AUTO・VIA はルーターが返した点列。
 *                    配置に成功した全辺を過不足なく持つ (辺 ID の辞書順)。ERROR があれば空
 * @param labels      辺 ID → 配置済みの辺ラベル。ラベル付きの辺のうち配置できた辺だけ (配置スペース不足や斜線の警告だけで
 *                    配置できた辺を含む。配置できなかった辺は含まない)。辺 ID の辞書順。ERROR があれば空。
 *                    キーはすべて {@code routes} にある
 * @param diagnostics 全工程の診断。表示順 ({@link Diagnostics#DISPLAY_ORDER}) に整列済み。整列はビルドの最後に 1 回だけ
 */
public record BuildResult(
        BuildInput input,
        LayoutResult layout,
        Map<EdgeId, Polyline> routes,
        Map<EdgeId, PlacedEdgeLabel> labels,
        List<BuildDiagnostic> diagnostics) {

    /**
     * コンストラクタ。{@code routes} と {@code labels} は辺 ID の辞書順に並べ替えて持つ。
     *
     * @throws NullPointerException いずれかの成分、リストの要素、写像のキー・値が null の場合
     * @throws IllegalArgumentException {@code labels} のキーに {@code routes} にない辺 ID がある場合、診断に ERROR があるのに
     *         {@code routes} または {@code labels} が空でない場合
     */
    public BuildResult {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(layout, "layout");
        routes = sorted(routes, "routes");
        labels = sorted(labels, "labels");
        Objects.requireNonNull(diagnostics, "diagnostics");
        for (BuildDiagnostic diagnostic : diagnostics) {
            Objects.requireNonNull(diagnostic, "diagnostics must not contain null");
        }
        diagnostics = List.copyOf(diagnostics);
        for (EdgeId id : labels.keySet()) {
            if (!routes.containsKey(id)) {
                throw new IllegalArgumentException("label of edge " + id.value() + " has no route");
            }
        }
        if (Diagnostics.hasErrors(diagnostics) && (!routes.isEmpty() || !labels.isEmpty())) {
            throw new IllegalArgumentException("routes and labels must be empty when diagnostics have errors");
        }
    }

    /**
     * ERROR の診断が 1 件でもあるか。Scene へ進めるか (後続の工程を続行できるか) の判定に使う (ADR-0022 決定4)。
     * 独立したフラグとして持たず、{@link #diagnostics()} から判定する。WARNING だけなら {@code false} (続行できる)。
     * {@code true} なら確定経路と辺ラベルは公開されていない ({@link #routes()} と {@link #labels()} は空)。
     *
     * @return ERROR が 1 件でもあれば {@code true}
     */
    public boolean hasErrors() {
        return Diagnostics.hasErrors(diagnostics);
    }

    /** 辺 ID の辞書順に並べた変更不可の写像。null のキー・値は認めない。 */
    private static <T> Map<EdgeId, T> sorted(Map<EdgeId, T> source, String name) {
        Objects.requireNonNull(source, name);
        List<EdgeId> ids = new ArrayList<>(source.keySet());
        for (EdgeId id : ids) {
            Objects.requireNonNull(id, name + " must not contain null key");
            Objects.requireNonNull(source.get(id), name + " must not contain null value");
        }
        ids.sort(Comparator.comparing(EdgeId::value));
        Map<EdgeId, T> sorted = new LinkedHashMap<>();
        for (EdgeId id : ids) {
            sorted.put(id, source.get(id));
        }
        return Collections.unmodifiableMap(sorted);
    }
}
