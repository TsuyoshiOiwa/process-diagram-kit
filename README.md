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
| [d2](https://d2lang.com/) (**v0.9.0** 動作確認済み) | コンパイル・整形・検証。レイアウトは `--layout=tala` を使用 |
| Git | リポジトリの取得 |
| GNU make | 整形・検証・ビルドの統一コマンド |
| VS Code 拡張 `terrastruct.d2` (任意) | エディタ内プレビュー・補完 |

### d2 の導入 (v0.9.0 を指定)

> **バージョンについて**: 本リポジトリで動作確認済みの d2 は **v0.9.0** です。
> 公式インストーラをバージョン指定なしで実行すると最新版 (v0.10.x) が入りますが、
> v0.10.x では図のコンパイルに失敗します (#1)。導入時は必ず **v0.9.0 を指定**してください。

> **TALA について**: レイアウトエンジン TALA は OSS であり、**d2 v0.9.0 以降に同梱**されています。
> 別途のプラグイン導入やライセンスキーは不要です
> (出典: [d2 v0.9.0 changelog](https://github.com/d2lang/d2/releases/tag/v0.9.0))。
> `Makefile` は `--layout=tala` を付けて d2 を呼び出します。

**macOS / Linux** — 公式インストーラで v0.9.0 を指定してインストールします。

```bash
curl -fsSL https://d2lang.com/install.sh | sh -s -- --version v0.9.0 --method=standalone
```

- `--method=standalone` を付けているのは、macOS で Homebrew が入っているとインストーラが
  既定で Homebrew を使い、バージョン指定が効かないことがあるためです。
- インストール先が `~/.local` になった場合は、表示に従って `PATH` に `~/.local/bin` を追加してください。
- すでに別バージョンの d2（Homebrew 版や v0.10.x など）が PATH にあると、`~/.local` に入れた
  v0.9.0 よりそちらが優先されることがあります。インストーラが `shadowed` と警告した場合や、
  下の導入確認で v0.9.0 にならない場合は、`which d2` で実体を確認し、`~/.local/bin` を PATH の先頭に置いてください。
- 手動で入れる場合は、[d2 v0.9.0 のリリース](https://github.com/d2lang/d2/releases/tag/v0.9.0) から
  OS / アーキテクチャに合った `d2-v0.9.0-<os>-<arch>.tar.gz` を取得して展開します。
  展開した `bin/d2` を PATH の通った場所（例: `~/.local/bin`）へ置くか、展開ディレクトリで同梱の
  `make install`（インストール先を変えるときは `PREFIX=$HOME/.local`）を実行してください。

**Windows** — [d2 v0.9.0 のリリース](https://github.com/d2lang/d2/releases/tag/v0.9.0) から
`d2-v0.9.0-windows-amd64.msi` をダウンロードしてインストールします (PATH への追加はインストーラが行います)。
WSL を使う場合は、WSL 内で上記の macOS / Linux の手順を実行してください。

その他の導入方法は公式の [インストール手順](https://github.com/d2lang/d2/blob/master/docs/INSTALL.md) を参照してください。

**導入確認**

```bash
which d2        # 意図したバイナリか（別バージョンが優先されていないか）
d2 --version    # v0.9.0 と表示されれば OK
d2 layout       # 一覧に tala (bundled) があれば OK
```

**GNU make** — macOS は Xcode Command Line Tools、多くの Linux ディストリビューションは標準または
パッケージ (`make`) で入ります。Windows では WSL の利用を想定しています (Windows ネイティブ環境は未検証)。

## クイックスタート

```bash
# 0. リポジトリを取得
git clone https://github.com/TsuyoshiOiwa/process-diagram-kit.git
cd process-diagram-kit

# 1. 新規図を作業フォルダへコピー
cp templates/process.d2 works/my-process.d2

# 2. 編集 (任意。クラス・テンプレートの詳細は .opencode/skills/bpmn-diagram/SKILL.md)

# 3. 整形 → 検証 → ビルド
make fmt
make check
make build
```

`make build` は、ソースと同じディレクトリ構造で `out/` に出力します。
`works/my-process.d2` の出力先は **`out/works/my-process.svg`** です。

**4. 図を表示する** — 環境に合わせて次のいずれかを使います。

| 環境 | 表示方法 |
|---|---|
| macOS | `open out/works/my-process.svg` |
| Linux (デスクトップ) | `xdg-open out/works/my-process.svg` |
| Windows (WSL) | WSL 内で `explorer.exe out/works/my-process.svg` を実行し、Windows 側のアプリで開く。開けない場合は `explorer.exe .` でエクスプローラーを開き、`out/works/my-process.svg` を開く。または `make watch FILE=works/my-process.d2` を実行し、Windows のブラウザで <http://localhost:39981> を開く (終了は Ctrl+C)。WSL での表示は未検証 |
| Windows (ネイティブ、未検証) | エクスプローラーで `out\works\my-process.svg` をダブルクリックしてブラウザで開く、または PowerShell で `start out\works\my-process.svg` |
| GUI が無い環境・共通 | `make watch FILE=works/my-process.d2` を実行し、ブラウザで <http://localhost:39981> を開く (終了は Ctrl+C) |
| VS Code (共通) | 拡張 `terrastruct.d2` を入れ、`works/my-process.d2` を開いてプレビュー |

成功すると、テンプレート (`templates/process.d2`) 由来の次の図が表示されます。

<img src="docs/quickstart-template.png" width="720" alt="テンプレート templates/process.d2 から d2 v0.9.0 で生成した図">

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
works/                       作業者が作成する図の作業フォルダ
scripts/                     補助スクリプト (座標一括設定・単一ファイルレンダリング)
docs/                        ドキュメント用画像 (クイックスタートの期待結果)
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
| `make clean` | `out/` を削除 |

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

## ライセンス

- 本リポジトリのソース (D2 定義・スクリプト・スキル・ドキュメント): [MIT License](LICENSE)
- `fonts/` 配下の IPA フォント: [IPA Font License v1.0](LICENSE.ipafont) (無改変の再配布を許可)
