# ForceMute

ForceMute is an Android audio-control app for muting selected audio streams or enabling a device-wide master mute through Shizuku, then restoring the previous audio state.

## Features
- Quick Settings tile and home-screen widget
- Selectable audio streams, including media, notifications and system sounds
- Saves the previous audio state and attempts to restore it when mute is disabled
- Offline operation; no INTERNET permission in the app manifest
- No root required when Shizuku is available through ADB

## Requirements and limitations
- Android 8.0 (API 26) or later; actual device compatibility varies.
- Install and start [Shizuku](https://shizuku.rikka.app/) and grant ForceMute permission.
- Tested on a Redmi 15C with HyperOS. Other Android versions, manufacturers, output routes and Bluetooth devices have not been comprehensively tested.
- Some devices restrict individual audio streams or require Do Not Disturb access. Master mute uses privileged Android audio APIs that may differ between devices and Android versions.
- Selecting all streams can also mute calls, alarms and accessibility sounds. Do not rely on ForceMute when you need to hear important alerts. Restore audio before disabling Shizuku or uninstalling the app.
- A cold start or a heavily loaded device may delay a tile response. Wait until the tile indicates the actual active state before starting playback.

## Build from source

Use JDK 17, Android SDK 35 and the included Gradle 8.9 wrapper.

~~~sh
./gradlew assembleDebug
~~~

On Windows, run gradlew.bat assembleDebug. The debug APK is written to app/build/outputs/apk/debug/.

## License

GNU General Public License, version 3 (GPL-3.0-only); see [LICENSE](LICENSE).
