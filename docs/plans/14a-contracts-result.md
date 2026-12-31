# 14a　既存実装と採択済み仕様の差分の確定 (結果書)

- 日付　2026-12-31
- 状態　完了 (文書のみ。本番 Java・試験は変更していない)
- 対象　`engine/src/main` と `engine/src/test` のうち、`RoutingShape`、`Obstacle`、`shapes()`、`Node` の生成、`forbiddenAreas`、`FixedRouteValidator.Request`、`ElkGraphMapper` を参照する箇所、および設計書・開発ガイドの旧契約の記述
- 計画　[14a-contracts.md](14a-contracts.md)。全体は [14-15-implementation-plan.md](14-15-implementation-plan.md)。「どう動くべきか」の正本は採択済みの ADR-0018〜0023 (`docs/adr/`、作業ツリーに未追跡)。本書は ADR を書き換えず、差と未決点を記録するだけである。

## 1. 基準

管理側が実行した clean verify と試験レポートを照合した。本タスクでは mvn を再実行していない。

| 項目 | 値 | 根拠 |
|---|---|---|
| 作業開始 SHA | `a9f393a084e6b0d69a35bb00b85a1ab347ed4b8a` (develop) | `git rev-parse HEAD`。13f の layout レビュー対応 (R1〜R3) はこの HEAD に反映済み (`engine/README.md` の「Layout の設計と実装 (13、13e)」の 13f の節) |
| JDK | OpenJDK 21.0.2 (GraalVM CE 21.0.2+13.1) | 基準ログの先頭 (`java -version`) |
| Maven | 3.9.9 | 同上 |
| OS | linux (WSL2) | `engine/README.md` の「確認済み環境」と同じ |
| `mvn -f engine/pom.xml clean verify` | BUILD SUCCESS。40 クラス、598 件、失敗 0、エラー 0、スキップ 0 (約 37 秒) | 基準ログ (`/tmp/opencode/baseline-14a-verify.log`) の `Tests run: 598, Failures: 0, Errors: 0, Skipped: 0` と、`engine/target/surefire-reports/TEST-*.xml` 40 件の `tests` 属性の合計が一致 |
| IntegrationTest のレポート | `LibavoidEdgeRouterIntegrationTest` 21 件、`LibavoidEdgeRouterViaIntegrationTest` 13 件。失敗 0、スキップ 0 | 同上のレポート。結合試験は実行環境あり (ネイティブ実行ファイルは ELK の JAR に同梱) |
| `@Tag("integration")` のクラス | 上記 2 クラスのほかに VIA の試作 3 クラス (`ViaFeasibilitySpikeTest` 15 件、`ViaVerificationSpikeTest` 8 件、`ViaMixedSpikeTest` 19 件) | `engine/README.md` の「コマンド」。名前に `IntegrationTest` を含むレポートは 2 件だが、実プロセスを起動する試験クラスは計 5 つある |
| docs/adr 0018〜0023 | 作業ツリーに未追跡 (`??`) で存在。HEAD に同番号はない | `git status --short`。比較すべき差分なし。本タスクでは作成も編集もしていない |

単体と結合の内訳は、`IntegrationTest` の 2 クラスが 34 件、VIA の試作 3 クラスが 42 件 (実プロセスを使う)、残り 522 件がプロセスを起動しない試験である。

## 2. 差分表

「現行の振る舞い」は HEAD の本番コードと試験から読んだもの (コード確認)。「採択済み仕様」は ADR の決定番号で示す。移行先の仕分けは次の規則による。

| 移行先 | 仕分け根拠 |
|---|---|
| 15b | 公開 API の型変更と、それに直結する箇所。`RoutingShape`・`Obstacle` の廃止、`Node` の第 4 成分 `obstacle`、`RoutingRequest` の `nodes`、`FixedRouteValidator.Request`、`RouteConstraints.ForbiddenArea`、これらを参照する Javadoc・検証処理・試験 |
| 15c | 探索用の ELK 変換だけ。`obstacle` が false の `Node` の本体を探索用の矩形に登録せず、接続点を仮想要素で表す部分と、その実プロセス試験 |
| 変更不要 | 型も振る舞いも変えない。ADR の変更は application の責務であって、当該の型には影響しない |
| 15a (参考) | layout の責務。`Node` 統一の前提になるので参考として挙げる |

### 2.1 本番 (engine/src/main)

