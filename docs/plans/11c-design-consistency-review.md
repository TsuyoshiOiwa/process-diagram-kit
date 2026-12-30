# 11c　整合性確認の結果

- 実施日　2026-12-31。指示書 `docs/plans/11c-design-consistency.md`。初回報告後に依頼者の判断を受け、compact コンストラクターの説明文を「コンストラクタ。」に変えた (下記「レビューでの判断」)。
- 変更は Javadoc 24 ファイル (コメント行のみ)、設計書 1 ファイル (1 行)、開発ガイド 1 ファイル、本結果書 (新設)。Java の実行内容、試験、pom.xml、ADR、AGENTS.md、.opencode は変更していない。コミットはしていない。

## 対象と変更

| 項目 | 内容 |
|---|---|
| 基準 HEAD | `52989e7510616689f46e9bf91804ae4caba6e9b1`。指示書の基準は「11b 完了時点」。切り戻しはしていない |
| 作業前の未コミット差分 | 追跡済みファイルの差分なし。未追跡は `.vscode/`、`docs/plans/07`〜`09c`、`11a`〜`11e` (11b の結果書と同じ)。そのまま |
| `engine/src/main/java/.../` (24 ファイル) | 公開型の Javadoc のみ。`@throws` の追加、誤りの訂正、`<caption>`、現行と設計の区別。コメント以外の行に差分なし (下記「検証」) |
| `docs/design/engine/routing/libavoid.md` | 「`LibavoidEdgeRouter` の公開面」の `COORDINATE_OFFSET` に「パッケージ私有」を追記 (1 行) |
| `engine/README.md` | 12 行 (11 箇所) の訂正 (下記「修正内容」)。削除はしていない。行数は 747 行のまま |
| `docs/plans/11c-design-consistency-review.md` | 本結果書 (新設) |

## 差異一覧

区分の件数。文書の誤り 8、公開契約の欠落 14、コードの不具合の疑い 2、ADR の改訂が必要 2、未決定・保留 8、計 34。

