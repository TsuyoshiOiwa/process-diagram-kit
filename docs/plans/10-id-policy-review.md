# 10　PDK の ID 採番・名前空間・互換性を決定した結果

- 作成日　2026-12-30
- 改訂　2026-12-30 (同日、採択確定前のレビュー)。§1.5 の P3 の解釈を訂正した (試作の単一の予約集合に起因する取り合いで、決定1 で名前空間を分ければ本実装では起きない。内部 ID の割り当ては入力順非依存)。I06 と移行表を「失敗の構造化 → 対応表で復元 → 文字列化」に変えた (初版は理由文字列の置換を認め、内部 ID を公開していた)。I04・I05 を上記に合わせた。ADR のファイル名を `0001-id-policy.md` から `0011-id-policy.md` に変えた (依頼者の指示。§8)。第 2 回のレビューで、移行表の応答欠落の例を実測 (P5、利用者の辺 2 本、別名 `V2#1~1`) と想定 (3 本、別名 `V2#1~2`) に分け、I06 と §6 の 11 への引き継ぎを「仮想要素を AUTO の検証に含めるか」「診断として公開するか」(11) と「公開するときの復元」(10 で確定) に整理した。
- 対象　`develop`。基準は 09c 完了の `1731b3e` (着手時の HEAD。計画の起点 `3bdcbe9` からの差分は 09c の 4 コミット `e83fe58`、`0bfd923`、`59ce71c`、`1731b3e` で、`ViaCandidateA`・`ViaMixedSpikeTest`・`engine/README.md`・09b 結果書)。計画は [10-id-policy.md](10-id-policy.md)
- 範囲　調査と ADR の作成まで。変更したのは `docs/adr/0011-id-policy.md` (新設)、本書、`engine/README.md` の参照箇所。`engine/src/main`、`engine/src/test`、`pom.xml`、入力データ (examples・works・schemas) は変わっていない (`git diff --stat -- engine/src engine/pom.xml examples works schemas lib` が空)。調査に使った一時試験 (§7 の P1〜P6) は出力を記録して削除した
- 環境　Linux 6.18.58.1-microsoft-standard-WSL2 x86_64、AMD Ryzen 7 5700X、OpenJDK 21.0.2 (GraalVM CE 21.0.2+13.1)、Maven 3.9.9、ELK 0.12.2 (同梱の libavoid-server v0.3.1 Linux 版)。09a〜09c と同じ
- 成果物　[ADR-0011](../adr/0011-id-policy.md)、本書 (現状調査 §1、選択肢の比較 §2、移行表 §4、12 の受入試験表 §5、11・12 が担う箇所 §6、調査のコマンドと結果 §7、未検証 §8)

## 判断

計画の 3 作業 (10-1 現状を調べる、10-2 選択肢と採用理由を残す、10-3 ADR に契約を書く) を実施し、ADR-0011 を採択した。本番コード・依存・入力データの変更はない。基準の `mvn -f engine/pom.xml clean verify` は **379 件、失敗 0、エラー 0、スキップ 0** (09c と同じ)。

| 論点 | 計画の第一候補 | 採用した案 | 根拠 (抜粋) |
|---|---|---|---|
| 公開 ID の名前空間 | 図形・Obstacle の診断 ID・AUTO・VIA・FIXED の辺 ID を全体一意にする | **図形と辺の 2 つの名前空間 (互いに独立)。現行の `RoutingRequest` と同じ受理範囲** | ELK は `identifier` を server に送らず (§1.4)、PDK の照合は `Map<EdgeId, ElkEdge>` と `GeometrySnapshot` (ノードのみ) なので、図形と辺の同名が技術的な問題を起こす箇所がない。型 (`RoutingShape` と `RouteRequest`/`FixedRoute`) と一致する。破壊的変更と移行がない |
| ユーザー指定 ID | 意味のある文字列を保持し、`__pdk_` を内部用に予約 | **意味のある文字列を保持し、予約語を設けない** | 09b-4 の発行器が利用者の ID を予約して衝突する内部 ID だけを別名にするので、予約語が不要。予約語は以前有効だった入力の拒否になる。`__pdk_` の既存利用は 0 件 |
| 自動発行 | 種別 + 決定的連番 (`node-001`) | **今回は決めない (将来の diagram・application の事項)。内部 ID は元の鍵から導く希望名を採用** | routing は利用者向け ID を発行しない。連番は挿入でずれ、UUID v4 は永続化しないと再現せず、名前ベース UUID は可読性がない (§2) |
| 一時 ID | `__pdk_via_node_001` 等を要求単位で発行 | **元の辺 ID から導く希望名 + 決定的な別名 (09b-4 の方式)** | 元の鍵だけで決まり、生成物同士は同じ名前空間で希望名が一致しないので、反復・並列・再探索・入力順変更で同じ対応表になる (決定6)。連番は走査順に依存する。UUID は可読性がなく、衝突検査・対応表は同じく必要 |
| 内部 ID を失敗理由から戻す方法 | (初版) 理由文字列の部分一致を対応表の値で置換 | **失敗を構造化して持ち (対象を型付きの `EdgeId` / `NodeId` で)、VIA 層が対応表で復元してから文字列化** | 置換は内部 ID を一度公開するうえ、`V2`、`V2#1`、`V2#1~1` を利用者がすべて定義しているときに文字列から ID の境界を復元できない。構造化すれば曖昧さがなく、文字列化は最後の 1 箇所になる。公開 API の `reason` は文字列のままでよい (決定7) |

09c C08 の契約差 (図形と辺が同名の場合に現行 `RoutingRequest` は受理し試作 `plan` は拒否する) は、**試作の方を現行に合わせる**ことで解消する。12 で `ViaCandidateA.plan` の予約集合を図形用と辺用に分ける。全体一意制約と予約語は導入しない。

## 1. 10-1　現状を調べる

### 1.1 ID がどこで発行・検証・変換・復元されるか (`1731b3e`)

