"""Иконки макетов (scratchpad lib.py P) → Kotlin: SVG-элементы в один path d."""
import re, sys, math, importlib.util
spec = importlib.util.spec_from_file_location('lib', sys.argv[1]); lib = importlib.util.module_from_spec(spec); spec.loader.exec_module(lib)

def attrs(s): return dict(re.findall(r'([\w-]+)="([^"]*)"', s))
def f(x): return ('%.3f' % x).rstrip('0').rstrip('.')
def rect(a):
    x, y, w, h = (float(a[k]) for k in ('x', 'y', 'width', 'height')); r = float(a.get('rx', 0))
    if 'transform' in a:
        ang, cx, cy = map(float, re.findall(r'[-\d.]+', a['transform']))
        t = math.radians(ang)
        def rot(px, py): return (cx + (px - cx) * math.cos(t) - (py - cy) * math.sin(t), cy + (px - cx) * math.sin(t) + (py - cy) * math.cos(t))
        pts = [rot(x + r, y), rot(x + w - r, y), rot(x + w, y + r), rot(x + w, y + h - r), rot(x + w - r, y + h), rot(x + r, y + h), rot(x, y + h - r), rot(x, y + r)]
        return 'M' + ' L'.join(f'{f(p[0])} {f(p[1])}' for p in pts) + 'Z'
    if r == 0: return f'M{f(x)} {f(y)}h{f(w)}v{f(h)}h{f(-w)}Z'
    return (f'M{f(x+r)} {f(y)}h{f(w-2*r)}a{f(r)} {f(r)} 0 0 1 {f(r)} {f(r)}v{f(h-2*r)}a{f(r)} {f(r)} 0 0 1 {f(-r)} {f(r)}'
            f'h{f(-(w-2*r))}a{f(r)} {f(r)} 0 0 1 {f(-r)} {f(-r)}v{f(-(h-2*r))}a{f(r)} {f(r)} 0 0 1 {f(r)} {f(-r)}Z')
def circle(a):
    cx, cy, r = float(a['cx']), float(a['cy']), float(a['r'])
    return f'M{f(cx-r)} {f(cy)}a{f(r)} {f(r)} 0 1 0 {f(2*r)} 0a{f(r)} {f(r)} 0 1 0 {f(-2*r)} 0Z'

def norm(d):
    """Разворачивает сжатые флаги дуг («a3 3 0 016 0» → «a3 3 0 0 1 6 0»): PathParser их не понимает."""
    toks = re.findall(r'[A-Za-z]|-?(?:\d+\.?\d*|\.\d+)', d)
    out = []; i = 0; cmd = None
    while i < len(toks):
        t = toks[i]
        if t.isalpha(): cmd = t; out.append(t); i += 1; continue
        if cmd in ('a', 'A'):
            nums = []
            while len(nums) < 7 and i < len(toks) and not toks[i].isalpha():
                x = toks[i]
                if len(nums) in (3, 4) and len(x) > 1 and x[0] in '01' and not x.startswith('0.'):
                    nums.append(x[0]); toks[i] = x[1:]; continue
                nums.append(x); i += 1
            out += nums
        else:
            out.append(t); i += 1
    return ' '.join(out)

out = []
for name, svg in lib.P.items():
    parts = []
    for tag, body in re.findall(r'<(\w+)([^>]*)/?>', svg):
        a = attrs(body)
        if tag == 'path': parts.append(norm(a['d']))
        elif tag == 'rect': parts.append(rect(a))
        elif tag == 'circle': parts.append(circle(a))
    out.append(f'    "{name}" to "{" ".join(parts)}",')
print('''package com.wolfpaw.consigliere.ui

// Сгенерировано tools/icons.py из набора иконок макетов. Контур 24×24, линия 2, скруглённые концы.
internal val ICON_PATHS: Map<String, String> = mapOf(
''' + '\n'.join(out) + '\n)')
