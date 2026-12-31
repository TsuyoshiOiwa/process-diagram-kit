# 11a　文書・コメント規約の導入結果

- 実施日　2026-12-30。指示書 `docs/plans/11a-documentation-policy.md`。
- 変更は文書 3 件 (索引の新設、開発ガイドに 1 行、本結果書)。Java・試験・pom.xml・ADR・AGENTS.md・.opencode は変更していない。コミットはしていない。

## 対象と変更

| 項目 | 内容 |
|---|---|
| 基準 HEAD | `d95077602feda7a08d19cbaf1245621160e9468b` (`develop`)。指示書の基準 `f2d6b1b` より後 (ADR-0013 などを含む)。切り戻しはしていない |
| `docs/design/engine/documentation-policy.md` | 作業前から未追跡で配置済み (98 行、9,870 バイト、sha256 `a04adc2e…b394b64`)。**再配置も内容変更もしていない** |
| `docs/design/engine/README.md` | 新設。指示書の手順3-2の本文をそのまま使った (リンクは標準配置) |
| `engine/README.md` | 「1. 最初に見る場所」の表に 1 行追加 (16 行目)。746 → 747 行、158,739 → 158,957 バイト |
| `docs/plans/11a-documentation-policy-review.md` | 本結果書 (新設) |

- 原稿からの変更点　なし。配置済みのファイルが原稿と同一であることを依頼者が確認した。
- 追記した行は指示書の本文 (箇条書き) を既存の表の 1 行にしたもの。意味は変えていない (依頼者承認済み)。
- 作業前からあった差分 (そのまま)　未追跡の `docs/plans/07`〜`09c`、`docs/plans/11a-…`、`.vscode/`。`.opencode/agents/developer.md` の 1 行追加は依頼者が 11a のレビュー後にパスを修正した (`docs/arch/` → `docs/design/engine/`。下記「引き継ぎ」)。

## 既存規則との照合

| 確認項目 | 判定 | 根拠と補足 |
|---|---|---|
| ADR の権限・改訂 | 一致 | AGENTS.md「ADRの運用」(developer のみ追記、他は参照)、developer 定義「ADRの記録」(既存ファイルは書き換えない、次番号、差分のみ)。規約 1章・差異手順4 と同じ。「過去の測定値の書き換え禁止」を結果書 (`docs/plans/`) にまで広げている点は developer 定義に明文がなく、規約 1章の表と 4章が補っている。矛盾なし |
| 既存の入口 | 一致 (導線は本作業で追加) | ルート `README.md` は D2 のみ。規約は「D2 の作図規約・既存の ADR 運用は変更しない」。`engine/README.md` は相対リンク 0 件で、索引への導線がなかった → 手順3で追加 |
| 現行と予定の区別 | 一致 | 本番 `RouteRequest` は 3 引数 (Javadoc に「現時点ではこの型に含めない」)。`ViaCandidateA` 等は `src/test` (試作)。ADR-0012 決定1・13 と ADR-0013 は「採択」「本番コードは変わっていない」「実装は 12」。計画12 は「未着手」。README 141・620・689 行も同じ区分 |
| コメントの保存条件 | 一致 | 公開型 `RoutingRequest`・`RoutingResult.Completed` の Javadoc は null・例外・不変・順序・件数を自足。`LibavoidEdgeRouter` 198 行の局所コメントは規約の判断例と同じ役割 (下記 D2)。対応試験がある |
| 既存の検査 | **差異あり (衝突なし)** | `engine/pom.xml` は enforcer・compiler・surefire・jar のみ。maven-javadoc-plugin、Checkstyle、SpotBugs、PMD、Error Prone、Spotless なし。compiler に `-Xdoclint` 等の引数なし。CI (`d2-compat-check.yml`) と Makefile は engine を扱わない。ソースにライセンスヘッダー・`@SuppressWarnings`・生成コード・`package-info.java` なし (0 件)。規約 3章の判断順 1・2 が前提する「既存の Javadoc 検査」「静的解析・フォーマッタの制御」は現時点で実在しない。義務を削る変更ではないので規約は変えていない。手動の `javadoc:javadoc` は JDK 21 の既定 doclint で **3 errors / 98 warnings で失敗する** (「検証」参照) |

## 適用確認

机上で分類した。ソース・試験・既存の説明は編集していない。