| # | ファイル (パッケージ・型) | 対象 | 現行の振る舞い | 採択済み仕様 (ADR・決定) との差 | 移行先 |
|---|---|---|---|---|---|
| M1 | `routing.RoutingShape` | sealed interface `permits Node, Obstacle`。`body()`、`margin()`、`forbidden()`、`diagnosticId()` | 図形を「接続点を持てるか」で 2 型に分ける。`forbidden()` は全図形の禁止領域を作る | ADR-0020 決定3: `RoutingShape` と `Obstacle` を廃止し、`PassableNode` を新設しない。禁止領域の生成・VIA 必須点の検査・経路の侵入検査には `obstacle` が true の `Node` だけを使う | 15b |
| M2 | `routing.Node` | `record Node(NodeId id, Rect body, double margin)` | 接続点を持てる矩形だけ。Javadoc に「Pool・Lane の内部は配線に使うため、コンテナ全体は登録しない」 | ADR-0020 決定3: `Node(NodeId id, Rect body, double margin, boolean obstacle)`。決定1: コンテナ (Pool・Lane を含む) も `Node` にする。`obstacle` は配線要求ごとの判定結果で、型に固定しない | 15b |
| M3 | `routing.Obstacle` | `record Obstacle(String id, Rect body, double margin)`。`id` は `String` (`Node` は `NodeId`) | 接続点を持てない禁止領域。Javadoc は「外部ラベル、Pool・Lane の見出しなどを指定する」 | ADR-0020 決定3: 廃止。ADR-0019 決定1 (2): ラベル (見出しを含む) は障害物から除外する。ラベルをこの型で渡す例は採択済み仕様と矛盾 | 15b |
| M4 | `routing.RoutingRequest` | `record RoutingRequest(List<? extends RoutingShape> shapes, List<RouteRequest> edges, List<FixedRoute> fixedRoutes)`。`nodesById()` は `instanceof Node` だけを抽出 | 図全体で `shapes` を 1 つ共有。`fixedRoutes` の Javadoc は「設計上は他の辺の回避対象 (ADR-0002 決定10)」 | ADR-0020 決定3: `RoutingRequest(List<Node> nodes, …)`。ADR-0021 決定1: 障害物集合ごとに要求を作り、1 グループ 1 グラフで `EdgeRouter.route` を呼ぶ。`nodesById()` は全 `Node` を返す (端点解決は全 `Node` を参照)。ADR-0020 決定2・ADR-0022 決定2: FIXED は探索対象にも障害物にもしない (Javadoc の「回避対象」は改訂済み) | 15b |
| M5 | `routing.RouteConstraints` | `ForbiddenArea(RoutingShape shape, Rect forbidden)`、`forbiddenAreas(List<? extends RoutingShape>)`、`check`、`ownForbidden`、`ownAreaAllows`、`exitSegments` | `forbiddenAreas` は渡された全図形の禁止領域を作る。`ownForbidden`/`ownAreaAllows` は `area.shape() instanceof Node` で接続ノードを判定し、出口規則の許容を与える | ADR-0020 決定3: 禁止領域は true の `Node` だけ。決定1 の表: true は本体内部の通過・再侵入を禁止し余白を適用、false は許可し余白を適用しない。`ForbiddenArea.shape` は `Node` 型になる | 15b |
| M6 | `routing.Endpoint` | Javadoc のみ。型と `isOnEdge` / `matches` は不変 | 「`nodeId` が指す先は `Node` に限る (ADR-0006 決定1)。`Obstacle` の ID は解決せず `INVALID_ENDPOINT`」 | ADR-0020 決定1: すべての図形・コンテナに接続できる。`shape.z > flow.z` を理由に接続を拒否しない。本体外周と方向の検査は通過可否にかかわらず行う (15b 手順3) | 15b (Javadoc) |
| M7 | `routing.NodeId` | Javadoc のみ | 「接続できない禁止領域 (`Obstacle`) の ID と文字列が一致しても解決しない」 | 同上 | 15b (Javadoc) |
| M8 | `routing.RouteFailureKind` | `INVALID_ENDPOINT` の Javadoc のみ。列挙値は不変 | 「接続元・接続先が接続点を持てない要素 (`Obstacle`) を指している」を発生条件に挙げる | ADR-0020 決定3: この発生条件は消滅。列挙値 `INVALID_ENDPOINT` 自体は残る (未定義 ID・辺上でない接続点) | 15b (Javadoc) |
| M9 | `routing.FixedRoute` | Javadoc のみ。型は不変 | 「他の辺の回避対象だが (ADR-0002 決定4)、現行の `LibavoidEdgeRouter` は配線に使わず、回避しない」 | ADR-0020 決定2: FIXED は検査のみとし、AUTO・VIA に固定経路の回避を強制しない。「設計上は回避対象」が改訂された | 15b (Javadoc) |
| M10 | `routing.EdgeRouter` | Javadoc のみ | 「設計上は他の辺の回避対象 (ADR-0002 決定10) だが、現行の `LibavoidEdgeRouter` は配線に使わない」 | 同上 | 15b (Javadoc) |
| M11 | `routing.Margins`、`routing.Identifiers` | 余白と ID 文字列の検証 (パッケージ私有) | `Obstacle` の `id` と `margin` の検証に使われる | `Obstacle` 廃止後は `Node`・`NodeId`・`EdgeId` だけが使う。処理は変わらない | 変更不要 |
| M12 | `routing.libavoid.EndpointValidator` | `validate(endpoint, nodesById, shapes)`、`validateEdge`、`unresolvedReason` | `nodesById` になければ `shapes` を走査し、`instanceof Obstacle` なら「接続点を持てない要素」、そうでなければ「接続可能な図形にない」と理由を分ける | ADR-0020 決定3: 端点解決は全 `Node` を参照するため、「接続できない要素」の分岐は消滅。未定義 ID と辺上でない接続点だけが `INVALID_ENDPOINT` | 15b |
| M13 | `routing.libavoid.ElkGraphMapper` | `shapeBufferDistance(shapes)`、`elkRect`、`toElk`、`createNode` | バッファ B は `instanceof Node` の「余白 + G」の最大値。`Node` は本体、`Obstacle` は「余白 + G − B」が正のとき事前拡張して `ElkNode` にする。全図形を 1 つの `ElkNode` にし、`Node` だけ `nodesById` に入れる | ADR-0020 決定3・15b 手順3: false の `margin` を禁止領域や探索バッファの算出に加えない。true は従来どおり本体を渡す。型は `Node` 1 つになり、分岐は `obstacle` の真偽で行う | 15b |
| M14 | `routing.libavoid.ElkGraphMapper` | `toElk` の false の `Node` の探索用表現、`GeometrySnapshot`、`portFor` | (現行には false に相当する表現がない。全 `Node` の本体を `ElkNode` にする) | ADR-0020 影響と検証事項: 通過可能な図形をそのまま矩形ノードにすると本体が探索を妨げるおそれ。接続点に仮想ノードを置く方法を検証候補とする。15c 手順1〜3: false の本体は探索用の矩形に登録せず、使う接続点にだけ VIA の線状仮想要素を応用する | 15c |
| M15 | `routing.libavoid.LibavoidEdgeRouter` | `launch(List<? extends RoutingShape> shapes, ViaPlan.Graph graph)` の引数の型 | `request.shapes()` を `ViaRouting` と `launch` に渡す | 型が `List<Node>` になる (M4)。プロトコル層の処理順は変わらない | 15b |
| M16 | `routing.libavoid.ViaPreflight` | `inputContradiction(edge, nodesById, shapes)` の (d) | 必須点が「辺の両端以外の図形の禁止領域」の内部にあるかを、全 `shapes` の `forbidden()` で判定する | ADR-0020 決定3: VIA 必須点の検査には true の `Node` だけを使う。false の図形 (例: Pool) の内部の必須点は拒否しない (共通例 P1 の flow-004) | 15b |
| M17 | `routing.libavoid.ViaRouting` | `this.areas = RouteConstraints.forbiddenAreas(request.shapes())`、`preflight` の `validateEdge` / `ViaPreflight.check`、`runTrial` の `launch(request.shapes(), graph)` | 検証用の禁止領域と起動前検査に、要求の全 `shapes` を使う | 禁止領域は true だけ (M5、M16)。引数の型は `List<Node>` | 15b |
| M18 | `routing.libavoid.ViaPlan` | `build`: `issuer.reserveShape(shape.diagnosticId())` | 図形の ID を予約集合に入れる (`Obstacle` の `String` と `Node` の `NodeId` を `diagnosticId()` で揃えている) | `Node.id().value()` に揃える。予約の規則 (ADR-0011 決定5・6) は変わらない | 15b |
| M19 | `routing.libavoid.RouteValidator` | `validate(edge, route, areas)`、`validateSegment` | `List<RouteConstraints.ForbiddenArea>` を受け、`RouteConstraints.check` に委譲 | `ForbiddenArea.shape` の型が `Node` になるだけで、判定は変わらない | 15b |
| M20 | `routing.libavoid.ViaDummy`、`ThroughDirection`、`CandidateCursor`、`CoordinatePrecision`、`ViaOrderChecker`、`SelfOverlapAnalyzer`、`IdIssuer`、`GraphFailure`、`LaunchResult`、`ElkLayoutInvoker`、`LibavoidFailureClassifier` | VIA の仮想要素、方向、座標精度、ID の発行、失敗の構造化、ELK の起動 | `Obstacle` に依存しない (`ViaDummy` は `NodeId`、`Rect`、`Endpoint` だけ)。`ViaDummy` の Javadoc が `RoutingRequest.shapes` に触れる | 処理は変わらない。15c は `ViaDummy` の線状仮想要素を「応用」するだけで、`ViaDummy` 自体を変えない (15c 手順2) | 変更不要 |
| M21 | `validation.FixedRouteValidator` | `Request(String diagramId, List<? extends RoutingShape> shapes, List<FixedEdge> edges)`、`validate` の要求単位の準備、判定表の `FIXED_END_NOT_CONNECTABLE` | 図ごとに禁止領域表を 1 つ作り、全 `shapes` の `forbidden()` と `instanceof Node` の `nodesById` を全辺で使い回す。「接続先が接続点を持てない要素 (ラベル・見出し) を指す」を ERROR にする | ADR-0020 決定3: `FIXED` の侵入検査にも当該辺と同じ選別規則 (`shape.z > flow.z`) を使う。`FIXED_END_NOT_CONNECTABLE` の発生条件は消滅。15g 手順2: 異なる障害物集合を単一の禁止領域表で検査しない (z の異なる FIXED は集合ごとに要求を分ける) | 15b (型とコードの削除) ・ 15g (集合ごとの呼び出し) |
| M22 | `validation.FixedEndChecker` | `resolveAndLocate(…, List<? extends RoutingShape> shapes, Map<NodeId, Node> nodesById, …)` | `nodesById` になければ `shapes` の `instanceof Obstacle` で `FIXED_END_NOT_CONNECTABLE`、そうでなければ `FIXED_END_UNRESOLVED` | 「接続できない要素」の分岐は消滅。未解決は `FIXED_END_UNRESOLVED` だけ | 15b |
| M23 | `validation.FixedIntrusionChecker` | `crossedIds`、`ownAreaAllows`、`exitScan` | `area.shape() instanceof Node node` で自分の接続ノードか判定し、出口規則の許容を与える | `ForbiddenArea.shape` は `Node` 型になる。false は `areas` に入らないため、判定は変わらない | 15b |
| M24 | `validation.DiagnosticCode` | `FIXED_END_NOT_CONNECTABLE(Severity.ERROR)` | 7 コードのうち 1 つ。発生条件は M21・M22 | 発生条件が消滅。定数を削除するか「発生しない」と Javadoc に書いて残すかは 15b が判断する (コード名を変えない方針は ADR-0010)。`DiagnosticTest` が 7 コードの重大度を固定しているため、どちらでも試験は追随する | 15b |
| M25 | `validation.FixedEdge` | Javadoc と `toFixedRoute()` の位置付け | 「自動配線の回避対象として `RoutingRequest.fixedRoutes()` に渡す型」 | ADR-0020 決定2・ADR-0022 決定2: FIXED は探索にも障害物にも使わない。`toFixedRoute()` は「検査済み FIXED を Scene に渡すための型」として位置付ける | 15b (Javadoc) |
| M26 | `geometry.Rect` | Javadoc のみ | 「配線の禁止領域に余白を加えるのは `RoutingShape.forbidden()` だけとする (ADR-0006 決定2)」 | 計算箇所は `Node.forbidden()` (true だけ) になる。ADR-0006 決定2 の「1 箇所で計算する」は維持 | 15b (Javadoc) |
| M27 | `layout.LayoutEngine` (`Placer.resolvePoints`、`placeEdges`) | 辺の両端の参照解決 | `placedShapes.containsKey(sourceId / targetId)` だけを見る。コンテナを接続先にすると `UNKNOWN_SHAPE` | ADR-0020 決定1: layout は通常図形とコンテナの両方から接続元・接続先を解決する | 15a (参考) |
| M28 | `layout.LayoutEngine` (`Placer` の `input.shapes()`) | `LayoutInput.shapes()` | `ShapeSpec` のリスト | `RoutingRequest.shapes()` と同名の別物。影響なし | 変更不要 |

