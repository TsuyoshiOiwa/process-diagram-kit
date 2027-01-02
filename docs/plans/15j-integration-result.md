# 15j 結果書 (実プロセス結合試験と設計書の同期)

- 対象　タスク 15j の手順 1〜4 (共通例 P1 の実座標化、実プロセスでの検査、逆順入力と別 JVM の比較、設計書の同期) と受入試験 3 項目
- 前提　[15i の結果](15i-application-flow-result.md) (HEAD `1807c0c`)
- 構成　§1〜§11 は前半の作業者による結合試験の記録 (手順 1〜3。実測値はそのまま)。§12 以降は後半の作業者による手順 4 (文書の同期) と受入試験、完了条件の記録
- 着手前の基準　HEAD `1807c0c`、結合 96 件、`clean verify` 806 件・失敗 0・エラー 0・スキップ 0

## 1. 実行環境

| 項目 | 値 |
|---|---|
| OS | Linux 6.18.58.1-microsoft-standard-WSL2 x86_64 (WSL2)、AMD Ryzen 7 5700X |
| JDK | OpenJDK 21.0.2 (GraalVM CE 21.0.2+13.1、mixed mode) |
| Maven | 3.9.9 |
| ELK | org.eclipse.elk.alg.libavoid 0.12.2 |
| libavoid-server | ELK 0.12.2 の JAR 同梱の Linux 版 (`libavoid-server/libavoid-server-linux`、522,552 バイト)。版は既存の記録 (`RouteValidator` の Javadoc、`14-15-progress.md`) が v0.3.1 とするもので、バイナリは `--version` を返さないのでここでは再確認していない |
| フォント | JAR 同梱の IPAゴシック (`EdgeLabelPlacer` の既定) |

## 2. 共通例 P1 の実座標

図全体の座標系 (左上原点、右が +X、下が +Y)。矩形は [x, y, 幅, 高さ]。数値は試験用。定義は `BuildPipelineReproducibilityProbe` (定数と Javadoc の表)。

### 2.1 出現 (z と余白は出現ごとに明示。型の既定値は未決)

| ID | 種類 | 矩形 | z | 余白 | 辺ごとの扱い |
|---|---|---|---:|---:|---|
| P | Pool (コンテナ) | [200, 100, 400, 400] | −100 | 40 | 4 辺とも通過可能 (false)。余白は配線に使われない |
| N | 注釈 (図形) | [480, 220, 60, 20] | −15 | 8 | flow-002・flow-003 (z = −20) では障害物。flow-001 (−10)・flow-004 (−15) では通過可能 |
| T | Task (図形) | [0, 200, 100, 60] | 0 | 4 | 4 辺とも障害物 |
| U | Task (図形) | [700, 200, 100, 60] | 0 | 4 | 4 辺とも障害物 |

- T と U は P の左右外側 (T の右端 100 < P の左端 200、U の左端 700 > P の右端 600)。
- 注釈 N は P の内部に置き、T から U への直線 (y = 230) の上に載せた (flow-003 には障害物、flow-004 には通過可能、を同じ場所で確かめるため)。
- 禁止領域 (障害物のときだけ。本体 + 余白): T [−4, 196, 108, 68]、U [696, 196, 108, 68]、N [472, 212, 76, 36]。
- 探索用バッファ B = 端点になる true のノード (T・U、余白 4) の最大余白 + 0.5 = 4.5。ポートを持たない N (余白 8) は 8 + 0.5 − 4.5 = 4 だけ事前拡張。

### 2.2 辺 (接続方向は明示。z は辺ごとに明示)

| 辺 ID | 方式 | z | 接続元 → 接続先 | 点 | 障害物 | 探索 |
|---|---|---:|---|---|---|---|
| flow-001 | AUTO | −10 | T.SOUTH (50, 260) → P.WEST (200, 300) | — | {T, U} | 1 組目 |
| flow-002 | FIXED | −20 | T.NORTH (50, 200) → U.NORTH (750, 200) | 折れ点 (50, 150), (750, 150) | {N, T, U} | 検査のみ |
| flow-003 | AUTO | −20 | T.EAST (100, 230) → U.WEST (700, 230) | — | {N, T, U} | 2 組目 |
| flow-004 | VIA | −15 | T.EAST (100, 230) → U.WEST (700, 230) | 必須点 (400, 230) | {T, U} | 1 組目 |

P.WEST の接続点は外周矩形の WEST 辺の中央 (200, 100 + 400 / 2) = (200, 300) (layout の規則)。

### 2.3 各辺の物理的な成立条件

- flow-001: T.SOUTH から南へ出て T の禁止領域 (下端 264) を出たあと、x = 50 の縦路 (P の本体 x ≥ 200 の外。N は x ≥ 472、U は x ≥ 696) を下り、P.WEST (200, 300) に東から入る。P は通過可能なので探索には接続点の仮想要素だけが登録される。
- flow-002 (FIXED): T.NORTH から北へ出て (T の禁止領域の上端 196 を出る)、y = 150 を横切る (N の禁止領域は y ∈ [212, 248]、T・U は y ∈ [196, 264] なので触れない)、U.NORTH に南から入る (U の禁止領域の上端 196 から終点まで)。P の本体 (y ∈ [100, 500]) を横切るが P は障害物ではない。
- flow-003: 直線 y = 230 は N の禁止領域 (x ∈ [472, 548]) で塞がれる。N の上下 (y < 212 または y > 248) に迂回路がある (x ∈ (104, 696) に N 以外の障害物はない)。どちら側に迂回するかは固定しない。
- flow-004: 必須点 (400, 230) は P の内部 (x ∈ (200, 600)、y ∈ (100, 500)) にあり、T (x ≤ 104)、U (x ≥ 696)、N (x ≥ 472) の禁止領域の外。直線 (100, 230) → (400, 230) → (700, 230) は P の内部を横切り、N の本体を通る (z が等しいので N は障害物にならない)。

### 2.4 辺ラベル

flow-001 (AUTO)、flow-002 (FIXED)、flow-004 (VIA) に「承認」(フォントサイズ 12、行高倍率 1、折返しなし、既定のパターン AUTO/上側/間隔 4)。送り幅 24、行ボックスの高さ 12。flow-003 はラベルなし。

## 3. 各辺の点列とラベルの位置 (代表 1 回)

`BuildPipeline.run` に `new LibavoidEdgeRouter()` (呼ばれた要求を記録する境界で包んだもの) と `new EdgeLabelPlacer()::place` を渡した結果。ルーターの呼び出しは 2 回 (1 組目、2 組目)。診断は 0 件、`hasErrors()` は false。

```
groups
  1 edges flow-001,flow-004 obstacles T,U
  2 edges flow-003 obstacles N,T,U
routes
  flow-001 (50.0,260.0) (50.0,300.0) (200.0,300.0)
  flow-002 (50.0,200.0) (50.0,150.0) (750.0,150.0) (750.0,200.0)
  flow-003 (100.0,230.0) (288.0,230.0) (288.0,211.5) (622.0,211.5) (622.0,230.0) (700.0,230.0)
  flow-004 (100.0,230.0) (400.0,230.0) (700.0,230.0)
labels
  flow-001 segment 1 (50.0,300.0)->(200.0,300.0) area [113.0,284.0,24.0,12.0] line (113.0,294.55859375)
  flow-002 segment 1 (50.0,150.0)->(750.0,150.0) area [388.0,134.0,24.0,12.0] line (388.0,144.55859375)
  flow-004 segment 0 (100.0,230.0)->(400.0,230.0) area [238.0,214.0,24.0,12.0] line (238.0,224.55859375)
diagnostics
hasErrors false
```

