# 15b　Node に統一し、端点検査と禁止領域の判定を分ける (結果書)

- 日付　2027-01-01
- 状態　完了 (本番コード・試験・設計書を変更。15c と合わせて公開する途中状態。コミットは管理側が行う。ADR は作成も編集もしていない)
- 対象　`engine/src/main/java/io/github/tsuyoshioiwa/pdk/routing/`、`routing/libavoid/`、`validation/`、`geometry/Rect.java` (Javadoc のみ)、`engine/src/test/java` の対応先、`docs/design/engine/` の設計書・索引・概要、`engine/README.md`
- 計画　[15b-node-migration.md](15b-node-migration.md)。全体は [14-15-implementation-plan.md](14-15-implementation-plan.md)。正本は [ADR-0020](../adr/0020-routing-node-policy.md) 決定1〜3、[ADR-0018](../adr/0018-obstacle-policy.md) 決定1、[ADR-0021](../adr/0021-routing-execution-policy.md) 決定1、[ADR-0010](../adr/0010-java-diagram-engine.md) 決定4。移行対象の一覧は [14a 結果書](14a-contracts-result.md) §2 (本番 M1〜M26、試験 T1〜T18)。
- 作業開始 SHA　`02e604c` (develop。15e 完了)

## 1. 基準

| 項目 | 値 | 根拠 |
|---|---|---|
| JDK / Maven | OpenJDK 21.0.2 (GraalVM CE)、Maven 3.9.9、WSL2 | `java -version`、`mvn -version` |
| 着手前の `mvn -f engine/pom.xml clean verify` | 665 件、失敗 0、エラー 0、スキップ 0 (44 クラス、約 37 秒) | 着手前に実行 (`/tmp/opencode/15b-baseline-verify.log`。`surefire-reports` の `tests` 属性の合計と一致) |
| 着手前の javadoc | 16 warnings。すべて validation | 着手前の `mvn -f engine/pom.xml javadoc:javadoc` (`/tmp/opencode/15b-baseline-javadoc.log`) |
| 作業ツリー | `git status --short` は `?? .vscode/` だけ | 着手前の確認 |

## 2. 決めたことと理由

### 2.1 `RouteConstraints.forbiddenAreas` は内部で true だけを採る

`forbiddenAreas(List<Node> nodes)` は `obstacle` が true のノードだけを禁止領域にし、false のノードは結果に入れない。呼び出し側 (`ViaRouting`、`FixedRouteValidator.validate`) は要求のノードの一覧をそのまま渡す。

「true だけを呼び出し側が渡す」方式にしなかった理由は 3 つ。(1) ADR-0020 決定3 の「禁止領域の生成には true の Node だけを使う」を 1 箇所で強制でき、呼び出し側が false を混ぜて誤って余白を禁止領域に入れることがなくなる。(2) 呼び出し側は `nodesById()` (全ノード) と `forbiddenAreas()` (true だけ) を同じリストから作るので、2 つの索引の対象がずれない。(3) 将来の呼び出し側 (15f・15g の application) は選別を意識しなくてよい。`Node.forbidden()` を呼ぶ本番コードはこの 1 箇所だけ (ADR-0006 決定2)。

### 2.2 探索用バッファは「ポートを持つ true の Node」の最大余白、端点にならない true の Node は事前拡張

`ElkGraphMapper.shapeBufferDistance(nodes, edges)` は、このグラフの辺の端点になる (ポートを持つ) ノードのうち `obstacle` が true のものの「余白 + G」の最大値を返す。ポートを持たない true のノードは従来どおり `preExpansion` で事前拡張し、false のノードは本体をそのまま渡す (余白はバッファにも事前拡張にも使わない)。

14a 結果書 M13 は「15b 以降は true の Node の最大余白になる」と書いたが、これを文字どおり「true のノード全部の最大余白」とすると、離れた場所の端点にならない true の図形 (余白 20) でバッファが 20.5 に膨らみ、06 B-06 が解決した「離れた図形の大きな余白で他の場所の通過が妨げられる」問題が再発する。旧実装の「接続可 `Node` はバッファに数え、`Obstacle` は事前拡張」は、実質は「ポートを持つか」で決まっていた。そこで型ではなく端口の有無で分けることにした。この結果、旧実装と入力の意味が同じものは同じバッファ・同じ ELK の矩形になる (下の 4.1 の実測)。

`shapeBufferDistance` の引数が `(nodes)` から `(nodes, edges)` に変わったのは、ポートを持つノードを辺から求めるため。パッケージ私有の静的メソッドなので公開 API は変わらない。

### 2.3 `ForbiddenArea.shape()` は `node()` に改名

`RouteConstraints.ForbiddenArea(RoutingShape shape, Rect forbidden)` は `ForbiddenArea(Node node, Rect forbidden)` にした。`Node` を返す成分を `shape` と呼ぶのは、`RoutingRequest.shapes()` が `nodes()` になるのと不整合なため。14a M5 は「`ForbiddenArea.shape` は `Node` 型になる」とだけ書いており、成分名を指定していない。`diagnosticId()` は残した (`node.id().value()` を返す。`crossedIds` の並びを変えないため)。

### 2.4 `FIXED_END_NOT_CONNECTABLE` は削除

管理側の指示 (進行管理メモ「15b」の (1)) どおり削除した。発生条件 (接続点を持てない要素を接続先に指定した) が ADR-0020 決定1・3 で消えた。ADR-0010 決定4 の「コード名は変えない」は既存コードの改名を禁じるもので、発生条件が消えたコードの削除は別扱いとした。残る 6 コードの名前と重大度は変えていない (`DiagnosticTest` が宣言順を固定)。`validation/fixed.md` に理由を記した。

