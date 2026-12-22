# Soundstage DSP

## Design standard

The interface follows HighBar (in `highbar/`, a git submodule pinned to one version; the version is in
`highbar/VERSION`) and this repository's `DESIGN.md`. Read both before you change the interface.

@highbar/AGENT-RULES.md

- The interactive design is `design/Main.dc.html`, built from `design/nightdrive/Main.tpl.html`,
  `design/nightdrive/Tune.src.html`, `design/nightdrive/_script.part` and `design/nightdrive/style.css` by
  `python3 design/assemble.py` (published as the "Soundstage DSP — app design"
  artifact). Change the design there first, then the app (HighBar `process/prototype-parity.md`).
- Components come only from the gallery `design/Gallery.dc.html` (TELL-82). A new component goes into the gallery
  first.
- Before you say "done", run `node highbar/checks/highbar-check.mjs --root design` (0 errors) and the browser audit
  on each changed screen in Night and Day, and look at the screenshots, also in grayscale.
- Do not build the APK until the owner says so.
- The app is in `app/` (Kotlin, Compose; see `app/README.md`). Check it without an APK:
  `./gradlew :app:compileDebugKotlin :app:externalNativeBuildDebug :app:testDebugUnitTest :app:lintDebug`.
- Get the submodule after a clone: `git submodule update --init highbar`. In a Claude Code cloud session, the HighBar
  repository must be attached to the session too (it is private).
- Turn on the pre-commit check once for each clone: `git config core.hooksPath .githooks`.
- `.claude/settings.json` runs the HighBar check after each edit (`highbar/checks/hooks/post-edit.mjs`).
- `highbar.baseline.json` lists the deviations that `DESIGN.md` records (owner approval 2026-12-06) and the findings
  that were known when the app adopted HighBar 13.4.2. The findings are not fixed yet (owner decision 2026-12-09). Do
  not add a new finding to it to make a change pass.
- HighBar 16 (since 2026-12-11) has two review gates that no script finds. TELL-95: no look that reviewers date more
  than 5 years back, unless `DESIGN.md` records a period purpose that the owner agreed to. TELL-96: before each major
  release and for each new screen type, a blind comparison of each key screen with 4 current top-quality references;
  5–10 people judge, a model only pre-checks; score with `node highbar/checks/cj-score.mjs`.
- Native system components keep their own platform look on Android (PLAT-33); the app's own components follow
  HighBar. List each system component in `DESIGN.md`.
- Each audit request moves the app to the newest HighBar first (step 1 of "How to audit"). To move at another time,
  run the same step 1, or read `highbar/CHANGELOG.md` first, check out the new version in `highbar/`, and
  bump the app version (`versionName` and `versionCode` in `app/build.gradle.kts`).

### How to audit (the owner says "audit", "audit against HighBar" or "release audit")

Always use the HighBar audit pack. Do not read the rule files (`highbar/rules/`, `highbar/agent/rules-compact/`)
to do an audit: the pack holds the rules that apply, as yes/no questions. Read a rule file only when one finding is
not clear.

1. Take the newest HighBar first:
   `git submodule update --init highbar && git -C highbar fetch -q origin main && git -C highbar checkout -q FETCH_HEAD && node highbar/checks/highbar-update.mjs`.
   Do what its last line says. `STATUS same`: audit. `STATUS ready`: bump the app version, run the app tests, commit
   the moved `highbar` pin as "Move to HighBar X", push, tell the owner both versions, then audit. `STATUS blocked`:
   the pinned version is back in `highbar/`; audit with it and give the owner the errors (never add them to the
   baseline). If the submodule cannot be fetched (in a cloud session, the private HighBar repository is not
   attached), stop and tell the owner; if only the update fails, audit with the pinned version and say so.
2. Make the pack and log it:
   - a change: `node highbar/checks/highbar-audit-pack.mjs --since last --out audit-pack.md --log highbar-audits/packs.jsonl`
     (HighBar 17.1 or later; with an older pin, use `--all`)
   - a release audit: the same command with `--all` in place of `--since last`
   - after a fix in the same session: `--after audit-pack.md` (about 2,000 tokens)
3. Follow `highbar/ADOPT.md`, step 6:
   - The auditor writes one worksheet line for every rule of sections 1 and 2 (`<ID> yes|no|n/a <evidence>`), then the
     table `| Rule ID | where | problem | fix |` from the "no" lines. At most 2 changes for each auditor.
   - When the pack splits (`audit-pack-areas/`), give each area file to one subagent on a medium model; the tells area
     and the joined table go to the large model.
   - Then one subagent on a small model reads only the joined table and the rules it cites, and removes each row that
     the code or the screen does not support.
