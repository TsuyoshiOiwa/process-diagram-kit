# 11d　コメント削減の結果

- 実施日　2026-12-31。指示書 `docs/plans/11d-comment-reduction.md`。
- 変更は Java 17 ファイル (本番 14、試験 3) のコメント行のみと、本結果書 (新設)。Java の実行内容、試験の期待値、pom.xml、設計書・開発ガイド・ADR、AGENTS.md、.opencode は変更していない。コミットはしていない。

## 対象と変更

| 項目 | 内容 |
|---|---|
| 基準 HEAD | `5de03e116e4eb166b6bf30597b94b930ee572f88` (11c のコミット)。切り戻しはしていない |
| 作業前の未コミット差分 | 追跡済みファイルの差分なし。未追跡は `.vscode/`、`docs/plans/07`〜`09c`、`11a`〜`11e`。そのまま |
| 対象パッケージ (本番) | `validation` (5 ファイル)、`routing` (3)、`routing.libavoid` (5)、`geometry` (1) の計 14 ファイル |
| 対象 (試験) | `FixedRouteValidatorTest`、`LibavoidEdgeRouterTest`、`LibavoidEdgeRouterIntegrationTest` の 3 ファイル (3 箇所だけ。下記) |
| 対象外とした試験 | 試作 9 ファイル (`ViaCandidateA`、`ViaEdge`、`ViaOrderChecker`、`SelfOverlapAnalyzer`、`ViaFeasibilitySpikeTest`、`ViaVerificationSpikeTest`、`ViaMixedSpikeTest`、`ViaOrderCheckerTest`、`SelfOverlapAnalyzerTest`) と、`CoordinatePrecisionTest`・`FixedRouteCollinearityEvaluationTest` の本文。手を付けていない (下記「引き継ぎ」) |
| 差分の規模 | 99 行追加 / 229 行削除。追加行は短く書き直した要約と、理由をコードの近くへ移した行 |

本番は指示書の候補の順 (`validation` → `routing` → `routing.libavoid` → `geometry`) で 1 パッケージずつ進め、パッケージごとに手順5 の確認 (下記「検証」) をした。

## 前後の測定

手順2 のスクリプトによる。目安であり合否ではない。

| 対象 | ファイル数 | 全行 (前 → 後) | Javadoc 行 (前 → 後) | 行コメントのみの行 (前 → 後) |
|---|---:|---:|---:|---:|
| `src/main` | 38 | 3,451 → 3,322 (−129) | 1,379 → 1,250 (−129) | 41 → 41 |
| `src/test` | 29 | 12,259 → 12,258 (−1) | 880 → 880 | 653 → 652 (−1) |

- 11a 完了時点の基準 (本番 3,197 行 / Javadoc 1,125) との差は 11c が補った `@throws`・`<caption>`・公開契約 (Javadoc +254)。今回はそのうち削っていない。
- 本番の行コメントは件数が変わらない。短くした 11 行 (`FixedRouteValidator.check()` 6、`LibavoidEdgeRouter.routeLocked()` 3、`FixedIntrusionChecker` 1、`ElkGraphMapper` 1)、削った 1 行 (`RouteConstraints.check()` の「自分の接続ノードの禁止領域だけ…」)、理由をコードの近くへ移して 1 行増やした (`ElkGraphMapper.toElk` の `OMIT_NODE_MICRO_LAYOUT`) がある。
- ファイル別の主な変化。`FixedRouteValidator` 438 → 414、`LibavoidEdgeRouter` 274 → 253、`RouteConstraints` 370 → 355、`ElkGraphMapper` 282 → 267、`LibavoidFailureClassifier` 128 → 112、`FixedEndChecker` 204 → 194。
- 変更していない本番 24 ファイル。geometry の `Point`・`Polyline`・`Rect`・`Segment`・`Side`、routing の `EdgeId`・`EdgeRouter`・`Endpoint`・`Identifiers`・`Margins`・`Node`・`NodeId`・`RouteFailureKind`・`RouteRequest`・`RouteResult`・`RoutingFailureKind`・`RoutingRequest`・`RoutingResult`・`RoutingShape`、libavoid の `ElkLayoutInvoker`、validation の `DiagnosticCode`・`EdgeEnd`・`FixedEdge`・`Severity`。公開契約と局所的な理由だけで、削るものがなかった。

