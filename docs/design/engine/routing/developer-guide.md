# 配線 (routing)　開発者向け
対象　`io.github.tsuyoshioiwa.pdk.routing` と `routing.libavoid` を変更する人向けの説明。内部でどの型がどの責務を担い、要求が結果になるまでどう進み、変更時に何を守るかを示す。VIA の詳細は [routing/via.md](via.md)。利用者向けの仕様は [routing/overview.md](overview.md)。
[エンジン設計の索引](../README.md) へ戻る。

## 責務と境界

- 呼び出し側は application。routing は AUTO と VIA を受け持つ (`RouteRequest.viaPoints` の空だけで区別)。VIA の実装 (展開、復元、再検査、再探索) は [必須通過点 (VIA) の配線](via.md)。FIXED の検査は validation、未指定の接続方向を決めるのは layout。
- ELK 固有の型は `routing.libavoid` に閉じる。`RouteConstraints` と公開契約の型は配線エンジンに依存しない。
- 内部の依存方向。geometry ← routing (公開契約の型、`RouteConstraints`) ← routing.libavoid。validation は `RouteConstraints.forbiddenAreas` と `Endpoint` を共有するが `routing.libavoid` には依存しない。
- 判定の置き場所。接続点の辺上の判定と一致の比較は `Endpoint`、禁止領域の計算は `Node.forbidden()` と `RouteConstraints.forbiddenAreas` (true のノードだけを選ぶ)、線分と矩形の内部交差は `Intersections`。AUTO の出口規則・接続方向は `RouteConstraints.check` (VIA は連結後の経路に同じ判定を使う)。ELK への変換、応答の読み取り、端点の補正、失敗の分類、理由の文言の組み立て、VIA の展開・復元・再探索は `routing.libavoid`。

