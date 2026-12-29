# ADR-0010　FIXED の角の接続点では明示方向を優先し、重大度を DiagnosticCode に一元化し、辺ごとの結果を Result の集計元にする

- 決定日　2026-12-29
- 状態　採択。ADR-0009 決定3 (明示方向の矛盾は ERROR) と決定10 (入力は両端の接続情報を添える) の実装を改訂し、決定11 (検査の順序) と決定12 (validation の依存方向) は維持する。ADR-0009 決定4 (侵入は WARNING で描画を続ける)、決定5〜9 (出口の許容、同一直線、抜けた、自己ループ、警告のまとめ方) の設計判断は変えない。同一直線判定の許容値 (決定6) は比較評価だけを行い、変更しない。ELK Libavoid の本採用の可否はここでは判断しない (ADR-0003 のまま)。
- 対象　ADR-0009 決定3・10 と「変更対象と差分」の arch §2.11 の Diagnostic、`validation` の `FixedEnd`、`Diagnostic`、`DiagnosticCode`、`FixedRouteValidator` (`Result` を含む)。新設は `validation.FixedRouteValidator.EdgeValidation` とパッケージ私有の `FixedEndChecker`、`FixedIntrusionChecker`
- 計画　`docs/plans/08a-fixed-route-refinement.md`。実測は `engine/README.md` §6「固定経路の検査の改善 (08a)」

## 変更対象と差分

対象は ADR-0009 決定3・10、 arch §2.11 の Diagnostic、ADR-0009 移行費用の公開型。本文書は差分のみを記し、原文は書き換えない。

| 対象 | 変更前 | 変更後 |
|---|---|---|
| ADR-0009 決定10「`explicitDirection` があるときは layout の解決結果 (`Endpoint.side()`) と一致させる」 | `FixedEnd` のコンストラクターが不一致を `IllegalArgumentException` で拒否 | 拒否しない。生成時には本体矩形が分からず、正当な角の指定と辺上にない指定を区別できないため。検査時にノードを解決してから判定する (決定1) |
| ADR-0009 決定3「角のポートでも明示された side を優先する」 | 明示 side の優先は `FixedEnd` の等値制約で保証。余白からの退出の走査は `Endpoint.side()` (解決済み) を使う | 明示方向の検査と余白からの退出の走査で同じ方向 (`FixedEnd.effectiveSide()`) を使う (決定2)。解決済みの辺と明示方向の両方が本体の辺上にあることを要求し、明示方向で元の配置の不整合を隠さない (決定1) |
| ADR-0009 決定10「`Result(drawable, diagnostics)` を受け取る。`drawable` は入力と同じ `FixedEdge` のインスタンス」 | record `(diagramId, drawable, diagnostics)`。`rejected()` は診断を走査してリストの `contains` を繰り返す | 不変クラス `(diagramId, edgeValidations)`。入力順の辺ごとの結果 `EdgeValidation(edge, diagnostics)` を集計元にし、`drawable()`、`rejected()`、`hasErrors()`、`diagnostics()`、`diagnosticsFor` はそこから導く (決定3)。辺 ID による診断の検索は索引 |
| ADR-0009 決定4「独立した ERROR と WARNING が同時に成立すれば両方返す」の重大度の決め方 | 検査処理が `new Diagnostic(code, severity, ...)` で重大度を個別に指定 | `DiagnosticCode` が重大度を持ち (`severity()`)、`Diagnostic.of` がそれを取る。7 引数のコンストラクターはコードと矛盾する重大度を拒否する (決定4) |
| ADR-0009 決定4 の表示文「指定経路を維持します。」 | 経路を維持する (描画されるとも読める) | 「指定経路は変更しません。」。経路を変更しないことと描画対象への採否を分ける (決定4) |
| ADR-0009 決定3 の終点側の文言「経路は終点へ (dx, dy) へ進み」 | 表示する変位 (終点から直前の点へ) と説明の向きが逆 | 「経路は終点から直前の点へ (dx, dy) へ進み」 |
| ADR-0009 決定12「validation は `routing.libavoid` に依存しない」の実装 | 検査全体が `FixedRouteValidator.check` の 1 メソッド | `FixedRouteValidator` は要求単位の準備・辺ごとの呼び出し・結果の集計だけ。端と明示方向の検査は `FixedEndChecker`、余白からの退出と侵入は `FixedIntrusionChecker` (パッケージ私有)。依存方向は変わらない |
| ADR-0009 移行費用の試験件数 | 247 (単体 226 / 結合 21) | 271 (単体 250 / 結合 21) |