| ID | 対象 | 根拠 A | 根拠 B | 差 | 影響 | 区分 |
|---|---|---|---|---|---|---|
| D01 | `Severity` の Javadoc「重大度は検査ごとに検証処理が決める」 | `Severity.java` | ADR-0010 決定4、`DiagnosticCode.severity()`、`DiagnosticTest` | 旧状の記述。現行はコードからだけ決まり、矛盾は `Diagnostic` のコンストラクターが拒否 | 重大度を個別に指定する誤った使い方を呼び得る | 公開契約の欠落 (Javadoc で訂正) |
| D02 | `RouteFailureKind.UNSUPPORTED_CONSTRAINT` の Javadoc「現バージョンで対応していない必須通過点 (VIA)」 | `RouteFailureKind.java` | ADR-0012 決定3、`contract.md`「エラーの種別と文言」 | ADR-0002 の旧設計 (application が一律に集約)。現行は経由点の受理手段がなく返さない | 設計と現行の混同 | 公開契約の欠落 (訂正) |
| D03 | `EdgeRouter`、`RoutingRequest`、`FixedRoute`、`FixedEdge.toFixedRoute` の Javadoc「他の辺の回避対象として渡す」 | Javadoc 4 箇所 | ADR-0003 決定7、`LibavoidEdgeRouter.routeLocked` (`fixedRoutes` を参照しない) | 設計 (ADR-0002 決定4・10) と現行 (回避しない) の区別がない | 回避を期待した呼び出し | 公開契約の欠落 (追記) |
| D04 | `RoutingResult` の Javadoc 表「配線エンジン自体が異常終了 → Failed」 | `RoutingResult.java` | ADR-0002 決定5、`RoutingResult.Failed` の説明、`contract.md`「結果」 | `Failed` の範囲が狭い (実行ファイルの欠落、解読失敗を含む) | 軽微 | 公開契約の欠落 (訂正) |
| D05 | `<table>` に `<caption>` がない (`RoutingResult` 1、`FixedRouteValidator` 2) | `javadoc:javadoc` の 3 errors | — | javadoc が失敗する | 検査を通せない | 公開契約の欠落 (形式。追記) |
| D06 | `RouteResult.Failed`、`RoutingResult.Failed` の `reason` が文言であること (分岐は `kind`) の記述がない | Javadoc | `routing/overview.md` 4.1、`developer-guide.md`「守る条件」 | 文言で分岐すると文言の変更で壊れる | 呼び出し側の誤実装 | 公開契約の欠落 (追記。11b 追記 6 から引き継ぎ) |
| D07 | `LibavoidEdgeRouter` の Javadoc「探索は必ずそれより 0.5 以上離れる」 | `LibavoidEdgeRouter.java` | `libavoid.md`「探索用バッファ」(G は調整値で保証しない)、開発ガイド「未検証」 | 未確認の事柄を保証のように記述 | 過度な期待 | 公開契約の欠落 (訂正) |
| D08 | `LibavoidEdgeRouter` の Javadoc「PoC では fixedRoutes を使わない (設計判断は ADR に残す)」 | `LibavoidEdgeRouter.java` | ADR-0003 決定7 (採択済み) | 決定済みを未決のように記述 | 軽微 | 公開契約の欠落 (訂正) |
| D09 | `LibavoidEdgeRouter` が返す種別 (`NO_ROUTE` を返さない、`UNSUPPORTED_CONSTRAINT` を返さない) の記述がない。`RouteFailureKind.NO_ROUTE` の Javadoc は「ADR-0002 を参照」だけ | Javadoc | ADR-0003 決定3、ADR-0012 決定3、`contract.md` の表の「`LibavoidEdgeRouter` が返すか」 | 公開契約の欠落 | 種別の発生を誤って期待 | 公開契約の欠落 (追記) |
| D10 | `withProcessTimeout` に `@param`/`@return`/`@throws` とミリ秒化・丸めの規則がない | `LibavoidEdgeRouter.java` | `libavoid.md`「公開面」(負数 → 0、0.5ms → 0、30 日 → 2147483647)、`timeoutMillis()` | 公開契約の欠落 | 期限の解釈の誤り | 公開契約の欠落 (追記。丸めと分類の不一致は D26 へ) |
| D11 | 設計書が `COORDINATE_OFFSET` を「`LibavoidEdgeRouter` の公開面」に列挙 | `libavoid.md` | 本番コード (`static final`、`public` なし) | パッケージ私有 | 誤り (軽微) | 文書の誤り (設計書で訂正) |
| D12 | `COLLINEARITY_TOLERANCE` の Javadoc に既知の誤判定 (短い区間) がない | `FixedRouteValidator.java` | ADR-0010「適用条件」、`fixed.md`「備考」、`FixedRouteCollinearityEvaluationTest` | 許容誤差の適用範囲の欠落 | 短い区間での誤警告を仕様と誤認 | 公開契約の欠落 (追記) |
| D13 | `DiagnosticCode` 各定数の Javadoc「対象の端・期待座標・実座標を返す」等。構造化フィールド (`end`、`subjectIds`) と文言の区別が不明 | `DiagnosticCode.java` | `fixed.md`「エラーの種別と文言」の `end` / `subjectIds` 列、`FixedEndChecker` (不一致と方向は `List.of()`) | 公開契約の欠落 | 文言の解析で対象を探す実装 | 公開契約の欠落 (訂正) |
| D14 | `RouteConstraints` の Javadoc「直交していない応答は検証の前に PROTOCOL_ERROR になる」 | `RouteConstraints.java` | `constraints.md`「向きの決め方」、`Polyline.ORTHOGONAL_TOLERANCE` | 許容内のずれで両軸に成分を持つ区間が入力され得る | 軽微 | 公開契約の欠落 (訂正) |
| D15 | record 型と公開メソッドの `@throws` (null、空白、重複、非有限、負) が未記載 | Javadoc 20 型 | `contract.md`、`geometry.md`「エラーの種別と文言」、本番コードの例外 | 公開契約の欠落 | 例外の種別を開かずに分からない | 公開契約の欠落 (追記) |
| D16 | 開発ガイド「2. パッケージの責務」の表と本文「現行は `UNSUPPORTED_CONSTRAINT` を記録し」「現行は VIA を routing を呼ぶ前に application が未対応と判定する」 | `engine/README.md` | ADR-0012「対象」(application は未実装で処理はコードに存在しない)、`routing/overview.md` 1.4 | 未実装の application の処理を現行と記述 | 文書の誤り | 文書の誤り (開発ガイドで訂正) |
| D17 | 開発ガイド「実装済みの動作」「VIA の未対応判定は application が行い」 | `engine/README.md` | 同上 | 未実装の処理を実装済みの節に記載 | 文書の誤り | 文書の誤り (訂正) |
| D18 | 開発ガイド「結合試験は `@Tag("integration")` (`LibavoidEdgeRouterIntegrationTest`)」 | `engine/README.md` | `grep -l '@Tag("integration")'` (4 クラス) | Via 試作の 3 クラスのタグが漏れている。`-DexcludedGroups=integration` で 42 件が除かれる | 文書の誤り | 文書の誤り (訂正) |
| D19 | 開発ガイド「失敗の分類のうち再現できたもの」の `UNSUPPORTED_CONSTRAINT` 行「application が VIA 未対応を判定する」 | `engine/README.md` | ADR-0012 決定3、`contract.md` | 旧設計 | 文書の誤り | 文書の誤り (訂正) |
| D20 | 開発ガイド「VIA の設計 (11)」「未検証」の「99000 以上は整数 / それ以上は整数」 | `engine/README.md` | 往復変換の実行 (999001 → 999000、9999001 → 9999000)、`libavoid.md`「備考」 | 999000 以上は 10 刻み | 文書の誤り | 文書の誤り (訂正。ADR-0012 決定11 の同じ記述は D31 へ) |
| D21 | 開発ガイド「6. 現在の実装状況 (2026-12-28)」の見出し日付 | `engine/README.md` | 本文 (2026-12-30 の ADR-0013 まで) | 見出しが古い | 軽微 | 文書の誤り (訂正) |
| D22 | 開発ガイド「2. パッケージの責務」「3. 処理順と依存方向」で `fixedRoutes` を回避対象として渡すことを現行のように記述 | `engine/README.md` | ADR-0003 決定7 | 設計と現行の区別がない | 文書の誤り | 文書の誤り (注記の追加) |
| D23 | プロセス起動の費用の実測値が 3 箇所で違う。`LibavoidEdgeRouter` の Javadoc「50〜90ms」、ADR-0003 決定1「6〜10ms、初回 83〜361ms」、開発ガイド「性能」1 辺 7〜12ms | 3 箇所 | 出所は特定できない | 測定条件の違いと思われるが確認できない | 実測値の信用 | 未決定・保留 (11d で Javadoc から実測値を外す候補。出所は開発担当へ) |
| D24 | `ElkGraphMapper.SEARCH_GAP` の Javadoc「経路が…少なくとも G だけ離れる」(パッケージ私有) | `ElkGraphMapper.java` | `libavoid.md`「探索用バッファ」 | D07 と同じ誤り。公開型ではない | 11c の対象外 | 未決定・保留 (11d で設計書に合わせる) |
| D25 | `LibavoidFailureClassifier.classify` の `@param processTimeout`「ELK に設定したプロセス期限」(パッケージ私有) | `LibavoidFailureClassifier.java` | `LibavoidEdgeRouter.routeLocked` (丸める前の `Duration` を渡す) | 記述と実装が違う | 軽微 | 未決定・保留 (11d。本体は D26) |
| D26 | `LibavoidEdgeRouter.timeoutMillis()` の丸めと `LibavoidFailureClassifier.classify` の期限の不一致。`Duration.toMillis()` のあふれ | 本番コード | `libavoid.md`「公開面」(備考)、11b 追記 11 の引き継ぎ 1 | 0.5ms や 30 日で ELK へ渡す期限と分類の期限が一致しない。約 2.9 億年超で `ArithmeticException` (`route()` が例外で終わる) | 極端な期限で `TIMEOUT` / `ABNORMAL_EXIT` の分類が誤る | コードの不具合の疑い (開発担当へ) |
| D27 | 図形と辺の同名、予約語なしの受理に恒久の試験がない | `RoutingRequestTest` | ADR-0011 決定1・4、`contract.md`「備考」 | 一時試験 (10 の P1・P2・P6) だけで恒久試験がない | 回帰を検出できない | コードの不具合の疑い (試験の欠落。開発担当へ) |
| D28 | `ElkGraphMapper.toElk` の `duplicate shape id` 検査が `RoutingRequest` と二重 | `ElkGraphMapper.java` | ADR-0011「未決定・検証事項」 | 二重 (防御) | なし | 未決定・保留 (ADR-0011 の未決定どおり。12 で判断) |
| D29 | `ElkGraphMapper.readRoute` はセクション 2 つ以上を検出しない | `ElkGraphMapper.java` | ADR-0012 決定9 (12 で追加)、`libavoid.md`「契約」「備考」 | 未実装の決定 | 現行は観測なし | 未決定・保留 (12 で実装) |
| D30 | ADR-0006 決定6「探索の最小すき間 G」「常に余白 + 0.5 以上になる」。開発ガイド「この実装が受け入れる制約」の抜粋「探索は必ずそれより 0.5 以上離れる」 | ADR-0006、`engine/README.md` | 開発ガイド「未検証」(G より小さい距離は未確認)、`libavoid.md` | ADR の断定が検証で確認された保証ではない | ADR と設計書の結論が違う | ADR の改訂が必要 (開発担当へ。開発ガイドの抜粋は ADR に合わせたまま) |
| D31 | ADR-0012 決定11「99000 以上は整数」 | ADR-0012 | D20 の往復変換 | 999000 以上は 10 刻み | 軽微 | ADR の改訂が必要 (補足。開発担当へ) |
| D32 | ADR-0004 決定1 の `EndpointValidator.TOLERANCE`、開発ガイド「座標の平行移動による端点の丸め誤差」の同名 | ADR-0004、`engine/README.md` | ADR-0009 (`Endpoint.TOLERANCE` に移動) | ADR は当時の名前 (原文は書き換えない)。開発ガイドの箇所は 2026-12-27 の実測記録 | 読み手が旧名を探す | 未決定・保留 (ADR は改訂しない。開発ガイドは記録。注記が要るかは 11e) |
| D33 | 開発ガイド「LibavoidEdgeRouter の処理」は 8 番、`libavoid.md`「`routeLocked` の処理順」は 10 ステップ | `engine/README.md` | `libavoid.md` | 意味は同じ、分割が違う | なし | 未決定・保留 (11e で正とする方を決める) |
| D34 | `Obstacle.id` は `String`、`Node.id` は `NodeId` (非対称) | 本番コード | ADR-0006 決定1、`contract.md`「備考」 | 仕様どおり。`Endpoint.nodeId` が `Obstacle` を指すかは文字列比較 | `NodeId` と `Obstacle` の Javadoc に「文字列が一致しても解決しない」があり、公開契約としては足りていると判断 | 未決定・保留 (仕様変更の提案ではない。11b 引き継ぎ 6) |

