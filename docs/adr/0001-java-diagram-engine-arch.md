1. engine全体の設計思想
今回採用するのは、責務別にパッケージを分割したモジュラーモノリスです。

Maven上は単一モジュールとし、Javaパッケージによって機能の境界を設けます。

```
flowchart TD
    CLI["cli"]
    APP["application"]

    subgraph DOMAIN["業務定義"]
        REG["registry"]
        PROC["process"]
        DIA["diagram"]
    end

    subgraph CALC["配置・計算"]
        LAY["layout"]
        ROUTE["routing"]
        GEO["geometry"]
    end

    subgraph DRAW["描画"]
        SCENE["scene"]
        RENDER["render"]
    end

    VALID["validation"]

    CLI --> APP
    APP --> DOMAIN
    APP --> CALC
    APP --> DRAW
    APP --> VALID

    LAY --> GEO
    ROUTE --> GEO
    VALID --> GEO

    style APP fill:#1168bd,color:#fff
    style REG fill:#00897b,color:#fff
    style PROC fill:#00897b,color:#fff
    style DIA fill:#00897b,color:#fff
    style SCENE fill:#c97713,color:#fff
```




大きく以下の5つに分類できます。
分類	パッケージ	責務
操作	cli、application	利用者からの要求を処理
業務定義	registry、process、diagram	業務プロセスと図の定義を管理
配置・計算	layout、routing、geometry	座標・サイズ・経路を計算
描画	scene、render	描画情報の構築とファイル出力
検証	validation	業務上・視覚上の問題を検出
2. 各ディレクトリの役割
2.1 cli
ユーザーやAIエージェントとのインターフェースを担当する。

採用候補：Picocli
cli/
├── PdkCommand.java
├── BuildCommand.java
├── CheckCommand.java
├── LayoutCommand.java
├── InspectCommand.java
└── RegistryCommand.java

責務
- コマンドライン引数の解析
- オプションの解析
- ヘルプ表示
- 標準出力・標準エラー出力
- JSON形式の結果出力
- プロセス終了コードの決定
例えば以下のコマンドを処理します。
pdk build UC-01008
pdk check --format json
pdk registry usage TSK-001017

実装上のルール
- 業務ロジックを実装しない。
- レイアウト処理を直接実行しない。
- applicationに処理を委譲する。
将来的にWeb APIやMCPサーバを追加しても、application以下を再利用できるようにします。
2.2 application
アプリケーション全体の処理の流れを管理する。

Javaの一般的な業務アプリケーションにおけるApplication ServiceやUseCaseに相当します。
application/
├── BuildDiagram.java
├── ValidateDiagram.java
├── InspectDiagram.java
├── FindComponentUsage.java
├── BuildResult.java
└── io/
    ├── ProcessLoader.java
    ├── DiagramLoader.java
    └── RegistryLoader.java

責務
- ファイル読み込みの制御
- 各処理の実行順序
- 台帳とプロセスの参照解決の調整
- 検証結果に基づく処理継続・停止の判断
- 出力ファイルの保存
- 処理結果の集約
実装イメージ
public BuildResult execute(BuildRequest request) {

    var registry = registryLoader.load(request);

    var process = processLoader.load(request);

    var diagram = diagramLoader.load(request);

    var errors = semanticValidator.validate(
        registry, process, diagram
    );

    if (errors.hasErrors()) {
        return BuildResult.failure(errors);
    }

    var placed = layoutEngine.layout(
        registry, process, diagram
    );

    var routes = edgeRouter.route(placed);

    var scene = sceneBuilder.build(placed, routes);

    var issues = geometryValidator.validate(scene);

    var svg = svgRenderer.render(scene);

    return BuildResult.success(svg, issues);
}

※ 責務を説明するための疑似コードです。

処理の順番はapplicationが把握するというのが重要です。

layoutがroutingを呼び、routingがrenderを呼ぶような連鎖は避けます。
2.3 registry
業務要素の台帳を管理する。

現在の component-list.md や component-list.json の管理機能に相当します。
registry/
├── ComponentRegistry.java
├── ComponentId.java
├── ComponentDefinition.java
├── ActorDefinition.java
├── TaskDefinition.java
├── DataObjectDefinition.java
└── UseCaseDefinition.java