件数 (本番)。15b が 23 件 (うち型・コードの変更 16 件、Javadoc のみ 7 件)、15c が 1 件、変更不要が 3 件、参考 (15a) が 1 件。

特に注意すべき参照。

- 公開 API の型変更に伴う呼び出し側。`RoutingRequest` の第 1 成分と `FixedRouteValidator.Request` の第 2 成分は `List<? extends RoutingShape>` から `List<Node>` になる。現行に利用コード (application) はないため移行対象は試験だけだが、15f・15g がこの型で要求を組む。
- `nodesById()` の意味の変更。現行は「接続点を持てる図形だけ」を返すが、15b 以降は全 `Node` を返す。`EndpointValidator` と `FixedEndChecker` は `nodesById` に「あるか」だけで接続可否を判定できるようになり、`shapes` を走査する理由分岐 (M12、M22) は削除する。
- `RouteConstraints.forbiddenAreas` の呼び出し側。現行は全図形を渡す。15b 以降は true だけを渡すか、内部で true だけを採るかを 15b が決める。どちらでも「false の `margin` が禁止領域に入らない」ことが 15b の受入試験 (「同じ矩形を true/false で切り替え…」) で確認される。
- バッファの算出 (M13)。現行は「接続可ノードの最大余白」で、`Obstacle` の余白はバッファに入れない。15b 以降は「true の `Node` の最大余白」になり、false に大きな余白を与えてもバッファは変わらない (15b 受入試験)。15c で false の本体を探索用矩形に登録しなくなると、事前拡張の規則 (`preExpansion`) は true にだけ適用される。

### 2.2 試験 (engine/src/test)

