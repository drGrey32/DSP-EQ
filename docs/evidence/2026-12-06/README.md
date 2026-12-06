# ADB session 2026-12-06 (app 0.1.2 installed)

## Owner's listening tests (decisive)
- **Left/right routing works on both sides** by ear. The app's system check said "Only the right side plays" twice: a false result (head-unit mic).
- **Head-unit fader (sound cmd 3, fade):** only the **front** speakers are heard. The head unit's rear outputs do not reach the rear speakers.
- **HK amp fade (canbus module 7 cmd 1 item 3):** moving it to the rear makes the rears louder. **Front/rear is controlled by the HK amp only.**

## App system check (head-unit microphone, not at the driver's head)
| # | Check | Run 1 | Run 2 |
|---|---|---|---|
| 1 | Left and right routing | Only the right side plays | same (wrong, see above) |
| 2 | Head-unit fader | 4.1 dB | 10.8 dB (only fronts play) |
| 3 | Head-unit sub output | HK amp makes the sub signal | same |
| 4 | HK amp step size | ~0.1 dB/step | ~0.3 dB/step |
| 6 | Effects on CarPlay / Android Auto | reach the output | same |
| 7 | Delay calibration | 1.136 ms/step | 0.648 ms/step |
| 8 | EQ model check | ±4.8 dB | ±3.0 dB |
Items 2, 4, 7, 8 are not repeatable with this mic: do not change constants from them.

## ADB_NEXT items collected (read-only)
- S1: 2000×1200, density 240.
- S10: SELinux permissive; `/dev/i2c-4` is `crw-rw-rw-` (any app can open it). 0x40 is not in sysfs (no kernel driver bound), as expected.
- S13: Android Auto (`gearhead`, targetSdk 37) allows playback capture. **CarPlay (`com.syu.carlink`, targetSdk 23) and `net.easyconn` (28) do not** → Media spectrum falls back to the coarse analyser with CarPlay.
- S14: `i2cget`, `i2cdetect` present; `i2ctransfer` absent.
- Full getprop/settings/dumpsys were captured but kept off the repo (personal data).

`screens/`: every app screen and tab.
