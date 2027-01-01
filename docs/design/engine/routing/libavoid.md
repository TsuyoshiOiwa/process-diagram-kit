# ELK Libavoid との接続 (routing.libavoid)
対象　`io.github.tsuyoshioiwa.pdk.routing.libavoid` のうち ELK との接続。`EdgeRouter` の実装 `LibavoidEdgeRouter` (公開) と、パッケージ私有の `ElkGraphMapper`、`ElkLayoutInvoker`、`EndpointValidator`、`RouteValidator`、`LibavoidFailureClassifier`、`GraphFailure`、`LaunchResult`。VIA の展開・復元・再検査・再探索と、仮想要素 (`ViaDummy`、通過可能なノードの接続点の `EndpointDummy`) の内部 ID の発行と復元は [必須通過点 (VIA) の配線](via.md)。処理の全体像は [配線 (routing) 開発者向け](developer-guide.md)。
[エンジン設計の索引](../README.md) へ戻る。

## 責務と境界

- 呼び出し側は application。`new LibavoidEdgeRouter()` で既定、`withProcessTimeout(Duration)` でプロセス期限を変える。
- ELK 固有の型 (`ElkNode`、`ElkPort`、`ElkEdge`、`LibavoidOptions` など) はこのパッケージ内で変換し、外へ公開しない。libavoid を別のライブラリへ置き換える場合も変更はここに閉じる (ADR-0001)。
- 連携方式。Java 側が JAR 内蔵のネイティブ実行ファイル `libavoid-server` を一時ファイルへ展開して起動し、標準入出力でグラフと経路をやり取りする。1 回の要求でグラフ全体を渡し、結果は入力の辺一覧から組み立てる。VIA の再探索では候補 1 つにつき 1 回ずつ、最大 16 回起動する。
- 判定のうち接続点の辺上の判定 (`Endpoint.isOnEdge`)、禁止領域・出口規則・接続方向 (`RouteConstraints`)、線分と矩形の交差 (`Intersections`) はこのパッケージの外に置く。ここは ELK への変換、応答の読み取り、端点の補正、失敗の分類、理由の文言の組み立てを担う。
- validation (`FixedRouteValidator`) はこのパッケージに依存しない。

## 契約

### `LibavoidEdgeRouter` の公開面

- `implements EdgeRouter, AutoCloseable`。インスタンスは不変。`DEFAULT_PROCESS_TIMEOUT` = 10 秒 (ELK の `processTimeout` の既定値)。`withProcessTimeout(Duration)` は期限だけを変えた別のインスタンスを返す。ELK へ渡す期限はミリ秒に変換し、0 以上 `Integer.MAX_VALUE` 以下に丸める (`timeoutMillis`)。負数 → 0、0.5ms → 0 (ミリ秒未満は切り捨て)、10 秒 → 10000、30 日 → 2147483647。失敗の分類 (`LibavoidFailureClassifier`) は変換前の `Duration` と経過時間を比べるため、丸められた場合は ELK へ渡す期限と分類に使う期限が一致しない (備考)。
- スレッド安全。配線は JVM 内で直列化する (ELK のプロセスプールが静的に共有されるため、静的な排他 `LOCK` で `route` と `close` を直列化する)。`LOCK` は `route()` 全体で保持し、VIA の再探索中も解放しない。
- ELK のプロセスプールは試行 (起動) ごとに `launch` の `finally` で破棄する (`disposePool`。プロセス終了、一時ファイル削除、Watchdog スレッドの停止)。`route()` の `finally` でもう一度破棄する (例外経路の保証)。再現性を優先する (ADR-0003 決定1)。`close()` は冪等で、`route` のあとは通常不要。後始末の失敗 (`RuntimeException`) は配線結果に影響させない。
- 処理は 2 つの層に分ける。`launch(nodes, ViaPlan.Graph)` は 1 試行のプロトコル層 (変換、起動、プロセスの破棄、ノード不変の確認、応答の形式) を担い、辺ごとの経路 (`LaunchResult.Launched`) か構造化したグラフ全体の失敗 (`LaunchResult.Failed`、`GraphFailure`) を返す。辺ごとの意味の検証、VIA の復元、結果の組み立ては `ViaRouting` が行う ([VIA](via.md))。
- `COORDINATE_OFFSET` = 1000.0。グラフ全体に加える平行移動量 (下記)。パッケージ私有の定数 (`static final`。公開 API ではない)。

### ELK のグラフへの変換 (`ElkGraphMapper`)