| # | ファイル (パッケージ・型) | 対象 | 現行 | 採択済み仕様との差 | 移行先 |
|---|---|---|---|---|---|
| T1 | `routing.RoutingFixtures` | `LABEL`、`WALL` (`Obstacle`)、`PORT_ON_LABEL`、`EDGE_F3_TO_LABEL`、`labelCase()`、`samePortCase()`、`unsatisfiableCase()`、`fixedRoutesOnlyCase()` | PoC のテストデータ。外部ラベル「公開可否判断」を `Obstacle` にする | `Obstacle` の廃止。ラベルを障害物にする例は ADR-0019 決定1 (2) と矛盾 (3.2 参照) | 15b |
| T2 | `routing.RoutingShapeTest` (6 件) | `Obstacle` を使う 5 件 (`余白0の禁止領域は…`、`正の小数の余白も…`、`余白4の禁止領域はXが186から314_Yが90から130`、`不正な余白を拒否する`、`診断IDはノードならノードID_禁止領域ならそのID`) | `Node` と `Obstacle` の `forbidden()` が等しいことを確認 | true の `Node` に置換。`余白4の…` はラベル例 (ID `GTW-001002.label`) | 15b |
| T3 | `routing.RoutingRequestTest` (16 件) | `対照ケースとラベルありのケースを作れる`、`ノードと禁止領域は同じ図形の一覧に混在できて別の型として区別できる`、`重複する障害物IDを拒否する`、`ノードと禁止領域で同じIDを拒否する`、`接続先の写像はノードだけを図形の入力順に持つ` | 「種類をまたぐ重複」の拒否と、`nodesById()` が `Node` だけを返すことを固定 | 重複は `Node` どうしの重複になる (図形の名前空間は一意のまま。ADR-0011 決定1)。`nodesById()` は全 `Node` を返す | 15b |
| T4 | `routing.RouteConstraintsTest` (38 件) | `forbiddenAreas(List<RoutingShape>)` の呼び出し (10 箇所) | 全図形の禁止領域で `check` を試す | true だけを渡す。false を混ぜたときに検査から外れることを 15b の受入試験で追加 | 15b |
| T5 | `routing.RouteRequestTest` (9 件) | `RoutingFixtures.labelCase().shapes()` を `RoutingRequest` に渡す (2 箇所) | 図形リストの再利用 | 型が `List<Node>` になる | 15b |
| T6 | `routing.libavoid.EndpointValidatorTest` (6 件) | `validate(endpoint, nodesById, shapes)` の引数 | `Obstacle` なし。余白と辺上の判定だけ | 引数の型のみ。規則は不変 (M6) | 15b |
| T7 | `routing.libavoid.ElkGraphMapperTest` (18 件) | `障害物は識別子つきのノードになり平行移動される`、`探索用バッファは接続可ノードの最大余白に0_5を加えた値になる`、`禁止領域は余白とGがバッファを超える分だけ事前拡張する`、`余白20のラベルを追加してもバッファは4_5のままでラベルだけ事前拡張する`、`ラベルはバッファが確保する分を差し引いた残りを事前拡張する`、`接続できない禁止領域を指す接続点は変換時に拒否する` | `Node` / `Obstacle` の別でバッファと事前拡張を固定。「接続できない禁止領域を指す接続点」の拒否を固定 | バッファと事前拡張の試験は true/false で書き直す (15b)。「接続できない…」の拒否は消滅 (15b)。false の本体を登録しないことと仮想要素の試験は 15c | 15b・15c |
| T8 | `routing.libavoid.LibavoidEdgeRouterTest` (55 件) | ラベルを接続先にした場合の 4 件 (`ラベルを接続先にするとINVALID_ENDPOINTで理由に要素IDを出す`、`ラベルを指す接続点が辺上になくても接続点を持てないことが理由に出る`、`ラベルへの辺が混在していても正常な辺だけを配線する`、`図形にないノードと接続点を持てない要素を両端に指定したら理由を区別して返す`)、`探索用バッファには接続可ノードの最大余白に0_5を加えた値を明示する` (`FAR_MARGIN_20`)、ラベルを迂回する経路の 3 件 | 「接続点を持てない要素」を理由にした `INVALID_ENDPOINT` を固定 | 15b 手順4: 消滅する接続不可型の試験 (上の 4 件のうち「接続点を持てない」に依存する部分) は削除または未定義 ID への移行。残る未解決端点の試験 (`障害物にないノードの接続点もINVALID_ENDPOINT`) と区別し、理由を残す。バッファの試験は false で余白 20 を与えても 4.5 のままであることに読み替える | 15b |
| T9 | `routing.libavoid.LibavoidEdgeRouterIntegrationTest` (21 件) | `FarShape(String name, RoutingShape shape, double expectedBuffer)`、「離れた図形の余白の影響 (B-06)」の「Obstacle 余白 20」、`ラベルありケース_余白込み矩形の内部を通らない`、検証での `forbiddenAreas(request.shapes())` | 実プロセスで `Node` / `Obstacle` のバッファと経路を固定 | 型の移行は 15b。false の端点 (Pool 外周への接続、Pool 内部の横断) を実プロセスで確認するのは 15c | 15b・15c |
| T10 | `routing.libavoid.LibavoidEdgeRouterViaTest` (54 件) | `RoutingShape` / `Obstacle` の参照 (模擬応答) | VIA の起動前検査・復元・再探索を固定 | 型の移行。`必須点が第三者の禁止領域の内部` を理由にする試験は true の図形で残す | 15b |
| T11 | `routing.libavoid.LibavoidEdgeRouterViaIntegrationTest` (13 件) | `RoutingShape` の参照 | 実プロセスの VIA | 型の移行のみ | 15b |
| T12 | `routing.libavoid.ViaPreflightTest` (17 件) | `new Obstacle` 1 件、`RoutingShape` の参照 | 必須点の入力不成立 (a)〜(d) を固定 | (d) の「第三者の禁止領域」は true だけ。false の図形の内部の必須点が拒否されない試験を 15b で追加 | 15b |
| T13 | `routing.libavoid.ViaPlanTest` (13 件) | `RoutingShape` の参照 | 内部 ID の対応表を固定 | 型の移行のみ | 15b |
| T14 | VIA 試作 (`ViaCandidateA`、`ViaFeasibilitySpikeTest`、`ViaVerificationSpikeTest`、`ViaMixedSpikeTest`) | `List<? extends RoutingShape>` (4 ファイルで計 74 箇所)、`instanceof Obstacle` / `instanceof Node` | 09〜09c の試作を `src/test` に隔離したもの (`ViaCandidateA` は本番の `ViaOrderChecker` と `SelfOverlapAnalyzer` を参照) | 15b 完了条件「本番・試験がコンパイルでき、廃止型への参照が残らない」により移行必須。試作の意味 (09 の記録) は変えない | 15b (コンパイルのための最小限の移行) |
| T15 | `validation.FixedRouteValidatorTest` (42 件) | `new Obstacle` 9 件 (`F06`〜`F08` のラベル `L1`、`F12` の接続不可 ID `GTW-001002.label`、`D`、`L1` の警告の試験、`Request_は空白の図ID_null_重複する図形ID_重複するエッジIDを拒否する` の `Node A` + `Obstacle A`) | `FIXED_END_NOT_CONNECTABLE` を F12 で固定。ラベル `L1` への侵入警告を固定 | `FIXED_END_NOT_CONNECTABLE` の期待は消滅 (M24)。`Obstacle` は true の `Node` に。異なる z の FIXED 2 本が同じ図形を横切る例は 15g の受入試験で追加 | 15b (・15g で追加) |
| T16 | `validation.FixedRouteResultTest` (7 件) | `new FixedRouteValidator.Request(DIAGRAM, shapes, edges)`、`RoutingShape` の参照 | 結果の集計を固定 | 型の移行のみ | 15b |
| T17 | `validation.FixedRouteCollinearityEvaluationTest` (8 件) | 同上 | 同一直線判定の評価 | 型の移行のみ | 15b |
| T18 | `validation.DiagnosticTest` (5 件) | 7 コードの重大度の固定 | `FIXED_END_NOT_CONNECTABLE` を含む | M24 の判断に追随 | 15b |
| T19 | `routing.EndpointTest`、`routing.RoutingResultTest`、`routing.libavoid.LibavoidFailureClassifierTest`、`IdIssuerTest`、`ThroughDirectionTest`、`ViaOrderCheckerTest`、`SelfOverlapAnalyzerTest`、`CoordinatePrecisionTest`、`validation` の `DiagnosticTest` 以外 | — | `Obstacle` / `RoutingShape` を参照しない | 影響なし | 変更不要 |
| T20 | layout の試験 (`LayoutEngineTest`、`LayoutConnectionTest`、`LayoutDiagnosticsTest`、`LayoutInputTest`、`LabelLayoutTest`、`LabelReproducibilityProbe` など) | `shapes()` | `LayoutInput.shapes()` (`ShapeSpec`) | `RoutingRequest.shapes()` と同名の別物 | 変更不要 |

件数 (試験)。15b が 17 件、15b・15c の両方にまたがるものを 15c にも数えると 15c が 2 件 (T7、T9)、変更不要が 2 件 (T19、T20 はまとめて数えた)。

## 3. 受入試験の確認 (旧 `z >= 0`、ラベルを `Obstacle` にする例、FIXED を他辺が回避する記述)

検索は ripgrep で `engine/src`、`docs/design/engine/`、`engine/README.md`、`.opencode/` (開発スキルと担当定義)、`docs/plans/`、`docs/adr/` を対象に行った。「現行の説明」は読者が現行契約として読む文書とコード、「過去の実測記録」は完了時点の記録として保存する結果書・レビュー記録である。本タスクでは、リンクを追加した `docs/design/engine/overview.md`「その他のパッケージ」の `application` の行だけを採択済みの規則に更新し (3.1)、他の旧契約の文言は書き換えていない (`.opencode/` と `engine/README.md`、索引の「全体」の行、`layout/overview.md` は 15j 手順4 の対象。開発スキルと担当定義は developer 担当の管理下)。

### 3.1 旧 `z >= 0`

