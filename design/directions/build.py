"""Build the three Tune concept screens (HighBar TELL-63) from one data set.
Run: python3 build.py   -> A.dc.html, B.dc.html, C.dc.html in this folder."""
import math, os

HERE = os.path.dirname(os.path.abspath(__file__))
FONT = {
    'atk': '/_blob/f2c831379ab24a821ba3c907f93aa3d4',
    'atkm': '/_blob/9f48e4c7ebc48a63f1c00ebc78bd7869',
    'b612': '/_blob/bd6691c195dc3321c76fa0dce6e96a12',
    'b612b': '/_blob/c9bfcb8323f05bf44af10131b26096d4',
    'b612m': '/_blob/0cb48ba6434a616d12a365e247f5f6e0',
    'rflex': '/_blob/083d614adefaadc4482a87c5b4b10803',
}
MINUS = '−'

# ---- data: the owner's recommended tune, and what the C32107 makes of it
USER = [('pk', 140, -3.0, 1.4), ('pk', 900, -2.5, 0.9), ('pk', 3500, -1.5, 1.4), ('hs', 12000, -1.5, 0.7)]
# chip: bell bands only (cmd 1/15/16), gain in 1 dB steps; the high shelf is made from two bells (best fit, 0.7 dB)
CHIP = [('pk', 140, -3, 1.4), ('pk', 900, -2, 0.9), ('pk', 3500, -2, 1.4), ('pk', 10000, -1, 1.4), ('pk', 18000, -2, 2.0)]
CHIP_FC = [30, 50, 80, 125, 200, 320, 500, 800, 1000, 1250, 2000, 3000, 5000, 8000, 12000, 16000]
CHIP_SPEC = [-30, -24, -20, -22, -25, -27, -26, -28, -27, -29, -30, -31, -33, -36, -40, -46]  # example levels, dBFS


def biq(t, f0, g, q, f, fs=48000):
    A = 10 ** (g / 40); w0 = 2 * math.pi * f0 / fs; cs = math.cos(w0); al = math.sin(w0) / (2 * q)
    if t == 'pk':
        b = (1 + al * A, -2 * cs, 1 - al * A); a = (1 + al / A, -2 * cs, 1 - al / A)
    else:  # high shelf
        s = 2 * math.sqrt(A) * al
        b = (A * ((A + 1) + (A - 1) * cs + s), -2 * A * ((A - 1) + (A + 1) * cs), A * ((A + 1) + (A - 1) * cs - s))
        a = ((A + 1) - (A - 1) * cs + s, 2 * ((A - 1) - (A + 1) * cs), (A + 1) - (A - 1) * cs - s)
    w = 2 * math.pi * f / fs
    nr = b[0] + b[1] * math.cos(w) + b[2] * math.cos(2 * w); ni = -(b[1] * math.sin(w) + b[2] * math.sin(2 * w))
    dr = a[0] + a[1] * math.cos(w) + a[2] * math.cos(2 * w); di = -(a[1] * math.sin(w) + a[2] * math.sin(2 * w))
    return 10 * math.log10((nr * nr + ni * ni) / (dr * dr + di * di))


def resp(bands, f):
    return sum(biq(t, f0, g, q, f) for t, f0, g, q in bands)


PTS = [20 * 1000 ** (i / 200) for i in range(201)]
X = lambda f: math.log10(f / 20) / 3
Y = lambda db, rng=12: 0.5 - db / (2 * rng)


def path(bands, w=1000, h=400):
    return ' '.join(('M' if i == 0 else 'L') + f'{X(f) * w:.1f} {Y(resp(bands, f)) * h:.1f}' for i, f in enumerate(PTS))


ERR = max(abs(resp(USER, f) - resp(CHIP, f)) for f in PTS if 25 < f < 16000)
EQ_PATH, CHIP_PATH = path(USER), path(CHIP)
EQ_FILL = EQ_PATH + ' L1000 200 L0 200 Z'


