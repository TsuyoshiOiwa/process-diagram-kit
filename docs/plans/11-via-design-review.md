# 11　VIA の正式仕様と配線方式を決めた結果

- 作成日　2026-12-30
- 改訂　2026-12-30 (同日、採用確定前のレビュー)。ADR-0012 の改訂に合わせて次を変えた。(1) §5 の再探索を「試行 1 の結果による 3 分類 (retryTargets / protectedEdges / excludedEdges)」「採用条件 (全 clean かつ退行なし)」「最良の試行の公開」「退行だけの試行での前進」「候補の逐次生成」に書き直し、実プロセスの追跡 (Q8) と脚本化した追跡 (S1〜S6) を加えた。(2) §4.2 の座標の根拠を訂正した。初版の「0.5 は各帯の刻みの整数倍」「−0.5 → 6 桁 → +0.5 → 6 桁」は誤りで、ELK は `Double.toString` で座標を書くので丸めは server の出力の 1 回だけ。机上の走査 (12,578 点) と実プロセス (Q7、22 点) で 1 回の丸めの判定と一致することを確認した。(3) §2.3 の「試作との差」の記述を訂正し (3 行)、始点・終点と同じ地点の必須点を位置によらず拒否することにした (Q9)。(4) §3.2 の方向の判断表の垂直条件を「|Dy| > |Dx|」に直した。(5) §5.2 の所要時間を「実測からの見積もり」と「理論上の上限」に分けた。(6) §7 の P04・P08 にレビューで要望のあった試験を加えた。(7) §10 にレビューへの対応をまとめた。
- 対象　`develop`。着手時の HEAD は `1731b3e` (09c 完了。計画の起点 `3bdcbe9` からの差分は 09c の 4 コミット)。作業ツリーには 10 (ID 方針) の未コミットの文書があり、そのまま保持した。計画は [11-via-design.md](11-via-design.md)
- 範囲　設計判断の記録まで。変更したのは `docs/adr/0012-via-routing.md` (新設)、本書、`engine/README.md` の参照と VIA の箇所。`engine/src/main`、`engine/src/test`、`pom.xml`、入力データは変わっていない (`git diff --stat -- engine/src engine/pom.xml examples works schemas lib` が空)。調査に使った一時試験 (§8 の Q1〜Q9) と使い捨てのプログラム (§8 の `RoundProbe`、`SearchSim`) は出力を記録して削除した
- 環境　Linux 6.18.58.1-microsoft-standard-WSL2 x86_64、AMD Ryzen 7 5700X、OpenJDK 21.0.2 (GraalVM CE 21.0.2+13.1)、Maven 3.9.9、ELK 0.12.2 (同梱の libavoid-server v0.3.1 Linux 版)。09a〜10 と同じ
- 成果物　[ADR-0012](../adr/0012-via-routing.md)、本書 (判断 §0、API 例 §1、判断表 §2、展開〜再検査の条件 §3、座標 §4、再探索 §5、具体例 §6、12 の試験表 §7、調査のコマンドと結果 §8、未検証 §9、レビューへの対応 §10)

## 0. 判断

計画の 5 つの作業を実施し、ADR-0012 を採択した (同日のレビューで改訂)。本番コード・依存・入力データの変更はない。基準の `mvn -f engine/pom.xml clean verify` は **379 件、失敗 0、エラー 0、スキップ 0** (10 と同じ)。

| 論点 | 採用した案 | 根拠 (抜粋) |
|---|---|---|
| 公開契約 | `RouteRequest(edgeId, source, target, List<Point> viaPoints)`。3 引数は残す。空列 = AUTO。`RoutingRequest.edges` と結果契約は変わらない。必須点は頂点として保持 (決定1・2) | ADR-0002 決定2 が `viaPoints` を想定。既存の AUTO 呼び出し・試験がそのまま (順位 1・9・10) |
| 未対応判定 | application の一律拒否をなくす。`UNSUPPORTED_CONSTRAINT` は VIA を扱えない `EdgeRouter` 実装と方式未対応ピン (到達しない) だけ (決定3) | routing が対応したのに application が拒否するのは ADR-0002 決定10 の趣旨に合わない |
| 失敗の区分 | 例外 (null・非有限・宣言の重複) / 辺単位 (`INVALID_ENDPOINT`、`UNSATISFIABLE_CONSTRAINT`、`UNSUPPORTED_CONSTRAINT`) / グラフ全体 (既存の 5 種、初回も再探索中も個別結果なし) (決定3) | ADR-0002 決定5、ADR-0011 決定3 |
| 起動前検査 | 順序を固定。端点 (`INVALID_ENDPOINT`) → 必須点の入力不成立 (連続同一点、始点・終点と同じ地点 (位置によらない)、自ノード・接続先の本体内部、第三者の禁止領域の内部) → 座標の表現可能性 → 方式未対応ピン。1 辺 1 理由 (決定4・5) | 09c §1.3、09a §4、Q6、Q9 |
| 許容する必須点 | 境界上と自ノード・接続先の帯の中は起動前には拒否せず再検証 (出口規則)。非連続の再訪は自己重複の判定に任せる (決定5 の表) | 09 V06、V07、09a §7、Q1 |
| 展開 | A-line (0×1 または 1×0 と対向ピン) に固定。仮想要素は `routing.libavoid` の内部型 (決定6) | 09 V01 (0×0 は異常終了)、09a D01〜D04 (四方向で生の接合ずれ 0) |
| 方向 | 主軸規則。同値は水平、前後同位置は到着方向、それも 0 は西 → 東 (防御)。列挙順 `W>E, E>W, N>S, S>N`、必須点番号を外側 (決定7) | 09a §4 (15 入力中 12 が全探索の最良と一致)、Q1 |
| 送信 | n 点を n+1 区間、AUTO と同一グラフ、候補 1 回につき 1 起動。内部 ID は ADR-0011 決定6・7 (決定8) | 09 V12 |
| 復元 | 区間番号順、接合の一致、補線なし。欠落は `PROTOCOL_ERROR` (既存)、重複 (セクション 2 つ以上) も `PROTOCOL_ERROR` (12 で追加)、未知は観測不能 (決定9) | ADR-0003 決定2、09b B09 |
| 再検査 | 区間の局所検査と結合後検査に分ける。区間単位では禁止領域・出口規則・接続方向を見ない (決定10) | 09 V07 |
| 座標 | 「平行移動後に有効 6 桁で戻るか」を必須点の X・Y で判定し、戻らなければ `UNSATISFIABLE_CONSTRAINT`。丸めは server の出力の 1 回だけ (ELK は `Double.toString` で書く)。方向候補によらない。応答後の検査も残す。AUTO 端点は変えない (決定11) | 09a §5 (18 点)、Q5 (8 点)、Q7 (22 点)、机上の走査 12,578 点 |
| 自己重複 | 正の長さの重複は再探索の対象、解消しなければ失敗。点接触・自己交差・非連続の再訪は警告 (決定12) | 09a §6、09b §1 |
| 再探索 | 試行 1 の結果で 3 分類。retryTargets (自己重複の VIA) だけを並列ラウンドで 1 つずつ進める。採用条件は「retryTargets がすべて clean かつ protectedEdges に退行がない」。採用できなければ最良の試行 (退行なしで clean が最多、同数なら早い試行)。候補は必要になった時点で 4 進カウンタで生成 (全列挙・全件保持なし、候補総数を前提にしない)。起動数上限 16 (初回含む)。時間による打ち切りなし (決定13) | Q1・Q4・Q8、S1〜S6 |
| 警告 | `RouteResult.Routed(edgeId, route, List<RouteWarning> warnings)`、kind = `POINT_CONTACT` / `SELF_CROSSING` / `REVISIT`。application が validation・Scene へ渡す (決定14) | 警告は辺と経路に属し、1 辺 1 結果の契約の中に収まる |
| ELK の本採用 | 判断しない (ADR-0003 のまま)。実測環境は Linux 版 (決定15) | layout の座標仕様が固まるまで保留 |

## 1. API 例

現行 (`1731b3e`) の `RouteRequest` は 3 成分。本決定後は第 4 成分 `viaPoints` が加わり、3 引数のコンストラクターは残る。`RoutingRequest`・`RoutingResult` の形は変わらない。

```java
// 図形は A = [0, 80, 100, 60]、B = [400, 80, 100, 60]、ラベル GTW-001002.label = [190, 94, 120, 32] 余白 4
Endpoint aEast = new Endpoint(new NodeId("A"), new Point(100, 110), Side.EAST);
Endpoint bWest = new Endpoint(new NodeId("B"), new Point(400, 110), Side.WEST);

// AUTO (既存の呼び出し。変わらない。viaPoints は空)
RouteRequest f1 = new RouteRequest(new EdgeId("F1"), aEast, bWest);

// VIA。必須点は図全体の座標系、通過する順序。リストは不変コピー (後からの変更は結果に影響しない)
RouteRequest v2 = new RouteRequest(new EdgeId("V2"), aEast, bWest, List.of(new Point(150, 60), new Point(350, 60)));

// 空列は AUTO と同じ。routing は viaPoints() が空かどうかだけで区別する
RouteRequest f9 = new RouteRequest(new EdgeId("F9"), aEast, bWest, List.of());

// FIXED は別経路。edges には加えず、fixedRoutes に渡す (配線には使わない。ADR-0003 決定7)
FixedRoute f4 = new FixedRoute(new EdgeId("F4"), new Polyline(List.of(/* 6 点 */)));

RoutingRequest request = new RoutingRequest(
        List.of(nodeA, nodeB, label),
        List.of(v2, f1, v3),     // AUTO と VIA を混在させた入力順。結果はこの順で 1 辺 1 件
        List.of(f4));
RoutingResult result = router.route(request);
```

受け取り側。

```java
switch (result) {
    case RoutingResult.Completed completed -> {
        for (RouteResult r : completed.results()) {
            switch (r) {
                case RouteResult.Routed routed -> {
                    routed.route();      // 始点・必須点 (頂点)・折れ点・終点
                    routed.warnings();   // POINT_CONTACT / SELF_CROSSING / REVISIT。空もあり得る
                }
                case RouteResult.Failed failed -> failed.kind();   // INVALID_ENDPOINT / UNSATISFIABLE_CONSTRAINT / UNSUPPORTED_CONSTRAINT
            }
        }
    }
    case RoutingResult.Failed failed -> failed.kind();   // PROTOCOL_ERROR 等。個別結果はない
}
```

構築時の検査 (入力不変条件)。`viaPoints` が null、要素が null は `NullPointerException`。座標が非有限は `Point` の構築で `IllegalArgumentException` (既存)。辺 ID の重複 (AUTO・VIA・FIXED を通じて) は `RoutingRequest` の構築で `IllegalArgumentException` (ADR-0011 決定1・3)。連続同一点・始終点との一致・禁止領域の内部などは例外にせず、配線の時点でその辺だけの `Failed` にする (決定3・4)。

