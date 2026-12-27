# process-diagram-kit エンジン開発ガイド

配置先は `engine/README.md`。Java 21を基準に、Mavenの単一モジュール内で責務を分ける。以下はADR-0001と、その配線・描画の一部を改訂したADR-0002を実装へ落とし込むための設計案。クラス名と内部APIは例であり、すべてを初回に作る必要はない。

## 1. 最初に見る場所

| engine/ からの相対パス | 内容 |
|---|---|
| `pom.xml` | Javaのリリース指定、依存版、ビルド、単体・結合試験の設定。ネイティブ実行ファイルの入手方法は別途記録する。 |
| `src/main/java/io/github/tsuyoshioiwa/pdk/` | 本番コードのルート。ルートパッケージは `io.github.tsuyoshioiwa.pdk`。 |
| `src/main/resources/` | JARに同梱する既定テーマなどの読み取り専用資源。利用者の台帳・図・生成物は混在させない。 |
| `src/test/java/io/github/tsuyoshioiwa/pdk/` | 本番コードのパッケージに対応したJUnitテスト。プロセス起動を伴う結合試験を区別する。 |
| `src/test/resources/` | 小さな入力例、期待する接続や座標、異常系データ。利用者の作業ファイルに依存させない。 |
| `target/` | Mavenの生成物、試験結果、試験用SVG。削除後に再作成できるものを置く。 |
| `README.md` | 開発の入口。実装の進行に合わせ、実行条件・コマンド・確認済み環境を更新する。 |

リポジトリ直下の `examples/` は人が読める利用例、`templates/` は作図のひな型、`schemas/` は外部入力の仕様を置く候補。既存の `lib/`、`scripts/`、`fonts/` は旧図の参照元でもある。必要な資源を新エンジンで使う場合は正本と同梱方法を決め、手作業で複製しない。

## 2. パッケージの責務

### 利用者の操作を受け付ける

| パッケージ | 担当する判断 | 型の例 |
|---|---|---|
| `cli` | コマンド名、引数、出力形式、標準出力と標準エラー、終了コード。処理結果を人間向けの文面やJSONに変換する。 | BuildCommand、CheckCommand |
| `application` | 図をビルドする、検査だけ行う、利用箇所を調べる、といった一連の処理。検証で停止する条件や出力先への保存を管理する。 | BuildDiagram、CheckDiagram、BuildResult |

CLI以外からも同じ処理を呼べるよう、applicationは終了コードやSystem.exitに依存しない。初期のファイル読込・YAML/JSON変換は `application.io` に集め、業務モデルへ変換する。ここは内部サブパッケージの候補で、独立モジュールは不要。

### 業務と図の指定を管理する

| パッケージ | 担当する判断 | 型の例 |
|---|---|---|
| `registry` | 台帳上にどの要素があるか。定義ID、名称、種類、親参照を管理し、IDから定義を引く。 | ComponentRegistry、TaskDefinition |
| `process` | 誰がどの作業をどんな順序で行うか。プロセス内の出現、分岐、再試行、通知の発行・受信を表す。 | ProcessModel、TaskOccurrence、SequenceFlow、NotificationFlow |
| `diagram` | どのプロセスをどの図でどう見せたいか。表示対象、レーンの並び、指定座標・サイズ、エッジごとの配線方式 (AUTO / VIA / FIXED) と点列、任意の接続方向を保持する。 | DiagramSpec、NodeSpec、EdgeSpec、RoutingSpec |

同じ台帳定義 `TSK-001017` を `first` と `retry` の2箇所で参照できる。名称変更はregistry、再試行条件の変更はprocess、詳細図だけの位置変更はdiagramが担当する。単に処理を繰り返す場合は、同じ出現に戻る線でも表現できる。

担当者の所属や通知先は業務上の意味を持つ。表示上のLaneを並べ替えても、担当者や通知先は変わらない。意味を変える編集はProcessの変更として扱う。

エッジの指定は配線方式、点列、接続方向の3つに分ける (ADR-0002 決定1・6・9)。配線方式は、全経路を自動配線する AUTO、必須通過点を指定してその間を自動配線する VIA、全折れ点を指定する FIXED である。点列は VIA なら必須通過点、FIXED なら全折れ点で、AUTO は持たない。接続方向は任意指定で、未指定なら layout が決める。FIXED では、向きを明示すれば固定経路との整合性を validation が検査し、未指定なら layout が固定経路の最初と最後の線分から向きを決める。明示した指定同士が矛盾しても自動修正せず、診断として返す。ADR-0001 決定3の「手動経由点」は、FIXED の全折れ点と VIA の必須通過点をまとめた表現だった。