def media_bars(h=400):
    """Example music spectrum, 1/24 octave, after the EQ."""
    out = []
    for i in range(240):
        f = 20 * 2 ** ((i + 0.5) / 24); L = math.log2(f / 1000)
        db = -26 - 2.6 * abs(L) - (6 * math.log2(f / 7000) if f > 7000 else 0) + 3 * math.sin(i * 0.37) * math.sin(i * 0.051) + 1.5 * math.sin(i * 1.9)
        db += resp(CHIP, f)
        y = 40 + (-db / 84) * 360
        x0 = X(20 * 2 ** (i / 24)) * 1000 + 0.35; x1 = X(20 * 2 ** ((i + 1) / 24)) * 1000 - 0.35
        out.append(f'M{x0:.2f} {h}V{y:.1f}H{x1:.2f}V{h}Z')
    return ''.join(out)


def chip_bars(h=400):
    out = []
    edges = [math.sqrt(CHIP_FC[i] * CHIP_FC[i + 1]) for i in range(15)]
    lo = [20] + edges; hi = edges + [20000]
    for i, db in enumerate(CHIP_SPEC):
        y = 40 + (-db / 60) * 360
        out.append(f'M{X(lo[i]) * 1000 + 3:.1f} {h}V{y:.1f}H{X(hi[i]) * 1000 - 3:.1f}V{h}Z')
    return ''.join(out)


fmtHz = lambda f: (f'{f / 1000:g} kHz' if f >= 1000 else f'{f:g} Hz')
sg = lambda v, d=1: ('+' if v > 0 else MINUS if v < 0 else '') + f'{abs(v):.{d}f}'
GRID_X = [20, 50, 100, 200, 500, 1000, 2000, 5000, 10000, 20000]
GRID_LBL = ['20', '50', '100', '200', '500', '1k', '2k', '5k', '10k', '20k']
GRID_Y = [12, 6, 0, -6, -12]


def grid_svg():
    s = ''.join(f'<line class="g{"z" if False else ""}" x1="{X(f) * 1000:.1f}" x2="{X(f) * 1000:.1f}" y1="0" y2="400" vector-effect="non-scaling-stroke"></line>' for f in GRID_X)
    s += ''.join(f'<line class="{"gz" if d == 0 else "g"}" x1="0" x2="1000" y1="{Y(d) * 400:.1f}" y2="{Y(d) * 400:.1f}" vector-effect="non-scaling-stroke"></line>' for d in GRID_Y)
    return s


def axis_labels():
    s = ''.join(f'<div class="ax y" style="top:{Y(d) * 100:.2f}%">{"0 dB" if d == 0 else sg(d, 0)}</div>' for d in GRID_Y)
    s += ''.join(f'<div class="ax x" style="left:{X(f) * 100:.2f}%">{l}</div>' for f, l in zip(GRID_X, GRID_LBL))
    return s


def nodes(sel=0):
    out = []
    for i, (t, f, g, q) in enumerate(USER):
        cls = 'node sel' if i == sel else 'node'
        name = f'Band {i + 1}, {"high shelf" if t == "hs" else "bell"}, {fmtHz(f)}, {sg(g)} dB'
        out.append(f'<button class="{cls}" aria-label="{name}" style="left:{X(f) * 100:.2f}%;top:{Y(g) * 100:.2f}%"><span class="dot">{i + 1}</span></button>')
    return ''.join(out)


