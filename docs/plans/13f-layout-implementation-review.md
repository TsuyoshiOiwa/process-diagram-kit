# 13f　layout 実装レビュー結果

- レビュー日　2026-12-31
- 対象　process-diagram-kit の develop [80c1219](https://github.com/TsuyoshiOiwa/process-diagram-kit/commit/80c1219a1c92085fcff62adc36dd44887655719e)
- 判定　要修正。R1〜R3 と不要変数の削除を対象とする。R4（極端な座標での距離計算のオーバーフロー）は修正しない。

| 項目 | 優先度 | 期待する結果 |
|---|---|---|
| R1 | 高 | 折れ点なしの FIXED 自己ループで両端の明示方向を保持し、図全体の配置を完了する |
| R2 | 中 | 親参照の循環に参加するコンテナと、その影響で配置できない子孫を区別する |
| R3 | 中 | 診断を単独で表示しても対象 ID と原因が分かる |
| コード整理 | 低 | LayoutEngine から未使用の failed と関連処理を削除する |

## R1　FIXED 自己ループで両端に同じ方向を明示すると例外になる

対象　`LayoutEngine.Placer.resolveEnds`（439〜440行）、`ConnectionResolver.nearest`（77〜99行）。設計上の根拠は `docs/design/engine/layout/overview.md` §3.3。

配置済みの図形 a に次の辺を指定する。

```java
new EdgeSpec("e", "a", "a", Side.EAST, Side.EAST, RoutingMode.FIXED, List.of())
```

両端の候補は東と東の1組だけになる。自己ループで同じ辺の組を一律に除外するため、候補がなくなり、`IllegalStateException` が発生する。呼び出し側は独立した図形の配置結果も受け取れない。

**修正方針**　両端を明示した場合は指定どおりの接続点を返す。自己ループで同じ辺を除外するのは、少なくとも一端を自動決定する場合に限る。固定経路の妥当性は引き続き validation で検査する。

**確認条件**　`LayoutConnectionTest` に上記の入力を追加し、両端がともに東辺中央で、独立した図形も結果に残ることを確認する。片端のみ明示した場合と両端未指定の場合は異なる辺を選ぶこと、既存の AUTO の明示指定も維持することを確認する。

## R2　循環に参加していない子孫にも PARENT_CYCLE が付く

対象　`LayoutEngine.Placer.placeContainers`（160〜196行）。診断の定義は `overview.md` §5.1。

親を表のとおりに指定すると、配置が進まなくなった時点で未解決の全件を循環として扱うため、C まで循環の当事者として報告される。

| コンテナ | 親 | 現在の診断 | 修正後の診断 |
|---|---|---|---|
| A | B | PARENT_CYCLE | PARENT_CYCLE |
| B | A | PARENT_CYCLE | PARENT_CYCLE |
| C | A | PARENT_CYCLE | UNKNOWN_PARENT |

**修正方針**　未解決の親参照をたどり、同じ ID が再登場した区間だけを循環と判定する。循環の外側の子孫には、直接の親が配置できなかったことを示す `UNKNOWN_PARENT` を返す。開発者向け設計書の「残りは親参照の循環として報告する」という説明も更新する。

**確認条件**　`LayoutDiagnosticsTest` で上表に加え、C の子、自己参照、独立した正常なコンテナを確認する。C の子は `UNKNOWN_PARENT`、自己参照は `PARENT_CYCLE` とし、正常なコンテナは配置する。入力順を逆にしても診断の内容と順序が一致することを確認する。

## R3　診断の表示から対象 ID が分からない

対象　`LayoutDiagnostic.display()`、`LayoutEngine.Placer` の診断文言。表示仕様は `overview.md` §5.2。

図形 a と b がどちらも存在しない親 missing を参照すると、現在は同じ診断文が2行並ぶ。`subjectId` は保持されているが、`display()` がコードと文言だけを連結している。

**修正方針**　`display()` が対象 ID を共通形式で出力し、`message` は原因と関連する参照先を伝える。既に対象 ID を含む重複 ID の文言は表示が重複しないように整理する。診断コードと `subjectId` は維持する。

表示例

```text
UNKNOWN_PARENT　[a] 親 `missing` が配置されていないため配置しない
UNKNOWN_PARENT　[b] 親 `missing` が配置されていないため配置しない
```

**確認条件**　`LayoutDiagnosticsTest` で同じ原因の2件を表示だけで区別できることを確認する。辺の診断と `DUPLICATE_ID` も対象に含める。既存の表示テスト、JavaDoc、設計書の表示例を実装に合わせる。

## コード整理　LayoutEngine の不要変数を削除する

`placeContainers()` の `Set<String> failed` は追加した値を参照していない。宣言、すべての `failed.add(...)`、`placeContainer(...)` の仮引数と呼び出し側の実引数を削除する。重複 ID の診断に使う `reported` は残す。

**確認条件**　削除後にコンパイルが通り、親不明、位置不正、寸法不正、座標の表現不能に対する既存の診断が維持されることを確認する。

## 検証状況

レビュー時に Java 21 で layout 本体をコンパイルし、R1〜R3 の現象を個別に再現した。不要変数はコード上で読み取り箇所がないことを確認した。レビュー環境に Maven がなく、既存の JUnit 全件は未実行。修正後は上記の回帰試験と既存の layout テストを実行し、結果を記録する。

## 結果 (2026-12-31)

### 変更点

本番コードは `engine/src/main/java/io/github/tsuyoshioiwa/pdk/layout/` の `LayoutEngine`、`ConnectionResolver`、`LayoutDiagnostic` と、`LayoutDiagnosticCode` の Javadoc だけ。geometry・routing・validation は変えていない。R4 は判定どおり修正していない。

| 項目 | 変更 | 確認した試験 |
|---|---|---|
| R1 | `ConnectionResolver.nearest` は両端とも明示されていれば候補を評価せずその組を返す。同じ辺になる組を除くのは `selfLoop && (explicitSource == null \|\| explicitTarget == null)` のときだけにした | `LayoutConnectionTest`「折れ点のないFIXED自己ループで両端に同じ辺を明示したらそのまま返し_他の図形も配置する」(両端とも東辺中央 (150, 100)、図形 a・b が結果に残り、診断なし)、「…片端だけ明示したら_他端は別の辺を選ぶ」(始端明示・終端明示の両方で明示側 EAST、自動側 SOUTH)。`ConnectionResolverTest` に同じ 2 条件の単体試験。両端未指定は既存「自己ループは方式によらず南と北を使い_両端が同じ点にならない」、AUTO の両端明示は既存「明示された両端が同じ辺の自己ループはそのまま返す」(東辺中央であることを明示した) |
| R2 | `Placer.placeContainers` の緩和の後で `diagnoseUnplacedContainers` を呼ぶ。残った各コンテナについて `inParentCycle` で出発点から親参照をたどり、出発点自身が再登場すれば `PARENT_CYCLE`、別の ID が再登場すれば `UNKNOWN_PARENT`。`PARENT_CYCLE` の文言に親の ID を加えた | `LayoutDiagnosticsTest`「親参照の循環は循環に参加するコンテナだけに報告し_外側の子孫は親不明になる」(a ⇄ b、c → a、d → c、self → self、親なしの ok。期待は `PARENT_CYCLE:a, PARENT_CYCLE:b, UNKNOWN_PARENT:c, UNKNOWN_PARENT:d, PARENT_CYCLE:self`、ok は配置。入力順を逆にして `diagnostics()` と `containers()` が完全一致)。既存「診断は対象ID順で返す」の自己参照は `PARENT_CYCLE` のまま |
| R3 | `LayoutDiagnostic.display()` は `コード　[対象ID]　文言`。`DUPLICATE_ID` の文言から対象 ID を除き、定数 `DUPLICATE_SHAPE_MESSAGE` / `DUPLICATE_EDGE_MESSAGE` に集約した。`message` の Javadoc は「原因と関連する参照先の ID を含み、対象自身の ID は `display()` が出す」。親不明の文言は `unknownParentMessage(parentId)` に集約 | `LayoutDiagnosticsTest`「診断の表示はコードと対象IDと文言を全角空白でつなぐ」「同じ原因の診断は表示だけで対象を区別できる」(a・b とも親 missing)、「辺の診断と辺の重複IDも表示だけで対象を区別できる」(接続元・接続先の `UNKNOWN_SHAPE` と辺の `DUPLICATE_ID`)。`LayoutInputTest`「診断はコードと対象IDと文言を全角空白でつなぐ」。`LabelLayoutTest` の `FONT_UNAVAILABLE　` の接頭辞検査はそのまま通る |
| コード整理 | `failed` の宣言、`add` 4 箇所、`placeContainer` の仮引数と呼び出し 3 箇所を削除。`reported` は残す | 親不明・位置不正・寸法不正・座標の表現不能の既存試験 (`LayoutDiagnosticsTest` の残り 13 件、`LabelLayoutTest` の優先順) は期待値を変えずに通る |

実装時に決めた点 (計画に明記がなかったもの):

| 論点 | 決めたこと | 根拠 |
|---|---|---|
| `PARENT_CYCLE` の文言 | 「親参照が循環しているため配置しない」→「親 `x` への参照が循環しているため配置しない」 | R3 の「文言は原因と関連する参照先を伝える」に揃えた。a ⇄ b の 2 件だけで循環の相手が分かる |
| 循環の外側の子孫の文言 | 既存の親不明と同じ「親 `x` が配置されていないため配置しない」 | 計画「直接の親が配置できなかったことを示す」。原因 (循環) は親側の `PARENT_CYCLE` が伝える |
| `nearest` の `bestSource == null` の例外 | 到達しなくなったが、候補の作り方を変えたときに null の辺で接続点を作らないための検査として残し、Javadoc の `@throws` は外した | 両端明示なら候補は必ず 1 組、片端以上が自動なら未指定の端に 3 辺残る。起きない条件を `@throws` に書くのは誤り |
| ADR | 追加しない | R1 は overview.md §3.3 の既存の契約に実装を揃える修正。R2・R3 は ADR-0016 決定8 が定めていない診断の粒度と表示形式の改善で、アーキテクチャの判断は変わらない |

### 試験コマンドと結果

```
mvn -f engine/pom.xml clean verify      → BUILD SUCCESS。試験 598 件、失敗 0、エラー 0、スキップ 0 (着手前 592 から +6)
mvn -f engine/pom.xml javadoc:javadoc   → BUILD SUCCESS。layout パッケージに警告なし (全体の 16 件は validation の既存分)
git diff --check                        → 指摘なし
```

内訳は `ConnectionResolverTest` 6 → 8、`LayoutConnectionTest` 16 → 18、`LayoutDiagnosticsTest` 14 → 16。`LayoutInputTest` は試験名と期待値を変えて件数は同じ。着手前に同じコマンドで 592 件・失敗 0 を確認した (レビュー時は未実行)。

修正前の再現 (対象 4 クラスだけを実行。51 件中 失敗 5・エラー 2、いずれも追加・変更した試験):

- R1 `ConnectionResolverTest`「…両端を明示したら_同じ辺でもその組を返す」と `LayoutConnectionTest`「…両端に同じ辺を明示したら…」が `IllegalStateException: no side pair: self loop with every pair excluded`。
- R2 期待 `[PARENT_CYCLE:a, PARENT_CYCLE:b, UNKNOWN_PARENT:c, UNKNOWN_PARENT:d, PARENT_CYCLE:self]` に対し `[PARENT_CYCLE:a, PARENT_CYCLE:b, PARENT_CYCLE:c, PARENT_CYCLE:d, PARENT_CYCLE:self]`。
- R3 「同じ原因の診断は…」で `UNKNOWN_PARENT　親 `missing` が配置されていないため配置しない` が 2 行並んで同一。`DUPLICATE_ID　ID `x` が重複しているため…` は対象 ID が二重になる形式だった。

片端だけ明示した折れ点なしの FIXED 自己ループの 2 件 (新規) は修正前から通り、維持する挙動の回帰ガードにした。

### 再現条件

- OpenJDK 21.0.2 (GraalVM CE 21.0.2+13.1)、Linux x86_64 (WSL2)、Maven 3.9.9。
- layout の試験はネイティブプロセスを起動しない (`LabelReproducibilityTest` だけ別 JVM を起動)。

### 文書

- [配置 (layout) の概要](../design/engine/layout/overview.md): 1.4 対応状況、3.1 親、3.3 自己ループ、4.1 表示、5.1 コード表、5.2 文言の例、7 関連資料。
- [配置 (layout) 開発者向け](../design/engine/layout/developer-guide.md): 処理 (循環の分類)、エラーの種別と文言 (`DUPLICATE_ID` の文言、`placeContainers` の行に `diagnoseUnplacedContainers`)、備考 (循環判定のオーダー)、関連資料。
- [エンジン開発ガイド](../../engine/README.md): layout の行 (接続点と外向き、配置の失敗)、「Layout の設計と実装 (13、13e)」に 13f を追加。

### 未検証事項

- R4 (極端な座標での距離計算のオーバーフロー) は修正していない。
- 循環判定は残ったコンテナごとに親をたどるため、循環する親参照が数千ある入力では要素数の 2 乗の時間がかかり得る。実測はしていない (実図の規模では問題になっていない、未測定)。
- 診断の表示層 (cli) は未実装。`display()` の形式が cli でそのまま使われるかは未決定。validation の `Diagnostic.display()` は「重大度　図 D1 の…」という別の形式のままで、layout と validation の表示を合わせるかは application・cli の設計時に決める。
- 別 JDK・別 OS での実行は未確認 (上記 1 環境だけ)。
