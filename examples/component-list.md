# コンポーネントリスト

要素 ID と名前の正本。このファイルを編集したら `make ledger DIRS=all` を実行して、
`component-list.d2` (図から import する要素定義) と `.vscode/examples.component-list.code-snippets`
(VS Code の補完候補。台帳のディレクトリごとに 1 ファイル) を再生成すること。生成物は手で編集しないこと。

列の内容:

- 種別: 要素の種別 (生成方法は `scripts/ledgergen.py` を参照)
- ID: 要素 ID。図ではキーとして使う
- 名前: 図に表示する名前。手で折り返さない (生成時に折り返す)
- 親: 所属する要素の ID (ない場合は空欄)

| 種別 | ID | 名前 | 親 |
|---|---|---|---|
| Domain | DOM-01 | 知識管理 | |
| Domain | DOM-02 | システム開発 | |
| Business-Usecase | BUC-01001 | 知識の新規登録 | |
| Business-Usecase | BUC-01002 | 知識の更新 | |
| Business-Usecase | BUC-01003 | | |
| Usecase | UC-01001 | 知識の新規登録 | |
| Usecase | UC-01004 | 記憶原本の登録 | UC-01001 |
| Usecase | UC-01005 | 知識構築タスクの結果確認・レビュー | UC-01001 |
| Usecase | UC-01006 | 知識の公開 | UC-01001 |
| Usecase | UC-01007 | 知識の公開中止 | UC-01001 |
| Usecase | UC-01002 | 知識の更新 | |
| Usecase | UC-01003 | 記憶原本基本情報の更新 | |
| Usecase | UC-01008 | 記憶原本の再アップロード | |
| Usecase | UC-03001 | 知識の構築 | |
| Pool | POL-001 | 開発部 | |
| Pool | POL-002 | 開発環境 | |
| Lane | ACT-001 | 知識管理者 | POL-001 |
| Lane | ACT-002 | 開発者 | POL-001 |
| Lane | ACT-003 | システム | POL-001 |
| Lane | ACT-004 | 外部LLM | POL-001 |
| Lane | ACT-005 | コーディングエージェント | POL-002 |
| Data-Object | DAO-001 | 記憶原本 | |
| Data-Object | DAO-002 | 知識 | |
| Data-Object | DAO-003 | 知識グラフ | |
| Data-Object | DAO-004 | 知識種別定義 | |
| Data-Object | DAO-005 | ソース | |
| Data-Object | DAO-006 | 知識構築タスク | |
| Data-Object | DAO-007 | 記憶原本基本情報 | |
| Data-Variation | DAV-001 | 記憶原本ファイル形式 | DAO-001 |
| Data-Variation | DAV-002 | 知識構築タスクステータス | DAO-006 |
| Data-Store | DAS-001 | Git | |
| Task | TSK-001001 | 記憶原本を用意する | ACT-001 |
| Task | TSK-001002 | 記憶原本基本情報を登録する | ACT-001 |
| Task | TSK-001003 | 記憶原本をアップロードする | ACT-001 |
| Task | TSK-001005 | 知識の公開を中止する | ACT-001 |
| Task | TSK-001006 | 知識を公開する | ACT-001 |
| Task | TSK-001007 | 記憶原本登録の必要情報を表示する | ACT-001 |
| Task | TSK-001008 | 記憶原本登録に必要な情報を確認する | ACT-001 |
| Task | TSK-001011 | 知識構築タスク情報を取得する | ACT-001 |
| Task | TSK-001013 | 知識の公開結果を確認する | ACT-001 |
| Task | TSK-001014 | 知識の内容を取得する | ACT-001 |
| Task | TSK-001015 | 知識の内容を確認する | ACT-001 |
| Task | TSK-001016 | 知識構築タスク結果を取得する | ACT-001 |
| Task | TSK-001017 | 更新対象の記憶原本を選択する | ACT-001 |
| Task | TSK-001018 | 記憶原本基本情報を更新する | ACT-001 |
| Task | TSK-001019 | 知識構築タスクを確認する | ACT-001 |
| Task | TSK-003001 | 記憶原本基本情報の新規登録を行う | ACT-003 |
| Task | TSK-003002 | 記憶原本の新規登録・更新を行う | ACT-003 |
| Task | TSK-003003 | 記憶原本と基本情報をもとに知識の構築を行う | ACT-003 |
| Task | TSK-003004 | 知識構築タスク情報を表示する | ACT-003 |
| Task | TSK-003006 | 記憶原本登録の必要情報を返却する | ACT-003 |
| Task | TSK-003008 | 知識を表示する | ACT-003 |
| Task | TSK-003009 | 知識構築タスク結果を表示する | ACT-003 |
| Task | TSK-003010 | 記憶原本情報を表示する | ACT-003 |
| Task | TSK-003011 | 記憶原本基本情報の更新を行う | ACT-003 |
| Task | TSK-003012 | 知識構築タスクを登録する | ACT-003 |
| Task | TSK-003013 | 構築した知識を登録する | ACT-003 |
| Task | TSK-003014 | 知識構築タスクステータスを更新する | ACT-003 |
| Event | EVT-003001 | 定期参照知識更新(Timer) | |