| 辺 | 点列 | 手計算との対応 |
|---|---|---|
| flow-001 | (50, 260) → (50, 300) → (200, 300) | 15c §4.2 と同じ。T.SOUTH から出て P.WEST に東から入る |
| flow-002 | (50, 200) → (50, 150) → (750, 150) → (750, 200) | 元の点列 (始点・折れ点・終点) と同一 |
| flow-003 | (100, 230) → (288, 230) → (288, 211.5) → (622, 211.5) → (622, 230) → (700, 230) | N の **上** を通る。y = 211.5 は N の ELK 矩形 (事前拡張 4 で上端 216) から B = 4.5 離れた位置。縦線の x = 288・622 は N (バッファ込みで x ∈ [471.5, 548.5]) より広い (§8) |
| flow-004 | (100, 230) → (400, 230) → (700, 230) | 15c §4.2 と同じ。必須点は頂点、P の内部を迂回なく直進、N の本体を通る、再探索なし |

| ラベル | 選択線分 (索引) | 中点 | 領域 | 行の開始点 (ベースライン) |
|---|---|---|---|---|
| flow-001 | 索引 1、長さ 40 と 150 で最長 | (125, 300) | Rect(113, 284, 24, 12) | (113, 294.55859375) |
| flow-002 | 索引 1、長さ 50, 700, 50 で最長 | (400, 150) | Rect(388, 134, 24, 12) | (388, 144.55859375) |
| flow-004 | 索引 0、同長 300 で始点に近い方 | (250, 230) | Rect(238, 214, 24, 12) | (238, 224.55859375) |

領域と開始点の x は手計算 (Rect(mx − 12, my − 16, 24, 12)、x = mx − 12)。ベースラインの y は同梱フォントの計測で決まる値 (領域の上端 + 10.55859375) で、試験では「領域の中にあること」だけを検査し、実測値はここに記録する。

## 4. 検査したこと (保証対象と実測対象)

`BuildPipelineIntegrationTest` (3 件、`@Tag("integration")`)。実際のプロセスを起動する。

| 項目 | 検査 | 区分 |
|---|---|---|
| 端点 | 4 辺の始点・終点が layout が解決した接続点に一致 (EPS 1e-6) | 保証 |
| 方向 | 最初と最後の長さ 0 でない線分が接続元の辺の外向き・接続先の辺の外向き (指定方向)。全区間が水平・垂直 | 保証 |
| 禁止領域 | `RouteConstraints.check` で 4 辺とも違反なし (出口規則つき)。グループごとの障害物集合が {T, U} と {N, T, U}、ノードは全出現 [N, P, T, U] で `obstacle` だけが違い、余白は [8, 40, 4, 4] のまま。禁止領域の矩形を手計算 ([−4, 196, 108, 68]、[696, 196, 108, 68]、[472, 212, 76, 36]) と照合 | 保証 |
| 必須点の順序 | flow-004 が必須点 (400, 230) を始点と終点の間の頂点として通り、P の本体の内部を横切る (`Intersections.crossesInterior`) | 保証 |
| 固定経路不変 | flow-002 の `routes()` が元の点列 (始点・折れ点・終点) と同一 | 保証 |
| ラベル位置 | 3 辺 (AUTO・VIA・FIXED) のラベルの選択線分が確定経路の線分そのもの、索引・線分・領域・開始点 x が手計算と一致、1 行で文字列が「承認」、`labels()` のキーは [flow-001, flow-002, flow-004] | 保証 |
| 診断 | ERROR なし (`hasErrors()` false)、整列済み (`Diagnostics.sorted` と同一)。今回は警告 0 件 | 保証 |
| `routes()` のキー | 配置済みの全辺 ID [flow-001, flow-002, flow-003, flow-004] と一致 (欠落なし。写像なので二重登録は構造上ない) | 保証 |
| 配線計画 | `edgeObstacles` = {flow-001: [T, U], flow-002: [N, T, U], flow-003: [N, T, U], flow-004: [T, U]}、`groups` = [[flow-001, flow-004], [flow-003]]、`fixedGroups` = [[flow-002]] | 保証 |
| ルーターの呼び出し | 2 回、要求の辺順 [flow-001, flow-004] → [flow-003]、`fixedRoutes` は空 | 保証 |
| flow-001・flow-004 の点列 | 15c と同じ直交経路であることを回帰として固定 | 実測 (固定した) |
| flow-003 の点列 | 「直線 y = 230 が N の禁止領域を横切ること」(前提) と「折れ点があること」だけを検査。迂回する側と座標は固定しない | 実測 (記録のみ) |

失敗の注入 (共通例 P2) はプロセスなしの `BuildPipelineTest#共通例P2_辺失敗とグラフ失敗で辺ラベル配置は0回_整列後はTIMEOUT_NO_ROUTE_REVISIT_経路とラベルは公開しない` が偽のルーターで確認済み (新たには書いていない)。外部障害 (タイムアウト等) に依存させない。

## 5. 逆順入力の比較

`BuildPipelineIntegrationTest#入力を逆順にしてもグループの辺順と診断は同じ_経路の点列とラベルは記録する`。図形・辺・コンテナのリストと、出現の z・余白、辺の z、辺ラベルの写像の順序をすべて逆にした `BuildInput` で同じプロセスを通した。

| 比較対象 | 結果 | 区分 |
|---|---|---|
| ルーターが受けた要求 (`RoutingRequest` の同値: グループの辺順、ノードの順序と `obstacle`、端点、必須点) | 同じ | 保証 (検査) |
| `RoutingPlan` (`edgeObstacles`・`groups`・`fixedGroups`) | 同じ | 保証 (検査) |
| 配置結果 `LayoutResult` (ID 順) | 同じ | 保証 (検査) |
| 整列後の診断 | 同じ (0 件) | 保証 (検査) |
| `routes()`・`labels()` のキーの順序 | 同じ | 保証 (検査) |
| 経路の点列 4 辺 | **同じだった** | 実測 (記録) |
| ラベル (選択線分・領域・行の位置) 3 辺 | **同じだった** | 実測 (記録) |

## 6. 別 JVM 2 回の比較

`BuildPipelineReproducibilityTest` (1 件、`@Tag("integration")`) が `BuildPipelineReproducibilityProbe` (1 クラス。`main` で P1 を通して §3 の形式で標準出力に書く。ASCII のみ) を別 JVM で 2 回起動し、出力を比較した (`LabelReproducibilityTest` と同じ手法。子プロセスはリポジトリ外の一時ディレクトリで動かす)。

| 比較 | 結果 |
|---|---|
| 別 JVM の 1 回目と 2 回目 | 同じ (探索グループの辺順と障害物、4 辺の点列、3 辺のラベルの選択線分・領域・行の開始点、診断 0 件、`hasErrors false`) |
| 今動いている JVM の結果と別 JVM の結果 | 同じ |
| Maven の外で直接起動した 4 回 (作業ディレクトリ engine 3 回、/tmp/opencode 1 回) | 同じ (md5 が 4 回とも一致) |

区別: グループの辺順と診断は契約で決まっている (保証対象)。点列とラベルは実測対象で、別 JVM 間で同じだった。写像の列挙順 (`Map.copyOf` は JVM ごとに変わる) に結果が依らないことを実際のプロセスで確かめた。

子 JVM のクラスパスは `surefire.test.class.path` (surefire が既定でマニフェストだけの JAR を `java.class.path` に置くため。ELK とその依存 JAR を含む) を渡す。ELK の JAR がなければ明示的に失敗するようにしてある。

## 7. 試験の件数と検証

