package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.FixedRoute;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.Obstacle;
import io.github.tsuyoshioiwa.pdk.routing.RouteConstraints;
import io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingShape;
import io.github.tsuyoshioiwa.pdk.routing.libavoid.ViaOrderChecker.HitKind;
import org.eclipse.elk.alg.libavoid.options.LibavoidOptions;
import org.eclipse.elk.graph.ElkEdge;
import org.eclipse.elk.graph.ElkNode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * 候補 A の試作 (計画 09-2)。必須通過点に仮想要素 (ダミーノード) を置き、元の辺を通過点ごとの区間に分けて、
 * 他の AUTO と同じグラフで現行ルーター ({@link LibavoidEdgeRouter}) に渡す。返却された区間を元の順で連結し、
 * 仮想要素を除く元の図形と元の両端で再検証する。
 *
 * <p>試験用。本番の {@code RouteRequest}・配線 API・依存版・プロセス管理は変えない。既存の座標の平行移動、
 * ポート位置の固定、要求ごとの新規プロセス、探索用バッファの計算は {@link LibavoidEdgeRouter} と
 * {@link ElkGraphMapper} のままである。
 *
 * <p>仮想要素と区間は、元の辺 ID と必須点番号・区間番号の対応キー ({@link DummyKey}、{@link SegmentKey}) で管理する。
 * ELK に渡す文字列は別途発行し ({@link IdIssuer})、元の図形・AUTO・VIA・FIXED の ID (事前拒否した辺の ID も含む) と
 * 衝突するときだけ決定的な順で別名にする (09b-4)。既定の内部 ID は {@code __via__{辺 ID}#{通過点番号}} と
 * {@code {辺 ID}#{区間番号}}。結果は対応表から元の ID で戻す。利用者が {@code #} や {@code __via__} を使っていても、
 * 文字列の見た目で仮 ID を判別しない。元の入力自体の重複 (図形 ID、AUTO・VIA・FIXED の辺 ID) は例外で拒否する。
 * 図形と辺が同じ ID になることも拒すので、現行の {@code RoutingRequest} (図形と辺を別々に検査する) より厳しい
 * (09c-2 の契約差)。方針は ADR-0011 で決まり、本番 (12。{@code ViaPlan}、{@code IdIssuer}) は図形用と辺用の 2 つの予約集合を
 * 持ち図形と辺の同名を受理する。試作は 09b・09c の記録としてこのままにしてある。
 *
 * <p><b>元の辺の端点は、仮想ノードを加える前に元の図形だけで検査する</b> (09c-1)。{@link #plan} が元の図形だけの索引で
 * AUTO・VIA の始点と終点に既存の端点検査 ({@code EndpointValidator.validate}) を適用し、解決できない辺 (未定義の ID、
 * 接続できない禁止領域、辺上の位置・向きの不整合) は {@link Status#INVALID_ENDPOINT} として起動前に拒否する
 * ({@link EndpointRejection})。その辺の仮想要素・区間は作らず、送信もしない。内部で生成した端点 (仮想要素のポート) の検査は、
 * 展開後の図形で現行ルーターが行う。仮想ノードを加えたあとの検査だけだと、元の図形にない ID への参照が、同名・同位置の
 * 仮想ノードに接続されて通ってしまう (09c §1 の再現)。全入力の端点参照 ID (拒否した辺の未定義参照も含む) は生成 ID の
 * 予約集合に加えるので、仮想要素の内部 ID がどの端点参照とも一致しない。予約は衝突の回避だけで、参照先の実在は認めない。
 * 元の入力 (端点の ID・座標) は書き換えない。
 *
 * <p>区間の連結では、前の区間の終点と次の区間の始点が完全に一致したときだけ重複をまとめる。離れた区間を線で
 * 補完しない。一致しなければ {@link Status#JOINT_MISMATCH} にしてずれ (生の値) を返す。
 *
 * <p><b>結果は元の入力の列をたどって組み立てる</b> (09b-3)。試験用の入口は AUTO と VIA を混在させた順序付きの
 * 入力列 ({@link Input}) を受け、グラフが完了した場合は元の AUTO・VIA ごとに 1 件の結果 ({@link RunResult#results()})
 * を入力順で返す。事前拒否された辺も元の位置に戻す。仮の区間や FIXED は結果に含めない。グラフ全体の失敗では
 * 個別の結果を返さず、分類を {@link RunResult#graphResult()} に置く。VIA の区間化、事前除外、ルーターの返却順、
 * 結論の分類順が変わっても、結果の順序は入力列だけで決まる。
 */
final class ViaCandidateA {

    private ViaCandidateA() {
    }

    /**
     * 試作への入力 1 件 (09b-3)。AUTO と VIA を混在させた元の順序を保つ。FIXED は配線に渡さないので
     * {@code fixedRoutes} に別途渡す。元の辺 ID は入力内で一意 ({@link #plan} が重複を拒否する)。
     */
    sealed interface Input permits AutoInput, ViaInput {

        /** 元の辺 ID。 */
        EdgeId edgeId();
    }

    /** 自動配線 (AUTO) の辺。 */
    record AutoInput(RouteRequest request) implements Input {

        AutoInput {
            Objects.requireNonNull(request, "request");
        }

        @Override
        public EdgeId edgeId() {
            return request.edgeId();
        }
    }

    /** 必須通過点 (VIA) の辺。 */
    record ViaInput(ViaSpec spec) implements Input {

        ViaInput {
            Objects.requireNonNull(spec, "spec");
        }

        @Override
        public EdgeId edgeId() {
            return spec.edge().edgeId();
        }
    }

    /**
     * 元の入力 1 件ごとの結果 (09b-3)。VIA なら {@code via}、AUTO なら {@code auto} に値が入る。公開を想定した
     * 1 辺 1 結果の形で、{@link RunResult#results()} に入力順で並ぶ。グラフ全体の失敗では作らない。
     *
     * @param input 元の入力
     * @param via   VIA の結果。AUTO なら空 (null)
     * @param auto  AUTO の結果。VIA なら空 (null)
     */
    record ItemResult(Input input, EdgeReport via, RouteResult auto) {

        ItemResult {
            Objects.requireNonNull(input, "input");
            if ((via == null) == (auto == null)) {
                throw new IllegalArgumentException("exactly one of via / auto must be set: " + input);
            }
        }

        EdgeId edgeId() {
            return input.edgeId();
        }

        /** 成功したか。VIA は {@link Status#OK}、AUTO は経路が返った場合。 */
        boolean ok() {
            return via != null ? via.ok() : auto instanceof RouteResult.Routed;
        }

        /** 記録用。「ID:状態」。 */
        String describe() {
            if (via != null) {
                return input.edgeId().value() + ':' + via.outcome().status();
            }
            return input.edgeId().value() + '=' + (ok() ? "Routed" : "Failed");
        }
    }

    /** 仮想要素の本体の寸法。中心を必須点に置く。 */
    record DummyShape(String label, double width, double height) {
        static final DummyShape POINT = new DummyShape("0x0", 0, 0);
        static final DummyShape VERTICAL_LINE = new DummyShape("0x1", 0, 1);
        static final DummyShape HORIZONTAL_LINE = new DummyShape("1x0", 1, 0);
        static final DummyShape TINY = new DummyShape("0.01x0.01", 0.01, 0.01);
        static final DummyShape UNIT = new DummyShape("1x1", 1, 1);
    }

    /** 必須点での到着側 (前の区間の終点) と出発側 (次の区間の始点) のポートの辺。 */
    record PortSides(Side arrival, Side departure) {
        static final PortSides THROUGH_EW = new PortSides(Side.WEST, Side.EAST);
        static final PortSides THROUGH_NS = new PortSides(Side.SOUTH, Side.NORTH);
    }

    enum Mode {
        /** すべての区間と他の AUTO を 1 つのグラフ (1 回の route、1 プロセス) で配線する。本命。 */
        GRAPH,
        /** 区間を 1 つずつ別の要求 (別プロセス) で配線する。失敗原因を切り分ける比較対象に限る (計画 09-3)。 */
        INDEPENDENT
    }

    /**
     * @param dummy        必須点が個別の寸法を持たないときに使う仮想要素 (要求全体の既定値)
     * @param dummyMargin  仮想要素の余白
     * @param mode         配線のまとめ方
     * @param preflight    起動前検査をするか。方式未対応の仮想要素とピンの組合せ、第三者の禁止領域の内部にある必須点を
     *                     もつ辺をグラフから除外してから残りを配線する (09a)。false は 09 の実測 (異常終了や探索結果の
     *                     再検証による拒否) を再現する比較対象に限る
     */
    record Options(DummyShape dummy, double dummyMargin, Mode mode, boolean preflight) {

        Options(DummyShape dummy, double dummyMargin, Mode mode) {
            this(dummy, dummyMargin, mode, true);
        }

        static Options graph(DummyShape dummy) {
            return new Options(dummy, 0, Mode.GRAPH);
        }

        static Options independent(DummyShape dummy) {
            return new Options(dummy, 0, Mode.INDEPENDENT);
        }

        /** 起動前検査をしない別の設定。09 の実測の再現だけに使う。 */
        Options withoutPreflight() {
            return new Options(dummy, dummyMargin, mode, false);
        }
    }

    /**
     * VIA の辺の試験指定。
     *
     * @param edge   元の辺と必須点
     * @param sides  必須点ごとのポート方向
     * @param dummies 必須点ごとの仮想要素。空なら {@link Options#dummy()} をすべての点に使う。水平と垂直を混ぜるときは
     *                点ごとに指定する (09a-3)。矩形生成・ポート座標・記録は同じ指定から引く
     */
    record ViaSpec(ViaEdge edge, List<PortSides> sides, List<DummyShape> dummies) {
        static final List<DummyShape> INHERIT = List.of();

        ViaSpec(ViaEdge edge, List<PortSides> sides) {
            this(edge, sides, INHERIT);
        }

        /** すべての点に同じ仮想要素を使う。 */
        ViaSpec(ViaEdge edge, DummyShape dummy, List<PortSides> sides) {
            this(edge, sides, Collections.nCopies(sides.size(), dummy));
        }

        ViaSpec {
            Objects.requireNonNull(edge, "edge");
            sides = List.copyOf(sides);
            dummies = List.copyOf(dummies);
            if (sides.size() != edge.viaPoints().size()) {
                throw new IllegalArgumentException("sides must have one entry per via point: " + sides.size()
                        + " vs " + edge.viaPoints().size());
            }
            if (!dummies.isEmpty() && dummies.size() != edge.viaPoints().size()) {
                throw new IllegalArgumentException("dummies must be empty or have one entry per via point: " + dummies.size()
                        + " vs " + edge.viaPoints().size());
            }
        }

        /** 必須点 {@code i} の仮想要素。個別指定がなければ {@code defaultDummy}。 */
        DummyShape dummyAt(int i, DummyShape defaultDummy) {
            return dummies.isEmpty() ? defaultDummy : dummies.get(i);
        }

        /** 記録用。点ごとの「仮想要素 到着>出発」。 */
        String describe() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < sides.size(); i++) {
                if (i > 0) {
                    sb.append(' ');
                }
                sb.append(dummies.isEmpty() ? "(既定)" : dummies.get(i).label()).append(' ')
                        .append(ViaCandidateA.describeSides(List.of(sides.get(i))));
            }
            return sb.toString();
        }
    }

    enum Status {
        OK, INPUT_CONTRADICTION, MISSING_RAW, NON_FINITE, EMPTY_SEGMENT, ENDPOINT_MISMATCH, JOINT_MISMATCH,
        NON_ORTHOGONAL, REVERIFY_FAILED, VIA_ORDER_FAILED,
        /** 起動前検査。仮想要素の寸法とポート方向の組合せが方式の対象外 (ピンが NaN になり server が異常終了する)。 */
        UNSUPPORTED_DUMMY,
        /**
         * 起動前検査 (09c-1)。元の辺の始点・終点が元の図形に解決できない。未定義の ID、接続できない禁止領域への参照、
         * 本体の辺上にない接続点 ({@link EndpointProblem})。現行ルーターのエッジ単位の {@code INVALID_ENDPOINT} に相当する。
         * 仮想ノードを加える前に判定するので、仮想要素が未定義の参照の受け先になることはない。
         */
        INVALID_ENDPOINT,
        /** グラフ全体の失敗 (異常終了・タイムアウトなど)。個別の結果はなく、元の分類を {@code detail} に置く。 */
        GRAPH_FAILED
    }

    /**
     * 辺の結果。
     *
     * @param status        状態
     * @param detail        理由。対象の区間 ID・必須点・図形 ID を含む
     * @param beforeLaunch  起動前検査で拒否した (プロセスを起動せず、区間のない) 結果か
     */
    record Outcome(Status status, String detail, boolean beforeLaunch) {

        static final Outcome OK = new Outcome(Status.OK, "", false);

        Outcome(Status status, String detail) {
            this(status, detail, false);
        }

        static Outcome beforeLaunch(Status status, String detail) {
            return new Outcome(status, detail, true);
        }
    }

    /** 区間の対応キー (09b-4)。元の辺 ID と区間番号。 */
    record SegmentKey(EdgeId edgeId, int index) {
    }

    /** 仮想要素の対応キー (09b-4)。元の辺 ID と必須点番号。 */
    record DummyKey(EdgeId edgeId, int viaIndex) {
    }

    /**
     * 元の辺の端点が元の図形に解決できない原因 (09c-1)。{@code EndpointValidator} の理由を 3 つに分ける。
     * 要素の種類の指定の誤り (NOT_CONNECTABLE)、図の指定か application の実装の誤り (UNDEFINED)、座標か向きの指定の誤り
     * (OFF_EDGE) で、直し方が違うので混ぜない。
     */
    enum EndpointProblem {
        /** 接続点を持てる図形にも禁止領域にもない ID を指している。 */
        UNDEFINED,
        /** 接続できない禁止領域 ({@link Obstacle}) の ID を指している。 */
        NOT_CONNECTABLE,
        /** ノードはあるが、接続点がそのノードの本体の指定辺上にない (位置か向きの不整合)。 */
        OFF_EDGE
    }

    /**
     * 元の辺の端点が元の図形に解決できない記録 (09c-1)。{@link Plan#endpointRejections()} に入力順で並ぶ。
     * 公開を想定した 1 辺 1 結果では、AUTO は {@code RouteResult.Failed (INVALID_ENDPOINT)}、VIA は
     * {@link Status#INVALID_ENDPOINT} になって元の位置に返る。
     *
     * @param edgeId   元の辺 ID
     * @param source   始点なら true、終点なら false
     * @param endpoint 指定された端点。元の入力のまま (書き換えない)
     * @param problem  原因
     * @param reason   既存の端点検査 ({@code EndpointValidator.validate}) が返した理由
     */
    record EndpointRejection(EdgeId edgeId, boolean source, Endpoint endpoint, EndpointProblem problem, String reason) {

        /** 診断の文言。「辺 F の始点: ノード X が接続可能な図形にない」。 */
        String describe() {
            return "辺 " + edgeId.value() + " の" + (source ? "始点" : "終点") + ": " + reason;
        }
    }

    /**
     * 元の辺の区間。{@code index} は 0 から。{@code endsAtVia} は終点が何番目の必須点か (最後の区間は −1)。
     *
     * @param originalEdgeId 元の辺 ID。区間は {@link SegmentKey} (元の辺 ID と区間番号) で対応付ける
     * @param segmentId      ELK に渡す内部 ID。元の ID と衝突するときは別名になり、対応表 ({@link Plan#segmentIds()}) で戻す
     */
    record Segment(int index, EdgeId originalEdgeId, EdgeId segmentId, RouteRequest request, int endsAtVia) {

        SegmentKey key() {
            return new SegmentKey(originalEdgeId, index);
        }

        /** 記録用。内部 ID が別名のときは「元の辺#区間 → 内部 ID」、そうでなければ「元の辺#区間」。 */
        String label() {
            String logical = originalEdgeId.value() + "#" + index;
            return segmentId.value().equals(logical) ? logical : logical + " → " + segmentId.value();
        }
    }

    /**
     * 内部 ID の発行 (09b-4)。予約済みの名前 (元の図形・AUTO・VIA・FIXED の ID、全入力の端点参照 ID) と、発行済みの内部 ID を
     * 使わない。候補は「希望する名前」「希望する名前~1」「希望する名前~2」… の決定的な順で選び、発行時に予約する。
     * UUID、ハッシュ集合の走査順、区切り文字の分解には依存しない。生成物同士の衝突も防ぐ。
     *
     * <p>予約は生成 ID が既存の名前を使わないためだけのもの (09c-1)。予約した名前の参照先が実在するかは、ここでは判定しない
     * ({@link ViaCandidateA#endpointProblem} が元の図形だけで判定する)。端点参照を予約するとき、同じ名前が既に予約済みでも
     * 重複ではない (同じノードを複数の辺が参照するのは正常)。{@link #reserve(String)} の戻り値は、元の入力の ID の重複を
     * 拒否するときだけを見る。
     */
    static final class IdIssuer {

        private final Set<String> used = new HashSet<>();

        /**
         * 名前を予約する。既に予約済みなら false。
         * 元の入力の ID (図形・AUTO・VIA・FIXED) の場合は false が重複を意味する ({@link #plan} が拒否する)。
         * 端点参照 ID の場合は戻り値を見ない。同じノードを複数の辺が参照するのは正常だからである。
         */
        boolean reserve(String id) {
            return used.add(id);
        }

        /** {@code preferred} が空いていればそのまま。予約済みなら決定的な順で未使用名を採番し、予約して返す。 */
        String issue(String preferred) {
            if (used.add(preferred)) {
                return preferred;
            }
            for (int n = 1; ; n++) {
                String candidate = preferred + "~" + n;
                if (used.add(candidate)) {
                    return candidate;
                }
            }
        }
    }

    /**
     * 配線の前に決まる計画 (09b-4、09c-1)。プロセスを起動しない。同一入力から常に同じ計画になる。
     *
     * @param dummies             仮想要素。入力順 (辺ごとに必須点番号順)。事前拒否した辺と端点が解決しない辺の分はない
     * @param segmentsByEdge      配線する VIA の辺ごとの区間。入力順
     * @param segmentIds          区間の対応表。{@link SegmentKey} → ELK に渡す ID
     * @param dummyIds            仮想要素の対応表。{@link DummyKey} → ELK に渡す ID
     * @param renamed             別名にした内部 ID (元の ID や端点参照と衝突したもの)。「既定 → 別名」。入力順。記録用
     * @param endpointRejections  元の図形に解決できなかった端点 (09c-1)。入力順、辺ごとに始点→終点。両方とも不正なら 2 件
     */
    record Plan(List<Node> dummies, Map<EdgeId, List<Segment>> segmentsByEdge, Map<SegmentKey, EdgeId> segmentIds,
            Map<DummyKey, NodeId> dummyIds, List<String> renamed, List<EndpointRejection> endpointRejections) {

        Plan {
            dummies = List.copyOf(dummies);
            // Map.copyOf は走査順を保持しない (JVM 起動ごとに変わる。09b の clean verify で試験が捉えた)。
            // 対応表は入力順にたどれるように、順序を保つ不変写像にする
            segmentsByEdge = ordered(segmentsByEdge);
            segmentIds = ordered(segmentIds);
            dummyIds = ordered(dummyIds);
            renamed = List.copyOf(renamed);
            endpointRejections = List.copyOf(endpointRejections);
        }

        /** 端点が元の図形に解決できなかった元の辺の ID。入力順、辺ごとに 1 件。 */
        List<EdgeId> invalidEndpointEdgeIds() {
            List<EdgeId> ids = new ArrayList<>();
            for (EndpointRejection rejection : endpointRejections) {
                if (!ids.contains(rejection.edgeId())) {
                    ids.add(rejection.edgeId());
                }
            }
            return List.copyOf(ids);
        }

        private static <K, V> Map<K, V> ordered(Map<K, V> source) {
            return Collections.unmodifiableMap(new LinkedHashMap<>(source));
        }
    }

    /**
     * 元の ID を予約し、元の辺の端点を元の図形だけで検査し、配線する VIA の仮想要素と区間を作る (09b-4、09c-1)。
     * プロセスを起動しない。
     *
     * <p>元の入力自体の重複 (図形 ID、AUTO・VIA・FIXED の辺 ID) は例外で拒否する。図形と辺で同じ ID も拒すので、現行の
     * {@code RoutingRequest} より厳しい (09c-2 の契約差)。事前拒否した辺 ({@code rejected}) の ID も予約するが、
     * 仮想要素と区間は作らない。
     *
     * <p>全入力の端点参照 ID も予約する ({@code rejected} の辺も含む。戻り値は見ない)。仮想ノードの内部 ID がどの端点参照とも
     * 一致しないので、参照が未定義でも仮想要素が受け先になることはない。予約しただけで参照先の実在は認めない。
     * 実在は {@link #endpointProblem} が元の図形だけで判定する。全入力 (AUTO・VIA、{@code rejected} の辺も含む) の始点と
     * 終点を検査し、解決できない辺は {@link Plan#endpointRejections()} に記録して、仮想要素と区間を作らない。
     * 端点が解決しないことは必須点や仮想要素の不成立より基本的なので、{@code run} は {@code rejected} の理由よりこちらを
     * 優先する (現行ルーターも端点を先に検査する)。内部で生成した端点 (仮想要素のポート) はここでは検査しない。
     * 展開後の図形で現行ルーターが検査する。
     */
    static Plan plan(List<? extends RoutingShape> originalShapes, List<Input> inputs, List<FixedRoute> fixedRoutes,
            Options options, Set<EdgeId> rejected) {
        IdIssuer issuer = new IdIssuer();
        for (RoutingShape shape : originalShapes) {
            if (!issuer.reserve(shape.diagnosticId())) {
                throw new IllegalArgumentException("duplicate shape id: " + shape.diagnosticId());
            }
        }
        for (Input input : inputs) {
            if (!issuer.reserve(input.edgeId().value())) {
                throw new IllegalArgumentException("duplicate edge id in inputs: " + input.edgeId().value());
            }
        }
        for (FixedRoute fixed : fixedRoutes) {
            if (!issuer.reserve(fixed.edgeId().value())) {
                throw new IllegalArgumentException("edge id used both in inputs and fixedRoutes, or duplicated in fixedRoutes: "
                        + fixed.edgeId().value());
            }
        }
        // 端点参照 ID の予約 (09c-1)。拒否した辺も含む全入力。戻り値は見ない (同じノードを複数の辺が参照するのは正常)。
        // 別名の候補 (~1、~2…) と同じ文字列の参照も、ここで予約されるので発行されない
        for (Input input : inputs) {
            for (Endpoint endpoint : endpointsOf(input)) {
                issuer.reserve(endpoint.nodeId().value());
            }
        }
        // 元の図形だけの索引で端点を検査する (09c-1)。仮想要素はまだない。全入力 (rejected の辺も含む) を検査する。
        // 端点が解決しないことの方が基本的な不成立なので、起動前検査 (必須点・仮想要素) より優先する (run が反映する)
        Map<NodeId, Node> nodesById = new LinkedHashMap<>();
        for (RoutingShape shape : originalShapes) {
            if (shape instanceof Node node) {
                nodesById.put(node.id(), node);
            }
        }
        List<EndpointRejection> endpointRejections = new ArrayList<>();
        for (Input input : inputs) {
            List<Endpoint> endpoints = endpointsOf(input);
            for (int e = 0; e < endpoints.size(); e++) {
                endpointProblem(input.edgeId(), e == 0, endpoints.get(e), nodesById, originalShapes)
                        .ifPresent(endpointRejections::add);
            }
        }
        List<EdgeId> invalidEndpoints = new ArrayList<>();
        for (EndpointRejection rejection : endpointRejections) {
            if (!invalidEndpoints.contains(rejection.edgeId())) {
                invalidEndpoints.add(rejection.edgeId());
            }
        }
        List<Node> dummies = new ArrayList<>();
        Map<EdgeId, List<Segment>> segmentsByEdge = new LinkedHashMap<>();
        Map<SegmentKey, EdgeId> segmentIds = new LinkedHashMap<>();
        Map<DummyKey, NodeId> dummyIds = new LinkedHashMap<>();
        List<String> renamed = new ArrayList<>();
        for (Input input : inputs) {
            if (!(input instanceof ViaInput viaInput) || rejected.contains(input.edgeId())
                    || invalidEndpoints.contains(input.edgeId())) {
                continue;
            }
            ViaSpec spec = viaInput.spec();
            ViaEdge edge = spec.edge();
            EdgeId edgeId = edge.edgeId();
            NodeId[] dummyNodeIds = new NodeId[edge.viaPoints().size()];
            for (int i = 0; i < edge.viaPoints().size(); i++) {
                String preferred = dummyNodeId(edge, i).value();
                String issued = issuer.issue(preferred);
                if (!issued.equals(preferred)) {
                    renamed.add("仮想要素 " + preferred + " → " + issued);
                }
                dummyNodeIds[i] = new NodeId(issued);
                dummyIds.put(new DummyKey(edgeId, i), dummyNodeIds[i]);
                Point point = edge.viaPoints().get(i);
                DummyShape dummy = spec.dummyAt(i, options.dummy());
                dummies.add(new Node(dummyNodeIds[i], body(dummy, point), options.dummyMargin()));
            }
            List<Segment> segments = new ArrayList<>();
            for (int k = 0; k <= edge.viaPoints().size(); k++) {
                String preferred = edgeId.value() + "#" + k;
                String issued = issuer.issue(preferred);
                if (!issued.equals(preferred)) {
                    renamed.add("区間 " + preferred + " → " + issued);
                }
                EdgeId segmentId = new EdgeId(issued);
                segmentIds.put(new SegmentKey(edgeId, k), segmentId);
                // 区間 k の始点は元の接続点か必須点 k−1 の出発ポート、終点は必須点 k の到着ポートか元の接続点
                Endpoint from = k == 0 ? edge.source()
                        : departurePort(edge, k - 1, spec, spec.dummyAt(k - 1, options.dummy()), dummyNodeIds[k - 1]);
                Endpoint to = k == edge.viaPoints().size() ? edge.target()
                        : arrivalPort(edge, k, spec, spec.dummyAt(k, options.dummy()), dummyNodeIds[k]);
                segments.add(new Segment(k, edgeId, segmentId, new RouteRequest(segmentId, from, to),
                        k == edge.viaPoints().size() ? -1 : k));
            }
            segmentsByEdge.put(edgeId, List.copyOf(segments));
        }
        return new Plan(dummies, segmentsByEdge, segmentIds, dummyIds, renamed, endpointRejections);
    }

    /** 元の入力の始点と終点。AUTO は要求の両端、VIA は元の辺の両端 (必須点は含めない)。 */
    static List<Endpoint> endpointsOf(Input input) {
        if (input instanceof AutoInput auto) {
            return List.of(auto.request().source(), auto.request().target());
        }
        ViaEdge edge = ((ViaInput) input).spec().edge();
        return List.of(edge.source(), edge.target());
    }

    /**
     * 元の辺の端点を元の図形だけで検査する (09c-1)。既存の端点検査 ({@code EndpointValidator.validate}) を再利用する。
     * 索引 {@code nodesById} は元の図形の {@link Node} だけなので、仮想ノードや展開後の図形は含まれない。
     * そのため、元の図形にない ID への参照が、同名・同位置の仮想ノードに接続されて通ることはない。
     *
     * @param edgeId         元の辺 ID
     * @param source         始点なら true、終点なら false
     * @param endpoint       検査する端点
     * @param nodesById      元の図形の接続点を持てる図形を ID で引いたもの
     * @param originalShapes 元の図形。ノードが見つからないときに、接続できない禁止領域を指しているかの確認にだけ使う
     * @return 不正な場合だけ、元の辺 ID・端点・原因・理由。正しい場合は空
     */
    static Optional<EndpointRejection> endpointProblem(EdgeId edgeId, boolean source, Endpoint endpoint,
            Map<NodeId, Node> nodesById, List<? extends RoutingShape> originalShapes) {
        Optional<String> reason = EndpointValidator.validate(endpoint, nodesById, originalShapes);
        if (reason.isEmpty()) {
            return Optional.empty();
        }
        EndpointProblem problem;
        if (nodesById.containsKey(endpoint.nodeId())) {
            problem = EndpointProblem.OFF_EDGE;
        } else if (originalShapes.stream().anyMatch(shape -> shape instanceof Obstacle obstacle
                && obstacle.diagnosticId().equals(endpoint.nodeId().value()))) {
            problem = EndpointProblem.NOT_CONNECTABLE;
        } else {
            problem = EndpointProblem.UNDEFINED;
        }
        return Optional.of(new EndpointRejection(edgeId, source, endpoint, problem, reason.get()));
    }

    record SegmentOutcome(Segment segment, RouteResult routerResult, Polyline raw, String rawProblem,
            Polyline snapped, double rawStartDeviation, double rawEndDeviation) {

        boolean rawAvailable() {
            return raw != null;
        }

        /** 現行ルーターがこの区間をエッジ単位で拒否した理由。受理していれば空。 */
        Optional<String> routerRejection() {
            if (routerResult instanceof RouteResult.Failed failed) {
                return Optional.of(failed.kind() + ": " + failed.reason());
            }
            return Optional.empty();
        }
    }

    /**
     * 必須点での接合の記録。
     *
     * @param rawEndDeviation   前の区間の生の終点と必須点の距離
     * @param rawStartDeviation 次の区間の生の始点と必須点の距離
     * @param rawJointGap       前の区間の生の終点と次の区間の生の始点の距離
     * @param exactRawJoint     生の値で接合点が完全に一致したか
     * @param hitKind           連結後の経路上で必須点が頂点か線分途中か未通過か
     * @param hitArc            連結後の経路の始点からの道のり
     */
    record JointReport(int viaIndex, Point via, double rawEndDeviation, double rawStartDeviation, double rawJointGap,
            boolean exactRawJoint, HitKind hitKind, double hitArc) {
    }

    record EdgeReport(ViaSpec spec, List<SegmentOutcome> segments, Outcome outcome, Polyline joined,
            RouteConstraints.Violations reverify, ViaOrderChecker.Verdict order, Polyline rawMerged,
            ViaOrderChecker.Verdict orderOnRaw, List<JointReport> joints, double length) {

        boolean ok() {
            return outcome.status() == Status.OK;
        }
    }

    /**
     * 実行結果。
     *
     * @param viaEdges   元の VIA の辺ごとの詳細な報告。入力順。グラフ単位の失敗では {@link Status#GRAPH_FAILED} を置く
     *                   (調査用)。公開を想定した 1 辺 1 結果は {@code results}。端点が元の図形に解決しない VIA は
     *                   起動前の {@link Status#INVALID_ENDPOINT} (区間なし)
     * @param autoResults 他の AUTO の辺の結果。入力順。グラフ単位の失敗では空 (個別の結果はない)。端点が元の図形に
     *                   解決しない AUTO は {@code RouteResult.Failed (INVALID_ENDPOINT)} (09c-1)
     * @param results    元の AUTO・VIA ごとに 1 件の結果。入力順 (09b-3)。グラフが完了したときだけ作り、グラフ単位の
     *                   失敗では空。事前拒否された辺 (端点が解決しない辺を含む) も元の位置に返る。仮の区間や FIXED は含まない
     * @param plan       元の ID と内部 ID の対応表、仮想要素、区間 (09b-4)、端点が解決しなかった記録 (09c-1)。元の入力の
     *                   重複で拒否したときは呼び出しが例外で終わるので、ここでは空にならない
     * @param requests   ルーターに渡した要求。仮想要素と区間を含む内部のグラフ (09a-7 の確認用)
     */
    record RunResult(Options options, List<? extends RoutingShape> originalShapes, List<Input> inputs,
            List<ViaSpec> viaSpecs, List<RouteRequest> autoEdges, List<FixedRoute> fixedRoutes, List<EdgeReport> viaEdges,
            List<RouteResult> autoResults, List<ItemResult> results, RoutingResult graphResult, int processStarts,
            double buffer, long nanos, List<String> notes, List<RoutingRequest> requests, Plan plan) {

        /** 元の図形だけから計算した探索用バッファ。仮想要素が B を変えたかの比較用。 */
        double bufferOfOriginalShapes() {
            return ElkGraphMapper.shapeBufferDistance(originalShapes);
        }

        List<EdgeReport> okEdges() {
            return viaEdges.stream().filter(EdgeReport::ok).toList();
        }

        List<EdgeReport> failedEdges() {
            return viaEdges.stream().filter(e -> !e.ok()).toList();
        }

        boolean graphFailed() {
            return graphResult instanceof RoutingResult.Failed;
        }

        /** {@code results} を入力順に並べた記録用の文字列 (「V2:OK F1=Routed V3:INPUT_CONTRADICTION」)。 */
        String describeResults() {
            return results.stream().map(ItemResult::describe).collect(java.util.stream.Collectors.joining(" "));
        }
    }

    /** ELK の呼び出しを数え、渡されたグラフを取っておく。配線は本物のプロセスで行う。 */
    private static final class Recorder implements ElkLayoutInvoker {
        private final List<ElkNode> roots = new ArrayList<>();
        private final List<RoutingRequest> requests = new ArrayList<>();

        @Override
        public void layout(ElkNode root) {
            roots.add(root);
            ElkLayoutInvoker.DEFAULT.layout(root);
        }
    }

    /**
     * 候補 A を実行する。固定経路は渡さない。VIA を先頭に、AUTO を後に並べた入力列として扱う (09 の形式)。
     *
     * @see #runOrdered(List, List, List, Options, Duration)
     */
    static RunResult run(List<? extends RoutingShape> originalShapes, List<ViaSpec> viaSpecs,
            List<RouteRequest> autoEdges, Options options, Duration timeout) {
        return run(originalShapes, viaSpecs, autoEdges, List.of(), options, timeout);
    }

    /**
     * 候補 A を実行する。VIA を先頭に、AUTO を後に並べた入力列として扱う (09・09a の形式)。AUTO と VIA を
     * 交互に並べた元の順序を確かめるときは {@link #runOrdered} を使う。
     *
     * @param originalShapes 元の図形 (仮想要素を含まない)。再検証と B の比較に使う
     * @param viaSpecs       VIA の辺と、必須点ごとのポート方向・仮想要素
     * @param autoEdges      同じグラフで配線する他の AUTO の辺
     * @param fixedRoutes    固定経路 (FIXED)。配線には使われないが、要求にはそのまま渡す (ADR-0003 決定7)
     * @param options        仮想要素の形状・余白・モード・起動前検査
     * @param timeout        プロセス期限
     */
    static RunResult run(List<? extends RoutingShape> originalShapes, List<ViaSpec> viaSpecs,
            List<RouteRequest> autoEdges, List<FixedRoute> fixedRoutes, Options options, Duration timeout) {
        return runOrdered(originalShapes, toInputs(viaSpecs, autoEdges), fixedRoutes, options, timeout);
    }

    /**
     * 候補 A を実行する。VIA を先頭に、AUTO を後に並べた入力列として扱う。{@code decorator} で ELK の呼び出しを
     * 挟む (09a-7 の模擬応答。区間の欠落、プロセス異常、タイムアウト)。
     */
    static RunResult run(List<? extends RoutingShape> originalShapes, List<ViaSpec> viaSpecs,
            List<RouteRequest> autoEdges, List<FixedRoute> fixedRoutes, Options options, Duration timeout,
            UnaryOperator<ElkLayoutInvoker> decorator) {
        return runOrdered(originalShapes, toInputs(viaSpecs, autoEdges), fixedRoutes, options, timeout, decorator);
    }

    /** VIA を先頭に、AUTO を後に並べた入力列。 */
    private static List<Input> toInputs(List<ViaSpec> viaSpecs, List<RouteRequest> autoEdges) {
        List<Input> inputs = new ArrayList<>(viaSpecs.size() + autoEdges.size());
        for (ViaSpec spec : viaSpecs) {
            inputs.add(new ViaInput(spec));
        }
        for (RouteRequest auto : autoEdges) {
            inputs.add(new AutoInput(auto));
        }
        return List.copyOf(inputs);
    }

    /**
     * 候補 A を実行する (09b-3)。AUTO と VIA を混在させた順序付きの入力列を受け、結果を入力順で 1 件ずつ返す。
     *
     * @param originalShapes 元の図形 (仮想要素を含まない)。再検証と B の比較に使う
     * @param inputs         元の辺の列。AUTO と VIA の混在。この順序で結果を返す
     * @param fixedRoutes    固定経路 (FIXED)。配線には使われないが、要求にはそのまま渡す (ADR-0003 決定7)
     * @param options        仮想要素の形状・余白・モード・起動前検査
     * @param timeout        プロセス期限
     */
    static RunResult runOrdered(List<? extends RoutingShape> originalShapes, List<Input> inputs, List<FixedRoute> fixedRoutes,
            Options options, Duration timeout) {
        return runOrdered(originalShapes, inputs, fixedRoutes, options, timeout, UnaryOperator.identity());
    }

    /**
     * 候補 A を実行する (09b-3)。{@code decorator} で ELK の呼び出しを挟む (09a-7 の模擬応答。区間の欠落、
     * プロセス異常、タイムアウト)。引数は ELK のグラフを取っておく記録用の invoker で、戻り値の invoker が
     * ルーターに渡される。
     */
    static RunResult runOrdered(List<? extends RoutingShape> originalShapes, List<Input> inputs, List<FixedRoute> fixedRoutes,
            Options options, Duration timeout, UnaryOperator<ElkLayoutInvoker> decorator) {
        return run(originalShapes, inputs, fixedRoutes, options, timeout, decorator);
    }

    private static RunResult run(List<? extends RoutingShape> originalShapes, List<Input> inputs, List<FixedRoute> fixedRoutes,
            Options options, Duration timeout, UnaryOperator<ElkLayoutInvoker> decorator) {
        Objects.requireNonNull(originalShapes, "originalShapes");
        Objects.requireNonNull(decorator, "decorator");
        Objects.requireNonNull(inputs, "inputs");
        Objects.requireNonNull(fixedRoutes, "fixedRoutes");
        Objects.requireNonNull(options, "options");
        List<String> notes = new ArrayList<>();
        // 元の辺 ID と入力位置は、分割 (区間化) の前に確定する
        List<ViaSpec> viaSpecs = inputs.stream().filter(ViaInput.class::isInstance).map(i -> ((ViaInput) i).spec()).toList();
        List<RouteRequest> autoEdges = inputs.stream().filter(AutoInput.class::isInstance).map(i -> ((AutoInput) i).request()).toList();

        // 1. 起動前検査。方式未対応の仮想要素とピンの組合せ、第三者の禁止領域の内部にある必須点を、
        //    プロセスを起動する前に辺単位で拒否し、仮想要素ごとグラフから除外する (09a)。実ノードの規則は変えない
        Map<EdgeId, Outcome> rejected = new LinkedHashMap<>();
        if (options.preflight()) {
            for (ViaSpec spec : viaSpecs) {
                preflight(spec, options.dummy(), originalShapes).ifPresent(outcome -> rejected.put(spec.edge().edgeId(), outcome));
            }
        }
        if (!rejected.isEmpty()) {
            notes.add("起動前検査で除外した辺: " + rejected.keySet().stream().map(EdgeId::value).toList());
        }

        // 2. 元の ID と端点参照 ID を予約し、元の辺の端点を元の図形だけで検査し、仮想要素と区間を作る (09b-4、09c-1)。
        //    元の入力の重複はここで拒否する (例外)。事前拒否した辺の ID も予約する。生成 ID が元の ID や端点参照と
        //    衝突するときは内部で別名にし、対応表で戻す
        Plan plan = plan(originalShapes, inputs, fixedRoutes, options, rejected.keySet());
        if (!plan.renamed().isEmpty()) {
            notes.add("元の ID と衝突した内部 ID を別名にした: " + plan.renamed());
        }
        // 端点が元の図形に解決できない辺 (AUTO・VIA) も起動前に拒否する。その辺の仮想要素・区間はなく、送信しない。
        // 両端とも不正なら現行ルーターと同じく「始点 / 終点」を並べる。端点が解決しないことは必須点や仮想要素の不成立より
        // 基本的なので、1. の起動前検査が拒否していてもこちらの理由で返す (現行ルーターも端点を先に検査する)
        Map<EdgeId, List<EndpointRejection>> rejectionsByEdge = new LinkedHashMap<>();
        for (EndpointRejection rejection : plan.endpointRejections()) {
            rejectionsByEdge.computeIfAbsent(rejection.edgeId(), id -> new ArrayList<>()).add(rejection);
        }
        List<EdgeId> overridden = new ArrayList<>();
        for (Map.Entry<EdgeId, List<EndpointRejection>> entry : rejectionsByEdge.entrySet()) {
            if (rejected.containsKey(entry.getKey())) {
                overridden.add(entry.getKey());
            }
            String detail = entry.getValue().stream().map(EndpointRejection::describe)
                    .collect(java.util.stream.Collectors.joining(" / "));
            rejected.put(entry.getKey(), Outcome.beforeLaunch(Status.INVALID_ENDPOINT, detail));
        }
        if (!plan.endpointRejections().isEmpty()) {
            notes.add("端点が元の図形に解決できないため起動前に除外した辺: "
                    + rejectionsByEdge.entrySet().stream()
                    .map(e -> e.getKey().value() + " ← " + e.getValue().stream().map(EndpointRejection::describe).toList()).toList());
        }
        if (!overridden.isEmpty()) {
            notes.add("起動前検査の理由より端点の不成立を優先した辺: " + overridden.stream().map(EdgeId::value).toList());
        }
        List<ViaSpec> active = viaSpecs.stream().filter(spec -> !rejected.containsKey(spec.edge().edgeId())).toList();
        List<RouteRequest> routableAutos = autoEdges.stream().filter(auto -> !rejected.containsKey(auto.edgeId())).toList();
        Map<EdgeId, List<Segment>> segmentsByEdge = plan.segmentsByEdge();

        List<RoutingShape> shapes = new ArrayList<>(originalShapes);
        shapes.addAll(plan.dummies());

        // 3. 配線する。GRAPH は 1 回、INDEPENDENT は辺ごとに 1 回 (要求ごとに新規プロセス)。
        //    端点が解決しない AUTO は送らない。正常な辺は続行し、送信対象がなければ起動しない
        List<RouteRequest> allSegments = active.stream().flatMap(s -> segmentsByEdge.get(s.edge().edgeId()).stream())
                .map(Segment::request).toList();
        Recorder recorder = new Recorder();
        LibavoidEdgeRouter router = new LibavoidEdgeRouter(decorator.apply(recorder), timeout);
        long start = System.nanoTime();
        RoutingResult graphResult = null;
        RoutingResult.Failed graphFailure = null;
        // INDEPENDENT で単独の要求がグラフ単位で失敗した辺 (区間 ID または AUTO の辺 ID)
        Map<EdgeId, RoutingResult.Failed> edgeFailures = new LinkedHashMap<>();
        Map<EdgeId, RouteResult> results = new LinkedHashMap<>();
        if (options.mode() == Mode.GRAPH) {
            List<RouteRequest> edges = new ArrayList<>(routableAutos);
            edges.addAll(allSegments);
            if (edges.isEmpty()) {
                // 配線する辺がない (すべて起動前に除外された) ときは、ルーターに渡さず結果なしで完了 (起動 0 回)
                graphResult = new RoutingResult.Completed(List.of());
            } else {
            RoutingRequest request = new RoutingRequest(shapes, edges, fixedRoutes);
            recorder.requests.add(request);
            graphResult = router.route(request);
            if (graphResult instanceof RoutingResult.Completed completed) {
                for (RouteResult result : completed.results()) {
                    results.put(result.edgeId(), result);
                }
            } else {
                graphFailure = (RoutingResult.Failed) graphResult;
                notes.add("グラフ全体の失敗: " + graphResult);
            }
            }
        } else {
            List<RouteRequest> edges = new ArrayList<>(routableAutos);
            edges.addAll(allSegments);
            for (RouteRequest edge : edges) {
                RoutingRequest request = new RoutingRequest(shapes, List.of(edge), fixedRoutes);
                recorder.requests.add(request);
                RoutingResult each = router.route(request);
                if (each instanceof RoutingResult.Completed completed && completed.results().size() == 1) {
                    results.put(edge.edgeId(), completed.results().get(0));
                } else if (each instanceof RoutingResult.Failed failed) {
                    edgeFailures.put(edge.edgeId(), failed);
                } else {
                    notes.add(edge.edgeId() + " の単独配線が完了しなかった: " + each);
                }
            }
        }
        long nanos = System.nanoTime() - start;
        double buffer = recorder.roots.isEmpty() ? Double.NaN
                : recorder.roots.get(0).getProperty(LibavoidOptions.SHAPE_BUFFER_DISTANCE);

        // 4. 生の経路 (端点補正の前) を ELK のグラフから読む。補正が何を隠すかを記録するため
        Map<String, RawRoute> raws = readRawRoutes(recorder);

        // 5. 辺ごとに連結・再検証・通過順の判定。元の辺 ID で引ける写像に置く (順序はここでは決めない)
        List<RouteConstraints.ForbiddenArea> areas = RouteConstraints.forbiddenAreas(originalShapes);
        Map<EdgeId, EdgeReport> viaReports = new LinkedHashMap<>();
        for (ViaSpec spec : viaSpecs) {
            Outcome rejection = rejected.get(spec.edge().edgeId());
            if (rejection != null) {
                viaReports.put(spec.edge().edgeId(), new EdgeReport(spec, List.of(), rejection, null, null, null, null, null, List.of(), 0));
            } else {
                viaReports.put(spec.edge().edgeId(), joinAndVerify(spec, segmentsByEdge.get(spec.edge().edgeId()), results, raws, areas,
                        graphFailure, edgeFailures));
            }
        }
        // AUTO の結果。端点が解決しない AUTO は現行ルーターのエッジ単位の失敗と同じ形 (INVALID_ENDPOINT) で元の位置に返す
        // (09c-1)。グラフ単位の失敗では個別の結果を返さず、「結果なし」を理由にした制約違反も作らない (ADR-0002 決定5)
        Map<EdgeId, RouteResult> autoById = new LinkedHashMap<>();
        for (RouteRequest auto : autoEdges) {
            Outcome rejection = rejected.get(auto.edgeId());
            if (rejection != null) {
                autoById.put(auto.edgeId(), new RouteResult.Failed(auto.edgeId(), RouteFailureKind.INVALID_ENDPOINT, rejection.detail()));
            } else {
                RouteResult result = results.get(auto.edgeId());
                if (result != null) {
                    autoById.put(auto.edgeId(), result);
                }
            }
        }
        List<EdgeReport> viaEdges = viaSpecs.stream().map(spec -> viaReports.get(spec.edge().edgeId())).toList();
        List<RouteResult> autoResults = autoEdges.stream().map(auto -> autoById.get(auto.edgeId())).filter(Objects::nonNull).toList();

        // 6. 元の列をたどって結果を組み立てる。グラフ全体の失敗、または結果のない辺があるときは個別の結果を返さない
        //    (ADR-0002 決定5)。事前拒否とプロセス失敗が同時に起きたときも、全体の失敗だけを返す
        boolean complete = graphFailure == null && allInputsHaveResults(inputs, viaReports, autoById);
        List<ItemResult> itemResults = complete ? assemble(inputs, viaReports, autoById) : List.of();
        if (!complete && graphFailure != null && !rejected.isEmpty()) {
            notes.add("起動前拒否 " + rejected.keySet().stream().map(EdgeId::value).toList() + " とグラフ全体の失敗が同時に起きた。個別の結果は返さない");
        }
        return new RunResult(options, originalShapes, inputs, viaSpecs, autoEdges, fixedRoutes, viaEdges, List.copyOf(autoResults),
                List.copyOf(itemResults), graphResult, recorder.roots.size(), buffer, nanos, List.copyOf(notes),
                List.copyOf(recorder.requests), plan);
    }

    /** 元の入力のすべてに結果があるか (VIA は報告、AUTO はルーターの結果)。 */
    private static boolean allInputsHaveResults(List<Input> inputs, Map<EdgeId, EdgeReport> viaReports,
            Map<EdgeId, RouteResult> autoById) {
        for (Input input : inputs) {
            if (input instanceof ViaInput via && !viaReports.containsKey(via.edgeId())) {
                return false;
            }
            if (input instanceof AutoInput auto && !autoById.containsKey(auto.edgeId())) {
                return false;
            }
        }
        return true;
    }

    /**
     * 元の入力の列をたどって 1 辺 1 結果を組み立てる (09b-3)。写像の順序 (ルーターの返却順、VIA の区間化・事前除外の
     * 順、報告の分類順) には依存しない。仮の区間や FIXED は含まない。結果のない入力があるときは例外。
     */
    static List<ItemResult> assemble(List<Input> inputs, Map<EdgeId, EdgeReport> viaReports,
            Map<EdgeId, RouteResult> autoById) {
        List<ItemResult> results = new ArrayList<>(inputs.size());
        for (Input input : inputs) {
            if (input instanceof ViaInput via) {
                EdgeReport report = viaReports.get(via.edgeId());
                if (report == null) {
                    throw new IllegalArgumentException("VIA " + via.edgeId().value() + " の結果がない");
                }
                results.add(new ItemResult(input, report, null));
            } else {
                AutoInput auto = (AutoInput) input;
                RouteResult result = autoById.get(auto.edgeId());
                if (result == null) {
                    throw new IllegalArgumentException("AUTO " + auto.edgeId().value() + " の結果がない");
                }
                results.add(new ItemResult(input, null, result));
            }
        }
        return List.copyOf(results);
    }

    /**
     * 起動前検査 (09a)。プロセスを起動する前に判別できる不成立を辺単位で返す。なければ空。
     * 仮想要素だけに適用し、実ノードのポートの規則は変えない。
     */
    static Optional<Outcome> preflight(ViaSpec spec, DummyShape defaultDummy, List<? extends RoutingShape> originalShapes) {
        ViaEdge edge = spec.edge();
        for (int i = 0; i < edge.viaPoints().size(); i++) {
            DummyShape dummy = spec.dummyAt(i, defaultDummy);
            PortSides sides = spec.sides().get(i);
            Optional<String> unsupported = unsupportedDummy(dummy, sides);
            if (unsupported.isPresent()) {
                return Optional.of(Outcome.beforeLaunch(Status.UNSUPPORTED_DUMMY,
                        "必須点 " + i + " " + edge.viaPoints().get(i) + " の仮想要素 " + dummy.label() + " と "
                                + ViaCandidateA.describeSides(List.of(sides)) + " は方式の対象外: " + unsupported.get()));
            }
        }
        return inputContradiction(edge, originalShapes)
                .map(reason -> Outcome.beforeLaunch(Status.INPUT_CONTRADICTION, reason));
    }

    /**
     * 方式未対応の仮想要素とポート方向の組合せ (09 V01、V01b)。server はピンを「ポート中心 ÷ ノードの幅/高さ」の
     * 比率で置くので、幅 0 の NORTH/SOUTH、高さ 0 の WEST/EAST は 0/0 = NaN になり、探索が異常終了する。
     */
    static Optional<String> unsupportedDummy(DummyShape dummy, PortSides sides) {
        if (dummy.width() == 0 && dummy.height() == 0) {
            return Optional.of("幅・高さ 0 にはピンを置けない (NaN)");
        }
        if (dummy.width() == 0 && (sides.arrival() == Side.NORTH || sides.arrival() == Side.SOUTH
                || sides.departure() == Side.NORTH || sides.departure() == Side.SOUTH)) {
            return Optional.of("幅 0 の NORTH/SOUTH のピンは NaN");
        }
        if (dummy.height() == 0 && (sides.arrival() == Side.WEST || sides.arrival() == Side.EAST
                || sides.departure() == Side.WEST || sides.departure() == Side.EAST)) {
            return Optional.of("高さ 0 の WEST/EAST のピンは NaN");
        }
        return Optional.empty();
    }

    /** ELK のグラフから読んだ生の経路。セクションがなければ空。座標が有限でなければ問題。 */
    private record RawRoute(Polyline route, String problem) {
        static final RawRoute MISSING = new RawRoute(null, "セクションがない");
    }

    private static Map<String, RawRoute> readRawRoutes(Recorder recorder) {
        Map<String, RawRoute> raws = new LinkedHashMap<>();
        for (ElkNode root : recorder.roots) {
            for (ElkEdge edge : root.getContainedEdges()) {
                String id = edge.getIdentifier();
                if (raws.containsKey(id)) {
                    continue; // INDEPENDENT モードで同じ ID が複数のグラフに現れることはないが、最初のものを使う
                }
                if (edge.getSections().isEmpty()) {
                    raws.put(id, RawRoute.MISSING);
                    continue;
                }
                try {
                    raws.put(id, new RawRoute(ElkGraphMapper.readRoute(edge, LibavoidEdgeRouter.COORDINATE_OFFSET)
                            instanceof ElkGraphMapper.RouteRead.Present present ? present.route() : null, null));
                } catch (IllegalArgumentException nonFinite) {
                    raws.put(id, new RawRoute(null, "有限でない座標: " + nonFinite.getMessage()));
                }
            }
        }
        return raws;
    }

    private static EdgeReport joinAndVerify(ViaSpec spec, List<Segment> segments, Map<EdgeId, RouteResult> results,
            Map<String, RawRoute> raws, List<RouteConstraints.ForbiddenArea> areas, RoutingResult.Failed graphFailure,
            Map<EdgeId, RoutingResult.Failed> edgeFailures) {
        ViaEdge edge = spec.edge();
        // グラフ単位の失敗。個別の結果はないので、元の分類をそのまま返し、「応答欠落」や制約違反にはしない (09a-7)
        if (graphFailure != null) {
            return new EdgeReport(spec, List.of(), new Outcome(Status.GRAPH_FAILED, graphFailure.kind() + ": " + graphFailure.reason()),
                    null, null, null, null, null, List.of(), 0);
        }
        for (Segment segment : segments) {
            RoutingResult.Failed failed = edgeFailures.get(segment.segmentId());
            if (failed != null) {
                return new EdgeReport(spec, List.of(), new Outcome(Status.GRAPH_FAILED,
                        "区間 " + segment.label() + " の単独配線がグラフ単位で失敗: " + failed.kind() + ": " + failed.reason()),
                        null, null, null, null, null, List.of(), 0);
            }
        }
        List<SegmentOutcome> outcomes = new ArrayList<>();
        Outcome failure = null;
        for (Segment segment : segments) {
            RouteResult routerResult = results.get(segment.segmentId());
            RawRoute rawRoute = raws.get(segment.segmentId().value());
            if (rawRoute == null || rawRoute.route() == null) {
                outcomes.add(new SegmentOutcome(segment, routerResult, null, rawRoute == null ? "応答に区間がない" : rawRoute.problem(),
                        null, Double.NaN, Double.NaN));
                if (failure == null) {
                    boolean nonFinite = rawRoute != null && rawRoute.problem() != null && rawRoute.problem().contains("有限でない");
                    failure = new Outcome(nonFinite ? Status.NON_FINITE : Status.MISSING_RAW,
                            "区間 " + segment.label() + ": " + (rawRoute == null ? "応答に区間がない" : rawRoute.problem())
                                    + routerRejection(routerResult));
                }
                continue;
            }
            Polyline raw = rawRoute.route();
            // 端点補正は現行ルーターと同じ規則 (RouteValidator.snapEndpoints、許容 1e-6)。区間の両端 (= 必須点を含む) に適用する。
            // 適用前の生のずれは rawStartDeviation / rawEndDeviation に残す
            Polyline snapped;
            try {
                snapped = RouteValidator.snapEndpoints(segment.request(), raw);
            } catch (IllegalArgumentException invalid) {
                outcomes.add(new SegmentOutcome(segment, routerResult, raw, "補正後の点列が不正: " + invalid.getMessage(), null,
                        deviation(raw.start(), segment.request().source().position()), deviation(raw.end(), segment.request().target().position())));
                if (failure == null) {
                    failure = new Outcome(Status.MISSING_RAW, "区間 " + segment.label() + ": 補正後の点列が不正");
                }
                continue;
            }
            outcomes.add(new SegmentOutcome(segment, routerResult, raw, null, snapped,
                    deviation(raw.start(), segment.request().source().position()), deviation(raw.end(), segment.request().target().position())));
        }
        if (failure != null) {
            return new EdgeReport(spec, List.copyOf(outcomes), failure, null, null, null, null, null, List.of(), 0);
        }

        // 生の値での接合。すべての接合点が完全に一致したときだけ生のまま連結できる
        Polyline rawMerged = mergeRaw(outcomes);
        ViaOrderChecker.Verdict orderOnRaw = rawMerged == null ? null : ViaOrderChecker.check(rawMerged, edge.viaPoints());

        // 空区間・逆転・非直交の検出 (補正後の点列で)
        for (SegmentOutcome outcome : outcomes) {
            Polyline snapped = outcome.snapped();
            RouteRequest request = outcome.segment().request();
            if (snapped.points().stream().allMatch(p -> samePoint(p, snapped.start()))) {
                return report(spec, outcomes, new Outcome(Status.EMPTY_SEGMENT, "区間 " + outcome.segment().label()
                        + " に長さ 0 でない区間がない"), null, null, rawMerged, orderOnRaw, List.of());
            }
            if (!request.source().matches(snapped.start()) || !request.target().matches(snapped.end())) {
                return report(spec, outcomes, new Outcome(Status.ENDPOINT_MISMATCH, "区間 " + outcome.segment().label()
                        + " の端点が接続点に一致しない (始点 " + snapped.start() + " ≠ " + request.source().position()
                        + ", 終点 " + snapped.end() + " ≠ " + request.target().position() + ")"), null, null, rawMerged, orderOnRaw, List.of());
            }
            if (!outcome.raw().isOrthogonal() || !snapped.isOrthogonal()) {
                return report(spec, outcomes, new Outcome(Status.NON_ORTHOGONAL, "区間 " + outcome.segment().label()
                        + " が水平・垂直でない: " + snapped.points()), null, null, rawMerged, orderOnRaw, List.of());
            }
        }

        // 連結。接合点の二重表現だけをまとめ、意味のある中間点は保つ
        List<Point> points = new ArrayList<>(outcomes.get(0).snapped().points());
        List<JointReport> joints = new ArrayList<>();
        for (int k = 1; k < outcomes.size(); k++) {
            Point previousEnd = points.get(points.size() - 1);
            Point start = outcomes.get(k).snapped().start();
            int viaIndex = k - 1;
            Point via = edge.viaPoints().get(viaIndex);
            SegmentOutcome before = outcomes.get(k - 1);
            SegmentOutcome after = outcomes.get(k);
            boolean rawExact = samePoint(before.raw().end(), after.raw().start());
            double gap = deviation(before.raw().end(), after.raw().start());
            joints.add(new JointReport(viaIndex, via, before.rawEndDeviation(), after.rawStartDeviation(), gap, rawExact,
                    HitKind.NOT_FOUND, Double.NaN));
            if (!samePoint(previousEnd, start)) {
                // 離れた区間を線で補完しない
                return report(spec, outcomes, new Outcome(Status.JOINT_MISMATCH, "必須点 " + viaIndex + " " + via + " で区間 "
                        + before.segment().label() + " の終点 " + previousEnd + " と区間 " + after.segment().label()
                        + " の始点 " + start + " が一致しない (生のずれ: 終点 " + before.rawEndDeviation() + ", 始点 "
                        + after.rawStartDeviation() + ", 隔たり " + gap + ")"), null, null, rawMerged, orderOnRaw, joints);
            }
            points.addAll(outcomes.get(k).snapped().points().subList(1, outcomes.get(k).snapped().points().size()));
        }
        Polyline joined = new Polyline(points);

        // 元の図形 (仮想要素を除く) と元の両端で再検証
        RouteRequest original = new RouteRequest(edge.edgeId(), edge.source(), edge.target());
        RouteConstraints.Violations violations = RouteConstraints.check(original, joined, areas);
        ViaOrderChecker.Verdict order = ViaOrderChecker.check(joined, edge.viaPoints());
        // 接合点の分類を確定する
        List<JointReport> classified = new ArrayList<>(joints.size());
        for (JointReport joint : joints) {
            var hit = order.hits().get(joint.viaIndex());
            classified.add(new JointReport(joint.viaIndex(), joint.via(), joint.rawEndDeviation(), joint.rawStartDeviation(),
                    joint.rawJointGap(), joint.exactRawJoint(), hit.kind(), hit.arcPosition()));
        }
        if (!violations.isEmpty()) {
            Optional<String> contradiction = inputContradiction(edge, originalShapesOf(areas));
            Status status = contradiction.isPresent() ? Status.INPUT_CONTRADICTION : Status.REVERIFY_FAILED;
            return report(spec, outcomes, new Outcome(status, (contradiction.isPresent() ? contradiction.get() + " / " : "") + describe(violations)),
                    joined, violations, rawMerged, orderOnRaw, classified);
        }
        if (!order.passed()) {
            return report(spec, outcomes, new Outcome(Status.VIA_ORDER_FAILED, "未通過の必須点 " + order.missing()), joined, violations, rawMerged, orderOnRaw, classified);
        }
        EdgeReport ok = report(spec, outcomes, Outcome.OK, joined, violations, rawMerged, orderOnRaw, classified);
        return new EdgeReport(ok.spec(), ok.segments(), ok.outcome(), ok.joined(), ok.reverify(), order, ok.rawMerged(), ok.orderOnRaw(),
                ok.joints(), ok.length());
    }

    private static EdgeReport report(ViaSpec spec, List<SegmentOutcome> outcomes, Outcome outcome, Polyline joined,
            RouteConstraints.Violations violations, Polyline rawMerged, ViaOrderChecker.Verdict orderOnRaw, List<JointReport> joints) {
        ViaOrderChecker.Verdict order = joined == null ? null : ViaOrderChecker.check(joined, spec.edge().viaPoints());
        double length = joined == null ? 0 : length(joined);
        return new EdgeReport(spec, outcomes, outcome, joined, violations, order, rawMerged, orderOnRaw, List.copyOf(joints), length);
    }

    /** 生の区間を連結できるのは、すべての接合点が完全に一致するときだけ。そうでなければ空。 */
    private static Polyline mergeRaw(List<SegmentOutcome> outcomes) {
        List<Point> points = new ArrayList<>(outcomes.get(0).raw().points());
        for (int k = 1; k < outcomes.size(); k++) {
            Point start = outcomes.get(k).raw().start();
            if (!samePoint(points.get(points.size() - 1), start)) {
                return null;
            }
            points.addAll(outcomes.get(k).raw().points().subList(1, outcomes.get(k).raw().points().size()));
        }
        return new Polyline(points);
    }

    private static String routerRejection(RouteResult result) {
        if (result instanceof RouteResult.Failed failed) {
            return " (現行ルーターの判定: " + failed.kind() + ": " + failed.reason() + ")";
        }
        return "";
    }

    private static String describe(RouteConstraints.Violations violations) {
        List<String> parts = new ArrayList<>();
        if (!violations.crossedIds().isEmpty()) {
            parts.add("経路が障害物の内部を通る: " + violations.crossedIds());
        }
        for (RouteConstraints.DirectionViolation direction : violations.directions()) {
            parts.add(direction.end() + " は " + direction.expected() + " のはずが " + direction.actual());
        }
        if (violations.noEffectiveSegment()) {
            parts.add("長さ 0 でない区間がない");
        }
        return String.join(" / ", parts);
    }

    private static List<RoutingShape> originalShapesOf(List<RouteConstraints.ForbiddenArea> areas) {
        List<RoutingShape> shapes = new ArrayList<>(areas.size());
        for (RouteConstraints.ForbiddenArea area : areas) {
            shapes.add(area.shape());
        }
        return shapes;
    }

    /**
     * 入力上の矛盾 (計画 §4)。必須点が、辺の両端のノード以外の図形の禁止領域 (本体 + 余白) の内部にあれば、
     * その点を通る経路は PDK の制約を満たせない (境界上は許容)。両端のノードの帯は出口規則で決まるので、ここでは
     * 判定しない (V07 の (102,110) は帯の中でも直進すれば通過できる)。
     */
    static Optional<String> inputContradiction(ViaEdge edge, List<? extends RoutingShape> shapes) {
        for (RoutingShape shape : shapes) {
            boolean own = shape instanceof Node node
                    && (node.id().equals(edge.source().nodeId()) || node.id().equals(edge.target().nodeId()));
            if (own) {
                continue;
            }
            Rect forbidden = shape.forbidden();
            for (int i = 0; i < edge.viaPoints().size(); i++) {
                Point via = edge.viaPoints().get(i);
                if (via.x() > forbidden.x() && via.x() < forbidden.right()
                        && via.y() > forbidden.y() && via.y() < forbidden.bottom()) {
                    return Optional.of("必須点 " + i + " " + via + " が図形 " + shape.diagnosticId()
                            + " の禁止領域 " + forbidden + " の内部にある");
                }
            }
        }
        return Optional.empty();
    }

    static double length(Polyline route) {
        double total = 0;
        for (var segment : route.segments()) {
            total += Math.hypot(segment.to().x() - segment.from().x(), segment.to().y() - segment.from().y());
        }
        return total;
    }

    /** {@code a} と {@code b} が座標として一致するか。許容値なし。 */
    static boolean samePoint(Point a, Point b) {
        return a.x() == b.x() && a.y() == b.y();
    }

    static double deviation(Point actual, Point requested) {
        return Math.hypot(actual.x() - requested.x(), actual.y() - requested.y());
    }

    /** 仮想要素の本体。中心を必須点に置く。 */
    static Rect body(DummyShape dummy, Point via) {
        return new Rect(via.x() - dummy.width() / 2, via.y() - dummy.height() / 2, dummy.width(), dummy.height());
    }

    /** 仮想要素の {@code side} 側のポートの位置。本体のその辺の中心 (0 寸法の軸では必須点そのもの)。 */
    static Point portPosition(DummyShape dummy, Point via, Side side) {
        return switch (side) {
            case NORTH -> new Point(via.x(), via.y() - dummy.height() / 2);
            case SOUTH -> new Point(via.x(), via.y() + dummy.height() / 2);
            case WEST -> new Point(via.x() - dummy.width() / 2, via.y());
            case EAST -> new Point(via.x() + dummy.width() / 2, via.y());
        };
    }

    /** 到着ポート。{@code dummyNodeId} は発行済みの仮想要素の ID (別名のときがある)。 */
    private static Endpoint arrivalPort(ViaEdge edge, int viaIndex, ViaSpec spec, DummyShape dummy, NodeId dummyNodeId) {
        Point via = edge.viaPoints().get(viaIndex);
        return new Endpoint(dummyNodeId, portPosition(dummy, via, spec.sides().get(viaIndex).arrival()),
                spec.sides().get(viaIndex).arrival());
    }

    /** 出発ポート。{@code dummyNodeId} は発行済みの仮想要素の ID (別名のときがある)。 */
    private static Endpoint departurePort(ViaEdge edge, int viaIndex, ViaSpec spec, DummyShape dummy, NodeId dummyNodeId) {
        Point via = edge.viaPoints().get(viaIndex);
        return new Endpoint(dummyNodeId, portPosition(dummy, via, spec.sides().get(viaIndex).departure()),
                spec.sides().get(viaIndex).departure());
    }

    /** 仮想要素の既定の内部 ID。{@code __via__{辺 ID}#{通過点番号}}。元の ID と衝突するときは {@link IdIssuer} が別名にする。 */
    static NodeId dummyNodeId(ViaEdge edge, int viaIndex) {
        return new NodeId("__via__" + edge.edgeId().value() + "#" + viaIndex);
    }

    /** 到着側は前の点の方向を向く辺、出発側は次の点の方向を向く辺。入力 (始点・必須点・終点) だけから決める。 */
    static List<PortSides> heuristicSides(ViaEdge edge) {
        List<Point> points = edge.waypoints();
        List<PortSides> sides = new ArrayList<>();
        for (int i = 1; i < points.size() - 1; i++) {
            sides.add(new PortSides(facing(points.get(i), points.get(i - 1)), facing(points.get(i), points.get(i + 1))));
        }
        return List.copyOf(sides);
    }

    /** {@code from} から見て {@code to} がある方向。成分の大きい軸。等しければ水平を優先。 */
    static Side facing(Point from, Point to) {
        double dx = to.x() - from.x();
        double dy = to.y() - from.y();
        if (Math.abs(dx) >= Math.abs(dy)) {
            return dx > 0 ? Side.EAST : Side.WEST;
        }
        return dy > 0 ? Side.SOUTH : Side.NORTH;
    }

    /** 対向ポートの 4 方向。進行方向 (西から来て東へ、…)。全探索の列挙順でもある (同点時の優先順)。 */
    static final List<PortSides> THROUGH_DIRECTIONS = List.of(
            new PortSides(Side.WEST, Side.EAST), new PortSides(Side.EAST, Side.WEST),
            new PortSides(Side.NORTH, Side.SOUTH), new PortSides(Side.SOUTH, Side.NORTH));

    /** 対向ポートの方向に使える仮想要素。W/E なら縦線 (幅 0)、N/S なら横線 (高さ 0)。 */
    static DummyShape lineFor(PortSides sides) {
        boolean horizontalPins = sides.arrival() == Side.WEST || sides.arrival() == Side.EAST;
        return horizontalPins ? DummyShape.VERTICAL_LINE : DummyShape.HORIZONTAL_LINE;
    }

    /**
     * 主軸規則 (09a-4 の 2)。前後の点を結ぶ変位 (次の点 − 前の点) の主軸と符号から、対向ポート 4 方向の一つを
     * 選ぶ。入力 (始点・必須点・終点) だけから決まり、常に直進になる。同値は水平を優先する ({@link #facing} と同じ)。
     * 変位が 0 の軸は選ばない。両軸とも 0 (前後の点が同じ) なら到着方向 (前の点 → 必須点) に直進し、それも 0 なら
     * 西 → 東に固定する。必須点そのものが折れ点とは断定しない (折れは点の外で起きる)。
     */
    static List<PortSides> axisSides(ViaEdge edge) {
        List<Point> points = edge.waypoints();
        List<PortSides> sides = new ArrayList<>();
        for (int i = 1; i < points.size() - 1; i++) {
            Point via = points.get(i);
            double dx = points.get(i + 1).x() - points.get(i - 1).x();
            double dy = points.get(i + 1).y() - points.get(i - 1).y();
            if (dx == 0 && dy == 0) {
                dx = via.x() - points.get(i - 1).x();
                dy = via.y() - points.get(i - 1).y();
            }
            Side departure;
            if (Math.abs(dx) >= Math.abs(dy) && dx != 0) {
                departure = dx > 0 ? Side.EAST : Side.WEST;
            } else if (dy != 0) {
                departure = dy > 0 ? Side.SOUTH : Side.NORTH;
            } else {
                departure = Side.EAST;
            }
            sides.add(through(departure));
        }
        return List.copyOf(sides);
    }

    /** {@code departure} の方向に直進する対向ポート。 */
    static PortSides through(Side departure) {
        return new PortSides(opposite(departure), departure);
    }

    /** 必須点での方向の分類。直進 (対向)、同じ側への折り返し、直交する辺 (折れ)。 */
    enum SidePattern { THROUGH, FOLDBACK, BEND }

    static SidePattern pattern(PortSides sides) {
        if (sides.arrival() == sides.departure()) {
            return SidePattern.FOLDBACK;
        }
        return opposite(sides.arrival()) == sides.departure() ? SidePattern.THROUGH : SidePattern.BEND;
    }

    /** 方向の分類を文字列にする (T = 直進、F = 折り返し、B = 折れ)。 */
    static String patterns(List<PortSides> sides) {
        StringBuilder sb = new StringBuilder();
        for (PortSides portSides : sides) {
            sb.append(switch (pattern(portSides)) {
                case THROUGH -> 'T';
                case FOLDBACK -> 'F';
                case BEND -> 'B';
            });
        }
        return sb.toString();
    }

    /** 必須点 {@code n} 個について、対向ポート 4 方向の組合せをすべて列挙する (4^n 通り、辞書順)。 */
    static List<List<PortSides>> throughCombinations(int viaCount) {
        List<List<PortSides>> combos = new ArrayList<>();
        combos.add(List.of());
        for (int i = 0; i < viaCount; i++) {
            List<List<PortSides>> next = new ArrayList<>();
            for (List<PortSides> combo : combos) {
                for (PortSides direction : THROUGH_DIRECTIONS) {
                    List<PortSides> extended = new ArrayList<>(combo);
                    extended.add(direction);
                    next.add(List.copyOf(extended));
                }
            }
            combos = next;
        }
        return List.copyOf(combos);
    }

    /**
     * 既知の経路 ({@code baseline}) 上にある必須点でのポート方向。その点を通る区間の向きから決める。
     * 経路を知ったうえでの指定になり、入力だけからは決まらない (計画 09-3)。判定器と同じ照合
     * ({@link ViaOrderChecker#alongOn}) を使い、共通頂点では前の区間の終点として数え、出発側は次の長さ 0 でない
     * 区間の向きにする。始点・終点との一致は方向が定まらないので例外。
     */
    static PortSides sidesFromBaselineRoute(Polyline baseline, Point via) {
        List<io.github.tsuyoshioiwa.pdk.geometry.Segment> segments = baseline.segments();
        for (int i = 0; i < segments.size(); i++) {
            io.github.tsuyoshioiwa.pdk.geometry.Segment segment = segments.get(i);
            if (ViaOrderChecker.alongOn(segment, via) == null) {
                continue; // 長さ 0 の区間、または点が区間上にない
            }
            Side forward = direction(segment);
            if (samePoint(via, segment.to())) {
                Side outgoing = directionOfNext(segments, i);
                if (outgoing == null) {
                    throw new IllegalArgumentException("必須点 " + via + " は経路の終点と一致するので出発方向がない");
                }
                return new PortSides(opposite(forward), outgoing);
            }
            if (samePoint(via, segment.from())) {
                throw new IllegalArgumentException("必須点 " + via + " は経路の始点と一致するので到着方向がない");
            }
            return new PortSides(opposite(forward), forward);
        }
        throw new IllegalArgumentException("必須点 " + via + " は経路上にない");
    }

    /** {@code index} の次の長さ 0 でない区間の向き。なければ空 (null)。 */
    private static Side directionOfNext(List<io.github.tsuyoshioiwa.pdk.geometry.Segment> segments, int index) {
        for (int j = index + 1; j < segments.size(); j++) {
            io.github.tsuyoshioiwa.pdk.geometry.Segment next = segments.get(j);
            if (!samePoint(next.from(), next.to())) {
                return direction(next);
            }
        }
        return null;
    }

    private static Side direction(io.github.tsuyoshioiwa.pdk.geometry.Segment segment) {
        return facing(segment.from(), segment.to());
    }

    private static Side opposite(Side side) {
        return switch (side) {
            case NORTH -> Side.SOUTH;
            case EAST -> Side.WEST;
            case SOUTH -> Side.NORTH;
            case WEST -> Side.EAST;
        };
    }

    /** 必須点 {@code n} 個について、到着側・出発側の 4×4 の組み合わせをすべて列挙する (16^n 通り)。 */
    static List<List<PortSides>> allCombinations(int viaCount) {
        if (viaCount == 0) {
            return List.of();
        }
        List<List<PortSides>> combos = new ArrayList<>();
        combos.add(List.of());
        for (int i = 0; i < viaCount; i++) {
            List<List<PortSides>> next = new ArrayList<>();
            for (List<PortSides> combo : combos) {
                for (Side arrival : Side.values()) {
                    for (Side departure : Side.values()) {
                        List<PortSides> extended = new ArrayList<>(combo);
                        extended.add(new PortSides(arrival, departure));
                        next.add(List.copyOf(extended));
                    }
                }
            }
            combos = next;
        }
        return List.copyOf(combos);
    }

    static String describeSides(List<PortSides> sides) {
        StringBuilder sb = new StringBuilder();
        for (PortSides portSides : sides) {
            if (!sb.isEmpty()) {
                sb.append(',');
            }
            sb.append(portSides.arrival().name().charAt(0)).append('>').append(portSides.departure().name().charAt(0));
        }
        return sb.toString();
    }

    static String describePoints(Polyline route) {
        if (route == null) {
            return "なし";
        }
        StringBuilder sb = new StringBuilder();
        for (Point point : route.points()) {
            if (!sb.isEmpty()) {
                sb.append(" → ");
            }
            sb.append('(').append(point.x()).append(", ").append(point.y()).append(')');
        }
        return sb.toString();
    }

    static RoutingFailureKind kindOf(RoutingResult result) {
        return result instanceof RoutingResult.Failed failed ? failed.kind() : null;
    }
}
