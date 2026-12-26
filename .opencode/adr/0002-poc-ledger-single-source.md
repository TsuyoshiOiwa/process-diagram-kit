# ADR-0002: 要素 ID 台帳の単一ソース化 (台帳からの d2 自動生成) の PoC

- **ステータス**: Proposed (PoC 実施済み。採用判定は作図者による使用感の確認待ち)
- **決定日**: 2026-12-14 (PoC 実施日)
- **改訂**: 2026-12-26 台帳を md の表から JSON (`component-list.json`) に変更 (選択肢 E、D1、D2、4.1 を更新)
- **対象**: `examples/component-list.json`、`examples/component-list.d2`、`.vscode/<dir>.component-list.code-snippets`、
  `scripts/ledgergen.py`、`scripts/ledgercheck.py`、`Makefile`、`examples/UC-*.d2`、`examples/BUC-*.d2`
- **企画書**: `.opencode/plans/0001-ledger-single-source-poc.md` (背景・効果・リスクの詳細はこちら)

---

## 1. 背景・課題 (Context)

台帳 `component-list.md` で要素 ID と名前を管理し、各図はキーに要素 ID を使い、名前をラベルとして
書き写す運用だった。台帳の情報が図へ手で転記されるため、新規図の作成時の書き写し、台帳の改名時の
全図の修正、図ごとの折返し位置の調整が発生し、整合を確認する手段がなかった。
`examples/` の時点で ID・文面・タイトル・折返し・更新日時の形式についてズレがあった
(企画書 1 章)。

## 2. 検討した選択肢 (Considered Options)

| 案 | 概要 | 評価 |
|---|---|---|
| A. 整合チェックのみ | 台帳と図を照合してズレを検出する | 手間そのものは減らない。評価用・安全網として一部採用 |
| **B. 台帳 d2 の生成と import** | **台帳から d2 を生成し、図は ID で import する** | **採用 (PoC)。転記と改名追随の作業をなくす唯一の案** |
| C. スケルトン生成 / D. AI 手順の組込み | 図の雛形や手順を道具・スキルで支援する | 作成時のみ有効。見送り |
| E. 台帳レイアウト変更 | ネストリストを JSON 形式にする (PoC 中は一旦フラットな 1 表にした) | 採用。解析を `json` モジュールに任せられ、項目の追加にも強い |
| F. 利用状況レポート / G-2. VS Code 拡張 | 使用図の一覧 / ホバー・ジャンプ | 別ブランチで試験予定 (未実施) |
| G-1. 生成スニペット | 台帳から VS Code 用スニペットを生成する | 採用。生成スクリプトだけで完結する |
| 正本を d2 にする / build 時の自動生成 | d2 を手で書く / `make build` 内で生成する | 不採用 (台帳を読み書く人が d2 を書く人とは限らない / CI 改修を伴う) |

## 3. 主要な設計判断と根拠 (Decisions & Rationale)

### D1. 正本は台帳ファイル (JSON)、生成物を Git にコミットし、build 時には自動生成しない

- 台帳 (`component-list.json`) を正本とし、`make ledger` (別コマンド) で
  `component-list.d2` と `.vscode/<台帳のディレクトリ>.component-list.code-snippets` を生成する。
- 生成物をコミットするのは、VS Code 拡張のプレビューが生成を実行しないため (生成物が常に存在する必要がある)。
- build 時の自動生成は CI 改修を伴うため PoC では行わない。生成を忘れた場合は
  `scripts/ledgercheck.py` の鮮度検証 (再生成して差分比較) で検出する。

### D2. 台帳は JSON (フラットな配列。キーは kind / id / name / parent)

- `{"components": [ ... ]}` に要素を並べる (1 要素 1 行)。`kind` と `id` は必須。`name` と `parent` は省略可
  (空欄と同じ)。親のない要素は `parent` を書かない。
- キーは必要最小限にして開始する (台帳の書式が kit の仕様になるため、後からの変更コストを抑える)。
- 種別は `Domain` / `Business-Usecase` / `Usecase` / `Pool` / `Lane` / `Data-Object` / `Data-Variation` /
  `Data-Store` / `Task` / `Event`。未知の種別、ID の書式の不一致、ID の重複、存在しない親、未定義のキーは
  エラーにする。
