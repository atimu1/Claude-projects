# Fan Switch

Turns the furnace fan of each Sensi thermostat on or off, from the app or a Home Screen widget with one switch per
thermostat. Google Home and Alexa don't offer this.

- **On** sets the thermostat's fan to On. **Off** sets it to Auto, so the fan still runs along with heating or cooling.
- If Sensi's Circulate is on, Off also stops it (there's a switch in the app to leave it alone).
- Works away from home: it talks to Sensi's cloud, not to the thermostat directly.

## Setup
Tap **Sign in to Sensi** and sign in on Sensi's own page (manager.sensicomfort.com). The app keeps only the key that page
gets back, on the phone. If that page won't work, **Paste a key** explains how to copy one from a computer.

## Good to know
Sensi has no official way for other apps to do this. The app speaks to it the way Sensi's own web page does, as worked out
by [iprak/sensi](https://github.com/iprak/sensi), so a change on Sensi's side could break it. The client id and secret in
`Sensi.java` are the ones Sensi's web page sends for everybody, not a personal login.

APK: Releases → fan-switch.
