# 02 - com.syu.ms key pipeline (steering-wheel / panel / CAN keys)

Static analysis of the jadx output in `/Users/Michael/Desktop/headunit_pull/src_ms/sources` (paths below are relative to that folder).
Tags: **[R]** = read directly in code, **[I]** = inferred (names are obfuscated, so meanings come from what the code does).

---

## 0. Big picture

```
           +-------------------- MCU (/dev/ttyS2, 88 55 LEN ... XOR) ---------------------+
 resistive SWC (ADC) ->  MCU learns ADC -> sends "func id" frame 0xC4      --> z0.c.j(func,act) --+
 panel / IR keys      ->  MCU frame 01 00 11 kk / 01 00 10 kk / 01 07 ..   --> z.i.j()/g() ------+--> c.e (central dispatcher, 500 ms gate)
 new-style keys       ->  0x34 kk ll (click/long) / 0x36 kk adc            --> z0.a.z()/t() -----+        |
                                                                                                  |        +--> handlers registered per code (carlink g1.a, ...)
 CAN box (UART canbus) -> j0.<car class> parses CAN key frame -> k0.b0.l0(code,act)               |        +--> default handler c.c.b(code)
                             (props canbus_key_next/_volume swap here; /sdcard/keys/keys.txt remap)|              -> app launch / BT / radio / KeyEvent inject / media key
 framework SYU_SERVICE -> e.h.H0(updateCode 2,[code,act]) -> e.g.G(code 220..262,act) ------------+
```

There are three separate "key code spaces":
* **func id 0..24** (MCU learned SWC) == **framework code 220..262 minus 220** (same handlers in `e/g.java`).
* **CAN key index 0..92** (`k0/b0.java` switch) - its own table, which mostly reuses `e.g.*` handlers.
* **action codes** passed to `c.e.d().c(code)`: these are Android keycodes (3,4,5,6,24,25,82,84,85..90,126,127,187) plus FYT private codes 400-405, 512-643, 1045-1047, >30000.

---

## 1. MCU frames, the key tables, and SWC learning

### 1.1 Receive side (MCU -> ARM), parser `z/i.java`
`z/i.java:426 f(byte[],int,int)` is the per-frame parser. `b2 = bArr[i6]` is the command byte. [R]

| Frame (cmd [sub]) | Where | Meaning |
|---|---|---|
| `C4 ff pp` (-60) | `z/i.java:980-981` | **Learned-SWC key event**: `ff` = func id (0..24, or 35..54), `pp` bit0 = 1 for press. Calls `z0.c.j(ff, (pp&1)!=1 ? 1 : 0)`, so action 0 = DOWN and 1 = UP. [R] |
| `C3 k1 k2 ...` (-61) | `z/i.java:973-978` -> `z0/c.java:k()` | List of keys the MCU has learned (`FF` = none, which clears the list). Pushed to the UI as update 6. [R] |
| `C5 ...` (-59) | `z/i.java:983-986` -> `z0/a.java:n()` | MCU dump of panel-key memory. Written to `/sdcard/steer_config.properties` (keys `Panel_keys`, `Panel_keys_mcu`). [R] |
| `34 kk ll` (52) | `z/i.java:874-892` | New-style steer key: code = `kk+60`. `ll!=1` = long press -> `z0.a.t()` (longClickFuncs). Otherwise short -> `z0.a.z()` (defFuncs). Each looks up a stored action code and calls `c.e.d().c(action)`. [R] |
| `36 kk adc` (54) | `z/i.java:893-899` | ADC value of a new-style key (`kk+60`) -> `z0.c.d()`. [R] |
| `C0 x` (-64) | `z/i.java:785-786` | `z0.c.h(x&1)` -> steer update 5 (flag). [I: purpose unknown] |
| `01 10 ..` | `z/i.java:475-476` -> `n()` `z/i.java:2974-3060` | SWC learning telemetry: `00 v` = live ADC (update 2), `01..0D v` = stored ADC of keys 0..12 (order 6/7 swapped: sub 6 -> key 6, sub 7 -> key 5), `61..6B v` = ADC of keys 16..26, `51..56 v` = 6 config values (update 3), `70 n` = steer event for key `n+15` -> `z0.a.z()`, `80 m` = mode (update 4), `50 v` = `z0.c.a` (only if `t0.b.B4==1`). [R] |
| `01 00 11 kk` | `z/i.java:2252-2395` | **Panel/IR/MCU-direct key table** (below). [R] |
| `01 00 10 kk` | `z/i.java:2114-2250` | Second MCU key table (gated by `g0.c.G==0`). [R] |
| `01 07 10/20/30 ..` | `z/i.java:1405-1488` | Panel phone keys: `10 00` = HANG (c(6)), `10 01` = CALL (c(5)), `20 xx` = BT music play/pause/prev/next, `30 0..11` = dial pad digits. [R] |
| `01 38 ..` | `z/i.java:481-552` | Media keys from MCU: `20` = 85, `30 00/01` = 88/87, `50 10..15` = 85/86/88/87/89/90, `40 n` / `50 0..9` = preset `n`. [R] |

