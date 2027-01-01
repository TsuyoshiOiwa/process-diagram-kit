# 15g　FIXED を検査し、エラー時は配線前に停止する (結果書)

- 日付　2027-01-02
- 状態　完了 (application パッケージに公開型 3 つを新設。試験 1 クラスを新設。設計書を更新。ADR は作成も編集していない)
- 対象　`engine/src/main/java/io/github/tsuyoshioiwa/pdk/application/` (`FixedGate`、`FixedGateInput`、`FixedGateResult` を新設)、`engine/src/test/java/io/github/tsuyoshioiwa/pdk/application/FixedGateTest.java` (新設)、`docs/design/engine/application/` (開発者向けと概要を更新)、索引、横断の概要、`engine/README.md`
- 計画　[15g-fixed-gate.md](15g-fixed-gate.md)。全体は [14-15-implementation-plan.md](14-15-implementation-plan.md)。正本は [ADR-0020](../adr/0020-routing-node-policy.md) 決定3、[ADR-0021](../adr/0021-routing-execution-policy.md) 決定1 (4)、[ADR-0022](../adr/0022-application-policy.md) 決定2 の工程 4 と決定4、[ADR-0023](../adr/0023-diagnostic-policy.md) 決定1、[ADR-0009](../adr/0009-java-diagram-engine.md) 決定1・4・10・11、[ADR-0010](../adr/0010-java-diagram-engine.md) 決定1〜3
- 作業開始 SHA　`010af5e` (develop。15f 完了)

## 1. 基準

| 項目 | 値 | 根拠 |
|---|---|---|
| JDK / Maven | OpenJDK 21.0.2 (GraalVM CE)、Maven 3.9.9、WSL2 | `java -version`、`mvn -version` |
| 着手前の `mvn -f engine/pom.xml clean verify` | 746 件、失敗 0、エラー 0、スキップ 0 (約 39 秒) | 着手前に `/tmp/opencode/pdk-run-verify.sh /tmp/opencode/15g-baseline-verify.log` で実行 |
| 着手前の javadoc | 16 warnings。すべて validation (`Diagnostic` 2、`DiagnosticCode` 1、`FixedEdge` 1、`FixedEnd` 1、`FixedRouteValidator` 9、`Severity` 2)。application は 0 | 着手前の `mvn -f engine/pom.xml javadoc:javadoc` |
| 作業ツリー | `git status --short` は `?? .vscode/` だけ | 着手前の確認 |

## 2. 決めた入口の形と後続との切り分け

application に公開型 3 つを加えた。状態を持たず、外部ライブラリ・外部プロセス・ファイルを使わない。`EdgeRouter` も呼ばない (`FixedRouteValidator` だけを呼ぶ)。依存は layout (`RoutingPlan` の成分の `PlacedEdge`・`ConnectionPoint`、`EdgeSpec`)、routing (`EdgeId`、`NodeId`、`Endpoint`、`Node`)、validation (`FixedRouteValidator` (`Request`、`Result`、`EdgeValidation`)、`FixedEdge`、`FixedEnd`)、geometry (`Point`、`Polyline`、`Side`。経路の点列を持ち運ぶだけ)、既存の application の型 (`RoutingPlan`、`BuildDiagnostic`、`Diagnostics`、`Phase`、`Severity`) である。diagram の型には依存しない。

```java
public record FixedGateInput(String diagramId, RoutingPlan plan, List<EdgeSpec> edgeSpecs)
    // edgeSpecs は layout へ渡した辺の配置指定 (LayoutInput.edges()) と同じリスト。不変コピー。diagramId は空白でない

public static FixedGateResult FixedGate.check(FixedGateInput input)   // FixedGate (final、私有コンストラクタ)

public record FixedGateResult(List<BuildDiagnostic> diagnostics, Map<EdgeId, Polyline> routes)
    // diagnostics: FIXED_VALIDATION の診断。収集順 (整列は呼び出し側)。FIXED がなければ空
    // routes:      探索へ進めるときの FIXED の確定経路。辺 ID → 始点・折れ点・終点。辺 ID の辞書順。ERROR があれば空
    public boolean proceeds()   // diagnostics に ERROR がなければ true (診断から導く。独立したフラグではない)
```

**明示方向の有無の対応付け (指示で決めて報告するよう求められた点)。** `PlacedEdge` は両端の接続点 (配置で解決した向き `ConnectionPoint.side()`) と絶対点列を持つが、利用者が接続方向を明示したかどうかは持たない。対応付けは**ゲートの入力に持たせた**。`FixedGateInput.edgeSpecs` に layout へ渡した `EdgeSpec` のリスト (`LayoutInput.edges()`) をそのまま渡し、ゲートが辺 ID で引いて `sourceSide()` / `targetSide()` が null かどうかで明示の有無を決める。次の 3 案を比較した。

