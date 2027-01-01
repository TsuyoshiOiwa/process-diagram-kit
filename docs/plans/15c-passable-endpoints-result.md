# 15c　通過可能な接続先を ELK・libavoid に渡す (結果書)

- 日付　2027-01-01
- 状態　完了 (本番コード・試験・設計書を変更。15b と合わせて公開する。コミットは管理側が行う。ADR は作成も編集もしていない)
- 対象　`engine/src/main/java/io/github/tsuyoshioiwa/pdk/routing/libavoid/` (`ElkGraphMapper`、`EndpointDummy` (新設)、`ViaPlan`、`ViaRouting`、`ThroughDirection`、`LibavoidEdgeRouter` (Javadoc))、`engine/src/test/java` の対応先 (`ElkGraphMapperTest`、`ViaPlanTest`、`LibavoidEdgeRouterTest`、`LibavoidEdgeRouterPassableIntegrationTest` (新設))、`docs/design/engine/` の設計書・索引、`engine/README.md`
- 計画　[15c-passable-endpoints.md](15c-passable-endpoints.md)。全体は [14-15-implementation-plan.md](14-15-implementation-plan.md)。正本は [ADR-0020](../adr/0020-routing-node-policy.md) 決定1・3、「影響と検証事項」、[ADR-0021](../adr/0021-routing-execution-policy.md) 決定1、[ADR-0011](../adr/0011-id-policy.md) 決定6・7、[ADR-0012](../adr/0012-via-routing.md) 決定6。直前の結果は [15b-node-migration-result.md](15b-node-migration-result.md) (§10・§12 の引継ぎ)。
- 作業開始 SHA　`02e604c` (develop。15e 完了。作業ツリーに 15b の未コミット変更がある状態で着手)

## 1. 基準

| 項目 | 値 | 根拠 |
|---|---|---|
| JDK / Maven / OS | OpenJDK 21.0.2 (GraalVM CE 21.0.2+13.1)、Maven 3.9.9、Linux 6.18.58.1-microsoft-standard-WSL2 x86_64 | `java -version`、`mvn -version`、`uname` |
| 実行バイナリ | ELK `org.eclipse.elk.alg.libavoid` 0.12.2 (sha256 先頭 `fb52e573ef1f41d1`) 同梱の libavoid-server v0.3.1 Linux 版 (`libavoid-server-linux`、sha256 `2f9ac791…585eaa`。[エンジン開発ガイド](../../engine/README.md) の「確認済み環境」「ELK Libavoid とネイティブ実行ファイル」と同じ JAR) | `~/.m2` の JAR、結合試験 `JAR内に実行ファイルが同梱されている` |
| 着手前の `mvn -f engine/pom.xml clean verify` (15b の未コミット変更を含む) | 690 件、失敗 0、エラー 0、スキップ 0 | 着手前に実行 (`/tmp/opencode/15c-baseline-verify.log`。`surefire-reports` の `tests` 属性の合計と一致) |
| 着手前の javadoc | 16 warnings。すべて validation | 15b の結果書と同じ (最終実行で再確認) |
| 作業ツリー | `git status --short` は 15b の変更 (変更 56・削除 3・新規 2) と `?? .vscode/` | 着手前の確認。`.vscode/` と `docs/plans/14-15-progress.md` には触れていない |

## 2. 決めたことと理由

### 2.1 false の `Node` の本体は探索用の矩形に登録しない (M14)

`ElkGraphMapper.toElk` は `nodes` のうち `obstacle` が true のものだけを `ElkNode` にする (ポートを持つノードは本体、持たないノードは事前拡張。15b と同じ)。false のノードは辺の端点にならなければ何も渡さない (仮想要素も作らない)。端点になる false のノードは、使う接続点にだけ次の仮想要素を置く。15b では false の本体も `ElkNode` にしていたが、本体を渡すと探索が本体を避けて Pool の内部を横切る経路が見つからなくなるため (ADR-0020「影響と検証事項」)、これをやめた。

ルートの大きさは、true の図形の矩形と接続点の仮想要素の右端・下端の最大値にした (従来は全図形)。true が 0 件の要求でルートが 0 × 0 にならないためです。VIA の仮想要素は従来どおり含めない (既存の VIA の経路を変えないため。§4.4)。

### 2.2 接続点の仮想要素 `EndpointDummy` (新設、パッケージ私有)

VIA の必須点の仮想要素 (`ViaDummy` の A-line) を応用し、ピンを 1 つにしたもの。`ViaDummy` 自体は変えていない (14a M20)。

- 東西の接続点 (`Endpoint.side` が EAST / WEST) は幅 0 × 高さ 1 の縦線、南北の接続点は幅 1 × 高さ 0 の横線。中心を接続点に一致させる。本体の計算は `ThroughDirection.lineBody(Point, Side)` に置いた (既存の `lineBody(Point, ThroughDirection)` は到着側の辺だけで決まるので、同じメソッドに委譲する。動作は同じ)。
- ピンは指定された辺の中央に 1 つで、座標は接続点そのもの。経路の始点・終点は接続点から動かない。両軸 0 にはしない (幅 0 の南北ピン、高さ 0 の東西ピンは server が異常終了させる。`ThroughDirection.supported` で排除)。
- 余白は 0。VIA の必須点・経路分割数には数えない。辺の `RouteRequest` は元の `Endpoint` と `EdgeId` のままなので、VIA の端が false のノードでも区間は増えず、復元は元の `EdgeId` と実座標で、`RouteValidator` と `ViaRouting.restore` の検証は元のノードの ID と本体で行われる。

