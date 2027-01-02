# 配線 (routing) の概要
対象　`io.github.tsuyoshioiwa.pdk.routing` を application などから呼び出す人向けの仕様。呼び出しに使う型、入力・出力の契約、エラー、実行特性を示す。パッケージ内部の構成、処理フロー、変更時に守る条件は開発者向けの [routing/developer-guide.md](developer-guide.md)。
[エンジン設計の索引](../README.md) へ戻る。

## 1. 責務と境界

### 1.1 提供する機能

- グラフ (図) 単位で自動配線を行う。確定済みのノードを動かさず、辺の経路 (始点・折れ点・終点の水平・垂直の点列) を決める (ADR-0002 決定3)。配線方式は AUTO (全経路を決める) と VIA (利用者が指定した必須通過点を指定順に必ず通り、その間を自動配線する) の 2 つ (ADR-0012 決定1・2)。
- 返却経路が制約 (接続点に一致、指定方向に出る、禁止領域を通らない) を満たすかは routing 自身が検証する。満たさなければ黙って受け入れず、失敗として返す。水平・垂直でない経路など配線エンジンとの約束が守られなかった応答は、辺単位ではなくグラフ全体の失敗にする (5. エラー仕様)。
- 配線方式 (AUTO / VIA / FIXED) の振り分けは呼び出し側が行う (3.1)。
- routing は通過可否 (`Node.obstacle()`、要求ごとの判定結果) と接続点の検査だけを担う。何を接続先にできるか (業務上の接続可否) と、どの図形を回避するか (辺と図形の z の比較) は呼び出し側が決めて渡す (ADR-0018、ADR-0020)。
- 外部ライブラリ (ELK) 固有の型は公開しない。利用者は `geometry`、`routing` の型だけを使う。

### 1.2 パッケージの位置付け

```mermaid
flowchart TD
    L["layout<br/>配置・接続点の確定"]
    A["application<br/>配線方式の振り分け"]
    R["routing<br/>自動配線 (AUTO・VIA)"]
    V["validation<br/>固定経路の検査"]
    M["application<br/>結果の統合"]
    S["scene<br/>描画情報の構築"]

    L --> A
    A -->|"AUTO / VIA"| R
    A -->|FIXED| V
    R -->|RoutingResult| M
    V -->|検査結果| M
    M --> S

    style R fill:#1168bd,color:#fff
```

