# C32107 surround and mixer map (owner's unit, 2026-12-17)

Phase 1 (read-only) of the surround mapping. Evidence: `docs/evidence/surround-map/` (index in its `README.md`;
"read N" below refers to that table). Extends `docs/C32107_DSP.md` §2 (cmd 30–33) and §5.

**[P]** proven live (register diff and/or by ear) · **[C]** from the decompiled `com.syu.ms` code, not seen live ·
**[I]** inferred · **[U]** unknown.

## 0. Result in one line

**On this car the chip's RL and RR outputs reach no speaker.** Every speaker, front and rear, is fed by the HK amp
from the chip's **FL/FR pair**. A chip-level "Surround" that writes RL/RR cannot be heard unless the wiring changes
(§5). Phase 2 (write tests) was not run.

## 1. How the map was made

- No `i2ctransfer` on the unit; toybox `i2cget/i2cdump/i2cset` (`/system/bin`, `/vendor/bin`) only do SMBus 8-bit
  register reads and cannot send the chip's read command. Reads came from Soundstage 0.3.1, Settings > Head unit >
  Diagnostics > "Read registers", pulled with `run-as` (the build is debuggable).
- Chip read protocol [C, used live]: write `D0 00 HH LL` (readback pointer 0xD000), STOP, read N bytes. This is the
  only bus write made, and it does not touch audio state.
- Each pass reads 0x0000–0x0BFF twice; registers unsteady between the two are marked and ignored. Seen unsteady in
  the baseline: 0x0707, 0x09D1–0x09D2, 0x0AA7–0x0AA8 (meters / service traffic).
- `adb logcat -s cmd` recorded every IPC update the stock EQ app received (05:23–05:49).

## 2. Registers and bits

| Register | Baseline (read 2) | Meaning | Evidence |
|---|---|---|---|
| 0x0709 bit 7 | 0x00 | Surround enable A (set by cmd 30) | [P] reads 2→3 00→80, 3→4 80→00, with log `32[1]`/`32[0]` |
| 0x0205 bit 5 | 0x05 | Surround enable B (set by cmd 30) | [P] same diffs, 05↔25 |
| 0x0400/01 | 0000 | FL delay, samples, u16 BE | [P] read 13: FL raw 100 → 0x0180 = 384 (8 ms @ 48 k); heard as an image shift |
| 0x0402/03 | 0000 | FR delay | [C] (same format) |
| 0x0404/05 | 0000 | RL delay | [P] read 3: raw 25 → 0x0060 = 96 = 25·384/100 |
| 0x0406/07 | 0000 | RR delay | [P] read 3: raw 22 → 0x0054 = 84 |
| 0x040A/0B, 0x040C/0D | 0000 | RL2, RR2: always a copy of RL, RR | [P] read 3 |
| 0x0408/09 | 0000 | S (sub) delay | [C], never written by the stock app |
| — | — | **Delays are 0 on the chip while surround is off**, whatever the saved values | [P] baseline with saved RL/RR 25/22 reads 0000; read 4 zeroes them again |
| 0x0A00 / 01 / 02 / 03 | A0 ×4 | FL / FR / RL / RR output level; A0 full, 80 mute | [P] reads 5–12 match `C32107_DSP` §2 cmd 3 exactly |
| 0x0A04 / 05 | 80 / 80 | sub / SWR output, muted | [P] baseline |
| 0x0900–0x0904 | B6 | master volume (all five equal) | [P] moved B6→A4→97→A4 with volume changes during the session |
| 0x0905 | A6 | SR volume = nav-mix level; moves with master (B6/A6, A4/9B, 97/92) | [P] |
| 0x0906–0x090B | 77 ×5, 7A | per-channel boost (loudness) | [P] value; meaning [C] |
| 0x0203 bit 3 | 0x00 | surround mode (cmd 31) | [C] only. **Not exposed** in the stock app; not tested |
| 0x0101 / 0x0103 / 0x0109 | 0D / 01 / F0 | source trim / input select / MIXON | [P] values; unchanged by every surround, delay, strength, fade and balance change |
| 0x0202 / 0x0206 / 0x0207 | 88 / 30 / 00 | IIS in/out, DSP4, DSP5 | [P] values; unchanged by every test |
| IIR A/B gain (cmd 33, update 35) | 0 | "Rear surround strength" slider, selector 0x1100 ← 6/7, coef 0x1101 | [P] slider 20→0 between reads 15 and 16: **0 changes in 0x0000–0x0BFF**, so the gain lives only in the coefficient block. **Not audible** at any position (owner) |

No register in 0x0000–0x0BFF looks like a channel matrix: none moved with surround, strength, delays, fade or
balance other than those above.

