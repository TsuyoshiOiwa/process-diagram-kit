#!/usr/bin/env python3
"""台帳 (component-list.md) と図の整合性をチェックする (台帳を正本にした図の運用で使う).

usage:
  python3 scripts/ledgercheck.py examples/component-list.md
  python3 scripts/ledgercheck.py works/component-list.md   (台帳ごとに実行する)
  make ledger DIRS=all のあとに実行する (図を編集したあと、コミット前に確認する)

対象:
  - 生成物: 台帳から生成した component-list.d2 と .vscode/<台帳のディレクトリ>.component-list.code-snippets
            (台帳ごとに別のファイル。examples/ なら examples.component-list.code-snippets)
  - 図:     台帳と同じディレクトリにある *.d2 のうち、component-list を import している図
            (台帳を使わない図は対象外。台帳と同じ ID を別の意味で使っている図も対象外になる)

検査項目:
  鮮度      生成物が台帳から再生成した内容と一致していること (一致しなければ make ledger DIRS=all を実行)
  直書き    台帳由来の文面が図に直書きされていないこと
            - 台帳の ID をキーにしたラベル (ID: ラベル / ID.desc.label: ...)
            - 台帳の ID のブロック内に書いたラベル (ID: { label: ... } / desc.label: ...)
            - 台帳の ID を含むラベルや md ブロック (title など)
            - 台帳の ID をキーにして台帳以外から import している行 (旧方式)
  未import  台帳の ID をノードとして使っているのに import していないこと
            (ID.class、ブロック内の class で別のクラスを指定している場合は警告 [別要素] として扱う)

import の書き方 (どちらも同じ扱い。座標などを指定しない要素と title はフラット、指定する要素はブロック):
  フラット   ID: @../<dir>/component-list.ID
             ID.top: 0
  ブロック   ID: {
               ...@../<dir>/component-list.ID
               top: 0
             }
  ブロック内の spread (...@...) は、ブロックのキーで import した行として扱う

exit: 0 = 指摘なし / 1 = 指摘あり / 2 = エラー (警告だけなら 0)

制約:
  - 図は行単位で読む (D2 の構文を完全には解析しない)。ブロック内の label / class / desc.label は
    台帳の ID のブロックの直下にあるものだけを検査する (入れ子のブロックの中は対象外)
  - 1 行で書いたブロック (X: {...}) は先頭の spread だけを import として扱い、中のプロパティは検査しない
  - コメントは対象外 (備考に ID や名前を書いても指摘しない)
"""
import os
import re
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ledgergen  # noqa: E402

EDGE_RE = re.compile(r'^[^:#]*(?:<->|->|<-|--)')
KEY_RE = re.compile(r'^\s*([^\s.:{}"\'\[\]]+)((?:\.[^\s.:{}"\'\[\]]+)*)\s*$')
SPREAD_RE = re.compile(r'^\s*\.\.\.(@\S+?)\s*(?:#.*)?$')     # ブロック内の spread import (...@path)
INLINE_SPREAD_RE = re.compile(r'^\{\s*\.\.\.(@\S+?)[;\s}]')  # 1 行ブロックの先頭の spread (X: {...@path; ...})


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


def brace_delta(line):
    """コメント・引用符の外にある '{' と '}' の差分を返す (ブロックの深さの追跡に使う)."""
    delta, quote, escaped = 0, None, False
    for ch in line:
        if escaped:
            escaped = False
        elif quote:
            if ch == '\\':
                escaped = True
            elif ch == quote:
                quote = None
        elif ch == '#':
            break
        elif ch in '"\'':
            quote = ch
        elif ch == '{':
            delta += 1
        elif ch == '}':
            delta -= 1
    return delta


def block_key(line):
    """ブロックを開く行について、ノードのキーを返す (フローやパス付きキーなら None)."""
    if EDGE_RE.match(line):
        return None
    key, value = split_kv(line)
    if value != '{':
        return None
    m = KEY_RE.match(key)
    return m.group(1) if m and not m.group(2) else None


