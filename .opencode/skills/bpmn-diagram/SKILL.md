---
name: bpmn-diagram
description: D2 による BPMN 業務プロセス図 (.d2) の作成・編集に使用。works/・examples/・templates/ 配下の .d2 におけるプール・レーン・タスク・イベント・ゲートウェイ・データ要素・フローの追加・修正、新規図の作成時にトリガーする。レイアウト (direction・top/left 等の座標調整) は対象外 (bpmn-layout スキル)。
---

# BPMN 図作成 (d2-bpmn)

- 完成イメージ: `examples/pizza-delivery.d2` (台帳を使わない図) / `examples/UC-01003.d2` (要素 ID 管理の図)
- 要素の実定義: `lib/components/*.d2` (本スキルと矛盾する場合は実定義を優先)
- レイアウト (direction・top/left 等の座標調整) は `bpmn-layout` スキルで扱う (タイトルの `title.near` は固定値のみ使用)

## 作成ワークフロー

1. `templates/process.d2` を `works/` にコピーして編集する (作成する図は `works/` に置く)
2. 編集したら `make fmt` で整形する (既定の対象は `works/` のみ。1 ファイルだけなら `d2 fmt works/xxx.d2`。
   kit 開発で全体を整形するときは `make fmt DIRS=all`)
3. `make check` で構文検証する (既定の対象は `works/` のみ。kit 開発は `make check DIRS=all`)。
   SVG 出力は `make build` (works/ を `out/works/` へ出力) か、
   単一ファイルは `./scripts/render.sh works/xxx.d2 svg` で確認する。
   描画結果の重なり・交差は `python3 scripts/svgcheck.py out/works/xxx.svg` で検査できる
   (見つかった場合の調整は `bpmn-layout` スキル)

編集範囲: 作図エージェント (`diagram`) で編集できるのは `works/` のみ。`examples/`・`templates/` は実例・
テンプレートとして参照するだけである。クラス・色・アイコンの追加など kit 側 (`lib/` 等) の変更が必要な場合は
編集せず、変更内容をユーザーに報告して kit 開発者に依頼する (AGENTS.md「エージェントと編集範囲」参照)。

キーが要素 ID の図 (台帳で要素 ID を管理している図) では、要素を台帳から import する。
書き方は下記「要素 ID 管理の図 (台帳)」を参照すること (ラベルを直書きしない)。

## 基本骨格

図の先頭で共通ライブラリをインポートする (クラス・色トークンが有効化)。

```d2
...@../lib/bpmn
```

タイトルは md ブロック + `title.near: top-center` (固定値) で記述し、更新日時を記載する (台帳を使わない図)。

```d2
title: |md
  # ピザ配達
  更新日時: 2026/09/13
|
title.near: top-center
```

要素 ID 管理の図では title を台帳から import し、更新日時は別の text 要素にする
(下記「要素 ID 管理の図 (台帳)」)。

要素の指定方法は 3 種類ある (使い分けはカタログの「指定」列)。

- **テンプレート (部分import)**: タスク・プール・レーン。
  `要素: @../lib/components/<ファイル>.<名前>` のあとに `要素: ラベル` を重ね書きする
  (台帳を使わない図向け。要素 ID 管理の図では下記「タスク (テンプレート)」と「要素 ID 管理の図 (台帳)」を参照)
- **台帳 (部分import)**: 要素 ID 管理の図のタスク・プール・レーン・データ要素・BUC 図の UC。
  `ID: @../<台帳のディレクトリ>/component-list.ID` で import し、ラベルは書かない。
  座標などとまとめて書くときはブロック形式 `ID: { ...@… }` にする (「要素 ID 管理の図 (台帳)」)
- **クラス**: イベント・ゲートウェイ・データ要素・サブプロセス。
  `要素.class: クラス名` + `要素: ラベル`

色は図に直接書かない (クラス/テンプレートに集約。変更時は `lib/bpmn.d2` の `vars.bpmn`)。

## 要素カタログ

### コンテナ (テンプレート)

```d2
顧客: @../lib/components/container.pool
顧客: 顧客                 # プール名
営業: @../lib/components/container.lane
営業: 営業                 # レーン名 (プール内にネスト)
```

| テンプレート | BPMN 要素 |
|---|---|
| `container.pool` | プール (組織・システムの境界, 太枠) |
| `container.lane` | レーン (プール内の担当区分) |

要素 ID 管理の図では台帳から import する。ラベルは書かない。ブロックの先頭に spread (`...@…`) を置き、
`top` / `left` / `direction` と子要素はその後ろに書く (実例: `examples/UC-01003.d2`)。

### タスク (テンプレート)