### 2.3 同じ `Endpoint` の共有は「1 つにまとめる」。向きが違えば別

同じ `Endpoint` (ノード ID・位置・向きが等しい) を複数の辺が共有するときは仮想要素を 1 つにまとめ、ピンも共有する。true のノードの同じ接続点が 1 つの `ElkPort` を共有する従来の規則と同じにするためである。辺ごとに別の内部 ID を付ける方式 (同じ地点に重なる仮想要素が辺の数だけできる) は、libavoid では重なる障害物になり、同一ポートから出る複数辺の整理 (合流) の挙動も変わるので採らなかった。同じ点でも向きが違えば別の `Endpoint` なので別の仮想要素になる (本体の角を東と北で指す 2 辺 → 縦線と横線が 1 つずつ)。

自己ループも同じ規則で、仮想要素固有の分岐はない。別々の接続点の自己ループ (例: Pool の WEST → EAST) は仮想要素 2 つと辺 1 つになり、配線できる。同じ接続点の自己ループ (接続元と接続先が同じ `Endpoint`) は仮想要素 1 つ、ピンから同じピンへの辺になり、true のノードの同じポートの自己ループと同じ結果になる (§4.3)。

### 2.4 内部 ID は `IdIssuer` で発行し、対応表で元の接続点に戻す

希望名は `__end__{ノード ID}#{向き}#{x},{y}` (例: `__end__POOL-001001#WEST#0.0,200.0`)。接続点だけから決まるので辺の入力順に依存せず、利用者のノード ID (VIA の仮想要素の `__via__…` を含む) と衝突した生成物だけが `~n` の別名になる (VIA の `__via__{辺}#{i}` と同じ規則、ADR-0011 決定6)。`ViaPlan` が対応表 (`endpointDummies()`、`endpointOf(NodeId)`) を持ち、`ViaRouting.describeNode` がグラフ全体の失敗の文言で「ノード POOL-001001 の WEST 辺の接続点 (600.0, 150.0) (仮想要素)」に戻す。内部 ID と別名は理由に出さない (ADR-0011 決定7)。復元は対応表だけを使い、文字列の分解はしない。

### 2.5 発行は `ViaPlan.build(request, active)`。`Graph` が全試行で同じ仮想要素を運ぶ

`ViaPlan.build` の第 2 引数を、VIA の辺だけから配線する辺 (起動前検査を通った AUTO と VIA) に変えた。VIA の表はこのうち VIA だけから作り (従来どおり)、接続点の仮想要素は AUTO も含む全辺の端点から発行する。起動前検査で拒否した辺の接続点には作らない (拒否した辺は配線しないので、その地点の周辺だけ迂回させる理由がない)。接続点の仮想要素は方向候補に依存しないので要求で 1 回だけ作り、`ViaPlan.Graph.endpointDummies` として再探索の全試行で同じものを `launch` に渡す。`ElkGraphMapper.toElk(request, edges, offset)` (VIA のないグラフ用の簡便な入口。試験だけが使う) は同じ発行器を内部で作って呼び出す。

子ノードの並びは、true の図形 (入力順)、接続点の仮想要素、VIA の仮想要素、の順。既存のグラフ (false の端点がない) では並びも大きさも変わらない。

### 2.6 探索用バッファと公開契約上の禁止領域の切り分け

探索用バッファ (15b の定義: ポートを持つ true の `Node` の最大余白 + G 0.5) は元の図形だけから計算する。false の `margin` (例: 余白 40 の Pool) も接続点の仮想要素 (余白 0) もバッファにも事前拡張にも入らない。公開契約上の禁止領域 (`RouteConstraints.forbiddenAreas`) は true のノードだけで、変えていない。事前拡張は true にだけ適用する。実測では、false の Pool と true の Task (余白 0) の要求は B = 0.5、余白 4 の Task が辺の端点になると B = 4.5 で、15b の規則どおりだった (§4)。

### 2.7 接続方向の暗黙緩和はしない。迂回量ゼロは保証しない

ピンの辺は指定された `Endpoint.side` そのもので、経路は指定方向に出て指定方向の逆から入る。検証 (`RouteConstraints.check`) は true のノードのときと同じで、false のノードには禁止領域 (出口規則の許容) がないだけである。仮想要素の近くを通る別の辺の迂回は記録だけし、保証しない (§4.4)。

## 3. 変更した契約

公開型 (`Node`、`RoutingRequest`、`Endpoint`、`EdgeRouter`、`LibavoidEdgeRouter` の公開面) は変えていない。パッケージ私有の変更は次のとおり。

