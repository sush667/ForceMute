# ForceMute

ForceMute is an Android audio-control app for muting selected audio streams or enabling a device-wide master mute through Shizuku, then restoring the previous audio state.

## Why ForceMute?

Imagine you are sitting in a doctor's waiting room and quickly switch your phone to silent. A game can still play loudly because Android may treat its media volume separately from the ringtone volume changed by the usual silent-mode control. ForceMute lets you mute the media stream directly, or select all listed streams and use Shizuku for a device-wide master mute. That way, a game or other app is less likely to surprise everyone around you. Restore audio brings back the levels saved before muting.

## Credits

Created by Kalle Grabowski with contributions from echoleinchen.

## Features
- Quick Settings tile and home-screen widget
- First-run guide for profiles, stream selection, required access and restoring audio
- Built-in Media & games and Everything profiles, plus custom stream selection
- Fresh installs start with Everything selected; choose Media & games for game and media audio only
- Optional 5, 15, 30 or 60 minute auto-restore timer
- Selectable audio streams, including media, notifications and system sounds
- Saves the previous audio state and attempts to restore it when mute is disabled
- Offline operation; no INTERNET permission in the app manifest
- No root required when Shizuku is available through ADB

## Requirements and limitations
- Android 8.0 (API 26) or later; actual device compatibility varies.
- Install and start [Shizuku](https://shizuku.rikka.app/). On first use of master mute, open ForceMute, select all streams, tap Mute, and approve the Shizuku permission prompt. Tap Mute again to activate. If permission was permanently denied, allow ForceMute in Shizuku application management.
- Tested on a Redmi 15C with HyperOS. Other Android versions, manufacturers, output routes and Bluetooth devices have not been comprehensively tested.
- Some devices restrict individual audio streams or require Do Not Disturb access. Master mute uses privileged Android audio APIs that may differ between devices and Android versions.
- Selecting all streams can also mute calls, alarms and accessibility sounds. Do not rely on ForceMute when you need to hear important alerts. Restore audio before disabling Shizuku or uninstalling the app.
- When all audio streams are selected, ForceMute requires verified master mute. If it cannot establish master mute, it does not silently substitute individual stream minima.
- A cold start or a heavily loaded device may delay or prevent System UI from delivering a tile click. Wait until ForceMute confirms the active state before starting a demanding game. If the tile does not respond after an update, open the app once. If audio restoration is pending, open ForceMute and restore audio.
- Auto-restore runs through the active foreground service and its saved deadline, including after Android restarts that service. A device reboot or vendor power-management restrictions may still delay it; open ForceMute to resume a pending timer or restore audio.

## Build from source

Use JDK 17, Android SDK 35 and the included Gradle 8.9 wrapper.

~~~sh
./gradlew assembleDebug
~~~

On Windows, run gradlew.bat assembleDebug. The debug APK is written to app/build/outputs/apk/debug/.

For a signed Windows release build, run `powershell -ExecutionPolicy Bypass -File .\build-release.ps1`. The release keystore and its locally DPAPI-protected password stay outside the repository. Add `-Install` to install the signed APK on the configured ADB device.

## License

GNU General Public License, version 3 (GPL-3.0-only); see [LICENSE](LICENSE).
