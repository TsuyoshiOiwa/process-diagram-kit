# application の概要
対象　`io.github.tsuyoshioiwa.pdk.application` を呼び出す人向けの仕様。呼び出し側は cli と Java API の利用者である。パッケージ内部の構成 (どの型がどの責務を担うか、処理の順序、変更時に守る条件) は開発者向けの文書 [application 開発者向け](developer-guide.md) に置く (現在は共通診断型と変換・整列、辺ごとの障害物判定と配線グループの組立、FIXED 検査のゲート、配線グループの実行と失敗の集約の分だけ。ビルド処理は実装時に加える)。各工程の詳細は `layout`、`routing`、`validation` の設計書 ([エンジン設計の索引](../README.md)) を読む。
[エンジン設計の索引](../README.md) へ戻る。

本書は設計を先に記したものである。設計で決まっていることは ADR の決定番号で示し、今の実装で動くことは「1.4 対応状況」で区別する。共通診断型と変換・整列、辺ごとの障害物判定と配線グループの組立、FIXED 検査のゲート、配線グループの実行と失敗の集約は実装済みで、その契約は Javadoc を正本にする。

## 1. 責務と境界

### 1.1 提供する機能

- 図の原本から SVG までの工程を順に呼び、工程間の入出力を変換する (ADR-0022 決定1・2)。diagram が返す解決済みの図のモデルを Scene 生成まで保持し、各工程の入力に出現 ID・辺 ID で対応付けて変換する。描画専用属性は解決済みモデルに残し、配置結果に複製しない。
- 辺ごとに障害物を判定する。解決済みモデルの z と layout の配置結果を対応付け、辺ごとに `shape.z > flow.z` の図形・コンテナの出現 ID 集合を求める (ADR-0018 決定1・2、ADR-0020 決定1)。接続元・接続先にも例外なく適用する。ラベル (見出しを含む) は障害物にしない (ADR-0019 決定1)。
- AUTO・VIA を障害物集合の一致でグループ化し、グループごとに routing を呼ぶ (ADR-0021 決定1)。FIXED は探索にも障害物にも含めず、validation で検査する (ADR-0020 決定2、ADR-0022 決定2)。
- 各工程の診断を共通の型に変換し、エラーと警告を 1 つのリストで返す (ADR-0023 決定1)。ERROR があれば次工程へ進まず、WARNING だけなら続行する。途中で停止してもそれまでの診断は保持する (ADR-0022 決定4)。
- 確定した経路 (AUTO・VIA・FIXED) に辺ラベルを配置させ、Scene に渡す情報を揃える (ADR-0019 決定1、ADR-0022 決定3)。

### 1.2 パッケージの位置付け

```mermaid
flowchart TD
    R["registry<br/>型と具象要素"] --> D["diagram<br/>参照と属性の解決"]
    D -->|"解決済みモデル"| A["application<br/>工程間の変換、続行・停止、診断の統合"]
    A -->|"LayoutInput"| L["layout<br/>配置・接続点・図形ラベル"]
    L -->|"LayoutResult"| A
    A -->|"障害物集合、FixedRouteValidator.Request"| V["validation<br/>FIXED の配線前検査"]
    V -->|"Diagnostic"| A
    A -->|"RoutingRequest (グループごと)"| RT["routing<br/>AUTO・VIA"]
    RT -->|"RoutingResult"| A
    A -->|"辺 ID、確定経路、文字条件、配置パターン"| L2["layout<br/>辺ラベル配置"]
    L2 -->|"辺ラベル配置結果"| A
    A -->|"Scene の入力"| S["scene"]
    S --> G["validation<br/>Scene 幾何検査"]
    G --> RN["render"]
    RN -->|"SVG"| A
    C["cli"] --> A
    A -->|"BuildDiagnostic のリスト"| C

    style A fill:#1168bd,color:#fff
```

呼び出し側 (cli、Java API の利用者) が実装することは、解決済みモデル (現行のパッケージ構成では diagram が返すもの) を渡し、返った診断と Scene 直前の結果を受け取ることである。diagram と scene は現行実装にないため、初回の実装では入力を解決済み相当の試験データで組み、出力を Scene 直前で止める (4.1)。

diagram から layout・routing・scene への依存は作らない (ADR-0022 決定1)。application が解決済みモデルと各工程の結果を出現 ID・辺 ID で対応付ける。registry・diagram は validation に依存しない (ADR-0016 決定8)。

### 1.3 担当しないこと

| やらないこと | 担当 |
|---|---|
| 原本 (`diagram.yaml` と台帳) の読込、参照と属性の上書りの解決 | diagram・registry (未実装)。application は解決済みモデルを受け取る |
| 業務上の意味検査 (接続可否、フロー種別、到達可能性) | 実装しない (ADR-0016 決定8) |
| 絶対座標、接続点と外向き、図形ラベルの行の位置、辺ラベルの行の位置 | layout ([配置 (layout) の概要](../layout/overview.md)) |
| 経路探索、返却経路の検証 | routing ([配線 (routing) の概要](../routing/overview.md)) |
| FIXED の成立条件と侵入の判定規則 | validation ([FIXED の配線前検査](../validation/fixed.md))。application は検査に渡す障害物集合を選び、結果を止めるか続けるかに使うだけ |
| 描画要素の組立、描画順、SVG の生成、ファイルへの保存形式 | scene・render。application は入力を揃え、生成物を受け取って出力先へ渡す |
| 診断の人向けの文面、JSON 形式、終了コード、`System.exit` | cli (ADR-0023 決定1)。application は Java API からも同じ処理を呼べるように終了コードに依存しない |
| 辺同士の交差・重複の抑制、FIXED 経路の回避 | 配線グループ内では routing の実装 (libavoid) に任せる。グループをまたぐ交差は抑制しない (ADR-0021 決定1)。FIXED は回避しない (ADR-0020 決定2) |
| z の型既定値、余白の型既定値の策定 | registry の型定義 (未決。7. 備考) |

### 1.4 対応状況

設計で決まっていることと、今の実装で動くことを区別する。現行の公開型は共通診断型 (`BuildDiagnostic`、`Severity`、`Phase`)、変換・整列 (`Diagnostics`)、配線計画 (`RoutingPlanner`、`RoutingPlanInput`、`RoutingPlan`)、FIXED 検査のゲート (`FixedGate`、`FixedGateInput`、`FixedGateResult`)、配線グループの実行 (`RoutingExecutor`、`RoutingExecutionInput`、`RoutingExecutionResult`) だけで、ビルドの入口はない。各工程のパッケージ (layout、routing、validation) の現行実装の有無は 2.3 の「現行」列に示す。