| 対象 | 変更前 | 変更後 |
|---|---|---|
| `ElkGraphMapper.toElk(nodes, dummies, edges, offset)` | 全 `Node` を `ElkNode` にする (false は本体) | `toElk(nodes, endpoints, dummies, edges, offset)`。true だけを `ElkNode` にし、接続点の仮想要素 `endpoints` を図形のあとに置く。`portFor` は false のノードを指す接続点を仮想要素のピンに接続する。ルートの大きさは true の図形と仮想要素を囲む |
| `ElkGraphMapper.toElk(request, edges, offset)` | 仮想要素なしで渡す | 接続点の仮想要素を発行して渡す (試験用の入口) |
| `ThroughDirection.lineBody(Point, ThroughDirection)` | 直接、縦線か横線を返す | `lineBody(Point, Side)` に委譲 (動作は同じ)。`lineBody(Point, Side)` は新設 |
| `EndpointDummy` | (なし) | 新設。`record EndpointDummy(NodeId id, Endpoint endpoint)`、`body()`、`pin()`、`preferredName(Endpoint)`、`issue(nodes, edges, issuer)` |
| `ViaPlan.build(request, viaEdges)` | VIA の辺だけを受け取る | `ViaPlan.build(request, active)`。配線する辺を受け取り、VIA の表と接続点の仮想要素の対応表を作る。`viaEdges()` は active のうち VIA だけ |
| `ViaPlan.Graph(dummies, edges, segments)` | 必須点の仮想要素だけ | `Graph(endpointDummies, dummies, edges, segments)`。`endpointDummies()`、`ViaPlan.endpointDummies()`、`endpointOf(NodeId)` を追加 |
| `ViaRouting.describeNode` | 必須点の仮想要素と元の図形の 2 種 | 接続点の仮想要素を加えた 3 種。「ノード P の WEST 辺の接続点 (…) (仮想要素)」 |
| `LibavoidEdgeRouter.launch` の Javadoc | 変換の説明が旧名 (`routeLocked`) | 「launch の処理順」と現行の変換規則 (Javadoc のみ。`launch` のシグネチャは変わらない) |

変えていないこと。`IdIssuer` (そのまま使う)、`ViaDummy`、`RouteValidator`、`ViaPreflight`、`EndpointValidator`、`RouteConstraints`、`launch` の処理順、`GeometrySnapshot` (仮想要素も子ノードとして自動的に比較対象になる。コードは変更なし)、文言の既存の種類。

## 4. 実測 (実プロセス)

`LibavoidEdgeRouterPassableIntegrationTest` (20 件) の記録と、着手直後の一時プログラム (`/tmp/opencode/15c-spike/`。リポジトリ外) による測定。座標は図全体 (左上原点)。バッファ B はポートを持つ true のノードの最大余白 + 0.5。

### 4.1 四方向・false 同士・混在・true が 0 件

| 条件 | B | 経路 |
|---|---:|---|
| Pool [0, 0, 600, 400] (false) の NORTH (300, 0) → Task [250, −200, 100, 60] の SOUTH | 0.5 | (300, 0) → (300, −140) |
| Pool の EAST (600, 200) → Task [800, 170, 100, 60] の WEST | 0.5 | (600, 200) → (800, 200) |
| Pool の SOUTH (300, 400) → Task [250, 600, 100, 60] の NORTH | 0.5 | (300, 400) → (300, 600) |
| Pool の WEST (0, 200) → Task [−300, 170, 100, 60] の EAST | 0.5 | (0, 200) → (−200, 200) |
| 上の 4 辺を逆方向 (Task から Pool の各辺へ入る) | 0.5 | すべて同じ直線。最後の有効線分は接続先の辺の外向きの逆 (例: EAST 辺に入る辺は WEST 向きに進む) |
| false 同士: Pool [0, 0, 600, 400] の EAST → Lane [800, 0, 400, 400] の WEST | 0.5 | (600, 200) → (800, 200)。グラフの子は仮想要素 2 つだけ |
| true/false 混在: Task → Pool.NORTH、Pool.EAST → Task、Task → Task | 0.5 | 3 辺とも直線 |
| true が 0 件: Pool → Lane [800, 100, 400, 200] | 0.5 | (600, 200) → (800, 200) |
| 小数座標の接続点 (600.25, 200)、Pool の余白 40 | 0.5 | (600.25, 200) → (800, 200) |

いずれも始点・終点は本体の辺上の接続点に一致し、最初と最後の有効線分の方向は指定どおりで、`RouteConstraints.check` の再検証に違反がなく、配線の前後でノードとポートの位置・寸法はビット単位で同じだった。

### 4.2 共通例 P1 (Pool への接続辺と Pool 内部の横断を同じグラフで)

Pool P [200, 100, 400, 300] (z = −100、false)、注釈 N [650, 100, 60, 20] (z = −15、false、端点にならない)、Task T [0, 200, 100, 60] と U [700, 200, 100, 60] (z = 0、true)。T と U は P の左右外側。必須点 (400, 230) は P の内部で、T・U の禁止領域に入らない。障害物は {T, U}。

| 辺 | 方式 | 経路 | 起動 |
|---|---|---|---:|
| flow-001: T.SOUTH (50, 260) → P.WEST (200, 300) | AUTO | (50, 260) → (50, 300) → (200, 300) | 1 |
| flow-004: T.EAST (100, 230) → U.WEST (700, 230)、必須点 (400, 230) | VIA | (100, 230) → (400, 230) → (700, 230)。P の内部 (x ∈ (200, 600)) を迂回なく直進、必須点は頂点、警告なし | (同左) |

ELK グラフの子は `TSK-001017`、`TSK-001018`、`__end__POOL-001001#WEST#200.0,300.0`、`__via__flow-004#0` の 4 つ (注釈 N はない)。B = 0.5。同じ要求を 5 回配線して同じ経路。flow-004 の代わりに AUTO の flow-003 (T.EAST → U.WEST) にすると (100, 230) → (700, 230) の直線。

実図に近い形として、Pool [0, 0, 800, 600] と Lane [0, 0, 800, 300] (false)、Task 3 つと外の Event [1000, 250, 60, 60] (true) で、Task → Task、Task → Task (Lane を横切る)、Task → Event (Pool の EAST 辺を横切る)、Task → Pool.SOUTH (400, 600) の 4 辺もすべて配線できた (最後の辺は (160, 460) → (160, 600.5) → (400, 600.5) → (400, 600)。Pool の下端の 0.5px 外側を通って SOUTH 辺から入る)。

