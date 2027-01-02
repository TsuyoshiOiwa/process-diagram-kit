# 14–15 実装の進行管理 (引き継ぎメモ)

対象は [14-15-implementation-plan.md](14-15-implementation-plan.md) の 14a と 15a〜15j。このファイルは開発担当 (管理・レビュー側) が進行を記録するためのもので、各タスクの詳細は指示書と結果書 (`docs/plans/*-result.md`) を読む。タスクの実施はサブエージェントに委ね、開発担当は管理・レビューとコミット、ADR の追加だけを行う。

## 進め方の方針

- 同じ作業ツリーでは `engine/target/` と索引文書を複数の作業者が競合するため、**依存順に順次**進める。推奨順: 14a → 15a → 15d → 15e → 15b → 15c → 15f → 15g → 15h → 15i → 15j。
- サブエージェントには **コミット (git add / commit) と ADR の作成・編集を禁止**し、作業ツリーに変更を残させる。レビュー合格後に開発担当が 1 タスク 1 コミットで区切る。**15b と 15c だけは揃ってから一緒にコミット**する (計画書の「途中状態を製品の対応済み仕様としない」)。
- 各タスクの依頼は `subagent` ツール (general) で行い、完了報告後に差分をレビューする。差し戻しは同じ sessionID に送る。
- 基準の取得と再現には `/tmp/opencode/pdk-run-verify.sh <ログ>` (clean verify と surefire の集計) を使う。シェルの引用の入れ子は失敗するので、複雑なコマンドはスクリプトファイルにする。

## レビューで学んだこと (次回も適用)

- 設計書 (`docs/design/engine/**`) にタスク番号 (14a、15a〜15j) を書かせない (文書規約の「パッケージ単位の進捗は書かない」)。担当タスクは結果書に置く。**結果書への相対リンクは許可** (`14a-contracts-result.md` などのファイル名に番号が含まれるのは構わない)。確認は `grep -n -E '14a|15[a-j]' <設計書> | grep -v -E 'contracts-result|implementation-plan|edge-labels-result'` の 0 件。
- 14a で変更した行に旧規則 (`z >= 0`) が残るのは矛盾なので、その行だけは更新する。他の既存文書の旧規約は 15j 手順4 で同期する。
- 「備考」は未決定の事項を書く節。採択済みの判断 (ADR-0018・0019・0020) を「設計時」「未決」のように残させない。
- 追加試験の期待値は手計算で検算する (15a では 8 件すべて一致した)。
- サブエージェントの報告だけでなく、レビュー側でも `clean verify` を再実行して件数を確認する。**`clean` のない `mvn test` は当てにならない** (VS Code の Java 言語サーバーが `engine/target/classes` に書き込むため。15f の指摘)。
- 不変の集合に `Set.copyOf` を使わない (JVM 起動ごとに列挙順が変わる。`LinkedHashSet` の変更不可コピーで ID 順に固定する。15f の指摘)。
- サブエージェントが利用上限で中断されたら (state: error)、作業ツリーの状態を確認してから**同じ sessionID に再開を指示**する (15d・15f で実績)。まず現状の試験成否を確認させ、未完成の試験・設計書・結果書を完了させる。
- **出力ループで壊れたら (同じ記号が大量に出続けるなど)**: 状態報告を求めず (返らない)、新しいセッションで残りを依頼する (15i で実績)。**変異スクリプト (本番コードを文字列置換で書き換えて戻す方式) は使わせない**。中断すると変異が本番コードに残る (15i で `BuildResult` の 1 箇所に残った)。代わりにレビュー側が差分と試験名で確認する。1 セッションに詰め込みすぎない (15i は実装・試験・設計書・変異を 1 回で依頼して壊れた。残りは「読むもの」を 6 点に絞って新しいセッションで完成できた)。
- 15i の入口: `BuildInput(diagramId, LayoutInput layout, shapeZ, shapeMargin, edgeZ, edgeLabels, EdgeRouter router, EdgeLabeler labeler)`。15j の結合試験は `LibavoidEdgeRouter` と `new EdgeLabelPlacer()::place` を渡して共通例 P1 を通す。`BuildResult.routes()` は配置に成功した全辺の確定経路、`labels()` は配置できた辺だけ、`diagnostics()` は整列済み。

