# 11c　設計書・ADR・コード・試験の整合性を確認する

- 配置候補　`docs/plans/11c-design-consistency.md`
- 入力　この指示書、[文書・コメント規約](../design/engine/documentation-policy.md) の 1章「差異が見つかったときの必須手順」と 3章・4章、[エンジン設計の索引](../design/engine/README.md)、11b の設計書と結果書 (対応表を含む)、`docs/adr/`、本番コードと試験、[エンジン開発ガイド](../../engine/README.md)、[11a の結果書](11a-documentation-policy-review.md) の Javadoc の基準。
- 基準　11b 完了時点。着手時に HEAD と未コミット差分を記録する。基準への切り戻しは行わない。
- 役割　11c担当は差異を洗い出して一覧化し、文書を現行に合わせる修正だけを行う。不一致を仕様変更で隠さない。コードの修正や ADR の改訂が必要な項目は手を付けず、開発担当への引き継ぎとして記録する (ADR の追加・改訂は developer 担当のみ)。11d で削減してよい情報と保留箇所の区分を残す。

## 1. 到達点と変更範囲

現行契約について、設計書・ADR・Javadoc・開発ガイド・本番コード・試験のどこを読っても同じ結論になる状態に近づける。差異のうち文書の誤りと公開契約の欠落は 11c で直し、それ以外は明記して残す。

| 区分 | 対象 | 11cで行うこと |
|---|---|---|
| 修正 | 11b の設計書 | 本番コード・試験・採択済み ADR に合わせる |
| 修正 | engine/README.md | 現行と違う記述の訂正。削除・削減はしない (11e) |
| 修正 (追加・訂正のみ) | 公開型の Javadoc | 公開契約の欠落の補完、誤りの訂正、`<table>` の `<caption>`。実行内容は変えない |
| 新規 | docs/plans/11c-design-consistency-review.md | 差異一覧、修正内容、開発担当への引き継ぎ、11d 用の区分、検証 |

**対象外**　Java の実行内容の変更、試験の期待値の変更、pom.xml の変更、ADR の追加・改訂 (必要なら開発担当へ引き継ぐ)、コメントの削減 (11d)、開発ガイドの重複整理 (11e)、AGENTS.md と .opencode の変更。

## 2. 実施手順

### 手順1　作業前の状態を記録する

```sh
git rev-parse HEAD
git status --short
git diff --stat
java -version
mvn -version
mvn -f engine/pom.xml clean verify
```

- 試験件数・失敗・エラー・スキップを `engine/target/surefire-reports/` で記録する。ADR-0013 の記録では 379 件、失敗 0 (基準 `f2d6b1b`)。着手時に確認する。
- Javadoc を修正する可能性があるため、基準の試験結果を取っておく。`clean` を付けるのは削除したソースの古いレポートを消すため。

### 手順2　照合の対象を決める

優先順を付けて選ぶ。公開契約と失敗分類を先にする。

| 照合の単位 | 照合先 A | 照合先 B | 照合先 C |
|---|---|---|---|
| 配線結果の件数・順序・失敗の 2 階層 | `RoutingRequest`・`RoutingResult` の Javadoc と設計書 | ADR-0002 決定5、ADR-0012 決定3 | `RoutingResultTest`、`LibavoidEdgeRouterTest` |
| AUTO の応答の検査順と失敗分類 | `LibavoidEdgeRouter`、`RouteValidator`、設計書 | ADR-0004、ADR-0013 決定2 | `LibavoidEdgeRouterTest` |
| 出口規則・接続方向・禁止領域 | `RouteConstraints` の Javadoc と設計書 | ADR-0006 決定4・5、ADR-0007、ADR-0008 | `RouteConstraintsTest` |
| FIXED の検査順・重大度・警告条件 | `DiagnosticCode`、`FixedRouteValidator`、設計書 | ADR-0009、ADR-0010 | `FixedRouteValidatorTest` |
| 許容値と座標の扱い | `Endpoint.TOLERANCE`、`FixedRouteValidator.COLLINEARITY_TOLERANCE`、`LibavoidEdgeRouter.COORDINATE_OFFSET` | ADR-0004、ADR-0006、ADR-0010 | `CoordinatePrecisionTest`、`FixedRouteCollinearityEvaluationTest` |
| ID の契約 | `RoutingRequest` の構築時検査、設計書 | ADR-0011 | `RoutingRequestTest` |
| VIA の状態 | `RouteRequest` の Javadoc、設計書の「採択済み・未実装」 | ADR-0002 決定2・10、ADR-0012、ADR-0013 | 試作 (`src/test`) の所在 |
| 開発ガイドの記載 | 設計書 | 本番コード | — |
| Javadoc の形式 | `javadoc:javadoc` の出力 | — | — |

### 手順3　差異を一覧化する

結果書に次の表で書く。全文を複製しない。

| ID | 対象 | 根拠 A | 根拠 B | 差 | 影響 | 区分 |
|---|---|---|---|---|---|---|

区分は次のいずれかにする。

| 区分 | 処置 |
|---|---|
| 文書の誤り | 11c で設計書・開発ガイドを直す |
| 公開契約の欠落 | 11c で Javadoc に補う |
| コードの不具合の疑い | 直さない。開発担当へ引き継ぐ |
| ADR の改訂が必要 | 直さない。開発担当へ引き継ぐ |
| 未決定・保留 | 確定も削除もしない |