## 3. Proven by ear (owner, volume low, HK amp fade/balance unchanged)

| Chip state | Heard |
|---|---|
| RL, RR muted (fade full front) | front only |
| **FL, FR muted (fade full rear)** | **nothing** |
| FR, RR muted (balance left) | left front **and left rear** |
| FL, RL muted (balance right) | right front **and right rear** |
| Surround on, FL delay max | image shifts (front delay audible) |
| Surround on/off, all delays 0, strength 20 | slight: off = image to the centre (heard once, weak) |
| Strength min ↔ max, surround on, delays 0 | no noticeable difference |

So: chip FL → HK amp left (front + rear), chip FR → HK amp right (front + rear); chip RL/RR not connected [P].
Soundstage's own fade/balance moves sound front/rear because it goes to the HK amp over CAN
(`Controller.setBalanceFade`), not to the chip.

## 4. Proven, inferred, unknown

**Proven:** cmd 30 = 0x0709 b7 + 0x0205 b5 + delay write; delay format and scale (raw·384/100 in mode 0); delays
zeroed while off; RL2/RR2 mirror RL/RR; cmd 3 → 0x0A00–03 exactly; IIR A/B gain not in 0x0000–0x0BFF; chip RL/RR
outputs not audible on this car; all speakers come from chip FL/FR.

**Inferred:** the slight on/off effect with zero delays comes from the enable bits acting on the front path
(the only other change, the IIR gain, made no audible difference). "Rear surround strength" IIR A/B most likely
filters the rear (RL/RR) path, which explains why it is silent here.

**Unknown:** what 0x0709 b7 and 0x0205 b5 each enable; what IIR A/B take as input (L−R or L+R) and where they feed;
whether coefficient slots 6/7 can be read back through 0x1100/0x1101 (needs a selector write: Phase 2); mode bit
0x0203 b3 live; whether the chip can route any matrix mix to FL/FR; whether the HK amp has unused rear inputs.

## 5. What this means for an app "Surround" feature

1. **As wired, discrete 4-channel surround from the chip is not possible.** Writes to RL/RR (levels, delays, IIR,
   any matrix) are inaudible.
2. Options:
   - **Wiring:** if the HK amp (or the harness adapter) has rear inputs, connect the head unit's rear outputs to
     them. Then re-run step e: fade full rear must be audible before any surround work.
   - **Front-path effect:** width / (L−R) processing inside FL/FR, with the HK amp fade sharing it to the rear. Not
     discrete surround. Needs Phase 2 to find a matrix in the front path, if one exists.
3. Usable now: **front time alignment** (FL/FR delay, 0–8 ms, heard) — only while surround is on.

### Write sequence (for when the rear outputs are connected, or for front delays now)

Order, as the stock driver does it (`C32107_DSP` §4 steps 8–11):
1. Read 0x0709 and 0x0205; set bit 7 and bit 5 (read-modify-write, keep the other bits).
2. Optional: IIR A/B → 0x1100 ← 6 (A) or 7 (B), then 0x1101 ← 4 bytes `round(10^((v−10)/20)·2^27)` BE + 16 zero
   bytes. Re-read 0x1100 before and after (the service uses the same selector with no lock).
3. Delays: 0x0400 FL, 0x0402 FR, 0x0404 RL, 0x0406 RR (+ 0x040A RL2, 0x040C RR2 = same as RL/RR), u16 BE samples,
   ≤ 384 kept by the stock code (more untested).
4. Levels: 0x0A00–0x0A03 (A0 full … 80 mute).

**What `com.syu.ms` overwrites, and when to write again** ([P] where seen in this session, else [C]):
- Any surround toggle or delay edit in the stock app rewrites 0x0709, 0x0205 and every delay [P].
- Any fade/balance edit rewrites 0x0A00–0x0A03 [P]; noise lowering (cmd 81) and mute write 0x80 there [C].
- Volume change: 0x0900–0x0905 (and boosts) [P].
- BT call: surround forced off (delays zeroed), EQ and bal/fade rewritten [C].
- Wake / ACC on / watchdog: full setup (reset 0xFEFE, init table, then surround, IIR, delays from its prefs) [C].
- Re-apply after each of these. Safest: the app sends cmd 30/32/33 through the IPC (persisted by `com.syu.ms` and
  restored at boot) and uses direct writes only for what the IPC cannot express.

## 6. Owner's settings changed during the test

Before: surround off, delays FL 0 / FR 0 / RL 25 / RR 22, strength 0. At the end (log 05:49): surround off, all
delays 0, strength 0. `com.syu.ms` keeps these; put RL 25 / RR 22 back in the stock app if wanted (they have no
audible effect, §3).
