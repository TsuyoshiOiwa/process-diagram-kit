# 概要　依存方向と主題の一覧
対象　`io.github.tsuyoshioiwa.pdk` 配下の本番パッケージのうち、設計書がある `geometry`、`layout`、`routing`、`routing.libavoid`、`validation` (FIXED の配線前検査)、`application` を対象とする。`application` はビルドの入口 (図形配置から辺ラベル配置までの工程 3〜6 の接続と Scene 直前までの結果)、共通診断型と各工程の診断の変換・整列、辺ごとの障害物判定と配線グループの組立 (配線計画)、FIXED 検査のゲート、配線グループの実行と失敗の集約を実装済み ([application の概要](application/overview.md)、[application 開発者向け](application/developer-guide.md))。diagram の解決済みモデルからビルドの入力を組み立てる変換と、Scene 以降 (工程 7 以降) は未実装。他のパッケージは「その他のパッケージ」に一行で挙げる。
[エンジン設計の索引](README.md) へ戻る。

## 依存方向

```
layout ・ routing ・ validation ← application (ELK 固有の型と routing.libavoid には依存しない)
                                 ← application (geometry の Rect・Point・Polyline を持ち運ぶだけで、計算はしない)

geometry ← layout
    ↑
    └── routing ← routing.libavoid
         ↑
         └── validation (routing.libavoid には依存しない)
```

