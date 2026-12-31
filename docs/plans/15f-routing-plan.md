# 15f　辺ごとの障害物判定と配線グループを組み立てる

- 対象　application
- 前提　[15a](15a-container-endpoints.md)、[15b](15b-node-migration.md)
- 参照　[ADR-0018](../adr/0018-obstacle-policy.md)、[ADR-0020](../adr/0020-routing-node-policy.md)、[ADR-0021](../adr/0021-routing-execution-policy.md)、[ADR-0023](../adr/0023-diagnostic-policy.md)
- 共通事項　[実装計画・共通例 P1/P2・試験コマンド](14-15-implementation-plan.md)

## 目的

配置結果と解決済み属性から、FIXED 検査および AUTO・VIA 探索に共通の障害物集合を求める。

## 実施手順

1. 解決済みモデル側の z を出現 ID と辺 ID で参照する。LayoutResult に z を複製しない。図形・コンテナ本体のみを shape.z > flow.z で判定し、端点も例外にしない。取得できない z を 0 で補わない。
2. AUTO・VIA を障害物の出現 ID 集合の完全一致でまとめる。型 ID・z 値・端点・集合の件数だけでは判定しない。空集合も扱う。FIXED の判定結果は検査側に渡す。
3. 各要求に true の障害物と必要な false の接続対象を含める。ConnectionPoint の位置と方向、VIA の絶対点列と順序を維持する。FIXED を探索辺にも障害物にも加えない。
4. グループ内は辺 ID 辞書順、グループ間は最小辺 ID 辞書順で確定する。入力の列挙順に依存させず、ルーター呼び出しとは分離する。

## 受入試験

- [ ] 総覧の P1 でグループの内容・順番と Node.obstacle を照合する。注釈と同じ z の辺でも通過できることを確認する。
- [ ] 異なる z で同一集合、異なる端点で同一集合、空集合、FIXED のみ、辺なし、入力を逆順にした場合を検査する。
- [ ] 同じ出現のフラグがグループ間で異なる場合に他要求へ変更が漏れない。ラベル文言変更で所属が変わらない。

## 完了条件

外部プロセスなしで全要求の辺 ID 列、障害物集合、端点と VIA 点列を照合できる。FIXED の有無だけで探索回数が増えない。

変更した契約、試験結果、未検証事項を報告する。後続は [15g](15g-fixed-gate.md)、[15h](15h-routing-execution.md)。

## 対象外

実際の探索、描画順の決定、z の型既定値の策定。
