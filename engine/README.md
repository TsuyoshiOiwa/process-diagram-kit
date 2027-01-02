# process-diagram-kit エンジン開発ガイド

配置先は `engine/README.md`。Java 21を基準に、Mavenの単一モジュール内で責務を分ける。このガイドは起動・ビルド・試験の方法、実装状況、確認済み環境、実測の記録を担う。実装済みパッケージの現行の責務、処理の順序、契約、失敗の扱いは [エンジン設計の索引](../docs/design/engine/README.md) から主題別の設計書を参照する (設計書への移行は 11b〜11d。移行した節には設計書への案内と、実測・経緯だけを残す)。全体の設計はADR-0001と、その配線・描画の一部を改訂したADR-0002、原本と責務の境界を改訂したADR-0016に遡る。未着手パッケージのクラス名と内部APIは例であり、すべてを初回に作る必要はない。

## 1. 最初に見る場所

| engine/ からの相対パス | 内容 |
|---|---|
| `pom.xml` | Javaのリリース指定、依存版、ビルド、単体・結合試験の設定。ネイティブ実行ファイルの入手方法は別途記録する。 |
| `src/main/java/io/github/tsuyoshioiwa/pdk/` | 本番コードのルート。ルートパッケージは `io.github.tsuyoshioiwa.pdk`。 |
| `src/main/resources/` | JARに同梱する既定テーマなどの読み取り専用資源。利用者の台帳・図・生成物は混在させない。IPAゴシックとそのライセンス文書はここに置かず、`pom.xml` の resources がリポジトリの原本 (`../fonts/opentype/ipafont-gothic/ipag.ttf`、`../LICENSE.ipafont`) から JAR の `fonts/` に取り込む (13e-2、下記「Layout の設計と実装 (13、13e)」)。 |
| `src/test/java/io/github/tsuyoshioiwa/pdk/` | 本番コードのパッケージに対応したJUnitテスト。プロセス起動を伴う結合試験を区別する。 |
| `src/test/resources/` | 小さな入力例、期待する接続や座標、異常系データ。利用者の作業ファイルに依存させない。 |
| `target/` | Mavenの生成物、試験結果、試験用SVG。削除後に再作成できるものを置く。 |
| `README.md` | 開発の入口。実装の進行に合わせ、実行条件・コマンド・確認済み環境を更新する。 |
| `../docs/design/engine/README.md` | エンジン設計の索引。設計書の追加・更新、Javadoc とコメントの整理は [エンジン設計の索引](../docs/design/engine/README.md) を参照する。 |
| `../docs/design/engine/documentation-policy.md` | 文書・コメント規約。文書を追加・移動するとき、コメントを見直すときの置き場所と判断順。 |
| `../docs/adr/` | 設計判断 (ADR) の記録。現行の決定と改訂の関係は各設計書の「関連資料」から決定番号で引く。追記は developer のみ (AGENTS.md「ADRの運用」)。 |
| `../docs/plans/` | 作業の指示書と結果書。再現条件や実測の記録。現行仕様の確認には不要。 |

リポジトリ直下の `examples/` は人が読める利用例、`templates/` は作図のひな型、`schemas/` は外部入力の仕様を置く候補。既存の `lib/`、`scripts/`、`fonts/` は旧図の参照元でもある。必要な資源を新エンジンで使う場合は正本と同梱方法を決め、手作業で複製しない (フォントは 13e-2 で `pom.xml` の resources から取り込んだ)。

## 2. パッケージの責務

### 利用者の操作を受け付ける

| パッケージ | 担当する判断 | 型の例 |
|---|---|---|
| `cli` | コマンド名、引数、出力形式、標準出力と標準エラー、終了コード。処理結果を人間向けの文面やJSONに変換する。 | BuildCommand、CheckCommand |
| `application` | 図をビルドする、検査だけ行う、利用箇所を調べる、といった一連の処理。検証で停止する条件や出力先への保存を管理する。各工程の診断を共通の型へ変換して表示順に整列する (ADR-0023)。配置結果と解決済みの z・余白から辺ごとの障害物を判定し、AUTO・VIA を障害物集合ごとの配線要求にまとめ、FIXED を検査用のデータに分ける (ADR-0018・0020・0021・0023。探索はしない)。FIXED を集合ごとに検査し、診断を変換し、ERROR があれば探索へ進まない (ADR-0022 決定4。FIXED 検査のゲート)。配線計画の探索グループを順に `EdgeRouter` (呼び出し側が差し替え) に 1 回ずつ渡し、グラフ全体の失敗で即時中断し、辺失敗だけなら最後まで実行して失敗と警告を集約し、ERROR があれば確定経路を返さない (ADR-0021 決定2、ADR-0022 決定4、ADR-0023 決定3。グループ実行)。設計書は [application の概要](../docs/design/engine/application/overview.md) (利用者向け、14a で作成) と [application 開発者向け](../docs/design/engine/application/developer-guide.md)。共通診断型と変換・整列は実装済み (15e)。辺ごとの障害物判定と配線グループの組立は実装済み (15f)。FIXED 検査のゲートは実装済み (15g)。配線グループの実行は実装済み (15h)。ビルドの入口 (図形配置から辺ラベル配置までをひとつの呼び出しでつなぎ、工程ごとに ERROR があれば止める。ゲートの結果を見た続行・停止の制御と FIXED と AUTO・VIA の経路の統合を含む) は実装済み (15i)。実際の `LibavoidEdgeRouter` と `EdgeLabelPlacer` を渡した実プロセスでの結合を確認した (15j)。diagram の解決済みモデルから `BuildInput` を組み立てる変換と、Scene への集約 (工程 7 以降) は未着手。 | `BuildDiagnostic`、`Severity`、`Phase`、`Diagnostics`、`RoutingPlanner`、`RoutingPlanInput`、`RoutingPlan`、`FixedGate`、`FixedGateInput`、`FixedGateResult`、`RoutingExecutor`、`RoutingExecutionInput`、`RoutingExecutionResult`、`BuildPipeline`、`BuildInput`、`BuildResult`、`EdgeLabelCondition`、`EdgeLabeler`。(未着手) BuildDiagram、CheckDiagram |

CLI以外からも同じ処理を呼べるよう、applicationは終了コードやSystem.exitに依存しない。初期のファイル読込・YAML/JSON変換は `application.io` に集め、業務モデルへ変換する。ここは内部サブパッケージの候補で、独立モジュールは不要。

### 業務と図の指定を管理する

| パッケージ | 担当する判断 | 型の例 |
|---|---|---|
| `registry` | 図形・辺の型 (形状、既定寸法、z、スタイル) と具象要素 (型への参照、名称、アイコン) を管理し、IDから定義を引く (ADR-0016 決定2)。 | ComponentRegistry、ShapeType、ElementDefinition |
| `diagram` | 図の原本 `diagram.yaml`。出現 (参照する具象要素、親、位置)、辺 (両端の出現ID、型、配線方式 (AUTO / VIA / FIXED) と点列)、任意の接続方向を保持する。registry を引いて参照を解決し、形状・アイコン・スタイル・z を持つ解決済みの図のモデルを組む。参照不成立はここで検出する (ADR-0016 決定2〜4)。 | DiagramSpec、NodeSpec、EdgeSpec、RoutingSpec |

同じ具象要素 `TSK-001017` を `first` と `retry` の2箇所で参照できる。図内で一意なら具象要素 ID をそのまま出現 ID にできる (ADR-0016 決定5)。名称変更はregistry、再試行条件の変更と詳細図だけの位置変更はdiagram.yamlが担当する。単に処理を繰り返す場合は、同じ出現に戻る線でも表現できる。

`process` は廃止した (ADR-0016 決定1)。出現と接続関係は `diagram.yaml` が持つ。担当者の所属や通知先と Lane の並びの関係は検査しない。業務上の意味検査は実装せず、将来必要になれば diagram に置く (ADR-0016 決定8)。registry・diagram は validation に依存しない。

エッジの指定は配線方式、点列、接続方向の3つに分ける (ADR-0002 決定1・6・9)。配線方式は、全経路を自動配線する AUTO、必須通過点を指定してその間を自動配線する VIA、全折れ点を指定する FIXED である。点列は VIA なら必須通過点、FIXED なら全折れ点で、AUTO は持たない。接続方向は任意指定で、未指定なら layout が決める。FIXED では、向きを明示すれば固定経路との整合性を validation が検査し、未指定なら layout が固定経路の最初と最後の線分から向きを決める。明示した指定同士が矛盾しても自動修正せず、診断として返す。ADR-0001 決定3の「手動経由点」は、FIXED の全折れ点と VIA の必須通過点をまとめた表現だった。

### 座標と経路を求める

| パッケージ | 担当する判断 | 型の例 |
|---|---|---|
| `geometry` | 点、矩形、線分、折れ線、座標変換、交差・距離・包含を計算する。BPMNやエラーの重要度は知らない。現行の契約は設計書 [座標と経路の値](../docs/design/engine/geometry.md)。 | Point、Rect、Segment、Polyline、Side、Intersections |
| `layout` | 解決済みの図のモデルから、型で確定した寸法と配置指定 (20図内pxグリッド) に基づいて絶対矩形、接続点と向き、指定点列の絶対座標を求め、図形ラベルを計測・配置する。配線が確定した経路に辺ラベルを配置する (配線後の独立した入口。ADR-0019、ADR-0022 決定3)。実装済み。辺の両端は図形とコンテナ (Pool・Lane) のどちらにも指定でき、型ごとの接続可否は設けない (ADR-0020 決定1)。ラベルは同梱の IPAゴシックで計測し、領域を超えても全文を行として返す (ADR-0017)。図形の寸法は内容で変えない (ADR-0015、ADR-0016 決定9)。現行の契約は設計書 [配置 (layout) の概要](../docs/design/engine/layout/overview.md)、ラベルは [図形ラベルの計測と配置](../docs/design/engine/layout/labels.md) と [辺ラベルの配置 (配線後)](../docs/design/engine/layout/edge-labels.md)。 | `LayoutEngine` (`LayoutResult layout(LayoutInput)`)、`LayoutInput`、`ContainerSpec`、`ShapeSpec`、`LabelSpec`、`EdgeSpec`、`LayoutResult`、`PlacedShape`、`PlacedLabel`、`PlacedEdge`、`ConnectionPoint`、`LayoutDiagnostic`、`EdgeLabelPlacer` (`EdgeLabelResult place(EdgeLabelSpec)`)、`EdgeLabelSpec`、`EdgeLabelPattern`、`EdgeLabelResult`、`PlacedEdgeLabel`、`EdgeLabelWarning` |
| `routing` | グラフ単位で自動配線 (AUTO・VIA) するエッジの経路を求める。入力は向き付きで確定した接続点と図形 (すべて `Node`。通過可否 `obstacle` は要求ごとの判定結果で、どのノードも接続先になれる。ADR-0020)、失敗はグラフ全体とエッジ単位に分けて返す。現行の責務、契約、経路の検証、ELK との接続は設計書 [配線 (routing) の概要](../docs/design/engine/routing/overview.md) (利用者向け)、[配線 (routing) 開発者向け](../docs/design/engine/routing/developer-guide.md)、[配線の入出力と公開契約](../docs/design/engine/routing/contract.md)、[経路の検証](../docs/design/engine/routing/constraints.md)、[ELK Libavoid との接続](../docs/design/engine/routing/libavoid.md)。 | `EdgeRouter` (`RoutingResult route(RoutingRequest)`)、`RoutingRequest`、`RouteRequest`、`Endpoint`、`Node`、`RouteConstraints`、`FixedRoute`、`RoutingResult`、`RouteResult` |

座標系 (左上原点、右が正のX、下が正のY、単位は図内のpx) と、レーン相対座標を layout が図全体の座標に揃えることは設計書 [座標と経路の値](../docs/design/engine/geometry.md) の「契約」と [配線の入出力と公開契約](../docs/design/engine/routing/contract.md) の「責務と境界」に書いた。

layout 側の要件として、ラベルは文字列の送り幅とベースライン基準の描画領域を区別する。layoutが描画領域を計測し、routingには本体と余白を別に渡す (ADR-0006)。13e-2 で `PlacedLabel` (配置領域、各行のベースライン上の開始点、実描画領域) を実装した。ラベル (見出しを含む) は障害物にしない (ADR-0019 決定1)。余白は解決済みモデルの属性を application が `Node.margin` へそのまま渡す (配線計画で実装。下記「障害物判定と配線グループの組立 (15f)」。型の既定値は未決)。余白を禁止領域に加える場所、`Node` の通過可否 `obstacle` (辺と図形の z から application が要求ごとに決める。ADR-0018・0020)、固定経路の扱い (FIXED は検査のみで探索にも障害物にも入れない。ADR-0020 決定2。現行の `LibavoidEdgeRouter` は `fixedRoutes` を配線に使わない。ADR-0003 決定7) は [配線の入出力と公開契約](../docs/design/engine/routing/contract.md) の「図形」「固定経路」に書いた。

配線方式ごとの処理は application が振り分ける (ADR-0002 決定10)。routing は AUTO と VIA を受け持つ (`RouteRequest` の `viaPoints` が空かどうかで区別。ADR-0012。実装は下記「VIA の実装 (12)」)。application 側の振り分けと `RouteRequest` の組立は配線計画 (`RoutingPlanner`) で実装した (下記「障害物判定と配線グループの組立 (15f)」)。FIXED 検査の呼び出し (配線計画の FIXED のグループから `FixedRouteValidator.Request` を組み、ERROR なら探索へ進まない) は FIXED 検査のゲート (`FixedGate`) で実装した (下記「FIXED を検査し、エラー時は配線前に停止する (15g)」)。ルーターの呼び出し (配線計画の探索グループを順に `EdgeRouter` に 1 回ずつ渡し、結果と失敗を集約する) はグループ実行 (`RoutingExecutor`) で実装した (下記「グループ実行と結果・失敗の集約 (15h)」)。FIXED の経路と AUTO・VIA の経路を辺 ID でまとめ、辺ラベル配置へ渡す制御はビルドの入口 (`BuildPipeline`) で実装した (下記「ビルドの入口と工程の接続 (15i)」。実際のルーターと辺ラベル配置を使った実プロセスでの結合は下記「実プロセス結合試験と設計書の同期 (15j)」)。Scene への渡し方は未着手。

| 方式 | diagram の点列 | applicationの処理 | 自動配線との関係 |
|---|---|---|---|
| AUTO | なし (接続方向は任意) | 解決済みの接続点 (座標と向き) を渡す | `edges` に含める |
| VIA | 必須通過点 | `RouteRequest` の `viaPoints` に点列 (図全体の座標系、通過する順序) を入れて AUTO と同じ `edges` に渡す。成功時の警告 (`Routed.warnings()`) はグループ実行が `BuildDiagnostic` (WARNING) に変換する (15h)。Scene への渡し方は未着手 | 必須通過点をハード制約とする。通過できない場合はその辺だけの失敗 (`UNSATISFIABLE_CONSTRAINT`)。正の長さの自己重複は方向候補を変えて再探索する (最大 16 起動) |
| FIXED | 全折れ点 | 固定経路を検査し、変更せず確定経路として辺 ID でまとめる (FIXED 検査のゲートとビルドの入口。Scene への渡し方は未着手) | `edges` から除く。探索にも他の辺の障害物にも入れない (ADR-0020 決定2)。`fixedRoutes` に登録しても配線結果は変わらず、重複検査だけが行われる (現行の配線計画は `fixedRoutes` を空にする)。`LibavoidEdgeRouter` は `fixedRoutes` を配線に使わない (ADR-0003 決定7) |

VIA の契約と現行実装は [配線 (routing) の概要](../docs/design/engine/routing/overview.md) の「3.1 配線方式の扱い」、実装は [必須通過点 (VIA) の配線](../docs/design/engine/routing/via.md) に書いた。旧設計 (ADR-0002 決定10 の application による未対応判定) は一度も本番実装されていない。FIXED の検査は validation、検査済み FIXED の経路を AUTO・VIA の経路と辺 ID でまとめて後続へ渡すことは application が担い (配線計画、FIXED 検査のゲート、ビルドの入口で実装。Scene への渡し方は未着手)、routing は固定経路を変更しない。

### 結果を描画し、問題を説明する

| パッケージ | 担当する判断 | 型の例 |
|---|---|---|
| `scene` | 解決済みの図のモデル、LayoutResult、配線結果と検査済み固定経路から矩形・円・文字・アイコン・折れ線へ組み立てる (ADR-0016 決定9)。描画順、スタイル、元の出現IDや線IDを保持する。 | Scene、SceneBuilder、TextRun、PathElement |
| `render` | SceneをSVGなどの形式に変換する。XMLエスケープ、viewBox、出力形式に固有の属性を処理する。 | SvgRenderer |
| `validation` | 重複、はみ出し、線と文字の交差など、配置・配線・描画の幾何的な整合性を判定する。未解決参照は diagram の参照解決で、業務上の接続規則は検査しない (ADR-0016 決定8)。図ID、要素ID、検査コード、重大度、原因を返す。FIXED の固定経路の配線前検査を実装済み (ADR-0009、ADR-0010)。入出力、検査順、判定と重大度、診断は設計書 [FIXED の配線前検査](../docs/design/engine/validation/fixed.md)。GeometryValidator は未着手 | GeometryValidator、Diagnostic、DiagnosticCode、Severity、FixedRouteValidator、FixedEdge、FixedEnd |

描画順は scene が z の昇順、同じ z は ID の辞書順で確定する (ADR-0016 決定7。ADR-0002 決定7 を改訂)。大きい z が前面になる。Category・Position・Layer は廃止した。z の既定は型が持ち、application は辺ごとに `shape.z > flow.z` である図形・コンテナ (接続元・接続先も例外なく) をその辺の障害物にする (ADR-0018 決定1・2 が ADR-0016 決定10 を改訂。実装は下記「障害物判定と配線グループの組立 (15f)」)。辺の z を図形より大きくすると、辺は図形より前面に描かれ、その図形の上を通過できる (等しい場合も通過可能)。render は確定した描画順を変更せず、validation は描画順にかかわらず重なりや交差を検査する。描画順は配置と配線による重なり解消の代替にしない。

Sceneの文字列・改行・座標をrenderが変更すると、検査済みの矩形と実際の描画位置がずれる。文字が収まらない場合はlayoutの計測条件とrenderのフォント指定を比較する。検査結果の文面やJSONへの整形はcliで行う。

## 3. 処理順と依存方向

以下はデータの流れ。各パッケージが次の処理を直接起動する必要はない。applicationが順序を制御する。

```mermaid
flowchart TD
  R["registry (型と具象要素)"] --> B["diagram による参照解決"]
  Y["diagram.yaml"] --> B
  B --> C["配置と文字領域の確定"]
  C --> E["配線方式の振り分け (辺ごとの障害物の判定)"]
  E -->|FIXED| F["固定経路の検査"]
  E -->|AUTO / VIA| G["自動配線 (障害物集合ごとのグループ)"]
  G --> H["配線結果の検査"]
  F --> X["確定経路を辺 ID でまとめる"]
  H --> X
  X --> N["辺ラベルの配置"]
  B --> I["Sceneの組み立て"]
  C --> I
  X --> I
  N --> I
  I --> J["幾何検査"]
  J --> K["出力可否を判断"]
  K --> L["SVG出力"]
  K --> M["診断結果"]
```

検査は段階ごとに目的が異なる。FIXED は配線の前に検査を済ませ、変更せず Scene へ渡す (ADR-0002 決定1・10)。VIA は ADR-0012 で自動配線に加わった (12 で `viaPoints` を渡す。application は配線計画で VIA の点列を `RouteRequest` に渡し、グループ実行でルーターに渡す。下記「障害物判定と配線グループの組立 (15f)」「グループ実行と結果・失敗の集約 (15h)」)。固定経路は検査するだけで自動配線の回避対象にはしない (ADR-0020 決定2 が ADR-0002 決定10 の「回避対象」を改訂。現行の `LibavoidEdgeRouter` は `fixedRoutes` を配線に使わない。ADR-0003 決定7)。

「配置と文字領域の確定」から「辺ラベルの配置」まで (ADR-0022 決定2 の工程 3〜6) は、application のビルドの入口 (`BuildPipeline.run(BuildInput)`。下記「ビルドの入口と工程の接続 (15i)」) が呼び出す順序を制御する。工程ごとに診断を集め、ERROR が 1 件でもあれば次の工程を呼ばない (ADR-0022 決定4。配置の ERROR なら FIXED 検査も自動配線も呼ばず、FIXED 検査の ERROR なら外部プロセスを起動せず、配線の ERROR なら辺ラベル配置を呼ばず、確定経路とラベルは公開しない)。WARNING だけなら次の工程へ進む。どの場所で止まってもそれまでの診断は失われない。「Sceneの組み立て」以降 (工程 7〜10) は未実装で、図のとおりが設計上の順序である。

段階ごとの確認内容 (参照解決、配線前検査、配線結果検査、Scene幾何検査) と、AUTO と FIXED で共有する規則・共有しない規則は設計書 [概要](../docs/design/engine/overview.md) の「処理の段階と検査」「依存方向」に書いた。配線結果検査の違反がエッジ単位の失敗 (`UNSATISFIABLE_CONSTRAINT`) になることとその文言は [ELK Libavoid との接続](../docs/design/engine/routing/libavoid.md) の「エラーの種別と文言」、FIXED の検査が `RouteConstraints.check` の向きと出口の走査を使わずに共有する部分は [FIXED の配線前検査](../docs/design/engine/validation/fixed.md) の「責務と境界」に書いた。

- registryは座標、SVG、CLI、外部レイアウトエンジンを参照しない。diagramとregistryはSVG、CLI、外部レイアウトエンジン、validationを参照しない (ADR-0016 決定8)。参照の解決はdiagramが行い、applicationは読込と処理の順序を調整する。
- geometryからlayout・routing・validationを呼ばない。実装済みパッケージ間の依存方向と判定の置き場所 (出口規則と接続方向は routing の `RouteConstraints`、斜線を許容する向きと出口の走査は validation の `FixedEndChecker`・`FixedIntrusionChecker`) は設計書 [概要](../docs/design/engine/overview.md) の「依存方向」に書いた。validationは `routing.libavoid` に依存しない。
- layoutとroutingは互いを呼び返さない。layoutはYAMLや台帳の参照規則を知らず、解決済みの入力だけを受け取る (ADR-0016 決定9)。配線不能なら結果をapplicationに返し、固定座標を無断で変更しない。固定経路 (FIXED) は配線を通さず、検査を経て Scene へ渡す (現行の `LibavoidEdgeRouter` は回避に使わない。ADR-0003 決定7)。
- 外部型は使用箇所で変換する。例としてJava2Dはlayout、ELK Libavoidはrouting、JTSを使う場合はgeometryに閉じる。将来ELK Layeredを使う場合はlayoutが担当する。
- renderはSceneを受け取り、元のYAMLや台帳を読み直さない。validationは違反を報告し、入力を修正しない。

## 4. 実例　矢印が「公開可否判断」を横切る

1. layoutで対象ラベルの矩形とベースライン、図全体の座標への変換を確認する。
2. routingで禁止領域が渡されたか、配線方式 (AUTO / VIA / FIXED) の振り分けが正しいか、返却経路が矩形内に侵入したかを確認する。
3. geometryで区間ごとの交差を再現する。validationで線とラベルの所有者を特定し、許容接触の扱いを確認する。
4. Sceneの線と文字が正しければ、renderの座標変換、文字アンカー、フォントを調べる。

結果だけを見てSVGの座標を補正すると、再出力や他の形式で同じ不具合が残る。最初に期待とずれた段階へ回帰テストを追加する。

## 5. 初回PoCの完了条件

まず `geometry` と `routing`、対応するテストから始める。矩形は固定値で渡せるので、台帳、DSL、CLI、SVGの完成を待たずに配線可能性を検証できる。

- 始点 (100,110)、終点 (400,110)。A・B の間の注釈は本体が左上 (190,94)、幅120、高さ32、余白が上下左右に4で、禁止領域 (`forbidden()`) はXが186〜314、Yが90〜130になる。注釈は本体と余白を別に持つ `Node` (通過可否 `obstacle` は true。辺の端点にはならない) として渡す (ADR-0006 決定2、ADR-0020 決定3。当初は外部ラベルを障害物にしたが、ラベルは障害物にしない。ADR-0019 決定1)。
- 直線を与えると禁止領域への侵入を検出できる。迂回経路は向きにかかわらず、端点とノードが不変、全区間が水平または垂直、禁止領域の内部を通らなければ合格とする。
- 実際の配線プロセスを起動する結合試験と、経路を直接与える幾何の単体試験を区別する。外部プロセスが起動しなかった場合は結合試験を未検証とする。
- Maven設定後はリポジトリルートで `mvn -f engine/pom.xml verify` を実行する。結合試験が対象に含まれたか、試験レポートで件数とスキップを確認する。

設計判断は `docs/adr/0001-java-diagram-engine.md` と改訂の `docs/adr/0002-java-diagram-engine.md`、`docs/adr/0003-java-diagram-engine.md`、`docs/adr/0004-java-diagram-engine.md`、`docs/adr/0005-java-diagram-engine.md`、`docs/adr/0006-java-diagram-engine.md`、`docs/adr/0007-java-diagram-engine.md`、`docs/adr/0008-java-diagram-engine.md`、`docs/adr/0009-java-diagram-engine.md`、`docs/adr/0010-java-diagram-engine.md`、ID の名前空間・予約語・内部 ID の契約は `docs/adr/0011-id-policy.md` (ADR-0011)、VIA の公開契約・展開・方向規則・座標の許容範囲・再探索・警告は `docs/adr/0012-via-routing.md` (ADR-0012)、再探索の前進・診断、非直交の応答の分類、保護 VIA 辺の退行は `docs/adr/0013-via-routing.md` (ADR-0013。ADR-0012 の決定7・10・13 の差分)、配線ごとの障害物の扱いの再検討時期は `docs/adr/0014-application-routing.md` (ADR-0014)、図の配置を原本に記録し固定20単位のグリッドで位置を再現する方針は `docs/adr/0015-layout-policy.md` (ADR-0015)、process の廃止と原本の階層、描画順と障害物の選別を z で決める改訂は `docs/adr/0016-java-diagram-engine.md` (ADR-0016。ADR-0001 決定4 と ADR-0002 決定7 の差分)、ラベルの定義と上書き、図形ラベルの固定領域への配置、領域超過の扱い、IPAゴシックの JAR 同梱は `docs/adr/0017-label-policy.md` (ADR-0017)、図形と辺の z を比較して辺ごとに障害物を決める改訂は `docs/adr/0018-obstacle-policy.md` (ADR-0018。ADR-0016 決定10 の差分)、ラベルを最後に描き辺ラベルは配線後に配置する方針は `docs/adr/0019-label-placement-policy.md` (ADR-0019)、図形とコンテナを `Node` に統一し通過可否を接続可否から分ける改訂は `docs/adr/0020-routing-node-policy.md` (ADR-0020。ADR-0006 の型分離の差分)、application が障害物集合ごとに配線を実行し失敗を集める方針は `docs/adr/0021-routing-execution-policy.md` (ADR-0021)、工程間の変換と続行・停止は `docs/adr/0022-application-policy.md` (ADR-0022)、診断の統合と配線の実行順・表示順は `docs/adr/0023-diagnostic-policy.md` (ADR-0023)、辺ラベルの折返し幅・斜線・退化線分・不足判定と配置パターンの値は `docs/adr/0024-edge-label-placement.md` (ADR-0024。ADR-0019 の未決定・検証事項の差分)、探索用バッファの対象・`FIXED_END_NOT_CONNECTABLE` の削除・接続点の仮想要素の内部 ID と同じ接続点に戻る自己ループの実測は `docs/adr/0025-routing-node-migration.md` (ADR-0025。ADR-0006 決定6・ADR-0010 決定4・ADR-0011 決定6 の差分と ADR-0003 決定3 の実測)、application の入口と停止条件の具体化と余白を出現の属性として渡すことは `docs/adr/0026-application-build-pipeline.md` (ADR-0026。ADR-0016 決定2・ADR-0021 決定2・ADR-0022・ADR-0023 の補足)、開発手順は `.opencode/skills/pdk-engine-dev/SKILL.md` を参照する。パスはリポジトリルート基準。


## 6. 現在の実装状況 (2026-12-30)

フェーズ1 (geometry / routing) の配線を実装し、固定ノード間の直交配線を ELK Libavoid で通した段階。返却経路の検証まで含めて試験している。layout は配置指定の解決と接続点の確定 (13e-1・13e-3)、図形ラベルの計測・配置 (13e-2) を実装した (2026-12-31、下記「Layout の設計と実装 (13、13e)」)。コンテナ (Pool・Lane) の外周を辺の両端に指定できるようにした (15a、同日、同節)。配線後の辺ラベルの配置 API を実装した (15d、同日、同節)。application は共通診断型と各工程の診断の変換・整列を実装した (15e、2027-01-01、下記「共通診断型と表示順の実装 (15e)」。設計書は 14a で [application の概要](../docs/design/engine/application/overview.md) を作成した)。scene、render、diagram、registry、cli は未着手。`process` は廃止した (ADR-0016 決定1)。validation は FIXED の固定経路の配線前検査だけを実装した (2026-12-29、ADR-0009。下記「固定経路の検査 (08)」)。その改善 (角のポートと明示方向、重大度の一元化、辺ごとの結果、検査処理の分割) は 2026-12-29 に実装した (ADR-0010。下記「固定経路の検査の改善 (08a)」)。VIA (必須通過点) の実現性は 2026-12-29 に実プロセスで調査した (設計は未採用。試作はテスト用の範囲。下記「VIA の実現性の調査 (09)」、結果書 `docs/plans/09-via-review.md`)。その検証 (09a。通過順判定器の誤受理の修正、縦方向と水平・垂直の混在、方向規則・座標の桁数・自己重複の 3 点の推奨案、混在時の失敗の切り分け) も同日に行った (下記「VIA の適用範囲の検証 (09a)」、結果書 `docs/plans/09a-via-review.md`)。09a のレビューが見つけた試作の不具合 (微小な斜線の自己重複、符号付きゼロによる通過回数、AUTO と VIA の交互順、生成 ID の衝突) は 2026-12-30 に修正した (下記「VIA の試作の修正 (09b)」、結果書 `docs/plans/09b-via-review.md`)。そのレビューが見つけた「元の図形にない ID への端点参照が仮想ノード追加後の検査を通る」問題も同日に修正し、ID の契約差 (図形と辺の同名) を記録した (下記「VIA 試作の端点参照の検証 (09c)」、結果書 `docs/plans/09c-via-review.md`)。実測に基づく判断は `docs/adr/0003-java-diagram-engine.md` (端点の補正は `docs/adr/0004-java-diagram-engine.md`、再現性の検証範囲の訂正は `docs/adr/0005-java-diagram-engine.md`)。障害物の型と余白の設計判断は `docs/adr/0006-java-diagram-engine.md` で、図形の型分離 (`RoutingShape` / `Node` / `Obstacle`)、本体と余白の分離、出口規則と接続方向の検証 (`RouteConstraints`)、探索用バッファは 2026-12-28 に実装した (実装記録は `docs/adr/0007-java-diagram-engine.md`、計画 `docs/plans/07-obstacle-implementation.md`)。そのレビューで見つかった `RouteConstraints` の誤受理 2 件 (有効な区間がない経路、同じノードの両端での余白内の折り返し) は 2026-12-29 に修正した (`docs/adr/0008-java-diagram-engine.md`、計画 `docs/plans/07a-route-constraints-fix.md`)。ID の名前空間・予約語・内部 ID の契約は 2026-12-30 に決めた (`docs/adr/0011-id-policy.md`、下記「ID の採番・名前空間・互換性 (10)」)。これは設計判断の記録で、本番コードは変わっていない。現行の `RoutingRequest` の受理範囲はそのまま。試作 `ViaCandidateA` の予約を契約に合わせる変更と受入試験は 12 (本実装) で行う。VIA の正式仕様 (公開契約、起動前検査、展開と方向規則、座標の許容範囲、再探索の起動数上限、警告の保持) は 2026-12-30 に決めた (`docs/adr/0012-via-routing.md`、下記「VIA の設計 (11)」、結果書 `docs/plans/11-via-design-review.md`)。これも設計判断の記録で、本番コードは変わっていない。コミット後の第 3 回レビューでは、再探索の前進 (試行の前に候補を進める)、非直交の応答の分類 (グラフ全体)、最良試行の診断 (公開した試行の結果と辺ごとの回数)、保護 VIA 辺の退行を `docs/adr/0013-via-routing.md` (ADR-0013。差分のみ) で改訂した (下記「VIA の設計 (11)」)。本番コードは変わっていない。VIA (必須通過点) を ADR-0011・0012・0013 に従って本番コードに実装した (2026-12-31。下記「VIA の実装 (12)」、結果書 `docs/plans/12-via-review.md`)。そのレビューが見つけた公開時の判定 (再探索の対象外の辺の自己重複)、所見から必須点への追跡、復元時の分割辺の再計算の 3 点は同日に修正した (下記「VIA の実装 (12)」の「レビュー修正 (12a)」、結果書 `docs/plans/12a-via-review.md`)。Layout の設計は ADR-0015・0016 に決定し、設計書は `docs/plans/13-layout-design.md` に置いた (2026-12-31、下記「Layout の設計と実装 (13、13e)」)。本番コードは layout パッケージの新設だけで、geometry・routing・validation は変えていない。13e-2 の図形ラベルは ADR-0017 に決定し、layout パッケージと `pom.xml` (IPAゴシックの同梱) だけを変えた (同日、下記「Layout の設計と実装 (13、13e)」)。図形を `Node` に統一し、通過可否を接続可否から分けた (15b、2027-01-01、下記「Node への統一と通過可否の分離 (15b)」)。通過可能なノードの本体を探索用の矩形に渡さず、使う接続点に仮想要素を置くことで、Pool の外周への接続と Pool の内部の横断を同じグラフで配線できるようにした (15c、同日、下記「通過可能な接続先の実装 (15c)」)。application の辺ごとの障害物判定と配線グループの組立 (探索はしない) を実装した (15f、2027-01-02、下記「障害物判定と配線グループの組立 (15f)」)。FIXED を障害物集合ごとに検査し、診断を共通型へ変換し、ERROR があれば探索へ進まない FIXED 検査のゲートを実装した (15g、同日、下記「FIXED を検査し、エラー時は配線前に停止する (15g)」)。application の配線グループの実行 (配線計画の探索グループを順に `EdgeRouter` に 1 回ずつ渡し、グラフ全体の失敗で即時中断し、辺失敗と警告を集約する。ルーターは偽の実装で確認) を実装した (15h、同日、下記「グループ実行と結果・失敗の集約 (15h)」)。application のビルドの入口 (図形配置 → FIXED 検査 → 配線 → 辺ラベル配置をひとつの呼び出しでつなぎ、工程ごとに診断を集めて ERROR があれば次の工程を呼ばず、FIXED と AUTO・VIA の確定経路を辺 ID でまとめ、ラベル付きの辺を確定経路つきで辺ラベル配置に渡し、整列した診断とともに Scene 直前までの結果を返す。配線は偽のルーターで確認) を実装した (15i、同日、下記「ビルドの入口と工程の接続 (15i)」)。共通例 P1 を実座標で構成し、ビルドの入口に実際の `LibavoidEdgeRouter` と `EdgeLabelPlacer` を渡して図形配置から辺ラベル配置までを実プロセスで通した。端点・方向・禁止領域・必須点の順序・固定経路の不変・ラベルの位置・診断を検査し、入力を逆順にした場合と別 JVM での 2 回の結果 (グループの辺順と診断、経路の点列、ラベル) が同じことを確認した (15j、同日、下記「実プロセス結合試験と設計書の同期 (15j)」)。

- Maven 座標は groupId `io.github.tsuyoshioiwa`、artifactId `pdk-engine`、version `0.1.0-SNAPSHOT`。ルートパッケージは `io.github.tsuyoshioiwa.pdk`。
- 作成済みのクラスは次のとおり。ADR-0001 の開発順序に従い、他のパッケージは必要になった段階で追加する (空ディレクトリは Git に現れない)。

