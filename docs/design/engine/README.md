# エンジン設計の索引

- 文書を追加する、コメントを見直す → [文書・コメント規約](documentation-policy.md)
- 実装状況、使い方、ビルド・試験を確認する → [エンジン開発ガイド](../../../engine/README.md)
- 設計判断の根拠を確認する → 各設計書の「関連資料」(ADR の決定番号)。改訂は後続番号の差分で追う (例: ADR-0013 は ADR-0012 の決定7・10・13 の一部を、ADR-0012 は ADR-0002 の決定2・5・10 を、ADR-0010 は ADR-0009 の決定3・10 を、それぞれ改訂)。ADR 本体は `docs/adr/` ([エンジン開発ガイド](../../../engine/README.md) の「5. 初回PoCの完了条件」に一覧)
- 再現条件や実測が必要 → 設計書の「関連資料」が指す [エンジン開発ガイド](../../../engine/README.md) の実測の節 (「試験結果」「ADR-0006 の実装と実測」「出口規則の訂正 (07a)」「固定経路の検査 (08)」「固定経路の検査の改善 (08a)」「VIA の実現性の調査 (09)」〜「VIA の設計 (11)」「未検証」) と `docs/plans/` の結果書 (例: `docs/plans/09a-via-review.md`、`docs/plans/11-via-design-review.md`)。試験の期待値の由来は開発ガイドの各節

## 機能別の参照先

横断的な依存方向、主題の一覧、その他のパッケージは [概要](overview.md)。各行は「作業・疑問 → 読む節 → 主要な型 → 確認する試験」。設計書は契約・処理・守る条件・エラー・備考で構成し、試験名と実測値はここ (索引) と開発ガイドに置く。