## 決定

1. **角の接続点では、解決済みの辺は必須で、明示方向が異なるときは明示方向の辺も必須とする。** `FixedEnd` は方向の不一致だけで生成を拒否しない。検査時に Node を解決し、`Endpoint.isOnEdge(body)` を解決済みの辺で、明示方向が解決済みの辺と違えば同じノード ID・同じ位置で明示方向を持つ `Endpoint` でも行う (元の `Endpoint` は書き換えない)。両方に属すれば明示方向を優先する。必要な辺のどれかに属さなければ、その端に `FIXED_END_OFF_EDGE` を 1 件返し、対象の端・ノード ID・座標・解決済みの辺・明示方向と不成立の辺を文言に含める。同じ原因から方向の不一致 (`FIXED_DIRECTION_MISMATCH`) を重ねて報告しない。明示方向で元の配置の不整合を隠さない (解決済みの辺が不正なら、明示方向の辺が成立しても ERROR)。未指定なら解決済みの辺をそのまま使う。解決できない端 (未知 ID、接続できない要素) には辺上の判定をしない。
2. **明示方向の検査と余白からの退出の走査で同じ方向を使う。** `FixedEnd.effectiveSide()` は明示があれば明示、なければ解決済みの辺。`FIXED_DIRECTION_MISMATCH` の判定と、接続ノードの禁止領域の出口規則の走査 (`FixedIntrusionChecker.exitScan`) はこの値で行う。解決済みの辺で走査すると、角から明示方向へ出る正常な経路に誤警告が出る (A02)。指定辺が不成立の端でも、退出の走査は `effectiveSide()` で行う。OFF_EDGE (配置の不整合) と侵入の警告 (その方向で抜けているか) は別の事実として返す。この選択により A04 (右上角を WEST で明示して東へ進む) は OFF_EDGE と WARNING [A] の 2 件になる。計画の表は OFF_EDGE の ERROR だけを記し、付随する WARNING の有無を指定していなかった。
3. **辺ごとの結果を Result の集計元にする。** `EdgeValidation(FixedEdge edge, List<Diagnostic> diagnostics)` は入力の `FixedEdge` と同じインスタンスと、その辺の診断 (辺 ID は一致、不変) を持つ。`Result(diagramId, edgeValidations)` は全入力辺に対し入力順にちょうど 1 件 (診断のない辺も含む) を持ち、エッジ ID の一意性と各診断の図 ID の一致を構築時に検証する。描画可否は各辺の診断から `drawable()` (`noneMatch(isError)`) で判定し、独立したフラグとして持たない。`rejected()`、`hasErrors()`、`drawable()` は各辺を 1 回だけ判定し、リストの `contains` を繰り返さない。構築は辺数 E、診断数 D に対して O(E + D)。`diagnosticsFor(EdgeId)` は構築時に作った索引で引き、結果にない ID は空を返す。既存の `diagramId()`、`drawable()`、`diagnostics()`、`rejected()`、`hasErrors()`、`diagnosticsFor` の意味と順序は変えない。`Result` は record から不変クラスに変えた (索引を成分として公開せず、検索を線形走査にしないため)。
4. **重大度は `DiagnosticCode` が持つ。** 現行 7 コードのうち `FIXED_FORBIDDEN_AREA_INTRUSION` だけ WARNING、残る 6 つは ERROR。コード名は変えない。検査処理は `Diagnostic.of(code, ...)` で生成し、重大度引数付きの 7 引数コンストラクターはコードと矛盾する値を拒否する。呼び出し側が任意に上書きできる経路を残さない。`severity()`、`isError()`、`display()` と `EdgeValidation.drawable()` は同じ判定に従う。ERROR 併発時も侵入警告は WARNING のまま保持する。侵入の文言は「指定経路は変更しません。」とし、経路を変更しないことだけを述べる。当該辺が必ず描画されると誤解させないためで、描画対象への採否は `drawable()` / `rejected()` が別に返す。終点側の方向の不一致の文言は「終点から直前の点へ」とし、表示する変位と向きを揃える。
5. **検査処理を役割で分ける。** `FixedRouteValidator` は要求単位の準備 (禁止領域と `nodesById` を図ごとに 1 回)、辺ごとの呼び出し、結果の集計を担う。`FixedEndChecker` (パッケージ私有) は接続先の解決、指定辺上の判定、始点・終点の一致、明示方向の矛盾。`FixedIntrusionChecker` (同) は余白からの退出の走査と禁止領域への侵入。禁止領域は図ごとに一度 (`RouteConstraints.forbiddenAreas`)、線分は経路ごとに一度だけ生成する。`firstEffective`、`outward`、`sameDirection` と `COLLINEARITY_TOLERANCE` は `FixedRouteValidator` に残し、両方が使う。分割の前後で診断順・重大度・点列は同じ (08 の全試験がそのまま成功)。validation から `routing.libavoid` への依存はない。
6. **同一直線判定の許容値は変えない。** 現行の外積による相対許容 1e-9 (ADR-0009 決定6) を基準にし、座標差の誤差伝播 (ULP) に基づく方式を比較対象として同じ入力で評価した。機械的な置き換えはしない。方向の外向き成分、端点一致、矩形内部への侵入に、同一直線判定の許容値を流用しない。採否は別途判断する (未決定・検証事項)。