## 分類の集計

削るか短くした単位 (段落・箇条書き 1 項・表・行コメント) を規約 3章の判断順で分けた。単位の切り方は判断によるので概数。

| 分類 | 件数 | 内訳 |
|---|---:|---|
| 保護 | 0 | `engine/src` にライセンスヘッダー、生成コードの管理表示、`@SuppressWarnings`、フォーマッタの制御コメント、`package-info.java` は存在しない (`grep` で確認) |
| 公開契約 | 0 | 削っていない。11c が補った `@throws` 23 型、`<caption>` 3 件、`withProcessTimeout` の丸め規則、`kind` で分岐する契約、返す種別の説明をそのまま残した |
| 局所的な理由 | 0 (3 件を移動) | 削っていない。理由をより近くへ移したのが 3 件 (下記「代表例」の R2、R6) |
| 移行済み | 約 55 | `fixed.md` へ 21、`constraints.md` / `contract.md` へ 14、`libavoid.md` へ 20 |
| 読み上げ・反復・古い作業順 | 約 19 | 読み上げ 8 (呼ぶ先の Javadoc と同じ説明を呼び出し側の行コメントで繰り返したものを含む)、反復 7 (同じファイル内・同じ型の別メソッドの Javadoc と同じ文)、古い作業順 4 (`PoC では`、`08a では…を加えた`、`05c 向けの記録:`、空の節見出し) |
| 追跡中 | 1 (依頼者の判断で削除) | `LibavoidEdgeRouter` の「実測 50〜90ms」。出所を確認できなかったので Javadoc から外した。依頼者の判断で保存先は確保しない (下記「引き継ぎ」1) |

- 参照番号だけへの置き換えはしていない。削った箇所には要約を 1〜3 行残し、設計書の節名を併記した (`FixedRouteValidator`、`FixedEndChecker`、`FixedIntrusionChecker`、`RouteConstraints`、`LibavoidEdgeRouter`、`ElkGraphMapper`、`LibavoidFailureClassifier`)。
- 削る前に移行先の節を読み返した。移行先がなくて残した説明はない (下記「引き継ぎ」4)。

## 代表例

