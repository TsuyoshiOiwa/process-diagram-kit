#!/usr/bin/env python3
"""d2 出力 SVG の要素の重なり・フローの交差を検査する (レイアウト調整の補助ツール).

usage:
  python3 scripts/svgcheck.py SVG [SVG ...]
  python3 scripts/svgcheck.py out/works/xxx.svg --boxes
  python3 scripts/svgcheck.py out/works/xxx.svg --edges
  python3 scripts/svgcheck.py out/works/xxx.svg --align 顧客.ピザ注文,ピザ店.受付.注文受付 --align A.B,C.D:y
  python3 scripts/svgcheck.py out/works/xxx.svg --kinds E-T,E-E

検査項目:
  N-N  ノード同士の重なり (タスク・イベント・データオブジェクトなど. プール/レーンは除く)
  N-C  ノード / コンテナが親コンテナ (プール・レーン) からはみ出す
  E-N  フロー (接続) が両端以外のノードを横切る
  E-T  フローがラベル文字 (自分のラベル以外) を横切る
       (イベント・ゲートウェイはラベルが図形の上にあるため、上から入る/出る矢印も検出される)
  N-T  ラベル (フローのラベル・イベント等の外側ラベル) が他のノードに重なる
  T-T  ラベル同士の重なり
  E-E  フロー同士の交差
  E-O  フロー同士の重複 (同じ線上に重なって走る区間. 20px 以上)

オプション:
  --boxes          ノード・コンテナの座標を表示する (座標指定のときの目安に)
  --edges          フローの ID (両端) を表示する
  --align A,B[:x|y] 2 要素の中心 x (既定) または y が揃っているかを表示する (複数指定可)
  --kinds A,B,...  指定した検査項目だけを実行する
  --all            OK の行 (ALGN OK) も表示する

exit: 0 = 検査項目なし / 1 = 検査項目あり / 2 = エラー

出力例 (pizza-delivery.svg に --kinds E-T,E-E --align ... --all を指定した場合):
  out/examples/pizza-delivery.svg: ノード 30 / コンテナ 5 / フロー 36
    E-T  (顧客.ピザ注文 <-> ピザ店.受付.注文受付)[0] が ラベル「注文受付」(ピザ店.受付.注文受付) を横切る
    E-T  顧客.(待機 -> キャンセル受信)[0] が ラベル「キャンセル連絡受信」(顧客.キャンセル受信) を横切る
    E-E  (顧客.ピザ注文 <-> ピザ店.受付.注文受付)[0] × 顧客.(決済方法1 -> ネット決済)[0]
    ALGN  OK  ピザ店.受付.注文処理依頼 / ピザ店.調理.調理開始 (x): 552.0 vs 551.5
    issues: 3 (E-T 2, E-E 1)

仕組み・制約:
  - make build / scripts/render.sh の出力 SVG を直接読む. 要素の class 属性に base64 化された
    d2 の ID が入っている (フローは「(A -> B)」の形)
  - 文字幅は IPA ゴシックの字幅による概算 (和文 1em、英数字 0.3〜0.85em) のため、
    E-T / N-T / T-T は目安. 必ず PNG で目視確認すること
  - 角の丸み (ベジェ) は制御点を結んだ折れ線として扱う
  - タスクテンプレート内部の不可視要素 (*.marker / *.desc) と opacity:0 の要素は除外する
  - foreignObject 内の文字 (コードブロック等) と、transform による回転・拡大は未対応
"""
import base64
import html
import math
import re
import sys

NUM = r'-?\d+(?:\.\d+)?'
KINDS = ('N-N', 'N-C', 'E-N', 'E-T', 'N-T', 'T-T', 'E-E', 'E-O')
OVERLAP_MIN = 20.0  # E-O として報告する最小区間長 (px)
TAG_RE = re.compile(r'<(/?)([a-zA-Z][\w:-]*)((?:"[^"]*"|\'[^\']*\'|[^>"\'])*)>')


def num(attrs, key, default=0.0):
    m = re.search(r'(?<![\w-])' + re.escape(key) + r'="' + NUM + '"', attrs)
    return float(m.group(0).split('"')[1]) if m else default


def cls_list(attrs):
    m = re.search(r'class="([^"]*)"', attrs)
    return m.group(1).split() if m else []


