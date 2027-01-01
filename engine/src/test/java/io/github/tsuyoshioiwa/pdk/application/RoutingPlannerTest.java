package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.application.RoutingPlan.FixedGroup;
import io.github.tsuyoshioiwa.pdk.application.RoutingPlan.RoutingGroup;
import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.layout.ConnectionPoint;
import io.github.tsuyoshioiwa.pdk.layout.LabelLine;
import io.github.tsuyoshioiwa.pdk.layout.LayoutDiagnostic;
import io.github.tsuyoshioiwa.pdk.layout.LayoutDiagnosticCode;
import io.github.tsuyoshioiwa.pdk.layout.LayoutResult;
import io.github.tsuyoshioiwa.pdk.layout.PlacedContainer;
import io.github.tsuyoshioiwa.pdk.layout.PlacedEdge;
import io.github.tsuyoshioiwa.pdk.layout.PlacedLabel;
import io.github.tsuyoshioiwa.pdk.layout.PlacedShape;
import io.github.tsuyoshioiwa.pdk.layout.RoutingMode;
import io.github.tsuyoshioiwa.pdk.layout.ShapeKind;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 辺ごとの障害物判定と配線グループの組立をプロセスなしで試験する (ADR-0018 決定1・2、ADR-0020 決定1〜3、
 * ADR-0021 決定1、ADR-0023 決定2)。共通例 P1 は docs/plans/14-15-implementation-plan.md、
 * 期待値 (要求ごとの Node の表) は docs/plans/14a-contracts-result.md §4。
 */
class RoutingPlannerTest {

    // ---------------------------------------------------------------- 共通例 P1 のテストデータ

    /** Pool P (コンテナ)。z = −100。 */
    private static final String P = "P";
    /** 注釈 N。z = −15。辺の端点にならない。 */
    private static final String N = "N";
    /** Task T。z = 0。 */
    private static final String T = "T";
    /** Task U。z = 0。 */
    private static final String U = "U";

    private static final Rect P_BODY = new Rect(200, 100, 400, 300);
    private static final Rect N_BODY = new Rect(650, 100, 60, 20);
    private static final Rect T_BODY = new Rect(0, 200, 100, 60);
    private static final Rect U_BODY = new Rect(700, 200, 100, 60);

    private static final String FLOW_001 = "flow-001";
    private static final String FLOW_002 = "flow-002";
    private static final String FLOW_003 = "flow-003";
    private static final String FLOW_004 = "flow-004";

    private static final ConnectionPoint T_SOUTH = ConnectionPoint.at(T_BODY, Side.SOUTH);
    private static final ConnectionPoint T_EAST = ConnectionPoint.at(T_BODY, Side.EAST);
    private static final ConnectionPoint P_WEST = ConnectionPoint.at(P_BODY, Side.WEST);
    private static final ConnectionPoint U_WEST = ConnectionPoint.at(U_BODY, Side.WEST);
    /** P の内部にある必須点。 */
    private static final Point VIA_IN_POOL = new Point(400, 230);

    private static final Set<String> TU = Set.of("T", "U");
    private static final Set<String> NTU = Set.of("N", "T", "U");
    private static final List<String> P1_NODE_ORDER = List.of("N", "P", "T", "U");

    private static PlacedContainer pool() {
        return new PlacedContainer(P, null, P_BODY);
    }

    private static PlacedShape rectangle(String id, Rect body) {
        return new PlacedShape(id, null, body, ShapeKind.RECTANGLE);
    }

    private static PlacedEdge flow001() {
        return new PlacedEdge(FLOW_001, T, P, T_SOUTH, P_WEST, RoutingMode.AUTO, List.of());
    }

    private static PlacedEdge flow002() {
        return new PlacedEdge(FLOW_002, T, U, T_EAST, U_WEST, RoutingMode.FIXED, List.of(new Point(400, 180)));
    }

    private static PlacedEdge flow003() {
        return new PlacedEdge(FLOW_003, T, U, T_EAST, U_WEST, RoutingMode.AUTO, List.of());
    }

    private static PlacedEdge flow004() {
        return new PlacedEdge(FLOW_004, T, U, T_EAST, U_WEST, RoutingMode.VIA, List.of(VIA_IN_POOL));
    }

    private static List<PlacedContainer> p1Containers() {
        return new ArrayList<>(List.of(pool()));
    }

    private static List<PlacedShape> p1Shapes() {
        return new ArrayList<>(List.of(rectangle(N, N_BODY), rectangle(T, T_BODY), rectangle(U, U_BODY)));
    }

    private static List<PlacedEdge> p1Edges() {
        return new ArrayList<>(List.of(flow001(), flow002(), flow003(), flow004()));
    }

    /** P1 の z。数値は実装計画のとおり。 */
    private static Map<String, Integer> p1ShapeZ() {
        Map<String, Integer> z = new LinkedHashMap<>();
        z.put(P, -100);
        z.put(N, -15);
        z.put(T, 0);
        z.put(U, 0);
        return z;
    }

    private static Map<String, Integer> p1EdgeZ() {
        Map<String, Integer> z = new LinkedHashMap<>();
        z.put(FLOW_001, -10);
        z.put(FLOW_002, -20);
        z.put(FLOW_003, -20);
        z.put(FLOW_004, -15);
        return z;
    }

    /** 余白は試験データで明示する (型の既定値は未決。ここでは 4 を仮置き)。 */
    private static Map<String, Double> margins(double value) {
        Map<String, Double> margins = new LinkedHashMap<>();
        for (String id : List.of(P, N, T, U)) {
            margins.put(id, value);
        }
        return margins;
    }

