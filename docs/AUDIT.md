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
| A8 | S2 | Tune | No state when the chip does not confirm a write (J2) | STATE-12 | The app shows "Not confirmed by the chip" at the value tile (app spec, `app/README.md`) | Done in the app |
| A9 | S2 | Presets | Import, QR code, Share and Load calibration open system screens; the result (wrong chip, wrong file) is not designed (J8) | STATE-04 | The app validates the file and shows the reason inline (app spec) | Done in the app |
| A10 | S3 | Auto-tune | No state for "no microphone connected" (J4) | STATE-04 | The app disables the USB choice with "Not connected" (app spec) | Done in the app |
| A11 | S3 | Speakers | No state for "HK amp page absent" (update 112 = 0) (J6) | STATE-04 | The app hides the HK amp tab and says why (app spec) | Done in the app |

## Checked and correct

- Static check: 0 errors, 0 warnings. Browser audit: only the cabin ambient light (approved deviation).
- One primary button per view and per dialog; targets 48 dp; contrast; no text overflow; no console errors.
- Navigation: the rail reaches the six screens from every screen; tabs inside Speakers, Processing and System; the
  start view has no rail and one action; dialogs close with Cancel; Undo restores a deleted band or preset.
- Every value on screen has a control or a source; every caution has a triangle and a word.

## Seen and kept

- The ambient light and the spectrum fill (TELL-01/26) and hidden scroll bars (PLAT-08): owner decisions.
- Example values (system check, volume check, auto-tune result) stay marked as examples in the design.

## App audit (2026-12-06)

The app (`app/`, Kotlin and Compose) was written from the design and the docs, then checked without an APK:
compile, native build (arm64-v8a, armeabi-v7a), 11 unit tests, Android Lint (0 errors).

| ID | Sev. | Finding in the app code | Fix | State |
|---|---|---|---|---|
| B1 | S2 | Every EQ edit sent the EQ-mode command; the service then rewrites all 16 bands | Send the mode only when it differs from the service's value | Fixed |
| B2 | S1 | The volume check could leave the volume at 36 when the starting volume was not known | Refuse to start until the volume is known; always restore it | Fixed |
| B3 | S1 | An HK amp stepper pressed before the amp reported its values sent volume 0 | No HK command from an unknown value | Fixed |
| B4 | S3 | The microphone spectrum started without the microphone permission | Ask first | Fixed |
| B5 | S3 | Test signals change the head-unit source without a word | The volume-check dialog and the level step say so | Fixed |
| B6 | S2 | The PCM spectrum moved 16384 values for each sample | Circular buffer | Fixed |
| B7 | S3 | "Not confirmed by the chip" used the chip band number; with shelves (two chip bands) it could mark the next band | Each chip band keeps the number of its user band | Fixed |

Not checked: the Compose screens were not rendered (no device or emulator here). The design screenshots are the
reference; check the app screens on the head unit at the first install. Differences from the design are listed in
`app/README.md`.

### Second pass: missing features (2026-12-06)

Added road-noise compensation (GPS speed), exact gain for media (24-band pre-EQ of the residual), the 8 acoustic
system checks, This car (speakers, amplifier, passive filter calculator), QR codes for presets. Screen tests
(Robolectric, 12 screens at 1333 × 640 dp) render without errors; the band list was widened after the first
screenshots cut the gain value. First debug APK built for the owner.
