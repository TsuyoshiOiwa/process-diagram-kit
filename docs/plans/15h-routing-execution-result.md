# 15h　グループ実行と結果・失敗の集約を実装する (結果書)

- 日付　2027-01-02
- 状態　完了 (application パッケージに公開型 3 つを新設。試験 1 クラスを新設。設計書を更新。ADR は作成も編集していない)
- 対象　`engine/src/main/java/io/github/tsuyoshioiwa/pdk/application/` (`RoutingExecutor`、`RoutingExecutionInput`、`RoutingExecutionResult` を新設)、`engine/src/test/java/io/github/tsuyoshioiwa/pdk/application/RoutingExecutorTest.java` (新設)、`docs/design/engine/application/` (開発者向けと概要を更新)、索引、横断の概要、`engine/README.md`
- 計画　[15h-routing-execution.md](15h-routing-execution.md)。全体は [14-15-implementation-plan.md](14-15-implementation-plan.md)。正本は [ADR-0021](../adr/0021-routing-execution-policy.md) 決定1・2、[ADR-0022](../adr/0022-application-policy.md) 決定2 の工程 5 と決定4、[ADR-0023](../adr/0023-diagnostic-policy.md) 決定2・3、[ADR-0002](../adr/0002-java-diagram-engine.md) 決定3・5 (`EdgeRouter` の契約)
- 作業開始 SHA　`d18cf93` (develop。15g 完了)

## 1. 基準

| 項目 | 値 | 根拠 |
|---|---|---|
| JDK / Maven | OpenJDK 21.0.2 (GraalVM CE)、Maven 3.9.9、WSL2 | `java -version`、`mvn -version` |
| 着手前の `mvn -f engine/pom.xml clean verify` | 768 件、失敗 0、エラー 0、スキップ 0 (約 41 秒) | 着手前に `/tmp/opencode/pdk-run-verify.sh /tmp/opencode/15h-baseline-verify.log` で実行 |
| 着手前の javadoc | 16 warnings。すべて validation (`Diagnostic` 2、`DiagnosticCode` 1、`FixedEdge` 1、`FixedEnd` 1、`FixedRouteValidator` 9、`Severity` 2)。application は 0 | 着手前の `mvn -f engine/pom.xml javadoc:javadoc` |
| 作業ツリー | `git status --short` は `?? .vscode/` だけ | 着手前の確認 |

## 2. 決めた入口の形と後続との切り分け

application に公開型 3 つを加えた。状態を持たず、外部ライブラリ・外部プロセス・ファイルを使わない (外部プロセスは渡された `EdgeRouter` の実装が起動する)。依存は既存の application の型 (`RoutingPlan` とその成分の `RoutingGroup`、`Diagnostics`、`BuildDiagnostic`、`Phase`)、routing (`EdgeId`、`EdgeRouter`、`RoutingRequest`、`RouteRequest`、`RouteResult`、`RouteWarning`、`RoutingResult`)、geometry (`Polyline`。経路を持ち運ぶだけ) である。`routing.libavoid` と ELK の型、diagram の型には依存しない。

```java
public record RoutingExecutionInput(RoutingPlan plan, EdgeRouter router)
    // plan の groups() だけを使う (fixedGroups() と edgeObstacles() は見ない)。router は null でない

public static RoutingExecutionResult RoutingExecutor.execute(RoutingExecutionInput input)
    // RoutingExecutor (final、私有コンストラクタ)

public record RoutingExecutionResult(List<BuildDiagnostic> diagnostics, Map<EdgeId, Polyline> routes, boolean aborted)
    // diagnostics: ROUTING の診断。収集順 (整列は呼び出し側)。ルーターの返却順には依らない
    // routes:      AUTO・VIA の確定経路。辺 ID → Polyline。辺 ID の辞書順。ERROR が 1 件でもあれば空
    // aborted:     グラフ全体の失敗 (RoutingResult.Failed) で後続グループを実行しなかったか
```

**入口の形。** 15f (`RoutingPlanner.plan(RoutingPlanInput)`)、15g (`FixedGate.check(FixedGateInput)`) と同じ形 (入力レコード + 状態なしの静的メソッド + 結果レコード) にした。ADR-0021 決定1 は「ルーターは呼び出し側から差し替えられる (実行器の入力またはコンストラクタ引数)」を認めていたが、**ルーターを入力レコードの成分 (`RoutingExecutionInput.router`) として渡した**。理由は次のとおり。(1) 15e・15f・15g で application の公開型は状態を持たない (14a 未決点 6) と決めており、コンストラクタ引数にすると実行器がインスタンス (ルーターへの参照) を持つことになる。(2) 入力レコードにすると、契約 (呼び出し回数・順序・停止規則) を Javadoc の 1 箇所に書け、null 検査も入力の構築時にできる。(3) 呼び出し側は `new RoutingExecutionInput(plan, router)` を渡すだけで、試験は偽のルーターを同じ経路で差し替えられる。実行器は `EdgeRouter` の実装 (`LibavoidEdgeRouter`) を参照しない。

**`aborted` を独立した成分にした。** `FixedGateResult.proceeds()` は「ERROR がないこと」なので診断から導けたが、中断は導けない。辺失敗も全体失敗も ROUTING の ERROR で、コード (`RouteFailureKind` / `RoutingFailureKind` の名前) を routing の列挙と照合しない限り区別できない。application は `code` を解釈しない (ADR-0023 決定1「各パッケージのコード一覧を application の enum に複製しない」) ので、成分として持たせた。停止の判断には `Diagnostics.hasErrors` で足り、`aborted` はビルド処理や cli が「残りのグループは実行していない」を説明するための補助情報である。

**後続 (工程の接続) との切り分け。**