ADR-0016 決定10「図形は `z >= 0` を障害物の選別条件とする」が旧規則の正本で、ADR-0018 が決定1「辺ごとに `shape.z > flow.z` の図形を障害物にする」で改訂している (ADR-0018 の「関連」に明記)。ADR-0015 の末尾は当時から「`z >= 0` は確定した規則ではない」と留保していた。

| 区分 | 場所 | 内容 |
|---|---|---|
| 現行の説明 | `docs/design/engine/README.md`「機能別の参照先 › 全体」の行 | 「障害物の選別 (`z >= 0`)」を ADR-0016 の内容として挙げる。索引の冒頭の改訂案内 (ADR-0016 を改訂する後続番号) に ADR-0018〜0023 がまだない |
| 14a で更新済み | `docs/design/engine/overview.md`「その他のパッケージ」の `application` の行 | ADR-0018 決定1 の規則に変更 (「辺ごとの障害物の判定 (`shape.z > flow.z`、ADR-0018)」)。変更前は「図形の `z >= 0` による障害物の選別」だった。設計書へのリンクを追加した行なので、リンク先と矛盾しないように同じ変更で更新した |
| 現行の説明 | `docs/design/engine/layout/overview.md`「1.2 パッケージの位置付け」、「1.3 担当しないこと」の表、「7. 関連資料」 | 「結果の図形のうち `z >= 0` のものを routing の `Node` / `Obstacle` に」、「障害物の選別 (図形の `z >= 0`)」、ADR-0016 決定8・9・10 の引用 |
| 現行の説明 | `engine/README.md`「2. パッケージの責務 › 結果を描画し、問題を説明する」の段落、「Layout の設計と実装 (13、13e)」の冒頭、「未着手」 | 「application は図形の `z >= 0` を障害物の選別に使う (ADR-0016 決定10)」、「配線API (`RoutingResult route(RoutingRequest)` と図全体で共有する `shapes`) は変えない」 |
| 現行の説明 | `.opencode/skills/pdk-engine-dev/SKILL.md`「変更箇所ごとの実装規約 › 描画」 | 「図形の `z >= 0` を application が障害物の選別に使う (ADR-0016 決定10)」 |
| 現行の説明 | `.opencode/agents/developer.md`「採択済みの方針」 | 「図形は `z >= 0` を障害物とする (ADR-0016)」 |
| 本番コード・試験 | `engine/src` | 該当なし。`z` という属性はコードに存在しない (application が未実装のため、選別そのものがない)。`NodeId("Z")` と `ContainerSpec("z")` は ID 文字列で無関係 |
| 過去の実測記録 | `docs/plans/13-layout-design.md`、`13-layout-design-review.md`、`13e-layout-implementation.md`「6. 残ること」 | ADR-0015・0016 の設計時点の記録。当時の未解決事項として `z >= 0` と ADR-0014 を挙げている |
| 今回の指示書 | `docs/plans/14a-contracts.md`「受入試験」、`15j-integration.md`「受入試験」 | 旧語を検索対象として挙げているだけ |

### 3.2 ラベルを `Obstacle` にする例

ADR-0019 決定1 (2)「application は図形・コンテナの見出しを含むすべてのラベルを障害物から除外する」により、ラベルを障害物にする例は現行説明として矛盾する。現行の試験データは `pdk-engine-dev` スキルの初回 PoC のテーブル (Gateway の外部ラベル「公開可否判断」) に由来し、技術検証としては有効だが、意味づけ (「ラベルは回避する」) が採択済み仕様と違う。

| 区分 | 場所 | 内容 |
|---|---|---|
| 現行の説明 | `docs/design/engine/routing/overview.md`「2.1 最小の呼び出し例」、「3.2 要求の組み立て方」 | `Obstacle label = new Obstacle("GTW-001002.label", …)`。「見出しなどを `Obstacle` にする」 |
| 現行の説明 | `docs/design/engine/routing/contract.md`「契約 › 図形 (`RoutingShape`、`Node`、`Obstacle`)」 | 「`Obstacle` は外部ラベル、Pool・Lane の見出しなど」 |
| 現行の説明 | `docs/design/engine/layout/overview.md`「1.2 パッケージの位置付け」、「6.3 既知の制約」、「7. 関連資料」、`docs/design/engine/layout/labels.md`「関連資料」 | 「ラベルの `PlacedLabel.ink()` を障害物にするかどうか…application が決める (ADR-0014 の検討事項)」。ADR-0019 で「除外する」に決まったため、未決事項ではなくなった |
| 現行の説明 | `docs/design/engine/README.md`「機能別の参照先」の geometry、routing (利用者向け)、routing (公開契約) の行 | `RoutingShape.forbidden`、`Node`、`Obstacle` を主要な型として挙げる |
| 現行の説明 | `engine/README.md`「2. パッケージの責務 › 座標と経路を求める」の段落、「5. 初回PoCの完了条件」、「6. 現在の実装状況」のクラス一覧の `routing` の行、「未検証」 | 「実描画領域を `Obstacle` にするか…application の設計で決める (未着手)」、「ラベルは本体と余白を別に `Obstacle` として渡す (ADR-0006)」、「`PlacedLabel.ink()` を `Obstacle` にした実図の配線」 |
| 現行の説明 | 本番コードの Javadoc: `RoutingShape`、`Obstacle`、`Endpoint`、`NodeId`、`RouteFailureKind.INVALID_ENDPOINT`、`FixedRouteValidator` (判定表)、`FixedEndChecker` | 「外部ラベル、Pool・Lane の見出しなど」、「ラベルや見出しの ID を `Endpoint.nodeId` に指定しても…`INVALID_ENDPOINT`」 |
| 現行の説明 | 試験: `RoutingFixtures` (`LABEL`、`PORT_ON_LABEL`、`EDGE_F3_TO_LABEL`、`labelCase()`、`samePortCase()`)、`RoutingShapeTest` (`余白4の禁止領域はXが186から314_Yが90から130`、`診断IDはノードならノードID_禁止領域ならそのID`)、`RoutingRequestTest` (`対照ケースとラベルありのケースを作れる`)、`LibavoidEdgeRouterTest` (`ラベルを迂回する経路は受け入れる`、`ラベルの余白の帯だけを通る経路も侵入として検出する`、接続先にした場合の 4 件、`探索用バッファには接続可ノードの最大余白に0_5を加えた値を明示する`)、`LibavoidEdgeRouterIntegrationTest` (`ラベルありケース_余白込み矩形の内部を通らない`、B-06 の「Obstacle 余白 20」)、`ElkGraphMapperTest` (`余白20のラベルを追加してもバッファは4_5のままでラベルだけ事前拡張する`、`ラベルはバッファが確保する分を差し引いた残りを事前拡張する`)、`FixedRouteValidatorTest` (`F06_ラベルの本体を横切ると…`、`F07_…`、`F08_…`)、`ViaVerificationSpikeTest` (labeled の条件) | ラベル (外部ラベル・見出し) を非接続の禁止領域として渡す例 |
| 過去の実測記録 | `docs/plans/06-obstacle-review.md`、`07-obstacle-implementation.md`、`09c-via-endpoint-validation.md`、`09c-via-review.md`、`10-id-policy.md`、`10-id-policy-review.md`、`11b-current-design-docs.md`、`11b-current-design-docs-review.md`、`11c-design-consistency-review.md`、`11e-entry-reference-audit-review.md`、`13e-2-label-layout.md`、`poc-phase1-libavoid-routing.md` | PoC (05 より前) 〜13e-2 の時点の記録。`Obstacle` という型名とラベルの例は当時の正しい記述 |
| 過去の実測記録 | `engine/README.md` の「試験結果 (2026-12-29)」「ADR-0006 の実装と実測」「VIA の実装 (12)」など | README 内の実測の節。現行説明 (「2. パッケージの責務」「5. 初回PoCの完了条件」) とは節が違う |
| 開発スキル | `.opencode/skills/pdk-engine-dev/SKILL.md`「初回PoC ノードを固定して外部ラベルを避ける」 | PoC のテーブルと手順 1「ラベルを独立した非接続の障害物にしたケース」がラベルを障害物にする例そのもの。ADR-0019 決定1 (2) と矛盾する。developer 担当の管理下 |

