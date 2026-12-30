# 09c　VIA 試作で元の端点参照を検証し、混在順序を保証した結果

- 作成日　2026-12-30
- 対象　`develop`。基準は 09b 完了の `3bdcbe9` (着手時の HEAD。差分なし)。コミットは 09c-1 `e83fe58`、09c-2 `0bfd923`、09c-3 `59ce71c`、本書と README・09b 結果書は最後のコミット。計画は [09c-via-endpoint-validation.md](09c-via-endpoint-validation.md)
- 範囲　試験用コードの修正と回帰試験まで。変更したのは `engine/src/test/java/io/github/tsuyoshioiwa/pdk/routing/libavoid/` の `ViaCandidateA.java` と `ViaMixedSpikeTest.java` の 2 ファイルだけ (`+691 / −50`)。`engine/src/main` と `pom.xml` は変わっていない (`git diff --stat -- engine/src/main engine/pom.xml` が空)。ELK の設定、探索回数、座標グリッド、FIXED の検査 (validation)、`Polyline.ORTHOGONAL_TOLERANCE`、座標精度も変えていない。VIA の本番対応、ADR の採用、全体一意制約・予約語の導入は行っていない
- 環境　Linux 6.18.58.1-microsoft-standard-WSL2 x86_64、AMD Ryzen 7 5700X、OpenJDK 21.0.2 (GraalVM CE 21.0.2+13.1)、Maven 3.9.9、ELK 0.12.2 (同梱の libavoid-server v0.3.1 Linux 版)。09a・09b と同じ
- 成果物　本書と、上記 2 ファイルの試作・試験 (§6 の表)、[09b 結果書](09b-via-review.md) §7・§8 への追記、`engine/README.md` の該当箇所

## 判断

計画の 3 作業 (09c-1 端点の事前確定、09c-2 ID の契約差の記録、09c-3 試験) を実施し、C01〜C09 が修正後に合格した。`mvn -f engine/pom.xml clean verify` は **379 件、失敗 0、エラー 0、スキップ 0** (基準 374 件から +5)。本番コードと依存設定の変更はない。

| 作業 | 修正前 (実測) | 修正後 (実測) |
|---|---|---|
| 09c-1 端点の事前確定 | 元の図形にない ID `__via__V2#0` への AUTO が、V2 の仮想ノード追加後の検査を通って `Routed` (誤接続)。V2 がなければ現行ルーターが拒否 | `plan` が元の図形だけの索引で全入力の両端を検査し、未定義・接続不可・辺外を `INVALID_ENDPOINT` として起動前に拒否。その辺の仮想要素・区間は作らず送らない。V2 は成功 |
| 09c-1 予約の防御 | 端点参照 ID は予約集合になかった | 全入力の端点参照 ID (拒否した辺の未定義参照、別名候補を含む) を予約。仮想ノードの内部 ID がどの端点参照とも一致しない (`__via__V2#0` → `__via__V2#0~1`) |
| 09c-2 ID の契約差 | 09b §7 は「`RoutingRequest` と同じ規則」と記録 | 図形と辺が同名の場合は現行は受理、試作は拒否 (表は §3)。09b の記述を訂正した。方針は 10 で決める |
| 09c-3 混在順序 (C09) | V12x は旧ラッパー (`run`。VIA を先頭に並べる) で検証 | 元の `grid.edges` 順の混列入力を `runOrdered` に渡し、119 辺 (VIA 8、AUTO 111) の ID と順序が毎回元のグリッドと一致。8 条件とも成功 8/8、署名 1 種類 |

作業中に計画にない判断が 1 つあった (§1.3)。端点が解決しない辺が、同時に必須点が禁止領域内だった場合 (起動前検査で `INPUT_CONTRADICTION`)、どちらの理由で返すかである。端点が解決しないことを優先した。

## 1. 09c-1　仮想ノードの追加前に端点を確定する

### 1.1 再現 (修正前、`3bdcbe9`)

余白 0 で A を (0,80,100,60)、B を (400,80,100,60) とする。V2 は A の EAST (100,110) から B の WEST (400,110) へ (250,110) を経由する (仮想要素 0x1、W>E)。ここに、始点が未定義の `__via__V2#0` の EAST (250,110)、終点が B の WEST の AUTO `F` を加える。0x1 の仮想ノードの EAST/WEST のピンは (250,110) に置かれるので、追加後の `__via__V2#0` は F の始点と同名・同位置になる。

