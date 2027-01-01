# 15f　辺ごとの障害物判定と配線グループを組み立てる (結果書)

- 日付　2027-01-02 (着手は 2027-01-01)
- 状態　完了 (application パッケージに公開型 3 つを新設。試験 1 クラスを新設。設計書を更新。ADR は作成も編集もしていない)
- 対象　`engine/src/main/java/io/github/tsuyoshioiwa/pdk/application/` (`RoutingPlanner`、`RoutingPlanInput`、`RoutingPlan` を新設)、`engine/src/test/java/io/github/tsuyoshioiwa/pdk/application/RoutingPlannerTest.java` (新設)、`docs/design/engine/application/` (開発者向けと概要を更新)、索引、横断の概要、`docs/design/engine/layout/` の 2 文書、`engine/README.md`
- 計画　[15f-routing-plan.md](15f-routing-plan.md)。全体は [14-15-implementation-plan.md](14-15-implementation-plan.md)。正本は [ADR-0018](../adr/0018-obstacle-policy.md) 決定1・2、[ADR-0019](../adr/0019-label-placement-policy.md) 決定1、[ADR-0020](../adr/0020-routing-node-policy.md) 決定1〜3、[ADR-0021](../adr/0021-routing-execution-policy.md) 決定1、[ADR-0022](../adr/0022-application-policy.md) 決定1・2・4、[ADR-0023](../adr/0023-diagnostic-policy.md) 決定2
- 作業開始 SHA　`b0457bd` (develop。15b・15c 完了)

## 1. 基準

| 項目 | 値 | 根拠 |
|---|---|---|
| JDK / Maven | OpenJDK 21.0.2 (GraalVM CE)、Maven 3.9.9、WSL2 | `java -version`、`mvn -version` |
| 着手前の `mvn -f engine/pom.xml clean verify` | 723 件、失敗 0、エラー 0、スキップ 0 (約 33 秒) | 着手前に `/tmp/opencode/pdk-run-verify.sh /tmp/opencode/15f-baseline-verify.log` で実行 |
| 着手前の javadoc | 16 warnings。すべて validation (`Diagnostic` 2、`DiagnosticCode` 1、`FixedEdge` 1、`FixedEnd` 1、`FixedRouteValidator` 9、`Severity` 2)。application は 0 | 着手前の `mvn -f engine/pom.xml javadoc:javadoc` |
| 作業ツリー | `git status --short` は `?? .vscode/` だけ | 着手前の確認 |

## 2. 決めた入口の形と後続との切り分け

application に公開型 3 つを加えた。状態を持たず、外部ライブラリ・外部プロセス・ファイルを使わない。`EdgeRouter` も `FixedRouteValidator` も呼ばない (呼び出すのは後続の工程)。依存は layout (`LayoutResult` とその成分)、routing (`EdgeId`、`NodeId`、`Node`、`Endpoint`、`RouteRequest`、`RoutingRequest`)、geometry (`Rect`。本体の矩形を持ち運ぶだけ)、既存の診断型だけである。diagram の型には依存しない。

```java
public record RoutingPlanInput(
        LayoutResult layout,
        Map<String, Integer> shapeZ,        // 出現 ID → z (コンテナと図形で 1 つの名前空間)
        Map<String, Double> shapeMargin,    // 出現 ID → 余白
        Map<String, Integer> edgeZ)         // 辺 ID → z (FIXED を含む全辺)

public static RoutingPlan plan(RoutingPlanInput input)   // RoutingPlanner (final、私有コンストラクタ)

public record RoutingPlan(
        Map<EdgeId, Set<String>> edgeObstacles,           // 辺 ID → 障害物の出現 ID 集合。FIXED を含む全辺
        List<RoutingGroup> groups,                        // AUTO・VIA の探索グループ (最小辺 ID の辞書順)
        List<FixedGroup> fixedGroups)                     // FIXED のグループ (同じく最小辺 ID の辞書順)
    public record RoutingGroup(List<EdgeId> edgeIds, Set<String> obstacleIds, RoutingRequest request)
        // request = RoutingRequest(nodes, edges, 空の fixedRoutes)。nodes() は request().nodes() と同じ
    public record FixedGroup(List<EdgeId> edgeIds, List<PlacedEdge> edges, Set<String> obstacleIds, List<Node> nodes)
```

**入口の形 (指示の「例」を採用)。** 本タスクは `LayoutResult` と「出現 ID → z」「出現 ID → 余白」「辺 ID → z」の 3 つの写像を受け取る。z と余白を `LayoutResult` に複製しない (ADR-0022 決定1)。写像は `RoutingPlanInput` の構築時に不変コピーを持つ。

**後続 (工程の接続) との切り分け。**

