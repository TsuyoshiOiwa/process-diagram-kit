# AGENTS.md

## プロジェクト概要

D2 (D2 Language) で BPMN 風の業務プロセス図を作成するためのテンプレート・クラス定義集。

- 管理対象は `.d2` ソースのみ。最終成果物 (SVG 等) はリポジトリで管理しない
- 要素定義の詳細 (テンプレート・クラスの一覧、BPMN との対応規約) は `README.md` を参照すること

## 前提ツール

| ツール | 用途 |
|---|---|
| d2 CLI (v0.9.0 動作確認済み) | コンパイル・整形・検証 (`--layout=tala` を使用) |
| VS Code 拡張 `terrastruct.d2` | エディタ内プレビュー・補完 |

動作確認済みの d2 は v0.9.0 のみ。v0.10.x では図のコンパイルに失敗する。導入手順は README の「d2 の導入 (v0.9.0 を指定)」。`make fmt` / `make check` / `make build` / `make buildpng` / `make watch` と `scripts/d2-compile.sh` は、`D2_BIN`（`make D2=` のときはその先頭の語）が v0.9.0 以外だと、対応バージョンと導入方法を表示して失敗する。`PDK_SKIP_D2_VERSION_CHECK=1` を付けると、d2 があるときだけ警告を出してバージョン確認をスキップする。1 以外 (true や yes) ではスキップしない。d2 が無いときはこの変数を付けても導入案内を出して失敗する。

## ディレクトリ構成

```
lib/bpmn.d2                  共通ライブラリのエントリポイント (色トークン vars + クラス定義 + 各コンポーネントの再公開)
lib/bpmn-project.d2          二段深い図の入口 (icon-dir の上書き)
lib/components/              要素別の定義ファイル (task / container / event / gateway / data / stroke)
lib/icons/                   BPMN マーカー SVG アイコン
templates/process.d2         新規図作成用テンプレート
examples/                    利用例・動作確認用の図
works/                       作業者が作成する図の作業フォルダ
scripts/                     補助スクリプト (d2-compile.sh / render.sh / 座標設定)
out/                         ビルド成果物の出力先 (make clean で tmp/ とともに削除、管理対象外)
```

## コマンド

| コマンド | 内容 |
|---|---|
| `make fmt` | 全 `.d2` を整形 |
| `make check` | 全 `.d2` の構文検証 (`d2 validate`) |
| `make build` | templates / examples / works を `out/` に SVG 出力 |
| `make watch` | ライブプレビュー (`FILE=` で対象指定、ポート 39981 固定) |
| `make clean` | `out/` と `tmp/` を削除 |

## 作業時のルール

- BPMN 図 (`.d2`) を作成・編集するときは `bpmn-diagram` スキルを読み込む (新規図の作成手順・要素カタログ・接続・レイアウトの規約・D2 の制約はスキル側に集約している)
- レイアウト調整 (direction・top/left 等の座標調整・交差の解消・整列) をするときは `bpmn-layout` スキルを読み込む (調整手順・tala の経路挙動の知見・座標編集スクリプトはスキル側に集約している)
- 色やアイコンの指定は `lib/bpmn.d2` の `vars.bpmn` 配下のトークンに集約されている。コンポーネント定義に直接色を書かない
- イベント・ゲートウェイ・データ要素・接続 (フロー) のクラスは `lib/components/` 配下で定義し、`lib/bpmn.d2` 経由で利用できるようにする
