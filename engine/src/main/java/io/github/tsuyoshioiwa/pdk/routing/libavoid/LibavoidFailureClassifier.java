package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.routing.RoutingFailureKind;
import org.eclipse.elk.alg.libavoid.server.LibavoidServerException;
import org.eclipse.elk.core.util.WrappedException;

import java.time.Duration;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ELK Libavoid が投げる例外を {@link RoutingFailureKind} に対応付ける。
 *
 * <p>ELK 0.12.2 の例外を {@code javap} と実動作で確認した。ELK は原因を例外の型では区別せず、
 * ほとんどを {@code LibavoidServerException} の文言で伝える。そのため文言と経過時間で分類する。
 *
 * <table>
 *   <tr><th>ELK の例外</th><th>種別</th></tr>
 *   <tr><td>"Unsupported operating system." / "Libavoid binary could not be located."</td>
 *       <td>{@code EXECUTABLE_MISSING}</td></tr>
 *   <tr><td>"Failed to set executable permission for ..." / "Failed to start libavoid server process."</td>
 *       <td>{@code START_FAILED}</td></tr>
 *   <tr><td>"No output from the Libavoid process. ..." (標準エラー出力なし)</td>
 *       <td>経過時間がプロセス期限以上なら {@code TIMEOUT}、満たなければ {@code ABNORMAL_EXIT}</td></tr>
 *   <tr><td>"Libavoid error: ..." (標準エラー出力つき、終了コードを含む)</td>
 *       <td>期限以上なら {@code TIMEOUT}、終了コード 126 / 127 なら {@code START_FAILED}、
 *           それ以外は {@code ABNORMAL_EXIT}</td></tr>
 *   <tr><td>{@code WrappedException} (入出力の失敗、プロセスが途中で終了した場合など)</td>
 *       <td>期限以上なら {@code TIMEOUT}、満たなければ {@code ABNORMAL_EXIT}</td></tr>
 *   <tr><td>{@code IllegalStateException} ("An edge retrieved from Libavoid has less than 2 points." など)</td>
 *       <td>{@code PROTOCOL_ERROR}</td></tr>
 *   <tr><td>上記以外</td><td>{@code PROTOCOL_ERROR}</td></tr>
 * </table>
 *
 * <p>期限切れを経過時間で判別する理由: ELK の Watchdog は期限に達するとプロセスを破棄し、
 * Java 側は標準出力の終端を読んで "No output" の例外を投げる。異常終了で標準エラー出力がない場合も
 * 同じ例外になるため、文言だけでは区別できない。破棄のあとに ELK は固定で 500ms 待つので、
 * 期限切れの所要時間は必ず期限以上になる (実測: 期限 1 / 50 / 100ms に対し 506 / 562 / 620ms)。
 * 期限の直前 500ms 以内に起きた異常終了は {@code TIMEOUT} に分類され得る。
 */
final class LibavoidFailureClassifier {

    /** 分類結果。 */
    record Outcome(RoutingFailureKind kind, String reason) {
    }

    private static final Pattern EXIT_VALUE = Pattern.compile("Process terminated with exit value (\\d+)");

    private static final String NO_OUTPUT = "No output from the Libavoid process";
    private static final String SERVER_ERROR = "Libavoid error: ";
    private static final String EXECUTABLE_PERMISSION = "Failed to set executable permission";
    private static final String START_FAILED = "Failed to start libavoid server process.";
    private static final String UNSUPPORTED_OS = "Unsupported operating system.";
    private static final String BINARY_NOT_LOCATED = "Libavoid binary could not be located.";
    private static final String SHARED_LIBRARY_ERROR = "error while loading shared librar";

    private LibavoidFailureClassifier() {
    }

    /**
     * 例外を分類する。
     *
     * @param failure       {@code layout()} が投げた例外
     * @param elapsed       {@code layout()} の呼び出しから例外までの経過時間
     * @param processTimeout ELK に設定したプロセス期限
     */
    static Outcome classify(RuntimeException failure, Duration elapsed, Duration processTimeout) {
        Objects.requireNonNull(failure, "failure");
        Objects.requireNonNull(elapsed, "elapsed");
        Objects.requireNonNull(processTimeout, "processTimeout");
        String message = singleLine(failure.getMessage());
        boolean timedOut = elapsed.compareTo(processTimeout) >= 0;
        String timing = " (経過 " + elapsed.toMillis() + "ms、プロセス期限 " + processTimeout.toMillis() + "ms)";

        if (failure instanceof LibavoidServerException) {
            if (message.equals(UNSUPPORTED_OS) || message.equals(BINARY_NOT_LOCATED)) {
                return new Outcome(RoutingFailureKind.EXECUTABLE_MISSING, "libavoid-server の実行ファイルを用意できない: " + message);
            }
            if (message.startsWith(EXECUTABLE_PERMISSION) || message.equals(START_FAILED)) {
                return new Outcome(RoutingFailureKind.START_FAILED, "libavoid-server を起動できない: " + message
                        + cause(failure));
            }
            if (message.startsWith(SERVER_ERROR)) {
                if (timedOut) {
                    return new Outcome(RoutingFailureKind.TIMEOUT, "プロセス期限内に応答がなかった: " + message + timing);
                }
                Matcher exit = EXIT_VALUE.matcher(message);
                int exitValue = exit.find() ? Integer.parseInt(exit.group(1)) : -1;
                if (exitValue == 126 || exitValue == 127 || message.contains(SHARED_LIBRARY_ERROR)) {
                    return new Outcome(RoutingFailureKind.START_FAILED, "libavoid-server が起動直後に終了した: " + message
                            + timing);
                }
                return new Outcome(RoutingFailureKind.ABNORMAL_EXIT, "libavoid-server が異常終了した: " + message + timing);
            }
            if (message.startsWith(NO_OUTPUT)) {
                return timedOut
                        ? new Outcome(RoutingFailureKind.TIMEOUT, "プロセス期限内に応答がなかった: " + message + timing)
                        : new Outcome(RoutingFailureKind.ABNORMAL_EXIT,
                                "libavoid-server が応答なしで終了した: " + message + timing + cause(failure));
            }
            return new Outcome(RoutingFailureKind.PROTOCOL_ERROR,
                    "ELK Libavoid が想定外の例外を投げた: " + describe(failure));
        }
        if (failure instanceof WrappedException wrapped) {
            // 入出力の失敗。プロセスが途中で終了した (パイプが切れた) 場合に起こる
            if (timedOut) {
                return new Outcome(RoutingFailureKind.TIMEOUT, "プロセス期限内に応答がなかった: " + message + timing);
            }
            return new Outcome(RoutingFailureKind.ABNORMAL_EXIT, "libavoid-server との通信が途切れた: " + message
                    + (wrapped.getCause() == null ? "" : " / 原因: " + singleLine(wrapped.getCause().toString())) + timing);
        }
        return new Outcome(RoutingFailureKind.PROTOCOL_ERROR, "ELK Libavoid の応答を解読できない: " + describe(failure));
    }

    private static String cause(Throwable failure) {
        Throwable cause = failure.getCause();
        return cause == null ? "" : " / 原因: " + singleLine(cause.toString());
    }

    private static String describe(Throwable failure) {
        return failure.getClass().getSimpleName() + ": " + singleLine(failure.getMessage());
    }

    private static String singleLine(String text) {
        return text == null ? "" : text.replaceAll("\\s*[\\r\\n]+\\s*", " / ").trim();
    }
}