| 処理 | 担当 | 状況 |
|---|---|---|
| 解決済みモデルから 3 つの写像を組み立てる (出現 ID ごとの z と余白、辺 ID ごとの z を取り出す) | ビルド処理 (後続)。diagram が未実装なので、試験データでは解決済み相当の値を直接書く | 未実装。原本形式を模倣した公開モデルは増やしていない |
| `LayoutInput` への変換と `LayoutEngine` の呼び出し、配置診断で止める判断 | ビルド処理 (後続) | 未実装。`RoutingPlanner` は診断つきの配置結果を例外で拒むことで呼び出し順の誤りを顕在化させるだけ |
| 辺ごとの障害物判定、AUTO・VIA のグループ化、`Node` と `RouteRequest` の組立、FIXED のグループ化、順序の確定 | `RoutingPlanner` | 実装済み (本タスク) |
| `FixedGroup` から `FixedEdge` (`FixedEnd` の明示方向を解決済みモデルから辺 ID で引く) を組み立て、集合ごとに `FixedRouteValidator.Request` を作って検査する | FIXED 検査の工程 (次のタスク) | 未実装。`FixedGroup.nodes()` を `Request.nodes` に、`edges()` の `PlacedEdge` から経路と両端を作れる |
| グループを `groups()` の順に `EdgeRouter.route` に渡し、結果と失敗を集約する | グループ実行の工程 | 未実装。`RoutingGroup.request()` をそのまま渡せる。辺 ID の列は `edgeIds()` (`Diagnostics.fromRoutingFailure` の `requestEdgeIds` に使える) |
| 辺ラベル配置に渡す確定経路と文字条件 | 辺ラベル配置の工程 | 未実装。`RoutingPlan` はラベル条件を持たない (解決済みモデルから辺 ID で引く) |

明示方向とラベル条件を `RoutingPlanInput` に含めなかった。配線計画はそれらを使わず、FIXED 検査と辺ラベル配置が解決済みモデルから辺 ID で引く形にすれば、配線計画の入力は z と余白だけで済む。

## 3. 決めたこと

| 項目 | 決めた内容 | 根拠・備考 |
|---|---|---|
| z の欠落 | `IllegalArgumentException` (文言に ID。`z of shape T is missing`、`z of edge flow-003 is missing`)。0 で補わない。FIXED の z も検査に要るので必須。端点にならない出現も、辺がなくても欠けていれば拒否する | 指示「取得できない z を 0 で補わない」。例外にした理由は §11。診断にしなかったのは application が診断文言を作らないため (ADR-0023 決定1) と、解決済みモデルは全出現の z を持つはずであること (ADR-0016 決定4) |
| 余白の欠落・不正 | 欠落は `IllegalArgumentException` (`margin of shape N is missing`)。既定値で補わない。値は `Node.margin` と同じ規則 (有限で 0 以上) を `RoutingPlanner` でも検査し、違えば `IllegalArgumentException` (`margin of shape U must be finite and non-negative but was NaN`)。グループが 0 件 (辺なし) でも全出現を調べる | 14a の結果書 §5.2 の #4 の推奨案 (解決済みモデルの属性 → `Node.margin`)。型の既定値の策定は対象外で、試験データでは 4 を仮置きした。文言に ID を入れるため `Node` の検査の前に同じ規則で検査する |
| 配置結果にない ID の写像のエントリ | 無視する (例外にしない) | 14a §5.2 の #1「15f は `LayoutResult` に残った出現だけを `Node` にする」。配置で不成立だった要素の分が残っていても影響しない |
| 配置結果に診断が残っている入力 | `IllegalArgumentException` (`layout has 1 diagnostics; stop before planning routing: UNKNOWN_SHAPE　[flow-003]　…`。先頭 3 件の `display()`) | ADR-0022 決定4「欠けた図形を使う配線検査は行わない」。止まる判断自体はビルド処理の責務 (未実装) |
| 重複する ID | 出現 ID (コンテナと図形を合わせた名前空間) と辺 ID の重複を `IllegalArgumentException` で拒否 (`duplicate shape id: T`、`duplicate edge id: flow-003`) | `LayoutResult` は一意性を検査しない。通常は layout が `DUPLICATE_ID` で除くため起こらない |
| 端点にならない false の出現 | **各グループの `nodes` に含める。**配置結果の全出現 (コンテナと図形) を出現 ID の辞書順に並べ、`obstacle` だけをグループの集合で決める | 指示「含めても使われない。決めて報告する」。routing は端点にならない false の `Node` の本体も余白も使わない (ADR-0020「影響と検証事項」、`ElkGraphMapper` の実装) ので結果は同じ。除外すると「そのグループのどの辺の端点か」をグループごとに判定し、グループごとに `nodes` の集合が変わる。入れる方は判定が一つで、`nodes` の並び・本体・余白がグループ間で同じになる |
| グループごとの `Node` | グループごとに新しい `Node` インスタンスを作る (同じ出現でも `obstacle` がグループ間で違い得るため使い回さない)。本体は `PlacedContainer.bounds()` / `PlacedShape.bounds()` そのまま、余白は `shapeMargin` の値そのまま (加算しない) | ADR-0020 決定3、ADR-0017 決定5。試験で 12 個 (4 出現 × 3 グループ) がすべて別インスタンスであることを確認 |
| ラベル、辺 | `nodes` に入れない。`PlacedShape.label()` は参照しない | ADR-0019 決定1、ADR-0020 決定2 |
| FIXED | AUTO・VIA と同じ規則で障害物集合を求め、集合ごとに `FixedGroup` にまとめて最小辺 ID の辞書順に並べる。探索グループの `edges` にも `fixedRoutes` にも `nodes` にも入れない (`RoutingRequest` の `fixedRoutes` は常に空) | ADR-0020 決定2・3、ADR-0021 決定1、ADR-0022 決定2。`FixedGroup` 単位に `FixedRouteValidator.Request` を作れば「異なる集合を単一の禁止領域表で検査しない」が保たれる (次のタスクの指示) |
| グループ化のキー | 障害物出現 ID の辞書順リスト (集合としての完全一致)。z の値・端点・件数は使わない。空集合 (障害物なし) も 1 グループ | ADR-0021 決定1、ADR-0023 決定2 |
| 順序 | グループ内は辺 ID の辞書順、グループ間は最小辺 ID (= `edgeIds` の先頭) の辞書順。出現は ID の辞書順。`edgeObstacles` は辺 ID の辞書順に列挙され、集合の列挙順は出現 ID の辞書順 (`LinkedHashSet` を複製した変更不可の集合。`Set.copyOf` は列挙順を保証しないので使わない)。辞書順は `String.compareTo` | ADR-0023 決定2。入力の列挙順 (リストの並び、写像の格納順) に依存しないことを試験で確認 |
| グループ専用の ID | 設けない。グループは `edgeIds` の先頭で識別する | ADR-0023 決定2 |
| 変更可否 | 返す型はすべて不変。リストと写像は新しい不変のインスタンスで、入力のリストや写像と同じインスタンスを返さない (不変のレコードである要素は同じインスタンスを参照する)。入力のリストも写像も変更しない | 指示「返す型は変更不能で、入力のリストを変更・共有しない」 |
| `ConnectionPoint` と VIA の点列 | `Endpoint(new NodeId(出現 ID), point(), side())` として位置と方向をそのまま、`PlacedEdge.points()` を `RouteRequest.viaPoints` に順序そのまま渡す。丸め・並べ替え・削除をしない | 指示「位置と方向、VIA の絶対点列と順序を維持する」 |
| geometry への依存 | `Rect` を `RoutingPlanner` の私有レコードで使う (本体の矩形を持ち運ぶだけ)。計算はしない | 15e 時点の「geometry は直接には使わず」を見直した (§10) |

