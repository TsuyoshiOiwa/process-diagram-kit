#!/usr/bin/env python3
"""要素 ID 台帳 (component-list.json) から d2 と VS Code 用スニペットを生成する.

usage:
  python3 scripts/ledgergen.py examples/component-list.json           # 生成して書き込む
  python3 scripts/ledgergen.py examples/component-list.json --check   # 生成物が最新か (差分があれば exit 1)
  python3 scripts/ledgergen.py examples/component-list.json works/component-list.json   # 複数の台帳をまとめて生成
  make ledger                                                          # DIRS 配下の台帳を生成 (既定 DIRS=works は works/ のみ)
  make ledger DIRS=all                                                 # 台帳すべてを生成 (examples/ と works/ など複数可)

台帳 (JSON) の書式 (フラットな配列。1 要素 1 行。キーは kind / id / name / parent):
  {
    "components": [
      { "kind": "Pool", "id": "POL-001", "name": "開発部" },
      { "kind": "Lane", "id": "ACT-001", "name": "知識管理者", "parent": "POL-001" },
      { "kind": "Task", "id": "TSK-001017", "name": "更新対象の記憶原本を選択する", "parent": "ACT-001" },
      { "kind": "Business-Usecase", "id": "BUC-01003", "name": "" }
    ]
  }
  kind    要素の種別 (生成方法は下記の「種別ごとの生成内容」を参照)
  id      要素 ID。図ではキーとして使う (英大字 2〜4 文字 + '-' + 数字)
  name    図に表示する名前。手で折り返さない (生成時に折り返す)
  parent  所属する要素の ID (ない場合は省略)
  kind と id は必須。name と parent は省略可 (空欄と同じ)。未定義のキー、値が文字列でない項目はエラー。
  (JSON にはコメントを書けないため、書式の説明はこの docstring と README に置く)

生成物 (リポジトリルートで実行すること。手で編集しない。台帳 1 件につき 2 ファイル):
  <台帳と同じディレクトリ>/component-list.d2   図から部分 import する要素定義
  .vscode/<台帳のディレクトリ>.component-list.code-snippets
                                               VS Code のプロジェクト用スニペット (補完候補に名前を出す)。
                                               台帳ごとに別のファイルにする (台帳が examples/ なら
                                               examples.component-list.code-snippets、works/ なら
                                               works.component-list.code-snippets)。
                                               Task / Usecase は top / left 付きのブロックを、
                                               それ以外の種別は 1 行の import を挿入する

種別ごとの生成内容:
  Task                  タスクのテンプレート + desc.label に名前
  Usecase               タスクのテンプレート + desc.label に名前 (BUC 図のサブプロセスのボックス) と title
  Business-Usecase      title のみ (titles 配下)
  Pool / Lane           コンテナのテンプレート + ラベル「名前 (ID)」
  Data-Object           data-object クラス。ラベルは「ID\\n名前」
  Data-Variation        data-variation クラス。ラベルは「親ID\\n親名前\\nID\\n名前」(親がなければ「ID\\n名前」)
  Data-Store            data-store クラス。ラベルは名前
  Domain / Event        生成しない (図に対応する要素が決まっていない)
  名前が空欄の要素       生成しない (警告を出す)

図からの参照の書き方 (台帳が examples/ にある場合):
  TSK-001017: @../examples/component-list.TSK-001017
  ACT-001: @../examples/component-list.ACT-001
  TRANSFER-00: @../examples/component-list.DAO-001     (データ要素のキーは図ごとに付ける)
  title: @../examples/component-list.titles.UC-01003
  座標などとまとめて書く要素はブロック形式にする (spread はブロックの先頭。top / left はその後ろ):
  TSK-001017: {
    ...@../examples/component-list.TSK-001017
    top: 0
    left: 300
  }
  「@../<台帳のディレクトリ>/component-list」は、図をその場でコンパイルするときも
  make 等で tmp/ にコピーしてコンパイルするときも同じように解決される (@../lib と同じ規則)。

制約:
  - 台帳はリポジトリルート直下のディレクトリ (examples/ や works/) に置き、図と同じディレクトリにすること
  - 台帳はディレクトリごとに複数置ける。生成物は台帳ごとに別のファイルになり、台帳を 1 件だけ再生成しても
    他の台帳の生成物は変わらない (同じ ID を別の台帳で使っても干渉しない)
  - 名前の折返しは生成時に行う (幅 WRAP_WIDTH 以上の名前を、中央に近い助詞の直後で 2 行に折り返す)
  - 生成物は d2 fmt で書き換わらない形式で出力する (make fmt を通しても差分が出ない)
"""
import argparse
import json
import os
import re
import sys