| 検査 | 修正前の実測 |
|---|---|
| 検査単体。元の図形 `[A, B]` だけの索引で `EndpointValidator.validate` | `Optional[ノード __via__V2#0 が接続可能な図形にない]` (始点が拒否される) |
| `runOrdered` `[V2, F]` | 起動 1 回、`results=[V2:OK F=Routed]`。要求 `shapes=[A, B, __via__V2#0] edges=[F, V2#0, V2#1]`。F は `(250,110) → (400,110)` で **Routed (誤接続)** |
| `runOrdered` `[F, V2]` | 起動 1 回、`results=[F=Routed V2:OK]`。要求は同じ |
| `F` 単独 (V2 なし) | 起動 0 回、`results=[F=Failed]`。仮想ノードがないので現行ルーターの検査が正しく拒否 |

検査単体と一連の処理を別々に記録した。修正前の実ルーターの成功は前提にしていない (計画 §1)。再現に使った一時的な試験は記録後に削除し、同じ入力を C01〜C04 とその対照行に残した。

### 1.2 修正

`ViaCandidateA` だけを変えた。本番の `EndpointValidator`・`LibavoidEdgeRouter`・`ElkGraphMapper` はそのまま使う。

1. **`plan` で元の図形だけの索引を作り、既存の端点検査を再利用する。** `plan` の中で、元の図形の `Node` だけを ID で引く写像を作り (`RoutingRequest.nodesById()` と同じ組立)、全入力 (AUTO・VIA、起動前検査で拒否した辺も含む) の始点と終点に `EndpointValidator.validate(endpoint, nodesById, originalShapes)` を適用する。索引に仮想ノードはまだないので、元の図形にない ID への参照が同名・同位置の仮想ノードに解決されることはない。内部で生成した端点 (仮想要素のポート) はここでは検査せず、展開後の図形で現行ルーターが検査する (従来どおり)。
2. **原因を 3 つに分けて記録する。** `EndpointRejection(元の辺 ID, 始点か終点か, 端点, 原因, 理由)` を `Plan.endpointRejections()` に入力順 (辺ごとに始点→終点) で置く。原因 `EndpointProblem` は、`UNDEFINED` (接続点を持てる図形にも禁止領域にもない ID)、`NOT_CONNECTABLE` (接続できない禁止領域 `Obstacle` の ID)、`OFF_EDGE` (ノードはあるが本体の指定辺上にない) の 3 つ。理由の文言は `EndpointValidator` が返したものをそのまま使う。分類は `validate` が理由を返した場合にだけ、索引にあるか・禁止領域に一致するかで決める。端点は元の入力のまま (書き換えない)。
3. **不正な辺は個別失敗として元の位置に残し、生成も送信もしない。** `Status` に `INVALID_ENDPOINT` (起動前) を加えた。VIA は `EdgeReport` に起動前の `INVALID_ENDPOINT` (区間なし)、AUTO は `RouteResult.Failed(INVALID_ENDPOINT, 理由)` として、`assemble` が元の入力順で返す。AUTO の形は現行ルーターのエッジ単位の失敗と同じである。`plan` はその辺の仮想要素・区間を作らない。`run` は端点が解決しない AUTO を `RoutingRequest` の `edges` に入れない。両端とも不正なら「始点 / 終点」を並べる (現行の `endpointProblem` と同じ形)。送信対象がなければ起動しない (起動 0 回、`graphResult` は `Completed`)。
4. **全入力の端点参照 ID を予約集合に加える。** `IdIssuer` の予約は元の図形・AUTO・VIA・FIXED の ID に加え、全入力の端点参照 ID も対象にした (拒否した辺も含む。`reserve` の戻り値は見ない。同じノードを複数の辺が参照するのは正常)。別名の候補 (`~1`、`~2`…) と同じ文字列の参照も予約されるので、発行される内部 ID がどの端点参照とも一致しない。予約は衝突の回避だけで、参照先の実在は手順 1 だけで決める (実在する同名の通常ノードへの参照は有効、C05 (a))。元の入力は変更しない。
5. **グラフ全体が失敗した場合は分類を保持し、事前拒否分を含め個別結果を返さない。** 09b-3 の規則のまま。`results` は空、`graphResult` に元の分類。調査用の `viaEdges`・`autoResults`・`notes` には起動前検査の拒否・端点の拒否・グラフ失敗が残る (C07)。公開用の結果 (`results`) とは区別する。