| パッケージ | クラス | 状況 |
|---|---|---|
| `geometry` | `Point`、`Rect`、`Polyline`、`Side`、`Segment`、`Intersections` | 座標値の検証、`right()` / `bottom()` / `expand()` / `contains()`、`isOrthogonal()`、`segments()`。`Intersections.crossesInterior` は線分 (または折れ線) が矩形の内部を通るかだけを判定し、境界に触れるだけなら交差としない |
| `layout` | `LayoutEngine`、`LayoutInput`、`ContainerSpec`、`ShapeSpec`、`LabelSpec`、`HorizontalAlignment`、`VerticalAlignment`、`EdgeSpec`、`PointSpec`、`LayoutPosition`、`LayoutSize`、`ShapeKind`、`RoutingMode`、`LayoutResult`、`PlacedContainer`、`PlacedShape`、`PlacedLabel`、`LabelLine`、`PlacedEdge`、`ConnectionPoint`、`LayoutDiagnostic`、`LayoutDiagnosticCode`、`EdgeLabelPlacer`、`EdgeLabelSpec`、`EdgeLabelPattern`、`EdgeLabelResult`、`PlacedEdgeLabel`、`EdgeLabelWarning`、`EdgeLabelWarningCode` | 配置指定の解決 (13e-1) と接続点と外向きの確定 (13e-3) を実装 (ADR-0015、ADR-0016 決定9)。`LayoutEngine.layout(LayoutInput)` が `LayoutResult` を返す。コンテナと図形の絶対矩形は親から子の順にグリッド間隔 20 で解決し、出力と診断は ID 順。不成立の要素は結果から除き `LayoutDiagnostic` で返す。辺の両端は配置済みの図形とコンテナ (Pool・Lane) を ID の完全一致で解決し (15a、ADR-0020 決定1)、`PlacedEdge.sourceId` / `targetId` が `containers` / `shapes` のどちらを指すかは呼び出し側が ID で照合する。未指定の接続方向は候補ごとに接続点から参照点への線分で評価し、同点は東・西・南・北の順。図形ラベルの計測・折り返し・配置 (13e-2) を実装 (ADR-0017)。`ShapeSpec.label` (`LabelSpec`) を受けた図形は `PlacedShape.label` (`PlacedLabel`) に各行のベースライン上の開始点と実描画領域を持つ。ラベルは本体の矩形と接続点を変えず、領域を超えても診断を出さない。ラベルの値が 0 以下は `INVALID_SIZE`、同梱フォントを読めなければ `FONT_UNAVAILABLE`。配線後の辺ラベルの配置 (15d) を実装 (ADR-0019、ADR-0022 決定3)。`EdgeLabelPlacer.place(EdgeLabelSpec)` が 1 辺の `EdgeLabelResult` (`PlacedEdgeLabel`、警告 `EdgeLabelWarning`、不成立 `LayoutDiagnostic`) を返す。点列の隣接 2 点を 1 線分とし、配置パターン `EdgeLabelPattern` (選択 `AUTO` / `FIRST` / `LAST`、上 / 下、右 / 左、間隔。既定 `DEFAULT` = 最長・上・右・4) で選んだ線分の中央に置く。上下左右は図上の方向。不足・斜線は警告して配置し、別線分に変えない |
| `layout` (パッケージ私有) | `ConnectionResolver`、`LabelPlacer`、`BundledFont`、`FontSource`、`FontUnavailableException`、`LayoutChecks` | 候補の評価 (AUTO・VIA・FIXED、折れ点なし、自己ループ)、文字計測と行の位置の組み立て (`measure` / `position`。図形ラベルと辺ラベルで共有。Java2D はここに閉じる)、JAR 内の IPAゴシックの読み込み (`/fonts/ipag.ttf`。欠落・破損・読み取り失敗を文言で区別)、入力値の検証 |
| `routing` | `EdgeRouter`、`RoutingRequest`、`RoutingResult`、`RouteRequest`、`RouteResult`、`RouteWarning`、`RouteWarningKind`、`Endpoint`、`Node`、`RouteConstraints`、`FixedRoute`、`EdgeId`、`NodeId`、`RouteFailureKind`、`RoutingFailureKind` | 入出力の型を実装。`EdgeRouter` は `RoutingResult route(RoutingRequest)`。結果は sealed interface (`RoutingResult.Completed` / `Failed`、`RouteResult.Routed` / `Failed`)。`RouteRequest` の第 4 成分 `viaPoints` (空なら AUTO)、`Routed` の第 3 成分 `warnings` (VIA の警告)。図形は 1 つの型 `Node(NodeId id, Rect body, double margin, boolean obstacle)` で、`obstacle` が true のノードだけが禁止領域 `forbidden()` = `body.expand(margin)` を持つ (ADR-0020 決定3。下記「Node への統一と通過可否の分離 (15b)」)。`RouteConstraints` は経路の出口規則と接続方向、禁止領域の非通過を判定する (ADR-0006)。`Endpoint` は辺上の判定 `isOnEdge(Rect)` と接続点との一致 `matches(Point)` (許容 `TOLERANCE` = 1e-6) を持ち、AUTO と FIXED で共有する (ADR-0009) |
| `routing.libavoid` | `LibavoidEdgeRouter` | 実装済み。公開クラス。`AutoCloseable`。`new LibavoidEdgeRouter()` で既定 (プロセス期限 10 秒)、`withProcessTimeout(Duration)` で期限を変える |
| `routing.libavoid` | `ElkGraphMapper`、`ElkLayoutInvoker`、`EndpointValidator`、`RouteValidator`、`LibavoidFailureClassifier`、`GraphFailure`、`LaunchResult` | パッケージ私有。ELK 固有の型 (`ElkNode`、`ElkPort`、`ElkEdge`、`KVectorChain`) はここに閉じる。辺上の判定と端点の比較は `Endpoint` に委譲。`LibavoidEdgeRouter.launch` は 1 試行のプロトコル層 (変換、起動、プロセスの破棄、応答の形式)。失敗は `GraphFailure` として構造化して返す |
| `routing.libavoid` (VIA) | `ViaRouting`、`ViaPreflight`、`ViaPlan`、`IdIssuer`、`ViaDummy`、`EndpointDummy`、`ThroughDirection`、`CandidateCursor`、`CoordinatePrecision`、`ViaOrderChecker`、`SelfOverlapAnalyzer` | パッケージ私有 (12、15c)。VIA の起動前検査、展開、内部 ID の対応表、方向候補、復元・再検査、再探索、診断の組み立て。`EndpointDummy` は通過可能なノードの接続点の仮想要素 (15c。下記「通過可能な接続先の実装」)。`ViaOrderChecker` と `SelfOverlapAnalyzer` は試作から本番に移した |
| `validation` | `FixedRouteValidator`、`FixedEdge`、`FixedEnd`、`Diagnostic`、`DiagnosticCode`、`Severity`、`EdgeEnd` | FIXED の固定経路の配線前検査を実装 (ADR-0009、ADR-0010)。`FixedRouteValidator.validate(Request)` が `Result(diagramId, edgeValidations)` を返す。`Result` は入力順の辺ごとの結果 `EdgeValidation(edge, diagnostics)` を集計元にし、`drawable()`、`rejected()`、`hasErrors()`、`diagnostics()`、`diagnosticsFor(EdgeId)` (索引) を導く。重大度は `DiagnosticCode.severity()` からだけ決まる。`FixedEnd.effectiveSide()` は明示方向を優先する。斜線と任意の角度の折れを許容する。`routing.libavoid` に依存せず、ELK を起動しない。GeometryValidator は未着手。SemanticValidator は作らない (ADR-0016 決定8) |
| `validation` (パッケージ私有) | `FixedEndChecker`、`FixedIntrusionChecker` | 08a で `FixedRouteValidator` から分割 (ADR-0010)。`FixedEndChecker` は接続先の解決、指定辺上の判定 (解決済みの辺と明示方向の両方)、始点・終点の一致、明示方向の矛盾。`FixedIntrusionChecker` は余白からの退出の走査と禁止領域への侵入 |
| `application` | `BuildPipeline`、`BuildInput`、`BuildResult`、`EdgeLabelCondition`、`EdgeLabeler`、`BuildDiagnostic`、`Severity`、`Phase`、`Diagnostics`、`RoutingPlanner`、`RoutingPlanInput`、`RoutingPlan`、`FixedGate`、`FixedGateInput`、`FixedGateResult`、`RoutingExecutor`、`RoutingExecutionInput`、`RoutingExecutionResult` | 共通診断型と変換・整列を実装 (15e、ADR-0023 決定1・3・4)。`BuildDiagnostic(severity, phase, code, targetIds, message)` は不変のレコードで、`Severity { ERROR, WARNING }` (INFO なし)、`Phase` は宣言順が工程順の 10 値。`Diagnostics` は状態を持たない静的メソッドで、layout の `LayoutDiagnostic` (LAYOUT の ERROR)、validation の `Diagnostic` (FIXED_VALIDATION。重大度は引き継ぐ)、routing の `RouteResult.Failed` (ROUTING の ERROR)、`RouteWarning` (ROUTING の WARNING)、`RoutingResult.Failed` (要求内の全辺 ID を昇順にした ROUTING の ERROR 1 件) を変換する (`code` は発生元の列挙値の名前)。`sorted` は severity → phase の宣言順 → targetIds のリスト辞書順 → code → message で整列し、`hasErrors` は ERROR の有無を返す。配線計画を実装 (15f、ADR-0018 決定1・2、ADR-0020 決定1・3、ADR-0021 決定1、ADR-0023 決定2)。`RoutingPlanner.plan(RoutingPlanInput)` は配置結果と「出現 ID → z」「出現 ID → 余白」「辺 ID → z」から辺ごとの障害物集合 (`shape.z > flow.z`、図形とコンテナ、接続元・接続先も例外なし) を求め、AUTO・VIA を集合の完全一致で `RoutingRequest` のグループにまとめ、FIXED を集合ごとの `FixedGroup` に分ける。グループ内は辺 ID 辞書順、グループ間は最小辺 ID 辞書順。`Node` はグループごとに別インスタンスで本体と余白はそのまま。探索も FIXED 検査も呼ばない。FIXED 検査のゲートを実装 (15g、ADR-0020 決定3、ADR-0022 決定2 の工程 4 と決定4、ADR-0023 決定1)。`FixedGate.check(FixedGateInput(diagramId, plan, edgeSpecs))` は配線計画の FIXED のグループと、layout へ渡した辺の配置指定 (`EdgeSpec`。明示方向の有無は辺 ID で引く) から、固定経路 (始点 → 折れ点 → 終点。端点を二重に挿入しない) と両端の `FixedEnd` (解決済みの向きと明示方向の有無を区別) を組み、障害物集合ごとに 1 つの `FixedRouteValidator.Request` (`FixedGroup.nodes()` をそのまま渡す) で検査し、すべての診断を FIXED_VALIDATION の `BuildDiagnostic` に変換し、ERROR が 1 件でもあれば `proceeds()` が `false` で経路を返さない (探索は呼ばない)。警告だけなら元の点列を `routes` (辺 ID 順) で返し、FIXED がなければ素通りする。配線グループの実行を実装 (15h、ADR-0021 決定2、ADR-0022 決定4、ADR-0023 決定3)。`RoutingExecutor.execute(RoutingExecutionInput(plan, router))` は配線計画の探索グループを `groups()` の順に空でないものだけ 1 回ずつ `EdgeRouter.route(group.request())` に渡し (ルーターは呼び出し側が差し替え。要求は計画のインスタンスそのまま)、`RoutingResult.Failed` はそれまでの診断を保持して要求の全辺 ID を対象とする ERROR 1 件を追加して即時中断し (`aborted`)、`Completed` は辺 ID で対応付けて経路と警告 (WARNING) と辺失敗 (ERROR) を集めて次へ進む (種別で分けない)。ERROR が 1 件でもあれば `routes` を返さない。診断は収集順 (グループ → 要求の辺の順) で整列は呼び出し側。応答が要求をカバーしなければ例外。期限・並列・リトライなし。ビルドの入口を実装 (15i、ADR-0022 決定2 の工程 3〜6、決定3・4)。`BuildPipeline.run(BuildInput)` は状態を持たない静的メソッドで、図形配置 → 配線計画と FIXED 検査 → 配線 → 辺ラベル配置を順に呼び、工程ごとに診断を `Diagnostics` で変換して集め、ERROR が 1 件でもあれば次の工程を呼ばない (配置診断の ERROR で配線計画以降を呼ばず、`proceeds()` が `false` ならルーターを呼ばず、配線の ERROR なら辺ラベル配置を呼ばず、辺ラベルの不成立なら確定経路とラベルを公開しない)。`BuildInput(diagramId, layout, shapeZ, shapeMargin, edgeZ, edgeLabels, router, labeler)` は `LayoutInput` をそのまま持ち、layout が受け取らない属性を ID の写像で渡す (diagram が実装されたあとに解決済みモデルから組み立てる変換を加える。`edgeLabels` のキーは入力の辺 ID でなければ構築時に拒否)。`EdgeLabelCondition(text, fontSize, lineHeight, wrapWidth, pattern)` は確定経路を除く `EdgeLabelSpec` で、`spec(edgeId, route)` で経路と組み合わせる。辺ラベル配置は 1 メソッドのインターフェース `EdgeLabeler` (本番は `new EdgeLabelPlacer()::place`) を通して、ラベル付きの辺 (AUTO・VIA・FIXED) を辺 ID 順に 1 回ずつ確定経路の点列で呼ぶ (警告は WARNING、不成立は EDGE_LABEL_LAYOUT の ERROR。`Diagnostics.fromEdgeLabelWarning` / `fromEdgeLabelFailure` / `fromEdgeLabelResult` を追加)。`BuildResult(input, layout, routes, labels, diagnostics)` は配置に成功した全辺の確定経路 (FIXED は元の点列、AUTO・VIA はルーターの経路。辺 ID 順) と配置できた辺のラベル、整列済みの診断 (最後に `Diagnostics.sorted` を 1 回) を持ち、ERROR があれば経路とラベルは空 (構築時に検査。`hasErrors()`)。diagram の解決済みモデルから `BuildInput` を組み立てる変換、Scene の生成、Scene 幾何検査、SVG 出力、cli は未着手 |

### 実装済みの動作

現行の契約と規則は設計書に移した (11b〜11d)。ここでは実装済みの動作と、契約・規則のある節、確認する試験の対応だけを示す。試験の期待値の由来は下記の各節 (07、07a、08、08a など) にある。

| 実装済みの動作 | 契約・規則のある設計書の節 | 確認する試験 |
|---|---|---|
| 配置指定の解決 (ADR-0015 決定4、ADR-0016 決定9)。グリッド座標 (間隔 20) と絶対位置から図全体の座標への変換。親のない要素は原点 (0, 0) 基準。絶対位置は丸めず、親のある要素の絶対位置と 0 以下の寸法は不成立。配置は ID 順で返り、入力のリストの順序に依存しない。13-layout-design.md §3 の例が §4.2 の表 (shop (100, 80)、upper (140, 120)、lower (180, 400)、first (260, 180)、check (520, 180)、retry (480, 460)、必須点 (560, 360)) と一致する | [配置 (layout) の概要](../docs/design/engine/layout/overview.md) の「3. 入力仕様」「4. 出力仕様」 | `LayoutEngineTest`、`LayoutInputTest` |
| 接続点と外向きの確定 (ADR-0002 決定6・9)。明示された辺は辺の中央。未指定は候補ごとに「その接続点から参照点への線分」を見て「外向き ・ (参照点 − 接続点)」が最大の辺 (同点は東・西・南・北) を選ぶ。参照点が図形の外にあれば線分は外向き成分を持つ。AUTO は相手の中心、VIA は最初と最後の必須点、FIXED は最初と最後の折れ点を参照し、折れ点なしは接続点間が最短の組。自己ループは他方の端に選んだ辺を除き (両端を明示した場合はそのまま返す)、100×50 では方式によらず南 → 北。明示と折れ点の矛盾は修正しない。両端には図形とコンテナ (Pool・Lane の外周) を指定でき、規則は同じ (ADR-0020 決定1)。`PlacedEdge` の両端の ID が `containers` / `shapes` のどちらを指すかは呼び出し側が照合する | [配置 (layout) の概要](../docs/design/engine/layout/overview.md) の「3.2 点列と接続方向」「3.3 方向の決め方」、[配置 (layout) の入出力の型](../docs/design/engine/layout/types.md) | `LayoutConnectionTest`、`ConnectionResolverTest` |
| 配置の失敗 (ADR-0016 決定8)。重複 ID、親不明、親参照の循環、親のある絶対位置、寸法 0 以下、表現不能な座標、両端の図形・コンテナ不明、基準コンテナ不明を診断として返し、成立した要素は結果に含める。診断は対象ID順。親参照の循環は循環に参加するコンテナだけに付け、循環している親を持つ要素は親不明にする。図形とコンテナの同名 ID は両方 `DUPLICATE_ID` で、これを参照する辺は `UNKNOWN_SHAPE` (先勝ちにしない)。`display()` はコード、`[対象ID]`、文言をつなぐ | [配置 (layout) の概要](../docs/design/engine/layout/overview.md) の「5. エラー仕様」 | `LayoutDiagnosticsTest` |
| 図形ラベル (ADR-0017)。`LabelSpec` (文字列、フォントサイズ、行高倍率、折り返し、相対矩形、水平・垂直揃え) から `PlacedLabel` (配置領域、各行の文字列とベースライン上の開始点、実描画領域) を返す。明示改行 (CRLF・LF・CR) を保持し、折り返しは行の送り幅が領域の幅を超える直前でコードポイント単位に改行する。整列は送り幅と行ボックスで行い、余りが負でも同じ計算。実描画領域はインクを囲む最小矩形で、空白だけの行は外し、全行にインクがなければ null。領域超過は診断にしない。同梱の IPAゴシックで計測し、読めなければ `FONT_UNAVAILABLE` (代替フォントを使わない)。ラベルは本体の矩形と接続点を変えない | [図形ラベルの計測と配置](../docs/design/engine/layout/labels.md) の「契約」「処理」「守る条件」「エラーの種別と文言」、[配置 (layout) の概要](../docs/design/engine/layout/overview.md) の「3.6 ラベル」 | `LabelLayoutTest`、`LabelSpecTest`、`BundledFontTest`、`LabelReproducibilityTest` |
| 配線後の辺ラベル (ADR-0019、ADR-0022 決定3)。`EdgeLabelSpec` (辺 ID、確定経路の点列、文字列、フォントサイズ、行高倍率、折返し幅 (null なら折り返さない)、`EdgeLabelPattern`) から `EdgeLabelResult` (選択した線分、ラベル全体の領域、各行の `LabelLine`、実描画領域、警告、不成立) を返す。点列の隣接 2 点を 1 線分とし (直進する経由点は結合しない、長さ 0 は候補から外す)、選択 (`AUTO` は最長で同長なら始点側、`FIRST`、`LAST`) は計測の前に決め、文字寸法で変えない。線分の中央に置き、水平は上 / 下、垂直は右 / 左 (図上の方向。点列の向きによらない)、間隔はパターン (既定 4)。文字は横書き。不足 (水平: 最大送り幅 > 線分長、垂直: 行ボックスの高さ > 線分長) も斜線 (主軸で扱う) も警告して配置し、別線分に変えない。折返し幅・斜線・退化線分・両端余白の扱いは採択済みの ADR に規定がなく、採用案で実装 | [辺ラベルの配置 (配線後)](../docs/design/engine/layout/edge-labels.md) の「契約」「処理」「守る条件」「エラーの種別と文言」「備考」、[配置 (layout) の概要](../docs/design/engine/layout/overview.md) の「3.6 ラベル」「4.2 保証範囲」「5.3 辺ラベルの警告」 | `EdgeLabelLayoutTest`、`EdgeLabelSpecTest` |
| 配線の内部モデル (ADR-0002)。配線方式は AUTO / VIA / FIXED の3つで、初期実装は AUTO と FIXED のみ。失敗はグラフ全体 (`RoutingFailureKind`: `EXECUTABLE_MISSING` / `START_FAILED` / `TIMEOUT` / `ABNORMAL_EXIT` / `PROTOCOL_ERROR`) とエッジ単位 (`RouteFailureKind`: `NO_ROUTE` / `INVALID_ENDPOINT` / `UNSATISFIABLE_CONSTRAINT` / `UNSUPPORTED_CONSTRAINT`) に分ける。内部モデルを libavoid-server のプロトコル仕様に引きずらない | [配線 (routing) の概要](../docs/design/engine/routing/overview.md) の「1.4 対応状況」「5. エラー仕様」、[配線の入出力と公開契約](../docs/design/engine/routing/contract.md) の「エラーの種別と文言」 | `RoutingResultTest` (`失敗の種別は発生単位で分かれている`) |
| `RoutingRequest` の構築時検査。null のリストと要素、空白のID、重複する図形ID (`obstacle` の真偽は区別しない)、`edges` 内と `fixedRoutes` 内の重複するエッジID、両方に含まれるエッジIDを拒否し、メッセージで発生箇所を区別する。リストは不変コピーを持つ。エッジの接続点が正しいかはここでは判定せず、配線処理が `INVALID_ENDPOINT` として返す。図形と辺は別々の名前空間で、予約語はない (ADR-0011 決定1〜4、下記「ID の採番・名前空間・互換性 (10)」) | [配線の入出力と公開契約](../docs/design/engine/routing/contract.md) の「要求」 | `RoutingRequestTest` (`重複するノードIDを拒否する`、`obstacleの真偽が違っても同じIDを拒否する`、`空白のIDとnullを拒否する`)、`NodeTest` |
| 結果の契約 (ADR-0002 決定5)。`RoutingResult.Completed` のときだけ、入力 `edges` の各エッジに同じIDの `RouteResult` をちょうど1件、入力と同じ順序で返す。応答にエッジが欠落していても成功扱いにしない (`PROTOCOL_ERROR`)。`Failed` では個別の結果を返さない。`edges` が空なら外部プロセスを起動せず、結果なしで返す。実装は応答からではなく入力の辺一覧から結果を組み立てる | [配線の入出力と公開契約](../docs/design/engine/routing/contract.md) の「配線の単位」「結果」、[ELK Libavoid との接続](../docs/design/engine/routing/libavoid.md) の「`routeLocked` の処理順」 | `LibavoidEdgeRouterTest` (`結果は入力の辺の順序で1件ずつ返す`)、`LibavoidEdgeRouterIntegrationTest` (`エッジの入力順を入れ替えても辺ごとの経路は同じ`) |
| VIA (ADR-0011・0012・0013、下記「VIA の実装 (12)」)。`RouteRequest` の `viaPoints` が空でない辺を AUTO と同じ `edges` で配線する。起動前検査 (元の図形だけで端点 → 必須点 → 座標 → 方式未対応、1 辺 1 理由)、A-line への展開と内部 ID の対応表、区間の局所検査と連結後の検証 (元の辺・元の図形)、通過順、自己重複 (正の長さの重複は最大 16 起動の再探索、点接触・自己交差・再訪は警告)。結果は入力順で 1 辺 1 結果。グラフ全体の失敗では個別結果を返さない。理由に内部 ID と別名を出さない | [必須通過点 (VIA) の配線](../docs/design/engine/routing/via.md) の「契約」「処理」「守る条件」「エラーの種別と文言」、[配線 (routing) の概要](../docs/design/engine/routing/overview.md) の「3.1 配線方式の扱い」「3.2 要求の組み立て方」「4.2 経路の保証範囲」 | `RouteRequestTest`、`ViaPreflightTest`、`ViaPlanTest`、`ThroughDirectionTest`、`IdIssuerTest`、`LibavoidEdgeRouterViaTest` (模擬)、`LibavoidEdgeRouterViaIntegrationTest` (実プロセス)、`ViaOrderCheckerTest`、`SelfOverlapAnalyzerTest` |
| 図形は 1 つの型 `Node` と余白 (ADR-0006 決定2・3、ADR-0020 決定3。決定1 の型分離 `RoutingShape` / `Node` / `Obstacle` は廃止。下記「Node への統一と通過可否の分離 (15b)」)。図形とコンテナを `Node(id, body, margin, obstacle)` の 1 つのリストで渡し、本体 `body` と余白 `margin` を別に持つ。`obstacle` は要求ごとの判定結果で、application が辺と図形の z から決める (ADR-0018 決定1)。どの `Node` も接続先になれる。禁止領域は `forbidden()` の 1 箇所で計算し、`obstacle` が true のノードにだけ使う | [配線の入出力と公開契約](../docs/design/engine/routing/contract.md) の「図形」「接続点」、[座標と経路の値](../docs/design/engine/geometry.md) の `Rect` | `NodeTest`、`RoutingRequestTest` (`図形は1つの型で通過可否はobstacleの真偽で区別できる`)、`EndpointValidatorTest`、`EndpointTest` |
| 経路の検証 (ADR-0006 決定4・5)。判定は `routing.RouteConstraints` に置き、`routing.libavoid.RouteValidator` がエッジ単位の `UNSATISFIABLE_CONSTRAINT` の理由に組み立てる。接続方向、出口規則、有効な区間がない経路 (07a で修正、ADR-0008)、理由の並び | [経路の検証](../docs/design/engine/routing/constraints.md) の「判定の規則」「自己ループと直接接続」、[ELK Libavoid との接続](../docs/design/engine/routing/libavoid.md) の「経路の検証」「エラーの種別と文言」 | `RouteConstraintsTest`、`LibavoidEdgeRouterTest` |
| 探索用バッファ (ADR-0006 決定6)。libavoid にはポートを持つ true のノードは本体を渡し、`shapeBufferDistance` にはポートを持つ true のノードの「余白 + 0.5」の最大値を明示する。端点にならない true のノードは「余白 + 0.5 − バッファ」が正のときだけ事前拡張して渡す。PDK の検証は true の図形だけで `forbidden()` を使う | [ELK Libavoid との接続](../docs/design/engine/routing/libavoid.md) の「探索用バッファ」「守る条件」 | `ElkGraphMapperTest`、`LibavoidEdgeRouterTest` (`探索用バッファにはポートを持つtrueのノードの最大余白に0_5を加えた値を明示する`) |
| 通過可能なノードの接続先 (ADR-0020「影響と検証事項」、15c)。`obstacle` が false の `Node` の本体は探索用の矩形に渡さない。辺の端点になる false のノードは、使う接続点にだけ仮想要素 `EndpointDummy` (東西は幅 0 × 高さ 1、南北は幅 1 × 高さ 0、指定側のピン 1 つ、余白 0) を置き、辺はそのピンに接続する。同じ接続点は 1 つにまとめ、向きが違えば別。内部 ID は `IdIssuer` (希望名 `__end__{ノード ID}#{向き}#{x},{y}`、衝突は `~n`)。復元と検証は元の `EdgeId` と元のノードで行う。Pool の外周への接続と Pool の内部の横断 (VIA を含む) が同じグラフで配線できる | [ELK Libavoid との接続](../docs/design/engine/routing/libavoid.md) の「ELK のグラフへの変換」「接続点の仮想要素」「守る条件」、[配線 (routing) の概要](../docs/design/engine/routing/overview.md) の「4.2 経路の保証範囲」「6.3 既知の制約」 | `ElkGraphMapperTest` (`通過可能なノードの本体はElkNodeにせず…` など)、`ViaPlanTest` (`通過可能なノードを指す配線する辺の接続点にだけ…`)、`LibavoidEdgeRouterTest` (`通過可能なノードを接続先にすると…` など)、`LibavoidEdgeRouterPassableIntegrationTest` (実プロセス) |
| 共通診断型と表示順 (ADR-0023 決定1・3・4)。`BuildDiagnostic(severity, phase, code, targetIds, message)` に各工程の診断を変換する。図形配置の `LayoutDiagnostic` は LAYOUT の ERROR、FIXED 検査の `Diagnostic` は FIXED_VALIDATION (重大度は引き継ぎ、侵入の警告は WARNING のまま)、配線の `RouteResult.Failed` は ROUTING の ERROR、`RouteWarning` は ROUTING の WARNING、`RoutingResult.Failed` は要求内の全辺 ID を昇順にした ROUTING の ERROR 1 件。`code` は発生元の列挙値の名前。targetIds は対象の ID を先頭に関連対象を元の順で続け、内部 ID (VIA の区間・別名・仮想要素) とグループ専用の ID は入れない。表示順は severity → phase の宣言順 → targetIds のリスト辞書順 (共通部分が同じなら短い方を先) → code → message で、入力の順序と `List.sort` の安定性に依らない。変換は入力のリストを変えず、整列は最後に 1 回。辺ラベル配置の `EdgeLabelWarning` は EDGE_LABEL_LAYOUT の WARNING、`EdgeLabelResult.failure()` (配置の不成立) は同じ工程の ERROR に変換する (図形配置の `fromLayout` とは分ける) | [application の概要](../docs/design/engine/application/overview.md) の「2.1」「5.1」「5.3」、[application 開発者向け](../docs/design/engine/application/developer-guide.md) の「契約」「処理」「守る条件」 | `BuildDiagnosticTest`、`DiagnosticsTest` |
| 配線計画 (ADR-0018 決定1・2、ADR-0020 決定1〜3、ADR-0021 決定1、ADR-0023 決定2)。`RoutingPlanner.plan(RoutingPlanInput)` が `RoutingPlan(edgeObstacles, groups, fixedGroups)` を返す。辺ごとに `shape.z > flow.z` の図形・コンテナ (接続元・接続先も例外なし、等しければ通過可能、ラベルは外す) を障害物にし、AUTO・VIA を障害物 ID 集合の完全一致でグループ化 (空集合も 1 グループ)、FIXED は集合ごとに検査用のデータに分ける (探索にも障害物にも入れない)。グループ内は辺 ID 辞書順、グループ間は最小辺 ID 辞書順で入力の列挙順に依らない。各グループの `Node` は配置結果の全出現を ID 順に並べ `obstacle` だけを変える (グループごとに別インスタンス、本体と余白はそのまま)。`ConnectionPoint` の位置と方向、VIA の点列と順序を `RouteRequest` へそのまま渡す。z・余白の欠落は 0 や既定値で補わず例外。診断つきの配置結果は受け取らない。探索は呼ばない | [application の概要](../docs/design/engine/application/overview.md) の「2.1」「3.3」「4.2」「5.3」、[application 開発者向け](../docs/design/engine/application/developer-guide.md) の「契約」「処理」「守る条件」 | `RoutingPlannerTest` |
| FIXED 検査のゲート (ADR-0020 決定3、ADR-0022 決定2 の工程 4 と決定4、ADR-0023 決定1)。`FixedGate.check(FixedGateInput(diagramId, plan, edgeSpecs))` が `FixedGateResult(diagnostics, routes)` を返す。配線計画の FIXED のグループ (`FixedGroup`) ごとに、`PlacedEdge` の両端の接続点と絶対折れ点から固定経路を「始点 → 折れ点 → 終点」に組み (端点を二重に挿入しない)、両端を `FixedEnd` (配置で解決した向きの `Endpoint` と、`EdgeSpec` の `sourceSide` / `targetSide` が null かで決まる明示方向の有無) にし、`FixedGroup.nodes()` をそのまま渡した `FixedRouteValidator.Request` で検査する (異なる障害物集合を 1 つの禁止領域表で検査しない)。すべての診断を `Diagnostics.fromValidation` で FIXED_VALIDATION に変換し (整列は呼び出し側)、ERROR が 1 件でもあれば `proceeds()` が `false` で経路を返さず、侵入の警告だけなら元の点列を `routes` (辺 ID の辞書順) で返し、FIXED がなければ診断なしで素通りする。FIXED の辺に対応する `EdgeSpec` がなければ例外 (未指定で補わない) | [application の概要](../docs/design/engine/application/overview.md) の「2.1」「3.3」「4.2」「5.2」、[application 開発者向け](../docs/design/engine/application/developer-guide.md) の「契約」「処理」「守る条件」 | `FixedGateTest` |
| 配線グループの実行 (ADR-0021 決定1・2、ADR-0022 決定2 の工程 5 と決定4、ADR-0023 決定2・3)。`RoutingExecutor.execute(RoutingExecutionInput(plan, router))` が `RoutingExecutionResult(diagnostics, routes, aborted)` を返す。配線計画の探索グループを最小辺 ID 順に、空でない要求のグループだけ 1 回ずつ `EdgeRouter.route(group.request())` に渡す (ルーターは呼び出し側が差し替え。要求は計画のインスタンスそのまま。VIA の再探索は数えない)。`RoutingResult.Failed` はそれまでの診断を保持して要求の全辺 ID を対象とする ERROR 1 件を追加し即時中断 (`aborted`)、`Completed` は辺 ID で対応付けて経路と警告 (WARNING) と辺失敗 (ERROR) を集めて次へ進む (種別で分けない)。ERROR が 1 件でもあれば `routes` は空。未実行グループに診断を作らない。診断は収集順 (グループ → 要求の辺の順 → 警告の並び。ルーターの返却順には依らない) で整列は呼び出し側。経路は辺 ID の辞書順。FIXED は見ない。ルーターの応答が要求をカバーしななければ例外。期限・並列・リトライなし | [application の概要](../docs/design/engine/application/overview.md) の「2.1」「3.3」「4.2」「5.2」「5.3」「6」、[application 開発者向け](../docs/design/engine/application/developer-guide.md) の「契約 (グループ実行)」「処理 (グループ実行の処理順)」「守る条件」 | `RoutingExecutorTest` |
| ビルドの入口 (ADR-0022 決定2 の工程 3〜6、決定3・4、ADR-0023 決定1)。`BuildPipeline.run(BuildInput)` が `BuildResult` を返す。図形配置 → 配線計画と FIXED 検査 → 配線 → 辺ラベル配置を順に呼び、工程ごとに診断を集めて ERROR が 1 件でもあれば次の工程を呼ばない (配置診断の ERROR で配線計画以降を呼ばず、`proceeds()` が `false` ならルーターを呼ばず、配線の ERROR なら辺ラベル配置を呼ばない)。`BuildInput(diagramId, layout, shapeZ, shapeMargin, edgeZ, edgeLabels, router, labeler)` は `LayoutInput` をそのまま持ち、layout が受け取らない属性を ID の写像で渡す (diagram が実装されたあとに解決済みモデルから組み立てる変換を加える)。FIXED の経路 (元の点列) と AUTO・VIA の経路 (ルーターの経路) を辺 ID でまとめ、配置に成功した全辺を過不足なく `routes` に持つ (FIXED を探索結果の不足として扱わない)。ラベル付きの辺 (AUTO・VIA・FIXED) を辺 ID 順に 1 回ずつ確定経路の点列で `EdgeLabeler` (本番は `new EdgeLabelPlacer()::place`) に渡し、警告は WARNING、不成立は EDGE_LABEL_LAYOUT の ERROR (経路とラベルを公開しない)。配置できた辺だけが `labels` に入る。診断は最後に `Diagnostics.sorted` で 1 回整列。ERROR があれば `routes` と `labels` は空 (構築時に検査。`hasErrors()` は診断から導く)。状態を持たない。境界の実装が null や別の辺 ID の結果を返せば例外。ビルド全体の期限は設けない | [application の概要](../docs/design/engine/application/overview.md) の「1.4」「2.1」「2.2」「4.1」「5.2」「6」、[application 開発者向け](../docs/design/engine/application/developer-guide.md) の「契約 (ビルドの入口)」「処理 (ビルドの処理順)」「守る条件」 | `BuildPipelineTest` |

### LibavoidEdgeRouter の処理

処理順は設計書に移した。番号付きの説明は [ELK Libavoid との接続](../docs/design/engine/routing/libavoid.md) の「`launch` の処理順 (プロトコル層)」(変換、起動、プロセスの破棄、ノード不変の確認、応答の形式) と [必須通過点 (VIA) の配線](../docs/design/engine/routing/via.md) の「処理」(起動前検査、復元・再検査、再探索)、フローチャートは [配線 (routing) 開発者向け](../docs/design/engine/routing/developer-guide.md) の「AUTO の処理フロー」「辺ごとの読み出しと検証」と [必須通過点 (VIA) の配線](../docs/design/engine/routing/via.md) の「全体の流れ」。変更時に守る条件は両設計書の「守る条件」。実測の根拠は下記「ELK Libavoid とネイティブ実行ファイル」の「連携方式」「ELK のグラフへの変換で確認した事実」「座標の平行移動による端点の丸め誤差」「再現性」「固定経路」。

### 決定済みで未実装の仕様 (ADR-0002)

ADR-0002 の決定のうち、本番コードにまだ反映されていないもの。現行の形 (ADR-0012・0013 による改訂を含む) は設計書に書いた。ここには ADR-0002 からの改訂の経緯だけを残す (VIA は 12 で実装した)。

- 配線方式の振り分け (決定10)。application が行い、routing は AUTO と VIA を受け持つ。固定経路は検査のみで探索にも障害物にも入れない (ADR-0020 決定2 が「回避対象」を改訂。初期実装から `fixedRoutes` は配線に渡していない。ADR-0003 決定7、下記「固定経路」)。VIA を application が `UNSUPPORTED_CONSTRAINT` として集約する部分は ADR-0012 が改訂し、VIA を扱えない `EdgeRouter` 実装だけがその辺に返すことになった (一度も本番実装されていない)。現行の契約は [配線の入出力と公開契約](../docs/design/engine/routing/contract.md) の「責務と境界」「エラーの種別と文言」、[配線 (routing) の概要](../docs/design/engine/routing/overview.md) の「1.4 対応状況」「3.1 配線方式の扱い」。
- 事前診断の保持 (決定5)。`RoutingResult.Failed` は個別結果を持たない。application が routing の呼び出し前に検出した診断 (VIA の未対応など) は、routing がグラフ全体の `Failed` を返した場合でも捨てない。routing の内側で検出した起動前拒否 (ADR-0012) はこれに含められない (application は知り得ない)。規則は [配線の入出力と公開契約](../docs/design/engine/routing/contract.md) の「結果」と [配線 (routing) の概要](../docs/design/engine/routing/overview.md) の「4.1 結果の受け取り方」。
- VIA の実装 (決定2)。ADR-0002 では「内部モデルにおける制約の表現方法と、配線エンジンへの変換方法は PoC の結果を踏まえて決定する」だった。ADR-0012・0013 で決め (下記「VIA の設計 (11)」)、12 で実装した (下記「VIA の実装 (12)」、[必須通過点 (VIA) の配線](../docs/design/engine/routing/via.md))。

### 確認済み環境

