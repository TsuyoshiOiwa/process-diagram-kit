# 11b　現行設計の書き起こし結果

- 実施日　2026-12-30。指示書 `docs/plans/11b-current-design-docs.md`。
- 変更は文書 8 件 (設計書 6 の新設、索引の更新、本結果書)。Java・試験・pom.xml・ADR・AGENTS.md・.opencode は変更していない。開発ガイドと Javadoc は削っていない。コミットはしていない。

## 対象と変更

| 項目 | 内容 |
|---|---|
| 基準 HEAD | `d95077602feda7a08d19cbaf1245621160e9468b`。指示書の基準と同じ。切り戻しはしていない |
| 作業前の未コミット差分 | `.opencode/agents/developer.md` (+1)、`engine/README.md` (+1)。未追跡は `.vscode/`、`docs/design/`、`docs/plans/07`〜`09c`、`11a`〜`11e`。11a の結果書の記録と同じ。そのまま |
| `docs/design/engine/overview.md` | 新設 (81 行) |
| `docs/design/engine/geometry.md` | 新設 (85 行) |
| `docs/design/engine/routing/contract.md` | 新設 (143 行) |
| `docs/design/engine/routing/constraints.md` | 新設 (99 行) |
| `docs/design/engine/routing/libavoid.md` | 新設 (146 行) |
| `docs/design/engine/validation/fixed.md` | 新設 (143 行) |
| `docs/design/engine/README.md` | 「機能別の参照先」を 4 列 (作業・疑問 → 読む節 → 主要な型 → 確認する試験) で埋めた。11a が置いた 2 行は残した (66 行) |
| `docs/design/engine/documentation-policy.md` | 変更していない (98 行、9,870 バイト、sha256 `a04adc2e…b394b64`) |
| `engine/README.md` | 変更していない (747 行、158,957 バイト。基準と同じ) |
| `docs/plans/11b-current-design-docs-review.md` | 本結果書 (新設) |

- `docs/design/engine/` に既存の設計書はなく、競合はなかった。
- 1 ファイルは 200 行未満。`FixedRouteValidator` (410 行) と `RouteConstraints` (352 行) を分割すると出口規則の一つの規則を追えなくなるため、`validation/fixed.md` と `routing/constraints.md` にそれぞれ 1 ファイルでまとめた。

**追記 (同じ日、依頼者の指示)。** routing パッケージの責務を俯瞰できるように、`docs/design/engine/routing/overview.md` (209 行) を新設した。routing の位置付け、責務の一覧 (どの型がどの責務を担うか)、routing がやらないこと、AUTO の処理フローを mermaid の flowchart 3 つ (位置付け、`route` / `routeLocked` の全体、辺ごとの読み出しと検証) で示す。200 行を超えるが、図 3 つ (84 行) と表が俯瞰のための本文なので分割していない。あわせて索引に「routing (全体)」の節、横断の `overview.md` の主題の一覧に行を加え、`routing/` の 3 設計書の「関連資料」から概要へ戻るリンクを置いた。図は本番コード (`LibavoidEdgeRouter.route`、`routeLocked`) の確認による。

## 主題の一覧

| ファイル | 対象 | 状態 | 行数 | 根拠とした主な型・試験 |
|---|---|---|---:|---|
| `overview.md` | 横断。依存方向、AUTO と FIXED で共有する規則、主題と状態の一覧、処理の段階、未着手のパッケージ | — | 81 | 本番 4 パッケージの import 関係 (コード確認)。`RouteConstraints`、`Endpoint`、`Intersections` の使われ方 |
| `geometry.md` | 座標と経路の値 | 実装済み | 85 | `Point`、`Rect`、`Segment`、`Polyline`、`Side`、`Intersections`。`IntersectionsTest`、`PolylineTest`、`RectTest`、`SegmentTest` |
| `routing/overview.md` (追記) | routing の概要。位置付け、責務の一覧、やらないこと、AUTO の処理フロー (flowchart 3 つ)、失敗の出口 | 実装済み (VIA は採択済み・未実装) | 209 | `LibavoidEdgeRouter.route` / `routeLocked`、`EndpointValidator`、`ElkGraphMapper`、`ElkLayoutInvoker`、`LibavoidFailureClassifier`、`RouteValidator`、`RouteConstraints`。試験は `libavoid.md` の「確認方法」と同じ |
| `routing/contract.md` | 配線の入出力と公開契約。VIA は採択済み・未実装 | 実装済み (VIA は採択済み・未実装、試作あり) | 143 | `EdgeRouter`、`RoutingRequest`、`RoutingResult`、`RouteRequest`、`RouteResult`、`RoutingShape`、`Node`、`Obstacle`、`Endpoint`、`FixedRoute`、`EdgeId`、`NodeId`、`RouteFailureKind`、`RoutingFailureKind`、`Identifiers`、`Margins`。`RoutingRequestTest`、`RoutingResultTest`、`RoutingShapeTest`、`EndpointTest`、`LibavoidEdgeRouterTest` (順序) |
| `routing/constraints.md` | AUTO の経路の検証 (出口規則・接続方向・禁止領域)。AUTO と FIXED で共有する禁止領域の計算 | 実装済み | 99 | `RouteConstraints` (`ForbiddenArea`、`End`、`DirectionViolation`、`Violations`)。`RouteConstraintsTest` |
| `routing/libavoid.md` | ELK Libavoid との接続 | 実装済み (実プロセスの確認は Linux 版のみ) | 146 | `LibavoidEdgeRouter`、`ElkGraphMapper`、`ElkLayoutInvoker`、`EndpointValidator`、`RouteValidator`、`LibavoidFailureClassifier`。`LibavoidEdgeRouterTest`、`ElkGraphMapperTest`、`EndpointValidatorTest`、`LibavoidFailureClassifierTest`、`LibavoidEdgeRouterIntegrationTest` |
| `validation/fixed.md` | FIXED の配線前検査 | 実装済み (表示層と Scene は未実装) | 143 | `FixedRouteValidator` (`Request`、`EdgeValidation`、`Result`)、`FixedEndChecker`、`FixedIntrusionChecker`、`Diagnostic`、`DiagnosticCode`、`Severity`、`FixedEdge`、`FixedEnd`、`EdgeEnd`。`FixedRouteValidatorTest`、`FixedRouteResultTest`、`DiagnosticTest`、`FixedRouteCollinearityEvaluationTest` |

- `Identifiers`、`Margins` (パッケージ私有) は `routing/contract.md` に置いた。`Side` は `geometry.md` に置いた。
- VIA は `routing/contract.md` の「採択済み・未実装」に限った。候補数、警告型、再探索の手順は書いていない。試作 (`ViaCandidateA`、`ViaEdge`、`ViaOrderChecker`、`SelfOverlapAnalyzer`) は `src/test` の所在だけを書いた。
- 未着手のパッケージ (`SemanticValidator`、`GeometryValidator`、layout、scene、render、diagram、registry、process、application、cli) は `overview.md` に一行ずつ。空文書は作っていない。

## 対応表

