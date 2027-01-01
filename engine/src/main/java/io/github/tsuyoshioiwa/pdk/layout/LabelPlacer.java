package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.font.LineMetrics;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 図形ラベルと辺ラベルの文字を計測し、行の位置と実描画領域を確定する (ADR-0017 決定3・5、ADR-0019 決定2)。
 *
 * <p>処理は 明示改行 → 幅による分割 → 整列 → 実描画領域の集約 の順。途中で整数に丸めず、グリッドに再整列しない。
 * 計測 ({@link #measure}) と行の位置の組み立て ({@link #position}) に分けてあり、図形ラベル ({@link #place}) と辺ラベル
 * ({@link EdgeLabelPlacer}) が同じ計測条件と同じベースラインの計算を共有する。整列 (行の開始Xと先頭行ボックスの上端を
 * 決める規則) は呼び出し側が持つ。図形ラベルは配置パターンの矩形と揃え、辺ラベルは線分の中央と配置パターンの辺で決める。
 * Java2D の型はこのクラスと {@link BundledFont} に閉じ、公開型には出さない。
 *
 * <p>送り幅 (行を進める量) とインク (文字が実際に占める領域) を区別する。分割と整列は送り幅で決め、実描画領域はインクで
 * 測る。送り幅には空白が寄与し、インクは送り幅の外側にはみ出すことがある。折り返しの判定にインクを使うと、
 * 左右のはみ出しで収まるはずの行が分割されたり、空白だけの行が分割されなくなったりする。
 */
final class LabelPlacer {

    /**
     * 全行で共通の計測条件。平行移動なし (画面の DPI に依存しない)、小数の送り幅を使う (整数に丸めない)。
     * アンチエイリアスの指定は計測値を変えない (OpenJDK 21.0.2 で確認)。
     */
    private static final FontRenderContext CONTEXT = new FontRenderContext(new AffineTransform(), false, true);

    private final Font baseFont;

    /**
     * コンストラクタ。
     *
     * @param baseFont サイズ 1 のフォント。フォントサイズごとに派生させる
     * @throws NullPointerException {@code baseFont} が null の場合
     */
    LabelPlacer(Font baseFont) {
        this.baseFont = Objects.requireNonNull(baseFont, "baseFont");
    }

    /**
     * 図形ラベルを配置する。
     *
     * <p>呼び出し側は {@code spec} のフォントサイズ・行高倍率・配置領域の寸法が 0 より大きいこと、
     * {@code spec.area()} と {@code body} の座標が有限であることを確認してから呼ぶ。
     *
     * @param spec ラベルの解決済みの内容と配置指定
     * @param body 図形本体の外接矩形。相対座標の基準
     * @return 配置済みのラベル。行の位置や実描画領域を有限値で表せないときは null
     * @throws NullPointerException {@code spec} または {@code body} が null の場合
     */
    PlacedLabel place(LabelSpec spec, Rect body) {
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(body, "body");
        Measurement measurement = measure(spec.text(), spec.wrap(), spec.area().width(), spec.fontSize(),
                spec.lineHeight());
        double lineHeight = measurement.lineHeight();
        double areaX = body.x() + spec.area().x();
        double areaY = body.y() + spec.area().y();
        double width = spec.area().width();
        double height = spec.area().height();
        int count = measurement.lines().size();
        // 行ボックスの合計 (行の高さ × 行数) を領域に揃える。余りが負でも同じ計算で、はみ出しても位置を戻さない。
        double firstTop = switch (spec.vertical()) {
            case TOP -> areaY;
            case CENTER -> areaY + (height - count * lineHeight) / 2;
            case BOTTOM -> areaY + height - count * lineHeight;
        };
        double[] startXs = new double[count];
        for (int i = 0; i < count; i++) {
            double advance = measurement.lines().get(i).advance();
            startXs[i] = switch (spec.horizontal()) {
                case LEFT -> areaX;
                case CENTER -> areaX + (width - advance) / 2;
                case RIGHT -> areaX + width - advance;
            };
        }
        Composed composed = position(measurement, startXs, firstTop);
        if (composed == null) {
            return null;
        }
        return new PlacedLabel(new Rect(areaX, areaY, width, height), composed.lines(), composed.ink());
    }

    /**
     * 文字列を行に分割して計測する。明示改行 → 幅による分割 → 各行の送り幅とインクの計測の順。
     *
     * <p>呼び出し側は {@code fontSize} と {@code lineHeightScale} が 0 より大きいことを確認してから呼ぶ。
     *
     * @param text            文字列。明示改行 (CRLF、LF、CR) と空白はそのまま扱う
     * @param wrap            自動折り返しの有無。無効なら {@code wrapWidth} は使わない
     * @param wrapWidth       折り返す幅 (図内px)。次の文字を含めた行の送り幅がこの幅を超える直前で改行する
     * @param fontSize        フォントサイズ (図内px)
     * @param lineHeightScale 行高倍率。行の高さは {@code fontSize × lineHeightScale}
     * @return 計測結果。行は上から順に 1 行以上
     */
    Measurement measure(String text, boolean wrap, double wrapWidth, double fontSize, double lineHeightScale) {
        // フォントサイズは float で扱う (Java2D の Font の仕様)。それ以外は double のまま最後まで計算する。
        Font font = baseFont.deriveFont((float) fontSize);
        // 上昇量と下降量は文字列に依存しないフォント自身の値 (IPAゴシックは 0.8798828em、0.12011719em)。
        LineMetrics metrics = font.getLineMetrics("", CONTEXT);
        double lineHeight = fontSize * lineHeightScale;
        // 行ボックスの中でフォントの行 (上昇量 + 下降量) を上下に等分して置く。行間を二重に加算しない。
        double topToBaseline = (lineHeight - metrics.getAscent() - metrics.getDescent()) / 2 + metrics.getAscent();

        List<String> texts = split(text, wrap, wrapWidth, font);
        List<Measured> lines = new ArrayList<>(texts.size());
        double maxAdvance = 0;
        for (String line : texts) {
            // 送り幅は論理矩形、インクは視覚矩形。視覚矩形はベースラインの始点を原点とし、空白だけの行は空になる。
            GlyphVector glyphs = font.createGlyphVector(CONTEXT, line);
            double advance = glyphs.getLogicalBounds().getWidth();
            lines.add(new Measured(line, advance, glyphs.getVisualBounds()));
            maxAdvance = Math.max(maxAdvance, advance);
        }
        return new Measurement(List.copyOf(lines), lineHeight, topToBaseline, maxAdvance);
    }

    /**
     * 計測済みの行を置く。行 i のベースラインは {@code firstTop + i × lineHeight + topToBaseline}、描画開始点は
     * {@code (startXs[i], ベースライン)}。実描画領域は全行のインクを囲む最小の軸平行矩形で、空の行と空白だけの行は集約から外す。
     *
     * @param measurement 計測結果
     * @param startXs     行ごとのベースライン上の描画開始X。 {@code measurement.lines()} と同じ長さ
     * @param firstTop    先頭行ボックスの上端
     * @return 行の位置と実描画領域。全行にインクがなければ {@code ink} は null。座標を有限値で表せなければ null
     * @throws NullPointerException {@code measurement} または {@code startXs} が null、長さが違う場合
     */
    Composed position(Measurement measurement, double[] startXs, double firstTop) {
        Objects.requireNonNull(measurement, "measurement");
        Objects.requireNonNull(startXs, "startXs");
        if (startXs.length != measurement.lines().size()) {
            throw new IllegalArgumentException("startXs must have one entry per line but was " + startXs.length
                    + " for " + measurement.lines().size() + " lines");
        }
        int count = measurement.lines().size();
        double lineHeight = measurement.lineHeight();
        double topToBaseline = measurement.topToBaseline();
        List<LabelLine> lines = new ArrayList<>(count);
        double inkLeft = Double.POSITIVE_INFINITY;
        double inkTop = Double.POSITIVE_INFINITY;
        double inkRight = Double.NEGATIVE_INFINITY;
        double inkBottom = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < count; i++) {
            Measured measured = measurement.lines().get(i);
            double startX = startXs[i];
            double baseline = firstTop + i * lineHeight + topToBaseline;
            if (!isFinite(startX, baseline)) {
                return null;
            }
            lines.add(new LabelLine(measured.text(), new Point(startX, baseline)));
            if (measured.hasInk()) {
                double left = startX + measured.visual().getX();
                double top = baseline + measured.visual().getY();
                double right = left + measured.visual().getWidth();
                double bottom = top + measured.visual().getHeight();
                if (!isFinite(left, top, right, bottom)) {
                    return null;
                }
                inkLeft = Math.min(inkLeft, left);
                inkTop = Math.min(inkTop, top);
                inkRight = Math.max(inkRight, right);
                inkBottom = Math.max(inkBottom, bottom);
            }
        }
        Rect ink = inkLeft == Double.POSITIVE_INFINITY ? null
                : new Rect(inkLeft, inkTop, inkRight - inkLeft, inkBottom - inkTop);
        return new Composed(lines, ink);
    }

    /** 明示改行で段落に分け、折り返しが有効ならさらに幅で分割する。 */
    private static List<String> split(String text, boolean wrap, double width, Font font) {
        List<String> paragraphs = paragraphs(text);
        if (!wrap) {
            return paragraphs;
        }
        List<String> lines = new ArrayList<>();
        for (String paragraph : paragraphs) {
            lines.addAll(wrap(paragraph, width, font));
        }
        return lines;
    }

    /**
     * CRLF、LF、CR を明示改行として区切る。連続する改行は空の行、末尾の改行は末尾の空行として保持する。
     * 空文字は空 1 行になる。改行文字を削除しないため、行を改行で連結すると元の文字列に戻る。
     */
    static List<String> paragraphs(String text) {
        List<String> result = new ArrayList<>();
        int start = 0;
        int length = text.length();
        for (int i = 0; i < length; i++) {
            char c = text.charAt(i);
            if (c == '\r') {
                result.add(text.substring(start, i));
                if (i + 1 < length && text.charAt(i + 1) == '\n') {
                    i++;
                }
                start = i + 1;
            } else if (c == '\n') {
                result.add(text.substring(start, i));
                start = i + 1;
            }
        }
        result.add(text.substring(start));
        return result;
    }

    /**
     * 次の文字を含めた行の送り幅が領域の幅を超える直前で改行する。幅と送り幅が等しければ収める。
     * 単独でも超える文字は 1 行に置いて必ず先に進める (無限ループにしない)。
     * Unicode コードポイント単位で進むため、サロゲートペアを分断しない。空白も他の文字と同じに扱い、削除しない。
     */
    private static List<String> wrap(String paragraph, double width, Font font) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        StringBuilder candidate = new StringBuilder();
        for (int i = 0; i < paragraph.length(); ) {
            int codePoint = paragraph.codePointAt(i);
            i += Character.charCount(codePoint);
            candidate.setLength(0);
            candidate.append(line).appendCodePoint(codePoint);
            if (line.length() > 0 && advance(font, candidate.toString()) > width) {
                lines.add(line.toString());
                line.setLength(0);
            }
            line.appendCodePoint(codePoint);
        }
        lines.add(line.toString());
        return lines;
    }

    /** 行の送り幅。前後の空白を含む論理矩形の幅。 */
    private static double advance(Font font, String text) {
        return font.createGlyphVector(CONTEXT, text).getLogicalBounds().getWidth();
    }

    private static boolean isFinite(double... values) {
        for (double value : values) {
            if (!Double.isFinite(value)) {
                return false;
            }
        }
        return true;
    }

    /** 計測済みの 1 行。 */
    record Measured(String text, double advance, Rectangle2D visual) {

        /** インクがあるか。空白だけの行は送り幅が 0 より大きくてもインクを持たない。 */
        boolean hasInk() {
            return !visual.isEmpty();
        }
    }

    /**
     * 1 つのラベルの計測結果。
     *
     * @param lines          行の並び。上から順
     * @param lineHeight     行の高さ (図内px)。フォントサイズ × 行高倍率
     * @param topToBaseline  行ボックスの上端からベースラインまでの距離
     * @param maxAdvance     行の送り幅の最大値
     */
    record Measurement(List<Measured> lines, double lineHeight, double topToBaseline, double maxAdvance) {
    }

    /**
     * 行を置いた結果。
     *
     * @param lines 行の並び。上から順
     * @param ink   実描画領域。全行にインクがなければ null
     */
    record Composed(List<LabelLine> lines, Rect ink) {

        Composed {
            lines = List.copyOf(lines);
        }
    }
}