要素 ID 管理の図 (`works/` に作成する図や `examples/` の UC / BUC 図など、キーが要素 ID) では、
キーに要素 ID (`TSK-001001` 等) を使い、台帳から import する。ラベルも `desc.label` も書かない
(名前は台帳にあり、生成時に折り返される。実例: `examples/UC-01003.d2`)。
座標を指定するときは import と座標を 1 つのブロックにまとめる。
要素 ID 管理しないチュートリアル図では、キーをタスク名・ラベルを説明文として重ね書きしてもよい
(実例: `examples/pizza-delivery.d2`、`examples/notification-flow.d2`)。

```d2
# 要素 ID 管理の図 (台帳から import。spread はブロックの先頭、座標はその後ろ)
TSK-001003: {
  ...@../examples/component-list.TSK-001003
  top: 0
  left: 300
}

# 台帳を使わない図 (テンプレートを直接 import して説明文を書く)
TSK-001003: @../lib/components/task.task
TSK-001003.desc.label: "記憶原本を\nアップロードする"   # 説明文 (\n で改行)
```

| テンプレート | 内容 |
|---|---|
| `task.task` | 汎用タスク (アイコンなし) |
| `task.ad-hoc-task` | アドホックタスク |
| `task.loop-task` | ループタスク |
| `task.multi-instance-parallel-task` | 並列マルチインスタンスタスク |
| `task.multi-instance-sequential-task` | 逐次マルチインスタンスタスク |
| `task.compensation-task` | 補償タスク |

### 要素 ID 管理の図 (台帳)

要素 ID と名前の正本は台帳 `component-list.json` (例: `examples/component-list.json`)。
図には名前を書き写さず、ID で要素を import する。台帳を変更しても図を直す必要がない。

ワークフロー:

1. 台帳 (JSON。1 要素 1 行。キーは `kind` / `id` / `name` / `parent`。`kind` と `id` は必須) に要素を登録する。
   既存の行と同じ形で 1 行追加する (末尾のカンマは不可。JSON にはコメントを書けない)。
   名前は手で折り返さない (生成時に折り返される)。種別ごとの生成内容は `scripts/ledgergen.py` の説明を参照

   ```json
   {
     "components": [
       { "kind": "Lane", "id": "ACT-001", "name": "知識管理者", "parent": "POL-001" },
       { "kind": "Task", "id": "TSK-001017", "name": "更新対象の記憶原本を選択する", "parent": "ACT-001" }
     ]
   }
   ```

2. `make ledger` で `component-list.d2` (要素定義) と `.vscode/<台帳のディレクトリ>.component-list.code-snippets`
   (補完候補。台帳ごとに 1 ファイル。`examples/` なら `examples.component-list.code-snippets`) を再生成する。
   既定の対象は `works/` の台帳のみ (kit 開発で `examples/` などを含めるときは `make ledger DIRS=all`)。
   スニペットは VS Code の仕様上 `.vscode/` 直下に出る
   生成物は手で編集せず、コミットする (build 時には自動生成しない)
3. 図を下記の書き方で編集する。VS Code では ID を入力すると補完候補に名前が表示され、
   確定で import が挿入される (Task / Usecase は `top` / `left` 付きのブロック、それ以外は 1 行)
4. `python3 scripts/ledgercheck.py <台帳のパス>` (`examples/component-list.json` など。台帳ごとに実行) で
   整合性を確認する (生成物の鮮度、台帳由来の文面の直書き、import していない要素)。指摘があれば直す

```d2
...@../lib/bpmn                                     # クラス・色のために今までどおり必須

title: @../examples/component-list.titles.UC-01003  # title も台帳から (Usecase / Business-Usecase)
title.near: top-center                              # title は 1 行の import のまま (ブロック化できない)

更新日時.class: description                         # 更新日時は図ごとの情報なので別の text 要素にする
更新日時: "更新日時: 2026-09-13"
更新日時.near: top-center

POL-001: {                                          # プール・レーン (ラベルは書かない)。spread はブロックの先頭
  ...@../examples/component-list.POL-001
  top: 0
  left: 0
  direction: down

  ACT-001: {
    ...@../examples/component-list.ACT-001
    top: 0
    left: 0
    direction: right

    TSK-001017: {                                   # タスク (desc.label も書かない)。座標は spread の後ろ
      ...@../examples/component-list.TSK-001017
      top: 0
      left: 300
    }
  }
  TRANSFER-00: @../examples/component-list.DAO-001  # データ要素 (キーは図ごとに付ける)。座標なしなら 1 行
  TRANSFER-01: {                                    # 座標を指定するときはブロックにまとめる
    ...@../examples/component-list.DAO-001
    top: 320
    left: 600
  }
  DAS-001: @../examples/component-list.DAS-001      # データストア
}
# BUC 図の UC (サブプロセスのボックス) も同じ書き方 (実例: examples/BUC-01001.d2)
```