- `Domain` と `Event` は図に対応する要素が決まっていないため生成しない (未決事項)。
- JSON にした理由: PoC 当初の md の表は、ヘッダー判定・表の状態追跡・列数チェックを手書きの parser で
  読んでいた。JSON にして読み込みを `json` モジュールに任せることで `scripts/ledgergen.py` が単純になり、
  他ツールやエージェントも台帳を直接読める。検証規則 (種別・ID・親) は変更していない。
- トレードオフ: JSON にはコメントを書けないため、書式の説明は `scripts/ledgergen.py` の docstring と README に
  置く (台帳ファイルの冒頭に書いていた説明は廃止)。末尾のカンマは不可 (構文エラーとして行番号を示す)。
  エディタの整形 (Format Document) に掛けると 1 要素が複数行に展開されるため掛けない。
- 採用しなかった並び方: 種別ごとのグループ分け (種別を 1 回だけ書けるが、種別の追加でトップレベルのキーが
  増える)、入れ子構造 (親の意味が種別ごとに違い、Task→Lane、Usecase→Usecase、Data-Variation→Data-Object の
  関係を 1 本の木にできない)。JSON Schema ファイルは作らない (検証は `scripts/ledgergen.py` の 1 か所に置く)。

### D3. 図は `@../<台帳のディレクトリ>/component-list.ID` で部分 import する

- 図、台帳 d2、テンプレートの多段 import が d2 v0.9.0 で動作し、SVG は現行の直書きと一致することを確認した
  (内部 ID を除くバイト一致、`tmp/` コピー経由のビルドでも一致)。
- `@../lib` と同じ規則なので、図をその場でコンパイルするときも `make` 等で `tmp/` にコピーするときも
  同じように解決される。台帳と図は同じディレクトリに置く。
- 生成物 `component-list.d2` は `make build` / `make check` のコンパイル対象から除外する (図ではないため)。
- 台帳にないキーの import はコンパイルエラーになるため、`make check` が未知 ID の検出を兼ねる。
- ブロック形式 (`ID: { ...@… }`) も同じ部分 import であり、座標を指定する要素の標準の書き方は D9 とする。

### D4. title も台帳から import し、更新日時は別の text 要素に分離する

- 生成物の `titles` 配下に Usecase / Business-Usecase の title 用 text を置き、
  `title: @../examples/component-list.titles.UC-01003` で import する (描画は直書きと一致)。
- 更新日時は図ごとの情報のため台帳に置けない。`description` クラスの text 要素 `更新日時` として
  title の下 (`near: top-center`) に置き、表記は `YYYY-MM-DD` に統一した (既存の値を維持)。
- ヘッダーコメントとプール・レーンのコメントは ID と備考のみとし、名前やレーン構成を書き写さない。

### D5. 名前の折返しは生成時に行う

- 台帳の名前は純テキスト (手で折り返さない)。生成時に幅 10 以上の名前を 2 行に折り返す
  (全角 1、半角 0.5 で測り、中央に近い助詞の直後で改行。「を / に」はほぼ同程度なら優先)。
- 既存の折返しの大半を再現し、図ごとに揺れていた折返し (TSK-003004 など) を統一した。

### D6. 1 ノード = 1 台帳要素とし、複数の要素を 1 つのデータオブジェクトにまとめない

- 1 ノードに 2 つの Data-Object をまとめていた UC-01005 / 01006 / 01007 の `TRANSFER-01` は
  `TRANSFER-01a` (DAO-006) と `TRANSFER-01b` (DAO-002) に分離した。
- Data-Object と Data-Variation を重ねていた UC-03001 の `TRANSFER-03` は、Data-Variation (DAV-002) を
  import する形にした (Data-Variation のラベルは親の Data-Object を含む形で生成される)。
- 既存のズレ (UC-01005 の名前、TSK-003002 の文面、記憶原本基本情報の ID) は台帳を正として解消した。

