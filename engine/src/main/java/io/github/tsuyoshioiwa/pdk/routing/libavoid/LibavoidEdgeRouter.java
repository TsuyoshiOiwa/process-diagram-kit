package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.EdgeRouter;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import org.eclipse.elk.alg.libavoid.options.LibavoidOptions;
import org.eclipse.elk.alg.libavoid.server.LibavoidServerPool;
import org.eclipse.elk.graph.ElkEdge;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * ELK Libavoid ({@code org.eclipse.elk.alg.libavoid}) を使う {@link EdgeRouter}。
 *
 * <p>ELK 固有の型 (ElkNode、ElkPort、KVectorChain など) はこのパッケージ内で変換し、外へ公開しない。
 * libavoid を別のライブラリへ置き換える場合も、変更はこのパッケージに閉じる。
 *
 * <p>連携方式 (ELK 0.12.2 で確認)。Java 側が JAR 内蔵のネイティブ実行ファイル
 * {@code libavoid-server} を一時ファイルへ展開して起動し、標準入出力でグラフと経路をやり取りする。
 * 1回の要求でグラフ全体を渡し、結果は入力の辺一覧から組み立てる。OSGi 外で動かす場合は
 * {@code LayoutMetaDataService.getInstance()} を先に呼ぶ必要がある ({@link ElkLayoutInvoker#DEFAULT} の説明)。
 *
 * <h2>実装上の規則</h2>
 * 実測で決めた規則 (要求ごとに新規プロセスで配線する、座標系を {@link #COORDINATE_OFFSET} だけ
 * 平行移動する ({@link ElkGraphMapper})、マイクロレイアウトを省く、返った経路を検証する ({@link RouteValidator})、
 * 余白は探索用バッファで表す、固定経路は渡さない (ADR-0003 決定7)) の条件と、守らないときの影響は
 * {@code docs/design/engine/routing/libavoid.md}「守る条件」にまとめている。返った経路の検証は、libavoid が経路を
 * 見つけられないときに失敗を返さず障害物を横切る直線を返すため、黙って受け入れず {@code UNSATISFIABLE_CONSTRAINT}
 * とする (その辺だけ)。始点・終点は平行移動から戻したときの丸め誤差を許容誤差内だけ接続点に合わせてから検証する
 * ({@link RouteValidator#snapEndpoints})。
 *
 * <p>処理は 2 つの層に分ける。このクラスの {@link #launch} は 1 試行 (1 回のプロセス起動) のプロトコル層で、
 * 変換・起動・プロセスの破棄・ノード不変の確認・応答の形式 (欠落、重複、非有限、非直交) までを担い、失敗は
 * {@link GraphFailure} として構造化して返す。VIA の展開、復元、再検査、再探索、結果の組み立ては {@link ViaRouting} が
 * 行う (ADR-0012、ADR-0013)。内部 ID を理由の文字列に埋め込まず、対応表で元に戻してから文字列化する (ADR-0011 決定7)。
 * 通過可能なノード ({@link Node#obstacle()} が false) の本体は探索用の矩形に渡さず、使う接続点にだけ仮想要素
 * ({@link EndpointDummy}) を置く。Pool の外周への接続と、Pool の内部を横切る別の辺が同じグラフで配線できる
 * (ADR-0020「影響と検証事項」)。
 *
 * <p>失敗の分類は {@link LibavoidFailureClassifier}、接続点の検証は {@link EndpointValidator} による。
 * グラフ全体の失敗では個別の結果を返さない (ADR-0002 決定5)。
 *
 * <p>この実装が返す失敗の種別。グラフ全体は {@link RoutingFailureKind} の 5 種別。辺単位は
 * {@link io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind#INVALID_ENDPOINT} (配線の前)、
 * {@link io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind#UNSATISFIABLE_CONSTRAINT} (起動前の必須点の不成立と
 * 配線後の検証)、{@link io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind#UNSUPPORTED_CONSTRAINT} (方式の対象外の
 * 仮想要素・ピン。通常は生成されない) の 3 つ。{@link io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind#NO_ROUTE}
 * は返さない (ADR-0003 決定3。経路探索の失敗は障害物を横切る直線として返り、{@code UNSATISFIABLE_CONSTRAINT} として検出される)。
 *
 * <p>このクラスはスレッド安全。配線は JVM 内で直列化する (ELK のプロセスプールが静的に共有されるため)。
 * インスタンスは不変で、{@link #close()} は冪等。
 */
public final class LibavoidEdgeRouter implements EdgeRouter, AutoCloseable {

    /**
     * ELK のグラフ全体に加える平行移動量 (px)。原点のダミーノード (バッファ込みで約 8×8px) から
     * 内容を離す。結果は平行移動について不変であることを確認している。VIA の必須点の座標の表現可能性
     * ({@link CoordinatePrecision}) もこの量で判定する。
     */
    static final double COORDINATE_OFFSET = 1000.0;

    /** ELK の既定のプロセス期限 ({@code processTimeout} の既定値 10000ms)。 */
    public static final Duration DEFAULT_PROCESS_TIMEOUT = Duration.ofMillis(10_000);

    /** ELK のプロセスプールは JVM で共有されるため、配線を直列化するための排他。 */
    private static final Object LOCK = new Object();

    private final ElkLayoutInvoker invoker;
    private final Duration processTimeout;

    /** 既定の設定で作る。プロセス期限は {@link #DEFAULT_PROCESS_TIMEOUT}。 */
    public LibavoidEdgeRouter() {
        this(ElkLayoutInvoker.DEFAULT, DEFAULT_PROCESS_TIMEOUT);
    }

    LibavoidEdgeRouter(ElkLayoutInvoker invoker, Duration processTimeout) {
        this.invoker = Objects.requireNonNull(invoker, "invoker");
        this.processTimeout = Objects.requireNonNull(processTimeout, "processTimeout");
    }

    /**
     * プロセス期限だけを変えた別のインスタンスを返す。元のインスタンスは変わらない。
     *
     * <p>ELK へ渡す期限はミリ秒に変換し、0 以上 {@code Integer.MAX_VALUE} 以下に丸める (ミリ秒未満は切り捨て。
     * 負数は 0、0.5ms は 0、10 秒は 10000、30 日は 2147483647)。期限切れの分類 ({@link LibavoidFailureClassifier}) は
     * 丸める前の {@link Duration} と経過時間を比べるため、丸められた場合は ELK へ渡す期限と分類に使う期限が
     * 一致しない。
     *
     * <p>期限は 1 回の外部プロセスの起動から応答までに適用される。VIA の再探索では 1 要求あたり最大 16 回起動し得て、
     * 各起動に期限が適用される (ADR-0012 決定13)。
     *
     * @param timeout 1 回の外部プロセスの起動から応答までの期限。{@code route()} の応答時間の上限ではない
     *                (他のスレッドの配線を待つ時間は含まない)
     * @return 期限だけが異なる新しいインスタンス
     * @throws NullPointerException {@code timeout} が null の場合
     * @throws ArithmeticException {@code timeout} がミリ秒で表せる範囲を超える場合 ({@link Duration#toMillis()} の制約)
     */
    public LibavoidEdgeRouter withProcessTimeout(Duration timeout) {
        return new LibavoidEdgeRouter(invoker, timeout);
    }

    /**
     * グラフ (図) 単位で配線する。AUTO と VIA を混在させた {@code request.edges()} の各エッジに同じ ID の結果を
     * ちょうど 1 件、入力と同じ順序で返す。VIA は最大 16 回の起動で再探索する (ADR-0012 決定13)。
     *
     * @param request グラフ全体の配線要求
     * @return エッジごとの結果、またはグラフ全体の失敗。null は返さない
     * @throws NullPointerException {@code request} が null の場合
     */
    @Override
    public RoutingResult route(RoutingRequest request) {
        Objects.requireNonNull(request, "request");
        synchronized (LOCK) {
            // LOCK は route() 全体で保持し、再探索中も解放しない (試行ごとにプロセスを生成・破棄する)
            try {
                return new ViaRouting(this, request).route();
            } finally {
                // 再現性のため、要求ごとにプロセスを破棄する。各試行でも破棄しているが、例外経路でも確実に破棄する。
                // 一時ファイルもここで削除される。
                disposePool();
            }
        }
    }

    /**
     * 配線に使ったプロセスを終了する。{@link #route(RoutingRequest)} のあとは常に呼ばれるので、通常は不要。
     * 冪等であり、後始末に失敗しても例外は投げない。
     */
    @Override
    public void close() {
        synchronized (LOCK) {
            disposePool();
        }
    }

    private static void disposePool() {
        try {
            LibavoidServerPool.INSTANCE.dispose();
        } catch (RuntimeException ignored) {
            // 後始末の失敗は配線結果に影響させない
        }
    }

    /**
     * 1 試行の起動 (プロトコル層)。グラフを ELK に渡して 1 回 {@code layout()} を呼び、応答の形式を検査する。
     * 辺ごとの意味の検証はしない。
     *
     * <p>処理順 ({@code docs/design/engine/routing/libavoid.md}「launch の処理順」)。
     * <ol>
     *   <li>ELK のグラフに変換し、{@code PROCESS_TIMEOUT} を設定する。true のノードは本体 (端点にならないものは事前拡張)、
     *       通過可能なノードの接続点は仮想要素、必須点は仮想要素にする。通過可能なノードの本体は登録しない。</li>
     *   <li>{@code layout()} を 1 回呼ぶ。{@code RuntimeException} は分類してグラフ全体の失敗にする。
     *       プロセスは試行 (起動) 単位で破棄する。</li>
     *   <li>配線の前後でノードとポートの位置・寸法を比べ、変わっていれば {@code PROTOCOL_ERROR}。</li>
     *   <li>辺の順に経路を読み出す。セクションがない、セクションが 2 つ以上、座標が有限でない、補正前または補正後の
     *       点列が水平・垂直でなければ、グラフ全体の {@code PROTOCOL_ERROR} として返す (その時点で打ち切り)。</li>
     * </ol>
     *
     * @param nodes  元の図形。探索用バッファはここだけから計算する
     * @param graph  この試行で送る仮想要素 (通過可能なノードの接続点、必須点) と辺
     * @return 送った辺ごとの経路、または構造化したグラフ全体の失敗
     */
    LaunchResult launch(List<Node> nodes, ViaPlan.Graph graph) {
        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(nodes, graph.endpointDummies(), graph.dummies(), graph.edges(),
                COORDINATE_OFFSET);
        mapped.root().setProperty(LibavoidOptions.PROCESS_TIMEOUT, timeoutMillis());

        long start = System.nanoTime();
        try {
            invoker.layout(mapped.root());
        } catch (RuntimeException failure) {
            Duration elapsed = Duration.ofNanos(System.nanoTime() - start);
            LibavoidFailureClassifier.Outcome outcome =
                    LibavoidFailureClassifier.classify(failure, elapsed, processTimeout);
            return new LaunchResult.Failed(new GraphFailure.Process(outcome.kind(), outcome.reason()));
        } finally {
            // 試行 (起動) 単位で破棄する。試行間で再利用すると同一入力から異なる経路が返ることがある (ADR-0003 決定1、ADR-0005)
            disposePool();
        }

        Optional<ElkGraphMapper.Moved> moved = mapped.beforeLayout()
                .differenceFrom(ElkGraphMapper.GeometrySnapshot.of(mapped.root()));
        if (moved.isPresent()) {
            return new LaunchResult.Failed(new GraphFailure.Moved(moved.get().node(), moved.get().detail()));
        }

        Map<EdgeId, RoutePair> routes = new LinkedHashMap<>();
        for (RouteRequest edge : graph.edges()) {
            ElkEdge elkEdge = mapped.edges().get(edge.edgeId());
            ElkGraphMapper.RouteRead read;
            try {
                read = ElkGraphMapper.readRoute(elkEdge, COORDINATE_OFFSET);
            } catch (IllegalArgumentException invalidCoordinate) {
                return new LaunchResult.Failed(new GraphFailure.NonFinite(edge.edgeId(), invalidCoordinate.getMessage()));
            }
            if (read instanceof ElkGraphMapper.RouteRead.Missing) {
                // server は全コネクタを必ず出力する。欠落は経路探索失敗ではなく、アダプターかプロトコルの問題
                return new LaunchResult.Failed(new GraphFailure.MissingRoute(edge.edgeId()));
            }
            if (read instanceof ElkGraphMapper.RouteRead.Duplicated duplicated) {
                return new LaunchResult.Failed(new GraphFailure.DuplicatedRoute(edge.edgeId(), duplicated.sections()));
            }
            Polyline raw = ((ElkGraphMapper.RouteRead.Present) read).route();
            if (!raw.isOrthogonal()) {
                // 端点の補正で隠さない。非直交の応答は補正の前にグラフ全体の失敗にする。
                return new LaunchResult.Failed(new GraphFailure.NonOrthogonal(edge.edgeId(), raw.points()));
            }
            // 平行移動から戻した端点の丸め誤差を接続点に合わせる
            Polyline snapped = RouteValidator.snapEndpoints(edge, raw);
            if (!snapped.isOrthogonal()) {
                return new LaunchResult.Failed(new GraphFailure.NonOrthogonal(edge.edgeId(), snapped.points()));
            }
            routes.put(edge.edgeId(), new RoutePair(raw, snapped));
        }
        return new LaunchResult.Launched(routes);
    }

    private int timeoutMillis() {
        long millis = processTimeout.toMillis();
        return (int) Math.max(0, Math.min(Integer.MAX_VALUE, millis));
    }
}
