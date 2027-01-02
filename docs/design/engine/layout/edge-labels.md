# 辺ラベルの配置 (配線後)

対象　`io.github.tsuyoshioiwa.pdk.layout` の辺ラベル配置の入口 (`EdgeLabelPlacer`) と入出力 (`EdgeLabelSpec`、`EdgeLabelPattern`、`EdgeLabelResult`、`PlacedEdgeLabel`、`EdgeLabelWarning`)。実装済み (2026-12-31)。図形ラベルと共有する計測・行の組み立ては [図形ラベルの計測と配置](labels.md)、利用者向けの仕様は [配置 (layout) の概要](overview.md)、パッケージ全体の内部構成は [配置 (layout) 開発者向け](developer-guide.md)。
[エンジン設計の索引](../README.md) へ戻る。

## 責務と境界

配線が確定した経路 (点列) に辺ラベルを置く (ADR-0019 決定1・2、ADR-0022 決定3)。`LayoutEngine.layout` (図形配置) とは独立した入口で、配線の後に呼ぶ。配線後に図形配置をやり直さず、経路 (点列) も変更しない。入力は 辺 ID、点列、解決済みの文字条件、配置パターンだけで、routing・scene・application の型に依存しない (依存は geometry と、パッケージ内の `LabelPlacer`・`BundledFont`・`LayoutChecks`・`LayoutDiagnostic`・`LabelLine`)。

| すること | しないこと (担当) |
|---|---|
| 点列の隣接 2 点を 1 線分として、配置パターンの選択 (`AUTO` / `FIRST` / `LAST`) で 1 線分を選ぶ。直進する経由点・折れ点も区切りとして残す | 線分の結合、文字寸法・水平垂直の優先度による選択の変更 (しない。ADR-0019 決定2) |
| 線分の中央に、水平線分なら上または下、垂直線分なら右または左に、パターンの間隔 (既定 4) だけ離して置く。上下左右は図上の方向で、点列の向きによらない | 文字の回転、線分に沿った位置の調整、オフセット、パターン内部の設定の個別上書き (しない。ADR-0019 決定2) |
| 明示改行、明示された折返し幅による折り返し、各行のベースライン上の開始点、実描画領域、ラベル全体の領域を返す。計測と行の組み立ては図形ラベルの `LabelPlacer` を共有する | 折返し幅を線分長から決めること、禁則処理、切り詰め、縮小 (しない。ADR-0017 決定3) |
| 配置スペース不足、斜線、配置可能な線分なしを警告として返し、配置を続行する | 別線分への自動変更、図形移動、再配線、ラベルと配線・他のラベルの重なりの検査 (しない。ADR-0019 決定3。重なりは validation の Scene 幾何検査) |
| フォントが読めない、座標を表せないことを `LayoutDiagnostic` (不成立) として返す | 代替フォント (使わない。ADR-0017 決定4)。重大度を警告に持たせる (しない。不成立は `LayoutDiagnostic`、配置した上での注意は `EdgeLabelWarning` に分ける) |

## 契約

### 入出力の型

| 型 | 役割 | 主な成分 |
|---|---|---|
| `EdgeLabelSpec` | 1 辺の入力。辺 ID、確定経路、解決済みの文字条件、配置パターン | `edgeId`、`route` (`List<Point>`。2 点以上。不変コピー)、`text`、`fontSize`、`lineHeight`、`wrapWidth` (`Double`。null なら折り返さない)、`pattern` |
| `EdgeLabelPattern` | 配置パターンの内容。registry が辺の型ごとに名前を付けて定義し、個別の辺が名前を選ぶ (ADR-0017 決定1)。layout は名前を知らず、解決済みの値を受け取る (図形ラベルの `LabelSpec` と同じ) | `selection` (`Selection`: `AUTO` / `FIRST` / `LAST`)、`horizontal` (`Horizontal`: `ABOVE` / `BELOW`)、`vertical` (`Vertical`: `RIGHT` / `LEFT`)、`gap` (0 以上の有限値)。既定は `DEFAULT` (`AUTO`、`ABOVE`、`RIGHT`、`DEFAULT_GAP` = 4) |
| `EdgeLabelResult` | 1 辺の結果 | `edgeId`、`label` (`PlacedEdgeLabel`。配置できなければ null)、`warnings` (発生順)、`failure` (`LayoutDiagnostic`。なければ null)。`isPlaced()`、`hasWarnings()` |
| `PlacedEdgeLabel` | 配置済みの辺ラベル | `segmentIndex` (点列の第 `segmentIndex` 点とその次の点を結ぶ線分。0 から数える)、`segment` (`geometry.Segment`)、`area` (全行の行ボックスを囲む最小の軸平行矩形)、`lines` (`List<LabelLine>`。上から順)、`ink` (実描画領域。全行にインクがなければ null) |
| `EdgeLabelWarning`、`EdgeLabelWarningCode` | 警告。常に WARNING で重大度は持たない | `code`、`edgeId`、`message`、`display()` (コード、`[辺ID]`、文言を全角空白でつなぐ) |