| 案 | 採否 | 理由 |
|---|---|---|
| ゲートの入力に `List<EdgeSpec>` を足す (採用) | 採用 | FIXED 検査だけが使う情報を配線計画 (`RoutingPlanInput` は z と余白だけで計画できる) に持ち込まない。`FixedEdge` の組み立て (経路は接続点から、`FixedEnd` は解決済みの向きと明示の有無) をゲートの責務にまとめられる。呼び出し側は `LayoutInput.edges()` を渡すだけ (15i は layout とゲートに同じリストを渡す)。diagram の実装後も `LayoutInput` へ変換した同じ `EdgeSpec` を使う |
| 配線計画の入力 (`RoutingPlanInput`) に `EdgeSpec` の写像を足し、`FixedGroup` に明示方向を持たせる | 見送り | 15f の入口 (「出現 ID → z」「出現 ID → 余白」「辺 ID → z」の 3 写像) を変えることになり、配線計画が使わない情報を計画の入力と結果に持たせることになる |
| 15i (ビルド処理) が `FixedEnd` や `FixedEdge` を作ってゲートに渡す | 見送り | ゲートが「配線計画から検査まで」を閉じなくなり、経路の組み立て (端点を二重に挿入しない) という本タスクの守る条件がビルド処理に分散する |

`EdgeSpec` を `LayoutInput` 全体や `Map<String, EdgeSpec>` ではなく `List<EdgeSpec>` で受け取ったのは、`LayoutInput.edges()` をそのまま渡せること、`EdgeSpec` が自分の `id()` を持つのでキーと値の ID が食い違う余地を作らないこと、重複する ID を呼び出し側の誤りとして拒否できることによる。

**Request の分け方。** `FixedRouteValidator.Request(diagramId, nodes, edges)` は `RoutingPlan.FixedGroup` (障害物集合) ごとに 1 つ作る。`nodes` は `FixedGroup.nodes()` (true の障害物と false の接続対象を配置結果の全出現分だけ持つ) をそのまま渡し、`edges` は `FixedGroup.edges()` の順 (辺 ID の辞書順) の `FixedEdge` にする。異なる集合の FIXED を 1 つの禁止領域表で検査しない (ADR-0020 決定3)。同じ集合の FIXED は 1 つの要求にまとまるので、validation の要求単位の準備 (禁止領域とノードの表) を使い回す。

**後続 (工程の接続) との切り分け。**

| 処理 | 担当 | 状況 |
|---|---|---|
| 解決済みモデルから `LayoutInput` (`EdgeSpec` を含む) を作る | ビルド処理 (後続)。diagram が未実装なので、試験データでは `PlacedEdge` と `EdgeSpec` を同じ引数から作る | 未実装。原本形式を模倣した公開モデルは増やしていない |
| 配線計画 (障害物集合と FIXED のグループ) | `RoutingPlanner` (15f) | 実装済み |
| `FixedGroup` と `EdgeSpec` から経路と `FixedEnd` を組み、集合ごとに `Request` を作って検査し、診断を変換し、ERROR なら探索へ進まない判断を返す | `FixedGate` (本タスク) | 実装済み |
| ゲートの結果を見て探索 (`EdgeRouter.route`) を呼ぶかどうかを決める制御、診断を最後に 1 回整列する制御 | ビルド処理 (後続) | 未実装。`FixedGate` は `proceeds()` を返すだけ |
| グループを `groups()` の順に `EdgeRouter.route` に渡し、結果と失敗を集約する | グループ実行の工程 (15h) | 未実装 |
| `FixedGateResult.routes()` (FIXED) と AUTO・VIA の配線結果を辺 ID でまとめ、辺ラベル配置に渡す | 工程の接続 (15i) | 未実装。`routes` は辺 ID → `Polyline` で渡せる形 |

## 3. 決めたこと