def decode_id(b64):
    """class 属性の先頭トークン (base64 の d2 ID) を ID に戻す. base64 でなければそのまま返す."""
    t = b64.replace('-', '+').replace('_', '/')
    try:
        s = base64.b64decode(t + '=' * (-len(t) % 4)).decode('utf-8')
    except Exception:
        return b64
    return (s.replace('&gt;', '>').replace('&lt;', '<').replace('&quot;', '"')
             .replace('&#39;', "'").replace('&#34;', '"').replace('&amp;', '&'))


# ---------------------------------------------------------------- 文字幅・文字列
def char_w(c):
    o = ord(c)
    if o >= 0x2E80 or o == 0x00B7 or c in '・→←↑↓':
        return 1.0
    if c == ' ':
        return 0.34
    if c in 'ilj.,:;|!\'`':
        return 0.28
    if c in 'mw':
        return 0.85
    if c.isdigit():
        return 0.52
    if c.isupper():
        return 0.62
    if c.islower():
        return 0.54
    return 0.45


def text_w(txt, fs):
    return sum(char_w(c) for c in txt) * fs


def text_box(x, y, fs, txt, anchor):
    """SVG の <text> (x, y は baseline) から概算の囲み箱 (x0, y0, x1, y1) を作る."""
    w = text_w(txt, fs)
    if anchor == 'middle':
        x0 = x - w / 2
    elif anchor == 'end':
        x0 = x - w
    else:
        x0 = x
    return (x0, y - 0.9 * fs, x0 + w, y + 0.16 * fs)


# ---------------------------------------------------------------- パス (折れ線)
def path_points(d):
    """path の d 属性を点列に変換する (曲線は制御点・終点のみ)."""
    toks = re.findall(r'[MLHVCQSTZmlhvcqstz]|' + NUM, d)
    pts, i, cur, cmd = [], 0, (0.0, 0.0), None

    def n():
        nonlocal i
        v = float(toks[i])
        i += 1
        return v

    while i < len(toks):
        if toks[i].isalpha():
            cmd = toks[i]
            i += 1
            if cmd in 'Zz':
                continue
        if cmd is None:
            break
        rel = cmd.islower()
        c = cmd.upper()
        ox, oy = cur if rel else (0.0, 0.0)
        if c == 'M':
            cur = (ox + n(), oy + n())
            pts.append(cur)
            cmd = 'l' if rel else 'L'
        elif c == 'L':
            cur = (ox + n(), oy + n())
            pts.append(cur)
        elif c == 'H':
            cur = (ox + n(), cur[1])
            pts.append(cur)
        elif c == 'V':
            cur = (cur[0], oy + n())
            pts.append(cur)
        elif c in 'CS':
            if c == 'C':
                n(); n()
                n(); n()
            else:
                n(); n()
            # 曲線は終点だけ折れ線に加える (制御点は曲線から外れることがある)
            cur = (ox + n(), oy + n())
            pts.append(cur)
        elif c == 'Q':
            n(); n()
            cur = (ox + n(), oy + n())
            pts.append(cur)
        else:
            i += 1
    return pts


