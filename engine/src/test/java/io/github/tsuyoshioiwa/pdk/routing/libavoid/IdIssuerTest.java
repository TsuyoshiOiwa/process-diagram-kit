package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link IdIssuer} (ADR-0011 決定6)。2 つの名前空間、決定的な別名、冪等な予約。
 */
class IdIssuerTest {

    @Test
    void 図形と辺は独立した名前空間を持つ() {
        IdIssuer issuer = new IdIssuer();
        issuer.reserveShape("A");

        assertEquals("A", issuer.issueEdge("A"), "辺の名前空間の A は図形の A と無関係");
        assertEquals("A~1", issuer.issueShape("A"), "図形の A は予約済みなので別名");
    }

    @Test
    void 別名は希望名に未使用の最小の正整数を付ける() {
        IdIssuer issuer = new IdIssuer();
        issuer.reserveEdge("X");
        issuer.reserveEdge("X~1");
        issuer.reserveEdge("X~3");

        assertEquals("X~2", issuer.issueEdge("X"), "~1 と ~3 は使用済みなので ~2");
        assertEquals("X~3~1", issuer.issueEdge("X~3"), "希望名自体に ~n が付いていても同じ規則");
        assertEquals("Y", issuer.issueEdge("Y"), "空いていればそのまま");
        assertEquals("Y~1", issuer.issueEdge("Y"), "発行済みの名前も予約される");
    }

    @Test
    void 予約は冪等で発行は予約集合だけから決まる() {
        IdIssuer thrice = new IdIssuer();
        thrice.reserveShape("N");
        thrice.reserveShape("N");
        thrice.reserveShape("N");
        thrice.reserveEdge("E");
        thrice.reserveEdge("E");

        IdIssuer once = new IdIssuer();
        once.reserveEdge("E");
        once.reserveShape("N");

        assertEquals("N~1", thrice.issueShape("N"), "同じ名前を何度予約しても別名の番号は変わらない");
        assertEquals("N~1", once.issueShape("N"), "予約の順序によらない");
        assertEquals("E~1", once.issueEdge("E"));
        assertEquals("E~1", thrice.issueEdge("E"));
    }
}