| 項目 | 決めた内容 | 根拠・備考 |
|---|---|---|
| 経路の組み立て | `PlacedEdge.points()` (折れ点だけ) の前後に接続点の位置を 1 回ずつ加えて「始点 → 折れ点 → 終点」にする。折れ点なしは 2 点。点は削除・並べ替え・補正しない (折れ点は配置結果の `Point` インスタンスそのまま) | ADR-0009 決定1・10、指示「端点を二重に挿入しない」 |
| `FixedEnd` | `Endpoint(NodeId(出現 ID), 接続点の位置, 接続点の向き)` は配置で解決した向きをそのまま。`EdgeSpec.sourceSide()` / `targetSide()` が非 null なら `FixedEnd.explicit(endpoint, side)`、null なら `FixedEnd.unspecified(endpoint)`。明示方向で `Endpoint` の辺を書き換えない | ADR-0010 決定1 (角の接続点では解決済みの辺と明示方向の両方を検査時に判定。`FixedEnd` は書き換えない) |
| 診断の収集 | すべてのグループを検査し終えてから `Diagnostics.fromValidation` で変換する (phase は `FIXED_VALIDATION`、重大度は引き継ぎ)。ERROR がある辺でも止めず、他の辺・他のグループも検査する | ADR-0022 決定4、ADR-0009 決定4、ADR-0023 決定1 |
| 診断の順序と整列 | 収集順はグループ (`plan.fixedGroups()` の順 = 最小辺 ID の辞書順) → 辺 ID の辞書順 → 検査の順。**整列はしない** (呼び出し側が集約の最後に `Diagnostics.sorted` を 1 回) | 15e の規則 (変換は整列せず、整列は最後に 1 回) に合わせた。収集順は入力の列挙順に依らないが表示順とは異なる (§6 の `複数の形式不成立…` で、同じ辺の ERROR のあとに WARNING が並び、空集合のグループの辺の診断がグループの後ろに来る例を確認) |
| ゲート | `proceeds()` は診断に ERROR がなければ `true`。独立したフラグとして持たない。ERROR があれば `routes` は空 (確定経路を公開しない) | ADR-0022 決定4、[application の概要](../design/engine/application/overview.md) 4.1 (ERROR が 1 件でもあれば確定経路を公開しない)。`BuildDiagnostic.isError()`、`FixedRouteValidator.Result.drawable()` と同じ考え方 (判定は診断から導く) |
| 経路の順序 | `routes` は辺 ID の辞書順に列挙 (`RoutingPlan.edgeObstacles` と同じ)。グループの並び (最小辺 ID 順) とは異なり得る (グループ [flow-000, flow-009] と [flow-005] なら経路は flow-000、flow-005、flow-009) | 辺 ID → 経路の写像として引くものなので辞書順で固定。`FixedGateResult` のコンストラクタで並べる |
| 素通り | FIXED がなければ診断は空、`routes` は空、`proceeds()` は `true`。FIXED だけの図で検査が成功すれば `routes` が全 FIXED の経路を持つ | ADR-0022 決定2 (自動配線の対象がなければ routing の呼び出しは不要) |
| 例外 (呼び出し側の誤り) | null → `NullPointerException`。空白の図 ID (FIXED がなくても) → `IllegalArgumentException` (入力の構築時)。FIXED の辺と同じ ID の `EdgeSpec` がない → `IllegalArgumentException` (`edge spec of FIXED edge flow-002 is missing`。未指定として補わない)。`EdgeSpec` の接続元・接続先・配線方式が配置結果の辺と違う → `IllegalArgumentException` (別の辺の明示方向を渡さない)。`EdgeSpec` の ID の重複、計画内の FIXED の辺 ID の重複 → `IllegalArgumentException` | 15f と同じ考え方 (解決済みモデルは全辺の指定を持つはず。配置結果の辺はその `EdgeSpec` から layout が作ったもの)。重複は `RoutingPlanner` が拒むので通常は起こらない |
| 図の内容 | 形式不成立、明示方向の矛盾、端点の不成立、禁止領域への侵入は例外にせず診断で返す (validation の `Diagnostic` を変換するだけ) | 指示「例外は呼び出し側の誤りだけ」 |
| パッケージ私有の `requests(FixedGateInput)` | グループごとの `Request` の組み立てを `check` から分け、パッケージ私有の静的メソッドにした。試験はこれで `Request` の `nodes` と `FixedEdge` を直接確認する | `FixedRouteValidator.firstEffective` など、パッケージ私有の静的メソッドを同じパッケージの試験が直接呼ぶ既存の做法に合わせた。公開 API は `check` だけ |
| 変更可否 | `FixedGateInput` は `edgeSpecs` の不変コピーを持つ。`FixedGateResult` は不変 (診断は `List.copyOf`、経路は変更不可の写像)。入力のリストも計画も変更しない。スレッド安全 | 15e・15f と同じ |
| 変えないもの | `FixedRouteValidator` の判定規則、斜線の許容、`DiagnosticCode` の 6 コードと重大度、validation の Javadoc。FIXED を AUTO に変換する処理、グループの外部起動はしない | 指示の対象外 |

`FIXED_ROUTE_ENDPOINT_MISMATCH` について。ゲートは固定経路を接続点から組み立てるので、始点・終点は常に接続点に一致し、このコードはゲート経由では発生しない。validation の判定は変えなかった (ゲートを介さない呼び出し側では意味が残る。折れ点に端点と同じ点を含む点列では重複点がそのまま保持され診断にならない。ADR-0009 決定1)。

## 4. 変更した契約

| 場所 | 変更 |
|---|---|
| 新規 3 公開型 (`FixedGate`、`FixedGateInput`、`FixedGateResult`) | §2・§3 のとおり。Javadoc に契約 (入力、明示方向の有無の対応付け、経路の組み立て、`FixedEnd`、要求の分け方、診断とゲート、結果の順序、例外、不変、スレッド安全性) を書いた |
| [application 開発者向け](../design/engine/application/developer-guide.md) | 冒頭、責務と境界 (依存方向の図に `FixedGate` と layout の `EdgeSpec`、validation の `FixedRouteValidator`・`FixedEdge`・`FixedEnd`、geometry の `Point`・`Polyline`・`Side` を追加)、責務の一覧 (3 行)、変更対象と確認する試験 (5 行)、契約 (「FIXED 検査のゲート」を新設)、処理 (「FIXED 検査のゲートの処理順」を新設。6 手順の表、フローチャート、共通例 P1 の flow-002)、守る条件 (9 条件を追加)、エラーの種別と文言 (`FixedGate.check` の例外の表)、備考 (明示方向の有無の対応付けをゲートの入力に持たせた判断、`FIXED_ROUTE_ENDPOINT_MISMATCH` がゲートからは発生しないこと、整列は呼び出し側、未確認)、関連資料 |
| [application の概要](../design/engine/application/overview.md) | 冒頭、1.4 対応状況 (1 行)、2.1 (FIXED 検査のゲートの呼び出し例を追加。探索グループの例に「ゲートを通ったあとに呼ぶ」旨を追記)、2.2 公開型の索引 (1 行を追加、2 行を更新)、2.3 の工程 4 の「現行」列、3.1 の明示方向の行、3.3 入力時の例外、4.1 (FIXED の分は `FixedGateResult.routes()`)、4.2 保証範囲 (3 行を更新、1 行を追加)、5.2 停止条件 (FIXED の 3 行を実装に合わせて、ゲートとビルド処理の担当を明記)、5.3 (ゲートの収集順)、6 スレッド安全性、7 備考 (明示方向の有無の供給源の行)、8 |
| [索引](../design/engine/README.md) | application (利用者向け) の冒頭と表 (1 行を更新、1 行を追加)、application (開発者向け) の表 (4 行を更新、3 行を追加) |
| [横断の概要](../design/engine/overview.md) | 冒頭、依存方向 (図の geometry の行、application の依存の文)、主題の一覧 (application の 2 行)、その他のパッケージの `application` |
| [エンジン開発ガイド](../../engine/README.md) | §2 の `application` の行、「座標と経路を求める」の 2 文、§6 の冒頭とクラス一覧の `application` の行、「実装済みの動作」(FIXED 検査のゲートの行)、「FIXED を検査し、エラー時は配線前に停止する (15g)」の節 (新設)、「未検証」(15g の行、15f の行と 08 の行の一部) |