STEM = 'component-list'
LEDGER_KEYS = frozenset(('kind', 'id', 'name', 'parent'))   # 台帳の要素に書けるキー (kind / id は必須)
KINDS = ('Domain', 'Business-Usecase', 'Usecase', 'Pool', 'Lane',
         'Data-Object', 'Data-Variation', 'Data-Store', 'Task', 'Event')
TITLE_KINDS = ('Business-Usecase', 'Usecase')      # titles 配下に title 用の text を生成する種別
SKIP_KINDS = ('Domain', 'Event')                   # 生成しない種別
BLOCK_KINDS = ('Task', 'Usecase')                  # スニペットで top / left 付きのブロックを挿入する種別
TASK_TEMPLATE = 'task.task'
POOL_TEMPLATE = 'container.pool'
LANE_TEMPLATE = 'container.lane'
WRAP_WIDTH = 10            # この幅以上の名前は折り返す (全角 1、半角 0.5)
BREAK_CHARS = 'をにへでがの'  # 改行位置の候補 (この文字の直後で改行する)
LINE_BREAK = '\\n'         # d2 のダブルクォート文字列内の改行 (バックスラッシュ + n)
ID_RE = re.compile(r'^[A-Z]{2,4}-\d+$')


class LedgerError(Exception):
    """台帳の書式エラー."""


def char_width(ch):
    o = ord(ch)
    return 1.0 if (o >= 0x2E80 or ch in '・') else 0.5


def text_width(s):
    return sum(char_width(c) for c in s)


def wrap_label(name):
    """名前を行のリストにする. WRAP_WIDTH 未満なら 1 行。以上なら中央に近い助詞の直後で 2 行に折り返す."""
    if text_width(name) < WRAP_WIDTH:
        return [name]
    mid = text_width(name) / 2
    cands, pos = [], 0.0  # (中央からの距離, 改行位置, 文字)
    for i, ch in enumerate(name[:-1]):
        pos += char_width(ch)
        if ch in BREAK_CHARS:
            cands.append((abs(pos - mid), i + 1, ch))
    if cands:
        # 中央に近い候補を選ぶ。目的語・宛先の「を / に」は、ほぼ同程度なら優先する
        # (「対象を|動詞」の形で読みやすいため)
        nearest = min(c for c in cands)[0]
        preferred = [c for c in cands if c[2] in 'をに' and c[0] <= nearest + 1.0] or cands
        cut = min(preferred)[1]
    else:
        cut = (len(name) + 1) // 2
    return [name[:cut], name[cut:]]


def esc(s):
    """d2 のダブルクォート文字列の中身を escape する."""
    return s.replace('\\', '\\\\').replace('"', '\\"')


def q(*parts):
    """d2 のダブルクォート文字列にする (複数の引数は改行 LINE_BREAK でつなぐ)."""
    return '"' + LINE_BREAK.join(esc(p) for p in parts) + '"'


def load_ledger(path):
    """台帳 (JSON) を要素のリスト [{kind,id,name,parent}] にする (書式と内容を検証する)."""
    with open(path, encoding='utf-8') as f:
        try:
            data = json.load(f)
        except json.JSONDecodeError as e:
            raise LedgerError(
                f'{path}:{e.lineno}: JSON として読めません (末尾のカンマや引用符を確認すること): {e.msg}')
    if not isinstance(data, dict) or not isinstance(data.get('components'), list):
        raise LedgerError(f'{path}: 台帳は {{"components": [ ... ]}} の形で書いてください')
    rows = []
    for item in data['components']:
        if not (isinstance(item, dict) and {'kind', 'id'} <= set(item) <= LEDGER_KEYS
                and all(isinstance(v, str) for v in item.values())):
            raise LedgerError(f'{path}: 不正な要素です: {item!r} '
                              '(キーは kind / id / name / parent、kind と id は必須、値はすべて文字列)')
        rows.append({'kind': item['kind'], 'id': item['id'],
                     'name': item.get('name', ''), 'parent': item.get('parent', '')})
    if not rows:
        raise LedgerError(f'{path}: 台帳に要素がありません (components が空です)')
    ids = set()
    for r in rows:
        eid = r['id']
        if not ID_RE.match(eid):
            raise LedgerError(f'{path}: ID の書式が不正です (英大字 2〜4 文字 + \'-\' + 数字): {eid!r}')
        where = f'{path}: {eid}: '
        if r['kind'] not in KINDS:
            raise LedgerError(where + f'未知の種別です: {r["kind"]} (指定可: {", ".join(KINDS)})')
        if eid in ids:
            raise LedgerError(where + 'ID が重複しています')
        ids.add(eid)
    for r in rows:
        if r['parent']:
            if r['parent'] not in ids:
                raise LedgerError(f'{path}: {r["id"]}: 親が台帳にありません: {r["parent"]}')
            if r['parent'] == r['id']:
                raise LedgerError(f'{path}: {r["id"]}: 親に自分自身は指定できません')
    return rows