- true の `Node` は 1 つの `ElkNode` にする (ポートを持つノードは本体、持たないノードは事前拡張。下記「探索用バッファ」)。クラスタは使わない。ポートを持てるのは、辺の端点になる true の `Node` と仮想要素 (VIA の必須点の `ViaDummy` と、通過可能なノードの接続点の `EndpointDummy`。いずれも余白 0) だけ。`identifier` には `Node.id().value()`、仮想要素の内部 ID、`EdgeId.value()` をそのまま設定する (ELK 0.12.2 の `LibavoidServerCommunicator` は `identifier` を server に送らず、整数の連番で対応付ける。ADR-0011 決定8)。
- **通過可能なノード (false) の探索用の表現** (ADR-0020「影響と検証事項」)。`obstacle` が false の `Node` の本体は探索用の矩形に登録しない (本体を渡すと探索が本体を避けて、Pool の内部を横切る経路が見つからなくなる)。辺の端点にならない false のノードは仮想要素も作らない。辺の端点になる false のノードは、使う接続点 (配線する辺の `Endpoint`) ごとに VIA の A-line を応用した仮想要素 `EndpointDummy` を 1 つ置く (下記「接続点の仮想要素」)。false の余白は探索用バッファにも事前拡張にも仮想要素にも使わない。
- ルートの設定。`OMIT_NODE_MICRO_LAYOUT` = true、`EDGE_ROUTING` = `ORTHOGONAL`、`DEBUG_MODE` = false、`SHAPE_BUFFER_DISTANCE` = 探索用バッファ (既定値 4 には依存しない)。`PROCESS_TIMEOUT` は `LibavoidEdgeRouter` が設定する。
- `Endpoint` はノードに属する `ElkPort` にする。ポート座標は親ノードの相対座標に直し、`Side` は `PortSide` に変換する。寸法は 0 × 0。同じ `Endpoint` (ノード ID・位置・向きが等しい) を共有する辺は 1 つのポートを共有する。
- ルートの子ノードは、元の図形のうち true のもの (入力順)、接続点の仮想要素、VIA の仮想要素、の順。ルートの大きさは true の図形と接続点の仮想要素を囲む大きさにする (VIA の仮想要素は必須点の位置に置かれ図形の外に出ることがあるが、大きさには含めない。従来どおり)。
- `RouteRequest` はポート間の `ElkEdge` にする。1 グラフを 1 回の `layout()` にまとめる。配線対象の辺 (`routable`) の順序を保つ `Map<EdgeId, ElkEdge>` を返す。
- `Mapped(root, edges, beforeLayout)`。`beforeLayout` は `GeometrySnapshot` (配線前のノードとポートの位置・寸法)。`differenceFrom` はビット単位 (`Double.doubleToLongBits`) で比較し、`-0.0` の違いも検出する。
- `readRoute(ElkEdge, offset)` は `RouteRead` を返す。セクションが 1 つなら `Present` (最初のセクションの始点・折れ点・終点を並べ、平行移動を戻す)、なければ `Missing`、2 つ以上あれば `Duplicated(個数)` (ADR-0012 決定9)。座標が有限でなければ `IllegalArgumentException` (`Point` の構築時)。

### 接続点の仮想要素 (`EndpointDummy`)

通過可能なノード (Pool・Lane など) の接続点を ELK のグラフで表す仮想要素。VIA の必須点の仮想要素 (`ViaDummy`。A-line) を応用するが、ピンは 1 つだけである。

- 置く場所。配線する辺 (起動前検査を通った AUTO と VIA) の両端のうち false のノードを指す `Endpoint` ごとに 1 つ。同じ `Endpoint` (ノード ID・位置・向きが等しい) を複数の辺が共有するときは 1 つにまとめ、ピンも共有する (true のノードの同じ接続点が 1 つのポートを共有するのと同じ)。向きが違えば別の `Endpoint` なので別の仮想要素になる (角の接続点を東と北で指す 2 辺など)。起動前検査で拒否した辺の接続点には作らない。順序は辺の入力順 (辺ごとに接続元、接続先) で最初に現れた順。
- 形状。東西の接続点 (`side` が EAST / WEST) は幅 0 × 高さ 1 の縦線、南北の接続点は幅 1 × 高さ 0 の横線 (`ThroughDirection.lineBody(Point, Side)`)。中心を接続点に一致させる。両軸 0 にはしない (幅 0 の南北ピン、高さ 0 の東西ピンは server が異常終了させる)。ピンは指定された辺の中央に 1 つで、座標は接続点そのもの。余白は 0。
- 辺の端はこのピンに接続する。辺の `RouteRequest` (元の `Endpoint`、元の `EdgeId`) は変えないので、復元は元の `EdgeId` と実座標で行われ、`RouteValidator` と `ViaRouting.restore` の検証は元のノードの ID と本体で行われる。VIA の必須点・経路分割数には数えない (VIA の辺の端が false のノードでも区間は増えない)。
- 内部 ID。`IdIssuer` の図形の名前空間で、希望名は `__end__{ノード ID}#{向き}#{x},{y}`。接続点だけから決まるので辺の入力順に依存し、利用者のノード ID (VIA の仮想要素 `__via__…` を含む) と衝突した生成物だけが `~n` の別名になる。対応表は `ViaPlan.endpointDummies()` / `endpointOf(NodeId)` で、試行ごとに同じものを使う。理由の文字列には出さず、`ViaRouting.describeNode` が「ノード P の EAST 辺の接続点 (500.0, 100.0) (仮想要素)」に戻す。
- 探索への影響。仮想要素は libavoid では他の図形と同じ障害物で、バッファ B だけ離される。ピンから出る辺・入る辺は影響を受けない。仮想要素の近く (縦線なら x ∈ [接続点の x − B, 接続点の x + B]、y ∈ [接続点の y − 0.5 − B, 接続点の y + 0.5 + B]) を通る別の辺は、その帯の外へ迂回する (実測は下記「実プロセスでの確認」)。迂回量ゼロは保証しない。