移行の論点。15b で `Obstacle` が廃止されるとき、これらの試験は幾何学的には `new Node(id, body, margin, true)` (どの辺の端点でもない true の図形) として同じ意味で残せる。ただし ID や試験名の「ラベル」が ADR-0019 と矛盾するため、(a) 非ラベルの障害物 (注釈など) に改名する、(b) PoC 由来の幾何試験として「ラベル」の語を残し Javadoc で ADR-0019 との関係を明記する、のどちらかを 15b が選ぶ。本書は選ばない。

### 3.3 FIXED を他辺が回避する記述

現行実装は「`fixedRoutes` を配線に使わず、回避しない」で、ADR-0020 決定2「FIXED は検査のみとし、AUTO・VIA に固定経路の回避を強制しない」と一致する。コードと試験に衝突はない。残るのは「設計上は回避対象」「極力回避は未決定」という説明で、ADR-0020 決定2・ADR-0022 決定2「FIXED は指定経路を維持し、AUTO・VIA の探索対象にも障害物にも含めない」で確定したため、文言が古い。

| 区分 | 場所 | 内容 |
|---|---|---|
| 現行の説明 | `engine/README.md`「3. 処理順と依存方向」の mermaid 図 (`F -->|回避対象| G`) と直後の段落、「2. パッケージの責務 › 座標と経路を求める」の表の FIXED 行とその後の段落、「決定済みで未実装の仕様 (ADR-0002)」、「未検証」 | 「図の「回避対象」の辺 (固定経路の検査 → 自動配線) は設計 (ADR-0002 決定10)」、「固定経路の「極力回避」は server プロトコルで表現できなかった」 |
| 現行の説明 | `docs/design/engine/routing/overview.md`「1.4 対応状況」、「3.1 配線方式の扱い」 | 「固定経路の「極力回避」\| 未実装 \| 未決定」、「固定経路を回避する \| なし」 |
| 現行の説明 | `docs/design/engine/routing/contract.md`「固定経路 (`FixedRoute`)」、「7. 関連資料」 | 「設計上は自動配線の回避対象だが、`LibavoidEdgeRouter` は配線に使わない」 |
| 現行の説明 | `docs/design/engine/routing/developer-guide.md`「備考」、`docs/design/engine/routing/libavoid.md`「備考」 | 「固定経路の「極力回避」は未決定」 |
| 現行の説明 | `docs/design/engine/validation/fixed.md`「契約 › 入力」 | 「`toFixedRoute()` で自動配線の回避対象 (`routing.FixedRoute`) を作る」 |
| 現行の説明 | `docs/design/engine/README.md`「機能別の参照先 › layout (利用者向け)」の未決定の行 | 「固定経路の極力回避」を未決定・未確認事項として挙げる |
| 現行の説明 | 本番コードの Javadoc: `RoutingRequest` (冒頭の「固定経路との干渉」と `fixedRoutes` の説明)、`FixedRoute`、`EdgeRouter`、`FixedEdge.toFixedRoute()` | 「設計上は他の辺の回避対象 (ADR-0002 決定10)」 |
| 現行の試験 | `RoutingFixtures.fixedRoutesOnlyCase()`、`LibavoidEdgeRouterTest` (`固定経路だけのグラフでもプロセスを起動しない`)、`LibavoidEdgeRouterIntegrationTest` (`固定経路のみ / 空のグラフ`) | 「使わない」ことを固定している。回避を主張する試験はない (ADR-0020 決定2 と一致) |
| 過去の実測記録 | `engine/README.md`「固定経路 (`FixedRoute`、2026-12-27 実測)」 | 細い矩形を障害物にすると交差まで禁じられる実測。ADR-0003 決定7 の根拠 |
| 過去の実測記録 | `docs/plans/06-obstacle-review.md`、`09-via-review.md`、`09a-via-review.md`、`09b-via-review.md`、`11-via-design.md`、`11b-current-design-docs-review.md`、`11c-design-consistency-review.md`、`11e-entry-reference-audit-review.md`、`13-layout-design-review.md` | 各時点の記録 |
| ADR (編集しない) | ADR-0002 決定4・10、ADR-0003 決定7、ADR-0016 決定9 (「FIXED 自体は探索対象にせず、他の辺の回避対象として渡す固定経路と区別する」) | ADR-0020 決定2・ADR-0022 決定2 が改訂済み。索引の改訂案内に追記が必要 (15j) |

## 4. 共通例 P1 の手計算

図形は Pool P (z = −100)、注釈 N (−15)、Task T と U (ともに 0)。規則は ADR-0018 決定1「`shape.z > flow.z` の図形を障害物にする」と、ADR-0020 決定1「接続元・接続先にも例外なく適用」。等しい場合は通過可能。

### 4.1 各辺の z と障害物集合

| 辺 ID | 方式 | z | P (−100) | N (−15) | T (0) | U (0) | 障害物集合 | 探索 |
|---|---|---:|---|---|---|---|---|---|
| flow-001 | AUTO | −10 | 通過 (−100 > −10 は偽) | 通過 (−15 > −10 は偽) | 回避 | 回避 | {T, U} | 1組目 |
| flow-002 | FIXED | −20 | 通過 | 回避 (−15 > −20) | 回避 | 回避 | {N, T, U} | 検査のみ |
| flow-003 | AUTO | −20 | 通過 | 回避 | 回避 | 回避 | {N, T, U} | 2組目 |
| flow-004 | VIA | −15 | 通過 | 通過 (−15 > −15 は偽。等しい) | 回避 | 回避 | {T, U} | 1組目 |

- グループ化 (ADR-0021 決定1)。対象は AUTO・VIA の 3 辺。障害物集合の完全一致でまとめると、{T, U} が flow-001 と flow-004、{N, T, U} が flow-003。**グループは 2 個**。flow-001 (z = −10) と flow-004 (z = −15) は z が違うが集合が同じなのでまとめる (ADR-0021 決定1 の 2)。
- FIXED の flow-002 は探索に含めない。**FIXED は 1 本**。検査には {N, T, U} の true の `Node` を渡す (ADR-0020 決定3)。
- 実行順 (ADR-0023 決定2)。グループ内は辺 ID の辞書順で flow-001、flow-004。グループ間は最小辺 ID の辞書順で flow-001 < flow-003 より 1組目、2組目。総覧の「要求は [flow-001, flow-004]、[flow-003] の順」と一致する。
- flow-004 では N と z が等しく、N は障害物にならない (ADR-0018 決定1 の表「辺と等しい → 通過可能」)。

### 4.2 要求ごとの Node (id, obstacle)

