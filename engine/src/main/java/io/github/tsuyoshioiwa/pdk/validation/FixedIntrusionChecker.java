package io.github.tsuyoshioiwa.pdk.validation;

import io.github.tsuyoshioiwa.pdk.geometry.Intersections;
import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;
import io.github.tsuyoshioiwa.pdk.geometry.Side;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.RouteConstraints;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;

/**
 * 固定経路の余白からの退出と禁止領域への侵入の幾何判定 (パッケージ私有、ADR-0009 決定5〜9、ADR-0010)。
 * 禁止領域は図ごとに {@link RouteConstraints#forbiddenAreas} で一度計算したものを、線分は経路ごとに一度だけ
 * 作ったものを受け取り、ここでは作り直さない。内部交差は {@link Intersections#crossesInterior} に委譲する。
 * AUTO の {@link RouteConstraints#check} の向きと出口の走査は直交前提なので使わない (ADR-0009)。
 *
 * <p>出口の走査に使う方向は、各端の {@link FixedEnd#effectiveSide()} (明示方向があればそれ、なければ解決済みの辺)
 * である。明示方向と経路の整合の検査 ({@link FixedEndChecker}) と同じ方向を使う (ADR-0010)。角の接続点で
 * EAST と解決されても NORTH が明示されていれば NORTH への退出として許容する。
 */
final class FixedIntrusionChecker {

    /** 区間を一切許容しないことを表す空の集合。 */
    private static final BitSet EMPTY = new BitSet();

    private FixedIntrusionChecker() {
    }

    /**
     * 経路が禁止領域の内部を通った図形の ID。図形の入力順で各 1 回。自分の接続ノードの禁止領域だけ出口規則で
     * 許容された区間を除き、本体は常に検査する。他の図形は常に検査する。
     *
     * @param segments           経路の全区間。経路ごとに 1 回だけ作ったもの
     * @param areas              図形ごとの禁止領域。図ごとに 1 回だけ計算したもの
     * @param source             接続元の解決結果。退出の走査は {@code effectiveSide()} で行う
     * @param target             接続先の解決結果
     * @param forbiddenByNodeId  {@link Node} の ID から禁止領域を引く表
     */
    static List<String> crossedIds(List<Segment> segments, List<RouteConstraints.ForbiddenArea> areas,
            FixedEndChecker.EndState source, FixedEndChecker.EndState target, Map<NodeId, Rect> forbiddenByNodeId) {
        // 出口規則の走査。接続元は先頭から、接続先は末尾から逆向きに読む。方向は明示方向の検査と同じ
        ExitScan fromSource = exitScan(segments, source.fixedEnd().effectiveSide(),
                source.resolved() ? forbiddenByNodeId.get(source.node().id()) : null, true);
        ExitScan fromTarget = exitScan(segments, target.fixedEnd().effectiveSide(),
                target.resolved() ? forbiddenByNodeId.get(target.node().id()) : null, false);
        Node sourceNode = source.node();
        Node targetNode = target.node();

        List<String> crossed = new ArrayList<>();
        for (RouteConstraints.ForbiddenArea area : areas) {
            BitSet allowed = ownAreaAllows(area, sourceNode, targetNode, fromSource, fromTarget);
            // 自分の接続ノードの本体の内部は許容なしで常に禁止する
            boolean inside = allowed == null
                    ? crossesAnySegment(segments, area.forbidden(), EMPTY)
                    : crossesAnySegment(segments, area.forbidden(), allowed)
                            || crossesAnySegment(segments, area.shape().body(), EMPTY);
            if (inside) {
                crossed.add(area.diagnosticId());
            }
        }
        return crossed;
    }

