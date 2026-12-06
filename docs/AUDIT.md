# Audit, 2026-12-06

Scope: the interactive design (`design/Main.dc.html` and its sources), its logic (`design/nightdrive/_script.part`),
all screens and start states, against HighBar 4.0.1 and `DESIGN.md`. Night and Day, 1333 × 640.

Method: HighBar static check (`highbar-check.mjs`), browser audit (`highbar-page` audit) on 40 views per theme,
screenshots and grayscale looked at, a script that lists logic values that no screen uses, a walk of each control.

Limit: the repository had no Android app and no backend before this audit. "Backend" here means the design's logic,
which is also the specification for the app.

## Findings register

| ID | Sev. | Screen | Finding | Rule | Fix | State |
|---|---|---|---|---|---|---|
| A1 | S2 | Tune | B and Bypass changed only the label; the graph did not change. B could be chosen with nothing on it | STATE-04, STATE-12 | B shows the preset on B; B is disabled until a preset is loaded to B; Bypass shows the flat response and the media spectrum without EQ; "Back to A" | Fixed |
| A2 | S3 | Tune | Fine steps had logic but no control after revision 6 | Feature parity | "Fine" switch in the band row | Fixed |
| A3 | S3 | Tune | Solo, "Reset all bands" and the chip-result switch had logic but no control | Dead code | Removed. "Flat" preset replaces reset; the chip result line shows by itself when it differs (Exact off) | Fixed |
| A4 | S3 | System, This car | "Change" buttons on the speakers did nothing | STATE-12 | Removed; the speakers are fixed for this car | Fixed |
| A5 | S3 | Several | Switches named only "On" or "Off" for screen readers | A11Y-05 | Each switch has a name (Surround stage, Fine steps, Band on, …) | Fixed |
| A6 | S4 | Logic | About 25 values computed but not shown (legend, readout, notes, source tags, a second EQ-mode list, speaker details) | Dead code | Removed (about 3 kB) | Fixed |
| A7 | S4 | Logic | Loudness and road-noise curves were computed only for removed text | Efficiency | Removed | Fixed |
| A8 | S2 | Tune | No state when the chip does not confirm a write (J2) | STATE-12 | The app shows "Not confirmed by the chip" at the value tile (app spec, `app/README.md`) | In the app |
| A9 | S2 | Presets | Import, QR code, Share and Load calibration open system screens; the result (wrong chip, wrong file) is not designed (J8) | STATE-04 | The app validates the file and shows the reason inline (app spec) | In the app |
| A10 | S3 | Auto-tune | No state for "no microphone connected" (J4) | STATE-04 | The app disables the USB choice with "Not connected" (app spec) | In the app |
| A11 | S3 | Speakers | No state for "HK amp page absent" (update 112 = 0) (J6) | STATE-04 | The app hides the HK amp tab and says why (app spec) | In the app |

## Checked and correct

- Static check: 0 errors, 0 warnings. Browser audit: only the cabin ambient light (approved deviation).
- One primary button per view and per dialog; targets 48 dp; contrast; no text overflow; no console errors.
- Navigation: the rail reaches the six screens from every screen; tabs inside Speakers, Processing and System; the
  start view has no rail and one action; dialogs close with Cancel; Undo restores a deleted band or preset.
- Every value on screen has a control or a source; every caution has a triangle and a word.

## Seen and kept

- The ambient light and the spectrum fill (TELL-01/26) and hidden scroll bars (PLAT-08): owner decisions.
- Example values (system check, volume check, auto-tune result) stay marked as examples in the design.
