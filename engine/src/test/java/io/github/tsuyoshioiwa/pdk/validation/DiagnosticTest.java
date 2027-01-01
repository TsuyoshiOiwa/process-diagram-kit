package io.github.tsuyoshioiwa.pdk.validation;

import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 診断コードと重大度の対応を一元化したことの試験 (docs/plans/08a-fixed-route-refinement.md §4、ADR-0010)。
 * 重大度は {@link DiagnosticCode#severity()} からだけ決まり、検査処理は上書きできない。
 */
class DiagnosticTest {

    private static final String DIAGRAM = "D1";
    private static final EdgeId F1 = new EdgeId("F1");

    @Test
    void 現行6コードのうち侵入だけがWARNINGで残る5つはERRORである() {
        // 旧 FIXED_END_NOT_CONNECTABLE は、どのノードも接続先になれるようになって (ADR-0020 決定1・3) 発生条件が消えたので
        // 削除した。残るコードの名前と重大度は変えない (ADR-0010 決定4)
        assertEquals(List.of("FIXED_END_UNRESOLVED", "FIXED_END_OFF_EDGE", "FIXED_ROUTE_ENDPOINT_MISMATCH",
                "FIXED_ROUTE_NO_SEGMENT", "FIXED_DIRECTION_MISMATCH", "FIXED_FORBIDDEN_AREA_INTRUSION"),
                Arrays.stream(DiagnosticCode.values()).map(Enum::name).toList(), "コード名は変えない。宣言順");
        for (DiagnosticCode code : DiagnosticCode.values()) {
            Severity expected = code == DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION ? Severity.WARNING : Severity.ERROR;
            assertEquals(expected, code.severity(), code.name());
        }
        assertEquals(1, Arrays.stream(DiagnosticCode.values()).filter(c -> c.severity() == Severity.WARNING).count());
        assertEquals(5, Arrays.stream(DiagnosticCode.values()).filter(c -> c.severity() == Severity.ERROR).count());
    }

    @Test
    void 生成時の重大度はコードから取得し矛盾する指定は拒否する() {
        for (DiagnosticCode code : DiagnosticCode.values()) {
            Diagnostic d = Diagnostic.of(code, DIAGRAM, F1, Optional.empty(), List.of(), "x");
            assertEquals(code.severity(), d.severity(), code.name());

            Severity opposite = code.severity() == Severity.ERROR ? Severity.WARNING : Severity.ERROR;
            assertThrows(IllegalArgumentException.class, () -> new Diagnostic(code, opposite, DIAGRAM, F1,
                    Optional.empty(), List.of(), "x"), code.name() + " は " + opposite + " にできない");
            assertDoesNotThrow(() -> new Diagnostic(code, code.severity(), DIAGRAM, F1, Optional.empty(), List.of(), "x"));
        }
    }

    @Test
    void severity_isError_display_と描画可否が同じ判定に従うことを全コードで確認する() {
        for (DiagnosticCode code : DiagnosticCode.values()) {
            Diagnostic d = Diagnostic.of(code, DIAGRAM, F1, Optional.empty(), List.of(), "原因");
            boolean error = code.severity() == Severity.ERROR;

            assertEquals(code.severity(), d.severity(), code.name());
            assertEquals(error, d.isError(), code.name());
            assertEquals(d.severity() + "\u3000図 D1 の原因", d.display(), code.name() + " 表示は重大度で始まる");
            assertTrue(d.display().startsWith(d.severity().name()), code.name());

            // 描画可否は isError だけから決まる
            FixedEdge edge = new FixedEdge(F1, io.github.tsuyoshioiwa.pdk.geometry.Polyline.of(
                    new io.github.tsuyoshioiwa.pdk.geometry.Point(0, 0), new io.github.tsuyoshioiwa.pdk.geometry.Point(1, 1)),
                    FixedEnd.unspecified(new io.github.tsuyoshioiwa.pdk.routing.Endpoint(new io.github.tsuyoshioiwa.pdk.routing.NodeId("A"),
                            new io.github.tsuyoshioiwa.pdk.geometry.Point(0, 0), io.github.tsuyoshioiwa.pdk.geometry.Side.WEST)),
                    FixedEnd.unspecified(new io.github.tsuyoshioiwa.pdk.routing.Endpoint(new io.github.tsuyoshioiwa.pdk.routing.NodeId("B"),
                            new io.github.tsuyoshioiwa.pdk.geometry.Point(1, 1), io.github.tsuyoshioiwa.pdk.geometry.Side.EAST)));
            assertEquals(!error, new FixedRouteValidator.EdgeValidation(edge, List.of(d)).drawable(), code.name());
        }
    }

    @Test
    void 侵入の表示例は経路を変更しないことだけを述べ描画対象への採否は別に返す() {
        Diagnostic warning = Diagnostic.of(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, DIAGRAM, F1, Optional.empty(),
                List.of("L1", "N3"), "辺 F1 が禁止領域 L1、N3 を通過しています。指定経路は変更しません。");
        assertEquals("WARNING　図 D1 の辺 F1 が禁止領域 L1、N3 を通過しています。指定経路は変更しません。", warning.display());
        assertFalse(warning.display().contains("維持"), "「維持」は描画されると誤解されうる");
        assertFalse(warning.isError());

        // ERROR 併発時も侵入警告は WARNING のまま (F04 と同じ辺)
        Diagnostic directionError = Diagnostic.of(DiagnosticCode.FIXED_DIRECTION_MISMATCH, DIAGRAM, F1,
                Optional.of(EdgeEnd.SOURCE), List.of(), "辺 F1 の接続元は EAST へ出るよう明示されているが、");
        assertEquals(Severity.ERROR, directionError.severity());
        assertEquals(Severity.WARNING, warning.severity(), "ERROR が併発しても侵入警告の重大度を保持する");
    }

    @Test
    void of_とコンストラクターはnullと空白を拒否し対象IDは不変である() {
        assertThrows(NullPointerException.class, () -> Diagnostic.of(null, DIAGRAM, F1, Optional.empty(), List.of(), "x"));
        assertThrows(NullPointerException.class,
                () -> Diagnostic.of(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, null, F1, Optional.empty(), List.of(), "x"));
        assertThrows(IllegalArgumentException.class,
                () -> Diagnostic.of(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, "", F1, Optional.empty(), List.of(), "x"));
        assertThrows(NullPointerException.class,
                () -> Diagnostic.of(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, DIAGRAM, null, Optional.empty(), List.of(), "x"));
        assertThrows(NullPointerException.class,
                () -> Diagnostic.of(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, DIAGRAM, F1, null, List.of(), "x"));
        assertThrows(NullPointerException.class,
                () -> Diagnostic.of(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, DIAGRAM, F1, Optional.empty(), null, "x"));
        assertThrows(IllegalArgumentException.class,
                () -> Diagnostic.of(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, DIAGRAM, F1, Optional.empty(), List.of(), " "));

        Diagnostic d = Diagnostic.of(DiagnosticCode.FIXED_END_UNRESOLVED, DIAGRAM, F1, Optional.of(EdgeEnd.SOURCE),
                List.of("Z"), "x");
        assertEquals(List.of("Z"), d.subjectIds());
        assertEquals(Optional.of(EdgeEnd.SOURCE), d.end());
        assertThrows(UnsupportedOperationException.class, () -> d.subjectIds().add("B"));
    }
}