## 理由と根拠

- **確認した事実 (2026-12-29、OpenJDK 21.0.2 / GraalVM Community 21.0.2、Linux x86_64 WSL2)。** 計画 §3 の基準図 (A の本体 [0, 80, 100, 60]、B は [400, 80, 100, 60]、余白 4、終点 Q = (400, 110) は B の WEST 明示) を `FixedRouteValidator.validate` で検査した (`FixedRouteValidatorTest`)。期待値は計画の表から固定し、本番判定から生成していない。実行は `1a47504` の上での本次の実装 (`b041080`)。

  | ID | 解決済み / 明示 (始点) | 経路 | 結果 |
  |---|---|---|---|
  | A01 | NORTH / EAST、角 (100, 80) | (100,80) → (120,80) → Q | 診断なし。退出にも EAST を使用 |
  | A02 | EAST / NORTH、角 | (100,80) → (100,60) → (300,60) → Q | 診断なし。退出にも NORTH を使用。解決済みの EAST で走査すると (100,80) → (100,60) が外向きでなく A の誤警告になる |
  | A03 | EAST / NORTH、(100, 110) | (100,110) → (100,60) → (300,60) → Q | ERROR OFF_EDGE SOURCE [A]。明示方向 NORTH の辺が不成立。方向の不一致なし (dy < 0 は NORTH に整合) |
  | A04 | EAST / WEST、角 | (100,80) → (120,80) → Q | ERROR OFF_EDGE SOURCE [A] (明示方向 WEST が不成立) と WARNING 侵入 [A] (WEST で走査すると帯を東へ横切る)。方向の不一致 (dx = 20 は WEST でない) は重ねない |
  | A05 | NORTH / EAST、角 | (100,80) → (100,60) → (300,60) → Q | ERROR 方向 SOURCE (dx = 0) と WARNING 侵入 [A] |
  | A06 | EAST / 明示なし、(100, 110) | (100,110) → (100,60) → (300,60) → Q | WARNING 侵入 [A] のみ。描画対象に残る |
  | A07 | NORTH / EAST、(100, 110) | (100,110) → Q | ERROR OFF_EDGE SOURCE [A]。解決済みの辺 NORTH が不成立で、明示 EAST が成立しても隠さない |

