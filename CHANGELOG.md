# Changelog

## UNRELEASED

### 追加

- 要素 ID 台帳の単一ソース化 (PoC。採用判定前の実験的機能。企画書は `.opencode/plans/0001-ledger-single-source-poc.md`)
  - 台帳を md (ネストリスト) から JSON の `examples/component-list.json` に変更
    (1 要素 1 行。キーは kind / id / name / parent。kind と id は必須。未定義のキーはエラー。
    `scripts/ledgergen.py` は台帳を `json` モジュールで読み込む)
  - 台帳から要素定義 `component-list.d2` と VS Code 用スニペット `.vscode/<dir>.component-list.code-snippets` を
    生成する `scripts/ledgergen.py` と `make ledger` を追加 (build 時には自動生成しない。`--check` で鮮度を確認)
  - 台帳はディレクトリごとに複数置ける (`examples/` と `works/` など)。`make ledger` はすべての台帳を生成し、
    生成物は台帳ごとに別のファイルになる (スニペットは台帳のディレクトリ名を付けて区別する)
  - 台帳と図の整合性 (生成物の鮮度・台帳由来の文面の直書き・未 import の要素) をチェックする `scripts/ledgercheck.py` を追加
  - `examples/` の UC / BUC 図 9 本を、タスク・プール・レーン・データ要素・title を台帳から import する方式へ移行
    (title は台帳から、更新日時は別の text 要素に分離。ヘッダーコメントは ID と備考のみに)
  - 上記の移行に伴い既存のズレを台帳を正として解消 (UC-01005 の名前、TSK-003002 の文面、
    記憶原本基本情報の ID を DAO-007 に)。1 ノードに 2 要素をまとめていたデータオブジェクトを分離
  - `README.md` の運用フロー (要素 ID 管理) と `bpmn-diagram` スキル (台帳から import する図の書き方) を更新
- `d2-compat-check.yml` の手動実行 (`workflow_dispatch`) に入力項目 `kit_commit` を追加
  - 任意のコミットハッシュ (短縮・フル)・ブランチ・タグを指定して検証可能 (空欄時は実行ブランチの最新 HEAD を対象)
- 作図用エージェント `diagram` を追加し、既定エージェントに設定 (`.opencode/agents/diagram.md`、`.opencode/opencode.jsonc`)
  - `diagram` は `works/` 配下のみ編集可。kit 側 (`lib/` `examples/` `templates/` `scripts/` スキル・ドキュメント類) の編集と
    サブエージェントの起動を権限で拒否する
  - シェルは許可リスト方式。`make` は引数なしのみ許可し (既定の対象は `works/` のみ)、`DIRS=` で対象を `works/` の外に
    広げる指定や、`works/` の外に書き込むコマンド (`d2setpos.py` の `works/` 外への適用など) は拒否する
  - kit の開発は `build` エージェント (全ファイル編集可) で行う。`build` の説明を「kit 開発用」に変更
  - README・AGENTS.md にエージェントと編集範囲を記載

### 変更

- `make` の各ターゲット (fmt / check / build / buildpng / ledger / clean) の既定の対象を `works/` のみに変更
  - 対象ディレクトリを `DIRS=` で指定できるようにした。`DIRS=all` で旧既定と同じ lib templates examples works、
    `DIRS="examples works"` のように個別指定も可。`lib` は fmt / check (validate) のみ対象 (build / ledger / clean の対象外)
  - kit の開発・CI は `DIRS=all` を付ける。`.github/scripts/run_d2_suite.py` の make clean / check / build / buildpng に
    `DIRS=all` を追加 (DIRS 未対応の旧バージョンの Makefile では無視されて従来どおり全体を検証)
  - `make watch` は `FILE=` が必須になり、既定値 (`examples/pizza-delivery.d2`) を廃止。`FILE=` なしではメッセージを出して終了
  - 対象ディレクトリに `.d2` がないときは `fmt` / `build` は「対象なし」を出力、`check` は `OK (0 files)` に対象ディレクトリを
    併記、`ledger` はエラーメッセージに対象ディレクトリを併記。`DIRS` が空のときはエラー
  - 台帳まわりの説明で、`examples/` の台帳の再生成は `make ledger DIRS=all` と明記
    (`examples/component-list.json`、`scripts/ledgergen.py` の usage と生成物のヘッダー、`scripts/ledgercheck.py` の指摘文)。
    ヘッダー変更に伴い生成物 `examples/component-list.d2` を再生成
