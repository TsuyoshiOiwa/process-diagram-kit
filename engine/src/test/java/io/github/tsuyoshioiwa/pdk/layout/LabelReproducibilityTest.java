package io.github.tsuyoshioiwa.pdk.layout;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 再現性。同一 JDK・フォント・条件で別 JVM を 2 回起動し、行分割・ベースライン・実描画領域を出現IDごとに比較する。
 * 子プロセスはリポジトリ外の一時ディレクトリで動かし、作業ディレクトリに依存しないことを確認する。
 */
class LabelReproducibilityTest {

    @Test
    void 別JVMを2回起動すると行分割_ベースライン_実描画領域が一致する() throws Exception {
        String inProcess = LabelReproducibilityProbe.dump(new LayoutEngine());

        String first = runInSeparateJvm();
        String second = runInSeparateJvm();

        assertEquals(first, second);
        assertEquals(inProcess, first);
        // 図形 6、ラベル 5、行 11 で 26 行。retry (10px、幅 60) は「𠮷野家 再申」(55) で収まり、「請」で改行する。
        assertEquals(26, first.split("\n").length, first);
        for (String id : new String[] {"first", "check", "retry", "end", "blank", "plain"}) {
            assertTrue(first.contains(id + " Rect["), id);
        }
        assertTrue(first.contains("  no label\n"), first);
        assertTrue(first.contains("  ink none\n"), first);
        assertTrue(first.contains("  line 𠮷野家 再申 465.0 45.798828125\n"), first);
        assertTrue(first.contains("  line 請 A B C  475.0 65.798828125\n"), first);
        assertTrue(first.contains("  line   280.0 281.278125\n"), first);
    }

    private static String runInSeparateJvm() throws Exception {
        String classpath = codeSource(LayoutEngine.class) + File.pathSeparator
                + codeSource(LabelReproducibilityProbe.class);
        Path work = Files.createTempDirectory("pdk-label-probe");
        try {
            ProcessBuilder builder = new ProcessBuilder(javaCommand(), "-Djava.awt.headless=true",
                    "-cp", classpath, LabelReproducibilityProbe.class.getName());
            builder.directory(work.toFile());
            builder.redirectErrorStream(true);
            Process process = builder.start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(process.waitFor(60, TimeUnit.SECONDS), "別 JVM が 60 秒以内に終了しない");
            assertEquals(0, process.exitValue(), output);
            return output;
        } finally {
            try (Stream<Path> paths = Files.walk(work)) {
                paths.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            }
        }
    }

    private static Path codeSource(Class<?> type) throws Exception {
        return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
    }

    private static String javaCommand() {
        String executable = System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java";
        return Path.of(System.getProperty("java.home"), "bin", executable).toString();
    }
}