| 既存資料の節 | 移行先 | 備考 |
|---|---|---|
| 開発ガイド「2. パッケージの責務」の `routing` と `validation` の行 | `overview.md`「依存方向」「処理の段階と検査」、各設計書「責務と境界」 | 未着手パッケージの行は `overview.md`「未着手のパッケージ」に一行ずつ |
| 開発ガイド「3. 処理順と依存方向」の検査段階の表 | `overview.md`「処理の段階と検査」 | 処理順の mermaid 図は開発ガイドに残す (application が未着手) |
| 「実装済みの動作」配線の内部モデル (ADR-0002) | `routing/contract.md`「失敗の種別」 | |
| 「RoutingRequest の構築時検査」 | `routing/contract.md`「要求」 | 図形と辺の同名・予約語なしは「恒久の試験はない」と明記 (下記「引き継ぎ」3) |
| 「RoutingResult.Completed は null と…」、「結果の契約 (ADR-0002 決定5)」(11a の D1) | `routing/contract.md`「配線の単位」「結果」「失敗と警告」、`routing/libavoid.md`「`routeLocked` の処理順」 | application の事前診断の保持は「結果」に一文 |
| 「VIA の未対応判定は application が行う」 | `routing/contract.md`「責務と境界」「採択済み・未実装」 | |
| 「図形の型分離と余白 (ADR-0006 決定1〜3)」 | `routing/contract.md`「図形」「接続点」、`geometry.md` の `Rect` | |
| 「経路の検証 (ADR-0006 決定4・5)」の接続方向、有効な区間がない経路、出口規則、理由の並び | `routing/constraints.md`「判定の規則」「自己ループと直接接続」「失敗と警告」、`routing/libavoid.md` の `RouteValidator` | |
| 「探索用バッファ (ADR-0006 決定6)」 | `routing/libavoid.md`「探索用バッファ」 | 帯、C-05 / C-07、B-06 の実測は開発ガイドに残す |
| 「LibavoidEdgeRouter の処理」1〜8 | `routing/libavoid.md`「`routeLocked` の処理順」1〜10 と「`LibavoidEdgeRouter` の公開面」 | 8 ステップを 10 に分解した (端点補正の前後の直交検査を分けた。下記「引き継ぎ」8) |
| 「決定済みで未実装の仕様 (ADR-0002)」 | `routing/contract.md`「採択済み・未実装」、`overview.md`「状態の一覧」 | |
| 「ELK Libavoid とネイティブ実行ファイル」の OSGi 外の初期化、連携方式、ELK のグラフへの変換で確認した事項、余白と探索用バッファ | `routing/libavoid.md`「レイアウト呼び出し」「`LibavoidEdgeRouter` の公開面」「ELK のグラフへの変換」「探索用バッファ」 | 取得方法、sha256、推移的依存、server プロトコルの書式、実行条件、ライセンスは開発ガイドに残す (運用情報) |
| 「座標の平行移動による端点の丸め誤差 (ADR-0004)」(11a の D2) | `routing/libavoid.md`「経路の検証と理由の組み立て」「`routeLocked` の処理順」7〜8 | 実測の数値は開発ガイドに残す |
| 「再現性」 | `routing/libavoid.md`「`LibavoidEdgeRouter` の公開面」の規則 1 | 表と実測は開発ガイドに残す (ADR-0005 の検証範囲) |
| 「固定経路 (`FixedRoute`、実測)」 | `routing/contract.md`「固定経路」、`routing/libavoid.md` の規則 6 | 実測は開発ガイドに残す |
| 「失敗の分類のうち再現できたもの」 | `routing/libavoid.md`「失敗と警告」 | |
| 07「ADR-0006 の実装と実測」の現行仕様の部分 | `routing/libavoid.md`「探索用バッファ」 | ルーター経由の実測表と「この実装が受け入れる制約」の抜粋は開発ガイドに残す |
| 07a「出口規則の訂正」の規則の部分 | `routing/constraints.md`「判定の規則」5、「自己ループと直接接続」 | 修正前後の比較表は開発ガイドに残す |
| 08「固定経路の検査」の入出力と判定 | `validation/fixed.md`「入力」「結果」「診断」「判定と重大度」「余白からの退出と侵入」 | F01〜F12 の表は開発ガイドに残す (試験の期待値の由来) |
| 08a「固定経路の検査の改善」の角のポートの適用条件の表、重大度の一元化、辺ごとの結果、検査処理の分割 | `validation/fixed.md`「端の解決と角の接続点」「診断」「結果」「責務と境界」 | 公開 API の変更と移行の表、A01〜A07 の実測表は開発ガイドに残す。適用条件の表は ADR-0010 にもある (3 箇所) |
| 08a「同一直線判定の比較」 | `validation/fixed.md`「同一直線上の同方向」に現行の制約と「採否は未判断」だけ | 比較表は開発ガイドと `FixedRouteCollinearityEvaluationTest` に残す |
| 09〜09c (VIA の調査・検証・修正) の現行仕様への影響 | なし (本番コードは変わっていない)。`routing/contract.md`「採択済み・未実装」に試作の所在と「幅・高さ 0 は使えない」の根拠だけ | 実測・経緯は開発ガイドと結果書 `docs/plans/09*.md` に残す |
| 10「ID の採番・名前空間・互換性」の「現行の動作 (変更なし)」 | `routing/contract.md`「要求」 | 「契約 (12 で実装)」は `routing/contract.md`「採択済み・未実装」から ADR-0011 決定6・7 を指す |
| 11「VIA の設計」 | `routing/contract.md`「採択済み・未実装」 | 候補数、警告型、再探索、座標の刻みは開発ガイドと ADR-0012・0013 に残す |
| ADR の決定番号 | 各設計書「関連資料」 | ADR 自体は移さない。ADR-0013 は ADR-0012 の決定7・10・13 の差分であることを `routing/contract.md` に明記 |
| 公開型の Javadoc | 対応する設計書の「現行契約」 | Javadoc は削っていない |
| 11a の結果書 D1 | `routing/contract.md`「結果」「失敗と警告」 | |
| 11a の結果書 D2 | `routing/libavoid.md`「`routeLocked` の処理順」7〜8、「経路の検証と理由の組み立て」 | |
| 11a の結果書 D3 | `validation/fixed.md`「判定と重大度」「余白からの退出と侵入」 | |
| 11a の結果書 D4 | `routing/contract.md`「採択済み・未実装」 | |
| 11a の結果書 D5 | `routing/contract.md`「採択済み・未実装」の「幅・高さ 0 のダミーノードとポートは使えない」(ADR-0012 決定6 を指す) | 実測 (`ABNORMAL_EXIT`、ソース確認) は結果書 `docs/plans/09-via-review.md` に残す |

移動させなかった情報と理由。

- 実測値 (経路の座標、性能、反復の種類数、失敗の再現表の数値、バッファの帯の実測)。規約により結果書と開発ガイドに残し、設計書は現行の制約だけを書いた。
- ビルド・試験のコマンド、確認済み環境、依存の取得方法、sha256、推移的依存、server プロトコルの書式、ライセンス。起動・ビルド・試験方法は開発ガイドの所管 (規約 1章)。
- 試験の件数表。設計書は試験クラスと確認内容だけを書いた。件数は試験を実行するたびに変わる。
- ADR の決定本文。設計書は決定番号を指す。
- VIA の採択済みの詳細 (候補数、警告型、再探索の手順、座標の刻み)。現行契約に混ぜない (指示書の手順2)。
- 08a の同一直線判定の比較表と公開 API の変更・移行の表。比較実験は結果書・開発ガイドの所管。移行表は利用コードがないため設計書では不要。

