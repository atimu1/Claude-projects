# Chinese Reader

Android app for the Chinese story reader (web app: https://claude.ai/artifact/EXEmVW6cpRBsFUimoDkgeb).

- Opens the live web app in a Chrome tab, so the app and the web version are always the same:
  every change to the web app shows up in the app the next time it opens.
- Opens the reader automatically on launch (switch to turn this off). Pressing Back returns to the
  app's home screen.
- Update button: checks this repo's `chinese-reader` release and installs a newer APK in place.
  The app checks on every launch, and holds off opening the reader when an update is waiting.
- Sign in to claude.ai in Chrome once; the app uses Chrome's sign-in.

## Install
Releases → **chinese-reader** → `ChineseReader.apk` on the phone.

## Build
`.github/workflows/chinese-reader.yml` builds on every push to `main` that touches `chinese-reader/`.

## Galaxy Watch app (`wear/`)
- Word reminders (buzz + screen on, every N minutes, quiet hours), a word tile, bezel to flip words.
- Knock Knock / double-press → voice lookup: instant offline CC-CEDICT results (built in CI by
  `tools/build_dict.py`), Gemini for whole sentences, Save, and spoken conversation practice (Gemini API key).
- The phone app's Galaxy Watch section sends the key and word list (paste from the reader's
  Words → Copy words for watch). Same applicationId and key as the phone app, which the watch link needs.
- First install with Wear Installer 2 (wireless debugging); after that the watch's Settings → Update.
- Dictionary: CC-CEDICT by MDBG, CC BY-SA 4.0. Word frequencies: jieba (MIT).
