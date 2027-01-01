# 経路の検証 (RouteConstraints)
対象　`io.github.tsuyoshioiwa.pdk.routing.RouteConstraints` (静的ユーティリティ)。AUTO の返却経路を前提とする判定と、AUTO と FIXED で共有する禁止領域の計算を担う。VIA では連結後の経路 (元の辺・元の図形) に同じ `check` を使う ([必須通過点 (VIA) の配線](via.md))。
[エンジン設計の索引](../README.md) へ戻る。

## 責務と境界

- 呼び出し側は `routing.libavoid.RouteValidator` (AUTO の辺単位 `UNSATISFIABLE_CONSTRAINT` の理由への組み立て) と `validation.FixedRouteValidator` (禁止領域の計算 `forbiddenAreas` だけ)。違反を見つけたあとの扱い (失敗にするか診断として報告するか) は呼び出し側の責務 (ADR-0006 決定5)。
- 配線エンジン (ELK) に依存しない。線分と矩形の内部交差と矩形の拡張は geometry に委譲し、ここでは呼ぶだけ。
- `check` の向きと出口の走査は直交する返却経路を前提とする (区間の向きを成分の大きい方の軸で決める)。斜線と任意の角度の折れを許容する FIXED の検査は `check` を使わず、`forbiddenAreas`、`Intersections.crossesInterior`、`Endpoint.isOnEdge` / `matches` を再利用し、斜線を許容する走査と診断の生成は validation に置く (ADR-0009)。
- 判定の誤りやすい区別
  - 境界接触と内部侵入。禁止領域の境界に触れるだけ、境界上を走るだけなら違反にしない (`Intersections.crossesInterior` の内部判定)。
  - 本体と余白。本体の内部は出口規則の許容に関係なく常に禁止。出口規則の許容は本体の外側の余白の帯にだけ当たる。
  - 元の図形と検証用の表現。検証は要求された余白そのもの (`Node.forbidden()`) で行い、許容を置かず、禁止領域を縮小しない。探索用バッファ ([ELK Libavoid との接続](libavoid.md)) は別の量。
  - 通過可否と接続可否。禁止領域を作るのは `obstacle` が true のノードだけだが、接続点の検査 (辺上の位置、接続方向) は全ノードで行う (ADR-0020 決定1・3)。false のノードを接続先にした辺は、そのノードについて出口規則も侵入の検査もない (禁止領域がない)。向きの違反は検出する。

## 契約

### 入出力の型 (すべて `RouteConstraints` の入れ子型)

| 型 | 内容 |
|---|---|
| `ForbiddenArea(Node node, Rect forbidden)` | ノードとその禁止領域。`node` は `obstacle` が true のノードだけ。`diagnosticId()` は `node.id().value()` |
| `End` (`SOURCE`、`TARGET`) | 接続方向の違反がどちらの端で起きたか |
| `DirectionViolation(End end, Side expected, Side actual)` | どちらの端か、指定された `Endpoint.side()`、実際に進んだ向き (経路の進行方向) |
| `Violations(List<String> crossedIds, List<DirectionViolation> directions, boolean noEffectiveSegment)` | 違反の一覧。不変。`isEmpty()` は 3 つとも違反がないとき `true`。`NONE` は違反なし |

- `crossedIds` は禁止領域の内部を通った図形の ID。図形の入力順で各 1 回。
- `directions` は接続元、接続先の順。
- `noEffectiveSegment` は長さ 0 でない区間が一つもないこと。向きは特定できないので `directions` には加えず、接続点が帯の中にあっても `crossedIds` にも加えない (架空の向きや侵入 ID を作らない)。

### メソッド

- `forbiddenAreas(List<Node> nodes)` は `obstacle` が true のノードの禁止領域だけを、ノードの入力順で返す。false のノードは結果に入れない (false の余白は禁止領域に加えない。ADR-0020 決定3)。ここで true だけを選ぶので、呼び出し側は要求のノードの一覧をそのまま渡せる (`RoutingRequest.nodes()`)。`forbidden()` は呼ぶたびに矩形を作るので、要求についてこのメソッドを 1 回だけ呼び、結果を全辺で使い回す。null なら `NullPointerException`。
- `check(RouteRequest edge, Polyline route, List<ForbiddenArea> areas)` は経路を検証し `Violations` を返す。点列は変更しない。引数が null なら `NullPointerException`。
  - `edge` の接続元・接続先のノードが `areas` にあれば (true のとき) 出口規則を適用し、なければ (false のとき) その端の許容はない (接続方向の検証は行う)。