## 検証

リポジトリ直下で実行した。

| コマンド | 結果 |
|---|---|
| 手順1の一連 (rev-parse、status、diff --stat、ls-files、ls、wc) | 作業前の状態を記録 (上記)。基準と同じ |
| 手順6の Python (索引・設計書・規約・開発ガイドの末尾改行、行末空白、相対リンクの解決) | `OK 9` (`docs/design/engine/` 配下 8 件 + 開発ガイド) |
| 索引から設計書の節へのアンカー (GitHub 方式の見出し ID を模した別途スクリプト) | 31 件。初回に 18 件が不一致 (見出し中の空白をハイフンにし忘れ)。修正後に不一致 0 件。追記の `routing/overview.md` を加えた再実行では索引 36 件、設計書全体で 52 件、不一致 0 件 |
| `routing/overview.md` の mermaid 3 つ (追記) | mermaid 11 のパーサー (`mermaid.parse`、jsdom 上) で 3 つとも `flowchart-v2` として受理。**描画は未確認** (mermaid-cli はキャッシュの headless Chrome が `libnspr4.so` 欠で起動できない)。開発ガイドの mermaid 図も同じ手段では描画確認できない |
| `git diff --check`、`git diff --cached --check` | 出力なし |
| `git diff --stat -- engine/src engine/pom.xml docs/adr AGENTS.md .opencode` (cached も) | `.opencode/agents/developer.md` \| 1 + (作業前から)。ほかは出力なし |
| `sha256sum docs/design/engine/documentation-policy.md` | `a04adc2e…b394b64` (11a と同じ) |
| `wc -lc engine/README.md` | 747 行 / 158,957 バイト (基準と同じ) |
| 設計書に書いた試験クラス名 (24 件) の実在 | `find engine/src/test -name` で全件あり |
| 設計書に書いた試験メソッド名・入れ子クラス名 (日本語を含むバッククォート 67 件) の実在 | 本番の `void` 名と `@Nested` の class 名と照合。全件あり (`FixedRouteValidatorTest.同方向判定` は入れ子クラスの修飾参照) |
| 設計書に書いた本番の型・メソッド・定数 (ASCII のメンバー参照 117 件) の実在 | `engine/src/main` の識別子と照合。全件あり |
| Maven 全件試験 | **未実行**。文書だけの変更で、指示書により要求されない |

- 既存の試験記録 (実行したものではない)。`engine/target/surefire-reports/` (2026-12-30 17:24、本作業前) は 24 クラス、計 379 件、失敗 0、スキップ 0。開発ガイド「試験結果」と同じ。
- 新規ファイルは `git diff` に現れないため、本文を直接確認した (行末空白なし、末尾改行あり、各ファイル 200 行未満)。
- 対象外の差分は作業前から増えていない。`docs/design/` は作業前から未追跡のため `git status` の行は変わらない。

## 引き継ぎ

11c で確認すべき差異の候補。設計書は本番コードと試験で確認できたことを書き、既存の説明は直していない。

1. **`Severity` の Javadoc が旧状のまま。** 「重大度は検査ごとに検証処理が決める」とあるが、ADR-0010 決定4 以降は `DiagnosticCode.severity()` からだけ決まり、矛盾する重大度での生成は `Diagnostic` のコンストラクターが拒否する。公開契約の誤りの候補。`validation/fixed.md`「診断」は現行で書いた。
2. **プロセス起動の費用の実測値が 3 箇所で違う。** `LibavoidEdgeRouter` の Javadoc「実測 50〜90ms」、ADR-0003 決定1「実測 6〜10ms、JVM 内の初回は 83〜361ms」、開発ガイド「性能」1 辺 7〜12ms。測定時期と条件の違いと思われるが、Javadoc の値の出所は特定できなかった。設計書には実測値を書いていない。
3. **図形と辺の同名、予約語なしの受理に恒久の試験がない。** 開発ガイド「実装済みの動作」は「(10 の P1)」「(10 の P2・P6)」を根拠に挙げるが、これらは出力を記録して削除された一時試験 (開発ガイド「ID の採番・名前空間・互換性 (10)」)。本番コード (`RoutingRequest` が図形 ID とエッジ ID を別々の `HashSet` で検査する、`Identifiers.requireNonBlank` は null と `isBlank` だけを見る) では確認できる。試験の追加はコード変更なので開発担当への引き継ぎ。`routing/contract.md`「確認方法」に明記した。
4. **ADR の改訂関係を番号だけで追えない箇所。** ADR-0009 決定10・12 の `Result(drawable, diagnostics)` は ADR-0010 決定3 で `Result(diagramId, edgeValidations)` に、ADR-0007 決定2 の `Violations(crossedIds, directions)` は ADR-0008 決定1 で 3 フィールドに改訂済み。設計書は現行で書いた。各 ADR の「変更対象と差分」から追えることを 11c で確認してほしい。
5. **現行が返さない列挙値。** `RouteFailureKind.NO_ROUTE` は定義されるが現行の実装は返さず (ADR-0003 決定3)、`UNSUPPORTED_CONSTRAINT` は routing は返さず application (未着手) が集約する。`routing/contract.md`「失敗の種別」に明記した。Javadoc の「扱いは ADR-0002 を参照」だけで足りるか。
6. **`Obstacle.id` は `String`、`Node.id` は `NodeId` と型が非対称。** ADR-0006 決定1 のとおりだが、`Endpoint.nodeId` が `NodeId` なので `Obstacle` を指すかどうかは `shape.diagnosticId().equals(nodeId.value())` で比べる (`EndpointValidator.unresolvedReason`、`FixedEndChecker.resolveAndLocate`)。仕様変更の提案ではない。公開契約として Javadoc に明記するかは 11c で判断してほしい。
7. **`ElkGraphMapper.readRoute` は最初のセクションだけを読み、セクション 2 つ以上を検出しない。** ADR-0012 決定9 は「重複は 12 から検出する」。現行で server が複数セクションを返すことは観測されていない (開発ガイド「未検証」)。`routing/libavoid.md` に明記した。
8. **処理順のステップ数が開発ガイドと設計書で違う。** 開発ガイド「LibavoidEdgeRouter の処理」は 8 番、`routing/libavoid.md` は 10 ステップ (端点補正の前後の直交検査と「結果を入力順に並べる」を分けた)。意味は同じ。11e で重複を整理するときにどちらを正とするか。
9. **`LibavoidEdgeRouter` の Javadoc「実測で決めた実装上の規則」6 つ**は、開発ガイド「ELK Libavoid とネイティブ実行ファイル」と `routing/libavoid.md`「`LibavoidEdgeRouter` の公開面」の 3 箇所に同じ意味がある。11d の削減候補。

開発ガイドの重複の候補 (11d・11e 用。対応表の「移行先」がある行)。

