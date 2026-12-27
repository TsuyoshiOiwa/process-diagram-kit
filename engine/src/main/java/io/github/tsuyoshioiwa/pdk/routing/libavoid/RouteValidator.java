package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Intersections;
import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;
import io.github.tsuyoshioiwa.pdk.routing.Obstacle;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;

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
 * <p>接続元・接続先のノードも障害物として渡されるため、経路の始点・終点はそれらの境界に触れる。
 * 内部を通ったかだけを判定し、境界への接触は違反としない (許容接触を業務上の規則で判断するのは
 * validation の責務)。
 */
final class RouteValidator {

    private RouteValidator() {
    }

    /**
     * 経路を検証する。
     *
     * @param edge      依頼した辺
     * @param route     返った経路
     * @param obstacles 硬い障害物の一覧 (接続点を持つノードを含む)
     * @return 違反している場合だけその理由。制約を満たしていれば空
     */
    static Optional<String> validate(RouteRequest edge, Polyline route, List<Obstacle> obstacles) {
        List<String> violations = new ArrayList<>(2);
        if (!samePoint(route.start(), edge.source().position())) {
            violations.add("始点 " + route.start() + " が接続元 " + edge.source().position() + " に一致しない");
        }
        if (!samePoint(route.end(), edge.target().position())) {
            violations.add("終点 " + route.end() + " が接続先 " + edge.target().position() + " に一致しない");
        }
        List<String> crossed = new ArrayList<>();
        for (Obstacle obstacle : obstacles) {
            if (crossesAnySegment(route, obstacle.bounds())) {
                crossed.add(obstacle.id());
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

    private static boolean crossesAnySegment(Polyline route, Rect bounds) {
        for (Segment segment : route.segments()) {
            if (Intersections.crossesInterior(segment, bounds)) {
                return true;
            }
        }
        return false;
    }
}