照合して差異がなかった単位 (手順2 の表)。設計書・ADR・Javadoc・本番コード・試験が同じ結論だった。

- 配線結果の件数・順序・失敗の 2 階層 (`RoutingResult`、`RouteResult`、ADR-0002 決定5、`RoutingResultTest`、`LibavoidEdgeRouterTest`「結果は入力の辺の順序で1件ずつ返す」)。ADR-0002 決定5 の「欠落」は ADR-0003 決定3 で解決済みで、設計書と本番コード (`PROTOCOL_ERROR`) は一致する。
- AUTO の応答の検査順と失敗分類 (`routeLocked`、`RouteValidator.validate` の理由の並び、ADR-0004、ADR-0013 決定2 の表、`LibavoidEdgeRouterTest` の「補正で元の非直交応答を隠さない」等)。
- 出口規則・接続方向・禁止領域 (`RouteConstraints` の判定 5 規則、`exitSegments`、`ownAreaAllows`、ADR-0006 決定4・5、ADR-0007、ADR-0008、`RouteConstraintsTest` 38 件)。
- FIXED の検査順・重大度・警告条件 (`FixedRouteValidator.check` の 1〜5、`DiagnosticCode` の 7 コードと重大度、ADR-0009、ADR-0010、`FixedRouteValidatorTest`)。
- `Endpoint.TOLERANCE` (1e-6)、`Polyline.ORTHOGONAL_TOLERANCE` (1e-6)、`COORDINATE_OFFSET` (1000.0)、`COLLINEARITY_TOLERANCE` (1e-9) の値と ADR-0004・0006・0009・0010 の記述。
- ID の契約 (`RoutingRequest` の 4 種のメッセージ、ADR-0011 決定1〜4、`RoutingRequestTest`)。
- VIA の状態 (`RouteRequest` は 3 引数、試作は `src/test` の `routing.libavoid` 配下、ADR-0012・0013 は「本番コードは変わっていない」)。
- 設計書 7 件と索引の記述と本番コード (型名、メソッド、定数、文言、処理順)。

