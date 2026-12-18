# Overlay Switch

One tap turns off "display over other apps" for every app that has it, so Chrome and other
apps accept taps on permission prompts. Tap again and each app gets back exactly the setting
it had.

- Quick Settings tile "Overlays", a Home Screen widget, a long-press shortcut on the app icon,
  and a notification (while overlays are off) that turns them back on.
- In the app you can untick apps that should never be touched.
- Android doesn't let a normal app change other apps' overlay permission, so this uses
  **Shizuku** to run `appops set <app> SYSTEM_ALERT_WINDOW ignore` (and back) with ADB rights.

## Install
1. Releases → **overlay-switch** → `OverlaySwitch.apk` on the phone.
2. Install **Shizuku** from the Play Store and start it with Wireless debugging (it has to be
   started again after each reboot).
3. Open Overlay Switch → Allow in Shizuku → Add tile to Quick Settings.

If the phone restarts while overlays are off, they stay off until you tap the switch again
(once Shizuku is running).

## Build
`.github/workflows/overlay-switch.yml` builds on every push to `main` that touches `overlay-switch/`.
