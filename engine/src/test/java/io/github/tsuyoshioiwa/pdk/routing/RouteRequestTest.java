package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link RouteRequest} の {@code viaPoints} (ADR-0012 決定1) と、{@link RouteResult.Routed} の {@code warnings}・
 * {@link RouteWarning} (決定14) の公開契約。
 */
class RouteRequestTest {

    private static final Endpoint A_EAST = new Endpoint(new NodeId("A"), new Point(100, 110), Side.EAST);
    private static final Endpoint B_WEST = new Endpoint(new NodeId("B"), new Point(400, 110), Side.WEST);

    @Test
    void viaPointsは空ならAUTO_空でなければVIA() {
        RouteRequest auto = new RouteRequest(new EdgeId("F1"), A_EAST, B_WEST);
        RouteRequest autoEmpty = new RouteRequest(new EdgeId("F1"), A_EAST, B_WEST, List.of());
        RouteRequest via = new RouteRequest(new EdgeId("V2"), A_EAST, B_WEST, List.of(new Point(250, 60)));

        assertEquals(List.of(), auto.viaPoints(), "3 引数は viaPoints = List.of()");
        assertEquals(List.of(), autoEmpty.viaPoints(), "空列は AUTO と同じ");
        assertFalse(auto.isVia());
        assertFalse(autoEmpty.isVia());
        assertTrue(via.isVia());
        assertEquals(List.of(new Point(250, 60)), via.viaPoints());
        assertEquals(auto, autoEmpty, "routing は viaPoints() の空だけで区別する");
    }

    @Test
    void viaPointsは不変コピーで後からの変更は結果に影響しない() {
        List<Point> mutable = new ArrayList<>();
        mutable.add(new Point(250, 60));
        RouteRequest via = new RouteRequest(new EdgeId("V2"), A_EAST, B_WEST, mutable);

        mutable.add(new Point(150, 60));
        mutable.clear();

        assertEquals(List.of(new Point(250, 60)), via.viaPoints(), "入力リストを後から変更しても影響しない");
        assertThrows(UnsupportedOperationException.class, () -> via.viaPoints().add(new Point(1, 1)), "不変");
    }

    @Test
    void viaPointsのnullとnull要素は拒否する() {
        EdgeId id = new EdgeId("V2");
        assertThrows(NullPointerException.class, () -> new RouteRequest(id, A_EAST, B_WEST, null));
        assertThrows(NullPointerException.class,
                () -> new RouteRequest(id, A_EAST, B_WEST, java.util.Arrays.asList(new Point(250, 60), null)));
    }

    @Test
    void 必須点の順序は保ち同じ点もそのまま保持する() {
        // 連続同一点や始点との一致は例外にせず、配線の時点でその辺だけの Failed にする (ADR-0012 決定3・4)
        RouteRequest via = new RouteRequest(new EdgeId("V2"), A_EAST, B_WEST,
                List.of(new Point(250, 60), new Point(250, 60), new Point(100, 110)));

        assertEquals(3, via.viaPoints().size(), "黙って除去しない");
    }

    @Test
    void RoutingRequestはAUTOとVIAを混在させて受理し辺IDの重複だけを拒否する() {
        RouteRequest v2 = new RouteRequest(new EdgeId("V2"), A_EAST, B_WEST, List.of(new Point(250, 60)));
        RouteRequest f1 = new RouteRequest(new EdgeId("F1"), A_EAST, B_WEST);
        RouteRequest v3 = new RouteRequest(new EdgeId("V3"), A_EAST, B_WEST, List.of(new Point(250, 140)));
        RoutingRequest request = new RoutingRequest(RoutingFixtures.annotationCase().nodes(), List.of(v2, f1, v3), List.of());

        assertEquals(List.of(v2, f1, v3), request.edges(), "AUTO と VIA を同じ edges に入れられる。順序は入力どおり");

        RouteRequest duplicate = new RouteRequest(new EdgeId("V2"), A_EAST, B_WEST, List.of(new Point(150, 60)));
        assertThrows(IllegalArgumentException.class,
                () -> new RoutingRequest(RoutingFixtures.annotationCase().nodes(), List.of(v2, duplicate), List.of()),
                "VIA と AUTO が同じ edges に入るので、辺 ID の重複検査は従来どおり (ADR-0011 決定1・3)");
    }