routing・validation・layout・geometry の Java は変えていない。`validation/fixed.md` も変えていない。`pom.xml` も変えていない。

## 5. 実装の要点

**処理順 (`FixedGate.check`)。** (1) `edgeSpecs` を辺 ID で引ける表にする (重複は例外)。(2) `plan.fixedGroups()` を順に、各 `edges()` を順に見て、辺 ID の重複を拒み、辺 ID で `EdgeSpec` を引いて欠落と不整合を拒む。(3) 経路を「始点 → 折れ点 → 終点」に組み、両端を `FixedEnd` にして `FixedEdge` を作る。(4) グループごとに `Request(diagramId, group.nodes(), edges)` を作る (手順 2〜4 はパッケージ私有の `requests` にまとめてある)。(5) 各 `Request` を `FixedRouteValidator.validate` で検査し、診断を `Diagnostics.fromValidation` で変換して集め、`edgeValidations()` から経路を辺 ID で集める。(6) 集めた診断に ERROR があれば `routes` を空にして返す。なければ経路を返す (辺 ID の辞書順)。

**共通例 P1 の結果 (プロセスなし、`FixedGateTest`)。** 図形は 15f と同じ (Pool P [200, 100, 400, 300] (コンテナ、z = −100)、注釈 N [650, 100, 60, 20] (z = −15、端点にならない)、Task T [0, 200, 100, 60] と U [700, 200, 100, 60] (z = 0)、余白 4)。flow-002 (FIXED、z = −20) は T.EAST (100, 230) → 折れ点 (400, 180) → U.WEST (700, 230)、両端は未指定 (解決済みの EAST / WEST)。

| 項目 | 結果 |
|---|---|
| `Request` | 1 件。`diagramId` は D1。`nodes` は `FixedGroup.nodes()` と同じリスト・同じインスタンス (N = true、P = false、T = true、U = true。{N, T, U} の true の Node を持つ)。`edges` は flow-002 の 1 件 |
| `FixedEdge` | 経路は [(100, 230), (400, 180), (700, 230)] の 3 点 (折れ点の `Point` は配置結果のインスタンス)。`source` は `Endpoint(T, (100, 230), EAST)`・未指定、`target` は `Endpoint(U, (700, 230), WEST)`・未指定 |
| `FixedGateResult` | 診断なし。`routes` は {flow-002 → 3 点}。`proceeds()` は `true` |

## 6. 試験

新しい試験クラス 1 つ (プロセスを起動しない)。既存の試験は削除・無効化していない。期待値は手計算 (validation の F01・F04〜F07、ADR-0010 の A02・A05 相当、禁止領域の座標は `FixedRouteValidatorTest` の基準図と同じ) による。テストデータは `PlacedEdge` と `EdgeSpec` を同じ引数から作る補助型で、辺 ID での対応付けが常に保たれるようにした。