### 4.3 同一ピン・自己ループ・VIA との混在

| 条件 | B | 経路 |
|---|---:|---|
| 同一ピン: A [−300, 100, 100, 60] と B [−300, 300, 100, 60] の 2 辺が Pool.WEST (0, 200) を共有 | 0.5 | 仮想要素 1 つ、ポート 1 つ (`in=2`)。F1: (−200, 130) → (−100, 130) → (−100, 200) → (0, 200)。F2: (−200, 330) → (−100, 330) → (−100, 200) → (0, 200)。(−100, 200) で合流 |
| 角 (600, 0) を EAST と NORTH で指す 2 辺 | 0.5 | 縦線 `__end__…#EAST#600.0,0.0` と横線 `__end__…#NORTH#600.0,0.0` の 2 つ。F1: (600, 0) → (700.25, 0) → (700.25, −70) → (800, −70)。F2: (600, 0) → (600, −120.25) → (700, −120.25) → (700, −240) |
| 自己ループ Pool.WEST (0, 200) → Pool.EAST (600, 200) | 0.5 | (0, 200) → (−0.5, 200) → (−0.5, 201) → (600.5, 201) → (600.5, 200) → (600, 200)。長さ 604 (マンハッタン距離 600)。仮想要素の 0.5px 外側を通り、Pool の内部 (false) を横切る |
| 自己ループ Pool.WEST (0, 200) → Pool.SOUTH (300, 400) | 0.5 | (0, 200) → (−0.5, 200) → (−0.5, 400.5) → (300, 400.5) → (300, 400) |
| 自己ループ Pool.WEST (0, 200) → Pool.WEST (0, 200) (同じ接続点) | — | **グラフ全体の `PROTOCOL_ERROR`**: 「ELK Libavoid の応答を解読できない: IllegalStateException: An edge retrieved from Libavoid has less than 2 points.」 |
| 対照: true の A [0, 80, 100, 60] の A.EAST (100, 110) → A.EAST (同じポート) | — | 同じくグラフ全体の `PROTOCOL_ERROR` (同じ文言)。同じグラフに正常な辺 A → B を混ぜても個別結果は返らない |
| 対照: true の A の A.EAST (100, 110) → A.SOUTH (50, 140) (別ポート) | 0.5 | (100, 110) → (100.5, 110) → (100.5, 140.5) → (50, 140.5) → (50, 140) |
| VIA (A.EAST → B.WEST、必須点 (250, 110)) と T.NORTH (300, 600) → Pool.SOUTH (300, 500) (Pool [0, 300, 600, 200]) を同じグラフで | 0.5 | 両方成功。子は A、B、TSK-001017、`__end__…`、`__via__V2#0` の順。1 起動 |
| VIA の端が false: T.EAST (−200, 200) → Pool.WEST (0, 300)、必須点 (−100, 300) | 0.5 | (−200, 200) → (−150, 200) → (−150, 300) → (−100, 300) → (0, 300)。警告なし |
| VIA の始点が false: Pool.SOUTH (300, 400) → T.NORTH (−250, 370)、必須点 (−100, 500) | 0.5 | (300, 400) → (300, 500) → (−100, 500) → (−150, 500) → (−150, 369.5) → (−250, 369.5) → (−250, 370)。警告なし |
| 必須点が別の辺のピンと同じ地点 (A → Pool.WEST (0, 200)、T → B via (0, 200)) | 0.5 | 両方成功。必須点は縦線の接続点の仮想要素と横線の必須点の仮想要素が同じ点に重なるが配線できた |
| 拒否した辺 (接続点 (560, 200) が EAST 辺上にない) と正常な辺 (600, 100) → Task の混在 | 0.5 | 拒否した辺は `INVALID_ENDPOINT`「接続元: 接続点 (560.0, 200.0) がノード POOL-001001 Rect[x=0.0, y=0.0, width=600.0, height=400.0] の EAST 辺上にない」。グラフには正常な辺の分の仮想要素だけ |
| 利用者のノード ID が希望名と同じ (`__end__POOL-001001#WEST#0.0,200.0`) | 0.5 | 仮想要素は `…~1`。配線は通常どおり |

同じ接続点に戻る自己ループの `PROTOCOL_ERROR` は、libavoid-server v0.3.1 がポートから同じポートへの辺に 2 点未満の経路を返すことで起きる。true のノードでも同じで、仮想要素固有の失敗ではない。模擬 (`LibavoidEdgeRouterTest`) では長さ 0 の点列として辺単位の `UNSATISFIABLE_CONSTRAINT` になるが、実プロセスでは `RouteConstraints.check` に届かない (§10 の 2)。

### 4.4 仮想要素の近くの迂回量

Pool [0, 0, 600, 400] (false) の EAST ピン (600, 200) から辺 E が東の Task [800, 170, 100, 60] へ出る。別の辺 X は Pool の中の TaskIn [x − 50, 300, 100, 60] (NORTH ピン (x, 300)) から上の TaskOut [x − 50, −200, 100, 60] (SOUTH ピン (x, −140)) へ縦に抜け、Pool の NORTH 辺を横切る。X の直線は x = 600 − d (ピンの d だけ左)。X のマンハッタン距離は 440。

