# 15e　共通診断型と並べ替えを実装する (結果書)

- 日付　2027-01-01
- 状態　完了 (application パッケージを新設。本番コード・試験・設計書を変更。ADR は作成も編集もしていない)
- 対象　`engine/src/main/java/io/github/tsuyoshioiwa/pdk/application/` (新設)、`engine/src/test/java/io/github/tsuyoshioiwa/pdk/application/` (新設)、`docs/design/engine/application/` (開発者向けを新設、概要を更新)、索引・横断の概要、`engine/README.md`
- 計画　[15e-diagnostics.md](15e-diagnostics.md)。全体は [14-15-implementation-plan.md](14-15-implementation-plan.md)。正本は [ADR-0023](../adr/0023-diagnostic-policy.md) 決定1・3・4、[ADR-0021](../adr/0021-routing-execution-policy.md) 決定2・3、[ADR-0022](../adr/0022-application-policy.md) 決定4
- 作業開始 SHA　`841f854` (develop。15d 完了)

## 1. 基準

| 項目 | 値 | 根拠 |
|---|---|---|
| JDK / Maven | OpenJDK 21.0.2 (GraalVM CE)、Maven 3.9.9、WSL2 | `java -version`、`mvn -version` |
| 着手前の `mvn -f engine/pom.xml clean verify` | 635 件、失敗 0、エラー 0、スキップ 0 | 本タスクで着手前に実行 (`/tmp/opencode/pdk-run-verify.sh`。約 39 秒) |
| 着手前の javadoc | 16 warnings。すべて validation。application は対象なし | 着手前の `mvn -f engine/pom.xml javadoc:javadoc` |
| 作業ツリー | `git status --short` は `?? .vscode/` だけ | 着手前の確認 |

## 2. 決めた API の形と理由

application パッケージを新設した。公開型は 4 つ。状態を持たず、外部ライブラリ・外部プロセス・ファイルを使わない。依存は layout (`LayoutDiagnostic`)、validation (`Diagnostic` とその `Severity`)、routing (`EdgeId`、`RouteResult`、`RouteWarning`、`RoutingResult`) だけ。

| 種類 | 公開型 | 内容 |
|---|---|---|
| 共通診断型 | `BuildDiagnostic` (record) | `(Severity severity, Phase phase, String code, List<String> targetIds, String message)`。ADR-0023 決定1 のとおりの成分。コンパクトコンストラクタで null (targetIds は null 要素も) と空白の `code`・`message` を拒否し、`targetIds` は不変コピーを持つ。`isError()` だけを持つ |
| 重大度 | `Severity` (enum) | `ERROR, WARNING` (INFO なし) |
| 発生工程 | `Phase` (enum) | `REGISTRY, DIAGRAM, LAYOUT, FIXED_VALIDATION, ROUTING, EDGE_LABEL_LAYOUT, SCENE, GEOMETRY_VALIDATION, RENDER, OUTPUT` (宣言順 = 工程順) |
| 変換と整列 | `Diagnostics` (final class、静的メソッド) | 下の表 |

`Diagnostics` の公開メソッド。

| メソッド | 内容 |
|---|---|
| `BuildDiagnostic fromLayout(LayoutDiagnostic)` / `List<BuildDiagnostic> fromLayout(List<LayoutDiagnostic>)` | 図形配置の診断 → LAYOUT の ERROR |
| `BuildDiagnostic fromValidation(Diagnostic)` / `List<BuildDiagnostic> fromValidation(List<Diagnostic>)` | FIXED 検査の診断 → FIXED_VALIDATION (重大度は引き継ぐ) |
| `BuildDiagnostic fromRouteFailure(RouteResult.Failed)` | 辺 1 本の失敗 → ROUTING の ERROR |
| `BuildDiagnostic fromRouteWarning(RouteWarning)` | 配線の警告 → ROUTING の WARNING |
| `BuildDiagnostic fromRoutingFailure(RoutingResult.Failed, List<EdgeId> requestEdgeIds)` | グラフ全体の失敗 → ROUTING の ERROR 1 件。targetIds は要求内の全辺 ID の重複を除いた昇順 |
| `List<BuildDiagnostic> fromRoutingResult(RoutingResult, List<EdgeId> requestEdgeIds)` | 配線要求 1 件の結果全体。`Completed` は辺ごとの失敗と警告 (結果の並び順)、`Failed` は上の 1 件 |
| `Comparator<BuildDiagnostic> DISPLAY_ORDER` (public static final) | 表示順の比較器 (5 項目) |
| `List<BuildDiagnostic> sorted(List<BuildDiagnostic>)` | 表示順に整列した不変の新しいリスト。入力は変更しない |
| `boolean hasErrors(List<BuildDiagnostic>)` | ERROR が 1 件でもあれば true |

