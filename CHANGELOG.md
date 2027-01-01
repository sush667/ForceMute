# Changelog

## 0.2.13 · So you're a Developer now, right? (version code 27)

- Show the new release name in the app header.

## 0.2.12 · Developer Options (version code 26)

- Added a hidden Easter egg: tap the header icon seven times in quick succession to reveal a playful developer-options message.

## 0.2.11 · UI Evolution (version code 25)

- Add Media & games and Everything stream-selection profiles; custom selections remain available.
- Start fresh installations with Everything selected; keep saved selections when upgrading.
- Add an optional 5, 15, 30 or 60 minute auto-restore timer with a visible countdown.
- Persist the timer deadline and let the active foreground service restore audio after its process is restarted.
- Add a full-width horizontal ForceMute header with the icon beside the app name; give every stream detail its own line.
- Add a dismissible first-run guide explaining profiles, access prompts, the timer and audio restoration.

## 0.2.10 (version code 24)

- Show a persistent Shizuku authorization button when Shizuku is running and access is missing.
- Explain that Shizuku is needed only for master mute with all streams selected.
- Retry the Shizuku permission request after a prior denial instead of silently skipping it.

## 0.2.9 (version code 23)

- Show each audio stream's current volume and maximum in the expanded stream list, refreshing while the list is open.
- Make off switches visually distinct with a neutral track and match their thumb size to on switches.

## 0.2.8 (version code 22)

- Reuse the existing ForceMute activity on repeated opens instead of stacking identical windows. Back navigation returns to the previous screen without stepping through duplicate ForceMute screens.
- No changes to the master-mute, authorization or restoration logic.
- Tested on Redmi 15C: six repeated opens retained one activity; system Back and both screen-edge gestures exited the UI. Master mute persisted when leaving the UI, and prior audio values were restored exactly afterward.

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
