#!/usr/bin/env python3
"""d2 ファイルのノード座標 (top/left) を一括設定・削除する.

usage:
  python3 scripts/d2setpos.py FILE NODE.top=N NODE.left=M ...
  python3 scripts/d2setpos.py FILE --unset NODE.top ...

- 既存の '<node>.top: N' (またはブロック内の 'top: N') 行は値だけ置換しインデントを維持する
- 該当行が無い場合は宣言行と同じ深さのノード定義行・プロパティ行 (エッジ行を除く) の末尾直後に挿入する
  - 末尾がブロック開始 ('X: {') で、ブロックの先頭に spread ('...@import') があれば、
    spread とその直後に続くプロパティ行の後ろに、spread 行と同じインデントでブロック内に挿入する
    (spread より前に書いたプロパティは spread で上書きされるため、必ず後ろに置く)
  - 末尾がブロック開始 ('X: {') で spread が無ければ、閉じ '}' の直後に宣言行のインデントで挿入する
  - 末尾が複数行文字列ブロック開始 ('X: |md' 等) なら閉じ '|' の直後に宣言行のインデントで挿入する
- top / left はペア必須 (片方のみ指定し他方がファイル上にも無い場合は書き込まず exit 1)
- --unset で片方だけ残りもう片方が消えた場合は標準エラーに警告を出す
- 編集後は make fmt / make check で整形・検証すること
"""
import re
import sys


EDGE_RE = re.compile(r'^[^:#]*(?:<->|->|<-|--)')
ML_START_RE = re.compile(r':\s*(\|+)[A-Za-z0-9_-]*\s*$')
SPREAD_RE = re.compile(r'^\s*\.\.\.@\S+')                    # ブロック内の spread import (...@path)
PROP_LINE_RE = re.compile(r'^(\s*)([\w.\-]+):\s*[^{}\[\]#]*$')  # ブロックを開かない 1 行のプロパティ
NODE_PROPS = ('top', 'left', 'direction', 'width', 'height')  # spread の直後に並べるノード自身のプロパティ


def parse_assign(arg, unset):
    """'NODE.top=N' / (--unset 時は 'NODE.top') を (node, prop, value) に分解する."""
    m = re.fullmatch(r'([\w\-]+)\.(top|left)(?:=(-?\d+))?', arg)
    if not m or (m.group(3) is None and not unset):
        return None
    return m.group(1), m.group(2), (int(m.group(3)) if m.group(3) is not None else None)


def brace_delta(line):
    """コメント・引用符外の '{' と '}' の差分を返す."""
    delta = 0
    in_quote = None
    escaped = False
    for ch in line:
        if escaped:
            escaped = False
            continue
        if in_quote:
            if ch == '\\':
                escaped = True
            elif ch == in_quote:
                in_quote = None
            continue
        if ch == '#':
            break
        if ch in ('"', "'"):
            in_quote = ch
        elif ch == '{':
            delta += 1
        elif ch == '}':
            delta -= 1
    return delta


def analyze_lines(lines):
    """各行のブレース深さ・複数行文字列ブロック情報を解析する."""
    n = len(lines)
    depth_before = [0] * n
    depth_after = [0] * n
    in_ml = [False] * n
    ml_close = [None] * n

    depth = 0
    ml_delim = None
    ml_start_idx = None

    for i, line in enumerate(lines):
        if line is None:
            depth_before[i] = depth
            depth_after[i] = depth
            continue

        if ml_delim is not None:
            in_ml[i] = True
            depth_before[i] = depth
            depth_after[i] = depth
            if line.strip() == ml_delim:
                ml_close[ml_start_idx] = i
                ml_delim = None
                ml_start_idx = None
            continue

        depth_before[i] = depth
        m_ml = ML_START_RE.search(line)
        if m_ml:
            depth_after[i] = depth
            ml_delim = m_ml.group(1)
            ml_start_idx = i
            continue

        depth = max(0, depth + brace_delta(line))
        depth_after[i] = depth

    return depth_before, depth_after, in_ml, ml_close


def is_edge(line):
    """エッジ行 ('A -> B' 等) かどうかを判定する."""
    return EDGE_RE.match(line) is not None


def find_block_close(lines, depth_before, depth_after, in_ml, start_idx):
    """ブロック開始行 start_idx に対応する閉じ '}' 行のインデックスを返す."""
    target = depth_before[start_idx]
    for j in range(start_idx + 1, len(lines)):
        if lines[j] is None or in_ml[j]:
            continue
        if depth_after[j] <= target:
            return j
    return None


