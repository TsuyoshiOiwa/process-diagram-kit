package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 1 試行の起動の結果 ({@link LibavoidEdgeRouter#launch})。プロトコル層 (変換、起動、ノード不変の確認、応答の形式) までを
 * 担い、辺ごとの意味の検証 (接続方向、禁止領域、接合、通過順) は {@link ViaRouting} が行う。
 */
sealed interface LaunchResult permits LaunchResult.Launched, LaunchResult.Failed {

    /**
     * 配線が完了し、送った辺すべてに経路がある。
     *
     * @param routes 内部 ID → 経路。送った辺の順序
     */
    record Launched(Map<EdgeId, RoutePair> routes) implements LaunchResult {
        public Launched {
            routes = Collections.unmodifiableMap(new LinkedHashMap<>(routes));
        }
    }

    /** グラフ全体の失敗。個別の経路は返さない。 */
    record Failed(GraphFailure failure) implements LaunchResult {
    }
}

/**
 * 1 辺の応答。生の経路と、端点を接続点に合わせた経路。
 *
 * @param raw     平行移動を戻しただけの経路 (補正前)
 * @param snapped {@link RouteValidator#snapEndpoints} で端点を合わせた経路
 */
record RoutePair(Polyline raw, Polyline snapped) {
}