- 台帳から import する要素をブロック形式 (`ID: {` + `...@../<dir>/component-list.ID` + `top` / `left`) で書くように変更
  - import 行・`ID.top`・`ID.left` と ID を 3 回書いていたものを 1 つのブロックにまとめる。`examples/` の UC / BUC 図 9 本を移行
    (描画は移行前と一致。title と座標を指定しない要素は 1 行の import のまま)
  - `scripts/ledgercheck.py` は現行形式とブロック形式の両方を検査する (ブロック内の spread を import とみなす。
    ブロック内の `label` / `desc.label` の直書き、台帳以外の spread も指摘)
  - `scripts/d2setpos.py` はブロックの先頭に spread があるとき、座標を spread の後ろにブロック内のプロパティとして挿入する
  - 生成する VS Code スニペットのうち Task / Usecase を `top` / `left` 付きのブロックに変更 (`make ledger` で再生成)
  - README の運用フローと `bpmn-diagram` / `bpmn-layout` スキル、ADR-0002 (D9) を更新

## v0.5.0 (2026-12-14)

### 追加

- GitHub Actions による d2 バージョン追随検証・差分チェック基盤を追加 (`.github/workflows/d2-compat-check.yml`)
  - 検証済み基準版 (`v0.9.0`) と `d2lang/d2` 最新正式 Release (`latest`) を並列検証し、コンパイル (`make check` / `make build` / `make buildpng`)・レイアウト構造差分 (`scripts/svgcheck.py`)・PNG ピクセル差分 (Before / After / Diff 比較画像と HTML レポート) を比較
  - 日次 cron (`schedule`) とリリースタグ (`v*.*.*`) では本リポジトリのリリース版を対象とし、未実施の組み合わせのみ実行して d2 バージョンごとに 1 Issue を作成・更新 (OK / WARN / NG 問わず発行、NG 時はワークフローを failure 終了)
  - 手動実行 (`workflow_dispatch`) は実行ブランチの最新 HEAD を対象とし、Issue を操作せず Job Summary と Artifact で検証結果を確認可能
- 基準版・各種差分しきい値の一元設定ファイル (`.github/d2-compat.json`) と CI 検証スクリプト群 (`.github/scripts/run_d2_suite.py`、`test_repo_scripts.py`、`compare_d2_results.py`) を追加
  - `scripts/` 配下の全スクリプト (`render.sh` / `svgcheck.py` / `d2setpos.py`) の動作・d2 結合検証および新規スクリプトの検証漏れ検知を実施
- 上記 CI 設計の判断と仕様を記録した ADR を追加 (`.opencode/adr/0001-v0.5.0-d2-version-compat-ci.md`)

## v0.4.0 (2026-12-14)

### 追加

- `scripts/d2setpos.py` に座標指定の検証機能・ブロック内プロパティ対応を追加
  - `top` / `left` の片方のみ指定され他方がファイル上にも無い場合は書き込まず exit 1 とする検証を追加
  - `--unset` で片方だけ残る場合に標準エラーへ警告を出力するよう追加
  - ブロック形式 (`X: { ... }`) 内の直接の子プロパティ (`top: N` / `left: M`) の置換・削除に対応

### 変更

- `scripts/d2setpos.py` の挿入位置判定を修正し、`bpmn-layout` スキルの説明を更新
  - ブレース深さと複数行文字列ブロック (`|md ... |` 等) を追跡し、ブロック形式 (`X: {`) は閉じ `}` の後ろ、
    複数行文字列ブロックは閉じ `|` の後ろに宣言行と同じインデントで挿入するよう修正 (エッジ行は挿入基準から除外)

## v0.3.1 (2026-12-14)

コメント・ドキュメントを実装・実態に合わせて修正 (描画が変わるのは
`BUC-01001.d2` のレーンラベル 1 箇所と、動作確認図への要素追加のみ)。

### 追加

- 動作確認図 `examples/component-check.d2` に通知イベント (独自拡張 4 種) と
  `notification-flow` の接続例を追加
  - 開始 catch / 中間 catch / 中間 throw / 終了 throw を 1 行に並べ、
    中間スロー `<->` 開始キャッチを `notification-flow` で接続

### 変更

