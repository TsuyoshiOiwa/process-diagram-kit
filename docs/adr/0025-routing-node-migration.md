# ADR-0025　Node 統一の実装で探索用バッファの対象を決め、発生条件の消えた診断コードを削除し、接続点の仮想要素の内部 ID と同じ接続点に戻る自己ループの実測を記録する

- 決定日　2027-01-02
- 状態　採択。ADR-0020 (routing-node-policy) を実装した結果決めた事項を記録し、ADR-0006 決定6、ADR-0010 決定4、ADR-0011 決定6 の一部を改訂・補足し、ADR-0003 決定3 に実測を追記する。ADR-0020 の決定1〜3、ADR-0018、ADR-0021 は変えない。実装は結果書 `docs/plans/15b-node-migration-result.md` と `docs/plans/15c-passable-endpoints-result.md`、結合は `docs/plans/15j-integration-result.md`。
- 対象　ADR-0006 決定6 (探索用バッファ)、ADR-0010 決定4 (FIXED の検査の 7 コードと「コード名は変えない」)、ADR-0011 決定6 (内部 ID の希望名)、ADR-0003 決定3 (有効な区間がない自己ループの扱い)。
- 計画　差分は本書だけに記す。移行の一覧は `docs/plans/14a-contracts-result.md` §2、バッファと仮想要素の実測は 15b・15c の結果書。
- 環境　Linux 6.18.58.1-microsoft-standard-WSL2 x86_64、OpenJDK 21.0.2 (GraalVM CE)、Maven 3.9.9、ELK 0.12.2 (同梱の libavoid-server Linux 版)。15c 完了時の `mvn -f engine/pom.xml clean verify` は 723 件、失敗 0 (結合 96 件)。

## 変更対象と差分

本文書は差分のみを記し、原文は書き換えない。

| 対象 | 変更前 | 変更後 (本書) |
|---|---|---|
| ADR-0006 決定6「探索用バッファ」 | 接続可ノード (`Node`) の余白の最大値に 0.5 を加えた値。接続できない禁止領域 (`Obstacle`) はバッファに入れず、余白 + 0.5 がバッファを超える分だけ事前拡張する | 決定1。バッファは「ポートを持つ (いずれかの辺の端点である) true の Node」の余白の最大値 + 0.5。端点にならない true は従来どおり事前拡張し、false は数えない |
| ADR-0010 決定4「現行 7 コードのうち … コード名は変えない」 | `FIXED_END_NOT_CONNECTABLE` (ERROR) を含む 7 コード | 決定2。`FIXED_END_NOT_CONNECTABLE` を削除し 6 コード。残る 6 つの名前と重大度は変えない |
| ADR-0011 決定6 (内部 ID の希望名) | VIA の分割辺 `__via__{辺 ID}#n` と仮想要素 `__via__{辺 ID}#n` を例示 | 決定3。通過可能な Node の接続点の仮想要素 `__end__{ノード ID}#{向き}#{x},{y}` を追加 |
| ADR-0003 決定3 (有効な区間がない自己ループ) | 長さ 0 の応答は辺単位の `UNSATISFIABLE_CONSTRAINT`。同じポートに戻る自己ループは `UNSATISFIABLE_CONSTRAINT` になる (実プロセスでは未確認) | 決定4 (実測)。同じポート (同じ接続点) に戻る自己ループは、true も false もグラフ全体の `PROTOCOL_ERROR` になり、同じグラフの他の辺も返らない。挙動は変えない (辺単位で拒否するかは未決) |

## 決定

