package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFailureKind;

import java.util.List;

/**
 * グラフ全体の失敗を構造化して持つ (ADR-0011 決定7)。対象のエッジ・ノードは ELK グラフの ID (内部 ID のことがある) を
 * 型付きの値のまま持ち、理由の文字列には埋め込まない。VIA の層が対応表で元の辺 ID と番号に戻してから、
 * 1 箇所で文字列化する ({@link ViaRouting#toFailure})。内部 ID を文字列に混ぜると、利用者が {@code #} や {@code __via__} を
 * ID に使っているときに文言から ID の境界を復元できなくなる。
 */
sealed interface GraphFailure permits GraphFailure.Process, GraphFailure.Moved, GraphFailure.MissingRoute,
        GraphFailure.DuplicatedRoute, GraphFailure.NonFinite, GraphFailure.NonOrthogonal {

    /** プロセスの起動・通信・期限の失敗。{@code reason} は ELK の例外から分類した完成した文言で、ID を含まない。 */
    record Process(RoutingFailureKind kind, String reason) implements GraphFailure {
    }

    /**
     * 配線の前後でノード・ポートの位置・寸法が変わった。
     *
     * @param node   変わったノードの ELK グラフの ID
     * @param detail ID を含まない説明 (「位置・寸法が変わった: [...] (配線前 [...])」「ポート 0 の位置が変わった: …」「ポート数が変わった」)
     */
    record Moved(NodeId node, String detail) implements GraphFailure {
    }

    /** 応答にエッジの経路がない。server は全コネクタを必ず出力するので、欠落は経路探索の失敗ではなくプロトコルの問題。 */
    record MissingRoute(EdgeId edge) implements GraphFailure {
    }

    /** 応答にエッジの経路が 2 つ以上ある (ADR-0012 決定9)。 */
    record DuplicatedRoute(EdgeId edge, int sections) implements GraphFailure {
    }

    /** 経路に有限でない座標が含まれる。 */
    record NonFinite(EdgeId edge, String message) implements GraphFailure {
    }

    /** 経路が水平・垂直でない。端点の補正で隠さない (ADR-0004 決定2)。 */
    record NonOrthogonal(EdgeId edge, List<Point> points) implements GraphFailure {
    }

    /** 失敗の種別。プロセスの失敗以外は {@link RoutingFailureKind#PROTOCOL_ERROR}。 */
    default RoutingFailureKind kind() {
        return this instanceof Process process ? process.kind() : RoutingFailureKind.PROTOCOL_ERROR;
    }
}