**Table `01 00 11 kk` (`z/i.java:2258-2392`)** [R]

| kk | Action |
|---|---|
| 0x01 | c(3) = Android HOME |
| 0x02 | u.y = open Settings (com.syu.settings) |
| 0x03 | u.V0 = Date settings |
| 0x04 | u.u = touch calibration |
| 0x06 | t0.d.u1 -> c(4) = BACK |
| 0x10 | mt.z0(1008) [I: CAN/car-info action] |
| 0xDD | t0.d.r1(1) |
| 0x12-0x16 | 85 play/pause, 88 prev, 87 next, 90 FF, 89 REW |
| 0x17-0x1F | 578-586 [I: forwarded as private codes] |
| 0x20 | 528 = phone app / hands-free (u.Z0) |
| 0x21 | u.y0 = KEYCODE_APP_SWITCH (187) |
| 0x22 | t0.d.q1 -> u.h = launcher home |
| 0x24 | u.O = voice (com.syu.voice) |
| 0x25 | u.v = canbus app |
| 0x26-0x2A | 601, 591 front cam, 592 rear cam, 595, 596 |
| 0x2B | 568 (x0.h.V(2)) |
| 0x2C | front-video toggle |
| 0x2D | 621, 0x2E: 590 |

**Table `01 00 10 kk` (`z/i.java:2114-2250`, de-nested)** [R]
`00` -> u.F(500) (delayed open), `01` -> c(513) = radio app, `02` -> u.Y0 = TV, `04` -> u.T0 = navigation (1 s throttle), `05` -> u.S0 = AV-in, `07` -> u.r = BT dial page, `09` -> u.q = BT music, `0B` -> c(589) = music/video, `0C` -> power-state restore, `10` -> c(531) = radio, `20` -> t0.d.D1 = MODE, `31` -> u.H = AIR, `40` -> u.x = car radio (500 ms), `42` -> u.A, `50` -> u.E = DVD (500 ms), `51/52/53/70` -> u.i = music, `71/72/73` -> 538 / 539 / 540, `81` -> u.b1 video, `82` -> u.U0, `83` -> 568, `90` -> 576.

### 1.2 Learned-SWC function table (func id -> handler), `z0/c.java:j()` lines 132-224 [R]
The same handlers are used for framework codes 220+id (`e/g.java:G()` lines 101-258).

