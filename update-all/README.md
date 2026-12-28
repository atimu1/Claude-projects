# Update All

One tap (in the app or on the widget) updates every app in this repo that has a newer build, and
by default it also does that by itself while the phone is idle.

- The app list is `apps.json` in the repo root. The app fetches it at every check, so a new app
  only needs a line there. It needs a release with the tag, the APK and `version.txt`.
- With **Shizuku** running and allowed, updates install with no confirmation.
- Without Shizuku, Android asks once per app. After that it accepts updates for that app quietly,
  because Update All is then its installer. Using an app's own Update button resets that.
- Automatic installs wait until the phone is idle, so no app restarts while in use.
- Only updates apps already on the phone; tap one marked "Not on this phone" to install it.
- The Chinese Reader watch app isn't covered; it updates itself on the watch.

## Build
`.github/workflows/update-all.yml` builds on every push to `main` that touches `update-all/` or
`apps.json`.
