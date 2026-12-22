"""Assemble the artboards from their sources.
- nightdrive/: style.css + _script.part + _msg.part (the message markup); Main.tpl.html takes the Tune blocks from Tune.src.html.
  Outputs: Main.dc.html, Gallery.dc.html (Glass, 10.29), NightDrive-Tune.dc.html (the EQ concept).
  Macros @@name@@ in the templates (icons, steppers, Advanced rows) are expanded here.
- cockpit/: superseded design, kept as a record: Cockpit-Main.dc.html, Cockpit-Gallery.dc.html.
Run: python3 assemble.py"""
import os, re
HERE = os.path.dirname(os.path.abspath(__file__))
rd = lambda *p: open(os.path.join(HERE, *p)).read()
def out(name, html): open(os.path.join(HERE, name), 'w').write(html); print('wrote', name)

css = rd('cockpit', 'style.css')
out('Cockpit-Main.dc.html', rd('cockpit', 'Main.src.html').replace('/*@STYLE@*/', css))
out('Cockpit-Gallery.dc.html', rd('cockpit', 'Gallery.src.html').replace('/*@STYLE@*/', css))

css, js = rd('nightdrive', 'style.css'), rd('nightdrive', '_script.part')
# the message markup (header slot or its place in a screen; LAYOUT-14, 2026-12-13): one source, put in at each /*@MSG@*/
msg = rd('nightdrive', '_msg.part')
# the head unit frame around the app area (owner 2026-12-14): status bar above, dock under it; review only
hu_top, hu_bot = rd('nightdrive', '_hu-top.part'), rd('nightdrive', '_hu-bottom.part')
frame = lambda h: h.replace('/*@HUTOP@*/', hu_top).replace('/*@HUBOT@*/', hu_bot)
tune = rd('nightdrive', 'Tune.src.html')
graph = re.search(r'    <section class="card gcard".*?\n    </section>\n', tune, re.S).group(0)
bands = re.search(r'    <section class="card bcard".*?\n    </section>\n', tune, re.S).group(0)
# Glass (10.29): macros for repeated markup in the templates, so each pattern has one source
CAU = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M10.26 6.46Q12 3.5 13.74 6.46L20.24 17.5Q22 20.5 18.52 20.5H5.48Q2 20.5 3.76 17.5z"></path><path d="M12 9.5v3.5M12 17.5v.2"></path></svg>'
IC = lambda d, c='ic': '<svg class="%s" viewBox="0 0 24 24" aria-hidden="true"><path d="%s"></path></svg>' % (c, d)
MAC = {
  'cau': CAU,
  'dan': '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M8.83 2.5H15.17Q16 2.5 16.59 3.09L20.91 7.41Q21.5 8 21.5 8.83V15.17Q21.5 16 20.91 16.59L16.59 20.91Q16 21.5 15.17 21.5H8.83Q8 21.5 7.41 20.91L3.09 16.59Q2.5 16 2.5 15.17V8.83Q2.5 8 3.09 7.41L7.41 3.09Q8 2.5 8.83 2.5z"></path><path d="M12 7v5M12 16.5v.2"></path></svg>',
  'wait': '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 3a9 9 0 1 0 9 9"></path></svg>',
  'none': '<svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="8"></circle></svg>',
  'none2': '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 12h10"></path></svg>',
  'check': '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5 12.5l4.5 4.5L19 7"></path></svg>',
  'check2': '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5 12.5l4.5 4.5L19 7"></path></svg>',
  'minus': IC('M5 12h14'), 'plus': IC('M12 5v14M5 12h14'), 'chevl': IC('M15 6l-6 6 6 6'),
  'chevr': IC('M9 6l6 6-6 6', 'ic chev'), 'chevd': IC('M7 10l5 5 5-5'), 'updn': IC('M8 9.5l4-4 4 4M8 14.5l4 4 4-4'),
  'sw': '<span class="sw" aria-hidden="true"><span class="trk"><span class="knb"></span></span></span>',
  '/adv': '</div></div>',
  # one open menu at the top of the app (10.29.4): a clear layer takes the outside tap; the menu sits at its button
  'menulayer': '<sc-if value="{{mOpen}}" hint-placeholder-val="{{false}}"><div class="mlayer" aria-hidden="true"></div><div class="{{mCls}}" id="{{mId}}" role="menu" aria-label="{{mLabel}}" onKeyDown="{{mKey}}" style="{{mPos}}">'
    + '<sc-if value="{{mLink}}" hint-placeholder-val="{{false}}"><span class="st cau" style="padding:var(--sp-related) var(--sp-control-inset)">' + CAU + 'Link lost: a preset cannot load now.</span></sc-if>'
    + '<sc-for list="{{mItems}}" as="m" hint-placeholder-count="4"><sc-if value="{{m.sep}}" hint-placeholder-val="{{false}}"><div class="msep" role="separator"></div></sc-if>'
    + '<sc-if value="{{m.radio}}" hint-placeholder-val="{{true}}"><div class="mrow" role="none"><button class="mitem" role="menuitemradio" aria-checked="{{m.on}}" tabindex="-1" onClick="{{m.go}}" disabled="{{m.dis}}"><span class="mk"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5 12.5l4.5 4.5L19 7"></path></svg></span><span class="mname">{{m.name}}<span class="mmeta">{{m.meta}}</span></span></button>'
    + '<sc-if value="{{m.bOn}}" hint-placeholder-val="{{false}}"><button class="mitem mb" role="menuitem" tabindex="-1" onClick="{{m.toB}}" disabled="{{m.bDis}}" aria-label="{{m.bAria}}">{{m.bLabel}}</button></sc-if></div></sc-if>'
    + '<sc-if value="{{m.item}}" hint-placeholder-val="{{false}}"><button class="mitem" role="menuitem" tabindex="-1" onClick="{{m.go}}" disabled="{{m.dis}}"><span class="mk"></span><span class="mname">{{m.name}}</span></button></sc-if></sc-for></div></sc-if>',
  # the HK amp wait (J6) and "no HK amp" footer of a section with HK amp rows
  'hkfoot': '<div class="sf" role="status"><sc-if value="{{hkWaiting}}" hint-placeholder-val="{{false}}"><span class="st wait"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 3a9 9 0 1 0 9 9"></path></svg>{{hkWaitText}}</span></sc-if><sc-if value="{{hkGone}}" hint-placeholder-val="{{false}}"><span class="st cau">' + CAU + '{{hkGoneText}}</span></sc-if><sc-if value="{{hkReadOn}}" hint-placeholder-val="{{false}}"><button class="btn" onClick="{{hkRead}}">Read again</button></sc-if><sc-if value="{{noHk}}" hint-placeholder-val="{{false}}"><span class="st cau">' + CAU + '{{noHkText}}</span><button class="btn" onClick="{{openThisCar}}">Open Settings</button></sc-if></div>',
}
def stp(v): return ('<div class="stp" role="group" aria-label="{{%s.label}}"><button onClick="{{%s.dec}}" aria-label="{{%s.decA}}" disabled="{{%s.decOff}}">' % (v, v, v, v)) + MAC['minus'] + ('</button><i></i><button onClick="{{%s.inc}}" aria-label="{{%s.incA}}" disabled="{{%s.incOff}}">' % (v, v, v)) + MAC['plus'] + '</button></div>'
# the rows that open more rows are named after what is in them, never "Advanced" (10.43)
ADV = {'pf': 'Passive filter', 'hu': 'Diagnostics'}
def macro(m):
  k = m.group(1)
  if k.startswith('stp:'): return stp(k[4:])
  if k.startswith('srow:'):
    v = k[5:]
    return ('<div class="li"><span class="lt">{{%s.label}}<sc-if value="{{%s.hasSub}}" hint-placeholder-val="{{false}}"><span class="ls">{{%s.sub}}</span></sc-if></span><span class="lv v num">{{%s.val}}</span>' % (v, v, v, v)) + stp(v) + '</div>'
  if k.startswith('mcrows:'):
    v = k[7:]
    return ('<sc-for list="{{%s}}" as="r" hint-placeholder-count="4"><div class="li"><span class="lt">{{r.k}}<sc-if value="{{r.hasNote}}" hint-placeholder-val="{{false}}"><span class="{{r.noteCls}}">' % v
      + '<sc-if value="{{r.nCau}}" hint-placeholder-val="{{false}}">' + MAC['cau'] + '</sc-if><sc-if value="{{r.nDan}}" hint-placeholder-val="{{false}}">' + MAC['dan'] + '</sc-if>{{r.note}}</span></sc-if><sc-if value="{{r.act}}" hint-placeholder-val="{{false}}"><button class="btn pl" onClick="{{openMicCal}}">Make calibration file</button></sc-if></span>'
      + '<span class="{{r.vCls}}"><sc-if value="{{r.wait}}" hint-placeholder-val="{{false}}">' + MAC['wait'] + '</sc-if><sc-if value="{{r.none}}" hint-placeholder-val="{{false}}">' + MAC['none'] + '</sc-if>{{r.v}}</span></div></sc-for>')
  if k.startswith('adv:'):
    a = k[4:]
    return ('<button class="li adv" aria-expanded="{{adv.%s.exp}}" aria-controls="adv-%s" onClick="{{adv.%s.go}}"><span class="lt">%s</span>' % (a, a, a, ADV[a])) + MAC['chevr'] + ('</button><div class="{{adv.%s.cls}}" id="adv-%s"><div class="advi">' % (a, a))
  return MAC[k]
expand = lambda h: re.sub(r'@@([\w:/]+)@@', macro, h)
out('NightDrive-Tune.dc.html', frame(expand(tune)).replace('/*@MSG@*/', msg).replace('/*@STYLE@*/', css).replace('/*@SCRIPT@*/', js))
main = frame(expand(rd('nightdrive', 'Main.tpl.html'))).replace('/*@GRAPH@*/', graph).replace('/*@BANDS@*/', bands).replace('/*@MSG@*/', msg)
out('Main.dc.html', main.replace('/*@STYLE@*/', css).replace('/*@SCRIPT@*/', js))
out('Gallery.dc.html', expand(rd('nightdrive', 'Gallery.src.html')).replace('/*@STYLE@*/', css))
