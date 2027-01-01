# 配置 (layout)　開発者向け

対象　`io.github.tsuyoshioiwa.pdk.layout` を変更する人向けの説明。内部でどの型がどの責務を担い、要求が結果になるまでどう進み、変更時に何を守るかを示す。図形ラベルの計測・折り返し・配置の詳細は [図形ラベルの計測と配置](labels.md)、配線後の辺ラベルの配置は [辺ラベルの配置 (配線後)](edge-labels.md)。利用者向けの仕様は [layout/overview.md](overview.md)。
[エンジン設計の索引](../README.md) へ戻る。

## 責務と境界

- 呼び出し側は application。layout は diagram が参照を解決した図のモデルに相当する `LayoutInput` を受け取り、`LayoutResult` を返す。YAML や台帳の参照規則は知らない (ADR-0016 決定9)。
- 依存は geometry だけ。routing・validation には依存せず、`ConnectionPoint`・`RoutingMode` は layout 独自の型で、application が routing へ変換する。Java2D (`java.awt`) は `BundledFont` と `LabelPlacer` に閉じる。
- 判定の置き場所。配置指定の絶対座標化、接続方向の確定、図形ラベルの配置、診断の組み立ては `LayoutEngine` (内部クラス `Placer`)。未指定の接続方向の候補評価は `ConnectionResolver`。文字計測と行の位置の組み立ては `LabelPlacer` (図形ラベルと辺ラベルで共有。整列の規則は呼び出し側が持つ)。配線後の辺ラベルの線分選択と配置は `EdgeLabelPlacer`。同梱フォントの読み込みは `BundledFont`。入力値の検証は `LayoutChecks`。

```mermaid
flowchart TD
    APP["application"]
    GEO["geometry"]

    subgraph LAYOUT["layout"]
        LE["LayoutEngine / Placer"]
        EP["EdgeLabelPlacer"]
        CR["ConnectionResolver"]
        LP["LabelPlacer"]
        BF["BundledFont / FontSource"]
        TYPES["公開契約の型<br/>LayoutInput / LayoutResult / LabelSpec / PlacedLabel<br/>EdgeLabelSpec / EdgeLabelPattern / EdgeLabelResult / PlacedEdgeLabel"]
        J2D["java.awt (Java2D)"]
    end

    APP --> TYPES
    APP --> LE
    APP --> EP
    LE --> CR
    LE --> LP
    LE --> BF
    EP --> LP
    EP --> BF
    LP --> BF
    LP --> J2D
    BF --> J2D
    LE --> TYPES
    CR --> TYPES
    LP --> TYPES
    EP --> TYPES
    TYPES --> GEO
    CR --> GEO

    style LE fill:#1168bd,color:#fff
    style EP fill:#1168bd,color:#fff
    style LP fill:#1168bd,color:#fff
    style BF fill:#1168bd,color:#fff
```

矢印はソースコード上の依存方向を示す (呼び出しの流れではない)。`java.awt` から外へ出る矢印はない。`EdgeLabelPlacer` は `LayoutEngine` を呼ばず、配線後に入力 (`EdgeLabelSpec`) だけを受け取る (ADR-0022 決定3)。

### 責務の一覧