| 試験名 (`FixedGateTest`) | 受入 | 確認すること |
|---|---|---|
| `共通例P1_flow_002の要求はFixedGroupのNodeをそのまま使い_N_T_UがtrueでPがfalse` | 1 | `FixedGate.requests` が返す `Request` は 1 件。`nodes` は `FixedGroup.nodes()` と等しく要素は同じインスタンス。N = true、P = false、T = true、U = true (配線計画の {N, T, U} の true の Node) |
| `共通例P1_flow_002は診断なしでゲートが開き_折れ点の前後に接続点を一度ずつ加えた経路を返す` | 3 | 診断なし、`proceeds()`、`routes` は 3 点 (始点・折れ点・終点とも配置結果の `Point` インスタンス)。端点の二重挿入なし |
| `共通例P1_Nの本体を横切るflow_002はNの警告だけを出し_Pの内部を通っても警告にならない` | 1 | 経路 (100, 230) → (680, 110) → (680, 230) → (700, 230) は N の本体と P の内部を通る。警告 1 件 (対象 [flow-002, N])。P は false なので警告にならない。点列は変わらない |
| `共通例P1_接続元Tの余白の中で折れるflow_002はTの警告になる_端点の図形もtrueなら余白を検査する` | 1 | T の帯 (100 < x < 104) の中で折れると T の警告 1 件。U には西から真直ぐ入るので U は警告にならない |
| `異なるzのFIXED_2本が同じ図形の本体を横切ると_図形のzより下の辺だけに侵入警告が出る_警告の対象は辺だけ` | 1 | F06 相当。注釈 N1 (z = 0) の本体を横切る同じ点列の F1 (z = −1) と F2 (z = 1)。2 グループ ({A, B, N1} と空集合)。F1 だけが警告 [F1, N1]。z を入れ替えると F2 だけが警告 (対象の辺だけが変わる)。経路は同じ |
| `trueの図形の余白だけを横切るFIXEDは警告になり_通過可能な辺は同じ経路でも余白を検査しない` | 1 | F07 相当。注釈の余白 (108 < y < 112) だけを通る y = 110 の経路。z = −1 の辺は警告、z = 1 の辺は N1 が false なので余白を使わない |
| `通過可能なPoolを端点にするFIXEDはPoolの内部を通っても警告にならない_接続点の検査はfalseでも行う` | 1 | T.EAST → P.EAST (P は false)。P の内部を横切って警告なし、`routes` は 2 点。接続点を P の EAST 辺上から外す (x = 601) と `FIXED_END_OFF_EDGE` (ERROR)。`proceeds()` は false、`routes` は空 |
| `障害物がないFIXEDは空集合のグループで検査し_侵入の警告は出ない_端点と方向の検査は同じに行う` | 1 | z = 1 (全図形より前面) の FIXED。A の帯の中で折れても警告なし。明示方向との矛盾は ERROR のまま |
| `複数の形式不成立と明示方向の矛盾を_1辺で複数_複数の辺とグループで同時に収集する` | 2 | 5 辺 (F1: 方向 SOURCE + A の警告、F2: 自己ループで有効区間なし、F5: 終点だけ WEST を明示して上から入り方向 TARGET + B の警告、F6: 空集合のグループで方向 SOURCE、F7: 未知のノード Z + 方向 SOURCE の 1 辺 2 ERROR)。診断 8 件 (ERROR 6、WARNING 2) が収集順に並ぶ。`proceeds()` は false、`routes` は空。`Diagnostics.sorted` で ERROR が先になり、F7 は [F7] < [F7, Z] の順になる |
| `許される斜線と折れ点なしは診断なし_警告だけの辺は座標を変えずに経路として返す` | 2 | F01 相当の斜線と折れ点なし (2 点) は診断なし。F06 相当の辺は警告 1 件で `proceeds()` は true、`routes` に 2 点の元の点列 |
| `折れ点が複数ならその順序と数を保つ` | 2 | 折れ点 3 つ → 5 点。折れ点は指定の順序の同じインスタンス |
| `明示方向は解決済みの向きと区別して渡す_角では明示方向を優先する` | 2 | A の北東の角 (100, 80) を layout は EAST に解決し利用者は NORTH を明示。`endpoint.side()` は EAST のまま、`explicitDirection` は NORTH、`effectiveSide()` は NORTH。未指定の端は解決済みの辺。A02 相当 (NORTH へ出る) は診断なし、A05 相当 (東へ出る) は方向 SOURCE + A の警告 |
| `FIXEDがなければ素通りする_診断は0件でゲートが開き_経路は空` | 3 | P1 から flow-002 を除いた AUTO・VIA だけの図と辺なしの図。診断なし、`routes` は空、`proceeds()` は true |
| `FIXEDだけで成功すれば探索なしで全経路を後続に渡せる` | 3 | FIXED 3 本 (flow-002、flow-005、flow-009。グループは {N, T, U} と空集合の 2 つ、`groups` は空)。診断なし、`routes` は 3 辺を辺 ID 順に持つ |
| `経路は辺IDの辞書順に列挙し_診断はグループ順_辺ID順_検査順で集める_入力の順序に依らない` | 2、3 | グループ [flow-000, flow-009] と [flow-005]。診断は flow-000 の警告 [N, U] だけ (N の帯を dx = −10 で出られず、U の帯に上から入る)。`routes` は flow-000、flow-005、flow-009 (グループの並びではない)。入力を逆順にしても同じ結果 |
| `FIXEDの辺に対応する配置指定がなければ拒否する_未指定で補わない` | — | `edge spec of FIXED edge flow-002 is missing` |
| `配置指定が配置結果の辺と違えば拒否する_別の辺の明示方向を渡さない` | — | 接続先・配線方式・接続元の 3 種の不整合で例外。文言に両方の接続元・接続先と方式 |
| `FIXEDでない辺や配置結果にない辺の配置指定は無視する` | — | AUTO の指定と配置結果にない FIXED の指定を含めても結果は同じ |
| `重複する配置指定のIDと_計画内で重複するFIXEDの辺IDを拒否する` | — | `duplicate edge spec id: flow-002`、手で組んだ計画での `duplicate FIXED edge id in plan: flow-002` |
| `nullと空白を拒否する` | — | `check(null)`、`FixedGateInput` の null・空白、`FixedGateResult` の null 成分・要素・キー・値 |
| `入力は変更せず不変コピーを持ち_結果は不変で_経路は同じインスタンスを返す` | — | 入力のリストを後から空にしても影響しない。結果のリスト・写像は変更不可 |
| `経路の写像は辺IDの辞書順に並べる` | — | `HashMap` で渡しても "flow-10" < "flow-11" < "flow-9" |

受入試験 (指示書) との対応。

