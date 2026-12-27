package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.routing.EdgeRouter;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;

import java.util.List;
import java.util.Objects;

/**
 * ELK Libavoid ({@code org.eclipse.elk.alg.libavoid}) を使う {@link EdgeRouter}。
 *
 * <p>ELK 固有の型 (ElkNode、ElkPort、KVectorChain など) はこのクラス内で変換し、外へ公開しない。
 * libavoid を別のライブラリへ置き換える場合も、変更はこのパッケージに閉じる。
 *
 * <p>連携方式 (ELK 0.12.2 で確認)。Java 側が JAR 内蔵のネイティブ実行ファイル
 * {@code libavoid-server} を一時ファイルへ展開して起動し、標準入出力でグラフと経路をやり取りする。
 * 1回の要求でグラフ全体を渡し、結果はエッジごとの折れ点として受け取る。
 *
 * <p>アダプターが担う変換 (ADR-0002 で方針を決定、PoC で検証するもの)。
 * <ul>
 *   <li>{@code Obstacle} はノードとして渡す。接続点はノードに属するポートとして、向き付きで渡す。</li>
 *   <li>{@code FixedRoute} は硬い障害物にしない。重複や交差の極力回避をどう表現するかはプロトコルの
 *       制約を確認して決める (固定経路を指定する指令は無い)。</li>
 *   <li>Pool・Lane をクラスタとして渡さない (端点が内部にある辺しか境界を通さなくなるため)。</li>
 *   <li>実行ファイルの欠落、起動失敗、応答停止、異常終了、応答の解読失敗を {@code RoutingFailureKind} で
 *       区別する。</li>
 * </ul>
 *
 * <p>現状はひな型であり、自動配線の対象がある要求 ({@code edges} が空でない要求) の配線は未実装。
 * {@code edges} が空の要求は外部プロセスを起動せず、結果なしの {@link RoutingResult.Completed} を返す
 * (ADR-0002 決定5)。固定経路は呼び出し元が保持し、結果一覧には含めない。
 * 実装時に、実プロセスを起動する結合試験と、経路の幾何判定だけの単体試験を分ける。
 */
public final class LibavoidEdgeRouter implements EdgeRouter {

    @Override
    public RoutingResult route(RoutingRequest request) {
        Objects.requireNonNull(request, "request");
        // 自動配線の対象がなければ外部プロセスを起動しない (ADR-0002 決定5)。
        // 実行ファイルの探索・展開、ELK の初期化、プロセス起動はこの分岐の後で行う
        if (request.edges().isEmpty()) {
            return new RoutingResult.Completed(List.of());
        }
        throw new UnsupportedOperationException(
                "LibavoidEdgeRouter is a skeleton; routing is not implemented yet");
    }
}