### 座標と経路を求める

| パッケージ | 担当する判断 | 型の例 |
|---|---|---|
| `geometry` | 点、矩形、線分、折れ線、座標変換、交差・距離・包含を計算する。BPMNやエラーの重要度は知らない。 | Point、Rect、Polyline、Intersections |
| `layout` | 文字計測、改行、タスク寸法、Pool・Laneの整列、ラベル領域、接続点を確定する。指定があれば尊重し、未指定の値を補う。 | TextMeasurer、NodeLayout、PlacedDiagram |
| `routing` | グラフ単位で自動配線 (AUTO) するエッジの経路を求める。入力は向き付きで確定した接続点、通過禁止の障害物、極力回避する固定経路。失敗はグラフ全体 (処理自体が完了しない) とエッジ単位 (線ID、種別、理由) に分けて返す。FIXED の経路は回避対象としてだけ受け取り、VIA は未対応。 | `EdgeRouter` (`RoutingResult route(RoutingRequest)`)、`RoutingRequest`、`RouteRequest`、`Endpoint`、`Obstacle`、`FixedRoute`、`RoutingResult`、`RouteResult` |

初期は左上原点、右が正のX、下が正のY、単位は図内のpxとする。レーン相対座標を使う場合、layoutがgeometryの変換を使って図全体の座標に揃える。routingは親コンテナをたどって再加算しない。

ラベルは文字列の送り幅とベースライン基準の描画領域を区別する。layoutが描画領域を計測し、routingに渡す禁止領域では余白を一度だけ加える。Pool・Lane全体を障害物にすると内部の配線ができないため、見出し等を個別に扱う。routing は自動配線の対象 (`edges`) と回避対象 (`fixedRoutes`) を分けて受け取る。障害物 (`Obstacle`) は原則通過禁止の硬い制約で、固定経路 (`FixedRoute`) は重複や交差を極力避ける対象で、交差まで禁じない (ADR-0002 決定4)。固定経路を細い矩形の障害物にすると配線不能になり得るため、配線エンジンへの変換はアダプターが担う。

配線方式ごとの処理は application が振り分ける (ADR-0002 決定10)。routing は AUTO だけを受け持つ。

| 方式 | diagram の点列 | applicationの処理 | 自動配線との関係 |
|---|---|---|---|
| AUTO | なし (接続方向は任意) | 解決済みの接続点 (座標と向き) を渡す | `edges` に含める |
| VIA | 必須通過点 | 初期は `UNSUPPORTED_CONSTRAINT` を記録し、他のAUTOの処理を続ける | 対応後は必須通過点をハード制約とする |
| FIXED | 全折れ点 | 固定経路を検査し、変更せずSceneへ渡す | `fixedRoutes` に含め、`edges` から除く |

VIA は routing を呼ぶ前に application が未対応と判定する。`RouteRequest` は経由点を持たないため、routing は AUTO と VIA を区別できない。FIXED の検査は validation、Scene への渡し方は application が担い、routing は固定経路を変更しない。

### 結果を描画し、問題を説明する

| パッケージ | 担当する判断 | 型の例 |
|---|---|---|
| `scene` | 配置と配線の結果を矩形・円・文字・アイコン・折れ線へ組み立てる。描画順、スタイル、元の出現IDや線IDを保持する。 | Scene、SceneBuilder、TextRun、PathElement |
| `render` | SceneをSVGなどの形式に変換する。XMLエスケープ、viewBox、出力形式に固有の属性を処理する。 | SvgRenderer |
| `validation` | 未解決参照、フロー規則、はみ出し、線と文字の交差を判定する。図ID、要素ID、検査コード、重大度、原因を返す。 | SemanticValidator、GeometryValidator、Diagnostic |

描画順は scene が Category、Position、Layer、ID の順で確定する (ADR-0002 決定7)。Category は要素の種類から決まり変更できない。diagram が指定できるのはカテゴリ内の相対位置 (Position) だけで、カテゴリ間の描画順は変えられない。Layer は種別ごとの既定順で、破線・実線などのスタイルでは決めない。render は確定した描画順を変更せず、validation は描画順にかかわらず重なりや交差を検査する。描画順は配置と配線による重なり解消の代替にしない。