集合の件数についての観察。現行の規則では集合は「z が辺の z より大きい出現」なので、2 つの辺の集合は互いに包含関係にあり、件数が等しければ集合も等しい。このため「件数でグループ化する」実装も現行の入力では同じ結果になるが、ADR-0021 決定1は完全一致を求めており、辺ごとの例外などで包含関係が崩れても壊れないよう集合そのものをキーにした (件数だけが同じで集合が違う例は現行規則では作れないので、その変異は試験で検出できない)。

## 4. 変更した契約

| 場所 | 変更 |
|---|---|
| 新規 3 公開型 (`RoutingPlanInput`、`RoutingPlanner`、`RoutingPlan` と入れ子の `RoutingGroup`、`FixedGroup`) | §2・§3 のとおり。Javadoc に契約 (入力、z・余白の欠落、順序、変更可否、FIXED の扱い、`nodes` の規則、例外、スレッド安全性) を書いた |
| [application 開発者向け](../design/engine/application/developer-guide.md) | 冒頭、責務と境界 (依存方向の図に `RoutingPlanner` と layout の配置結果、routing の要求の型、geometry の `Rect` を追加)、責務の一覧 (3 行)、変更対象と確認する試験 (6 行)、契約 (「配線計画の入力」「配線計画の結果と順序」を新設。`nodes` の規則の表)、処理 (「障害物判定とグループ化の処理順」を新設。7 手順の表、フローチャート、共通例 P1 の表)、守る条件 (12 条件を追加)、エラーの種別と文言 (例外の表)、備考 (z・余白の欠落を例外にした判断、端点にならない出現を入れる判断、診断つき配置結果の拒否、余白の既定値、集合の件数、未確認)、関連資料 |
| [application の概要](../design/engine/application/overview.md) | 冒頭、1.4 対応状況 (3 行)、2.1 (配線計画の呼び出し例)、2.2 公開型の索引 (2 行を更新、1 行を追加)、2.3 の工程 4・5 の「現行」列、3.1 の z と余白の行、3.2 の辺 ID の順序、3.3 入力時の例外、4.2 保証範囲 (3 行を更新、1 行を追加)、5.3、6 スレッド安全性、7 備考 (余白の行、z の欠落の行)、8 |
| [索引](../design/engine/README.md) | application (利用者向け) の冒頭と表 (2 行を更新、1 行を追加)、application (開発者向け) の表 (3 行を更新、3 行を追加) |
| [横断の概要](../design/engine/overview.md) | 冒頭、依存方向 (図に application と geometry の行を追加、application の行を更新)、主題の一覧 (application の 2 行)、その他のパッケージの `application` |
| [配置 (layout) の概要](../design/engine/layout/overview.md) | 1.2 の末尾 (application の配線計画は実装済み)、1.3 の表 (「描画順、障害物の選別 (図形の `z >= 0`)」を辺ごとの `shape.z > flow.z` に)、6.3 (`PlacedLabel.ink()` を障害物にするかは application が決める → 障害物にしない、余白は解決済みモデルから `Node.margin` へ)、7 (ADR-0016 決定10 の引用に改訂の案内) |
| [配置 (layout) 開発者向け](../design/engine/layout/developer-guide.md) | 備考の「application (未実装) が実装する」を配線計画の実装済みに (1 行) |
| [エンジン開発ガイド](../../engine/README.md) | §2 の `application` の行、§2「座標と経路を求める」の余白の文と配線方式の振り分しの文、§2「結果を描画し、問題を説明する」の `z >= 0` の文、§6 の冒頭とクラス一覧の `application` の行、「実装済みの動作」(配線計画の行)、「Layout の設計と実装 (13、13e)」の未着手の文、「障害物判定と配線グループの組立 (15f)」の節 (新設)、「未検証」(15f の行) |