## 進行状況

| タスク | 状態 | コミット | 試験 | 備考 |
|---|---|---|---|---|
| 14a | 完了 | `165d892` | 598 件 (基準) | ADR-0018〜0023 と計画・指示書を同じコミットに含めた。`docs/plans/14a-contracts-result.md` に差分表 (本番 28 行・試験 20 行) と未決点 6 件 |
| 15a | 完了 | `5daeee4` | 611 件 | コンテナを辺の両端に解決。差し戻し 1 回 (備考の 1 行) |
| 15d | 完了 | `841f854` | 635 件 | 利用上限で中断 → 同じセッションに再開させて完了。`EdgeLabelPlacer.place(EdgeLabelSpec)` と 7 型、`layout/edge-labels.md`、`layout/types.md` (overview.md の 2.3 のクラス図を 500 行の目安で分離) |
| 15e | 完了 | `02e604c` | 665 件 | `BuildDiagnostic`、`Severity`、`Phase`、`Diagnostics` (変換・`DISPLAY_ORDER`・`sorted`・`hasErrors`)。辺ラベル警告の変換は 15i で追加 |
| 15b + 15c | 完了 (一緒にコミット) | `b0457bd` | 723 件 (結合 96) | `Node(id, body, margin, obstacle)`、`FIXED_END_NOT_CONNECTABLE` 削除、試験データの「ラベル」を注釈に改名。バッファは「ポートを持つ true の Node」の最大余白 + 0.5 (旧実装と同じ入力で同じ結果)。`EndpointDummy` (`__end__{ID}#{向き}#{x},{y}`)。P1 の flow-001 と flow-004 を同じグラフで実プロセス確認 |
| 15f | 完了 | `0cee430` | 746 件 | 利用上限で中断 → 再開。`RoutingPlanner.plan(RoutingPlanInput(layout, shapeZ, shapeMargin, edgeZ))` → `RoutingPlan`。z・余白の欠落は例外、`Set.copyOf` の順序は使わない |
| 15i | 完了 | `96c7069` | 806 件 | `BuildPipeline.run(BuildInput)` → `BuildResult`。前の作業者が出力ループで壊れ、変異スクリプト (本番コードを書き換えて戻す方式) の中断で `BuildResult` に変異 1 件が残った → スクリプトの置換前の文字列で復元し 34 定義を照合。残りは新しいセッションで完成 (試験 1 件、設計書、結果書) |
| 15j | 完了 | `c518ee2` | 810 件 (結合 100) | 2 つのセッションに分けて実施 (15j-1 結合試験、15j-2 設計書の同期と結果書)。共通例 P1 を実際の LibavoidEdgeRouter と EdgeLabelPlacer で通し、逆順入力と別 JVM 6 回で一致。結果書 `docs/plans/15j-integration-result.md` |
| ADR | 完了 | `a02f54e` | — | ADR-0024 (ADR-0019 の差分)、ADR-0025 (ADR-0006・0010・0011 の差分と ADR-0003 の実測)、ADR-0026 (application の入口と停止条件、余白) を記録 |
| `.opencode/` の旧規約 | **未着手 (ユーザー確認待ち)** | — | — | 下の「残作業」。14–15 の実装は完了 |

**14–15 実装計画の全タスク (14a、15a〜15j) は完了。** 着手前の基準: HEAD `a9f393a` で 598 件・失敗 0。完了時点 (HEAD `a02f54e`) で 810 件・失敗 0・エラー 0・スキップ 0、javadoc 16 warnings (すべて validation)。環境は OpenJDK 21.0.2 (GraalVM CE)、Maven 3.9.9、WSL2、libavoid-server Linux 版 (ELK の JAR 同梱)。

## 残作業 (14–15 の範囲外または開発担当の管理下)