決めた理由。

- **変換は 1 つのクラス (`Diagnostics`) に集約し、変換元の型ごとに静的メソッドを置いた。** ADR-0023 決定1「診断の変換は application に集約する」のとおり。各パッケージは固有の診断型を維持し、application が参照するのは一方向である。変換元の型が増えたとき (辺ラベル配置、Scene 幾何検査、registry、diagram) はメソッドを 1 つ追加するだけでよい。`BuildDiagnostic` に変換ロジックを持たせなかったのは、`BuildDiagnostic` を純粋なデータ型にして cli や利用者が各パッケージへ依存せずに使えるようにするためである。
- **`code` は `Enum.name()` の文字列。** 指示書どおり application に列挙を複製しない。発生元の列挙値が増えても application 側は変えずに済む。Javadoc に「発生元の列挙値の名前」であることを明記した。
- **`fromRoutingFailure` は `RoutingRequest` ではなく `List<EdgeId>` を受け取る。** `RoutingResult.Failed` は辺 ID を持たないため、指示書のとおり「要求の辺 ID リスト」を受け取る。要求のオブジェクトを持たなくても使える。辺 ID の一意性は `RoutingRequest` が保証するが、念のため重複は除く (昇順にして対象の集合にする)。空なら targetIds は空 (対象を特定できない)。
- **`fromRoutingResult` を加えた。** 15h (グループ実行と結果・失敗の集約) が `Completed` と `Failed` を場合分けして各辺の失敗と警告を集める処理を書かずに済むように、`RoutingResult` 全体を受け取る入口を 1 つ置いた。`Completed` の場合は結果の並び順に変換し整列しない (整列は最後に 1 回)。辺 ID リストは `Completed` では使わないが、契約を単純にするため null 検査はする。
- **リスト版の `fromLayout` / `fromValidation` を加えた。** `LayoutResult.diagnostics()` と `FixedRouteValidator.Result.diagnostics()` がリストを返すため。入力の順序のまま 1 件ずつ変換する。
- **整列は `sorted` (新しいリストを返す) と比較器 `DISPLAY_ORDER`。** `List.sort` のような破壊的な名前 (`sort`) にせず、入力を変更しないことが分かる名前にした。比較器を公開したのは、cli が複数のビルドの診断を併合するときや試験が順序を確認するときに、規則を複製せずに済むようにするため。`BuildDiagnostic` を `Comparable` にはしなかった (表示順は application の決める規則で、データ型の自然順序ではない)。
- **`BuildDiagnostic` は空白の `code` と `message` を拒否する。** 変換元の 5 型 (`LayoutDiagnostic`、`Diagnostic`、`RouteResult.Failed`、`RouteWarning`、`RoutingResult.Failed`) がすべて空白の文言を拒否しており、変換で空白が生まれない。直接構築する呼び出し側 (将来の registry・diagram 診断、cli) にも同じ条件を課すことで「原因の説明がない診断」を除外した。targetIds の要素の空白は検査しない (変換元が空白の ID を拒否している。`Diagnostic.subjectIds` と同じ扱い)。
- **`hasErrors` は null 要素を常に検査する。** `anyMatch` で短絡すると、ERROR が先にあれば null 要素に到達せず、null 要素の位置で結果が変わる。ループで全要素の null 検査をしてから判定する。
- **validation の `Severity` → application の `Severity` の写像は default のない switch。** validation に値が増えたらコンパイル時に気づく (既存のコードと同じ考え方)。

