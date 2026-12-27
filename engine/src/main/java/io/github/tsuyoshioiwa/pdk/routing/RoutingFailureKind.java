package io.github.tsuyoshioiwa.pdk.routing;

/**
 * グラフ全体の失敗の種別。配線処理自体が完了しなかった原因。
 *
 * <p>実行ファイルの欠落や応答停止はエッジの数に関係なく1件で返す。
 * エッジごとの失敗は {@link RouteFailureKind} に分ける。
 */
public enum RoutingFailureKind {

    /** ネイティブ実行ファイルが見つからない、または展開できない。 */
    EXECUTABLE_MISSING,

    /** プロセスを起動できなかった。実行権限や依存ライブラリの欠落など。 */
    START_FAILED,

    /** 期限内に応答がなかった。 */
    TIMEOUT,

    /** プロセスが異常終了した。 */
    ABNORMAL_EXIT,

    /** 応答を解読できない。書式の不正、終了マーカーの欠落など。 */
    PROTOCOL_ERROR
}