| 対象 | 発行 | 宣言の検査 (null・空白・重複) | ELK への変換 (`ElkGraphMapper.toElk`) | 復元・照合 |
|---|---|---|---|---|
| Node ID (`NodeId`) | 利用者 (application) が `Node(NodeId, Rect, margin)` で宣言 | `NodeId` のコンストラクターが `Identifiers.requireNonBlank` (null は NPE、`isBlank()` は IAE)。`RoutingRequest` と `validation.FixedRouteValidator.Request` が `diagnosticId()` の重複を IAE (`duplicate shape id: X`) | `ElkNode.setIdentifier(diagnosticId())`。server には整数 ID (§1.4) | `GeometrySnapshot.of` がノードの `identifier` を鍵に配線前後の位置を比較 (文言「ノード A の位置・寸法が変わった」)。`EndpointValidator` の理由と `RouteConstraints.Violations.crossedIds` に `diagnosticId()` が出る |
| Obstacle ID (`String id`) | 利用者が `Obstacle(id, Rect, margin)` で宣言 | `Obstacle` のコンストラクター (`requireNonBlank`)。図形どうしの重複は Node と同じ集合 | 同上 (`ElkNode`) | 同上。参照先になったとき `NOT_CONNECTABLE` 相当の理由「要素 X は接続点を持てない要素 (接続できない禁止領域) を指している」 |
| 辺 ID (AUTO、`EdgeId`) | 利用者が `RouteRequest(EdgeId, source, target)` で宣言 | `EdgeId` のコンストラクター (`requireNonBlank`)。`RoutingRequest` が `edges` 内の重複 (`duplicate edge id in edges: X`)、`fixedRoutes` との重複 (`edge id used both in edges and fixedRoutes: X`) を IAE | `ElkEdge.setIdentifier(value())`。`Mapped.edges: Map<EdgeId, ElkEdge>` (入力順) | `LibavoidEdgeRouter` が `mapped.edges().get(edge.edgeId())` で ELK エッジを引き、`RouteResult.Routed(EdgeId, Polyline)` を入力順で組む。理由文言「エッジ X の経路に…」「応答にエッジ X の経路がない」 |
| 辺 ID (FIXED) | 利用者が `FixedRoute(EdgeId, Polyline)` で宣言 | `EdgeId`。`fixedRoutes` 内の重複 (`duplicate edge id in fixedRoutes: X`)、`edges` との重複 | **ELK に渡さない** (ADR-0003 決定7) | `RoutingResult` には含めない。`validation.FixedRouteValidator` は `FixedEdge.edgeId()` で `EdgeValidation` と `Diagnostic` を対応付け、`Result.diagnosticsFor(EdgeId)` は索引 |
| 辺 ID (VIA、試作のみ) | 利用者が `ViaEdge(EdgeId, source, target, viaPoints)` で宣言 | 試作 `plan`: `IdIssuer.reserve` の戻り値が false なら IAE (`duplicate edge id in inputs: X`) | 区間に分割。各区間は `RouteRequest(segmentId, …)` として AUTO と同じ経路で ELK へ | `Plan.segmentIds: Map<SegmentKey(元の辺 ID, k), EdgeId>` と `RunResult.plan()`。`assemble` が元の入力列をたどって `ItemResult` を組む |
| 端点参照 (`Endpoint.nodeId`) | 利用者が `RouteRequest` / `ViaEdge` / `FixedEnd` で指定 | AUTO: `EndpointValidator.validate` (routing、辺単位の `INVALID_ENDPOINT`)。FIXED: `FixedEndChecker` (validation、`FIXED_END_UNRESOLVED` / `FIXED_END_NOT_CONNECTABLE`)。試作: `plan` の `endpointProblem` が元の図形だけの索引で `EndpointProblem {UNDEFINED, NOT_CONNECTABLE, OFF_EDGE}` に分ける | `portFor`: `nodesById.get(nodeId)` → `ElkPort` (同じ `Endpoint` は 1 つのポートを共有)。ポートに `identifier` はない | 理由文言に `nodeId.value()`。参照は宣言ではなく、複数の辺が同じ Node を参照するのは正常 |
| ポート (`ElkPort`) | `ElkGraphMapper.portFor` が `Endpoint` ごとに 1 つ | — | `ElkPort` (`identifier` なし、寸法 0、`PORT_SIDE`)。server には整数 ID | `readRoute` はエッジの最初のセクションから点列を読む。ポート ID は戻さない |
| 区間 ID (`EdgeId`、内部) | 試作 `IdIssuer.issue("{元の辺 ID}#{k}")` | 予約集合との衝突 → `~n` の別名 (`renamed` に記録) | `RouteRequest(segmentId, …)` → `ElkEdge` | `Plan.segmentIds`。`Segment.label()` は「元の辺#区間」(別名なら「元の辺#区間 → 内部 ID」)。試作 `readRawRoutes` はエッジの `identifier` を鍵に生の経路を記録 |
| 仮想要素 ID (`NodeId`、内部) | 試作 `IdIssuer.issue("__via__{元の辺 ID}#{i}")` | 同上 | `Node(dummyNodeId, body, margin)` → `ElkNode` | `Plan.dummyIds: Map<DummyKey(元の辺 ID, i), NodeId>`。公開する結果からは除外 |
| 図 ID (`diagramId`) | 利用者 | `Diagnostic`、`FixedRouteValidator.Request`/`Result` の `requireNonBlank` | ELK には無関係 | `Diagnostic.display()`「図 D1 の辺 F1 が…」 |

文字列の比較はすべて `String.equals` (record の等価、`HashSet<EdgeId>`、`HashSet<String>`、`LinkedHashMap<NodeId, Node>`、`ElkGraphMapper` の `identifiers: HashSet<String>`)。大文字小文字の正規化、Unicode 正規化、trimming はどこにもない。未実装の DSL (YAML/JSON)・永続化・`process`/`registry`/`diagram` の ID は将来事項とする (`schemas/` は空)。

### 1.2 実在する定義例とテストでの扱い

- **D2 の例・エンジンの fixtures の ID。** `examples/*.d2` は `UC-01008`、`BUC-01001`、`BUC-01001.d`、`UC-03001.top`、`UC-03001.left`、`UC-03001.desc` (D2 のキー。`-`、`.`、`_`、数字、大文字)。エンジンは `A`、`B`、`C`、`F1`〜`F4`、`GTW-001002.label`、`GTW-001002.wall`、`TSK-001017`、`L`、`R`、`T`、`U`。arch ADR の実装イメージは `UC-01008-detail` (図)、`FLOW-001` (辺)、`TSK-001017` (タスク)。`#`、`~`、`__via__`、`__pdk_`、空白、日本語は利用者の ID には現れない。
- **予約候補の既存利用。** `__pdk_` は `engine/src`、`examples/`、`lib/`、`works/`、`schemas/`、`.opencode/skills/` に 0 件 (計画書 `10-id-policy.md` のみ)。`__via__` は試作の内部 ID (`dummyNodeId`) と、それを衝突させる試験 (B12、B13、C01〜C05) だけ。`#` は試作の区間 ID と C05 (c)。`~` は試作の別名接尾辞。UUID を使う箇所は本番・試作ともにない (試作の説明文言「UUID …には依存しない」のみ)。
- **空白・大文字小文字・区切り文字を扱う既存の試験。** `RoutingRequestTest`「空白のIDとnullを拒否する」は `EdgeId(" ")`、`NodeId("")`、`Obstacle("")` の IAE と null の NPE を固定。前後に空白を含む ID、NBSP、ZWSP、大文字小文字だけが違う ID を扱う試験はない。「同じIDでも発生箇所が異なれば報告も異なる」は 3 種の文言を固定。「ノードと禁止領域で同じIDを拒否する」は図形どうしの重複を固定。`ElkGraphMapperTest` は `identifier` が `diagnosticId()` / `EdgeId.value()` と一致することを固定。図形と辺が同名の入力を受理として固定する試験は現行にはない (C08 は挙動の記録)。
- **試作の ID 関連の試験 (変更しないもの・12 で変わるもの)。** B11〜B14 (別名・対応表)、C01〜C04 (未定義参照の拒否)、C05 (予約と再採番)、C06 (同一ノードを共有する正常辺)、C07 (全件拒否とグラフ障害)、「元の入力のIDの重複は入力契約で拒否する」(同種の重複 7 条件) は本決定でも同じ期待値。C08 (異種同名 6 条件で現行と試作に差がある) だけが 12 で「差 0」に変わる (§4)。