矢印はソースコード上の依存方向を示す。A → B は A が B の型または機能を利用することを表す (呼び出しの流れやデータの流れではない。処理の振り分けは利用者向けの [overview.md](overview.md#12-パッケージの位置付け))。application の依存関係は実装予定の構成を含む (application が `LibavoidEdgeRouter` を直接生成する想定。DI やファクトリを導入したときは変わる)。

```mermaid
flowchart TD
    APP["application"]
    VAL["validation"]
    GEO["geometry"]

    subgraph ROUTING["routing"]
        API["公開契約の型"]
        RC["RouteConstraints"]
        LA["routing.libavoid"]
    end

    APP --> API
    APP --> LA
    APP --> VAL

    LA --> API
    LA --> RC
    LA --> GEO
    RC --> API
    RC --> GEO
    API --> GEO
    VAL --> API
    VAL --> RC
    VAL --> GEO

    style LA fill:#1168bd,color:#fff
```

### 責務の一覧

要求を受けて結果を返すまでの流れに沿う。

| 責務 | 担当する型 | 所属 | 設計書 |
|---|---|---|---|
| 要求の形と構築時検査 (null、空白、重複)。個々の接続点の正誤はここでは判定しない | `RoutingRequest`、`RouteRequest`、`Identifiers`、`Margins` | routing | [契約](contract.md#要求-routingrequestrouterequest) |
| 図形 (`Node` 1 つ。通過可否 `obstacle` は要求ごとの判定結果)、本体と余白の分離、禁止領域の計算 | `Node` | routing | [契約](contract.md#図形-node) |
| 接続点が本体の指定辺上にあるか、接続点と一致するか (許容 1e-6)。AUTO と FIXED で共有 | `Endpoint` | routing | [契約](contract.md#接続点-endpointnodeid) |
| 結果の形。失敗の 2 階層、1 辺 1 結果、入力順 | `RoutingResult`、`RouteResult`、`RoutingFailureKind`、`RouteFailureKind` | routing | [契約](contract.md#結果-routingresultrouteresult) |
| 禁止領域を true のノードごとに 1 回だけ計算する。AUTO と FIXED で共有 | `RouteConstraints.forbiddenAreas` | routing | [検証](constraints.md#メソッド) |
| AUTO の返却経路の判定 (接続方向、出口規則、禁止領域、有効区間)。配線エンジンに依存しない | `RouteConstraints.check` | routing | [検証](constraints.md#check-の処理順) |
| 全体の進行、JVM 内での直列化 (`LOCK` は要求全体)、プロセスの破棄 (試行単位)、1 試行の起動 (プロトコル層)、結果を入力順に組む | `LibavoidEdgeRouter` (`route`、`launch`)、`ViaRouting` (`assemble`) | routing.libavoid | [接続](libavoid.md#launch-の処理順-プロトコル層)、[VIA](via.md#処理) |
| VIA の起動前検査、展開、内部 ID の対応表、方向候補、復元、再検査、再探索、診断 | `ViaPreflight`、`ViaPlan`、`IdIssuer`、`ViaDummy`、`ThroughDirection`、`CandidateCursor`、`CoordinatePrecision`、`ViaOrderChecker`、`SelfOverlapAnalyzer` | routing.libavoid | [VIA](via.md#責務の一覧) |
| 通過可能なノード (`obstacle` が false) の接続点の仮想要素。退化した線と指定側のピン 1 つ。内部 ID の対応表は `ViaPlan` | `EndpointDummy`、`ThroughDirection.lineBody` | routing.libavoid | [接続](libavoid.md#接続点の仮想要素-endpointdummy)、[VIA](via.md#展開-viaplanbuildexpandthroughdirection) |
| グラフ全体の失敗の構造化 (対象を型付きの ID で持ち、文字列化は復元後の 1 箇所) | `GraphFailure`、`LaunchResult` | routing.libavoid | [VIA](via.md#守る条件)、[接続](libavoid.md#エラーの種別と文言) |
| 配線前の接続点の検証 (辺単位の `INVALID_ENDPOINT`) | `EndpointValidator` | routing.libavoid | [接続](libavoid.md#接続点の検証-endpointvalidator) |
| ELK のグラフへの変換 (平行移動、探索用バッファ、ポート、false のノードの接続点の仮想要素)、応答の読み取り、配線前後の不変の確認 | `ElkGraphMapper` | routing.libavoid | [接続](libavoid.md#elk-のグラフへの変換-elkgraphmapper) |
| `layout()` を呼ぶ唯一の地点。OSGi 外での初期化 | `ElkLayoutInvoker` | routing.libavoid | [接続](libavoid.md#レイアウト呼び出し-elklayoutinvoker) |
| ELK の例外を失敗の種別に分類する | `LibavoidFailureClassifier` | routing.libavoid | [接続](libavoid.md#elk-の例外の分類-libavoidfailureclassifier) |
| 端点の補正 (ELK の応答のためだけ)、理由の文言の組み立て | `RouteValidator` | routing.libavoid | [接続](libavoid.md#経路の検証-routevalidator) |

### 変更対象と確認する試験

変更した型ごとに、まず確認する代表的な試験。全試験の一覧ではなく、責務ごとの導線。試験の期待値の由来は [エンジン開発ガイド](../../../../engine/README.md) の各節。

| 変更対象 | 主な影響範囲 | 確認する試験 |
|---|---|---|
| `Endpoint` | AUTO・FIXED 共通の端点判定 (`isOnEdge`、`matches`) | `EndpointTest`、`EndpointValidatorTest`、`FixedRouteValidatorTest` |
| `Node` | 通過可否 (`obstacle`)、禁止領域・余白 (`forbidden()`) | `NodeTest`、`RouteConstraintsTest` (`falseの図形は…`、`同じ矩形をtrueからfalseに…`) |
| `RoutingRequest`、`RouteRequest`、`Identifiers`、`Margins` | 構築時検査、ID | `RoutingRequestTest` |
| `RoutingResult`、`RouteResult`、失敗の種別 | 結果の形 (2 階層、入力順) | `RoutingResultTest`、`LibavoidEdgeRouterTest` (`結果は入力の辺の順序で1件ずつ返す`) |
| `RouteConstraints` | 接続方向・禁止領域・出口規則 | `RouteConstraintsTest`、`FixedRouteValidatorTest` (FIXED は `forbiddenAreas` だけ共有) |
| `ElkGraphMapper` | 座標変換、探索用バッファ (ポートを持つ true のノードの最大余白)、事前拡張、応答の読み取り、不変の確認、false のノードの本体を登録しないことと接続点の仮想要素 | `ElkGraphMapperTest` (`探索用バッファはポートを持つtrueのノードの…`、`余白20のfalseの図形を追加しても…`、`通過可能なノードの本体はElkNodeにせず…`、`仮想要素の寸法とピンは…`)、`LibavoidEdgeRouterIntegrationTest` (`配線の前後でノードの位置と寸法が変わらない`、`離れた図形の余白が探索用バッファと経路に与える影響を記録する`)、`LibavoidEdgeRouterPassableIntegrationTest` (実プロセス) |
| `ElkLayoutInvoker` | プロセスの起動地点、OSGi 外の初期化 | `LibavoidEdgeRouterIntegrationTest` (実プロセス) |
| `EndpointValidator` | 配線前の接続点の検査と文言 (全ノード。false も同じ規則) | `EndpointValidatorTest`、`LibavoidEdgeRouterTest` (`注釈を接続先にすると…`、`通過可能なノードも接続先になり…`) |
| `RouteValidator` | 端点の補正、検証の理由の文言 | `LibavoidEdgeRouterTest` (`補正で元の非直交応答を隠さない`、`経路探索に失敗した退化した直線は端点不一致と侵入を理由に返す`) |
| `LibavoidFailureClassifier` | 外部プロセスの異常分類 | `LibavoidFailureClassifierTest` |
| `LibavoidEdgeRouter` | 全体制御、失敗単位、入力順、プロセスの破棄 | `LibavoidEdgeRouterTest`、`LibavoidEdgeRouterIntegrationTest` |
| VIA (展開、通過順、自己重複、座標、再探索。起動前検査 (d) の true / false の切り替え) と、通過可能なノードの接続点の仮想要素 (対応表、拒否した辺、同じ接続点の集約) | [VIA](via.md#変更対象と確認する試験) の表、[接続](libavoid.md#接続点の仮想要素-endpointdummy) | `LibavoidEdgeRouterViaTest` (模擬。`同じ矩形をtrueからfalseに切り替えると…` など)、`LibavoidEdgeRouterViaIntegrationTest` (実プロセス)、`LibavoidEdgeRouterPassableIntegrationTest` (実プロセス。Pool の外周への接続と内部の横断、四方向、false 同士、同一ピン、自己ループ、VIA との混在、true が 0 件、迂回量)、`ViaPlanTest` (`通過可能なノードを指す配線する辺の接続点にだけ…`)、`LibavoidEdgeRouterTest` (`通過可能なノードを接続先にすると…`、`拒否した辺の接続点には仮想要素を作らず…`)、`ViaPreflightTest`、`ThroughDirectionTest`、`IdIssuerTest`、`ViaOrderCheckerTest`、`SelfOverlapAnalyzerTest`、`CoordinatePrecisionTest` |

## 契約

利用者との契約 (入出力の型、要求の組み立て方、結果の受け取り方、エラーの種別) は [routing/overview.md](overview.md#2-利用方法) にあり、型ごとの契約は [配線の入出力と公開契約](contract.md#契約) (公開型)、[経路の検証](constraints.md#契約) (`RouteConstraints` の入出力と判定規則)、[ELK Libavoid との接続](libavoid.md#契約) (公開面、ELK への変換、探索用バッファ、検証) にある。**内部実装の変更では公開契約を維持する。公開契約の変更を伴う場合は、Javadoc・利用者向け仕様・関連する設計書・試験を同じ変更で更新する。**

## 処理

### AUTO の処理フロー

`LibavoidEdgeRouter.route` (LOCK の取得と破棄) から `ViaRouting.route` (AUTO だけの要求) と `LibavoidEdgeRouter.launch` (ELK の呼び出しと応答の形式) の流れ。赤はグラフ全体の失敗、橙は辺単位の失敗、緑は完了。VIA が混ざると試行 1 のあとに再探索が加わる ([VIA](via.md#処理))。

```mermaid
flowchart TD
    START(["route(request)"]) --> NULL{"request が null か?"}
    NULL -- はい --> NPE["NullPointerException<br/>配線は始まらない"]
    NULL -- いいえ --> LOCK["LOCK を取得する<br/>JVM 内で直列化する"]
    LOCK --> EMPTY{"edges が空か?"}
    EMPTY -- はい --> C0["Completed (結果なし)<br/>プロセスを起動しない"]
    EMPTY -- いいえ --> EV["両端を検証する<br/>edges の各辺を EndpointValidator に渡す"]
    EV -- "不正な辺" --> IE["results に Failed を置く<br/>INVALID_ENDPOINT<br/>グラフには渡さない"]
    EV -- "正常な辺" --> ROUTABLE["routable に加える"]
    IE --> ANY{"routable が空か?"}
    ROUTABLE --> ANY
    ANY -- はい --> COMP["completed<br/>入力の辺の順序に結果を並べる"]
    ANY -- いいえ --> FA["禁止領域を計算する<br/>RouteConstraints.forbiddenAreas (1 回)"]
    FA --> TOELK["ELK のグラフに変換する<br/>ElkGraphMapper.toElk"]
    TOELK --> LAYOUT["layout() を 1 回呼ぶ<br/>ElkLayoutInvoker が libavoid-server を起動"]
    LAYOUT -- "RuntimeException" --> CLS["例外を分類する<br/>LibavoidFailureClassifier"]
    CLS --> GF1["RoutingResult.Failed<br/>EXECUTABLE_MISSING / START_FAILED /<br/>TIMEOUT / ABNORMAL_EXIT / PROTOCOL_ERROR"]
    LAYOUT -- 正常 --> MOVED{"ノードとポートの<br/>位置・寸法が変わったか?"}
    MOVED -- はい --> GF2["RoutingResult.Failed<br/>PROTOCOL_ERROR"]
    MOVED -- いいえ --> LOOP[["routable の各辺を読み出して検証する<br/>下の図"]]
    LOOP -- "PROTOCOL_ERROR" --> GF3["RoutingResult.Failed<br/>PROTOCOL_ERROR<br/>個別結果をすべて破棄する"]
    LOOP -- "全辺を処理した" --> COMP
    C0 --> FIN["finally でプロセスを破棄する<br/>disposePool"]
    COMP --> FIN
    GF1 --> FIN
    GF2 --> FIN
    GF3 --> FIN
    FIN --> OUT(["RoutingResult を返す"])

    classDef gfail fill:#c62828,color:#fff
    classDef efail fill:#ef6c00,color:#fff
    classDef ok fill:#2e7d32,color:#fff
    class GF1,GF2,GF3,NPE gfail
    class IE efail
    class C0,COMP ok
```

- プロセスの破棄 `disposePool()` は試行 (起動) ごとに `launch` の `finally` で行い、`route()` の `finally` でもう一度行う (例外経路でも破棄を保証するため)。後始末で投げられた `RuntimeException` は握りつぶす (意図的な例外処理。配線結果に影響させないため)。破棄の呼び出しは保証するが、破棄の成功までは保証しない。`request` が null のときはロック取得前に `NullPointerException` となり、破棄は実行されない。`close()` は冪等で、`route` のあとは通常不要。
- グラフ全体の失敗では、すでに `INVALID_ENDPOINT` と判定した辺の結果も返さない。`Failed` 1 件だけ。
- `completed` は応答の並びではなく `request.edges()` をたどって結果を並べる。結果のない辺があれば `IllegalStateException` (プログラムの誤り)。
- 手順の番号付きの説明は [ELK Libavoid との接続](libavoid.md#launch-の処理順-プロトコル層) (プロトコル層) と [VIA](via.md#処理) (起動前検査、復元・再検査、再探索)。

### 辺ごとの読み出しと検証

```mermaid
flowchart TD
    IN(["routable の辺 1 本"]) --> READ["経路を読み出す<br/>ElkGraphMapper.readRoute<br/>最初のセクション、平行移動を戻す"]
    READ -- "セクションがない" --> P1["PROTOCOL_ERROR<br/>応答にエッジの経路がない"]
    READ -- "座標が有限でない" --> P2["PROTOCOL_ERROR<br/>有限でない座標が含まれる"]
    READ -- "経路がある" --> O1{"生の点列が水平・垂直か?<br/>Polyline.isOrthogonal"}
    O1 -- いいえ --> P3["PROTOCOL_ERROR<br/>水平・垂直でない"]
    O1 -- はい --> SNAP["端点を接続点に合わせる<br/>RouteValidator.snapEndpoints<br/>差が 1e-6 以下の始点・終点だけ"]
    SNAP --> O2{"補正後も水平・垂直か?"}
    O2 -- いいえ --> P3
    O2 -- はい --> VAL{"経路が制約を満たすか?<br/>RouteValidator.validate が RouteConstraints.check に委譲"}
    VAL -- "始点・終点の不一致、接続方向の違反、<br/>有効区間なし、禁止領域の内部" --> UC["RouteResult.Failed<br/>UNSATISFIABLE_CONSTRAINT<br/>その辺だけ"]
    VAL -- "違反なし" --> R["RouteResult.Routed"]
    P1 --> STOP(["グラフ全体の失敗で返す<br/>残りの辺は処理しない"])
    P2 --> STOP
    P3 --> STOP
    UC --> NEXT(["次の辺へ"])
    R --> NEXT

    classDef gfail fill:#c62828,color:#fff
    classDef efail fill:#ef6c00,color:#fff
    classDef ok fill:#2e7d32,color:#fff
    class P1,P2,P3,STOP gfail
    class UC efail
    class R ok
```

- `validate` の理由の並びは 始点・終点の不一致、向き違反 (接続元、接続先)、有効区間なし、侵入。禁止領域・出口規則・接続方向の規則は [経路の検証](constraints.md#判定の規則-adr-0006-決定4adr-0007-決定34adr-0008)。

## VIA の実装

VIA は実装済み ([必須通過点 (VIA) の配線](via.md) に契約、処理 (再探索の処理フローを含む)、守る条件、エラーの文言、備考がある)。AUTO の処理を変えるときに必要な情報だけをここに残す。

- `LibavoidEdgeRouter.route` は `LOCK` を要求全体で保持し、`ViaRouting` に進行を委譲する。`ViaRouting` は起動前検査と展開を済ませてから、試行 (起動) ごとに `LibavoidEdgeRouter.launch` を呼ぶ。AUTO だけの要求でも同じ経路を通り、試行は 1 回、再探索はない。
- `launch` はプロトコル層 (変換、起動、プロセスの破棄、ノード不変の確認、応答の形式) までを担い、失敗は `GraphFailure` として構造化して返す ([ELK Libavoid との接続](libavoid.md#launch-の処理順-プロトコル層))。辺ごとの意味の検証 (AUTO は `RouteValidator.validate`、VIA は区間の局所検査と連結後の検証) は `ViaRouting` が行う。AUTO の辺の検証の順序と文言は従前と変わらない。
- ELK のグラフには仮想要素 (`ViaDummy`) が図形のあとに加わり、辺は入力順 (VIA の辺はその位置で区間に展開) に並ぶ。`ElkGraphMapper.readRoute` はセクション数を検査する (0 個は欠落、2 個以上は重複、どちらもグラフ全体の `PROTOCOL_ERROR`)。
- 通過可能なノード (`obstacle` が false) の本体は ELK のグラフに渡さない。配線する辺の端点が false のノードを指すときは、`ViaPlan.build` がその接続点に仮想要素 (`EndpointDummy`) を発行し (内部 ID は VIA の仮想要素と同じ `IdIssuer`)、`ViaPlan.Graph.endpointDummies` として全試行で同じものを `launch` に渡す。辺の `RouteRequest` は元の `Endpoint` のままなので、AUTO の検証も VIA の復元も従来どおり元の辺・元のノードで行う ([ELK Libavoid との接続](libavoid.md#接続点の仮想要素-endpointdummy))。
- 内部 ID を理由の文字列に埋め込まない。グラフ全体の失敗の対象は `EdgeId` / `NodeId` のまま `GraphFailure` で持ち、`ViaRouting.toFailure` が対応表で元の辺 ID と番号に戻してから文字列化する (ADR-0011 決定7)。

## 守る条件

処理を変更しても守る条件と、守らないと起きること。

| 条件 | 守らないと起きること |
|---|---|
| 結果は入力の辺一覧から組み立てる。応答の並びは使わない。入力にない ID、重複 ID を含めない | 応答の並びは保証されず、呼び出し側が辺と結果を取り違える。1 辺 1 結果・入力順の契約が壊れる (ADR-0002 決定5) |
| 端点の解決 (辺上の判定、接続方向) は全ノードで行い、禁止領域の生成・VIA 必須点の (d)・経路の侵入検査・探索用バッファは true のノードだけを使う。false の余白は禁止領域にもバッファにも事前拡張にも加えない。false の本体は探索用の矩形に渡さず、使う接続点 (配線する辺の端点だけ) に仮想要素を置く。仮想要素はバッファ・事前拡張・VIA の必須点・経路分割数に数えず、復元と検証は元の `EdgeId` と元のノードの ID で行う | false の図形を接続先にできなくなるか、false の図形の内部を通る経路を誤って拒む。false に大きな余白を与えると true 側の探索が妨げられる。false の本体を渡すと Pool の内部を横切る経路が見つからない。仮想要素を検証に混ぜると、false のノードにない禁止領域で経路を誤って拒む (ADR-0020 決定1・3、「影響と検証事項」) |
| 生の応答の直交性は補正の前に検査する | 端点を接続点に合わせる補正で斜線が水平・垂直に見えることがあり、配線エンジンとの約束が守られていない応答を成功として返す (ADR-0004 決定2) |
| 端点の補正は許容誤差 (`Endpoint.TOLERANCE`) 内だけ。矩形を縮小しない、中間点を丸めない | 矩形を縮めると境界近くの本当の侵入を見逃す。中間点を丸めると検証済みの経路と描画位置がずれる (ADR-0004 決定4) |
| 検証は要求された余白 (`Node.forbidden()`) そのもので行う。探索用バッファ (`SEARCH_GAP` を含む) と混ぜない | 余白は図形ごとの最低保証距離 (硬い制約)。探索用バッファは配線エンジンの探索を調整するための値で、グラフ全体に一律 (ポートを持つ true のノードの最大余白 + 0.5) であり、図形ごとの要求余白とは異なる。検証に流用すると、要求を満たす経路を誤って拒否したり、図形ごとの要求余白を正しく判定できなくなったりする (例: 余白 2 と余白 5 のノードがあるとバッファは 5.5 で、余白 2 のノードから 3px の経路は要求を満たすがバッファでは拒否される) (ADR-0006 決定3) |
| 配線の前後でノードとポートの位置・寸法はビット単位で同じ | ELK は既定でポート座標を書き換える (`0.0 → -0.0`)。書き換えを許すと接続点が指定辺から外れ、検証が通っても入力と違う図になる (ADR-0003 決定5) |
| 配線エンジンのプロセスは試行ごとに生成・破棄し、異なる試行間・要求間で再利用しない。AUTO だけの要求は 1 要求につき 1 試行、VIA の再探索は最大 16 試行 | プロセスを再利用した場合に、同一入力から異なる経路が返る事象を検証時に観測した (常に起きるわけではない。アダプターでプール破棄を無効にしても再現しなかった)。原因は未特定で、再現性を優先する (ADR-0003 決定1、ADR-0005) |
| グラフ全体の失敗では個別結果を返さない。すでに判定した辺単位の結果も返さない | 辺ごとの結果は配線処理が完了したときだけ意味を持つ。一部の辺だけ返すと、呼び出し側が不完全な図を描く (ADR-0002 決定5) |
| 入力のリスト、点列、図形は変更しない。返却経路の点列も正規化せず、点を削除・並べ替えしない | 呼び出し側が渡した図形と結果の経路が食い違い、再現性が失われる。意味のある点 (必須通過点) が消える (ADR-0006 決定4) |
| `reason` の文言で処理を分岐させない。分岐は `kind` で行う | 文言は診断のために変わり得る。文言に依存する呼び出し側は文言の変更で壊れる (利用者向けの契約、overview.md の 4.1) |

各型の細かい条件 (ELK への変換、探索用バッファ、出口規則の走査、FIXED との共有) は各設計書の「守る条件」 ([配線の入出力と公開契約](contract.md#守る条件)、[経路の検証](constraints.md#守る条件)、[ELK Libavoid との接続](libavoid.md#守る条件))。

## エラーの種別と文言

種別と発生条件は利用者向けの [routing/overview.md](overview.md#5-エラー仕様)。文言の全表は [ELK Libavoid との接続](libavoid.md#エラーの種別と文言)。開発者はどこで何を作るかを確認する。

| 作る場所 | 種別 | 文言の由来 |
|---|---|---|
| `EndpointValidator.validate` → `LibavoidEdgeRouter.endpointProblem` | `INVALID_ENDPOINT` | 図形にない、本体の指定辺上にない。通過可否は影響しない。両端なら「接続元: … / 接続先: …」 |
| `LibavoidFailureClassifier.classify` | `EXECUTABLE_MISSING`、`START_FAILED`、`TIMEOUT`、`ABNORMAL_EXIT`、`PROTOCOL_ERROR` | ELK の例外の文言と経過時間。[分類の表](libavoid.md#elk-の例外の分類-libavoidfailureclassifier) |
| `LibavoidEdgeRouter.launch` → `GraphFailure` → `ViaRouting.toFailure` | `PROTOCOL_ERROR` | ノード・ポートの移動 (`GeometrySnapshot.differenceFrom`)、セクション欠落・重複 (`readRoute`)、非有限座標 (`Point` の構築時の例外)、非直交 (`isOrthogonal`)。対象は「辺「F1」」「辺「V2」の区間 1」「ノード A」「辺「V2」の必須点 0 (仮想要素)」「ノード P の EAST 辺の接続点 (500.0, 100.0) (仮想要素)」と書く ([VIA](via.md#エラーの種別と文言)) |
| `RouteValidator.validate` | `UNSATISFIABLE_CONSTRAINT` | `Endpoint.matches` の不一致、`RouteConstraints.check` の `Violations` (向き、有効区間、侵入) を「 / 」で連結。VIA の連結後の経路も同じ |
| `ViaPreflight`、`ViaRouting.restore` / `diagnose` | `INVALID_ENDPOINT`、`UNSATISFIABLE_CONSTRAINT`、`UNSUPPORTED_CONSTRAINT` | [VIA](via.md#エラーの種別と文言) |

## 備考

- 固定経路は検査のみで、探索にも障害物にも入れない (ADR-0020 決定2)。`fixedRoutes` は配線に使っていない (ADR-0003 決定7。細い矩形の障害物にすると交差まで禁じられる)。
- 通過可能な図形 (`obstacle` が false) は、本体を探索用の矩形に渡さず、使う接続点にだけ仮想要素を置く ([ELK Libavoid との接続](libavoid.md#接続点の仮想要素-endpointdummy))。実プロセスでは Pool の外周への接続と Pool の内部の横断 (VIA を含む) が同じグラフで成立した。仮想要素の近くでは別の辺がバッファの分だけ迂回する (迂回量ゼロは保証しない)。未測定の条件は [ELK Libavoid との接続](libavoid.md#備考)。
- 動作環境 (OS、ELK と libavoid-server の版) は未決定 (ADR-0012 決定15)。別マシン・別ビルド間の再現性は未確認 (ADR-0005)。
- `EXECUTABLE_MISSING`、`START_FAILED`、`ABNORMAL_EXIT` は実プロセスでは再現できておらず、分類規則は ELK の例外文言による単体試験だけで固定している。
- プロセスを再利用したときの非再現性の原因は特定できていない。スパイクでは 10×10 が 10 回中 10 種類になったが、アダプターでプール破棄を無効にしても再現しなかった。
- `ElkGraphMapper.readRoute` はセクション 2 つ以上を重複として検出する (`RouteRead.Duplicated`、グラフ全体の `PROTOCOL_ERROR`。ADR-0012 決定9)。server が複数セクションを返すことは観測されておらず、模擬 (`ElkGraphMapperTest` の `セクションが2つ以上あれば重複として読み取る`、`LibavoidEdgeRouterViaTest`) だけで確認している。
- 実プロセス (libavoid-server) が自己ループに返す経路は、同じポートに戻る辺 (接続元と接続先が同じ `Endpoint`) については確認した: 2 点未満の経路で返り、ELK の例外としてグラフ全体の `PROTOCOL_ERROR` になる (true のノードも false のノードの接続点の仮想要素も同じ。`LibavoidEdgeRouterPassableIntegrationTest`)。同じノードの別々のポートに戻る辺は配線できる。帯の中で折れ返す経路や長さ 0 の点列は模擬応答だけで検証している ([経路の検証](constraints.md#備考))。
- VIA の再探索の上限 16 と列挙順の妥当性は、実プロセスでは Q1・Q4・Q8・再訪の入力 (`LibavoidEdgeRouterViaIntegrationTest`) と、脚本化した模擬 (`LibavoidEdgeRouterViaTest` の S1〜S6、R1〜R5) による。実図で自己重複の出る入力の数、「候補なし」「上限到達」になる実入力、保護辺の退行 (R3) は実プロセスでは未確認 (結果書 `docs/plans/11-via-design-review.md` §8、`docs/plans/12-via-review.md`)。[VIA](via.md#備考) |

## 関連資料

- 利用者向けの [routing/overview.md](overview.md)。主題ごとの設計書は [配線の入出力と公開契約](contract.md)、[経路の検証](constraints.md)、[ELK Libavoid との接続](libavoid.md)。[横断の概要](../overview.md)、[FIXED の配線前検査](../validation/fixed.md)、[座標と経路の値](../geometry.md)。
- ADR-0002 決定3・5・10 (グラフ単位、失敗の 2 階層、振り分け)、ADR-0003 決定1・3・7 (新規プロセス、`NO_ROUTE` を返さない、固定経路を渡さない)、ADR-0004 (端点の補正)、ADR-0006 決定3〜6 (最低保証距離、経路の検証、探索用バッファ)、ADR-0008 (有効区間と自己ループ)、ADR-0011 決定6・7・8 (内部 ID の発行と復元、ELK の identifier)、ADR-0012 決定1〜15 (VIA)、ADR-0013 決定1〜4 (VIA の改訂。差分のみ)、ADR-0020 決定1〜3 (`Node` の統一、FIXED は検査のみ、端点解決と禁止領域の判定の分離) と「影響と検証事項」(通過可能な図形は接続点の仮想要素で表す)。
- [必須通過点 (VIA) の配線](via.md) (VIA の契約、処理、守る条件、エラー、備考)。VIA の設計の根拠と実測は [エンジン開発ガイド](../../../../engine/README.md) の「VIA の実現性の調査 (09)」〜「VIA の実装 (12)」と結果書 `docs/plans/09-via-review.md`、`docs/plans/11-via-design-review.md`、`docs/plans/12-via-review.md`。
- 同ガイドの「2. パッケージの責務」「3. 処理順と依存方向」「LibavoidEdgeRouter の処理」。実測 (経路の座標、性能、反復の種類数、バッファの帯) は「試験結果」「ADR-0006 の実装と実測」「再現性」「未検証」。
