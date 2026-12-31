# 配置 (layout) の概要
対象　`io.github.tsuyoshioiwa.pdk.layout` を application などから呼び出す人向けの仕様。呼び出しに使う型、入力・出力の契約、エラー、実行特性を示す。ラベルの計測・折り返し・配置の詳細は [図形ラベルの計測と配置](labels.md)、内部の構成は [配置 (layout) 開発者向け](developer-guide.md)。設計の経緯と実装前に決めた点は `docs/plans/13-layout-design.md`、`docs/plans/13e-layout-implementation.md`、`docs/plans/13e-2-label-layout.md`、実装レビューへの修正は `docs/plans/13f-layout-implementation-review.md`。
[エンジン設計の索引](../README.md) へ戻る。

## 1. 責務と境界

### 1.1 提供する機能

- 出現ID、親参照、位置、確定寸法、辺の指定から、図全体の座標系におけるコンテナと図形の絶対矩形、辺の両端の接続点と外向き、指定点列の絶対座標を返す (ADR-0016 決定9)。
- 図形の解決済みラベル (`LabelSpec`) から、選択済みの配置パターンに従って各行のベースライン上の描画開始点と実描画領域を返す (ADR-0017 決定3・5)。明示改行を尊重し、折り返しが有効なら行の送り幅だけで分割する。領域を超えても全文を行として返し、診断は出さない。
- グリッド間隔は縦横とも `LayoutEngine.GRID` (20図内px)。絶対位置は丸めず、端・接続点・ラベルの行を再スナップしない (ADR-0015 決定4)。
- 配置は ID と親子関係だけから決まる。ある図形を追加・削除・変更しても、同じ定義や座標系を参照していない図形の位置は変わらない (13-layout-design.md §1)。入力のリストの順序にも依存しない。ラベルの計測も出現ごとに独立で、ラベルの有無は図形本体の矩形と接続点を変えない。
- 未指定の接続方向は layout が決める (3.3)。明示された方向を最優先にし、FIXED で折れ点の方向と矛盾しても修正しない (ADR-0002 決定9)。
- 辺の両端は図形とコンテナ (Pool・Lane) のどちらにも接続できる (ADR-0020 決定1)。型ごとの接続可否属性や業務上の接続制約は設けず、配置済みなら同じ規則で外周矩形の辺の中央に接続点を置く。参照先が配置されていなければ `UNKNOWN_SHAPE` (5.1)。
- 不成立の要素は結果から除いて `LayoutDiagnostic` として返し、成立した要素は結果に含める。続行・停止は呼び出し側が決める (ADR-0016 決定8)。
- 外部ライブラリ、外部プロセス、ファイルシステムを使わない。文字計測には JDK の Java2D と、JAR に同梱した IPAゴシック (クラスパスから読む) を使う。利用者は `geometry`、`layout` の型だけを使う。

### 1.2 パッケージの位置付け

```mermaid
flowchart TD
    D["diagram<br/>参照の解決"]
    L["layout<br/>配置・接続点の確定<br/>図形ラベルの計測と配置"]
    A["application<br/>障害物の選別、配線入力の組み立て"]
    R["routing<br/>自動配線 (AUTO・VIA)"]
    V["validation<br/>固定経路の検査"]
    M["application<br/>診断の集約、結果の統合"]
    S["scene<br/>描画情報の構築"]

    D -->|"LayoutInput"| L
    L -->|"LayoutResult"| A
    A -->|"AUTO / VIA"| R
    A -->|FIXED| V
    R -->|RoutingResult| M
    V -->|検査結果| M
    L -->|"配置 (LayoutResult)"| S
    D -->|"解決済みの図のモデル"| S
    M -->|経路| S

    style L fill:#1168bd,color:#fff
```

呼び出し側 (application) が実装することは、diagram が解決した図のモデルから `LayoutInput` を作り、結果の図形のうち `z >= 0` のものを routing の `Node` / `Obstacle` に、辺の両端の `ConnectionPoint` を routing の `Endpoint` に変換して `RoutingRequest` を組み立てることである (ADR-0016 決定9・10)。辺の両端は図形とコンテナのどちらにも指定できるため、`PlacedEdge` の `sourceId` / `targetId` は `LayoutResult.shapes` と `LayoutResult.containers` の両方から探す (ADR-0020 決定1)。結果では図形とコンテナの区別が保たれ、辺はどちらに接続したかを型で示さない。ラベルの `PlacedLabel.ink()` (実描画領域) を障害物にするかどうか、配線の余白をどう扱うかも application が決める (ADR-0014 の検討事項。layout は余白を加えない)。描画属性 (形状、アイコン、スタイル、z) は `LayoutResult` に持たせず、scene は解決済みの図のモデルから受け取る。diagram と application は未実装。

### 1.3 担当しないこと

