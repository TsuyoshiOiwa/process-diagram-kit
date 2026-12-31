# 14a　既存実装と採択済み仕様の差分を確定する

- 対象　設計・基準試験
- 前提　なし
- 参照　[ADR-0018](../adr/0018-obstacle-policy.md)、[ADR-0019](../adr/0019-label-placement-policy.md)、[ADR-0020](../adr/0020-routing-node-policy.md)、[ADR-0021](../adr/0021-routing-execution-policy.md)、[ADR-0022](../adr/0022-application-policy.md)、[ADR-0023](../adr/0023-diagnostic-policy.md)
- 共通事項　[実装計画・共通例 P1/P2・試験コマンド](14-15-implementation-plan.md)

## 目的

後続の担当者が同じ入力例と境界条件を使えるようにする。設計済みの内容は ADR 番号で参照し、残る判断だけを記録する。

## 実施手順

1. develop の作業開始 SHA、13f の反映状況、JDK・Maven・ネイティブ実行環境と基準試験結果を記録する。docs/adr の既存版と同梱版を比較し、同番号の差分は上書きせず開発担当へ示す。
2. engine/src の本番・試験を対象に RoutingShape、Obstacle、shapes()、Node の生成、forbiddenAreas、FixedRouteValidator.Request、ElkGraphMapper の参照を検索する。移行先を 15b と 15c に仕分ける。
3. docs/design/engine/application/overview.md に目標と現状を明示し、ADR-0022 の工程と入出力の対応を記す。diagram 未実装期間に必要な情報と、初回の境界（入力は解決済み相当、出力は Scene 直前）を明記する。
4. 未決点を一覧にする。図形とコンテナの同名 ID、辺ラベルの折返し幅、斜線・有効線分なし・両端余白と不足判定、余白値の供給元を扱う。既存の保証で解決できるものと、新しい利用者向け判断が要るものを区別し、後者には具体例と推奨案を付ける。

## 受入試験

- [ ] 基準の clean verify と試験レポートを照合する。実行不能時は理由と実行済みの範囲を記録する。
- [ ] 旧 z >= 0、ラベルを Obstacle にする例、FIXED を他辺が回避する記述を検索し、現行説明と過去の実測記録を区別する。
- [ ] 総覧の共通例でグループが2個、FIXED が1本になることを手計算で確認する。

## 完了条件

差分表、未決事項の担当タスク、基準結果と設計書の索引が揃う。未決事項を理由に無関係なタスクまで止めない。

変更した契約、試験結果、未検証事項を報告する。後続は [15a](15a-container-endpoints.md)、[15b](15b-node-migration.md)、[15d](15d-edge-labels.md)、[15e](15e-diagnostics.md)。

## 対象外

本番 Java の変更、ADR の自動上書き、独立した仮想ノード PoC。