### 1.3 端点の不成立と起動前検査の優先順位 (計画にない判断)

C06 を書いていて、V_label・V_off の 2 本が `INPUT_CONTRADICTION` になった。必須点 (250,110) がラベルの禁止領域の内部でもあるため、起動前検査 (09a) が先に効いたからである。計画 §2.2 は「不正な辺は `INVALID_ENDPOINT` 相当の個別失敗として元の位置に残す」としており、端点が解決しない辺は理由によらず端点で返すべきと判断した。現行ルーター `LibavoidEdgeRouter.routeLocked` も端点を先に検査し、そのあとで配線と制約の検証をしている。同じ順にした。

- `plan` は全入力 (起動前検査で拒否した辺も含む) の端点を検査する。
- `run` は端点の拒否を起動前検査の拒否より優先する (`rejected.put`)。上書きした辺は `notes` に「起動前検査の理由より端点の不成立を優先した辺」として残す。
- 仮想要素・区間はどちらの理由でも作らない。

この順序は試作の範囲。本番でどの診断を先に出すかは 11 で決める事項として引き継ぐ (§7)。

### 1.4 実測 (修正後、C01〜C07)

共通する図形は A・B (余白 0)。V2 は §1.1 のもの。対照は V2 単独 (`results=[V2:OK]`、要求 `shapes=[A, B, __via__V2#0] edges=[V2#0, V2#1]`、点列 `(100,110) → (250,110) → (400,110)`)。

| ID | 入力 (順) | 実測 (`results`) | 送信内容 | 起動 |
|---|---|---|---|---|
| C01 | `[F (始点 `__via__V2#0` EAST), V2]` と逆順 | `[F=Failed V2:OK]` / `[V2:OK F=Failed]` | `shapes=[A, B, __via__V2#0~1] edges=[V2#0, V2#1]`。F は送らない | 1 |
| C02 | `[F (終点 `__via__V2#0` WEST), V2]` と逆順 | 同上 | 同上 | 1 |
| C03 | `[VX (始点 `__via__V2#0`, 必須点 (300,110)), V2]` と逆順 | `[VX:INVALID_ENDPOINT V2:OK]` / `[V2:OK VX:INVALID_ENDPOINT]` | 同上。VX の仮想要素・区間はない | 1 |
| C04 | `[VX (終点 `__via__V2#0`), V2]` と逆順 | 同上 | 同上 | 1 |
| C05 (a) | 図形 `[A, B, X=__via__V2#0 (600,600,10,10)]`、`[F (A → X の WEST), V2]` | `[F=Routed V2:OK]` | `shapes=[A, B, __via__V2#0, __via__V2#0~1] edges=[F, V2#0, V2#1]`。実在するノードへの参照は有効 | 1 |
| C05 (b) | `[F1 (始点 `__via__V2#0`), V2, F2 (始点 `__via__V2#0~1`)]` | `[F1=Failed V2:OK F2=Failed]` | `shapes=[A, B, __via__V2#0~2] edges=[V2#0, V2#1]`。`renamed=[仮想要素 __via__V2#0 → __via__V2#0~2]`。`plan` を 10 回で対応表は 1 種類 | 1 |
| C05 (c) | `[F3 (始点 `V2#0`。区間 0 の既定の内部 ID と同じ文字列), V2]` | `[F3=Failed V2:OK]` | `shapes=[A, B, __via__V2#0] edges=[V2#0~1, V2#1]`。`renamed=[区間 V2#0 → V2#0~1]` | 1 |

C01〜C04 の各条件で、(1) 不正辺の記録は元の辺 ID・始点/終点・`UNDEFINED`・理由「ノード __via__V2#0 が接続可能な図形にない」、端点は元の入力と同一、(2) 不正辺は VIA なら起動前の `INVALID_ENDPOINT` で区間なし、AUTO なら `RouteResult.Failed` の `kind=INVALID_ENDPOINT`、`reason` は「辺 F の始点: …」、(3) 送信した辺の端点に `__via__V2#0` はなく、`__via__V2#0` という ID の仮想ノードもない、(4) V2 の点列は対照と同じ、元の図形は不変、(5) `notes` に「端点が元の図形に解決できないため起動前に除外した辺」が残る、を確認した。