| 責務 | 担当する型 | 所属 | 設計書 |
|---|---|---|---|
| 入力の形と構築時検査 (null、空白 ID、非有限の寸法、AUTO への点列、絶対位置への基準)。不整合はここでは判定しない | `LayoutInput`、`ContainerSpec`、`ShapeSpec`、`EdgeSpec`、`PointSpec`、`LabelSpec`、`LayoutChecks` | layout | [契約](overview.md#3-入力仕様) |
| 結果の形。成立した要素だけを ID 順に、診断は対象ID順で返す | `LayoutResult`、`PlacedContainer`、`PlacedShape`、`PlacedEdge`、`LayoutDiagnostic` | layout | [契約](overview.md#4-出力仕様) |
| コンテナと図形の絶対矩形 (親から子へ、グリッド間隔 20)、辺の両端の参照解決 (図形とコンテナの共通の ID 空間)、点列の絶対座標化、失敗の診断と優先順 | `LayoutEngine` (`Placer.placeContainers` / `placeShapes` / `placeEdges` / `connectableBounds`) | layout | [入力仕様](overview.md#3-入力仕様)、[エラー](overview.md#5-エラー仕様) |
| 未指定の接続方向の確定 (候補ごとに接続点から参照点への線分で評価、同点は東・西・南・北、自己ループ)。図形とコンテナで同じ規則 | `ConnectionResolver` | layout | [方向の決め方](overview.md#33-方向の決め方) |
| 図形ラベルの計測、明示改行、幅による分割、整列、実描画領域の集約 | `LabelPlacer` (`place`。整列を含む図形ラベルの配置) | layout | [図形ラベルの計測と配置](labels.md#処理) |
| 計測 (明示改行、幅による分割、各行の送り幅とインク) と行の位置の組み立て (ベースライン、実描画領域)。図形ラベルと辺ラベルで共有 | `LabelPlacer` (`measure` / `position`) | layout | [図形ラベルの計測と配置](labels.md#処理)、[辺ラベルの配置 (配線後)](edge-labels.md#処理) |
| 配線後の辺ラベルの線分選択 (`AUTO` / `FIRST` / `LAST`)、線分の中央への配置、配置スペース不足・斜線・配置可能な線分なしの警告 | `EdgeLabelPlacer`、`EdgeLabelSpec`、`EdgeLabelPattern`、`EdgeLabelResult`、`PlacedEdgeLabel`、`EdgeLabelWarning` | layout | [辺ラベルの配置 (配線後)](edge-labels.md#契約)、[処理](edge-labels.md#処理) |
| ラベルの値の検査 (0 以下は `INVALID_SIZE`)、座標の表現不能、フォントの 1 回だけの解決と `FONT_UNAVAILABLE` | `LayoutEngine` (`Placer.hasValidSize` / `placeLabel`) | layout | [エラー](labels.md#エラーの種別と文言) |
| 同梱 IPAゴシックをクラスパスから読む。欠落・破損・読み取り失敗を文言で区別し、失敗を代替フォントで隠さない | `BundledFont`、`FontSource`、`FontUnavailableException` | layout (私有) | [フォントの読み込み](labels.md#フォントの読み込み) |

### 変更対象と確認する試験

変更した型ごとに、まず確認する代表的な試験。試験の期待値の由来は [エンジン開発ガイド](../../../../engine/README.md) の「Layout の設計と実装 (13、13e)」と各試験クラスのコメント。

| 変更対象 | 主な影響範囲 | 確認する試験 |
|---|---|---|
| `LayoutEngine` (`Placer`) の配置 | 絶対矩形、ID 順、順序への非依存、局所編集の影響範囲、辺の両端の参照解決 (図形とコンテナ、不明・重複・不成立の親) | `LayoutEngineTest`、`LayoutDiagnosticsTest` (`配置に失敗した親を持つコンテナと図形を接続先にした辺はUNKNOWN_SHAPEになる`、`図形とコンテナの同名IDは辺の両端にも解決せず_入力順によらない`) |
| `ConnectionResolver`、`resolveEnds` | 接続点と外向き (AUTO・VIA・FIXED、自己ループ)。図形とコンテナ (Pool・Lane の外周) の両方 | `LayoutConnectionTest` (`Poolの右辺中央と外のTaskを明示方向で双方向で結ぶ`、`同一コンテナのループは方式によらず図形と同じ規則で決まる` など)、`ConnectionResolverTest` |
| `LabelPlacer` | 行分割、整列、ベースライン、実描画領域。図形ラベルと辺ラベルで共有する計測 | `LabelLayoutTest`、`LabelReproducibilityTest`、`EdgeLabelLayoutTest` (`行の位置と実描画領域は図形ラベルの計測と一致する`) |
| `EdgeLabelPlacer`、`EdgeLabelSpec`、`EdgeLabelPattern`、`EdgeLabelResult`、`PlacedEdgeLabel`、`EdgeLabelWarning` | 線分の選択、図上の方向、中央揃えと間隔、不足・斜線・退化線分の扱い、折返し幅、構築時検査と不変性 | `EdgeLabelLayoutTest`、`EdgeLabelSpecTest` |
| `BundledFont`、`pom.xml` の resources | フォントの読み込み、欠落・破損、原本との一致 | `BundledFontTest`、`LabelLayoutTest` (`同梱フォントを読めないときは…`、`壊れたフォントを…`) |
| `LabelSpec`、`PlacedLabel`、`LabelLine`、`ShapeSpec`、`PlacedShape` | 構築時検査、ラベルなしの表現 | `LabelSpecTest`、`LayoutInputTest` |
| `LayoutDiagnosticCode` | 診断の種別と優先順 | `LayoutDiagnosticsTest`、`LabelLayoutTest` (`ラベルの値が0以下だと…`、`診断の優先順は…`) |

## 契約

利用者との契約 (入出力の型、要求の組み立て方、結果の受け取り方、保証範囲、エラーの種別と優先順) は [layout/overview.md](overview.md#2-利用方法) にあり、ラベルの型ごとの契約は [図形ラベルの計測と配置](labels.md#契約) にある。**内部実装の変更では公開契約を維持する。公開契約の変更を伴う場合は、Javadoc・利用者向け仕様・関連する設計書・試験を同じ変更で更新する。**

## 処理

`LayoutEngine.layout` の 1 回の配置。状態は `Placer` に閉じ、`LayoutEngine` は状態を持たない (複数スレッドから同じインスタンスを呼べる)。

```mermaid
flowchart TD
    IN(["LayoutInput"]) --> IDX["ID を数える<br/>重複 ID はすべて不成立 (DUPLICATE_ID)"]
    IDX --> PC["コンテナを親から順に配置<br/>UNKNOWN_PARENT / PARENT_CYCLE /<br/>INVALID_POSITION / INVALID_SIZE / UNREPRESENTABLE_COORDINATE"]
    PC --> PS["図形を ID 順に配置"]
    PS --> BODY{"本体は成立か?<br/>親、位置、寸法、座標"}
    BODY -- いいえ --> DIAG1["診断を返し、結果に含めない"]
    BODY -- はい --> LAB{"ラベルがあるか?"}
    LAB -- いいえ --> KEEP["PlacedShape (label = null)"]
    LAB -- はい --> LVAL{"ラベルの値は 0 より大きいか?<br/>フォントサイズ、行高倍率、配置領域"}
    LVAL -- いいえ --> DIAG2["INVALID_SIZE"]
    LVAL -- はい --> AREA{"配置領域の座標は有限か?"}
    AREA -- いいえ --> DIAG3["UNREPRESENTABLE_COORDINATE"]
    AREA -- はい --> FONT{"フォントは読めたか?<br/>初回だけ FontSource に問い合わせ"}
    FONT -- いいえ --> DIAG4["FONT_UNAVAILABLE<br/>別のフォントで代替しない"]
    FONT -- はい --> PLACE["LabelPlacer.place<br/>改行 → 分割 → 整列 → インクの集約"]
    PLACE -- "座標が有限でない" --> DIAG3
    PLACE -- "成立" --> KEEP
    KEEP --> PE["辺を ID 順に解決<br/>両端を配置済みの図形とコンテナから ID の完全一致で探す<br/>点列の絶対座標、両端の接続点と外向き"]
    PE --> OUT(["LayoutResult<br/>各リストは ID 順、診断は対象ID順"])

    classDef efail fill:#ef6c00,color:#fff
    class DIAG1,DIAG2,DIAG3,DIAG4 efail
```

- コンテナは「親が配置済みのものから順に」1 周で配置を決める。決まらなくなった時点で残った要素の親は必ず残った要素の中にいるため、親参照をたどって分類する。出発点の ID が再登場する要素は循環に参加しているので `PARENT_CYCLE`、別の ID が再登場する要素は循環の外側なので `UNKNOWN_PARENT` (直接の親が配置できなかった)。残りを一律に循環にすると、循環していない子孫まで当事者として報告される。
- 図形は ID 順に処理し、ある図形の成否は他の図形の位置に影響しない (辺は両端の図形またはコンテナが配置済みかだけを見る)。
- 辺の両端は `Placer.connectableBounds` が作る「配置済みのコンテナと図形の ID → 外接矩形」の写像から、ID の完全一致で引く (ADR-0020 決定1)。コンテナと図形は `indexShapes` で同じ ID 空間として数え、重複 ID はどちらにも配置されないため、曖昧な参照はなく、「図形を先に探す」ような検索順は使わない。親 (`parentId`) と点列の基準 (`frameId`) の参照はコンテナだけ (`containerBounds`) に限るため、この写像には入れない。
- 辺の処理順は 重複 ID (`DUPLICATE_ID`) → 接続元 → 接続先 (`UNKNOWN_SHAPE`) → 点列を先頭から順に (`UNKNOWN_FRAME` / `UNREPRESENTABLE_COORDINATE`)。両端と点列がすべて解決できて初めて `PlacedEdge` を作る。
- ラベルの処理順と計算方法は [図形ラベルの計測と配置](labels.md#処理)。ラベルの有無は本体の矩形と接続点に影響しない。
- 辺ラベルはこの流れには入らない。配線の確定後に application が辺ごとに `EdgeLabelPlacer.place(EdgeLabelSpec)` を呼ぶ (ADR-0022 決定2 の工程 6)。処理は [辺ラベルの配置 (配線後)](edge-labels.md#処理)。
- 辺の接続方向の決め方 (AUTO・VIA・FIXED、折れ点なし、自己ループ) は [方向の決め方](overview.md#33-方向の決め方)。`resolveEnds` は両端の外接矩形 (`Rect`) だけを `ConnectionResolver` に渡し、図形とコンテナを区別しない。

## 守る条件

処理を変更しても守る条件と、守らないと起きること。ラベル固有の条件は [図形ラベルの計測と配置](labels.md#守る条件)、辺ラベル固有の条件は [辺ラベルの配置 (配線後)](edge-labels.md#守る条件)。

| 条件 | 守らないと起きること |
|---|---|
| 配置は ID と親子関係だけから決まり、入力のリストの順序に依存しない。結果と診断は ID 順で返す | 同じ図を書き換えただけで他の図形の位置が変わり、利用者が座標を追えなくなる (13-layout-design.md §1、R9) |
| ある図形を追加・削除・変更しても、同じ定義や座標系を参照していない図形の位置は変えない。親を動かすと配下だけが追従する | 局所編集の影響範囲が読めなくなる (13-layout-design.md §1) |
| グリッド座標は間隔 20 で換算し、絶対位置は丸めず、端・接続点・ラベルを再スナップしない | 利用者が指定した座標と結果がずれ、配線の `Endpoint` が本体の辺上から外れる (ADR-0015 決定4) |
| 計算は `double`、グリッド座標は `int`。積は `double` で計算し、右端・下端を含めて有限かを調べる | `int` のオーバーフローで負の座標や無限大が結果に入る (R11) |
| 重複した ID の要素は先勝ちにせずすべて不成立にする | 成否が定義順に依存する (R9) |
| 不成立の要素は結果から除き、成立した要素は結果に残す。診断は 1 要素 1 件、呼び出し側は `code` で分岐する | 例外で全体が止まるか、文言に依存した呼び出し側が壊れる (ADR-0016 決定8) |
| 明示された接続方向を最優先にし、FIXED で折れ点の方向と矛盾しても修正しない | layout が利用者の指定を黙って書き換える (ADR-0002 決定9。検査は validation) |
| 辺の両端は図形とコンテナを区別せず、同じ `Rect` と `ConnectionResolver` の規則で解決する。コンテナは親配置後の `PlacedContainer.bounds()` をそのまま使い、座標を足し直さない | Pool・Lane の外周に接続できない、または図形とコンテナで規則が分かれて同じ形の矩形に別の接続点が返る。親の左上を二重に加えた接続点は本体の辺から外れる (ADR-0020 決定1) |
| 辺の両端の参照は ID の完全一致だけで解決し、重複 ID は配置結果に残さない。「図形を先に探す」検索順を書かない | 図形とコンテナの同名 ID があったとき、入力の順序で片方に接続する (先勝ち)。重複を `DUPLICATE_ID` にする契約 (3.4) と矛盾する |
| 親 (`parentId`) と点列の基準 (`frameId`) はコンテナだけから探す | 図形を親や基準に指定できて、子や点の座標が図形の左上を原点に変わる (3.1、3.2 に反する) |
| 端点が解決できない辺は `PlacedEdge` を作らず、接続元を先に調べて 1 辺 1 診断にする | 未設定の端点が routing に渡る、または 1 辺に複数の診断が出て優先順 (5.2) が崩れる |
| 未指定の方向は図形の中心からの方向ではなく、候補の接続点から参照点への線分で評価する | 横長の図形で右斜め上の折れ点に東を選び、最初の線分が図形の内部へ戻る (13e-layout-implementation.md §2) |
| 図形の寸法は型で確定し、ラベルの内容で変えない | ラベルを変えると配線結果が変わり、配線・描画の安定が失われる (ADR-0015 決定3) |
| `LayoutEngine` は状態を持たない。1 回の配置の状態は `Placer` に閉じる | 複数スレッドから同じインスタンスを呼んだときに結果が混ざる |
| routing・validation の型を layout に持ち込まない (`ConnectionPoint`、`RoutingMode` は独自の型) | layout が routing に依存し、依存方向の循環や ELK 固有の型の漏出が起きる (ADR-0016 決定9) |

## エラーの種別と文言

種別と発生条件、図形・辺ごとの優先順は利用者向けの [layout/overview.md](overview.md#5-エラー仕様)。開発者はどこで何を作るかを確認する。

| 作る場所 | 種別 | 文言の由来 |
|---|---|---|
| `Placer.indexShapes` | `DUPLICATE_ID` | 「ID が重複しているため、該当する要素を配置しない」。対象の ID は `LayoutDiagnostic.display()` が別に出すため文言には入れない。図形 (コンテナと図形の同じ ID 空間) は 1 ID 1 件 |
| `Placer.placeContainers` / `placeEdges` | `DUPLICATE_ID` | 辺は「該当する辺を配置しない」 |
| `Placer.placeContainers` / `diagnoseUnplacedContainers` | `UNKNOWN_PARENT`、`PARENT_CYCLE`、`INVALID_POSITION`、`INVALID_SIZE`、`UNREPRESENTABLE_COORDINATE` | 親の ID (親不明は「親 `x` が配置されていない」、循環は「親 `x` への参照が循環している」)、親を持つ要素の絶対位置、幅と高さ、「左上の座標を有限値で表せない」 |
| `Placer.placeShapes` | `UNKNOWN_PARENT`、`INVALID_POSITION`、`INVALID_SIZE`、`UNREPRESENTABLE_COORDINATE` | 「中心の座標を有限値で表せない」 |
| `Placer.hasValidSize` / `placeLabel` | `INVALID_SIZE`、`UNREPRESENTABLE_COORDINATE`、`FONT_UNAVAILABLE` | ラベルの値と座標、`BundledFont.load` が作るフォントの原因 ([図形ラベルの計測と配置](labels.md#エラーの種別と文言)) |
| `Placer.placeEdges` / `resolvePoints` | `UNKNOWN_SHAPE`、`UNKNOWN_FRAME`、`UNREPRESENTABLE_COORDINATE` | 接続元を先に調べる。両端は図形とコンテナを合わせた写像 (`connectableBounds`) に ID がなければ「配置されていない」。点列は先頭から順に |
| `EdgeLabelPlacer.place` | `EdgeLabelWarning` (`EDGE_LABEL_DIAGONAL_SEGMENT`、`EDGE_LABEL_INSUFFICIENT_SPACE`、`EDGE_LABEL_NO_USABLE_SEGMENT`。すべて WARNING)、`LayoutDiagnostic` (`FONT_UNAVAILABLE`、`UNREPRESENTABLE_COORDINATE`。不成立) | 選択した線分の索引と両端、主軸とパターンの辺、送り幅・行ボックスの高さ・線分長 ([辺ラベルの配置 (配線後)](edge-labels.md#エラーの種別と文言)) |

## 備考

- 親子が長く連なる入力では、コンテナの配置は 1 周で決まらない要素を繰り返すため、コンテナ数の 2 乗に比例する時間がかかり得る。循環の判定も残った要素ごとに親をたどすため同じオーダーで、緩和が止まった後の要素だけを対象にする。実図の規模では問題になっていない (未測定)。
- 出現での width / height / z / icon / label の上書きの要否、辺の型の既定値を個々の辺で上書きできる範囲は未決定 (ADR-0016 未決定・検証事項)。layout は解決済みの値を受け取るだけで、この決定に依存しない。
- 障害物の判定 (`shape.z > flow.z`。図形の `z >= 0` という境界は ADR-0018 決定1 でなくなった)、見出しを含むラベルを障害物から除外すること (ADR-0019 決定1)、z にかかわらず辺の両端に接続できること (ADR-0020 決定1) は採択済みで、application の配線計画 (`RoutingPlanner`。実装済み。[application 開発者向け](../application/developer-guide.md)) が実装する。layout は z を受け取らず、配置済みの図形・コンテナを区別せずに辺の両端へ解決するだけである。
- 別 JDK・別 OS でのフォントの計測値の一致、SVG 描画との一致は未確認 ([図形ラベルの計測と配置](labels.md#備考))。

## 関連資料

- 利用者向けの [layout/overview.md](overview.md) と [配置 (layout) の入出力の型](types.md) (公開型の対応関係のクラス図)。主題ごとの設計書は [図形ラベルの計測と配置](labels.md) と [辺ラベルの配置 (配線後)](edge-labels.md)。[横断の概要](../overview.md)、[座標と経路の値](../geometry.md)、[配線の入出力と公開契約](../routing/contract.md) (layout の出力を受け取る側)。
- ADR-0015 決定1〜5 (配置を原本に記録、20 単位のグリッド、寸法は型で確定、再整列しない)、ADR-0016 決定5・8・9・10 (ID、診断の扱い、layout の入出力、障害物の選別)、ADR-0017 決定1〜5 (ラベル)、ADR-0019 決定1〜3 (ラベルを最後に描く、辺ラベルの配置パターン、警告と調整)、ADR-0022 決定3 (辺ラベルは配線後に layout の専用 API で配置)、ADR-0002 決定6・9 (接続方向の指定と FIXED の向き)、ADR-0011 決定1 (ID の名前空間)、ADR-0020 決定1 (図形とコンテナの両方を辺の両端に解決する)。
- 実装前に決めた点と根拠は `docs/plans/13e-layout-implementation.md` §2、ラベルは `docs/plans/13e-2-label-layout.md`、実装レビューへの修正 (自己ループの両端明示、循環と親不明の分離、診断の表示) は `docs/plans/13f-layout-implementation-review.md`。実測と試験結果は [エンジン開発ガイド](../../../../engine/README.md) の「Layout の設計と実装 (13、13e)」。
