# PyroPhone (was Enigma, Enigmanifesicate, Edge Gestures)

Was "Edge Gestures"; the folder, package name and release tag keep the old name so updates install over the old app. Three binder tabs: Edge Gestures, Panels, Button Mapping.

**Button Mapping:** set what volume presses, holds and combos, power x3, back taps, shakes, a tap spot and other buttons do, separately for screen on and screen off. Screen-off buttons are read through Shizuku (`KeyReader`). `KeyLogic` and `TapLogic` are plain Java and can be tested off the phone.

**Living room TV:** Button Mapping → TV pairs with a Google TV over Wi-Fi (Android TV Remote protocol v2, `AtvLink`, plain Java) and toggles its power. Available as an action, a widget, and its own icon (`TvActivity`) for panels and the Home Screen.

## Edge Gestures

Custom edge-swipe gestures for Android, made to replace the native back gesture.

- Set up any number of **zones** (strips) on the left or right edge: position, length, and **activation width** (2–80 dp).
- Each zone has six gestures: swipe in, swipe up, swipe down, and the "& hold" version of each. Actions: Back, Home, Recents, Previous app, Notifications, Quick settings, Split screen, Screenshot, Lock, Power menu, or open any app.
- **Taps pass through.** A tap, long-press, or a swipe with nothing assigned inside a zone is replayed to whatever is underneath (keyboard keys, buttons at the edge of an app).
- **Keyboard aware.** Per zone: stay put, hide while typing, only show above the keyboard, or move above the keyboard.
- Per-zone color and see-through amount; app colors with a see-through background.
- On/off from a Home Screen widget, a Quick Settings tile, or inside the app. Can turn off in landscape or in chosen apps.
- In-app Update button pulls the newest build from this repo's release.

APK: Releases → edge-gestures. Turn it on in Settings → Accessibility. On Android 13+ a sideloaded app may need App info → ⋮ → Allow restricted settings first.