**C06 (原因別の診断)。** 図形 `[A, B, GTW-001002.label (190,94,120,32) 余白 4]`。入力順 `[F_label, S1, V_label, F_off, S2, V_off, F_side, F_both]`。

| 辺 | 不正な端点 | 原因 | 理由 (抜粋) |
|---|---|---|---|
| F_label (AUTO) | 始点 = ラベルの WEST (190,110) | `NOT_CONNECTABLE` | 要素 GTW-001002.label は接続点を持てない要素 (接続できない禁止領域) を指している |
| V_label (VIA) | 始点 = 同上 | `NOT_CONNECTABLE` | 同上 (§1.3。起動前検査の `INPUT_CONTRADICTION` より優先) |
| F_off (AUTO) | 始点 = A の EAST (100,150) | `OFF_EDGE` | 接続点 (100.0, 150.0) がノード A Rect[x=0.0, y=80.0, width=100.0, height=60.0] の EAST 辺上にない |
| V_off (VIA) | 終点 = 同上 | `OFF_EDGE` | 同上 |
| F_side (AUTO) | 終点 = A の NORTH (100,110) | `OFF_EDGE` | 接続点 (100.0, 110.0) がノード A … の NORTH 辺上にない |
| F_both (AUTO) | 始点 = ラベル、終点 = A の EAST (100,150) | `NOT_CONNECTABLE` と `OFF_EDGE` の 2 件 | 辺 F_both の始点: … / 辺 F_both の終点: … |

`results=[F_label=Failed S1=Routed V_label:INVALID_ENDPOINT F_off=Failed S2=Routed V_off:INVALID_ENDPOINT F_side=Failed F_both=Failed]` (8 件、入力順)。要求は `shapes=[A, B, GTW-001002.label] edges=[S1, S2]`、起動 1 回。S1・S2 は同じ接続点 (A の EAST → B の WEST) を共有する正常辺で、対照 (S1・S2 だけ) と同じ点列 (S1 は `(100,110) → (141,110) → (141,85.5) → (359,85.5) → (359,110) → (400,110)`、S2 は `(100,110) → (145,110) → (145,89.5) → (355,89.5) → (355,110) → (400,110)`)。予約によって同一ノードを複数辺が参照できなくなる退行はなかった。

**C07 (全件拒否、拒否とグラフ障害の併発)。**

| 条件 | 実測 |
|---|---|
| 全件拒否 `[F (AUTO, 未定義), VX (VIA, 未定義)]` と逆順。FIXED `F4` を含む | 起動 0 回、要求なし、`results=[F=Failed VX:INVALID_ENDPOINT]` / `[VX:INVALID_ENDPOINT F=Failed]`。`graphResult=Completed`。`plan.dummies`・`segmentsByEdge` は空。`F4` は不変で結果に含まれない |
| 端点の拒否 `F` + 起動前検査の拒否 `V3` + 正常 `V2`、異常終了を模擬 | `graph=ABNORMAL_EXIT`、`results=[]`。`viaEdges=[V3:INPUT_CONTRADICTION, V2:GRAPH_FAILED]`。調査用の `autoResults=[F:INVALID_ENDPOINT]`。起動 0 回 |
| 同じ入力で区間欠落を模擬 (`V2#1` のセクションを捨てる) | `graph=PROTOCOL_ERROR`、`results=[]`。起動 1 回 |
| 端点の拒否 `F` だけ + 正常 `V2`、区間欠落を模擬 | `graph=PROTOCOL_ERROR`、`results=[]`、`autoResults=[F:INVALID_ENDPOINT]` |

いずれも `notes` に「起動前拒否 [V3, F] とグラフ全体の失敗が同時に起きた。個別の結果は返さない」が残る (鍵の並びは挿入順。起動前検査 → 端点)。

## 2. 09c-2　ID の契約差を記録する

### 2.1 実測 (C08)

現行 `RoutingRequest` は図形 ID (`diagnosticId`。Node と Obstacle で一つ) と辺 ID (`edges`、`fixedRoutes`) を別々の集合で重複検査する。試作 `plan` は `IdIssuer` の一つの集合に図形・AUTO・VIA・FIXED の ID を予約し、予約の失敗を重複として拒否する。現行には VIA がないので、VIA を含む条件は「VIA を AUTO とみなした場合」の比較である。