| 試験クラス (いずれも `engine/src/test/java/io/github/tsuyoshioiwa/pdk/application/`) | 件数 | 内容 |
|---|---:|---|
| `BuildPipelineIntegrationTest` (新規、`@Tag("integration")`) | 3 | P1 を実プロセスで通す (端点・方向・禁止領域・必須点・固定経路・診断)、辺ラベル、逆順入力 |
| `BuildPipelineReproducibilityTest` (新規、`@Tag("integration")`) | 1 | 別 JVM 2 回とプロセス内の比較 |
| `BuildPipelineReproducibilityProbe` (新規、起動用。試験ではない) | — | P1 の定義 (定数・Javadoc の表)、記録するルーター、文字列化、`main` |

| コマンド | 着手前 | 今回 |
|---|---|---|
| `mvn -f engine/pom.xml clean test -Dgroups=integration` | 96 件 | **100 件**・失敗 0・エラー 0・スキップ 0 |
| `mvn -f engine/pom.xml clean verify` | 806 件 | **810 件**・失敗 0・エラー 0・スキップ 0、BUILD SUCCESS |
| `git diff --check` | — | 問題なし |
| `git status --short` | — | 新規 3 ファイル (上表) と、着手前からあった未追跡の `.vscode/` のみ。本番コード・設計書・ADR の変更なし |

コンパイル警告なし。`/tmp/libavoid-server*.exe` は従来どおり残る。

## 8. 見つかった不具合・制約

本番コードの修正が必要な不具合は見つからなかった。記録しておく制約・観察:

1. **flow-003 の迂回は N に密着しない。** 縦線が x = 288 と x = 622 にある (N のバッファ込み矩形は x ∈ [471.5, 548.5])。y = 211.5 は N の上端から B だけ離れた位置なので、縦線の位置は libavoid の直交ルーターの選択による。engine は経路を後処理しない (点列は変えない)。品質評価は別タスク (計画「後続に渡す範囲」)。最小入力は §2 そのもの (N を [480, 220, 60, 20] から動かすと変わる可能性があるが未測定)。
2. **flow-003 と flow-004 は (100, 230) → (288, 230) で重なる。** 辺を他の辺の障害物にしない (ADR-0020 決定2) ので、別グループの辺どうしは回避しない。仕様どおり。
3. **コンテナの接続点は辺の中央。** layout の規則により P.WEST は (200, 300) (P = [200, 100, 400, 400])。15c の結合試験は `RouteRequest` を直接組み (200, 300) を P = [200, 100, 400, 300] の WEST 辺に置いた (中央は (200, 250))。入口が違うだけで不具合ではない。依頼書の「Pool [0,0,600,400]」は 15c 結果書 §4.2 の [200, 100, 400, 300] と異なる (点 (200, 300) は後者と整合)。
4. **実プロセスで警告は出なかった。** P1 では VIA の再探索もなく診断 0 件。「WARNING があれば保持する」ことは実プロセスでは確かめられず、`BuildPipelineTest` の偽ルーター (警告つき成功で続行) に頼る。
5. **プロセスの起動回数は application から数えない。** `ElkLayoutInvoker` は routing.libavoid のパッケージ私有なので、結合試験ではルーターの呼び出し 2 回だけを数えた (15c でこの形の VIA は 1 起動・再探索なしを確認済み)。

## 9. 変更ファイル

- 新規 `engine/src/test/java/io/github/tsuyoshioiwa/pdk/application/BuildPipelineIntegrationTest.java`
- 新規 `engine/src/test/java/io/github/tsuyoshioiwa/pdk/application/BuildPipelineReproducibilityTest.java`
- 新規 `engine/src/test/java/io/github/tsuyoshioiwa/pdk/application/BuildPipelineReproducibilityProbe.java`
- 新規 `docs/plans/15j-integration-result.md` (本文書)

本番コード (`engine/src/main`)、設計書 (`docs/design/engine/**`)、ADR (`docs/adr/`)、`engine/README.md`、`.vscode/`、`docs/plans/14-15-progress.md` は変えていない。git add・commit はしていない。

## 10. 未検証事項

- 実プロセスでの WARNING・辺失敗・グラフ失敗 (P2) と、辺ラベルの不成立。失敗の注入は偽ルーターだけ (指示どおり)。
- プロセスの起動回数・所要時間 (計測していない)。
- 別 JVM の比較は 2 回 (Maven の外の 4 回を含め 6 回) だけ。`Map.copyOf` の列挙順が変わっても結果が同じことは、6 回すべて同じことで間接的に示した。
- 必須点が 2 つ以上の VIA、余白が B を超える true の図形、Lane の入れ子、同じ接続点に 3 辺以上、ラベル同士・ラベルと配線の重なり (Scene 幾何検査の範囲)。
- Windows・macOS 版のバイナリ。
- 設計書との同期 (手順 4) と受入試験 3 項目は §12 以降で実施した (残る未検証は §22)。

## 11. 後続への引継ぎ (次の作業者)

- この文書の §1〜§10 は前半の記録。手順 4 (engine/README.md、docs/design/engine の索引・全体概要・各担当設計書の同期、旧契約の再検索) と受入試験 3 項目は §14〜§17 に記録した (完了)。`14-15-progress.md` の 15j の行の更新は開発担当の指示による (この作業では触っていない)。
- Scene が受け取るものは `BuildResult` の `input` (ID の対応)・`layout`・`routes` (辺 ID 順、全辺)・`labels` (辺 ID 順、配置できた辺だけ)・`diagnostics` (整列済み)。今回の P1 では 4 辺・3 ラベル・診断 0 件で揃った。
- 旧規約の残存箇所は `14-15-progress.md` の「15j で残っている旧規約の位置」(15f 時点) を起点に再検索する。

## 12. 基準との差 (完了条件)

| 項目 | 基準 | 現在 | 差 |
|---|---|---|---|
| 着手前 (14a の前) | HEAD `a9f393a`、`clean verify` 598 件・失敗 0 | HEAD `1807c0c` + 本タスクの未コミット分、`clean verify` 810 件・失敗 0・エラー 0・スキップ 0 | +212 件 (14a で契約を合わせ、15a〜15j で実装。内訳は §13) |
| 結合試験 (`-Dgroups=integration`) | 96 件 (15i 完了時) | 100 件 | +4 (`BuildPipelineIntegrationTest` 3、`BuildPipelineReproducibilityTest` 1) |
| 実プロセスで工程 3〜6 を通すこと | 未実施 (15i までは偽ルーター) | 実施済み (§3〜§6) | なし |
| 旧契約の現行説明への残存 | 索引の「全体」の行、`PlacedLabel` の Javadoc、`layout/overview.md` の「ルーターの呼び出し以降は未実装」、`labels.md` の「ラベルを障害物にするかどうか (application)」、`via.md` の「application は未実装」、`fixed.md` の `toFixedRoute()` の位置付けと「図全体の出力可否は未決定」、`routing/overview.md` の「Scene (DEBUG カテゴリ)」と旧設計の例、`engine/README.md` の §2・表の `Node`/`Obstacle` の行・「未検証」 | 更新済み (§17) | `.opencode/` の 2 ファイルのみ未修正 (開発担当管理下) |
| 本番コード | — | 変更なし (`PlacedLabel` の Javadoc 1 箇所だけ) | 契約の変更なし |

結合完了の判定: 実プロセス (`LibavoidEdgeRouter` と `EdgeLabelPlacer`) で共通例 P1 を `BuildPipeline.run` に通し、4 辺の確定経路・3 ラベル・診断 0 件が揃い、逆順入力と別 JVM で同じだった (§3〜§6)。失敗の注入は偽ルーター (§4)。**結合完了とする。**

## 13. 実装範囲 (14a、15a〜15j)

`git log --oneline a9f393a..HEAD` のコミットと試験件数 (`14-15-progress.md` の「進行状況」による)。

