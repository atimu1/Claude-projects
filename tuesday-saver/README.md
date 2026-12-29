# Tuesday Saver

Opens T-Life on Tuesdays, taps **Save** on each T-Mobile Tuesdays perk, and shows this week's saved perks and next
week's early word in the app and on a widget.

- Runs on the phone that has T-Life, through an accessibility service (no root, no Shizuku).
- No app can get past a PIN or fingerprint, so on an everyday phone it starts at the first unlock after the hour you pick
  (8-second countdown, with Not now). A spare phone with no PIN can wake itself and run alone.
- It never taps Redeem or Enter. Perks that only have Redeem, and prize drawings, are listed for you to do.
- "Saved" means T-Life showed it as saved after the tap; otherwise it's marked as not confirmed.
- Next week: T-Mobile doesn't publish perks ahead. It shows anything T-Life says is coming, plus
  [TmoNews](https://www.tmonews.com/tag/t-mobile-tuesdays/) headlines from the past 8 days.

T-Mobile's program terms restrict robots and automatic processes, and it can end access for breaking them.

`test/run.sh` tests the tapping logic against pretend T-Life screens. The real T-Life layout can differ: **Copy what it
saw** in the app makes a report to fix it from.

APK: Releases → tuesday-saver.