### 2.5 診断の文言は変えない

未定義 ID の理由「ノード Z が接続可能な図形にない」(`INVALID_ENDPOINT`、`FIXED_END_UNRESOLVED`) は、どのノードも接続可能になった今も文言を変えなかった。文言は `validation/fixed.md`、`libavoid.md`、`overview.md`、`via.md` の表と多数の試験が固定しており、意味は「要求のノードの一覧にない」で正しい。文言の更新は 15j 手順4 の同期対象に残す (11 の (3))。

## 3. 変更した契約

| 対象 | 変更前 | 変更後 |
|---|---|---|
| `routing.Node` | `record Node(NodeId id, Rect body, double margin) implements RoutingShape` | `record Node(NodeId id, Rect body, double margin, boolean obstacle)`。`forbidden()` は true で使う 1 箇所 (`forbiddenAreas`) に残す。`diagnosticId()` は削除 (`id().value()` を使う)。余白は false でも検証する |
| `routing.RoutingShape`、`routing.Obstacle` | sealed interface と接続点を持てない禁止領域の record | 削除。`PassableNode` や互換のための旧型は作らない |
| `routing.RoutingRequest` | `record RoutingRequest(List<? extends RoutingShape> shapes, …)` | `record RoutingRequest(List<Node> nodes, …)`。`shapes()` は `nodes()`。重複検査は `NodeId` で (`duplicate shape id:` の文言は同じ)。`obstacle` の真偽が違う同じ ID も重複として拒否 |
| `RoutingRequest.nodesById()` | 接続点を持てる `Node` だけを ID で引く写像 (`Obstacle` を除く) | 全 `Node` を ID で引く写像。順序は `nodes()` の並び。false のノードも含む (端点解決は全 Node) |
| `routing.RouteConstraints.ForbiddenArea` | `(RoutingShape shape, Rect forbidden)` | `(Node node, Rect forbidden)`。`diagnosticId()` は `node.id().value()` |
| `RouteConstraints.forbiddenAreas` | `forbiddenAreas(List<? extends RoutingShape>)`。全図形の禁止領域 | `forbiddenAreas(List<Node>)`。`obstacle` が true のノードだけ (2.1) |
| `RouteConstraints.check` | 接続ノードの判定を `area.shape() instanceof Node` で分岐 | 接続元・接続先が `areas` になければ (false のとき) その端の許容はなく、接続方向の検証は行う。判定は true のノードについては変わらない |
| `EndpointValidator.validate` / `validateEdge` | `(Endpoint, Map<NodeId, Node> nodesById, List<? extends RoutingShape> shapes)`。`instanceof Obstacle` で「接続点を持てない要素」を理由分け | `(Endpoint, Map<NodeId, Node> nodesById)`。未定義 ID と辺上でない接続点だけが理由 |
| `ViaPreflight.check` | `(edge, nodesById, shapes, offset)`。(d) を全図形の `forbidden()` で判定 | `(edge, nodesById, areas, offset)`。(d) は true のノードの禁止領域 (`ForbiddenArea`) だけ。(c) は全ノードの本体 |
| `ElkGraphMapper.shapeBufferDistance` | `(List<? extends RoutingShape>)`。`instanceof Node` の余白の最大値 | `(List<Node>, List<RouteRequest>)`。ポートを持つ true のノードの余白の最大値 (2.2) |
| `ElkGraphMapper.elkRect` | `RoutingShape` を型で分岐 | `(Node, boolean withPorts, double buffer)`。ポートを持つノードと false のノードは本体、ポートを持たない true のノードは事前拡張 |
| `ElkGraphMapper.toElk` / `LibavoidEdgeRouter.launch` | `List<? extends RoutingShape>` | `List<Node>`。false の本体も現行では `ElkNode` にする (15c で変更) |
| `validation.FixedRouteValidator.Request` | `(String diagramId, List<? extends RoutingShape> shapes, List<FixedEdge> edges)` | `(String diagramId, List<Node> nodes, List<FixedEdge> edges)` |
| `FixedRouteValidator.validate` | 禁止領域とノードの表を `areas` (Node だけ) から作る | ノードの表は全 `nodes` から、禁止領域と `forbiddenByNodeId` は true のノードから作る |
| `FixedEndChecker.resolveAndLocate` | `(…, List<? extends RoutingShape> shapes, Map<NodeId, Node> nodesById, …)`。`FIXED_END_NOT_CONNECTABLE` と `FIXED_END_UNRESOLVED` を分ける | `(…, Map<NodeId, Node> nodesById, …)`。未解決は `FIXED_END_UNRESOLVED` だけ |
| `validation.DiagnosticCode` | 7 コード | 6 コード。`FIXED_END_NOT_CONNECTABLE` を削除 |
| `geometry.Rect.expand` の Javadoc | `RoutingShape.forbidden()` だけが加算する | `Node.forbidden()` だけが加算する |
| Javadoc (文言) | `FixedRoute`、`EdgeRouter`、`RoutingRequest.fixedRoutes`、`FixedEdge.toFixedRoute()` に「設計上は他の辺の回避対象 (ADR-0002 決定4・10)」 | FIXED は検査のみで、探索にも障害物にも入れない (ADR-0020 決定2) |
| Javadoc (文言) | `Endpoint`、`NodeId`、`RouteFailureKind.INVALID_ENDPOINT`、`EndpointValidator` に「`Obstacle` の ID は解決しない」「接続点を持てない要素」 | どのノードも接続点を持てる。未定義 ID と辺上でない接続点だけが `INVALID_ENDPOINT` |