MINUS_SVG = '<svg class="ic" viewBox="0 0 24 24" aria-hidden="true"><path d="M5 12h14"></path></svg>'
PLUS_SVG = '<svg class="ic" viewBox="0 0 24 24" aria-hidden="true"><path d="M12 5v14M5 12h14"></path></svg>'
ICONS = {
    'Tune': '<path d="M3 15c3-8 5-8 7 0s4 7 7-1 3-4 4-3"></path>',
    'Speakers': '<rect x="6" y="2.5" width="12" height="19" rx="3"></rect><circle cx="12" cy="14.5" r="3.5"></circle><circle cx="12" cy="7" r="1.3"></circle>',
    'Auto-tune': '<rect x="9" y="2.5" width="6" height="11" rx="3"></rect><path d="M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21M8.5 21h7"></path>',
    'Processing': '<path d="M5 4v16M12 4v16M19 4v16M3 14.5h4M10 8.5h4M17 12.5h4"></path>',
    'Presets': '<path d="M12 3 3 7.5l9 4.5 9-4.5L12 3zM3 12l9 4.5 9-4.5M3 16.5 12 21l9-4.5"></path>',
    'System': '<path d="M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12"></path><circle cx="16" cy="6" r="2"></circle><circle cx="10" cy="12" r="2"></circle><circle cx="18" cy="18" r="2"></circle>',
}


def nav(cls):
    return ''.join(f'<button class="{cls}" aria-current="{"page" if k == "Tune" else "false"}"><svg class="ic" viewBox="0 0 24 24" aria-hidden="true">{v}</svg>{k}</button>' for k, v in ICONS.items())


def stepper(label, val, unit, tag, dec, inc):
    u = f'<span class="u">{unit}</span>' if unit else ''
    return (f'<div class="param"><div class="plabel">{label}<span class="tag">{tag}</span></div><div class="stepper">'
            f'<button class="stp" aria-label="{dec}">{MINUS_SVG}</button><div class="val">{val}{u}</div>'
            f'<button class="stp" aria-label="{inc}">{PLUS_SVG}</button></div></div>')


PARAMS = lambda: (stepper('Frequency', '140', 'Hz', 'Read', 'Lower frequency', 'Higher frequency')
                  + stepper('Gain', MINUS + '3', 'dB', 'Read', 'Less gain', 'More gain')
                  + stepper('Q', '1.4', '', 'Read', 'Wider', 'Narrower'))


def seg(label, items, on):
    return f'<div class="seg" role="group" aria-label="{label}">' + ''.join(f'<button aria-pressed="{"true" if i == on else "false"}">{t}</button>' for i, t in enumerate(items)) + '</div>'


def band_buttons():
    out = []
    for i, (t, f, g, q) in enumerate(USER):
        out.append(f'<button class="bandb{" sel" if i == 0 else ""}" aria-label="Band {i + 1}, {fmtHz(f)}"><span class="b">{i + 1}</span><span>{fmtHz(f)}</span><span class="muted">{sg(g)}</span></button>')
    return ''.join(out)


PLOT = lambda bars, extra='': (
    f'<div class="plot"><svg viewBox="0 0 1000 400" preserveAspectRatio="none" aria-hidden="true">{grid_svg()}'
    f'<path class="f-spec" d="{bars}"></path><path class="f-eq" d="{EQ_FILL}"></path>'
    f'<path class="l-chip" d="{CHIP_PATH}" vector-effect="non-scaling-stroke"></path>'
    f'<path class="l-eq" d="{EQ_PATH}" vector-effect="non-scaling-stroke"></path></svg>{axis_labels()}{nodes()}{extra}</div>')