- `.opencode/skills/pdk-engine-dev/SKILL.md` の 33 行目 (初回 PoC の「ラベルを独立した非接続の障害物にしたケース」→ ADR-0019 決定1 でラベルは障害物にしない) と 43 行目 (「図形の `z >= 0` を application が障害物の選別に使う (ADR-0016 決定10)」→ ADR-0018 決定1 の `shape.z > flow.z`)、`.opencode/agents/developer.md` の 21 行目 (「図形は `z >= 0` を障害物とする (ADR-0016)」→ 同じ)。**担当定義とスキルを変えるため、修正内容をユーザーに確認してから行う。**
- 設計書の見出しアンカーで「・」の有無が混在 (`#座標・境界` など。GitHub の挙動は未確認)。
- 後続タスク (Scene、Scene 幾何検査、render、registry・diagram・cli) への引継ぎは `docs/plans/15j-integration-result.md` と `docs/plans/14-15-implementation-plan.md` の「後続に渡す範囲」。

### 15g 以降で使う型 (15e・15f の成果)

- `Diagnostics.fromLayout / fromValidation / fromRouteFailure / fromRouteWarning / fromRoutingResult(RoutingResult, List<EdgeId>)`、`DISPLAY_ORDER`、`sorted`、`hasErrors`。辺ラベル警告 (`EdgeLabelWarning(code, edgeId, message)`) と辺ラベル配置の不成立 (`EdgeLabelResult.failure()` は `LayoutDiagnostic`) の変換はまだない → 15i で `Diagnostics` にメソッドを追加する (警告は EDGE_LABEL_LAYOUT の WARNING、不成立は ERROR で Scene に進まない)。
- `RoutingPlan.edgeObstacles()` (辺 ID → 障害物 ID 集合、FIXED を含む)、`groups()` (`RoutingGroup(edgeIds, obstacleIds, request)`)、`fixedGroups()` (`FixedGroup(edgeIds, edges (PlacedEdge), obstacleIds, nodes)`)。グループ内は辺 ID 順、グループ間は最小辺 ID 順。
- `FixedGroup` は `PlacedEdge` と `Node` を持つが、明示方向の有無は `PlacedEdge` にない → 15g は解決済みモデル (`EdgeSpec.sourceSide()` など) を辺 ID で対応付けて `FixedEnd` を組む。

## 15j で残っている旧規約の位置 (15f 時点。手順4 で同期する)

- 索引 `docs/design/engine/README.md`「全体」の行の `z >= 0`。改訂案内には ADR-0018〜0023 を追加済み (14a のコミット)。
- `engine/README.md` §3 の mermaid 図 `F -->|回避対象| G` と「極力回避は未決定」の記述 (routing/overview.md 1.4、contract.md、developer-guide.md、libavoid.md、fixed.md、索引の layout の行)、§6 の 13 の設計時の記録、「未検証」の `PlacedLabel.ink()` を `Obstacle` にした実図の配線、z の境界 (−1 と 0)。
- `PlacedLabel` の Javadoc「application が障害物にするかどうかを別途判断する」(ADR-0019 決定1 で除外に決定)。
- `.opencode/skills/pdk-engine-dev/SKILL.md` (初回 PoC のラベル障害物) と `.opencode/agents/developer.md` (`z >= 0`) は**開発担当が修正する** (サブエージェントに編集させない)。
- 設計書の見出しアンカーで「・」の有無が混在 (`#座標・境界` など。GitHub の挙動は未確認。15c の指摘)。

## 各タスクで決めた方針 (依頼時に指示する)

