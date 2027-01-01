# 15d　配線後の辺ラベル配置 API を実装する (結果書)

- 日付　2026-12-31 (翌 1 月 1 日に作業を再開して完了)
- 状態　完了 (layout の本番コード・試験・設計書を変更。ADR は作成も編集もしていない)
- 対象　`engine/src/main/java/io/github/tsuyoshioiwa/pdk/layout/` と `engine/src/test/java/io/github/tsuyoshioiwa/pdk/layout/`、`docs/design/engine/layout/`、索引・横断の概要・application の概要の該当行、`engine/README.md`
- 計画　[15d-edge-labels.md](15d-edge-labels.md)。全体は [14-15-implementation-plan.md](14-15-implementation-plan.md)。正本は [ADR-0019](../adr/0019-label-placement-policy.md) 決定1〜3、[ADR-0022](../adr/0022-application-policy.md) 決定3。ADR-0019 の未決定・検証事項は [14a の結果書](14a-contracts-result.md) §5.2 の推奨案を「採用案」として実装した (未決。§3、§11)
- 作業開始 SHA　`5daeee4` (develop。15a 完了)。再開時 `7248b02` (進行管理のファイルを追加しただけ。本番・試験は同じ)

## 1. 基準

| 項目 | 値 | 根拠 |
|---|---|---|
| JDK / Maven | OpenJDK 21.0.2 (GraalVM CE)、Maven 3.9.9、WSL2 | `java -version`、`mvn -version` (15a の結果書と同じ環境) |
| 着手前の `mvn -f engine/pom.xml clean verify` | 611 件、失敗 0、エラー 0、スキップ 0 | 管理側の確認 (指示書と [14-15-progress.md](14-15-progress.md))。本タスクでは着手前に再実行していない (他作業者が同じ作業ツリーにいるため `clean` を避けた) |
| 着手前の layout の内訳 | `LayoutConnectionTest` 26、`LayoutDiagnosticsTest` 20、`LayoutEngineTest` 14、`ConnectionResolverTest` 8、`LabelLayoutTest` 18、`LayoutInputTest` 9、`LabelSpecTest` 6、`BundledFontTest` 7、`LabelReproducibilityTest` 1 (計 109) | 15a の結果書 |
| 着手前の javadoc | 16 warnings。すべて validation。layout は 0 件 | 同上 |

`LabelPlacer` のリファクタリング後に既存のラベル 4 クラス (`LabelLayoutTest` 18、`LabelSpecTest` 6、`BundledFontTest` 7、`LabelReproducibilityTest` 1) を期待値を変えずに実行し、成功することを先に確認した (完全一致の文字列比較を含む `同じ文字列の別出現は互いに影響しない` など)。

## 2. 決めた API の形と理由

図形配置 (`LayoutEngine.layout`) とは独立した入口にした (ADR-0022 決定3「図形配置と辺ラベル配置の API を分ける」)。依存は geometry と、パッケージ内の `LabelPlacer`・`BundledFont`・`LayoutChecks`・`LayoutDiagnostic`・`LabelLine` だけ。routing・scene・application の型は参照しない。

| 種類 | 公開型 | 内容 |
|---|---|---|
| 入口 | `EdgeLabelPlacer` (final class) | `public EdgeLabelResult place(EdgeLabelSpec spec)`。状態を持たず、どのスレッドでも同じ入力から同じ結果を返す。既定のコンストラクタは同梱の IPAゴシック (`BundledFont.SOURCE`)。試験用に `FontSource` を受け取るパッケージ私有のコンストラクタ (`LayoutEngine` と同じ) |
| 入力 | `EdgeLabelSpec` (record) | `(String edgeId, List<Point> route, String text, double fontSize, double lineHeight, Double wrapWidth, EdgeLabelPattern pattern)`。`route` は確定経路の点列 (2 点以上)。不変コピーを持ち、入力のリストを共有しない。0 以下・非有限の `fontSize`・`lineHeight`・`wrapWidth` (null でないとき)、空白の `edgeId`、null の成分を構築時に拒否する |
| 配置パターン | `EdgeLabelPattern` (record) | `(Selection selection, Horizontal horizontal, Vertical vertical, double gap)`。`Selection { AUTO, FIRST, LAST }`、`Horizontal { ABOVE, BELOW }`、`Vertical { RIGHT, LEFT }` は中の列挙。`gap` は 0 以上の有限値。既定 `EdgeLabelPattern.DEFAULT` = (AUTO, ABOVE, RIGHT, `DEFAULT_GAP` = 4.0) |
| 結果 | `EdgeLabelResult` (record) | `(String edgeId, PlacedEdgeLabel label, List<EdgeLabelWarning> warnings, LayoutDiagnostic failure)`。`isPlaced()`、`hasWarnings()`。構築時に成分の組合せを検査する (§5) |
| 配置済みラベル | `PlacedEdgeLabel` (record) | `(int segmentIndex, Segment segment, Rect area, List<LabelLine> lines, Rect ink)`。`segmentIndex` は 0 から数える。`area` は全行の行ボックス (送り幅 × 行高) を囲む最小矩形。`ink` は全行にインクがなければ null |
| 警告 | `EdgeLabelWarning` (record)、`EdgeLabelWarningCode` (enum) | `(code, edgeId, message)` と `display()` (コード、`[辺ID]`、文言を全角空白でつなぐ。`LayoutDiagnostic.display()` と同じ形式)。コードは `EDGE_LABEL_DIAGONAL_SEGMENT`、`EDGE_LABEL_INSUFFICIENT_SPACE`、`EDGE_LABEL_NO_USABLE_SEGMENT` の 3 値。すべて WARNING で重大度は持たない |