## 修正内容

### 設計書

- `libavoid.md`「`LibavoidEdgeRouter` の公開面」。`COORDINATE_OFFSET` はパッケージ私有の定数であることを追記 (D11)。公開 API の一覧 (`routing/overview.md` 2.2) には元から含まれていない。

### 開発ガイド (`engine/README.md`)

削除はしていない。現行と違う記述を訂正し、設計と現行の区別がない箇所に注記を加えた。

| 箇所 | 訂正 |
|---|---|
| 「2. パッケージの責務」routing の段落 | 末尾に「現行の `LibavoidEdgeRouter` は `fixedRoutes` を配線に使わない (ADR-0003 決定7)」を追記 (D22) |
| 同、配線方式の表の VIA 行と FIXED 行、直後の段落 | 「現行は `UNSUPPORTED_CONSTRAINT` を記録し」「現行は…application が未対応と判定する」を、application は未着手で処理はコードに存在しないこと、`RouteRequest` に経由点がなく `UNSUPPORTED_CONSTRAINT` を返す手段もないことに訂正 (D16) |
| 「3. 処理順と依存方向」の図の直後と箇条書き | 図の「回避対象」の辺は設計であり、現行は `fixedRoutes` を配線に使わない旨を追記 (D22) |
| 「6. 現在の実装状況」の見出し | (2026-12-28) → (2026-12-30) (D21) |
| 「実装済みの動作」の VIA の項 | 未実装であること、`UNSUPPORTED_CONSTRAINT` を返さないこと、application の処理はコードに存在しないことに訂正 (D17) |
| 「コマンド」の結合試験の説明 | タグが付く 4 クラス (`LibavoidEdgeRouterIntegrationTest`、`ViaFeasibilitySpikeTest`、`ViaVerificationSpikeTest`、`ViaMixedSpikeTest`) を列挙 (D18) |
| 「失敗の分類のうち再現できたもの」の `UNSUPPORTED_CONSTRAINT` 行 | 「発生しない。routing は返さない。application は未実装。ADR-0012 決定3 では VIA を扱えない `EdgeRouter` 実装が返す (12 で実装)」に訂正 (D19) |
| 「VIA の設計 (11)」の「座標」、「未検証」の座標の項 | 「それ以上は整数」を「99000 〜 999000 で 1、999000 以上は座標の絶対値が 10 倍になるごとに 10 倍 (999001 は 999000 に戻る)」に訂正 (D20)。往復変換を実行して確認 |

### Javadoc に補った公開契約 (24 ファイル、コメント行のみ)

