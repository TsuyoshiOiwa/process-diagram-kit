# Changelog

## Unreleased

### 修正

- `examples/project/*.d2` を、ファイル位置から解決できる `...@../../lib/bpmn-project` に変更
- 二段深い図の `icon-dir` 上書きを `lib/bpmn-project.d2` に集約
  (`...@bpmn` の後に書く)
- `make check` は d2 v0.9.0 の `d2 validate` が import の実在を見ないため、
  `lib/` を `scripts/d2-flags.sh` のフラグで validate したあと、図を
  `make build` と同じ `scripts/d2-compile.sh` でコンパイルする
  （出力は一時ディレクトリに捨てる。`tmp/` は自分の stage だけを消し、
  並行する `make watch` の作業ファイルは消さない）(#6)
- `templates/process.d2` を整形済みにし、`make fmt` を繰り返しても
  追跡対象の `.d2` に差分が出ないようにした (#6)
- `make check` は未定義の `.class` 名を検知しない
  （d2 v0.9.0 は警告を出さない。クラス一覧は `lib/components` の `classes:`）(#6)

### 変更

- `make build` / `make watch` / `scripts/render.sh` は、`@../lib` の段数が
  ディレクトリと一致する図をその場でコンパイルする
- 段数が一致しない図 (例: テンプレートの `@../lib` を `works/sub/` に置いた図) は、
  `tmp/` 配下の実行専用の位置にシンボリックリンクを作ってからコンパイルする
  (リンクを作れない環境ではコピー。段数の判定に python3 は使わない)
- 段数判定は import 行（`...@` と `キー: @`）だけを見る。ラベル、`#` コメント、Markdown ブロックは数えない
- `*.sh` と `Makefile` を `.gitattributes` で LF に固定する
- 図内の import 行で段数が混在しているときはエラーにする
- d2 本体は `D2_BIN`（`make D2=` の先頭の語で上書き）、レイアウトは `D2_LAYOUT`
- 作業ディレクトリは `tmp/` 配下の `mktemp -d`
- `make clean` は `out/` と `tmp/` を削除する
- `d2` をファイルに直接かけるときは付け替えをしない。二段深い図は
  `@../../lib` と `lib/bpmn-project.d2` を使う

## v0.2.0 (2026-10-15)

### 追加

- 独自拡張 (BPMN 非標準): 同一プール内の特定ユーザー宛ての非同期通知を表す要素
  - 通知イベント 4種: `start-notification-catch-event` /
    `intermediate-notification-catch-event` /
    `intermediate-notification-throw-event` / `end-notification-throw-event`
  - `notification-flow`: 同一プール内のレーン間の非同期通知フロー
    (破線・始点塗りつぶし円、`<->` 接続とセットで使用する)
  - 色トークン `vars.bpmn.notification-stroke` (#EA580C)
  - 通知ベル系 SVG アイコン 4種 (`lib/icons/`)
- 利用例 `examples/notification-flow.d2`

### 変更

- `make build` / `make buildpng` の出力先をソースのディレクトリ構造に
  合わせて出力するように変更 (例: `out/examples/notification-flow.svg`)
- `make build` で子フォルダ配下の `.d2` も再帰的にビルド可能に
  (各ファイルを `tmp/` 直下にコピーしてからビルドし `@../lib` の相対 import を解決)
- `make watch` で編集対象の実ファイルへのシンボリックリンクを `tmp/` に張り、
  import 解決と編集追跡を両立 (衝突回避のためランダム名)
- `make clean` で `tmp/` も削除
- 利用例を `examples/project/` 配下に再編成
  - `UC-01001` / `UC-01002` を削除
  - `BUC-01001` / `BUC-01002`、`UC-01004`〜`UC-01008`、`UC-03001` を追加
  - コンポーネントリスト (`component-list.md`) を更新

## v0.1.0 (2026-09-19)

- 初回リリース
  - BPMN 要素クラス (イベント / ゲートウェイ / データ要素 / フロー、アイコン SVG 付き 60 種以上)
  - プール / レーン / タスクの D2 テンプレート
  - 色トークンの集約 (`lib/bpmn.d2` の `vars.bpmn`)
  - opencode スキル `bpmn-diagram` / `bpmn-layout`