| やらないこと | 担当 |
|---|---|
| 型・具象要素・出現の参照の解決 (未登録の型、不明な出現ID) | diagram (未実装)。layout は親・両端・点列の基準が配置済みかだけを見て `UNKNOWN_PARENT` / `UNKNOWN_SHAPE` / `UNKNOWN_FRAME` を返す |
| 型ごとの接続可否 (例: あるフロー種別は Pool にだけ接続できる)、業務上の接続制約 | 設けない・検査しない (ADR-0020 決定1)。layout は配置済みの図形とコンテナならどの組にも接続点と外向きを返す。業務上の意味検査は実装しない (ADR-0016 決定8)。将来必要になれば diagram |
| 業務上の意味検査 (フロー種別、到達可能性、Lane と担当者の一致) | 実装しない (ADR-0016 決定8)。将来必要になれば diagram |
| 図形の寸法を内容 (ラベルの長さ) で変えること | やらない。寸法は型で確定する (ADR-0015 決定3)。ラベルが収まらなくても他の図形を動かさない |
| ラベルの文字列・フォントサイズ・行高倍率・折り返し・配置パターンの定義と上書きの解決、パターン名の解決 | registry・diagram (ADR-0017 決定1・2)。layout は解決済みの `LabelSpec` を受け取る |
| ラベルの切り詰め、縮小、禁則処理、英単語単位の折り返し、オフセット、回転、配置領域の auto、複数ラベル | しない (ADR-0017 決定2・3)。領域を超えたらそのまま返す |
| 描画順、障害物の選別 (図形の `z >= 0`)、経路探索 | application、routing、scene |
| 親領域からのはみ出し、図形同士の重なり、配線に必要な通行領域、ラベルと線の交差 | validation の幾何検査 (未実装)、routing |
| FIXED の明示方向と折れ点の矛盾の検査 | validation (`FixedRouteValidator`)。layout は明示を優先するだけ |
| 経路上のラベル (辺ラベル) の最終配置 | 配線後。担当は application・scene の設計時に決める (ADR-0016 決定9、ADR-0017 決定5) |
| ラベルを SVG で描くときのフォント指定 | scene・render。layout は行の文字列とベースラインの開始点だけを返し、描画属性は図のモデルから取る |
| 描画、診断の表示 | scene、render、cli |

### 1.4 対応状況

設計で決まっていることと、今の実装で動くことを区別する。

| 機能 | 現行実装 | 設計 |
|---|---|---|
| グリッド座標・絶対位置から絶対矩形を求める | 対応済み (2026-12-31、13e-1)。`LayoutEngine.layout` | ADR-0015 決定3・4、ADR-0016 決定9 |
| 指定点列の絶対座標化 | 対応済み (13e-1) | 13-layout-design.md §5 |
| 未指定の接続方向の確定 | 対応済み (13e-3)。AUTO・VIA・FIXED、折れ点なし、自己ループ。両端を明示した折れ点なしの FIXED 自己ループは 13f で修正 | ADR-0002 決定6・9、3.3 |
| 辺の両端としてのコンテナ (Pool・Lane の外周への接続) | 対応済み (2026-12-31)。図形とコンテナを同じ ID 空間で解決し、接続点と外向きの規則は図形と同じ | ADR-0020 決定1、3.2、3.4 |
| 配置の失敗の診断 | 対応済み (13e-1)。成立した要素は結果に残す。親参照の循環の当事者と循環している親を持つ要素の区別、表示に対象 ID の追加は 13f | ADR-0016 決定8 |
| 図形ラベルの計測、明示改行、幅による分割、整列、実描画領域 | 対応済み (13e-2)。`LabelSpec` → `PlacedLabel`。同梱の IPAゴシックで計測 | ADR-0017 決定2〜5、3.6、[図形ラベルの計測と配置](labels.md) |
| 辺ラベルの配置、配置領域の auto、複数ラベル | 未実装 (追加要件) | ADR-0017 |
| 配置に必須の情報が欠けたまま SVG を出力しない | 呼び出し側 (application、未実装) が `diagnostics` で判断 | ADR-0016 決定8 |

## 2. 利用方法

### 2.1 最小の呼び出し例

レーン (左上 (40, 40)、600×200) にタスク `a` と `b` をグリッド座標で置き、方向を指定しない AUTO の辺で結ぶ。

