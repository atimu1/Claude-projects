# Voice Type

Wispr Flow-style dictation for Android.

- A mic tab sticks out from the right edge of the screen, just above the text box, whenever the keyboard is open.
- Tap it and talk (it turns red), tap again (it turns amber while typing), and the words are typed where your cursor is.
- Speech-to-text: Groq, `whisper-large-v3-turbo` (free plan; paste your own key in the app).
- Works through an Accessibility service (to show the bubble and type into other apps) plus a short "listening" notification while recording.

- Tap the bubble: a panel pops out with cancel (×), the mode button, live dots and stop (■). Hold the bubble to switch modes. Drag it anywhere; it snaps to the nearest edge.
- Modes: As spoken, Message, Email, Notes (cleaned up by Groq gpt-oss), and Voice memo (saved as audio in Recordings › Voice Type, with a transcript in History).
- ☰ menu (top right): Main, Appearance, History (searchable log of everything you said, kept on the phone; memos can be played and shared), and Update (one tap).

Install: open the `voice-type` release on your phone, tap `VoiceType.apk`. Later updates: ☰ → Update.
