# Surround map evidence (2026-12-17, owner's unit, Phase 1, read-only)

Reads: Soundstage DSP 0.3.1, Settings > Head unit > Advanced > "Read registers" (0x0000–0x0BFF, each pass read twice;
`*` = unsteady inside a pass). The app keeps all reads until it stops, so each file holds every read so far; the file
name is the step at which it was pulled (`run-as com.soundstage.dsp cat cache/shared/chip-registers.txt`).
IPC log: `adb logcat -v time -s cmd` from 05:23 to 05:49 (stock `com.syu.eq` echo of every `com.syu.ms` update).
Times are local (−05:00). All changes were made by the owner in the stock EQ app; nothing was written by the agent.

| Read | Time | State / change before this read | File first holding it |
|---|---|---|---|
| 1, 2 | 05:25:50, 05:26:08 | Baseline: surround off, bal/fade 8/8, delays FL 0 FR 0 RL 25 RR 22, IIR A/B 0 | `a-baseline_052730.txt` |
| 3 | 05:28:19 | Surround on (log 05:28:06 `32[1]`) | `b-surround-on-off_052859.txt` |
| 4 | 05:28:44 | Surround off (05:28:35 `32[0]`) | same |
| 5 | ~05:30 | Surround on (05:29:41). Step c (mode) skipped: no mode control in the stock app | `e-fade-balance_053837.txt` |
| 6 | ~05:33 | Fade full front (`8[8,0]`, 05:32:36). Heard: front only. Also a volume change (mute on/off `3[1]/3[0]` 05:32:14) | same |
| 7 | 05:35:07 | Fade full rear (`8[8,16]`). Heard: **nothing** | same |
| 8 | 05:35:38 | Fade centre (`8[8,8]`). Heard: all speakers | same |
| 9 | 05:36:11 | Balance full left (`8[0,8]`). Heard: left front and left rear | same |
| 10 | 05:36:52 | (no change; read repeated) | same |
| 11 | 05:37:13 | Balance full right (`8[16,8]`). Heard: right front and right rear | same |
| 12 | 05:37:29 / 05:38:02 | Balance centre | same |
| — | 05:41–05:44 | Owner tried position presets, delays and the strength slider (log only, no reads) | log |
| 13 | 05:44:31 | Surround on, FL delay 100 (max), others 0 | `f-fl-delay_054615.txt` |
| 14 | 05:44:45 | FL delay 0. Then surround toggled by ear: slight difference, off = image to centre | same |
| 15 | 05:48:34 | Surround on, strength 20 (max) | `d-strength_054907.txt` |
| 16 | 05:48:45 | Strength 0 (05:48:39 `35[16,0]/35[32,0]`): **0 changes** | same |
| 17 | 05:48:54 | Repeat: 0 changes | same |

The diffs are at the top of each file ("Changes from read N−1 to read N").