### 探索用バッファ (ADR-0006 決定6、ADR-0007 決定5)

探索の最小すき間 `SEARCH_GAP` G = 0.5 px。バッファ B は `shapeBufferDistance(nodes, edges)` = 辺の端点になる (ポートを持つ) ノードのうち `obstacle` が true のものの「余白 + G」の最大値 (余白がすべて 0 なら 0.5、該当するノードがなければ 0.5)。常に正 (0 を指定すると server が異常終了することがある)。false のノードの接続点の仮想要素は余白 0 で、バッファの算出にも事前拡張にも入らない。

| 対象 | libavoid に渡す矩形 |
|---|---|
| `Node` (true、辺の端点 = ポートを持つ) | `body()`。ポートは本体の辺上 (余白込みの矩形を渡すと端点がその辺へ動く)。余白はバッファ B で一律に確保する |
| `Node` (true、端点にならない) | `body().expand(preExpansion(margin, B))`。`preExpansion` = max(0, margin + G − B) (余白がポートを持つ true のノードの最大余白以下なら 0) |
| `Node` (false、辺の端点) | 登録しない。使う接続点に仮想要素 (幅 0 × 高さ 1、または幅 1 × 高さ 0) を置く。余白は使わない |
| `Node` (false、端点にならない) | 登録しない。仮想要素もない |
| PDK の検証用矩形 (true だけ) | `forbidden()` = `body().expand(margin)` (要求された余白そのまま) |

- バッファはグラフ全体に一律 (ELK 0.12.2 にはノード単位の余白を渡す手段がない)。離れた場所の図形の大きな余白をバッファに反映させると他の場所の通過を妨げるので、ポートを持たない true のノード (端点にならない注釈など) だけを事前拡張し、バッファには含めない (06 B-06)。ポートを持つノードは事前拡張すると端点が余白込み矩形の辺へ動くので渡せず、バッファで余白を確保する (06 A-08)。
- 探索時に要求余白へ G を加えることで、経路が禁止領域の境界付近を通過した際の丸め誤差による誤検出を抑制する。G は探索用の調整値であり、返却経路の最低離隔距離として保証しない (`RouteConstraints.check` は G を含めた距離を検査しない。接続先ノードの出口区間は禁止領域内の通過を許容する)。配線結果の検証には要求された余白だけを使う。
- この実装が受け入れる制約 (帯 [B, 2B) では直接接続も通過もできないことがある、余白 0 では線がノードの境界から 0.5px を通る、バッファは一律なので小さいノードは「最大の余白 + 0.5」だけ離される、など) は ADR-0006「この決定が受け入れる制約」と [エンジン開発ガイド](../../../../engine/README.md) の「ADR-0006 の実装と実測」。
- 実プロセスでの確認 ([エンジン開発ガイド](../../../../engine/README.md) の「ADR-0006 の実装と実測」)。第三者の辺が true の A (余白 4、端点にならない) の帯を横切るとき、A は 4 だけ事前拡張して渡されバッファは 0.5 で、経路は禁止領域の境界から 0.5 離れる (旧実装のバッファ 4.5 と同じ結果)。離れた true の図形 (余白 20、端点にならない) を追加してもバッファは 4.5 のままで、false なら余白 20 でもバッファも矩形も変わらない。離れた図形を辺の端点にすると、true の余白 20 はバッファに反映され (20.5)、false の余白 20 は数えない (4.5)。
- 通過可能なノードでの実プロセス (`LibavoidEdgeRouterPassableIntegrationTest`。記録は [エンジン開発ガイド](../../../../engine/README.md) の「通過可能な接続先の実装」)。false の Pool の四辺の中央から出る辺・入る辺、false 同士 (Pool → Lane)、true/false 混在、true が 0 件の要求のいずれも B = 0.5 (ポートを持つ true の余白 0 + G) で配線でき、始点・終点は本体の辺上の接続点に一致し、最初と最後の有効線分は指定方向だった。Pool への接続辺 (T → P の WEST 辺) と P の内部の必須点を通る VIA 辺 (T → U) を同じグラフで配線でき、VIA 辺は P の内部を迂回なく直進した (共通例 P1)。仮想要素の近くを通る別の辺 (Pool の中の Task から上の Task へ縦に抜ける辺。ピンから d だけ離れた直線) は、d ≥ B なら迂回なし、d < B だと帯の外 (ピンから B) まで左へ寄せられ、迂回は往復で最大 2B (B = 0.5 で 1px、B = 4.5 で 9px)。