| 受入試験 | 試験 |
|---|---|
| 異なる z の FIXED 2本が同じ図形を横切る例で侵入警告の対象だけが変わる。false の端点と true の余白を検査する | `異なるzのFIXED_2本が…`、`trueの図形の余白だけを…`、`通過可能なPoolを端点にする…`、`共通例P1_Nの本体を横切る…`、`共通例P1_接続元Tの余白の中で折れる…`、`共通例P1_flow_002の要求は…` |
| 複数の形式不成立・明示方向矛盾を同時に収集する。許される斜線、折れ点なし、警告のみでの座標不変を確認する | `複数の形式不成立と明示方向の矛盾を…`、`許される斜線と折れ点なしは…`、`折れ点が複数なら…`、`明示方向は解決済みの向きと区別して渡す…` |
| FIXED なしでは素通りする。FIXED のみで成功すれば、探索せず全経路を後続に渡せる | `FIXEDがなければ素通りする…`、`FIXEDだけで成功すれば…` |

**変異の確認。** 追加試験が実装の誤りを検出できるか、本番コードを一時的に壊して `mvn -f engine/pom.xml clean test -Dtest=FixedGateTest` を実行し、確認後に元へ戻した (戻した後に `md5sum` で一致を確認)。各変異とも javac がコンパイルし (`Compiling 96 source files`)、少なくとも 1 つの試験が失敗した。最初の「配置指定と配置結果の辺の対応を検査しない」は括弧が合わずコンパイルできなかったので作り直した (無効な変異として数えない)。

| 変異 | 検出した試験 (主なもの) |
|---|---|
| 端点を二重に挿入する (始点を 2 回加える) | `共通例P1_flow_002は診断なしで…`、`折れ点が複数なら…`、`FIXEDだけで成功すれば…` など 8 件 |
| すべてのグループで最初のグループの `Node` を使う (単一の禁止領域表で検査するのと同じ) | `異なるzのFIXED_2本が…`、`trueの図形の余白だけを…`、`複数の形式不成立と…` |
| 明示方向で `Endpoint` の辺を書き換える | `明示方向は解決済みの向きと区別して渡す…` |
| 明示方向を無視して常に未指定にする | `明示方向は解決済みの向きと…`、`複数の形式不成立と…`、`障害物がないFIXEDは…` |
| ERROR があっても経路を返す | `複数の形式不成立と…`、`通過可能なPoolを端点にする…` |
| 診断を整列して返す | `複数の形式不成立と…` |
| 診断がなければ進める (警告でも止まる) | `trueの図形の余白だけを…`、`共通例P1_Nの本体を…`、`許される斜線と折れ点なしは…` など 6 件 |
| 接続先の明示方向に接続元のものを使う | `明示方向は解決済みの向きと…`、`複数の形式不成立と…` など 6 件 |
| true の `Node` だけを要求に渡す (false の接続対象を除く) | `共通例P1_flow_002の要求は…`、`通過可能なPoolを端点にする…` など 8 件 (失敗に加えて、取り除かれた P の `Node` を引く `NullPointerException` によるエラー 1 件) |
| 経路の写像を並べ替えない | `経路は辺IDの辞書順に…`、`経路の写像は辺IDの辞書順に並べる`、`FIXEDだけで成功すれば…` |
| 計画内の重複する FIXED の辺 ID を検査しない | `重複する配置指定のIDと…` |
| 配置指定の欠落を未指定として補う | `FIXEDの辺に対応する配置指定がなければ…`、`配置指定が配置結果の辺と違えば…` |
| 配置指定と配置結果の辺の対応 (接続元・接続先) を検査しない | `配置指定が配置結果の辺と違えば…` |

試験を書いている間に見つけて直した試験側の誤り (本番コードの不具合ではない)。(1) 折れ点なしの辺を「注釈ありの図」で警告なしと期待していたが、同じ点列の注釈を横切る辺と幾何が同じなので警告になる (図を注釈なしと注釈ありの 2 つに分けた)。(2) `Figure` 補助型の `plan()` を 2 回呼んで、別々の計画インスタンスの `Node` を `assertSame` で比べていた (計画を 1 回だけ作る)。(3) z = 1 の辺の障害物集合を {A, B} と期待していたが、図形が z = 0 なので A・B も通過可能で空集合が正しい (期待値を直した)。

## 7. 検証

リポジトリルートで実行した。

| コマンド | 結果 |
|---|---|
| `mvn -f engine/pom.xml clean test -DexcludedGroups=integration` | BUILD SUCCESS。javac でコンパイルし (本番 96、試験 51 ファイル)、672 件、失敗 0、エラー 0、スキップ 0 (着手前 650 から +22。`FixedGateTest` 22) |
| `mvn -f engine/pom.xml clean verify` (`/tmp/opencode/pdk-run-verify.sh /tmp/opencode/15g-final-verify.log`) | BUILD SUCCESS。768 件、失敗 0、エラー 0、スキップ 0 (着手前 746 から +22。`surefire-reports` の `tests` 属性の合計と一致)。結合試験クラスは `LibavoidEdgeRouterIntegrationTest` 21、`LibavoidEdgeRouterPassableIntegrationTest` 20、`LibavoidEdgeRouterViaIntegrationTest` 13、`ViaFeasibilitySpikeTest` 15、`ViaVerificationSpikeTest` 8、`ViaMixedSpikeTest` 19 (計 96。変わらない) |
| `mvn -f engine/pom.xml javadoc:javadoc` | BUILD SUCCESS。16 warnings (着手前と同じ。すべて validation)。application パッケージは 0 件 (新規 3 型を含む。`FixedGate.html`、`FixedGateInput.html`、`FixedGateResult.html` が生成される) |
| `git diff --check` | 指摘なし |
| `git status --short` | §8 のとおり。`.vscode/` は最初から未追跡のままで触れていない。`docs/plans/14-15-progress.md`、`docs/adr/` には触れていない |
| 設計書のタスク番号 | `grep -n -E '14a\|15[a-j]' docs/design/engine/application/*.md docs/design/engine/README.md docs/design/engine/overview.md \| grep -v -E 'contracts-result\|diagnostics-result\|routing-plan-result\|implementation-plan\|fixed-gate-result'` は 0 件 (結果書へのリンク `fixed-gate-result` を除外に加えた) |
| 相対リンクの実在 | 変更した 6 文書 (設計書 4、開発ガイド、結果書) の相対リンク (ファイルと、見出しから生成した slug によるアンカー) をスクリプトで確認。新規に追加したリンクとアンカー (`#fixed-検査のゲート`、`#fixed-検査のゲートの処理順`、`#52-停止条件` など) に欠落なし。既存の索引の `routing/via.md#座標・境界` (見出しアンカーの「・」の有無。15j の同期対象) はスクリプトでは照合できなかったが、本次は触れていない |
| `mvn -f engine/pom.xml test -Dgroups=integration` | 単独では実行していない (`clean verify` に含まれる 6 クラス 96 件を確認) |