| B (E の接続先の Task の余白) | d | X の迂回 (経路長 − 440) | X の経路 |
|---:|---:|---:|---|
| 0.5 (余白 0) | 50, 10, 5, 2, 1, 0.5 | 0 | 直線 (600 − d, 300) → (600 − d, −140) |
| 0.5 | 0 | 1 | (600, 300) → (600, 250.25) → (599.5, 250.25) → (599.5, 29.75) → (600, 29.75) → (600, −140) |
| 4.5 (余白 4) | 10, 5 | 0 | 直線 |
| 4.5 | 4 | 1 | 596 → 595.5 に寄る |
| 4.5 | 2 | 5 | 598 → 595.5 に寄る |
| 4.5 | 1 | 7 | 599 → 595.5 に寄る |
| 0.5 (Pool の余白 40、Task の余白 0) | 1 | 0 | 直線。false の余白 40 はバッファにも仮想要素にも使われない |

E はすべての条件で直線 (長さ 200)。仮想要素は libavoid では他の図形と同じ障害物でバッファ B だけ離される。X はピンから B 以内 (d < B) に入ると帯の外 (ピンから B) まで寄せられ、迂回は往復で最大 2B (B = 0.5 で 1px、B = 4.5 で 9px)。d ≥ B なら迂回なし。横線の仮想要素 (南北の接続点) の近く、同じ Pool に多数の接続点がある実図、仮想要素どうしが近接する場合 (角の近くの 2 接続点) は測っていない (§9)。

### 4.5 15b で期待値を変えた結合試験

`第三者の辺は余白4の帯を避けて禁止領域の境界から0_5離れる` (B = 0.5、経路 (102, 40) → (102, 58) → (104.5, 58) → (104.5, 162) → (102, 162) → (102, 180)) と `離れた図形の余白が探索用バッファと経路に与える影響を記録する` (B-06。バッファ 4.5 / 20.5 / 4.5、経路は 15b と同じ) は変更後も成功している。後者の「false 余白 20 (辺の端点、バッファに数えない)」は、false の図形 X [1000, 1000, 40, 40] が仮想要素 `__end__X#WEST#1000.0,1020.0` で表されるようになったが、対象の辺 (直接接続・第三者の通過) の経路とバッファ (4.5) は変わらない。

## 5. 受入試験 3 項目の対応

| 受入項目 | 確認したこと | 試験 |
|---|---|---|
| 実プロセスで四方向の始点・終点、false 同士、true/false 混在。本体矩形の外周と端点の一致、最初と最後の有効線分の方向 | 始点・終点が接続点 (= 本体の辺上の点) に一致し、最初の有効線分が接続元の `side` の外向き、最後の有効線分が接続先の `side` の逆向きに進むこと、全区間が水平・垂直、`RouteConstraints.check` の再検証に違反なし、配線前後でノードとポートが不変、を各辺で検査 (`assertConnected`、`assertValidated`)。子ノードの並び (true の図形 → 接続点の仮想要素 → 必須点の仮想要素) とバッファも固定 | `LibavoidEdgeRouterPassableIntegrationTest`: `四方向の始点_Poolの各辺の中央から出る`、`四方向の終点_Poolの各辺の中央に入る`、`false同士_PoolからLaneへ`、`true_false混在_TaskからPoolへ_PoolからTaskへ_TaskからTaskへ`、`trueが0件の要求_PoolからLaneへ`、`小数座標の接続点と余白40のfalse`、`Poolの中のTaskからPoolの外周へとPoolの外へ_実図に近い形` |
| 同一グラフに Pool への接続辺と内部を横切る別の辺。後者は Pool 内部の必須点を持つ VIA でも確認。仮想要素近傍の迂回量・失敗有無を記録 | 共通例 P1 の flow-001 (T → P 外周) と flow-004 (T → U、P 内部の必須点) を同じ `RoutingRequest` で配線し、両方が成功、flow-004 が必須点を頂点として P の内部を横切ること、1 起動、再現性 (5 回) を確認。AUTO の横断 (flow-003) でも確認。迂回量は B = 0.5 と 4.5 で d を変えて記録し、失敗なしと制約遵守を必須、迂回の上限 (2B 以内) を検査 | `共通例P1_Poolへの接続辺とPool内部の必須点を通るVIAを同じグラフで配線する`、`Poolへの接続辺とPool内部を横切るAUTO辺を同じグラフで配線する`、`仮想要素の近くを通る別の辺の迂回量を記録する_バッファ0_5`、`…_バッファ4_5`、`余白の大きなfalseでも仮想要素の迂回はバッファで決まる` |
| 同一ピンへの複数辺、自己ループ、既存 VIA 仮想要素との混在、true が 0 件。位置変化、内部 ID 漏れ、プロセス異常 | 同一ピンは仮想要素 1 つ・ポート 1 つを 2 辺が共有 (`assertSame`)。別々の接続点の自己ループは配線可、同じ接続点の自己ループは true のノードと同じグラフ全体の `PROTOCOL_ERROR` (種別と文言を true の場合と比較)。VIA の仮想要素との混在、VIA の端が false。全試験で配線前後の `GeometrySnapshot` が等しいこと、理由と警告に `__end__` / `__via__` が出ないこと、グラフ全体の失敗が (自己ループの `PROTOCOL_ERROR` 以外) ないことを検査 | `同一ピンへの複数辺は1つの仮想要素と1つのポートを共有する`、`角の接続点を東と北で指す2辺は別の仮想要素になる`、`自己ループ_別々の接続点と同じ接続点`、`同じ接続点に戻る自己ループはtrueのノードと同じくグラフ全体のPROTOCOL_ERRORになる`、`既存のVIA仮想要素との混在_…`、`VIAの端が通過可能なノードの接続点でも配線できる`、`拒否した辺の接続点には仮想要素を作らず正常な辺だけを配線する`、`同じ要求を繰り返すと同じ経路になる` |

