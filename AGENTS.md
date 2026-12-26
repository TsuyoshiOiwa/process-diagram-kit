# AGENTS.md

## プロジェクト概要

D2 (D2 Language) で BPMN 風の業務プロセス図を作成するためのテンプレート・クラス定義集。

- 管理対象は `.d2` ソースのみ。最終成果物 (SVG 等) はリポジトリで管理しない
- 要素定義の詳細 (テンプレート・クラスの一覧、BPMN との対応規約) は `README.md` を参照すること

## 前提ツール

| ツール | 用途 |
|---|---|
| d2 CLI (v0.9.0+) | コンパイル・整形・検証 (`--layout=tala` を使用) |
| VS Code 拡張 `terrastruct.d2` | エディタ内プレビュー・補完 |

## ディレクトリ構成

```
lib/bpmn.d2                  共通ライブラリのエントリポイント (色トークン vars + クラス定義 + 各コンポーネントの再公開)
lib/components/              要素別の定義ファイル (task / container / event / gateway / data / stroke)
lib/icons/                   BPMN マーカー SVG アイコン
templates/process.d2         新規図作成用テンプレート
examples/                    利用例・動作確認用の図
works/                       作業者が作成する図の作業フォルダ
scripts/                     補助スクリプト (座標一括設定・単一ファイルレンダリング・重なり/交差の検査・台帳からの生成と整合チェック)
fonts/                       IPA フォント (レンダリングに使用)
out/                         ビルド成果物の出力先 (make clean で削除、管理対象外)
.opencode/                   エージェント定義 (agents/diagram.md、opencode.jsonc) とスキル (skills/)
```

## コマンド

各ターゲットの対象ディレクトリは `DIRS=` で指定する。既定は `works/` のみ (作業者向け)。
kit の開発・CI は `DIRS=all` (lib templates examples works) を付ける。`DIRS="examples works"` のように個別指定もできる。

| コマンド | 内容 |
|---|---|
| `make fmt` | 対象ディレクトリの `.d2` を整形 |
| `make check` | 対象ディレクトリの `.d2` の検証 (構文検証 + コンパイル) |
| `make build` | 対象ディレクトリの図を `out/` に SVG 出力 |
| `make buildpng` | 同上を PNG 出力 |
| `make watch FILE=works/foo.d2` | ライブプレビュー (`FILE=` 必須、ポート 39981 固定) |
| `make ledger` | 対象ディレクトリの台帳 (`component-list.json`) から `component-list.d2` と VS Code 用スニペットを生成 (PoC) |
| `make clean` | `out/` の対象ディレクトリ配下と `tmp/` の作業ファイルを削除 |

## エージェントと編集範囲

エージェントは 2 つで、編集できる範囲が異なる (定義: `.opencode/opencode.jsonc`、`.opencode/agents/diagram.md`)。

| エージェント | 用途 | 編集範囲 |
|---|---|---|
| `diagram` (既定) | 図の作成・修正 (作業者向け) | `works/` のみ。kit 側 (`lib/` `examples/` `templates/` `scripts/` `.opencode/` `Makefile` ドキュメント類) は読み取り専用 |
| `build` | kit の開発 (lib・スキル・スクリプト・Makefile・ドキュメントの変更) | 全ファイル |

- `diagram` では kit 側の編集と、`works/` の外に書き込むコマンド (`DIRS=` 付きの `make` など) が権限で拒否される。
  `make` は引数なし (`DIRS=` なし) だけが許可されており、既定の対象は `works/` のみ
- `diagram` で作業中に kit 側の変更が必要になった場合は編集せず、変更内容 (ファイル・内容・理由) を報告して kit 開発者に依頼する
- kit を開発するときは `Tab` で `build` に切り替える (切り替えはセッションごと)
- `diagram` はコミットしない。作業を終えたら `git status` と `git diff` を示し、ユーザーが確認してコミットする

## 作業時のルール

- BPMN 図 (`.d2`) を作成・編集するときは `bpmn-diagram` スキルを読み込む (新規図の作成手順・要素カタログ・接続・レイアウトの規約・D2 の制約はスキル側に集約している)
- 要素 ID を台帳 (`component-list.json`) で管理している図では、要素を台帳から import し、名前を図に書き写さない
  (台帳を編集したら `make ledger` で生成物を更新し (`examples/` の台帳は `make ledger DIRS=all`)、
   `python3 scripts/ledgercheck.py <台帳のパス>` で整合性を確認する。PoC)
- レイアウト調整 (direction・top/left 等の座標調整・交差の解消・整列) をするときは `bpmn-layout` スキルを読み込む (調整手順・tala の経路挙動の知見・座標編集スクリプトはスキル側に集約している)
- 色やアイコンの指定は `lib/bpmn.d2` の `vars.bpmn` 配下のトークンに集約されている。コンポーネント定義に直接色を書かない
- イベント・ゲートウェイ・データ要素・接続 (フロー) のクラスは `lib/components/` 配下で定義し、`lib/bpmn.d2` 経由で利用できるようにする
