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
| [d2](https://d2lang.com/) (v0.9.0+) | コンパイル・整形・検証。レイアウトは `--layout=tala` を使用 |
| VS Code 拡張 `terrastruct.d2` | エディタ内プレビュー・補完 |
| GNU make | 整形・検証・ビルドの統一コマンド |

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
lib/components/              要素別定義 (task / container / event / gateway / data / stroke)
lib/icons/                   BPMN マーカー SVG アイコン
templates/process.d2         新規図作成用テンプレート
examples/                    利用例・動作確認用の図
works/                       作業者が作成する図の作業フォルダ
scripts/                     補助スクリプト (座標一括設定・単一ファイルレンダリング)
.opencode/skills/            opencode 用スキル (bpmn-diagram / bpmn-layout)
out/                         ビルド成果物の出力先 (管理対象外)
```

`examples/` 配下の各ファイルの用途は、下の「サンプル」にまとめています。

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

`examples/project/` の実例のように、`examples/project/component-list.md` で
プール (POL)・レーン / アクター (ACT)・ユースケース (UC)・タスク (TSK) などの要素 ID 台帳を管理し、
図ファイルではキー = 要素 ID (例: `TSK-000001`) として参照する運用を想定しています。
実例: `examples/project/component-list.md` / `examples/project/UC-01004.d2`

## サンプル

`examples/` 配下のファイルと、それぞれが何を示すサンプルかは次のとおりです。
使える要素の見本は [`examples/component-check.d2`](examples/component-check.d2) (要素カタログ) を開いてください。

| ファイル | 何を示すサンプルか |
|---|---|
| [`examples/pizza-delivery.d2`](examples/pizza-delivery.d2) | ピザ配達プロセス。冒頭のプレビュー画像の元 |
| [`examples/component-check.d2`](examples/component-check.d2) | 全要素の見た目を確認する動作確認用の図 (要素カタログ) |
| [`examples/library-usecase01.d2`](examples/library-usecase01.d2) | 図書館の貸し出しフロー (貸出と予約分岐) |
| [`examples/example-task.d2`](examples/example-task.d2) | タスク単体の見た目 |
| [`examples/notification-flow.d2`](examples/notification-flow.d2) | 独自拡張 (通知フローと通知イベント) |
| [`examples/project/component-list.md`](examples/project/component-list.md) | 要素 ID の台帳 (POL / UC / TSK など) |
| [`examples/project/BUC-01001.d2`](examples/project/BUC-01001.d2) | 業務ユースケース: 知識の新規登録 |
| [`examples/project/BUC-01002.d2`](examples/project/BUC-01002.d2) | 業務ユースケース: 知識の更新 |
| [`examples/project/UC-01003.d2`](examples/project/UC-01003.d2) | ユースケース: 記憶原本基本情報の更新 |
| [`examples/project/UC-01004.d2`](examples/project/UC-01004.d2) | ユースケース: 記憶原本の登録 |
| [`examples/project/UC-01005.d2`](examples/project/UC-01005.d2) | ユースケース: 知識構築タスクの結果確認・レビュー |
| [`examples/project/UC-01006.d2`](examples/project/UC-01006.d2) | ユースケース: 知識の公開 |
| [`examples/project/UC-01007.d2`](examples/project/UC-01007.d2) | ユースケース: 知識の公開中止 |
| [`examples/project/UC-01008.d2`](examples/project/UC-01008.d2) | ユースケース: 記憶原本の再アップロード |
| [`examples/project/UC-03001.d2`](examples/project/UC-03001.d2) | ユースケース: 知識の構築 |

台帳の UC-01001（知識の新規登録）と UC-01002（知識の更新）に対応する図ファイルは v0.2.0 で削除済みです。今の図は `examples/project/BUC-01001.d2` / `examples/project/BUC-01002.d2` と、`examples/project/UC-01003.d2`、分割後の `examples/project/UC-01004.d2`〜`examples/project/UC-01008.d2`、`examples/project/UC-03001.d2` です。

冒頭の `examples/preview.png` は、次のコマンドで `examples/pizza-delivery.d2` から再生成できます (d2 v0.9.0、`--layout=tala`)。これは `make buildpng` と `scripts/render.sh` と同じく、`--font-regular` だけを IPA ゴシック (`fonts/opentype/ipafont-gothic/ipag.ttf`) に指定します。`examples/` 直下の図は、ファイル位置から `../lib` を解決できるため、このコマンドをリポジトリ直下で実行します。

```bash
d2 --layout=tala --font-regular=./fonts/opentype/ipafont-gothic/ipag.ttf \
  examples/pizza-delivery.d2 examples/preview.png
```

`--font-bold`、`--font-semibold`、`--font-italic` は指定していません。これらの字形は環境のフォントで補われるため、再生成すると文字の字形が少し変わることがあります。配置は `--font-regular` だけで決まるので、`make buildpng` の出力と揃います。掲載中の `examples/preview.png` は main にある画像のままです。

要素カタログと通知フローの描画例は、上と同じコマンドで作っています。入力の `.d2` と出力先を入れ替えて再生成できます。

<img src="examples/component-check.png" width="720" alt="examples/component-check.d2 を d2 v0.9.0 で描画した要素カタログ">

<img src="examples/notification-flow.png" width="720" alt="examples/notification-flow.d2 を d2 v0.9.0 で描画した通知フロー">

## AI 支援での作図 (opencode)

本リポジトリを opencode で開くと、以下のスキルが参照されます。

| スキル | 内容 |
|---|---|
| `bpmn-diagram` | 要素カタログ、作図ワークフロー、接続・記述規約 |
| `bpmn-layout` | レイアウト調整手順、tala の経路挙動の知見、座標編集スクリプト |

## ライセンス

- 本リポジトリのソース (D2 定義・スクリプト・スキル・ドキュメント): [MIT License](LICENSE)
- `fonts/` 配下の IPA フォント: [IPA Font License v1.0](LICENSE.ipafont) (無改変の再配布を許可)