| ID | 削ったコメントの要旨 | 保存先 | 残したもの |
|---|---|---|---|
| R1 (本番) | `FixedRouteValidator` クラス Javadoc「経路の成立条件」の 5 項 (角の接続点の判定手順、`Endpoint.matches` で補正しない、`firstEffective` の走査、`isOrthogonal` を合否に使わない) と「禁止領域への侵入」の節の計算手順 (`forbiddenAreas` を図ごとに 1 回)、`check()` の手順コメントの末尾 (「補正はしない」「重大度を保つ」など) | `validation/fixed.md`「処理」(辺 1 本の検査順 1〜5)、「守る条件」、「端の解決と角の接続点」、「エラーの種別と文言」 | 「判定と重大度」の表 (11c の `<caption>` つき。呼び出し側が受け取るコードの一覧) と「明示方向と…許容条件」の表、描画可否の規則 (警告だけの辺は描画する)。手順コメントは番号と名前だけ残した (診断の並びは `Result.diagnostics()` の契約) |
| R2 (本番) | `LibavoidEdgeRouter` クラス Javadoc「実測で決めた実装上の規則」6 項の細部 (グリッド 5×5・29 辺で 20 回中 6 種類の観測、原点のダミーノード 4 つ、ポート座標の書き換え、`100.1 + 1000 - 1000` の例、バッファの計算、固定経路を渡さない理由) | `routing/libavoid.md`「`routeLocked` の処理順」7〜9、「`LibavoidEdgeRouter` の公開面」、「探索用バッファ」、「守る条件」の表 (条件と守らないときの影響)。観測の表は開発ガイド「再現性」 | 6 つの規則の名前を 1 行に並べた要約と設計書への案内。局所の理由はコードの近くに残した: `route()` の `disposePool()` の前「再現性のため、要求ごとにプロセスを破棄する」、`COORDINATE_OFFSET` の「原点のダミーノード」、`routeLocked()` の「端点の補正で隠さない。非直交の応答は補正の前にグラフ全体の失敗にする。」(指示書の手順7で指定)、「server は全コネクタを必ず出力する」 |
| R3 (本番) | `LibavoidFailureClassifier` クラス Javadoc の分類 `<table>` (`<caption>` なし、8 行) | `routing/libavoid.md`「ELK の例外の分類」の表 (例外文言・種別・`reason` の形。元の表より列が多い) | 「期限切れを経過時間で判別する理由」(Watchdog の破棄、固定 500ms、実測 506 / 562 / 620ms、期限の直前 500ms の異常終了は `TIMEOUT` になり得る)。`timedOut` の判定を変えないための局所の理由 |
| R4 (本番) | `RouteConstraints` クラス Javadoc の規則 2〜4 の細部 (本体の内部は常に禁止、自己ループでは境界に達した走査だけ、直接接続では到達を要求しない、VIA など意味のある点を保つ、許容値で切り捨てない) と `ownAreaAllows` の数値例 ((100,110) → (102,110) → (100,110)) | `routing/constraints.md`「判定の規則」2〜5、「自己ループと直接接続 (`ownAreaAllows`)」、「守る条件」 | 規則 1〜4 の 1 行ずつの要約、「許容を置かず、禁止領域を縮小しない」。`check()` の「本体の内部は許容なしで常に禁止する (出口の向きが正しくても、本体の中から出た経路は通さない)」と `exitSegments()` の逆向きに読む説明 |
| R5 (本番) | `ElkGraphMapper` クラス Javadoc の変換規則 6 項 (`RoutingShape` → `ElkNode`、バッファ B と事前拡張、`ElkPort` の相対座標、`ElkEdge`、平行移動の理由、マイクロレイアウト) | `routing/libavoid.md`「ELK のグラフへの変換 (`ElkGraphMapper`)」、「探索用バッファ」 | `shapeBufferDistance` の Javadoc (06 A-12、B-08、A-08、B-06 の理由。11c の区分で残す)、「ポートは親ノードの相対座標で渡す」、「呼び出し側で `EndpointValidator` が検証済みであることを前提とする」 |
| R6 (本番、移動) | `RouteValidator` クラス Javadoc の「判定のうち…は `RouteConstraints` に置く」「FIXED の検査は…共有するが…使わず」(3 パッケージにまたがる説明)、「境界への接触は違反としない」 | `routing/libavoid.md`「責務と境界」、`routing/constraints.md`「責務と境界」「判定の規則」2、`validation/fixed.md`「責務と境界」 | 平行移動の丸め誤差の理由 (`100.1 + 1000 - 1000` は `100.09999999999991`。検証の前に合わせる。矩形を縮小しない) を `snapEndpoints` の Javadoc へ移した。libavoid が経路を見つけられないとき障害物を横切る直線を返すこと (v0.3.1 で確認) はクラス Javadoc に残した |
| R7 (試験) | `LibavoidEdgeRouterIntegrationTest` の行コメントの前置き「05c 向けの記録:」、`FixedRouteValidatorTest` クラス Javadoc の「08a では…を加えた」、`LibavoidEdgeRouterTest` の途中で切れた節見出し (2 行を 1 行に) | なし (計画番号の前置きだけで、内容は残した) | 記録する内容 (反復回数・入力規模・結果の種類数・実行環境、指紋は合否に使わない)、他の試験クラスへの案内、節の目的 (線分を経路ごとに 1 回作り、全障害物で使い回す結果が変わらないことを固定する) |

## 検証

リポジトリ直下で実行した。OpenJDK 21.0.2 (GraalVM CE)、Maven 3.9.9。

