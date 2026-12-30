# 11b　現行設計を主題別の設計書に書き起こす

- 配置候補　`docs/plans/11b-current-design-docs.md`
- 入力　この指示書、[文書・コメント規約](../design/engine/documentation-policy.md) の 1章・2章、[エンジン設計の索引](../design/engine/README.md)、[11a の結果書](11a-documentation-policy-review.md) (D1〜D5 の根拠と引き継ぎ)、[エンジン開発ガイド](../../engine/README.md)、本番コードと試験、`docs/adr/`。
- 基準　11a 完了時点の HEAD `d950776` と 11a の未コミット差分 (索引、開発ガイドの 1 行、結果書)。実作業では手元の HEAD と未コミット差分を確認する。基準への切り戻しは行わない。
- 役割　11b担当は、現行の責務・契約・処理の順序・失敗の扱い・確認方法を、本番コードと試験に辿れる形で設計書に書き起こし、索引と対応表を作る。既存の説明 (開発ガイド、Javadoc) は削らない。仕様を変えない。差異の確認は 11c、削減は 11d・11e が行う。ADR の追加・改訂とコードの変更は開発担当の別作業。

## 1. 到達点と変更範囲

後続の担当者が、索引から現行契約・処理の順序・失敗の扱い・確認する試験まで、開発ガイドを読まずに辿られる状態にする。設計の再検討、ADR の要約の再作成、未実装部分の設計は不要。

| 区分 | 対象 | 11bで行うこと |
|---|---|---|
| 新規 | docs/design/engine/overview.md | 横断的な依存方向、主題の一覧、状態の一覧、未着手のパッケージ |
| 新規 | docs/design/engine/ 配下の主題別設計書 | 規約 2章のひな型で現行設計を書き起こす。候補は手順2 |
| 追記 | docs/design/engine/README.md | 「機能別の参照先」を「作業・疑問 → 読む節 → 主要な型 → 確認する試験」の一行形式で埋める。11a で置いた 2 行は残す |
| 作業記録 | docs/plans/11b-current-design-docs-review.md | 主題の一覧、既存資料と移行先の対応表、検証、引き継ぎ |

**対象外**　Java・テスト・pom.xml の変更、開発ガイドや Javadoc の削除・削減・書き換え (11d・11e)、ADR の追加・改訂、仕様の変更や新設、未実装パッケージの空文書、AGENTS.md と .opencode の変更、11c 以降の作業。

## 2. 実施手順

### 手順1　作業前の状態を記録する

リポジトリ直下で次を実行する。存在しないパスは未配置として扱う。

```sh
git rev-parse HEAD
git status --short
git diff --stat
git ls-files -- 'docs/design/**' 'docs/adr/*.md'
ls docs/design/engine/
wc -lc engine/README.md
```

1. 適用される AGENTS.md、担当定義、規約を確認する。規約は 1章 (情報の置き場所、差異が見つかったときの必須手順) と 2章 (探し方と分割、ひな型、状態の区分) を読む。
2. `docs/design/engine/` に既存の設計書があれば内容を確認する。上書きしない。同じ主題のファイルがある場合は差異を明記して競合しない範囲を進める。
3. 基準から変わった前提 (HEAD、未コミット差分、開発ガイドの行数) を記録する。11a 完了時点の開発ガイドは 747 行 / 158,957 バイト。

### 手順2　主題と状態を決める

本番パッケージと責務から主題を決める。候補は次のとおり。配置は実際の責務を確認して決める。規約 2章の例にある `routing/fixed.md` は名前の例であり、FIXED の検査を自動配線の責務に含めてよいという意味ではない。

