# process-diagram-kit

[D2](https://d2lang.com/) で BPMN 風の業務プロセス図を描くためのテンプレート・クラス定義集と、
AI エージェント用スキル (opencode) のセットです。

<img src="examples/preview.png" width="720">

## 特徴

- **BPMN 要素を D2 クラスで定義**: イベント / ゲートウェイ / タスク / データ要素 / フローを
  `class:` 指定だけで使える (アイコン SVG 付き 60 種以上)
- **プール / レーン / タスクは D2 テンプレート** (部分 import) で提供
- **色トークンの集約**: 配色は `lib/bpmn.d2` の `vars.bpmn` を変更するだけで全体に反映
- **テキスト注釈**: `[` 形の括弧と、点線の `association` (`examples/text-annotation.d2`)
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

## テキスト注釈

テキスト注釈はテンプレート `annotation.text-annotation` です。左側が `[` 形の括弧
(上・左・下の線。右は開いている) で、本文は左寄せです。要素との関連は既存の
`association` (点線・矢印なし) を `--` とセットで使います。

d2 v0.9.0 ではフローの線そのものを接続先にできません。
`(判定 -> 上長承認)[0] -- 注記` は構文エラーになります。
インデックスなしの `(判定 -> 上長承認) -- 注記` はエラーにならず、
「上長承認)」という名前のノードが余分にできて図が壊れます。
分岐への注釈は、分岐元のゲートウェイ (またはフローの端の要素) に付けます。

```d2
金額注記: @../lib/components/annotation.text-annotation
金額注記.body: |md
  10 万円超は部長承認。\
  それ以外は上長承認。
|
申請 -- 金額注記: { class: association }
```

実例: [`examples/text-annotation.d2`](examples/text-annotation.d2)
(タスクへの注釈と、金額分岐への注釈。本文は 1 行 / 2 行 / 4 行)

イベント・ゲートウェイ・データ・フローを含む一覧は
[`.opencode/skills/bpmn-diagram/SKILL.md`](.opencode/skills/bpmn-diagram/SKILL.md) の「要素カタログ」です。

## ディレクトリ構成

```
lib/bpmn.d2                  共通ライブラリエントリポイント (色トークン + クラス再公開)
lib/components/              要素別定義 (task / container / event / gateway / data / stroke / annotation)
lib/icons/                   BPMN マーカー SVG アイコン
templates/process.d2         新規図作成用テンプレート
examples/                    利用例・動作確認用の図
works/                       作業者が作成する図の作業フォルダ
scripts/                     補助スクリプト (座標一括設定・単一ファイルレンダリング)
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
