# application　開発者向け
対象　`io.github.tsuyoshioiwa.pdk.application` を変更する人向けの説明。現在の実装は共通診断型 (`BuildDiagnostic`、`Severity`、`Phase`) と、各工程の診断の変換・整列 (`Diagnostics`) である。ビルドの入口、辺ごとの障害物判定、配線グループの実行、続行・停止の制御、辺ラベル配置の診断は未実装で、実装するときにこの文書へ加える。利用者向けの仕様は [application/overview.md](overview.md)。
[エンジン設計の索引](../README.md) へ戻る。

## 責務と境界

- 呼び出し側は cli と Java API の利用者、および後続のビルド処理 (application 内、未実装)。各工程の結果を `Diagnostics` の `from*` メソッドで変換して集め、最後に `Diagnostics.sorted` を 1 回呼ぶ。停止の判定 (`Diagnostics.hasErrors`) を呼ぶのはビルド処理で、`Diagnostics` 自身は停止しない。
- 各パッケージは固有の診断型を維持する (ADR-0023 決定1)。application は変換元の型を読むだけで、各パッケージに application の型を持ち込まない。依存は一方向である。
- 依存方向。application → layout (`LayoutDiagnostic`)、validation (`Diagnostic` と validation の `Severity`)、routing (`EdgeId`、`RouteResult`、`RouteWarning`、`RoutingResult`)。geometry、`routing.libavoid`、ELK の型には依存せず、外部ライブラリも使わない。
- 担当しないこと。診断の発生と文言の組み立て (各パッケージ)、人向けの文面や JSON への整形 (cli、未実装)、辺ラベル配置の診断の変換 (後続。備考)。

矢印はソースコード上の依存方向を示す (A → B は A が B の型を利用する。呼び出しの流れではない)。

```mermaid
flowchart TD
    CLI["cli (未実装)"]
    BUILD["application のビルド処理 (未実装)"]

    subgraph APP["application"]
        D["Diagnostics"]
        TYPES["BuildDiagnostic / Severity / Phase"]
    end

    L["layout<br/>LayoutDiagnostic"]
    V["validation<br/>Diagnostic, Severity"]
    R["routing<br/>EdgeId, RouteResult, RouteWarning, RoutingResult"]

    CLI --> D
    BUILD --> D
    D --> TYPES
    D --> L
    D --> V
    D --> R

    style D fill:#1168bd,color:#fff
```

### 責務の一覧