### D7. エディタ支援は生成スニペット (G-1) から始める

- 台帳から VS Code のプロジェクト用スニペット `.vscode/<台帳のディレクトリ>.component-list.code-snippets` を生成し、
  ID を入力したときに補完候補へ名前と親を表示して import 行を挿入する。
- 挿入する import パスは図のディレクトリで決まるため `include` で台帳のディレクトリに限定する。
- ホバー (javadoc 風のポップアップ) はスニペットでは実現できない。必要なら G-2 (VS Code 拡張) で
  別ブランチにて試す (TypeScript の導入要否は未決)。

### D8. 整合性チェックは図が台帳を import していることをスコープにする

- `scripts/ledgercheck.py` は (1) 生成物の鮮度、(2) 台帳由来の文面の直書き (ラベル、`desc.label`、
  md ブロック、旧方式の import、台帳の ID を含むラベル)、(3) import していない台帳要素の使用を検出する。
- 対象図は台帳と同じディレクトリにあり `component-list` を import している `.d2`。台帳を使わない図
  (同じディレクトリの `library-usecase01.d2` など) は対象外にする (同じ ID 系を別の意味で使う図があるため)。
- `ID.class` で台帳要素と同じ ID に別のクラスを指定している場合は警告にとどめる (意図的な使い方があり得るため)。
- make への組込みは未決 (PoC では `python3 scripts/ledgercheck.py <台帳のパス>` で使う)。

### D9. 座標を指定する台帳要素はブロック形式で書く (現行形式も可)

- 要素ごとに `ID: @…` / `ID.top` / `ID.left` と ID を 3 回書く形をやめ、`ID: { …@component-list.ID … top … left }` の
  ブロック 1 つにまとめる (プール・レーンはブロックの先頭に spread を置き、子要素はその後ろ)。
  ID の書き回しが減り、要素の定義が 1 か所に揃う。
- ブロック内の spread は必ず先頭に置く。spread より前に書いた `style.*` / `desc.label` は spread で上書きされて
  消えるため (d2 v0.9.0 で確認。`top` / `left` / `label` は前でも有効だが、規約として統一する)。
- title は md 文字列のため spread できず (`cannot spread import non map into map`)、1 行 import のまま。
  座標などを指定しない要素 (データ要素など) も 1 行のままにする。ブロックは複数行で書き、1 行ブロック
  (`X: {...}`) は使わない (`d2setpos.py` が中を編集できないため)。
- 現行形式も引き続き有効で、`ledgercheck.py` / `d2setpos.py` は両方に対応する。記法の強制はしない
  (チェックの役割は台帳との整合性で、記法はスキルで揃える)。
- 9 本の図の移行結果: SVG は 8 本が移行前とバイト一致、UC-01006 は内部 ID と要素の出現順のみ差 (描画は同じ)。
  `svgcheck.py` の指摘は 5.3 の表と同一。図 9 本の合計行数は 1290 → 1418 行 (葉の要素は 1 件 3 行 → 5 行)。
- スニペットは Task / Usecase だけ `top` / `left` 付きのブロックを挿入する (9 本の図で Task / Usecase は
  すべて座標付きだった)。データ要素・コンテナ・title は従来の 1 行。

### D10. 台帳はディレクトリごとに複数置け、生成物は台帳ごとに分ける

- `make ledger` は `examples/` と `works/` など、台帳 (`component-list.json`) をすべて生成する。
  要素定義は台帳と同じディレクトリの `component-list.d2` に出るため重複しないが、プロジェクト用スニペットは
  `.vscode/` 直下に置く必要があるため、台帳ごとに `.vscode/<台帳のディレクトリ>.component-list.code-snippets`
  に出力する (`examples.component-list.code-snippets`、`works.component-list.code-snippets`)。
- 当初はどの台帳も同じ `.vscode/component-list.code-snippets` を出力先にしており、台帳が 2 つあると
  「生成物の出力先が重複しています」で異常終了していた。