- `<caption>` 3 件 (`RoutingResult` 1、`FixedRouteValidator` 2)。javadoc の errors を 0 にした (D05)。
- `@throws` の追加 (D15)。record 型の Javadoc には `@throws` を書けない (javadoc 21 は「invalid use of @throws」の error になる) ため、compact コンストラクターの直前に Javadoc を置いた (説明文は「コンストラクタ。」。例外の出る条件は `@throws` に明示してある)。対象は `Point`、`Rect`、`Segment`、`Polyline`、`EdgeId`、`NodeId`、`Node`、`Obstacle`、`Endpoint`、`RouteRequest`、`RoutingRequest`、`RoutingResult.Completed` / `Failed`、`RouteResult.Routed` / `Failed`、`FixedRoute`、`RouteConstraints.ForbiddenArea` / `Violations`、`FixedEdge`、`FixedEnd`、`Diagnostic`、`FixedRouteValidator.Request` / `EdgeValidation` / `Result` (コンストラクターは `@throws NullPointerException` を追加)。メソッドは `RoutingResult.Completed.find`、`RouteConstraints.forbiddenAreas` / `check`、`Diagnostic.of`、`FixedEnd.explicit` / `unspecified`、`FixedRouteValidator.Result.diagnosticsFor`、`Rect.expand` (余白は有限で 0 以上)、`LibavoidEdgeRouter.withProcessTimeout`。
- 誤りの訂正。`Severity` (D01)、`RouteFailureKind` の `NO_ROUTE` と `UNSUPPORTED_CONSTRAINT` (D02、D09)、`RoutingResult` の表 (D04)、`LibavoidEdgeRouter` の「0.5 以上離れる」と「PoC では」(D07、D08)、`RouteConstraints` の「直交していない応答」(D14)、`DiagnosticCode` の各定数 (D13)。
- 現行と設計の区別の追記。`EdgeRouter` (VIA は決定済み・未実装、FIXED の回避は現行なし)、`RoutingRequest` (`fixedRoutes`)、`FixedRoute`、`FixedEdge.toFixedRoute` (D03)。`RoutingRequest` に図形と辺の名前空間が別々であることと予約語がないこと (ADR-0011 決定1〜4)、`EdgeId` / `NodeId` に比較規則を追記。
- その他の追記。`kind` で分岐し `reason` に依存しない契約 (`RouteResult.Failed`、`RoutingResult.Failed`、`RoutingResult`) (D06)。`LibavoidEdgeRouter` の返す種別 (D09)。`withProcessTimeout` の丸めの規則と分類との不一致、`toMillis()` のあふれ (D10、D26 は引き継ぎ)。`close()` が冪等で後始末の失敗を投げないこと。`COLLINEARITY_TOLERANCE` の既知の誤判定と使わない判定 (D12)。`Endpoint.TOLERANCE` の使途と使わない比較。

意図的に残した警告 54 件 (規約 3章の「名前や制御構造の読み上げ」に当たるため足さない)。

| 種別 | 件数 | 内容 |
|---|---:|---|
| `no @return` | 35 | record アクセサ (`RoutingShape.body` / `margin` / `forbidden` / `diagnosticId`、`RouteResult.edgeId`、`Result` の 7 アクセサー、`DiagnosticCode.severity`、`FixedEnd.isDirectionExplicit` 等) と、説明文に戻り値が書かれた取得メソッド (`Rect.right` / `bottom`、`Polyline.start` / `end` / `segments` / `isOrthogonal`、`Segment.isDegenerate`、`Point.distanceTo`、`Intersections.crossesInterior`、`FixedEdge.toFixedRoute`、`RoutingRequest.nodesById`、`Completed.find`、`diagnosticsFor`) |
| `no comment` | 6 | `Severity.ERROR` / `WARNING`、`Side` の 4 定数。説明は型の Javadoc にある |
| `no @param` | 13 | `Segment.of(x1, y1, x2, y2)`、`Intersections.crossesInterior`、`Point.distanceTo(other)`、`Rect.contains(point)`、`Polyline.of(points)`、`Completed.find(edgeId)`、`Result.diagnosticsFor(edgeId)`。引数名が自明で契約は説明文にある |

前後。errors 3 → 0、warnings 98 → 54 (`no @return` 40 → 35、`no comment` 29 → 6、`no @param` 28 → 13、`no main description` 1 → 0)。`no comment` の減少の大部分は compact コンストラクターに `@throws` を置くために加えた Javadoc による (23 件)。残る 6 件は列挙定数。

## 開発担当への引き継ぎ

手を付けていない。判断内容・根拠・影響を記す。

1. **プロセス期限の丸めと失敗分類の不一致 (D26、11b 追記 11 の引き継ぎ 1 を再確認)。** `LibavoidEdgeRouter.timeoutMillis()` はミリ秒に変換して 0〜`Integer.MAX_VALUE` に丸め、`LibavoidFailureClassifier.classify` は丸める前の `Duration` と経過時間を比べる。0.5ms (ELK は 0、分類は 0.5ms)、30 日 (ELK は 2147483647ms ≈ 24.8 日、分類は 30 日) で分類が誤り得る。`Duration.toMillis()` は約 2.9 億年を超えると `ArithmeticException` で `route()` が例外を投げる。影響は極端な期限を指定した場合だけ。修正案は変換後の値を分類にも渡すことと、`withProcessTimeout` での事前検証。Javadoc には現行の動作を記した (D10)。
2. **図形と辺の同名、予約語なしの受理に恒久の試験がない (D27、11b の引き継ぎ 3)。** 本番コード (`RoutingRequest` が図形 ID とエッジ ID を別々の `HashSet` で検査する、`Identifiers.requireNonBlank` は null と `isBlank` だけを見る) と ADR-0011 決定1〜4 は一致する。根拠は出力を記録して削除された一時試験 (10 の P1・P2・P6) だけ。`RoutingRequestTest` に `Node` `A` + `EdgeId` `A` の受理と `__via__`、`#`、`~` を含む ID の受理を固定する試験の追加を提案する。
3. **ADR-0006 決定6 の「探索の最小すき間 G」と「常に余白 + 0.5 以上になる」の補足・改訂 (D30、11b の引き継ぎ 3)。** 開発ガイド「未検証」に G より小さい距離で境界に近づく経路が未確認とあり、07 の実測 (A-13、C-07) は「0.5 離れた」事実を記すだけで保証の検証ではない。設計書 `libavoid.md` は G を調整値としている。ADR の断定を「調整値であり、返却経路の最低離隔距離として保証しない」に改訂するか、保証を実測で確認するか。開発ガイド「この実装が受け入れる制約」は ADR の抜粋なので ADR に合わせたまま残した。
4. **ADR-0012 決定11 の「99000 以上は整数」の補足 (D31)。** 999000 以上は 10 刻み (往復変換で 999001 → 999000、9999001 → 9999000 を確認)。ADR-0013 の差分形式で補足するか、12 の受入試験 (計画 12) の期待値で扱うか。設計書と開発ガイドは訂正した (D20)。