def find_node_scope(lines, depth_before, in_ml, node):
    """ノードの宣言行を探し (decl_idx, scope_depth, decl_indent) を返す. 無ければ None."""
    esc = re.escape(node)
    decl_pat = re.compile(rf'^(\s*){esc}:')
    for i, line in enumerate(lines):
        if line is None or in_ml[i]:
            continue
        m = decl_pat.match(line)
        if m:
            return i, depth_before[i], m.group(1)

    # フォールバック: 'X:' が無く 'X.prop:' のみの場合
    prop_pat = re.compile(rf'^(\s*){esc}\.')
    for i, line in enumerate(lines):
        if line is None or in_ml[i] or is_edge(line):
            continue
        m = prop_pat.match(line)
        if m:
            return i, depth_before[i], m.group(1)
    return None


def find_prop_line(lines, depth_before, depth_after, in_ml, node, prop, scope_depth):
    """ノードの既存 prop 行を探し (index, indent, is_inner) を返す. 無ければ None."""
    esc = re.escape(node)
    outer_pat = re.compile(rf'^(\s*){esc}\.{prop}:\s*(-?\d+)\s*$')
    for i, line in enumerate(lines):
        if line is None or in_ml[i]:
            continue
        if depth_before[i] == scope_depth:
            m = outer_pat.match(line)
            if m:
                return i, m.group(1), False

    # ブロック形式 'node: { ... }' 内の直接の子 'top: N' / 'left: M' も探索
    block_start_pat = re.compile(rf'^\s*{esc}:')
    inner_pat = re.compile(rf'^(\s*){prop}:\s*(-?\d+)\s*$')
    for i, line in enumerate(lines):
        if line is None or in_ml[i]:
            continue
        if depth_before[i] == scope_depth and depth_after[i] > scope_depth and block_start_pat.match(line):
            close_idx = find_block_close(lines, depth_before, depth_after, in_ml, i)
            end = close_idx if close_idx is not None else len(lines)
            for j in range(i + 1, end):
                if lines[j] is None or in_ml[j]:
                    continue
                if depth_before[j] == scope_depth + 1:
                    m = inner_pat.match(lines[j])
                    if m:
                        return j, m.group(1), True
    return None


def find_spread_end(lines, depth_before, in_ml, start_idx):
    """ブロック開始行 start_idx の直下にある spread を探し、挿入の基準にする行番号を返す. 無ければ None.

    基準は spread 行、または spread に続くノード自身のプロパティ行 (top / left / direction 等) の末尾にする
    (挿入を繰り返すと top / left が並ぶ)。子要素の定義はプロパティと形が同じため、基準には含めない。
    """
    inner_depth = depth_before[start_idx] + 1
    last = None
    for j in range(start_idx + 1, len(lines)):
        if lines[j] is None or in_ml[j]:
            continue
        if depth_before[j] < inner_depth:
            break  # ブロックが閉じた
        if depth_before[j] > inner_depth or is_edge(lines[j]):
            continue  # 入れ子のブロックの中
        if last is None:
            if SPREAD_RE.match(lines[j]):
                last = j
            continue
        m = PROP_LINE_RE.match(lines[j])
        if not m or m.group(2) not in NODE_PROPS:
            break
        last = j
    return last


def find_insert_pos(lines, depth_before, depth_after, in_ml, ml_close, node, scope_depth, decl_indent):
    """挿入位置 (insert_idx, indent, is_inner) を返す. is_inner はブロック内のプロパティ ('top: N') として挿入するか."""
    esc = re.escape(node)
    cand_pat = re.compile(rf'^(\s*){esc}(:|\.)')
    anchor = None
    for i, line in enumerate(lines):
        if line is None or in_ml[i]:
            continue
        if depth_before[i] == scope_depth and cand_pat.match(line) and not is_edge(line):
            anchor = i

    if anchor is None:
        return None

    # 候補末尾がブロック開始 ('X: {') なら閉じ '}' の直後に宣言行と同じインデントで挿入
    if depth_after[anchor] > depth_before[anchor]:
        # ブロックの先頭に spread (...@import) があれば、その後ろ (に続くプロパティ行の末尾) に
        # ブロック内のプロパティとして挿入する。spread より前に書いたプロパティは上書きされるため
        spread_end = find_spread_end(lines, depth_before, in_ml, anchor)
        if spread_end is not None:
            indent = re.match(r'^(\s*)', lines[spread_end]).group(1)
            return spread_end + 1, indent, True
        close_idx = find_block_close(lines, depth_before, depth_after, in_ml, anchor)
        if close_idx is not None:
            return close_idx + 1, decl_indent, False
        return len(lines), decl_indent, False

    # 候補末尾が複数行文字列ブロック開始 ('X: |md' 等) なら閉じ '|' の直後に宣言行と同じインデントで挿入
    if ml_close[anchor] is not None:
        return ml_close[anchor] + 1, decl_indent, False

    indent = re.match(r'^(\s*)', lines[anchor]).group(1)
    return anchor + 1, indent, False