決めた理由。

- **入力は `List<Point>` で `Polyline` にしなかった。** 指示書は「入力のリストはコピーして保持する (変更不能・共有しない)」と試験「入力のリストを変更不能にすること」を求めており、API の境界でそれを保証する必要があった。routing の結果 (`Polyline.points()`) も、application が FIXED から組む点列も `List<Point>` で渡せる。
- **1 辺 1 呼び出し (`place(EdgeLabelSpec)`) にした。** ADR-0022 決定3 と 15i は辺ごとに渡す設計。図単位の入口にすると、入力リストの検査 (重複 ID) と結果の並び順 (ID 順) が増えるが、application は解決済みモデルで辺を管理しているので不要と判断した。辺 ID の一意性は application の責務。
- **配置パターンは record にした (列挙ではない)。** ADR-0019 決定2 はパターンを「名前付きの値」とし、間隔を「配置パターンで指定可能」とする。ADR-0017 決定1 の枠組み (registry が型ごとに名前付きパターンを定義し、個別の辺が名前を選ぶ。パターンの定義と構成値は出現で変更不可) では、layout は図形ラベルの `LabelSpec` と同様に「解決済みの値」を受け取る (パターン名は diagram が解決)。列挙にするとパターンの集合がコードに固定され、型ごとの定義や間隔の値を持てない。選択・水平・垂直は 2〜3 値の列挙を `EdgeLabelPattern` の中に置き、「水平に `RIGHT`」のような無効な組合せを型で排除した (1 つの 4 値列挙にすると構築時検査が必要になる)。既定の集合は `DEFAULT` だけ (ADR-0019 決定2 の既定値)。ほかにどのパターンを型が持つかは registry が決める。Java の型の形は ADR で決まっていない (§11)。
- **折返し幅は `Double wrapWidth` (null なら折り返さない)。** 「明示された幅があるときだけ折り返す」をそのまま型で表す。既存の nullable 成分 (`ShapeSpec.label`、`EdgeSpec.sourceSide`、`PlacedLabel.ink`) と同じ使い方。`OptionalDouble` はレコード成分に使わない。
- **警告は別型 `EdgeLabelWarning` + `EdgeLabelWarningCode` にし、`LayoutDiagnostic` に severity を導入していない。** `LayoutDiagnostic` は配置の「不成立」(要素を結果から除く) を表す既存の意味を持ち、`LayoutDiagnosticCode` の 9 値も変えていない。辺ラベルの「配置した上での注意」は性質が違うため別型にした。辺ラベル配置で起き得る不成立 (同梱フォントが読めない `FONT_UNAVAILABLE`、座標を表せない `UNREPRESENTABLE_COORDINATE`) は、既存の `LayoutDiagnostic` を `EdgeLabelResult.failure` に入れて返した (図形配置と同じ意味・同じコード)。15e は `EdgeLabelWarningCode.name()` を文字列として `BuildDiagnostic.code` に引き継げる。
- **配置できなかったときも結果は `EdgeLabelResult` 1 件。** `label` が null のとき、理由は `failure` (不成立) か `EDGE_LABEL_NO_USABLE_SEGMENT` の警告のどちらかで、構築時にそれ以外の組合せを拒否する。sealed interface にする案も検討したが、呼び出し側 (application) は「配置できたか」「警告」「不成立」を 1 辺 1 件で集約するため、1 つのレコードの方が扱いやすいと判断した。
- **フォントサイズ 0 以下は構築時に拒否。** 図形ラベルの `LabelSpec` は 0 以下を受け入れて `LayoutEngine` が `INVALID_SIZE` を返すが、辺ラベルは配線後に値が揃っており、0 以下は呼び出し側の誤りとして指示書どおり構築時の例外にした。

## 3. 採用案の一覧と採らなかった案

ADR-0019 の未決定・検証事項のうち、14a の結果書 §5.2 の推奨案 (未決点 2、3a、3b、3c) を採用案として実装した。Javadoc (`EdgeLabelPlacer`、`EdgeLabelSpec`、`EdgeLabelWarningCode`) と設計書 [辺ラベルの配置 (配線後)](../design/engine/layout/edge-labels.md) の備考に「採択済みの ADR に規定がない。採用案として実装している (未決)」と明記した。

