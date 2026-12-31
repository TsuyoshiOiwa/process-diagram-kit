package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;

import java.util.List;
import java.util.Set;

/**
 * 未指定の接続方向を決める。接続点と外向きを組にして候補を評価する (13-layout-design.md §5)。
 * 図形とコンテナ (Pool・Lane) で同じ規則を使い、外接矩形だけを受け取って種類を区別しない (ADR-0020 決定1)。
 *
 * <p>候補は外接矩形の上下左右の中央。候補ごとに「その候補の接続点から参照点への線分」を見て、
 * 「辺の外向き ・ (参照点 − 接続点)」が最大の候補を選ぶ。辺が未確定でも評価できるので、
 * ADR-0002 決定9 の「固定経路の最初と最後の線分から向きを決める」をそのまま適用でき、
 * 線分と端点が互いの確定を待つ状態にならない。参照点が図形の外にあれば、選んだ辺の接続点から参照点への線分は
 * 外向きの成分を持つ (図形の内側へ戻らない)。
 *
 * <p>同点のときは東、西、南、北の順に選び、左右方向のフローを優先する。
 * 明示された方向は最優先で、FIXED で折れ点の方向と矛盾しても修正しない (ADR-0002 決定9。検査は validation)。
 */
final class ConnectionResolver {

    /** 同点時の優先順。横方向を先にする。 */
    private static final List<Side> ORDER = List.of(Side.EAST, Side.WEST, Side.SOUTH, Side.NORTH);

    private ConnectionResolver() {
    }

    /**
     * 参照点に最も向いている辺を選ぶ。
     *
     * @param bounds       図形またはコンテナの外接矩形
     * @param explicitSide 明示された辺。null なら未指定
     * @param reference    参照点。相手の中心、必須通過点、折れ点のいずれか
     * @param excluded     選択から除く辺。自己ループで他方の端に選んだ辺
     * @return 接続点と外向き
     * @throws IllegalStateException 候補がすべて除かれている場合
     */
    static ConnectionPoint toward(Rect bounds, Side explicitSide, Point reference, Set<Side> excluded) {
        if (explicitSide != null) {
            return ConnectionPoint.at(bounds, explicitSide);
        }
        Side best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (Side side : ORDER) {
            if (excluded.contains(side)) {
                continue;
            }
            Point from = ConnectionPoint.at(bounds, side).point();
            double score = outwardX(side) * (reference.x() - from.x())
                    + outwardY(side) * (reference.y() - from.y());
            // ORDER の順に厳密に大きい場合だけ置き換える。同点では先の辺が残る。
            if (score > bestScore) {
                best = side;
                bestScore = score;
            }
        }
        if (best == null) {
            throw new IllegalStateException("no side candidate: all sides excluded " + excluded);
        }
        return ConnectionPoint.at(bounds, best);
    }

    /**
     * FIXED で折れ点がない場合に、両端の候補を組み合わせて評価する。接続点間のマンハッタン距離が最小の組を選ぶ。
     * 同点のときは始端の外向き、次に終端の外向きを {@link #ORDER} の順に選ぶ。
     *
     * <p>両端とも明示されている場合は評価せず、その組を返す。自己ループで同じ辺でも修正しない (検査は validation)。
     * 少なくとも一端を自動決定する自己ループでは、両端が同じ辺になる組を候補から除く。
     * 除いても候補は残る (未指定の端は 4 辺のうち 3 辺が残る) ため、両端を明示すれば例外にはならない。
     *
     * @param source         接続元の外接矩形。図形またはコンテナ
     * @param explicitSource 接続元の明示された辺。null なら未指定
     * @param target         接続先の外接矩形。図形またはコンテナ
     * @param explicitTarget 接続先の明示された辺。null なら未指定
     * @param selfLoop       両端が同じ要素 (図形またはコンテナ) か
     * @return 始端と終端の接続点
     */
    static Pair nearest(Rect source, Side explicitSource, Rect target, Side explicitTarget, boolean selfLoop) {
        // 両端を明示した自己ループで同じ辺を除くと候補が残らず、例外で図全体の配置が止まる。除くのは一端でも自動決定するときだけ。
        boolean avoidSameSide = selfLoop && (explicitSource == null || explicitTarget == null);
        Side bestSource = null;
        Side bestTarget = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (Side sourceSide : candidates(explicitSource)) {
            Point from = ConnectionPoint.at(source, sourceSide).point();
            for (Side targetSide : candidates(explicitTarget)) {
                if (avoidSameSide && sourceSide == targetSide) {
                    continue;
                }
                Point to = ConnectionPoint.at(target, targetSide).point();
                double distance = Math.abs(to.x() - from.x()) + Math.abs(to.y() - from.y());
                if (distance < bestDistance) {
                    bestSource = sourceSide;
                    bestTarget = targetSide;
                    bestDistance = distance;
                }
            }
        }
        if (bestSource == null) {
            // 上の条件では起きない。候補の作り方を変えたときに、黙って null の辺で接続点を作らないための検査。
            throw new IllegalStateException("no side pair: every pair excluded");
        }
        return new Pair(ConnectionPoint.at(source, bestSource), ConnectionPoint.at(target, bestTarget));
    }

    private static List<Side> candidates(Side explicitSide) {
        return explicitSide == null ? ORDER : List.of(explicitSide);
    }

    private static double outwardX(Side side) {
        return switch (side) {
            case EAST -> 1;
            case WEST -> -1;
            default -> 0;
        };
    }

    private static double outwardY(Side side) {
        return switch (side) {
            case SOUTH -> 1;
            case NORTH -> -1;
            default -> 0;
        };
    }

    /** 辺の両端の接続点。 */
    record Pair(ConnectionPoint source, ConnectionPoint target) {
    }
}