| 条件 | 現行 `RoutingRequest` | 試作 `plan` | 差 |
|---|---|---|---|
| Node `A` + AUTO 辺 `A` | 受理 | 拒否 `duplicate edge id in inputs: A` | **あり** |
| Obstacle `X` + AUTO 辺 `X` | 受理 | 拒否 `duplicate edge id in inputs: X` | **あり** |
| Node `A` + FIXED `A` | 受理 | 拒否 `edge id used both in inputs and fixedRoutes, or duplicated in fixedRoutes: A` | **あり** |
| Node `A` + VIA 辺 `A` (VIA を AUTO とみなす) | 受理 | 拒否 `duplicate edge id in inputs: A` | **あり** |
| VIA `V2` が 2 本 | (VIA なし) | 拒否 `duplicate edge id in inputs: V2` | **あり** (VIA を AUTO とみなすと現行は受理) |
| VIA `V2` + FIXED `V2` | (VIA なし) | 拒否 `edge id used both in inputs and fixedRoutes, or duplicated in fixedRoutes: V2` | **あり** (同上) |
| Node `A` + Obstacle `A` (図形どうし) | 拒否 `duplicate shape id: A` | 拒否 `duplicate shape id: A` | なし |
| AUTO 辺 `F1` が 2 本 | 拒否 `duplicate edge id in edges: F1` | 拒否 `duplicate edge id in inputs: F1` | なし (文言だけ違う) |
| FIXED `F4` が 2 本 | 拒否 `duplicate edge id in fixedRoutes: F4` | 拒否 `edge id used both …: F4` | なし (文言だけ違う) |
| AUTO 辺 `F1` + FIXED `F1` | 拒否 `edge id used both in edges and fixedRoutes: F1` | 拒否 (同じ文言) | なし |
| VIA `V2` + FIXED `F4` が 2 本 | 拒否 `duplicate edge id in fixedRoutes: F4` | 拒否 `edge id used both …: F4` | なし |

差は「図形と辺が同名」の異種同名だけである (表の上 6 行。うち VIA を含む 3 行は現行に VIA がないための比較)。同種の重複は両方とも拒否する。試作の文言 `edge id used both in inputs and fixedRoutes, or duplicated in fixedRoutes` は、AUTO と FIXED の両方を含むことを表すもので、現行の 2 種類の文言を合わせた形。

### 2.2 扱った範囲

- 09b 結果書 §7 の「元の入力の ID の重複は `RoutingRequest` と同じ規則で例外として拒否する」を訂正した (同種の重複は同じ、異種同名は試作だけが拒否)。元の実測 (B11〜B14) はそのまま。
- `ViaCandidateA` のクラス説明、`plan`・`IdIssuer` の説明、試験 `元の入力のIDの重複は入力契約で拒否する` の注釈を同じ内容に直した。
- 試作固有の拒否 (図形と辺が同名) を期待値として固定していない。C08 は「差が 6 条件 (VIA を AUTO とみなすと) あること」を確認するだけで、10 でどちらに合わせるかを決める。
- 全体一意制約や予約語の禁止は導入していない (計画 §3 どおり)。
- 端点参照を予約したことによる退行 (同一ノードを複数辺から参照できなくなる) は C06 の S1・S2 と V12x (全 119 辺が成功) で確認した。予約は戻り値を見ないので、参照の重複は拒否にならない。

## 3. 09c-3　試験

| ID | 試験 (`ViaMixedSpikeTest`) | 合格条件 | 修正後 |
|---|---|---|---|
| C01〜04 | `C01_C04_未定義参照の辺だけ起動前に拒否し_同居するV2は成功する` | 不正辺だけ失敗。V2 は成功し、送信内容に不正辺由来の要素がない | 合格 (§1.4) |
| C05 | `C05_生成IDの候補が未定義参照に一致したら決定的に再採番し_実在するノードへの参照は有効` | 再採番が決定的で誤接続なし。実在する同名の通常ノードへの正当な参照は有効 | 合格 (§1.4)。既存 ID に一致する場合は B12・B13 のまま |
| C06 | `C06_原因別の診断_ラベル_辺外_同一ノード共有_正常辺の順序と件数を維持` | 原因別の診断。正常辺の順序と件数を維持 | 合格 (§1.4) |
| C07 | `C07_全件拒否は起動0回で個別失敗_拒否とグラフ障害の併発は全体失敗だけ` | 前者は起動 0 回で全辺個別失敗。後者は全体失敗のみ | 合格 (§1.4) |
| C08 | `C08_図形と辺が同名の場合と同種の重複_現行RoutingRequestと試作planの挙動を並べて記録する` | 現行と試作の差を表にして 10 に渡す | 合格 (§2.1) |
| C09 | `V12拡張_…` (既存を修正) | 119 辺 (VIA 8、AUTO 111) の順序が毎回元のグリッドと一致 | 合格 (§4) |