### 1.3 受理できることと、ELK への送信・応答照合 (実プロセス)

計画 §2 の「入力モデルで受理できることと、ELK への送信・応答照合が成立することを分けて確認する」に対応する。入力と出力は一時試験 `IdPolicyProbeTest` (§7) による。

| ID | 条件 | 入力モデル (`RoutingRequest` 等) | ELK グラフ (`ElkGraphMapper.toElk`) | 実プロセス (`LibavoidEdgeRouter.route()`) |
|---|---|---|---|---|
| P1-a | Node `A`・Node `B`、AUTO 辺 `A` (A の EAST → B の WEST) | 受理 | ノード `[A, B]`、エッジ `[A]`。`Mapped.edges` の鍵 `[A]`。`GeometrySnapshot` のノードの鍵 `[A, B]` | `Completed [A=Routed]` |
| P1-b | Obstacle `X` + AUTO 辺 `X` | 受理 | (同上) | `Completed [X=Routed]` |
| P1-c | Node `A`・Node `B`、FIXED `A`、AUTO 辺 `B` | 受理 | FIXED は渡さない | `Completed [B=Routed]` |
| P2 | 9 ノード `N#1`、`N#1~1`、`__via__V2#0`、`__pdk_node`、`申請`、`a b`、`A`、`a`、NBSP (U+00A0)。8 辺 `E#1`、`__pdk_edge`、`__via__E#0`、`承認`、`F~1`、`x y`、`a`、`A` | 受理 (`A` と `a` はノードでも辺でも別の ID) | — | `Completed`。8 辺とも `Routed`。結果の ID は入力と同じ文字列で同じ順序 `[E#1, __pdk_edge, __via__E#0, 承認, F~1, x y, a, A]` |
| P6-a | Node `__pdk_target` を宣言、辺 `__pdk_e1` が参照 | 受理 | — | `__pdk_e1=Routed` |
| P6-b | Obstacle `__pdk_obs` を宣言、辺 `e2` が参照 | 受理 (参照は宣言の検査にかからない) | — | `e2=Failed(INVALID_ENDPOINT: 接続先: 要素 __pdk_obs は接続点を持てない要素 (接続できない禁止領域) を指している)` |
| P6-c | 未定義 `__pdk_missing` への参照 (辺 `e3`) | 受理 | — | `e3=Failed(INVALID_ENDPOINT: 接続先: ノード __pdk_missing が接続可能な図形にない)` |

コンストラクターの受理範囲 (P2、プロセスなし)。

| 文字列 | `NodeId` | `EdgeId` | 備考 |
|---|---|---|---|
| `""` | 拒否 (IAE) | 拒否 | `isBlank()` |
| `" "`、タブ、U+3000 | 拒否 | 拒否 | `Character.isWhitespace` が true |
| NBSP (U+00A0) のみ | **受理** | **受理** | `isBlank()` は false。見た目は空白 |
| ZWSP (U+200B) のみ | **受理** | **受理** | 同上 |
| `" A"`、`"A "` | **受理** | **受理** | 前後の空白は除去しない。`"A"` とは別の ID |
| `"#"`、`"~"`、`"__pdk_"`、`"__via__"` | 受理 | 受理 | 予約語はない |

### 1.4 ELK 0.12.2 が `identifier` をどう扱うか (`javap` による確認)

対象は `~/.m2/repository/org/eclipse/elk/org.eclipse.elk.alg.libavoid/0.12.2/org.eclipse.elk.alg.libavoid-0.12.2.jar` (sha1 `4bc87d17a561ae249495831cbedaab5d087e04dd`) と `org.eclipse.elk.graph-0.12.2.jar`。ソース JAR はなく、バイトコードから読んだ。

- `LibavoidServerCommunicator` のフィールドは `BiMap<Integer, ElkNode> nodeIdMap`、`BiMap<Integer, ElkPort> portIdMap`、`BiMap<Integer, ElkEdge> edgeIdMap`、`int nodeIdCounter`、`portIdCounter`、`edgeIdCounter`。`javap -c -p` の出力に `getIdentifier` / `setIdentifier` の呼び出しは **0 件**。
- `transformEdge(ElkEdge)` は `edgeIdMap.put(Integer.valueOf(edgeIdCounter), edge)` で始まり、始点・終点のノードとポートを `nodeIdMap.inverse().get(node)`、`portIdMap.inverse().get(port)` で整数に変換する。`transformNode(ElkNode, double, double)` は `libavoidNode(node, nodeIdCounter, x, y, w, h, in, out)` を呼び、ポートごとに `libavoidPort(port, portIdCounter, nodeIdCounter, node)` で `portIdCounter` を増やす。
- `readLayoutInformation` は `LibavoidServer.readOutputData()` が返す `Map` (鍵はテキスト) を `StringTokenizer` で座標に parse し、`applyLayout` が `edgeIdMap` で ELK エッジに戻す。プロトコルの文字列定数は `GRAPH`、`GRAPHEND`、`EDGE`、`EDGEP`、`PEDGE`、`PEDGEP`、`[CHUNK]`、`DEBUG\n`。
- `ElkGraphElement.getIdentifier()` / `setIdentifier(String)` は EString の属性で、`ElkGraphUtil` に `identifier` 関連のメソッドはない (検証・検索ともにない)。

**結論。** PDK が `ElkGraphMapper` で設定する `identifier` は JVM 内の EMF グラフに残るだけで、libavoid-server に送るテキストには現れない。server との送受信は整数 ID で、ELK が `BiMap` で Elk オブジェクトに戻す。PDK はさらに `Map<EdgeId, ElkEdge>` で自分の `EdgeId` に戻す。したがって「ELK への送信・応答照合が成立するための ID 文字列の条件」は**なく**、文字列の制約は PDK 自身の `requireNonBlank` と重複検査だけである。これは ELK 0.12.2 の実装から読んだ事実で、ELK の仕様として保証されたものではない (版を上げたら再確認する)。

### 1.5 生成物どうしの取り合いと入力順 (P3、P5)