| 機能 | 現行実装 | 設計 (ADR の決定番号) |
|---|---|---|
| 解決済みモデルから `LayoutInput` を作る | なし | ADR-0022 決定2 の工程 3、ADR-0016 決定9 |
| 辺ごとの障害物判定と配線グループの組立 | あり。`RoutingPlanner.plan(RoutingPlanInput)` → `RoutingPlan` (辺 ID → 障害物の出現 ID 集合、AUTO・VIA の `RoutingGroup`、FIXED の `FixedGroup`)。配置結果と「出現 ID → z」「出現 ID → 余白」「辺 ID → z」を受け取る。ルーターの呼び出しも FIXED 検査の呼び出しもしない | ADR-0018 決定1・2、ADR-0020 決定1・3、ADR-0021 決定1、ADR-0023 決定2 |
| FIXED の検査への渡し方と停止 | あり。`FixedGate.check(FixedGateInput)` → `FixedGateResult` (FIXED_VALIDATION の診断、探索へ進めるか `proceeds()`、続行するときの FIXED の経路)。配線計画の FIXED のグループと辺の配置指定 (`EdgeSpec`。明示方向の有無) を辺 ID で対応付けて `FixedEnd` を組み、障害物集合ごとに `FixedRouteValidator` を呼ぶ。探索は呼ばない。結果を見て探索を呼ばない制御はビルド処理 (未実装) | ADR-0022 決定2 の工程 4、決定4、ADR-0020 決定3 |
| グループごとの routing の呼び出しと失敗の集約 | あり。`RoutingExecutor.execute(RoutingExecutionInput)` → `RoutingExecutionResult` (ROUTING の診断、AUTO・VIA の確定経路、`aborted()`)。配線計画の探索グループを順に `EdgeRouter` (入力で差し替える) に空でないものだけ 1 回ずつ渡し、グラフ全体の失敗 (`RoutingResult.Failed`) で即時中断、辺失敗だけなら最後まで実行する。ERROR が 1 件でもあれば経路を返さない。ルーターの応答が要求をカバーしなければ例外。ビルド処理からの呼び出し (ゲートを通ったあとに呼ぶこと) と、FIXED の経路との統合はなし | ADR-0021 決定2、ADR-0022 決定4、ADR-0023 決定3 |
| 共通診断型と表示順 | あり。`BuildDiagnostic`、`Severity`、`Phase`、`Diagnostics` (各工程の診断の変換、整列 `sorted`、`hasErrors`)。辺ラベル配置の診断の変換と、ビルド処理からの呼び出しはなし | ADR-0023 決定1・3・4 |
| 確定経路から辺ラベルを配置させる | なし | ADR-0019 決定1〜3、ADR-0022 決定2 の工程 6、決定3 |
| Scene へ渡す情報の集約 | なし | ADR-0022 決定2 の工程 7 |

## 2. 利用方法

### 2.1 最小の呼び出し例 (設計)

公開型・メソッドの名前は実装時に決まる。ここでは呼び出しの形と入出力の内容だけを示す (型名は説明のための仮称)。実装後は Javadoc を正本とする。

```java
// 入力は解決済み相当のモデル (3.1)。diagram が返すものと同じ情報を、参照と属性の上書りが済んだ状態で渡す
BuildResult result = application.build(resolvedInput);

for (BuildDiagnostic d : result.diagnostics()) {   // 表示順に整列済み (5.3)。severity は ERROR、WARNING のみ
    if (d.severity() == Severity.ERROR) { … }      // code と phase で分岐する。message には依存しない
}

if (result.hasErrors()) {
    // 配線失敗が 1 件でもあれば確定経路を公開しない (ADR-0021 決定2)。SVG も生成しない
} else {
    SceneInput scene = result.sceneInput();       // 配置結果、辺 ID ごとの確定経路、辺ラベル配置結果、元モデルとの対応
}
```

- 初回の境界。入力は解決済み相当、出力は Scene 直前である。原本の読込、参照解決、YAML、Scene の組立、Scene 幾何検査、SVG 出力、CLI は範囲外。
- 呼び出しは同期・ブロッキング。routing が外部プロセスを起動する (6. 実行特性)。
- 例外は呼び出し側の誤り (null など) だけ (3.3)。図の内容の不成立は例外ではなく診断で返る。

診断の変換と整列は実装済みである。ビルドの入口ができるまでは、呼び出し側が各工程の結果を `Diagnostics` で変換して集める。契約は Javadoc。

```java
List<BuildDiagnostic> collected = new ArrayList<>();
collected.addAll(Diagnostics.fromLayout(layoutResult.diagnostics()));             // LAYOUT (ERROR)
collected.addAll(Diagnostics.fromValidation(fixedResult.diagnostics()));         // FIXED_VALIDATION (ERROR と侵入の WARNING)
collected.addAll(Diagnostics.fromRoutingResult(routingResult, requestEdgeIds));  // ROUTING (辺の失敗、VIA の警告、グラフ全体の失敗)

List<BuildDiagnostic> shown = Diagnostics.sorted(collected);   // 表示順に整列 (5.3)。入力は変わらない
if (Diagnostics.hasErrors(shown)) { … }                        // 次工程へ進まない (5.2)
```

辺ごとの障害物判定と配線グループの組立も実装済みである。入力は配置結果と、解決済みモデルの属性のうち配線に要るもの (出現 ID → z、出現 ID → 余白、辺 ID → z)。ビルドの入口ができるまでは、呼び出し側がこれらを解決済み相当のデータから組み立てる。契約は Javadoc。

```java
// 配置結果に診断がなければ、辺ごとの障害物集合と配線要求のグループを組み立てる。探索はしない (プロセスを起動しない)
RoutingPlan plan = RoutingPlanner.plan(new RoutingPlanInput(layoutResult, shapeZ, shapeMargin, edgeZ));
plan.edgeObstacles();                                          // 辺 ID → 障害物の出現 ID 集合 (FIXED を含む全辺)
plan.groups();                                                 // 探索グループ (最小辺 ID の辞書順)。呼ぶのは下のグループ実行
```

FIXED 検査のゲートも実装済みである。入力は図 ID、配線計画、layout へ渡した辺の配置指定 (`LayoutInput.edges()`。明示方向の有無はここから辺 ID で引く)。

```java
FixedGateResult fixed = FixedGate.check(new FixedGateInput(diagramId, plan, layoutInput.edges()));
collected.addAll(fixed.diagnostics());                        // FIXED_VALIDATION (形式・明示方向は ERROR、侵入は WARNING)。整列は最後に 1 回
if (!fixed.proceeds()) {
    …                                                           // ERROR が 1 件でもあれば AUTO・VIA の探索 (外部プロセス) へ進まない (5.2)
}
Map<EdgeId, Polyline> fixedRoutes = fixed.routes();            // 続行できるときの FIXED の確定経路 (元の点列。辺 ID → 始点・折れ点・終点)。ERROR があれば空
```