| id | fw code | e.g.* | Action |
|---|---|---|---|
| 0 | 220 | r -> c.D | POWER. With the default `e/a.java:d()` setup: short (<500 ms) = **mute** (`t0.d.N1`), held 2 s = **power off** (`t0.d.U1(2)`). Some customer builds replace this (`m0/j.java:110-114`: short = screen off). [R] |
| 1 | 221 | m -> c.H | NAV, short = `u.T0` (opens the navi app set in t0.b.J1) [R] |
| 2 | 222 | k | MODE / source cycle (`t0.d.D1`, 800 ms throttle, `t0/d.java:504`) [R] |
| 3 | 223 | s / direct | PREV: c(88) [R] |
| 4 | 224 | n / direct | NEXT: c(87) [R] |
| 5 | 225 | i -> c.E | short = c(3) HOME [R] |
| 6 | 226 | b | BACK: c(4) [R] |
| 7 | 227 | D | VOL+, auto-repeats (first after 500 ms, then every 100 ms; `e/g.java:21-49,76-86`) [R] |
| 8 | 228 | C | VOL-, repeats the same way [R] |
| 9 | 229 | j | MENU: c(82) [R] |
| 10 | 230 | a | Launcher home (`u.h`, intent `com.syu.home`) [R] |
| 11 | 231 | h -> c.F | short = DVD eject-like (`n0.e.f()`), held 1.5 s = MCU `01 01 22` [R/I] |
| 12 | 232 | l | MUTE (`t0.d.N1`) [R] |
| 13 | 233 | A | c(528) = phone / hands-free [R] |
| 14 | 234 | f | Radio BAND cycle [R] |
| 15 | 235 | u | Recent apps (KEYCODE 187) [R] |
| 16 | 236 | q / direct | PLAY/PAUSE c(85) [R] |
| 17 | 237 | e | AIR or ext-DVR, depending on o0.b.f17332f [R] |
| 18 | 238 | p | CALL / answer c(5) [R] |
| 19 | 239 | z | SEEK+ (source-aware: radio seek, DVD, BT, music/video) [R] |
| 20 | 240 | y | SEEK- [R] |
| 21 | 241 | c | RADIO (open radio, or band switch if the radio is already on top) [R] |
| 22 | 242 | g -> c.G | short = toggle DVD / back to previous app, held 1.5 s = MCU `01 01 22` [R] |
| 23 | 243 | o | canbus module cmd 1003 = 1 on press, 0 on release [I: car voice / PTT pass-through] |
| 24 | 251 | t | RADIO (same as 21) [R] |
| - | 252/259 | d | Mute toggle (`t0.d.N`) [R] |
| - | 253 / 254 | v / w | Music app / canbus app [R] |
| - | 255 | x | HANG-UP (BT `e()` / `y()`) [R] |
| - | 256 / 257 / 258 / 261 / 262 | F | 577 / 572 (AudioDevice) / 545 / 576 (call audio transfer) / 5 [R] |
| - | 244-250 | - | Sets `t0.b.E0 = code` and fires `e.f1769b` [I: custom user keys] |
| - | 260 | E -> c.I | short = HOME c(3), held 2 s = power off [R] |

* **func id 35..54** (`z0/c.java:226-358`): user-assignable. The function is looked up in `learningKeyFuncs` (`b.f18614b.d(id,1)`) and acts on release only. Function table: 3 = 556 backlight, 4/5 = 518/519 app launch, 6 = AV, 7 = BT dial, 8 = BT music, 9 = devicehelper, 10 = TV, 12 = Settings, 13 = Android Settings, 14 = screen-off toggle, 15-27 = BT dial digits 0-9 / * / # (t0.d.P0..b1), 28-32 = `I3(60,n)` = keydirect up/down/left/right/ok, 33/34 = 561/562 = source-aware next/prev, 35 = canbus app, 36 = c(6) hang-up, 37/38 = file manager, 39 = mt.z0(1008), 40 = front video, 41-45 = 590/591/592/595/596, 46 = c(84) SEARCH (radio scan when source=radio), 47 = 563, 48 = 1045 open **com.syu.carlink**, 49 = 539 rear-camera, 50 = 633, 51 = 1046. [R]
* Before dispatch, an optional global interceptor runs: `e.c.f1740a` (`z0/c.java:139`, `e/g.java:121`). This is set per customer (`e/a.java:213`, `m0/j.java:110`). The default one (`e/a.java:91-114`) eats key 220 or any key while the unit is asleep or in standby, and wakes the unit instead. [R]
* Keys are dropped when `t0.b.f17570o==1` (except 243 / 227 / 228 / 220; `e/g.java:105`). [I: reverse-camera state]