| 未決点 | 採用案 (実装) | 採らなかった案と理由 |
|---|---|---|
| 2 折返し幅 | 既定は折り返しなし (明示改行だけ保持)。`wrapWidth` に明示された幅があるときだけ、その幅で折り返す (図形ラベルの配置領域の幅による分割と同じ規則。幅と送り幅が等しければ収める)。線分長からは決めない | 線分長を折返し幅にする案。同じ文言でも経路によって行数が変わり、実描画領域の高さが変わる (「別線分への自動変更・縮小・切り詰めをしない」方針と、不足は警告で知らせる扱いが保てない) |
| 3a 有効な線分なし | 長さ 0 の線分 (`Segment.isDegenerate`。座標の完全一致) は候補から外す。候補がなければ `EDGE_LABEL_NO_USABLE_SEGMENT` で配置位置を返さない (防禦的)。文字列は `EdgeLabelSpec` に残る | 例外にする案。通常は届かない入力であり、配置 API は失敗を例外で返さない |
| 3b 斜線 | 主軸で扱う (\|dx\| ≥ \|dy\| なら水平、そうでなければ垂直)。パターンの辺 (ABOVE / BELOW、RIGHT / LEFT) をそのまま使い、警告 `EDGE_LABEL_DIAGONAL_SEGMENT` を返す。文字は回転しない | (1) 斜線を候補から外す案。全線分が斜線の FIXED で配置できなくなる。(2) 斜線ではパターンの辺を無視して既定側 (上 / 右) に置く案。上下左右は図上の方向 (ADR-0019 決定2) なので `BELOW` の意味は斜線でも定まる。パターンを `BELOW` に切り替えても斜線の下に置けないと、ADR-0019 決定3 の「ラベルと配線の重なり → 配置方向の異なるパターンを選ぶ」が斜線で使えなくなる |
| 3c 両端余白と不足判定 | 両端余白は導入しない (0)。不足は、主軸が水平なら「行の最大送り幅 > 線分長」、垂直なら「行ボックスの高さ (行高 × 行数) > 線分長」。等しければ不足にしない。超えても中央に置いて全文を返す | 両端に余白 (例 4 px) を置く案。短い線分で配置できないケースが増え、作図者が取れる対応がパターン選択に限られる (14a)。折り返した行の端が折れ点の先の線分に重なることは Scene 幾何検査 (ADR-0022 決定2 の工程 8) で扱う |

実装で分かったこと、推奨案から変えた点や補った点。

- **斜線の判定は座標の完全一致 (許容値なし)。** `Segment.isDegenerate` や `SelfOverlapAnalyzer` の区間の向きの分類 (09b) と同じにした。`Polyline.ORTHOGONAL_TOLERANCE` (1e-6) は AUTO の応答の検査用であり、レイアウトの分類に流用しなかった。配線結果に 1e-6 未満の誤差が残ると斜線として警告され得るが、配置位置は水平・垂直と同じになる (主軸の規則が同じため)。実配線で起きるかは未確認 (§9)。
- **斜線の中点は両端の中点、長さはユークリッド距離。** 間隔は中点からの水平 / 垂直距離であり、線分への垂直距離はこれより短い (cos θ 倍)。線分が斜めに走るためラベルと配線が重なり得るが、配置では避けず、警告と Scene 幾何検査に任せる。
- **「ラベル全体の領域」は行ボックスの集合 (送り幅 × 行高) にした。** 中央揃えと間隔をインクで決めると、空白だけの行や文字の種類によって位置が変わり、空白のみのラベルでは領域がない。ADR-0019 決定2 の例の「文字領域の中心の y が 75」はこの領域の中心で確認した。
- **垂直線分の左側 (`LEFT`) は各行の右端を線分に揃えた。** 行ごとに左端を揃えると短い行が線分から離れて間隔が行ごとに変わるため。
- **配置スペース不足の判定は位置を決めた後。** 不足でも位置は変えないため、判定を先にしても結果は同じだが、警告の文言に選択した線分 (索引・両端) と長さを入れるために選択の後に置いた。斜線と不足が重なるときは発生順 (斜線、次に不足) に返す (application が ADR-0023 決定4 で並べ替える)。
- **線分を選択する前に候補がなければフォントを読まない。** 図形ラベルの「ラベルのない図形だけならフォントを読み込まない」と同じ考え方。

## 4. 変更した契約

公開型の Javadoc (正本) と設計書を同じ変更で更新した。