    private static RoutingPlan plan(List<PlacedContainer> containers, List<PlacedShape> shapes, List<PlacedEdge> edges,
                                    Map<String, Integer> shapeZ, Map<String, Double> shapeMargin, Map<String, Integer> edgeZ) {
        return RoutingPlanner.plan(
                new RoutingPlanInput(new LayoutResult(containers, shapes, edges, List.of()), shapeZ, shapeMargin, edgeZ));
    }

    private static RoutingPlan p1() {
        return plan(p1Containers(), p1Shapes(), p1Edges(), p1ShapeZ(), margins(4), p1EdgeZ());
    }

    /** P1 の図形のまま辺だけを替える。 */
    private static RoutingPlan p1WithEdges(List<PlacedEdge> edges, Map<String, Integer> edgeZ) {
        return plan(p1Containers(), p1Shapes(), edges, p1ShapeZ(), margins(4), edgeZ);
    }

    // ---------------------------------------------------------------- 受入 1. 共通例 P1

    @Test
    void 共通例P1_探索グループはflow_001とflow_004_次にflow_003の2つで_各Nodeの真偽は手計算どおり() {
        RoutingPlan plan = p1();

        assertEquals(2, plan.groups().size(), "FIXED は探索に入れない。{T, U} と {N, T, U} の 2 グループ");
        RoutingGroup first = plan.groups().get(0);
        RoutingGroup second = plan.groups().get(1);

        // 1組目: flow-001 (AUTO、z = −10) と flow-004 (VIA、z = −15)。z は違うが集合は同じ
        assertEquals(List.of(new EdgeId(FLOW_001), new EdgeId(FLOW_004)), first.edgeIds());
        assertEquals(TU, first.obstacleIds());
        assertEquals(List.of("T", "U"), first.obstacleIds().stream().toList(), "集合の列挙順も辞書順");
        // 2組目: flow-003 (AUTO、z = −20)
        assertEquals(List.of(new EdgeId(FLOW_003)), second.edgeIds());
        assertEquals(NTU, second.obstacleIds());

        // 14a の結果書 §4.2 の表。Node は配置結果の全出現を ID 順に並べ、obstacle だけがグループごとに違う
        assertEquals(P1_NODE_ORDER, first.nodes().stream().map(node -> node.id().value()).toList());
        assertEquals(P1_NODE_ORDER, second.nodes().stream().map(node -> node.id().value()).toList());
        Map<String, Node> firstNodes = nodesById(first.nodes());
        Map<String, Node> secondNodes = nodesById(second.nodes());
        assertEquals(new Node(new NodeId(P), P_BODY, 4, false), firstNodes.get(P), "1組目 P: −100 > −10、−100 > −15 はともに偽 (flow-001 の接続先)");
        assertEquals(new Node(new NodeId(N), N_BODY, 4, false), firstNodes.get(N), "1組目 N: −15 > −10、−15 > −15 はともに偽 (flow-004 と同じ z でも通過できる)");
        assertEquals(new Node(new NodeId(T), T_BODY, 4, true), firstNodes.get(T), "1組目 T: 0 > −10、0 > −15");
        assertEquals(new Node(new NodeId(U), U_BODY, 4, true), firstNodes.get(U), "1組目 U: 0 > −10、0 > −15");
        assertEquals(new Node(new NodeId(P), P_BODY, 4, false), secondNodes.get(P), "2組目 P: −100 > −20 は偽");
        assertEquals(new Node(new NodeId(N), N_BODY, 4, true), secondNodes.get(N), "2組目 N: −15 > −20 は真");
        assertEquals(new Node(new NodeId(T), T_BODY, 4, true), secondNodes.get(T), "2組目 T: 0 > −20");
        assertEquals(new Node(new NodeId(U), U_BODY, 4, true), secondNodes.get(U), "2組目 U: 0 > −20");
    }

    @Test
    void 共通例P1_辺ごとの障害物集合はFIXEDを含む全辺について手計算どおり() {
        Map<EdgeId, Set<String>> expected = new LinkedHashMap<>();
        expected.put(new EdgeId(FLOW_001), TU);
        expected.put(new EdgeId(FLOW_002), NTU);
        expected.put(new EdgeId(FLOW_003), NTU);
        expected.put(new EdgeId(FLOW_004), TU);

        assertEquals(expected, p1().edgeObstacles());
        assertEquals(List.of(FLOW_001, FLOW_002, FLOW_003, FLOW_004),
                p1().edgeObstacles().keySet().stream().map(EdgeId::value).toList(), "辺 ID の辞書順に列挙される");
    }

