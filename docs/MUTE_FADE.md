# Mute button: fade and pause — integration spec (2026-12-17)

Everything the head unit offers for `TODO.md` item 1, gathered for a build. **[R]** read in decompiled `com.syu.ms`
(file:line in `docs/evidence/mute-fade/05_mute_fade_integration.md`) · **[L]** seen live · **[I]** inferred ·
**[V]** to verify in the build.

## 1. Facts

| Topic | Fact |
|---|---|
| Wheel Mute | Resistive key, line A (ADC 59/164/223), learned in `com.syu.steer` as Mute [L] |
| Key hooks | `com.syu.ms` sends **no key broadcast** and has **no key callback** for apps. A learned key runs its function inside ms; an app cannot block ms's own Mute [R] |
| Custom key (633) | ms calls `startActivity(getLaunchIntentForPackage(pkg))`, flags `NEW_TASK \| RESET_TASK_IF_NEEDED`, on the press edge. No extras [R]. `pkg` = main module 0 cmd 185 (Settings → "Control custom application"), stored by ms, loaded at boot [R] |
| Custom key pitfalls | If the chosen app is already on top, ms **switches back** to the previous app instead [R]. Ignored while the reverse camera shows [R]. All keys share a 500 ms gate [R] |
| Media sessions | Only `com.syu.media` (BT music), state null; **"Media button session is null"** [L]. `AudioManager.dispatchMediaKeyEvent` alone does not reach stock sources |
| Pause/play | Main module 0 **cmd 133 `[127]` pause / `[126]` play** goes through ms's per-source router: radio, BT audio, FYT music/video, CarPlay/AA, third-party [R]. Dropped if within 500 ms of the key press [R]. Radio/AUX cannot pause [I] |
| Current source | Main update 0: 1 radio, 2 BT phone, 3 BT audio, 8/9 FYT music/video, 10/15 carlink/third-party [R]. `persist.sys.syu.thirdplayer` empty now [L] |
| States | BT module update 9 = call state; main 12 reverse; 43/50 sleep/ACC; 57/111 voice assistant / nav voice [R] |
| Volume cmd 0 | Saves every value (pref key 380), sends an MCU frame, ramps 500/800/1200 ms writing every 8th frame [R]. **Poor fade tool**; a low value can become the boot volume if ACC goes off mid-fade [R] |
| Mute cmds | cmd 0 −3/−4/−5, cmd 91 and ms's Mute key all use the same slow (~1.2 s) ramp; the key also shows the volume bar [R]. **cmd 92** = instant hard mute, memory only, no timeout [R] |
| Chip volume | 0x0900–0x0904 = master volume on the chip; moved live with the volume (B6→A4→97) [L, `C32107_SURROUND.md`], so volume is on the chip path, not the HK-amp CAN path |
| Soundstage now | `DspService` is a running **foreground service** (pid stays up), standby bucket 10 (active), background allowed [L]. `MainActivity` is the LAUNCHER, `singleTask` |

## 2. Recommended design

1. **Trigger:** learn Mute as **Custom (633)** in `com.syu.steer`; set cmd 185 = `com.soundstage.dsp`.
2. **Entry:** make the LAUNCHER activity a new translucent `KeyEntryActivity` (own `taskAffinity`, `noHistory`,
   `excludeFromRecents`, no UI, `finish()` in `onCreate`). If `getReferrer()` is `com.syu.ms` **[V]** it sends
   `TOGGLE` to `DspService`; otherwise it starts `MainActivity`. Needed because `RESET_TASK_IF_NEEDED` and
   `singleTask` would bring the UI forward.
3. **Toggle in `DspService`** (already bound to ms, already foreground — no cold start):
   - *Fade out* (300 ms): ramp chip 0x0900–0x0904 from the current values to 0 in ~10 steps on the existing
     `chip-i2c` thread (`ChipAccess`), then **cmd 92 on** to hold silence. Nothing saved, no volume bar.
   - At ≥ 520 ms after the press: **cmd 133 `[127]`** (pause). For a third-party source also
     `dispatchMediaKeyEvent(PAUSE)`.
   - *Resume*: **cmd 133 `[126]`**, then **cmd 92 off**, ramp 0x0900–0x0904 from 0 to the stored values in 300 ms.
   - Store the pre-fade register values; never send cmd 0, so ms's saved and boot volume stay untouched.
4. **Guards:** do nothing during a call (BT update 9) or reverse (main 12); on source change, wake or ACC
   (43/50) while paused, re-apply silence or drop the paused state; always clear cmd 92 on resume, app stop and
   service destroy.
5. **Fallback without chip access:** cmd 92 on/off with no fade (instant), plus cmd 133. Or keep the key as Mute and
   react to sound update 3 (ms's own ~1.2 s fade, volume bar shows) with cmd 133 only.

## 3. Expected timing [I, V]

Press → ms (edge) → `startActivity` of the trampoline in the running process: about 50–120 ms → fade starts.
Pause at ~520 ms (ms gate). Cold start (process killed) is much slower; the foreground service makes that rare.

## 4. To verify in the build

- `getReferrer()` value on a 633 launch; trampoline latency (log press time vs. fade start).
- Volume bar does not appear; chip ramp is click-free at 10 steps / 300 ms.
- cmd 92 off restores exactly; ms rewrites 0x0900 on resume (volume change) — the fade-in must win or follow it.
- Pressing Mute while the Soundstage UI is on top switches apps (ms behaviour): document or accept.

## 5. Build status (app 0.3.5, 2026-12-17)

Built as §2, with these choices [I, V]:
- Setting: Sound, Volume, "Mute button fades and pauses"; Fade time 0.0–1.0 s in 0.1 s steps (default 0.3 s; 0 s = an
  instant cut with cmd 92 only). Turning it on sends main cmd 185 = `com.soundstage.dsp`; turning it off sends back the
  value that main update 185 reported before (if any).
- `KeyEntryActivity` is the LAUNCHER activity (translucent, `noHistory`, own `taskAffinity`). Referrer `com.syu.ms` and the
  setting on: it starts `DspService` with `MUTE_TOGGLE` and the press time; otherwise it opens `MainActivity`.
- Fade out: read 0x0900–0x0904, step to 0xFF (`MuteFade.SILENT`, the quietest register value; not checked live) every 20 ms,
  then cmd 92 `[1, 0x5353]`, then at 520 ms after the press main cmd 133 `[127]`.
- Fade in: at 520 ms main cmd 133 `[126]`; write 0xFF to the 5 registers, cmd 92 `[0, 0x5353]`, then step back to the saved
  values. If the service rewrites the registers on the cmd 92 release, the fade-in may jump: check this first (§4).
- Nothing during a call (source 2) or the reverse camera (main update 12). Standby, ACC off, the setting off and the app
  stop write the saved values back and release cmd 92.
- No chip access: cmd 92 and cmd 133 only (no fade).


## 6. Removed (app 0.3.9, 2026-12-18)

Owner test with app 0.3.8: over CarPlay the fade works, but the screen flashes on each press (ms starts the custom
application with `startActivity`). With Soundstage on top, the press switches back to the app before it and nothing mutes
(the pitfall in §1, now seen live [L]). Both are inside `com.syu.ms`; an app cannot change them. The owner decided to
remove the feature (DESIGN.md 10.38). The app releases cmd 92 and puts back the earlier custom application once after the
update. Learn the wheel Mute button as Mute again.