| 候補 | 対象 | 根拠となる本番の型 | 状態 |
|---|---|---|---|
| overview.md | 横断 | geometry ← routing ← routing.libavoid の依存方向。validation は routing と geometry に依存し、routing.libavoid には依存しない | — |
| geometry.md | 座標と経路の値 | `Point`、`Rect`、`Polyline`、`Segment`、`Side`、`Intersections` | 実装済み |
| routing/contract.md | 配線の入出力と公開契約 | `EdgeRouter`、`RoutingRequest`、`RoutingResult`、`RouteRequest`、`RouteResult`、`Endpoint`、`RoutingShape`、`Node`、`Obstacle`、`FixedRoute`、`EdgeId`、`NodeId`、`RouteFailureKind`、`RoutingFailureKind` | 実装済み (VIA は採択済み・未実装) |
| routing/constraints.md | 経路の検証 (出口規則・接続方向・禁止領域) | `RouteConstraints`。AUTO の検証と FIXED の検査で共有 | 実装済み |
| routing/libavoid.md | ELK Libavoid との接続 | `LibavoidEdgeRouter`、`ElkGraphMapper`、`ElkLayoutInvoker`、`EndpointValidator`、`RouteValidator`、`LibavoidFailureClassifier` | 実装済み |
| validation/fixed.md | FIXED の配線前検査 | `FixedRouteValidator`、`FixedEndChecker`、`FixedIntrusionChecker`、`Diagnostic`、`DiagnosticCode`、`Severity`、`FixedEdge`、`FixedEnd`、`EdgeEnd` | 実装済み |

- `routing/contract.md` に VIA を書く場合は「採択済み・未実装」の節に限る。ADR-0012・0013 の候補数、警告型、再探索手順を現行契約に混ぜない。試作 (`ViaCandidateA`、`ViaEdge`、`ViaOrderChecker`、`SelfOverlapAnalyzer`) は `src/test` の所在を書くだけにする。
- 状態は機能単位で「実装済み」「一部実装」「採用済み・未実装」「試作」「未決定」を区別する。「一部実装」は対応範囲を列挙する。検証の有無や環境は別に書く。
- `Identifiers`、`Margins` など小さな型は、公開・私有を本番コードで確認して該当する主題に置く。
- SemanticValidator、GeometryValidator、layout、scene、render、diagram、registry、process、application、cli は未着手であり、overview.md に一行で挙げるだけにする。空文書を作らない。
- 開発ガイドの「2. パッケージの責務」「3. 処理順と依存方向」「実装済みの動作」「LibAvoidEdgeRouter の処理」「決定済みで未実装の仕様 (ADR-0002)」と、公開型の Javadoc を書き起こし元にする。ただし「現在何が動くか」は本番コードと試験で確認する。

### 手順3　ひな型で書き起こす

規約 2章のひな型 (責務と境界 / 現行契約 / 処理と不変条件 / 失敗と警告 / 確認方法 / 採択済み・未実装 / 関連資料) を使う。責務、状態、現行契約、確認方法は必須。該当しない節は省略できる。

- 各節の根拠を型名・メソッド名・試験クラス名または試験メソッド名で示す。行番号を使わない。
- 実行していない結果は「コード確認」「既存の記録」と明記する。実測値は結果書への参照にし、設計書には現行の制約を書く。
- 同一条件に複数の結果があり得る場合は優先順を書く。配線では入力例外、辺単位の失敗、グラフ全体の失敗、警告を区別する。
- 境界接触と内部侵入、元の図形と探索用表現など、実装を誤りやすい区別を保つ。
- ファイル名は英小文字の kebab-case、本文は日本語、型・列挙値・コマンドは実際の表記、参照は相対リンクと安定した見出し・型名・試験名。
- 1 ファイルが概ね 500 行を超える場合は分割を検討する。`FixedRouteValidator` (410 行) と `RouteConstraints` (352 行) が該当し得る。行数は目安であり、一つの規則を追えなくなる分割はしない。

### 手順4　索引を埋める

`docs/design/engine/README.md` の「機能別の参照先」を、規約 2章の「作業・疑問 → 読む節 → 主要な型 → 確認する試験」の一行形式で埋める。各行から設計書の該当節へ相対リンクを張る。各設計書の冒頭から索引へ戻るリンクを置く。実在するファイルだけをリンクする。

### 手順5　対応表を作る

結果書に、既存資料の節と移行先の対応表を作る。削除はしない (11e が行う)。