    @Test
    void FIXEDは探索に入れず_固定グループとして集合とNodeを返す_要求のfixedRoutesは空() {
        RoutingPlan plan = p1();

        assertEquals(1, plan.fixedGroups().size());
        FixedGroup fixed = plan.fixedGroups().get(0);
        assertEquals(List.of(new EdgeId(FLOW_002)), fixed.edgeIds());
        assertEquals(List.of(flow002()), fixed.edges(), "配置結果の PlacedEdge を辺 ID 順で持つ");
        assertEquals(NTU, fixed.obstacleIds());
        assertEquals(List.of("N", "T", "U"), fixed.obstacleIds().stream().toList(), "集合の列挙順も辞書順");
        Map<String, Node> nodes = nodesById(fixed.nodes());
        assertEquals(new Node(new NodeId(P), P_BODY, 4, false), nodes.get(P));
        assertEquals(new Node(new NodeId(N), N_BODY, 4, true), nodes.get(N), "検査にも同じ選別規則 (−15 > −20)");
        assertEquals(new Node(new NodeId(T), T_BODY, 4, true), nodes.get(T));
        assertEquals(new Node(new NodeId(U), U_BODY, 4, true), nodes.get(U));

        // 探索辺にも障害物にも入れない (ADR-0020 決定2)
        for (RoutingGroup group : plan.groups()) {
            assertEquals(List.of(), group.request().fixedRoutes());
            assertTrue(group.request().edges().stream().noneMatch(e -> e.edgeId().value().equals(FLOW_002)));
            assertTrue(group.nodes().stream().noneMatch(node -> node.id().value().equals(FLOW_002)), "FIXED の辺は Node にならない");
        }
    }

    // ---------------------------------------------------------------- 受入 2. 集合によるグループ化

    @Test
    void 異なるzで同じ障害物集合の辺は1つのグループにまとめる_判定はzの値ではなく集合でする() {
        // flow-004 の z を動かす。{T, U} になる限り flow-001 (z = −10) とまとまる
        for (int z : new int[]{-5, -14}) {
            RoutingPlan plan = p1WithEdges(p1Edges(), withZ(p1EdgeZ(), FLOW_004, z));
            assertEquals(2, plan.groups().size(), "flow-004 の z = " + z);
            assertEquals(List.of(new EdgeId(FLOW_001), new EdgeId(FLOW_004)), plan.groups().get(0).edgeIds());
            assertEquals(TU, plan.groups().get(0).obstacleIds());
        }
        // N (−15) より小さくなると N が障害物になり、flow-003 (z = −20) と同じ集合になる
        RoutingPlan plan = p1WithEdges(p1Edges(), withZ(p1EdgeZ(), FLOW_004, -16));
        assertEquals(2, plan.groups().size());
        assertEquals(List.of(new EdgeId(FLOW_001)), plan.groups().get(0).edgeIds());
        assertEquals(List.of(new EdgeId(FLOW_003), new EdgeId(FLOW_004)), plan.groups().get(1).edgeIds(), "VIA と AUTO は方式で分けない");
        assertEquals(NTU, plan.groups().get(1).obstacleIds());
    }

    @Test
    void 異なる端点で同じ障害物集合の辺は1つのグループにまとめる() {
        Rect a = new Rect(0, 0, 100, 60);
        Rect b = new Rect(300, 0, 100, 60);
        Rect c = new Rect(600, 0, 100, 60);
        List<PlacedShape> shapes = List.of(rectangle("A", a), rectangle("B", b), rectangle("C", c));
        Map<String, Integer> shapeZ = Map.of("A", 0, "B", 0, "C", 0);
        Map<String, Double> margins = Map.of("A", 4.0, "B", 4.0, "C", 4.0);
        Map<String, Integer> edgeZ = Map.of("x", -5, "y", -1, "z", -100);
        List<PlacedEdge> edges = List.of(
                new PlacedEdge("x", "A", "B", ConnectionPoint.at(a, Side.EAST), ConnectionPoint.at(b, Side.WEST),
                        RoutingMode.AUTO, List.of()),
                new PlacedEdge("y", "B", "C", ConnectionPoint.at(b, Side.EAST), ConnectionPoint.at(c, Side.WEST),
                        RoutingMode.AUTO, List.of()),
                new PlacedEdge("z", "C", "A", ConnectionPoint.at(c, Side.SOUTH), ConnectionPoint.at(a, Side.SOUTH),
                        RoutingMode.VIA, List.of(new Point(450, 200))));

        RoutingPlan plan = plan(new ArrayList<>(List.of()), new ArrayList<>(shapes), new ArrayList<>(edges), shapeZ, margins, edgeZ);

        // 端点も方式も z も違うが、障害物集合 {A, B, C} は同じなので 1 グループ
        assertEquals(1, plan.groups().size());
        assertEquals(List.of(new EdgeId("x"), new EdgeId("y"), new EdgeId("z")), plan.groups().get(0).edgeIds());
        assertEquals(Set.of("A", "B", "C"), plan.groups().get(0).obstacleIds());
        assertEquals(List.of(), plan.fixedGroups());
    }

    @Test
    void 障害物がない辺は空集合として1つのグループにする_全Nodeがfalse() {
        // すべての図形 (z ≤ 0) より前面の辺。端点は true にならず、集合は空
        Map<String, Integer> edgeZ = new LinkedHashMap<>();
        edgeZ.put(FLOW_001, 5);
        edgeZ.put(FLOW_003, 100);
        edgeZ.put(FLOW_004, 0);
        List<PlacedEdge> edges = new ArrayList<>(List.of(flow001(), flow003(), flow004()));

        RoutingPlan plan = p1WithEdges(edges, edgeZ);

        assertEquals(1, plan.groups().size(), "空集合 (障害物なし) も 1 グループ");
        RoutingGroup group = plan.groups().get(0);
        assertEquals(List.of(new EdgeId(FLOW_001), new EdgeId(FLOW_003), new EdgeId(FLOW_004)), group.edgeIds());
        assertEquals(Set.of(), group.obstacleIds());
        assertTrue(group.nodes().stream().noneMatch(Node::obstacle), "端点 (T は z = 0、辺と等しい) も障害物にならない");
        assertEquals(4, group.nodes().size(), "空集合でも配置結果の全出現を Node として持つ");
    }

