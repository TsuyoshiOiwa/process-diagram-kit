package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Segment;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 配線が確定した経路に辺ラベルを配置する (ADR-0019 決定2・3、ADR-0022 決定3)。
 *
 * <p>{@link LayoutEngine#layout(LayoutInput)} (図形配置) とは独立した入口で、配線の後に呼ぶ。入力は辺 ID、確定経路の点列、
 * 解決済みの文字条件、配置パターン ({@link EdgeLabelSpec}) だけで、routing・scene・application の型に依存しない。
 * 配線後に図形配置をやり直さず、経路 (点列) も変更しない。文字計測と行の位置の組み立ては図形ラベルの {@link LabelPlacer}
 * を共有し、同梱の IPAゴシックで計測する (ADR-0017 決定4)。
 *
 * <p>点列の隣接 2 点を 1 線分とし、直進する経由点や折れ点も区切りとして残す (線分の結合をしない)。配置する線分は
 * {@link EdgeLabelPattern.Selection} で選び、文字寸法や水平・垂直の優先度では変えない。線分に沿った位置は中央に固定で、
 * 文字は横書き (回転しない)。水平線分は上または下、垂直線分は右または左で、上下左右は図上の方向で判定し、点列の向きには
 * 依存しない。配線と文字の間隔はパターンの {@code gap} で、既定は 4 図内px。
 *
 * <p>長さが足りなくても警告して配置し、全文を行として返す。切り詰め、縮小、別線分への自動変更、図形移動、再配線はしない。
 * ラベルと配線・他のラベルの重なりは検査しない (validation の Scene 幾何検査)。
 *
 * <p>次の 4 点は採択済みの ADR (ADR-0019 の未決定・検証事項) に規定がなく、採用案として実装している (未決。ADR の改訂で
 * 確認する)。折返し幅は明示されたときだけ使い、線分長からは決めない。斜線は主軸 (|dx| ≥ |dy| なら水平) で扱って警告し、
 * パターンの辺はそのまま使う。長さ 0 の線分は候補から外し、候補がなければ警告で配置位置を返さない。線分両端の余白は置かず、
 * 配置スペースの不足は、水平線分では行の最大送り幅、垂直線分では行ボックスの高さが線分長を超えることで判定する。
 *
 * <p>配置の不成立 (同梱フォントを読めない、座標を表せない) は例外ではなく {@link LayoutDiagnostic} として返し、
 * その辺の {@link EdgeLabelResult#label()} は null になる。フォントを読めなかったら別のフォントで代替しない。
 *
 * <p>状態を持たず、どのスレッドでも同じ入力から同じ結果を返す。
 */
public final class EdgeLabelPlacer {

    private final FontSource fontSource;

    /**
     * コンストラクタ。計測には JAR に同梱した IPAゴシックを使う。
     */
    public EdgeLabelPlacer() {
        this(BundledFont.SOURCE);
    }

    /**
     * 計測に使うフォントの供給元を指定する。試験が失敗や壊れたフォントを差し込むために使う。本番は既定のコンストラクタを使う。
     *
     * @param fontSource フォントの供給元
     * @throws NullPointerException {@code fontSource} が null の場合
     */
    EdgeLabelPlacer(FontSource fontSource) {
        this.fontSource = Objects.requireNonNull(fontSource, "fontSource");
    }

    /**
     * 1 辺のラベルを配置する。
     *
     * <p>処理は 線分の選択 (長さ 0 の線分は候補から外す) → 計測 (明示改行、折返し幅があれば折り返し) →
     * 線分の中央とパターンの辺からの位置 → 配置スペースの判定 の順。選択は計測の前に決めるため、文字列・フォントサイズを
     * 変えても選択した線分は変わらない。
     *
     * @param spec 辺 ID、確定経路、文字条件、配置パターン
     * @return 配置結果。例外では失敗を伝えない
     * @throws NullPointerException {@code spec} が null の場合
     */
    public EdgeLabelResult place(EdgeLabelSpec spec) {
        Objects.requireNonNull(spec, "spec");
        List<Candidate> candidates = candidates(spec.route());
        if (candidates.isEmpty()) {
            // 通常は届かない入力 (FIXED は検査で ERROR、AUTO・VIA は辺失敗になるため)。防禦的に警告だけを返す。
            return new EdgeLabelResult(spec.edgeId(), null, List.of(new EdgeLabelWarning(
                    EdgeLabelWarningCode.EDGE_LABEL_NO_USABLE_SEGMENT, spec.edgeId(),
                    "確定経路に長さ 0 より大きい線分がないため辺ラベルを配置しない")), null);
        }
        Candidate selected = select(candidates, spec.pattern().selection());
        EdgeLabelPattern pattern = spec.pattern();
        // 斜線は主軸で扱う。|dx| >= |dy| なら水平、そうでなければ垂直。水平・垂直の線分も同じ式で分類できる。
        boolean horizontal = selected.horizontalAxis();
        String axis = horizontal ? "水平線分" : "垂直線分";
        List<EdgeLabelWarning> warnings = new ArrayList<>(2);
        if (selected.diagonal()) {
            String side = horizontal ? sideName(pattern.horizontal()) : sideName(pattern.vertical());
            warnings.add(new EdgeLabelWarning(EdgeLabelWarningCode.EDGE_LABEL_DIAGONAL_SEGMENT, spec.edgeId(),
                    "索引 " + selected.index() + " の線分 " + selected.segment() + " が水平でも垂直でもないため " + axis
                            + " として" + side + "に配置した。文字は回転しない"));
        }

        LabelPlacer placer;
        try {
            placer = new LabelPlacer(fontSource.font());
        } catch (FontUnavailableException e) {
            return failed(spec.edgeId(), LayoutDiagnosticCode.FONT_UNAVAILABLE,
                    "辺ラベルを計測するフォントを読み込めないため配置しない (" + e.getMessage() + ")");
        }
        Double wrapWidth = spec.wrapWidth();
        LabelPlacer.Measurement measurement = placer.measure(spec.text(), wrapWidth != null,
                wrapWidth == null ? 0 : wrapWidth, spec.fontSize(), spec.lineHeight());
        int count = measurement.lines().size();
        double blockHeight = count * measurement.lineHeight();
        double maxAdvance = measurement.maxAdvance();
        double midX = selected.midX();
        double midY = selected.midY();
        double gap = pattern.gap();
        double[] startXs = new double[count];
        double boxX;
        double firstTop;
        if (horizontal) {
            // 線分に沿って各行を中央に揃え、行ボックスの集合を線分の上または下に gap だけ離して置く。
            for (int i = 0; i < count; i++) {
                startXs[i] = midX - measurement.lines().get(i).advance() / 2;
            }
            boxX = midX - maxAdvance / 2;
            firstTop = switch (pattern.horizontal()) {
                case ABOVE -> midY - gap - blockHeight;
                case BELOW -> midY + gap;
            };
            if (maxAdvance > selected.length()) {
                warnings.add(new EdgeLabelWarning(EdgeLabelWarningCode.EDGE_LABEL_INSUFFICIENT_SPACE, spec.edgeId(),
                        "ラベルの最大送り幅 " + maxAdvance + " が選択した線分 (索引 " + selected.index() + "、長さ "
                                + selected.length() + ") を超えるため、線分の中央に配置した"));
            }
        } else {
            // 行ボックスの集合を線分に沿って中央に揃え、線分の右または左に gap だけ離して置く。
            // 左側では各行の右端を線分に揃え、間隔が行ごとに開かないようにする。
            for (int i = 0; i < count; i++) {
                startXs[i] = switch (pattern.vertical()) {
                    case RIGHT -> midX + gap;
                    case LEFT -> midX - gap - measurement.lines().get(i).advance();
                };
            }
            boxX = switch (pattern.vertical()) {
                case RIGHT -> midX + gap;
                case LEFT -> midX - gap - maxAdvance;
            };
            firstTop = midY - blockHeight / 2;
            if (blockHeight > selected.length()) {
                warnings.add(new EdgeLabelWarning(EdgeLabelWarningCode.EDGE_LABEL_INSUFFICIENT_SPACE, spec.edgeId(),
                        "ラベルの行ボックスの高さ " + blockHeight + " が選択した線分 (索引 " + selected.index() + "、長さ "
                                + selected.length() + ") を超えるため、線分の中央に配置した"));
            }
        }

        LabelPlacer.Composed composed = placer.position(measurement, startXs, firstTop);
        if (composed == null || !isFinite(boxX, firstTop, boxX + maxAdvance, firstTop + blockHeight)) {
            return failed(spec.edgeId(), LayoutDiagnosticCode.UNREPRESENTABLE_COORDINATE,
                    "辺ラベルの位置を有限値で表せないため配置しない");
        }
        Rect area = new Rect(boxX, firstTop, maxAdvance, blockHeight);
        return new EdgeLabelResult(spec.edgeId(),
                new PlacedEdgeLabel(selected.index(), selected.segment(), area, composed.lines(), composed.ink()),
                warnings, null);
    }

    /** 長さ 0 の線分を除いた候補を点列の順に作る。 */
    private static List<Candidate> candidates(List<Point> route) {
        List<Candidate> candidates = new ArrayList<>(route.size() - 1);
        for (int i = 1; i < route.size(); i++) {
            Segment segment = new Segment(route.get(i - 1), route.get(i));
            if (!segment.isDegenerate()) {
                candidates.add(new Candidate(i - 1, segment));
            }
        }
        return candidates;
    }

    /**
     * 配置する線分を 1 つ選ぶ。AUTO は最長で、長さが等しければ始点に近い方 (厳密に長いときだけ置き換える)。
     * FIRST と LAST は候補 (長さ 0 を除く) の最初と最後。文字寸法は見ない。
     */
    private static Candidate select(List<Candidate> candidates, EdgeLabelPattern.Selection selection) {
        return switch (selection) {
            case AUTO -> {
                Candidate best = candidates.get(0);
                for (Candidate candidate : candidates) {
                    if (candidate.length() > best.length()) {
                        best = candidate;
                    }
                }
                yield best;
            }
            case FIRST -> candidates.get(0);
            case LAST -> candidates.get(candidates.size() - 1);
        };
    }

    private static EdgeLabelResult failed(String edgeId, LayoutDiagnosticCode code, String message) {
        return new EdgeLabelResult(edgeId, null, List.of(), new LayoutDiagnostic(code, edgeId, message));
    }

    private static String sideName(EdgeLabelPattern.Horizontal side) {
        return side == EdgeLabelPattern.Horizontal.ABOVE ? "上" : "下";
    }

    private static String sideName(EdgeLabelPattern.Vertical side) {
        return side == EdgeLabelPattern.Vertical.RIGHT ? "右" : "左";
    }

    private static boolean isFinite(double... values) {
        for (double value : values) {
            if (!Double.isFinite(value)) {
                return false;
            }
        }
        return true;
    }

    /**
     * 配置候補の線分。長さはユークリッド距離、中央は両端の中点。
     * 水平・垂直・斜線の区別は座標の完全一致で決め、許容値は置かない ({@link Segment#isDegenerate()} と同じ)。
     */
    private record Candidate(int index, Segment segment, double length, double midX, double midY, boolean diagonal) {

        Candidate(int index, Segment segment) {
            this(index, segment, segment.from().distanceTo(segment.to()),
                    (segment.from().x() + segment.to().x()) / 2, (segment.from().y() + segment.to().y()) / 2,
                    segment.from().x() != segment.to().x() && segment.from().y() != segment.to().y());
        }

        /** 主軸が水平か。斜線もこの規則で水平または垂直に扱う。 */
        boolean horizontalAxis() {
            return Math.abs(segment.to().x() - segment.from().x()) >= Math.abs(segment.to().y() - segment.from().y());
        }
    }
}