配線グループの実行と失敗の集約も実装済みである。入力は配線計画とルーター (`EdgeRouter`。実プロセスを使う `LibavoidEdgeRouter` でも、試験用の偽の実装でもよい)。FIXED 検査のゲートを通ったあとに呼ぶ。

```java
// 空でない探索グループごとに 1 回だけ、plan.groups() の順に router.route が呼ばれる。グラフ全体の失敗なら即時中断
RoutingExecutionResult routing = RoutingExecutor.execute(new RoutingExecutionInput(plan, router));
collected.addAll(routing.diagnostics());                       // ROUTING (辺の失敗は ERROR、VIA の警告は WARNING、グラフ全体の失敗は ERROR 1 件)。整列は最後に 1 回
if (routing.aborted()) {
    …                                                           // グラフ全体の失敗で後続のグループを実行していない (TIMEOUT など)。ERROR なので次工程へも進まない
}
Map<EdgeId, Polyline> searched = routing.routes();             // ERROR が 1 件でもあれば空。WARNING だけなら AUTO・VIA の全経路 (辺 ID → 始点・折れ点・終点)
```

- 配置結果に診断があるときは `IllegalArgumentException` (呼び出し側は配置診断で止める)。z や余白が配置結果の出現・辺に欠けていても `IllegalArgumentException` で、0 や既定値では補わない。
- FIXED は `groups` のどの要求にも入らない (要求の `fixedRoutes` は空)。FIXED の有無だけで探索グループの数は変わらない。グループ実行の `routes` に FIXED は含まれず、FIXED の経路がなくても探索結果の不足とは扱わない (FIXED の分は `fixed.routes()`)。
- FIXED の辺に対応する `EdgeSpec` が配置指定になければ `IllegalArgumentException` (未指定として補わない)。FIXED がなければゲートは素通りする (診断なし、経路なし、`proceeds()` は `true`)。
- グループ実行は `RoutingResult.Completed` を全辺成功として扱わず、辺 ID で対応付ける。ルーターの返却順には依らないが、要求した辺の結果が欠けていたり要求にない辺 ID が含まれていたりすれば `IllegalArgumentException` (ルーターの実装の契約違反。図の内容の不成立ではない)。全体の期限、並列起動、リトライはしない (6)。

### 2.2 公開型の索引

| 目的 | 型・メソッド | この文書で扱うこと | 状況 |
|---|---|---|---|
| ビルドを実行する | 入口のメソッド (仮称 `build`) | 2.1、4.1 | 未実装 |
| 診断を見る | `BuildDiagnostic(severity, phase, code, targetIds, message)` | 5.1、5.3 | 実装済み |
| 重大度で分岐する | `Severity { ERROR, WARNING }` | 5.1、5.2 | 実装済み |
| 発生工程で分岐する | `Phase { REGISTRY, DIAGRAM, LAYOUT, FIXED_VALIDATION, ROUTING, EDGE_LABEL_LAYOUT, SCENE, GEOMETRY_VALIDATION, RENDER, OUTPUT }` | 5.2、5.3 | 実装済み |
| 各工程の診断を共通型へ変換する | `Diagnostics.fromLayout`、`fromValidation`、`fromRouteFailure`、`fromRouteWarning`、`fromRoutingFailure`、`fromRoutingResult` | 5.1 | 実装済み (図形配置、FIXED 検査、配線)。辺ラベル配置の診断は未実装 |
| 表示順に整列する、ERROR の有無を調べる | `Diagnostics.sorted`、`Diagnostics.DISPLAY_ORDER`、`Diagnostics.hasErrors` | 5.2、5.3 | 実装済み |
| 辺ごとの障害物を判定し、AUTO・VIA を配線要求のグループにまとめ、FIXED を検査用のデータに分ける | `RoutingPlanner.plan(RoutingPlanInput)` → `RoutingPlan` (`edgeObstacles`、`groups`、`fixedGroups`)。入力 `RoutingPlanInput` (配置結果、出現 ID → z、出現 ID → 余白、辺 ID → z)。結果の `RoutingPlan.RoutingGroup` (辺 ID 列、障害物 ID 集合、`RoutingRequest`)、`RoutingPlan.FixedGroup` (辺 ID 列、`PlacedEdge` の列、障害物 ID 集合、`Node` の列) | 3.2、4.2、5.3、6 | 実装済み |
| FIXED を検査し、ERROR があれば探索へ進まない | `FixedGate.check(FixedGateInput)` → `FixedGateResult` (`diagnostics`、`routes`、`proceeds()`)。入力 `FixedGateInput` (図 ID、`RoutingPlan`、`EdgeSpec` のリスト) | 2.1、3.3、4.2、5.2 | 実装済み |
| 配線計画の探索グループを順にルーターへ渡し、結果と失敗を集約する | `RoutingExecutor.execute(RoutingExecutionInput)` → `RoutingExecutionResult` (`diagnostics`、`routes`、`aborted`)。入力 `RoutingExecutionInput` (`RoutingPlan`、`EdgeRouter`。ルーターは呼び出し側が差し替える) | 2.1、3.3、4.1、4.2、5.2、5.3、6 | 実装済み |
| Scene に渡す情報を受け取る | 配置結果 (`LayoutResult`)、辺 ID ごとの確定経路 (`Polyline`)、辺ラベル配置結果、元モデルとの対応 | 4.1、4.2 | 未実装 (FIXED の確定経路は `FixedGateResult.routes()`、AUTO・VIA の確定経路は `RoutingExecutionResult.routes()` で受け取れる。両者を辺 ID で統合する処理と辺ラベル配置結果は未実装) |
| 各工程に入力を渡す | `LayoutInput`、`FixedRouteValidator.Request`、`RoutingRequest`、`EdgeRouter` | 2.3 | 既存。`RoutingRequest` と FIXED 検査の `nodes` は `RoutingPlan` が、`FixedRouteValidator.Request` (経路と `FixedEnd` を含む) は `FixedGate` が組み立てる。`EdgeRouter` の実装は呼び出し側が `RoutingExecutionInput` に渡す |
| 辺ラベル配置に入力を渡す | `EdgeLabelSpec` (辺 ID、確定経路の点列、文字条件、折返し幅、`EdgeLabelPattern`)、`EdgeLabelPlacer.place(EdgeLabelSpec)` → `EdgeLabelResult` (`PlacedEdgeLabel`、`EdgeLabelWarning`、不成立の `LayoutDiagnostic`) | 2.3 | 既存 ([辺ラベルの配置 (配線後)](../layout/edge-labels.md)) |