## 3. 変換の対応表

| 変換元 | メソッド | phase | severity | code | targetIds | message |
|---|---|---|---|---|---|---|
| layout の `LayoutDiagnostic` (図形配置) | `fromLayout` | `LAYOUT` | ERROR | `code.name()` | `[subjectId]` | `message()` |
| validation の `Diagnostic` | `fromValidation` | `FIXED_VALIDATION` | `severity()` を引き継ぐ (侵入の警告は WARNING のまま) | `code.name()` | `[edgeId]` の後ろに `subjectIds` を元の順で | `message()` |
| routing の `RouteResult.Failed` | `fromRouteFailure` | `ROUTING` | ERROR | `kind.name()` | `[edgeId]` | `reason()` |
| routing の `RouteWarning` | `fromRouteWarning` | `ROUTING` | WARNING | `kind.name()` | `[edgeId]` | `reason()` |
| routing の `RoutingResult.Failed` | `fromRoutingFailure(failed, requestEdgeIds)` | `ROUTING` | ERROR の 1 件 | `kind.name()` | 要求内の全辺 ID の重複を除いた昇順 | `reason()` |

- `LayoutDiagnostic` の severity は ERROR にした。指示書は「layout は LAYOUT」と工程だけを指定していたが、`LayoutDiagnostic` は「配置の不成立 (該当要素を結果から除く)」を表し、ADR-0022 決定4 は「layout が一部の配置結果とエラーを返した → 配置診断を返して停止する」とするためである (application の概要 5.1 も「VIA の警告や FIXED の侵入の警告は WARNING に変換し、ERROR にしない」と書いており、layout の診断はその対象外である)。
- `Diagnostic` の図 ID (`diagramId`) と対象の端 (`end`) は `BuildDiagnostic` の成分に持たせなかった (ADR-0023 決定1 の成分にない)。端は文言に含まれる。図 ID はビルドの入力が 1 つ持つ。targetIds に図 ID を入れると「対象の ID を先頭に、関連対象を続ける」の規則が崩れる (§9、§10)。
- `message` は変換元の文言を変えない。人向けの文面や JSON への整形は cli (ADR-0023 決定1)。
- 辺ラベル配置の診断 (`EdgeLabelWarning`、`EdgeLabelResult.failure()`) の変換は入れなかった (指示書どおり)。`failure()` は図形配置と同じ `LayoutDiagnostic` 型なので、`fromLayout` の Javadoc に「図形配置の診断にだけ使い、辺ラベル配置の不成立に使わない (工程が違う)」と書いた。追加するときは `Diagnostics` にメソッドを加え、phase を `EDGE_LABEL_LAYOUT` にする。

## 4. 変更した契約

| 場所 | 変更 |
|---|---|
| 新規 4 公開型 (`BuildDiagnostic`、`Severity`、`Phase`、`Diagnostics`) | §2 のとおり。Javadoc に契約 (引数、null、戻り値の順序、変更可否、code の由来、変換の対応表、辺ラベル配置の警告は後続で追加する旨) を書いた |
| [application 開発者向け](../design/engine/application/developer-guide.md) (新規) | 責務と境界 (依存方向の図)、責務の一覧、変更対象と確認する試験、契約 (変換の対応表、共通診断型)、処理 (整列の比較順、配線結果の変換、共通例 P2)、守る条件 (11 条件)、エラーの種別と文言、備考、関連資料 |
| [application の概要](../design/engine/application/overview.md) | 冒頭 (開発者向けへのリンク、実装済みの明記)、1.4 対応状況 (共通診断型と表示順を「あり」に、グループごとの呼び出しの行に変換の部分実装を記載)、2.1 (現行の呼び出し例を追加)、2.2 公開型の索引 (実装した型名と状況に更新、変換と整列の 2 行を追加)、5.1 (targetIds の並び、message の引き継ぎ、`Diagnostics` の規則)、5.3 (`sorted` の説明)、6 (スレッド安全性)、7. 備考 (スレッド安全性の行に実装済みの旨、辺ラベル配置の診断の変換と図 ID・対象の端の 2 行)、8 (開発者向けへのリンク) |
| [索引](../design/engine/README.md) | application (利用者向け) の冒頭と表 (型名、試験、変換の対応表の行)、application (開発者向け) の節 (新設、6 行)、layout (利用者向け) の「守る条件」「備考」の横断リンクに application 開発者向けを追加 |
| [横断の概要](../design/engine/overview.md) | 冒頭、依存方向 (図に application の行を追加し、矢印の向きの説明と application の行を追加)、主題の一覧 (application の概要の行を更新、開発者向けの行を追加)、その他のパッケージの `application` |
| [engine/README.md](../../engine/README.md) | §2 の `application` の行、§6 の冒頭とクラス一覧 (`application` の行)、「実装済みの動作」(共通診断型と表示順の行)、「コマンド」の javadoc の文 (application を追加)、「共通診断型と表示順の実装 (15e)」の節 (新設)、「未検証」(15e の行、15d の行の 15e・15i の部分) |