    @Test
    void FIXEDのみなら探索グループは0件で_FIXEDのグループだけを返す() {
        RoutingPlan plan = p1WithEdges(new ArrayList<>(List.of(flow002())), p1EdgeZ());

        assertEquals(List.of(), plan.groups());
        assertEquals(1, plan.fixedGroups().size());
        assertEquals(List.of(new EdgeId(FLOW_002)), plan.fixedGroups().get(0).edgeIds());
        assertEquals(NTU, plan.fixedGroups().get(0).obstacleIds());
    }

    @Test
    void 辺がなければ空の計画を返す() {
        RoutingPlan plan = p1WithEdges(new ArrayList<>(), Map.of());

        assertEquals(Map.of(), plan.edgeObstacles());
        assertEquals(List.of(), plan.groups());
        assertEquals(List.of(), plan.fixedGroups());
    }

    @Test
    void 入力の列挙順を逆にしても同じ計画になる() {
        RoutingPlan plan = p1();

        // リストと写像を逆順に組み替える (写像は HashMap で格納順も変える)
        List<PlacedContainer> containers = reversed(p1Containers());
        List<PlacedShape> shapes = reversed(p1Shapes());
        List<PlacedEdge> edges = reversed(p1Edges());
        Map<String, Integer> shapeZ = new HashMap<>(reversed(p1ShapeZ()));
        Map<String, Double> shapeMargin = new HashMap<>(reversed(margins(4)));
        Map<String, Integer> edgeZ = new HashMap<>(reversed(p1EdgeZ()));
        RoutingPlan reversedPlan = plan(containers, shapes, edges, shapeZ, shapeMargin, edgeZ);

        assertEquals(plan, reversedPlan);
        assertEquals(plan.groups(), reversedPlan.groups());
        assertEquals(plan.edgeObstacles(), reversedPlan.edgeObstacles());
        assertEquals(plan.fixedGroups(), reversedPlan.fixedGroups());
    }

    // ---------------------------------------------------------------- 受入 3. Node の独立とラベル

    @Test
    void 同じ出現の真偽がグループ間で違っても他の要求のNodeに漏れない_要求ごとに別のインスタンス() {
        RoutingPlan plan = p1();
        RoutingGroup first = plan.groups().get(0);
        RoutingGroup second = plan.groups().get(1);
        FixedGroup fixed = plan.fixedGroups().get(0);

        // N は 1組目で false、2組目と FIXED で true
        Node n1 = nodesById(first.nodes()).get(N);
        Node n2 = nodesById(second.nodes()).get(N);
        Node nFixed = nodesById(fixed.nodes()).get(N);
        assertFalse(n1.obstacle());
        assertTrue(n2.obstacle());
        assertTrue(nFixed.obstacle());
        // 真偽が同じ出現 (T、U、P) も、グループごとに別のインスタンス
        List<Node> all = new ArrayList<>();
        all.addAll(first.nodes());
        all.addAll(second.nodes());
        all.addAll(fixed.nodes());
        assertEquals(12, all.size());
        assertEquals(12, all.stream().map(System::identityHashCode).distinct().count(), "要求ごとに別の Node インスタンス");
        assertNotSame(nodesById(first.nodes()).get(T), nodesById(second.nodes()).get(T));
        assertEquals(nodesById(first.nodes()).get(T), nodesById(second.nodes()).get(T), "真偽が同じなら同じ値");
        // 本体と余白はグループが違っても同じ
        for (Node node : second.nodes()) {
            Node inFirst = nodesById(first.nodes()).get(node.id().value());
            assertEquals(inFirst.body(), node.body());
            assertEquals(inFirst.margin(), node.margin());
        }
    }

    @Test
    void ラベル文言を変えてもグループの所属は変わらない_ラベルはNodeにならない() {
        RoutingPlan withoutLabel = p1();

        List<PlacedShape> shortLabel = new ArrayList<>(p1Shapes());
        shortLabel.set(1, new PlacedShape(T, null, T_BODY, ShapeKind.RECTANGLE, label("申請", new Rect(20, 222, 24, 12))));
        List<PlacedShape> longLabel = new ArrayList<>(p1Shapes());
        longLabel.set(1, new PlacedShape(T, null, T_BODY, ShapeKind.RECTANGLE,
                label("承認してよいか確認する", new Rect(-40, 222, 180, 12))));

        RoutingPlan withShortLabel = plan(p1Containers(), shortLabel, p1Edges(), p1ShapeZ(), margins(4), p1EdgeZ());
        RoutingPlan withLongLabel = plan(p1Containers(), longLabel, p1Edges(), p1ShapeZ(), margins(4), p1EdgeZ());

        assertEquals(withoutLabel, withShortLabel);
        assertEquals(withoutLabel, withLongLabel);
        assertEquals(4, withLongLabel.groups().get(0).nodes().size(), "配置結果のコンテナ 1 つと図形 3 つだけ。ラベルの実描画領域は Node にならない (ADR-0019 決定1)");
        assertEquals(new Node(new NodeId(T), T_BODY, 4, true), nodesById(withLongLabel.groups().get(0).nodes()).get(T),
                "ラベルがあっても本体の矩形と余白は変わらない");
    }