### レイアウト呼び出し (`ElkLayoutInvoker`)

プロセスを起動する唯一の地点。`DEFAULT` は先に `LayoutMetaDataService.getInstance()` を呼んでから `new LibavoidLayoutProvider().layout(root, new NullElkProgressMonitor())` を実行する。OSGi 外ではこの呼び出しが `ElkReflect` の clone 関数を登録し、ないと `layout()` 内の余白計算が `IllegalStateException` で失敗する (ELK 0.12.2 で確認)。メタデータは JDK の `ServiceLoader` 経由で読み込まれ、`ElkServicePlugin` (OSGi) は不要。失敗した場合は ELK の例外をそのまま投げる。

### 接続点の検証 (`EndpointValidator`)

`validate(Endpoint, Map<NodeId, Node> nodesById)` は不正な場合だけその理由を返す。配線を呼ぶ前に判定し、そのエッジだけの `INVALID_ENDPOINT` にする。libavoid-server はポートを「ノードの指定した辺上の相対位置」として解釈し、向きと座標が合っていない接続点を渡すと黙って別の位置に接続されるためである。余白は本体に含めない (余白を加えた矩形の辺と比べると、余白があるノードの正しい接続点まで弾かれる)。`nodesById` は要求の全ノード (`RoutingRequest.nodesById()`) で、`obstacle` が false のノードも true と同じ規則で検査する (ADR-0020 決定1・3)。文言は「エラーの種別と文言」。

### 経路の検証 (`RouteValidator`)

- `snapEndpoints(RouteRequest, Polyline)` は始点・終点を接続点に合わせる。X・Y ともに接続点との差が `Endpoint.TOLERANCE` 以下の端点だけを要求の座標に置き換え、中間点はそのまま保つ。許容誤差を超えた端点は置き換えない。`route` は変更しない。
- 平行移動して渡して戻すと小数を含む座標に丸め誤差が生じる (例: `100.1 + 1000 - 1000` = `100.09999999999991`)。そのまま検証すると接続点に一致している始点・終点が接続元・接続先の内部に入ったと判定されるため、検証の前に合わせる (ADR-0004 決定1)。矩形の縮小や座標の丸めは行わず、内部判定は厳密なまま使う。この補正は ELK の応答のためだけのもので、利用者が指定した FIXED の固定経路には適用しない。
- `validate(RouteRequest, Polyline, List<ForbiddenArea>)` は違反している場合だけその理由を返す。判定は `RouteConstraints.check` ([経路の検証](constraints.md)) に委譲する。文言は「エラーの種別と文言」。境界への接触は違反としない (許容接触を業務上の規則で判断するのは validation の責務)。`areas` は true のノードの分だけ (`RouteConstraints.forbiddenAreas` が選ぶ)。

## 処理

### `launch` の処理順 (プロトコル層)