| 場所 | 変更 |
|---|---|
| 新規 7 公開型 (`EdgeLabelPlacer`、`EdgeLabelSpec`、`EdgeLabelPattern`、`EdgeLabelResult`、`PlacedEdgeLabel`、`EdgeLabelWarning`、`EdgeLabelWarningCode`) | §2 のとおり。採用案 4 点は `EdgeLabelPlacer` のクラス Javadoc、`EdgeLabelSpec` の `wrapWidth`、`EdgeLabelWarningCode` の定数に「採択済みの ADR に規定がない。採用案 (未決)」を明記 |
| `LabelPlacer` (パッケージ私有) | リファクタリング (§5)。公開型への影響なし |
| `LayoutChecks` (パッケージ私有) | `requirePositive(double, String)` を追加 (有限かつ 0 より大きいこと)。既存の `requireFinite`・`requireNonBlank`・`copy` は変更なし |
| `LayoutDiagnostic` (Javadoc のみ) | 「辺ラベル配置では配置の不成立 (フォントが読めない、座標を表せない) だけを表し、`EdgeLabelResult.failure()` に入る。配置した上での注意は `EdgeLabelWarning` で返し、この型には入れない」を追加。成分 (code、subjectId、message)、`display()`、`LayoutDiagnosticCode` の 9 値は変えていない。severity は導入していない |
| `LayoutEngine` (Javadoc のみ) | 「辺ラベルはここでは扱わない。配線が確定した後に `EdgeLabelPlacer` が配置する。配線後に図形配置をやり直さない」を追加。ロジックの変更なし |
| `LabelLine` (Javadoc のみ) | 「図形ラベル (`PlacedLabel`) と辺ラベル (`PlacedEdgeLabel`) で共用する」を追加 |
| [layout/edge-labels.md](../design/engine/layout/edge-labels.md) (新規) | 辺ラベルの責務と境界、契約 (入出力の型、構築時の例外、結果の不変、配置の計算式の表)、処理 (7 手順)、守る条件 (11 条件)、警告と不成立の文言、備考 (採用案 4 点、パターンの Java の型、斜線と BELOW / LEFT、未確認)、関連資料 |
| [layout/types.md](../design/engine/layout/types.md) (新規) | 公開型の対応関係 (入力 → 出力 → 結び付けるもの → null を返す成分 の表とクラス図)。`layout/overview.md` の「2.3 入出力の型の関係」からクラス図 (約 190 行) を移し、辺ラベルの 7 型を加えた (§8) |
| [layout/overview.md](../design/engine/layout/overview.md) | 1.1 (辺ラベル配置の行)、1.2 (図に辺ラベルの配置を追加、段落に 1 文)、1.3 (辺ラベルの行を「重なりの検査は validation・scene、配置は `EdgeLabelPlacer`」に)、1.4 (辺ラベルの配置を「対応済み」に分離)、2.1 (辺ラベルの呼び出し例)、2.2 (索引 2 行)、2.3 (要約にして `types.md` へのリンク)、3.5 (辺ラベルの構築時例外)、3.6 (辺ラベルの入力)、4.2 (保証 3 行)、5.3 辺ラベルの警告 (新設)、6.2 (処理単位・スレッド安全性)、6.3、7。498 行 → 369 行 |
| [layout/labels.md](../design/engine/layout/labels.md) | 対象の文、責務と境界 (辺ラベルは `EdgeLabelPlacer`、計測と行の組み立てを共有)、処理の初頭 (`measure` / `position` の分け方)、備考の 1 行、関連資料 |
| [layout/developer-guide.md](../design/engine/layout/developer-guide.md) | 対象の文、責務と境界 (`EdgeLabelPlacer`、依存方向の図に `EdgeLabelPlacer` と公開型を追加)、責務の一覧 (2 行)、変更対象と確認する試験 (2 行)、処理 (辺ラベルはこの流れに入らない)、守る条件の冒頭、エラーの種別と文言 (1 行)、関連資料 |
| [索引](../design/engine/README.md) | layout (利用者向け) の対応状況、型の関係 (クラス図は `types.md`)、辺ラベルの行、守る条件・備考のリンク、layout (開発者向け) の型、節「layout (図形ラベル)」を「layout (ラベル)」にして辺ラベルの 3 行を追加 |
| [横断の概要](../design/engine/overview.md) | 主題の一覧 (layout の行、`types.md` と `edge-labels.md` の行を追加)、処理の段階と検査 (辺ラベルの配置の行)、その他のパッケージの `layout` |
| [application の概要](../design/engine/application/overview.md) | 2.2 の「辺ラベル配置に入力を渡す」と 2.3 の工程 6 の入力・出力・現行を実装した型名に。他の部分は変えていない |
| [engine/README.md](../../engine/README.md) | §2 の `layout` の行、§6 の冒頭とクラス一覧 (`layout` の 2 行)、「実装済みの動作」(辺ラベルの行)、「Layout の設計と実装 (13、13e)」に 15d の小節、「未検証」(1 行) |

## 5. 実装の要点

**`LabelPlacer` のリファクタリング (図形ラベルの結果は不変)。** 1 つのメソッドだった `place(LabelSpec, Rect)` から、計測と行の位置の組み立てを抽出した。

| メソッド | 内容 | 使う側 |
|---|---|---|
| `Measurement measure(String text, boolean wrap, double wrapWidth, double fontSize, double lineHeightScale)` | 明示改行 → 幅による分割 → 各行の送り幅 (論理矩形) とインク (視覚矩形) の計測。行の高さ、行ボックスの上端からベースラインまでの距離 `(lineHeight − ascent − descent) / 2 + ascent`、最大送り幅を返す | `place`、`EdgeLabelPlacer.place` |
| `Composed position(Measurement, double[] startXs, double firstTop)` | 行 i のベースライン `firstTop + i × lineHeight + topToBaseline`、`LabelLine` の並び、全行のインクを囲む最小矩形 (なければ null)。座標が有限でなければ null | 同上 |
| `PlacedLabel place(LabelSpec, Rect body)` (既存) | `measure` → 整列 (開始X は LEFT / CENTER / RIGHT、先頭行の上端は TOP / CENTER / BOTTOM。式は従来どおり) → `position` → `PlacedLabel(area, lines, ink)` | `LayoutEngine.Placer.placeLabel` |

- 計算式と演算の順序は変えていない (例: `areaX + (width - advance) / 2`、`areaY + (height - count * lineHeight) / 2`、`firstTop + i * lineHeight + topToBaseline`、インクの `startX + visual.getX()`)。既存試験の完全一致の期待値 (`PlacedLabel[area=Rect[x=-40.0, y=-48.0, ...], lines=[LabelLine[text=開始, start=Point[x=8.0, y=-9.44140625]], ink=Rect[x=9.140625, ...]]`) がそのまま成功する。
- `place` の事前条件 (フォントサイズ・行高倍率・配置領域の寸法が 0 より大きい、座標が有限) と、`null` を返す条件 (行の位置や実描画領域を有限値で表せない) は変えていない。`LayoutEngine.Placer.placeLabel` の呼び出し方も変わっていない。
- Java2D の型は `LabelPlacer` の中のレコード (`Measured` が `Rectangle2D` を持つ。パッケージ私有) に閉じたまま。
- `position` は `startXs` の長さが行数と違うと `IllegalArgumentException` (呼び出し側の誤り。到達しない)。