- 「実装済みの動作」の箇条書きのうち、実測値を含まないもの (内部モデル、構築時検査、結果の契約、図形の型分離、経路の検証の規則、探索用バッファの規則)。
- 「LibavoidEdgeRouter の処理」1〜8、「決定済みで未実装の仕様 (ADR-0002)」。
- 07a「出口規則の訂正」の規則の部分 (修正前後の比較表は残す)。08「固定経路の検査」の入出力と判定 (F01〜F12 の表は残す)。08a の適用条件の表 (ADR-0010 にもある)。
- 「座標の平行移動による端点の丸め誤差」の規則の部分 (実測の数値は残す)。

レビューで判断してほしい点。

- 主題の分割。6 ファイルにした。`routing/constraints.md` を `routing/contract.md` に統合する案もあったが、`RouteConstraints` は変更理由と検証単位 (`RouteConstraintsTest`) が独立しているので分けた。規約 2章の例にある `routing/fixed.md` は作らなかった (FIXED の検査は validation の責務であり、指示書の手順2のとおり)。
- 索引のアンカーは GitHub 方式の見出し ID (例 `#結果-routingresultrouteresult`)。手順6のスクリプトはファイルの存在だけを調べる。アンカーは別途スクリプトで確認したが、他のレンダラでは ID が変わる可能性がある。節名を本文に併記してあるので、アンカーが外れても辿れる。
- `overview.md`「状態の一覧」に「未決定」「保留」を置いた (固定経路の極力回避、同一直線の許容値の方式、図全体の出力可否、ELK の本採用)。ADR の未決定・検証事項に由来する。設計書に未決定項目を列挙することの可否。
- 実測値を設計書から除外した結果、「探索用バッファ」が受け入れる制約 (帯 [B, 2B) など) の説明は ADR-0006 と開発ガイドへの参照にした。利用者が制約の理由だけを読むには設計書だけでは足りない。許容できるか。

## 追記 2　設計書の体裁の変更 (同じ日、依頼者の指示)

読む主体を「1 年後の開発者」とし、実装状況を設計書から外した。依頼者の指定は `routing/overview.md` に対するものだったが、「設計書の体裁を全体的に見直して」のため、同じ体裁を設計書 7 件すべてに揃えた。Java・試験・pom.xml・ADR・AGENTS.md・.opencode・開発ガイドは変更していない。

| 変更 | 内容 |
|---|---|
| ひな型 | 責務と境界 / 契約 / 処理 / 守る条件 / エラーの種別と文言 / 備考 / 関連資料。規約 2章のひな型と 1章の試験の行を更新した (97 行) |
| 削除 | 「対象と状態」の状態、「確認方法」、「採択済み・未実装」、「状態の一覧」(横断の `overview.md`)、「未着手」の記載 (application、layout、scene、render、cli など) |
| 改名 | 「現行契約」→「契約」、「処理と不変条件」→「処理」+「守る条件」、「失敗と警告」/「判定と重大度」→「エラーの種別と文言」 |
| 守る条件 | 条件と「守らないと起きること」の表にした (ADR への対応を添える) |
| エラーの種別と文言 | 種別 (コード)、文言の例 (`reason` / `message` の本番コードの文字列)、いつ返るか。`routing/overview.md` は 2 階層の全種別、`libavoid.md` は ELK の例外の分類と `EndpointValidator` / `RouteValidator` / `PROTOCOL_ERROR` の文言、`fixed.md` は `DiagnosticCode` 7 件、`geometry.md` は例外 |
| 備考 | 未決定・未確認の事項を「関連資料」の前に置いた (極力回避、ELK の本採用、実プロセスでの未再現、帯の一般化、同一直線の許容値、図全体の出力可否、自己ループの実プロセス応答、図形と辺の同名の試験がないこと) |
| VIA | 「採択済み・未実装」の節を削除。契約書と `routing/overview.md` の関連資料に「`RouteRequest` に `viaPoints` を加えるときは本書を改訂する」と ADR-0012・0013 へのリンクだけを置いた |
| 索引 | 削除した節への行を除き、「守る条件」「備考」「エラーの種別と文言」への行を加えた。「確認する試験」の列は残した (試験名は索引と開発ガイドに置く) |

検証 (追記 2)。手順6 の Python は `OK 10`。アンカーは設計書全体で 68 件、不一致 0。mermaid 3 つを mermaid 11 のパーサーで再確認 (受理。描画は未確認)。設計書から `未着手`、`採択済み`、`現行`、`確認方法`、`不変条件`、`失敗と警告` の語を `grep` して除去を確認 (開発ガイドの節名「実装済みの動作」「決定済みで未実装の仕様」への参照だけ残す)。索引の試験クラス名・試験メソッド名は実在を確認。行数は `routing/overview.md` 202 行、`libavoid.md` 158 行、ほかは 151 行以下。

引き継ぎ (追記 2)。規約 1章「差異が見つかったときの必須手順」の 2「未実装の決定は現行動作と分ける」と 4章「レビューでは...現行契約と試験まで辿る」は変更していない (分析手順であり、設計書の体裁には直接関わらない)。11c は設計書の新しい節構成 (契約 / 処理 / 守る条件 / エラーの種別と文言 / 備考) を基準に照合すること。11d・11e の対応表は追記 1 時点の節名なので、節名の読み替えが必要。

## 追記 3　routing を利用者向けと開発者向けに分ける (同じ日、依頼者の指示)

設計書には「routing を呼び出す人」と「routing を変更する人」の 2 つの視点があるため、`routing/overview.md` を利用者向けに書き換え、開発者向けの `routing/README.md` を新設した。ほかの設計書・索引・規約の変更は以下のとおり。Java・試験・pom.xml・ADR・AGENTS.md・.opencode・開発ガイドは変更していない。

| ファイル | 内容 |
|---|---|
| `routing/overview.md` (利用者向け、237 行) | 責務と境界 (位置付けの図、やらないこと)、契約 (**呼び出しに使う型** の表、**最小の呼び出し例** の Java コード、要求の組み立て方、結果の受け取り方)、処理 (`route` を呼び出すと何が起きるかの簡略図、内部の型名なし)、エラーの種別と文言 (全種別)、備考 (利用者が知るべき制約: VIA、極力回避、探索用バッファの帯、座標の桁数、実行環境、同一ポート、自己ループ) |
| `routing/README.md` (開発者向け、157 行) | 責務と境界 (内部の依存方向、責務の一覧)、契約 (契約書への案内)、処理 (`route` / `routeLocked` と辺ごとの読み出しの 2 つのフローチャート、内部の型名あり)、守る条件、エラーの種別と文言 (どの場所でどのエラーを作るか)、備考 (開発者向けの未決定・未確認) |
| 索引 | 「routing (全体)」を「routing (利用者向け)」と「routing (開発者向け)」に分けた。「守る条件」の行は `routing/README.md` を指す |
| 横断の `overview.md`、`contract.md`、`constraints.md`、`libavoid.md` | 主題の一覧に行を追加。処理フロー・守る条件へのリンクを `routing/README.md` に向ける |

