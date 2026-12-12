#!/usr/bin/env python3
"""COL-11: write the app colour tokens from the design.
Reads design/nightdrive/style.css (the Night and Day token blocks) and writes
app/src/main/java/com/soundstage/dsp/ui/TokensGen.kt: `internal object Tok` with `Night` and `Day`, one ARGB Long per colour
token (OKLCH converted to sRGB, clamped). Theme.kt reads these values; do not edit TokensGen.kt by hand.
Run: python3 design/tokens-to-kotlin.py            (write the file)
     python3 design/tokens-to-kotlin.py --check    (list tokens outside sRGB, write nothing)"""
import math, os, re, sys

HERE = os.path.dirname(os.path.abspath(__file__))
CSS = os.path.join(HERE, 'nightdrive', 'style.css')
OUT = os.path.join(HERE, '..', 'app', 'src', 'main', 'java', 'com', 'soundstage', 'dsp', 'ui', 'TokensGen.kt')


def oklch_to_linear(L, C, h):
    a, b = C * math.cos(math.radians(h)), C * math.sin(math.radians(h))
    l_ = L + 0.3963377774 * a + 0.2158037573 * b
    m_ = L - 0.1055613458 * a - 0.0638541728 * b
    s_ = L - 0.0894841775 * a - 1.2914855480 * b
    l, m, s = l_ ** 3, m_ ** 3, s_ ** 3
    return (4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
            -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
            -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s)


def enc(x):
    x = max(0.0, min(1.0, x))
    return 12.92 * x if x <= 0.0031308 else 1.055 * x ** (1 / 2.4) - 0.055


def in_gamut(L, C, h, eps=1e-4):
    return all(-eps <= v <= 1 + eps for v in oklch_to_linear(L, C, h))


def max_chroma(L, h):
    lo, hi = 0.0, 0.4
    for _ in range(40):
        mid = (lo + hi) / 2
        lo, hi = (mid, hi) if in_gamut(L, mid, h) else (lo, mid)
    return lo


def parse_block(css, selector):
    css = re.sub(r'/\*.*?\*/', '', css, flags=re.S)
    i = css.index(selector + '{') + len(selector) + 1
    depth, j = 1, i
    while depth:
        depth += {'{': 1, '}': -1}.get(css[j], 0)
        j += 1
    body = css[i:j - 1]
    out, cur, par = {}, '', 0
    for ch in body + ';':
        if ch == '(':
            par += 1
        elif ch == ')':
            par -= 1
        if ch == ';' and par == 0:
            m = re.match(r'\s*--([a-z0-9-]+):(.*)$', cur, re.S)
            if m:
                out[m.group(1)] = m.group(2).strip()
            cur = ''
        else:
            cur += ch
    return out


def parse_color(v, env):
    v = v.strip()
    if v == 'transparent':
        return (0.0, 0.0, 0.0, 0.0)
    m = re.fullmatch(r'oklch\(\s*([\d.]+)\s+([\d.]+)\s+([\d.]+)\s*(?:/\s*([\d.]+))?\s*\)', v)
    if m:
        return (float(m.group(1)), float(m.group(2)), float(m.group(3)), float(m.group(4) or 1))
    # b*-off: color-mix in oklab (oklch mixing from a near-grey page turns the hue the wrong way)
    m = re.fullmatch(r'color-mix\(in oklab,\s*var\(--([a-z0-9-]+)\)\s+([\d.]+)%,\s*var\(--([a-z0-9-]+)\)\)', v)
    if m:
        c1, c2, w = env[m.group(1)], env[m.group(3)], float(m.group(2)) / 100
        lab = lambda c: (c[0], c[1] * math.cos(math.radians(c[2])), c[1] * math.sin(math.radians(c[2])))
        p, q = lab(c1), lab(c2)
        L, a, b = (p[k] * w + q[k] * (1 - w) for k in range(3))
        return (L, math.hypot(a, b), math.degrees(math.atan2(b, a)) % 360, c1[3] * w + c2[3] * (1 - w))
    raise SystemExit('cannot read colour: ' + v)


