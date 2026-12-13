# Changelog

## v0.3.0 (2026-12-13)

### 追加

- 並列イベント駆動ゲートウェイ `parallel-event-based-gateway` を追加 (ゲートウェイは全 6 種に)
- 補助クラス `empty` / `description` を `...@../lib/bpmn` 経由で使えるようにし、動作確認図に使用例を追加
  - BPMN の要素ではないレイアウト補助のクラス (間隔調整・注記)。実例: `examples/component-check.d2`
- レイアウト検査スクリプト `scripts/svgcheck.py` を追加
  - d2 出力 SVG の重なり・交差を検査する (ノード同士 / フロー×ノード / フロー×ラベル / ラベル同士 /
    フロー同士の交差・重複)。`--boxes` で座標一覧、`--edges` でフローの一覧、`--align` で縦横の整列を確認できる

### 変更

- BPMN 記号アイコン (`lib/icons/`) のデザインずれを修正
  - 複合イベント 4種: `start-multiple-event` /
    `intermediate-multiple-catch-event` /
    `intermediate-multiple-throw-event` / `end-multiple-event` を星形から
    BPMN 標準の五角形に変更
  - `event-based-gateway` の崩れた星形を、二重円内の中央揃えの五角形に変更
  - `start-error-event` / `intermediate-error-catch-event` の稲妻を
    白抜きに変更 (他の catch 系イベントと同一。塗りつぶしは end のみ)
  - `intermediate-link-catch-event` の矢印の軸が矢頭に食い込むのを修正
  - マーカー `marker-ad-hoc` / `marker-loop` / `marker-compensation` を
    中央揃えに変更 (loop は矢頭を円弧の端に接合)
  - タスクアイコン `task-manual` の手のひらを横切る斜線を修正
- `examples/preview.png` をアイコン修正後の図で再生成
- `lib/bpmn.d2` の `layout-engine` を `elk` から `tala` に変更 (`--layout=tala` 未指定でも座標指定 `top` / `left` を持つ図がコンパイル可能に)
- `examples/project/` 配下の利用例 9 本と台帳 `component-list.md` を `examples/` 直下へ移動し、`examples/project/` を廃止 (`lib/` と同階層に置くことで、そのままの位置でのコンパイルと VS Code 拡張のプレビューが可能に)
- `make check` がコンパイル検証を含むように変更 (`d2 validate` に加え、`tmp/` 経由での図のコンパイル検証を実施)
- `make watch` 実行中に `make build` / `make clean` を実行しても watch が停止しないように修正。watch の一時リンクを終了時に削除 (`tmp/` の一時ファイルを用途・PID 付きで分離し、`make clean` では `tmp/watch-*` シンボリックリンクを残す)
- `make build` でソースが削除済みの古い成果物 (`*.svg` / `*.png`) と空ディレクトリを掃除するように変更
- 外部 URL アイコンを参照していた実験用の `examples/example-task.d2` を削除
- タスクの説明文 (`desc.label`) 未設定時に `*` が表示される不具合を修正
  - テンプレート 6 種の `desc` の既定ラベルをゼロ幅スペース (U+200B) に変更
    (D2 は text 図形に空ラベルを許さないため)
- `task-icon-size` 色トークンをアイコン付きタスク 5 種の marker サイズに実際に使うように修正
  (未使用だったため。見た目が変わらないよう値は 24 に設定)
- 未使用のイベント系色トークン 6 件を削除
  - イベント・ゲートウェイは SVG アイコンの埋め込みのため色トークンの対象外 (描画は黒)
- 未使用のタスクアイコン 7 個を削除し、アイコンと定義を 1:1 に (`lib/icons/` は 58 → 51 個)
- bold / semibold / italic にも regular と同じ IPA ゴシックを指定し、図内の書体を統一
  (`Makefile` の `D2` 変数と `scripts/render.sh`)
  - 太字・斜体の文字幅が変わるため、座標未指定の要素は自動配置が変わる場合がある
- 未使用のフォントファイルを削除 (`fonts/` は `opentype/ipafont-gothic/ipag.ttf` だけに)
- `examples/pizza-delivery.d2` のレイアウトを調整
  - 全要素に座標を指定して自動配置に依存しないようにし、行・列を揃えてフローの交差を解消
    (書体統一により自動配置が組み替わったため)
- `bpmn-layout` スキルに `svgcheck.py` を使った調整手順と tala の経路に関する知見を追記
  (イベント・ゲートウェイの上ラベルにかぶる矢印、同じ側から出るフローの重複、調整後の全ノード座標の固定)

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