### 全体

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| パッケージ間の依存方向、AUTO と FIXED で共有する規則 | [概要](overview.md) の「依存方向」 | — | — |
| 段階ごとの検査の目的 (配線前検査、配線結果検査) | [概要](overview.md) の「処理の段階と検査」 | — | — |
| 処理を変更するときに守る条件と、守らないと起きること | [配線 (routing) 開発者向け](routing/developer-guide.md#守る条件) の「守る条件」、各設計書の「守る条件」 ([座標と経路の値](geometry.md#守る条件)、[配線の入出力と公開契約](routing/contract.md#守る条件)、[経路の検証](routing/constraints.md#守る条件)、[ELK Libavoid との接続](routing/libavoid.md#守る条件)、[FIXED の配線前検査](validation/fixed.md#守る条件)) | — | — |
| 未決定・未確認の事項 (固定経路の極力回避、ELK の本採用、同一直線の許容値、実プロセスでの未再現など) | 各設計書の「備考」 ([配線 (routing) の概要](routing/overview.md#63-既知の制約)、[配線 (routing) 開発者向け](routing/developer-guide.md#備考)、[配線の入出力と公開契約](routing/contract.md#備考)、[経路の検証](routing/constraints.md#備考)、[ELK Libavoid との接続](routing/libavoid.md#備考)、[FIXED の配線前検査](validation/fixed.md#備考)) | — | — |

### geometry

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| 座標・矩形・線分・折れ線の契約 (有限値、不変、2 点必須) | [座標と経路の値](geometry.md#契約) | `Point`、`Rect`、`Segment`、`Polyline` | `RectTest`、`SegmentTest`、`PolylineTest` |
| 境界に触れるだけと内部侵入の区別、長さ 0 の扱い、守る条件 | [座標と経路の値](geometry.md#守る条件) | `Intersections.crossesInterior`、`Segment.isDegenerate` | `IntersectionsTest` |
| 余白を矩形に加えてよい場所 | [座標と経路の値](geometry.md#契約) の `Rect` | `Rect.expand`、`RoutingShape.forbidden` | `RectTest`、`RoutingShapeTest` |
| 例外と文言 (非有限、負の幅・高さ・余白、2 点未満、null) | [座標と経路の値](geometry.md#エラーの種別と文言) | `Point`、`Rect`、`Polyline` | `RectTest` (`非有限値は拒否する`、`負の幅と高さと負の余白は拒否する`)、`PolylineTest`、`SegmentTest` |

### routing (利用者向け)

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| routing が何をし、何を他の層に委ねるか。AUTO / VIA / FIXED の対応状況 (設計と実装の区別) | [配線 (routing) の概要](routing/overview.md#1-責務と境界)、[対応状況](routing/overview.md#14-対応状況) | `EdgeRouter`、`FixedRoute` | `LibavoidEdgeRouterTest` (`固定経路だけのグラフでもプロセスを起動しない`) |
| routing を外部から呼び出すときに使うクラス・メソッド・型、最小の呼び出し例 | [配線 (routing) の概要](routing/overview.md#2-利用方法) (`最小の呼び出し例`、`公開API一覧`、`入出力の型の関係`) | `EdgeRouter`、`LibavoidEdgeRouter`、`RoutingRequest`、`RouteRequest`、`Endpoint`、`Node`、`Obstacle`、`RoutingResult`、`RouteResult` | `LibavoidEdgeRouterIntegrationTest` (`対照ケース_ノードAとBだけ`、`ラベルありケース_余白込み矩形の内部を通らない`) |
| AUTO / VIA / FIXED の切り替えをどこでやるか、VIA の設計 (実装後の契約) | [配線 (routing) の概要](routing/overview.md#31-配線方式の扱い) | `RouteRequest`、`FixedRoute`、validation の `FixedEdge` | `LibavoidEdgeRouterTest` (`固定経路だけのグラフでもプロセスを起動しない`) |
| 要求の組み立て方 (図形、辺、接続点の向き、固定経路)、ID のルール、入力時の例外 | [配線 (routing) の概要](routing/overview.md#3-入力仕様) | `RoutingRequest`、`RouteRequest`、`Endpoint`、`NodeId`、`EdgeId` | `RoutingRequestTest` (`重複するノードIDを拒否する`、`空白のIDとnullを拒否する`)、`EndpointTest` |
| 結果の受け取り方、経路の保証範囲 (期待してよいこと、保証なしのこと) | [配線 (routing) の概要](routing/overview.md#4-出力仕様) | `RoutingResult.Completed` / `Failed`、`RouteResult` | `RoutingResultTest` |
| エラーの種別と発生条件 (グラフ単位、辺単位)。`kind` で分岐し `reason` に依存しない | [配線 (routing) の概要](routing/overview.md#5-エラー仕様) | `RoutingFailureKind`、`RouteFailureKind` | `LibavoidEdgeRouterTest` (`ELKの例外はグラフ全体の失敗に分類して個別結果を返さない`)、`RoutingResultTest` |
| 実行環境、スレッド安全性、プロセス期限と `route()` の応答時間の関係、既知の制約 | [配線 (routing) の概要](routing/overview.md#6-実行特性と制約) | `LibavoidEdgeRouter` | `LibavoidEdgeRouterIntegrationTest` (`プロセス期限を過ぎるとTIMEOUTになる`、`同一入力を繰り返すと同じ経路になる`) |

### routing (開発者向け)

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| どの型がどの責務を担うか、内部の依存方向 | [配線 (routing) 開発者向け](routing/developer-guide.md#責務の一覧) | `RouteConstraints`、`EndpointValidator`、`ElkGraphMapper`、`RouteValidator`、`LibavoidFailureClassifier` | 各設計書の「契約」「処理」の行 |
| AUTO の処理の流れを最初から最後まで追う (フローチャート) | [配線 (routing) 開発者向け](routing/developer-guide.md#auto-の処理フロー)、[辺ごとの読み出しと検証](routing/developer-guide.md#辺ごとの読み出しと検証) | `LibavoidEdgeRouter.route` / `routeLocked` | `LibavoidEdgeRouterTest`、`LibavoidEdgeRouterIntegrationTest` |
| VIA を実装するときに決まっていること (公開契約、展開、方向、再検査、再探索、座標) | [配線 (routing) 開発者向け](routing/developer-guide.md#via-の設計-実装時) | `RouteRequest`、`RouteResult.Routed`、`RouteWarning`、`ViaCandidateA` (試作) | 試作の試験 (`ViaMixedSpikeTest`、`ViaOrderCheckerTest`、`SelfOverlapAnalyzerTest`、`CoordinatePrecisionTest`)。受入試験は計画 12 |
| 処理を変更するときに守る条件と、守らないと起きること | [配線 (routing) 開発者向け](routing/developer-guide.md#守る条件) | — | — |
| 変更した型に対してまず確認する試験 (変更対象 → 代表的な試験) | [配線 (routing) 開発者向け](routing/developer-guide.md#変更対象と確認する試験) | — | 表のとおり |
| どの場所でどのエラーを作るか、エラーの文言 | [配線 (routing) 開発者向け](routing/developer-guide.md#エラーの種別と文言)、[ELK Libavoid との接続](routing/libavoid.md#エラーの種別と文言) | `EndpointValidator`、`LibavoidFailureClassifier`、`RouteValidator` | `EndpointValidatorTest`、`LibavoidFailureClassifierTest`、`LibavoidEdgeRouterTest` |

### routing (公開契約)

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| 配線結果の件数・順序、グラフ全体と辺単位の 2 階層 | [配線の入出力と公開契約](routing/contract.md#結果-routingresultrouteresult) | `EdgeRouter`、`RoutingResult.Completed` / `Failed`、`RouteResult` | `RoutingResultTest`、`LibavoidEdgeRouterTest` (`結果は入力の辺の順序で1件ずつ返す`)、`LibavoidEdgeRouterIntegrationTest` (`エッジの入力順を入れ替えても辺ごとの経路は同じ`) |
| 失敗の種別の意味、どの実装がどの種別を返すか | [配線の入出力と公開契約](routing/contract.md#エラーの種別と文言) | `RoutingFailureKind`、`RouteFailureKind` | `RoutingResultTest` (`失敗の種別は発生単位で分かれている`)、`LibavoidFailureClassifierTest` |
| 入力例外・グラフ全体の失敗・辺単位の失敗の優先順 | [配線 (routing) の概要](routing/overview.md#5-エラー仕様) | `RoutingRequest`、`RoutingResult` | `RoutingRequestTest`、`LibavoidEdgeRouterTest` (`ELKの例外はグラフ全体の失敗に分類して個別結果を返さない`) |
| `RoutingRequest` の構築時検査 (重複、null、空白) | [配線の入出力と公開契約](routing/contract.md#要求-routingrequestrouterequest) | `RoutingRequest`、`RouteRequest`、`EdgeId`、`NodeId` | `RoutingRequestTest` |
| ID の名前空間 (図形と辺は別々、予約語なし) | [配線の入出力と公開契約](routing/contract.md#要求-routingrequestrouterequest)、[備考](routing/contract.md#備考) | `Identifiers`、`diagnosticId()` | 恒久の試験なし (本番コードで確認) |
| 図形の型分離 (`Node` と `Obstacle`)、本体と余白、禁止領域 | [配線の入出力と公開契約](routing/contract.md#図形-routingshapenodeobstacle) | `RoutingShape`、`Node`、`Obstacle` | `RoutingShapeTest`、`RoutingRequestTest` |
| 接続点が本体の指定辺上にあるか、角の接続点 | [配線の入出力と公開契約](routing/contract.md#接続点-endpointnodeid) | `Endpoint.isOnEdge`、`Endpoint.matches` | `EndpointTest`、`EndpointValidatorTest` |
| 固定経路を配線に渡すときの型と位置付け | [配線の入出力と公開契約](routing/contract.md#固定経路-fixedroute) | `FixedRoute` | `LibavoidEdgeRouterTest` (`固定経路だけのグラフでもプロセスを起動しない`) |

### routing (検証と実装)

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| 出口規則・接続方向・禁止領域の判定規則 | [経路の検証](routing/constraints.md#判定の規則-adr-0006-決定4adr-0007-決定34adr-0008) | `RouteConstraints.check`、`Violations` | `RouteConstraintsTest` |
| 自己ループで境界への到達を要求する理由、余白の重なる直接接続 | [経路の検証](routing/constraints.md#自己ループと直接接続-ownareaallows)、[守る条件](routing/constraints.md#守る条件) | `RouteConstraints.exitSegments`、`ownAreaAllows` | `RouteConstraintsTest` (`自己ループが…`、`余白が重なった対向ポートの…`) |
| 有効な区間がない経路の扱い | [経路の検証](routing/constraints.md#契約) の `Violations` | `Violations.noEffectiveSegment` | `RouteConstraintsTest` (`有効な区間がない自己ループは…`)、`LibavoidEdgeRouterTest` (`同じポートに戻る自己ループの長さ0の応答はUNSATISFIABLE_CONSTRAINT`) |
| `Violations` が AUTO と FIXED でどうエラーに変わるか | [経路の検証](routing/constraints.md#エラーの種別と文言) | `RouteValidator.validate`、`DiagnosticCode` | `LibavoidEdgeRouterTest`、`FixedRouteValidatorTest` |
| AUTO の処理順 (空グラフ、接続点の検証、`layout()`、応答の検査) | [ELK Libavoid との接続](routing/libavoid.md#routelocked-の処理順) | `LibavoidEdgeRouter.routeLocked` | `LibavoidEdgeRouterTest`、`LibavoidEdgeRouterIntegrationTest` |
| 非直交の応答、端点の補正 | [ELK Libavoid との接続](routing/libavoid.md#経路の検証-routevalidator)、[守る条件](routing/libavoid.md#守る条件) | `RouteValidator.snapEndpoints` / `validate` | `LibavoidEdgeRouterTest` (`補正で元の非直交応答を隠さない`、`補正後に水平垂直でなくなる点列は成功として返さない`、`水平垂直でない経路はPROTOCOL_ERROR`) |
| ELK のグラフへの変換、平行移動、マイクロレイアウト | [ELK Libavoid との接続](routing/libavoid.md#elk-のグラフへの変換-elkgraphmapper) | `ElkGraphMapper`、`COORDINATE_OFFSET` | `ElkGraphMapperTest`、`LibavoidEdgeRouterIntegrationTest` (`原点を通る直線は迂回しない`) |
| 探索用バッファ、余白とバッファの関係 | [ELK Libavoid との接続](routing/libavoid.md#探索用バッファ-adr-0006-決定6adr-0007-決定5) | `ElkGraphMapper.shapeBufferDistance` / `preExpansion`、`SEARCH_GAP` | `ElkGraphMapperTest`、`LibavoidEdgeRouterTest` (`探索用バッファには接続可ノードの最大余白に0_5を加えた値を明示する`) |
| ELK の例外の分類 (期限切れと異常終了の区別)、エラーの文言 | [ELK Libavoid との接続](routing/libavoid.md#エラーの種別と文言) | `LibavoidFailureClassifier`、`EndpointValidator`、`RouteValidator` | `LibavoidFailureClassifierTest`、`EndpointValidatorTest`、`LibavoidEdgeRouterIntegrationTest` (`プロセス期限を過ぎるとTIMEOUTになる`) |
| OSGi 外での初期化、プロセスの起動と破棄 | [ELK Libavoid との接続](routing/libavoid.md#レイアウト呼び出し-elklayoutinvoker)、[公開面](routing/libavoid.md#libavoidedgerouter-の公開面) | `ElkLayoutInvoker.DEFAULT`、`LibavoidEdgeRouter.close` | `LibavoidEdgeRouterTest` (`ELK_Libavoidのクラスが依頼解決されている`、`プロセス期限は設定でき…`) |
| 再現性 (要求ごとに新規プロセス) | [ELK Libavoid との接続](routing/libavoid.md#libavoidedgerouter-の公開面) | `LibavoidEdgeRouter.route` | `LibavoidEdgeRouterIntegrationTest` (`同一入力を繰り返すと同じ経路になる`、`同一JVMで同じ要求を10回配線すると…`) |

### validation (FIXED)

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| FIXED の検査の入力と結果 (`drawable`、`rejected`、警告だけの辺) | [FIXED の配線前検査](validation/fixed.md#結果) | `FixedRouteValidator.Request` / `Result`、`EdgeValidation` | `FixedRouteResultTest`、`FixedRouteValidatorTest` |
| エラーのコードと文言 (どの条件が ERROR でどれが WARNING か) | [FIXED の配線前検査](validation/fixed.md#エラーの種別と文言) | `DiagnosticCode`、`Severity` | `DiagnosticTest`、`FixedRouteValidatorTest` (`F01_…` 〜 `F12_…`) |
| 辺 1 本の検査順、診断の並び | [FIXED の配線前検査](validation/fixed.md#辺-1-本の検査順-fixedroutevalidatorcheck) | `FixedRouteValidator.check` | `FixedRouteValidatorTest` (`正常_警告のみ_エラーの辺を混在させても順序と描画対象が定まる`、`入力不整合の辺があっても他の辺の検査は止まらない`) |
| 角の接続点と明示方向 (`effectiveSide`) | [FIXED の配線前検査](validation/fixed.md#端の解決と角の接続点-fixedendchecker) | `FixedEnd.effectiveSide`、`FixedEndChecker.resolveAndLocate` | `FixedRouteValidatorTest` (`A01_A07_…`、`四隅の角で…`、`FixedEnd_は明示方向と解決済みの辺が違っても生成を拒否せず…`) |
| 明示方向の矛盾の条件 (dx / dy の符号) | [FIXED の配線前検査](validation/fixed.md#明示方向の矛盾) | `FixedRouteValidator.outward`、`FixedEndChecker.checkDirection` | `FixedRouteValidatorTest` (`四方向で外向きは許容し…`、`斜めの外向きは…`、`終点だけが明示した方向と矛盾する…`) |
| 斜線を許容する出口の走査、自己ループ、再侵入 | [FIXED の配線前検査](validation/fixed.md#余白からの退出と侵入-fixedintrusionchecker) | `FixedIntrusionChecker.crossedIds` / `exitScan` | `FixedRouteValidatorTest` (`F10_…`、`抜けたあとの帯への再侵入を検出する`、`余白が重なる別ノード間の直進は…`) |
| 同一直線の許容値 1e-9 の意味と既知の誤判定 | [FIXED の配線前検査](validation/fixed.md#同一直線上の同方向-samedirection)、[備考](validation/fixed.md#備考) | `FixedRouteValidator.COLLINEARITY_TOLERANCE` / `sameDirection` | `FixedRouteCollinearityEvaluationTest`、`FixedRouteValidatorTest.同方向判定` |
| 診断の構造 (`end`、`subjectIds`) と表示文 | [FIXED の配線前検査](validation/fixed.md#診断) | `Diagnostic`、`EdgeEnd` | `DiagnosticTest`、`FixedRouteValidatorTest` (`Diagnostic_はnullと空白を拒否し…`) |