- 呼び出し例の検証。設計書の Java のコードブロックを抽出して `main` に包み、`engine/target/classes` と依存 JAR のクラスパスでコンパイルし、実プロセス (libavoid-server) で実行した。**コンパイル成功、`F1` は `Routed`、経路は (100,110)→(143,110)→(143,89.5)→(357,89.5)→(357,110)→(400,110)** (開発ガイド「ラベルありケース」と同じ)。一時ファイルは `/tmp/opencode/mmd/ex/` に置き、リポジトリには置いていない。
- 検証。手順6 の Python は `OK 11` (設計書 10 件 + 開発ガイド)。アンカーは 87 件、不一致 0。mermaid 4 つ (`overview.md` 2、`README.md` 2) を mermaid 11 のパーサーで確認 (受理。描画は未確認)。索引の試験名は実在を確認。
- 行数。`routing/overview.md` は 237 行で 200 行の目安を超える。呼び出し例の Java コード (約 50 行、import を含めて複写できる形) と利用者が使う型の表が本文のため、分割していない。
- 引き継ぎ。`README.md` という名前は依頼者の指定による (規約 2章の「英小文字の kebab-case」から外れるが、索引の `docs/design/engine/README.md` と区別するため索引では「配線 (routing) 開発者向け」と表記)。利用者向けの他の主題 (geometry、validation) に同じ 2 視点が必要かは未判断。

## 追記 4　行数の目安の変更 (同じ日、依頼者)

依頼者が規約 2章「探し方と分割」と指示書 11b 手順3 の「1 ファイルが概ね 200 行」を 500 行に緩和した。`routing/overview.md` (237 行) は目安内になったので、追記 3 の「判断してほしい点」のうち行数の項目は解消。設計書・索引の変更はなし。追記 1〜3 の「200 行」の記述は当時の目安による記録なのでそのまま残す。

## 追記 5　利用者向けの概要への追記 (同じ日、依頼者の指示)

`routing/overview.md` に対する依頼 3 件。

| 依頼 | 対応 |
|---|---|
| 備考の「実プロセスでの確認は Linux 版だけ」は不要。動作環境は未決定 | 削除し、「動作環境 (OS、ELK と libavoid-server の版) は未決定」と一時ディレクトリへの権限だけを残した。同じ文を `routing/README.md`、`libavoid.md` の備考からも除いた (`libavoid.md` は本文の「ELK 0.12.2 で確認」が設計時の検証環境である旨を添えた) |
| ID の採番ルール (禁止文字) があれば書く | 「ID のルール」の節を新設。禁止文字なし、予約語なし、拒否される値 (null、空白のみ)、`String.equals` による比較、一意性、図形と辺の名前空間、参照、ELK は ID を送らない (ADR-0011)。NBSP のみ・ZWSP のみ・前後空白付きが受理されることは JDK 21 の `String.isBlank()` で確認 |
| AUTO と VIA の切り替えはどこでやるか | routing には切り替えがない。呼び出し側 (application) が AUTO の辺だけを `edges` に入れ、VIA は `UNSUPPORTED_CONSTRAINT` に集約する (ADR-0002 決定10)。「配線方式の扱い」の節 (3 方式の表) を新設し、呼び出し例に「AUTO の辺。VIA の辺はここに入れない」のコメントを加えた |

索引に「配線方式の扱い」「ID のルール」の行を加えた。検証は手順6 の Python `OK 11`、アンカー 90 件で不一致 0、mermaid 2 つを受理、呼び出し例を再コンパイルして実行 (同じ経路)。`routing/overview.md` は 265 行 (目安 500 行以内)。

## 追記 6　利用者向け仕様のレビュー対応 (同じ日、依頼者の指示)

依頼者のレビュー (GitHub `develop` の実装と照合) の 4 件の重要事項、3 件の利用者視点の改善、情報量の削減、追加情報、章構成、および「VIA は実装する前提で設計して更新する」指示に対応した。ADR-0012・0013 の原文とは本追記で突合した (レビューでは未突合)。

### 重要事項

| 指摘 | 対応 |
|---|---|
| VIA の責務の記述が矛盾 (「決定は ADR-0012・0013 にある」と「未決定の実装課題」) | 設計上の担当 (routing) と現行実装 (未実装、application が未対応エラーに集約) を「1.4 対応状況」の表で区別した。「未決定の実装課題」の記述は削除 |
| 固定経路を「回避対象として渡す」と書き、「渡しても避けない」と書いている | 2.2 の表を「固定経路を登録する」に変え、3.2 で「現行の `LibavoidEdgeRouter` は回避に対応しておらず、指定しても配線結果には影響しない。ID の重複検査は行われる」と明記。「省略可」をやめ、第 3 引数は必須で固定経路がない場合は `List.of()` と書いた (`contract.md` の `FixedRoute` も同様) |
| 接続先の `side` の説明がない | 3.2 に「`side` は接続元・接続先ともにノードの外向き。経路は接続元では指定方向に出発し、接続先では指定方向の逆向きに進入する。方向の判定には最初および最後の長さが 0 でない区間を使う」と、例 (接続元 `EAST` で `EAST` に出る、接続先 `WEST` で `EAST` 向きに進入) の表を加えた。`RouteConstraints.check` の接続方向の判定 (逆方向に読んで `side` と比較) と一致することを確認 |
| 制約違反の失敗単位が矛盾 (冒頭で「辺単位の失敗」と書き、水平・垂直でない経路はグラフ全体) | 1.1 を「接続点に一致、指定方向、禁止領域」は辺単位、「配線エンジンとの約束が守られなかった応答 (水平・垂直でない、有限でない、欠落、ノード移動)」はグラフ全体と書き分けた |

### 利用者視点の改善と情報量

- 位置付けの図を依頼者の案 (layout → application → routing / validation / 未対応エラー → 結果の統合 → scene) に置き換えた。VIA は「現行: 未実装 → application」と「実装後 → routing」の 2 本の辺で示した。旧図 (RouteConstraints、routing.libavoid、設計書の依存) は開発者向け `README.md` に移した。
- 公開型の関係図 (mermaid `classDiagram`) を加えた。入れ子のレコードは `RoutingResult.Completed` などの実名。
- 処理フローを依頼者の案 (RoutingRequest の構築 → route → RoutingResult → RouteResult) に置き換えた。内部処理の 2 つの図は `README.md` にある。
- 概要から削除したもの: 内部処理フロー (2 図)、守る条件、責務の一覧、エラー文言の全パターン、NBSP・ZWSP の扱い、ELK の整数 ID 変換、重複エラーの全文。移動先はいずれも既存の詳細設計書にあった (文言は `libavoid.md`、NBSP と重複メッセージは `contract.md`、整数 ID は `libavoid.md`)。座標 6 桁の計算根拠 (`CoordinatePrecisionTest`、保てる刻み、AUTO 端点には起動前判定なし) は `libavoid.md` の備考に加えた。
- 「呼び出し側は `kind` で分岐し、`reason` は診断に使い、文言に依存した分岐はしない」を 4.1 の契約として明記し、`README.md` の守る条件にも加えた。`RouteResult.Failed.reason` などの Javadoc への 1 行の追加は未実施 (コメントのみの変更。11c の Javadoc 整理に回す)。

### 追加情報

