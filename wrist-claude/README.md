# Wrist Claude

Ask Claude out loud from a Galaxy Watch (Wear OS) and hear the answer. An unofficial personal app that uses the Claude API.

- **Button:** double-press Home, talk. It opens already listening.
- **"Hey Claude":** detected on the watch itself; nothing is sent anywhere until it hears the call. Experimental: it keeps the
  watch awake, so it turns itself off after a few hours (adjustable) and at 15% battery.
- **Tile:** one big Ask button.
- After an answer it listens a few seconds for a follow-up. Say "that's all" to end, or "Hey Claude" to interrupt.

Two apps with the same name: the phone app holds the settings (keys, model, FX) and sends them to the watch app.

## Setup
Everything is in the phone app's **Setup** tab: keys, putting the app on the watch from Termux, and the button.
The watch app then updates itself: open it, scroll down, Check for update.

## How it works
Microphone → offline detector ([sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx), Apache-2.0) → recording ends at a pause → Groq Whisper →
Claude → the watch's own voice, sentence by sentence. The transcript is checked too: if nobody said "Hey Claude", it stops silently.
Without a Groq key the watch's own speech recognition is used.

`get-voice.sh` downloads the detector files before a build. Keys are never in this repo.

## Tests
- `test/wake.py` measures the detector with 60 made-up voices, noise, and ordinary speech.
- `test/watch.sh` holds whole conversations with the real app on a virtual watch, with sound files as the microphone.
- `test/phone.sh` opens the phone app's tabs.

APKs: Releases → wrist-claude (`WristClaude.apk` for the phone, `WristClaudeWatch.apk` for the watch).
