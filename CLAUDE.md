# Soundstage DSP

## Design standard

The interface follows HighBar 1.1.0 (https://github.com/drGrey32/HighBar) and this repository's `DESIGN.md`.
Read both before you change the interface. HighBar is cloned next to this repository (`../highbar`), not as a
submodule; `DESIGN.md` records the version.

- Binding rules: `../highbar/AGENT-RULES.md`.
- The interactive design is `design/Main.dc.html` (published as the "Soundstage DSP — app design" artifact).
  Change the design there first, then the app (HighBar `process/prototype-parity.md`).
- Before you say "done", run `node ../highbar/checks/highbar-check.mjs --root design` (0 errors) and look at
  screenshots of each changed screen in Dusk and Noon.
- Do not build the APK until the owner says so.