### 判定の規則 (ADR-0006 決定4、ADR-0007 決定3・4、ADR-0008)

1. **接続方向の一致。** 最初の長さ 0 でない区間が接続元の `Endpoint.side()` の外向きに直進し、最後の長さ 0 でない区間が接続先の `side` から入る (指定方向の逆に進む)。余白に関係なく常に行う。違反は `DirectionViolation` になる。
2. **禁止領域の内部は通らない。** 禁止領域は `ForbiddenArea.forbidden()` (= 本体 + 余白)。境界に触れるだけ、境界上を走るだけなら違反にしない。違反すれば `crossedIds` に図形の ID を加える。禁止領域を持つのは true のノードだけなので、false のノードの内部を通る区間は検査しない。
3. **出口規則。** 自分の接続ノードの禁止領域に限り、接続点から指定方向へ直進してその領域を抜けるまでの連続した区間だけを許容する。接続元は点列を先頭から、接続先は末尾から (逆向きに) 読む。抜ける前の折れ・逆行、抜けたあとの再侵入は違反。他の図形は常に検査する。
4. **長さ 0 の区間は読み飛ばす。** 出口の走査で長さ 0 の区間は許容する。返却点列は正規化せず、点を削除・並べ替えしない (VIA など意味のある点を保つ)。長さ 0 かどうかは両端の座標の完全一致で判定し、微小な正の長さを許容値で切り捨てない。
5. **有効な区間がない経路。** 長さ 0 でない区間が一つもない経路は向きを判定できないので、それ自体を違反にする (`noEffectiveSegment`)。

## 処理

### `check` の処理順

1. 線分を経路ごとに 1 回だけ作る (`Polyline.segments()` は呼ぶたびに全線分を作る)。
2. 接続元について出口規則の走査 (`exitSegments`、順方向)、接続先について同じ (逆方向)。
3. 長さ 0 でない区間が一つもなければ `noEffectiveSegment` にして、向きも侵入も判定しない。
4. あるときは最初の (順方向) と最後の (逆方向) 長さ 0 でない区間の向きを `Endpoint.side()` と比べる。逆方向の走査で「接続先から出る向き」が指定方向と一致すれば、順方向では指定方向の逆に進んで入ってくる。
5. 図形ごとに (`areas` の入力順)、その図形が辺の接続元または接続先のノードなら出口規則で許容された区間を除いて禁止領域の内部を検査し、加えて**本体は許容なしで**検査する。そうでなければ許容なしで禁止領域を検査する。どちらかに侵入すれば `crossedIds` に加える。

### 出口規則の走査 (`exitSegments`)

- 接続点が属する図形 (`id` が `Endpoint.nodeId()` と等しい `ForbiddenArea.node()`) の禁止領域を `areas` から探す。なければ (要求にないノードか、false のノード) 何も許容しない。
- 先頭 (逆方向なら末尾) から区間を読む。長さ 0 なら許容して次へ。
- 区間の向きが指定方向と違えば (折れ・逆行) そこで止め、その区間からは許容しない。
- 指定方向への直進なら許容し、先端が禁止領域の境界に達したか越えていれば到達 (`reached`) として止まる (`reachesBoundary`、許容なしの比較)。
- 点列の端に達して止まれば未到達。

### 自己ループと直接接続 (`ownAreaAllows`)

