# 配線 (routing) の概要
対象　`io.github.tsuyoshioiwa.pdk.routing` を application などから呼び出す人向けの仕様。呼び出しに使う型、入力・出力の契約、エラー、実行特性を示す。パッケージ内部の構成、処理フロー、変更時に守る条件は開発者向けの [routing/developer-guide.md](developer-guide.md)。
[エンジン設計の索引](../README.md) へ戻る。

## 1. 責務と境界

### 1.1 提供する機能

- グラフ (図) 単位で自動配線を行う。確定済みのノードを動かさず、辺の経路 (始点・折れ点・終点の水平・垂直の点列) を決める (ADR-0002 決定3)。
- 返却経路が制約 (接続点に一致、指定方向に出る、禁止領域を通らない) を満たすかは routing 自身が検証する。満たさなければ黙って受け入れず、失敗として返す。水平・垂直でない経路など配線エンジンとの約束が守られなかった応答は、辺単位ではなくグラフ全体の失敗にする (5. エラー仕様)。
- 配線方式 (AUTO / VIA / FIXED) の振り分けは呼び出し側が行う (3.1)。
- routing は「接続点を持てるか」だけを知る。何を接続先にできるか (業務上の接続可否) は呼び出し側が決めて渡す。
- 外部ライブラリ (ELK) 固有の型は公開しない。利用者は `geometry`、`routing` の型だけを使う。

### 1.2 パッケージの位置付け

```mermaid
flowchart TD
    L["layout<br/>配置・接続点の確定"]
    A["application<br/>配線方式の振り分け"]
    R["routing<br/>自動配線"]
    V["validation<br/>固定経路の検査"]
    M["application<br/>結果の統合"]
    S["scene<br/>描画情報の構築"]

    L --> A
    A -->|AUTO| R
    A -. "VIA (設計上は routing。未実装)" .-> R
    A -->|FIXED| V
    R -->|RoutingResult| M
    V -->|検査結果| M
    M --> S

    style R fill:#1168bd,color:#fff
```

呼び出し側 (application) が実装することは、図の指定から各辺の配線方式を読み、AUTO (実装後は VIA も) を routing へ、FIXED を validation へ渡し、それぞれの結果を辺の ID で突き合わせて図にまとめること。

### 1.3 担当しないこと

| やらないこと | 担当 |
|---|---|
| 配線方式 (AUTO / VIA / FIXED) の振り分け | application |
| FIXED の固定経路の検査、禁止領域への侵入の警告 | validation (`FixedRouteValidator`) |
| 業務上の接続可否 (何を接続先にできるか)、境界への接触を許容するかの業務上の判断 | application、validation |
| 未指定の接続方向を決める、文字計測、配置 | layout |
| 利用者が指定した座標の変更や、制約を緩和する経路の補正・削除・再配線 | routing では行わない。ただし配線エンジンの出力に含まれる許容誤差 (1e-6) 内の端点のずれは、接続点に合わせて補正する |
| 描画、診断の表示 | scene、render、cli |

### 1.4 対応状況

設計で決まっていることと、今の実装で動くことを区別する。

| 方式 | 現行実装 | 設計上の担当 | 設計 |
|---|---|---|---|
| AUTO | 対応済み | routing | — |
| VIA | 未実装。`RouteRequest` は経由点を保持できず、`LibavoidEdgeRouter` は AUTO のみ対応。本番実装に未反映 | routing | ADR-0012・0013。契約は 3.1 |
| FIXED | 検査のみ対応 (`validation.FixedRouteValidator`) | validation | [FIXED の配線前検査](../validation/fixed.md) |
| 固定経路の「極力回避」 | 未実装。`fixedRoutes` を渡しても配線結果は変わらない | 未決定 | ADR-0003 決定7 |

## 2. 利用方法

### 2.1 最小の呼び出し例

A [0, 80, 100, 60] の右側の接続点 (100, 110) から B [400, 80, 100, 60] の左側の接続点 (400, 110) への辺を、外部ラベル「公開可否判断」(本体 [190, 94, 120, 32]、余白 4) を避けて配線する。