## 2. 判断表

### 2.1 公開契約の比較 (決定1)

| 観点 | (a) `RouteRequest` に `viaPoints` を持たせる (採用) | (b) 配線指定を sealed 型 (`Auto` / `Via`) に分ける |
|---|---|---|
| `RoutingRequest.edges` の型 | `List<RouteRequest>` (不変) | `List<EdgeSpec>` などに変更、または `RouteRequest` を sealed に |
| 結果の契約 (ADR-0002 決定5) | そのまま (1 辺 1 結果、入力順) | `RouteResult` も型で分けるか、辺 ID だけで対応付ける |
| 既存の AUTO 呼び出し | 3 引数コンストラクターで不変 | コンストラクターの追加・変更 |
| `LibavoidEdgeRouter` の走査 (`request.edges()`) | 不変 | 変更 |
| 空列の意味 | AUTO | 型で表すので空列はない |

ADR-0002 決定2「対応する時点で viaPoints を追加し、アダプター内で変換する」と `RouteRequest` の説明が (a) を想定していた。(b) は型で誤りを防げるが、現行の契約と試験の変更が広がる (順位 1・10)。

### 2.2 失敗の区分と起動前検査の順序 (決定3・4)

| 区分 | 対象 | 返し方 | 起動 |
|---|---|---|---|
| 入力不変条件 (例外) | `viaPoints` の null・要素の null、非有限座標、宣言の重複 | `NullPointerException` / `IllegalArgumentException` (ADR-0011 決定3) | 0 回 |
| 辺単位 (起動前) 1. | 始点・終点の不成立 (未定義、接続不可、辺上でない) | `Failed(INVALID_ENDPOINT, 既存の文言)`。両端なら「接続元: … / 接続先: …」 | 0 回 (全辺なら) |
| 2. (a) | 連続同一点、始点との一致 | `Failed(UNSATISFIABLE_CONSTRAINT, "必須点 i (x, y) が始点 (または必須点 i−1) と同じ地点にある")` | |
| 2. (b) | 始点・終点と同じ地点 (位置によらない。最後の必須点が終点と一致する場合を含む) | `Failed(UNSATISFIABLE_CONSTRAINT, "必須点 i (x, y) が終点 (または始点) と同じ地点にある")` | |
| 2. (c) | 接続元・接続先のノードの本体の内部 | `Failed(UNSATISFIABLE_CONSTRAINT, "必須点 i … がノード A の本体の内部にある")` | |
| 2. (d) | 第三者の図形の禁止領域の内部 | `Failed(UNSATISFIABLE_CONSTRAINT, "必須点 0 … が図形 GTW-001002.label の禁止領域 … の内部にある")` | |
| 3. | 座標が 6 桁で戻らない | `Failed(UNSATISFIABLE_CONSTRAINT, "必須点 i の座標 (x, y) は配線エンジンの出力精度 (有効 6 桁) で保持できない (…)")` | |
| 4. | 方式未対応の仮想要素・ピン (到達しない) | `Failed(UNSUPPORTED_CONSTRAINT, …)` | |
| 辺単位 (起動後) | 接合の不一致、区間が空・非直交・端点不一致、連結後の再検証違反、通過順の不成立、正の長さの自己重複 (再探索後) | `Failed(UNSATISFIABLE_CONSTRAINT, …)` | 1〜16 回 |
| グラフ全体 | `EXECUTABLE_MISSING` / `START_FAILED` / `TIMEOUT` / `ABNORMAL_EXIT` / `PROTOCOL_ERROR` (初回も再探索中も) | `RoutingResult.Failed(kind, reason)`。個別結果なし | — |

### 2.3 必須点の可否 (決定5)

試作 (`1731b3e` の `ViaCandidateA.preflight` / `inputContradiction`) は起動前に第三者の禁止領域の内部だけを拒否していた。本決定と差があるのは「前の点と同じ地点」「終点と同じ地点」「接続元・接続先のノードの本体の内部」の 3 行である。

| 必須点の位置 | 本決定 | 試作 | 判定箇所 | 根拠 |
|---|---|---|---|---|
| 前の点と同じ地点 (連続同一点、始点との一致) | 拒否 | 起動前には許容 (向きにより `EMPTY_SEGMENT` や再訪つきの OK) | 起動前 | 09a §4: 始点との一致は OK 2 / `EMPTY_SEGMENT` 1 / `REVERIFY_FAILED` 1、連続同一点は OK 12 (点の周りを一周) / `EMPTY_SEGMENT` 4 |
| 終点と同じ地点、始点・終点を途中で通る | 拒否 | 起動前には許容、探索後に `EMPTY_SEGMENT` か再検証 `[B]` | 起動前 | 09 V09 は `EMPTY_SEGMENT`。Q6 では B を一周して `[B]`。Q9 では 16 通り中 8 通りが再検証違反、残りは端点を通るループ |
| 非連続の再訪 (端点以外) | 許容 (自己重複で判定) | 許容 | 再検証 + 決定12・13 | 09a §7: 重複 2 (25.5px)。Q1: 代替 2 で重複 0 |
| 第三者の本体・余白の内部 | 拒否 | 拒否 (`INPUT_CONTRADICTION`) | 起動前 | 09 V05 (250,110)、(250,92)。`forbidden()` と同じ境界 |
| 禁止領域の境界上 | 許容 | 許容 | 再検証 | 09 V06 (250,90)、(250,89.5) |
| 自ノード・接続先の本体の内部 | 拒否 | 起動前には許容、再検証で `[A]` | 起動前 | Q6 (50,110)。本体内部は出口規則の許容なし (ADR-0007 実装で確定したこと 3) |
| 自ノード・接続先の余白の帯の中 | 起動前には判定しない | 同左 | 再検証 (出口規則) | 09 V07 (102,110) は直進で通過、(102,112) は `[A]` |

点列の形と判定 (S = 始点、T = 終点、A・B = それ以外の必須点)。

| 点列 | 判定 | 理由 |
|---|---|---|
| S → S → A → T | 拒否 | 必須点 0 が始点と同じ地点 (前の点との一致) |
| S → A → T → T | 拒否 | 必須点 1 (最後) が終点と同じ地点。最後の区間が長さ 0 (Q9: 4 通りが `EMPTY_SEGMENT`、4 通りが再検証違反、8 通りは T を一度通って戻るループ) |
| S → A → A → T | 拒否 | 連続同一点 |
| S → A → S → T | 拒否 | 必須点 1 が始点と同じ地点 (位置によらない)。Q9: 主軸規則の向き (W>E, W>E) は再検証違反、16 通り中 8 通りは S を通るループ (再訪 1、交差 0〜4) |
| S → T → A → T | 拒否 | 必須点 0 が終点と同じ地点 (位置によらない)。Q9: 主軸規則の向き (W>E, E>W) は再検証違反、8 通りは T を通るループ |
| S → A → B → A → T | 許容・再検証 | 非連続の再訪。自己重複があれば再探索 (Q1 と同じ形) |

既存 `RouteConstraints` との差。禁止領域の境界、出口規則、本体内部の常時禁止はすべて `RouteConstraints` と同じ。差は「起動前に辺単位で返すか、探索後に返すか」だけ。

## 3. 展開・方向・送信・復元・再検査の条件 (決定6〜10)

### 3.1 展開 (決定6)

| 通過方向 | 仮想要素の本体 (中心 = 必須点 (x, y)) | 到着ピン | 出発ピン | 区間の端 |
|---|---|---|---|---|
| WEST → EAST、EAST → WEST (水平) | `Rect[x, y − 0.5, 0, 1]` | WEST (x, y) | EAST (x, y) | 前の区間の終点 = 到着ピン、次の区間の始点 = 出発ピン |
| NORTH → SOUTH、SOUTH → NORTH (垂直) | `Rect[x − 0.5, y, 1, 0]` | NORTH (x, y) | SOUTH (x, y) | 同上 |

- 例: V2 の必須点 (250,60)、方向 WEST → EAST。仮想要素 `__via__V2#0` の本体 `Rect[x=250.0, y=59.5, width=0.0, height=1.0]`、ピン WEST (250,60) と EAST (250,60)。区間 `V2#0`: A の EAST (100,110) → `__via__V2#0` WEST (250,60)。区間 `V2#1`: `__via__V2#0` EAST (250,60) → B の WEST (400,110)。
- 仮想要素の余白は 0。B は元の図形だけから (余白 0 なら 0.5、余白 4 なら 4.5)。
- 幅・高さ 0、幅 0 の NORTH/SOUTH、高さ 0 の WEST/EAST は、server がピンを「ポート中心 ÷ 幅/高さ」の比率で置くため NaN になり異常終了する (09 V01、V01b。`orthogonal.cpp` の assertion、`ABNORMAL_EXIT`、1 回約 0.5 秒)。送信前に排除する。本番では主軸規則が常に「対向ポート + 対応する線」を選ぶので生成されない。
- 仮想要素は `routing.libavoid` の内部型 (`ViaDummy` 仮称) で持ち、`RoutingRequest.shapes` に載せない。`Node` の寸法・余白の検証を緩めない。再検証の禁止領域は元の図形だけから作る。

### 3.2 方向 (決定7)

点列 P0 = 始点、P1〜Pn = 必須点、P(n+1) = 終点。必須点 i の変位 D = P(i+1) − P(i−1)。

| 条件 | 方向 | 例 |
|---|---|---|
| \|Dx\| ≥ \|Dy\| かつ Dx ≠ 0 | Dx > 0 なら W>E、Dx < 0 なら E>W | V03 (150,60)→(350,60): 点 0 の D = (250, −50) → W>E。点 1 の D = (250, 50) → W>E。D = (100, 50) も W>E |
| \|Dy\| > \|Dx\| (Dy ≠ 0 は自動的に成り立つ) | Dy > 0 なら N>S、Dy < 0 なら S>N | D03 (110,250): D = (0, 300) → N>S。D = (10, 100) も N>S |
| \|Dx\| = \|Dy\| ≠ 0 (同値) | 水平を優先 (1 行目で Dx ≠ 0) | V03 の逆順 (350,60)→(150,60): 点 0 の D = (50, −50) → W>E。点 1 の D = (50, 50) → W>E (Q1 の `axis W>E,W>E`) |
| Dx = Dy = 0 (前後同位置、P → Q → P) | 到着方向 P(i) − P(i−1) に直進 | V09 の往復 (250,110),(300,110),(250,110): 点 1 の D = 0 → 到着方向 (50, 0) → W>E (Q1 の `axis W>E,W>E,W>E`) |
| 到着方向も 0 | W>E に固定 (防御) | 連続同一点は決定4 で拒否されるので到達しない |
| 逆向きの辺 | 始点と終点を入れ替えるだけで同じ規則 | D02: B WEST (400,110) → A EAST (100,110)、(250,110): D = (−300, 0) → E>W。D04 は S>N |