4. Save the final table as `highbar-audits/<date>-<short name>.md` and commit it with `highbar-audits/packs.jsonl`.
   Each quarter, run `node highbar/checks/rule-stats.mjs --log highbar-audits/packs.jsonl --results highbar-audits`
   and give the result to the owner.

## Design brief: Glass (TELL-64; DESIGN.md 10.29, revision 12, 2026-12-16)

Reference: the published design "Soundstage DSP — app design" (https://claude.ai/artifact/27MP4w4jyyzT5nyb7Way8i) and
`DESIGN.md`, 10.29 (it wins over earlier sections). Model: iPadOS 26 (owner decision; deviations in 10.29.8). Before you make
a new screen or a new direction, ask the owner 3 questions: the one task of the screen, the worst-case data, and what the
driver must see at a glance.

- Sections, in this fixed order: EQ, Presets, Sound, Speakers, Settings. Each control is in exactly one place (10.29.2).
  No tabs, no Basic/Full and no "Advanced" row: at font size 1.25 each section shows all its controls in one view
  (10.43); a row that opens rows is named after what is in them (Passive filter, Diagnostics). Auto-tune, System check and
  Volume check open as sheets.
- Shell: a floating glass sidebar on the driver side, icons only (80 dp; radius 28, `--s1`, ring, `--shadow-1`; no app
  name; 64 dp tiles with 28 dp icons, 12 dp apart; the current tile in `--sel-fill` with the icon in the accent; the name as tooltip and for screen
  readers). The version is at the foot of the sidebar, only there. A 48 dp toolbar on each page: the title at the
  left (on EQ the preset name as a title menu), the message in the free middle (on EQ in the top row of the graph, 10.43), the page's capsule controls at the right
  (EQ: Undo, A | B | Bypass, Auto-tune, Save).
- Content: inset grouped sections (`--s1`, radius 24, rows 48/64 with inset hairlines), at most two columns, one scroll a
  page; EQ does not scroll up to font size 1.3: graph well on top (as large as possible), the bands area below after one
  hairline. The car drawing has the front at the top.
- Components: iOS stepper capsule (104 × 48), iOS switch (52 × 32), segmented control with a sliding thumb, capsule
  buttons (one primary per view), pop-up buttons, menus that grow from their button, page sheets, alerts.
- Colour (OKLCH): page Night 0.15 0.004 265 / Day 0.94 0.004 265; surfaces Night 0.225 / 0.27 / 0.33 (C ≤ 0.010);
  text Night 0.94 / 0.80 / 0.72; accent blue 0.70 0.15 252 for rings, lines, focus and the selected item, fill
  0.54 0.184 256 for the one primary button and switches that are on; band colours `--b1` to `--b8` identify bands only;
  caution and danger each only with a triangle or octagon and a word.
- Type: Inter 4.1 with `cv05` `cv08` `ss03` (SF Pro may not ship on Android), and `tnum` only on numbers; weights
  450 / 560 / 700. Sizes 15 caption, 18 body, 22 heading, 28 sub-value, 40 value.
- Space 4, 8, 12, 16, 24, 32. Radii 12, 18, 24, 28 and round. Targets 48 dp. Two shadows, only on floating layers
  (sidebar, menu, sheet, alert, switch knob, segmented thumb).
- Frame: 1333 × 640 dp, the app area of the 2000 × 1200 panel at density 240 under the FYT status bar and dock.
- Depth: the cabin ambient light follows the music loudness (slow attack 0.08, release 0.02; still with reduced motion
  and with no music). Gradients only on the page light and the spectrum fill.
- Motion: springs with no overshoot: `snap` 0.25 s (segmented thumb, switch knob, press scale 0.97, chevrons), `smooth`
  0.35 s (sheets, menus, alerts), page change instant (no crossfade). The result shows in the first frame; graph drags
  are 1:1 with no animation. Reduced motion: 150 ms crossfade; Motion Off: none.
- Text: no line that repeats what the screen shows or the user knows (10.29.7): no keys, no range lines, no "Used with"
  lines, no reasons under off buttons. Cautions, errors, guesses and the age of held values stay.
- Toast: only for Undo after a destructive action, in the toolbar message slot (never over a control). Every other message
  is inline at its cause (STATE-12, STATE-13).
- Reference: the device facts in `docs/HEADUNIT_AUDIO.md`, `docs/C32107_DSP.md`, `docs/APP_INTEGRATION.md`.

## Commits

Author and committer: `drGrey32 <74193751+drGrey32@users.noreply.github.com>` (HighBar AGENT-RULES).
