package io.github.tsuyoshioiwa.pdk.application;

import io.github.tsuyoshioiwa.pdk.layout.EdgeLabelResult;
import io.github.tsuyoshioiwa.pdk.layout.EdgeLabelWarning;
import io.github.tsuyoshioiwa.pdk.layout.LayoutDiagnostic;
import io.github.tsuyoshioiwa.pdk.routing.EdgeId;
import io.github.tsuyoshioiwa.pdk.routing.RouteResult;
import io.github.tsuyoshioiwa.pdk.routing.RouteWarning;
import io.github.tsuyoshioiwa.pdk.routing.RoutingResult;
import io.github.tsuyoshioiwa.pdk.validation.Diagnostic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * 各工程の診断を {@link BuildDiagnostic} へ変換し、表示順に整列する (ADR-0023 決定1・3・4)。
 *
 * <p>変換はこのクラスに集約する。各パッケージは固有の診断型とコードの列挙を維持し、{@code code} は発生元の列挙値の名前
 * ({@code name()}) を文字列として引き継ぐ (コード一覧を application に複製しない)。{@code message} は変換元の文言を
 * 変えずに引き継ぎ、対象 ID と原因を失わない。変換で重大度を昇格させない。
 *
 * <p>状態を持たず、すべて静的メソッド。複数スレッドから呼べる。外部プロセスもファイルも使わない。
 * どのメソッドも引数のリストを変更せず、戻り値のリストは不変である。
 *
 * <p><b>変換の対応。</b>targetIds は対象の ID を先頭に、関連対象を元の順で続ける。対象を特定できなければ空である。
 *
 * <table>
 *   <caption>変換元の型と、phase、severity、code、targetIds、message の作り方</caption>
 *   <tr><th>変換元</th><th>メソッド</th><th>phase</th><th>severity</th><th>code</th><th>targetIds</th><th>message</th></tr>
 *   <tr><td>layout の {@link LayoutDiagnostic}</td><td>{@link #fromLayout(LayoutDiagnostic)}</td>
 *       <td>{@link Phase#LAYOUT}</td><td>ERROR</td><td>{@code code.name()}</td>
 *       <td>{@code [subjectId]}</td><td>{@code message()}</td></tr>
 *   <tr><td>validation の {@link Diagnostic}</td><td>{@link #fromValidation(Diagnostic)}</td>
 *       <td>{@link Phase#FIXED_VALIDATION}</td><td>{@code severity()} を引き継ぐ</td><td>{@code code.name()}</td>
 *       <td>{@code [edgeId]} の後ろに {@code subjectIds} を元の順で</td><td>{@code message()}</td></tr>
 *   <tr><td>routing の {@link RouteResult.Failed}</td><td>{@link #fromRouteFailure(RouteResult.Failed)}</td>
 *       <td>{@link Phase#ROUTING}</td><td>ERROR</td><td>{@code kind.name()}</td>
 *       <td>{@code [edgeId]}</td><td>{@code reason()}</td></tr>
 *   <tr><td>routing の {@link RouteWarning}</td><td>{@link #fromRouteWarning(RouteWarning)}</td>
 *       <td>{@link Phase#ROUTING}</td><td>WARNING</td><td>{@code kind.name()}</td>
 *       <td>{@code [edgeId]}</td><td>{@code reason()}</td></tr>
 *   <tr><td>routing の {@link RoutingResult.Failed}</td><td>{@link #fromRoutingFailure(RoutingResult.Failed, List)}</td>
 *       <td>{@link Phase#ROUTING}</td><td>ERROR (1 件)</td><td>{@code kind.name()}</td>
 *       <td>要求内の全辺 ID の昇順</td><td>{@code reason()}</td></tr>
 *   <tr><td>layout の {@link EdgeLabelWarning}</td><td>{@link #fromEdgeLabelWarning(EdgeLabelWarning)}</td>
 *       <td>{@link Phase#EDGE_LABEL_LAYOUT}</td><td>WARNING</td><td>{@code code.name()}</td>
 *       <td>{@code [edgeId]}</td><td>{@code message()}</td></tr>
 *   <tr><td>layout の {@link LayoutDiagnostic} ({@link EdgeLabelResult#failure()})</td>
 *       <td>{@link #fromEdgeLabelFailure(LayoutDiagnostic)}</td>
 *       <td>{@link Phase#EDGE_LABEL_LAYOUT}</td><td>ERROR</td><td>{@code code.name()}</td>
 *       <td>{@code [subjectId]}</td><td>{@code message()}</td></tr>
 * </table>
 *
 * <p>{@link RoutingResult} 全体は {@link #fromRoutingResult(RoutingResult, List)} で変換できる
 * ({@link RoutingResult.Completed} は辺ごとの失敗と警告、{@link RoutingResult.Failed} は上の 1 件)。
 * {@link EdgeLabelResult} 全体は {@link #fromEdgeLabelResult(EdgeLabelResult)} で変換できる
 * (警告を並び順に、次に不成立)。
 *
 * <p><b>同じ {@link LayoutDiagnostic} 型でも工程で変換を分ける。</b>{@link #fromLayout(LayoutDiagnostic)} は図形配置
 * ({@code LayoutResult.diagnostics()}) の診断にだけ使い、辺ラベル配置の不成立 ({@link EdgeLabelResult#failure()}) には
 * {@link #fromEdgeLabelFailure(LayoutDiagnostic)} を使う (工程が LAYOUT と EDGE_LABEL_LAYOUT で違う)。
 *
 * <p><b>整列しないもの。</b>1 件の診断の {@code targetIds} の内部の並び (先頭が対象、残りは関連対象の元の順) は並べ替えない。
 * 並べ替えるのは診断どうしの順序だけである ({@link #DISPLAY_ORDER})。
 */
public final class Diagnostics {

    /**
     * 表示順 (ADR-0023 決定4)。次の優先順位で比較し、すべて等しければ 0 を返す (同一の診断)。
     *
     * <ol>
     *   <li>{@code severity}: ERROR、WARNING (宣言順)</li>
     *   <li>{@code phase}: {@link Phase} の宣言順 (工程順。アルファベット順ではない)</li>
     *   <li>{@code targetIds}: 先頭から辞書順 ({@link String#compareTo}) に比較し、共通部分が同じなら短い方を先</li>
     *   <li>{@code code}: 辞書順</li>
     *   <li>{@code message}: 辞書順</li>
     * </ol>
     *
     * <p>第 5 項目まで比較するので、整列の結果は {@link List#sort} の安定性と入力の順序に依存しない
     * (すべての成分が等しい診断どうしは区別できないが、並び方が問題にならない)。
     * cli はこの順序を維持する。
     */
    public static final Comparator<BuildDiagnostic> DISPLAY_ORDER = Comparator.comparing(BuildDiagnostic::severity)
            .thenComparing(BuildDiagnostic::phase)
            .thenComparing(BuildDiagnostic::targetIds, Diagnostics::compareTargetIds)
            .thenComparing(BuildDiagnostic::code)
            .thenComparing(BuildDiagnostic::message);

    private Diagnostics() {
    }

    /**
     * 図形配置の診断を変換する。{@code LayoutDiagnostic} は配置の不成立 (該当する要素を結果から除く) を表すため
     * ERROR にする (ADR-0022 決定4: 配置診断を返して停止する)。
     *
     * <p>辺ラベル配置の不成立 ({@link EdgeLabelResult#failure()}) は工程が違うので、このメソッドを使わず
     * {@link #fromEdgeLabelFailure(LayoutDiagnostic)} を使う。
     *
     * @param diagnostic 図形配置 ({@code LayoutResult.diagnostics()}) の診断
     * @return phase が {@link Phase#LAYOUT}、severity が {@link Severity#ERROR}、code が {@code diagnostic.code().name()}、
     *         targetIds が {@code [diagnostic.subjectId()]}、message が {@code diagnostic.message()} の診断
     * @throws NullPointerException {@code diagnostic} が null の場合
     */
    public static BuildDiagnostic fromLayout(LayoutDiagnostic diagnostic) {
        Objects.requireNonNull(diagnostic, "diagnostic");
        return new BuildDiagnostic(Severity.ERROR, Phase.LAYOUT, diagnostic.code().name(),
                List.of(diagnostic.subjectId()), diagnostic.message());
    }

    /**
     * 図形配置の診断のリストを変換する。入力の順序で 1 件ずつ {@link #fromLayout(LayoutDiagnostic)} を適用する。
     * 整列はしない ({@link #sorted(List)} は呼び出し側で最後に 1 回だけ行う)。
     *
     * @param diagnostics 図形配置の診断
     * @return 入力と同じ順序・同じ件数の診断。不変
     * @throws NullPointerException {@code diagnostics} が null、または null 要素を含む場合
     */
    public static List<BuildDiagnostic> fromLayout(List<LayoutDiagnostic> diagnostics) {
        return convertAll(diagnostics, Diagnostics::fromLayout);
    }

    /**
     * FIXED の配線前検査の診断を変換する。重大度は {@code diagnostic.severity()} を引き継ぐ (禁止領域への侵入は
     * WARNING のまま)。図 ID と対象の端は BuildDiagnostic の成分に持たない (端は文言に含まれ、図 ID はビルドの入力が持つ)。
     *
     * @param diagnostic FIXED 検査の診断
     * @return phase が {@link Phase#FIXED_VALIDATION}、severity が {@code diagnostic.severity()} に対応する値、
     *         code が {@code diagnostic.code().name()}、targetIds が {@code [edgeId]} の後ろに {@code subjectIds} を元の順で
     *         続けたもの、message が {@code diagnostic.message()} の診断
     * @throws NullPointerException {@code diagnostic} が null の場合
     */
    public static BuildDiagnostic fromValidation(Diagnostic diagnostic) {
        Objects.requireNonNull(diagnostic, "diagnostic");
        List<String> targetIds = new ArrayList<>(1 + diagnostic.subjectIds().size());
        targetIds.add(diagnostic.edgeId().value());
        targetIds.addAll(diagnostic.subjectIds());
        return new BuildDiagnostic(severityOf(diagnostic.severity()), Phase.FIXED_VALIDATION,
                diagnostic.code().name(), targetIds, diagnostic.message());
    }

    /**
     * FIXED の配線前検査の診断のリストを変換する。入力の順序で 1 件ずつ {@link #fromValidation(Diagnostic)} を適用する。
     * 整列はしない。
     *
     * @param diagnostics FIXED 検査の診断
     * @return 入力と同じ順序・同じ件数の診断。不変
     * @throws NullPointerException {@code diagnostics} が null、または null 要素を含む場合
     */
    public static List<BuildDiagnostic> fromValidation(List<Diagnostic> diagnostics) {
        return convertAll(diagnostics, Diagnostics::fromValidation);
    }

    /**
     * 辺 1 本の配線失敗を変換する。当該辺の失敗として ERROR にする (ADR-0023 決定3)。
     * 理由に VIA の区間番号などが書かれていても、targetIds に加えるのは元の辺 ID だけである。
     *
     * @param failure 辺単位の配線失敗
     * @return phase が {@link Phase#ROUTING}、severity が {@link Severity#ERROR}、code が {@code failure.kind().name()}、
     *         targetIds が {@code [failure.edgeId().value()]}、message が {@code failure.reason()} の診断
     * @throws NullPointerException {@code failure} が null の場合
     */
    public static BuildDiagnostic fromRouteFailure(RouteResult.Failed failure) {
        Objects.requireNonNull(failure, "failure");
        return new BuildDiagnostic(Severity.ERROR, Phase.ROUTING, failure.kind().name(),
                List.of(failure.edgeId().value()), failure.reason());
    }

    /**
     * 配線に成功した経路の警告 (VIA の点接触・自己交差・再訪) を変換する。WARNING にする (ERROR にしない)。
     *
     * @param warning 配線の警告
     * @return phase が {@link Phase#ROUTING}、severity が {@link Severity#WARNING}、code が {@code warning.kind().name()}、
     *         targetIds が {@code [warning.edgeId().value()]}、message が {@code warning.reason()} の診断
     * @throws NullPointerException {@code warning} が null の場合
     */
    public static BuildDiagnostic fromRouteWarning(RouteWarning warning) {
        Objects.requireNonNull(warning, "warning");
        return new BuildDiagnostic(Severity.WARNING, Phase.ROUTING, warning.kind().name(),
                List.of(warning.edgeId().value()), warning.reason());
    }

    /**
     * グラフ (配線グループ) 全体の失敗を ERROR 1 件に変換する (ADR-0021 決定2、ADR-0023 決定3)。
     * {@link RoutingResult.Failed} は辺 ID を持たないため、失敗した要求に含まれていた全辺 ID を呼び出し側が渡す。
     * 辺の数だけ同じ失敗を作らない。グループ専用の ID は設けない。
     *
     * <p>targetIds は失敗の影響範囲を表し、各辺の入力が不正だったことを意味しない。
     *
     * @param failure       グラフ全体の失敗
     * @param requestEdgeIds 失敗した要求に含まれていた全辺 ID。空なら targetIds は空になる
     * @return phase が {@link Phase#ROUTING}、severity が {@link Severity#ERROR}、code が {@code failure.kind().name()}、
     *         targetIds が {@code requestEdgeIds} の値の重複を除いた昇順、message が {@code failure.reason()} の診断 1 件
     * @throws NullPointerException {@code failure} または {@code requestEdgeIds} が null、または {@code requestEdgeIds} に
     *         null が含まれる場合
     */
    public static BuildDiagnostic fromRoutingFailure(RoutingResult.Failed failure, List<EdgeId> requestEdgeIds) {
        Objects.requireNonNull(failure, "failure");
        List<String> targetIds = requireElements(requestEdgeIds, "requestEdgeIds").stream()
                .map(EdgeId::value)
                .distinct()
                .sorted()
                .toList();
        return new BuildDiagnostic(Severity.ERROR, Phase.ROUTING, failure.kind().name(), targetIds, failure.reason());
    }

    /**
     * 配線要求 1 件の結果を変換する。ADR-0021 決定2 の失敗の単位に従う。
     *
     * <ul>
     *   <li>{@link RoutingResult.Completed}: 結果の並び順に、辺ごとの失敗 ({@link #fromRouteFailure(RouteResult.Failed)}) と
     *       成功した辺の警告 ({@link #fromRouteWarning(RouteWarning)}。その辺の警告の並び順) を変換する。
     *       失敗も警告もない辺は診断を生まない。</li>
     *   <li>{@link RoutingResult.Failed}: {@link #fromRoutingFailure(RoutingResult.Failed, List)} の 1 件。</li>
     * </ul>
     *
     * <p>整列はしない。複数の要求の診断を集めてから {@link #sorted(List)} を呼ぶ。
     *
     * @param result        配線要求 1 件の結果
     * @param requestEdgeIds その要求に含まれていた全辺 ID ({@link RoutingResult.Completed} では使わないが検査はする)
     * @return 変換した診断。不変。空もあり得る
     * @throws NullPointerException {@code result} または {@code requestEdgeIds} が null、または {@code requestEdgeIds} に
     *         null が含まれる場合
     */
    public static List<BuildDiagnostic> fromRoutingResult(RoutingResult result, List<EdgeId> requestEdgeIds) {
        Objects.requireNonNull(result, "result");
        requireElements(requestEdgeIds, "requestEdgeIds");
        return switch (result) {
            case RoutingResult.Completed completed -> fromCompleted(completed);
            case RoutingResult.Failed failed -> List.of(fromRoutingFailure(failed, requestEdgeIds));
        };
    }

    /**
     * 辺ラベル配置の警告 (斜線、配置スペース不足、配置可能な線分なし) を変換する。WARNING にして配置を続行する
     * (ADR-0019 決定3、ADR-0022 決定4)。ERROR に昇格させない。
     *
     * @param warning 辺ラベル配置の警告
     * @return phase が {@link Phase#EDGE_LABEL_LAYOUT}、severity が {@link Severity#WARNING}、
     *         code が {@code warning.code().name()}、targetIds が {@code [warning.edgeId()]}、
     *         message が {@code warning.message()} の診断
     * @throws NullPointerException {@code warning} が null の場合
     */
    public static BuildDiagnostic fromEdgeLabelWarning(EdgeLabelWarning warning) {
        Objects.requireNonNull(warning, "warning");
        return new BuildDiagnostic(Severity.WARNING, Phase.EDGE_LABEL_LAYOUT, warning.code().name(),
                List.of(warning.edgeId()), warning.message());
    }

    /**
     * 辺ラベル配置の不成立 ({@link EdgeLabelResult#failure()}) を変換する。不成立は図形配置の診断と同じく「配置できないので
     * 結果から除く」ことを表すため ERROR にし、Scene へ進まない (ADR-0016 決定8: 配置に必須の情報が欠けたまま SVG を
     * 出力しない)。phase は図形配置と分けて {@link Phase#EDGE_LABEL_LAYOUT} にする ({@link #fromLayout(LayoutDiagnostic)}
     * を使うと LAYOUT になる)。
     *
     * @param failure 辺ラベル配置の不成立。対象 ID ({@code subjectId}) は辺 ID
     * @return phase が {@link Phase#EDGE_LABEL_LAYOUT}、severity が {@link Severity#ERROR}、
     *         code が {@code failure.code().name()}、targetIds が {@code [failure.subjectId()]}、
     *         message が {@code failure.message()} の診断
     * @throws NullPointerException {@code failure} が null の場合
     */
    public static BuildDiagnostic fromEdgeLabelFailure(LayoutDiagnostic failure) {
        Objects.requireNonNull(failure, "failure");
        return new BuildDiagnostic(Severity.ERROR, Phase.EDGE_LABEL_LAYOUT, failure.code().name(),
                List.of(failure.subjectId()), failure.message());
    }

    /**
     * 辺 1 本の辺ラベル配置の結果を変換する。警告 ({@link #fromEdgeLabelWarning(EdgeLabelWarning)}) を並び順に、
     * 次に不成立 ({@link #fromEdgeLabelFailure(LayoutDiagnostic)}、あれば) を変換する。配置できた辺で警告がなければ
     * 診断を生まない。整列はしない ({@link #sorted(List)} は呼び出し側で最後に 1 回だけ行う)。
     *
     * @param result 辺 1 本の辺ラベル配置の結果
     * @return 変換した診断。不変。空もあり得る
     * @throws NullPointerException {@code result} が null の場合
     */
    public static List<BuildDiagnostic> fromEdgeLabelResult(EdgeLabelResult result) {
        Objects.requireNonNull(result, "result");
        List<BuildDiagnostic> converted = new ArrayList<>();
        for (EdgeLabelWarning warning : result.warnings()) {
            converted.add(fromEdgeLabelWarning(warning));
        }
        if (result.failure() != null) {
            converted.add(fromEdgeLabelFailure(result.failure()));
        }
        return List.copyOf(converted);
    }

    /**
     * 診断を表示順 ({@link #DISPLAY_ORDER}) に整列した新しいリストを返す。入力は変更せず、入力と戻り値のリストを共有しない。
     * 1 件の診断の targetIds の内部の並びは変えない。同一の診断は減らさない。
     *
     * @param diagnostics 整列前の診断。実行時に収集した順序でよい
     * @return 表示順の診断。件数は入力と同じ。不変。入力が空なら空
     * @throws NullPointerException {@code diagnostics} が null、または null 要素を含む場合
     */
    public static List<BuildDiagnostic> sorted(List<BuildDiagnostic> diagnostics) {
        List<BuildDiagnostic> copy = new ArrayList<>(requireElements(diagnostics, "diagnostics"));
        copy.sort(DISPLAY_ORDER);
        return List.copyOf(copy);
    }

    /**
     * ERROR が 1 件でもあるか。後続の工程へ進むか (停止するか) の判定に使う (ADR-0022 決定4)。
     * WARNING だけなら false。
     *
     * @param diagnostics 診断
     * @return {@link Severity#ERROR} の診断を含めば true。空なら false
     * @throws NullPointerException {@code diagnostics} が null、または null 要素を含む場合
     *         (ERROR が先に見つかっても null 要素の検査は省かない)
     */
    public static boolean hasErrors(List<BuildDiagnostic> diagnostics) {
        boolean found = false;
        for (BuildDiagnostic diagnostic : requireElements(diagnostics, "diagnostics")) {
            found |= diagnostic.isError();
        }
        return found;
    }

    /** Completed の結果の並び順に、辺ごとの失敗と警告を変換する。 */
    private static List<BuildDiagnostic> fromCompleted(RoutingResult.Completed completed) {
        List<BuildDiagnostic> converted = new ArrayList<>();
        for (RouteResult routeResult : completed.results()) {
            switch (routeResult) {
                case RouteResult.Failed failed -> converted.add(fromRouteFailure(failed));
                case RouteResult.Routed routed -> {
                    for (RouteWarning warning : routed.warnings()) {
                        converted.add(fromRouteWarning(warning));
                    }
                }
            }
        }
        return List.copyOf(converted);
    }

    /** validation の重大度を application の重大度へ写す。値を追加し忘れないよう default は書かない。 */
    private static Severity severityOf(io.github.tsuyoshioiwa.pdk.validation.Severity severity) {
        return switch (severity) {
            case ERROR -> Severity.ERROR;
            case WARNING -> Severity.WARNING;
        };
    }

    /** リストを先頭から辞書順に比較し、共通部分が同じなら短い方を先にする (ADR-0023 決定4)。 */
    private static int compareTargetIds(List<String> left, List<String> right) {
        int common = Math.min(left.size(), right.size());
        for (int i = 0; i < common; i++) {
            int order = left.get(i).compareTo(right.get(i));
            if (order != 0) {
                return order;
            }
        }
        return Integer.compare(left.size(), right.size());
    }

    /** 入力の順序で 1 件ずつ変換する。入力は変更しない。 */
    private static <T> List<BuildDiagnostic> convertAll(List<T> sources, Function<T, BuildDiagnostic> conversion) {
        List<BuildDiagnostic> converted = new ArrayList<>();
        for (T source : requireElements(sources, "diagnostics")) {
            converted.add(conversion.apply(source));
        }
        return List.copyOf(converted);
    }

    /** リストとその要素が null でないことを確かめて、リストをそのまま返す (コピーしない)。 */
    private static <T> List<T> requireElements(List<T> list, String name) {
        Objects.requireNonNull(list, name);
        for (T element : list) {
            Objects.requireNonNull(element, name + " must not contain null");
        }
        return list;
    }
}
