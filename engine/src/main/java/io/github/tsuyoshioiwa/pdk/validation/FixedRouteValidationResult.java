package io.github.tsuyoshioiwa.pdk.validation;

import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.FixedRoute;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * FIXED の配線前検査の結果。辺ごとの診断と、描画に進められる固定経路を保持する。
 *
 * <p>描画可否は診断リストが空かどうかではなく、ERROR の有無で決める。WARNING だけの辺は描画対象に含める。
 * 描画対象の固定経路は入力の点列をそのまま保持し、補正・削除・再配線しない。
 *
 * @param diagramId 図のID
 * @param edges     固定経路の入力順の検査結果
 */
public record FixedRouteValidationResult(String diagramId, List<EdgeValidation> edges) {

    /** 1 本の FIXED の辺の検査結果。 */
    public record EdgeValidation(FixedRoute fixedRoute, List<FixedRouteDiagnostic> diagnostics) {

        public EdgeValidation {
            Objects.requireNonNull(fixedRoute, "fixedRoute");
            diagnostics = List.copyOf(Objects.requireNonNull(diagnostics, "diagnostics"));
            for (FixedRouteDiagnostic diagnostic : diagnostics) {
                Objects.requireNonNull(diagnostic, "diagnostics must not contain null");
            }
        }

        /** 辺のID。 */
        public EdgeId edgeId() {
            return fixedRoute.edgeId();
        }

        /** 固定経路 (入力そのまま)。 */
        public Polyline route() {
            return fixedRoute.route();
        }

        /** ERROR の診断があるか。 */
        public boolean hasError() {
            return diagnostics.stream()
                    .anyMatch(diagnostic -> diagnostic.severity() == FixedRouteDiagnostic.Severity.ERROR);
        }

        /** 描画に進められるか。WARNING だけ、または診断なしなら {@code true}。 */
        public boolean drawable() {
            return !hasError();
        }
    }

    public FixedRouteValidationResult {
        Objects.requireNonNull(diagramId, "diagramId");
        if (diagramId.isBlank()) {
            throw new IllegalArgumentException("diagramId must not be blank");
        }
        edges = List.copyOf(Objects.requireNonNull(edges, "edges"));
        for (EdgeValidation edge : edges) {
            Objects.requireNonNull(edge, "edges must not contain null");
        }
    }

    /** 描画に進められる固定経路。入力順で、元の点列と順序をそのまま保つ。 */
    public List<FixedRoute> drawableRoutes() {
        List<FixedRoute> drawable = new ArrayList<>();
        for (EdgeValidation edge : edges) {
            if (edge.drawable()) {
                drawable.add(edge.fixedRoute());
            }
        }
        return List.copyOf(drawable);
    }

    /** すべての辺の診断を、辺の入力順・診断の生成順で並べた一覧。 */
    public List<FixedRouteDiagnostic> diagnostics() {
        List<FixedRouteDiagnostic> all = new ArrayList<>();
        for (EdgeValidation edge : edges) {
            all.addAll(edge.diagnostics());
        }
        return List.copyOf(all);
    }
}