COMMON_CSS = """
.app *{box-sizing:border-box}
.app button{font-family:inherit;color:inherit;cursor:default;-webkit-tap-highlight-color:transparent}
.app :focus-visible{outline:2px solid var(--focus);outline-offset:2px}
.app p{margin:0}
.ic{width:24px;height:24px;fill:none;stroke:currentColor;stroke-width:1.75;stroke-linecap:round;stroke-linejoin:round}
.grow{flex:1}.b{font-weight:var(--w-strong)}.muted{color:var(--text-3)}.sec{color:var(--text-2)}
.plot{position:relative;background:var(--well);border:1px solid var(--line);border-radius:var(--r-1)}
.plot>svg{position:absolute;left:0;top:0;width:100%;height:100%;overflow:visible}
.g{stroke:var(--grid)}.gz{stroke:var(--grid-zero)}
.ax{position:absolute;font-size:var(--fs-axis);color:var(--text-3);white-space:nowrap}
.ax.y{left:-48px;width:40px;text-align:right;transform:translateY(-50%)}
.ax.x{bottom:-24px;transform:translateX(-50%)}
.l-eq{fill:none;stroke:var(--text-1);stroke-width:2.5;stroke-linejoin:round}
.l-chip{fill:none;stroke:var(--d-chip);stroke-width:1.5}
.f-eq{fill:var(--text-1);fill-opacity:.05}.f-spec{fill:var(--d-spec)}
.node{position:absolute;width:48px;height:48px;margin:-24px 0 0 -24px;padding:0;border:0;background:transparent;display:flex;align-items:center;justify-content:center}
.node .dot{width:28px;height:28px;border-radius:50%;display:flex;align-items:center;justify-content:center;font-size:var(--fs-label);font-weight:var(--w-strong);background:var(--well);color:var(--text-1);box-shadow:inset 0 0 0 2px var(--text-1)}
.node.sel .dot{background:var(--sel-bg);color:var(--sel-text);box-shadow:none}
.lg{display:inline-flex;align-items:center;gap:8px;font-size:var(--fs-label);color:var(--text-2)}
.lg i{display:block;width:20px;border-top:2.5px solid var(--text-1)}
.lg i.chip{border-top:2px solid var(--d-chip)}.lg i.spec{height:12px;border:0;background:var(--d-spec)}
.seg{display:inline-flex;gap:2px;padding:2px;border-radius:var(--r-2);border:1px solid var(--line-ctl);background:var(--raise)}
.seg button{height:44px;min-width:48px;padding:0 12px;border:0;border-radius:var(--r-1);background:transparent;color:var(--text-2);font-size:var(--fs-body);font-weight:var(--w-strong);white-space:nowrap}
.seg button[aria-pressed=true]{background:var(--seg-on);color:var(--seg-on-text)}
.btn{height:48px;padding:0 16px;border-radius:var(--r-2);border:1px solid var(--line-ctl);background:var(--raise);color:var(--text-1);font-size:var(--fs-body);font-weight:var(--w-strong);display:inline-flex;align-items:center;gap:8px;white-space:nowrap}
.btn.pri{background:var(--text-1);border-color:var(--text-1);color:var(--page)}
.stepper{display:flex;align-items:center;gap:8px}
.stp{width:48px;height:48px;flex-shrink:0;padding:0;border-radius:var(--r-2);border:1px solid var(--line-ctl);background:var(--raise);display:flex;align-items:center;justify-content:center}
.val{flex:1;min-width:88px;text-align:center;font-size:var(--fs-value);font-weight:var(--w-strong);white-space:nowrap;font-variant-numeric:tabular-nums}
.u{font-size:var(--fs-body);font-weight:var(--w-normal);color:var(--text-3);margin-left:4px}
.plabel{display:flex;justify-content:space-between;font-size:var(--fs-label);color:var(--text-2);margin-bottom:4px}
.tag{font-size:var(--fs-label);color:var(--text-3)}
.bandb{height:48px;min-width:0;padding:0 12px;border-radius:var(--r-2);border:1px solid var(--line-ctl);background:var(--raise);display:flex;align-items:center;gap:8px;font-size:var(--fs-body);color:var(--text-2);white-space:nowrap}
.bandb.sel{background:var(--seg-on);border:2px solid var(--focus);color:var(--seg-on-text)}
.bandb.sel .muted{color:var(--seg-on-text)}
.nb{font-size:var(--fs-label);color:var(--text-2)}
@media (prefers-reduced-motion: reduce){.app *{transition:none;animation:none}}
"""


def page(title, css, body):
    return f"""<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">\n<meta name="theme-color" content="#1c1b1a" media="(prefers-color-scheme: dark)">\n<meta name="theme-color" content="#f6f5f3" media="(prefers-color-scheme: light)">
<title>{title}</title>
<script src="./support.js"></script>
</head>
<body>
<x-dc>
<helmet>
<style>
{css}
{COMMON_CSS}
</style>
</helmet>
{body}
</x-dc>
<script type="text/x-dc" data-dc-script data-props='{{"$preview":{{"width":1280,"height":720}}}}'>
class Component extends DCLogic {{ renderVals() {{ return {{}}; }} }}
</script>
</body>
</html>
"""


