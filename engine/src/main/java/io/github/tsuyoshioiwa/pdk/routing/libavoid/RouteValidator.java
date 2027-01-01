package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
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
 * {@code UNSATISFIABLE_CONSTRAINT} にするための判定をここに置く。禁止領域・出口規則・接続方向の判定は
 * {@link RouteConstraints} に委譲し (ADR-0006 決定4・5)、このクラスは端点の不一致と、判定結果をエッジ単位の
 * 失敗の理由の文言に組み立てることを担う。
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
     * <p>座標系を平行移動して渡して戻すと小数を含む座標に丸め誤差が生じる (例: {@code 100.1 + 1000 - 1000} は
     * {@code 100.09999999999991})。そのまま検証すると、接続点に一致している始点・終点が接続元・接続先の内部に
     * 入ったと判定されるため、検証の前に合わせる (ADR-0004 決定1)。矩形の縮小や座標の丸めは行わない。
     * ELK の応答のためだけの補正で、利用者が指定した FIXED の固定経路には適用しない。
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
     * AUTO の辺と、連結後の VIA の経路 (元の辺・元の図形で) に使う。
     *
     * @param edge      依頼した辺
     * @param route     返った経路 ({@link #snapEndpoints} で端点を合わせたもの)
     * @param areas     図形ごとの禁止領域 ({@link RouteConstraints#forbiddenAreas})。{@link Node#obstacle()} が true の
     *                  ノードの分だけを含み、false のノードの分はない。接続元・接続先のノードの分も、true なら含まれる
     * @return 違反している場合だけその理由。制約を満たしていれば空
     */
    static Optional<String> validate(RouteRequest edge, Polyline route, List<RouteConstraints.ForbiddenArea> areas) {
        List<String> violations = new ArrayList<>(4);
        violations.addAll(endpointViolations(edge, route));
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

    /**
     * VIA の区間 (分割辺) の局所検査 (ADR-0012 決定10、ADR-0013 決定2)。両端がその区間のポートに一致することと、
     * 長さ 0 でない区間があることだけを見る。禁止領域・出口規則・接続方向は見ない。区間単位で {@link #validate} を
     * 使うと、接続元の余白の帯の中から始まる第 2 区間 (V07 の (102,110)) を誤って侵入にするためである。
     * 理由の文言は AUTO と同じ ({@link #NO_EFFECTIVE_SEGMENT}、始点・終点の不一致)。
     *
     * @param segment 区間 (内部 ID の辺。両端は元の接続点か仮想要素のピン)
     * @param route   返った経路 ({@link #snapEndpoints} で端点を合わせたもの)
     * @return 違反している場合だけその理由。制約を満たしていれば空
     */
    static Optional<String> validateSegment(RouteRequest segment, Polyline route) {
        List<String> violations = endpointViolations(segment, route);
        if (route.segments().stream().noneMatch(segment1 -> segment1.from().x() != segment1.to().x()
                || segment1.from().y() != segment1.to().y())) {
            violations.add(NO_EFFECTIVE_SEGMENT);
        }
        return violations.isEmpty() ? Optional.empty() : Optional.of(String.join(" / ", violations));
    }

    /** 始点・終点が接続点に一致しないことの理由。接続元、接続先の順。 */
    private static List<String> endpointViolations(RouteRequest edge, Polyline route) {
        List<String> violations = new ArrayList<>(2);
        if (!edge.source().matches(route.start())) {
            violations.add("始点 " + route.start() + " が接続元 " + edge.source().position() + " に一致しない");
        }
        if (!edge.target().matches(route.end())) {
            violations.add("終点 " + route.end() + " が接続先 " + edge.target().position() + " に一致しない");
        }
        return violations;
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