1. **探索用バッファはポートを持つ true の Node だけで決める (ADR-0006 決定6 を改訂)。** `RoutingShape` と `Obstacle` を `Node(id, body, margin, obstacle)` に統一した結果、旧 `Node` (ポートを持つ) と旧 `Obstacle` (ポートを持たない) の区別は「ポートを持つか」で表すことになった。バッファ B は、`obstacle` が true かついずれかの辺の端点になっている Node の余白の最大値 + 0.5。端点にならない true の Node はバッファに入れず、余白 + 0.5 − B が正のとき事前拡張する (旧 `Obstacle` と同じ)。false の `margin` はバッファにも事前拡張にも使わない。ADR-0020 決定3 の「禁止領域の生成・VIA 必須点の検査・経路の侵入検査には true の Node だけを使う」はそのまま。理由は、バッファを「true の Node 全部」の最大余白にすると、離れた図形の大きな余白でバッファが膨らみ、経路がその分だけ迂回する問題 (ADR-0006 の実測 B-06) が再発するため。旧実装と同じ入力は同じバッファ・同じ矩形になることを実プロセスで確認した (15b)。
2. **`FIXED_END_NOT_CONNECTABLE` を削除する (ADR-0010 決定4 を改訂)。** 発生条件 (接続先が接続点を持てない要素を指す) は ADR-0020 決定1・3 で消えた。残すと利用者が存在しない失敗を処理するコードを書くことになる。ADR-0010 決定4 の「コード名は変えない」は、利用者がコードで分岐する既存コードの改名を禁じるものである。発生条件が採択済みの決定で消えたコードの削除は別扱いとし、残る 6 コード (`FIXED_END_UNRESOLVED`、`FIXED_END_OFF_EDGE`、`FIXED_ROUTE_ENDPOINT_MISMATCH`、`FIXED_ROUTE_NO_SEGMENT`、`FIXED_DIRECTION_MISMATCH`、`FIXED_FORBIDDEN_AREA_INTRUSION`) の名前と重大度は変えない。未定義 ID の接続先は `FIXED_END_UNRESOLVED` に統一した。
3. **通過可能な Node の接続点の仮想要素の内部 ID (ADR-0011 決定6 を補足)。** `obstacle` が false の Node の本体は ELK の矩形ノードに登録せず、辺の端点になっている接続点にだけ VIA の線状仮想要素を応用した仮想要素 (東西は幅 0 × 高さ 1、南北は幅 1 × 高さ 0、指定側のピンを 1 つ) を置く。同じ接続点 (同じ Node・同じ辺・同じ点) は 1 つにまとめ、向きが違えば別にする。内部 ID の希望名は `__end__{ノード ID}#{向き}#{x},{y}` で、VIA と同じ `IdIssuer` から発行し、衝突は `~n` の別名で避ける。接続点だけから決まるので辺の入力順に依存しない。復元と検証は元の Node の ID と本体で行い、診断文言に内部 ID を出さない (ADR-0011 決定7)。VIA の必須点・経路分割数には数えない。Pool 外周への接続と Pool 内部の横断を同じグラフで成立させる実測は 15c と 15j。
4. **同じ接続点に戻る自己ループの実測 (ADR-0003 決定3 を補足。挙動は変えない)。** 始点と終点が同じ接続点に指定された AUTO・VIA の自己ループは、true の Node でも false の Node でも、ELK が "less than 2 points" を返し、グラフ全体の `PROTOCOL_ERROR` になる。同じグラフの他の辺も返らない (ADR-0002 決定5)。別々の接続点への自己ループは成功する。layout は両端に同じ辺を明示した FIXED の自己ループをそのまま返す (検査は validation) ので、AUTO・VIA でこの形が渡ったときに辺単位で拒否するか (起動前検査で `INVALID_ENDPOINT` や `UNSATISFIABLE_CONSTRAINT` にする)、現状 (グラフ全体の失敗として ADR-0021 決定2 で即時中断) を維持するかは未決。application は現状をグラフ全体の失敗として扱う。

## 影響

- routing の公開型は `Node` と `RoutingRequest(List<Node>, …)` になり、`RoutingShape` と `Obstacle` はなくなった (ADR-0020 決定3)。`RoutingRequest.nodesById()` は全 Node を返し、`RouteConstraints.ForbiddenArea` の成分は `shape` から `node` に改めた。
- 試験データの「ラベル」を障害物にする例は、ADR-0019 決定1 (ラベルは障害物から除外) に合わせて端点にならない true の図形 (注釈) に改名した。座標・経路・バッファの期待値は変えていない (対応表は 15b の結果書)。
- 利用者への影響: `FIXED_END_NOT_CONNECTABLE` で分岐していたコードは、同じ状況では `FIXED_END_UNRESOLVED` を受け取る。該当する利用コードは現時点にない。
- 未決定のまま残すもの: 決定4 の辺単位の拒否、仮想要素の近くでの迂回量 (15c の所見: ピンから d 左を通る縦線は d ≥ B で迂回なし、d < B で最大 2B)、0.5px の段差の見え方 (render 未実装)、macOS / Windows 版バイナリでの追試。