### 2.3 工程と入出力の対応 (ADR-0022 決定2)

application が工程間の変換を担う。矢印はデータの流れで、各パッケージが次の工程を直接起動するわけではない。

| 順序 | 担当 | 処理 | 入力 | 出力 | 現行 |
|---|---|---|---|---|---|
| 1 | registry | 型と具象要素を読み込む | 台帳 | 図形・辺の型 (形状、既定寸法、z、スタイル) と具象要素 | なし |
| 2 | diagram | 図の原本を読み、参照と属性を解決する | `diagram.yaml`、registry | 解決済みモデル (3.1 の情報) | なし |
| 3 | application → layout | `LayoutInput` を作り、図形・コンテナ・図形ラベル、接続点、指定点列の絶対座標を確定する | 解決済みモデル (出現 ID、親、座標指定、確定寸法、形状、図形ラベル条件、辺の両端と接続指定と点列) | `LayoutInput` → `LayoutResult` (`PlacedContainer`、`PlacedShape`、`PlacedEdge`、`LayoutDiagnostic`) | layout は実装済み |
| 4 | application → validation | 辺ごとに障害物を判定し、FIXED の指定経路を検査する | 解決済みモデルの z と明示方向、`LayoutResult` の接続点と絶対点列 | 辺 ID → 障害物の出現 ID 集合。`FixedRouteValidator.Request` (集合ごと) → `Result` (`Diagnostic`。ERROR と侵入の WARNING)。application はこれを `FixedGateResult` (FIXED_VALIDATION の `BuildDiagnostic`、探索へ進めるか、続行時の FIXED の経路) にまとめる | 実装済み。配線計画が障害物集合と FIXED のグループを組み、`FixedGate` が `EdgeSpec` から明示方向の有無を引いて `FixedEnd` と経路を組み立て、集合ごとに検査を呼び、診断を変換し、ERROR なら `proceeds()` が `false`。結果を見て探索を呼ばない制御はビルド処理 (未実装) |
| 5 | application → routing | AUTO・VIA を障害物集合でまとめ、グループごとに配線する | 障害物集合、`Node` (true の障害物と必要な false の接続対象)、`Endpoint`、VIA の絶対点列 | グループごとの `RoutingRequest` → `RoutingResult` (辺 ID と `Polyline`、警告、辺単位・グラフ全体の失敗)。application はこれを `RoutingExecutionResult` (ROUTING の `BuildDiagnostic`、AUTO・VIA の確定経路、`aborted`) にまとめる | 実装済み。配線計画が `RoutingRequest` を組み、`RoutingExecutor` が `groups()` の順に空でないグループだけを `EdgeRouter` (呼び出し側が差し替える) に 1 回ずつ呼び、グラフ全体の失敗で即時中断し、辺失敗と警告を集める。routing も実装済み。FIXED の経路 (`FixedGateResult.routes()`) との統合はビルド処理 (未実装) |
| 6 | application → layout | 配線結果と検査済み FIXED を辺 ID でまとめ、確定経路に辺ラベルを配置する | 辺 ID、`geometry` の点列で表した確定経路、解決済みの文字計測条件 (文字列、フォントサイズ、行高倍率、折り返し) と配置パターン。`EdgeLabelSpec` (折返し幅は明示されたときだけ。`EdgeLabelPattern` の選択・上下左右・間隔) | 辺ラベル配置結果 (各行の位置と実描画領域、配置診断)。`EdgeLabelResult` (`PlacedEdgeLabel`、警告 `EdgeLabelWarning`、不成立 `LayoutDiagnostic`) | layout は実装済み |
| 7 | application → scene | 解決済みモデル、配置結果、確定経路、辺ラベル配置結果から描画要素と描画順を確定する | 工程ごとの結果と元モデルとの対応 | Scene | なし |
| 8 | validation | Scene 上でラベルの重なりや配線との交差などを検査する | Scene | 幾何検査の診断 (WARNING) | なし |
| 9 | render | 検査済みの Scene から SVG を生成する | Scene | SVG | なし |
| 10 | application | 生成した SVG を出力先に保存する | SVG | 出力先のファイル | なし |

自動配線の対象 (AUTO・VIA) がなければ routing の呼び出しは不要である (ADR-0022 決定2)。FIXED のみの図では工程 5 を飛ばす。

## 3. 入力仕様

### 3.1 解決済みモデルが保持すべき情報

diagram が実装されるまでの間、入力は diagram が返すものと同じ情報を試験データとして組む。原本形式 (YAML) を模倣した公開モデルは増やさない。入口の契約は将来 diagram を接続できる形で記録する。

| 情報 | 単位 | 使う工程 | 備考 |
|---|---|---|---|
| 図 ID | 図 | 診断 (`FixedRouteValidator.Request`、結果の照合) | 空白でない |
| 出現 ID | コンテナ・図形 | 全工程 | 図形 (コンテナと図形を合わせた 1 つの名前空間) で一意 (3.2) |
| 辺 ID | 辺 | 全工程 | 辺どうしで一意。図形と辺は別々の名前空間 (ADR-0011 決定1) |
| 親参照 | 出現 | 工程 3 (`LayoutInput` の `parentId`)、座標の基準 | コンテナの ID |
| 確定寸法、形状 | 出現 | 工程 3 | 型で確定した値 (ADR-0015 決定3、ADR-0016 決定2)。内容 (ラベルの長さ) で変えない |
| 座標指定 | 出現、点 | 工程 3 | コンテナは左上、図形は中心。グリッド (間隔 20) または絶対 ([配置 (layout) の概要](../layout/overview.md)「3.1 位置と寸法」) |
| 接続指定 | 辺 | 工程 3、4、5 | 両端の出現 ID、配線方式 (AUTO / VIA / FIXED)、点列 (VIA の必須点、FIXED の全折れ点) と点ごとの基準コンテナ |
| 明示方向 | 辺の各端 | 工程 3、4、5 | 任意指定。未指定なら layout が決める。FIXED では明示の有無を検査に渡す (`FixedGate` は layout へ渡した `EdgeSpec` の `sourceSide` / `targetSide` が null かで判別する) |
| z | 出現 (コンテナ・図形) と辺 | 工程 4、5 | 障害物の判定 (`shape.z > flow.z`、ADR-0018 決定1) と描画順 (z の昇順、同値なら ID 順。ADR-0016 決定7)。取得できない z を 0 で補わない (配線計画では欠落を例外にする。3.3)。ラベルに z は持たせない (ADR-0019 決定1)。配線計画へは `RoutingPlanInput` の「出現 ID → z」「辺 ID → z」として渡し、配置結果には複製しない |
| 図形ラベルの条件 | 出現 | 工程 3 | 解決済みの `LabelSpec` (文字列、フォントサイズ、行高倍率、折り返しの有無、相対矩形と揃え。ADR-0017 決定1・2) |
| 辺ラベルの条件 | 辺 | 工程 6 | 解決済みの文字列、フォントサイズ、行高倍率、折り返し、配置パターンの選択 (ADR-0017 決定1、ADR-0019 決定2)。折返し幅は未決 (7. 備考) |
| 余白 (配線の最低保証距離) | 出現 | 工程 4、5 | `Node.margin`。配線計画へは `RoutingPlanInput` の「出現 ID → 余白」として出現ごとに渡す (欠落は例外にする。供給元と型の既定値は未決。7. 備考)。layout は加算しない (ADR-0017 決定5) |
| 描画専用属性 (色、線種、アイコン) | 出現、辺 | 工程 7 | 解決済みモデルに残し、配置結果に複製しない (ADR-0022 決定1) |