列挙順 (再探索の代替候補。決定13)。各点の対向ポート 4 方向を `W>E, E>W, N>S, S>N` の順、必須点番号を外側のループにする (辞書順、点 0 を最後に変える)。候補 0 = 主軸規則の組。残りをこの順に **必要になった時点で 1 つずつ生成する** (4 進カウンタ。各点の方向を 0〜3 の桁として +1、最上位の繰り上がりで使い切り)。全列挙も全件保持もしない。n = 2 で候補 0 が `W>E, W>E` のとき、代替は `W>E,E>W` (1)、`W>E,N>S` (2)、`W>E,S>N` (3)、`E>W,W>E` (4)、…、`S>N,S>N` (15)。

既知の偏り (ADR-0012 の制約7)。必須点番号を外側にするので、n ≥ 5 では 16 起動で先頭の点の方向が一度も変わらない。主軸規則から 1 点だけ変えた候補を先にする順序 (ハミング距離順) は将来の候補。

### 3.3 送信 (決定8)

- すべての VIA の区間と AUTO を 1 つの `RoutingRequest` (内部) にまとめ、1 回の起動で配線する。候補 1 つにつき 1 回。再探索で同じグラフを別の候補で再送する。
- 要求ごとに新規プロセス (ADR-0003 決定1)、+1000 の平行移動 (ADR-0003 決定4)、`omitNodeMicroLayout` (ADR-0003 決定5)、ノード不変の検証 (ADR-0003 決定5) はそのまま。
- FIXED は `fixedRoutes` に渡すが配線には使わない (ADR-0003 決定7)。結果には含めない。
- 内部 ID は ADR-0011 決定6。復元は `SegmentKey(元の辺 ID, 区間番号)` と `DummyKey(元の辺 ID, 必須点番号)` の対応表だけ。再探索の各試行は同じ対応表を使う。

### 3.4 復元 (決定9)

1. 応答の並びに依存せず、対応表で各区間の `ElkEdge` を引く。
2. 各区間: セクションが 1 つであること (0 個は既存の `PROTOCOL_ERROR`「応答に辺「V2」の区間 1 の経路がない」、2 個以上は 12 から `PROTOCOL_ERROR`)。座標が有限、補正の前後で直交、長さ 0 でない区間がある、両端が区間のポートに一致 (端点補正 1e-6)。
3. 区間 0 から n の順に連結。区間 k の終点 (補正後) と区間 k+1 の始点 (補正後) が完全一致し、必須点 k と一致することを確認。一致しなければ `Failed(UNSATISFIABLE_CONSTRAINT, "必須点 k (x, y) で区間 k の終点 … と区間 k+1 の始点 … が一致しない (生のずれ: 終点 …, 始点 …, 隔たり …)")`。補線しない。
4. 共有端だけを 1 点にまとめる。必須点は頂点として残る (直線上の点も)。
5. 応答の欠落・重複はグラフ全体の失敗。未知の ID は構造上観測できない。

### 3.5 再検査 (決定10)

| 検査 | 対象 | 内容 | 違反時 |
|---|---|---|---|
| 区間の局所検査 | 各分割辺 | 応答あり、有限、直交 (補正の前後)、空でない、両端一致 | グラフ失敗 (欠落・非有限・非直交) または辺単位 (空・端点不一致) |
| 結合後の検査 | 元の辺 | 接合の一致、`RouteConstraints.check(元の RouteRequest, 連結経路, 元の図形の forbiddenAreas)`、`ViaOrderChecker` (指定順、許容値なし)、`SelfOverlapAnalyzer` (決定12) | 辺単位 `UNSATISFIABLE_CONSTRAINT` |
| AUTO 辺 | 各 AUTO 辺 | 既存の `RouteValidator.validate` (禁止領域は元の図形だけ) | 既存どおり |

V07 の (102,110) (A の余白 4) は、第 2 区間が A の帯の中から始まるため区間単位では `[A]` と誤る。区間の局所検査に禁止領域を含めないことで落とさない。

## 4. 座標 (決定11)

### 4.1 1 座標の追跡

必須点 y = 60.125 (09 V08 の (250.25, 60.125))。

| 段階 | 値 | 備考 |
|---|---|---|
| 原座標 | 60.125 | 2 進で正確 (60 + 1/8) |
| +1000 (`LibavoidEdgeRouter.COORDINATE_OFFSET`) | 1060.125 | 正確 |
| ELK が server へ書く文字列 | `1060.125` (ノード位置)、ポートの相対位置 | ELK 0.12.2 の `libavoidNode` / `libavoidPort` は `makeConcatWithConstants` (`double` 引数) で `Double.toString` (最短往復表記) を使う。**入力の丸めはない** (`javap -c -p` で確認) |
| server がピンの絶対位置を計算して出力 (有効 6 桁、半分は偶数へ) | `1060.12` | 文字列は推定 (観測していない) |
| `parseDouble` − 1000 | 60.11999999999989 | 09a §5 の実測値と同じ |
| ずれ | 0.005000000000109 | `Endpoint.TOLERANCE` (1e-6) を超える → 必須点として通れない |

本決定では起動前に `UNSATISFIABLE_CONSTRAINT` で拒否する (「必須点 i の座標 (250.25, 60.125) は配線エンジンの出力精度 (有効 6 桁) で保持できない (y: 1060.125 → 1060.12、読み取り後 60.11999999999989、ずれ 0.005)」)。座標は書き換えない。

### 4.2 余白・バッファ・仮想ノードの半寸法 (改訂)

- 余白とバッファは必須点の座標に影響しない。仮想要素の余白は 0、B は元の図形から計算し、ピンは必須点そのものに置く。検証は元の図形の `forbidden()` で行う。
- **初版の記述の誤り。** 初版は「水平線 (1×0) は X が『本体の左上 x − 0.5 (+1000) → 6 桁 → +0.5 (ピン) → 6 桁』と 2 回丸められる。0.5 は各帯の刻み (0.001、0.01、0.1、1) の整数倍なので判定を変えない」と書いた。0.5 は 1 の整数倍ではなく、整数の帯 (原座標 99000 以上) では 1 回の丸めで保たれる 99001 が 2 回の丸めでは 99000 になる (レビューの指摘。`RoundProbe` でも「入力も 6 桁に丸める」計算モデルで 99001 → 99000 を確認)。さらに、その計算モデル自体が実際の経路と違っていた。ELK はノード位置もポートの相対位置も `Double.toString` で書くので、server は正確な倍精度値を受け取り、ピンの絶対位置 (仮想要素なら「左上 + 相対位置 × 幅」) を倍精度で計算してから、**出力で 1 回だけ** 6 桁に丸める。入力の丸めはない。
- **机上の走査 (`RoundProbe`、§8)。** 実際の経路 (ELK: `(v − 0.5) + 1000` と `(v + 1000) − x1` を `Double.toString` で書く。server: `x1 + rel × 1` を 6 桁で出力) と 1 回の丸め (`CoordinatePrecisionTest.roundTrip` と同じ式) を、桁境界 (移動後 99〜101、999〜1001、9999〜10001、99999〜100101) と丸めの中間値 (x.x5、x.xx5、整数 + 0.5) を含む 12,578 点で比べた。**復元値は全点でビット単位で一致し、表現可否が変わる点はなかった** (99001 → 99001、99003 → 99003、20000.35 → 20000.3、99000.5 → 99000.0 など)。レビューの反例 (99001 → 99000) が成立するのは「入力も 6 桁に丸める」計算モデルに限られる。
- **実プロセスの確認 (Q7、§8)。** 水平線 (N>S、X が ±0.5 を経由) で 99000、99001、99002、99003、99000.5、20000.35、20000.15 の 7 点、垂直線 (W>E、Y が ±0.5 を経由) で 99000、99001、99002、99003、99000.5、20000.35、20000.15、9000.75、0.125、−900.125、−899.875、8999.99、9000.01、999.999、1000.001 の 15 点。読み取った生の値が 22 点とも 1 回の丸めの模擬と一致した (99001・99002・99003 はずれ 0、99000.5 は `100000` に丸まり 0.5 ずれ、9000.01 は `10000` に丸まり 0.01 ずれ、999.999 と 1000.001 は `2000` に丸まり 0.001 ずれ)。
- **結論。** 起動前判定は必須点の X・Y を 1 回の丸めで見る式のままでよい (方向候補によらない)。根拠は「0.5 が刻みの整数倍」ではなく「入力の丸めがなく、server の出力の 1 回だけ丸まる」ことと、上の走査と実測である。ELK の版を上げて座標の書式 (`Double.toString`) が変わった場合はやり直す (ADR-0012 の適用条件)。応答後の検査 (区間の端点と必須点の生のずれ) は、この前提が崩れた場合の防御として残す。

### 4.3 負座標・大座標・桁境界 (09a §5 の表と `CoordinatePrecisionTest`)

| 移動後の帯 | 原座標 | 保てる刻み | 失われる例 |
|---|---|---|---|
| [100, 1000) | −900 〜 0 | 0.001 まで | −900 + 0.0001 (100.0001 は 7 桁) |
| [1000, 10000) | 0 〜 9000 | 0.01 まで (0.125 のような 3 桁は 7 桁になるので除く) | 0.001、0.125、60.125、250.125 |
| [10000, 100000) | 9000 〜 99000 | 0.1 まで (0.25、0.125、0.01 は失う) | 9000.01、9000.25 |
| [100000, 1e6) | 99000 〜 | 整数だけ | 99000.5 (偶数へ丸まり `100000`)。整数は 99001 も 99003 も保たれる (Q7) |

- 負座標は移動後の絶対値で決まる。−1100.125 → −100.125 は保たれ、−2000.125 → −1000.125 は失われる (Q5 で実測)。
- 1e6 以上は指数表記になるが整数なら `parseDouble` で戻る。7 桁の整数は丸まる (1234567 → `1.23557e+06` = 1235570)。
- 保たれた座標でも加算の丸めで完全一致しないことがある (100.1 → 1100.1 → 100.09999999999991、誤差 8.5e-14)。補正 (1e-6) の内側。
- 中心ポートは幅の半分の刻みになる (幅 100.1 → 0.05 は保たれ、幅 100.125 → 0.0625 は失われる)。AUTO の端点にも及ぶ。

### 4.4 AUTO への既存影響と、しないこと

- AUTO の端点が表現できない座標のときは、従前どおり探索後に「始点が接続元に一致しない」で `UNSATISFIABLE_CONSTRAINT` になる。**本決定は AUTO 端点に起動前判定を適用しない。** layout の座標仕様と ELK の本採用を決めるときに判断する。
- layout の生成座標の整列は導入しない。routing は座標を丸めない (ADR-0004 決定4 のまま)。

## 5. 再探索 (決定12・13。改訂)

### 5.1 擬似コード

