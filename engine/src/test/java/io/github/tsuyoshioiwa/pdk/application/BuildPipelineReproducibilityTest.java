package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.RecordingRouter;
import io.github.tsuyoshioiwa.pdk.layout.EdgeLabelPlacer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.FLOW_001;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.FLOW_002;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.FLOW_003;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.FLOW_004;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.dump;
import static io.github.tsuyoshioiwa.pdk.application.BuildPipelineReproducibilityProbe.input;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 再現性。共通例 P1 を {@link BuildPipeline#run(BuildInput)} に通した結果 (探索グループの辺順と障害物、各辺の点列、
 * ラベルの選択線分と領域と各行の位置、診断) が、別 JVM を 2 回起動しても、そして今動いている JVM の結果とも同じかを
 * 比較する ({@code LabelReproducibilityTest} と同じ手法。子プロセスは {@link BuildPipelineReproducibilityProbe})。
 * 写像の列挙順 ({@code Map.copyOf} は JVM ごとに変わる) に結果が依らないことを、実際のプロセスで確かめる。
 *
 * <p>子プロセスはリポジトリ外の一時ディレクトリで動かし、作業ディレクトリに依存しないことを確認する。ルーターの
 * 実行ファイル (libavoid-server) は ELK の JAR から一時ディレクトリへ展開されるので、別 JVM でも 1 回ずつ展開される。
 */
@Tag("integration")
class BuildPipelineReproducibilityTest {

    @Test
    void 別JVMを2回起動すると_P1のグループ_経路_ラベル_診断が一致する() throws Exception {
        // 今動いている JVM での結果 (BuildPipelineIntegrationTest と同じ入力)
        RecordingRouter router = new RecordingRouter();
        BuildResult inProcess = BuildPipeline.run(input(false, router, new EdgeLabelPlacer()::place));
        String inProcessDump = dump(inProcess, router.requests);

        String first = runInSeparateJvm();
        String second = runInSeparateJvm();

        assertEquals(first, second, "別 JVM の 2 回の結果は同じ");
        assertEquals(inProcessDump, first, "プロセス内の結果と別 JVM の結果は同じ");
        // 中身の前提 (出力が空やエラーで一致していないことを確かめる)
        assertTrue(first.contains("  1 edges flow-001,flow-004 obstacles T,U\n"), first);
        assertTrue(first.contains("  2 edges flow-003 obstacles N,T,U\n"), first);
        for (String edgeId : new String[] {FLOW_001, FLOW_002, FLOW_003, FLOW_004}) {
            assertTrue(first.contains("\n  " + edgeId + " ("), edgeId + " の点列がある:\n" + first);
        }
        assertTrue(first.contains("\n  flow-001 segment 1 "), first);
        assertTrue(first.contains("\n  flow-002 segment 1 "), first);
        assertTrue(first.contains("\n  flow-004 segment 0 "), first);
        assertTrue(first.endsWith("diagnostics\nhasErrors false\n"), "診断なし・ERROR なし:\n" + first);
    }

    private static String runInSeparateJvm() throws Exception {
        // 依存 (ELK とその依存 JAR) ごと渡す。surefire は既定でマニフェストだけの JAR を java.class.path に置くので、
        // 本物の試験クラスパスは surefire.test.class.path に入っている
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        assertTrue(classpath.contains("org.eclipse.elk.alg.libavoid"),
                "別 JVM のクラスパスに ELK の JAR がない: " + classpath);
        Path work = Files.createTempDirectory("pdk-build-probe");
        try {
            ProcessBuilder builder = new ProcessBuilder(javaCommand(), "-Djava.awt.headless=true",
                    "-cp", classpath, BuildPipelineReproducibilityProbe.class.getName());
            builder.directory(work.toFile());
            builder.redirectErrorStream(true);
            Process process = builder.start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(process.waitFor(120, TimeUnit.SECONDS), "別 JVM が 120 秒以内に終了しない");
            assertEquals(0, process.exitValue(), output);
            return output;
        } finally {
            try (Stream<Path> paths = Files.walk(work)) {
                paths.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            }
        }
    }

    private static String javaCommand() {
        String executable = System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java";
        return Path.of(System.getProperty("java.home"), "bin", executable).toString();
    }
}
