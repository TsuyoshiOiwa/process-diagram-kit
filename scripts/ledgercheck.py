#!/usr/bin/env python3
"""台帳 (component-list.md) と図の整合性をチェックする (台帳を正本にした図の運用で使う).

usage:
  python3 scripts/ledgercheck.py examples/component-list.md
  make ledger のあとに実行する (図を編集したあと、コミット前に確認する)

対象:
  - 生成物: 台帳から生成した component-list.d2 と .vscode/component-list.code-snippets
  - 図:     台帳と同じディレクトリにある *.d2 のうち、component-list を import している図
            (台帳を使わない図は対象外。台帳と同じ ID を別の意味で使っている図も対象外になる)

検査項目:
  鮮度      生成物が台帳から再生成した内容と一致していること (一致しなければ make ledger を実行)
  直書き    台帳由来の文面が図に直書きされていないこと
            - 台帳の ID をキーにしたラベル (ID: ラベル / ID.desc.label: ...)
            - 台帳の ID を含むラベルや md ブロック (title など)
            - 台帳の ID をキーにして台帳以外から import している行 (旧方式)
  未import  台帳の ID をノードとして使っているのに import していないこと
            (ID.class で別のクラスを指定している場合は警告 [別要素] として扱う)

exit: 0 = 指摘なし / 1 = 指摘あり / 2 = エラー (警告だけなら 0)

制約:
  - 図は行単位で読む (D2 の構文を完全には解析しない)。ブロック形式で書いたラベル
    (X: { label: ... }) のうち「label」以外のキーは検査できない
  - コメントは対象外 (備考に ID や名前を書いても指摘しない)
"""
import argparse
import os
import re
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ledgergen  # noqa: E402

EDGE_RE = re.compile(r'^[^:#]*(?:<->|->|<-|--)')
KEY_RE = re.compile(r'^\s*([^\s.:{}"\'\[\]]+)((?:\.[^\s.:{}"\'\[\]]+)*)\s*$')
TITLE_IMPORT_RE = re.compile(rf'{re.escape(ledgergen.STEM)}\.titles\.([A-Z]+-\d+)$')
IMPORT_RE = re.compile(rf'{re.escape(ledgergen.STEM)}\.([A-Z]+-\d+)$')
ORDER = ('鮮度', '直書き', '未import')


def split_kv(line):
    """'key: value' を (key, value) に分ける (引用符内の ':' は無視)。'key: {' は value='{'."""
    q = None
    for i, ch in enumerate(line):
        if q:
            if ch == '\\':
                continue
            if ch == q:
                q = None
        elif ch in '"\'':
            q = ch
        elif ch == ':':
            return line[:i].strip(), line[i + 1:].strip()
    return None, None


def is_comment(line):
    return line.strip().startswith('#')


def uses_ledger(lines):
    """台帳 (component-list) を import している図かどうか."""
    return any(not is_comment(l) and f'/{ledgergen.STEM}.' in l for l in lines)


def scan_diagram(lines, ledger_ids, ref_re):
    """図の行リストを走査する.

    次の dict を返す (台帳を import していない図は scope=False で残りは空):
      scope        台帳を import している図かどうか
      imported     {ID: 行番号}   台帳から import した要素 (TRANSFER-00 など別のキーでの import も含む)
      title_ids    {ID: 行番号}   title として import した要素
      used         {ID: set(行番号)}  ノードやフローの両端として使った要素 (import したものを含む)
      local_class  set(ID)        ID.class で別のクラスを定義した要素
      issues       [(種別, 行番号, メッセージ)]
      warns        [(種別, 行番号, メッセージ)]
    """
    res = {'scope': uses_ledger(lines), 'imported': {}, 'title_ids': {}, 'used': {}, 'local_class': set(),
           'issues': [], 'warns': []}
    if not res['scope']:
        return res

    def use(base, n):
        res['used'].setdefault(base, set()).add(n)

    def add(kind, n, msg):
        res['issues'].append((kind, n, msg))

    ml_close = None
    for n, line in enumerate(lines, 1):
        if ml_close is not None:
            if line.strip() == ml_close:
                ml_close = None
            else:
                hit = sorted(set(ref_re.findall(line)))
                if hit:
                    add('直書き', n, f'md ブロックに台帳の ID を直書きしています: {", ".join(hit)} (title は台帳から import すること)')
            continue
        if not line.strip() or is_comment(line):
            continue
        m_ml = re.search(r':\s*(\|+)[A-Za-z0-9_-]*\s*$', line)
        if m_ml:
            ml_close = m_ml.group(1)
            continue

        if EDGE_RE.match(line):  # フロー: 両端の ID とラベルを確認する
            key, value = split_kv(line)
            ends = key if key is not None else line
            for base in set(ref_re.findall(ends)):
                use(base, n)
            if value and value != '{':
                hit = sorted(set(ref_re.findall(value)))
                if hit:
                    add('直書き', n, f'フローのラベルに台帳の ID を直書きしています: {", ".join(hit)}')
            continue

        key, value = split_kv(line)
        if key is None:
            continue
        m = KEY_RE.match(key)
        base, prop = (m.group(1), m.group(2)) if m else (None, None)
        is_import = value.startswith('@')
        if base in ledger_ids:
            use(base, n)
            if not prop:
                if is_import:
                    if value.endswith(f'{ledgergen.STEM}.{base}'):
                        res['imported'][base] = n
                    else:
                        add('直書き', n, f'{base}: 台帳以外から import しています (旧方式)。{ledgergen.STEM} から import すること')
                elif value != '{':
                    add('直書き', n, f'{base}: ラベルを直書きしています (台帳から import すること)')
            elif prop == '.desc.label':
                add('直書き', n, f'{base}.desc.label: 説明文を直書きしています (台帳から import すると名前が設定されます)')
            elif prop == '.class':
                res['local_class'].add(base)
        elif is_import:
            mt = TITLE_IMPORT_RE.search(value)
            if mt and mt.group(1) in ledger_ids:
                res['title_ids'][mt.group(1)] = n
            else:
                # 別のキーで import した要素 (例: TRANSFER-00: @../examples/component-list.DAO-001)
                mi = IMPORT_RE.search(value)
                if mi and mi.group(1) in ledger_ids:
                    res['imported'].setdefault(mi.group(1), n)
        elif value != '{':
            hit = sorted(set(ref_re.findall(value)))
            if hit:
                add('直書き', n, f'台帳の ID を含むラベルを直書きしています: {", ".join(hit)} (要素ごとに import すること)')

    for base in sorted(set(res['used']) - set(res['imported'])):
        n = min(res['used'][base])
        if base in res['local_class']:
            res['warns'].append(('別要素', n, f'{base}: 台帳の要素と同じ ID で別のクラスを定義しています (意図的か確認すること)'))
        else:
            add('未import', n, f'{base}: 台帳の要素を使っていますが import していません ({base}: @../<dir>/{ledgergen.STEM}.{base})')
    return res


