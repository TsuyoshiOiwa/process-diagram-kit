package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import java.util.HashSet;
import java.util.Set;

/**
 * 内部 ID の発行器 (ADR-0011 決定6)。図形と辺の 2 つの名前空間をそれぞれ独立に予約し、希望名が予約済みなら
 * 「{@code 希望名~1}」「{@code 希望名~2}」… の決定的な順で未使用の名前を返す。
 *
 * <p>予約集合を図形用と辺用に分けないと、図形と辺が同じ文字列の ID を持つ入力 (Node {@code A} と Edge {@code A}) を
 * 誤って衝突として扱う。予約は冪等で (同じノードを複数の辺が参照するのは正常)、発行は {@link Set#add} の戻り値だけに
 * 依存するので、割り当ては入力順・走査順・ハッシュ値に依存せず、同じ入力から常に同じ対応表になる。
 *
 * <p>発行器は要求 (計画) ごとに新しく作り、静的な状態を持たない。並行する要求は互いに影響しない。
 */
final class IdIssuer {

    private final Set<String> shapeNames = new HashSet<>();
    private final Set<String> edgeNames = new HashSet<>();

    /** 図形の名前空間の名前を予約する。既に予約済みでも失敗しない (参照は冪等)。 */
    void reserveShape(String name) {
        shapeNames.add(name);
    }

    /** 辺の名前空間の名前を予約する。既に予約済みでも失敗しない。 */
    void reserveEdge(String name) {
        edgeNames.add(name);
    }

    /** 図形の名前空間で希望名を発行する。空いていればそのまま、予約済みなら別名。発行した名前も予約する。 */
    String issueShape(String preferred) {
        return issue(shapeNames, preferred);
    }

    /** 辺の名前空間で希望名を発行する。空いていればそのまま、予約済みなら別名。発行した名前も予約する。 */
    String issueEdge(String preferred) {
        return issue(edgeNames, preferred);
    }

    private static String issue(Set<String> used, String preferred) {
        if (used.add(preferred)) {
            return preferred;
        }
        // n は「希望名~n」が未予約の最小の正整数。利用者が ~1 や ~3 を ID に使っていればその分は飛ぶ。
        // n > 0 でループを抜けた場合は Integer.MAX_VALUE まで空きがなかった (到達不能)
        for (int n = 1; n > 0; n++) {
            String candidate = preferred + "~" + n;
            if (used.add(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("no free internal id for " + preferred);
    }
}