解決済みモデルは「参照と属性の上書りを解決した図のモデル」である (ADR-0022 決定1)。型 → 具象要素 → 出現 (辺は型 → 個別の辺) の上書りが済み、参照先が実在することは diagram が検査済みとする。参照不成立は application の範囲外 (ADR-0016 決定8)。

### 3.2 ID のルール

| 規則 | 内容 | 根拠 |
|---|---|---|
| 名前空間 | 図形 (コンテナと図形を合わせた 1 つ) と辺は別々。図形 `x` と辺 `x` は共存する | ADR-0011 決定1、[配置 (layout) の概要](../layout/overview.md)「3.4 ID のルール」 |
| 一意性 | 図形どうし、辺どうしで一意。重複は layout が `DUPLICATE_ID` として両方不成立にするため、配置結果に残った出現だけが application の対象になる | 同上。コンテナと図形の同名も同じ扱い |
| 比較 | `String.equals`。正規化・trimming はしない | ADR-0011 決定2 |
| 対応付け | 出現 ID と辺 ID で各工程の結果を対応付ける。routing の内部 ID (VIA の区間、仮想要素) は公開しない | ADR-0022 決定1、ADR-0023 決定1 |
| 辺 ID の順序 | グループ内は辺 ID の辞書順、グループ間は最小辺 ID の辞書順。入力の列挙順に依存しない。`Node` の並びも出現 ID の辞書順 | ADR-0023 決定2 |

### 3.3 入力時の例外

呼び出し側の誤りだけを例外で返す (null の入力、null のリスト要素など)。図の内容の不成立 (配置の失敗、FIXED の形式、配線の失敗、ラベルの空間不足) は例外ではなく `BuildDiagnostic` として返す。各工程の入力時の例外 (例: `RoutingRequest` の重複 ID) は application 内部で起こらないように組むもので、起こった場合は呼び出し側の誤り (前置条件の違反) として伝える。実装済みの `RoutingPlanner.plan` は、null に対して `NullPointerException`、配置結果に診断が残っている場合・配置結果の出現や辺の z や余白が入力の写像にない場合・余白が有限でないか負の場合・配置結果内で ID が重複している場合に `IllegalArgumentException` を返す (文言に対象の ID を含む。図の内容の不成立はここへ来る前に各工程の診断として返されているはずである)。`FixedGate.check` は、null に対して `NullPointerException`、図 ID が空白の場合・FIXED の辺に対応する `EdgeSpec` がないかその接続元・接続先・配線方式が配置結果の辺と違う場合・`EdgeSpec` の ID や計画の FIXED の辺 ID が重複している場合に `IllegalArgumentException` を返す (FIXED の形式や明示方向の矛盾といった図の内容は例外ではなく診断)。`RoutingExecutor.execute` は、null とルーターが null を返した場合に `NullPointerException`、ルーターが `RoutingResult.Completed` を返したのに要求した辺の結果が欠けているか要求にない辺 ID を含む場合に `IllegalArgumentException` を返す (ルーターの実装の契約違反。配線の失敗は例外ではなく診断)。ビルドの入口の例外型は実装後に Javadoc に置く。

## 4. 出力仕様

### 4.1 結果の受け取り方

- 診断は 1 つのリストで、表示順に整列済み (5.3)。`severity`、`phase`、`code`、`targetIds` で分岐し、`message` には依存しない (5.1)。
- ERROR が 1 件でもあれば、確定経路と辺ラベル配置結果は公開しない (ADR-0021 決定2)。配線に失敗した辺を省いた図や、直線で代替した図は出力しない。
- WARNING だけなら続行する。FIXED の禁止領域への侵入の警告では指定経路を維持し、辺ラベルの空間不足や重なりの警告では SVG の生成を続ける (ADR-0022 決定4)。
- 初回の出力は Scene 直前で、次を辺 ID・出現 ID で対応付けて持つ。元モデルとの対応、`LayoutResult`、辺 ID ごとの確定経路 (AUTO・VIA の配線結果と検査済み FIXED を辺 ID でまとめたもの。FIXED の分は `FixedGateResult.routes()`、AUTO・VIA の分は `RoutingExecutionResult.routes()` が返す)、辺ラベル配置結果、整列済みの診断。
- 辺の欠落・二重登録がないこと。FIXED を探索結果の不足として扱わない。FIXED だけの図では探索を呼ばず、`FixedGateResult.routes()` が全 FIXED の経路を持つ。

### 4.2 保証範囲

`BuildResult` に含まれる要素について、利用者が期待してよいこと。