| タスク | コミット | 試験 | 成果 |
|---|---|---:|---|
| 14a | `165d892` | 598 | ADR-0018〜0023 と既存実装の差分表 (`14a-contracts-result.md`) |
| 15a | `5daeee4` | 611 | layout: コンテナ (Pool・Lane) の外周を辺の両端に解決 |
| (進行管理) | `7248b02` | — | `14-15-progress.md` |
| 15d | `841f854` | 635 | layout: `EdgeLabelPlacer.place(EdgeLabelSpec)` と 7 型、`layout/edge-labels.md` |
| 15e | `02e604c` | 665 | application: `BuildDiagnostic`、`Severity`、`Phase`、`Diagnostics` |
| 15b + 15c | `b0457bd` | 723 (結合 96) | `Node(id, body, margin, obstacle)` へ統一 (`RoutingShape`/`Obstacle` 廃止)、`FIXED_END_NOT_CONNECTABLE` 削除、通過可能な接続先の仮想要素 `EndpointDummy` |
| 15f | `0cee430` | 746 | application: `RoutingPlanner.plan(RoutingPlanInput)` → `RoutingPlan` |
| (進行管理) | `010af5e` | — | `14-15-progress.md` |
| 15g | `d18cf93` | 768 | application: `FixedGate.check(FixedGateInput)` → `FixedGateResult` |
| 15h | `e329c80` | 784 | application: `RoutingExecutor.execute(RoutingExecutionInput)` → `RoutingExecutionResult` |
| 15i | `96c7069` | 806 | application: `BuildPipeline.run(BuildInput)` → `BuildResult`、`EdgeLabelCondition`、`EdgeLabeler` |
| (進行管理) | `1807c0c` | — | `14-15-progress.md` |
| 15j | 未コミット (本作業) | 810 (結合 100) | 結合試験 2 クラス + 探針 1、結果書、設計書の同期、`PlacedLabel` の Javadoc |

未実装のまま: diagram、registry、scene、render、cli、`GeometryValidator`、配置領域の auto、diagram の解決済みモデルから `BuildInput` を組み立てる変換、余白と折返し幅と配置パターンの供給元 (型の既定値)。

## 14. 受入試験 (1) clean verify の結果と実プロセス対象の照合

後半の作業で `PlacedLabel` の Javadoc を変えたあとに実行した (文書の編集前に実行。文書はビルドに影響しない)。

| コマンド | 結果 |
|---|---|
| `mvn -f engine/pom.xml clean verify` | **810 件**、失敗 0、エラー 0、スキップ 0、BUILD SUCCESS (前半の記録 §7 と同じ。着手前 806 から +4) |
| 実プロセス対象 (`@Tag("integration")` の 8 クラス) | **100 件** = `BuildPipelineIntegrationTest` 3、`BuildPipelineReproducibilityTest` 1、`LibavoidEdgeRouterIntegrationTest` 21、`LibavoidEdgeRouterPassableIntegrationTest` 20、`LibavoidEdgeRouterViaIntegrationTest` 13、`ViaFeasibilitySpikeTest` 15、`ViaMixedSpikeTest` 19、`ViaVerificationSpikeTest` 8。`BuildPipelineIntegrationTest` の 3 件は `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0` でレポートに残っている |
| `mvn -f engine/pom.xml javadoc:javadoc` | 16 warnings、BUILD SUCCESS。16 件すべて `validation/` (`FixedRouteValidator.java`、`Severity.java` の `no @return` / `no @param` / `no comment`)。geometry・layout・routing・application は警告なし (`PlacedLabel` の Javadoc の変更で増えていない) |
| `git diff --check` | 指摘なし |
| `git status --short` | 変更: `engine/README.md`、`engine/src/main/.../layout/PlacedLabel.java`、`docs/design/engine/README.md`、`docs/design/engine/overview.md`、`layout/overview.md`、`layout/labels.md`、`layout/edge-labels.md`、`routing/overview.md`、`routing/contract.md`、`routing/via.md`、`validation/fixed.md`、`application/overview.md`、`application/developer-guide.md`。未追跡: `.vscode/` (着手前から)、`docs/plans/15j-integration-result.md`、`engine/src/test/.../application/BuildPipelineIntegrationTest.java`、`BuildPipelineReproducibilityTest.java`、`BuildPipelineReproducibilityProbe.java` |
| 生成物の混入 | なし。`engine/target/` は Git 管理外 (`git status` に現れない)、`/tmp/libavoid-server*.exe` はリポジトリ外 (`/tmp/opencode` 配下とシステムの一時ディレクトリにのみ) |
| コンパイル警告 | なし |

## 15. 受入試験 (2) 旧契約の残存確認

grep による。対象は本番コード (`engine/src/main`)、試験コード (`engine/src/test`)、`engine/README.md`、`docs/design/engine/**`、`.opencode/`。

| 旧契約 | コード (本番・試験) | 現行説明 (設計書・開発ガイドの現行の節) | 分類 |
|---|---|---|---|
| 15b の廃止型 `RoutingShape`、`Obstacle`、`PassableNode` | 0 件 (`edgeObstacles` は `RoutingPlan` の成分名で型ではない) | 更新済み: `engine/README.md` の「実装済みの動作」の 2 行 (`RoutingRequest` の構築時検査、図形の型分離と余白 → 「図形は 1 つの型 `Node` と余白」)。`RoutingShapeTest` は存在しない試験名だった → `NodeTest` と `RoutingRequestTest` の試験名に | 更新した |
| 旧 `z >= 0` (ADR-0016 決定10) | 0 件 | 更新済み: 索引「全体」の行 (→ 辺ごとの `shape.z > flow.z`)。既に「なくなった」「改訂」と説明していた: `layout/developer-guide.md` の備考、`layout/overview.md` の関連資料、`engine/README.md` §2 の「描画順」の段落 | 更新した |
| ラベルを障害物にする例 (`PlacedLabel.ink()` を `Obstacle` にする、ラベルを回避する) | 0 件 (`RoutingFixtures.LABEL` は 15b で注釈に改名済み) | 更新済み: `PlacedLabel` の Javadoc (「application が障害物にするかどうかを別途判断する」→「見出しを含むラベルは配線の障害物にしない (ADR-0019 決定1)」)、`labels.md` の「しないこと」の表と備考 (「ラベルを障害物にするかどうか (application。ADR-0014 の検討事項)」→ ラベルは障害物にしない、`area` も `ink` も配線の入力にならない)、`engine/README.md` の「未検証」の 13e-2 の項 | 更新した |
| FIXED を他辺が回避する・「極力回避は未決定」・「回避対象」 | 0 件。試験は FIXED を `fixedRoutes` に渡さないことを検査 (`BuildPipelineIntegrationTest` 251 行、`RoutingPlannerTest` 208・225 行) | `engine/README.md` §3 の mermaid 図に `F -->|回避対象| G` は既になかった (15b と 15c のコミット `b0457bd` で消えていた)。§3 の段落、§2 の FIXED の行、`routing/overview.md` の 1.4 と 3.1、`contract.md` の固定経路の節と関連資料、`developer-guide.md` と `libavoid.md` の備考、索引の layout の行は既に ADR-0020 決定2 になっていた。今回更に: `engine/README.md` §2 の FIXED の行 (`fixedRoutes` に含める → 登録しても配線結果は変わらず、現行の配線計画は空にする)、`fixed.md` の `toFixedRoute()` の位置付け (検査済み経路を `fixedRoutes` へ渡す型 → 便宜メソッド。現行の application は入れない)、`contract.md` の `UNSUPPORTED_CONSTRAINT` の行 (application が同じ種別で集約する → FIXED は FIXED_VALIDATION に変換) | 更新した |
| 「application は未実装」「diagram と application は未実装」 | — | 更新済み: `engine/README.md` §2 の application の行 (ビルドの入口、経路の統合は未着手 → 実装済み、`(未着手) BuildResult` → 実装済みの型に)、§2 の「経路を辺 ID でまとめ、辺ラベル配置へ渡す制御は未着手」、VIA の行の「validation と Scene への渡し方は未着手」→ Scene のみ、`layout/overview.md` の 1.2 (「ルーターの呼び出し以降は未実装」→ 工程 3〜6 は実装済み)、`via.md` の「application は未実装で」、`routing/overview.md` の 1.2 (「validation (WARNING の `Diagnostic`) と Scene (DEBUG カテゴリ) へ渡す (両層は未実装)」→ ROUTING の WARNING に変換。Category は ADR-0016 決定7 で廃止) と 4.1 (旧設計の F1 の例 → 現行の例)。diagram・registry・scene・render・cli は未実装のまま | 更新した |
| 「辺ラベルの配置は未着手」「配置領域の auto は未着手」 | — | 辺ラベルの配置は既に実装済みの説明 (`engine/README.md` の 13 の節の未着手の案内に 15d への案内を追加)。配置領域の auto は未着手のまま (`layout/overview.md` の 1.4、索引、`overview.md`) | 更新した / 維持 |
| 「同じポートに戻る自己ループは UNSATISFIABLE_CONSTRAINT になる」 | 試験名 `同じポートに戻る自己ループの長さ0の応答はUNSATISFIABLE_CONSTRAINT` は模擬応答の試験 (正しい) | 実プロセスではグラフ全体の `PROTOCOL_ERROR` と既に記録済み (`routing/overview.md` 6.3、`libavoid.md` 備考、`developer-guide.md` 備考)。`engine/README.md` の「未検証」の自己ループの項を 15c の実測に合わせて更新 | 既記録 / 更新した |
| 「結合は未実施 (最後のタスク)」「結合試験で確認する」 | — | `application/developer-guide.md` の備考 5 項、`application/overview.md` の備考に結合の行を追加、`edge-labels.md` の斜線の備考、`engine/README.md` の「未検証」の 13e-2・15f・15g・15h・15i の項 | 更新した |
| 「図全体の出力可否 (ERROR がある辺を除いて図を出力するか) は未決定」 | — | `fixed.md` の備考と `engine/README.md` の「未検証」→ ADR-0021 決定2・ADR-0022 決定4 で決定済み (ERROR が 1 件でもあれば SVG を出さない)。SVG 出力の抑止は render 未実装のため未確認 | 更新した |