| ID | 入力 | 実測 |
|---|---|---|
| P3-1 | VIA `F` (必須点 (250,110))、VIA `__via__F` (必須点 (250,140))。入力順 `[F, __via__F]` | `segmentIds=[F#0→F#0, F#1→F#1, __via__F#0→__via__F#0~1, __via__F#1→__via__F#1]`、`dummyIds=[F#0→__via__F#0, __via__F#0→__via____via__F#0]`、`renamed=[区間 __via__F#0 → __via__F#0~1]`。`plan` を 10 回 → 対応表 1 種類。`results=F:OK __via__F:OK`。要求 `shapes=[A, B, __via__F#0, __via____via__F#0] edges=[F#0, F#1, __via__F#0~1, __via__F#1]` |
| P3-2 | 同じ入力を逆順 `[__via__F, F]` | `segmentIds=[__via__F#0→__via__F#0, __via__F#1→__via__F#1, F#0→F#0, F#1→F#1]`、`dummyIds=[__via__F#0→__via____via__F#0, F#0→__via__F#0~1]`、`renamed=[仮想要素 __via__F#0 → __via__F#0~1]`。`plan` を 10 回 → 1 種類。`results=__via__F:OK F:OK` |
| P3-3 | P3-1 の入力で `plan` を 64 並列 | 対応表 1 種類 |
| P5 | VIA `V2`、AUTO `V2#1` (区間 `V2#1` が `V2#1~1` に別名)。decorator で `V2#1~1` のセクションを捨てる | `segmentIds=[V2#0→V2#0, V2#1→V2#1~1]`、`renamed=[区間 V2#1 → V2#1~1]`。`graphResult=Failed(PROTOCOL_ERROR: 応答にエッジ V2#1~1 の経路がない)`。`results=[]`、`viaEdges=[V2:GRAPH_FAILED]` |

P3 の取り合いは、辺 `__via__F` の区間 0 の希望名 `__via__F#0` と辺 `F` の仮想要素 0 の希望名 `__via__F#0` が同じ文字列になることから起きる。試作 `IdIssuer` は図形と辺を 1 つの集合で予約するため、どちらが別名になるかは入力順で決まり、対応表は異なった。結果 (`results` の ID・成否) は両順で同じで、取り合いがあっても結果が対応表を経由していることが分かる。

**訂正 (レビュー)。** この取り合いは試作の実装に起因し、ADR-0011 決定1 のとおり図形と辺の予約集合を分けた本実装では起きない。区間 `__via__F#0` は辺の名前空間、仮想要素 `__via__F#0` は図形の名前空間に属し、両方とも希望名をそのまま使える。さらに現行の生成規則では、希望名は「元の辺 ID + `#` + `#` を含まない番号」で、最後の `#` が一意の区切りになる。元の辺 ID が一意 (決定1) なので、同じ名前空間で別の生成物が同じ希望名を持つことはない。別名 `{希望名}~{n}` も希望名とも別の別名とも一致しない。したがって本実装では、(1) 生成物と利用者の ID (宣言または参照) の衝突だけが起き、(2) 図形と辺の生成物は同名でも構わず、(3) 内部 ID の割り当ては入力順に依存せず、(4) 希望名によるソートは不要である。P3 は試作の証跡として残す。初版が取り合いを本実装でも起きる事象として扱い、発行順の並べ替えを 12 の選択肢に挙げていたのは誤りで、取り下げた。

配線結果の点列まで入力順変更後に一致するかは、ID の方針とは別の検証事項である (libavoid の経路はグラフへの辺の追加順に依存し得る。09b B06〜B08、09c C09 は限られた入力順で一致を確認している)。§8 に残す。

P5 は 09b §7 の「ルーターがグラフ単位の失敗の理由に内部 ID を書く」の実測である。ルーターは理由を「応答にエッジ 」+ `edge.edgeId().value()` の文字列で組み立てるので、VIA 層が文字列を受け取った時点ではどの部分が ID か、それが区間か利用者の辺かは分からない (利用者が `V2#1~1` を辺として定義していれば同じ文字列になる)。ADR-0011 決定7 は、失敗の対象を型付きの値で持ち、対応表で復元してから文字列化することを要求し、12 で実装する (I06)。

## 2. 10-2　選択肢と採用理由

比較表は ADR-0011「理由と根拠」に同じものがある (優先順位の番号を添えた)。ここでは判断の要点だけを記す。

- **名前空間の単位と一意性の対象。** グラフ (1 回の `RoutingRequest`) ごとに、図形 (`Node` と `Obstacle`、`diagnosticId()`) が 1 つの名前空間、辺 (AUTO・VIA・FIXED の `EdgeId`) がもう 1 つの名前空間。両者は独立。ADR-0006 決定1 の「1 つの名前空間」は図形の内部の話で、本決定はそれを変えず、辺が別であることを明示した。
- **全体一意 (計画の第一候補) を推らなかった理由。** 技術的な必然がない (§1.4)。型と業務モデル (arch §2.4 の `NodeId` と `SequenceFlow(String id, …)`) が既に分かれている。現行の受理範囲を狭める破壊的変更になり、便益は「規則が 1 つ」だけ。SVG の `id` 一意性などの将来の要件は render の接頭辞で解決できる (未決定・検証事項)。
- **予約語 (計画の第一候補) を採らなかった理由。** 09b-4 の発行器は利用者の ID を予約して内部 ID を別名にするので、予約語は不要。予約語は `__pdk_` 始まりの入力を拒否する破壊的変更。既存利用は 0 件で、予約する便益もない。
- ** UUID 系を採らなかった理由。** どの UUID でも、生成 ID と利用者の ID の衝突検査・元 ID への対応表・参照の実在検査は必要 (計画 §3 のとおり)。可読性がなく (デバッグ記録で元の辺が分からない)、v4 は永続化しないと再現しない。内部 ID は元の鍵から導く希望名で、反復・並列・再探索・入力順変更で同じ対応表になる (決定6)。
- ** 連番 (要求単位の `__pdk_via_node_001`) を採らなかった理由。** 走査順に依存し、入力順を変えると番号がずれる。計画 §4.3 の「集合の走査順や共有カウンタには依存しない」に反する。
- ** 失敗の理由から内部 ID を戻す方法を構造化にした理由 (レビュー)。** 初版は理由文字列の部分一致を対応表の値で置換する案で、移行例に「V2#1 → V2#1~1」と内部 ID を残していた。任意の文字列を ID に許す以上、利用者が `V2`、`V2#1`、`V2#1~1` をすべて辺として定義しているとき、自由記述の文字列から ID の境界と種類は確実に復元できない。ルーターが失敗の対象を型付きの `EdgeId` / `NodeId` で持ち、VIA 層が対応表で `(元の辺 ID, 区間番号)` に戻してから文字列化すれば曖昧さがなく、文字列化は最後の 1 箇所に集まる。公開 API の `reason` は文字列のままでよく、構造化は routing の内部に留まる。理由の文言は「応答に辺「V2」の区間 1 の経路がない」のように、元の ID を区切り記号で囲み番号を別の語として書く。
- ** 利用者向けの自動採番は今回決めない。** routing は利用者向け ID を発行しない。diagram・application が採番するときの比較 (連番・UUID v4・名前ベース UUID・乱数) は ADR の表に残した。本書の実装範囲 (12 の `IdIssuer` の移動と予約の分離) とは区別する。ID 管理の責務は層ごとに分ける (registry は業務定義の永続 ID、process は出現 ID、diagram は図上の要素 ID、routing は配線用の一時 ID、render は出力形式専用 ID)。本書は routing の一時 ID だけを決め、他の層を拘束しない。

## 3. 10-3　ADR に書いた契約 (ADR-0011 の決定と対応)

