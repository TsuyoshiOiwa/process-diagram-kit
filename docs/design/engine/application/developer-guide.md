# application　開発者向け
対象　`io.github.tsuyoshioiwa.pdk.application` を変更する人向けの説明。現在の実装はビルドの入口 (`BuildPipeline`、`BuildInput`、`BuildResult`、`EdgeLabelCondition`、`EdgeLabeler`)、共通診断型 (`BuildDiagnostic`、`Severity`、`Phase`)、各工程の診断の変換・整列 (`Diagnostics`)、辺ごとの障害物判定と配線グループの組立 (`RoutingPlanner`、`RoutingPlanInput`、`RoutingPlan`)、FIXED 検査のゲート (`FixedGate`、`FixedGateInput`、`FixedGateResult`)、配線グループの実行 (`RoutingExecutor`、`RoutingExecutionInput`、`RoutingExecutionResult`) である。diagram の解決済みモデルからビルドの入力を組み立てる変換、Scene の生成、Scene 幾何検査、SVG 出力、cli は未実装である。利用者向けの仕様は [application/overview.md](overview.md)。
[エンジン設計の索引](../README.md) へ戻る。

## 責務と境界

- 呼び出し側は cli と Java API の利用者。ビルドの入口 `BuildPipeline.run(BuildInput)` が図形配置 → FIXED 検査 → 配線 → 辺ラベル配置の工程を順に呼び、工程ごとに診断を `Diagnostics` の `from*` メソッドで変換して集め、ERROR があれば次の工程を呼ばず、最後に `Diagnostics.sorted` を 1 回呼んで `BuildResult` を返す。入口自身は状態を持たず、各工程の部品 (`LayoutEngine`、`RoutingPlanner`、`FixedGate`、`RoutingExecutor`、`EdgeLabeler`) を組み合わせるだけである。
- `BuildInput` はビルドの入力。diagram が返すはずの解決済みの図のモデルのうち Scene 直前までに要る情報を、layout への入力 (`LayoutInput`) と ID で対応付けた属性 (出現と辺の z、出現の余白、辺ラベルの条件) として持つ (ADR-0022 決定1)。差し替え可能な部品 (`EdgeRouter` と `EdgeLabeler`) も持つ。diagram は未実装なので、原本 (YAML) の形式を模倣した公開のモデルは設けず、既存の型を組み合わせた。diagram が実装されたあとは、解決済みモデルからこの入力を組み立てる変換が application に加わる (入口の形は変わらない)。
- `BuildResult` はビルドの結果。元モデルとの対応 (入力をそのまま参照)、配置結果、辺 ID ごとの確定経路 (FIXED と AUTO・VIA を辺 ID でまとめたもの)、配置できた辺ラベル、表示順に整列した診断を持つ。診断に ERROR が 1 件でもあれば経路とラベルは空である (コンストラクタが検査する)。Scene の生成は行わない (結果は Scene 直前で止まる)。
- `Diagnostics` は各工程の固有の診断型を `BuildDiagnostic` へ変換し、表示順に整列する。`Diagnostics` 自身は停止せず `hasErrors` で ERROR の有無を返すだけである。`FixedGate` は FIXED 検査の結果を `proceeds()` で返し、ビルドの入口はそれを見て探索 (AUTO・VIA) を呼ぶかどうかを決める。配線グループ内の停止 (グラフ全体の失敗で即時中断) は `RoutingExecutor` が行い、全工程についての停止 (ERROR があれば次の工程へ進まない) はビルドの入口が `Diagnostics.hasErrors` で判断する。
- `RoutingPlanner` は、配置結果と解決済みの属性 (z、余白) から辺ごとの障害物集合を求め、AUTO・VIA を配線要求 (`RoutingRequest`) のグループにまとめ、FIXED を検査側に渡すデータにする (ADR-0018 決定1・2、ADR-0020 決定1・3、ADR-0021 決定1、ADR-0023 決定2)。探索 (`EdgeRouter.route`) も FIXED 検査 (`FixedRouteValidator`) も呼ばない。呼び出すのは後続の工程であり、計画 (`RoutingPlan`) は探索を起こさずに試験できる。
- `FixedGate` は、配線計画の FIXED のグループ (`RoutingPlan.FixedGroup`) と辺の配置指定 (`EdgeSpec`。明示方向の有無を持つ) から `FixedEdge` (`FixedEnd` を含む) と `FixedRouteValidator.Request` を組み、障害物集合ごとに validation で検査し、診断を `BuildDiagnostic` (FIXED_VALIDATION) に変換し、ERROR があれば探索へ進まないことを `proceeds()` で返す (ADR-0020 決定3、ADR-0022 決定2 の工程 4 と決定4、ADR-0023 決定1)。探索は呼ばない。判定規則は validation のままで、FIXED を AUTO に変換せず、点列を補正・削除しない。
- `RoutingExecutor` は、配線計画の探索グループ (`RoutingPlan.RoutingGroup`) を `groups()` の順に空でないものだけ 1 回ずつ `EdgeRouter.route` に渡し (ルーターは入力から差し替える)、`RoutingResult.Completed` なら辺 ID で対応付けた経路・警告・辺失敗を集めて次のグループへ進み、`RoutingResult.Failed` ならグループの診断を 1 件追加して即時中断する (ADR-0021 決定1・2、ADR-0022 決定2 の工程 5 と決定4、ADR-0023 決定2・3)。全グループのあとに ERROR が 1 件でもあれば確定経路を返さない。ルーターの応答が要求をカバーしなければ例外にする。全体の期限、並列起動、独自リトライ、失敗辺の代替経路は設けない。FIXED は見ない (`groups()` だけを使う)。整列はしない。
- 各パッケージは固有の診断型を維持する (ADR-0023 決定1)。application は変換元の型を読むだけで、各パッケージに application の型を持ち込まない。依存は一方向である。
- 依存方向。application → layout (`LayoutEngine`、`LayoutInput`、`LayoutDiagnostic`、`LayoutResult` とその成分の `PlacedContainer`・`PlacedShape`・`PlacedEdge`・`ConnectionPoint`・`RoutingMode`、`EdgeSpec`、辺ラベル配置の `EdgeLabelSpec`・`EdgeLabelPattern`・`EdgeLabelResult`・`EdgeLabelWarning`・`PlacedEdgeLabel`)、routing (`EdgeId`、`NodeId`、`Node`、`Endpoint`、`RouteRequest`、`RoutingRequest`、`EdgeRouter`、`RouteResult`、`RouteWarning`、`RoutingResult`)、validation (`Diagnostic` と validation の `Severity`、`FixedRouteValidator` (`Request`、`Result`、`EdgeValidation`)、`FixedEdge`、`FixedEnd`)、geometry (`Rect`、`Point`、`Polyline`、`Side`。本体の矩形と経路の点列を layout から routing・validation へ、また routing から application の確定経路や辺ラベル配置の入力へ持ち運ぶだけで、計算はしない)。`routing.libavoid`、ELK の型、外部ライブラリには依存せず、diagram の型にも依存しない (解決済みモデルの属性は `BuildInput` の `LayoutInput` と写像として受け取る。ADR-0022 決定1)。`EdgeRouter` と `EdgeLabeler` は差し替え可能な境界で、その実装 (`LibavoidEdgeRouter`、`EdgeLabelPlacer`) は `BuildInput` で受け取る。`EdgeLabelPlacer` は final なので 1 メソッドのインターフェース `EdgeLabeler` (`EdgeLabelPlacer::place` が適合する) を通して呼ぶ。
- 担当しないこと。診断の発生と文言の組み立て (各パッケージ)、人向けの文面や JSON への整形 (cli、未実装)、diagram の解決済みモデルから `LayoutInput` と属性の写像を組み立てる変換と z・余白・明示方向・ラベル条件の型の既定値 (diagram・registry、未実装)、ルーターの実装 (外部プロセスの起動、プロセス期限、VIA の再探索。routing)、辺ラベルの文字計測と線分の選択 (layout の `EdgeLabelPlacer`)、Scene の生成と Scene 幾何検査、SVG 出力 (scene・validation・render、未実装)。ビルド全体の期限も設けない (routing の起動ごとのプロセス期限に任せる)。

矢印はソースコード上の依存方向を示す (A → B は A が B の型を利用する。呼び出しの流れではない)。

```mermaid
flowchart TD
    CLI["cli (未実装)"]
    DIAGRAM["diagram の解決済みモデル (未実装)<br/>→ BuildInput を組み立てる変換"]

    subgraph APP["application"]
        BP["BuildPipeline"]
        IN["BuildInput / EdgeLabelCondition / EdgeLabeler"]
        RES["BuildResult"]
        D["Diagnostics"]
        P["RoutingPlanner"]
        FG["FixedGate"]
        EX["RoutingExecutor"]
        PLAN["RoutingPlanInput / RoutingPlan"]
        GATE["FixedGateInput / FixedGateResult"]
        EXEC["RoutingExecutionInput / RoutingExecutionResult"]
        TYPES["BuildDiagnostic / Severity / Phase"]
    end

    L["layout<br/>LayoutEngine, LayoutInput, LayoutResult, PlacedEdge, ConnectionPoint, LayoutDiagnostic, EdgeSpec<br/>EdgeLabelSpec, EdgeLabelPattern, EdgeLabelResult, EdgeLabelWarning, PlacedEdgeLabel"]
    V["validation<br/>Diagnostic, Severity, FixedRouteValidator, FixedEdge, FixedEnd"]
    R["routing<br/>EdgeId, NodeId, Node, Endpoint, RouteRequest, RoutingRequest, EdgeRouter, RouteResult, RouteWarning, RoutingResult"]
    G["geometry<br/>Rect, Point, Polyline, Side"]

    CLI --> BP
    DIAGRAM -.->|"未実装"| IN
    BP --> IN
    BP --> RES
    BP --> D
    BP --> P
    BP --> FG
    BP --> EX
    BP --> L
    IN --> PLAN
    IN --> L
    IN --> R
    RES --> TYPES
    RES --> L
    RES --> G
    D --> TYPES
    D --> L
    D --> V
    D --> R
    P --> PLAN
    PLAN --> R
    PLAN --> G
    P --> L
    P --> R
    FG --> GATE
    GATE --> PLAN
    FG --> L
    FG --> V
    FG --> R
    FG --> G
    EX --> EXEC
    EXEC --> PLAN
    EXEC --> TYPES
    EXEC --> R
    EX --> D
    EX --> R

    style BP fill:#1168bd,color:#fff
    style D fill:#1168bd,color:#fff
    style P fill:#1168bd,color:#fff
    style FG fill:#1168bd,color:#fff
    style EX fill:#1168bd,color:#fff
```

### 責務の一覧