## 5. 実装の要点

**整列 (`Diagnostics.DISPLAY_ORDER`)。** `Comparator.comparing(severity).thenComparing(phase).thenComparing(targetIds, compareTargetIds).thenComparing(code).thenComparing(message)`。列挙は宣言順 (`ordinal`)、文字列は `String.compareTo`、targetIds は先頭から要素ごとに比較して共通部分が同じなら短い方を先 (`Integer.compare(size, size)`)。アルファベット順と宣言順が違う工程の組は `ROUTING` と `OUTPUT`、`ROUTING` と `EDGE_LABEL_LAYOUT`、`SCENE` と `RENDER` である。

**`sorted`。** 入力を `ArrayList` にコピーして整列し、`List.copyOf` で返す。入力は変更しない。同一の診断はまとめない。1 件の診断の targetIds の並びは変えない。

**`fromRoutingResult`。** `switch` のパターンマッチで `Completed` と `Failed` を分ける。`Completed` は `results()` の並び順に `RouteResult` を見て、`Failed` は `fromRouteFailure`、`Routed` は `warnings()` の並び順に `fromRouteWarning`。整列はしない。

**共通例 P2 の再現 (試験 `共通例P2_…`)。** 要求 1 [flow-001, flow-004] を `Completed([Routed(flow-001, 警告 1 件), Failed(flow-004, NO_ROUTE)])`、要求 2 [flow-003, flow-005] を `Failed(TIMEOUT)` で表し、要求 3 [flow-006, flow-007] は結果なし (未実行) とした。2 つの結果を `fromRoutingResult` で変換して集めると、整列の結果は `TIMEOUT` (対象 flow-003、flow-005)、`NO_ROUTE` (対象 flow-004)、`REVISIT` (WARNING、対象 flow-001) で、ERROR は 2 件。変換の入力リストを逆順にしても同じ結果になる。ルーターの呼び出し回数 (2 回) や停止の制御は 15h の範囲で、この試験は変換と整列だけを確認する。

## 6. 試験

新しい試験クラス 2 つ (プロセスを起動しない)。既存の試験は削除・無効化していない。