### C09 の入力と検査

V12x の 8 条件 (水平だけ・縦横混在 × 余白 0・4 × 元の経路上・経路外) で、元の `grid.edges` (E0〜E118) を順にたどり、VIA にする辺は `ViaInput`、それ以外は `AutoInput` にした 119 件の入力列を `runOrdered` に渡した。旧ラッパー `run` (VIA を先頭に並べる) は使っていない。VIA の選び方 (E0〜E7、E0〜E3 + E9/E19/E29/E39) は 09a・09b と同じ。

各回で (1) `run.inputs()` が渡した入力列と同一、(2) `results` の ID 列が `grid.edges` の ID 列と同一、(3) `results` の各項目が元の `Input` を指す、(4) VIA の位置 (`results` 内のインデックス) が同じ、(5) すべて成功、起動 1 回、`plan.endpointRejections` が空、を確認した。10 回の署名 (`results` の列、調査用の VIA・AUTO の列の ID・成否・点列。点列は丸めない `describePoints`) が 1 種類であることは別に確認した。

混在の検査。縦横混在のセットは VIA の位置が `[0, 1, 2, 3, 9, 19, 29, 39]` で、VIA の間に AUTO を挟む (試験で固定)。水平だけのセットは VIA の位置が `[0, 1, 2, 3, 4, 5, 6, 7]` で、VIA が先頭 8 本に固まる。このセットでは `runOrdered` への入力列が旧ラッパー `run` が作る列と同じ形になるので、AUTO を挟む混在の検証は縦横混在のセットだけで行っている。水平セットの VIA の選び方を変えると 09a §7・09b §5 の表と同じ条件で比較できなくなるため、変えなかった。AUTO と VIA の交互順そのものは B06〜B08 と C01〜C07 で別に検証している。

## 4. V12x の再実行 (C09)

09a・09b と同じ 8 条件を、元のグリッド順の混列入力で再実行した (同一 JVM から各 10 回)。変更辺数は固定していない。対照 (すべて AUTO) からの他辺の変化は別集計。

| 条件 | 成功 (10 回とも) | 署名の種類 | 起動 / 回 | VIA の位置 | B | ms (中央値 / 最大) | 対照からの他辺の変化 |
|---|---|---|---|---|---|---|---|
| 余白 0、経路上、水平だけ (E0〜E7、1 点) | 8 / 8 | 1 | 1 | 0〜7 | 0.5 | 27 / 31 | 0 / 111 |
| 余白 0、経路上、縦横・複数点 (9 点) | 8 / 8 | 1 | 1 | 0,1,2,3,9,19,29,39 | 0.5 | 26 / 30 | 9 / 111 |
| 余白 0、経路外、水平だけ | 8 / 8 | 1 | 1 | 0〜7 | 0.5 | 28 / 31 | 0 / 111 |
| 余白 0、経路外、縦横・複数点 | 8 / 8 | 1 | 1 | 0,1,2,3,9,19,29,39 | 0.5 | 28 / 33 | 9 / 111 |
| 余白 4、経路上、水平だけ | 8 / 8 | 1 | 1 | 0〜7 | 4.5 | 30 / 34 | 0 / 111 |
| 余白 4、経路上、縦横・複数点 | 8 / 8 | 1 | 1 | 0,1,2,3,9,19,29,39 | 4.5 | 28 / 32 | 9 / 111 |
| 余白 4、経路外、水平だけ | 8 / 8 | 1 | 1 | 0〜7 | 4.5 | 30 / 33 | 0 / 111 |
| 余白 4、経路外、縦横・複数点 | 8 / 8 | 1 | 1 | 0,1,2,3,9,19,29,39 | 4.5 | 29 / 32 | 9 / 111 |

