# 15a　コンテナの外周に辺を接続できるようにする (結果書)

- 日付　2026-12-31
- 状態　完了 (layout の本番コード・試験・設計書を変更。ADR は作成も編集もしていない)
- 対象　`engine/src/main/java/io/github/tsuyoshioiwa/pdk/layout/` と `engine/src/test/java/io/github/tsuyoshioiwa/pdk/layout/`、`docs/design/engine/layout/`、索引・概要の layout の行、`engine/README.md`
- 計画　[15a-container-endpoints.md](15a-container-endpoints.md)。全体は [14-15-implementation-plan.md](14-15-implementation-plan.md)。正本は [ADR-0020](../adr/0020-routing-node-policy.md) 決定1「すべての図形・コンテナに接続できる」
- 作業開始 SHA　`165d892` (develop)

## 1. 基準

| 項目 | 値 | 根拠 |
|---|---|---|
| JDK / Maven | OpenJDK 21.0.2、Maven 3.9.9 | `java -version`、`mvn -version` |
| 着手前の `mvn -f engine/pom.xml clean verify` | BUILD SUCCESS。40 クラス、598 件、失敗 0、エラー 0、スキップ 0 (約 33 秒) | 実行ログの `Tests run: 598, Failures: 0, Errors: 0, Skipped: 0` と `surefire-reports` の `tests` 属性の合計 |
| 着手前の layout の内訳 | `LayoutConnectionTest` 18、`LayoutDiagnosticsTest` 16、`LayoutEngineTest` 13、`ConnectionResolverTest` 8、`LabelLayoutTest` 18、`LayoutInputTest` 9、`LabelSpecTest` 6、`BundledFontTest` 7、`LabelReproducibilityTest` 1 | 同上 |
| 着手前の `mvn -f engine/pom.xml javadoc:javadoc` | 16 warnings。すべて validation。layout は 0 件 | 実行ログ |

着手前にコードで確認した現状 (指示書の「現状」と一致)。

- `LayoutEngine.Placer.placeEdges()` は `placedShapes.containsKey(...)` で両端を探し、`resolvePoints()` も `placedShapes.get(...).bounds()` で両端の矩形を得ていた。コンテナ (`placedContainers`) は参照できない。
- `indexShapes` がコンテナと図形を同じ `shapeIdCounts` で数え、重複 ID は `uniqueContainers` / `uniqueShapes` のどちらにも入らない。配置結果の ID は一意で、`LayoutDiagnosticsTest` の `コンテナと図形で同じIDは重複として両方不成立にする` が固定している。
- `resolvePoints` の点列は `containerBounds` (コンテナだけ) を基準に変換している。`PointSpec.frameId` は親配置後の絶対座標を返す。
- `ConnectionResolver` は `Rect` だけを受け取り、図形かどうかを参照しない。

## 2. 変更した契約

公開型の Javadoc (正本) と設計書を同じ変更で更新した。型の構成 (レコード成分、メソッド、列挙値) は変えていない。