| クラス | 試験名 | 受入試験 | 確認すること (期待値は手計算) |
|---|---|---|---|
| `BuildDiagnosticTest` | `SeverityはERRORとWARNINGだけでINFOはない` | — | 値の集合と宣言順 |
| 同上 | `Phaseの宣言順はSVG生成の工程順と同じ` | 1 | 10 値の並び。`ROUTING` < `OUTPUT`、`ROUTING` < `EDGE_LABEL_LAYOUT`、`SCENE` < `RENDER` (アルファベット順ではないことの前提を `compareTo` で確認) |
| 同上 | `targetIdsは不変コピーで_元のリストを後から変えても影響しない` | 3 | 元のリストを共有しない、不変、null 要素を拒否、空は認める |
| 同上 | `nullと空白のcodeとmessageを拒否する` | — | 7 種の拒否 |
| 同上 | `isErrorはseverityがERRORのときだけtrue` | 2 | — |
| `DiagnosticsTest` | `整列はseverityを最優先する_WARNINGは先の工程でもERRORの後になる` | 1 | WARNING LAYOUT ["a"] より ERROR OUTPUT ["z"] が先 |
| 同上 | `整列はphaseを宣言順で比較し_アルファベット順にはしない` | 1 | OUTPUT、ROUTING、EDGE_LABEL_LAYOUT、SCENE、RENDER の入力が宣言順になる (正順・逆順) |
| 同上 | `整列はphaseが同じならtargetIdsを先頭から辞書順で比較する` | 1 | ["b"] と ["a","c"] |
| 同上 | `整列はtargetIdsの共通部分が同じなら短い方を先にする` | 1 | ["a"] < ["a","b"]、[] < ["a"] |
| 同上 | `整列はtargetIdsの第2IDで決まる` | 1 | ["a","b"] < ["a","b","d"] < ["a","c"] (2 通りの入力順) |
| 同上 | `整列はtargetIdsが両方空ならcodeで決める_空は空でないより先` | 1 | 空リスト同士は code、[] < ["a"] |
| 同上 | `整列は前の項目が後の項目に勝つ_phase_targetIds_code_messageの順で` | 1 | phase > targetIds、targetIds > code・message、code > message |
| 同上 | `整列はcodeだけが違うときcodeの辞書順にする` | 1 | `FIXED_DIRECTION_MISMATCH` < `FIXED_ROUTE_NO_SEGMENT` |
| 同上 | `整列はcodeまで同じならmessageの辞書順にする` | 1 | 応 (U+5FDC) < 配 (U+914D) |
| 同上 | `整列は同一の診断を減らさず_順序を安定させる` | 1 | [X, Y, X] 系の 3 通りが同じ結果、件数 3 |
| 同上 | `整列は入力を変更せず_入力と共有しない不変のリストを返す` | 3 | 入力の順序が変わらない、戻り値は不変、空は空 |
| 同上 | `比較は5項目をこの順で使い_どの入力順からも同じ結果になる` | 1 | 8 件の集合の全順列 (40320 通り) が同じ結果。比較器の反対称性・推移性・equals との一致 |
| 同上 | `整列は1件の診断のtargetIdsの並びを変えない` | 1, 3 | 侵入の図形 ID (N3、L1。入力順) が辞書順 (L1、N3) に並べ替わらない |
| 同上 | `LayoutDiagnosticはLAYOUTのERRORとして対象IDと文言を保つ` | 3 | `(ERROR, LAYOUT, "UNKNOWN_PARENT", ["s1"], 文言)` |
| 同上 | `validationのDiagnosticはFIXED_VALIDATIONで重大度を引き継ぎ_辺IDを先頭に関連対象を元の順で続ける` | 2, 3 | ERROR と WARNING、`[F2, N3, L1]`、対象なし `[F3]` |
| 同上 | `FIXEDの侵入警告はWARNINGのまま_ERRORに変換しない` | 2 | 全 7 コードで severity が引き継がれる。侵入だけ WARNING。侵入のみで `hasErrors` が false |
| 同上 | `RouteResult_FailedはROUTINGのERRORとして辺IDとreasonを保つ` | 3 | 全 4 種の code が `name()` |
| 同上 | `RouteWarningはROUTINGのWARNINGとして辺IDとreasonを保つ` | 3 | 全 3 種の code が `name()` |
| 同上 | `VIAの失敗と警告を変換してもtargetIdsは元の辺IDだけ_内部IDや区間は混ざらない` | 3 | 実際の VIA の文言 (区間 1、必須点 0 を含む) で targetIds は `["V2"]` だけ。`~`、`#`、`__via__` を含まない。文言は欠落しない |
| 同上 | `RoutingResult_Failedは要求内の全辺IDを昇順にしたERROR1件にする_入力は変えない` | 2 | [flow-005, flow-003, flow-001] → [flow-001, flow-003, flow-005]。入力は不変。重複は 1 つに。空は空 |
| 同上 | `RoutingResult_Completedは辺ごとの失敗と警告を結果の順序で変換し_整列はしない` | 2 | 警告 2 件、失敗 1 件が結果の順 (整列は別)。警告のない辺は 0 件 |
| 同上 | `リストの変換は入力を変更せず_入力と同じ順序の不変リストを返す` | 3 | 入力の順序と内容が不変、戻り値は不変、空は空 |
| 同上 | `共通例P2_TIMEOUTが1件で対象は全辺_グループ専用IDなし_入力を逆にしても順序は同じ` | 2 | §5。ERROR 2 件 (TIMEOUT、NO_ROUTE)、対象は {flow-001, flow-003, flow-004, flow-005}、件数 3 (未実行の要求 3 を足さない) |
| 同上 | `hasErrorsはERRORを1件でも含めばtrue_警告だけや空ならfalse` | 2 | 4 種 |
| 同上 | `nullとnull要素を拒否する` | — | 全メソッド。`hasErrors` は ERROR が先にあっても null 要素で NPE |