成功数・署名の種類・対照からの変化は 09a §7・09b §5 と同じ (8/8、1 種類、0/111 と 9/111)。中央値は 09b (23〜29ms) と同じ範囲。入力列の順序 (VIA 先頭から混在へ) を変えても経路は変わらなかった。グリッドの端点はすべて元の図形に解決し、端点の拒否は 0 件だった。

## 5. 09b との差

- 基準 (着手時) の `clean verify` は 374 件 (単体 316、結合 58)。09c 適用後は **379 件 (単体 316、結合 63)**、失敗 0、エラー 0、スキップ 0。+5 は `ViaMixedSpikeTest` の C01〜C04 (1 件)、C05、C06、C07、C08。V12x は既存の試験を修正した (件数は不変)。試験の削除・無効化はない (`@Disabled` なし)。
- B01〜B14 と 09・09a の試験は変更なしで合格。B11〜B14 の対応表・別名・要求内容は修正の前後で同じだった (端点参照の予約は、既存の試験では図形 ID と同じ文字列を予約するだけで、別名の決定に影響しない)。
- `元の入力のIDの重複は入力契約で拒否する` の注釈を 09c-2 の内容に変えた (試験本体は不変)。

| クラス | 件数 | 変化 | 内容 |
|---|---|---|---|
| `ViaCandidateA` | — | 修正 | §1.2。`Status.INVALID_ENDPOINT`、`EndpointProblem`、`EndpointRejection`、`Plan.endpointRejections()` / `invalidEndpointEdgeIds()`、`plan` の端点参照の予約と端点検査、`endpointsOf`、`endpointProblem`、`run` の拒否の統合と AUTO の送信対象の絞り込み。説明の訂正 (09c-2) |
| `ViaMixedSpikeTest` | 19 | +5 | C01〜C08 を新設。V12x を `runOrdered` の混列入力に修正 (C09)。結合 |

## 6. 試験とコマンド

リポジトリ直下で実行した。

```sh
git status --short      # 着手時: ?? .vscode/ と計画書の未追跡ファイルだけ。コミット後も同じ
git rev-parse HEAD      # 3bdcbe9a224b51e5d6383e5c9f69b8509c57a013 (着手時)
mvn -version            # Apache Maven 3.9.9、Java 21.0.2 GraalVM Community
mvn -f engine/pom.xml test -Dtest=ViaMixedSpikeTest,ViaFeasibilitySpikeTest,ViaVerificationSpikeTest   # 42 件、失敗 0 (09b は 37 件)
mvn -f engine/pom.xml clean verify   # 379 件、失敗 0、エラー 0、スキップ 0、BUILD SUCCESS
git diff --check        # 指摘なし
git diff --stat -- engine/src/main engine/pom.xml   # 空 (本番差分なし)
```

- コミットは作業単位ごと (09b と同じ)。09c-1 は `ViaCandidateA` の修正と C01〜C07、09c-2 は C08 と説明の訂正、09c-3 は V12x の修正。各コミットの時点で 3 クラス (`ViaMixedSpikeTest`、`ViaFeasibilitySpikeTest`、`ViaVerificationSpikeTest`) を実行し、41 件、42 件、42 件とも失敗 0 を確認した (09c-1 の時点では C08 がないので 41)。最終状態は上記 `clean verify` の 379 件。

- 修正前の再現 (§1.1) は、一時的な試験を `ViaMixedSpikeTest` に加えて `mvn -f engine/pom.xml test -Dtest='ViaMixedSpikeTest#再現*'` で 1 回実行し、出力を記録してから削除した。修正前の状態で C01〜C09 を実行してはいない (`Status.INVALID_ENDPOINT` がないのでコンパイルできないため)。修正前の値は再現試験の出力と C01〜C04 の `before fix` 行 (文字列として記録) による。
- 作業中の失敗: なし (コミット分割時の各中間状態も同じ)。C06 の初回実行で V_label・V_off が `INPUT_CONTRADICTION` になったのは試験の期待より先に起動前検査が効いたもので、§1.3 の判断で実装を変えて合格した (試験の期待は変えていない)。

## 7. 後続の設計に引き継ぐ事項

**今回確認できた保証** (試作の範囲)。