# ---------------------------------------------------------------- SVG の解析
def parse_svg(path):
    """出力 SVG を読み、トップレベルの <g> (d2 の 1 要素) ごとに図形・文字・パスを集める.

    座標はすべて絶対座標に直す (md ブロックの入れ子 <svg x y> と <g transform="translate(...)">。
    図形 (rect / image / path) は要素直下の <g class="shape"> 内にあるものだけを採る
    (md ブロック内の背景 rect 等は除外)。
    """
    s = open(path, encoding='utf-8').read()
    s = re.sub(r'base64,[A-Za-z0-9+/=]+', '', s)
    body = s[s.rfind('</style>') + 8:] if '</style>' in s else s
    groups = []
    stack = []  # {'kind': 'g'|'svg', 'g': group, 'in_shape': bool, 'owner': group, 'dx': , 'dy': }
    ox = oy = 0.0

    def top_group():
        return next((e['g'] for e in stack if e['kind'] == 'g'), None)

    def shape_owner():
        return next((e['owner'] for e in reversed(stack) if e['kind'] == 'g' and e['in_shape']), None)

    for m in TAG_RE.finditer(body):
        closing, name, attrs = m.group(1), m.group(2), m.group(3)
        selfclose = m.group(0).endswith('/>')
        if name == 'text':
            if closing:
                continue
            end = body.find('</text>', m.end())
            inner = body[m.end():end if end >= 0 else m.end()]
            fs_m = re.search(r'font-size:\s*([\d.]+)', attrs) or re.search(r'font-size="(' + NUM + ')"', attrs)
            fs = float(fs_m.group(1)) if fs_m else 16.0
            anchor = 'middle' if 'text-anchor:middle' in attrs else ('end' if 'text-anchor:end' in attrs else 'start')
            g = top_group()
            if g is None:
                continue
            x0, y0 = num(attrs, 'x') + ox, num(attrs, 'y') + oy
            # 複数行ラベルは <tspan x dy> の行ごとに分ける (dy は前行からの相対値)
            spans = re.findall(r'<tspan\b([^>]*)>(.*?)</tspan>', inner, re.S)
            if spans:
                dy = 0.0
                for sattrs, scontent in spans:
                    dy += num(sattrs, 'dy')
                    g['texts'].append((num(sattrs, 'x', x0 - ox) + ox, y0 + dy, fs,
                                       html.unescape(re.sub(r'<[^>]+>', '', scontent)), anchor))
            else:
                content = html.unescape(re.sub(r'<[^>]+>', '', inner))
                g['texts'].append((x0, y0, fs, content, anchor))
            continue
        if name in ('rect', 'image', 'path', 'circle', 'polygon'):
            # フローのパス (class="connection") は要素の直下にある. 図形は <g class="shape"> の内側
            is_conn = name == 'path' and 'connection' in cls_list(attrs)
            g = top_group() if is_conn else shape_owner()
            if g is None:
                continue
            if name == 'image':
                w, h = num(attrs, 'width'), num(attrs, 'height')
                if w > 0:
                    g['images'].append((num(attrs, 'x') + ox, num(attrs, 'y') + oy, w, h))
            elif name == 'rect':
                w, h = num(attrs, 'width'), num(attrs, 'height')
                if w > 0 and h > 1.5:
                    g['rects'].append((num(attrs, 'x') + ox, num(attrs, 'y') + oy, w, h))
            elif name == 'path':
                d = re.search(r'\bd="([^"]+)"', attrs)
                if d:
                    pts = path_points(d.group(1))
                    if pts:
                        key = 'paths' if 'connection' in cls_list(attrs) else 'shape_paths'
                        g[key].append([(x + ox, y + oy) for x, y in pts])
            else:
                if name == 'circle':
                    cx, cy, r = num(attrs, 'cx') + ox, num(attrs, 'cy') + oy, num(attrs, 'r')
                    xs, ys = [cx - r, cx + r], [cy - r, cy + r]
                else:
                    pm = re.search(r'points="([^"]+)"', attrs)
                    raw = re.findall(NUM, pm.group(1)) if pm else []
                    xs = [float(raw[i]) + ox for i in range(0, len(raw) - 1, 2)]
                    ys = [float(raw[i + 1]) + oy for i in range(0, len(raw) - 1, 2)]
                if xs and ys:
                    g['rects'].append((min(xs), min(ys), max(xs) - min(xs), max(ys) - min(ys)))
            continue
        if name == 'svg':
            if closing:
                if stack and stack[-1]['kind'] == 'svg':
                    ox -= stack[-1]['dx']
                    oy -= stack[-1]['dy']
                    stack.pop()
            elif not selfclose:
                dx, dy = num(attrs, 'x'), num(attrs, 'y')
                ox += dx
                oy += dy
                stack.append({'kind': 'svg', 'dx': dx, 'dy': dy})
            continue
        if name != 'g':
            continue
        if closing:
            if stack and stack[-1]['kind'] == 'g':
                e = stack.pop()
                ox -= e['dx']
                oy -= e['dy']
                groups.append(e['g'])
            continue
        if selfclose:
            continue
        cls = cls_list(attrs)
        style = re.search(r'style=[\'"]([^\'"]*)[\'"]', attrs)
        style = style.group(1).replace(' ', '') if style else ''
        tr = re.search(r'transform=[\'"]translate\(([-\d.]+)[ ,]+([-\d.]+)\)', attrs)
        dx, dy = (float(tr.group(1)), float(tr.group(2))) if tr else (0.0, 0.0)
        ox += dx
        oy += dy
        g = {'id': decode_id(cls[0]) if cls else '', 'classes': cls[1:],
             'depth': sum(1 for e in stack if e['kind'] == 'g'), 'texts': [], 'rects': [], 'images': [],
             'paths': [], 'shape_paths': [], 'opacity0': 'opacity:0' in style}
        parent = top_group()
        stack.append({'kind': 'g', 'g': g, 'in_shape': 'shape' in cls and parent is not None,
                      'owner': parent, 'dx': dx, 'dy': dy})
    return [g for g in groups if g['depth'] == 0]