| 項目 | 値 |
|---|---|
| OS / CPU | Linux 6.18.58.1-microsoft-standard-WSL2、x86_64、AMD Ryzen 7 5700X (16 論理CPU)、メモリ 16GB |
| JDK | OpenJDK 21.0.2 (GraalVM CE 21.0.2+13.1) |
| Maven | 3.9.9 (Maven Wrapper は未導入) |
| ELK | `org.eclipse.elk:org.eclipse.elk.alg.libavoid` 0.12.2 (Maven Central、2026-11-25 公開)。同梱の libavoid-server は v0.3.1 |
| JUnit | `org.junit.jupiter:junit-jupiter` 6.1.3 |
| フォント | IPAゴシック `fonts/opentype/ipafont-gothic/ipag.ttf` (6,235,344 バイト、sha256 `503af4a8b84d1079b8e2e358dc7f7a7fb8cb7a1f212f35eaef6782dbfc75a55e`) を JAR に同梱 (13e-2)。計測は Java2D (`java.desktop`)。`java.awt.headless=true` で動作 |
| ビルドプラグイン | enforcer 3.8.0、compiler 3.16.0、surefire 3.7.0、jar 3.5.1、javadoc 3.12.0 (版を固定) |

`pom.xml` の enforcer は Maven 3.9.0 以上と Java 21 以上を要求する。`maven.compiler.release` は 21。

### コマンド

リポジトリルートで実行する。

```sh
mvn -f engine/pom.xml verify                          # 環境の確認、コンパイル、試験、JAR 生成
mvn -f engine/pom.xml test                            # 試験だけ
mvn -f engine/pom.xml test -Dgroups=integration       # 結合試験クラスだけ (実プロセスを使うケースを含む)
mvn -f engine/pom.xml test -DexcludedGroups=integration  # 結合試験を除く (プロセスを起動できない環境)
mvn -f engine/pom.xml javadoc:javadoc                   # 公開 API の Javadoc を engine/target/reports/apidocs/ へ生成
```

Javadoc は公開 API の契約の正本 ([文書・コメント規約](../docs/design/engine/documentation-policy.md) 2章)。契約を確認するときはソースの Javadoc コメントを直接読む。このコマンドは、HTML として通読するときと、doclint でタグの欠落 (`@param`・`@return`・コメントなし) を検査するときに使う。`verify` には組み込まない。`doclint` は `all`。2027-01-01 時点で geometry・layout・routing・application は警告なし、validation に 16 件 (`no @return` / `no @param` / `no comment`) が残る。警告があっても生成は成功する。

結合試験は `@Tag("integration")` が付いた 8 クラス (`LibavoidEdgeRouterIntegrationTest`、`LibavoidEdgeRouterViaIntegrationTest`、`LibavoidEdgeRouterPassableIntegrationTest`、`ViaFeasibilitySpikeTest`、`ViaVerificationSpikeTest`、`ViaMixedSpikeTest`、`BuildPipelineIntegrationTest`、`BuildPipelineReproducibilityTest`。`Via*` の 3 つは VIA の試作を実プロセスに渡す試験、`BuildPipeline*` の 2 つはビルドの入口を共通例 P1 で実プロセスに渡す試験。2027-01-02 時点で 8 クラス合計 100 件)。`LibavoidEdgeRouterIntegrationTest` にはプロセスを起動しない試験が 2 件含まれる (「試験結果」参照)。生成物は `engine/target/` (Git 管理外)。試験結果は `engine/target/surefire-reports/`。`test` / `verify` は削除したソースの古いレポートを消さないので、試験件数を数えるときは `mvn -f engine/pom.xml clean verify` を実行してから確認する。結合試験のレポートには各ケースの経路と性能測定の標準出力が残る。

### ELK Libavoid とネイティブ実行ファイル

**取得方法**

- ELK の Maven Central 版は groupId `org.eclipse.elk`。配線モジュールは `org.eclipse.elk.alg.libavoid`。公開版は 0.9.0、0.9.1、0.10.0、0.11.0、0.12.0、0.12.1、0.12.2。
  search.maven.org の検索 API は 0.10.0 までしか返さず古い。`repo1.maven.org` のディレクトリと `maven-metadata.xml` で確認する。p2 更新サイト (download.eclipse.org/elk/updates/releases/) の最新も 0.12.2。
- 配線モジュールの JAR に libavoid-server v0.3.1 の実行ファイルが同梱される。fragment の追加や別途のダウンロードは不要。ELK のビルド時の取得元は `https://github.com/TypeFox/libavoid-server/releases/download/v0.3.1/`。

| ファイル | サイズ (バイト) | sha256 |
|---|---:|---|
| `org.eclipse.elk.alg.libavoid-0.12.2.jar` | 1,102,333 | `fb52e573ef1f41d13b91113b6b67349ae2672f5df742b48229a004ff45b84c77` |
| `libavoid-server/libavoid-server-linux` | 522,552 | `2f9ac7910aedd34c3b1cb49929188c1e53240e4cb07096714622fa414f585eaa` |
| `libavoid-server/libavoid-server-macos` | 757,072 | `7a89ee8c8a4c27a51f659d9f2677c25c2f2d419a98b77770dc4f6caf6a7f60bf` |
| `libavoid-server/libavoid-server-win.exe` | 1,439,744 | `4676b8b4fd6f37ac2a74a5d8d11b023e45f34eb6bd8887f217bc776f4acad74d` |

- 配線モジュールの packaging は `eclipse-plugin` だが、Maven 3.9.9 では Tycho なしで依存解決できた (`mvn verify` で確認)。
- 推移的依存は `org.eclipse.elk.core` / `.graph` / `.alg.common` (0.12.2)、Guava 33.8.0-jre、EMF common / ecore / ecore.xmi 2.12.0、`org.eclipse.platform:org.eclipse.core.runtime` 3.31.0 (equinox / osgi 関連)。

**OSGi 外での初期化 (2026-12-27 実測)**

- エントリは `LayoutMetaDataService.getInstance()`。JDK の `ServiceLoader` が JAR 内の `META-INF/services/org.eclipse.elk.core.data.ILayoutMetaDataProvider` から `LibavoidMetaDataProvider` を見つけ、アルゴリズム `org.eclipse.elk.alg.libavoid` が登録される。Eclipse 環境は不要。
- `org.eclipse.elk.core.service.ElkServicePlugin` はクラスパスになくてよい (あれば読む、なければ無視)。`LibavoidPlugin.getDefault()` は OSGi 外では null で、実行ファイルは `LibavoidServer.class.getResource()` と `org.eclipse.core.runtime.FileLocator.resolve()` で解決される。
- **`getInstance()` を1回呼ぶことが必須。** 呼ばないまま `LibavoidLayoutProvider.layout()` を実行すると、`layout()` 内の余白計算 (`NodeMarginCalculator`) が `IllegalStateException: Couldn't clone property 'org.eclipse.elk.margins'. Make sure its type is registered with the ElkReflect utility class.` で失敗する。`getInstance()` のコンストラクタが `ElkReflect` に clone 関数を登録するため。`ElkLayoutInvoker.DEFAULT` がこれを担う。

**連携方式** (`javap` と実動作で確認。ELK 0.12.2)

- 入口は `org.eclipse.elk.alg.libavoid.LibavoidLayoutProvider` (`AbstractLayoutProvider` のサブクラス)。`layout(ElkNode, IElkProgressMonitor)`。`RecursiveGraphLayoutEngine` は使わず、プロバイダを直接生成する。
- `layout()` の処理順: (1) `omitNodeMicroLayout` が false なら `NodeMicroLayout` (ポート並べ替え、ラベル・寸法計算、余白計算) を実行。未指定のポート向きを計算。(2) ポート並べ替えと余白計算。(3) `LibavoidServerPool.fetch()`。(4) `LibavoidServerCommunicator.requestLayout()`: プロセス初期化、`processTimeout` 設定、テキスト化したグラフを標準入力へ書き出し、`LAYOUT` 〜 `DONE` を読む、各エッジの最初のセクションに経路を適用、`cleanup(NORMAL)`。(5) プールへ返す。
- プロバイダを直接呼ぶ場合、`.melk` のアルゴリズム固有の既定値 (`supports ... = ...`、例: `portConstraints = FREE`) は適用されず、`CoreOptions` の全域既定値 (`PORT_CONSTRAINTS = UNDEFINED` など) が使われる。
- `LibavoidServer` は JAR から実行ファイルを `File.createTempFile("libavoid-server", ".exe")` で `java.io.tmpdir` に展開し (接尾辞は OS によらず `.exe`)、`setExecutable(true)` のあと `Runtime.exec` で起動する。標準入出力でやり取りする。このため tmpdir への書き込み権限と実行権限が必要。
- `Watchdog` は **非デーモンのスレッド**。要求ごとに生成され、成功時 (`cleanup(NORMAL)`) には待機状態で残る。そのままでは JVM が終了しない。`LibavoidServerPool.INSTANCE.dispose()` (`cleanup(STOP)`) でプロセスを終了し、一時ファイルを削除し、スレッドを止める。JVM が異常終了したときは一時ファイルが残る。
- 失敗時 (`cleanup(ERROR)`) は固定で 500ms 待ってから標準エラー出力と終了コードを読む。失敗の所要時間は必ず期限 + 約 500ms になる。
- 各ポートには位置と `org.eclipse.elk.port.side` (NORTH / EAST / SOUTH / WEST) が必須。記事に「ノードは動かさない」と明記がある。実際、`applyLayout` が書き換えるのはルートの幅・高さ (経路が収まるように広げる) だけで、子ノードは動かない。

**ELK のグラフへの変換で確認した事実 (2026-12-27 実測)**

規則としての記述 (マイクロレイアウトの省略と不変チェック、平行移動、ポートの共有) は設計書 [ELK Libavoid との接続](../docs/design/engine/routing/libavoid.md) の「守る条件」「ELK のグラフへの変換」。以下は確認した事実の記録である。

- マイクロレイアウトを省かないとポート座標が書き換えられる (例: `B.port0.x` が `0.0` から `-0.0` に)。`PORT_CONSTRAINTS = FIXED_POS` だけでは防げなかった。`omitNodeMicroLayout = true` でビット単位で不変になった。アダプターはこれを設定し、配線後の不変チェックも行う。
- ルートに親がないとき、ELK は原点に幅 0 の `NODE` を4つ (id 1〜4) 書く。libavoid はバッファ (当時は既定 4px) 込みで障害物として扱い、原点を通るはずの直線が迂回する (実測: (-20,0)→(20,0) の直線が y = -4 に迂回)。そこで座標系全体を +1000 平行移動して渡し、結果を戻す (07 でバッファは 0.5 になりこの領域は小さくなったが、平行移動はそのまま。原点を通る直線が迂回しないことは結合試験で確認している)。平行移動について結果は不変だった (整数・小数のオフセットで同じ形)。
- 同じ `ElkPort` を使う複数の辺は、server では同じ位置の1つのピンを共有する。アダプターは同じ `Endpoint` を持つ辺でポートを共有する。
- `debugMode = true` にすると server がカレントディレクトリへ SVG を書き出す (`outputInstanceToSVG`)。アダプターは `false` を明示する。

**余白と探索用バッファ (ADR-0006。2026-12-28 実測、ELK 0.12.2 同梱の libavoid-server v0.3.1 Linux 版)**

G = 0.5 は探索の最小すき間、B は探索用バッファ (`shapeBufferDistance`) である。アダプター (`ElkGraphMapper`) が図形を libavoid に渡すときの設定値の表 (バッファ、接続可ノード、接続できない禁止領域の事前拡張、PDK の検証用矩形) と、G が保証でなく調整値であることは設計書 [ELK Libavoid との接続](../docs/design/engine/routing/libavoid.md) の「探索用バッファ」「守る条件」に書いた。以下は設定を決めた実測 (06 の追加検証。記録は `docs/plans/06-obstacle-review.md`) である。

- **余白込み矩形を渡すと端点が動く。** A・B を余白 4 込みの矩形で渡すと、始点は (100,110) から (104,110) へ、終点は (400,110) から (396,110) へ動いた (06 A-08)。本体を渡せばバッファ 0.5〜8 のいずれでも動かない (A-12)。このため接続可ノードは事前拡張せず、余白はバッファで一律に確保する。
- **`shapeBufferDistance` はグラフ全体に一律** (`Libavoid.melk` で `default = 4`、`targets parents`)。`LibavoidServerCommunicator` はノードの x・y・幅・高さだけを読み、`CoreOptions.MARGINS` を参照しない (06 B-08)。ノード単位の余白は渡せない。**0 を指定すると server が異常終了した** (`orthogonal.cpp:669` の assertion。ラベルあり 1 辺の入力で 2 回とも。他の入力・OS では確認していない。A-12)。アダプターは 0 以下を渡さないことを単体試験で保証し、異常終了を起こす実プロセス試験は置いていない。
- **帯。** バッファ b に対して隙間が b 以上 2b 未満の 2 図形は直接接続できず (図形の中心を結ぶ直線が返る)、隙間が 2b 未満だと第三者の辺がその隙間を通らない (06 B-04、C-02、C-04)。バッファ 4 で隙間 4〜7px、2 で 2〜3px、1 で 1px。0.5 なら帯は [0.5, 1) に狭まり、1〜10px の整数の隙間はすべて直接接続も通過もできた (下記「ADR-0006 の実装と実測」)。
- **境界の丸め誤差。** バッファを余白と同じ値 (4) にすると、小数座標の本体の横を通る第三者の辺は禁止領域の境界にちょうど載り、12 例中 8 例が 1〜7 ULP 内側に落ちて侵入と判定された (06 C-05)。バッファを余白 + 0.5 にすると経路は境界から 0.5 離れ、12 例すべて誤検出がなかった (C-07。ルーター経由でも確認、下記)。検証に許容を置かずに済む。
- **離れた場所の大きな余白。** 全図形の最大余白をバッファにすると (余白 20 → バッファ 20)、余白 4 の 2 ノード間 (隙間 16px) の通過が探索失敗になった (06 B-06 (ii))。禁止領域だけを事前拡張してバッファは接続可ノードの最大余白で決めると、直接接続も通過も直線になった (B-06 (i)。ルーター経由の測定は下記)。
- 05 の fixtures (ノード余白 0、ラベル本体 + 余白 4) では B = 0.5、ラベルの事前拡張は 4 なので、libavoid に渡る矩形は従来と同じ [186, 90, 128, 40]。バッファが既定 4 から 0.5 になるため、ラベルありの横線は y = 86 から y = 89.5 になる。

**server プロトコル** (TypeFox/libavoid-server v0.3.1 の `main.cpp` と `LibavoidRouting.cpp`、README で確認)

- 要求は `[CHUNK]` で区切る。`OPTION` (edgeRouting、direction 等)、`ROUTINGOPTION`、`PENALTY` (segmentPenalty、shapeBufferDistance、idealNudgingDistance 等) はグラフ全体への一律設定。
- グラフは `GRAPH` 〜 `GRAPHEND` の間に `NODE {id} {x1} {y1} {x2} {y2} {incoming} {outgoing}`、`PORT {port id} {node id} {side} {x} {y}`、辺は `PEDGEP` / `PEDGE` / `EDGEP` / `EDGE` のいずれかで `{edge id} {src node} {tgt node} {src port} {tgt port}`、`CLUSTER {id} {x1} {y1} {x2} {y2}` で定義する。ノード ID は 1 からの連番で、server は `shapes[id - 1]` で引く。
- `PORT` の x / y はノード左上からの相対座標で、server はノードの幅・高さに対する比率としてピンを置く。`side` は接続の向き (NORTH なら上向き)。向きと座標が合わないポートは、黙って指定した辺上の別位置に接続される。
- 応答は `LAYOUT` 〜 `DONE` の間に `EDGE {id}={x y の並び}`。**`writeLayout` は全コネクタを必ず出力する。** 応答からエッジが欠落することはない。
- 書式の誤りは `ERROR: ...` として標準エラー出力に書くだけで、標準出力には `ERROR` ブロックを出さない (ELK の ERROR 状態には入らない)。`tokens.at()` などで例外になると abort する。
- **経由点、固定経路、辺ごとの優先度を指定する指令はない。** 複数の辺は1つの GRAPH にまとめて渡す。
- `CLUSTER` は「端点が内部にある辺しか境界を通さない」。レーン間を横断する順序フローがあるため、Pool・Lane をクラスタにしない (ADR-0002)。

**内部モデルとの変換**

PDK の内部モデルと server プロトコルでは、矩形と ID の表現が異なる。変換はアダプター (`routing.libavoid` の `ElkGraphMapper`) が担う。実装ミスが起きやすい箇所として、`ElkGraphMapperTest` (プロセスなし) と結合試験で確認している。

| 項目 | PDK の内部モデル | server プロトコル |
|---|---|---|
| 矩形 | `Rect` `[x, y, 幅, 高さ]` | `x1 y1 x2 y2` (左上と右下) |
| ノードID | `NodeId` (文字列) | 整数 |
| エッジID | `EdgeId` (文字列) | 整数 |
| 接続点 | `Endpoint` (図全体の座標系の `Point` と `Side`) | `PORT` (整数ID、`side`、`x y`) |

例として、禁止領域 `Rect` [186, 90, 128, 40] は `186 90 314 130` になる。応答の `EDGE {id}` は整数で返るため、入力の辺一覧との対応をアダプターが保持する。

`PORT` の `{x}` `{y}` について、server の README は「ポート中心の位置」としか書いておらず、相対か絶対かの明記がない。README のサンプルは、ノード相対として解釈した場合にだけ出力と整合する。ノード `5` (`20.0 20.0 50.0 50.0`) の `PORT 5 5 EAST 32.5 12.5` に対して出力の始点は `50 32.5` であり、Y は 20 + 12.5 に等しい (絶対座標の 12.5 ではない)。アダプターはノード相対で渡す (上記「server プロトコル」)。同梱バイナリ v0.3.1 で、始点・終点が接続点に一致することを結合試験で確認した。

**経路探索に失敗したときの server の挙動 (2026-12-27 実測)**

- 経路がない場合 (A と B の間を壁 [100, 80, 300, 60] が完全に塞ぐ)、失敗を返さず **障害物を横切る直線** (100,110)→(400,110) を返す。エラーにも応答欠落にもならない。
- 同じポートから出る同じ接続先の2辺などでは、始点・終点が図形の中心付近にずれた直線 ((1050,110)→(1450,110)、A と B の内部を通る) が返ることがあった。
- このため `NO_ROUTE` は発生しない。アダプターは返却経路を検証し、侵っていれば `UNSATISFIABLE_CONSTRAINT` にする (ADR-0002 の未決定事項を解決)。

**座標の平行移動による端点の丸め誤差 (2026-12-27 実測、ADR-0004)**

- A [0, 0, 100.1, 60] の EAST (100.1, 30) から B [400, 0, 100, 60] の WEST (400, 30) への直線を配線すると、server は平行移動後の座標で `1100.1,1030 → 1400,1030` を返す。オフセット (1000) を戻すと始点 X は `100.1 + 1000 - 1000 = 100.09999999999991` となり、A の右端より 8.5e-14 px 内側に落ちる。
- 修正前は、始点が接続点に一致している (許容 1e-6) のに最初の線分が A の内部を通ると判定され、正しい直線が `UNSATISFIABLE_CONSTRAINT` になっていた。
- アダプターの補正の規則 (接続点との差が X・Y ともに許容 1e-6 以下の始点・終点だけを要求の座標に置き換える。中間点、矩形、`Intersections` の内部判定、`COORDINATE_OFFSET` は変えない。矩形の縮小、接続元・接続先ノードの検査除外、一律の座標丸めはしない。補正の前に読み取った経路の直交性を検査し、補正で傾いた応答を隠さない) は設計書 [ELK Libavoid との接続](../docs/design/engine/routing/libavoid.md) の「経路の検証」「`routeLocked` の処理順」7〜8、「守る条件」に書いた。当時の `EndpointValidator.TOLERANCE` は ADR-0009 で `Endpoint.TOLERANCE` に移動した (値は同じ 1e-6)。許容誤差を超えた端点のずれ (例: 0.00001 px) は補正せず、端点不一致で失敗する。
- 実プロセスで確認したのは上記の A → B の 1 ケース (返却始点は要求の `Point` とビット単位で一致)。Y 方向の小数座標、逆向きの辺 (終点側)、途中の障害物、補正後に非直交となる点列は、偽の呼び出しで同じ平行移動の演算を通す単体試験 (`LibavoidEdgeRouterTest`) で固定している。

**再現性 (2026-12-27 実測、同一 JVM 内で同一入力を反復)**

| グラフ | プール再利用 (同一プロセス) | 要求ごとに新規プロセス |
|---|---|---|
| 1 辺 (ラベルあり) | 20 回中 1 種類 | 20 回中 1 種類 |
| 同一ポートから 2 辺 | 20 回中 2 種類 (片方が退化した直線になることがある) | 10 回中 1 種類 |
| グリッド 5×5 (29 辺) | 20 回中 6 種類 | 20 回中 1 種類 |
| グリッド 7×7 (62 辺) | 10 回中 10 種類 | 未測定 |
| グリッド 10×10 (119 辺) | 10 回中 10 種類 | 10 回中 1 種類 |

- プロセスを再利用すると結果が変わる。ASLR を無効化 (`setarch -R`) しても同じなので、アドレス配置の偶然ではなくプロセス内の状態 (要求の履歴) に依存するとみられる。原因は libavoid 側で特定していない。
- 要求ごとにプロセスを破棄すれば同一入力の結果が一致した。アダプターはこれを既定にする (ADR-0003)。
- **新規プロセスで測定したのは上表の 1 辺、同一ポート 2 辺、グリッド 5×5 と 10×10 だけである。** 5×5 と 10×10 のグリッドで反復結果が一致した。7×7 の新規起動は未測定 (再利用時の 10 回中 10 種類は測定してある)。その他の規模や別マシン・別ビルドでの一致は、この測定からは判断できない (ADR-0005)。
- 上表と反復の結合試験は、返却された点列 (成功辺) と失敗種別 (失敗辺) を反復間で比べる再現性の確認である。下記「性能」の反復 (1 辺 10 回、グリッド各 3 回) は所要時間と辺ごとの成否を記録するだけで、点列は比べない。再現性の根拠には使わない。
- エッジの入力順を入れ替えても、辺ごとの経路は同じだった (同一ポートから出る 2 辺で確認)。
- **検査自体の確認。** 反復の 5 回目に 1 辺を失敗に置き換え、別の辺の折れ点を 1 ULP だけずらすと (コミットしていない一時的な摂動)、「5 回目: 初回と結果が違う辺が 2 本」と EdgeId・初回値・今回値を出して失敗した。
- **上表の「プール再利用」は現行のアダプターでは再現しなかった (2026-12-27)。** `LibavoidEdgeRouter` の `route()` と `close()` のプール破棄を一時的に無効にして (コミットしていない) 同じ 10×10 の要求を同じ JVM で 10 回配線したところ、2 回の実行とも 10 回中 1 種類 (119 辺成功) だった。実行ごとに `libavoid-server` の一時ファイルが 1 個残ることから、10 回で 1 つのプロセスを再利用していたことを確認している。上表はスパイクでの測定で、現行のアダプターとの条件の違い (同じ `ElkNode` を再利用したか、オプション、要求の並び順など) は特定できていない。原因は引き続き未検証で、ADR-0003 決定1 は変更していない。

**固定経路 (`FixedRoute`、2026-12-27 実測)**

- プロトコルに固定経路を指定する指令がない。細い矩形の障害物として渡すと次のようになる。
  - 接続点に触れない位置の細い矩形 (例: [150, 109.5, 200, 1]) は硬い障害物として機能し、自動配線は迂回する (交差が禁じられる)。
  - 接続点に触れる細い矩形 (例: [100, 109.5, 300, 1]) ではバッファが接続点を含むため、経路が直線に退化して矩形を横切る。
  - 経路と離れた位置にある細い矩形は無視される (交差を避ける動機はない。`crossingPenalty` の既定は 0)。
- 「交差は許容しつつ極力回避」を表現する手段はない。ADR-0002 決定4 の懸念 (細い矩形にすると交差まで禁じられる) が確認できた。PoC では `fixedRoutes` を配線に渡さず、設計判断は ADR-0003 に残す。

**実行条件** (Linux 版、本環境で確認)

- ELF 64-bit x86-64 PIE、動的リンク、GNU/Linux 3.2.0 向け。
- 依存共有ライブラリは `libstdc++.so.6`、`libm.so.6`、`libgcc_s.so.1`、`libc.so.6`。
- JAR から展開した直後は実行ビットがなく `Permission denied` になる。ELK が `setExecutable` する。空の標準入力では何も出力せず終了コード 0。
- 結合試験 `JAR内に実行ファイルが同梱されている` がクラスパス上の実行ファイルと ELF ヘッダを確認する。

**ライセンス**

- ELK は EPL-2.0 (MANIFEST の `Bundle-License`)。0.12.2 の pom ヘッダは `EPL-2.0 OR GPL-3.0-or-later` と記載しており、配布前にどの部分が GPL かを確認する。
- libavoid は LGPL 2.1 (`libavoid-server/libavoid-LICENSE`)、libavoid-server は EPL 2.0 (`libavoid-server-LICENSE`)。配布物にこれらの通知を含める。

### 試験結果 (2026-12-29)

`mvn -f engine/pom.xml clean verify` は BUILD SUCCESS。試験 379 件、失敗 0、スキップ 0 (うち単体試験 316、結合試験クラス `LibavoidEdgeRouterIntegrationTest` 21 件、`ViaFeasibilitySpikeTest` 15 件、`ViaVerificationSpikeTest` 8 件、`ViaMixedSpikeTest` 19 件)。09c の修正 (2026-12-30、基準は 09b 完了の `3bdcbe9`、同じ環境) で `ViaMixedSpikeTest` が +5 になった。本番のコードは変わっていない。09b の修正 (2026-12-30、基準は 09a 完了の `e7eb088`、同じ環境) で `SelfOverlapAnalyzerTest` (+10)、`ViaOrderCheckerTest` (+6)、`ViaMixedSpikeTest` (+8) が増えた。本番のコードは変わっていない。09a の検証 (2026-12-29、基準は 09 完了の `07e9bcb`、同じ環境) で `ViaOrderCheckerTest` (+17)、`SelfOverlapAnalyzerTest` (10)、`CoordinatePrecisionTest` (6)、`ViaVerificationSpikeTest` (8)、`ViaMixedSpikeTest` (6) が増えた。本番のコードは変わっていない。09 の調査 (2026-12-29、基準は 08a 完了の `c1afecf`、OpenJDK 21.0.2 / GraalVM Community、Linux x86_64 WSL2) で、試作の試験 `ViaOrderCheckerTest` (単体 16 件) と `ViaFeasibilitySpikeTest` (結合 15 件) が増えた。本番のコードは変わっていない。08a の実装後 (2026-12-29、基準は 08 完了の `1a47504`、OpenJDK 21.0.2 / GraalVM Community、Linux x86_64 WSL2) は 272 件 (単体 251 / 結合 21) に確認した。08 の実装後 (2026-12-29、基準は 07a 完了の `fece30c`) は 247 件 (単体 226 / 結合 21)。07a の実装後 (2026-12-29、`fece30c`) は 205 件 (単体 184 / 結合 21)、07 の実装後 (2026-12-28、`7a34ece`) は 188 件 (単体 167 / 結合 21)、07 の着手時点 `3a1bcbf` は 116 件 (単体 102 / 結合 14) で、同じく失敗・スキップ 0 件だった。コミット `f3e6da3` (05b まで) は 113 件 (単体 99、結合 14) で、同じく失敗・スキップ 0 件だった。05 の実配線検証時点 (レビュー基準 `1be1b14`) の記録は全 105 件 (単体 92 件、結合試験クラス 13 件) で、失敗・スキップは 0 件だった。以後 05a で単体試験が 7 件、05b で結合試験が 1 件、05d で単体試験が 3 件、07 で単体 65 件と結合 7 件、07a で単体 17 件 (`RouteConstraintsTest` +12、`LibavoidEdgeRouterTest` +5)、08 で単体 42 件 (`FixedRouteValidatorTest` 37、`EndpointTest` 5)、08a で単体 25 件 (`FixedRouteValidatorTest` +5、`FixedRouteResultTest` 7、`FixedRouteCollinearityEvaluationTest` 8、`DiagnosticTest` 5) が増えた。

**結合試験クラスの件数はプロセスの起動件数ではない。** 21 件のうち 2 件はプロセスを起動しない。固定経路のみと空のグラフで呼び出し回数 0 を検査する試験と、JAR 内の実行ファイルをリソースとして読む試験である。残り 19 件は実プロセスを起動する。反復の試験 (1 辺、10×10、性能測定) は 1 件の中で複数回配線する (下表)。レポート (`engine/target/surefire-reports/TEST-...IntegrationTest.xml`) には各ケースの経路 (`control:`、`label:` など)、複数辺の反復 (`repeatability:`) と性能測定 (`performance:`) の出力が残る。

| 対照 | 件数 | 内容 |
|---|---:|---|
| `geometry` 単体試験 | 26 | `Segment`、`Intersections` (直線は禁止領域を通る、上・下の迂回は通らない、境界に触れるだけなら通らない、接続元・接続先の境界接触は誤検出しない)、`Polyline`、`Rect` |
| `routing` 単体試験 | 76 | `RoutingRequest` 16 (構築時検査、種類をまたぐ図形IDの重複、`nodesById()`)、`RoutingResult` 11、`RoutingShapeTest` 6 (本体と余白、`forbidden()`、不正な余白の拒否)、`RouteConstraintsTest` 38 (出口規則と接続方向の幾何判定、自己ループの折り返しと有効な区間がない経路。プロセスなし)、`EndpointTest` 5 (本体の指定辺上の判定、角の点は隣接するどちらの辺にも属す、許容誤差 1e-6、接続点との一致。08 で新設) |
| `ElkGraphMapperTest` | 17 | 平行移動、ポートの相対座標と向き、ポート共有、経路の読み出し、不変チェック、探索用バッファの計算と事前拡張。プロセスなし |
| `EndpointValidatorTest` | 6 | 余白のあるノードの本体の辺上の接続点の受理、余白の外周を辺と誤認しないこと、許容誤差の境界。プロセスなし。08 で判定は `Endpoint.isOnEdge` に移ったが文言は変わらない |
| `FixedRouteValidatorTest` | 42 | FIXED の固定経路の配線前検査 (ADR-0009、ADR-0010)。計画 08 の F01〜F12、四方向の外向き・辺に沿う移動・内向き、終点だけの指定矛盾、角のポート、小数座標での同一直線の判定 (外積と内積の許容)、逆行、境界への一点接触、退出後の再侵入、余白が重なる別ノード間の直進、複数図形への侵入のまとめ方、正常・警告のみ・エラーの辺の混在 (診断の順序と描画対象)、表示用の文面と描画対象の受け渡し、型の構築時検査。08a で A01〜A07 (角のポートと入力不整合)、その逆方向、四隅の角と辺に沿う退出、片端だけの明示、入力不整合の辺があっても他の辺の検査を続けること、`FixedEnd` の新しい契約 (方向が違っても拒否しない) を加えた。プロセスなし |
| `FixedRouteResultTest` | 7 | 08a で新設。辺ごとの結果 `EdgeValidation` と集計 `Result` (ADR-0010)。正常・警告のみ・複数 ERROR・ERROR と WARNING 併発の混在で入力順にちょうど 1 件、空入力、図形なし、拒否した辺の元の点列 (入力と同じインスタンス)、別の辺の診断と null の拒否、防御的コピー、2000 辺 (正常とエラーを交互) での順序と一意性 (時間で合否にしない)、`diagnosticsFor` の索引、等価性。プロセスなし |
| `FixedRouteCollinearityEvaluationTest` | 8 | 08a で新設。同一直線判定の評価。現行の相対許容 1e-9 と、座標差の誤差伝播 (ULP) に基づく比較版 (試験コードだけに置く) を同じ入力で比べる。2e-9 のずれ、08 の F02・F03、小数の同一直線、逆行、平行移動・拡大縮小 (本体・余白も合わせる)、短い区間、座標 1e7、通常の座標での短い区間 (08a のレビューの再現。始点 X = 1000 と 9000)、境界直前と境界上、外向き成分・端点一致・矩形内部に許容値を流用しないこと。プロセスなし |
| `DiagnosticTest` | 5 | 08a で新設。重大度の一元化 (ADR-0010)。7 コードの重大度 (侵入だけ WARNING)、`of` はコードから重大度を取り矛盾は拒否、`severity` / `isError` / `display` / 描画可否が全コードで同じ判定に従うこと、侵入の表示例、null と空白の拒否。プロセスなし |
| `LibavoidEdgeRouterTest` | 55 | 偽のレイアウト呼び出しで経路を差し込む。結果の順序、応答欠落、横切る経路、斜めの経路、非有限座標、ノード移動、`INVALID_ENDPOINT` (ラベルを接続先にした場合の 4 件を含む)、プロセスを起動しない場合 (空、固定経路のみ、障害物のみ)、小数座標の端点補正 (始点・終点、X・Y 方向、許容誤差外、途中の障害物、補正による非直交の隠蔽なし)、複数障害物への侵入 (ID は入力順で各 1 回、経路上の順序には従わない、下辺に触れるだけの障害物なら同じ経路を成功として返す)、余白と出口規則 (余白 4 のノードの受理、帯だけを通る経路、帯の中での折れ、境界に沿う経路の向き違反、第三者の辺、端点のずれた応答)、同じポートに戻る自己ループ (長さ 0 の応答、端点補正後に全点が一致する応答、帯の中での折り返し、境界での折り返し。不正 2 系統と正常辺の混在で辺ごとの種別・理由・結果順と正常辺の点列を固定)、探索用バッファの設定値 |
| `LibavoidFailureClassifierTest` | 9 | ELK の例外文言と種別の対応。プロセスなし |
| `LibavoidEdgeRouterIntegrationTest` | 21 | 結合試験クラス。実プロセスを起動する 19 件のほか、プロセスを起動しない 2 件 (起動しない条件の検査、JAR 内の実行ファイルの確認) を含む。下表 |
| `ViaOrderCheckerTest` | 39 | 09 で新設、09a で修正と追加 (+17)、09b で追加 (+6)。必須通過点の通過順の判定器 (`ViaOrderChecker`、テスト用の範囲)。直線上の点、折れ点、逆順、欠落、同じ線分の複数回通過、連続する同一地点、始点・終点と一致する点、長さ 0 の区間だけの経路、1e-9 のずれ (許容値なし)、斜めの区間、線分途中の点を点列に保持する。09a で終点の外側の点の誤受理 (C01)、往復する経路への挿入位置 (C02)、道のりが丸まって同じになる別の通過、1 ULP の内外、共通頂点、一括挿入を加えた。09b で符号付きゼロだけが違う 2 点を同じ位置として扱うこと (同じ通過にしない、戻りの区間を使う、共通頂点を二重に数えない、`samePass`、一括挿入、正の微小な前進は別の通過) を加えた。プロセスなし |
| `ViaFeasibilitySpikeTest` | 15 | 09 で新設。結合試験クラス。候補 A (必須点を仮想要素に置き、元の辺を区間に分けて現行ルーターで配線する) の試作 `ViaCandidateA` を V01〜V12 で実プロセスに渡す (下記「VIA の実現性の調査 (09)」)。0 サイズの仮想要素や退化した軸側のピンで server を異常終了させる試験を 4 回含む (1 回約 0.5〜0.7 秒)。09b で ID 衝突の試験を「衝突しても内部で別名にして元の ID で成功する」契約に置き換えた。結果は `docs/plans/09-via-review.md` |
| `ViaVerificationSpikeTest` | 8 | 09a で新設。結合試験クラス。A-line を四方向 (D01〜D04) と水平・垂直の混在 (M01〜M04) で実プロセスに渡し、方向の自動決定規則 (09 の規則、主軸規則、対向ポート 4^n の全探索) を 15 入力で比べ、座標精度 (6 有効桁) を実測し、自己重複の分類を実測経路に適用する (下記「VIA の適用範囲の検証 (09a)」)。異常終了を起こす試験はない。結果は `docs/plans/09a-via-review.md` |
| `ViaMixedSpikeTest` | 19 | 09a で新設、09b で追加 (+8)、09c で追加 (+5)。結合試験クラス。AUTO・正常な VIA・通過不能な VIA・FIXED の混在 (入力順、起動前検査の前後)、共有必須点、再訪・始終点との一致、模擬応答 (区間欠落・プロセス異常・タイムアウト)、10×10 の縦横・複数点 VIA の同一 JVM での 10 回反復 (09a。結果は `docs/plans/09a-via-review.md`)。09b で AUTO と VIA を混在させた入力列の順序 (B06〜B10)、生成 ID が利用者の ID と衝突したときの別名 (B11〜B14)、元の入力の ID の重複の拒否を加え、ID 衝突の旧試験を置き換えた (結果は `docs/plans/09b-via-review.md`)。09c で未定義参照の辺だけを起動前に拒否すること (C01〜C04)、予約と再採番 (C05)、原因別の診断 (C06)、全件拒否とグラフ障害の併発 (C07)、現行 `RoutingRequest` と試作 `plan` の ID の契約差 (C08) を加え、V12x を元のグリッド順の混列入力で `runOrdered` に渡すように変えた (C09。結果は `docs/plans/09c-via-review.md`) |
| `SelfOverlapAnalyzerTest` | 20 | 09a で新設、09b で追加 (+10)。経路の自己重複の分類 (`SelfOverlapAnalyzer`、テスト用の範囲)。隣接する区間の逆走、離れた区間の同方向・逆方向の重複、点接触、直交する自己交差、再訪、順方向の分割、重複頂点を手書きの点列で試す。09b で直交許容値内の微小な斜線 (往復は逆走、隣接する垂直線とは重複なし)、斜めの部分重複、平行で離れた斜線、端点だけの接触、交わる斜線、許容値なしの確認、再訪の符号付きゼロを加えた。プロセスなし |
| `CoordinatePrecisionTest` | 6 | 09a で新設。server の出力の有効数字 6 桁を模擬し、平行移動後の帯ごとに保てる刻み、中心ポート、自動生成座標の整列、平行移動量の見直し、表現できない座標の事前判定を机上で評価する。プロセスなし |

