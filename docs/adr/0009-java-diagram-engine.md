# ADR-0009　固定経路 (FIXED) の検査を斜線を許容する判定で validation に置き、禁止領域への侵入は警告として描画を続ける

- 決定日　2026-12-29
- 状態　採択。ADR-0002 決定9 (FIXED・向き明示ありの検査) を実装し、ADR-0006 決定5 と ADR-0007「phase 4 の FIXED の検査は同じ判定を使う」を改訂する。ADR-0006 決定4 の出口規則と ADR-0008 決定2 の自己ループの規則は、FIXED では斜線を許容する形で引き継ぐ。ELK Libavoid の本採用の可否はここでは判断しない (ADR-0003 のまま)。
- 対象　`routing` の `FixedRoute`、`Endpoint`、`RouteConstraints` の説明、`routing.libavoid` の `EndpointValidator`、`RouteValidator` の端点の比較、新設の `validation` (`Diagnostic`、`DiagnosticCode`、`Severity`、`EdgeEnd`、`FixedEnd`、`FixedEdge`、`FixedRouteValidator`)
- 計画　`docs/plans/08-fixed-route-validation-v2.md`。試験結果は `engine/README.md` §6「固定経路の検査 (08)」

## 変更対象と差分

対象は ADR-0002 決定9、ADR-0006 決定5、ADR-0007「実装で確定したこと」の 2、ADR-0008 の未決定・検証事項、`0001-java-diagram-engine-arch.md` §2.11 の Diagnostic、`routing.FixedRoute` と `routing.libavoid.EndpointValidator`。本文書は差分のみを記し、原文は書き換えない。

| 対象 | 変更前 | 変更後 |
|---|---|---|
| ADR-0002 決定9「FIXED・向き明示あり → 固定経路との整合性を validation が検査。矛盾は診断エラー」 | 記載のみ | 実装した。明示方向との整合は、端点から経路の内側の次の異なる点までの変位に指定辺の外向きの成分があることで判定する (EAST は dx > 0)。斜線は許容し、辺に沿う移動と内向きは ERROR にする |
| ADR-0006 決定5「phase 4 の FIXED の検査は同じ判定を診断として報告する」 | `RouteConstraints.check` と同じ判定 | 共有するのは禁止領域の計算 (`RouteConstraints.forbiddenAreas`)、線分と矩形の内部交差 (`Intersections.crossesInterior`)、辺上の判定 (`Endpoint.isOnEdge`)、接続点との一致 (`Endpoint.matches`)。向きと出口の走査は `validation.FixedRouteValidator` に置く。`check` は区間の向きを成分の大きい方の軸で決めるので、斜線 (例: (100,110) → (101,100) → (110,10)) を帯の中での折れと誤検出する。AUTO の違反を一括で WARNING に変換しない |
| ADR-0007 実装で確定したこと 2「phase 4 の FIXED の検査は同じ型を診断に変換するだけ」 | `Violations` を診断に変換 | 変換しない。validation が `Diagnostic` を直接組み立て、重大度も validation が決める。`Violations` は AUTO のまま |
| ADR-0008 未決定「FIXED の検査が `noEffectiveSegment` をどの診断に対応させるか」 | 未決定 | `FIXED_ROUTE_NO_SEGMENT` (ERROR)。向きも侵入も作らない |
| arch §2.11 の Diagnostic (JSON の例) | `code`、`severity`、`diagramId`、`edgeId`、`targetId`、`message` | `validation.Diagnostic(code, severity, diagramId, edgeId, end, subjectIds, message)`。対象の端 (`EdgeEnd`) と対象の要素 ID の一覧を構造化して持つ。`display()` が「WARNING　図 D1 の辺 F1 が禁止領域 L1、N3 を通過しています。指定経路を維持します。」を返す。JSON への整形は cli (未実装) |
| `routing.FixedRoute` の説明「経路そのものの検査は配線の後で行う」 | 配線後 | 配線の前。`FixedRoute` は辺 ID と点列だけなので、検査には両端の接続情報を添えた `validation.FixedEdge` を渡す。`FixedRoute` は回避対象の型のままで、FIXED は AUTO の `edges` に加えない |
| `routing.libavoid.EndpointValidator` の辺上の判定 | パッケージ私有 | `Endpoint.isOnEdge(Rect)` と `Endpoint.matches(Point)` (許容 `Endpoint.TOLERANCE` = 1e-6) に移し、AUTO と FIXED で共有する。`EndpointValidator` と `RouteValidator` はこれを呼ぶ。ELK 応答用の端点補正 (`snapEndpoints`) は AUTO のままで、FIXED には適用しない |
| ADR-0008 移行費用の試験件数 | 205 (単体 184 / 結合 21) | 247 (単体 226 / 結合 21) |