Sceneの文字列・改行・座標をrenderが変更すると、検査済みの矩形と実際の描画位置がずれる。文字が収まらない場合はlayoutの計測条件とrenderのフォント指定を比較する。検査結果の文面やJSONへの整形はcliで行う。

## 3. 処理順と依存方向

以下はデータの流れ。各パッケージが次の処理を直接起動する必要はない。applicationが順序を制御する。

```mermaid
flowchart TD
  A["台帳と業務フロー"] --> B["参照解決と業務検査"]
  B --> C["配置と文字領域の確定"]
  D["図ごとの表示指定"] --> C
  C --> E["配線方式の振り分け"]
  E -->|FIXED| F["固定経路の検査"]
  E -->|AUTO| G["自動配線"]
  E -->|VIA| N["未対応の診断として記録"]
  F -->|回避対象| G
  G --> H["配線結果の検査"]
  F --> I["Sceneの組み立て"]
  H --> I
  I --> J["幾何検査"]
  J --> K["出力可否を判断"]
  N --> K
  K --> L["SVG出力"]
  K --> M["診断結果"]
```

検査は段階ごとに目的が異なる。FIXED は配線の前に検査を済ませ、変更せず Scene へ渡す (ADR-0002 決定1・10)。

| 検査段階 | 確認すること |
|---|---|
| 業務検査 | 未解決参照、業務上の接続可否 |
| 配線前検査 | FIXED の固定経路の形式、明示した接続方向との整合性 (ADR-0002 決定9) |
| 配線結果検査 | 始点・終点が接続点と一致すること、禁止領域 (`Obstacle`) の内部を通らないこと |
| Scene幾何検査 | ラベルとの交差、重なり、はみ出し |

返却経路が硬い障害物を侵していればエッジ単位の失敗 (`UNSATISFIABLE_CONSTRAINT`) にする方針であり、接続元・接続先との接触を許容するかは validation が判断する。いずれも PoC で確定する。

- registry・processは、座標、SVG、CLI、外部レイアウトエンジンを参照しない。入力の参照解決はapplicationが調整する。
- geometryからlayout・routing・validationを呼ばない。例えば「線分が矩形境界に触れた」はgeometry、「自分の接続点なら許容する」はvalidationに置く。
- layoutとroutingは互いを呼び返さない。配線不能なら結果をapplicationに返し、固定座標を無断で変更しない。固定経路 (FIXED) は配線を通さず、他の辺の回避対象としてだけ routing へ渡し、検査を経て Scene へ渡す。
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

- 始点 (100,110)、終点 (400,110)。ラベル矩形は左上 (190,94)、幅120、高さ32。余白4を含む禁止領域はXが186〜314、Yが90〜130。
- 直線を与えると禁止領域への侵入を検出できる。迂回経路は向きにかかわらず、端点とノードが不変、全区間が水平または垂直、禁止領域の内部を通らなければ合格とする。
- 実際の配線プロセスを起動する結合試験と、経路を直接与える幾何の単体試験を区別する。外部プロセスが起動しなかった場合は結合試験を未検証とする。
- Maven設定後はリポジトリルートで `mvn -f engine/pom.xml verify` を実行する。結合試験が対象に含まれたか、試験レポートで件数とスキップを確認する。

設計判断は `docs/adr/0001-java-diagram-engine.md` と改訂の `docs/adr/0002-java-diagram-engine.md`、`docs/adr/0003-java-diagram-engine.md`、`docs/adr/0004-java-diagram-engine.md`、`docs/adr/0005-java-diagram-engine.md`、開発手順は `.opencode/skills/pdk-engine-dev/SKILL.md` を参照する。パスはリポジトリルート基準。


## 6. 現在の実装状況 (2026-12-27)

フェーズ1 (geometry / routing) の配線を実装し、固定ノード間の直交配線を ELK Libavoid で通した段階。返却経路の検証まで含めて試験している。配線以外のパッケージ (layout、scene、render、validation、diagram、registry、process、application、cli) は未着手。計画は `docs/plans/poc-phase1-libavoid-routing.md`、実測に基づく判断は `docs/adr/0003-java-diagram-engine.md` (端点の補正は `docs/adr/0004-java-diagram-engine.md`、再現性の検証範囲の訂正は `docs/adr/0005-java-diagram-engine.md`)。

