package io.github.tsuyoshioiwa.pdk.layout;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** 同梱フォントの読み込み。クラスパスは Maven が pom.xml の resources から組み立てたもの (target/classes、試験の資源はない)。 */
class BundledFontTest {

    @Test
    void クラスパスからIPAゴシックを読み込む() throws Exception {
        java.awt.Font font = BundledFont.load(BundledFont.FONT_RESOURCE);

        assertEquals("IPAGothic", font.getFamily());
        // 本番コードの資源 (target/classes または JAR) から読む。試験用の資源ディレクトリは存在しない。
        URL url = BundledFont.class.getResource(BundledFont.FONT_RESOURCE);
        assertNotNull(url);
        assertTrue(url.getPath().endsWith("/classes/fonts/ipag.ttf") || url.getPath().endsWith(".jar!/fonts/ipag.ttf"),
                url.toString());
    }

    @Test
    void ライセンス文書がフォントと同じ場所にある() throws IOException {
        try (InputStream in = BundledFont.class.getResourceAsStream(BundledFont.LICENSE_RESOURCE)) {
            assertNotNull(in, BundledFont.LICENSE_RESOURCE);
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(text.contains("IPA Font License Agreement v1.0"));
        }
    }

    @Test
    void 欠落した資源は原因を文言で識別できる() {
        FontUnavailableException e = assertThrows(FontUnavailableException.class,
                () -> BundledFont.load("/fonts/missing.ttf"));

        assertTrue(e.getMessage().contains("/fonts/missing.ttf"), e.getMessage());
        assertTrue(e.getMessage().contains("見つからない"), e.getMessage());
    }

    @Test
    void 壊れたフォントは読み込まず_フォントとして読めないことを文言で返す() {
        byte[] broken = "this is not a TrueType font".getBytes(StandardCharsets.UTF_8);

        FontUnavailableException e = assertThrows(FontUnavailableException.class,
                () -> BundledFont.load(new ByteArrayInputStream(broken), "broken.ttf"));

        assertTrue(e.getMessage().contains("broken.ttf"), e.getMessage());
        assertTrue(e.getMessage().contains("読み込めない"), e.getMessage());
    }

    @Test
    void 空のストリームもフォントとして読めない() {
        assertThrows(FontUnavailableException.class,
                () -> BundledFont.load(new ByteArrayInputStream(new byte[0]), "empty.ttf"));
    }

    @Test
    void 読み込み結果はJVM内で使い回す() throws Exception {
        assertSame(BundledFont.SOURCE.font(), BundledFont.SOURCE.font());
    }

    @Test
    void 取り込んだフォントはリポジトリの原本と同じバイト列である() throws Exception {
        // pom.xml が ../fonts/opentype/ipafont-gothic/ipag.ttf を変換なしでコピーしたことの確認 (IPAフォントライセンスv1.0 第3条2項 (2))。
        Path original = Path.of("..", "fonts", "opentype", "ipafont-gothic", "ipag.ttf");
        assumeTrue(Files.isRegularFile(original), "リポジトリの原本がない環境では確認しない: " + original.toAbsolutePath());

        byte[] expected;
        try (InputStream in = Files.newInputStream(original)) {
            expected = in.readAllBytes();
        }
        byte[] actual;
        try (InputStream in = BundledFont.class.getResourceAsStream(BundledFont.FONT_RESOURCE)) {
            actual = in.readAllBytes();
        }

        assertEquals(expected.length, actual.length);
        assertTrue(java.util.Arrays.equals(expected, actual));
    }
}