```java
import java.util.List;

import io.github.tsuyoshioiwa.pdk.geometry.*;   // Point, Rect, Side
import io.github.tsuyoshioiwa.pdk.routing.*;    // EdgeId, Endpoint, Node, NodeId, Obstacle, RouteRequest, RouteResult, RoutingRequest, RoutingResult
import io.github.tsuyoshioiwa.pdk.routing.libavoid.LibavoidEdgeRouter;

// 図形。本体と余白は別に渡す。余白を矩形に加算しない
Node a = new Node(new NodeId("A"), new Rect(0, 80, 100, 60), 0);
Node b = new Node(new NodeId("B"), new Rect(400, 80, 100, 60), 0);
Obstacle label = new Obstacle("GTW-001002.label", new Rect(190, 94, 120, 32), 4);

// 接続点。side はノードの外向き。経路は接続元から EAST に出て、接続先には EAST 向きに進入する
Endpoint source = new Endpoint(new NodeId("A"), new Point(100, 110), Side.EAST);
Endpoint target = new Endpoint(new NodeId("B"), new Point(400, 110), Side.WEST);

RoutingRequest request = new RoutingRequest(
        List.of(a, b, label),
        // AUTO の辺。VIA の辺は現行実装では入れない (3.1)
        List.of(new RouteRequest(new EdgeId("F1"), source, target)),
        List.of());  // 固定経路がないときは空リスト

RoutingResult result;
try (LibavoidEdgeRouter router = new LibavoidEdgeRouter()) {
    result = router.route(request);
}

switch (result) {
    case RoutingResult.Completed completed -> {
        for (RouteResult r : completed.results()) {
            switch (r) {
                case RouteResult.Routed routed ->
                        System.out.println(routed.edgeId().value() + " " + routed.route().points());
                case RouteResult.Failed failed ->
                        System.out.println(failed.edgeId().value() + " " + failed.kind() + " " + failed.reason());
            }
        }
    }
    case RoutingResult.Failed failed -> System.out.println(failed.kind() + " " + failed.reason());
}
```

- プロセス期限を変えるには `withProcessTimeout(Duration)` を使う。**期限だけを変えた別のインスタンスを返し、元のインスタンスは変わらない。** `var router = new LibavoidEdgeRouter().withProcessTimeout(Duration.ofSeconds(30));` とする。`router.withProcessTimeout(...)` と書くだけでは `router` の期限は変わらない。
- `close()` は通常不要だが、`AutoCloseable` なので try-with-resources に書ける。

### 2.2 公開API一覧

パッケージは `io.github.tsuyoshioiwa.pdk.geometry`、`io.github.tsuyoshioiwa.pdk.routing`、`io.github.tsuyoshioiwa.pdk.routing.libavoid`。

| 目的 | 型・メソッド | 内容 |
|---|---|---|
| 配線を実行する | `EdgeRouter.route(RoutingRequest)` | グラフ単位で配線し、`RoutingResult` を返す。null は返さない |
| 実装を使う | `new LibavoidEdgeRouter()`、`withProcessTimeout(Duration)`、`close()` | ELK Libavoid を使う実装。既定のプロセス期限は `DEFAULT_PROCESS_TIMEOUT` (10 秒)。`withProcessTimeout` は期限だけを変えた**別のインスタンス**を返す (インスタンスは不変) |
| 要求を組む | `new RoutingRequest(shapes, edges, fixedRoutes)` | 3 つのリストは不変コピーされる |
| 辺を指定する | `new RouteRequest(EdgeId, Endpoint source, Endpoint target)` | 現行実装。設計では第 4 引数 `List<Point> viaPoints` が加わる (3.1) |
| 接続点を指定する | `new Endpoint(NodeId, Point position, Side side)` | `position` は接続先ノードの**本体**の辺上。`side` はノードの外向き |
| 接続できる図形 | `new Node(NodeId, Rect body, double margin)` | タスク・イベント・ゲートウェイなどの本体。`margin` は余白 (px、0 以上) |
| 接続できない図形 | `new Obstacle(String id, Rect body, double margin)` | 外部ラベル、見出しなどの禁止領域 |
| 固定経路を登録する | `new FixedRoute(EdgeId, Polyline)` | 固定経路の登録。現行実装では配線結果に影響しない (3.2) |
| ID | `new NodeId(String)`、`new EdgeId(String)` | 空白は不可 |
| 座標 | `new Point(x, y)`、`new Rect(x, y, 幅, 高さ)`、`Polyline.of(Point...)` | 原点は左上、右が正の X、下が正の Y、単位は図内の px。有限値のみ |
| 結果 (グラフ) | `RoutingResult.Completed`、`RoutingResult.Failed` | `Completed.results()`、`Completed.find(EdgeId)`、`Failed.kind()`、`Failed.reason()` |
| 結果 (辺) | `RouteResult.Routed`、`RouteResult.Failed` | `Routed.route()` は `Polyline`。`Failed.kind()`、`Failed.reason()` |
| エラーの種別 | `RoutingFailureKind`、`RouteFailureKind` | 5. エラー仕様 |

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
    class RoutingShape { <<interface>> }
    class Node
    class Obstacle
    class Endpoint
    class FixedRoute
    class RoutingResult { <<interface>> }
    class GraphCompleted["RoutingResult.Completed"]
    class GraphFailed["RoutingResult.Failed"]
    class RouteResult { <<interface>> }
    class EdgeRouted["RouteResult.Routed"]
    class EdgeFailed["RouteResult.Failed"]

    EdgeRouter <|.. LibavoidEdgeRouter
    EdgeRouter ..> RoutingRequest : 入力
    EdgeRouter ..> RoutingResult : 出力
    RoutingRequest "1" *-- "0..*" RoutingShape : shapes
    RoutingRequest "1" *-- "0..*" RouteRequest : edges
    RoutingRequest "1" *-- "0..*" FixedRoute : fixedRoutes
    RoutingShape <|.. Node
    RoutingShape <|.. Obstacle
    RouteRequest "1" *-- "2" Endpoint : source, target
    Endpoint ..> NodeId : nodeId (参照)
    RoutingResult <|.. GraphCompleted
    RoutingResult <|.. GraphFailed
    GraphCompleted "1" *-- "0..*" RouteResult : results (入力順)
    RouteResult <|.. EdgeRouted
    RouteResult <|.. EdgeFailed