結合試験のケースと結果。「プロセス」はその試験がネイティブ実行ファイルを起動するかどうか。

| ケース | プロセス | 経路 (PoC のテストデータ) |
|---|---|---|
| 対照 (A・B だけ) | 起動 | (100,110)→(400,110)。A・B の位置と寸法は不変 |
| ラベルあり | 起動 | (100,110)→(143,110)→(143,89.5)→(357,89.5)→(357,110)→(400,110)。上側に迂回し、[186, 90, 128, 40] の内部を通らない。横線は禁止領域の上端 90 − 0.5 (07 より。05 の記録は y = 86 で、経路は余白からさらに 4px 離れていた。`shapeBufferDistance` の既定値 4 による) |
| 配線の前後でノードとポートが不変 | 起動 | ELK に渡したグラフ (配線前) と配線後で位置・寸法が同じ。呼び出し回数 1。探索用バッファは 0.5 |
| 同一入力の反復 (1 辺) | 起動 | 1 件で 4 回配線。4 回とも同一 |
| 同一 JVM で 10×10 (119 辺) を 10 回 | 起動 | 1 件で 10 回配線。毎回 `Completed`、ID 列は入力と同じ、119 辺とも成功。成功辺の点列 (丸めず) と失敗辺の種別は 10 回とも初回と一致 (10 回中 1 種類) |
| 第三者の辺と余白 4 の帯 (A-13、A-09) | 起動 | 2 件。D の SOUTH (102,40) → E の NORTH (102,180)。A の余白 4 なら A の右の帯を避けて x = 104.5 (禁止領域の右端 104 + 0.5) を通る。A の余白 0 なら x = 102 はバッファ 0.5 の外なので直線のまま |
| 小数座標の本体の横を通る第三者の辺 (C-05、C-07) | 起動 | 1 件で 12 回配線 (A の幅 100.1、100.2、100.3、100.7、100.01、100.6 × x = 0、0.1)。12 例すべて禁止領域の境界から 0.5 (誤差 1e-13 未満) 離れ、侵入と判定されない |
| 隙間 1〜10px (C-02) | 起動 | 1 件で 20 回配線 (余白 0、B = 0.5)。横に並べた対向ポートの直接接続と、縦に並べた 2 図形の隙間を横切る第三者の辺。各整数幅ですべて直線 (2 点) |
| 余白 4 の 10×10 (119 辺) を 10 回 | 起動 | 1 件で 10 回配線 (B = 4.5)。毎回 119 辺とも成功、全辺が禁止領域・出口規則・接続方向を満たす。10 回中 1 種類 |
| 離れた図形の余白の影響 (B-06) | 起動 | 1 件で 8 回配線 (4 条件 × 直接接続・第三者の通過)。B の値は必須とし、経路は記録 (下記「ADR-0006 の実装と実測」) |
| エッジの入力順を入れ替え | 起動 | 辺ごとの経路は同一、結果は入力順 |
| 同一ポートから 2 辺 (A→B、A→C) | 起動 | 両方とも有効。始点側の区間 (100,110)→(143,110) を共有する |
| 固定経路のみ / 空のグラフ | 起動しない | 結果なしの `Completed`。呼び出し回数 0 を検査 |
| 経路なし (壁が塞ぐ) | 起動 | `Completed` の中で F1 だけ `UNSATISFIABLE_CONSTRAINT`。理由に壁の ID |
| 接続点が EAST 辺上にない | 起動 | F3 だけ `INVALID_ENDPOINT`、F1 は配線 |
| 原点を通る直線 | 起動 | (-20,0)→(20,0)。迂回しない (平行移動の効果) |
| 期限 1ms、グリッド 10×10 (119 辺) | 起動 | `Failed(TIMEOUT)`。所要 530〜545ms |
| 性能測定 | 起動 | 1 件で 16 回配線 (1 辺 10 回、10×10 と 20×20 各 3 回)。主張なし。所要時間と辺ごとの成否を記録する (「性能」参照) |
| JAR 内の実行ファイル | 起動しない | クラスパス上の `/libavoid-server/<os>` と ELF ヘッダを確認する |

失敗の分類のうち再現できたもの:

| 種別 | 単位 | 再現 | 方法 |
|---|---|---|---|
| `EXECUTABLE_MISSING` | グラフ | 分類規則のみ | 文言による単体試験。実プロセスでは未再現 (バイナリを欠かす手段がない) |
| `START_FAILED` | グラフ | 分類規則のみ | 文言による単体試験。共有ライブラリ欠落時の終了コード 127 も規則として固定。実プロセスでは未再現 |
| `TIMEOUT` | グラフ | **再現** | 期限 1ms で実際に期限切れにし、`Failed(TIMEOUT)` を確認 |
| `ABNORMAL_EXIT` | グラフ | 分類規則のみ | 文言と経過時間による単体試験。実プロセスでは未再現 (server を異常終了させる入力がない) |
| `PROTOCOL_ERROR` | グラフ | 偽の呼び出しで固定 | 応答欠落、斜めの経路、非有限座標、ノード移動、解読失敗。実プロセスでは発生しない (server は全コネクタを出力する) |
| `NO_ROUTE` | エッジ | 発生しない | server は経路を見つけられないとき障害物を横切る直線を返し、欠落は出力しない |
| `INVALID_ENDPOINT` | エッジ | **再現** | 辺上にない接続点、図形にないノード、接続点を持てない要素 (ラベル) を指す接続点 |
| `UNSATISFIABLE_CONSTRAINT` | エッジ | **再現** | 壁が塞ぐケース (実プロセス)。接続方向の違反、帯の中での折れ返し、余白 4 のノードで端点が 4px ずれた応答 (偽の呼び出し) |
| `UNSUPPORTED_CONSTRAINT` | エッジ | 発生しない | routing は返さない (現行の `RouteRequest` に経由点がない)。application は未実装 (ADR-0002 決定10 の旧設計では application が集約)。ADR-0012 決定3 では VIA を扱えない `EdgeRouter` 実装がその辺に返す (12 で実装) |

### ADR-0002 の検証事項の結果

| 検証事項 | 結果 (2026-12-27) |
|---|---|
| 同一入力での配線結果の再現性 | 要求ごとに新規プロセスにすれば再現性あり (1 辺、同一ポート 2 辺、グリッド 5×5、10×10 で確認)。10×10 の同一 JVM で 10 回の反復は結合試験で辺ごとの点列と失敗種別を比べて固定した (「再現性」参照)。プロセス再利用ではスパイクの測定で複数辺のグラフが毎回異なったが、現行のアダプターでプール破棄を無効にしたときは再現しなかった (同上)。7×7 の新規プロセスでの反復は未測定、その他の規模と別マシン・別ビルド間の一致は未検証 (ADR-0005) |
| エッジの入力順による配線結果の変化 | なし (同一ポートから出る 2 辺で確認)。辺ごとの経路は同一、結果は入力順 |
| 同一ポートから複数辺が出る場合の挙動 | 2 辺 (別接続先) は始点側の区間を共有し、それぞれ有効。同一接続先の 2 辺はプロセス再利用時に片方が退化した直線になることがあり、新規プロセスでは 2 本が完全に重なる直線になった。`UNSATISFIABLE_CONSTRAINT` にはならない |
| 固定経路のみで構成されたグラフ | プロセスを起動しない (呼び出し回数 0 で確認) |
| 接続元・接続先の障害物との接触判定 | 内部交差の判定だけなので、境界に載る始点・終点は侵入と誤判定しない (単体試験と実プロセスの経路で確認)。ただし小数座標の接続点は平行移動から戻すときの丸め誤差で境界の内側に落ち、誤判定になった。許容誤差内の端点を接続点に合わせてから検証するように修正した (ADR-0004、「座標の平行移動による端点の丸め誤差」参照) |
| 配線後の座標丸めによる制約違反 | 未検証。丸めは実装していない。libavoid は nudge で小数座標を返すことがある (例: 2727.33)。探索用バッファが要求余白より 0.5 大きいので整数丸めでも禁止領域への侵入は起きにくいと期待できるが、測っていない |

### ADR-0006 の実装と実測 (2026-12-28)

実装は `docs/adr/0007-java-diagram-engine.md` に記録した (計画 `docs/plans/07-obstacle-implementation.md`)。06 の追加検証 A-01〜A-13、B-01〜B-08、C-01〜C-09 は `ElkGraphMapper` や実プロセスを直接呼ぶ測定だった。ここでは公開の配線処理 (`LibavoidEdgeRouter.route()`) を経由して同じ入力を流し、探索用バッファ B の値と、成功した経路の制約遵守 (禁止領域・出口規則・接続方向を `RouteConstraints` で再検証) を確認した。環境は「確認済み環境」のとおり。

| ケース | 実測 (ルーター経由) | 06 の測定との差 |
|---|---|---|
| 対照 (A・B のみ、余白 0) | (100,110)→(400,110)。B = 0.5 | 同じ |
| ラベルあり (ノード余白 0、ラベル本体 [190, 94, 120, 32] + 余白 4) | (100,110)→(143,110)→(143,89.5)→(357,89.5)→(357,110)→(400,110)。B = 0.5。始終点は接続点に一致、ノード・ポート不変 | 05 の記録は横線 y = 86 (バッファ既定 4)。y = 89.5 は 06 C-01 と同じ。縦線 (143、357) は同じ |
| 同一ポートから 2 辺 (ラベルあり) | F1 は上と同じ。F2 は (100,110)→(143,110)→(143,220)→(450,220)→(450,300) | C-01 と同じ形 |
| 第三者の辺、A の余白 4 (A-13) | (102,40)→(102,60)→(104.5,60)→(104.5,160)→(102,160)→(102,180)。B = 4.5。A の禁止領域 [-4, 76, 108, 68] の右端 104 + 0.5 | 06 は x = 104 (バッファ 4 で A4 を渡した)。0.5 だけ遠い |
| 第三者の辺、A の余白 0 (A-09) | (102,40)→(102,180) の直線。B = 0.5 | 06 は x = 104 に迂回 (バッファ既定 4)。バッファ 0.5 では x = 102 はバッファの外なので迂回しない |
| 小数座標の本体の横を通る第三者の辺 (C-05、C-07) | 12 例すべて、縦線は禁止領域の右端から 0.5 (誤差 1e-13 未満)。例: 幅 100.1、x = 0 → x = 104.59999999999991 (禁止領域の右端 104.1 から 0.49999999999991) | C-07 と同じ。バッファ 4 (余白と同じ) では 12 例中 8 例が誤検出 (C-05)。検証に許容は置いていない |
| 隙間 1〜10px、余白 0、B = 0.5 (C-02) | 横に並べた対向ポートの直接接続 10 通りと、縦に並べた 2 図形の隙間 (y = 140 + 隙間/2) を横切る第三者の辺 10 通り。すべて直線 (2 点) | C-02 と同じ |
| グリッド 10×10 (119 辺)、余白 0、B = 0.5 (C-03) | 同一 JVM で 10 回 (要求ごとに新規プロセス)。毎回 119 辺とも成功、全辺が制約を満たす。10 回中 1 種類。指紋 e478407a | C-03 は mapper 直接。結果の種類数は同じ |
| グリッド 10×10 (119 辺)、余白 4、B = 4.5 (C-09) | 同一 JVM で 10 回。毎回 119 辺とも成功、全辺が制約を満たす (接続方向の違反 0 本、禁止領域 (本体 + 4) への侵入 0 本)。10 回中 1 種類。指紋 84e97f0a | C-09 は mapper 直接。結果の種類数は同じ |

**性能 (参考)。** `性能を記録する` のこの実行 (新規 JVM 1 回、外部プロセス起動を含みばらつきがある) は、1 辺が 7〜12ms、10×10 (119 辺) が 20〜21ms、20×20 (479 辺) が 140〜151ms、失敗辺 0。05d の記録は 1 辺 8〜17ms、119 辺 30〜40ms、479 辺 146〜177ms だった。バッファと経路が変わったため単純な前後比較ではなく、時間短縮は主張しない。

**離れたノードの余白が及ぼす影響 (06 B-06 の追加計測)。** A [0, 80, 100, 60]・B [0, 156, 100, 60] (本体間 16px)、余白 4。対向ポートの直接接続 (A の SOUTH (50,140) → B の NORTH (50,156)) と、隙間を横切る第三者の辺 (L [−100, 128, 80, 40] の EAST (−20,148) → R [200, 128, 80, 40] の WEST (200,148)。L・R の余白 4) を別の要求で測った。対象経路から離れた [1000, 1000, 40, 40] に本体寸法をそろえた図形を 1 つだけ加えて比較する (4 条件 × 2 要求 = 8 回配線)。

| 条件 | 期待する B | 実測 B | 直接接続 | 第三者の通過 |
|---|---:|---:|---|---|
| 追加なし | 4.5 | 4.5 | 直線 (50,140)→(50,156) | 直線 (−20,148)→(200,148) |
| Node、余白 4 | 4.5 | 4.5 | 同上 | 同上 |
| Node、余白 20 | 20.5 | 20.5 | 同上 | 同上 |
| Obstacle、余白 20 | 4.5 | 4.5 | 同上 | 同上 |

- B の値は表のとおりになった (必須)。8 回とも成功し、経路はすべて直線で、`RouteConstraints` の再検証を満たした。条件間で経路は一致したが、これは要求していない記録である。
- Node 余白 20 (B = 20.5) では、A・B (余白 4) のバッファ帯 (140 + 20.5 = 160.5 > 156 − 20.5 = 135.5) が重なるのに、第三者の辺は隙間 (y = 148) を直線で通った。06 B-06 (ii) はバッファ 20 で図形の中心を結ぶ直線 (探索失敗) を返したが、あちらは全図形を余白込み矩形で渡す前回の案で、今回は本体を渡している。libavoid がバッファを守れなくても PDK の制約 (要求余白 4) は満たされているので、この経路は正当である。バッファ帯の規則がこの入力で当てはまらない理由は特定していない (下記「未検証」)。

**この実装が受け入れる制約** (ADR-0006「この決定が受け入れる制約」の 9 件。ここでは利用者が気づきやすいものだけ抜粋)。

- 余白は最低保証距離で、探索は必ずそれより 0.5 以上離れる。要求と探索距離が一致することはない。
- バッファはグラフ全体に一律。接続可ノードの余白が違うとき、小さいノードは「最大の余白 + 0.5」だけ離される。離れた図形の追加で接続可ノードの最大余白が変わると、他の場所の配線結果も変わり得る (上の追加計測では経路は変わらなかった)。
- PDK 上は成立する配線でも、探索の過剰制約で見つからないことがある (帯)。その場合は `UNSATISFIABLE_CONSTRAINT` として返る (理由は端点不一致)。
- 整数の位置に小数の寸法のノードを置くと隙間が小数になり、帯 [0.5, 1) に入ることがある (06 C-04。今回は測っていない)。寸法を整数に丸めるか、隙間を 1px 以上空けることは layout (phase 2) の要件。
- 余白 0 の図では線はノードの境界から 0.5px を通る。既定の余白を 0 にしないことは diagram・layout (phase 2・5) の要件。
- libavoid 0.3.1 は、バッファが部分的に重なる 2 図形を直接接続できない (帯)。余白 0 なら帯は [0.5, 1)、余白 4 なら [4.5, 9)。PDK の規則では余白の重なる直接接続は許容されるので、余白の重なりは配置時に警告する (phase 4)。

### 出口規則の訂正 (07a、2026-12-29)

07 のレビューで `RouteConstraints` が誤って受理する 2 系統 (同じノードの両端で余白の帯の中で折れ返す経路、長さ 0 でない区間が一つもない経路) を修正した (計画 `docs/plans/07a-route-constraints-fix.md`、記録 `docs/adr/0008-java-diagram-engine.md`)。判定は AUTO の検証と FIXED の検査で共通なので、修正は `RouteConstraints` だけである。ELK への変換、探索用バッファ、geometry の許容値、FIXED・VIA の仕様は変えていない。現行の規則は設計書 [経路の検証](../docs/design/engine/routing/constraints.md) の「判定の規則」5、「自己ループと直接接続 (`ownAreaAllows`)」「守る条件」。以下は修正当時の記録 (入力、修正前後の比較、再実行) である。

入力は A の本体 [0, 80, 100, 60]、余白 4 (禁止領域 [-4, 76, 108, 68]、右端 104)、始点・終点とも A の EAST (100, 110) に戻る自己ループ。X 座標の列はすべて Y = 110。修正前は `7a34ece` の `RouteConstraints`、修正後は `5c46048` を同じ入力で呼んで確認した (jshell、単体試験と同じ判定)。期待値は計画の表から固定した。**実プロセス (libavoid-server) がこの形の経路を返すことは確認していない** (`LibavoidEdgeRouterTest` の模擬応答だけ)。

| X 座標の列 | 期待 | 修正前 `7a34ece` | 修正後 `5c46048` |
|---|---|---|---|
| 100 → 102 → 100 | 違反、侵入 ID は A 一つ | 誤受理 (`Violations[crossedIds=[], directions=[]]`) | `crossedIds=[A]`、向き違反なし |
| 100 → 102 → 102 → 100 | 違反 | 誤受理 (同上) | `crossedIds=[A]` |
| 100 → 104 → 100 | 許容 (境界に達している) | 許容 | 許容 |
| 100 → 102 → 104 → 102 → 100 | 許容 (同一直線上の中間点) | 許容 | 許容 |
| 100 → 110 → 100 | 許容 (禁止領域の外で折り返す) | 許容 | 許容 |
| 100 → 100、100 → 100 → 100 | 違反 (有効な区間がない) | 誤受理 (`isEmpty() = true`) | `noEffectiveSegment = true`、`crossedIds=[]`、`directions=[]` |

- 修正 1 (07a-1、`9d85a9e`)。`Violations` に `noEffectiveSegment` を加え、`isEmpty()` と `NONE` を整合させた。`RouteValidator` は「経路に長さ 0 でない区間がない (接続方向を確認できない)」を向き違反の位置の理由にする。AUTO では始点と終点が同じ接続点に一致する自己ループに長さ 0 の応答が返ると `Routed` になっていたが、その辺だけ `UNSATISFIABLE_CONSTRAINT` になる。端点補正 (1e-6) の後に全点が一致する応答も同じ扱い。余白 0 と 4 で同じ結果。
- 修正 2 (07a-2、`5c46048`)。`exitSegments` が走査の到達を返し、`ownAreaAllows` は同一ノードなら到達した走査だけを許容する。四方向で境界の 1 ULP 手前 (EAST は `Math.nextDown(104.0)`) と 1px 手前を違反、境界上と 6px 先を許容と確認した。余白 0 では本体の境界が禁止領域の境界なので、ポートの外で折り返しても違反にならない。異なるノードの対向ポートの直接接続 (余白の重なり) は従来どおり許容。
- 再実行。既存の別ポートの自己ループ、対向する別ノードの直線、帯の中での方向転換 (レビューの 7 経路)、退出後の再侵入、第三者の辺による帯の横断は結果が変わらなかった (該当する単体試験がすべて成功)。

### 固定経路の検査 (08、2026-12-29)

FIXED の固定経路の配線前検査を `validation.FixedRouteValidator` に実装した (計画 `docs/plans/08-fixed-route-validation-v2.md`、記録 `docs/adr/0009-java-diagram-engine.md`)。配置と接続点が確定したあと、AUTO の配線を始める前に呼ぶ。斜線と任意の角度の折れを許容し、禁止領域への侵入は警告として報告して描画を続ける。経路を補正・削除・再配線しない。ELK を起動せず、`routing.libavoid` に依存しない。

入出力の型、辺 1 本の検査順、判定と重大度、明示方向の矛盾、余白からの退出と侵入、診断の構造は設計書 [FIXED の配線前検査](../docs/design/engine/validation/fixed.md) に移した (「入力」「結果」「診断」「辺 1 本の検査順」「端の解決と角の接続点」「明示方向の矛盾」「余白からの退出と侵入」「エラーの種別と文言」)。以下は試験の期待値の由来と実装当時の記録である。実装当時の `Result` は record `(diagramId, drawable, diagnostics)` で、08a で `Result(diagramId, edgeValidations)` に変わった (下記「固定経路の検査の改善 (08a)」)。`display()` の文言は 08a で「維持します」から「変更しません」に変えた。

**再現 (単体試験 `FixedRouteValidatorTest`、プロセスなし)。** 基準図は A = [0, 80, 100, 60]、B = [400, 80, 100, 60]、余白 4 (禁止領域の右端 104、左端 396)、P = (100, 110) は A の EAST、Q = (400, 110) は B の WEST。期待値は計画の表から固定した。

| ID | 入力 | 結果 |
|---|---|---|
| F01 | P → (250, 40) → Q | 診断なし。3 点保持 |
| F02 | P → (101, 100) → (110, 10) → Q | 診断なし (傾き -10 の同一直線、上辺から斜めに退出) |
| F03 | P → (102, 108) → (110, 106) → Q | WARNING 侵入 [A] のみ。描画対象に残る |
| F04 | P → (100, 60) → (300, 60) → Q、EAST 明示 | ERROR 方向 SOURCE (変位 (0, -50)) と WARNING 侵入 [A]。描画対象から除く |
| F05 | F04 で始点方向だけ未指定 | WARNING 侵入 [A] のみ。描画対象に残る |
| F06 | P → Q、ラベル [190, 94, 120, 32] 余白 4 | WARNING 侵入 [L1] 1 件 |
| F07 | P → Q、ラベル [190, 112, 120, 32] 余白 4 | WARNING 侵入 [L1] 1 件 (余白だけ。F06 と同種別) |
| F08 | P → Q、ラベル [190, 114, 120, 32] 余白 4 | 診断なし (境界上) |
| F09 | F01 + N3 [165, 70, 20, 20] 余白 0 | WARNING 侵入 [N3]。点列は入力と同じインスタンス |
| F10 | P → (102, 110) → P / P → (104, 110) → P | 前者 WARNING 侵入 [A]、後者診断なし |
| F11 | P → P → P / P → P → Q → Q | 前者 ERROR 有効区間なし 1 件、後者診断なしで 4 点保持 |
| F12 | 未知 ID / 接続不可 ID / 指定辺の外 / 始終点ずれ | 各 ERROR。端と対象 ID を識別。自動修正なし |

追加ケース (四方向、終点だけの矛盾、角、小数座標、逆行、境界接触、再侵入、重なる余白、混在) の結果は `docs/adr/0009-java-diagram-engine.md`「理由と根拠」。**表示層 (cli) と Scene は未実装**で、診断の表示は `Diagnostic.display()` の文面と `drawable` の受け渡しを試験の呼び出し側で確認しただけである (実画面への表示は未接続)。

### 固定経路の検査の改善 (08a、2026-12-29)

08 のレビューで見つかった 4 件 (角のポートで正当な明示が生成時に拒否される、重大度が呼び出し側で任意に指定できる、辺ごとの結果が持たず `rejected()` がリストの `contains` を繰り返す、検査が 1 メソッドに集中する) を改善した (計画 `docs/plans/08a-fixed-route-refinement.md`、記録 `docs/adr/0010-java-diagram-engine.md`)。基準は 08 完了の `1a47504`。自動修正なし、斜線の許容、ERROR の辺だけを描画対象から除くこと、診断の順序 (接続先の解決、辺上の判定、始点・終点の一致、有効な区間、明示方向、侵入) は変えていない。

**公開 API の変更と移行。**

| 変更前 (08) | 変更後 (08a) | 移行 |
|---|---|---|
| `FixedEnd` は明示方向が `Endpoint.side()` と違うと `IllegalArgumentException` | 拒否しない。`FixedEnd.effectiveSide()` (明示があれば明示、なければ解決済みの辺) を追加 | 角の指定で例外を避けるために `Endpoint` の side を明示に合わせていた呼び出し側は、layout の解決結果をそのまま渡す。利用コードなし |
| `FixedRouteValidator.Result` は record `(diagramId, drawable, diagnostics)` | 不変クラス。コンストラクターは `Result(diagramId, List<EdgeValidation>)`。`diagramId()` は同じ意味、`drawable()`、`diagnostics()`、`rejected()`、`hasErrors()`、`diagnosticsFor(EdgeId)` は同じ意味・順序。`edgeValidations()` を追加 | `new Result(diagramId, drawable, diagnostics)` は `new Result(diagramId, edgeValidations)` へ。診断は `EdgeValidation` の中に置く。利用コードなし |
| `Diagnostic(code, severity, ...)` は任意の重大度を受けた | 重大度は `code.severity()` と同じであることが必須 (矛盾は `IllegalArgumentException`)。`Diagnostic.of(code, ...)` はコードから重大度を取る | 7 引数で正しい重大度を渡していればそのまま動く |
| `DiagnosticCode` は重大度を持たなかった | `DiagnosticCode.severity()`。侵入だけ WARNING、残る 6 つは ERROR | コード名は不変 |
| 侵入の文言「指定経路を維持します。」 | 「指定経路は変更しません。」 | 文言を解析している呼び出し側はない |
| 方向の不一致の文言「経路は終点へ (dx, dy) へ進み」 | 「経路は終点から直前の点へ (dx, dy) へ進み」 (表示する変位と同じ向き) | 同上 |

**角のポートの判定 (08a-1)。** 角の接続点は隣接する 2 辺のどちらにも属す。生成時には本体矩形が分からないので `FixedEnd` は拒否せず、検査時にノードを解決してから判定する。両方の辺上にあれば明示方向を優先する。適用条件の表 (端の状態ごとの辺上の判定、検査に使う方向、方向の検査、余白からの退出の走査、返る診断) は `docs/adr/0010-java-diagram-engine.md`「適用条件」と設計書 [FIXED の配線前検査](../docs/design/engine/validation/fixed.md) の「端の解決と角の接続点」に同じ表がある。設計書の表は 11c で「解決できない」の行に `FIXED_DIRECTION_MISMATCH` の併発を書き、「明示 = 解決済み」を辺上にあるかないかで分けた現行版である。退出の走査は表のどの行でも「検査に使う方向」で行う。この規則は FIXED の配線前検査だけに適用し、AUTO の `RouteConstraints.check` (解決済みの辺で走査し、向きは主軸で判定) は変えない。接続元と接続先のそれぞれに独立に適用する。以下の A01〜A07 は期待値の由来である。

A の本体 [0, 80, 100, 60]、B は [400, 80, 100, 60]、余白 4。終点 Q = (400, 110)、WEST 明示。始点からの点列。期待値は計画の表から固定した (`FixedRouteValidatorTest`)。

| ID | 解決済み / 明示 | 経路 | 実測 |
|---|---|---|---|
| A01 | NORTH / EAST | (100,80) → (120,80) → Q | 診断なし。退出にも EAST を使用 |
| A02 | EAST / NORTH | (100,80) → (100,60) → (300,60) → Q | 診断なし。退出にも NORTH を使用 (解決済みの EAST で走査すると A の誤警告になる) |
| A03 | EAST / NORTH | (100,110) → (100,60) → (300,60) → Q | ERROR OFF_EDGE SOURCE [A] (明示方向 NORTH が不成立)。方向の不一致なし |
| A04 | EAST / WEST | (100,80) → (120,80) → Q | ERROR OFF_EDGE SOURCE [A] (明示方向 WEST が不成立) と WARNING 侵入 [A]。方向の不一致 (dx = 20 は WEST でない) は重ねない。警告は退出を明示した WEST で走査する規則による (A03・A07 も同じ規則だが経路が明示方向へ進むため警告にならない) |
| A05 | NORTH / EAST | (100,80) → (100,60) → (300,60) → Q | ERROR 方向 SOURCE (dx = 0) と WARNING 侵入 [A] |
| A06 | EAST / 明示なし | (100,110) → (100,60) → (300,60) → Q | WARNING 侵入 [A] のみ。描画対象に残る |
| A07 | NORTH / EAST | (100,110) → Q | ERROR OFF_EDGE SOURCE [A] (解決済みの辺 NORTH が不成立)。明示 EAST で隠さない |

- 経路と両端の情報を逆転すると、同じ判定が TARGET の端で返る (A01〜A07 すべて)。
- 四隅 (100,80)、(0,80)、(100,140)、(0,140) のそれぞれで、隣接する 2 辺を「解決済み / 明示」に入れ替えた。明示方向へ 20px 出て戻る自己ループは診断なし。解決済みの辺に沿って出て戻る自己ループは両端で方向 ERROR と A の警告。
- 片端だけの明示。北東の角で接続元だけ EAST を明示し接続先を未指定にすると、接続先は解決済みの NORTH で走査し、EAST から戻る区間は警告になる (方向の ERROR はない)。両端を明示すれば診断なし。未指定の端は layout の解決結果に従う。
- 入力不整合の辺 (A03、A05、A07) を正常辺と警告のみの辺 (A06) の間に置いても、全辺を検査し診断は辺の入力順で並ぶ。診断のない辺も `edgeValidations()` に残る。
- 08 の F01〜F12 は結果が変わらない (`FixedEnd.explicit(endpoint, endpoint.side())` を使う既存の試験がそのまま成功)。旧試験「方向不一致なら生成時に例外」は「拒否せず `effectiveSide()` が明示を優先する」に置き換え、null の拒否試験は残した。

**重大度の一元化 (08a-2)。** `DiagnosticCode` が重大度を持ち、`Diagnostic.of` がそれを取り、7 引数のコンストラクターは矛盾を拒否する規則と、表示例の文面は設計書 [FIXED の配線前検査](../docs/design/engine/validation/fixed.md) の「診断」「エラーの種別と文言」に書いた。全コードで `severity()`、`isError()`、`display()`、`EdgeValidation.drawable()` が同じ判定に従うこと、ERROR 併発時も侵入警告が WARNING のままであることを試験した (`DiagnosticTest`)。

**辺ごとの結果と集計 (08a-3)。** `EdgeValidation`、`Result` の契約 (入力順にちょうど 1 件、`diagnosticsFor` の索引、構築は O(E + D)、描画可否を独立したフラグとして持たない) は同設計書の「結果」に書いた。2000 辺 (正常と UNRESOLVED を交互) で `rejected()` と `drawable()` が入力順で一意なことを確認した (`FixedRouteResultTest`。時間は合否にしていない)。

**検査処理の分割 (08a-4)。** `FixedRouteValidator` は要求単位の準備 (禁止領域と `nodesById` を図ごとに 1 回)、辺ごとの呼び出し、結果の集計だけを担い、端と明示方向の検査は `FixedEndChecker` (`resolveAndLocate`、`checkMatch`、`checkDirection`)、余白からの退出と侵入は `FixedIntrusionChecker` (`crossedIds`、`exitScan`) に置く (どちらもパッケージ私有)。役割の分担は同設計書の「責務と境界」に書いた。分割の前後で 08 の全試験 (F01〜F12 と追加ケース) の診断順・重大度・点列が同じことを確認した。`validation` から `routing.libavoid` への依存はない。

**同一直線判定の比較 (評価のみ、仕様は変えていない)。** 現行は外積の相対許容 1e-9 (角度で約 1e-9 rad)。比較版は座標差の誤差伝播に基づく: 変位 `to - from` の誤差を `ulp(max(|from|, |to|))` と見積もり、外積の誤差の上限を `|ax|·errBy + |ay|·errBx + |bx|·errAy + |by|·errAx + 2ε(|ax·by| + |ay·bx|)` で見積もって、|外積| がこの上限以下なら同一直線とする (許容が入力の座標の大きさに応じて変わる絶対値)。比較版は `FixedRouteCollinearityEvaluationTest` だけに置き、本番には入れない。

| 入力 | 現行 (相対 1e-9) | 比較版 (誤差伝播) | 備考 |
|---|---|---|---|
| (100,110) → (102,110) → (106,110.000000002) → Q | 同一直線。診断なし | 折れ。(102,110) は帯の中で第 2 区間が帯の内部を通るので WARNING [A] になる | ずれ 2e-9 px は角度 5e-10 rad (許容内) だが、座標 110 の丸め誤差 (ulp 1.4e-14) の 10^5 倍 |
| F02 (傾き -10 が正確に等しい) | 同一直線 | 同一直線 | 外積 0 |
| F03 (傾き -1 → -0.25) | 折れ | 折れ | 外積 12 |
| 小数の同一直線 (100.1,110.2) → (100.3,110.0) → (100.9,109.4) | 同一直線 (外積 3.6e-15、相対 1.5e-14) | 同一直線 (上限 2.3e-14) | 丸め誤差の範囲 |
| 逆行 (102 → 101) | 同方向でない (内積 < 0) | 同方向でない | 折り返し |
| 上記 2e-9 の平行移動 (+1000, +1000) | 同一直線 | 折れ | ulp は 2.3e-13 に増えるが結論は同じ |
| 小数の同一直線の平行移動 | 同一直線 | 同一直線 | |
| 拡大 (×10、本体・余白・接続点も 10 倍) の 2e-8 のずれ | 同一直線。診断なし | 折れ | 角度は不変 |
| 縮小 (÷10) の 2e-10 のずれ | 同一直線。診断なし | (判定せず) | |
| 短い区間 1e-7 px で傾きの差 1e-3 rad | 折れ | 折れ | 丸め誤差 1.4e-14 より大きい |
| 短い区間で正確に同一直線 | 同一直線 | 同一直線 | |
| **通常の座標での短い区間 (レビューの再現)。傾き 1 の直線に 0.0001 px の区間。始点 X = 1000** | 同一直線。診断なし | 同一直線 | 変位 1.4e-4 px はしきい値 ulp(1000)/1e-9 = 1.1e-4 px の 1.25 倍 (外側)。外積が正確に 0 なのは x・y の丸めが偶然一致したため |
| **同じ形を X 方向に 8000 px 平行移動。始点 X = 9000** | **折れ (誤警告)**。WARNING [A] | 同一直線 | しきい値 1.8e-3 px の内側。x の丸め誤差 -7.1e-13 と y の -2.5e-14 が違い外積 6.8e-12、相対 3.4e-9 > 1e-9。WARNING なので描画対象に残る |
| 座標 1e7、数学的に傾き 1 の直線 | **折れ (誤警告)** | 同一直線 | ulp(1e7) = 1.9e-9、変位 0.3 に相対 6e-9 > 1e-9 (しきい値 1.9 px の内側) |
| 境界の 1 ULP 手前 / 境界上で折り返す自己ループ | WARNING [A] / 診断なし | (関与しない) | 到達は座標の比較のみ。同一直線判定は使わない |

- 差の原因。現行は「角度」で判定するので、座標の大きさによらず 1e-9 rad 以下を丸めとみなす。比較版は「その座標であり得る丸め誤差」で判定するので、座標が大きいほど許容が緩くなり、逆に小さい座標で 1e-9 rad 程度の微小な折れは折れとして検出する。
- 誤判定の条件。現行が丸め誤差を折れと誤るのは、変位の丸め誤差の相対値 ulp(座標) / |変位| が 1e-9 を超えるとき、すなわち **変位 |a| < ulp(座標) / 1e-9 ≈ 座標 × 1〜2e-7** の短い区間があるとき。座標 100 で 1.4e-5 px、1000 で 1.1e-4 px、9000 で 1.8e-3 px、1e4 で 2.3e-3 px、1e7 で 1.9 px。**座標の大きさだけでは決まらず、短い区間があれば通常の図の座標 (10^3〜10^4 px) でも起こる** (08a のレビューで再現。上の 2 行)。
- 運用上の影響。(i) 角度で丸め誤差より大きく 1e-9 rad 未満のずれは、比較版は折れ、現行は同一直線とする (座標 100・変位 4 px では横ずれ 5e-14〜4e-9 px。例の 2e-9 px がこれ)。目視できないので比較版の警告は実害がないが、利用者が「折れた」と指定したなら現行は見逃す。(ii) 現行の誤警告は、上の条件の短い区間があるときに WARNING として出る。ERROR にはならず、描画対象から除かれず、描画結果も変わらない (経路は変更しない)。利用者が 1e-4 px 程度の区間を直接指定するケースは限られる。layout が自動生成する小数座標でこのような短い区間が出るかは未確認。
- 方向の外向き成分 (`outward` は符号のみ)、端点一致 (`Endpoint.matches`、許容 1e-6 px)、矩形内部への侵入 (`Intersections.crossesInterior`、許容なし。境界の 1 ULP 手前で止まっても内部を通れば侵入) に、同一直線の許容値は使っていないことを確認した。
- **採否は未判断。** 既存仕様の変更が必要なら再現例と改善案を示して別途判断する (計画 §6)。現行のままにしてある。候補は「比較版への置き換え」「座標の大きさで許容を切り替える」「現行のまま」。レビューで通常の座標でも短い区間があれば誤警告 (WARNING) になることを確認したが、現時点でアルゴリズムは変えない (非常に短い区間、ERROR にならない、描画結果に影響しない、利用者が直接指定するケースは限られる)。再検討の契機は layout が小数座標を自動生成する状況 (そのような短い区間が実図に出るか)。実図でツールから 1e-9 rad 以下のずれが出るかも併せて測る。