- 番号の大小だけで ADR を上書きしない。ADR-0013 は ADR-0012 の決定7・10・13 の一部を改訂する。適用範囲と後続改訂を確認する。
- 試験の存在だけで本番対応済みとしない。試作 (`ViaCandidateA` 等) の試験は `src/test` にあり、本番の契約ではない。
- 新しい仕様を推測しない。衝突箇所は保留し、独立した作業は続ける。

### 手順4　文書を現行に合わせる

- 文書の誤りは設計書と開発ガイドの該当箇所を直す。開発ガイドは削除せず訂正だけにする。
- 公開契約の欠落は Javadoc に補う。null、例外、入力の変更可否、結果順、単位、許容誤差、副作用のうち、該当するものを記す。共通規則は型に置き、個別メソッドには差分と参照を記す。
- Javadoc の HTML 表には `<caption>` を置く。`javadoc:javadoc` のエラーはここで解消する。
- Javadoc を変えたら `git diff -- engine/src` で、コメント以外の行に差分がないことを確認する。コメント整理と挙動変更は別の差分に分ける。

### 手順5　Javadoc を検査する

```sh
mvn -B -f engine/pom.xml org.apache.maven.plugins:maven-javadoc-plugin:3.12.0:javadoc
```

- プラグインは pom.xml に宣言されていないため、版を指定した完全修飾ゴールを使う (プレフィックス `javadoc:javadoc` は実行時に最新版を解決する。11a では 3.12.0 だった)。
- 11a 時点 (基準 `d950776`) の結果は 3 errors と 98 warnings。errors は `no caption for table` が `RoutingResult` で 1 件、`FixedRouteValidator` で 2 件。warnings は `no @return` 40、`no comment` 29、`no @param` 28、`no main description` 1。パッケージ私有の `LibavoidFailureClassifier` の `<table>` も `<caption>` がないが、既定の可視性では検査対象外。
- errors は 0 にする。
- warnings は、公開型の公開メソッドについて公開契約の欠落に該当するものだけを補う。record アクセサや自明な取得メソッドの `no @return` は、規約 3章の「名前や制御構造の読み上げ」に当たるため足さず、「意図的に残す」旨と件数を結果書に記す。警告を消すためだけの定型文を加えない。
- 検査を継続的に使えるようにするための pom.xml の変更 (プラグインの追加、`doclint` の設定) は差分案として結果書に示すだけにし、適用しない。
- `src/test` は `javadoc:test-javadoc` で別途確認できるが、必須ではない。

### 手順6　11d 用の区分を残す

11b の対応表にある各説明について、次の区分を結果書に記す。11d はこれに従って削減する。

| 区分 | 意味 |
|---|---|
| 残す | 公開契約、局所的な理由、TODO・既知の不具合・試験の期待値の由来 |
| 削減可 | 設計書の節に同じ意味がある (節名を示す) |
| 保留 | 移行先が未確認、または差異が未解決 |

### 手順7　検証する

```sh
mvn -f engine/pom.xml clean verify
git diff --check
git diff --stat -- engine/src engine/pom.xml docs/adr AGENTS.md .opencode
```

- Javadoc を変えた場合、`engine/src` の差分がコメント行のみであることを確認する。試験件数が基準と同じで、失敗・エラー・スキップが 0 であることを確認する。
- 設計書・開発ガイドの相対リンクを 11b の手順6 と同じスクリプトで確認する。
- `engine/pom.xml`、`docs/adr`、AGENTS.md、.opencode に差分がないことを確認する。既存の差分は失敗扱いにしない。

## 3. 結果書とレビュー依頼

結果書は次の構成を使う。コマンドの全出力、差異の全文、過去の検証表を貼らない。

```markdown
# 11c　整合性確認の結果

## 対象と変更
基準HEAD、変更ファイル、既存差分の有無。

## 差異一覧
手順3の表。区分ごとの件数。

## 修正内容
直した設計書・開発ガイドの箇所と理由。Javadoc に補った公開契約。意図的に残した警告と件数。

## 開発担当への引き継ぎ
コードの不具合の疑い、ADR の改訂が必要な項目。判断内容・根拠・影響。

## 11d 用の区分
残す / 削減可 (移行先) / 保留 の一覧。

## 検証
実行したコマンドと結果、試験件数の前後、javadoc の errors と warnings の前後、対象外差分の確認。

## 引き継ぎ
11d・11e で扱う項目、pom.xml の差分案、レビューで判断してほしい点。
```

レビュー依頼には、結果書と、設計書・開発ガイド・Javadoc の変更箇所を確認できる差分またはコミットを添える。

## 4. 11c 完了条件

- [ ] 差異一覧があり、対象・根拠・差・影響・区分が記録されている。
- [ ] 不一致を仕様変更 (コードや試験の変更) で隠していない。
- [ ] 文書の誤りと公開契約の欠落を修正し、コードの不具合と ADR の改訂は手を付けずに引き継いだ。
- [ ] `javadoc:javadoc` の errors が 0 になった。残した warnings の内訳を記録した。
- [ ] 11d で削減してよい情報と保留箇所が区別されている。
- [ ] Java の実行内容、試験の期待値、依存、ADR、エージェント設定を変えていない。試験件数が基準と同じで失敗がない。
