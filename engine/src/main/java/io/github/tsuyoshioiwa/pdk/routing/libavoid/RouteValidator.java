package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.RouteConstraints;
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
 * <p>判定のうち、禁止領域 (本体 + 余白) の内部を通らないこと、出口規則 (接続点から指定方向へ直進して抜けるまでの
 * 区間だけを自分の接続ノードについて許容する)、接続方向の一致は {@link RouteConstraints} に置く
 * (ADR-0006 決定4・5)。FIXED の固定経路の検査 (validation) は、禁止領域の計算と内部交差の判定、辺上の判定
 * ({@link Endpoint#isOnEdge})、接続点との一致の比較 ({@link Endpoint#matches}) を共有するが、直交を前提とする
 * 向きと出口の走査は使わず、斜線を許容する走査を validation に置く (ADR-0009)。このクラスは端点の不一致と、
 * 判定結果をエッジ単位の失敗の理由の文言に組み立てることを担う。
 *
 * <p>境界への接触は違反としない (許容接触を業務上の規則で判断するのは validation の責務)。
 *
 * <p>座標系を平行移動して配線エンジンへ渡して戻すと、小数を含む座標に丸め誤差が生じる
 * (例: {@code 100.1 + 1000 - 1000} は {@code 100.09999999999991})。そのまま検証すると、接続点に
 * 一致している始点・終点が接続元・接続先の内部に入ったと判定される。検証の前に {@link #snapEndpoints} で
 * 許容誤差内の端点を接続点の座標に合わせる。矩形の縮小や座標の丸めは行わず、内部判定は厳密なまま使う。
 * この補正は ELK の応答のためだけのもので、利用者が指定した FIXED の固定経路には適用しない。
 */
final class RouteValidator {

    private RouteValidator() {
    }

    /** 長さ 0 でない区間が一つもない経路の理由。向き違反の代わりに、向きを判定できない事実を出す。 */
    private static final String NO_EFFECTIVE_SEGMENT = "経路に長さ 0 でない区間がない (接続方向を確認できない)";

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
        points.set(0, aligned(route.start(), edge.source()));
        points.set(points.size() - 1, aligned(route.end(), edge.target()));
        return new Polyline(points);
    }

    /** {@code actual} が接続点 {@code requested} に一致 (許容誤差内) なら要求の座標、そうでなければ {@code actual}。 */
    private static Point aligned(Point actual, Endpoint requested) {
        return requested.matches(actual) ? requested.position() : actual;
    }

    /**
     * 経路を検証する。始点・終点が接続点に一致すること、禁止領域の内部を通らないこと (出口規則で許容される
     * 区間を除く)、接続方向に合っていることを確認する。長さ 0 でない区間が一つもない経路は、向きを判定できないので
     * 「長さのある区間がない」ことを理由に返す (始点と終点が一致する自己ループなど、端点の一致だけでは弾けない)。
     *
     * @param edge      依頼した辺
     * @param route     返った経路 ({@link #snapEndpoints} で端点を合わせたもの)
     * @param areas     図形ごとの禁止領域 ({@link RouteConstraints#forbiddenAreas})。接続点を持つノードの分を含む
     * @return 違反している場合だけその理由。制約を満たしていれば空
     */
    static Optional<String> validate(RouteRequest edge, Polyline route, List<RouteConstraints.ForbiddenArea> areas) {
        List<String> violations = new ArrayList<>(4);
        if (!edge.source().matches(route.start())) {
            violations.add("始点 " + route.start() + " が接続元 " + edge.source().position() + " に一致しない");
        }
        if (!edge.target().matches(route.end())) {
            violations.add("終点 " + route.end() + " が接続先 " + edge.target().position() + " に一致しない");
        }
        RouteConstraints.Violations found = RouteConstraints.check(edge, route, areas);
        for (RouteConstraints.DirectionViolation direction : found.directions()) {
            violations.add(describe(edge, direction));
        }
        if (found.noEffectiveSegment()) {
            violations.add(NO_EFFECTIVE_SEGMENT);
        }
        if (!found.crossedIds().isEmpty()) {
            violations.add("経路が障害物の内部を通る: " + found.crossedIds());
        }
        return violations.isEmpty() ? Optional.empty() : Optional.of(String.join(" / ", violations));
    }

    /** 接続方向の違反の理由。どちらの端で、指定された向きと、実際に進んだ向きを出す。 */
    private static String describe(RouteRequest edge, RouteConstraints.DirectionViolation direction) {
        return switch (direction.end()) {
            case SOURCE -> "接続元 " + edge.source().nodeId().value() + " の " + direction.expected()
                    + " 辺から出ていない (最初の区間の向き: " + direction.actual() + ")";
            case TARGET -> "接続先 " + edge.target().nodeId().value() + " の " + direction.expected()
                    + " 辺から入っていない (最後の区間の向き: " + direction.actual() + ")";
        };
    }
}