def check_diagram(path, ledger_ids, ref_re):
    """図 1 本を検査し、(指摘 [(種別, 行番号, メッセージ)], 警告 [...]) を返す."""
    issues, warns = [], []
    imported, used, local_class = set(), set(), set()
    ml_close = None
    blocks = []  # 開いているブロックのキー (ノードのブロックならそのキー。ルート直下やフローのブロックは None)
    with open(path, encoding='utf-8') as f:
        lines = f.read().splitlines()
    if not any(not is_comment(l) and f'/{ledgergen.STEM}.' in l for l in lines):
        return None, None  # 台帳を import していない図は対象外

    def add(kind, n, msg):
        issues.append((kind, n, msg))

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

        parent = blocks[-1] if blocks else None  # この行が直接属するブロックのキー
        delta = brace_delta(line)
        if delta > 0:
            blocks.append(block_key(line))
            blocks.extend([None] * (delta - 1))
        elif delta < 0:
            del blocks[delta:]

        if EDGE_RE.match(line):  # フロー: 両端の ID とラベルを確認する
            key, value = split_kv(line)
            ends = key if key is not None else line
            used.update(ref_re.findall(ends))
            if value and value != '{':
                hit = sorted(set(ref_re.findall(value)))
                if hit:
                    add('直書き', n, f'フローのラベルに台帳の ID を直書きしています: {", ".join(hit)}')
            continue

        m_sp = SPREAD_RE.match(line)
        if m_sp:
            # ブロック内の spread (...@path) は、ブロックのキーで import した行として扱う
            # (X: { ...@path } と X: @path は同じ)
            key, value = parent or '', '@' + m_sp.group(1)
        else:
            key, value = split_kv(line)
            if key is None:
                continue
            if value.startswith('{') and value != '{':
                # 1 行で書いたブロック (X: {...}): 先頭の spread だけを import として扱い、中は検査しない
                m_in = INLINE_SPREAD_RE.match(value)
                if m_in is None:
                    continue
                key, value = key, '@' + m_in.group(1)
        m = KEY_RE.match(key)
        base, prop = (m.group(1), m.group(2)) if m else (None, None)
        is_import = value.startswith('@')
        if base in ledger_ids:
            used.add(base)
            if not prop:
                if is_import:
                    if value.endswith(f'{ledgergen.STEM}.{base}'):
                        imported.add(base)
                    else:
                        add('直書き', n, f'{base}: 台帳以外から import しています (旧方式)。{ledgergen.STEM} から import すること')
                elif value != '{':
                    add('直書き', n, f'{base}: ラベルを直書きしています (台帳から import すること)')
            elif prop == '.desc.label':
                add('直書き', n, f'{base}.desc.label: 説明文を直書きしています (台帳から import すると名前が設定されます)')
            elif prop == '.class':
                local_class.add(base)
        elif parent in ledger_ids and key in ('label', 'desc.label'):
            add('直書き', n, f'{parent}: ブロック内で {key} を直書きしています (台帳から import すると名前が設定されます)')
        elif parent in ledger_ids and key == 'class':
            local_class.add(parent)
        elif not is_import and value != '{':
            hit = sorted(set(ref_re.findall(value)))
            if hit:
                add('直書き', n, f'台帳の ID を含むラベルを直書きしています: {", ".join(hit)} (要素ごとに import すること)')

    for base in sorted(used - imported):
        n = next((i for i, l in enumerate(lines, 1) if re.match(rf'\s*{re.escape(base)}(\.class)?:', l)), 0)
        if base in local_class:
            warns.append(('別要素', n, f'{base}: 台帳の要素と同じ ID で別のクラスを定義しています (意図的か確認すること)'))
        else:
            add('未import', n, f'{base}: 台帳の要素を使っていますが import していません ({base}: @../<dir>/{ledgergen.STEM}.{base})')
    return issues, warns


def main(argv):
    if len(argv) != 1:
        print(__doc__, file=sys.stderr)
        return 2
    md_path = os.path.abspath(argv[0])
    try:
        with open(md_path, encoding='utf-8') as f:
            rows = ledgergen.parse_ledger(f.read(), os.path.relpath(md_path))
        outputs, warns, _ = ledgergen.build(md_path)
    except (ledgergen.LedgerError, OSError) as e:
        print(f'error: {e}', file=sys.stderr)
        return 2

    ledger_ids = {r['id'] for r in rows}
    ref_re = re.compile(r'(?<![A-Za-z0-9-])(' + '|'.join(sorted(map(re.escape, ledger_ids), key=len, reverse=True)) + r')(?![A-Za-z0-9])')
    issues, warnings, shown = [], [], os.path.relpath(md_path)
    diagrams = sorted(p for p in os.listdir(os.path.dirname(md_path))
                      if p.endswith('.d2') and p != f'{ledgergen.STEM}.d2')

    for path, content in outputs.items():
        cur = None
        if os.path.isfile(path):
            with open(path, encoding='utf-8') as f:
                cur = f.read()
        if cur != content:
            issues.append(('鮮度', 0, f'{os.path.relpath(path)} が台帳と一致しません (make ledger DIRS=all で再生成すること)'))

    n_scope = 0
    for name in diagrams:
        res, w = check_diagram(os.path.join(os.path.dirname(md_path), name), ledger_ids, ref_re)
        if res is None:
            continue
        n_scope += 1
        issues += [(k, n, f'{name}:{n} {msg}') for k, n, msg in res]
        warnings += [(k, n, f'{name}:{n} {msg}') for k, n, msg in w]

    print(f'{shown}: 生成物 {len(outputs)} / 対象図 {n_scope} (台帳を使わない図 {len(diagrams) - n_scope} 本は対象外)')
    for w in warns:
        print(f'  info  [台帳] {w}')
    order = {'鮮度': 0, '直書き': 1, '未import': 2}
    for kind, n, msg in sorted(issues, key=lambda i: (order[i[0]], i[1], i[2])):
        print(f'  NG    [{kind}] {msg}')
    for kind, n, msg in warnings:
        print(f'  WARN  [{kind}] {msg}')
    summary = ', '.join(f'{k} {sum(1 for i in issues if i[0] == k)}' for k in order if any(i[0] == k for i in issues))
    print(f'  issues: {len(issues)}' + (f' ({summary})' if summary else '') + f' / warnings: {len(warnings)}')
    return 1 if issues else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
