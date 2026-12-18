# To do

Open work for Soundstage DSP, newest first. Each item says what, why, and what is already known.

## Mute button: fade out and pause, press again to resume with fade in

**Removed in app 0.3.9 (DESIGN.md 10.38), owner decision 2026-12-18:** the head unit's Custom key flashes the screen over CarPlay and switches apps when Soundstage is on top. The text below is kept as history.

**Asked by the owner, 2026-12-17. Built in app 0.3.5 (DESIGN.md 10.35): Sound, Volume, "Mute button fades and pauses" with Fade time 0–1 s; `KeyEntryActivity` is the launcher entry; the service toggles. Not yet tested on the head unit: see `docs/MUTE_FADE.md` §4 and §5.** The owner must still learn the Mute button as Custom in the stock mapper (step 4 below).

**Wanted:** the steering-wheel Mute button pauses audio from any source with a quick fade out; pressing it again
resumes with a quick fade in.

**Plan (option B, recommended):**
1. Soundstage gets an invisible handler (trampoline activity or exported receiver) that toggles:
   - first press: fade the head-unit volume to 0 over 300–500 ms, then send **pause** through `com.syu.ms`
     (main cmd 133 [127]; Android has no media-button session here); sources that cannot pause (radio, AUX) stay at volume 0;
   - second press: send media **play**, then fade the volume back to the stored level.
2. Fade path (decided, `docs/MUTE_FADE.md` §2): ramp chip 0x0900–0x0904 directly, hold with cmd 92, pause/play with
   main cmd 133 [127]/[126]. Not cmd 0 (saves every step, slow ramp, can become the boot volume).
3. Setting in Soundstage: "Mute button: fade and pause" (design first, HighBar process).
4. Head unit: Settings → "Control custom application" = Soundstage (`com.syu.ms` module 0, cmd 185); in the stock
   mapper (`com.syu.steer`) re-learn the Mute button as **Custom** (keycode 633). Do this only after the build works.

**Known facts:**
- The wheel buttons are resistive, not CAN. Mute is line A, ADC 59 / 164 / 223, now learned as Mute (value 11).
  Full map and learning method: `~/Desktop/headunit_steering_wheel/README.md` on the owner's Mac.
- `com.syu.ms` drops presses within 500 ms of the previous one, so the toggle must accept that.
- Media keys reach stock radio/BT/music directly; other apps only as the active media session. CarPlay/Android Auto
  get media keys only while `sys.carlink.type` > 0 and they are the active source.

**Fallback (option A, no code):** re-learn Mute as Play/Pause (keycode 85) in the stock mapper. No fade, nothing on
radio, and Mute is lost.

**Open questions:** ramp smoothness and overlay of cmd 0 steps; whether "Custom" launches the app fast enough
(target < 150 ms to the start of the fade); behaviour during a phone call (do nothing).
