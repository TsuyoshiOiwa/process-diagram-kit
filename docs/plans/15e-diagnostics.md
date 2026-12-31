# 15e　共通診断型と並べ替えを実装する

- 対象　application
- 前提　[14a](14a-contracts.md)
- 参照　[ADR-0021](../adr/0021-routing-execution-policy.md)、[ADR-0023](../adr/0023-diagnostic-policy.md)
- 共通事項　[実装計画・共通例 P1/P2・試験コマンド](14-15-implementation-plan.md)

## 目的

各工程の診断を利用者が追跡できる共通形式で返す。

## 実施手順

1. ADR-0023 の BuildDiagnostic、Severity、Phase を application に定義する。発生元の enum や診断型は維持し、code は String へ変換する。
2. LayoutDiagnostic、validation.Diagnostic、RouteResult.Failed、RouteWarning、RoutingResult.Failed を変換する。後続で辺ラベル診断を追加できる構成にする。入力のリストを変更・共有しない。
3. 出現 ID、辺 ID、関連対象を保持する。グラフ失敗は要求内の全辺 ID を昇順にした1件にする。対象不明は空リスト。内部 ID を利用者向け ID に混ぜない。
4. ERROR → WARNING、Phase 宣言順、targetIds のリスト辞書順、code、message の順に最終整列する。通常の診断で役割のある ID の並びを一律に並べ替えない。

## 受入試験

- [ ] phase のアルファベット順と宣言順が違う例、空リスト、共通接頭辞のあるリスト、第2 ID、code と message だけが異なる例を個別に検査する。
- [ ] 入力を逆順にしても診断順は同じ。TIMEOUT が1件、対象が全辺、グループ専用 ID なしとなる。FIXED WARNING を ERROR に変換しない。
- [ ] 既存の対象 ID と原因の表示が欠落しないこと、内部の仮想 ID が混入しないことを確認する。

## 完了条件

診断変換と比較規則をプロセスなしで単体試験できる。後続の停止判定で利用する ERROR の有無を取得できる。

変更した契約、試験結果、未検証事項を報告する。後続は [15g](15g-fixed-gate.md)、[15h](15h-routing-execution.md)。

## 対象外

cli の文字列整形・JSON 出力、全パッケージへの共通 enum 導入、INFO の追加。