- 矢印は依存される側を指す (geometry ← layout: layout は geometry に依存する)。
- geometry は他のパッケージを呼ばない。「線分が矩形の内部を通るか」は geometry、「自分の接続点から指定方向へ出る区間なら許容する」(出口規則) と「接続方向に合っているか」は routing の `RouteConstraints` に置く。
- routing は geometry だけに依存する。`RouteConstraints` は配線エンジンに依存しない。
- routing.libavoid は routing と geometry に依存し、ELK 固有の型 (`ElkNode`、`ElkPort`、`ElkEdge` など) はここに閉じる。
- validation は routing (型と `RouteConstraints.forbiddenAreas`) と geometry (`Intersections`) に依存し、`routing.libavoid` には依存しない。斜線を許容する向きと出口の走査は validation に持つ。
- application は layout (`LayoutEngine`、`LayoutInput`、`LayoutDiagnostic`、配線計画では `LayoutResult` とその成分の `PlacedEdge`・`ConnectionPoint`、FIXED 検査のゲートでは `EdgeSpec`、ビルドの入口では辺ラベル配置の `EdgeLabelSpec`・`EdgeLabelPattern`・`EdgeLabelResult`・`EdgeLabelWarning`・`PlacedEdgeLabel`)、routing (`EdgeId`、`NodeId`、`Node`、`Endpoint`、`RouteRequest`、`RoutingRequest`、`EdgeRouter`、`RouteResult`、`RouteWarning`、`RoutingResult`)、validation (`Diagnostic`、`FixedRouteValidator` (`Request`、`Result`)、`FixedEdge`、`FixedEnd`) に依存し、各工程の診断を共通の `BuildDiagnostic` へ変換して整列する (ADR-0023 決定1)。geometry は `Rect` (本体の矩形) と `Point`・`Polyline` (経路の点列) を layout から routing・validation へ、また routing から application の確定経路や辺ラベル配置の入力へ持ち運ぶためにだけ使い、計算はせず、`routing.libavoid` と ELK 固有の型には依存しない (`EdgeRouter` は routing の公開インターフェースで、その実装は application の入力として受け取る。辺ラベル配置も `EdgeLabeler` を通して呼び、`EdgeLabelPlacer` の実装は入口が参照しない)。diagram の型にも依存せず、解決済みモデルの属性は出現 ID・辺 ID の写像と layout へ渡した `EdgeSpec` (`LayoutInput`) として受け取る (ADR-0022 決定1)。各パッケージが application の型を参照することはなく、依存は一方向である。[application の概要](application/overview.md#12-パッケージの位置付け) の図はデータの流れを示す。
- layout と routing は互いを呼び返さない。外部型は使用箇所で変換する。
- registry・diagram は validation に依存しない (ADR-0016 決定8)。参照不成立は diagram の参照解決で検出し、業務上の意味検査は行わない。
- layout は YAML や台帳の参照規則を知らず、diagram が解決した図のモデルだけを受け取る (ADR-0016 決定9)。依存は geometry だけで、routing・validation には依存しない。接続点と外向きは layout 独自の `ConnectionPoint` で返し、application が routing の接続点へ変換する。文字計測に使う Java2D (`java.awt`) は layout の `BundledFont` と `LabelPlacer` に閉じ、公開型には出さない (ADR-0017 決定4)。
- 実装間で共有する規則と、共有しないもの。

| 規則 | 置き場所 | 使う側 |
|---|---|---|
| 接続点が本体の指定辺上にあるか、接続点と一致するか (許容 1e-6) | `Endpoint.isOnEdge` / `matches` | AUTO の `EndpointValidator`、FIXED の `FixedEndChecker` |
| 禁止領域 (= 本体 + 余白) の計算。対象は `obstacle` が true の `Node` だけ | `Node.forbidden()`、`RouteConstraints.forbiddenAreas` | AUTO の検証、FIXED の検査 |
| 接続点の解決 (全 `Node`。通過可否を問わない) と、禁止領域・VIA 必須点・探索用バッファ (true の `Node` だけ) の分離 (ADR-0020 決定3) | `RoutingRequest.nodesById`、`RouteConstraints.forbiddenAreas`、`ElkGraphMapper.shapeBufferDistance` | routing の各検証、validation |
| 矩形の内部を通るか (境界は含まない) | `Intersections.crossesInterior` | AUTO の `RouteConstraints.check`、FIXED の `FixedIntrusionChecker` |
| 出口規則・接続方向 (直交前提) | `RouteConstraints.check` | AUTO のみ |
| 出口の許容 (斜線を許容、同一直線の判定) | `FixedIntrusionChecker` | FIXED のみ |

## 主題の一覧

| 設計書 | 対象 | 主要な型 |
|---|---|---|
| [座標と経路の値](geometry.md) | 座標・矩形・線分・折れ線・向きの値と内部交差の判定 | `Point`、`Rect`、`Segment`、`Polyline`、`Side`、`Intersections` |
| [配置 (layout) の概要](layout/overview.md) | 利用者向け。責務と対応状況 (配置指定の解決、接続点 (図形とコンテナ)、図形ラベル、配線後の辺ラベルは実装済み、配置領域の auto は未着手)、パッケージの位置付け (図)、利用方法 (呼び出し例、公開型の索引、入出力の型の関係の要約)、入力仕様 (グリッド座標、方向の決め方、ラベル)、出力仕様 (保証範囲)、エラー仕様 (診断のコードと優先順、辺ラベルの警告)、実行特性と制約 | `LayoutEngine`、`LayoutInput`、`ContainerSpec`、`ShapeSpec`、`LabelSpec`、`EdgeSpec`、`PointSpec`、`LayoutPosition`、`LayoutSize`、`LayoutResult`、`PlacedContainer`、`PlacedShape`、`PlacedLabel`、`LabelLine`、`PlacedEdge`、`ConnectionPoint`、`LayoutDiagnostic`、`EdgeLabelPlacer`、`EdgeLabelSpec`、`EdgeLabelPattern`、`EdgeLabelResult`、`PlacedEdgeLabel`、`EdgeLabelWarning` |
| [配置 (layout) の入出力の型](layout/types.md) | 利用者向け。公開型の対応関係 (クラス図)。図形配置 (`LayoutInput` → `LayoutResult`) と辺ラベル配置 (`EdgeLabelSpec` → `EdgeLabelResult`) の 2 つの入口と、共有する `LabelLine` | `LayoutInput`、`LayoutResult`、`LabelSpec`、`PlacedLabel`、`EdgeLabelSpec`、`EdgeLabelPattern`、`EdgeLabelResult`、`PlacedEdgeLabel`、`EdgeLabelWarning` |
| [配置 (layout) 開発者向け](layout/developer-guide.md) | 開発者向け。内部の責務の一覧 (どの型がどの責務を担うか)、1 回の配置の処理フロー、守る条件、エラーを組み立てる場所、変更対象と確認する試験 | `LayoutEngine` (`Placer`)、`EdgeLabelPlacer`、`ConnectionResolver`、`LabelPlacer`、`BundledFont`、`LayoutChecks` |
| [図形ラベルの計測と配置](layout/labels.md) | 開発者向け。ラベルの入出力の契約、計測条件 (同梱の IPAゴシック、送り幅とインク)、処理順 (明示改行、幅による分割、整列、実描画領域の集約)、フォントの読み込み、守る条件、エラーの文言、備考 | `LabelSpec`、`PlacedLabel`、`LabelLine`、`HorizontalAlignment`、`VerticalAlignment`、`LabelPlacer`、`BundledFont` |
| [辺ラベルの配置 (配線後)](layout/edge-labels.md) | 開発者向け。辺ラベルの入出力の契約、配置の計算式、処理 (線分の選択、斜線の主軸、計測、位置、配置スペースの判定)、守る条件、警告と不成立の文言、採用案 (折返し幅、斜線、退化線分、両端余白) の備考 | `EdgeLabelPlacer`、`EdgeLabelSpec`、`EdgeLabelPattern`、`EdgeLabelResult`、`PlacedEdgeLabel`、`EdgeLabelWarning`、`EdgeLabelWarningCode` |
| [配線 (routing) の概要](routing/overview.md) | 利用者向け。責務と対応状況 (設計と実装の区別)、利用方法 (呼び出し例、公開型の索引、型の関係)、入力仕様、出力仕様 (保証範囲)、エラー仕様、実行特性と制約 | `EdgeRouter`、`LibavoidEdgeRouter` と下の 3 主題の公開型 |
| [配線 (routing) 開発者向け](routing/developer-guide.md) | 開発者向け。内部の責務の一覧 (どの型がどの責務を担うか)、AUTO の処理フロー (フローチャート)、守る条件、エラーを組み立てる場所 | `LibavoidEdgeRouter` と下の主題の型 |
| [必須通過点 (VIA) の配線](routing/via.md) | 開発者向け。VIA の起動前検査、展開、復元・再検査、再探索 (処理フロー)、診断の文言、守る条件 | `ViaRouting`、`ViaPlan`、`ViaPreflight`、`IdIssuer`、`CandidateCursor`、`ViaOrderChecker`、`SelfOverlapAnalyzer` |
| [配線の入出力と公開契約](routing/contract.md) | 配線の要求・結果・失敗の種別、図形と接続点の型 | `EdgeRouter`、`RoutingRequest`、`RoutingResult`、`RouteRequest`、`RouteResult`、`Node` (`obstacle`)、`Endpoint`、`FixedRoute`、`EdgeId`、`NodeId`、`RouteFailureKind`、`RoutingFailureKind` |
| [経路の検証](routing/constraints.md) | 出口規則・接続方向・禁止領域の判定 (AUTO)、禁止領域の計算 (AUTO と FIXED で共有) | `RouteConstraints` |
| [ELK Libavoid との接続](routing/libavoid.md) | `EdgeRouter` の実装、ELK への変換、応答の検証、失敗の分類 | `LibavoidEdgeRouter`、`ElkGraphMapper`、`ElkLayoutInvoker`、`EndpointValidator`、`RouteValidator`、`LibavoidFailureClassifier` |
| [FIXED の配線前検査](validation/fixed.md) | 固定経路の成立条件 (ERROR) と禁止領域への侵入 (WARNING) | `FixedRouteValidator`、`FixedEndChecker`、`FixedIntrusionChecker`、`Diagnostic`、`DiagnosticCode`、`Severity`、`FixedEdge`、`FixedEnd`、`EdgeEnd` |
| [application の概要](application/overview.md) | 利用者向け。責務と対応状況 (設計と実装の区別。ビルドの入口 (工程 3〜6 の接続と Scene 直前までの出力)、共通診断型と変換・整列、辺ごとの障害物判定と配線グループの組立、FIXED 検査のゲート、配線グループの実行と失敗の集約は実装済み、diagram からの入力の組立と工程 7 以降は未実装)、パッケージの位置付け (図)、SVG 生成の工程 (1〜10) と各工程の入出力の対応、解決済みモデルが保持すべき情報、ID のルール、出力 (Scene 直前) と保証範囲、エラー仕様 (共通診断型、停止条件、実行順と表示順)、備考 (未決点) | `BuildPipeline`、`BuildInput`、`EdgeLabelCondition`、`EdgeLabeler`、`BuildResult`、`BuildDiagnostic`、`Severity`、`Phase`、`Diagnostics`、`RoutingPlanner`、`RoutingPlanInput`、`RoutingPlan`、`FixedGate`、`FixedGateInput`、`FixedGateResult`、`RoutingExecutor`、`RoutingExecutionInput`、`RoutingExecutionResult`。各工程の入出力は `LayoutInput`、`LayoutResult`、`FixedRouteValidator.Request`、`RoutingRequest`、`EdgeRouter`、`RoutingResult`、`EdgeLabelSpec`、`EdgeLabelResult` |
| [application 開発者向け](application/developer-guide.md) | 開発者向け。責務の一覧 (どの型がどの責務を担うか、依存方向)、ビルドの入口・入力・結果の契約 (呼び出すものと回数、停止条件、確定経路の統合、辺ラベル配置への渡し方と `EdgeLabeler` の境界、構築時の検査) と処理順、変換の対応表 (変換元の型 → phase、severity、code、targetIds、message)、整列の比較順 (5 項目)、配線計画の入力と結果の契約 (`nodes` の規則、順序、欠落の扱い)、障害物判定とグループ化の処理順、FIXED 検査のゲートの契約 (経路の組み立て、`FixedEnd`、要求の分け方、結果と順序) と処理順、グループ実行の契約 (呼び出し回数と順序、停止規則、結果、ルーターの応答の契約違反、期限なし、スレッド安全性) と処理順、守る条件、変更対象と確認する試験、ビルドの入口の形と `EdgeLabeler` の境界と辺ラベルの不成立の重大度の判断、辺ラベル配置の診断の拡張点と z・余白の欠落を例外にした判断、明示方向の有無の対応付けをゲートの入力に持たせた判断、ルーターの応答の契約違反を例外にした判断、`aborted` を独立した成分にした判断の備考 | `BuildPipeline`、`BuildInput`、`EdgeLabelCondition`、`EdgeLabeler`、`BuildResult`、`Diagnostics`、`BuildDiagnostic`、`Severity`、`Phase`、`RoutingPlanner`、`RoutingPlanInput`、`RoutingPlan`、`FixedGate`、`FixedGateInput`、`FixedGateResult`、`RoutingExecutor`、`RoutingExecutionInput`、`RoutingExecutionResult` |

未決定・未確認の事項は各設計書の「備考」に置く。

## 処理の段階と検査

application が順序を制御する。

| 段階 | 確認すること | 所在 |
|---|---|---|
| 配線前検査 (FIXED) | 固定経路の形式、明示した接続方向との整合性。成立条件と明示方向の矛盾は ERROR、禁止領域への侵入は WARNING | [FIXED の配線前検査](validation/fixed.md) |
| 自動配線 (AUTO) | 接続点の検証 (`INVALID_ENDPOINT`)、ELK への変換、`layout()`、失敗の分類 | [ELK Libavoid との接続](routing/libavoid.md)、[配線 (routing) の概要](routing/overview.md) |
| 配線前検査 (VIA) | 接続点の検証 (`INVALID_ENDPOINT`)、必須点の位置 (前の点・始点・終点と同じ地点、本体や第三者の禁止領域の内部)、座標の表現可能性。1 辺 1 理由、プロセスを起動しない | [必須通過点 (VIA) の配線](routing/via.md#起動前検査-viapreflightcheckviaroutingpreflight) |
| 配線結果の検査 (AUTO) | 始点・終点が接続点と一致すること、水平・垂直であること、長さ 0 でない区間があること、禁止領域の内部を通らないこと (出口規則で許容される区間を除く)、接続方向に合っていること | [経路の検証](routing/constraints.md)、[ELK Libavoid との接続](routing/libavoid.md) |
| 配線結果の検査 (VIA) | 区間ごと: 応答があること、有限、直交 (補正の前後)、長さ 0 でない区間、両端がポートに一致。連結後 (元の辺・元の図形): 接合の一致、出口規則・接続方向・禁止領域、必須点を指定順に通ること、正の長さの自己重複がないこと (あれば方向候補を変えて再探索、最大 16 起動)。点接触・自己交差・再訪は警告 | [必須通過点 (VIA) の配線](routing/via.md#復元再検査-viaroutingrestore) |
| 辺ラベルの配置 (配線後) | 確定経路の点列から線分を選び、中央に置く。配置スペース不足、斜線、配置可能な線分なしは警告 (配置は続行)。重なりの検査はしない | [辺ラベルの配置 (配線後)](layout/edge-labels.md) |
| 参照解決 | 未登録の型、不明な出現ID、親参照の循環 | diagram (未着手)。validation を呼ばない (ADR-0016 決定8) |
| Scene 幾何検査 | ラベルとの交差、重なり、はみ出し | validation (`GeometryValidator`)、scene |

業務上の接続可否 (フロー種別、通知の規約、到達可能性) は検査しない (ADR-0016 決定8)。

## その他のパッケージ

- `validation` の `GeometryValidator`。`Diagnostic` などの型は使える。業務上の意味検査 (`SemanticValidator`) は作らない (ADR-0016 決定8)。
- `layout`。diagram が解決した図のモデルから、型で確定した寸法と配置指定に基づく絶対矩形、接続点 (図形とコンテナの両端、未指定の接続方向) の確定、指定点列の絶対座標化、図形ラベルの各行の位置と実描画領域を実装済み ([配置 (layout) の概要](layout/overview.md)、[図形ラベルの計測と配置](layout/labels.md))。配線後の辺ラベルの配置は独立した入口 `EdgeLabelPlacer` で実装済み ([辺ラベルの配置 (配線後)](layout/edge-labels.md))。配置領域の auto は未着手。`Side` と `FixedEnd` は layout の出力を受けられる形になっている。
- `scene`。解決済みの図のモデル、LayoutResult、配線結果と検査済み固定経路から矩形・円・文字・アイコン・折れ線へ組み立てる。描画順は z の昇順、同値なら ID 順 (ADR-0016 決定7。ADR-0002 決定7 を改訂)。
- `render`。Scene を SVG などへ変換する。
- `diagram`。図の原本 `diagram.yaml` (出現、辺、配線方式 (AUTO / VIA / FIXED) と点列、任意の接続方向) と、registry を引いて参照を解決した図のモデル。参照不成立はここで検出する (ADR-0016 決定2〜4)。
- `registry`。図形・辺の型 (形状、既定寸法、z、スタイル) と具象要素。出現の座標は registry に入れない。`process` は廃止 (ADR-0016 決定1・2)。
- `application`。配線方式の振り分け、辺ごとの障害物の判定 (`shape.z > flow.z`、ADR-0018)、FIXED の Scene への渡し方、routing が扱えない指定の判定、診断の集約と続行・停止の判断。設計書は [application の概要](application/overview.md) (採択済みの ADR-0018〜0023 を反映)。共通診断型 `BuildDiagnostic` と、各工程の診断の変換・整列 `Diagnostics` は実装済み。辺ごとの障害物の判定と AUTO・VIA の配線要求のグループ化、FIXED を検査用のデータに分ける配線計画 (`RoutingPlanner`、`RoutingPlan`) と、FIXED を集合ごとに検査して診断を変換し ERROR なら探索へ進まないことを返す FIXED 検査のゲート (`FixedGate`、`FixedGateInput`、`FixedGateResult`) と、配線計画の探索グループを順に `EdgeRouter` (呼び出し側が差し替える) に渡して経路と診断を集約し、グラフ全体の失敗で即時中断するグループ実行 (`RoutingExecutor`、`RoutingExecutionInput`、`RoutingExecutionResult`) も実装済み ([application 開発者向け](application/developer-guide.md))。これらを順に呼んで図形配置から辺ラベル配置まで (工程 3〜6) をひとつの呼び出しでつなぎ、工程ごとに診断を集めて ERROR があれば次の工程を呼ばず、FIXED と AUTO・VIA の確定経路を辺 ID でまとめ、ラベル付きの辺を辺ラベル配置 (`EdgeLabeler`。本番は `EdgeLabelPlacer`) に渡し、整列した診断とともに Scene 直前の結果を返すビルドの入口 (`BuildPipeline`、`BuildInput`、`BuildResult`、`EdgeLabelCondition`、`EdgeLabeler`) も実装済み。ビルドの入口に実際の `LibavoidEdgeRouter` と `EdgeLabelPlacer` を渡し、共通例 P1 (Pool の外周への接続、Pool 内部の横断 (AUTO と VIA)、FIXED、2 種類の障害物集合、辺ラベル) を実プロセスで通したことを確認した ([結合試験の結果書](../../plans/15j-integration-result.md)。入力は解決済み相当)。diagram の解決済みモデルからビルドの入力を組み立てる変換、Scene の生成と Scene 幾何検査、SVG 出力 (工程 7 以降) は未実装。
- `cli`。コマンド、引数、出力形式、終了コード。

## 関連資料

- [エンジン設計の索引](README.md)、[文書・コメント規約](documentation-policy.md)。
- [エンジン開発ガイド](../../../engine/README.md) の「2. パッケージの責務」「3. 処理順と依存方向」(パッケージ全体の責務と処理順の図)、「6. 現在の実装状況」(ビルド・試験のコマンド、確認済み環境)。
- ADR-0001 (責務と依存方向)、ADR-0016 (ADR-0001 決定4 と ADR-0002 決定7 の差分。process の廃止、原本の階層、意味検査の扱い、描画順、障害物の選別)、ADR-0017 (ラベルの定義と図形ラベルの配置、同梱フォント)、ADR-0002 決定10 (振り分け)、ADR-0006 決定5 (判定の場所)、ADR-0009 決定12 (validation の依存)、ADR-0010 決定5 (検査処理の分割)。
