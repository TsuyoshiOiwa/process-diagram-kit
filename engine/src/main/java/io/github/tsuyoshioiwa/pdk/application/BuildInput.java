package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.layout.EdgeSpec;
import io.github.tsuyoshioiwa.pdk.layout.LayoutInput;
import io.github.tsuyoshioiwa.pdk.routing.EdgeRouter;

import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * ビルドの入口 ({@link BuildPipeline#run(BuildInput)}) の入力。diagram が返すはずの解決済みの図のモデルのうち、
 * Scene 直前までの工程 (図形配置、FIXED 検査、配線、辺ラベル配置) に必要な情報を、layout への入力と ID で対応付けた
 * 属性として持つ (ADR-0022 決定1・2)。
 *
 * <p><b>入力の形と diagram との接続点。</b>diagram は未実装なので、原本 (YAML) の形式を模倣した公開のモデルは設けず、
 * 既存の型を組み合わせる。{@link LayoutInput} は「diagram が参照を解決した図のモデルのうち配置に必要な部分」
 * (出現 ID、親参照、座標指定、確定寸法、形状、図形ラベルの条件、辺の両端と配線方式と点列、明示方向) をそのまま持ち、
 * layout が受け取らない属性 (図 ID、出現と辺の z、出現の余白、辺ラベルの条件) を出現 ID・辺 ID の写像で渡す。
 * 描画専用属性 (色、線種、アイコン) はこの入力に含めない (Scene は diagram の解決済みモデルから受け取る。ADR-0022 決定1)。
 * diagram が実装されたあとは、diagram が返す解決済みモデルからこの入力を組み立てる変換 (解決済みモデル →
 * {@link LayoutInput} と属性の写像) を application に加える。この入口の形と {@link BuildPipeline#run(BuildInput)}
 * の契約は変わらない。
 *
 * <p><b>対応付けは ID だけ。</b>{@code shapeZ}・{@code shapeMargin} のキーは出現 ID (コンテナと図形で 1 つの名前空間)、
 * {@code edgeZ}・{@code edgeLabels} のキーは辺 ID ({@link LayoutInput#edges()} の {@code EdgeSpec.id()})。
 * z と余白を配置結果に複製しない (ADR-0022 決定1)。layout は z を受け取らず、余白を加算しない (ADR-0017 決定5)。
 *
 * <p><b>明示方向の有無は {@link LayoutInput#edges()} が正本。</b>FIXED 検査は、layout へ渡した {@code EdgeSpec} の
 * {@code sourceSide()} / {@code targetSide()} が null かどうかで利用者の明示の有無を決める (ADR-0010 決定1)。解決済みモデルを
 * 組む側は、利用者の明示を side として渡し、未指定なら null を渡す (型の既定で向きが決まる場合を明示扱いにするかは
 * diagram・registry の設計)。
 *
 * <p><b>欠落は補わない。</b>配置に成功したすべての出現は {@code shapeZ} と {@code shapeMargin} の両方に、配置に成功した
 * すべての辺は {@code edgeZ} にエントリを持たなければならない (欠ければ {@link RoutingPlanner#plan(RoutingPlanInput)} が
 * {@link IllegalArgumentException}。z を 0 で、余白を既定値で補わない)。配置に失敗した出現・辺の分のエントリは無視される
 * (配置診断で止まる)。{@code edgeLabels} にない辺はラベルなしとして扱う。{@code edgeLabels} のキーは
 * {@link LayoutInput#edges()} にある辺 ID でなければならない (辺ラベルは辺に属するので、存在しない辺のラベルは呼び出し側の
 * 誤り)。
 *
 * <p><b>差し替え可能な部品。</b>{@code router} は自動配線 (AUTO・VIA) の空でない探索グループごとに 1 回呼ぶ
 * {@link EdgeRouter} ({@link RoutingExecutionInput#router()} と同じ契約。実プロセスを使う実装でも偽の実装でもよい)。
 * {@code labeler} はラベル付きの辺ごとに 1 回呼ぶ辺ラベル配置の境界 (本番は {@code new EdgeLabelPlacer()::place})。
 * ビルドの入口はこれらの実装を参照しない。
 *
 * <p>この型は不変で、写像は不変コピーを持つ (呼び出し側の写像を後から変更しても影響しない)。複数スレッドから同じ
 * インスタンスを使える。
 *
 * @param diagramId   図の ID。空白でない。FIXED 検査の診断の図 ID に使う
 * @param layout      図形配置への入力。配置に必要な解決済みの情報。{@code edges()} は FIXED 検査の明示方向の正本も兼ねる
 * @param shapeZ      出現 ID → z。コンテナと図形で 1 つの名前空間。障害物の判定 {@code shape.z > flow.z} に使う (ADR-0018 決定1)
 * @param shapeMargin 出現 ID → 余白 (px)。有限で 0 以上。{@code Node.margin} にそのまま渡す (型の既定値は未決)
 * @param edgeZ       辺 ID → z。FIXED を含むすべての辺に必要 (FIXED の検査も同じ選別規則を使う。ADR-0020 決定3)
 * @param edgeLabels  辺 ID → 辺ラベルの条件。ラベルのない辺は含めない。辺 ID 順に処理するので写像の列挙順には依らない
 * @param router      空でない探索グループごとに 1 回呼ぶルーター。null は認めない
 * @param labeler     ラベル付きの辺ごとに 1 回呼ぶ辺ラベル配置。null は認めない
 */
public record BuildInput(
        String diagramId,
        LayoutInput layout,
        Map<String, Integer> shapeZ,
        Map<String, Double> shapeMargin,
        Map<String, Integer> edgeZ,
        Map<String, EdgeLabelCondition> edgeLabels,
        EdgeRouter router,
        EdgeLabeler labeler) {

    /**
     * コンストラクタ。{@code edgeLabels} のキーがすべて {@code layout.edges()} にある辺 ID であることを確かめる。
     *
     * @throws NullPointerException {@code diagramId}、{@code layout}、写像、写像のキー・値、{@code router}、{@code labeler} が null の場合
     * @throws IllegalArgumentException {@code diagramId} が空白の場合、{@code edgeLabels} に {@code layout.edges()} にない辺 ID の
     *         キーがある場合
     */
    public BuildInput {
        diagramId = requireNonBlank(diagramId, "diagramId");
        Objects.requireNonNull(layout, "layout");
        shapeZ = Map.copyOf(Objects.requireNonNull(shapeZ, "shapeZ"));
        shapeMargin = Map.copyOf(Objects.requireNonNull(shapeMargin, "shapeMargin"));
        edgeZ = Map.copyOf(Objects.requireNonNull(edgeZ, "edgeZ"));
        edgeLabels = Map.copyOf(Objects.requireNonNull(edgeLabels, "edgeLabels"));
        Objects.requireNonNull(router, "router");
        Objects.requireNonNull(labeler, "labeler");
        // 辺ラベルは辺に属する。入力の辺にない辺 ID へのラベルは、どの辺のものか決められないので呼び出し側の誤りとして拒否する
        Set<String> edgeIds = new HashSet<>();
        for (EdgeSpec spec : layout.edges()) {
            edgeIds.add(spec.id());
        }
        for (String edgeId : edgeLabels.keySet()) {
            if (!edgeIds.contains(edgeId)) {
                throw new IllegalArgumentException(
                        "edge label of edge " + edgeId + " is not in the layout input");
            }
        }
    }

    private static String requireNonBlank(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }
}
