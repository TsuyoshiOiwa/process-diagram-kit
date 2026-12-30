package io.github.tsuyoshioiwa.pdk.routing.libavoid;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Polyline;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.EdgeRouter;
import io.github.tsuyoshioiwa.pdk.routing.Node;
import io.github.tsuyoshioiwa.pdk.routing.NodeId;
import io.github.tsuyoshioiwa.pdk.routing.RouteFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RouteConstraints;
import io.github.tsuyoshioiwa.pdk.routing.RouteRequest;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingFailureKind;
import io.github.tsuyoshioiwa.pdk.routing.RoutingRequest;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import io.github.tsuyoshioiwa.pdk.routing.RoutingShape;
import org.eclipse.elk.alg.libavoid.options.LibavoidOptions;
import org.eclipse.elk.alg.libavoid.server.LibavoidServerPool;
import org.eclipse.elk.graph.ElkEdge;

import java.time.Duration;
import java.util.ArrayList;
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
 * <h2>実測で決めた実装上の規則</h2>
 * <ul>
 *   <li><b>要求ごとに新規プロセスで配線する。</b> ELK のプロセスプールを再利用すると、複数の辺が
 *       相互作用するグラフで同じ入力から毎回異なる経路が返った (グリッド 5×5・29 辺で 20 回中 6 種類)。
 *       要求ごとにプロセスを破棄すると同一入力の結果が一致した (同 20 回中 1 種類)。再現性を優先し、
 *       {@link #route(RoutingRequest)} のたびにプールを破棄する。1 回あたりプロセス起動の費用
 *       (実測 50〜90ms) が加わる。</li>
 *   <li><b>座標系を平行移動する。</b> ルートに親がないとき ELK は原点に幅 0 のダミーノードを 4 つ書き、
 *       その周囲が障害物になる。原点を通るはずの直線が迂回するのを防ぐため、内容を {@link #COORDINATE_OFFSET}
 *       だけずらして渡し、結果を戻す ({@link ElkGraphMapper})。</li>
 *   <li><b>マイクロレイアウトを省く。</b> 既定では ELK がポート位置を書き換えるため
 *       {@code omitNodeMicroLayout} を指定し、配線の前後でノードとポートの位置・寸法が変わらないことを検証する。</li>
 *   <li><b>返った経路を検証する。</b> libavoid は経路を見つけられないとき、失敗を返さず障害物を横切る
 *       直線を返す。接続点への一致、長さ 0 でない区間があること、禁止領域 (本体 + 余白) の非通過、接続方向の一致を
 *       {@link RouteValidator} と {@link io.github.tsuyoshioiwa.pdk.routing.RouteConstraints} で確認し、
 *       満たさなければ黙って受け入れず {@code UNSATISFIABLE_CONSTRAINT} とする (その辺だけ)。始点・終点は、
 *       平行移動から戻したときの丸め誤差 (例: {@code 100.1 + 1000 - 1000}) を許容誤差内だけ接続点に
 *       合わせてから検証する ({@link RouteValidator#snapEndpoints})。補正で非直交の応答を隠さないよう、
 *       補正の前後で直交性を検査する。</li>
 *   <li><b>余白は本体に含めず、探索用バッファで表す。</b> 図形は本体と余白を別に持つ (ADR-0006)。libavoid には
 *       接続可ノードは本体を渡し (余白込みだと端点が動く)、{@code shapeBufferDistance} には接続可ノードの
 *       「余白 + 0.5」の最大値を明示する (余白 0 なら 0.5。0 は server が異常終了することがある)。
 *       接続できない禁止領域は、その余白がバッファを超える分だけ事前拡張して渡す ({@link ElkGraphMapper})。
 *       検証は要求された余白そのもので行う。0.5 は探索用の調整値であり、返却経路の最低離隔距離として保証しない
 *       (G より小さい距離で境界に近づく経路が実図で出るかは未確認)。</li>
 *   <li><b>固定経路は渡さない。</b> server プロトコルに固定経路を指定する指令がない。細い矩形の障害物として
 *       渡すと交差まで禁じられ、接続点に触れるときは経路が直線に退化することを確認したため、
 *       {@code fixedRoutes} を配線に使わない (ADR-0003 決定7)。</li>
 * </ul>
 *
 * <p>失敗の分類は {@link LibavoidFailureClassifier}、接続点の検証は {@link EndpointValidator} による。
 * グラフ全体の失敗では個別の結果を返さない (ADR-0002 決定5)。
 *
 * <p>この実装が返す失敗の種別。グラフ全体は {@link RoutingFailureKind} の 5 種別。辺単位は
 * {@link RouteFailureKind#INVALID_ENDPOINT} (配線の前) と {@link RouteFailureKind#UNSATISFIABLE_CONSTRAINT}
 * (配線の後の検証) の 2 つ。{@link RouteFailureKind#NO_ROUTE} は返さない (ADR-0003 決定3。経路探索の失敗は
 * 障害物を横切る直線として返り、{@code UNSATISFIABLE_CONSTRAINT} として検出される)。
 * {@link RouteFailureKind#UNSUPPORTED_CONSTRAINT} も返さない (現行は経由点の指定を受け付ける手段がない。
 * VIA を扱えない実装がその辺に返す規則は ADR-0012 決定3 で決まっており、本実装には未反映)。
 *
 * <p>このクラスはスレッド安全。配線は JVM 内で直列化する (ELK のプロセスプールが静的に共有されるため)。
 * インスタンスは不変で、{@link #close()} は冪等。
 */
public final class LibavoidEdgeRouter implements EdgeRouter, AutoCloseable {

    /**
     * ELK のグラフ全体に加える平行移動量 (px)。原点のダミーノード (バッファ込みで約 8×8px) から
     * 内容を離す。結果は平行移動について不変であることを確認している。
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
     * @param timeout 1 回の外部プロセスの起動から応答までの期限。{@code route()} の応答時間の上限ではない
     *                (他のスレッドの配線を待つ時間は含まない)
     * @return 期限だけが異なる新しいインスタンス
     * @throws NullPointerException {@code timeout} が null の場合
     * @throws ArithmeticException {@code timeout} がミリ秒で表せる範囲を超える場合 ({@link Duration#toMillis()} の制約)
     */
    public LibavoidEdgeRouter withProcessTimeout(Duration timeout) {
        return new LibavoidEdgeRouter(invoker, timeout);
    }

    @Override
    public RoutingResult route(RoutingRequest request) {
        Objects.requireNonNull(request, "request");
        synchronized (LOCK) {
            try {
                return routeLocked(request);
            } finally {
                // 再現性のため、要求ごとにプロセスを破棄する (クラスの説明)。一時ファイルもここで削除される。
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

    private RoutingResult routeLocked(RoutingRequest request) {
        if (request.edges().isEmpty()) {
            // 外部プロセスを起動せず、結果なしで完了 (ADR-0002 決定5)
            return new RoutingResult.Completed(List.of());
        }

        // 接続点を持てる図形だけを引く。ラベルや見出しの ID はここに現れないので、接続先に解決できない
        Map<NodeId, Node> nodesById = request.nodesById();
        List<RouteRequest> routable = new ArrayList<>();
        Map<EdgeId, RouteResult> results = new LinkedHashMap<>();
        for (RouteRequest edge : request.edges()) {
            Optional<String> problem = endpointProblem(edge, nodesById, request.shapes());
            if (problem.isPresent()) {
                results.put(edge.edgeId(),
                        new RouteResult.Failed(edge.edgeId(), RouteFailureKind.INVALID_ENDPOINT, problem.get()));
            } else {
                routable.add(edge);
            }
        }
        if (routable.isEmpty()) {
            return completed(request, results);
        }

        // 検証用の禁止領域 (本体 + 余白) は要求について図形ごとに 1 回だけ計算し、全辺で使い回す
        List<RouteConstraints.ForbiddenArea> areas = RouteConstraints.forbiddenAreas(request.shapes());

        ElkGraphMapper.Mapped mapped = ElkGraphMapper.toElk(request, routable, COORDINATE_OFFSET);
        mapped.root().setProperty(LibavoidOptions.PROCESS_TIMEOUT, timeoutMillis());

        long start = System.nanoTime();
        try {
            invoker.layout(mapped.root());
        } catch (RuntimeException failure) {
            Duration elapsed = Duration.ofNanos(System.nanoTime() - start);
            LibavoidFailureClassifier.Outcome outcome =
                    LibavoidFailureClassifier.classify(failure, elapsed, processTimeout);
            return new RoutingResult.Failed(outcome.kind(), outcome.reason());
        }

        Optional<String> moved = mapped.beforeLayout()
                .differenceFrom(ElkGraphMapper.GeometrySnapshot.of(mapped.root()));
        if (moved.isPresent()) {
            return new RoutingResult.Failed(RoutingFailureKind.PROTOCOL_ERROR,
                    "配線エンジンがノードの位置・寸法を変更した: " + moved.get());
        }

        for (RouteRequest edge : routable) {
            ElkEdge elkEdge = mapped.edges().get(edge.edgeId());
            Optional<Polyline> route;
            try {
                route = ElkGraphMapper.readRoute(elkEdge, COORDINATE_OFFSET);
            } catch (IllegalArgumentException invalidCoordinate) {
                return new RoutingResult.Failed(RoutingFailureKind.PROTOCOL_ERROR,
                        "エッジ " + edge.edgeId().value() + " の経路に有限でない座標が含まれる: " + invalidCoordinate.getMessage());
            }
            if (route.isEmpty()) {
                // server は全コネクタを必ず出力する。欠落は経路探索失敗ではなく、アダプターかプロトコルの問題
                return new RoutingResult.Failed(RoutingFailureKind.PROTOCOL_ERROR,
                        "応答にエッジ " + edge.edgeId().value() + " の経路がない");
            }
            Polyline raw = route.get();
            if (!raw.isOrthogonal()) {
                // 端点の補正で隠さない。非直交の応答は補正の前にグラフ全体の失敗にする。
                return nonOrthogonal(edge.edgeId(), raw.points());
            }
            // 平行移動から戻した端点の丸め誤差を接続点に合わせる。中間点は変わらない。
            Polyline polyline = RouteValidator.snapEndpoints(edge, raw);
            if (!polyline.isOrthogonal()) {
                return nonOrthogonal(edge.edgeId(), polyline.points());
            }
            Optional<String> violation = RouteValidator.validate(edge, polyline, areas);
            if (violation.isPresent()) {
                results.put(edge.edgeId(), new RouteResult.Failed(
                        edge.edgeId(), RouteFailureKind.UNSATISFIABLE_CONSTRAINT, violation.get()));
            } else {
                results.put(edge.edgeId(), new RouteResult.Routed(edge.edgeId(), polyline));
            }
        }
        return completed(request, results);
    }

    /** 結果を入力の辺の順序で並べる。応答の並びは使わない (ADR-0002 決定5)。 */
    private static RoutingResult.Completed completed(RoutingRequest request, Map<EdgeId, RouteResult> results) {
        List<RouteResult> ordered = new ArrayList<>(request.edges().size());
        for (RouteRequest edge : request.edges()) {
            RouteResult result = results.get(edge.edgeId());
            if (result == null) {
                throw new IllegalStateException("no result for edge " + edge.edgeId().value());
            }
            ordered.add(result);
        }
        return new RoutingResult.Completed(ordered);
    }

    /** 水平・垂直でない経路は、配線エンジンとの約束が守られていないことを示すのでグラフ全体の失敗にする。 */
    private static RoutingResult.Failed nonOrthogonal(EdgeId edgeId, List<Point> points) {
        return new RoutingResult.Failed(RoutingFailureKind.PROTOCOL_ERROR,
                "エッジ " + edgeId.value() + " の経路が水平・垂直でない: " + points);
    }

    private static Optional<String> endpointProblem(RouteRequest edge, Map<NodeId, Node> nodesById,
            List<? extends RoutingShape> shapes) {
        Optional<String> source = EndpointValidator.validate(edge.source(), nodesById, shapes);
        Optional<String> target = EndpointValidator.validate(edge.target(), nodesById, shapes);
        if (source.isPresent() && target.isPresent()) {
            return Optional.of("接続元: " + source.get() + " / 接続先: " + target.get());
        }
        return source.isPresent() ? Optional.of("接続元: " + source.get()) : target.map(t -> "接続先: " + t);
    }

    private int timeoutMillis() {
        long millis = processTimeout.toMillis();
        return (int) Math.max(0, Math.min(Integer.MAX_VALUE, millis));
    }
}