**過去の実測記録として残した箇所 (書き換えていない)。** いずれも日付つきの節で、当時の記録である。

| ファイル | 箇所 | 残っている内容 |
|---|---|---|
| `engine/README.md` | 「試験結果 (2026-12-29)」の表 | `RoutingRequest` 16 (種類をまたぐ図形IDの重複)、`RoutingShapeTest` 6 |
| `engine/README.md` | 「ADR-0006 の実装と実測 (2026-12-28)」の B-06 の表 | 「Obstacle、余白 20」の行 (15b の節が参照している) |
| `engine/README.md` | 「ID の採番・名前空間・互換性 (10、2026-12-30)」 | `Node` と `Obstacle` の `diagnosticId()` |
| `engine/README.md` | 「Layout の設計と実装 (13、13e、2026-12-31)」の設計の段落 | 「図形の `z >= 0` を障害物の選別条件とする。配線API (…図全体で共有する `shapes`) は変えない」(ADR-0016 時点の設計) |
| `engine/README.md` | 「VIA の実装 (12、2026-12-31)」の「application への接続点」 | 「application は未実装 (diagram、layout も未実装)。…`Routed.warnings()` を validation (`Diagnostic` WARNING) と Scene (デバッグ表示) へ渡す」 |
| `engine/README.md` | 「ELK Libavoid とネイティブ実行ファイル」の「連携方式」 | 「交差は許容しつつ極力回避」を表現する手段はない (ADR-0003 の根拠) |
| `engine/README.md` | 「試験結果 (2026-12-29)」の `UNSUPPORTED_CONSTRAINT` の行 | 「application は未実装 (ADR-0002 決定10 の旧設計…)」 |
| `engine/README.md` | §6 の実装状況の段落の経緯の部分 | 「図形の型分離 (`RoutingShape` / `Node` / `Obstacle`)…は 2026-12-28 に実装した」(15b で廃止したことを同段落と 15b の節が説明している) |
| `engine/README.md` | 15f・15g・15h・15i の節 | 「実際の libavoid との結合は最後のタスクで行う」「結合は未実施」(当時の記録。15j の節が結果を記録) |
| `docs/design/engine/routing/contract.md` | 備考の「図形を 1 つの型 (`Node`) に統一する前は…」 | 廃止前の 2 型の説明 (廃止の説明として正しい) |
| `docs/design/engine/validation/fixed.md` | 「コードは 6 つ。旧 `FIXED_END_NOT_CONNECTABLE`…」 | 削除の理由の説明 (正しい) |
| ADR 本体 (`docs/adr/0002`、`0006`、`0016` など) | — | 改訂元の決定 (ADR-0018〜0023 が差分で改訂。編集していない) |

**開発担当管理下 (.opencode)。未修正。**

| ファイル | 行 | 残っている旧規約 |
|---|---:|---|
| `.opencode/skills/pdk-engine-dev/SKILL.md` | 33 | 初回 PoC の手順「障害物なしの対照ケースと、ラベルを独立した非接続の障害物にしたケースを実行する」(ADR-0019 決定1 で除外) |
| `.opencode/skills/pdk-engine-dev/SKILL.md` | 43 | 「図形の `z >= 0` を application が障害物の選別に使う (ADR-0016 決定10)」(ADR-0018 決定1 で `shape.z > flow.z` に改訂) |
| `.opencode/agents/developer.md` | 21 | 「描画順と図形の障害物判定には z を使い、図形は `z >= 0` を障害物とする (ADR-0016)」 |

### 設計書の見出しアンカーの「・」の混在 (15c の指摘)

`14-15-progress.md` に挙がっていた `#座標・境界` などの「・」の有無の混在は、今回は対応していない (GitHub の挙動が未確認のままで、リンク切れは報告されていない)。索引から `via.md#座標・境界` へのリンクは 1 件。

## 16. 受入試験 (3) 停止条件と試験名の対応

停止条件は ADR-0022 決定4 の表と `application/overview.md` の「5.2 停止条件」による。試験名は `grep -n "void "` で確認した (記号は `_` に置き換えた実際の名前)。「実プロセス」の列は今回の `BuildPipelineIntegrationTest` で確認したかどうか。