    @Test
    void FIXEDの有無だけでグループ数は増えない() {
        RoutingPlan withFixed = p1();
        RoutingPlan withoutFixed = p1WithEdges(new ArrayList<>(List.of(flow001(), flow003(), flow004())),
                without(p1EdgeZ(), FLOW_002));
        Map<String, Integer> edgeZ = withZ(withZ(withZ(p1EdgeZ(), "flow-000", -30), "flow-005", 10), "flow-009", -15);
        List<PlacedEdge> manyFixed = new ArrayList<>(List.of(flow001(), flow002(), flow003(), flow004(),
                new PlacedEdge("flow-000", N, U, ConnectionPoint.at(N_BODY, Side.EAST), U_WEST, RoutingMode.FIXED, List.of()),
                new PlacedEdge("flow-005", U, T, ConnectionPoint.at(U_BODY, Side.SOUTH), T_SOUTH, RoutingMode.FIXED, List.of(new Point(750, 400))),
                new PlacedEdge("flow-009", P, P, P_WEST, ConnectionPoint.at(P_BODY, Side.NORTH), RoutingMode.FIXED, List.of())));
        RoutingPlan withMoreFixed = p1WithEdges(manyFixed, edgeZ);

        assertEquals(2, withFixed.groups().size());
        assertEquals(2, withoutFixed.groups().size());
        assertEquals(2, withMoreFixed.groups().size(), "FIXED を 4 本にしても探索グループ (探索回数に相当) は同じ 2 つ");
        assertEquals(withFixed.groups(), withoutFixed.groups(), "FIXED がないときと探索グループは同じ");
        assertEquals(withFixed.groups(), withMoreFixed.groups(), "FIXED の ID がどの辺 ID より小さくても探索グループの順は変わらない");
        assertEquals(3, withMoreFixed.fixedGroups().size(), "FIXED は {N,T,U} (flow-000、flow-002)、{} (flow-005)、{T,U} (flow-009) の 3 つ");
        assertEquals(List.of(new EdgeId("flow-000"), new EdgeId("flow-002")), withMoreFixed.fixedGroups().get(0).edgeIds(),
                "最小辺 ID の辞書順。同じ集合はまとめる");
        assertEquals(NTU, withMoreFixed.fixedGroups().get(0).obstacleIds());
        assertEquals(List.of(new EdgeId("flow-005")), withMoreFixed.fixedGroups().get(1).edgeIds());
        assertEquals(Set.of(), withMoreFixed.fixedGroups().get(1).obstacleIds(), "FIXED も空集合を持ち得る");
        assertEquals(List.of(new EdgeId("flow-009")), withMoreFixed.fixedGroups().get(2).edgeIds());
        assertEquals(TU, withMoreFixed.fixedGroups().get(2).obstacleIds(), "flow-009 (z = −15) と N (z = −15) は等しいので通過可能");
    }

    @Test
    void VIAの点列の順序とConnectionPointの位置と方向を保つ() {
        RoutingPlan plan = p1();
        Map<String, RouteRequest> requests = new HashMap<>();
        for (RoutingGroup group : plan.groups()) {
            assertEquals(group.edgeIds(), group.request().edges().stream().map(RouteRequest::edgeId).toList(),
                    "要求の辺は edgeIds と同じ順序");
            for (RouteRequest request : group.request().edges()) {
                requests.put(request.edgeId().value(), request);
            }
        }

        assertEquals(new Endpoint(new NodeId(T), new Point(50, 260), Side.SOUTH), requests.get(FLOW_001).source());
        assertEquals(new Endpoint(new NodeId(P), new Point(200, 250), Side.WEST), requests.get(FLOW_001).target());
        assertEquals(new Endpoint(new NodeId(T), new Point(100, 230), Side.EAST), requests.get(FLOW_004).source());
        assertEquals(new Endpoint(new NodeId(U), new Point(700, 230), Side.WEST), requests.get(FLOW_004).target());
        assertEquals(new Endpoint(new NodeId(T), new Point(100, 230), Side.EAST), requests.get(FLOW_003).source());
        assertEquals(new Endpoint(new NodeId(U), new Point(700, 230), Side.WEST), requests.get(FLOW_003).target());

        assertEquals(List.of(VIA_IN_POOL), requests.get(FLOW_004).viaPoints(), "VIA の絶対点列はそのまま");
        assertTrue(requests.get(FLOW_004).isVia());
        assertEquals(List.of(), requests.get(FLOW_001).viaPoints(), "AUTO は空");
        assertEquals(List.of(), requests.get(FLOW_003).viaPoints());
        assertFalse(requests.get(FLOW_003).isVia());
        assertEquals(List.of(T_SOUTH.point(), P_WEST.point()),
                List.of(requests.get(FLOW_001).source().position(), requests.get(FLOW_001).target().position()));
        assertEquals(List.of(T_SOUTH.side(), P_WEST.side()),
                List.of(requests.get(FLOW_001).source().side(), requests.get(FLOW_001).target().side()));

        // 複数点の VIA は座標で並べ替えず、指定順序を保つ
        List<Point> via = List.of(new Point(500, 230), new Point(300, 230), new Point(400, 180));
        PlacedEdge multi = new PlacedEdge("flow-010", T, U, T_EAST, U_WEST, RoutingMode.VIA, via);
        Map<String, Integer> edgeZ = withZ(p1EdgeZ(), "flow-010", -10);
        RoutingPlan withMulti = p1WithEdges(new ArrayList<>(List.of(multi)), edgeZ);
        assertEquals(via, withMulti.groups().get(0).request().edges().get(0).viaPoints());
    }

    // ---------------------------------------------------------------- 契約

