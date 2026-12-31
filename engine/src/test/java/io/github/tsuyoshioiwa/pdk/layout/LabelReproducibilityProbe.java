package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import io.github.tsuyoshioiwa.pdk.geometry.Side;

import java.util.List;

/**
 * 別 JVM で起動してラベルの配置結果を標準出力に書き出す探針。{@link LabelReproducibilityTest} が
 * {@code java -cp ... LabelReproducibilityProbe} として起動する。座標は {@code Double.toString} のまま (丸めなし)。
 */
public final class LabelReproducibilityProbe {

    private LabelReproducibilityProbe() {
    }

    /**
     * 既定の {@link LayoutEngine} で配置し、結果を標準出力に書く。
     *
     * @param args 使わない
     */
    public static void main(String[] args) {
        System.out.print(dump(new LayoutEngine()));
    }

    /** 配置結果の全体を、出現IDごとの文字列にする。 */
    static String dump(LayoutEngine engine) {
        LayoutResult result = engine.layout(input());
        StringBuilder out = new StringBuilder();
        for (LayoutDiagnostic diagnostic : result.diagnostics()) {
            out.append("diagnostic ").append(diagnostic.display()).append('\n');
        }
        for (PlacedShape shape : result.shapes()) {
            out.append(shape.id()).append(' ').append(shape.bounds()).append('\n');
            PlacedLabel label = shape.label();
            if (label == null) {
                out.append("  no label\n");
                continue;
            }
            out.append("  area ").append(label.area()).append('\n');
            for (LabelLine line : label.lines()) {
                out.append("  line ").append(line.text()).append(' ')
                        .append(line.start().x()).append(' ').append(line.start().y()).append('\n');
            }
            out.append("  ink ").append(label.ink() == null ? "none" : label.ink().toString()).append('\n');
        }
        return out.toString();
    }

    /** サイズ・行高・折り返し・改行・揃え・空白・補助文字を混ぜた入力。 */
    static LayoutInput input() {
        Rect inside = new Rect(0, 0, 120, 40);
        return new LayoutInput(
                List.of(new ContainerSpec("lane", null, new LayoutPosition.Absolute(new Point(40, 40)),
                        new LayoutSize(600, 300))),
                List.of(
                        new ShapeSpec("first", "lane", new LayoutPosition.Grid(5, 3), ShapeKind.RECTANGLE,
                                new LayoutSize(160, 80),
                                new LabelSpec("注文を受け付ける\n在庫を確認する", 12, 1.5, true, new Rect(0, 8, 100, 60),
                                        HorizontalAlignment.CENTER, VerticalAlignment.CENTER)),
                        new ShapeSpec("check", "lane", new LayoutPosition.Grid(15, 3), ShapeKind.DIAMOND,
                                new LayoutSize(40, 40),
                                new LabelSpec("公開可否判断", 12, 1, true, new Rect(-40, 28, 120, 40),
                                        HorizontalAlignment.CENTER, VerticalAlignment.TOP)),
                        new ShapeSpec("retry", "lane", new LayoutPosition.Grid(25, 3), ShapeKind.RECTANGLE,
                                new LayoutSize(160, 80),
                                new LabelSpec("𠮷野家 再申請 A B C ", 10, 2, true, new Rect(0, -28, 60, 40),
                                        HorizontalAlignment.RIGHT, VerticalAlignment.BOTTOM)),
                        new ShapeSpec("end", "lane", new LayoutPosition.Grid(15, 10), ShapeKind.CIRCLE,
                                new LayoutSize(40, 40),
                                new LabelSpec(" \n終了\n", 16, 0.9, false, new Rect(-40, 48, 120, 40),
                                        HorizontalAlignment.LEFT, VerticalAlignment.TOP)),
                        new ShapeSpec("blank", "lane", new LayoutPosition.Grid(25, 10), ShapeKind.RECTANGLE,
                                new LayoutSize(160, 80),
                                new LabelSpec("　", 12, 1, false, new Rect(0, 0, 80, 20),
                                        HorizontalAlignment.LEFT, VerticalAlignment.TOP)),
                        new ShapeSpec("plain", "lane", new LayoutPosition.Grid(5, 10), ShapeKind.RECTANGLE,
                                new LayoutSize(160, 80))),
                List.of(new EdgeSpec("proceed", "first", "check", null, null, RoutingMode.AUTO, List.of()),
                        new EdgeSpec("again", "check", "retry", null, null, RoutingMode.VIA,
                                List.of(new PointSpec("lane", new LayoutPosition.Grid(20, 8)))),
                        new EdgeSpec("finish", "check", "end", Side.SOUTH, Side.NORTH, RoutingMode.FIXED, List.of())));
    }
}