routing・validation・layout・geometry の Java は変えていない。`pom.xml` も変えていない。

## 5. 実装の要点

**処理順 (`RoutingPlanner.plan`)。** (1) 配置結果に診断がなければ進む。(2) `containers` と `shapes` を同じ名前空間の出現として集め、z と余白を写像から引き (欠落は例外)、出現 ID の辞書順に並べる。(3) `edges` を辺 ID の辞書順に並べ、辺ごとに `edgeZ` から z を引き、`shape.z > flow.z` の出現 ID の辞書順リストを `edgeObstacles` に入れる (FIXED を含む全辺)。(4) AUTO・VIA はそのリストをキーに 1 つの表へ、FIXED は別の表へ `computeIfAbsent` でまとめる。(5) 各グループについて全出現を `Node` にし (`obstacle` = 集合に含まれるか)、探索グループは `RouteRequest` を作って `RoutingRequest(nodes, edges, 空)` に、FIXED は `FixedGroup` にする。(6) グループ間を最小辺 ID で並べる。グループ化のキーは不変リスト (`List.copyOf`) で、HashMap の列挙順には依存せず最後に明示的に並べ替える。

**共通例 P1 の結果 (プロセスなし、`RoutingPlannerTest`)。** テストデータは Pool P [200, 100, 400, 300] (コンテナ、z = −100)、注釈 N [650, 100, 60, 20] (z = −15、端点にならない)、Task T [0, 200, 100, 60] と U [700, 200, 100, 60] (z = 0)。接続点は `ConnectionPoint.at` で辺の中央 (T.SOUTH (50, 260)、T.EAST (100, 230)、U.WEST (700, 230)、P.WEST (200, 250)。15c の結合試験の P1 は P.WEST を (200, 300) に置いており、座標は同じではない)。

| 辺 | 方式 | z | 障害物集合 | 行き先 | グループの `nodes` (N、P、T、U の順) |
|---|---|---:|---|---|---|
| flow-001 | AUTO | −10 | {T, U} | 1組目 | N = false、P = false、T = true、U = true |
| flow-002 | FIXED | −20 | {N, T, U} | `fixedGroups` [flow-002] | N = true、P = false、T = true、U = true |
| flow-003 | AUTO | −20 | {N, T, U} | 2組目 | N = true、P = false、T = true、U = true |
| flow-004 | VIA | −15 | {T, U} (N と z が等しいので通過可能) | 1組目 | N = false、P = false、T = true、U = true |

`groups` は [flow-001, flow-004]、[flow-003] の 2 つ、`fixedGroups` は [flow-002] の 1 つ。14a の結果書 §4 の手計算 (グループ 2、FIXED 1、§4.2 の表) と一致した。

## 6. 試験

新しい試験クラス 1 つ (プロセスを起動しない)。既存の試験は削除・無効化していない。期待値は手計算 (14a の結果書 §4) による。