## 6. 追加・書き換えた試験 (+33。うち結合 +20)

| クラス | 追加 | 内容 |
|---|---:|---|
| `ElkGraphMapperTest` (プロセスなし) | +4 (2 件を書き換え) | false の本体が `ElkNode` にならないこと、端点にならない false は仮想要素もないこと、仮想要素の寸法とピン (四方向、絶対位置)、同じ接続点の共有と向きの区別 (角)、内部 ID の希望名と別名 (`~2` まで飛ぶ場合)、バッファと事前拡張に false が入らないこと (true にすると 20.5)、ルートの大きさ |
| `ViaPlanTest` (プロセスなし) | +4 | 配線する辺の端点にだけ仮想要素を発行し対応表で元に戻すこと (VIA の表は従来どおり、経路を分割しない、`Graph.endpointDummies` は同じ物)、配線する辺に含まれない辺には作らないこと、同じ接続点の集約と向きの区別と入力順非依存、利用者の ID との衝突の別名 |
| `LibavoidEdgeRouterTest` (模擬) | +5 | グラフに本体がなく仮想要素のピンに辺が接続すること、最後の区間の向きの違反を元のノード ID で拒否すること、仮想要素とポートの移動の `PROTOCOL_ERROR` の文言 (元のノード ID と接続点、内部 ID なし)、VIA の端が false でも区間は元の接続点で検証すること (区間は増えない、ずれの文言)、拒否した辺には仮想要素を作らないこと |
| `LibavoidEdgeRouterPassableIntegrationTest` (実プロセス、新設) | +20 | §5 のとおり |

書き換えた 2 件 (15b が「現行では」として固定したもの)。`通過可能なノードも現行では本体をElkNodeにしポートは本体の辺に置く` → `通過可能なノードの本体はElkNodeにせず使う接続点にだけ仮想要素を置く`。`余白20のfalseの図形を追加してもバッファは4_5のままで本体をそのまま渡す` → `余白20のfalseの図形を追加してもバッファは4_5のままで本体は登録しない`。座標・バッファの期待値は手計算で決めた。

変異 (本番コードを意図的に壊して試験が失敗することを確認。スクリプトは `/tmp/opencode/15c-mutation.sh`、結果は `15c-mutation/run2.txt`。単体 5 クラス `ElkGraphMapperTest`、`ViaPlanTest`、`LibavoidEdgeRouterTest`、`LibavoidEdgeRouterViaTest`、`ThroughDirectionTest` と結合 1 クラスで実行)。false の本体を登録する (10 件失敗)、縦線と横線を入れ替える (71 件)、ポートの参照先を仮想要素に切り替えない (13 件)、`describeNode` が仮想要素を元に戻さない (1 件)、バッファに false の余白を数える (5 件)、拒否した辺にも仮想要素を作る (単体 1 件 + 結合 1 件)、同じ接続点をまとめない (2 件)、ルートの大きさに仮想要素を含めない (1 件)。変異なしでは 0 件。壊したあとはすべて元に戻し、最終の検証 (§7) は戻した状態で実行した。

## 7. 検証

| コマンド | 結果 |
|---|---|
| `mvn -f engine/pom.xml clean verify` (着手前、15b の変更を含む) | 690 件、失敗 0、エラー 0、スキップ 0 |
| `mvn -f engine/pom.xml test -DexcludedGroups=integration` | 627 件 (着手前 614 から +13)、失敗 0、エラー 0、スキップ 0 |
| `mvn -f engine/pom.xml test -Dgroups=integration` | 96 件 (`LibavoidEdgeRouterIntegrationTest` 21、`LibavoidEdgeRouterPassableIntegrationTest` 20、`LibavoidEdgeRouterViaIntegrationTest` 13、`ViaFeasibilitySpikeTest` 15、`ViaVerificationSpikeTest` 8、`ViaMixedSpikeTest` 19。着手前 76 から +20)、失敗 0、エラー 0、スキップ 0 |
| `mvn -f engine/pom.xml clean verify` (最終) | 723 件 (着手前 690 から +33)、失敗 0、エラー 0、スキップ 0 (45 クラス。`surefire-reports` の `tests` 属性の合計と一致。`/tmp/opencode/15c-verify-final.log`) |
| `mvn -f engine/pom.xml javadoc:javadoc` | 16 warnings。すべて validation (`Diagnostic`、`DiagnosticCode`、`FixedEdge`、`FixedEnd`、`FixedRouteValidator`、`Severity` の公開メソッドの `@return` 欠落)。routing は 0 |
| `git diff --check` | 指摘なし |
| `git status --short` | 15b の変更 (変更 56・削除 3・新規 2) に加えて、本タスクの分は変更 16 (本番 5: `ElkGraphMapper`、`ThroughDirection`、`ViaPlan`、`ViaRouting`、`LibavoidEdgeRouter`。試験 3: `ElkGraphMapperTest`、`ViaPlanTest`、`LibavoidEdgeRouterTest`。設計書 7 と `engine/README.md`。うち 15b と同じファイルは本番 4・試験 3)、新規 3 (`EndpointDummy.java`、`LibavoidEdgeRouterPassableIntegrationTest.java`、本結果書)。`?? .vscode/` は着手前からあり、触れていない |
| `grep -rn -E '\bRoutingShape\b\|\bObstacle\b' engine/src` | 0 件 |
| 設計書のタスク番号 (`grep -n -E '14a\|15[a-j]' docs/design/engine/**.md docs/design/engine/*.md \| grep -v 結果書へのリンク`) | 0 件 (結果書へのリンクは `libavoid.md` の `docs/plans/15c-passable-endpoints-result.md` の 1 箇所だけ) |