# ---------------------------------------------------------------- A · Cockpit strip
A_CSS = f"""
@font-face{{font-family:"B612";src:url({FONT['b612']}) format("woff2");font-weight:400}}
@font-face{{font-family:"B612";src:url({FONT['b612b']}) format("woff2");font-weight:700}}
body{{margin:0}}
/* A Cockpit strip: P1 night dash, F2 B612, A2 strip on top, R1 4/8/12, S1 4-24, M2 */
.app{{--fs-axis:13px;--fs-label:14px;--fs-body:16px;--fs-title:20px;--fs-value:32px;--w-normal:400;--w-strong:700;
  --r-1:4px;--r-2:8px;--r-3:12px;
  color-scheme:dark;--page:oklch(.18 .004 70);--well:oklch(.14 .004 70);--raise:oklch(.23 .006 70);--line:oklch(.27 .006 70);--line-ctl:oklch(.55 .006 70);
  --text-1:oklch(.93 .006 70);--text-2:oklch(.80 .006 70);--text-3:oklch(.70 .006 70);
  --sel-bg:oklch(.78 .10 160);--sel-text:oklch(.18 .02 160);--focus:oklch(.78 .10 160);--seg-on:oklch(.34 .006 70);--seg-on-text:oklch(.95 .006 70);
  --d-chip:oklch(.74 .06 240);--d-spec:oklch(.93 .006 70 / .14);--grid:oklch(.20 .004 70);--grid-zero:oklch(.40 .006 70);
  width:1280px;height:720px;display:flex;flex-direction:column;overflow:hidden;background:var(--page);color:var(--text-1);
  font-family:"B612",sans-serif;font-size:var(--fs-body);line-height:1.35}}
.top{{height:64px;flex-shrink:0;display:flex;align-items:center;gap:16px;padding:0 24px;border-bottom:1px solid var(--line)}}
.top h1{{margin:0;font-size:var(--fs-title);font-weight:var(--w-strong)}}
.strip{{position:relative;height:312px;margin:16px 24px 24px 72px}}
.strip .plot{{position:absolute;left:0;top:0;right:0;bottom:0}}
.over{{position:absolute;top:8px;display:flex;gap:16px;align-items:center}}
.bottom{{flex:1;display:grid;grid-template-columns:minmax(0,1fr) 760px;gap:24px;padding:0 24px 16px;min-height:0}}
.params{{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:16px}}
.tabs{{height:72px;flex-shrink:0;display:flex;border-top:1px solid var(--line);background:var(--well)}}
.tabs button{{flex:1;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:4px;border:0;background:transparent;color:var(--text-3);font-size:var(--fs-label);font-weight:var(--w-strong)}}
.tabs button[aria-current=page]{{color:var(--text-1);box-shadow:inset 0 3px 0 var(--sel-bg)}}
"""
A_BODY = f"""<div class="app">
  <header class="top">
    <h1>Tune</h1>
    <span class="sec">Recommended v2, WRX HK</span>
    <div class="grow"></div>
    {seg('EQ mode', ['Linked', 'Front and rear'], 0)}
    {seg('Compare', ['A', 'B', 'Bypass'], 0)}
    <button class="btn">Save</button>
  </header>
  <section class="strip" aria-label="Response at the driver’s seat">
    {PLOT(media_bars(), f'<div class="over" style="left:12px"><span class="lg"><i></i>Your EQ</span><span class="lg"><i class="chip"></i>Chip result</span><span class="lg"><i class="spec"></i>Example music, after EQ</span></div><div class="over" style="right:12px"><span class="nb">Chip rounding error</span><span class="b">±{ERR:.1f} dB</span></div>')}
  </section>
  <section class="bottom">
    <div style="display:flex;flex-direction:column;gap:12px;min-width:0">
      <div class="nb">4 bands use 5 of 16 chip bands</div>
      <div style="display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:8px">{band_buttons()}</div>
      <button class="btn">{PLUS_SVG}Add band</button>
    </div>
    <div style="display:flex;flex-direction:column;gap:12px">
      <div style="display:flex;align-items:center;gap:16px"><span class="b" style="font-size:var(--fs-title)">Band 1</span>{seg('Filter type', ['Bell', 'Low shelf', 'High shelf', 'Notch'], 0)}</div>
      <div class="params">{PARAMS()}</div>
    </div>
  </section>
  <nav class="tabs" aria-label="Main">{nav('')}</nav>
</div>"""

