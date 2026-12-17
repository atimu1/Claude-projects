# Feed Guard

Android app that covers the Instagram and Facebook feeds and caps stories per day.

- Instagram: covers Home feed, Reels and Explore. DMs, profiles, search and the stories row stay usable.
  A reel someone sends you in a message plays; swiping on to the next one gets covered.
- Facebook: covers the Home and Video/Reels tabs, leaving the tab bar, header and stories row.
- On/off switch for each app (Instagram, Facebook).
- Stories: separate limit and count for Instagram and Facebook, default 6 each (one person's story = 1, however many slides). After the limit,
  a new person's story is covered and Feed Guard presses Back. Resets at midnight, or every N hours/minutes you set.
- My feed tab: custom cover message (default: rotating motivational lines), and a scrollable feed of motivational posts on the cover built from your themes and your own lines, drawn over scenes the app paints itself.
- AI posts: written by Pollinations.ai (free) or Claude (your API key), with pictures from Pollinations.ai, made in the background and refreshed daily.
- Mutes media while something is covered, and restores it after.
- Appearance tab: app background (calm + vibrant swatches, custom rainbow slider, see-through over the wallpaper) and accent colors, cover color, cover see-through level (0–100%), and whether the cover shows its message and buttons.

It's an Accessibility service: it reads only what's on screen in those two apps, on the phone.
Nothing is sent anywhere. Instagram and Facebook change their screens often; when a screen
isn't handled right, use "Copy last … screen report" in the app and send it to Claude.

## Install
Releases → **feed-guard** → `FeedGuard.apk` on the phone. Then in the app: Turn on in
Accessibility settings. On Android 13+ a sideloaded app's switch is greyed out until you open
its App info → ⋮ → Allow restricted settings.

## Build
`.github/workflows/feed-guard.yml` builds on every push to `main` that touches `feed-guard/`.