| 計画 §4 | ADR の決定 | 要点 |
|---|---|---|
| 1 文字列の比較規則、未指定・空・重複・予約語、検査する層、例外／個別診断／全体失敗の境界、参照と宣言の区別、FIXED を辺 ID の検査に含める | 決定2、3、4、5 | `String.equals`。null は NPE、空・空白のみは IAE、宣言の重複は `RoutingRequest` の構築時の IAE (現行の 4 種の文言)。予約語なし。参照の不成立は辺単位の `INVALID_ENDPOINT`。FIXED は辺 ID の検査対象。参照は宣言と区別し、予約は冪等 |
| 2 先に全宣言・全参照を収集し拒否辺も予約、重複検査と予約集合を分ける、予約は冪等、仮想ノードの前に元の Node に解決 | 決定5、6 (a) | 図形用の集合に宣言された図形 ID と全端点参照 ID、辺用の集合に AUTO・VIA・FIXED の辺 ID (拒否する辺も含む) を最初に予約。宣言は重複すれば例外、参照は戻り値を見ない。端点は元の図形だけの索引で解決してから仮想ノードを加える (09c-1) |
| 3 発行順、カウンタの範囲・初期化、欠番・桁あふれ・衝突時の再試行、並行要求の独立性、再探索、入力順変更後の同一性、走査順・共有カウンタ非依存 | 決定6 | 予約 → 入力順の発行 (辺ごとに必須点順、区間順)。`~n` は `希望名~n` が未予約の最小の正整数。`Integer.MAX_VALUE` で空きがなければ `IllegalStateException` (12 で加える)。生成物同士は同じ名前空間で希望名が一致しないので、別名は生成物の希望名と利用者 ID の集合だけから決まり、発行順・入力順・走査順・ハッシュ・共有カウンタ・乱数・UUID 非依存。入力順を変えても対応表は同じ。発行器は plan ごと。再探索は毎回同じ対応表。ソートは不要 (§1.5 の訂正) |
| 4 内部 ID と元の辺 ID・区間番号・必須点番号を対応表で変換、文字列分解・プレフィックスで判定しない、全体失敗理由にも適用 | 決定6、7 | `SegmentKey` / `DummyKey` のみで復元。ルーターは失敗の対象を型付きの `EdgeId` / `NodeId` で持ち、理由文字列に内部 ID を埋め込まない。VIA 層が対応表の逆引きで `(元の辺 ID, 区間番号 / 必須点番号)` に戻してから、1 箇所で文字列化する (「応答に辺「V2」の区間 1 の経路がない」)。文字列からの復元 (部分一致の置換、`#` での分割、プレフィックス判定) はしない。対象は `RoutingResult.Failed.reason`、`RouteResult.Failed.reason` (`crossedIds` を含む)、`GeometrySnapshot` の文言、診断、ログ。別名は公開しない |
| 5 旧入力の移行例 (Node `A` と Edge `A`、`__pdk_` 始まり)、参照の追従、互換期間、旧 ID での診断、破壊的変更の案内先、黙って改名しない | 移行費用 | 4 件 (§4)。破壊的変更なし、互換期間なし、利用者 ID の改名なし。診断は元の ID で「ノード A」「エッジ A」と種類を添える。案内先は ADR と `engine/README.md` |

計画の「ADR の契約」に対する未確定の点は ADR の未決定・検証事項に残した (NBSP・ZWSP のみの ID を拒否するか、配線結果の点列の入力順への依存、利用者向けの自動採番と層ごとの責務、SVG の `id`、DSL での正規化、公開 API に構造化した失敗を加えるか、`GeometrySnapshot` の鍵、`toElk` の二重の重複検査)。

## 4. 移行表 (旧入力 → 本決定後)

破壊的変更はない。利用者の入力を改名する必要はなく、互換期間は設けない。

| # | 旧入力 | 現行 `1731b3e` | 本決定後 (12) | 参照の追従 | 旧 ID での診断 |
|---|---|---|---|---|---|
| 1 | Node `A` と AUTO 辺 `A` | `RoutingRequest` 受理。ルーター `Completed [A=Routed]` (P1-a)。試作 `plan` は拒否 `duplicate edge id in inputs: A` (C08) | 受理。AUTO は `Completed [A=Routed]`。VIA `A` なら `results=[A:OK]`、要求 `shapes=[A, B, __via__A#0] edges=[A#0, A#1]` | なし。辺 `A` の端点の Node `A` への参照は正常 (予約は冪等) | 「エッジ A」は辺、「ノード A」は図形 (現行の文言) |
| 2 | Node `__pdk_target` を宣言、辺 `__pdk_e1` が参照 | 受理、`Routed` (P6-a) | 同じ | なし | 予約語の案では拒否になるところ。本決定ではそのまま |
| 3 | Node `__via__V2#0` (利用者) と VIA `V2` | 仮想要素 `__via__V2#0~1`、`renamed=[仮想要素 __via__V2#0 → __via__V2#0~1]`、`results=[V2:OK]` (B12) | 同じ (決定6) | 利用者のノード ID は不変。`dummyIds[V2#0] = __via__V2#0~1` | 別名は理由に出さない。仮想要素が理由の対象になるときは「辺「V2」の必須点 0」(決定7) |
| 4 (実測) | VIA `V2` と AUTO `V2#1` (利用者の辺はこの 2 本だけ)。区間 `V2#1` の応答欠落 | `Failed(PROTOCOL_ERROR: 応答にエッジ V2#1~1 の経路がない)` (P5。区間の希望名 `V2#1` は AUTO の辺 ID と衝突するので `V2#1~1` に別名) | ルーターは `(PROTOCOL_ERROR, edge = 内部 ID V2#1~1)` を返す。VIA 層が対応表で `SegmentKey(V2, 1)` に戻し、文字列化して `Failed(PROTOCOL_ERROR: 応答に辺「V2」の区間 1 の経路がない)`。分類は同じ | なし | 内部 ID `V2#1~1` も、別名があったことも出さない |
| 5 (想定・未実測) | VIA `V2`、AUTO `V2#1`、AUTO `V2#1~1` (利用者が 3 本とも定義)。区間 `V2#1` の応答欠落 | 採番は決定6 により `V2#1` (使用済み) → `V2#1~1` (使用済み) → `V2#1~2`。現行の試作も利用者の ID を予約するので同じ `V2#1~2` になり、理由は `応答にエッジ V2#1~2 の経路がない` になるはず (コードからの推定。実測は行 4 の 2 本のみ) | ルーターは `(PROTOCOL_ERROR, edge = 内部 ID V2#1~2)` を返す。VIA 層が対応表で `SegmentKey(V2, 1)` に戻し、行 4 と同じ `応答に辺「V2」の区間 1 の経路がない` | なし | 同じ理由になる。利用者の辺 `V2#1~1` が欠落した場合は内部 ID が `V2#1~1` のまま (対応表にない) なので `応答に辺「V2#1~1」の経路がない` になる。どちらも対応表を引いてから文字列化するので、`V2#1~1` という文字列が利用者の辺かどうかを文言から推測する必要がない |

C08 の 11 条件の行き先 (09c 結果書 §2.1 の表)。