- プール / レーンのラベル位置の説明を実装に合わせて修正
  (ラベルは `label.near: outside-top-left` でコンテナ外の左上に表示。「左中央」の記述を修正)
  - `lib/bpmn.d2`、`lib/components/container.d2`、`bpmn-diagram` スキル、`examples/component-check.d2`
- 利用例 9 本 (`examples/BUC-*.d2`、`examples/UC-*.d2`) のヘッダーコメントを現状の配置に修正
  - v0.2.0 の再編成前の `works/` 配下を参照していた元定義・流用元の記述を修正
  - `BUC-01001.d2` の ACT-003 レーンのラベル「システム (ACT-001)」を「システム (ACT-003)」に修正
  - レーンコメントのタイポ (A6T-003 → ACT-003) と、通知イベントを「メッセージ」としていたコメントを修正
  - 構成 (レーン構成) の説明を BUC-01001 / BUC-01002 / UC-03001 で実態に合わせて修正
- `.d2` のコメントから要素数 (「全 36種」など) の記述を削除
  (実体との整合を保守する必要があるため。`examples/component-check.d2`、`lib/components/*.d2` のヘッダー)
- ドキュメント例のタスク ID を台帳 `examples/component-list.md` に合わせて修正
  (TSK-001001「知識原本」→ TSK-001003「記憶原本」: `lib/bpmn.d2`、`lib/components/task.d2`、`bpmn-diagram` スキル)
- `README.md` のクイックスタートの出力先を `out/works/my-process.svg` に修正し、
  要素 ID 台帳の実例パスを `examples/UC-01003.d2` に修正。ディレクトリ構成に `fonts/` と `CHANGELOG.md` を追加
- `AGENTS.md` の `make build` の説明を修正し、`make buildpng` の行とディレクトリ構成の
  `scripts/`・`fonts/` を追加
- 必要な d2 の版数を「v0.9.0+」に統一 (`AGENTS.md`、`lib/bpmn.d2` の「v0.8+」を修正)
- `bpmn-layout` スキルの実例パスを `examples/library-usecase01.d2` に修正
  (存在しない `works/library-usecase01.d2` と `history.txt` への言及を削除)
- `examples/library-usecase01.d2` の、削除済みの非圧縮版を参照するコメントを削除
- `.gitignore` から無効な否定パターン (`!lib/icons/*.svg`、`!lib/icons/*.png`) を削除
- `templates/process.d2` を `make fmt` の結果に整形 (空白のみ)
- `bpmn-diagram` スキルの規約を実際の運用 (examples / works の実例) に合わせて修正
  - タスクラベルの重ね書き規約は要素 ID 管理の図向けのものであることを明確化。
    要素 ID 管理しないチュートリアル図ではキーをタスク名・ラベルを説明文として重ね書きできる用法を追記
    (実例: `examples/UC-01004.d2`、`examples/pizza-delivery.d2`、`examples/notification-flow.d2`。
    存在しない `works/UC-01001.d2` への実例参照を解消)
  - プール間メッセージフローの接続先を図の粒度に合わせる規約を追加
    (BUC 図で外部プールをブラックボックスとして描く場合は Actor Lane そのものに、
    UC 図で外部プール内のタスクを描いた場合はそのタスク・イベントに接続)
  - データ要素の定義場所を、使用するレーン内とプール直下のデータ行の両方を認める規約に修正
    (プール直下に置く場合はレーンや終了イベントと重ならないよう `top` を調整)。
    同一図内の同名データの番号区別 (`注文情報1` / `注文情報2`) は別項目に分離
- `icon-dir` と import パスの注意書きを、図を `lib/` と同階層に置いて `make` 等の `tmp/` 経由でビルドする
  現行の運用に合わせて修正 (`bpmn-diagram` スキル、`lib/bpmn.d2`、`lib/components/` の
  `task.d2` / `event.d2` / `gateway.d2` のコメント)
  - 「別階層の図は図側で `vars.bpmn.icon-dir` を上書きする」という記述を削除。
    import は `...@../lib/bpmn` のまま `icon-dir` を上書きしない (上書きすると `tmp/` 経由の
    ビルドでアイコンが解決できなくなるため)
  - イベント・ゲートウェイ (spread import のクラス) のアイコンは lib 自身の位置基準で解決され、
    図側の `icon-dir` の上書きは効かない旨を記載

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
