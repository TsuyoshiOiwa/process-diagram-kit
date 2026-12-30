package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Intersections;
import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;
import io.github.tsuyoshioiwa.pdk.geometry.Side;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 経路が配線の制約を満たしているかを判定する (ADR-0006 決定4・5)。配線エンジンに依存しないので、
 * {@code routing.libavoid} の検証 (エッジ単位の {@code UNSATISFIABLE_CONSTRAINT}) が使う。違反を見つけたあとの
 * 扱い (失敗にするか診断として報告するか) は呼び出し側の責務。線分と矩形の交差と矩形の拡張は geometry のままで、
 * ここでは呼ぶだけである。
 *
 * <p>この判定は AUTO の返却経路を前提とし、区間の向きを成分の大きい方の軸で決める (許容誤差
 * {@code Polyline.ORTHOGONAL_TOLERANCE} を超えて直交していない応答は、検証の前にグラフ全体の
 * {@code PROTOCOL_ERROR} になる。許容内のずれで両軸に成分を持つ区間は、成分の大きい方の軸の向きとして扱う。
 * 同値のときは X 軸を優先する)。斜線と任意の角度の折れを許容する FIXED の固定経路の検査
 * (validation) は、このクラスの {@link #forbiddenAreas} (禁止領域の計算) と geometry の内部交差の判定を
 * 再利用するが、{@link #check} の向きと出口の走査は使わない (ADR-0009)。
 *
 * <p>判定は次のとおり。
 * <ol>
 *   <li><b>接続方向の一致。</b> 最初の長さ 0 でない区間が接続元の {@link Endpoint#side()} の外向きに直進し、
 *       最後の長さ 0 でない区間が接続先の {@code side} から入る (指定方向の逆に進む)。余白に関係なく常に行う。
 *       長さ 0 でない区間が一つもなければ向きを判定できないので、それ自体を違反にする
 *       ({@link Violations#noEffectiveSegment()}。架空の向きは作らない)。</li>
 *   <li><b>禁止領域の内部は通らない。</b> 禁止領域は {@link RoutingShape#forbidden()} (= 本体 + 余白)。
 *       本体の内部は常に禁止し、出口規則の許容は本体の外側の余白の帯にだけ当たる。
 *       境界に触れるだけ、境界上を走るだけなら違反にしない。</li>
 *   <li><b>出口規則。</b> 自分の接続ノードの禁止領域に限り、接続点から指定方向へ直進してその領域を抜けるまでの
 *       連続した区間だけを許容する。接続元については点列を先頭から、接続先については末尾から (逆向きに) 読む。
 *       抜ける前の折れ・逆行、抜けたあとの再侵入は違反。他の図形は常に検査する。接続元と接続先が同じノード
 *       (自己ループ) なら、禁止領域の境界に達した走査だけを許容する。異なるノードの直接接続 (余白の重なり) では
 *       到達を要求しない。</li>
 *   <li><b>長さ 0 の区間は読み飛ばす。</b> 出口の走査では長さ 0 の区間を許容する。返却点列は正規化せず、
 *       点を削除・並べ替えしない (VIA など意味のある点を保つ)。長さ 0 かどうかは両端の座標の一致で判定し、
 *       微小な正の長さを許容値で切り捨てない。</li>
 * </ol>
 *
 * <p>許容を置かず、禁止領域を縮小しない。検証は要求された余白そのもので行う。
 */
public final class RouteConstraints {

    private RouteConstraints() {
    }

    /** 区間を一切許容しないことを表す空の集合。 */
    private static final BitSet EMPTY = new BitSet();

    /**
     * 検証に使う図形の禁止領域。{@link RoutingShape#forbidden()} を図形について 1 回だけ計算したもの。
     * 辺の数だけ計算し直さないよう、{@link #forbiddenAreas} で要求について 1 回作り、全辺で使い回す。
     *
     * @param shape     図形
     * @param forbidden その図形の禁止領域
     */
    public record ForbiddenArea(RoutingShape shape, Rect forbidden) {

        /**
         * コンストラクタ。
         *
         * @throws NullPointerException {@code shape} または {@code forbidden} が null の場合
         */
        public ForbiddenArea {
            Objects.requireNonNull(shape, "shape");
            Objects.requireNonNull(forbidden, "forbidden");
        }

        /** 診断に使う要素ID ({@link RoutingShape#diagnosticId()})。 */
        public String diagnosticId() {
            return shape.diagnosticId();
        }
    }

    /** 接続方向の違反がどちらの端で起きたか。 */
    public enum End {
        /** 接続元。最初の長さ 0 でない区間が指定方向に進まなかった。 */
        SOURCE,
        /** 接続先。最後の長さ 0 でない区間が指定された辺から入らなかった。 */
        TARGET
    }

    /**
     * 接続方向の違反。
     *
     * @param end      どちらの端か
     * @param expected 指定された {@link Endpoint#side()}。接続元なら出る向き、接続先なら入る辺
     * @param actual   実際に進んだ向き。接続元では最初の、接続先では最後の長さ 0 でない区間の向き (経路の進行方向)
     */
    public record DirectionViolation(End end, Side expected, Side actual) {
    }

    /**
     * 違反の一覧。空なら制約を満たしている。
     *
     * @param crossedIds 禁止領域の内部を通った図形のID。図形の入力順で各 1 回
     * @param directions 接続方向の違反。接続元、接続先の順
     * @param noEffectiveSegment 経路に長さ 0 でない区間がない (全区間の始点と終点が一致する)。最初と最後の
     *                          区間がないので接続方向を判定できず、出口規則の許容もない。向きは特定できないので
     *                          {@code directions} には加えず、接続点が帯の中にあっても {@code crossedIds} には加えない
     */
    public record Violations(List<String> crossedIds, List<DirectionViolation> directions, boolean noEffectiveSegment) {

        /** 違反なし。 */
        public static final Violations NONE = new Violations(List.of(), List.of(), false);

        /**
         * コンストラクタ。
         *
         * @throws NullPointerException {@code crossedIds} または {@code directions}、またはその要素が null の場合
         */
        public Violations {
            crossedIds = List.copyOf(crossedIds);
            directions = List.copyOf(directions);
        }

        /** 違反がなければ {@code true}。 */
        public boolean isEmpty() {
            return crossedIds.isEmpty() && directions.isEmpty() && !noEffectiveSegment;
        }
    }

    /**
     * 図形ごとの禁止領域を、図形の入力順で返す。{@code forbidden()} は呼び出すたびに矩形を作るので、
     * 要求についてこのメソッドを 1 回だけ呼び、結果を全辺で使い回す。AUTO の検証 ({@link #check}) と
     * FIXED の検査 (validation) が同じ計算を共有する (ADR-0006 決定2、ADR-0009)。
     *
     * @param shapes 図形の一覧。変更しない
     * @return 図形ごとの禁止領域 ({@link RoutingShape#forbidden()} = 本体 + 余白)。入力順。不変
     * @throws NullPointerException {@code shapes} またはその要素が null の場合
     */
    public static List<ForbiddenArea> forbiddenAreas(List<? extends RoutingShape> shapes) {
        Objects.requireNonNull(shapes, "shapes");
        List<ForbiddenArea> areas = new ArrayList<>(shapes.size());
        for (RoutingShape shape : shapes) {
            areas.add(new ForbiddenArea(shape, shape.forbidden()));
        }
        return List.copyOf(areas);
    }

    /**
     * 経路を検証する。点列は変更しない。
     *
     * @param edge  依頼した辺。接続元・接続先のノードが {@code areas} にあれば出口規則を適用し、なければ
     *              その端の許容はない (接続方向の検証は行う)
     * @param route 返った経路
     * @param areas 図形ごとの禁止領域 ({@link #forbiddenAreas})
     * @return 違反の一覧。制約を満たしていれば {@link Violations#isEmpty()} が {@code true}。長さ 0 でない区間が
     *         一つもない経路は {@link Violations#noEffectiveSegment()} が {@code true} になる (向きは判定しない)
     * @throws NullPointerException {@code edge}、{@code route} または {@code areas} が null の場合
     */
    public static Violations check(RouteRequest edge, Polyline route, List<ForbiddenArea> areas) {
        Objects.requireNonNull(edge, "edge");
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(areas, "areas");
        // 線分は経路ごとに 1 回だけ作り、全図形で使い回す (Polyline.segments() は呼ぶたびに全線分を作る)
        List<Segment> segments = route.segments();
        ExitScan fromSource = exitSegments(segments, edge.source(), areas, true);
        ExitScan fromTarget = exitSegments(segments, edge.target(), areas, false);

        List<DirectionViolation> directions = new ArrayList<>(2);
        // 最初と最後の長さ 0 でない区間の有無は同じなので、接続元で判定できれば接続先でも判定できる。
        // 一つもなければ向きは特定できないので、directions には何も加えず noEffectiveSegment で返す
        boolean noEffectiveSegment = segments.stream().noneMatch(RouteConstraints::hasLength);
        if (!noEffectiveSegment) {
            directionOfFirst(segments, true).ifPresent(actual -> {
                if (actual != edge.source().side()) {
                    directions.add(new DirectionViolation(End.SOURCE, edge.source().side(), actual));
                }
            });
            directionOfFirst(segments, false).ifPresent(actual -> {
                // 逆向きに読むので、接続先から出る向きが指定方向と一致すれば、順方向では指定方向の逆に進んで入ってくる
                if (actual != edge.target().side()) {
                    directions.add(new DirectionViolation(End.TARGET, edge.target().side(), opposite(actual)));
                }
            });
        }

        List<String> crossed = new ArrayList<>();
        for (ForbiddenArea area : areas) {
            // 自分の接続ノードの禁止領域だけ、出口規則で許容された区間を除いて検査する。他の図形は常に検査する。
            // 本体の内部は許容なしで常に禁止する (出口の向きが正しくても、本体の中から出た経路は通さない)。
            BitSet allowed = ownAreaAllows(area, edge, fromSource, fromTarget);
            boolean inside = allowed == null
                    ? crossesAnySegment(segments, area.forbidden(), EMPTY)
                    : crossesAnySegment(segments, area.forbidden(), allowed)
                            || crossesAnySegment(segments, area.shape().body(), EMPTY);
            if (inside) {
                crossed.add(area.diagnosticId());
            }
        }
        return new Violations(crossed, directions, noEffectiveSegment);
    }

    /**
     * 出口規則の走査。接続元 ({@code forward}) なら先頭から、接続先なら末尾から逆向きに読み、接続点の指定方向に
     * 直進している間の区間を許容する。直進の先端が禁止領域の境界に達したら {@link ExitScan#reached()} にして
     * 止まる。境界に達する前に方向転換したら、その区間からは許容せずに止まる ({@code reached} は false)。
     * 長さ 0 の区間は読み飛ばす (許容する)。該当する図形が {@code areas} になければ何も許容しない。
     * 到達したかどうかは、両端が同じノードのときにだけ使う ({@link #ownAreaAllows})。
     */
    private static ExitScan exitSegments(List<Segment> segments, Endpoint endpoint, List<ForbiddenArea> areas,
            boolean forward) {
        BitSet allowed = new BitSet(segments.size());
        BitSet straight = new BitSet(segments.size());
        Rect forbidden = ownForbidden(endpoint, areas);
        if (forbidden == null) {
            return new ExitScan(allowed, straight, false);
        }
        Side outward = endpoint.side();
        for (int step = 0; step < segments.size(); step++) {
            int index = forward ? step : segments.size() - 1 - step;
            Segment segment = segments.get(index);
            // 逆向きに読むときは、区間の終点を始点として進む
            Point from = forward ? segment.from() : segment.to();
            Point to = forward ? segment.to() : segment.from();
            if (!hasLength(segment)) {
                allowed.set(index);
                continue;
            }
            if (direction(from, to) != outward) {
                // 折れ・逆行。この区間からは許容しない
                break;
            }
            straight.set(index);
            allowed.set(index);
            if (reachesBoundary(to, outward, forbidden)) {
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
     * @param reached  直進の先端が禁止領域の境界に達したか。折れる・逆行するか、点列の端に達んで止まれば false
     */
    private record ExitScan(BitSet allowed, BitSet straight, boolean reached) {
    }

    /** 接続点が属する図形の禁止領域。{@code areas} になければ空 (null)。 */
    private static Rect ownForbidden(Endpoint endpoint, List<ForbiddenArea> areas) {
        for (ForbiddenArea area : areas) {
            if (area.shape() instanceof Node node && node.id().equals(endpoint.nodeId())) {
                return area.forbidden();
            }
        }
        return null;
    }

    /**
     * {@code area} の図形が辺の接続元または接続先のノードなら、出口規則で許容された区間。そうでなければ null
     * (許容なし)。途中の再侵入は検出される。
     *
     * <p>接続元と接続先が異なるノードなら、それぞれの走査の許容をそのまま使う。直進が境界に達しないまま
     * 相手のポートで終わる直接接続 (余白の重なり。ADR-0006 決定8) を許すためで、異なるノードの直接接続に
     * 境界への到達は要求しない。
     *
     * <p>接続元と接続先が同じノード (自己ループ) なら、境界に達した走査の直進区間だけを許容する。両端の許容を
     * そのまま合わせると、折り返しの区間が逆向きの走査では「接続点から指定方向への直進」に見えるので、どちらの
     * 走査も境界まで進んでいないのに全区間が許容される (例: (100,110) → (102,110) → (100,110)。余白 4 で
     * 禁止領域の右端は 104)。未到達の走査の直進区間は検査に戻す。長さ 0 の区間は走査の成否に関係なく許容した
     * ままにする (区間がないことは {@link Violations#noEffectiveSegment()} で別に返す)。
     */
    private static BitSet ownAreaAllows(ForbiddenArea area, RouteRequest edge, ExitScan fromSource, ExitScan fromTarget) {
        if (!(area.shape() instanceof Node node)) {
            return null;
        }
        boolean source = node.id().equals(edge.source().nodeId());
        boolean target = node.id().equals(edge.target().nodeId());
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

    /**
     * 順方向 ({@code forward}) は最初の、逆方向は最後の、長さ 0 でない区間の向き。なければ空
     * (全区間が長さ 0。呼び出し側は {@link Violations#noEffectiveSegment()} として扱う)。
     */
    private static Optional<Side> directionOfFirst(List<Segment> segments, boolean forward) {
        for (int step = 0; step < segments.size(); step++) {
            Segment segment = segments.get(forward ? step : segments.size() - 1 - step);
            if (!hasLength(segment)) {
                continue;
            }
            Point from = forward ? segment.from() : segment.to();
            Point to = forward ? segment.to() : segment.from();
            return Optional.of(direction(from, to));
        }
        return Optional.empty();
    }

    /**
     * 区間に長さがあるか。両端の座標が一致すれば長さ 0 とする (座標の完全一致。許容値は置かないので、
     * 微小な正の長さも有効な区間として扱う)。
     */
    private static boolean hasLength(Segment segment) {
        return segment.from().x() != segment.to().x() || segment.from().y() != segment.to().y();
    }

    /**
     * {@code from} から {@code to} へ進む向き。水平・垂直の区間についてはその向きそのもの。
     * 両軸に成分がある区間 (直交していない応答) については成分の大きい方の軸の向き。
     */
    private static Side direction(Point from, Point to) {
        double dx = to.x() - from.x();
        double dy = to.y() - from.y();
        if (Math.abs(dx) >= Math.abs(dy)) {
            return dx > 0 ? Side.EAST : Side.WEST;
        }
        return dy > 0 ? Side.SOUTH : Side.NORTH;
    }

    /** {@code side} の反対の向き。 */
    private static Side opposite(Side side) {
        return switch (side) {
            case NORTH -> Side.SOUTH;
            case EAST -> Side.WEST;
            case SOUTH -> Side.NORTH;
            case WEST -> Side.EAST;
        };
    }

    /** {@code point} が禁止領域の {@code outward} 側の境界に達しているか越えているか。 */
    private static boolean reachesBoundary(Point point, Side outward, Rect forbidden) {
        return switch (outward) {
            case NORTH -> point.y() <= forbidden.y();
            case EAST -> point.x() >= forbidden.right();
            case SOUTH -> point.y() >= forbidden.bottom();
            case WEST -> point.x() <= forbidden.x();
        };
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