| 項目 | 前 | 後 |
|---|---|---|
| `mvn -B -f engine/pom.xml clean verify` | 379 件、失敗 0、エラー 0、スキップ 0 (24 クラス) | 379 件、失敗 0、エラー 0、スキップ 0。クラスごとの件数も同一 (`surefire-reports` の 24 クラスを照合) |
| 結合試験 (`@Tag("integration")` 4 クラス) | 63 件 (`LibavoidEdgeRouterIntegrationTest` 21、`ViaMixedSpikeTest` 19、`ViaFeasibilitySpikeTest` 15、`ViaVerificationSpikeTest` 8) を実行 | 同じ 63 件を実行 (実行ファイルあり) |
| `mvn -B -f engine/pom.xml org.apache.maven.plugins:maven-javadoc-plugin:3.12.0:javadoc` (`engine/target/reports/apidocs` を削除してから) | 終了コード 0。0 errors、54 warnings (`no @return` 35、`no comment` 6、`no @param` 13) | 終了コード 0。**0 errors、54 warnings** (内訳同じ)。警告の一覧を行番号を除いて比較し、前後で同一 |
| コメント以外の差分の確認 (1) | — | 手順5 の Python (コメントと空白を除いた文字列で HEAD と比較) を 17 ファイルすべてに実行。全件 `code unchanged`。対象ファイルにテキストブロックはない (`"""` を `grep`)。`javap` は併用していない |
| コメント以外の差分の確認 (2) | — | `git diff -U0 -- engine/src` の変更行を `/**`、`*`、`*/`、`//` 以外で絞ると該当なし |
| `git diff --check` | — | 出力なし |
| `git diff --stat -- engine/pom.xml docs/adr docs/design AGENTS.md .opencode` | — | 出力なし |
| `git status --short` | 未追跡は作業前と同じ | 未追跡は本結果書だけ増えた |

- 手順1 の `javadoc:javadoc` は errors 0 で、11a が挙げた `<caption>` 欠缺は 11c で解消済みだった。別コミットは不要だった。
- 削る際に気付いた表記の訂正 (削減ではないがコメントの差分に含まれる)。`ElkGraphMapper.SEARCH_GAP` の「少なくとも G だけ離れる」を設計書に合わせて「調整値であり、返却経路の最低離隔距離として保証しない」に (11c D24、11b 引き継ぎ 3)。`LibavoidFailureClassifier.classify` の `@param processTimeout` を「要求のプロセス期限 (`Duration`)。ELK へ渡すミリ秒値に丸めた後の値ではない」に (11c D25)。「達んで」→「達して」2 箇所 (`RouteConstraints.ExitScan`、`FixedIntrusionChecker.exitScan`)。
- 11c の「11d 用の区分」のうち、Javadoc の 5 項の扱い。「`LibavoidEdgeRouter` の規則 6 つ」は削減した (R2)。「実測 50〜90ms」は外した (引き継ぎ 1)。「`SEARCH_GAP`」は設計書に合わせた (D24)。「`classify` の `@param`」は直した (D25)。「`LibavoidFailureClassifier` の `<table>`」は `<caption>`を加える代わりに表ごと設計書へ移した (R3)。「`ElkGraphMapper` の試験 ID の参照」は残した (R5)。

## 引き継ぎ

