package io.github.tsuyoshioiwa.pdk.validation;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.FixedRoute;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.Obstacle;
import io.github.tsuyoshioiwa.pdk.routing.RoutingShape;
import io.github.tsuyoshioiwa.pdk.validation.FixedRouteDiagnostic.Code;
import io.github.tsuyoshioiwa.pdk.validation.FixedRouteDiagnostic.End;
import io.github.tsuyoshioiwa.pdk.validation.FixedRouteDiagnostic.Severity;
import io.github.tsuyoshioiwa.pdk.validation.FixedRouteValidationResult.EdgeValidation;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * FIXED の配線前検査 (docs/plans/08-fixed-route-validation-v2.md §3)。基準図は A = [0, 80, 100, 60]、
 * B = [400, 80, 100, 60]、余白 4。P = (100, 110) は A の EAST、Q = (400, 110) は B の WEST。
 */
class FixedRouteValidatorTest {

    private static final Node A4 = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 4);
    private static final Node B4 = new Node(new NodeId("B"), new Rect(400, 80, 100, 60), 4);

    private static FixedRouteEndpoint endpoint(String nodeId, double x, double y, Side side, Side specified) {
        return new FixedRouteEndpoint(new NodeId(nodeId), new Point(x, y), side, Optional.ofNullable(specified));
    }

    private static FixedRouteEndpoint p() {
        return endpoint("A", 100, 110, Side.EAST, null);
    }

    private static FixedRouteEndpoint q() {
        return endpoint("B", 400, 110, Side.WEST, null);
    }

    private static FixedRouteConnection connection(FixedRouteEndpoint source, FixedRouteEndpoint target) {
        return new FixedRouteConnection(source, target);
    }

    private static Polyline route(String spec) {
        List<Point> points = new ArrayList<>();
        for (String pair : spec.trim().split("\\s+")) {
            String[] xy = pair.split(",");
            points.add(new Point(Double.parseDouble(xy[0]), Double.parseDouble(xy[1])));
        }
        return new Polyline(points);
    }

    private static FixedRoute fixed(String routeSpec) {
        return new FixedRoute(new EdgeId("F1"), route(routeSpec));
    }

    private static FixedRouteValidationResult validate(
            FixedRouteEndpoint source, FixedRouteEndpoint target, String routeSpec, RoutingShape... shapes) {
        List<RoutingShape> all = shapes.length == 0 ? List.of(A4, B4) : List.of(shapes);
        FixedRoute fixedRoute = fixed(routeSpec);
        FixedRouteValidationRequest request = new FixedRouteValidationRequest(
                "D1", List.of(fixedRoute), Map.of(fixedRoute.edgeId(), connection(source, target)), all);
        return FixedRouteValidator.validate(request);
    }

    private static FixedRouteValidationResult validate(String routeSpec, RoutingShape... shapes) {
        return validate(p(), q(), routeSpec, shapes);
    }

    private static EdgeValidation onlyEdge(FixedRouteValidationResult result) {
        assertEquals(1, result.edges().size());
        return result.edges().get(0);
    }

    private static List<Code> codes(FixedRouteValidationResult result) {
        return result.diagnostics().stream().map(FixedRouteDiagnostic::code).toList();
    }

    private static void assertPoints(String spec, EdgeValidation edge) {
        assertEquals(route(spec).points(), edge.route().points());
    }

    // ---- F01〜F09 ----

    @Test
    void F01_斜めの退出と進入は診断なしで全点を保持する() {
        String spec = "100,110 250,40 400,110";
        FixedRouteEndpoint source = endpoint("A", 100, 110, Side.EAST, Side.EAST);
        FixedRouteEndpoint target = endpoint("B", 400, 110, Side.WEST, Side.WEST);

        FixedRouteValidationResult result = validate(source, target, spec);

        assertTrue(result.diagnostics().isEmpty(), result.diagnostics().toString());
        assertTrue(onlyEdge(result).drawable());
        assertPoints(spec, onlyEdge(result));
        assertEquals(List.of("F1"), result.drawableRoutes().stream()
                .map(fixed -> fixed.edgeId().value()).toList());
    }

    @Test
    void F02_急な斜線と同一直線上の中間点はEASTと整合し警告なし() {
        String spec = "100,110 101,100 110,10 400,110";
        FixedRouteEndpoint source = endpoint("A", 100, 110, Side.EAST, Side.EAST);
        FixedRouteEndpoint target = endpoint("B", 400, 110, Side.WEST, Side.WEST);

        FixedRouteValidationResult result = validate(source, target, spec);

        assertTrue(result.diagnostics().isEmpty(), result.diagnostics().toString());
        assertPoints(spec, onlyEdge(result));
    }

    @Test
    void F03_余白内で傾きが変わるとAの警告だけになる() {
        String spec = "100,110 102,108 110,106 400,110";
        FixedRouteEndpoint source = endpoint("A", 100, 110, Side.EAST, Side.EAST);
        FixedRouteEndpoint target = endpoint("B", 400, 110, Side.WEST, Side.WEST);

        FixedRouteValidationResult result = validate(source, target, spec);

        assertEquals(List.of(Code.FORBIDDEN_AREA_INTRUSION), codes(result));
        FixedRouteDiagnostic warning = result.diagnostics().get(0);
        assertEquals(Severity.WARNING, warning.severity());
        assertEquals(List.of("A"), warning.elementIds());
        assertEquals(Optional.empty(), warning.end());
        assertTrue(onlyEdge(result).drawable(), "警告だけの辺は描画可能");
        assertPoints(spec, onlyEdge(result));
    }

    @Test
    void F04_始点の方向違反と余白侵入を検出し直交性の診断は出さない() {
        String spec = "100,110 100,60 300,60 400,110";
        FixedRouteEndpoint source = endpoint("A", 100, 110, Side.EAST, Side.EAST);

        FixedRouteValidationResult result = validate(source, q(), spec);

        assertEquals(List.of(Code.DIRECTION_CONFLICT, Code.FORBIDDEN_AREA_INTRUSION), codes(result));
        FixedRouteDiagnostic direction = result.diagnostics().get(0);
        assertEquals(Severity.ERROR, direction.severity());
        assertEquals(Optional.of(End.SOURCE), direction.end());
        assertEquals(List.of("A"), direction.elementIds());
        assertTrue(direction.message().contains("EAST"));
        assertTrue(direction.message().contains("dx=0.0"));
        FixedRouteDiagnostic warning = result.diagnostics().get(1);
        assertEquals(Severity.WARNING, warning.severity());
        assertEquals(List.of("A"), warning.elementIds());
        assertFalse(onlyEdge(result).drawable());
        assertTrue(result.diagnostics().stream().noneMatch(diagnostic ->
                diagnostic.code().name().contains("ORTHOGONAL")), "直交性の診断はない");
    }

    @Test
    void F05_始点方向だけ未指定なら方向エラーなしでAの警告だけになる() {
        String spec = "100,110 100,60 300,60 400,110";

        FixedRouteValidationResult result = validate(spec);

        assertEquals(List.of(Code.FORBIDDEN_AREA_INTRUSION), codes(result));
        assertEquals(List.of("A"), result.diagnostics().get(0).elementIds());
        assertTrue(onlyEdge(result).drawable(), "A の WARNING だけで描画継続");
        assertPoints(spec, onlyEdge(result));
    }

    @Test
    void F06_ラベル本体を横断するとラベルの警告一つで描画継続する() {
        Obstacle label = new Obstacle("L1", new Rect(190, 94, 120, 32), 4);
        String spec = "100,110 400,110";

        FixedRouteValidationResult result = validate(spec, A4, B4, label);

        assertEquals(List.of(Code.FORBIDDEN_AREA_INTRUSION), codes(result));
        FixedRouteDiagnostic warning = result.diagnostics().get(0);
        assertEquals(List.of("L1"), warning.elementIds());
        assertEquals(Severity.WARNING, warning.severity());
        assertEquals("WARNING\u3000図 D1 の辺 F1 が禁止領域 L1 を通過しています。指定経路を維持します。",
                warning.displayText());
        assertTrue(onlyEdge(result).drawable());
        assertPoints(spec, onlyEdge(result));
    }

    @Test
    void F07_ラベルの余白だけを横断してもF06と同じ警告種別になる() {
        Obstacle label = new Obstacle("L1", new Rect(190, 112, 120, 32), 4);

        FixedRouteValidationResult result = validate("100,110 400,110", A4, B4, label);

        assertEquals(List.of(Code.FORBIDDEN_AREA_INTRUSION), codes(result));
        assertEquals(List.of("L1"), result.diagnostics().get(0).elementIds());
        assertEquals(FixedRouteDiagnostic.Code.FORBIDDEN_AREA_INTRUSION,
                result.diagnostics().get(0).code());
    }

    @Test
    void F08_禁止領域の境界上を進むだけなら診断なし() {
        Obstacle label = new Obstacle("L1", new Rect(190, 114, 120, 32), 4);

        FixedRouteValidationResult result = validate("100,110 400,110", A4, B4, label);

        assertTrue(result.diagnostics().isEmpty(), result.diagnostics().toString());
        assertTrue(onlyEdge(result).drawable());
    }

    @Test
    void F09_斜線の途中で第三者ノードの本体を横断すると元の点列で警告する() {
        Node third = new Node(new NodeId("N3"), new Rect(165, 70, 20, 20), 0);
        String spec = "100,110 250,40 400,110";
        FixedRouteEndpoint source = endpoint("A", 100, 110, Side.EAST, Side.EAST);
        FixedRouteEndpoint target = endpoint("B", 400, 110, Side.WEST, Side.WEST);

        FixedRouteValidationResult result = validate(source, target, spec, A4, B4, third);

        assertEquals(List.of(Code.FORBIDDEN_AREA_INTRUSION), codes(result));
        assertEquals(List.of("N3"), result.diagnostics().get(0).elementIds());
        assertTrue(onlyEdge(result).drawable());
        assertPoints(spec, onlyEdge(result));
        assertEquals(route(spec), result.drawableRoutes().get(0).route());
    }

    // ---- F10〜F12 ----

    @Test
    void F10_同一ポートの折り返しは境界未到達だけ警告し境界到達は診断なし() {
        FixedRouteEndpoint port = endpoint("A", 100, 110, Side.EAST, null);

        FixedRouteValidationResult beforeBoundary = validate(port, port, "100,110 102,110 100,110",
                A4);

        assertEquals(List.of(Code.FORBIDDEN_AREA_INTRUSION), codes(beforeBoundary));
        assertEquals(List.of("A"), beforeBoundary.diagnostics().get(0).elementIds());

        FixedRouteValidationResult onBoundary = validate(port, port, "100,110 104,110 100,110",
                A4);

        assertTrue(onBoundary.diagnostics().isEmpty(), onBoundary.diagnostics().toString());
        assertTrue(onlyEdge(onBoundary).drawable());
    }

    @Test
    void F11_全区間が長さ0なら有効区間なしのエラーで後者は全点保持する() {
        FixedRouteEndpoint port = endpoint("A", 100, 110, Side.EAST, null);

        FixedRouteValidationResult noSegment = validate(port, port, "100,110 100,110 100,110", A4);

        assertEquals(List.of(Code.NO_EFFECTIVE_SEGMENT), codes(noSegment));
        FixedRouteDiagnostic error = noSegment.diagnostics().get(0);
        assertEquals(Severity.ERROR, error.severity());
        assertEquals(Optional.empty(), error.end());
        assertEquals(List.of(), error.elementIds());
        assertFalse(onlyEdge(noSegment).drawable());

        String withZeroEnds = "100,110 100,110 400,110 400,110";
        FixedRouteValidationResult valid = validate(withZeroEnds);

        assertTrue(valid.diagnostics().isEmpty(), valid.diagnostics().toString());
        assertPoints(withZeroEnds, onlyEdge(valid));
        assertTrue(onlyEdge(valid).drawable());
    }

    @Test
    void F12_未知ノードはERRORで対象端と要素IDを返す() {
        FixedRouteEndpoint unknown = new FixedRouteEndpoint(new NodeId("Z"), new Point(100, 110), Side.EAST);
        FixedRouteValidationResult result = validate(unknown, q(), "100,110 400,110", B4);

        assertEquals(List.of(Code.UNKNOWN_NODE), codes(result));
        FixedRouteDiagnostic error = result.diagnostics().get(0);
        assertEquals(Severity.ERROR, error.severity());
        assertEquals(Optional.of(End.SOURCE), error.end());
        assertEquals(List.of("Z"), error.elementIds());
        assertFalse(onlyEdge(result).drawable());
    }

    @Test
    void F12_接続できないラベルのIDはERRORで対象端と要素IDを返す() {
        Obstacle label = new Obstacle("L1", new Rect(190, 94, 120, 32), 4);
        FixedRouteEndpoint target = endpoint("L1", 186, 110, Side.WEST, null);

        FixedRouteValidationResult result = validate(p(), target, "100,110 186,110", A4, label);

        assertEquals(List.of(Code.NON_CONNECTABLE_SHAPE), codes(result));
        FixedRouteDiagnostic error = result.diagnostics().get(0);
        assertEquals(Optional.of(End.TARGET), error.end());
        assertEquals(List.of("L1"), error.elementIds());
        assertFalse(onlyEdge(result).drawable());
    }

    @Test
    void F12_指定辺の外の接続点はERRORで対象端と要素IDを返す() {
        FixedRouteEndpoint offSide = endpoint("A", 100, 60, Side.EAST, null);

        FixedRouteValidationResult result = validate(offSide, q(), "100,60 400,110");

        assertEquals(List.of(Code.ENDPOINT_NOT_ON_SIDE), codes(result));
        FixedRouteDiagnostic error = result.diagnostics().get(0);
        assertEquals(Optional.of(End.SOURCE), error.end());
        assertEquals(List.of("A"), error.elementIds());
        assertTrue(error.message().contains("EAST"));
    }

    @Test
    void F12_始終点のずれはERRORで期待座標と実座標を返す() {
        FixedRouteValidationResult source = validate(p(), q(), "101,110 400,110");
        assertEquals(List.of(Code.ENDPOINT_MISMATCH), codes(source));
        assertEquals(Optional.of(End.SOURCE), source.diagnostics().get(0).end());
        assertEquals(List.of("A"), source.diagnostics().get(0).elementIds());
        assertTrue(source.diagnostics().get(0).message().contains("(101.0, 110.0)"));
        assertTrue(source.diagnostics().get(0).message().contains("(100.0, 110.0)"));

        FixedRouteValidationResult both = validate(p(), q(), "101,110 399,110");
        assertEquals(List.of(Code.ENDPOINT_MISMATCH, Code.ENDPOINT_MISMATCH), codes(both));
        assertEquals(Optional.of(End.SOURCE), both.diagnostics().get(0).end());
        assertEquals(Optional.of(End.TARGET), both.diagnostics().get(1).end());
    }

    @Test
    void 許容誤差内の端点ずれは補正せずに一致として扱う() {
        String spec = "100.0000005,110 400,110";

        FixedRouteValidationResult result = validate(spec);

        assertTrue(result.diagnostics().isEmpty(), result.diagnostics().toString());
        assertEquals(new Point(100.0000005, 110), onlyEdge(result).route().start(),
                "ELK 応答用の端点補正を FIXED に適用しない");
    }

    // ---- 追加: 四方向、明示方向、角、小数、接触、再侵入、余白の重なり ----

    @Test
    void 四方向で斜めの外向きは警告なしで接線と内向きはAの警告になる() {
        Node a = new Node(new NodeId("A"), new Rect(50, 50, 60, 40), 4);
        record Case(Side side, double x, double y, double ox, double oy, double tx, double ty,
                    double ix, double iy) {
        }
        List<Case> cases = List.of(
                new Case(Side.NORTH, 80, 50, 82, 30, 150, 50, 82, 70),
                new Case(Side.EAST, 110, 70, 130, 68, 110, 40, 90, 70),
                new Case(Side.SOUTH, 80, 90, 82, 110, 150, 90, 78, 72),
                new Case(Side.WEST, 50, 70, 30, 68, 50, 40, 70, 70));
        for (Case c : cases) {
            FixedRouteEndpoint port = endpoint("A", c.x(), c.y(), c.side(), null);
            String outward = point(c.x(), c.y()) + " " + point(c.ox(), c.oy()) + " " + point(c.x(), c.y());
            FixedRouteValidationResult ok = validate(port, port, outward, a);
            assertTrue(ok.diagnostics().isEmpty(), c.side() + " 外向き: " + ok.diagnostics());

            String tangent = point(c.x(), c.y()) + " " + point(c.tx(), c.ty()) + " " + point(c.x(), c.y());
            FixedRouteValidationResult tangentResult = validate(port, port, tangent, a);
            assertEquals(List.of("A"), tangentResult.diagnostics().stream()
                    .flatMap(diagnostic -> diagnostic.elementIds().stream()).toList(),
                    c.side() + " 接線: " + tangentResult.diagnostics());

            String inward = point(c.x(), c.y()) + " " + point(c.ix(), c.iy()) + " " + point(c.x(), c.y());
            FixedRouteValidationResult inwardResult = validate(port, port, inward, a);
            assertTrue(inwardResult.diagnostics().stream()
                    .anyMatch(diagnostic -> diagnostic.elementIds().contains("A")),
                    c.side() + " 内向き: " + inwardResult.diagnostics());
        }
    }

    @Test
    void 終点だけの明示方向矛盾はTARGETのERRORになる() {
        FixedRouteEndpoint target = endpoint("B", 400, 110, Side.WEST, Side.EAST);

        FixedRouteValidationResult result = validate(p(), target, "100,110 400,110");

        assertTrue(result.diagnostics().stream().anyMatch(diagnostic ->
                diagnostic.code() == Code.DIRECTION_CONFLICT
                        && diagnostic.end().equals(Optional.of(End.TARGET))
                        && diagnostic.severity() == Severity.ERROR));
        assertTrue(result.diagnostics().stream().anyMatch(diagnostic ->
                diagnostic.code() == Code.DIRECTION_CONFLICT
                        && diagnostic.end().equals(Optional.of(End.TARGET))
                        && diagnostic.message().contains("EAST")
                        && diagnostic.message().contains("dx=-300.0")));
    }

    @Test
    void 角のポートでは明示されたsideを優先して余白の退出を許容する() {
        FixedRouteEndpoint corner = endpoint("A", 100, 80, Side.NORTH, Side.EAST);

        FixedRouteValidationResult result = validate(corner, q(), "100,80 120,80 400,110");

        assertTrue(result.diagnostics().isEmpty(), result.diagnostics().toString());

        FixedRouteEndpoint north = endpoint("A", 100, 80, Side.NORTH, Side.NORTH);
        FixedRouteValidationResult conflict = validate(north, q(), "100,80 120,80 400,110");
        assertTrue(conflict.diagnostics().stream().anyMatch(diagnostic ->
                diagnostic.code() == Code.DIRECTION_CONFLICT
                        && diagnostic.end().equals(Optional.of(End.SOURCE))));
    }

    @Test
    void 小数座標の同一直線は折れとみなさず傾きの変化は折れとみなす() {
        String collinear = "100,110 100.1,109.7 100.2,109.4 100.3,109.1 110,80 400,110";
        FixedRouteValidationResult ok = validate(collinear);
        assertTrue(ok.diagnostics().isEmpty(), ok.diagnostics().toString());

        String bent = "100,110 100.1,109.7 100.2,109.7001 110,100 400,110";
        FixedRouteValidationResult bend = validate(bent);
        assertEquals(List.of("A"), bend.diagnostics().stream()
                .flatMap(diagnostic -> diagnostic.elementIds().stream()).toList());
    }

    @Test
    void 第三者の矩形の境界への一点接触だけなら診断なし() {
        Node third = new Node(new NodeId("N3"), new Rect(150, 60, 20, 20), 0);
        String spec = "100,110 170,80 400,110";

        FixedRouteValidationResult result = validate(spec, A4, B4, third);

        assertTrue(result.diagnostics().isEmpty(), result.diagnostics().toString());
        assertTrue(onlyEdge(result).drawable());
    }

    @Test
    void 退出後の再侵入はAの警告になる() {
        String spec = "100,110 120,110 102,110 400,110";

        FixedRouteValidationResult result = validate(spec);

        assertEquals(List.of(Code.FORBIDDEN_AREA_INTRUSION), codes(result));
        assertEquals(List.of("A"), result.diagnostics().get(0).elementIds());
        assertTrue(onlyEdge(result).drawable());
    }

    @Test
    void 異なるノードの余白が重なる直接接続は直進で許容する() {
        Node nearB = new Node(new NodeId("B"), new Rect(102, 80, 100, 60), 4);
        FixedRouteEndpoint target = endpoint("B", 102, 110, Side.WEST, null);

        FixedRouteValidationResult result = validate(p(), target, "100,110 102,110", A4, nearB);

        assertTrue(result.diagnostics().isEmpty(), result.diagnostics().toString());
        assertTrue(onlyEdge(result).drawable());
    }

    @Test
    void 同じ図形への複数回の侵入と複数図形は入力順で重複なく一つの警告にまとめる() {
        Obstacle o1 = new Obstacle("O1", new Rect(240, 100, 20, 20), 0);
        Obstacle o2 = new Obstacle("O2", new Rect(300, 105, 20, 20), 0);
        String spec = "100,110 250,110 250,150 250,110 350,110 400,110";

        FixedRouteValidationResult result = validate(spec, A4, B4, o2, o1);

        List<FixedRouteDiagnostic> warnings = result.diagnostics().stream()
                .filter(diagnostic -> diagnostic.code() == Code.FORBIDDEN_AREA_INTRUSION).toList();
        assertEquals(1, warnings.size());
        assertEquals(List.of("O2", "O1"), warnings.get(0).elementIds(), "図形の入力順・重複なし");
        assertEquals("WARNING\u3000図 D1 の辺 F1 が禁止領域 O2、O1 を通過しています。指定経路を維持します。",
                warnings.get(0).displayText());
    }

    @Test
    void 正常と警告とエラーの辺を混在させエラー後も検査し描画継続を渡す() {
        Obstacle label = new Obstacle("L1", new Rect(190, 94, 120, 32), 4);
        String errorSpec = "100,110 100,60 300,60 400,110";
        String normalSpec = "100,110 250,40 400,110";
        String warningSpec = "100,110 400,110";
        FixedRoute e1 = new FixedRoute(new EdgeId("E1"), route(errorSpec));
        FixedRoute e2 = new FixedRoute(new EdgeId("E2"), route(normalSpec));
        FixedRoute e3 = new FixedRoute(new EdgeId("E3"), route(warningSpec));
        Map<EdgeId, FixedRouteConnection> connections = new LinkedHashMap<>();
        connections.put(e1.edgeId(), connection(endpoint("A", 100, 110, Side.EAST, Side.EAST), q()));
        connections.put(e2.edgeId(), connection(endpoint("A", 100, 110, Side.EAST, Side.EAST),
                endpoint("B", 400, 110, Side.WEST, Side.WEST)));
        connections.put(e3.edgeId(), connection(p(), q()));
        FixedRouteValidationRequest request = new FixedRouteValidationRequest(
                "D1", List.of(e1, e2, e3), connections, List.of(A4, B4, label));

        FixedRouteValidationResult result = FixedRouteValidator.validate(request);

        assertEquals(List.of("E1", "E2", "E3"),
                result.edges().stream().map(EdgeValidation::edgeId).map(EdgeId::value).toList());
        assertEquals(List.of(
                Code.DIRECTION_CONFLICT,
                Code.FORBIDDEN_AREA_INTRUSION,
                Code.FORBIDDEN_AREA_INTRUSION), codes(result));
        assertEquals(Optional.of(End.SOURCE), result.diagnostics().get(0).end());
        assertEquals(List.of("A"), result.diagnostics().get(1).elementIds());
        assertEquals(List.of("L1"), result.diagnostics().get(2).elementIds());
        assertFalse(result.edges().get(0).drawable());
        assertTrue(result.edges().get(1).drawable());
        assertTrue(result.edges().get(2).drawable(), "警告だけの E3 は描画可能");
        assertEquals(List.of("E2", "E3"), result.drawableRoutes().stream()
                .map(fixed -> fixed.edgeId().value()).toList());
        assertEquals(route(normalSpec).points(), result.drawableRoutes().get(0).route().points());
        assertEquals(route(warningSpec).points(), result.drawableRoutes().get(1).route().points());
    }

    // ---- 入出力の型 ----

    @Test
    void 接続情報の要求は重複IDと欠落を拒否する() {
        FixedRoute fixedRoute = fixed("100,110 400,110");
        FixedRouteConnection conn = connection(p(), q());

        assertThrows(IllegalArgumentException.class, () -> new FixedRouteValidationRequest(
                "D1", List.of(fixedRoute, fixedRoute), Map.of(new EdgeId("F1"), conn), List.of(A4, B4)));
        assertThrows(IllegalArgumentException.class, () -> new FixedRouteValidationRequest(
                "D1", List.of(fixedRoute), Map.of(), List.of(A4, B4)));
        assertThrows(IllegalArgumentException.class, () -> new FixedRouteValidationRequest(
                " ", List.of(fixedRoute), Map.of(new EdgeId("F1"), conn), List.of(A4, B4)));
        assertThrows(NullPointerException.class, () -> FixedRouteValidator.validate(null));
    }

    @Test
    void 明示方向の有無と解決済みsideを区別し角では明示を優先する() {
        FixedRouteEndpoint unspecified = endpoint("A", 100, 80, Side.NORTH, null);
        FixedRouteEndpoint explicit = endpoint("A", 100, 80, Side.NORTH, Side.EAST);

        assertFalse(unspecified.hasSpecifiedDirection());
        assertEquals(Side.NORTH, unspecified.effectiveSide());
        assertTrue(explicit.hasSpecifiedDirection());
        assertEquals(Side.EAST, explicit.effectiveSide());
        assertEquals(Side.NORTH, explicit.side());
    }

    @Test
    void 診断の重大度は検査コードから決まり要素IDは不変である() {
        Obstacle label = new Obstacle("L1", new Rect(190, 94, 120, 32), 4);
        FixedRouteValidationResult result = validate("100,110 400,110", A4, B4, label);
        FixedRouteDiagnostic warning = result.diagnostics().get(0);

        assertEquals(Severity.WARNING, warning.code().severity());
        assertEquals(Severity.WARNING, warning.severity());
        assertThrows(UnsupportedOperationException.class, () -> warning.elementIds().add("L2"));
        assertEquals("ERROR\u3000図 D1 の辺 F1：原因", new FixedRouteDiagnostic(
                "D1", new EdgeId("F1"), Code.UNKNOWN_NODE, Optional.of(End.SOURCE), List.of("Z"), "原因")
                .displayText());
    }

    private static String point(double x, double y) {
        return x + "," + y;
    }
}