```java
import java.util.List;

import io.github.tsuyoshioiwa.pdk.geometry.Point;   // Rect, Side も結果に現れる
import io.github.tsuyoshioiwa.pdk.layout.*;          // ContainerSpec, EdgeSpec, LayoutDiagnostic, LayoutEngine, LayoutInput, LayoutPosition, LayoutResult, LayoutSize, PlacedEdge, PlacedShape, RoutingMode, ShapeKind, ShapeSpec

// コンテナの位置は左上、図形の位置は中心。Grid は親の左上を原点とし、間隔は 20
LayoutInput input = new LayoutInput(
        List.of(new ContainerSpec("lane", null, new LayoutPosition.Absolute(new Point(40, 40)),
                new LayoutSize(600, 200))),
        List.of(
                new ShapeSpec("a", "lane", new LayoutPosition.Grid(5, 3), ShapeKind.RECTANGLE,
                        new LayoutSize(160, 80)),
                new ShapeSpec("b", "lane", new LayoutPosition.Grid(20, 3), ShapeKind.RECTANGLE,
                        new LayoutSize(160, 80))),
        List.of(new EdgeSpec("e", "a", "b", null, null, RoutingMode.AUTO, List.of())));

LayoutResult result = new LayoutEngine().layout(input);

for (LayoutDiagnostic d : result.diagnostics()) {   // 不成立の要素。結果には含まれない
    System.out.println(d.display());
}
for (PlacedShape s : result.shapes()) {             // ID 順
    System.out.println(s.id() + " " + s.bounds());
}
PlacedEdge e = result.edges().get(0);               // ID 順
System.out.println(e.source().point() + " " + e.source().side() + " -> "
        + e.target().point() + " " + e.target().side());
```

この入力では診断はなく、`a` は `Rect(60, 60, 160, 80)`、`b` は `Rect(360, 60, 160, 80)` になる。辺 `e` の始端は `a` の東辺の中央 (220, 100) `EAST`、終端は `b` の西辺の中央 (360, 100) `WEST` になる (相手の中心を参照するため)。

- 配置に失敗しても例外にはならない。`diagnostics()` を見て続行するかは呼び出し側が決める (4.1)。
- `LayoutEngine` は状態を持たず、`close()` や後始末は不要。

図形にラベルを付けるには、`ShapeSpec` の第 6 成分に解決済みの `LabelSpec` を渡す (3.6)。diagram が型・具象要素・出現の上書きを解決した値と、選択した配置パターンの矩形と揃えを渡す。

```java
// 40×40 の Event。下に外部配置する bottom パターン (本体の左上から −40, 48、120×40、中央揃え)
LabelSpec label = new LabelSpec("開始", 12, 1, false, new Rect(-40, 48, 120, 40),
        HorizontalAlignment.CENTER, VerticalAlignment.TOP);
ShapeSpec event = new ShapeSpec("start", "lane", new LayoutPosition.Grid(3, 3), ShapeKind.CIRCLE,
        new LayoutSize(40, 40), label);
LayoutResult result = new LayoutEngine().layout(new LayoutInput(containers, List.of(event), List.of()));

PlacedShape placed = result.shapes().get(0);     // ID 順
PlacedLabel placedLabel = placed.label();        // ラベルがなければ null
placedLabel.area();                               // 配置領域 (絶対座標)。描画には使わない
for (LabelLine line : placedLabel.lines()) {      // 上から順
    line.text();                                  // 行の文字列 (折り返し済み、再計算不要)
    line.start();                                 // ベースライン上の描画開始点
}
placedLabel.ink();                                // 実描画領域 (絶対座標)。全行にインクがなければ null
```

- ラベルがあっても `placed.bounds()` と辺の接続点は変わらない。
- ラベルが領域を超えても全文が `lines` に入り、`diagnostics` には出ない。

### 2.2 公開型の索引