```
route(request):
  ids     = ADR-0011 決定6 の発行器で対応表を作る (拒否する辺の ID も予約)
  reject  = 起動前検査 (元の図形だけ。決定4 の順序。1 辺 1 理由)。どの試行でも送らない
  active  = reject されていない AUTO と VIA
  if active が空: return Completed([reject の Failed だけを入力順に])

  trial[1] = launchAndVerify(active, 候補 0 = 主軸規則)      # 1 回の起動 → 復元 → 再検査 → 自己重複
  if trial[1] がグラフ失敗: return trial[1].Failed
  retryTargets    = { VIA e: trial[1] で成功かつ正の長さの自己重複あり }
  protectedEdges  = { e: trial[1] で成功かつ自己重複なし (AUTO と VIA) }
  excludedEdges   = { e: trial[1] で Failed }                # 自己重複以外の理由。候補を持たない
  if retryTargets が空: return trial[1] を入力順に組み立てた Completed
  cursor = { e: 4 進カウンタ (初期 0、桁数 = e の必須点数) }   # 代替候補は next() で 1 つずつ生成
  best = trial[1] (clean 0)                                    # 退行のない試行のうち clean が最多
  for k in 2..16:                                              # 起動数の上限 (初回含む)
    trial[k] = launchAndVerify(active, cursor の現在の候補)
    if trial[k] がグラフ失敗: return trial[k].Failed            # 初回の成功も捨てる
    pending   = { e in retryTargets: e が clean でない }
    regressed = { e in protectedEdges: trial[k] で e が Failed }
    if regressed が空 かつ (best より clean が多い): best = trial[k]
    if pending が空 かつ regressed が空: return trial[k] を入力順に組み立てた Completed   # 採用
    advance = pending が空なら retryTargets 全員 (カーソルが残っている辺) 、そうでなければ pending
    if どの辺も進められない: break                               # 候補なし
  # 上限到達 または 候補なし。最良の試行を公開する (1 つの試行だけ)
  return best を入力順に組み立てた Completed (
           clean でない retryTargets は Failed(UNSATISFIABLE_CONSTRAINT,
             best の自己重複の所見 + "対向ポートの代替候補を (k − 1) 回試したが採用に至らなかった (上限到達 | 候補なし)"
             + (この辺が clean だった不採用の試行があれば "試行 j で解消したが保護辺の退行により採用できなかった")))
```

clean の定義。VIA 辺の結果が成功 (再検証・通過順を満たす) で、`SelfOverlapAnalyzer` の正の長さの重複 (`REVERSAL`、`OVERLAP_SAME`、`OVERLAP_OPPOSITE`) が 0 件。点接触・自己交差・再訪は警告で、clean を妨げない。

excludedEdges は採用条件にも前進にも関与しない。公開する試行で成功していればその成功を、失敗していればその試行の失敗の理由を、そのまま返す (初回の診断に固定しない)。1 つの試行だけを公開するためである。

再探索の対象外 (1 回で確定)。`INVALID_ENDPOINT`、起動前拒否、接合の不一致、空区間、非直交、端点不一致、連結後の再検証違反、通過順の不成立。09a の全探索で、ラベル内部の点・始点との一致・連続同一点は全候補が同じ理由で不成立かループになり、V07 (102,112) の帯の中で折れが必要な点も 4 方向とも出口規則に反する (Q8)。再検証違反が方向に依存する入力 (Q9 の端点との一致) は決定4 (b) で起動前に拒否する。

### 5.2 数値

| 項目 | 値 | 根拠 |
|---|---|---|
| 起動数の上限 (`route()` 1 回、初回含む) | 16 | n = 2 の全列挙 (1 + 15)。Q1 の 4 入力は 3〜4 起動で解消 |
| 各起動の期限 | `processTimeout` (既定 10 秒、`withProcessTimeout` で変更可) | 変更しない。応答停止・異常終了は即座にグラフ失敗 |
| 総時間の上限 | 設けない | 壁時計で打ち切り位置が変わると再現性が失われる。起動数だけで決まる |
| 所要時間の目安 (実測から) | 1 辺 7〜12ms/回、10×10・119 辺 (VIA 混在) 23〜55ms/回 → 16 回で約 0.2 秒 (1 辺)、0.4〜0.9 秒 (119 辺) | README「性能」と 09a §7・09b §5・09c §4 の V12x の実測に 16 を掛けた見積もり |
| 所要時間の理論上の上限 | 各起動が期限ぎりまで応答する場合 16 × (processTimeout + ELK の失敗時待機 0.5 秒) ≈ 168 秒 (既定) | `route()` 全体の時間制限はない。通常は 1 起動、自己重複の出た入力でも 3〜4 起動で終わる |
| 複数 VIA の配分 | 並列ラウンド (pending をすべて 1 つずつ進める) | Q4 で 4 起動。直列は先頭の辺が予算を使い切る、直積は 4^(n1+n2+…) |
| 退行だけが残る試行 | retryTargets 全員を 1 つずつ進める | どの辺が原因か分からないので組合せ全体を不採用とする (S3、S6) |
| 同点の優先順 | 列挙順。最初に全 clean・退行なしの試行。採用できなければ clean が最多の試行、同数なら早い試行 | 09a の「最良」(重複 → 交差・点接触・再訪 → 長さ) とは違う経路になり得るが、どちらも重複がない |
| n の上限 | 設けない (n ≥ 4 も受理) | 候補 0 で配線し、再探索は 16 起動で打ち切り。候補は逐次生成なので候補数はメモリに影響しない |
| 改善しない場合 | 最良の試行を公開。clean でない retryTargets は失敗 (理由にその試行の所見と「採用に至らなかった (上限到達 / 候補なし)」) | 1 つの試行だけを公開する |
| 再探索中のプロセス異常 | その試行で全体失敗。それまでの成功は捨てる | ADR-0002 決定5 と一貫 |

### 5.3 実測の追跡 (Q1、Q4、Q8。一時試験 `ViaDesignProbeTest`・`ViaDesignProbe2Test`、§8)

Q1。1 辺のグラフ (A・B、余白 0、ラベルなし)。列挙順で最初に正の長さの重複が消える候補。

| 入力 | 候補 0 (主軸規則) | 代替の総数 | 最初に clean になる代替 | clean な代替の数 | 採用までの起動 | 全列挙の時間 |
|---|---|---|---|---|---|---|
| V03 の逆順 (350,60)→(150,60) | `W>E,W>E` 重複 1 | 15 | 3 (`W>E,S>N`) | 4 | 4 | 16 起動 181ms |
| V04 (300,60)→(200,160) | `W>E,W>E` 重複 2 | 15 | 2 (`W>E,N>S`) | 7 | 3 | 16 起動 176ms |
| V09 の往復 (250,110),(300,110),(250,110) | `W>E,W>E,W>E` 重複 2 | 63 | 2 (`W>E,W>E,N>S`) | 30 | 3 | 64 起動 689ms |
| 非連続の再訪 (200,110),(250,60),(200,110) | `W>E,W>E,W>E` 重複 2 | 63 | 2 (`W>E,W>E,N>S`) | 32 | 3 | 64 起動 599ms |

V03 の逆順の全候補 (列挙順、ov = 正の長さの重複の件数)。`1:W>E,E>W=ov1 2:W>E,N>S=ov1 3:W>E,S>N=ov0 4:E>W,W>E=ov1 5:E>W,E>W=ov1 6:E>W,N>S=ov1 7:E>W,S>N=ov1 8:N>S,W>E=ov0 9:N>S,E>W=ov1 10:N>S,N>S=ov1 11:N>S,S>N=ov0 12:S>N,W>E=ov1 13:S>N,E>W=ov1 14:S>N,N>S=ov1 15:S>N,S>N=ov0`。09a の全探索の最良は代替 15 (`S>N,S>N`、長さ 811)。本決定の「最初に clean」は代替 3 を採用する。

Q4。2 つの VIA が同時に自己重複を出すグラフ。E1 = V03 の逆順、E2 = V04 を 300px 下に移したもの。

| 試行 | E1 の候補 (カーソル) | E1 | E2 の候補 (カーソル) | E2 | pending |
|---|---|---|---|---|---|
| 1 | `W>E,W>E` (0) | 重複 1 | `W>E,W>E` (0) | 重複 2 | E1, E2 |
| 2 | `W>E,E>W` (1) | 重複 1 | `W>E,E>W` (1) | 重複 1 | E1, E2 |
| 3 | `W>E,N>S` (2) | 重複 1 | `W>E,N>S` (2) | 重複 0 (候補を確定) | E1 |
| 4 | `W>E,S>N` (3) | 重複 0 | (変更なし) | 重複 0 | なし → 試行 4 を採用 |

Q8 (改訂で追加)。初回に「自己重複 (retryTarget)」「出口規則違反 (excluded)」「成功 (protected)」が混在するグラフ。V1 = V03 の逆順 (A・B、余白 0)、V2 = C [0,380,100,60] 余白 4 の EAST (100,410) → D [400,380,100,60] の WEST (400,410)、必須点 (102,412) (帯の中で折れが必要)、F1 = AUTO (A EAST → B WEST)。V2 は単独では 4 方向とも `REVERIFY_FAILED [C]`。

| 試行 | V1 (retryTarget) | V2 (excluded) | F1 (protected) | 判定 |
|---|---|---|---|---|
| 1 | `W>E,W>E` 重複 1 | `REVERIFY_FAILED` | `Routed` (100,110) → (400,110) | pending = V1 → V1 だけ進める |
| 2 | `W>E,E>W` 重複 1 | `REVERIFY_FAILED` | `Routed` | pending = V1 |
| 3 | `W>E,N>S` 重複 1 | `REVERIFY_FAILED` | `Routed` | pending = V1 |
| 4 | `W>E,S>N` 重複 0 | `REVERIFY_FAILED` | `Routed` | 採用。起動 4 回 |

初版の擬似コード (clean でない VIA 辺すべてを bad とする) では、V2 が失敗し続けるかぎり bad が空にならず、V1 の改善を採用できなかった。

### 5.4 脚本化した追跡 (`SearchSim`、§8)

実プロセスで退行や「候補なし」「上限到達」を再現する入力がないため、試行ごとの辺の結果を脚本として与えて擬似コードの記帳を確認した (プロセスなし)。