### 1.3 SWC learning protocol (ARM -> MCU), `z0/a.java`, `z0/c.java`
All sends go through `z/k.java:463 t(int...)` -> `z.a.f18473b.i(frame)`. [R]

| Send | Code | Meaning |
|---|---|---|
| `C1 01` | `z0/a.java:166-173` | start learning [R] |
| `C1 02` | `:174-183` | stop learning and save (also persists learningKeyFuncs) [R] |
| `C1 03` | `:184-192` | clear all learned keys [R] |
| `C1 04` | `:193-200` | query learned keys (reply `C3 ...`) [R] |
| `C2 kk` | `:203-214` | learn the next press as key/func `kk` (0..24 or 35..54) [R] |
| `01 10 00` / `01 10 01`+`01 10 02` | `:274-292` | mode 0/1 (cmd 2, toggle = 2) [I: legacy ADC learn mode off/on] |
| `01 10 20` / `01 10 21` | `:142-145`, `:431-434` | clear / save legacy ADC table [R] |
| `01 11..1D adc` and `01 80..8A adc` | `x()` `:521-596` | write the ADC value for key 0..12 / 16..26 [R] |
| `01 10 (50+n)` | `z0/c.java:15-21` | `z0.c.a(n)` [I] |
| `35 (k-60)` | `i()` `:244-259` | assign a short-press function to a new-style key [R] |
| `32 (k-60) en` | `h()` `:231-241`, `w()` `:509-519` | enable or disable long press on that key at the MCU [R] |
| `C5 00` | `z0/e.java:84-87` | request the panel-key dump [R] |
| `C6 ...` | `A()` `:91-110` | upload `Panel_keys_mcu` from `/sdcard/steer_config.properties` or `/oem/steer_config.properties` back to the MCU [R] |
| `B1 v` (177) | `z0/c.java:20` | `l1.c.g(177,..)` stores into MCU config [I] |
| MCU memory 146 bytes | `chip/Chip.java:627,1041-1055` | "write/read steer mem Data" (factory / Chip tool path) [R] |

The **SharedPreferences "Steer"** (`/data/data/com.syu.ms/shared_prefs/Steer.xml`, created by `n1/h0.java:47`) stores keys "0" .. "4" [R] (`z0/a.java:387-411`, `444-484`):
"0" = learned ADC per key, "1" = defFuncs (short press, codes >= 60), "2" = learningKeyFuncs (func id 35-54 -> function), "3" = longClickFuncs, "4" = flag "already imported /oem/steer_config.properties".

---

## 2. IPC: module `com.syu.ms.steer` (module 10)

`app/ModuleService.java:29` binds action `com.syu.ms.steer` -> module 10 = `z0/e.java` (log tag "Steer-TRAN"). [R]

**cmd (app -> ms), `z0/e.java:N2()` lines 43-104** [R]

| cmd | args | Effect |
|---|---|---|
| 0 | key | select a key for ADC learning (`c.g`, update 0). Sending the same key again deselects it. |
| 1 | key | store the current live ADC to the key -> MCU `01 xx adc` |
| 2 | 0/1/2 | learn mode off / on / toggle |
| 3 | - | clear (`01 10 20` + wipe prefs) |
| 4 | - | save (`01 10 21` + prefs) |
| 5 | 1/2/3/4 | MCU learn start / stop+save / clear / query (`C1 0n`) |
| 6 | key, func | learn key via MCU (`C2 key`) and remember func |
| 7 | key(16-49), func | assign ADC + function |
| 10 | key(>=60), func | short-press function (`35`) |
| 11 | key, func, en | long-press function (`32`) |
| 12 | 0 / 1 | 0 = request the panel dump (`C5 00`), 1 = import `/sdcard/steer_config.properties` |

