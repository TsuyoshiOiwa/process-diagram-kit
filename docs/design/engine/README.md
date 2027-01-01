# エンジン設計の索引

- 文書を追加する、コメントを見直す → [文書・コメント規約](documentation-policy.md)
- 実装状況、使い方、ビルド・試験を確認する → [エンジン開発ガイド](../../../engine/README.md)
- 設計判断の根拠を確認する → 各設計書の「関連資料」(ADR の決定番号)。改訂は後続番号の差分で追う (例: ADR-0018 は ADR-0016 の決定10 を、ADR-0020 は ADR-0006 の型分離を、ADR-0016 は ADR-0001 の決定4 と ADR-0002 の決定7 を、ADR-0013 は ADR-0012 の決定7・10・13 の一部を、ADR-0012 は ADR-0002 の決定2・5・10 を、ADR-0010 は ADR-0009 の決定3・10 を、それぞれ改訂)。ADR 本体は `docs/adr/` ([エンジン開発ガイド](../../../engine/README.md) の「5. 初回PoCの完了条件」に一覧)
- 再現条件や実測が必要 → 設計書の「関連資料」が指す [エンジン開発ガイド](../../../engine/README.md) の実測の節 (「試験結果」「ADR-0006 の実装と実測」「出口規則の訂正 (07a)」「固定経路の検査 (08)」「固定経路の検査の改善 (08a)」「VIA の実現性の調査 (09)」〜「VIA の実装 (12)」「未検証」) と `docs/plans/` の結果書 (例: `docs/plans/09a-via-review.md`、`docs/plans/11-via-design-review.md`、`docs/plans/12-via-review.md`)。試験の期待値の由来は開発ガイドの各節

## 機能別の参照先

横断的な依存方向、主題の一覧、その他のパッケージは [概要](overview.md)。各行は「作業・疑問 → 読む節 → 主要な型 → 確認する試験」。設計書は契約・処理・守る条件・エラー・備考で構成し、試験名と実測値はここ (索引) と開発ガイドに置く。

### 全体

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| パッケージ間の依存方向、AUTO と FIXED で共有する規則 | [概要](overview.md) の「依存方向」 | — | — |
| 原本の階層 (registry と `diagram.yaml`)、process の廃止、意味検査なし、描画順 (z → ID)、障害物の選別 (`z >= 0`) | ADR-0016 (本体は `docs/adr/`、[エンジン開発ガイド](../../../engine/README.md) の「5. 初回PoCの完了条件」に一覧)、[概要](overview.md) の「依存方向」「その他のパッケージ」 | — | — |

### application (利用者向け)

