package io.github.tsuyoshioiwa.pdk.validation;

import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.RouteConstraints;
import io.github.tsuyoshioiwa.pdk.routing.RoutingShape;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 固定経路 (配線方式 FIXED) の配線前検査 (ADR-0009、ADR-0010)。配置と接続点が確定したあと、AUTO の配線を始める前に、
 * 利用者が指定した固定経路が成立するか、利用者の指定同士に矛盾がないかを検査する。
 *
 * <p>斜線と任意の角度の折れを許容する。禁止領域への侵入は利用者が確認できる警告として報告し、描画を続ける。
 * いずれの場合も経路を補正・削除・再配線しない。ELK を起動しない。{@code routing.libavoid} に依存しない。
 *
 * <p>このクラスは要求単位の準備 (禁止領域・ノードの表を図ごとに 1 回)、辺ごとの呼び出し、結果の集計だけを担う。
 * 端と明示方向の検査は {@link FixedEndChecker}、余白からの退出と侵入の幾何判定は {@link FixedIntrusionChecker}
 * (どちらもパッケージ私有) に置く。同一直線と外向きの純粋な述語だけをここで共有する。
 *
 * <h2>判定と重大度</h2>
 * 重大度は {@link DiagnosticCode} が持つ。検査処理は {@link Diagnostic#of} で診断を生成する。
 * <table>
 *   <caption>判定と重大度 (コードの一覧)。重大度は DiagnosticCode が持つ</caption>
 *   <tr><th>条件</th><th>重大度</th><th>コード</th></tr>
 *   <tr><td>接続先のノード ID が図形の一覧にない</td><td>ERROR</td><td>{@code FIXED_END_UNRESOLVED}</td></tr>
 *   <tr><td>接続先が接続点を持てない要素 (ラベル・見出し) を指す</td><td>ERROR</td><td>{@code FIXED_END_NOT_CONNECTABLE}</td></tr>
 *   <tr><td>接続点が解決済みの辺、または明示方向の辺 (本体矩形) の外にある</td><td>ERROR</td><td>{@code FIXED_END_OFF_EDGE}</td></tr>
 *   <tr><td>固定経路の始点・終点が確定した接続点に一致しない</td><td>ERROR</td><td>{@code FIXED_ROUTE_ENDPOINT_MISMATCH}</td></tr>
 *   <tr><td>全区間の長さが 0 (有効な区間がない)</td><td>ERROR</td><td>{@code FIXED_ROUTE_NO_SEGMENT}</td></tr>
 *   <tr><td>明示した接続方向と経路の最初 (最後) の変位が矛盾する</td><td>ERROR</td><td>{@code FIXED_DIRECTION_MISMATCH}</td></tr>
 *   <tr><td>ノード本体・ラベル・見出し・各余白の内部を通る</td><td>WARNING</td><td>{@code FIXED_FORBIDDEN_AREA_INTRUSION}</td></tr>
 *   <tr><td>禁止領域の境界に触れるだけ、境界上を進むだけ</td><td> (なし)</td><td></td></tr>
 * </table>
 *
 * <p>警告だけの辺は描画可能とする。診断リストが空かどうかで描画可否を決めず、ERROR がある辺だけを
 * {@link Result#drawable()} から除く。ERROR があっても他の検査は続け、独立した ERROR と WARNING を両方返す。
 * 図全体の出力可否はここでは決めない。
 *
 * <h2>経路の成立条件</h2>
 * <ul>
 *   <li>Node だけに接続できる。指定辺の判定は {@link io.github.tsuyoshioiwa.pdk.routing.Endpoint#isOnEdge(Rect)}
 *       (本体矩形、許容 {@link io.github.tsuyoshioiwa.pdk.routing.Endpoint#TOLERANCE})。AUTO と同じ規則である。</li>
 *   <li><b>角の接続点。</b> 解決済みの辺は必須。明示方向が解決済みの辺と違うときは明示方向の辺も必須で、同じ
 *       ノード ID・同じ位置で明示方向を持つ Endpoint を {@code isOnEdge} で検査する (元の Endpoint は書き換えない)。
 *       両方に属すれば明示方向を優先する ({@link FixedEnd#effectiveSide()})。どちらかが不成立なら
 *       {@code FIXED_END_OFF_EDGE} 1 件で、同じ原因の方向の不一致は重ねない。明示方向で元の配置の不整合を隠さない。</li>
 *   <li>始点・終点と接続点の一致は {@link io.github.tsuyoshioiwa.pdk.routing.Endpoint#matches}。座標を置き換えない。
 *       ELK 応答用の端点補正は FIXED に適用しない。</li>
 *   <li>始点から順に、終点からは逆順に、最初の長さ 0 でない区間を探す。なければ有効区間なしの ERROR を返し、
 *       向きも侵入も判定しない (派生診断を作らない)。独立に判定できる端点不一致や他端の問題は残す。
 *       長さ 0 は両端の座標の完全一致で判定する。</li>
 *   <li>{@link Polyline#isOrthogonal()} は合否判定に使わない。AUTO の主軸による方向判定も斜線には使わない。</li>
 * </ul>
 *
 * <h2>明示方向の判定</h2>
 * 明示した端だけ、各端点から経路の内側に向かって次の異なる点までの変位を使う (座標系は右が正の X、下が正の Y)。
 * 終点側では「終点から直前の有効な点へ」の変位にする。指定辺の外側へ進む成分があれば傾きの大きさを問わない。
 * 辺に沿う移動や内向きの移動は明示方向と矛盾する (ERROR)。方向が未指定の端には報告しない。
 *
 * <table>
 *   <caption>明示方向と、最初 (最後) の有効区間の変位の許容条件</caption>
 *   <tr><th>明示方向</th><th>許容条件</th></tr>
 *   <tr><td>EAST</td><td>dx &gt; 0</td></tr>
 *   <tr><td>WEST</td><td>dx &lt; 0</td></tr>
 *   <tr><td>NORTH</td><td>dy &lt; 0</td></tr>
 *   <tr><td>SOUTH</td><td>dy &gt; 0</td></tr>
 * </table>
 *
 * <p>明示方向の検査と、接続ノードの余白からの退出の走査では同じ方向 ({@link FixedEnd#effectiveSide()}) を使う。
 * 角の接続点で EAST と解決されても NORTH が明示されていれば、NORTH への退出として許容する。
 *
 * <h2>禁止領域への侵入</h2>
 * 禁止領域は {@link RoutingShape#forbidden()} (本体 + 余白) で、図ごとに {@link RouteConstraints#forbiddenAreas}
 * で一度計算し、全辺で再利用する。ラベル横断と余白侵入は同じ警告として扱う。図形 ID は図形の入力順で重複なし。
 * 出口規則の詳細 (斜線の許容、同一直線の判定、自己ループ、余白の重なる直接接続) は {@link FixedIntrusionChecker}。
 * ERROR 併発時も侵入警告は保持し、表示文は「経路を変更しないこと」だけを述べ、描画対象への採否は
 * {@link EdgeValidation#drawable()} が別に返す。
 *
 * <p>AUTO の {@link RouteConstraints#check} の違反を一括で WARNING に変換しない。あれは直交を前提に成分の大きい
 * 軸で向きを決めるので、斜線を誤検出する。
 */
public final class FixedRouteValidator {

    /**
     * 2 つの変位が同一直線上とみなす許容。外積の大きさを |a| × |b| で割った値 (sin θ に等しい) の上限。
     * 1e-9 は約 1e-9 rad で、倍精度の丸め誤差 (座標 100 程度で 1e-14 程度のずれ) より十分大きく、
     * 目視できる折れ (0.01 rad 程度) より十分小さい。座標差の誤差伝播に基づく方式との比較は
     * {@code FixedRouteCollinearityEvaluationTest} と {@code engine/README.md} (ADR-0010)。
     *
     * <p>既知の制約 (ADR-0010「適用条件」)。角度による相対許容なので、変位そのものの丸め誤差は考慮しない。
     * 変位 |a| が ulp(座標) / 1e-9 ≈ 座標 × 1〜2e-7 より短い区間があるときは、数学的に同一直線でも折れと判定して
     * 誤警告 ({@code FIXED_FORBIDDEN_AREA_INTRUSION}、WARNING) になることがある (座標 1000 で 1.1e-4 px、
     * 9000 で 1.8e-3 px 程度の区間。通常の図の座標でも短い区間があれば起こる)。WARNING なので ERROR にはならず、
     * 描画対象からも除かれず、描画結果も変わらない。方向の外向き成分、端点一致、矩形内部への侵入に、
     * この許容値は使わない (ADR-0010 決定6)。
     */
    public static final double COLLINEARITY_TOLERANCE = 1e-9;

    private FixedRouteValidator() {
    }

    /**
     * 固定経路を検査する。入力の辺の順に 1 本ずつ検査し、ERROR がある辺もそこで止めずに検査を続ける。
     * 禁止領域とノードの表は図ごとに 1 回だけ作り、全辺で使い回す。
     *
     * @param request 図 ID、図形の一覧、入力順の固定経路
     * @return 入力順の辺ごとの結果 ({@link EdgeValidation}) と、そこから集計した描画可能な辺・全診断
     * @throws NullPointerException {@code request} が null の場合
     */
    public static Result validate(Request request) {
        Objects.requireNonNull(request, "request");
        List<RouteConstraints.ForbiddenArea> areas = RouteConstraints.forbiddenAreas(request.shapes());
        Map<NodeId, Node> nodesById = new LinkedHashMap<>();
        Map<NodeId, Rect> forbiddenByNodeId = new LinkedHashMap<>();
        for (RouteConstraints.ForbiddenArea area : areas) {
            if (area.shape() instanceof Node node) {
                nodesById.put(node.id(), node);
                forbiddenByNodeId.put(node.id(), area.forbidden());
            }
        }
        List<EdgeValidation> validations = new ArrayList<>(request.edges().size());
        for (FixedEdge edge : request.edges()) {
            validations.add(new EdgeValidation(edge,
                    check(request.diagramId(), edge, request.shapes(), nodesById, forbiddenByNodeId, areas)));
        }
        return new Result(request.diagramId(), validations);
    }

    /**
     * 固定経路の検査の入力。
     *
     * @param diagramId 図の ID。空白でない
     * @param shapes    図形の一覧。接続できる {@link Node} と接続できない {@link io.github.tsuyoshioiwa.pdk.routing.Obstacle}。
     *                  入力順を保つ。診断の図形 ID はこの順で並ぶ。種類をまたいで ID は一意
     * @param edges     入力順の固定経路。エッジ ID は一意
     */
    public record Request(String diagramId, List<? extends RoutingShape> shapes, List<FixedEdge> edges) {

        /**
         * コンストラクタ。
         *
         * @throws NullPointerException {@code diagramId} が null の場合、リストまたはその要素が null の場合
         * @throws IllegalArgumentException {@code diagramId} が空白の場合、図形 ID が種類をまたいで重複している場合、
         *         エッジ ID が重複している場合
         */
        public Request {
            diagramId = requireNonBlank(diagramId, "diagramId");
            shapes = immutableCopy(shapes, "shapes");
            edges = immutableCopy(edges, "edges");

            Set<String> shapeIds = new HashSet<>();
            for (RoutingShape shape : shapes) {
                if (!shapeIds.add(shape.diagnosticId())) {
                    throw new IllegalArgumentException("duplicate shape id: " + shape.diagnosticId());
                }
            }
            Set<EdgeId> edgeIds = new HashSet<>();
            for (FixedEdge edge : edges) {
                if (!edgeIds.add(edge.edgeId())) {
                    throw new IllegalArgumentException("duplicate edge id in edges: " + edge.edgeId().value());
                }
            }
        }
    }

    /**
     * 辺 1 本の検査結果。元の {@link FixedEdge} (点列は入力のまま) と、その辺の診断を入力順 (検査の順) で持つ
     * (ADR-0010)。診断がない辺も持つ。拒否した辺の元の点列もここから参照できる。
     *
     * <p>描画可否は診断から判定する ({@link #drawable()})。独立したフラグとして持たないので、診断と食い違うことはない。
     *
     * @param edge        入力の {@link FixedEdge}。入力と同じインスタンス
     * @param diagnostics この辺の診断。辺 ID は {@code edge.edgeId()} と一致。不変
     */
    public record EdgeValidation(FixedEdge edge, List<Diagnostic> diagnostics) {

        /**
         * コンストラクタ。
         *
         * @throws NullPointerException {@code edge}、{@code diagnostics} またはその要素が null の場合
         * @throws IllegalArgumentException 診断の辺 ID が {@code edge.edgeId()} と異なる場合
         */
        public EdgeValidation {
            Objects.requireNonNull(edge, "edge");
            diagnostics = immutableCopy(diagnostics, "diagnostics");
            for (Diagnostic diagnostic : diagnostics) {
                if (!edge.edgeId().equals(diagnostic.edgeId())) {
                    throw new IllegalArgumentException("diagnostic for edge " + diagnostic.edgeId().value()
                            + " in validation for edge " + edge.edgeId().value());
                }
            }
        }

        /** この辺を描画対象に採るか。ERROR の診断がなければ {@code true} (警告だけなら描画する)。 */
        public boolean drawable() {
            return diagnostics.stream().noneMatch(Diagnostic::isError);
        }
    }

    /**
     * 固定経路の検査の結果。呼び出し側は {@link #drawable()} の経路をそのまま描画処理へ渡し、{@link #diagnostics()}
     * を表示する。警告だけの辺は描画対象に残る。
     *
     * <p>集計元は辺ごとの結果 ({@link #edgeValidations()}) である。入力の辺ごとにちょうど 1 件、入力順で持つ。
     * 描画可否を独立したフラグとして持たず、各アクセサーは辺ごとの診断から判定する。辺 ID による診断の検索は
     * 構築時に作った索引で行う。構築は辺数 E、診断数 D に対して O(E + D) (形状交差判定の計算量とは別)。
     *
     * <p>この型は record ではなく不変クラスである。索引を成分として公開せず、{@code diagnosticsFor} を
     * 線形走査にしないためである。
     */
    public static final class Result {

        private final String diagramId;
        private final List<EdgeValidation> edgeValidations;
        private final List<Diagnostic> diagnostics;
        private final Map<EdgeId, List<Diagnostic>> byEdgeId;

        /**
         * 辺ごとの結果から検査結果を組み立てる。リストは不変コピーを持つ。各アクセサーはこの結果から導かれる。
         *
         * @param diagramId       図の ID。空白でない
         * @param edgeValidations 入力順の辺ごとの結果。エッジ ID は一意。各診断の図 ID は {@code diagramId} と一致
         * @throws NullPointerException {@code diagramId}、リストまたはその要素が null の場合
         * @throws IllegalArgumentException 図 ID が空白、エッジ ID が重複、他の図の診断が混ざっている場合
         */
        public Result(String diagramId, List<EdgeValidation> edgeValidations) {
            this.diagramId = requireNonBlank(diagramId, "diagramId");
            this.edgeValidations = immutableCopy(edgeValidations, "edgeValidations");
            Set<EdgeId> ids = new HashSet<>();
            List<Diagnostic> all = new ArrayList<>();
            Map<EdgeId, List<Diagnostic>> index = new HashMap<>();
            for (EdgeValidation validation : this.edgeValidations) {
                EdgeId id = validation.edge().edgeId();
                if (!ids.add(id)) {
                    throw new IllegalArgumentException("duplicate edge id in result: " + id.value());
                }
                for (Diagnostic diagnostic : validation.diagnostics()) {
                    if (!this.diagramId.equals(diagnostic.diagramId())) {
                        throw new IllegalArgumentException("diagnostic for diagram " + diagnostic.diagramId()
                                + " in result for " + this.diagramId);
                    }
                }
                all.addAll(validation.diagnostics());
                index.put(id, validation.diagnostics());
            }
            this.diagnostics = List.copyOf(all);
            this.byEdgeId = Map.copyOf(index);
        }

        /** 図の ID。 */
        public String diagramId() {
            return diagramId;
        }

        /** 入力順の辺ごとの結果。入力の辺ごとにちょうど 1 件。診断がない辺も含む。不変。 */
        public List<EdgeValidation> edgeValidations() {
            return edgeValidations;
        }

        /** 全診断。辺の入力順、その中で検査の順 (接続先の解決、辺上の判定、始点・終点の一致、有効な区間、明示方向、
         * 禁止領域への侵入)。不変。 */
        public List<Diagnostic> diagnostics() {
            return diagnostics;
        }

        /**
         * ERROR がない辺。入力順。{@code Request.edges()} と同じインスタンスなので、点数・順序・座標は入力と
         * 完全に一致する。警告だけの辺を含む。
         */
        public List<FixedEdge> drawable() {
            List<FixedEdge> drawable = new ArrayList<>();
            for (EdgeValidation validation : edgeValidations) {
                if (validation.drawable()) {
                    drawable.add(validation.edge());
                }
            }
            return List.copyOf(drawable);
        }

        /** ERROR がある辺の ID。入力順。これらの辺は正常な描画対象に含めない。各辺を 1 回だけ判定する。 */
        public List<EdgeId> rejected() {
            List<EdgeId> rejected = new ArrayList<>();
            for (EdgeValidation validation : edgeValidations) {
                if (!validation.drawable()) {
                    rejected.add(validation.edge().edgeId());
                }
            }
            return List.copyOf(rejected);
        }

        /** 図全体に ERROR があるか。図の出力可否は呼び出し側が決める。 */
        public boolean hasErrors() {
            for (EdgeValidation validation : edgeValidations) {
                if (!validation.drawable()) {
                    return true;
                }
            }
            return false;
        }

        /** 指定した辺の診断だけを返す。索引で引く。結果にない辺 ID なら空。
         *
         * @throws NullPointerException {@code edgeId} が null の場合
         */
        public List<Diagnostic> diagnosticsFor(EdgeId edgeId) {
            Objects.requireNonNull(edgeId, "edgeId");
            return byEdgeId.getOrDefault(edgeId, List.of());
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Result other
                    && diagramId.equals(other.diagramId) && edgeValidations.equals(other.edgeValidations);
        }

        @Override
        public int hashCode() {
            return Objects.hash(diagramId, edgeValidations);
        }

        @Override
        public String toString() {
            return "Result[diagramId=" + diagramId + ", edgeValidations=" + edgeValidations + "]";
        }
    }

    // ---- 辺 1 本の検査 ----

    /**
     * 辺 1 本を検査する。診断は検査の順に並ぶ。線分は経路ごとに 1 回だけ作り、全図形で使い回す。
     * ERROR があっても止めず、独立した診断をすべて返す (有効な区間がないときだけ向きと侵入を作らない)。
     */
    private static List<Diagnostic> check(String diagramId, FixedEdge edge, List<? extends RoutingShape> shapes,
            Map<NodeId, Node> nodesById, Map<NodeId, Rect> forbiddenByNodeId,
            List<RouteConstraints.ForbiddenArea> areas) {
        List<Diagnostic> found = new ArrayList<>();
        Polyline route = edge.route();
        List<Segment> segments = route.segments();

        // 1. 接続先の解決、2. 指定辺上 (解決済みの辺と明示方向)。解決できない端は辺上の判定をしない
        FixedEndChecker.EndState source = FixedEndChecker.resolveAndLocate(diagramId, edge, EdgeEnd.SOURCE, shapes,
                nodesById, found);
        FixedEndChecker.EndState target = FixedEndChecker.resolveAndLocate(diagramId, edge, EdgeEnd.TARGET, shapes,
                nodesById, found);
        // 3. 始点・終点の一致。補正はしない
        FixedEndChecker.checkMatch(diagramId, edge, EdgeEnd.SOURCE, route.start(), found);
        FixedEndChecker.checkMatch(diagramId, edge, EdgeEnd.TARGET, route.end(), found);
        // 4. 有効な区間。始点から順に、終点からは逆順に、最初の長さ 0 でない区間を探す
        Optional<Segment> first = firstEffective(segments, true);
        Optional<Segment> last = firstEffective(segments, false);
        if (first.isEmpty() || last.isEmpty()) {
            // 向きも侵入も判定しない (架空の向きや侵入 ID を作らない)。端点不一致など独立な診断は残す
            found.add(Diagnostic.of(DiagnosticCode.FIXED_ROUTE_NO_SEGMENT, diagramId, edge.edgeId(), Optional.empty(),
                    List.of(), "辺 " + edge.edgeId().value() + " の固定経路に長さ 0 でない区間がない"));
            return found;
        }
        // 5. 明示方向。明示した端だけ。指定辺が不成立の端には重ねて報告しない
        FixedEndChecker.checkDirection(diagramId, edge, source, first.get(), found);
        FixedEndChecker.checkDirection(diagramId, edge, target, last.get(), found);
        // 6. 禁止領域への侵入 (警告)。ERROR があっても検査して重大度を保つ。経路は変更しない
        List<String> crossed = FixedIntrusionChecker.crossedIds(segments, areas, source, target, forbiddenByNodeId);
        if (!crossed.isEmpty()) {
            found.add(Diagnostic.of(DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION, diagramId, edge.edgeId(),
                    Optional.empty(), crossed, "辺 " + edge.edgeId().value() + " が禁止領域 "
                            + String.join("、", crossed) + " を通過しています。指定経路は変更しません。"));
        }
        return found;
    }

    // ---- 有効な区間と向き (FixedEndChecker と FixedIntrusionChecker が共有する純粋な述語) ----

    /**
     * 順方向 ({@code forward}) は最初の、逆方向は最後の、長さ 0 でない区間。なければ空
     * (全区間が長さ 0。呼び出し側は有効区間なしの ERROR として扱う)。
     */
    static Optional<Segment> firstEffective(List<Segment> segments, boolean forward) {
        for (int step = 0; step < segments.size(); step++) {
            Segment segment = segments.get(forward ? step : segments.size() - 1 - step);
            if (!segment.isDegenerate()) {
                return Optional.of(segment);
            }
        }
        return Optional.empty();
    }

    /** 変位 {@code (dx, dy)} に {@code side} の外向きの成分があるか。傾きの大きさは問わない。 */
    static boolean outward(Side side, double dx, double dy) {
        return switch (side) {
            case EAST -> dx > 0;
            case WEST -> dx < 0;
            case NORTH -> dy < 0;
            case SOUTH -> dy > 0;
        };
    }

    /**
     * 変位 {@code b} が変位 {@code a} と同一直線上の同方向か。外積の大きさが {@link #COLLINEARITY_TOLERANCE} ×
     * |a| × |b| 以下で、内積が正ならそうとみなす。同じ方角でも傾きが変われば偽、同一直線上でも逆行すれば偽。
     * 両方とも長さ 0 でない変位にだけ使う。方向の外向き成分、端点一致、矩形内部への侵入にはこの許容値を使わない。
     */
    static boolean sameDirection(double ax, double ay, double bx, double by) {
        double cross = ax * by - ay * bx;
        double dot = ax * bx + ay * by;
        return dot > 0 && Math.abs(cross) <= COLLINEARITY_TOLERANCE * Math.hypot(ax, ay) * Math.hypot(bx, by);
    }

    // ---- 共通の構築時検査 ----

    private static String requireNonBlank(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }

    private static <T> List<T> immutableCopy(List<? extends T> list, String name) {
        Objects.requireNonNull(list, name);
        for (T element : list) {
            Objects.requireNonNull(element, name + " must not contain null");
        }
        return List.copyOf(list);
    }
}
