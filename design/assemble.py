"""Assemble the artboards: put cockpit/style.css into each cockpit/*.src.html (marker /*@STYLE@*/).
Run: python3 assemble.py  -> Gallery.dc.html, Main.dc.html in this folder."""
import glob, os
HERE = os.path.dirname(os.path.abspath(__file__))
css = open(os.path.join(HERE, 'cockpit', 'style.css')).read()
for src in sorted(glob.glob(os.path.join(HERE, 'cockpit', '*.src.html'))):
    name = os.path.basename(src).replace('.src.html', '.dc.html')
    html = open(src).read()
    assert '/*@STYLE@*/' in html, src
    open(os.path.join(HERE, name), 'w').write(html.replace('/*@STYLE@*/', css))
    print('wrote', name)
