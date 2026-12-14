"""Assemble the artboards from their sources.
- nightdrive/: style.css + _script.part + _msg.part (the message markup); Main.tpl.html takes the Tune blocks from Tune.src.html.
  Outputs: Main.dc.html, Gallery.dc.html (Night drive), NightDrive-Tune.dc.html (the approved concept).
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
out('NightDrive-Tune.dc.html', frame(tune).replace('/*@MSG@*/', msg).replace('/*@STYLE@*/', css).replace('/*@SCRIPT@*/', js))
main = frame(rd('nightdrive', 'Main.tpl.html')).replace('/*@GRAPH@*/', graph).replace('/*@BANDS@*/', bands).replace('/*@MSG@*/', msg)
out('Main.dc.html', main.replace('/*@STYLE@*/', css).replace('/*@SCRIPT@*/', js))
out('Gallery.dc.html', rd('nightdrive', 'Gallery.src.html').replace('/*@STYLE@*/', css))