| 脚本 | 初回 | 以降 | 終わり方 | 公开する試行 |
|---|---|---|---|---|
| S1 初回失敗辺が混在 (レビューの例) | AUTO-1 成功、VIA-1 自己重複、VIA-2 出口規則違反、VIA-3 成功 | 試行 2: VIA-1 clean、VIA-2 は失敗のまま | 試行 2 を採用 | 2 (VIA-2 の失敗は採用条件に入らない) |
| S2 一部だけ改善 (retryTargets 3 辺) | 3 辺とも自己重複 | 試行 2: 1 辺 clean。試行 3〜4: 2 辺 clean、VIA-3 は不変 | 候補なし (VIA-3 の 3 代替を使い切り) | **3** (clean 2)。初版の規則では試行 1 (3 辺とも失敗) になった |
| S3 退行だけが残る (retryTargets 2 辺、保護 AUTO-1) | 2 辺とも自己重複 | 試行 2: 2 辺とも clean、AUTO-1 退行 → 全員を進める。試行 3: 全 clean、退行なし | 試行 3 を採用 | 3 |
| S4 候補なし (n = 1) | 自己重複 | 3 代替すべて自己重複 | 候補なし (起動 4 回) | 1 (clean 0) |
| S5 上限到達 (n = 3、63 代替) | 自己重複 | 試行 5 で clean だが AUTO-1 退行 (不採用)。他は自己重複 | 上限到達 (起動 16 回) | 1 (clean 0)。理由に「試行 5 で解消したが保護辺の退行により採用できなかった」を添える |
| S6 pending と退行の混在 (retryTargets 2 辺、保護 AUTO-1) | 2 辺とも自己重複 | 試行 2: VIA-1 clean、VIA-2 自己重複、AUTO-1 退行 → pending の VIA-2 だけ進める。試行 3: 全 clean、退行なし | 試行 3 を採用 | 3 |

### 5.5 終わり方の区別

| 終わり方 | 公開する結果 | 理由の文言 (clean でない retryTargets) |
|---|---|---|
| 採用 (全 clean・退行なし) | その試行 (入力順、1 辺 1 結果) | 成功。警告があれば `warnings` |
| 上限到達 (16 起動) / 候補なし | 最良の試行 (退行なしで clean が最多、同数なら早い試行) | 「…重複する (区間 0 と区間 2、y=60 x∈[150, 350]、長さ 200.0) / 対向ポートの代替候補を 15 回試したが採用に至らなかった (上限到達。残り 48 通りは未試行)」。「候補なし」のときは「… / 対向ポートの代替候補を 3 回試したが採用に至らなかった (候補なし)」。この辺が clean だった不採用の試行があれば「試行 5 で解消したが保護辺の退行により採用できなかった」を添える |
| グラフ失敗 (初回または再探索中) | `RoutingResult.Failed(kind, reason)` のみ | 個別結果なし。内部 ID は理由に出さない (ADR-0011 決定7) |

## 6. 具体例　AUTO 1 辺、VIA 2 辺 (正常・事前拒否)、FIXED 1 本

09a §7・09b B06 の入力。図形は A [0,80,100,60]、B [400,80,100,60] (余白 0)、`GTW-001002.label` [190,94,120,32] 余白 4 (禁止領域 `Rect[x=186.0, y=90.0, width=128.0, height=40.0]`)。入力順 V2 → F1 → V3。FIXED F4 は 6 点。

| 辺 | 方式 | 内容 |
|---|---|---|
| V2 | VIA | A の EAST (100,110) → B の WEST (400,110)、必須点 (250,60) |
| F1 | AUTO | A の EAST (100,110) → B の WEST (400,110) |
| V3 | VIA | 同じ両端、必須点 (250,110) (ラベルの本体内部) |
| F4 | FIXED | 6 点の固定経路。`fixedRoutes` に渡す |

**入力 (本番 API)。**

```java
RoutingRequest request = new RoutingRequest(
        List.of(nodeA, nodeB, label),
        List.of(
                new RouteRequest(new EdgeId("V2"), aEast, bWest, List.of(new Point(250, 60))),
                new RouteRequest(new EdgeId("F1"), aEast, bWest),
                new RouteRequest(new EdgeId("V3"), aEast, bWest, List.of(new Point(250, 110)))),
        List.of(f4));
```

**起動前検査 (決定4)。** 全 3 辺の両端は A・B に解決する。V2 の必須点 (250,60) は第三者の禁止領域 (y 90〜130) の外、表現可能 (250 → `1250`、60 → `1060`)。V3 の必須点 (250,110) は `GTW-001002.label` の禁止領域の内部 → `Failed(UNSATISFIABLE_CONSTRAINT)`。V3 の仮想要素・区間は作らない。V3 の ID は予約する。

**展開 (決定6・7)。** V2 の方向: D = (300, 0) → W>E。仮想要素 `__via__V2#0`、本体 `Rect[x=250.0, y=59.5, width=0.0, height=1.0]`、ピン WEST/EAST (250,60)。区間 2 本。

**対応表 (ADR-0011 決定6)。** `segmentIds=[V2#0→V2#0, V2#1→V2#1]`、`dummyIds=[V2#0→__via__V2#0]`、別名なし。利用者が図形 `__via__V2#0` を宣言していれば仮想要素は `__via__V2#0~1` になり (B12)、AUTO 辺 `V2#0` があれば区間は `V2#0~1` になる (B11)。別名は結果に出ない。

**ELK に送るグラフ (09b B06 の実測)。** `shapes=[A, B, GTW-001002.label, __via__V2#0] edges=[F1, V2#0, V2#1] fixedRoutes=[F4]`。起動 1 回。B = 0.5。

**復元・再検査。** V2 は (100,110) → (141,110) → (141,60) → (250,60) → (359,60) → (359,110) → (400,110)。接合は生の値で一致、必須点は頂点、`RouteConstraints` 違反なし、自己重複なし → clean。再探索なし。F1 は (100,110) → (145,110) → (145,89.5) → (355,89.5) → (355,110) → (400,110) (対照の 143/357 から 2px ずつずれる)。

**返却順と診断 (入力順、1 辺 1 結果)。**

| 位置 | 結果 | 備考 |
|---|---|---|
| 0 | `V2 = Routed(route 7 点, warnings=[])` | 試作の実測 `V2:OK` |
| 1 | `F1 = Routed(route 6 点, warnings=[])` | `F1=Routed` |
| 2 | `V3 = Failed(UNSATISFIABLE_CONSTRAINT, "必須点 0 Point[x=250.0, y=110.0] が図形 GTW-001002.label の禁止領域 Rect[x=186.0, y=90.0, width=128.0, height=40.0] の内部にある")` | 試作の `V3:INPUT_CONTRADICTION` (起動前、区間なし) |

FIXED F4 は結果に含まれず、点列は不変。区間 `V2#0`、`V2#1` と仮想要素 `__via__V2#0` は結果に現れない。

**全体失敗時の差 (09b B10 の入力 `V3 → F1 → V2` に異常終了・タイムアウト・区間欠落を模擬)。**