- Maven 座標は groupId `io.github.tsuyoshioiwa`、artifactId `pdk-engine`、version `0.1.0-SNAPSHOT`。ルートパッケージは `io.github.tsuyoshioiwa.pdk`。
- 作成済みのクラスは次のとおり。ADR-0001 の開発順序に従い、他のパッケージは必要になった段階で追加する (空ディレクトリは Git に現れない)。

| パッケージ | クラス | 状況 |
|---|---|---|
| `geometry` | `Point`、`Rect`、`Polyline`、`Side`、`Segment`、`Intersections` | 座標値の検証、`right()` / `bottom()` / `expand()` / `contains()`、`isOrthogonal()`、`segments()`。`Intersections.crossesInterior` は線分 (または折れ線) が矩形の内部を通るかだけを判定し、境界に触れるだけなら交差としない |
| `routing` | `EdgeRouter`、`RoutingRequest`、`RoutingResult`、`RouteRequest`、`RouteResult`、`Endpoint`、`Obstacle`、`FixedRoute`、`EdgeId`、`NodeId`、`RouteFailureKind`、`RoutingFailureKind` | 入出力の型を実装。`EdgeRouter` は `RoutingResult route(RoutingRequest)`。結果は sealed interface (`RoutingResult.Completed` / `Failed`、`RouteResult.Routed` / `Failed`) |
| `routing.libavoid` | `LibavoidEdgeRouter` | 実装済み。公開クラス。`AutoCloseable`。`new LibavoidEdgeRouter()` で既定 (プロセス期限 10 秒)、`withProcessTimeout(Duration)` で期限を変える |
| `routing.libavoid` | `ElkGraphMapper`、`ElkLayoutInvoker`、`EndpointValidator`、`RouteValidator`、`LibavoidFailureClassifier` | パッケージ私有。ELK 固有の型 (`ElkNode`、`ElkPort`、`ElkEdge`、`KVectorChain`) はここに閉じる |

### 実装済みの動作

- 配線の内部モデル (ADR-0002)。配線方式は AUTO / VIA / FIXED の3つで、初期実装は AUTO と FIXED のみ。配線はグラフ単位で依頼し (`RoutingRequest`)、失敗はグラフ全体 (`RoutingFailureKind`: `EXECUTABLE_MISSING` / `START_FAILED` / `TIMEOUT` / `ABNORMAL_EXIT` / `PROTOCOL_ERROR`) とエッジ単位 (`RouteFailureKind`: `NO_ROUTE` / `INVALID_ENDPOINT` / `UNSATISFIABLE_CONSTRAINT` / `UNSUPPORTED_CONSTRAINT`) に分ける。内部モデルを libavoid-server のプロトコル仕様に引きずらない。
- `RoutingRequest` の構築時検査。null のリストと要素、空白のID、重複する障害物ID、`edges` 内の重複するエッジID、`fixedRoutes` 内の重複するエッジID、両方に含まれるエッジIDを拒否し、メッセージで発生箇所を区別する。リストは不変コピーを持つ。エッジの接続点が正しいかはここでは判定せず、配線処理がエッジ単位の失敗 (`INVALID_ENDPOINT`) として返す。
- `RoutingResult.Completed` は null と結果内の重複エッジIDを拒否し、与えた順序で結果を保持する。`RoutingResult.Failed` と `RouteResult.Failed` は種別と空白でない理由を必須にする。
- 結果の契約 (ADR-0002 決定5)。`RoutingResult.Completed` のときだけ、入力 `edges` の各エッジに同じIDの `RouteResult` をちょうど1件、入力と同じ順序で返す。入力にないID、重複IDを含めず、応答にエッジが欠落していても成功扱いにしない (`PROTOCOL_ERROR`)。`Failed` では個別の結果を返さない。`FixedRoute` は対象外。`edges` が空なら外部プロセスを起動せず、結果なしで返す。実装は応答からではなく入力の辺一覧から結果を組み立てる。順序・件数・応答欠落は `LibavoidEdgeRouterTest` で、入力順を入れ替えた場合と空のグラフは結合試験で確認した。
- VIA の未対応判定は application が行い、routing には渡さない (ADR-0002 決定10)。`RouteRequest` は経由点を持たないため、routing は AUTO と VIA を区別できない。

### LibavoidEdgeRouter の処理

