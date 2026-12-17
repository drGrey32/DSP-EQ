# 05 - Mute button -> fade + pause / play + fade (Soundstage integration)

Static analysis of `com.syu.ms` (jadx, `/Users/Michael/Desktop/headunit_pull/src_ms/sources`, paths relative to it).
Builds on `02_ms_key_pipeline.md` (not repeated). **[R]** read in code, **[I]** inferred, **[V]** verify live.

---

## 1. KEYCODE_CUSTOM 633: what ms does

Path for a learned resistive key (C4 frame):
`z0/c.java:j(id, act)` -> learned func id 35..54 with stored function **50** -> `eVarD.c(633)` (`z0/c.java:370-371`) [R].
The switch runs only when `i3 == 0`, which is the **press** edge (`z0/c.java:228`; C4 bit0=1 -> act 0, report 02 §1.1) [R].

`c/e.java:c(633)` -> 500 ms global gate `k()` (`c/e.java:150-161`) -> no registered handler -> `c/c.java:b()`
-> `case 633: t0.i.k3().Y3()` (`c/c.java:501-502`) [R]
-> `Y3() { u.R0(this.f17695q); }` (`t0/i.java:2229-2231`) [R]
-> `n1/u.java:353-371 R0(pkg)` [R]:
```
if (t0.b.f17570o != 0 || empty(pkg)) return;          // reverse camera active -> ignored
if (!T(pkg)) { g(pkg); return; }                     // T = topPackage.startsWith(pkg)  (u.java:390-395)
if (pkg.equals(X0())) { go back to last app r0(), or c.e.d().b() + a.i.z() (home) }   // TOGGLE
```
`g(pkg)` (`n1/u.java:704-728`) [R]: `getLaunchIntentForPackage(pkg)`, flags `0x10200000`
(= `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_RESET_TASK_IF_NEEDED`, `u.java:123-125`), `App.c().startActivity()`.
Then, if a BT call is active (`g0.c.G == 1` or `g0.c.f2474m0`), it shows the BT PiP (`t()`).

So: **it is a plain launch of the package's launcher activity. No broadcast, no service, no extras, no special
action** [R]. Consequences [I]:
- Soundstage cannot tell "launched by Mute" from "launched by the user" via the intent. Use `Activity.getReferrer()`
  (on Android 14 it is the launching package, `com.syu.ms`) [I][V].
- With `RESET_TASK_IF_NEEDED`, if a Soundstage task already exists, Android just brings that task forward; the
  launcher activity is **not** re-created and gets no `onNewIntent` unless it is the task root with
  `singleTask/singleInstance`. Make the launcher entry a dedicated, translucent, `noHistory`,
  `excludeFromRecents`, own-`taskAffinity` trampoline that calls `finishAndRemoveTask()` in `onCreate()` and opens the
  real UI (separate task) only when the referrer is not `com.syu.ms` [I].
- If Soundstage's UI is the top app when Mute is pressed, ms does **not** launch it; it switches back to the previous
  app (toggle branch) [R]. The trampoline is never on top (it finishes at once), but the main UI can be. `T()` compares the package name, so with the
  Soundstage UI in front Mute = "go back to the previous app" and no toggle happens [R]. Accept, or treat main
  update 138 (foreground activity changed right after Mute) as a toggle in the UI [I].
- Cost: `X0()` calls `getRunningTasks(2)` (`u.java:460-466`), then `startActivity`. Expect ~50-120 ms to `onCreate`
  if the Soundstage process is already alive (keep a foreground service bound to ms), 300-800 ms cold [I][V].

**Where cmd 185 is stored** [R]:
- set: main module 0 cmd 185 `strs[0]` -> `H3(str)` (`t0/i.java:1274-1278`). `H3` rejects the value unless the
  package is installed (`u.l0`) and stores it with `l1.c.f(Process.VPN_UID /*1016*/, str)` then emits main update 185
  (`t0/i.java:423-430`).
- load at boot: `Configure.Property.CUSTOM_APP` default, then `l1.c.d(1016, default)` (`t0/i.java:1449-1451`).
- read: main update/get 185 returns the string (`t0/i.java:2157-2159`).

**What delays or blocks it**
| Gate | Where | Effect |
|---|---|---|
| global 500 ms gate across all keys | `c/e.java:150-161` | 2nd press within 500 ms of **any** key (or any IPC cmd 133) is dropped [R] |
| reverse camera (`t0.b.f17570o`) | `z0/c.java:127` (if `t0.b.l2`), `u.java:354` | dropped [R] |
| asleep / standby / ACC off | `c/c.java:268-290`, interceptor `e/a.java:91-114` | key only wakes the unit [R] |
| `e.c.f1740a` interceptor | `z0/c.java:139` | customer-specific; default eats keys while asleep [R] |
| Soundstage on top | `u.java:362-370` | toggles back instead of launching [R] |
| BT call | `u.java:717-722` | still launches, then shows BT PiP over it [R] |