- 「4.2 経路の保証範囲」を依頼者の表に「同一環境内での再現性」を加えて新設。
- 「6.2 スレッド安全性・タイムアウト」の実行特性の表と、プロセス期限と `route()` の応答時間の関係を新設。**確認したこと (コードと実測)。** `route()` は静的な `LOCK` を `synchronized` で取得し、ロック待ちに上限がない。プロセス期限は ELK の `PROCESS_TIMEOUT` として 1 回の外部プロセスに適用される。実測 (OpenJDK 21.0.2、Linux、`engine/target/classes` と依存 JAR のクラスパスで一時プログラムを実行。一時ファイルは `/tmp/opencode/mmd/ex/`): (a) 20×20 の格子 (380 辺) を 1 スレッドで配線すると 93〜192ms、1 辺は 10〜15ms。(b) 格子の配線を実行中に別スレッドから 1 辺をプロセス期限 10 秒で配線すると 112ms (自分の処理は約 15ms、残り約 97ms はロック待ちで、自分のプロセス期限には含まれない)。(c) 冷たい JVM でプロセス期限 1ms を指定すると `Failed(TIMEOUT)` に戻るまで 1096ms (実行ファイルの展開を含む初回)。温まった JVM で 1 辺に 1ms を指定すると `Completed` で 14ms (監視スレッドが破棄する前に応答が返った)。設計書には「期限は厳密な上限ではなく、タイムアウト時は期限 + 約 0.5 秒 (ELK の固定待ち) かかる」と制約として書き、実測値はここに置いた。

### VIA の設計

- ADR-0012 (決定1〜15) と ADR-0013 (決定1〜4。ADR-0012 の決定7・10・13 の差分) を読み、利用者向けには 3.1 に契約 (指定の仕方、意味、起動前の拒否、再検証で決まるもの、自己重複と再探索、警告、失敗の単位) を、開発者向けには `README.md` の「VIA の設計 (実装時)」に実装時の決定 (公開契約、起動前検査、展開、方向、送信、復元、再検査、座標、自己重複、再探索、失敗の単位) を ADR の決定番号つきでまとめた。`contract.md` の `RouteRequest`、`Routed`、`UNSUPPORTED_CONSTRAINT` に設計と現行実装を併記した。
- 規約のひな型を利用者向け (`overview.md`、7 章) と開発者向け (`README.md` と詳細設計書) の 2 本に分け、「設計で決まっていて未実装の決定は対応状況で設計上の担当と現行実装を区別し、設計の契約は実装後と明示して書く」に改めた。README.md の大文字を慣例として許す一文を加えた。

### 検証

手順6 の Python `OK 11`。アンカー 94 件、不一致 0。mermaid 6 つ (`overview.md` 3、`README.md` 3) を mermaid 11 のパーサーで受理 (描画は未確認)。呼び出し例 (ワイルドカードの import に短縮) を再コンパイルして実行、同じ経路。索引の試験名は実在を確認。`overview.md` は 332 行 (追記 5 の 265 行から、内部実装の説明を約 95 行減らし、依頼者の依頼による追加 (VIA の設計、保証範囲、実行特性、型の関係、対応状況) を約 160 行加えた)。`README.md` は 208 行。Java・試験・pom.xml・ADR・開発ガイドは変更なし。

## 追記 7　利用者向け仕様の再レビュー対応 (同じ日、依頼者の指示)

再レビュー (`develop`、ADR-0002・0005・0012、開発ガイドと照合) の重要 3 件と軽微 3 件、VIA の記述量の指摘に対応。全面的な書き直しはしていない。`routing/overview.md` のみ変更 (343 行)。

| 指摘 | 対応 |
|---|---|
| 重要① 再現性を保証と書いた根拠が不足 (ADR-0005 は検証範囲が限定) | 4.2 を「検証済みの範囲 (1 辺、同一ポート 2 辺、グリッド 5×5、10×10) では一致。再現性を高めるため要求ごとに新規プロセスを使用する。任意の入力に対する一致は未保証 (ADR-0005)」に。ADR-0005 決定1 の原文と突合 |
| 重要② `route()` 全体の上限を「16 × (期限 + 0.5 秒)」と書いたのは誤り (ロック待ち、検証、変換、再探索の決定、破棄の遅延が含まれない) | 6.2 を「1 要求あたりの起動回数を最大 16 回。各起動にプロセス期限を適用。既定設定で各起動が期限付近までかかると約 168 秒を要し得る (ADR-0012 決定13)。ロック待ちなども加わるため `route()` 全体の応答時間に上限は設けていない」に |
| 重要③ グラフ全体の失敗時に application が保持する診断の説明がない | 4.1 に「routing 内部で判定した辺単位の結果は返らない。ただし application が呼び出し前に検出した診断情報はグラフ全体の失敗時にも保持する (ADR-0002 決定5)」と、F1 (VIA) / F2 (AUTO・接続点不正) / F3 (タイムアウト) の例を加えた。ADR-0002 決定5 の原文と突合 |
| 軽微① 「経路の補正は行わない」で端点の補正 (`RouteValidator.snapEndpoints`) の例外が消えた | 1.3 を「利用者が指定した座標の変更や制約を緩和する補正は行わない。ただし配線エンジンの出力に含まれる許容誤差 (1e-6) 内の端点のずれは接続点に合わせて補正する」に |
| 軽微② `withProcessTimeout` が別インスタンスを返す説明が消えた | 2.1 と 2.2 に「期限だけを変えた別のインスタンスを返し、元のインスタンスは変わらない。`router.withProcessTimeout(...)` だけでは変わらない」を復活 |
| 軽微③ クラス図のドットを含む識別子、interface の実装関係 | `class GraphCompleted["RoutingResult.Completed"]` の形式に分離。実装関係を `<|..` に。`EdgeRouter <|.. LibavoidEdgeRouter` を追加。mermaid 11 のパーサーで受理 (`<<interface>> X` の単独行は受理されず `class X { <<interface>> }` を使用) |
| VIA の設計が利用者向けには詳細すぎる | 3.1 を依頼者の案 (6 行) に。起動前検査の順序、座標精度、再探索、警告型の詳細は開発者向け `README.md` の「VIA の設計 (実装時)」だけに置いた |

検証は手順6 の Python `OK 11`、アンカー 95 件で不一致 0、mermaid 3 つ受理、呼び出し例を再コンパイルして実行。依頼者の判定は「重要 3 件と軽微な修正を反映した後、承認」。章構成は他パッケージの利用者向け設計書にも適用してよいとのこと。

## 追記 8　開発者向け設計書の名称変更 (同じ日、依頼者の指示)

`routing/README.md` を `routing/developer-guide.md` に変更した (索引の `docs/design/engine/README.md` と同名で混同しやすいため)。索引、横断の `overview.md`、`routing/` の 4 設計書、規約のひな型の参照を更新した。追記 3〜7 の `routing/README.md` の記述は当時の名称のまま残す。

## 追記 9　開発者向けガイドのレビュー対応 (同じ日、依頼者の指示)

`routing/developer-guide.md` (レビュー時点の名称は `routing/README.md`) への再レビュー (`develop`、ADR-0012、計画 12 と照合) の重要 4 件、軽微 4 件、追加 (変更対象とテストの対応表) に対応。全面的な書き直しはしていない (245 行)。

