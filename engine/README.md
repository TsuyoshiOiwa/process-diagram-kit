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

設計判断は `docs/adr/0001-java-diagram-engine.md` と改訂の `docs/adr/0002-java-diagram-engine.md`、開発手順は `.opencode/skills/pdk-engine-dev/SKILL.md` を参照する。パスはリポジトリルート基準。

## 6. 現在の実装状況 (2026-12-27)

フェーズ1 (geometry / routing) のひな型を作成した段階。入出力の型、`RoutingRequest` の構築時検査、自動配線の対象がない要求の処理を実装した。外部プロセスを起動する配線処理は未実装。application、validation、scene など他のパッケージにはまだクラスがない。

- Maven 座標は groupId `io.github.tsuyoshioiwa`、artifactId `pdk-engine`、version `0.1.0-SNAPSHOT`。ルートパッケージは `io.github.tsuyoshioiwa.pdk`。
- 作成済みのクラスは次のとおり。ADR-0001 の開発順序に従い、他のパッケージは必要になった段階で追加する (空ディレクトリは Git に現れない)。

| パッケージ | クラス | 状況 |
|---|---|---|
| `geometry` | `Point`、`Rect`、`Polyline`、`Side` | 座標値の検証、`right()` / `bottom()` / `expand()` / `contains()`、`isOrthogonal()` を実装。`Side` は layout と routing で共有する接続方向 |
| `routing` | `EdgeRouter`、`RoutingRequest`、`RoutingResult`、`RouteRequest`、`RouteResult`、`Endpoint`、`Obstacle`、`FixedRoute`、`EdgeId`、`NodeId`、`RouteFailureKind`、`RoutingFailureKind` | 入出力の型を実装。`EdgeRouter` は `RoutingResult route(RoutingRequest)`。結果は sealed interface (`RoutingResult.Completed` / `Failed`、`RouteResult.Routed` / `Failed`) |
| `routing.libavoid` | `LibavoidEdgeRouter` | ひな型。`edges` が空の要求は外部プロセスを起動せず、結果なしの `Completed` を返す (実装済み)。`edges` が空でない要求は `UnsupportedOperationException` を投げる (配線処理は未実装) |

### 実装済みの動作

- 配線の内部モデル (ADR-0002)。配線方式は AUTO / VIA / FIXED の3つで、初期実装は AUTO と FIXED のみ。配線はグラフ単位で依頼し (`RoutingRequest`)、失敗はグラフ全体 (`RoutingFailureKind`: `EXECUTABLE_MISSING` / `START_FAILED` / `TIMEOUT` / `ABNORMAL_EXIT` / `PROTOCOL_ERROR`) とエッジ単位 (`RouteFailureKind`: `NO_ROUTE` / `INVALID_ENDPOINT` / `UNSATISFIABLE_CONSTRAINT` / `UNSUPPORTED_CONSTRAINT`) に分ける。内部モデルを libavoid-server のプロトコル仕様に引きずらない。
- `RoutingRequest` の構築時検査。null のリストと要素、空白のID、重複する障害物ID、`edges` 内の重複するエッジID、`fixedRoutes` 内の重複するエッジID、両方に含まれるエッジIDを拒否し、メッセージで発生箇所を区別する。リストは不変コピーを持つ。エッジの接続点が正しいかはここでは判定せず、配線処理がエッジ単位の失敗として返す。
- `RoutingResult.Completed` は null と結果内の重複エッジIDを拒否し、与えた順序で結果を保持する。`RoutingResult.Failed` と `RouteResult.Failed` は種別と空白でない理由を必須にする。
- 空要求の処理 (ADR-0002 決定5)。`LibavoidEdgeRouter.route` は null を拒否した後、`edges` が空なら結果なしの `Completed` を返す。実行ファイルの探索・展開、ELK の初期化、プロセス起動は、実装するときはこの分岐の後に置く。固定経路は呼び出し元が保持し、結果一覧には加えない。`LibavoidEdgeRouterTest` が空要求・固定経路のみ・障害物のみの3ケースと、非空要求が `UnsupportedOperationException` になることを確認する。ネイティブ実行ファイルは起動しない。起動処理がまだないため、空要求で起動回数が0であることは検査できていない。

### 決定済みで未実装の仕様 (ADR-0002)