呼び出し側 (application) が実装することは、図の指定から各辺の配線方式を読み、AUTO と VIA を routing へ、FIXED を validation へ渡し、それぞれの結果を辺の ID で突き合わせて図にまとめること。VIA の成功時の警告 (`Routed.warnings()`) は application が ROUTING の WARNING (`BuildDiagnostic`) に変換し、他工程の診断と併せて整列する (ADR-0023 決定1・4。実装済み。[application の概要](../application/overview.md#53-実行順と表示順))。Scene への渡し方は未実装。

### 1.3 担当しないこと

| やらないこと | 担当 |
|---|---|
| 配線方式 (AUTO / VIA / FIXED) の振り分け | application |
| FIXED の固定経路の検査、禁止領域への侵入の警告 | validation (`FixedRouteValidator`) |
| 業務上の接続可否 (何を接続先にできるか)、どの図形を回避するか (辺と図形の z の比較)、境界への接触を許容するかの業務上の判断 | application、validation |
| 未指定の接続方向を決める、文字計測、配置 | layout |
| 利用者が指定した座標の変更や、制約を緩和する経路の補正・削除・再配線 | routing では行わない。ただし配線エンジンの出力に含まれる許容誤差 (1e-6) 内の端点のずれは、接続点に合わせて補正する |
| 描画、診断の表示 | scene、render、cli |

### 1.4 対応状況

設計で決まっていることと、今の実装で動くことを区別する。

| 方式 | 現行実装 | 設計上の担当 | 設計 |
|---|---|---|---|
| AUTO | 対応済み | routing | — |
| VIA | 対応済み (2026-12-31、計画 12)。`RouteRequest` の第 4 成分 `viaPoints`、`LibavoidEdgeRouter` が配線する。実装は [必須通過点 (VIA) の配線](via.md) | routing | ADR-0012・0013。契約は 3.1 |
| FIXED | 検査のみ対応 (`validation.FixedRouteValidator`)。FIXED は検査のみとし、AUTO・VIA の探索にも障害物にも入れない。`fixedRoutes` を渡しても配線結果は変わらない | validation | [FIXED の配線前検査](../validation/fixed.md)、ADR-0020 決定2 |
| 通過可能な図形 (`obstacle` が false の `Node`) を接続先にする、Pool の内部を横切る配線 | 対応済み (2027-01-01)。false の本体は探索用の矩形に登録せず、使う接続点にだけ仮想要素を置く。Pool の外周への接続と、Pool の内部を横切る (必須点を通る) 別の辺が同じグラフで配線できる ([ELK Libavoid との接続](libavoid.md#接続点の仮想要素-endpointdummy))。仮想要素の近くでは別の辺が迂回することがある (6.3) | routing | ADR-0020 決定1・3、「影響と検証事項」 |

## 2. 利用方法

### 2.1 最小の呼び出し例

A [0, 80, 100, 60] の右側の接続点 (100, 110) から B [400, 80, 100, 60] の左側の接続点 (400, 110) への辺を、A・B の間にある注釈 (本体 [190, 94, 120, 32]、余白 4) を避けて配線する。

```java
import java.util.List;

import io.github.tsuyoshioiwa.pdk.geometry.*;   // Point, Rect, Side
import io.github.tsuyoshioiwa.pdk.routing.*;    // EdgeId, Endpoint, Node, NodeId, RouteRequest, RouteResult, RoutingRequest, RoutingResult
import io.github.tsuyoshioiwa.pdk.routing.libavoid.LibavoidEdgeRouter;

// 図形。本体と余白は別に渡す。余白を矩形に加算しない。
// 第 4 成分 obstacle は「この要求で禁止領域を作るか」(辺と図形の z から呼び出し側が決める。通過可能な Pool なら false)
Node a = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 0, true);
Node b = new Node(new NodeId("B"), new Rect(400, 80, 100, 60), 0, true);
Node note = new Node(new NodeId("NOTE-001003"), new Rect(190, 94, 120, 32), 4, true);   // 端点にならない注釈

// 接続点。side はノードの外向き。経路は接続元から EAST に出て、接続先には EAST 向きに進入する
Endpoint source = new Endpoint(new NodeId("A"), new Point(100, 110), Side.EAST);
Endpoint target = new Endpoint(new NodeId("B"), new Point(400, 110), Side.WEST);

// VIA の辺。必須点は図全体の座標系、通過する順序 (3 引数のコンストラクターは viaPoints = List.of() で AUTO)
RouteRequest v2 = new RouteRequest(new EdgeId("V2"), source, target, List.of(new Point(150, 60), new Point(350, 60)));

RoutingRequest request = new RoutingRequest(
        List.of(a, b, note),
        // AUTO と VIA を混在させられる。結果はこの順序で 1 辺 1 結果
        List.of(v2, new RouteRequest(new EdgeId("F1"), source, target)),
        List.of());  // 固定経路がないときは空リスト

RoutingResult result;
try (LibavoidEdgeRouter router = new LibavoidEdgeRouter()) {
    result = router.route(request);
}

switch (result) {
    case RoutingResult.Completed completed -> {
        for (RouteResult r : completed.results()) {
            switch (r) {
                case RouteResult.Routed routed -> {
                    System.out.println(routed.edgeId().value() + " " + routed.route().points());
                    for (RouteWarning w : routed.warnings()) {   // VIA だけ。POINT_CONTACT / SELF_CROSSING / REVISIT
                        System.out.println("  " + w.kind() + " " + w.reason());
                    }
                }
                case RouteResult.Failed failed ->
                        System.out.println(failed.edgeId().value() + " " + failed.kind() + " " + failed.reason());
            }
        }
    }
    case RoutingResult.Failed failed -> System.out.println(failed.kind() + " " + failed.reason());
}
```

- プロセス期限を変えるには `withProcessTimeout(Duration)` を使う。**期限だけを変えた別のインスタンスを返し、元のインスタンスは変わらない。** `var router = new LibavoidEdgeRouter().withProcessTimeout(Duration.ofSeconds(30));` とする。`router.withProcessTimeout(...)` と書くだけでは `router` の期限は変わらない。期限は 1 回のプロセス起動に適用され、VIA の再探索では最大 16 回起動し得る (6.2)。
- `close()` は通常不要だが、`AutoCloseable` なので try-with-resources に書ける。
- VIA で返る結果の形 (成功・個別失敗・警告・全体失敗) と ID の移行例は [エンジン開発ガイド](../../../../engine/README.md) の「VIA の実装 (12)」。

### 2.2 公開型の索引

パッケージは `io.github.tsuyoshioiwa.pdk.geometry`、`io.github.tsuyoshioiwa.pdk.routing`、`io.github.tsuyoshioiwa.pdk.routing.libavoid`。各型・コンストラクタ・メソッドの契約 (引数の意味、null の許容、構築時の例外、結果の内容と順序) は Javadoc を正本とする。契約を確認するときは `engine/src/main/java/` 配下のソースを直接読む (HTML として通読するときは [エンジン開発ガイド](../../../../engine/README.md) の「コマンド」)。ここは目的から型を引く索引で、Javadoc と同じ内容は書かない。Javadoc に置けない型ごとの事情 (例外メッセージ、パッケージ私有の検証、ID の空白文字の扱い) は [配線の入出力と公開契約](contract.md)。

| 目的 | 型・メソッド | この文書で扱うこと |
|---|---|---|
| 配線を実行する | `EdgeRouter.route(RoutingRequest)`、実装 `LibavoidEdgeRouter` (`withProcessTimeout`、`close`) | 3.1 配線方式の扱い、6.2 プロセス期限と `route()` の応答時間 |
| 要求を組む | `RoutingRequest`、`RouteRequest`、`Node` (`obstacle`)、`Endpoint`、`FixedRoute` | 3.1、3.2 要求の組み立て方 |
| ID と座標 | `NodeId`、`EdgeId`、`geometry` の `Point`、`Rect`、`Polyline` | 3.3 ID のルール、[座標と経路の値](../geometry.md) |
| 結果を受け取る | `RoutingResult.Completed` / `Failed`、`RouteResult.Routed` / `Failed`、`RouteWarning` / `RouteWarningKind` | 4. 出力仕様 |
| 失敗の種別 | `RoutingFailureKind`、`RouteFailureKind` | 5. エラー仕様 |

### 2.3 入出力の型の関係

`RouteRequest` (辺 1 本) と `RoutingRequest` (グラフ)、`RouteResult` (辺 1 本) と `RoutingResult` (グラフ) は名前が似ているが別の型。`RoutingResult.Failed` と `RouteResult.Failed` も別の型 (失敗の単位が違う)。

```mermaid
classDiagram
    class EdgeRouter {
        <<interface>>
        +route(RoutingRequest) RoutingResult
    }
    class LibavoidEdgeRouter
    class RoutingRequest
    class RouteRequest
    class Node {
        +NodeId id
        +Rect body
        +double margin
        +boolean obstacle
    }
    class Endpoint
    class FixedRoute
    class RoutingResult { <<interface>> }
    class GraphCompleted["RoutingResult.Completed"]
    class GraphFailed["RoutingResult.Failed"]
    class RouteResult { <<interface>> }
    class EdgeRouted["RouteResult.Routed"]
    class EdgeFailed["RouteResult.Failed"]
    class RouteWarning
    class RouteWarningKind

    EdgeRouter <|.. LibavoidEdgeRouter
    EdgeRouter ..> RoutingRequest : 入力
    EdgeRouter ..> RoutingResult : 出力
    RoutingRequest "1" *-- "0..*" Node : nodes (端点になる図形と、端点にならない true の図形)
    RoutingRequest "1" *-- "0..*" RouteRequest : edges (AUTO と VIA)
    RoutingRequest "1" *-- "0..*" FixedRoute : fixedRoutes
    RouteRequest "1" *-- "2" Endpoint : source, target
    RouteRequest ..> Point : viaPoints (順序付き)
    Endpoint ..> NodeId : nodeId (参照)
    RoutingResult <|.. GraphCompleted
    RoutingResult <|.. GraphFailed
    GraphCompleted "1" *-- "0..*" RouteResult : results (入力順)
    RouteResult <|.. EdgeRouted
    RouteResult <|.. EdgeFailed
    EdgeRouted "1" *-- "0..*" RouteWarning : warnings
    RouteWarning --> RouteWarningKind : kind
```

## 3. 入力仕様

### 3.1 配線方式の扱い

どの辺がどの方式かは図の指定 (diagram) が持ち、振り分けは呼び出し側が行う。routing には方式を切り替える引数もメソッドもなく、`edges` の各辺の形 (`viaPoints` が空かどうか) だけで区別する (ADR-0002 決定10、ADR-0012 決定1)。

| 方式 | 呼び出し側がすること | routing へ渡すもの | routing から返るもの |
|---|---|---|---|
| AUTO | `RouteRequest` (3 引数、または `viaPoints` が空) を `edges` に入れる | `edges` | `Routed` (警告は空) または `Failed` |
| VIA | 必須点を指定順に並べた `RouteRequest` (4 引数) を `edges` に入れる。座標は図全体の座標系で、layout が接続点を確定したあとの値 | `edges` | `Routed` (`warnings` があり得る) または `Failed` |
| FIXED | `validation.FixedEdge` として [FIXED の配線前検査](../validation/fixed.md) に渡す。固定経路があれば `FixedRoute` を `fixedRoutes` に登録する (検査のみ。AUTO・VIA の探索にも障害物にも入れない。ADR-0020 決定2) | `fixedRoutes` (重複検査だけ) | 何も返らない |

VIA の意味は「始点から終点まで、指定した点を指定順に必ず通り、その間を自動配線する」(ADR-0012 決定2)。各点で曲がる必要はなく、点そのものの 90 度の折れは表現しない (折れは点の外 0.5px の先で起きる)。必須点の削除・並べ替え・座標の丸め・補正、失敗時の AUTO への切替はしない。制約を満たせない場合は辺単位の失敗とする。VIA を扱えない `EdgeRouter` 実装は、必須点の指定された辺に `UNSUPPORTED_CONSTRAINT` を返す (ADR-0012 決定3)。`LibavoidEdgeRouter` は VIA を配線する。application が VIA を一律に未対応とする旧設計 (ADR-0002 決定10) は ADR-0012 で改訂された。

VIA に固有の入力条件 (起動前に拒否される必須点の位置、座標の精度、再探索の上限) は 3.2 と 6.3。詳細仕様は ADR-0012・0013 および開発者向け設計書 ([routing/via.md](via.md)) を参照する。

### 3.2 要求の組み立て方

`RoutingRequest(List<Node> nodes, List<RouteRequest> edges, List<FixedRoute> fixedRoutes)`。3 つの引数はすべて必須。固定経路がない場合は `List.of()` を指定する。

**`nodes` 図形。** すべて `Node(NodeId id, Rect body, double margin, boolean obstacle)` で渡す (ADR-0020 決定3)。辺の端点になる図形 (通過可否を問わない) と、端点にならない図形の両方を同じリストに入れる。本体 `body` と余白 `margin` は別に持ち、余白を矩形に加算しない (禁止領域は `Node.forbidden()` = 本体 + 余白)。

- `obstacle` は、この要求で経路がその図形の禁止領域 (本体 + 余白) の内部を通ってはいけないかどうか。呼び出し側が辺と図形の z から決める (図形の型に固定しない。ADR-0018 決定1、ADR-0020 決定3)。`true` なら禁止領域を作り、`false` なら本体の通過を許して余白を適用しない。接続点の検査 (本体の指定辺上、接続方向) はどちらでも同じに行う。
- 辺によって回避すべき図形が違うときは、障害物集合ごとに要求を分ける (ADR-0021 決定1)。ラベル (見出しを含む) は障害物にしない (ADR-0019 決定1)。

**`edges` 配線する辺。** `RouteRequest(EdgeId, Endpoint source, Endpoint target)` (AUTO) または `RouteRequest(EdgeId, Endpoint source, Endpoint target, List<Point> viaPoints)` (VIA) のリスト。結果はこの順序で 1 辺 1 結果返る。接続点は次を満たすこと。
- `Endpoint.nodeId` が `nodes` 内の `Node` の ID と一致する。通過可否にかかわらず、どの `Node` も接続先になれる。`nodes` にない ID を指すと `INVALID_ENDPOINT` になる。
- `Endpoint.position` がその `Node` の**本体**の `side` 側の辺上にある (許容 1e-6)。余白の外周ではない。角の点は隣接するどちらの辺でもよい。
- `Endpoint.side` は接続元・接続先ともに**ノードの外向き**を指定する。経路は接続元では指定方向に出発し、接続先では指定方向の**逆向き**に進入する。方向の判定には最初および最後の長さが 0 でない区間を使う。

| 接続点 | 指定する `side` | 経路の進行方向 |
|---|---|---|
| 接続元 (A の右端) | `EAST` | `EAST` に出る |
| 接続先 (B の左端) | `WEST` | `EAST` 向きに進入する (指定方向の逆) |

**`fixedRoutes` 固定経路の登録。** `FixedRoute(EdgeId, Polyline)` のリスト。FIXED は検査のみで、AUTO・VIA の探索にも障害物にも入れない (ADR-0020 決定2)。`LibavoidEdgeRouter` は固定経路を配線に使わず、指定しても配線結果には影響しない。エッジ ID の重複検査 (`edges` との両方への登録、`fixedRoutes` 内の重複) は行われる。固定経路そのものの検査は validation が行う。

### 3.3 ID のルール

ID は `Node.id().value()` (`NodeId.value()`)、`EdgeId.value()` の文字列。採番 (連番の割り当て) は routing は行わない (ADR-0011)。

| 規則 | 内容 |
|---|---|
| 禁止文字・予約語 | ない。任意の文字列を使える (`__pdk_`、`#`、`~` を含む ID も可) (ADR-0011 決定4) |
| 拒否される値 | null、空文字・空白のみ |
| 比較 | `String.equals`。大文字小文字を区別し、Unicode 正規化・trim をしない (ADR-0011 決定2)。`A` と `a` は別の ID |
| 一意性 | 図形の ID (`Node` の `NodeId.value()`) は図形どうしで一意 (`obstacle` の真偽は区別しない)。辺の ID (`EdgeId`) は `edges` 内と `fixedRoutes` 内でそれぞれ一意で、両方に入れない |
| 名前空間 | 図形と辺は別々。`Node` `A` と `EdgeId` `A` は共存する (ADR-0011 決定1) |
| 参照 | `Endpoint.nodeId` は `nodes` 内の `Node` の ID との完全一致で解決する。複数の辺が同じノードを参照するのは正常。通過可否 (`obstacle`) は解決に影響しない |

NBSP などの空白文字の扱い、重複時のメッセージ、ELK との関係は [配線の入出力と公開契約](contract.md#要求-routingrequestrouterequest)。

### 3.4 入力時の例外

`RoutingRequest` の構築時と `route` の呼び出し時に、呼び出し側の誤りだけを例外で返す。`IllegalArgumentException` または `NullPointerException`。null のリスト、null の要素、空白の ID、重複する図形 ID、`edges` 内の重複するエッジ ID、`edges` と `fixedRoutes` の両方にあるエッジ ID、`fixedRoutes` 内の重複、`viaPoints` の null のリスト・null の要素、非有限の座標 (`Point` の構築時)、null の `request`。個々の接続点の正誤や必須点の位置はここでは判定せず、配線時にその辺だけの `INVALID_ENDPOINT` / `UNSATISFIABLE_CONSTRAINT` になる。

## 4. 出力仕様

### 4.1 結果の受け取り方

`RoutingResult` は sealed interface。2 階層で、失敗の発生単位を分ける (ADR-0002 決定5)。

| 状態 | 結果 |
|---|---|
| 全辺成功 | `Completed` + `Routed` のみ |
| 一部失敗 | `Completed` + `Routed` / `Failed` の混在 |
| 全辺が経路探索に失敗 | `Completed` + `Failed` のみ |
| 配線処理自体が完了しない | `Failed` (エッジの数に関係なく 1 件、個別結果なし) |

```mermaid
flowchart TD
    A["RoutingRequest の構築"] --> B{"構築成功？"}
    B -->|いいえ| C["入力例外への対応"]
    B -->|はい| D["EdgeRouter.route"]
    D --> E{"RoutingResult"}
    E -->|Failed| F["グラフ全体の失敗処理"]
    E -->|Completed| G["各辺の結果を取得"]
    G --> H{"RouteResult"}
    H -->|Routed| I["経路を採用"]
    H -->|Failed| J["辺単位の失敗処理"]
```

- `Completed` は配線処理が完了したことを表し、個々の辺の成功までは保証しない。辺ごとに `Routed` か `Failed` かを見る。入力 `edges` の各エッジに同じ ID の結果がちょうど 1 件、入力と同じ順序で入る。`find(EdgeId)` で引ける。`edges` が空なら結果なしの `Completed`。
- `Failed` のとき、routing 内部で判定した辺単位の結果は返らない。呼び出し側はその要求を配線できなかったものとして扱う。ただし、**application は routing の呼び出し前に検出した診断 (FIXED 検査の診断など) や、先行する要求で得た辺単位の失敗と警告を、グラフ全体の失敗時にも保持する** (ADR-0002 決定5、ADR-0021 決定2。実装済み。[application の概要](../application/overview.md#52-停止条件))。例: 要求 1 で辺 F2 が接続点不正 (`INVALID_ENDPOINT`)、要求 2 がタイムアウトでグラフ全体の `Failed` のとき、最終的に残るのは F2 の `INVALID_ENDPOINT` と、要求 2 の全辺を対象とする `TIMEOUT` の 1 件である。要求 2 の辺について routing が判定しかけた内容は返らない。
- `Routed.route()` は `Polyline`。始点・折れ点・終点の順の点列 (`points()`)。連続する同じ点はそのまま残る。
- **呼び出し側は `kind` を使って処理を分岐する。`reason` は診断情報として使い、メッセージ文字列に依存した処理分岐は行わない。**

### 4.2 経路の保証範囲

`Routed` として返った経路について、利用者が期待してよいこと。

| 項目 | 保証 |
|---|---|
| ノードの位置・寸法を変更しない | あり。変わっていればグラフ全体の `PROTOCOL_ERROR` |
| 始点・終点が接続点に一致する | あり (許容 1e-6) |
| 接続方向を守る (接続元から指定方向に出て、接続先に指定方向の逆から入る) | あり |
| 全区間が水平・垂直 | あり。違えばグラフ全体の `PROTOCOL_ERROR` |
| `obstacle` が true の図形の禁止領域 (本体 + 余白) の内部も通らない | あり。ただし自分の接続ノードの余白は、接続点から指定方向へ抜けるまでの区間に限って通る。境界に触れるだけは通過に含めない。false の図形の内部は通ることがある (6.3) |
| 通過可能な図形 (false) を接続先にできる。Pool の外周への接続と、Pool の内部を横切る別の辺 (VIA を含む) が同じ要求で配線できる | あり。始点・終点は本体の辺上の接続点に一致し、接続方向を守る。false の余白はバッファにも使わない。接続点に置く仮想要素の近く (探索用バッファの幅) を通る別の辺は迂回することがある (6.3) |
| 入力順で 1 辺 1 結果を返す | あり (`Completed` の場合)。起動前に拒否した辺も `Failed` として 1 件 |
| VIA の経路が必須点を指定順に通り、必須点を頂点として保持する | あり (直線上の点も頂点)。隣接区間の共有端だけを 1 点にまとめ、他の頂点は削除・並べ替えしない |
| VIA の経路に正の長さの自己重複がない | あり。再探索で解消しなければ `UNSATISFIABLE_CONSTRAINT`。点接触・自己交差・再訪は `warnings` |
| 同一環境・同一入力における経路の再現性 | 検証済みの範囲 (1 辺、同一ポート 2 辺、グリッド 5×5、10×10、VIA 混在の 10×10) では一致。再現性を高めるため要求ごとに新規プロセスを使用する。任意の入力に対する一致は未保証 (ADR-0005) |
| 固定経路 (`fixedRoutes`) を回避する | しない。FIXED は検査のみで、探索にも障害物にも入れない (ADR-0020 決定2) |
| 辺同士が交差しない、重複しない | 保証なし。配線エンジンが極力避けるだけで、同じ接続点から出る辺は区間を共有する |
| 最短経路になる | 保証なし |
| 経路が存在すれば必ず見つける | 保証なし。探索上の制約 (6.3 の帯) で見つからないことがある |

## 5. エラー仕様

グラフ全体の失敗 (`RoutingResult.Failed`、`RoutingFailureKind`) は配線処理自体が完了しなかった原因。辺単位の失敗 (`RouteResult.Failed`、`RouteFailureKind`) は配線処理は完了し、その辺だけが得られなかった原因。優先順は 入力例外 → グラフ全体の `Failed` → 辺単位の `Failed`。グラフ全体の失敗が返ったとき、すでに判定していた辺単位の結果は返らない。文言の例は [ELK Libavoid との接続](libavoid.md#エラーの種別と文言)。

### 5.1 グラフ単位の失敗

| 種別 | 発生条件 |
|---|---|
| `EXECUTABLE_MISSING` | ネイティブの実行ファイルが見つからない、展開できない |
| `START_FAILED` | プロセスを起動できない (実行権限、依存ライブラリの欠落など) |
| `TIMEOUT` | プロセス期限を過ぎた (6.2) |
| `ABNORMAL_EXIT` | プロセスが異常終了した、応答なしで終わった、通信が途切れた |
| `PROTOCOL_ERROR` | 配線エンジンとの約束が守られなかった。ノード・ポートの位置・寸法が変わった、応答に辺の経路がない、座標が有限でない、経路が水平・垂直でない、解読できない例外。その時点で打ち切り |

### 5.2 辺単位の失敗

| 種別 | 発生条件 |
|---|---|
| `INVALID_ENDPOINT` | 接続点の指定が不正。図形にないノードを指す、本体の指定辺上にない。通過可否は判定に影響しない。配線前に判定 |
| `UNSATISFIABLE_CONSTRAINT` | 制約を充足する経路がない。返却経路と接続点の不一致、禁止領域 (true の図形) の内部を通る、接続方向の不一致、長さ 0 でない区間がない。経路が塞がれている、帯の中で折れ返すなど。VIA では、指定できない位置の必須点 (前の点・始点・終点と同じ地点、接続元・接続先の本体や第三者の true の図形の禁止領域の内部、6 桁で表せない座標)、連結後の再検証違反、必須点を通れない、正の長さの自己重複が解消できない場合も (3.1) |
| `UNSUPPORTED_CONSTRAINT` | 未対応の指定。VIA を扱えない `EdgeRouter` 実装が、経由点の指定された辺に返す (ADR-0012 決定3)。`LibavoidEdgeRouter` は通常返さない (方式の対象外の仮想要素・ピンが生成された場合だけ) |
| `NO_ROUTE` | 定義されているが `LibavoidEdgeRouter` は返さない。経路がないことは libavoid が伝えないため、`UNSATISFIABLE_CONSTRAINT` として検出される (ADR-0003 決定3) |

## 6. 実行特性と制約

### 6.1 実行環境

`LibavoidEdgeRouter` は JAR 内蔵のネイティブ実行ファイル (libavoid-server) を一時ディレクトリ (`java.io.tmpdir`) へ展開して起動する。そこへの書き込み権限と実行権限が要る。動作環境 (OS、ELK と libavoid-server の版) は未決定。

### 6.2 スレッド安全性・タイムアウト

| 項目 | 仕様 |
|---|---|
| 呼び出し方式 | 同期・ブロッキング |
| 処理単位 | グラフ単位 (`RoutingRequest` 1 件) |
| スレッド安全性 | あり。`LibavoidEdgeRouter` のインスタンスは不変 |
| 並列実行 | JVM 内で直列化される (全インスタンスで 1 つの排他)。複数スレッドから呼ぶと、他のスレッドの配線が終わるまで待つ |
| 外部プロセス | 配線対象の辺がある要求ごとに起動して破棄する (再現性のため)。辺がなければ起動しない |
| 既定のプロセス期限 | 10 秒 (`DEFAULT_PROCESS_TIMEOUT`) |
| プロセス期限の変更 | `withProcessTimeout(Duration)` |

**プロセス期限と `route()` の最大応答時間は同じではない。**

- プロセス期限は 1 回の外部プロセスの起動から応答までを対象にする。`route()` の応答時間は、(1) 他スレッドの配線を待つ時間、(2) 自分の配線 (接続点の検証、変換、外部プロセス、応答の検証)、(3) プロセスの後始末、の合計。
- (1) の待ち時間は自分のプロセス期限に**含まれない**。`route()` にロック待ちの上限はなく、待ち時間は先に実行中の配線の所要時間 (それぞれが自分のプロセス期限まで) による。
- タイムアウト時の所要時間はプロセス期限より長い。期限を過ぎてからプロセスを破棄し、ELK が固定で約 0.5 秒待ってから例外を返すため。期限は厳密な上限ではない (監視スレッドが期限を過ぎてから破棄する)。
- `route()` 全体の時間制限は設けていない。application 側でタイムアウトを設計するときは、配線を 1 スレッドから呼ぶか、ロック待ちを見込むこと。
- VIA では、初回に正の長さの自己重複の出た VIA 辺の方向候補を変えて再探索する。1 要求あたりの外部プロセスの起動回数は最大 16 回 (初回を含む)。各起動にプロセス期限が適用される。既定設定では、各起動が期限付近まで処理を続けた場合、約 168 秒を要する可能性がある (ADR-0012 決定13)。実測では 1 辺 7〜12ms/回、119 辺で VIA 混在 25〜55ms/回。ロック待ちやその他の処理時間も加わるため、`route()` 全体の応答時間に上限は設けていない。時間による打ち切りは設けない (再現性のため)。結果は起動数だけで決まる。

### 6.3 既知の制約

- 探索ではグラフ全体に一律のバッファ (辺の端点になる true のノードの最大余白 + 0.5) を図形の回避幅として使う (探索用の調整値であり、返却経路の最低離隔距離を保証する値ではない)。余白の小さいノードも最大の余白 + 0.5 だけ離す扱いになる。端点にならない true のノードは「余白 + 0.5 − バッファ」だけ事前拡張して渡すので、離れた図形の大きな余白でバッファは膨らまない (06 B-06)。false のノードの余白はバッファにも事前拡張にも使わない。バッファ B に対して隙間が B 以上 2B 未満の 2 図形は直接接続も通過もできないことがある (余白 0 なら隙間 0.5〜1 px 未満、余白 4 なら 4.5〜9 px 未満)。整数の位置に小数の寸法のノードを置くと隙間が小数になり、この帯に入ることがある (ADR-0006「この決定が受け入れる制約」)。
- 通過可能な図形 (`obstacle` が false) の本体は探索用の矩形として配線エンジンに渡さない。辺の端点になる false の図形は、使う接続点にだけ小さな仮想要素 (幅 0 × 高さ 1、または幅 1 × 高さ 0) を置いて表す ([ELK Libavoid との接続](libavoid.md#接続点の仮想要素-endpointdummy))。仮想要素は配線エンジンでは他の図形と同じ障害物で探索用バッファの分だけ離されるので、接続点の近く (バッファ 0.5 なら接続点から 0.5px 以内、バッファ 4.5 なら 4.5px 以内) を通る別の辺はその外へ迂回する (実測では往復で最大 1px、9px)。迂回量ゼロは保証しない。
- 配線エンジンは平行移動後の座標を有効 6 桁で出力する。座標の絶対値が 10 倍になるごとに表現可能な刻みも 10 倍になる (目安: 元の座標 0〜9,000 で 0.01、9,000〜99,000 で 0.1、99,000〜999,000 で 1、999,000〜9,999,000 で 10、以降も同様。例: 999001 は 999000 に戻る)。AUTO の端点は往復変換後の誤差が許容 (1e-6) を超えた場合にだけ `UNSATISFIABLE_CONSTRAINT` (始点・終点の不一致) になる (例: 250.125 は 0.005 ずれる)。座標は丸めない。AUTO の端点には起動前の判定はない (VIA の経由点に対する起動前判定は ADR-0012 決定11)。
- 同じ接続点から出る複数の辺は始点側の区間を共有する。同じポートに戻る自己ループ (接続元と接続先が同じ接続点) は、実プロセスでは 2 点未満の経路で返るためグラフ全体の `PROTOCOL_ERROR` になる (true の図形も false の図形も同じ)。帯の中で折れ返す経路や長さ 0 の点列が返った場合は `UNSATISFIABLE_CONSTRAINT` になる。

## 7. 関連資料

- 開発者向けの [routing/developer-guide.md](developer-guide.md) (内部の構成、処理フロー、守る条件)。VIA の実装は [routing/via.md](via.md) (契約、展開、復元・再検査、再探索の処理フロー、守る条件、エラーの文言)。型ごとの契約は [配線の入出力と公開契約](contract.md)、経路の検証規則は [経路の検証](constraints.md)、ELK との接続とエラーの文言は [ELK Libavoid との接続](libavoid.md)。[FIXED の配線前検査](../validation/fixed.md)、[座標と経路の値](../geometry.md)。呼び出し例と ID の移行例は [エンジン開発ガイド](../../../../engine/README.md) の「VIA の実装 (12)」。
- ADR-0002 決定3・5・6・10 (グラフ単位、失敗の 2 階層、接続点の向き、振り分け)、ADR-0003 決定3・7 (`NO_ROUTE` を返さない、固定経路を渡さない)、ADR-0006 決定2・3・6・8 (本体と余白、最低保証距離、探索用バッファ、余白の重なり)、ADR-0011 (ID)、ADR-0012・0013 (VIA の設計と実装)、ADR-0018 決定1 (辺ごとの障害物)、ADR-0020 決定1〜3 (`Node` の統一、FIXED は検査のみ、端点解決と禁止領域の判定の分離) と「影響と検証事項」(通過可能な図形は接続点の仮想要素で表す)、ADR-0021 決定1 (障害物集合ごとの要求)。
- [エンジン開発ガイド](../../../../engine/README.md) の「コマンド」(ビルド・試験)、「ELK Libavoid とネイティブ実行ファイル」(依存、ライセンス)。
