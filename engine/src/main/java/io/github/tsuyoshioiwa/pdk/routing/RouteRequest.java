package io.github.tsuyoshioiwa.pdk.routing;

import io.github.tsuyoshioiwa.pdk.geometry.Point;

import java.util.List;
import java.util.Objects;

/**
 * 自動配線で経路を求めるエッジ1本。配線方式は {@code viaPoints} の空だけで区別する (ADR-0012 決定1)。
 *
 * <ul>
 *   <li>AUTO -- {@code viaPoints} が空。接続元から接続先までの全経路を配線エンジンが決める。</li>
 *   <li>VIA -- {@code viaPoints} が空でない。始点から終点まで、指定した点を指定順に必ず通り、その間を自動配線する。
 *       各点で曲がる必要はなく、点そのものの 90 度の折れは表現しない (折れは点の外で起きる)。必須点の削除・並べ替え・
 *       座標の丸め・補正、失敗時の AUTO への切替はしない。通れない場合はそのエッジだけの失敗
 *       ({@link RouteFailureKind#UNSATISFIABLE_CONSTRAINT}) として返す。</li>
 * </ul>
 *
 * <p>VIA を扱えない {@link EdgeRouter} 実装は、{@code viaPoints} が空でないエッジに
 * {@link RouteFailureKind#UNSUPPORTED_CONSTRAINT} を返す (ADR-0012 決定3)。AUTO と VIA を同じ
 * {@link RoutingRequest} に混在させられる。
 *
 * <p>返却経路 ({@link RouteResult.Routed#route()}) は必須点を頂点として保持する (直線上の点も)。
 *
 * @param edgeId    エッジのID
 * @param source    接続元
 * @param target    接続先
 * @param viaPoints 必須通過点。通過する順序。図全体の座標系。空なら AUTO。不変コピーを持つ
 */
public record RouteRequest(EdgeId edgeId, Endpoint source, Endpoint target, List<Point> viaPoints) {

    /**
     * AUTO のエッジを作るコンストラクタ。{@code viaPoints} は空になる。
     *
     * @param edgeId エッジのID
     * @param source 接続元
     * @param target 接続先
     * @throws NullPointerException {@code edgeId}、{@code source} または {@code target} が null の場合
     */
    public RouteRequest(EdgeId edgeId, Endpoint source, Endpoint target) {
        this(edgeId, source, target, List.of());
    }

    /**
     * コンストラクタ。
     *
     * @throws NullPointerException {@code edgeId}、{@code source}、{@code target}、{@code viaPoints} が null、
     *         または {@code viaPoints} に null が含まれる場合
     */
    public RouteRequest {
        Objects.requireNonNull(edgeId, "edgeId");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(target, "target");
        viaPoints = copyViaPoints(viaPoints);
    }

    private static List<Point> copyViaPoints(List<Point> viaPoints) {
        Objects.requireNonNull(viaPoints, "viaPoints");
        for (Point point : viaPoints) {
            Objects.requireNonNull(point, "viaPoints must not contain null");
        }
        return List.copyOf(viaPoints);
    }

    /**
     * このエッジの配線方式が VIA (必須点がある) か。
     *
     * @return {@code viaPoints} が空でなければ {@code true} (VIA)。空なら {@code false} (AUTO)
     */
    public boolean isVia() {
        return !viaPoints.isEmpty();
    }
}