1. `edges` が空なら外部プロセスを起動せず、結果なしの `Completed` を返す。`fixedRoutes` だけのグラフも同じ。
2. 各辺の接続点を検証する (ノードが `obstacles` にあるか、接続点が指定の向きの辺上にあるか)。不正な辺は `INVALID_ENDPOINT` だけを返し、グラフに渡さない。残りの辺は配線する。
3. 配線する辺を ELK のグラフに変換する (下記「ELK のグラフへの変換」)。
4. `LibavoidLayoutProvider.layout()` を1回呼ぶ。例外は `LibavoidFailureClassifier` が `RoutingFailureKind` に分類し、グラフ全体の失敗1件で返す。
5. 配線の前後でノードとポートの位置・寸法をビット単位で比べ、変わっていれば `PROTOCOL_ERROR` にする。
6. 入力の辺の順序で経路を読み出す。応答に辺がなければ、座標が有限でなければ、全区間が水平・垂直でなければ `PROTOCOL_ERROR` (グラフ全体)。次に、接続点との差が X・Y ともに 1e-6 px 以下の始点・終点だけを要求の接続点の座標に合わせる (中間点はそのまま。下記「座標の平行移動による端点の丸め誤差」参照、ADR-0004)。補正した点列で直交性をもう一度検査し、始点・終点が接続点に一致しない、またはどの障害物の内部を通る辺は `UNSATISFIABLE_CONSTRAINT` (その辺だけ)。
7. 要求ごとに ELK のプロセスプールを破棄する (プロセス終了、一時ファイル削除、Watchdog スレッドの停止)。`close()` は冪等で、通常は呼ぶ必要がない。
8. 配線は JVM 内で直列化する (ELK のプールが静的に共有されるため)。`fixedRoutes` は配線に使わない (「固定経路」参照)。

### 決定済みで未実装の仕様 (ADR-0002)

- 配線方式の振り分け (決定10)。application が行い、routing は AUTO だけを受け持つ。AUTO は解決済みの接続点 (座標と向き) を `edges` に渡す。FIXED は `FixedRoute` を `fixedRoutes` に渡して他の辺の回避対象とし、経路自体は validation で検査して変更せず Scene へ渡す。ただし固定経路の「極力回避」は server プロトコルで表現できなかったため、初期実装では `fixedRoutes` を配線に渡さない (ADR-0003 決定7、「固定経路」参照)。VIA は routing を呼ばず、エッジ単位の失敗 `UNSUPPORTED_CONSTRAINT` として集約し、他の AUTO の処理は続ける。`RouteRequest` は経由点を持たないため、routing は AUTO と VIA を区別できない。
- 事前診断の保持 (決定5)。`RoutingResult.Failed` は個別結果を持たない。application が routing の呼び出し前に検出した診断 (VIA の未対応など) は、routing がグラフ全体の `Failed` を返した場合でも捨てない。
- VIA の実装 (決定2)。必須通過点は自動配線へのハード制約とし、通過できない場合はエッジ単位の失敗として返し、黙って無視しない。内部モデルにおける制約の表現方法と、配線エンジンへの変換方法は PoC の結果を踏まえて決定する。

### 確認済み環境

| 項目 | 値 |
|---|---|
| OS / CPU | Linux 6.18.58.1-microsoft-standard-WSL2、x86_64、AMD Ryzen 7 5700X (16 論理CPU)、メモリ 16GB |
| JDK | OpenJDK 21.0.2 (GraalVM CE 21.0.2+13.1) |
| Maven | 3.9.9 (Maven Wrapper は未導入) |
| ELK | `org.eclipse.elk:org.eclipse.elk.alg.libavoid` 0.12.2 (Maven Central、2026-11-25 公開)。同梱の libavoid-server は v0.3.1 |
| JUnit | `org.junit.jupiter:junit-jupiter` 6.1.3 |
| ビルドプラグイン | enforcer 3.8.0、compiler 3.16.0、surefire 3.7.0、jar 3.5.1 (版を固定) |

`pom.xml` の enforcer は Maven 3.9.0 以上と Java 21 以上を要求する。`maven.compiler.release` は 21。

### コマンド

リポジトリルートで実行する。

```sh
mvn -f engine/pom.xml verify                          # 環境の確認、コンパイル、試験、JAR 生成
mvn -f engine/pom.xml test                            # 試験だけ
mvn -f engine/pom.xml test -Dgroups=integration       # 結合試験クラスだけ (実プロセスを使うケースを含む)
mvn -f engine/pom.xml test -DexcludedGroups=integration  # 結合試験を除く (プロセスを起動できない環境)
```

