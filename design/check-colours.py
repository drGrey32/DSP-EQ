#!/usr/bin/env python3
"""COL-28, COL-39, DATA-28: colour checks, calculated from design/nightdrive/style.css (no measured values).
For each theme (Night, Day):
  1. the WCAG 2 contrast and the APCA Lc of the main tokens on the page and on s2 (to regenerate the DESIGN.md table);
  2. all pairs of the 8 band colours + caution + danger: WCAG contrast, and each colour against the well (non-text 3:1);
  3. under normal vision and under Machado (2009) protan, deutan and tritan vision (severity 1.0, linear RGB):
     the distance dE_OK (100 x the OKLab distance) of every pair; the smallest value per simulation and the pairs below 10;
  4. layer steps (CIEDE2000, with and without 1 % flare) between page, well, s1, s2, s3;
  5. hue distances (DATA-28): bands to danger, caution, accent and to each other.
Run: python3 design/check-colours.py            (print all)
     python3 design/check-colours.py --short    (summary only)
The script uses the parser of design/tokens-to-kotlin.py. It writes no file."""
import itertools, math, os, re, sys

HERE = os.path.dirname(os.path.abspath(__file__))
CSS = os.path.join(HERE, 'nightdrive', 'style.css')


# the parser is the one of design/tokens-to-kotlin.py (one source for both scripts)
import importlib.util
_spec = importlib.util.spec_from_file_location('tokens_to_kotlin', os.path.join(HERE, 'tokens-to-kotlin.py'))
_t2k = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(_t2k)
oklch_to_linear, enc, parse_block = _t2k.oklch_to_linear, _t2k.enc, _t2k.parse_block


def parse_color(v):
    v = v.strip()
    if v == 'transparent':
        return (0.0, 0.0, 0.0, 0.0)
    m = re.fullmatch(r'oklch\(\s*([\d.]+)\s+([\d.]+)\s+([\d.]+)\s*(?:/\s*([\d.]+))?\s*\)', v)
    return (float(m.group(1)), float(m.group(2)), float(m.group(3)), float(m.group(4) or 1)) if m else None


BANDS = ['b%d' % i for i in range(1, 9)]
SET = BANDS + ['caution', 'danger']

# Machado et al. (2009), severity 1.0, applied to linear sRGB
MACHADO = {
    'protan': ((0.152286, 1.052583, -0.204868), (0.114503, 0.786281, 0.099216), (-0.003882, -0.048116, 1.051998)),
    'deutan': ((0.367322, 0.860646, -0.227968), (0.280085, 0.672501, 0.047413), (-0.011820, 0.042940, 0.968881)),
    'tritan': ((1.255528, -0.076749, -0.178779), (-0.078411, 0.930809, 0.147602), (0.004733, 0.691367, 0.303900)),
}


def tokens(theme):
    css = open(CSS, encoding='utf-8').read()
    raw = parse_block(css, '.app[data-theme=%s]' % theme)
    env = {k: parse_color(v) for k, v in raw.items()}
    return {k: v for k, v in env.items() if v}


def lin(c):
    L, C, h = c[0], c[1], c[2]
    return tuple(max(0.0, min(1.0, v)) for v in oklch_to_linear(L, C, h))


def over(fg, bg):
    """fg (L, C, h, alpha) over an opaque bg, in linear sRGB"""
    a = fg[3]
    f, b = lin(fg), lin(bg)
    return tuple(f[i] * a + b[i] * (1 - a) for i in range(3))


def lum(rgb):
    return 0.2126 * rgb[0] + 0.7152 * rgb[1] + 0.0722 * rgb[2]


def wcag(a, b):
    la, lb = lum(a), lum(b)
    hi, lo = max(la, lb), min(la, lb)
    return (hi + 0.05) / (lo + 0.05)


def apca(txt, bg):
    """APCA 0.0.98G, magnitude of Lc"""
    def y(rgb):
        s = [enc(v) for v in rgb]
        return sum(c ** 2.4 * k for c, k in zip(s, (0.2126729, 0.7151522, 0.0721750)))
    yt, yb = y(txt), y(bg)
    yt = yt if yt > 0.022 else yt + (0.022 - yt) ** 1.414
    yb = yb if yb > 0.022 else yb + (0.022 - yb) ** 1.414
    if abs(yb - yt) < 0.0005:
        return 0.0
    if yb > yt:
        s = (yb ** 0.56 - yt ** 0.57) * 1.14
        return 0.0 if s < 0.1 else (s - 0.027) * 100
    s = (yb ** 0.65 - yt ** 0.62) * 1.14
    return 0.0 if s > -0.1 else abs((s + 0.027) * 100)