**update (ms -> app), `z0/e.java:Y1()` lines 128-162 and `z0/c.java:l()`** [R]
0 = selected key; 1 = (key, adc) x50; 2 = live ADC; 3 = (idx, val) x6; 4 = mode; 5 = `C0` flag; 6 = (key, func-or-state) for the learned list (2 = not learned); 10 = short funcs; 11 = long funcs.
**get (`M1`)**: 0 [key] -> ADC of the key; 1 [i] -> config value i.

**Canbus module (`com.syu.ms.canbus`, module 7, `j0/nt.java`)** [R]
* cmd **1043** [0/1] -> `t0.b.w1` = CAN-key study mode (`j0/nt.java:325-326`). While it is on, every CAN key code is also reported as update **1053** [code] (`k0/b0.java:1419-1421`). This is how the canbus app's "steering wheel key" page sees the raw CAN codes.
* cmd/get **1003** = jt.X (also driven by func 23 / fw 243).

---

## 3. Central dispatcher `c/e.java` + default handler `c/c.java`

### 3.1 Gate and routing (`c/e.java`) [R]
* `c(code)` -> `k(code)`: there is a **global 500 ms rate limit across ALL keys** (`c/e.java:150-161`). It drops to 150 ms only when the same key repeats and that key is one of 25, 24, 569, 570, 4, 3 (`:39-45`). **So a second press of NEXT / PREV / PLAY / CALL within 500 ms of any key is silently dropped** (returns true). [R]
* Handlers registered per code (`a()`/`i()`) are tried first; then the default `c.c.b()`.
* `g1/a.java:337-349`: the **carlink handler** (CarPlay / AA / HiCar) registers for 87, 88, 126, 127, 85, 5, 6, 576, 587, 588, 574, 575. It only acts when `sys.carlink.type>0` (`g1/a.java:155-159`). It forwards via `t0.d.I3(133, code)` to com.syu.carlink (`:310-313`) only when carlink is the active audio source (source D==10/15 and focus = com.syu.carlink), during a CarPlay call, or with HiCar; otherwise `h()` returns true and it does not forward (`:428-444`). For 5/6 it uses the BT call state to choose answer or hang-up. [R]

### 3.2 `c/c.java:b(code)` lines 237-753 [R]
* Pre-check: when the MCU/ACC is off or the unit is asleep, any key = wake (`u(1,0,1)`), and 555 = power. [R]
* **24 / 25** -> internal volume up/down (`x0.h.x0(-1/-2)` + show the volume bar). They are **not** injected as Android keys.
* **3, 4, 19-22, 82, 84(not radio)** -> `q()` = **inject KeyEvent** DOWN, then UP after 80 ms, through `InputManager.injectInputEvent` (reflection, `n1/s0.java:66-67`, flags SOFT_KEYBOARD|FROM_SYSTEM, source 257). `a.i.P(code)` (`a/i.java:242-250`) is the same with mode WAIT_FOR_FINISH. [R]
* **85-90, 126, 127, 130** -> `l(code, source)` (`:907-1103`). This is source-aware, based on `t0.b.D` (current FYT source id):
  * per-source remap table `i()` (`:854-889`, e.g. for source 1 = radio: 87 -> seek, 89/90 -> 561/562, 126 -> 563, 85 -> 84 scan);
  * radio (D=1) -> `v0.d` radio; D=6 -> `c1.d`; D=4 -> DVD `n0.e`; D=2/3 -> BT (`g0.c.f2451b`: p/k/U/i = play/pause/next/prev) or `i0.b` (new BT stack);
  * D=7/8/9 (online / music / video) -> `t0.d.I3(37, source, code)` = broadcast to the FYT apps;
  * **otherwise (third-party apps such as Spotify)** -> `s(code)` = `AudioManager.dispatchMediaKeyEvent(KeyEvent DOWN/UP)` (`:1218-1234`). For old kuwo builds it uses an `ACTION_MEDIA_BUTTON` broadcast instead. [R]