- 結果の契約 (決定5)。`Completed` のとき、入力 `edges` の各エッジに同じIDの `RouteResult` をちょうど1件、入力と同じ順序で返す。入力にないID、重複IDを含めず、応答にエッジが欠落していても成功扱いにしない。`Failed` では個別の結果を返さない。`FixedRoute` は対象外。結果は応答からではなく入力の辺一覧から組み立てる。`Completed` は重複を検査するだけで入力との件数・順序の一致は検証できないため、配線処理を実装する時点で結合試験に含める。
- 配線方式の振り分け (決定10)。application が行い、routing は AUTO だけを受け持つ。AUTO は解決済みの接続点 (座標と向き) を `edges` に渡す。FIXED は `FixedRoute` を `fixedRoutes` に渡して他の辺の回避対象とし、経路自体は validation で検査して変更せず Scene へ渡す。VIA は routing を呼ばず、エッジ単位の失敗 `UNSUPPORTED_CONSTRAINT` として集約し、他の AUTO の処理は続ける。`RouteRequest` は経由点を持たないため、routing は AUTO と VIA を区別できない。
- 事前診断の保持 (決定5)。`RoutingResult.Failed` は個別結果を持たない。application が routing の呼び出し前に検出した診断 (VIA の未対応など) は、routing がグラフ全体の `Failed` を返した場合でも捨てない。
- VIA の実装 (決定2)。必須通過点は自動配線へのハード制約とし、通過できない場合はエッジ単位の失敗として返し、黙って無視しない。内部モデルにおける制約の表現方法と、配線エンジンへの変換方法は PoC の結果を踏まえて決定する。

### 確認済み環境

| 項目 | 値 |
|---|---|
| OS / CPU | Linux 6.18.58.1-microsoft-standard-WSL2、x86_64、16 論理CPU |
| JDK | OpenJDK 21.0.2 (GraalVM CE 21.0.2+13.1) |
| Maven | 3.9.9 (Maven Wrapper は未導入) |
| ELK | `org.eclipse.elk:org.eclipse.elk.alg.libavoid` 0.12.2 (Maven Central、2026-11-25 公開) |
| JUnit | `org.junit.jupiter:junit-jupiter` 6.1.3 |
| ビルドプラグイン | enforcer 3.8.0、compiler 3.16.0、surefire 3.7.0、jar 3.5.1 (版を固定) |

`pom.xml` の enforcer は Maven 3.9.0 以上と Java 21 以上を要求する。`maven.compiler.release` は 21。

### コマンド

リポジトリルートで実行する。

```sh
mvn -f engine/pom.xml verify   # 環境の確認、コンパイル、試験、JAR 生成
mvn -f engine/pom.xml test     # 試験だけ
```

生成物は `engine/target/` (Git 管理外)。試験結果は `engine/target/surefire-reports/`。`test` / `verify` は削除したソースの古いレポートを消さないので、試験件数を数えるときは `mvn -f engine/pom.xml clean verify` を実行してから確認する。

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

