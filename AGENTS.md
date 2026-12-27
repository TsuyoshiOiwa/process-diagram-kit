# AGENTS.md

## プロジェクト概要

D2 (D2 Language) で BPMN 風の業務プロセス図を作成するためのテンプレート・クラス定義集。

- 管理対象は `.d2` ソースのみ。最終成果物 (SVG 等) はリポジトリで管理しない
- 要素定義の詳細 (テンプレート・クラスの一覧、BPMN との対応規約) は `README.md` を参照すること

## 前提ツール

| ツール | 用途 |
|---|---|
| d2 CLI (v0.9.0 固定) | コンパイル・整形・検証 (`--layout=tala` を使用) |
| VS Code 拡張 `terrastruct.d2` | エディタ内プレビュー・補完 |

## ディレクトリ構成

```
lib/bpmn.d2                  共通ライブラリのエントリポイント (色トークン vars + クラス定義 + 各コンポーネントの再公開)
lib/components/              要素別の定義ファイル (task / container / event / gateway / data / stroke)
lib/icons/                   BPMN マーカー SVG アイコン
templates/process.d2         新規図作成用テンプレート
examples/                    利用例・動作確認用の図
works/                       作業者が作成する図の作業フォルダ
scripts/                     補助スクリプト (座標一括設定・単一ファイルレンダリング・重なり/交差の検査)
fonts/                       IPA フォント (レンダリングに使用)
out/                         ビルド成果物の出力先 (make clean で削除、管理対象外)
docs/adr/                    アーキテクチャ決定記録 (ADR)。新規作成・更新は developer agent のみ (「ADRの運用」参照)
```

## コマンド

| コマンド | 内容 |
|---|---|
| `make fmt` | 全 `.d2` を整形 |
| `make check` | 全 `.d2` の検証 (構文検証 + コンパイル) |
| `make build` | テンプレート・サンプル・works を `out/` に SVG 出力 |
| `make buildpng` | 同上を PNG 出力 |
| `make watch` | ライブプレビュー (`FILE=` で対象指定、ポート 39981 固定) |
| `make clean` | `out/` と `tmp/` の作業ファイルを削除 |

## 作業時のルール

- BPMN 図 (`.d2`) を作成・編集するときは `bpmn-diagram` スキルを読み込む (新規図の作成手順・要素カタログ・接続・レイアウトの規約・D2 の制約はスキル側に集約している)
- レイアウト調整 (direction・top/left 等の座標調整・交差の解消・整列) をするときは `bpmn-layout` スキルを読み込む (調整手順・tala の経路挙動の知見・座標編集スクリプトはスキル側に集約している)
- 色やアイコンの指定は `lib/bpmn.d2` の `vars.bpmn` 配下のトークンに集約されている。コンポーネント定義に直接色を書かない
- イベント・ゲートウェイ・データ要素・接続 (フロー) のクラスは `lib/components/` 配下で定義し、`lib/bpmn.d2` 経由で利用できるようにする

## ADRの運用

`docs/adr/` は設計判断 (ADR) の記録置き場。以下の規則はすべての agent に適用する。

- `docs/adr/` への追記 (新規作成・更新ファイルの追加) は `developer` agent (`.opencode/agents/developer.md`) のみが行う。他の agent は参照のみとし、ADR が必要な判断に出会ったら判断内容・根拠・影響をまとめて開発担当に引き継ぐ
