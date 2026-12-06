# Soundstage DSP

## Design standard

The interface follows HighBar 4.0.1 (https://github.com/drGrey32/HighBar) and this repository's `DESIGN.md`.
Read both before you change the interface. HighBar is cloned next to this repository (`../highbar`), not as a
submodule; `DESIGN.md` records the version.

- Binding rules: `../highbar/AGENT-RULES.md`.
- The interactive design is `design/Main.dc.html`, built from `design/nightdrive/Main.tpl.html`,
  `design/nightdrive/Tune.src.html`, `design/nightdrive/_script.part` and `design/nightdrive/style.css` by
  `python3 design/assemble.py` (published as the "Soundstage DSP — app design"
  artifact). Change the design there first, then the app (HighBar `process/prototype-parity.md`).
- Components come only from the gallery `design/Gallery.dc.html` (TELL-82). A new component goes into the gallery
  first.
- Before you say "done", run `node ../highbar/checks/highbar-check.mjs --root design` (0 errors) and the browser audit
  on each changed screen in Night and Day, and look at the screenshots, also in grayscale.
- Do not build the APK until the owner says so.
- The app is in `app/` (Kotlin, Compose; see `app/README.md`). Check it without an APK:
  `./gradlew :app:compileDebugKotlin :app:externalNativeBuildDebug :app:testDebugUnitTest :app:lintDebug`.

## Design brief: Night drive (TELL-64)

- Colour (OKLCH): page Night 0.15 0.004 265 / Day 0.94 0.004 265; surfaces Night 0.215 / 0.27 / 0.33 (C ≤ 0.010);
  text Night 0.96 / 0.80 / 0.72; accent blue 0.70 0.15 252 for rings, lines, focus and the selected item, fill
  0.54 0.19 256 for the one primary button; band colours `--b1` to `--b8` identify bands only; caution and danger each
  only with a triangle or octagon and a word.
- Type: Inter 4.1 with `cv05` `cv08` `ss03` `tnum`; weights 450 / 560 / 700 (`--fw-*`). Sizes 15 caption, 18 body,
  22 heading, 28 sub-value, 36 title, 40 value.
- Space 4, 8, 12, 16, 24, 32. Radii 12, 18, 24, 28 and round. Targets 48 dp (buttons, steppers, switches; segments 44 inside a 48 track).
  Two shadows, only on floating layers (dialog, toast, switch knob). No card fills and no card shadows.
- Frame: 1333 × 640 dp, the app area of the 2000 × 1200 panel at density 240 under the FYT status bar and dock.
- Layout: rail on the driver side (plain icons with labels; only the current screen in a filled tile); header 48 with
  the preset chooser, A/B/Bypass and Save (no visible title: the rail names the screen); the work area open on the page, at most two regions split by one hairline
  and 24 dp. Tune: graph well on top (as large as possible), bands area (133) below after one hairline.
- Depth: the cabin ambient light follows the music loudness (slow attack 0.08, release 0.02; still with reduced motion
  and with no music). Gradients only on the page light and the spectrum fill; wells are solid (recorded in `DESIGN.md`).
- Motion: 0 ms for every frequent action; 150 ms for dialogs; 400 ms only for the signature moment (the auto-tune
  result); spectrum redraws only at the data rate.
- Toast: only for Undo after a destructive action, in the header slot (never over a control). Every other message is
  inline at its cause (STATE-12, STATE-13).
- Text: a clear label needs no description. No source tags, notes or help lines, except where the value is an example,
  calculated, or a caution. One primary button per view and per dialog.
- Reference: the device facts in `docs/HEADUNIT_AUDIO.md`, `docs/C32107_DSP.md`, `docs/APP_INTEGRATION.md`.

## Commits

Author and committer: `drGrey32 <74193751+drGrey32@users.noreply.github.com>` (HighBar AGENT-RULES).
