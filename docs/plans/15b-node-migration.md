# 15b　Node に統一し、端点検査と禁止領域の判定を分ける

- 対象　routing・validation
- 前提　[14a](14a-contracts.md)
- 参照　[ADR-0020](../adr/0020-routing-node-policy.md)、[ADR-0021](../adr/0021-routing-execution-policy.md)
- 共通事項　[実装計画・共通例 P1/P2・試験コマンド](14-15-implementation-plan.md)

## 目的

公開型変更とその利用箇所を同じ変更単位で移行し、Java 側の禁止領域判定を揃える。

## 実施手順

1. Node(NodeId id, Rect body, double margin, boolean obstacle) と RoutingRequest(nodes, edges, fixedRoutes) に移行する。RoutingShape と Obstacle を廃止する。既存の ID 検証、変更不能な入力、重複検査、本体と余白の分離を維持する。
2. FixedRouteValidator.Request、RouteConstraints、EndpointValidator、VIA 事前検査・復元後検査、ELK 変換の型、試験補助・サンプルを一括移行する。接続対象の表には全 Node、禁止領域には true のみを含める。
3. false の margin を禁止領域や探索バッファの算出に加えない。通過可否にかかわらず本体外周と方向を検査する。false の探索用表現は 15c で完成するため、15c と合わせて公開し、途中状態を製品の対応済み仕様としない。
4. 旧 Obstacle の矩形回避試験は true の Node に置換する。消滅した接続不可型の試験と残る未解決端点の試験を区別し、削除・移行の理由を残す。

## 受入試験

- [ ] 同じ矩形を true/false で切り替え、禁止領域・VIA 必須点の所属・FIXED 侵入警告だけが切り替わることを確認する。
- [ ] false でも不正な辺上の点・不明 ID は拒否する。false に大きな余白を与えても true 側の探索バッファを変えない。
- [ ] 全 true の既存経路、余白の脱出、斜線 FIXED、端点不成立と必須点衝突の優先順位、VIA の自己重複検査を回帰確認する。

## 完了条件

本番・試験がコンパイルでき、廃止型への参照が残らない。routing/contract.md と validation/fixed.md の現行契約を同期する。15c の実プロセス試験は別に判定する。

変更した契約、試験結果、未検証事項を報告する。後続は [15c](15c-passable-endpoints.md)、[15f](15f-routing-plan.md)。

## 対象外

通過用の別公開型、互換性だけの旧型、application のグループ化。
