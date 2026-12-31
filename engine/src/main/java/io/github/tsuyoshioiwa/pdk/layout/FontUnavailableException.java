package io.github.tsuyoshioiwa.pdk.layout;

/**
 * ラベルの計測に使う同梱フォントを読み込めない。
 *
 * <p>欠落、破損、読み取り失敗の原因を文言で識別できるようにする。別のフォントで代替して続行しない (ADR-0017 決定4)。
 * {@link LayoutEngine} がこの例外を {@link LayoutDiagnosticCode#FONT_UNAVAILABLE} に変えて返すため、
 * {@code layout} の呼び出し側には例外として出ない。
 */
final class FontUnavailableException extends Exception {

    private static final long serialVersionUID = 1L;

    FontUnavailableException(String message) {
        super(message);
    }

    FontUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