パッケージは `io.github.tsuyoshioiwa.pdk.geometry`、`io.github.tsuyoshioiwa.pdk.layout`。各型・コンストラクタ・メソッドの契約 (引数の意味、null の許容、構築時の例外、結果の内容と順序) は Javadoc を正本とする。契約を確認するときは `engine/src/main/java/` 配下のソースを直接読む。HTML として通読するときは [エンジン開発ガイド](../../../../engine/README.md) の「コマンド」で生成する ([文書・コメント規約](../documentation-policy.md#2-設計書の構成))。ここは目的から型を引く索引で、Javadoc と同じ内容は書かない。

| 目的 | 型・メソッド | この文書で扱うこと |
|---|---|---|
| 配置を実行する | `LayoutEngine.layout(LayoutInput)` | 4.1 結果の受け取り方、5. エラー仕様 |
| 要求を組む | `LayoutInput`、`ContainerSpec`、`ShapeSpec`、`LabelSpec`、`EdgeSpec`、`PointSpec` | 3.1 位置と寸法、3.2 点列と接続方向、3.4 ID のルール、3.5 入力時の例外、3.6 ラベル |
| 位置と寸法 | `LayoutPosition` (`Absolute` / `Grid`)、`LayoutSize`、`LayoutEngine.GRID` | 3.1 |
| 座標 | `geometry` の `Point`、`Rect`、`Side` | [座標と経路の値](../geometry.md) |
| 結果を受け取る | `LayoutResult`、`PlacedContainer`、`PlacedShape`、`PlacedEdge`、`PlacedLabel`、`LabelLine`、`ConnectionPoint` | 4.2 保証範囲、3.3 方向の決め方、[図形ラベルの計測と配置](labels.md) |
| 診断を見る | `LayoutDiagnostic`、`LayoutDiagnosticCode` | 5. エラー仕様 |

### 2.3 入出力の型の関係

`ContainerSpec` / `ShapeSpec` / `EdgeSpec` (入力) と `PlacedContainer` / `PlacedShape` / `PlacedEdge` (出力) は対応する型で、同じ出現ID・辺IDで結ぶ。`ShapeSpec` の `LabelSpec` (入力) は `PlacedShape` の `PlacedLabel` (出力) に対応し、`PlacedLabel` が `LabelLine` の並びを持つ。`LayoutPosition.Absolute` はコンテナでは左上、図形では中心を表す。`RoutingMode` は routing の型ではなく layout 独自の列挙で、application が変換する。`ConnectionPoint` は routing の `Endpoint` ではなく、ノード ID を持たない (辺の `sourceId` / `targetId` が参照を持つ)。

`EdgeSpec` の `sourceId` / `targetId` は `ContainerSpec` と `ShapeSpec` の共通の名前空間を参照し、対応する `PlacedEdge` の `sourceId` / `targetId` は `PlacedContainer` または `PlacedShape` のいずれかの ID になる (ADR-0020 決定1)。辺はどちらに接続したかを示す型を持たず、呼び出し側は `LayoutResult.containers` と `shapes` に ID で照合する。`parentId` と `PointSpec.frameId` はコンテナだけを参照する。

```mermaid
classDiagram
    class LayoutEngine {
        +layout(LayoutInput) LayoutResult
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

    LayoutEngine ..> LayoutInput : 入力
    LayoutEngine ..> LayoutResult : 出力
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
```

`Rect`、`Point`、`Side` は `geometry` の型。`EdgeSpec` の `sourceSide` / `targetSide` と `PointSpec` の `frameId` は省略可 (null)。`ShapeSpec.label`、`PlacedShape.label`、`PlacedLabel.ink` も null を返す (未指定、ラベルなし、インクなし)。

## 3. 入力仕様

### 3.1 位置と寸法

`ContainerSpec(id, parentId, position, size)` と `ShapeSpec(id, parentId, position, shape, size)`。

- **位置**　親のない要素は `Absolute` または `Grid` (図の原点 (0, 0) 基準)。親のある要素は `Grid` だけ (`Absolute` は `INVALID_POSITION`)。コンテナは左上、図形は中心を表す。
- **グリッド座標**　`Grid(x, y)` は `int` で負も許す。親の左上を原点とし、`(原点X + 20 × x, 原点Y + 20 × y)` に変換する。小数の黙示的な丸めはしない。一律の最大値は定めない。
- **絶対位置**　指定値をそのまま使い、20 の倍数へ丸めない。
- **寸法**　`LayoutSize` は有限値。0 以下は `INVALID_SIZE`。右端・下端を含めて有限でない座標は `UNREPRESENTABLE_COORDINATE`。
- **親**　`parentId` は配置済みのコンテナの ID。親は記述順に依らず先に配置される。親が配置されていなければ `UNKNOWN_PARENT`、その要素自身が親参照の循環に参加していれば `PARENT_CYCLE`。循環している親を持つだけの要素は `UNKNOWN_PARENT` になる (5.1)。

### 3.2 点列と接続方向

`EdgeSpec(id, sourceId, targetId, sourceSide, targetSide, mode, points)`。

| 方式 | `points` | layout から返るもの |
|---|---|---|
| AUTO | 空必須 (点列があると入力時例外) | 両端の `ConnectionPoint` と空の点列 |
| VIA | 必須通過点。通過する順序 | 両端と絶対座標の必須点 |
| FIXED | 全折れ点。折れ点がないことも許す | 両端と絶対座標の折れ点 |

- **点の基準**　`PointSpec(frameId, position)`。`Grid` の点は基準コンテナの左上が原点。`frameId` が null なら図の原点。`Absolute` の点に `frameId` は指定できない (入力時例外)。点ごとに基準を持つため、区画をまたぐ点列でも同じ規則で変換する。
- **両端** `sourceId` / `targetId` は図形またはコンテナ (Pool・Lane を含む) の出現IDで、同じ名前空間 (3.4) から ID の完全一致で解決する。型ごとの接続可否属性や業務上の接続制約は設けない (ADR-0020 決定1)。配置されていなければ `UNKNOWN_SHAPE` (接続元を先に調べる)。自分自身を指す辺 (自己ループ) は許す。
- **接続方向**　`sourceSide` / `targetSide` は任意指定。null なら layout が決める (3.3)。

### 3.3 方向の決め方

明示された辺を最優先にし、外接矩形のその辺の中央に置く。矩形・円・ひし形とも外接矩形の上下左右の中央を候補にする。コンテナ (Pool・Lane) は外周矩形の辺の中央で、図形とコンテナで同じ規則を使い、コンテナ固有の候補や優先順はない (ADR-0020 決定1)。未指定の場合、候補ごとに「その候補の接続点から参照点への線分」を見て、「辺の外向き ・ (参照点 − 接続点)」が最大の候補を選ぶ。同点では東、西、南、北の順 (横方向を優先)。

| 方式 | 始端の参照点 | 終端の参照点 |
|---|---|---|
| AUTO | 相手の中心 | 相手の中心 |
| VIA | 最初の必須点 (なければ AUTO と同じ) | 最後の必須点 (なければ AUTO と同じ) |
| FIXED | 最初の折れ点 | 最後の折れ点 |
| FIXED (折れ点なし) | 両端の候補 (16通り) のうち接続点間のマンハッタン距離が最小の組。同点は始端の外向き、次に終端の外向きを優先順どおりに選ぶ | 同左 |

参照点が図形の外にあれば、選んだ辺の接続点から参照点へ進む線分は外向きの成分を持つ。図形の中心からの方向で評価すると、横長の図形で右斜め上 (x の範囲内) の折れ点に東を選び、線分が図形の内部へ戻ることがある。接続点からの線分で評価するとそれが起きない。

FIXED の向きは、候補ごとにその接続点から最初 (最後) の折れ点への線分で決める。辺が未確定でも候補ごとに線分が引けるため、ADR-0002 決定9 の「最初と最後の線分から向きを決める」をそのまま適用でき、線分と端点が互いの確定を待つ状態にならない。

自己ループでは、少なくとも一端を自動決定するときは両端が同じ辺にならないようにする。端を順に決める方式では先に決めた端の辺を他方の候補から除き、両端とも未指定なら始端を先に決める。折れ点のない FIXED では両端が同じ辺になる組を候補から除く。100×50 の矩形では、AUTO (参照点は自分の中心) も折れ点のない FIXED (最短の組) も南 → 北になる。400×200 の Pool も同じく南 → 北になる。両端とも明示された場合は候補を評価せずにそのまま返し、同じ辺でも修正しない (検査は validation)。

### 3.4 ID のルール

ID は `String`。採番は layout は行わない (ADR-0011)。

| 規則 | 内容 |
|---|---|
| 禁止文字・予約語 | ない |
| 拒否される値 | null、空文字・空白のみ (入力時例外) |
| 比較 | `String.equals`。結果の並びは `String` の自然順 |
| 一意性 | 図形 (コンテナと図形を合わせた 1 つの名前空間) は一意。辺は辺どうしで一意。重複した ID の要素はすべて不成立で、先に現れた方を採用しない |
| 名前空間 | 図形と辺は別々 (ADR-0011 決定1)。図形 `x` と辺 `x` は共存する |
| 参照 | `parentId`、`frameId` はコンテナの ID、`sourceId` / `targetId` はコンテナまたは図形の ID との完全一致で解決する。配置結果では ID が一意なため、曖昧な参照 (検索順による解決) は発生しない。図形とコンテナが同名なら両方 `DUPLICATE_ID` で、これを参照する辺は `UNKNOWN_SHAPE` になる。同じ図形を複数の辺が参照するのは正常 |

### 3.5 入力時の例外

入力型の構築時と `layout` の呼び出し時に、呼び出し側の誤りだけを例外で返す。`IllegalArgumentException` または `NullPointerException`。空白の ID、null の成分、null のリスト・要素、非有限の寸法、`Absolute` の点への `frameId`、AUTO への点列、null の `input`。ラベルでは、null の `text`・`area`・揃え、非有限のフォントサイズ・行高倍率、配置領域の負の幅・高さ。親子関係の不整合、寸法が 0 以下、座標の表現不能、両端や基準の不明、ラベルの 0 以下の値、フォント資源の欠落・破損はここでは判定せず、配置時に `LayoutDiagnostic` になる (5. エラー仕様)。

### 3.6 ラベル

`LabelSpec(text, fontSize, lineHeight, wrap, area, horizontal, vertical)` を `ShapeSpec` の第 6 成分に置く。図形につき高々 1 つ。diagram が型 → 具象要素 → 出現の上書きを解決し、配置パターン (相対矩形と揃え) は型の定義から選択したものを渡す (ADR-0017 決定1・2)。layout は型の検索、既定値の補完、パターン名の解決をしない。

- **text**　表示文字列。CRLF、LF、CR を明示改行として扱い、連続する改行は空の行、末尾の改行は末尾の空の行になる。空白は削除しない。空文字は空 1 行のラベル (実描画領域なし)。
- **fontSize**　フォントサイズ (図内px)。0 より大きい必要がある (`INVALID_SIZE`)。小数も可。
- **lineHeight**　行の高さの倍率。行の高さは `fontSize × lineHeight`。0 より大きい必要がある (`INVALID_SIZE`)。
- **wrap**　折り返しの有無。明示した false は未指定と区別する (layout には解決済みの真偽を渡す)。有効なら、次の文字を含めた行の送り幅が配置領域の幅を超える直前で改行する。幅と送り幅が等しければ収める。単独でも超える文字は 1 行に置く。Unicode コードポイント単位で進み、サロゲートペアを分断しない。禁則処理と英単語の境界は扱わない。
- **area**　図形本体の左上を原点とする相対矩形 (`Rect`。x、y、幅、高さ)。原点は負も許す (外部配置)。幅と高さは 0 より大きい必要がある (`INVALID_SIZE`)。配置領域の絶対座標はグリッドに再整列しない。
- **horizontal** / **vertical**　`LEFT` / `CENTER` / `RIGHT` と `TOP` / `CENTER` / `BOTTOM`。各行を行の送り幅で水平に揃え、全行の行ボックス (行の高さ × 行数) を垂直に揃える。余りが負でも同じ計算で、はみ出しても位置を戻さない。矩形や揃えの個別上書き、オフセットは導入しない (ADR-0017 決定2)。

計測は JAR に同梱した IPAゴシックで行う (ADR-0017 決定4)。処理の詳細 (行の分割、ベースラインの位置、実描画領域の集約) は [図形ラベルの計測と配置](labels.md#処理)。

## 4. 出力仕様

### 4.1 結果の受け取り方

```mermaid
flowchart TD
    A["LayoutInput の構築"] --> B{"構築成功？"}
    B -->|いいえ| C["入力例外への対応"]
    B -->|はい| D["LayoutEngine.layout"]
    D --> E["LayoutResult"]
    E --> F{"diagnostics は空？"}
    F -->|はい| G["配置結果を配線・描画へ渡す"]
    F -->|いいえ| H["診断を集約し、続行・停止を判断"]
    H -->|独立な要素は成立| G
    H -->|配置に必須の情報が欠けた| I["SVG を出力しない"]
```

- `LayoutResult` は常に返る。失敗は例外ではなく `diagnostics` に入る。成立した要素は `containers` / `shapes` / `edges` に含まれ、不成立の要素は含まれない。
- 各リストは ID 順、診断は対象ID順。入力のリストの順序に依らない。
- `PlacedEdge` の `sourceId` / `targetId` は `containers` または `shapes` のいずれかに現れる ID で、辺がどちらに接続したかは ID で照合する (2.3)。端点が解決できなかった辺は `edges` に含まれず、`UNKNOWN_SHAPE` として返る。
- 呼び出し側は `code` を使って処理を分岐する。`message` は診断情報として使い、文言に依存した分岐は行わない。`display()` はコード、対象 ID を `[...]` で囲んだもの、文言をこの順に全角空白でつなぐ。同じ原因で複数の要素が不成立でも、表示だけで対象を区別できる (5.2)。
- 診断があっても独立な要素は配置されている。ただし、配置に必須の情報が欠けたまま SVG を出力しない (ADR-0016 決定8)。通常は診断が1件でもあればビルドを止める。

### 4.2 保証範囲

`LayoutResult` に含まれる要素について、利用者が期待してよいこと。

| 項目 | 保証 |
|---|---|
| 入力の位置・寸法を勝手に変えない | あり。グリッド座標は間隔 20 で換算し、絶対位置は丸めない |
| 同じ入力 (リストの順序が違っても) から同じ結果 | あり。配置は ID と親子関係だけから決まる |
| 親を動かすと配下だけが追従する | あり。親の左上を原点とする子と、その親を基準にする点だけが動く |
| 親は記述順に依らず先に配置される | あり |
| 接続点が外接矩形 (コンテナは外周矩形) の指定辺上にある | あり |
| 辺の両端に図形とコンテナのどちらでも指定できる | あり。配置済みなら同じ規則で接続点と外向きを返す (ADR-0020 決定1)。接続してよいかどうかの業務上の検査は保証なし (ADR-0016 決定8) |
| 未指定の方向で、参照点が図形の外にあるとき、選んだ辺の接続点から参照点への線分が外向き成分を持つ | あり |
| すべての辺の両端に接続点と外向きがある | あり。未設定のまま routing に渡る辺はない |
| 両端が同じ点にならない | 自己ループで両端に同じ辺を明示した場合を除く |
| 指定点列の順序を保つ | あり。VIA の必須点、FIXED の折れ点の順序は変わらない |
| ラベルがあっても図形本体の矩形と接続点が変わらない | あり。ラベルのない同じ図形と一致する |
| ラベルの行の文字列を連結すると元の段落に戻る | あり。文字を削除しない。サロゲートペアを分断しない |
| ラベルの各行の位置と実描画領域が同じ入力から同じになる | 同じ JDK・同じフォントの範囲であり (別 JDK・別 OS は未確認)。出現ごとに独立 |
| ラベルが配置領域に収まる | 保証なし。超えても全文を行として返し、診断は出さない (ADR-0017 決定3) |
| ラベルが図形に収まる、接続点やアイコンと重ならない | 保証なし。validation と application の判断に委ねる |
| 親領域からのはみ出し、図形同士の重なり、配線に必要な通行領域 | 保証なし。validation と routing の判定に委ねる |
| 経路の形 | 保証なし。layout は経路を決めない |

## 5. エラー仕様

配置の失敗は `LayoutDiagnostic` として返す。1つの要素につき最大1件で、失敗した要素は結果に含まれない。優先順は 入力時の例外 (3.5) → 診断。呼び出し側は `code` で分岐する。

### 5.1 診断のコード

| コード | 対象 | 発生条件 |
|---|---|---|
| `DUPLICATE_ID` | 図形、辺 | 同じ ID が2回以上ある。該当する要素はすべて配置しない (先勝ちにしない) |
| `UNKNOWN_PARENT` | コンテナ、図形 | 親が配置されていない (不明、重複、不成立、親参照の循環)。循環の外側で循環している親を持つ要素もこれになる |
| `PARENT_CYCLE` | コンテナ | そのコンテナ自身が親参照の循環に参加している (自己参照を含む)。循環している親を持つだけで自分は参加していない要素は `UNKNOWN_PARENT` |
| `INVALID_POSITION` | コンテナ、図形 | 親のある要素を絶対位置で配置した |
| `INVALID_SIZE` | コンテナ、図形 | 図形・コンテナの寸法が 0 以下。または図形のラベルのフォントサイズ・行高倍率・配置領域の幅・高さが 0 以下 (文言でどの値かを識別) |
| `UNREPRESENTABLE_COORDINATE` | コンテナ、図形、辺 | 計算した座標 (右端・下端、点列、ラベルの配置領域や行の位置) が有限でない |
| `UNKNOWN_SHAPE` | 辺 | 接続元 (先に調べる) または接続先の図形・コンテナが配置されていない (不明、重複、不成立のいずれも含む) |
| `UNKNOWN_FRAME` | 辺 | 点列の基準コンテナが配置されていない |
| `FONT_UNAVAILABLE` | 図形 | ラベルを持つ図形の計測に使う同梱フォントをクラスパスから読み込めない (欠落、破損、読み取り失敗)。ラベルを持つ図形だけが対象。別のフォントで代替しない |

### 5.2 優先順と文言

- コンテナは 親の状態 (`UNKNOWN_PARENT` / `PARENT_CYCLE`) → `INVALID_POSITION` → `INVALID_SIZE` → `UNREPRESENTABLE_COORDINATE`。
- 図形は `UNKNOWN_PARENT` → `INVALID_POSITION` → `INVALID_SIZE` (本体の寸法、次にラベルのフォントサイズ → 行高倍率 → 配置領域) → `UNREPRESENTABLE_COORDINATE` (本体の中心、次にラベルの配置領域、次にラベルの行の位置) と `FONT_UNAVAILABLE` (配置領域の座標が有限で、ラベルの計測にフォントが必要なとき)。1 図形 1 診断。
- 辺は `DUPLICATE_ID` → `UNKNOWN_SHAPE` (接続元、次に接続先) → 点列を先頭から順に (`UNKNOWN_FRAME` / `UNREPRESENTABLE_COORDINATE`)。接続元・接続先は図形とコンテナを区別せず、配置結果に ID がなければ `UNKNOWN_SHAPE` になる。図形とコンテナの同名 ID は両方 `DUPLICATE_ID` で配置結果に残らないため、辺は先勝ちに接続せず `UNKNOWN_SHAPE` になる。
- ラベルが配置領域を超えることは診断にならない (ADR-0017 決定3)。
- 文言は原因と、原因に関わる参照先 (親、接続元・接続先、点列の基準) の ID を含む。対象自身の ID は文言に含めず、`display()` が別に出す。表示の例: `UNKNOWN_PARENT　[a]　親 `missing` が配置されていないため配置しない`、`PARENT_CYCLE　[a]　親 `b` への参照が循環しているため配置しない`、`DUPLICATE_ID　[x]　ID が重複しているため、該当する要素を配置しない`、`UNKNOWN_SHAPE　[e]　接続先 `pool` が配置されていないため配線指定を解決しない`、`FONT_UNAVAILABLE　[a]　ラベルを計測するフォントを読み込めないため配置しない (資源 /fonts/ipag.ttf がクラスパスに見つからない)`。文言の例は `LayoutDiagnosticsTest` の「診断の表示はコードと対象IDと文言を全角空白でつなぐ」と `LabelLayoutTest`。

## 6. 実行特性と制約

### 6.1 実行環境

Java 21 の標準 API (`java.desktop` の Java2D) だけを使い、外部ライブラリ、外部プロセス、ファイルシステムを使わない。文字計測には JAR に同梱した IPAゴシック (`fonts/ipag.ttf`、原本 `fonts/opentype/ipafont-gothic/ipag.ttf`、無改変。ライセンス文書 `fonts/LICENSE.ipafont` を同梱) をクラスパスから読んで使う。OS のインストール済みフォント、画面の DPI、作業ディレクトリには依存しない (`java.awt.headless` でも動く)。フォントの読み込みはラベルを持つ図形を最初に配置するときに 1 回だけ行い、以後は JVM 内で使い回す。ラベルのない入力では読み込まない。

### 6.2 スレッド安全性

| 項目 | 仕様 |
|---|---|
| 呼び出し方式 | 同期・ブロッキング。外部通信はない |
| 処理単位 | 図単位 (`LayoutInput` 1 件) |
| スレッド安全性 | あり。`LayoutEngine` は状態を持たず、複数スレッドから同じインスタンスを呼べる。同梱フォントの読み込みはクラスの初期化で 1 回だけ行われ、`java.awt.Font` は不変 |
| 入力と結果の型 | すべて不変 |
| 外部資源 | JAR 内のフォントとライセンス文書だけ (クラスパスから読む)。ファイルシステムへの書き込み、ネットワーク、外部プロセスはない |

### 6.3 既知の制約

- コンテナの配置は親が決まったものから順に緩和するため、親子が長く連なる入力ではコンテナ数の2乗に比例する時間がかかり得る。
- ラベルの折り返しは Unicode コードポイント単位で、基底文字と結合文字の間でも改行し得る。禁則処理、英単語の境界、グラフェム単位の分割はしない (ADR-0017 決定3)。配置領域の幅・高さの auto、複数ラベル、オフセット、回転、辺ラベルの配置は未実装 (追加要件)。
- フォントが持たない文字は欠落グリフとして計測・描画する (フォールバックフォントは使わない)。フォントサイズがおよそ 1e5 px を超えると Java2D の計測値が 0 に飽和する (例外にはならない)。
- 計測値の再現性は同じ JDK・同じフォントファイルの範囲で確認している (別 JVM で一致)。別 JDK・別 OS、SVG 描画との一致は未確認 ([図形ラベルの計測と配置](labels.md#備考))。
- ラベルの実描画領域 (`PlacedLabel.ink()`) を配線の障害物にするか、余白をどう付けるかは application が決める。layout は余白を加えない。
- FIXED の明示方向と折れ点の矛盾は layout では検査しない。validation の FIXED の配線前検査に渡るまで報告されない。

## 7. 関連資料

- [索引](../README.md)、[概要](../overview.md) (依存方向、処理の段階)、[座標と経路の値](../geometry.md) (`Point`、`Rect`、`Side`)。
- [図形ラベルの計測と配置](labels.md) (ラベルの契約、処理順、整列の計算、守る条件、フォントの読み込み)、[配置 (layout) 開発者向け](developer-guide.md) (内部の責務の一覧、処理フロー、変更対象と確認する試験)。
- [配線 (routing) の概要](../routing/overview.md) (layout の出力を受け取る側の位置付け)、[配線の入出力と公開契約](../routing/contract.md) (`Node`、`Obstacle`、`Endpoint` の契約、余白を加える場所)、[FIXED の配線前検査](../validation/fixed.md) (明示方向と固定経路の矛盾の検査)。
- `docs/plans/13-layout-design.md` (設計)、`docs/plans/13-layout-design-review.md` (レビューと合意)、`docs/plans/13e-layout-implementation.md` (実装前に決めた点と根拠、試験、結果)、`docs/plans/13e-2-label-layout.md` (ラベルの計画と結果)、`docs/plans/13f-layout-implementation-review.md` (実装レビューと修正の結果)。
- ADR-0015 (配置を原本に記録し固定20単位のグリッドで位置を再現する)、ADR-0016 決定8・9・10 (意味検査なし、layout の入出力、障害物の選別)、ADR-0017 (ラベルの定義と配置パターン、領域超過、フォントの配布、処理境界)、ADR-0002 決定6・9 (接続方向の指定と FIXED の向き)、ADR-0011 決定1 (ID の名前空間)、ADR-0020 決定1 (図形とコンテナの両方に接続できる。型ごとの接続可否属性や業務上の接続制約は設けない)。