受入試験 (指示書) との対応。

| 受入試験 | 試験 |
|---|---|
| phase のアルファベット順と宣言順が違う例、空リスト、共通接頭辞のあるリスト、第2 ID、code と message だけが異なる例を個別に検査する | `整列はphaseを宣言順で…`、`整列はtargetIdsが両方空なら…`、`整列はtargetIdsの共通部分が…`、`整列はtargetIdsの第2IDで決まる`、`整列はcodeだけが違うとき…`、`整列はcodeまで同じならmessageの…`、`整列は前の項目が後の項目に勝つ…`、`比較は5項目を…`、`BuildDiagnosticTest.Phaseの宣言順は…` |
| 入力を逆順にしても診断順は同じ。TIMEOUT が1件、対象が全辺、グループ専用 ID なしとなる。FIXED WARNING を ERROR に変換しない | `共通例P2_…`、`RoutingResult_Failedは…`、`FIXEDの侵入警告はWARNINGのまま…`、`validationのDiagnosticは…`、`整列は同一の診断を…` |
| 既存の対象 ID と原因の表示が欠落しないこと、内部の仮想 ID が混入しないことを確認する | `LayoutDiagnosticは…`、`validationのDiagnosticは…`、`RouteResult_Failedは…`、`RouteWarningは…`、`VIAの失敗と警告を変換しても…`、`RoutingResult_Failedは…` |

**変異の確認。** 追加試験が実装の誤りを検出できるか、本番コードを一時的に壊して確認した (終了後に元へ戻し、差分がないことを確認)。

| 変異 | 検出した試験 |
|---|---|
| 工程順をアルファベット順 (`name()`) で比較する | `整列はphaseを宣言順で…` |
| message を比較から外す | `整列はcodeまで同じならmessageの…`、`比較は5項目を…` |
| code と message の優先順を入替える | `整列は前の項目が後の項目に勝つ…` |
| targetIds が共通部分で同じなら長い方を先にする | `整列はtargetIdsの第2IDで決まる`、`整列はtargetIdsの共通部分が…`、`整列はtargetIdsが両方空なら…`、`比較は5項目を…` |
| WARNING を ERROR に昇格させる | `FIXEDの侵入警告はWARNINGのまま…`、`validationのDiagnosticは…` |
| WARNING を ERROR より先にする | `整列はseverityを最優先する…`、`共通例P2_…`、`比較は5項目を…` |
| グラフ全体の失敗の辺 ID を並べない | `RoutingResult_Failedは…` |
| 関連対象 (`subjectIds`) を辞書順に並べ替える | `validationのDiagnosticは…`、`整列は1件の診断のtargetIdsの並びを変えない` |
| `sorted` が入力をそのまま並べ替える | `整列は入力を変更せず…` (ほかに 11 件が `UnsupportedOperationException`) |
| `BuildDiagnostic` が `targetIds` をコピーしない | `BuildDiagnosticTest.targetIdsは不変コピーで…` |