変えていないこと。`INVALID_ENDPOINT` と `FIXED_END_UNRESOLVED` の文言、`crossedIds` の並び (図形の入力順)、`FixedRouteValidator.check` の診断の順序、`Result` の集計、`COLLINEARITY_TOLERANCE`、VIA の展開・復元・再探索の制御、`LibavoidEdgeRouter` の公開面 (`route`、`withProcessTimeout`、`close`、`COORDINATE_OFFSET` はパッケージ私有のまま)。

## 4. 実測

### 4.1 実プロセス (結合試験 76 件、失敗 0)

`LibavoidEdgeRouterIntegrationTest` の記録 (`/tmp/opencode/15b-integration-2.log` と同じ内容を `clean verify` で再確認)。

| 条件 | バッファ B | 経路 | 旧実装との比較 |
|---|---:|---|---|
| 注釈あり (ノード余白 0、注釈 [190, 94, 120, 32] + 余白 4) | 0.5 | (100,110)→(143,110)→(143,89.5)→(357,89.5)→(357,110)→(400,110) | 同じ (06 C-01) |
| 第三者の辺、A の余白 4 (A は端点にならない true。A-13) | 0.5 (A を 4 だけ事前拡張) | (102,40)→(102,58)→(104.5,58)→(104.5,162)→(102,162)→(102,180) | 経路は同じ (禁止領域の右端 104 + 0.5)。B は旧 4.5 → 0.5 (旧は A を `Node` としてバッファに数えた) |
| 小数座標の本体の横 (12 例) | 0.5 (A を 4 だけ事前拡張) | 12 例すべて禁止領域の右端から 0.5 | 同じ |
| 離れた true 余白 4 (端点にならない) の追加 | 4.5 | 直接接続・第三者の通過とも直線 | 同じ |
| 離れた true 余白 20 (端点にならない。16 だけ事前拡張) の追加 | 4.5 | 同上 | 同じ (旧 `Obstacle` 余白 20) |
| 離れた false 余白 20 (端点にならない。余白は使わない) の追加 | 4.5 | 同上 | 新規 |
| 離れた true 余白 20 を辺の端点にする | 20.5 | 同上 | ポートを持つ true の余白はバッファに反映 (旧 `Node` 余白 20 と同じ値) |
| 離れた false 余白 20 を辺の端点にする | 4.5 | 同上 | 新規 (バッファに数えない) |

### 4.2 受入試験 3 項目の対応 (プロセスなしの試験)

| 受入項目 | 確認したこと | 試験 (追加) |
|---|---|---|
| 同じ矩形を true/false で切り替え、禁止領域・VIA 必須点の所属・FIXED 侵入警告だけが切り替わる | 禁止領域: true なら `crossedIds` に現れ、false なら現れない (余白 50 でも同じ)。接続方向の検査、帯の中で折れる経路の向き違反は true でも false でも同じ。VIA 必須点: true なら起動前拒否 (d)、false なら同じ入力が配線できる。連結後の再検証も true だけ侵入になる。FIXED: true なら WARNING 1 件、false なら診断なし。端点の検査 (辺上、OFF_EDGE、ENDPOINT_MISMATCH、DIRECTION_MISMATCH、NO_SEGMENT、UNRESOLVED) は true でも false でも同じ結果 | `RouteConstraintsTest` (`falseの図形は…`、`同じ矩形をtrueからfalseに…`、`falseの図形でも帯に…`、`接続ノードがfalseでも…`、`接続ノードがfalseで第三者がtrueなら…`)、`LibavoidEdgeRouterTest` (`同じ矩形をtrueからfalseに…`、`接続ノードをfalseにしても…`)、`ViaPreflightTest` (`同じ矩形をtrueからfalseに…`、`接続元や接続先がfalseでも…`、`falseの接続ノードでは…`)、`LibavoidEdgeRouterViaTest` (`同じ矩形をtrueからfalseに切り替えると必須点が…`、`…連結後の再検証の侵入だけが…`)、`FixedRouteValidatorTest` (`同じ矩形をtrueからfalseに切り替えると固定経路の…`、`falseの接続ノードの本体や余白を…`、`接続ノードがtrueで第三者がfalseなら…`) |
| false でも不正な辺上の点・不明 ID は拒否する。false に大きな余白を与えても true 側の探索バッファを変えない | false のノードの本体の辺上の接続点は受理、余白の外周・本体の内部・辺の範囲外・向きの不一致は true と同じ文言で拒否、要求にない ID は「接続可能な図形にない」。バッファ: true (余白 4) + false (余白 20) で 4.5、false を辺の端点にしても 4.5、false だけなら 0.5。ELK の矩形も余白を広げない | `EndpointValidatorTest` (`falseのノードの本体の辺上の…`、`falseのノードでも辺上にない…`、`図形にないIDはtrue_falseにかかわらず…`)、`ElkGraphMapperTest` (`探索用バッファはポートを持つtrueのノードの…`、`余白20のfalseの図形を追加しても…`、`通過可能なノードも現行では…`)、`LibavoidEdgeRouterTest` (`探索用バッファにはポートを持つtrueのノードの…` の false の行、`通過可能なノードも接続先になり…`)、`ViaPreflightTest` (`同じ矩形をtrueからfalseに…` の余白 50)、`FixedRouteValidatorTest` (`接続先がfalseでも辺上にない接続点…`) |
| 全 true の既存経路、余白の脱出、斜線 FIXED、端点不成立と必須点衝突の優先順位、VIA の自己重複検査を回帰確認 | 既存経路: `LibavoidEdgeRouterIntegrationTest` 21 件・`LibavoidEdgeRouterViaIntegrationTest` 13 件・VIA 試作 3 クラス 42 件がそのまま成功 (入力はすべて true。注釈の改名だけで座標・経路の期待値は不変)。余白の脱出: `RouteConstraintsTest` のレビュー 7 経路・自己ループ・帯への再侵入、`LibavoidEdgeRouterTest` の `余白4のノードから正しく出て…` など。斜線 FIXED: `FixedRouteValidatorTest` F01・F02 と A01〜A07。優先順位: `LibavoidEdgeRouterViaTest` `端点の不成立は必須点の不成立より先に返す_P01_C06`、`全件拒否なら起動0回で…`。VIA の自己重複: `LibavoidEdgeRouterViaTest` S1〜S6・R1〜R5 と `SelfOverlapAnalyzerTest` 23 件 | 既存試験 (期待値の変更なし) |

