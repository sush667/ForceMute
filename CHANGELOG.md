# Changelog

## 0.2.7 (version code 21)

- Request Shizuku authorization when master mute is first used from the app. A successful authorization leaves audio unchanged until Mute is pressed again.
- Distinguish Shizuku running, authorized, and unavailable states; direct tile/widget users to the app when authorization is missing.
- Keep the existing verified master mute and recovery logic unchanged.
- Tested on Redmi 15C: signed in-place update, fresh-install Shizuku authorization dialog, no mute upon granting permission, successful master mute and exact audio restoration via Quick Settings.

## 0.2.6 (version code 20)

- Require a verified master mute when all audio streams are selected; do not silently fall back to individual volume minima.
- Retry master-mute preparation when the recovery helper is slow, persist the recovery record atomically, and restore the saved state after process loss.
- Make an unresolved recovery state distinguishable from a confirmed active mute.
- Tested on Redmi 15C: normal and rapid toggle cycles, exact level restoration, process force-stop/reopen, and a successful in-game mute/restore in Crazy Gunner.
- Known limitation: on a heavily loaded Android device, System UI can delay or fail to deliver Quick Settings tile taps. ForceMute cannot react to a tap it does not receive. Enable mute before starting a demanding game and wait for confirmation. Open the app once if the tile does not respond after an update.

## 0.2.5 (version code 19)

- Improved synchronization between master mute, the app, and the Quick Settings tile.
- Added recovery handling for restoring the prior audio state.
- Tested normal tile cycles, starting with the app process stopped, and muting before launching or switching between games on one Redmi 15C.
- Device-dependent response delays remain possible. The home-screen widget was not included in the latest physical-device test.