- **逆方向・四隅・片端だけの明示。** A01〜A07 は経路を逆順にして両端の接続情報を入れ替えると、同じ判定が TARGET の端で返る。A の四隅 (100,80)、(0,80)、(100,140)、(0,140) のそれぞれで隣接する 2 辺を解決済み / 明示に入れ替えると、明示方向へ 20px 出て戻る自己ループは診断なし、解決済みの辺に沿って出て戻る自己ループは両端で方向 ERROR と A の警告。北東の角で接続元だけ EAST を明示し接続先を未指定にすると、接続先は解決済みの NORTH で走査し EAST から戻る区間が警告になる (方向 ERROR なし)。両端を明示すれば診断なし。
- **他の辺を巻き込まない。** A03、A05、A07 (ERROR) を正常辺と A06 (警告のみ) の間に置くと、全辺が検査され診断は辺の入力順で並ぶ。`edgeValidations()` は 6 件、`drawable()` は正常 2 件と A06、`rejected()` は A03・A05・A07。
- **08 の回帰。** F01〜F12 と追加ケース (`FixedEnd.explicit(endpoint, endpoint.side())` で明示 = 解決済み) は結果が変わらない。旧試験「方向不一致なら生成時に例外」は「拒否せず `effectiveSide()` が明示を優先」に置き換え、null の拒否は残した。
- **重大度。** 7 コードの `severity()` が侵入だけ WARNING、`of` が全コードで `code.severity()` を返し、7 引数で逆の重大度を渡すと `IllegalArgumentException`、`severity()` / `isError()` / `display()` / `drawable()` が全コードで一致することを確認した (`DiagnosticTest` 5 件)。
- **集計。** 正常・警告のみ・複数 ERROR・ERROR と WARNING 併発の混在 5 辺で `edgeValidations()` が入力順に 5 件、`diagnostics()` が辺ごとの連結と等しい、`diagnosticsFor` が診断のない辺と未知の辺で空。2000 辺 (正常と UNRESOLVED を交互) で `rejected()` と `drawable()` が入力順で一意 (`FixedRouteResultTest` 7 件)。時間は合否にしていない。
- **生成時に拒否できなかった理由。** `FixedEnd` の生成時には本体矩形が分からない。等値制約は角の正当な指定 (A01、A02) を拒否し、等値制約を外すだけでは辺上にない指定 (A03、A07) を見逃す。本体矩形が分かる検査時に解決する必要があった。
- **退出の走査に明示方向を使う理由。** A02 で解決済みの EAST で走査すると、角から真上へ出る正常な経路が「EAST の外向きでない」として許容されず、帯の中の区間が誤警告になる。明示方向の検査 (NORTH で dy < 0 は整合) と退出の走査 (EAST) で方向が食い違うのが原因で、両方で `effectiveSide()` を使うことで解消した (計画の太字の指示)。
- **OFF_EDGE の端の退出の走査に `effectiveSide()` を使った理由。** 明示した方向で走査すれば、「配置が指定辺にない」(OFF_EDGE) と「その方向で抜けているか」(警告の有無) が直交する事実として返る。解決済みの辺で走査すると、利用者が指定していない方向の基準で警告を出す (A03 は EAST 基準で警告、A07 は NORTH 基準で警告) か、逆に隠す (A04) ことになる。A04 で警告が 1 件増えるのはこの規則の帰結で、利用者が WEST を指定して東へ進んでいるという事実の表示である。
- **`Result` を不変クラスにした理由。** 辺 ID による診断の検索を索引で行う要件 (計画 §5) を満たすには索引を持つ必要がある。record の成分はすべて公開されるので、索引を成分にすると公開 API が増える。索引を線形走査にすると E 辺の検索が O(E) になる。不変クラスにして索引を私有にした。`equals` / `hashCode` / `toString` は図 ID と `edgeValidations` に基づいて定義した。
- **文言を「維持」から「変更しません」に変えた理由。** 「指定経路を維持します」は「描画される」とも読める。F04 のように同じ辺に ERROR がある場合は描画対象から除かれるので、文言は「経路を変更しない」ことだけを述べ、採否は `drawable()` が返すように分けた (計画 §4)。
- **同一直線判定の比較 (評価のみ)。** 比較版は試験コードだけに置いた (`FixedRouteCollinearityEvaluationTest` 7 件)。表は `engine/README.md` §6。要約は次のとおり。
  - (100,110) → (102,110) → (106,110.000000002) → Q は現行が診断なし、比較版は折れ (WARNING [A] になる)。ずれ 2e-9 px は角度 5e-10 rad (現行の許容内) だが、座標 110 の丸め誤差 (ulp 1.4e-14) の 10^5 倍。現行は角度で、比較版は「あり得る丸め誤差」で判定するためで、平行移動 (+1000) と拡大 (×10) でも同じ傾向。
  - 08 の F02 (外積 0)、F03 (外積 12)、小数の同一直線 (外積 3.6e-15)、逆行 (内積 < 0)、短い区間 (1e-7 px で傾き差 1e-3 rad) は両者同じ判定。
  - 座標 1e7 で数学的に傾き 1 の直線は、現行が折れ (誤警告)、比較版が同一直線。ulp(1e7) = 1.9e-9 で変位 0.3 に相対 6e-9 > 1e-9 のため。図の座標 (10^3〜10^4 px) では起こらない (変位 1 px に対して座標 4.5e6 px 以上)。
  - 境界の 1 ULP 手前 / 境界上の折り返しは座標の比較だけで分かれ、同一直線判定は関与しない。外向き成分 (符号のみ)、端点一致 (1e-6 px)、矩形内部 (許容なし) に同一直線の許容値は使っていない。