```

## 3. 入力仕様

### 3.1 配線方式の扱い

どの辺がどの方式かは図の指定 (diagram) が持ち、振り分けは呼び出し側が行う。routing には方式を切り替える引数もメソッドもなく、`edges` の各辺の形で区別する (ADR-0002 決定10、ADR-0012 決定1)。

| 方式 | 呼び出し側がすること (現行実装) | routing へ渡すもの | routing から返るもの |
|---|---|---|---|
| AUTO | `RouteRequest` を `edges` に入れる | `edges` | `Routed` または `Failed` |
| VIA | 現行の `RouteRequest` には経由点がないので渡せない。VIA を扱えない `EdgeRouter` 実装は、経由点の指定があればその辺に `UNSUPPORTED_CONSTRAINT` を返す (ADR-0012 決定3。本番実装に未反映) | — | — |
| FIXED | `validation.FixedEdge` として [FIXED の配線前検査](../validation/fixed.md) に渡す。固定経路があれば `FixedRoute` を `fixedRoutes` に登録する | `fixedRoutes` | 何も返らない |

**VIA (設計決定済み・未実装)。** VIA を routing が配線することが決定している (ADR-0012・0013)。本番実装には未反映で、現行の `RouteRequest` は経由点を保持できない。実装後は VIA の辺も `edges` に入れる。application が VIA を一律に未対応とする旧設計 (ADR-0002 決定10) は ADR-0012 で改訂され、一度も本番実装されていない。

- `RouteRequest` に順序付きの `viaPoints` を追加する。
- `viaPoints` が空の場合は AUTO、指定された場合は VIA として扱う。
- 指定された経由点を指定順に通過することを必須とする。
- 制約を満たせない場合は辺単位の失敗とし、AUTO への切替は行わない。
- AUTO と VIA を同一の `RoutingRequest` に含められる。
- 詳細仕様は ADR-0012・0013 および開発者向け設計書 ([routing/developer-guide.md](developer-guide.md#via-の設計-実装時)) を参照する。

### 3.2 要求の組み立て方

`RoutingRequest(List<? extends RoutingShape> shapes, List<RouteRequest> edges, List<FixedRoute> fixedRoutes)`。3 つの引数はすべて必須。固定経路がない場合は `List.of()` を指定する。

**`shapes` 図形。** `Node` と `Obstacle` を 1 つのリストで渡す。本体 `body` と余白 `margin` は別に持ち、余白を矩形に加算しない (禁止領域は `RoutingShape.forbidden()` = 本体 + 余白)。Pool・Lane の内部は配線に使うため、コンテナ全体は登録しない (見出しなどを `Obstacle` にする)。

**`edges` 配線する辺。** `RouteRequest(EdgeId, Endpoint source, Endpoint target)` のリスト。結果はこの順序で 1 辺 1 結果返る。接続点は次を満たすこと。
- `Endpoint.nodeId` が `shapes` 内の `Node` の ID と一致する。`Obstacle` の ID を指すと `INVALID_ENDPOINT` になる。
- `Endpoint.position` がその `Node` の**本体**の `side` 側の辺上にある (許容 1e-6)。余白の外周ではない。角の点は隣接するどちらの辺でもよい。
- `Endpoint.side` は接続元・接続先ともに**ノードの外向き**を指定する。経路は接続元では指定方向に出発し、接続先では指定方向の**逆向き**に進入する。方向の判定には最初および最後の長さが 0 でない区間を使う。

| 接続点 | 指定する `side` | 経路の進行方向 |
|---|---|---|
| 接続元 (A の右端) | `EAST` | `EAST` に出る |
| 接続先 (B の左端) | `WEST` | `EAST` 向きに進入する (指定方向の逆) |

**`fixedRoutes` 固定経路の登録。** `FixedRoute(EdgeId, Polyline)` のリスト。現行の `LibavoidEdgeRouter` は固定経路の回避に対応しておらず、指定しても配線結果には影響しない。エッジ ID の重複検査 (`edges` との両方への登録、`fixedRoutes` 内の重複) は行われる。固定経路そのものの検査は validation が行う。

### 3.3 ID のルール

ID は `NodeId.value()`、`EdgeId.value()`、`Obstacle.id` の文字列。採番 (連番の割り当て) は routing は行わない (ADR-0011)。

| 規則 | 内容 |
|---|---|
| 禁止文字・予約語 | ない。任意の文字列を使える (`__pdk_`、`#`、`~` を含む ID も可) (ADR-0011 決定4) |
| 拒否される値 | null、空文字・空白のみ |
| 比較 | `String.equals`。大文字小文字を区別し、Unicode 正規化・trim をしない (ADR-0011 決定2)。`A` と `a` は別の ID |
| 一意性 | 図形の ID (`Node` の `NodeId.value()` と `Obstacle` の `id`) は種類をまたいで一意。辺の ID (`EdgeId`) は `edges` 内と `fixedRoutes` 内でそれぞれ一意で、両方に入れない |
| 名前空間 | 図形と辺は別々。`Node` `A` と `EdgeId` `A` は共存する (ADR-0011 決定1) |
| 参照 | `Endpoint.nodeId` は `Node` の ID との完全一致で解決する。複数の辺が同じノードを参照するのは正常。`Obstacle` の ID と同じ文字列でも解決しない |

