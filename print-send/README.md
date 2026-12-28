# Print Send

Send a sliced print file from your phone straight to a Flashforge AD5X (or Adventurer 5M) on the same Wi-Fi.
No Flashforge app, no account, no firmware changes.

## Setup
1. On the printer: Settings (gear) → Network → turn on **LAN mode**, note the **check code**.
2. In the app: **Find my printer** (fills in IP and serial), type the check code, **Save and test**.

## Printing
- **Choose print file**, or share a `.gcode` / sliced `.3mf` to Print Send from any app (Claude, Files, Downloads).
- **Send and print** uploads it and starts the print. **Send only** saves it on the printer.
- Options: level the bed first; feed from the IFS 4-color box and pick the slot.
- Status card shows progress, layer, time left and temperatures, with Pause / Resume / Cancel and the light.
- Home Screen widget shows the printer status.

Uses the printer's local HTTP API on port 8898 as documented by the community
([parallel-7/flashforge-api-docs](https://github.com/parallel-7/flashforge-api-docs)). It isn't an official
Flashforge API, so a firmware update could change it.

APK: Releases → print-send.