| 停止条件 | プロセスなしの試験 (偽のルーター) | 実プロセス (P1) |
|---|---|---|
| 配置の ERROR で配線計画・FIXED 検査・探索・辺ラベル配置を呼ばない (後続 0 回) | `BuildPipelineTest#図形2件の配置失敗で全配置診断を返し_配線計画もFIXED検査も探索も辺ラベル配置も呼ばない` | 未確認 (P1 に配置に失敗する図形がない) |
| FIXED の ERROR で探索 0 回・辺ラベル 0 回、FIXED 検査の診断だけを返す | `BuildPipelineTest#FIXEDのERRORで探索0回_辺ラベル0回_配置診断はなくFIXED検査の診断だけを返す`。ERROR の収集は `FixedGateTest#複数の形式不成立と明示方向の矛盾を_1辺で複数_複数の辺とグループで同時に収集する` | 未確認 (P1 の flow-002 は診断なしで通過。`BuildPipelineIntegrationTest#共通例P1_実プロセスで…` で FIXED の経路が元の点列で `routes` に入ることだけ確認) |
| FIXED の禁止領域への侵入の WARNING で続行し、経路とラベルを公開する | `BuildPipelineTest#警告だけなら次工程へ進み_経路とラベルを公開する_FIXED侵入_VIAの警告_辺ラベルの不足`。警告だけの辺は `FixedGateTest#共通例P1_Nの本体を横切るflow_002はNの警告だけを出し_Pの内部を通っても警告にならない`、`#共通例P1_接続元Tの余白の中で折れるflow_002はTの警告になる_端点の図形もtrueなら余白を検査する`、`#異なるzのFIXED_2本が同じ図形の本体を横切ると_図形のzより下の辺だけに侵入警告が出る_警告の対象は辺だけ`、`#trueの図形の余白だけを横切るFIXEDは警告になり_通過可能な辺は同じ経路でも余白を検査しない`、`#許される斜線と折れ点なしは診断なし_警告だけの辺は座標を変えずに経路として返す` | 未確認 (P1 の flow-002 は N に触れない) |
| グラフ全体の失敗で即時中断 (後続グループを呼ばない。ERROR は 1 件) | `RoutingExecutorTest#共通例P2_呼び出しは2回で要求3は呼ばれず_整列後のERRORはTIMEOUT_次にNO_ROUTE_未実行グループは0件_先行するWARNINGは保持_経路は公開しない`、`#先頭グループの全体失敗なら呼び出しは1回で中断する_診断は1件で原因種別ごとに同じ扱い_経路は空`、`#最後のグループの全体失敗でも全グループは呼ばれ_中断として_それまでの辺失敗と警告を保持する`。入口は `BuildPipelineTest#共通例P2_辺失敗とグラフ失敗で辺ラベル配置は0回_整列後はTIMEOUT_NO_ROUTE_REVISIT_経路とラベルは公開しない` | 未確認 (失敗の注入は偽ルーター。外部障害に依存させない) |
| 辺単位の失敗だけなら最後のグループまで実行し、失敗を集約する | `RoutingExecutorTest#辺失敗だけなら最後まで実行する_全グループが呼ばれ_辺失敗を集約し_経路は公開しない`、`#辺失敗の種別で継続規則を変えない_どの種別でも次のグループを呼ぶ`。入口は `BuildPipelineTest#辺失敗だけでもグラフ失敗だけでも辺ラベル配置は0回`、`#共通例P2_…` | 未確認 (同上) |
| 配線の ERROR で辺ラベル配置を呼ばない (0 回) | `BuildPipelineTest#共通例P2_…`、`#辺失敗だけでもグラフ失敗だけでも辺ラベル配置は0回`、`#FIXEDのERRORで探索0回_辺ラベル0回_…` | 未確認 (同上) |
| 辺ラベルの不成立 (フォントが読めない、座標を表せない) は ERROR で、経路とラベルを公開しない。他の辺の配置は続ける | `BuildPipelineTest#辺ラベルの不成立はERRORで_他の辺は配置を続けるが_経路とラベルは公開しない` | 未確認 (不成立は `EdgeLabelPlacer` に同梱フォントがない場合などで、実プロセスでは起こさない) |
| 辺ラベルの配置スペース不足・斜線の WARNING で続行する | `BuildPipelineTest#警告だけなら次工程へ進み_…_辺ラベルの不足`、`#配置可能な線分がない辺はラベルを持たず警告だけ_経路は公開する` | 未確認 (P1 は警告 0 件) |
| FIXED だけの図は探索 0 回でラベルは配置される | `BuildPipelineTest#FIXEDだけは探索0回でラベルは配置される`、`RoutingExecutorTest#探索グループがなければルーターを呼ばない_FIXEDだけと辺なしなら空の結果_空の要求のグループも呼ばない`、`FixedGateTest#FIXEDだけで成功すれば探索なしで全経路を後続に渡せる` | 未確認 (P1 は AUTO・VIA を含む) |
| 辺なしなら全工程を素通りする | `BuildPipelineTest#辺なしは全工程を素通りする_探索も辺ラベル配置も呼ばない`、`RoutingExecutorTest#探索グループがなければルーターを呼ばない_…`、`FixedGateTest#FIXEDがなければ素通りする_診断は0件でゲートが開き_経路は空` | 未確認 |
| ラベルなしなら辺ラベル配置は 0 回で経路は全辺分返る | `BuildPipelineTest#ラベルなければ辺ラベル配置は0回_経路は全辺分返る` | 一部確認 (P1 の flow-003 はラベルなしで `labels()` のキーに入らず、`routes()` には入る。`BuildPipelineIntegrationTest#共通例P1_辺ラベルは_AUTO_VIA_FIXEDとも確定経路から計測される`) |
| 止まっても診断は失われず、`routes` と `labels` は空 | `BuildPipelineTest#図形2件の…`、`#FIXEDのERRORで…`、`#共通例P2_…`、`#結果は不変で_経路のないラベルやERROR時の経路は持てず_写像は辺ID順に並ぶ` | 未確認 (P1 で止まらない) |
| 成功時は全工程を実行し、AUTO・VIA・FIXED の経路を辺 ID でまとめ、ラベルを確定経路で計算する | `BuildPipelineTest#成功時はAUTO_VIA_FIXEDいずれのラベルも確定経路で計算する_点列はルーターの経路と元の点列と同一`、`#経路は配置済みの全辺を過不足なく辺ID順に持つ_ラベルは配置できた辺だけ` | **確認** `BuildPipelineIntegrationTest#共通例P1_実プロセスで全辺を配線し_端点_方向_禁止領域_必須点_固定経路_診断を検査する`、`#共通例P1_辺ラベルは_AUTO_VIA_FIXEDとも確定経路から計測される` (ルーター 2 回、ラベル付き 3 辺、診断 0 件) |
| 入力の列挙順に依らない (グループの辺順、`Node` の順序、診断の整列) | `BuildPipelineTest#診断は表示順に整列済みで不変_hasErrorsは診断から導く`、`#成功時の診断は表示順に整列済み_収集順とはROUTING内の並びが異なる`、`RoutingExecutorTest#経路の写像は辺IDの辞書順に並べる_呼び出しの順ではない`、`FixedGateTest#経路は辺IDの辞書順に列挙し_診断はグループ順_辺ID順_検査順で集める_入力の順序に依らない`、`RoutingPlannerTest#入力の列挙順を逆にしても…` | **確認** `BuildPipelineIntegrationTest#入力を逆順にしてもグループの辺順と診断は同じ_経路の点列とラベルは記録する`、`BuildPipelineReproducibilityTest#別JVMを2回起動すると_P1のグループ_経路_ラベル_診断が一致する` |

**Scene 以降の検査 (後続の受入条件。今回は対象外)。** 実装計画「後続に渡す範囲」による。

| 後続工程 | 受け取るもの・確認事項 | 対応する停止条件・検査 |
|---|---|---|
| Scene | 解決済みモデル、配置結果、確定経路、辺ラベル。図形・辺は z と ID の順、ラベルは最後 | 工程 7。`BuildResult` の `input`・`layout`・`routes`・`labels`・`diagnostics` を受け取る |
| Scene 幾何検査 | ラベル対配線・ラベル同士を警告。線幅、境界接触、自身の辺、重複警告の扱いを決める | 工程 8。ADR-0022 決定4「辺ラベルの空間不足や重なりの警告のみ → 警告を保持し、SVG 生成を続行」。P1 の flow-003 と flow-004 の重なり (§8) は辺どうしなので対象外 |
| render・出力 | 既存の改行と座標を維持する。ERROR 時の出力抑止と WARNING 時の継続をファイルで検証する | 工程 9〜10。ADR-0021 決定2「配線失敗が 1 件でもあれば SVG を生成しない」のファイルでの確認 |

## 17. 設計書の同期 (手順 4)

更新した箇所 (変更前の要旨 → 変更後の要旨)。設計書にタスク番号は書かず、結果書へのリンクはファイル名だけとした (`grep -rn -c -E '14a|15[a-j]' docs/design/engine --include=*.md | grep -v ':0$'` は、結果書へのリンクを含む行だけが残ることを確認)。