管理対象
ID	要素
DOM	ドメイン
BUC	ビジネスユースケース
UC	ユースケース
POL	プール
ACT	アクター
TSK	タスク
DAO	データオブジェクト
DAV	データバリエーション
DAS	データストア
実装イメージ
public record TaskDefinition(
    ComponentId id,
    String name,
    ComponentId actorId
) {}

public interface ComponentRegistry {

    Optional<ComponentDefinition> find(
        ComponentId id
    );

    List<ComponentDefinition> findByParent(
        ComponentId parentId
    );
}

責務
- 業務要素の定義
- IDによる検索
- 名称の一元管理
- 親子関係の管理
管理しないもの
- ノードの描画座標
- 描画色
- フローチャート上の実行順序
- エッジの経由点
2.4 process
業務プロセスそのものの意味と関係性を管理する。

今回のプロジェクトにおける中心的なドメインモデルです。
process/
├── ProcessModel.java
├── ProcessId.java
├── NodeId.java
├── ProcessNode.java
├── TaskOccurrence.java
├── Event.java
├── Gateway.java
├── SequenceFlow.java
├── MessageFlow.java
├── NotificationFlow.java
└── DataAssociation.java

例えば以下の業務プロセスを管理します。

```
flowchart LR
    A(("開始")) --> B["申請"]
    B --> C{"承認判断"}
    C -->|承認| D["登録"]
    C -->|否認| E["差し戻し"]
    E --> B
    D --> F(("終了"))
```




実装イメージ
public record TaskOccurrence(
    NodeId id,
    ComponentId taskId,
    ComponentId actorId
) {}

public record SequenceFlow(
    String id,
    NodeId source,
    NodeId target,
    String condition
) {}

registryとの違い
ここは特に重要です。
registry	process
タスクの定義	タスクの登場箇所
担当者の定義	プロセス上の担当者
要素の名称	要素間の関係
業務要素の識別	業務フロー上の識別
例えば同じタスクが複数のプロセスに登場する場合です。

```
flowchart TD
    T["TSK-001017<br/>更新対象の選択"]

    subgraph P1["UC-01003"]
        A["タスク出現 A"]
    end

    subgraph P2["UC-01008"]
        B["タスク出現 B"]
        C["タスク出現 C"]
    end

    A -.->|参照| T
    B -.->|参照| T
    C -.->|参照| T

    style T fill:#1168bd,color:#fff
```




registryには1件だけ登録し、processから必要な回数参照します。
2.5 diagram
業務プロセスをどのような図として表現するかを管理する。
diagram/
├── DiagramSpec.java
├── DiagramId.java
├── PoolSpec.java
├── LaneSpec.java
├── NodeSpec.java
├── EdgeSpec.java
├── LabelSpec.java
├── StyleSpec.java
└── LayoutOptions.java

管理対象
- 表示するプロセス
- 表示する要素
- Pool・Laneの並び順
- ノードの指定座標
- ノードの指定サイズ
- 接続位置
- エッジの指定経由点
- 色・フォント・余白
- レイアウト方式
例えば以下のYAMLをJavaオブジェクトとして保持します。
id: UC-01008-detail
process: UC-01008

layout:
  nodes: manual
  edges: libavoid

nodes:
  first:
    x: 200
    y: 100
    width: 240
    height: 100

edges:
  FLOW-001:
    sourcePort: right
    targetPort: left

processとdiagramの分離

```
flowchart TD
    P["Process Model<br/>UC-01008"]

    P --> D1["Diagram Model<br/>業務概要図"]
    P --> D2["Diagram Model<br/>業務詳細図"]
    P --> D3["Diagram Model<br/>システム連携図"]

    style P fill:#1168bd,color:#fff
```




同一の業務プロセスから複数の表示形式を作成できるようにします。
2.6 layout
ノード・コンテナ・ラベルの描画位置とサイズを計算する。

採用候補：Java2D、ELK Layered
layout/
├── LayoutEngine.java
├── LayoutRequest.java
├── PlacedDiagram.java
├── PlacedNode.java
├── PlacedLabel.java
├── TextMeasurer.java
├── NodeSizeCalculator.java
├── PoolLayout.java
├── LaneLayout.java
├── manual/
│   └── ManualLayoutEngine.java
├── elk/
│   └── ElkLayoutEngine.java
└── text/
    └── Java2DTextMeasurer.java