| 条件 | 現行 `RoutingRequest` | 試作 `plan` (1731b3e) | 12 の期待値 |
|---|---|---|---|
| Node `A` + AUTO 辺 `A` | 受理 | 拒否 | **受理** (差をなくす) |
| Obstacle `X` + AUTO 辺 `X` | 受理 | 拒否 | **受理** |
| Node `A` + FIXED `A` | 受理 | 拒否 | **受理** |
| Node `A` + VIA 辺 `A` | (VIA なし) | 拒否 | **受理** |
| VIA `V2` が 2 本 | (VIA なし) | 拒否 | 拒否のまま (同種) |
| VIA `V2` + FIXED `V2` | (VIA なし) | 拒否 | 拒否のまま (同種) |
| Node `A` + Obstacle `A` | 拒否 `duplicate shape id: A` | 拒否 | 拒否のまま |
| AUTO 辺 `F1` が 2 本 | 拒否 `duplicate edge id in edges: F1` | 拒否 `duplicate edge id in inputs: F1` | 拒否のまま。文言は 12 で本番の辺一覧の名前に合わせる |
| FIXED `F4` が 2 本 | 拒否 `duplicate edge id in fixedRoutes: F4` | 拒否 | 拒否のまま |
| AUTO 辺 `F1` + FIXED `F1` | 拒否 `edge id used both in edges and fixedRoutes: F1` | 拒否 | 拒否のまま |
| VIA `V2` + FIXED `F4` が 2 本 | 拒否 | 拒否 | 拒否のまま |

## 5. 12 に渡す受入試験

期待値は ADR-0011 の決定に合わせた確定値。「実測」の欄は今回の一時試験 (§7) と既存の試験で、本決定後の期待値と同じことが確認できたものである。

| ID | ケース | 期待値 (本決定) | 実測 (根拠) |
|---|---|---|---|
| I01 | Node と Obstacle が同名 | `RoutingRequest` の構築時に `IllegalArgumentException("duplicate shape id: A")`。起動前検査より前。`validation.FixedRouteValidator.Request` も同じ文言 | 既存 `RoutingRequestTest`「ノードと禁止領域で同じIDを拒否する」 |
| I01 | AUTO と FIXED が同名 | 構築時に `IllegalArgumentException("edge id used both in edges and fixedRoutes: F1")` | 既存「自動配線と固定経路の両方にあるエッジを拒否する」 |
| I01 | 拒否 VIA と AUTO が同名 (起動前検査で拒否される VIA `V3` と AUTO `V3`) | 構築時に `IllegalArgumentException`。文言は ID (`V3`) を含み、発生箇所 (辺) を示す。拒否辺も予約の対象なので、起動前検査の前に重複として例外になる | 既存「事前拒否される辺でも同じ ID は拒否」(試作)。文言 `duplicate edge id in inputs: V3` は 12 で本番に合わせる |
| I02 | Node と Edge が同名 (Node `A`、AUTO `A`) | 現行と同じ受理。`Completed [A=Routed]`。ELK グラフはノード `[A, B]`、エッジ `[A]`、`GeometrySnapshot` の鍵 `[A, B]`。VIA `A` なら `results=[A:OK]`、`shapes=[A, B, __via__A#0] edges=[A#0, A#1]`。試作の拒否はなくす | P1-a (現行ルーターで実測)。C08 の「Node A + AUTO 辺 A」「Obstacle X + AUTO 辺 X」「Node A + FIXED A」「Node A + VIA 辺 A」は差 0 にする |
| I03 | 予約語の宣言 (Node `__pdk_target`、Obstacle `__pdk_obs`、NBSP のみ、ZWSP のみ、`" A"`) | すべて受理 (予約語なし。`isBlank()` が false) | P2 の受理表、P6-a |
| I03 | 予約語の参照 (`__pdk_target` への参照、`__pdk_obs` への参照、未定義 `__pdk_missing` への参照) | Node なら `Routed`。Obstacle なら `INVALID_ENDPOINT`「要素 X は接続点を持てない要素 (接続できない禁止領域) を指している」。未定義なら `INVALID_ENDPOINT`「ノード X が接続可能な図形にない」 | P6-a、P6-b、P6-c |
| I03 | 旧 `__via__`、`#`、`~1` を含む ID (`N#1`、`N#1~1`、`__via__V2#0`、`E#1`、`__via__E#0`、`F~1`、`承認`、`a b`) | すべて受理・配線。結果の ID は入力と同じ文字列で同じ順序。`A` と `a` は別の ID | P2 |
| I03 | 生成物が利用者の ID と衝突 (Node `__via__V2#0` + VIA `V2`。VIA `V2` + AUTO `V2#0`) | 前者は仮想要素 `__via__V2#0~1`、`renamed=[仮想要素 __via__V2#0 → __via__V2#0~1]`、利用者の図形は不変。後者は区間 `V2#0~1`、`results=[V2:OK V2#0=Routed]` | B12、B11 |
| I04 | 連番候補が使用済み (図形 `__via__V2#0` と `__via__V2#0~1`、VIA `V2`) | 仮想要素 `__via__V2#0~2`。`renamed=[仮想要素 __via__V2#0 → __via__V2#0~2]` | B13 |
| I04 | 複数回衝突 (上と同じ。2 回目の候補 `~1` も予約済み) | `~2`。候補は `名前`、`~1`、`~2` の順で最初の空き | B13、C05 (b) |
| I04 | 複数辺が同じ Node を参照 (C06 の S1・S2、V12x の 119 辺) | 予約は冪等で拒否にならない。全辺が成功。`plan.endpointRejections` は空 | C06、C09 |
| I04 | 生成物どうしの希望名 (VIA `F` と VIA `__via__F`) | **本実装では取り合いは起きない。** 入力順 `[F, __via__F]` でも逆順でも `segmentIds=[F#0→F#0, F#1→F#1, __via__F#0→__via__F#0, __via__F#1→__via__F#1]`、`dummyIds=[F#0→__via__F#0, __via__F#0→__via____via__F#0]`、`renamed=[]`。区間 `__via__F#0` は辺の、仮想要素 `__via__F#0` は図形の名前空間 | 試作 (単一の予約集合) では入力順で別名が変わった (P3-1、P3-2)。証跡として残す。本実装では取り合いが起きないことを確認する試験に置き換える |
| I05 | 反復 (同一入力で `plan` を 10 回) | 対応表は 1 種類 | B13、P3-1、P3-2 |
| I05 | 並列 (64 並列で `plan`) | 対応表は 1 種類 | P3-3 |
| I05 | 入力順変更 | **対応表は同じ** (内部 ID の割り当ては入力順非依存。決定6)。公開する結果 (`results`) の ID・順序は入力順に従う。点列まで一致するかは ID の方針とは別の検証事項 (§8) | B06〜B08、C09 (限られた入力順で点列も一致)。試作の P3 は単一予約集合のため入力順で対応表が変わった |
| I05 | 再探索 (方向の再試行) | 毎回新しい発行器で同じ対応表。結果の ID は元の辺 | 実装後 (試作に再探索はない) |
| I06 | 未定義参照 (AUTO / VIA × 始点 / 終点) | その辺だけ `INVALID_ENDPOINT`。誤接続なし。VIA は区間なし、AUTO は `RouteResult.Failed` | C01〜C04 |
| I06 | 区間の応答欠落 (実測条件。VIA `V2` + AUTO `V2#1` の 2 本で、区間 `V2#1` が `V2#1~1` に別名) | ルーターはグラフ全体の失敗を `(PROTOCOL_ERROR, edge = 内部 ID V2#1~1)` として返す (理由文字列には内部 ID を書かない)。VIA 層が対応表で `SegmentKey(V2, 1)` に戻し、`RoutingResult.Failed(PROTOCOL_ERROR, "応答に辺「V2」の区間 1 の経路がない")` を返す。`results=[]`。理由に内部 ID (`V2#1~1`) も別名も現れない | 現行の試作は `Failed(PROTOCOL_ERROR: 応答にエッジ V2#1~1 の経路がない)` (P5)。ルーターの失敗の構造化と復元は 12 の実装 |
| I06 | 区間の応答欠落 (想定・未実測。VIA `V2`、AUTO `V2#1`、AUTO `V2#1~1` の 3 本)。決定6 により区間 `V2#1` の別名は `V2#1~1` (使用済み) を飛ばして `V2#1~2` | ルーターは `(PROTOCOL_ERROR, edge = 内部 ID V2#1~2)` を返す。VIA 層は実測条件と同じ `応答に辺「V2」の区間 1 の経路がない` を返す。利用者の辺 `V2#1~1` が欠落した場合は内部 ID が `V2#1~1` のまま (対応表にない) なので `応答に辺「V2#1~1」の経路がない`。現行の試作ではこの 2 つは同じ文言「応答にエッジ V2#1~1 の経路がない」になり得る (コードからの推定) | 未実測。現行の試作の採番 (利用者の ID を予約して `~2` になる) はコードからの推定。12 で試験にする |
| I06 | 辺単位の失敗に仮想要素の ID が現れる (AUTO 辺が仮想要素の禁止領域を通る等で `RouteValidator` の `crossedIds` に仮想要素が入る) | `RouteResult.Failed.reason` に仮想要素の内部 ID (`__via__…`) を出さない。仮想要素を診断の対象として公開するときは、対応表で `(元の辺 ID, 必須点番号)` に戻し「辺「V2」の必須点 0」のように書く (ADR 決定7 で確定。11 では再判断しない)。仮想要素を AUTO の制約検証に含めるか、診断として公開するかは 11 で決める | 未実測 (試作では AUTO の `routerRejection` の調査記録にのみ現れ、公開結果には影響していない)。11 で方針を決め、12 で確認 |

