package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Intersections;
import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingShape;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 配線エンジンから返った経路が、依頼した制約を満たしているかを検証する。
 *
 * <p>libavoid は経路を見つけられない場合に失敗を返さず、障害物を横切る直線 (端点が図形の中心付近にずれた
 * ものもある) を返す (ELK 0.12.2 同梱の libavoid-server v0.3.1 で確認)。黙って受け入れず、
 * {@code UNSATISFIABLE_CONSTRAINT} にするための判定をここに置く。
 *
 * <p>図形の検証には禁止領域 {@link RoutingShape#forbidden()} (= 本体 + 余白) を使う (ADR-0006 決定2・3)。
 * 検証は要求された余白そのもので行い、許容を置かず、禁止領域を縮小しない。
 *
 * <p>接続元・接続先のノードも図形として渡されるため、経路の始点・終点はそれらの境界に触れる。
 * 内部を通ったかだけを判定し、境界への接触は違反としない (許容接触を業務上の規則で判断するのは
 * validation の責務)。
 *
 * <p>座標系を平行移動して配線エンジンへ渡して戻すと、小数を含む座標に丸め誤差が生じる
 * (例: {@code 100.1 + 1000 - 1000} は {@code 100.09999999999991})。そのまま検証すると、接続点に
 * 一致している始点・終点が接続元・接続先の内部に入ったと判定される。検証の前に {@link #snapEndpoints} で
 * 許容誤差内の端点を接続点の座標に合わせる。矩形の縮小や座標の丸めは行わず、内部判定は厳密なまま使う。
 */
final class RouteValidator {

    private RouteValidator() {
    }

    /**
     * 検証に使う図形の禁止領域。{@link RoutingShape#forbidden()} を図形について 1 回だけ計算したもの。
     * 診断の ID は {@link RoutingShape#diagnosticId()}。
     *
     * @param diagnosticId 診断文言に使う要素ID
     * @param forbidden    禁止領域
     */
    record Area(String diagnosticId, Rect forbidden) {
    }

    /**
     * 図形ごとの禁止領域を、図形の入力順で返す。{@code forbidden()} は呼び出すたびに矩形を作るので、
     * 要求についてこのメソッドを 1 回だけ呼び、結果を全辺で使い回す。
     */
    static List<Area> areas(List<? extends RoutingShape> shapes) {
        List<Area> areas = new ArrayList<>(shapes.size());
        for (RoutingShape shape : shapes) {
            areas.add(new Area(shape.diagnosticId(), shape.forbidden()));
        }
        return List.copyOf(areas);
    }

    /**
     * 経路の始点・終点を接続点に合わせる。X・Y ともに接続点との差が {@link EndpointValidator#TOLERANCE} 以下の
     * 端点だけを要求の座標に置き換え、中間点はそのまま保つ。許容誤差を超えた端点は置き換えない
     * (検証で不一致として検出する)。{@code route} は変更しない。
     *
     * @param edge  依頼した辺
     * @param route 返った経路
     * @return 端点を合わせた新しい経路
     */
    static Polyline snapEndpoints(RouteRequest edge, Polyline route) {
        List<Point> points = new ArrayList<>(route.points());
        points.set(0, aligned(route.start(), edge.source().position()));
        points.set(points.size() - 1, aligned(route.end(), edge.target().position()));
        return new Polyline(points);
    }

    /** {@code actual} が {@code requested} に一致 (許容誤差内) なら {@code requested}、そうでなければ {@code actual}。 */
    private static Point aligned(Point actual, Point requested) {
        return samePoint(actual, requested) ? requested : actual;
    }

    /**
     * 経路を検証する。
     *
     * @param edge      依頼した辺
     * @param route     返った経路 ({@link #snapEndpoints} で端点を合わせたもの)
     * @param areas     図形ごとの禁止領域 ({@link #areas})。接続点を持つノードの分を含む
     * @return 違反している場合だけその理由。制約を満たしていれば空
     */
    static Optional<String> validate(RouteRequest edge, Polyline route, List<Area> areas) {
        List<String> violations = new ArrayList<>(2);
        if (!samePoint(route.start(), edge.source().position())) {
            violations.add("始点 " + route.start() + " が接続元 " + edge.source().position() + " に一致しない");
        }
        if (!samePoint(route.end(), edge.target().position())) {
            violations.add("終点 " + route.end() + " が接続先 " + edge.target().position() + " に一致しない");
        }
        // 線分は経路ごとに 1 回だけ作り、全図形で使い回す。Polyline.segments() は呼ぶたびに全線分を
        // 生成してコピーするため、図形ごとに呼ぶと辺あたり 図形数 × 線分数 の Segment が生じる。
        // 判定は Intersections.crossesInterior(Polyline, Rect) と同じだが、折れ線の overload は内部で
        // segments() を呼ぶのでここでは使わない。再利用の範囲はこの呼び出し内だけ。
        List<Segment> segments = route.segments();
        List<String> crossed = new ArrayList<>();
        for (Area area : areas) {
            if (crossesAnySegment(segments, area.forbidden())) {
                crossed.add(area.diagnosticId());
            }
        }
        if (!crossed.isEmpty()) {
            violations.add("経路が障害物の内部を通る: " + crossed);
        }
        return violations.isEmpty() ? Optional.empty() : Optional.of(String.join(" / ", violations));
    }

    private static boolean samePoint(Point a, Point b) {
        return Math.abs(a.x() - b.x()) <= EndpointValidator.TOLERANCE
                && Math.abs(a.y() - b.y()) <= EndpointValidator.TOLERANCE;
    }

    /** {@code segments} の少なくとも 1 つが矩形の内部を通るか。最初の内部侵入で {@code true} を返す。 */
    private static boolean crossesAnySegment(List<Segment> segments, Rect bounds) {
        for (Segment segment : segments) {
            if (Intersections.crossesInterior(segment, bounds)) {
                return true;
            }
        }
        return false;
    }
}
