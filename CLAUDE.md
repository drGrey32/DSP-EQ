# Soundstage DSP

## Design standard

The interface follows HighBar 4.0.1 (https://github.com/drGrey32/HighBar) and this repository's `DESIGN.md`.
Read both before you change the interface. HighBar is cloned next to this repository (`../highbar`), not as a
submodule; `DESIGN.md` records the version.

- Binding rules: `../highbar/AGENT-RULES.md`.
- The interactive design is `design/Main.dc.html`, built from `design/cockpit/Main.src.html` and
  `design/cockpit/style.css` by `python3 design/assemble.py` (published as the "Soundstage DSP — app design"
  artifact). Change the design there first, then the app (HighBar `process/prototype-parity.md`).
- Components come only from the gallery `design/Gallery.dc.html` (TELL-82). A new component goes into the gallery
  first.
- Before you say "done", run `node ../highbar/checks/highbar-check.mjs --root design` (0 errors) and the browser audit
  on each changed screen in Night and Day, and look at the screenshots, also in grayscale.
- Do not build the APK until the owner says so.

## Design brief: Cockpit strip (TELL-64)

- Colour (OKLCH): page Night 0.18 0.004 70 / Day 0.97 0.004 70; text Night 0.93 0.006 70 / Day 0.20 0.006 70;
  accent green-teal 0.78 0.10 160 / 0.48 0.10 160, for the selected band point, focus and selection marks only;
  caution 0.80 0.13 75, danger 0.70 0.16 25, each only with a triangle or octagon and a word.
- Type: B612 400/700 (B612 Mono for codes only). Sizes 13 axis, 14 label, 16 body, 20 title, 32 value.
- Space 4, 8, 12, 16, 24, 32. Radii 2, 4, 8. Targets 48 px. Two shadows, floating layers only.
- Frame: 1333 × 640 dp, the app area of the 2000 × 1200 panel at density 240 under the FYT status bar and dock.
- Layout: top bar 56; the response strip under it on every screen (232 on Tune and on the auto-tune result, 80
  elsewhere); work area; tab bar 56 at the bottom, Tune at the driver's end.
- Motion: 0 ms for every frequent action; 150 ms for dialogs; 400 ms only for the signature moment (the auto-tune
  result); spectrum redraws only at the data rate.
- Values: each value says its source (read from the chip, calculated, measured, entered). A selected segment is a
  neutral fill with an accent underline, so a view has at most one accent fill.
- Reference: the device facts in `docs/HEADUNIT_AUDIO.md`, `docs/C32107_DSP.md`, `docs/APP_INTEGRATION.md`.

## Commits

Author and committer: `drGrey32 <74193751+drGrey32@users.noreply.github.com>` (HighBar AGENT-RULES).