## 2. Better hooks than an activity?

- **No key broadcast**: the only key intents ms sends are customer-specific `com.microntek.irkeyDown` (DAB plugin
  and a few `m0/*` customer classes, `plugins/DabDev.java:74`) and `ACTION_MEDIA_BUTTON` for old kuwo [R].
- **No callback for every key.** Handlers in `c/e.java` are in-process only (`a()/i()`), no IPC registration [R].
  Steer module 10 updates are learning data only (02 §2) [R].
- **Main update 133 [code]** echoes keys **616-618, 621, 623-632, 635-637, 639, 640** to every module-0 callback
  (`c/c.java:470-492`) [R]. 633 is **not** in that list, and a learned resistive key can only produce the fixed
  function set (`z0/c.java:226-378`, only 633 is "custom") [R]. So no learned key reaches update 133 [R].
- **Intercept / consume**: not possible from an app. Learning the key as Custom (633) is itself the way to stop ms's
  own mute, because 633 does nothing else [R].
- **Zero-code alternative (option C)**: leave the key as Mute and register for **sound update 3** (mute state,
  `x0/h.java:740`). ms mutes with its own ramp (see §3) and shows the volume bar (`t0/d.java:1424` `k0()`); the app
  sends pause when 3 becomes 1 and play when it becomes 0. No launch latency, but ramp length is not under our control
  (~1.2 s at normal volume) and the OSD appears [R/I].

## 3. Volume / mute primitives (sound module 4)

`x0/j.java:N2` [R]:
| cmd | Code path | Ramp | OSD | Persists |
|---|---|---|---|---|
| 0 `[v 0..36]` | `h.x0(v)` -> `w0` -> `y0` (update 2) -> per-source store `j.m3` -> `l1.c.e(380,v)` (`x0/j.java:863-871`); MCU frame `231 v 0`; then `x0(-4)` unmute (`x0/h.java:1544-1548`) | chip: `C32107.C1` ValueAnimator, `|Δ|<2` direct, `≤3` 500 ms, `≤5` 800 ms, else 1200 ms; only every 8th frame written (`C32107.java:486-540`, `AudioDevice.java:148,497-511`) | no (only `-6` shows, `-7` hides) [R]; other apps listening to update 2 may [I] | **yes, every call** [R] |
| 0 `[-3]/[-4]/[-5]` | mute on / off / toggle -> `b0()` -> mask 128 (`x0/h.java:1511-1531,737-746`) | ramped via `S()`->`v0(true)`->`u0()`->`z1(0)` -> `C1` (same durations) [R] | no | `f18343i` memory + MCU `1 0 161/160` [R] |
| 91 `[on,id]` | bitset -> mask 16384 (`x0/j.java:174-189`) | ramped (as above) [R] | no | memory only |
| 92 `[on,id]` | `h3` -> `AudioDevice.d0()` + mask 32768 (`x0/j.java:799-813`) | **on = instant** `D1(n1(0))` (`AudioDevice.java:1683-1700`); off = `u0()` restore, likely instant because the logical volume did not change [I] | no | memory only, no timeout |
| 9/10/11 nav mix, `c0()` duck | `SYSTEM_VOLUME_DUCK` / `lsecVol` (`x0/h.java:749-765`) | for Android nav streams only | - | yes |

**How ms itself mutes on the Mute key** [R]: func 12 -> `t0.d.N1()` -> for our car id (0xBE01B7, not in the list
at `t0/d.java:1397-1414`) `x0.h.k0()` (**shows the volume bar**) + `x0(-5)` toggle -> ramped mute (1.2 s at volume >5).

**Which gives the best 300 ms fade** [I]:
1. **Best: direct I2C ramp of 0x0900-0x0904** (layer C, `C32107_DSP.md` §5): read current value, write 15 steps over
   300 ms (all five regs together, as ms does in `C32107.D1`), toward 0x00B4/mute value; nothing is persisted, no OSD,
   no MCU traffic. ms overwrites these regs on volume change, source change, call, nav mix, reverse, wake (§4 of
   that doc) - re-assert while "paused". Fade-in: send play, then ramp from mute back to the saved register value.
2. **Fallback: cmd 0 stepping** one index per 20-30 ms (each `|Δ|=1` is written directly, no animator). Drawbacks:
   every step is persisted and sent to the MCU; if ACC goes off mid-fade or while paused, **0 (or a low value) is
   saved as the boot volume**; 36 coarse steps (~2 dB each at the top). Must restore with one `cmd 0 [saved]`,
   which itself ramps 500-1200 ms (fine as a fade-in but not 300 ms).
3. cmd 92 as a **backstop only after the fade reached silence** (instant, not persisted). Always send `[0,id]` on
   resume, on service destroy and on error. Do not use it for the fade itself (it is a hard cut) [R].

