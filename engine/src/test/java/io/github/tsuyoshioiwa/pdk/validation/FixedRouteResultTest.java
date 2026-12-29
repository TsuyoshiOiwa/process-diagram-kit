package io.github.tsuyoshioiwa.pdk.validation;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.Obstacle;
import io.github.tsuyoshioiwa.pdk.routing.RoutingShape;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 辺ごとの結果 ({@link FixedRouteValidator.EdgeValidation}) と集計 ({@link FixedRouteValidator.Result}) の試験
 * (docs/plans/08a-fixed-route-refinement.md §5、ADR-0010)。ジオメトリだけ。プロセスなし。
 * 実行時間を合否条件にしない。順序・一意性・件数で確認する。
 */
class FixedRouteResultTest {

    private static final String DIAGRAM = "D1";
    private static final Node A = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 4);
    private static final Node B = new Node(new NodeId("B"), new Rect(400, 80, 100, 60), 4);
    private static final Endpoint P = new Endpoint(new NodeId("A"), new Point(100, 110), Side.EAST);
    private static final Endpoint Q = new Endpoint(new NodeId("B"), new Point(400, 110), Side.WEST);

    @Test
    void 正常_警告のみ_複数ERROR_ERRORとWARNING併発を混在させても入力順にちょうど1件ずつ返す() {
        Obstacle l1 = new Obstacle("L1", new Rect(190, 94, 120, 32), 4);
        FixedEdge normal = explicit("F1", "100,110 150,110 150,150 350,150 350,110 400,110");
        FixedEdge warning = explicit("F2", "100,110 400,110");                                   // L1 を横切る警告のみ
        FixedEdge multiError = new FixedEdge(new EdgeId("F3"), route("101,110 100,60 400,109"),  // 始終点ずれ ×2 + 方向
                FixedEnd.explicit(P, Side.EAST), FixedEnd.explicit(Q, Side.WEST));
        FixedEdge both = explicit("F4", "100,110 100,60 300,60 400,110");                         // 方向 ERROR + A の警告
        FixedEdge unresolved = explicit("F5", "10,110 400,110",
                new Endpoint(new NodeId("Z"), new Point(10, 110), Side.EAST), Q);                // UNRESOLVED + A の警告

        FixedRouteValidator.Result result = validate(List.of(A, B, l1), normal, warning, multiError, both, unresolved);

        assertEquals(5, result.edgeValidations().size(), "全入力辺に対してちょうど 1 件");
        assertEquals(List.of(new EdgeId("F1"), new EdgeId("F2"), new EdgeId("F3"), new EdgeId("F4"), new EdgeId("F5")),
                result.edgeValidations().stream().map(v -> v.edge().edgeId()).toList(), "入力順");
        assertSame(normal, result.edgeValidations().get(0).edge(), "元の FixedEdge のインスタンス");
        assertSame(unresolved, result.edgeValidations().get(4).edge());

        // 辺ごとの診断
        assertEquals(List.of(), result.edgeValidations().get(0).diagnostics(), "F1 正常");
        assertEquals(List.of(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION),
                codes(result.edgeValidations().get(1).diagnostics()), "F2 警告のみ");
        assertEquals(List.of(DiagnosticCode.FIXED_ROUTE_ENDPOINT_MISMATCH, DiagnosticCode.FIXED_ROUTE_ENDPOINT_MISMATCH,
                DiagnosticCode.FIXED_DIRECTION_MISMATCH, DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION),
                codes(result.edgeValidations().get(2).diagnostics()), "F3 複数 ERROR + WARNING");
        assertEquals(List.of(DiagnosticCode.FIXED_DIRECTION_MISMATCH, DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION),
                codes(result.edgeValidations().get(3).diagnostics()), "F4 ERROR + WARNING 併発");
        assertEquals(List.of(DiagnosticCode.FIXED_END_UNRESOLVED, DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION),
                codes(result.edgeValidations().get(4).diagnostics()), "F5 ERROR + WARNING");

        // 描画可否は辺ごとに診断から決まる
        assertEquals(List.of(true, true, false, false, false),
                result.edgeValidations().stream().map(FixedRouteValidator.EdgeValidation::drawable).toList());
        assertEquals(List.of(new EdgeId("F1"), new EdgeId("F2")), ids(result.drawable()), "正常辺と警告辺は描画を続ける");
        assertEquals(List.of(new EdgeId("F3"), new EdgeId("F4"), new EdgeId("F5")), result.rejected(), "入力順");
        assertTrue(result.hasErrors());

        // 全診断は辺の入力順で連結したもの
        assertEquals(result.edgeValidations().stream().flatMap(v -> v.diagnostics().stream()).toList(),
                result.diagnostics());
        assertEquals(0 + 1 + 4 + 2 + 2, result.diagnostics().size());
        assertEquals(codes(result.edgeValidations().get(2).diagnostics()), codes(result.diagnosticsFor(new EdgeId("F3"))));
        assertEquals(List.of(), result.diagnosticsFor(new EdgeId("F1")), "診断のない辺も結果にはある");
        assertEquals(List.of(), result.diagnosticsFor(new EdgeId("unknown")), "未知の辺は空");
    }

    @Test
    void 空入力は空の結果になり図IDだけを持つ() {
        FixedRouteValidator.Result result = validate(List.of(A, B));

        assertEquals(List.of(), result.edgeValidations());
        assertEquals(List.of(), result.diagnostics());
        assertEquals(List.of(), result.drawable());
        assertEquals(List.of(), result.rejected());
        assertFalse(result.hasErrors());
        assertEquals(DIAGRAM, result.diagramId());
        assertEquals(List.of(), result.diagnosticsFor(new EdgeId("F1")));
    }

    @Test
    void 図形がなくても全辺を検査して結果に残す() {
        FixedRouteValidator.Result result = validate(List.of(), explicit("F1", "100,110 400,110"));

        assertEquals(1, result.edgeValidations().size());
        assertEquals(List.of(DiagnosticCode.FIXED_END_UNRESOLVED, DiagnosticCode.FIXED_END_UNRESOLVED),
                codes(result.edgeValidations().get(0).diagnostics()));
        assertEquals(List.of(new EdgeId("F1")), result.rejected());
    }

    @Test
    void 拒否した辺の元の点列も入力と同じインスタンスで参照できる() {
        Polyline original = route("100,110 100,60 300,60 400,110");
        FixedEdge rejected = new FixedEdge(new EdgeId("F1"), original, FixedEnd.explicit(P, Side.EAST),
                FixedEnd.explicit(Q, Side.WEST));
        Polyline okPoints = route("100,110 250,40 400,110");
        FixedEdge ok = new FixedEdge(new EdgeId("F2"), okPoints, FixedEnd.explicit(P, Side.EAST), FixedEnd.explicit(Q, Side.WEST));

        FixedRouteValidator.Result result = validate(List.of(A, B), rejected, ok);

        FixedRouteValidator.EdgeValidation validation = result.edgeValidations().get(0);
        assertFalse(validation.drawable());
        assertSame(rejected, validation.edge());
        assertSame(original, validation.edge().route(), "点列を作り直さない");
        assertEquals(4, validation.edge().route().points().size());
        assertSame(okPoints, result.drawable().get(0).route());
        assertEquals(F1Id(), result.edgeValidations().get(0).edge().edgeId());
    }

    @Test
    void EdgeValidation_はnull_別の辺の診断_可変なリストを拒否する() {
        FixedEdge edge = explicit("F1", "100,110 400,110");
        Diagnostic own = Diagnostic.of(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, DIAGRAM, F1Id(), Optional.empty(),
                List.of("L1"), "x");
        Diagnostic other = Diagnostic.of(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, DIAGRAM, new EdgeId("F2"),
                Optional.empty(), List.of(), "x");

        assertThrows(NullPointerException.class, () -> new FixedRouteValidator.EdgeValidation(null, List.of()));
        assertThrows(NullPointerException.class, () -> new FixedRouteValidator.EdgeValidation(edge, null));
        assertThrows(NullPointerException.class,
                () -> new FixedRouteValidator.EdgeValidation(edge, Arrays_asList(own, null)));
        assertThrows(IllegalArgumentException.class,
                () -> new FixedRouteValidator.EdgeValidation(edge, List.of(other)), "別の辺の診断の混入");

        assertDoesNotThrow(() -> new FixedRouteValidator.EdgeValidation(edge, List.of(own)));
        List<Diagnostic> mutable = new ArrayList<>(List.of(own));
        FixedRouteValidator.EdgeValidation validation = new FixedRouteValidator.EdgeValidation(edge, mutable);
        mutable.clear();
        assertEquals(1, validation.diagnostics().size(), "防御的にコピーする");
        assertThrows(UnsupportedOperationException.class, () -> validation.diagnostics().clear());
    }

    @Test
    void 多数のエラー辺でも順序と一意性が保たれ集計は線形であることを構造で確認する() {
        // 正常 (偶数) と UNRESOLVED のエラー辺 (奇数) を交互に 2000 本。固定閾値の時間は合否にしない
        int count = 2000;
        Endpoint unknown = new Endpoint(new NodeId("Z"), new Point(10, 110), Side.EAST);
        List<FixedEdge> edges = new ArrayList<>(count);
        List<EdgeId> expectedRejected = new ArrayList<>();
        List<EdgeId> expectedDrawable = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            EdgeId id = new EdgeId("E" + i);
            if (i % 2 == 0) {
                edges.add(explicit(id.value(), "100,110 250,40 400,110"));
                expectedDrawable.add(id);
            } else {
                edges.add(new FixedEdge(id, route("10,110 400,110"), FixedEnd.explicit(unknown, Side.EAST),
                        FixedEnd.explicit(Q, Side.WEST)));
                expectedRejected.add(id);
            }
        }

        FixedRouteValidator.Result result = validate(List.of(A, B), edges.toArray(new FixedEdge[0]));

        assertEquals(count, result.edgeValidations().size());
        assertEquals(expectedRejected, result.rejected(), "拒否は入力順");
        assertEquals(expectedDrawable, ids(result.drawable()), "描画対象は入力順");
        assertEquals(expectedRejected.size(), new HashSet<>(result.rejected()).size(), "拒否 ID は一意");
        assertEquals(expectedDrawable.size(), new HashSet<>(ids(result.drawable())).size());
        assertTrue(result.hasErrors());
        assertEquals(count / 2 * 2, result.diagnostics().size(), "エラー辺はそれぞれ UNRESOLVED + A の警告の 2 件");

        // 辺 ID による検索はどの辺でも同じ結果
        for (int i : new int[] {0, 1, 999, 1000, 1999}) {
            List<Diagnostic> expected = result.edgeValidations().get(i).diagnostics();
            assertEquals(expected, result.diagnosticsFor(edges.get(i).edgeId()), "E" + i);
        }
    }

    @Test
    void Result_の等価性は図IDと辺ごとの結果で決まる() {
        FixedEdge edge = explicit("F1", "100,110 400,110");
        FixedRouteValidator.Result a = new FixedRouteValidator.Result(DIAGRAM, List.of(new FixedRouteValidator.EdgeValidation(edge, List.of())));
        FixedRouteValidator.Result b = validate(List.of(A, B), edge);
        FixedRouteValidator.Result c = new FixedRouteValidator.Result("D2", List.of(new FixedRouteValidator.EdgeValidation(edge, List.of())));

        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, c);
        assertTrue(a.toString().startsWith("Result[diagramId=D1, edgeValidations=[EdgeValidation[edge=FixedEdge[edgeId=EdgeId[value=F1]"),
                a.toString());
    }

    // ---- helpers ----

    private static EdgeId F1Id() {
        return new EdgeId("F1");
    }

    @SafeVarargs
    private static <T> List<T> Arrays_asList(T... items) {
        return java.util.Arrays.asList(items);
    }

    private static FixedRouteValidator.Result validate(List<? extends RoutingShape> shapes, FixedEdge... edges) {
        return FixedRouteValidator.validate(new FixedRouteValidator.Request(DIAGRAM, shapes, List.of(edges)));
    }

    private static FixedEdge explicit(String id, String points) {
        return explicit(id, points, P, Q);
    }

    private static FixedEdge explicit(String id, String points, Endpoint source, Endpoint target) {
        return new FixedEdge(new EdgeId(id), route(points), FixedEnd.explicit(source, source.side()),
                FixedEnd.explicit(target, target.side()));
    }

    private static List<DiagnosticCode> codes(List<Diagnostic> diagnostics) {
        return diagnostics.stream().map(Diagnostic::code).toList();
    }

    private static List<EdgeId> ids(List<FixedEdge> edges) {
        return edges.stream().map(FixedEdge::edgeId).toList();
    }

    private static Polyline route(String points) {
        String[] tokens = points.split("\\s+");
        Point[] parsed = new Point[tokens.length];
        for (int i = 0; i < tokens.length; i++) {
            String[] xy = tokens[i].split(",");
            parsed[i] = new Point(Double.parseDouble(xy[0]), Double.parseDouble(xy[1]));
        }
        return Polyline.of(parsed);
    }
}