責務
- フォントの読み込み
- 文字幅・文字高さの計測
- 改行位置の決定
- ノードに必要なサイズの計算
- Pool・Laneのサイズ計算
- 相対座標から絶対座標への変換
- ノードの自動配置
- ラベル位置の決定
- エッジ接続点の座標確定
diagramとの違い
diagram	layout
利用者が指定した座標	計算後の確定座標
希望する横幅	実際に使用する横幅
ラベルの配置指定	ラベルの描画座標
フォントサイズ指定	計測した文字領域
配置方式の選択	配置処理の実行
例えば以下の指定があったとします。
width: 200
height: auto
label: 更新対象の記憶原本を選択する

layoutは文字を計測して、改行位置と必要な高さを決定します。
2.7 routing
エッジの経路を計算する。

採用候補：ELK Libavoid
routing/
├── EdgeRouter.java
├── RouteRequest.java
├── RouteResult.java
├── RoutingObstacle.java
├── ConnectionPort.java
├── manual/
│   └── ManualEdgeRouter.java
└── libavoid/
    ├── LibavoidEdgeRouter.java
    └── ElkGraphMapper.java

責務
- 接続元・接続先の座標取得
- 障害物情報の変換
- 経路探索
- 手動経由点の適用
- 直交配線
- 経路探索失敗時の情報返却

```
flowchart TD
    A["確定済みノード座標"]
    B["ラベルの描画領域"]
    C["接続点"]
    D["手動経由点"]

    A --> R["EdgeRouter"]
    B --> R
    C --> R
    D --> R

    R --> E["折れ線座標"]
    R --> F["経路探索エラー"]

    style R fill:#1168bd,color:#fff
```



インターフェース例
public interface EdgeRouter {

    RouteResult route(RouteRequest request);
}

public record RoutedEdge(
    String edgeId,
    List<Point> points
) {}

重要なルール
- routingは確定済みのノードを移動しない。
- 手動指定した経路を勝手に上書きしない。
- ELKやlibavoid固有の型を外部に公開しない。
- 経路探索に失敗した場合は対象のエッジIDと原因を返す。
将来的にlibavoidを別のライブラリへ移行する場合、このパッケージ内で変更を完結させやすくします。
2.8 geometry
座標、矩形、線分など、純粋な幾何計算を担当する。

採用候補：JTS
geometry/
├── Point.java
├── Size.java
├── Rect.java
├── Segment.java
├── Polyline.java
├── Insets.java
├── CoordinateTransform.java
├── Intersections.java
└── SpatialIndex.java

実装イメージ
public record Point(
    double x,
    double y
) {}

public record Rect(
    double x,
    double y,
    double width,
    double height
) {

    public double right() {
        return x + width;
    }

    public double bottom() {
        return y + height;
    }
}

提供する機能
- 2点間の距離
- 矩形同士の重複
- 線分と矩形の交差
- 線分同士の交差
- 図形の包含
- 座標変換
- マージン領域の計算
- 空間インデックス
既存の svgcheck.py の以下の関数に相当します。
Python	Java側の担当
boxes_overlap()	geometry
contains()	geometry
seg_box()	geometry
seg_intersect()	geometry
seg_overlap_len()	geometry
geometryは業務プロセスやBPMNについて知る必要がありません。
2.9 scene
描画に必要な情報がすべて確定した状態を表現する。
scene/
├── Scene.java
├── SceneBuilder.java
├── SceneElement.java
├── GroupElement.java
├── RectangleElement.java
├── CircleElement.java
├── PolygonElement.java
├── TextElement.java
├── ImageElement.java
├── PathElement.java
└── PaintStyle.java

例えば、BPMNのユーザータスクを描画するとします。

```
flowchart TD
    TASK["User Task<br/>業務要素"]

    TASK --> BUILDER["SceneBuilder"]

    BUILDER --> GROUP["Group"]
    GROUP --> RECT["Rectangle<br/>外枠"]
    GROUP --> ICON["Image<br/>ユーザーアイコン"]
    GROUP --> ID["Text<br/>タスクID"]
    GROUP --> DESC["Text<br/>説明文"]

    style TASK fill:#1168bd,color:#fff
    style GROUP fill:#00897b,color:#fff
```




実装イメージ
public sealed interface SceneElement
    permits RectangleElement,
            CircleElement,
            TextElement,
            PathElement {
}

public record TextElement(
    String ownerId,
    Point baseline,
    String text,
    String fontFamily,
    double fontSize,
    String color
) implements SceneElement {}