単位は図内px。右向きが正のX、下向きが正のY。座標は有限値で、丸めず、グリッドに再整列しない。

- **入力の検査 (構築時の例外)**　null の成分、空白の `edgeId`、2 点未満の `route` と null 要素、0 以下・非有限の `fontSize`・`lineHeight`・`wrapWidth` (null でないとき)、負・非有限の `gap` を `IllegalArgumentException` / `NullPointerException` で拒否する。図形ラベルの `LabelSpec` が 0 以下を `INVALID_SIZE` として返すのとは分ける (辺ラベルは配線後に値が揃っており、0 以下は呼び出し側の誤り)。
- **点列**　`route` は不変コピーを持ち、入力のリストを共有しない。`place` は点列を変更しない。結果の `segment` は入力の点そのものを両端に持つ。
- **結果の不変**　`EdgeLabelResult` は構築時に、`failure` があれば `label` は null、`label` が null なら `failure` か `EDGE_LABEL_NO_USABLE_SEGMENT` の警告があること、`label` があれば `failure` は null で `EDGE_LABEL_NO_USABLE_SEGMENT` がないことを検査する。警告と不成立の対象 ID は `edgeId` と一致する。`lines` と `warnings` は不変コピー。
- **再現性**　同じ入力・同じ JDK・同じフォントから同じ結果になる。`EdgeLabelPlacer` は状態を持たず、複数スレッドから同じインスタンスを呼べる (フォントは `BundledFont` が JVM 内で使い回す)。
- **選択の非依存**　選択する線分は点列とパターンの `selection` だけから決まり、文字列・フォントサイズ・行高倍率・折返し幅によらない。

### 配置の計算