| 既存資料の節 | 移行先 | 備考 |
|---|---|---|
| 開発ガイド「実装済みの動作」の各箇条書き | 該当する設計書の節 | |
| 開発ガイド「LibAvoidEdgeRouter の処理」の 1〜8 | routing/libavoid.md の処理の節 | |
| 開発ガイドの各結果記録 (07、07a、08、08a、09〜11) のうち現行仕様の部分 | 該当する設計書の節 | 実測・経緯は開発ガイドに残す |
| ADR の決定番号 | 設計書の「関連資料」 | ADR 自体は移さない。ADR-0013 は ADR-0012 の決定7・10・13 の差分であることを書く |
| 公開型の Javadoc | 対応する設計書の「現行契約」 | Javadoc は削らない |
| 11a の結果書の D1〜D5 | D1 は routing/contract.md、D2 は routing/libavoid.md、D3 は validation/fixed.md、D5 は VIA の「採択済み・未実装」 | 移行先をここで確定させる |

- 書き起こし時に現行と違う記述を見つけたら、設計書には本番コードと試験で確認できたことを書き、差異は結果書の「引き継ぎ」に記録して 11c に渡す。修正しない。

### 手順6　検証する

```sh
git status --short
git diff --check
git diff --stat -- engine/src engine/pom.xml docs/adr AGENTS.md .opencode
```

- 新規ファイルは `git diff` に含まれないため、本文を直接確認する (末尾改行、行末空白)。
- 設計書に書いた試験クラス名・試験メソッド名が実在することを `grep -rn` で確認する。
- 設計書から索引、索引から設計書、索引から開発ガイドへの相対リンクが解決することを、次のスクリプトで確認する。`docs/design/engine/` 配下と開発ガイドの相対リンクをすべて調べる。

```sh
python3 - <<'PY'
import re
from pathlib import Path
files = sorted(Path("docs/design/engine").rglob("*.md")) + [Path("engine/README.md")]
bad = []
for f in files:
    s = f.read_text(encoding="utf-8")
    assert s.strip() and s.endswith("\n"), f
    assert all(line == line.rstrip() for line in s.splitlines()), f
    for link in re.findall(r"\]\(([^)#\s]+)(?:#[^)]*)?\)", s):
        if link.startswith(("http://", "https://", "mailto:")):
            continue
        if not (f.parent / link).resolve().exists():
            bad.append((str(f), link))
assert not bad, bad
print("OK", len(files))
PY
```

- 対象外の差分が作業前から増えていないことを確認する。既存の差分は失敗扱いにしない。
- 11b は文書だけの変更のため、Maven の全件試験は要求しない。未実行なら明記する。

## 3. 結果書とレビュー依頼

結果書は次の構成を使う。コマンドの全出力、設計書全文、過去の検証表を貼らない。

```markdown
# 11b　現行設計の書き起こし結果

## 対象と変更
基準HEAD、変更ファイル、既存差分の有無。

## 主題の一覧
| ファイル | 対象 | 状態 | 行数 | 根拠とした主な型・試験 |

## 対応表
既存資料の節と移行先。移動させなかった情報と理由。

## 検証
実行したコマンドと結果、未実行項目、対象外差分の確認。

## 引き継ぎ
11cで確認すべき差異の候補、書き込み時に見つけた不一致、開発ガイドの重複の候補、レビューで判断してほしい点。
```

レビュー依頼には、結果書、索引、設計書の一覧を確認できる差分またはコミットを添える。未追跡のままなら新規ファイルの本文も渡す。コミットや push の有無は依頼者の運用に従う。

## 4. 11b 完了条件

- [ ] 主題別の設計書がひな型に沿い、本番コードと試験に辿れる根拠 (型名・試験名) を示す。
- [ ] 状態が機能単位で区別され、未実装・試作が現行節に混入していない。
- [ ] 索引から各設計書へ、各設計書から索引へ戻れる。
- [ ] 対応表があり、既存の説明 (開発ガイド、Javadoc) を削っていない。
- [ ] Java、テスト、依存、ADR、エージェント設定に対象外の変更を加えていない。
- [ ] リンク、新規ファイル、差分を検査し、未確認事項を明示した。
