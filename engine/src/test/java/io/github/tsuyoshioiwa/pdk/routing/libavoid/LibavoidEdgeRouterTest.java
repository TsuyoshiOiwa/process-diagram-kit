package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.routing.RoutingFixtures;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * ひな型の確認。ネイティブ実行ファイルは起動しない。
 * 実プロセスを呼ぶ結合試験は配線を実装する段階で別に作る。
 */
class LibavoidEdgeRouterTest {

    @Test
    void ひな型は未実装を明示する() {
        assertThrows(UnsupportedOperationException.class,
                () -> new LibavoidEdgeRouter().route(RoutingFixtures.labelCase()));
        assertThrows(NullPointerException.class,
                () -> new LibavoidEdgeRouter().route(null));
    }

    @Test
    void ELK_Libavoidのクラスが依存解決されている() throws ClassNotFoundException {
        Class<?> provider = Class.forName("org.eclipse.elk.alg.libavoid.LibavoidLayoutProvider");
        Class<?> server = Class.forName("org.eclipse.elk.alg.libavoid.server.LibavoidServer");

        assertEquals("org.eclipse.elk.core.AbstractLayoutProvider", provider.getSuperclass().getName());
        assertEquals("org.eclipse.elk.alg.libavoid.server.LibavoidServer", server.getName());
    }
}
