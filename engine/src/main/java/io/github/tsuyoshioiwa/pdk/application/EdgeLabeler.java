package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.layout.EdgeLabelResult;
import io.github.tsuyoshioiwa.pdk.layout.EdgeLabelSpec;

/**
 * ビルドの入口 ({@link BuildPipeline#run(BuildInput)}) が辺ラベルを配置するときに呼ぶ境界。ラベル付きの辺ごとに
 * 1 回、確定経路を組み合わせた {@link EdgeLabelSpec} を渡して {@link EdgeLabelResult} を受け取る (ADR-0022 決定3)。
 *
 * <p>本番は layout の {@code EdgeLabelPlacer} を使う ({@code new EdgeLabelPlacer()::place})。試験は、渡された入力を
 * 記録して呼び出しの回数・順序・点列を検証したり、不成立を返したりする実装に差し替える。{@code EdgeLabelPlacer} は
 * final で状態を持たないため、この 1 メソッドのインターフェースを通して差し替える。
 *
 * <p>実装の契約。null を返さない。配置できなければ例外ではなく {@link EdgeLabelResult#failure()} か警告で理由を示す
 * (図の内容の不成立は診断で返す)。点列を変更しない。実装が状態を持つなら、同時に使うスレッド安全性はその実装に従う
 * ({@code EdgeLabelPlacer} は状態を持たない)。
 */
@FunctionalInterface
public interface EdgeLabeler {

    /**
     * 1 辺のラベルを配置する。
     *
     * @param spec 辺 ID、確定経路、文字条件、配置パターン
     * @return 配置結果。null は認めない
     * @throws NullPointerException {@code spec} が null の場合
     */
    EdgeLabelResult place(EdgeLabelSpec spec);
}