## 5. 改名の対応表 (旧 → 新)

座標・経路・バッファの期待値は変えていない。ADR-0019 決定1 (2)「ラベル (見出しを含む) は障害物から除外する」に合わせ、試験データの「ラベルを障害物にする例」を端点にならない true の図形 (注釈) にした。

| 種類 | 旧 | 新 |
|---|---|---|
| 図形の ID | `GTW-001002.label` | `NOTE-001003` |
| 図形の ID (固定経路の試験) | `L1` | `N1` |
| fixtures | `RoutingFixtures.LABEL`、`LABEL_BODY`、`LABEL_MARGIN`、`LABEL_BOUNDS` | `ANNOTATION`、`ANNOTATION_BODY`、`ANNOTATION_MARGIN`、`ANNOTATION_BOUNDS` (新設 `ANNOTATION_ID`) |
| fixtures | `labelCase()` | `annotationCase()` |
| fixtures | `PORT_ON_LABEL` (186, 110) WEST (余白込みの左端) | `PORT_ANNOTATION_OFF_EDGE` (同じ点) |
| fixtures | `PORT_ON_LABEL_OFF_EDGE` (190, 110) WEST (本体の辺上) | `PORT_ANNOTATION_WEST` (同じ点。接続先にできる) |
| fixtures | `EDGE_F3_TO_LABEL` (A → ラベル、余白込みの左端) | `EDGE_F3_TO_ANNOTATION_OFF_EDGE` |
| fixtures | (なし) | `EDGE_F3_TO_ANNOTATION` (A → 注釈の本体の WEST 辺上。新設) |
| fixtures | `WALL` (`Obstacle`、ID `GTW-001002.wall`) | `WALL` (`Node`、ID は同じ。ラベルではないので改名しない) |
| 試験クラス | `RoutingShapeTest` | `NodeTest` (ファイルを改名。6 件 → 7 件) |
| `ElkGraphMapperTest` | `障害物は識別子つきのノードになり平行移動される` | `注釈は識別子つきのノードになり事前拡張して平行移動される` |
| `ElkGraphMapperTest` | `探索用バッファは接続可ノードの最大余白に0_5を加えた値になる` | `探索用バッファはポートを持つtrueのノードの最大余白に0_5を加えた値になる` |
| `ElkGraphMapperTest` | `余白20のラベルを追加してもバッファは4_5のままでラベルだけ事前拡張する` | `余白20の注釈を追加してもバッファは4_5のままで注釈だけ事前拡張する` |
| `ElkGraphMapperTest` | `ラベルはバッファが確保する分を差し引いた残りを事前拡張する` | `注釈はバッファが確保する分を差し引いた残りを事前拡張する` |
| `ElkGraphMapperTest` | `障害物にないノードの接続点は変換時に拒否する` | `図形にないノードの接続点は変換時に拒否する` |
| `LibavoidEdgeRouterTest` | `ラベルを迂回する経路は受け入れる` | `注釈を迂回する経路は受け入れる` |
| `LibavoidEdgeRouterTest` | `ラベルの余白の帯だけを通る経路も侵入として検出する` | `注釈の余白の帯だけを通る経路も侵入として検出する` |
| `LibavoidEdgeRouterTest` | `探索用バッファには接続可ノードの最大余白に0_5を加えた値を明示する` | `探索用バッファにはポートを持つtrueのノードの最大余白に0_5を加えた値を明示する` |
| `LibavoidEdgeRouterTest` | `LATE`、`TOUCH`、`CORNER`、`FAR_MARGIN_20`、`mid` (`Obstacle`) | 同名の `Node` (true、端点にならない) |
| `LibavoidEdgeRouterIntegrationTest` | `ラベルありケース_余白込み矩形の内部を通らない` | `注釈ありケース_余白込み矩形の内部を通らない` |
| `LibavoidEdgeRouterViaIntegrationTest` | `ラベルを避けて通る複数点_V03`、`LABEL`、`LABELED` | `注釈を避けて通る複数点_V03`、`ANNOTATION`、`ANNOTATED` |
| `LibavoidEdgeRouterViaTest` | `LABEL`、`LABELED`、`C_AT_60`、`C_AT_200` (`Obstacle`) | `ANNOTATION`、`ANNOTATED`、同名の `Node` (true) |
| `ViaPreflightTest` | `LABEL` | `ANNOTATION` |
| `FixedRouteValidatorTest` | `F06_ラベルの本体を…`、`F07_ラベルの余白だけを…`、`F08_ラベルの境界上の…` | `F06_注釈の本体を…`、`F07_注釈の余白だけを…`、`F08_注釈の境界上の…` |
| `ViaFeasibilitySpikeTest` | `LABEL_BODY`、`LABEL_MARGIN`、`label()`、`shapes(margin, label)`、`V01_ラベルなし_…`、`V02_ラベルあり_…`、`V03_ラベルあり_…`、`V04_ラベルなし_…`、`V05_ラベルあり_…`、`V06_ラベルあり_…` | `ANNOTATION_BODY`、`ANNOTATION_MARGIN`、`annotation()`、`shapes(margin, annotation)`、`V01_注釈なし_…` など (番号と本文は同じ) |
| `ViaVerificationSpikeTest` | `labeled`、`label` (変数)、RuleCase の ID の `label above` など | `annotated`、`ANNOTATION`、`annotation above` など |
| `ViaMixedSpikeTest` | `LABEL`、`LABELED`、`PLAIN`、`obstacleX`、`obstacleA`、`C08` のケース名「Obstacle X + AUTO 辺 X」「Node A + Obstacle A」 | `ANNOTATION`、`ANNOTATED`、`PLAIN` (同じ)、`obstacleX`、`obstacleA` (`Node`)、ケース名「注釈 X + AUTO 辺 X」「Node A + 注釈 A」 |
| `RouteConstraintsTest` | `禁止領域は図形の入力順で各図形について一度だけ作る` | `禁止領域はtrueの図形だけを図形の入力順で各図形について一度だけ作る` |
| `RoutingRequestTest` | `対照ケースとラベルありのケースを作れる` | `対照ケースと注釈ありのケースを作れる` |
| `RoutingRequestTest` | `ノードと禁止領域は同じ図形の一覧に混在できて別の型として区別できる` | `図形は1つの型で通過可否はobstacleの真偽で区別できる` |
| `RoutingRequestTest` | `重複する障害物IDを拒否する` | `重複する注釈のIDを拒否する` |
| `RoutingRequestTest` | `ノードと禁止領域で同じIDを拒否する` | `obstacleの真偽が違っても同じIDを拒否する` |
| `RoutingRequestTest` | `接続先の写像はノードだけを図形の入力順で持つ` | `接続先の写像は全ノードを図形の入力順で持つ` |
| `DiagnosticTest` | `現行7コードのうち侵入だけがWARNINGで残る6つはERRORである` | `現行6コードのうち侵入だけがWARNINGで残る5つはERRORである` |
| `NodeTest` | `不正な余白を拒否する`、`診断IDはノードならノードID_禁止領域ならそのID` | `不正な余白はobstacleの真偽にかかわらず拒否する`、`nullのIDと本体を拒否する`、`obstacleは図形の属性ではなく要求ごとの判定結果をそのまま保持する` |