| 指摘 | 対応 |
|---|---|
| 重要① 依存関係図に依存・呼び出し・戻り値・振り分け・型共有の矢印が混在 | 依頼者の案の静的な依存図に置き換え、「矢印はソースコード上の依存方向を示す。A → B は A が B の型または機能を利用する」を明記。各矢印は import 関係と照合 (例: `VAL --> RC` は `FixedRouteValidator` が `RouteConstraints.forbiddenAreas` を使う、`LA --> RC` は `RouteValidator` が `check` を使う) |
| 重要② 探索用バッファを検証に使うと「要求より近い経路を通す」という説明は不正確 (バッファは最大余白 + 0.5 で、実際には要求を満たす経路を誤って拒否する) | 依頼者の案に。例 (余白 2 と 5 → バッファ 5.5、余白 2 のノードから 3px の経路は要求を満たすがバッファでは拒否) を添えた。`libavoid.md` の同じ行も修正 |
| 重要③ 「再利用すると毎回異なる経路が返る」と「無効にしても再現しなかった」の矛盾 | 「再利用した場合に同一入力から異なる経路が返る事象を検証時に観測した (常に起きるわけではない)。原因は未特定で、再現性を優先して要求ごとに破棄する (ADR-0003 決定1、ADR-0005)」に。`libavoid.md` も同様 |
| 重要④ VIA の再探索で試行間のプロセス再利用の懸念 | VIA の章に「プロセスのライフサイクル」を新設。プロセスの生成・破棄は試行単位、`LOCK` は `route()` 全体で保持、例外時の後始末を実装時に確認する旨と、依頼者のフロー図を加えた |
| 軽微① フローの「残りの辺は返さない」 | 「個別結果をすべて破棄する」に |
| 軽微② 「`finally` で必ず破棄」は破棄の成功まで保証しない | 「`routeLocked` の実行後は正常・異常を問わず `finally` で `disposePool()` を呼び出す。後始末の `RuntimeException` は握りつぶす (意図的な例外処理)。null の要求はロック取得前に拒否され破棄は実行されない」に |
| 軽微③ 「開発者はそれを変えない」と「変えたら更新する」の不整合 | 「内部実装の変更では公開契約を維持する。公開契約の変更を伴う場合は Javadoc・利用者向け仕様・関連する設計書・試験を同じ変更で更新する」に統合 |
| 軽微④ VIA の方向決定規則に例外条件がない | ADR-0012 決定7 の (3) 前後同位置なら到着方向に直進、を追記。ADR-0013 決定1 は決定7 の列挙順の部分だけを改訂し、主軸規則自体は変わらないことを ADR-0013 原文で確認し、「再探索の代替候補は ADR-0013 決定1 のカーソル」と明記 |
| 追加 変更対象とテストの対応表 | 「変更対象と確認する試験」を責務の一覧の直後に新設 (12 行、代表的な試験だけ)。規約の「設計書には試験を載せない」を「利用者向けには載せない。開発者向けには対応表を置く」に改め、開発者向けひな型の責務と境界に「変更対象と確認する代表的な試験」「矢印は依存だけ」を加えた |
| VIA の設計の記載範囲 | 本章は暫定とし、本実装完了後に `routing/via.md` へ独立させることを章頭に明記 |

検証は手順6 の Python `OK 11`、mermaid 4 つ (`developer-guide.md`) を mermaid 11 のパーサーで受理、アンカーの不一致 0。索引に「変更対象と確認する試験」の行を加えた。

## 追記 10　開発者向けガイドの VIA 関連の修正 (同じ日、依頼者の指示)

`routing/developer-guide.md` への再レビュー (重要 3 件、軽微 2 件) に対応。全面的な書き直しはしていない (287 行)。

| 指摘 | 対応 |
|---|---|
| 重要① 方向規則の例外「前後同位置」は非連続の再訪 (S → A → B → A → T) で通常の入力として発生する | 「非連続の再訪の点 B で発生し得る。到着方向も 0 になるのは連続同一点で、起動前検査で拒否されるため通常は到達しない (そのときは WEST → EAST の防御)」に。ADR-0012 決定7 の (3) と (4) を区別した。ADR-0013 決定1 が改訂するのは決定7 の列挙順の部分だけで主軸規則は変わらないことを再確認 (ADR-0013 原文あり) |
| 重要② プロセス破棄の単位が「要求ごと」と「試行単位」で揺れている | 排他制御 (要求単位) とプロセスの生成・破棄 (試行単位)、最大試行回数 (AUTO 1 回 / VIA 16 回)、全辺拒否時の起動 0 回の表をライフサイクルの節に置き、送信の行と守る条件の行を「試行ごとに生成・破棄し、異なる試行間・要求間で再利用しない。現行の AUTO は 1 要求につき最大 1 試行」に統一。`libavoid.md` の同じ行も統一 |
| 重要③ ライフサイクル図に全辺拒否時の分岐と再探索中のグラフ全体の失敗の終了経路がない | 依頼者の案の図に置き換え (起動前検査 → 配線対象がない → Completed、グラフ全体の失敗 → 全試行の個別結果を破棄 → Failed、再探索 → 候補と起動数の判定 → 最良試行)。「再探索中にグラフ全体の失敗が起きたときはそれまでの最良試行を返さず `Failed` 1 件 (ADR-0012 決定13)」を明記 |
| 軽微① application の依存は実装予定の構成 | 図の説明に「application の依存関係は実装予定の構成を含む (直接生成する想定。DI やファクトリで変わる)」を追記 |
| 軽微② 再探索の用語 (clean、retryTargets、advance、保護辺、退行) | VIA の章に用語の表 (5 語) を追加。本実装後の `via.md` でも冒頭に置く |

改名に伴う参照は追記 8 で更新済み (`routing/README.md` への参照は `docs/design/engine/` 配下に残っていないことを再確認)。検証は手順6 の Python `OK 11`、mermaid 4 つ受理、アンカーの不一致 0。

## 追記 11　コミット `dafe257` へのレビュー対応 (同じ日、依頼者の指示)

`docs/design/engine/` 配下 (routing/overview.md、developer-guide.md を除く指定だったが、同じ誤りがあったため 2 ファイルも修正した) のレビュー指摘に対応。文書の修正のみで、Java・試験・ADR は変更していない。

