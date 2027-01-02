# ADR-0026　application の工程 3〜6 の入口と停止条件を実装の形に具体化し、余白を出現の属性として渡す

- 決定日　2027-01-02
- 状態　採択。ADR-0022 (application-policy) と ADR-0023 (diagnostic-policy) を実装した結果決めた事項を記録し、ADR-0016 決定2 (registry の型属性)、ADR-0021 決定2、ADR-0022 決定2〜4、ADR-0023 決定1・4 の一部を改訂・補足する。これらの ADR の決定の本体は変えない。実装は結果書 `docs/plans/15f-routing-plan-result.md`、`15g-fixed-gate-result.md`、`15h-routing-execution-result.md`、`15i-application-flow-result.md`、結合は `15j-integration-result.md`。
- 対象　ADR-0016 決定2 (型属性に余白がない)、ADR-0021 決定2 (失敗の単位と継続)、ADR-0022 決定1 (解決済みモデルと application の対応付け)、決定2 の工程 3〜6、決定3 (辺ラベル配置の API)、決定4 (工程ごとの停止)、ADR-0023 決定1 (BuildDiagnostic の code と対象)、決定4 (表示順)。
- 計画　差分は本書だけに記す。実装の入口と部品の切り分けは各結果書、停止条件と試験名の対応は 15j の結果書 §16。
- 環境　Linux 6.18.58.1-microsoft-standard-WSL2 x86_64、OpenJDK 21.0.2 (GraalVM CE)、Maven 3.9.9、ELK 0.12.2 (同梱の libavoid-server Linux 版)。15j 完了時の `mvn -f engine/pom.xml clean verify` は 810 件、失敗 0 (結合 100 件)。

## 変更対象と差分

本文書は差分のみを記し、原文は書き換えない。

| 対象 | 変更前 | 変更後 (本書) |
|---|---|---|
| ADR-0016 決定2「registry は図形・辺の型 (形状、既定寸法、z、スタイル)」 | 余白は型属性にない。ADR-0006 決定9 は辺ごとの余白を決めないとした | 決定1。余白は出現ごとの属性として解決済みモデルが持ち、application が `Node.margin` に渡す。型の既定値の策定は registry の設計 (未決) |
| ADR-0022 決定1「application が解決済みモデルと各工程の結果を出現 ID・辺 ID で対応付け、各パッケージの入力に変換する」 | 入口の形は決まっていなかった | 決定2。入口は `BuildPipeline.run(BuildInput)`。`BuildInput` は `LayoutInput` と「出現 ID → z」「出現 ID → 余白」「辺 ID → z」「辺 ID → 辺ラベルの条件」と差し替え可能なルーター・辺ラベル配置を受け取る。新たな解決済みモデルの型は作らない |
| ADR-0022 決定3「layout は routing の型に依存せず、図形ラベルと文字計測処理を共有する」 | API の呼び出され方 (1 辺ずつか) は決まっていなかった | 決定3。辺ラベル配置は 1 辺 1 呼び出しで、application は差し替え可能な境界 (`EdgeLabeler`) を通して呼ぶ |
| ADR-0022 決定4「同一工程で検出できる診断を収集し、ERROR があれば次工程へ進まない」 | 配置の不成立と辺ラベル配置の不成立の重大度、z や余白が欠けた入力の扱いは明記されていなかった | 決定4。配置の不成功 (`LayoutDiagnostic`) と辺ラベル配置の不成立は ERROR。z・余白の欠落は 0 や既定値を補わず例外 (呼び出し側の前置条件) |
| ADR-0021 決定2「完了したグラフに辺単位の失敗がある … 後続グループへ進む」「グラフ全体の失敗 … 即時中断」 | ルーターの応答が要求と合わない場合の扱い、ビルド全体の期限は決まっていなかった | 決定5。応答の網羅 (欠落なし・要求にない辺なし) と非 null だけを検査して例外にする。返却順は要求しない。ビルド全体の期限は設けない |
| ADR-0023 決定4「application が以下の優先順位で整列し、cli はその順序を維持する」 | 整列をする時点は決まっていなかった | 決定6。整列は工程の終わりに 1 回。各工程の収集順は診断の表示順ではない。1 診断の targetIds の並びは並べ替えない (決定4 のまま) |

## 決定