**連携方式** (`javap` と [ELK の記事](https://eclipse.dev/elk/blog/posts/2022/22-11-17-libavoid.html) で確認)

- 入口は `org.eclipse.elk.alg.libavoid.LibavoidLayoutProvider` (`AbstractLayoutProvider` のサブクラス)。`layout(ElkNode, IElkProgressMonitor)`。
- `LibavoidServerCommunicator` が ElkNode をテキストへ変換する。`server.LibavoidServer` が JAR から実行ファイルを `File.createTempFile` で展開して `setExecutable(true)` を呼び、標準入出力でやり取りする。`LibavoidServerPool` がプロセスを再利用する。
- プロセス期限の既定値は `PROCESS_DEF_TIMEOUT = 10000` ms。`Watchdog` を持つ。
- 各ポートには位置と `org.eclipse.elk.port.side` (NORTH / EAST / SOUTH / WEST) が必須。記事に「ノードは動かさない」と明記がある。

**server プロトコル** (TypeFox/libavoid-server の README で確認。バイナリ v0.3.1 との同一性は未確認)

- 要求は `[CHUNK]` で区切る。`OPTION` (edgeRouting、direction 等)、`ROUTINGOPTION`、`PENALTY` (segmentPenalty、shapeBufferDistance、idealNudgingDistance 等) はグラフ全体への一律設定。
- グラフは `GRAPH` 〜 `GRAPHEND` の間に `NODE {id} {x1} {y1} {x2} {y2} {incoming} {outgoing}`、`PORT {port id} {node id} {side} {x} {y}`、辺は `PEDGEP` / `PEDGE` / `EDGEP` / `EDGE` のいずれかで `{edge id} {src node} {tgt node} {src port} {tgt port}`、`CLUSTER {id} {x1} {y1} {x2} {y2}` で定義する。
- 応答は `LAYOUT` 〜 `DONE` の間に `EDGE {id}={x y の並び}`。
- **経由点、固定経路、辺ごとの優先度を指定する指令はない。** 複数の辺は1つの GRAPH にまとめて渡す。
- `CLUSTER` は「端点が内部にある辺しか境界を通さない」。レーン間を横断する順序フローがあるため、Pool・Lane をクラスタにしない (ADR-0002)。

**内部モデルとの変換**

PDK の内部モデルと server プロトコルでは、矩形と ID の表現が異なる。変換はアダプター (`routing.libavoid`) が担う。実装ミスが起きやすい箇所として、試験で確認する。

| 項目 | PDK の内部モデル | server プロトコル |
|---|---|---|
| 矩形 | `Rect` `[x, y, 幅, 高さ]` | `x1 y1 x2 y2` (左上と右下) |
| ノードID | `NodeId` (文字列) | 整数 |
| エッジID | `EdgeId` (文字列) | 整数 |
| 接続点 | `Endpoint` (図全体の座標系の `Point` と `Side`) | `PORT` (整数ID、`side`、`x y`) |

例として、禁止領域 `Rect` [186, 90, 128, 40] は `186 90 314 130` になる。応答の `EDGE {id}` は整数で返るため、入力の辺一覧との対応をアダプターが保持する。

`PORT` の `{x}` `{y}` は、README に「ポート中心の位置」としか書かれておらず、相対か絶対かの明記がない。README のサンプルは、ノード相対として解釈した場合にだけ出力と整合する。ノード `5` (`20.0 20.0 50.0 50.0`) の `PORT 5 5 EAST 32.5 12.5` に対して出力の始点は `50 32.5` であり、Y は 20 + 12.5 に等しい (絶対座標の 12.5 ではない)。同梱バイナリで確認するまで確定しない。

**実行条件** (Linux 版、本環境で確認)

- ELF 64-bit x86-64 PIE、動的リンク、GNU/Linux 3.2.0 向け。
- 依存共有ライブラリは `libstdc++.so.6`、`libm.so.6`、`libgcc_s.so.1`、`libc.so.6`。
- JAR から展開した直後は実行ビットがなく `Permission denied` になる。空の標準入力では何も出力せず終了コード 0。

**ライセンス**

- ELK は EPL-2.0 (MANIFEST の `Bundle-License`)。0.12.2 の pom ヘッダは `EPL-2.0 OR GPL-3.0-or-later` と記載しており、配布前にどの部分が GPL かを確認する。
- libavoid は LGPL 2.1 (`libavoid-server/libavoid-LICENSE`)、libavoid-server は EPL 2.0 (`libavoid-server-LICENSE`)。配布物にこれらの通知を含める。

**未検証** (次の手順で確認する)

- グラフを渡して実際に配線させること。A・B の位置と寸法が不変、接続点が一致、全区間が水平または垂直、余白込み矩形 [186, 90, 128, 40] の内部を通らないこと。
- 内部モデルと server プロトコルの変換 (「内部モデルとの変換」参照)。矩形 `[x, y, 幅, 高さ]` から `x1 y1 x2 y2`、文字列IDから整数IDへの割り当てと応答の読み戻し、`PORT` の座標系 (README のサンプルはノード相対と解釈すると整合する)。同梱バイナリ v0.3.1 で確認する。
- ELK のレイアウトメタデータを OSGi 外で初期化できること。
- macOS / Windows での起動。実行ファイルの欠落、応答停止、異常終了の切り分けと、期限処理。
- Maven Wrapper の要否。
- ADR-0002 の検証事項。固定経路 (`FixedRoute`) の「極力回避」を server プロトコルでどう表現するか。libavoid が障害物を避けられない場合に何を返すか (経路なしではなく障害物を横切る経路を返す可能性があり、返却経路を硬い障害物で検証する)。経路探索失敗が応答欠落として表されるか (確認できるまで予期しない欠落は `PROTOCOL_ERROR`)。VIA のダミーノード変換の可否。
- 配線の決定性と接触判定。同一入力での結果の再現性、エッジの入力順による結果の変化、同一ポートから複数辺が出る場合の挙動、接続元・接続先と障害物との接触を侵入と誤判定しないこと、配線後の座標丸めによる制約違反。固定経路のみのグラフが結果なしの `Completed` を返すことは確認済みで、外部プロセスを起動していないことは起動処理の実装後に検査する。