def box_of(g):
    """要素の囲み箱 (x0, y0, x1, y1). 画像 → 矩形 → 図形パス → 文字 の順で使う."""
    if g['images']:
        x, y, w, h = g['images'][0]
        return (x, y, x + w, y + h)
    if g['rects']:
        x, y, w, h = max(g['rects'], key=lambda r: r[2] * r[3])
        return (x, y, x + w, y + h)
    pts = [p for pl in g['shape_paths'] for p in pl]
    if pts:
        xs = [p[0] for p in pts]; ys = [p[1] for p in pts]
        return (min(xs), min(ys), max(xs), max(ys))
    boxes = [text_box(*t) for t in g['texts'] if t[3].strip('\u200b').strip()]
    if boxes:
        return (min(b[0] for b in boxes), min(b[1] for b in boxes), max(b[2] for b in boxes), max(b[3] for b in boxes))
    return None


def blank(t):
    return not t[3].strip('\u200b').strip()


def load(path):
    """トップレベルの要素を ノード / コンテナ / フロー に分ける."""
    nodes, containers, edges = {}, {}, {}
    for g in parse_svg(path):
        i = g['id']
        if not i or i == 'title':
            continue
        if g['paths']:
            edges[i] = g
        elif i.endswith('.marker') or i.endswith('.desc') or g['opacity0']:
            continue
        elif g['images'] or g['rects'] or g['shape_paths'] or any(not blank(t) for t in g['texts']):
            nodes[i] = g
    for i in list(nodes):
        if not nodes[i]['images'] and any(j.startswith(i + '.') for j in nodes):
            containers[i] = nodes.pop(i)
    return nodes, containers, edges


EDGE_RE = re.compile(r'^(?:(.*?)\.)?\((.+?) (->|<->|--) (.+?)\)(?:\[\d+\])?$')


def edge_parts(eid):
    """フロー ID「pre.(A -> B)[n]」を (始点 ID, 接続子, 終点 ID) に分ける. 解析できなければ None."""
    m = EDGE_RE.match(eid)
    if not m:
        return None
    pre, a, op, b = m.groups()
    return (pre + '.' + a if pre else a), op, (pre + '.' + b if pre else b)


def edge_ends(eid):
    p = edge_parts(eid)
    return (p[0], p[2]) if p else (None, None)


def parent_of(i):
    return i.rsplit('.', 1)[0] if '.' in i else None


# ---------------------------------------------------------------- 幾何
def overlap_1d(a0, a1, b0, b1):
    return min(a1, b1) - max(a0, b0)


def boxes_overlap(a, b, margin=0.0):
    return overlap_1d(a[0], a[2], b[0], b[2]) > margin and overlap_1d(a[1], a[3], b[1], b[3]) > margin


def contains(outer, inner):
    return (inner[0] >= outer[0] and inner[1] >= outer[1]
            and inner[2] <= outer[2] and inner[3] <= outer[3])


def seg_box(pts, box, inset=1.0):
    """折れ線が箱 (内側へ inset だけ縮めたもの) の内部を通るか."""
    x0, y0, x1, y1 = box[0] + inset, box[1] + inset, box[2] - inset, box[3] - inset
    if x1 <= x0 or y1 <= y0:
        return False
    for (ax, ay), (bx, by) in zip(pts, pts[1:]):
        if max(ax, bx) < x0 or min(ax, bx) > x1 or max(ay, by) < y0 or min(ay, by) > y1:
            continue
        n = max(2, int(math.hypot(bx - ax, by - ay) / 2) + 1)
        for k in range(n + 1):
            t = k / n
            if x0 < ax + (bx - ax) * t < x1 and y0 < ay + (by - ay) * t < y1:
                return True
    return False


def seg_intersect(p1, p2, p3, p4):
    def cross(o, a, b):
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])
    d1, d2, d3, d4 = cross(p3, p4, p1), cross(p3, p4, p2), cross(p1, p2, p3), cross(p1, p2, p4)
    return d1 != 0 and d2 != 0 and d3 != 0 and d4 != 0 and (d1 > 0) != (d2 > 0) and (d3 > 0) != (d4 > 0)