結合試験は `@Tag("integration")` (`LibavoidEdgeRouterIntegrationTest`)。結合試験クラスにはプロセスを起動しない試験が 2 件含まれる (「試験結果」参照)。生成物は `engine/target/` (Git 管理外)。試験結果は `engine/target/surefire-reports/`。`test` / `verify` は削除したソースの古いレポートを消さないので、試験件数を数えるときは `mvn -f engine/pom.xml clean verify` を実行してから確認する。結合試験のレポートには各ケースの経路と性能測定の標準出力が残る。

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

- マイクロレイアウトを省かないとポート座標が書き換えられる (例: `B.port0.x` が `0.0` から `-0.0` に)。`PORT_CONSTRAINTS = FIXED_POS` だけでは防げなかった。`omitNodeMicroLayout = true` でビット単位で不変になった。アダプターはこれを設定し、配線後の不変チェックも行う。
- ルートに親がないとき、ELK は原点に幅 0 の `NODE` を4つ (id 1〜4) 書く。libavoid はバッファ (既定 4px) 込みで障害物として扱い、原点を通るはずの直線が迂回する (実測: (-20,0)→(20,0) の直線が y = -4 に迂回)。そこで座標系全体を +1000 平行移動して渡し、結果を戻す。平行移動について結果は不変だった (整数・小数のオフセットで同じ形)。
- 同じ `ElkPort` を使う複数の辺は、server では同じ位置の1つのピンを共有する。アダプターは同じ `Endpoint` を持つ辺でポートを共有する。
- `debugMode = true` にすると server がカレントディレクトリへ SVG を書き出す (`outputInstanceToSVG`)。アダプターは `false` を明示する。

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
- アダプターは、接続点との差が X・Y ともに `EndpointValidator.TOLERANCE` (1e-6) 以下の始点・終点だけを要求の座標に置き換えてから検証する (`RouteValidator.snapEndpoints`)。中間点、矩形、`Intersections` の内部判定、`COORDINATE_OFFSET` は変えない。矩形の縮小、接続元・接続先ノードの検査除外、一律の座標丸めは行わない。
- 補正の前に読み取った経路の直交性を検査するので、傾いた応答を補正で隠すことはない。補正後に直交しなくなる点列は `PROTOCOL_ERROR` になり、成功として返さない。許容誤差を超えた端点のずれ (例: 0.00001 px) は補正せず、端点不一致で失敗する。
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
- **複数辺の反復は結合試験で固定している** (`同一JVMで同じ要求を10回配線すると辺ごとの結果が初回と一致する`、計画 `docs/plans/05b-routing-reproducibility.md`)。グリッド 10×10 (ノード 100、辺 119) を同じ JVM で初回込み 10 回配線し、毎回 `Completed` で結果の ID 列が入力と同じこと、成功数と失敗数の合計が要求辺数に等しいこと、全辺失敗でないことを確認したうえで、成功辺の点列 (丸めず、順序も含む) と失敗辺の種別を EdgeId ごとに初回と比べる。理由の文言と所要時間は比較外。2026-12-27 の実行では毎回 119 辺とも成功 (失敗 0)、結果は 10 回中 1 種類だった。同一マシンで別 JVM 6 回の初回の指紋も同じだった (出力の `first fingerprint`。別環境との照合用で、合否には使わない)。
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

### 試験結果 (2026-12-27)

`mvn -f engine/pom.xml clean verify` は BUILD SUCCESS。試験 113 件、失敗 0、スキップ 0 (うち単体試験 99、結合試験クラス `LibavoidEdgeRouterIntegrationTest` 14 件)。コミット `f3e6da3` で 2026-12-27 に確認した。05 の実配線検証時点 (レビュー基準 `1be1b14`) の記録は全 105 件 (単体 92 件、結合試験クラス 13 件) で、失敗・スキップは 0 件だった。以後 05a で単体試験が 7 件、05b で結合試験が 1 件増えた。

**結合試験クラスの件数はプロセスの起動件数ではない。** 14 件のうち 2 件はプロセスを起動しない。固定経路のみと空のグラフで呼び出し回数 0 を検査する試験と、JAR 内の実行ファイルをリソースとして読む試験である。残り 12 件は実プロセスを起動する。反復の試験 (1 辺、10×10、性能測定) は 1 件の中で複数回配線する (下表)。レポート (`engine/target/surefire-reports/TEST-...IntegrationTest.xml`) には各ケースの経路 (`control:`、`label:` など)、複数辺の反復 (`repeatability:`) と性能測定 (`performance:`) の出力が残る。