| 場所 | 変更 |
|---|---|
| `EdgeSpec` (Javadoc) | 「両端は図形の出現IDを参照する」→「両端は図形またはコンテナ (Pool・Lane) の出現IDを参照する (ADR-0020 決定1)。型ごとの接続可否属性や業務上の接続制約は設けない。参照先が配置されていなければ配置時に `UNKNOWN_SHAPE`」。`sourceId` / `targetId` の `@param` に「図形またはコンテナ」を追加 |
| `PlacedEdge` (Javadoc) | `sourceId` / `targetId` の `@param` を「接続元 (接続先) の出現ID。図形またはコンテナ」に。本文に「`LayoutResult` の `shapes` または `containers` のいずれかに同じ ID で現れる。辺はどちらに接続したかを示す型を持たないため、呼び出し側は ID で照合する。コンテナに接続した端の接続点は外周矩形の辺の中央」を追加 |
| `LayoutResult` (Javadoc) | 「辺の両端の ID は図形またはコンテナを指し、`shapes` または `containers` のいずれかに同じ ID で現れる」を追加 |
| `ContainerSpec` (Javadoc) | 「辺の接続元・接続先にも指定できる (ADR-0020 決定1)。配置後の外周矩形の辺の中央が接続点になり、決め方は図形と同じ」を追加 |
| `ConnectionPoint.at` (Javadoc) | 「コンテナ (Pool・Lane) の外周矩形も同じように扱う」。`bounds` の `@param` を「図形またはコンテナの外接矩形」に |
| `LayoutDiagnosticCode.UNKNOWN_SHAPE` (Javadoc) | 「接続元または接続先の図形が配置されていない」→「図形・コンテナが配置されていない (不明、重複、不成立のいずれも含む)」。列挙値の名前は変えていない |
| `LayoutEngine` (Javadoc と実装) | クラス Javadoc に両端が図形とコンテナに接続できることと `UNKNOWN_SHAPE` の扱いを追加。`resolveEnds` に `@param` / `@return` を追加 |
| `ConnectionResolver` (Javadoc のみ) | クラス Javadoc に「図形とコンテナで同じ規則を使い、外接矩形だけを受け取って種類を区別しない」。`bounds` / `source` / `target` / `selfLoop` の `@param` を「図形またはコンテナ」に。ロジックの変更はない |
| [layout/overview.md](../design/engine/layout/overview.md) | 1.1 (両端は図形とコンテナに接続できる)、1.2 (application は `sourceId` / `targetId` を `shapes` と `containers` から探す。結果の区別は保たれる)、1.3 (型ごとの接続可否・業務上の接続制約は設けない行を追加)、1.4 (対応状況に行を追加)、2.3 (参照の関係とクラス図の `EdgeSpec` / `PlacedEdge` → `ContainerSpec` / `ShapeSpec` / `PlacedContainer` / `PlacedShape`、`PointSpec.frameId` → `ContainerSpec`)、3.2 (両端)、3.3 (コンテナは外周矩形の辺の中央。400×200 の Pool の自己ループも南 → 北)、3.4 (参照は `parentId` / `frameId` がコンテナ、`sourceId` / `targetId` がコンテナまたは図形。曖昧な参照はない)、4.1 (辺の両端の ID の照合)、4.2 (保証を行に追加)、5.1 (`UNKNOWN_SHAPE`)、5.2 (同名 ID の辺は `UNKNOWN_SHAPE`。文言の例を追加)、7 (ADR-0020 決定1) |
| [layout/developer-guide.md](../design/engine/layout/developer-guide.md) | 責務の一覧 (`connectableBounds`、図形とコンテナで同じ規則)、変更対象と確認する試験 (試験名を追加)、処理 (フローチャートの辺の節、写像の作り方、辺の処理順、`resolveEnds` は `Rect` だけを渡す)、守る条件 (4 行を追加)、エラーの種別と文言 (`placeEdges` / `resolvePoints`)、備考 (障害物の判定・ラベルの除外・z にかかわらない接続は採択済みで application が実装することを明記。layout は z を受け取らない)、関連資料 (ADR-0020 決定1) |
| [索引](../design/engine/README.md) | layout (利用者向け) の行 1 (対応状況に「接続点 (図形とコンテナ)」) と、コンテナを両端に指定する行を追加 |
| [概要](../design/engine/overview.md) | 主題の一覧の layout の行と「その他のパッケージ」の `layout` (「接続点 (図形とコンテナの両端、未指定の接続方向)」)。辺ラベルと配置領域の auto は未着手のまま |
| [engine/README.md](../../engine/README.md) | §2 の `layout` の行、§6 のクラス一覧の `layout` の行、「実装済みの動作」の接続点と配置の失敗の行、「Layout の設計と実装 (13、13e)」に 15a の小節、「未検証」の 1 行 |

`UNKNOWN_SHAPE` の文言 (「接続元 `x` が配置されていないため配線指定を解決しない」) とコード名は変えていない。文言の「配置されていない」は図形とコンテナのどちらにも成り立つ (指示書の推奨どおり)。`LayoutDiagnosticsTest` の `辺の診断と辺の重複IDも表示だけで対象を区別できる` は変更していない。

