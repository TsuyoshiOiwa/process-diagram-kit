package io.github.tsuyoshioiwa.pdk.routing;

/**
 * グラフ単位で自動配線を行う。確定済みのノードは動かさない。
 *
 * <p>配線方式は3つに分け、このインターフェースが担うのは自動配線 (AUTO) だけである
 * (ADR-0002)。
 * <ul>
 *   <li>AUTO -- 利用者は接続元・接続先を指定し、全経路を決める。このインターフェースの仕事。</li>
 *   <li>VIA -- 利用者が必須通過点を指定し、通過点間を自動配線する。将来の要件。現時点では未対応。</li>
 *   <li>FIXED -- 利用者が全折れ点を指定する。自動配線の対象外で、{@link FixedRoute} として
 *       他の辺の回避対象に渡す。</li>
 * </ul>
 *
 * <p>実装の規則 (ADR-0002)。
 * <ul>
 *   <li>入力のノード座標・寸法を変更しない。</li>
 *   <li>{@link RoutingResult.Completed} を返す場合、入力 {@code edges} の各エッジについて同じIDの結果をちょうど1件、
 *       入力と同じ順序で返す。入力にないIDや重複IDを含めない。応答からではなく入力の辺一覧から結果を組み立てる。</li>
 *   <li>配線処理自体が完了しなかった場合はグラフ全体の失敗1件で返し、個別の結果は返さない。</li>
 *   <li>{@code edges} が空なら外部プロセスを起動せず、結果なしの {@link RoutingResult.Completed} を返す。</li>
 *   <li>失敗を直線や空の経路で黙って置き換えない。未対応の指定や充足できない制約も黙って無視しない。</li>
 *   <li>外部ライブラリ固有の型をこのパッケージの外へ公開しない。</li>
 * </ul>
 */
public interface EdgeRouter {

    /**
     * グラフに含まれる自動配線のエッジをまとめて配線する。
     *
     * @param request グラフ全体の配線要求
     * @return エッジごとの結果、またはグラフ全体の失敗。null は返さない
     * @throws NullPointerException {@code request} が null の場合
     */
    RoutingResult route(RoutingRequest request);
}