| 責務 | 担当する型 | 設計書 |
|---|---|---|
| 共通診断型の形 (重大度、発生工程、コード、対象、原因) と構築時検査 (null、空白、不変)。`isError()` | `BuildDiagnostic` | [契約](#契約) |
| 重大度 (ERROR、WARNING。INFO はない) | `Severity` | [契約](#契約) |
| 発生工程。宣言順が工程順で、表示順の第 2 項目になる | `Phase` | [契約](#契約)、[処理](#処理) |
| 各工程の診断の変換 (図形配置、FIXED 検査、配線の辺単位の失敗・警告・グラフ全体の失敗) | `Diagnostics.fromLayout` / `fromValidation` / `fromRouteFailure` / `fromRouteWarning` / `fromRoutingFailure` / `fromRoutingResult` | [契約](#契約) の変換の対応表 |
| 表示順の整列 (5 項目の比較)、ERROR の有無 | `Diagnostics.DISPLAY_ORDER`、`Diagnostics.sorted`、`Diagnostics.hasErrors` | [処理](#処理) |

### 変更対象と確認する試験

変更した型ごとに、まず確認する代表的な試験。全試験の一覧ではなく、責務ごとの導線。いずれもプロセスを起動しない。

| 変更対象 | 主な影響範囲 | 確認する試験 |
|---|---|---|
| `Diagnostics` の変換 (`from*`) | phase、severity、code、targetIds、message の作り方 | `DiagnosticsTest` (`LayoutDiagnosticは…`、`validationのDiagnosticは…`、`FIXEDの侵入警告はWARNINGのまま…`、`RouteResult_Failedは…`、`RouteWarningは…`、`VIAの失敗と警告を変換しても…`、`RoutingResult_Failedは…`、`RoutingResult_Completedは…`、`リストの変換は…`) |
| `Diagnostics.DISPLAY_ORDER`、`sorted` | 表示順、入力への非依存、入力を変えないこと | `DiagnosticsTest` (`整列は…` の各試験、`比較は5項目を…`、`共通例P2_…`) |
| `Diagnostics.hasErrors` | 停止判定 | `DiagnosticsTest` (`hasErrorsは…`) |
| `Phase` の定数の順序 | 表示順の第 2 項目 | `BuildDiagnosticTest` (`Phaseの宣言順は…`)、`DiagnosticsTest` (`整列はphaseを宣言順で…`) |
| `BuildDiagnostic`、`Severity` | 構築時検査、不変、値の集合 | `BuildDiagnosticTest` |
| 変換元の型 (`LayoutDiagnostic`、`Diagnostic`、`DiagnosticCode`、`RouteResult`、`RouteFailureKind`、`RouteWarning`、`RouteWarningKind`、`RoutingResult`、`RoutingFailureKind`) の成分や列挙値 | 変換と対応表 (Javadoc、この文書の契約) | 該当パッケージの試験と `DiagnosticsTest`。成分を変えたときは対応表を更新する |

## 契約

公開型・メソッドごとの契約 (引数、null、戻り値の順序、変更可否、例外) は Javadoc が正本である。ここでは、複数の型にまたがる規則と対応表を置く。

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
- 入力のリストは変更せず、戻り値のリストは不変で入力と共有しない。入力のリストやその要素が null のときだけ `NullPointerException`。図の内容が不成立でも例外にはしない (診断として返る)。
- `Diagnostic` の図 ID (`diagramId`) と対象の端 (`end`) は `BuildDiagnostic` の成分に持たせない (ADR-0023 決定1 の成分にない。備考)。端は文言に含まれる。

### 共通診断型

- `BuildDiagnostic(severity, phase, code, targetIds, message)`。不変のレコード。`severity`、`phase`、`code`、`targetIds`、`message` が null、`targetIds` に null 要素、`code` か `message` が空白なら構築時に拒否する。`targetIds` は不変コピー。
- `Severity { ERROR, WARNING }`。INFO はない。
- `Phase` の宣言順 `REGISTRY, DIAGRAM, LAYOUT, FIXED_VALIDATION, ROUTING, EDGE_LABEL_LAYOUT, SCENE, GEOMETRY_VALIDATION, RENDER, OUTPUT` が SVG 生成の工程順 (ADR-0022 決定2)。整列は宣言順 (`ordinal`) で比較するので、定数を並べ替えたり間に挟んだりしない。

## 処理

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

共通例 ([実装計画・共通例](../../../plans/14-15-implementation-plan.md) の P2)。要求 1 [flow-001, flow-004] は flow-004 だけ `NO_ROUTE`、要求 2 [flow-003, flow-005] は `TIMEOUT`、要求 3 [flow-006, flow-007] は未実行。2 つの要求の結果を変換して集めると、整列の結果は `TIMEOUT` (対象 flow-003、flow-005)、`NO_ROUTE` (対象 flow-004) の順に ERROR 2 件で、先行する WARNING はその後ろに残る。`flow-003` が `flow-004` より小さいので `TIMEOUT` が先になる (実行時の収集順とは逆)。

## 守る条件

処理を変更しても守る条件と、守らないと起きること。

| 条件 | 守らないと起きること |
|---|---|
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

application は診断の文言を作らない。変換元の `message()` または `reason()` をそのまま引き継ぐ。種別 (コード) は発生元の列挙値の名前で、発生条件は各パッケージの設計書 ([配置 (layout) の概要](../layout/overview.md#5-エラー仕様)、[FIXED の配線前検査](../validation/fixed.md#エラーの種別と文言)、[配線 (routing) の概要](../routing/overview.md#5-エラー仕様)) に従う。

呼び出し側の誤りだけが例外になる。`Diagnostics` のメソッドは引数 (リストとその要素を含む) が null なら `NullPointerException`。`BuildDiagnostic` のコンストラクタは null に加えて空白の `code` と `message` を `IllegalArgumentException` で拒否する。

## 備考

- **辺ラベル配置の診断の変換は未実装。** `EdgeLabelWarning` (すべて WARNING) と `EdgeLabelResult.failure()` (`LayoutDiagnostic`。配置の不成立) を `BuildDiagnostic` へ変換するメソッドは `Diagnostics` に追加する。phase は `EDGE_LABEL_LAYOUT`、severity は警告が WARNING、不成立が ERROR、targetIds は `[edgeId]` になると想定する。`failure()` は図形配置と同じ `LayoutDiagnostic` 型なので、`fromLayout` を使うと `LAYOUT` に誤る。採択済みの ADR に規定がない点 (辺ラベル配置の不成立で停止するか) は実装時に確認する。
- **図 ID と対象の端は `BuildDiagnostic` が持たない。** ADR-0023 決定1 の成分にないため加えなかった。ビルドは 1 つの図 (解決済みモデル) を対象にするので図 ID はビルドの入力が 1 つ持ち、cli が出力に必要なら入力から取る。targetIds に図 ID を入れると「対象の ID を先頭に、関連対象を続ける」規則が崩れる。対象の端 (`Diagnostic.end()`) は FIXED 検査の文言に含まれる。変更する場合は ADR-0023 決定1 の改訂になる。
- **`RoutingResult.Failed` の targetIds は要求内の全辺 ID で、各辺の入力が不正だったことを意味しない** (ADR-0023 決定3)。文言でこれを説明するかは cli の設計。
- 辞書順は `String.compareTo` (UTF-16 コード単位) で、日本語の ID ではコード単位の順になる。自然言語の字典順ではない。各パッケージが ID 順に結果を返えるのに使っている順序と同じである。
- アルファベット順と宣言順が違う工程の組は `ROUTING` と `OUTPUT`、`ROUTING` と `EDGE_LABEL_LAYOUT`、`SCENE` と `RENDER` である。試験はこの 3 組で宣言順であることを確認する。
- 未確認。実プロセスの配線結果から得た診断を整列した見え方、複数のグループと FIXED 検査を混ぜた図での表示順は、ビルド処理と結合試験で確認する (この段階では変換と整列を単体で試験しただけである)。

## 関連資料

- 利用者向けの [application/overview.md](overview.md) (5.1 共通診断型、5.2 停止条件、5.3 実行順と表示順)。[横断の概要](../overview.md) (依存方向)。
- 変換元の契約。[配置 (layout) の概要](../layout/overview.md#41-結果の受け取り方) (`LayoutDiagnostic`)、[FIXED の配線前検査](../validation/fixed.md#診断) (`Diagnostic`)、[配線の入出力と公開契約](../routing/contract.md#結果-routingresultrouteresult) (`RoutingResult`、`RouteResult`)、[必須通過点 (VIA) の配線](../routing/via.md#エラーの種別と文言) (`RouteWarning` と内部 ID)。
- ADR-0023 決定1 (共通型、変換の集約)、決定3 (グループ全体の失敗は 1 件、全辺 ID)、決定4 (表示順)。ADR-0021 決定2 (失敗の単位)、ADR-0022 決定2 (工程順)、決定4 (停止条件)。ADR-0011 決定7 (内部 ID を出さない)。ADR-0010 決定4 (コード名は変えない)。
- 実装前に決めた点と試験結果は [15e の結果書](../../../plans/15e-diagnostics-result.md)。
