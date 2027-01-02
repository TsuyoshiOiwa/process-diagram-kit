# 配線の入出力と公開契約 (routing)
対象　`io.github.tsuyoshioiwa.pdk.routing` パッケージのうち `RouteConstraints` ([経路の検証](constraints.md) に別記) を除く公開型と、パッケージ私有の `Identifiers`・`Margins`。呼び出し方は利用者向けの [配線 (routing) の概要](overview.md)、処理の流れと各型の責務の位置付けは [配線 (routing) 開発者向け](developer-guide.md)、VIA の実装は [必須通過点 (VIA) の配線](via.md)。
[エンジン設計の索引](../README.md) へ戻る。

## 責務と境界

- 呼び出し側は application。配線方式の振り分けは application が行う (ADR-0002 決定10)。routing は AUTO と VIA (`RouteRequest.viaPoints` が空でない辺) を受け持つ (ADR-0012・0013。実装は [必須通過点 (VIA) の配線](via.md))。VIA を扱えない `EdgeRouter` 実装は、対象の辺に `UNSUPPORTED_CONSTRAINT` を返す。application が VIA を一律に未対応とする旧設計は ADR-0012 で改訂され、一度も本番実装されていない。
- routing は通過可否 (`Node.obstacle()`) と接続点の検査だけを担い、何を接続先にできるか (業務上の接続可否) と、どの図形を回避するか (辺と図形の z の比較) は呼び出し側が決めて渡す (ADR-0020 決定1・3)。
- 外部ライブラリ固有の型 (`ElkNode`、`ElkPort` など) は `routing.libavoid` に閉じ、このパッケージの外へ出さない。`RouteConstraints` は配線エンジンに依存しない。
- 座標系は図全体。レーン相対座標を使う場合は layout が geometry の変換で揃え、routing は親コンテナをたどって再加算しない。
- 依存方向は geometry のみ。[ELK Libavoid との接続](libavoid.md) がこのパッケージの `EdgeRouter` を実装する。

## 契約

### 配線の単位 (`EdgeRouter`)

`RoutingResult route(RoutingRequest request)`。グラフ (図) 単位で配線を依頼する。辺同士の重複・交差・間隔、同じ接続点から出る辺の整理は辺の間の関係だからである (ADR-0002 決定3)。

- 入力のノード座標・寸法を変更しない。
- `RoutingResult.Completed` を返すときは、入力 `edges` の各エッジについて同じ ID の結果をちょうど 1 件、入力と同じ順序で返す。入力にない ID、重複 ID を含めない。応答からではなく入力の辺一覧から結果を組み立てる。
- 配線処理自体が完了しなかった場合はグラフ全体の失敗 1 件で返し、個別の結果は返さない。
- `edges` が空なら外部プロセスを起動せず、結果なしの `Completed` を返す。
- 失敗を直線や空の経路で黙って置き換えない。未対応の指定や充足できない制約も黙って無視しない。
- `request` が null なら `NullPointerException`。null は返さない。

### 図形 (`Node`)

配線対象の図形はすべて `Node(NodeId id, Rect body, double margin, boolean obstacle)` の 1 つの型で渡す (ADR-0020 決定3)。タスク・イベント・ゲートウェイなどの本体、Pool・Lane などのコンテナ、辺の端点にならない注釈などの図形を、型や接続可否で区別しない。どの `Node` も接続点を持てる。