最初の実装には「code と message の優先順の入替」を検出する試験がなく (code と message がともに違う例だけだった)、変異確認で見つけて `整列は前の項目が後の項目に勝つ…` を追加した。また、`BuildDiagnostic` の不変性の試験は最初は不変の `List.of` を渡していたためコピーの欠落を検出できず、可変の `ArrayList` を渡す形に変えた。

## 7. 検証

リポジトリルートで実行した。

| コマンド | 結果 |
|---|---|
| `mvn -f engine/pom.xml test -DexcludedGroups=integration` | BUILD SUCCESS。589 件、失敗 0、エラー 0、スキップ 0 (着手前 559 から +30) |
| `mvn -f engine/pom.xml clean verify` | BUILD SUCCESS。44 クラス、665 件、失敗 0、エラー 0、スキップ 0 (着手前 635 から +30。`BuildDiagnosticTest` 5、`DiagnosticsTest` 25。`surefire-reports` の `tests` 属性の合計と一致)。結合試験クラスは `LibavoidEdgeRouterIntegrationTest` 21、`LibavoidEdgeRouterViaIntegrationTest` 13、`ViaFeasibilitySpikeTest` 15、`ViaVerificationSpikeTest` 8、`ViaMixedSpikeTest` 19 (変わらない)。約 39 秒 |
| `mvn -f engine/pom.xml javadoc:javadoc` | BUILD SUCCESS。16 warnings (着手前と同じ。すべて validation)。application パッケージは 0 件 (新規 4 型を含む) |
| `git diff --check` | 指摘なし |
| `git status --short` | §8 のとおり。`.vscode/` は最初から未追跡のままで触れていない。`docs/plans/14-15-progress.md`、`docs/adr/` には触れていない |
| 設計書のタスク番号 | `grep -n -E '14a\|15[a-j]' docs/design/engine/application/*.md docs/design/engine/README.md docs/design/engine/overview.md \| grep -v -E 'diagnostics-result\|contracts-result\|implementation-plan'` は 0 件 |
| `mvn -f engine/pom.xml test -Dgroups=integration` | 単独では実行していない (`clean verify` に含まれる 5 クラス 76 件を確認) |

## 8. 変更ファイル一覧

`git status --short` の見込み。

| 種類 | ファイル |
|---|---|
| 本番 (新規) | `engine/src/main/java/io/github/tsuyoshioiwa/pdk/application/BuildDiagnostic.java`、`Severity.java`、`Phase.java`、`Diagnostics.java` |
| 試験 (新規) | `engine/src/test/java/io/github/tsuyoshioiwa/pdk/application/BuildDiagnosticTest.java`、`DiagnosticsTest.java` |
| 設計書 (新規) | `docs/design/engine/application/developer-guide.md` |
| 設計書 (変更) | `docs/design/engine/application/overview.md`、`docs/design/engine/README.md`、`docs/design/engine/overview.md` |
| 開発ガイド (変更) | `engine/README.md` |
| 結果書 (新規) | `docs/plans/15e-diagnostics-result.md` (本書) |

routing・validation・layout・geometry の Java は変えていない。`pom.xml` も変えていない。

## 9. 未検証事項

- 変換と整列は単体で試験しただけである。実プロセス (ELK・libavoid) の配線結果から得た `RoutingResult` を変換して整列した見え方、複数の配線グループと FIXED 検査を混ぜた図での表示順、実行時の収集順と表示順が実際に異なる例は、ビルド処理と結合試験で確認する。
- ビルド処理 (入口、停止の制御) と cli からの呼び出しは未実装。`hasErrors` を停止判定に使う処理、診断の文字列・JSON 出力、図 ID を出力に含める方法は後続。
- 辺ラベル配置の診断 (`EdgeLabelWarning`、`EdgeLabelResult.failure()`) の `BuildDiagnostic` への変換は未実装 (指示書どおり)。`EdgeLabelResult.failure()` を図形配置の `fromLayout` で変換すると工程が LAYOUT になるため、変換を追加するときは `EDGE_LABEL_LAYOUT` 用のメソッドを分ける。
- `LayoutDiagnostic` を ERROR にしたこと (§3) は、`LayoutDiagnostic` に severity がないことと ADR-0022 決定4 からの判断で、ADR-0023 は layout の診断の重大度を明記していない (§10)。
- 辞書順は `String.compareTo` (UTF-16 コード単位) である。日本語の ID を含む図での見え方は未確認。
- `mvn -f engine/pom.xml test -Dgroups=integration` の単独実行、別 JDK・別 OS での実行はしていない。