| 試験名 (`RoutingPlannerTest`) | 受入 | 確認すること |
|---|---|---|
| `共通例P1_探索グループはflow_001とflow_004_次にflow_003の2つで_各Nodeの真偽は手計算どおり` | 1 | グループ 2 つと順序、`edgeIds`、`obstacleIds` (列挙順も辞書順)、`nodes` の並び (N、P、T、U) と 8 個の `Node` の id・本体・余白・真偽が §4.2 の表どおり。N は flow-004 と同じ z でも false |
| `共通例P1_辺ごとの障害物集合はFIXEDを含む全辺について手計算どおり` | 1 | `edgeObstacles` の 4 辺分の集合と、辺 ID の辞書順な列挙 |
| `FIXEDは探索に入れず_固定グループとして集合とNodeを返す_要求のfixedRoutesは空` | 1、完了条件 | `fixedGroups` の内容、`PlacedEdge` を辺 ID 順で持つこと、探索要求の `fixedRoutes` が空、FIXED の辺 ID が `edges` にも `nodes` にも現れない |
| `異なるzで同じ障害物集合の辺は1つのグループにまとめる_判定はzの値ではなく集合でする` | 2 | flow-004 の z を −5、−14 にすると flow-001 と同じ 1組目、−16 にすると N が障害物になり flow-003 と 2組目 (VIA と AUTO を方式で分けない) |
| `異なる端点で同じ障害物集合の辺は1つのグループにまとめる` | 2 | 端点も方式 (AUTO 2 本、VIA 1 本) も z も違う 3 辺が集合 {A, B, C} で 1 グループ |
| `障害物がない辺は空集合として1つのグループにする_全Nodeがfalse` | 2 | 辺の z が全図形以上の 3 辺が空集合で 1 グループ。端点 (T、辺と等しい z) も false。`nodes` は全出現の 4 個 |
| `FIXEDのみなら探索グループは0件で_FIXEDのグループだけを返す` | 2 | `groups` が空、`fixedGroups` が [flow-002] |
| `辺がなければ空の計画を返す` | 2 | 3 成分とも空 |
| `入力の列挙順を逆にしても同じ計画になる` | 2 | リストを逆順、写像を HashMap で逆順に組み替えても `RoutingPlan` が等しい (record の等価) |
| `同じ出現の真偽がグループ間で違っても他の要求のNodeに漏れない_要求ごとに別のインスタンス` | 3 | N が 1組目で false、2組目と FIXED で true。12 個の `Node` がすべて別インスタンス。真偽が同じ出現は等しい値。本体と余白はグループ間で同じ |
| `ラベル文言を変えてもグループの所属は変わらない_ラベルはNodeにならない` | 3 | T に短いラベルと長いラベル (実描画領域つき) を付けてもラベルなしと同じ `RoutingPlan`。`nodes` は 4 個のままで T の本体と余白も同じ |
| `FIXEDの有無だけでグループ数は増えない` | 3、完了条件 | FIXED なし、1 本、4 本 (ID が flow-000 や flow-009 で探索辺 ID より小さいものを含む) のいずれも `groups` が同じ 2 つ。FIXED は 3 つの集合に分かれ最小辺 ID 順 ({N,T,U} [flow-000, flow-002]、{} [flow-005]、{T,U} [flow-009]) |
| `VIAの点列の順序とConnectionPointの位置と方向を保つ` | 3 | `Endpoint` の `nodeId`・`position`・`side` が `sourceId`/`targetId` と `ConnectionPoint` と一致、flow-004 の `viaPoints` が [(400, 230)]、複数点の VIA が座標で並べ替えられない、AUTO は空 |
| `余白は解決済みモデルの値をNode_marginにそのまま渡し_本体は配置結果の矩形のまま` | — | 余白 10、4、4、0.5 が `Node.margin` にそのまま。本体は加算せず、通過可能な接続先 (P) も余白を保持 |
| `図形とコンテナの両方をNodeにする_本体は配置結果の矩形` | — | コンテナ P と端点にならない N を含む 4 個。`nodes()` は `request().nodes()` と同じ |
| `グループ内は辺IDの辞書順_グループ間は最小辺IDの辞書順` | — | "flow-10" < "flow-11" < "flow-9" (数値順でない前提を `compareTo` で確認)。バラバラの入力順から [flow-10]、[flow-11, flow-9] |
| `配置結果に診断が残っていれば計画しない` | — | `IllegalArgumentException`、文言にコード名と対象 ID |
| `zの欠落は0で補わず拒否する` | — | 図形、コンテナ、辺 (FIXED を含む)、端点にならない図形 (辺なしも) の 5 種の欠落で例外と文言 |
| `余白の欠落や不正は拒否する_グループが0件でも調べる` | — | 欠落、−1、NaN、±Infinity が例外 (辺なしでも)。0 は認める |
| `配置結果にないIDのエントリは無視する` | — | 余白 −1 の余分なエントリを含む入力が P1 と同じ計画になる |
| `重複する出現IDや辺IDを拒否する` | — | 図形の重複、コンテナと図形の同名、辺の重複 |
| `nullとnull要素を拒否する` | — | `plan(null)`、入力の null、写像の null 値、結果型の null |
| `戻り値は不変で_入力のリストと写像は変わらない` | — | 入力の `ArrayList` の順序が不変、入力の写像を後から変えても計画は不変、結果のリスト・写像・集合が変更不可、入力のリストと同じインスタンスを返さない |

受入試験 (指示書) との対応。

| 受入試験 | 試験 |
|---|---|
| 総覧の P1 でグループの内容・順番と Node.obstacle を照合する。注釈と同じ z の辺でも通過できる | `共通例P1_探索グループは…`、`共通例P1_辺ごとの障害物集合は…`、`FIXEDは探索に入れず…` |
| 異なる z で同一集合、異なる端点で同一集合、空集合、FIXED のみ、辺なし、入力を逆順 | `異なるzで…`、`異なる端点で…`、`障害物がない辺は…`、`FIXEDのみなら…`、`辺がなければ…`、`入力の列挙順を逆にしても…` |
| 同じ出現のフラグがグループ間で異なる場合に他要求へ変更が漏れない。ラベル文言変更で所属が変わらない | `同じ出現の真偽がグループ間で違っても…`、`ラベル文言を変えても…` |
| 完了条件: FIXED の有無だけで探索回数が増えない | `FIXEDの有無だけでグループ数は増えない`、`FIXEDのみなら…` |

**変異の確認。** 追加試験が実装の誤りを検出できるか、本番コードを一時的に壊して `mvn -f engine/pom.xml clean test -Dtest=RoutingPlannerTest` を実行し、確認後に元へ戻した (戻した後に `md5sum` で一致を確認)。各変異とも javac がコンパイルし (`Compiling 93 source files`)、少なくとも 1 つの試験が失敗した。表は下記の `Set.copyOf` の修正後の実行結果で、この実行では各変異が表の試験だけを失敗させた (M6 と M16 は失敗に加えて、空のリストの `get(0)` や取り除かれた出現の `Node` を引く `NullPointerException` によるエラー 2 件を含む)。