規約:

- import は `@../<台帳のディレクトリ>/component-list.ID` と書く。図をその場でコンパイルするときも、
  make 等で `tmp/` にコピーしてコンパイルするときも同じように解決される (`@../lib` と同じ規則)。
  台帳と図は同じディレクトリに置く (台帳が `examples/` なら図も `examples/`、`works/` なら `works/`)。
  台帳はディレクトリごとに置ける (`examples/` と `works/` の両方に置いてよい。`make ledger DIRS=all` ですべてを生成。
  既定の `make ledger` は `works/` の台帳のみ)
- 座標 (`top` / `left`) や `direction` を指定する要素はブロック形式で 1 つにまとめる (ID の書き回しが減る。
  実例: `examples/BUC-01001.d2`)。**spread は必ずブロックの先頭**: spread より前に書いた `style.*` /
  `desc.label` は spread で上書きされて消える (d2 v0.9.0 で確認)。座標などを指定しない要素と title は
  1 行の import のままにする (title は md 文字列のため spread できない)。複数行で書くこと
  (1 行ブロック `X: {...}` は `d2setpos.py` が中を編集できない)。現行の `ID: @…` + `ID.top:` の
  書き方も `ledgercheck.py` / `d2setpos.py` はそのまま通す
- 台帳由来の文面を図に直書きしない (ラベル、`desc.label`、title、データ要素の ID と名前)。
  名前を変えるときは台帳を変えて `make ledger` を実行する
- ヘッダーコメントは ID と備考のみとし、名前やレーン構成を書き写さない
  (`# UC-01003`、`# ---- POL-001 ----`、`# ---- ACT-001 ----`)。備考は自由に書いてよい
- 1 ノードに複数の台帳要素をまとめない (2 つのデータオブジェクトを 1 つにまとめず、ノードを分ける)。
  Data-Variation はラベルに親の Data-Object を含む形で生成される
- 台帳にない要素 (ゲートウェイ、開始・終了イベント、フローのラベル、`TRANSFER-NN` などの図ごとのキー) は
  従来どおり直書きする
- 台帳を編集したら `make ledger` を忘れないこと (`examples/` の台帳は `make ledger DIRS=all`)。
  `make watch` 中は、生成物が変わっても watch は自動で再描画されないので watch をやり直す
- 生成物 `component-list.d2` は `make build` のコンパイル対象ではない (図ではないため)

### イベント (クラス・36種 + 独自拡張 4種)

クラス名の規則: `start-<種別>-event` / `intermediate-<種別>-<catch|throw>-event` / `end-<種別>-event`

| 種別 | 開始 (細枠円) | 中間 (二重円) | 終了 (太枠円) |
|---|---|---|---|
| none | ○ | ○ (catch/throw なし) | ○ |
| message | ○ | catch / throw | ○ |
| timer | ○ | catch のみ | - |
| conditional | ○ | catch のみ | - |
| signal | ○ | catch / throw | ○ |
| escalation | ○ | catch / throw | ○ |
| error | ○ | catch のみ | ○ |
| multiple | ○ | catch / throw | ○ |
| parallel-multiple | ○ | catch のみ | - |
| link | - | catch / throw | - |
| compensation | - | catch / throw | ○ |
| cancel | - | catch のみ | ○ |
| terminate | - | - | ○ |
| notification (独自拡張) | catch のみ | catch / throw | throw のみ |

```d2
注文.class: start-none-event
注文: ピザが食べたい
焼成.class: intermediate-timer-catch-event
焼成: オーブンで焼成
食事.class: end-none-event
食事: 食事完了
```

notification は本ライブラリ独自拡張 (BPMN 非標準)。特定受信者宛ての非同期通知を
catch (受信) / throw (送信) で表す (ベルアイコン。throw は塗りつぶし)。

- 開始 catch (`start-notification-catch-event`): 通知の到着をトリガーにプロセスを開始する
- 中間 catch (`intermediate-notification-catch-event`): プロセス途中で通知の到着を待機する
- 中間 throw (`intermediate-notification-throw-event`): プロセス途中で通知を発行する (発行後も処理を継続)
- 終了 throw (`end-notification-throw-event`): プロセスの終了時に通知を発行する

※ 開始のみ他種別と異なりクラス名に catch を含める (catch / throw の対応を明示するため)

