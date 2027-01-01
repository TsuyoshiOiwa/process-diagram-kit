# 配置 (layout) の入出力の型
対象　`io.github.tsuyoshioiwa.pdk.layout` の公開型の対応関係 (どの入力型がどの出力型に対応し、何で結び付き、どの成分が null を返し、2 つの入口が何を共有するか) を確認する人向け。[配置 (layout) の概要](overview.md) の「2.3 入出力の型の関係」の詳細。各型・コンストラクタ・メソッドの契約は Javadoc を正本とする (ソースの Javadoc コメントを直接読む。HTML として通読するときは [エンジン開発ガイド](../../../../engine/README.md) の「コマンド」で生成する)。
[エンジン設計の索引](../README.md) へ戻る。

## 責務と境界

型をまたぐ規則 (対応関係、名前空間、null の成分、入口ごとの共有) を 1 箇所に置く。変更の機会は公開型の追加・変更 (図形ラベル、辺ラベルのような機能追加) だけで、確認は `LayoutInputTest`、`LabelSpecTest`、`EdgeLabelSpecTest` が担う。クラス図が大きいため概要から切り離したが、規則の要約は概要の「2.3」に残してある。個々の型の契約 (引数の意味、構築時の例外) は Javadoc、処理の順序と内部の依存は [配置 (layout) 開発者向け](developer-guide.md) にあり、ここでは扱わない。

## 入出力の型の関係

図形配置 (`LayoutEngine.layout`) と辺ラベル配置 (`EdgeLabelPlacer.place`、配線後) の 2 つの入口があり、入力と出力はそれぞれ対応する型で結ぶ。両者は `LabelLine` (1 行) だけを共有し、`LayoutInput` / `LayoutResult` と `EdgeLabelSpec` / `EdgeLabelResult` は独立である (ADR-0019 決定1、ADR-0022 決定3)。

| 入力 | 出力 | 結び付けるもの | null を返す成分 |
|---|---|---|---|
| `LayoutInput` (`containers`、`shapes`、`edges`) | `LayoutResult` (`containers`、`shapes`、`edges`、`diagnostics`) | 各リストは ID 順。成立した要素だけを出力に含む | — |
| `ContainerSpec` | `PlacedContainer` | 出現ID | — |
| `ShapeSpec` | `PlacedShape` | 出現ID | `ShapeSpec.label`、`PlacedShape.label` (ラベルなし) |
| `LabelSpec` (`ShapeSpec.label`) | `PlacedLabel` (`PlacedShape.label`) | `ShapeSpec` の中に置く | `PlacedLabel.ink` (全行にインクなし) |
| `PlacedLabel` | `LabelLine` の並び (1 行以上) | 上から順 | — |
| `EdgeSpec` | `PlacedEdge` | 辺ID。両端の ID は `PlacedContainer` または `PlacedShape` | `EdgeSpec.sourceSide` / `targetSide` (未指定)、`PointSpec.frameId` (図の原点) |
| `EdgeLabelSpec` | `EdgeLabelResult` | 辺ID | `EdgeLabelSpec.wrapWidth` (折り返さない)、`EdgeLabelResult.label` (配置できなかった)、`EdgeLabelResult.failure` (不成立なし) |
| `EdgeLabelResult` | `PlacedEdgeLabel` (`label`)、`EdgeLabelWarning` の並び、`LayoutDiagnostic` (`failure`) | 辺ID | — |
| `PlacedEdgeLabel` | `LabelLine` の並び (1 行以上) | 上から順 | `PlacedEdgeLabel.ink` (全行にインクなし) |

`ContainerSpec` / `ShapeSpec` / `EdgeSpec` (入力) と `PlacedContainer` / `PlacedShape` / `PlacedEdge` (出力) は対応する型で、同じ出現ID・辺IDで結ぶ。`LayoutPosition.Absolute` はコンテナでは左上、図形では中心を表す。`RoutingMode` は routing の型ではなく layout 独自の列挙で、application が変換する。`ConnectionPoint` は routing の `Endpoint` ではなく、ノード ID を持たない (辺の `sourceId` / `targetId` が参照を持つ)。

`EdgeSpec` の `sourceId` / `targetId` は `ContainerSpec` と `ShapeSpec` の共通の名前空間を参照し、対応する `PlacedEdge` の `sourceId` / `targetId` は `PlacedContainer` または `PlacedShape` のいずれかの ID になる (ADR-0020 決定1)。辺はどちらに接続したかを示す型を持たず、呼び出し側は `LayoutResult.containers` と `shapes` に ID で照合する。`parentId` と `PointSpec.frameId` はコンテナだけを参照する。