- 接続元と接続先が異なるノードなら、それぞれの走査の許容をそのまま合わせる。直進が境界に達しないまま相手のポートで終わる直接接続 (余白の重なり、ADR-0006 決定8) を許すためで、異なるノードの直接接続に到達は要求しない。
- 接続元と接続先が同じノード (自己ループ) なら、境界に達した走査の直進区間だけを許容する。両端の許容をそのまま合わせると、折り返しの区間が逆向きの走査では「接続点からの直進」に見えて、どちらの走査も境界まで進んでいないのに全区間が許容される (例: (100,110) → (102,110) → (100,110)、余白 4 で禁止領域の右端 104)。未到達の走査の直進区間は検査に戻す。長さ 0 の区間は走査の成否に関係なく許容したままにする (ADR-0008 決定2)。

### 向きの決め方

`direction(from, to)` は水平・垂直の区間についてはその向きそのもの。直交性の検査 (`Polyline.isOrthogonal`) は許容誤差 (1e-6) 以内の軸方向のずれを許容するため、両軸に成分を持つ区間 (例: (0, 0) → (10, 0.0000005)) もこの検証に入力され得る。その場合は絶対値の大きい成分の方向を採用し、同値の場合は X 軸を優先する (`Math.abs(dx) >= Math.abs(dy)` で EAST / WEST)。直交性の許容範囲を超える応答は、この検証の前にグラフ全体の `PROTOCOL_ERROR` になる ([ELK Libavoid との接続](libavoid.md))。

## 守る条件

処理を変更しても守る条件と、守らないと起きること。

| 条件 | 守らないと起きること |
|---|---|
| 検証は要求された余白 (`forbidden()`) そのもので行う。許容を置かず、禁止領域を縮小しない。false のノードの余白は禁止領域に入れない (`forbiddenAreas` が選ぶ) | 余白は最低保証距離 (硬い制約)。許容を置くと要求より近い経路を通す。探索用バッファ (余白 + 0.5) があるのは検証に許容を置かずに済むためで、検証と探索を混ぜると意味がなくなる (ADR-0006 決定3) |
| 自分の接続ノードの本体は出口規則の許容に関係なく常に検査する | 出口規則を禁止領域全体にかけると、接続点が本体の辺上から外れた経路 (libavoid が経路探索に失敗したとき返す図形の中心を結ぶ退化した直線など) も、出口の向きが正しければ許容してしまう (ADR-0007 決定3) |
| 境界への到達は許容なしの比較で判定する (境界の 1 ULP 内側で折れる経路は違反) | 到達に許容を置くと、帯の中で折れ返す自己ループを抜けたと誤る (ADR-0004 決定4 と同じ方針) |
| 自己ループでは境界に達した走査だけを許容する | 両端の許容をそのまま合わせると、折り返しの区間が逆向きの走査では直進に見え、帯の中で折れ返す経路が全区間許容される (ADR-0008 決定2) |
| 長さ 0 でない区間が一つもない経路は違反にする (`noEffectiveSegment`)。長さ 0 の判定は座標の完全一致で、許容値を置かない | 判定を素通りすると、始点と終点が同じ接続点に一致する自己ループに長さ 0 の応答が返ったとき `Routed` になる。許容値を置くと微小な正の長さの区間 (1 ULP など) が消え、意味のある点が失われる (ADR-0008 決定1) |
| 線分は経路ごとに 1 回だけ作り、禁止領域は要求ごとに 1 回だけ計算して使い回す。接続方向の検査は通過可否にかかわらず全ノードで行う | `Polyline.segments()` と `forbidden()` は呼ぶたびに新しいオブジェクトを作る。図形数 × 辺数だけ呼ぶと大きな図で遅くなる |
| 点列は正規化せず、点を削除・並べ替えしない | VIA など意味のある点 (必須通過点) が消える (ADR-0006 決定4) |

## エラーの種別と文言

`RouteConstraints` は違反 (`Violations`) を返すだけで、失敗にはしない。呼び出し側が次のエラーに変える。次の表は **AUTO の違反とエラーの対応、および FIXED における同種の検査との比較**。FIXED は `RouteConstraints.check` を使用せず、validation 内で独自に検査・診断生成を行う。AUTO と共有する判定規則は `RouteConstraints.forbiddenAreas`、`Intersections.crossesInterior`、`Endpoint.isOnEdge`、`Endpoint.matches` である。詳細は [FIXED の配線前検査](../validation/fixed.md) を参照する。