`LibavoidEdgeRouter.launch(nodes, graph)` の処理。AUTO だけの要求も VIA を含む要求も、1 試行 (1 回のプロセス起動) はこの手順を通る。要求全体の進行 (空グラフ、起動前検査、復元、再探索、結果を入力順に並べる) は `ViaRouting.route` ([VIA](via.md#処理)、[配線 (routing) 開発者向け](developer-guide.md#auto-の処理フロー))。

1. `ElkGraphMapper.toElk` で ELK のグラフに変換し (元の図形のうち true のもの、接続点の仮想要素、VIA の仮想要素、辺は渡された順序。ポートを持つ true のノードは本体、端点にならない true のノードは事前拡張。false のノードの本体は登録しない)、`PROCESS_TIMEOUT` を設定する。
2. `ElkLayoutInvoker.layout` を 1 回呼ぶ。`RuntimeException` は `LibavoidFailureClassifier` が分類し、`GraphFailure.Process` (グラフ全体の失敗) で返す。プロセスは `finally` で破棄する。
3. 配線の前後でノードとポートの位置・寸法を `GeometrySnapshot` で比べ、変わっていれば `GraphFailure.Moved` (`PROTOCOL_ERROR`)。
4. 渡した辺の順に経路を読み出す。次のいずれかなら `GraphFailure` (`PROTOCOL_ERROR`) として返す (その時点で打ち切り、他の辺の経路は返さない)。対象のエッジは内部 ID の `EdgeId` のまま持つ。
   - セクションがない (応答にエッジがない。server は全コネクタを出力するので、欠落は経路探索失敗ではなくアダプターかプロトコルの問題)
   - セクションが 2 つ以上ある (ADR-0012 決定9)
   - 座標が有限でない
   - 補正前の点列が水平・垂直でない (`Polyline.isOrthogonal`、許容 `ORTHOGONAL_TOLERANCE`)
5. `RouteValidator.snapEndpoints` で端点を合わせ、もう一度直交性を検査する。補正で非直交の応答を隠さない (ADR-0004 決定2)。非直交なら `GraphFailure.NonOrthogonal`。
6. 各辺の生の経路と補正後の経路を `LaunchResult.Launched` で返す。辺ごとの意味の検証 (AUTO は手順 7、VIA は [VIA](via.md#復元再検査-viaroutingrestore)) は行わない。

AUTO の辺の検証 (`ViaRouting.runTrial`)。7. `RouteValidator.validate` の結果、違反があればその辺だけ `UNSATISFIABLE_CONSTRAINT`、なければ `Routed` (警告は空)。VIA の区間には `RouteConstraints.check` を適用せず、`RouteValidator.validateSegment` (両端の一致と長さ 0 でない区間) だけを使う (ADR-0012 決定10)。8. グラフ全体の失敗では、すでに判定した辺単位の結果 (起動前拒否を含む) も返さない。9. `ViaRouting.assemble` で入力の辺 (`request.edges()`) の順序に結果を並べる。応答の並びは使わない。結果のない辺があれば `IllegalStateException` (プログラムの誤り)。

## 守る条件

処理を変更しても守る条件と、守らないと起きること。

| 条件 | 守らないと起きること |
|---|---|
| 生の応答の直交性は補正の前に検査する | 端点を接続点に合わせる補正で斜線が水平・垂直に見えることがあり、配線エンジンとの約束が守られていない応答を成功として返す (ADR-0004 決定2) |
| 端点の補正は許容誤差 (`Endpoint.TOLERANCE`) 内だけ。矩形を縮小しない、接続元・接続先ノードを検査から除外しない、中間点を丸めない | 矩形の縮小とノードの除外は内部判定を甘くして境界近くの本当の侵入を見逃す。一律の座標丸めは中間点まで変え、ADR-0002 の「丸めは配線結果の確定時に1回だけ」に反する (ADR-0004 決定4) |
| 検証は要求された余白 (`forbidden()`) そのもので行い、探索用バッファ (`SEARCH_GAP` を含む) と混ぜない | 余白は図形ごとの最低保証距離 (硬い制約)。探索用バッファは探索を調整するための値でグラフ全体に一律 (最大余白 + 0.5) であり、図形ごとの要求余白とは異なる。検証に流用すると、要求を満たす経路を誤って拒否したり、図形ごとの要求余白を正しく判定できなくなったりする (ADR-0006 決定3) |
| 結果は入力の辺一覧から組み立てる。入力にない ID、重複 ID を含めない | 応答の並びは保証されず、呼び出し側が辺と結果を取り違える (ADR-0002 決定5) |
| ポートを持つノードは本体を渡し、余白は `shapeBufferDistance` で表す | 余白込み矩形を渡すと端点が余白込み矩形の辺へ動く (始点 (100,110) が (104,110) になる)。接続点が指定した位置とずれる (ADR-0006 決定6) |
| `shapeBufferDistance` はポートを持つ true のノードの余白だけを数える。false のノードの余白は、バッファにも事前拡張にも加えない | false に大きな余白を与えると、true 側の探索がその余白で妨げられる (帯 [B, 2B) が広がる)。通過可能な図形の余白は適用しないという契約 (ADR-0020 決定1) に反する |
| false のノードの本体は探索用の矩形に登録しない。辺の端点になる false のノードは、使う接続点にだけ仮想要素 (東西は幅 0 × 高さ 1、南北は幅 1 × 高さ 0、指定側のピン 1 つ) を置く。両軸 0 にしない | 本体を渡すと探索が本体を避け、Pool の内部を横切る経路が見つからない (ADR-0020「影響と検証事項」)。幅 0 の南北ピン・高さ 0 の東西ピンは server が異常終了させる (server はピンを「ポート中心 ÷ ノードの幅/高さ」で置く) |
| 仮想要素は配線する辺の端点にだけ作り (拒否した辺の接続点には作らない)、同じ `Endpoint` は 1 つにまとめ、向きが違えば別にする。仮想要素はバッファ・事前拡張・VIA の必須点・経路分割数に数えない | 拒否した辺の接続点に仮想要素があると、配線しない接続点の周辺だけ迂回させられる。まとめないと同じ地点に重なる仮想要素ができ、内部 ID が重複する。向きを区別しないとピンの辺が接続方向と合わず、server が黙って別の位置に接続する |
| 仮想要素の内部 ID は `IdIssuer` で発行し (希望名 `__end__{ノード ID}#{向き}#{x},{y}`、衝突は `~n`)、理由の文字列には出さず `ViaPlan.endpointOf` で元の接続点に戻してから文字列化する。復元と検証は元の `EdgeId`・元のノードの ID と本体で行う | 利用者が `__end__` などを ID に使っているときに文言から ID の境界を復元できない (ADR-0011 決定7)。仮想要素の ID で検証すると、false のノードに禁止領域がないのに接続方向の違反を「仮想要素の ID」で報告したり、VIA の区間が増えたりする |
| `shapeBufferDistance` は常に正 (0 を渡さない) | 0 は server が異常終了することがある (`orthogonal.cpp` の assertion。ADR-0006 決定6) |
| `LayoutMetaDataService.getInstance()` を `layout()` の前に呼ぶ | OSGi 外では `ElkReflect` の clone 関数が登録されず、`layout()` 内の余白計算が `IllegalStateException` で失敗する (ADR-0003 決定6) |
| `omitNodeMicroLayout` = true にし、配線の前後でノードとポートの位置・寸法を比べる | ELK は既定でポート座標を書き換える (`0.0 → -0.0`)。書き換えを許すと接続点が指定辺から外れ、検証が通っても入力と違う図になる (ADR-0003 決定5) |
| 座標系を `COORDINATE_OFFSET` だけ平行移動して渡し、戻す | ルートに親がないとき ELK は原点に幅 0 のダミーノードを 4 つ書き、libavoid はその周囲を障害物として扱う。原点付近の直線が迂回する (ADR-0003 決定4) |
| 配線エンジンのプロセスは試行ごとに生成・破棄し、要求間で再利用しない (AUTO だけの要求は 1 要求につき 1 試行、VIA の再探索は最大 16 試行) | プロセスを再利用した場合に同一入力から異なる経路が返る事象を検証時に観測した (常に起きるわけではない)。原因は未特定で、再現性を優先する (ADR-0003 決定1、ADR-0005) |
| `fixedRoutes` を配線に渡さない | 細い矩形の障害物にすると交差まで禁じられ、接続点に触れるときは経路が直線に退化する (ADR-0003 決定7) |
| 接続点が不正な辺はグラフに渡さず、配線の前に `INVALID_ENDPOINT` として返す。接続点の検査は全ノード (false を含む) で行い、禁止領域は true のノードだけから作る | 向きと座標が合わないポートを渡すと、server は黙って別の位置に接続する。検証で検出できない誤った経路を返す。false の余白を禁止領域に入れると、通過できるはずの経路を誤って拒む |

## エラーの種別と文言

### ELK の例外の分類 (`LibavoidFailureClassifier`)

`classify(RuntimeException failure, Duration elapsed, Duration processTimeout)` は `Outcome(RoutingFailureKind kind, String reason)` を返す。ELK は原因を例外の型では区別せず、ほとんどを `LibavoidServerException` の文言で伝えるため、文言と経過時間で分類する (ELK 0.12.2 の `javap` と実動作で確認)。

| ELK の例外 | 種別 | `reason` の形 |
|---|---|---|
| "Unsupported operating system." / "Libavoid binary could not be located." | `EXECUTABLE_MISSING` | 「libavoid-server の実行ファイルを用意できない: {ELK の文言}」 |
| "Failed to set executable permission for ..." / "Failed to start libavoid server process." | `START_FAILED` | 「libavoid-server を起動できない: {ELK の文言} / 原因: {cause}」 |
| "No output from the Libavoid process. ..." (標準エラー出力なし) | 経過時間がプロセス期限以上なら `TIMEOUT`、満たなければ `ABNORMAL_EXIT` | 「プロセス期限内に応答がなかった: …」/「libavoid-server が応答なしで終了した: …」+「 (経過 Nms、プロセス期限 Mms)」 |
| "Libavoid error: ..." (標準エラー出力つき、終了コードを含む) | 期限以上なら `TIMEOUT`、終了コード 126 / 127 または共有ライブラリの読み込み失敗なら `START_FAILED`、それ以外は `ABNORMAL_EXIT` | 「libavoid-server が起動直後に終了した: …」/「libavoid-server が異常終了した: …」+ 経過時間 |
| `WrappedException` (入出力の失敗、プロセスが途中で終了した場合など) | 期限以上なら `TIMEOUT`、満たなければ `ABNORMAL_EXIT` | 「libavoid-server との通信が途切れた: {文言} / 原因: {cause}」+ 経過時間 |
| `IllegalStateException` ("An edge retrieved from Libavoid has less than 2 points." など) と上記以外 | `PROTOCOL_ERROR` | 「ELK Libavoid が想定外の例外を投げた: {クラス名}: {文言}」「ELK Libavoid の応答を解読できない: …」 |

期限切れを経過時間で判別する理由 (ADR-0003 決定8)。ELK の Watchdog は期限に達するとプロセスを破棄し、Java 側は標準出力の終端を読んで "No output" の例外を投げる。異常終了で標準エラー出力がない場合も同じ例外になるため、文言だけでは区別できない。破棄のあとに ELK は固定で 500ms 待つので、期限切れの所要時間は必ず期限以上になる。期限の直前 500ms 以内に起きた異常終了は `TIMEOUT` に分類され得る。ELK の文言は 1 行にまとめて `reason` に含める。

### 配線前の接続点の検証 (`EndpointValidator` → `INVALID_ENDPOINT`)

| 条件 | 文言 |
|---|---|
| `nodesById` にない (要求のノードのどこにもない ID) | 「ノード Z が接続可能な図形にない」 |
| ノードはあるが、接続点が `Node.body()` の指定辺上にない | 「接続点 (x, y) がノード A Rect[...] の EAST 辺上にない」 |
| 両端とも不正 | 「接続元: … / 接続先: …」 |

### 配線後の検証 (`RouteValidator.validate` → `UNSATISFIABLE_CONSTRAINT`)

理由は次の順に並べ「 / 」でつなぐ。

| 条件 | 文言 |
|---|---|
| 始点・終点が接続点に一致しない (`Endpoint.matches`) | 「始点 Point[x=…, y=…] が接続元 Point[x=…, y=…] に一致しない」「終点 Point[x=…, y=…] が接続先 Point[x=…, y=…] に一致しない」 (`Point` の record の文字列表現) |
| 接続方向の違反 (接続元、接続先の順) | 「接続元 A の EAST 辺から出ていない (最初の区間の向き: NORTH)」「接続先 B の WEST 辺から入っていない (最後の区間の向き: SOUTH)」 |
| 長さ 0 でない区間がない | 「経路に長さ 0 でない区間がない (接続方向を確認できない)」 |
| 禁止領域の内部を通る | 「経路が障害物の内部を通る: [ID...]」(ID は図形の入力順で各 1 回) |

### 応答の検査による `PROTOCOL_ERROR`

| 条件 | 文言 |
|---|---|
| ノード・ポートの位置・寸法が変わった | 「配線エンジンがノードの位置・寸法を変更した: ノード A の位置・寸法が変わった: [...] (配線前 [...])」。必須点の仮想要素なら「辺「V2」の必須点 0 (仮想要素)の位置・寸法が変わった: …」、接続点の仮想要素なら「ノード P の WEST 辺の接続点 (600.0, 150.0) (仮想要素)のポート 0 の位置が変わった: …」 |
| セクションがない | 「応答に辺「F1」の経路がない」。VIA の区間なら「応答に辺「V2」の区間 1 の経路がない」(別名 `V2#1~1` は出さない。ADR-0011 決定7) |
| セクションが 2 つ以上ある | 「応答に辺「V2」の区間 1 の経路が 2 つある」 |
| 座標が有限でない | 「辺「F1」の経路に有限でない座標が含まれる: x must be finite but was NaN」 |
| 補正前または補正後の点列が水平・垂直でない | 「辺「F1」の経路が水平・垂直でない: [Point[x=..., y=...], ...]」 |

## 備考

- 動作環境 (OS、ELK と libavoid-server の版) は未決定。本文の「ELK 0.12.2 で確認」は設計時の検証環境を示す。
- `EXECUTABLE_MISSING`、`START_FAILED`、`ABNORMAL_EXIT` は実プロセスでは再現できておらず、分類規則は ELK の例外文言による単体試験だけで固定している (バイナリを欠かす手段がない、共有ライブラリ欠落は起こしていない)。`shapeBufferDistance = 0` を `LibavoidEdgeRouter` 経由で渡したときの種別も、分類規則から `ABNORMAL_EXIT` が期待できるが起こしていない。
- プロセスを再利用したときの非再現性の原因は特定できていない。スパイクでは 10×10 が 10 回中 10 種類になったが、アダプターでプール破棄を無効にしても再現しなかった。新規プロセスでの反復は 1 辺、同一ポート 2 辺、グリッド 5×5、10×10 で確認しただけで、7×7 とそれ以外の規模、別マシン・別ビルド間の一致は未確認 (ADR-0005)。
- G (0.5) より小さい距離で禁止領域の境界に近づく経路 (nudge など) が実図で出るか、0.5 未満のバッファの挙動は未確認。
- 帯 (バッファ B に対して隙間が B 以上 2B 未満の 2 図形は直接接続も通過もできないことがある) は 2 図形の組み合わせでしか測っていない。同一ポート、複数辺、クラスターを含む入力で同じ規則が当てはまるかは未確認。小数の寸法による小数の隙間が実図で出るかは layout の文字計測しだい。
- 余白が図形ごとに違う図での経路は、余白 4 のノード + 余白 20 の図形 1 つという入力でしか測っていない (端点にならない図形の true / false、辺の端点にした場合の true / false の 4 条件でバッファと制約遵守を確認。経路の形は記録のみ)。
- 通過可能なノードの接続点の仮想要素の近くでは、別の辺がバッファ B の分だけ迂回する (上記「接続点の仮想要素」)。実測は B = 0.5 と 4.5 の 2 条件、Pool の EAST 辺の縦線の仮想要素 1 種だけ。横線の仮想要素 (南北の接続点) の近く、同じ Pool に多数の接続点がある実図、仮想要素どうしが近接する場合 (Pool の角の近くの 2 接続点など) の迂回は未測定。迂回量ゼロは保証しない (対象外)。
- 同じポートに戻る辺 (接続元と接続先が同じ `Endpoint`) は、実プロセスでは 2 点未満の経路で返り、ELK が `IllegalStateException` ("An edge retrieved from Libavoid has less than 2 points.") を投げるので、グラフ全体の `PROTOCOL_ERROR` になる。true のノードの同じポートも、false のノードの同じ接続点 (仮想要素の同じピン) も同じ結果で、同じグラフの他の辺も返らない (`LibavoidEdgeRouterPassableIntegrationTest` の `同じ接続点に戻る自己ループは…`。`LibavoidEdgeRouterTest` の模擬では長さ 0 の点列として辺単位の `UNSATISFIABLE_CONSTRAINT` になる)。別々の接続点の自己ループは配線できる (false のノードでは本体がないので仮想要素の 0.5px の外側を通る)。
- ELK はルートに親がないとき、ルートの大きさ (`getWidth` / `getHeight`) を使ってルートの周囲に 4 つの矩形を置く (`LibavoidServerCommunicator.transformHierarchicalParent`。原点付近のダミーノード。座標系の平行移動の理由)。ルートの大きさは true の図形と接続点の仮想要素を囲む値にしているので、内容の右端・下端がルートの辺と一致することがあるが、実測した範囲 (Pool の SOUTH ピンが最下端、EAST ピンが最右端) では経路は影響を受けなかった。VIA の仮想要素は図形の外に出ることがあるが、従来どおり大きさには含めていない (既存の VIA の経路を変えないため)。
- `readRoute` はセクション 2 つ以上を `Duplicated` として返すが、server が複数セクションを返すことは観測されていない (模擬だけ)。
- server は座標を有効 6 桁 (半分は偶数へ) で出力する。ELK 0.12.2 はノード位置もポートの相対位置も `Double.toString` で書くので、丸めは server の出力の 1 回だけ。平行移動後の座標は有効 6 桁で出力されるため、座標の絶対値が 10 倍になるごとに表現可能な刻みも 10 倍になる。刻みの目安 (元の座標 x): 0 ≤ x < 9,000 で 0.01、9,000 ≤ x < 99,000 で 0.1、99,000 ≤ x < 999,000 で 1、999,000 ≤ x < 9,999,000 で 10、9,999,000 ≤ x < 99,999,000 で 100 (以降も同様)。整数でも元の値に戻らないことがある (999001 → 1000001 → 1000000 → 999000)。負座標は移動後の絶対値で決まる。AUTO の端点は、往復変換後の誤差が `Endpoint.TOLERANCE` を超えた場合にだけ端点不一致 (`UNSATISFIABLE_CONSTRAINT`) となり、以内なら端点補正の対象になる (例: 250.125 は 0.005 ずれるので不一致)。計算根拠は `CoordinatePrecisionTest` (机上の模擬) と開発ガイド「VIA の設計 (11)」。VIA の必須点には起動前の判定を設計している (ADR-0012 決定11)。AUTO の端点への起動前判定は導入していない。
- 固定経路は検査のみで探索にも障害物にも入れない (ADR-0020 決定2)。現行の「`fixedRoutes` を配線に使わない」はこの決定と一致する。
- 配線後の座標丸めによる制約違反は検証していない。丸めは実装していない。

## 関連資料

- [配線 (routing) 開発者向け](developer-guide.md) (処理フロー)、[配線の入出力と公開契約](contract.md) (`EdgeRouter`、失敗の種別)、[経路の検証](constraints.md) (`RouteConstraints`)、[必須通過点 (VIA) の配線](via.md) (仮想要素、`launch` の呼び出し元、内部 ID の復元)、[座標と経路の値](../geometry.md) (`Polyline.isOrthogonal`)。
- ADR-0001 (外部型は使用箇所で変換)、ADR-0003 決定1〜8 (新規プロセス、返却経路の検証、`NO_ROUTE` を返さない、平行移動、マイクロレイアウト、OSGi 外の初期化、固定経路を渡さない、期限切れの判別)、ADR-0020 決定1〜3 と「影響と検証事項」(`Node` の統一、FIXED は検査のみ、端点解決は全 Node・禁止領域と探索用バッファは true の Node だけ、通過可能な図形は接続点の仮想要素で表す)、ADR-0004 (端点を接続点に合わせてから検証、補正で非直交を隠さない)、ADR-0005 (再現性の検証範囲)、ADR-0006 決定6 (探索用バッファ)、「この決定が受け入れる制約」、ADR-0007 決定1・5 (失敗の理由の文言、バッファの計算)、ADR-0011 決定7・8 (内部 ID を公開しない、ELK の identifier)、ADR-0012 決定6・8・9・11 (VIA の展開、送信、セクション重複の検出、座標)、ADR-0013 決定2 (区間の局所検査の違反の分類)。
- [エンジン開発ガイド](../../../../engine/README.md) の「ELK Libavoid とネイティブ実行ファイル」(取得方法、sha256、推移的依存、OSGi 外の初期化、連携方式、server プロトコルの書式、再現性の表、固定経路の実測、実行条件、ライセンス)、「ADR-0006 の実装と実測」、「通過可能な接続先の実装」と「試験結果」「未検証」。実測値は同ガイドに残す。通過可能な接続先の実装の結果書は `docs/plans/15c-passable-endpoints-result.md`。