def seg_overlap_len(p1, p2, p3, p4):
    """平行な 2 線分が同じ直線上で重なる長さ (平行でなければ 0)."""
    if abs(p1[1] - p2[1]) < 1 and abs(p3[1] - p4[1]) < 1 and abs(p1[1] - p3[1]) < 1:  # 水平
        return max(0.0, overlap_1d(min(p1[0], p2[0]), max(p1[0], p2[0]), min(p3[0], p4[0]), max(p3[0], p4[0])))
    if abs(p1[0] - p2[0]) < 1 and abs(p3[0] - p4[0]) < 1 and abs(p1[0] - p3[0]) < 1:  # 垂直
        return max(0.0, overlap_1d(min(p1[1], p2[1]), max(p1[1], p2[1]), min(p3[1], p4[1]), max(p3[1], p4[1])))
    return 0.0


# ---------------------------------------------------------------- 検査
def check(path, kinds, aligns):
    nodes, containers, edges = load(path)
    boxes = {i: b for i, b in ((i, box_of(g)) for i, g in list(nodes.items()) + list(containers.items())) if b is not None}
    issues = []

    def add(kind, msg):
        if kind in kinds:
            issues.append((kind, msg))

    # ラベル: (owner, box, text). タスク内の文字 (矩形に含まれる) は除外し、外側にある文字だけを対象にする
    labels = []
    for i, g in list(nodes.items()) + list(containers.items()):
        own = boxes.get(i)
        for t in g['texts']:
            if blank(t):
                continue
            tb = text_box(*t)
            if i in nodes and own and not g['images'] and contains(own, tb):
                continue  # タスク等の矩形内に収まった文字 (E-N で検出される)
            labels.append((i, tb, t[3]))
    for e, g in edges.items():
        for t in g['texts']:
            if not blank(t):
                labels.append((e, text_box(*t), t[3]))

    if 'N-N' in kinds:
        ids = sorted(i for i in nodes if i in boxes)
        for a_i, a in enumerate(ids):
            for b in ids[a_i + 1:]:
                if a.startswith(b + '.') or b.startswith(a + '.'):
                    continue
                if boxes_overlap(boxes[a], boxes[b], 1.0):
                    add('N-N', '%s × %s' % (a, b))
    if 'N-C' in kinds:
        for i in sorted(i for i in list(nodes) + list(containers) if i in boxes):
            p = parent_of(i)
            while p and p not in containers:
                p = parent_of(p)
            if p and not contains(boxes[p], boxes[i]):
                add('N-C', '%s が %s からはみ出す' % (i, p))
    if 'N-T' in kinds:
        for owner, tb, txt in labels:
            for n in nodes:
                if n not in boxes or n == owner or n.startswith(owner + '.') or owner.startswith(n + '.'):
                    continue
                if boxes_overlap(tb, boxes[n], 2.0):
                    add('N-T', 'ラベル「%s」(%s) が %s に重なる' % (txt, owner, n))
    if 'T-T' in kinds:
        for a_i, (oa, ba, ta) in enumerate(labels):
            for ob, bb, tb_ in labels[a_i + 1:]:
                if oa != ob and boxes_overlap(ba, bb, 2.0):
                    add('T-T', '「%s」(%s) × 「%s」(%s)' % (ta, oa, tb_, ob))
    segs = {e: [list(zip(pl, pl[1:])) for pl in edges[e]['paths']] for e in edges}
    if 'E-N' in kinds or 'E-T' in kinds:
        for e, g in edges.items():
            ends = set(x for x in edge_ends(e) if x)
            for pl in g['paths']:
                for n in nodes:
                    if n not in boxes or n in ends:
                        continue
                    if seg_box(pl, boxes[n]):
                        add('E-N', '%s が %s を横切る' % (e, n))
                for owner, tb, txt in labels:
                    if owner == e:
                        continue
                    if seg_box(pl, tb, 0.5):
                        add('E-T', '%s が ラベル「%s」(%s) を横切る' % (e, txt, owner))
    if 'E-E' in kinds or 'E-O' in kinds:
        eids = sorted(edges)
        for a_i, a in enumerate(eids):
            for b in eids[a_i + 1:]:
                shared = {x for x in edge_ends(a) if x} & {x for x in edge_ends(b) if x}
                ov = 0.0
                for la in segs[a]:
                    for lb in segs[b]:
                        for p1, p2 in la:
                            for p3, p4 in lb:
                                if 'E-E' in kinds and seg_intersect(p1, p2, p3, p4):
                                    mx, my = (p1[0] + p2[0] + p3[0] + p4[0]) / 4, (p1[1] + p2[1] + p3[1] + p4[1]) / 4
                                    near_shared = shared and any(s in boxes and seg_box([(mx, my), (mx + 0.01, my)], boxes[s], -14) for s in shared)
                                    if not near_shared:
                                        add('E-E', '%s × %s' % (a, b))
                                ov = max(ov, seg_overlap_len(p1, p2, p3, p4))
                if 'E-O' in kinds and ov >= OVERLAP_MIN:
                    add('E-O', '%s と %s が %.0fpx 重複' % (a, b, ov))
    for a, b, ax in aligns:
        if a in boxes and b in boxes:
            ba, bb = boxes[a], boxes[b]
            ca = (ba[0] + ba[2]) / 2 if ax == 'x' else (ba[1] + ba[3]) / 2
            cb = (bb[0] + bb[2]) / 2 if ax == 'x' else (bb[1] + bb[3]) / 2
            issues.append(('ALGN', '%s %s / %s (%s): %.1f vs %.1f' % ('OK ' if abs(ca - cb) <= 1.0 else 'NG ', a, b, ax, ca, cb)))
        else:
            issues.append(('ALGN', 'NG %s / %s: 要素が見つからない' % (a, b)))
    issues = list(dict.fromkeys(issues))  # 同じ組の重複報告を 1 つにまとめる
    return nodes, containers, edges, boxes, issues