| ID | 根拠となる型・節・試験 | 残す情報 | 移行候補と参照先 | 保留事項 |
|---|---|---|---|---|
| D1 | `RoutingRequest` クラス Javadoc (11〜31 行) と `nodesById()` (68〜73 行)。`RoutingResult.Completed` Javadoc (26〜36 行)。`RoutingResultTest`「結果は要求と同じ順序でエッジIDで引ける」「エッジごとの結果は1件で不変」「失敗の種別は発生単位で分かれている」。`LibavoidEdgeRouterTest`「結果は入力の辺の順序で1件ずつ返す」。`LibavoidEdgeRouterIntegrationTest`「エッジの入力順を入れ替えても辺ごとの経路は同じ」 | 入力順・件数・不変・null/重複の拒否は Javadoc に残す。現在残っている | グラフ全体 (`RoutingResult.Failed`) と辺単位 (`RouteResult.Failed`) の 2 階層、`Failed` は個別結果を返さない、application の事前診断の保持 → `engine/README.md`「結果の契約 (ADR-0002 決定5)」(160 行)、「決定済みで未実装の仕様 (ADR-0002)」(184〜188 行)。設計書への移行は 11b | 移行先の設計書は未作成 |
| D2 | `LibavoidEdgeRouter.routeLocked` 196〜205 行 (`raw.isOrthogonal()` → `RouteValidator.snapEndpoints` → 再検査)。局所コメント 198 行「端点の補正で隠さない。非直交の応答は補正の前にグラフ全体の失敗にする。」。クラス Javadoc「返った経路を検証する」(52〜58 行)。`LibavoidEdgeRouterTest`「補正で元の非直交応答を隠さない」「補正後に水平垂直でなくなる点列は成功として返さない」「水平垂直でない経路はPROTOCOL_ERROR」。ADR-0013 決定2 が同じ分類を引用 | 補正で斜線を隠す危険は局所コメントに残す。既存の 198 行が規約の判断例と同義。**残す短いコメント案**: `// 補正で斜線が消えることがあるため、生の応答の直交性を先に検査する。` (既存行と置き換える必要はない) | 全体の検査順 (欠落 → 有限 → 生の直交性 → 補正 → 再検査 → `RouteValidator.validate` → `UNSATISFIABLE_CONSTRAINT`) と `PROTOCOL_ERROR` / 辺単位の分類 → `engine/README.md`「LibAvoidEdgeRouter の処理」6 番 (180 行)。ADR-0004、ADR-0013 決定2。設計書への移行は 11b | 11b で移行先ができたら README の重複を整理 |
| D3 | `DiagnosticCode.FIXED_FORBIDDEN_AREA_INTRUSION(Severity.WARNING)` (36〜37 行)。`FixedRouteValidator` クラス Javadoc「判定と重大度」(34〜50 行)、「禁止領域への侵入」(84〜92 行)、`check()` 346〜352 行。`FixedIntrusionChecker.crossedIds()` (45〜68 行)。`FixedRouteValidatorTest` F03・F06・F07・F08・F09・F10 | 現行の警告条件 (本体 + 余白の内部、境界接触は対象外、出口規則で許容した区間を除く、経路を変えない、ERROR 併発時も保持) と所管 (重大度は `DiagnosticCode`、検査は `FixedEndChecker` / `FixedIntrusionChecker`、集計は `FixedRouteValidator`) → Javadoc に残す。現在残っている | 測定の経緯 (同一直線の許容 1e-9 の比較、1e-4 px 程度の短い区間の誤判定) は `FixedRouteCollinearityEvaluationTest` のクラス Javadoc、`engine/README.md`「固定経路の検査の改善 (08a)」(529 行〜)、ADR-0010「適用条件」。現行の条件とは既に分かれている | なし (分離済み)。設計書は 11b |
| D4 | 本番 `RouteRequest` (3 引数、Javadoc 8〜9 行「必須通過点 (配線方式 VIA) は将来の要件で、現時点ではこの型に含めない」)。試作 `ViaCandidateA`・`ViaEdge`・`ViaOrderChecker`・`SelfOverlapAnalyzer` は `src/test`。ADR-0012 決定1 (`viaPoints`)・13 (再探索)。ADR-0013 (決定7・10・13 の差分、「本番コード・依存・入力データの変更はない (実装は 12)」)。計画12「状態　未着手」。`engine/README.md` 689 行 | `RouteRequest` の「現時点では含めない」は本番が変わるまで維持。採択済みの内容 (`viaPoints`、再探索、警告) は現行契約に混ぜない | 12 の実装時に `RouteRequest` の Javadoc と README「VIA の設計 (11)」を現行節へ移す。設計書の「採択済み・未実装」節 (規約 2章のひな型) | HEAD が基準より進んでいるが VIA の本番状況は同じ |
| D5 | 代表例「0 サイズの仮想要素は server が異常終了する」。`engine/README.md` 622 行 (要約)。結果書 `docs/plans/09-via-review.md` §2 (73〜81 行、ソース確認)、§3.1 (93〜109 行、実測表 0×0 → `ABNORMAL_EXIT` 533ms)。ADR-0012 決定6 (採択内容) | 引用元のある実測は結果書に置き、README は要約。現在そのようになっている。README にしかない情報はこの代表例では見つからなかった (622・623 行の内容は結果書 25・32・95〜100・148 行に対応)。唯一の記録の移行は該当なし | 採択内容は ADR-0012 決定6。設計書への移行は 11b | README の「6 回とも」の内訳は §3.1 の表 (3 回) と 23 行 (4 条件) だけでは揃わない。未確認 |

