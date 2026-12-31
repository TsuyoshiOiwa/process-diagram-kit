package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;

import java.util.Objects;
import java.util.Optional;

/**
 * 必須通過点の仮想要素 (ADR-0012 決定6)。退化した線 (幅 0 × 高さ 1、または幅 1 × 高さ 0) の本体と、その対向する辺の
 * 中心に置いた 2 つのピン (到着側・出発側)。ピンの座標は必須点そのものなので、直進する経路は必須点を正確に通る。
 *
 * <p>{@code routing.libavoid} の内部の型で、公開の {@code RoutingRequest.shapes} には載せない。{@code Node} の
 * 検証を緩めて通さず、利用者の障害物にもしない (再検証の禁止領域は元の図形だけから作る)。余白は 0。
 * 幅・高さ 0 や退化した軸側のピンは server が異常終了させるので、{@link #of} は
 * {@link ThroughDirection#supported} で排除する。
 *
 * @param id        ELK グラフの ID ({@link IdIssuer} が発行。別名のことがある)
 * @param body      本体。中心が必須点
 * @param arrival   到着側のピン (前の区間の終点)。必須点の座標
 * @param departure 出発側のピン (次の区間の始点)。必須点の座標
 */
record ViaDummy(NodeId id, Rect body, Endpoint arrival, Endpoint departure) {

    ViaDummy {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(body, "body");
        Objects.requireNonNull(arrival, "arrival");
        Objects.requireNonNull(departure, "departure");
    }

    /** {@code direction} で必須点 {@code via} を通る仮想要素。方式の対象外なら空 ({@link ThroughDirection#supported})。 */
    static Optional<ViaDummy> of(NodeId id, Point via, ThroughDirection direction) {
        Rect body = ThroughDirection.lineBody(via, direction);
        if (!ThroughDirection.supported(body, direction.arrival, direction.departure)) {
            return Optional.empty();
        }
        return Optional.of(new ViaDummy(id, body,
                new Endpoint(id, via, direction.arrival),
                new Endpoint(id, via, direction.departure)));
    }

    boolean isSupported() {
        return ThroughDirection.supported(body, arrival.side(), departure.side());
    }
}