    @Test
    void 余白は解決済みモデルの値をNode_marginにそのまま渡し_本体は配置結果の矩形のまま() {
        Map<String, Double> margins = new LinkedHashMap<>();
        margins.put(P, 10.0);
        margins.put(N, 4.0);
        margins.put(T, 4.0);
        margins.put(U, 0.5);

        RoutingPlan plan = plan(p1Containers(), p1Shapes(), p1Edges(), p1ShapeZ(), margins, p1EdgeZ());

        for (RoutingGroup group : plan.groups()) {
            Map<String, Node> nodes = nodesById(group.nodes());
            assertEquals(new Node(new NodeId(P), P_BODY, 10, false), nodes.get(P), "通過可能な接続先も余白は持つ (routing は使わない)");
            assertEquals(new Node(new NodeId(N), N_BODY, 4, nodes.get(N).obstacle()), nodes.get(N));
            assertEquals(new Node(new NodeId(T), T_BODY, 4, true), nodes.get(T));
            assertEquals(new Node(new NodeId(U), U_BODY, 0.5, true), nodes.get(U));
        }
        assertEquals(new Node(new NodeId(P), P_BODY, 10, false), nodesById(plan.fixedGroups().get(0).nodes()).get(P));
        assertEquals(new Rect(200, 100, 400, 300), nodesById(plan.groups().get(0).nodes()).get(P).body(), "余白を加算しない");
    }

    @Test
    void 図形とコンテナの両方をNodeにする_本体は配置結果の矩形() {
        RoutingPlan plan = p1();

        for (RoutingGroup group : plan.groups()) {
            assertEquals(group.request().nodes(), group.nodes());
            assertEquals(p1Containers().size() + p1Shapes().size(), group.nodes().size());
            Map<String, Node> nodes = nodesById(group.nodes());
            assertEquals(new Node(new NodeId(P), P_BODY, 4, false), nodes.get(P), "コンテナ");
            assertEquals(new Node(new NodeId(N), N_BODY, 4, nodes.get(N).obstacle()), nodes.get(N), "端点にならない図形");
            assertEquals(new Node(new NodeId(T), T_BODY, 4, true), nodes.get(T));
            assertEquals(new Node(new NodeId(U), U_BODY, 4, true), nodes.get(U));
        }
    }

    @Test
    void グループ内は辺IDの辞書順_グループ間は最小辺IDの辞書順() {
        // 辞書順は String.compareTo。"flow-10" < "flow-11" < "flow-9" (数値順の 9、10、11 ではない)
        assertTrue("flow-10".compareTo("flow-11") < 0 && "flow-11".compareTo("flow-9") < 0, "前提");
        Rect a = new Rect(0, 0, 100, 60);
        Rect b = new Rect(300, 0, 100, 60);
        List<PlacedShape> shapes = List.of(rectangle("A", a), rectangle("B", b));
        Map<String, Integer> shapeZ = Map.of("A", 0, "B", 30);
        Map<String, Double> margins = Map.of("A", 4.0, "B", 4.0);
        Map<String, Integer> edgeZ = Map.of("flow-9", 10, "flow-10", 40, "flow-11", 10);
        // 入力は意図的にバラバラの順序で渡す
        List<PlacedEdge> edges = List.of(
                new PlacedEdge("flow-9", "A", "B", ConnectionPoint.at(a, Side.EAST), ConnectionPoint.at(b, Side.WEST),
                        RoutingMode.AUTO, List.of()),
                new PlacedEdge("flow-11", "B", "A", ConnectionPoint.at(b, Side.WEST), ConnectionPoint.at(a, Side.EAST),
                        RoutingMode.AUTO, List.of()),
                new PlacedEdge("flow-10", "A", "B", ConnectionPoint.at(a, Side.NORTH), ConnectionPoint.at(b, Side.NORTH),
                        RoutingMode.AUTO, List.of()));

        RoutingPlan plan = plan(new ArrayList<>(), new ArrayList<>(shapes), new ArrayList<>(edges), shapeZ, margins, edgeZ);

        assertEquals(List.of(List.of("flow-10"), List.of("flow-11", "flow-9")),
                plan.groups().stream().map(g -> g.edgeIds().stream().map(EdgeId::value).toList()).toList(),
                "flow-10 (空集合) が先、次に {B} の flow-11、flow-9");
        assertEquals(List.of(Set.of(), Set.of("B")), plan.groups().stream().map(RoutingGroup::obstacleIds).toList());
        assertEquals(List.of("flow-10", "flow-11", "flow-9"), plan.edgeObstacles().keySet().stream().map(EdgeId::value).toList());
    }

    @Test
    void 配置結果に診断が残っていれば計画しない() {
        LayoutResult layout = new LayoutResult(p1Containers(), p1Shapes(), p1Edges(),
                List.of(new LayoutDiagnostic(LayoutDiagnosticCode.UNKNOWN_SHAPE, FLOW_003, "接続元 `T` が配置されていない")));

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> RoutingPlanner.plan(new RoutingPlanInput(layout, p1ShapeZ(), margins(4), p1EdgeZ())));

