package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;

import java.util.List;
import java.util.Objects;

/**
 * 試験用の入力。元の辺 ID、両端の接続点、順序付きの必須通過点を保持する (計画 09-1)。
 * 座標系は図全体。本番では {@code RouteRequest} の第 4 成分 {@code viaPoints} を使う (12)。ここは試作の入力型として残す。
 * 重複点・始終点と一致する点もそのまま保持し、黙って除去しない (V09 で意味を決める)。
 *
 * @param edgeId    元の辺の ID
 * @param source    接続元
 * @param target    接続先
 * @param viaPoints 必須通過点。通過する順序。空でない
 */
record ViaEdge(EdgeId edgeId, Endpoint source, Endpoint target, List<Point> viaPoints) {

    ViaEdge {
        Objects.requireNonNull(edgeId, "edgeId");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(target, "target");
        viaPoints = List.copyOf(viaPoints);
        if (viaPoints.isEmpty()) {
            throw new IllegalArgumentException("viaPoints must not be empty");
        }
    }

    /** 経路がたどるべき点列。始点・必須通過点・終点。 */
    List<Point> waypoints() {
        List<Point> points = new java.util.ArrayList<>(viaPoints.size() + 2);
        points.add(source.position());
        points.addAll(viaPoints);
        points.add(target.position());
        return List.copyOf(points);
    }
}