def load_diagrams(ledger_dir):
    """台帳と同じディレクトリにある図 (生成物を除く) を {ファイル名: 行リスト} で返す."""
    diagrams = {}
    for name in sorted(os.listdir(ledger_dir)):
        if not name.endswith('.d2') or name == f'{ledgergen.STEM}.d2':
            continue
        with open(os.path.join(ledger_dir, name), encoding='utf-8') as f:
            diagrams[name] = f.read().splitlines()
    return diagrams


def build_refs(rows):
    """(台帳の ID の集合, 台帳の ID に一致する正規表現) を返す."""
    ledger_ids = {r['id'] for r in rows}
    alt = '|'.join(sorted(map(re.escape, ledger_ids), key=len, reverse=True))
    return ledger_ids, re.compile(r'(?<![A-Za-z0-9-])(' + alt + r')(?![A-Za-z0-9])')


def main(argv):
    ap = argparse.ArgumentParser(prog='ledgercheck.py',
                                 description='台帳 (component-list.md) と図の整合性をチェックする')
    ap.add_argument('ledger', help='台帳 (component-list.md) のパス')
    a = ap.parse_args(argv)
    md_path = os.path.abspath(a.ledger)
    try:
        with open(md_path, encoding='utf-8') as f:
            rows = ledgergen.parse_ledger(f.read(), os.path.relpath(md_path))
        outputs, warns, _ = ledgergen.build(md_path)
    except (ledgergen.LedgerError, OSError) as e:
        print(f'error: {e}', file=sys.stderr)
        return 2

    ledger_ids, ref_re = build_refs(rows)
    issues, warnings = [], []
    for path, content in outputs.items():
        cur = None
        if os.path.isfile(path):
            with open(path, encoding='utf-8') as f:
                cur = f.read()
        if cur != content:
            issues.append(('鮮度', 0, f'{os.path.relpath(path)} が台帳と一致しません (make ledger で再生成すること)'))

    n_scope = 0
    diagrams = load_diagrams(os.path.dirname(md_path))
    for name, lines in diagrams.items():
        res = scan_diagram(lines, ledger_ids, ref_re)
        if not res['scope']:
            continue
        n_scope += 1
        issues += [(k, n, f'{name}:{n} {msg}') for k, n, msg in res['issues']]
        warnings += [(k, n, f'{name}:{n} {msg}') for k, n, msg in res['warns']]

    print(f'{os.path.relpath(md_path)}: 生成物 {len(outputs)} / 対象図 {n_scope} '
          f'(台帳を使わない図 {len(diagrams) - n_scope} 本は対象外)')
    for w in warns:
        print(f'  info  [台帳] {w}')
    for kind, n, msg in sorted(issues, key=lambda i: (ORDER.index(i[0]), i[1], i[2])):
        print(f'  NG    [{kind}] {msg}')
    for kind, n, msg in warnings:
        print(f'  WARN  [{kind}] {msg}')
    summary = ', '.join(f'{k} {sum(1 for i in issues if i[0] == k)}' for k in ORDER if any(i[0] == k for i in issues))
    print(f'  issues: {len(issues)}' + (f' ({summary})' if summary else '') + f' / warnings: {len(warnings)}')
    return 1 if issues else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