        assertTrue(e.getMessage().contains("UNKNOWN_SHAPE"), e.getMessage());
        assertTrue(e.getMessage().contains(FLOW_003), e.getMessage());
    }

    @Test
    void zの欠落は0で補わず拒否する() {
        Map<String, Integer> noShapeZ = without(p1ShapeZ(), T);
        IllegalArgumentException shape = assertThrows(IllegalArgumentException.class,
                () -> plan(p1Containers(), p1Shapes(), p1Edges(), noShapeZ, margins(4), p1EdgeZ()));
        assertEquals("z of shape T is missing", shape.getMessage());

        Map<String, Integer> noEdgeZ = without(p1EdgeZ(), FLOW_003);
        IllegalArgumentException edge = assertThrows(IllegalArgumentException.class,
                () -> plan(p1Containers(), p1Shapes(), p1Edges(), p1ShapeZ(), margins(4), noEdgeZ));
        assertEquals("z of edge flow-003 is missing", edge.getMessage());

        // FIXED の z も検査に要るので必須
        Map<String, Integer> noFixedZ = without(p1EdgeZ(), FLOW_002);
        IllegalArgumentException fixed = assertThrows(IllegalArgumentException.class,
                () -> plan(p1Containers(), p1Shapes(), p1Edges(), p1ShapeZ(), margins(4), noFixedZ));
        assertEquals("z of edge flow-002 is missing", fixed.getMessage());

        // コンテナも図形も同じ規則
        Map<String, Integer> noContainerZ = without(p1ShapeZ(), P);
        assertEquals("z of shape P is missing", assertThrows(IllegalArgumentException.class,
                () -> plan(p1Containers(), p1Shapes(), p1Edges(), noContainerZ, margins(4), p1EdgeZ())).getMessage());

        // 端点にならない図形も、辺がなくても欠けていれば拒否する
        Map<String, Integer> noNoteZ = without(p1ShapeZ(), N);
        assertEquals("z of shape N is missing", assertThrows(IllegalArgumentException.class,
                () -> plan(p1Containers(), p1Shapes(), new ArrayList<>(List.of(flow001())), noNoteZ, margins(4),
                        without(p1EdgeZ(), FLOW_002))).getMessage(), "N はどの辺の端点でもない");
        assertEquals("z of shape N is missing", assertThrows(IllegalArgumentException.class,
                () -> plan(p1Containers(), p1Shapes(), new ArrayList<>(), noNoteZ, margins(4), Map.of())).getMessage());
    }

    @Test
    void 余白の欠落や不正は拒否する_グループが0件でも調べる() {
        Map<String, Double> noMargin = without(margins(4), N);
        assertEquals("margin of shape N is missing", assertThrows(IllegalArgumentException.class,
                () -> plan(p1Containers(), p1Shapes(), p1Edges(), p1ShapeZ(), noMargin, p1EdgeZ())).getMessage());

        for (double invalid : new double[]{-1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            Map<String, Double> margins = margins(4);
            margins.put(U, invalid);
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> plan(p1Containers(), p1Shapes(), new ArrayList<>(), p1ShapeZ(), margins, Map.of()),
                    "余白 " + invalid + "、辺なし");
            assertTrue(e.getMessage().contains("margin of shape U"), e.getMessage());
        }
        Map<String, Double> zero = margins(0);
        assertDoesNotThrow(() -> plan(p1Containers(), p1Shapes(), p1Edges(), p1ShapeZ(), zero, p1EdgeZ()), "0 は認める");
    }

    @Test
    void 配置結果にないIDのエントリは無視する() {
        Map<String, Integer> shapeZ = withZ(p1ShapeZ(), "GONE", 5);
        Map<String, Double> margins = margins(4);
        margins.put("GONE", -1.0);
        Map<String, Integer> edgeZ = withZ(p1EdgeZ(), "GONE", 5);

        RoutingPlan plan = plan(p1Containers(), p1Shapes(), p1Edges(), shapeZ, margins, edgeZ);

        assertEquals(p1(), plan, "配置で不成立だった出現・辺のエントリは使わない");
    }

    @Test
    void 重複する出現IDや辺IDを拒否する() {
        List<PlacedShape> duplicateShape = new ArrayList<>(p1Shapes());
        duplicateShape.add(rectangle(T, T_BODY));
        assertEquals("duplicate shape id: T", assertThrows(IllegalArgumentException.class,
                () -> plan(p1Containers(), duplicateShape, p1Edges(), p1ShapeZ(), margins(4), p1EdgeZ())).getMessage());

        // コンテナと図形は同じ名前空間
        List<PlacedContainer> containerNamedT = new ArrayList<>(List.of(pool(), new PlacedContainer(T, null, new Rect(0, 0, 10, 10))));
        assertEquals("duplicate shape id: T", assertThrows(IllegalArgumentException.class,
                () -> plan(containerNamedT, p1Shapes(), p1Edges(), p1ShapeZ(), margins(4), p1EdgeZ())).getMessage());

        List<PlacedEdge> duplicateEdge = new ArrayList<>(p1Edges());
        duplicateEdge.add(flow003());
        assertEquals("duplicate edge id: flow-003", assertThrows(IllegalArgumentException.class,
                () -> plan(p1Containers(), p1Shapes(), duplicateEdge, p1ShapeZ(), margins(4), p1EdgeZ())).getMessage());
    }

    @Test
    void nullとnull要素を拒否する() {
        assertThrows(NullPointerException.class, () -> RoutingPlanner.plan(null));
        assertThrows(NullPointerException.class, () -> new RoutingPlanInput(null, Map.of(), Map.of(), Map.of()));
        assertThrows(NullPointerException.class, () -> new RoutingPlanInput(emptyLayout(), null, Map.of(), Map.of()));
        assertThrows(NullPointerException.class, () -> new RoutingPlanInput(emptyLayout(), Map.of(), null, Map.of()));
        assertThrows(NullPointerException.class, () -> new RoutingPlanInput(emptyLayout(), Map.of(), Map.of(), null));
        Map<String, Integer> nullValue = new HashMap<>();
        nullValue.put(P, null);
        assertThrows(NullPointerException.class, () -> new RoutingPlanInput(emptyLayout(), nullValue, Map.of(), Map.of()));
        assertThrows(NullPointerException.class, () -> new RoutingPlanInput(
                new LayoutResult(p1Containers(), Arrays.asList(rectangle(N, N_BODY), null), p1Edges(), List.of()),
                p1ShapeZ(), margins(4), p1EdgeZ()));
        assertThrows(NullPointerException.class, () -> new RoutingPlan(null, List.of(), List.of()));
        assertThrows(NullPointerException.class, () -> new RoutingPlan(Map.of(), null, List.of()));
        assertThrows(NullPointerException.class, () -> new RoutingPlan(Map.of(), List.of(), null));
        assertThrows(NullPointerException.class,
                () -> new RoutingPlan(Map.of(), Arrays.asList((RoutingGroup) null), List.of()));
        assertThrows(NullPointerException.class, () -> new RoutingGroup(null, Set.of(), null));
        assertThrows(NullPointerException.class, () -> new FixedGroup(null, List.of(), Set.of(), List.of()));
    }

    @Test
    void 戻り値は不変で_入力のリストと写像は変わらない() {
        List<PlacedContainer> containers = p1Containers();
        List<PlacedShape> shapes = p1Shapes();
        List<PlacedEdge> edges = p1Edges();
        List<PlacedEdge> before = List.copyOf(edges);
        Map<String, Integer> shapeZ = p1ShapeZ();
        Map<String, Integer> edgeZ = p1EdgeZ();
        Map<String, Double> shapeMargin = margins(4);
        List<String> zKeysBefore = List.copyOf(shapeZ.keySet());
        RoutingPlanInput input = new RoutingPlanInput(new LayoutResult(containers, shapes, edges, List.of()),
                shapeZ, shapeMargin, edgeZ);
        // 入力の写像を後から変えても、入力は不変コピーを持つので計画に影響しない
        shapeZ.put(T, 1000);
        edgeZ.clear();
        shapeMargin.put(T, -1.0);

        RoutingPlan plan = RoutingPlanner.plan(input);

        assertEquals(before, edges, "入力のリストの順序は変わらない");
        assertEquals(zKeysBefore, List.of(P, N, T, U));
        assertEquals(TU, plan.edgeObstacles().get(new EdgeId(FLOW_001)));
        assertThrows(UnsupportedOperationException.class, () -> plan.groups().clear());
        assertThrows(UnsupportedOperationException.class, () -> plan.fixedGroups().clear());
        assertThrows(UnsupportedOperationException.class, () -> plan.edgeObstacles().put(new EdgeId("x"), Set.of()));
        assertThrows(UnsupportedOperationException.class, () -> plan.edgeObstacles().get(new EdgeId(FLOW_001)).add("P"));
        assertThrows(UnsupportedOperationException.class, () -> plan.groups().get(0).edgeIds().clear());
        assertThrows(UnsupportedOperationException.class, () -> plan.groups().get(0).obstacleIds().clear());
        assertThrows(UnsupportedOperationException.class, () -> plan.groups().get(0).nodes().clear());
        assertThrows(UnsupportedOperationException.class, () -> plan.groups().get(0).request().edges().clear());
        assertThrows(UnsupportedOperationException.class, () -> plan.fixedGroups().get(0).edges().clear());
        assertThrows(UnsupportedOperationException.class, () -> plan.fixedGroups().get(0).nodes().clear());
        assertNotSame(edges, plan.fixedGroups().get(0).edges(), "入力のリストと同じインスタンスを返さない");
        assertNull(plan.edgeObstacles().get(new EdgeId("flow-999")));
    }

    // ---------------------------------------------------------------- helpers

    private static LayoutResult emptyLayout() {
        return new LayoutResult(List.of(), List.of(), List.of(), List.of());
    }

    private static PlacedLabel label(String text, Rect ink) {
        return new PlacedLabel(new Rect(-40, 222, 180, 16), List.of(new LabelLine(text, new Point(20, 234))), ink);
    }

    private static Map<String, Node> nodesById(List<Node> nodes) {
        Map<String, Node> byId = new HashMap<>();
        for (Node node : nodes) {
            assertNull(byId.put(node.id().value(), node), "ID は一意: " + node.id().value());
        }
        return byId;
    }

    private static Map<String, Integer> withZ(Map<String, Integer> z, String id, int value) {
        Map<String, Integer> copy = new LinkedHashMap<>(z);
        copy.put(id, value);
        return copy;
    }

    private static <V> Map<String, V> without(Map<String, V> map, String id) {
        Map<String, V> copy = new LinkedHashMap<>(map);
        copy.remove(id);
        return copy;
    }

    private static <V> Map<String, V> reversed(Map<String, V> map) {
        Map<String, V> reversed = new LinkedHashMap<>();
        List<String> keys = new ArrayList<>(map.keySet());
        Collections.reverse(keys);
        for (String key : keys) {
            reversed.put(key, map.get(key));
        }
        return reversed;
    }

    private static <E> List<E> reversed(List<E> list) {
        List<E> reversed = new ArrayList<>(list);
        Collections.reverse(reversed);
        return reversed;
    }
}