**試験コマンド。** `mvn -f engine/pom.xml -Dtest=FixedRouteValidatorTest,FixedRouteResultTest,FixedRouteCollinearityEvaluationTest,DiagnosticTest,EndpointTest,RouteConstraintsTest test` は 105 件、失敗 0。`mvn -f engine/pom.xml clean verify` は 272 件、失敗 0、スキップ 0。`git diff --check` は指摘なし。

### VIA の実現性の調査 (09、2026-12-29)

VIA の必須通過点を現行の ELK Libavoid (0.12.2、libavoid-server v0.3.1) で扱えるかを、計画 `docs/plans/09-via-feasibility.md` に従って実プロセスで調べた。結果書は `docs/plans/09-via-review.md` (入力・実点列・分類・提案・未検証の一覧)。設計は採用していない。試作 (`ViaEdge`、`ViaOrderChecker`、`ViaCandidateA`) は `src/test` に隔離し、本番の `RouteRequest`・配線 API・依存版・プロセス管理は変えていない。application が VIA を `UNSUPPORTED_CONSTRAINT` とする契約は維持する。

- **ADR-0002 の候補 (幅・高さ 0 のダミーノードとポート) は使えない。** server が `orthogonal.cpp` の assertion で異常終了する (`ABNORMAL_EXIT`、6 回とも)。server の `addPort` はピン位置を「ポート中心 ÷ ノードの幅/高さ」の比率で置くため、0 サイズでは 0/0 = NaN になる (ソースから確認し、実測で裏付けた)。微小な正寸法 (0.01×0.01、1×1) はポートが中心から離れて必須点を通らない (接合の隔たり = 寸法)。
- **退化した線 (幅 0 × 高さ 1、または幅 1 × 高さ 0) と対向する辺のピンなら、直進する必須点を正確に通る。** 生の接合ずれ 0.0、必須点は頂点として残る、同一 JVM の 10 回で 1 種類、B は不変 (仮想要素の余白 0)、10×10 の 111 辺の経路は不変 (V12、余白 0 と 4、経路上の点と経路外の点)。折れ (直交する辺のピン) は表せない (退化した軸側のピンは NaN)。ポート方向は 16^n 通りあり、有限な組み合わせはすべて「成立」して大半が迂回・折返しになるので、PDK が方向を決める規則が必要。
- **server のテキスト出力は 6 桁。** 平行移動 (+1000) 後の座標で丸まり (1060.125 → 1060.12)、VIA の必須点も AUTO の端点も 1e-6 の補正を超えてずれる。整数座標や 1〜2 桁の小数なら影響しない。layout の座標仕様と ELK の本採用を決めるときに扱う。
- 区間単位の検査は鵜呑みにできない (V07。連結後に元の辺・元の図形で再検証する)。失敗は元の辺単位で局所化され (V11)、ID の衝突はプロセスを起動する前に拒否する (09b-4 で、元の入力の重複だけを拒否し生成 ID との衝突は内部で別名にする契約に変えた)。
- 提案は「条件付きで進む」。対象外の入力 (第三者の禁止領域の内部の点、始点・終点と一致する点と連続する同一地点、6 桁で保持できない座標) を明示的に拒否する範囲と、実装前に決める 3 点 (方向規則、桁数、自己重複) は結果書 §5 に示した。設計を採用する場合は後続の ADR に記録する。

### VIA の適用範囲の検証 (09a、2026-12-29)

09 の調査 (上記) をレビューした計画 `docs/plans/09a-via-verification.md` に従い、試作の通過順の判定器を修正し、A-line (退化した線 + 対向ピン) の適用範囲を実プロセスで確かめた。結果書は `docs/plans/09a-via-review.md`。設計は採用していない。試作は `src/test` に隔離したままで、本番の `RouteRequest`・配線 API・依存版・プロセス管理は変えていない。application が VIA を `UNSUPPORTED_CONSTRAINT` とする契約は維持する。

- **通過順の判定器の誤受理と挿入位置を修正した。** 9000 → 100 の経路で終点の外側の 99.9999999999999 を頂点・距離 0 で受理していた (減算の丸めで t = 1 になるため)。線分上の判定を元の座標の閉区間で行い、頂点は元の点との完全一致で決める。順序は道のりでなく元の線分番号と線分上の進行位置で比べる (道のりは丸まって別の通過が同じ値になる)。往復する経路への挿入は、照合した通過位置に基づき元の点列を一度たどって再構築する。
- **縦方向と水平・垂直の混在が成立した。** 1×0 (幅 1・高さ 0) の NORTH/SOUTH の対向ピンは 0×1 の WEST/EAST と対称で、四方向 × 余白 0・4 × 直線上・20px ずらしの 16 通りが生の接合ずれ 0 で通った。1 辺内で軸を切り替え、3 点以上でも連結後の再検証は違反なし。折れは必須点そのものでなく対向ピンの外側 0.5px の先で起きる (点そのものの 90 度の折れは表せない)。10×10 の縦横・複数点 8 辺は余白 0・4、経路上・経路外の 4 条件で同一 JVM の 10 回とも全辺が 1 種類。
- **方向は主軸規則を推奨。** 前後の点を結ぶ変位の主軸と符号から対向ポート 4 方向を選ぶと常に直進になり、15 入力中 12 で対向ポート 4^n の全探索 (n ≤ 3) の最良候補と一致する。09 の規則は折り返しを 6 点、直交する辺を 3 点で選ぶ。どの向きでも通過は「成立」し、差は長さ・折れ・自己重複だけで、最短の候補が重複を持つので長さだけでは選べない。
- **座標は有効数字 6 桁で決まる。** 平行移動 (+1000) 後の帯で保てる刻みが変わり (原座標 −900 で 0.0001 → 0.001、0 で 0.001 → 0.01、9000 で 0.01 → 0.1、99000 で 0.1 → 1)、VIA の必須点も AUTO の端点も 1e-6 を超えてずれると失敗になる。机上の模擬が 18 点の実測の読み取り値とすべて一致した。配線前に「6 桁で戻るか」を判定して拒否する案を推奨する (本番の許容値は緩めず、利用者の点は丸めない)。
- **自己重複は通過順とは別に判定する。** 正の長さの重複 (逆走・離れた重複) は失敗、点接触・直交する自己交差・再訪は警告を推奨する。09 の `countSelfOverlaps` は同一直線の重なりだけを数えており、V04 の手動の方向は自分自身を 3 回横切っていた。
- **失敗の切り分け。** 起動前検査 (既定で有効) が第三者の禁止領域の内部の点と方式未対応のピンを辺単位で除外し、残りを 1 回の起動で配線する。全辺が事前拒否なら起動 0 回。グラフ単位の失敗 (異常終了・タイムアウト・応答欠落) は元の分類のまま返し、「結果なし」を理由にした制約違反や個別の成功を作らない。FIXED は `fixedRoutes` に渡され点列は不変。別の辺が同じ必須点を共有しても成立する。
- 提案は「条件付きで進む」(結果書 §8〜§9 に対応入力・事前に拒否できる入力・探索後にしか判別できない失敗の具体例)。ELK 全体の本採用は保留のまま。
- **09b での訂正 (2026-12-30)。** 09a の入口は VIA と AUTO を別々のリストで受け、VIA を先頭に並べて処理していた。表示した交互順 ([V2, F1, V3]) は呼び出し元から渡っていない未検証の契約だった。また生成 ID が 1 つ衝突すると全 VIA が `ID_COLLISION` になり正常な AUTO の結果も消えていた。どちらも 09b で直した (下記「VIA の試作の修正 (09b)」)。09a の実測値はそのまま。

### VIA の試作の修正 (09b、2026-12-30)

09a のレビュー (計画 `docs/plans/09b-via-refinement.md`) が見つけた試作の不具合 2 件と、混在時の結果の扱い 2 件を修正した。結果書は `docs/plans/09b-via-review.md`。本番の `src/main`・`pom.xml`・AUTO・FIXED の仕様・ELK の設定・探索回数・座標グリッドは変えていない。VIA の本番対応、方向の再探索、ADR の採用は行っていない。各節を再現試験 (B01〜B14) を先に作って修正し、修正と試験を 1 コミットにまとめた。

- **自己重複 (09b-1)。** `SelfOverlapAnalyzer` は Y が等しくない区間をすべて垂直線として扱っていたため、直交許容値 (1e-6) 内の微小な斜線の往復を重複と検出せず、垂直線と微小な斜線の隣接を誤って重複に数えた。区間の向きを座標の完全一致で分け (長さ 0 / 水平 / 垂直 / 斜線)、斜線を含む組は元の端点で判定する。共線なら重なりの両端を元の頂点から取り線分上の長さを返し、非共線なら正の長さの重複に数えない (隣接は通常の折れ、離れた区間は点接触か自己交差)。共線性・交差の外積は `BigDecimal` で元の座標を正確に計算し、許容値は置かない (double の外積は、厳密に非共線な点で 0 になることがある。10 進で共線に見える (0,0)→(10,1e-7) と (4,4e-8) も double としては厳密に非共線なので重複に数えない)。直交性の許容値を距離許容値には流用しない。
- **符号付きゼロ (09b-2)。** `ViaOrderChecker` の同じ線分上の前後を `Double.compare` で比べていたため、-0.0 と +0.0 だけが違う 2 点を別の位置として受理していた。数値として等しければ同じ位置にし、挿入時の並べ替え・同一点照合・再訪判定の意味を揃えた。別の線分での再訪と `samePass` の規則は従来どおり。正の微小な移動は 0 とみなさない。
- **入力順 (09b-3)。** `ViaCandidateA` に AUTO と VIA を混在させた入力列 (`Input`、`runOrdered`) を設け、元の辺 ID と入力位置を分割の前に確定し、最後に元の列をたどって 1 辺 1 結果 (`RunResult.results()`) を組み立てた。VIA の区間化・事前除外・ルーターの返却順・報告の分類順に依存しない。事前拒否された辺も元の位置に返る。グラフ全体の失敗では個別結果を返さず分類を保つ (事前拒否との同時発生も同じ)。すべて事前拒否なら起動 0 回で失敗を入力順に返す。旧入口 (`run`) は VIA を先頭に並べた入力列として同じ処理に渡す。
- **生成 ID (09b-4)。** 元の図形・AUTO・VIA・FIXED の ID (事前拒否した辺を含む) を予約し、区間は `SegmentKey` (元の辺 ID と区間番号)、仮想要素は `DummyKey` (元の辺 ID と必須点番号) で対応付ける。ELK に渡す文字列は `IdIssuer` が別途発行し、予約済みなら「`名前~1`」「`名前~2`」… の決定的な順で別名にする。結果は対応表 (`RunResult.plan()`) から元の ID で戻す。文字列の見た目で仮 ID を判別しない。元の入力自体の重複は例外で拒否する (09c での訂正: 図形と辺が同名の場合は現行 `RoutingRequest` が受理するのに対し試作は拒否する。下記「VIA 試作の端点参照の検証 (09c)」)。09・09a の「生成 ID が衝突すれば起動しない」試験は理由を明記して新契約の試験 (B11〜B14) に置き換えた。`Status.ID_COLLISION` は削除。
- 作業中に 1 件、対応表を `Map.copyOf` で作ると走査順が JVM 起動ごとに変わることを見つけた (単独実行では合格し `clean verify` で失敗)。順序を保つ不変写像に直した。
- V12x (10×10・119 辺) の 8 条件を再実行し、09a と同じ (各 8/8 成功、10 回で 1 種類、対照からの変化 0/111 と 9/111) ことを確認した。署名には 1 辺 1 結果の列を含めた。

**試験コマンド。** `mvn -f engine/pom.xml test -Dtest=ViaOrderCheckerTest,SelfOverlapAnalyzerTest` は 59 件、失敗 0。`mvn -f engine/pom.xml clean verify` は 374 件、失敗 0、スキップ 0。`git diff --check` は指摘なし。

### VIA 試作の端点参照の検証 (09c、2026-12-30)

09b のレビュー (計画 `docs/plans/09c-via-endpoint-validation.md`) が見つけた「元の図形にない ID への端点参照が、仮想ノード追加後の検査を通る」問題を修正し、ID の契約差を記録し、V12x を元のグリッド順の混列入力で再実行した。結果書は `docs/plans/09c-via-review.md`。本番の `src/main`・`pom.xml`・ELK の設定・FIXED の検査・座標精度は変えていない。全体一意制約や予約語の禁止は導入していない (方針は `docs/adr/0011-id-policy.md`、下記「ID の採番・名前空間・互換性 (10)」)。

- **再現。** 余白 0 の A・B と、(250,110) を通る V2 (仮想ノードの既定の内部 ID は `__via__V2#0`) に、始点が未定義の `__via__V2#0` の EAST (250,110) である AUTO を加えると、元の図形だけの `EndpointValidator` は始点を拒否するのに、`runOrdered` は AUTO を `Routed` (250,110) → (400,110) にした (要求 `shapes=[A, B, __via__V2#0] edges=[F, V2#0, V2#1]`)。V2 がなければ起動 0 回で `Failed`。
- **端点の事前確定 (09c-1)。** `ViaCandidateA.plan` が元の図形だけの索引 (`Node` のみ) を作り、全入力 (AUTO・VIA、起動前検査で拒否した辺も含む) の始点と終点に既存の `EndpointValidator.validate` を適用する。解決できない辺は `Status.INVALID_ENDPOINT` (起動前) として元の位置に返し、その辺の仮想要素・区間は作らず送信しない。AUTO は現行ルーターと同じ `RouteResult.Failed (INVALID_ENDPOINT)`、VIA は起動前の `EdgeReport` (区間なし)。原因は `EndpointProblem` の 3 つ (`UNDEFINED` 未定義、`NOT_CONNECTABLE` 接続できない禁止領域、`OFF_EDGE` 本体の指定辺上にない) に分け、`Plan.endpointRejections()` に元の辺 ID・端点・理由 (既存の文言) を入力順で記録する。両端とも不正なら「始点 / 終点」を並べる。内部で生成した端点 (仮想要素のポート) の検査は展開後の図形で現行ルーターが行う (従来どおり)。端点が解決しないことは必須点や仮想要素の不成立より基本的なので、起動前検査 (`INPUT_CONTRADICTION`・`UNSUPPORTED_DUMMY`) より優先する (現行ルーターも端点を先に検査する。上書きは `notes` に残す)。
- **予約の防御。** 全入力の端点参照 ID (拒否した辺の未定義参照、別名候補 `~1` と同じ文字列を含む) を `IdIssuer` の予約集合に加えた。仮想ノードの内部 ID がどの端点参照とも一致しない (例: `__via__V2#0` → `__via__V2#0~1`)。予約は衝突の回避だけで参照先の実在は認めない (実在は上の端点検査だけで決める。実在する同名の通常ノードへの参照は有効)。予約は戻り値を見ないので、同じノードを複数の辺が参照しても拒否にならない。元の入力は書き換えない。
- **グラフ全体の失敗。** 09b-3 の規則のまま。端点の拒否と併発しても `results` は空で分類を保ち、調査用の `viaEdges`・`autoResults`・`notes` に拒否が残る。すべて端点の拒否なら起動 0 回で各失敗を入力順で返す。
- **ID の契約差 (09c-2)。** 現行 `RoutingRequest` は図形 ID と辺 ID を別々の集合で検査し Node `A` と Edge `A` を受理する。試作 `plan` は `IdIssuer` の一つの集合で予約するため拒否する (`duplicate edge id in inputs: A`)。同種の重複は両方とも拒否する。09b の「`RoutingRequest` と同じ規則」は訂正した (上記「生成 ID (09b-4)」)。試作固有の拒否は期待値として固定せず、11 条件の表を結果書 §2.1 に残した。方針は `docs/adr/0011-id-policy.md` で決め、試作の予約を契約に合わせる変更は 12 で行う (下記「ID の採番・名前空間・互換性 (10)」)。
- **混在順序 (C09)。** V12x (10×10・119 辺) の 8 条件を、元の `grid.edges` の順に AUTO と VIA を混在させた入力列で `runOrdered` に渡して再実行した (旧ラッパー `run` は使わない)。各回で 119 辺 (VIA 8、AUTO 111) の ID・順序・VIA の位置が元のグリッドと一致し、8 条件とも 8/8 成功、10 回で 1 種類、対照からの変化 0/111 と 9/111 (09a・09b と同じ)。水平だけのセットは VIA が先頭 8 本に固まるため、AUTO を挟む混在の検証は縦横混在のセットで行った。

**試験コマンド。** `mvn -f engine/pom.xml test -Dtest=ViaMixedSpikeTest,ViaFeasibilitySpikeTest,ViaVerificationSpikeTest` は 42 件、失敗 0。`mvn -f engine/pom.xml clean verify` は 379 件、失敗 0、スキップ 0。`git diff --check` は指摘なし。

### ID の採番・名前空間・互換性 (10、2026-12-30)

09c の C08 が残した契約差 (図形と辺が同名の場合に現行 `RoutingRequest` は受理し、試作 `plan` は拒否する) を解消する契約を `docs/adr/0011-id-policy.md` (ADR-0011) に決めた。計画は `docs/plans/10-id-policy.md`、調査・実測・移行表・12 の受入試験表は `docs/plans/10-id-policy-review.md`。**本番コード・依存・入力データは変わっていない。** 試作 `ViaCandidateA` の予約を契約に合わせる変更と受入試験 (I01〜I06) は 12 で行う。

**現行の動作 (変更なし)。** 図形と辺の ID の一意性、別々の名前空間、予約語なし、`String.equals` による比較、ELK が `identifier` を送らないことは設計書 [配線の入出力と公開契約](../docs/design/engine/routing/contract.md) の「要求」、[配線 (routing) の概要](../docs/design/engine/routing/overview.md) の「3.3 ID のルール」、[ELK Libavoid との接続](../docs/design/engine/routing/libavoid.md) の「ELK のグラフへの変換」にもある (NBSP・ZWSP と前後の空白を含む ID の扱いは契約書の「接続点」)。以下は確認に使った一時試験 (P1・P2・P6。出力を記録して削除した) の記録である。

- 図形の ID (`Node` と `Obstacle` の `diagnosticId()`) は図形どうしで一意、辺の ID (AUTO・FIXED の `EdgeId`) は辺どうしで一意。図形と辺は別々の名前空間で、Node `A` と Edge `A` は共存する。`LibavoidEdgeRouter` は Node `A` + AUTO 辺 `A` を `Completed [A=Routed]` で返す (10 の P1)。
- 文字列の比較は `String.equals`。大文字小文字を区別し、正規化・trimming をしない。null は `NullPointerException`、空・空白のみ (`String.isBlank()`) は `IllegalArgumentException`。NBSP (U+00A0) のみ・ZWSP (U+200B) のみ・前後に空白を含む ID は受理される。
- 予約語はない。`__pdk_`、`__via__`、`#`、`~` を含む ID、日本語、空白込みの ID を宣言も参照もできる。実プロセスで 9 図形 8 辺がすべて配線された (10 の P2・P6)。
- ELK 0.12.2 の `LibavoidServerCommunicator` は `identifier` を server に送らず、ノード・ポート・エッジに整数の連番を振って `BiMap` で対応付ける (`javap` で確認)。ID 文字列の制約は PDK 自身の検査だけに由来する。

**契約 (12 で実装)。**

- 内部 ID (VIA の区間 `{辺}#{k}`、仮想要素 `__via__{辺}#{i}`) は、宣言された ID と全入力の端点参照 ID (拒否する辺も含む) を予約してから発行し、利用者の ID と衝突する生成物だけを `~1`、`~2`… の別名にする (番号は希望名に付けて未予約の最小の正整数)。予約は図形用と辺用の 2 つの集合 (試作は 1 つ。これが異種同名を誤って拒否る原因)。予約は冪等で、同じノードを複数の辺が参照するのは正常。復元は `SegmentKey` / `DummyKey` の対応表だけで行い、文字列の分解で生成物を判定しない。
- 生成物同士は同じ名前空間で希望名が一致しない (希望名は「元の辺 ID + `#` + `#` を含まない番号」で、最後の `#` が区切り)。区間と仮想要素が同じ文字列になる組 (辺 `__via__F` の区間 0 と辺 `F` の仮想要素 0 はどちらも `__via__F#0`) は辺と図形の別々の名前空間なので衝突しない。したがって内部 ID の割り当ては入力順に依存せず、並べ替えは不要。試作では 1 つの集合で予約するため取り合いが起きた (10 の P3。証跡)。
- 内部 ID を `RouteResult`・`RoutingResult.Failed.reason`・診断に出さない。失敗の対象は型付きの `EdgeId` / `NodeId` で持ち、VIA 層が対応表で `(元の辺 ID, 区間番号 / 必須点番号)` に戻してから、1 箇所で文字列化する (例「応答に辺「V2」の区間 1 の経路がない」)。理由文字列からの復元 (部分一致の置換、`#` での分割、プレフィックス判定) はしない。現行の試作は別名の区間の応答欠落で「応答にエッジ V2#1~1 の経路がない」を返す (10 の P5)。12 でルーターの失敗を構造化する。
- 旧入力の移行は不要 (破壊的変更なし、利用者 ID の改名なし、互換期間なし)。C08 の期待値は「差 6 条件」から「差 0」に変わる。B11〜B14、C01〜C07 はそのまま。

**試験コマンド。** `mvn -f engine/pom.xml clean verify` は 379 件、失敗 0、スキップ 0 (09c と同じ)。調査に使った一時試験 (P1・P2・P3・P5・P6、5 件) は出力を記録して削除した。`git diff --check` は指摘なし。

### VIA の設計 (11、2026-12-30)

VIA (必須通過点) の正式仕様と配線方式を `docs/adr/0012-via-routing.md` (ADR-0012) に決めた (同日のレビューで改訂。再探索の対象分類、座標の根拠、候補の逐次生成などを訂正)。コミット後の第 3 回レビューでは決定7・10・13 の一部を `docs/adr/0013-via-routing.md` (ADR-0013。差分のみ) で改訂した (カーソルの契約と前進、区間の局所検査の違反の分類、退行の定義、最良試行の診断)。計画は `docs/plans/11-via-design.md`、API 例・判断表・12 の試験表 (P01〜P11) への期待値・調査の記録・レビューへの対応は `docs/plans/11-via-design-review.md`。ADR-0002 決定2 (VIA は保留) と決定10 (VIA 未対応は application が判定) を改訂する。**本番コード・依存・入力データは変わっていない。** 実装は 12。

**公開契約 (12 で実装)。** `RouteRequest` の `viaPoints` (空なら AUTO。3 引数のコンストラクターは残る)、VIA の意味 (指定した点を指定順に必ず通り、その間を自動配線する。必須点の削除・並べ替え・座標の丸め・補正、失敗時の AUTO への切替をしない)、失敗の 3 分類 (入力不変条件は例外、辺単位は `INVALID_ENDPOINT` / `UNSATISFIABLE_CONSTRAINT` / `UNSUPPORTED_CONSTRAINT`、グラフ全体は既存の 5 種で個別結果を返さない)、成功時の警告 `RouteResult.Routed(edgeId, route, List<RouteWarning> warnings)` は ADR-0012 決定1〜3・14 の本体と、設計書 [必須通過点 (VIA) の配線](../docs/design/engine/routing/via.md) (11 時点では [配線 (routing) 開発者向け](../docs/design/engine/routing/developer-guide.md) の「VIA の設計 (実装時)」にあった要約。12 で独立させた)(決定番号つきの要約)、[配線 (routing) の概要](../docs/design/engine/routing/overview.md) の「3.1 配線方式の扱い」に書いた。警告を validation と Scene へ渡す処理は両層が未実装で、`DiagnosticCode` との対応はそのときに決める。FIXED の検査は変えない。

**起動前検査 (仮想ノードを加える前に、元の図形だけ)。** 1 辺 1 理由、順序は 端点 (`INVALID_ENDPOINT`) → 必須点の入力不成立 → 座標の表現可能性 → 方式未対応ピン。拒否した辺の仮想要素・区間は作らず送らない。全辺が拒否なら起動 0 回。必須点の位置ごとの可否 (前の点と同じ地点、終点と同じ地点・始点・終点を途中で通る点、非連続の再訪、第三者の図形の内部、禁止領域の境界上、接続元・接続先の本体の内部、余白の帯の中) の表は ADR-0012 決定4・5 の本体にある (設計書の VIA の章は順序だけを載せる)。実測で確かめたこと: 終点と同じ地点や始点・終点を途中で通る点は位置によらず拒否する (主軸規則の向きでは再検証違反になり、他の向きでは端点を通るループになる。一時試験 Q9)。接続元・接続先のノードの本体の内部の点は、試作では探索後に `[A]` として現れた (一時試験 Q6)。

**展開と方向。** 1 点に仮想要素 1 つ (A-line)、方向は主軸規則、n 点を n+1 区間に分け AUTO と同じグラフで候補 1 回につき 1 起動、内部 ID は ADR-0011 決定6・7。規則は ADR-0012 決定6〜8 と設計書 [必須通過点 (VIA) の配線](../docs/design/engine/routing/via.md) (11 時点では [配線 (routing) 開発者向け](../docs/design/engine/routing/developer-guide.md) の「VIA の設計 (実装時)」にあった要約。12 で独立させた)の展開・方向・送信の行に書いた。

**復元と再検査。** 区間番号順に連結して接合を確認し、区間の局所検査と結合後検査に分ける。応答の欠落・重複・非有限・非直交はグラフ全体の `PROTOCOL_ERROR`、長さ 0 のみ・両端不一致は辺単位の `UNSATISFIABLE_CONSTRAINT` (ADR-0013 決定2。現行 `LibavoidEdgeRouter` の AUTO 辺と同じ分類)。区間単位では禁止領域・出口規則・接続方向を見ない (V07)。規則は ADR-0012 決定9・10、ADR-0013 決定2 と同設計書の復元・再検査の行に書いた。

**座標。** 必須点の X・Y が「+1000 の平行移動後に有効 6 桁 (半分は偶数へ) で戻るか」(ずれ ≤ 1e-6) を起動前に判定し、戻らなければ `UNSATISFIABLE_CONSTRAINT` (理由に読み取り後の値とずれ)。例 `60.125 → 1060.125 → 1060.12 → 60.11999999999989 (ずれ 0.005)`。保てる刻みは原座標 −900 〜 0 で 0.001、0 〜 9000 で 0.01 (0.125 は除く)、9000 〜 99000 で 0.1、99000 〜 999000 で 1 (99001 も 99003 も保たれる)、999000 以上は座標の絶対値が 10 倍になるごとに 10 倍 (999000 〜 9999000 で 10。例: 999001 は 999000 に戻る)。ADR-0012 決定11 の「99000 以上は整数」は 999000 までで、それ以上の記載は設計書 [ELK Libavoid との接続](../docs/design/engine/routing/libavoid.md) の備考を参照。丸めは server の出力の 1 回だけである (ELK 0.12.2 は座標を `Double.toString` で書くことを `javap` で確認。入力の丸めはない)。仮想要素の半寸法 (±0.5) を経由するピンの座標も、机上の走査 12,578 点 (桁境界と中間値を含む) と実プロセス 30 点 (水平線・垂直線、99001 等のレビューの反例を含む) で 1 回の丸めの判定と一致した (改訂前の「0.5 は各帯の刻みの整数倍」という根拠は誤りで、撤回した)。判定は方向候補によらない。応答後の検査も残す。AUTO の端点は変えない (既存どおり探索後に不一致で失敗)。座標は丸めない。

**自己重複と再探索。** 規則 (正の長さの重複は再探索の対象で、解消しなければ辺単位の `UNSATISFIABLE_CONSTRAINT`。点接触・自己交差・非連続の再訪は警告。retryTargets / protectedEdges / excludedEdges の 3 分類、退行の定義、カーソルの前進、起動数の上限 16、時間による打ち切りをしないこと、最良試行の公開と辺ごとの診断) は ADR-0012 決定12・13、ADR-0013 決定1・3・4 と設計書 [必須通過点 (VIA) の配線](../docs/design/engine/routing/via.md) (11 時点では [配線 (routing) 開発者向け](../docs/design/engine/routing/developer-guide.md) の「VIA の設計 (実装時)」にあった要約。12 で独立させた)の自己重複・再探索の行と用語の表に書いた。所要時間の目安は実測 (1 辺 7〜12ms、119 辺 23〜55ms/回) の 16 倍で、理論上の上限は約 168 秒 (各起動が期限ぎりまで応答する場合)。実測 (今回の一時試験): 09a で自己重複の出た 3 入力と非連続の再訪は代替 2〜3 (3〜4 起動目) で解消、2 辺の同時失敗は 4 起動で解消、自己重複・出口規則違反・成功の混在も 4 起動で採用できた (対象外の失敗辺は採用を妨げない)。退行・候補なし・上限到達、VIA の保護辺の自己重複による退行 (R3)、再探索対象が別の理由で失敗する場合 (R1)、辺ごとの試行回数 (R2) は脚本化した追跡で確認した (実プロセスでは未再現)。

**試験コマンド。** `mvn -f engine/pom.xml clean verify` は 379 件、失敗 0、スキップ 0 (10 と同じ)。調査に使った一時試験 (Q1・Q4〜Q6 の 4 件、改訂で Q7〜Q9 の 3 件) は出力を記録して削除した。`git diff --check` は指摘なし。第 3 回の改訂 (`f2d6b1b`) でも 379 件、失敗 0、エラー 0、スキップ 0 (コードは変わっていない)。脚本化した追跡 (S1〜S6 の再実行、R1〜R5) は結果書 §5.4・§8 (プロセスなし)。

### VIA の実装 (12、2026-12-31)

計画 `docs/plans/12-via-implementation.md` に従い、ADR-0011 (ID)、ADR-0012・0013 (VIA) を本番コードに反映した。結果書 (受入試験 P01〜P11 と ADR 決定・試験名の対応、実測、設計書の期待値との差) は `docs/plans/12-via-review.md`。設計書は [必須通過点 (VIA) の配線](../docs/design/engine/routing/via.md)。試作 (`ViaCandidateA`、`ViaEdge`、`ViaFeasibilitySpikeTest`、`ViaVerificationSpikeTest`、`ViaMixedSpikeTest`) は `src/test` に残し、`ViaOrderChecker` と `SelfOverlapAnalyzer` だけ本番に移した (`ViaCandidateA` は移した本体を参照する)。

**公開契約の変更。** `RouteRequest` の第 4 成分 `List<Point> viaPoints` (3 引数のコンストラクターは残す。空なら AUTO)、`RouteResult.Routed` の第 3 成分 `List<RouteWarning> warnings` (2 引数は残す)、`RouteWarning(EdgeId, RouteWarningKind, reason)` と `RouteWarningKind { POINT_CONTACT, SELF_CROSSING, REVISIT }` を新設。`RoutingRequest`、`RoutingResult`、`RouteFailureKind`、`EdgeRouter.route` の署名は変わらない。利用コードはないので移行は不要。AUTO 単独の要求の結果は変わらない (P10)。

**最小の呼び出し例。** A [0, 80, 100, 60] の EAST (100, 110) から B [400, 80, 100, 60] の WEST (400, 110) へ、外部ラベル「公開可否判断」(本体 [190, 94, 120, 32]、余白 4) を避けて必須点 (150, 60)、(350, 60) を通る。

```java
RouteRequest v3 = new RouteRequest(new EdgeId("V3"), aEast, bWest, List.of(new Point(150, 60), new Point(350, 60)));
RouteRequest f1 = new RouteRequest(new EdgeId("F1"), aEast, bWest);            // AUTO (3 引数 = viaPoints 空)

RoutingRequest request = new RoutingRequest(List.of(nodeA, nodeB, label), List.of(v3, f1), List.of());
RoutingResult result;
try (LibavoidEdgeRouter router = new LibavoidEdgeRouter()) {
    result = router.route(request);
}
switch (result) {
    case RoutingResult.Completed completed -> {
        for (RouteResult r : completed.results()) {                         // 入力順: V3, F1
            switch (r) {
                case RouteResult.Routed routed -> {
                    routed.route();      // V3 = (100,110) (125,110) (125,60) (150,60) (350,60) (375,60) (375,110) (400,110)。必須点は頂点
                    routed.warnings();   // 点接触・自己交差・再訪。V3 と F1 は空
                }
                case RouteResult.Failed failed -> failed.kind(); failed.reason();
            }
        }
    }
    case RoutingResult.Failed failed -> failed.kind();                      // グラフ全体の失敗。個別結果はない
}
```

**結果の形 (成功・個別失敗・警告・全体失敗)。** 同じ図形で V3 のほかに V2 (必須点 (250, 60)) と V5 (必須点 (250, 110)。ラベルの本体内部) を渡すとする。

| 状態 | `RoutingResult` | 辺ごとの結果 |
|---|---|---|
| すべて成功 | `Completed([V2=Routed, V3=Routed])` | `Routed.route` は必須点を頂点として保持し、`warnings` は空 |
| 警告つきの成功 | `Completed([V2=Routed(…, warnings=[SELF_CROSSING …])])` | 点接触・自己交差・非連続の再訪。`kind` で分岐する。成功を妨げない |
| 1 辺だけ失敗 (起動前) | `Completed([V5=Failed(UNSATISFIABLE_CONSTRAINT, "必須点 0 Point[x=250.0, y=110.0] が図形 GTW-001002.label の禁止領域 Rect[x=186.0, y=90.0, width=128.0, height=40.0] の内部にある"), …])` | プロセスを起動しない辺は `Failed` として元の位置に返る。他の辺は続行する。全辺が拒否なら起動 0 回 |
| 1 辺だけ失敗 (配線後) | `Completed([… Failed(UNSATISFIABLE_CONSTRAINT, "経路が障害物の内部を通る: [A]") …])` | 連結後の再検証違反、必須点を通れない、正の長さの自己重複が 16 起動の再探索で解消しない (「経路が自己重複する: 逆走 (区間 0 と区間 1、…) / 対向ポートの代替候補を 3 回試したが採用に至らなかった (候補なし) / 試行 3 でこの辺は clean だったが採用できなかった (保護辺の退行)」) |
| 接続点が不正 (AUTO も VIA も) | `Completed([… Failed(INVALID_ENDPOINT, "接続元: ノード Z が接続可能な図形にない") …])` | 必須点の不成立より先に返す |
| グラフ全体の失敗 | `Failed(kind, reason)` 1 件 | 実行ファイルの欠落、起動失敗、期限切れ、異常終了、`PROTOCOL_ERROR` (応答の欠落・重複、非有限、非直交、ノードの移動)。初回も再探索中も同じ。起動前拒否も公開結果には現れない |

**ID の移行例 (ADR-0011)。** 破壊的変更はないので利用者の入力を改名する必要はない。図形と辺が同名 (Node `A` と AUTO 辺 `A`、Node `A` と VIA 辺 `A`) は受理される。予約語はなく、`__pdk_`、`__via__`、`#`、`~` を含む ID を宣言も参照もできる。内部 ID (VIA の区間 `{辺}#{k}`、仮想要素 `__via__{辺}#{i}`) が利用者の ID や未定義参照と衝突するときは生成物の側が `~1`、`~2`… に別名になり、別名は結果にも理由にも出ない。例: VIA `V2` と AUTO `V2#1` がある入力で区間 1 の応答が欠落すると、理由は `応答に辺「V2」の区間 1 の経路がない` (別名 `V2#1~1` は出ない)。利用者の辺 `V2#1~1` が欠落した場合は `応答に辺「V2#1~1」の経路がない`。文言からどちらかを推測する必要はない (対応表で引いてから文字列化するため)。対応表は入力順を変えても同じで、反復 10 回・64 並列で 1 種類 (`ViaPlanTest`、`LibavoidEdgeRouterViaTest`)。

**座標・探索の制限。**

- 必須点の座標は「+1000 平行移動後に有効 6 桁 (半分は偶数へ) で戻るか」(ずれ ≤ 1e-6) を起動前に判定し、戻らなければその辺だけを `UNSATISFIABLE_CONSTRAINT` で拒否する。丸めはしない。保てる刻みは原座標 −900 〜 0 で 0.001、0 〜 9000 で 0.01 (0.125 のような 3 桁は除く)、9000 〜 99000 で 0.1、99000 〜 999000 で 1、999000 以上は 10 刻みでさらに 10 倍ずつ粗くなる。例: 60.125 → 1060.125 → `1060.12` → 60.11999999999989 (ずれ 0.005)。AUTO の端点は変えない (従来どおり探索後に端点不一致で失敗)。
- 再探索は初回に正の長さの自己重複の出た VIA 辺だけを対象にし、試行の前に方向候補を 1 つずつ進め、起動数 16 (初回を含む) で打ち切る。時間による打ち切りはなく、結果は起動数だけで決まる。各起動にプロセス期限 (既定 10 秒) が適用され、理論上の上限は約 168 秒。実測では 1 辺 7〜12ms/回、119 辺で VIA 混在 25〜55ms/回 (下記「P11 の実測」)。clean な入力は起動 1 回。
- 必須点そのものの 90 度の折れは表現できない (折れは点の外 0.5px の先)。必須点がポートと同じ X/Y にないとき、仮想要素のバッファ (0.5) の外周を回る 0.5px 単位の折れが出ることがある (09a の手動方向の M02 で (220,170)→(220,170.5) の 0.5px 区間を観測。主軸規則の候補 0 では M02・M03 には出なかった)。見た目は未確認。
- 仮想要素は他の AUTO 辺の経路を変え得る (P11 で縦横混在のセットは 111 辺中 9 辺)。変わった経路も制約は満たす。

