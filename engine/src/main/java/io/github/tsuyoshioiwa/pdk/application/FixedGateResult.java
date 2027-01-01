package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * FIXED 検査のゲートの結果 ({@link FixedGate#check(FixedGateInput)})。FIXED 検査の診断と、探索へ進めるときの
 * FIXED の確定経路を持つ (ADR-0022 決定4)。
 *
 * <p><b>ゲート。</b>{@link #proceeds()} は ERROR が 1 件もなければ {@code true} で、AUTO・VIA の探索へ進める。
 * 侵入の警告 ({@code FIXED_FORBIDDEN_AREA_INTRUSION}) だけなら {@code true} で、指定経路は変更しない。
 * ERROR があれば {@code false} で、FIXED 検査を終えた時点で止まる (外部プロセスを起動しない)。FIXED がなければ
 * 診断は空で {@code true} (素通り)。
 *
 * <p>この型は不変で、複数スレッドから同じインスタンスを使える。
 *
 * @param diagnostics FIXED 検査の診断 ({@link Phase#FIXED_VALIDATION})。すべての FIXED のグループを集めたもの。
 *                    並びは収集順 (グループは最小辺 ID の辞書順、その中で辺 ID の辞書順、辺の中で検査の順)。
 *                    整列はしない (呼び出し側が集約の最後に {@link Diagnostics#sorted(List)} を 1 回呼ぶ)。不変。FIXED がなければ空
 * @param routes      探索へ進めるときの FIXED の確定経路。辺 ID → 点列 (始点、折れ点、終点の順。点は配置結果のものを
 *                    変えない)。並びは辺 ID の辞書順。不変。ERROR があれば空 (確定経路を公開しない)
 */
public record FixedGateResult(List<BuildDiagnostic> diagnostics, Map<EdgeId, Polyline> routes) {

    /**
     * コンストラクタ。{@code routes} は辺 ID の辞書順に並べ替えて持つ。
     *
     * @throws NullPointerException {@code diagnostics}、{@code routes}、その要素・キー・値が null の場合
     */
    public FixedGateResult {
        Objects.requireNonNull(diagnostics, "diagnostics");
        for (BuildDiagnostic diagnostic : diagnostics) {
            Objects.requireNonNull(diagnostic, "diagnostics must not contain null");
        }
        diagnostics = List.copyOf(diagnostics);
        Objects.requireNonNull(routes, "routes");
        List<EdgeId> ids = new ArrayList<>(routes.keySet());
        for (EdgeId id : ids) {
            Objects.requireNonNull(id, "routes must not contain null key");
            Objects.requireNonNull(routes.get(id), "routes must not contain null value");
        }
        ids.sort(Comparator.comparing(EdgeId::value));
        Map<EdgeId, Polyline> sorted = new LinkedHashMap<>();
        for (EdgeId id : ids) {
            sorted.put(id, routes.get(id));
        }
        routes = Collections.unmodifiableMap(sorted);
    }

    /**
     * 探索 (AUTO・VIA の配線) へ進めるか。ERROR の診断が 1 件もなければ {@code true} (ADR-0022 決定4)。
     * 独立したフラグとして持たず、{@link #diagnostics()} から判定する。
     *
     * @return ERROR がなければ {@code true}。侵入の警告だけなら {@code true}。FIXED がなければ {@code true}
     */
    public boolean proceeds() {
        return !Diagnostics.hasErrors(diagnostics);
    }
}