**`EdgeLabelPlacer.place` の処理** ([辺ラベルの配置 (配線後)](../design/engine/layout/edge-labels.md#処理))。候補 (長さ 0 を除く) → 選択 → 斜線の警告 → フォントの解決 (`FontUnavailableException` なら `failure`) → `measure` → 位置 (§3 の式) → `position` と `area` (非有限なら `failure`) → 配置スペースの警告。`AUTO` は「厳密に長いときだけ置き換える」で同長なら始点に近い方になる。

**`EdgeLabelResult` の構築時検査。** `edgeId` は空白でない。`warnings` は不変コピーで、各警告の `edgeId` は結果の `edgeId` と同じ。`failure` があれば `label` は null で、`failure.subjectId` は結果の `edgeId` と同じ。`label` が null なら `failure` か `EDGE_LABEL_NO_USABLE_SEGMENT` の警告がある。`label` があれば `failure` は null で `EDGE_LABEL_NO_USABLE_SEGMENT` はない。「配置したのに不成立」「配置していないのに理由なし」を呼び出し側が作れないようにするため (validation の `Diagnostic` が重大度とコードの一致を検査するのと同じ考え方)。

## 6. 試験

新しい試験クラス 2 つ (プロセスを起動しない)。既存の試験は削除・無効化していない。

| クラス | 試験名 | 受入試験 | 確認すること (期待値は手計算) |
|---|---|---|---|
| `EdgeLabelLayoutTest` | `AUTOは最長線分を選び_垂直線分の右側に文字領域の中心を揃える` | 1 | (0,0) → (100,0) → (200,0) → (200,150)。`segmentIndex` 2、`segment` (200,0) → (200,150)。開始X 204、上端 69 (= 75 − 12 / 2)、領域 `Rect(204, 69, 24, 12)`、中心 y 75 |
| 同上 | `FIRSTは始点側の最初の線分を選び_水平線分の上側に中心を揃える` | 1 | `segmentIndex` 0。開始 (38, −16 + 10.55859375)、領域 `Rect(38, -16, 24, 12)`、中心 x 50、下端 0 − 4 |
| 同上 | `LASTは終点側の最後の線分を選ぶ` | 1 | (0,0) → (100,0) → (100,100) → (200,100)。`LAST` は索引 2 (中心 x 150、上端 84)、`FIRST` は 0、同長 3 線分の `AUTO` は 0 |
| 同上 | `点列を逆にしても上下左右は図上の方向になる` | 1 | (200,150) → (200,0) → (100,0) → (0,0)。`AUTO` (索引 0、垂直) の `RIGHT` は `Rect(204, 69, 24, 12)`、`LEFT` は `Rect(172, 69, 24, 12)` (右端 196)。`LAST` (索引 2、(100,0) → (0,0)) の `ABOVE` は上端 −16、`BELOW` は上端 4 |
| 同上 | `同長なら始点に近い線分を選ぶ` | 2 | 100 と 100 の組 (水平→垂直、垂直→水平、逆順) で索引 0 |
| 同上 | `間隔はパターンで指定し_既定は4` | 2 | 間隔 10 で開始X 210、間隔 0 で領域 `Rect(38, -12, 24, 12)`。`DEFAULT.gap()` = 4 |
| 同上 | `文字列やフォントサイズを変えても選択線分は変わらない` | 3 | 5 種の文字列 × 3 種のフォントサイズ (8、12、24) で同じ点列は同じ索引。長文でも垂直線分は行ボックスの高さで判定するので警告なし。辺の選択 (BELOW / LEFT) でも同じ |
| 同上 | `長文は警告して中央に配置し_別線分に変えない` | 2 | 11 文字 (132) > 100 で `EDGE_LABEL_INSUFFICIENT_SPACE`、領域 `Rect(-16, -16, 132, 12)`、全文。132 = 132 なら警告なし。短い最初の線分 (20) と長い後続 (180): `FIRST` は索引 0 で警告、`AUTO` は索引 1 で警告なし。垂直線分 (長さ 20): 1 行の長文は警告なし (`Rect(4, 4, 132, 12)`)、3 行 (36 > 20) は警告 (`Rect(4, -8, 12, 36)`) |
| 同上 | `明示改行は常に保ち_折返しは明示された幅のときだけ行う` | 2 | 「承認\n申請」は 2 行、領域 `Rect(204, 63, 24, 24)`、ベースライン間隔 12。`wrapWidth` null は 1 行 (`Rect(204, 69, 48, 12)`)、24.0 は 2 行、23.0 は 4 行。折返し幅 48 は線分長 10 でも 1 行 (警告のみ) |
| 同上 | `空文字と空白だけのラベルはインクを持たない` | 2 | 空文字は `lines = [""]`、`ink` null、領域幅 0。空白 1 字は領域幅 6、`ink` null |
| 同上 | `直進する経由点は結合せず_2線分として長い方を選ぶ` | 2 | (0,0) → (50,0) → (200,0) は 2 線分。`AUTO` は索引 1 (中心 x 125)、`FIRST` は索引 0 (中心 x 25)。垂直でも同じ |
| 同上 | `斜線は主軸で扱って配置し_警告する` | 2 | (100,110) → (300,60) → (400,110)。索引 0 (長さ √(200² + 50²) ≈ 206.2)、\|dx\| 200 ≥ \|dy\| 50 で水平、`ABOVE` は `Rect(188, 69, 24, 12)`、`BELOW` は上端 89。警告は `EDGE_LABEL_DIAGONAL_SEGMENT` だけ (24 ≤ 206.2)。(100,100) → (120,300) は垂直、`RIGHT` は `Rect(114, 194, 24, 12)`、`LEFT` は `Rect(82, 194, 24, 12)`。45° は水平。斜線と不足の併発は発生順 |
| 同上 | `退化した線分は候補から外し_すべて退化なら配置しない` | 2 | (0,0) → (0,0) → (100,0) は索引 1 (`FIRST` も)。(0,0) → (100,0) → (100,0) の `LAST` は索引 0。全部退化は `label` null、`warnings = [EDGE_LABEL_NO_USABLE_SEGMENT]`、`failure` null |
| 同上 | `行の位置と実描画領域は図形ラベルの計測と一致する` | 3 | 辺ラベル (2 行、折返し幅 24) と、同じ開始X・同じ先頭行の上端に `LEFT` / `TOP` で置いた図形ラベルの `lines` と `ink` が完全一致。インクは領域の内側 |
| 同上 | `同梱フォントを読めないときはFONT_UNAVAILABLEを返し_線分がなければ読み込まない` | — | `failure.code` = `FONT_UNAVAILABLE`、`label` null、`warnings` 空、文言に原因。候補なしではフォントを読まない (呼び出し回数 1 のまま) |
| 同上 | `位置を有限値で表せなければUNREPRESENTABLE_COORDINATEを返す` | — | 中点 X が無限大になる点列で `failure.code` = `UNREPRESENTABLE_COORDINATE` |
| 同上 | `同じ入力から同じ結果になり_点列は入力を変えない` | 3 | 別インスタンスの結果が等しい。元のリストを `clear` しても `route()` は不変。`segment` は入力の点と等しい。辺 ID は結果と警告 (`display()`) に現れる。`place(null)` は `NullPointerException` |
| `EdgeLabelSpecTest` | `入力のnull_空白のID_2点未満の点列_0以下や非有限の値を拒否する` | — | `LabelSpec` は 0 以下を受け入れるのに対し、`EdgeLabelSpec` は拒否する。空文字と `wrapWidth` null は受理 |
| 同上 | `点列は不変コピーで_元のリストを後から変えても影響しない` | 3 | 元のリストを `clear` しても 2 点のまま。`route().clear()` は `UnsupportedOperationException` |
| 同上 | `配置パターンの既定はAUTO_上_右_間隔4で_負や非有限の間隔とnullを拒否する` | 2 | `DEFAULT` と `DEFAULT_GAP`。間隔 0 は受理 |
| 同上 | `列挙値は選択3種_水平2種_垂直2種_警告3種` | — | `name()` の並び (15e が文字列として引き継ぐ) |
| 同上 | `配置済み辺ラベルはnullと空の行リストと負の索引を拒否する` | — | `lines` は不変コピー |
| 同上 | `結果は配置の有無と警告_不成立の組合せを検査する` | — | §5 の規則の正当・不正 11 組。対象 ID の不一致。`isPlaced()`、`hasWarnings()` |
| 同上 | `警告はnullと空白を拒否し_表示はコードと辺IDと文言をつなぐ` | — | `display()` = `コード　[e]　文言` |

受入試験 (指示書) との対応。

| 受入試験 | 試験 |
|---|---|
| (0,0) → (100,0) → (200,0) → (200,150) で AUTO は第 3 線分、中心 y = 75。FIRST は第 1 線分、中心 x = 50。逆方向でも上下左右の意味を変えない | `AUTOは最長線分を選び…`、`FIRSTは始点側の最初の線分を選び…`、`点列を逆にしても上下左右は図上の方向になる`、`LASTは終点側の最後の線分を選ぶ` |
| 同長、指定 gap、長文、改行、ラベルなし、短い FIRST と長い後続線分。不足時も別線分を選ばず警告 | `同長なら始点に近い線分を選ぶ`、`間隔はパターンで指定し_既定は4`、`長文は警告して中央に配置し_別線分に変えない`、`明示改行は常に保ち_折返しは明示された幅のときだけ行う`、`空文字と空白だけのラベルはインクを持たない`、`直進する経由点は結合せず_2線分として長い方を選ぶ`、`斜線は主軸で扱って配置し_警告する`、`退化した線分は候補から外し_すべて退化なら配置しない` |
| 文字変更前後で経路・図形・選択線分が不変。図形ラベルの固定領域超過に警告を追加しない | `文字列やフォントサイズを変えても選択線分は変わらない`、`同じ入力から同じ結果になり_点列は入力を変えない`、`行の位置と実描画領域は図形ラベルの計測と一致する`。図形ラベルの既存試験 (`LabelLayoutTest` の `領域を超えても全文を返し_診断は0件` など) が期待値どおり成功することで、固定領域超過に警告を追加していないことを確認 |

追加した 24 件のうち、実装の誤りを検出できることを確認するため、最初の実装で 3 件 (期待値の誤り: 垂直線分で間隔を Y に適用した値、折返しない 2 行の領域 X、不要な索引の比較) が失敗し、期待値を手計算どおりに修正して成功した。実装側の修正は不要だった。

## 7. 検証

リポジトリルートで実行した。

| コマンド | 結果 |
|---|---|
| `mvn -f engine/pom.xml test -DexcludedGroups=integration` | BUILD SUCCESS。559 件、失敗 0、エラー 0、スキップ 0 (着手前 535 から +24) |
| `mvn -f engine/pom.xml clean verify` | BUILD SUCCESS。42 クラス、635 件、失敗 0、エラー 0、スキップ 0 (着手前 611 から +24。`EdgeLabelLayoutTest` 17、`EdgeLabelSpecTest` 7。`surefire-reports` の `tests` 属性の合計と一致)。結合試験クラスは `LibavoidEdgeRouterIntegrationTest` 21、`LibavoidEdgeRouterViaIntegrationTest` 13、`ViaFeasibilitySpikeTest` 15、`ViaVerificationSpikeTest` 8、`ViaMixedSpikeTest` 19 (変わらない)。約 43 秒 |
| `mvn -f engine/pom.xml javadoc:javadoc` | BUILD SUCCESS。16 warnings (着手前と同じ。すべて validation)。layout パッケージは 0 件 (新規 7 型を含む) |
| `git diff --check` | 指摘なし |
| `git status --short` | 変更 12 ファイル (`engine/README.md`、`docs/design/engine/` の 6 ファイル、`layout` の本番 5 ファイル) と新規 11 ファイル (`layout` の本番 7、試験 2、設計書 2)。`.vscode/` は最初から未追跡のままで触れていない。`docs/plans/14-15-progress.md` には触れていない |
| 設計書のタスク番号 | `grep -n -E '14a\|15[a-j]' docs/design/engine/layout/*.md docs/design/engine/README.md docs/design/engine/overview.md docs/design/engine/application/overview.md \| grep -v -E 'edge-labels-result\|contracts-result\|implementation-plan'` は 0 件 |
| 設計書の行数 | `layout/overview.md` 369、`layout/types.md` 246、`layout/edge-labels.md` 113、`layout/labels.md` 125、`layout/developer-guide.md` 169 |

## 8. `layout/overview.md` の分割の判断

着手前の `layout/overview.md` は 498 行で、辺ラベルの利用者向けの要点 (API の目的、索引、入出力、保証なし、警告) を追記すると 532 行になった。目安の 500 行を明確に超えるため節の分割を検討し、最も大きく独立した節「2.3 入出力の型の関係」のクラス図 (約 190 行) を新規の [layout/types.md](../design/engine/layout/types.md) に移した。

- **移したもの。** クラス図と、Spec と Placed の対応を述べる段落。`types.md` には辺ラベルの 7 型をクラス図に加え、対応関係を表 (入力 → 出力 → 結び付けるもの → null を返す成分) にした。`overview.md` の 2.3 は規則の要約 (5 文) を残し、`types.md` へのリンクを置いた (アンカー `#23-入出力の型の関係` は壊れない)。
- **`types.md` が「クラスごとの機械的な分割」に当たらない理由。** 型の一覧ではなく、型をまたぐ 1 つの規則 (どの入力型がどの出力型に対応し、何で結び付き、どの成分が null を返し、2 つの入口が `LabelLine` だけを共有するか) を 1 箇所に置く。変更の機会は公開型の追加・変更だけで、確認は `LayoutInputTest`・`LabelSpecTest`・`EdgeLabelSpecTest` が担う (文書規約「主題は変更理由と検証単位で区切る」)。`edge-labels.md` や索引に統合しなかったのは、図の大半が `LayoutInput` / `LayoutResult` の型であり辺ラベルの主題ではないこと、索引は「作業・疑問 → 読む節」の表でクラス図を置く場所ではないことによる。
- **文書規約との関係。** 規約は「Javadoc では確認できないもの (型の関係を示すクラス図、…) は `overview.md` に残す」とする。規約の 500 行の目安と両立しないため、規則の要約を `overview.md` に残し図だけを分ける形にした。索引・横断の概要・`edge-labels.md`・`developer-guide.md`・`engine/README.md` から `types.md` へのリンクを更新した。
- 統合 (図を `overview.md` に戻す) する場合は、2.3 の要約を `types.md` の本文と図で置き換え、索引の「入力と出力の型の関係」の行を `layout/overview.md#23-入出力の型の関係` に戻し、横断の概要の `types.md` の行を削除する (532 行 + 辺ラベルの型の分)。

## 9. 未検証事項

- 実プロセス (ELK・libavoid) の配線結果をこの API に渡していない (layout 単体)。水平・垂直の線分が座標の完全一致で分類されるか (1e-6 未満の誤差が残ると斜線の警告が出る)、実経路での選択線分・間隔・不足の警告の見え方、斜線でラベルと配線が重なる実例、折り返した行の端が折れ点の先の線分に重なる実例は、15j の結合試験と Scene 幾何検査で確認する。
- application からの呼び出し (AUTO・VIA の `Polyline.points()` と FIXED の点列から `EdgeLabelSpec.route` を組む処理、`EdgeLabelWarning` を `BuildDiagnostic` に変換する処理、辺 ID の一意性の保証) は 15e・15i。
- 折返し幅と配置パターンを registry・diagram からどう供給するか (ADR-0017 決定1 の属性「自動折り返しの有無」と折返し幅の対応、型ごとの名前付きパターンの定義形式) は registry の設計。
- 斜線の配置で、パターンが `BELOW` / `LEFT` のときに図上の下 / 左に置く扱いと、斜線の判定を座標の完全一致にした扱いが実図で適切か (ADR-0019 の改訂時に確認。§11)。
- 別 JDK・別 OS での計測値、SVG 描画との一致は図形ラベルと同じく未確認 ([図形ラベルの計測と配置](../design/engine/layout/labels.md#備考))。
- `EdgeLabelResult` の構築時検査のうち、警告や不成立の対象 ID が辺 ID と違う組合せは試験で起こしたが、`position` の `startXs` の長さ不一致は到達しないため試験していない。

## 10. 既存の文書やコードで見つかった矛盾

- `layout/overview.md` の 1.2・1.3 と `engine/README.md` の §2・§3 には `z >= 0` による `Node` / `Obstacle` への変換と「図の「回避対象」の辺 (固定経路の検査 → 自動配線)」の文言が残っている。ADR-0018・0020・0022 で改訂済みで、15f・15j の対象。本タスクは 1.2 の図に辺ラベルの配置を加えた行だけを触れ、これらの文言は書き換えていない。
- `layout/labels.md` の「経路に沿って位置を決める辺ラベルは対象外 (配線後。担当は application・scene の設計時に決める)」と `layout/overview.md` 1.3 の「経路上のラベル (辺ラベル) の最終配置 | 配線後。担当は application・scene の設計時に決める」は、ADR-0022 決定3 (配線後に layout の専用 API) が採択済みのため旧文言だった。実装に合わせて更新した。
- `application/overview.md` 2.2・2.3 の「辺ラベル配置の入力 (未実装)」を実装した型名に更新した。同書の 3.1「辺ラベルの条件」の「折返し幅は未決 (7. 備考)」と 7 の備考の行は、採用案で実装したが ADR では未決のままなので変えていない (指示書どおり 2.2・2.3 だけを変更)。

## 11. developer 拠点への引継ぎ事項 (ADR-0019 の改訂として記録すべき内容)

ADR-0019「未決定・検証事項」のうち、次を本タスクの採用案として実装した。ADR-0019 の差分 (例: ADR-0024) として記録するか判断を請う。

| 項目 | 採用した値 | 根拠 |
|---|---|---|
| 辺ラベルの折返し幅 | 既定は折り返しなし (明示改行だけ保持)。明示された幅があるときだけ、その幅で折り返す (図形ラベルの幅による分割と同じ規則)。線分長から決めない。幅の供給は「辺の型 → 個別の辺の上書き」(ADR-0017 決定1 の枠組み) | 同じ文言でも経路によって行数と実描画領域の高さが変わらないようにする (決定3 の「別線分への自動変更・縮小・切り詰めをしない」と、不足は警告で知らせる扱いを保つ) |
| 斜線 | 主軸 (\|dx\| ≥ \|dy\| なら水平、そうでなければ垂直) で扱い、線分の中点にパターンの辺どおりに置いて警告。文字は回転しない。パターンが `BELOW` / `LEFT` でも図上の下 / 左に置く (上下左右は図上の方向。決定2) | 斜線を候補から外すと全線分が斜線の FIXED で配置できなくなる (配置しないことは全文を失う)。既定側に固定すると決定3 の「配置方向の異なるパターンを選ぶ」が斜線で使えない。水平・垂直・斜線の区別は座標の完全一致 (許容値なし) |
| 有効な線分がない経路 | 長さ 0 の線分は候補から外し、候補がなければ警告 `EDGE_LABEL_NO_USABLE_SEGMENT` で配置位置を返さない (通常は届かない入力) | FIXED は検査で ERROR、AUTO・VIA は辺失敗になり、ADR-0022 決定4 で辺ラベル配置の前に停止するため |
| 配置スペース不足の判定式 | 水平線分 (主軸が水平の斜線を含む): 行の最大送り幅 > 線分長。垂直線分: 行ボックスの高さ (行高 × 行数) > 線分長。等しければ不足にしない | 送り幅で中央揃えする (決定2) ので、線分に沿った長さと比べる。垂直線分では線分に沿うのは行の積み重ねの高さ |
| 線分両端の余白 | 導入しない (0) | 余白を置くと短い線分で配置できないケースが増え、作図者が取れる対応がパターン選択に限られる (決定3)。折り返した行の端が折れ点の先に重なる場合は Scene 幾何検査で扱う |
| 配置パターンの型 (参考) | ADR-0019 決定2 の「名前付きの値」を、選択・水平・垂直の列挙と間隔の record として実装。既定は `EdgeLabelPattern.DEFAULT` (最長・上・右・4)。型が持つパターンの集合は registry が定義 | ADR-0017 決定1「配置パターンの定義とその構成値は型が定義可、出現・個別の辺は変更不可」に接続するため |

記録しない場合も、設計書 [辺ラベルの配置 (配線後)](../design/engine/layout/edge-labels.md#備考) の備考に「採択済みの ADR に規定がない。採用案で実装している (未決)」として残してある。ADR で採用された時点で、同書の備考から契約・処理の節へ移す。

## 12. 関連資料

- [15d-edge-labels.md](15d-edge-labels.md) (指示書)、[14-15-implementation-plan.md](14-15-implementation-plan.md) (全体計画)、[14a-contracts-result.md](14a-contracts-result.md) §5.2 (未決点の具体例と推奨案)、[15a-container-endpoints-result.md](15a-container-endpoints-result.md) (前のタスク)。
- [ADR-0019](../adr/0019-label-placement-policy.md) 決定1〜3、[ADR-0022](../adr/0022-application-policy.md) 決定3、[ADR-0017](../adr/0017-label-policy.md) 決定1・3・4・5。
- [辺ラベルの配置 (配線後)](../design/engine/layout/edge-labels.md)、[配置 (layout) の概要](../design/engine/layout/overview.md)、[配置 (layout) の入出力の型](../design/engine/layout/types.md)、[配置 (layout) 開発者向け](../design/engine/layout/developer-guide.md)、[図形ラベルの計測と配置](../design/engine/layout/labels.md)。
- [エンジン開発ガイド](../../engine/README.md) の「Layout の設計と実装 (13、13e)」の 15d の小節と「未検証」。