## 決定

1. **FIXED で直交性を要求しない。** `Polyline.isOrthogonal()` を合否判定に使わない。斜線、直角以外の折れ、中間の重複点は検査対象外で、点列をそのまま保持する。AUTO の主軸による方向判定も斜線には使わない。
2. **経路の成立条件は ERROR。** 次を辺単位の ERROR とし、対象の端を構造化して返す。接続先が図形の一覧にない (`FIXED_END_UNRESOLVED`)、接続点を持てない要素を指す (`FIXED_END_NOT_CONNECTABLE`)、接続点が本体の指定辺上にない (`FIXED_END_OFF_EDGE`)、固定経路の始点・終点が確定した接続点に一致しない (`FIXED_ROUTE_ENDPOINT_MISMATCH`)、全区間の長さが 0 (`FIXED_ROUTE_NO_SEGMENT`)。一致と辺上の判定の許容は 1e-6 px で AUTO と同じ。座標を置き換えない。
3. **明示方向の矛盾は ERROR。** 各端点から経路の内側に向かって次の異なる点までの変位を使う (右が正の X、下が正の Y)。終点側は「終点の一つ前の有効な点 − 終点」。EAST は dx > 0、WEST は dx < 0、NORTH は dy < 0、SOUTH は dy > 0。指定辺の外側へ進む成分があれば傾きの大きさを問わない。辺に沿う移動 (成分 0) と内向きの移動は矛盾する (`FIXED_DIRECTION_MISMATCH`。指定方向と実際の変位を報告)。角のポートでも明示された side を優先する。方向が未指定の端には報告せず、layout が解決した接続位置と辺の整合性、禁止領域への侵入は検査する。
4. **禁止領域への侵入は WARNING で、描画を続ける。** ノード本体・ラベル・見出し・各余白の内部を通れば `FIXED_FORBIDDEN_AREA_INTRUSION` (WARNING)。侵入した図形 ID を報告し、元の経路を描画対象に残す。警告だけの辺は描画可能とし、診断リストが空かどうかで描画可否を決めない。ERROR がある辺だけを正常な描画対象から除き、その辺の他の検査と他の辺の検査は続ける。独立した ERROR と WARNING が同時に成立すれば両方返す。いずれの場合も経路を補正・削除・再配線しない。図全体の出力可否はここでは決めない。
5. **出口の許容は斜線にも当てはめる。** 自分の接続ノードの禁止領域では、最初の有効区間が指定辺の外向きの成分を持てば、最初の区間と同一直線上の同方向へ進む連続した区間を、区間の先端が禁止領域の内部でなくなるまで許容する。本体の内部は許容なしで常に検出する。退出前の折れ、退出後の再侵入は WARNING。長さ 0 の区間と同一直線上の同方向の中間点は折れとみなさない。
6. **同一直線上の同方向の判定は外積と内積で行う。** 2 つの変位 a、b について、外積の大きさが 1e-9 × |a| × |b| 以下 (sin θ で約 1e-9 rad) かつ内積が正なら同方向。同じ方角の範囲内でも傾きが変われば折れ、同一直線上でも逆行すれば折り返し。倍精度の丸め誤差 (座標 100 程度で 1e-14 程度) は許容し、目視できる折れは区別する。許容は相対値で、微小な正の長さの区間を長さ 0 とは扱わない (長さ 0 は両端の座標の完全一致だけ)。
7. **「抜けた」は先端が禁止領域の内部になければ成立する。** 境界上か外なら抜けたとみなす。斜めに別の辺から抜ける経路も退出として扱う。AUTO の `RouteConstraints.reachesBoundary` は外向きの軸の境界だけで判定するが、直交経路では同じ結果になる (外向きに進む直交区間は指定辺の境界からしか出られない)。AUTO の判定は変えていない。
8. **自己ループと余白の重なる直接接続の区別を維持する。** 接続元と接続先が同じノードなら、抜けたとみなせた走査の直進区間だけを許容する (ADR-0008 決定2)。異なるノードの直接接続には到達を要求しない (ADR-0006 決定8)。
9. **侵入の警告は 1 辺 1 件にまとめる。** 同じ辺・同じ図形への複数回の侵入、本体と余白への同時侵入、出口規則との重複を 1 件にする。図形 ID は図形の入力順で重複なし。第三者の図形は全区間について検査し、境界・角への接触だけは除外する。
10. **入力は両端の接続情報を添える。** `validation.FixedEdge(edgeId, route, source, target)`、`FixedEnd(endpoint, Optional<Side> explicitDirection)`。`explicitDirection` があるときは layout の解決結果 (`Endpoint.side()`) と一致させる (角の接続点でも明示された辺を優先する)。固定点列から期待座標を作ったり、最寄りノードを推定したりしない。図 ID・図形の一覧・入力順の `FixedEdge` を `FixedRouteValidator.Request` に渡し、`Result(drawable, diagnostics)` を受け取る。`drawable` は入力と同じ `FixedEdge` のインスタンスなので、点数・順序・座標は入力と完全に一致する。
11. **検査の順序は安定させる。** 辺の入力順、その中で 接続先の解決 (接続元、接続先)、辺上の判定、始点・終点の一致、有効な区間、明示方向 (接続元、接続先)、禁止領域への侵入。有効な区間がなければその時点で止め、向きと侵入の診断を作らない。
12. **validation は `routing.libavoid` に依存しない。** `routing.RouteConstraints.forbiddenAreas`、`routing.Endpoint`、`geometry.Intersections` だけを使う。ELK を起動しない。FIXED を AUTO の `edges` に加えず、`FixedEdge.toFixedRoute()` で回避対象の `FixedRoute` を作る。

