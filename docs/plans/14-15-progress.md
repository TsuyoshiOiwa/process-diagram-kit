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
- サブエージェントの報告だけでなく、レビュー側でも `clean verify` を再実行して件数を確認する。

## 進行状況

| タスク | 状態 | コミット | 試験 | 備考 |
|---|---|---|---|---|
| 14a | 完了 | `165d892` | 598 件 (基準) | ADR-0018〜0023 と計画・指示書を同じコミットに含めた。`docs/plans/14a-contracts-result.md` に差分表 (本番 28 行・試験 20 行) と未決点 6 件 |
| 15a | 完了 | `5daeee4` | 611 件 | コンテナを辺の両端に解決。差し戻し 1 回 (備考の 1 行) |
| 15d | **作業中** (サブエージェントが実装。未レビュー・未コミット) | — | — | 作業ツリーに `EdgeLabel*` 7 型、`PlacedEdgeLabel`、試験 2 クラス、`layout/edge-labels.md`、`layout/types.md` (新設。要確認) がある。`LayoutDiagnostic`・`LayoutEngine`・`LabelPlacer`・`LabelLine`・`LayoutChecks` も変更あり (要確認) |
| 15e, 15b, 15c, 15f, 15g, 15h, 15i, 15j | 未着手 | — | — | 下の「各タスクで決めた方針」を指示に含める |

着手前の基準: HEAD `a9f393a` で 598 件・失敗 0。15a 完了時点 (HEAD `5daeee4`) で 611 件・失敗 0・エラー 0・スキップ 0、javadoc 16 warnings (すべて validation、layout は 0)。環境は OpenJDK 21.0.2 (GraalVM CE)、Maven 3.9.9、WSL2。libavoid-server は ELK の JAR 同梱で結合試験は動く。

## 15d のレビュー観点 (次の作業)

結果書 `docs/plans/15d-edge-labels-result.md` が書かれているはずなので、それを読んでから差分を見る。

1. `LayoutDiagnostic` に severity を導入して「不成立」の既存の意味を変えていないか (変えていないこと。辺ラベルの警告は別型 `EdgeLabelWarning` + `EdgeLabelWarningCode` のはず)。
2. `layout/types.md` が何か。規約は「クラスごとの機械的な分割、未実装パッケージの空文書は作らない」とする。型の一覧だけであれば `edge-labels.md` か索引に統合する。
3. `LabelPlacer` のリファクタリングで図形ラベルの既存試験 (`LabelLayoutTest` など) の期待値が変わっていないか。`LabelLine` の変更内容。
4. ADR-0019 の例 (0,0)→(100,0)→(200,0)→(200,150): AUTO は第 3 線分で文字領域の中心 y = 75、FIRST は第 1 線分で中心 x = 50。逆方向でも ABOVE/BELOW/RIGHT/LEFT の意味が変わらないこと。
5. 線分の選択が文字寸法に依存しないこと。直進する経由点を保持すること。
6. 未決 4 点 (折返し幅、斜線、退化線分、両端余白と不足判定) が「14a の推奨案を採用案として実装」であり、Javadoc と備考に「採択済みの ADR に規定がない」ことが明記されていること。
7. 設計書にタスク番号がないこと。`layout/overview.md` の行数 (500 行を超えた場合は分割の判断を確認)。
8. `clean verify` を再実行して件数を確認する。

レビュー合格後: 15d としてコミットし、採用した値と根拠を **ADR-0024 (`0024-label-placement-policy.md`、ADR-0019 の差分)** として記録するか判断する (記録する場合は「更新ファイルには差分のみ」で、変更前・変更後・理由・根拠・影響を書く)。

## 各タスクで決めた方針 (依頼時に指示する)

