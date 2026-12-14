#!/usr/bin/env python3
"""台帳 (component-list.md) の要素がどの図で使われているかを一覧化する (利用状況レポート).

usage:
  python3 scripts/ledgerusage.py examples/component-list.md              # 全要素の使用図を Markdown の表で出す
  python3 scripts/ledgerusage.py examples/component-list.md --unused    # どの図にも使われていない要素だけ
  python3 scripts/ledgerusage.py examples/component-list.md --id TSK-003004 [--id ...]  # 指定した要素だけ
  python3 scripts/ledgerusage.py examples/component-list.md --all       # 台帳を import していない図の参照も出す

用途:
  - 要素の削除・廃止の前に影響範囲 (どの図が使っているか) を確認する
  - どこにも使われていない要素 (デッドな要素) を洗い出す
  - 台帳には書かず、必要なときに生成して見る (台帳に使用図を書くと手動更新のズレが戻るため)

対象:
  - 台帳と同じディレクトリにある *.d2 のうち、component-list を import している図
    (--all を指定したときはそれ以外の図も走査し、「参照のみ」として表示する。
    台帳と同じ ID 系を別の意味で使う図があるため、既定では対象外にしている)

表示:
  「*」       title として使っている (titles からの import)
  「(別要素)」 台帳の要素と同じ ID で別のクラスを定義している (ledgercheck.py の警告と同じ)
  「(参照のみ)」 台帳を import していない図で ID が現れている (--all のとき)

exit: 0 = 正常終了 / 2 = エラー (利用状況そのものに対する成否はない)
"""
import argparse
import os
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ledgercheck  # noqa: E402
import ledgergen  # noqa: E402


def collect(rows, ledger_dir, include_all=False):
    """要素ごとの使用状況 {ID: [(図名, 表示名, 並び順)]} と対象図数を返す."""
    ledger_ids, ref_re = ledgercheck.build_refs(rows)
    usage = {r['id']: [] for r in rows}
    n_scope = 0
    for name, lines in ledgercheck.load_diagrams(ledger_dir).items():
        res = ledgercheck.scan_diagram(lines, ledger_ids, ref_re)
        if not res['scope']:
            if include_all:
                for base in sorted(set(ref_re.findall('\n'.join(l for l in lines if not ledgercheck.is_comment(l))))):
                    if base in usage:
                        usage[base].append((name[:-3], f'{name[:-3]} (参照のみ)', 3))
            continue
        n_scope += 1
        for base, n in sorted(res['imported'].items(), key=lambda kv: kv[1]):
            usage[base].append((name[:-3], name[:-3], 0))
        for base, n in sorted(res['title_ids'].items(), key=lambda kv: kv[1]):
            usage[base].append((name[:-3], f'{name[:-3]} *', 1))
        for base in sorted(res['local_class']):
            usage[base].append((name[:-3], f'{name[:-3]} (別要素)', 2))
    for v in usage.values():
        v.sort()
        # 同じ図で複数回出た分は 1 つにまとめる (並び順の小さい表示を優先)
        seen, uniq = set(), []
        for item in v:
            if item[0] not in seen:
                seen.add(item[0])
                uniq.append(item)
        v[:] = uniq
    return usage, n_scope


def main(argv):
    ap = argparse.ArgumentParser(prog='ledgerusage.py',
                                 description='台帳 (component-list.md) の要素がどの図で使われているかを一覧化する')
    ap.add_argument('ledger', help='台帳 (component-list.md) のパス')
    ap.add_argument('--id', action='append', default=[], metavar='ID', help='この要素だけを出す (複数指定可)')
    ap.add_argument('--unused', action='store_true', help='どの図にも使われていない要素だけを出す')
    ap.add_argument('--all', action='store_true', help='台帳を import していない図の参照も出す')
    a = ap.parse_args(argv)

    md_path = os.path.abspath(a.ledger)
    try:
        with open(md_path, encoding='utf-8') as f:
            rows = ledgergen.parse_ledger(f.read(), os.path.relpath(md_path))
        usage, n_scope = collect(rows, os.path.dirname(md_path), a.all)
    except (ledgergen.LedgerError, OSError) as e:
        print(f'error: {e}', file=sys.stderr)
        return 2
    unknown = [i for i in a.id if i not in usage]
    if unknown:
        print(f'error: 台帳にない ID です: {", ".join(unknown)}', file=sys.stderr)
        return 2

    shown = os.path.relpath(md_path)
    print(f'# 要素の利用状況 ({shown})')
    print()
    print(f'対象図 {n_scope} 本 (台帳を import している図)。'
          '「*」は title として使用、「(別要素)」は同じ ID で別のクラスを定義'
          + ('、「(参照のみ)」は台帳を import していない図での参照' if a.all else '') + '。')
    print()
    print('| ID | 種別 | 名前 | 使用図数 | 使用図 |')
    print('|---|---|---|---|---|')
    n_rows = 0
    for r in rows:
        uses = usage[r['id']]
        if a.id and r['id'] not in a.id:
            continue
        if a.unused and uses:
            continue
        print(f'| {r["id"]} | {r["kind"]} | {r["name"]} | {len(uses)} | {", ".join(u[1] for u in uses)} |')
        n_rows += 1
    unused = [r['id'] for r in rows if not usage[r['id']]]
    used_n = len(rows) - len(unused)
    print()
    print(f'使用されている要素 / 台帳の要素: {used_n} / {len(rows)}')
    print(f'未使用 ({len(unused)} 件): {", ".join(unused) if unused else "(なし)"}')
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