発行側 (タスクまたは throw イベント) と受信側は `notification-flow` で結ぶ
(詳細は本スキルの「独自拡張 (BPMN 非標準)」、実例: `examples/notification-flow.d2`)。

```d2
通知待ち.class: intermediate-notification-catch-event
通知待ち: 通知の到着を待つ

障害対応開始.class: start-notification-catch-event
障害対応開始: 障害通知の到着

通知発行.class: intermediate-notification-throw-event
通知発行: 通知を発行
```

### ゲートウェイ (クラス・6種)

| クラス | BPMN 要素 |
|---|---|
| `exclusive-gateway` | 排他 (XOR, 条件分岐) |
| `parallel-gateway` | 並列 (AND, 開始/合流) |
| `inclusive-gateway` | 包含 (OR, 複数条件分岐) |
| `complex-gateway` | 複雑条件 |
| `event-based-gateway` | イベント駆動分岐 |
| `parallel-event-based-gateway` | 並列イベント駆動分岐 |

### データ要素 (クラス・3種)

| クラス | 表現 |
|---|---|
| `data-object` | データオブジェクト (文書形) |
| `data-store` | データストア (円筒形) |
| `data-variation` | データの派生・亜種 (本ライブラリ独自・BPMN 規格外) |

要素 ID 管理の図では台帳から import する (`TRANSFER-00: @../examples/component-list.DAO-001`。
座標を指定するときはブロック形式)。
キーは図ごとに付け、1 ノードに複数の台帳要素をまとめない (「要素 ID 管理の図 (台帳)」を参照)。

### その他 (クラス)

| クラス | 内容 |
|---|---|
| `subprocess` | サブプロセス (破線枠の角丸矩形) |
| `empty` | 何も表示しない空の要素 (間隔調整・ダミーノード用) |
| `description` | 説明文 (text, 12px。ラベルは要素側で指定) |

`empty` / `description` は `lib/components/task.d2` の補助クラス。BPMN の要素ではなく
レイアウトの補助 (間隔調整・注記) なので、プロセスの要素には使わない
(実例: `examples/component-check.d2`)。

```d2
ダミー.class: empty
注記.class: description
注記: 補足説明
```

### 独自拡張 (BPMN 非標準)

| クラス | 内容 |
|---|---|
| `start-notification-catch-event` | 通知開始イベント (catch。通知の到着をトリガーにプロセスを開始) |
| `intermediate-notification-catch-event` | 通知キャッチ中間イベント (catch。特定受信者宛ての非同期通知の到着待ち) |
| `intermediate-notification-throw-event` | 通知スロー中間イベント (throw。通知を発行し、処理は継続) |
| `end-notification-throw-event` | 通知スロー終了イベント (throw。プロセス終了時に通知を発行) |
| `notification-flow` | 通知フロー (同一プール内の非同期通知。レーン横断可・制御フローではない) |

catch = 受信側 (到着を待つ / 開始トリガーにする)、throw = 送信側 (通知を発行する)。
他種別と異なり開始イベントにも catch を名前に含む。

作成の動機: メッセージフローはプール間のみ接続可のため、同一プール内のレーン間
(レーン横断) の非同期連携を記述できなかった。notification-flow はこの制約を解消
するために設けたものであり、今後の仕様拡張も「同一プール内レーン間の非同期連携
の表現」を基本判断軸とする。

意味論上のルール:

1. notification-flow は同一プール内の要素間でのみ使用できる (プール間は message-flow を使う)
2. レーン横断可。シーケンスフローと同様にプール階層にフルパスで書く
3. notification-flow は制御フローではない (実行トークンを伝搬させない)。
   通知イベントの後続処理は sequence-flow で接続する
4. 中間 catch はプロセス途中での到着待ち、開始 catch は到着によるプロセス開始
   (インスタンス生成)、中間 throw は発行後も処理継続、終了 throw は発行と同時に
   プロセス終了を表す。到着と既読・確認は別概念として扱い、確認は catch 後続の
   タスクで表現する
5. 受信者の識別はレーン名だけに依存せず、通知の宛先情報で行う
6. 標準 BPMN 要素 (message-flow / sequence-flow / signal event など) の意味は変更しない

通知の属性 (D2 に独自属性を直接記述する方法はないため、ラベル・コメント・ドキュメントで表現する):

- `recipient`: 通知先
- `type`: 通知種別
- `correlationKey`: 業務処理との対応キー
- `deliveryMode`: `temporary` (一時) / `persistent` (永続。待機開始前に作成された通知も対象になり得る)
- `channel`: 通知経路

実例: `examples/notification-flow.d2`
(タスク → 中間 catch / 中間 throw → 開始 catch の 2 パターン)