## 検証

リポジトリ直下で実行した。

| コマンド | 結果 |
|---|---|
| 手順1の一連 (rev-parse、status、diff --stat、ls-files) | 作業前の状態を記録 (上記)。追跡済みの未コミット差分は `.opencode/agents/developer.md` の 1 行のみ |
| 手順5の Python (索引・規約・結果書の存在、末尾改行、行末空白、3 リンクの解決) | `OK` |
| `git diff --check`、`git diff --cached --check` | 出力なし |
| `git diff -- engine/README.md` | 1 行の追加のみ (+1 / -0) |
| `git diff --stat -- engine/src engine/pom.xml docs/adr AGENTS.md .opencode` (cached も) | `.opencode/agents/developer.md` \| 1 + (作業前から)。ほかは出力なし |
| `sha256sum docs/design/engine/documentation-policy.md` | 作業前と同じ (`a04adc2e…b394b64`) |
| Maven 全件試験 | **未実行**。文書だけの変更で、指示書により要求されない |
| `mvn -B -f engine/pom.xml javadoc:javadoc` (依頼者の指示で手動実行。OpenJDK 21.0.2、Maven 3.9.9) | **終了コード 1。3 errors / 98 warnings**。errors はすべて `no caption for table` (Javadoc 内 `<table>` の `<caption>` 欠缺): `RoutingResult.java:22`、`FixedRouteValidator.java:46`、`FixedRouteValidator.java:79`。warnings は `no @return` 40 / `no comment` 29 / `no @param` 28 / `no main description` 1。使われたプラグインは `maven-javadoc-plugin` 3.12.0 (pom.xml に宣言がなく、プレフィックス解決で Maven Central から取得)。生成物は `engine/target/reports/apidocs` (Git 管理外)。追跡済みファイルに変化なし、`surefire-reports` (48 件) は保持。対象は `src/main` のみ (`src/test` は `javadoc:test-javadoc`。未実行) |

- 未追跡の新規ファイル (`docs/design/engine/README.md`、本結果書) は `git diff` に現れないため、本文を直接確認した (行末空白なし、末尾改行あり)。
- 追加したリンク以外の見出し参照は追加していない。

## 引き継ぎ

- **解決済み (依頼者の確認)。** (1) `.opencode/agents/developer.md` 22 行のパスは `docs/design/engine/documentation-policy.md` に修正された (確認した。`docs/arch/` への参照は残っていない)。(2) 配置済みの規約が原稿と同一。(3) 追記した行を表の 1 行にした形式。
- **11d の前に `javadoc:javadoc` を通しておく必要がある。** 現時点で 3 errors で失敗する。原因は公開型の Javadoc 内 `<table>` 3 箇所の `<caption>` 欠缺 (「検証」参照)。Java の変更なので 11a では直していない。前後比較が「失敗」同士にならないよう、3 箇所へ `<caption>` を加える小さな変更を 11d の前に別途依頼したい。`LibavoidFailureClassifier` (パッケージ私有) の `<table>` も `<caption>` がないが、既定の可視性では検査対象外。
- **プラグイン版が固定されていない。** `javadoc:javadoc` は実行時に Maven Central のメタデータから 3.12.0 を解決した (ネットワーク必要)。再現のため 11d では完全修飾ゴール `org.apache.maven.plugins:maven-javadoc-plugin:3.12.0:javadoc` を使うか、pom.xml への追加を別途判断する。
- **警告 98 件の内訳が 11d のベースライン。** `no @return` 40 は record アクセサや単純な取得メソッドに由来する可能性があるが未調査。規約は試験用コメントにも同じ基準を適用するので、`src/test` を対象にするなら `javadoc:test-javadoc` を別途実行する (未実行)。
- 11b〜11e の指示書は依頼者の指示で 11a の後に作成した。`docs/plans/11b-current-design-docs.md`、`11c-design-consistency.md`、`11d-comment-reduction.md`、`11e-entry-reference-audit.md`。各工程の境界はこの指示書の 4 章に沿う。`<caption>` 欠缺 3 件の解消は 11c の手順4・5 に置いた。
- 11b へ　D1・D2・D3・D5 の移行先となる設計書は未作成。README の該当節は移行を確認するまで削除しない。D5 の「6 回」の内訳は 11b か 11e で結果書全体から確認する。
- 11e の比較用　11a 着手前のリビジョン `d950776`、`engine/README.md` 746 行 / 158,739 バイト、未コミット差分あり (上記)。