重要な役割
BPMN固有の要素を、描画に必要な基本図形へ変換します。
BPMN要素	Scene上の表現
Task	角丸矩形＋文字＋アイコン
Gateway	菱形＋アイコン＋文字
Start Event	円＋アイコン＋文字
Intermediate Event	二重円＋アイコン＋文字
Pool	矩形＋見出し＋境界線
Sequence Flow	折れ線＋矢印
Notification Flow	独自線種＋矢印
各図形には元の業務要素を特定できるIDを保持します。
2.10 render
Sceneを実際のファイル形式に変換する。
render/
├── Renderer.java
├── RenderOptions.java
├── svg/
│   ├── SvgRenderer.java
│   ├── SvgPathWriter.java
│   └── SvgStyleWriter.java
├── png/
│   └── PngRenderer.java
└── pdf/
    └── PdfRenderer.java

インターフェース例
public interface Renderer {

    void render(
        Scene scene,
        OutputStream output
    ) throws IOException;
}

```
flowchart TD
    S["Scene"]

    S --> SVG["SvgRenderer"]
    S --> PNG["PngRenderer"]
    S --> PDF["PdfRenderer"]

    SVG --> A["SVG"]
    PNG --> B["PNG"]
    PDF --> C["PDF"]
```

初期段階ではSVG出力だけで十分です。

PNGとPDFは、SVGを経由して生成する方式も選択できます。
実装上のルール
- ノードの再配置を行わない。
- テキストの自動改行をやり直さない。
- エッジの経路探索を行わない。
- 業務プロセスの解釈を行わない。
renderで座標を再調整すると、Sceneで検証した結果と実際の描画結果が一致しなくなるためです。
2.11 validation
業務プロセスの整合性や描画上の問題を検出する。
validation/
├── Diagnostic.java
├── ValidationResult.java
├── Severity.java
├── semantic/
│   ├── ReferenceValidator.java
│   ├── FlowValidator.java
│   └── ReachabilityValidator.java
└── geometry/
    ├── NodeOverlapValidator.java
    ├── EdgeCollisionValidator.java
    ├── LabelCollisionValidator.java
    └── ContainerValidator.java

業務上の検証
- 台帳に存在しないIDの参照
- 重複したID
- 接続先の存在確認
- 到達不能なノード
- フロー種別の不整合
- Notification Flowの接続規約違反
描画上の検証
- ノード同士の重複
- Pool・Laneからのはみ出し
- エッジとノードの交差
- エッジとラベルの交差
- エッジ同士の重複
- テキストのはみ出し
検証結果の例
{
  "code": "E-T",
  "severity": "ERROR",
  "diagramId": "BUC-01002",
  "edgeId": "FLOW-001",
  "targetId": "GTW-001002",
  "message": "エッジがラベルと交差しています"
}

既存の svgcheck.py の検査コードも可能な範囲で流用します。
3. 特に混同しやすいパッケージの違い
開発担当には、ここを特に理解してもらいたいです。
geometryとvalidation
geometry	validation
線と矩形が交差しているか	その交差は許容されるか
2つの矩形が重なっているか	その重なりは問題か
点が矩形内に存在するか	タスクが所属Lane内に収まっているか
線分同士の重複距離	重複をエラーとするか
例えばエッジは接続先ノードの境界に接触します。

数学的には交差していても、接続先への正常な接触なら問題ありません。

この判断を行う場所がvalidationです。
diagramとlayoutとscene
項目	diagram	layout	scene
役割	利用者の指定	配置計算	描画情報
横幅	200px	200px	200px
高さ	auto	120pxと計算	120px
ラベル位置	bottom	絶対座標を計算	文字の描画座標
Gateway	排他Gatewayの表示指定	必要領域を計算	菱形・アイコン・文字
利用者による編集	可能	原則不要	原則不要
layoutとrouting
layout	routing
ノードをどこに置くか	ノードをどう結ぶか
文字をどこに置くか	文字をどう回避するか
接続点をどこに設けるか	接続点間をどう配線するか
4. ビルド時の処理フロー
`
```
flowchart TD
    A["cli<br/>コマンド受付"]
    B["application<br/>処理開始"]
    C["registry<br/>台帳読み込み"]
    D["process<br/>業務定義読み込み"]
    E["diagram<br/>表示定義読み込み"]
    F["validation<br/>業務整合性検証"]
    G["layout<br/>文字計測・配置"]
    H["routing<br/>経路探索"]
    I["scene<br/>描画情報構築"]
    J["validation<br/>幾何検証"]
    K["render<br/>SVG生成"]
    L["成果物・検証結果"]

    A --> B
    B --> C
    B --> D
    B --> E
    C --> F
    D --> F
    E --> F
    F --> G
    G --> H
    H --> I
    I --> J
    J --> K
    K --> L

    GEO["geometry<br/>共通幾何計算"]
    GEO -.-> G
    GEO -.-> H
    GEO -.-> J

    style B fill:#1168bd,color:#fff
    style GEO fill:#00897b,color:#fff
    style F fill:#c97713,color:#fff
    style J fill:#c97713,color:#fff
