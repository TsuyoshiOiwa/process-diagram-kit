package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LayoutDiagnosticsTest {

    private final LayoutEngine engine = new LayoutEngine();

    private static final LayoutSize SIZE = new LayoutSize(100, 50);
    private static final LayoutPosition.Grid ROOT = new LayoutPosition.Grid(0, 0);

    private static ShapeSpec shape(String id) {
        return new ShapeSpec(id, null, ROOT, ShapeKind.RECTANGLE, SIZE);
    }

    private static List<String> codes(LayoutResult result) {
        return result.diagnostics().stream().map(d -> d.code() + ":" + d.subjectId()).toList();
    }

    @Test
    void 重複した図形IDはすべて不成立にし_無関係な図形は配置する() {
        LayoutResult result = engine.layout(new LayoutInput(List.of(),
                List.of(shape("dup"), shape("dup"), shape("other")), List.of()));

        assertEquals(List.of("DUPLICATE_ID:dup"), codes(result));
        assertEquals(List.of("other"), result.shapes().stream().map(PlacedShape::id).toList());
    }

    @Test
    void コンテナと図形で同じIDは重複として両方不成立にする() {
        LayoutResult result = engine.layout(new LayoutInput(
                List.of(new ContainerSpec("same", null, new LayoutPosition.Absolute(new Point(0, 0)), SIZE)),
                List.of(shape("same")), List.of()));

        assertEquals(List.of("DUPLICATE_ID:same"), codes(result));
        assertTrue(result.containers().isEmpty());
        assertTrue(result.shapes().isEmpty());
    }

    @Test
    void 親不明の図形とコンテナを報告し_配下も親不明になる() {
        LayoutResult result = engine.layout(new LayoutInput(
                List.of(new ContainerSpec("orphan", "missing", new LayoutPosition.Grid(1, 1), SIZE),
                        new ContainerSpec("child", "orphan", new LayoutPosition.Grid(1, 1), SIZE)),
                List.of(new ShapeSpec("task", "nowhere", ROOT, ShapeKind.RECTANGLE, SIZE)), List.of()));

        assertEquals(List.of("UNKNOWN_PARENT:child", "UNKNOWN_PARENT:orphan", "UNKNOWN_PARENT:task"), codes(result));
        assertTrue(result.containers().isEmpty());
        assertTrue(result.shapes().isEmpty());
    }

    @Test
    void 親参照の循環は循環に参加するコンテナだけに報告し_外側の子孫は親不明になる() {
        // a ⇄ b が循環。c (親 a) とその子 d は循環の外側。self は自己参照。ok は無関係 (13f R2)
        List<ContainerSpec> containers = List.of(
                new ContainerSpec("a", "b", new LayoutPosition.Grid(1, 1), SIZE),
                new ContainerSpec("b", "a", new LayoutPosition.Grid(1, 1), SIZE),
                new ContainerSpec("c", "a", new LayoutPosition.Grid(1, 1), SIZE),
                new ContainerSpec("d", "c", new LayoutPosition.Grid(1, 1), SIZE),
                new ContainerSpec("self", "self", new LayoutPosition.Grid(1, 1), SIZE),
                new ContainerSpec("ok", null, new LayoutPosition.Absolute(new Point(0, 0)), SIZE));

        LayoutResult result = engine.layout(new LayoutInput(containers, List.of(), List.of()));

        assertEquals(List.of("PARENT_CYCLE:a", "PARENT_CYCLE:b", "UNKNOWN_PARENT:c", "UNKNOWN_PARENT:d",
                "PARENT_CYCLE:self"), codes(result));
        assertEquals(1, result.containers().size());
        assertEquals("ok", result.containers().get(0).id());

        // 入力順を逆にしても、診断の内容 (文言を含む) と順序は同じ
        List<ContainerSpec> reversed = new ArrayList<>(containers);
        Collections.reverse(reversed);
        LayoutResult reversedResult = engine.layout(new LayoutInput(reversed, List.of(), List.of()));

        assertEquals(result.diagnostics(), reversedResult.diagnostics());
        assertEquals(result.containers(), reversedResult.containers());
    }

    @Test
    void 不成立のコンテナを親に持つ要素は親不明になる() {
        LayoutResult result = engine.layout(new LayoutInput(
                List.of(new ContainerSpec("bad", null, new LayoutPosition.Absolute(new Point(0, 0)),
                        new LayoutSize(0, 10))),
                List.of(new ShapeSpec("task", "bad", ROOT, ShapeKind.RECTANGLE, SIZE)), List.of()));

        assertEquals(List.of("INVALID_SIZE:bad", "UNKNOWN_PARENT:task"), codes(result));
    }

    @Test
    void 寸法が0以下の場合を報告する() {
        LayoutResult result = engine.layout(new LayoutInput(
                List.of(new ContainerSpec("c", null, new LayoutPosition.Absolute(new Point(0, 0)),
                        new LayoutSize(10, -1))),
                List.of(new ShapeSpec("s", null, ROOT, ShapeKind.RECTANGLE, new LayoutSize(0, 10))), List.of()));

        assertEquals(List.of("INVALID_SIZE:c", "INVALID_SIZE:s"), codes(result));
    }

    @Test
    void 親のある要素の絶対位置を報告する() {
        LayoutInput input = new LayoutInput(
                List.of(new ContainerSpec("root", null, new LayoutPosition.Absolute(new Point(0, 0)), SIZE),
                        new ContainerSpec("c", "root", new LayoutPosition.Absolute(new Point(1, 1)), SIZE)),
                List.of(new ShapeSpec("s", "root", new LayoutPosition.Absolute(new Point(1, 1)),
                        ShapeKind.RECTANGLE, SIZE)), List.of());

        LayoutResult result = engine.layout(input);

        assertEquals(List.of("INVALID_POSITION:c", "INVALID_POSITION:s"), codes(result));
        assertEquals(1, result.containers().size());
    }

    @Test
    void 有限値で表せない座標を報告する() {
        LayoutResult result = engine.layout(new LayoutInput(
                List.of(new ContainerSpec("c", null,
                        new LayoutPosition.Absolute(new Point(Double.MAX_VALUE, 0)), new LayoutSize(Double.MAX_VALUE, 1))),
                List.of(new ShapeSpec("s", null, new LayoutPosition.Absolute(new Point(-Double.MAX_VALUE, 0)),
                        ShapeKind.RECTANGLE, new LayoutSize(Double.MAX_VALUE, 1))), List.of()));

        assertEquals(List.of("UNREPRESENTABLE_COORDINATE:c", "UNREPRESENTABLE_COORDINATE:s"), codes(result));
    }

    @Test
    void 両端の図形が不明な辺を報告し_接続元を先に調べる() {
        LayoutResult result = engine.layout(new LayoutInput(List.of(), List.of(shape("a")), List.of(
                new EdgeSpec("e1", "a", "gone", null, null, RoutingMode.AUTO, List.of()),
                new EdgeSpec("e2", "gone", "a", null, null, RoutingMode.AUTO, List.of()),
                new EdgeSpec("e3", "gone", "also", null, null, RoutingMode.AUTO, List.of()))));

        assertEquals(List.of("UNKNOWN_SHAPE:e1", "UNKNOWN_SHAPE:e2", "UNKNOWN_SHAPE:e3"), codes(result));
        assertTrue(result.edges().isEmpty());
        assertTrue(result.diagnostics().get(2).message().contains("接続元 `gone`"));
    }

    @Test
    void 接続先が不明のIDならコンテナを接続元にした辺もUNKNOWN_SHAPEになり_両端が配置済みの辺は残る() {
        LayoutResult result = engine.layout(new LayoutInput(
                List.of(new ContainerSpec("pool", null, new LayoutPosition.Absolute(new Point(0, 0)), SIZE)),
                List.of(shape("a")),
                List.of(new EdgeSpec("e1", "pool", "gone", null, null, RoutingMode.AUTO, List.of()),
                        new EdgeSpec("e2", "gone", "pool", null, null, RoutingMode.AUTO, List.of()),
                        new EdgeSpec("e3", "gone", "also", null, null, RoutingMode.AUTO, List.of()),
                        new EdgeSpec("ok", "pool", "a", null, null, RoutingMode.AUTO, List.of()))));

        assertEquals(List.of("UNKNOWN_SHAPE:e1", "UNKNOWN_SHAPE:e2", "UNKNOWN_SHAPE:e3"), codes(result));
        assertEquals(List.of("ok"), result.edges().stream().map(PlacedEdge::id).toList());
        assertTrue(result.diagnostics().get(0).message().contains("接続先 `gone`"));
        assertTrue(result.diagnostics().get(1).message().contains("接続元 `gone`"));
    }

    @Test
    void 配置に失敗した親を持つコンテナと図形を接続先にした辺はUNKNOWN_SHAPEになる() {
        // bad は寸法が 0 のために不成立。子の lane と task は親不明で配置されないため、辺の両端としても解決しない。
        // 不成立の原因は親側の診断が伝えるので、辺は「配置されていない」だけを返す
        LayoutResult result = engine.layout(new LayoutInput(
                List.of(new ContainerSpec("bad", null, new LayoutPosition.Absolute(new Point(0, 0)),
                        new LayoutSize(0, 10)),
                        new ContainerSpec("lane", "bad", new LayoutPosition.Grid(1, 1), SIZE),
                        new ContainerSpec("ok", null, new LayoutPosition.Absolute(new Point(500, 500)), SIZE)),
                List.of(new ShapeSpec("task", "bad", ROOT, ShapeKind.RECTANGLE, SIZE), shape("a")),
                List.of(new EdgeSpec("e1", "a", "bad", null, null, RoutingMode.AUTO, List.of()),
                        new EdgeSpec("e2", "a", "lane", null, null, RoutingMode.AUTO, List.of()),
                        new EdgeSpec("e3", "task", "a", null, null, RoutingMode.AUTO, List.of()),
                        new EdgeSpec("e4", "a", "ok", null, null, RoutingMode.AUTO, List.of()))));

        assertEquals(List.of("INVALID_SIZE:bad", "UNKNOWN_SHAPE:e1", "UNKNOWN_SHAPE:e2", "UNKNOWN_SHAPE:e3",
                "UNKNOWN_PARENT:lane", "UNKNOWN_PARENT:task"), codes(result));
        assertEquals(List.of("e4"), result.edges().stream().map(PlacedEdge::id).toList());
        assertTrue(result.diagnostics().get(1).message().contains("接続先 `bad`"));
        assertTrue(result.diagnostics().get(2).message().contains("接続先 `lane`"));
        assertTrue(result.diagnostics().get(3).message().contains("接続元 `task`"));
    }

    @Test
    void 図形とコンテナの同名IDは辺の両端にも解決せず_入力順によらない() {
        // same はコンテナと図形で重複するためどちらも配置されない。辺は図形にもコンテナにも接続せず、先勝ちにしない
        LayoutInput input = new LayoutInput(
                List.of(new ContainerSpec("same", null, new LayoutPosition.Absolute(new Point(0, 0)), SIZE)),
                List.of(shape("same"), shape("a")),
                List.of(new EdgeSpec("e1", "same", "a", null, null, RoutingMode.AUTO, List.of()),
                        new EdgeSpec("e2", "a", "same", null, null, RoutingMode.AUTO, List.of()),
                        new EdgeSpec("ok", "a", "a", null, null, RoutingMode.AUTO, List.of())));

        LayoutResult result = engine.layout(input);

        // 診断は対象ID順 (e1, e2, same)
        assertEquals(List.of("UNKNOWN_SHAPE:e1", "UNKNOWN_SHAPE:e2", "DUPLICATE_ID:same"), codes(result));
        assertTrue(result.containers().isEmpty());
        assertEquals(List.of("a"), result.shapes().stream().map(PlacedShape::id).toList());
        assertEquals(List.of("ok"), result.edges().stream().map(PlacedEdge::id).toList());
        assertTrue(result.diagnostics().get(0).message().contains("接続元 `same`"));
        assertTrue(result.diagnostics().get(1).message().contains("接続先 `same`"));

        // コンテナと図形の記述順を逆にし、辺も逆にしても同じ結果
        LayoutResult reversed = engine.layout(new LayoutInput(input.containers(),
                List.of(shape("a"), shape("same")),
                List.of(input.edges().get(2), input.edges().get(1), input.edges().get(0))));
        assertEquals(result.diagnostics(), reversed.diagnostics());
        assertEquals(result.shapes(), reversed.shapes());
        assertEquals(result.edges(), reversed.edges());
    }

    @Test
    void 辺の両端には図形を指定できるが_親と点列の基準にはコンテナだけを指定できる() {
        // 辺の参照 (sourceId / targetId) は図形とコンテナを合わせて解決する。親 (parentId) と基準 (frameId) はコンテナだけで、図形を指せば親不明・基準不明
        LayoutResult result = engine.layout(new LayoutInput(List.of(),
                List.of(shape("a"), new ShapeSpec("child", "a", ROOT, ShapeKind.RECTANGLE, SIZE)),
                List.of(new EdgeSpec("self", "a", "a", null, null, RoutingMode.AUTO, List.of()),
                        new EdgeSpec("toChild", "a", "child", null, null, RoutingMode.AUTO, List.of()),
                        new EdgeSpec("frame", "a", "a", null, null, RoutingMode.VIA,
                                List.of(new PointSpec("a", new LayoutPosition.Grid(1, 1)))))));

        // child は親が図形のため配置されず、これを接続先にした辺は UNKNOWN_SHAPE
        assertEquals(List.of("UNKNOWN_PARENT:child", "UNKNOWN_FRAME:frame", "UNKNOWN_SHAPE:toChild"), codes(result));
        assertEquals(List.of("self"), result.edges().stream().map(PlacedEdge::id).toList());
    }

    @Test
    void 点列の基準が不明な辺を報告する() {
        LayoutResult result = engine.layout(new LayoutInput(List.of(), List.of(shape("a")), List.of(
                new EdgeSpec("e", "a", "a", null, null, RoutingMode.VIA,
                        List.of(new PointSpec("missing", new LayoutPosition.Grid(1, 1)))))));

        assertEquals(List.of("UNKNOWN_FRAME:e"), codes(result));
        assertTrue(result.edges().isEmpty());
    }

    @Test
    void 重複した辺IDはすべて不成立にし_図形は配置する() {
        LayoutResult result = engine.layout(new LayoutInput(List.of(), List.of(shape("a")), List.of(
                new EdgeSpec("e", "a", "a", null, null, RoutingMode.AUTO, List.of()),
                new EdgeSpec("e", "a", "a", null, null, RoutingMode.AUTO, List.of()))));

        assertEquals(List.of("DUPLICATE_ID:e"), codes(result));
        assertEquals(1, result.shapes().size());
        assertTrue(result.edges().isEmpty());
    }

    @Test
    void 診断は対象ID順で返す() {
        LayoutResult result = engine.layout(new LayoutInput(
                List.of(new ContainerSpec("z", "z", new LayoutPosition.Absolute(new Point(0, 0)), SIZE)),
                List.of(new ShapeSpec("a", "missing", ROOT, ShapeKind.RECTANGLE, SIZE)), List.of()));

        assertEquals(List.of("UNKNOWN_PARENT:a", "PARENT_CYCLE:z"), codes(result));
    }

    @Test
    void 診断の表示はコードと対象IDと文言を全角空白でつなぐ() {
        LayoutResult result = engine.layout(new LayoutInput(List.of(), List.of(shape("x"), shape("x")), List.of()));

        assertEquals("DUPLICATE_ID　[x]　ID が重複しているため、該当する要素を配置しない",
                result.diagnostics().get(0).display());
    }

    @Test
    void 同じ原因の診断は表示だけで対象を区別できる() {
        // どちらも親 missing。文言は同じで、対象 ID だけが違う (13f R3)
        LayoutResult result = engine.layout(new LayoutInput(List.of(),
                List.of(new ShapeSpec("a", "missing", ROOT, ShapeKind.RECTANGLE, SIZE),
                        new ShapeSpec("b", "missing", ROOT, ShapeKind.RECTANGLE, SIZE)), List.of()));

        assertEquals(List.of("UNKNOWN_PARENT　[a]　親 `missing` が配置されていないため配置しない",
                "UNKNOWN_PARENT　[b]　親 `missing` が配置されていないため配置しない"),
                result.diagnostics().stream().map(LayoutDiagnostic::display).toList());
    }

    @Test
    void 辺の診断と辺の重複IDも表示だけで対象を区別できる() {
        LayoutResult result = engine.layout(new LayoutInput(List.of(), List.of(shape("a")), List.of(
                new EdgeSpec("gone-source", "gone", "a", null, null, RoutingMode.AUTO, List.of()),
                new EdgeSpec("gone-target", "a", "gone", null, null, RoutingMode.AUTO, List.of()),
                new EdgeSpec("dup", "a", "a", null, null, RoutingMode.AUTO, List.of()),
                new EdgeSpec("dup", "a", "a", null, null, RoutingMode.AUTO, List.of()))));

        assertEquals(List.of(
                "DUPLICATE_ID　[dup]　ID が重複しているため、該当する辺を配置しない",
                "UNKNOWN_SHAPE　[gone-source]　接続元 `gone` が配置されていないため配線指定を解決しない",
                "UNKNOWN_SHAPE　[gone-target]　接続先 `gone` が配置されていないため配線指定を解決しない"),
                result.diagnostics().stream().map(LayoutDiagnostic::display).toList());
    }

    @Test
    void 診断があっても成立した要素の矩形は正しい() {
        LayoutResult result = engine.layout(new LayoutInput(
                List.of(new ContainerSpec("lane", null, new LayoutPosition.Absolute(new Point(40, 40)), SIZE)),
                List.of(new ShapeSpec("ok", "lane", new LayoutPosition.Grid(1, 2), ShapeKind.RECTANGLE, SIZE),
                        shape("dup"), shape("dup")), List.of()));

        assertEquals(new Rect(60 - 50, 80 - 25, 100, 50), result.shapes().get(0).bounds());
        assertEquals("lane", result.shapes().get(0).parentId());
    }
}
