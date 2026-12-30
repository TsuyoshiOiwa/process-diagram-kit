# 配線 (routing)　開発者向け
対象　`io.github.tsuyoshioiwa.pdk.routing` と `routing.libavoid` を変更する人向けの説明。内部でどの型がどの責務を担い、要求が結果になるまでどう進み、変更時に何を守るか、VIA を実装するときに決まっていることを示す。利用者向けの仕様は [routing/overview.md](overview.md)。
[エンジン設計の索引](../README.md) へ戻る。

## 責務と境界

- 呼び出し側は application。routing は AUTO だけを受け持つ。FIXED の検査は validation、未指定の接続方向を決めるのは layout。
- ELK 固有の型は `routing.libavoid` に閉じる。`RouteConstraints` と公開契約の型は配線エンジンに依存しない。
- 内部の依存方向。geometry ← routing (公開契約の型、`RouteConstraints`) ← routing.libavoid。validation は `RouteConstraints.forbiddenAreas` と `Endpoint` を共有するが `routing.libavoid` には依存しない。
- 判定の置き場所。接続点の辺上の判定と一致の比較は `Endpoint`、禁止領域の計算は `RoutingShape.forbidden()` と `RouteConstraints.forbiddenAreas`、線分と矩形の内部交差は `Intersections`。AUTO の出口規則・接続方向は `RouteConstraints.check`。ELK への変換、応答の読み取り、端点の補正、失敗の分類、理由の文言の組み立ては `routing.libavoid`。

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
| 図形の型分離 (接続できる `Node`、できない `Obstacle`)、本体と余白の分離、禁止領域の計算 | `RoutingShape`、`Node`、`Obstacle` | routing | [契約](contract.md#図形-routingshapenodeobstacle) |
| 接続点が本体の指定辺上にあるか、接続点と一致するか (許容 1e-6)。AUTO と FIXED で共有 | `Endpoint` | routing | [契約](contract.md#接続点-endpointnodeid) |
| 結果の形。失敗の 2 階層、1 辺 1 結果、入力順 | `RoutingResult`、`RouteResult`、`RoutingFailureKind`、`RouteFailureKind` | routing | [契約](contract.md#結果-routingresultrouteresult) |
| 禁止領域を図形ごとに 1 回だけ計算する。AUTO と FIXED で共有 | `RouteConstraints.forbiddenAreas` | routing | [検証](constraints.md#メソッド) |
| AUTO の返却経路の判定 (接続方向、出口規則、禁止領域、有効区間)。配線エンジンに依存しない | `RouteConstraints.check` | routing | [検証](constraints.md#check-の処理順) |
| 全体の進行、JVM 内での直列化、要求ごとのプロセスの破棄、結果を入力順に組む | `LibavoidEdgeRouter` | routing.libavoid | [接続](libavoid.md#routelocked-の処理順) |
| 配線前の接続点の検証 (辺単位の `INVALID_ENDPOINT`) | `EndpointValidator` | routing.libavoid | [接続](libavoid.md#接続点の検証-endpointvalidator) |
| ELK のグラフへの変換 (平行移動、探索用バッファ、ポート)、応答の読み取り、配線前後の不変の確認 | `ElkGraphMapper` | routing.libavoid | [接続](libavoid.md#elk-のグラフへの変換-elkgraphmapper) |
| `layout()` を呼ぶ唯一の地点。OSGi 外での初期化 | `ElkLayoutInvoker` | routing.libavoid | [接続](libavoid.md#レイアウト呼び出し-elklayoutinvoker) |
| ELK の例外を失敗の種別に分類する | `LibavoidFailureClassifier` | routing.libavoid | [接続](libavoid.md#elk-の例外の分類-libavoidfailureclassifier) |
| 端点の補正 (ELK の応答のためだけ)、理由の文言の組み立て | `RouteValidator` | routing.libavoid | [接続](libavoid.md#経路の検証-routevalidator) |

### 変更対象と確認する試験

変更した型ごとに、まず確認する代表的な試験。全試験の一覧ではなく、責務ごとの導線。試験の期待値の由来は [エンジン開発ガイド](../../../../engine/README.md) の各節。

| 変更対象 | 主な影響範囲 | 確認する試験 |
|---|---|---|
| `Endpoint` | AUTO・FIXED 共通の端点判定 (`isOnEdge`、`matches`) | `EndpointTest`、`EndpointValidatorTest`、`FixedRouteValidatorTest` |
| `RoutingShape`、`Node`、`Obstacle` | 禁止領域・余白 (`forbidden()`) | `RoutingShapeTest`、`RouteConstraintsTest` |
| `RoutingRequest`、`RouteRequest`、`Identifiers`、`Margins` | 構築時検査、ID | `RoutingRequestTest` |
| `RoutingResult`、`RouteResult`、失敗の種別 | 結果の形 (2 階層、入力順) | `RoutingResultTest`、`LibavoidEdgeRouterTest` (`結果は入力の辺の順序で1件ずつ返す`) |
| `RouteConstraints` | 接続方向・禁止領域・出口規則 | `RouteConstraintsTest`、`FixedRouteValidatorTest` (FIXED は `forbiddenAreas` だけ共有) |
| `ElkGraphMapper` | 座標変換、探索用バッファ、応答の読み取り、不変の確認 | `ElkGraphMapperTest`、`LibavoidEdgeRouterIntegrationTest` (`配線の前後でノードの位置と寸法が変わらない`) |
| `ElkLayoutInvoker` | プロセスの起動地点、OSGi 外の初期化 | `LibavoidEdgeRouterIntegrationTest` (実プロセス) |
| `EndpointValidator` | 配線前の接続点の検証と文言 | `EndpointValidatorTest`、`LibavoidEdgeRouterTest` |
| `RouteValidator` | 端点の補正、検証の理由の文言 | `LibavoidEdgeRouterTest` (`補正で元の非直交応答を隠さない`、`経路探索に失敗した退化した直線は端点不一致と侵入を理由に返す`) |
| `LibavoidFailureClassifier` | 外部プロセスの異常分類 | `LibavoidFailureClassifierTest` |
| `LibavoidEdgeRouter` | 全体制御、失敗単位、入力順、プロセスの破棄 | `LibavoidEdgeRouterTest`、`LibavoidEdgeRouterIntegrationTest` |
| VIA (実装時) | 展開、通過順、自己重複、座標 | 試作の `ViaOrderCheckerTest`、`SelfOverlapAnalyzerTest`、`CoordinatePrecisionTest`、`ViaMixedSpikeTest` と、計画 12 の受入試験 (P01〜P11) |

## 契約

利用者との契約 (入出力の型、要求の組み立て方、結果の受け取り方、エラーの種別) は [routing/overview.md](overview.md#2-利用方法) にあり、型ごとの契約は [配線の入出力と公開契約](contract.md#契約) (公開型)、[経路の検証](constraints.md#契約) (`RouteConstraints` の入出力と判定規則)、[ELK Libavoid との接続](libavoid.md#契約) (公開面、ELK への変換、探索用バッファ、検証) にある。**内部実装の変更では公開契約を維持する。公開契約の変更を伴う場合は、Javadoc・利用者向け仕様・関連する設計書・試験を同じ変更で更新する。**

## 処理

### AUTO の処理フロー

`LibavoidEdgeRouter.route` と `routeLocked` の流れ。赤はグラフ全体の失敗、橙は辺単位の失敗、緑は完了。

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

- `routeLocked` の実行後は正常・異常を問わず `finally` で `disposePool()` を呼び出す。後始末で投げられた `RuntimeException` は握りつぶす (意図的な例外処理。配線結果に影響させないため)。破棄の呼び出しは保証するが、破棄の成功までは保証しない。`request` が null のときはロック取得前に `NullPointerException` となり、破棄は実行されない。`close()` は冪等で、`route` のあとは通常不要。
- グラフ全体の失敗では、すでに `INVALID_ENDPOINT` と判定した辺の結果も返さない。`Failed` 1 件だけ。
- `completed` は応答の並びではなく `request.edges()` をたどって結果を並べる。結果のない辺があれば `IllegalStateException` (プログラムの誤り)。
- 手順の番号付きの説明は [ELK Libavoid との接続](libavoid.md#routelocked-の処理順)。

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

## VIA の設計 (実装時)

VIA は設計が決まっていて未実装 (ADR-0012、およびその決定7・10・13 の一部を改訂する ADR-0013)。実装するときに推測せずに済む決定をまとめる。本実装の完了後は `routing/via.md` に独立させ (再探索の処理フローを含む)、ここには AUTO の変更に必要な情報だけを残す。利用者向けの契約は [routing/overview.md](overview.md#31-配線方式の扱い)。試作 (`ViaCandidateA`、`ViaEdge`、`ViaOrderChecker`、`SelfOverlapAnalyzer`) は `src/test` の `routing.libavoid` 配下にあり、本番に移すのは決定に沿う部分だけ。

用語。

| 用語 | 意味 |
|---|---|
| clean | 経路の検証に成功し、正の長さの自己重複がない状態 |
| retryTargets | 初回試行で経路を取得できたが、自己重複が検出された VIA 辺の集合 |
| advance | 次の試行で方向候補を進める辺の集合 (前の試行で clean でない retryTargets。全員が退行だけの試行ではカーソルが残る retryTargets 全員) |
| 保護辺 (protectedEdges) | 初回試行で正常に配線でき、再探索による悪化を防ぐ対象 (AUTO と VIA)。候補を替えない |
| 退行 | 保護辺が Failed になるか、保護対象の VIA 辺に正の長さの自己重複が出ること (警告は数えない) |

| 項目 | 決定 | 根拠 |
|---|---|---|
| 公開契約 | `RouteRequest(EdgeId, Endpoint source, Endpoint target, List<Point> viaPoints)`。3 引数は `viaPoints = List.of()`。空なら AUTO。`RouteResult.Routed` に `List<RouteWarning> warnings` を加える (2 引数は残す)。`RouteWarningKind { POINT_CONTACT, SELF_CROSSING, REVISIT }` | ADR-0012 決定1・14 |
| 起動前検査 | 仮想要素を加える前に元の図形だけで検査する。1 辺 1 理由、順序は 端点 (`INVALID_ENDPOINT`) → 必須点の入力不成立 → 座標の表現可能性 → 方式未対応ピン。拒否した辺の仮想要素・区間は作らない。全辺が拒否なら起動 0 回 | ADR-0012 決定4・5 |
| 展開 | 必須点 1 つに仮想要素 1 つ (A-line)。水平通過は幅 0 × 高さ 1、垂直通過は幅 1 × 高さ 0。退化していない軸側の対向ピン、ピン座標は必須点そのもの。幅・高さ 0 と退化軸側のピンは server が異常終了するので送信前に排除。n 点を n+1 区間に分ける。仮想要素は `routing.libavoid` の内部型で、`RoutingRequest.shapes` に載せない。余白 0、バッファ B は元の図形から計算 | ADR-0012 決定6 |
| 方向 | 主軸規則。D = P(i+1) − P(i−1) の主軸と符号で対向ポートの向きを決め、常に直進する。同値は水平優先。前後の点が同じ座標 (両軸とも 0) なら到着方向 P(i) − P(i−1) に直進する (非連続の再訪 S → A → B → A → T の点 B で発生し得る)。到着方向も 0 になるのは連続同一点で、起動前検査で拒否されるため通常は到達しない (そのときは WEST → EAST の防御)。入力だけから決まる。再探索の代替候補は ADR-0013 決定1 のカーソルが列挙順 (`W>E, E>W, N>S, S>N`、必須点番号を外側) で 1 つずつ返し、主軸規則の組は返さない | ADR-0012 決定7、ADR-0013 決定1 |
| 送信 | すべての VIA の区間と AUTO を 1 つのグラフにまとめ、候補 1 つにつき 1 起動。プロセスは試行 (起動) ごとに新規に生成・破棄し、排他制御は要求単位 (下記)。平行移動、マイクロレイアウトの省略、返却経路の検証は AUTO と同じ。内部 ID は ADR-0011 決定6 の発行器で、復元は `SegmentKey` / `DummyKey` の対応表だけ | ADR-0012 決定8、ADR-0011 決定6・7 |
| 復元 | 区間番号順に連結し、接合で前の終点・次の始点・必須点が補正後に完全一致することを確認 (補線しない)。不一致はその辺だけの `UNSATISFIABLE_CONSTRAINT`。`readRoute` にセクション 2 つ以上の検出を加える (`PROTOCOL_ERROR`) | ADR-0012 決定9 |
| 再検査 | 区間の局所検査 (応答あり、有限、補正前後で直交、長さ 0 でない区間あり、両端がポートに一致) と結合後の検査 (接合、`RouteConstraints.check` を元の図形・元の両端で、通過順 `ViaOrderChecker`、自己重複 `SelfOverlapAnalyzer`) に分ける。区間単位では禁止領域・出口規則・接続方向を見ない。応答の欠落・重複、非有限、非直交はグラフ全体の `PROTOCOL_ERROR`、長さ 0 のみ・両端不一致は辺単位 (AUTO と同じ分類) | ADR-0012 決定10、ADR-0013 決定2 |
| 座標 | 各必須点の X・Y が「+1000 平行移動後に有効 6 桁 (半分は偶数へ) で戻るか」を起動前に判定 (`BigDecimal` の 6 桁丸めと `Endpoint.TOLERANCE`)。戻らなければその辺だけ拒否。丸めはしない。AUTO の端点は変えない | ADR-0012 決定11 |
| 自己重複 | 正の長さの重複 (`REVERSAL`、`OVERLAP_SAME`、`OVERLAP_OPPOSITE`) は失敗 (再探索で解消できなければ)。点接触・自己交差・非連続の再訪は警告。許容値なし | ADR-0012 決定12 |
| 再探索 | 対象は試行 1 で「成功したが正の長さの自己重複がある」VIA 辺 (retryTargets)。保護辺 (試行 1 で成功し clean の AUTO・VIA) は候補を替えず、Failed になるか VIA が clean でなくなることを退行とする。採用条件は「retryTargets がすべて clean かつ退行なし」。試行の前に advance の辺のカーソルを `next()` で 1 つずつ進める (主軸規則の組は返さない)。候補は必要になった時点で 4 進カウンタで 1 つずつ生成し、全列挙しない。`route()` 1 回あたりの起動数は 16 が上限 (初回を含む)。時間による打ち切りは設けない。採用できなければ最良の試行 (退行のない試行のうち clean な retryTargets が最多) を 1 つだけ公開し、辺を寄せ集めない。理由は公開した試行のその辺の結果と辺ごとの試行回数から作る | ADR-0012 決定13、ADR-0013 決定1・3・4 |
| 失敗の単位 | グラフ全体の失敗は初回も再探索中も個別結果を返さない。VIA を扱えない `EdgeRouter` 実装だけがその辺に `UNSUPPORTED_CONSTRAINT` を返す (application が VIA を一律に未対応とする旧設計は ADR-0012 で改訂され、一度も本番実装されていない) | ADR-0012 決定3 |

**プロセスのライフサイクル (実装時に確認する)。** 排他制御とプロセスの単位を次に統一する。現行の `route()` は `routeLocked` の返却後に `finally` でプールを破棄するので、再探索を `routeLocked` の中のループで書くと、試行間でプロセスが再利用され得る。プロセスの生成・破棄は**試行 (起動) 単位**で行い、試行間での再利用を防ぐ。`LOCK` は `route()` 全体で保持し、再探索中も解放しない。試行の途中で例外が出たときの後始末を実装時に確認する。

| 項目 | AUTO | VIA |
|---|---|---|
| 排他制御 | 要求単位 | 要求単位 |
| プロセスの生成・破棄 | 試行単位 | 試行単位 |
| 最大試行回数 | 1 回 | 16 回 (初回を含む) |
| 起動前に全辺が拒否 | 起動 0 回 | 起動 0 回 |

```mermaid
flowchart TD
    A["route 開始"] --> B["LOCK 取得"]
    B --> C["起動前検査"]
    C --> D{"配線対象があるか"}
    D -->|いいえ| E["入力順で Completed を構築"]
    D -->|はい| F["初回候補を決定"]

    F --> G["配線エンジンを起動"]
    G --> H["応答の検証・失敗の分類"]
    H --> I["finally でプロセスを破棄"]
    I --> J{"グラフ全体の失敗か"}

    J -->|はい| K["全試行の個別結果を破棄"]
    K --> L["RoutingResult.Failed"]

    J -->|いいえ| M{"再探索が必要か"}
    M -->|はい| N{"次の候補があり起動数が16未満か"}
    N -->|はい| O["次の候補を生成"]
    O --> G
    N -->|いいえ| P["最良の試行を採用"]
    M -->|いいえ| Q["採用結果を確定"]

    P --> E
    Q --> E
    E --> R["LOCK 解放"]
    L --> R
    R --> S["結果を返却"]

    classDef fail fill:#c62828,color:#fff
    classDef ok fill:#2e7d32,color:#fff
    classDef process fill:#1168bd,color:#fff
    class K,L fail
    class E ok
    class G,I process
```

再探索中にタイムアウトなどグラフ全体の失敗が起きたときは、**それまでの最良試行を返さず** `Failed` 1 件を返す (ADR-0012 決定13)。1 辺も進められる候補がなければ起動せず「候補なし」で最良試行を採用する (ADR-0013 決定1)。

実装時に確認すること。`RouteRequest` と `RouteResult.Routed` の Javadoc と利用者向けの仕様を同じ変更で更新する。`DiagnosticCode` との対応 (警告の表示) は validation・scene の実装時に決める。12 の受入試験は `docs/plans/12-via-implementation.md` の P01〜P11。

## 守る条件

処理を変更しても守る条件と、守らないと起きること。

| 条件 | 守らないと起きること |
|---|---|
| 結果は入力の辺一覧から組み立てる。応答の並びは使わない。入力にない ID、重複 ID を含めない | 応答の並びは保証されず、呼び出し側が辺と結果を取り違える。1 辺 1 結果・入力順の契約が壊れる (ADR-0002 決定5) |
| 生の応答の直交性は補正の前に検査する | 端点を接続点に合わせる補正で斜線が水平・垂直に見えることがあり、配線エンジンとの約束が守られていない応答を成功として返す (ADR-0004 決定2) |
| 端点の補正は許容誤差 (`Endpoint.TOLERANCE`) 内だけ。矩形を縮小しない、中間点を丸めない | 矩形を縮めると境界近くの本当の侵入を見逃す。中間点を丸めると検証済みの経路と描画位置がずれる (ADR-0004 決定4) |
| 検証は要求された余白 (`RoutingShape.forbidden()`) そのもので行う。探索用バッファ (`SEARCH_GAP` を含む) と混ぜない | 余白は図形ごとの最低保証距離 (硬い制約)。探索用バッファは配線エンジンの探索を調整するための値で、グラフ全体に一律 (接続可ノードの最大余白 + 0.5) であり、図形ごとの要求余白とは異なる。検証に流用すると、要求を満たす経路を誤って拒否したり、図形ごとの要求余白を正しく判定できなくなったりする (例: 余白 2 と余白 5 のノードがあるとバッファは 5.5 で、余白 2 のノードから 3px の経路は要求を満たすがバッファでは拒否される) (ADR-0006 決定3) |
| 配線の前後でノードとポートの位置・寸法はビット単位で同じ | ELK は既定でポート座標を書き換える (`0.0 → -0.0`)。書き換えを許すと接続点が指定辺から外れ、検証が通っても入力と違う図になる (ADR-0003 決定5) |
| 配線エンジンのプロセスは試行ごとに生成・破棄し、異なる試行間・要求間で再利用しない。現行の AUTO は 1 要求につき最大 1 試行である | プロセスを再利用した場合に、同一入力から異なる経路が返る事象を検証時に観測した (常に起きるわけではない。アダプターでプール破棄を無効にしても再現しなかった)。原因は未特定で、再現性を優先する (ADR-0003 決定1、ADR-0005) |
| グラフ全体の失敗では個別結果を返さない。すでに判定した辺単位の結果も返さない | 辺ごとの結果は配線処理が完了したときだけ意味を持つ。一部の辺だけ返すと、呼び出し側が不完全な図を描く (ADR-0002 決定5) |
| 入力のリスト、点列、図形は変更しない。返却経路の点列も正規化せず、点を削除・並べ替えしない | 呼び出し側が渡した図形と結果の経路が食い違い、再現性が失われる。意味のある点 (必須通過点) が消える (ADR-0006 決定4) |
| `reason` の文言で処理を分岐させない。分岐は `kind` で行う | 文言は診断のために変わり得る。文言に依存する呼び出し側は文言の変更で壊れる (利用者向けの契約、overview.md の 4.1) |

各型の細かい条件 (ELK への変換、探索用バッファ、出口規則の走査、FIXED との共有) は各設計書の「守る条件」 ([配線の入出力と公開契約](contract.md#守る条件)、[経路の検証](constraints.md#守る条件)、[ELK Libavoid との接続](libavoid.md#守る条件))。

## エラーの種別と文言

種別と発生条件は利用者向けの [routing/overview.md](overview.md#5-エラー仕様)。文言の全表は [ELK Libavoid との接続](libavoid.md#エラーの種別と文言)。開発者はどこで何を作るかを確認する。

| 作る場所 | 種別 | 文言の由来 |
|---|---|---|
| `EndpointValidator.validate` → `LibavoidEdgeRouter.endpointProblem` | `INVALID_ENDPOINT` | 図形にない、接続点を持てない要素を指す、本体の指定辺上にない。両端なら「接続元: … / 接続先: …」 |
| `LibavoidFailureClassifier.classify` | `EXECUTABLE_MISSING`、`START_FAILED`、`TIMEOUT`、`ABNORMAL_EXIT`、`PROTOCOL_ERROR` | ELK の例外の文言と経過時間。[分類の表](libavoid.md#elk-の例外の分類-libavoidfailureclassifier) |
| `LibavoidEdgeRouter.routeLocked` | `PROTOCOL_ERROR` | ノード・ポートの移動 (`GeometrySnapshot.differenceFrom`)、セクション欠落 (`readRoute` が空)、非有限座標 (`Point` の構築時の例外)、非直交 (`nonOrthogonal`) |
| `RouteValidator.validate` | `UNSATISFIABLE_CONSTRAINT` | `Endpoint.matches` の不一致、`RouteConstraints.check` の `Violations` (向き、有効区間、侵入) を「 / 」で連結 |

## 備考

- 固定経路の「極力回避」は未決定。server プロトコルに固定経路を指定する指令がなく、細い矩形の障害物にすると交差まで禁じられる。`fixedRoutes` は配線に使っていない (ADR-0003 決定7)。
- 動作環境 (OS、ELK と libavoid-server の版) は未決定 (ADR-0012 決定15)。別マシン・別ビルド間の再現性は未確認 (ADR-0005)。
- `EXECUTABLE_MISSING`、`START_FAILED`、`ABNORMAL_EXIT` は実プロセスでは再現できておらず、分類規則は ELK の例外文言による単体試験だけで固定している。
- プロセスを再利用したときの非再現性の原因は特定できていない。スパイクでは 10×10 が 10 回中 10 種類になったが、アダプターでプール破棄を無効にしても再現しなかった。
- `ElkGraphMapper.readRoute` は最初のセクションだけを読み、セクション 2 つ以上を検出しない。server が複数セクションを返すことは観測されていない。VIA の実装で検出を加える (ADR-0012 決定9)。
- 実プロセス (libavoid-server) が自己ループに返す経路は未確認。帯の中で折れ返す経路や長さ 0 の点列は模擬応答だけで検証している ([経路の検証](constraints.md#備考))。
- VIA の再探索の上限 16 と列挙順の妥当性は、一時試験の入力と脚本化した追跡 (S1〜S6、R1〜R5) だけによる。実図で自己重複の出る入力の数、「候補なし」「上限到達」になる実入力、保護辺の退行 (R3) は未確認 (結果書 `docs/plans/11-via-design-review.md` §8)。

## 関連資料

- 利用者向けの [routing/overview.md](overview.md)。主題ごとの設計書は [配線の入出力と公開契約](contract.md)、[経路の検証](constraints.md)、[ELK Libavoid との接続](libavoid.md)。[横断の概要](../overview.md)、[FIXED の配線前検査](../validation/fixed.md)、[座標と経路の値](../geometry.md)。
- ADR-0002 決定3・5・10 (グラフ単位、失敗の 2 階層、振り分け)、ADR-0003 決定1・3・7 (新規プロセス、`NO_ROUTE` を返さない、固定経路を渡さない)、ADR-0004 (端点の補正)、ADR-0006 決定3〜6 (最低保証距離、経路の検証、探索用バッファ)、ADR-0008 (有効区間と自己ループ)、ADR-0011 決定6・7・8 (内部 ID の発行と復元、ELK の identifier)、ADR-0012 決定1〜15 (VIA)、ADR-0013 決定1〜4 (VIA の改訂。差分のみ)。
- VIA の設計の根拠と実測は [エンジン開発ガイド](../../../../engine/README.md) の「VIA の実現性の調査 (09)」〜「VIA の設計 (11)」と結果書 `docs/plans/09-via-review.md`、`docs/plans/11-via-design-review.md`。実装の計画は `docs/plans/12-via-implementation.md`。
- 同ガイドの「2. パッケージの責務」「3. 処理順と依存方向」「LibavoidEdgeRouter の処理」。実測 (経路の座標、性能、反復の種類数、バッファの帯) は「試験結果」「ADR-0006 の実装と実測」「再現性」「未検証」。