## 6. 削除・移行した試験と理由

「接続点を持てない要素」を理由にする試験 (14a T2〜T18 のうち発生条件が消えたもの)。残る未解決端点の試験 (`障害物にないノードの接続点もINVALID_ENDPOINT`、`図形にないノードの接続点は変換時に拒否する`、F12 の未知 ID、`図形にないノードと…`) はそのまま残した。

| 試験 | 処置 | 理由 |
|---|---|---|
| `ElkGraphMapperTest.接続できない禁止領域を指す接続点は変換時に拒否する` | 削除 | 注釈 (true) は接続先になれるので、ポートを作れないという前提が消えた。未定義 ID の拒否は `図形にないノードの接続点は変換時に拒否する` が残る。注釈を端点にした場合のポートは `注釈を辺の端点にすると…` (新設) で確認 |
| `LibavoidEdgeRouterTest.ラベルを接続先にするとINVALID_ENDPOINTで理由に要素IDを出す` | 移行 → `注釈を接続先にすると本体の辺上の接続点は配線できる` | 旧試験の接続点 (186, 110) は余白込みの左端で、型が廃止されると「辺上にない」ことだけが残る。どのノードも接続先になれることを固定するため、本体の辺上の接続点が配線できる試験にした |
| `LibavoidEdgeRouterTest.ラベルを指す接続点が辺上になくても接続点を持てないことが理由に出る` | 移行 → `注釈の本体の辺上にない接続点はINVALID_ENDPOINTで理由にノードIDと本体を出す` | 「接続点を持てない」を「辺上にない」より優先する規則が消えた。通過可否にかかわらず辺上の判定を行うことを、同じ点 (186, 110) で固定する |
| `LibavoidEdgeRouterTest.ラベルへの辺が混在していても正常な辺だけを配線する` | 移行 → `辺上にない接続点の辺が混在していても正常な辺だけを配線する` | 混在の制御 (不正な辺をグラフに渡さず、正常な辺だけを 1 回の呼び出しで配線) は変えない。拒否の理由だけが「辺上にない」になった |
| `LibavoidEdgeRouterTest.図形にないノードと接続点を持てない要素を両端に指定したら理由を区別して返す` | 移行 → `図形にないノードと辺上にない接続点を両端に指定したら両方の理由を並べる` | 両端の理由を並べる契約は同じ。理由の種類が 2 つ (未定義、辺上でない) になったので文言を完全一致で固定するように強めた |
| `LibavoidEdgeRouterViaTest.両端とも不正なら両方の理由を並べる_P01_C06` (接続先を注釈の余白込みの左端にした) | 試験名は同じ、文言を更新 | 同上。「接続点を持てない要素」→「辺上にない」 |
| `FixedRouteValidatorTest.F12` の `FIXED_END_NOT_CONNECTABLE` の部分 | 削除し、注釈の本体の EAST 辺上を接続先にした固定経路が成立することを確認する部分に置換 | 発生条件が消えた。未知 ID の `FIXED_END_UNRESOLVED` は同じ試験に残す |
| `FixedRouteValidatorTest.Request_は空白の図ID_null_重複する図形ID_重複するエッジIDを拒否する` の `Node A` + `Obstacle A` | `Node A` + `Node A` (true) | 同じ ID の重複であることは変わらない |
| `DiagnosticTest` | 7 → 6、ERROR 6 → 5、宣言順を明示 | 削除したコードの分 |
| `ViaMixedSpikeTest.C06` の「ラベルへの接続」 (3 件の `NOT_CONNECTABLE`) | 未定義 ID (`Z`) に移行、`EndpointProblem.UNDEFINED` を期待 | 試作 (`ViaCandidateA`) の `EndpointProblem.NOT_CONNECTABLE` は `instanceof Obstacle` で決めていたので、型の廃止で発生しなくなった。09c-1 の記録の意味 (原因別の診断、正常辺の順序と件数、両端の理由を並べる、端点の不成立を必須点より優先) は同じ構造で残すため、未定義 ID に移行した。試験名は `C06_原因別の診断_未定義ID_…` |
| `RoutingShapeTest.診断IDはノードならノードID_禁止領域ならそのID` | `NodeTest` の `nullのIDと本体を拒否する`、`obstacleは…` に置換 | `diagnosticId()` が型から消えた (`id().value()`) |