| 項目 | 保証 |
|---|---|
| 同じ入力 (リストの順序が違っても) から同じ配線グループ、同じ辺 ID 列、同じ診断の順序 | あり (ADR-0023 決定2・4)。配線グループと辺 ID 列は `RoutingPlanner` で、FIXED 検査の診断の収集順 (グループは最小辺 ID 順、辺は ID 順、辺内は検査の順) と FIXED の経路の列挙順 (辺 ID 順) は `FixedGate` で、探索グループの呼び出しの順序と回数 (空でないグループごとに 1 回、最小辺 ID 順) と配線の診断の収集順 (グループは最小辺 ID 順、グループ内は辺 ID 順。ルーターの返却順には依らない) は `RoutingExecutor` で、診断の表示順は `Diagnostics.sorted` で、プロセスを起動しない試験で確認済み。経路の点列の再現性は routing の保証 ([配線 (routing) の概要](../routing/overview.md)「6. 実行特性と制約」) |
| 配線グループの内容と順序 | あり。障害物集合の完全一致でまとめ、グループ内は辺 ID 辞書順、グループ間は最小辺 ID 辞書順。空集合 (障害物なし) も 1 グループ。FIXED はグループに入らず、その有無だけでグループの数は変わらない (`RoutingPlan`)。FIXED のグループ (`fixedGroups`) も同じ規則で並ぶ |
| 各グループの `Node` の真偽 | 辺ごとに `shape.z > flow.z` で決まる (接続元・接続先も例外なく、等しければ通過可能)。図形とコンテナの両方を `Node` にし、ラベルは `Node` にしない。同じ出現でもグループが違えば真偽が違い得て、グループ間で漏れない (`RoutingPlan.RoutingGroup.nodes()`)。FIXED の検査も同じ `Node` を集合ごとに受け、異なる集合の FIXED を 1 つの禁止領域表で検査しない (`FixedGate`) |
| 入力の座標、点列、点を変えない | あり。各工程は入力を変更しない。FIXED の点列は検査しても変更しない (`FixedGateResult.routes()` の折れ点は配置結果の点そのもので、始点・終点は接続点)。配線計画は `ConnectionPoint` の位置と方向、VIA の点列と順序をそのまま `RoutingRequest` へ渡す |
| FIXED の形式や明示方向のエラーで探索を起動しない | あり。`FixedGateResult.proceeds()` は ERROR が 1 件でもあれば `false` で、`routes` は空。侵入の警告だけなら `true` で元の点列を返す (`FixedGate`。プロセスなしの試験で確認)。ゲートの結果を見て探索を呼ばない制御はビルド処理 (未実装) |
| 停止までに得た診断は失わない | あり (ADR-0021 決定2、ADR-0022 決定4)。`RoutingExecutor` はグラフ全体の失敗 (`RoutingResult.Failed`) で即時中断し、それまでの辺失敗と警告を保持し、失敗したグループの全辺 ID を対象とする ERROR 1 件を追加する。未実行のグループ・辺に診断を付けない (偽のルーターの試験で確認) |
| 探索グループの呼び出し回数と順序 | あり。空でない探索グループごとに 1 回、最小辺 ID の辞書順、直列。VIA の再探索 (routing の内部) は数えない。FIXED だけ、辺なしなら 0 回。要求は計画の `RoutingRequest` のインスタンスそのまま (`RoutingExecutor`)。FIXED を探索結果の不足として扱わない |
| ルーターの結果と辺の対応、経路の公開 | あり。`RoutingResult.Completed` の結果は辺 ID で対応付け、返却順には依らない。要求した辺の結果が欠けていたり要求にない辺 ID が含まれていたりすれば例外にする (黙って辺を省いた経路を公開しない)。経路の点列はルーターが返したものを変えない。ERROR が 1 件でもあれば確定経路を返さず、WARNING だけなら全辺の経路を返す (`RoutingExecutor`) |
| グループ内の辺同士の交差・重複の抑制 | routing の実装に委ねる。グループをまたぐ交差・重複は抑制されない (ADR-0021 決定1) |
| FIXED を他の辺が避ける | 保証なし。回避しない (ADR-0020 決定2)。交差は Scene 幾何検査の警告で知らせる |
| ラベルが図形・配線・他のラベルと重ならない | 保証なし。ラベルは障害物にせず、重なりは検査で警告する (ADR-0019 決定1・3) |
| 図形の `z` を変えると経路が変わる | 起こる。許容する (ADR-0018 決定1) |

## 5. エラー仕様

### 5.1 共通診断型

ADR-0023 決定1。各パッケージは固有の診断型を維持し、application が `BuildDiagnostic` へ変換する。

| 成分 | 内容 |
|---|---|
| `severity` | `ERROR` か `WARNING`。INFO は設けない |
| `phase` | 発生工程。`Phase` の宣言順が工程順 |
| `code` | 発生元のコードを文字列で引き継ぐ (`LayoutDiagnosticCode`、`DiagnosticCode`、`RouteFailureKind`、`RouteWarningKind`、`RoutingFailureKind` の名前)。各パッケージのコード一覧を application の enum に複製しない |
| `targetIds` | 作図者が原本で追跡できる出現 ID・辺 ID。対象を先頭に、関連対象を元の順で続ける。対象を特定できなければ空リスト。仮想ノードや分割辺の内部 ID、グループ専用の ID は公開しない。1 件の診断の中では並べ替えない |
| `message` | 原因の説明。変換元の文言をそのまま引き継ぐ。機械的な判定には `severity`・`phase`・`code` を使う |

呼び出し側は `code` (と `phase`) で分岐し、文言に依存しないことを契約とする。VIA の警告 (`RouteWarning`) や FIXED の侵入の警告は WARNING に変換し、ERROR にしない。