## 3. 実装の要点

`LayoutEngine.java` の変更。

- **参照の写像。** `Placer.connectableBounds()` が、`placeShapes()` の後 (辺の処理の前に) `placedContainers` と `placedShapes` を合わせた `Map<String, Rect>` (ID → 外接矩形) を 1 つ作る。`placeEdges()` は接続元・接続先ともこの写像から `get(id)` で引き、null なら `UNKNOWN_SHAPE` (接続元を先に調べる)。`resolvePoints(edge, source, target)` は両端の矩形を引数で受け取り、`placedShapes` を参照しなくなった (戻り値の `boolean` は不要になったので `void` にした)。
- **検索順で解決しない。** 「図形を探し、なければコンテナを探す」ような分岐は書いていない。ID 空間は一意 (`indexShapes`) なので、写像への `put` が既存の値を返したら `IllegalStateException` にする検査だけを置いた (起きないことを前提とした、黙って上書き (先勝ち) しないための検査。`ConnectionResolver.nearest` の検査と同じ形式)。`parentId` と `frameId` の参照はコンテナだけ (`containerBounds`) に限るため、この写像には入れない (図形を親や基準にできるようにはしていない)。
- **自己ループの判定。** `resolveEnds` の `edge.sourceId().equals(edge.targetId())` のまま。コンテナの自己ループ (Pool → Pool) も同じ判定で、`ConnectionResolver.nearest` (折れ点なし FIXED) と `toward` (他) の自己ループ規則 (他方の端と同じ辺を除く、両端明示ならそのまま) がそのまま働く。
- **frameId。** `PointSpec.frameId` の処理は変えていない。`containerBounds` は親配置後の絶対座標なので、入れ子の Lane を基準にした点は Lane の絶対左上に 1 回だけ加算される (試験で確認)。
- **13f の規則の再利用。** `resolveEnds` は両端の `Rect` だけを `ConnectionResolver.toward` / `nearest` に渡し、図形かコンテナかを渡さない。`ConnectionResolver` は元から `Rect` だけを受け取るため、ロジックを変えずにコンテナに使える (ADR-0020 決定1「型ごとの接続可否属性や業務上の接続制約は設けない」に対応)。`ConnectionResolver` 自体は Javadoc のみの変更で、ロジックは変えていない。
- **従来の結果との互換性。** 図形だけの入力では、写像の中身は従来の `placedShapes` と同じ ID 集合で、`resolveEnds` へ渡る矩形も同じ。既存の試験 (配置矩形、接続点、外向き、点列、診断の順序と文言) は期待値を変えずに成功する。

## 4. 試験

既存の 3 クラスを拡張した (新しい試験クラスはない)。削除・無効化した試験はない。