着手前の基準の取得に `bash /tmp/opencode/pdk-run-verify.sh /tmp/opencode/15g-baseline-verify.log` (746 件) と `mvn -f engine/pom.xml javadoc:javadoc` (16 warnings) を実行した。変異の確認 (`/tmp/opencode/15g-mutation.sh`) はすべて `clean test` で実行し、ログで javac のコンパイルを確認した。

## 8. 変更ファイル一覧

`git status --short` の見込み。

| 種類 | ファイル |
|---|---|
| 本番 (新規) | `engine/src/main/java/io/github/tsuyoshioiwa/pdk/application/FixedGate.java`、`FixedGateInput.java`、`FixedGateResult.java` |
| 試験 (新規) | `engine/src/test/java/io/github/tsuyoshioiwa/pdk/application/FixedGateTest.java` |
| 設計書 (変更) | `docs/design/engine/application/developer-guide.md`、`docs/design/engine/application/overview.md`、`docs/design/engine/README.md` (索引)、`docs/design/engine/overview.md` (横断) |
| 開発ガイド (変更) | `engine/README.md` |
| 結果書 (新規) | `docs/plans/15g-fixed-gate-result.md` (本書) |

指示の対象外だが変更した箇所は横断の `docs/design/engine/overview.md` だけである。「FIXED 検査の呼び出しは未実装」という文言が実装と合わなくなったため、冒頭、依存方向の application の文 (layout の `EdgeSpec`、validation の `FixedRouteValidator` 等を追加)、主題の一覧の application の 2 行、その他のパッケージの `application` の 1 行を更新した。`validation/fixed.md` は変えていない (validation の Java を変えていないため)。

## 9. 未検証事項

- ゲートはプロセスなしの試験だけで確認した。ゲートで止まったときに外部プロセスの起動回数が 0 であることは、ゲート自身が探索を呼ばないこと (`FixedGate` は `EdgeRouter` を参照しない) から従うが、「`proceeds()` が `false` のときビルド処理が探索を呼ばない」制御は未実装なので、起動回数 0 の統合試験は 15i で確認する。
- `FixedGateResult.routes()` と AUTO・VIA の配線結果 (`RoutingResult.Completed`) を辺 ID でまとめる結合、ゲートの診断を他工程の診断と併せて `Diagnostics.sorted` で整列した見え方、実図での見え方は未確認。
- `EdgeSpec` が明示方向の有無の正本になる。diagram が解決済みモデルから `LayoutInput` を作るとき、利用者の明示を `sourceSide` / `targetSide` に渡し、未指定を null にする必要がある (型の既定で向きが決まる場合を明示扱いにするかは diagram・registry の設計)。diagram は未着手。
- ゲートは `RoutingPlan.fixedGroups()` の `PlacedEdge` の配線方式が FIXED であること、`edgeIds()` と `edges()` の一致を検査しない (`RoutingPlanner` の結果は常に一致する。手で組んだ計画でのみ起こり得る)。
- `FIXED_ROUTE_ENDPOINT_MISMATCH` がゲート経由で発生しないことは試験で確認していない (発生させられないため)。ゲートを介さない validation の試験 (F12) が従来どおり成功することだけを確認した。
- `mvn -f engine/pom.xml test -Dgroups=integration` の単独実行、別 JDK・別 OS での実行はしていない。
- 言語サーバーが `target/classes` に書き込む環境での `clean` なしの試験実行は当てにならない (15f の指摘と同じ)。最終検証は `clean` 付きで実施した。

## 10. 既存の文書やコードで見つかった矛盾