共通診断型 (`BuildDiagnostic`、`Severity`、`Phase`) と各工程の診断の変換・整列 (`Diagnostics`)、辺ごとの障害物判定と配線グループの組立 (`RoutingPlanner`、`RoutingPlan`)、FIXED 検査のゲート (`FixedGate`、`FixedGateInput`、`FixedGateResult`)、配線グループの実行と失敗の集約 (`RoutingExecutor`、`RoutingExecutionInput`、`RoutingExecutionResult`) は実装済み。ビルドの入口、ゲートの結果を見た続行・停止の制御と診断の整列、FIXED と AUTO・VIA の経路の統合、辺ラベル配置への接続、Scene への集約は未実装で、設計書は設計で決まっていることと各工程の現行実装を区別して書いている。開発者向けは [application 開発者向け](application/developer-guide.md)。

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| application が何をし、どこに位置し、何を他の層に委ねるか。対応状況 (設計と実装の区別) | [application の概要](application/overview.md#1-責務と境界)、[1.2 パッケージの位置付け](application/overview.md#12-パッケージの位置付け)、[1.3 担当しないこと](application/overview.md#13-担当しないこと)、[1.4 対応状況](application/overview.md#14-対応状況) | `BuildDiagnostic`、`Severity`、`Phase`、`Diagnostics`、`RoutingPlanner`、`FixedGate`、`RoutingExecutor` | `BuildDiagnosticTest`、`DiagnosticsTest`、`RoutingPlannerTest`、`FixedGateTest`、`RoutingExecutorTest` |
| SVG 生成の工程 (1〜10) と各工程の入出力の対応、初回の境界 (入力は解決済み相当、出力は Scene 直前) | [application の概要](application/overview.md#23-工程と入出力の対応-adr-0022-決定2)、[4.1 結果の受け取り方](application/overview.md#41-結果の受け取り方) | `LayoutInput`、`LayoutResult`、`FixedRouteValidator.Request`、`RoutingRequest`、`RoutingPlan`、`BuildDiagnostic` | — |
| 解決済みモデルが保持すべき情報 (出現 ID、辺 ID、型寸法、座標指定、接続指定、z、明示方向、ラベル条件、余白)、ID のルール、入力時の例外 | [application の概要](application/overview.md#31-解決済みモデルが保持すべき情報)、[3.2 ID のルール](application/overview.md#32-id-のルール)、[3.3 入力時の例外](application/overview.md#33-入力時の例外) | — | — |
| 共通診断型 (コードで分岐し文言に依存しない)、各工程の診断の変換と整列の呼び出し方、工程ごとの停止条件、配線の実行順と診断の表示順 | [application の概要](application/overview.md#21-最小の呼び出し例-設計) (診断の変換と整列の例)、[5. エラー仕様](application/overview.md#5-エラー仕様) | `BuildDiagnostic`、`Severity`、`Phase`、`Diagnostics` (ADR-0023 決定1・3・4)、`RoutingExecutor` (ADR-0021 決定2、ADR-0023 決定3) | `BuildDiagnosticTest`、`DiagnosticsTest` (`共通例P2_…`、`整列は…`、`hasErrorsは…`)、`RoutingExecutorTest` (`共通例P2_…`、`先頭グループの全体失敗なら…`、`最後のグループの全体失敗でも…`) |
| 辺ごとの障害物の判定 (`shape.z > flow.z`。図形とコンテナの両方、接続元・接続先も例外なし、等しければ通過可能、ラベルは外す) と AUTO・VIA のグループ化 (障害物 ID 集合の完全一致、空集合も 1 グループ、グループ内は辺 ID 辞書順、グループ間は最小辺 ID 辞書順)、FIXED のグループ (探索にも障害物にも入れない)。配線計画の入力 (配置結果と「出現 ID → z」「出現 ID → 余白」「辺 ID → z」。欠落は 0 や既定値で補わず例外) と結果の保証 (入力の列挙順への非依存、グループごとの別の `Node`、`ConnectionPoint` と VIA 点列の保持) | [application の概要](application/overview.md#21-最小の呼び出し例-設計) (配線計画の例)、[2.2 公開型の索引](application/overview.md#22-公開型の索引)、[3.3 入力時の例外](application/overview.md#33-入力時の例外)、[4.2 保証範囲](application/overview.md#42-保証範囲)、[5.3 実行順と表示順](application/overview.md#53-実行順と表示順) | `RoutingPlanner`、`RoutingPlanInput`、`RoutingPlan` (`RoutingGroup`、`FixedGroup`) | `RoutingPlannerTest` (`共通例P1_探索グループは…`、`共通例P1_辺ごとの障害物集合は…`、`FIXEDは探索に入れず…`、`異なるzで同じ障害物集合の辺は…`、`障害物がない辺は空集合として…`、`FIXEDのみなら…`、`入力の列挙順を逆にしても…`) |
| FIXED の検査への渡し方と停止 (経路は接続点と折れ点から「始点 → 折れ点 → 終点」に組み、`FixedEnd` には解決済みの向きと `EdgeSpec` の明示方向の有無を渡す。障害物集合ごとに 1 つの `FixedRouteValidator.Request`。すべての FIXED 診断を FIXED_VALIDATION に変換し、ERROR があれば `proceeds()` が `false` で経路を返さない、侵入の警告のみなら元の点列、FIXED なしは素通り)。入力時の例外 | [application の概要](application/overview.md#21-最小の呼び出し例-設計) (FIXED 検査のゲートの例)、[2.2 公開型の索引](application/overview.md#22-公開型の索引)、[5.2 停止条件](application/overview.md#52-停止条件) | `FixedGate`、`FixedGateInput`、`FixedGateResult` | `FixedGateTest` (`共通例P1_flow_002の要求は…`、`異なるzのFIXED_2本が…`、`trueの図形の余白だけを…`、`通過可能なPoolを端点にする…`、`複数の形式不成立と明示方向の矛盾を…`、`FIXEDがなければ素通りする…`、`FIXEDだけで成功すれば…`) |
| 配線グループの実行と失敗の集約 (空でない探索グループごとに `EdgeRouter` を 1 回、最小辺 ID 順に呼ぶ。グラフ全体の失敗は ERROR 1 件で即時中断 (`aborted`)、辺失敗だけなら最後まで実行。ERROR があれば確定経路を公開しない。ルーターは呼び出し側が差し替え、結果は返却順でなく辺 ID で対応付ける。FIXED を探索結果の不足として扱わない。期限・並列・リトライなし)。入力時の例外 | [application の概要](application/overview.md#21-最小の呼び出し例-設計) (配線グループの実行の例)、[2.2 公開型の索引](application/overview.md#22-公開型の索引)、[3.3 入力時の例外](application/overview.md#33-入力時の例外)、[4.2 保証範囲](application/overview.md#42-保証範囲)、[5.2 停止条件](application/overview.md#52-停止条件)、[5.3 実行順と表示順](application/overview.md#53-実行順と表示順)、[6. 実行特性と制約](application/overview.md#6-実行特性と制約) | `RoutingExecutor`、`RoutingExecutionInput`、`RoutingExecutionResult` | `RoutingExecutorTest` (`共通例P2_…`、`先頭グループの全体失敗なら…`、`辺失敗だけなら…`、`辺失敗の種別で継続規則を変えない…`、`警告だけなら…`、`FIXEDが混在する計画でも…`、`ルーターの返却順を…`、`要求した辺の結果が欠けた…`) |
| 変換元の型と phase・severity・code・targetIds・message の対応表、整列の比較順、ERROR の有無 | [application 開発者向け](application/developer-guide.md#契約)、[処理](application/developer-guide.md#処理) | `Diagnostics` | `DiagnosticsTest` (`LayoutDiagnosticは…`、`validationのDiagnosticは…`、`VIAの失敗と警告を変換しても…`、`RoutingResult_Failedは…`、`比較は5項目を…`) |
| 未決点 (図形とコンテナの同名 ID、辺ラベルの折返し幅、斜線・両端余白と不足判定、余白値の供給元、ビルド全体の期限、スレッド安全性、ルーターの応答の契約違反の扱い、辺ラベル配置の診断の変換) と、既存実装と採択済み仕様 (ADR-0018〜0023) の差分表の所在 | [application の概要](application/overview.md#7-備考) (状況)、[application 開発者向け](application/developer-guide.md#備考)。差分表、未決点の具体例・推奨案・担当タスクは [14a の結果書](../../plans/14a-contracts-result.md)。共通例は [実装計画・共通例](../../plans/14-15-implementation-plan.md) | — | — |

### application (開発者向け)

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| どの型がどの責務を担うか、依存方向 (layout の配置結果・`EdgeSpec` と診断型、routing の要求の型・`EdgeRouter` と診断型、validation の `FixedRouteValidator`・`FixedEdge`・`FixedEnd` と診断型を読む。geometry は `Rect`・`Point`・`Polyline` を持ち運ぶだけで、`routing.libavoid` と ELK の型には依存しない) | [application 開発者向け](application/developer-guide.md#責務と境界)、[責務の一覧](application/developer-guide.md#責務の一覧) | `Diagnostics`、`BuildDiagnostic`、`Severity`、`Phase`、`RoutingPlanner`、`RoutingPlanInput`、`RoutingPlan`、`FixedGate`、`FixedGateInput`、`FixedGateResult`、`RoutingExecutor`、`RoutingExecutionInput`、`RoutingExecutionResult` | `BuildDiagnosticTest`、`DiagnosticsTest`、`RoutingPlannerTest`、`FixedGateTest`、`RoutingExecutorTest` |
| 変換の対応表 (変換元の型 → phase、severity、code、targetIds、message)、グラフ全体の失敗の 1 件化、例外、変更可否 | [契約](application/developer-guide.md#契約)、[処理](application/developer-guide.md#処理) | `Diagnostics.from*`、`Diagnostics.fromRoutingResult` | `DiagnosticsTest` (`LayoutDiagnosticは…`、`validationのDiagnosticは…`、`FIXEDの侵入警告はWARNINGのまま…`、`RouteResult_Failedは…`、`RouteWarningは…`、`VIAの失敗と警告を変換しても…`、`RoutingResult_Failedは…`、`RoutingResult_Completedは…`、`共通例P2_…`) |
| 整列の比較順 (severity → phase の宣言順 → targetIds のリスト辞書順 → code → message)、`List.sort` の安定性に依らないこと | [処理](application/developer-guide.md#整列の比較順) | `Diagnostics.DISPLAY_ORDER`、`Diagnostics.sorted`、`Phase` | `DiagnosticsTest` (`整列は…` の各試験、`比較は5項目を…`)、`BuildDiagnosticTest` (`Phaseの宣言順は…`) |
| 変更した型に対してまず確認する試験 (変更対象 → 代表的な試験) | [変更対象と確認する試験](application/developer-guide.md#変更対象と確認する試験) | — | 表のとおり |
| 変換・整列・配線計画・FIXED 検査のゲート・グループ実行を変更するときに守る条件 (内部 ID を出さない、重大度を昇格させない、ID の並びを並べ替えない、入力を変えない、辺ラベル配置の不成立を図形配置と混ぜない。`>` を `>=` にしない、接続元・接続先を例外にしない、コンテナも `Node` にする、ラベルと辺を `Node` にしない、FIXED を探索に入れない、グループごとに別の `Node`、余白を加算しない、点列を並べ替えない、辞書順。端点を二重に挿入しない、解決済みの向きと明示方向の有無を区別する、集合ごとに `Request` を分ける、警告で止まらない、ERROR なら経路を返さない。空でないグループごとに 1 回呼ぶ、`Completed` を全辺成功と扱わない、全体失敗は 1 件で即時中断、辺失敗だけなら最後まで、辺 ID で対応付ける、FIXED を不足として扱わない、期限・並列・リトライを設けない) | [守る条件](application/developer-guide.md#守る条件) | — | `DiagnosticsTest`、`RoutingPlannerTest`、`FixedGateTest`、`RoutingExecutorTest` |
| 辺ラベル配置の診断を追加するときの拡張点、図 ID と対象の端を持たない理由、z・余白の欠落を例外にした判断と端点にならない通過可能な出現も `nodes` に入れる判断、明示方向の有無の対応付けをゲートの入力に持たせた判断、`FIXED_ROUTE_ENDPOINT_MISMATCH` がゲートからは発生しないこと、ルーターの応答の契約違反を例外にした判断と返却順を要求しない理由、`aborted` を独立した成分にした判断、収集順を要求の辺の順に固定したこと、全体の期限を設けない判断 (採択済みの ADR に規定がない)、余白の既定値、未確認の事項 | [備考](application/developer-guide.md#備考) | — | — |
| 配線計画の入力 (配置結果と「出現 ID → z」「出現 ID → 余白」「辺 ID → z」。配置結果に残った出現だけを対象にする、欠落は 0 や既定値で補わず例外、診断つきの配置結果は受け取らない) と結果 (辺 ID → 障害物の出現 ID 集合、探索グループ、FIXED のグループ。`nodes` に何を入れ、何を入れないか、グループごとに別の `Node`、本体と余白はそのまま) | [契約 (配線計画の入力)](application/developer-guide.md#配線計画の入力)、[契約 (配線計画の結果と順序)](application/developer-guide.md#配線計画の結果と順序) | `RoutingPlanInput`、`RoutingPlan`、`RoutingPlan.RoutingGroup`、`RoutingPlan.FixedGroup` | `RoutingPlannerTest` (`共通例P1_探索グループは…`、`FIXEDは探索に入れず…`、`同じ出現の真偽がグループ間で違っても…`、`図形とコンテナの両方をNodeにする…`、`余白は解決済みモデルの値をNode_marginに…`、`zの欠落は0で補わず拒否する`、`余白の欠落や不正は拒否する…`、`配置結果に診断が残っていれば…`、`配置結果にないIDのエントリは無視する`) |
| FIXED 検査のゲートの入力 (図 ID、`RoutingPlan`、`EdgeSpec` のリスト。明示方向の有無は辺 ID で `EdgeSpec` から引き、欠落は未指定で補わず例外) と結果 (FIXED_VALIDATION の診断は収集順で整列は呼び出し側、`routes` は辺 ID 順で ERROR があれば空、`proceeds()` は診断から導く)。経路の組み立て (始点 → 折れ点 → 終点、端点の二重挿入なし)、`FixedEnd` (解決済みの向きと明示方向の有無の区別、角でも `Endpoint` を書き換えない)、要求の分け方 (`FixedGroup` ごとに 1 つ、`nodes` はそのまま) | [契約 (FIXED 検査のゲート)](application/developer-guide.md#fixed-検査のゲート) | `FixedGateInput`、`FixedGateResult`、`FixedGate` | `FixedGateTest` (`共通例P1_flow_002の要求は…`、`共通例P1_flow_002は診断なしで…`、`折れ点が複数なら…`、`明示方向は解決済みの向きと区別して渡す…`、`異なるzのFIXED_2本が…`、`複数の形式不成立と明示方向の矛盾を…`、`経路は辺IDの辞書順に…`) |
| FIXED 検査のゲートの処理順 (EdgeSpec の表、グループと辺の走査と呼び出し側の誤りの拒否、経路と `FixedEnd` の組立、集合ごとの `Request` と検査、診断の変換と経路の収集、ERROR なら経路を空に)、共通例 P1 の flow-002 | [処理 (FIXED 検査のゲートの処理順)](application/developer-guide.md#fixed-検査のゲートの処理順) | `FixedGate` | `FixedGateTest` (`共通例P1_…`、`FIXEDがなければ素通りする…`、`FIXEDだけで成功すれば…`) |
| グループ実行の入力 (配線計画の `groups()` だけを使う、ルーターは呼び出し側が差し替える) と結果 (ROUTING の診断は収集順でルーターの返却順に依らない、整列は呼び出し側、`routes` は辺 ID 順で ERROR があれば空、`aborted` は診断から導けないので独立した成分)。呼び出し回数と順序 (空でないグループごとに 1 回、最小辺 ID 順、直列)、停止規則 (グラフ全体の失敗は ERROR 1 件で即時中断、辺失敗だけなら最後まで、種別で分けない)、ルーターの応答の契約違反 (返却順は要求せず、網羅と非 null を検査して例外)、期限・並列・リトライなし、スレッド安全性 | [契約 (グループ実行)](application/developer-guide.md#グループ実行) | `RoutingExecutionInput`、`RoutingExecutionResult`、`RoutingExecutor` | `RoutingExecutorTest` (`共通例P2_…`、`先頭グループの全体失敗なら…`、`最後のグループの全体失敗でも…`、`辺失敗だけなら…`、`辺失敗の種別で継続規則を変えない…`、`全成功なら…`、`警告だけなら…`、`探索グループがなければルーターを呼ばない…`、`FIXEDが混在する計画でも…`、`ルーターの返却順を…`、`要求した辺の結果が欠けた…`、`要求にない辺IDを含む…`、`ルーターがnullを返したり…`) |
| グループ実行の処理順 (グループを順に見て空の要求を飛ばす、ルーターの呼び出し、全体失敗なら 1 件追加して中断、Completed は辺 ID で表にして網羅を検査、要求の辺の順に経路と診断を収集、ERROR なら経路を空にする)、フローチャート、共通例 P2 の表 | [処理 (グループ実行の処理順)](application/developer-guide.md#グループ実行の処理順) | `RoutingExecutor` | `RoutingExecutorTest` (`共通例P2_…`、`ルーターの返却順を…`、`経路の写像は辺IDの辞書順に…`) |
| 障害物判定とグループ化の処理順 (出現を集めて ID 順に、辺を ID 順に並べ辺ごとの集合、配線方式で振り分け集合をキーにまとめる、グループごとの `Node` と要求、最小辺 ID 順)、共通例 P1 のグループと `Node` の表 | [処理](application/developer-guide.md#障害物判定とグループ化の処理順) | `RoutingPlanner` | `RoutingPlannerTest` (`共通例P1_…`、`異なるzで…`、`異なる端点で…`、`グループ内は辺IDの辞書順_グループ間は…`、`FIXEDの有無だけでグループ数は増えない`、`VIAの点列の順序とConnectionPointの位置と方向を保つ`) |
| 配線計画と FIXED 検査のゲートとグループ実行の入力時の例外と文言 (配置結果に診断がある、ID の重複、z・余白の欠落、余白の不正、図 ID が空白、FIXED の辺に対応する `EdgeSpec` がない・配置結果の辺と違う、ルーターの応答が要求した辺をカバーしない・要求にない辺 ID を含む・null) | [エラーの種別と文言](application/developer-guide.md#エラーの種別と文言) | `RoutingPlanner`、`FixedGate`、`RoutingExecutor` | `RoutingPlannerTest` (`配置結果に診断が残っていれば…`、`重複する出現IDや辺IDを拒否する`、`zの欠落は0で補わず拒否する`、`余白の欠落や不正は拒否する…`、`nullとnull要素を拒否する`)、`FixedGateTest` (`FIXEDの辺に対応する配置指定がなければ…`、`配置指定が配置結果の辺と違えば…`、`重複する配置指定のIDと…`、`nullと空白を拒否する`)、`RoutingExecutorTest` (`要求した辺の結果が欠けた…`、`要求にない辺IDを含む…`、`ルーターがnullを返したり…`、`nullとnull要素を拒否する`) |

### layout (利用者向け)

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| layout が何をし、どこに位置し、何を他の層に委ねるか。対応状況 (配置指定の解決、接続点 (図形とコンテナ)、図形ラベル、配線後の辺ラベルは実装済み、配置領域の auto は未着手) | [配置 (layout) の概要](layout/overview.md#1-責務と境界)、[1.2 パッケージの位置付け](layout/overview.md#12-パッケージの位置付け)、[1.3 担当しないこと](layout/overview.md#13-担当しないこと)、[1.4 対応状況](layout/overview.md#14-対応状況) | `LayoutEngine`、`LayoutInput`、`LayoutResult`、`EdgeLabelPlacer` | `LayoutEngineTest` |
| 最小の呼び出し例、公開型の索引 (契約の詳細は Javadoc) | [配置 (layout) の概要](layout/overview.md#2-利用方法) | `LayoutEngine`、`ContainerSpec`、`ShapeSpec`、`EdgeSpec`、`LabelSpec`、`EdgeLabelSpec` | `LayoutEngineTest`、`LabelLayoutTest`、`EdgeLabelLayoutTest` |
| 入力と出力の型の関係 (Spec と Placed の対応、`LabelSpec` と `PlacedLabel`、`EdgeLabelSpec` と `EdgeLabelResult` / `PlacedEdgeLabel`、`ConnectionPoint` と routing の `Endpoint` の違い)。クラス図 | [配置 (layout) の入出力の型](layout/types.md)、[配置 (layout) の概要](layout/overview.md#23-入出力の型の関係) (要約) | `LayoutInput`、`LayoutResult`、`PlacedEdge`、`PlacedLabel`、`ConnectionPoint`、`EdgeLabelSpec`、`EdgeLabelResult` | `LayoutInputTest`、`LabelSpecTest`、`EdgeLabelSpecTest` |
| グリッド座標・絶対位置・寸法・点列の入力規則、ID のルール、入力時の例外 | [配置 (layout) の概要](layout/overview.md#3-入力仕様)、[3.5 入力時の例外](layout/overview.md#35-入力時の例外) | `LayoutPosition`、`LayoutSize`、`PointSpec`、`EdgeSpec` | `LayoutInputTest` |
| ラベルの入力 (文字列、フォントサイズ、行高倍率、折り返し、相対矩形と揃え)。明示改行、幅による分割の規則、領域超過は診断にしない | [配置 (layout) の概要](layout/overview.md#36-ラベル) | `LabelSpec`、`HorizontalAlignment`、`VerticalAlignment` | `LabelSpecTest`、`LabelLayoutTest` (`折り返しが有効なときだけ…`、`幅が送り幅と同じなら…`、`領域を超えても全文を返し…`) |
| 配線後の辺ラベル (確定経路のどの線分に、どの側に置くか。線分の選択 `AUTO` / `FIRST` / `LAST`、上・下・右・左、間隔、折返し幅)。警告 (配置スペース不足、斜線、配置可能な線分なし) と不成立の受け取り方、保証なし (収まること、重ならないこと) | [配置 (layout) の概要](layout/overview.md#36-ラベル) の辺ラベル、[4.2 保証範囲](layout/overview.md#42-保証範囲)、[5.3 辺ラベルの警告](layout/overview.md#53-辺ラベルの警告-配線後)、[辺ラベルの配置 (配線後)](layout/edge-labels.md) | `EdgeLabelPlacer`、`EdgeLabelSpec`、`EdgeLabelPattern`、`EdgeLabelResult`、`PlacedEdgeLabel`、`EdgeLabelWarning` | `EdgeLabelLayoutTest`、`EdgeLabelSpecTest` |
| 未指定の接続方向の決め方 (AUTO・VIA・FIXED、折れ点なし、自己ループ、明示との矛盾)。候補は接続点から参照点への線分で評価 | [配置 (layout) の概要](layout/overview.md#33-方向の決め方) | `ConnectionPoint`、`PlacedEdge` | `LayoutConnectionTest`、`ConnectionResolverTest` |
| 辺の両端にコンテナ (Pool・Lane の外周) を指定する。図形と同じ規則で解決し、型ごとの接続可否は設けない。`PlacedEdge` の両端の ID が `containers` / `shapes` のどちらを指すか。同名 ID・配置に失敗した親を指した場合の `UNKNOWN_SHAPE` | [3.2 点列と接続方向](layout/overview.md#32-点列と接続方向)、[3.4 ID のルール](layout/overview.md#34-id-のルール)、[4.2 保証範囲](layout/overview.md#42-保証範囲)、[5.2 優先順と文言](layout/overview.md#52-優先順と文言) | `EdgeSpec`、`PlacedEdge`、`ContainerSpec` | `LayoutConnectionTest` (`Poolの右辺中央と外のTaskを明示方向で双方向で結ぶ`、`入れ子のLaneからPoolへ接続する_…`、`同一コンテナのループは…`)、`LayoutDiagnosticsTest` (`配置に失敗した親を持つコンテナと図形を接続先にした辺はUNKNOWN_SHAPEになる`、`図形とコンテナの同名IDは辺の両端にも解決せず_入力順によらない`)、`LayoutEngineTest` (`コンテナを両端に含む辺もリストの順序を逆にしても結果は等しい`) |
| 結果の受け取り方と保証範囲、診断のコードと優先順 (ラベルの `INVALID_SIZE`、`FONT_UNAVAILABLE` を含む) | [配置 (layout) の概要](layout/overview.md#41-結果の受け取り方)、[4.2 保証範囲](layout/overview.md#42-保証範囲)、[5.1 診断のコード](layout/overview.md#51-診断のコード)、[5.2 優先順と文言](layout/overview.md#52-優先順と文言) | `LayoutResult`、`LayoutDiagnostic` | `LayoutDiagnosticsTest`、`LabelLayoutTest` (`ラベルの値が0以下だと…`、`診断の優先順は…`)、`LayoutEngineTest` (`リストの順序を逆にしても結果は等しい`) |
| 段階ごとの検査の目的 (配線前検査、配線結果検査) | [概要](overview.md) の「処理の段階と検査」 | — | — |
| 処理を変更するときに守る条件と、守らないと起きること | [配線 (routing) 開発者向け](routing/developer-guide.md#守る条件) の「守る条件」、各設計書の「守る条件」 ([座標と経路の値](geometry.md#守る条件)、[配線の入出力と公開契約](routing/contract.md#守る条件)、[経路の検証](routing/constraints.md#守る条件)、[必須通過点 (VIA) の配線](routing/via.md#守る条件)、[ELK Libavoid との接続](routing/libavoid.md#守る条件)、[FIXED の配線前検査](validation/fixed.md#守る条件)、[配置 (layout) 開発者向け](layout/developer-guide.md#守る条件)、[図形ラベルの計測と配置](layout/labels.md#守る条件)、[辺ラベルの配置 (配線後)](layout/edge-labels.md#守る条件)、[application 開発者向け](application/developer-guide.md#守る条件)) | — | — |
| 未決定・未確認の事項 (通過可能なノードの接続点の仮想要素の近くの迂回の未測定条件、ELK の本採用、同一直線の許容値、実プロセスでの未再現、VIA の退行・候補なし・上限到達は模擬のみ、ラベルの別 JDK・別 OS での計測値、SVG 描画との一致、辺ラベルの折返し幅・斜線・退化線分・両端余白と不足判定 (採用案で実装。ADR 改訂待ち) など) | 各設計書の「備考」 ([配線 (routing) の概要](routing/overview.md#63-既知の制約)、[配線 (routing) 開発者向け](routing/developer-guide.md#備考)、[必須通過点 (VIA) の配線](routing/via.md#備考)、[配線の入出力と公開契約](routing/contract.md#備考)、[経路の検証](routing/constraints.md#備考)、[ELK Libavoid との接続](routing/libavoid.md#備考)、[FIXED の配線前検査](validation/fixed.md#備考)、[配置 (layout) 開発者向け](layout/developer-guide.md#備考)、[図形ラベルの計測と配置](layout/labels.md#備考)、[辺ラベルの配置 (配線後)](layout/edge-labels.md#備考)、[application 開発者向け](application/developer-guide.md#備考)) | — | — |

### layout (開発者向け)

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| どの型がどの責務を担うか、内部の依存方向 (geometry だけに依存、Java2D は `BundledFont`・`LabelPlacer` に閉じる。`LabelPlacer` の計測と行の組み立てを図形ラベルと辺ラベルで共有) | [配置 (layout) 開発者向け](layout/developer-guide.md#責務の一覧) | `LayoutEngine` (`Placer`)、`EdgeLabelPlacer`、`ConnectionResolver`、`LabelPlacer`、`BundledFont`、`LayoutChecks` | 各設計書の「契約」「処理」の行 |
| 1 回の配置の流れ (ID の集計 → コンテナ → 図形 → ラベル → 辺) と診断を返す分岐 | [配置 (layout) 開発者向け](layout/developer-guide.md#処理) | `LayoutEngine.Placer` | `LayoutEngineTest`、`LayoutDiagnosticsTest`、`LabelLayoutTest` |
| 変更した型に対してまず確認する試験 (変更対象 → 代表的な試験) | [配置 (layout) 開発者向け](layout/developer-guide.md#変更対象と確認する試験) | — | 表のとおり |
| どの場所でどの診断を作るか、文言の由来 | [配置 (layout) 開発者向け](layout/developer-guide.md#エラーの種別と文言)、[図形ラベルの計測と配置](layout/labels.md#エラーの種別と文言) | `LayoutEngine.Placer`、`BundledFont` | `LayoutDiagnosticsTest`、`LabelLayoutTest`、`BundledFontTest` |

### layout (ラベル)

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| ラベルの入出力の型と座標系 (`LabelSpec` → `PlacedLabel`、`LabelLine`)、構築時の例外と診断の分け方、ラベルなし・空行・インクなしの表現、配置パターンの例 (bottom と top の絶対矩形) | [図形ラベルの計測と配置](layout/labels.md#契約) | `LabelSpec`、`PlacedLabel`、`LabelLine` | `LabelSpecTest`、`LabelLayoutTest` (`ラベルがあっても図形の矩形と接続点は変わらない`、`同じ文字列の別出現は互いに影響しない`、`外部配置の例は設計書の絶対矩形と一致する`、`ラベルをグリッドに再整列しない`) |
| 計測条件 (同梱の IPAゴシック、送り幅とインクの取り方、上昇量・下降量) と処理順 (明示改行 → 幅による分割 → 整列 → 実描画領域の集約)、整列の計算式。`LabelPlacer.measure` (計測) と `position` (行の組み立て) を図形ラベルと辺ラベルで共有 | [図形ラベルの計測と配置](layout/labels.md#処理) | `LabelPlacer` | `LabelLayoutTest` (`連続改行と末尾改行と空白を保持し…`、`整列は水平3種と垂直3種で計算通り`、`フォントサイズで再計測し…`、`空白を含む行で送り幅と実描画領域を区別する`、`空文字と空白だけのラベルはインクを持たない`)、`EdgeLabelLayoutTest` (`行の位置と実描画領域は図形ラベルの計測と一致する`) |
| 同梱フォントの読み込み (JAR 内の位置、原本からの取り込み、成否の使い回し、欠落・破損の識別) | [図形ラベルの計測と配置](layout/labels.md#フォントの読み込み) | `BundledFont`、`FontSource`、`FontUnavailableException` | `BundledFontTest`、`LabelLayoutTest` (`ラベルのない図形だけならフォントを読み込まない`) |
| ラベルを変えるときに守る条件 (送り幅とインクを混ぜない、クリップしない、余白を加えない、本体を変えない、代替フォントを使わない、丸めない) | [図形ラベルの計測と配置](layout/labels.md#守る条件) | `LabelPlacer`、`LayoutEngine.Placer` | `LabelLayoutTest` |
| ラベルの失敗 (`INVALID_SIZE`、`UNREPRESENTABLE_COORDINATE`、`FONT_UNAVAILABLE`) をどこで作るか、文言の例 | [図形ラベルの計測と配置](layout/labels.md#エラーの種別と文言) | `LayoutEngine.Placer`、`BundledFont` | `LabelLayoutTest` (`ラベルの値が0以下だと…`、`ラベルの座標や行の位置が有限でないときは…`、`同梱フォントを読めないときは…`、`壊れたフォントを別のフォントで代替しない`)、`BundledFontTest` |
| ラベルの再現性 (別 JVM を 2 回起動し、行分割・ベースライン・実描画領域を出現IDごとに比較) と計測値の由来 | [図形ラベルの計測と配置](layout/labels.md#備考)、[エンジン開発ガイド](../../../engine/README.md) の「Layout の設計と実装 (13、13e)」 | `LabelReproducibilityProbe` | `LabelReproducibilityTest` |
| 配線後の辺ラベルの入出力 (`EdgeLabelSpec` → `EdgeLabelResult` → `PlacedEdgeLabel`)、配置パターン (`EdgeLabelPattern` の選択・上下左右・間隔、既定)、構築時検査、結果の不変 (配置・警告・不成立の組合せ)、配置の計算式 | [辺ラベルの配置 (配線後)](layout/edge-labels.md#契約)、[配置の計算](layout/edge-labels.md#配置の計算) | `EdgeLabelSpec`、`EdgeLabelPattern`、`EdgeLabelResult`、`PlacedEdgeLabel` | `EdgeLabelSpecTest`、`EdgeLabelLayoutTest` (`AUTOは最長線分を選び…`、`FIRSTは始点側の最初の線分を…`、`点列を逆にしても上下左右は図上の方向になる`、`間隔はパターンで指定し_既定は4`) |
| 辺ラベルの処理 (線分の候補と選択、斜線の主軸、計測、位置、配置スペースの判定)。退化した線分、直進する経由点、折返し幅、長文、明示改行、空文字の扱い | [辺ラベルの配置 (配線後)](layout/edge-labels.md#処理) | `EdgeLabelPlacer` | `EdgeLabelLayoutTest` (`直進する経由点は結合せず…`、`斜線は主軸で扱って配置し_警告する`、`退化した線分は候補から外し…`、`長文は警告して中央に配置し…`、`明示改行は常に保ち…`、`空文字と空白だけのラベルはインクを持たない`、`文字列やフォントサイズを変えても選択線分は変わらない`) |
| 辺ラベルの警告 (`EdgeLabelWarning`。すべて WARNING) と不成立 (`LayoutDiagnostic` の `FONT_UNAVAILABLE`、`UNREPRESENTABLE_COORDINATE`) の発生条件と文言、採用案 (折返し幅、斜線と BELOW / LEFT、退化線分、両端余白と不足判定) と採らなかった案 | [辺ラベルの配置 (配線後)](layout/edge-labels.md#エラーの種別と文言)、[備考](layout/edge-labels.md#備考) | `EdgeLabelWarning`、`EdgeLabelWarningCode`、`EdgeLabelResult` | `EdgeLabelLayoutTest` (`同梱フォントを読めないときは…`、`位置を有限値で表せなければ…`)、`EdgeLabelSpecTest` (`結果は配置の有無と警告_不成立の組合せを検査する`) |

### geometry

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| 座標・矩形・線分・折れ線の契約 (有限値、不変、2 点必須) | [座標と経路の値](geometry.md#契約) | `Point`、`Rect`、`Segment`、`Polyline` | `RectTest`、`SegmentTest`、`PolylineTest` |
| 境界に触れるだけと内部侵入の区別、長さ 0 の扱い、守る条件 | [座標と経路の値](geometry.md#守る条件) | `Intersections.crossesInterior`、`Segment.isDegenerate` | `IntersectionsTest` |
| 余白を矩形に加えてよい場所 | [座標と経路の値](geometry.md#契約) の `Rect` | `Rect.expand`、`Node.forbidden` | `RectTest`、`NodeTest` |
| 例外と文言 (非有限、負の幅・高さ・余白、2 点未満、null) | [座標と経路の値](geometry.md#エラーの種別と文言) | `Point`、`Rect`、`Polyline` | `RectTest` (`非有限値は拒否する`、`負の幅と高さと負の余白は拒否する`)、`PolylineTest`、`SegmentTest` |

### routing (利用者向け)

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| routing が何をし、何を他の層に委ねるか。AUTO / VIA / FIXED / 通過可能な図形 (`obstacle` が false の `Node`) の対応状況 (設計と実装の区別) | [配線 (routing) の概要](routing/overview.md#1-責務と境界)、[対応状況](routing/overview.md#14-対応状況) | `EdgeRouter`、`FixedRoute` | `LibavoidEdgeRouterTest` (`固定経路だけのグラフでもプロセスを起動しない`)、`LibavoidEdgeRouterViaIntegrationTest`、`LibavoidEdgeRouterPassableIntegrationTest` |
| routing を外部から呼び出すときに使うクラス・メソッド・型、最小の呼び出し例 | [配線 (routing) の概要](routing/overview.md#2-利用方法) (`最小の呼び出し例`、`公開型の索引`、`入出力の型の関係`)。[エンジン開発ガイド](../../../engine/README.md) の「VIA の実装 (12)」(成功・個別失敗・警告・全体失敗、ID の移行例) | `EdgeRouter`、`LibavoidEdgeRouter`、`RoutingRequest`、`RouteRequest`、`Endpoint`、`Node` (`obstacle`)、`RoutingResult`、`RouteResult`、`RouteWarning` | `LibavoidEdgeRouterIntegrationTest` (`対照ケース_ノードAとBだけ`、`注釈ありケース_余白込み矩形の内部を通らない`)、`LibavoidEdgeRouterViaIntegrationTest` |
| AUTO / VIA / FIXED の切り替えをどこでやるか、VIA の意味と契約 | [配線 (routing) の概要](routing/overview.md#31-配線方式の扱い) | `RouteRequest` (`viaPoints`)、`FixedRoute`、validation の `FixedEdge` | `RouteRequestTest`、`LibavoidEdgeRouterTest` (`固定経路だけのグラフでもプロセスを起動しない`)、`LibavoidEdgeRouterViaTest` (`VIAを扱わない実装はVIAの辺だけUNSUPPORTED_CONSTRAINTを返す_P10`) |
| 要求の組み立て方 (図形、辺、接続点の向き、固定経路)、ID のルール、入力時の例外 | [配線 (routing) の概要](routing/overview.md#3-入力仕様) | `RoutingRequest`、`RouteRequest`、`Endpoint`、`NodeId`、`EdgeId` | `RoutingRequestTest` (`重複するノードIDを拒否する`、`obstacleの真偽が違っても同じIDを拒否する`、`空白のIDとnullを拒否する`)、`EndpointTest` |
| 結果の受け取り方、経路の保証範囲 (期待してよいこと、保証なしのこと) | [配線 (routing) の概要](routing/overview.md#4-出力仕様) | `RoutingResult.Completed` / `Failed`、`RouteResult` | `RoutingResultTest` |
| エラーの種別と発生条件 (グラフ単位、辺単位)。`kind` で分岐し `reason` に依存しない | [配線 (routing) の概要](routing/overview.md#5-エラー仕様) | `RoutingFailureKind`、`RouteFailureKind` | `LibavoidEdgeRouterTest` (`ELKの例外はグラフ全体の失敗に分類して個別結果を返さない`)、`RoutingResultTest` |
| 実行環境、スレッド安全性、プロセス期限と `route()` の応答時間の関係、既知の制約 | [配線 (routing) の概要](routing/overview.md#6-実行特性と制約) | `LibavoidEdgeRouter` | `LibavoidEdgeRouterIntegrationTest` (`プロセス期限を過ぎるとTIMEOUTになる`、`同一入力を繰り返すと同じ経路になる`) |

### routing (開発者向け)

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| どの型がどの責務を担うか、内部の依存方向 | [配線 (routing) 開発者向け](routing/developer-guide.md#責務の一覧) | `RouteConstraints`、`EndpointValidator`、`ElkGraphMapper`、`RouteValidator`、`LibavoidFailureClassifier` | 各設計書の「契約」「処理」の行 |
| AUTO の処理の流れを最初から最後まで追う (フローチャート) | [配線 (routing) 開発者向け](routing/developer-guide.md#auto-の処理フロー)、[辺ごとの読み出しと検証](routing/developer-guide.md#辺ごとの読み出しと検証) | `LibavoidEdgeRouter.route`、`ViaRouting`、`LibavoidEdgeRouter.launch` | `LibavoidEdgeRouterTest`、`LibavoidEdgeRouterIntegrationTest` |
| 処理を変更するときに守る条件と、守らないと起きること | [配線 (routing) 開発者向け](routing/developer-guide.md#守る条件) | — | — |
| 変更した型に対してまず確認する試験 (変更対象 → 代表的な試験) | [配線 (routing) 開発者向け](routing/developer-guide.md#変更対象と確認する試験) | — | 表のとおり |
| どの場所でどのエラーを作るか、エラーの文言 | [配線 (routing) 開発者向け](routing/developer-guide.md#エラーの種別と文言)、[ELK Libavoid との接続](routing/libavoid.md#エラーの種別と文言)、[必須通過点 (VIA) の配線](routing/via.md#エラーの種別と文言) | `EndpointValidator`、`LibavoidFailureClassifier`、`RouteValidator`、`ViaPreflight`、`ViaRouting` | `EndpointValidatorTest`、`LibavoidFailureClassifierTest`、`LibavoidEdgeRouterTest`、`LibavoidEdgeRouterViaTest` |

### routing (VIA)

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| VIA の全体の流れ (起動前検査、展開、試行、復元・再検査、再探索、結果) と再探索の処理フロー | [必須通過点 (VIA) の配線](routing/via.md#処理) | `ViaRouting` | `LibavoidEdgeRouterViaTest`、`LibavoidEdgeRouterViaIntegrationTest` |
| どの必須点が起動前に拒否され、どれが配線後に判定されるか (決定5 の表)、理由は 1 辺 1 つでどの順で返るか | [必須通過点 (VIA) の配線](routing/via.md#契約)、[起動前検査](routing/via.md#起動前検査-viapreflightcheckviaroutingpreflight) | `ViaPreflight` | `ViaPreflightTest`、`LibavoidEdgeRouterViaTest` (P03・P04) |
| 座標が 6 桁で保つかの判定 (平行移動後に有効 6 桁で戻るか)。保てる刻み | [必須通過点 (VIA) の配線](routing/via.md#契約)、[ELK Libavoid との接続](routing/libavoid.md#エラーの種別と文言) | `CoordinatePrecision` | `CoordinatePrecisionTest` (机上の模擬)、`ViaPreflightTest` (`有効6桁で…`)、`LibavoidEdgeRouterViaTest` (`有効6桁で保持できない…`) |
| A-line (退化した線と対向ピン)、主軸規則、方向候補の列挙順とカーソルの契約 | [必須通過点 (VIA) の配線](routing/via.md#展開-viaplanbuildexpandthroughdirection)、[再探索](routing/via.md#再探索-viaroutingroutecandidatecursor) | `ViaDummy`、`ThroughDirection`、`CandidateCursor` | `ThroughDirectionTest`、`ViaPlanTest` (`展開はA_lineで…`)、`LibavoidEdgeRouterViaTest` (`試行2以降は最初の代替候補で起動し…`) |
| 内部 ID の発行と復元 (図形用と辺用の名前空間、別名 `~n`、対応表、理由に内部 ID を出さない) | [必須通過点 (VIA) の配線](routing/via.md#展開-viaplanbuildexpandthroughdirection)、[守る条件](routing/via.md#守る条件) | `IdIssuer`、`ViaPlan`、`GraphFailure` | `IdIssuerTest`、`ViaPlanTest`、`LibavoidEdgeRouterViaTest` (`未定義参照の辺だけ…`、`区間の応答欠落は…`、`区間の別名が連番を飛ばしても…`) |
| 区間の局所検査と連結後の検証の分け方、違反の分類 (グラフ全体か辺単位か) | [必須通過点 (VIA) の配線](routing/via.md#復元再検査-viaroutingrestore)、[ELK Libavoid との接続](routing/libavoid.md#launch-の処理順-プロトコル層) | `RouteValidator.validateSegment` / `validate`、`ElkGraphMapper.readRoute` | `LibavoidEdgeRouterViaTest` (P06)、`ElkGraphMapperTest` (`セクションが2つ以上あれば重複として読み取る`) |
| 通過順の判定 (区間の番号と進行位置、符号付きゼロ、許容値なし)、自己重複の分類 (正の長さの重複、点接触、交差、再訪) | 試験の期待値の由来は [エンジン開発ガイド](../../../engine/README.md) の「VIA の適用範囲の検証 (09a)」「VIA の試作の修正 (09b)」 | `ViaOrderChecker`、`SelfOverlapAnalyzer` | `ViaOrderCheckerTest`、`SelfOverlapAnalyzerTest` |
| 再探索の対象分類 (retryTargets / protectedEdges / excludedEdges)、退行、辺ごとの試行回数、最良試行の診断 (S1〜S6、R1〜R5) | [必須通過点 (VIA) の配線](routing/via.md#再探索-viaroutingroutecandidatecursor)、[エラーの種別と文言](routing/via.md#エラーの種別と文言) | `ViaRouting` | `LibavoidEdgeRouterViaTest` (`…_S1_Q8` 〜 `…_R5`、`試行2以降は…`) |
| 警告 (`RouteWarning`) の種類と文言、どの所見が警告でどれが失敗か | [必須通過点 (VIA) の配線](routing/via.md#エラーの種別と文言) | `RouteWarning`、`RouteWarningKind`、`SelfOverlapAnalyzer` | `RouteRequestTest` (`Routedは警告を持ち…`)、`LibavoidEdgeRouterViaTest` (P05) |
| 実プロセスでの VIA の経路 (四方向、複数点、帯の中、再訪の再探索、Q1・Q4・Q8、V12x の反復) | [エンジン開発ガイド](../../../engine/README.md) の「VIA の実装 (12)」 | `LibavoidEdgeRouter` | `LibavoidEdgeRouterViaIntegrationTest` |

### routing (公開契約)

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| 配線結果の件数・順序、グラフ全体と辺単位の 2 階層 | [配線の入出力と公開契約](routing/contract.md#結果-routingresultrouteresult) | `EdgeRouter`、`RoutingResult.Completed` / `Failed`、`RouteResult` | `RoutingResultTest`、`LibavoidEdgeRouterTest` (`結果は入力の辺の順序で1件ずつ返す`)、`LibavoidEdgeRouterIntegrationTest` (`エッジの入力順を入れ替えても辺ごとの経路は同じ`) |
| 失敗の種別の意味、どの実装がどの種別を返すか | [配線の入出力と公開契約](routing/contract.md#エラーの種別と文言) | `RoutingFailureKind`、`RouteFailureKind` | `RoutingResultTest` (`失敗の種別は発生単位で分かれている`)、`LibavoidFailureClassifierTest` |
| 入力例外・グラフ全体の失敗・辺単位の失敗の優先順 | [配線 (routing) の概要](routing/overview.md#5-エラー仕様) | `RoutingRequest`、`RoutingResult` | `RoutingRequestTest`、`LibavoidEdgeRouterTest` (`ELKの例外はグラフ全体の失敗に分類して個別結果を返さない`) |
| `RoutingRequest` の構築時検査 (重複、null、空白) | [配線の入出力と公開契約](routing/contract.md#要求-routingrequestrouterequest) | `RoutingRequest`、`RouteRequest`、`EdgeId`、`NodeId` | `RoutingRequestTest` |
| ID の名前空間 (図形と辺は別々、予約語なし)、内部 ID が利用者の ID と衝突するときの別名 | [配線の入出力と公開契約](routing/contract.md#要求-routingrequestrouterequest)、[備考](routing/contract.md#備考)、[必須通過点 (VIA) の配線](routing/via.md#展開-viaplanbuildexpandthroughdirection) | `Identifiers`、`Node.id`、`RouteConstraints.ForbiddenArea.diagnosticId()`、`IdIssuer` | `ViaPlanTest` (I01〜I04)、`IdIssuerTest`、`LibavoidEdgeRouterViaTest` (I06)。NBSP・ZWSP のみの ID は恒久の試験なし (本番コードで確認) |
| 図形 (`Node` 1 つ。通過可否 `obstacle` は要求ごとの判定結果)、本体と余白、禁止領域 | [配線の入出力と公開契約](routing/contract.md#図形-node) | `Node` | `NodeTest`、`RoutingRequestTest` (`図形は1つの型で通過可否はobstacleの真偽で区別できる`、`接続先の写像は全ノードを図形の入力順で持つ`) |
| 通過可否の true / false で何が変わり、何が変わらないか (禁止領域、VIA 必須点、FIXED の侵入警告、探索用バッファ。端点の検査は変わらない) | [経路の検証](routing/constraints.md#契約)、[必須通過点 (VIA) の配線](routing/via.md#座標・境界)、[FIXED の配線前検査](validation/fixed.md#契約)、[ELK Libavoid との接続](routing/libavoid.md#探索用バッファ-adr-0006-決定6adr-0007-決定5) | `Node.obstacle`、`RouteConstraints.forbiddenAreas`、`ElkGraphMapper.shapeBufferDistance` | `RouteConstraintsTest` (`同じ矩形をtrueからfalseに…`、`接続ノードがfalseでも…`)、`EndpointValidatorTest` (`falseのノードでも…`)、`LibavoidEdgeRouterTest` (`同じ矩形をtrueからfalseに切り替えると…`、`探索用バッファにはポートを持つtrueのノードの…`)、`ElkGraphMapperTest` (`余白20のfalseの図形を追加しても…`、`仮想要素は配線する辺の端点にだけ作り…`)、`ViaPreflightTest` (`同じ矩形をtrueからfalseに…`)、`LibavoidEdgeRouterViaTest` (`同じ矩形をtrueからfalseに…`)、`FixedRouteValidatorTest` (`同じ矩形をtrueからfalseに…`、`接続先がfalseでも…`)、`LibavoidEdgeRouterIntegrationTest` (`離れた図形の余白が探索用バッファと経路に与える影響を記録する`)、`LibavoidEdgeRouterPassableIntegrationTest` (`余白の大きなfalseでも仮想要素の迂回はバッファで決まる`) |
| 通過可能なノード (Pool・Lane など、`obstacle` が false) を接続先にする。本体は探索用の矩形に登録せず、使う接続点にだけ仮想要素 (`EndpointDummy`。東西は幅 0 × 高さ 1、南北は幅 1 × 高さ 0、指定側のピン 1 つ) を置く。同じ接続点の集約、向きの区別、内部 ID (`__end__…`、別名)、復元と検証は元の ID で行うこと。Pool の外周への接続と内部の横断 (VIA を含む) が同じグラフで成立すること、仮想要素の近くの迂回量、同じ接続点に戻る自己ループの実プロセスでの結果 | [ELK Libavoid との接続](routing/libavoid.md#接続点の仮想要素-endpointdummy)、[探索用バッファ](routing/libavoid.md#探索用バッファ-adr-0006-決定6adr-0007-決定5)、[守る条件](routing/libavoid.md#守る条件)、[配線 (routing) の概要](routing/overview.md#42-経路の保証範囲)、[6.3 既知の制約](routing/overview.md#63-既知の制約) | `EndpointDummy`、`ElkGraphMapper`、`ViaPlan`、`ThroughDirection.lineBody` | `ElkGraphMapperTest` (`通過可能なノードの本体はElkNodeにせず…`、`仮想要素の寸法とピンは接続点の向きで決まる_四方向`、`同じ接続点を共有する辺は1つの仮想要素と1つのピンを共有し…`、`仮想要素の内部IDは接続点から決まり…`)、`ViaPlanTest` (`通過可能なノードを指す配線する辺の接続点にだけ…`、`同じ接続点は1つの仮想要素にまとめ…`)、`LibavoidEdgeRouterTest` (`通過可能なノードを接続先にすると…`、`配線で接続点の仮想要素やそのポートが書き換えられていたら…`、`拒否した辺の接続点には仮想要素を作らず…`)、`LibavoidEdgeRouterPassableIntegrationTest` (`四方向の始点_…`、`四方向の終点_…`、`false同士_…`、`共通例P1_…`、`仮想要素の近くを通る別の辺の迂回量を記録する_…`、`同一ピンへの複数辺は…`、`自己ループ_別々の接続点と同じ接続点`、`同じ接続点に戻る自己ループはtrueのノードと同じく…`、`既存のVIA仮想要素との混在_…`、`trueが0件の要求_…`) |
| 接続点が本体の指定辺上にあるか、角の接続点 | [配線の入出力と公開契約](routing/contract.md#接続点-endpointnodeid) | `Endpoint.isOnEdge`、`Endpoint.matches` | `EndpointTest`、`EndpointValidatorTest` |
| 固定経路を配線に渡すときの型と位置付け | [配線の入出力と公開契約](routing/contract.md#固定経路-fixedroute) | `FixedRoute` | `LibavoidEdgeRouterTest` (`固定経路だけのグラフでもプロセスを起動しない`) |

### routing (検証と実装)

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| 出口規則・接続方向・禁止領域の判定規則 | [経路の検証](routing/constraints.md#判定の規則-adr-0006-決定4adr-0007-決定34adr-0008) | `RouteConstraints.check`、`Violations` | `RouteConstraintsTest` |
| 自己ループで境界への到達を要求する理由、余白の重なる直接接続 | [経路の検証](routing/constraints.md#自己ループと直接接続-ownareaallows)、[守る条件](routing/constraints.md#守る条件) | `RouteConstraints.exitSegments`、`ownAreaAllows` | `RouteConstraintsTest` (`自己ループが…`、`余白が重なった対向ポートの…`) |
| 有効な区間がない経路の扱い | [経路の検証](routing/constraints.md#契約) の `Violations` | `Violations.noEffectiveSegment` | `RouteConstraintsTest` (`有効な区間がない自己ループは…`)、`LibavoidEdgeRouterTest` (`同じポートに戻る自己ループの長さ0の応答はUNSATISFIABLE_CONSTRAINT`) |
| `Violations` が AUTO と FIXED でどうエラーに変わるか | [経路の検証](routing/constraints.md#エラーの種別と文言) | `RouteValidator.validate`、`DiagnosticCode` | `LibavoidEdgeRouterTest`、`FixedRouteValidatorTest` |
| 1 試行の処理順 (ELK への変換、`layout()`、プロセスの破棄、ノード不変の確認、応答の形式)。要求全体の進行は VIA の行へ | [ELK Libavoid との接続](routing/libavoid.md#launch-の処理順-プロトコル層) | `LibavoidEdgeRouter.launch`、`ViaRouting` | `LibavoidEdgeRouterTest`、`LibavoidEdgeRouterIntegrationTest` |
| 非直交の応答、端点の補正、区間の局所検査 | [ELK Libavoid との接続](routing/libavoid.md#経路の検証-routevalidator)、[守る条件](routing/libavoid.md#守る条件) | `RouteValidator.snapEndpoints` / `validate` / `validateSegment` | `LibavoidEdgeRouterTest` (`補正で元の非直交応答を隠さない`、`補正後に水平垂直でなくなる点列は成功として返さない`、`水平垂直でない経路はPROTOCOL_ERROR`)、`LibavoidEdgeRouterViaTest` (`区間の補正前の非直交は…`、`区間の補正後の非直交も…`) |
| ELK のグラフへの変換、平行移動、マイクロレイアウト | [ELK Libavoid との接続](routing/libavoid.md#elk-のグラフへの変換-elkgraphmapper) | `ElkGraphMapper`、`COORDINATE_OFFSET` | `ElkGraphMapperTest`、`LibavoidEdgeRouterIntegrationTest` (`原点を通る直線は迂回しない`)、`LibavoidEdgeRouterPassableIntegrationTest` (`false同士_PoolからLaneへ`、`true_false混在_…`。グラフの並び) |
| 探索用バッファ、余白とバッファの関係 | [ELK Libavoid との接続](routing/libavoid.md#探索用バッファ-adr-0006-決定6adr-0007-決定5) | `ElkGraphMapper.shapeBufferDistance` / `preExpansion`、`SEARCH_GAP` | `ElkGraphMapperTest` (`探索用バッファはポートを持つtrueのノードの最大余白に0_5を加えた値になる`)、`LibavoidEdgeRouterTest` (`探索用バッファにはポートを持つtrueのノードの最大余白に0_5を加えた値を明示する`)、`LibavoidEdgeRouterIntegrationTest` (`第三者の辺は余白4の帯を避けて…`、`離れた図形の余白が…`) |
| ELK の例外の分類 (期限切れと異常終了の区別)、エラーの文言 | [ELK Libavoid との接続](routing/libavoid.md#エラーの種別と文言) | `LibavoidFailureClassifier`、`EndpointValidator`、`RouteValidator` | `LibavoidFailureClassifierTest`、`EndpointValidatorTest`、`LibavoidEdgeRouterIntegrationTest` (`プロセス期限を過ぎるとTIMEOUTになる`) |
| OSGi 外での初期化、プロセスの起動と破棄 | [ELK Libavoid との接続](routing/libavoid.md#レイアウト呼び出し-elklayoutinvoker)、[公開面](routing/libavoid.md#libavoidedgerouter-の公開面) | `ElkLayoutInvoker.DEFAULT`、`LibavoidEdgeRouter.close` | `LibavoidEdgeRouterTest` (`ELK_Libavoidのクラスが依頼解決されている`、`プロセス期限は設定でき…`) |
| 再現性 (試行ごとに新規プロセス) | [ELK Libavoid との接続](routing/libavoid.md#libavoidedgerouter-の公開面) | `LibavoidEdgeRouter.route` / `launch` | `LibavoidEdgeRouterIntegrationTest` (`同一入力を繰り返すと同じ経路になる`、`同一JVMで同じ要求を10回配線すると…`)、`LibavoidEdgeRouterViaIntegrationTest` (`VIAを含む同じ要求を10回配線すると…`、`V12x_…`) |

### validation (FIXED)

| 作業・疑問 | 読む節 | 主要な型 | 確認する試験 |
|---|---|---|---|
| FIXED の検査の入力と結果 (`drawable`、`rejected`、警告だけの辺) | [FIXED の配線前検査](validation/fixed.md#結果) | `FixedRouteValidator.Request` / `Result`、`EdgeValidation` | `FixedRouteResultTest`、`FixedRouteValidatorTest` |
| エラーのコードと文言 (どの条件が ERROR でどれが WARNING か。6 コード。旧 `FIXED_END_NOT_CONNECTABLE` の削除の理由) | [FIXED の配線前検査](validation/fixed.md#エラーの種別と文言) | `DiagnosticCode`、`Severity` | `DiagnosticTest` (`現行6コードのうち…`)、`FixedRouteValidatorTest` (`F01_…` 〜 `F12_…`) |
| 辺 1 本の検査順、診断の並び | [FIXED の配線前検査](validation/fixed.md#辺-1-本の検査順-fixedroutevalidatorcheck) | `FixedRouteValidator.check` | `FixedRouteValidatorTest` (`正常_警告のみ_エラーの辺を混在させても順序と描画対象が定まる`、`入力不整合の辺があっても他の辺の検査は止まらない`) |
| 角の接続点と明示方向 (`effectiveSide`) | [FIXED の配線前検査](validation/fixed.md#端の解決と角の接続点-fixedendchecker) | `FixedEnd.effectiveSide`、`FixedEndChecker.resolveAndLocate` | `FixedRouteValidatorTest` (`A01_A07_…`、`四隅の角で…`、`FixedEnd_は明示方向と解決済みの辺が違っても生成を拒否せず…`) |
| 明示方向の矛盾の条件 (dx / dy の符号) | [FIXED の配線前検査](validation/fixed.md#明示方向の矛盾) | `FixedRouteValidator.outward`、`FixedEndChecker.checkDirection` | `FixedRouteValidatorTest` (`四方向で外向きは許容し…`、`斜めの外向きは…`、`終点だけが明示した方向と矛盾する…`) |
| 斜線を許容する出口の走査、自己ループ、再侵入 | [FIXED の配線前検査](validation/fixed.md#余白からの退出と侵入-fixedintrusionchecker) | `FixedIntrusionChecker.crossedIds` / `exitScan` | `FixedRouteValidatorTest` (`F10_…`、`抜けたあとの帯への再侵入を検出する`、`余白が重なる別ノード間の直進は…`) |
| 同一直線の許容値 1e-9 の意味と既知の誤判定 | [FIXED の配線前検査](validation/fixed.md#同一直線上の同方向-samedirection)、[備考](validation/fixed.md#備考) | `FixedRouteValidator.COLLINEARITY_TOLERANCE` / `sameDirection` | `FixedRouteCollinearityEvaluationTest`、`FixedRouteValidatorTest.同方向判定` |
| 診断の構造 (`end`、`subjectIds`) と表示文 | [FIXED の配線前検査](validation/fixed.md#診断) | `Diagnostic`、`EdgeEnd` | `DiagnosticTest`、`FixedRouteValidatorTest` (`Diagnostic_はnullと空白を拒否し…`) |