## 11d 用の区分

11b の対応表の各行を、11b 追記 2 以降の現行の節名で読み替えた。

| 既存資料の節 (開発ガイド) | 移行先 | 区分 |
|---|---|---|
| 「2. パッケージの責務」の routing と validation の行 | `overview.md`「依存方向」「処理の段階と検査」、各設計書「責務と境界」 | 削減可 (未着手パッケージの行は残す) |
| 「3. 処理順と依存方向」の検査段階の表 | `overview.md`「処理の段階と検査」 | 削減可 (mermaid の図は application が未着手なので残す) |
| 「実装済みの動作」配線の内部モデル (ADR-0002) | `contract.md`「エラーの種別と文言」 | 削減可 |
| 「RoutingRequest の構築時検査」 | `contract.md`「要求」 | 削減可 (「同名・予約語なしは恒久の試験がない」は `contract.md`「備考」にある) |
| 「RoutingResult.Completed は null と…」、「結果の契約 (ADR-0002 決定5)」 | `contract.md`「配線の単位」「結果」、`libavoid.md`「`routeLocked` の処理順」 | 削減可 |
| 「VIA の未対応判定は application が行う」 | `contract.md`「責務と境界」、`routing/overview.md`「1.4 対応状況」「3.1 配線方式の扱い」 | 削減可 (11c で現行に訂正済み) |
| 「図形の型分離と余白 (ADR-0006 決定1〜3)」 | `contract.md`「図形」「接続点」、`geometry.md`「契約」の `Rect` | 削減可 |
| 「経路の検証 (ADR-0006 決定4・5)」の接続方向、有効な区間、出口規則、理由の並び | `constraints.md`「判定の規則」「自己ループと直接接続」「エラーの種別と文言」、`libavoid.md`「経路の検証」 | 削減可 |
| 「探索用バッファ (ADR-0006 決定6)」 | `libavoid.md`「探索用バッファ」 | 削減可 (帯、C-05 / C-07、B-06 の実測は残す) |
| 「LibavoidEdgeRouter の処理」1〜8 | `libavoid.md`「`routeLocked` の処理順」1〜10、「`LibavoidEdgeRouter` の公開面」 | 削減可 (8 と 10 の分割のどちらを正とするかは 11e、D33) |
| 「決定済みで未実装の仕様 (ADR-0002)」 | `contract.md`「責務と境界」、`routing/overview.md`「1.4」「3.1」 | 保留 (未実装の決定。12 で本実装が済むまで残す) |
| 「ELK Libavoid とネイティブ実行ファイル」の OSGi 外の初期化、連携方式、ELK のグラフへの変換で確認した事項、余白と探索用バッファ | `libavoid.md`「レイアウト呼び出し」「`LibavoidEdgeRouter` の公開面」「ELK のグラフへの変換」「探索用バッファ」 | 削減可 (取得方法、sha256、推移的依存、server プロトコルの書式、実行条件、ライセンスは残す) |
| 「座標の平行移動による端点の丸め誤差 (ADR-0004)」 | `libavoid.md`「経路の検証」「`routeLocked` の処理順」7〜8 | 削減可 (実測の数値は残す。`EndpointValidator.TOLERANCE` の旧名は D32) |
| 「再現性」 | `libavoid.md`「`LibavoidEdgeRouter` の公開面」 | 削減可 (表と実測は残す。ADR-0005 の検証範囲) |
| 「固定経路 (`FixedRoute`、実測)」 | `contract.md`「固定経路」、`libavoid.md`「守る条件」 | 削減可 (実測は残す) |
| 「失敗の分類のうち再現できたもの」 | `libavoid.md`「エラーの種別と文言」 | 削減可 (再現方法の表は残す) |
| 07「ADR-0006 の実装と実測」の現行仕様の部分 | `libavoid.md`「探索用バッファ」 | 削減可 (ルーター経由の実測表と「受け入れる制約」の抜粋は残す。抜粋の「0.5 以上離れる」は D30) |
| 07a「出口規則の訂正」の規則の部分 | `constraints.md`「判定の規則」5、「自己ループと直接接続」 | 削減可 (修正前後の比較表は残す) |
| 08「固定経路の検査」の入出力と判定 | `fixed.md`「入力」「結果」「診断」「辺 1 本の検査順」「余白からの退出と侵入」 | 削減可 (F01〜F12 の表は試験の期待値の由来なので残す) |
| 08a「固定経路の検査の改善」の角のポートの適用条件の表、重大度の一元化、辺ごとの結果、検査処理の分割 | `fixed.md`「端の解決と角の接続点」「診断」「結果」「責務と境界」 | 削減可 (公開 API の変更と移行の表、A01〜A07 の実測表は残す。適用条件の表は ADR-0010 にもあるが ADR は変えない) |
| 08a「同一直線判定の比較」 | `fixed.md`「同一直線上の同方向」(現行の制約と「採否は未判断」だけ) | 残す (比較表は `FixedRouteCollinearityEvaluationTest` の期待値の由来。採否は未判断) |
| 09〜09c (VIA の調査・検証・修正) の現行仕様への影響 | なし (`routing/overview.md`「1.4」に試作の所在だけ) | 残す (実測・経緯。設計書は 12 で `routing/via.md`) |
| 10「ID の採番・名前空間・互換性」の「現行の動作 (変更なし)」 | `contract.md`「要求」、`routing/overview.md`「3.3 ID のルール」 | 削減可 (「契約 (12 で実装)」は残す) |
| 11「VIA の設計」 | `developer-guide.md`「VIA の設計 (実装時)」、`routing/overview.md`「3.1」 | 削減可 (規則の部分。Q1〜Q9、S1〜S6、R1〜R5 の実測と脚本化した追跡は残す) |
| ADR の決定番号 | 各設計書「関連資料」 | 残す (ADR は移さない) |
| 公開型の Javadoc | 対応する設計書の「契約」 | 残す (公開契約は Javadoc に自足。規約 3章) |
| 11a D1 | `contract.md`「配線の単位」「結果」 | 削減可 |
| 11a D2 | `libavoid.md`「`routeLocked` の処理順」7〜8、「経路の検証」 | 削減可 (局所コメント「端点の補正で隠さない。非直交の応答は補正の前にグラフ全体の失敗にする。」は残す) |
| 11a D3 | `fixed.md`「エラーの種別と文言」「余白からの退出と侵入」 | 削減可 (測定の経緯は残す) |
| 11a D4 | `routing/overview.md`「1.4」「3.1」、`developer-guide.md`「VIA の設計 (実装時)」 | 残す (`RouteRequest` の「現時点ではこの型に含めない」は本番が変わるまで維持) |
| 11a D5 | なし (採用内容は ADR-0012 決定6) | 残す (開発ガイドは要約。結果書 `09-via-review.md` §2 が本体) |

