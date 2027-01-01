# 15i　解決済み入力から辺ラベルまでの工程を接続する　結果書

- 指示書　[15i-application-flow.md](15i-application-flow.md)
- 状態　完了。試験はプロセスなし (図形配置と辺ラベル配置は本物、配線は偽の `EdgeRouter`)。実際の libavoid との結合は 15j。
- ブランチ `develop`、着手時の HEAD `e329c80` (前の作業者の成果は未コミット。コミットは管理側が行う)

## 1. 実装したもの

application パッケージの公開型 5 つと `Diagnostics` の変換メソッド 3 つ。layout・routing・validation・geometry は変えていない (Javadoc も変えていない)。

| 型 | 役割 |
|---|---|
| `BuildPipeline` | 入口。`static BuildResult run(BuildInput)`。状態を持たない (フィールドなし)。図形配置 → 配線計画と FIXED 検査 → 配線 → 辺ラベル配置を順に呼ぶ |
| `BuildInput` | 入力レコード `BuildInput(diagramId, layout, shapeZ, shapeMargin, edgeZ, edgeLabels, router, labeler)`。不変、写像は不変コピー |
| `BuildResult` | 結果レコード `BuildResult(input, layout, routes, labels, diagnostics)` と `hasErrors()`。不変、構築時検査あり |
| `EdgeLabelCondition` | 辺ラベルの解決済みの文字条件と配置パターン `(text, fontSize, lineHeight, wrapWidth, pattern)` (確定経路を除く `EdgeLabelSpec`)。`spec(edgeId, route)` で経路と組み合わせる |
| `EdgeLabeler` | 辺ラベル配置の境界 (`EdgeLabelResult place(EdgeLabelSpec)`)。本番は `new EdgeLabelPlacer()::place` |
| `Diagnostics.fromEdgeLabelWarning` / `fromEdgeLabelFailure` / `fromEdgeLabelResult` | `EdgeLabelWarning` は EDGE_LABEL_LAYOUT の WARNING、`EdgeLabelResult.failure()` は同じ工程の ERROR に変換する。図形配置の `fromLayout` (LAYOUT) とは分ける |

現行の契約は [application 開発者向け](../design/engine/application/developer-guide.md) の「ビルドの入口」「ビルドの入力」「ビルドの結果」「ビルドの処理順」「守る条件」「備考」と [application の概要](../design/engine/application/overview.md) の「1.4 対応状況」「2.1 最小の呼び出し例」「2.2 公開型の索引」「3.3 入力時の例外」「4.1 結果の受け取り方」「5.2 停止条件」「6. 実行特性と制約」。契約の正本は Javadoc。

## 2. 設計判断

