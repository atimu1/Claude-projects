# Tuesday Saver

Opens T-Life on Tuesdays, taps **Save** on each T-Mobile Tuesdays perk, and shows this week's saved perks and next
week's early word in the app and on a widget.

- Runs on the phone that has T-Life, through an accessibility service (no root, no Shizuku).
- No app can get past a PIN or fingerprint, so on an everyday phone it starts at the first unlock after the hour you pick
  (8-second countdown, with Not now). A spare phone with no PIN can wake itself and run alone.
- Choices: 7-Eleven or Speedway is set to 7-Eleven. A choice it hasn't seen before is left alone, sent as a notification with
  a screenshot and buttons, and saved after you answer; the answer is kept in the Choices tab.
- Perks already saved this week are skipped on later runs.
- Shell is the only perk it redeems: it taps Redeem, then **Apply Rewards code** in the Shell app, and checks for more than the
  usual 5¢ a gallon. Three tries a week, then it stops and notifies.
- Screenshots of each step stay in the app until the next week's first run. They can be shared from there.
- Two phones: the spare can answer the main phone over Tailscale (bound to its Tailscale address, behind a random key) with its
  perks, problems and screenshots.
- It never redeems anything else or enters drawings; those are listed for you to do.
- The widget puts food first, then Shell's cents per gallon, then 7-Eleven, with days left; the rest is small.
- "Saved" means T-Life showed it as saved after the tap; otherwise it's marked as not confirmed.
- Next week: T-Mobile doesn't publish perks ahead. It shows the lineup in
  [next.json](next.json) when one is there (`{"tuesday": "2027-01-05", "source": "…", "perks": [{"from": "Popeyes", "offer": "…"}]}`),
  anything T-Life says is coming, and
  [TmoNews](https://www.tmonews.com/tag/t-mobile-tuesdays/) headlines from the past 8 days.

T-Mobile's program terms restrict robots and automatic processes, and it can end access for breaking them.

`test/run.sh` tests the tapping logic against pretend T-Life screens. The real T-Life layout can differ: **Copy what it
saw** in the app makes a report to fix it from.

APK: Releases → tuesday-saver.