## 6. 11・12 が担う箇所

**11 (VIA 設計) が決めること。** VIA の辺を `RoutingRequest.edges` に加えるか別のリストにするか。どちらでも、辺 ID の名前空間は AUTO・VIA・FIXED で 1 つ (ADR 決定1)、宣言の重複は要求の構築時の例外 (決定3)、FIXED も検査対象。試作の文言 `duplicate edge id in inputs` は本番の辺一覧の名前に合わせる。`ItemResult` / `EndpointProblem` / `INVALID_ENDPOINT` の公開する形は 09c §7 の引き継ぎどおり。**ルーターの失敗を構造化して VIA 層で復元する経路 (ADR 決定7)。** グラフ全体の失敗 `(kind, Optional<EdgeId>, Optional<NodeId>, detail)` と辺単位の失敗 `(kind, EdgeId, 種別ごとのデータ, 図形 ID の一覧)` を、ルーターのパッケージ私有の戻り値にするか、`route()` の別の内部入口にするか。公開 API (`RoutingResult.Failed(kind, reason)`) に構造化した失敗を加えるかもここで決める。**仮想要素の診断について 11 が決めること** は、(1) AUTO の制約検証に仮想要素を含めるか、(2) 仮想要素を診断の対象として公開するか、の 2 つである。(2) で公開するときに対応表で `(元の辺 ID, 必須点番号)` へ戻してから文字列化することは ADR 決定7 で確定済みで、11 では再判断しない。

**12 (本実装) が担う箇所。**