- **入口の形と diagram との接続点。** `BuildPipeline.run(BuildInput)` → `BuildResult`。`BuildInput` は `LayoutInput` をそのまま成分に持ち、layout が受け取らない属性 (図 ID、出現と辺の z、出現の余白、辺ラベルの条件) を出現 ID・辺 ID の写像で渡す。diagram が未実装なので、原本 (YAML) の形式を模倣した公開モデル (解決済みモデルの型) は作らなかった (指示書の手順 1)。diagram が実装されたあとは、解決済みモデル → `LayoutInput` と属性の写像の変換を application に加える。入口の形と契約は変わらない (ADR-0022 決定2 の工程 3 の「`LayoutInput` を作る」はこの変換に当たる)。`layout.edges()` が FIXED 検査の明示方向の正本を兼ねる (`FixedGateInput.edgeSpecs` に同じリストを渡す)。`edgeLabels` のキーは `layout.edges()` にある辺 ID でなければ構築時に `IllegalArgumentException` (辺ラベルは辺に属する)。z・余白の欠落は補わない (`RoutingPlanner` が例外)。
- **`EdgeLabeler` の境界。** `EdgeLabelPlacer` は final で状態を持たないため、1 メソッドのインターフェース `EdgeLabeler` を `BuildInput.labeler` として受け取る (ルーター `EdgeRouter` と同じ扱い)。ラベル付きの辺 (AUTO・VIA・FIXED を区別しない) を `LayoutResult.edges()` の順 (辺 ID の辞書順) に 1 回ずつ、確定経路の点列と組み合わせた `EdgeLabelSpec` (`EdgeLabelCondition.spec(edgeId, route)`) で呼ぶ。境界の実装が null を返せば `NullPointerException`、別の辺 ID の結果を返せば `IllegalArgumentException` (いずれも実装の誤り)。
- **停止条件 (ADR-0022 決定4)。** 配置診断に ERROR があれば配線計画・FIXED 検査・ルーター・辺ラベル配置を呼ばない (成功した要素だけで進まない)。`FixedGateResult.proceeds()` が `false` ならルーターを呼ばない (外部プロセスを起動しない)。配線の診断に ERROR があれば辺ラベル配置を呼ばない (辺失敗もグラフ全体の失敗も同じ)。WARNING だけなら次の工程へ進む。どの場所で止まっても診断は失われず、`routes` と `labels` は空で、`Diagnostics.sorted` を最後に 1 回呼んで返す (`BuildResult` の構築時検査が「ERROR があるのに経路やラベルを持つ結果」と「経路のないラベル」を拒否する)。
- **辺ラベルの不成立を ERROR にした点 (採択済みの ADR に規定がない)。** `EdgeLabelWarning` は WARNING のまま (ADR-0019 決定3、ADR-0022 決定4)。`EdgeLabelResult.failure()` (`LayoutDiagnostic`。フォントが読めない、座標を表せない) は「配置できないので要素を結果から除く」ことを表すため、図形配置の診断と同じく EDGE_LABEL_LAYOUT の ERROR にし、経路とラベルを公開しない (ラベルの欠けた図を出力しない。ADR-0016 決定8)。不成立の辺があっても他の辺の配置は続け、検出できる診断をすべて集める。ADR-0022 決定4 の表に辺ラベル配置の不成立の行はなく、警告のみの場合 (続行) だけが決まっている。ADR への記録 (ADR-0022 決定4 の差分) は開発担当の判断で依頼する。
- **経路の過不足は `IllegalStateException`。** 配線計画が辺を配線方式で分割し、FIXED 検査とグループ実行が成功時にグループの全辺の経路を返すので、配置に成功した辺の経路が欠けたり両方に現れたりすることはない。起きた場合は各工程の契約が壊れているので、呼び出し側の誤り (`IllegalArgumentException`) でも図の内容の不成立 (診断) でもなく `IllegalStateException` にした (黙って辺を欠いた経路を公開しない)。この分岐は試験できていない。
- **`labels` は配置できた辺だけ。** `EDGE_LABEL_NO_USABLE_SEGMENT` の警告で置けなかった辺は `labels` に入らない (ラベルのない辺と区別する呼び出し側は `input.edgeLabels()` と `labels` のキーを比べる)。null の値を認めないので写像は不変。
- **スレッド安全性・起動回数・期限 (14a の未決点 5・6)。** 公開型は状態を持たない (`BuildPipeline` はフィールドなしの静的メソッド、`BuildInput`・`BuildResult`・`EdgeLabelCondition` は不変)。同時に使う `EdgeRouter` と `EdgeLabeler` の実装のスレッド安全性はその実装に従う。ルーターの呼び出しは空でない探索グループごとに 1 回 (最小辺 ID 順)、配置診断や FIXED 検査の ERROR があれば 0 回。辺ラベル配置はラベル付きの辺ごとに 1 回、配線の ERROR があれば 0 回。ビルド全体の期限は設けない (各呼び出しにはルーターの実装のプロセス期限が適用される)。

## 3. 試験

- `BuildPipelineTest` 19 件 (プロセスなし。図形配置は本物の `LayoutEngine`、配線は呼ばれた要求を記録して脚本どおりの応答を返す偽の `EdgeRouter`、辺ラベル配置は本物の `EdgeLabelPlacer` を包んで呼び出し回数・順序・点列を記録する `EdgeLabeler`)。期待値は手計算 (共通例 P1・P2)。
  - 受入 1 (配置での停止と警告のみでの続行): `図形2件の配置失敗で…`、`FIXEDのERRORで探索0回…`、`警告だけなら次工程へ進み…`
  - 受入 2 (配線の失敗と成功時のラベル): `共通例P2_…`、`辺失敗だけでもグラフ失敗だけでも…`、`成功時はAUTO_VIA_FIXEDいずれのラベルも…`、`経路は配置済みの全辺を過不足なく…`
  - 受入 3 (辺なし・FIXED のみ・ラベルなし、ラベルの文言への非依存): `辺なしは全工程を素通りする…`、`FIXEDだけは探索0回で…`、`ラベルなければ辺ラベル配置は0回…`、`ラベルの文字列を変えてもLayoutResultと配線要求は変わらない`
  - 契約と例外: `辺ラベルの不成立はERRORで…`、`配置可能な線分がない辺は…`、`診断は表示順に整列済みで不変…`、`辺ラベル配置がnullや別の辺の結果を返したら…`、`入力のnull_空白の図_ID_入力にない辺のラベル…`、`辺ラベルの条件は経路と組み合わせてEdgeLabelSpecを作る…`、`結果は不変で_経路のないラベルやERROR時の経路は持てず…`