| 責務 | 担当する型 | 設計書 |
|---|---|---|
| ビルドの入口。図形配置 → FIXED 検査 → 配線 → 辺ラベル配置を順に呼び、工程ごとに診断を集めて ERROR があれば次工程を呼ばず、全辺の確定経路を辺 ID でまとめてラベル付きの辺を辺ラベル配置に渡し、最後に整列を 1 回行う。状態なしの静的メソッド | `BuildPipeline` | [契約](#ビルドの入口)、[処理](#ビルドの処理順)、[守る条件](#守る条件) |
| ビルドの入力。図 ID、layout への入力 (`LayoutInput`。FIXED 検査の明示方向の正本も兼ねる)、出現 ID → z、出現 ID → 余白、辺 ID → z、辺 ID → 辺ラベルの条件、差し替え可能な部品 (ルーター、辺ラベル配置)。写像は不変コピー。ラベルのキーは入力の辺 ID でなければならない | `BuildInput` | [契約](#ビルドの入力) |
| 辺ラベルの解決済みの文字条件と配置パターン (確定経路を除く `EdgeLabelSpec`)。値は `EdgeLabelSpec` と同じ規則で入力の時点で検査し、`spec(edgeId, route)` で経路と組み合わせる | `EdgeLabelCondition` | [契約](#ビルドの入力) |
| 辺ラベル配置の境界 (1 メソッドのインターフェース)。ラベル付きの辺ごとに 1 回呼ばれる。本番は `EdgeLabelPlacer::place`、試験は記録・不成立の差し替え | `EdgeLabeler` | [契約](#ビルドの入口) |
| ビルドの結果。入力 (元モデルとの対応)、配置結果、辺 ID → 確定経路 (配置に成功した全辺、辺 ID の辞書順)、辺 ID → 配置できた辺ラベル、整列済みの診断。`hasErrors()`。ERROR があれば経路とラベルは空 (構築時に検査)。不変 | `BuildResult` | [契約](#ビルドの結果) |
| 共通診断型の形 (重大度、発生工程、コード、対象、原因) と構築時検査 (null、空白、不変)。`isError()` | `BuildDiagnostic` | [契約](#契約) |
| 重大度 (ERROR、WARNING。INFO はない) | `Severity` | [契約](#契約) |
| 発生工程。宣言順が工程順で、表示順の第 2 項目になる | `Phase` | [契約](#契約)、[処理](#処理) |
| 各工程の診断の変換 (図形配置、FIXED 検査、配線の辺単位の失敗・警告・グラフ全体の失敗、辺ラベル配置の警告と不成立) | `Diagnostics.fromLayout` / `fromValidation` / `fromRouteFailure` / `fromRouteWarning` / `fromRoutingFailure` / `fromRoutingResult` / `fromEdgeLabelWarning` / `fromEdgeLabelFailure` / `fromEdgeLabelResult` | [契約](#契約) の変換の対応表 |
| 表示順の整列 (5 項目の比較)、ERROR の有無 | `Diagnostics.DISPLAY_ORDER`、`Diagnostics.sorted`、`Diagnostics.hasErrors` | [処理](#処理) |
| 配線計画の入力。配置結果と、解決済みモデルの属性のうち配線に要るもの (出現 ID → z、出現 ID → 余白、辺 ID → z) の対応付け。写像は不変コピー | `RoutingPlanInput` | [契約](#配線計画の入力) |
| 辺ごとの障害物判定 (`shape.z > flow.z`)、AUTO・VIA のグループ化 (障害物 ID 集合の完全一致)、FIXED のグループ化、`Node` と `RouteRequest` の組立、順序の確定。状態なしの静的メソッド | `RoutingPlanner` | [契約](#配線計画の入力)、[処理](#障害物判定とグループ化の処理順)、[守る条件](#守る条件) |
| 配線計画の結果。辺 ID → 障害物の出現 ID 集合、探索グループ (`RoutingGroup`)、FIXED のグループ (`FixedGroup`)。不変 | `RoutingPlan` (入れ子の `RoutingPlan.RoutingGroup`、`RoutingPlan.FixedGroup`) | [契約](#配線計画の結果と順序) |
| FIXED 検査のゲートの入力。図 ID、配線計画 (`fixedGroups` だけを使う)、辺の配置指定 (`EdgeSpec`。明示方向の有無を辺 ID で引く)。`edgeSpecs` は不変コピー | `FixedGateInput` | [契約](#fixed-検査のゲート) |
| FIXED の経路 (始点 → 折れ点 → 終点) と `FixedEnd` (解決済みの向きと明示方向の有無) の組立、障害物集合ごとの `FixedRouteValidator.Request` の組立と検査の呼び出し、診断の変換、ERROR なら探索へ進まない判断、続行時の FIXED の経路。状態なしの静的メソッド | `FixedGate` | [契約](#fixed-検査のゲート)、[処理](#fixed-検査のゲートの処理順)、[守る条件](#守る条件) |
| ゲートの結果。FIXED_VALIDATION の診断 (収集順)、探索へ進めるときの FIXED の経路 (辺 ID → 点列、辺 ID の辞書順)、`proceeds()` (診断から導く)。不変 | `FixedGateResult` | [契約](#fixed-検査のゲート) |
| グループ実行の入力。配線計画 (`groups()` だけを使う) とルーター (`EdgeRouter`。呼び出し側が差し替える)。ルーターの実装には依存しない | `RoutingExecutionInput` | [契約](#グループ実行) |
| 探索グループを `groups()` の順に空でないものだけ 1 回ずつ `EdgeRouter.route` に渡し、`Completed` は辺 ID で対応付けて経路・警告・辺失敗を集めて次へ進み、`Failed` は診断 1 件を追加して即時中断する。ERROR が 1 件でもあれば経路を返さない。ルーターの応答が要求をカバーしなければ例外。状態なしの静的メソッド。期限・並列・リトライなし | `RoutingExecutor` | [契約](#グループ実行)、[処理](#グループ実行の処理順)、[守る条件](#守る条件) |
| グループ実行の結果。ROUTING の診断 (収集順。ルーターの返却順には依らない)、AUTO・VIA の確定経路 (辺 ID → 点列、辺 ID の辞書順。ERROR があれば空)、`aborted` (グラフ全体の失敗で後続グループを実行しなかったか。診断からは導けないので独立した成分)。不変 | `RoutingExecutionResult` | [契約](#グループ実行) |

### 変更対象と確認する試験

変更した型ごとに、まず確認する代表的な試験。全試験の一覧ではなく、責務ごとの導線。いずれもプロセスを起動しない。

| 変更対象 | 主な影響範囲 | 確認する試験 |
|---|---|---|
| `BuildPipeline.run` の停止条件 (配置診断で止まる、`proceeds()` が false ならルーターを呼ばない、配線の ERROR なら辺ラベル配置を呼ばない、辺ラベルの不成立でも経路を公開しない。成功した要素だけで進まない) | ルーターと辺ラベル配置の呼び出し回数、`routes`・`labels` が空であること、`hasErrors()` | `BuildPipelineTest` (`図形2件の配置失敗で…`、`FIXEDのERRORで探索0回…`、`共通例P2_…`、`辺失敗だけでもグラフ失敗だけでも…`、`辺ラベルの不成立はERRORで…`) |
| `BuildPipeline.run` の確定経路の統合と辺ラベル配置の呼び出し (FIXED の元の点列と AUTO・VIA のルーターの経路を辺 ID でまとめ、配置に成功した全辺を過不足なく持ち、ラベル付きの辺を辺 ID 順に 1 回ずつ確定経路で呼ぶ) | `routes` のキーと点列、辺ラベル配置に渡った `EdgeLabelSpec` の点列、`labels` | `BuildPipelineTest` (`成功時はAUTO_VIA_FIXEDいずれのラベルも…`、`経路は配置済みの全辺を過不足なく…`、`警告だけなら次工程へ進み…`、`配置可能な線分がない辺は…`、`FIXEDだけは探索0回で…`) |
| `BuildPipeline.run` の診断の集約 (各工程の診断を変換して集め、最後に `Diagnostics.sorted` を 1 回。収集順は工程の順) | `diagnostics` の並びと文言 | `BuildPipelineTest` (`共通例P2_…`、`警告だけなら次工程へ進み…`、`成功時の診断は表示順に整列済み_収集順とはROUTING内の並びが異なる`、`図形2件の配置失敗で…`、`辺ラベルの不成立はERRORで…`、`診断は表示順に整列済みで不変…`) |
| `BuildPipeline.run` の辺なし・FIXED のみ・ラベルなしの素通り、ラベルの文言変更への非依存 | 呼び出し回数、`LayoutResult` と配線要求の等価 | `BuildPipelineTest` (`辺なしは全工程を素通りする…`、`FIXEDだけは探索0回で…`、`ラベルなければ辺ラベル配置は0回…`、`ラベルの文字列を変えてもLayoutResultと配線要求は変わらない`) |
| `BuildPipeline.run` の辺ラベル配置の応答への検査 (null、別の辺 ID の結果) と経路の過不足の検査 | 例外の種別と文言 | `BuildPipelineTest` (`辺ラベル配置がnullや別の辺の結果を返したら…`) |
| `BuildInput` の構築時検査 (null、空白の図 ID、入力にない辺 ID のラベル) と `EdgeLabelCondition` の値の検査と `spec` | 例外の種別と文言、`EdgeLabelSpec` の成分 | `BuildPipelineTest` (`入力のnull_空白の図_ID_入力にない辺のラベル…`、`辺ラベルの条件は経路と組み合わせてEdgeLabelSpecを作る…`) |
| `BuildResult` の不変性と構築時検査 (経路のないラベル、ERROR 時の経路とラベル、写像の並び、`hasErrors()`) | 例外の種別と文言、変更不可 | `BuildPipelineTest` (`結果は不変で_経路のないラベルやERROR時の経路は持てず…`、`診断は表示順に整列済みで不変…`) |
| `Diagnostics` の辺ラベル配置の変換 (`fromEdgeLabelWarning`、`fromEdgeLabelFailure`、`fromEdgeLabelResult`) | phase、severity、code、targetIds、message の作り方、図形配置の変換との分離 | `DiagnosticsTest` (`EdgeLabelWarningは…`、`EdgeLabelResult_failureは…`、`EdgeLabelResultは警告を並び順に…`、`nullとnull要素を拒否する`) |
| `RoutingPlanner` の障害物判定 (`>` の比較、コンテナと図形、接続元・接続先の例外なし、ラベルの除外) | 各グループの `Node.obstacle`、`edgeObstacles` | `RoutingPlannerTest` (`共通例P1_探索グループは…`、`共通例P1_辺ごとの障害物集合は…`、`FIXEDは探索に入れず…`、`ラベル文言を変えても…`、`図形とコンテナの両方をNodeにする…`) |
| `RoutingPlanner` のグループ化と順序 (集合の完全一致、空集合、FIXED の扱い、辺 ID 辞書順、最小辺 ID 辞書順、入力の列挙順への非依存) | `RoutingPlan.groups` / `fixedGroups` の内容と順序 | `RoutingPlannerTest` (`異なるzで同じ障害物集合の辺は…`、`異なる端点で同じ障害物集合の辺は…`、`障害物がない辺は空集合として…`、`FIXEDのみなら…`、`辺がなければ…`、`入力の列挙順を逆にしても…`、`FIXEDの有無だけでグループ数は増えない`、`グループ内は辺IDの辞書順_グループ間は…`) |
| `RoutingPlanner` の `Node` と `RouteRequest` の組立 (要求ごとの別インスタンス、本体と余白、接続点の位置と方向、VIA の点列) | `RoutingRequest.nodes` / `edges` | `RoutingPlannerTest` (`同じ出現の真偽がグループ間で違っても…`、`余白は解決済みモデルの値をNode_marginに…`、`VIAの点列の順序とConnectionPointの位置と方向を保つ`) |
| `RoutingPlanner.plan` の入力時の例外 (診断つきの配置結果、z と余白の欠落、余白の不正、重複 ID、null) | 例外の種別と文言 | `RoutingPlannerTest` (`配置結果に診断が残っていれば…`、`zの欠落は0で補わず拒否する`、`余白の欠落や不正は拒否する…`、`配置結果にないIDのエントリは無視する`、`重複する出現IDや辺IDを拒否する`、`nullとnull要素を拒否する`) |
| `RoutingPlanInput`、`RoutingPlan`、`RoutingGroup`、`FixedGroup` の不変性 | 写像とリストのコピー、入力との非共有 | `RoutingPlannerTest` (`戻り値は不変で_入力のリストと写像は変わらない`、`nullとnull要素を拒否する`) |
| `FixedGate` の経路の組み立て (始点 → 折れ点 → 終点、端点の二重挿入なし、点の非変更) と `FixedEnd` (解決済みの向きと明示方向の有無の区別、角でも `Endpoint` を書き換えないこと) | `Request.edges()` の `FixedEdge`、`routes` の点列 | `FixedGateTest` (`共通例P1_flow_002の要求は…`、`共通例P1_flow_002は診断なしで…`、`折れ点が複数なら…`、`明示方向は解決済みの向きと区別して渡す…`) |
| `FixedGate` の要求の分け方 (障害物集合ごとに 1 つの `Request`、`FixedGroup.nodes()` をそのまま渡す) | 障害物の真偽が辺ごとに変わる侵入警告、false の端点の扱い | `FixedGateTest` (`共通例P1_flow_002の要求は…`、`共通例P1_Nの本体を横切る…`、`異なるzのFIXED_2本が…`、`trueの図形の余白だけを…`、`通過可能なPoolを端点にする…`) |
| `FixedGate` の診断の収集と変換、ゲート (ERROR なら `proceeds()` が false で経路を返さない、警告のみなら元の点列、FIXED なしは素通り、FIXED のみで成功すれば全経路) | `diagnostics` の並びと code、`proceeds()`、`routes` | `FixedGateTest` (`複数の形式不成立と明示方向の矛盾を…`、`許される斜線と折れ点なしは…`、`FIXEDがなければ素通りする…`、`FIXEDだけで成功すれば…`、`経路は辺IDの辞書順に…`) |
| `FixedGate.check` の入力時の例外 (配置指定の欠落・不整合・重複、計画内の重複、null・空白) と入力・結果の不変性 | 例外の種別と文言、入力のコピー | `FixedGateTest` (`FIXEDの辺に対応する配置指定がなければ…`、`配置指定が配置結果の辺と違えば…`、`FIXEDでない辺や配置結果にない辺の配置指定は無視する`、`重複する配置指定のIDと…`、`nullと空白を拒否する`、`入力は変更せず…`、`経路の写像は辺IDの辞書順に並べる`) |
| `RoutingExecutor` の呼び出し回数・順序と停止規則 (非空グループごとに 1 回、`groups()` の順、グラフ全体の失敗で即時中断、辺失敗だけなら最後まで、空の要求は呼ばない) | 偽のルーターの呼び出し記録、`aborted`、診断の件数 | `RoutingExecutorTest` (`共通例P2_…`、`先頭グループの全体失敗なら…`、`最後のグループの全体失敗でも…`、`辺失敗だけなら…`、`辺失敗の種別で継続規則を変えない…`、`探索グループがなければルーターを呼ばない…`) |
| `RoutingExecutor` の結果の対応付けと公開 (辺 ID → 経路、警告と辺失敗の変換、収集順、経路の列挙順、ERROR なら経路を返さない、WARNING なら返す、FIXED を不足として扱わない、返却順への非依存) | `routes` の内容と並び、`diagnostics` の並び | `RoutingExecutorTest` (`全成功なら…`、`警告だけなら…`、`FIXEDが混在する計画でも…`、`ルーターの返却順を…`、`経路の写像は辺IDの辞書順に…`) |
| `RoutingExecutor` のルーターの応答への検査 (欠落、要求にない辺 ID、null、例外の伝達) と入力・結果の不変性 | 例外の種別と文言、計画の要求のインスタンス渡し | `RoutingExecutorTest` (`要求した辺の結果が欠けた…`、`要求にない辺IDを含む…`、`ルーターがnullを返したり…`、`nullとnull要素を拒否する`、`結果は不変で…`) |
| `Diagnostics` の変換 (`from*`) | phase、severity、code、targetIds、message の作り方 | `DiagnosticsTest` (`LayoutDiagnosticは…`、`validationのDiagnosticは…`、`FIXEDの侵入警告はWARNINGのまま…`、`RouteResult_Failedは…`、`RouteWarningは…`、`VIAの失敗と警告を変換しても…`、`RoutingResult_Failedは…`、`RoutingResult_Completedは…`、`リストの変換は…`) |
| `Diagnostics.DISPLAY_ORDER`、`sorted` | 表示順、入力への非依存、入力を変えないこと | `DiagnosticsTest` (`整列は…` の各試験、`比較は5項目を…`、`共通例P2_…`) |
| `Diagnostics.hasErrors` | 停止判定 | `DiagnosticsTest` (`hasErrorsは…`) |
| `Phase` の定数の順序 | 表示順の第 2 項目 | `BuildDiagnosticTest` (`Phaseの宣言順は…`)、`DiagnosticsTest` (`整列はphaseを宣言順で…`) |
| `BuildDiagnostic`、`Severity` | 構築時検査、不変、値の集合 | `BuildDiagnosticTest` |
| 変換元の型 (`LayoutDiagnostic`、`Diagnostic`、`DiagnosticCode`、`RouteResult`、`RouteFailureKind`、`RouteWarning`、`RouteWarningKind`、`RoutingResult`、`RoutingFailureKind`) の成分や列挙値 | 変換と対応表 (Javadoc、この文書の契約) | 該当パッケージの試験と `DiagnosticsTest`。成分を変えたときは対応表を更新する |
| 入力元の型 (`LayoutResult`、`PlacedContainer`、`PlacedShape`、`PlacedEdge`、`ConnectionPoint`、`RoutingMode`、`Node`、`Endpoint`、`RouteRequest`、`RoutingRequest`) の成分や契約 | `RoutingPlanner` の組立 (Javadoc、この文書の契約と処理) | 該当パッケージの試験と `RoutingPlannerTest`。成分を変えたときは契約と処理を更新する |
| 入力元の型 (`EdgeSpec` の `sourceSide` / `targetSide`、`PlacedEdge`、`RoutingPlan.FixedGroup`) と変換元の型 (`FixedRouteValidator.Result`、`EdgeValidation`、`FixedEdge`、`FixedEnd`) の成分や契約 | `FixedGate` の組立 (Javadoc、この文書の契約と処理) | 該当パッケージの試験と `FixedGateTest`。成分を変えたときは契約と処理を更新する |
| 入力元の型 (`RoutingPlan.RoutingGroup` の `request()`、`EdgeRouter` の契約) と変換元の型 (`RoutingResult`、`RouteResult`、`RouteWarning`、`Polyline`) の成分や契約 | `RoutingExecutor` の呼び出しと集約 (Javadoc、この文書の契約と処理) | 該当パッケージの試験と `RoutingExecutorTest`。成分や `EdgeRouter` の契約 (結果の件数・網羅) を変えたときは契約と処理を更新する |

## 契約

公開型・メソッドごとの契約 (引数、null、戻り値の順序、変更可否、例外) は Javadoc が正本である。ここでは、複数の型にまたがる規則と対応表を置く。

### ビルドの入口

`BuildPipeline.run(BuildInput)` は `BuildInput` を受け取り、`BuildResult` を返す。ADR-0022 決定2 の工程 3〜6 (図形配置、FIXED 検査を含む障害物判定、配線、辺ラベル配置) と決定4 (工程ごとにエラーを集約して停止する) をひとつの呼び出しで実行する。状態を持たず、外部ライブラリもファイルも使わない (外部プロセスは `EdgeRouter` の実装が起動する)。Scene の生成、Scene 幾何検査、SVG 出力はしない (結果は Scene 直前で止まる)。

**呼び出すものと呼び出し回数。**

| 工程 | 呼ぶもの | 回数 |
|---|---|---|
| 3 図形配置 | `new LayoutEngine().layout(input.layout())` | 1 回 |
| 4 配線計画 | `RoutingPlanner.plan(new RoutingPlanInput(layout, shapeZ, shapeMargin, edgeZ))` | 1 回 |
| 4 FIXED 検査 | `FixedGate.check(new FixedGateInput(diagramId, plan, input.layout().edges()))` | 1 回 (ERROR があっても全グループを検査してから `proceeds()` が決まる) |
| 5 配線 | `RoutingExecutor.execute(new RoutingExecutionInput(plan, input.router()))` | 1 回 (ルーターは空でない探索グループごとに 1 回。呼び出しの順序と即時中断はグループ実行の契約どおり) |
| 6 辺ラベル配置 | `input.labeler().place(spec)` | ラベル付きの辺 (配置に成功した辺のうち `edgeLabels` にあるもの) ごとに 1 回。辺 ID の辞書順。AUTO・VIA・FIXED を区別しない |
| 集約 | `Diagnostics.sorted(collected)` | 1 回 (最後) |

**停止条件 (ADR-0022 決定4)。** 各工程の診断を `Diagnostics` で変換して集め (収集順は工程の順)、工程が終わるごとに ERROR の有無を判定する。ERROR が 1 件でもあれば次の工程を呼ばない。WARNING だけなら次の工程へ進む。止まってもそれまでの診断は失われない。

| 判定の場所 | 条件 | 呼ばないもの |
|---|---|---|
| 図形配置の直後 | `Diagnostics.hasErrors` (配置診断はすべて LAYOUT の ERROR) | 配線計画、FIXED 検査、ルーター、辺ラベル配置 (配置に成功した要素だけで後続へ進まない。欠けた図形を使う配線検査をしない) |
| FIXED 検査の直後 | `FixedGateResult.proceeds()` が `false` | ルーター、辺ラベル配置 (外部プロセスを起動しない) |
| 配線の直後 | `Diagnostics.hasErrors(routing.diagnostics())` (辺失敗もグラフ全体の失敗も同じ) | 辺ラベル配置 |
| 辺ラベル配置の直後 | `Diagnostics.hasErrors(collected)` (不成立は EDGE_LABEL_LAYOUT の ERROR) | 確定経路と辺ラベルの公開 (Scene へ進まない) |

どの場所で止まっても、返る `BuildResult` の `routes` と `labels` は空である (`BuildResult` の構築時検査が保証する)。`layout` はその時点の配置結果を持つ (図形配置で止まったときは診断つき)。

**確定経路の統合。** FIXED の経路 (`FixedGateResult.routes()`。検査済みの元の点列) と AUTO・VIA の経路 (`RoutingExecutionResult.routes()`。ルーターが返した点列) を辺 ID でまとめる。配置に成功した全辺 (`LayoutResult.edges()`) を過不足なく持ち、辺 ID の辞書順に並べる。FIXED を探索結果の不足として扱わない。点列は変えない (コピーも正規化もしない)。配線計画が配線方式で辺を分割し、各工程が成功時にグループの全辺の経路を返すので、経路が欠けたり両方に現れたりすることはない。起これば配線計画か各工程の契約が壊れているので、黙って公開せず `IllegalStateException` にする。

**辺ラベル配置への渡し方。** ラベル付きの辺を `LayoutResult.edges()` の順 (辺 ID の辞書順) に見て、`BuildInput.edgeLabels()` から辺 ID で `EdgeLabelCondition` を引き、確定経路の点列と組み合わせた `EdgeLabelSpec` (`condition.spec(edgeId, route.points())`) を `EdgeLabeler` に渡す。入力の点列はその辺の確定経路そのものである (FIXED では元の点列、AUTO・VIA ではルーターの経路と同じ `Point` インスタンス)。辺ラベルの条件は配線に影響しない (文字列を変えても `LayoutResult` と配線計画は変わらない)。結果の `warnings()` は WARNING、`failure()` は ERROR に変換する (`Diagnostics.fromEdgeLabelResult`)。配置できた辺 (`label()` が非 null) だけを `labels` に入れる (`EDGE_LABEL_NO_USABLE_SEGMENT` の警告で配置できなかった辺は入らない)。不成立の辺があっても他の辺の配置は続け、検出できる診断をすべて集める。

**辺ラベル配置の境界 (`EdgeLabeler`)。** `EdgeLabelPlacer` は final で状態を持たないため、1 メソッドのインターフェース `EdgeLabeler` (`EdgeLabelResult place(EdgeLabelSpec)`) を通して呼ぶ。本番は `new EdgeLabelPlacer()::place` を渡す。試験は渡された入力を記録して呼び出しの回数・順序・点列を検証したり、不成立や別の辺の結果を返したりする実装に差し替える。境界の実装は null を返さず、渡された辺と同じ辺 ID の結果を返す。破れば呼び出し側 (境界の実装) の誤りとして例外にする (図の内容の不成立は例外ではなく `EdgeLabelResult` の警告・不成立で返る)。

**スレッド安全性。** 状態を持たないので複数スレッドから呼べる。同時に使う `EdgeRouter` と `EdgeLabeler` の実装のスレッド安全性はその実装に従う (`LibavoidEdgeRouter` は `route()` を直列化する。`EdgeLabelPlacer` は状態を持たない)。`LayoutEngine` も状態を持たない。呼び出しは同期・ブロッキング。ビルド全体の期限は設けない (各呼び出しにはルーターの実装のプロセス期限が適用される)。

### ビルドの入力

`BuildInput(diagramId, layout, shapeZ, shapeMargin, edgeZ, edgeLabels, router, labeler)`。diagram が返すはずの解決済みの図のモデルのうち、Scene 直前までに要る情報を既存の型で持つ。原本 (YAML) の形式を模倣した公開のモデルは設けない。diagram が実装されたあとは、解決済みモデルからこの入力を組み立てる変換が application に加わる。入口の形と `BuildPipeline.run` の契約は変わらない。

| 成分 | 内容 | 使う工程 |
|---|---|---|
| `diagramId` | 図の ID。空白でない | FIXED 検査の診断の図 ID |
| `layout` | `LayoutInput`。出現 ID、親参照、座標指定、確定寸法、形状、図形ラベルの条件、辺の両端と配線方式と点列、明示方向。図形配置への入力であり、FIXED 検査の明示方向の有無 (`EdgeSpec.sourceSide()` / `targetSide()` が null か) の正本でもある | 3、4 |
| `shapeZ` | 出現 ID → z (コンテナと図形で 1 つの名前空間) | 4 |
| `shapeMargin` | 出現 ID → 余白 (有限で 0 以上) | 4、5 |
| `edgeZ` | 辺 ID → z (FIXED を含む全辺) | 4、5 |
| `edgeLabels` | 辺 ID → `EdgeLabelCondition` (文字列、フォントサイズ、行高倍率、折返し幅、配置パターン)。ラベルのない辺は含めない | 6 |
| `router` | `EdgeRouter`。`RoutingExecutionInput.router` と同じ契約 | 5 |
| `labeler` | `EdgeLabeler` | 6 |

- **対応付けは ID だけ。**z と余白を `LayoutResult` に複製しない (ADR-0022 決定1)。`shapeZ`・`shapeMargin`・`edgeZ` の欠落は補わない (配置に成功した出現・辺について `RoutingPlanner` が例外にする。0 や既定値で補わない)。配置に失敗した出現・辺の分のエントリは無視される (図形配置の診断で止まる)。
- **`edgeLabels` のキーは `layout.edges()` にある辺 ID。**入力の辺にない辺 ID へのラベルは、どの辺のものか決められないので構築時に `IllegalArgumentException` にする。配置に失敗した辺のラベルは無視される (辺ラベル配置は配置に成功した辺だけを渡す)。
- **明示方向の有無は `layout.edges()` が正本。**解決済みモデルを組む側は、利用者の明示を `sourceSide` / `targetSide` として渡し、未指定なら null を渡す (FIXED 検査のゲートの契約)。
- **`EdgeLabelCondition` の値の検査は `EdgeLabelSpec` と同じ規則** (0 より大きい有限のフォントサイズ・行高倍率・折返し幅 (null でないとき)、null でない文字列とパターン)。入力の時点で拒否する (配線で外部プロセスを起動したあとに例外にならないようにする)。`spec(edgeId, route)` は `EdgeLabelSpec` を作るだけで、点列を変えない。
- **描画専用属性 (色、線種、アイコン) は持たない。**Scene は diagram の解決済みモデルから受け取る (ADR-0022 決定1)。`BuildResult.input()` から出現 ID・辺 ID で照合できる。
- **この型は不変。**写像は不変コピー、`LayoutInput` は不変。`edgeLabels` の列挙順には依存しない (辺ラベル配置は `LayoutResult.edges()` の順に呼ぶ)。

### ビルドの結果

`BuildResult(input, layout, routes, labels, diagnostics)`。不変。

| 成分 | 内容 |
|---|---|
| `input` | ビルドの入力をそのまま参照。元モデルとの対応はここから出現 ID・辺 ID で引く |
| `layout` | 図形配置の結果。図形配置で止まったときは診断つきの配置結果をそのまま持つ (配置に失敗した要素は含まれない) |
| `routes` | 辺 ID → `Polyline`。配置に成功した全辺を過不足なく持ち、辺 ID の辞書順。FIXED は元の点列、AUTO・VIA はルーターの点列そのもの。ERROR があれば空 |
| `labels` | 辺 ID → `PlacedEdgeLabel`。ラベル付きの辺のうち配置できた辺だけ。辺 ID の辞書順。キーはすべて `routes` にある。ERROR があれば空 |
| `diagnostics` | 全工程の診断。表示順に整列済み (最後に `Diagnostics.sorted` を 1 回)。収集順 (工程の順 → 各工程の収集順) とは異なり得る |

- `hasErrors()` は `diagnostics` に ERROR が 1 件でもあれば `true`。独立したフラグとして持たない。`false` でも WARNING はあり得る。
- 構築時の検査。`labels` のキーがすべて `routes` になければならない (ラベルは確定経路の上にだけ置ける)。`diagnostics` に ERROR があるとき `routes` と `labels` は空でなければならない (ERROR があるのに経路やラベルを持つ結果は作れない)。
- `hasErrors()` が `false` でも SVG が生成できることを意味しない (Scene の生成、Scene 幾何検査、SVG 出力は後続の工程)。

### 配線計画の入力

`RoutingPlanInput(LayoutResult layout, Map<String, Integer> shapeZ, Map<String, Double> shapeMargin, Map<String, Integer> edgeZ)`。`RoutingPlanner.plan(RoutingPlanInput)` はこれを受け取り、`RoutingPlan` を返す。ビルドの入口は `BuildInput` の `shapeZ`・`shapeMargin`・`edgeZ` と配置結果からこれを組み立てる。状態を持たず、外部プロセスもファイルも使わない。複数スレッドから呼べる。

- **対応付けは ID だけ。**`shapeZ`・`shapeMargin` のキーは出現 ID (コンテナと図形で 1 つの名前空間。`PlacedContainer.id()`、`PlacedShape.id()`)、`edgeZ` のキーは辺 ID (`PlacedEdge.id()`)。z と余白を `LayoutResult` に複製しない (ADR-0022 決定1)。layout は z を受け取らず、余白を加算しない (ADR-0017 決定5)。
- **配置結果に残ったものだけを対象にする。**`layout.containers()`、`layout.shapes()`、`layout.edges()` に出現 ID・辺 ID で現れるものだけを `Node` や要求にする。写像にあって配置結果にない ID のエントリ (配置で不成立だった要素の分) は無視する。配置結果に残った出現は `shapeZ` と `shapeMargin` の両方に、残った辺は `edgeZ` に、エントリがなければならない。
- **欠落は補わない。**z が欠けていても 0 にせず、余白が欠けていても既定値を当てず、`IllegalArgumentException` にする (文言に ID を含む)。余白は有限で 0 以上 (`Node.margin` と同じ規則)。グループが 0 件 (辺なし) でも全出現を調べる。型の既定値の適用は registry・diagram の責務であり、解決済みモデルに反映されているはずの値をここでは要求する (既定値の策定は未決。[application の概要](overview.md#7-備考))。
- **診断つきの配置結果は受け取らない。**`layout.diagnostics()` が空でなければ `IllegalArgumentException`。配置に失敗した図形を欠いたまま配線を計画しない (ADR-0022 決定4)。止まるかどうかの判断 (配置診断を返して停止する) は呼び出し側のビルド処理が行い、この検査は呼び出し順の誤りを実行時の例外として顕在化させる。
- **重複は呼び出し側の誤り。**`LayoutResult` は ID の一意性を検査しないため、`plan` は出現 ID (コンテナと図形を合わせた名前空間) と辺 ID の重複を `IllegalArgumentException` で拒否する (通常は layout が `DUPLICATE_ID` として除いており、起こらない)。
- **入力は変更しない。**3 つの写像は `RoutingPlanInput` の構築時に不変コピーを持ち、`plan` は `LayoutResult` のリストも写像も変更しない。`LayoutResult` は不変 (配置結果をそのまま参照する)。
- **含めないもの。**明示方向とラベル条件はこの入力に含めない。`RoutingPlanner` はそれらを使わない。FIXED 検査は `FixedGateInput.edgeSpecs` (`BuildInput.layout().edges()`) から明示方向の有無を、辺ラベル配置は `BuildInput.edgeLabels()` から条件を、それぞれ辺 ID で引く。

diagram が未実装の間は、解決済み相当の入力 (`BuildInput`) は呼び出し側が `LayoutInput` と属性の写像から組み立てる。原本形式を模倣した公開モデルは増やさず、試験では `LayoutInput` を解決済みの値から組む (実装前に決めた点と試験結果は [15f の結果書](../../../plans/15f-routing-plan-result.md)、ビルドの入口のそれは [ビルドの入口の結果書](../../../plans/15i-application-flow-result.md))。

### 配線計画の結果と順序

`RoutingPlan(Map<EdgeId, Set<String>> edgeObstacles, List<RoutingGroup> groups, List<FixedGroup> fixedGroups)`。すべて不変。リストと写像は新しい不変のインスタンスで、入力 (`LayoutResult`、`RoutingPlanInput`) のリストや写像と同じインスタンスを返さない。要素のうち不変のレコード (`PlacedEdge`、`Rect` など) は入力と同じインスタンスを参照する。

| 成分 | 内容 | 順序 |
|---|---|---|
| `edgeObstacles` | 辺 ID → 障害物となる出現 ID の集合。FIXED を含む配置結果の全辺について持つ。集合は不変で、空もあり得る | 辺 ID の辞書順に列挙。集合の中は出現 ID の辞書順 |
| `groups` | `RoutingGroup(edgeIds, obstacleIds, request)`。AUTO・VIA の辺を障害物集合の完全一致でまとめたもの。1 グループが `EdgeRouter.route` の 1 回の呼び出しに当たる (ADR-0021 決定1)。自動配線の対象がなければ空 | グループ間は最小辺 ID の辞書順。`edgeIds` は辞書順で、`request().edges()` の辺 ID と同じ順序。`obstacleIds` は出現 ID の辞書順に列挙 |
| `fixedGroups` | `FixedGroup(edgeIds, edges, obstacleIds, nodes)`。FIXED の辺を同じ集合ごとにまとめ、検査 (`FixedRouteValidator.Request` はグループ単位に作る) に渡すデータを持つ。`edges` は配置結果の `PlacedEdge` (両端の接続点と絶対点列はそのまま)。FIXED がなければ空 | グループ間は最小辺 ID の辞書順。`edgeIds` と `edges` は辞書順。`obstacleIds` は出現 ID の辞書順に列挙 |

- 辞書順は `String.compareTo` (UTF-16 コード単位)。グループ専用の ID は設けず、グループは `edgeIds` の先頭 (最小辺 ID) で識別する (ADR-0023 決定2)。ルーター内部の探索順は規定しない。
- 障害物 ID の集合 (`edgeObstacles` の値、`obstacleIds`) は、`LinkedHashSet` を複製した変更不可の集合で持ち、列挙順を出現 ID の辞書順に固定する。`Set.copyOf` と `Set.of` は列挙順を保証しない (JVM の起動ごとに変わり得る) ので、順序が意味を持つこれらの成分には使わない。
- 入力の列挙順 (`LayoutResult` のリストの並び、写像の格納順) に結果は依存しない。同じ入力から同じ `RoutingPlan` になる (record の等価で比較できる)。
- `RoutingGroup.request()` は `RoutingRequest(nodes, edges, fixedRoutes = 空)`。`fixedRoutes` は常に空で、FIXED の辺 ID は `edges` にも `nodes` にも現れない (ADR-0020 決定2)。
- `RoutingGroup.nodes()` は `request().nodes()` と同じリスト。`FixedGroup.nodes()` と同じ規則で作る。

**`nodes` の規則 (探索グループも FIXED のグループも同じ)。**

| 出現 | `nodes` に入れるか | `obstacle` | 理由 |
|---|---|---|---|
| 障害物となる出現 (グループの辺について `shape.z > flow.z`。集合が同じなのでグループ内のどの辺でも同じ判定になる) | 入れる | `true` | 禁止領域を作る (ADR-0020 決定3) |
| 端点になる出現のうち通過可能なもの (`shape.z ≤ flow.z`。等しい場合を含む。Pool など) | 入れる | `false` | 端点の解決と接続点の検査は全 `Node` で行う (ADR-0020 決定1・3)。z を理由に接続を拒まない |
| 端点にならない出現で通過可能なもの | 入れる | `false` | routing は端点にならない false のノードの本体も余白も使わない ([配線の入出力と公開契約](../routing/contract.md#図形-node)、[ELK Libavoid との接続](../routing/libavoid.md#接続点の仮想要素-endpointdummy))。除外すると「このグループのどの辺の端点か」を別に判定することになり、グループごとに `nodes` の集合が変わる。入れても配線結果は変わらない |
| ラベル (見出しを含む) | 入れない | — | 障害物候補から外す (ADR-0019 決定1)。`PlacedLabel` は参照しない |
| 辺 (FIXED を含む) | 入れない | — | 辺を他の辺の障害物にしない (ADR-0020 決定2) |

- `nodes` は配置結果の全出現 (コンテナと図形) を出現 ID の辞書順に並べたもので、グループが違っても**並びと本体・余白は同じで、`obstacle` だけが違う**。空集合のグループではすべて `false`。
- 本体 `body` は `PlacedContainer.bounds()` / `PlacedShape.bounds()` そのもの、余白 `margin` は `shapeMargin` の値そのもの。加算も丸めもしない (呼び出し側は余白を矩形に加算しない。[配線の入出力と公開契約](../routing/contract.md#図形-node))。`false` の出現も余白は検証して保持する (routing は使わない)。
- グループごとに新しい `Node` インスタンスを作る。同じ出現でもグループが違えば `obstacle` が違い得るため (共通例 P1 の注釈 N は 1組目で `false`、2組目で `true`)、インスタンスをグループ間で使い回さない。
- `FixedRouteValidator.Request.nodes` の「診断の図形 ID はこの順で並ぶ」は true のノード (禁止領域) についてだけなので、false の出現を含めても FIXED 検査の診断の並びは変わらない ([FIXED の配線前検査](../validation/fixed.md#契約))。

### FIXED 検査のゲート

`FixedGate.check(FixedGateInput)` は `FixedGateInput(diagramId, plan, edgeSpecs)` を受け取り、`FixedGateResult(diagnostics, routes)` を返す。状態を持たず、外部プロセスもファイルも使わない。複数スレッドから呼べる。ビルドの入口 (`BuildPipeline`) が配線計画の直後に呼ぶ。ADR-0022 決定2 の工程 4 のうち FIXED の検査と、決定4 の「FIXED の形式や明示方向にエラーがある → FIXED 検査を終えて停止する」「侵入の警告のみ → 指定経路を維持して続行する」を実装する。探索 (`EdgeRouter.route`) は呼ばない。止まるかどうかの制御 (ゲートの結果を見て探索を呼ぶか) はビルドの入口が行う。

**入力。**

- `diagramId` は空白でない。検査の診断の図 ID に使う。
- `plan` は `RoutingPlanner.plan` の結果。`fixedGroups()` だけを使う (探索グループは見ない)。
- `edgeSpecs` は layout へ渡した辺の配置指定 (`LayoutInput.edges()`) と同じリスト。**明示方向の有無の対応付けは辺 ID で行う。** `FixedGroup` の `PlacedEdge` は両端の接続点と絶対点列を持つが、利用者が接続方向を明示したかどうかは持たない (layout は解決済みの向きだけを返す)。FIXED の辺と同じ ID の `EdgeSpec` の `sourceSide()` / `targetSide()` が null かどうかで明示の有無を決める。解決済みモデル (diagram) が実装されたあとも、layout とこのゲートが同じ `EdgeSpec` を参照する。
- FIXED の辺ごとに同じ ID の `EdgeSpec` がなければならない。欠けていれば `IllegalArgumentException` (未指定として補わない)。FIXED でない辺 (AUTO・VIA) の指定や配置結果に残っていない辺の指定は無視する。
- `EdgeSpec` の接続元・接続先・配線方式は配置結果の辺と一致すること。違えば `IllegalArgumentException` (別の辺の明示方向を渡さない)。配置結果の辺はその `EdgeSpec` から layout が作ったものなので、通常は起こらない。
- `edgeSpecs` は不変コピー。入力のリストも計画も変更しない。

**経路の組み立て。** 固定経路は `PlacedEdge` の両端の接続点と絶対点列から「始点 (接続元の接続点) → 折れ点 (`points()`) → 終点 (接続先の接続点)」の順に組む。`PlacedEdge.points()` は折れ点だけで始点・終点を含まない (FIXED では全折れ点) ので、接続点の位置を先頭と末尾に 1 回ずつ加える。折れ点の削除・並べ替え・補正をしない。折れ点のない FIXED は 2 点になる。始点・終点は接続点そのものなので、この組み立てでは `FIXED_ROUTE_ENDPOINT_MISMATCH` (固定経路の始点・終点が接続点に一致しない) は起こらない (validation の判定は変えない)。

**端の接続情報 (`FixedEnd`)。** `Endpoint(NodeId(出現 ID), 接続点の位置, 接続点の向き)` は配置で解決した向きをそのまま持つ。明示方向は `EdgeSpec.sourceSide()` / `targetSide()` が非 null なら `FixedEnd.explicit(endpoint, side)`、null なら `FixedEnd.unspecified(endpoint)`。明示方向と解決済みの辺が違っても `Endpoint` を書き換えない (ADR-0010 決定1。角の接続点の判定は検査が行う)。固定点列から期待座標を作ったり、最寄りノードを推定したりしない。

**要求の分け方。** `FixedRouteValidator.Request(diagramId, nodes, edges)` は `FixedGroup` ごとに 1 つ (障害物集合ごと)。異なる集合の FIXED を 1 つの禁止領域表で検査しない (ADR-0020 決定3)。`nodes` は `FixedGroup.nodes()` (true の障害物と false の接続対象を配置結果の全出現分だけ持つ) をそのまま渡す。`edges` は `FixedGroup.edges()` の順 (辺 ID の辞書順) の `FixedEdge`。同じ集合の FIXED は 1 つの要求にまとまるので、禁止領域とノードの表はグループごとに 1 回だけ作られる ([FIXED の配線前検査](../validation/fixed.md#契約))。グループ間は `plan.fixedGroups()` の順 (最小辺 ID の辞書順) に検査する。

**結果。**

| 成分 | 内容 |
|---|---|
| `diagnostics` | すべてのグループの FIXED 検査の診断を `Diagnostics.fromValidation` で変換したもの (phase は `FIXED_VALIDATION`、重大度は引き継ぎ、侵入は WARNING のまま)。並びは収集順 (グループは最小辺 ID 順、その中で辺 ID 順、辺の中で検査の順)。整列はしない (呼び出し側が集約の最後に `Diagnostics.sorted` を 1 回呼ぶ)。FIXED がなければ空 |
| `routes` | 探索へ進めるときの FIXED の確定経路。辺 ID → `Polyline` (始点・折れ点・終点)。点は配置結果の `Point` インスタンスそのまま。並びは辺 ID の辞書順。ERROR があれば空 (確定経路を公開しない)。FIXED がなければ空 |
| `proceeds()` | `diagnostics` に ERROR がなければ `true`。独立したフラグとして持たない |

- ERROR が 1 件でもあれば `proceeds()` は `false` で、探索 (AUTO・VIA の外部プロセス) へ進まない (ADR-0022 決定4)。グループごとに止めず、ERROR がある辺も検査を続けて、検出できる診断をすべて集める。
- 侵入の警告だけなら `proceeds()` は `true` で、指定経路 (元の点列) を変更せず `routes` に入れる (補正・削除・再配線をしない、FIXED を AUTO に変換しない)。
- FIXED がなければ診断は空、`routes` は空、`proceeds()` は `true` (素通り)。FIXED だけの図で検査が成功すれば、探索なしで全 FIXED の経路を `routes` が持つ (後続が辺 ID で AUTO・VIA の結果とまとめる)。

**例外は呼び出し側の誤りだけ。** null、空白の図 ID、FIXED の辺に対応する `EdgeSpec` の欠落・不整合、`EdgeSpec` の ID の重複、計画内で重複する FIXED の辺 ID。図の内容の不成立 (形式、明示方向の矛盾、端点の不成立、禁止領域への侵入) は例外にせず診断で返す。

### グループ実行

`RoutingExecutor.execute(RoutingExecutionInput)` は `RoutingExecutionInput(plan, router)` を受け取り、`RoutingExecutionResult(diagnostics, routes, aborted)` を返す。状態を持たず、ファイルも使わない。外部プロセスは `EdgeRouter` の実装が起動する。ADR-0022 決定2 の工程 5 (AUTO・VIA を障害物集合でまとめ、グループごとに配線する) と、決定4 の「配線グループ全体が失敗した → 即時中断し、後続グループを呼ばない」「辺単位の配線失敗がある → グラフ全体の失敗がない限り残りのグループも実行し、辺ラベル配置の前に停止する」のうち、**グループ内の停止**を実装する。全工程の停止 (ERROR があれば辺ラベル配置へ進まない) はビルドの入口 (`BuildPipeline`) が `Diagnostics.hasErrors` で判断する。FIXED 検査のゲート (`proceeds()`) を通ったあとにビルドの入口から呼ばれる。

**入力。**

- `plan` は `RoutingPlanner.plan` の結果。`groups()` だけを使う (`fixedGroups()` と `edgeObstacles()` は見ない。FIXED の経路は `FixedGateResult.routes()` が別に返す。FIXED を探索結果の不足として扱わない)。
- `router` は呼び出し側が差し替える `EdgeRouter`。実プロセスを使う実装でも、呼ばれた要求と返す応答を記録する偽の実装でもよい (試験は偽のルーターで呼び出しの回数・順序と停止の制御を検証する)。実行器は `EdgeRouter` の実装 (`LibavoidEdgeRouter`) を参照しない。

**呼び出し回数と順序。**

- `plan.groups()` の順 (最小辺 ID の辞書順) に、**空でない要求のグループをそれぞれ 1 回だけ** `router.route(group.request())` に渡す。要求は組み直さずコピーもしない (計画の `RoutingRequest` のインスタンスそのまま)。1 グループが 1 グラフであり、VIA の再探索 (routing の内部で最大 16 起動) はこの呼び出し回数には数えない。
- 要求の `edges` が空のグループは呼ばない (`RoutingPlanner` の結果にはない。手で組んだ計画でも呼び出し回数を「非空のグループの数」に保つ)。探索グループがなければ (FIXED だけ、辺なし) 0 回。
- グループは直列に 1 つずつ実行する。並列には起動しない。

**停止規則 (失敗の単位で決める。ADR-0021 決定2)。**

| グループの応答 | 処理 | 続行 |
|---|---|---|
| `RoutingResult.Failed` (グラフ全体) | それまでの診断を保持し、`Diagnostics.fromRoutingFailure(failed, 要求の辺 ID)` で ERROR 1 件 (targetIds は要求の全辺 ID の昇順) を追加して**即時中断**。後続グループは呼ばない。`kind` (TIMEOUT、EXECUTABLE_MISSING など) で継続可否を分けない | しない (`aborted` = true) |
| `RoutingResult.Completed` | グラフの処理が完了したことを表し、全辺の成功を意味しない。辺ごとの結果を辺 ID で対応付け、`Routed` は経路を集めて警告 (`RouteWarning`) を WARNING に変換、`Failed` は `Diagnostics.fromRouteFailure` で ERROR に変換。`kind` (NO_ROUTE、INVALID_ENDPOINT、UNSATISFIABLE_CONSTRAINT、UNSUPPORTED_CONSTRAINT) で継続可否を分けない | 次のグループへ (`aborted` = false のまま) |

- 全グループが終わったとき (または中断したとき) に ERROR が 1 件でもあれば `routes` は空 (確定経路を公開しない)。成功した辺があっても渡さない (失敗した辺を省いた図や直線で代替した図を後続が作らないようにする)。WARNING だけなら全辺の経路を返す。
- 未実行のグループの辺には診断を作らない。中断前に得た診断 (辺失敗も警告も) は失わない。

**結果。**

| 成分 | 内容 |
|---|---|
| `diagnostics` | ROUTING の診断。並びは収集順 (グループは `groups()` の順、グループ内は要求の辺の順 = 辺 ID の辞書順、辺の中は警告の並び順)。**ルーターの返却順には依らない**。整列はしない (呼び出し側が集約の最後に `Diagnostics.sorted` を 1 回呼ぶ)。不変。`code` は `RouteFailureKind`・`RoutingFailureKind`・`RouteWarningKind` の名前で、文言は routing のものを引き継ぐ |
| `routes` | 探索 (AUTO・VIA) の確定経路。辺 ID → `Polyline` (ルーターが返した点列そのまま。正規化もコピーもしない)。並びは辺 ID の辞書順 (`FixedGateResult.routes()` と同じ)。不変。ERROR があれば空。FIXED と、グラフ全体が失敗したグループの辺は含まない |
| `aborted` | グラフ全体の失敗で後続グループを実行しなかったか。診断だけからは導けない (どちらの失敗も ROUTING の ERROR で、コードを routing の列挙と照合しない限り区別できない。application はコードを解釈しない) ので独立した成分にした。`true` なら診断に ERROR が 1 件以上ある。`false` でも ERROR があり得る (辺失敗だけのとき)。停止の判断には `Diagnostics.hasErrors` を使え、`aborted` は説明のための補助情報である |

**ルーターの応答の契約違反。** `Completed` の結果は位置ではなく辺 ID で対応させる。`EdgeRouter` の契約 ([配線の入出力と公開契約](../routing/contract.md#配線の単位-edgerouter)) は「入力 `edges` の各エッジについて同じ ID の結果をちょうど 1 件、入力と同じ順序で返す」であるが、実行器はこのうち**順序は要求せず**、**網羅 (要求した各辺に結果があること、要求にない辺 ID を含まないこと) と null でないこと**を要求する。破れば `IllegalArgumentException` (文言にグループの先頭の辺 ID と、欠落した辺 ID または要求にない辺 ID の一覧)。要求にない辺と欠落が両方あれば要求にない辺を先に報告する。ルーターが null を返せば `NullPointerException`、投げた例外はそのまま伝える (グラフ全体の失敗に変換しない)。

**期限、並列、リトライ。** 全体の期限は設けない (各呼び出しにはルーターの実装のプロセス期限が適用される。グループ数は辺と障害物集合の数で有限)。並列起動、独自リトライ、失敗した辺の代替経路はしない。

**スレッド安全性。** 状態を持たないので複数スレッドから呼べる。同時に使う `EdgeRouter` の実装のスレッド安全性はその実装に従う (`LibavoidEdgeRouter` は `route()` を直列化する)。

### 変換の対応表

変換は `Diagnostics` に集約する。`code` は発生元の列挙値の名前 (`Enum.name()`) で、application に列挙を複製しない (ADR-0023 決定1)。`message` は変換元の文言を変えずに引き継ぐ。重大度は昇格させない。

| 変換元 | メソッド | phase | severity | code | targetIds | message |
|---|---|---|---|---|---|---|
| layout の `LayoutDiagnostic` (図形配置。`LayoutResult.diagnostics()`) | `fromLayout` | `LAYOUT` | ERROR | `code.name()` | `[subjectId]` | `message()` |
| validation の `Diagnostic` (FIXED の配線前検査) | `fromValidation` | `FIXED_VALIDATION` | `severity()` を引き継ぐ | `code.name()` | `[edgeId]` の後ろに `subjectIds` を元の順で | `message()` |
| routing の `RouteResult.Failed` (辺 1 本の失敗) | `fromRouteFailure` | `ROUTING` | ERROR | `kind.name()` | `[edgeId]` | `reason()` |
| routing の `RouteWarning` (成功した経路の警告) | `fromRouteWarning` | `ROUTING` | WARNING | `kind.name()` | `[edgeId]` | `reason()` |
| routing の `RoutingResult.Failed` (グラフ全体の失敗) | `fromRoutingFailure(failed, requestEdgeIds)` | `ROUTING` | ERROR の 1 件 | `kind.name()` | 要求内の全辺 ID の重複を除いた昇順 | `reason()` |
| layout の `EdgeLabelWarning` (辺ラベル配置の警告。斜線、配置スペース不足、配置可能な線分なし) | `fromEdgeLabelWarning` | `EDGE_LABEL_LAYOUT` | WARNING | `code.name()` | `[edgeId]` | `message()` |
| layout の `LayoutDiagnostic` (`EdgeLabelResult.failure()`。辺ラベル配置の不成立) | `fromEdgeLabelFailure` | `EDGE_LABEL_LAYOUT` | ERROR | `code.name()` | `[subjectId]` (辺 ID) | `message()` |

- `LayoutDiagnostic` は配置の不成立 (該当する要素を結果から除く) を表すため ERROR にする (ADR-0022 決定4: 配置診断を返して停止する)。`LayoutDiagnostic` に severity はない。辺ラベル配置の不成立 (`EdgeLabelResult.failure()`: フォントが読めない、座標を表せない) も同じ意味 (その辺のラベルを結果から除く) なので ERROR にし、Scene へ進まない。phase は図形配置 (`LAYOUT`) と辺ラベル配置 (`EDGE_LABEL_LAYOUT`) で分ける。同じ `LayoutDiagnostic` 型でも `fromLayout` を辺ラベル配置に使わない。
- 辺ラベルの警告は配置した上での注意なので WARNING のまま (`EdgeLabelWarning` は重大度を持たない)。ERROR に昇格しない (ADR-0019 決定3、ADR-0022 決定4)。
- validation の重大度は `Diagnostic.severity()` のまま (禁止領域への侵入 `FIXED_FORBIDDEN_AREA_INTRUSION` は WARNING)。validation の `Severity` から application の `Severity` への写像は default を書かない switch で、validation に値が増えたらコンパイル時に気づく。
- targetIds は対象の ID を先頭に、関連対象を元の順で続ける。対象を特定できなければ空にする。グループ専用の ID、VIA の区間 (`辺ID#n`) と別名 (`~n`)、仮想要素 (`__via__…`) の内部 ID は入れない (ADR-0011 決定7、ADR-0023 決定2・3)。理由の文言が「区間 1」を書いていても、targetIds に加えるのは元の辺 ID だけである。
- `RoutingResult.Failed` は辺 ID を持たないため、失敗した要求に含まれていた全辺 ID を呼び出し側が `List<EdgeId>` で渡す (ADR-0023 決定3)。辺の数だけ同じ失敗を作らない。空を渡せば targetIds は空になる。`RoutingRequest` そのものではなく辺 ID のリストにしたのは、呼び出し側が要求のオブジェクトを持っていなくても使えるようにするためである。辺 ID の一意性は `RoutingRequest` が保証する。
- `fromRoutingResult(result, requestEdgeIds)` は `RoutingResult` 全体を受け持つ。`Completed` は結果の並び順に辺ごとの失敗と警告 (失敗も警告もない辺は診断を生まない)、`Failed` は上の 1 件。
- `fromEdgeLabelResult(result)` は `EdgeLabelResult` 全体を受け持つ。警告を並び順に、次に不成立 (あれば) の 1 件。配置できて警告がなければ診断を生まない。
- リストを受け取る `fromLayout(List)`、`fromValidation(List)` は入力の順序のまま 1 件ずつ変換する。変換は整列しない。整列は集約後に `sorted` を 1 回呼ぶ。
- 入力のリストは変更せず、戻り値のリストは不変で入力と共有しない。入力のリストやその要素が null のときだけ `NullPointerException`。図の内容が不成立でも例外にはしない (診断として返す)。
- `Diagnostic` の図 ID (`diagramId`) と対象の端 (`end`) は `BuildDiagnostic` の成分に持たせない (ADR-0023 決定1 の成分にない。備考)。端は文言に含まれる。

### 共通診断型

- `BuildDiagnostic(severity, phase, code, targetIds, message)`。不変のレコード。`severity`、`phase`、`code`、`targetIds`、`message` が null、`targetIds` に null 要素、`code` か `message` が空白なら構築時に拒否する。`targetIds` は不変コピー。
- `Severity { ERROR, WARNING }`。INFO はない。
- `Phase` の宣言順 `REGISTRY, DIAGRAM, LAYOUT, FIXED_VALIDATION, ROUTING, EDGE_LABEL_LAYOUT, SCENE, GEOMETRY_VALIDATION, RENDER, OUTPUT` が SVG 生成の工程順 (ADR-0022 決定2)。整列は宣言順 (`ordinal`) で比較するので、定数を並べ替えたり間に挟んだりしない。

## 処理

### ビルドの処理順

`BuildPipeline.run` の処理順。手順 2・4・6 の「ERROR があれば返す」は「成功した要素だけで後続へ進まない」ため、手順 5 の `proceeds()` の判定は「FIXED の ERROR で外部プロセスを起動しない」ため、手順 7 の経路の過不足の検査は「辺を欠いた確定経路を公開しない」ためのものなので省かない。

| 手順 | 処理 | 根拠 |
|---:|---|---|
| 1 | `new LayoutEngine().layout(input.layout())` を呼ぶ。返った配置診断をすべて `Diagnostics.fromLayout(List)` で変換して集める | ADR-0022 決定2 の工程 3。変換は application に集約 (ADR-0023 決定1) |
| 2 | 集めた診断に ERROR が 1 件でもあれば、経路とラベルを空にして手順 9 へ行く (配線計画以降を呼ばない) | ADR-0022 決定4 (配置診断を返して停止する。欠けた図形を使う配線検査は行わない) |
| 3 | `RoutingPlanner.plan(new RoutingPlanInput(layout, shapeZ, shapeMargin, edgeZ))` で配線計画を組み、`FixedGate.check(new FixedGateInput(diagramId, plan, input.layout().edges()))` で FIXED を検査する。ゲートの診断を集める | ADR-0022 決定2 の工程 4。明示方向の有無は layout へ渡した `EdgeSpec` から辺 ID で引く |
| 4 | `FixedGateResult.proceeds()` が `false` なら (FIXED に ERROR がある)、経路とラベルを空にして手順 9 へ行く (ルーターを呼ばない) | ADR-0022 決定4 (FIXED 検査を終えて停止する。AUTO・VIA の外部プロセスは起動しない) |
| 5 | `RoutingExecutor.execute(new RoutingExecutionInput(plan, router))` を呼び、診断を集める。`RoutingExecutor` がグラフ全体の失敗で即時中断する | ADR-0022 決定2 の工程 5、ADR-0021 決定2 |
| 6 | 配線の診断に ERROR が 1 件でもあれば、経路とラベルを空にして手順 9 へ行く (辺ラベル配置を呼ばない) | ADR-0022 決定4 (辺単位の配線失敗があれば辺ラベル配置の前に停止する) |
| 7 | `FixedGateResult.routes()` と `RoutingExecutionResult.routes()` を辺 ID でまとめる。`LayoutResult.edges()` の各辺について、どちらかにだけ経路があることを確かめ、両方にもどちらにもなければ `IllegalStateException` | ADR-0022 決定2 の工程 6 (配線結果と検査済み FIXED を辺 ID でまとめる)。FIXED を探索結果の不足として扱わない (ADR-0020 決定2)。辺を欠いた経路や二重に登録された経路を公開しない |
| 8 | `LayoutResult.edges()` の順 (辺 ID の辞書順) に、`edgeLabels` にある辺ごとに `EdgeLabelCondition.spec(edgeId, route.points())` を作って `labeler.place` に渡す。null や別の辺 ID の結果は例外。`Diagnostics.fromEdgeLabelResult` で変換して集め、`label()` が非 null なら `labels` に入れる | ADR-0022 決定3 (確定した経路に辺ラベルを配置。配線後に図形配置をやり直さない)、ADR-0019 決定1。不成立の辺があっても他の辺も配置し、検出できる診断を集める |
| 9 | 手順 8 のあとに集めた診断に ERROR が 1 件でもあれば、経路とラベルを空にする。全診断を `Diagnostics.sorted` で 1 回整列して `BuildResult` を返す | ADR-0022 決定4 (ERROR があれば次工程へ進まない。途中で停止しても診断は保持)、ADR-0021 決定2 (不完全な図を出力しない)、ADR-0023 決定4 (整列は最後に 1 回) |

```mermaid
flowchart TD
    A["BuildInput"] --> B["LayoutEngine.layout<br/>配置診断を fromLayout で集める"]
    B --> C{"ERROR がある？"}
    C -->|ある| Z["経路とラベルは空<br/>診断を整列して返す"]
    C -->|ない| D["RoutingPlanner.plan<br/>FixedGate.check (edgeSpecs は input.layout().edges())<br/>診断を集める"]
    D --> E{"proceeds() ？"}
    E -->|false| Z
    E -->|true| F["RoutingExecutor.execute (plan, router)<br/>診断を集める"]
    F --> G{"ERROR がある？"}
    G -->|ある| Z
    G -->|ない| H["FIXED の経路と AUTO・VIA の経路を辺 ID でまとめる<br/>(配置済みの全辺を過不足なく。でなければ IllegalStateException)"]
    H --> I["ラベル付きの辺を辺 ID 順に labeler.place(spec)<br/>確定経路の点列を渡す。警告と不成立を集める"]
    I --> J{"ERROR がある？"}
    J -->|ある| Z
    J -->|ない| Y["routes と labels を公開<br/>診断を整列して返す"]
    Z --> R["BuildResult"]
    Y --> R
```

共通例 ([実装計画・共通例](../../../plans/14-15-implementation-plan.md) の P1・P2。プロセスなしの `BuildPipelineTest` で、図形配置は本物の `LayoutEngine`、配線は偽のルーター、辺ラベル配置は本物の `EdgeLabelPlacer` を包む記録する境界により再現)。

| 図・条件 | 呼び出し | 結果 |
|---|---|---|
| P1 に図形 X (親不明) と Y (寸法 0) を加える | ルーター 0 回、辺ラベル配置 0 回 | 診断は LAYOUT の ERROR 2 件 (`UNKNOWN_PARENT` [X]、`INVALID_SIZE` [Y])。経路とラベルは空 |
| P1 の flow-002 の接続元で `SOUTH` を明示 (経路は右上へ出る) | ルーター 0 回、辺ラベル配置 0 回 | 診断は `FIXED_DIRECTION_MISMATCH` [flow-002] (ERROR) と `FIXED_FORBIDDEN_AREA_INTRUSION` [flow-002, T] (WARNING)。経路とラベルは空 |
| P1。flow-002 は注釈 N を横切り、flow-004 はルーターが `REVISIT` を警告し、flow-003 のラベルは終点側 10 px の線分に置く | ルーター 2 回、辺ラベル配置 4 回 | 診断は WARNING 4 件 (整列後: `FIXED_FORBIDDEN_AREA_INTRUSION` [flow-002, N]、`REVISIT` [flow-004]、`EDGE_LABEL_DIAGONAL_SEGMENT` [flow-002]、`EDGE_LABEL_INSUFFICIENT_SPACE` [flow-003])。経路 4 辺とラベル 4 辺を公開 |
| P2。要求 1 は flow-004 だけ `NO_ROUTE`、要求 2 は `TIMEOUT` | ルーター 2 回、辺ラベル配置 0 回 | 整列後の診断は `TIMEOUT` [flow-003, flow-005]、`NO_ROUTE` [flow-004]、`REVISIT` [flow-001]。経路とラベルは空 |
| P1。すべて成功、4 辺にラベル | ルーター 2 回、辺ラベル配置 4 回 (flow-001〜004 の順) | 診断は `EDGE_LABEL_DIAGONAL_SEGMENT` [flow-002] の WARNING だけ (折れ点 (400, 180) の斜線)。経路 4 辺 (flow-002 は元の点列、ほかはルーターの経路) とラベル 4 辺を公開 |

P1 の図形を `LayoutInput` から組むと、未指定の接続方向は layout が決める (T から出る辺は T.EAST (100, 230)、U に入る辺は U.WEST (700, 230)、P に入る辺は P.WEST (200, 250))。配線計画のグループと FIXED のグループは配線計画の処理順の表と同じになる。

### 障害物判定とグループ化の処理順

`RoutingPlanner.plan` の処理順。手順 2・3 の並べ替えと手順 7 のグループ間の並べ替えは、結果が入力の列挙順に依らないためのものなので省かない。

| 手順 | 処理 | 根拠 |
|---:|---|---|
| 1 | `layout.diagnostics()` が空であることを確かめる。空でなければ `IllegalArgumentException` (文言に件数と先頭 3 件の `display()`) | ADR-0022 決定4 |
| 2 | `layout.containers()` と `layout.shapes()` を同じ名前空間の出現として集める。出現 ID が重複すれば `IllegalArgumentException`。各出現の z を `shapeZ` から、余白を `shapeMargin` から引き、欠けていれば `IllegalArgumentException` (0 や既定値で補わない)。余白が有限でないか負なら `IllegalArgumentException`。出現 ID の辞書順に並べる。ラベル (`PlacedShape.label()`) は見ない | ADR-0018 決定2、ADR-0019 決定1 |
| 3 | `layout.edges()` を辺 ID の辞書順に並べる (重複すれば `IllegalArgumentException`)。辺ごとに `edgeZ` から z を引き (欠けていれば `IllegalArgumentException`)、手順 2 の出現のうち `shape.z > flow.z` であるものの ID を辞書順に並べたリスト (障害物集合) を作り、`edgeObstacles` に入れる。FIXED を含む全辺を扱う | ADR-0018 決定1、ADR-0020 決定1 (接続元・接続先も例外にしない)、決定3 (FIXED の検査も同じ選別規則) |
| 4 | 配線方式で振り分ける。AUTO・VIA は障害物集合 (辞書順リスト) をキーに 1 つの表に、FIXED は別の表に同じキーでまとめる。集合が完全に一致する辺だけが同じグループになる (z の値・端点・件数は見ない)。空集合も 1 グループ | ADR-0021 決定1、ADR-0020 決定2 |
| 5 | 各グループについて、手順 2 の全出現を `Node` にする。`id` は出現 ID、本体と余白は手順 2 の値そのまま、`obstacle` は「その出現の ID がこのグループの集合にあるか」。グループごとに新しい `Node` を作る | ADR-0020 決定3、ADR-0017 決定5 |
| 6 | 探索グループは、グループ内の各辺を `RouteRequest(new EdgeId(辺 ID), 接続元, 接続先, PlacedEdge.points())` にする。接続点は `Endpoint(new NodeId(sourceId / targetId), ConnectionPoint.point(), ConnectionPoint.side())`。`RoutingRequest(nodes, edges, 空の fixedRoutes)` を作る。FIXED のグループは `FixedGroup(edgeIds, edges (PlacedEdge の並び), 集合, nodes)` にする | ADR-0012 決定1 (`viaPoints` が空なら AUTO、空でなければ VIA)、ADR-0020 決定2 |
| 7 | 探索グループと FIXED のグループをそれぞれ、最小辺 ID (`edgeIds` の先頭) の辞書順に並べる | ADR-0023 決定2 |

```mermaid
flowchart TD
    A["RoutingPlanInput"] --> B{"配置結果に診断がある？"}
    B -->|ある| X["IllegalArgumentException"]
    B -->|ない| C["出現を集める (z・余白を引き、ID 順に)"]
    C --> D["辺を ID 順に並べ、辺ごとの障害物集合を作る"]
    D --> E{"配線方式"}
    E -->|AUTO / VIA| F["集合をキーに探索グループへ"]
    E -->|FIXED| G["集合をキーに FIXED のグループへ"]
    F --> H["Node と RoutingRequest を作る"]
    G --> I["Node と FixedGroup を作る"]
    H --> J["最小辺 ID 順に並べる"]
    I --> J
    J --> K["RoutingPlan"]
```

共通例 ([実装計画・共通例](../../../plans/14-15-implementation-plan.md) の P1。Pool P (コンテナ、z = −100)、注釈 N (−15、端点にならない)、Task T と U (ともに 0))。

| 辺 | 方式 | z | 障害物集合 | 行き先 |
|---|---|---:|---|---|
| flow-001 | AUTO | −10 | {T, U} | 1組目 |
| flow-002 | FIXED | −20 | {N, T, U} | FIXED のグループ (検査のみ) |
| flow-003 | AUTO | −20 | {N, T, U} | 2組目 |
| flow-004 | VIA | −15 | {T, U} (N と z が等しいので通過可能) | 1組目 |

`groups` は `[flow-001, flow-004]` ({T, U})、`[flow-003]` ({N, T, U}) の 2 つ、`fixedGroups` は `[flow-002]` の 1 つ。各グループの `nodes` は N、P、T、U の順で、1組目は N = false、P = false、T = true、U = true、2組目と FIXED のグループは N = true、P = false、T = true、U = true。手計算の根拠は [14a の結果書](../../../plans/14a-contracts-result.md) §4。

### FIXED 検査のゲートの処理順

`FixedGate.check` の処理順。手順 4 でグループごとに要求を作ることと、手順 6 で全グループを検査し終えてから判定することが、それぞれ「異なる集合を 1 つの禁止領域表で検査しない」と「検出できる診断をすべて集める」のためのものなので省かない。

| 手順 | 処理 | 根拠 |
|---:|---|---|
| 1 | `edgeSpecs` を辺 ID で引ける表にする (重複する ID は `IllegalArgumentException`) | 呼び出し側の誤りを先に顕在化させる |
| 2 | `plan.fixedGroups()` を順に (最小辺 ID の辞書順)、各グループの `edges()` を順に (辺 ID の辞書順) 見る。辺 ID が既に出ていれば `IllegalArgumentException`。辺 ID で `EdgeSpec` を引き、欠けていれば、また接続元・接続先・配線方式が違えば `IllegalArgumentException` | 明示方向の有無は辺 ID で対応付ける。欠落を未指定で補わない |
| 3 | 経路を「始点 → 折れ点 → 終点」に組み、両端を `FixedEnd` (解決済みの向きの `Endpoint` と、`EdgeSpec` の side の有無) にして `FixedEdge` を作る。点は削除・並べ替え・補正しない。端点を二重に挿入しない | ADR-0009 決定1・10、ADR-0010 決定1 |
| 4 | グループごとに `Request(diagramId, group.nodes(), edges)` を作る。`nodes` は `FixedGroup.nodes()` そのまま | ADR-0020 決定3 (異なる集合を 1 つの禁止領域表で検査しない)。同じ集合は要求単位の準備 (禁止領域とノードの表) を使い回す |
| 5 | 各グループを `FixedRouteValidator.validate` で検査し、`result.diagnostics()` を `Diagnostics.fromValidation` で変換して集める。`result.edgeValidations()` の各辺の経路を辺 ID で集める | ADR-0023 決定1 (変換は application に集約)。ERROR がある辺も止めず検査する (ADR-0009 決定4) |
| 6 | 集めた診断に ERROR があれば `routes` を空にして返す。なければ集めた経路を辺 ID の辞書順で返す。`proceeds()` は診断から導く | ADR-0022 決定4 (FIXED 検査を終えて停止する。侵入の警告のみなら指定経路を維持して続行する) |

```mermaid
flowchart TD
    A["FixedGateInput (図 ID、RoutingPlan、EdgeSpec)"] --> B{"FIXED のグループはある？"}
    B -->|ない| Z["診断なし、経路なし、proceeds = true"]
    B -->|ある| C["グループを順に (最小辺 ID 順)"]
    C --> D["辺を順に (辺 ID 順)。EdgeSpec を辺 ID で引く<br/>(欠落・不整合・重複は例外)"]
    D --> E["経路 = 始点 → 折れ点 → 終点<br/>FixedEnd = 解決済みの向き + 明示方向の有無"]
    E --> F["Request(diagramId, group.nodes(), edges)<br/>→ FixedRouteValidator.validate"]
    F --> G["診断を fromValidation で変換して集める<br/>経路を辺 ID で集める"]
    G --> H{"次のグループ？"}
    H -->|ある| C
    H -->|ない| I{"ERROR がある？"}
    I -->|ある| X["proceeds = false。経路は空 (探索を呼ばない)"]
    I -->|ない| Y["proceeds = true。経路 (元の点列) を辺 ID 順に返す"]
```

共通例 P1 (上の表の続き)。flow-002 (FIXED、z = −20) のグループは {N, T, U}。`Request` の `nodes` は N = true、P = false、T = true、U = true (配線計画の FIXED のグループと同じ)。経路は T.EAST (100, 230) → (400, 180) → U.WEST (700, 230) の 3 点 (折れ点 1 つに接続点を前後に 1 回ずつ)、両端は未指定 (解決済みの EAST / WEST)。検査の結果は診断なしで、`routes` は {flow-002 → 3 点}、`proceeds()` は `true`。

### グループ実行の処理順

`RoutingExecutor.execute` の処理順。手順 2 (空の要求は呼ばない)、手順 4 (全体失敗でループを抜ける)、手順 5・6 (辺 ID での対応付けと、要求の辺の順での収集) は、それぞれ「呼び出し回数 = 非空のグループの数」「即時中断」「ルーターの返却順への非依存」のためのものなので省かない。

| 手順 | 処理 | 根拠 |
|---:|---|---|
| 1 | `plan.groups()` を順に (最小辺 ID の辞書順) 見る。要求の `edges` が空のグループは飛ばす (呼び出し回数に数えない) | ADR-0023 決定2 (実行順)。`EdgeRouter` の契約も空の要求では起動しない |
| 2 | `router.route(group.request())` を呼ぶ。要求は計画のインスタンスそのまま。null なら `NullPointerException`、ルーターが投げた例外はそのまま伝える | 1 グループを 1 グラフとして呼ぶ (ADR-0021 決定1)。ルーターは差し替え可能 |
| 3 | 応答が `Failed` (グラフ全体) なら、`Diagnostics.fromRoutingFailure(failed, 要求の辺 ID)` で ERROR 1 件を追加し、`aborted = true` としてループを抜ける (後続グループは呼ばない)。それまでの診断はそのまま | ADR-0021 決定2、ADR-0023 決定3。原因別に分けない |
| 4 | 応答が `Completed` なら、結果を辺 ID で引ける表にする。要求にない辺 ID があれば、また要求した辺の結果が欠けていれば `IllegalArgumentException` (ルーターの契約違反)。この検査を収集より先に行う | 辺を黙って省いた経路を公開しない ([配線の入出力と公開契約](../routing/contract.md#結果-routingresultrouteresult) の「応答にエッジが欠落していても成功扱いにしない」) |
| 5 | 要求の `edges()` の順に各辺の結果を表から引く。`Failed` は `Diagnostics.fromRouteFailure` (ERROR 1 件、`[edgeId]`)。`Routed` は `routes` に経路を入れ (ルーターの `Polyline` そのまま)、`warnings()` の並び順に `Diagnostics.fromRouteWarning` (WARNING) | 収集順をルーターの返却順でなく要求の順 (辺 ID 辞書順) に固定。変換は application に集約 (ADR-0023 決定1) |
| 6 | 全グループが終わったら (または手順 3 で抜けたら)、`Diagnostics.hasErrors(diagnostics)` が true なら `routes` を空にして `RoutingExecutionResult(diagnostics, routes, aborted)` を返す。整列はしない | ADR-0021 決定2 (配線失敗が 1 件でもあれば不完全な図を出力しない)。整列は集約の最後に 1 回 |

```mermaid
flowchart TD
    A["RoutingExecutionInput (RoutingPlan, EdgeRouter)"] --> B{"次の探索グループ？"}
    B -->|ある| C{"要求の edges が空？"}
    C -->|空| B
    C -->|非空| D["router.route(group.request())<br/>(計画の要求をそのまま。null は例外、例外は伝える)"]
    D --> E{"応答"}
    E -->|Failed (グラフ全体)| F["fromRoutingFailure で ERROR 1 件を追加<br/>aborted = true (後続は呼ばない)"]
    E -->|Completed| G["結果を辺 ID で引ける表にする<br/>(要求にない辺・欠落があれば例外)"]
    G --> H["要求の辺の順に:<br/>Failed → ERROR、Routed → 経路と警告 (WARNING)"]
    H --> B
    F --> I{"ERROR が 1 件でもある？"}
    B -->|ない| I
    I -->|ある| X["routes は空 (確定経路を公開しない)"]
    I -->|ない| Y["routes = AUTO・VIA の全経路 (辺 ID 順)"]
    X --> Z["RoutingExecutionResult (診断は収集順。整列は呼び出し側)"]
    Y --> Z
```

共通例 ([実装計画・共通例](../../../plans/14-15-implementation-plan.md) の P2。プロセスなしの `RoutingExecutorTest` で偽のルーターにより再現)。P1 の図形に flow-005 (AUTO、z = −20) と flow-006・flow-007 (AUTO、z = 10。すべて通過可能) を加えると、探索グループは要求 1 [flow-001, flow-004] ({T, U})、要求 2 [flow-003, flow-005] ({N, T, U})、要求 3 [flow-006, flow-007] (空集合) で、flow-002 は FIXED のグループ (呼び出しに関係しない)。

| 実行順 | 要求に含める辺 ID | 偽のルーターの応答 | 集めるもの |
|---:|---|---|---|
| 1 | flow-001、flow-004 | `Completed` ([Routed(flow-001, 警告 REVISIT 1 件), Failed(flow-004, NO_ROUTE)]) | WARNING REVISIT [flow-001]、ERROR NO_ROUTE [flow-004]。flow-001 の経路は集めるが公開されない |
| 2 | flow-003、flow-005 | `Failed(TIMEOUT)` | ERROR TIMEOUT [flow-003, flow-005]。`aborted = true` で中断 |
| 3 | flow-006、flow-007 | (呼ばれない) | なし |

呼び出しは 2 回。`diagnostics` は収集順で [REVISIT (WARNING), NO_ROUTE (ERROR), TIMEOUT (ERROR)] の 3 件、`Diagnostics.sorted` で [TIMEOUT [flow-003, flow-005], NO_ROUTE [flow-004], REVISIT [flow-001]] になる (targetIds の先頭同士で flow-003 < flow-004)。`routes` は空。未実行の flow-006・flow-007 と FIXED の flow-002 は診断にも経路にも現れない。

### 整列の比較順

`Diagnostics.DISPLAY_ORDER` は次の優先順位で比較し、すべて等しければ 0 (同一の診断) を返す (ADR-0023 決定4)。

| 優先順位 | 比較項目 | 規則 | 実装 |
|---:|---|---|---|
| 1 | severity | ERROR、WARNING | 列挙の宣言順 |
| 2 | phase | 宣言順 (工程順)。アルファベット順ではない (`ROUTING` は `OUTPUT` より先) | 列挙の宣言順 |
| 3 | targetIds | 先頭から辞書順 (`String.compareTo`)。共通部分がすべて同じなら短い方を先。空はどのリストより先 | `compareTargetIds` |
| 4 | code | 辞書順 | `String.compareTo` |
| 5 | message | 辞書順 | `String.compareTo` |

- 第 5 項目まで比較するのは、`List.sort` が安定であることに入力順を任せないためである。実行時に収集した順序が違っても (例: 変換の入力を逆順にしても) 同じ表示順になる。すべての成分が等しい診断どうしは区別できないが、並び方が問題にならない。同一の診断は 1 つにまとめない。
- 並べ替えるのは診断どうしの順序だけである。1 件の診断の targetIds の内部の並び (先頭が対象、残りは関連対象の元の順) は変えない。
- `sorted` は入力をコピーして整列し、不変のリストを返す。入力は変更しない。

### 配線結果の変換

`fromRoutingResult(result, requestEdgeIds)` の分岐。ADR-0021 決定2 の失敗の単位に従う。

| `result` | 変換 |
|---|---|
| `RoutingResult.Completed` | `results()` の並び順に各 `RouteResult` を見る。`Failed` は辺 1 本の失敗 (ERROR 1 件、targetIds は `[edgeId]`)。`Routed` は `warnings()` の並び順に各警告 (WARNING 1 件、targetIds は `[edgeId]`)。警告のない `Routed` は何も生まない |
| `RoutingResult.Failed` | グラフ全体の失敗 1 件 (ERROR、targetIds は `requestEdgeIds` の重複を除いた昇順) |

`RoutingExecutor` は `Completed` をこのメソッドでまとめて変換せず、要求の `edges()` の順に辺の結果を引いて `fromRouteFailure` / `fromRouteWarning` を個別に呼ぶ (経路も同じ巡回で集めるため。並びがルーターの返却順に依らない)。`Failed` は `fromRoutingFailure(failed, 要求の辺 ID)` を呼ぶ。変換の内容 (phase、severity、code、targetIds、message) はこの表と同じである。

共通例 ([実装計画・共通例](../../../plans/14-15-implementation-plan.md) の P2)。要求 1 [flow-001, flow-004] は flow-004 だけ `NO_ROUTE`、要求 2 [flow-003, flow-005] は `TIMEOUT`、要求 3 [flow-006, flow-007] は未実行なら、呼び出しは 2 回、ERROR は `TIMEOUT` (対象 flow-003、flow-005)、`NO_ROUTE` (対象 flow-004) の順に計 2 件。先行する WARNING は保持する。辺ラベル配置は開始しない。

## 守る条件

処理を変更しても守る条件と、守らないと起きること。

| 条件 | 守らないと起きること |
|---|---|
| 工程ごとに検出できる診断をすべて集めてから ERROR の有無を判定し、ERROR が 1 件でもあれば次の工程を呼ばない。配置に成功した要素だけで後続へ進まない | 欠けた図形を使う配線検査で接続する辺ごとに派生した失敗が返り、原因が分かりにくくなる (ADR-0022 背景・決定4)。最初の ERROR で止めると作図者が一度に直せない |
| FIXED 検査のあとは `FixedGateResult.proceeds()` (FIXED の診断の ERROR) で止め、ルーターを呼ばない | FIXED の形式・明示方向の ERROR なのに外部プロセスを起動し、出力できないことが確定した後の不要な起動になる (ADR-0022 決定4) |
| 配線の診断に ERROR があれば辺ラベル配置を呼ばない。辺失敗もグラフ全体の失敗も同じ扱いにする | 失敗した辺のない経路にラベルを置き、後続が不完全な図を作る (ADR-0021 決定2、ADR-0022 決定4) |
| 辺ラベルの不成立 (`EdgeLabelResult.failure()`) は ERROR にし、経路とラベルを公開しない。警告 (`EdgeLabelWarning`) は WARNING のままで公開する | 不成立を WARNING にするとラベルの欠けた図が出力される (ADR-0016 決定8)。警告を ERROR にすると配置スペース不足や斜線で停止する (ADR-0019 決定3、ADR-0022 決定4) |
| どの場所で止まっても `routes` と `labels` は空にする。整列は最後に `Diagnostics.sorted` で 1 回だけ | 失敗した辺を省いた図や直線で代替した図が出力される (ADR-0021 決定2)。工程ごとに整列すると規則が分散し、収集順が `List.sort` の安定性に依るようになる (ADR-0023 決定4) |
| 確定経路は FIXED (`FixedGateResult.routes()`) と AUTO・VIA (`RoutingExecutionResult.routes()`) を辺 ID でまとめ、配置に成功した全辺を過不足なく持つ。FIXED を探索結果の不足として扱わない。点列を変えない | FIXED の辺が「経路がない」として失敗し、探索せずに済む図で止まる (ADR-0020 決定2)。辺を欠いた経路や二重に登録された経路が「成功」として公開される。点列を変えると FIXED の「固定経路」という指定の意味がなくなる (ADR-0009 決定1) |
| 辺ラベルは全辺の経路が確定したあとに、ラベル付きの辺 (AUTO・VIA・FIXED のいずれも) を辺 ID 順に 1 回ずつ、その辺の確定経路の点列で `EdgeLabeler` に渡す | 配線の前に配置すると経路のない辺にラベルを置くことになり、配線後に図形配置をやり直すことになる (ADR-0022 決定3)。FIXED を除外すると固定経路のラベルが失われる。入力の列挙順で呼ぶと呼び出し順が写像の実装に依存する |
| 辺ラベルの条件 (文字列など) は配置にも配線にも使わない | ラベルの文言で図形の位置や配線要求が変わると、作図者が調整した経路を維持できない (ADR-0019 背景、ADR-0022 決定3) |
| 辺ラベル配置は `EdgeLabeler` を通して呼び、`EdgeLabelPlacer` を直接呼ばない。境界の実装が null や別の辺 ID の結果を返したら例外にする | 呼び出し回数・順序・点列を試験で検証できなくなり、別の辺のラベルをその辺のものとして公開する |
| 配置に失敗した辺のラベル条件と、配置に失敗した出現の z・余白のエントリは無視する。入力の辺にない辺 ID のラベルは構築時に拒否する | 前者を拒否すると配置診断より先に例外になり、図の内容の不成立が診断で返らない。後者を黙って受け入れると、どの辺のものか分からないラベルが残る |
| `BuildInput` は `LayoutInput` を含み、diagram の解決済みモデルから `LayoutInput` を作る変換を入口に持ち込まない | 原本形式を模倣した公開モデルが増え、diagram の実装後に二重のモデルを持つことになる。入口の形は diagram の接続後も変えない |
| 障害物は辺ごとに `shape.z > flow.z` で決め、等しい場合は通過可能にする。`>=` にしない | 辺と同じ z の注釈などを回避し、作図者が描画順で制御したはずの通過可否が変わる (ADR-0018 決定1) |
| 接続元・接続先を障害物判定の例外にしない。逆に、通過可否で接続を拒まない | 端点の図形だけ回避を外すと、Pool の内部を通る辺と外周に接続する辺で規則が分かれ、ADR-0020 決定1 の「等しい場合を含め z を理由に接続を拒否しない」が壊れる |
| 図形とコンテナの両方 (`containers` と `shapes`) を `Node` にする。ラベルは `Node` にしない | Pool・Lane への接続が `INVALID_ENDPOINT` になり (コンテナの欠落)、見出しやラベルを避ける経路になる (ADR-0020 決定1・2、ADR-0019 決定1) |
| z を 0 で、余白を既定値で補わない。欠落は例外にする | 欠けていた出現が黙って「通過可能」「余白 0」になり、本図と違う経路を描く (指定と違う結果を黙って出す) |
| グループ化は障害物 ID 集合の完全一致。z の値・端点・件数で判定しない | z が違うだけで同じ集合の辺が別グラフになり、呼び出し回数が増えてグループ内の交差抑制が効かなくなる (ADR-0021 決定1)。逆に集合が違う辺をまとめると、一部の辺に不要な回避や不足した回避が起きる |
| FIXED を探索グループの `edges` にも `fixedRoutes` にも `nodes` にも入れない。FIXED の検査は集合ごとの `FixedGroup` で行う | FIXED が探索で描き直されるか、他の辺の障害物になって回避を強制される (ADR-0020 決定2)。異なる集合の FIXED を 1 つの禁止領域表で検査すると、通過可能なはずの図形への侵入警告が出る (ADR-0020 決定3) |
| 経路は「始点 → 折れ点 → 終点」の順に組み、`PlacedEdge.points()` (折れ点だけ) の前後に接続点を 1 回ずつ加える。端点を二重に挿入しない | 点数が指定と変わり、利用者の固定経路と描画が食い違う。重複点は検査で保持されるので利用者が気付けない (ADR-0009 決定1・10) |
| `FixedEnd` には解決済みの向き (`ConnectionPoint.side()`) と明示方向の有無 (`EdgeSpec` の side が null か) を区別して渡す。明示方向で `Endpoint` を書き換えない | 未指定の端を明示として渡すと、layout が決めた向きに沿った正常な経路が方向の ERROR になる。逆に明示を落とすと矛盾を検出できない。書き換えると角の接続点で解決済みの辺の不整合が隠れる (ADR-0010 決定1) |
| `Request` は `FixedGroup` ごとに 1 つ。`nodes` は `FixedGroup.nodes()` そのまま (true の障害物と false の接続対象) | 異なる集合の FIXED を 1 つの禁止領域表で検査すると、通過可能なはずの図形への侵入警告か、検出すべき侵入の見逃しが起きる (ADR-0020 決定3)。false の接続対象を除くと `FIXED_END_UNRESOLVED` になる (ADR-0020 決定1) |
| すべての FIXED 診断を `Diagnostics.fromValidation` で変換し、重大度を昇格させない。ERROR がある辺でも他の辺の検査を続ける | 警告で停止する (侵入の警告しかないのに探索へ進まない) か、最初の ERROR で止まって利用者が一度に直せない (ADR-0022 決定4、ADR-0009 決定4) |
| ERROR が 1 件でもあれば `proceeds()` を false にし、`routes` を空にする。警告だけなら元の点列を変えずに返す。FIXED を AUTO に変換しない、補正・削除・再配線をしない | ERROR があるのに探索を起動すると不要な外部プロセスが動き (ADR-0022 決定4)、不完全な確定経路が後続に渡る。点列を変えると「固定経路」という指定の意味がなくなる (ADR-0009 決定1) |
| FIXED の辺に対応する `EdgeSpec` がなければ例外にする (未指定として補わない) | 明示方向を黙って落とし、明示方向の矛盾を検出せずに図を出す |
| ゲートは診断を整列しない。整列は呼び出し側が集約の最後に 1 回 | 工程ごとに整列すると規則が分散し、表示順の正本 (`Diagnostics.DISPLAY_ORDER`) と食い違う |
| `FixedRouteValidator` の判定規則 (斜線の許容、出口規則、同一直線の許容) を変えない。ELK 応答用の端点補正を FIXED に適用しない | validation の試験 (F01〜F12、A01〜A07) と同じ入力で結果が変わり、利用者の点列が書き換わる |
| 空でない探索グループごとに `EdgeRouter.route` を 1 回だけ、`groups()` の順に呼ぶ。VIA の再探索 (routing の内部) と混同しない。空の要求のグループは呼ばない | 呼び出し回数がグループ数と一致しなくなり、外部プロセスの起動回数の説明 (ADR-0021 決定1) と偽ルーターの呼び出し記録による試験が壊れる。順序が変わると、全体失敗で止まったときに得られる診断が変わる (ADR-0023 背景・決定2) |
| `RoutingResult.Completed` を全辺成功として扱わない。各 `RouteResult` を辺 ID で対応付け、`Failed` は ERROR、`Routed` の警告は WARNING として集める | 辺失敗が黙って成功扱いになり、失敗した辺を欠いた確定経路が後続に渡る (ADR-0021 決定2) |
| `RoutingResult.Failed` は ERROR 1 件 (対象は要求の全辺 ID) にして即時中断する。辺の数だけ同じ失敗を作らず、原因別に継続可否を分けない | グラフ全体の失敗で辺の数だけ診断が並び (ADR-0023 決定3)、TIMEOUT などで後続グループまで起動して時間が伸びる (ADR-0021 決定2) |
| 辺失敗だけなら後続グループも実行する。失敗の種別 (NO_ROUTE、INVALID_ENDPOINT、UNSATISFIABLE_CONSTRAINT、UNSUPPORTED_CONSTRAINT) で継続規則を変えない | 作図者が一度に直せるはずの辺失敗を 1 グループ分しか集められない (ADR-0021 決定2「辺の失敗は作図者がまとめて修正できるよう収集する」) |
| ERROR が 1 件でもあれば `routes` を空にする (成功した辺も渡さない)。WARNING だけなら経路を返す | 失敗した辺を省いた図や直線で代替した図が出力される (ADR-0021 決定2、ADR-0022 決定4) |
| 結果は位置ではなく辺 ID で対応付ける。返却順は要求せず、網羅 (欠落なし、要求にない辺なし) と非 null だけを検査する | 位置で対応させると、返却順が入力と違うルーターで辺と経路が取り違えられる。逆に返却順まで検査すると `EdgeId` (要求と結果を突合せる鍵) という契約より厳しくなり、順序を守らない実装を不当に拒む |
| `Completed` の応答が要求をカバーしない (欠落、要求にない辺 ID) 場合や null の場合は例外にし、診断にしない | 欠落を黙って受け入れると辺を欠いた確定経路が公開される。診断にすると application 固有のコードが必要になる (ADR-0023 決定1 にない) |
| 未実行のグループ・辺に診断を作らない。中断前の診断 (辺失敗・警告) を捨てない | 実行していない辺に失敗を付けると原因の説明が嘘になり、先行する警告が失われる (ADR-0021 決定2、ADR-0023 決定3) |
| 実行器は整列しない。収集順はグループ → 要求の辺の順 → 警告の並びで、ルーターの返却順に依らない | 工程ごとに整列すると規則が分散し (正本は `Diagnostics.DISPLAY_ORDER`)、収集順が返却順に揺れると整列を `List.sort` の安定性に任せることになる (ADR-0023 決定4 は第 5 項目まで比較するので表示順は変わらないが、収集順の再現性が失われる) |
| `plan` の `groups()` だけを見る。FIXED を探索結果の不足として扱わない (`fixedGroups()` は見ない) | FIXED の経路がないことを失敗として報告し、探索を呼ばずに済む図で止まる (ADR-0020 決定2、ADR-0022 決定2) |
| 全体の期限、並列起動、独自リトライ、失敗辺の代替経路を設けない | 期限を設けるとグループ数に応じた正当な処理が打ち切られ、並列化すると `LibavoidEdgeRouter` の直列化と衝突し、リトライや代替経路は再現性と「失敗を黙って置き換えない」契約 ([配線の入出力と公開契約](../routing/contract.md#配線の単位-edgerouter)) を壊す |
| 要求は計画の `RoutingRequest` のインスタンスをそのまま渡し、経路はルーターの `Polyline` をそのまま返す | 要求を組み直すと `Node` の真偽や VIA の点列が変わる恐れがあり、経路を正規化すると必須点が消える (ADR-0012 決定1、[配線の入出力と公開契約](../routing/contract.md#守る条件)) |
| グループごとに別の `Node` インスタンスを作り、`obstacle` だけをグループの集合から決める | 同じ出現の真偽がグループ間で違うとき (共通例 P1 の N)、片方のフラグが他方に漏れ、通過可能な図形を回避する (またはその逆) |
| 本体は配置結果の矩形そのまま、余白は `shapeMargin` の値そのまま。加算しない | 余白が二重に広がり、接続点が本体の辺上にあるという検査 (`Endpoint.isOnEdge`) と合わなくなる ([配線の入出力と公開契約](../routing/contract.md#図形-node)) |
| `ConnectionPoint` は位置と方向をそのまま `Endpoint` へ、VIA の点列は順序を保って `viaPoints` へ。座標を丸めず、並べ替えず、点を削除しない | 指定方向に反して接続点から出入りする経路になり (`UNSATISFIABLE_CONSTRAINT`)、必須点の通過順が変わる (ADR-0012 決定1) |
| グループ内は辺 ID の辞書順、グループ間は最小辺 ID の辞書順。出現は ID の辞書順。入力の列挙順に依存させない | 入力の並びで処理順が変わり、グラフ全体の失敗で止まったときに得られる診断が図の書き方で変わる (ADR-0023 背景・決定2) |
| グループ専用の ID を作らない | 作図者が原本で追跡できない ID が診断に出る (ADR-0023 決定1・2) |
| 障害物 ID の集合は `LinkedHashSet` を複製した変更不可の集合で持ち、`Set.copyOf` や `Set.of` を順序が意味を持つ成分に使わない | 列挙順が JVM の起動ごとに変わり、同じ入力でも `toString` や列挙の結果が変わって、辞書順を確認する試験が起動ごとに失敗する |
| 診断つきの配置結果を受け取らない | 配置に失敗した図形を欠いたまま配線を計画し、接続する辺ごとに派生した失敗が返る (ADR-0022 背景・決定4) |
| 返す型は不変で、入力のリスト・写像を変更も共有もしない | 呼び出し側の持つ配置結果が並べ替わる、または計画の内容が後から書き換わる |
| `code` は発生元の列挙値の `name()` で、application に列挙を複製しない | 発生元に値が増えたときに application 側で取りこぼし、2 つの一覧がずれる (ADR-0023 決定1) |
| VIA の区間・別名・仮想要素の内部 ID や、グループ専用の ID を targetIds に入れない。理由の文言から ID を拾わない | 作図者が原本で追跡できない ID が公開される (ADR-0011 決定7、ADR-0023 決定1〜3) |
| 重大度を昇格させない。FIXED の侵入警告は WARNING のまま | ADR-0022 決定4 の「侵入の警告のみなら指定経路を維持して続行する」が壊れ、警告で停止する |
| 1 件の診断の targetIds の並びを並べ替えない (整列は診断どうしだけ) | 先頭の対象と関連対象の区別、関連図形の入力順が失われる |
| 整列は 5 項目まで比較し、`List.sort` の安定性に入力順を任せない | 収集順が変わると表示順が変わり、CLI と Java API で同じ図の診断の順が揃わない (ADR-0023 背景) |
| `Phase` の宣言順を変えない。工程を追加するときは工程順の位置に置く | 表示順の第 2 項目が工程順でなくなる |
| 変換は入力のリストを変更せず、戻り値を不変にする | 呼び出し側の持つリスト (要求の辺 ID、各工程の結果) が並べ替わる |
| グラフ全体の失敗は 1 件にして、辺の数だけ同じ失敗を作らない | グラフ全体の失敗で辺の数だけ診断が並ぶ (ADR-0021 決定2、ADR-0023 決定3) |
| `EdgeLabelResult.failure()` (辺ラベル配置の不成立を表す `LayoutDiagnostic`) を `fromLayout` で変換せず、`fromEdgeLabelFailure` (`EDGE_LABEL_LAYOUT`) を使う | 図形配置 (`LAYOUT`) と辺ラベル配置 (`EDGE_LABEL_LAYOUT`) の不成立が同じ工程に現れ、停止位置の説明が実情と合わなくなる (備考) |
| 変換元のパッケージに application の型を持ち込まない | 依存が双方向になり、各パッケージを単体で試験できなくなる |
| validation の `Severity` から application の `Severity` への写像に default を書かない | validation に値が増えたときに黙って WARNING にされる |

## エラーの種別と文言

`BuildPipeline.run`、`RoutingPlanner.plan`、`FixedGate.check`、`RoutingExecutor.execute` は図の内容に対する診断を作らない (`FixedGate` は validation が作った診断を、`RoutingExecutor` は routing が作った失敗と警告を変換するだけ。`BuildPipeline.run` は各工程の診断を変換して集めるだけ)。呼び出し側の誤り (前置条件の違反) だけを例外で返す。図の内容の不成立は、各工程の診断として `BuildResult.diagnostics()` に入る (配置の失敗は `LayoutResult.diagnostics()`、FIXED の形式は FIXED 検査、配線の失敗は `RoutingResult`、辺ラベルの不成立は `EdgeLabelResult.failure()`)。

`BuildInput` と `EdgeLabelCondition` の構築時の例外。

| 例外 | 発生条件 | 文言の例 |
|---|---|---|
| `NullPointerException` | `diagramId`、`layout`、写像、写像のキー・値、`router`、`labeler` が null。`EdgeLabelCondition` の `text`、`pattern` が null | (JDK の標準文言) |
| `IllegalArgumentException` | `diagramId` が空白 | `diagramId must not be blank` |
| 同上 | `edgeLabels` のキーが `layout.edges()` にない辺 ID | `edge label of edge flow-009 is not in the layout input` |
| 同上 | `EdgeLabelCondition` の `fontSize`、`lineHeight`、`wrapWidth` (null でないとき) が有限でないか 0 以下 | `fontSize must be finite and positive but was 0.0` |

`BuildPipeline.run` の例外。下 3 つはビルドの入口が独自に検査するもので、上 3 つは各工程の例外をそのまま伝える。

| 例外 | 発生条件 | 文言の例 |
|---|---|---|
| `NullPointerException` | `input` が null。各工程の null (下の表)。`labeler` が null を返した | `labeler returned null` |
| `IllegalArgumentException` | `RoutingPlanner.plan`、`FixedGate.check`、`RoutingExecutor.execute` が返すもの (下の表。z・余白の欠落、FIXED の辺に対応する `EdgeSpec` の欠落、ルーターの応答の契約違反など) | 下の表のとおり |
| 同上 | `labeler` が渡した辺と別の辺 ID の結果を返した | `labeler returned a result for edge flow-001 but was asked for edge flow-003` |
| `IllegalStateException` | 配置に成功した辺の経路が FIXED と探索の両方にある、またはどちらにもない (配線計画と各工程の契約からは起こらない) | `route of edge flow-002 is missing`、`edge flow-002 is both FIXED and searched` |

`BuildResult` の構築時の例外。`null` 成分・要素・キー・値は `NullPointerException`。

| 例外 | 発生条件 | 文言の例 |
|---|---|---|
| `IllegalArgumentException` | `labels` のキーに `routes` にない辺 ID がある | `label of edge flow-001 has no route` |
| 同上 | 診断に ERROR があるのに `routes` または `labels` が空でない | `routes and labels must be empty when diagnostics have errors` |

`RoutingPlanner.plan` の例外。

| 例外 | 発生条件 | 文言の例 |
|---|---|---|
| `NullPointerException` | `input` が null。`RoutingPlanInput` の `layout`、写像、写像のキー・値が null。`RoutingPlan`・`RoutingGroup`・`FixedGroup` の成分やリストの要素が null | (JDK の標準文言) |
| `IllegalArgumentException` | `layout.diagnostics()` が空でない | `layout has 1 diagnostics; stop before planning routing: UNKNOWN_SHAPE　[flow-003]　接続元 …` |
| 同上 | 出現 ID (コンテナと図形) または辺 ID が配置結果の中で重複 | `duplicate shape id: T`、`duplicate edge id: flow-003` |
| 同上 | 配置結果に残った出現の z または余白、辺の z が写像にない | `z of shape T is missing`、`z of edge flow-003 is missing`、`margin of shape N is missing` |
| 同上 | 余白が有限でないか負 | `margin of shape U must be finite and non-negative but was NaN` |

`FixedGate.check` の例外。

| 例外 | 発生条件 | 文言の例 |
|---|---|---|
| `NullPointerException` | `input` が null。`FixedGateInput` の `diagramId`、`plan`、`edgeSpecs`、`edgeSpecs` の要素が null。`FixedGateResult` の成分・要素・キー・値が null | (JDK の標準文言) |
| `IllegalArgumentException` | `diagramId` が空白 (FIXED がなくても拒否する) | `diagramId must not be blank` |
| 同上 | `edgeSpecs` の ID が重複 | `duplicate edge spec id: flow-002` |
| 同上 | FIXED の辺と同じ ID の `EdgeSpec` がない | `edge spec of FIXED edge flow-002 is missing` |
| 同上 | `EdgeSpec` の接続元・接続先・配線方式が配置結果の辺と違う | `edge spec of FIXED edge flow-002 connects T -> P (FIXED) but the placed edge connects T -> U (FIXED)` |
| 同上 | 計画の FIXED のグループ間・グループ内で辺 ID が重複 (`RoutingPlanner` の結果では起こらない) | `duplicate FIXED edge id in plan: flow-002` |

`RoutingExecutor.execute` の例外。ルーターの応答が `EdgeRouter` の契約 ([配線の入出力と公開契約](../routing/contract.md#配線の単位-edgerouter)) に反するとき (ルーターの実装の誤り)。図の内容の不成立 (配線の失敗) は例外ではなく `diagnostics` に入る。文言の `group …` は要求の先頭の辺 ID (`RoutingPlanner` の結果では最小辺 ID) である。

| 例外 | 発生条件 | 文言の例 |
|---|---|---|
| `NullPointerException` | `input` が null。`RoutingExecutionInput` の `plan`、`router` が null。ルーターが null を返した。`RoutingExecutionResult` の成分・要素・キー・値が null | `router returned null` (ルーターが null を返した場合。それ以外は JDK の標準文言) |
| `IllegalArgumentException` | `Completed` の結果に要求した辺の結果が欠けている (結果なしの `Completed` を含む)。欠落はすべて挙げる | `routing result of group flow-001 is missing results for edges: [flow-004]` |
| 同上 | `Completed` の結果に要求にない辺 ID がある (欠落と両方があればこちらを先に報告する) | `routing result of group flow-001 contains edges not in the request: [flow-009]` |

ルーターが投げた例外 (`IllegalStateException` など) はそのまま伝える。

FIXED 検査が返す診断 (コードと重大度、文言) は [FIXED の配線前検査](../validation/fixed.md#エラーの種別と文言) のとおりで、`FixedGateResult.diagnostics` の `code` は `DiagnosticCode` の名前である。`FIXED_ROUTE_ENDPOINT_MISMATCH` だけはゲートの経路の組み立てでは起こらない (始点・終点を接続点から組むため)。配線が返す失敗と警告 (種別と重大度、文言) は [配線 (routing) の概要](../routing/overview.md#5-エラー仕様) のとおりで、`RoutingExecutionResult.diagnostics` の `code` は `RouteFailureKind`・`RoutingFailureKind`・`RouteWarningKind` の名前である (グラフ全体の失敗は ERROR 1 件、辺単位の失敗は当該辺の ERROR、警告は WARNING。ADR-0023 決定3)。

application は診断の文言を作らない。変換元の `message()` または `reason()` をそのまま引き継ぐ。種別 (コード) は発生元の列挙値の名前で、発生条件は各パッケージの設計書 ([配置 (layout) の概要](../layout/overview.md#5-エラー仕様)、[FIXED の配線前検査](../validation/fixed.md#エラーの種別と文言)、[配線 (routing) の概要](../routing/overview.md#5-エラー仕様)) に従う。

`Diagnostics` のメソッドは引数 (リストとその要素を含む) が null なら `NullPointerException`。`BuildDiagnostic` のコンストラクタは null に加えて空白の `code` と `message` を `IllegalArgumentException` で拒否する。

## 備考

- **z・余白の欠落を例外にした判断 (採択済みの ADR に規定がない)。** ADR-0016 決定4は diagram が「図形と辺の z を持つ解決済みの図のモデルを組む」とし、ADR-0023 決定1は application が各パッケージの診断を変換するだけとしている (application 固有の診断コードはない)。解決済みモデルに z や余白が欠けているのは diagram・registry の不具合か呼び出し順の誤りであり、作図者が原本で直できる内容ではない。そこで 0 や既定値で補わず、前置条件の違反として `IllegalArgumentException` にした (文言に ID を含む)。diagram の実装時に「型の z を解決できない」ことを作図者への診断にする必要があれば、diagram の診断 (工程 `DIAGRAM`、`REGISTRY`) で止めることになる。記録を要請するかは [15f の結果書](../../../plans/15f-routing-plan-result.md) に置く。
- **端点にならない通過可能な出現も `nodes` に入れると決めた。** 指示は「端点になる false の接続対象を含める。端点にならない false は含めなくてよい (含めても使われない)」とした。routing は端点にならない false の `Node` の本体も余白も使わない ([配線の入出力と公開契約](../routing/contract.md#図形-node)) ので結果は同じだが、除外する場合は「そのグループの辺の端点か」をグループごとに判定し、グループごとに `nodes` の集合が変わる。全出現を入れ、`obstacle` だけをグループで変える方が判定が一つで済み、`nodes` の並び・本体・余白がグループ間で同じになる。
- **配置結果に診断が残っている入力を拒否する検査を入れた。** 止まるかどうかの判断はビルド処理の責務だが、検査がなければ呼び出し順の誤り (配置診断を見ずに計画する) が欠けた図形での配線失敗として現れ、原因が分かりにくい。ADR-0022 決定4 の規則を実行時の例外として顕在化させるだけである。
- **余白の既定値は未決。** `shapeMargin` は出現ごとの明示を要求する。registry の型既定 → 出現上書き → 解決済みモデルという供給元の推奨案はあるが、型の既定値の策定は registry の設計である ([application の概要](overview.md#7-備考)、[14a の結果書](../../../plans/14a-contracts-result.md) §5.2)。
- **集合の件数について。** 現行の規則では、集合は「z が辺の z より大きい出現」なので、2 つの辺の集合は互いに包含関係にあり、件数が等しければ集合も等しい。このため「件数でグループ化する」実装も現行の入力では同じ結果になるが、ADR-0021 決定1は完全一致を求めており、辺ごとの例外などで集合が包含関係を保たなくなったときに壊れないよう、集合そのものをキーにしている (試験では件数と z の値が違う例で確認するが、件数だけが同じで集合が違う例は現行規則では作れない)。
- **配線計画の結合。** `RoutingPlanner` が組んだ要求を `LibavoidEdgeRouter` に渡した結果は、共通例 P1 の実座標で確認した (Pool 内部の必須点つきの VIA と Pool の外周への接続辺を同じ要求で配線し、注釈を回避する AUTO を別の要求で配線。要求の辺順 [flow-001, flow-004] → [flow-003]、`fixedRoutes` は空。[結合試験の結果書](../../../plans/15j-integration-result.md))。FIXED のグループから `FixedEdge` (`FixedEnd` の明示方向を含む) を組み立てて検査する処理は FIXED 検査のゲートで実装した (プロセスなしの試験で確認)。グループを順に実行して失敗を集約する処理はグループ実行で実装した (偽のルーターの試験で確認。実プロセスでは失敗なしの経路だけを確認)。未確認: `shapeMargin` に実図の値を入れたときの経路、実図の規模でのグループ数。
- **明示方向の有無の対応付けはゲートの入力に持たせた。** `PlacedEdge` は明示方向の有無を持たず、`EdgeSpec.sourceSide()` / `targetSide()` が null かで判別する。辺 ID → `EdgeSpec` の対応を配線計画の入力 (`RoutingPlanInput`) に加えるか、ビルド処理が `FixedEnd` を作ってゲートに渡すかを検討した。FIXED 検査だけが使う情報を配線計画 (z と余白だけで計画できる) に持ち込まず、`FixedEdge` の組み立て (経路は接続点から、`FixedEnd` は解決済みの向きと明示の有無) をゲートの責務にまとめるため、ゲートの入力 `FixedGateInput.edgeSpecs` (`LayoutInput.edges()` と同じリスト) として渡す形にした。diagram が解決済みモデルから `EdgeSpec` を作るときに、利用者の明示を side として渡せばそのまま使える。実装前に決めた点と試験結果は [15g の結果書](../../../plans/15g-fixed-gate-result.md)。
- **`FIXED_ROUTE_ENDPOINT_MISMATCH` はゲートからは発生しない。** ゲートが固定経路を接続点から組み立てるので、始点・終点は常に接続点に一致する。validation の判定は変えなかった (ゲートを介さない呼び出し側では意味が残る)。折れ点に端点と同じ点を含む点列では、重複点はそのまま保持され診断にならない (ADR-0009 決定1)。
- **ゲートの診断は整列しない。** 変換は整列せず、集約の最後に `sorted` を 1 回呼ぶという規則 (変換の対応表) に合わせた。収集順 (グループ → 辺 ID → 検査の順) は入力の列挙順に依らず決定的だが、表示順とは異なる (同じ辺の ERROR のあとに WARNING が並ぶ、空集合のグループが最小辺 ID 順で後になる辺の診断がグループの後ろに来るなど)。
- **未確認 (FIXED 検査のゲート)。** ゲートはプロセスなしの試験で確認した。ゲートで止まったときにルーターの呼び出しが 0 回であること (`proceeds()` が `false` のときビルドの入口が `RoutingExecutor` を呼ばない制御) と、FIXED の経路 (`FixedGateResult.routes()`) と AUTO・VIA の経路 (`RoutingExecutionResult.routes()`) を辺 ID でまとめる結合は、ビルドの入口の試験 (プロセスなし、偽のルーター) で確認した。実プロセス (共通例 P1。[結合試験の結果書](../../../plans/15j-integration-result.md)) では FIXED の flow-002 は診断なしでゲートを通過し、元の点列のまま確定経路にまとめられた。ゲートが閉じた図を実プロセスで通してはいない (P1 には FIXED のエラーがない) ので、そのときの起動回数 0 は偽ルーターの試験による。実図での見え方は未確認。`EdgeSpec` を解決済みモデル (diagram) からどう供給するか (明示方向の既定値を含む) は diagram の設計で、`LayoutInput` を作るときに決まる。
- **ルーターの応答の契約違反は例外にした (採択済みの ADR に規定がない)。** `EdgeRouter` の契約は「入力 `edges` の各エッジに同じ ID の結果をちょうど 1 件、入力と同じ順序で返す」。実行器は順序は要求せず辺 ID で対応付け、網羅 (欠落なし、要求にない辺なし) と非 null だけを検査して `IllegalArgumentException` / `NullPointerException` にした。診断にしなかったのは、application は固有の診断コードを持たないため (ADR-0023 決定1) と、ルーターの不具合は作図者が原本で直できる内容ではないためである。黙って受け入れると、辺を欠いた確定経路が「成功」として公開される (ADR-0021 決定2 の「不完全な SVG を生成しない」が、辺の欠落という別の形で破られる)。順序を検査しなかったのは、`EdgeId` が要求と結果を突合せる鍵であり (ADR-0011 決定1・3)、返却順は契約の本質ではないためである (ADR-0002 決定5 の「応答にエッジが欠落していても成功扱いにしない」と、[配線の入出力と公開契約](../routing/contract.md#守る条件) の「結果は入力の辺一覧から組み立てる。応答の並びは使わない」を実行器でも守る)。`LibavoidEdgeRouter` は契約を守るので、実プロセスではこの例外は起こらないはずである。ビルド処理と cli がこの例外をどう利用者に説明するか (内部エラーか、環境の不具合か) は cli の設計である。
- **`aborted` を独立した成分にした。** `FixedGateResult.proceeds()` は診断から導けたが、中断は導けない (辺失敗も全体失敗も ROUTING の ERROR で、コードを routing の列挙の名前と照合しないと区別できない。application は `code` を解釈しない)。ビルド処理や cli が「残りのグループは実行していない」を説明できるように成分として持たせた。停止の判断には `Diagnostics.hasErrors` を使えば足り、`aborted` は必須ではない。
- **グループ内の診断の並びは要求の辺の順に固定した。** `Diagnostics.fromRoutingResult` は `Completed.results()` の並び順に変換するが、実行器は要求の `edges()` の順に辺を引いて変換する。契約を守るルーターでは同じ順序になり、返却順が違う実装でも収集順が揺れない。整列後の表示順はどちらでも同じである (`DISPLAY_ORDER` は第 5 項目まで比較する)。
- **全体の期限は設けないことにした (採択済みの ADR に規定がない)。** routing の起動ごとのプロセス期限で足り、グループ数は辺と障害物集合の数で有限。ビルド全体の期限を要するかは cli やビルド処理の設計で決める事項で、実行器の責務ではない ([application の概要](overview.md#7-備考))。並列起動、独自リトライ、失敗辺の代替経路も指示の対象外とした。
- **グループ実行の結合。** 偽のルーターで制御を確認した。`LibavoidEdgeRouter` を `RoutingExecutor` に渡す結合 (共通例 P1 の 1組目・2組目を順に配線し、結果を `routes` として受け取ること) は実座標の共通例 P1 で確認した (ルーターの呼び出しは 2 回でグループ数と一致、要求は計画のインスタンス、`routes` は AUTO・VIA の 3 辺。[結合試験の結果書](../../../plans/15j-integration-result.md))。グラフ全体の失敗と辺失敗は実プロセスでは起こしておらず、失敗の注入は偽ルーターによる。`RoutingExecutionResult.routes()` と `FixedGateResult.routes()` を辺 ID でまとめる結合はビルドの入口で実装し (プロセスなしの試験で確認。実プロセスでも 4 辺を過不足なく)、配線の診断を FIXED 検査や図形配置の診断と併せて整列した見え方も同じ試験で確認した。実図での見え方、実図の規模での呼び出し回数は未測定。実装前に決めた点と試験結果は [15h の結果書](../../../plans/15h-routing-execution-result.md)。
- **辺ラベル配置の診断の変換と不成立の重大度 (採択済みの ADR に規定がない)。** `EdgeLabelWarning` は `EDGE_LABEL_LAYOUT` の WARNING、`EdgeLabelResult.failure()` (`LayoutDiagnostic`。配置の不成立) は同じ工程の ERROR に変換する (`Diagnostics.fromEdgeLabelWarning` / `fromEdgeLabelFailure` / `fromEdgeLabelResult`)。不成立を ERROR にして Scene へ進まないことにした根拠は、`LayoutDiagnostic` が「配置できないので要素を結果から除く」ことを表す点 (図形配置の診断と同じ意味。ADR-0022 決定4 は配置の不成立で停止する) と、ラベルの欠けた図を出力しない点 (ADR-0016 決定8) である。ADR-0022 決定4 の表に辺ラベル配置の不成立の行はなく、警告のみの場合 (続行) だけが決まっている。同じ `LayoutDiagnostic` 型でも `fromLayout` を使うと `LAYOUT` になるので、工程でメソッドを分けている。記録を要請するかはビルドの入口の結果書に置く。
- **入口の形は `LayoutInput` を含む形にした (指示で「決めて報告する」とされた点)。** ADR-0022 決定2 の工程 3 は「application → layout: `LayoutInput` を作り」とするが、変換元の diagram の解決済みモデルの型がまだない。解決済み相当の入力から `LayoutInput` を作る変換を application に残すには、`ContainerSpec`・`ShapeSpec`・`EdgeSpec` が持つ情報 (出現 ID、親、寸法、座標、接続指定、明示方向) をもう一度持つ公開モデルを増やすことになる。そこで `BuildInput` は `LayoutInput` をそのまま成分に持ち、layout が受け取らない属性 (図 ID、z、余白、辺ラベルの条件) だけを ID の写像で加えた。diagram が実装されたあとに、解決済みモデルから `BuildInput` を組み立てる変換を application に加える (工程 3 の「`LayoutInput` を作る」はこの変換に当たる)。入口の形と契約は変わらない。原本 (YAML) の形式を模倣した公開モデルは増やしていない。
- **辺ラベル配置は `EdgeLabeler` を通して呼ぶ (指示で差し替え可能な境界を求められた点)。** `EdgeLabelPlacer` は final で状態を持たないため、1 メソッドのインターフェース `EdgeLabeler` を `BuildInput` の成分として受け取り、`new EdgeLabelPlacer()::place` を本番として渡す。`Function<EdgeLabelSpec, EdgeLabelResult>` にしなかったのは、契約 (null を返さない、渡された辺の結果を返す) に名前と Javadoc を置くためである。ルーターと同じく入力レコードの成分にした (ルーターの差し替えと同じ扱い。公開型は状態を持たない)。
- **`labels` は配置できた辺だけを持つ。** `EDGE_LABEL_NO_USABLE_SEGMENT` の警告で配置できなかった辺は `labels` に入れず、警告だけを返す (ラベルのない辺と区別する必要がある呼び出し側は `input.edgeLabels()` と `labels` のキーを比べる)。null の値を認めないので写像は不変で、Scene は `labels` の値をそのまま描ける。
- **経路の過不足は `IllegalStateException` にした。** 配線計画が辺を配線方式で分割し、FIXED 検査とグループ実行が成功時にグループの全辺の経路を返すので、配置に成功した辺の経路が欠けたり両方に現れたりすることはない。起きた場合は各工程の契約が壊れているので、呼び出し側の誤り (`IllegalArgumentException`) でも図の内容の不成立 (診断) でもなく、`IllegalStateException` にした (黙って辺を欠いた経路を公開しない)。`LayoutEngine` の「黙って上書きしないための検査」と同じ扱いである。試験では起こせないため、この分岐は試験していない。
- **ビルドの入口の結合。** 入口はプロセスなしの試験 (図形配置は本物、配線は偽のルーター、辺ラベル配置は本物を包む境界) と、`LibavoidEdgeRouter` と `EdgeLabelPlacer` を `BuildInput` に渡して解決済み相当の入力 (共通例 P1) から Scene 直前まで通す実プロセスの結合 ([結合試験の結果書](../../../plans/15j-integration-result.md)) で確認した。実プロセスでは 4 辺の確定経路 (FIXED は元の点列、AUTO・VIA はルーターの経路) と 3 辺のラベル (AUTO・VIA・FIXED。実プロセスの経路に斜線の警告なし) が揃い、入力を逆順にしても別 JVM でも同じだった。未実施・未確認: 原本 (diagram) からの入力、実プロセスでの WARNING (辺ラベルの斜線・不足) や ERROR の見え方 (P1 では診断 0 件)、`BuildInput` を diagram の解決済みモデルから組み立てる処理、余白と折返し幅と配置パターンの供給源 (型の既定値)、所要時間。実装前に決めた点と試験結果は [ビルドの入口の結果書](../../../plans/15i-application-flow-result.md)。
- **図 ID と対象の端は `BuildDiagnostic` が持たない。** ADR-0023 決定1 の成分にないため加えなかった。ビルドは 1 つの図 (解決済みモデル) を対象にするので図 ID はビルドの入力が 1 つ持ち、cli が出力に必要なら入力から取る。targetIds に図 ID を入れると「対象の ID を先頭に、関連対象を続ける」規則が崩れる。対象の端 (`Diagnostic.end()`) は FIXED 検査の文言に含まれる。変更する場合は ADR-0023 決定1 の改訂になる。
- **`RoutingResult.Failed` の targetIds は要求内の全辺 ID で、各辺の入力が不正だったことを意味しない** (ADR-0023 決定3)。文言でこれを説明するかは cli の設計。
- 辞書順は `String.compareTo` (UTF-16 コード単位) で、日本語の ID ではコード単位の順になる。自然言語の字典順ではない。各パッケージが ID 順に結果を返えるのに使っている順序と同じである。
- アルファベット順と宣言順が違う工程の組は `ROUTING` と `OUTPUT`、`ROUTING` と `EDGE_LABEL_LAYOUT`、`SCENE` と `RENDER` である。試験はこの 3 組で宣言順であることを確認する。
- 未確認。実プロセス (共通例 P1) では診断 0 件だったので、実プロセスの配線結果から得た診断を整列した見え方と実図での表示順は確認できていない。複数の工程の診断を併せて整列すること自体は、ビルドの入口の試験で配置・FIXED 検査・配線・辺ラベル配置の診断が混ざる図 (警告のみの図、共通例 P2) で確認した。

## 関連資料

- 利用者向けの [application/overview.md](overview.md) (1.4 対応状況、2.1 呼び出し例、2.2 公開型の索引、4.1 結果の受け取り方、5.1 共通診断型、5.2 停止条件、5.3 実行順と表示順、6 実行特性と制約)。[横断の概要](../overview.md) (依存方向)。
- ビルドの入口が呼ぶ工程の契約。[配置 (layout) の概要](../layout/overview.md) (`LayoutEngine`、`LayoutInput`、`LayoutResult`、`LayoutDiagnostic`)、[辺ラベルの配置 (配線後)](../layout/edge-labels.md) (`EdgeLabelSpec`、`EdgeLabelResult`、`EdgeLabelWarning`、不成立の `LayoutDiagnostic`、警告と不成立の文言)、下の配線計画・FIXED 検査のゲート・グループ実行の契約。
- 配線計画の入力元と出力先の契約。[配置 (layout) の概要](../layout/overview.md#41-結果の受け取り方) (`LayoutResult`、`PlacedEdge`、`ConnectionPoint`)、[配線の入出力と公開契約](../routing/contract.md#図形-node) (`Node`、`Endpoint`、`RoutingRequest`)、[FIXED の配線前検査](../validation/fixed.md#契約) (`Request` の `nodes`、`FixedEnd`)。
- FIXED 検査のゲートの入力元と出力先の契約。[配置 (layout) の概要](../layout/overview.md#32-点列と接続方向) (`EdgeSpec` の点列と明示方向)、[FIXED の配線前検査](../validation/fixed.md#契約) (`FixedEdge`、`FixedEnd`、`Request`)、同「辺 1 本の検査順」(診断の並び)、「エラーの種別と文言」(コードと重大度)。
- グループ実行の入力元と出力先の契約。[配線の入出力と公開契約](../routing/contract.md#配線の単位-edgerouter) (`EdgeRouter` の規則と結果の件数)、同「結果」(`RoutingResult`、`RouteResult`、`RouteWarning`)、「エラーの種別と文言」(グラフ全体と辺単位の失敗の種別)、[ELK Libavoid との接続](../routing/libavoid.md) (`EdgeRouter` の実装。プロセス期限、再探索、`route()` の直列化)。
- 変換元の契約。[配置 (layout) の概要](../layout/overview.md#41-結果の受け取り方) (`LayoutDiagnostic`)、[FIXED の配線前検査](../validation/fixed.md#診断) (`Diagnostic`)、[配線の入出力と公開契約](../routing/contract.md#結果-routingresultrouteresult) (`RoutingResult`、`RouteResult`)、[必須通過点 (VIA) の配線](../routing/via.md#エラーの種別と文言) (`RouteWarning` と内部 ID)。
- ADR-0018 決定1・2 (辺ごとの障害物、コンテナにも同じ規則)、ADR-0019 決定1 (ラベルは障害物にしない)、ADR-0020 決定1〜3 (すべての図形・コンテナに接続できる、FIXED は検査のみ、`Node` の統一)、ADR-0021 決定1 (障害物集合ごとの実行)、決定2 (失敗の単位で継続可否を決める。`Completed` は全辺成功を意味しない、グラフ全体の失敗は 1 件、中断前の診断は保持、不完全な SVG は出さない)、ADR-0022 決定1・2・4 (解決済みモデルの保持、工程順、停止条件)、ADR-0023 決定1 (共通型、変換の集約)、決定2 (実行順)、決定3 (グループ全体の失敗は 1 件、全辺 ID、未実行グループに診断を追加しない)、決定4 (表示順)、ADR-0002 決定3 (配線はグラフ単位で依頼する)、決定5 (失敗はグラフ全体とエッジ単位に分ける。結果の契約、応答の欠落を成功扱いにしない)、ADR-0009 決定1・4・10・11 (FIXED は直交性を要求しない、侵入は警告、入力は両端の接続情報、検査の順序)、ADR-0010 決定1 (角の接続点では解決済みの辺と明示方向の両方を必須にする。`FixedEnd` は書き換えない)、ADR-0012 決定1 (`RouteRequest` の `viaPoints`)、ADR-0011 決定1・3 (辺 ID は辺どうしで一意。結果・診断は辺 ID で対応付ける)、決定7 (内部 ID を出さない)、ADR-0010 決定4 (コード名は変えない)。
- 実装前に決めた点と試験結果は [15e の結果書](../../../plans/15e-diagnostics-result.md) (変換と整列)、[15f の結果書](../../../plans/15f-routing-plan-result.md) (配線計画)、[15g の結果書](../../../plans/15g-fixed-gate-result.md) (FIXED 検査のゲート)、[15h の結果書](../../../plans/15h-routing-execution-result.md) (配線グループの実行)、[ビルドの入口の結果書](../../../plans/15i-application-flow-result.md) (ビルドの入口、辺ラベル配置の境界、辺ラベル配置の診断の変換)、実プロセスでの結合 (共通例 P1 の実座標と点列、停止条件と試験名の対応表、文書の同期) のそれは [結合試験の結果書](../../../plans/15j-integration-result.md)。