| 変異 | 検出した試験 (主なもの) |
|---|---|
| 障害物の判定を `>=` にする | `共通例P1_探索グループは…`、`共通例P1_辺ごとの…`、`障害物がない辺は…`、`FIXEDの有無だけで…` |
| コンテナを `Node` にしない | `共通例P1_探索グループは…`、`図形とコンテナの両方をNodeにする…` など 9 件 |
| 辺の z でグループ化する | `共通例P1_探索グループは…`、`異なるzで…`、`FIXEDのみなら…` など 14 件 |
| グループの集合を使わず固定の閾値で真偽を決める | `同じ出現の真偽がグループ間で違っても…`、`共通例P1_探索グループは…`、`障害物がない辺は…` |
| 図形の z の欠落を 0 で補う / 辺の z の欠落を 0 で補う | `zの欠落は0で補わず拒否する` |
| 余白の欠落を 0 で補う / 余白の値の検査をしない | `余白の欠落や不正は拒否する…` |
| FIXED を AUTO・VIA と同じ枠で探索に入れる | `FIXEDは探索に入れず…`、`FIXEDのみなら…`、`FIXEDの有無だけで…` |
| 辺を ID で並べ替えない / 出現を ID で並べ替えない / グループ間を並べ替えない / FIXED のグループを並べ替えない | `グループ内は辺IDの辞書順_グループ間は…`、`入力の列挙順を逆にしても…`、`共通例P1_探索グループは…`、`FIXEDの有無だけで…` |
| 配置結果に診断が残っていても計画する | `配置結果に診断が残っていれば計画しない` |
| VIA の点列を逆順にする / 接続点の方向を保たない / 接続点の ID を保たない | `VIAの点列の順序とConnectionPointの位置と方向を保つ` |
| 端点にならない出現を `Node` から除く | `共通例P1_探索グループは…`、`図形とコンテナの両方をNodeにする…`、`同じ出現の真偽が…` |
| 余白を本体に加算する | `余白は解決済みモデルの値をNode_marginに…`、`共通例P1_探索グループは…` など 5 件 |
| 重複する辺 ID を検査しない | `重複する出現IDや辺IDを拒否する` |
| `FixedGroup` が辺のリストをコピーしない / `RoutingPlan` の `edgeObstacles` を変更可能なまま返す | `戻り値は不変で_入力のリストと写像は変わらない` |

検出できない変異。「集合の件数でグループ化する」は現行規則では集合が互いに包含関係にあるため結果が同じになり、試験で区別できない (§3)。

変異の確認中に見つけて直した不具合。最初の実装は `RoutingGroup.obstacleIds` と `FixedGroup.obstacleIds` を `Set.copyOf` で保持していた。`Set.copyOf` の列挙順は保証されず、この JDK (GraalVM CE 21.0.2) では JVM の起動ごとに変わる (辞書順の `LinkedHashSet` を `Set.copyOf` に渡したときの列挙順を 6 回の起動で確認すると、2 要素は `[T, U]` と `[U, T]`、3 要素は 4 通りになった)。このため「集合の列挙順も辞書順」を確認する試験が起動ごとに失敗し得た (変異の実行で、変異と関係のない `共通例P1_探索グループは…` が不定期に失敗したのが手がかり)。`LinkedHashSet` を複製した変更不可の集合に直し、`RoutingPlannerTest` を `clean test` で 3 回続けて成功させることと、上記の変異 22 種を同じ条件で実行し直すことで確認した。`Set.copyOf` と `Set.of` は順序が意味を持つ成分には使わない (開発者向けの契約と守る条件に記した)。

作業環境について。作業ツリーでは VS Code の Java 言語サーバー (Eclipse JDT) が起動しており、ソースの変更のたびに `engine/target/classes` へクラスを書き込む。構文エラーのあるソースではエラーを埋め込んだクラスを書き、Maven はそれを「最新」とみなしてコンパイルを省く (`Nothing to compile`) ため、試験が実行時エラー (`Unresolved compilation problem`) になった (括弧の合わない変異を一度作って確認した。変異としては無効なので作り直した)。この環境では `clean` のない `mvn test` は当てにならない。変異の確認はすべて `clean test` で実行し、ログで javac のコンパイル (`Compiling 93 source files`) を確認した。

## 7. 検証

リポジトリルートで実行した。

| コマンド | 結果 |
|---|---|
| `mvn -f engine/pom.xml test -DexcludedGroups=integration` | BUILD SUCCESS。650 件、失敗 0、エラー 0、スキップ 0 (着手前 627 から +23)。この実行では言語サーバーが書き込んだクラスが最新だったため Maven は本番コードのコンパイルを省いた (`Nothing to compile`) ので、`clean` を付けて同じ試験を実行し直した (`mvn -f engine/pom.xml clean test -DexcludedGroups=integration`) ところ、javac でコンパイルして (93 ファイル) 同じく 650 件、失敗 0、エラー 0、スキップ 0 だった |
| `mvn -f engine/pom.xml clean verify` (`/tmp/opencode/pdk-run-verify.sh /tmp/opencode/15f-final-verify.log`) | BUILD SUCCESS。46 クラス、746 件、失敗 0、エラー 0、スキップ 0 (着手前 723 から +23。`RoutingPlannerTest` 23。`surefire-reports` の `tests` 属性の合計と一致)。約 43 秒。結合試験クラスは `LibavoidEdgeRouterIntegrationTest` 21、`LibavoidEdgeRouterPassableIntegrationTest` 20、`LibavoidEdgeRouterViaIntegrationTest` 13、`ViaFeasibilitySpikeTest` 15、`ViaVerificationSpikeTest` 8、`ViaMixedSpikeTest` 19 (計 96。変わらない) |
| `mvn -f engine/pom.xml javadoc:javadoc` | BUILD SUCCESS。16 warnings (着手前と同じ。すべて validation)。application パッケージは 0 件 (新規 3 型を含む。`RoutingPlanner.html`、`RoutingPlan.html`、`RoutingPlanInput.html` などが生成される) |
| `git diff --check` | 指摘なし (新規ファイルも行末の空白なし) |
| `git status --short` | §8 のとおり。`.vscode/` は最初から未追跡のままで触れていない。`docs/plans/14-15-progress.md`、`docs/adr/` には触れていない |
| 設計書のタスク番号 | `grep -n -E '14a\|15[a-j]' docs/design/engine/application/*.md docs/design/engine/README.md docs/design/engine/overview.md docs/design/engine/layout/overview.md docs/design/engine/layout/developer-guide.md \| grep -v -E 'contracts-result\|diagnostics-result\|routing-plan-result\|implementation-plan'` は 0 件 (結果書へのリンク `routing-plan-result` を除外に加えた) |
| 相対リンクの実在 | 変更した 7 文書の `](…)` のリンク先をスクリプトで確認。結果書 (本書) の作成前は本書への 4 件だけが未存在で、他はすべて実在。同一ファイル内のアンカーも見出しから生成した slug と一致 |
| `mvn -f engine/pom.xml test -Dgroups=integration` | 単独では実行していない (`clean verify` に含まれる 6 クラス 96 件を確認) |

