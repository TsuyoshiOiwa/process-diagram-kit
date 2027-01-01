package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.routing.Endpoint;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 通過可能なノード ({@link Node#obstacle()} が false) の接続点の仮想要素 (ADR-0020「影響と検証事項」)。
 * VIA の仮想要素 ({@link ViaDummy}) の A-line を応用し、接続点 1 つにつき退化した線を 1 つ置く。
 * 東西の接続点は幅 0 × 高さ 1 の縦線、南北の接続点は幅 1 × 高さ 0 の横線。中心を接続点に一致させ、
 * 指定された辺 ({@link Endpoint#side()}) にだけピンを 1 つ置く。ピンの座標は接続点そのものなので、
 * 経路の始点・終点は接続点から動かない。両軸 0 にはならない (幅 0 の南北ピン、高さ 0 の東西ピンは
 * server が異常終了させるので {@link ThroughDirection#supported} で排除する)。
 *
 * <p>false のノードの本体は探索用の矩形に登録しないので、そのノードを指す辺の端はこの仮想要素のピンに接続する。
 * 余白は 0。VIA の必須点・経路分割数には数えない。{@code routing.libavoid} の内部の型で、公開の
 * {@code RoutingRequest.nodes} には載せない。検証 (接続点の一致、接続方向、禁止領域) は元の辺と元のノードで
 * 行うので、この型は ELK のグラフへの変換と内部 ID の復元だけに関わる。
 *
 * @param id       ELK グラフの ID ({@link IdIssuer} が発行。利用者の ID と衝突したら別名のことがある)
 * @param endpoint 元の接続点 (利用者が指定したノード ID・座標・向き)。座標と向きはピンに引き継ぎ、ノード ID は復元と説明に使う
 */
record EndpointDummy(NodeId id, Endpoint endpoint) {

    /** 内部 ID の希望名の接頭辞。VIA の仮想要素 ({@code __via__}) と区別する。 */
    static final String PREFIX = "__end__";

    EndpointDummy {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(endpoint, "endpoint");
        if (!supported(endpoint)) {
            // 東西 → 縦線、南北 → 横線なので到達しない (防御)
            throw new IllegalStateException("unsupported endpoint dummy for side " + endpoint.side());
        }
    }

    /** 接続点 {@code endpoint} の仮想要素。内部 ID は呼び出し側が {@link IdIssuer} で発行したもの。 */
    private static EndpointDummy of(NodeId id, Endpoint endpoint) {
        return new EndpointDummy(id, endpoint);
    }

    /** 希望名。接続点 (ノード ID・向き・座標) だけから決まるので、辺の入力順に依存しない。 */
    static String preferredName(Endpoint endpoint) {
        Point position = endpoint.position();
        return PREFIX + endpoint.nodeId().value() + ViaPlan.SEPARATOR + endpoint.side() + ViaPlan.SEPARATOR
                + position.x() + "," + position.y();
    }

    /**
     * 配線する辺の両端のうち、通過可能なノードを指す接続点に仮想要素を発行する。順序は辺の入力順
     * (辺ごとに接続元、接続先) で最初に現れた順。同じ接続点 (ノード ID・位置・向きが等しい) を複数の辺が
     * 共有するときは 1 つにまとめ、ピンも共有する (true のノードの同じ接続点が 1 つのポートを共有するのと同じ)。
     * 向きが違えば別の接続点なので別の仮想要素になる。要求にない ID はここでは扱わず、変換のときに拒否される。
     *
     * @param nodes  元の図形。通過可否の判定に使う
     * @param edges  配線する辺 (起動前検査を通ったもの)。拒否した辺の接続点には仮想要素を作らない
     * @param issuer 内部 ID の発行器。図形の名前空間の利用者の ID は予約済みであること
     * @return 仮想要素。最初に現れた順。通過可能なノードを指す接続点がなければ空
     */
    static List<EndpointDummy> issue(List<Node> nodes, List<RouteRequest> edges, IdIssuer issuer) {
        Set<NodeId> passable = new HashSet<>();
        for (Node node : nodes) {
            if (!node.obstacle()) {
                passable.add(node.id());
            }
        }
        Map<Endpoint, EndpointDummy> dummies = new LinkedHashMap<>();
        for (RouteRequest edge : edges) {
            for (Endpoint end : new Endpoint[] {edge.source(), edge.target()}) {
                if (passable.contains(end.nodeId()) && !dummies.containsKey(end)) {
                    dummies.put(end, of(new NodeId(issuer.issueShape(preferredName(end))), end));
                }
            }
        }
        return List.copyOf(dummies.values());
    }

    private static boolean supported(Endpoint endpoint) {
        return ThroughDirection.supported(body(endpoint), endpoint.side(), endpoint.side());
    }

    /** 本体。中心が接続点の退化した線。呼ぶたびに新しい矩形。 */
    Rect body() {
        return body(endpoint);
    }

    /** ピン。仮想要素の ID を持つ接続点で、座標と向きは元の接続点と同じ。ELK のグラフでは辺の端はこのピンになる。 */
    Endpoint pin() {
        return new Endpoint(id, endpoint.position(), endpoint.side());
    }

    private static Rect body(Endpoint endpoint) {
        return ThroughDirection.lineBody(endpoint.position(), endpoint.side());
    }
}
