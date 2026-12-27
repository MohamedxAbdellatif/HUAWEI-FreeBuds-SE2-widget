# Buds Battery Rings

Live battery widget for **HUAWEI FreeBuds SE 2** on Samsung Galaxy phones
(built and tested on a Galaxy S21, Android 15 / One UI 7).

Samsung phones only show one overall Bluetooth battery level for Huawei
buds, and the separate left / right / case levels live inside Huawei's
AI Life app. This app talks to the buds directly over Huawei's Bluetooth
SPP protocol and shows the real levels, live, in a home-screen widget.


## Features

- **Live left / right / case battery**, read directly from the buds and
  updated as levels change (plus a check every 45 seconds)
- **Only the connected bud is shown** — using one bud, you see one ring
- **Case ring appears when you open the case**, then hides while listening
  (or always show it, if you prefer)
- **Ring gauges** around a bud/case icon with the percentage inside:
  green above 40%, amber under 40%, red at 20% or below, ⚡ while charging
- **4×2 and compact 4×1 widgets**, Galaxy Wearable style light design
- **EQ presets and double-tap gestures written to the buds** from the app
- Playback and volume controls in the app
- Live tracking auto-resumes after a reboot (if it was on)
- **No internet permission, no accounts, no tracking.** The only
  permissions are Bluetooth, notifications (for the live-service
  notification Android requires), and boot-completed.

## Install

1. Download the latest APK from [Releases](../../releases).
2. Open it and allow **Install unknown apps** for your browser/Files app
   if asked. The APK is self-signed, so Play Protect may warn — that's
   expected for sideloaded apps.
3. Open the app, allow Bluetooth + notifications. Live tracking starts
   automatically; open the case or take a bud out and levels appear.
4. Long-press your home screen → **Widgets** → **FreeBuds SE 2 Widget**
   → drag out the 4×2 or 4×1 widget.
5. Recommended on Samsung: Settings → Apps → FreeBuds SE 2 Widget →
   Battery → **Unrestricted**, for reliable background updates.

If AI Life is open and holding the Bluetooth connection, live reading may
need a retry — closing AI Life helps.

## Compatibility

- Tested: HUAWEI FreeBuds SE 2 + Samsung Galaxy S21 (Android 15 / One UI 7)
- Requires Android 12+ and the buds already paired with the phone
- Other FreeBuds models use the same SPP protocol and may work — reports
  from other models are very welcome in Issues. Please include your bud
  model, phone, and Android version.

## How it works

Huawei FreeBuds expose a Serial Port Profile (RFCOMM channel 1) service
speaking a binary TLV protocol, documented by the
[OpenFreebuds](https://github.com/melianmiko/OpenFreebuds) project.
Battery read/notify is command `01 08` / `01 27` (parameter 2 =
[left, right, case] percentages, parameter 3 = charging flags); wear
state, EQ preset, and double-tap gestures use their documented commands.
A foreground service (`connectedDevice` type) keeps the connection and
refreshes the widgets.

## Build

No Gradle — a small manual pipeline (`aapt2 → javac → d8 → zipalign →
apksigner`) for a dependency-free Java app:

```sh
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk   # build-tools 35.0.0, platform android-35
export KEYSTORE_PASS='your-keystore-password'
./build.sh
```

This produces `FreeBuds-SE2-Widget-S21.apk`, signed with
`release.keystore` (generated on first build if missing — keep it safe;
updates must be signed with the same key).

## Disclaimer

Unofficial community project. Not affiliated with or endorsed by HUAWEI
or Samsung. HUAWEI and FreeBuds are trademarks of Huawei; Galaxy is a
trademark of Samsung. Use at your own risk.

## License

MIT — see [LICENSE](LICENSE).
