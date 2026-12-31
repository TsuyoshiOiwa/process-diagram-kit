# ADR-0023　application が診断を統合し、配線の実行順と診断の表示順を決める

- 決定日　2026-12-31
- 状態　採択（設計判断。実装・検証状況は別管理）
- 関連　[ADR-0021](0021-routing-execution-policy.md) の実行順・表示順・グループ失敗時の対象 ID を決定する。各工程の停止条件は [ADR-0022](0022-application-policy.md) に従う。

## 背景

グラフ全体の失敗時には後続グループを実行しない。入力の列挙順によって処理順が変わると、同じ図でも停止までに得られる診断が変わる。配線要求の順序を固定し、CLI と Java API の利用者に同じ形式・順序で診断を返す。

## 決定1　診断の変換は application に集約する

各パッケージは固有の診断型を維持する。application が LayoutDiagnostic、FIXED 検査の Diagnostic、配線の失敗・警告などを次の共通型へ変換し、エラーと警告を1つのリストで返す。人向けの文面や JSON への整形は cli が担当する。

```java
public record BuildDiagnostic(
    Severity severity,
    Phase phase,
    String code,
    List<String> targetIds,
    String message
) {}

public enum Severity {
    ERROR, WARNING
}

public enum Phase {
    REGISTRY, DIAGRAM, LAYOUT, FIXED_VALIDATION, ROUTING,
    EDGE_LABEL_LAYOUT, SCENE, GEOMETRY_VALIDATION, RENDER, OUTPUT
}
```

- Severity と Phase は application 独自の型とする。INFO は設けない。
- code は発生元のコードを文字列で引き継ぐ。各パッケージのコード一覧を application の enum に複製しない。発生工程は phase から識別できる。
- targetIds には作図者が原本で追跡できる出現 ID・辺 ID を格納する。対象を特定できなければ空リストとする。仮想ノードや分割辺の内部 ID は公開しない。
- message は原因の説明とする。機械的な判定には severity・phase・code を使う。

## 決定2　配線要求の実行順を固定する

1. 同じ障害物集合を持つ AUTO・VIA の辺をグループ化する。
2. 各グループ内の辺を辺 ID の辞書順に並べ、この順に RoutingRequest に格納する。
3. 各グループの最小辺 ID を比較し、辞書順にグループを実行する。グループ専用の ID は設けない。

これは application が要求を渡す順序を定める。グループ内は1回のグラフ単位の呼び出しを維持し、ルーター内部の探索順は規定しない。

## 決定3　グループ全体の失敗は1件で返す

RoutingResult.Failed は ERROR を1件だけ生成し、失敗したグループの全辺 ID を辞書順で targetIds に格納する。対象一覧は失敗の影響範囲を表し、各辺の入力が不正だったことを意味しない。RouteResult.Failed は当該辺の失敗として扱う。未実行のグループに診断を追加しない。

例えば、次の3グループのうち2番目でタイムアウトした場合、1番目で得た診断を保持し、3番目は呼ばない。

| 実行順 | 要求に含める辺 ID | 結果 |
|---|---|---|
| 1 | flow-001、flow-004 | flow-004 が NO_ROUTE |
| 2 | flow-003、flow-005 | グラフ全体が TIMEOUT |
| 3 | flow-006、flow-007 | 未実行 |

この例では NO_ROUTE と TIMEOUT の計2件を返す。TIMEOUT の診断例を示す。

```json
{
  "severity": "ERROR",
  "phase": "ROUTING",
  "code": "TIMEOUT",
  "targetIds": ["flow-003", "flow-005"],
  "message": "配線処理がタイムアウトしました。"
}
```

## 決定4　診断の表示順を統一する

application が以下の優先順位で整列し、cli はその順序を維持する。

| 優先順位 | 比較項目 | 順序 |
|---|---|---|
| 1 | severity | ERROR、WARNING |
| 2 | phase | 決定1の Phase の宣言順（工程順） |
| 3 | targetIds | リストを先頭から辞書順に比較し、共通部分が同じなら短い方を先にする |
| 4 | code | 辞書順 |
| 5 | message | 辞書順 |

決定3の例では、表示時に flow-003 が flow-004 より先になるため、TIMEOUT、NO_ROUTE の順になる。実行時に収集した順序と表示順は異なり得る。