- 1 つのファイルにまとめないのは、台帳を 1 件だけ再生成したときに他の台帳の分が失われるのを避けるため
  (`ledgergen.py` と `ledgercheck.py` は台帳単位で実行する)。同じ ID を別の台帳で使っても干渉しない。
- スニペットの `include` は台帳のディレクトリに限定したままなので、図ごとの補完候補は変わらない。

## 4. 最終設計 (Final Design)

### 4.1 ファイル構成

```text
examples/component-list.json                 台帳 (正本。JSON。1 要素 1 行)
examples/component-list.d2                  生成物: 図が import する要素定義 (216 行)
.vscode/<dir>.component-list.code-snippets  生成物: VS Code 用スニペット (台帳ごと。examples/ は 64 項目)
scripts/ledgergen.py                        台帳の解析と生成 (--check で鮮度確認)
scripts/ledgercheck.py                      台帳と図の整合性チェック (ledgergen を利用)
Makefile                                    ledger ターゲット / 生成物をコンパイル対象から除外
```

### 4.2 種別ごとの生成内容

| 種別 | 生成内容 |
|---|---|
| Task / Usecase | タスクのテンプレート + `desc.label` に名前 (BUC 図では UC がサブプロセスのボックス) |
| Business-Usecase / Usecase | `titles` 配下に title 用の text |
| Pool / Lane | コンテナのテンプレート + ラベル「名前 (ID)」 |
| Data-Object | `data-object` クラス。ラベルは「ID\\n名前」 |
| Data-Variation | `data-variation` クラス。ラベルは「親ID\\n親名前\\nID\\n名前」 |
| Data-Store | `data-store` クラス。ラベルは名前 |
| Domain / Event / 名前空欄 | 生成しない (警告・情報を出す) |

### 4.3 コマンド

| コマンド | 内容 |
|---|---|
| `make ledger` | 台帳から `component-list.d2` とスニペットを生成 (台帳を編集したら実行。台帳が複数あればすべて生成) |
| `python3 scripts/ledgergen.py <台帳> --check` | 生成物が最新か (差分があれば exit 1) |
| `python3 scripts/ledgercheck.py <台帳>` | 鮮度・直書き・未 import を検査 (指摘があれば exit 1、警告のみなら 0) |

## 5. PoC の実施結果 (自動判定)

実施ブランチは `feature/ledger-single-source-poc` (main から作成)。d2 は v0.9.0。

### 5.1 完了条件

| 条件 | 結果 |
|---|---|
| 台帳の改名後に変わるファイルが台帳 (JSON) と生成物のみ | 達成。タスク (5 本で使用)・レーン (9 本)・UC (3 本) を改名したところ、変更ファイルは `component-list.json`、`component-list.d2`、`.vscode/examples.component-list.code-snippets` の 3 つのみ (図ファイルの変更なし) |
| 出力 SVG に新しい名前が反映される | 達成。TSK-003004 → 5 本、ACT-001 → 9 本、UC-01005 → 3 本の SVG に新名前を確認 |
| 台帳由来の文面の直書きがゼロ | 達成。`ledgercheck.py` で issues 0 (警告 2 は下記 6.3 の UC-03001) |
| `make check` が通る | 達成 (22 ファイル) |
| `svgcheck.py` の指摘が移行前比で増えない | 達成 (5.3) |

### 5.2 生成物と図の規模

- 生成物: `component-list.d2` 211 行、スニペット 64 項目 (要素 59 件のうち Domain / Event / 名前空欄を除く)。
- 図 9 本の合計行数: 1333 → 1290 行 (要素定義が 1 行になる一方、分離したデータノードの座標指定で増えた図もある)。

### 5.3 svgcheck の指摘 (移行前 → 移行後)

| 図 | 移行前 | 移行後 |
|---|---|---|
| BUC-01001 | 6 (E-E 5, E-O 1) | 6 (E-E 6) |
| BUC-01002 | 6 (N-N 1, E-E 5) | 5 (E-E 5) |
| UC-01003 / 01005 / 01006 / 01007 | 0 | 0 |
| UC-01004 / UC-01008 | 1 (E-T 1) | 1 (E-T 1) |
| UC-03001 | 6 (E-T 2, E-E 3, E-O 1) | 6 (E-T 2, E-E 3, E-O 1)・同一の指摘 |

