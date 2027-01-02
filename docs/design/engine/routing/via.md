# 必須通過点 (VIA) の配線 (routing.libavoid)
対象　`io.github.tsuyoshioiwa.pdk.routing` の VIA の公開契約 (`RouteRequest.viaPoints`、`RouteResult.Routed.warnings`、`RouteWarning`) と、`routing.libavoid` の VIA の実装 (起動前検査、展開、復元、再検査、再探索、診断の組み立て)。AUTO だけを変える人は [ELK Libavoid との接続](libavoid.md) と [配線 (routing) 開発者向け](developer-guide.md) だけで足りる。利用者向けの仕様は [配線 (routing) の概要](overview.md)。
[エンジン設計の索引](../README.md) へ戻る。

## 責務と境界

- 呼び出し側は application。`RouteRequest` の第 4 成分 `viaPoints` が空でない辺を VIA として `RoutingRequest.edges` に入れ、AUTO と同じ `EdgeRouter.route` に渡す (ADR-0012 決定1)。routing には方式を切り替える引数もメソッドもない。
- VIA は「始点から終点まで、指定した点を指定順に必ず通り、その間を自動配線する」。各点で曲がる必要はなく、点そのものの 90 度の折れは表現しない (折れは点の外で起きる)。必須点の削除・並べ替え・座標の丸め・補正、失敗時の AUTO への切替はしない (ADR-0012 決定2)。
- ELK 固有の型は `routing.libavoid` に閉じる。仮想要素 (`ViaDummy`、通過可能なノードの接続点の `EndpointDummy`) は `routing.libavoid` の内部の型で、公開の `RoutingRequest.nodes` には載せない。`Node` の検証を緩めて通さず、利用者の障害物にもしない (再検証の禁止領域は元の図形のうち true のノードだけから作る)。
- 座標の表現可能性 (`CoordinatePrecision`)、主軸規則と A-line (`ThroughDirection`)、代替候補の列挙 (`CandidateCursor`)、内部 ID の発行 (`IdIssuer`)、通過順 (`ViaOrderChecker`)、自己重複 (`SelfOverlapAnalyzer`) は配線エンジンに依存しない。ELK への変換・起動・応答の形式の検査は `LibavoidEdgeRouter.launch` ([ELK Libavoid との接続](libavoid.md#launch-の処理順-プロトコル層))。
- VIA を扱えない `EdgeRouter` 実装は、必須点の指定された辺に `UNSUPPORTED_CONSTRAINT` を返せばよい (ADR-0012 決定3)。application が VIA を一律に未対応とする旧設計 (ADR-0002 決定10) は ADR-0012 で改訂された。application は、VIA の辺を AUTO と同じ `edges` に入れた `RoutingRequest` を配線計画 (`RoutingPlanner`) で組み (`viaPoints` は layout が確定した必須点の絶対座標 `PlacedEdge.points()`)、グループ実行 (`RoutingExecutor`) で `EdgeRouter.route` に渡し、`Routed.warnings()` を ROUTING の WARNING に変換する (実装済み。[application 開発者向け](../application/developer-guide.md))。実際の `LibavoidEdgeRouter` に渡した結合 ([結合試験の結果書](../../../plans/15j-integration-result.md)。Pool 内部の必須点を 1 つ持つ VIA を、同じグラフの AUTO とまとめて配線) では再探索も警告もなかった。

### 責務の一覧

要求を受けて結果を返すまでの流れに沿う。型はすべて `routing.libavoid` のパッケージ私有 (`RouteWarning`、`RouteWarningKind` だけ `routing` の公開型)。

| 責務 | 担当する型 | ADR |
|---|---|---|
| 公開契約。`viaPoints` の不変コピー、空なら AUTO。`Routed` の `warnings` (2 引数は空) | `RouteRequest`、`RouteResult.Routed`、`RouteWarning`、`RouteWarningKind` | ADR-0012 決定1・14 |
| 1 要求の進行。起動前検査、展開計画、試行ごとの復元と再検査、再探索、結果を入力順に組む | `ViaRouting` | 決定3・4・9〜13、ADR-0013 |
| 起動前検査 (手順 2〜4)。必須点の入力不成立 ((d) の第三者の禁止領域は true のノードだけ)、座標の表現可能性、方式未対応の仮想要素・ピン。1 辺 1 理由 | `ViaPreflight` | 決定4・5・6・11、ADR-0020 決定3 |
| 起動前検査 (手順 1)。元の図形だけの索引 (全ノード。仮想ノードを加える前) で両端を検証し、両端なら「接続元: … / 接続先: …」にまとめる | `EndpointValidator.validateEdge` | 決定4、ADR-0011 決定5、ADR-0020 決定3 |
| 展開計画。内部 ID の対応表 (`SegmentKey`、`DummyKey`) と、方向候補から 1 試行のグラフ (`ViaPlan.Graph`) を作る。グラフは送った分割辺を内部 ID で引ける表 (`Graph.segments`) を持つ。配線する辺のうち通過可能なノードを指す接続点の仮想要素 (`EndpointDummy`) も同じ発行器で発行し、対応表で元の接続点に戻す | `ViaPlan` | 決定6・8、ADR-0011 決定6、ADR-0020「影響と検証事項」 |
| 内部 ID の発行。図形用と辺用の 2 つの名前空間、決定的な別名 `~n` | `IdIssuer` | ADR-0011 決定6 |
| 仮想要素。退化した線 (幅 0 × 高さ 1、幅 1 × 高さ 0) と対向ピン (`ViaDummy`、必須点)。退化した線と指定側のピン 1 つ (`EndpointDummy`、通過可能なノードの接続点) | `ViaDummy`、`EndpointDummy`、`ThroughDirection` | 決定6、ADR-0020「影響と検証事項」 |
| 方向の決定。主軸規則 (候補 0) と列挙順 | `ThroughDirection.axisRule` | 決定7 |
| 代替候補のカーソル。`next()` は主軸規則の組を返さず、`hasNext()` は状態を変えない | `CandidateCursor` | ADR-0013 決定1 |
| 座標の表現可能性。平行移動後に有効 6 桁 (半分は偶数へ) で戻るか | `CoordinatePrecision` | 決定11 |
| 1 試行の起動 (プロトコル層)。変換、起動、プロセスの破棄、ノード不変の確認、応答の形式 (欠落・重複・非有限・非直交) | `LibavoidEdgeRouter.launch`、`ElkGraphMapper`、`LaunchResult`、`GraphFailure` | 決定8・9、ADR-0013 決定2、ADR-0011 決定7 |
| 区間の局所検査 (両端の一致、長さ 0 でない区間) と、連結後の経路の検証 (既存の `validate`) | `RouteValidator.validateSegment` / `validate` | 決定10 |
| 通過順の判定 (許容値なし) | `ViaOrderChecker` | 決定10 |
| 自己重複の分類。正の長さの重複は失敗、点接触・自己交差・再訪は警告。所見 (`Finding`) は位置の座標と、そこにある頂点の添字 (再訪は初回の頂点も) を持つ | `SelfOverlapAnalyzer` | 決定12・14 |

### 変更対象と確認する試験

| 変更対象 | 主な影響範囲 | 確認する試験 |
|---|---|---|
| `RouteRequest`、`RouteResult.Routed`、`RouteWarning` | 公開契約 | `RouteRequestTest`、`RoutingResultTest` |
| `IdIssuer`、`ViaPlan` | 内部 ID の対応表、展開、別名、試行の分割辺の表、通過可能なノードの接続点の仮想要素の対応表 | `IdIssuerTest`、`ViaPlanTest` (I01〜I06 の計画だけの部分、`グラフの分割辺はその試行の候補の向きを両端に持ちEdgeIdで引ける_R4`、`通過可能なノードを指す配線する辺の接続点にだけ仮想要素を発行し…`)、`LibavoidEdgeRouterViaTest` (`…未定義参照…`、`区間の応答欠落は…`)、`LibavoidEdgeRouterTest` (`拒否した辺の接続点には仮想要素を作らず…`) |
| `ThroughDirection`、`CandidateCursor` | 主軸規則、A-line、代替候補の列挙 | `ThroughDirectionTest`、`LibavoidEdgeRouterViaTest` (`試行2以降は最初の代替候補で起動し…`) |
| `ViaPreflight`、`CoordinatePrecision` | 起動前検査、座標 | `ViaPreflightTest`、`CoordinatePrecisionTest` (机上の模擬)、`LibavoidEdgeRouterViaTest` (P03・P04 の起動前拒否) |
| `ViaRouting` | 復元、再検査、再探索、診断、公開時の判定 | `LibavoidEdgeRouterViaTest` (P05〜P10 の模擬。12a の R1 = `…_R1`、R2 = `…_P05`、R4 = `復元は試行で送った分割辺を…_R4`)、`LibavoidEdgeRouterViaIntegrationTest` (P02・P03・P08・P11 の実プロセス) |
| `LibavoidEdgeRouter.launch`、`ElkGraphMapper.readRoute` | プロトコル層、セクション数の検査、ELK のグラフへの変換 (false のノードの本体は登録せず接続点の仮想要素を置く) | `LibavoidEdgeRouterTest` (AUTO は変わらない、`通過可能なノードを接続先にすると…`)、`ElkGraphMapperTest` (`セクションが2つ以上あれば重複として読み取る`、`通過可能なノードの本体はElkNodeにせず…`)、`LibavoidEdgeRouterViaTest` (P06)、`LibavoidEdgeRouterPassableIntegrationTest` (実プロセス。Pool の外周への接続と内部の横断) |
| `ViaOrderChecker`、`SelfOverlapAnalyzer` | 通過順、自己重複、所見の位置 (座標・頂点の添字) | `ViaOrderCheckerTest` (39 件)、`SelfOverlapAnalyzerTest` (23 件) |

## 契約

### 入力

- `RouteRequest(EdgeId, Endpoint source, Endpoint target, List<Point> viaPoints)`。3 引数は `viaPoints = List.of()`。`viaPoints` は `List.copyOf`、null のリストと要素は `NullPointerException`。座標は `Point` が有限値だけを受け付ける。入力リストを後から変更しても結果に影響しない。
- 必須点は図全体の座標系。layout が接続点を確定したあとの値を渡す。
- AUTO と VIA を同じ `RoutingRequest.edges` に混在させられる。辺 ID の重複検査は従来どおり (ADR-0011 決定1・3)。FIXED は `fixedRoutes` に渡し `edges` には加えない (FIXED は検査のみで、探索にも障害物にも入れない。ADR-0020 決定2)。
- 必須点を通る辺の両端は、要求のどの `Node` にも解決できる (`obstacle` の真偽を問わない)。通過可能な Pool の外周など、false のノードの本体の辺上にある接続点も始点・終点にできる。

### 結果

- `Completed` なら入力 `edges` の各エッジに同じ ID の結果をちょうど 1 件、入力順で返す (起動前拒否も `Failed` として 1 件)。`Failed` (グラフ全体) なら個別結果なし。初回も再探索中も同じ。
- `Routed.route()` は必須点を頂点として保持する (直線上の点も)。隣接区間の共有端だけを 1 点にまとめ、他の頂点は削除・並べ替えしない (ADR-0006 決定4)。
- `Routed.warnings()` は点接触 (`POINT_CONTACT`)、自己交差 (`SELF_CROSSING`)、再訪 (`REVISIT`)。隣接区間の共有頂点、直線上の必須点 (順方向への分割)、重複頂点は警告にしない。AUTO では空。警告は成功を妨げない。理由は元の辺 ID、関わる区間番号、位置に加えて、接触点・交点・再訪点が必須点の頂点にあればその必須点番号を持つ (再訪は初回と再訪の通過位置を別々に示す。下記「エラーの種別と文言」)。
- 正の長さの自己重複 (`REVERSAL`、`OVERLAP_SAME`、`OVERLAP_OPPOSITE`) は再探索で解消しなければ `Failed(UNSATISFIABLE_CONSTRAINT)`。公開する試行 (採用した試行・最良の試行のどちらでも) に正の長さの自己重複を含む `Routed` はなく、再探索の対象でなかった辺 (試行 1 で別の理由で失敗した辺) が後続の試行で自己重複を出した場合も失敗になる。
- `reason` の文言は元の辺 ID と必須点番号・区間番号で作る。内部 ID (`{辺}#{k}`、`__via__{辺}#{i}`、`__end__{ノード ID}#{向き}#{x},{y}`) と別名 (`~n`) は理由に出さない (ADR-0011 決定7)。

### 座標・境界

- 必須点の X・Y は「`COORDINATE_OFFSET` (+1000) 平行移動後に有効 6 桁 (半分は偶数へ) で戻るか」(ずれ ≤ `Endpoint.TOLERANCE` 1e-6) を起動前に判定し、戻らなければその辺だけを `UNSATISFIABLE_CONSTRAINT` で拒否する。丸めはしない (決定11)。保てる刻みは原座標 −900 〜 0 で 0.001、0 〜 9000 で 0.01 (0.125 のような 3 桁は除く)、9000 〜 99000 で 0.1、99000 〜 999000 で 1 ([ELK Libavoid との接続](libavoid.md#エラーの種別と文言) の座標の備考)。
- 必須点の位置ごとの可否 (決定5)。

| 必須点の位置 | 可否 | 判定箇所 |
|---|---|---|
| 前の点 (始点・前の必須点) と同じ地点 | 拒否 | 起動前 |
| 終点と同じ地点、始点・終点を途中で通る (S → A → S → T、S → T → A → T) | 拒否 | 起動前 |
| 非連続の再訪 (S → A → B → A → T) | 許容 | 再検証 + 自己重複 (再探索で解消できなければ失敗) |
| 第三者 (両端以外) の true の図形 (`obstacle`) の禁止領域の内部。false の図形の内部は拒否しない | 拒否 | 起動前 |
| 禁止領域の境界上 | 許容 | 再検証 |
| 接続元・接続先のノードの本体の内部 | 拒否 | 起動前 |
| 接続元・接続先のノードの余白の帯の中 | 起動前には判定しない | 再検証 (出口規則)。直進して抜けるなら通れる |

## 処理

### 全体の流れ

```mermaid
flowchart TD
    A(["route(request)"]) --> B{"edges が空か"}
    B -->|はい| C0["Completed (結果なし)<br/>起動しない"]
    B -->|いいえ| P["起動前検査 (元の図形だけ)<br/>端点 → 必須点 (a)(b)(c)(d) → 座標 → 方式未対応<br/>1 辺 1 理由"]
    P --> R["拒否した辺は Failed として保持<br/>仮想要素・区間は作らない"]
    P --> ACT{"配線対象の辺があるか"}
    R --> ACT
    ACT -->|いいえ| C0
    ACT -->|はい| PL["展開計画。IdIssuer で対応表を作る (要求で 1 回)<br/>候補 0 = 主軸規則"]
    PL --> T1["試行 1 を起動"]
    T1 --> GF{"グラフ全体の失敗か"}
    GF -->|はい| FAIL["RoutingResult.Failed<br/>個別結果なし"]
    GF -->|いいえ| CL["分類 (試行 1 で固定)<br/>retryTargets / protectedEdges / excludedEdges"]
    CL --> RT{"retryTargets が空か"}
    RT -->|はい| PUB
    RT -->|いいえ| ADV["試行 k (k ≥ 2) の前に advance の辺の<br/>カーソルを next() で 1 つずつ進める"]
    ADV --> NA{"1 辺でも進んだか"}
    NA -->|いいえ| BEST["候補なし<br/>最良の試行を公開"]
    NA -->|はい| TK["試行 k を起動"]
    TK --> GF2{"グラフ全体の失敗か"}
    GF2 -->|はい| FAIL
    GF2 -->|いいえ| EV["pending / regressed を判定<br/>cleanOnce を記録<br/>best を更新"]
    EV --> ADP{"pending が空 かつ regressed が空か"}
    ADP -->|はい| PUB["公開する試行を整形 (採用・最良で共通)<br/>正の長さの自己重複つきの成功はすべて Failed に変える<br/>clean でない retryTargets には診断を付ける"]
    ADP -->|いいえ| LIM{"k = 16 か"}
    LIM -->|はい| BEST2["上限到達<br/>最良の試行を公開"]
    LIM -->|いいえ| ADV
    BEST --> PUB
    BEST2 --> PUB
    PUB --> ASM["Completed<br/>入力順に組み立てる"]
    C0 --> FIN(["RoutingResult を返す"])
    ASM --> FIN
    FAIL --> FIN

    classDef fail fill:#c62828,color:#fff
    classDef ok fill:#2e7d32,color:#fff
    classDef process fill:#1168bd,color:#fff
    class FAIL,GF2 fail
    class C0,ASM,FIN ok
    class T1,TK,PUB process
```

`LOCK` は `route()` 全体で保持し、再探索中も解放しない。プロセスの生成・破棄は試行 (起動) 単位 (`launch` の `finally`)。`route()` の `finally` でも破棄する (例外経路の保証)。

### 起動前検査 (`ViaPreflight.check`、`ViaRouting.preflight`)

仮想要素を加える前に、元の図形だけで判定する。1 辺 1 理由、順序は固定 (ADR-0012 決定4)。

1. 始点・終点 (AUTO も VIA も)。既存の `EndpointValidator` を元の図形だけの索引 (`RoutingRequest.nodesById()`。全ノード) で適用 → `INVALID_ENDPOINT`。両端とも不正なら「接続元: … / 接続先: …」。
2. 必須点の入力不成立 → `UNSATISFIABLE_CONSTRAINT`。必須点番号の昇順で最初に見つかったもの 1 つ。(a) 前の点 (始点を含む) と同じ地点 (`-0.0` と `+0.0` は同じ)。(b) 始点または終点と同じ地点 (位置によらない)。(c) 接続元・接続先のノードの本体の内部 (境界は含めない。通過可否を問わない)。(d) 辺の両端以外の true の図形 (`obstacle`) の `forbidden()` の内部 (境界は含めない)。false の図形の内部の必須点は拒否しない (ADR-0020 決定3)。
3. 座標の表現可能性 → `UNSATISFIABLE_CONSTRAINT`。X・Y のうち先に見つかった保てない座標を 1 つ、読み取り後の値とずれを添える。
4. 方式未対応の仮想要素・ピン → `UNSUPPORTED_CONSTRAINT`。主軸規則と `lineBody` では生成されないので到達しない (防御)。

拒否した辺の仮想要素・区間は作らず、どの試行でも送らない。全辺が拒否なら起動 0 回。事前拒否とグラフ全体の失敗が併発した場合は全体の失敗だけを返す (事前拒否は公開結果に現れない。ADR-0012 の制約9)。

### 展開 (`ViaPlan.build`、`expand`、`ThroughDirection`)

- 対応表は要求で 1 回だけ作り、再探索の各試行で同じものを使う (ADR-0012 決定8)。発行手順は ADR-0011 決定6 (図形用に宣言された図形 ID と全入力の端点参照 ID、辺用に AUTO・VIA・FIXED の辺 ID を予約。拒否する辺も含む。希望名が予約済みなら `~1`、`~2`… の最小の未使用正整数)。希望名は区間 `{辺}#{k}`、仮想要素 `__via__{辺}#{i}`、通過可能なノードの接続点の仮想要素 `__end__{ノード ID}#{向き}#{x},{y}`。復元は対応表だけを使い、文字列の分解をしない。`ViaPlan.build(request, active)` は配線する辺 (起動前検査を通った AUTO と VIA) を受け取り、VIA の表と接続点の仮想要素の対応表 (`endpointDummies()`、`endpointOf(NodeId)`) を作る。接続点の仮想要素は方向候補に依存しないので全試行で同じものを `Graph.endpointDummies` に渡す (規則は [ELK Libavoid との接続](libavoid.md#接続点の仮想要素-endpointdummy))。
- 必須点 1 つに仮想要素 1 つ (A-line、決定6)。水平に通過する点 (ピン WEST / EAST) は幅 0 × 高さ 1、垂直に通過する点 (ピン NORTH / SOUTH) は幅 1 × 高さ 0。中心を必須点に一致させ、退化していない軸側の対向する辺の中心にピンを置く。ピンの座標は必須点そのもの。余白は 0。バッファ B は元の図形だけから計算する (ポートを持つ true のノードの最大余白。[探索用バッファ](libavoid.md#探索用バッファ-adr-0006-決定6adr-0007-決定5))。
- 方向は主軸規則 (候補 0、決定7)。D = P(i+1) − P(i−1)。|Dx| ≥ |Dy| かつ Dx ≠ 0 なら Dx の符号で W>E / E>W、|Dy| > |Dx| なら Dy の符号で N>S / S>N、両軸とも 0 なら到着方向 P(i) − P(i−1) に直進、それも 0 なら W>E (防御)。入力だけから決まる。
- n 個の必須点は n + 1 本の区間に分ける。区間 k の始点は元の始点か必須点 k−1 の出発ピン、終点は必須点 k の到着ピンか元の終点。
- 1 試行のグラフは、通常辺・分割辺を 1 つにまとめ、辺は入力順 (VIA の辺はその位置で区間に展開) に並べる。図形は元のまま、仮想要素をそのあとに置く (通過可能なノードの接続点の仮想要素、必須点の仮想要素の順)。試作 (`ViaCandidateA.run`) は AUTO を先頭にまとめていたが、本番は入力順である。
- グラフは送った分割辺を内部 ID で引ける表 (`ViaPlan.Graph.segments`。試行で 1 回だけ作る) も持つ。分割辺の両端のピンの辺はその試行の候補に依存する (主軸規則 W>E なら到着 WEST・出発 EAST、代替 E>W なら到着 EAST・出発 WEST)。復元はこの表を `plan.segmentId` で引き、主軸規則で区間を計算し直さない。

### 1 試行の起動 (`LibavoidEdgeRouter.launch`、プロトコル層)

[ELK Libavoid との接続](libavoid.md#launch-の処理順-プロトコル層)。失敗は `GraphFailure` として構造化して返し、内部 ID は文字列に埋め込まない。

### 復元・再検査 (`ViaRouting.restore`)

1. 区間の局所検査 (各分割辺、区間番号順)。分割辺はこの試行で送ったグラフの表 (`ViaPlan.Graph.segments`) から `plan.segmentId(元の辺 ID, k)` で引く (`O(1)`。区間ごとに主軸規則の候補を計算し直さない。再探索の試行では主軸規則と違う候補で送っており、両端のピンの辺が異なる)。`RouteValidator.validateSegment`。両端がその区間のポートに一致すること (端点補正 1e-6 のあと)、長さ 0 でない区間があること。違反はその辺だけの `UNSATISFIABLE_CONSTRAINT` (「区間 k: …」)。禁止領域・出口規則・接続方向 (仮想ポートの方向を含む) は見ない (V07: 接続元の余白の帯の中から始まる第 2 区間を誤って侵入にしないため)。
2. 連結。区間 0 から n の順に、共有端だけを 1 点にまとめる。前の区間の (補正後の) 終点と次の区間の (補正後の) 始点が完全一致し、必須点と一致することを確認。不一致ならその辺だけの `UNSATISFIABLE_CONSTRAINT` (理由に必須点番号と生のずれ・隔たり)。補線しない。手順 1 で両端の一致を検査済みなので、この不一致は通常は到達しない (防御)。
3. 結合後の検査 (元の辺)。既存の `RouteValidator.validate(元の RouteRequest, 連結経路, 元の図形の forbiddenAreas)` (接続方向、出口規則、禁止領域、有効区間)、通過順 `ViaOrderChecker` (許容値なし)、自己重複 `SelfOverlapAnalyzer`。違反はその辺だけの `UNSATISFIABLE_CONSTRAINT`。
4. 成功なら `Routed(連結経路, 警告)`。正の長さの自己重複があれば clean でない (再探索の対象)。試行の中では自己重複の所見 (`SelfOverlapAnalyzer.Report` と、区間の開始位置 `partOffsets`) を `Routed` に持たせたままにし、公開するときに失敗へ変える (下記「再探索」)。
5. 診断は所見を添字で元の区間と必須点に結びつける。`SelfOverlapAnalyzer.Finding` は所見の位置の座標と、そこにある頂点の添字 (再訪は初回の頂点も) を持つ。連結後の点列での `partOffsets[k + 1]` が区間 k と k+1 の接合頂点 = 必須点 k なので、頂点の添字が接合なら「必須点 k」、そうでなければ「区間 p」、線分の添字は「区間 p」として示す。表示文字列を照合・解析しない (同一座標の必須点を区別できず、符号付きゼロで取り逃がすため)。

### 再探索 (`ViaRouting.route`、`CandidateCursor`)

用語。

| 用語 | 意味 |
|---|---|
| clean | 経路の検証に成功し、正の長さの自己重複がない状態 |
| retryTargets | 試行 1 で「成功したが正の長さの自己重複がある」VIA 辺。試行 1 の結果で固定 |
| protectedEdges | 試行 1 で成功し clean の辺 (AUTO と VIA)。候補を替えない |
| excludedEdges | 試行 1 で自己重複以外の理由で `Failed` の辺。再探索しない (起動前拒否はどの試行でも送らない) |
| 退行 | 保護辺が `Failed` になるか、保護対象の VIA 辺が clean でなくなること (警告は数えない。ADR-0013 決定3) |
| advance | 次の試行で方向候補を進める辺 (前の試行の pending。pending が空なら retryTargets 全員) |

- retryTargets が空なら再探索しない (clean な入力は起動 1 回)。
- 各 retryTarget は `CandidateCursor` を 1 つ持つ。列挙順は各点の対向ポートを `W>E, E>W, N>S, S>N` の順、必須点番号を外側にした辞書順 (4 進カウンタ)。`next()` は主軸規則の組を除いた次の組を返し、主軸規則の組が辞書順の先頭でなくても再実行しない。使い切りは最上位桁の繰り上がしで判定し、候補総数は算出しない (ADR-0013 決定1)。
- 試行 k (k ≥ 2) の前に advance の辺のカーソルを `next()` で 1 つずつ進める (辺ごとの試行回数 `tried` を数える)。進めなかった辺は前の試行と同じ組。1 辺も進められなければ試行 k を起動せず「候補なし」で終わる。
- 採用条件は「retryTargets がすべて clean かつ保護辺に退行がない」。excludedEdges の成否は採用条件に含めない。採用できればその試行を返す。
- 不採用の試行では、pending を advance にする (pending が空なら retryTargets 全員)。この試行で clean だった retryTarget が既に記録済みでなければ、`cleanOnce[e] = (k, 根拠)` を残す (根拠はその試行で実際に成立したもの: 保護辺の退行、他の再探索対象辺が未解消)。退行がなく clean な retryTargets が現時点の最良より多ければ、その試行を最良の試行にする (同数なら早い試行)。
- 起動数は `route()` 1 回あたり 16 が上限 (初回を含む)。時間による打ち切りは設けない (再現性)。各起動に `processTimeout` が適用される。
- どの試行でグラフ全体の失敗が起きても、それまでの成功を捨てて `Failed` 1 件を返す (ADR-0002 決定5)。
- 採用できなければ (上限到達または候補なし) 最良の試行を 1 つだけ公開し、辺を寄せ集めない。
- **公開するときの判定は採用した試行も最良の試行も同じ** (`ViaRouting.published`)。公開する試行に正の長さの自己重複を含む `Routed` があれば、すべて `Failed(UNSATISFIABLE_CONSTRAINT)` に変える (ADR-0012 決定12)。retryTargets は採用条件により公開試行で clean なので、最良試行で clean でない辺だけが ADR-0013 決定4 の 3 部 (下記) の理由になる。それ以外の辺 (protectedEdges・excludedEdges) は公開した試行の結果のままだが、excludedEdges (候補を替えていないのに他の辺の変更で経路が変わる) が後続の試行で自己重複を出すことがある。その場合は公開試行の自己重複の所見だけを返し、再探索の回数や不採用の理由は付けない (この辺のために試行していないため)。clean ならそのまま成功、別の失敗ならその理由のまま。

### 結果 (`ViaRouting.published`、`assemble`)

`assemble` の前に、公開する試行を `published` に通す (再探索なし・採用・最良の 3 つの出口で共通)。正の長さの自己重複を含む `Routed` を `Failed(UNSATISFIABLE_CONSTRAINT)` に変え、最良試行では clean でない retryTargets を診断付きの `Failed` に置き換える。

`assemble` は `request.edges()` をたどり、事前拒否があればその `Failed`、なければ公開する試行の結果を並べる。応答の並びは使わない。結果のない辺があれば `IllegalStateException` (プログラムの誤り)。

## 守る条件

処理を変更しても守る条件と、守らないと起きること。

| 条件 | 守らないと起きること |
|---|---|
| 仮想要素は公開の `RoutingRequest.nodes` に載せず、`Node` の検証を緩めて通さない。再検証の禁止領域とバッファ B は元の図形だけから作る (禁止領域は true のノードだけ) | 仮想要素が利用者の障害物として AUTO 辺の検証に入り、仮想要素の近くを通る正常な AUTO 辺が侵入になる。B が仮想要素の余白で変わる (ADR-0012 決定6) |
| 通過可能なノードの接続点の仮想要素 (`EndpointDummy`) は配線する辺の端点にだけ発行し、`ViaPlan` の対応表で元の接続点に戻す。辺の `RouteRequest` は元の `Endpoint` のままなので、区間の数・復元・検証は従来どおり元の辺と元のノードで行う | 拒否した辺にも仮想要素を作ると配線しない地点の周辺だけ迂回する。辺の端を仮想要素の ID に書き換えると、VIA の区間が増え、`RouteValidator` が false のノードの接続方向の違反を仮想要素の ID で報告する (ADR-0020「影響と検証事項」) |
| 元の辺の端点は仮想要素を加える前に元の図形だけで検査する | 元の図形にない ID への参照が、同名・同位置の仮想要素に接続されて通る (09c-1 の再現、C01〜C04) |
| 区間単位では禁止領域・出口規則・接続方向を見ない。連結後に元の辺・元の図形で `RouteConstraints.check` する | 接続元の余白の帯の中から始まる第 2 区間 (V07 の (102,110)) が区間単位では `[A]` になり、直進して通れる点を落とす (ADR-0012 決定10) |
| 区間の局所検査の違反の分類は AUTO 辺と同じにする。欠落・重複・非有限・補正前後の非直交はグラフ全体の `PROTOCOL_ERROR`、長さ 0 のみ・両端不一致は辺単位 | AUTO と VIA で同じ応答が別の失敗の単位になり、片方だけ他の辺の結果を返せる (ADR-0013 決定2) |
| 内部 ID を理由の文字列に埋め込まず、`GraphFailure` として型付きで持ち、対応表で元に戻してから 1 箇所で文字列化する。文字列からの復元 (部分一致の置換、`#` での分割、プレフィックス判定) をしない | 利用者が `#` や `__via__` を ID に使っているときに、文言から ID の境界と種類を復元できない。別名 (`V2#1~1`) がそのまま公開される (ADR-0011 決定7) |
| 対応表は入力順・走査順・ハッシュ値に依存しない発行器で要求ごとに 1 回作り、再探索の各試行で使い回す | 試行ごとに対応表が変わると、復元できなくなり、同じ入力から別の結果になる (ADR-0011 決定6、ADR-0012 決定8) |
| 必須点の座標は丸めず、6 桁で戻らない座標は起動前にその辺だけを拒否する | 丸めた点は利用者の指定した位置と違い、黙って通過したことにされる。起動前に拒否しないと応答後に必須点がずれて失敗するだけで理由が分からない (ADR-0004 決定4、ADR-0012 決定11) |
| 返却点列は必須点を頂点として保持し、共有端だけをまとめる。点を削除・並べ替えしない | 点列だけで「通ったか」を確認できなくなり、`ViaOrderChecker` の再判定もできない (ADR-0012 決定2) |
| 自己重複は許容値を置かず座標の完全一致で判定する。正の長さの重複だけを失敗にする | 許容値を置くと微小な斜線の往復を重複と検出せず、正の微小な重複を消す (09b-1)。点接触・交差・再訪を失敗にすると通れる点を捨てる (ADR-0012 決定12) |
| 試行の前に advance の辺のカーソルを進める。主軸規則の組は再実行しない。1 辺も進められなければ起動しない | 進めないまま起動すると同じ候補を 16 回まで繰り返し、再探索が何もしない (ADR-0013 決定1) |
| 退行は「保護辺が Failed になるか、VIA の保護辺が clean でなくなること」。警告は数えない | 初回は重複のなかった VIA 辺が再探索で重複を持つ試行を採用する (ADR-0013 決定3、R3) |
| 最良の試行は 1 つだけ公開し、辺を寄せ集めない。診断は公開した試行のその辺の結果と辺ごとの回数で作る | 試行をまたいで辺を混ぜると、どの試行の結果か呼び出し側が意識できず、他の辺との干渉が保証されない (ADR-0012 決定13、ADR-0013 決定4) |
| 公開する試行 (採用・最良のどちらでも) に正の長さの自己重複を含む成功を残さない。retryTargets 以外の辺にも同じ変換をかけ、対象外の辺には所見だけを付ける | 試行 1 で別の理由で失敗した辺 (候補は替えていない) が他の辺の再探索で経路を変えて自己重複を出し、`Routed` として漏れる (12a R1)。再探索の回数を付けると、この辺のために試行していないのに試したように読める |
| 所見から必須点・区間への対応は `Finding` の頂点・線分の添字と `partOffsets` で行う。表示文字列を照合・解析しない | 同一座標の必須点 (非連続の再訪) を区別できず、常に先の番号になる。符号付きゼロ (`-0.0` と `0.0`) の必須点を文字列比較で取り逃がす (12a R2) |
| 復元は試行で送ったグラフの分割辺 (`Graph.segments`) を内部 ID で引く。主軸規則で計算し直さない | 再探索で主軸と違う候補を送った試行の復元が、主軸規則のピンで検査する。局所検査は座標だけを見るので結果には現れず、送信内容と復元の対応が黙って崩れる (12a R4) |
| プロセスは試行 (起動) 単位で生成・破棄し、`LOCK` は `route()` 全体で保持する | 試行間でプロセスを再利用すると同一入力から異なる経路が返ることがある (ADR-0003 決定1、ADR-0005) |
| AUTO 単独の経路は変えない (AUTO 辺の処理、`RouteValidator.validate`、文言の種類は従来どおり) | 既存の AUTO 呼び出しの結果と試験が変わる (ADR-0012 の優先順位 10) |

## エラーの種別と文言

種別と発生条件の利用者向けの一覧は [配線 (routing) の概要](overview.md#5-エラー仕様)。ここではどこで何を作るか。

| 作る場所 | 種別 | 文言の例 |
|---|---|---|
| `EndpointValidator.validateEdge` → `ViaRouting.preflight` | `INVALID_ENDPOINT` | 既存の 2 種 (図形にない、本体の指定辺上にない)。通過可否は判定に影響しない。両端なら「接続元: … / 接続先: …」 |
| `ViaPreflight.inputContradiction` (a) | `UNSATISFIABLE_CONSTRAINT` | 「必須点 1 Point[x=250.0, y=110.0] が必須点 0 と同じ地点にある」「必須点 0 Point[x=100.0, y=110.0] が始点と同じ地点にある」 |
| `ViaPreflight.inputContradiction` (b) | `UNSATISFIABLE_CONSTRAINT` | 「必須点 0 Point[x=400.0, y=110.0] が終点と同じ地点にある」「必須点 1 Point[x=100.0, y=110.0] が始点と同じ地点にある」 |
| `ViaPreflight.inputContradiction` (c) | `UNSATISFIABLE_CONSTRAINT` | 「必須点 0 Point[x=50.0, y=110.0] がノード A の本体 Rect[x=0.0, y=80.0, width=100.0, height=60.0] の内部にある」 |
| `ViaPreflight.inputContradiction` (d) | `UNSATISFIABLE_CONSTRAINT` | 「必須点 0 Point[x=250.0, y=110.0] が図形 NOTE-001003 の禁止領域 Rect[x=186.0, y=90.0, width=128.0, height=40.0] の内部にある」 |
| `ViaPreflight.representability` | `UNSATISFIABLE_CONSTRAINT` | 「必須点 0 の座標 (250.25, 60.125) は配線エンジンの出力精度 (有効 6 桁) で保持できない (y: 1060.125 → 1060.12、読み取り後 60.11999999999989、ずれ 0.005…)」 |
| `ViaPreflight.unsupportedDummy` | `UNSUPPORTED_CONSTRAINT` | 「必須点 0 … の仮想要素とピン (方向 …) は方式の対象外」(到達しない) |
| `ViaRouting.restore` (区間の局所検査) | `UNSATISFIABLE_CONSTRAINT` | 「区間 1: 始点 Point[x=251.0, y=60.0] が接続元 Point[x=250.0, y=60.0] に一致しない」「区間 1: … / 経路に長さ 0 でない区間がない (接続方向を確認できない)」 |
| `ViaRouting.restore` (接合の不一致) | `UNSATISFIABLE_CONSTRAINT` | 「必須点 0 … で区間 0 の終点 … と区間 1 の始点 … が一致しない (生のずれ: 終点 …, 始点 …, 隔たり …)」(防御) |
| `ViaRouting.restore` (結合後の検証) | `UNSATISFIABLE_CONSTRAINT` | 既存の `RouteValidator.validate` の文言 (始点・終点の不一致、接続方向、有効区間、「経路が障害物の内部を通る: [ID...]」) |
| `ViaRouting.restore` (通過順) | `UNSATISFIABLE_CONSTRAINT` | 「経路が必須点を指定順に通らない: 必須点 0 Point[x=…, y=…] (経路までの距離 …)」(防御) |
| `ViaRouting.published` (対象外の辺の自己重複) | `UNSATISFIABLE_CONSTRAINT` | 「経路が自己重複する: 逆走 (区間 0 と区間 1、折り返し Point[x=250.0, y=160.0] 共通 y=160.0 x∈[200.0, 250.0]、長さ 50.0、必須点 0)」。試行 1 で別の理由で失敗した辺が公開試行で自己重複を出したとき。所見だけで、再探索の回数・不採用の理由は付けない |
| `ViaRouting.diagnose` (最良試行の診断、ADR-0013 決定4) | `UNSATISFIABLE_CONSTRAINT` | (a) 公開した試行でのその辺の失敗理由、または自己重複の所見「経路が自己重複する: 逆走 (区間 0 と区間 1、折り返し Point[x=…, y=…] 共通 y=60.0 x∈[141.0, 250.0]、長さ 109.0、必須点 0)」(重複範囲に必須点の頂点がなければ「、必須点 k」なし)、(b) 「対向ポートの代替候補を 3 回試したが採用に至らなかった (候補なし)」/(上限到達)、(c) 「試行 3 でこの辺は clean だったが採用できなかった (他の再探索対象辺が未解消)」/(保護辺の退行)。を「 / 」でつなぐ。(c) は該当がなければ省く |
| `RouteWarning` (成功時) | — | POINT_CONTACT「辺「V2」の区間 0 と区間 1 が Point[x=…, y=…] で点接触する」、SELF_CROSSING「…で交差する」。接触点・交点が必須点の頂点にあれば「 (必須点 0)」を添える。REVISIT「辺「V2」が Point[x=…, y=…] を再訪する (初回は必須点 0、再訪は区間 2)」(初回・再訪のそれぞれについて、接合頂点なら「必須点 k」、そうでなければ「区間 p」。同一座標の必須点は「初回は必須点 0、再訪は必須点 2」と区別する) |
| `LibavoidEdgeRouter.launch` → `ViaRouting.toFailure` | `PROTOCOL_ERROR` (グラフ全体) | 「応答に辺「V2」の区間 1 の経路がない」「応答に辺「F1」の経路がない」「応答に辺「V2」の区間 1 の経路が 2 つある」「辺「V2」の区間 1 の経路に有限でない座標が含まれる: …」「辺「V2」の区間 1 の経路が水平・垂直でない: […]」「配線エンジンがノードの位置・寸法を変更した: 辺「V2」の必須点 0 (仮想要素)の位置・寸法が変わった: …」。AUTO の辺は「辺「F1」」、元の図形は「ノード A」、通過可能なノードの接続点の仮想要素は「ノード P の WEST 辺の接続点 (600.0, 150.0) (仮想要素)」 |
| `LibavoidFailureClassifier` → `GraphFailure.Process` | `EXECUTABLE_MISSING` / `START_FAILED` / `TIMEOUT` / `ABNORMAL_EXIT` / `PROTOCOL_ERROR` | [ELK Libavoid との接続](libavoid.md#elk-の例外の分類-libavoidfailureclassifier)。文言は ELK の例外から作り、ID を含まない |

競合時の優先順は 入力例外 → グラフ全体の `Failed` → 辺単位の `Failed`。辺単位の中では 起動前 (端点 → 必須点 → 座標 → 方式未対応) → 配線後 (区間の局所 → 接合 → 結合後の検証 → 通過順 → 自己重複)。

## 備考

- 再探索の退行、「候補なし」「上限到達」、再探索対象が自己重複以外の理由で失敗する状況、VIA の保護辺の clean の喪失、辺ごとの試行回数の違いは、脚本化した模擬 (`LibavoidEdgeRouterViaTest` の S1〜S6・R1〜R5) だけで確認している。実プロセスで再現したのは Q1 (初回重複後に改善、3〜4 起動)、Q4 (2 辺の同時失敗、4 起動)、Q8 (対象外の失敗辺との混在、4 起動)、再訪 (3 起動) (`LibavoidEdgeRouterViaIntegrationTest`)。12a で加えた、対象外の辺が後続の試行で自己重複に出る場合 (`…_R1`)、同一座標の必須点・符号付きゼロの再訪 (`…_P05`)、主軸と違う候補での復元 (`…_R4`) も同様に模擬だけである。
- `ViaRouting.restore` はパッケージ私有。復元が使う分割辺の両端の Side を試験から確かめるためで (`…_R4`)、経路の成否だけでは方向の取り違え (区間の局所検査は座標だけを見る) を検出できない。
- R1 の模擬では、n = 1 の 3 辺が対象のとき擬似コード (結果書 11 §5.1) に沿うと起動数は 4 になる (試行 5 は 1 辺も進められず起動しない)。結果書 §5.4 の表の「起動 5 回」は試行番号に対応し、起動数ではない (詳細は `docs/plans/12-via-review.md`)。
- 結果書 11 §7 の P02 の M02・M03 (余白 0) の点列は 09a の手動方向 (`W>E, N>S, …`。1 辺内で軸を切り替える候補) の実測で、主軸規則の候補 0 では (160,110) も (220,170) も W>E になり別の経路になる。どちらも必須点を頂点として通り制約を満たす (`LibavoidEdgeRouterViaIntegrationTest` の `一辺内で水平と垂直を切り替える_複数点_M02_M03`)。
- Q1 の V03 の逆順は結果書では「1 辺のグラフ (A・B、余白 0、注釈なし)」で 4 起動。結果書当時ラベルと呼んだ端点にならない true の図形 (現行の試験では注釈 `NOTE-001003`。ラベルは障害物にしない。ADR-0019 決定1) を置くと試行 3 で交差警告つきの別の経路が採用される (3 起動)。どちらも仕様上正当である。
- 接合の不一致と通過順の不成立は、A-line では各区間の端点が必須点そのものなので、区間の局所検査 (両端の一致) を先に行う限り到達しない。ADR-0012 決定9・10 に従って検査は残してある (防御)。
- `GeometrySnapshot` はノードの `identifier` を `Map` の鍵にする (ADR-0011 の未決定)。仮想要素も同じ鍵で比較する。`ElkNode` のインスタンスを鍵にする方が `identifier` への依存が減るが、今回は変えていない。
- `ElkGraphMapper.toElk` の重複検査 (`duplicate shape id`) は `RoutingRequest` の検査と二重になっているが、`IdIssuer` が発行した仮想要素の ID が図形 ID と衝突しないことの防御として残した (ADR-0011 の未決定)。
- 試験の期待値の点列は `LibavoidEdgeRouterViaTest` では脚本として与え、本番の判定 (`ViaOrderChecker`、`SelfOverlapAnalyzer`) からは生成していない。`ViaOrderCheckerTest` (39 件) と `SelfOverlapAnalyzerTest` の種類・区間・長さの期待値は試作時のままで、12a は所見の位置 (座標・頂点の添字・再訪の初回頂点) の期待値だけを加えた (23 件)。
- 警告の `Diagnostic` への変換と Scene の DEBUG カテゴリへの搭載は validation・scene の実装時 (ADR-0012 の制約8)。
- macOS / Windows 版の server、別マシン・別ビルド間の再現性、ELK Libavoid の本採用の可否は未検証 (ADR-0012 決定15)。

## 関連資料

- 利用者向けの [配線 (routing) の概要](overview.md) (呼び出し方、保證範囲、エラーの一覧)。[配線の入出力と公開契約](contract.md) (`RouteRequest`、`Routed`、失敗の種別)、[ELK Libavoid との接続](libavoid.md) (`launch`、`readRoute`、`GraphFailure` の文言)、[経路の検証](constraints.md) (連結後の経路に使う `RouteConstraints.check`)、[配線 (routing) 開発者向け](developer-guide.md)。
- ADR-0011 決定1〜7 (名前空間、予約語なし、内部 ID の発行と復元)、ADR-0012 決定1〜15 (VIA)、ADR-0013 決定1〜4 (カーソルの契約、区間の局所検査の違反の分類、退行、最良試行の診断)、ADR-0020 決定2・3 (FIXED は探索にも障害物にも入れない、端点解決は全 Node・必須点の検査は true の Node だけ)。
- [エンジン開発ガイド](../../../../engine/README.md) の「VIA の実装 (12)」(呼び出し例、ID の移行例、座標・探索の制限、P11 の実測) と「VIA の実現性の調査 (09)」〜「VIA の設計 (11)」(実測の記録)。実装の結果書は `docs/plans/12-via-review.md`、そのレビュー修正 (R1・R2・R4) の結果書は `docs/plans/12a-via-review.md`。