| `Violations` の成分 | AUTO (`RouteValidator.validate` → `RouteFailureKind.UNSATISFIABLE_CONSTRAINT` の文言) | FIXED (`DiagnosticCode`、重大度) |
|---|---|---|
| (始点・終点の不一致。`check` の外で `Endpoint.matches` により判定) | 「始点 Point[x=…, y=…] が接続元 Point[x=…, y=…] に一致しない」「終点 Point[x=…, y=…] が接続先 Point[x=…, y=…] に一致しない」 | `FIXED_ROUTE_ENDPOINT_MISMATCH` (ERROR) |
| `directions` | 「接続元 A の EAST 辺から出ていない (最初の区間の向き: NORTH)」「接続先 B の WEST 辺から入っていない (最後の区間の向き: SOUTH)」 | FIXED は `check` を使わない。明示方向の矛盾は `FixedEndChecker` が `FIXED_DIRECTION_MISMATCH` (ERROR) として返す |
| `noEffectiveSegment` | 「経路に長さ 0 でない区間がない (接続方向を確認できない)」 | `FIXED_ROUTE_NO_SEGMENT` (ERROR) |
| `crossedIds` | 「経路が障害物の内部を通る: [ID...]」(ID は図形の入力順で各 1 回) | FIXED は `check` を使わない。`FixedIntrusionChecker` が `FIXED_FORBIDDEN_AREA_INTRUSION` (WARNING) として返す |

- AUTO の文言は上の順に並べ「 / 」でつなぐ ([ELK Libavoid との接続](libavoid.md#エラーの種別と文言))。
- FIXED は `check` の違反を一括で WARNING に変換しない (`check` は直交前提で斜線を誤検出する)。

## 備考

- 実プロセス (libavoid-server) が自己ループに返す経路のうち、同じポートに戻る辺 (接続元と接続先が同じ `Endpoint`) は確認した: 2 点未満の経路で返り、ELK が例外を投げるのでグラフ全体の `PROTOCOL_ERROR` になる (true のノードのポートも、false のノードの接続点の仮想要素のピンも同じ。`LibavoidEdgeRouterPassableIntegrationTest`)。この場合は `RouteConstraints.check` に届かない。同じノードの別ポートに戻る辺は配線でき、出口規則の判定を通る。07a の入力 (帯の中で折れ返す経路、長さ 0 の点列) は `LibavoidEdgeRouterTest` の模擬応答だけで、server がそのような経路を返す状況は確認していない ([エンジン開発ガイド](../../../../engine/README.md) の「未検証」)。
- VIA の区間 (分割辺) には `check` を適用しない。連結後の経路を元の辺・元の図形で `check` に通す (ADR-0012 決定10)。区間単位では、接続元の余白の帯の中から始まる第 2 区間 (V07 の (102,110)) が出口規則の許容なく `[A]` になる ([必須通過点 (VIA) の配線](via.md#復元再検査-viaroutingrestore))。

## 関連資料

- [配線 (routing) 開発者向け](developer-guide.md) (処理フロー)、[配線の入出力と公開契約](contract.md) (入出力の型)、[ELK Libavoid との接続](libavoid.md) (`RouteValidator`)、[FIXED の配線前検査](../validation/fixed.md) (`FixedIntrusionChecker`)、[座標と経路の値](../geometry.md) (`Intersections.crossesInterior`、`Rect.expand`)。
- ADR-0006 決定4・5・8 (出口規則、判定の場所、余白の重なり)、ADR-0007 決定3・4 (本体内部は常に禁止、走査の実装)、ADR-0008 決定1・2 (有効な区間がない経路、自己ループで境界への到達を要求)、ADR-0009 決定5・7 (FIXED は斜線を許容する走査を別に置く、AUTO の判定は変えない)、ADR-0012 決定10 (VIA の区間には適用せず、連結後に適用する)、ADR-0020 決定1・3 (通過可否と接続可否の分離、禁止領域は true の Node だけ)。
- [エンジン開発ガイド](../../../../engine/README.md) の「出口規則の訂正 (07a)」(修正前後の比較表、境界の 1 ULP 手前の実測)。
