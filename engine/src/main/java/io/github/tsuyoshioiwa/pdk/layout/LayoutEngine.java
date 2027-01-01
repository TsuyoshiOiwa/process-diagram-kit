package io.github.tsuyoshioiwa.pdk.layout;

import io.github.tsuyoshioiwa.pdk.geometry.Point;
import io.github.tsuyoshioiwa.pdk.geometry.Rect;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * 配置指定を図全体の座標に解決し、図形ラベルの各行の位置と実描画領域を確定する。
 *
 * <p>diagram が参照を解決した図のモデルに相当する入力から、コンテナと図形の絶対矩形、辺の指定点列の絶対座標を求め
 * (ADR-0016 決定9)、図形の絶対矩形が決まった後でラベルを計測・配置する (ADR-0017 決定5)。YAML や台帳の参照規則は知らない。
 * 描画順、障害物の判定、経路探索は行わない。ラベルの有無は図形本体の位置・寸法と接続点に影響しない。
 *
 * <p>辺の両端は図形とコンテナ (Pool・Lane) のどちらにも接続できる (ADR-0020 決定1)。型ごとの接続可否属性や業務上の接続制約は
 * 設けず、配置済みの要素なら同じ規則で接続点と外向きを返す。参照先が配置されていなければ
 * {@link LayoutDiagnosticCode#UNKNOWN_SHAPE} として辺を結果から除く。
 *
 * <p>最も重要な条件は、ある図形を追加・削除・変更しても、同じ定義や座標系を参照していない図形の位置が変わらないこと
 * (13-layout-design.md §1)。配置は ID と親子関係だけから決まり、入力のリストの順序に依存しない。ラベルの計測も
 * 出現ごとに独立で、同じ文字列を持つ別の出現は互いに影響しない。
 *
 * <p>親は記述順に依らず先に配置する。不成立の要素は結果から除いて {@link LayoutDiagnostic} として返し、
 * 成立した要素は結果に含める (13e-layout-implementation.md §2)。親参照の循環に参加しているコンテナは
 * {@link LayoutDiagnosticCode#PARENT_CYCLE}、循環している親を持つが自分は参加していない要素は
 * {@link LayoutDiagnosticCode#UNKNOWN_PARENT} として返す。ラベルが領域を超えても不成立にせず、診断も出さない。
 *
 * <p>ラベルの計測には JAR に同梱した IPAゴシックを使う (ADR-0017 決定4)。フォントはラベルを持つ図形を最初に配置するときに
 * 1 回だけ読み込む。読み込めなければラベルを持つ図形を {@link LayoutDiagnosticCode#FONT_UNAVAILABLE} として返し、
 * 別のフォントで代替しない。ラベルのない図形はフォントに依らず配置される。
 *
 * <p>辺ラベルはここでは扱わない。配線が確定した後に {@link EdgeLabelPlacer} が配置する (ADR-0019 決定1、ADR-0022 決定3)。
 * 配線後に図形配置をやり直さない。
 */
public final class LayoutEngine {

    /** グリッド間隔 (図内px)。縦横とも固定する (ADR-0015 決定4)。 */
    public static final double GRID = 20.0;

    private static final Comparator<PlacedContainer> CONTAINER_ORDER = Comparator.comparing(PlacedContainer::id);
    private static final Comparator<PlacedShape> SHAPE_ORDER = Comparator.comparing(PlacedShape::id);
    private static final Comparator<PlacedEdge> EDGE_ORDER = Comparator.comparing(PlacedEdge::id);
    private static final Comparator<LayoutDiagnostic> DIAGNOSTIC_ORDER = Comparator
            .comparing(LayoutDiagnostic::subjectId)
            .thenComparing(diagnostic -> diagnostic.code().name());

    /** 重複 ID の文言。対象の ID は {@link LayoutDiagnostic#display()} が別に出すため含めない。 */
    private static final String DUPLICATE_SHAPE_MESSAGE = "ID が重複しているため、該当する要素を配置しない";
    private static final String DUPLICATE_EDGE_MESSAGE = "ID が重複しているため、該当する辺を配置しない";

    private final FontSource fontSource;

    /**
     * コンストラクタ。計測には JAR に同梱した IPAゴシックを使う。
     * 配置に状態を持たず、どのスレッドでも同じ入力から同じ結果を返す。
     */
    public LayoutEngine() {
        this(BundledFont.SOURCE);
    }

    /**
     * 計測に使うフォントの供給元を指定する。試験が失敗や壊れたフォントを差し込むために使う。本番は既定のコンストラクタを使う。
     *
     * @param fontSource フォントの供給元
     * @throws NullPointerException {@code fontSource} が null の場合
     */
    LayoutEngine(FontSource fontSource) {
        this.fontSource = Objects.requireNonNull(fontSource, "fontSource");
    }

    /**
     * 配置指定を解決する。
     *
     * @param input コンテナ、図形、辺の配置指定
     * @return 配置結果。各リストは ID 順。診断は対象ID順、同じ対象内ではコードの名前順
     * @throws NullPointerException {@code input} が null の場合
     */
    public LayoutResult layout(LayoutInput input) {
        Objects.requireNonNull(input, "input");
        return new Placer(input, fontSource).run();
    }

    /** 1回の配置。状態はここだけに閉じ、{@link LayoutEngine} は状態を持たない。 */
    private static final class Placer {

        private final List<ContainerSpec> containers;
        private final List<ShapeSpec> shapes;
        private final List<EdgeSpec> edges;
        private final FontSource fontSource;
        /** コンテナと図形を合わせた図形の ID 空間の出現回数。 */
        private final Map<String, Integer> shapeIdCounts = new HashMap<>();
        private final Map<String, ContainerSpec> uniqueContainers = new HashMap<>();
        private final Map<String, ShapeSpec> uniqueShapes = new HashMap<>();
        private final Map<String, Rect> containerBounds = new HashMap<>();
        private final Map<String, PlacedContainer> placedContainers = new HashMap<>();
        private final Map<String, PlacedShape> placedShapes = new HashMap<>();
        private final List<PlacedEdge> placedEdges = new ArrayList<>();
        private final List<LayoutDiagnostic> diagnostics = new ArrayList<>();
        /** ラベルの計測器と、フォントを読み込めなかったときの原因。最初にラベルを要したときに 1 回だけ決める。 */
        private LabelPlacer labelPlacer;
        private FontUnavailableException fontFailure;
        private boolean fontResolved;

        Placer(LayoutInput input, FontSource fontSource) {
            this.containers = input.containers();
            this.shapes = input.shapes();
            this.edges = input.edges();
            this.fontSource = fontSource;
        }

        LayoutResult run() {
            indexShapes();
            placeContainers();
            placeShapes();
            placeEdges();

            List<PlacedContainer> sortedContainers = new ArrayList<>(placedContainers.values());
            sortedContainers.sort(CONTAINER_ORDER);
            List<PlacedShape> sortedShapes = new ArrayList<>(placedShapes.values());
            sortedShapes.sort(SHAPE_ORDER);
            placedEdges.sort(EDGE_ORDER);
            List<LayoutDiagnostic> sortedDiagnostics = new ArrayList<>(diagnostics);
            sortedDiagnostics.sort(DIAGNOSTIC_ORDER);
            return new LayoutResult(sortedContainers, sortedShapes, placedEdges, sortedDiagnostics);
        }

        /** 図形の ID を数え、一意なものだけを配置対象にする。重複した ID の要素はすべて不成立にする (先勝ちにしない)。 */
        private void indexShapes() {
            for (ContainerSpec container : containers) {
                shapeIdCounts.merge(container.id(), 1, Integer::sum);
            }
            for (ShapeSpec shape : shapes) {
                shapeIdCounts.merge(shape.id(), 1, Integer::sum);
            }
            for (ContainerSpec container : containers) {
                if (shapeIdCounts.get(container.id()) == 1) {
                    uniqueContainers.put(container.id(), container);
                }
            }
            for (ShapeSpec shape : shapes) {
                if (shapeIdCounts.get(shape.id()) == 1) {
                    uniqueShapes.put(shape.id(), shape);
                }
            }
            Set<String> reported = new HashSet<>();
            for (ContainerSpec container : containers) {
                if (shapeIdCounts.get(container.id()) > 1 && reported.add(container.id())) {
                    diagnose(LayoutDiagnosticCode.DUPLICATE_ID, container.id(), DUPLICATE_SHAPE_MESSAGE);
                }
            }
            for (ShapeSpec shape : shapes) {
                if (shapeIdCounts.get(shape.id()) > 1 && reported.add(shape.id())) {
                    diagnose(LayoutDiagnosticCode.DUPLICATE_ID, shape.id(), DUPLICATE_SHAPE_MESSAGE);
                }
            }
        }

        /**
         * 親が配置済みのコンテナから順に配置する。1周で配置または不成立が決まった要素を取り除き、決まらなくなったら終わる。
         * 残った要素の親は必ず残った要素の中にいるため、親参照をたどると循環に至る。循環に参加している要素は
         * {@code PARENT_CYCLE}、循環の外側で循環している親を持つ要素は {@code UNKNOWN_PARENT} として報告する。
         */
        private void placeContainers() {
            TreeMap<String, ContainerSpec> pending = new TreeMap<>(uniqueContainers);
            boolean progress = true;
            while (progress) {
                progress = false;
                Iterator<ContainerSpec> iterator = pending.values().iterator();
                while (iterator.hasNext()) {
                    ContainerSpec container = iterator.next();
                    String parentId = container.parentId();
                    if (parentId == null) {
                        placeContainer(container, null);
                        iterator.remove();
                        progress = true;
                        continue;
                    }
                    Rect parent = containerBounds.get(parentId);
                    if (parent != null) {
                        placeContainer(container, parent);
                        iterator.remove();
                        progress = true;
                    } else if (uniqueContainers.containsKey(parentId) && pending.containsKey(parentId)) {
                        // 親の成否がまだ決まっていない。次周で親が配置されれば追従し、不成立になれば親不明として報告する。
                    } else {
                        diagnose(LayoutDiagnosticCode.UNKNOWN_PARENT, container.id(), unknownParentMessage(parentId));
                        iterator.remove();
                        progress = true;
                    }
                }
            }
            diagnoseUnplacedContainers(pending);
        }

        /**
         * 緩和が止まった時点で残ったコンテナを診断する。出発点から親参照をたどると、残った要素のどれかが再登場する。
         * 出発点自身が再登場すればその要素は循環に参加していて、別の要素が再登場すれば循環の外側である。
         * 外側の要素は直接の親が配置できなかったため {@code UNKNOWN_PARENT} とし、循環の当事者にはしない (13f R2)。
         */
        private void diagnoseUnplacedContainers(TreeMap<String, ContainerSpec> pending) {
            for (ContainerSpec container : pending.values()) {
                if (inParentCycle(container, pending)) {
                    diagnose(LayoutDiagnosticCode.PARENT_CYCLE, container.id(),
                            "親 `" + container.parentId() + "` への参照が循環しているため配置しない");
                } else {
                    diagnose(LayoutDiagnosticCode.UNKNOWN_PARENT, container.id(),
                            unknownParentMessage(container.parentId()));
                }
            }
        }

        /** 出発点から親参照をたどり、出発点自身に戻ってくれば循環に参加している。たどり先はすべて {@code pending} にいる。 */
        private static boolean inParentCycle(ContainerSpec start, Map<String, ContainerSpec> pending) {
            Set<String> visited = new HashSet<>();
            visited.add(start.id());
            String current = start.parentId();
            while (!visited.contains(current)) {
                visited.add(current);
                current = pending.get(current).parentId();
            }
            return current.equals(start.id());
        }

        private void placeContainer(ContainerSpec container, Rect parent) {
            if (container.parentId() != null && container.isAbsolute()) {
                diagnose(LayoutDiagnosticCode.INVALID_POSITION, container.id(),
                        "親 `" + container.parentId() + "` を持つ要素はグリッド座標で配置する必要があるため配置しない");
                return;
            }
            if (!isPositive(container.size())) {
                diagnose(LayoutDiagnosticCode.INVALID_SIZE, container.id(),
                        "寸法は 0 より大きい必要があるため配置しない (幅 " + container.size().width()
                                + "、高さ " + container.size().height() + ")");
                return;
            }
            double originX = parent == null ? 0 : parent.x();
            double originY = parent == null ? 0 : parent.y();
            double x;
            double y;
            if (container.position() instanceof LayoutPosition.Absolute(Point point)) {
                x = point.x();
                y = point.y();
            } else {
                LayoutPosition.Grid grid = (LayoutPosition.Grid) container.position();
                x = originX + GRID * grid.x();
                y = originY + GRID * grid.y();
            }
            Rect bounds = toRect(x, y, container.size());
            if (bounds == null) {
                diagnose(LayoutDiagnosticCode.UNREPRESENTABLE_COORDINATE, container.id(),
                        "左上の座標を有限値で表せないため配置しない");
                return;
            }
            containerBounds.put(container.id(), bounds);
            placedContainers.put(container.id(), new PlacedContainer(container.id(), container.parentId(), bounds));
        }

        private void placeShapes() {
            List<ShapeSpec> ordered = new ArrayList<>(uniqueShapes.values());
            ordered.sort(Comparator.comparing(ShapeSpec::id));
            for (ShapeSpec shape : ordered) {
                Rect parent = null;
                if (shape.parentId() != null) {
                    parent = containerBounds.get(shape.parentId());
                    if (parent == null) {
                        diagnose(LayoutDiagnosticCode.UNKNOWN_PARENT, shape.id(),
                                unknownParentMessage(shape.parentId()));
                        continue;
                    }
                    if (shape.position() instanceof LayoutPosition.Absolute) {
                        diagnose(LayoutDiagnosticCode.INVALID_POSITION, shape.id(),
                                "親 `" + shape.parentId() + "` を持つ要素はグリッド座標で配置する必要があるため配置しない");
                        continue;
                    }
                }
                if (!isPositive(shape.size())) {
                    diagnose(LayoutDiagnosticCode.INVALID_SIZE, shape.id(),
                            "寸法は 0 より大きい必要があるため配置しない (幅 " + shape.size().width()
                                    + "、高さ " + shape.size().height() + ")");
                    continue;
                }
                if (shape.label() != null && !hasValidSize(shape.label(), shape.id())) {
                    continue;
                }
                double originX = parent == null ? 0 : parent.x();
                double originY = parent == null ? 0 : parent.y();
                double centerX;
                double centerY;
                if (shape.position() instanceof LayoutPosition.Absolute(Point point)) {
                    centerX = point.x();
                    centerY = point.y();
                } else {
                    LayoutPosition.Grid grid = (LayoutPosition.Grid) shape.position();
                    centerX = originX + GRID * grid.x();
                    centerY = originY + GRID * grid.y();
                }
                Rect bounds = toRect(centerX - shape.size().width() / 2, centerY - shape.size().height() / 2,
                        shape.size());
                if (bounds == null) {
                    diagnose(LayoutDiagnosticCode.UNREPRESENTABLE_COORDINATE, shape.id(),
                            "中心の座標を有限値で表せないため配置しない");
                    continue;
                }
                PlacedLabel label = null;
                if (shape.label() != null) {
                    label = placeLabel(shape, bounds);
                    if (label == null) {
                        continue;
                    }
                }
                placedShapes.put(shape.id(), new PlacedShape(shape.id(), shape.parentId(), bounds, shape.shape(), label));
            }
        }

        /**
         * ラベルのフォントサイズ・行高倍率・配置領域の寸法が 0 より大きいかを調べ、そうでなければ {@code INVALID_SIZE} を返す。
         * 図形本体の寸法と同じコードにし、文言でどの値かを識別できるようにする。
         */
        private boolean hasValidSize(LabelSpec label, String shapeId) {
            if (label.fontSize() <= 0) {
                diagnose(LayoutDiagnosticCode.INVALID_SIZE, shapeId,
                        "ラベルのフォントサイズは 0 より大きい必要があるため配置しない (フォントサイズ " + label.fontSize() + ")");
                return false;
            }
            if (label.lineHeight() <= 0) {
                diagnose(LayoutDiagnosticCode.INVALID_SIZE, shapeId,
                        "ラベルの行高倍率は 0 より大きい必要があるため配置しない (行高倍率 " + label.lineHeight() + ")");
                return false;
            }
            if (label.area().width() <= 0 || label.area().height() <= 0) {
                diagnose(LayoutDiagnosticCode.INVALID_SIZE, shapeId,
                        "ラベルの配置領域の寸法は 0 より大きい必要があるため配置しない (幅 " + label.area().width()
                                + "、高さ " + label.area().height() + ")");
                return false;
            }
            return true;
        }

        /**
         * ラベルを計測・配置する。領域超過は失敗にしない (ADR-0017 決定3)。失敗したときは診断を返して null を返す。
         * フォントは最初のラベルで 1 回だけ解決し、失敗も使い回す (図形ごとに読み込み直さない)。
         */
        private PlacedLabel placeLabel(ShapeSpec shape, Rect bounds) {
            LabelSpec label = shape.label();
            double areaX = bounds.x() + label.area().x();
            double areaY = bounds.y() + label.area().y();
            if (!isFinite(areaX, areaY, areaX + label.area().width(), areaY + label.area().height())) {
                diagnose(LayoutDiagnosticCode.UNREPRESENTABLE_COORDINATE, shape.id(),
                        "ラベルの配置領域の座標を有限値で表せないため配置しない");
                return null;
            }
            if (!fontResolved) {
                fontResolved = true;
                try {
                    labelPlacer = new LabelPlacer(fontSource.font());
                } catch (FontUnavailableException e) {
                    fontFailure = e;
                }
            }
            if (labelPlacer == null) {
                diagnose(LayoutDiagnosticCode.FONT_UNAVAILABLE, shape.id(),
                        "ラベルを計測するフォントを読み込めないため配置しない (" + fontFailure.getMessage() + ")");
                return null;
            }
            PlacedLabel placed = labelPlacer.place(label, bounds);
            if (placed == null) {
                diagnose(LayoutDiagnosticCode.UNREPRESENTABLE_COORDINATE, shape.id(),
                        "ラベルの行の位置を有限値で表せないため配置しない");
                return null;
            }
            return placed;
        }

        /** 辺は図形とは別の ID 空間を持つ (ADR-0011 決定1)。辺どうしの重複だけを不成立にする。 */
        private void placeEdges() {
            Map<String, Integer> counts = new HashMap<>();
            for (EdgeSpec edge : edges) {
                counts.merge(edge.id(), 1, Integer::sum);
            }
            Map<String, Rect> connectable = connectableBounds();
            List<EdgeSpec> ordered = new ArrayList<>(edges);
            ordered.sort(Comparator.comparing(EdgeSpec::id));
            Set<String> reported = new HashSet<>();
            for (EdgeSpec edge : ordered) {
                if (counts.get(edge.id()) > 1) {
                    if (reported.add(edge.id())) {
                        diagnose(LayoutDiagnosticCode.DUPLICATE_ID, edge.id(), DUPLICATE_EDGE_MESSAGE);
                    }
                    continue;
                }
                Rect source = connectable.get(edge.sourceId());
                if (source == null) {
                    diagnose(LayoutDiagnosticCode.UNKNOWN_SHAPE, edge.id(),
                            "接続元 `" + edge.sourceId() + "` が配置されていないため配線指定を解決しない");
                    continue;
                }
                Rect target = connectable.get(edge.targetId());
                if (target == null) {
                    diagnose(LayoutDiagnosticCode.UNKNOWN_SHAPE, edge.id(),
                            "接続先 `" + edge.targetId() + "` が配置されていないため配線指定を解決しない");
                    continue;
                }
                resolvePoints(edge, source, target);
            }
        }

        /**
         * 辺の両端が参照できる配置済みの要素 (コンテナと図形) の外接矩形を、ID で引けるようにする (ADR-0020 決定1)。
         * 親 ({@code parentId}) と点列の基準 ({@code frameId}) はコンテナだけを参照するため、図形を {@code containerBounds}
         * に加えることはできず、辺の両端用にはこの写像を使う。
         *
         * <p>コンテナと図形は同じ ID 空間にあり、重複した ID はどちらにも配置されないため ({@link #indexShapes})、
         * 参照は ID の完全一致だけで決まる。「図形を先に探し、なければコンテナ」とような検索順で解決すると、
         * この不変条件が破れたときに片方に黙って接続する (先勝ち) ことになるため、書かない。写像の作成時に ID の衝突を検査する。
         */
        private Map<String, Rect> connectableBounds() {
            Map<String, Rect> bounds = new HashMap<>(placedContainers.size() + placedShapes.size());
            for (PlacedContainer container : placedContainers.values()) {
                bounds.put(container.id(), container.bounds());
            }
            for (PlacedShape shape : placedShapes.values()) {
                if (bounds.put(shape.id(), shape.bounds()) != null) {
                    // indexShapes が保証するため起きない。黙って上書きしないための検査。
                    throw new IllegalStateException("container and shape share the id " + shape.id());
                }
            }
            return bounds;
        }

        /**
         * 点列を絶対座標に変換できれば辺を配置する。基準が不明または表現不能な点があれば診断を返す。
         * 両端の矩形は配置済みの図形またはコンテナの外接矩形で、接続点と外向きは図形とコンテナで同じ規則で決める。
         */
        private void resolvePoints(EdgeSpec edge, Rect sourceBounds, Rect targetBounds) {
            List<Point> points = new ArrayList<>(edge.points().size());
            for (PointSpec spec : edge.points()) {
                Rect frame = null;
                if (spec.frameId() != null) {
                    frame = containerBounds.get(spec.frameId());
                    if (frame == null) {
                        diagnose(LayoutDiagnosticCode.UNKNOWN_FRAME, edge.id(),
                                "点列の基準 `" + spec.frameId() + "` が配置されていないため配線指定を解決しない");
                        return;
                    }
                }
                double originX = frame == null ? 0 : frame.x();
                double originY = frame == null ? 0 : frame.y();
                double x;
                double y;
                if (spec.position() instanceof LayoutPosition.Absolute(Point point)) {
                    x = point.x();
                    y = point.y();
                } else {
                    LayoutPosition.Grid grid = (LayoutPosition.Grid) spec.position();
                    x = originX + GRID * grid.x();
                    y = originY + GRID * grid.y();
                }
                if (!Double.isFinite(x) || !Double.isFinite(y)) {
                    diagnose(LayoutDiagnosticCode.UNREPRESENTABLE_COORDINATE, edge.id(),
                            "点列の座標を有限値で表せないため配線指定を解決しない");
                    return;
                }
                points.add(new Point(x, y));
            }
            ConnectionResolver.Pair ends = resolveEnds(edge, sourceBounds, targetBounds, points);
            placedEdges.add(new PlacedEdge(edge.id(), edge.sourceId(), edge.targetId(), ends.source(), ends.target(),
                    edge.mode(), points));
        }

        /**
         * 両端の接続点と外向きを決める。明示された辺を最優先にする (ADR-0002 決定6・9)。
         * 図形とコンテナで同じ規則を使い、コンテナは外周矩形の辺の中央を候補にする (ADR-0020 決定1)。
         *
         * <ul>
         *   <li>AUTO は相手の中心を参照する。</li>
         *   <li>VIA は始端が最初、終端が最後の必須通過点を参照する。必須点がなければ AUTO と同じ。</li>
         *   <li>FIXED は始端が最初、終端が最後の折れ点を参照する。折れ点がなければ両端の候補を組み合わせて評価する。
         *       候補ごとにその接続点から折れ点への線分で評価するため、辺が未確定でも決まり、
         *       線分と端点が互いの確定を待つ状態にならない (ADR-0002 決定9)。</li>
         * </ul>
         *
         * <p>自己ループでは、少なくとも一端を自動決定するとき、先に決めた端の辺を後で決める端の候補から除く
         * (折れ点のない FIXED は両端が同じ辺になる組を候補から除く)。両端とも未指定なら始端を先に決める。
         * 両端とも明示された場合は同じ辺でもそのまま返す。明示された辺と折れ点の方向が矛盾しても修正しない (検査は validation)。
         *
         * @param edge   辺の配置指定。両端の ID は配置済みの図形またはコンテナを指す
         * @param source 接続元の外接矩形
         * @param target 接続先の外接矩形
         * @param points 絶対座標に変換済みの点列
         * @return 始端と終端の接続点
         */
        private static ConnectionResolver.Pair resolveEnds(EdgeSpec edge, Rect source, Rect target,
                                                           List<Point> points) {
            boolean selfLoop = edge.sourceId().equals(edge.targetId());
            if (edge.mode() == RoutingMode.FIXED && points.isEmpty()) {
                return ConnectionResolver.nearest(source, edge.sourceSide(), target, edge.targetSide(), selfLoop);
            }
            Point sourceReference;
            Point targetReference;
            if (points.isEmpty()) {
                sourceReference = center(target);
                targetReference = center(source);
            } else {
                sourceReference = points.get(0);
                targetReference = points.get(points.size() - 1);
            }
            if (selfLoop && edge.targetSide() != null && edge.sourceSide() == null) {
                ConnectionPoint targetPoint = ConnectionResolver.toward(target, edge.targetSide(), targetReference,
                        Set.of());
                return new ConnectionResolver.Pair(
                        ConnectionResolver.toward(source, null, sourceReference, Set.of(targetPoint.side())),
                        targetPoint);
            }
            ConnectionPoint sourcePoint = ConnectionResolver.toward(source, edge.sourceSide(), sourceReference,
                    Set.of());
            ConnectionPoint targetPoint = ConnectionResolver.toward(target, edge.targetSide(), targetReference,
                    selfLoop ? Set.of(sourcePoint.side()) : Set.of());
            return new ConnectionResolver.Pair(sourcePoint, targetPoint);
        }

        private static Point center(Rect bounds) {
            return new Point(bounds.x() + bounds.width() / 2, bounds.y() + bounds.height() / 2);
        }

        private void diagnose(LayoutDiagnosticCode code, String subjectId, String message) {
            diagnostics.add(new LayoutDiagnostic(code, subjectId, message));
        }

        /** 親不明の文言。親が配置されていない原因 (不明、重複、不成立、循環) は親側の診断が伝える。 */
        private static String unknownParentMessage(String parentId) {
            return "親 `" + parentId + "` が配置されていないため配置しない";
        }

        private static boolean isPositive(LayoutSize size) {
            return size.width() > 0 && size.height() > 0;
        }

        private static boolean isFinite(double... values) {
            for (double value : values) {
                if (!Double.isFinite(value)) {
                    return false;
                }
            }
            return true;
        }

        /** 左上と寸法から矩形を作る。右端・下端を含めて有限でなければ null を返す。 */
        private static Rect toRect(double x, double y, LayoutSize size) {
            if (!Double.isFinite(x) || !Double.isFinite(y)
                    || !Double.isFinite(x + size.width()) || !Double.isFinite(y + size.height())) {
                return null;
            }
            return new Rect(x, y, size.width(), size.height());
        }
    }
}
