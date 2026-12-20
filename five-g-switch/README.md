# 5G Switch

One tap switches mobile data between 5G and 4G LTE.

- Quick Settings tile "5G" (lit = 5G, dark = 4G only), a 1x1 Home Screen widget, and a
  long-press shortcut on the app icon. "Add to Home screen" buttons in the app add the widget, a
  Home Screen shortcut and the tile.
- Appearance: app background and accent colors, widget background, and see-through sliders
  for both the app and the widget. Update button in the app.
- Android only lets system apps change network types, so this uses **Shizuku**: it runs a tiny
  helper (`Root.java`) with shell rights via `app_process`, which turns the 5G (NR) type on or
  off in the "allowed network types" (user reason) for the SIM used for mobile data.

## Install
1. Releases → **five-g-switch** → `FiveGSwitch.apk` on the phone.
2. Shizuku running (start it again after each reboot).
3. Open 5G Switch → Allow in Shizuku → Add tile to Quick Settings.

## Notes
- The phone's own 5G setting and this switch both have to allow 5G. If the tile says
  "Blocked elsewhere", turn the phone's 5G setting on.
- Untested on every phone: some makers may ignore or override this setting.

## Build
`.github/workflows/five-g-switch.yml` builds on every push to `main` that touches `five-g-switch/`.