| 処理 | 担当 | 状況 |
|---|---|---|
| 解決済みモデルから `RoutingPlanInput` の 3 写像を組み立てる、`LayoutInput` への変換、配置診断で止める判断 | ビルド処理 (後続) | 未実装 |
| 辺ごとの障害物判定、AUTO・VIA のグループ化、`Node` と `RoutingRequest` の組立、順序の確定 | `RoutingPlanner` (15f) | 実装済み |
| FIXED のグループの検査、ERROR なら探索へ進まない (`proceeds()`)、FIXED の経路 | `FixedGate` (15g) | 実装済み |
| ゲートの結果を見て `RoutingExecutor` を呼ぶかどうかを決める制御 | ビルド処理 (後続) | 未実装。`RoutingExecutor` はゲートを知らない (呼ばれれば実行する) |
| 探索グループを `groups()` の順に `EdgeRouter` に 1 回ずつ渡し、経路・警告・辺失敗を集め、グラフ全体の失敗で即時中断し、ERROR なら経路を返さない | `RoutingExecutor` (本タスク) | 実装済み (偽のルーターで確認) |
| `RoutingExecutionResult.routes()` (AUTO・VIA) と `FixedGateResult.routes()` (FIXED) を辺 ID でまとめ、辺ラベル配置へ渡す | 工程の接続 (15i) | 未実装。どちらも辺 ID → `Polyline` で渡せる形 |
| 診断を最後に `Diagnostics.sorted` で 1 回整列する制御、辺失敗を見て辺ラベル配置へ進まない制御 (`Diagnostics.hasErrors`) | ビルド処理 (後続) | 未実装 |
| `LibavoidEdgeRouter` を `RoutingExecutor` に渡す結合 | 結合試験 (15j) | 未実施 (本タスクは偽のルーターで制御を検証する) |

## 3. 決めたこと

| 項目 | 決めた内容 | 根拠・備考 |
|---|---|---|
| 呼び出し回数と順序 | `plan.groups()` の順 (最小辺 ID の辞書順) に、**空でない要求のグループをそれぞれ 1 回だけ** `router.route(group.request())` に渡す。要求は計画の `RoutingRequest` のインスタンスそのまま (組み直さずコピーもしない)。VIA の再探索 (routing の内部で最大 16 起動) はこの呼び出し回数には数えない | ADR-0021 決定1 (1 グループを 1 グラフとして呼ぶ)、ADR-0023 決定2 (実行順)。指示「非空の探索グループごとに 1 回だけ呼ぶ。VIA 内部の再探索回数と区別する」 |
| 空の要求のグループ | 呼ばない (`request.edges()` が空なら飛ばす)。探索グループがなければ (FIXED だけ、辺なし) 0 回 | `RoutingPlanner` の結果には空のグループはない。手で組んだ計画でも呼び出し回数を「非空のグループの数」に保つ。`EdgeRouter` の契約も空の要求では起動しない |
| グラフ全体の失敗 (`RoutingResult.Failed`) | それまでの診断を保持し、`Diagnostics.fromRoutingFailure(failed, 要求の辺 ID)` で ERROR 1 件 (targetIds は要求の全辺 ID の昇順) を追加して**即時中断**。後続グループは呼ばない。`aborted = true`。`kind` (TIMEOUT、EXECUTABLE_MISSING など) で継続可否を分けない | ADR-0021 決定2、ADR-0023 決定3。指示「グラフ全体の失敗を原因別に分けない」 |
| グラフの完了 (`RoutingResult.Completed`) | 全辺成功を意味しない。辺ごとの結果を**辺 ID で**対応付け、`Routed` は経路を集めて警告 (`RouteWarning`) を WARNING に変換、`Failed` は `Diagnostics.fromRouteFailure` で ERROR に変換して、**次のグループへ進む**。`kind` (NO_ROUTE、INVALID_ENDPOINT、UNSATISFIABLE_CONSTRAINT、UNSUPPORTED_CONSTRAINT) で継続可否を分けない | ADR-0021 決定2「`Completed` はグラフの処理完了を表し、全辺の成功を意味しない」「辺の失敗は作図者がまとめて修正できるよう収集する」 |
| 経路の公開 | 全グループが終わったとき (または中断したとき) に ERROR が 1 件でもあれば `routes` は空。成功した辺の経路も渡さない。WARNING だけなら全辺の経路を返す (`Polyline` はルーターが返したインスタンスそのまま) | ADR-0021 決定2「配線失敗が 1 件でもあれば、現段階では不完全な SVG を生成しない」、ADR-0022 決定4。[application の概要](../design/engine/application/overview.md) 4.1 |
| 診断の収集順と整列 | 収集順はグループ (`groups()` の順) → 要求の辺の順 (`request.edges()` = 辺 ID の辞書順) → 警告の並び順。**ルーターの返却順には依らない**。整列はしない (呼び出し側が `Diagnostics.sorted` を 1 回) | ADR-0023 決定4 は表示順だけを規定。収集順を要求の順に固定したのは、返却順が違う実行でも収集順が揺れないようにするため (§5) |
| グラフ全体の失敗の対象 ID | `request.edges()` の辺 ID (要求に含まれていた全辺)。`fromRoutingFailure` が昇順に重複を除く | ADR-0023 決定3。`RoutingPlanner` の結果では `group.edgeIds()` と同じ |
| 未実行のグループ | 診断を作らない。中断前に得た診断 (辺失敗も警告も) は捨てない | ADR-0021 決定2、ADR-0023 決定3 |
| FIXED | `plan.groups()` だけを見る (`fixedGroups()` と `edgeObstacles()` は見ない)。FIXED の経路がなくても探索結果の不足として扱わない。FIXED はどの要求にも入っていないので呼び出しに関係しない | ADR-0020 決定2、ADR-0022 決定2。FIXED の経路は `FixedGateResult.routes()` が別に返す |
| ルーターの応答の契約違反 | 下の「ルーターの応答の契約違反の扱い」 | 採択済みの ADR に規定がない (§11) |
| 全体の期限 | **設けない**。各呼び出しにはルーターの実装のプロセス期限が適用される。グループ数は辺と障害物集合の数で有限 | 14a 未決点 5 の推奨案 (初期実装では設けない)。指示「ビルド全体の期限は設けない (管理側の判断)」 |
| 並列、リトライ、代替経路 | グループは直列に 1 つずつ。並列起動、独自リトライ、失敗した辺の代替経路はしない | 指示の対象外。`LibavoidEdgeRouter` は `route()` を直列化する |
| ルーターが投げた例外 | そのまま伝える (グラフ全体の失敗に変換しない) | 変換すると原因 (実装の不具合) が `RoutingResult.Failed` の偽装で隠れる。`LibavoidEdgeRouter` は内部で分類して `Failed` を返す |
| スレッド安全性 | 状態を持たないので複数スレッドから呼べる。同時に使う `EdgeRouter` の実装のスレッド安全性はその実装に従う | 15e・15f・15g と同じ (14a 未決点 6 の推奨案) |
| 変更可否 | `RoutingExecutionResult` は不変 (診断は `List.copyOf`、経路は辺 ID の辞書順に並べた変更不可の写像。`FixedGateResult` と同じ)。入力の計画を変更しない。要求はコピーしない | 指示「返す型は変更不能。入力のリストを変更・共有しない」 |