| 要求 | 辺 | Node id | obstacle | 判定の根拠 | 要求に含める理由 |
|---|---|---|---|---|---|
| 1組目 | flow-001、flow-004 | P | false | −100 > −10、−100 > −15 はともに偽 | flow-001 の接続先 (通過可能な接続対象) |
| 1組目 | 同上 | N | false | −15 > −10 は偽、−15 > −15 は偽 | どちらの辺の端点でもない。15f 手順3「必要な false の接続対象」によれば含めなくてもよい。含めても禁止領域・バッファの算出には使わない (15b 手順3) |
| 1組目 | 同上 | T | true | 0 > −10、0 > −15 | 障害物。両辺の接続元 (自分の端点から直進して抜ける区間の例外を維持。ADR-0020 決定1 の表) |
| 1組目 | 同上 | U | true | 同上 | 障害物。flow-004 の接続先 |
| 2組目 | flow-003 | P | false | −100 > −20 は偽 | 端点でない。含めなくてもよい |
| 2組目 | 同上 | N | true | −15 > −20 は真 | 障害物 |
| 2組目 | 同上 | T | true | 0 > −20 | 障害物。接続元 |
| 2組目 | 同上 | U | true | 0 > −20 | 障害物。接続先 |

- 同じ出現のフラグが要求間で異なる (N は 1組目で false、2組目で true)。15f の受入試験「同じ出現のフラグがグループ間で異なる場合に他要求へ変更が漏れない」に対応する。
- flow-004 の必須点は P の内部にある。P は false なので禁止領域を作らず、VIA の起動前検査 (M16) はこの点を拒否しない。現行の `ViaPreflight` は全図形の `forbidden()` で判定するため、15b の移行後に初めて成立する。
- 余白 (`margin`) の値は P1 では指定されていない。手計算は `obstacle` の真偽だけで決まる (未決点 4 参照)。

## 5. 未決点の一覧

指示書の手順 4 の 4 項目を、既存の保証や採択済み ADR で解決できるものと、新しい利用者向け判断が要るものに分ける。判断は推測で進めず、具体例と推奨案を添えて担当タスクに渡す。#5・#6 は指示書にはないが、利用者向け設計書 ([application の概要](../design/engine/application/overview.md)) の「6. 実行特性と制約」を書く際に採択済みの ADR に規定がないことが分かった未決点で、レビューで追加した。

### 5.1 確認した現行の規則

- layout の ID 一意性 ([配置 (layout) の概要](../design/engine/layout/overview.md)「3.4 ID のルール」)。図形 (コンテナと図形を合わせた 1 つの名前空間) は一意で、辺は辺どうしで一意。重複した ID の要素はすべて不成立 (`DUPLICATE_ID`)。図形と辺は別々の名前空間。`LayoutEngine.Placer.indexShapes` がコンテナと図形を同じ `shapeIdCounts` で数え、`LayoutDiagnosticsTest` の `コンテナと図形で同じIDは重複として両方不成立にする` が固定している。
- routing の ID 名前空間 (ADR-0011 決定1〜4、`RoutingRequest` の構築時検査)。図形の ID (`Node.id`、`Obstacle.id`、`diagnosticId()`) は図形どうしで一意、辺の ID は辺どうしで一意。図形と辺が同じ文字列になることは許す。予約語なし。比較は `String.equals`。

### 5.2 一覧

