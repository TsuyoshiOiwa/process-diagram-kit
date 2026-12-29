package io.github.tsuyoshioiwa.pdk.validation;

import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.FixedRoute;
import io.github.tsuyoshioiwa.pdk.routing.RoutingShape;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * FIXED の配線前検査の入力。
 *
 * <p>固定経路は入力順のまま保持する。接続情報は辺 ID に対応させ、固定経路のない辺 ID や接続情報のない
 * 固定経路は受け付けない。図形の ID は種類をまたいで一意でなければならない。
 *
 * @param diagramId   図のID。診断に含める
 * @param fixedRoutes FIXED の固定経路。この順で検査結果を返す
 * @param connections 辺 ID ごとの両端の接続情報
 * @param shapes      図形一覧。禁止領域は要求について一度だけ計算する
 */
public record FixedRouteValidationRequest(
        String diagramId,
        List<FixedRoute> fixedRoutes,
        Map<EdgeId, FixedRouteConnection> connections,
        List<? extends RoutingShape> shapes) {

    public FixedRouteValidationRequest {
        diagramId = requireNonBlank(diagramId, "diagramId");
        fixedRoutes = immutableList(fixedRoutes, "fixedRoutes");
        connections = immutableConnections(connections);
        shapes = immutableList(shapes, "shapes");

        Set<EdgeId> fixedEdgeIds = new HashSet<>();
        for (FixedRoute fixed : fixedRoutes) {
            if (!fixedEdgeIds.add(fixed.edgeId())) {
                throw new IllegalArgumentException("duplicate fixed route edge id: " + fixed.edgeId().value());
            }
        }
        for (EdgeId edgeId : fixedEdgeIds) {
            if (!connections.containsKey(edgeId)) {
                throw new IllegalArgumentException("missing connection for fixed route edge id: " + edgeId.value());
            }
        }
        for (EdgeId edgeId : connections.keySet()) {
            if (!fixedEdgeIds.contains(edgeId)) {
                throw new IllegalArgumentException("connection for unknown fixed route edge id: " + edgeId.value());
            }
        }
        Set<String> shapeIds = new HashSet<>();
        for (RoutingShape shape : shapes) {
            if (!shapeIds.add(shape.diagnosticId())) {
                throw new IllegalArgumentException("duplicate shape id: " + shape.diagnosticId());
            }
        }
    }

    private static <T> List<T> immutableList(List<? extends T> values, String name) {
        Objects.requireNonNull(values, name);
        for (T value : values) {
            Objects.requireNonNull(value, name + " must not contain null");
        }
        return List.copyOf(values);
    }

    private static Map<EdgeId, FixedRouteConnection> immutableConnections(
            Map<EdgeId, FixedRouteConnection> connections) {
        Objects.requireNonNull(connections, "connections");
        Map<EdgeId, FixedRouteConnection> copy = new LinkedHashMap<>();
        for (Map.Entry<EdgeId, FixedRouteConnection> entry : connections.entrySet()) {
            Objects.requireNonNull(entry.getKey(), "connections key");
            Objects.requireNonNull(entry.getValue(), "connections value");
            if (copy.put(entry.getKey(), entry.getValue()) != null) {
                throw new IllegalArgumentException(
                        "duplicate connection edge id: " + entry.getKey().value());
            }
        }
        return Collections.unmodifiableMap(copy);
    }

    private static String requireNonBlank(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }
}
