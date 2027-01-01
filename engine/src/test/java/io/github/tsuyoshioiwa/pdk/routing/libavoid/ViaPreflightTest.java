package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.RouteConstraints;
import io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 必須点の起動前検査 (ADR-0012 決定4・5・11)。受入試験 P03 (空列・連続重複・端点一致・再訪・注釈・余白内部と境界) と
 * P04 (6 桁境界・負座標) のうち、プロセスを起動しないで決まる部分。
 */
class ViaPreflightTest {

    private static final double OFFSET = LibavoidEdgeRouter.COORDINATE_OFFSET;
    private static final Node A = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 0, true);
    private static final Node B = new Node(new NodeId("B"), new Rect(400, 80, 100, 60), 0, true);
    private static final Node A4 = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 4, true);
    /** 端点にならない注釈 (true)。本体 [190, 94, 120, 32]、余白 4。禁止領域 [186, 90, 128, 40]。 */
    private static final Node ANNOTATION = new Node(new NodeId("NOTE-001003"), new Rect(190, 94, 120, 32), 4, true);
    private static final Endpoint A_EAST = new Endpoint(new NodeId("A"), new Point(100, 110), Side.EAST);
    private static final Endpoint B_WEST = new Endpoint(new NodeId("B"), new Point(400, 110), Side.WEST);

    private static Optional<ViaPreflight.Rejection> check(List<Node> shapes, Point... vias) {
        RouteRequest edge = new RouteRequest(new EdgeId("V"), A_EAST, B_WEST, List.of(vias));
        RoutingRequest request = new RoutingRequest(shapes, List.of(), List.of());
        return ViaPreflight.check(edge, request.nodesById(), RouteConstraints.forbiddenAreas(request.nodes()), OFFSET);
    }

    private static String reason(Optional<ViaPreflight.Rejection> rejection) {
        assertTrue(rejection.isPresent(), "拒否されるはず");
        assertEquals(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, rejection.get().kind());
        return rejection.get().reason();
    }

    // ---- 決定5 (a) 前の点 (始点を含む) と同じ地点 ----

    @Test
    void 連続同一点は起動前に拒否する() {
        assertEquals("必須点 1 Point[x=250.0, y=110.0] が必須点 0 と同じ地点にある",
                reason(check(List.of(A, B), new Point(250, 110), new Point(250, 110))));
    }

    @Test
    void 始点と同じ地点の必須点は起動前に拒否する() {
        assertEquals("必須点 0 Point[x=100.0, y=110.0] が始点と同じ地点にある",
                reason(check(List.of(A, B), new Point(100, 110), new Point(250, 60))));
    }

    @Test
    void 符号付きゼロは同じ地点として扱う() {
        // -0.0 と +0.0 は同じ (09b-2)。始点 (−50, +0.0) と必須点 (−50, −0.0) は同じ地点
        Node z = new Node(new NodeId("Z"), new Rect(-50, -10, 100, 20), 0, true);
        Endpoint zWest = new Endpoint(new NodeId("Z"), new Point(-50, 0.0), Side.WEST);
        Endpoint bEast = new Endpoint(new NodeId("B"), new Point(500, 110), Side.EAST);
        RouteRequest via = new RouteRequest(new EdgeId("V"), zWest, bEast, List.of(new Point(-50, -0.0), new Point(250, 60)));
        RoutingRequest request = new RoutingRequest(List.of(z, B), List.of(), List.of());

        Optional<ViaPreflight.Rejection> rejection = ViaPreflight.check(via, request.nodesById(),
                RouteConstraints.forbiddenAreas(request.nodes()), OFFSET);

        assertEquals("必須点 0 Point[x=-50.0, y=-0.0] が始点と同じ地点にある", reason(rejection));
        assertTrue(ViaPreflight.sameLocation(new Point(0.0, 5), new Point(-0.0, 5)));
        assertFalse(ViaPreflight.sameLocation(new Point(0.0, 5), new Point(1e-300, 5)), "正の微小な移動は 0 とみなさない");
    }

    // ---- 決定5 (b) 始点・終点と同じ地点 (位置によらない) ----

    @Test
    void 終点と同じ地点の必須点は起動前に拒否する() {
        assertEquals("必須点 0 Point[x=400.0, y=110.0] が終点と同じ地点にある",
                reason(check(List.of(A, B), new Point(400, 110))));
        assertEquals("必須点 1 Point[x=400.0, y=110.0] が終点と同じ地点にある",
                reason(check(List.of(A, B), new Point(250, 60), new Point(400, 110))));
    }

    @Test
    void 途中で始点や終点を通る点列は起動前に拒否する() {
        // S → A → S → T
        assertEquals("必須点 1 Point[x=100.0, y=110.0] が始点と同じ地点にある",
                reason(check(List.of(A, B), new Point(250, 60), new Point(100, 110))));
        // S → T → A → T
        assertEquals("必須点 0 Point[x=400.0, y=110.0] が終点と同じ地点にある",
                reason(check(List.of(A, B), new Point(400, 110), new Point(250, 110))));
    }

    @Test
    void 非連続の再訪は起動前には拒否しない() {
        // S → A → B → A → T。通るが重複を伴い得る。再検証と自己重複で判定する
        assertTrue(check(List.of(A, B), new Point(200, 110), new Point(250, 60), new Point(200, 110)).isEmpty());
    }

    // ---- 決定5 (c) 接続元・接続先のノードの本体の内部 ----

    @Test
    void 接続元と接続先の本体の内部の必須点は起動前に拒否する() {
        assertEquals("必須点 0 Point[x=50.0, y=110.0] がノード A の本体 Rect[x=0.0, y=80.0, width=100.0, height=60.0] の内部にある",
                reason(check(List.of(A, B), new Point(50, 110))));
        assertEquals("必須点 0 Point[x=450.0, y=110.0] がノード B の本体 Rect[x=400.0, y=80.0, width=100.0, height=60.0] の内部にある",
                reason(check(List.of(A, B), new Point(450, 110))));
    }

    @Test
    void 接続元と接続先の余白の帯の中の点は起動前には判定しない() {
        // (102,110) は直進して抜けられるので通れる (V07)。(102,112) は帯の中で折れが必要で再検証で [A] になる。
        // どちらも起動前には拒否せず、連結後の出口規則に任せる
        assertTrue(check(List.of(A4, B), new Point(102, 110)).isEmpty());
        assertTrue(check(List.of(A4, B), new Point(102, 112)).isEmpty());
    }

    // ---- 決定5 (d) 第三者の図形の禁止領域の内部 ----

    @Test
    void 第三者の禁止領域の内部の必須点は起動前に拒否する() {
        // 注釈の本体内部 (250,110) と余白の帯 (250,92)。禁止領域 [186, 90, 128, 40]
        assertEquals("必須点 0 Point[x=250.0, y=110.0] が図形 NOTE-001003 の禁止領域 Rect[x=186.0, y=90.0, width=128.0, height=40.0] の内部にある",
                reason(check(List.of(A, B, ANNOTATION), new Point(250, 110))));
        assertTrue(reason(check(List.of(A, B, ANNOTATION), new Point(250, 92))).startsWith(
                "必須点 0 Point[x=250.0, y=92.0] が図形 NOTE-001003 の禁止領域 Rect[x=186.0, y=90.0, width=128.0, height=40.0] の内部にある"));
    }

    @Test
    void 禁止領域の境界上の必須点は起動前に拒否しない() {
        assertTrue(check(List.of(A, B, ANNOTATION), new Point(250, 90)).isEmpty(), "境界 (y = 90)");
        assertTrue(check(List.of(A, B, ANNOTATION), new Point(250, 89.5)).isEmpty(), "余白の外側");
        assertTrue(check(List.of(A, B, ANNOTATION), new Point(186, 110)).isEmpty(), "境界 (x = 186)");
        assertTrue(check(List.of(A, B, ANNOTATION), new Point(314, 130)).isEmpty(), "角");
    }

    @Test
    void 第三者のノードの禁止領域の内部も拒否する() {
        Node c = new Node(new NodeId("C"), new Rect(240, 50, 20, 20), 4, true);
        assertTrue(reason(check(List.of(A, B, c), new Point(250, 60))).startsWith(
                "必須点 0 Point[x=250.0, y=60.0] が図形 C の禁止領域 Rect[x=236.0, y=46.0, width=28.0, height=28.0] の内部にある"));
    }

    // ---- 通過可否 (ADR-0020 決定3)。(d) の第三者の禁止領域は true のノードだけ。(c) の接続元・接続先の本体は通過可否を問わない ----

    /** 注釈と同じ矩形。{@code obstacle} だけが違う。 */
    private static Node annotation(boolean obstacle) {
        return new Node(new NodeId("NOTE-001003"), new Rect(190, 94, 120, 32), 4, obstacle);
    }

    @Test
    void 同じ矩形をtrueからfalseに切り替えると第三者の禁止領域の内部の必須点は拒否されなくなる() {
        // 本体内部 (250,110) と余白の帯 (250,92)。true なら (d) で拒否、false なら同じ点が拒否されない
        assertTrue(check(List.of(A, B, annotation(true)), new Point(250, 110)).isPresent());
        assertTrue(check(List.of(A, B, annotation(true)), new Point(250, 92)).isPresent());
        assertTrue(check(List.of(A, B, annotation(false)), new Point(250, 110)).isEmpty(), "false の本体の内部は通れる");
        assertTrue(check(List.of(A, B, annotation(false)), new Point(250, 92)).isEmpty(), "false の余白は適用しない");
        // false に大きな余白 (50) を与えても同じ
        assertTrue(check(List.of(A, B, new Node(new NodeId("NOTE-001003"), new Rect(190, 94, 120, 32), 50, false)),
                new Point(250, 110)).isEmpty());
    }

    @Test
    void 接続元や接続先がfalseでもその本体の内部の必須点は拒否する() {
        // (c) は通過可否にかかわらず検査する。Pool (false) の外周に接続点を置き、本体の内部の必須点を拒否する
        Node pool = new Node(new NodeId("POOL-001001"), new Rect(600, 0, 200, 100), 0, false);
        Endpoint poolWest = new Endpoint(new NodeId("POOL-001001"), new Point(600, 50), Side.WEST);
        RoutingRequest request = new RoutingRequest(List.of(pool, B), List.of(), List.of());
        RouteRequest edge = new RouteRequest(new EdgeId("V"), poolWest, B_WEST, List.of(new Point(650, 50)));

        Optional<ViaPreflight.Rejection> rejection = ViaPreflight.check(edge, request.nodesById(),
                RouteConstraints.forbiddenAreas(request.nodes()), OFFSET);

        assertEquals("必須点 0 Point[x=650.0, y=50.0] がノード POOL-001001 の本体 Rect[x=600.0, y=0.0, width=200.0, height=100.0] の内部にある",
                reason(rejection));
        // 接続元が false で接続先が true の組み合わせ。必須点 1 が接続先 B の本体の内部
        RouteRequest toInsideB = new RouteRequest(new EdgeId("V"), poolWest, B_WEST, List.of(new Point(550, 60), new Point(450, 110)));
        assertEquals("必須点 1 Point[x=450.0, y=110.0] がノード B の本体 Rect[x=400.0, y=80.0, width=100.0, height=60.0] の内部にある",
                reason(ViaPreflight.check(toInsideB, request.nodesById(), RouteConstraints.forbiddenAreas(request.nodes()), OFFSET)));
    }

    @Test
    void falseの接続ノードでは必須点があっても起動前には拒否しない() {
        // A を false にする。(50,110) は A の本体の内部だが false でも (c) で拒否する。余白の帯 (102,110) はもともと判定しない
        Node aPassable = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 4, false);
        assertEquals("必須点 0 Point[x=50.0, y=110.0] がノード A の本体 Rect[x=0.0, y=80.0, width=100.0, height=60.0] の内部にある",
                reason(check(List.of(aPassable, B), new Point(50, 110))));
        assertTrue(check(List.of(aPassable, B), new Point(102, 110)).isEmpty());
        // 第三者の A (false) の帯の中の点も、A が辺の端点でなければ (d) では拒否しない (D → E の辺で確認)
        Node d = new Node(new NodeId("D"), new Rect(82, 0, 40, 40), 0, true);
        Node e = new Node(new NodeId("E"), new Rect(82, 180, 40, 40), 0, true);
        RouteRequest de = new RouteRequest(new EdgeId("V"), new Endpoint(new NodeId("D"), new Point(102, 40), Side.SOUTH),
                new Endpoint(new NodeId("E"), new Point(102, 180), Side.NORTH), List.of(new Point(102, 110)));
        RoutingRequest thirdParty = new RoutingRequest(List.of(aPassable, d, e), List.of(), List.of());
        assertTrue(ViaPreflight.check(de, thirdParty.nodesById(), RouteConstraints.forbiddenAreas(thirdParty.nodes()), OFFSET).isEmpty(),
                "false の A の帯の中でも拒否しない");
        Node aBlocking = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 4, true);
        RoutingRequest blocking = new RoutingRequest(List.of(aBlocking, d, e), List.of(), List.of());
        assertTrue(ViaPreflight.check(de, blocking.nodesById(), RouteConstraints.forbiddenAreas(blocking.nodes()), OFFSET).isPresent(),
                "true なら同じ点が A の帯の中なので拒否する");
    }

    // ---- 理由は必須点番号の昇順で最初の 1 つ ----

    @Test
    void 理由は必須点番号の昇順で最初に見つかったもの1つ() {
        assertEquals("必須点 0 Point[x=250.0, y=110.0] が図形 NOTE-001003 の禁止領域 Rect[x=186.0, y=90.0, width=128.0, height=40.0] の内部にある",
                reason(check(List.of(A, B, ANNOTATION), new Point(250, 110), new Point(50, 110))),
                "点 0 (第三者の内部) が点 1 (自ノードの内部) より先");
        assertEquals("必須点 1 Point[x=50.0, y=110.0] がノード A の本体 Rect[x=0.0, y=80.0, width=100.0, height=60.0] の内部にある",
                reason(check(List.of(A, B, ANNOTATION), new Point(250, 60), new Point(50, 110), new Point(250, 110))),
                "入力不成立は座標より先");
    }

    // ---- 決定11 座標の表現可能性 ----

    private static final Node T = new Node(new NodeId("T"), new Rect(0, 0, 100, 100), 0, true);
    private static final Node U = new Node(new NodeId("U"), new Rect(0, 200_000, 100, 100), 0, true);

    /** 水平に通過する点 (W>E、A → B) で X 座標を検査する。 */
    private static boolean horizontalKept(double x) {
        return check(List.of(A, B), new Point(x, 60)).isEmpty();
    }

    /** 垂直に通過する点 (N>S、T → U) で Y 座標を検査する。 */
    private static boolean verticalKept(double y) {
        Endpoint tSouth = new Endpoint(new NodeId("T"), new Point(50, 100), Side.SOUTH);
        Endpoint uNorth = new Endpoint(new NodeId("U"), new Point(50, 200_000), Side.NORTH);
        RouteRequest edge = new RouteRequest(new EdgeId("V"), tSouth, uNorth, List.of(new Point(50, y)));
        RoutingRequest request = new RoutingRequest(List.of(T, U), List.of(), List.of());
        return ViaPreflight.check(edge, request.nodesById(), RouteConstraints.forbiddenAreas(request.nodes()), OFFSET).isEmpty();
    }

    @Test
    void 有効6桁で保てる座標は受理し保てない座標は起動前に拒否する_水平線() {
        // 保てる刻みは原座標 −900 〜 0 で 0.001、0 〜 9000 で 0.01 (0.125 は除く)、9000 〜 99000 で 0.1、99000 〜 999000 で 1
        assertTrue(horizontalKept(250.25));
        assertFalse(horizontalKept(250.125));
        assertTrue(horizontalKept(0.01));
        assertFalse(horizontalKept(0.001));
        assertTrue(horizontalKept(9000.1));
        assertFalse(horizontalKept(9000.01));
        assertTrue(horizontalKept(99001));
        assertTrue(horizontalKept(99002));
        assertTrue(horizontalKept(99003));
        assertFalse(horizontalKept(99000.5), "偶数へ丸まり 100000");
        assertFalse(horizontalKept(20000.35));
        assertFalse(horizontalKept(20000.15));
        assertTrue(horizontalKept(-99.875));
        assertFalse(horizontalKept(-99.8765433));
        assertTrue(horizontalKept(-1100.125));
        assertFalse(horizontalKept(-2000.125));
        assertTrue(horizontalKept(-899.875));
        assertTrue(horizontalKept(8999.99));
        assertFalse(horizontalKept(9000.01));
        assertFalse(horizontalKept(999.999));
        assertFalse(horizontalKept(1000.001));
    }

    @Test
    void 有効6桁で保てる座標は受理し保てない座標は起動前に拒否する_垂直線() {
        // 判定は方向候補によらない (仮想要素の半寸法 ±0.5 を経由するピンの座標も同じ)。垂直線 (1×0) で Y 座標を検査する
        assertTrue(verticalKept(250.25));
        assertFalse(verticalKept(250.125));
        assertTrue(verticalKept(99001));
        assertTrue(verticalKept(99003));
        assertFalse(verticalKept(99000.5));
        assertFalse(verticalKept(20000.35));
        assertFalse(verticalKept(20000.15));
        assertFalse(verticalKept(9000.01));
        assertFalse(verticalKept(999.999));
        assertFalse(verticalKept(1000.001));
    }

    @Test
    void 負座標は移動後の絶対値で決まる() {
        // −1100.125 → −100.125 は保たれ、−2000.125 → −1000.125 は失われる (Q5)
        Node left = new Node(new NodeId("L"), new Rect(-5000, 0, 100, 100), 0, true);
        Node right = new Node(new NodeId("R"), new Rect(5000, 0, 100, 100), 0, true);
        Endpoint lEast = new Endpoint(new NodeId("L"), new Point(-4900, 50), Side.EAST);
        Endpoint rWest = new Endpoint(new NodeId("R"), new Point(5000, 50), Side.WEST);
        for (double[] probe : new double[][] {{-1100.125, 50, 1}, {-2000.125, 50, 0}, {-899.875, 50, 1}, {-99.8765433, 50, 0}}) {
            RouteRequest edge = new RouteRequest(new EdgeId("V"), lEast, rWest, List.of(new Point(probe[0], probe[1])));
            RoutingRequest request = new RoutingRequest(List.of(left, right), List.of(), List.of());
            Optional<ViaPreflight.Rejection> rejection = ViaPreflight.check(edge, request.nodesById(),
                    RouteConstraints.forbiddenAreas(request.nodes()), OFFSET);
            assertEquals(probe[2] == 1, rejection.isEmpty(), "x = " + probe[0] + ": " + rejection.map(ViaPreflight.Rejection::reason).orElse(""));
        }
    }

    @Test
    void 座標の拒否の理由には読み取り後の値とずれを添える() {
        String reason = reason(check(List.of(A, B), new Point(250.25, 60.125)));
        assertTrue(reason.startsWith("必須点 0 の座標 (250.25, 60.125) は配線エンジンの出力精度 (有効 6 桁) で保持できない (y: 1060.125 → 1060.12、読み取り後 60.11999999999989、ずれ "),
                reason);
        String xReason = reason(check(List.of(A, B), new Point(250.125, 60)));
        assertTrue(xReason.startsWith("必須点 0 の座標 (250.125, 60.0) は配線エンジンの出力精度 (有効 6 桁) で保持できない (x: 1250.125 → 1250.12、読み取り後 "),
                xReason);
    }

    @Test
    void 本番の判定は試作の机上の模擬と同じ式に従う() {
        // CoordinatePrecisionTest.roundTrip (試作で実測と突き合わせた式) と本番の往復が同じ値を返すこと
        for (double[] pair : new double[][] {{250.25, OFFSET}, {60.125, OFFSET}, {99001, OFFSET}, {99000.5, OFFSET}, {100.1, OFFSET}}) {
            CoordinatePrecisionTest.RoundTrip expected = CoordinatePrecisionTest.roundTrip(pair[0], pair[1]);
            CoordinatePrecision.RoundTrip actual = CoordinatePrecision.roundTrip(pair[0], pair[1]);
            assertEquals(expected.restored(), actual.restored(), 0, "x = " + pair[0]);
            assertEquals(expected.text(), actual.text());
            assertEquals(expected.kept(), actual.kept());
            assertEquals(expected.kept(), CoordinatePrecision.representable(pair[0], pair[1]));
        }
    }
}