# ---------------------------------------------------------------- B · Centre stack
B_CSS = f"""
@font-face{{font-family:"Roboto Flex";src:url({FONT['rflex']}) format("woff2");font-weight:100 1000;font-stretch:25% 151%}}
body{{margin:0}}
/* B Centre stack: P1 night dash, F3 Roboto Flex configured, A3 controls beside graph, R3 2/6/10, S2 dense 2-20, M2 */
.app{{--fs-axis:13px;--fs-label:14px;--fs-body:16px;--fs-title:20px;--fs-value:28px;--w-normal:430;--w-strong:640;
  --r-1:2px;--r-2:6px;--r-3:10px;
  color-scheme:dark;--page:oklch(.18 .004 70);--well:oklch(.14 .004 70);--raise:oklch(.23 .006 70);--line:oklch(.27 .006 70);--line-ctl:oklch(.55 .006 70);
  --text-1:oklch(.93 .006 70);--text-2:oklch(.80 .006 70);--text-3:oklch(.70 .006 70);
  --sel-bg:oklch(.78 .10 160);--sel-text:oklch(.18 .02 160);--focus:oklch(.78 .10 160);--seg-on:oklch(.34 .006 70);--seg-on-text:oklch(.95 .006 70);
  --d-chip:oklch(.74 .06 240);--d-spec:oklch(.93 .006 70 / .14);--grid:oklch(.20 .004 70);--grid-zero:oklch(.40 .006 70);
  width:1280px;height:720px;display:flex;overflow:hidden;background:var(--page);color:var(--text-1);
  font-family:"Roboto Flex",sans-serif;font-stretch:88%;font-optical-sizing:auto;font-variant-numeric:tabular-nums;font-size:var(--fs-body);line-height:1.3}}
.rail{{width:80px;flex-shrink:0;background:var(--well);border-right:1px solid var(--line);display:flex;flex-direction:column;padding:8px 0}}
.rail button{{height:64px;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:2px;border:0;background:transparent;color:var(--text-3);font-size:var(--fs-label);font-weight:var(--w-strong)}}
.rail button[aria-current=page]{{color:var(--text-1);background:var(--page);box-shadow:inset 3px 0 0 var(--sel-bg)}}
.ctl{{width:420px;flex-shrink:0;padding:16px 20px;display:flex;flex-direction:column;gap:12px;border-right:1px solid var(--line)}}
.ctl h1{{margin:0;font-size:var(--fs-title);font-weight:var(--w-strong)}}
.rows{{display:flex;flex-direction:column}}
.brow{{display:grid;grid-template-columns:28px 1fr 76px 52px;align-items:center;height:44px;padding:0 8px;border:0;border-top:1px solid var(--line);background:transparent;color:var(--text-1);font-size:var(--fs-body);text-align:left}}
.brow.sel{{background:var(--seg-on);box-shadow:inset 3px 0 0 var(--focus)}}
.brow .r{{text-align:right}}
.graph{{flex:1;min-width:0;display:flex;flex-direction:column;padding:16px 20px 20px 16px;gap:12px}}
.graph .plot{{flex:1;margin:0 0 24px 48px}}
.over{{position:absolute;top:8px;display:flex;gap:16px;align-items:center}}
.params{{display:flex;flex-direction:column;gap:8px}}
"""
B_ROWS = ''.join(f'<button class="brow{" sel" if i == 0 else ""}" aria-label="Band {i + 1}"><span class="b">{i + 1}</span><span>{fmtHz(f)}</span><span class="r">{sg(g)} dB</span><span class="r">Q {q:g}</span></button>' for i, (t, f, g, q) in enumerate(USER))
B_BODY = f"""<div class="app">
  <nav class="rail" aria-label="Main">{nav('')}</nav>
  <section class="ctl" aria-label="Controls">
    <div style="display:flex;align-items:baseline;gap:12px"><h1>Tune</h1><span class="sec">Recommended v2, WRX HK</span></div>
    <div style="display:flex;gap:8px">{seg('Compare', ['A', 'B', 'Bypass'], 0)}<div class="grow"></div><button class="btn">Save</button></div>
    {seg('EQ mode', ['Linked', 'Front and rear'], 0)}
    <div class="rows"><div class="nb" style="padding-bottom:4px">4 bands use 5 of 16 chip bands</div>{B_ROWS}</div>
    <div class="params">{PARAMS()}</div>
  </section>
  <section class="graph" aria-label="Response at the driver’s seat">
    <div style="display:flex;align-items:center;gap:16px"><span class="lg"><i></i>Your EQ</span><span class="lg"><i class="chip"></i>Chip result</span><span class="lg"><i class="spec"></i>Example music, after EQ</span><div class="grow"></div>{seg('Spectrum', ['Off', 'Chip', 'Media', 'Mic'], 2)}</div>
    {PLOT(media_bars(), f'<div class="over" style="right:12px"><span class="nb">Chip rounding error</span><span class="b">±{ERR:.1f} dB</span></div>')}
  </section>
</div>"""