1. **D23 (実測 50〜90ms) は削除した。** `git log -S` で追加コミット `1be1b14` (ELK Libavoid の初回実装) を特定したが、同コミット時点の開発ガイド (「反復時 (1 辺) 6〜10ms」) にも PoC 計画 (「費用 6〜10ms」) にも対応する記録がなく、出所は不明のまま。依頼者の判断で Javadoc から外し、保存先は確保しない。ADR-0003 決定1 と開発ガイド「性能」の値は変えていない。
2. **試作 9 ファイルは手を付けていない。** `ViaCandidateA` (Javadoc 286 行)、`ViaOrderChecker`、`SelfOverlapAnalyzer` と試験 5 件は、ADR-0012「移行費用」により計画 12 で本番へ移設または整理される。今は削ると移設時の差分が読みにくくなる。内容は設計 (ADR-0012・0013) の説明と試験の期待値の由来が主で、「読み上げの明らかな反復」は見つからなかった (`grep` で行コメントを一覧にして確認。全文は読んでいない)。`CoordinatePrecisionTest` のクラス Javadoc が `ViaVerificationSpikeTest` を参照しているので、12 で移設先を更新する。
3. **試験のコメントは 3 箇所だけ変えた。** 行コメント 653 行の大部分は座標・期待値の由来 (`06 A-01` などの試験 ID つき、「変更前は…だった」) で、規約 3章の 5 の「試験の期待値の由来は維持する」に当たる。`FixedRouteCollinearityEvaluationTest` の比較表と再現 (11b 対応表で「残す」) もそのまま。
4. **設計書に不足があって残した説明。** なし。削ろうとして移行先を確認し、足りていたのは次のとおり。`Node` の「Pool・Lane の内部は配線に使うため、コンテナ全体は登録しない」(`contract.md`「図形」)、`RoutingResult.Completed` の「欠落は経路探索失敗と確認できない限りグラフ全体の失敗」(`contract.md`「結果」)、`Endpoint` の規則 (`contract.md`「接続点」)。これらは公開契約として Javadoc に残した (11c の区分「公開型の Javadoc は残す」)。
5. **レビューで判断してほしい点。** 設計書との照合と 11d での扱いは下記「レビューでの判断」4 のとおり (更に削らず、11e 以降へ)。
   - `FixedRouteValidator` の Javadoc の表 2 つ (「判定と重大度」「明示方向と…許容条件」) は残した。11c が `<caption>` を補したこと、呼び出し側が最初に開く型であることによる。後者は `fixed.md`「明示方向の矛盾」と `outward()` と同じ内容。
   - `EdgeRouter` の「実装の規則」6 項は `contract.md`「配線の単位 (`EdgeRouter`)」とほぼ同じ文だが、実装者が守る契約として残した。インターフェースの Javadocを設計書への案内だけにするか。
   - `ElkGraphMapper.shapeBufferDistance` の Javadoc (9 行、06 の試験 ID つき) は 11c の区分どおり残した。設計書「探索用バッファ」に同じ理由があるので、更に削るか。
   - 本結果書の分類の集計は単位の切り方が判断による。レビューで単位の切り方を変える場合は内訳を直す。

## レビューでの判断 (依頼者、2026-12-31)

初回報告に対する 3 点の判断。Java の差分に変更はない。

1. D23 の「実測 50〜90ms」は出所が不明なので、記載を全て削除してよい。Javadoc からは既に外してあり、保存先も確保しない (「引き継ぎ」1)。
2. 試作 9 ファイルに手を付けないのは了承 (「引き継ぎ」2)。
3. 試験のコメントの扱い (3 箇所だけ変え、期待値の由来は維持) は了承 (「引き継ぎ」3)。
4. 「レビューで判断してほしい点」(「引き継ぎ」5) のうち、設計書と同じ内容の残存候補 3 件 (`FixedRouteValidator` の表 2 つ、`EdgeRouter` の「実装の規則」6 項、`shapeBufferDistance` の Javadoc) は、設計書に同じ意味があることを確認した上で (照合は下記)、**11d では更に削らない**。11d はこの状態で完了とする。候補は 11e 以降で判断する。

   | 候補 | 設計書の記載箇所 | 設計書にないもの | 更に削った場合の案 |
   |---|---|---|---|
   | `FixedRouteValidator` の表 1「判定と重大度」 | `fixed.md`「エラーの種別と文言」の表 (5 列で上位集合)。`DiagnosticCode` の各定数の Javadoc | なし | 削除、`DiagnosticCode` への案内 2 行 (−9 行) |
   | `FixedRouteValidator` の表 2「明示方向と…許容条件」 | `fixed.md`「明示方向の矛盾」に同一の表と規則の文。`outward()`、`FixedEndChecker.condition()` | なし | 削除、条件を 1 行に圧縮 (−4 行) |
   | `EdgeRouter` の「実装の規則」6 項 | `contract.md`「配線の単位 (`EdgeRouter`)」に 5 項がほぼ同一文、6 項目は「責務と境界」。VIA / FIXED の区分は `routing/overview.md`「1.4 対応状況」「3.1 配線方式の扱い」 | なし | 削除、案内 1 行 (−9 行)。VIA / FIXED の区分 (11c の公開契約) は残す |
   | `ElkGraphMapper.shapeBufferDistance` の Javadoc | `libavoid.md`「探索用バッファ」の冒頭・表・1 番目の箇条書き、「守る条件」 | 試験 ID (`06 A-12`、`B-08`、`A-08`、`B-06`) だけ。開発ガイド「ADR-0006 の実装と実測」と `docs/plans/06-obstacle-review.md` にある | 9 行 → 3 行、試験 ID は括弧 1 つに残す (−6 行) |

5. 11d はこの状態で完了とし、コミットする。