試作 (`ViaCandidateA`、`ViaFeasibilitySpikeTest`、`ViaVerificationSpikeTest`、`ViaMixedSpikeTest`) はコンパイルのための最小限の移行とした。`ViaCandidateA` の `List<? extends RoutingShape>` → `List<Node>`、`shape.diagnosticId()` → `node.id().value()`、`originalShapesOf` は `area.node()`、`inputContradiction` は `!node.obstacle()` を読み飛ばす (09 の試作ではすべて true なので結果は同じ)。`bufferOfOriginalShapes()` は `requests.get(0).edges()` と組で計算する。試作の意味 (09〜09c の記録) は変えていない。

## 7. 追加した試験 (25 件)

| クラス | 追加 | 内容 |
|---|---:|---|
| `NodeTest` | +1 | null の ID と本体の拒否、`obstacle` の保持 (旧 `診断IDは…` を置換) |
| `RoutingRequestTest` | +1 | 通過可能なノードも `nodesById()` に入る |
| `RouteConstraintsTest` | +5 | 2.1 と 4.2 の禁止領域の true / false |
| `EndpointValidatorTest` | +3 | false のノードの辺上の判定、未定義 ID の理由が 1 種類 |
| `ElkGraphMapperTest` | +3 (−1) | false の余白 20 でバッファ・矩形が不変、注釈を端点にしたポート、false の本体も現行は `ElkNode` |
| `LibavoidEdgeRouterTest` | +3 | 注釈の true / false の切り替え、接続ノードの false、通過可能なノードを接続先にする |
| `ViaPreflightTest` | +3 | (d) の true / false、(c) は通過可否を問わない、false の接続ノード |
| `LibavoidEdgeRouterViaTest` | +3 | 必須点が注釈の内部のときの起動前拒否の true / false、連結後の再検証、辺上でない接続点は true でも false でも拒否 |
| `FixedRouteValidatorTest` | +4 | 侵入警告の true / false、false の接続先の 4 種の ERROR、false の本体を通る固定経路、true の接続ノード + false の第三者 |

追加した期待値 (バッファ、経路、文言) は手計算で決めた。実プロセスを使う追加試験はない (`LibavoidEdgeRouterIntegrationTest.離れた図形の余白が…` の条件を 4 → 6 に増やしただけで、件数は同じ)。

## 8. 検証

| コマンド | 結果 |
|---|---|
| `mvn -f engine/pom.xml clean verify` (着手前) | 665 件、失敗 0、エラー 0、スキップ 0 |
| `mvn -f engine/pom.xml test -DexcludedGroups=integration` | 614 件 (着手前 589 から +25)、失敗 0、エラー 0、スキップ 0 |
| `mvn -f engine/pom.xml test -Dgroups=integration` | 76 件 (`LibavoidEdgeRouterIntegrationTest` 21、`LibavoidEdgeRouterViaIntegrationTest` 13、`ViaFeasibilitySpikeTest` 15、`ViaVerificationSpikeTest` 8、`ViaMixedSpikeTest` 19)、失敗 0、エラー 0、スキップ 0 |
| `mvn -f engine/pom.xml clean verify` (最終) | 690 件、失敗 0、エラー 0、スキップ 0 (44 クラス。`surefire-reports` の `tests` 属性の合計と一致) |
| `mvn -f engine/pom.xml javadoc:javadoc` | 16 warnings。すべて validation (`Diagnostic` 2、`DiagnosticCode` 1、`FixedEdge` 1、`FixedEnd` 1、`FixedRouteValidator` 9、`Severity` 2。公開メソッドの `@return` 欠落)。routing・layout・application・geometry は 0 |
| `git diff --check` | 指摘なし |
| `git status --short` | 変更 56・削除 3 (`Obstacle.java`、`RoutingShape.java`、`RoutingShapeTest.java`)・新規 2 (`NodeTest.java`、本結果書)。`?? .vscode/` は着手前からあり、触れていない |
| `grep -rn -E '\bRoutingShape\b\|\bObstacle\b' engine/src` | 0 件 |
| `grep -n -E '14a\|15[a-j]' docs/design/engine/**/*.md docs/design/engine/*.md \| grep -v -E 'migration-result\|contracts-result\|implementation-plan'` | 1 件: `application/developer-guide.md:159` の 15e の結果書 (`15e-diagnostics-result.md`) へのリンク。結果書への相対リンクは許可されており、本タスクは触れていない |

## 9. 変更ファイル一覧

本番 (engine/src/main/java/io/github/tsuyoshioiwa/pdk/)。