| ファイル | 節 | 変更前 | 変更後 |
|---|---|---|---|
| `docs/design/engine/README.md` (索引) | 冒頭の案内 | 結果書の例に結合試験がなかった | 結合試験の結果書へのリンクを追加 |
| 同 | 「全体」の行 | 障害物の選別 (`z >= 0`)、ADR-0016、主要な型なし | 辺ごとに `shape.z > flow.z` (図形とコンテナ、等しければ通過可能、ラベルと辺は障害物にしない)。ADR-0016 決定10 を ADR-0018・0020 が改訂。`RoutingPlanner` とその試験 |
| 同 | application (利用者向け) の導入 | 結合試験に触れていない | 実プロセスでの結合を確認したことを追加 |
| 同 | application (利用者向け) の表 | 2 行を追加 | 「実プロセスでビルドの入口を通す」(`BuildPipelineIntegrationTest`、`BuildPipelineReproducibilityTest`) と「工程ごとの停止条件を確認する試験」(`BuildPipelineTest`、`RoutingExecutorTest`、`FixedGateTest`) |
| `docs/design/engine/overview.md` | 「その他のパッケージ」の `application` | ビルドの入口まで実装済み | 実プロセスでの結合を確認したことを追加 |
| `layout/overview.md` | 1.2 の末尾 | 配線計画まで実装済み、ルーターの呼び出し以降は未実装 | 工程 3〜6 は実装済み、実プロセスでの結合も確認済み |
| 同 | 1.4 の「配置に必須の情報が欠けたまま SVG を出力しない」 | 呼び出し側 (application、未実装) | application のビルドの入口が ERROR で配線以降を呼ばない (実装済み)。SVG 出力の抑止は render 未実装のため未確認 |
| `layout/labels.md` | 「責務と境界」の表 | ラベルを障害物にするかどうか、配線の余白、ラベルが接続点を覆う場合の扱い (application。ADR-0014 の検討事項) | 配線の余白は application が `Node.margin` へ渡す。ラベルは障害物にしない (`area` も `ink` も配線の入力にならない)。重なりは Scene 幾何検査 (未実装)。接続点を覆う場合の扱いは未決 |
| 同 | 備考 | 障害物選別への `ink` の利用は application の設計で決める | ラベルは障害物にしない。配線計画は `Node` に本体と余白だけを渡す (実装済み)。重なりは警告で知らせ修正は作図者 |
| 同 | 関連資料 | ADR-0014 (障害物の選別) | ラベルは ADR-0019 決定1 で除外と追記 |
| `layout/edge-labels.md` | 備考の斜線 | 実配線で起きるかは未確認 | 実配線の経路を渡した結合で 3 辺とも警告なし。実図の規模では未確認 |
| `routing/overview.md` | 1.2 の段落 | VIA の警告は validation (WARNING の `Diagnostic`) と Scene (DEBUG カテゴリ) へ渡す (両層は未実装) | application が ROUTING の WARNING に変換し整列する (実装済み)。Scene は未実装 |
| 同 | 4.1 の `Failed` の説明 | F1 (application が未対応と判定) の `UNSUPPORTED_CONSTRAINT` を保持する例 | routing の呼び出し前の診断と先行する要求の失敗・警告を保持する (ADR-0021 決定2)。F2 の `INVALID_ENDPOINT` と要求 2 の `TIMEOUT` の例 |
| `routing/via.md` | 「責務と境界」 | application は未実装で、接続点は開発ガイドの「application への接続点」 | application は配線計画で `RoutingRequest` を組み、グループ実行で渡し、警告を変換する (実装済み)。実プロセスでの結合で再探索・警告なし |
| `routing/contract.md` | エラーの表の `UNSUPPORTED_CONSTRAINT` | routing が判定できない指定は application が配線を呼ぶ前に判定し、同じ種別で集約する | VIA の起動前拒否は routing の内側で別の種別。FIXED の検査結果は FIXED_VALIDATION に変換し、この種別には集約しない |
| `validation/fixed.md` | 契約の `FixedEdge` | `toFixedRoute()` で検査済みの固定経路を `RoutingRequest.fixedRoutes()` へ渡す型を作る | `toFixedRoute()` は `FixedRoute` を返す便宜メソッド。登録しても配線結果は変わらず、現行の application は入れない (ゲートが点列を変えずに確定経路にまとめる) |
| 同 | 備考 | 図全体の出力可否は未決定 | application が決める。ERROR なら配線前に停止し SVG を出さない (ADR-0022 決定4、ADR-0021 決定2)。SVG 出力の抑止は render 未実装のため未確認 |
| 同 | 備考 | RoutingSpec から `FixedEnd` を作る処理は application の責務で範囲外 | ゲートが `PlacedEdge` と `EdgeSpec` から組み立てる (実装済み)。diagram が `EdgeSpec` を作る処理は未着手 |
| 同 | 関連資料 | ADR-0020 まで | application 開発者向けへのリンク、ADR-0021 決定2、ADR-0022 決定2 の工程 4 と決定4 を追加 |
| `application/overview.md` | 7. 備考 | 結合の行がない | 「実プロセスでの結合」の行 (確認済みの内容と未確認) を追加 |
| 同 | 8. 関連資料 | 結合試験の結果書がない | 結合試験の結果書へのリンクを追加 |
| `application/developer-guide.md` | 備考 (配線計画・ゲート・グループ実行・ビルドの入口) | 「結合は未実施 (最後のタスク)」「実プロセスでの見え方は結合試験で確認する」 | 実座標の P1 で確認した内容 (要求の辺順、呼び出し 2 回、4 辺・3 ラベル、逆順入力・別 JVM) と残る未確認 (失敗の注入は偽ルーター、ゲートが閉じた図、実図の規模、原本からの入力) |
| 同 | 備考 (診断の見え方) | 結合試験で確認する | P1 では診断 0 件のため実プロセスでの見え方は未確認のまま |
| 同 | 関連資料 | 結合試験の結果書がない | 結合試験の結果書へのリンクを追加 |
| `engine/README.md` | §2 の application の行 | ビルドの入口、続行・停止の制御、経路の統合は未着手。`(未着手) … BuildResult` | ビルドの入口は実装済み、実プロセスでの結合を確認。`BuildPipeline` 等を実装済みの型に |
| 同 | §2 の段落 (配線方式の振り分け) | 経路を辺 ID でまとめ、辺ラベル配置へ渡す制御は未着手 | ビルドの入口で実装、実プロセスでの結合を確認。Scene への渡し方は未着手 |
| 同 | §2 の VIA の行 | validation と Scene への渡し方は未着手 | Scene への渡し方は未着手 |
| 同 | §2 の FIXED の行 | 変更せず Scene へ渡す。`fixedRoutes` に含め、`edges` から除く (回避に使わない) | 変更せず確定経路として辺 ID でまとめる。`edges` から除き、探索にも他の辺の障害物にも入れない (ADR-0020 決定2)。`fixedRoutes` に登録しても結果は変わらず、現行の配線計画は空にする |
| 同 | §3 の mermaid 図 | FIXED と配線結果が直接 Scene へ。辺ラベルの配置がない | 確定経路を辺 ID でまとめる → 辺ラベルの配置 → Scene。配線方式の振り分けに辺ごとの障害物の判定、自動配線に障害物集合ごとのグループを明記 |
| 同 | §3 の段落 | 工程ごとの停止の説明がない | 工程 3〜6 は `BuildPipeline` が制御し、工程ごとに ERROR なら次を呼ばない (ADR-0022 決定4) の説明を追加 |
| 同 | §6 の実装状況 | 15i まで | 15j の文を追加 |
| 同 | §6 の表 (実装済みの動作) の 2 行 | `Node` と `Obstacle` をまたぐ重複、図形の型分離 (`RoutingShapeTest`) | `obstacle` の真偽は区別しない。図形は 1 つの型 `Node` と余白 (ADR-0020 決定3。`NodeTest`) |
| 同 | コマンドの節 | 結合試験は 6 クラス | 8 クラス (100 件) |
| 同 | 13 の節の未着手の案内 | 配線計画への案内だけ | 辺ラベルの配置 (15d) への案内を追加 |
| 同 | 「未検証」 | `PlacedLabel.ink()` を `Obstacle` にした実図の配線、z の境界 (−1 と 0)、負の z の接続先は application の設計時に確認、結合は 15j で行う/未実施 (最後のタスク)/結合試験で確認する、自己ループは模擬応答だけ、図全体の出力可否は未決定 | 対象外 (ADR-0019 決定1)、`shape.z > flow.z` で等しければ通過可能、ADR-0020 決定1 で決定済み (15c で実確認)、実座標の P1 で確認した内容と残る未確認、15c の実測 (同じポートは `PROTOCOL_ERROR`)、ADR-0021・0022 で決定済み |
| 同 | 15j の節 (新設) | — | 結合試験の結果、実座標、既知の制約、文書の同期、停止条件と試験名の対応 (§14〜§16 と同じ内容) |