**application への接続点。** application は未実装 (diagram、layout も未実装)。実装時には diagram の RoutingSpec から `viaPoints` (図全体の座標系、layout が接続点を確定したあと) を作り、AUTO と同じ `edges` に渡し、`Routed.warnings()` を validation (`Diagnostic` WARNING) と Scene (デバッグ表示) へ渡す。`DiagnosticCode` のコード名と表示形式はそのときに決める。VIA を一律に `UNSUPPORTED_CONSTRAINT` とする処理はコードに存在しなかった (本ガイドの表だけ) ので、コードの変更はない。

**レビュー修正 (12a、2026-12-31)。** 12 のレビューが見つけた 3 点を直した (計画 `docs/plans/12a-via-review-fixes.md`、結果書 `docs/plans/12a-via-review.md`)。(R1) 試行 1 で自己重複以外の理由で失敗した辺 (再探索の対象外) が後続の試行で自己重複を出すと `Routed` として公開されていた。採用・最良のどちらの試行でも、正の長さの自己重複を含む成功はすべて `Failed(UNSATISFIABLE_CONSTRAINT)` に変え、対象外の辺には所見だけを付ける (再探索の回数・不採用の理由は付けない)。(R2) 警告と失敗理由の必須点番号を表示文字列の照合で決めていたため、同一座標の必須点 (非連続の再訪) を区別できず、符号付きゼロの必須点を取り逃がしていた。所見に位置の座標と頂点の添字を持たせ、区間の開始位置 (`partOffsets[k+1]` = 必須点 k) から特定する。再訪は「(初回は必須点 0、再訪は必須点 2)」のように初回と再訪を別々に示し、点接触・交差・折り返しも必須点の頂点にあれば「必須点 k」を添える。警告種別・検出条件・成否は変わらない。(R4) 復元が区間ごとに主軸規則の候補を計算し直していたため、再探索で主軸と違う候補を送った試行では分割辺の両端のピンの辺が送信内容と一致しなかった (局所検査は座標だけを見るので結果には現れなかった)。グラフが送った分割辺を内部 ID で引ける表を持ち、復元はそれを使う。

**試験コマンド。** `mvn -f engine/pom.xml clean verify` は 502 件、失敗 0、エラー 0、スキップ 0 (着手前 379 から +123。単体 316 → 426、結合 63 → 76。12a で +13)。`git diff --check` は指摘なし。単体と結合の内訳、P01〜P11 との対応、環境は結果書 `docs/plans/12-via-review.md`、12a の追加試験と修正前後の記録は `docs/plans/12a-via-review.md`。

**P11 の実測 (V12x。10×10・119 辺、VIA 8 ・AUTO 111)。** 余白 0・4 × 経路上・経路外 × 水平だけのセット・縦横複数点のセットの 8 条件を各 10 回 (要求ごとに新規プロセス)。すべての条件で全辺 `Routed`、119 辺の ID・順序が毎回元のグリッドと一致、1 回 1 起動 (初回で全 VIA が clean)、10 回で結果 1 種類、警告 0。対照 (すべて AUTO) から変わった他辺は水平だけのセットで 0/111、縦横混在で 9/111 (09a〜09c と同じ 9 辺)。所要時間は中央値 25〜36ms、最大 29〜53ms (09b の 23〜37ms・25〜55ms と同程度。閾値にはしない)。

### Layout の設計と実装 (13、13e、2026-12-31)

配置を原本に記録し固定20単位のグリッドで位置を再現する方針を `docs/adr/0015-layout-policy.md` (ADR-0015) に、process の廃止と原本の階層、描画順と障害物の選別を z で決める改訂を `docs/adr/0016-java-diagram-engine.md` (ADR-0016) に記録した。設計書は `docs/plans/13-layout-design.md`、レビュー結果と合意内容は `docs/plans/13-layout-design-review.md`。本ガイドの §2 のパッケージの責務、§3 の処理順と依存方向に反映した (13d)。

原本は registry が管理する図形・辺の型と具象要素と、図ごとの `diagram.yaml`。diagram が参照を解決し、layout は解決済みの入力から絶対矩形、接続点と向き、指定点列の絶対座標を求める。業務上の意味検査は実装しない。描画順は z の昇順、同値なら ID 順で、図形の `z >= 0` を障害物の選別条件とする。配線API (`RoutingResult route(RoutingRequest)` と図全体で共有する `shapes`) は変えない。

**実装 (13e-1、13e-3)。** `layout` パッケージを新設した (本番コード 19 ファイル、うち公開 17)。計画、実装前に決めた点、試験の一覧は `docs/plans/13e-layout-implementation.md`、現行の契約は設計書 [配置 (layout) の概要](../docs/design/engine/layout/overview.md)。diagram・registry は未着手のため、layout は YAML や台帳の参照規則を知らない固有の入力型 (`LayoutInput`) で実装し、diagram が後からこの型へ変換する。geometry・routing・validation は変えていない。

- 配置指定の解決 (13e-1)。グリッド間隔は `LayoutEngine.GRID` = 20。親のない要素は原点 (0, 0) 基準。親のある要素の絶対位置、0 以下の寸法、有限でない座標は不成立にし、`LayoutDiagnostic` で返す。重複した ID の要素は先勝ちにせずすべて不成立にする (入力の順序に依存しない)。出力と診断は ID 順。
- 接続点と外向きの確定 (13e-3)。明示された辺を最優先にし、未指定は候補ごとに「その接続点から参照点への線分」を見て「辺の外向き ・ (参照点 − 接続点)」が最大の候補を選ぶ。同点は東、西、南、北の順 (横方向を優先)。参照点が図形の外にあれば、選んだ辺から参照点への線分は外向き成分を持つ。FIXED の向きは同じ評価で候補ごとの接続点から折れ点への線分で決め、ADR-0002 決定9 の「最初と最後の線分から向きを決める」をそのまま適用する。自己ループでは先に決めた端の辺を他方の候補から除く。
- 実装前に決めた点のうち設計書になかったもの (方向候補の優先順、自己ループ、折れ点のない FIXED、失敗時の部分結果、診断型の配置、座標の数値型と負数) は `docs/plans/13e-layout-implementation.md` §2 に根拠とともに記録した。

**試験。** `mvn -f engine/pom.xml clean verify` は 560 件、失敗 0、エラー 0、スキップ 0 (着手前 502 から +58)。追加した 5 クラス (`LayoutEngineTest` 13 件、`LayoutConnectionTest` 16 件、`ConnectionResolverTest` 6 件、`LayoutDiagnosticsTest` 14 件、`LayoutInputTest` 9 件) はプロセスを起動しない。`javadoc -Xdoclint:all` で layout パッケージに警告なし。

**実装 (13e-2、図形ラベル)。** `ShapeSpec` に解決済みのラベル `LabelSpec` (文字列、フォントサイズ、行高倍率、折り返しの真偽、相対矩形 `Rect`、`HorizontalAlignment` と `VerticalAlignment`) を任意で渡し、`PlacedShape.label` に `PlacedLabel` (配置領域、`List<LabelLine>`、実描画領域) を返す。ラベルなければ null、全行にインクがなければ `ink` が null (原点に架空の矩形を作らない)。5 引数の `ShapeSpec` と 4 引数の `PlacedShape` はラベルなしとして残し、既存のラベルなし入力の結果は変わらない。型と具象要素の検索、上書きの統合は行わず、diagram なしで試験用の解決済み入力だけで完結する。処理は 明示改行 → 幅による分割 → 整列 → 実描画領域の集約 (設計書 [図形ラベルの計測と配置](../docs/design/engine/layout/labels.md))。計画と結果は `docs/plans/13e-2-label-layout.md`。本番コードの変更は `layout` パッケージだけ (公開型 5 追加、私有 4 追加、`ShapeSpec`・`PlacedShape`・`LayoutEngine`・`LayoutDiagnosticCode` を変更) と `pom.xml` の resources。

- **IPAゴシックの同梱 (ADR-0017 決定4)。** `pom.xml` の resources で、リポジトリの原本 `fonts/opentype/ipafont-gothic/ipag.ttf` とリポジトリ直下の `LICENSE.ipafont` だけを JAR の `fonts/ipag.ttf` (6,235,344 バイト) と `fonts/LICENSE.ipafont` に置く (`filtering` は false。既定の `src/main/resources` も明示して残す)。`BundledFont` が `/fonts/ipag.ttf` をクラスパスのストリームから `Font.createFont` で読む。OS のフォント、画面の DPI、作業ディレクトリには依存しない (`java.awt.headless=true` で動作)。読み込みはラベルを持つ図形を最初に配置するときに 1 回だけで、成否は JVM 内で使い回す。欠落 (「見つからない」)、破損 (`FontFormatException`。「TrueType フォントとして読み込めない」)、読み取り失敗 (`IOException`。「読み取れない」) を文言で区別し、`FONT_UNAVAILABLE` として返す。別のフォントで代替しない。
- **配布条件の確認 (IPAフォントライセンスv1.0、`LICENSE.ipafont`)。** 再配布の条件 (第3条2項) は (1) 名称を変えない、(2) 改変しない、(3) 契約の写しを添付する。ファイル名 `ipag.ttf` とフォント内部名 (IPAGothic) はそのまま、JAR 内のエントリは原本と sha256 が一致 (`503af4a8…a55e`。`BundledFontTest` の「取り込んだフォントはリポジトリの原本と同じバイト列である」と `unzip -l` で確認)、`LICENSE.ipafont` (sha256 `cd5670cc…fe65`) を同じ `fonts/` に添付。リポジトリ README の「無改変の再配布を許可」と整合する。JAR は 4,520,869 バイト (166 エントリ)。
- **JAR での確認。** 作業ディレクトリを `/tmp` に変え、クラスパスを JAR と資源を持たない探針ディレクトリだけにした別 JVM (`java -Djava.awt.headless=true -cp pdk-engine-0.1.0-SNAPSHOT.jar:probe`) で `getResource("fonts/ipag.ttf")` が `jar:file:…pdk-engine-0.1.0-SNAPSHOT.jar!/fonts/ipag.ttf` を返し、ラベルを計測できた。2 回の実行は同一の出力。試験用の資源ディレクトリ (`src/test/resources`) は存在しない。
- **計測値の由来 (OpenJDK 21.0.2 GraalVM CE、原本の ipag.ttf)。** 上昇量 0.8798828125em、下降量 0.1201171875em (和は 1em)。送り幅は全角 1em、半角 (英数字、空白) 0.5em。'あ' のインクは 12px でベースライン始点から (1.25, −9.46875, 9.4375, 9.875)。アンチエイリアスの指定は計測値を変えない。小数の送り幅 (`usesFractionalMetrics` = true) を使い、輪郭の座標は 1/64 px 単位で量子化される。12,000 回の `createGlyphVector` で約 15 ms (1 回約 1.5 µs)。
- **試験。** `mvn -f engine/pom.xml clean verify` は 592 件、失敗 0、エラー 0、スキップ 0 (13e-1・13e-3 の 560 から +32)。追加した 4 クラス (`LabelLayoutTest` 18 件、`LabelSpecTest` 6 件、`BundledFontTest` 7 件、`LabelReproducibilityTest` 1 件) はネイティブプロセスを起動しない。`LabelReproducibilityTest` は別 JVM を 2 回起動 (`LabelReproducibilityProbe`、作業ディレクトリは一時ディレクトリ、`-Djava.awt.headless=true`) し、行分割・ベースライン・実描画領域をこの JVM 内の結果と含めて全出現で比較する。`javadoc -Xdoclint:all` で layout パッケージに警告なし。

**実装 (13f、実装レビュー `docs/plans/13f-layout-implementation-review.md` への対応、2026-12-31)。** 本番コードは `layout` パッケージの `LayoutEngine`、`ConnectionResolver`、`LayoutDiagnostic` と、`LayoutDiagnosticCode` の Javadoc だけ。geometry・routing・validation は変えていない。レビューが修正対象外とした R4 (極端な座標での距離計算のオーバーフロー) は手をつけていない。

- R1 折れ点のない FIXED の自己ループで両端に同じ辺を明示すると、`ConnectionResolver.nearest` が唯一の候補の組を除いて `IllegalStateException` になり、呼び出し側は独立した図形も受け取れなかった。両端とも明示されている場合は候補を評価せずその組を返し、同じ辺になる組を除くのは少なくとも一端を自動決定するときだけにした。設計書 3.3 の「両端に同じ辺を明示した場合はそのまま返し、修正しない」に実装を揃えたもので、契約の変更ではない (ADR は不要と判断)。
- R2 緩和が止まった後に残ったコンテナを一律に `PARENT_CYCLE` にしていたため、循環の外側の子孫 (a ⇄ b を親に持つ c と、その子 d) まで当事者として報告されていた。残った要素の親は必ず残った要素の中にいることを使い、出発点から親参照をたどって出発点自身が再登場する要素だけを `PARENT_CYCLE` にし、別の ID が再登場する要素は `UNKNOWN_PARENT` (直接の親が配置できなかった) にした。自己参照は `PARENT_CYCLE` のまま。
- R3 `LayoutDiagnostic.display()` がコードと文言だけをつないでいたため、同じ親を参照する 2 つの図形の診断が同じ文字列になっていた。`コード　[対象ID]　文言` の形式にし、文言は原因と関連する参照先 (親、接続元・接続先、点列の基準) を伝えるようにした。`DUPLICATE_ID` の文言から対象 ID を除き (表示と重複するため)、`PARENT_CYCLE` の文言に親の ID を加えた。診断コードと `subjectId` は変えていない。
- コード整理 `Placer.placeContainers` の未使用の `failed` (宣言、`add`、`placeContainer` の仮引数) を削除した。重複 ID の判定に使う `reported` は残している。

**試験。** `mvn -f engine/pom.xml clean verify` は 598 件、失敗 0、エラー 0、スキップ 0 (13e-2 の 592 から +6。`ConnectionResolverTest` 6 → 8、`LayoutConnectionTest` 16 → 18、`LayoutDiagnosticsTest` 14 → 16。`LayoutInputTest` は試験名と期待値を変えて件数は同じ)。着手前に同一コマンドで 592 件・失敗 0 を確認した。修正前に追加・変更した 7 件 (新規 4、書き換え 1、期待値を変えた既存 2) がレビューと同じ現象で失敗することを確認してから修正した。片端だけ明示した折れ点なしの FIXED 自己ループの 2 件 (新規) は修正前から通り、維持する挙動の回帰ガードにした。入力順を逆にしても診断の内容 (文言を含む) と順序が一致することを `LayoutDiagnosticsTest` で確認した。`mvn -f engine/pom.xml javadoc:javadoc` (doclint=all) は layout パッケージに警告なし (全体の 16 件はすべて validation の既存分)。

**未着手。** 辺ラベルの配置、配置領域の auto、複数ラベルは追加要件 (ADR-0017)。diagram が `LayoutInput` を作る処理 (ラベルの上書きの解決を含む)、application が `LayoutResult` から `RoutingRequest` を組み立てる処理 (`ConnectionPoint` の変換、図形の `z >= 0` による障害物の選別、`PlacedLabel.ink()` を障害物にするか) も未着手。→ `ConnectionPoint` の変換と障害物の選別、配線要求の組立は配線計画として実装した (下記「障害物判定と配線グループの組立 (15f)」。規則は ADR-0018・0020 の `shape.z > flow.z` で、ラベルは障害物にしない (ADR-0019 決定1))。辺ラベルの配置は配線後の独立した入口として実装した (下記「Layout の設計と実装 (13、13e)」の 15d、[辺ラベルの配置 (配線後)](../docs/design/engine/layout/edge-labels.md))。diagram が `LayoutInput` を作る処理は未着手。

**実装 (15a、コンテナの外周への接続、2026-12-31)。** 計画は `docs/plans/15a-container-endpoints.md`、結果は `docs/plans/15a-container-endpoints-result.md`。ADR-0020 決定1「すべての図形・コンテナに接続できる」のうち layout の責務 (辺の両端の参照解決) を実装した。本番コードは `layout` パッケージだけ (`LayoutEngine` のロジック、`EdgeSpec`・`PlacedEdge`・`LayoutResult`・`ContainerSpec`・`ConnectionPoint`・`LayoutDiagnosticCode`・`ConnectionResolver` は Javadoc のみ)。geometry・routing・validation は変えていない。

- `Placer.placeEdges` は両端の参照を `placedShapes` (図形だけ) から探し、コンテナを指定すると `UNKNOWN_SHAPE` にしていた。`Placer.connectableBounds` で配置済みのコンテナ (`PlacedContainer.bounds()`。親配置後の絶対矩形) と図形を合わせた「ID → 外接矩形」の写像を 1 つ作り、接続元・接続先とも ID の完全一致で引く。コンテナと図形は `indexShapes` で同じ ID 空間として数え、重複 ID はどちらにも配置されないため曖昧な参照はなく、「図形を先に探す」検索順は書いていない (写像の作成時に ID の衝突を検査する)。親 (`parentId`) と点列の基準 (`frameId`) は従来どおりコンテナだけ (`containerBounds`) から探す。
- 接続点と外向きは `ConnectionResolver` の規則 (明示方向最優先、方向未指定の評価、自己ループで他方の端と同じ辺を除く、折れ点なし FIXED の組合わせ評価) をそのまま使う。`resolveEnds` は両端の `Rect` だけを渡し、図形とコンテナで別の規則を作っていない。`ConnectionResolver` のロジックは変更していない。`PointSpec.frameId` の親相対点も実装済みの `containerBounds` を使うため、座標の二重加算はない (試験で確認)。
- 診断の優先順 (`DUPLICATE_ID` → `UNKNOWN_SHAPE` (接続元、次に接続先) → 点列) と「成功した要素を残す」契約は変わらない。`UNKNOWN_SHAPE` の文言 (「配置されていない」) とコード名は図形・コンテナのどちらにも成り立つため変えていない。`PlacedEdge.sourceId` / `targetId` の意味を「図形またはコンテナの出現ID。`LayoutResult.shapes` / `containers` のどちらかに現れる」と Javadoc に明記した。結果の `containers` と `shapes` の区別は維持し、辺はどちらに接続したかを型で示さない。
- z 判定 (`shape.z > flow.z`)、BPMN の接続制限、routing の起動 (通過可能な `Node` の ELK 変換) は対象外 (15b・15c・15f)。ADR は作成も編集もしていない (採択済みの決定1 の範囲内)。

**試験。** `mvn -f engine/pom.xml clean verify` は 611 件、失敗 0、エラー 0、スキップ 0 (着手前 598 から +13。`LayoutConnectionTest` 18 → 26、`LayoutDiagnosticsTest` 16 → 20、`LayoutEngineTest` 13 → 14)。既存の試験は削除・無効化していない。追加した 13 件のうち 11 件 (コンテナを両端にする辺) は修正前の `LayoutEngine` では失敗することを確認した。残る 2 件 (図形とコンテナの同名 ID で辺が `UNKNOWN_SHAPE`、親と点列の基準にはコンテナだけを指定できる) は修正前から通る挙動の回帰ガード。13f の回帰 (同方向 FIXED 自己ループ、循環診断、`display()` の形式) は既存の試験がそのまま成功する。`mvn -f engine/pom.xml javadoc:javadoc` (doclint=all) は layout パッケージに警告なし (全体の 16 件はすべて validation の既存分)。

**実装 (15d、配線後の辺ラベル配置 API、2026-12-31)。** 計画は `docs/plans/15d-edge-labels.md`、結果は `docs/plans/15d-edge-labels-result.md`。ADR-0019 決定2・3 と ADR-0022 決定3 のうち layout の責務 (図形配置と独立した、配線後の専用 API) を実装した。本番コードは `layout` パッケージだけ (公開型 7 を新設、`LabelPlacer` をリファクタリング、`LayoutChecks.requirePositive` を追加。`LayoutEngine`・`LayoutDiagnostic`・`LabelLine` は Javadoc のみ)。geometry・routing・validation は変えていない。現行の契約は設計書 [辺ラベルの配置 (配線後)](../docs/design/engine/layout/edge-labels.md)。

- **API の形。** `EdgeLabelPlacer.place(EdgeLabelSpec)` が 1 辺の `EdgeLabelResult(edgeId, label, warnings, failure)` を返す (`LayoutEngine.layout` とは独立した入口。状態を持たない)。`EdgeLabelSpec(edgeId, route, text, fontSize, lineHeight, wrapWidth, pattern)` は点列を不変コピーで持ち、null・空白の ID・2 点未満・0 以下のフォントサイズ等を構築時に拒否する。`PlacedEdgeLabel(segmentIndex, segment, area, lines, ink)` が選択した線分、ラベル全体の領域 (行ボックスの集合)、各行の `LabelLine`、実描画領域を持つ。警告は `EdgeLabelWarning(code, edgeId, message)` と `EdgeLabelWarningCode` (`EDGE_LABEL_DIAGONAL_SEGMENT`、`EDGE_LABEL_INSUFFICIENT_SPACE`、`EDGE_LABEL_NO_USABLE_SEGMENT`。すべて WARNING)。配置の不成立 (同梱フォントが読めない、座標を表せない) は既存の `LayoutDiagnostic` (`FONT_UNAVAILABLE`、`UNREPRESENTABLE_COORDINATE`) を `failure` に入れて返し、`LayoutDiagnostic` に severity は導入していない (不成立の意味は不変)。
- **配置パターン。** `EdgeLabelPattern(selection, horizontal, vertical, gap)` は record。選択 (`AUTO` / `FIRST` / `LAST`)、水平線分の上 / 下、垂直線分の右 / 左、間隔を一組にし、既定は `DEFAULT` (最長・上・右・4)。registry が型ごとに名前を付けて定義し、辺が名前を選ぶ枠組み (ADR-0017 決定1) に合わせ、layout は図形ラベルの `LabelSpec` と同様に解決済みの値を受け取る。列挙にはできない (パターンの集合がコードに固定され、型ごとの定義や間隔の値を持てない)。2〜3 値の列挙を中に置き、「水平に `RIGHT`」のような無効な組合せを型で排除した。
- **採用案 (ADR-0019 の未決定・検証事項。採択済みの ADR に規定がなく、[14a の結果書](../docs/plans/14a-contracts-result.md) §5.2 の推奨案で実装。未決)。** 折返し幅は明示されたときだけ (`wrapWidth` が null なら折り返さない) 使い、線分長からは決めない。斜線は主軸 (|dx| ≥ |dy| なら水平) で扱って警告し、パターンが `BELOW` / `LEFT` でも図上の下 / 左に置く (上下左右は図上の方向。「斜線では既定側に置く」案は、パターンを切り替えても斜線の下に置けなくなるため採らない)。長さ 0 の線分は候補から外し、候補がなければ警告で配置位置を返さない。線分両端の余白は置かず、不足は水平なら行の最大送り幅、垂直なら行ボックスの高さが線分長を超えることで判定する (超えても中央に置いて全文を返す)。水平・垂直・斜線の区別は座標の完全一致 (許容値なし)。
- **`LabelPlacer` のリファクタリング。** 計測 (`measure`: 明示改行、幅による分割、各行の送り幅とインク) と行の位置の組み立て (`position`: 開始Xと先頭行ボックスの上端からベースラインと実描画領域) を抽出し、`place` (図形ラベル) は整列だけ、`EdgeLabelPlacer` は線分の中央とパターンの辺で位置を決めて同じメソッドを呼ぶ。計算式と演算の順序は変えていない。図形ラベルの既存試験 (`LabelLayoutTest` 18、`LabelSpecTest` 6、`BundledFontTest` 7、`LabelReproducibilityTest` 1) は期待値を変えずに成功し、`EdgeLabelLayoutTest` の「行の位置と実描画領域は図形ラベルの計測と一致する」が同じ開始位置に置いた図形ラベルと辺ラベルの `lines` と `ink` の完全一致を確認する。
- **設計書。** [辺ラベルの配置 (配線後)](../docs/design/engine/layout/edge-labels.md) (新設。契約、配置の計算式、処理、守る条件、警告と文言、採用案の備考) と [配置 (layout) の入出力の型](../docs/design/engine/layout/types.md) (新設。概要の「2.3 入出力の型の関係」のクラス図 (約 190 行) を辺ラベルの型を加えて移し、対応関係の表を置いた。概要は 498 行 → 369 行、2.3 は要約を残す) を作り、[図形ラベルの計測と配置](../docs/design/engine/layout/labels.md)、[配置 (layout) 開発者向け](../docs/design/engine/layout/developer-guide.md)、[配置 (layout) の概要](../docs/design/engine/layout/overview.md) (1.1、1.2 の図、1.3、1.4、2.1 の例、2.2 の索引、3.5、3.6 の辺ラベル、4.2、5.3、6.2、6.3、7)、索引、横断の概要、[application の概要](../docs/design/engine/application/overview.md) の 2.2・2.3 を更新した。

**試験。** `mvn -f engine/pom.xml clean verify` は 635 件、失敗 0、エラー 0、スキップ 0 (着手前 611 から +24。`EdgeLabelLayoutTest` 17、`EdgeLabelSpecTest` 7。どちらもプロセスを起動しない)。既存の試験は削除・無効化していない。`mvn -f engine/pom.xml javadoc:javadoc` (doclint=all) は layout パッケージに警告なし (全体の 16 件はすべて validation の既存分)。期待値の手計算 (12px、行高倍率 1、全角 12、間隔 4) は次のとおり。ADR-0019 決定2 の例 (0,0) → (100,0) → (200,0) → (200,150) で `AUTO` は第 3 線分 (150) の右、開始X 200 + 4 = 204、行ボックス (高さ 12) の上端 75 − 6 = 69、領域 `Rect(204, 69, 24, 12)`、中心 y = 75。`FIRST` は第 1 線分の上、開始X 50 − 24 / 2 = 38、上端 0 − 4 − 12 = −16、領域 `Rect(38, -16, 24, 12)`、中心 x = 50。点列を逆にすると `AUTO` は (200,150) → (200,0) の右 (開始X 204)、`LEFT` なら 200 − 4 − 24 = 172、最後の線分 (100,0) → (0,0) は `ABOVE` で上端 −16、`BELOW` で 4。斜線 (100,110) → (300,60) は |dx| 200 ≥ |dy| 50 で水平として扱い、中点 (200, 85) の上で領域 `Rect(188, 69, 24, 12)`、`BELOW` なら上端 89。長文 11 文字 (132) と線分長 100 は送り幅 132 > 100 で不足の警告、領域 `Rect(-16, -16, 132, 12)`。

### 共通診断型と表示順の実装 (15e、2027-01-01)

ADR-0023 決定1・3・4 のうち、各工程の診断を共通の型へ変換して表示順に整列する部分を実装した。計画は `docs/plans/15e-diagnostics.md`、結果は `docs/plans/15e-diagnostics-result.md`。設計書は 14a で [application の概要](../docs/design/engine/application/overview.md) を作成した。本番コードは `application` パッケージの新設だけ (公開 4 型)。geometry・layout・routing・validation は変えていない。現行の契約は [application 開発者向け](../docs/design/engine/application/developer-guide.md)。ビルドの入口、障害物の判定、配線グループの実行、辺ラベル配置の診断の変換は未着手。

- **API の形。** `BuildDiagnostic(severity, phase, code, targetIds, message)` は不変のレコード。`targetIds` は不変コピーで null 要素を拒否し、空白の `code` と `message` を拒否する。`Severity { ERROR, WARNING }` (INFO なし)。`Phase` は宣言順が工程順の 10 値 (`REGISTRY` から `OUTPUT` まで)。`Diagnostics` は final クラスで状態を持たない静的メソッド。変換は `fromLayout` (`LayoutDiagnostic`。単体とリスト)、`fromValidation` (validation の `Diagnostic`。単体とリスト)、`fromRouteFailure` (`RouteResult.Failed`)、`fromRouteWarning` (`RouteWarning`)、`fromRoutingFailure(failed, requestEdgeIds)` (`RoutingResult.Failed` と要求内の全辺 ID)、`fromRoutingResult(result, requestEdgeIds)` (`RoutingResult` 全体)。整列は `sorted` と比較器 `DISPLAY_ORDER`、停止判定は `hasErrors`。
- **変換。** `code` は発生元の列挙値の名前 (`Enum.name()`) で、application に列挙を複製しない。`message` は変換元の文言を変えない。重大度は昇格させない (図形配置の `LayoutDiagnostic` は配置の不成立なので ERROR、FIXED の侵入の警告は WARNING のまま)。targetIds は対象の ID を先頭に、関連対象 (FIXED 検査の `subjectIds` など) を元の順で続ける。グラフ全体の失敗は要求内の全辺 ID の重複を除いた昇順で 1 件。VIA の区間・別名・仮想要素の内部 ID とグループ専用の ID は入れない。変換は入力のリストを変更せず整列もせず、整列は集約の最後に `sorted` で 1 回行う。辺ラベル配置の不成立 (`EdgeLabelResult.failure()`) は図形配置と同じ `LayoutDiagnostic` 型だが工程が違うため、`fromLayout` の対象外として Javadoc と設計書に書いた (変換は後続で追加)。
- **整列。** severity (ERROR、WARNING) → phase (宣言順。アルファベット順ではない) → targetIds (先頭から `String.compareTo`、共通部分が同じなら短い方を先、空はどのリストより先) → code → message。第 5 項目まで比較するので、`List.sort` が安定であることに入力順を任せない。1 件の診断の targetIds の並びは変えない。`sorted` は入力をコピーして整列し不変のリストを返す。
- **設計書。** [application 開発者向け](../docs/design/engine/application/developer-guide.md) (新設。責務の一覧、変換の対応表、整列の比較順、守る条件、変更対象と確認する試験、備考) を作り、[application の概要](../docs/design/engine/application/overview.md) (冒頭、1.4 対応状況、2.1 に現行の呼び出し例、2.2 公開型の索引、5.1、5.3、6 のスレッド安全性、7 の備考、8)、索引 (application の利用者向けと開発者向け、横断の「守る条件」「備考」のリンク)、横断の [概要](../docs/design/engine/overview.md) (依存方向に application を加え、主題の一覧とその他のパッケージ) を更新した。

**試験。** `mvn -f engine/pom.xml clean verify` は 665 件、失敗 0、エラー 0、スキップ 0 (着手前 635 から +30。`BuildDiagnosticTest` 5、`DiagnosticsTest` 25。どちらもプロセスを起動しない。着手前に同一コマンドで 635 件・失敗 0 を確認)。既存の試験は削除・無効化していない。受入試験の 3 項目 (整列の規則ごとの試験、共通例 P2 で入力を逆順にしても TIMEOUT が 1 件で対象が全辺・グループ専用 ID なし・FIXED WARNING を ERROR にしないこと、対象 ID と原因の欠落なしと内部 ID の非混入) に対応する。期待値は手計算 (整列の 8 件の完全順序、P2 の ERROR 2 件の順序) で、本番コードを意図的に壊した 10 種の変異 (工程順をアルファベット順にする、message を比較から外す、長い方を先にする、関連対象を並べ替える、WARNING を ERROR にする、辺 ID を並べない、code と message の優先順の入替、targetIds をコピーしない、入力をそのまま並べ替える、WARNING を先にする) がすべて何らかの試験で失敗することを確認した。`mvn -f engine/pom.xml javadoc:javadoc` (doclint=all) は application パッケージに警告なし (全体の 16 件はすべて validation の既存分)。

### Node への統一と通過可否の分離 (15b、2027-01-01)

ADR-0020 決定1〜3 のうち、公開型を `Node` に統一し、端点の検査と禁止領域の判定を分ける部分を実装した (通過可能な図形の探索用の表現は後続タスク)。計画は `docs/plans/15b-node-migration.md`、結果は `docs/plans/15b-node-migration-result.md`。設計書は [配線の入出力と公開契約](../docs/design/engine/routing/contract.md)、[経路の検証](../docs/design/engine/routing/constraints.md)、[ELK Libavoid との接続](../docs/design/engine/routing/libavoid.md)、[FIXED の配線前検査](../docs/design/engine/validation/fixed.md)。

- **公開型。** `RoutingShape` と `Obstacle` を廃止した。図形は `Node(NodeId id, Rect body, double margin, boolean obstacle)` の 1 つで、`RoutingRequest(List<Node> nodes, List<RouteRequest> edges, List<FixedRoute> fixedRoutes)` に渡す (`shapes()` は `nodes()`)。`obstacle` は「この要求で禁止領域を作るか」で、図形の型に固定せず呼び出し側が辺と図形の z から要求ごとに決める (ADR-0018 決定1)。`PassableNode` や互換性のための旧型は設けない。`RouteConstraints.ForbiddenArea` の成分は `shape` から `node` に変えた。
- **端点の検査は全 Node。** `RoutingRequest.nodesById()` は全 `Node` を返し、`EndpointValidator` (AUTO・VIA) と `FixedEndChecker` (FIXED) は `obstacle` が false のノードも true と同じ規則で検査する (接続点が本体の指定辺上にあること、角の接続点、経路が接続方向を守ること)。「接続点を持てない要素を指す」という拒否の理由はなくなった。未定義 ID と辺上でない接続点だけが `INVALID_ENDPOINT` / `FIXED_END_UNRESOLVED` / `FIXED_END_OFF_EDGE`。
- **禁止領域は true の Node だけ。** `RouteConstraints.forbiddenAreas` は `obstacle` が true のノードだけを禁止領域にする (呼び出し側は要求のノードをそのまま渡せる)。VIA の起動前検査 (d) (第三者の禁止領域の内部の必須点)、AUTO・VIA の連結後の再検証、FIXED の侵入の警告がこれを使う。false のノードの余白は禁止領域にも探索用バッファにも事前拡張にも加えない。(c) (接続元・接続先の本体の内部) は通過可否を問わず検査する。
- **探索用バッファ。** `ElkGraphMapper.shapeBufferDistance(nodes, edges)` は、辺の端点になる (ポートを持つ) ノードのうち true のものの「余白 + 0.5」の最大値にした。端点にならない true のノードは従来の禁止領域と同じく「余白 + 0.5 − B」だけ事前拡張し、false のノードは本体をそのまま渡す。旧実装の「接続可 `Node` はバッファに数え、`Obstacle` は事前拡張」は、実質「ポートを持つか」で決まっていたので、結果は旧実装と同じである (下の実測)。
- **診断コード。** `DiagnosticCode.FIXED_END_NOT_CONNECTABLE` を削除した (7 → 6 コード)。発生条件 (接続点を持てない要素を接続先に指定した) が ADR-0020 決定3 で消えたため。残る 6 コードの名前と重大度は変えていない (ADR-0010 決定4 の「コード名は変えない」は既存コードの改名を禁じるもので、発生条件が消えたコードの削除は別扱い)。
- **試験データの改名。** ラベルは障害物にしない (ADR-0019 決定1) ので、試験データの「ラベルを障害物にする例」を端点にならない true の図形 (注釈) に改名した。旧 `GTW-001002.label` → `NOTE-001003`、`RoutingFixtures.LABEL` → `ANNOTATION`、`labelCase()` → `annotationCase()`、固定経路の試験の `L1` → `N1`、`RoutingShapeTest` → `NodeTest`。座標・経路・バッファの期待値は変えていない。上の「VIA の実装 (12)」の呼び出し例と「固定経路の検査 (08)」の F06〜F08 は当時の記録なので旧名のままである。
- **現行の未実装 (後続タスク)。** false の `Node` の本体も探索用の矩形として配線エンジンに渡す。検証は通過した経路を受け入れるが、探索は本体を避けるため、Pool の内部を横切る経路が見つからないことがある。設計 (本体を登録せず接続点に仮想要素を置く) は [ELK Libavoid との接続](../docs/design/engine/routing/libavoid.md)。→ 同日に実装した (下記「通過可能な接続先の実装 (15c)」)。

**実測 (実プロセス、下「確認済み環境」と同じ)。** `LibavoidEdgeRouterIntegrationTest` の記録。

| 条件 | バッファ B | 経路 |
|---|---:|---|
| 注釈あり (ノード余白 0、注釈 [190, 94, 120, 32] + 余白 4) | 0.5 | (100,110)→(143,110)→(143,89.5)→(357,89.5)→(357,110)→(400,110)。上の ADR-0006 の実測と同じ |
| 第三者の辺、A の余白 4 (A は端点にならない true。A-13) | 0.5 (A を 4 だけ事前拡張) | (102,40)→(102,58)→(104.5,58)→(104.5,162)→(102,162)→(102,180)。禁止領域の右端 104 + 0.5。上の実測 (B = 4.5) と同じ経路 |
| 離れた true 余白 4 (端点にならない) の追加 | 4.5 | 直接接続・第三者の通過とも直線のまま (追加なしと同じ) |
| 離れた true 余白 20 (端点にならない。16 だけ事前拡張) の追加 | 4.5 | 同上 |
| 離れた false 余白 20 (端点にならない。余白は使わない) の追加 | 4.5 | 同上 |
| 離れた true 余白 20 を辺の端点にする | 20.5 | 同上 (バッファに反映) |
| 離れた false 余白 20 を辺の端点にする | 4.5 | 同上 (バッファに数えない) |

上の「ADR-0006 の実装と実測」の B-06 の表の「Node、余白 20 → 20.5」と「Obstacle、余白 20 → 4.5」は、型を 1 つにまとめたことで「端点にならない true 余白 20 → 4.5 (事前拡張)」に統合された。20.5 は、その図形を辺の端点にしたとき (ポートを持つ true のノードの余白はバッファで表す) に残る。