## 理由と根拠

- **確認した事実 (2026-12-29、OpenJDK 21.0.2、Linux x86_64)。** 計画 §3 の基準図 (A = [0, 80, 100, 60]、B = [400, 80, 100, 60]、余白 4、P = (100, 110) は A の EAST、Q = (400, 110) は B の WEST) を `FixedRouteValidator.validate` で検査した。期待値は計画の表から固定し、本番判定から生成していない (`FixedRouteValidatorTest`)。実行は `fece30c` の上での本次の実装。

  | ID | 入力 | 結果 |
  |---|---|---|
  | F01 | P → (250, 40) → Q | 診断なし。3 点をそのまま保持 |
  | F02 | P → (101, 100) → (110, 10) → Q | 診断なし。2 区間目は傾き -10 で同一直線上。斜めに上辺 (y = 76) から抜ける |
  | F03 | P → (102, 108) → (110, 106) → Q | WARNING 侵入 [A] のみ (帯の中で傾きが -1 から -0.25 に変わる)。描画対象に残る |
  | F04 | P → (100, 60) → (300, 60) → Q、EAST 明示 | ERROR 方向 SOURCE (変位 (0, -50)) と WARNING 侵入 [A]。描画対象から除く。直交性の診断はない |
  | F05 | F04 で始点方向だけ未指定 | WARNING 侵入 [A] のみ。描画対象に残る |
  | F06 | P → Q、ラベル [190, 94, 120, 32] 余白 4 | WARNING 侵入 [L1] 1 件 |
  | F07 | P → Q、ラベル [190, 112, 120, 32] 余白 4 | WARNING 侵入 [L1] 1 件 (余白だけ。F06 と同種別) |
  | F08 | P → Q、ラベル [190, 114, 120, 32] 余白 4 | 診断なし (境界上 y = 110) |
  | F09 | F01 + 第三者 N3 [165, 70, 20, 20] 余白 0 | WARNING 侵入 [N3]。`drawable` の点列は入力と同じインスタンス |
  | F10 | P → (102, 110) → P / P → (104, 110) → P | 前者 WARNING 侵入 [A] (境界 104 の手前で折り返す)、後者診断なし |
  | F11 | P → P → P / P → P → Q → Q | 前者 ERROR 有効区間なし 1 件 (向き・侵入なし)、後者診断なしで 4 点保持 |
  | F12 | 未知 ID / 接続不可 ID / 指定辺の外 / 始終点ずれ | ERROR UNRESOLVED SOURCE [Z] / ERROR NOT_CONNECTABLE SOURCE [GTW-001002.label] (+ WARNING 侵入 [同]、経路がラベル本体を横切るため) / ERROR OFF_EDGE SOURCE [A] / ERROR MISMATCH SOURCE + TARGET (期待 (100, 110) 実 (101, 110)、期待 (400, 110) 実 (399, 110)) |

