# 15i　解決済み入力から辺ラベルまでの工程を接続する

- 対象　application
- 前提　[15c](15c-passable-endpoints.md)、[15d](15d-edge-labels.md)、[15g](15g-fixed-gate.md)、[15h](15h-routing-execution.md)
- 参照　[ADR-0019](../adr/0019-label-placement-policy.md)、[ADR-0022](../adr/0022-application-policy.md)、[ADR-0023](../adr/0023-diagnostic-policy.md)
- 共通事項　[実装計画・共通例 P1/P2・試験コマンド](14-15-implementation-plan.md)

## 目的

ADR-0022 の工程3〜6をひとつの呼び出しで実行し、Scene に渡す情報を揃える。

## 実施手順

1. diagram が未実装なら、解決済み相当の入力を組み立てる試験データと最小限の内部境界を使う。座標指定、型寸法、接続指定、z、明示方向、ラベル条件を保持する。原本形式を模倣した公開モデルを増やさない。
2. application で LayoutInput に変換し、LayoutEngine を呼ぶ。配置診断をすべて収集し ERROR で停止する。成功した要素だけで後続へ進まない。
3. 15f で判定し、15g の検査成功後だけ 15h を呼ぶ。全辺の経路確定後、FIXED を含むラベル付きの各辺を15dに渡す。診断を EDGE_LABEL_LAYOUT として変換する。
4. 元モデルとの対応、LayoutResult、辺 ID ごとの確定経路、辺ラベル結果、整列済み診断を後続へ渡す。入口の契約は将来 diagram を接続できる形で記録する。

## 受入試験

- [ ] 図形2件の配置失敗で全配置診断を返し、FIXED検査・探索・辺ラベル配置を呼ばない。FIXED エラー時も探索0回。警告のみでは次工程へ進む。
- [ ] 辺失敗とグラフ失敗の両方で辺ラベル配置0回。成功時は AUTO・VIA・FIXED いずれのラベルも確定経路で計算する。
- [ ] 辺なし・FIXED のみ・ラベルなしを検査する。ラベルを長文に変えても図形と配線要求が変化しない。

## 完了条件

試験用入力から Scene 直前まで成功・停止の両方を再現できる。成功時の辺の欠落・二重登録がない。未実装の後続工程を成功扱いしない。

変更した契約、試験結果、未検証事項を報告する。後続は [15j](15j-integration.md)。

## 対象外

registry・diagram の本実装、YAML、Scene 生成、重なり検査、SVG 出力、CLI。
