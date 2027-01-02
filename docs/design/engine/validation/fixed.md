# FIXED の配線前検査 (validation)
対象　`io.github.tsuyoshioiwa.pdk.validation` パッケージ。固定経路 (配線方式 FIXED) の配線前検査 `FixedRouteValidator` (公開) と、公開の入出力型 `FixedEdge`、`FixedEnd`、`Diagnostic`、`DiagnosticCode`、`Severity`、`EdgeEnd`、パッケージ私有の `FixedEndChecker`、`FixedIntrusionChecker`。
[エンジン設計の索引](../README.md) へ戻る。

## 責務と境界

- 呼び出し側は application。配置と接続点が確定したあと、AUTO の配線を始める前に呼ぶ。FIXED の配線方式の振り分けは application が行う (ADR-0002 決定10)。
- 斜線と任意の角度の折れを許容する。禁止領域への侵入は利用者が確認できる警告として報告し、描画を続ける。いずれの場合も経路を補正・削除・再配線しない。ELK を起動せず、`routing.libavoid` に依存しない。
- AUTO と共有するのは `RouteConstraints.forbiddenAreas`、`Intersections.crossesInterior`、`Endpoint.isOnEdge`、`Endpoint.matches`。直交を前提とする `RouteConstraints.check` の向きと出口の走査は使わない (斜線を誤検出する。ADR-0009)。ELK 応答用の端点補正 (`RouteValidator.snapEndpoints`) は FIXED に適用しない。
- 「経路を変更しないこと」と「描画対象に採るか」は別の判断。後者は `Result` が辺ごとに返す。図全体の出力可否はここでは決めない (呼び出し側の責務)。
- 役割の分担 (ADR-0010 決定5)。`FixedRouteValidator` は要求単位の準備 (禁止領域の表 (true のノード) と全ノードの表を図ごとに 1 回)、辺ごとの呼び出し、結果の集計だけ。端と明示方向の検査は `FixedEndChecker`、余白からの退出と侵入の幾何判定は `FixedIntrusionChecker` (どちらもパッケージ私有)。同一直線と外向きの純粋な述語 (`firstEffective`、`outward`、`sameDirection`、`COLLINEARITY_TOLERANCE`) は `FixedRouteValidator` に置き、両方が使う。
- 依存方向は routing (型と `forbiddenAreas`) と geometry のみ。

## 契約

### 入力

- `FixedRouteValidator.Request(String diagramId, List<Node> nodes, List<FixedEdge> edges)`。`diagramId` は空白でない。リストは不変コピー。図形はすべて `routing.Node` (ADR-0020 決定3)。辺の端点になる図形 (通過可否を問わない) と、端点にならない true の図形の両方を渡す。図形 ID は一意、エッジ ID は一意 (重複は `IllegalArgumentException`)。診断の図形 ID は `nodes` の入力順で並ぶ。
  - 端点の解決 (接続先の検索、辺上の判定、始点・終点の一致、明示方向) は全ノードを参照する。`Node.obstacle()` が false のノードも接続先になれる (ADR-0020 決定1)。
  - 禁止領域は `obstacle` が true のノードだけから作る (ADR-0020 決定3)。false のノードの本体の内部を通る経路に侵入の警告は出ない。false の余白は使わない。FIXED の侵入検査にも、当該の辺と同じ選別規則 (`shape.z > flow.z`、ADR-0018 決定1) で決めた `obstacle` を渡す。異なる障害物集合の FIXED を 1 つの要求で検査しない (集合ごとに要求を分ける)。