1. `IdIssuer` を本番の `routing` に移し、予約集合を図形用 (宣言された図形 ID + 端点参照 + 仮想要素) と辺用 (AUTO・VIA・FIXED の辺 ID + 区間) に分ける。宣言は重複すれば例外、参照は冪等と、2 つの操作を明示する (ADR 決定5・6)。生成物同士が同じ名前空間で希望名が一致しないことは試験で固定する (I04)。
2. 桁あふれの検査 (`~n` の n が `Integer.MAX_VALUE` で空きがなければ `IllegalStateException`)。別名の番号は「最小の未使用正整数」。
3. ルーターの失敗を構造化する。対象を型付きの `EdgeId` / `NodeId` で持ち、理由文字列に内部 ID を埋め込まない (`LibavoidEdgeRouter` の「応答にエッジ …」「エッジ … の経路に有限でない座標」「エッジ … の経路が水平・垂直でない」「配線エンジンがノード … の位置・寸法を変更した」、`RouteValidator` の「経路が障害物の内部を通る: [図形 ID]" )。VIA 層が対応表の逆引きで `(元の辺 ID, 区間番号 / 必須点番号)` に戻し、最後に 1 箇所で文字列化する (ADR 決定7、I06)。文字列からの復元 (部分一致の置換、`#` での分割、プレフィックス判定) はしない。文言を変えた場合は `contains("F1")` など ID の部分一致で固定している既存の試験が成立することを確認する。
4. C08 の期待値を「差 6」から「差 0」に変え、I01〜I06 を試験にする。B11〜B14、C01〜C07、「元の入力のIDの重複は入力契約で拒否する」はそのまま。P3 の取り合いは「本実装では起きない」ことを確認する試験に置き換える。
5. `GeometrySnapshot` の鍵を `ElkNode` にするか (ADR の未決定)。

**将来の自動採番機能 (利用者向け ID の発行) は今回の実装範囲外。** routing は利用者向け ID を発行しない。ID 管理の責務は層ごとに分ける (registry は業務定義の永続 ID、process は出現 ID、diagram は図上の要素 ID、routing は配線用の一時 ID、render は出力形式専用 ID)。diagram・application が採番するときに ADR の比較表を使う。

## 7. 調査に使った SHA・コマンド・結果

リポジトリ直下で実行した。一時試験 `IdPolicyProbeTest` は `engine/src/test/java/io/github/tsuyoshioiwa/pdk/routing/libavoid/` に置き、`@Tag("integration")` を付け、実行して出力を記録してから削除した (09c §1.1 の再現試験と同じ扱い)。

```sh
git status --short        # 着手時: ?? .vscode/ と計画書の未追跡ファイル (.vscode/ を除き 07〜10 の 9 ファイル)
git rev-parse HEAD        # 1731b3e43cfeedcd1ee03ced78293ceb0ce19f7a
git log --oneline 3bdcbe9..HEAD   # 09c の 4 コミット (e83fe58, 0bfd923, 59ce71c, 1731b3e)
java -version             # OpenJDK 21.0.2 (GraalVM CE 21.0.2+13.1)
mvn -version              # Apache Maven 3.9.9
mvn -f engine/pom.xml clean verify                 # 379 件、失敗 0、エラー 0、スキップ 0、BUILD SUCCESS (基準)
mvn -f engine/pom.xml test -Dtest=IdPolicyProbeTest   # 5 件 (P1, P2, P3, P5, P6)、失敗 0。出力は §1.3・§1.5
git diff --stat -- engine/src engine/pom.xml       # 空 (本番・試験コードの変更なし。プローブ削除後)
git diff --check          # 指摘なし
```

文字列比較の確認に使った使い捨てのプログラム (`/tmp/opencode/idprobe/IdProbe.java`。`javac` / `java` で実行し、削除した)。

| 確認したこと | 結果 |
|---|---|
| `"".isBlank()`、`" "`、`"\t"`、`"\u3000"` | いずれも true |
| `"\u00A0".isBlank()` (NBSP)、`"\u200B".isBlank()` (ZWSP)、`" A"`、`"A "` | いずれも false |
| `"\u00E9".equals("e\u0301")` (NFC と NFD)、`hashCode` の一致 | false、false。record の等価も false。`HashSet` は 2 要素 |
| `"A".equals("a")`、`"a".equals("\uFF41")` (全角) | false、false |
| `"__via__F" + "#" + 0` と `"__via__" + "F" + "#" + 0` | どちらも `__via__F#0` (P3 の取り合いの原因) |

ELK の確認 (`javap`)。

```sh
JAR=~/.m2/repository/org/eclipse/elk/org.eclipse.elk.alg.libavoid/0.12.2/org.eclipse.elk.alg.libavoid-0.12.2.jar
cat $JAR.sha1            # 4bc87d17a561ae249495831cbedaab5d087e04dd
javap -p -cp $JAR org.eclipse.elk.alg.libavoid.LibavoidServerCommunicator      # BiMap<Integer, ElkNode/ElkPort/ElkEdge> と 3 つの counter
javap -c -p -cp $JAR org.eclipse.elk.alg.libavoid.LibavoidServerCommunicator | grep -c 'getIdentifier\|setIdentifier'   # 0
javap -p -cp ~/.m2/repository/org/eclipse/elk/org.eclipse.elk.graph/0.12.2/org.eclipse.elk.graph-0.12.2.jar org.eclipse.elk.graph.util.ElkGraphUtil | grep -i identifier   # 該当なし
javap -p -cp (同上) org.eclipse.elk.graph.ElkGraphElement | grep -i identifier   # getIdentifier() / setIdentifier(String) のみ
```

- **失敗・エラー。** 一時試験の初回コンパイルで `RoutingRequest` の import 忘れと `Set` にない `toList()` があり、修正してから実行した (記録する値への影響なし)。基準の `clean verify` は 379 件すべて成功。
- **リポジトリの検索。** `grep -rn "__pdk_"` (コード・文書・例) は計画書のみ。`grep -rn "UUID" engine/src` は試作の説明文言のみ。`grep -rhoE 'new (EdgeId|NodeId)\("[^"]*"\)' engine/src/test` で ID リテラルの一覧 (§1.2)。`schemas/` は空。

## 8. 未検証・残課題

- ELK の確認は ELK 0.12.2 のバイトコードによる (ソース JAR なし)。`LibavoidServerCommunicator` が `identifier` を送らないことは実装から読んだ事実で、ELK の仕様として保証されたものではない。版を上げたら再確認する (ADR の適用条件)。
- P1・P2・P6 は Linux 版の server で 1 回ずつ。macOS / Windows 版、別マシンでの再現は未確認 (09b §8 の引き継ぎ)。ID 文字列は server に送られないので、OS によって結果が変わる理由はないが、実測はしていない。
- **配線結果の点列が入力順を変えても一致するかは未検証** (レビューの指摘)。内部 ID の対応表は入力順非依存 (決定6) だが、libavoid の経路はグラフへの辺の追加順に依存し得る。09b B06〜B08 は 3 つの入力順、09c C09 は元のグリッド順で点列の一致を確認しているが、一般の入力順で確認したわけではない。ID の方針とは別の検証事項で、11・12 で扱う。
- 「生成物同士は同じ名前空間で希望名が一致しない」ことは、命名規則 (元の辺 ID + `#` + `#` を含まない番号) からの導出であって、全組の実測はしていない。P3 は試作の単一予約集合でのみ取り合いが起きた。12 で予約集合を分けたあと、P3 と同じ入力で両方とも希望名のままになること (I04) を確認する。
- ルーターの失敗の構造化 (決定7) は設計として決めたが、実装・実測はしていない。現行の `LibavoidEdgeRouter` は理由を文字列で組み立てる。既存の試験が `reason` を `contains("F1")` など ID の部分一致で固定していることは確認したが、文言を変えた場合の全試験の成立は 12 で確認する。
- `RouteValidator` の `crossedIds` に仮想要素の内部 ID が入る経路 (AUTO 辺が仮想要素の禁止領域を通る場合など) は実測していない。試作では調査記録 (`routerRejection`) にのみ現れ、公開する `results` には影響しなかった。11 で「AUTO の制約検証に仮想要素を含めるか」「仮想要素を診断として公開するか」を決め、12 で I06 の行 (公開する場合は `(元の辺 ID, 必須点番号)` へ戻す。ADR 決定7 で確定) を確認する。
- NBSP・ZWSP のみの ID や前後空白付きの ID を拒否するかは決めていない (ADR の未決定)。DSL の読み込みを実装するときに、routing で検査するか application で検査するかと併せて決める。
- 公開 API に構造化した失敗を加えるかは 11 に残した (ADR の未決定)。現行は `reason` 文字列のみ。
- `ElkGraphMapper.GeometrySnapshot` がノードの `identifier` を鍵にすることのリスクは、図形 ID が `RoutingRequest` で一意である限り現れない。`toElk` の二重の重複検査を残すかは 12 で決める。
- SVG の `id` 属性の一意性 (render 未実装) と、Scene が元要素を型付きの参照で持つことは、render・scene の実装時に確認する。
- ADR の番号は `ADR-0011`、ファイルは `docs/adr/0011-id-policy.md` (既存の ADR と同じ連番。主題は java-diagram-engine とは別の `id-policy`)。初版は主題別の番号 `0001-id-policy.md` として作ったが、`java-diagram-engine` と番号が重複するため依頼者の指示で連番に変えた。`engine/README.md` の既存の記述にある `ADR-0001` (3・42・145 行目) は java-diagram-engine を指し、曖昧さはなくなった。developer agent の定義 (`.opencode/agents/developer.md`) の「新規の判断は `0001-{name}.md`」という規則は今回従わなかった。規則を連番に揃えるかは依頼者が決める。
- 今回の一時試験 (P1〜P6) は削除した。I01〜I06 の試験は 12 で本体に加える。