着手前の基準の取得に `bash /tmp/opencode/pdk-run-verify.sh /tmp/opencode/15f-baseline-verify.log` (723 件) と `mvn -f engine/pom.xml javadoc:javadoc` (16 warnings) を実行した。

## 8. 変更ファイル一覧

`git status --short` の見込み。

| 種類 | ファイル |
|---|---|
| 本番 (新規) | `engine/src/main/java/io/github/tsuyoshioiwa/pdk/application/RoutingPlanner.java`、`RoutingPlanInput.java`、`RoutingPlan.java` |
| 試験 (新規) | `engine/src/test/java/io/github/tsuyoshioiwa/pdk/application/RoutingPlannerTest.java` |
| 設計書 (変更) | `docs/design/engine/application/developer-guide.md`、`docs/design/engine/application/overview.md`、`docs/design/engine/README.md` (索引)、`docs/design/engine/overview.md` (横断)、`docs/design/engine/layout/overview.md`、`docs/design/engine/layout/developer-guide.md` |
| 開発ガイド (変更) | `engine/README.md` |
| 結果書 (新規) | `docs/plans/15f-routing-plan-result.md` (本書) |

指示の対象外だが変更した箇所 (いずれも今回の実装と矛盾する文言を1行〜数行だけ直したもの。§10)。

- `docs/design/engine/overview.md` (横断の概要): 「geometry は直接には使わず」と application の依存型の一覧が実装と合わなくなったため。
- `docs/design/engine/layout/developer-guide.md`: 「application (未実装) が実装する」の 1 行。
- `engine/README.md` §2: `z >= 0` の文と「余白をどう付けるかは application の設計で決める (未着手)」の文。

## 9. 未検証事項

- 計画はプロセスなしの試験だけで確認した。`RoutingPlanner` が組んだ `RoutingRequest` を `LibavoidEdgeRouter` に渡す結合 (共通例 P1 の 1組目の要求を Pool 内部の必須点つきで配線できることは 15c の実測で確認済みだが、`RoutingPlanner` 経由ではない)、`FixedGroup` から `FixedRouteValidator.Request` を組む処理、グループを順に実行して失敗を集約する処理は未実施。
- 解決済みモデル (registry の型既定 → 出現上書き → 辺) から 3 つの写像を組み立てる処理、`LayoutInput` への変換、ビルドの入口は未実装。余白の型の既定値は未決 (試験では 4 を仮置き)。
- 実図の規模でのグループ数 (相異なる障害物集合の数) と外部プロセスの起動回数、`shapeMargin` に実図の値を入れたときの経路、辞書順 (`String.compareTo`) が日本語の ID でどう見えるかは未確認。
- 「件数が同じで集合が違う」入力は現行規則では作れないため、完全一致の比較をそれで試験できていない (§3)。
- `mvn -f engine/pom.xml test -Dgroups=integration` の単独実行、別 JDK・別 OS での実行はしていない。
- 言語サーバーが `target/classes` に書き込む環境での `clean` なしの試験実行は当てにならない (§6)。最終検証は `clean` 付きで実施した。

## 10. 既存の文書やコードで見つかった矛盾