def find_root(start):
    """lib/components/task.d2 を持つディレクトリ (リポジトリルート) を上方向に探す."""
    d = os.path.abspath(start)
    while True:
        if os.path.isfile(os.path.join(d, 'lib', 'components', 'task.d2')):
            return d
        if os.path.dirname(d) == d:
            return None
        d = os.path.dirname(d)


def render_d2(rows, lib_rel):
    """生成物の d2 の本文を作る (lib_rel: 台帳 d2 の位置から見た lib/ への相対パス)."""
    by_id = {r['id']: r for r in rows}
    g = {k: [r for r in rows if r['kind'] == k and r['name']] for k in KINDS}
    tpl = f'{lib_rel}/components'
    out = [
        '# ============================================================',
        f'# 要素 ID 台帳 ({STEM}.json) から生成された d2 (手で編集しないこと。make ledger DIRS=all で再生成)',
        '#',
        '# 図からは部分 import で要素を参照する (例: 台帳が examples/ にある場合):',
        '#   TSK-001017: @../examples/component-list.TSK-001017   (座標などを指定しないときは 1 行で書く)',
        '#   TSK-001017: {                                        (指定するときはブロックにまとめる。',
        '#     ...@../examples/component-list.TSK-001017              spread はブロックの先頭に置く)',
        '#     top: 0',
        '#     left: 300',
        '#   }',
        '#   title: @../examples/component-list.titles.UC-01003',
        '# ============================================================',
        f'...@{lib_rel}/bpmn',
        '',
        '# ---- 図の title (Usecase / Business-Usecase) ----',
        'titles: {',
    ]
    for k in TITLE_KINDS:
        for r in g[k]:
            out += [f'  {r["id"]}: |md', f'    # {r["id"]} {r["name"]}', '  |']
    out += ['}', '']
    for k, title in (('Pool', 'プール'), ('Lane', 'レーン')):
        if not g[k]:
            continue
        template = POOL_TEMPLATE if k == 'Pool' else LANE_TEMPLATE
        out += [f'# ---- {title} ----']
        for r in g[k]:
            out += [f'{r["id"]}: @{tpl}/{template}', f'{r["id"]}: {q(r["name"] + " (" + r["id"] + ")")}', '']
    for k, cls, title in (('Data-Object', 'data-object', 'データオブジェクト'),
                          ('Data-Variation', 'data-variation', 'データバリエーション'),
                          ('Data-Store', 'data-store', 'データストア')):
        if not g[k]:
            continue
        out += [f'# ---- {title} ----']
        for r in g[k]:
            lines = []
            if k == 'Data-Variation' and r['parent'] in by_id:
                p = by_id[r['parent']]
                lines += [p['id'], p['name']]
            if k != 'Data-Store':
                lines.append(r['id'])
            lines.append(r['name'])
            out += [f'{r["id"]}.class: {cls}', f'{r["id"]}: {q(*lines)}', '']
    for k, title in (('Task', 'タスク'), ('Usecase', 'ユースケース (BUC 図ではサブプロセスのボックス)')):
        if not g[k]:
            continue
        out += [f'# ---- {title} ----']
        for r in g[k]:
            out += [f'{r["id"]}: @{tpl}/{TASK_TEMPLATE}', f'{r["id"]}.desc.label: {q(*wrap_label(r["name"]))}', '']
    return '\n'.join(out).rstrip('\n') + '\n'


def snippets_name(ledger_rel):
    """VS Code 用スニペットのファイル名.

    プロジェクト用スニペットは .vscode/ 直下に置く必要があるため、台帳 (ディレクトリ) ごとに
    別のファイルにする (区切りは '.' でつなぐ: examples/ -> examples.component-list.code-snippets)。
    """
    return f'{ledger_rel.replace("/", ".")}.{STEM}.code-snippets'