## 10. 既存の文書やコードで見つかった矛盾

- `application/overview.md` の 1.4 は「現行に公開型はない」、索引と横断の概要は「パッケージの実装はない」「実装はない」としていたが、実装に合わせて更新した (§4)。
- 横断の概要の「依存方向」の図は application を含まず、routing の開発者向けの図は「application の依存関係は実装予定の構成を含む」としていた。実装済みの依存 (layout・routing・validation の診断型) を図と本文に加えた。routing の開発者向けの図 (application が `routing.libavoid` を直接生成する想定) は実装予定のままで、変えていない。
- `engine/README.md` §2 には `z >= 0` による障害物の選別の文言が残っている (ADR-0018 で改訂済み)。15f・15j の対象で、本タスクは触れていない。
- ADR-0023 決定1 は `LayoutDiagnostic` の重大度を明記していない (共通型の成分と targetIds の規則だけ)。`LayoutDiagnostic` を ERROR にした判断は ADR-0022 決定4 から導けるが、ADR に明記はない (§11)。

## 11. developer 担当への引継ぎ事項 (ADR)

ADR が必要と判断した点、または記録を要請する点。

| 項目 | 内容 | 判断の請求 |
|---|---|---|
| `LayoutDiagnostic` の重大度 | ADR-0023 決定1 は各パッケージの診断の共通型への変換を決めたが、severity を持たない `LayoutDiagnostic` (配置の不成立) を ERROR にすることを明記していない。ADR-0022 決定4 (配置診断を返して停止する) から導けるため ADR なしで実装した。Javadoc と設計書に根拠を書いた | ADR-0023 決定1 に「配置の不成立は ERROR」と明記するか (改訂ファイルの追加) |
| 図 ID と対象の端を持たないこと | `BuildDiagnostic` は `Diagnostic.diagramId()` と `end()` を持たない (ADR-0023 決定1 の成分にない)。図 ID はビルドの入力が持ち、端は文言に含まれる。cli で図 ID が必要なら入力から取る | 成分を変える場合は ADR-0023 決定1 の改訂 |
| 辺ラベル配置の不成立の重大度 | `EdgeLabelResult.failure()` (フォントが読めない、座標を表せない) を `BuildDiagnostic` に変換するときの severity (ERROR で止まるか) は採択済みの ADR に規定がない。変換の実装時に確認が必要 | 15i で判断 |

## 12. 関連資料

- [15e-diagnostics.md](15e-diagnostics.md) (指示書)、[14-15-implementation-plan.md](14-15-implementation-plan.md) (全体計画、共通例 P2)、[15d-edge-labels-result.md](15d-edge-labels-result.md) (前のタスク。`EdgeLabelWarning` と `EdgeLabelResult.failure()` の型)。
- [ADR-0023](../adr/0023-diagnostic-policy.md) 決定1・3・4、[ADR-0021](../adr/0021-routing-execution-policy.md) 決定2・3、[ADR-0022](../adr/0022-application-policy.md) 決定2・4、[ADR-0011](../adr/0011-id-policy.md) 決定7 (内部 ID を出さない)。
- [application 開発者向け](../design/engine/application/developer-guide.md)、[application の概要](../design/engine/application/overview.md)、[エンジン設計の索引](../design/engine/README.md)、[概要](../design/engine/overview.md)。
- [エンジン開発ガイド](../../engine/README.md) の「共通診断型と表示順の実装 (15e)」と「未検証」。