def oklab(rgb):
    r, g, b = rgb
    l = 0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b
    m = 0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b
    s = 0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b
    l, m, s = l ** (1 / 3), m ** (1 / 3), s ** (1 / 3)
    return (0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s)


def de_ok(a, b):
    p, q = oklab(a), oklab(b)
    return 100 * math.dist(p, q)


def sim(rgb, m):
    return tuple(max(0.0, min(1.0, sum(m[i][j] * rgb[j] for j in range(3)))) for i in range(3))


# CIEDE2000 with a white flare added to XYZ (SURF-08; 0.01 = 1 % flare)
def xyz(rgb):
    r,g,b=rgb
    return (0.4124564*r+0.3575761*g+0.1804375*b,0.2126729*r+0.7151522*g+0.0721750*b,0.0193339*r+0.1191920*g+0.9503041*b)
def lab(rgb, flare):
    X,Y,Z=xyz(rgb); w=(0.95047,1.0,1.08883)
    X+=flare*w[0];Y+=flare*w[1];Z+=flare*w[2]
    f=lambda t: t**(1/3) if t>216/24389 else (24389/27*t+16)/116
    fx,fy,fz=f(X/w[0]),f(Y/w[1]),f(Z/w[2])
    return (116*fy-16,500*(fx-fy),200*(fy-fz))
def de00(l1,l2):
    L1,a1,b1=l1;L2,a2,b2=l2
    C1=math.hypot(a1,b1);C2=math.hypot(a2,b2);Cb=(C1+C2)/2
    G=0.5*(1-math.sqrt(Cb**7/(Cb**7+25**7)))
    a1p=(1+G)*a1;a2p=(1+G)*a2
    C1p=math.hypot(a1p,b1);C2p=math.hypot(a2p,b2)
    h=lambda b,a:(math.degrees(math.atan2(b,a))%360) if (a or b) else 0
    h1=h(b1,a1p);h2=h(b2,a2p)
    dL=L2-L1;dC=C2p-C1p
    dh=h2-h1
    if C1p*C2p==0: dh=0
    elif dh>180: dh-=360
    elif dh<-180: dh+=360
    dH=2*math.sqrt(C1p*C2p)*math.sin(math.radians(dh/2))
    Lb=(L1+L2)/2;Cbp=(C1p+C2p)/2
    if C1p*C2p==0: hb=h1+h2
    elif abs(h1-h2)<=180: hb=(h1+h2)/2
    elif h1+h2<360: hb=(h1+h2+360)/2
    else: hb=(h1+h2-360)/2
    T=1-0.17*math.cos(math.radians(hb-30))+0.24*math.cos(math.radians(2*hb))+0.32*math.cos(math.radians(3*hb+6))-0.20*math.cos(math.radians(4*hb-63))
    Sl=1+0.015*(Lb-50)**2/math.sqrt(20+(Lb-50)**2);Sc=1+0.045*Cbp;Sh=1+0.015*Cbp*T
    Rt=-2*math.sqrt(Cbp**7/(Cbp**7+25**7))*math.sin(math.radians(60*math.exp(-((hb-275)/25)**2)))
    return math.sqrt((dL/Sl)**2+(dC/Sc)**2+(dH/Sh)**2+Rt*(dC/Sc)*(dH/Sh))

def hdist(a, b):
    d = abs(a - b) % 360
    return min(d, 360 - d)


