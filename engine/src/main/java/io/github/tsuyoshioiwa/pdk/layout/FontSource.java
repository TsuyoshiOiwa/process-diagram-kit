package io.github.tsuyoshioiwa.pdk.layout;

import java.awt.Font;

/**
 * ラベルの計測に使うフォントを供給する。
 *
 * <p>本番は {@link BundledFont} だけを使う。試験では失敗や壊れたフォントを差し込むために別の実装を渡す。
 * 失敗のときは null を返さず {@link FontUnavailableException} を投げる。返す {@link Font} はサイズ 1 の親フォントで、
 * {@link LabelPlacer} がフォントサイズごとに派生させる。
 */
@FunctionalInterface
interface FontSource {

    /**
     * フォントを読み込む。
     *
     * @return 計測に使うフォント。null は返さない
     * @throws FontUnavailableException フォントを使える形で読み込めない場合
     */
    Font font() throws FontUnavailableException;
}