- **15e** (application に `BuildDiagnostic`、`Severity`、`Phase` と変換・整列): 変換元は `LayoutDiagnostic(code, subjectId, message)`、validation の `Diagnostic(code, severity, diagramId, edgeId, end, subjectIds…)`、`RouteResult.Failed(edgeId, kind, reason)`、`RouteWarning(edgeId, kind, reason)`、`RoutingResult.Failed(kind, reason)` (辺 ID を持たない → 要求内の全辺 ID を昇順で `targetIds` にする)。`Phase` の宣言順は ADR-0023 決定1。後続で辺ラベル診断 (`EdgeLabelWarningCode`) を追加できる形にする。15d で決まった `EdgeLabelWarning` の型を見てから依頼する。
- **15b** (`Node` 統一、`RoutingShape`/`Obstacle` 廃止): (1) `FIXED_END_NOT_CONNECTABLE` は**削除**する (ADR-0010 決定4 の「コード名は変えない」は既存コードの改名を禁じるもので、ADR-0020 決定3 で発生条件が消えたコードの削除は別。残る 6 コードの名前は変えない)。(`DiagnosticTest` は 7 コード→6 に更新、`validation/fixed.md` に理由を記録) (2) 試験データの「ラベル」を障害物にする例 (`RoutingFixtures.LABEL`、ID `GTW-001002.label`、`F06_ラベル…` など) は、**端点にならない true の図形 (注釈など) に改名**する。15j の受入試験「ラベル障害物を必須とする現行コードが残っていないこと」に適合するため。座標・経路の期待値は変えない。旧 ID・旧試験名 → 新の対応表を結果書に残す。14a の差分表 `docs/plans/14a-contracts-result.md` §2 の M1〜M26・T1〜T18 を移行対象の一覧として渡す。
- **15c** (通過可能な接続先を ELK に渡す): 実プロセスの結合試験で確認する。成立しない場合は 15b と合わせた完了を保留し、最小の再現入力を残す。15b と一緒にコミット。
- **15f** (障害物判定と配線グループ): 15a の結果 (辺の両端は図形またはコンテナ) を受けて、`LayoutResult.containers` と `shapes` の両方を `Node` にする。余白は解決済みモデルの属性 (14a 未決点 4、15i では試験データで 4 を仮置き)。`layout/overview.md` の 1.2 にある `z >= 0` → `Node`/`Obstacle` の文言を ADR-0018・0020 に更新する (15a では変えなかった)。
- **15g** (FIXED 検査ゲート): `PlacedEdge` は明示方向の有否を持たないので、解決済みモデル (`EdgeSpec.sourceSide()` など) と ID で対応付けて `FixedEnd` に渡す。異なる z の FIXED は集合ごとに `FixedRouteValidator.Request` を分ける。
- **15h** (グループ実行): ビルド全体の期限は**設けない** (14a 未決点 5)。偽の `EdgeRouter` で P2 を再現する。
- **15i** (工程の接続): application の公開型は状態を持たない (14a 未決点 6)。Javadoc にスレッド安全性を記す。`application/overview.md` の 1.4 対応状況と 2.2・2.3 を実装に合わせて更新する。
- **15j** (結合試験と文書の同期): 手順4 で `.opencode/skills/pdk-engine-dev/SKILL.md` (初回 PoC のラベル障害物) と `.opencode/agents/developer.md` (`z >= 0`) の旧規約を見つけさせ、報告させる。**この 2 つは開発担当が修正する** (サブエージェントに編集させない)。`engine/README.md` の mermaid 図 `F -->|回避対象| G` と「極力回避は未決定」の記述も同期対象。

## developer 担当の引継ぎ事項 (ADR) — 15j の完了後に ADR-0024 以降としてまとめて記録

記録する場合は「更新ファイルには差分のみ」(対象の ADR と章、変更前と変更後、理由と根拠、影響)。既存の ADR は書き換えない。

- **ADR-0019 の差分 (15d)**: 辺ラベルの未決定事項の採用案。折返し幅は明示時のみ (線分長から決めない)、斜線は主軸で扱いパターンの BELOW/LEFT を図上の下/左として置いて警告 (判定は座標の完全一致)、退化線分は候補から外す、両端余白 0 と不足判定式。配置パターンは record で既定 `DEFAULT` のみ、集合は registry が定義。
- **ADR-0006 決定6 の差分 (15b)**: 探索用バッファは「ポートを持つ true の Node の最大余白 + 0.5」。端点にならない true は事前拡張、false は数えない。
- **ADR-0010 決定4 の差分 (15b)**: `FIXED_END_NOT_CONNECTABLE` を削除 (7 → 6 コード)。残る名前と重大度は不変。
- **ADR-0011 決定6 の補足 (15c)**: 内部 ID の希望名 `__end__{ノード ID}#{向き}#{x},{y}` (接続点の仮想要素)。
- **ADR-0003 決定3 の未決・検証事項 (15c)**: 同じ接続点に戻る AUTO/VIA 自己ループは true/false にかかわらずグラフ全体の `PROTOCOL_ERROR` になり、同じグラフの他の辺も返らない (実測)。辺単位で拒否する改善は未決。
- **ADR-0016 決定2 の差分 (15f・15i)**: 余白は出現ごとの属性 (`shapeMargin`) として `Node.margin` へ渡す。型の既定値の策定は registry の設計 (未決)。