- `DiagnosticsTest` +3 件: `EdgeLabelWarningは…`、`EdgeLabelResult_failureは…`、`EdgeLabelResultは警告を並び順に…` (既存の `nullとnull要素を拒否する` に辺ラベル配置の変換を加えた)。
- **今回追加した 1 件。** `成功時の診断は表示順に整列済み_収集順とはROUTING内の並びが異なる` (`BuildPipelineTest`)。前の作業者の変異確認で「整列せず収集順で返す」変異が検出されなかった。既存の `診断は表示順に整列済みで不変…` は ERROR 1 件だけなので整列の有無が区別できず、`警告だけなら次工程へ進み…` は収集順 (工程の順) と表示順が一致していた。追加した試験は FIXED の侵入警告 (FIXED_VALIDATION)、配線の警告 2 件 (ROUTING。探索グループ [flow-001, flow-004] の flow-004 と、次のグループ [flow-003] の flow-003)、辺ラベルの警告 2 件 (EDGE_LABEL_LAYOUT) を混ぜる。収集順では ROUTING がグループの順 (flow-004 → flow-003) に並び、表示順では targetIds の辞書順 (flow-003 → flow-004) に入れ替わるので、整列を省くと失敗する。整列後の並び (工程順 FIXED_VALIDATION → ROUTING → EDGE_LABEL_LAYOUT) と、収集順の ROUTING の並びが結果に現れないことの両方を確かめる。変異スクリプトは使っていない (§6)。

## 4. 検証結果

環境は OpenJDK 21.0.2 (GraalVM CE)、Maven 3.9.9、WSL2、libavoid-server v0.3.1 Linux 版。

| コマンド | 結果 |
|---|---|
| `mvn -f engine/pom.xml clean test -DexcludedGroups=integration` | 710 件、失敗 0、エラー 0、スキップ 0 (前の作業者の成果を復元した時点で 709 件。追加した 1 件で 710) |
| `mvn -f engine/pom.xml clean verify` | 806 件、失敗 0、エラー 0、スキップ 0 (着手前の HEAD は 784 件。+22 = `BuildPipelineTest` 19 + `DiagnosticsTest` 3。うち 96 件は実プロセスを起動する結合試験) |
| `mvn -f engine/pom.xml javadoc:javadoc` | 16 warnings (すべて validation の既存。application は 0) |
| `git diff --check` | 問題なし |
| 設計書のタスク番号 (`grep -rn -E '14a\|15[a-j]' docs/design/engine --include=*.md` から結果書へのリンクを除いたもの) | 0 件 (開発者向けに 1 箇所「15h の判断と同じ」と書かれていたので「ルーターの差し替えと同じ扱い」に直した) |

## 5. 未検証事項

- 実際の libavoid との結合は最後のタスク (15j)。`LibavoidEdgeRouter` と `EdgeLabelPlacer` を `BuildInput` に渡して原本から Scene 直前まで通すこと、実プロセスでの起動回数がグループ数に一致すること (配置診断や FIXED の ERROR で 0 回であること)、実プロセスの経路を辺ラベル配置に渡したときの見え方 (斜線の警告、不足の警告) は未実施。
- 経路の過不足の分岐 (`IllegalStateException`) は配線計画と各工程の契約からは起こらず、試験できていない (コード確認のみ)。
- `BuildInput` を diagram の解決済みモデルから組み立てる処理、余白と折返し幅と配置パターンの供給源 (型の既定値) は未実施・未決 (diagram・registry は未着手。試験では余白 4 を仮置き)。
- 辺ラベルの不成立を ERROR にした判断、入口の形 (`LayoutInput` を含む)、`EdgeLabeler` の境界、`labels` は配置できた辺だけ、経路の過不足の例外型は、採択済みの ADR に規定がない。ADR への記録は開発担当の判断。
- 実図での見え方、実図の規模での呼び出し回数、日本語の ID を含む図での表示順は未確認。

## 6. 作業の中断と復元の記録

- 前の作業者は本番コード、試験 (`BuildPipelineTest` 18 件、`DiagnosticsTest` +3 件)、開発者向け設計書を実装した時点で中断した。中断の直前に変異確認 (本番コードを文字列として埋め込んで書き換えるスクリプト) を行っており、変異 1 件が `BuildResult.java` に残っていた。
- 管理側がレビュー時に `BuildResult.java` を復元し、`mvn -f engine/pom.xml clean test -DexcludedGroups=integration` で 709 件・失敗 0 を確認した。
- 変異スクリプトは本番コードや試験コードを文字列として埋め込んで書き換えるため、中断時に復元が残る。**以後、変異スクリプトは使わない。** 変異への感受性は、試験の設計 (期待値と収集順の違いを試験に明記する) とレビューで確認する。
- 再開後の作業: 試験 1 件の追加 (§3)、開発者向け設計書の見直し (タスク番号の除去 1 箇所、呼び出し回数の表の文言、確認する試験の表に追加試験を追加)、利用者向け設計書 (`overview.md`) の 1.4・2.1・2.2・3.3・4.1・4.2・5.2・6・7・8 と冒頭の実装状況の更新、索引 (`docs/design/engine/README.md`、`docs/design/engine/overview.md`) の更新、`engine/README.md` の §6 と 15i の節、この結果書の作成。本番コードは変えていない (Javadoc の誤りは見つからなかった)。