def main(argv):
    if len(argv) < 3:
        print(__doc__, file=sys.stderr)
        return 1

    path = argv[1]
    unset = False
    sets = []
    for a in argv[2:]:
        if a == '--unset':
            unset = True
            continue
        parsed = parse_assign(a, unset)
        if parsed is None:
            print(f'invalid arg: {a} (expected NODE.top=N / NODE.left=M)', file=sys.stderr)
            return 1
        sets.append(parsed)

    with open(path, encoding='utf-8') as f:
        lines = f.read().splitlines()

    # 事前検証 (設定時: ノード存在確認と top/left ペア確認)
    if not unset:
        depth_before, depth_after, in_ml, _ = analyze_lines(lines)
        cli_props = {}
        for node, prop, _ in sets:
            cli_props.setdefault(node, set()).add(prop)

        for node, props in cli_props.items():
            scope = find_node_scope(lines, depth_before, in_ml, node)
            if scope is None:
                print(f'node not found: {node}', file=sys.stderr)
                return 1
            _, scope_depth, _ = scope
            for req in ('top', 'left'):
                if req not in props:
                    existing = find_prop_line(lines, depth_before, depth_after, in_ml, node, req, scope_depth)
                    if existing is None:
                        print(
                            f'error: {node} requires both top and left '
                            f'(missing {req}; specify {node}.{req}=N together)',
                            file=sys.stderr,
                        )
                        return 1

    for node, prop, val in sets:
        depth_before, depth_after, in_ml, ml_close = analyze_lines(lines)
        scope = find_node_scope(lines, depth_before, in_ml, node)
        if scope is None:
            if unset:
                print(f'not found: {node}.{prop}')
                continue
            print(f'node not found: {node}', file=sys.stderr)
            return 1
        _, scope_depth, decl_indent = scope

        found = find_prop_line(lines, depth_before, depth_after, in_ml, node, prop, scope_depth)
        if found is not None:
            idx, indent, is_inner = found
            if unset:
                lines[idx] = None
                print(f'unset {node}.{prop}')
            else:
                if is_inner:
                    lines[idx] = f'{indent}{prop}: {val}'
                else:
                    lines[idx] = f'{indent}{node}.{prop}: {val}'
                print(f'set   {node}.{prop}: {val}')
            continue

        if unset:
            print(f'not found: {node}.{prop}')
            continue

        pos = find_insert_pos(lines, depth_before, depth_after, in_ml, ml_close, node, scope_depth, decl_indent)
        if pos is None:
            print(f'node not found: {node}', file=sys.stderr)
            return 1
        insert_idx, indent, is_inner = pos
        if is_inner:
            lines.insert(insert_idx, f'{indent}{prop}: {val}')
        else:
            lines.insert(insert_idx, f'{indent}{node}.{prop}: {val}')
        print(f'insert {node}.{prop}: {val}')

    lines = [l for l in lines if l is not None]

    # --unset 後の片残り警告
    if unset:
        depth_before, depth_after, in_ml, _ = analyze_lines(lines)
        seen_nodes = []
        for node, _, _ in sets:
            if node not in seen_nodes:
                seen_nodes.append(node)
        for node in seen_nodes:
            scope = find_node_scope(lines, depth_before, in_ml, node)
            if scope is None:
                continue
            _, scope_depth, _ = scope
            has_top = find_prop_line(lines, depth_before, depth_after, in_ml, node, 'top', scope_depth) is not None
            has_left = find_prop_line(lines, depth_before, depth_after, in_ml, node, 'left', scope_depth) is not None
            if has_top != has_left:
                rem = 'top' if has_top else 'left'
                miss = 'left' if has_top else 'top'
                print(
                    f'warning: {node}.{rem} remains alone without {node}.{miss} '
                    f'(d2 requires top and left together)',
                    file=sys.stderr,
                )

    with open(path, 'w', encoding='utf-8') as f:
        f.write('\n'.join(lines) + '\n')
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
