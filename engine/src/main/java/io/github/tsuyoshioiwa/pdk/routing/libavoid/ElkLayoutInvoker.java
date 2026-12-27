package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import org.eclipse.elk.alg.libavoid.LibavoidLayoutProvider;
import org.eclipse.elk.core.data.LayoutMetaDataService;
import org.eclipse.elk.core.util.NullElkProgressMonitor;
import org.eclipse.elk.graph.ElkNode;

/**
 * ELK のレイアウト呼び出し。{@link ElkGraphMapper} が組み立てたグラフを {@code layout()} に渡す、
 * プロセスを起動する唯一の地点。
 *
 * <p>試験ではネイティブ実行ファイルを起動せずに経路を差し込むため、ここを差し替える。
 * ELK 固有の型はこのパッケージ内に閉じる。
 */
@FunctionalInterface
interface ElkLayoutInvoker {

    /**
     * 既定の実装。ELK Libavoid のプロバイダを直接生成して {@code layout()} を呼ぶ。
     *
     * <p>先に {@link LayoutMetaDataService#getInstance()} を呼ぶことが必須。OSGi 外ではこの呼び出しが
     * {@code ElkReflect} の clone 関数を登録し、これがないと {@code layout()} 内の余白計算が
     * {@code IllegalStateException} で失敗する (ELK 0.12.2 で確認)。メタデータ自体は JDK の
     * {@code ServiceLoader} 経由で JAR 内の {@code META-INF/services} から読み込まれ、
     * {@code ElkServicePlugin} (OSGi) は不要。
     */
    ElkLayoutInvoker DEFAULT = root -> {
        LayoutMetaDataService.getInstance();
        new LibavoidLayoutProvider().layout(root, new NullElkProgressMonitor());
    };

    /**
     * グラフを配線する。経路は {@code root} 内の各エッジの最初のセクションに書き込まれる。
     * 失敗した場合は ELK の例外をそのまま投げる ({@link LibavoidFailureClassifier} が分類する)。
     *
     * @param root 配線するグラフ
     */
    void layout(ElkNode root);
}
