package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.application.RoutingPlan.FixedGroup;
import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.layout.ConnectionPoint;
import io.github.tsuyoshioiwa.pdk.layout.EdgeSpec;
import io.github.tsuyoshioiwa.pdk.layout.PlacedEdge;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.validation.FixedEdge;
import io.github.tsuyoshioiwa.pdk.validation.FixedEnd;
import io.github.tsuyoshioiwa.pdk.validation.FixedRouteValidator;
import io.github.tsuyoshioiwa.pdk.validation.FixedRouteValidator.Request;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * FIXED 検査のゲート。配線計画の FIXED のグループを {@link FixedRouteValidator} で検査し、診断を
 * {@link BuildDiagnostic} に変換し、ERROR があれば探索 (AUTO・VIA の配線) へ進まない (ADR-0020 決定3、
 * ADR-0022 決定2 の工程 4 と決定4、ADR-0023 決定1)。
 *
 * <p><b>経路の組み立て。</b>固定経路は {@link PlacedEdge} の両端の接続点と絶対点列から「始点 → 折れ点 → 終点」の
 * 順に組む。{@code PlacedEdge.points()} は折れ点だけで始点・終点を含まない (FIXED では全折れ点) ので、接続点の
 * 位置を先頭と末尾に 1 回ずつ加える。折れ点を削除・並べ替え・補正せず、端点を二重に挿入しない (折れ点のない FIXED
 * は 2 点になる)。始点・終点は接続点そのものなので、固定経路の始点・終点が接続点に一致しない
 * ({@code FIXED_ROUTE_ENDPOINT_MISMATCH}) はこの経路の組み立てでは起こらない。
 *
 * <p><b>端の接続情報。</b>{@link FixedEnd} には、配置で解決した向き ({@code ConnectionPoint.side()} を持つ
 * {@link Endpoint}) と、解決済みモデルにある明示方向の有無を区別して渡す。明示の有無は辺 ID で対応付けた
 * {@link EdgeSpec} の {@code sourceSide()} / {@code targetSide()} が null かどうかで決め、明示があれば
 * {@link FixedEnd#explicit(Endpoint, Side)}、なければ {@link FixedEnd#unspecified(Endpoint)} にする。
 * 明示方向と解決済みの辺が違っても書き換えない (ADR-0010 決定1。角の接続点の判定は検査が行う)。
 *
 * <p><b>要求の分け方。</b>{@link Request} は障害物集合 ({@link FixedGroup}) ごとに 1 つ作る。異なる集合の FIXED を
 * 1 つの禁止領域表で検査しない (ADR-0020 決定3)。同じ集合の FIXED は 1 つの要求にまとめるので、禁止領域と
 * ノードの表はグループごとに 1 回だけ作られる。{@code nodes} は {@link FixedGroup#nodes()} (true の障害物と
 * false の接続対象) をそのまま渡し、辺は {@link FixedGroup#edges()} の順 (辺 ID の辞書順) に渡す。
 *
 * <p><b>診断とゲート。</b>すべての FIXED のグループを検査し終えてから、すべての診断を
 * {@link Diagnostics#fromValidation(List)} で {@link Phase#FIXED_VALIDATION} に変換する (重大度は引き継ぎ、侵入の
 * 警告は WARNING のまま)。グループごとに止めず、ERROR がある辺も検査を続ける。ERROR が 1 件でもあれば
 * {@link FixedGateResult#proceeds()} は {@code false} で、確定経路は返さない。警告だけなら元の点列を変えずに
 * {@link FixedGateResult#routes()} に入れる。FIXED がなければ診断なしで素通りし、FIXED だけの図で検査が成功
 * すれば探索なしで全 FIXED の経路を返す。
 *
 * <p><b>例外は呼び出し側の誤りだけ。</b>null、空白の図 ID、FIXED の辺に対応する {@link EdgeSpec} の欠落や
 * 不整合、重複する辺 ID は例外にする。図の内容の不成立 (形式、明示方向の矛盾、端点の不成立、禁止領域への侵入) は
 * 例外にせず診断で返す。
 *
 * <p>状態を持たず、外部プロセスもファイルも使わない。複数スレッドから呼べる。入力のリストを変更しない。
 * FIXED を AUTO に変換しない。検査の判定規則 ({@code validation/fixed.md}) は変えない。
 */
public final class FixedGate {

    private FixedGate() {
    }

    /**
     * FIXED 検査のゲートを実行する。配線計画の FIXED のグループを順に検査し、診断を集めて変換する。
     *
     * @param input 図 ID、配線計画、辺の配置指定
     * @return FIXED 検査の診断 (収集順。整列は呼び出し側で)、探索へ進めるときの FIXED の経路 (辺 ID の辞書順。
     *         ERROR があれば空)。{@link FixedGateResult#proceeds()} が探索へ進めるかを返す
     * @throws NullPointerException {@code input} が null の場合
     * @throws IllegalArgumentException FIXED の辺と同じ ID の {@link EdgeSpec} がない場合、{@link EdgeSpec} の
     *         接続元・接続先・配線方式が配置結果の辺と違う場合、{@link EdgeSpec} の ID が重複している場合、
     *         配線計画の FIXED の辺 ID が重複している場合 (いずれも呼び出し側の誤り)
     */
    public static FixedGateResult check(FixedGateInput input) {
        Objects.requireNonNull(input, "input");
        List<BuildDiagnostic> diagnostics = new ArrayList<>();
        Map<EdgeId, Polyline> routes = new HashMap<>();
        for (Request request : requests(input)) {
            // グループごとに 1 回。ERROR がある辺も止めず、全辺を検査する (ADR-0009 決定4、ADR-0010 決定3)
            FixedRouteValidator.Result result = FixedRouteValidator.validate(request);
            diagnostics.addAll(Diagnostics.fromValidation(result.diagnostics()));
            for (FixedRouteValidator.EdgeValidation validation : result.edgeValidations()) {
                routes.put(validation.edge().edgeId(), validation.edge().route());
            }
        }
        // ERROR があれば確定経路を公開せず探索へ進まない (ADR-0022 決定4)。警告だけなら元の点列をそのまま渡す
        return new FixedGateResult(diagnostics, Diagnostics.hasErrors(diagnostics) ? Map.of() : routes);
    }

    /**
     * 配線計画の FIXED のグループごとに検査の要求を組み立てる (グループ間は最小辺 ID の順、グループ内は辺 ID の順)。
     * {@link FixedGroup#nodes()} をそのまま {@code nodes} に渡す。呼び出し側の誤りはここで拒否する。
     */
    static List<Request> requests(FixedGateInput input) {
        Objects.requireNonNull(input, "input");
        Map<String, EdgeSpec> specs = specsById(input.edgeSpecs());
        Set<String> seen = new HashSet<>();
        List<Request> requests = new ArrayList<>(input.plan().fixedGroups().size());
        for (FixedGroup group : input.plan().fixedGroups()) {
            List<FixedEdge> fixedEdges = new ArrayList<>(group.edges().size());
            for (PlacedEdge edge : group.edges()) {
                if (!seen.add(edge.id())) {
                    throw new IllegalArgumentException("duplicate FIXED edge id in plan: " + edge.id());
                }
                fixedEdges.add(toFixedEdge(edge, specOf(edge, specs)));
            }
            // 禁止領域表は集合ごとに作る。異なる集合を 1 つの表で検査しない (ADR-0020 決定3)
            requests.add(new Request(input.diagramId(), group.nodes(), fixedEdges));
        }
        return requests;
    }

    /** 辺 ID → 配置指定。重複する ID はどれが該当するか決められないので呼び出し側の誤りとして拒否する。 */
    private static Map<String, EdgeSpec> specsById(List<EdgeSpec> edgeSpecs) {
        Map<String, EdgeSpec> specs = new HashMap<>();
        for (EdgeSpec spec : edgeSpecs) {
            if (specs.putIfAbsent(spec.id(), spec) != null) {
                throw new IllegalArgumentException("duplicate edge spec id: " + spec.id());
            }
        }
        return specs;
    }

    /** FIXED の辺に対応する配置指定。なければ明示方向の有無を決められないので拒否する。 */
    private static EdgeSpec specOf(PlacedEdge edge, Map<String, EdgeSpec> specs) {
        EdgeSpec spec = specs.get(edge.id());
        if (spec == null) {
            throw new IllegalArgumentException("edge spec of FIXED edge " + edge.id() + " is missing");
        }
        // 配置結果の辺を作ったものであること。違う辺の明示方向を渡さない
        if (!spec.sourceId().equals(edge.sourceId()) || !spec.targetId().equals(edge.targetId())
                || spec.mode() != edge.mode()) {
            throw new IllegalArgumentException("edge spec of FIXED edge " + edge.id() + " connects "
                    + spec.sourceId() + " -> " + spec.targetId() + " (" + spec.mode() + ") but the placed edge connects "
                    + edge.sourceId() + " -> " + edge.targetId() + " (" + edge.mode() + ")");
        }
        return spec;
    }

    /**
     * 固定経路と両端の接続情報を組む。経路は「始点 (接続元の接続点) → 折れ点 ({@code points}) → 終点 (接続先の接続点)」。
     * {@code points} は折れ点だけで端点を含まないので、端点を二重に挿入しない。点は削除・並べ替え・補正しない。
     */
    private static FixedEdge toFixedEdge(PlacedEdge edge, EdgeSpec spec) {
        List<Point> points = new ArrayList<>(edge.points().size() + 2);
        points.add(edge.source().point());
        points.addAll(edge.points());
        points.add(edge.target().point());
        return new FixedEdge(new EdgeId(edge.id()), new Polyline(points),
                fixedEnd(edge.sourceId(), edge.source(), spec.sourceSide()),
                fixedEnd(edge.targetId(), edge.target(), spec.targetSide()));
    }

    /**
     * 端の接続情報。{@code endpoint} は配置で解決した向き ({@code ConnectionPoint.side()}) を持ち、明示方向は
     * 配置指定の side が null かどうかで決める (ADR-0010 決定1。明示と解決済みの辺が違っても書き換えない)。
     */
    private static FixedEnd fixedEnd(String occurrenceId, ConnectionPoint connectionPoint, Side explicitSide) {
        Endpoint endpoint = new Endpoint(new NodeId(occurrenceId), connectionPoint.point(), connectionPoint.side());
        return explicitSide == null ? FixedEnd.unspecified(endpoint) : FixedEnd.explicit(endpoint, explicitSide);
    }
}
