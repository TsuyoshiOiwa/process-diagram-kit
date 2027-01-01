# 座標と経路の値 (geometry)
対象　`io.github.tsuyoshioiwa.pdk.geometry` パッケージ。業務プロセスや BPMN、エラーの重要度は知らない。layout・routing・validation から呼ばれるだけで、ここから他のパッケージを呼ばない。
[エンジン設計の索引](README.md) へ戻る。

## 責務と境界

点・矩形・線分・折れ線・辺の向きの値オブジェクトと、線分と矩形の内部交差の判定だけを担う。「許容される接触か」「どの図形のどこを通ったか」は呼び出し側 ([経路の検証](routing/constraints.md)、[FIXED の配線前検査](validation/fixed.md)) が判断する。

主要な型と依存方向。

| 型 | 役割 | 依存する geometry の型 |
|---|---|---|
| `Point` | 2次元座標 (record) | — |
| `Rect` | 左上隅と寸法の軸並行矩形 (record) | `Point` |
| `Segment` | 始点と終点の線分 (record) | `Point` |
| `Polyline` | 始点・折れ点・終点を並べた折れ線 (record) | `Point`、`Segment` |
| `Side` | 矩形の辺の向き (列挙) | — |
| `Intersections` | 線分・折れ線が矩形の内部を通るか (静的ユーティリティ) | `Segment`、`Polyline`、`Rect` |

`Side` は layout (未指定の接続方向を決める) と routing (解決済みの向きを受け取る) の両方が使うため geometry に置く。外部ライブラリの同名の列挙 (`PortSide`) は [ELK Libavoid との接続](routing/libavoid.md) の `ElkGraphMapper` で変換する。

## 契約

共通。原点は左上、右が正の X、下が正の Y、単位は図内の px。座標値は有限値だけを受け付ける。値オブジェクト (`Point`、`Rect`、`Segment`、`Polyline`) は不変の record。`Side` は列挙、`Intersections` は静的ユーティリティ。例外は「エラーの種別と文言」。

### `Point(double x, double y)`

- `distanceTo(Point other)` はユークリッド距離 (`Math.hypot`)。

### `Rect(double x, double y, double width, double height)`

- `[x, y, 幅, 高さ]`。幅と高さは 0 以上の有限値。
- `right()` = x + 幅、`bottom()` = y + 高さ。
- `expand(double margin)` は上下左右に margin ずつ広げた矩形を返す。margin は有限で 0 以上。元の矩形は変わらない。
- `contains(Point)` は境界を含めて矩形内にあるか。`Intersections.crossesInterior` の「内部」(境界を含まない) とは逆の境界扱いである。
- 余白を禁止領域に加えるのは `routing.Node.forbidden()` (= `body.expand(margin)`) だけ (`obstacle` が true のノードにだけ使う)。呼び出し側が余白を矩形に重ねて加算しない (ADR-0006 決定2、ADR-0020 決定3)。

### `Segment(Point from, Point to)`

- 始点と終点が同じ長さ 0 の線分も許す (外部ライブラリの出力に含まれ得るため)。`isDegenerate()` は両端の座標の完全一致で判定し、許容値は置かない。
- `of(x1, y1, x2, y2)` で座標値から作る。

### `Polyline(List<Point> points)`

- 点列は不変コピー。最低 2 点 (始点と終点)。連続する同じ点はそのまま保持し、正規化しない。
- `start()`、`end()`、`segments()` (点数 n に対し n−1 区間の不変リスト。呼ぶたびに新しく作る)、`of(Point...)`。
- `isOrthogonal()` は全区間が水平または垂直か。許容誤差は `ORTHOGONAL_TOLERANCE` (1e-6 px)。AUTO の応答の検査 ([ELK Libavoid との接続](routing/libavoid.md)) に使い、FIXED の検査では合否に使わない (ADR-0009 決定1)。

### `Side`