KIND_ORDER = {k: i for i, k in enumerate(KINDS + ('ALGN',))}


def main(argv):
    files, kinds, aligns = [], set(KINDS), []
    show_boxes = show_edges = show_all = False
    it = iter(argv)
    for a in it:
        if a == '--boxes':
            show_boxes = True
        elif a == '--edges':
            show_edges = True
        elif a == '--all':
            show_all = True
        elif a == '--kinds':
            kinds = set(next(it).split(','))
        elif a == '--align':
            spec = next(it)
            ax = 'x'
            if spec.rsplit(',', 1)[-1].endswith(':y'):
                ax, spec = 'y', spec[:-2]
            pair = spec.split(',')
            if len(pair) != 2:
                print('invalid --align: %s (expected A,B[:x|y])' % a, file=sys.stderr)
                return 2
            aligns.append((pair[0], pair[1], ax))
        elif a in ('-h', '--help'):
            print(__doc__)
            return 0
        elif a.startswith('-'):
            print('unknown option: %s' % a, file=sys.stderr)
            return 2
        else:
            files.append(a)
    if not files:
        print(__doc__, file=sys.stderr)
        return 2
    unknown = kinds - set(KINDS)
    if unknown:
        print('unknown kinds: %s (available: %s)' % (','.join(sorted(unknown)), ','.join(KINDS)), file=sys.stderr)
        return 2
    status = 0
    for path in files:
        try:
            nodes, containers, edges, boxes, issues = check(path, kinds, aligns)
        except Exception as e:  # noqa: BLE001 - ツールなので概算で握りつぶさず異常を伝える
            print('ERROR %s: %r' % (path, e), file=sys.stderr)
            status = 2
            continue
        print('%s: ノード %d / コンテナ %d / フロー %d' % (path, len(nodes), len(containers), len(edges)))
        if show_boxes:
            for i in sorted(i for i in containers if i in boxes):
                b = boxes[i]
                print('  CONT %-36s x=%.0f y=%.0f w=%.0f h=%.0f' % (i, b[0], b[1], b[2] - b[0], b[3] - b[1]))
            for i in sorted(i for i in nodes if i in boxes):
                b = boxes[i]
                print('  NODE %-36s x=%.0f y=%.0f w=%.0f h=%.0f  cx=%.1f cy=%.1f' % (i, b[0], b[1], b[2] - b[0], b[3] - b[1], (b[0] + b[2]) / 2, (b[1] + b[3]) / 2))
        if show_edges:
            for e in sorted(edges):
                parts = edge_parts(e) or ('?', '?', '?')
                print('  EDGE %s %s %s   [%s]' % (parts[0], parts[1], parts[2], e))
        real = [i for i in issues if i[0] != 'ALGN']
        for kind, msg in sorted(issues, key=lambda i: (KIND_ORDER.get(i[0], 99), i[1])):
            if kind == 'ALGN' and not show_all and msg.startswith('OK '):
                continue
            print('  %s  %s' % (kind, msg))
        summary = ', '.join('%s %d' % (k, sum(1 for i in real if i[0] == k)) for k in KINDS if any(i[0] == k for i in real))
        print('  issues: %d%s' % (len(real), ' (' + summary + ')' if summary else ''))
        if real or any(i[0] == 'ALGN' and i[1].startswith('NG') for i in issues):
            status = status or 1
    return status


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