| 対照 | 件数 | 内容 |
|---|---:|---|
| `geometry` 単体試験 | 26 | `Segment`、`Intersections` (直線は禁止領域を通る、上・下の迂回は通らない、境界に触れるだけなら通らない、接続元・接続先の境界接触は誤検出しない)、`Polyline`、`Rect` |
| `routing` 単体試験 | 23 | 既存の型の試験。`RoutingRequest` の構築時検査 (`edges` / `fixedRoutes` それぞれのエッジID重複、null のリストと要素)、`RoutingResult` の検査 |
| `ElkGraphMapperTest` | 10 | 平行移動、ポートの相対座標と向き、ポート共有、経路の読み出し、不変チェック。プロセスなし |
| `LibavoidEdgeRouterTest` | 31 | 偽のレイアウト呼び出しで経路を差し込む。結果の順序、応答欠落、横切る経路、斜めの経路、非有限座標、ノード移動、`INVALID_ENDPOINT`、プロセスを起動しない場合 (空、固定経路のみ、障害物のみ)、小数座標の端点補正 (始点・終点、X・Y 方向、許容誤差外、途中の障害物、補正による非直交の隠蔽なし) |
| `LibavoidFailureClassifierTest` | 9 | ELK の例外文言と種別の対応。プロセスなし |
| `LibavoidEdgeRouterIntegrationTest` | 14 | 結合試験クラス。実プロセスを起動する 12 件のほか、プロセスを起動しない 2 件 (起動しない条件の検査、JAR 内の実行ファイルの確認) を含む。下表 |

結合試験のケースと結果。「プロセス」はその試験がネイティブ実行ファイルを起動するかどうか。

| ケース | プロセス | 経路 (PoC のテストデータ) |
|---|---|---|
| 対照 (A・B だけ) | 起動 | (100,110)→(400,110)。A・B の位置と寸法は不変 |
| ラベルあり | 起動 | (100,110)→(143,110)→(143,86)→(357,86)→(357,110)→(400,110)。上側に迂回し、[186, 90, 128, 40] の内部を通らない。経路は余白からさらに 4px 離れる (`shapeBufferDistance` の既定値) |
| 配線の前後でノードとポートが不変 | 起動 | ELK に渡したグラフ (配線前) と配線後で位置・寸法が同じ。呼び出し回数 1 |
| 同一入力の反復 (1 辺) | 起動 | 1 件で 4 回配線。4 回とも同一 |
| 同一 JVM で 10×10 (119 辺) を 10 回 | 起動 | 1 件で 10 回配線。毎回 `Completed`、ID 列は入力と同じ、119 辺とも成功。成功辺の点列 (丸めず) と失敗辺の種別は 10 回とも初回と一致 (10 回中 1 種類) |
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
| `INVALID_ENDPOINT` | エッジ | **再現** | 辺上にない接続点、障害物にないノード |
| `UNSATISFIABLE_CONSTRAINT` | エッジ | **再現** | 壁が塞ぐケース |
| `UNSUPPORTED_CONSTRAINT` | エッジ | 対象外 | application が VIA 未対応を判定する (決定10)。routing は返さない |

### ADR-0002 の検証事項の結果

| 検証事項 | 結果 (2026-12-27) |
|---|---|
| 同一入力での配線結果の再現性 | 要求ごとに新規プロセスにすれば再現性あり (1 辺、同一ポート 2 辺、グリッド 5×5、10×10 で確認)。10×10 の同一 JVM で 10 回の反復は結合試験で辺ごとの点列と失敗種別を比べて固定した (「再現性」参照)。プロセス再利用ではスパイクの測定で複数辺のグラフが毎回異なったが、現行のアダプターでプール破棄を無効にしたときは再現しなかった (同上)。7×7 の新規プロセスでの反復は未測定、その他の規模と別マシン・別ビルド間の一致は未検証 (ADR-0005) |
| エッジの入力順による配線結果の変化 | なし (同一ポートから出る 2 辺で確認)。辺ごとの経路は同一、結果は入力順 |
| 同一ポートから複数辺が出る場合の挙動 | 2 辺 (別接続先) は始点側の区間を共有し、それぞれ有効。同一接続先の 2 辺はプロセス再利用時に片方が退化した直線になることがあり、新規プロセスでは 2 本が完全に重なる直線になった。`UNSATISFIABLE_CONSTRAINT` にはならない |
| 固定経路のみで構成されたグラフ | プロセスを起動しない (呼び出し回数 0 で確認) |
| 接続元・接続先の障害物との接触判定 | 内部交差の判定だけなので、境界に載る始点・終点は侵入と誤判定しない (単体試験と実プロセスの経路で確認)。ただし小数座標の接続点は平行移動から戻すときの丸め誤差で境界の内側に落ち、誤判定になった。許容誤差内の端点を接続点に合わせてから検証するように修正した (ADR-0004、「座標の平行移動による端点の丸め誤差」参照) |
| 配線後の座標丸めによる制約違反 | 未検証。丸めは実装していない。libavoid は nudge で小数座標を返すことがある (例: 2727.33)。`shapeBufferDistance` = 4 の余裕があるので整数丸めでも障害物侵入は起きにくいと期待できるが、測っていない |