変換と整列は `Diagnostics` の静的メソッドである (状態を持たない)。図形配置の `LayoutDiagnostic` は `LAYOUT` の ERROR、FIXED 検査の `Diagnostic` は `FIXED_VALIDATION` (重大度は引き継ぐ)、配線の `RouteResult.Failed` と `RoutingResult.Failed` は `ROUTING` の ERROR、`RouteWarning` は `ROUTING` の WARNING になる。変換は入力のリストを変更せず、整列は集約の最後に `Diagnostics.sorted` で 1 回行う。変換元の型ごとの対応表は [application 開発者向け](developer-guide.md#契約)。

### 5.2 停止条件

同一工程で検出できる診断を収集し、ERROR があれば次工程へ進まない (ADR-0022 決定4)。FIXED 検査の段階の判断は `FixedGate` が `FixedGateResult.proceeds()` で返す (実装済み)。配線の段階のグループ内の停止 (グラフ全体の失敗で即時中断) は `RoutingExecutor` が行い (実装済み)、`RoutingExecutionResult.aborted()` で返す。辺失敗を見て辺ラベル配置へ進まない制御 (`Diagnostics.hasErrors`) と、`proceeds()` を見て探索を呼ばない制御はビルド処理 (未実装) が担う。

| 状況 | 動作 | 根拠 |
|---|---|---|
| layout が一部の配置結果とエラーを返した | 配置診断を返して停止する。欠けた図形を使う配線検査は行わない | ADR-0022 決定4 |
| FIXED の形式や明示方向にエラーがある | FIXED 検査を終えて停止する。AUTO・VIA の外部プロセスは起動しない。`proceeds()` は `false`、FIXED の経路は返さない (`routes` は空)。すべての FIXED のグループを検査し終えてから判定する (検出できる ERROR をすべて集める) | ADR-0022 決定4 |
| FIXED の禁止領域への侵入警告のみ | 指定経路を維持して続行する。`proceeds()` は `true`、`routes` に元の点列 (補正・削除しない) | ADR-0022 決定4 |
| 配線グループ全体が失敗した (`RoutingResult.Failed`) | 即時中断し、後続グループを呼ばない。ERROR 1 件、`targetIds` は失敗したグループの全辺 ID の辞書順。原因 (TIMEOUT など) で分けない (`RoutingExecutor`。`aborted()` は `true`) | ADR-0021 決定2、ADR-0023 決定3 |
| 辺単位の配線失敗がある (`RouteResult.Failed`) | グラフ全体の失敗がない限り残りのグループも実行し、辺ラベル配置の前に停止する。`RoutingExecutor` は全グループを実行して失敗を集め、ERROR があるので確定経路 (`routes`) を返さない。辺ラベル配置の前に止まる制御はビルド処理 | ADR-0021 決定2、ADR-0022 決定4 |
| 辺ラベルの空間不足や重なりの警告のみ | 警告を保持し、SVG 生成を続行する | ADR-0019 決定3、ADR-0022 決定4 |
| 自動配線の対象がない (FIXED のみ、辺なし) | routing を呼ばずに辺ラベル配置へ進む。`RoutingExecutor` はルーターを呼ばずに空の結果を返す。FIXED のみなら `FixedGateResult.routes()` が全 FIXED の経路を持ち、FIXED がなければ診断なしで素通りする | ADR-0022 決定2 |

優先順。入力時の例外 (3.3) → 各工程の診断。端点と必須点がともに不正なら端点不成立を優先する (ADR-0016 決定8)。グラフ全体の失敗は原因別に継続可否を分けず、辺の数だけ同じ失敗を作らない (ADR-0021 決定2)。

### 5.3 実行順と表示順

- 配線要求の実行順 (ADR-0023 決定2)。同じ障害物集合の AUTO・VIA をグループ化し、グループ内の辺を辺 ID の辞書順で `RoutingRequest` に格納し、各グループの最小辺 ID の辞書順で実行する。グループ専用の ID は設けない。ルーター内部の探索順は規定しない。この順に `RoutingPlan.groups()` が `RoutingRequest` を並べる (`RoutingPlanner`)。FIXED のグループ (`fixedGroups()`) も同じ規則で並び、`FixedGate` はこの順に (グループ内は辺 ID 順に) 検査を呼んで診断を収集順のまま返す (整列は呼び出し側)。探索グループをこの順に 1 回ずつ呼び出し、停止したときに得られた診断を保つ処理は `RoutingExecutor` で実装済み (グループ内の診断の収集順は要求の辺の順 = 辺 ID の辞書順で、ルーターの返却順には依らない。整列は呼び出し側)。
- 表示順 (ADR-0023 決定4)。`severity` (ERROR、WARNING) → `phase` (宣言順) → `targetIds` (先頭から辞書順、共通部分が同じなら短い方を先) → `code` (辞書順) → `message` (辞書順)。cli はこの順序を維持する。実行時に収集した順序とは異なり得る。`Diagnostics.sorted` がこの順に整列した新しいリストを返す (第 5 項目まで比較するので、収集順によらず同じ結果になる)。
- 例 ([実装計画・共通例](../../../plans/14-15-implementation-plan.md) の P2)。要求 1 は flow-004 だけ `NO_ROUTE`、要求 2 は `TIMEOUT`、要求 3 は未実行なら、呼び出しは 2 回、ERROR は `TIMEOUT` (対象 flow-003、flow-005)、`NO_ROUTE` (対象 flow-004) の順に計 2 件。先行する WARNING は保持する。辺ラベル配置は開始しない。偽の `EdgeRouter` で `RoutingExecutorTest` が再現する (収集順は REVISIT (WARNING)、NO_ROUTE、TIMEOUT で、整列後は TIMEOUT、NO_ROUTE、REVISIT)。

## 6. 実行特性と制約

- 実行環境。Java 21。routing が ELK Libavoid のネイティブ実行ファイルを起動する ([ELK Libavoid との接続](../routing/libavoid.md))。layout は JAR 同梱の IPAゴシックで文字を計測する。application 自身は外部ライブラリを使わない。
- 外部プロセスの起動回数。非空の探索グループごとに 1 回 (VIA の再探索は routing 内部で最大 16 起動)。FIXED のみ、辺なしなら 0 回。グループ全体の失敗で即時中断する (ADR-0021 決定2)。この呼び出しは `RoutingExecutor` が行う (空でない要求のグループごとに 1 回、直列。呼び出し回数をグループの数と一致させる)。
- タイムアウト。各起動には routing のプロセス期限 (既定 10 秒) が適用される。ビルド全体の期限は設けない (採択済みの ADR に規定がないが、routing の起動ごとのプロセス期限で足り、グループ数は辺と障害物集合の数で有限と判断した。7. 備考)。`RoutingExecutor` は期限をかけず、グループを直列に 1 つずつ実行する (並列起動、独自リトライ、失敗辺の代替経路はしない)。
- スレッド安全性。採択済みの ADR に規定がない (7. 備考)。`LayoutEngine` は状態を持たず ([配置 (layout) の概要](../layout/overview.md)「6.2 スレッド安全性」)、`LibavoidEdgeRouter` は `route()` を直列化する。`Diagnostics`、`RoutingPlanner`、`FixedGate`、`RoutingExecutor` は状態を持たない静的メソッドで、`BuildDiagnostic`、`RoutingPlanInput`、`RoutingPlan`、`FixedGateInput`、`FixedGateResult`、`RoutingExecutionInput`、`RoutingExecutionResult` は不変であるため、複数スレッドから呼べる。`RoutingPlanner` も `FixedGate` も外部プロセスもファイルも使わない。`RoutingExecutor` はルーターの実装を呼ぶので、同時に使う `EdgeRouter` の実装のスレッド安全性に従う。
- 既知の制約。グループをまたぐ交差・重複は抑制されない (ADR-0021 決定1)。障害物集合が辺ごとに異なるため、図全体で 1 回の配線では済まない。`shapeBufferDistance` はグラフ (グループ) ごとに、辺の端点になる true の `Node` の最大余白で決まる (端点にならない true の図形は事前拡張、false の `Node` の余白は数えない。[ELK Libavoid との接続](../routing/libavoid.md)「探索用バッファ」)。ルーターの応答が `EdgeRouter` の契約 (要求した各辺の結果があること) に反すれば、`RoutingExecutor` は例外にする (図の内容の不成立ではなくルーターの実装の誤り)。

## 7. 備考

未決定・未確認の事項。採択済みの ADR で決まっていないものは推測で進めず、実装時に確認して記録する。具体例・推奨案・担当タスクは [14a の結果書](../../../plans/14a-contracts-result.md) に置く。

| 事項 | 状況 |
|---|---|
| 余白 (`Node.margin`) の供給元と型の既定値 | 未決。ADR-0006 決定9 は辺ごとの余白を決めないとし、ADR-0016 決定2 の型属性に余白はない。推奨案あり (解決済みモデルの属性とし、registry の型 → 出現の上書りで供給する)。型の既定値の策定は registry の設計。配線計画は出現ごとの明示を要求し、欠落を 0 や既定値で補わない (`RoutingPlanInput.shapeMargin`) |
| z が解決済みモデルに欠けている場合の扱い | 採択済みの ADR に規定がない (「0 で補わない」だけが決まっている)。配線計画は欠落を呼び出し側の誤り (前置条件の違反) として `IllegalArgumentException` にした ([application 開発者向け](developer-guide.md#備考))。diagram の実装時に作図者への診断にするかはそのときに判断 |
| 辺ラベルの折返し幅、斜線の扱い、線分両端の余白と配置スペース不足の判定式 | 未決 (ADR-0019 の未決定・検証事項)。推奨案あり (折返しは明示された幅があるときだけ、斜線は主軸で水平・垂直に扱い警告する、両端余白は導入しない) |
| ラベル同士の描画順、線幅・境界接触・自身の辺・重複警告の扱い (Scene 幾何検査) | 未決 (ADR-0019 の未決定・検証事項)。Scene 設計で扱う |
| 余白の重なりの配置時診断 (ADR-0006 決定8 の表) | 未実装。図形どうしの余白の重なりは配置では警告されない |
| 図形とコンテナの同名 ID | 解決済み。layout が両方 `DUPLICATE_ID` にし、application は配置結果に残った出現だけを扱う |
| ビルド全体の期限 | 初期実装では設けないことにした (採択済みの ADR に規定がない)。`RoutingExecutor` は期限をかけず、routing の起動ごとのプロセス期限に任せる (グループ数は辺と障害物集合の数で有限)。cli やビルド処理で全体の期限を要するかはその設計で決める ([application 開発者向け](developer-guide.md#備考)) |
| application のスレッド安全性 | 採択済みの ADR に規定がない。公開型は状態を持たない (同期・ブロッキング、フィールドなしで `LayoutEngine` と同じ扱い) ことで実装している。実装済みの公開型 (`Diagnostics`、`BuildDiagnostic`、`RoutingPlanner`、`RoutingPlanInput`、`RoutingPlan`、`FixedGate`、`FixedGateInput`、`FixedGateResult`、`RoutingExecutor`、`RoutingExecutionInput`、`RoutingExecutionResult`) はこの案に従う。`RoutingExecutor` は渡された `EdgeRouter` の実装のスレッド安全性に従う |
| ルーターの応答が `EdgeRouter` の契約に反するときの扱い | `RoutingExecutor` は、`Completed` の結果が要求した辺をカバーしない (欠落、要求にない辺 ID) 場合と null の場合を例外にする (図の内容ではなくルーターの実装の誤り。application は固有の診断コードを持たない)。返却順は要求せず辺 ID で対応付ける ([application 開発者向け](developer-guide.md#備考))。 |
| 辺ラベル配置の診断の変換 (`EdgeLabelWarning`、`EdgeLabelResult.failure()`) | 未実装。`Diagnostics` にメソッドを追加する (phase は `EDGE_LABEL_LAYOUT`)。`failure()` は図形配置と同じ `LayoutDiagnostic` 型なので、図形配置の変換 (`LAYOUT`) と分ける ([application 開発者向け](developer-guide.md#備考)) |
| `BuildDiagnostic` が図 ID と対象の端を持たないこと | ADR-0023 決定1 の成分にないため加えていない。図 ID はビルドの入力が 1 つ持つ。対象の端は FIXED 検査の文言に含まれる。変更は ADR-0023 決定1 の改訂になる |
| FIXED の明示方向の有無の供給元 | `FixedGate` は layout へ渡した `EdgeSpec` の `sourceSide` / `targetSide` が null かで判別する (配置結果の `PlacedEdge` は解決済みの向きだけを持つ)。diagram が解決済みモデルから `LayoutInput` を作るときに利用者の明示を side として渡せばそのまま使えるが、diagram は未実装。ビルド処理は layout と `FixedGate` に同じ `EdgeSpec` のリストを渡す ([application 開発者向け](developer-guide.md#備考)) |

## 8. 関連資料

- [エンジン設計の索引](../README.md)、[概要 (依存方向と主題の一覧)](../overview.md)、[文書・コメント規約](../documentation-policy.md)。
- [application 開発者向け](developer-guide.md) (配線計画の入力・結果・`nodes` の規則、FIXED 検査のゲート、グループ実行の契約 (呼び出し回数と順序、停止規則、ルーターの応答の契約違反)、処理の順序、変換の対応表、整列の比較順、守る条件)。
- [配置 (layout) の概要](../layout/overview.md) (工程 3、6 の layout 側の契約)、[配線 (routing) の概要](../routing/overview.md) (工程 5)、[配線の入出力と公開契約](../routing/contract.md)、[FIXED の配線前検査](../validation/fixed.md) (工程 4)、[必須通過点 (VIA) の配線](../routing/via.md) (VIA の点列と警告)。
- [エンジン開発ガイド](../../../../engine/README.md) (ビルド・試験のコマンド、確認済み環境、実測の記録)。
- ADR-0018 (辺ごとの障害物。ADR-0014 のうち図形の通過条件を決め、ADR-0016 決定10 を改訂)、ADR-0019 (ラベルは最後に描き、辺ラベルは配線後に配置。ADR-0014 のラベル重複時の扱いを決め、ADR-0016 決定7・9 と ADR-0017 決定1・2・5 を補足)、ADR-0020 (`Node` への統一、通過可否と接続可否の分離。ADR-0006 の型分離を改訂し、ADR-0018 で保留した接続対象と辺同士の扱いを決める)、ADR-0021 (障害物集合ごとの配線実行と失敗の集約。ADR-0002 のグラフ単位 API と失敗の 2 階層を維持し、ADR-0018・0020 の判定結果を配線要求に反映する)、ADR-0022 (工程間の変換と続行・停止。ADR-0016 決定8・9 を具体化し、ADR-0019 の辺ラベル配置の担当と幾何検査の順序を決める)、ADR-0023 (診断の統合、実行順と表示順。ADR-0021 の実行順・表示順・グループ失敗時の対象 ID を決める)。
- [実装計画・共通例](../../../plans/14-15-implementation-plan.md) (共通例 P1/P2)。既存実装と採択済み仕様 (ADR-0018〜0023) の差分表と、未決点の具体例・推奨案・担当タスクは [14a の結果書](../../../plans/14a-contracts-result.md) に置く。配線計画の実装前に決めた点と試験結果は [15f の結果書](../../../plans/15f-routing-plan-result.md)、FIXED 検査のゲートのそれは [15g の結果書](../../../plans/15g-fixed-gate-result.md)、配線グループの実行のそれは [15h の結果書](../../../plans/15h-routing-execution-result.md)。