def dec(v):
    v /= 255
    return v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4


def oklab8(r, g, b):
    """OKLab of an 8-bit sRGB code (Ottosson)."""
    r, g, b = dec(r), dec(g), dec(b)
    l = (0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b) ** (1 / 3)
    m = (0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b) ** (1 / 3)
    s = (0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b) ** (1 / 3)
    return (0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s, 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s)


def to_argb(c):
    L, C, h, a = c
    r, g, b = (round(enc(x) * 255) for x in oklch_to_linear(L, C, h))
    # COL-08, COL-32: 8-bit rounding can add chroma to a neutral (the Night page oklch(0.15 0.004 265) rounded to C 0.0046).
    # For a neutral (C 0.020 or less) take the nearest 8-bit code, in OKLab, whose chroma is not above the token's.
    if C <= 0.020:
        ta, tb = C * math.cos(math.radians(h)), C * math.sin(math.radians(h))
        best = None
        for dr in range(-2, 3):
            for dg in range(-2, 3):
                for db in range(-2, 3):
                    q = (r + dr, g + dg, b + db)
                    if not all(0 <= v <= 255 for v in q):
                        continue
                    l2, a2, b2 = oklab8(*q)
                    if math.hypot(a2, b2) > C + 1e-6:
                        continue
                    d = (l2 - L) ** 2 + (a2 - ta) ** 2 + (b2 - tb) ** 2
                    if best is None or d < best[0]:
                        best = (d, q)
        if best:
            r, g, b = best[1]
    return (round(a * 255) << 24) | (r << 16) | (g << 8) | b


def camel(name):
    parts = name.split('-')
    out = parts[0] + ''.join(p.capitalize() for p in parts[1:])
    return re.sub(r'^([a-z]+)(\d)', r'\1\2', out)


def main():
    css = open(CSS).read()
    # the shared .app token block holds the band "off" mixes
    night = parse_block(css, '.app[data-theme=night]')
    day = parse_block(css, '.app[data-theme=day]')
    offs = dict(re.findall(r'--(b\d-off):(color-mix\(in oklab,var\(--b\d\) 40%,var\(--bg\)\))', css))
    check = '--check' in sys.argv
    res = {}
    bad = []
    for name, tok in (('Night', night), ('Day', day)):
        env = {}
        for k, v in tok.items():
            if v.startswith('oklch') or v == 'transparent':
                env[k] = parse_color(v, env)
        for k, v in offs.items():
            env[k] = parse_color(v, env)
        for k, c in env.items():
            if c[3] > 0 and not in_gamut(c[0], c[1], c[2]):
                bad.append('%s --%s oklch(%.3f %.3f %.0f): outside sRGB, max chroma here %.3f' % (name, k, c[0], c[1], c[2], max_chroma(c[0], c[2])))
        res[name] = env
    if check:
        print('\n'.join(bad) or 'all tokens inside sRGB')
        return
    names = list(res['Night'].keys())
    lines = ['// Generated by design/tokens-to-kotlin.py from design/nightdrive/style.css (COL-11). Do not edit by hand.',
             '// ARGB values, OKLCH converted to sRGB and clamped. Theme.kt reads these; the names follow the CSS tokens.',
             'package com.soundstage.dsp.ui', '', 'internal object Tok {']
    for name in ('Night', 'Day'):
        lines.append('    object %s {' % name)
        for k in names:
            lines.append('        const val %s: Long = 0x%08XL' % (camel(k), to_argb(res[name][k])))
        lines.append('    }')
    lines.append('}')
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    open(OUT, 'w').write('\n'.join(lines) + '\n')
    print('wrote', os.path.relpath(OUT, os.path.join(HERE, '..')), '(%d tokens each)' % len(names))
    if bad:
        print('outside sRGB (clamped):\n' + '\n'.join(bad))


if __name__ == "__main__":
    main()