Javadoc の 11d 用の区分 (11c で手を付けていないもの)。

| 対象 | 区分 | 備考 |
|---|---|---|
| `LibavoidEdgeRouter` の Javadoc「実測で決めた実装上の規則」6 つ | 削減可 | 移行先は `libavoid.md`「`LibavoidEdgeRouter` の公開面」「守る条件」と開発ガイド。局所の理由 (再現性の観測、原点のダミーノード、`0.0 → -0.0`) は残す (11b の引き継ぎ 9) |
| 同 Javadoc の「実測 50〜90ms」 | 保留 | 出所不明 (D23)。ADR-0003 と開発ガイドの値と合わない |
| `ElkGraphMapper.SEARCH_GAP` の Javadoc「少なくとも G だけ離れる」(パッケージ私有) | 削減可 | 設計書に合わせて「調整値」に (D24) |
| `LibavoidFailureClassifier.classify` の `@param processTimeout` の説明 (パッケージ私有) | 削減可 | 「丸める前の `Duration`」に (D25)。D26 の修正で変わる |
| `LibavoidFailureClassifier` の Javadoc の `<table>` (パッケージ私有、`<caption>` なし) | 削減可 | 既定の可視性では検査対象外。`<caption>` を加える |
| `ElkGraphMapper` の Javadoc の試験 ID の参照 (06 A-08、B-06、B-08) | 残す | 理由が併記されている |
| 開発ガイド 09・09a の節の「application が VIA を `UNSUPPORTED_CONSTRAINT` とする契約は維持する」 | 保留 | 当時 (ADR-0012 の前) の記録。依頼者の判断で注記を入れずに残す (下記「レビューでの判断」) |

## 検証

リポジトリ直下で実行した。

| コマンド | 前 | 後 |
|---|---|---|
| `git rev-parse HEAD`、`git status --short`、`git diff --stat` | `52989e7`、追跡済みの差分なし、未追跡は 11b と同じ | 変更 26 ファイル (上記) + 本結果書 |
| `java -version`、`mvn -version` | OpenJDK 21.0.2 (GraalVM CE 21.0.2+13.1)、Maven 3.9.9 | 同じ |
| `mvn -B -f engine/pom.xml clean verify` | 379 件、失敗 0、エラー 0、スキップ 0 (24 クラス) | 379 件、失敗 0、エラー 0、スキップ 0。クラスごとの件数も同一 (`surefire-reports` の 24 クラスを照合) |
| `mvn -B -f engine/pom.xml org.apache.maven.plugins:maven-javadoc-plugin:3.12.0:javadoc` | 終了コード 1。3 errors (`no caption for table`)、98 warnings | 終了コード 0。**0 errors、54 warnings** (内訳は「修正内容」) |
| コメント以外の差分の確認 (`git diff -U0 -- engine/src` の変更行を `/**`、`*`、`*/`、`//` 以外で絞る。さらにコメントを削除して HEAD と比較) | — | 該当なし (24 ファイルとも非コメント行は同一) |
| 11b 手順6 の Python (設計書と開発ガイドの末尾改行、行末空白、相対リンク) | — | `OK 11` |
| `git diff --check` | — | 出力なし |
| `git diff --stat -- engine/pom.xml docs/adr AGENTS.md .opencode` | — | 出力なし |
| 往復変換 (`BigDecimal(x + 1000).round(MathContext(6, HALF_EVEN)) - 1000`) の実行 | — | 999001 → 999000、9999001 → 9999000、9000.005 → 9000.0、250.125 → 250.1199999999999 |
| `grep -l '@Tag("integration")'` | — | 4 クラス |
| `engine/README.md` の行数 | 747 行 | 747 行 (行の追加なし。12 行を訂正) |