| 処置 | ファイル |
|---|---|
| 削除 | `routing/Obstacle.java`、`routing/RoutingShape.java` |
| 変更 (型・ロジック) | `routing/Node.java`、`routing/RoutingRequest.java`、`routing/RouteConstraints.java`、`routing/libavoid/ElkGraphMapper.java`、`routing/libavoid/EndpointValidator.java`、`routing/libavoid/ViaPreflight.java`、`routing/libavoid/ViaRouting.java`、`routing/libavoid/ViaPlan.java`、`routing/libavoid/LibavoidEdgeRouter.java` (引数の型)、`validation/FixedRouteValidator.java`、`validation/FixedEndChecker.java`、`validation/FixedIntrusionChecker.java`、`validation/DiagnosticCode.java` |
| 変更 (Javadoc のみ) | `routing/Endpoint.java`、`routing/NodeId.java`、`routing/RouteFailureKind.java`、`routing/FixedRoute.java`、`routing/EdgeRouter.java`、`routing/libavoid/RouteValidator.java`、`routing/libavoid/ViaDummy.java`、`validation/FixedEdge.java`、`geometry/Rect.java` |

試験 (engine/src/test/java/io/github/tsuyoshioiwa/pdk/)。

| 処置 | ファイル |
|---|---|
| 削除 → 新設 (改名) | `routing/RoutingShapeTest.java` → `routing/NodeTest.java` |
| 変更 | `routing/RoutingFixtures.java`、`RoutingRequestTest.java`、`RouteConstraintsTest.java`、`RouteRequestTest.java`、`routing/libavoid/ElkGraphMapperTest.java`、`EndpointValidatorTest.java`、`LibavoidEdgeRouterTest.java`、`LibavoidEdgeRouterViaTest.java`、`LibavoidEdgeRouterIntegrationTest.java`、`LibavoidEdgeRouterViaIntegrationTest.java`、`ViaPreflightTest.java`、`ViaPlanTest.java`、`ViaCandidateA.java`、`ViaFeasibilitySpikeTest.java`、`ViaVerificationSpikeTest.java`、`ViaMixedSpikeTest.java`、`validation/DiagnosticTest.java`、`FixedRouteValidatorTest.java`、`FixedRouteResultTest.java`、`FixedRouteCollinearityEvaluationTest.java` |

文書。

| 処置 | ファイル |
|---|---|
| 変更 | `docs/design/engine/routing/contract.md` (図形の節を `Node` に書き換え、要求・固定経路・エラー表・備考)、`routing/overview.md` (1.1、1.3、1.4、2.1、2.2、2.3、3.1、3.2、3.3、4.2、5.2、6.3、7)、`routing/constraints.md`、`routing/libavoid.md` (探索用バッファ、ELK 変換の「設計 (実装後)」、実プロセスの確認、備考)、`routing/via.md` (起動前検査の (c) (d)、座標・境界、文言)、`routing/developer-guide.md`、`validation/fixed.md` (入力の型、判定表、コード一覧、削除の理由)、`docs/design/engine/README.md` (索引)、`docs/design/engine/overview.md` (依存方向、主題の一覧)、`docs/design/engine/geometry.md` (1 行)、`docs/design/engine/layout/overview.md` (1.2、関連資料)、`docs/design/engine/layout/labels.md` (2 行)、`docs/design/engine/application/overview.md` (既知の制約の 1 行、備考の行を削除)、`engine/README.md` (§2、§3 の図、§5、§6 のクラス一覧と「決定済みで未実装」、新設「Node への統一と通過可否の分離 (15b)」、未検証) |
| 新設 | `docs/plans/15b-node-migration-result.md` (本書) |

## 10. 未検証事項 (15c で確認する実プロセスの項目)

- false の `Node` の本体を辺の端点にした実プロセスでの配線 (Pool の外周への接続、Pool の内部の横断)。現行は false の本体も `ElkNode` にするので、探索が本体を避けて経路が見つからないか、接続点の位置・向きが保たれるかは確認していない。本タスクの試験はプロセスなし (ELK のグラフの形と検証の判定) だけ。
- 共通例 P1 の flow-001 (T → P 外周) と flow-004 (P 内部の必須点) を同じ要求で配線すること。`ViaPreflight` の (d) が P (false) の内部の必須点を拒否しないことは単体で確認したが、実プロセスで仮想要素と Pool の本体がどう扱われるかは未確認。
- 仮想要素を false の接続点に置く方式 (ADR-0020「影響と検証事項」) の可否と、意図しない通過制限の有無。
- 15b の `shapeBufferDistance` はポートを持つ true のノードだけを数える。15c で false の本体を探索用の矩形に登録しなくなると、ポートを持つノードの判定 (辺の端点) はそのまま使えるが、false の接続点の仮想要素がバッファに影響しないこと (余白 0) を確認する。

## 11. 既存の文書やコードの矛盾

