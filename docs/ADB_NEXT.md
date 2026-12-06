# Next ADB session: what to collect

Every technical fact that is still open for Soundstage DSP. The read-only script `tools/adb_next.sh` collects
items S1–S15. Run it on a computer with ADB connected to the head unit. It changes no setting. It asks you to do the
car actions in turn. Commit the output folder (`docs/evidence/<date>/`).

Raw logs can hold personal data (Bluetooth MAC addresses, phone names, location). Remove it before you commit, as
was done for the 2026-12-05 capture.

Already captured on 2026-12-05 (`docs/evidence/`): audio properties (filtered), the top-level audio policy file,
the effects file, `dumpsys audio` and `dumpsys media.audio_flinger` (output in standby), the stock EQ pages, the HK amp
page, and the volume-control logs.

## Items

| # | Spec | How | Why | Open item |
|---|---|---|---|---|
| S1 | Screen size and density | `wm size`, `wm density`, `dumpsys display` (refresh rate), `dumpsys window` (status bar and dock insets) | The design frame is 1333 × 640 dp at an estimated density 240 | HEADUNIT_AUDIO §9.5 |
| S2 | Full system properties and settings | `getprop` (all, not only audio); `settings list system`, `secure`, `global` | Firmware, MCU, Bluetooth type, locale, canbus keys; only the audio subset is captured | — |
| S3 | Versions of the FYT apps | `dumpsys package` for `com.syu.ms`, `com.syu.canbus`, `com.syu.eq`, the launcher | The app must detect a firmware change that moves the IPC codes | — |
| S4 | Volume table, step by step | With the music paused, log while you press steering volume + from 0 to 36, one step a second; then move Settings → Sound volume from 0 to 100 in steps of 10 | Register value for every step and offset (`C32107 writeVolume`). dB per step still needs a measurement | HEADUNIT_AUDIO §9.4 |
| S5 | Every stock sound command | Log while you change each control on every stock EQ page (EQ, field, surround, bass, filters, sub, loudness) | Maps sound cmds 1, 2, 3, 15, 16, 23, 25, 32, 36, 69–71, 83, 84 on the C32107 | HEADUNIT_AUDIO §9.2, PROTOCOL §5 |
| S6 | Delay steps | Log while you change each delay in the stock field page from 0 to the maximum | The raw-to-ms mapping does not match the AK7738 (22 raw shows 1.0 ms) | HEADUNIT_AUDIO §4 |
| S7 | HK amp items | Log while you change every item on the vehicle app's audio page, and while it opens | Confirm updates 112–118 and look for more items (speed volume, surround) | APP_INTEGRATION §4 |
| S8 | When the service rewrites the chip | Log during: reverse gear, a navigation prompt, a phone call, a source change (radio, BT, CarPlay), ACC off and on | The app must re-apply exact filters after each one; the "settings restored" trigger is inferred | APP_INTEGRATION §3, C32107 §4 |
| S9 | Headlight (illumination) signal | Log and `settings list` before and after you switch the headlights on | The Automatic theme follows the dash lights | DESIGN.md |
| S10 | I2C device | `ls -lZ /dev/i2c-*`, `ls /sys/bus/i2c/devices`, `cat /sys/class/i2c-dev/i2c-4/name`, `getenforce` | Who can open `/dev/i2c-4`. A real write test needs a test APK; do it only when you say so | HEADUNIT_AUDIO §9.3, §9.5 |
| S11 | Audio policy include files | `cat` of `primary_audio_policy_configuration.xml`, `usb_audio_policy_configuration.xml`, `r_submix_…`, `bluetooth_…`, volume tables | Output ports and formats; only the top-level file is captured | — |
| S12 | Audio server while music plays | `dumpsys media.audio_flinger` and `dumpsys media.audio_policy` with CarPlay music playing | The capture shows the output in standby; latency and tracks need it active | — |
| S13 | Playback capture for the Media spectrum | Find the CarPlay and Android Auto apps (`pm list packages`); `dumpsys package` of each (`targetSdk`, `privateFlags` with or without `ALLOW_AUDIO_PLAYBACK_CAPTURE`); `dumpsys audio` (players and their attribute flags) while CarPlay plays, then while Android Auto plays | The Media spectrum needs capture of these apps' audio. If an app does not allow it, Media falls back to the 1024-point `Visualizer` | NOTES "Live spectrum" |
| S14 | Chip spectrum register 0xA000 | Log while the stock EQ page with spectrum bars is open and music plays; `which i2cget i2ctransfer`. The script does not read the chip: a read sends a READBACK command on the bus that the service also uses | The Chip spectrum reads 0xA000 every 80 ms; confirm that the stock app reads it and that the levels move with the music | C32107 §1 |
| S15 | Head-unit service package | `pm path com.syu.ms`, then `adb pull` of each APK file it lists (the script does both) | The decompiled EQ code (J1): does the service compute α = sin ω / (2Q/A) or the standard sin ω / (2Q)? The app now assumes the first form (`Eq.SERVICE_ALPHA_SCALED = true`, audit C37). If the code shows the standard form, set the flag to false | C32107 §2.2, HEADUNIT_AUDIO §6 |

## Needs your approval (not in the scripts)

- A test APK to confirm the IPC binding and an I2C write from a normal app (S10). The owner rule: no APK until you
  say so.
- A microphone measurement of the volume steps in dB (S4).
- A direct read of 0xA000 (S14), and a test capture with `AudioPlaybackCapture` (S13): both need a test APK or your
  go-ahead for a bus read from the shell.