```


これは処理の実行順序を示したものです。Javaのパッケージ間の依存関係とは区別してください。
5. 禁止したい依存関係
開発担当エージェントには以下のルールを守ってもらいます。
依存元	依存先	禁止する理由
registry	render	台帳が描画技術に依存する
process	layout	業務定義が配置方式に依存する
process	ELK	業務モデルが外部OSSに依存する
geometry	validation	幾何計算に業務規約が混入する
geometry	routing	循環依存になる
scene	render	描画モデルが出力形式に依存する
render	application	処理制御が循環する
layout	routing	配置と経路探索の責務が混在する
routing	layoutの実装	配線処理が特定の配置エンジンに依存する
将来的にはArchUnitなどで機械的に検証することも検討できます。
6. src/main/resourcesの役割
resources/
├── themes/
│   └── default.yaml
├── icons/
│   └── ...
├── schemas/
│   └── ...
└── messages/
    ├── messages.properties
    └── messages_ja.properties

アプリケーションに同梱して配布するリソースを配置します。

利用者が編集する業務定義ファイルや台帳はここに置きません。

また、既存の fonts/ や lib/icons/ を利用する場合も、同じ資産を複数箇所で手動管理することは避けます。
7. src/testの役割
src/test/
├── java/
│   └── .../pdk/
│       ├── geometry/
│       ├── routing/
│       ├── layout/
│       ├── process/
│       ├── render/
│       └── validation/
│
└── resources/
    ├── fixtures/
    ├── golden/
    └── invalid/

ディレクトリ	責務
test/java/	単体・結合テスト
fixtures/	テスト入力データ
golden/	期待する描画結果・座標・モデル
invalid/	異常系テスト用データ
テストについては、SVG画像の比較だけに依存しない構成にします。

例えば、libavoidのテストでは迂回経路が上を通るか下を通るかよりも、以下を検証します。
- 指定座標を維持している
- 始点・終点が正しい
- 障害物の内部を通過していない
- 全区間が水平または垂直である
これによって、有効な別経路が生成された場合の不要なテスト失敗を減らせます。
8. 最初に開発するディレクトリ
ここまで11パッケージを説明しましたが、最初からすべて作成する必要はありません。

今回の技術選定の優先順位では、技術的実現性・開発コストが最優先です。

したがって、最初のPoCでは以下だけで十分です。
engine/
├── pom.xml
├── README.md
└── src/
    ├── main/
    │   └── java/
    │       └── .../pdk/
    │           ├── geometry/
    │           │   ├── Point.java
    │           │   ├── Rect.java
    │           │   └── Polyline.java
    │           └── routing/
    │               ├── EdgeRouter.java
    │               ├── RouteRequest.java
    │               ├── RouteResult.java
    │               └── libavoid/
    │                   └── LibavoidEdgeRouter.java
    └── test/
        └── java/
            └── .../pdk/
                ├── geometry/
                └── routing/

開発順序
フェーズ	開発対象	目的
1	geometry、routing	libavoidの実現性検証
2	layout	日本語の文字計測・配置
3	scene、render	描画結果の可視化
4	validation	衝突検知の自動化
5	diagram	表示指定のモデル化
6	registry、process	業務モデルの実装
7	application、cli	全体の統合
今回のディレクトリ構成は、完成時の責務の分割方針です。開発順序や、最初に作成すべきクラス一覧を規定するものではありません。

この点は開発担当エージェントにも伝わるよう、作成した資料に明記しています。

また、AGENTS.md は以前決めた通りプロジェクト概要だけに留め、今回の技術的な知識は engine/README.md に集約する方針としています。