- `obstacle` は「この配線要求の中で、この図形の禁止領域 (本体 + 余白) の内部を経路が通ってはいけないか」を表す。図形の型に固定する属性ではなく、辺と図形の z から呼び出し側 (application) が要求ごとに決める判定結果である (ADR-0018 決定1、ADR-0020 決定3)。
  - `true` -- 禁止領域を作る。経路はその内部を通ってはいけない (境界に触れるだけはよい)。辺は自分の接続点から指定方向へ直進して抜けるまでの区間に限って、自分の接続ノードの余白を通過できる (ADR-0006 決定4)。
  - `false` -- 禁止領域を作らない。本体の内部の通過・再侵入が許され、余白は適用しない。接続点の検査 (本体の指定辺上にあること、経路が接続方向を守ること) は true と同じに行う (ADR-0020 決定1)。
  - `LibavoidEdgeRouter` は、false のノードの本体を探索用の矩形として配線エンジンに渡さない。辺の端点になる false のノードは使う接続点にだけ仮想要素を置き、端点にならない false のノードは何も渡さない (ADR-0020「影響と検証事項」。[ELK Libavoid との接続](libavoid.md#接続点の仮想要素-endpointdummy))。そのため Pool の外周への接続と Pool の内部を横切る別の辺を同じ要求で配線できる。仮想要素の近くでは別の辺が迂回することがある ([配線 (routing) の概要](overview.md#63-既知の制約))。
- 本体 `body()` と余白 `margin()` は別に持つ。余白は有限で 0 以上 (`Margins.requireValid`) で、`obstacle` が false でも検証する。余白は本体の四周への一様な幅で、経路が本体から最低限離れる距離 (最低保証距離、硬い制約)。呼び出し側は余白を矩形に加算しない。
- 禁止領域 `forbidden()` = `body().expand(margin())`。このメソッドが唯一の計算箇所で、呼ぶたびに新しい矩形を作る。`obstacle` が true のノードにだけ使い (`RouteConstraints.forbiddenAreas` が選ぶ)、要求ごとにノードについて 1 回だけ計算し、辺間で使い回す。
- ID は `NodeId`。`RoutingRequest` 内で一意 (図形どうしで 1 つの名前空間)。診断文言には `id().value()` を使う。
- `Node` の Javadoc が示す経路の規則 (自分の接続ノードの余白は接続点から指定方向へ直進して抜けるまでの区間だけ通過できる) の判定は `RouteConstraints` ([経路の検証](constraints.md))。

### 接続点 (`Endpoint`、`NodeId`)

`Endpoint(NodeId nodeId, Point position, Side side)`。routing へ渡す時点で位置と向きが確定している。diagram では任意指定、未指定なら layout が決める。routing は解決済みの値だけを受け持ち、角の接続点の曖昧さを持ち込まない (ADR-0002 決定6)。向きは「その接続点から出る方向」だけで、その後の経路は別の制約。

- `nodeId` は要求の `Node` の ID と一致させる。どのノードも接続点を持てるので、図形の種類や通過可否で接続を拒むことはない。要求のノードのどこにもない ID は `INVALID_ENDPOINT` になる (ADR-0020 決定1・3)。
- `TOLERANCE` = 1e-6 px。辺上の判定と、経路の始点・終点と接続点の一致の比較で使う。規則はこの型に 1 箇所で置き、AUTO の配線前検証 (`EndpointValidator`) と FIXED の検査 (`FixedEndChecker`) が同じ規則を使う (ADR-0009)。
- `isOnEdge(Rect body)` は接続点が本体 `body` の `side` 側の辺上にあるか。余白は含めない (余白を加えた矩形の辺と比べると、余白があるノードの正しい接続点まで弾かれる)。角の点は隣接するどちらの辺にも属するので、指定された `side` を優先する。通過可否にかかわらず行う。
- `matches(Point)` は X・Y ともに `TOLERANCE` 内で一致するか。座標を丸めたり置き換えたりはしない。
- `NodeId(String value)`、`EdgeId(String value)` は空白 (null または `String.isBlank()`) を認めない。null は `NullPointerException`、空・空白のみは `IllegalArgumentException` (`Identifiers.requireNonBlank`)。
  - 「空白」は `String.isBlank()`、すなわち `Character.isWhitespace` が真になる文字 (ASCII の空白・タブ・改行、全角空白 U+3000 など) だけで構成される文字列である。ノーブレークスペース (U+00A0) のみ、ゼロ幅スペース (U+200B) のみの文字列はこの判定に含まれないので受理される。前後に空白を含む ID (`" A "` など) も受理され、trim も Unicode 正規化もしないので `" A "` と `"A"` は別の ID であり、図形 ID の重複検査も別々に通る。等価性は `String.equals` だけである (ADR-0011 決定2)。

### 要求 (`RoutingRequest`、`RouteRequest`)

`RoutingRequest(List<Node> nodes, List<RouteRequest> edges, List<FixedRoute> fixedRoutes)`。

- 3 つのリストは不変コピー。null のリスト、null の要素を拒否する。
- `nodes` には、辺の端点になる図形 (通過可否を問わない) と、端点にならない true の図形の両方を入れる。1 つの要求の中で経路が通ってはいけない図形の集合は全辺で共通なので、辺によって回避すべき図形が異なるときは、呼び出し側が集合ごとに要求を分ける (ADR-0021 決定1)。各 `Node.obstacle()` がその要求での判定結果を表す。同じ出現が要求ごとに true / false のどちらになることはあるが、1 つの要求に同じ ID を 2 回入れることはできない。
- 構築時には呼び出し側の誤りだけを拒否する。メッセージで発生箇所を区別する。
  - 重複する図形 ID (`duplicate shape id: …`)。`obstacle` の真偽は区別しない (ID の名前空間は図形どうしで 1 つ)
  - `edges` 内の重複するエッジ ID (`duplicate edge id in edges: …`)
  - `edges` と `fixedRoutes` の両方にあるエッジ ID (`edge id used both in edges and fixedRoutes: …`)
  - `fixedRoutes` 内の重複するエッジ ID (`duplicate edge id in fixedRoutes: …`)
- 個々のエッジの接続点が正しいかはここでは判定せず、配線処理がそのエッジだけの失敗 (`INVALID_ENDPOINT`) として返す。
- 図形の ID と辺の ID は別々の名前空間。`Node` `A` と `EdgeId` `A` は共存する。予約語はなく、`__pdk_`、`__via__`、`#`、`~` を含む ID も受理する。文字列の比較は `String.equals` で、正規化・trimming をしない (ADR-0011 決定1〜4)。空白とみなされる文字の範囲 (NBSP U+00A0・ZWSP U+200B のみの ID と前後に空白を含む ID は受理される) は「接続点」の `NodeId`・`EdgeId` を参照。
- `nodesById()` は全 `Node` を ID で引く不変の `Map<NodeId, Node>`。端点の解決に使い、`obstacle` が false のノードも含む (ADR-0020 決定3)。順序は `nodes()` の並び。呼び出すたびに組み立てるので、辺ごとではなく要求ごとに 1 回呼ぶ。
- `RouteRequest(EdgeId edgeId, Endpoint source, Endpoint target, List<Point> viaPoints)` は自動配線で経路を求めるエッジ 1 本。3 引数のコンストラクターは `viaPoints = List.of()` を渡す。`viaPoints` は `List.copyOf` で不変、null のリストと要素は `NullPointerException`。空なら AUTO、空でなければ VIA で、routing は `viaPoints()` の空だけで区別する (ADR-0012 決定1)。入力リストを後から変更しても結果に影響しない。

### 固定経路 (`FixedRoute`)

`FixedRoute(EdgeId edgeId, Polyline route)`。利用者が全折れ点を指定した固定経路 (FIXED)。`RoutingRequest.fixedRoutes()` に登録する型。FIXED は検査のみとし、ほかの辺 (AUTO・VIA) の探索にも障害物にも入れない (ADR-0020 決定2)。

- 自動配線はこの経路を変更しない。固定経路は AUTO の `edges` には加えず、配線を通さない。
- この型は辺 ID と点列だけなので、接続先や接続方向の指定有無は分からない。経路が成立するかは両端の接続情報を添えた `validation.FixedEdge` で `validation.FixedRouteValidator` に検査する ([FIXED の配線前検査](../validation/fixed.md))。
- `LibavoidEdgeRouter` は `fixedRoutes` を配線に使わない (ADR-0003 決定7。[ELK Libavoid との接続](libavoid.md))。

### 結果 (`RoutingResult`、`RouteResult`)

sealed interface `RoutingResult` (`Completed`、`Failed`) と sealed interface `RouteResult` (`Routed`、`Failed`)。失敗の発生単位を 2 階層で分ける (ADR-0002 決定5)。

| 状態 | 結果 |
|---|---|
| 全辺成功 | `Completed` + `Routed` のみ |
| 一部失敗 | `Completed` + `Routed` / `Failed` の混在 |
| 全辺が経路探索に失敗 | `Completed` + `Failed` のみ |
| 配線処理自体が完了しない | `Failed` (エッジの数に関係なく 1 件) |

- `Completed(List<RouteResult> results)` は不変。null のリスト・要素、結果内の重複エッジ ID を拒否する。与えた順序を保つ。`find(EdgeId)` は最初に一致する結果を `Optional` で返す。
- `Completed` は配線処理が完了したことを表し、個々のエッジの成功までは保証しない。応答にエッジが欠落していても成功扱いにしない (欠落は経路探索失敗と確認できない限りグラフ全体の失敗)。`FixedRoute` はこの契約の対象外。
- `RouteResult.Routed(EdgeId edgeId, Polyline route, List<RouteWarning> warnings)`。始点は接続元、終点は接続先の接続点に一致する。VIA では必須点が頂点として残る。2 引数のコンストラクターは `warnings = List.of()` を渡す。`warnings` は不変コピーで、VIA の点接触 (`POINT_CONTACT`)、自己交差 (`SELF_CROSSING`)、再訪 (`REVISIT`) が入る (ADR-0012 決定14)。AUTO では空。警告は成功を妨げない。
- `RouteWarning(EdgeId edgeId, RouteWarningKind kind, String reason)`、`RouteWarningKind { POINT_CONTACT, SELF_CROSSING, REVISIT }`。理由は元の辺 ID と関わる必須点番号・区間番号・位置を含み、内部 ID と別名は含まない。
- `RouteResult.Failed(EdgeId edgeId, RouteFailureKind kind, String reason)`、`RoutingResult.Failed(RoutingFailureKind kind, String reason)`。種別と空白でない理由が必須。失敗を直線や空の経路で表さない。受け取り側はパターンマッチで成功と失敗を区別する。
- `RoutingResult.Failed` は個別結果を持たない。application が routing の呼び出し前に検出した診断 (routing が扱えない指定など。ADR-0012 決定3) は、グラフ全体の `Failed` が返った場合でも捨てない (ADR-0002 決定5)。

### パッケージ私有の検証 (`Identifiers`、`Margins`)

`Identifiers.requireNonBlank(String, String)` は null を `NullPointerException`、空白を `IllegalArgumentException` として拒否し、値を返す。`Margins.requireValid(double)` は余白が有限で 0 以上であることを確かめ、値を返す。`EdgeId`、`NodeId`、`Node` が使う。

## 守る条件

処理を変更しても守る条件と、守らないと起きること。

| 条件 | 守らないと起きること |
|---|---|
| 結果は入力の辺一覧から組み立てる。応答の並びは使わない。入力にない ID、重複 ID を含めない | 応答の並びは保証されず、呼び出し側が辺と結果を取り違える。1 辺 1 結果・入力順の契約が壊れる (ADR-0002 決定5) |
| 入力のリスト、点列、図形は変更しない。返却経路の点列も正規化せず、点を削除・並べ替えしない | 呼び出し側が渡した図形と結果の経路が食い違い、再現性が失われる。意味のある点 (必須通過点など) が消える (ADR-0006 決定4) |
| 本体と余白、元の図形と検証用の禁止領域 (`ForbiddenArea`) を混ぜない。検証は要求された余白そのもので行う | 余白は最低保証距離 (硬い制約)。検証用に別の矩形を作ると要求より近い経路を通す (ADR-0006 決定2・3) |
| 禁止領域は `Node.forbidden()` の 1 箇所だけで計算し、`obstacle` が true のノードにだけ使う (`RouteConstraints.forbiddenAreas` が選ぶ)。呼び出し側は余白を矩形に加算しない | 余白が二重に広がる。接続点を余白込み矩形の辺と比べると、余白があるノードの正しい接続点まで弾かれる (ADR-0006 決定2) |
| 接続点の辺上の判定と一致の比較の規則は `Endpoint` の 1 箇所 (許容 `TOLERANCE`) | AUTO と FIXED で同じ接続点が別の判定になり、AUTO で配線できた接続点が FIXED で ERROR になる (ADR-0009) |

## エラーの種別と文言

失敗はグラフ全体 (`RoutingFailureKind`) とエッジ単位 (`RouteFailureKind`) の 2 階層。種別は機械可読にし、未対応の指定や充足できない制約を黙って無視しない。

| 種別 | 単位 | 意味 | `LibavoidEdgeRouter` が返すか |
|---|---|---|---|
| `EXECUTABLE_MISSING` | グラフ | ネイティブ実行ファイルが見つからない、または展開できない | 返す (分類規則のみで固定) |
| `START_FAILED` | グラフ | プロセスを起動できなかった。実行権限や依存ライブラリの欠落など | 返す (分類規則のみで固定) |
| `TIMEOUT` | グラフ | 期限内に応答がなかった | 返す |
| `ABNORMAL_EXIT` | グラフ | プロセスが異常終了した | 返す (分類規則のみで固定) |
| `PROTOCOL_ERROR` | グラフ | 応答を解読できない。書式の不正、終了マーカーの欠落、応答の欠落・重複、非有限座標、非直交、ノードの移動 | 返す |
| `NO_ROUTE` | 辺 | 経路探索の結果、このエッジの経路が見つからなかった。応答欠落とは意味が異なる | 返さない。libavoid は経路を見つけられないとき障害物を横切る直線を返すため、`UNSATISFIABLE_CONSTRAINT` として検出される (ADR-0003 決定3) |
| `INVALID_ENDPOINT` | 辺 | 接続点が不正。ノードの ID が要求の図形のどこにもない、接続点がノードの本体の指定の向きの辺上にない。通過可否は判定に影響しない。AUTO と VIA で同じ | 返す (起動前) |
| `UNSATISFIABLE_CONSTRAINT` | 辺 | 制約を充足する経路がない。返った経路が禁止領域を横切る、接続方向に合わない。VIA では指定できない位置の必須点、6 桁で表せない座標 (起動前)、連結後の再検証違反、必須点を通れない、正の長さの自己重複が解消できない (配線後) も ([VIA](via.md#エラーの種別と文言)) | 返す |
| `UNSUPPORTED_CONSTRAINT` | 辺 | 未対応の指定。VIA を扱えない `EdgeRouter` 実装が、経由点の指定された辺に返す (ADR-0012 決定3)。VIA の起動前検査の拒否は routing の内側で `INVALID_ENDPOINT` / `UNSATISFIABLE_CONSTRAINT` として返り、この種別には含めない。FIXED の指定経路は routing の対象外で、validation の検査結果は application が FIXED_VALIDATION の診断として変換する (この種別には集約しない。ADR-0023 決定1) | 通常返さない (`LibavoidEdgeRouter` は方式の対象外の仮想要素・ピンが生成された場合だけ) |

文言 (`reason`) の例と発生条件は [配線 (routing) の概要](overview.md#5-エラー仕様) と [ELK Libavoid との接続](libavoid.md#エラーの種別と文言)。

## 備考

- 図形と辺の同名 (`Node` `A` と `EdgeId` `A` の共存)、予約語なし (`__pdk_`、`__via__`、`#`、`~` を含む ID の受理)、NBSP (U+00A0) のみ・ZWSP (U+200B) のみ・前後に空白を含む ID の受理は本番コードで確認できるが、恒久の試験はない。確認に使った一時試験は出力を記録して削除した ([エンジン開発ガイド](../../../../engine/README.md) の「ID の採番・名前空間・互換性 (10)」)。
- 図形と辺が同名 (`Node` `A` と `EdgeId` `A` の共存)、予約語なし (`__pdk_`、`__via__`、`#`、`~` を含む ID の受理)、生成物が利用者の ID と衝突したときの別名 (`~1`、`~2`)、別名が入力順に依存しないことは `RouteRequestTest`、`ViaPlanTest` (I01〜I06 の計画だけの部分)、`LibavoidEdgeRouterViaTest` (`未定義参照の辺だけ起動前に拒否し…`、`区間の応答欠落は…`、`区間の別名が連番を飛ばしても…`) で固定している。NBSP (U+00A0) のみ・ZWSP (U+200B) のみ・前後に空白を含む ID の受理は本番コードで確認できるが恒久の試験はない ([エンジン開発ガイド](../../../../engine/README.md) の「ID の採番・名前空間・互換性 (10)」)。
- 図形を 1 つの型 (`Node`) に統一する前は、接続できる `Node` と接続できない禁止領域の 2 型で図形 ID の名前空間を共有していた (ADR-0006 決定1)。統一後は `Node.id` (`NodeId`) だけで一意性を判定し、`Endpoint.nodeId` は文字列比較ではなく `NodeId` の等価で解決する。

## 関連資料

- [配線 (routing) の概要](overview.md) (利用者向け。呼び出し方、エラーの一覧)、[配線 (routing) 開発者向け](developer-guide.md) (内部の構成、処理フロー、守る条件)、[経路の検証](constraints.md) (`RouteConstraints`)、[ELK Libavoid との接続](libavoid.md) (`EdgeRouter` の実装)、[FIXED の配線前検査](../validation/fixed.md) (`Endpoint` の共有)、[座標と経路の値](../geometry.md)。
- [必須通過点 (VIA) の配線](via.md) (VIA の入力条件、復元、再検査、再探索、診断の文言)。
- ADR-0002 決定1・2・3・5・6・9・10 (配線方式、結果の契約、接続点の向き)、ADR-0003 決定3・7 (`NO_ROUTE` を返さない、固定経路を渡さない)、ADR-0006 決定2・3 (本体と余白、最低保証距離。決定1 の型分離は ADR-0020 決定3 が改訂)、ADR-0009 (`Endpoint.isOnEdge` / `matches` の共有)、ADR-0011 決定1〜4・8 (ID の名前空間、比較、予約語なし、ELK の identifier)、ADR-0012・0013 (VIA の設計と実装。`RouteRequest` の `viaPoints`、`Routed` の警告、失敗の種別)、ADR-0018 決定1 (辺ごとの障害物)、ADR-0020 決定1〜3 (`Node` への統一、FIXED は検査のみ、端点解決は全 Node・禁止領域は true の Node) と「影響と検証事項」(通過可能な図形は接続点の仮想要素で表す)、ADR-0021 決定1 (障害物集合ごとの要求)。
- [エンジン開発ガイド](../../../../engine/README.md) の「実装済みの動作」「決定済みで未実装の仕様 (ADR-0002)」「ID の採番・名前空間・互換性 (10)」「VIA の実装 (12)」。