* **5** `g()` (`:766-844`): answer / dial. During ringing it answers; otherwise it opens the BT dial page (`u.r`), or redials when the BT app is on top. It depends on `g0.c.f2468j0` ("key dial handle") and `syu.bt.show.pip`. [R]
* **6** `j()` (`:891-909`): reject or hang-up. [R]
* **587 / 588 / 574 / 575 / 634 / 642 / 643** (`:432-435, 486-501, 692-696, 760-764, 911-916`): **context keys**. Each picks a phone action when a call is ringing or active (BT `g0.c.E` 3/4/5, CarPlay call `t0.i.j3()`, ZLink), and a media action otherwise:
  587 = hang-up(6) / prev(88), 588 = answer(5) / next(87), 574 = hang-up / next, 575 = answer / prev, 634 = answer / hang-up / play-pause(85), 642 = answer / 528, 643 = hang-up / 91 (mute). [R]
* 512-519 / 537 -> launch FYT apps (radio, BT, music, dvd, av, video, ...; `m()` `:1185-1199`). Others: 520 air/dvr, 521 settings, 523 voice, 524 date, 525 navi, 526 calibration, 528 phone, 529 home, 530 canbus app, 531 radio, 532 MODE, 538/539/540 front/rear/right cam, 541 band, 543/544 radio band, 547-553 = keydirect arrows (`I3(60,n)`), 556 backlight, 557 Android settings, 558 screen off, 559 = CAN 1003 pulse, 560 file manager, 561/562 next/prev by source, 568 sound, 569/570 = preset +/-, 571 font scale, 572 AudioDevice, 576 BT audio transfer (phone <-> car), 589 next media app, 590-614/622 -> `I3(135, n)`, 615 rear camera, 616-640 -> `I3(133, code)` (to carlink/apps), 619 HiCar, 1045 **open com.syu.carlink**, 1047 screenshot broadcast, >30000 -> `I3(133, code)`. [R]
* 400-405 = volume step +/-2, +/-3, up, down; 91 = mute. [R]

### 3.3 Long press
* **MCU-learned SWC (C4)**: the MCU sends press and release separately. ms only adds long-press behaviour for vol+/- repeat (fw 227/228) and the `v` timers on codes 220/221/225/231/242/260 (`n1/v.java`; negative = short, under N ms on release; positive = fires after N ms held; `e/a.java:207-235`). Other func ids act on the **press** edge (`i2==0`). There is no per-key user long press for func ids 0-24. [R]
* **New-style keys (0x34)**: the MCU decides short or long; ms runs defFuncs vs longClickFuncs (`z/i.java:874-892`). Long press must be enabled per key with `32 k 1`. [R]
* **CAN keys**: only the vol repeat (`k0/b0.java:1478-1503`, `1521-1566`). Everything else acts on the press edge. [R]

---

## 4. Props and settings that change behaviour