## 影響する優先順位

ADR-0009 から変わらない。実装により確定したものだけ記す。

| 項目 | 影響 |
|---|---|
| 1 技術的実現性・開発コスト | 変更は `validation` の 5 型と新設のパッケージ私有 2 クラスに閉じる。`routing`、ELK への変換、geometry は変えていない。`FixedEnd` の等値制約がなくなったので、角の指定で `Endpoint` を作り直す必要がなくなり、application から `FixedEnd` を作る処理 (未実装) は layout の解決結果と明示をそのまま渡せる |
| 3 レイアウトの制御性 | 角の接続点で利用者が明示した方向が優先され、正常な角からの退出に誤警告がない。辺上にない指定は解決済みの辺と明示方向のどちらが不成立かを文言で返し、明示方向で配置の不整合が隠れない。同じ原因の方向不一致は重ならない |
| 4 長期的な保守性 | 重大度が `DiagnosticCode` の 1 箇所で決まり、検査処理が上書きできない。描画可否が診断から導かれ、辺ごとの結果と集計が食い違わない。検査が役割ごと (準備・集計、端と方向、退出と侵入) に分かれた |
| 5 処理性能 | 結果の集計が O(E + D) になり、`rejected()` のリストの `contains` (O(D × R)) がなくなった。辺 ID による診断の検索が索引になった。測定はしていない (形状交差判定の計算量は別) |
| 6 AIエージェントとの親和性 | OFF_EDGE の文言が解決済みの辺・明示方向・不成立の辺を持ち、修正箇所 (接続点の位置か明示方向か) を特定できる。辺ごとの結果で元の点列・診断・描画可否を一緒に参照できる。文言は「経路を変更しない」と「採否」に分かれ、ERROR 併発時に描画されると誤解しない |
| 10 後方互換性・再現性 | AUTO の結果は変わらない (既存の単体試験と結合試験 21 件がそのまま成功)。FIXED の検査は純粋な関数で、入力が同じなら結果と診断の順序は同じ。08 の F01〜F12 は結果が変わらない。公開 API の変更は `FixedEnd` の拒否の除去、`Result` の生成 API、`Diagnostic` の重大度の検証、侵入と終点の方向の文言 (利用コードなし) |