def main():
    short = '--short' in sys.argv
    problems = []
    covered = {}
    for theme in ('night', 'day'):
        t = tokens(theme)
        page = lin(t['bg'])
        s2 = over(t['s2'], t['bg'])
        well = over(t['well'], t['bg'])
        print('=' * 78)
        print('THEME', theme.upper(), ' (calculated from style.css; sRGB, gamut clipped)')
        if not short:
            print('\n-- Tokens: WCAG on page (on s2), APCA Lc on page --')
            for k in ('s1', 's2', 's3', 'well', 'edge', 'trk', 'knob-c', 'text-1', 'text-2', 'text-3', 'accent', 'accent-fill',
                      'caution', 'danger', 'spec-edge', 'b1', 'b2', 'b3', 'b4', 'b5', 'b6', 'b7', 'b8'):
                c = t[k]
                fg = over(c, t['bg'])
                print('%-12s oklch(%.3f %.3f %3.0f%s)  page %6.2f  s2 %6.2f  Lc %5.1f' % (
                    k, c[0], c[1], c[2], '' if c[3] == 1 else ' / %.2f' % c[3], wcag(fg, page), wcag(fg, s2), apca(fg, page)))
            for k in ('on-accent',):
                print('%-12s on accent-fill %.2f' % (k, wcag(over(t[k], t['bg']), lin(t['accent-fill']))))
            print('on-band on each band: ' + ' '.join('%.2f' % wcag(lin(t['on-band']), lin(t[b])) for b in BANDS))

        print('\n-- Colours against the well (non-text 3:1, DATA-28) --')
        for k in SET:
            r = wcag(lin(t[k]), well)
            flag = '' if r >= 3 else '  BELOW 3:1'
            if r < 3:
                problems.append('%s %s on well %.2f' % (theme, k, r))
            print('%-8s %.2f%s' % (k, r, flag))
        low = [(k, t[k][0], t[k][1]) for k in BANDS if t[k][1] < 0.12]
        print('Bands with C < 0.12 (DATA-28 CSW example): ' + (', '.join('%s C %.3f' % (k, c) for k, _, c in low) or 'none'))
        if theme == 'night':
            hi = [k for k in BANDS if t[k][0] > 0.86]
            print('Night bands with L > 0.86: ' + (', '.join(hi) or 'none'))

        print('\n-- All-pairs contrast (WCAG) of the 8 bands + caution + danger --')
        pairs = list(itertools.combinations(SET, 2))
        cr = {(a, b): wcag(lin(t[a]), lin(t[b])) for a, b in pairs}
        print('smallest %.2f (%s,%s); largest %.2f' % (min(cr.values()), *min(cr, key=cr.get), max(cr.values())))
        if not short:
            print('      ' + ' '.join('%6s' % k for k in SET))
            for a in SET:
                row = []
                for b in SET:
                    row.append('%6s' % '-' if a == b else '%6.2f' % cr.get((a, b), cr.get((b, a))))
                print('%-6s' % a + ' '.join(row))

        print('\n-- dE_OK (100 x OKLab distance) of every pair; under normal, protan, deutan, tritan (Machado 2009, 1.0) --')
        view = {'normal': None, **MACHADO}
        mins = {}
        for name, m in view.items():
            rgb = {k: lin(t[k]) for k in SET}
            if m:
                rgb = {k: sim(v, m) for k, v in rgb.items()}
            d = {(a, b): de_ok(rgb[a], rgb[b]) for a, b in pairs}
            lowest = sorted(d.items(), key=lambda kv: kv[1])
            mins[name] = lowest
            n10 = [(p, v) for p, v in lowest if v < 10]
            print('%-7s smallest %5.1f (%s,%s); pairs below 10: %d of %d' % (name, lowest[0][1], *lowest[0][0], len(n10), len(pairs)))
            if not short:
                print('        below 10: ' + ('; '.join('%s-%s %.1f' % (p[0], p[1], v) for p, v in n10) or 'none'))
            # series colours 1-4 and status colours must keep 10 (COL-28)
            must = set(['b1', 'b2', 'b3', 'b4', 'caution', 'danger'])
            for (a, b), v in d.items():
                if a in must and b in must and v < 10:
                    problems.append('%s %s %s-%s dE_OK %.1f (< 10)' % (theme, name, a, b, v))
                    covered.setdefault(theme, set()).add((a, b))

        print('\n-- Layer steps, CIEDE2000 (SURF-08: 2.0 with a line, 3.0 without) --')
        for a, b in (('bg', 'well'), ('bg', 's1'), ('bg', 's2'), ('bg', 's3'), ('s2', 's3')):
            ca = over(t[a], t['bg']) if t[a][3] < 1 else lin(t[a])
            cb = over(t[b], t['bg']) if t[b][3] < 1 else lin(t[b])
            print('%-4s to %-4s  1%% flare %.2f   no flare %.2f' % (a, b, de00(lab(ca, .01), lab(cb, .01)), de00(lab(ca, 0), lab(cb, 0))))

        print('\n-- Hue distances (degrees, DATA-28) --')
        h = {k: t[k][2] for k in SET + ['accent']}
        print('accent %.0f, danger %.0f, caution %.0f' % (h['accent'], h['danger'], h['caution']))
        for b in BANDS:
            print('%s h %3.0f: danger %3.0f, caution %3.0f, accent %3.0f' % (
                b, h[b], hdist(h[b], h['danger']), hdist(h[b], h['caution']), hdist(h[b], h['accent'])))
        gaps = sorted(((hdist(h[a], h[b]), a, b) for a, b in itertools.combinations(BANDS, 2)))
        print('smallest hue gaps between bands: ' + ', '.join('%s-%s %.0f' % (a, b, g) for g, a, b in gaps[:4]))
    print('=' * 78)
    for th, st in covered.items():
        print('COL-28 pairs under 10 in at least one vision (bands 1-4, caution, danger; 15 pairs): %s %d' % (th, len(st)))
    print('Findings to write down:' if problems else 'No finding.')
    for p in problems:
        print('  ' + p)


if __name__ == '__main__':
    main()