**HK amp caveat** [R/I]: `x0/h.java:1451-1470` - if `jt.f7250m != 0` the volume goes to the CAN amp
(`jt.f7236d.O2()`) instead of the chip. On the owner's car check `jt.f7250m` (HK amp volume update 7/113 moving with
the knob) [V]. If set, chip regs still attenuate but the logical volume lives in the amp.

## 4. Pause / play per source

- Source id: **main update 0** = `t0.b.D` (1 radio, 2 BT phone, 3 BT audio, 4 DVD, 5 AV/AUX, 6 TV, 7 online,
  8 FYT music, 9 FYT video, 10/15 carlink/third-party) - emitted by `t0/d.java:3802-3812`, also prop `sys.app_id`.
  Third-party player package: `persist.sys.syu.thirdplayer` (`t0/a.java:241-254`) [R].
- ms routing of 85/126/127 (`c/c.java:1005-1235`) [R]: radio -> `v0.d` (126/127 remapped by table `i()`; radio has
  no real pause - stay silent); BT audio -> `g0.c.f2451b.v()` play / `.D()` pause / `.p()` toggle or new stack
  `i0.b.J()/I()/K()`; DVD -> `n0.e.o()/n()`; 7/8/9 -> update 37 `[src, code]` to FYT apps; others ->
  `AudioManager.dispatchMediaKeyEvent` (`c/c.java:1295-1311`). Carlink handler `g1/a.java` takes 126/127/85 first
  when carlink is the active source (02 §3.1).
- **An app can drive this exact router**: main module 0 **cmd 133 `[code]`** -> `c.e.d().c(code)`
  (`t0/i.java:1036-1039`) [R]. This reaches radio, BT A2DP/AVRCP, FYT music/video, CarPlay/AA and third-party apps.
  Caveat: it goes through the 500 ms gate - it is **dropped if sent < 500 ms after the Mute press**, and it resets
  the gate so the next wheel key within 500 ms is dropped [R].
- An app's own `AudioManager.dispatchMediaKeyEvent` reaches only Android media sessions (third-party apps, maybe FYT
  music) - not ms radio/BT, which are not media sessions [I].
- Prefer **126/127** (explicit play/pause) over 85 so a missed press cannot invert the state [I].

## 5. States to respect
| State | Signal | Action |
|---|---|---|
| BT call | BT module 2 update **9** = `g0.c.E` (`g0/g.java:521-522`; 3/4/5/7 = call states, `g0/e.java:536-560`); main update 0 = 2 | do nothing |
| reverse | main update **12** (`t0/d.java:411`) | ms already ignores 633; ms attenuates (`AudioDevice.S()` z7) |
| ACC / sleep | main **50** / **43** | abort fade, restore volume / clear 92 before sleep |
| voice / nav voice | main **57** / **111** | do not fade/pause mid-prompt [I] |
| carlink call | `t0.i.k3().j3()` (context keys) | do nothing |

## 6. Risks
- ms recomputes volume/mute (`x0.h.O()` -> `AudioDevice.S()`) on **source change** (`t0/d.java:3808`), call start
  (`g0/e.java:553`), reverse (`t0/d.java:413`), standby flag (`t0/d.java:2148-2150`) and wake (`AudioDevice.run`
  re-setup). Any direct-I2C attenuation is undone then -> re-assert while paused, or accept.
- cmd 0 persists each value (`j.m3` -> key 380); never leave a faded value behind (ACC off mid-fade).
- cmd 92/91 are memory-only with no timeout: a crash while muted leaves the unit silent until reboot - always clear.
- 500 ms gate shared with cmd 133 (see §4).
- With the Soundstage UI on top, Mute switches away instead of toggling (§1).

## 7. Recommended design
1. Head unit: custom app = `com.soundstage.dsp` (main cmd 185); learn Mute as Custom (func 50 -> 633).
2. Soundstage: launcher activity = invisible trampoline (own affinity, translucent, noHistory, finish in `onCreate`);
   if referrer is `com.syu.ms`, post "toggle" to an always-running foreground service that holds the ms binders;
   otherwise open the real UI activity.
3. Pause: ramp 0x0900-0x0904 over 300 ms (fallback cmd 0 stepping), then at t >= 520 ms after the key send
   main cmd 133 `[127]` (third-party sources: also/instead `dispatchMediaKeyEvent(127)` at once); radio/AUX: stay at
   silence. Optional backstop: cmd 92 `[1,id]` after silence.
4. Resume: clear cmd 92; send play (`dispatchMediaKeyEvent(126)` immediately for third-party; cmd 133 `[126]` for
   FYT/BT sources, which needs >= 500 ms after the key - start the fade-in when the play echo/stream starts, or ramp in
   over 500 ms); restore the saved register/volume exactly.
5. Skip when BT call, reverse, voice; reset state on source change / ACC off.
[V] items: referrer value, trampoline latency, `jt.f7250m`, cmd 92 off restore behaviour, OSD on cmd 0.