- 元の AUTO・VIA の両端は、仮想ノードを加える前に元の図形だけで検査される。元の図形にない ID、接続できない禁止領域、本体の指定辺上にない接続点は、起動前にその辺だけの `INVALID_ENDPOINT` になり、仮想要素・区間は作られず、送信されない。理由は既存の `EndpointValidator` の文言で、元の辺 ID と端点 (始点/終点) が付く。
- 内部で生成した端点 (仮想要素のポート) は展開後の図形で現行ルーターが検査する (従来どおり)。
- 全入力の端点参照 ID が予約集合に入るので、仮想要素の内部 ID がどの端点参照とも一致せず、未定義参照が仮想ノードの受け先になることはない。予約だけで参照先の実在は認めない。実在する同名の通常ノードへの参照は有効。
- 端点が解決しない辺があっても、正常な辺は配線を続け、結果は元の入力順で 1 辺 1 件。すべて端点の拒否なら起動 0 回。グラフ全体の失敗では事前拒否分を含め個別結果を返さず、分類を保つ。
- 試作は図形と辺が同名の入力を拒否する。現行 `RoutingRequest` は受理する (§2.1)。

**10 (ID 方針) に渡す事項。**

- 図形と辺の同名を受理するか拒否するか。拒否するなら既存の「Node `A` と Edge `A`」の入力の扱いを明示する。受理するなら試作 `IdIssuer` の予約を図形用と辺用に分ける必要がある (端点参照の予約は図形用)。§2.1 の表を移行表の材料にする。
- 端点参照の予約は「宣言」と「参照」を分けて扱う例 (計画 10 §4.2)。予約は冪等で、重複を拒否しない。別名の候補も同じ集合で避ける。
- 仮 ID の別名が端点参照 (未定義を含む) と衝突する場合の再採番 (C05 (b)・(c)) を I03・I04 の期待値の材料にする。

**11 (VIA 設計) で決める事項。**

- 端点の不成立と起動前検査 (必須点が禁止領域内、仮想要素の方式未対応) の診断の優先順位 (§1.3)。試作は端点を優先。現行ルーターも端点を先に検査する。
- `EndpointProblem` の 3 分類を公開する診断の種別にするか、`RouteFailureKind.INVALID_ENDPOINT` の理由文字列で区別するか。
- `ItemResult` は試作の形 (09b §7)。AUTO の端点拒否は `RouteResult.Failed`、VIA は `EdgeReport` に載っている。公開 API では VIA の `INVALID_ENDPOINT` を `RouteResult.Failed` に統一するか。

**12 (本実装) で担う箇所。** `plan` の端点検査・予約・仮想ノード生成、`run` の拒否の統合、`assemble` の 1 辺 1 結果。本番の `RouteRequest` は経由点を持たないので、12 では VIA を表す型を決めてから同じ検査を置く。

## 8. 未検証・残課題

- 水平だけの V12x セットは VIA が先頭 8 本に固まるため、そのセットだけでは「AUTO を挟む混在」を検証していない (§3)。縦横混在のセットと B06〜B08・C01〜C07 で検証している。水平辺を分散して選ぶセットは 09a・09b との比較条件が変わるため作らなかった。
- C01〜C09 を修正前のコードで実行していない (§6)。修正前の値は再現試験 (§1.1) による。C05〜C08 は修正前では 「予約に端点参照がない」「Status がない」 ため、意味のある失敗としては C01〜C04 の誤接続だけが再現できている。
- `EndpointProblem` の分類は `EndpointValidator.validate` が理由を返したあとに、索引と禁止領域の照合で決めている。本番の `EndpointValidator` の理由の種類が増えた場合は試作側の分類も合わせる必要がある (本番は変えていない)。
- 端点参照 ID の予約により、利用者がノード ID に `#` や `__via__` を含む名前を使った場合と同じように、区間の別名が増えることがある (C05 (c))。別名は内部値で結果には現れないが、グラフ全体の失敗の理由に内部 ID が現れる問題 (09b §7) はそのまま。
- `rejected` の鍵の並び (notes の「起動前拒否 [V3, F]」) は挿入順 (起動前検査 → 端点) で、入力順ではない。公開する結果 (`results`) は入力順。調査用の記録だけが挿入順。
- 09b §8 の未検証 (ルーターの返却順そのものの逆転、斜線の交点の表示値、`Map.copyOf` の他の使用箇所、macOS / Windows 版、垂直辺主体のグリッド) と 09a §11 はそのまま。
- 後続の 10 は `3bdcbe9` を起点に書かれている。着手時には HEAD との差分 (09c の上記 3 コミットと文書) を確認する。