| Prop / setting | Where | Effect |
|---|---|---|
| `persist.fyt.canbus_key_next` | `k0/b0.java:1512-1524, 1649-1662` | **=1 swaps** CAN key 3 <-> 4 (prev <-> next) and CAN key 34 <-> 35 (up <-> down nav). `j0/nj.java:777-786` uses it to swap 574 <-> 575 for one car family. [R] |
| `persist.fyt.canbus_key_volume` | `k0/b0.java:1530-1568` | **=1 swaps** CAN key 7 <-> 8 (vol+ <-> vol-). [R] |
| `/sdcard/keys/keys.txt` | `k0/b0.java:1442-1466, 1893-1926` | **CAN key remap file**, read on every key. Line N (0-based) = the target CAN-table index for CAN key N. Format `N: x` or any line; the last integer on the line is used (`i0()` `:381+`). Unlisted keys keep their own value. Applies to CAN keys only, not MCU SWC. [R] |
| `sys.persist.keydirect` (jt.f7253p) | `j0/nt.java:32` | CAN arrow/OK keys (27-35, 80-82) go to the OEM-style handlers (0) or become Android DPAD 19-22 / ENTER 66 / `I3(60,..)` (1/2, mirrored when 2). [R] |
| `sys.carlink.type` | `g1/a.java:155` | >0 means CarPlay/AA routing of media and call keys is active. [R] |
| `syu.bt.show.pip` | `c/c.java:767` | changes CALL key handling [R] |
| `persist.fyt.androictrldvoice` | `t0/d.java:1405-1425` etc. | for some CAN cars, vol/mute is sent to the car amplifier (`E3 00 94 ..`) unless =1 [R] |
| `persist.fyt.ui.txz` | `n1/u.java:399` | NAV key goes to the TXZ voice UI [R] |
| `ro.syu.panel_key_enable` -> cfg 199 | `l1/c.java:277` | panel key enable [R] |
| `ro.fyt.anykey_boot` -> cfg 158 | `l1/c.java:210` | any key wakes the unit (`t0.b.f17589x`) [R] |
| `Configure.Property.DEBUG_MCU` | `z/i.java:435` | logs every MCU frame ("MCU Data :") [R] |
| `z0.b.f18623k` | `z0/b.java:39` | Steer debug logs; hard-coded false, with no setter found [R] |

No "factory / original car key" switch exists inside com.syu.ms beyond the above. The CAN table depends on the canbus car id, `jt.f7230a` (low 16 bits = 439, high 16 bits = sub-model). For 439, `j0/mt.java:2693-2760` picks one of about 40 parser classes (aj, yg, uf, bg, rf, ...). The exact Subaru class is not yet known. [R/I]

## 5. User-configurable state exposed by com.syu.ms
* `Steer.xml` prefs (section 1.3) through module 10 (the steer app).
* `/sdcard/steer_config.properties`, plus the OEM default `/oem/steer_config.properties` (imported once).
* `/sdcard/keys/keys.txt` (CAN remap).
* `/oem/ble_steers.config` and `/app/ble_steers.config` (`g0/e.java:129-131`): a BLE wireless steering remote config. `h1/d.java:91` has prefs "wireless_steer". [R]

---

## Key findings for "some buttons work, some don't"
1. **The two persist props swap next/prev and vol+/vol-** for CAN-sourced keys. If the unit has both `=1` and a key does the opposite of what it should, set the prop to 0, or the other way round. [R]
2. **500 ms global debounce** in `c/e.java:150`: quick double presses, or pressing a second button soon after the first, are dropped silently. [R]
3. Media keys are **source-routed**. In a third-party app they become `dispatchMediaKeyEvent`, so they only work if that app holds the media session. In CarPlay/AA they are forwarded only when carlink is the active source. [R]
4. For learned SWC, func ids 0-24 are fixed functions (table 1.2). Only ids 35-54 accept arbitrary functions. [R]
5. CAN keys can be fully remapped with `/sdcard/keys/keys.txt`, without the steer app. [R]

## Open questions for live testing
1. Are the Subaru buttons arriving as **C4** (MCU SWC) or as **CAN** (`k0.b0.l0`)? Turn on `DEBUG_MCU` or watch logcat tags `MCU` / `Steer` / `steera` / `key` / CANBUS (`" FinalAnalysisCanbus.CanbusKeyDATA[keyCode] "`) while pressing each button.
2. Full value of the canbus id (high 16 bits) -> which `j0` class parses the Subaru key frame, and its CAN byte -> index table.
3. Does `/sdcard/keys/keys.txt` or `/oem/steer_config.properties` exist? What is in `shared_prefs/Steer.xml`?
4. Do the "not working" buttons show up in logs at all (dropped by the MCU or CAN class), or are they dropped by the 500 ms gate or the `f1740a` interceptor?
5. Value of `sys.carlink.type` and `sys.persist.keydirect`; behaviour of next/prev in CarPlay vs local media.
6. What the Settings "stock buttons" option writes. Likely `persist.fyt.canbus_key_*` or the canbus cmd 1043 study (check the settings and canbus APKs).