**ルーターの応答の契約違反の扱い (指示で「例外にするか、報告するかを決めて報告する」とされた点)。** `EdgeRouter` の契約 (ADR-0002 決定5、[配線の入出力と公開契約](../design/engine/routing/contract.md#配線の単位-edgerouter)) は「入力 `edges` の各エッジについて同じ ID の結果をちょうど 1 件、入力と同じ順序で返す。入力にない ID、重複 ID を含めない」。実行器はこのうち**順序は要求せず**、**網羅 (要求した各辺に結果があること、要求にない辺 ID を含まないこと) と null でないこと**を要求し、破れば例外にした。

| 違反 | 扱い | 文言 |
|---|---|---|
| `Completed` の結果に要求した辺の結果がない (結果なしの `Completed` を含む) | `IllegalArgumentException`。欠落はすべて挙げる | `routing result of group flow-001 is missing results for edges: [flow-004]` |
| `Completed` の結果に要求にない辺 ID がある | `IllegalArgumentException`。欠落と両方があればこちらを先に報告 | `routing result of group flow-001 contains edges not in the request: [flow-009]` |
| ルーターが null を返す | `NullPointerException` | `router returned null` |

例外にした理由。(1) application は固有の診断コードを持たない (ADR-0023 決定1) ので、診断にするには新しいコード (ADR の改訂) が要る。(2) ルーターの不具合は作図者が原本で直できる内容ではなく、図の内容の不成立 (診断) とは性格が違う。15f (z・余白の欠落)、15g (`EdgeSpec` の欠落・不整合) と同じ「呼び出し側の誤り (前置条件の違反)」である。(3) 黙って受け入れると、辺を欠いた確定経路が「成功」として公開され、ADR-0021 決定2 の「不完全な図を出力しない」が辺の欠落という別の形で破られる。順序を検査しなかったのは、`EdgeId` が要求と結果を突合せる鍵であり (ADR-0011 決定1・3)、返却順は契約の本質ではないためである (contract.md の守る条件「結果は入力の辺一覧から組み立てる。応答の並びは使わない」を実行器でも守る)。`LibavoidEdgeRouter` は契約を守るので、実プロセスではこの例外は起こらないはずである。

## 4. 変更した契約

| 場所 | 変更 |
|---|---|
| 新規 3 公開型 (`RoutingExecutor`、`RoutingExecutionInput`、`RoutingExecutionResult`) | §2・§3 のとおり。Javadoc に契約 (入力、呼び出し回数と順序、停止規則、結果の順序、ルーターの応答の契約違反、期限なし、並列・リトライなし、スレッド安全性、FIXED を見ないこと、例外) を書いた |
| [application 開発者向け](../design/engine/application/developer-guide.md) | 冒頭、責務と境界 (実行器の bullet、依存方向に `EdgeRouter` と `Polyline` の由来を追加、担当しないことの更新、依存方向の図に `RoutingExecutor` と入出力を追加)、責務の一覧 (3 行)、変更対象と確認する試験 (4 行)、契約 (「グループ実行」を新設。入力、呼び出し回数と順序、停止規則の表、結果の表、ルーターの応答の契約違反、期限・並列・リトライ、スレッド安全性)、処理 (「グループ実行の処理順」を新設。6 手順の表、フローチャート、共通例 P2 の表。「配線結果の変換」に実行器が `fromRoutingResult` でなく辺ごとに変換する旨)、守る条件 (12 条件を追加)、エラーの種別と文言 (`RoutingExecutor.execute` の例外の表、配線の診断のコードの由来)、備考 (契約違反を例外にした判断、`aborted` を独立した成分にした判断、収集順を要求の辺の順に固定したこと、期限なし、未確認 (グループ実行)。配線計画とゲートの未確認の更新)、関連資料 |
| [application の概要](../design/engine/application/overview.md) | 冒頭、1.4 対応状況 (「グループごとの routing の呼び出しと失敗の集約」を実装済みに)、2.1 (探索グループのループの例をグループ実行の例に置き換え、注意書きを追加)、2.2 公開型の索引 (1 行を追加、2 行を更新)、2.3 の工程 5 の「現行」列、3.3 入力時の例外、4.1 (AUTO・VIA の確定経路の由来)、4.2 保証範囲 (2 行を更新、2 行を追加)、5.2 停止条件 (配線の 2 行と自動配線の対象がない行、冒頭)、5.3 (実装済みに更新、P2 の再現)、6 (起動回数、タイムアウト、スレッド安全性、既知の制約)、7 備考 (ビルド全体の期限、スレッド安全性の行を更新、契約違反の行を追加)、8 (開発者向けの説明、結果書へのリンク) |
| [索引](../design/engine/README.md) | application (利用者向け) の冒頭と表 (2 行を更新、1 行を追加、未決点の行)、application (開発者向け) の表 (3 行を更新、2 行を追加) |
| [横断の概要](../design/engine/overview.md) | 冒頭、依存方向 (application の依存に `EdgeRouter`、`Polyline` の由来)、主題の一覧 (application の 2 行)、その他のパッケージの `application` |
| [エンジン開発ガイド](../../engine/README.md) | §2 の `application` の行、§2「座標と経路を求める」のルーターの呼び出しの文と VIA の行、§3 の VIA の文 (下記 §10)、§6 の冒頭とクラス一覧の `application` の行、「実装済みの動作」(配線グループの実行の行)、「グループ実行と結果・失敗の集約 (15h)」の節 (新設)、「未検証」(15h の行、15f と 15g の行の一部) |

routing・validation・layout・geometry の Java は変えていない (`EdgeRouter` の契約も Javadoc も変えていない)。`docs/design/engine/routing/` も変えていない。`pom.xml` も変えていない。

## 5. 実装の要点

**処理順 (`RoutingExecutor.execute`)。** (1) `plan.groups()` を順に見て、要求の `edges` が空のグループは飛ばす。(2) `router.route(group.request())` を呼ぶ (null なら NPE、例外は伝える)。(3) 応答が `Failed` なら `Diagnostics.fromRoutingFailure(failed, 要求の辺 ID)` で ERROR 1 件を追加し、`aborted = true` でループを抜ける。(4) 応答が `Completed` なら、結果を辺 ID で引ける表にして、要求にない辺 ID と要求した辺の欠落を検査し、あれば `IllegalArgumentException` (収集より先)。(5) 要求の `edges()` の順に各辺の結果を表から引く。`Failed` は `fromRouteFailure` (ERROR)、`Routed` は `routes` に経路を入れ `warnings()` の並び順に `fromRouteWarning` (WARNING)。(6) `Diagnostics.hasErrors(diagnostics)` なら `routes` を空にして `RoutingExecutionResult(diagnostics, routes, aborted)` を返す。整列はしない。

**`Diagnostics.fromRoutingResult` を使わず辺ごとに変換する理由。** `fromRoutingResult(completed, edgeIds)` は `Completed.results()` の並び順に変換する。実行器は要求の `edges()` の順に辺を引いて `fromRouteFailure` / `fromRouteWarning` を呼ぶ。契約を守るルーター (`LibavoidEdgeRouter`) では同じ順序になり、返却順が違う実装でも収集順が揺れない。経路も同じ巡回で集める。変換の内容 (phase、severity、code、targetIds、message) は `fromRoutingResult` と同じである。

**結果の対応付け。** `RoutingResult.Completed` のコンストラクタが結果内の重複 ID を拒むので、「要求した各辺に結果がある」かつ「要求にない辺 ID がない」なら要求をちょうどカバーする。返却順 (`results()` の並び) は位置での対応付けには使わない。

**共通例 P2 の結果 (プロセスなし、`RoutingExecutorTest`)。** テストデータは P1 の図形 (Pool P [200, 100, 400, 300] (コンテナ、z = −100)、注釈 N [650, 100, 60, 20] (z = −15、端点にならない)、Task T [0, 200, 100, 60] と U [700, 200, 100, 60] (z = 0)、余白 4) に flow-005 (AUTO、U → T、z = −20)、flow-006・flow-007 (AUTO、z = 10) を加えた。`RoutingPlanner` が組む探索グループは 要求 1 [flow-001, flow-004] ({T, U})、要求 2 [flow-003, flow-005] ({N, T, U})、要求 3 [flow-006, flow-007] (空集合)。flow-002 は FIXED のグループ。

| 実行順 | 要求に含める辺 ID | 偽のルーターの応答 | 集めるもの |
|---:|---|---|---|
| 1 | flow-001、flow-004 | `Completed` ([Routed(flow-001, 警告 REVISIT 1 件), Failed(flow-004, NO_ROUTE)]) | WARNING REVISIT [flow-001]、ERROR NO_ROUTE [flow-004]。flow-001 の経路は集めるが公開されない |
| 2 | flow-003、flow-005 | `Failed(TIMEOUT)` | ERROR TIMEOUT [flow-003, flow-005]。`aborted = true` で中断 |
| 3 | flow-006、flow-007 | (呼ばれない) | なし |

呼び出しは 2 回。`diagnostics` は収集順で [REVISIT (WARNING), NO_ROUTE (ERROR), TIMEOUT (ERROR)] の 3 件 (文言は routing のものを引き継ぐ)、`Diagnostics.sorted` で [TIMEOUT [flow-003, flow-005], NO_ROUTE [flow-004], REVISIT [flow-001]] (targetIds の先頭同士で flow-003 < flow-004。ADR-0023 決定4 の例と同じ)。`routes` は空、`aborted` は `true`。未実行の flow-006・flow-007 と FIXED の flow-002 は診断にも経路にも現れない。呼び出し時の要求は `plan.groups().get(i).request()` と同じインスタンス。

## 6. 試験

新しい試験クラス 1 つ (プロセスを起動しない)。既存の試験は削除・無効化していない。期待値は手計算 (ADR-0023 決定3・4 の例、ADR-0021 決定2) による。偽のルーター (`FakeRouter`) は `EdgeRouter` を実装し、呼ばれた `RoutingRequest` を記録し、呼び出し順に脚本化した応答を返す。脚本を使い切った後に呼ばれれば `AssertionError` にする (「呼ばれないはずのグループが呼ばれた」の検出)。

| 試験名 (`RoutingExecutorTest`) | 受入 | 確認すること |
|---|---|---|
| `共通例P2_呼び出しは2回で要求3は呼ばれず_整列後のERRORはTIMEOUT_次にNO_ROUTE_未実行グループは0件_先行するWARNINGは保持_経路は公開しない` | 1 | §5。呼び出し 2 回、要求は計画のグループのものと同じ順序・同じインスタンス、収集順の 3 件 (完全一致)、整列後 [TIMEOUT, NO_ROUTE, REVISIT]、ERROR 2 件、対象は {flow-001, flow-003, flow-004, flow-005} (flow-002・006・007 なし)、`routes` 空、`aborted` |
| `先頭グループの全体失敗なら呼び出しは1回で中断する_診断は1件で原因種別ごとに同じ扱い_経路は空` | 2 | `RoutingFailureKind` の全 5 種で、呼び出し 1 回、診断はその種別の ERROR 1 件 (対象は要求の全辺 ID、文言は引き継ぐ)、`aborted`、`routes` 空 |
| `最後のグループの全体失敗でも全グループは呼ばれ_中断として_それまでの辺失敗と警告を保持する` | 2 | 要求 2 の辺失敗 (INVALID_ENDPOINT) と警告 (SELF_CROSSING) を保持し、要求 3 の PROTOCOL_ERROR 1 件を追加。呼び出し 3 回、`aborted`、`routes` 空 |
| `辺失敗だけなら最後まで実行する_全グループが呼ばれ_辺失敗を集約し_経路は公開しない` | 2 | 要求 1 は全辺失敗 (Completed + Failed のみ) でも要求 2、3 を呼ぶ。呼び出し 3 回、`aborted` false、収集順 [NO_ROUTE, UNSATISFIABLE_CONSTRAINT, POINT_CONTACT (W), INVALID_ENDPOINT]、整列後は ERROR が先で flow-001 < flow-004 < flow-005、`routes` 空。要求 2 の結果は失敗を先に返しても収集順は要求の順 |
| `辺失敗の種別で継続規則を変えない_どの種別でも次のグループを呼ぶ` | 2 | `RouteFailureKind` の全 4 種で、呼び出し 3 回、診断はその種別の ERROR 1 件、`aborted` false、`routes` 空 |
| `全成功なら診断なしで全経路を辺ID順に返す_中断しない` | 2 | 診断なし、`routes` は 6 辺を辺 ID 順に、経路はルーターの `Polyline` と同じインスタンス、`aborted` false |
| `警告だけなら経路を公開し_警告は種別と文言を保って残る` | 2 | 3 種の警告 (1 辺に 2 件を含む) が収集順 (グループ → 辺 → 警告の並び) で残り、文言は引き継ぎ、`routes` は全 4 辺、`aborted` false |
| `探索グループがなければルーターを呼ばない_FIXEDだけと辺なしなら空の結果_空の要求のグループも呼ばない` | 2 | FIXED だけ、辺なしで呼び出し 0 回。手で組んだ計画の空の要求のグループ (先頭と末尾) も呼ばず、非空のグループだけ 1 回 |
| `FIXEDが混在する計画でもFIXEDを探索結果の不足として扱わない_要求にも経路にも診断にも現れない` | 3、完了条件 | P1 で呼び出し 2 回 ([flow-001, flow-004]、[flow-003])、flow-002 は要求にも経路にも診断にも現れない。探索辺が 1 本失敗しても対象はその辺だけ |
| `ルーターの返却順を入力と変えても_辺IDと経路が正しく対応し_診断の並びは変わらない` | 3 | 1 グループ 3 辺を入力順・逆順・回転で返しても、`routes` の内容と列挙順が同じで各辺が自分の経路 (同じインスタンス) を持ち、結果が等しい。警告と失敗を混ぜた 3 通りの返却順でも診断の並びは要求の辺の順 |
| `経路の写像は辺IDの辞書順に並べる_呼び出しの順ではない` | 3 | グループ [flow-001, flow-005]、[flow-003] の呼び出しの順 (flow-001、flow-005、flow-003) でなく flow-001、flow-003、flow-005。結果型に HashMap を渡しても "flow-10" < "flow-11" < "flow-9" |
| `要求した辺の結果が欠けた応答はルーターの契約違反として拒否する` | — | 先頭グループと 2 番目のグループでの欠落、複数の欠落、結果なしの `Completed`。文言と、例外後は後続グループを呼ばないこと |
| `要求にない辺IDを含む応答はルーターの契約違反として拒否する` | — | 文言。欠落と両方があれば要求にない辺を先に報告 |
| `ルーターがnullを返したり例外を投げたりしたら_そのまま伝える` | — | NPE (`router returned null`)、`IllegalStateException` がそのまま伝わる |
| `nullとnull要素を拒否する` | — | `execute(null)`、入力の null、結果型の null 成分・要素・キー・値 |
| `結果は不変で_入力の計画は変わらず_ルーターには計画の要求と同じインスタンスを渡す` | — | 計画はそのまま参照、要求のコピーを作らない、結果のリスト・写像は変更不可、経路はルーターの `Polyline` と同じインスタンス |

受入試験 (指示書) との対応。

| 受入試験 | 試験 |
|---|---|
| 総覧の P2 を偽の EdgeRouter で再現する。呼び出しは 2 回、診断順は TIMEOUT、NO_ROUTE、未実行グループは 0 件。既存の警告も保持する | `共通例P2_…` |
| 先頭グループの全体失敗、辺失敗のみで最後まで実行、全成功、警告のみ、空要求を検査する。個別原因で継続規則を変えない | `先頭グループの全体失敗なら…`、`最後のグループの全体失敗でも…`、`辺失敗だけなら…`、`全成功なら…`、`警告だけなら…`、`探索グループがなければ…`、`辺失敗の種別で継続規則を変えない…` |
| テスト用の返却順を変え、辺 ID と経路が対応することを検査する。FIXED を探索結果の不足と扱わない | `ルーターの返却順を…`、`経路の写像は辺IDの辞書順に…`、`FIXEDが混在する計画でも…` |
| 完了条件: 呼び出し順・回数、対象 ID、診断順、次工程へ進める条件を独立して検証できる | 呼び出し順・回数は `FakeRouter` の記録、対象 ID と診断順は `D` の要約と完全一致、次工程へ進める条件は `routes` の空と `Diagnostics.hasErrors` で、それぞれ独立に確認 |

**変異の確認。** 追加試験が実装の誤りを検出できるか、本番コードを一時的に壊して `mvn -f engine/pom.xml clean test -Dtest=RoutingExecutorTest` を実行し、確認後に元へ戻した (各変異の後に対象ファイルを復元し md5 で一致を確認。`/tmp/opencode/15h-mutation.py`)。各変異とも javac がコンパイルし (`Compiling 99 source files`)、少なくとも 1 つの試験が失敗した。

| 変異 | 検出した試験 (主なもの) |
|---|---|
| 全体失敗でも次のグループを呼ぶ (`break` を外す) | `先頭グループの全体失敗なら…`、`共通例P2_…`、`最後のグループの全体失敗でも…` (呼ばれないはずの呼び出しで偽ルーターの `AssertionError` によるエラー 3 件) |
| `aborted` を常に false にする / 常に true にする | `先頭グループの全体失敗なら…`、`共通例P2_…`、`最後の…` / `全成功なら…`、`警告だけなら…`、`辺失敗だけなら…`、`辺失敗の種別で…`、`FIXEDが混在…`、`探索グループがなければ…` |
| ERROR があっても経路を公開する | `共通例P2_…`、`辺失敗だけなら…`、`辺失敗の種別で…`、`最後の…`、`FIXEDが混在…`、`ルーターの返却順を…` |
| 結果を位置 (返却順) で対応させる | `ルーターの返却順を…`、`辺失敗だけなら…` |
| 欠落した結果を検査しない / 要求にない辺 ID を検査しない | `要求した辺の結果が欠けた…` / `要求にない辺IDを含む…` |
| 空の要求のグループも呼ぶ | `探索グループがなければ…` |
| 辺失敗でも後続グループを呼ばない (辺失敗で止まる) | `辺失敗だけなら…`、`辺失敗の種別で…`、`共通例P2_…`、`最後の…`、`FIXEDが混在…` |
| 警告を落とす | `共通例P2_…`、`警告だけなら…`、`最後の…`、`辺失敗だけなら…`、`ルーターの返却順を…` |
| グラフ全体の失敗の対象を空にする / 辺の数だけ作る / 診断を追加しない | `先頭グループの全体失敗なら…`、`共通例P2_…`、`最後の…` |
| 経路を集めない | `全成功なら…`、`警告だけなら…`、`経路の写像は…`、`FIXEDが混在…`、`探索グループがなければ…`、`ルーターの返却順を…`、`結果は不変で…` |
| 欠落を要求にない辺より先に報告する | `要求にない辺IDを含む…` |
| 診断を整列して返す | `共通例P2_…`、`辺失敗だけなら…`、`警告だけなら…`、`最後の…`、`ルーターの返却順を…` |
| null 応答を検査しない | `ルーターがnullを返したり…` |
| グループを逆順に呼ぶ | `共通例P2_…`、`先頭グループの全体失敗なら…` など 10 件 (偽ルーターの `AssertionError` によるエラー 4 件を含む) |
| 診断を結果の並び順で変換する (`fromRoutingResult`) | `辺失敗だけなら…`、`ルーターの返却順を…` など 7 件 (エラー) |
| 辺失敗の診断を作らない | `共通例P2_…`、`辺失敗だけなら…`、`FIXEDが混在…` など 6 件 |
| 経路の写像を並べ替えない (`RoutingExecutionResult`) | `経路の写像は…`、`全成功なら…`、`警告だけなら…`、`FIXEDが混在…`、`ルーターの返却順を…` |

試験を書いている間に見つけて直した試験側の誤り (本番コードの不具合ではない)。`辺失敗だけなら…` の整列後の期待値を ERROR の並びで code 順に誤って書いた (`Diagnostics.DISPLAY_ORDER` は code の前に targetIds を比較するので flow-001 < flow-004 < flow-005 が正しい)。実行結果を見て期待値を直した。

検出できない変異。なし (21 種すべてを検出した)。ただし「全体失敗で `aborted` を true にしても false を返す」変異と「`aborted` を返さない」変異は同じ試験で検出されており、`aborted` の成分としての意義 (診断から導けないこと) は変異ではなく Javadoc と設計書の記述で説明している。

## 7. 検証

リポジトリルートで実行した。

| コマンド | 結果 |
|---|---|
| `mvn -f engine/pom.xml clean test -DexcludedGroups=integration` | BUILD SUCCESS。javac でコンパイルし (本番 99、試験 52 ファイル)、688 件、失敗 0、エラー 0、スキップ 0 (着手前 672 から +16。`RoutingExecutorTest` 16) |
| `mvn -f engine/pom.xml clean verify` (`/tmp/opencode/pdk-run-verify.sh /tmp/opencode/15h-final-verify.log`) | BUILD SUCCESS。48 クラス、784 件、失敗 0、エラー 0、スキップ 0 (着手前 768 から +16。`surefire-reports` の `tests` 属性の合計と一致)。結合試験クラスは `LibavoidEdgeRouterIntegrationTest` 21、`LibavoidEdgeRouterPassableIntegrationTest` 20、`LibavoidEdgeRouterViaIntegrationTest` 13、`ViaFeasibilitySpikeTest` 15、`ViaVerificationSpikeTest` 8、`ViaMixedSpikeTest` 19 (計 96。変わらない) |
| `mvn -f engine/pom.xml javadoc:javadoc` | BUILD SUCCESS。16 warnings (着手前と同じ。すべて validation)。application パッケージは 0 件 (新規 3 型を含む。`RoutingExecutor.html`、`RoutingExecutionInput.html`、`RoutingExecutionResult.html` が生成される) |
| `git diff --check` | 指摘なし |
| `git status --short` | §8 のとおり。`.vscode/` は最初から未追跡のままで触れていない。`docs/plans/14-15-progress.md`、`docs/adr/` には触れていない |
| 設計書のタスク番号 | `grep -n -E '14a\|15[a-j]' docs/design/engine/application/*.md docs/design/engine/README.md docs/design/engine/overview.md \| grep -v -E 'contracts-result\|diagnostics-result\|routing-plan-result\|implementation-plan\|fixed-gate-result\|routing-execution-result'` は 0 件 (結果書へのリンク `routing-execution-result` を除外に加えた) |
| 相対リンクの実在 | 変更した 5 文書 (設計書 4、開発ガイド) と結果書 (本書) の相対リンク (ファイルと、見出しから生成した slug によるアンカー) をスクリプトで確認 (`/tmp/opencode/15h-linkcheck.py`)。新規に追加したリンクとアンカー (`#グループ実行`、`#グループ実行の処理順`、`routing/contract.md#配線の単位-edgerouter` など) に欠落なし。既存の索引の `routing/via.md#座標・境界` (見出しアンカーの「・」の有無。15c の指摘、15j の同期対象) はスクリプトでは照合できなかったが、本次は触れていない |
| `mvn -f engine/pom.xml test -Dgroups=integration` | 単独では実行していない (`clean verify` に含まれる 6 クラス 96 件を確認) |

着手前の基準の取得に `bash /tmp/opencode/pdk-run-verify.sh /tmp/opencode/15h-baseline-verify.log` (768 件) と `mvn -f engine/pom.xml javadoc:javadoc` (16 warnings) を実行した。変異の確認 (`/tmp/opencode/15h-mutation.py`) はすべて `clean test` で実行し、ログで javac のコンパイルを確認した。

## 8. 変更ファイル一覧

`git status --short` の見込み。

| 種類 | ファイル |
|---|---|
| 本番 (新規) | `engine/src/main/java/io/github/tsuyoshioiwa/pdk/application/RoutingExecutor.java`、`RoutingExecutionInput.java`、`RoutingExecutionResult.java` |
| 試験 (新規) | `engine/src/test/java/io/github/tsuyoshioiwa/pdk/application/RoutingExecutorTest.java` |
| 設計書 (変更) | `docs/design/engine/application/developer-guide.md`、`docs/design/engine/application/overview.md`、`docs/design/engine/README.md` (索引)、`docs/design/engine/overview.md` (横断) |
| 開発ガイド (変更) | `engine/README.md` |
| 結果書 (新規) | `docs/plans/15h-routing-execution-result.md` (本書) |

指示の対象外だが変更した箇所は、横断の `docs/design/engine/overview.md` と `engine/README.md` §3 の 1 文である。いずれも今回の実装と矛盾する文言 (「配線グループの呼び出しは未実装」「現行の application は未実装」) を実装に合わせたもの (§10)。`engine/README.md` §6 のクラス一覧の `application` の行の型の一覧には 15g で追加されていなかった `FixedGate`・`FixedGateInput`・`FixedGateResult` も併せて補った。

## 9. 未検証事項

- グループ実行は偽の `EdgeRouter` だけで確認した。`LibavoidEdgeRouter` を `RoutingExecutor` に渡す結合 (共通例 P1 の 1組目・2組目を順に配線し、結果を `routes` として受け取ること、実プロセスでの起動回数がグループ数と一致すること) は未実施 (最後のタスク)。
- `RoutingExecutionResult.routes()` と `FixedGateResult.routes()` を辺 ID でまとめる結合、ゲートの結果を見て `RoutingExecutor` を呼ぶ制御、配線の診断を FIXED 検査や図形配置の診断と併せて整列した見え方、cli での出力はビルド処理 (未実装) と結合試験で確認する。
- `RoutingExecutor` がルーターの例外をそのまま伝えることは試験で確認したが、`LibavoidEdgeRouter` が例外を投げる状況での実際の挙動は未確認。
- 実図の規模でのグループ数 (相異なる障害物集合の数) と呼び出し回数、VIA の警告を含む実プロセス結果の収集順と表示順の見え方、辞書順 (`String.compareTo`) が日本語の ID でどう見えるかは未確認。
- `mvn -f engine/pom.xml test -Dgroups=integration` の単独実行、別 JDK・別 OS での実行はしていない。
- 言語サーバーが `target/classes` に書き込む環境での `clean` なしの試験実行は当てにならない (15f の指摘と同じ)。最終検証は `clean` 付きで実施した。

## 10. 既存の文書やコードで見つかった矛盾

- [横断の概要](../design/engine/overview.md) の冒頭と「その他のパッケージ」の `application` は「ビルド処理 (入口、配線グループの呼び出し、続行・停止の制御) は未実装」としていた。配線グループの呼び出しは本タスクで実装したので、「入口、ゲートの結果を見た続行・停止の制御、FIXED と AUTO・VIA の経路の統合」が未実装であることに更新した。依存方向の application の依存型に `EdgeRouter` がなく、geometry の `Polyline` の由来も「layout から routing・validation へ持ち運ぶ」だけだったので、実装に合わせて更新した。
- `engine/README.md` §2 は「ルーターの呼び出しは未着手」「ビルドの入口、配線グループの実行、続行・停止の制御は未着手」としていた。実装に合わせて更新した。VIA の行の「成功時の警告 (`Routed.warnings()`) を validation と Scene へ渡す (両層は未着手)」は、警告が `BuildDiagnostic` (WARNING) に変換されるようになったので更新した (validation と Scene への渡し方は未着手のまま)。§3 の「VIA は ADR-0012 で自動配線に加わった (現行の application は未実装。12 で `viaPoints` を渡す)」は、15f (配線計画が VIA の点列を `RouteRequest` に渡す) と本タスク (ルーターに渡す) で実装済みなので更新した (15f では見落とされていた)。
- [application の概要](../design/engine/application/overview.md) 2.1 の呼び出し例は `plan.groups()` を呼び出し側がループする形で、「呼び出すのは呼び出し側 (未実装の工程)」としていた。グループ実行の例に置き換えた。5.3 は「探索グループを順に呼び出す処理と、停止したときに得られた診断を保つ処理は未実装」、4.2 の「停止までに得た診断は失わない」は実装の根拠がなかったので、実装に合わせて更新した。
- `engine/README.md` §6 のクラス一覧の `application` の行は、15g で追加された `FixedGate`・`FixedGateInput`・`FixedGateResult` が型の一覧に含まれていなかった (説明には書かれていた)。本タスクの型と併せて補った。
- `docs/design/engine/routing/via.md` の「application は未実装で」(VIA を `EdgeRouter` に渡す呼び出し) は、本タスクで `RoutingExecutor` が `groups()` の要求 (VIA を含む) をルーターに渡すようになったので、字義どおりには実装済みになった。ただし実プロセスとの結合は未実施であり、routing の設計書は本タスクの対象外なので触れていない (最後のタスクの結合試験で確認後に同期する候補)。
- ADR-0022 決定4 の「辺単位の配線失敗がある → グラフ全体の失敗がない限り残りのグループも実行し、**辺ラベル配置の前に停止する**」の「辺ラベル配置の前に停止する」はビルド処理の制御である。`RoutingExecutor` は残りのグループを実行して失敗を集め、確定経路を返さない (空) ところまでを担い、辺ラベル配置を呼ばない制御はビルド処理 (未実装) に残した (15g のゲートの `proceeds()` と同じ切り分け)。
- [15f の結果書](15f-routing-plan-result.md) §2 は「グループを `groups()` の順に `EdgeRouter.route` に渡し、結果と失敗を集約する 処理」を未実装とし、`RoutingGroup.edgeIds()` が `Diagnostics.fromRoutingFailure` の `requestEdgeIds` に使えるとしていた。本タスクでは要求の辺 ID (`request.edges()`) を使う形にした (`RoutingPlanner` の結果では `edgeIds()` と同じ)。結果書は完了時点の記録なので変えていない。`engine/README.md` の「未検証」の 15f の行だけを更新した。

## 11. developer 担当への引継ぎ事項 (ADR)

ADR が必要と判断した点、または記録を要請する点。

| 項目 | 内容 | 判断の請求 |
|---|---|---|
| ルーターの応答の契約違反の扱い | `EdgeRouter` の契約 (ADR-0002 決定5) のうち順序は要求せず、網羅 (欠落なし、要求にない辺なし) と非 null だけを検査して `IllegalArgumentException` / `NullPointerException` にした。診断にしなかったのは application が固有の診断コードを持たないため (ADR-0023 決定1)。黙って受け入れると辺を欠いた確定経路が公開される | 15f・15g の引継ぎ事項 (入力時の例外を ADR-0022 決定1 に明記するか) に含めるか。`EdgeRouter` の契約に「呼び出し側は順序を要求しない (辺 ID で対応付ける)」ことを明記するか (routing の契約の改訂) |
| `aborted` を独立した成分にした | グループ全体の失敗による中断は、診断だけからは導けない (コードを解釈しない限り)。停止の判断は `Diagnostics.hasErrors` で足り、`aborted` は説明のための補助情報 | なし (記録のみ)。ADR-0021 決定2 の「即時中断」を呼び出し側が知る手段として公開型に持たせるかは ADR-0022 決定1 (application の公開する結果) の範囲内と判断 |
| グループ内の診断の収集順を要求の辺の順に固定 | ADR-0023 決定4 は表示順だけを規定し、「実行時に収集した順序と表示順は異なり得る」とする。収集順をルーターの返却順でなく要求の順にしたのは、返却順が違う実装でも収集順を再現可能にするため | なし (記録のみ)。収集順を規定するなら ADR-0023 に「収集順は規定しない (表示順だけ)」と明記するか (15g の引継ぎ事項と同じ) |
| 全体の期限を設けない | 14a 未決点 5 の推奨案 (初期実装では設けない) どおりにした。`RoutingExecutor` は期限をかけず、routing の起動ごとのプロセス期限に任せる | なし (記録のみ)。cli やビルド処理で全体の期限を要するかはその設計で判断 |
| 空の要求のグループを呼ばない | `RoutingPlanner` の結果には空のグループはないので、手で組んだ計画のための余地にすぎない。`EdgeRouter` の契約 (空の要求は起動しない) と同じ規則 | なし |
| `engine/README.md` §3 と routing/via.md の旧規約 | 「現行の application は未実装」の文言が残っていた (§10)。`engine/README.md` は更新したが、`routing/via.md` は routing の設計書なので触れていない | 15j 手順4 の同期候補に `routing/via.md` の「application は未実装で」を追加するか |

## 12. 関連資料

- [15h-routing-execution.md](15h-routing-execution.md) (指示書)、[14-15-implementation-plan.md](14-15-implementation-plan.md) (全体計画、共通例 P2)、[15f-routing-plan-result.md](15f-routing-plan-result.md) (前のタスク。`RoutingPlan` と `RoutingGroup`)、[15g-fixed-gate-result.md](15g-fixed-gate-result.md) (FIXED 検査のゲートと `FixedGateResult.routes()`)、[15e-diagnostics-result.md](15e-diagnostics-result.md) (`Diagnostics.fromRoutingFailure` と整列)。
- [ADR-0021](../adr/0021-routing-execution-policy.md) 決定1・2、[ADR-0022](../adr/0022-application-policy.md) 決定2 の工程 5 と決定4、[ADR-0023](../adr/0023-diagnostic-policy.md) 決定2・3・4、[ADR-0002](../adr/0002-java-diagram-engine.md) 決定3・5 (`EdgeRouter` の契約)、[ADR-0011](../adr/0011-id-policy.md) 決定1・3・7 (辺 ID は辺どうしで一意、結果・診断は辺 ID で対応付ける、内部 ID を出さない)、[ADR-0020](../adr/0020-routing-node-policy.md) 決定2 (FIXED は検査のみ)。
- [application 開発者向け](../design/engine/application/developer-guide.md)、[application の概要](../design/engine/application/overview.md)、[配線の入出力と公開契約](../design/engine/routing/contract.md)、[ELK Libavoid との接続](../design/engine/routing/libavoid.md)、[エンジン開発ガイド](../../engine/README.md) の「グループ実行と結果・失敗の集約 (15h)」と「未検証」。
