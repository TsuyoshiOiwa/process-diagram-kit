# process-diagram-kit

[D2](https://d2lang.com/) で BPMN 風の業務プロセス図を描くためのテンプレート・クラス定義集と、
AI エージェント用スキル (opencode) のセットです。

<img src="examples/preview.png" width="720">

## 特徴

- **BPMN 要素を D2 クラスで定義**: イベント / ゲートウェイ / タスク / データ要素 / フローを
  `class:` 指定だけで使える (アイコン SVG 付き 60 種以上)
- **プール / レーン / タスクは D2 テンプレート** (部分 import) で提供
- **色トークンの集約**: 配色は `lib/bpmn.d2` の `vars.bpmn` を変更するだけで全体に反映
- **独自拡張 (BPMN 非標準) 同梱**: 同一プール内の特定ユーザー宛ての非同期通知を表す
  Notification Flow / Notification Catch Event を提供
- **opencode スキル同梱**: `bpmn-diagram` (作図) / `bpmn-layout` (レイアウト調整) の
  手順・知見がエージェントに継承され、AI 支援下の作図が可能

## 前提ツール

| ツール | 用途 |
|---|---|
| [d2](https://d2lang.com/) (v0.9.0 動作確認済み) | コンパイル・整形・検証。レイアウトは `--layout=tala` を使用 |
| VS Code 拡張 `terrastruct.d2` | エディタ内プレビュー・補完 |
| GNU make | 整形・検証・ビルドの統一コマンド |

動作確認済みの d2 は v0.9.0 のみ。v0.10.x ではコンパイルに失敗する。d2 があるときに `PDK_SKIP_D2_VERSION_CHECK=1` を付けると、警告を出してバージョン確認をスキップする。

## クイックスタート

```bash
# 1. 新規図を作業フォルダへコピー
cp templates/process.d2 works/my-process.d2

# 2. 編集 (クラス・テンプレートの詳細は .opencode/skills/bpmn-diagram/SKILL.md)

# 3. 整形 → 検証 → ビルド
make fmt
make check
make build
open out/my-process.svg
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
lib/bpmn-project.d2          二段深い図の入口 (icon-dir の上書き)
lib/components/              要素別定義 (task / container / event / gateway / data / stroke)
lib/icons/                   BPMN マーカー SVG アイコン
templates/process.d2         新規図作成用テンプレート
examples/                    利用例・動作確認用の図
works/                       作業者が作成する図の作業フォルダ
scripts/                     補助スクリプト (d2-compile.sh / render.sh / 座標設定)
.opencode/skills/            opencode 用スキル (bpmn-diagram / bpmn-layout)
out/                         ビルド成果物の出力先 (管理対象外)
```

## コマンド

| コマンド | 内容 |
|---|---|
| `make fmt` | 全 `.d2` を整形 |
| `make check` | 全 `.d2` の構文検証 (`d2 validate`) |
| `make build` | templates / examples / works を `out/` に SVG 出力 |
| `make buildpng` | 同上を PNG 出力 |
| `make watch FILE=works/foo.d2` | ライブプレビュー (ポート 39981 固定) |
| `make clean` | `out/` と `tmp/` を削除（強制終了で残った作業ファイルも含む） |

## 運用フロー (要素 ID 管理)

`examples/` の実例のように、`component-list.md` で
アクター (POL)・ユースケース (UC)・タスク (TSK) などの要素 ID 台帳を管理し、
図ファイルではキー = 要素 ID (例: `TSK-000001`) として参照する運用を想定しています。
実例: `examples/component-list.md` / `examples/UC-01001.d2`

## AI 支援での作図 (opencode)

本リポジトリを opencode で開くと、以下のスキルが参照されます。

| スキル | 内容 |
|---|---|
| `bpmn-diagram` | 要素カタログ、作図ワークフロー、接続・記述規約 |
| `bpmn-layout` | レイアウト調整手順、tala の経路挙動の知見、座標編集スクリプト |

## 図の階層と import

d2 は import とアイコンパスを、コンパイルするファイルの位置から解決する。検索パスはない。

`lib/` の隣（一段）である `templates/`、`examples/` 直下、`works/` 直下は次で足りる。

```d2
...@../lib/bpmn
```

二段深い図 (`examples/project/` など) は、共通の入口を spread する。

```d2
...@../../lib/bpmn-project
```

`lib/bpmn-project.d2` は `...@bpmn` の後に `icon-dir` を `../../lib/icons` へ上書きする。上書きは import の後に書く。三段以上は `../` を段数だけ増やし、`icon-dir` も図ファイルから `lib/icons` への同じ相対パスにする。`works/a/b/my.d2`（リポジトリ直下から三段）に、そのままコピーして置ける例:

```d2
...@../../../lib/bpmn
vars: {
  bpmn.icon-dir: "../../../lib/icons"
}

direction: right

開始.class: start-none-event
開始: 開始
TSK-000001: @../../../lib/components/task.task
TSK-000001.desc.label: "作業をする"
終了.class: end-none-event
終了: 完了

開始 -> TSK-000001 -> 終了
```

`vars` は `...@../../../lib/bpmn` の後に書く。`icon-dir` を書き忘れると、SVG は `failed to bundle ../lib/icons/marker-loop.svg` で失敗する。図から `lib/icons` への相対パスを、spread の後に上書きする。

`make build`、`make watch`、`scripts/render.sh` は、import 行に書かれた `@../lib` の段数が実際のディレクトリと違うとき、`tmp/` 配下のその実行専用のディレクトリ（`mktemp -d`）にシンボリックリンクを作ってからコンパイルする。段数を見るのは `...@` と `キー: @` の行だけである。ラベルや `#` コメント、`|md` から次の `|` までの Markdown ブロックは数えない。図の中の import 行で段数が混在していると、これらのコマンドはエラーにする。テンプレート (`@../lib`) を `works/sub/` のようなサブフォルダへコピーした図も、これらのコマンドではビルドできる。`d2` をファイルパスに直接かけるとき、およびエディタのプレビューは、この付け替えをしない。そのときはファイル位置に合わせた相対パス (`examples/project/` は `@../../lib/bpmn-project`) が必要。

段数が合わずに付け替える図は、同じ階層の別ファイル（`@./helper` や `icon: ./pic.svg`）を相対パスで参照できない。リンクは図ファイル 1 つと `lib/` だけを置く。`scripts/d2-compile.sh` のプロセスだけに SIGINT を送ると、子プロセスの d2 が残り `tmp/` が残ることがある。端末の Ctrl-C（`make watch` を含む）では片づく。残った `tmp/` は `make clean` で削除する。

d2 本体は `D2_BIN`（既定 `d2`）、レイアウトは `D2_LAYOUT`（既定 `tala`）。`make build D2_LAYOUT=dagre` はレイアウトを差し替える。`make build D2=/path/to/d2` は、そのパスを `D2_BIN` にする。`D2='d2 --layout=elk'` のように引数を付けても、使うのは先頭の語だけなので、レイアウトは `D2_LAYOUT` のままである。パスに空白がある `D2='/Program Files/d2/d2.exe'` は空白で切れるため使えない。空白のないパスにする。定義は `scripts/d2-flags.sh`。

Git Bash (Windows) では、シンボリックリンクを作れないときビルドが自動でファイルのコピーに切り替わる。`ln -s` が失敗した場合も、リンクではなく実体ファイルになった場合も同じである。コピーのあいだ `make watch` は元ファイルの編集を追跡しない。編集を追うには WSL を使うか、`MSYS=winsymlinks:nativestrict` と開発者モードで本物のシンボリックリンクを作る。強制終了 (SIGKILL) で残った `tmp/` は `make clean` で削除する。

## ライセンス

- 本リポジトリのソース (D2 定義・スクリプト・スキル・ドキュメント): [MIT License](LICENSE)
- `fonts/` 配下の IPA フォント: [IPA Font License v1.0](LICENSE.ipafont) (無改変の再配布を許可)
