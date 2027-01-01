# application　開発者向け
対象　`io.github.tsuyoshioiwa.pdk.application` を変更する人向けの説明。現在の実装は共通診断型 (`BuildDiagnostic`、`Severity`、`Phase`)、各工程の診断の変換・整列 (`Diagnostics`)、辺ごとの障害物判定と配線グループの組立 (`RoutingPlanner`、`RoutingPlanInput`、`RoutingPlan`) である。ビルドの入口、FIXED 検査の呼び出し、配線グループの実行、続行・停止の制御、辺ラベル配置の診断は未実装で、実装するときにこの文書へ加える。利用者向けの仕様は [application/overview.md](overview.md)。
[エンジン設計の索引](../README.md) へ戻る。

## 責務と境界

- 呼び出し側は cli と Java API の利用者、および後続のビルド処理 (application 内、未実装)。各工程の結果を `Diagnostics` の `from*` メソッドで変換して集め、最後に `Diagnostics.sorted` を 1 回呼ぶ。停止の判定 (`Diagnostics.hasErrors`) を呼ぶのはビルド処理で、`Diagnostics` 自身は停止しない。
- `RoutingPlanner` は、配置結果と解決済みの属性 (z、余白) から辺ごとの障害物集合を求め、AUTO・VIA を配線要求 (`RoutingRequest`) のグループにまとめ、FIXED を検査側に渡すデータにする (ADR-0018 決定1・2、ADR-0020 決定1・3、ADR-0021 決定1、ADR-0023 決定2)。探索 (`EdgeRouter.route`) も FIXED 検査 (`FixedRouteValidator`) も呼ばない。呼び出すのは後続の工程であり、計画 (`RoutingPlan`) は探索を起こさずに試験できる。
- 各パッケージは固有の診断型を維持する (ADR-0023 決定1)。application は変換元の型を読むだけで、各パッケージに application の型を持ち込まない。依存は一方向である。
- 依存方向。application → layout (`LayoutDiagnostic`、`LayoutResult` とその成分の `PlacedContainer`・`PlacedShape`・`PlacedEdge`・`ConnectionPoint`・`RoutingMode`)、routing (`EdgeId`、`NodeId`、`Node`、`Endpoint`、`RouteRequest`、`RoutingRequest`、`RouteResult`、`RouteWarning`、`RoutingResult`)、validation (`Diagnostic` と validation の `Severity`)、geometry (`Rect`。本体の矩形を layout から routing へ持ち運ぶだけで、計算はしない)。`routing.libavoid`、ELK の型、外部ライブラリには依存せず、diagram の型にも依存しない (解決済みモデルの属性は `RoutingPlanInput` の写像として受け取る。ADR-0022 決定1)。
- 担当しないこと。診断の発生と文言の組み立て (各パッケージ)、人向けの文面や JSON への整形 (cli、未実装)、解決済みモデルからの z・余白の供給と型の既定値 (registry・diagram、未実装)、FIXED 検査の呼び出しと FIXED の経路の組み立て、配線グループの実行と失敗の集約、辺ラベル配置の診断の変換 (後続。備考)。

矢印はソースコード上の依存方向を示す (A → B は A が B の型を利用する。呼び出しの流れではない)。

```mermaid
flowchart TD
    CLI["cli (未実装)"]
    BUILD["application のビルド処理 (未実装)"]

    subgraph APP["application"]
        D["Diagnostics"]
        P["RoutingPlanner"]
        PLAN["RoutingPlanInput / RoutingPlan"]
        TYPES["BuildDiagnostic / Severity / Phase"]
    end

    L["layout<br/>LayoutResult, PlacedEdge, ConnectionPoint, LayoutDiagnostic"]
    V["validation<br/>Diagnostic, Severity"]
    R["routing<br/>EdgeId, NodeId, Node, Endpoint, RouteRequest, RoutingRequest, RouteResult, RouteWarning, RoutingResult"]
    G["geometry<br/>Rect"]

    CLI --> D
    BUILD --> D
    BUILD --> P
    D --> TYPES
    D --> L
    D --> V
    D --> R
    P --> PLAN
    PLAN --> R
    PLAN --> G
    P --> L
    P --> R

    style D fill:#1168bd,color:#fff
    style P fill:#1168bd,color:#fff
```

