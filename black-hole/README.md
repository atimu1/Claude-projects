# Black Hole

Hold a floating button, talk, and a black hole swallows what you say and leaves short points on a list sorted by urgency.

- Floating button (Accessibility service) with the same settings as PyroPhone's screen buttons: edge, size, activation area, shape, symbol, colors, animations.
- Hold: the screen twists into a full-screen vortex, then a ray-traced black hole (3 inches by default; two animations: Supernova `assets/nova.agsl` and Classic `assets/hole.agsl`) spins while you talk. Let go to finish. Slide while holding and the hole trails your finger; fling it and a tiny hole at that edge swallows it and the whole screen.
- Only a hold belongs to the button: taps and swipes in the activation area are handed to whatever is underneath, so the area can cover keyboard keys.
- Effects, all adjustable: earthquake that breaks the screen into flying pieces, rumble, lightning, embers, meteors, voice rings, color drift.
- Speech → text with Groq Whisper; text → points with Groq gpt-oss. Say "urgent", "today", "soon" or "later" to set the level. Recordings are kept and retried if there's no connection.
- Widget: the list, urgency pills you tap to change, ✓ to finish, and Talk. Works in PyroPhone's side panels.
- Notes: named sections of ideas in the Update tab, with notes you can cross off.
- Needs Android 13+. Install from the `black-hole` release; later updates: Update tab.
