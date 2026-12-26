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
- **要素 ID 台帳との連携 (PoC)**: 台帳 (`component-list.json`) から要素定義の d2 を生成し、図は ID で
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

# 3. 整形 → 検証 → ビルド (いずれも既定の対象は works/ のみ)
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
examples/component-list.json  要素 ID 台帳 (正本。JSON。1 要素 1 行)
examples/component-list.d2   台帳から生成した要素定義 (図はこれを import する。make ledger DIRS=all)
works/                       作業者が作成する図の作業フォルダ
.vscode/                     台帳から生成した VS Code 用スニペット <dir>.component-list.code-snippets (補完候補に名前を表示)
scripts/                     補助スクリプト (座標一括設定・単一ファイルレンダリング・重なり/交差の検査・台帳からの生成と整合チェック)
fonts/                       IPA フォント (レンダリングに使用)
.opencode/skills/            opencode 用スキル (bpmn-diagram / bpmn-layout)
.opencode/agents/diagram.md  作図用エージェント diagram (works/ のみ編集可。kit 側は読み取り専用)
.opencode/opencode.jsonc     プロジェクト設定 (既定エージェントを diagram にする)
CHANGELOG.md                 変更履歴
out/                         ビルド成果物の出力先 (管理対象外)
```

## コマンド

各ターゲットの対象ディレクトリは `DIRS=` で指定します。**既定は `works/` のみ** (作業者向け) です。
kit の開発・CI は `DIRS=all` (lib templates examples works) を付けてください。`DIRS="examples works"` のように
個別指定もできます。

| コマンド | 内容 |
|---|---|
| `make fmt` | 対象ディレクトリの `.d2` を整形 |
| `make check` | 対象ディレクトリの `.d2` の検証 (構文検証 + コンパイル) |
| `make build` | 対象ディレクトリの図を `out/` に SVG 出力 |
| `make buildpng` | 同上を PNG 出力 |
| `make ledger` | 対象ディレクトリの台帳 (`component-list.json`) から `component-list.d2` と VS Code 用スニペットを生成 (build 時には自動生成しない)。台帳はディレクトリごとに複数置ける (`examples/` と `works/` など) |
| `python3 scripts/ledgercheck.py examples/component-list.json` | 台帳と図の整合性をチェック (生成物の鮮度・直書き・未 import) |
| `make watch FILE=works/foo.d2` | ライブプレビュー (`FILE=` 必須、ポート 39981 固定) |
| `make clean` | `out/` の対象ディレクトリ配下と `tmp/` の作業ファイルを削除 |

## 運用フロー (要素 ID 管理)

要素 ID と名前は台帳 `examples/component-list.json` (正本) で一元管理し、図は ID で要素を import する。
台帳を変更した後に図を手で直す必要がない (PoC として導入中の運用。実例: `examples/UC-01003.d2`)。

1. 台帳に要素を登録する (JSON。1 要素 1 行。キーは `kind` / `id` / `name` / `parent` で、`kind` と `id` は必須)

   ```json
   {
     "components": [
       { "kind": "Lane", "id": "ACT-001", "name": "知識管理者", "parent": "POL-001" },
       { "kind": "Task", "id": "TSK-001017", "name": "更新対象の記憶原本を選択する", "parent": "ACT-001" }
     ]
   }
   ```

2. `make ledger DIRS=all` で `component-list.d2` (要素定義) と `.vscode/examples.component-list.code-snippets`
   (VS Code の補完候補。台帳のディレクトリごとに `.vscode/<dir>.component-list.code-snippets` になる) を生成する
   (build 時には自動生成しない。生成物はコミットする。`examples/` の台帳は既定の対象 `works/` に含まれないため
   `DIRS=all` が必要)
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

4. `python3 scripts/ledgercheck.py examples/component-list.json` で整合性を確認する
   (生成物の鮮度、台帳由来の文面の直書き、import していない要素)

台帳を使わない図 (チュートリアル図など) は従来どおりラベルを直書きできる。
台帳と図の置き場所、更新日時の扱い、データ要素などの規約は `bpmn-diagram` スキルを参照。

## AI 支援での作図 (opencode)

本リポジトリを opencode で開くと、以下のスキルが参照されます。

| スキル | 内容 |
|---|---|
| `bpmn-diagram` | 要素カタログ、作図ワークフロー、接続・記述規約 |
| `bpmn-layout` | レイアウト調整手順、tala の経路挙動の知見、座標編集スクリプト |

エージェントは 2 つで、編集できる範囲が異なります (`Tab` で切り替え)。

| エージェント | 用途 | 編集範囲 |
|---|---|---|
| `diagram` (既定) | 図の作成・修正 | `works/` のみ |
| `build` | kit の開発 | 全ファイル |

`diagram` では kit 側 (`lib/` `examples/` `templates/` `scripts/` スキル・ドキュメント類) の編集と、`works/` の外に
書き込むコマンド (`DIRS=` 付きの `make` など) が権限で拒否されます。`make` の既定の対象が `works/` のみなので、
作図者は `make fmt` / `make check` / `make build` / `make ledger` をそのまま使えます。図を作るうえで kit 側の
変更が必要になった場合は、AI は編集せずに変更内容を報告しますので、kit 開発者に依頼してください。

## ライセンス

- 本リポジトリのソース (D2 定義・スクリプト・スキル・ドキュメント): [MIT License](LICENSE)
- `fonts/` 配下の IPA フォント: [IPA Font License v1.0](LICENSE.ipafont) (無改変の再配布を許可)