## 18. 変更した契約

なし。本番コードの変更は `PlacedLabel` の Javadoc 1 箇所 (「application が障害物にするかどうかを別途判断する」→「見出しを含むラベルは配線の障害物にしない (ADR-0019 決定1)」) で、ADR-0019 決定1 の文言に合わせただけ。公開 API の型・シグネチャ・試験の期待値は変わっていない (810 件が同じく成功)。ADR は作成も編集もしていない。

## 19. 後続タスクへの引継ぎ

実装計画「後続に渡す範囲」に沿う。いずれも未実装で、今回は設計書の「未実装」を維持した。

- **Scene。** `BuildResult` の `input` (ID の対応。現行は `BuildInput` で、diagram 実装後は解決済みモデルからの変換を application に加える)、`layout` (`LayoutResult`)、`routes` (辺 ID 順、配置に成功した全辺。FIXED は元の点列、AUTO・VIA はルーターの経路)、`labels` (辺 ID 順、配置できた辺だけ。`EDGE_LABEL_NO_USABLE_SEGMENT` の辺は入らない)、`diagnostics` (整列済み。ERROR があれば `routes` と `labels` は空) を受け取る。描画順は z の昇順、同値なら ID 順、ラベルは最後 (ADR-0019 決定1、ADR-0022 決定2 の工程 7)。P1 では 4 辺・3 ラベル・診断 0 件で揃った。
- **Scene 幾何検査。** ラベル対配線・ラベル同士を警告する (ADR-0019 決定3)。線幅、境界接触、自身の辺、重複警告の扱いを決める (`application/overview.md` の備考の未決点)。P1 で見えた「別グループの辺どうしの重なり (flow-003 と flow-004)」は辺どうしなので、ADR-0019 決定3 の警告対象には当たらない。扱うかは Scene 幾何検査の設計で決める。
- **render・出力。** 13e-2 の改行と座標を維持する。ERROR 時の出力抑止と WARNING 時の継続をファイルで検証する (ADR-0021 決定2、ADR-0022 決定4)。`BuildResult.hasErrors()` で判断できる。
- **registry・diagram・cli。** 試験入力 (P1 の `BuildInput`) を実際の解決済みモデルへ接続する。diagram は `EdgeSpec` の明示方向を side として渡し (ゲートが `sourceSide` / `targetSide` の null で判別)、z・余白・辺ラベルの条件を `BuildInput` の写像へ供給する (余白の型の既定値は未決)。原本から SVG まで通し、診断の順序を保って整形する。
- **developer 担当 (ADR)。** `14-15-progress.md` の「developer 担当の引継ぎ事項 (ADR)」の 6 点 (ADR-0019・0006・0010・0011・0003・0016 の差分) はこのタスクでは変更がない。追加の引継ぎ: `.opencode/` の 2 ファイルの旧規約 (§15) の修正。設計書の見出しアンカーの「・」の混在は未対応。

## 20. 変更ファイル (後半)

- `engine/README.md` (§2、§3、§6、コマンドの節、13 の節の案内、15j の節、未検証)
- `engine/src/main/java/io/github/tsuyoshioiwa/pdk/layout/PlacedLabel.java` (Javadoc 1 箇所)
- `docs/design/engine/README.md`、`docs/design/engine/overview.md`
- `docs/design/engine/layout/overview.md`、`layout/labels.md`、`layout/edge-labels.md`
- `docs/design/engine/routing/overview.md`、`routing/contract.md`、`routing/via.md`
- `docs/design/engine/validation/fixed.md`
- `docs/design/engine/application/overview.md`、`application/developer-guide.md`
- `docs/plans/15j-integration-result.md` (本文書の §12 以降、ヘッダー、§10・§11 の一部)

前半の変更ファイルは §9。`.vscode/`、`docs/plans/14-15-progress.md`、`docs/adr/`、`.opencode/`、`engine/src/test` は変えていない。git add・commit はしていない。スクリプトによる一括置換は使っていない (編集はすべて箇所ごとの手作業)。

## 21. 実行したコマンド (後半)

```sh
mvn -f engine/pom.xml clean verify            # 810 件、失敗 0、エラー 0、スキップ 0
mvn -f engine/pom.xml javadoc:javadoc         # 16 warnings (すべて validation)
git diff --check                              # 指摘なし
git status --short
git log --oneline a9f393a..HEAD | cut -c1-120
grep -rl '@Tag("integration")' engine/src/test/java
grep -n "void " engine/src/test/java/io/github/tsuyoshioiwa/pdk/application/{BuildPipelineTest,RoutingExecutorTest,FixedGateTest,BuildPipelineIntegrationTest,BuildPipelineReproducibilityTest}.java
grep -rn -c -E '14a|15[a-j]' docs/design/engine --include=*.md | grep -v ':0$'   # 結果書へのリンクを含む行だけ
# 旧契約の検索 (件数・ファイル名・短いプレビューだけを表示)
grep -rn "z >= 0" docs/design/engine engine/README.md engine/src/main
grep -rn -E "RoutingShape|\bObstacle\b" docs/design/engine engine/README.md
grep -rn -E "回避対象|極力回避|ink\(\)|ラベル(を|は)(障害物|回避)" docs/design/engine engine/README.md
grep -rn -E "\bRoutingShape\b|\bObstacle\b|PassableNode|回避対象|極力回避|z ?>= ?0" engine/src --include=*.java
```

## 22. 未検証事項 (後半)

- 実プロセスでの停止条件 (§16 の「未確認」の行)。配置の ERROR、FIXED の ERROR と侵入の WARNING、グラフ全体の失敗、辺失敗、配線の ERROR、辺ラベルの不成立と不足の警告は、実プロセスでは起こさせていない (偽ルーターとプロセスなしの試験で確認)。
- Scene 以降 (Scene、Scene 幾何検査、SVG 出力、ERROR 時の出力抑止、WARNING 時の継続)。後続の受入条件 (§16 の末尾の表)。
- 原本 (diagram) からの入力。P1 の入力は解決済み相当 (`BuildInput` を手で組んだ)。
- 実図の規模でのグループ数 (相異なる障害物集合の数) と外部プロセスの起動回数、所要時間、flow-003 の迂回の見え方の品質。
- `.opencode/` の 2 ファイルの旧規約は未修正 (開発担当)。設計書の見出しアンカーの「・」の混在は未対応。
- 設計書にリンクした結合試験の結果書 (本文書) は未コミット。コミットは管理側が行う。