## 8. 変更ファイル一覧

本番 (engine/src/main/java/io/github/tsuyoshioiwa/pdk/routing/libavoid/)。

| 処置 | ファイル |
|---|---|
| 新設 | `EndpointDummy.java` |
| 変更 (ロジック) | `ElkGraphMapper.java` (false を登録しない、接続点の仮想要素、`portFor`、ルートの大きさ、`toElk` の入口)、`ViaPlan.java` (`build(request, active)`、対応表、`Graph.endpointDummies`)、`ViaRouting.java` (`ViaPlan.build` の引数、`describeNode`)、`ThroughDirection.java` (`lineBody(Point, Side)`) |
| 変更 (Javadoc のみ) | `LibavoidEdgeRouter.java` (クラスと `launch` の説明) |

試験 (engine/src/test/java/io/github/tsuyoshioiwa/pdk/routing/libavoid/)。

| 処置 | ファイル |
|---|---|
| 新設 | `LibavoidEdgeRouterPassableIntegrationTest.java` |
| 変更 | `ElkGraphMapperTest.java` (+4、2 件を書き換え)、`ViaPlanTest.java` (+4)、`LibavoidEdgeRouterTest.java` (+5) |

文書。

| 処置 | ファイル |
|---|---|
| 変更 | `docs/design/engine/routing/libavoid.md` (ELK のグラフへの変換、新設「接続点の仮想要素 (`EndpointDummy`)」、探索用バッファの表と実プロセスでの確認、`launch` の処理順、守る条件に 3 行、`Moved` の文言、備考、関連資料)、`routing/via.md` (責務の一覧、変更対象と確認する試験、展開の発行手順と希望名、グラフの並び、守る条件に 1 行、`toFailure` の文言、内部 ID の一覧。`#el-の例外の分類-…` のリンクを `#elk-…` に修正)、`routing/overview.md` (1.4 対応状況、4.2 保証範囲に 1 行、6.3 既知の制約の 2 項、関連資料)、`routing/contract.md` (図形 `Node` の false の扱い、関連資料)、`routing/developer-guide.md` (責務の一覧、変更対象と確認する試験、VIA の実装、守る条件、エラーの文言、備考、関連資料)、`routing/constraints.md` (備考の自己ループ)、`docs/design/engine/README.md` (索引の 5 行)、`engine/README.md` (§6 の冒頭、クラス一覧、実装済みの動作に 1 行、コマンドの結合試験クラス、15b の節の未実装の行、新設「通過可能な接続先の実装 (15c、2027-01-01)」、未検証) |
| 新設 | `docs/plans/15c-passable-endpoints-result.md` (本書) |

`layout`、`application`、`validation` の Java は変えていない。`docs/plans/14-15-progress.md`、`.vscode/`、`docs/adr/` には触れていない。

## 9. 未検証事項

- 迂回量を測ったのは Pool の EAST 辺の縦線の仮想要素 1 種、バッファ 0.5 と 4.5 の 2 条件、X が縦に抜ける形だけ。横線の仮想要素 (南北の接続点) の近く、同じ Pool に多数の接続点がある実図、仮想要素どうしが近接する場合 (角の近くの 2 接続点、隣り合う Lane の境界上の接続点)、バッファが 4.5 を超える場合 (余白 20 の true の Task が端点になると B = 20.5 で、仮想要素の帯も 20.5 広がる) は未測定。
- 仮想要素を介した経路の見た目。自己ループや Pool の下端に沿う経路は 0.5px の段差 (例: (0, 200) → (−0.5, 200) → (−0.5, 201)) を持つ。SVG での描画とはまだ確認していない (render 未実装)。
- 別 OS の server (macOS / Windows) での追試はしていない (実行環境は Linux 版のみ)。
- layout の出力 (コンテナの外周の辺の中央の接続点) から `RoutingRequest` を組み立てる工程は application 未実装。本タスクの入力は試験データ。
- 同じ接続点に戻る自己ループがグラフ全体の `PROTOCOL_ERROR` になる挙動を変えるかどうか (辺単位の失敗にする、起動前に拒否する、など) は判断していない。true のノードでも同じで、15c の範囲外 (§10 の 2)。

## 10. 既存の文書やコードの矛盾 (本タスクで確認したもの)