- `FixedEdge(EdgeId edgeId, Polyline route, FixedEnd source, FixedEnd target)`。点列は利用者が指定したまま。検査は点を削除・並べ替え・補正しない。中間の重複点もそのまま保持する。`toFixedRoute()` はこの辺を `routing.FixedRoute` (辺 ID と点列) にした値を返す便宜メソッドで、`RoutingRequest.fixedRoutes()` に登録できるが、登録しても配線結果は変わらず重複検査だけが行われる。FIXED は検査のみで AUTO・VIA の探索にも他の辺の障害物にも入れない (ADR-0020 決定2)。FIXED は AUTO の `edges` には加えない。検査済みの固定経路は application の FIXED 検査のゲートが点列を変えずに確定経路としてまとめ、現行の application は `fixedRoutes` には入れない ([application 開発者向け](../application/developer-guide.md#fixed-検査のゲート))。
- `FixedEnd(Endpoint endpoint, Optional<Side> explicitDirection)`。`endpoint` はノード ID・確定した位置・解決済みの辺 (layout が決めた辺)。`explicitDirection` は利用者が明示した接続方向、未指定なら空。ファクトリは `explicit(Endpoint, Side)` と `unspecified(Endpoint)`。
  - 明示方向と解決済みの辺は一致しなくてもよい。角の接続点は隣接する 2 つの辺のどちらにも属すが、生成時には本体矩形が分からず、正当な角の指定と辺上にない指定を区別できないからである。方向の不一致だけでは生成を拒否しない。
  - `effectiveSide()` は検査に使う接続方向。明示があればそれ、なければ `Endpoint.side()`。方向の整合の検査と余白からの退出の走査で同じ値を使う (ADR-0010 決定2)。元の `Endpoint` は書き換えない。
  - 固定点列から期待座標を作ったり、最寄りノードを推定したりしない。期待される接続点はこの型で明示される。

### 結果

- `FixedRouteValidator.validate(Request)` は入力の辺の順に 1 本ずつ検査し、`Result` を返す。ERROR がある辺もそこで止めずに検査を続ける。`request` が null なら `NullPointerException`。
- `EdgeValidation(FixedEdge edge, List<Diagnostic> diagnostics)`。辺 1 本の検査結果。`edge` は入力と同じインスタンス (点数・順序・座標は入力と完全一致)。診断は検査の順。辺 ID は `edge.edgeId()` と一致 (違えば `IllegalArgumentException`)。診断がない辺も持つ。`drawable()` は ERROR の診断がなければ `true` (警告だけなら描画する)。描画可否を独立したフラグとして持たない。
- `Result` (record ではなく不変クラス)。コンストラクタは `Result(String diagramId, List<EdgeValidation> edgeValidations)`。図 ID が空白、エッジ ID が重複、他の図の診断が混ざっている場合は `IllegalArgumentException`。構築は辺数 E、診断数 D に対して O(E + D) (形状交差判定の計算量とは別)。等価性は図 ID と辺ごとの結果で決まる。

| アクセサー | 内容 |
|---|---|
| `diagramId()` | 図の ID |
| `edgeValidations()` | 入力順の辺ごとの結果。入力の辺ごとにちょうど 1 件。診断がない辺も含む。不変 |
| `diagnostics()` | 全診断。辺の入力順、その中で検査の順。不変 |
| `drawable()` | ERROR がない辺。入力順。入力と同じ `FixedEdge` のインスタンス。警告だけの辺を含む |
| `rejected()` | ERROR がある辺の ID。入力順 |
| `hasErrors()` | 図全体に ERROR があるか。図の出力可否は呼び出し側が決める |
| `diagnosticsFor(EdgeId)` | 指定した辺の診断だけ。索引で引く。結果にない辺 ID なら空 |

### 診断

- `Diagnostic(DiagnosticCode code, Severity severity, String diagramId, EdgeId edgeId, Optional<EdgeEnd> end, List<String> subjectIds, String message)`。`severity` は `code.severity()` と等しいことが必須 (矛盾は `IllegalArgumentException`)。`diagramId`、`message` は空白でない。`subjectIds` は不変。
- 検査処理は `Diagnostic.of(code, diagramId, edgeId, end, subjectIds, message)` で生成し、重大度を個別に指定しない。呼び出し側が任意に上書きする経路はない。`severity()`、`isError()`、`display()`、`EdgeValidation.drawable()` は同じ判定に従う。
- `end` と `subjectIds` は構造化して持つので、`message` を解析しなくても追跡できる。`subjectIds` は検査ごとに意味が決まる (下の表)。
- `display()` は「重大度　図 D1 の + message」の 1 行 (区切りは全角スペース)。JSON への整形は cli が行う。
- `Severity` は `ERROR` (指定や経路が成立しない。対象の要素は正常な描画対象に含めない。自動修正しない) と `WARNING` (描画は続けられるが利用者が確認すべき状態。対象の要素は元のまま描画対象に残す)。
- `EdgeEnd` は `SOURCE` (経路の始点側) と `TARGET` (経路の終点側)。
- `DiagnosticCode` は文言ではなくこの値で安定して識別する。名前は変えない (利用者や AI エージェントがコードで分岐できるため)。

## 処理

### 辺 1 本の検査順 (`FixedRouteValidator.check`)

診断はこの順に並ぶ (ADR-0009 決定11)。線分は経路ごとに 1 回だけ作り、全図形で使い回す。

1. 接続先の解決と辺上の判定。接続元、接続先の順 (`FixedEndChecker.resolveAndLocate`)。解決できない端は辺上の判定をしない。
2. 始点・終点の一致 (`FixedEndChecker.checkMatch`)。補正はしない。
3. 有効な区間。始点から順に、終点からは逆順に、最初の長さ 0 でない区間を探す (`firstEffective`)。なければ `FIXED_ROUTE_NO_SEGMENT` だけを返し、向きも侵入も判定しない (架空の向きや侵入 ID を作らない)。端点不一致など独立な診断は残る。
4. 明示方向 (`FixedEndChecker.checkDirection`)。接続元、接続先の順。明示した端だけ。指定辺が不成立の端には重ねて報告しない (同じ原因)。
5. 禁止領域への侵入 (`FixedIntrusionChecker.crossedIds`)。警告。ERROR があっても検査して重大度を保つ。1 辺 1 件にまとめ、図形 ID は図形の入力順で重複なし。

禁止領域は `RouteConstraints.forbiddenAreas` (true のノードだけ) で図ごとに 1 回計算し、全辺で使い回す。ノードの表 (全ノードの `Map<NodeId, Node>` と、true のノードの禁止領域を引く `Map<NodeId, Rect>`) も同じく 1 回だけ作る。

### 端の解決と角の接続点 (`FixedEndChecker`)

角の接続点の判定 (ADR-0010 決定1)。接続元と接続先のそれぞれに独立に適用する。FIXED の配線前検査だけに適用し、AUTO の `RouteConstraints.check` は変えない。

| 端の状態 | 辺上の判定 | 検査に使う方向 | 方向の検査 | 余白からの退出の走査 | 返る診断 |
|---|---|---|---|---|---|
| 解決できない (図形にない ID) | しない | 明示、なければ解決済みの辺 | 明示があればする | 許容なし | `FIXED_END_UNRESOLVED`。明示があれば `FIXED_DIRECTION_MISMATCH` が併発し得る (明示方向の矛盾は独立に検査する) |
| 未指定 | 解決済みの辺 | 解決済みの辺 | しない | 解決済みの辺 | 成立すればなし。不成立なら `FIXED_END_OFF_EDGE` |
| 明示 = 解決済み、辺上にある | 解決済みの辺 | 明示 | する | 明示 | 同上。方向が矛盾すれば `FIXED_DIRECTION_MISMATCH` |
| 明示 = 解決済み、辺上にない | 解決済みの辺 | 明示 | しない (OFF_EDGE と同じ原因) | 明示 | `FIXED_END_OFF_EDGE` |
| 明示 ≠ 解決済み、両方の辺上 (角) | 解決済みの辺と明示方向の辺 | 明示 | する | 明示 | 方向が矛盾すれば `FIXED_DIRECTION_MISMATCH` |
| 明示 ≠ 解決済み、解決済みの辺だけ辺上 | 同上 (明示方向の辺が不成立) | 明示 | しない (OFF_EDGE と同じ原因) | 明示 | `FIXED_END_OFF_EDGE` |
| 明示 ≠ 解決済み、明示方向の辺だけ辺上 | 同上 (解決済みの辺が不成立) | 明示 | しない (同上) | 明示 | `FIXED_END_OFF_EDGE` |
| 明示 ≠ 解決済み、どちらの辺上にもない | 同上 (両方不成立) | 明示 | しない (同上) | 明示 | `FIXED_END_OFF_EDGE` |

- 解決済みの辺 (`Endpoint.side()`) は必須。明示方向が解決済みの辺と違うときは明示方向の辺も必須で、同じノード ID・同じ位置で明示方向を持つ `Endpoint` を `isOnEdge` で検査する (元の `Endpoint` は書き換えない)。両方に属すれば明示方向を優先する。どちらかが不成立なら `FIXED_END_OFF_EDGE` をその端に 1 件返し (不成立の辺が 2 つなら両方を文言に載せる)、方向の不一致は重ねない。明示方向で元の配置の不整合を隠さない。
- 指定辺が不成立の端でも退出の走査は `effectiveSide()` で行う。OFF_EDGE (配置の不整合) と侵入の警告 (その方向で抜けているか) は別の事実として返す。OFF_EDGE の端に警告が併発するかは経路による。

### 明示方向の矛盾

明示した端だけ、各端点から経路の内側に向かって次の長さ 0 でない点までの変位を使う (右が正の X、下が正の Y)。終点側では「終点から直前の有効な点へ」の変位にする。指定辺の外側へ進む成分があれば傾きの大きさを問わない。辺に沿う移動や内向きの移動は明示方向と矛盾する (ERROR)。方向が未指定の端には報告しない。解決できない端には辺上の判定をしないが、明示方向と経路の矛盾は独立に判定できるので報告する。

| 明示方向 | 許容条件 (`outward`) |
|---|---|
| `EAST` | dx > 0 |
| `WEST` | dx < 0 |
| `NORTH` | dy < 0 |
| `SOUTH` | dy > 0 |

### 余白からの退出と侵入 (`FixedIntrusionChecker`)

- 出口の許容は斜線にも当てはめる (ADR-0009 決定5)。接続元は先頭から、接続先は末尾から逆向きに読む。最初の長さ 0 でない区間が `effectiveSide()` の外向きの成分を持てば、そこから最初の区間と同一直線上の同方向へ進む連続した区間を許容する (斜めでもよい)。区間の先端が禁止領域の内部でなくなれば抜けたとみなして止まる。折れる・逆行するか、点列の端に達して止まれば未到達。長さ 0 の区間は読み飛ばす (許容する)。最初の区間が外向きでなければ何も許容しない。接続先が解決できなければ何も許容しない。
- 「抜けた」は先端が禁止領域の内部 (境界を含まない、`strictlyInside`) になければ成立する (ADR-0009 決定7)。境界上か外なら抜けたとみなす。斜めに別の辺から抜ける経路も退出として扱う。AUTO の `RouteConstraints.reachesBoundary` は外向きの軸の境界だけで判定するが、直交経路では同じ結果になる。
- 自分の接続ノードの禁止領域だけ出口規則で許容された区間を除き、**本体は常に検査する**。他の図形は常に検査する。退出前の折れ、退出後の再侵入は WARNING。本体の内部は許容なしで常に検出する。
- 自己ループ (同一ノード) は抜けたとみなせた走査だけを許容し (ADR-0008 決定2)、異なるノードの余白が重なる直接接続には到達を要求しない (ADR-0006 決定8)。
- 接続ノードが `obstacle` false のときは禁止領域を持たないので、退出の走査の許容も侵入の検査もない (本体の内部を通ってよい)。向きの検査 (明示方向の矛盾) と、始点・終点の一致、辺上の判定は true と同じに行う (ADR-0020 決定1・3)。
- 内部交差は `Intersections.crossesInterior` に委譲する。境界への接触は診断なし。許容値は置かない。

### 同一直線上の同方向 (`sameDirection`)

変位 a、b について、外積の大きさが `COLLINEARITY_TOLERANCE` (1e-9) × |a| × |b| 以下で内積が正なら同一直線上の同方向とみなす (ADR-0009 決定6)。相対値で sin θ に等しく、約 1e-9 rad。同じ方角でも傾きが変われば折れ、同一直線上でも逆行すれば折り返し。両方とも長さ 0 でない変位にだけ使う。

## 守る条件

処理を変更しても守る条件と、守らないと起きること。

| 条件 | 守らないと起きること |
|---|---|
| 検査は点を削除・並べ替え・補正しない。`EdgeValidation.edge` は入力と同じインスタンス | 利用者が指定した固定経路が検査で書き換わり、「固定経路」という指定の意味がなくなる。描画結果と入力が食い違う (ADR-0009 決定1) |
| `Polyline.isOrthogonal()` を合否に使わない。AUTO の主軸による方向判定も使わない | 斜線と任意の角度の折れを許容するという FIXED の前提が崩れ、正当な斜線が ERROR になる (ADR-0009 決定1) |
| 重大度は `DiagnosticCode.severity()` からだけ決める (`Diagnostic.of` で生成) | 呼び出し側が任意に上書きでき、コードと重大度が食い違う。`display()` と `drawable()` の判定が分かれる (ADR-0010 決定4) |
| 描画可否は各辺の診断から判定し、独立したフラグとして持たない | 診断と描画可否が食い違う (ADR-0010 決定3) |
| ERROR があっても他の検査は続け、有効な区間がないときだけ向きと侵入を作らない | 最初の ERROR で止めると、利用者が一度に全ての不整合を直せない。有効な区間がないのに向きを判定すると架空の診断を作る (ADR-0009 決定11) |
| 角の接続点では解決済みの辺は必須で、明示方向が違えば明示方向の辺も必須 | 明示方向だけで判定すると、元の配置の不整合 (解決済みの辺が不正) を明示方向で隠すことになる (ADR-0010 決定1) |
| 明示方向の検査と余白からの退出の走査で同じ方向 (`effectiveSide()`) を使う | 解決済みの辺で走査すると、角から明示方向へ出る正常な経路に誤警告が出る (ADR-0010 決定2) |
| 自分の接続ノードの本体は常に検査する | 余白からの退出を許容するだけでは、本体の内部から出る経路を見逃す (ADR-0007 決定3) |
| 同一直線の許容 (`COLLINEARITY_TOLERANCE`) を方向の外向き成分、端点一致、矩形内部への侵入に使わない | それぞれ意味が違う許容。流用すると斜線の外向き判定や境界接触の判定が甘くなる (ADR-0010 決定6) |
| ELK 応答用の端点補正 (`RouteValidator.snapEndpoints`) を FIXED に適用しない | 利用者の点列が検査で書き換わる。FIXED は ELK の平行移動による丸め誤差を持たない (ADR-0009) |
| validation は `routing.libavoid` に依存しない。ELK を起動しない | FIXED の検査が外部プロセスに依存すると、実行ファイルのない環境で検査できなくなる (ADR-0009 決定12) |
| 禁止領域は図ごとに 1 回、線分は経路ごとに 1 回だけ作る | `forbidden()` と `Polyline.segments()` は呼ぶたびに新しいオブジェクトを作る。図形数 × 辺数だけ呼ぶと大きな図で遅くなる |

## エラーの種別と文言

`DiagnosticCode` がエラーコード。重大度はコードが持つ。文言は `message` に入り、`display()` は「重大度　図 D1 の + message」を返す。警告だけの辺は描画可能とし、ERROR がある辺だけを `drawable()` から除く。ERROR 併発時も侵入警告は WARNING のまま。侵入の文言は「経路を変更しないこと」だけを述べ、当該辺が必ず描画されると誤解させない。

| コード | 重大度 | 条件 | 文言の例 | `end` / `subjectIds` |
|---|---|---|---|---|
| `FIXED_END_UNRESOLVED` | ERROR | 接続先のノード ID が図形の一覧にない | 「辺 F1 の接続元のノード Z が接続可能な図形にない」 | 端 / ノード ID |
| `FIXED_END_OFF_EDGE` | ERROR | 接続点が解決済みの辺、または明示方向の辺 (本体矩形、許容 1e-6) の外にある | 「辺 F1 の接続元の接続点 (100.0, 110.0) がノード A の NORTH 辺上にない (解決済みの辺 EAST、明示方向 NORTH)」。不成立の辺が 2 つなら「EAST、WEST 辺上」 | 端 / ノード ID |
| `FIXED_ROUTE_ENDPOINT_MISMATCH` | ERROR | 固定経路の始点・終点が確定した接続点に一致しない (許容 1e-6、補正なし) | 「辺 F1 の始点 (x, y) が接続元の接続点 (x, y) に一致しない」 | 端 / 空 |
| `FIXED_ROUTE_NO_SEGMENT` | ERROR | 全区間の長さが 0 (有効な区間がない)。向きも侵入も作らない | 「辺 F1 の固定経路に長さ 0 でない区間がない」 | 空 / 空 |
| `FIXED_DIRECTION_MISMATCH` | ERROR | 明示した接続方向と経路の最初 (最後) の変位が矛盾する | 「辺 F1 の接続元は EAST へ出るよう明示されているが、経路は始点から (0.0, -50.0) へ進み dx > 0 を満たさない」「…経路は終点から直前の点へ (0.0, 40.0) へ進み dx < 0 を満たさない」 | 端 / 空 |
| `FIXED_FORBIDDEN_AREA_INTRUSION` | WARNING | `obstacle` が true のノードの本体・余白の内部を通る。1 辺 1 件。false のノードは対象外 | 「辺 F1 が禁止領域 N1、N3 を通過しています。指定経路は変更しません。」 | 空 / 図形 ID (入力順、重複なし) |
| (なし) | | 禁止領域の境界に触れるだけ、境界上を進むだけ | | |

表示例。`WARNING　図 D1 の辺 F1 が禁止領域 N1、N3 を通過しています。指定経路は変更しません。` / `ERROR　図 D1 の辺 F1 の接続元は EAST へ出るよう明示されているが、経路は始点から (0.0, -50.0) へ進み dx > 0 を満たさない`。

コードは 6 つ。旧 `FIXED_END_NOT_CONNECTABLE` (ERROR、「接続点を持てない要素を指す」) は削除した。図形を `routing.Node` に統一し、どのノードも接続先になれるようになって (ADR-0020 決定1・3) 発生条件が消えたためである。ADR-0010 決定4 の「コード名は変えない」は既存コードの改名を禁じるもので、発生条件が消えたコードの削除は別扱いとする。残る 6 コードの名前と重大度は変えていない。未解決の端は `FIXED_END_UNRESOLVED` の 1 つで、接続先がラベル・見出しであったことを理由にした区別はなくなった (ラベルは障害物にせず、見出しを含む図形は接続先になれる)。

## 備考

- 同一直線の許容値の方式は未判断。角度で判定するので、変位 |a| < ulp(座標) / 1e-9 (≈ 座標 × 1〜2e-7) の短い区間があるとき、丸め誤差を折れと誤ることがある (座標 100 で 1.4e-5 px、1000 で 1.1e-4 px、9000 で 1.8e-3 px、1e7 で 1.9 px。通常の図の座標でも短い区間があれば起こる)。WARNING になり、ERROR にはならず、描画結果も変わらない。座標差の誤差伝播 (ULP) に基づく方式との比較は `FixedRouteCollinearityEvaluationTest` と ADR-0010「適用条件」。再検討の契機は layout が小数座標を自動生成する状況 (そのような短い区間が実図に出るか)。
- 図全体の出力可否は application が決める。FIXED 検査に ERROR が 1 件でもあれば配線前に停止し (外部プロセスを起動しない)、ERROR がある図の SVG は出力しない (ADR-0022 決定4、ADR-0021 決定2)。侵入の WARNING だけなら指定経路を維持して続行する。`Result.hasErrors()` は図全体に ERROR があるかを返すだけ。SVG 出力そのものの抑止は render が未実装のため未確認。
- 余白の重なりの配置時診断 (ADR-0006 決定8 の表を期待値にする) は未実装で、この設計書の範囲外。layout の出力 (`PlacedEdge` の両端の接続点と絶対折れ点) と辺の配置指定 (`EdgeSpec` の明示方向の有無) から固定経路と `FixedEnd` を組み立てる処理は、application の FIXED 検査のゲートが実装している ([application 開発者向け](../application/developer-guide.md#fixed-検査のゲート))。diagram が原本から `EdgeSpec` を作る処理は未着手。

## 関連資料

- [経路の検証](../routing/constraints.md) (`forbiddenAreas`、`check` との違い)、[配線の入出力と公開契約](../routing/contract.md) (`Endpoint`、`FixedRoute`)、[ELK Libavoid との接続](../routing/libavoid.md) (端点補正を適用しない)、[座標と経路の値](../geometry.md)、[application 開発者向け](../application/developer-guide.md#fixed-検査のゲート) (呼び出し側。固定経路と `FixedEnd` の組み立て、集合ごとの要求、診断の変換と停止)。
- ADR-0002 決定9・10 (矛盾するときは自動修正しない、振り分けは application)、ADR-0006 決定8 (余白の重なり)、ADR-0008 決定2 (自己ループで到達を要求)、ADR-0009 決定1〜12 (FIXED の検査)、ADR-0010 決定1〜6 と「適用条件」(角の接続点、重大度の一元化、辺ごとの結果、処理の分割、同一直線の許容は変えない)、ADR-0018 決定1 (辺ごとの障害物。`obstacle` の決め方)、ADR-0020 決定1〜3 (どのノードも接続先になれる、FIXED は検査のみ、禁止領域は true の Node だけ)、ADR-0021 決定2 (配線失敗があれば SVG を出さない)、ADR-0022 決定2 の工程 4 と決定4 (FIXED 検査の停止条件。ERROR なら配線前に停止、侵入の WARNING なら続行)。
- [エンジン開発ガイド](../../../../engine/README.md) の「固定経路の検査 (08)」「固定経路の検査の改善 (08a)」(F01〜F12、A01〜A07 の期待値と実測、同一直線判定の比較表、公開 API の変更と移行)。計画は `docs/plans/08-fixed-route-validation-v2.md`、`docs/plans/08a-fixed-route-refinement.md`。
