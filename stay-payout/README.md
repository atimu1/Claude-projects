# Stay Payout

Android app + home-screen widget: nightly rate x nights, minus the Airbnb host fee (default 15.5%, adjustable).

- Widget: payout, rate with -5/-1/+1/+5 buttons, nights chips 7/14/28/30/31. Tap the payout to open the app.
- App: type exact rate, any number of nights, fee %, optional cleaning fee; "Add widget to home screen" button.

## Build without a computer (GitHub)
Push this folder to a GitHub repo's `main` branch. The workflow in `.github/workflows/build.yml`
builds the APK and attaches it to a release named **stay-payout**. On your phone, open the repo's
Releases page, tap `StayPayout.apk`, and allow installs from your browser when asked.

## Build with Android Studio
Open this folder, let Gradle sync, press Run with your phone plugged in (USB debugging on).