BUC-01001 は件数が同数で内訳が変わった (UC-01008 のボックスが狭くなったことで 2 本のフローの重複 (E-O)
が解消され、代わりに交差 (E-E) が 1 件増えた)。GTW-001009 の位置や UC-01008 の位置を変えても
6 件を下回らなかったため、元の位置のまま GTW-001009 の座標だけ固定した。

### 5.4 描画の変化とレイアウト調整

- すべての図で title の下の更新日時が小さくなり (md の 1 行 → 12px の text)、表記が `YYYY-MM-DD` に統一された。
- 名前の統一により、TSK-003002 (UC-01004)、TSK-003004 (UC-01005 / 01006 / 01007)、UC-01005 (UC 図の title、
  BUC 図のボックス)、UC-01008 (BUC 図のボックス) の表示が変わった。
- 分離したデータノード (UC-01005 / 01006 / 01007) は元の位置付近に座標を指定して配置した (svgcheck 0 件)。
- UC-03001 は Data-Variation の形状変更に伴い TSK-003014 から構築失敗通知へのフローの経路が変わったため、
  構築失敗通知・終了失敗を 40px 下に移動して元の経路に戻した (指摘は移行前と同一)。

## 6. 影響・トレードオフ (Consequences)

### 6.1 メリット

- 台帳の改名が `make ledger` 1 回で全図に反映され、図ファイルを手で直す箇所がゼロになった。
- 名前の転記に起因するズレ (ID・文面・タイトル・折返し) が構造的に発生しない。
- 図のソースだけでは名前がわからなくなる点を、補完候補に名前を出すスニペットで補った。

### 6.2 コスト・留意点

- 台帳を編集したら `make ledger` が必要 (build 時には自動生成しない)。`make watch` 中は watch のやり直しが要る。
- CI (`d2-compat-check` のスクリプト検証) に `scripts/ledgergen.py` と `scripts/ledgercheck.py` の登録が
  必要 (次リリース前に実施。PoC ブランチでは未実施)。
- 台帳レイアウトと生成規則 (ラベルの形式、折返し規則) が kit の仕様になる。
- VS Code のスニペットの `include` (ファイル パターン) は比較的新しい機能のため、利用中の VS Code で
  使えるかの確認が要る (使えない場合は全 `.d2` で候補に出る)。
- D2 の多段 import に依存する (既存の d2 版数追随 CI がコンパイル失敗を検知する)。

### 6.3 既知の制約・残課題

- `UC-03001` は BUC 図ではタスクのボックスとして描かれ、UC-01004 / UC-01008 では `UC-03001.class: end-none-event`
  として none 終了イベントに使われている。後者は台帳要素と同じ ID で別の要素を定義しているため
  `ledgercheck.py` が警告する (手直しの対象ではないが、表記ゆれとして人の判断を要する)。
- 台帳を使わない図と同じディレクトリに台帳があると、スニペットの候補は `include` で限定されるが、
  `ledgercheck.py` の対象外判定は import の有無による (旧方式のままの新規図は検出できない)。
- Domain と Event は台帳に登録されていても生成されない。ゲートウェイは台帳に無い。

## 7. 未決事項と次のステップ

- 採用判定: 作図者による使用感の確認 (企画書 2 章の 5 項目) を行い、採用・不採用を判断する。
- F (利用状況レポート) と G-2 (VS Code 拡張) は別ブランチで試す (分岐元・実施時期は未決)。
- `ledgercheck.py` の make への組込みの要否、コマンド名・ファイル名の正式化。
- 既存のズレの解消方針 (台帳を正とした) の確認、更新日時の表示形式と配置、折返し規則の閾値。
- 採用時は CI のスクリプト登録、CHANGELOG の整理、リリースを行う。不採用時は台帳レイアウトの変更と
  整合性チェックだけを残し、図は現行方式に戻す選択肢がある。