**試験。** `mvn -f engine/pom.xml clean verify` は 690 件、失敗 0、エラー 0、スキップ 0 (着手前 665 から +25。うち 76 件は実プロセスを起動する結合試験)。既存の試験は削除・無効化していない (上の改名と、発生条件が消えた試験の移行を除く。対応は結果書)。受入試験の 3 項目 (同じ矩形の true / false の切り替えで禁止領域・VIA 必須点の所属・FIXED の侵入警告だけが変わること、false でも辺上にない接続点と未定義 ID を拒むことと false の大きな余白で true 側のバッファが変わらないこと、全 true の既存経路・余白の脱出・斜線 FIXED・端点不成立と必須点衝突の優先順位・VIA の自己重複検査の回帰) はプロセスなしの試験で確認した。javadoc は 16 warnings (すべて validation の既存)。

### 通過可能な接続先の実装 (15c、2027-01-01)

ADR-0020「影響と検証事項」のうち、通過可能なノード (`Node.obstacle()` が false。Pool・Lane など) を辺の端点にして ELK・libavoid で配線する部分を実装した。計画は `docs/plans/15c-passable-endpoints.md`、結果は `docs/plans/15c-passable-endpoints-result.md`。現行の契約は [ELK Libavoid との接続](../docs/design/engine/routing/libavoid.md) の「ELK のグラフへの変換」「接続点の仮想要素」「探索用バッファ」「守る条件」と [配線 (routing) の概要](../docs/design/engine/routing/overview.md) の「1.4 対応状況」「6.3 既知の制約」。

- **false の本体は登録しない。** `ElkGraphMapper.toElk` は true の `Node` だけを `ElkNode` にする (ポートを持つノードは本体、持たないノードは事前拡張。15b と同じ)。false の `Node` の本体は探索用の矩形に渡さない。辺の端点にならない false のノードは仮想要素も作らない (注釈など)。ルートの大きさは true の図形と接続点の仮想要素を囲む値にした (VIA の仮想要素は従来どおり含めない)。
- **接続点の仮想要素 `EndpointDummy`。** 配線する辺 (起動前検査を通った AUTO と VIA) の両端のうち false のノードを指す `Endpoint` ごとに 1 つ。VIA の必須点の仮想要素 (`ViaDummy` の A-line) を応用し、東西の接続点は幅 0 × 高さ 1 の縦線、南北の接続点は幅 1 × 高さ 0 の横線 (`ThroughDirection.lineBody(Point, Side)`)。中心を接続点に一致させ、指定された辺にだけピンを 1 つ置く (座標は接続点そのもの)。両軸 0 は避ける。同じ `Endpoint` (ノード ID・位置・向き) は 1 つにまとめてピンを共有し、向きが違えば別にする (角の接続点を東と北で指す 2 辺など)。拒否した辺の接続点には作らない。余白は 0。
- **内部 ID と復元。** `ViaPlan.build(request, active)` が VIA の対応表と同じ `IdIssuer` で発行する (希望名 `__end__{ノード ID}#{向き}#{x},{y}`。接続点だけから決まるので辺の入力順に依存せず、利用者の ID と衝突した生成物だけが `~n` になる)。対応表 `endpointOf(NodeId)` で元の接続点に戻し、`ViaRouting.describeNode` は「ノード P の WEST 辺の接続点 (600.0, 150.0) (仮想要素)」と書く。辺の `RouteRequest` は元の `Endpoint` と `EdgeId` のままなので、復元は元の `EdgeId` と実座標で、`RouteValidator` と `ViaRouting.restore` の検証は元のノードの ID と本体で行う。VIA の必須点・経路分割数には数えない (VIA の端が false のノードでも区間は増えない)。
- **バッファと false の切り分け。** 探索用バッファ (15b の定義: ポートを持つ true の `Node` の最大余白 + 0.5) は元の図形だけから計算し、false の余白 (例: 余白 40 の Pool) も仮想要素も入れない。公開契約上の禁止領域 (`RouteConstraints.forbiddenAreas`) も true のノードだけ。事前拡張は true にだけ適用する。
- **接続方向の暗黙緩和はしない。** ピンの辺は指定された `Endpoint.side` そのもので、経路は指定方向に出て指定方向の逆から入る。検証 (`RouteConstraints.check`) は true のときと同じ。

**実測 (実プロセス、下「確認済み環境」と同じ。`LibavoidEdgeRouterPassableIntegrationTest` の記録)。**

| 条件 | バッファ B | 経路 |
|---|---:|---|
| Pool [0, 0, 600, 400] (false) の四辺の中央から外の Task へ出る 4 辺、外から入る 4 辺 | 0.5 | すべて直線。始点・終点は接続点に一致し、最初と最後の有効線分は指定方向 (例: EAST (600, 200) → (800, 200)) |
| false 同士 (Pool → Lane)、true が 0 件 (Pool → Lane) | 0.5 | 直線 (600, 200) → (800, 200)。グラフには仮想要素 2 つだけ |
| true/false 混在 (Task → Pool.NORTH、Pool.EAST → Task、Task → Task) | 0.5 | 3 辺とも直線 |
| 共通例 P1。Pool P [200, 100, 400, 300] (false)、注釈 N (false、端点にならない)、Task T [0, 200, 100, 60] と U [700, 200, 100, 60] (true)。flow-001 (T.SOUTH (50, 260) → P.WEST (200, 300)) と flow-004 (T.EAST (100, 230) → U.WEST (700, 230)、必須点 (400, 230) は P の内部) | 0.5 | flow-001: (50, 260) → (50, 300) → (200, 300)。flow-004: (100, 230) → (400, 230) → (700, 230) (P の内部を迂回なく直進、必須点は頂点、警告なし)。1 起動。同じ入力を 5 回配線して同じ経路 |
| 上の P1 で flow-004 の代わりに AUTO の flow-003 (T.EAST → U.WEST) | 0.5 | flow-003: (100, 230) → (700, 230) (直線)。flow-001 は同じ |
| 同一ピン (Pool.WEST (0, 200)) への 2 辺 (A からと B から) | 0.5 | 仮想要素 1 つ、ポート 1 つを 2 辺が共有。(−100, 200) で合流して直進 |
| 角 (600, 0) を EAST と NORTH で指す 2 辺 | 0.5 | 縦線と横線の仮想要素 2 つ。F1: (600, 0) → (700.25, 0) → (700.25, −70) → (800, −70)。F2: (600, 0) → (600, −120.25) → (700, −120.25) → (700, −240) |
| 自己ループ Pool.WEST (0, 200) → Pool.EAST (600, 200) | 0.5 | (0, 200) → (−0.5, 200) → (−0.5, 201) → (600.5, 201) → (600.5, 200) → (600, 200)。長さ 604 (マンハッタン距離 600)。仮想要素の 0.5px の外側を通り、Pool の内部 (false) を横切る |
| 自己ループ Pool.WEST (0, 200) → Pool.SOUTH (300, 400) | 0.5 | (0, 200) → (−0.5, 200) → (−0.5, 400.5) → (300, 400.5) → (300, 400) |
| 自己ループ Pool.WEST (0, 200) → Pool.WEST (0, 200) (同じ接続点) | — | グラフ全体の `PROTOCOL_ERROR` (ELK の "An edge retrieved from Libavoid has less than 2 points.")。true のノード A の A.EAST → A.EAST も同じ結果で、同じグラフの正常な辺も返らない。libavoid-server v0.3.1 はポートから同じポートへの辺に 2 点未満の経路を返す |
| VIA (A.EAST → B.WEST、必須点 (250, 110)) と T.NORTH (300, 600) → Pool.SOUTH (300, 500) (Pool [0, 300, 600, 200]) を同じグラフで | 0.5 | 両方成功。子ノードは A、B、T、`__end__…`、`__via__V2#0` の順。1 起動 |
| VIA の端が false の Pool (T → Pool.WEST via (−100, 300)、Pool.SOUTH → T via (−100, 500)) | 0.5 | 両方成功、必須点は頂点、警告なし |
| 小数座標の接続点 (600.25, 200)、余白 40 の false | 0.5 | 直線 (600.25, 200) → (800, 200)。余白 40 はバッファにも使わない |
| 拒否した辺 (接続点 (560, 200) が EAST 辺上にない) と正常な辺の混在 | 0.5 | 拒否した辺は `INVALID_ENDPOINT` (理由は元のノード ID と本体)。グラフには正常な辺の分の仮想要素だけ |
| 実図に近い形。Pool [0, 0, 800, 600] と Lane [0, 0, 800, 300] (false)、Task 3 つと外の Event (true)。f3 は Task から Pool の EAST 辺を横切って外の Event へ、f4 は Lane の下の Task から Pool.SOUTH (400, 600) へ | 0.5 | 4 辺とも成功。f3: (520, 130) → (760, 130) → (760, 280) → (1000, 280)。f4: (160, 460) → (160, 600.5) → (400, 600.5) → (400, 600) (Pool の下端の 0.5px 外側を通って SOUTH 辺から入る) |

**迂回量の所見。** Pool [0, 0, 600, 400] の EAST ピン (600, 200) から辺 E が東へ出るグラフで、別の辺 X (Pool の中の TaskIn から上の TaskOut へ縦に抜け、Pool の NORTH 辺を横切る) の直線をピンの d だけ左 (x = 600 − d) に置いた。E は常に直線。X の迂回 (経路長 − マンハッタン距離 440) は次のとおり。

| B | d = 50 / 10 / 5 | d = 4 | d = 2 | d = 1 | d = 0.5 | d = 0 |
|---:|---|---|---|---|---|---|
| 0.5 (ポートを持つ true の余白 0) | 0 | — | 0 | 0 | 0 | 1 (x = 599.5 に 0.5 寄る) |
| 4.5 (E の接続先の Task の余白 4) | 0 (d = 10) / 0 (d = 5) | 1 (595.5) | 5 (598 → 595.5) | 7 (599 → 595.5) | — | — |

仮想要素は libavoid では他の図形と同じ障害物で、バッファ B の分だけ離される。X はピンから B 以内に入ると帯の外 (ピンから B) まで寄せられ、迂回は往復で最大 2B である (B = 0.5 で 1px、B = 4.5 で 9px)。d ≥ B なら迂回なし。false の Pool の余白を 40 にしても B は 0.5 のまま (余白は使わない)。迂回量ゼロは保証しない (対象外)。横線の仮想要素 (南北の接続点) の近く、同じ Pool に多数の接続点がある実図、仮想要素どうしが近接する場合 (角の近くの 2 接続点) は未測定。

**試験。** `mvn -f engine/pom.xml clean verify` は 723 件、失敗 0、エラー 0、スキップ 0 (着手前 690 から +33。うち 96 件は実プロセスを起動する結合試験)。既存の試験は削除・無効化していない (15b が「現行では本体を `ElkNode` にする」と固定した 2 件を、実装後の契約 (本体を登録しない、接続点に仮想要素) に書き換えた。対応は結果書)。受入試験の 3 項目 (四方向の始点・終点・false 同士・true/false 混在と本体の外周・端点の一致・最初と最後の有効線分の方向、Pool への接続辺と内部を横切る辺 (VIA を含む) の同一グラフでの成立と仮想要素近傍の迂回量、同一ピンへの複数辺・自己ループ・既存 VIA 仮想要素との混在・true が 0 件・位置変化・内部 ID の漏れ・プロセス異常) は実プロセスの結合試験 (`LibavoidEdgeRouterPassableIntegrationTest`、20 件) で確認した。プロセスなしの試験は `ElkGraphMapperTest` (+4、2 件を書き換え)、`ViaPlanTest` (+4)、`LibavoidEdgeRouterTest` (+5)。本番コードの変異 (false の本体を登録する、縦線と横線を入れ替える、ポートの参照先を仮想要素に切り替えない、`describeNode` が仮想要素を元に戻さない、バッファに false の余白を数える、拒否した辺にも仮想要素を作る、同じ接続点をまとめない、ルートの大きさに仮想要素を含めない) がすべて何らかの試験で失敗することを確認した。javadoc は 16 warnings (すべて validation の既存)。15b で期待値を変えた結合試験 (`第三者の辺は余白4の帯を避けて…` のバッファ 0.5、`離れた図形の余白が…` の B-06) は引き続き成功している。

### 障害物判定と配線グループの組立 (15f、2027-01-02)

ADR-0018 決定1・2、ADR-0020 決定1・3、ADR-0021 決定1、ADR-0023 決定2 のうち、application が辺ごとの障害物を判定し、AUTO・VIA を配線要求のグループにまとめ、FIXED を検査側に渡すデータにする部分を実装した。計画は `docs/plans/15f-routing-plan.md`、結果は `docs/plans/15f-routing-plan-result.md`。現行の契約は [application 開発者向け](../docs/design/engine/application/developer-guide.md) の「契約」「処理」「守る条件」と [application の概要](../docs/design/engine/application/overview.md) の「2.1」「3.3」「4.2」「5.3」。本番コードは `application` パッケージの公開型 3 つ (`RoutingPlanner`、`RoutingPlanInput`、`RoutingPlan`) だけ。layout・routing・validation・geometry は変えていない。

- **API の形。** `RoutingPlanner.plan(RoutingPlanInput)` が `RoutingPlan` を返す。`RoutingPlanInput(layout, shapeZ, shapeMargin, edgeZ)` は配置結果と「出現 ID → z」「出現 ID → 余白」「辺 ID → z」の 3 つの写像 (不変コピー)。`RoutingPlan(edgeObstacles, groups, fixedGroups)`。`edgeObstacles` は辺 ID → 障害物の出現 ID 集合 (FIXED を含む全辺)。`groups` は `RoutingGroup(edgeIds, obstacleIds, request)` で、`request` は `RoutingRequest(nodes, edges, 空の fixedRoutes)`。`fixedGroups` は `FixedGroup(edgeIds, edges (PlacedEdge の列), obstacleIds, nodes)`。状態を持たない静的メソッドで、`EdgeRouter` も `FixedRouteValidator` も呼ばない。
- **入口の形と後続との切り分け。** diagram が未実装なので、解決済みモデルから 3 つの写像を組み立てるのはビルド処理 (後続) とし、原本形式を模倣した公開モデルは増やしていない。明示方向 (FIXED 検査の `FixedEnd` に渡す) とラベル条件はこの入力に含めない (配線計画は使わない。後続の工程が解決済みモデルから辺 ID で引く)。
- **決めた点 (採択済みの ADR に規定がないものは結果書に記録)。** (1) z と余白の欠落は 0 や既定値で補わず `IllegalArgumentException` (文言に ID)。配置結果にない ID のエントリは無視する。配置結果に診断が残っていれば `IllegalArgumentException` (ADR-0022 決定4)。余白は有限で 0 以上をグループが 0 件でも調べる。(2) 各グループの `nodes` は配置結果の全出現 (コンテナと図形) を ID 順に並べ、`obstacle` だけをグループの集合で決める。端点にならない通過可能な出現も入れる (routing は本体も余白も使わない)。ラベルと辺は入れない。グループごとに別の `Node` インスタンスにする。(3) FIXED は AUTO・VIA と同じ規則で集合ごとに `FixedGroup` にまとめ、最小辺 ID 辞書順に並べる。検査の呼び出し (`FixedRouteValidator.Request` はグループ単位) は後続。(4) 障害物 ID の集合 (`edgeObstacles` の値、`obstacleIds`) は出現 ID の辞書順に列挙される変更不可の集合にする (`Set.copyOf` は列挙順を保証しないため使わない)。
- **余白の既定値は未決。** `shapeMargin` は出現ごとの明示を要求する。試験では 4 を仮置きし、余白と `obstacle` の真偽が独立していることを確認した。

**共通例 P1 (プロセスなし、`RoutingPlannerTest`)。** Pool P [200, 100, 400, 300] (コンテナ、z = −100)、注釈 N [650, 100, 60, 20] (z = −15、端点にならない)、Task T [0, 200, 100, 60] と U [700, 200, 100, 60] (z = 0)。flow-001 (AUTO、z = −10、T.SOUTH (50, 260) → P.WEST (200, 250))、flow-002 (FIXED、−20、T → U)、flow-003 (AUTO、−20、T.EAST (100, 230) → U.WEST (700, 230))、flow-004 (VIA、−15、T.EAST → U.WEST、必須点 (400, 230) は P の内部)。

| 結果 | 内容 |
|---|---|
| `edgeObstacles` | flow-001 → {T, U}、flow-002 → {N, T, U}、flow-003 → {N, T, U}、flow-004 → {T, U} (N と z が等しいので通過可能) |
| `groups` | 1組目 [flow-001, flow-004] {T, U}、2組目 [flow-003] {N, T, U}。各 `nodes` は N、P、T、U の順で、1組目は N = false、P = false、T = true、U = true、2組目は N = true、P = false、T = true、U = true |
| `fixedGroups` | [flow-002] {N, T, U}。`nodes` は 2組目と同じ |

flow-001 (z = −10) と flow-004 (z = −15) は z が違うが集合が同じなので 1 グループになる。FIXED の flow-002 は `groups` のどの要求にも入らず、FIXED の有無だけで `groups` は変わらない。手計算は `docs/plans/14a-contracts-result.md` §4 と一致した。1組目の要求 (Pool への接続辺と Pool 内部の必須点つきの VIA) を実プロセスで配線できることは上記「通過可能な接続先の実装 (15c)」の実測で確認済みだが、`RoutingPlanner` が組んだ要求を `LibavoidEdgeRouter` に渡す結合は未実施。

**試験。** `RoutingPlannerTest` 23 件 (プロセスを起動しない)。受入試験の 3 項目 (共通例 P1 のグループと Node の表、異なる z で同一集合・異なる端点で同一集合・空集合・FIXED のみ・辺なし・逆順入力、同じ出現のフラグがグループ間で異なる場合の漏れ・ラベル文言変更で所属が変わらない・FIXED の有無だけでグループ数が増えない・VIA の点列と接続点の保持) に対応する。本番コードの変異 22 種 (判定を `>=` にする、コンテナを Node にしない、辺の z でグループ化する、固定の閾値で真偽を決める、z・余白の欠落を補う、余白の検査を外す、FIXED を探索に入れる、辺・出現・グループを並べ替えない、点列を逆順にする、接続点の方向や ID を保たない、端点にならない出現を Node から除く、余白を本体に加算する、重複の検査を外す、診断つきの配置結果を受け取る、結果を変更可能なまま返す) がすべて何らかの試験で失敗することを確認した。`mvn -f engine/pom.xml clean verify` は 746 件、失敗 0、エラー 0、スキップ 0 (着手前 723 から +23。うち 96 件は実プロセスを起動する結合試験)。javadoc は 16 warnings (すべて validation の既存)。

### FIXED を検査し、エラー時は配線前に停止する (15g、2027-01-02)

ADR-0020 決定3、ADR-0022 決定2 の工程 4 と決定 4、ADR-0023 決定1 のうち、application が FIXED の固定経路を検査に渡し、診断を共通型へ変換し、ERROR があれば探索へ進まない判断をする部分を実装した。計画は `docs/plans/15g-fixed-gate.md`、結果は `docs/plans/15g-fixed-gate-result.md`。現行の契約は [application 開発者向け](../docs/design/engine/application/developer-guide.md) の「契約 (FIXED 検査のゲート)」「処理」「守る条件」と [application の概要](../docs/design/engine/application/overview.md) の「2.1」「3.3」「4.2」「5.2」。本番コードは `application` パッケージの公開型 3 つ (`FixedGate`、`FixedGateInput`、`FixedGateResult`) だけ。layout・routing・validation・geometry は変えていない (validation の判定規則も Javadoc も変えていない)。

- **API の形。** `FixedGate.check(FixedGateInput)` が `FixedGateResult` を返す。`FixedGateInput(diagramId, plan, edgeSpecs)` は図 ID、配線計画 (`fixedGroups` だけを使う)、layout へ渡した辺の配置指定 (`LayoutInput.edges()` と同じリスト。不変コピー)。`FixedGateResult(diagnostics, routes)` は FIXED_VALIDATION の診断 (収集順。整列は呼び出し側) と、探索へ進めるときの FIXED の経路 (辺 ID → `Polyline`、辺 ID の辞書順。ERROR があれば空)。`proceeds()` は診断に ERROR がなければ `true`。状態を持たない静的メソッドで、`EdgeRouter` も外部プロセスも呼ばない。
- **入口の形と明示方向の有無の対応付け。** `PlacedEdge` は両端の接続点 (解決済みの向き) と絶対点列を持つが、利用者が接続方向を明示したかどうかは持たない。辺 ID で `EdgeSpec` と対応付け、`sourceSide()` / `targetSide()` が null かで明示の有無を決め、`FixedEnd.explicit` / `unspecified` を使い分ける (明示方向で `Endpoint` の辺を書き換えない。ADR-0010 決定1)。対応付けを配線計画の入力に加えるか、ビルド処理で `FixedEnd` を作るかを検討し、FIXED 検査だけが使う情報を配線計画に持ち込まず `FixedEdge` の組み立てをゲートにまとめるため、ゲートの入力 `edgeSpecs` として渡す形にした。
- **経路の組み立て。** `PlacedEdge.points()` は折れ点だけなので、接続点の位置を先頭と末尾に 1 回ずつ加えて「始点 → 折れ点 → 終点」に組む (折れ点なしは 2 点)。点は削除・並べ替え・補正しない。始点・終点は接続点そのものなので、`FIXED_ROUTE_ENDPOINT_MISMATCH` はゲートからは発生しない (validation の判定は変えない)。
- **要求の分け方。** `FixedRouteValidator.Request` は `FixedGroup` (障害物集合) ごとに 1 つ。`nodes` は `FixedGroup.nodes()` (true の障害物と false の接続対象) をそのまま渡す。異なる集合の FIXED を 1 つの禁止領域表で検査しない (ADR-0020 決定3)。同じ集合は要求単位の準備 (禁止領域とノードの表) を使い回す。
- **診断とゲート。** すべてのグループを検査し終えてから、`Diagnostics.fromValidation` で変換した診断に ERROR があれば `proceeds()` を `false` にして経路を返さない (ADR-0022 決定4: FIXED 検査を終えて停止する。外部プロセスを起動しない)。ERROR がある辺でも他の辺の検査は続け、検出できる診断をすべて集める。侵入の警告だけなら元の点列を返す (補正・削除・再配線をしない、FIXED を AUTO に変換しない)。FIXED がなければ素通りする。結果を見て探索を呼ばない制御はビルド処理 (未着手) が担う。
- **例外は呼び出し側の誤りだけ。** null、空白の図 ID、FIXED の辺に対応する `EdgeSpec` の欠落・不整合 (接続元・接続先・配線方式)、`EdgeSpec` や計画の FIXED の辺 ID の重複。図の内容 (形式、明示方向の矛盾、端点の不成立、禁止領域への侵入) は診断で返す。

**共通例 P1 (プロセスなし、`FixedGateTest`)。** flow-002 (FIXED、z = −20) の `Request` は `nodes` が N = true、P = false、T = true、U = true (配線計画の FIXED のグループと同じ)。経路は T.EAST (100, 230) → (400, 180) → U.WEST (700, 230) の 3 点、両端は未指定 (解決済みの EAST / WEST)。診断なしで `routes` は {flow-002 → 3 点}、`proceeds()` は `true`。同じ注釈 (z = 0) の本体を横切る 2 本の FIXED (z = −1 と z = 1) では z = −1 の辺だけに侵入警告 (対象 [辺, 注釈]) が出て、z を入れ替えると警告の対象 (辺) だけが入れ替わる。通過可能な Pool (z = −100) を端点にし内部を横切る FIXED (z = −10) は警告にならないが、接続点が Pool の辺上になければ `FIXED_END_OFF_EDGE` (ERROR) になる。

**試験。** `FixedGateTest` 22 件 (プロセスを起動しない)。受入試験の 3 項目 (異なる z の FIXED 2 本が同じ図形を横切る例で侵入警告の対象だけが変わることと false の端点・true の余白を検査すること、複数の形式不成立・明示方向矛盾の同時収集と許される斜線・折れ点なし・警告のみで座標不変、FIXED なしで素通りし FIXED のみで成功すれば全経路を渡せること) に対応する。期待値は手計算 (validation の F01・F04〜F07、ADR-0010 の A02・A05 相当) で、本番コードを意図的に壊した 13 種の変異 (端点を二重に挿入する、全グループで最初のグループの `Node` を使う、明示方向で `Endpoint` の辺を書き換える、明示方向を無視する、ERROR があっても経路を返す、診断を整列して返す、警告でも止まる、接続先に接続元の明示方向を使う、true の `Node` だけを要求に渡す、経路の写像を並べ替えない、計画内の重複を検査しない、配置指定の欠落を未指定で補う、配置指定と配置結果の辺の対応を検査しない) がすべて何らかの試験で失敗することを確認した。`mvn -f engine/pom.xml clean verify` は 768 件、失敗 0、エラー 0、スキップ 0 (着手前 746 から +22。うち 96 件は実プロセスを起動する結合試験)。javadoc は 16 warnings (すべて validation の既存)。

### グループ実行と結果・失敗の集約 (15h、2027-01-02)

ADR-0021 決定1・2、ADR-0022 決定2 の工程 5 と決定4、ADR-0023 決定2・3 のうち、application が配線計画の探索グループを順にルーターへ渡し、結果と失敗を集約する部分を実装した (実際の libavoid との結合は最後のタスクで行う。ここでは偽の `EdgeRouter` で制御を検証した)。計画は `docs/plans/15h-routing-execution.md`、結果は `docs/plans/15h-routing-execution-result.md`。現行の契約は [application 開発者向け](../docs/design/engine/application/developer-guide.md) の「契約 (グループ実行)」「処理 (グループ実行の処理順)」「守る条件」と [application の概要](../docs/design/engine/application/overview.md) の「2.1」「3.3」「4.2」「5.2」「5.3」「6」。本番コードは `application` パッケージの公開型 3 つ (`RoutingExecutor`、`RoutingExecutionInput`、`RoutingExecutionResult`) だけ。layout・routing・validation・geometry は変えていない (`EdgeRouter` の契約も Javadoc も変えていない)。

- **API の形。** `RoutingExecutor.execute(RoutingExecutionInput)` が `RoutingExecutionResult` を返す。`RoutingExecutionInput(plan, router)` は配線計画 (`groups()` だけを使う) と、空でない探索グループごとに 1 回呼ぶ `EdgeRouter`。**ルーターは呼び出し側が差し替える** (実プロセスを使う `LibavoidEdgeRouter` でも、呼ばれた要求と返す応答を記録する偽の実装でもよい)。実行器は `EdgeRouter` の実装を参照しない。`RoutingExecutionResult(diagnostics, routes, aborted)` は ROUTING の診断 (収集順。整列は呼び出し側)、AUTO・VIA の確定経路 (辺 ID → `Polyline`、辺 ID の辞書順。ERROR があれば空)、`aborted` (グラフ全体の失敗で後続グループを実行しなかったか)。状態を持たない静的メソッド。
- **呼び出し回数と順序。** `plan.groups()` の順 (最小辺 ID の辞書順) に、空でない要求のグループをそれぞれ 1 回だけ `router.route(group.request())` に渡す。要求は計画の `RoutingRequest` のインスタンスそのまま (組み直さずコピーもしない)。VIA の再探索 (routing の内部で最大 16 起動) はこの呼び出し回数には数えない。要求の `edges` が空のグループは呼ばない (配線計画の結果にはない)。FIXED だけ、辺なしなら 0 回。直列に 1 つずつ実行する。
- **停止規則 (失敗の単位で決める)。** `RoutingResult.Failed` (グラフ全体) はそれまでの診断を保持し、`Diagnostics.fromRoutingFailure` で要求の全辺 ID を対象とする ERROR 1 件を追加して即時中断する (後続グループは呼ばない。`kind` で分けない)。`RoutingResult.Completed` はグラフの処理が完了したことを表し、全辺の成功を意味しない。辺ごとの結果を辺 ID で対応付け、`Routed` は経路を集めて警告を WARNING に、`Failed` は ERROR に変換して次のグループへ進む (辺失敗だけなら最後まで実行。`kind` で分けない)。全グループのあとに ERROR が 1 件でもあれば確定経路を返さない (成功した辺も)。WARNING だけなら全辺の経路を返す。未実行のグループ・辺に診断を作らない。FIXED は `groups()` だけを見るので探索結果の不足として扱わない (FIXED の経路は FIXED 検査のゲートが別に返す)。
- **ルーターの応答の契約違反の扱い (採択済みの ADR に規定がない。結果書に記録)。** `EdgeRouter` の契約は「入力 `edges` の各エッジに同じ ID の結果をちょうど 1 件、入力と同じ順序で返す」。実行器は**順序は要求せず**辺 ID で対応付け、**網羅 (要求した各辺に結果があること、要求にない辺 ID を含まないこと) と非 null だけを検査**して `IllegalArgumentException` / `NullPointerException` にした。診断にしなかったのは、application は固有の診断コードを持たないため (ADR-0023 決定1) と、ルーターの不具合は作図者が原本で直できる内容ではないため。黙って受け入れると辺を欠いた確定経路が「成功」として公開される。`LibavoidEdgeRouter` は契約を守るので、実プロセスではこの例外は起こらないはずである。
- **収集順は要求の辺の順に固定した。** グループ内の診断は要求の `edges()` の順 (辺 ID の辞書順) に集め、ルーターの返却順には依らない (`Diagnostics.fromRoutingResult` は結果の並び順に変換するが、実行器は要求の順に辺を引く)。契約を守るルーターでは同じ順序になる。
- **`aborted` を独立した成分にした。** `FixedGateResult.proceeds()` は診断から導けたが、中断は導けない (辺失敗も全体失敗も ROUTING の ERROR で、コードを routing の列挙と照合しないと区別できない。application は `code` を解釈しない)。停止の判断には `Diagnostics.hasErrors` で足り、`aborted` は「残りのグループは実行していない」を説明するための補助情報。
- **全体の期限は設けない (採択済みの ADR に規定がない。14a の未決点)。** routing の起動ごとのプロセス期限で足り、グループ数は辺と障害物集合の数で有限。並列起動、独自リトライ、失敗辺の代替経路もしない (指示の対象外)。スレッド安全性は実装に依存せず、渡す `EdgeRouter` の実装に従う (`LibavoidEdgeRouter` は `route()` を直列化する)。

**共通例 P2 (プロセスなし、`RoutingExecutorTest` の偽のルーター)。** P1 の図形に flow-005 (AUTO、z = −20) と flow-006・flow-007 (AUTO、z = 10) を加えると、探索グループは要求 1 [flow-001, flow-004]、要求 2 [flow-003, flow-005]、要求 3 [flow-006, flow-007] (flow-002 は FIXED)。偽のルーターが要求 1 に `Completed` ([Routed(flow-001, 警告 REVISIT), Failed(flow-004, NO_ROUTE)])、要求 2 に `Failed(TIMEOUT)` を返すと、呼び出しは 2 回 (要求 3 は呼ばれない)、`diagnostics` は収集順で [REVISIT (WARNING), NO_ROUTE (ERROR), TIMEOUT (ERROR)]、`Diagnostics.sorted` で [TIMEOUT [flow-003, flow-005], NO_ROUTE [flow-004], REVISIT [flow-001]]、`routes` は空、`aborted` は `true`。未実行の flow-006・flow-007 と FIXED の flow-002 は診断にも経路にも現れない。

**試験。** `RoutingExecutorTest` 16 件 (プロセスを起動しない)。受入試験の 3 項目 (P2 の再現: 呼び出し 2 回・要求 3 は呼ばれない・整列後の ERROR は TIMEOUT、NO_ROUTE・未実行グループは 0 件・先行する WARNING は保持・経路は公開しない。先頭グループの全体失敗で 1 回で中断、最後のグループの全体失敗でも全グループを呼び中断扱い、辺失敗だけなら最後まで実行、全成功、警告のみで経路を公開、空要求で呼ばない、個別の失敗原因 (`RouteFailureKind` の全 4 種、`RoutingFailureKind` の全 5 種) で継続規則を変えない。返却順を変えても辺 ID と経路が対応し診断の並びが変わらない、FIXED 混在で不足として扱わない) に対応する。本番コードを意図的に壊した 21 種の変異 (全体失敗で止まらない、`aborted` の固定、ERROR でも経路を公開、位置で対応付ける、欠落・要求にない辺を検査しない、空の要求も呼ぶ、辺失敗で止まる、警告を落とす、全体失敗の対象を空にする、経路を集めない、報告の順序、整列して返す、null を検査しない、逆順に呼ぶ、全体失敗を辺の数だけ作る、結果の並び順で変換する、全体失敗の診断を追加しない、辺失敗の診断を作らない、写像を並べ替えない) がすべて何らかの試験で失敗することを確認した。`mvn -f engine/pom.xml clean verify` は 784 件、失敗 0、エラー 0、スキップ 0 (着手前 768 から +16。うち 96 件は実プロセスを起動する結合試験)。javadoc は 16 warnings (すべて validation の既存)。

### ビルドの入口と工程の接続 (15i、2027-01-02)

ADR-0022 決定2 の工程 3〜6 と決定3・4、ADR-0023 決定1 のうち、application が図形配置から辺ラベル配置までをひとつの呼び出しでつなぎ、Scene に渡す情報を揃える部分を実装した (実際の libavoid との結合は最後のタスクで行う。ここでは図形配置と辺ラベル配置は本物、配線は偽の `EdgeRouter` で制御を検証した)。計画は `docs/plans/15i-application-flow.md`、結果は `docs/plans/15i-application-flow-result.md`。現行の契約は [application 開発者向け](../docs/design/engine/application/developer-guide.md) の「契約 (ビルドの入口)」「契約 (ビルドの入力)」「契約 (ビルドの結果)」「処理 (ビルドの処理順)」「守る条件」と [application の概要](../docs/design/engine/application/overview.md) の「1.4」「2.1」「2.2」「3.3」「4.1」「5.2」「6」。本番コードは `application` パッケージの公開型 5 つ (`BuildPipeline`、`BuildInput`、`BuildResult`、`EdgeLabelCondition`、`EdgeLabeler`) と `Diagnostics` の変換メソッド 3 つ (`fromEdgeLabelWarning`、`fromEdgeLabelFailure`、`fromEdgeLabelResult`) だけ。layout・routing・validation・geometry は変えていない。

- **API の形。** `BuildPipeline.run(BuildInput)` が `BuildResult` を返す。状態を持たない静的メソッド (フィールドなし)。`BuildInput(diagramId, layout, shapeZ, shapeMargin, edgeZ, edgeLabels, router, labeler)` は layout への入力 (`LayoutInput`) をそのまま成分に持ち、layout が受け取らない属性 (図 ID、出現 ID → z、出現 ID → 余白、辺 ID → z、辺 ID → `EdgeLabelCondition`) と差し替え可能な部品 (`EdgeRouter`、`EdgeLabeler`) を持つ (不変、写像は不変コピー)。`BuildResult(input, layout, routes, labels, diagnostics)` は入力 (元モデルとの対応)、配置結果、辺 ID → 確定経路 (配置に成功した全辺を過不足なく辺 ID 順に。FIXED は検査済みの元の点列、AUTO・VIA はルーターが返した点列)、辺 ID → 配置できた辺ラベル (辺 ID 順)、整列済みの診断 (最後に `Diagnostics.sorted` を 1 回) を持つ。`hasErrors()` は診断から導く。ERROR が 1 件でもあれば `routes` と `labels` は空で、経路のないラベルや ERROR 時の経路は構築時に拒否する。
- **入口の形と diagram との接続点。** diagram は未実装なので、原本 (YAML) の形式を模倣した公開モデル (解決済みモデルの型) は増やさず、`LayoutInput` をそのまま含む形にした (指示で「決めて報告する」とされた点)。diagram が実装されたあとは、解決済みモデルから `BuildInput` を組み立てる変換を application に加える (工程 3 の「`LayoutInput` を作る」はこの変換に当たる)。入口の形と契約は変わらない。`layout.edges()` が FIXED 検査の明示方向の正本を兼ねる (`FixedGateInput.edgeSpecs` に同じリストを渡す)。`edgeLabels` のキーは入力の辺 ID でなければ構築時に拒否する。z・余白の欠落は補わない (配線計画が例外)。
- **停止条件 (ADR-0022 決定4)。** 工程ごとに診断を `Diagnostics` で変換して集め、ERROR が 1 件でもあれば次の工程を呼ばない。配置診断の ERROR なら配線計画・FIXED 検査・ルーター・辺ラベル配置を呼ばず (成功した要素だけで進まない)、`FixedGateResult.proceeds()` が `false` ならルーターを呼ばず (外部プロセスを起動しない)、配線の診断に ERROR があれば辺ラベル配置を呼ばない (辺失敗もグラフ全体の失敗も同じ)。WARNING だけなら次の工程へ進む。どの場所で止まっても診断は失われず、`routes` と `labels` は空である。
- **確定経路の統合と辺ラベル配置への渡し方。** 全辺の経路が確定したあとに、`FixedGateResult.routes()` と `RoutingExecutionResult.routes()` を辺 ID でまとめる (配置に成功した全辺を過不足なく。FIXED を探索結果の不足として扱わない。点列は変えない)。ラベル付きの辺 (AUTO・VIA・FIXED を区別しない) を `LayoutResult.edges()` の順 (辺 ID の辞書順) に 1 回ずつ、`EdgeLabelCondition.spec(edgeId, route)` で確定経路の点列と組み合わせた `EdgeLabelSpec` を `EdgeLabeler` に渡す。配置できた辺 (`label()` が非 null) だけが `labels` に入る (`EDGE_LABEL_NO_USABLE_SEGMENT` の警告で置けなかった辺は入らない)。
- **辺ラベル配置は `EdgeLabeler` を通して呼ぶ (指示で差し替え可能な境界を求められた点)。** `EdgeLabelPlacer` は final で状態を持たないため、1 メソッドのインターフェース `EdgeLabeler` を `BuildInput` の成分として受け取り、本番は `new EdgeLabelPlacer()::place` を渡す。ルーターと同じく入力レコードの成分にした (公開型は状態を持たない)。境界の実装が null を返したり別の辺 ID の結果を返したりすれば例外にする (図の内容の不成立は例外ではなく `EdgeLabelResult` の警告・不成立で返る)。
- **辺ラベルの不成立は ERROR にした (採択済みの ADR に規定がない。結果書に記録)。** `EdgeLabelWarning` (斜線、配置スペース不足、配置可能な線分なし) は WARNING のままで配置を続行する (ADR-0019 決定3)。`EdgeLabelResult.failure()` (`LayoutDiagnostic`。フォントが読めない、座標を表せない) は「配置できないので要素を結果から除く」ことを表すため、EDGE_LABEL_LAYOUT の ERROR にし、確定経路と辺ラベルを公開しない (ラベルの欠けた図を出力しない。ADR-0016 決定8)。不成立の辺があっても他の辺の配置は続け、検出できる診断をすべて集める。同じ `LayoutDiagnostic` 型でも図形配置の `fromLayout` (LAYOUT) とはメソッドを分けた。ADR-0022 決定4 の表に辺ラベル配置の不成立の行はなく、警告のみの場合 (続行) だけが決まっている。
- **経路の過不足は `IllegalStateException` (採択済みの ADR に規定がない。結果書に記録)。** 配線計画が辺を配線方式で分割し、各工程が成功時にグループの全辺の経路を返すので、配置に成功した辺の経路が欠けたり両方に現れたりすることはない。起きた場合は各工程の契約が壊れているので、呼び出し側の誤り (`IllegalArgumentException`) でも図の内容の不成立 (診断) でもなく `IllegalStateException` にした (黙って辺を欠いた経路を公開しない)。この分岐は試験できていない。
- **スレッド安全性・起動回数・期限 (14a の未決点)。** 公開型は状態を持たない (`BuildPipeline` はフィールドなし、`BuildInput`・`BuildResult`・`EdgeLabelCondition` は不変)。同時に使う `EdgeRouter` と `EdgeLabeler` の実装のスレッド安全性はその実装に従う (`EdgeLabelPlacer` は状態を持たない)。ルーターの呼び出しは空でない探索グループごとに 1 回 (最小辺 ID 順)、配置診断や FIXED 検査の ERROR があれば 0 回。辺ラベル配置はラベル付きの辺ごとに 1 回、配線の ERROR があれば 0 回。ビルド全体の期限は設けない (各呼び出しにはルーターの実装のプロセス期限が適用される)。

