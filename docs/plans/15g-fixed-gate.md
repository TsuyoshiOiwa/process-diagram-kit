# 15g　FIXED を検査し、エラー時は配線前に停止する

- 対象　application・validation
- 前提　[15e](15e-diagnostics.md)、[15f](15f-routing-plan.md)
- 参照　[ADR-0020](../adr/0020-routing-node-policy.md)、[ADR-0021](../adr/0021-routing-execution-policy.md)、[ADR-0022](../adr/0022-application-policy.md)
- 共通事項　[実装計画・共通例 P1/P2・試験コマンド](14-15-implementation-plan.md)

## 目的

作図者が指定した固定経路を検査し、後続に渡す元経路と診断を確定する。

## 実施手順

1. PlacedEdge の両端と絶対折れ点から経路を組み立てる。配置で解決した向きと、解決済みモデルにある明示方向の有無を区別して FixedEnd に渡す。端点を二重に挿入しない。
2. 15f の障害物集合に対応した Node で FixedRouteValidator を呼ぶ。異なる集合を単一の禁止領域表で検査しない。同じ集合では既存の要求単位の準備を活かす。
3. すべての FIXED 診断を収集して FIXED_VALIDATION に変換する。ERROR があれば探索へ進まない。侵入の WARNING のみなら元の点列を保持する。

## 受入試験

- [ ] 異なる z の FIXED 2本が同じ図形を横切る例で侵入警告の対象だけが変わる。false の端点と true の余白を検査する。
- [ ] 複数の形式不成立・明示方向矛盾を同時に収集する。許される斜線、折れ点なし、警告のみでの座標不変を確認する。
- [ ] FIXED なしでは素通りする。FIXED のみで成功すれば、探索せず全経路を後続に渡せる。

## 完了条件

エラーと侵入警告を区別でき、警告のみの経路が補正・削除されない。15i の統合試験で起動回数も確認する。

変更した契約、試験結果、未検証事項を報告する。後続は [15i](15i-application-flow.md)。

## 対象外

既存の斜線規則の変更、FIXED を AUTO に変換する処理、グループの外部起動。
