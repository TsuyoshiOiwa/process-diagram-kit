package io.github.tsuyoshioiwa.pdk.application;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 共通診断型の構造を固定する試験 (ADR-0023 決定1)。変換と整列は {@link DiagnosticsTest}。
 */
class BuildDiagnosticTest {

    @Test
    void SeverityはERRORとWARNINGだけでINFOはない() {
        assertEquals(List.of(Severity.ERROR, Severity.WARNING), Arrays.asList(Severity.values()));
        assertEquals(0, Severity.ERROR.ordinal(), "宣言順が表示順の第 1 項目 (ERROR を先)");
        assertEquals(1, Severity.WARNING.ordinal());
    }

    @Test
    void Phaseの宣言順はSVG生成の工程順と同じ() {
        assertEquals(List.of("REGISTRY", "DIAGRAM", "LAYOUT", "FIXED_VALIDATION", "ROUTING", "EDGE_LABEL_LAYOUT",
                "SCENE", "GEOMETRY_VALIDATION", "RENDER", "OUTPUT"),
                Arrays.stream(Phase.values()).map(Enum::name).toList());
        assertTrue(Phase.ROUTING.ordinal() < Phase.OUTPUT.ordinal(), "アルファベット順 (OUTPUT が先) ではない");
        assertTrue(Phase.ROUTING.ordinal() < Phase.EDGE_LABEL_LAYOUT.ordinal(), "アルファベット順 (EDGE_LABEL_LAYOUT が先) ではない");
        assertTrue(Phase.SCENE.ordinal() < Phase.RENDER.ordinal(), "アルファベット順 (RENDER が先) ではない");
    }

    @Test
    void targetIdsは不変コピーで_元のリストを後から変えても影響しない() {
        List<String> ids = new ArrayList<>(List.of("a"));
        BuildDiagnostic d = new BuildDiagnostic(Severity.ERROR, Phase.LAYOUT, "UNKNOWN_PARENT", ids, "親 `p` が配置されていない");
        ids.add("b");

        assertEquals(List.of("a"), d.targetIds(), "元のリストを共有しない");
        assertThrows(UnsupportedOperationException.class, () -> d.targetIds().add("b"));
        assertThrows(NullPointerException.class,
                () -> new BuildDiagnostic(Severity.ERROR, Phase.LAYOUT, "X", Arrays.asList("a", null), "原因"));
        // 空 (対象を特定できない) は認める
        assertDoesNotThrow(() -> new BuildDiagnostic(Severity.ERROR, Phase.ROUTING, "TIMEOUT", List.of(), "原因"));
    }

    @Test
    void nullと空白のcodeとmessageを拒否する() {
        assertThrows(NullPointerException.class,
                () -> new BuildDiagnostic(null, Phase.LAYOUT, "X", List.of(), "原因"));
        assertThrows(NullPointerException.class,
                () -> new BuildDiagnostic(Severity.ERROR, null, "X", List.of(), "原因"));
        assertThrows(NullPointerException.class,
                () -> new BuildDiagnostic(Severity.ERROR, Phase.LAYOUT, null, List.of(), "原因"));
        assertThrows(IllegalArgumentException.class,
                () -> new BuildDiagnostic(Severity.ERROR, Phase.LAYOUT, " ", List.of(), "原因"));
        assertThrows(NullPointerException.class,
                () -> new BuildDiagnostic(Severity.ERROR, Phase.LAYOUT, "X", null, "原因"));
        assertThrows(NullPointerException.class,
                () -> new BuildDiagnostic(Severity.ERROR, Phase.LAYOUT, "X", List.of(), null));
        assertThrows(IllegalArgumentException.class,
                () -> new BuildDiagnostic(Severity.ERROR, Phase.LAYOUT, "X", List.of(), ""));
    }

    @Test
    void isErrorはseverityがERRORのときだけtrue() {
        assertTrue(new BuildDiagnostic(Severity.ERROR, Phase.ROUTING, "TIMEOUT", List.of(), "原因").isError());
        assertFalse(new BuildDiagnostic(Severity.WARNING, Phase.ROUTING, "REVISIT", List.of("a"), "原因").isError());
    }
}