1. 14a 結果書 M13 の「15b 以降は true の `Node` の最大余白になる」は、字義どおりには 06 B-06 (離れた図形の大きな余白でバッファが膨らむ) を再発させる。本タスクは「ポートを持つ true の `Node` の最大余白」(端点にならない true は事前拡張) として実装した (2.2)。`LibavoidEdgeRouterIntegrationTest` の B-06 の記録の「Node 余白 20 → 20.5」「Obstacle 余白 20 → 4.5」は「端点にならない true 余白 20 → 4.5」に統合され、20.5 は図形を辺の端点にしたときに残る。`第三者の辺は余白4の帯を避けて…` のバッファの期待値は 4.5 → 0.5 に変えた (経路は同じ 104.5)。14a と `engine/README.md` の旧実測の節は過去の記録なので書き換えていない。
2. `engine/README.md` の「VIA の実装 (12)」の呼び出し例と「固定経路の検査 (08)」の F06〜F08 は旧名 (`Obstacle label`、`GTW-001002.label`、`L1`) のまま。過去の実測の節なので変えず、新設の 15b の節に対応を記した。現行の呼び出し例は `routing/overview.md` の 2.1。
3. 未定義 ID の診断文言「ノード Z が接続可能な図形にない」は、どのノードも接続可能になった今は「図形の一覧にない」の方が正確。文言を変えると 4 文書と多数の試験が変わるので残した (2.5)。
4. `docs/design/engine/layout/overview.md` の 1.3 の表「描画順、障害物の選別 (図形の `z >= 0`)」と `engine/README.md` の「結果を描画し、問題を説明する」「Layout の設計と実装 (13、13e)」の `z >= 0` は旧規則 (ADR-0016 決定10) のまま。15j 手順4 の同期対象 (進行管理メモ)。1.2 の段落は本タスクで型を `Node` に合わせて変えた行に旧規則が残らないよう `shape.z > flow.z` (ADR-0018 決定1) に更新した。
5. `docs/design/engine/application/developer-guide.md:159` の「15e の結果書」へのリンクは、設計書のタスク番号の検索に 1 件引っかかる。結果書への相対リンクは許可されており、本タスクは触れていない。
6. `.opencode/skills/pdk-engine-dev/SKILL.md` の初回 PoC (ラベルを独立した非接続の障害物にする) と `.opencode/agents/developer.md` の `z >= 0` は、14a §3 のとおり旧規則。開発担当の管理下なので触れていない。

## 12. 15c への引継ぎ

- 公開型は `Node(id, body, margin, obstacle)` と `RoutingRequest(nodes, edges, fixedRoutes)` に揃った。`nodesById()` は全ノード、`RouteConstraints.forbiddenAreas(nodes)` は true だけを返す。`ViaPreflight.check` は禁止領域を `List<ForbiddenArea>` で受け取る。
- 15c で変える場所は `ElkGraphMapper.toElk` (false の本体を `ElkNode` にしない)、`elkRect`、`portFor` (false の接続点に仮想要素)、`GeometrySnapshot` (M14)。`shapeBufferDistance(nodes, edges)` はポートを持つ true のノードを数えるので、false の接続点の仮想要素 (余白 0) はバッファに影響しないはず。`LibavoidEdgeRouter.launch` の引数は `List<Node>`。
- 15c の試験で使えるfixtures: `RoutingFixtures.ANNOTATION` (true、端点にならない)、`EDGE_F3_TO_ANNOTATION` (A → 注釈の本体の WEST 辺上)、`PORT_ANNOTATION_WEST` / `PORT_ANNOTATION_OFF_EDGE`。Pool 相当の false の図形は各試験で `new Node(id, body, margin, false)` で作っている (共通のfixtures にはしていない)。
- `LibavoidEdgeRouterIntegrationTest.離れた図形の余白が…` の `FarShape` は `(name, node, expectedBuffer, edgeToFar)`。false の図形を辺の端点にする条件 (`edgeToFar = true`) は現行のまま通るが、15c で false の本体を登録しなくなったら探索の結果 (経路の記録) が変わり得る。バッファの期待値 (4.5) は変わらないはず。
- `routing/libavoid.md` の「設計 (実装後)」と `routing/overview.md` 1.4 の「探索は未実装」の行、`engine/README.md` の未検証は、15c で実装したときに現行契約に移す。

## 13. ADR が必要と判断した点

- **探索用バッファの定義** (2.2)。ADR-0020 決定3 はバッファに触れておらず、ADR-0006 決定6・ADR-0007 決定5 は「接続可ノードの最大余白」と書いている。本タスクは「ポートを持つ true の `Node` の最大余白 (端点にならない true は事前拡張、false は数えない)」とした。意味は旧実装と同じだが、文言が ADR に合わなくなったので、ADR-0006 決定6 の差分 (または ADR-0020 の改訂) に記録することを推奨する。
- **`ForbiddenArea.shape` → `node` の改名** (2.3)。ADR-0020 決定3 は `RoutingRequest` の形だけを定め、`RouteConstraints.ForbiddenArea` の成分名には触れていない。公開型の改名なので ADR-0020 決定3 への追記があればよいと判断する (新しい ADR は不要)。
- **`FIXED_END_NOT_CONNECTABLE` の削除**は管理側の判断どおり。ADR-0010 の表 (7 コード) と ADR-0009 に記録があるので、ADR-0020 または ADR-0010 の改訂として「6 コードになった」ことを残すことを推奨する。
- 上記以外で採択済み ADR の範囲を超える判断はなかった。`forbiddenAreas` が内部で true を選ぶこと (2.1) は実装の選択で、ADR-0020 決定3 の範囲内。

## 14. 関連資料

- [15b-node-migration.md](15b-node-migration.md) (指示書)、[14-15-implementation-plan.md](14-15-implementation-plan.md)、[14a-contracts-result.md](14a-contracts-result.md) (差分表 M1〜M26・T1〜T18、§3.2・3.3 の所在)。
- [ADR-0020](../adr/0020-routing-node-policy.md)、[ADR-0018](../adr/0018-obstacle-policy.md)、[ADR-0021](../adr/0021-routing-execution-policy.md)、[ADR-0010](../adr/0010-java-diagram-engine.md)、[ADR-0006](../adr/0006-java-diagram-engine.md)、[ADR-0019](../adr/0019-label-placement-policy.md)。
- [配線の入出力と公開契約](../design/engine/routing/contract.md)、[経路の検証](../design/engine/routing/constraints.md)、[ELK Libavoid との接続](../design/engine/routing/libavoid.md)、[FIXED の配線前検査](../design/engine/validation/fixed.md)。
- 後続は [15c](15c-passable-endpoints.md)、[15f](15f-routing-plan.md)。