| クラス | 試験名 (追加) | 受入試験 | 確認すること |
|---|---|---|---|
| `LayoutConnectionTest` | `コンテナの明示された辺は外周矩形の辺の中央に置く` | 1 | 4 辺の中央 (500, 200)、(100, 200)、(300, 300)、(300, 100) |
| 同上 | `Poolの右辺中央と外のTaskを明示方向で双方向で結ぶ` | 1 | Pool (100, 100, 400, 200) の東 (500, 200) ⇄ Task の西 (620, 200)。`sourceId` / `targetId`、結果の `containers` / `shapes` の区別 |
| 同上 | `方向未指定の端がコンテナなら図形と同じ評価で辺を選ぶ` | 1, 2 | 外の図形とは明示と同じ点。中の円 (CIRCLE) から Pool へは、Pool の端で参照点が内側になるため最も内向きでない辺 (西、同点の優先順) を選ぶ |
| 同上 | `入れ子のLaneからPoolへ接続する_座標は親配置後の絶対座標で二重に加算しない` | 2 | Lane (120, 120, 200, 100) の東 (320, 170) (二重加算なら (420, 270))。Lane 内の Task から Pool への方向未指定 |
| 同上 | `コンテナ同士をAUTOと折れ点なしのFIXEDで結ぶ` | 2 | 隣接する Pool 同士 (AUTO)、同じ Pool 内の隣接する Lane 同士 (折れ点なし FIXED の最短組、距離 20) |
| 同上 | `同一コンテナのループは方式によらず図形と同じ規則で決まる` | 2 | AUTO、折れ点なし FIXED (南 → 北)、折れ点あり FIXED、VIA (Pool を基準にした必須点 (400, 500))、終端だけ明示 |
| 同上 | `コンテナを基準にしたVIAとFIXEDの点は親配置後の左上を原点に一度だけ加算する` | 2 | Lane を基準にした Grid(2, 3) → (160, 180) (二重加算なら (260, 280))。Pool を基準にした Grid(20, 15) → (500, 400) |
| 同上 | `折れ点のないFIXED自己ループでコンテナの両端に同じ辺を明示したらそのまま返し_他の要素も配置する` | 3 (13f R1) | 例外にならず、両端 (500, 200) EAST、他の要素も残る |
| `LayoutDiagnosticsTest` | `接続先が不明のIDならコンテナを接続元にした辺もUNKNOWN_SHAPEになり_両端が配置済みの辺は残る` | 3 | 不明 ID。接続元を先に調べる。成功した辺は残る |
| 同上 | `配置に失敗した親を持つコンテナと図形を接続先にした辺はUNKNOWN_SHAPEになる` | 3 | 不成立の親 (`INVALID_SIZE`) を持つ Lane・Task を指す辺。親側の診断はそのまま |
| 同上 | `図形とコンテナの同名IDは辺の両端にも解決せず_入力順によらない` | 3 | `DUPLICATE_ID` + `UNKNOWN_SHAPE` (接続元、接続先)。入力順を逆にしても同じ結果 (先勝ちしない) |
| 同上 | `辺の両端には図形を指定できるが_親と点列の基準にはコンテナだけを指定できる` | 3 (維持) | `parentId` / `frameId` に図形を指定すると `UNKNOWN_PARENT` / `UNKNOWN_FRAME`。親が図形の子を接続先にした辺は `UNKNOWN_SHAPE` |
| `LayoutEngineTest` | `コンテナを両端に含む辺もリストの順序を逆にしても結果は等しい` | 2 (維持) | 順序への非依存 |

13f の回帰 (同方向 FIXED 自己ループ、循環診断、`display()` の形式) は既存の試験 `折れ点のないFIXED自己ループで両端に同じ辺を明示したらそのまま返し_他の図形も配置する`、`折れ点のないFIXED自己ループで片端だけ明示したら_他端は別の辺を選ぶ`、`親参照の循環は循環に参加するコンテナだけに報告し_外側の子孫は親不明になる`、`同じ原因の診断は表示だけで対象を区別できる` などがそのまま成功する。

追加した 13 件のうち 11 件 (コンテナを両端にする辺) は、`LayoutEngine.java` だけを HEAD の版に戻すと失敗することを確認した (`UNKNOWN_SHAPE` が返り `hasDiagnostics()` が true になる)。残る 2 件 (同名 ID、親と基準にはコンテナだけ) は修正前から通る挙動の回帰ガード。

## 5. 検証

リポジトリルートで実行した。

| コマンド | 結果 |
|---|---|
| `mvn -f engine/pom.xml test -DexcludedGroups=integration` | BUILD SUCCESS。535 件、失敗 0、エラー 0、スキップ 0 (着手前 522 から +13) |
| `mvn -f engine/pom.xml clean verify` | BUILD SUCCESS。40 クラス、611 件、失敗 0、エラー 0、スキップ 0 (着手前 598 から +13。`LayoutConnectionTest` 18 → 26、`LayoutDiagnosticsTest` 16 → 20、`LayoutEngineTest` 13 → 14。`surefire-reports` の `tests` 属性の合計と一致) |
| `mvn -f engine/pom.xml javadoc:javadoc` | BUILD SUCCESS。16 warnings (着手前と同じ)。layout パッケージは 0 件。`ConnectionResolver` はパッケージ私有のため doclint の対象外だが、`@param` を揃えた |
| `git diff --check` | 指摘なし |
| `git status --short` | `engine/README.md`、`engine/src/main/.../layout/` の 8 ファイル、`engine/src/test/.../layout/` の 3 ファイル、`docs/design/engine/README.md`、`docs/design/engine/overview.md`、`docs/design/engine/layout/overview.md`、`docs/design/engine/layout/developer-guide.md`、本結果書 (新規)。`.vscode/` は最初から未追跡のままで触れていない |
| 設計書のタスク番号 | `grep -n -E '14a\|15[a-j]' docs/design/engine/layout/*.md docs/design/engine/README.md docs/design/engine/overview.md \| grep -v -E 'contracts-result\|implementation-plan'` は 0 件 |