辺ラベルは `EdgeLabelSpec` (辺 ID、確定経路の点列、文字条件、`EdgeLabelPattern`) が `EdgeLabelResult` (配置済みの `PlacedEdgeLabel`、警告、不成立) に対応する。`PlacedEdgeLabel` は選択した `Segment` と `LabelLine` の並びを持ち、行の位置の意味は図形ラベルと同じである。辺ラベルの型の詳細は [辺ラベルの配置 (配線後)](edge-labels.md#契約)。

```mermaid
classDiagram
    class LayoutEngine {
        +layout(LayoutInput) LayoutResult
    }
    class EdgeLabelPlacer {
        +place(EdgeLabelSpec) EdgeLabelResult
    }
    class LayoutInput {
        +List~ContainerSpec~ containers
        +List~ShapeSpec~ shapes
        +List~EdgeSpec~ edges
    }
    class LayoutResult {
        +List~PlacedContainer~ containers
        +List~PlacedShape~ shapes
        +List~PlacedEdge~ edges
        +List~LayoutDiagnostic~ diagnostics
        +hasDiagnostics() boolean
    }
    class LayoutPosition {
        <<sealed interface>>
    }
    class Absolute["LayoutPosition.Absolute"]
    class Grid["LayoutPosition.Grid"]
    class LayoutSize
    class ShapeKind {
        <<enumeration>>
    }
    class RoutingMode {
        <<enumeration>>
    }
    class HorizontalAlignment {
        <<enumeration>>
    }
    class VerticalAlignment {
        <<enumeration>>
    }
    class ContainerSpec {
        +String id
        +String parentId
        +LayoutPosition position
        +LayoutSize size
    }
    class ShapeSpec {
        +String id
        +String parentId
        +LayoutPosition position
        +ShapeKind shape
        +LayoutSize size
        +LabelSpec label
    }
    class LabelSpec {
        +String text
        +double fontSize
        +double lineHeight
        +boolean wrap
        +Rect area
        +HorizontalAlignment horizontal
        +VerticalAlignment vertical
    }
    class EdgeSpec {
        +String id
        +String sourceId
        +String targetId
        +Side sourceSide
        +Side targetSide
        +RoutingMode mode
        +List~PointSpec~ points
    }
    class PointSpec {
        +String frameId
        +LayoutPosition position
    }
    class PlacedContainer {
        +String id
        +String parentId
        +Rect bounds
    }
    class PlacedShape {
        +String id
        +String parentId
        +Rect bounds
        +ShapeKind shape
        +PlacedLabel label
    }
    class PlacedLabel {
        +Rect area
        +List~LabelLine~ lines
        +Rect ink
    }
    class LabelLine {
        +String text
        +Point start
    }
    class PlacedEdge {
        +String id
        +String sourceId
        +String targetId
        +ConnectionPoint source
        +ConnectionPoint target
        +RoutingMode mode
        +List~Point~ points
    }
    class ConnectionPoint {
        +Point point
        +Side side
        +at(Rect, Side) ConnectionPoint
    }
    class LayoutDiagnostic {
        +LayoutDiagnosticCode code
        +String subjectId
        +String message
    }
    class LayoutDiagnosticCode {
        <<enumeration>>
    }
    class EdgeLabelSpec {
        +String edgeId
        +List~Point~ route
        +String text
        +double fontSize
        +double lineHeight
        +Double wrapWidth
        +EdgeLabelPattern pattern
    }
    class EdgeLabelPattern {
        +Selection selection
        +Horizontal horizontal
        +Vertical vertical
        +double gap
    }
    class EdgeLabelResult {
        +String edgeId
        +PlacedEdgeLabel label
        +List~EdgeLabelWarning~ warnings
        +LayoutDiagnostic failure
    }
    class PlacedEdgeLabel {
        +int segmentIndex
        +Segment segment
        +Rect area
        +List~LabelLine~ lines
        +Rect ink
    }
    class EdgeLabelWarning {
        +EdgeLabelWarningCode code
        +String edgeId
        +String message
    }
    class EdgeLabelWarningCode {
        <<enumeration>>
    }

    LayoutEngine ..> LayoutInput : 入力
    LayoutEngine ..> LayoutResult : 出力
    EdgeLabelPlacer ..> EdgeLabelSpec : 入力
    EdgeLabelPlacer ..> EdgeLabelResult : 出力
    LayoutInput "1" *-- "0..*" ContainerSpec : containers
    LayoutInput "1" *-- "0..*" ShapeSpec : shapes
    LayoutInput "1" *-- "0..*" EdgeSpec : edges
    LayoutPosition <|.. Absolute
    LayoutPosition <|.. Grid
    ContainerSpec --> LayoutPosition : position
    ContainerSpec --> LayoutSize : size
    ShapeSpec --> LayoutPosition : position
    ShapeSpec --> LayoutSize : size
    ShapeSpec --> ShapeKind : shape
    ShapeSpec --> LabelSpec : label (0..1)
    LabelSpec --> Rect : area
    LabelSpec --> HorizontalAlignment : horizontal
    LabelSpec --> VerticalAlignment : vertical
    EdgeSpec "1" *-- "0..*" PointSpec : points (順序付き)
    EdgeSpec --> RoutingMode : mode
    EdgeSpec ..> ContainerSpec : sourceId / targetId
    EdgeSpec ..> ShapeSpec : sourceId / targetId
    PointSpec --> LayoutPosition : position
    PointSpec ..> ContainerSpec : frameId (0..1)
    LayoutResult "1" *-- "0..*" PlacedContainer : containers (ID 順)
    LayoutResult "1" *-- "0..*" PlacedShape : shapes (ID 順)
    LayoutResult "1" *-- "0..*" PlacedEdge : edges (ID 順)
    LayoutResult "1" *-- "0..*" LayoutDiagnostic : diagnostics
    PlacedContainer --> Rect : bounds
    PlacedShape --> Rect : bounds
    PlacedShape --> ShapeKind : shape
    PlacedShape --> PlacedLabel : label (0..1)
    PlacedLabel --> Rect : area
    PlacedLabel "1" *-- "1..*" LabelLine : lines (上から順)
    PlacedLabel --> Rect : ink (0..1)
    LabelLine --> Point : start
    PlacedEdge "1" *-- "2" ConnectionPoint : source, target
    PlacedEdge "1" *-- "0..*" Point : points (順序付き)
    PlacedEdge --> RoutingMode : mode
    PlacedEdge ..> PlacedContainer : sourceId / targetId
    PlacedEdge ..> PlacedShape : sourceId / targetId
    ConnectionPoint --> Point : point
    ConnectionPoint --> Side : side
    LayoutDiagnostic --> LayoutDiagnosticCode : code
    EdgeLabelSpec "1" *-- "2..*" Point : route (順序付き)
    EdgeLabelSpec --> EdgeLabelPattern : pattern
    EdgeLabelResult --> PlacedEdgeLabel : label (0..1)
    EdgeLabelResult "1" *-- "0..*" EdgeLabelWarning : warnings (発生順)
    EdgeLabelResult --> LayoutDiagnostic : failure (0..1)
    PlacedEdgeLabel --> Segment : segment
    PlacedEdgeLabel --> Rect : area
    PlacedEdgeLabel "1" *-- "1..*" LabelLine : lines (上から順)
    PlacedEdgeLabel --> Rect : ink (0..1)
    EdgeLabelWarning --> EdgeLabelWarningCode : code
```

`Rect`、`Point`、`Side`、`Segment` は `geometry` の型。`EdgeSpec` の `sourceSide` / `targetSide` と `PointSpec` の `frameId` は省略可 (null)。`ShapeSpec.label`、`PlacedShape.label`、`PlacedLabel.ink` も null を返す (未指定、ラベルなし、インクなし)。辺ラベルでは `EdgeLabelSpec.wrapWidth` (折り返さない)、`EdgeLabelResult.label` (配置できなかった)、`EdgeLabelResult.failure` (不成立なし)、`PlacedEdgeLabel.ink` (インクなし) が null を返す。`EdgeLabelPattern` の `Selection` / `Horizontal` / `Vertical` は `EdgeLabelPattern` の中の列挙。

## 関連資料

- [配置 (layout) の概要](overview.md) (利用方法、入力仕様、出力仕様、エラー仕様)、[辺ラベルの配置 (配線後)](edge-labels.md) (辺ラベルの型ごとの契約)、[配置 (layout) 開発者向け](developer-guide.md) (内部の依存方向の図)。
- [座標と経路の値](../geometry.md) (`Point`、`Rect`、`Side`、`Segment`)。