- `javadoc:javadoc` の warnings は 11a と同じく「`no @return` 等は record アクセサ由来」の内訳を今回初めて全件分類した (上表)。`src/test` の `javadoc:test-javadoc` は未実行 (必須ではない)。
- **`javadoc:javadoc` の件数の数え方。** 生成物 `engine/target/reports/apidocs` が残っていると、既定のゴールは約 3 秒で終了し再生成も警告の出力もしなかった (終了コード 0、errors 0、warnings 0 と見える)。件数を比べるときは `mvn -f engine/pom.xml clean` のあと、または `engine/target/reports/apidocs` を削除してから実行する。本結果書の数値はすべて削除後に実行したものである。
- レビュー後の再確認 (説明文の変更後)。`clean verify` 379 件、失敗 0、エラー 0、スキップ 0 (クラスごとの件数も基準と同一)。javadoc は 0 errors / 54 warnings (内訳は同じ)。コメント以外の行に差分なし。`git diff --check` 出力なし。
- 対象外の差分は作業前から増えていない (`engine/pom.xml`、`docs/adr`、AGENTS.md、`.opencode` に差分なし。未追跡ファイルは本結果書だけ増えた)。
- mermaid の描画は未確認 (図は変更していない)。

## 引き継ぎ

- **11d。** 「11d 用の区分」のとおり。Javadoc の実測値 (D23)、パッケージ私有の Javadoc 3 件 (D24、D25、`<caption>`)、`LibavoidEdgeRouter` の規則 6 つ。開発ガイドは対応表の「削減可」の行。
- **11e。** 「LibavoidEdgeRouter の処理」の 8 と 10 のどちらを正とするか (D33)。09・09a の節の旧契約の記述に注記を入れるか。`EndpointValidator.TOLERANCE` の旧名 (D32) に注記を入れるか。
- **12 (VIA 本実装)。** `readRoute` のセクション数の検出 (D29)、`IdIssuer` 移設時の `duplicate shape id` の二重検査 (D28)。`RouteRequest`・`RouteResult.Routed`・`RouteFailureKind.UNSUPPORTED_CONSTRAINT`・`EdgeRouter` の Javadoc は ADR-0012 決定1・3・14 と`developer-guide.md`「VIA の設計 (実装時)」に合わせて更新する。今回の Javadoc は「決定済み・未実装」として書いた。
- **pom.xml の差分案 (適用していない)。** `javadoc:javadoc` を継続的に使うための案。版は完全修飾で使った 3.12.0。errors は失敗にし、残した 54 件の warnings は合否にしない。

  ```xml
  <!-- properties に追加 -->
  <maven-javadoc-plugin.version>3.12.0</maven-javadoc-plugin.version>

  <!-- build/plugins に追加 -->
  <plugin>
    <groupId>org.apache.maven.plugins</groupId>
    <artifactId>maven-javadoc-plugin</artifactId>
    <version>${maven-javadoc-plugin.version}</version>
    <configuration>
      <doclint>all</doclint>
      <failOnWarnings>false</failOnWarnings>
    </configuration>
    <executions>
      <execution>
        <id>javadoc-check</id>
        <phase>verify</phase>
        <goals>
          <goal>javadoc</goal>
        </goals>
      </execution>
    </executions>
  </plugin>
  ```

  既定の doclint で errors は失敗になる。`failOnWarnings` は規約 3章の「警告を消すためだけの定型文を加えない」と併せて運用する。
- **レビューでの判断 (依頼者、2026-12-31)。** 報告した 3 点の判断。残る 2 点は指摘がないので実装のまま。
  1. compact コンストラクターの Javadoc の説明文は、例外の出る条件が `@throws` に明示してあれば「コンストラクタ」でよい。23 箇所を「コンストラクタ。」に変えた。`FixedRouteValidator.Result` のコンストラクター (不変クラス) は「リストは不変コピーを持つ」など例外以外の情報を含むので、元の説明文を残した。
  2. 開発ガイド「この実装が受け入れる制約」の「探索は必ずそれより 0.5 以上離れる」は、ADR-0006 の抜粋なので ADR の改訂 (D30) まで残す。開発ガイド側だけ先に訂正しない。
  3. 09・09a の節 (2026-12-29 の記録) の「application が VIA を `UNSUPPORTED_CONSTRAINT` とする契約は維持する」は、当時の文脈として注記なしで残す。
  4. (`EdgeRouter` の VIA の記述を「決定済み・未実装」に、`RouteRequest` は「将来の要件」のままにした点。指摘なし。実装のまま)
  5. (開発ガイドの見出し日付 (D21) を「訂正」とした点。指摘なし。実装のまま)