- **追加ケース。** 四方向の外向きは診断なし、辺に沿う移動と内向きは方向の ERROR と侵入の WARNING (接続元だけ・接続先だけの明示で両方)。dx = 1, dy = -100 の急な斜線は EAST で診断なし、dx = 0, dy = -1 は EAST の矛盾。終点だけ明示して下から辺に沿って入る経路は TARGET の ERROR (変位 (0, 40)) と B の侵入。角 (100, 80) は EAST にも NORTH にも属し、斜め (dx > 0, dy < 0) はどちらにも整合し、真右の経路は NORTH には矛盾する。A の幅 100.1 の右端 (100.1, 110.2) から (0.2, -0.2)、(0.6, -0.6) と進む経路は倍精度で 0.2、0.6 にならないが外積 3.6e-15 (許容 2.4e-10) で同一直線と判定し診断なし。(0.6, -0.5) に変えると折れで A の警告。同一直線上の逆行 (102 → 101) は折り返しで A の警告。第三者の角 (200, 120) への一点接触と下辺 y = 120 上の通過は診断なし。退出後の帯への再侵入は A の警告。余白が重なる B [102, 80, 100, 60] の WEST (102, 110) への直進 (100, 110) → (102, 110) は診断なし。本体を 2 回通る経路も A は 1 回だけ。A の帯での折れとラベル横断を含む経路は [A, L1] (図形の入力順 A、B、L1、N3)。正常・警告のみ・エラーの辺を混在させ、診断は辺の入力順で 4 件、`drawable` は正常辺と警告辺の 3 本、`rejected` はエラー辺 1 本。
- **AUTO の判定をそのまま使わない理由。** `RouteConstraints.check` は F02 の最初の区間 (dx = 1, dy = -10) を NORTH と判定し、EAST の出口として許容しない。その結果、正常な斜めの退出が `crossedIds = [A]` になる。逆に `check` は始点・終点の不一致を持たないので、F12 の始終点ずれを検出できない。必要な判定 (禁止領域の計算、内部交差、有効区間の走査、辺上、一致) だけを共有し、重大度は validation が決めた。
- **「抜けた」を内部でないことで判定した理由。** 斜線は指定辺の境界ではなく隣接する辺から禁止領域を出られる (F02 は上辺から出る)。外向きの軸の境界だけで判定すると、正常に抜けた斜線を未到達として扱い、自己ループで誤警告になる。直交経路では 2 つの判定は同じ結果になるので AUTO には影響しない。
- **同一直線の許容に相対値を使った理由。** 外積の大きさは |a| × |b| × sin θ なので、|a| × |b| で割ると角度だけになる。座標の大きさに依存せず、丸め誤差 (相対で 1e-14 程度) を許容し、0.01 rad 程度の折れは検出できる。絶対値では座標の大きさによって意味が変わる。
- **警告で描画を続ける理由。** 利用者が指定した経路を尊重するのが目的で、禁止領域への侵入は利用者が確認して直すべき状態である。補正や再配線をすると、利用者の指定と描画が黙ってずれる (ADR-0002 決定9 の「黙って無視しない」と一貫)。ERROR は経路として成立しないので描画対象に含めないが、図全体の出力可否は別の判断として残す。
- **表示は呼び出し側で確認した。** 表示層 (cli) と Scene は未実装。`Diagnostic.display()` の文面「WARNING　図 D1 の辺 F1 が禁止領域 N3 を通過しています。指定経路を維持します。」と、`drawable` の点列が入力と同じインスタンスであることをテスト用の呼び出し側で確認した。実画面への表示は未接続である。

## 影響する優先順位

ADR-0006・0008 から変わらない。実装により確定したものだけ記す。