`NORTH`、`EAST`、`SOUTH`、`WEST`。上を NORTH、右を EAST、下を SOUTH、左を WEST とする。

### `Intersections`

- `crossesInterior(Segment, Rect)` は線分が矩形の**内部** (境界を含まない) を通るか。境界に触れるだけ、境界上を走るだけなら `false`。エッジが接続先ノードの境界に触れる正常な接触を誤検出しないためである。
- 長さ 0 の線分は点として扱い、その点が矩形の内部にあれば `true`。
- `crossesInterior(Polyline, Rect)` は少なくとも 1 区間が内部を通るか。区間ごとに判定する。
- 判定は各区間をパラメーター t (0〜1) で見たとき、X と Y が同時に開区間に入る t の範囲が正の長さをもつかによる (`interiorRange`)。許容値は置かない。

## 守る条件

処理を変更しても守る条件と、守らないと起きること。

| 条件 | 守らないと起きること |
|---|---|
| 境界接触と内部侵入を区別する。`contains` は境界を含み、`crossesInterior` は境界を含まない。FIXED の検査の「抜けた」の判定 (`strictlyInside`) と同じ境界扱いにする | 内部判定に境界を含めると、接続先ノードの境界に触れる正常な経路が侵入と誤検出される。逆に「抜けた」の判定と境界扱いがずれると、禁止領域の境界上で折れ返す経路の侵入判定が AUTO と FIXED で食い違う (AUTO は失敗、FIXED は警告) (ADR-0009 決定7) |
| 長さ 0 の判定は座標の完全一致。`Segment.isDegenerate()` と `RouteConstraints.hasLength` ([経路の検証](routing/constraints.md)) が同じ規則を使う。微小な正の長さを許容値で切り捨てない | 許容値を置くと 1 ULP などの微小な正の区間が消え、有効区間の判定が変わり、意味のある点 (必須通過点) が失われる (ADR-0008 決定1) |
| `expand` は新しい矩形を返し、呼び出し側で余白を重ねて加算しない | 余白が二重に広がり、禁止領域が要求より大きくなる (ADR-0006 決定2) |
| `segments()` は呼ぶたびに全線分を作る。図形数 × 辺数だけ呼ばない | `RouteConstraints.check` と `FixedRouteValidator.check` は経路ごとに 1 回だけ作り全図形で使い回す。呼ぶたびに作ると大きな図で遅くなる |

## エラーの種別と文言

geometry は例外で返す。null は `NullPointerException`。

| 条件 | 例外 | 文言 |
|---|---|---|
| `Point`、`Rect` の座標・幅・高さ、`Rect.expand` の余白が有限でない | `IllegalArgumentException` | 「x must be finite but was NaN」 |
| `Rect` の幅・高さ、`Rect.expand` の余白が負 | `IllegalArgumentException` | 「width must be >= 0 but was -1.0」「margin must be >= 0 but was -1.0」 |
| `Polyline` の点数が 2 未満 | `IllegalArgumentException` | 「points must contain at least a start and an end but was 1」 |
| `Rect.contains`、`Point.distanceTo`、`Segment`、`Polyline`、`Intersections` の引数が null | `NullPointerException` | — |

## 関連資料

- [経路の検証](routing/constraints.md) (`crossesInterior` と `expand` の主な呼び出し側)、[配線 (routing) の概要](routing/overview.md)、[ELK Libavoid との接続](routing/libavoid.md) (`isOrthogonal` の呼び出し側)、[FIXED の配線前検査](validation/fixed.md)。
- ADR-0006 決定2 (本体と余白の分離、`forbidden()` の 1 箇所計算)、ADR-0008 決定1 (長さ 0 の判定は座標一致)、ADR-0009 決定1・6・7 (直交性を合否に使わない、同一直線の許容、境界扱い)。
- 実測の経緯は [エンジン開発ガイド](../../../engine/README.md) の「ELK Libavoid とネイティブ実行ファイル」。