- 指示は「`layout/overview.md` の 1.2 に `z >= 0` → `Node`/`Obstacle` の文言と、ラベルの `PlacedLabel.ink()` を障害物にするかは application が決める、という文言がある」とした。作業開始時点の 1.2 の本文は 15b・15c ですでに新規則 (`Node` の第 4 成分に `shape.z > flow.z` の判定結果を渡す、ラベルは障害物にしない) になっていた。旧規則の残存は 1.3 の表の「描画順、障害物の選別 (図形の `z >= 0`)」と、6.3 の「ラベルの実描画領域を配線の障害物にするか、余白をどう付けるかは application が決める」、7 の「ADR-0016 決定8・9・10 (…障害物の選別)」だった。3 箇所を更新し、1.2 の末尾の「diagram と application は未実装」も配線計画の実装済みに合わせた。
- `docs/design/engine/overview.md` (横断) は「application は geometry は直接には使わず」としていたが、`RoutingPlanner` は本体の矩形 (`Rect`) を持ち運ぶために geometry の型を参照する。依存の説明と図を更新した (計算はしない)。
- `docs/design/engine/layout/developer-guide.md` の備考は「application (未実装) が実装する」としており、今回実装したので更新した。
- `engine/README.md` §2 には `z >= 0` による障害物の選別の文言 (14a §3.1 が 15j の対象として挙げたもの) と「余白をどう付けるかは application の設計で決める (未着手)」が残っていた。今回の実装と直接矛盾するため §2 の 2 箇所だけ更新した。同じファイルの §6「Layout の設計と実装 (13、13e)」の冒頭にある「図形の `z >= 0` を障害物の選別条件とする。配線API (…`shapes`) は変えない」は 13 の設計時点の記録なので変えていない (15j の同期対象)。
- 残っている旧規約の文言 (本次は触れていない)。`docs/design/engine/README.md`「機能別の参照先 › 全体」の行の「障害物の選別 (`z >= 0`)」(14a §3.1 が 15j 手順4 の対象として挙げたもの。ADR-0016 の内容の説明ではあるが、改訂の案内がない)、`.opencode/skills/pdk-engine-dev/SKILL.md` と `.opencode/agents/developer.md` (developer 担当の管理下)、`docs/design/engine/routing/via.md` の「application は未実装で」(VIA を `EdgeRouter` に渡す呼び出しは実際に未実装なのでそのまま)。
- layout の `PlacedLabel` の Javadoc「application が障害物にするかどうかを別途判断する」は、ADR-0019 決定1 と今回の実装では「しない」に決まっている。layout の Java は変えない指示なので触れていない (developer 担当が 15j で同期する際の候補)。
- ADR-0018「影響と未決定事項」の「現行の `RoutingRequest.shapes` は図全体で共有される」は 15b で `nodes` に変わり、今回アプリケーション側で集合ごとに要求を分けた。ADR は編集していない (採択済みの決定の範囲内)。

## 11. developer 担当への引継ぎ事項 (ADR)

| 項目 | 内容 | 判断の請求 |
|---|---|---|
| z・余白の欠落の扱い | 採択済みの ADR は「取得できない z を 0 で補わない」だけを決め、欠めているときの扱いを決めていない。diagram が「z を持つ解決済みの図のモデルを組む」(ADR-0016 決定4) はずれであり、作図者が原本で直できる内容でもないことから、application は欠落を呼び出し側の誤り (前置条件の違反) として `IllegalArgumentException` にした。余白も同様。diagram の実装時に「型の z を解決できない」ことを作図者への診断にするかは diagram の設計で決める | ADR-0022 決定1 (解決済みモデルが保持する情報) に「z と余白は解決済みモデルが必ず持つ。application は欠落を補わず例外にする」ことを明記するか。記録する場合は ADR-0022 の差分 |
| 余白値の供給元 | 14a §5.2 の #4 の推奨案どおり、`RoutingPlanInput.shapeMargin` として出現ごとに受け取る形で実装した。型の既定値の策定 (registry の型属性への追加) は未決のまま | 進行管理メモのとおり ADR-0016 決定2 の差分として記録するか (15f・15i 完了後) |
| 端点にならない通過可能な出現も `nodes` に入れる | 指示が「決めて報告する」とした点。結果は同じで実装の簡単さで決めたので ADR は不要と判断し、開発者向けの契約と備考に記した | なし (記録のみ) |
| 配置結果に診断が残っている入力の拒否 | ADR-0022 決定4 の「欠けた図形を使う配線検査は行わない」を実行時の例外として顕在化させたもの。ビルド処理が配置診断で止める責務は変わらない | なし |
| 試験環境 | VS Code の Java 言語サーバーが `engine/target/classes` に ECJ のクラスを書き込むため、`clean` のない `mvn test` は当てにならない (§6)。基準の取得に使っている `pdk-run-verify.sh` は `clean verify` なので影響がないが、作業者への指示では `clean` 付きを徹底するのがよい | 進行管理メモへの記録を提案 |

## 12. 関連資料

- [15f-routing-plan.md](15f-routing-plan.md) (指示書)、[14-15-implementation-plan.md](14-15-implementation-plan.md) (全体計画、共通例 P1/P2)、[14a-contracts-result.md](14a-contracts-result.md) §4 (P1 の手計算)、§5.2 (余白の供給元、図形とコンテナの同名 ID)。
- [ADR-0018](../adr/0018-obstacle-policy.md)、[ADR-0019](../adr/0019-label-placement-policy.md)、[ADR-0020](../adr/0020-routing-node-policy.md)、[ADR-0021](../adr/0021-routing-execution-policy.md)、[ADR-0022](../adr/0022-application-policy.md)、[ADR-0023](../adr/0023-diagnostic-policy.md)、[ADR-0012](../adr/0012-via-routing.md) 決定1 (`viaPoints`)、[ADR-0011](../adr/0011-id-policy.md) 決定7 (内部 ID を出さない)。
- [application 開発者向け](../design/engine/application/developer-guide.md)、[application の概要](../design/engine/application/overview.md)、[配線の入出力と公開契約](../design/engine/routing/contract.md)、[FIXED の配線前検査](../design/engine/validation/fixed.md)、[エンジン開発ガイド](../../engine/README.md) の「障害物判定と配線グループの組立 (15f)」と「未検証」。