## 移行費用

- コミット (develop)。基準は 08 完了の `1a47504`。08a-1〜4 `b041080` (実装と試験)、08a-5 (`engine/README.md` と本文書)。4 段階は同じファイル (`FixedRouteValidator`、`FixedRouteValidatorTest`) にまたがり、中間状態を個別に検証していないので、実装と試験を 1 コミットにまとめた (リポジトリの慣例「08-2〜4」に同じ)。
- 変更した公開型。`FixedEnd` は等値制約を除き、`effectiveSide()` を追加。`DiagnosticCode` は `severity()` を追加。`Diagnostic` は 7 引数コンストラクターで重大度の一致を検証し、`of` を追加。`FixedRouteValidator.Result` は record から不変クラスになり、コンストラクターが `(diagramId, edgeValidations)` に、`edgeValidations()` が加わった (他のアクセサーは同じ署名)。`FixedRouteValidator.EdgeValidation` を新設。利用コードはない (ADR-0009 と同じ)。
- パッケージ私有の変更。`FixedEndChecker`、`FixedIntrusionChecker` を新設し、`FixedRouteValidator` から接続先の解決・辺上・一致・方向 (`resolveAndLocate`、`checkMatch`、`checkDirection`) と退出・侵入 (`crossedIds`、`exitScan`、`ownAreaAllows`) を移した。`firstEffective`、`outward`、`sameDirection`、`COLLINEARITY_TOLERANCE` は `FixedRouteValidator` に残した。
- 試験。247 件 → 271 件 (単体 250 / 結合 21)。`FixedRouteValidatorTest` 37 → 42 (A01〜A07、逆方向、四隅、片端だけの明示、入力不整合の混在。旧「方向不一致なら生成時に例外」を置き換え、`Result` の生成 API の試験を移行)、`FixedRouteResultTest` 7、`FixedRouteCollinearityEvaluationTest` 7、`DiagnosticTest` 5 を新設。既存の試験は削除・無効化していない。表示文言の試験 (「維持します」→「変更しません」) は契約変更に合わせて更新した。
- `engine/README.md` §2・§3・§6 を更新した。既存の ADR の原文、D2 図、作図用スキル、Makefile、`pom.xml` は変更していない。

## 未決定・検証事項

- 同一直線判定の許容値の採否 (決定6)。現行の相対許容 1e-9 のまま。候補は「誤差伝播への置き換え」「座標の大きさで許容を切り替える」「現行のまま」。実図でツール生成の座標に 1e-9 rad 以下のずれが出るか、2e-9 px 程度のずれを折れとして検出したいかを測ってから判断する。
- OFF_EDGE の端の退出の走査に `effectiveSide()` (明示優先) を使う規則 (決定2) は、計画の表が付随する WARNING の有無を指定していなかった中での選択である。A04 で WARNING が 1 件増える。別の規則 (解決済みの辺で走査、許容なし) だと A03・A07 に警告が増える。実図での見え方を確認してから見直す候補。
- 表示層 (cli) と Scene は未実装。`Diagnostic.display()` の文面と `EdgeValidation` の受け渡しを試験の呼び出し側で確認しただけで、実画面への表示は未接続。JSON への整形は cli で行う。
- 図全体の出力可否の方針 (ERROR がある辺を除いて図を出力するか、図ごと止めるか)。`Result.hasErrors()` は事実を返すだけ。
- 余白の重なりの配置時診断 (ADR-0006 決定8 の表を期待値にする)。diagram の RoutingSpec から `FixedEnd` を作る処理は application が未実装。layout が角の接続点の `Endpoint.side()` をどう解決するか (A07 のように解決済みの辺が明示と食い違う状況を出すか) は layout の実装時に確認する。
- ADR-0009 の未決定・検証事項を引き継ぐ (実プロセスが自己ループに返す経路、macOS / Windows、ELK の本採用の可否など)。