| 項目 | 正常に処理した場合 | グラフ全体が失敗した場合 |
|---|---|---|
| `RoutingResult` | `Completed([V2, F1, V3])` | `Failed(ABNORMAL_EXIT` / `TIMEOUT` / `PROTOCOL_ERROR`, …)` |
| 個別結果 | 3 件 (入力順) | なし (ADR-0002 決定5) |
| V3 の起動前拒否 | `Failed(UNSATISFIABLE_CONSTRAINT)` として現れる | 公開結果には現れない (ADR-0012 の制約9) |
| 区間欠落の理由 | — | `Failed(PROTOCOL_ERROR, "応答に辺「V2」の区間 1 の経路がない")` (ADR-0011 決定7) |
| FIXED F4 | 不変 | 不変 (結果には含めない) |
| 起動 | 1 回 | 異常終了・タイムアウトは 0〜1 回、区間欠落は 1 回 |

入力順を V3 → F1 → V2 にしても結果の順序は入力に従う (B07)。全件拒否なら起動 0 回で `Completed([V3 = Failed])` (09c C07)。

## 7. 12 の試験表 (P01〜P11) への対応

期待値は ADR-0012 の決定に合わせた確定値。「区分」は、**試作で確認した事実**、**今回の採択** (本決定で決まった値・形)、**将来課題** (12 の範囲外または実装時に決めるもの) を示す。

| ID | ケース | 決定 | 期待値 (本決定) | 区分・根拠 |
|---|---|---|---|---|
| P01 | 10 の I01〜I06、09c の C01〜C08 | ADR-0011、決定3・4・8 | I01〜I06 は `10-id-policy-review.md` §5 の確定値。C01〜C04: 未定義参照の辺だけ `Failed(INVALID_ENDPOINT, …)`、仮想要素・区間なし、送信なし、同居する V2 は成功。C05: 別名は決定的。C06: 原因別の 3 文言。C07: 全件拒否は起動 0 回、拒否 + グラフ障害は全体失敗のみ。C08: **差 0** | 試作で確認した事実 (B11〜B14、C01〜C07) と 10 の採択 |
| P02 | 水平・垂直・逆向き、複数点、一直線、V07 | 決定1・2・6・7・9・10 | D01: (100,110) → (250,110) → (400,110)。D02 (逆向き): (400,110) → (250,110) → (100,110)。D03: (110,100) → (110,250) → (110,400)。D04: (110,400) → (110,250) → (110,100)。M02 (余白 0): (100,110) → (160,110) → (220,110) → (220,170) → (220,170.5) → (310.25,170.5) → (310.25,110) → (400,110)。M03: (100,110) → (160,110) → (220,110) → (220,170) → (220,220) → (320,220) → (360,220) → (360,110) → (400,110)。V03: (100,110) → (125,110) → (125,60) → (150,60) → (350,60) → (375,60) → (375,110) → (400,110)。V07 (102,110) 余白 4: (100,110) → (102,110) → (400,110)。必須点はすべて頂点、起動 1 回、再探索なし、`warnings=[]` | 試作で確認した事実 (09 V03・V07、09a D01〜D04・M02・M03) |
| P03 | 空列、連続重複、端点一致、再訪、ラベル・余白内部と境界 | 決定1・4・5・12・13 | 空列 = AUTO。連続重複 (250,110),(250,110): `Failed(UNSATISFIABLE_CONSTRAINT, "必須点 1 … が必須点 0 と同じ地点にある")`、起動 0 回。始点一致 (100,110)、終点一致 (400,110)、途中で始点・終点を通る (S → A → S → T、S → T → A → T): 同種別「必須点 i … が始点 (終点) と同じ地点にある」。再訪 (200,110),(250,60),(200,110): 試行 1 重複 2 → 試行 3 (代替 2 `W>E,W>E,N>S`) 重複 0 で採用、起動 3 回。ラベル本体内部 (250,110)、余白内部 (250,92): 起動前 `Failed`。境界 (250,90)、(250,89.5): `Routed`。自ノードの帯 (102,110) 余白 4: `Routed`、(102,112): 起動後 `Failed(…, "経路が障害物の内部を通る: [A]")`。自ノードの本体内部 (50,110): 起動前 `Failed(…, "必須点 0 … がノード A の本体の内部にある")`。拒否辺の送信なし | 09 V05〜V07・V09、09a §4・§7、Q6・Q9 で確認した事実。起動前拒否と再訪の再探索は今回の採択 |
| P04 | 片方の寸法 0、両方 0、不正ポート、6 桁境界、負座標 | 決定6・7・11 | 本番 API に寸法やピンの指定はない。「片方の寸法 0」= A-line の通常ケース。「両方 0」「退化軸側のピン」は生成されない (単体試験で 4 方向の候補が `lineFor` と整合することを固定)。6 桁境界 (起動前判定。**水平線・垂直線の両方向で**): 250.25 OK、250.125 Failed、0.01 OK、0.001 Failed、9000.1 OK、9000.01 Failed、99001 OK、99002 OK、99003 OK、99000.5 Failed、20000.35 Failed、20000.15 Failed、−99.875 OK、−99.8765433 Failed、−1100.125 OK、−2000.125 Failed、−899.875 OK、8999.99 OK、9000.01 Failed、999.999 Failed、1000.001 Failed。座標は書き換えない。拒否の理由に読み取り後の値とずれ | 09a §5・Q5・Q7 で確認した事実。起動前判定は今回の採択 |
| P05 | 同一線分上の逆順、範囲外、符号付きゼロ、微小斜線の往復・平行線、点接触 | 決定12・14 | `ViaOrderCheckerTest` (39 件) と `SelfOverlapAnalyzerTest` (20 件) を本番に移す。正の長さの重複 → 再探索 → 解消しなければ `Failed`。点接触・自己交差・再訪 → `Routed` の `warnings` | 試作で確認した事実。警告の型は今回の採択 |
| P06 | 応答順逆転、区間不連続、応答 ID の欠落・重複・未知 | 決定8・9、ADR-0011 決定7 | 逆転: 元の順。不連続: `Failed(UNSATISFIABLE_CONSTRAINT, "必須点 0 … で区間 0 の終点 … と区間 1 の始点 … が一致しない (生のずれ: …)")`、補線なし。欠落: `Failed(PROTOCOL_ERROR, "応答に辺「V2」の区間 1 の経路がない")`。重複 (セクション 2 つ): `Failed(PROTOCOL_ERROR, …)` (12 で追加)。未知: 試験は置かない (観測不能。注釈に理由)。内部 ID・別名は理由に現れない | B09・B10・P5 で確認した事実。重複の検出と復元は今回の採択 |
| P07 | AUTO・VIA の交互入力、一部拒否、全件拒否 | 決定1・3・4 | B06: `[V2=Routed F1=Routed V3=Failed]`。B07: `[V3=Failed F1=Routed V2=Routed]`。B08: `[F1=Routed V2=Routed V3=Failed]`。送信内容 `shapes=[A, B, label, __via__V2#0] edges=[F1, V2#0, V2#1]`。FIXED は不変で結果に含めない。C07: 全件拒否は起動 0 回 | 試作で確認した事実 |
| P08 | 初回重複後に改善、改善なし、複数 VIA、点数上限の前後、**初回失敗辺と退行辺の混在、候補生成** | 決定7・13 | 改善 (Q1): V03 の逆順 4 起動目、V04 3 起動目、V09 の往復 3 起動目、再訪 3 起動目。複数 (Q4): 4 起動。**混在 (Q8)**: V1 (自己重複) と V2 (出口規則違反) と F1 (成功) → V2 は対象外、試行 4 を採用、公開は V1 `Routed`、V2 `Failed`、F1 `Routed`。**退行 (模擬)**: decorator で試行 2 の AUTO 辺を退行させ、試行 3 で採用 (S3・S6)。**一部改善 (模擬)**: S2 の脚本で最良の試行 3 を公開。**候補なし**: n = 1 の 3 代替すべて bad (S4)。**上限到達**: n ≥ 3 で 16 起動 (S5)。**候補生成 (単体)**: 必須点数 20 以上 (4^20 ≈ 1.1 兆) で代替候補の逐次生成が正常に終了し、n = 2 で 15 番目の次に使い切りが検出されること、全列挙をしないこと (候補総数を算出しないこと)。clean な入力では代替候補を生成しないこと。同点優先順 = 列挙順。時計は不要 | Q1・Q4・Q8 で確認した事実。3 分類・最良試行・退行時の前進・逐次生成は今回の採択。退行・候補なし・上限到達の実入力による再現は将来課題 (模擬で代替) |
| P09 | 初回・再探索時の通信異常、時間切れ、異常終了と事前拒否の併発 | 決定3・13、ADR-0002 決定5 | 初回の異常: 既存どおり `Failed(kind)`。再探索 (試行 2 以降) の異常: 同じ `Failed(kind)`、個別結果なし、初回の成功は捨てる。事前拒否との併発も同じ (B10)。再現は decorator (2 回目の `layout` で失敗させるものを加える) | B10・C07 で確認した事実。再探索中の失敗は今回の採択 |
| P10 | AUTO 単独、FIXED の斜線と禁止領域警告、既存の未対応指定 | 決定3・14 | AUTO 単独は既存の試験のまま (3 引数の `RouteRequest`、2 引数の `Routed`、`warnings=[]`)。FIXED の検査は変えない。VIA を扱わない `EdgeRouter` の実装 (スタブ) が VIA だけ `Failed(UNSUPPORTED_CONSTRAINT)` を返すことを単体試験で固定 | 既存の試験で確認済み。`EdgeRouter` 実装の役割は今回の採択 |
| P11 | 09c C09 の V12x を本番 API で反復 | 決定6・7・9・10・12・13 | 8 条件 × 10 回。各回で 119 辺 (VIA 8、AUTO 111) の ID・順序が元のグリッドと一致、全辺 `Routed`、起動 1 回 (初回で全 VIA が clean)。警告の有無は記録。対照 (すべて AUTO) からの他辺の変化は別集計 (09a〜09c では 0/111 と 9/111)。所要時間 (中央値 23〜37ms、最大 25〜55ms) は閾値にしない | 09a〜09c で確認した事実。本番 API での反復は 12 で実施 |

試験の区分。実 ELK を起動する結合試験 (P02、P03 の実プロセス部分、P06 の欠落、P07、P08 の Q1・Q4・Q8 相当、P11) と、送信内容・異常応答・起動数を制御する単体試験 (P01、P04 の生成規則、P05、P06 の模擬、P08 の模擬と候補生成、P09、P10) に分ける。試作の 0×0・退化軸ピンで異常終了を起こす試験は本番では生成されない入力なので恒久試験にしない。

12 の実装者が決めずに済むこと。公開 API (決定1・14)、起動前検査の順序と理由の種類 (決定3・4)、座標の許容範囲 (決定11)、再探索の対象分類・採用条件・前進・上限・公開する試行・候補の生成 (決定13)、警告の受け渡し先 (決定14)。12 で決めること。`ViaDummy` の型名、`readRoute` のセクション数検査の文言、`DiagnosticCode` との対応は validation の実装時 (将来課題)。

## 8. 調査に使った SHA・コマンド・結果

リポジトリ直下で実行した。一時試験 `ViaDesignProbeTest` (Q1、Q4〜Q6) と `ViaDesignProbe2Test` (Q7〜Q9) は `engine/src/test/java/io/github/tsuyoshioiwa/pdk/routing/libavoid/` に置き、`@Tag("integration")` を付け、実行して出力を記録してから削除した。使い捨てのプログラム `RoundProbe.java` (机上の走査) と `SearchSim.java` (脚本化した追跡) は `/tmp/opencode/roundprobe/` で `javac` / `java` により実行し、`.class` は削除した。

```sh
git status --short        # 着手時: M engine/README.md (10 の未コミットの差分)、?? .vscode/ と計画書・ADR-0011 の未追跡ファイル
git rev-parse HEAD        # 1731b3e43cfeedcd1ee03ced78293ceb0ce19f7a
git log --oneline 3bdcbe9..HEAD   # 09c の 4 コミット (e83fe58, 0bfd923, 59ce71c, 1731b3e)
java -version             # OpenJDK 21.0.2 (GraalVM CE 21.0.2+13.1)
mvn -version              # Apache Maven 3.9.9
mvn -q -f engine/pom.xml clean test -Dtest=ViaDesignProbeTest     # 4 件 (Q1, Q4, Q5, Q6)、失敗 0
mvn -q -f engine/pom.xml clean test -Dtest='ViaDesignProbe2Test#Q7*' # 1 件 (Q7)、失敗 0
mvn -q -f engine/pom.xml clean test -Dtest=ViaDesignProbe2Test     # 3 件 (Q7〜Q9)、Q7 の幾何の誤りを修正後に失敗 0
javap -c -p -cp $JAR org.eclipse.elk.alg.libavoid.LibavoidServerCommunicator   # 座標の書式 (Double.toString) を確認
cd /tmp/opencode/roundprobe && javac RoundProbe.java SearchSim.java && java RoundProbe && java SearchSim
git diff --stat -- engine/src engine/pom.xml   # 空 (プローブ削除後)
mvn -f engine/pom.xml clean verify             # 379 件、失敗 0、エラー 0、スキップ 0、BUILD SUCCESS (基準と同じ)
git diff --check          # 指摘なし
```

ELK の座標の書き出し (`javap -c -p`、`org.eclipse.elk.alg.libavoid-0.12.2.jar` の `LibavoidServerCommunicator`)。

```
private void libavoidNode(ElkNode, int, double, double, double, double, int, int):
  41: invokedynamic makeConcatWithConstants:(IDDDDII)Ljava/lang/String;   // double は Double.toString (最短往復表記)
private void libavoidPort(ElkPort, int, int, ElkNode):
  42: ElkPort.getX()  48: ElkPort.getWidth()  53: 2.0d  61: ElkPort.getY()  67: ElkPort.getHeight()  72: 2.0d
  94: invokedynamic makeConcatWithConstants:(IILjava/lang/String;DD)Ljava/lang/String;
```

`append:(D)`、`String.valueOf:(D)`、`String.format` の呼び出しはなく、`%g` 等の書式もない。座標は `Double.toString` で書かれる。

### Q1　列挙順で最初に正の長さの重複が消える候補

```
probe11 Q1 V03 の逆順 (350,60)→(150,60) | axis W>E,W>E OK ov=1 | alternatives=15 firstClean=3 (W>E,S>N) cleanCount=4 launches=16 181ms
probe11 Q1 V03 の逆順 … landscape: 1:W>E,E>W=ov1 2:W>E,N>S=ov1 3:W>E,S>N=ov0 4:E>W,W>E=ov1 5:E>W,E>W=ov1 6:E>W,N>S=ov1 7:E>W,S>N=ov1 8:N>S,W>E=ov0 9:N>S,E>W=ov1 10:N>S,N>S=ov1 11:N>S,S>N=ov0 12:S>N,W>E=ov1 13:S>N,E>W=ov1 14:S>N,N>S=ov1 15:S>N,S>N=ov0
probe11 Q1 V04 (300,60)→(200,160) | axis W>E,W>E OK ov=2 | alternatives=15 firstClean=2 (W>E,N>S) cleanCount=7 launches=16 176ms
probe11 Q1 V04 … landscape: 1:W>E,E>W=ov1 2:W>E,N>S=ov0 3:W>E,S>N=ov0 4:E>W,W>E=ov1 5:E>W,E>W=ov1 6:E>W,N>S=ov1 7:E>W,S>N=ov1 8:N>S,W>E=ov0 9:N>S,E>W=ov1 10:N>S,N>S=ov0 11:N>S,S>N=ov0 12:S>N,W>E=ov0 13:S>N,E>W=ov1 14:S>N,N>S=ov0 15:S>N,S>N=ov1
probe11 Q1 V09 の往復 (250,110),(300,110),(250,110) | axis W>E,W>E,W>E OK ov=2 | alternatives=63 firstClean=2 (W>E,W>E,N>S) cleanCount=30 launches=64 689ms
probe11 Q1 非連続の再訪 (200,110),(250,60),(200,110) | axis W>E,W>E,W>E OK ov=2 | alternatives=63 firstClean=2 (W>E,W>E,N>S) cleanCount=32 launches=64 599ms
```

### Q4　複数 VIA の同時失敗を並列ラウンドで追跡

```
probe11 Q4 launch 1: E1=W>E,W>E ov1 | E2=W>E,W>E ov2 |  bad=[E1, E2]
probe11 Q4 launch 2: E1=W>E,E>W ov1 | E2=W>E,E>W ov1 |  bad=[E1, E2]
probe11 Q4 launch 3: E1=W>E,N>S ov1 | E2=W>E,N>S ov0 |  bad=[E1]
probe11 Q4 launch 4: E1=W>E,S>N ov0 | E2=W>E,N>S ov0 |  bad=[]
probe11 Q4 result: trial 4 を採用, launches=4, cursors={E1=3, E2=2}, first=E1:OK E2:OK
```

### Q5　水平線 (1×0) の半寸法を経由する座標 (初版)

```
probe11 Q5 x=110.125 | 模擬 110.125 → 1110.125 → '1110.12' → 110.11999999999989 (誤差 0.005000000000109139) | 実測 rawEnd.x=110.11999999999989 ENDPOINT_MISMATCH
probe11 Q5 x=110.25  | 模擬 110.25 → 1110.25 → '1110.25' → 110.25 (誤差 0.0) | 実測 rawEnd.x=110.25 OK
probe11 Q5 x=110.375 | 模擬 … → '1110.38' → 110.38000000000011 | 実測 rawEnd.x=110.38000000000011 ENDPOINT_MISMATCH
probe11 Q5 x=110.1   | 模擬 … → '1110.1' → 110.09999999999991 (誤差 8.5e-14) | 実測 rawEnd.x=110.09999999999991 OK
probe11 Q5 x=-99.875 / -99.8765433 / -900.125 / -2000.125 | 実測 -99.875 OK / -99.87699999999995 ENDPOINT_MISMATCH / -900.125 OK / -2000.12 ENDPOINT_MISMATCH (いずれも模擬と一致)
```

### Q6　自ノードの本体内部の必須点

```
probe11 Q6 via=Point[x=50.0, y=110.0] | REVERIFY_FAILED [経路が障害物の内部を通る: [A]] beforeLaunch=false starts=1 route=(100.0, 110.0) → (100.5, 110.0) → (100.5, 79.5) → (-0.5, 79.5) → (-0.5, 110.0) → (50.0, 110.0) → (400.0, 110.0)
probe11 Q6 via=Point[x=150.0, y=110.0] | OK route=(100.0, 110.0) → (150.0, 110.0) → (400.0, 110.0)
probe11 Q6 via=Point[x=400.0, y=110.0] | REVERIFY_FAILED [経路が障害物の内部を通る: [B]] route=(100.0, 110.0) → (400.0, 110.0) → (500.5, 110.0) → (500.5, 79.5) → (399.5, 79.5) → (399.5, 110.0) → (400.0, 110.0)
```

### Q7　レビューの反例 (99001 等) を実際の経路で通す (改訂で追加)

入力は N>S (水平線 1×0、X が ±0.5 を経由) と W>E (垂直線 0×1、Y が ±0.5 を経由) の 2 通り。

```
probe11b Q7 N>S x=99000.0 | 模擬 99000.0 (100000) kept=true | 実測 rawEnd=(99000.0, 250.0) dev=0.0 OK
probe11b Q7 N>S x=99001.0 | 模擬 99001.0 (100001) kept=true | 実測 rawEnd=(99001.0, 250.0) dev=0.0 OK
probe11b Q7 N>S x=99002.0 | 模擬 99002.0 (100002) kept=true | 実測 rawEnd=(99002.0, 250.0) dev=0.0 OK
probe11b Q7 N>S x=99003.0 | 模擬 99003.0 (100003) kept=true | 実測 rawEnd=(99003.0, 250.0) dev=0.0 OK
probe11b Q7 N>S x=99000.5 | 模擬 99000.0 (100000) kept=false | 実測 rawEnd=(99000.0, 250.0) dev=0.5 ENDPOINT_MISMATCH
probe11b Q7 N>S x=20000.35 | 模擬 20000.3 (21000.3) kept=false | 実測 rawEnd=(20000.3, 250.0) dev=0.049999999999272404 ENDPOINT_MISMATCH
probe11b Q7 N>S x=20000.15 | 模擬 20000.2 (21000.2) kept=false | 実測 rawEnd=(20000.2, 250.0) dev=0.05 ENDPOINT_MISMATCH
probe11b Q7 W>E y=99000.0 / 99001.0 / 99002.0 / 99003.0 | 実測 rawEnd.y=99000.0 / 99001.0 / 99002.0 / 99003.0 dev=0.0 OK
probe11b Q7 W>E y=99000.5 | 模擬 99000.0 kept=false | 実測 rawEnd.y=99000.0 dev=0.5 ENDPOINT_MISMATCH
probe11b Q7 W>E y=20000.35 / 20000.15 | 実測 20000.3 / 20000.2 dev=0.05 ENDPOINT_MISMATCH
probe11b Q7 W>E y=9000.75 | 模擬 9000.8 (10000.8) | 実測 9000.8 dev=0.05 ENDPOINT_MISMATCH
probe11b Q7 W>E y=0.125 | 模擬 0.12000000000000455 (1000.12) | 実測 0.12000000000000455 ENDPOINT_MISMATCH
probe11b Q7 W>E y=-900.125 | 模擬 -900.125 (99.875) kept=true | 実測 -900.125 dev=0.0 OK
probe11b Q7 W>E y=-899.875 | 模擬 -899.875 (100.125) kept=true | 実測 -899.875 dev=0.0 OK
probe11b Q7 W>E y=8999.99 | 模擬 8999.99 (9999.99) kept=true | 実測 8999.99 dev=0.0 OK
probe11b Q7 W>E y=9000.01 | 模擬 9000.0 (10000) kept=false | 実測 9000.0 dev=0.01 ENDPOINT_MISMATCH
probe11b Q7 W>E y=999.999 / 1000.001 | 模擬 1000.0 (2000) kept=false | 実測 1000.0 dev=0.001 ENDPOINT_MISMATCH
```

22 点とも、読み取った生の値が 1 回の丸めの模擬 (`CoordinatePrecisionTest.roundTrip`) と一致した。レビューの反例 99001・99003 は、入力を 6 桁に丸めない実際の経路では 99001・99003 のまま戻る。

### Q8　初回失敗辺と再探索対象が混在するグラフ (改訂で追加)

```
probe11b Q8 V2 alone W>E / E>W / N>S / S>N -> REVERIFY_FAILED [経路が障害物の内部を通る: [C]]   (4 方向とも不成立)
probe11b Q8 trial 1: V1=W>E,W>E ov1 | V2=REVERIFY_FAILED | F1=Routed (100.0, 110.0) → (400.0, 110.0) | retryClean=false protectedOk=true
probe11b Q8 trial 2: V1=W>E,E>W ov1 | V2=REVERIFY_FAILED | F1=Routed
probe11b Q8 trial 3: V1=W>E,N>S ov1 | V2=REVERIFY_FAILED | F1=Routed
probe11b Q8 trial 4: V1=W>E,S>N ov0 | V2=REVERIFY_FAILED | F1=Routed | retryClean=true protectedOk=true
probe11b Q8 result: trial 4 を採用 (全 retryTarget clean、退行なし), launches=4, cursor(V1)=3
```

### Q9　端点と一致する必須点 (改訂で追加)

A [0,80,100,60] EAST (100,110) = S から B [400,80,100,60] WEST (400,110) = T。2 点の必須点を 16 方向で試した。

```
probe11b Q9 S → A → S → T (via (250,60),(100,110)) statuses={REVERIFY_FAILED=8, OK=8} combos=16
  OK W>E,N>S ov=0 pointContacts=2 crossings=1 revisits=1 bends=8 (100,110) → (175.25,110) → (175.25,60) → (250,60) → (250.5,60) → (250.5,70.25) → (100,70.25) → (100,110) → (100,140.5) → (250.25,140.5) → (250.25,110) → (400,110)
  OK S>N,N>S ov=0 pointContacts=2 crossings=0 revisits=1 bends=6 (100,110) → (250,110) → (250,60) → (250,59.5) → (100,59.5) → (100,110) → (100,140.5) → (250.25,140.5) → (250.25,110) → (400,110)
  (ほか OK 5 通りは同様のループ。E>W,N>S、E>W,S>N、S>N,S>N は重複 1)
probe11b Q9 S → T → A → T (via (400,110),(250,60)) statuses={REVERIFY_FAILED=8, OK=8} combos=16
  OK N>S,W>E ov=0 … (100,110) → (253.46,110) → (253.46,79.5) → (400,79.5) → (400,110) → (400,140.5) → (249.46,140.5) → (249.46,60) → (250,60) → (324.75,60) → (324.75,110) → (400,110)
  (OK 6 通りは T を通るループ。N>S,E>W、N>S,N>S は重複 1)
probe11b Q9 S → A → T → T (via (250,60),(400,110)) statuses={REVERIFY_FAILED=4, EMPTY_SEGMENT=4, OK=8}
  OK 8 通りは (… → (400,110) → (400,140.5) → (399,140.5) → (399,110) → (400,110)) のように T に入って 1px の小さな迂回をして戻る経路
```

主軸規則の向き (S → A → S → T は W>E,W>E、S → T → A → T は W>E,E>W、S → A → T → T は W>E,W>E) はいずれも再検証違反になった。成功する向きは始点・終点を一度通って戻るループで、S → A → T → T の成功例は T の内部側 1px の迂回を含む。決定4 (b) で位置によらず起動前に拒否する根拠。

### RoundProbe　二重丸めの机上の走査 (改訂で追加)

`/tmp/opencode/roundprobe/RoundProbe.java`。実際の経路 (`x1 = Double.toString((v − 0.5) + 1000)`、`rel = Double.toString((v + 1000) − x1)`、server `x1 + rel × 1` を 6 桁で出力) と 1 回の丸めを、桁境界と中間値を含む 12,578 点で比べた。

```
total=12578 bits-differ=0 kept-status-differ=0
v=99000.0 single=99000.0 dummy=99000.0 kept true/true
v=99001.0 single=99001.0 dummy=99001.0 kept true/true
v=99002.0 single=99002.0 dummy=99002.0 kept true/true
v=99003.0 single=99003.0 dummy=99003.0 kept true/true
v=99000.5 single=99000.0 dummy=99000.0 kept false/false
v=99001.5 single=99002.0 dummy=99002.0 kept false/false
v=20000.35 single=20000.3 dummy=20000.3 kept false/false
v=20000.15 single=20000.2 dummy=20000.2 kept false/false
v=20000.45 single=20000.5 dummy=20000.5 kept false/false
v=9000.25 single=9000.2 dummy=9000.2 kept false/false
v=9000.75 single=9000.8 dummy=9000.8 kept false/false
review model (input rounded too): 99001 -> 99000.0 ; actual path (Double.toString wire): -> 99001.0
```

走査の刻み。移動後 99〜101 は 0.0005、999〜1001 は 0.0005 と 0.005、9999〜10001 は 0.0025 と 0.0125、10000〜10100 は 0.05、20000〜20010 は 0.025、99999〜100101 は 0.25 と 0.5、120000〜120100 は 0.5。

### SearchSim　脚本化した追跡 (改訂で追加)

`/tmp/opencode/roundprobe/SearchSim.java`。§5.4 の S1〜S6 の出力 (抜粋)。

```
== S1 初回失敗辺が混在 ==   trial 1 {VIA-1=OVERLAP, AUTO-1=CLEAN, VIA-3=FAILED, VIA-2=CLEAN} -> pending=[VIA-1]
                            trial 2 {VIA-1=CLEAN, …} -> end: trial 2 を採用 | launches=2 | publish trial 2
== S2 一部だけ改善 ==       trial 3 {VIA-1=CLEAN, VIA-2=CLEAN, VIA-3=OVERLAP} -> clean 2/3 … end: 候補なし | launches=4 | publish trial 3 (clean 2)
== S3 退行だけが残る ==     trial 2 {VIA-1=CLEAN, VIA-2=CLEAN, AUTO-1=REGRESSED} -> 全員を進める → trial 3 全 clean | publish trial 3
== S4 候補なし ==           4 試行とも OVERLAP -> end: 候補なし | launches=4 | publish trial 1 (clean 0)
== S5 上限到達 (n = 3) ==   trial 5 {VIA-1=CLEAN, AUTO-1=REGRESSED} (不採用) … end: 上限到達 (16) | launches=16 | publish trial 1 (clean 0)
== S6 pending と退行の混在 == trial 2 {VIA-1=CLEAN, VIA-2=OVERLAP, AUTO-1=REGRESSED} -> pending の VIA-2 だけ進める → trial 3 全 clean | publish trial 3
```

- **失敗・エラー。** `ViaDesignProbe2Test` の Q7 は初回、U ノードの NORTH ポートの Y を誤って設定し `INVALID_ENDPOINT` で失敗した (試験の幾何の誤り。本番コードは無関係)。ポート位置を直して再実行し、合格した。基準の `clean verify` は 379 件すべて成功。
- **リポジトリの検索。** `grep -rn "UNSUPPORTED_CONSTRAINT" engine/src/main` は `RouteFailureKind.java` と `LibavoidEdgeRouter.java` の Javadoc だけ。application パッケージは存在しない。

## 9. 未検証・残課題

- **再探索の上限と列挙順の妥当性**は、Q1 の 4 入力 (1 辺)、Q4 の 1 入力 (2 辺)、Q8 の 1 入力 (3 辺 + AUTO)、脚本 S1〜S6 だけによる。実図で自己重複の出る入力がどれだけあるか、「候補なし」「上限到達」になる実入力、保護辺の退行が実プロセスで起きるか、並列ラウンドが貪欲であることによる失敗は未確認。12 の P08 は模擬で代替する。
- **列挙順の偏り** (n ≥ 5 で先頭の点の方向が 16 起動で変わらない)。ハミング距離順は将来の候補。Q1・Q4 の実測がある現在の順序を維持した。
- **再検証違反が方向に依存する入力**は、端点と一致する必須点のほかに把握していない。実図で見つかった場合は再探索の対象に加えるかを再検討する。
- **折れの見た目。** 必須点がポートと同じ X/Y にないとき、仮想要素のバッファ (0.5) の外周を回る 0.5px 単位の細かい折れが出る (Q5 の x = 110.25)。実図での見え方は未確認。点そのものの 90 度の折れは表現できない。
- **座標の前提。** ELK 0.12.2 が `Double.toString` で座標を書くこと、libavoid-server がピン位置を倍精度で計算して 6 桁で出すことは、`javap` とソース (09 §2) と実測 (Q5・Q7 の 30 点、走査 12,578 点) による。server が書く文字列そのものは観測していない。ELK の版を上げたら再確認する。
- **警告の行き先。** `RouteWarning` を validation の `Diagnostic` に、Scene の DEBUG カテゴリにどう載せるかは各層の実装時に決める。
- **AUTO 端点への起動前判定**は導入しなかった (既存動作)。layout の座標仕様と ELK の本採用を決めるときに判断する。
- **ELK の本採用**は保留 (ADR-0003 のまま)。macOS / Windows 版での 0 サイズの挙動、別マシン・別ビルド間の再現性、7×7 の新規プロセスでの反復、垂直辺主体のグリッドは未検証。
- **図形の小数座標が 6 桁を超える場合**に server が見る図形がずれ、検証で境界ぎりの違反が出るか (09a §11 から引き継ぎ)。応答後の検査を残す理由で、実測はしていない。
- **`readRoute` のセクション数の検査**は 12 で加える。重複した応答を実プロセスで再現する手段はない (模擬のみ)。
- 09b §8・09c §8・10 §8 の未検証はそのまま。
- 09b・09c の結果書と `engine/README.md` の「本番実装の設計で決める事項」は本書で決まった。結果書の原文は変えず、README の該当箇所だけ ADR-0012 への参照に変えた。

## 10. レビュー (2026-12-30) への対応

| 指摘 | 対応 | 反映箇所 |
|---|---|---|
| ① 再探索対象の定義が矛盾 (必須) | 試行 1 の結果で retryTargets / protectedEdges / excludedEdges に分類。採用条件を「retryTargets がすべて clean かつ protectedEdges に退行がない」に。excludedEdges は採用条件にも前進にも関与せず、公開した試行の結果をそのまま返す。退行だけが残る試行では retryTargets 全員を 1 つずつ進める。実プロセスで混在の例 (Q8) と脚本 (S1・S3・S6) で確認 | ADR-0012 決定13、本書 §5.1〜5.4、P08 |
| ② 二重丸めの反例 (必須) | 「0.5 は各帯の刻みの整数倍」と「−0.5 → 6 桁 → +0.5 → 6 桁」を撤回。`javap` で ELK が `Double.toString` で座標を書くことを確認し、丸めは server の出力の 1 回だけだと特定。机上の走査 12,578 点と実プロセス 22 点 (99001・99002・99003、桁境界を含む、水平線・垂直線の両方) で 1 回の丸めの判定と一致することを確認。反例は「入力も 6 桁に丸める」計算モデルでのみ成立することを示した。方向候補によって表現可能性は変わらないため、特別な扱いは不要。P04 に 99001・99002・99003・99000.5・20000.35・20000.15 と桁境界の点を追加 | ADR-0012 決定11・適用条件、本書 §4.2・§8 Q7・RoundProbe、P04 |
| ③ 候補の全列挙によるメモリ消費 (必須) | 候補は必要になった時点で 4 進カウンタにより 1 つずつ生成し、全列挙・全件保持をしないこと、候補総数を探索制御の前提にしないこと (使い切りは最上位桁の繰り上がりで判定) を明記。自己重複の出た辺ができるまで生成しない。P08 に必須点数 20 以上の単体試験を追加 | ADR-0012 決定7・13、本書 §3.2・§5.1、P08 |
| ④ 候補順の偏り (推奨) | 既知の制約として記録。ハミング距離順は将来の候補。Q1・Q4 の実測がある現在の順序を維持 | ADR-0012 の制約7・未決定、本書 §3.2・§9 |
| ⑤ 一部だけ改善した場合の全破棄 (推奨) | 採用できなければ「退行のない試行のうち clean な retryTargets が最多のもの (同数なら早い試行)」を公開するように変更 (1 つの試行だけを公開する方針は維持)。理由の文言を「解消しなかった」から「採用に至らなかった」に変え、clean になった不採用の試行があれば添える | ADR-0012 決定13、本書 §5.1・§5.4 (S2・S5)・§5.5 |
| ⑥ 所要時間の記述 (推奨) | 「最悪」を実測からの見積もりと理論上の上限 (16 × (processTimeout + 0.5 秒) ≈ 168 秒) に分け、`route()` 全体の時間制限はないことを明記 | ADR-0012 決定13・制約3、本書 §5.2 |
| ⑦ 起動前検査の記述の不整合 (推奨) | 「試作との差は 1 行だけ」を 3 行に訂正。終点との一致を明文化し、始点・終点と同じ地点の必須点は位置によらず拒否することにした (Q9 で主軸規則の向きが再検証違反になることを確認)。S → A → S → T、S → T → A → T などの点列の判定表を追加 | ADR-0012 決定4・5、本書 §2.3、P03 |
| ⑧ 方向の判断表の条件漏れ (推奨) | 垂直の条件を「Dx = 0、Dy ≠ 0」から「|Dy| > |Dx|」に修正 | 本書 §3.2 |
| ADR の肥大化 | ADR-0012 の「確認した事実」を実測への参照に置き換え、選択肢の比較表の根拠を圧縮した。改訂で決定13 などが増えたため削減は限定的で、約 57KB → 約 42KB (レビュー提案の 3 分の 1 には届かず)。採択した仕様 (決定1〜15) は 12 の実装者が参照する本体なので残し、実測データ、擬似コード、追跡、コマンドは本書に置く。さらに縮める場合は決定5・11・13の理由側を本書へ移す候補がある | ADR-0012 全体 |
| 11a-via-design-fix として実施すべき項目 | 今回の改訂で実施した。再探索対象と採用条件の矛盾解消 (①)、初回失敗辺と退行辺が混在する試験の追加 (Q8 の実測と P08 の期待値。退行は模擬)、二重丸めの反例の実プロセスによる検証 (Q7)、方向候補の遅延生成の明文化 (③)、判断表・診断文言の不整合修正 (⑤⑦⑧)、P04・P08 への試験追加 | 本書全体 |