- **15e** (application に `BuildDiagnostic`、`Severity`、`Phase` と変換・整列): 変換元は `LayoutDiagnostic(code, subjectId, message)`、validation の `Diagnostic(code, severity, diagramId, edgeId, end, subjectIds…)`、`RouteResult.Failed(edgeId, kind, reason)`、`RouteWarning(edgeId, kind, reason)`、`RoutingResult.Failed(kind, reason)` (辺 ID を持たない → 要求内の全辺 ID を昇順で `targetIds` にする)。`Phase` の宣言順は ADR-0023 決定1。後続で辺ラベル診断 (`EdgeLabelWarningCode`) を追加できる形にする。15d で決まった `EdgeLabelWarning` の型を見てから依頼する。
- **15b** (`Node` 統一、`RoutingShape`/`Obstacle` 廃止): (1) `FIXED_END_NOT_CONNECTABLE` は**削除**する (ADR-0010 決定4 の「コード名は変えない」は既存コードの改名を禁じるもので、ADR-0020 決定3 で発生条件が消えたコードの削除は別。残る 6 コードの名前は変えない)。(`DiagnosticTest` は 7 コード→6 に更新、`validation/fixed.md` に理由を記録) (2) 試験データの「ラベル」を障害物にする例 (`RoutingFixtures.LABEL`、ID `GTW-001002.label`、`F06_ラベル…` など) は、**端点にならない true の図形 (注釈など) に改名**する。15j の受入試験「ラベル障害物を必須とする現行コードが残っていないこと」に適合するため。座標・経路の期待値は変えない。旧 ID・旧試験名 → 新の対応表を結果書に残す。14a の差分表 `docs/plans/14a-contracts-result.md` §2 の M1〜M26・T1〜T18 を移行対象の一覧として渡す。
- **15c** (通過可能な接続先を ELK に渡す): 実プロセスの結合試験で確認する。成立しない場合は 15b と合わせた完了を保留し、最小の再現入力を残す。15b と一緒にコミット。
- **15f** (障害物判定と配線グループ): 15a の結果 (辺の両端は図形またはコンテナ) を受けて、`LayoutResult.containers` と `shapes` の両方を `Node` にする。余白は解決済みモデルの属性 (14a 未決点 4、15i では試験データで 4 を仮置き)。`layout/overview.md` の 1.2 にある `z >= 0` → `Node`/`Obstacle` の文言を ADR-0018・0020 に更新する (15a では変えなかった)。
- **15g** (FIXED 検査ゲート): `PlacedEdge` は明示方向の有否を持たないので、解決済みモデル (`EdgeSpec.sourceSide()` など) と ID で対応付けて `FixedEnd` に渡す。異なる z の FIXED は集合ごとに `FixedRouteValidator.Request` を分ける。
- **15h** (グループ実行): ビルド全体の期限は**設けない** (14a 未決点 5)。偽の `EdgeRouter` で P2 を再現する。
- **15i** (工程の接続): application の公開型は状態を持たない (14a 未決点 6)。Javadoc にスレッド安全性を記す。`application/overview.md` の 1.4 対応状況と 2.2・2.3 を実装に合わせて更新する。
- **15j** (結合試験と文書の同期): 手順4 で `.opencode/skills/pdk-engine-dev/SKILL.md` (初回 PoC のラベル障害物) と `.opencode/agents/developer.md` (`z >= 0`) の旧規約を見つけさせ、報告させる。**この 2 つは開発担当が修正する** (サブエージェントに編集させない)。`engine/README.md` の mermaid 図 `F -->|回避対象| G` と「極力回避は未決定」の記述も同期対象。

## developer 担当の引継ぎ事項 (ADR)

- 15d 完了後: ADR-0019 の未決定事項 (折返し幅、斜線、退化線分、両端余白と不足判定) の採用案を ADR-0024 として記録するか判断。
- 15f・15i 完了後: 余白値の供給元 (registry 型既定 → 出現上書き → `Node.margin`) を ADR-0016 決定2 の差分として記録するか判断。
- 上記以外で採択済み ADR の範囲を超える判断に出会ったら、その時点で新しい ADR を作る (番号は `docs/adr/` の最大番号の次。`0001-v0.5.0-…` は別プロジェクト)。