def render_snippets(rows, ledger_rel):
    """VS Code のプロジェクト用スニペット (.code-snippets, JSON) を作る."""
    ref = f'@../{ledger_rel}/{STEM}.'
    inc = f'**/{ledger_rel}/**/*.d2'
    items = {}
    for r in rows:
        k, eid = r['kind'], r['id']
        if not r['name'] or k in SKIP_KINDS:
            continue
        parent = f' ({r["parent"]})' if r['parent'] else ''
        if k in TITLE_KINDS:
            items[f'{eid}.title'] = {
                'scope': 'd2', 'include': inc, 'prefix': f'{eid}.title',
                'body': [f'title: {ref}titles.{eid}'],
                'description': f'{k} (図の title): {r["name"]}',
            }
            if k == 'Business-Usecase':
                continue
        if k in BLOCK_KINDS:
            # 座標とまとめて書くブロック形式。spread はブロックの先頭、top / left はその後ろに置く
            # (インデントはタブで書く。VS Code が挿入位置のインデントに合わせて調整する)
            body = [f'{eid}: {{', f'\t...{ref}{eid}', '\ttop: ${1:0}', '\tleft: ${2:0}', '}']
        elif k.startswith('Data-'):
            body = ['${1:TRANSFER-00}: ' + ref + eid]
        else:
            body = [f'{eid}: {ref}{eid}']
        items[eid] = {
            'scope': 'd2', 'include': inc, 'prefix': eid, 'body': body,
            'description': f'{k}: {r["name"]}{parent}',
        }
    return json.dumps(items, ensure_ascii=False, indent=2) + '\n'


def build(ledger_path):
    """台帳 1 件分の生成物を {出力パス: 内容} として作る. (outputs, warnings, skipped) を返す."""
    rows = load_ledger(ledger_path)   # 書式エラーのメッセージには引数で渡されたパスを出す
    ledger_path = os.path.abspath(ledger_path)
    root = find_root(os.path.dirname(ledger_path))
    if root is None:
        raise LedgerError(f'リポジトリルート (lib/components/task.d2) が見つかりません: {ledger_path}')
    ledger_dir = os.path.dirname(ledger_path)
    ledger_rel = os.path.relpath(ledger_dir, root).replace(os.sep, '/')
    if ledger_rel == '.':
        raise LedgerError('台帳はリポジトリルート直下のディレクトリ (図と同じディレクトリ) に置いてください')
    lib_rel = os.path.relpath(os.path.join(root, 'lib'), ledger_dir).replace(os.sep, '/')
    outputs = {
        os.path.join(ledger_dir, STEM + '.d2'): render_d2(rows, lib_rel),
        os.path.join(root, '.vscode', snippets_name(ledger_rel)): render_snippets(rows, ledger_rel),
    }
    shown = os.path.relpath(ledger_path)
    warnings = [f'名前未設定のため生成しません: {r["id"]} ({shown})' for r in rows if not r['name']]
    skipped = sorted({r['kind'] for r in rows if r['kind'] in SKIP_KINDS})
    return outputs, warnings, skipped


def main(argv):
    ap = argparse.ArgumentParser(
        prog='ledgergen.py',
        description='要素 ID 台帳 (component-list.json) から d2 と VS Code 用スニペットを生成する')
    ap.add_argument('ledger', nargs='+', help='台帳 (component-list.json) のパス')
    ap.add_argument('--check', action='store_true',
                    help='生成物が最新か確認するだけ (差分や未生成があれば exit 1)')
    a = ap.parse_args(argv)

    outputs, warnings, skipped = {}, [], []
    try:
        for path in a.ledger:
            o, w, s = build(path)
            for p in o:
                if p in outputs:
                    raise LedgerError(f'生成物の出力先が重複しています: {p}')
            outputs.update(o)
            warnings += w
            skipped += s
    except (LedgerError, OSError) as e:
        print(f'error: {e}', file=sys.stderr)
        return 2

    for w in warnings:
        print(f'warn: {w}', file=sys.stderr)
    if skipped:
        print(f'info: 生成対象外の種別: {", ".join(sorted(set(skipped)))}', file=sys.stderr)

    status = 0
    for path, content in outputs.items():
        shown = os.path.relpath(path)
        cur = None
        if os.path.isfile(path):
            with open(path, encoding='utf-8') as f:
                cur = f.read()
        if cur == content:
            print(f'uptodate: {shown}')
            continue
        if a.check:
            print(f'stale: {shown}' + ('' if cur is not None else ' (未生成)'))
            status = 1
            continue
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, 'w', encoding='utf-8') as f:
            f.write(content)
        print(f'gen: {shown}')
    return status


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