- [application の概要](../design/engine/application/overview.md) 2.1 の配線計画の呼び出し例は、`plan.groups()` を `router.route` に渡すループのあとに `fixedGroups()` を挙げており、探索を FIXED 検査より前に呼ぶ形に読めた (順序の指定はなかった)。ADR-0022 決定4 は FIXED 検査を終えてから探索するので、ループのコメントに「FIXED 検査のゲートを通ったあとに呼ぶ」と追記し、ゲートの例を直後に置いた。
- `application/overview.md` 1.4 は「FIXED の検査への渡し方と停止: なし (…検査の呼び出し、`FixedEnd` の組み立て、停止はなし)」、2.3 の工程 4 の「現行」列は「`FixedEnd` の組み立て、検査の呼び出しと停止は application 未実装」、索引と横断の概要は「FIXED 検査の呼び出し … は未実装」としていたが、実装に合わせて更新した (§4)。
- [15f の結果書](15f-routing-plan-result.md) §9 と `engine/README.md` の「未検証」は「`FixedGroup` から `FixedRouteValidator.Request` を組んで検査する処理は未実施」としていた。本タスクで実装したので、`engine/README.md` の 15f の行だけを更新した (結果書は完了時点の記録なので変えていない)。
- `engine/README.md` の「未検証」(08 の項) に「diagram の RoutingSpec から `FixedEnd` を作る処理 … は application が未実装」とあった。`EdgeSpec` から `FixedEnd` を作る処理は本タスクで実装したので、diagram が `EdgeSpec` を作る処理が未着手であることを分けて書き直した。
- [FIXED の配線前検査](../design/engine/validation/fixed.md) の備考「diagram の RoutingSpec から `FixedEnd` を作る処理 (明示の有無、…) は application の責務で、この設計書の範囲外」は、責務の記述としては正しいが、実装済みである旨 (application のゲートが `EdgeSpec` から作る) への案内がない。validation の Java を変えていないので本タスクでは触れていない (15j 手順4 の同期候補)。
- ADR-0009 決定10「`Result(drawable, diagnostics)` を受け取る。`drawable` は入力と同じ `FixedEdge` のインスタンス」は ADR-0010 決定3 で `EdgeValidation` が集計元に改訂されており、ゲートは `edgeValidations()` から経路を取る (ADR-0010 に従っている。矛盾ではないが、ADR-0009 の文言だけを読むと `drawable()` を使うと思われる)。
- ADR-0022 決定4 の「FIXED の形式や明示方向にエラーがある → FIXED 検査を終えて停止する」の「停止」は、採択済みの ADR ではビルド処理の制御として書かれている。ゲートは `proceeds()` で「進めない」ことを返すだけにし、制御はビルド処理 (未実装) に残した (§11)。

## 11. developer 担当への引継ぎ事項 (ADR)

| 項目 | 内容 | 判断の請求 |
|---|---|---|
| 明示方向の有無の対応付けをゲートの入力に持たせた | `RoutingPlanInput` (z と余白の 3 写像) は変えず、`FixedGateInput.edgeSpecs` (`LayoutInput.edges()` と同じ `List<EdgeSpec>`) を辺 ID で引く形にした。ADR-0022 決定1 (application が解決済みモデルと各工程の結果を出現 ID・辺 ID で対応付け、各パッケージの入力に変換する) の範囲内と判断し、ADR は不要と考える | なし (記録のみ)。diagram の設計で「明示方向の有無は `EdgeSpec.sourceSide` / `targetSide` の null で表す」ことを契約に明記するか |
| ゲートの結果 | ERROR があれば `routes` を空にする (確定経路を公開しない)。`proceeds()` は診断から導く。[application の概要] 4.1 と ADR-0022 決定4 から導ける | なし |
| `FIXED_ROUTE_ENDPOINT_MISMATCH` がゲート経由で発生しない | 経路を接続点から組むため。validation の判定とコードは変えない (ADR-0010 決定4「コード名は変えない」) | なし (記録のみ)。コードを残すかどうかは validation の設計で判断 |
| ゲートの診断は整列しない | 15e の規則 (変換は整列せず、整列は集約の最後に 1 回) に合わせた。収集順 (グループ → 辺 ID → 検査の順) は ADR-0023 決定2 の実行順と整合 | ADR-0023 決定4 に「工程内の収集順は規定しない (表示順だけ規定)」と明記されているので、記録は不要と考える |
| ゲートの入力時の例外 | `EdgeSpec` の欠落・不整合、重複を `IllegalArgumentException` にした (15f の z・余白の欠落と同じ考え方) | 15f の引継ぎ事項 (z・余白の欠落を ADR-0022 決定1 に明記するか) に含めるか |

## 12. 関連資料

- [15g-fixed-gate.md](15g-fixed-gate.md) (指示書)、[14-15-implementation-plan.md](14-15-implementation-plan.md) (全体計画、共通例 P1)、[15f-routing-plan-result.md](15f-routing-plan-result.md) (前のタスク。`RoutingPlan` と `FixedGroup`)、[15e-diagnostics-result.md](15e-diagnostics-result.md) (`Diagnostics.fromValidation`)。
- [ADR-0009](../adr/0009-java-diagram-engine.md) 決定1・4・10・11、[ADR-0010](../adr/0010-java-diagram-engine.md) 決定1〜4 と「適用条件」、[ADR-0020](../adr/0020-routing-node-policy.md) 決定3、[ADR-0021](../adr/0021-routing-execution-policy.md) 決定1、[ADR-0022](../adr/0022-application-policy.md) 決定1・2・4、[ADR-0023](../adr/0023-diagnostic-policy.md) 決定1・2。
- [application 開発者向け](../design/engine/application/developer-guide.md)、[application の概要](../design/engine/application/overview.md)、[FIXED の配線前検査](../design/engine/validation/fixed.md)、[配線の入出力と公開契約](../design/engine/routing/contract.md)、[エンジン開発ガイド](../../engine/README.md) の「FIXED を検査し、エラー時は配線前に停止する (15g)」と「未検証」。
