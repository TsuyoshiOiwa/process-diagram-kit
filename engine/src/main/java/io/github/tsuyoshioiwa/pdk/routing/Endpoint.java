package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;

import java.util.Objects;

/**
 * エッジの端にあたる接続点。routing へ渡す時点で位置と向きが確定していること。
 *
 * <p>向きの扱いは層ごとに分ける。diagram では任意指定、未指定なら layout が決める。
 * routing は解決済みの値だけを受け持ち、角の接続点のような曖昧さを持ち込まない。
 *
 * <p>向きは「その接続点から出る方向」だけを表す。その後の経路 (例えばラベルの上を通る) は別の制約で、
 * この型には含めない。
 *
 * <p>{@code nodeId} は要求の {@link Node} の ID と一致させる (ADR-0020 決定1)。どのノードも接続点を持てるので、
 * 図形の種類や通過可否 ({@link Node#obstacle()}) で接続を拒むことはない。ID が要求のノードのどこにもなければ、
 * そのエッジは {@link RouteFailureKind#INVALID_ENDPOINT INVALID_ENDPOINT} になる。
 *
 * <p>接続点がノードの本体の指定辺上にあるかの判定 ({@link #isOnEdge(Rect)}) は AUTO の配線前検証と
 * FIXED の固定経路の検査 (validation) が同じ規則で行う。規則と許容値はこの型に 1 箇所で置く
 * (ADR-0009)。通過可否にかかわらず行う (ADR-0020 決定1)。
 *
 * @param nodeId   接続点が属するノードのID。{@link RoutingRequest#nodes()} 内の {@link Node} のIDと一致させる
 * @param position 接続点の座標。ノードの本体の辺上になければならない。図全体の座標系
 * @param side     接続点がノードの本体のどの辺にあるか。経路はここから外向きに出る
 */
public record Endpoint(NodeId nodeId, Point position, Side side) {

    /**
     * 座標比較の許容誤差 (px)。辺上の判定 ({@link #isOnEdge(Rect)}) と、経路の始点・終点と接続点の一致の比較
     * ({@link #matches(Point)}) で使う。AUTO の配線前検証と FIXED の検査が同じ規則を共有する (ADR-0009)。
     * この許容値は、FIXED の同一直線の判定 ({@code FixedRouteValidator.COLLINEARITY_TOLERANCE}) など、
     * 意味が違う比較には使わない (ADR-0010 決定6)。
     */
    public static final double TOLERANCE = 1e-6;

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code nodeId}、{@code position} または {@code side} が null の場合
     */
    public Endpoint {
        Objects.requireNonNull(nodeId, "nodeId");
        Objects.requireNonNull(position, "position");
        Objects.requireNonNull(side, "side");
    }

    /**
     * 接続点が矩形 {@code body} の {@link #side()} 側の辺上にあるか。許容誤差は {@link #TOLERANCE}。
     * 余白は含めない。余白を加えた矩形の辺と比べると、余白があるノードの正しい接続点まで弾かれる。
     * 角の点は隣接するどちらの辺にも属するので、指定された {@code side} を優先する。
     *
     * @param body ノードの本体 ({@link Node#body()})。余白を加算しない
     * @return 辺上にあれば {@code true}
     * @throws NullPointerException {@code body} が null の場合
     */
    public boolean isOnEdge(Rect body) {
        Objects.requireNonNull(body, "body");
        Point p = position;
        return switch (side) {
            case NORTH -> Math.abs(p.y() - body.y()) <= TOLERANCE
                    && p.x() >= body.x() - TOLERANCE && p.x() <= body.right() + TOLERANCE;
            case EAST -> Math.abs(p.x() - body.right()) <= TOLERANCE
                    && p.y() >= body.y() - TOLERANCE && p.y() <= body.bottom() + TOLERANCE;
            case SOUTH -> Math.abs(p.y() - body.bottom()) <= TOLERANCE
                    && p.x() >= body.x() - TOLERANCE && p.x() <= body.right() + TOLERANCE;
            case WEST -> Math.abs(p.x() - body.x()) <= TOLERANCE
                    && p.y() >= body.y() - TOLERANCE && p.y() <= body.bottom() + TOLERANCE;
        };
    }

    /**
     * この接続点と {@code point} が X・Y ともに許容誤差 {@link #TOLERANCE} 内で一致するか。
     * 経路の始点・終点が接続点に一致するかの比較に使う。座標を丸めたり置き換えたりはしない。
     *
     * @param point 比べる座標
     * @return 一致すれば {@code true}
     * @throws NullPointerException {@code point} が null の場合
     */
    public boolean matches(Point point) {
        Objects.requireNonNull(point, "point");
        return Math.abs(position.x() - point.x()) <= TOLERANCE
                && Math.abs(position.y() - point.y()) <= TOLERANCE;
    }
}
