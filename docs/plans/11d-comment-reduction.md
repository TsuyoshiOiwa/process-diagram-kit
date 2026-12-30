# 11d　本番コードと試験のコメントを削減する

- 配置候補　`docs/plans/11d-comment-reduction.md`
- 入力　この指示書、[文書・コメント規約](../design/engine/documentation-policy.md) の 3章 (必須の判断順、判断例)、[エンジン設計の索引](../design/engine/README.md)、11b の設計書、11c の結果書 (11d 用の区分、意図的に残した警告)、[11a の結果書](11a-documentation-policy-review.md) の Javadoc の基準。
- 基準　11c 完了時点。着手時に HEAD と未コミット差分を記録する。基準への切り戻しは行わない。
- 役割　11d担当はコメントだけを削減する。公開契約と局所的な理由は残し、削った情報の保存先を示す。Java の実行内容、試験の期待値、ツール指示は変えない。設計書の内容は変えない (足りない場合は結果書に記録する)。削減率、文字数、Javadoc 件数だけで合否を決めない。

## 1. 到達点と変更範囲

公開契約と局所的な理由が残り、設計書・ADR・結果書に移行済みの重複、読み上げ、古い作業順が除かれた状態にする。変更前後で同条件の試験結果が同じであることを確認する。

| 区分 | 対象 | 11dで行うこと |
|---|---|---|
| 修正 (コメントのみ) | engine/src/main/**/*.java | 移行済みの重複、読み上げ、古い作業順、反復を削る。公開契約と局所的な理由は残す |
| 修正 (コメントのみ) | engine/src/test/**/*.java | 同じ基準を適用する。期待値の由来は維持する |
| 作業記録 | docs/plans/11d-comment-reduction-review.md | 前後の測定、分類の集計、代表例、検証、引き継ぎ |

**対象外**　Java の実行内容の変更、試験の期待値の変更、pom.xml、設計書・開発ガイド・ADR の内容の変更、AGENTS.md と .opencode の変更、ライセンス・生成コードの管理表示・静的解析やフォーマッタの制御コメントなどの保護対象 (基準時点で存在しないが、追加されていたら守る)。

## 2. 実施手順

### 手順1　事前条件を確認する

```sh
git rev-parse HEAD
git status --short
java -version
mvn -version
mvn -f engine/pom.xml clean verify
mvn -B -f engine/pom.xml org.apache.maven.plugins:maven-javadoc-plugin:3.12.0:javadoc
```

- 試験件数・失敗・エラー・スキップを `engine/target/surefire-reports/` で記録する。ADR-0013 の記録では 379 件、失敗 0 (基準 `f2d6b1b`)。着手時に確認する。
- `javadoc:javadoc` は errors 0 であることを確認する。errors があれば 11c の結果書を確認し、`<caption>` 欠缺など Javadoc の形式エラーなら先に別コミットで解消する。解消しても残る場合は依頼者に報告して待つ。
- warnings の件数と内訳を記録する。11a 時点では 98 件 (`no @return` 40、`no comment` 29、`no @param` 28、`no main description` 1)。
- プラグインは pom.xml に宣言されていないため、版を指定した完全修飾ゴールを使う。

### 手順2　作業前の測定を記録する

```sh
# ファイル別: 全行 / Javadoc 行 (/** 〜 */) / 行コメントのみの行
for f in $(find engine/src -name '*.java' | sort); do
  printf "%s %d %d %d\n" "$f" "$(wc -l < "$f")" \
    "$(awk '/\/\*\*/{c=1} c{n++} /\*\//{c=0} END{print n+0}' "$f")" \
    "$(grep -c '^\s*//' "$f")"
done
```

11a 完了時点の基準 (参考。合否ではない)。

| 対象 | ファイル数 | 全行 | Javadoc 行 | 行コメントのみの行 |
|---|---|---|---|---|
| src/main | 38 | 3,197 | 1,125 | 41 |
| src/test | 29 | 12,259 | 880 | 653 |

Javadoc 行が多い本番ファイルは `FixedRouteValidator` (144)、`RouteConstraints` (120)、`ElkGraphMapper` (65)、`LibavoidEdgeRouter` (57)。試験では `ViaCandidateA` (286)、`ViaOrderChecker` (91)、`SelfOverlapAnalyzer` (84)、`ViaMixedSpikeTest` (81)。行コメントは行末コメントを含まない。

### 手順3　対象を選ぶ

- 本番コードを先にし、1 パッケージ (または 1 ファイル) ずつ差分にする。候補の順は `validation`、`routing`、`routing.libavoid`、`geometry`。
- 試験は本番の次に扱う。
- 試作 (`ViaCandidateA`、`ViaEdge`、`ViaOrderChecker`、`SelfOverlapAnalyzer` と `ViaFeasibilitySpikeTest`、`ViaVerificationSpikeTest`、`ViaMixedSpikeTest`、`ViaOrderCheckerTest`、`SelfOverlapAnalyzerTest`) は 12 で本番へ移設または整理される (ADR-0012「移行費用」)。手を付けないか、読み上げの明らかな反復だけにする。判断を結果書に明記する。

### 手順4　規約 3章の判断順で分類する

各コメント (Javadoc、行コメント、ブロックコメント) を次に分ける。判断順は規約 3章の 1〜5 の順に適用する。