## 接続 (フロー)

| クラス | 用途 | 接続構文 (クラスとセット) |
|---|---|---|
| `sequence-flow` | 同一プール内のフロー | `->` (クラス省略可: 既定で実線 + 塗り矢印) |
| `message-flow` | プール間のメッセージ | `<->` 必須 (始点円の表示に必要) |
| `association` | 関連 (矢印なし) | `--` 必須 |
| `data-association` | データ要素との接続 | `->` |
| `notification-flow` | 同一プール内の非同期通知 (独自拡張) | `<->` 必須 (始点円の表示に必要) |

```d2
# シーケンスフロー (ゲートウェイ分岐には条件ラベルを付ける)
注文受付 -> 注文確認
在庫確認 -> 注文処理依頼: あり

# メッセージフロー (プール間, 最上位階層に書く)
顧客.ピザ注文 <-> ピザ店.受付.注文受付: {
  class: message-flow
  label: ピザ注文
}

# 通知フロー (同一プール内・レーン横断, 独自拡張)
システム.通知登録 <-> ユーザー.通知待ち: {
  class: notification-flow
  label: 処理完了通知
}

# データ関連
注文確認 -> 注文情報1: { class: data-association }
```

BPMN 規則:

- シーケンスフローは同一プール内のみ (レーン横断は可)。メッセージフローはプール間のみ
- 通知フロー (独自拡張) は同一プール内のみ (レーン横断は可)。制御フローではないため
  実行トークンを伝搬させず、通知到着後の処理はシーケンスフローで接続する。プール間には使えない
- ゲートウェイの分岐先フローには条件ラベル (`: 前払い` 等) を付ける
- 開始イベントは細枠円・中間は二重円・終了は太枠円。catch (受信・待機) と throw (送信・発生) を種別で区別する
- データオブジェクトはタスクへ入力 (`データ -> タスク`)・タスクから出力 (`タスク -> データ`) で data-association 接続する
- レーン横断のフロー (シーケンス / 通知) はプールの階層でフルパスを書く (`受付.注文確認 -> 調理.調理開始`)
- メッセージフローは最上位階層に書き、両端をフルパスで指定する
- プール間メッセージの接続先は図の粒度に合わせる:
  - BUC 図で外部プールをブラックボックスとして描く場合は、外部プールの Actor Lane そのものに接続する
    (例: `POL-001.ACT-003.UC-02002 <-> POL-002.ACT-005`。同じくレーンそのものを接続先にする例は
    `examples/UC-03001.d2` (同一プール内の通知フロー) を参照)
  - UC 図で外部プール内のタスクを描いた場合は、そのタスク (またはイベント) に接続する
    (例: `POL-001.ACT-003.TSK-003014 <-> POL-002.ACT-005.TSK-005021`、実例: `examples/library-usecase01.d2`)
- データオブジェクトの定義場所は次のどちらかとする:
  - 使用するレーン内に定義する (実例: `examples/pizza-delivery.d2`)
  - プール直下にデータ行としてまとめる (実例: `examples/UC-01004.d2`)。複数レーンから参照される場合はこちら。
    プール直下に置く場合は、レーンの行数に応じて `top` を調整し、レーンや終了イベントと重ねないこと
- 同一図内の同名データは番号で区別する (`注文情報1` / `注文情報2`)。ラベルは md ブロックで詳細も書ける
  (要素 ID 管理の図ではキーを `TRANSFER-01a` / `TRANSFER-01b` のように区別し、ラベルは台帳から取る)

## D2 の仕様上の制約

- アイコン (marker) の位置はレイアウトエンジンが決める (座標指定は不可)
- コンテナのサイズは子要素とパディングから自動決定される (最小値の指定は不可)
- タスク名・説明文 (`desc.label`) は自動折返ししない (長い場合はダブルクォート内の `\n` で改行する。
  要素 ID 管理の図では台帳からの生成時に折り返される)
- 縦書き不可のため、プール・レーンのラベル帯は再現できず、ラベルは横書きでコンテナ外の左上 (label.near: outside-top-left) に表示される
- 図は `lib/` と同階層 (`templates/`・`examples/`・`works/` の直下) に置くこと。
  import は `...@../lib/bpmn` と書き、`vars.bpmn.icon-dir` は上書きしない
  (この位置ならそのままコンパイルでき、VS Code 拡張のプレビューも使える)
- やむを得ずサブフォルダに置く場合も、書き方は同じ (`@../lib` のまま、`icon-dir` の上書きなし)。
  ただしその場ではコンパイルできないので、`make build` / `make watch` /
  `./scripts/render.sh` (`tmp/` 経由) でビルドして確認すること
