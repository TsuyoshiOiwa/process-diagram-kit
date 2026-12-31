package io.github.tsuyoshioiwa.pdk.layout;

import java.awt.Font;
import java.awt.FontFormatException;
import java.io.IOException;
import java.io.InputStream;

/**
 * JAR に同梱した IPAゴシックをクラスパスのストリームから読み込む (ADR-0017 決定4)。
 *
 * <p>OS のインストール済みフォントや作業ディレクトリへの相対パスには依存しない。フォント名で検索せず、読み込んだ
 * {@link Font} オブジェクトをそのまま使うため、OS に同名のフォントがあっても使わない。読み込みは最初に必要になったときに
 * 1 回だけ行い、成否を JVM 内で使い回す。失敗を別のフォントで隠さない。
 *
 * <p>フォントとライセンス文書の JAR 内の位置は {@link #FONT_RESOURCE} と {@link #LICENSE_RESOURCE}。
 * {@code pom.xml} の resources がリポジトリの原本から取り込む。手で管理するコピーは作らない。
 */
final class BundledFont implements FontSource {

    /** フォントのクラスパス上の位置。原本は {@code fonts/opentype/ipafont-gothic/ipag.ttf}。 */
    static final String FONT_RESOURCE = "/fonts/ipag.ttf";
    /** フォントに添付するライセンス文書。原本はリポジトリ直下の {@code LICENSE.ipafont} (IPAフォントライセンスv1.0 第3条2項 (3))。 */
    static final String LICENSE_RESOURCE = "/fonts/LICENSE.ipafont";

    private static final class Holder {
        /** 成功 (フォント) か失敗 (原因の文言) かのどちらかだけを持つ。 */
        static final Outcome OUTCOME = Outcome.load(FONT_RESOURCE);
    }

    /** 本番の供給元。 */
    static final FontSource SOURCE = new BundledFont();

    private BundledFont() {
    }

    @Override
    public Font font() throws FontUnavailableException {
        Font font = Holder.OUTCOME.font();
        if (font == null) {
            throw new FontUnavailableException(Holder.OUTCOME.failure());
        }
        return font;
    }

    /**
     * クラスパス上のフォントを読み込む。欠落、破損、読み取り失敗を文言で区別する。
     * 試験から別の資源名や壊れたストリームを渡せるように公開範囲をパッケージにする。
     *
     * @param resource クラスパス上の位置。先頭に {@code /} を付ける
     * @return サイズ 1 のフォント
     * @throws FontUnavailableException 資源がない、フォントとして読み込めない、読み取れない場合
     */
    static Font load(String resource) throws FontUnavailableException {
        try (InputStream in = BundledFont.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new FontUnavailableException("資源 " + resource + " がクラスパスに見つからない");
            }
            return load(in, resource);
        } catch (IOException e) {
            throw new FontUnavailableException("資源 " + resource + " を閉じられない (" + e + ")", e);
        }
    }

    /**
     * ストリームからフォントを読む。ストリームの close は呼び出し側が行う。
     *
     * @param in   フォントファイルの内容
     * @param name 文言に使う資源名
     * @return サイズ 1 のフォント
     * @throws FontUnavailableException 内容がフォントとして読み込めない、または読み取れない場合
     */
    static Font load(InputStream in, String name) throws FontUnavailableException {
        try {
            return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (FontFormatException e) {
            throw new FontUnavailableException("資源 " + name + " を TrueType フォントとして読み込めない (" + e.getMessage() + ")", e);
        } catch (IOException e) {
            throw new FontUnavailableException("資源 " + name + " を読み取れない (" + e + ")", e);
        }
    }

    /** 読み込み結果。{@code font} と {@code failure} はどちらか一方だけが null でない。 */
    private record Outcome(Font font, String failure) {

        static Outcome load(String resource) {
            try {
                return new Outcome(BundledFont.load(resource), null);
            } catch (FontUnavailableException e) {
                return new Outcome(null, e.getMessage());
            }
        }
    }
}