| # | 未決点 | 区分 | 根拠 | 具体例 | 推奨案 | 担当 |
|---|---|---|---|---|---|---|
| 1 | 図形とコンテナの同名 ID | 解決済み | layout の一意性規則 (5.1) で、コンテナと図形が同じ ID なら両方 `DUPLICATE_ID` になり、どちらも配置結果に残らない。ADR-0022 決定4 により layout の ERROR があれば配線の前に停止する。routing の `duplicate shape id` には届かない。ADR-0011 決定1 は図形名前空間の一意を維持する | コンテナ `x` と図形 `x` がある図 → `DUPLICATE_ID [x]` 1 件、`containers` も `shapes` も空 | 新しい判断は不要。15a はこの規則を維持し、15a でコンテナを接続先にできるようにしたあとも、参照は ID の完全一致だけで解決する (曖昧な参照を検索順で解決しない)。15f は `LayoutResult` に残った出現だけを `Node` にする | 15a (維持の確認)、15f |
| 2 | 辺ラベルの折返し幅 | 要判断 | ADR-0017 決定1 は「自動折り返しの有無」を属性とするが幅を決めない。図形ラベルは配置パターンの矩形の幅を使う (ADR-0017 決定2、`LabelSpec.area`)。辺ラベルには固定矩形がなく、ADR-0019 決定2 は折返し幅に触れない | 線分長 60 px に「承認してよいか確認する」(11 文字。12 px で送り幅 132 px)。折返し幅を線分長にすると 1 行 5 文字で 3 行になり、行ボックスの高さは 36 px (行高倍率 1) に変わる。折返しなければ 1 行で、線分の両端から 36 px ずつはみ出す | 既定は折り返しなし (1 行) とし、明示された幅があるときだけ折り返す。幅は型 → 個別の辺の上書き (ADR-0017 決定1 の枠組み) で渡し、線分長からは決めない。理由: 線分長にすると同じ文言でも経路によって行数が変わり、実描画領域の高さが変わる (ADR-0019 決定3 の「別線分への自動変更・縮小・切り詰めをしない」方針と、不足は警告で知らせる扱いが保てる)。線分長に連動させる案を採る場合は、行数の変化がラベル同士の重なり警告にどう現れるかを 15d の受入試験 (長文、改行) で先に確認する | 15d (手順4)。採用案を developer 担当へ引継ぎ (ADR-0019 の改訂または設計書の備考) |
| 3a | 有効な線分がない経路 | 解決済み | FIXED は全区間の長さが 0 なら `FIXED_ROUTE_NO_SEGMENT` (ERROR) で描画対象から除かれる。AUTO・VIA は `Violations.noEffectiveSegment` から辺単位の `UNSATISFIABLE_CONSTRAINT` になる。ADR-0022 決定4 により、ERROR や辺失敗があれば辺ラベル配置の前に停止する。辺ラベル配置に有効線分なしの経路が届かない | 始点と終点が同じ点の FIXED (F11 の `P → P → P`) → ERROR、後続へ進まない | 新しい判断は不要。15d の API は到達し得ない入力に対して「配置可能な線分がない」ことを WARNING として返し、配置位置は返さない (防禦的なもの)。全文は保持する | 15d |
| 3b | 斜線 | 要判断 | ADR-0019 未決定・検証事項「斜線や有効な線分がない場合の扱いは後続設計で決める」。FIXED は斜線と任意の角度の折れを許容し (ADR-0009、`FixedRouteValidator`)、確定経路に斜線が届く。AUTO・VIA は直交のみ。ABOVE/BELOW と RIGHT/LEFT の選択 (ADR-0019 決定2「上下左右は図上の方向とする」) が斜線では定まらない | FIXED `P (100,110) → (300,60) → Q (400,110)`。第 1 線分は長さ 206、第 2 線分は 112。AUTO (最長) は第 1 線分を選ぶが、傾き −0.25 で水平でも垂直でもない | 斜線は主軸 (\|dx\| ≥ \|dy\| なら水平、そうでなければ垂直) で扱い、線分の中央にパターンの既定側 (水平は ABOVE、垂直は RIGHT) で配置し、WARNING (コード例 `EDGE_LABEL_DIAGONAL_SEGMENT`) を返す。理由: ADR-0019 決定3「警告を出して描画を継続する」「文字の縮小・切り詰めをしない」により、配置しないことは全文を失う。斜線を候補から外して水平・垂直の線分だけから選ぶ案は、全線分が斜線の FIXED で配置できなくなるため採らない。文字方向は横書き固定 (ADR-0019 決定2) のまま回転しない | 15d (手順4)。15g の受入試験「許される斜線」と併せて確認 |
| 3c | 両端余白と不足判定 | 要判断 | ADR-0019 未決定・検証事項「配置スペース不足の判定式…線分両端の余白の要否と値も未決定」。決定2 は「線分に沿った位置は中央に固定」「配線と文字の間隔は既定 4 px」だけを決めた | 線分長 100 px、12 px の 8 文字 (送り幅 96 px)。両端余白 0 なら不足にならない。両端余白 4 px なら 96 > 100 − 8 で不足の WARNING | 両端余白は導入しない (0)。不足判定は、水平線分では「行の最大送り幅 ≤ 線分長」、垂直線分では「行ボックスの高さ ≤ 線分長」とする。超えたら WARNING で、中央に配置して全文を返す (ADR-0019 決定3)。理由: 余白を導入すると短い線分で配置できないケースが増え、作図者が取れる対応がパターン選択に限られる (決定3)。折返した線分の端が折れ点の先の線分に重なることは、Scene 幾何検査 (ADR-0022 決定2 の工程 8) の「ラベルと配線の重なり」警告で扱う | 15d (手順4)。採用案を developer 担当へ引継ぎ |
| 4 | 余白値の供給元 | 要判断 | ADR-0006 決定9「辺ごとの余白 (diagram の仕様で必要になったとき)」を決めないとした。ADR-0016 決定2 の registry の型属性 (形状、既定寸法、z、スタイル) に余白はない。ADR-0020 決定1 の表は「true は余白を適用、false は適用しない」とするが値の出所を決めない。現行の試験値 (ノード 0、ラベル 4) は PoC のテストデータで、型の既定ではない。`engine/README.md` の「この実装が受け入れる制約」は「既定の余白を 0 にしないことを diagram・layout の要件」とする | P1 の 4 図形。余白を 0 にすると線は本体の境界から 0.5 px を通る (バッファ G)。4 にすると T・U の周りに 4 px の帯ができ、隙間が 4.5 以上 9 未満の対向ポートは直接接続できなくなる (帯 [4.5, 9)。`engine/README.md` の「余白と探索用バッファ」) | 余白は解決済みモデルの属性とする。供給は registry の型 (既定値) → diagram.yaml の出現上書き → 解決済みモデル → application が `Node.margin` に渡す (layout は加算しない。ADR-0017 決定5)。false の `Node` の余白は使わない (15b 手順3)。型の既定値の策定は 15f の対象外なので、15i の試験データでは図形・辺ごとに明示し (P1 では 4 を仮置きし、`obstacle` の真偽と余白の値が独立していることを確認する)、既定値は developer 担当へ引継ぐ (ADR-0016 決定2 の型属性への追加) | 15f (解決済みモデルから読む)、15i (試験データでの仮置き)。既定値は developer 担当へ引継ぎ |
| 5 | ビルド全体の期限 | 要判断 | 採択済みの ADR に規定がない。routing のプロセス期限 (既定 10 秒。`LibavoidEdgeRouter.withProcessTimeout`) は起動ごとに適用され、VIA の再探索では最大 16 起動 (理論上の上限は約 168 秒。`engine/README.md` の「VIA の実装 (12)」)。ADR-0021 決定2 の `TIMEOUT` はこのプロセス期限の分類で、application のビルド全体の期限ではない | グループ数 g、各グループの理論上の最長を 168 秒とすると全体の最長は 168 × g 秒。g は相異なる障害物集合の数で、高々「相異なる z の値の数」(図形数 + 1 以下)。共通例 P1 では g = 2 | 初期実装では設けない (routing の起動ごとのプロセス期限で足り、グループ数は辺と障害物集合の数で有限)。全体の期限を設けるかは利用者向け判断 | 15h は設けずに実装。採否は developer 担当へ引継ぎ |
| 6 | application のスレッド安全性 | 要判断 | 採択済みの ADR に規定がない。`LayoutEngine` は状態を持たず、複数スレッドから同じインスタンスを呼べる ([配置 (layout) の概要](../design/engine/layout/overview.md)「6.2 スレッド安全性」)。`LibavoidEdgeRouter` は `route()` を `LOCK` で直列化し、再現性のため要求ごとにプロセスを破棄する (`engine/README.md` の「再現性」) | cli から 1 図をビルドする用途は 1 スレッドで済む。複数の図を並列にビルドしても routing の呼び出しは `LOCK` で直列化されるので、配線は速くならない | application の公開型は状態を持たない (同期・ブロッキング、フィールドなし) にして `LayoutEngine` と同じ扱いにする | 15i が Javadoc に記す。採否は developer 担当へ引継ぎ |

「解決済み」は既存の保証で決まるもので、新しい判断は不要。「要判断」は利用者向けの判断 (作図者が何を指定できるか、既定は何か) が残るもので、各担当タスクが推奨案を確認し、ADR の記録が必要なら developer 担当へ引継ぐ。

## 6. 検証

- `git status --short` の変更は本結果書 (新規)、`docs/design/engine/application/overview.md` (新規)、`docs/design/engine/README.md`、`docs/design/engine/overview.md`、`engine/README.md` (参照の追加) に限られる。`docs/adr/0018`〜`0023` と `docs/plans/14`〜`15` の指示書は作業開始時から未追跡のままで、本タスクは触れていない。
- `git diff --check` は指摘なし。`git status --short engine/` は `engine/README.md` の参照追加だけで、`engine/src` に変更はない。
- 新規・変更した Markdown の相対リンク先を実在確認した (下記「7. 関連資料」の各リンク)。
- mvn は再実行していない (基準は管理側の実行と `surefire-reports` の照合による)。

## 7. 関連資料

- [14a-contracts.md](14a-contracts.md) (指示書)、[14-15-implementation-plan.md](14-15-implementation-plan.md) (全体計画、共通例 P1/P2)。
- [application の概要](../design/engine/application/overview.md) (本タスクで作成した利用者向け設計書)。
- ADR-0018〜0023 (`docs/adr/`。[エンジン設計の索引](../design/engine/README.md) の改訂案内は 15j で更新される)。ADR-0011 (ID)、ADR-0016 決定9・10 (改訂元)、ADR-0017 (ラベル)、ADR-0006 (余白)、ADR-0003 決定7 (固定経路)。
- [配線の入出力と公開契約](../design/engine/routing/contract.md)、[FIXED の配線前検査](../design/engine/validation/fixed.md)、[配置 (layout) の概要](../design/engine/layout/overview.md) (現行契約。15b・15a で同期される)。

## 8. 未検証事項

- 本書の差分表はコード確認による。15b・15c の移行後の試験結果は各タスクの結果書で確認する。
- P1 の手計算は `obstacle` の真偽とグループの構成だけを確認した。実座標での配置 (T と U を P の左右外側に置く、必須点が他の禁止領域に入らない) と実プロセスでの配線は 15j の結合試験で確認する。
- 未決点 2〜6 の推奨案は案であり、採否は各担当タスクと developer 担当が決める。推奨案を既定値として実装しない。
- `.opencode/` の開発スキルと担当定義の旧規則 (`z >= 0`、PoC のラベル障害物) は報告のみで、変更は developer 担当が行う。