**共通例 P1・P2 (プロセスなし、`BuildPipelineTest` の偽のルーター)。** P1 に図形 X (親不明) と Y (寸法 0) を加えると、配置診断は `UNKNOWN_PARENT` [X]、`INVALID_SIZE` [Y] の ERROR 2 件で、ルーターも辺ラベル配置も 0 回、経路とラベルは空。P1 の flow-002 で接続元に `SOUTH` を明示すると `FIXED_DIRECTION_MISMATCH` [flow-002] (ERROR) と `FIXED_FORBIDDEN_AREA_INTRUSION` [flow-002, T] (WARNING) で止まり、ルーターは 0 回。flow-002 が注釈 N を横切り、flow-004 に `REVISIT` の警告を返し、flow-003 のラベルを終点側 10 px の線分に置くと、ルーター 2 回、辺ラベル配置 4 回 (flow-001〜004 の順)、整列後の診断は WARNING 4 件 (`FIXED_FORBIDDEN_AREA_INTRUSION` [flow-002, N]、`REVISIT` [flow-004]、`EDGE_LABEL_DIAGONAL_SEGMENT` [flow-002]、`EDGE_LABEL_INSUFFICIENT_SPACE` [flow-003]) で、経路 4 辺 (flow-002 は元の点列、ほかはルーターの経路と同じインスタンス) とラベル 4 辺を公開する。P2 で要求 1 が flow-004 だけ `NO_ROUTE`、要求 2 が `TIMEOUT` なら、整列後の診断は `TIMEOUT` [flow-003, flow-005]、`NO_ROUTE` [flow-004]、`REVISIT` [flow-001] で、辺ラベル配置は 0 回、経路とラベルは空。

**試験。** `BuildPipelineTest` 19 件 (プロセスを起動しない。図形配置は本物の `LayoutEngine`、配線は呼ばれた要求を記録する偽のルーター、辺ラベル配置は本物の `EdgeLabelPlacer` を包んで呼び出し回数・順序・点列を記録する境界)。受入試験の 3 項目 (図形 2 件の配置失敗で全配置診断を返し FIXED 検査・探索・辺ラベル配置を呼ばないことと FIXED エラー時の探索 0 回と警告のみでの続行、辺失敗とグラフ失敗の両方で辺ラベル配置 0 回と成功時に AUTO・VIA・FIXED のラベルを確定経路で計算すること、辺なし・FIXED のみ・ラベルなしの検査とラベルを長文にしても図形と配線要求が変わらないこと) に対応する。`DiagnosticsTest` に辺ラベル配置の変換の 3 件を加えた (28 件)。期待値は手計算。レビューで「整列せず収集順で返す」変異が既存の試験で検出されなかったため、収集順 (探索グループの順) と表示順 (targetIds の辞書順) が ROUTING 内で入れ替わる図で整列を確認する試験を 1 件加えた。変異スクリプトは使っていない (結果書 §6)。`mvn -f engine/pom.xml clean test -DexcludedGroups=integration` は 710 件、失敗 0、エラー 0、スキップ 0。`mvn -f engine/pom.xml clean verify` は 806 件、失敗 0、エラー 0、スキップ 0 (着手前 784 から +22 = `BuildPipelineTest` 19 + `DiagnosticsTest` 3。うち 96 件は実プロセスを起動する結合試験)。javadoc は 16 warnings (すべて validation の既存)。

### 実プロセス結合試験と設計書の同期 (15j、2027-01-02)

14–15 の実装 (14a、15a〜15i) を共通例 P1 で通し、後続の Scene 実装が受け取れる範囲を確認した。計画は `docs/plans/15j-integration.md`、結果は `docs/plans/15j-integration-result.md`。本番コードは変えていない (Javadoc の `PlacedLabel` の 1 箇所だけ。「application が障害物にするかどうかを別途判断する」という旧契約の文言を ADR-0019 決定1 に合わせた)。試験は `BuildPipelineIntegrationTest` (3 件) と `BuildPipelineReproducibilityTest` (1 件) を新設し (いずれも `@Tag("integration")`)、別 JVM で起動する `BuildPipelineReproducibilityProbe` (P1 の定義と記録用。試験ではない) を加えた。いずれも `application` パッケージ。

- **実座標 (共通例 P1)。** 図全体の座標系 (左上原点、右が +X、下が +Y)。矩形は [x, y, 幅, 高さ]。Pool P [200, 100, 400, 400] (コンテナ、z = −100、余白 40、4 辺とも通過可能)、注釈 N [480, 220, 60, 20] (z = −15、余白 8)、Task T [0, 200, 100, 60] と U [700, 200, 100, 60] (z = 0、余白 4)。T と U は P の左右外側、N は P の内部の T → U の直線 (y = 230) の上に置いた。flow-001 (AUTO、z = −10) は T.SOUTH (50, 260) → P.WEST (200, 300)、flow-002 (FIXED、−20) は T.NORTH (50, 200) → U.NORTH (750, 200) (折れ点 (50, 150)、(750, 150))、flow-003 (AUTO、−20) は T.EAST (100, 230) → U.WEST (700, 230)、flow-004 (VIA、−15) は同じ両端で必須点 (400, 230)。障害物は flow-001・flow-004 が {T, U}、flow-002・flow-003 が {N, T, U} (N は z が flow-004 と等しいので通過可能)。辺ラベル「承認」を flow-001・flow-002・flow-004 に置き、flow-003 はラベルなしにした。数値は試験用で、z と余白は出現ごとに明示した (型の既定値は未決)。
- **結果 (代表 1 回)。** `BuildPipeline.run` に `new LibavoidEdgeRouter()` (呼ばれた要求を記録する境界で包む) と `new EdgeLabelPlacer()::place` を渡すと、ルーターの呼び出しは 2 回 (要求の辺順 [flow-001, flow-004] → [flow-003]、`fixedRoutes` は空)、診断は 0 件。経路は flow-001 が (50, 260) → (50, 300) → (200, 300)、flow-002 が元の点列と同一、flow-003 が (100, 230) → (288, 230) → (288, 211.5) → (622, 211.5) → (622, 230) → (700, 230) (N の上を通る)、flow-004 が (100, 230) → (400, 230) → (700, 230) (必須点は頂点、再探索なし)。ラベルは 3 辺とも確定経路の線分そのものに置かれた (flow-001 は索引 1、領域 [113, 284, 24, 12]。flow-002 は索引 1、[388, 134, 24, 12]。flow-004 は索引 0、[238, 214, 24, 12]。行の開始点の x は手計算と一致)。斜線・不足の警告は出なかった。
- **保証対象と実測対象。** 端点 (接続点に一致)、最初と最後の線分の方向、禁止領域 (`RouteConstraints.check` と手計算の禁止領域矩形)、グループごとの障害物集合と `Node` の `obstacle`、必須点の順序、固定経路の不変、ラベルの選択線分・領域・行、診断の整列、`RoutingPlan` と `RoutingRequest` の同値、`routes()` のキー (配置済みの全辺) は保証として検査した。flow-003 の迂回の側と座標、別グループの辺の重なりは実測として記録するだけである (固定しない)。
- **逆順入力と別 JVM。** 図形・辺・コンテナのリストと、出現の z・余白、辺の z、辺ラベルの写像の順序をすべて逆にした `BuildInput` で、ルーターが受けた要求、`RoutingPlan`、`LayoutResult`、整列後の診断、`routes()`・`labels()` のキーの順序が同じこと (保証) に加えて、経路の点列 4 辺とラベル 3 辺も同じだった (実測)。別 JVM で `BuildPipelineReproducibilityProbe` を 2 回起動した出力と今の JVM の結果も同じで、Maven の外で直接起動した 4 回 (作業ディレクトリ engine 3 回、/tmp/opencode 1 回) も同じだった (md5 が一致)。`Map.copyOf` の列挙順が JVM ごとに変わっても結果が変わらないことを実際のプロセスで確かめた。
- **既知の制約 (仕様どおりで直さない)。** (1) flow-003 の迂回は N に密着せず、縦線が x = 288 と 622 にある (N のバッファ込み矩形は x ∈ [471.5, 548.5]。y = 211.5 は N の ELK 矩形の上端 216 からバッファ 4.5 離れた位置)。縦線の位置は libavoid の直交ルーターの選択で、engine は経路を後処理しない。品質評価は別タスク。(2) flow-003 と flow-004 は (100, 230) → (288, 230) で重なる。辺を他の辺の障害物にしない (ADR-0020 決定2) ので、別グループの辺どうしは回避しない (ADR-0021 決定1)。(3) P1 では診断 0 件で、WARNING の保持、FIXED のエラーでの停止、辺失敗・グラフ全体の失敗は実プロセスでは起こらない。これらは `BuildPipelineTest` の偽ルーター (共通例 P2) で確認している (上記「ビルドの入口と工程の接続 (15i)」)。失敗の注入を外部障害に依存させないためである。(4) プロセスの起動回数は application からは数えられない (`ElkLayoutInvoker` は `routing.libavoid` のパッケージ私有) ので、ルーターの呼び出し回数だけを数えた。
- **文書の同期 (手順 4)。** ADR-0018〜0023 と現行実装に合わせて現行説明を更新した。設計書は [エンジン設計の索引](../docs/design/engine/README.md) (「全体」の行の障害物の選別 `z >= 0` → 辺ごとの `shape.z > flow.z`。実プロセスの結合と停止条件の行を追加)、[概要](../docs/design/engine/overview.md) の `application`、[配置 (layout) の概要](../docs/design/engine/layout/overview.md) の 1.2 (ルーターの呼び出し以降は未実装 → 工程 3〜6 は実装済み) と 1.4 (SVG を出力しない判断)、[図形ラベルの計測と配置](../docs/design/engine/layout/labels.md) の「しないこと」と備考 (ラベルを障害物にするかどうかは application の検討事項 → ラベルは障害物にしない)、[辺ラベルの配置 (配線後)](../docs/design/engine/layout/edge-labels.md) の斜線の備考 (実配線で警告なし)、[配線 (routing) の概要](../docs/design/engine/routing/overview.md) の 1.2 (VIA の警告の行き先を validation と Scene (DEBUG カテゴリ) → ROUTING の WARNING の `BuildDiagnostic`) と 4.1 (事前診断の保持の例)、[必須通過点 (VIA) の配線](../docs/design/engine/routing/via.md) の「application は未実装」、[配線の入出力と公開契約](../docs/design/engine/routing/contract.md) の `UNSUPPORTED_CONSTRAINT` の行、[FIXED の配線前検査](../docs/design/engine/validation/fixed.md) の `toFixedRoute()` の位置付けと図全体の出力可否 (未決定 → ADR-0021・0022 で決定済み) と `FixedEnd` の組み立て、[application の概要](../docs/design/engine/application/overview.md) と [application 開発者向け](../docs/design/engine/application/developer-guide.md) の備考 (「結合は未実施」「結合試験で確認する」→ 確認済みと残る未確認)。本ガイドは §2 (application の行、VIA と FIXED の行)、§3 の mermaid 図 (確定経路の統合と辺ラベル配置を加え、工程ごとの停止を説明)、§6 (実装状況、表の `Node` の行、結合試験のクラス)、「Layout の設計と実装 (13、13e)」の未着手の案内、下記「未検証」を更新した。日付つきの節 (07〜15i の記録) と ADR 本体、`docs/plans/` の結果書は書き換えていない (旧契約は当時の記録として残る)。`.opencode/skills/pdk-engine-dev/SKILL.md` (33・43 行目: 初回 PoC のラベルを障害物にする例と `z >= 0`) と `.opencode/agents/developer.md` (21 行目: 図形は `z >= 0` を障害物とする) に残る旧規約は開発担当の管理下で、編集していない。
- **停止条件と試験名の対応。** 全工程の停止条件 (配置の ERROR で後続 0 回、FIXED の ERROR で探索 0 回、FIXED の侵入の WARNING で続行、グラフ全体の失敗で即時中断、辺失敗で最後まで実行、配線の ERROR で辺ラベル配置 0 回、辺ラベルの不成立で公開しない、辺ラベルの不足の WARNING で続行、FIXED のみで探索 0 回、辺なし、ラベルなし) を `BuildPipelineTest`、`RoutingExecutorTest`、`FixedGateTest` の試験名に対応付け、実プロセス (`BuildPipelineIntegrationTest`) で確認したものと偽ルーターで確認したものに分けた表は結果書の「停止条件と試験名の対応」にある。Scene 以降 (Scene 幾何検査、SVG 出力、ERROR 時の出力抑止、WARNING 時の継続) は後続の受入条件として分けた。

**試験。** `mvn -f engine/pom.xml clean verify` は 810 件、失敗 0、エラー 0、スキップ 0 (着手前 806 から +4 = `BuildPipelineIntegrationTest` 3 + `BuildPipelineReproducibilityTest` 1。うち 100 件は実プロセスを起動する結合試験)。`mvn -f engine/pom.xml clean test -Dgroups=integration` は 100 件、失敗 0、エラー 0、スキップ 0。`mvn -f engine/pom.xml javadoc:javadoc` (doclint=all) は 16 warnings (すべて validation の既存)。`git diff --check` は指摘なし。生成物 (`engine/target/`、`/tmp/libavoid-server*.exe`) はリポジトリに混入していない。

### 未検証

- 13e-2 のラベルで残る未検証。別 JDK・別 OS で同じ計測値になるか (試験は同一 JDK 内の別 JVM での一致だけを確認)。scene・render が SVG で同じ改行・位置を再現するか (フォントの埋め込み、`text-anchor`。render 未実装)。OS にフォントが 1 つもインストールされていない環境での `Font.createFont`。フォントサイズがおよそ 1e5 px を超えると Java2D の計測値が 0 に飽和する (例外にはならない。上限は設けていない)。`PlacedLabel.ink()` を `Obstacle` にした実図の配線は、ラベル (見出しを含む) を障害物にしないと決まった (ADR-0019 決定1) ので対象外になった。13-layout-design.md §7 のうち、別プロセスからの繰り返し生成による再現性 (ラベル単体では別 JVM で確認)、既存図 (v0.5.1 の生成画像) との比較、異常系と規模は未検証 (z の境界は「図形の z が −1 と 0」から ADR-0018 決定1 の `shape.z > flow.z` に変わり、辺と等しい z の図形が通過可能になることは配線計画の試験で確認した)。順序への非依存、局所編集と参照の独立性、診断の集約は layout 単体の試験で確認した (上記「Layout の設計と実装 (13、13e)」)。負の z の図形を接続先に指定した場合の扱いは、z にかかわらず接続できると決まった (ADR-0020 決定1。通過可否だけを `shape.z > flow.z` で別に決める)。実プロセスでの確認は 15c で行った (下記「通過可能な接続先の実装 (15c)」)。layout は z を受け取らず、配置済みなら図形・コンテナのどちらも辺の両端に解決する (15a)。layout の出力を routing の要求に組み立てる実プロセスでの結合は 15j で行った (下記「実プロセス結合試験と設計書の同期 (15j)」)。
- 15d の辺ラベルで残る未検証。実配線 (ELK・libavoid) の出力を辺ラベル配置に渡したとき、水平・垂直の線分が座標の完全一致で分類されるか (1e-6 未満の誤差が残ると斜線の警告が出る。配置位置は水平・垂直と同じ)。実プロセスの経路での選択線分・間隔・不足の警告の見え方、斜線でラベルと配線が重なる実例、折り返した行の端が折れ点の先の線分に重なる実例 (Scene 幾何検査との連携は後続)。application からの呼び出し (確定経路の点列を AUTO・VIA の `Polyline` と FIXED の点列から組む処理、警告を `BuildDiagnostic` に変換する処理) はビルドの入口で実装した (下記「ビルドの入口と工程の接続 (15i)」。プロセスなしの試験で確認)。折返し幅と配置パターンを registry・diagram からどう供給するか (ADR-0017 決定1 の「自動折り返しの有無」との対応) は registry の設計。採用案 4 点 (折返し幅、斜線、退化線分、両端余白と不足判定) の ADR への記録は開発担当の判断 (結果書の引継ぎ事項)。
- 15e の共通診断型で残る未検証。変換と整列は単体で試験しただけで、実プロセスの配線結果から得た診断を整列した見え方、cli での文字列・JSON 出力は未確認 (cli は未着手)。複数の工程の診断を併せて整列することはビルドの入口の試験で確認した (下記「ビルドの入口と工程の接続 (15i)」)。辺ラベル配置の診断 (`EdgeLabelWarning`、`EdgeLabelResult.failure()`) の `BuildDiagnostic` への変換はビルドの入口で実装した (`failure()` は `fromEdgeLabelFailure` で EDGE_LABEL_LAYOUT の ERROR にし、図形配置の `fromLayout` で変換しない)。`BuildDiagnostic` は図 ID と対象の端を持たない (ADR-0023 決定1 の成分)。cli が図 ID を出力するときはビルドの入力から取る。変更する場合は ADR-0023 決定1 の改訂。
- 15f の配線計画で残る未検証。計画はプロセスなしの試験で確認し、`RoutingPlanner` が組んだ `RoutingRequest` を `LibavoidEdgeRouter` に渡す結合は共通例 P1 の実座標で確認した (下記「実プロセス結合試験と設計書の同期 (15j)」。失敗の注入は偽ルーター。`FixedGroup` から `FixedRouteValidator.Request` を組んで検査する処理は FIXED 検査のゲートで実装し、プロセスなしの試験で確認した。下記「FIXED を検査し、エラー時は配線前に停止する (15g)」。グループを順に実行して失敗を集約する処理はグループ実行で実装し、偽のルーターで確認した。下記「グループ実行と結果・失敗の集約 (15h)」)。解決済みモデル (registry の型既定 → 出現上書き) から「出現 ID → z」「出現 ID → 余白」「辺 ID → z」を組み立てる処理と、余白の型の既定値は未決 (diagram・registry は未着手。試験では 4 を仮置き)。z・余白の欠落を例外にしたことと、端点にならない通過可能な出現も `nodes` に入れたことは採択済みの ADR に規定がなく、結果書に記録した。辞書順は `String.compareTo` で、日本語の ID を含む図での見え方は未確認。実図の規模でのグループ数 (相異なる障害物集合の数) と、それに応じた外部プロセスの起動回数は未測定。
- 15g の FIXED 検査のゲートで残る未検証。ゲートはプロセスなしの試験だけで確認した。ゲートで止まったときに外部プロセスの起動回数が 0 であること (結果を見て探索を呼ばない制御) と、FIXED の経路 (`FixedGateResult.routes()`) と AUTO・VIA の経路 (`RoutingExecutionResult.routes()`) を辺 ID でまとめる結合と、ゲートの診断を他工程の診断と併せて整列した見え方は、ビルドの入口で実装しプロセスなしの試験で確認した (下記「ビルドの入口と工程の接続 (15i)」)。実プロセス (共通例 P1。下記「実プロセス結合試験と設計書の同期 (15j)」) では FIXED の診断は 0 件で通過したので、ゲートが閉じたときの実プロセスでの起動回数 0 は確認できていない (P1 には FIXED のエラーがない。偽ルーターの `BuildPipelineTest` に頼る)。実図での見え方は未確認。明示方向の有無は layout へ渡した `EdgeSpec` の `sourceSide` / `targetSide` が null かで判別しており、diagram が解決済みモデルから `EdgeSpec` を作るときに利用者の明示を side として渡す必要がある (diagram は未着手)。`FIXED_ROUTE_ENDPOINT_MISMATCH` はゲートからは発生しない (経路を接続点から組むため)。`FixedGateInput` の `edgeSpecs` を `List<EdgeSpec>` にした判断 (対応付けを配線計画の入力に加えなかったこと) は採択済みの ADR に規定がなく、結果書に記録した。
- 15h の配線グループの実行で残る未検証。グループ実行は偽の `EdgeRouter` だけで確認した。`LibavoidEdgeRouter` を `RoutingExecutor` に渡す結合 (共通例 P1 の 1組目・2組目を順に配線し、結果を `routes` として受け取ること。ルーターの呼び出し 2 回がグループ数と一致すること) は実座標の共通例 P1 で確認した (下記「実プロセス結合試験と設計書の同期 (15j)」。グラフ全体の失敗と辺失敗は実プロセスでは起こしておらず、失敗の注入は偽ルーター)。`RoutingExecutionResult.routes()` と `FixedGateResult.routes()` を辺 ID でまとめる結合と配線の診断を FIXED 検査や図形配置の診断と併せて整列した見え方はビルドの入口で確認した (下記「ビルドの入口と工程の接続 (15i)」)。実図での見え方、実図の規模での呼び出し回数は未測定。ルーターの応答の契約違反を例外にしたこと (返却順は要求しない)、`aborted` を独立した成分にしたこと、収集順を要求の辺の順に固定したこと、全体の期限を設けないことは採択済みの ADR に規定がなく、結果書に記録した。`RoutingExecutor` がルーターの例外をそのまま伝えることは試験で確認したが、`LibavoidEdgeRouter` が例外を投げる状況 (ELK の初期化失敗など) での実際の挙動は未確認。
- 15i のビルドの入口で残る未検証。入口はプロセスなしの試験だけで確認した (図形配置は本物、配線は偽のルーター、辺ラベル配置は本物を包む境界)。`LibavoidEdgeRouter` と `EdgeLabelPlacer` を `BuildInput` に渡して解決済み相当の入力 (共通例 P1) から Scene 直前まで通す結合は実プロセスで確認した (4 辺・3 ラベル・診断 0 件。下記「実プロセス結合試験と設計書の同期 (15j)」)。原本 (diagram) からの入力、実プロセスでの起動回数が 0 になる図 (配置診断や FIXED の ERROR。P1 では起きない)、実プロセスの経路を辺ラベル配置に渡したときの警告 (斜線・不足) の見え方 (P1 では警告 0 件) は未確認。経路の過不足の分岐 (`IllegalStateException`) は配線計画と各工程の契約からは起こらず、試験できていない。`BuildInput` を diagram の解決済みモデルから組み立てる処理、余白と折返し幅と配置パターンの供給元 (型の既定値) は未実施・未決 (試験では余白 4 を仮置き)。入口の形 (`LayoutInput` を含むこと)、辺ラベル配置を `EdgeLabeler` で差し替える境界にしたこと、`labels` は配置できた辺だけを持つこと、経路の過不足を `IllegalStateException` にしたこと、辺ラベルの不成立を ERROR にしたことは採択済みの ADR に規定がなく、結果書に記録した。変異スクリプト (本番コードを文字列で書き換える確認) は中断時に復元が残るため以後使わない (結果書 §6)。
- macOS / Windows での起動。実行ファイルの欠落、起動失敗、異常終了の実プロセスでの再現 (分類規則は単体試験で固定済み)。
- `shapeBufferDistance = 0` を `LibavoidEdgeRouter` 経由で渡したときの `RoutingFailureKind`。分類規則からは `ABNORMAL_EXIT` が期待できるが、起こしていない。A-12 の入力 (注釈あり 1 辺) で 2 回再現しただけで、他の入力・OS では確認していない。
- G (0.5) より小さい距離で禁止領域の境界に近づく経路 (nudge など) が実図で出るか。0.5 未満のバッファの挙動。
- 小数の寸法による小数の隙間 (06 C-04、帯 [0.5, 1)) が実図で出るか。layout の文字計測の結果しだい。
- 帯 (b ≤ 隙間 < 2b) が同一ポート、複数辺、クラスターを含む入力でも同じ規則で起きるか。2 図形の行列 (B-04 の 32 通り、C-02 の 80 通り、C-04 の 14 通り) と、上の追加計測 (Node 余白 20 で帯が重なっても直線が返った) だけで一般化しない。
- 余白が図形ごとに違う図での libavoid の経路。上の追加計測 (余白 4 のノード + 余白 20 の図形 1 つ) だけ。
- 同一ポートから複数辺 + 余白、端点にならない true の図形 (注釈など) を加えた実図。同一ポート 2 辺は余白 0 での測定。
- 余白 0 (バッファ 0.5) で実図を描いたときの見た目。線がノードの境界から 0.5px を通る。
- 診断の表示層 (cli) と Scene。FIXED の検査の診断は `Diagnostic.display()` の文面を試験の呼び出し側で確認しただけで、実画面への表示は未接続 (上記「固定経路の検査 (08)」)。図全体の出力可否は決定済みで (配線失敗や各工程の ERROR が 1 件でもあれば SVG を出力しない。ADR-0021 決定2、ADR-0022 決定4)、ビルドの入口が ERROR のとき経路とラベルを公開しないことで実装している (下記「ビルドの入口と工程の接続 (15i)」)。SVG 出力そのものの抑止と WARNING 時の継続は render が未実装のため未確認。
- 余白の重なりの配置時診断 (ADR-0006 決定8 の表を期待値にする)。diagram の RoutingSpec から `FixedEnd` を作る処理 (明示の有無、layout が最初と最後の変位から向きを決める処理) は application が未実装だったが、`EdgeSpec` から `FixedEnd` を作る処理 (明示の有無は `sourceSide` / `targetSide` が null か) は FIXED 検査のゲートで実装した (上記「FIXED を検査し、エラー時は配線前に停止する (15g)」)。diagram が RoutingSpec から `EdgeSpec` を作る処理は未着手。08a で `FixedEnd` は明示方向と解決済みの辺が違っても拒否しなくなったので、角の接続点では layout の解決結果と利用者の明示をそのまま渡せる (検査が不整合を返す)。GeometryValidator は未着手。SemanticValidator は作らない (ADR-0016 決定8)。
- `COLLINEARITY_TOLERANCE` (1e-9) がツール生成の小数座標で適切か。08a で座標差の誤差伝播に基づく方式と比較した (上記「同一直線判定の比較」)。現行は変位 < ulp(座標) / 1e-9 (≈ 座標 × 1〜2e-7) の短い区間があると丸め誤差を折れと誤る。座標 1e7 では変位 2 px 程度から、通常の座標 (始点 X = 9000) では 1e-4 px 程度の区間で WARNING になることをレビューで確認した。2e-9 px 程度の意図的なずれは比較版だけが折れとして検出する。採否は未判断で、layout が小数座標を自動生成する状況 (そのような短い区間が実図に出るか) と、実図でツールから 1e-9 rad 以下のずれが出るかを見てから決める。
- 実プロセスが自己ループ (同じポートに戻る辺、同じノードの別ポートに戻る辺) に返す経路。同じポート (同じ接続点) に戻る辺は 15c で実プロセスで確認した (2 点未満の経路で返り、グラフ全体の `PROTOCOL_ERROR` になる。true の図形も false の図形も同じ。上記「通過可能な接続先の実装 (15c)」)。同じノードの別々のポートに戻る辺は配線できる (同試験)。帯の中で折れ返す経路や長さ 0 の点列が返るかは模擬応答だけで、実プロセスでは確認していない (上記「出口規則の訂正」)。
- VIA と余白 (経由点が帯の中にある場合)。09 では A の余白 4 の帯の中の直進 (V07 (102,110)) と、帯の中で折れが必要な点 (V07 (102,112)、再検証で拒否) だけを測り、12 で本番 API でも同じ結果を確認した (上記「VIA の実装 (12)」)。仮想要素に余白を付けた場合 (B が変わる) は未実施。仮想要素の余白は未決定。
- 5×5・10×10 以外の規模、別マシン・別ビルド間の再現性 (ADR-0005 から引き継ぎ)。
- Maven Wrapper の要否。
- VIA のダミーノード変換の可否。09 で調査し (上記「VIA の実現性の調査 (09)」)、09a で適用範囲を検証した (上記「VIA の適用範囲の検証 (09a)」)。幅・高さ 0 は異常終了、正寸法は中心を通らず、退化した線 + 対向ピンは四方向・混在・3 点以上で成立。残る未検証 (macOS / Windows 版での 0 サイズの挙動、ポートなしの辺、線の高さ、必須点での折れの表現、図形の小数座標が 6 桁を超える場合) は `docs/plans/09a-via-review.md` §11。主軸規則 → 全探索の 2 段の選択の費用は ADR-0012 で再探索 (並列ラウンド、起動数上限 16) として決めた (上記「VIA の設計 (11)」)。
- 09b の試作の修正で残った未検証。ルーター `LibavoidEdgeRouter` の返却順そのものの逆転 (現行は入力順に組み立て、偽のサーバーでは変えられない。結果の順序への非依存は入力順を変えた試験で代替)。斜線どうしの交点の座標は表示値。グラフ全体の失敗の理由への内部 ID の混入は 12 で構造化して解消した (ADR-0011 決定7。上記「VIA の実装 (12)」)。記録は `docs/plans/09b-via-review.md` §7。
- 10 の ID 方針で残った未検証。ELK が `identifier` を server に送らないことは ELK 0.12.2 のバイトコードから読んだ事実で、仕様として保証されたものではない (版を上げたら再確認)。P1・P2・P6 は Linux 版の server で 1 回ずつ。配線結果の点列が入力順を変えても一致するか (内部 ID の対応表は入力順非依存だが、libavoid の経路は辺の追加順に依存し得る)。ルーターの失敗の構造化と復元は設計だけで実装・実測は未着手。NBSP・ZWSP のみの ID と前後空白付きの ID を拒否するか、利用者向け ID の自動採番の方式 (層ごとの責務で分ける)、公開 API に構造化した失敗を加えるか、SVG の `id` 属性の一意性 (render 未実装) は未決定 (`docs/adr/0011-id-policy.md`「未決定・検証事項」、`docs/plans/10-id-policy-review.md` §8)。
- 09c の端点参照の検証で残った未検証。水平だけの V12x セットは VIA が先頭 8 本 (E0〜E7) に固まるため、そのセットだけでは AUTO を挟む混在を検証していない (縦横混在のセットと B06〜B08・C01〜C07 で検証)。C01〜C09 を修正前のコードで実行していない (修正前の値は再現試験による)。`EndpointProblem` の 3 分類は本番 `EndpointValidator` の理由の種類に依存し、本番の理由が増えた場合は合わせる必要がある。本番で決める事項 (端点の不成立と起動前検査の診断の優先順位、3 分類を公開する種別にするか、VIA の `INVALID_ENDPOINT` を `RouteResult.Failed` に統一するか) は ADR-0012 で決めた (端点を優先、3 分類は理由の文言で区別し `RouteFailureKind` には加えない、VIA の `INVALID_ENDPOINT` は `RouteResult.Failed` に統一。上記「VIA の設計 (11)」)。記録は `docs/plans/09c-via-review.md` §7。
- server のテキスト出力の有効数字 6 桁により、平行移動後に 6 桁で表せない小数座標のポートは AUTO でも端点がずれて `UNSATISFIABLE_CONSTRAINT` になる (09 の V08、09a の §5 で確認。原座標 0.001 や 250.125 は 0.005 ずれる)。保てる刻みは原座標 −900 〜 0 で 0.001、0 〜 9000 で 0.01、9000 〜 99000 で 0.1、99000 〜 999000 で 1、999000 以上は 10 刻みでさらに 10 倍ずつ粗くなる (上記「VIA の設計 (11)」の「座標」)。VIA の必須点は配線前に拒否することを ADR-0012 で決めた (上記「VIA の設計 (11)」)。AUTO の端点への起動前判定と layout が生成する座標の桁数の規則は未決定 (layout の座標仕様と ELK の本採用を決めるとき)。server が書く文字列そのものは観測していない (模擬と読み取り値の一致による推定)。
- 11 の VIA 設計で残った未検証。再探索の上限 16 と列挙順の妥当性は一時試験の入力 (1 辺 4 入力、2 辺 1 入力、混在 1 入力) と脚本化した追跡 (S1〜S6、第 3 回で R1〜R5) だけによる (実図で自己重複の出る入力の数、「候補なし」「上限到達」になる実入力、保護辺の退行 (VIA の保護辺が再探索中に自己重複を出すこと、R3)、再探索対象が自己重複以外の理由で失敗する実入力 (R1)、並列ラウンドが貪欲であることと列挙順の偏り (n ≥ 5 で先頭の点の方向が 16 起動で変わらない) の影響は未確認。12 の P08 は模擬で代替)。再検証違反が方向に依存する入力は端点と一致する必須点のほかに把握していない。座標の前提 (ELK が `Double.toString` で座標を書く、server がピン位置を倍精度で計算して 6 桁で出す) は `javap` とソースと実測によるもので、server が書く文字列そのものは観測していない (版を上げたら再確認)。水平線・垂直線の実測は 30 点、机上の走査は 12,578 点で、全組ではない。必須点がポートと同じ X/Y にないとき仮想要素のバッファ (0.5) の外周を回る 0.5px 単位の折れの見た目は未確認。警告の `DiagnosticCode` との対応と Scene の DEBUG 表示は validation・scene の実装時。`readRoute` のセクション数の検査 (重複した応答) は実プロセスで再現する手段がない (模擬のみ)。AUTO 端点への起動前判定は導入しなかった (`docs/adr/0012-via-routing.md`「未決定・検証事項」、`docs/plans/11-via-design-review.md` §9)。第 3 回の改訂 (`docs/adr/0013-via-routing.md`) で決まった前進・分類・退行・診断は 12 で実装した。退行・候補なし・上限到達は脚本化した模擬 (`LibavoidEdgeRouterViaTest`) だけで、実プロセスでの再現は未確認 (上記「VIA の実装 (12)」、`docs/plans/12-via-review.md` §8)。
- 通過可能な図形 (`obstacle` が false の `Node`) の探索用の表現は実装した (下記「通過可能な接続先の実装 (15c)」)。残る未検証は、接続点の仮想要素の近くの迂回を測った条件が Pool の EAST 辺の縦線 1 種 (バッファ 0.5 と 4.5) であること (横線の仮想要素、同じ Pool に多数の接続点がある実図、仮想要素どうしが近接する場合)、仮想要素を介した経路の見た目 (0.5px の段差)、別 OS の server での追試。
- 配線後の座標丸めによる制約違反。
- プロセス再利用時の非再現性の原因。スパイクではプール再利用で 10×10 が 10 回中 10 種類になったが、現行のアダプターでプール破棄を無効にしても再現しなかった (「再現性」参照)。測定条件の違いと原因は特定できていない。10×10 の新規プロセスでの反復は結合試験で固定済み。7×7 の新規プロセスでの反復は未測定、その他の規模と別マシン・別ビルド間の一致は未検証 (ADR-0005)。
- ルートの親がある場合の ELK の挙動 (`transformHierarchicalParent` が書く周囲の矩形)。アダプターは親なしのルートだけを使う。
- ELK 0.12.2 の pom ヘッダ `EPL-2.0 OR GPL-3.0-or-later` の配布条件。