| 分類 | 処置 | 根拠 |
|---|---|---|
| 保護 | 残す | ライセンス、生成コードの管理表示、静的解析・フォーマッタの制御、外部ツールが解釈する指示 |
| 公開契約 | 残す | 公開 API の利用者が実装を開かずに呼び出せる情報 (null、例外、入力の変更可否、結果順、単位、許容誤差、副作用) |
| 局所的な理由 | 残す (1〜3 行を目安) | 順序依存、数値誤差、外部ライブラリの制約、意図的な例外処理、回帰を防ぐ理由。条件と破ったときの影響を近くに書く |
| 移行済み | 削る | 設計書の節に同じ意味がある (11b の対応表、11c の区分)。保存先の節名を記録する |
| 読み上げ・反復・古い作業順 | 削る | 名前や制御構造の読み上げ、同じ説明の反復、完了した作業手順 |
| 追跡中 | 残す | TODO、既知の不具合、試験の期待値の由来。解決または追跡先を確認するまで維持する |

- 参照番号 (ADR-0006 決定4 など) だけに置き換えない。
- 削る前に移行先に同じ意味が残ったことを確認する。未移行なら残して報告する。「移行済み」と報告する前に、移行先の節を読み返す。
- Javadoc の `<caption>` と 11c で補った公開契約は削らない。
- 警告を消すためだけの `@return`・`@param` を足さない。11c で「意図的に残す」とされた警告はそのままにする。

### 手順5　差分をコメントだけにする

変更前後で、コメントを除いたコードが同じことを確認する。方法の例を次に示す。別の方法でもよいが、方法と結果を結果書に記す。

```sh
# 1) コメントと空白を除いた文字列を、変更前 (HEAD) と変更後で比べる
f=engine/src/main/java/io/github/tsuyoshioiwa/pdk/validation/FixedRouteValidator.java
strip() { python3 -c '
import re, sys
src = sys.stdin.read(); out = []; i = 0; n = len(src)
while i < n:
    if src.startswith("//", i):
        j = src.find("\n", i); i = n if j < 0 else j
    elif src.startswith("/*", i):
        j = src.find("*/", i + 2); i = n if j < 0 else j + 2
    elif src[i] in "\"\x27":
        q = src[i]; out.append(q); i += 1
        while i < n and src[i] != q:
            if src[i] == "\\": out.append(src[i]); i += 1
            out.append(src[i]); i += 1
        if i < n: out.append(q); i += 1
    else:
        out.append(src[i]); i += 1
print(re.sub(r"\s+", "", "".join(out)))'; }
diff <(git show HEAD:"$f" | strip) <(strip < "$f") && echo "code unchanged"
# 2) コンパイル結果でも確認する (テキストブロックを含む場合はこちらを併用)
javap -p -c -cp engine/target/classes io.github.tsuyoshioiwa.pdk.validation.FixedRouteValidator
```

- コメント整理と挙動変更は別の差分に分ける。挙動の変更が必要になったら作業を止めて依頼者に報告する。

### 手順6　検証する

```sh
mvn -f engine/pom.xml clean verify
mvn -B -f engine/pom.xml org.apache.maven.plugins:maven-javadoc-plugin:3.12.0:javadoc
git diff --check
git status --short
git diff --stat -- engine/pom.xml docs/adr docs/design AGENTS.md .opencode
```

- 試験件数が基準と同じで、失敗・エラー・スキップが 0。結合試験 (`@Tag("integration")`) が対象に含まれたかをレポートで確認する。実行ファイルが起動できない環境では結合試験を未検証として報告する。
- javadoc は errors 0、warnings は基準より増えない。
- 手順2 の測定を再度実行し、前後を記録する。
- 対象外のパスに差分がないことを確認する。

### 手順7　代表例を残す

結果書に、削ったコメントの要旨と保存先を示す代表例を 3 件以上残す (本番から 2 件以上、試験から 1 件以上)。11a の結果書の D1〜D3 が判断の例になる。`LibavoidEdgeRouter` の「端点の補正で隠さない。非直交の応答は補正の前にグラフ全体の失敗にする。」は局所コメントとして残し、検査順の全体は設計書に置く。

## 3. 結果書とレビュー依頼

結果書は次の構成を使う。コマンドの全出力、差分全文、過去の検証表を貼らない。

```markdown
# 11d　コメント削減の結果

## 対象と変更
基準HEAD、対象ファイル、既存差分の有無。

## 前後の測定
| 対象 | 全行 | Javadoc 行 | 行コメント行 | 前 | 後 |
目安であり合否ではない。

## 分類の集計
保護 / 公開契約 / 局所的な理由 / 移行済み / 読み上げ / 追跡中 の件数。

## 代表例
削ったコメントの要旨、保存先 (設計書の節・ADR・結果書)、残した理由。

## 検証
試験件数の前後、javadoc の errors と warnings の前後、コメント以外の差分がないことの確認方法と結果。

## 引き継ぎ
残した保留箇所、12 で整理する試作のコメント、設計書に不足があって残した説明、レビューで判断してほしい点。
```

レビュー依頼には、結果書と、コメントだけの差分を確認できる差分またはコミットを添える。変更前後で同条件の試験結果を比較できるように、実行コマンドと件数を添える。

## 4. 11d 完了条件

- [ ] 公開契約と局所的な理由が残り、削った情報の保存先を示した。
- [ ] Java の実行内容、試験の期待値、ツール指示を変えていない。変更前後で同条件の試験 (件数・失敗) が同じ。
- [ ] `javadoc:javadoc` の errors が 0 で、warnings が増えていない。
- [ ] 差分がコメントだけであることを確認し、その方法を記録した。
- [ ] pom.xml、設計書、開発ガイド、ADR、エージェント設定を変えていない。
- [ ] 未移行の情報を削っていない。保留箇所を明示した。
