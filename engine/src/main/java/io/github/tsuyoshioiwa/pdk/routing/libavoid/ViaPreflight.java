package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.RouteConstraints;
import io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * VIA の必須点の起動前検査 (ADR-0012 決定4 の手順 2〜4)。仮想要素を加える前に、元の図形だけで判定できる不成立を
 * 1 辺 1 理由で返す。始点・終点の検査 (手順 1) は呼び出し側が AUTO と共通の {@link EndpointValidator} で先に行う。
 *
 * <p>判定は必須点番号の昇順で最初に見つかったもの 1 つ。順序は固定されていて、より基本的な不成立ほど先である。
 * <ol>
 *   <li>必須点の入力不成立 ({@code UNSATISFIABLE_CONSTRAINT}、決定5)。(a) 前の点 (始点を含む) と同じ地点。
 *       (b) 始点または終点と同じ地点 (位置によらない)。(c) 接続元・接続先のノードの本体の内部 (通過可否を問わない)。
 *       (d) 辺の両端以外の図形の禁止領域の内部 (境界は含めない)。禁止領域は {@link Node#obstacle()} が true の
 *       ノードだけが持つので、false の図形の内部の必須点は拒否しない (ADR-0020 決定3)。</li>
 *   <li>座標の表現可能性 (決定11)。平行移動後に有効 6 桁で戻らない座標。</li>
 *   <li>方式未対応の仮想要素・ピン (決定6)。主軸規則では生成されないので到達しない。</li>
 * </ol>
 *
 * <p>接続元・接続先の余白の帯の中の点はここでは判定しない。直進して抜けるなら通れるので、連結後の出口規則
 * ({@code RouteConstraints}) に任せる (決定5)。
 */
final class ViaPreflight {

    /** 1 辺の拒否。 */
    record Rejection(RouteFailureKind kind, String reason) {
    }

    private ViaPreflight() {
    }

    /**
     * 必須点を検査する。始点・終点は {@code nodesById} に解決していることを前提とする (手順 1 は済み)。
     *
     * @param edge      VIA のエッジ
     * @param nodesById 元の図形だけの全ノードの索引 ({@code RoutingRequest.nodesById()})。(c) の本体の判定に使う
     * @param areas     元の図形のうち true のノードの禁止領域 ({@code RouteConstraints.forbiddenAreas})。(d) に使う
     * @param offset    ELK へ渡すときの平行移動量
     * @return 不成立ならその理由 1 つ。空なら配線できる
     */
    static Optional<Rejection> check(RouteRequest edge, Map<NodeId, Node> nodesById,
            List<RouteConstraints.ForbiddenArea> areas, double offset) {
        Optional<Rejection> contradiction = inputContradiction(edge, nodesById, areas);
        if (contradiction.isPresent()) {
            return contradiction;
        }
        Optional<Rejection> precision = representability(edge, offset);
        if (precision.isPresent()) {
            return precision;
        }
        return unsupportedDummy(edge);
    }

    /** 決定5 の (a)〜(d)。必須点番号の昇順で最初に見つかったもの。 */
    private static Optional<Rejection> inputContradiction(RouteRequest edge, Map<NodeId, Node> nodesById,
            List<RouteConstraints.ForbiddenArea> areas) {
        List<Point> vias = edge.viaPoints();
        Point source = edge.source().position();
        Point target = edge.target().position();
        NodeId sourceId = edge.source().nodeId();
        NodeId targetId = edge.target().nodeId();
        Node sourceNode = nodesById.get(sourceId);
        Node targetNode = nodesById.get(targetId);
        for (int i = 0; i < vias.size(); i++) {
            Point via = vias.get(i);
            Point previous = i == 0 ? source : vias.get(i - 1);
            if (sameLocation(via, previous)) {
                return Optional.of(unsatisfiable("必須点 " + i + " " + via + " が" + (i == 0 ? "始点" : "必須点 " + (i - 1) + " ")
                        + "と同じ地点にある"));
            }
            if (sameLocation(via, source)) {
                return Optional.of(unsatisfiable("必須点 " + i + " " + via + " が始点と同じ地点にある"));
            }
            if (sameLocation(via, target)) {
                return Optional.of(unsatisfiable("必須点 " + i + " " + via + " が終点と同じ地点にある"));
            }
            // (c) 接続元・接続先の本体。通過可否にかかわらず判定する
            if (inside(via, sourceNode.body())) {
                return Optional.of(unsatisfiable("必須点 " + i + " " + via + " がノード " + sourceNode.id().value()
                        + " の本体 " + sourceNode.body() + " の内部にある"));
            }
            if (inside(via, targetNode.body())) {
                return Optional.of(unsatisfiable("必須点 " + i + " " + via + " がノード " + targetNode.id().value()
                        + " の本体 " + targetNode.body() + " の内部にある"));
            }
            // (d) 辺の両端以外の図形の禁止領域。areas には true のノードだけが入っている
            for (RouteConstraints.ForbiddenArea area : areas) {
                if (area.node().id().equals(sourceId) || area.node().id().equals(targetId)) {
                    continue;
                }
                if (inside(via, area.forbidden())) {
                    return Optional.of(unsatisfiable("必須点 " + i + " " + via + " が図形 " + area.diagnosticId()
                            + " の禁止領域 " + area.forbidden() + " の内部にある"));
                }
            }
        }
        return Optional.empty();
    }

    /** 決定11。X・Y のうち先に見つかった保てない座標を 1 つ。 */
    private static Optional<Rejection> representability(RouteRequest edge, double offset) {
        List<Point> vias = edge.viaPoints();
        for (int i = 0; i < vias.size(); i++) {
            Point via = vias.get(i);
            CoordinatePrecision.RoundTrip x = CoordinatePrecision.roundTrip(via.x(), offset);
            CoordinatePrecision.RoundTrip y = CoordinatePrecision.roundTrip(via.y(), offset);
            CoordinatePrecision.RoundTrip lost = !x.kept() ? x : !y.kept() ? y : null;
            if (lost != null) {
                return Optional.of(unsatisfiable("必須点 " + i + " の座標 " + describe(via) + " は配線エンジンの出力精度 (有効 6 桁) で保持できない ("
                        + (!x.kept() ? "x" : "y") + ": " + lost.shifted() + " → " + lost.text() + "、読み取り後 "
                        + lost.restored() + "、ずれ " + lost.error() + ")"));
            }
        }
        return Optional.empty();
    }

    /** 決定6 の防御。主軸規則の候補 0 で方式の対象外の仮想要素が生成されたら、その辺を起動前に拒否する。 */
    private static Optional<Rejection> unsupportedDummy(RouteRequest edge) {
        List<ThroughDirection> axis = ThroughDirection.axisRule(waypoints(edge));
        for (int i = 0; i < edge.viaPoints().size(); i++) {
            Point via = edge.viaPoints().get(i);
            Rect body = ThroughDirection.lineBody(via, axis.get(i));
            if (!ThroughDirection.supported(body, axis.get(i).arrival, axis.get(i).departure)) {
                return Optional.of(new Rejection(RouteFailureKind.UNSUPPORTED_CONSTRAINT,
                        "必須点 " + i + " " + via + " の仮想要素とピン (方向 " + axis.get(i).label() + ") は方式の対象外"));
            }
        }
        return Optional.empty();
    }

    /** 始点・必須点・終点を並べた点列。 */
    static List<Point> waypoints(RouteRequest edge) {
        List<Point> points = new ArrayList<>(edge.viaPoints().size() + 2);
        points.add(edge.source().position());
        points.addAll(edge.viaPoints());
        points.add(edge.target().position());
        return List.copyOf(points);
    }

    /** 座標として同じ地点か。-0.0 と +0.0 は同じ。許容値なし。 */
    static boolean sameLocation(Point a, Point b) {
        return a.x() == b.x() && a.y() == b.y();
    }

    /** 矩形の厳密な内部 (境界は含めない)。境界への接触は違反にしない (RouteConstraints と同じ)。 */
    static boolean inside(Point point, Rect rect) {
        return point.x() > rect.x() && point.x() < rect.right()
                && point.y() > rect.y() && point.y() < rect.bottom();
    }

    private static String describe(Point point) {
        return "(" + point.x() + ", " + point.y() + ")";
    }

    private static Rejection unsatisfiable(String reason) {
        return new Rejection(RouteFailureKind.UNSATISFIABLE_CONSTRAINT, reason);
    }
}