1. 15b の結果書 §10・`routing/libavoid.md` の「設計 (実装後)」、`routing/overview.md` 1.4 の「探索は未実装」、`engine/README.md` の「現行の未実装 (後続タスク)」は、本タスクで実装したので現行契約に移した。15b の結果書は完了時点の記録なので書き換えていない。
2. 同じポートに戻る自己ループについて、`routing/overview.md` 6.3 と `routing/developer-guide.md` の備考は「長さ 0 や帯の中で折れ返す経路が返ると `UNSATISFIABLE_CONSTRAINT` になる」「実プロセスが自己ループに返す経路は未確認」と書いていた。実プロセス (libavoid-server v0.3.1 Linux 版) では、ポートから同じポートへの辺は 2 点未満の経路で返り、ELK が `IllegalStateException` を投げるため、グラフ全体の `PROTOCOL_ERROR` になった (同じグラフの正常な辺も返らない)。`UNSATISFIABLE_CONSTRAINT` になるのは模擬応答のときだけ。true のノードでも同じ。該当する文書 (overview 6.3、developer-guide の備考、constraints の備考、libavoid の備考、engine/README の未検証) に実測を記録した。`LibavoidEdgeRouter` のクラス Javadoc の「`NO_ROUTE` は返さない (経路探索の失敗は障害物を横切る直線として返り、`UNSATISFIABLE_CONSTRAINT` として検出される)」は、この場合 (応答が 2 点未満) には当てはまらず `PROTOCOL_ERROR` になる。ADR-0003 決定3 の改訂が必要かは管理側の判断 (§12)。
3. 設計書の見出しアンカーで「・」を含むもの (`#座標・境界`) と含まないもの (`#復元再検査-viaroutingrestore`) が混在している。GitHub が「・」を除去するかどうかは確認していないので、どちらが正しいかは未確認。本タスクは新規のリンク (`#接続点の仮想要素-endpointdummy`) を「・」なしで追加し、既存の混在には触れていない。
4. 15b の結果書 §12 は `LibavoidEdgeRouterIntegrationTest.離れた図形の余白が…` の「false の図形を辺の端点にする条件」について「探索の結果 (経路の記録) が変わり得る」としていた。変更後もバッファの期待値 (4.5) と対象の辺の経路は同じだった (§4.5)。

## 11. 15b と合わせた完了の可否

15b (公開型の統一、端点検査と禁止領域の判定の分離、探索用バッファの定義) と 15c (false の本体を登録せず接続点に仮想要素を置く) で、ADR-0020 決定1・3 と「影響と検証事項」の実装が揃った。Pool の外周への接続 (T → P 外周) と、Pool の内部の必須点を通る VIA (T → U) が同じグラフで配線できることを実プロセスで確認した (§4.2)。15b の時点で未実装だった部分は残っていない。公開契約は 15b から変わっていない。**15b と合わせて完了扱いにできる**、と判断する。

残る未検証 (§9) は迂回量の測定条件の偏りと別 OS の追試で、完了の妨げではない。

## 12. ADR が必要と判断した点

- **同じポートに戻る自己ループの失敗の単位。** 実プロセスではグラフ全体の `PROTOCOL_ERROR` になり、同じグラフの他の辺も返らない (ADR-0002 決定5 の「グラフ全体の失敗では個別結果を返さない」に従った結果)。これは配線エンジンの応答形式の問題で、経路が存在しないこと (ADR-0003 決定3 の「`NO_ROUTE` は返さない」) とは意味が違う。同じ接続点に戻る辺を起動前に辺単位で拒否するか、現状 (グラフ全体) のまま ADR-0003 決定3 に記録するかは、layout が自己ループの両端を同じ辺にしない (layout の `ConnectionResolver` は両端とも明示された場合はそのまま返す) ことと合わせて判断する必要がある。15c は挙動を変えていない。記録を推奨する。
- **仮想要素の内部 ID の希望名 `__end__{ノード ID}#{向き}#{x},{y}`** は ADR-0011 決定6 の「希望名は生成物の元になる ID から決める」の範囲内だが、ADR-0011 は VIA の生成物 (`{辺}#{k}`、`__via__{辺}#{i}`) しか例示していない。ADR-0020 の改訂時に「接続点の仮想要素の内部 ID も同じ規則で発行する」を追記すればよいと判断する (新しい ADR は不要)。
- **同じ `Endpoint` を 1 つの仮想要素にまとめる**こと (2.3) は実装の選択で、ADR-0020「影響と検証事項」の「接続点に仮想ノードを置く方法」の範囲内。
- 上記以外で採択済み ADR の範囲を超える判断はなかった。探索用バッファの定義は 15b の引継ぎどおり (ADR-0006 決定6 の差分としての記録は 15b の結果書 §13 の推奨のまま)。

## 13. 関連資料

- [15c-passable-endpoints.md](15c-passable-endpoints.md) (指示書)、[14-15-implementation-plan.md](14-15-implementation-plan.md) (共通例 P1)、[15b-node-migration-result.md](15b-node-migration-result.md) (直前の結果、引継ぎ)、[14a-contracts-result.md](14a-contracts-result.md) (差分表 M13・M14・M20、T7・T9)。
- [ADR-0020](../adr/0020-routing-node-policy.md)、[ADR-0021](../adr/0021-routing-execution-policy.md)、[ADR-0011](../adr/0011-id-policy.md)、[ADR-0012](../adr/0012-via-routing.md)、[ADR-0003](../adr/0003-java-diagram-engine.md)、[ADR-0006](../adr/0006-java-diagram-engine.md)。
- [ELK Libavoid との接続](../design/engine/routing/libavoid.md)、[必須通過点 (VIA) の配線](../design/engine/routing/via.md)、[配線 (routing) の概要](../design/engine/routing/overview.md)、[配線 (routing) 開発者向け](../design/engine/routing/developer-guide.md)、[配線の入出力と公開契約](../design/engine/routing/contract.md)、[エンジン開発ガイド](../../engine/README.md) の「通過可能な接続先の実装 (15c、2027-01-01)」。
- 後続は [15i](15i-application-flow.md) (工程の接続)、[15j](15j-integration.md) (実プロセス結合試験と設計書の同期。layout の出力からの組み立て)。