## 6. 未検証事項

- 実プロセス (ELK・libavoid) での配線。layout は接続点と外向きを返すだけで、Pool の内部を通る辺や Pool に接続する辺の配線は 15c (通過可能な `Node` の ELK 変換) と 15j (結合試験) の対象。
- application が `LayoutResult` から `RoutingRequest` を組む処理 (`sourceId` / `targetId` を `shapes` / `containers` から探す、コンテナを `Node` にする) は未実装 (15f)。
- コンテナを両端にした辺が、見出し (Pool・Lane のラベル) や子の図形と重なるかどうかは layout は検査しない (ADR-0016 決定8、validation と scene の幾何検査の対象)。
- `connectableBounds` の `IllegalStateException` は到達不能な検査のため、試験では起こしていない (`ConnectionResolver.nearest` の同種の検査と同じ扱い)。

## 7. 既存の文書やコードで見つかった矛盾

- `layout/overview.md` 1.2 と 1.3、`engine/README.md` の §2・§6 には `z >= 0` による `Node` / `Obstacle` への変換と「障害物の選別 (図形の `z >= 0`)」の文言が残っている。ADR-0018・0020 で改訂済みで、14a の結果書 §3.1 が 15j 手順4 の対象としている。本タスクは 15a の範囲 (接続可能範囲) だけを追記し、これらの文言は書き換えていない。
- `layout/developer-guide.md` の備考に「負の z の図形を接続先に指定した場合の扱い、図形の z が −1 と 0 の境界、ラベルを障害物にするかどうかは application の設計時 (ADR-0014、ADR-0016 決定10)」と未決のように書いてあった。3 項目とも採択済み (接続可否は ADR-0020 決定1、`z >= 0` の境界は ADR-0018 決定1 で改訂、ラベルは ADR-0019 決定1 (2)) のため、layout の外の責務 (application が実装する) であることを示す形に書き直した。障害物判定 (`shape.z > flow.z`) は ADR-0018 決定1 で採択済みで、実装は application の担当 (未実装)。ADR-0014 の残り 2 項目 (FIXED を AUTO・VIA が避けるか、ラベルと辺の重なり時の再配置・再配線) も ADR-0020 決定2・ADR-0019 決定3 で解決しており、layout の開発者には関係しないため備考には残していない。
- `ConnectionPoint.at` の Javadoc は「矩形・円・ひし形とも」と図形だけを挙げていたが、実装は `Rect` だけを見るためコンテナにもそのまま使えた。文言を実装に合わせただけである。

## 8. ADR が必要と判断した点

なし。実装は採択済みの ADR-0020 決定1 (すべての図形・コンテナに接続できる。型ごとの接続可否属性や業務上の接続制約は設けない) の範囲内で、新しい規則は作っていない。ADR の作成・編集はしていない。

## 9. 関連資料

- [15a-container-endpoints.md](15a-container-endpoints.md) (指示書)、[14-15-implementation-plan.md](14-15-implementation-plan.md) (全体計画)、[14a-contracts-result.md](14a-contracts-result.md) (差分表 M27、未決点 1)。
- [ADR-0020](../adr/0020-routing-node-policy.md) 決定1。[配置 (layout) の概要](../design/engine/layout/overview.md)、[配置 (layout) 開発者向け](../design/engine/layout/developer-guide.md)。
- [エンジン開発ガイド](../../engine/README.md) の「Layout の設計と実装 (13、13e)」の 15a の小節。
