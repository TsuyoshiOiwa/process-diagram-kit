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
 * 図形ラベルを計測し、選択済みの配置パターンに従って各行の位置と実描画領域を確定する (ADR-0017 決定3・5)。
 *
 * <p>処理は 明示改行 → 幅による分割 → 整列 → 実描画領域の集約 の順。途中で整数に丸めず、グリッドに再整列しない。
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
     * ラベルを配置する。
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
        // フォントサイズは float で扱う (Java2D の Font の仕様)。それ以外は double のまま最後まで計算する。
        Font font = baseFont.deriveFont((float) spec.fontSize());
        // 上昇量と下降量は文字列に依存しないフォント自身の値 (IPAゴシックは 0.8798828em、0.12011719em)。
        LineMetrics metrics = font.getLineMetrics("", CONTEXT);
        double ascent = metrics.getAscent();
        double lineHeight = spec.fontSize() * spec.lineHeight();
        double areaX = body.x() + spec.area().x();
        double areaY = body.y() + spec.area().y();
        double width = spec.area().width();
        double height = spec.area().height();

        List<String> texts = split(spec.text(), spec.wrap(), width, font);
        int count = texts.size();
        // 行ボックスの合計 (行の高さ × 行数) を領域に揃える。余りが負でも同じ計算で、はみ出しても位置を戻さない。
        double firstTop = switch (spec.vertical()) {
            case TOP -> areaY;
            case CENTER -> areaY + (height - count * lineHeight) / 2;
            case BOTTOM -> areaY + height - count * lineHeight;
        };
        // 行ボックスの中でフォントの行 (上昇量 + 下降量) を上下に等分して置く。行間を二重に加算しない。
        double topToBaseline = (lineHeight - ascent - metrics.getDescent()) / 2 + ascent;

        List<LabelLine> lines = new ArrayList<>(count);
        double inkLeft = Double.POSITIVE_INFINITY;
        double inkTop = Double.POSITIVE_INFINITY;
        double inkRight = Double.NEGATIVE_INFINITY;
        double inkBottom = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < count; i++) {
            String text = texts.get(i);
            GlyphVector glyphs = font.createGlyphVector(CONTEXT, text);
            double advance = glyphs.getLogicalBounds().getWidth();
            double startX = switch (spec.horizontal()) {
                case LEFT -> areaX;
                case CENTER -> areaX + (width - advance) / 2;
                case RIGHT -> areaX + width - advance;
            };
            double baseline = firstTop + i * lineHeight + topToBaseline;
            if (!isFinite(startX, baseline)) {
                return null;
            }
            lines.add(new LabelLine(text, new Point(startX, baseline)));
            // 視覚矩形 (インク) はベースラインの始点を原点とする。空白だけの行は空になり、集約に入れない。
            Rectangle2D visual = glyphs.getVisualBounds();
            if (!visual.isEmpty()) {
                double left = startX + visual.getX();
                double top = baseline + visual.getY();
                double right = left + visual.getWidth();
                double bottom = top + visual.getHeight();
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
        return new PlacedLabel(new Rect(areaX, areaY, width, height), lines, ink);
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
}