行の高さ H = fontSize × lineHeight、行数 N、各行の送り幅 aᵢ、最大送り幅 A = max aᵢ、選択した線分の中点 (mx, my)、間隔 g として、先頭行ボックスの上端 T と各行の開始X を次の表で決める。行 i のベースラインは T + i × H + (H − a − d) / 2 + a (a、d はフォントの上昇量・下降量。[図形ラベルの計測と配置](labels.md#処理) の行ボックスの中の置き方と同じ)。斜線は主軸 (|dx| ≥ |dy| なら水平、そうでなければ垂直) でどちらかの行に当てはめる。

| 線分 | 線分に沿った方向 | 行 i の開始X | T | ラベル全体の領域 (`area`) |
|---|---|---|---|---|
| 水平、上 (`ABOVE`) | X。各行を mx に中央揃え | mx − aᵢ / 2 | my − g − N·H | (mx − A / 2, T, A, N·H) |
| 水平、下 (`BELOW`) | 同上 | mx − aᵢ / 2 | my + g | 同上 |
| 垂直、右 (`RIGHT`) | Y。行ボックスの集合を my に中央揃え | mx + g | my − N·H / 2 | (mx + g, T, A, N·H) |
| 垂直、左 (`LEFT`) | 同上。各行の右端を mx − g に揃え、間隔が行ごとに開かないようにする | mx − g − aᵢ | my − N·H / 2 | (mx − g − A, T, A, N·H) |

実描画領域 (`ink`) は全行のインクを囲む最小矩形で、通常は `area` より小さい (空白だけの行は入らない。全行にインクがなければ null)。中央揃えと間隔は `area` (行ボックス) で決め、`ink` では決めない。インクは文字の輪郭に依存し、空白のみなら存在しないためである。

## 処理

`EdgeLabelPlacer.place(spec)` の 1 回の配置。状態を持たない。

1. **線分の候補**　`route` の隣接 2 点ごとに `Segment` を作り、長さ 0 (`Segment.isDegenerate`。両端の座標の完全一致) を除く。候補がなければ `EDGE_LABEL_NO_USABLE_SEGMENT` の警告だけを返す。フォントは読まない。
2. **選択**　`AUTO` は最長 (両端のユークリッド距離)。厳密に長いときだけ置き換えるため、同長なら始点に近い方になる。`FIRST` は候補の最初、`LAST` は候補の最後。文字寸法は見ない。
3. **斜線**　dx ≠ 0 かつ dy ≠ 0 なら `EDGE_LABEL_DIAGONAL_SEGMENT` の警告を作る。主軸は |dx| ≥ |dy| なら水平、そうでなければ垂直 (水平・垂直の線分も同じ式で分類できる)。パターンの辺 (`ABOVE` / `BELOW`、`RIGHT` / `LEFT`) は斜線でもそのまま使う。
4. **フォント**　`FontSource` (本番は `BundledFont.SOURCE`) から `LabelPlacer` を作る。読めなければ `FONT_UNAVAILABLE` を返す。
5. **計測**　`LabelPlacer.measure`。明示改行で段落に分け、`wrapWidth` があればその幅で分割する (図形ラベルの配置領域の幅による分割と同じ規則)。各行の送り幅とインク、最大送り幅を得る。
6. **位置**　上の表の式で開始X と T を決め、`LabelPlacer.position` で行の位置と実描画領域を組み立て、`area` を作る。座標 (行の位置、`area` の右端・下端を含む) が有限でなければ `UNREPRESENTABLE_COORDINATE`。
7. **配置スペース**　主軸が水平なら A > 線分長、垂直なら N·H > 線分長のとき `EDGE_LABEL_INSUFFICIENT_SPACE`。位置は変えない。

警告は発生順 (斜線、次に不足) に返す。application が表示順を並べ替える (ADR-0023 決定4) ため、ここでは順序が決まっていることだけを保証する。

## 守る条件

処理を変更しても守る条件と、守らないと起きること。計測と行の組み立ての条件は [図形ラベルの計測と配置](labels.md#守る条件)。

| 条件 | 守らないと起きること |
|---|---|
| 線分の選択を計測の前に済ませ、文字寸法で変えない | 文言やフォントサイズを変えると選択線分が変わり、「文言を変更しても同じ経路なら同じ線分」(ADR-0019 決定2) が崩れる |
| 隣接 2 点を 1 線分とし、直進する経由点を結合しない | 経由点の有無で同じ形の経路が別の選択 (線分数・長さ) になる |
| 上下左右を図上の方向で判定し、点列の向き (始点 → 終点か逆か) で左右・上下を反転させない | 経路を逆に取り直すとラベルが反対側に移る (ADR-0019 決定2) |
| 中央揃えと間隔を行ボックス (送り幅 × 行高) で決め、インクで決めない | 空白だけの行や文字の種類によって位置が変わり、同じ行数でも見た目が揃わない |
| 不足でも配置して全文を返す。別線分に変えない、縮小しない、切り詰めない | 作図者が調整した経路と文言が失われる (ADR-0019 決定3) |
| 斜線を候補から外さず、主軸で配置して警告する | 全線分が斜線の FIXED で配置できなくなる (配置しないことは全文を失う) |
| 長さ 0 の線分を候補から外す | 中点も長さもない線分に配置しようとし、間隔と不足判定の意味がなくなる |
| 折返し幅を線分長から決めない | 同じ文言でも経路によって行数と実描画領域の高さが変わり、ラベル同士の重なり方が経路に依存する |
| 図形ラベルと計測 (`LabelPlacer.measure` / `position`) を共有し、二重に実装しない | 図形ラベルと辺ラベルで送り幅・ベースライン・実描画領域の計算がずれる。図形ラベルの既存の期待値も変わる |
| フォントを読めなかったら別のフォントで代替しない | 計測と描画の文字幅が黙ってずれる (ADR-0017 決定4) |
| `EdgeLabelResult` の成分の組合せを構築時に検査する | 「配置したのに不成立」「配置していないのに理由なし」の結果を呼び出し側が例外なく作れる |

## エラーの種別と文言

警告はすべて WARNING で、配置を続行する。ERROR の警告コードは設けない。配置の不成立は既存の `LayoutDiagnostic` (意味は図形配置と同じ。要素を結果から除く) で返し、その辺の `label` は null になる。

| 作る場所 | 種別 | 文言の例 |
|---|---|---|
| `EdgeLabelPlacer.place` (候補なし) | `EdgeLabelWarningCode.EDGE_LABEL_NO_USABLE_SEGMENT` | 「確定経路に長さ 0 より大きい線分がないため辺ラベルを配置しない」 |
| `EdgeLabelPlacer.place` (選択の直後) | `EDGE_LABEL_DIAGONAL_SEGMENT` | 「索引 0 の線分 Point[x=100.0, y=110.0] → Point[x=300.0, y=60.0] が水平でも垂直でもないため 水平線分 として上に配置した。文字は回転しない」。主軸 (水平線分 / 垂直線分) とパターンの辺 (上 / 下 / 右 / 左) を含む |
| `EdgeLabelPlacer.place` (位置の決定後) | `EDGE_LABEL_INSUFFICIENT_SPACE` | 水平: 「ラベルの最大送り幅 132.0 が選択した線分 (索引 0、長さ 100.0) を超えるため、線分の中央に配置した」。垂直: 「ラベルの行ボックスの高さ 36.0 が選択した線分 (索引 2、長さ 20.0) を超えるため、線分の中央に配置した」 |
| `EdgeLabelPlacer.place` (フォントの解決) | `LayoutDiagnosticCode.FONT_UNAVAILABLE` | 「辺ラベルを計測するフォントを読み込めないため配置しない (資源 /fonts/ipag.ttf がクラスパスに見つからない)」。括弧内は `BundledFont.load` が作る原因 |
| `EdgeLabelPlacer.place` (位置の組み立て) | `LayoutDiagnosticCode.UNREPRESENTABLE_COORDINATE` | 「辺ラベルの位置を有限値で表せないため配置しない」 |

対象の辺 ID は文言に含めない (`display()` が別に出す)。呼び出し側は `code` で分岐する。application は `EdgeLabelWarningCode.name()` を文字列として共通診断型に引き継ぐ。

## 備考

次の項目は採択済みの ADR (ADR-0019 の未決定・検証事項) に規定がなく、[契約差分の結果書](../../../plans/14a-contracts-result.md) §5.2 の推奨案を採用案として実装している (未決)。ADR で決まった既定値ではなく、ADR の改訂時に確認する。採用案と採らなかった案の比較は [辺ラベル配置の結果書](../../../plans/15d-edge-labels-result.md)。

- **折返し幅 (未決点 2)。** 既定は折り返しなし (明示改行だけ保持)。`EdgeLabelSpec.wrapWidth` に明示された幅があるときだけ、その幅で折り返す (図形ラベルの配置領域の幅による分割と同じ規則)。線分長からは決めない。幅を「辺の型 → 個別の辺の上書き」でどう供給するか、ADR-0017 決定1 の属性「自動折り返しの有無」とどう対応させるか (有効なら折返し幅を必須にする等) は registry・diagram の設計で決める。
- **斜線 (未決点 3b)。** 主軸で扱い、警告する。文字は回転しない。パターンが `BELOW` / `LEFT` を指定していても、図上の下 / 左に置く (上下左右は図上の方向。ADR-0019 決定2)。「斜線ではパターンの辺を無視して既定側 (上 / 右) に置く」案は採らなかった。`ABOVE` / `BELOW` の意味は図上の方向で定まるので、パターンを `BELOW` に切り替えても斜線の下に置けないと、ADR-0019 決定3 の「配置方向の異なるパターンを選ぶ」という対応が斜線で使えなくなるため。斜線では間隔は中点からの水平 / 垂直距離であり、線分への垂直距離はこれより短い。線分が斜めに走るためラベルと配線が重なり得るが、配置では避けず、警告と Scene 幾何検査 (ADR-0022 決定2 の工程 8) に任せる。水平・垂直・斜線の区別は座標の完全一致で許容値を置かない (`Segment.isDegenerate` と同じ)。配線結果に微小な誤差が含まれると斜線として警告され得るが、配置位置は水平・垂直と同じになる。実配線 (ELK・libavoid) の経路を渡した結合では、AUTO・VIA・FIXED の 3 辺とも水平・垂直に分類され、斜線の警告は出なかった ([結合試験の結果書](../../../plans/15j-integration-result.md))。実図の規模で起きるかは未確認。
- **有効な線分なし (未決点 3a)。** 通常は届かない入力 (FIXED は検査で ERROR、AUTO・VIA は辺失敗になるため)。長さ 0 の線分は候補から外し、候補がなければ `EDGE_LABEL_NO_USABLE_SEGMENT` で配置位置を返さない。文字列は `EdgeLabelSpec` に残る。
- **両端余白と不足判定 (未決点 3c)。** 両端余白は導入しない (0)。不足判定は水平線分では「行の最大送り幅 > 線分長」、垂直線分では「行ボックスの高さ (行高 × 行数) > 線分長」。等しければ不足にしない。超えても中央に置いて全文を返す。折り返した線分の端が折れ点の先の線分に重なることは、Scene 幾何検査の「ラベルと配線の重なり」で扱う。
- **配置パターンの Java の型 (ADR での確認待ち)。** ADR-0019 決定2 は「名前付きの値」とすることだけを決めており、Java の型の形は実装で決めた。`EdgeLabelPattern` は record にした。registry が型ごとに名前付きパターンを定義し、個別の辺が名前を選ぶ枠組み (ADR-0017 決定1) では、layout は図形ラベルの `LabelSpec` と同様に解決済みの値を受け取る。列挙にするとパターンの集合がコードに固定され、型ごとの定義や間隔の値を持てない。選択・水平・垂直は 2〜3 値の列挙を `EdgeLabelPattern` の中に置き、無効な組合せ (水平に `RIGHT` など) を型で排除した。既定の集合は `EdgeLabelPattern.DEFAULT` (ADR-0019 決定2 の既定値) だけで、ほかにどのパターンを型が持つかは registry が決める。
- ラベル同士の描画順、線幅・境界接触・自身の配線の扱い、警告の重複抑制は ADR-0019 の未決定事項のまま (Scene 幾何検査)。
- 別 JDK・別 OS での計測値、SVG 描画との一致は [図形ラベルの計測と配置](labels.md#備考) と同じく未確認。

## 関連資料

- 利用者向けの [配置 (layout) の概要](overview.md) と [配置 (layout) の入出力の型](types.md)。パッケージ全体の内部構成と守る条件は [配置 (layout) 開発者向け](developer-guide.md)。共有する計測は [図形ラベルの計測と配置](labels.md)。
- [ADR-0019](../../../adr/0019-label-placement-policy.md) 決定1〜3 (配置の時期と描画順、配置パターン、警告と作図者による調整)、[ADR-0022](../../../adr/0022-application-policy.md) 決定3 (配線後に layout の専用 API で配置)、ADR-0017 決定1 (型 → 個別の辺の上書き)・決定3 (文字組み)・決定4 (フォント)・決定5 (処理境界)、ADR-0023 決定4 (表示順は application が並べ替える)。
- [座標と経路の値](../geometry.md) (`Point`、`Rect`、`Segment.isDegenerate`)。