    // ---- Routed の warnings と RouteWarning (ADR-0012 決定14) ----

    @Test
    void Routedは警告を持ち2引数は空になる() {
        Polyline route = Polyline.of(new Point(100, 110), new Point(400, 110));
        RouteWarning warning = new RouteWarning(new EdgeId("V2"), RouteWarningKind.REVISIT, "辺「V2」が Point[x=250.0, y=60.0] を再訪する (必須点 0)");

        RouteResult.Routed plain = new RouteResult.Routed(new EdgeId("F1"), route);
        RouteResult.Routed withWarnings = new RouteResult.Routed(new EdgeId("V2"), route, List.of(warning));

        assertEquals(List.of(), plain.warnings(), "2 引数は warnings = List.of()");
        assertEquals(List.of(warning), withWarnings.warnings());
        assertEquals(List.of(RouteWarningKind.POINT_CONTACT, RouteWarningKind.SELF_CROSSING, RouteWarningKind.REVISIT),
                List.of(RouteWarningKind.values()));
    }

    @Test
    void warningsは不変コピーでnullとnull要素を拒否する() {
        Polyline route = Polyline.of(new Point(100, 110), new Point(400, 110));
        EdgeId id = new EdgeId("V2");
        assertThrows(NullPointerException.class, () -> new RouteResult.Routed(id, route, null));
        assertThrows(NullPointerException.class, () -> new RouteResult.Routed(id, route, java.util.Arrays.asList((RouteWarning) null)));

        List<RouteWarning> mutable = new ArrayList<>();
        RouteWarning warning = new RouteWarning(id, RouteWarningKind.REVISIT, "理由");
        mutable.add(warning);
        RouteResult.Routed routed = new RouteResult.Routed(id, route, mutable);
        mutable.clear();
        assertEquals(List.of(warning), routed.warnings());
        assertThrows(UnsupportedOperationException.class, () -> routed.warnings().clear());
    }

    @Test
    void RouteWarningは空白の理由を拒否する() {
        EdgeId id = new EdgeId("V2");
        assertThrows(IllegalArgumentException.class, () -> new RouteWarning(id, RouteWarningKind.REVISIT, " "));
        assertThrows(NullPointerException.class, () -> new RouteWarning(id, null, "理由"));
        assertThrows(NullPointerException.class, () -> new RouteWarning(null, RouteWarningKind.REVISIT, "理由"));
        RouteWarning warning = new RouteWarning(id, RouteWarningKind.POINT_CONTACT, "理由");
        assertEquals(id, warning.edgeId());
        assertEquals(RouteWarningKind.POINT_CONTACT, warning.kind());
        assertEquals("理由", warning.reason());
        assertNotEquals(new RouteWarning(id, RouteWarningKind.SELF_CROSSING, "理由"), warning, "種別は機械可読");
    }

    @Test
    void 警告つきのRoutedもCompletedに入り入力順で1辺1結果を返す() {
        RouteResult.Routed v2 = new RouteResult.Routed(new EdgeId("V2"), Polyline.of(new Point(100, 110), new Point(400, 110)),
                List.of(new RouteWarning(new EdgeId("V2"), RouteWarningKind.SELF_CROSSING, "交差")));
        RouteResult.Failed v3 = new RouteResult.Failed(new EdgeId("V3"), RouteFailureKind.UNSATISFIABLE_CONSTRAINT, "必須点 0 が図形 L の禁止領域の内部にある");
        RoutingResult.Completed completed = new RoutingResult.Completed(List.of(v2, v3));

        assertEquals(List.of(v2, v3), completed.results());
        assertEquals(v2, completed.find(new EdgeId("V2")).orElseThrow());
        assertTrue(completed.find(new EdgeId("F9")).isEmpty());
    }
}