| 項目 | 影響 |
|---|---|
| 1 技術的実現性・開発コスト | 検査は `validation` 1 クラスと小さな型に閉じ、配線エンジンを起動しない。AUTO の判定 (`RouteConstraints.check`) と ELK への変換は変えていない。辺上の判定と一致の比較を `Endpoint` に集めたので、AUTO と FIXED で規則が 1 つになった |
| 2 業務プロセスの表現力 | 影響なし。固定経路は図の見せ方で、業務プロセスの意味は変わらない (ADR-0002) |
| 3 レイアウトの制御性 | 利用者が斜線と任意の角度の折れを指定でき、正常な斜めの退出に誤警告がない。明示方向との矛盾、接続点からのずれ、帯の中での折れ返しが辺 ID・端・図形 ID つきで返る。禁止領域を通る経路も指定どおりに描かれる |
| 6 AIエージェントとの親和性 | 診断はコード・重大度・図 ID・辺 ID・端・対象 ID を持ち、文言を解析しなくても修正箇所が特定できる。表示文面は「WARNING　図 D1 の辺 F1 が…」の 1 行 |
| 10 後方互換性・再現性 | AUTO の結果は変わらない (既存の単体試験と結合試験 21 件がそのまま成功)。FIXED の検査は純粋な関数で、入力が同じなら結果と診断の順序は同じ |

## 移行費用

- コミット (develop)。基準は 07a 完了の `fece30c`。08-1 `33bfe57` (`Endpoint` への辺上の判定と一致の比較の移動)、08-2〜4 `7fae9e5` (`validation` の新設)、08-5 (本文書と `engine/README.md`)。
- 変更した公開型。`routing.Endpoint` に `TOLERANCE`、`isOnEdge(Rect)`、`matches(Point)` を追加。`routing.FixedRoute`、`routing.RouteConstraints` は説明だけ。新設は `validation` の `Severity`、`DiagnosticCode`、`EdgeEnd`、`Diagnostic` (`display()`、`isError()`)、`FixedEnd` (`explicit`、`unspecified`、`isDirectionExplicit`)、`FixedEdge` (`toFixedRoute`)、`FixedRouteValidator` (`validate`、`COLLINEARITY_TOLERANCE`、`Request`、`Result` の `rejected`、`hasErrors`、`diagnosticsFor`)。利用コードはない。
- パッケージ私有の変更。`routing.libavoid.EndpointValidator` は `Endpoint.isOnEdge` に委譲し、`TOLERANCE` は `Endpoint.TOLERANCE` を参照する。`RouteValidator` の端点の比較は `Endpoint.matches` に委譲。理由の文言は変わらない (`EndpointValidatorTest` 6 件、`LibavoidEdgeRouterTest` 55 件がそのまま成功)。
- 試験。205 件 → 247 件 (単体 226 / 結合 21)。`FixedRouteValidatorTest` 37 件 (F01〜F12、追加ケース、型の構築時検査)、`EndpointTest` 5 件を新設した。既存の試験は削除・無効化していない。
- `engine/README.md` §2・§3・§6 を更新した。既存の ADR の原文、D2 図、作図用スキル、Makefile、`pom.xml` は変更していない。

## 未決定・検証事項

- 表示層 (cli) と Scene は未実装。診断の表示は `Diagnostic.display()` の文面を試験の呼び出し側で確認しただけで、実画面への表示は未接続。JSON への整形は cli で行う。
- 図全体の出力可否の方針 (ERROR がある辺を除いて図を出力するか、図ごと止めるか)。`Result.hasErrors()` は事実を返すだけ。
- AUTO の配線結果が必要な線同士の交差の検査 (Scene 幾何検査) は別の段階で、本次の配線前検査には含めない。
- 余白の重なりの配置時診断 (ADR-0006 決定8 の表を期待値にする) は未着手。
- diagram の RoutingSpec から `FixedEnd` を作る処理 (明示の有無、layout が最初と最後の変位から向きを決める処理) は application が未実装。
- `COLLINEARITY_TOLERANCE` (1e-9) がツール生成の小数座標で適切か。手書きの整数と 1〜2 桁の小数では問題なかった。
- ADR-0008 の未決定・検証事項を引き継ぐ (実プロセスが自己ループに返す経路、macOS / Windows、ELK の本採用の可否など)。
