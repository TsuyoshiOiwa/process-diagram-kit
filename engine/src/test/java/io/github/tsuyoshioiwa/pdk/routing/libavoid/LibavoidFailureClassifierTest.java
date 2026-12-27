package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.routing.RoutingFailureKind;
import org.eclipse.elk.alg.libavoid.server.LibavoidServerException;
import org.eclipse.elk.core.util.WrappedException;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ELK の例外文言を {@link RoutingFailureKind} に対応付ける規則。
 * 文言は ELK 0.12.2 の {@code javap} と実動作で確認したもの。ネイティブ実行ファイルは起動しない。
 */
class LibavoidFailureClassifierTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final Duration QUICK = Duration.ofMillis(510);
    private static final Duration EXPIRED = Duration.ofMillis(10_500);

    @Test
    void 実行ファイルを用意できない文言はEXECUTABLE_MISSING() {
        assertEquals(RoutingFailureKind.EXECUTABLE_MISSING, classify(
                new LibavoidServerException("Libavoid binary could not be located."), QUICK).kind());
        assertEquals(RoutingFailureKind.EXECUTABLE_MISSING,
                classify(new LibavoidServerException("Unsupported operating system."), QUICK).kind());
    }

    @Test
    void 起動できない文言はSTART_FAILED() {
        assertEquals(RoutingFailureKind.START_FAILED, classify(
                new LibavoidServerException("Failed to start libavoid server process.", new IOException("Permission denied")),
                QUICK).kind());
        assertEquals(RoutingFailureKind.START_FAILED, classify(
                new LibavoidServerException("Failed to set executable permission for /tmp/libavoid-server123.exe"), QUICK).kind());
    }

    @Test
    void 応答なしは期限に達していればTIMEOUT() {
        LibavoidFailureClassifier.Outcome outcome = classify(new LibavoidServerException(
                "No output from the Libavoid process. Try increasing the timeout value in the preferences (KIELER / Layout / Libavoid)."),
                EXPIRED);

        assertEquals(RoutingFailureKind.TIMEOUT, outcome.kind());
        assertTrue(outcome.reason().contains("10500ms"));
        assertTrue(outcome.reason().contains("10000ms"));
    }

    @Test
    void 応答なしでも期限内ならABNORMAL_EXIT() {
        LibavoidFailureClassifier.Outcome outcome = classify(
                new LibavoidServerException("No output from the Libavoid process. Try increasing the timeout value in the preferences"),
                QUICK);

        assertEquals(RoutingFailureKind.ABNORMAL_EXIT, outcome.kind());
    }

    @Test
    void 標準エラー出力つきの終了はEXIT_VALUEで分ける() {
        assertEquals(RoutingFailureKind.ABNORMAL_EXIT, classify(new LibavoidServerException(
                "Libavoid error: terminate called after throwing an 'std::out_of_range'\nProcess terminated with exit value 134 (aborted)."),
                QUICK).kind());
        assertEquals(RoutingFailureKind.ABNORMAL_EXIT, classify(new LibavoidServerException(
                "Libavoid error: Process terminated with exit value 139 (segmentation fault)."), QUICK).kind());
        assertEquals(RoutingFailureKind.START_FAILED, classify(new LibavoidServerException(
                "Libavoid error: error while loading shared libraries: libstdc++.so.6: cannot open shared object file\n"
                        + "Process terminated with exit value 127."), QUICK).kind(), "共有ライブラリの欠落");
        assertEquals(RoutingFailureKind.START_FAILED, classify(new LibavoidServerException(
                "Libavoid error: Process terminated with exit value 126."), QUICK).kind());
        assertEquals(RoutingFailureKind.TIMEOUT, classify(new LibavoidServerException(
                "Libavoid error: Process terminated with exit value 143 (terminated)."), EXPIRED).kind(),
                "期限に達したあとの破棄");
    }

    @Test
    void 通信の失敗は期限で分ける() {
        assertEquals(RoutingFailureKind.TIMEOUT, classify(
                new WrappedException("Failed to communicate with the Libavoid process.", new IOException("Broken pipe")),
                EXPIRED).kind());
        LibavoidFailureClassifier.Outcome outcome = classify(
                new WrappedException("Could not write to the outputstream of the libavoid server.", new IOException("Broken pipe")),
                QUICK);
        assertEquals(RoutingFailureKind.ABNORMAL_EXIT, outcome.kind());
        assertTrue(outcome.reason().contains("Broken pipe"), "原因を理由に残す");
    }

    @Test
    void 応答の解読失敗と想定外の例外はPROTOCOL_ERROR() {
        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, classify(
                new IllegalStateException("An edge retrieved from Libavoid has less than 2 points."), QUICK).kind());
        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, classify(
                new IllegalStateException("A problem within the edge mapping occured.Could not determine edge for id 7."), QUICK).kind());
        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, classify(
                new LibavoidServerException("something new in a future version"), QUICK).kind());
        assertEquals(RoutingFailureKind.PROTOCOL_ERROR, classify(new NullPointerException(), QUICK).kind());
    }

    @Test
    void 理由はELKの文言を1行にまとめて含む() {
        LibavoidFailureClassifier.Outcome outcome = classify(new LibavoidServerException(
                "Libavoid error: line one\nline two\nProcess terminated with exit value 134 (aborted)."), QUICK);

        assertTrue(outcome.reason().contains("line one / line two / Process terminated with exit value 134"));
        assertTrue(outcome.reason().indexOf('\n') < 0);
    }

    @Test
    void nullを拒否する() {
        assertThrows(NullPointerException.class, () -> LibavoidFailureClassifier.classify(null, QUICK, TIMEOUT));
        assertThrows(NullPointerException.class,
                () -> LibavoidFailureClassifier.classify(new IllegalStateException("x"), null, TIMEOUT));
        assertThrows(NullPointerException.class,
                () -> LibavoidFailureClassifier.classify(new IllegalStateException("x"), QUICK, null));
    }

    private static LibavoidFailureClassifier.Outcome classify(RuntimeException failure, Duration elapsed) {
        return LibavoidFailureClassifier.classify(failure, elapsed, TIMEOUT);
    }
}