# ---------------------------------------------------------------- C · Segment
C_CSS = f"""
@font-face{{font-family:"Atkinson Hyperlegible Next";src:url({FONT['atk']}) format("woff2");font-weight:200 800}}
body{{margin:0}}
/* C Segment: P3 head-unit LCD, F1 Atkinson Hyperlegible, A2 strip on top, R3 2/6/10, S2 dense 2-20, M3 chip spectrum */
.app{{--fs-axis:13px;--fs-label:14px;--fs-body:16px;--fs-title:20px;--fs-value:28px;--w-normal:400;--w-strong:600;
  --r-1:2px;--r-2:6px;--r-3:10px;
  color-scheme:dark;--page:oklch(.16 0 0);--well:oklch(.12 0 0);--raise:oklch(.21 0 0);--line:oklch(.27 0 0);--line-ctl:oklch(.55 0 0);
  --text-1:oklch(.93 0 0);--text-2:oklch(.80 0 0);--text-3:oklch(.70 0 0);
  --sel-bg:oklch(.93 0 0);--sel-text:oklch(.16 0 0);--focus:oklch(.93 0 0);--seg-on:oklch(.93 0 0);--seg-on-text:oklch(.16 0 0);
  --d-chip:oklch(.62 0 0);--d-spec:oklch(.93 0 0 / .20);--grid:oklch(.18 0 0);--grid-zero:oklch(.40 0 0);
  width:1280px;height:720px;display:flex;flex-direction:column;overflow:hidden;background:var(--page);color:var(--text-1);
  font-family:"Atkinson Hyperlegible Next",sans-serif;font-variant-numeric:tabular-nums;font-size:var(--fs-body);line-height:1.35}}
.top{{height:56px;flex-shrink:0;display:flex;align-items:center;gap:16px;padding:0 20px;border-bottom:1px solid var(--line)}}
.top h1{{margin:0;font-size:var(--fs-title);font-weight:var(--w-strong)}}
.strip{{position:relative;height:300px;margin:12px 20px 28px 68px}}
.strip .plot{{position:absolute;left:0;top:0;right:0;bottom:0}}
.over{{position:absolute;top:8px;display:flex;gap:16px;align-items:center}}
.l-chip{{stroke-dasharray:4 4}}
.slots{{display:flex;align-items:center;gap:12px;margin:0 20px;font-size:var(--fs-label);color:var(--text-2)}}
.seg16{{display:grid;grid-template-columns:repeat(16,12px);gap:2px}}
.seg16 i{{display:block;height:20px;border:1px solid var(--line-ctl);border-radius:var(--r-1)}}
.seg16 i.on{{background:var(--text-2);border-color:var(--text-2)}}
.readout{{display:flex;gap:2px;margin:8px 20px 0}}
.rd{{flex:1;height:56px;padding:0 12px;border:0;border-bottom:2px solid var(--line);background:transparent;color:var(--text-2);display:flex;align-items:center;gap:12px;font-size:var(--fs-body);text-align:left}}
.rd .v{{font-weight:var(--w-strong);color:var(--text-1)}}
.rd.sel{{background:var(--sel-bg);color:var(--sel-text);border-bottom-color:var(--sel-bg)}}
.rd.sel .v{{color:var(--sel-text)}}
.bottom{{flex:1;display:flex;align-items:flex-end;gap:16px;padding:12px 20px}}
.params{{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:16px;flex:1}}
.tabs{{height:56px;flex-shrink:0;display:flex;border-top:1px solid var(--line)}}
.tabs button{{flex:1;display:flex;align-items:center;justify-content:center;gap:8px;border:0;background:transparent;color:var(--text-3);font-size:var(--fs-label);font-weight:var(--w-strong)}}
.tabs button[aria-current=page]{{background:var(--sel-bg);color:var(--sel-text)}}
"""
C_SEG = ''.join(f'<i class="{"on" if i < len(CHIP) else ""}"></i>' for i in range(16))
C_READ = ''.join(f'<button class="rd{" sel" if i == 0 else ""}" aria-label="Band {i + 1}, {fmtHz(f)}"><span class="v">{i + 1}</span><span>{fmtHz(f)}</span><span class="v">{sg(g)} dB</span><span>Q {q:g}</span></button>' for i, (t, f, g, q) in enumerate(USER))
C_BODY = f"""<div class="app">
  <header class="top">
    <h1>Tune</h1><span class="sec">Recommended v2, WRX HK</span>
    <div class="grow"></div>
    {seg('EQ mode', ['Linked', 'Front and rear'], 0)}
    {seg('Compare', ['A', 'B', 'Bypass'], 0)}
    <button class="btn">Save</button>
  </header>
  <section class="strip" aria-label="Response at the driver’s seat">
    {PLOT(chip_bars(), f'<div class="over" style="left:12px"><span class="lg"><i></i>Your EQ</span><span class="lg"><i class="spec"></i>Measured at the chip, 16 bands (example levels)</span></div><div class="over" style="right:12px"><span class="nb">Chip rounding error</span><span class="b">±{ERR:.1f} dB</span></div>')}
  </section>
  <div class="slots"><span>Chip bands</span><div class="seg16" role="img" aria-label="5 of 16 chip bands used">{C_SEG}</div><span>5 of 16 used. Band 4, a high shelf, uses 2.</span></div>
  <div class="readout" role="group" aria-label="Bands">{C_READ}</div>
  <section class="bottom">
    <div style="width:220px"><div class="b" style="font-size:var(--fs-title)">Band 1</div><div class="nb">Bell, read from the chip</div></div>
    <div class="params">{PARAMS()}</div>
  </section>
  <nav class="tabs" aria-label="Main">{nav('')}</nav>
</div>"""

for name, title, css, body in [('A', 'Direction A, Cockpit strip', A_CSS, A_BODY), ('B', 'Direction B, Centre stack', B_CSS, B_BODY), ('C', 'Direction C, Segment', C_CSS, C_BODY)]:
    with open(os.path.join(HERE, f'{name}.dc.html'), 'w') as fh:
        fh.write(page(title, css, body))
print(f'chip rounding error {ERR:.2f} dB')
