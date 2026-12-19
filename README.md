# process-diagram-kit

[D2](https://d2lang.com/) で BPMN 風の業務プロセス図を描くためのテンプレート・クラス定義集と、
AI エージェント用スキル (opencode) のセットです。

<img src="examples/preview.png" width="720">

## 特徴

- **BPMN 要素を D2 クラスで定義**: イベント / ゲートウェイ / データ要素 / フロー / サブプロセスを
  `class:` 指定だけで使える (アイコン SVG 51 種同梱)
- **プール / レーン / タスクは D2 テンプレート** (部分 import) で提供
- **色トークンの集約**: 配色は `lib/bpmn.d2` の `vars.bpmn` を変更するだけで全体に反映
  (イベント・ゲートウェイのアイコンは除く)
- **独自拡張 (BPMN 非標準) 同梱**: 同一プール内の特定ユーザー宛ての非同期通知を表す
  Notification Flow / Notification Catch Event を提供
- **opencode スキル同梱**: `bpmn-diagram` (作図) / `bpmn-layout` (レイアウト調整) の
  手順・知見がエージェントに継承され、AI 支援下の作図が可能
- **要素 ID 台帳との連携 (PoC)**: 台帳 (`component-list.md`) から要素定義の d2 を生成し、図は ID で
  import する。名前の転記や台帳の改名への追随が不要になる (`make ledger`)

## 前提ツール

| ツール | 用途 |
|---|---|
| [d2](https://d2lang.com/) (v0.9.0+) | コンパイル・整形・検証。レイアウトは `--layout=tala` を使用 |
| VS Code 拡張 `terrastruct.d2` | エディタ内プレビュー・補完 |
| GNU make | 整形・検証・ビルドの統一コマンド |

図内のすべての文字 (太字・斜体指定を含む) に IPA ゴシック (`fonts/opentype/ipafont-gothic/ipag.ttf`) を使う。

## クイックスタート

```bash
# 1. 新規図を作業フォルダへコピー
cp templates/process.d2 works/my-process.d2

# 2. 編集 (クラス・テンプレートの詳細は .opencode/skills/bpmn-diagram/SKILL.md)

# 3. 整形 → 検証 → ビルド
make fmt
make check
make build
open out/works/my-process.svg
```

図の最小構成:

```d2
...@../lib/bpmn

開始.class: start-none-event
開始: 開始
TSK-000001: @../lib/components/task.task
TSK-000001.desc.label: "作業をする"
終了.class: end-none-event
終了: 完了

開始 -> TSK-000001 -> 終了
```

## 独自拡張 (BPMN 非標準)

標準 BPMN では書きにくい「同一プール内の特定ユーザー宛ての非同期通知」を表すため、
次の 2 つの独自クラスを追加している。仕様の詳細は `examples/notification-flow.d2` と
`.opencode/skills/bpmn-diagram/SKILL.md` を参照。

- `start-notification-catch-event` / `intermediate-notification-catch-event`:
  特定ユーザー宛ての通知の到着でプロセスを開始 / 到着を待つイベント (catch、ベル)
- `intermediate-notification-throw-event` / `end-notification-throw-event`:
  通知を発行する中間 / 終了イベント (throw、塗りつぶしベル)
- `notification-flow`: 同一プール内のレーン間の非同期通知を表すフロー
  (メッセージフローはプール間専用のためレーン間には使えない)。
  発行側 (タスクまたは throw) と受信側 (catch) を `<->` で結ぶ。
  実行順序ではなく通知の対応関係を表す

```d2
通知待ち.class: intermediate-notification-catch-event

システム.通知登録 <-> ユーザー.通知待ち: { class: notification-flow }
```

## ディレクトリ構成

```
lib/bpmn.d2                  共通ライブラリエントリポイント (色トークン + クラス再公開)
lib/components/              要素別定義 (task / container / event / gateway / data / stroke)
lib/icons/                   BPMN マーカー SVG アイコン
templates/process.d2         新規図作成用テンプレート
examples/                    利用例・動作確認用の図
examples/component-list.md   要素 ID 台帳 (正本。フラットな 1 表)
examples/component-list.d2   台帳から生成した要素定義 (図はこれを import する。make ledger)
works/                       作業者が作成する図の作業フォルダ
.vscode/                     台帳から生成した VS Code 用スニペット <dir>.component-list.code-snippets (補完候補に名前を表示)
scripts/                     補助スクリプト (座標一括設定・単一ファイルレンダリング・重なり/交差の検査・台帳からの生成と整合チェック)
fonts/                       IPA フォント (レンダリングに使用)
.opencode/skills/            opencode 用スキル (bpmn-diagram / bpmn-layout)
CHANGELOG.md                 変更履歴
out/                         ビルド成果物の出力先 (管理対象外)
```

## コマンド

| コマンド | 内容 |
|---|---|
| `make fmt` | 全 `.d2` を整形 |
| `make check` | 全 `.d2` の検証 (構文検証 + コンパイル) |
| `make build` | templates / examples / works を `out/` に SVG 出力 |
| `make buildpng` | 同上を PNG 出力 |
| `make ledger` | 台帳 (`component-list.md`) から `component-list.d2` と VS Code 用スニペットを生成 (build 時には自動生成しない)。台帳はディレクトリごとに複数置ける (`examples/` と `works/` など) |
| `python3 scripts/ledgercheck.py examples/component-list.md` | 台帳と図の整合性をチェック (生成物の鮮度・直書き・未 import) |
| `make watch FILE=works/foo.d2` | ライブプレビュー (ポート 39981 固定) |
| `make clean` | `out/` と `tmp/` の作業ファイルを削除 |

## 運用フロー (要素 ID 管理)

要素 ID と名前は台帳 `examples/component-list.md` (正本) で一元管理し、図は ID で要素を import する。
台帳を変更した後に図を手で直す必要がない (PoC として導入中の運用。実例: `examples/UC-01003.d2`)。

1. 台帳に要素を登録する (フラットな 1 表。列は 種別 / ID / 名前 / 親)

   ```markdown
   | 種別 | ID | 名前 | 親 |
   |---|---|---|---|
   | Task | TSK-001017 | 更新対象の記憶原本を選択する | ACT-001 |
   ```

2. `make ledger` で `component-list.d2` (要素定義) と `.vscode/examples.component-list.code-snippets`
   (VS Code の補完候補。台帳のディレクトリごとに `.vscode/<dir>.component-list.code-snippets` になる) を生成する
   (build 時には自動生成しない。生成物はコミットする)
3. 図では ID で import する。ラベル・説明文は書かず、title も台帳から取る。
   座標などとまとめて書く要素はブロック形式にする (spread `...@` はブロックの先頭、`top` / `left` はその後ろ)。
   座標を指定しない要素と title は 1 行の import のまま

   ```d2
   ACT-001: {
     ...@../examples/component-list.ACT-001
     top: 0
     left: 0
     direction: right

     TSK-001017: {
       ...@../examples/component-list.TSK-001017
       top: 0
       left: 300
     }
   }
   TRANSFER-00: @../examples/component-list.DAO-001
   title: @../examples/component-list.titles.UC-01003
   ```

4. `python3 scripts/ledgercheck.py examples/component-list.md` で整合性を確認する
   (生成物の鮮度、台帳由来の文面の直書き、import していない要素)

台帳を使わない図 (チュートリアル図など) は従来どおりラベルを直書きできる。
台帳と図の置き場所、更新日時の扱い、データ要素などの規約は `bpmn-diagram` スキルを参照。

## AI 支援での作図 (opencode)

本リポジトリを opencode で開くと、以下のスキルが参照されます。

| スキル | 内容 |
|---|---|
| `bpmn-diagram` | 要素カタログ、作図ワークフロー、接続・記述規約 |
| `bpmn-layout` | レイアウト調整手順、tala の経路挙動の知見、座標編集スクリプト |

## ライセンス

- 本リポジトリのソース (D2 定義・スクリプト・スキル・ドキュメント): [MIT License](LICENSE)
- `fonts/` 配下の IPA フォント: [IPA Font License v1.0](LICENSE.ipafont) (無改変の再配布を許可)