### 責務の一覧

| 責務 | 担当する型 | 設計書 |
|---|---|---|
| 共通診断型の形 (重大度、発生工程、コード、対象、原因) と構築時検査 (null、空白、不変)。`isError()` | `BuildDiagnostic` | [契約](#契約) |
| 重大度 (ERROR、WARNING。INFO はない) | `Severity` | [契約](#契約) |
| 発生工程。宣言順が工程順で、表示順の第 2 項目になる | `Phase` | [契約](#契約)、[処理](#処理) |
| 各工程の診断の変換 (図形配置、FIXED 検査、配線の辺単位の失敗・警告・グラフ全体の失敗) | `Diagnostics.fromLayout` / `fromValidation` / `fromRouteFailure` / `fromRouteWarning` / `fromRoutingFailure` / `fromRoutingResult` | [契約](#契約) の変換の対応表 |
| 表示順の整列 (5 項目の比較)、ERROR の有無 | `Diagnostics.DISPLAY_ORDER`、`Diagnostics.sorted`、`Diagnostics.hasErrors` | [処理](#処理) |
| 配線計画の入力。配置結果と、解決済みモデルの属性のうち配線に要るもの (出現 ID → z、出現 ID → 余白、辺 ID → z) の対応付け。写像は不変コピー | `RoutingPlanInput` | [契約](#配線計画の入力) |
| 辺ごとの障害物判定 (`shape.z > flow.z`)、AUTO・VIA のグループ化 (障害物 ID 集合の完全一致)、FIXED のグループ化、`Node` と `RouteRequest` の組立、順序の確定。状態なしの静的メソッド | `RoutingPlanner` | [契約](#配線計画の入力)、[処理](#障害物判定とグループ化の処理順)、[守る条件](#守る条件) |
| 配線計画の結果。辺 ID → 障害物の出現 ID 集合、探索グループ (`RoutingGroup`)、FIXED のグループ (`FixedGroup`)。不変 | `RoutingPlan` (入れ子の `RoutingPlan.RoutingGroup`、`RoutingPlan.FixedGroup`) | [契約](#配線計画の結果と順序) |

### 変更対象と確認する試験

変更した型ごとに、まず確認する代表的な試験。全試験の一覧ではなく、責務ごとの導線。いずれもプロセスを起動しない。

| 変更対象 | 主な影響範囲 | 確認する試験 |
|---|---|---|
| `RoutingPlanner` の障害物判定 (`>` の比較、コンテナと図形、接続元・接続先の例外なし、ラベルの除外) | 各グループの `Node.obstacle`、`edgeObstacles` | `RoutingPlannerTest` (`共通例P1_探索グループは…`、`共通例P1_辺ごとの障害物集合は…`、`FIXEDは探索に入れず…`、`ラベル文言を変えても…`、`図形とコンテナの両方をNodeにする…`) |
| `RoutingPlanner` のグループ化と順序 (集合の完全一致、空集合、FIXED の扱い、辺 ID 辞書順、最小辺 ID 辞書順、入力の列挙順への非依存) | `RoutingPlan.groups` / `fixedGroups` の内容と順序 | `RoutingPlannerTest` (`異なるzで同じ障害物集合の辺は…`、`異なる端点で同じ障害物集合の辺は…`、`障害物がない辺は空集合として…`、`FIXEDのみなら…`、`辺がなければ…`、`入力の列挙順を逆にしても…`、`FIXEDの有無だけでグループ数は増えない`、`グループ内は辺IDの辞書順_グループ間は…`) |
| `RoutingPlanner` の `Node` と `RouteRequest` の組立 (要求ごとの別インスタンス、本体と余白、接続点の位置と方向、VIA の点列) | `RoutingRequest.nodes` / `edges` | `RoutingPlannerTest` (`同じ出現の真偽がグループ間で違っても…`、`余白は解決済みモデルの値をNode_marginに…`、`VIAの点列の順序とConnectionPointの位置と方向を保つ`) |
| `RoutingPlanner.plan` の入力時の例外 (診断つきの配置結果、z と余白の欠落、余白の不正、重複 ID、null) | 例外の種別と文言 | `RoutingPlannerTest` (`配置結果に診断が残っていれば…`、`zの欠落は0で補わず拒否する`、`余白の欠落や不正は拒否する…`、`配置結果にないIDのエントリは無視する`、`重複する出現IDや辺IDを拒否する`、`nullとnull要素を拒否する`) |
| `RoutingPlanInput`、`RoutingPlan`、`RoutingGroup`、`FixedGroup` の不変性 | 写像とリストのコピー、入力との非共有 | `RoutingPlannerTest` (`戻り値は不変で_入力のリストと写像は変わらない`、`nullとnull要素を拒否する`) |
| `Diagnostics` の変換 (`from*`) | phase、severity、code、targetIds、message の作り方 | `DiagnosticsTest` (`LayoutDiagnosticは…`、`validationのDiagnosticは…`、`FIXEDの侵入警告はWARNINGのまま…`、`RouteResult_Failedは…`、`RouteWarningは…`、`VIAの失敗と警告を変換しても…`、`RoutingResult_Failedは…`、`RoutingResult_Completedは…`、`リストの変換は…`) |
| `Diagnostics.DISPLAY_ORDER`、`sorted` | 表示順、入力への非依存、入力を変えないこと | `DiagnosticsTest` (`整列は…` の各試験、`比較は5項目を…`、`共通例P2_…`) |
| `Diagnostics.hasErrors` | 停止判定 | `DiagnosticsTest` (`hasErrorsは…`) |
| `Phase` の定数の順序 | 表示順の第 2 項目 | `BuildDiagnosticTest` (`Phaseの宣言順は…`)、`DiagnosticsTest` (`整列はphaseを宣言順で…`) |
| `BuildDiagnostic`、`Severity` | 構築時検査、不変、値の集合 | `BuildDiagnosticTest` |
| 変換元の型 (`LayoutDiagnostic`、`Diagnostic`、`DiagnosticCode`、`RouteResult`、`RouteFailureKind`、`RouteWarning`、`RouteWarningKind`、`RoutingResult`、`RoutingFailureKind`) の成分や列挙値 | 変換と対応表 (Javadoc、この文書の契約) | 該当パッケージの試験と `DiagnosticsTest`。成分を変えたときは対応表を更新する |
| 入力元の型 (`LayoutResult`、`PlacedContainer`、`PlacedShape`、`PlacedEdge`、`ConnectionPoint`、`RoutingMode`、`Node`、`Endpoint`、`RouteRequest`、`RoutingRequest`) の成分や契約 | `RoutingPlanner` の組立 (Javadoc、この文書の契約と処理) | 該当パッケージの試験と `RoutingPlannerTest`。成分を変えたときは契約と処理を更新する |

## 契約

公開型・メソッドごとの契約 (引数、null、戻り値の順序、変更可否、例外) は Javadoc が正本である。ここでは、複数の型にまたがる規則と対応表を置く。

### 配線計画の入力

`RoutingPlanInput(LayoutResult layout, Map<String, Integer> shapeZ, Map<String, Double> shapeMargin, Map<String, Integer> edgeZ)`。`RoutingPlanner.plan(RoutingPlanInput)` はこれを受け取り、`RoutingPlan` を返す。状態を持たず、外部プロセスもファイルも使わない。複数スレッドから呼べる。

- **対応付けは ID だけ。**`shapeZ`・`shapeMargin` のキーは出現 ID (コンテナと図形で 1 つの名前空間。`PlacedContainer.id()`、`PlacedShape.id()`)、`edgeZ` のキーは辺 ID (`PlacedEdge.id()`)。z と余白を `LayoutResult` に複製しない (ADR-0022 決定1)。layout は z を受け取らず、余白を加算しない (ADR-0017 決定5)。
- **配置結果に残ったものだけを対象にする。**`layout.containers()`、`layout.shapes()`、`layout.edges()` に出現 ID・辺 ID で現れるものだけを `Node` や要求にする。写像にあって配置結果にない ID のエントリ (配置で不成立だった要素の分) は無視する。配置結果に残った出現は `shapeZ` と `shapeMargin` の両方に、残った辺は `edgeZ` に、エントリがなければならない。
- **欠落は補わない。**z が欠けていても 0 にせず、余白が欠けていても既定値を当てず、`IllegalArgumentException` にする (文言に ID を含む)。余白は有限で 0 以上 (`Node.margin` と同じ規則)。グループが 0 件 (辺なし) でも全出現を調べる。型の既定値の適用は registry・diagram の責務であり、解決済みモデルに反映されているはずの値をここでは要求する (既定値の策定は未決。[application の概要](overview.md#7-備考))。
- **診断つきの配置結果は受け取らない。**`layout.diagnostics()` が空でなければ `IllegalArgumentException`。配置に失敗した図形を欠いたまま配線を計画しない (ADR-0022 決定4)。止まるかどうかの判断 (配置診断を返して停止する) は呼び出し側のビルド処理が行い、この検査は呼び出し順の誤りを実行時の例外として顕在化させる。
- **重複は呼び出し側の誤り。**`LayoutResult` は ID の一意性を検査しないため、`plan` は出現 ID (コンテナと図形を合わせた名前空間) と辺 ID の重複を `IllegalArgumentException` で拒否する (通常は layout が `DUPLICATE_ID` として除いており、起こらない)。
- **入力は変更しない。**3 つの写像は `RoutingPlanInput` の構築時に不変コピーを持ち、`plan` は `LayoutResult` のリストも写像も変更しない。`LayoutResult` は不変 (配置結果をそのまま参照する)。
- **含めないもの。**明示方向とラベル条件はこの入力に含めない。`RoutingPlanner` はそれらを使わず、FIXED 検査 (`FixedEnd` の明示方向の有無) と辺ラベル配置は後続の工程が解決済みモデルから辺 ID で引く。

diagram が未実装の間は、解決済みモデルからこの入力を組み立てるのはビルド処理 (未実装) である。原本形式を模倣した公開モデルは増やさず、試験では解決済み相当の値を直接書く (実装前に決めた点と試験結果は [15f の結果書](../../../plans/15f-routing-plan-result.md))。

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

### 変換の対応表

変換は `Diagnostics` に集約する。`code` は発生元の列挙値の名前 (`Enum.name()`) で、application に列挙を複製しない (ADR-0023 決定1)。`message` は変換元の文言を変えずに引き継ぐ。重大度は昇格させない。

| 変換元 | メソッド | phase | severity | code | targetIds | message |
|---|---|---|---|---|---|---|
| layout の `LayoutDiagnostic` (図形配置。`LayoutResult.diagnostics()`) | `fromLayout` | `LAYOUT` | ERROR | `code.name()` | `[subjectId]` | `message()` |
| validation の `Diagnostic` (FIXED の配線前検査) | `fromValidation` | `FIXED_VALIDATION` | `severity()` を引き継ぐ | `code.name()` | `[edgeId]` の後ろに `subjectIds` を元の順で | `message()` |
| routing の `RouteResult.Failed` (辺 1 本の失敗) | `fromRouteFailure` | `ROUTING` | ERROR | `kind.name()` | `[edgeId]` | `reason()` |
| routing の `RouteWarning` (成功した経路の警告) | `fromRouteWarning` | `ROUTING` | WARNING | `kind.name()` | `[edgeId]` | `reason()` |
| routing の `RoutingResult.Failed` (グラフ全体の失敗) | `fromRoutingFailure(failed, requestEdgeIds)` | `ROUTING` | ERROR の 1 件 | `kind.name()` | 要求内の全辺 ID の重複を除いた昇順 | `reason()` |

- `LayoutDiagnostic` は配置の不成立 (該当する要素を結果から除く) を表すため ERROR にする (ADR-0022 決定4: 配置診断を返して停止する)。`LayoutDiagnostic` に severity はない。
- validation の重大度は `Diagnostic.severity()` のまま (禁止領域への侵入 `FIXED_FORBIDDEN_AREA_INTRUSION` は WARNING)。validation の `Severity` から application の `Severity` への写像は default を書かない switch で、validation に値が増えたらコンパイル時に気づく。
- targetIds は対象の ID を先頭に、関連対象を元の順で続ける。対象を特定できなければ空にする。グループ専用の ID、VIA の区間 (`辺ID#n`) と別名 (`~n`)、仮想要素 (`__via__…`) の内部 ID は入れない (ADR-0011 決定7、ADR-0023 決定2・3)。理由の文言が「区間 1」を書いていても、targetIds に加えるのは元の辺 ID だけである。
- `RoutingResult.Failed` は辺 ID を持たないため、失敗した要求に含まれていた全辺 ID を呼び出し側が `List<EdgeId>` で渡す (ADR-0023 決定3)。辺の数だけ同じ失敗を作らない。空を渡せば targetIds は空になる。`RoutingRequest` そのものではなく辺 ID のリストにしたのは、呼び出し側が要求のオブジェクトを持っていなくても使えるようにするためである。辺 ID の一意性は `RoutingRequest` が保証する。
- `fromRoutingResult(result, requestEdgeIds)` は `RoutingResult` 全体を受け持つ。`Completed` は結果の並び順に辺ごとの失敗と警告 (失敗も警告もない辺は診断を生まない)、`Failed` は上の 1 件。
- リストを受け取る `fromLayout(List)`、`fromValidation(List)` は入力の順序のまま 1 件ずつ変換する。変換は整列しない。整列は集約後に `sorted` を 1 回呼ぶ。
- 入力のリストは変更せず、戻り値のリストは不変で入力と共有しない。入力のリストやその要素が null のときだけ `NullPointerException`。図の内容が不成立でも例外にはしない (診断として返す)。
- `Diagnostic` の図 ID (`diagramId`) と対象の端 (`end`) は `BuildDiagnostic` の成分に持たせない (ADR-0023 決定1 の成分にない。備考)。端は文言に含まれる。

### 共通診断型

- `BuildDiagnostic(severity, phase, code, targetIds, message)`。不変のレコード。`severity`、`phase`、`code`、`targetIds`、`message` が null、`targetIds` に null 要素、`code` か `message` が空白なら構築時に拒否する。`targetIds` は不変コピー。
- `Severity { ERROR, WARNING }`。INFO はない。
- `Phase` の宣言順 `REGISTRY, DIAGRAM, LAYOUT, FIXED_VALIDATION, ROUTING, EDGE_LABEL_LAYOUT, SCENE, GEOMETRY_VALIDATION, RENDER, OUTPUT` が SVG 生成の工程順 (ADR-0022 決定2)。整列は宣言順 (`ordinal`) で比較するので、定数を並べ替えたり間に挟んだりしない。

## 処理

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

共通例 ([実装計画・共通例](../../../plans/14-15-implementation-plan.md) の P2)。要求 1 [flow-001, flow-004] は flow-004 だけ `NO_ROUTE`、要求 2 [flow-003, flow-005] は `TIMEOUT`、要求 3 [flow-006, flow-007] は未実行なら、呼び出しは 2 回、ERROR は `TIMEOUT` (対象 flow-003、flow-005)、`NO_ROUTE` (対象 flow-004) の順に計 2 件。先行する WARNING は保持する。辺ラベル配置は開始しない。

## 守る条件

処理を変更しても守る条件と、守らないと起きること。

| 条件 | 守らないと起きること |
|---|---|
| 障害物は辺ごとに `shape.z > flow.z` で決め、等しい場合は通過可能にする。`>=` にしない | 辺と同じ z の注釈などを回避し、作図者が描画順で制御したはずの通過可否が変わる (ADR-0018 決定1) |
| 接続元・接続先を障害物判定の例外にしない。逆に、通過可否で接続を拒まない | 端点の図形だけ回避を外すと、Pool の内部を通る辺と外周に接続する辺で規則が分かれ、ADR-0020 決定1 の「等しい場合を含め z を理由に接続を拒否しない」が壊れる |
| 図形とコンテナの両方 (`containers` と `shapes`) を `Node` にする。ラベルは `Node` にしない | Pool・Lane への接続が `INVALID_ENDPOINT` になり (コンテナの欠落)、見出しやラベルを避ける経路になる (ADR-0020 決定1・2、ADR-0019 決定1) |
| z を 0 で、余白を既定値で補わない。欠落は例外にする | 欠けていた出現が黙って「通過可能」「余白 0」になり、本図と違う経路を描く (指定と違う結果を黙って出す) |
| グループ化は障害物 ID 集合の完全一致。z の値・端点・件数で判定しない | z が違うだけで同じ集合の辺が別グラフになり、呼び出し回数が増えてグループ内の交差抑制が効かなくなる (ADR-0021 決定1)。逆に集合が違う辺をまとめると、一部の辺に不要な回避や不足した回避が起きる |
| FIXED を探索グループの `edges` にも `fixedRoutes` にも `nodes` にも入れない。FIXED の検査は集合ごとの `FixedGroup` で行う | FIXED が探索で描き直されるか、他の辺の障害物になって回避を強制される (ADR-0020 決定2)。異なる集合の FIXED を 1 つの禁止領域表で検査すると、通過可能なはずの図形への侵入警告が出る (ADR-0020 決定3) |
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
| `EdgeLabelResult.failure()` (辺ラベル配置の不成立を表す `LayoutDiagnostic`) を `fromLayout` で変換しない | 図形配置 (`LAYOUT`) と辺ラベル配置 (`EDGE_LABEL_LAYOUT`) の不成立が同じ工程に現れ、停止位置の説明が実情と合わなくなる (備考) |
| 変換元のパッケージに application の型を持ち込まない | 依存が双方向になり、各パッケージを単体で試験できなくなる |
| validation の `Severity` から application の `Severity` への写像に default を書かない | validation に値が増えたときに黙って WARNING にされる |

## エラーの種別と文言

`RoutingPlanner.plan` は図の内容に対する診断を作らない。呼び出し側の誤り (前置条件の違反) だけを例外で返す。図の内容の不成立は、この工程に来る前に各工程の診断として返されているはずである (配置の失敗は `LayoutResult.diagnostics()`、FIXED の形式は FIXED 検査、配線の失敗は `RoutingResult`)。

| 例外 | 発生条件 | 文言の例 |
|---|---|---|
| `NullPointerException` | `input` が null。`RoutingPlanInput` の `layout`、写像、写像のキー・値が null。`RoutingPlan`・`RoutingGroup`・`FixedGroup` の成分やリストの要素が null | (JDK の標準文言) |
| `IllegalArgumentException` | `layout.diagnostics()` が空でない | `layout has 1 diagnostics; stop before planning routing: UNKNOWN_SHAPE　[flow-003]　接続元 …` |
| 同上 | 出現 ID (コンテナと図形) または辺 ID が配置結果の中で重複 | `duplicate shape id: T`、`duplicate edge id: flow-003` |
| 同上 | 配置結果に残った出現の z または余白、辺の z が写像にない | `z of shape T is missing`、`z of edge flow-003 is missing`、`margin of shape N is missing` |
| 同上 | 余白が有限でないか負 | `margin of shape U must be finite and non-negative but was NaN` |

application は診断の文言を作らない。変換元の `message()` または `reason()` をそのまま引き継ぐ。種別 (コード) は発生元の列挙値の名前で、発生条件は各パッケージの設計書 ([配置 (layout) の概要](../layout/overview.md#5-エラー仕様)、[FIXED の配線前検査](../validation/fixed.md#エラーの種別と文言)、[配線 (routing) の概要](../routing/overview.md#5-エラー仕様)) に従う。

`Diagnostics` のメソッドは引数 (リストとその要素を含む) が null なら `NullPointerException`。`BuildDiagnostic` のコンストラクタは null に加えて空白の `code` と `message` を `IllegalArgumentException` で拒否する。

## 備考

- **z・余白の欠落を例外にした判断 (採択済みの ADR に規定がない)。** ADR-0016 決定4は diagram が「図形と辺の z を持つ解決済みの図のモデルを組む」とし、ADR-0023 決定1は application が各パッケージの診断を変換するだけとしている (application 固有の診断コードはない)。解決済みモデルに z や余白が欠けているのは diagram・registry の不具合か呼び出し順の誤りであり、作図者が原本で直できる内容ではない。そこで 0 や既定値で補わず、前置条件の違反として `IllegalArgumentException` にした (文言に ID を含む)。diagram の実装時に「型の z を解決できない」ことを作図者への診断にする必要があれば、diagram の診断 (工程 `DIAGRAM`、`REGISTRY`) で止めることになる。記録を要請するかは [15f の結果書](../../../plans/15f-routing-plan-result.md) に置く。
- **端点にならない通過可能な出現も `nodes` に入れると決めた。** 指示は「端点になる false の接続対象を含める。端点にならない false は含めなくてよい (含めても使われない)」とした。routing は端点にならない false の `Node` の本体も余白も使わない ([配線の入出力と公開契約](../routing/contract.md#図形-node)) ので結果は同じだが、除外する場合は「そのグループの辺の端点か」をグループごとに判定し、グループごとに `nodes` の集合が変わる。全出現を入れ、`obstacle` だけをグループで変える方が判定が一つで済み、`nodes` の並び・本体・余白がグループ間で同じになる。
- **配置結果に診断が残っている入力を拒否する検査を入れた。** 止まるかどうかの判断はビルド処理の責務だが、検査がなければ呼び出し順の誤り (配置診断を見ずに計画する) が欠けた図形での配線失敗として現れ、原因が分かりにくい。ADR-0022 決定4 の規則を実行時の例外として顕在化させるだけである。
- **余白の既定値は未決。** `shapeMargin` は出現ごとの明示を要求する。registry の型既定 → 出現上書き → 解決済みモデルという供給元の推奨案はあるが、型の既定値の策定は registry の設計である ([application の概要](overview.md#7-備考)、[14a の結果書](../../../plans/14a-contracts-result.md) §5.2)。
- **集合の件数について。** 現行の規則では、集合は「z が辺の z より大きい出現」なので、2 つの辺の集合は互いに包含関係にあり、件数が等しければ集合も等しい。このため「件数でグループ化する」実装も現行の入力では同じ結果になるが、ADR-0021 決定1は完全一致を求めており、辺ごとの例外などで集合が包含関係を保たなくなったときに壊れないよう、集合そのものをキーにしている (試験では件数と z の値が違う例で確認するが、件数だけが同じで集合が違う例は現行規則では作れない)。
- **未確認。** 計画を `EdgeRouter` と `FixedRouteValidator` に渡したときの結果 (共通例 P1 の 1組目の要求を Pool 内部の必須点つきで配線できることは [ELK Libavoid との接続](../routing/libavoid.md) の実測で確認済みだが、`RoutingPlanner` が組んだ要求を渡す結合は未実施)。FIXED のグループから `FixedEdge` (`FixedEnd` の明示方向を含む) を組み立てる処理と、グループを順に実行して失敗を集約する処理は未実装。実プロセスでの見え方と、`shapeMargin` に実図の値を入れたときの経路は結合試験で確認する。
- **辺ラベル配置の診断の変換は未実装。** `EdgeLabelWarning` (すべて WARNING) と `EdgeLabelResult.failure()` (`LayoutDiagnostic`。配置の不成立) を `BuildDiagnostic` へ変換するメソッドは `Diagnostics` に追加する。phase は `EDGE_LABEL_LAYOUT`、severity は警告が WARNING、不成立が ERROR、targetIds は `[edgeId]` になると想定する。`failure()` は図形配置と同じ `LayoutDiagnostic` 型なので、`fromLayout` を使うと `LAYOUT` に誤る。採択済みの ADR に規定がない点 (辺ラベル配置の不成立で停止するか) は実装時に確認する。
- **図 ID と対象の端は `BuildDiagnostic` が持たない。** ADR-0023 決定1 の成分にないため加えなかった。ビルドは 1 つの図 (解決済みモデル) を対象にするので図 ID はビルドの入力が 1 つ持ち、cli が出力に必要なら入力から取る。targetIds に図 ID を入れると「対象の ID を先頭に、関連対象を続ける」規則が崩れる。対象の端 (`Diagnostic.end()`) は FIXED 検査の文言に含まれる。変更する場合は ADR-0023 決定1 の改訂になる。
- **`RoutingResult.Failed` の targetIds は要求内の全辺 ID で、各辺の入力が不正だったことを意味しない** (ADR-0023 決定3)。文言でこれを説明するかは cli の設計。
- 辞書順は `String.compareTo` (UTF-16 コード単位) で、日本語の ID ではコード単位の順になる。自然言語の字典順ではない。各パッケージが ID 順に結果を返えるのに使っている順序と同じである。
- アルファベット順と宣言順が違う工程の組は `ROUTING` と `OUTPUT`、`ROUTING` と `EDGE_LABEL_LAYOUT`、`SCENE` と `RENDER` である。試験はこの 3 組で宣言順であることを確認する。
- 未確認。実プロセスの配線結果から得た診断を整列した見え方、複数のグループと FIXED 検査を混ぜた図での表示順は、ビルド処理と結合試験で確認する (この段階では変換と整列を単体で試験しただけである)。

## 関連資料

- 利用者向けの [application/overview.md](overview.md) (1.4 対応状況、2.2 公開型の索引、5.1 共通診断型、5.2 停止条件、5.3 実行順と表示順)。[横断の概要](../overview.md) (依存方向)。
- 配線計画の入力元と出力先の契約。[配置 (layout) の概要](../layout/overview.md#41-結果の受け取り方) (`LayoutResult`、`PlacedEdge`、`ConnectionPoint`)、[配線の入出力と公開契約](../routing/contract.md#図形-node) (`Node`、`Endpoint`、`RoutingRequest`)、[FIXED の配線前検査](../validation/fixed.md#契約) (`Request` の `nodes`、`FixedEnd`)。
- 変換元の契約。[配置 (layout) の概要](../layout/overview.md#41-結果の受け取り方) (`LayoutDiagnostic`)、[FIXED の配線前検査](../validation/fixed.md#診断) (`Diagnostic`)、[配線の入出力と公開契約](../routing/contract.md#結果-routingresultrouteresult) (`RoutingResult`、`RouteResult`)、[必須通過点 (VIA) の配線](../routing/via.md#エラーの種別と文言) (`RouteWarning` と内部 ID)。
- ADR-0018 決定1・2 (辺ごとの障害物、コンテナにも同じ規則)、ADR-0019 決定1 (ラベルは障害物にしない)、ADR-0020 決定1〜3 (すべての図形・コンテナに接続できる、FIXED は検査のみ、`Node` の統一)、ADR-0021 決定1 (障害物集合ごとの実行)、ADR-0022 決定1・2・4 (解決済みモデルの保持、工程順、停止条件)、ADR-0023 決定1 (共通型、変換の集約)、決定2 (実行順)、決定3 (グループ全体の失敗は 1 件、全辺 ID)、決定4 (表示順)、ADR-0012 決定1 (`RouteRequest` の `viaPoints`)、ADR-0011 決定7 (内部 ID を出さない)、ADR-0010 決定4 (コード名は変えない)。
- 実装前に決めた点と試験結果は [15e の結果書](../../../plans/15e-diagnostics-result.md) (変換と整列)、[15f の結果書](../../../plans/15f-routing-plan-result.md) (配線計画)。