NBSP などの空白文字の扱い、重複時のメッセージ、ELK との関係は [配線の入出力と公開契約](contract.md#要求-routingrequestrouterequest)。

### 3.4 入力時の例外

`RoutingRequest` の構築時と `route` の呼び出し時に、呼び出し側の誤りだけを例外で返す。`IllegalArgumentException` または `NullPointerException`。null のリスト、null の要素、空白の ID、重複する図形 ID、`edges` 内の重複するエッジ ID、`edges` と `fixedRoutes` の両方にあるエッジ ID、`fixedRoutes` 内の重複、null の `request`。個々の接続点の正誤はここでは判定せず、配線時にその辺だけの `INVALID_ENDPOINT` になる。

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
- `Failed` のとき、routing 内部で判定した辺単位の結果は返らない。呼び出し側は図全体を配線できなかったものとして扱う。ただし、**application が routing の呼び出し前に検出した診断情報は、グラフ全体の失敗時にも保持する** (ADR-0002 決定5)。例: F1 (routing が扱えない指定で、application が未対応と判定)、F2 (AUTO、routing が接続点不正と判定)、F3 (AUTO、タイムアウト) のとき、最終的に残るのは F1 の `UNSUPPORTED_CONSTRAINT` とグラフ全体の `TIMEOUT`。F2 の `INVALID_ENDPOINT` は routing からは返らない。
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
| どの図形の禁止領域 (本体 + 余白) の内部も通らない | あり。ただし自分の接続ノードの余白は、接続点から指定方向へ抜けるまでの区間に限って通る。境界に触れるだけは通過に含めない |
| 入力順で 1 辺 1 結果を返す | あり (`Completed` の場合) |
| 同一環境・同一入力における経路の再現性 | 検証済みの範囲 (1 辺、同一ポート 2 辺、グリッド 5×5、10×10) では一致。再現性を高めるため要求ごとに新規プロセスを使用する。任意の入力に対する一致は未保証 (ADR-0005) |
| 固定経路を回避する | なし (1.4) |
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
| `INVALID_ENDPOINT` | 接続点の指定が不正。図形にないノードを指す、接続点を持てない要素 (`Obstacle`) を指す、本体の指定辺上にない。配線前に判定 |
| `UNSATISFIABLE_CONSTRAINT` | 制約を満たす経路が得られなかった。返却経路と接続点の不一致、禁止領域の内部を通る、接続方向の不一致、長さ 0 でない区間がない。経路が塞がれている、帯の中で折れ返すなど。VIA では経由点を通れない場合も (3.1) |
| `UNSUPPORTED_CONSTRAINT` | 未対応の指定。VIA を扱えない `EdgeRouter` 実装が、経由点の指定された辺に返す (ADR-0012 決定3)。現行の `LibavoidEdgeRouter` は経由点の指定を受け付ける手段がないので返さない |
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
- VIA の設計では、1 要求あたりの外部プロセスの起動回数を最大 16 回とする。各起動にプロセス期限が適用される。既定設定では、各起動が期限付近まで処理を続けた場合、約 168 秒を要する可能性がある (ADR-0012 決定13)。ロック待ちやその他の処理時間も加わるため、`route()` 全体の応答時間に上限は設けていない。時間による打ち切りは設けない (再現性のため)。

### 6.3 既知の制約

- 探索ではグラフ全体に一律のバッファ (接続可ノードの最大余白 + 0.5) を図形の回避幅として使う (探索用の調整値であり、返却経路の最低離隔距離を保証する値ではない)。余白の小さいノードも最大の余白 + 0.5 だけ離す扱いになる。バッファ B に対して隙間が B 以上 2B 未満の 2 図形は直接接続も通過もできないことがある (余白 0 なら隙間 0.5〜1 px 未満、余白 4 なら 4.5〜9 px 未満)。整数の位置に小数の寸法のノードを置くと隙間が小数になり、この帯に入ることがある (ADR-0006「この決定が受け入れる制約」)。
- 配線エンジンは座標を有効 6 桁で出力する。平行移動 (+1000) 後に 6 桁で表せない座標はずれる。ずれが許容 (1e-6) を超えると、AUTO の端点では `UNSATISFIABLE_CONSTRAINT` (始点・終点の不一致) になる (例: 250.125 は 0.005 ずれる)。刻みの目安は元の座標 0〜9,000 で 0.01、9,000〜99,000 で 0.1、99,000〜999,000 で 1、999,000 以上は 10 (例: 999001 は 999000 に戻る)。目安にかかわらず、最終的な判定は往復変換後の誤差が許容を超えるかどうか。座標は丸めない。AUTO の端点には起動前の判定はない (VIA の経由点に対する起動前判定は ADR-0012 決定11)。
- 同じ接続点から出る複数の辺は始点側の区間を共有する。同じポートに戻る自己ループに長さ 0 や帯の中で折れ返す経路が返ると `UNSATISFIABLE_CONSTRAINT` になる。

## 7. 関連資料

- 開発者向けの [routing/developer-guide.md](developer-guide.md) (内部の構成、処理フロー、守る条件、VIA の実装時の設計)。型ごとの契約は [配線の入出力と公開契約](contract.md)、経路の検証規則は [経路の検証](constraints.md)、ELK との接続とエラーの文言は [ELK Libavoid との接続](libavoid.md)。[FIXED の配線前検査](../validation/fixed.md)、[座標と経路の値](../geometry.md)。
- ADR-0002 決定3・5・6・10 (グラフ単位、失敗の 2 階層、接続点の向き、振り分け)、ADR-0003 決定3・7 (`NO_ROUTE` を返さない、固定経路を渡さない)、ADR-0006 決定1〜3・6・8 (図形の型分離、本体と余白、最低保証距離、探索用バッファ、余白の重なり)、ADR-0011 (ID)、ADR-0012・0013 (VIA の設計)。
- [エンジン開発ガイド](../../../../engine/README.md) の「コマンド」(ビルド・試験)、「ELK Libavoid とネイティブ実行ファイル」(依存、ライセンス)。