### 性能 (2026-12-27)

`LibavoidEdgeRouterIntegrationTest.性能を記録する` の出力。同一入力、要求ごとに新規プロセス。時間は `route()` の所要 (プロセス起動、一時ファイル展開、配線、後始末を含む)。各回の所要時間に成功・失敗の辺数を併記する (`routed=` / `failed=`。失敗がある場合は種別と件数も出す)。集計は `route()` の終了時刻を取ったあとに行い、グラフ全体の失敗は集計せず試験失敗になる。

| 条件 | 値 |
|---|---|
| OS / CPU | Linux 6.18.58.1-microsoft-standard-WSL2、AMD Ryzen 7 5700X、16 論理CPU |
| JDK / Maven | GraalVM CE 21.0.2+13.1 / 3.9.9 |
| 依存版 | org.eclipse.elk.alg.libavoid 0.12.2 (libavoid-server v0.3.1)、JUnit 6.1.3 |
| 要素数 | ラベルあり 1 辺 (障害物 3)、グリッド 10×10 (ノード 100、辺 119)、グリッド 20×20 (ノード 400、辺 479) |
| 反復数 | 1 辺: 10 回、グリッド: 各 3 回 |
| 初回 (JVM 内で最初の `route()`) | 83〜361ms (ELK・EMF のクラス読み込みとプロセス起動を含む。実行ごとにばらつく) |
| 反復時 (1 辺) | 6〜23ms。毎回 1/1 辺を配線 |
| 反復時 (119 辺) | 23〜52ms。毎回 119/119 辺を配線 |
| 反復時 (479 辺) | 151〜384ms。毎回 479/479 辺を配線 |
| 期限切れ (119 辺、期限 1ms) | 530〜545ms (ELK の `cleanup(ERROR)` の固定 500ms 待ちを含む) |

反復時の範囲は、各回の成否を出力する変更 (`docs/plans/05b-routing-reproducibility.md`) のあとに試験クラスを新規 JVM で 7 回起動したときの最小〜最大。失敗辺は 0 だった。実行ごとのばらつきが大きい (例: 479 辺は同じ入力で 151〜384ms と約 2.5 倍の差) なので、傾向の目安に使う。

参考: スパイクでプロセスを再利用した場合の配線そのものの時間は、119 辺で 16〜22ms、479 辺で 171〜291ms、1079 辺 (グリッド 30×30) で 842〜989ms。

### 未検証

- macOS / Windows での起動。実行ファイルの欠落、起動失敗、異常終了の実プロセスでの再現 (分類規則は単体試験で固定済み)。
- Maven Wrapper の要否。
- VIA のダミーノード変換の可否 (対象外)。
- 固定経路の「極力回避」の表現 (指令がない。「固定経路」参照)。
- 配線後の座標丸めによる制約違反。
- プロセス再利用時の非再現性の原因。スパイクではプール再利用で 10×10 が 10 回中 10 種類になったが、現行のアダプターでプール破棄を無効にしても再現しなかった (「再現性」参照)。測定条件の違いと原因は特定できていない。10×10 の新規プロセスでの反復は結合試験で固定済み。7×7 の新規プロセスでの反復は未測定、その他の規模と別マシン・別ビルド間の一致は未検証 (ADR-0005)。
- ルートの親がある場合の ELK の挙動 (`transformHierarchicalParent` が書く周囲の矩形)。アダプターは親なしのルートだけを使う。
- ELK 0.12.2 の pom ヘッダ `EPL-2.0 OR GPL-3.0-or-later` の配布条件。