    /**
     * 出口規則の走査。接続元 ({@code forward}) なら先頭から、接続先なら末尾から逆向きに読む。最初の長さ 0 でない
     * 区間が {@code outward} の外向きの成分を持てば、そこから最初の区間と同一直線上の同方向へ進む連続した区間を
     * 許容する (斜めでもよい)。区間の先端が禁止領域 {@code forbidden} の内部になければ抜けたとみなして
     * ({@link ExitScan#reached()}) 止まる。折れる・逆行するか、点列の端に達んで止まれば未到達。
     * 長さ 0 の区間は読み飛ばす (許容する)。最初の区間が外向きでなければ何も許容しない。
     * {@code forbidden} が null (接続先が解決できない) なら何も許容しない。
     */
    private static ExitScan exitScan(List<Segment> segments, Side outward, Rect forbidden, boolean forward) {
        BitSet allowed = new BitSet(segments.size());
        BitSet straight = new BitSet(segments.size());
        if (forbidden == null) {
            return new ExitScan(allowed, straight, false);
        }
        double refX = 0;
        double refY = 0;
        for (int step = 0; step < segments.size(); step++) {
            int index = forward ? step : segments.size() - 1 - step;
            Segment segment = segments.get(index);
            // 逆向きに読むときは、区間の終点を始点として進む
            Point from = forward ? segment.from() : segment.to();
            Point to = forward ? segment.to() : segment.from();
            if (segment.isDegenerate()) {
                allowed.set(index);
                continue;
            }
            double dx = to.x() - from.x();
            double dy = to.y() - from.y();
            if (straight.isEmpty()) {
                // 最初の有効な区間。外向きの成分がなければ何も許容しない
                if (!FixedRouteValidator.outward(outward, dx, dy)) {
                    break;
                }
                refX = dx;
                refY = dy;
            } else if (!FixedRouteValidator.sameDirection(refX, refY, dx, dy)) {
                // 折れ・逆行。この区間からは許容しない
                break;
            }
            straight.set(index);
            allowed.set(index);
            if (!strictlyInside(to, forbidden)) {
                return new ExitScan(allowed, straight, true);
            }
        }
        return new ExitScan(allowed, straight, false);
    }

    /**
     * 出口規則の走査結果。
     *
     * @param allowed  走査で許容した全区間 ({@code straight} と長さ 0 の区間)
     * @param straight 許容した区間のうち、接続点から指定方向へ直進した長さ 0 でない区間
     * @param reached  直進の先端が禁止領域の境界に達したか (内部になくなったか)。折れる・逆行するか、点列の端に
     *                 達んで止まれば false
     */
    private record ExitScan(BitSet allowed, BitSet straight, boolean reached) {
    }

    /**
     * {@code area} の図形が辺の接続元または接続先のノードなら、出口規則で許容された区間。そうでなければ null
     * (許容なし)。
     *
     * <p>接続元と接続先が異なるノードなら、それぞれの走査の許容をそのまま使う (異なるノードの直接接続に境界への
     * 到達は要求しない。ADR-0006 決定8)。同じノード (自己ループ) なら、抜けたとみなせた走査だけを許容する。
     * 未到達の走査の直進区間は検査に戻す (ADR-0008 決定2)。長さ 0 の区間は走査の成否に関係なく許容したままにする。
     */
    private static BitSet ownAreaAllows(RouteConstraints.ForbiddenArea area, Node sourceNode, Node targetNode,
            ExitScan fromSource, ExitScan fromTarget) {
        if (!(area.shape() instanceof Node node)) {
            return null;
        }
        boolean source = sourceNode != null && sourceNode.id().equals(node.id());
        boolean target = targetNode != null && targetNode.id().equals(node.id());
        if (!source && !target) {
            return null;
        }
        BitSet allowed = new BitSet();
        if (source) {
            allowed.or(fromSource.allowed());
        }
        if (target) {
            allowed.or(fromTarget.allowed());
        }
        if (source && target) {
            if (!fromSource.reached()) {
                allowed.andNot(fromSource.straight());
            }
            if (!fromTarget.reached()) {
                allowed.andNot(fromTarget.straight());
            }
        }
        return allowed;
    }

    /** 点が矩形の内部 (境界を含まない) にあるか。 */
    private static boolean strictlyInside(Point point, Rect rect) {
        return point.x() > rect.x() && point.x() < rect.right()
                && point.y() > rect.y() && point.y() < rect.bottom();
    }

    /** {@code segments} のうち許容されていないものの少なくとも 1 つが矩形の内部を通るか。 */
    private static boolean crossesAnySegment(List<Segment> segments, Rect forbidden, BitSet allowed) {
        for (int i = 0; i < segments.size(); i++) {
            if (!allowed.get(i) && Intersections.crossesInterior(segments.get(i), forbidden)) {
                return true;
            }
        }
        return false;
    }
}