1. **余白は出現ごとの属性として渡す (ADR-0016 決定2 を補足)。** 配線の余白 (経路が本体から離れる最低距離) は、registry の型 (既定値) → `diagram.yaml` の出現での上書り → 解決済みモデル、と供給し、application が辺ごとの `Node.margin` に渡す。layout は余白を加算しない (ADR-0017 決定5)。`obstacle` が false の Node の余白は使わない (ADR-0020 決定1)。型の既定値 (図形・辺の種類ごとの値) の策定は registry の設計で行い、本書では決めない。現行の試験値 (図形 4、注釈 8 など) は試験データであって型の既定ではない。
2. **入口は解決済みモデルの型を増やさず、既存の型を組み合わせる (ADR-0022 決定1 を具体化)。** application の入口 `BuildPipeline.run(BuildInput)` は、図 ID、`LayoutInput`、出現 ID → z、出現 ID → 余白、辺 ID → z、辺 ID → 辺ラベルの条件 (`EdgeLabelCondition`)、`EdgeRouter`、`EdgeLabeler` を受け取り、`BuildResult` (入力、`LayoutResult`、辺 ID → 確定経路、辺 ID → 配置済み辺ラベル、整列済み診断) を返す。原本形式 (YAML) を模倣した公開モデルは作らない。diagram は `LayoutInput` と 3 つの写像を組み立てる (diagram は未実装)。`LayoutInput.edges()` (`EdgeSpec`) が FIXED 検査に渡す明示方向の有無の正本を兼ねる (配置結果の `PlacedEdge` は明示方向の有無を持たない)。部品は「配置計画 (`RoutingPlanner`)」「FIXED 検査のゲート (`FixedGate`)」「グループ実行 (`RoutingExecutor`)」に分け、`EdgeRouter` と `FixedRouteValidator` は配線計画からは呼ばない。
3. **辺ラベル配置は 1 辺 1 呼び出しで、差し替え可能な境界を通す (ADR-0022 決定3 を具体化)。** layout の `EdgeLabelPlacer.place(EdgeLabelSpec)` を 1 辺ずつ呼ぶ。application は `EdgeLabeler` (1 メソッドの関数型インターフェース) を通して呼び、呼び出し回数と渡った点列を試験で検証できるようにする。ラベル付きの辺を辺 ID 順に 1 回ずつ、確定経路 (FIXED は元の点列、AUTO・VIA はルーターの経路) で呼ぶ。辺ラベルの条件は経路を除いた値 (`EdgeLabelCondition`) として持ち、呼び出し時に経路と組み合わせる。配置できた辺だけを結果に持つ。
4. **図形配置の不成立と辺ラベル配置の不成立は ERROR、z・余白の欠落は例外 (ADR-0022 決定4・ADR-0023 決定1 を補足)。** `LayoutDiagnostic` (severity を持たない配置の不成功) は LAYOUT の ERROR に変換する (ADR-0022 決定4「配置診断を返して停止する」による)。辺ラベル配置の不成立 (`FONT_UNAVAILABLE`、`UNREPRESENTABLE_COORDINATE`) は EDGE_LABEL_LAYOUT の ERROR にし、経路とラベルを公開しない。図形ラベルと同じ不成立なので同じ重大度にする。辺ラベルの警告 (不足・斜線・配置可能な線分なし、ADR-0024) は WARNING で続行する。解決済みモデルは全出現・全辺の z と余白を持つ前提 (ADR-0016 決定4) なので、欠落は 0 や既定値を補わず `IllegalArgumentException` にする (呼び出し側の前置条件の違反。application は固有の診断コードを持たない ADR-0023 決定1)。配置結果に診断が残る入力も拒む。
5. **ルーターの応答は網羅と非 null だけを検査し、ビルド全体の期限は設けない (ADR-0021 決定2 を補足)。** `RoutingResult.Completed` の結果が要求の全辺を過不足なくカバーし、null でなければ受け入れる。返却順は要求しない (application は辺 ID で対応付ける)。欠落・余分・null はルーター実装の契約違反として例外にする (黙って受け入れると辺を欠いた経路が成功として公開されるため)。ルーターが投げた例外はそのまま伝える。ビルド全体の期限は設けない。routing の起動ごとのプロセス期限 (既定 10 秒) で足り、グループ数は相異なる障害物集合の数 (高々相異なる z の値の数) で有限だからである。全体の期限を利用者が設定できるようにするかは未決。並列起動、リトライ、代替経路は設けない (ADR-0021 決定2 のまま)。
6. **整列は工程の終わりに 1 回行う (ADR-0023 決定4 を補足)。** 各工程 (配置、FIXED 検査、探索、辺ラベル配置) は収集順で診断を返し、入口が表示順に整列して結果に持つ。収集順 (グループの順、要求の辺の順) は表示順 (決定4 の 5 段階) とは異なり得る (共通例 P2 では収集順 NO_ROUTE → TIMEOUT、表示順 TIMEOUT → NO_ROUTE)。ルーターの返却順は収集順に入れない。中断した結果も整列する。1 診断の targetIds の並び (辺 ID を先頭に関連対象を元の順で続ける) は並べ替えない。

## 影響

- application の公開型 (`BuildInput`、`BuildResult`、`RoutingPlanInput`、`RoutingPlan`、`FixedGateInput`、`FixedGateResult`、`RoutingExecutionInput`、`RoutingExecutionResult`、`Diagnostics`、`BuildDiagnostic`、`Severity`、`Phase`) は状態を持たない (同期・ブロッキング、静的メソッド)。複数スレッドから同じ入力を渡せる。配線は `LibavoidEdgeRouter` が直列化するので並列には速くならない。
- 配線グループのキー (障害物の出現 ID 集合) は出現 ID 辞書順のリストで比較する。`Set.copyOf` は JVM 起動ごとに列挙順が変わるため、順序に意味を持つ場所には使わない (共通例 P1 の逆順入力と別 JVM 6 回の比較で一致を確認、15j)。
- 各グループの `RoutingRequest` には端点にならない false の Node も含めている (routing は使わず、結果は同じ。実装上の選択)。FIXED 検査の `FixedRouteValidator.Request` は障害物集合ごとに 1 つ作り、異なる集合を単一の禁止領域表で検査しない。
- 実プロセスで確認できた停止条件は「正常時に全工程を実行」と「列挙順に依らない」の 2 つ (15j)。配置の失敗、FIXED の ERROR、グラフ失敗、辺失敗、辺ラベルの不成立で止まることはプロセスなしの試験 (偽ルーター) で確認している。実プロセスで失敗を注入する方法は今後の課題。
- 未決定のまま残すもの: 余白の型既定値、ビルド全体の期限の利用者設定、実プロセスでの起動回数と所要時間の実測 (`ElkLayoutInvoker` がパッケージ私有で数えていない)、原本 (diagram) からの入力、Scene 以降の工程 (7〜10)。
