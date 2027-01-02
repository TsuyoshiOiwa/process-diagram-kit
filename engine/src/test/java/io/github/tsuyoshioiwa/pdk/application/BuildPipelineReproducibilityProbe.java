package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.layout.ContainerSpec;
import io.github.tsuyoshioiwa.pdk.layout.EdgeLabelPattern;
import io.github.tsuyoshioiwa.pdk.layout.EdgeLabelPlacer;
import io.github.tsuyoshioiwa.pdk.layout.EdgeSpec;
import io.github.tsuyoshioiwa.pdk.layout.LabelLine;
import io.github.tsuyoshioiwa.pdk.layout.LayoutInput;
import io.github.tsuyoshioiwa.pdk.layout.LayoutPosition;
import io.github.tsuyoshioiwa.pdk.layout.LayoutSize;
import io.github.tsuyoshioiwa.pdk.layout.PlacedEdgeLabel;
import io.github.tsuyoshioiwa.pdk.layout.PointSpec;
import io.github.tsuyoshioiwa.pdk.layout.RoutingMode;
import io.github.tsuyoshioiwa.pdk.layout.ShapeKind;
import io.github.tsuyoshioiwa.pdk.layout.ShapeSpec;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.EdgeRouter;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.LibavoidEdgeRouter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 共通例 P1 (docs/plans/14-15-implementation-plan.md) を実際の {@link LibavoidEdgeRouter} と本物の
 * {@code EdgeLabelPlacer} で {@link BuildPipeline#run(BuildInput)} に通し、結果を標準出力に書き出す探針。
 * {@link BuildPipelineReproducibilityTest} が {@code java -cp ... BuildPipelineReproducibilityProbe} として
 * 別 JVM で 2 回起動し、出力を比較する。{@link BuildPipelineIntegrationTest} も同じ入力と同じ文字列化を使う
 * (プロセス内の結果と別 JVM の結果を同じ形式で比べられるようにするため)。
 *
 * <p><b>P1 の実座標。</b>図全体の座標系 (左上原点、右が +X、下が +Y)。矩形は [x, y, 幅, 高さ]。数値は試験用。
 *
 * <table>
 *   <caption>出現。z と余白は出現ごとに明示する (型の既定値は未決)</caption>
 *   <tr><th>ID</th><th>種類</th><th>矩形</th><th>z</th><th>余白</th><th>辺ごとの扱い</th></tr>
 *   <tr><td>P</td><td>Pool (コンテナ)</td><td>[200, 100, 400, 400]</td><td>−100</td><td>40</td>
 *       <td>4 辺とも通過可能 (false)。余白は配線に使われない</td></tr>
 *   <tr><td>N</td><td>注釈 (図形)</td><td>[480, 220, 60, 20]</td><td>−15</td><td>8</td>
 *       <td>flow-002・flow-003 (z = −20) では障害物。flow-001 (−10)・flow-004 (−15) では通過可能</td></tr>
 *   <tr><td>T</td><td>Task (図形)</td><td>[0, 200, 100, 60]</td><td>0</td><td>4</td><td>4 辺とも障害物</td></tr>
 *   <tr><td>U</td><td>Task (図形)</td><td>[700, 200, 100, 60]</td><td>0</td><td>4</td><td>4 辺とも障害物</td></tr>
 * </table>
 *
 * <p>T と U は P の左右外側 (T の右端 100 &lt; P の左端 200、U の左端 700 &gt; P の右端 600)。注釈 N は P の内部に置き、
 * T から U への直線 (y = 230) の上に載せる。禁止領域 (障害物のときだけ。本体 + 余白) は T [−4, 196, 108, 68]、
 * U [696, 196, 108, 68]、N [472, 212, 76, 36]。
 *
 * <table>
 *   <caption>辺。接続方向は明示する。z は辺ごとに明示する</caption>
 *   <tr><th>辺 ID</th><th>方式</th><th>z</th><th>接続元 → 接続先</th><th>点</th><th>障害物</th><th>探索</th></tr>
 *   <tr><td>flow-001</td><td>AUTO</td><td>−10</td><td>T.SOUTH (50, 260) → P.WEST (200, 300)</td><td>—</td>
 *       <td>{T, U}</td><td>1 組目</td></tr>
 *   <tr><td>flow-002</td><td>FIXED</td><td>−20</td><td>T.NORTH (50, 200) → U.NORTH (750, 200)</td>
 *       <td>折れ点 (50, 150), (750, 150)</td><td>{N, T, U}</td><td>検査のみ</td></tr>
 *   <tr><td>flow-003</td><td>AUTO</td><td>−20</td><td>T.EAST (100, 230) → U.WEST (700, 230)</td><td>—</td>
 *       <td>{N, T, U}</td><td>2 組目</td></tr>
 *   <tr><td>flow-004</td><td>VIA</td><td>−15</td><td>T.EAST (100, 230) → U.WEST (700, 230)</td><td>必須点 (400, 230)</td>
 *       <td>{T, U}</td><td>1 組目</td></tr>
 * </table>
 *
 * <p><b>各辺の物理的な成立条件。</b>
 * <ul>
 *   <li>flow-001: T.SOUTH から南へ出て T の禁止領域 (下端 264) を出たあと、x = 50 の縦路 (P の本体 x ≥ 200 の外。
 *       N は x ≥ 472、U は x ≥ 696 で遠い) を下り、P.WEST (200, 300) に東から入る。P は通過可能なので、探索には
 *       接続点の仮想要素だけが登録される。</li>
 *   <li>flow-002 (FIXED): T.NORTH から北へ出て (T の禁止領域の上端 196 を出る)、y = 150 を横切る (N の禁止領域は
 *       y ∈ [212, 248]、T・U の禁止領域は y ∈ [196, 264] なので触れない)、U.NORTH に南から入る (U の禁止領域の上端 196 から
 *       終点まで)。P の本体 (y ∈ [100, 500]) を横切るが、P は障害物ではない。</li>
 *   <li>flow-003: T.EAST (100, 230) から U.WEST (700, 230) への直線 y = 230 は N の禁止領域 (x ∈ [472, 548]) で
 *       塞がれる。N の上下 (y &lt; 212 または y &gt; 248) に迂回路がある (x ∈ (104, 696) に N 以外の障害物はない)。
 *       どちらに迂回するかは固定せず、実測で記録する。</li>
 *   <li>flow-004: 必須点 (400, 230) は P の内部 (x ∈ (200, 600)、y ∈ (100, 500)) にあり、T (x ≤ 104)、U (x ≥ 696)、
 *       N (x ≥ 472) の禁止領域の外。直線 (100, 230) → (400, 230) → (700, 230) は P の内部を横切り、N の本体を通る
 *       (z が等しいので N は障害物にならない)。</li>
 * </ul>
 *
 * <p>探索用バッファ B は、端点になる true のノード (T・U、余白 4) の最大余白 + 0.5 = 4.5。ポートを持たない N (余白 8) は
 * 8 + 0.5 − 4.5 = 4 だけ事前拡張される。
 *
 * <p><b>辺ラベル。</b>flow-001 (AUTO)、flow-002 (FIXED)、flow-004 (VIA) に「承認」(フォントサイズ 12、行高倍率 1、折返し
 * なし、既定のパターン)。送り幅 24、行ボックスの高さ 12。flow-003 はラベルなし。
 *
 * <p>出力は ASCII だけにする (診断の文言は出さない)。座標は {@code Double.toString} のまま (丸めなし)。
 */
public final class BuildPipelineReproducibilityProbe {

    static final String DIAGRAM = "D1";

    static final String P = "P";
    static final String N = "N";
    static final String T = "T";
    static final String U = "U";

    static final String FLOW_001 = "flow-001";
    static final String FLOW_002 = "flow-002";
    static final String FLOW_003 = "flow-003";
    static final String FLOW_004 = "flow-004";

    static final Rect P_BODY = new Rect(200, 100, 400, 400);
    static final Rect N_BODY = new Rect(480, 220, 60, 20);
    static final Rect T_BODY = new Rect(0, 200, 100, 60);
    static final Rect U_BODY = new Rect(700, 200, 100, 60);

    /** flow-004 の必須点 (P の内部)。 */
    static final Point VIA = new Point(400, 230);
    /** flow-002 の折れ点。 */
    static final List<Point> FLOW_002_BENDS = List.of(new Point(50, 150), new Point(750, 150));
    /** 検査済み FIXED の確定経路 (始点・折れ点・終点)。 */
    static final List<Point> FLOW_002_ROUTE = List.of(new Point(50, 200), new Point(50, 150), new Point(750, 150),
            new Point(750, 200));

    static final int P_Z = -100;
    static final int N_Z = -15;
    static final int TASK_Z = 0;
    static final double P_MARGIN = 40;
    static final double N_MARGIN = 8;
    static final double TASK_MARGIN = 4;

    static final String LABEL_TEXT = "承認";

    private BuildPipelineReproducibilityProbe() {
    }

    /**
     * P1 を実際のルーターと本物の辺ラベル配置で通し、結果を標準出力に書く。
     *
     * @param args 使わない
     */
    public static void main(String[] args) {
        RecordingRouter router = new RecordingRouter();
        BuildResult result = BuildPipeline.run(input(false, router, new EdgeLabelPlacer()::place));
        System.out.print(dump(result, router.requests));
    }

    // ---------------------------------------------------------------- 入力

    /** P1 の {@link BuildInput}。{@code reversed} ならリストと写像の順序をすべて逆にする (中身は同じ)。 */
    static BuildInput input(boolean reversed, EdgeRouter router, EdgeLabeler labeler) {
        List<ContainerSpec> containers = List.of(
                new ContainerSpec(P, null, abs(P_BODY.x(), P_BODY.y()), new LayoutSize(P_BODY.width(), P_BODY.height())));
        List<ShapeSpec> shapes = List.of(
                rectangle(N, N_BODY),
                rectangle(T, T_BODY),
                rectangle(U, U_BODY));
        List<EdgeSpec> edges = List.of(flow001(), flow002(), flow003(), flow004());
        Map<String, Integer> shapeZ = new LinkedHashMap<>();
        shapeZ.put(P, P_Z);
        shapeZ.put(N, N_Z);
        shapeZ.put(T, TASK_Z);
        shapeZ.put(U, TASK_Z);
        Map<String, Double> shapeMargin = new LinkedHashMap<>();
        shapeMargin.put(P, P_MARGIN);
        shapeMargin.put(N, N_MARGIN);
        shapeMargin.put(T, TASK_MARGIN);
        shapeMargin.put(U, TASK_MARGIN);
        Map<String, Integer> edgeZ = new LinkedHashMap<>();
        edgeZ.put(FLOW_001, -10);
        edgeZ.put(FLOW_002, -20);
        edgeZ.put(FLOW_003, -20);
        edgeZ.put(FLOW_004, -15);
        Map<String, EdgeLabelCondition> edgeLabels = new LinkedHashMap<>();
        edgeLabels.put(FLOW_001, label());
        edgeLabels.put(FLOW_002, label());
        edgeLabels.put(FLOW_004, label());
        if (reversed) {
            containers = reversed(containers);
            shapes = reversed(shapes);
            edges = reversed(edges);
            shapeZ = reversed(shapeZ);
            shapeMargin = reversed(shapeMargin);
            edgeZ = reversed(edgeZ);
            edgeLabels = reversed(edgeLabels);
        }
        return new BuildInput(DIAGRAM, new LayoutInput(containers, shapes, edges), shapeZ, shapeMargin, edgeZ,
                edgeLabels, router, labeler);
    }

    private static LayoutPosition.Absolute abs(double x, double y) {
        return new LayoutPosition.Absolute(new Point(x, y));
    }

    /** 図形は中心で指定する。 */
    private static ShapeSpec rectangle(String id, Rect body) {
        return new ShapeSpec(id, null, abs(body.x() + body.width() / 2, body.y() + body.height() / 2),
                ShapeKind.RECTANGLE, new LayoutSize(body.width(), body.height()));
    }

    private static List<PointSpec> points(List<Point> points) {
        return points.stream().map(p -> new PointSpec(null, abs(p.x(), p.y()))).toList();
    }

    private static EdgeSpec flow001() {
        return new EdgeSpec(FLOW_001, T, P, Side.SOUTH, Side.WEST, RoutingMode.AUTO, List.of());
    }

    private static EdgeSpec flow002() {
        return new EdgeSpec(FLOW_002, T, U, Side.NORTH, Side.NORTH, RoutingMode.FIXED, points(FLOW_002_BENDS));
    }

    private static EdgeSpec flow003() {
        return new EdgeSpec(FLOW_003, T, U, Side.EAST, Side.WEST, RoutingMode.AUTO, List.of());
    }

    private static EdgeSpec flow004() {
        return new EdgeSpec(FLOW_004, T, U, Side.EAST, Side.WEST, RoutingMode.VIA, points(List.of(VIA)));
    }

    /** 辺ラベルの条件。「承認」、フォントサイズ 12、行高倍率 1、折返しなし、既定のパターン。 */
    static EdgeLabelCondition label() {
        return new EdgeLabelCondition(LABEL_TEXT, 12, 1, null, EdgeLabelPattern.DEFAULT);
    }

    private static <V> List<V> reversed(List<V> list) {
        List<V> copy = new ArrayList<>(list);
        Collections.reverse(copy);
        return List.copyOf(copy);
    }

    private static <V> Map<String, V> reversed(Map<String, V> map) {
        Map<String, V> copy = new LinkedHashMap<>();
        List<String> keys = new ArrayList<>(map.keySet());
        Collections.reverse(keys);
        for (String key : keys) {
            copy.put(key, map.get(key));
        }
        return copy;
    }

    // ---------------------------------------------------------------- 記録するルーター

    /** 本物の {@link LibavoidEdgeRouter} を包み、呼ばれた要求を呼び出し順に記録する。配線は本物のプロセスで行う。 */
    static final class RecordingRouter implements EdgeRouter {

        final List<RoutingRequest> requests = new ArrayList<>();
        private final EdgeRouter real = new LibavoidEdgeRouter();

        @Override
        public RoutingResult route(RoutingRequest request) {
            requests.add(request);
            return real.route(request);
        }

        /** 呼ばれた要求ごとの辺 ID の列。 */
        List<List<String>> calledEdgeIds() {
            return requests.stream().map(BuildPipelineReproducibilityProbe::edgeIds).toList();
        }

        /** 呼ばれた要求ごとの、{@code obstacle} が true のノードの ID の列 (要求のノード順)。 */
        List<List<String>> calledObstacles() {
            return requests.stream().map(r -> obstacles(r.nodes())).toList();
        }
    }

    // ---------------------------------------------------------------- 文字列化

    /** 要求の辺 ID の列。 */
    static List<String> edgeIds(RoutingRequest request) {
        return request.edges().stream().map(e -> e.edgeId().value()).toList();
    }

    /** {@code obstacle} が true のノードの ID の列 (ノード順)。 */
    static List<String> obstacles(List<Node> nodes) {
        return nodes.stream().filter(Node::obstacle).map(n -> n.id().value()).toList();
    }

    /**
     * 結果のうち、別 JVM 間で比べる項目だけを文字列にする。探索グループ (辺の順と障害物)、各辺の点列、ラベルの
     * 選択線分・領域・各行の位置、診断 (重大度・工程・コード・対象)、ERROR の有無。
     *
     * @param result   ビルドの結果
     * @param requests ルーターが受けた要求 (呼び出し順)
     * @return ASCII だけの出力
     */
    static String dump(BuildResult result, List<RoutingRequest> requests) {
        StringBuilder out = new StringBuilder();
        out.append("groups\n");
        for (int i = 0; i < requests.size(); i++) {
            RoutingRequest request = requests.get(i);
            out.append("  ").append(i + 1).append(" edges ").append(String.join(",", edgeIds(request)))
                    .append(" obstacles ").append(String.join(",", obstacles(request.nodes()))).append('\n');
        }
        out.append("routes\n");
        for (Map.Entry<EdgeId, Polyline> entry : result.routes().entrySet()) {
            out.append("  ").append(entry.getKey().value()).append(' ');
            for (Point point : entry.getValue().points()) {
                out.append(point(point)).append(' ');
            }
            out.append('\n');
        }
        out.append("labels\n");
        for (Map.Entry<EdgeId, PlacedEdgeLabel> entry : result.labels().entrySet()) {
            PlacedEdgeLabel label = entry.getValue();
            out.append("  ").append(entry.getKey().value())
                    .append(" segment ").append(label.segmentIndex())
                    .append(' ').append(point(label.segment().from())).append("->").append(point(label.segment().to()))
                    .append(" area ").append(rect(label.area()));
            for (LabelLine line : label.lines()) {
                out.append(" line ").append(point(line.start()));
            }
            out.append('\n');
        }
        out.append("diagnostics\n");
        for (BuildDiagnostic diagnostic : result.diagnostics()) {
            out.append("  ").append(diagnostic.severity()).append(' ').append(diagnostic.phase()).append(' ')
                    .append(diagnostic.code()).append(' ').append(diagnostic.targetIds()).append('\n');
        }
        out.append("hasErrors ").append(result.hasErrors()).append('\n');
        return out.toString();
    }

    private static String point(Point point) {
        return "(" + point.x() + "," + point.y() + ")";
    }

    private static String rect(Rect rect) {
        return "[" + rect.x() + "," + rect.y() + "," + rect.width() + "," + rect.height() + "]";
    }
}