| 優先度 | 指摘 | 対応 |
|---|---|---|
| 高 2-1 | VIA の旧設計 (application が一律に未対応エラーに集約) が現行実装として記載されている。application は未実装で、ADR-0012 で改訂済み | `overview.md`、`routing/overview.md` (位置付けの図、担当しないこと、対応状況、配線方式の扱い、4.1 の例、5.2)、`routing/contract.md`、`routing/developer-guide.md` を「現行の routing は AUTO のみで RouteRequest は経由点を保持できない。VIA は routing が配線を担当することが決定している (ADR-0012・0013)。本番実装に未反映。VIA を扱えない EdgeRouter 実装は対象の辺に UNSUPPORTED_CONSTRAINT を返す」に統一。「VIA の未対応判定」を application の責務から除いた |
| 高 2-2 | 探索用バッファ G を「経路が境界から少なくとも G だけ離れる」と保証として記載 | `libavoid.md` を「探索時に要求余白へ G を加えることで丸め誤差による誤検出を抑制する。G は探索用の調整値であり、返却経路の最低離隔距離として保証しない (check は G を検査しない。接続先ノードの出口区間は通過を許容する)。検証には要求された余白だけを使う」に。`routing/overview.md` 6.3 の「確保する」も「回避幅として使う (保証する値ではない)」に |
| 高 2-3 | 「99000 以上は整数」は誤り (999001 → 1000001 → 1000000 → 999000)。刻みは目安で、判定は往復変換後の誤差 | `libavoid.md` 備考と `routing/overview.md` 6.3 を、依頼者の表 (0〜9,000 で 0.01、9,000〜99,000 で 0.1、99,000〜999,000 で 1、999,000 以上は 10) と「最終的な判定は往復変換後の誤差が Endpoint.TOLERANCE 以下か」に。BigDecimal による往復変換で 999001 → 999000 (ずれ 1)、9000.005 → 9000.0、250.125 → 0.005 を確認 |
| 中 3-1 | 直交性検査は 1e-6 以内のずれを許容するので、両軸に成分を持つ区間が入力され得る。同値は X 軸優先 | `constraints.md` の向きの決め方を依頼者の案に (例 (0, 0) → (10, 0.0000005)、`Math.abs(dx) >= Math.abs(dy)`) |
| 中 3-2 | FIXED の判定表で「明示 = 解決済み」を常に方向検査すると書いたが、`checkDirection` は `offEdge` なら何もしない | `fixed.md` の表を「辺上にある (する)」と「辺上にない (しない、OFF_EDGE)」に分割。「解決できない」の行に「明示があれば FIXED_DIRECTION_MISMATCH が併発し得る」を追記 (`EndState.unresolved` は offEdge=false を確認) |
| 中 3-3 | プロセス期限の変換 (ミリ秒化、0〜Integer.MAX_VALUE への丸め) と、分類が変換前の Duration を使うことが未記載 | `libavoid.md` の公開面に変換の表 (負数 → 0、0.5ms → 0、10 秒 → 10000、30 日 → 2147483647) と分類との不一致を記載。実測で確認 |
| 中 3-4 | `RouteConstraints` のエラー表が FIXED も `check` を使うように読める | 表の前に「AUTO の違反とエラーの対応、および FIXED における同種の検査との比較。FIXED は check を使わず FixedEndChecker / FixedIntrusionChecker が独自に Diagnostic を生成する (共有は forbiddenAreas と Intersections のみ)」を明記 |
| 低 ×8 | 閉じ括弧の欠落 (`overview.md` の developer-guide リンク、追記 8 の改名時の誤り)、「すべて不変 (record)」、`Point.distanceTo(null)` の欠落、「警告が食い違う」→「侵入判定」、「達ん」×2、「別れる」→「分かれる」、端点不一致の文言を `Point[x=…, y=…]` 形式に | すべて修正 |

検証は手順6 の Python `OK 11`、アンカー 97 件で不一致 0、mermaid 3 つ (`routing/overview.md`) 受理。旧設計の文言、`99000 以上は整数`、`少なくとも G だけ離れる`、`達ん`、`別れる` が残っていないことを `grep` で確認。

### 開発担当への引き継ぎ (別タスク)

1. **プロセス期限の変換と失敗分類の不一致。** `LibavoidEdgeRouter.timeoutMillis()` はミリ秒に変換して 0〜`Integer.MAX_VALUE` に丸め、`LibavoidFailureClassifier.classify` は丸める前の `Duration` と経過時間を比べる。0.5ms や 30 日などでは ELK へ渡す期限と分類に使う期限が一致しない (30 日 → ELK は 2147483647ms ≈ 24.8 日、分類は 30 日)。`Duration.toMillis()` は約 2.9 億年を超えると `ArithmeticException` (route() が例外で終わる)。変換後の値を分類にも渡すことを検討。
2. **VIA 本実装の受入試験に加える座標の境界値** (計画 12)。999001 (999000 に戻る、ずれ 1)、999000 (戻る)、9000.005 (9000.0 に戻る)、250.125 (0.005 ずれる)。ADR-0012 決定11 の判定は往復変換後の誤差と `Endpoint.TOLERANCE` なので、刻みの表は期待値に使わない。
3. **ADR の断定の補足・改訂の検討** (developer のみ)。ADR-0006 決定6「探索の最小すき間 G」および「常に余白 + 0.5 以上になる」は検証で確認された保証ではなく探索用の調整値 (開発ガイド「未検証」に 0.5 未満の接近が未確認とある)。ADR-0012 決定11 の「99000 以上は整数」は 999000 まで。`ElkGraphMapper.SEARCH_GAP` の Javadoc「経路が…少なくとも G だけ離れる」、`RouteConstraints` の Javadoc「直交していない応答は検証前に PROTOCOL_ERROR になる」、`RouteFailureKind.UNSUPPORTED_CONSTRAINT` の Javadoc「現バージョンで対応していない必須通過点 (VIA)」(旧設計) は 11d のコメント削減時に設計書に合わせる。
4. `reason` に依存しない契約の Javadoc 1 行追加 (引き続き未実施、11c)。

## 追記 12　残存指摘への対応 (2026-12-31、依頼者の指示)

コミット `b083701` の残存指摘 2 件。文書の修正のみ。

| 指摘 | 対応 |
|---|---|
| ① 座標精度の説明がまだ不正確。刻みの表の最終行「999,000 以上で 10」が開放で、大きい座標で同じ問題が起きる。冒頭の「6 桁で表せない座標はずれ、AUTO の端点では UNSATISFIABLE_CONSTRAINT になる」は許容以内なら補正されるという後半と矛盾 | `libavoid.md` 備考と `routing/overview.md` 6.3 を「平行移動後の座標は有効 6 桁で出力されるため、座標の絶対値が 10 倍になるごとに表現可能な刻みも 10 倍になる。目安: 0〜9,000 で 0.01、〜99,000 で 0.1、〜999,000 で 1、〜9,999,000 で 10、〜99,999,000 で 100 (以降も同様)。AUTO の端点は往復変換後の誤差が `Endpoint.TOLERANCE` を超えた場合にだけ端点不一致となり、以内なら端点補正の対象になる」に |
| ② `constraints.md` の追加文「FixedEndChecker と FixedIntrusionChecker が独自の検査結果から Diagnostic を生成する (共有は forbiddenAreas と Intersections だけ)」は誤り。`FixedIntrusionChecker` は侵入した図形 ID を返すだけで、有効区間なしと侵入の診断は `FixedRouteValidator` が生成する。共有には `Endpoint.isOnEdge` / `matches` も含まれる | 依頼者の案「FIXED は check を使用せず、validation 内で独自に検査・診断生成を行う。AUTO と共有する判定規則は forbiddenAreas、Intersections.crossesInterior、Endpoint.isOnEdge、Endpoint.matches」に。クラス単位の説明は `validation/fixed.md` に委ねた。責務と境界の「だけを再利用」も同じ誤りなので修正。`Diagnostic.of` の呼び出し元 (FixedEndChecker 5 件、FixedRouteValidator 2 件) と `crossedIds` の戻り値を確認 |

追記 11 の「共有は forbiddenAreas と Intersections のみ」は誤りだったため、本追記で訂正する。
