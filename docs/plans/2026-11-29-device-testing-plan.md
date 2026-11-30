# Device testing before launch

Date: 2026-11-29

## Why

The website's "Will it work on my devices?" check tells parents yes, maybe or no for their TV. Today those answers come from the app's requirements (Android TV or Google TV, Android 8.0 or newer) and general knowledge of each brand. The only device TV Limiter has run on is the family's onn Google TV box.

A wrong "yes" is the worst outcome for a parental control app: a parent sets it up, trusts it, and it quietly doesn't block. So before the website goes live and before the Google Play launch, TV Limiter should be run through the same checks on the devices most families have.

Until a device passes, the website calls it "Should work". Only the onn box is marked "Tested".

## What could differ between devices

These are the parts of the app that lean on the TV maker's system rather than plain Android, so they are where a device is most likely to fail:

- **Seeing which app is in front.** The tracking service reads Android's usage events (`TrackingService.queryEvents`). If a maker changes or limits them, nothing is counted.
- **Covering an app.** The block screen and the time warnings draw over other apps (`TYPE_APPLICATION_OVERLAY` in `TimeUpNotice`). Some video players use a screen layer that may sit above it.
- **Permission screens.** Usage access and "display over other apps" are hidden on some TVs, so parents need `adb`. We need to know which TVs hide them so the setup steps can say so.
- **Staying alive.** The tracking service has to survive overnight and start again after a power cut (`BootReceiver`). Boxes with little memory, and some makers' battery or memory savers, stop background apps.
- **Sleep and the screensaver.** Parent mode ends, and "Who's watching" comes back, when the TV sends screen off or screensaver events (`TrackingService`, around line 72). Some TVs go into standby without sending them.
- **The home screen.** The launcher is never counted or blocked. It is found from the home intent (`TickAccountant.launchers`), which should work everywhere but has only been seen on one launcher.
- **The TV's Settings app.** The settings lock covers the package that answers "open settings", plus `com.android.tv.settings` and `com.android.settings` (`TvSettingsLock.KNOWN_PACKAGES`). A maker with its own Settings app, or one that opens parts of Settings from a third package, may not be covered.

## Devices

Test with the release APK parents will download (`assembleGithubRelease`), not a debug build.

**Before the website goes live:**

| Device                          | Why it matters                                                                                            | How to get it                                            |
| ------------------------------- | --------------------------------------------------------------------------------------------------------- | -------------------------------------------------------- |
| onn Google TV box               | Already used daily, but never run through the full checks                                                 | Have it                                                  |
| Chromecast with Google TV (HD)  | Very common, and the HD model has the least memory, so it is the most likely to stop the tracking service | Buy used or borrow                                       |
| Google TV Streamer              | The current Google box most new buyers get                                                                | Buy and return, or borrow                                |
| A TCL or Sony TV with Google TV | Most families have the system built into the TV, and TV makers change Settings the most                   | Borrow from a friend, or a store return window           |
| Android TV 8.0 emulator         | The oldest version the app supports, at no cost                                                           | Android Studio, "Android TV (1080p) API 26" system image |
| Google TV emulator              | Free first pass before buying anything                                                                    | Android Studio, Google TV system image                   |

**Before the Google Play launch, if possible:**

| Device                                            | Why it matters                                                                                                                                          |
| ------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------- |
| NVIDIA Shield                                     | Popular with parents who install apps from a computer, runs older Android TV 11                                                                         |
| Amazon Fire TV (an older stick on Fire OS 7 or 8) | The website says "doesn't work" without anyone having tried. If it passes, it becomes a "yes" for a lot of families. If it fails, the "no" is confirmed |
| Xiaomi Mi Box S or a Hisense TV                   | A second maker's Android TV, to see how much Settings and background behavior differ                                                                    |

The extension and the parent phone app are tested in their own plans in the TubeGuard repo. Before the website changes either from "Coming soon" to available, run each browser and system pair it lists (Chrome, Edge, Brave and Firefox on Windows and on Mac) and the Android versions recorded in `mobile/README.md`.

## The checks

Run every check on every device. Write down each result (pass, fail, or pass with a catch) in the results table below. For a quicker run, use a 15 minute limit, the smallest step the editor allows.

Before starting, record the device's model, Android version and build: `adb shell getprop ro.product.model`, `adb shell getprop ro.build.version.release`, `adb shell getprop ro.build.fingerprint`.

1. **Install.** `adb install` succeeds, and TV Limiter appears on the home screen or in the apps list. Note where it shows up (Google TV puts some apps under Apps, "Your apps").
2. **Permissions on the TV.** Try to grant usage access and "display over other apps" from the TV's own Settings, without `adb`. Note whether each screen exists and its path. Then use `adb` for anything missing. The app's permission card should go away once both are granted.
3. **First run.** Choose a passkey with the arrow buttons, entered twice.
4. **An app limit.** Give YouTube 15 minutes today and play a video. Within a few seconds of the 15th minute, the block screen says "YouTube is done for today". The warnings appear at 10, 5 and 1 minutes, and they are visible over the playing video.
5. **The block holds.** From the block screen, Back and Home don't resume the video. Opening YouTube again shows the block screen straight away. Any sound stops.
6. **Adding time.** "Ask a parent", enter the passkey, pick +15 min. YouTube plays again and blocks again 15 minutes later.
7. **The whole-TV limit.** Turn it on with 15 minutes and use a different app (Netflix, Prime Video or the TV's own live TV app). It is counted and blocked.
8. **Bedtime.** Set bedtime a few minutes from now. The block screen says "It's bedtime" on time.
9. **Home always works.** At every block screen, Home reaches the home screen, and time on the home screen is not counted.
10. **Sleep and wake.** Start parent mode, then let the TV sleep with the remote's power button, and separately let the screensaver start. In both cases parent mode ends. With two profiles, "Who's watching" appears on wake.
11. **Power cut.** With some time used today, pull the power and plug it back in. Without opening TV Limiter, the used time is kept and limits still block.
12. **Overnight.** Leave the TV on standby overnight. The next morning, limits still block without opening TV Limiter, and yesterday's time is in the history chart.
13. **Settings lock.** Open the TV's Settings from the home screen and from the remote's settings button. The passkey covers it within about 2 seconds both ways. While Settings is open, run `adb shell dumpsys activity activities | grep mResumedActivity` and note the package name.
14. **Clearing data is blocked.** With the lock on, try to reach Apps, TV Limiter, Clear storage in Settings. The passkey covers it first.
15. **Feel.** Nothing lags, and the video doesn't stutter while the app runs.

## Results

| Check                       | onn | Chromecast HD | Streamer | TCL or Sony | TV 8.0 emulator | Google TV emulator |
| --------------------------- | --- | ------------- | -------- | ----------- | --------------- | ------------------ |
| Model, Android version      |     |               |          |             |                 |                    |
| 1. Install                  |     |               |          |             |                 |                    |
| 2. Permissions on the TV    |     |               |          |             |                 |                    |
| 3. First run                |     |               |          |             |                 |                    |
| 4. App limit and warnings   |     |               |          |             |                 |                    |
| 5. The block holds          |     |               |          |             |                 |                    |
| 6. Adding time              |     |               |          |             |                 |                    |
| 7. Whole-TV limit           |     |               |          |             |                 |                    |
| 8. Bedtime                  |     |               |          |             |                 |                    |
| 9. Home always works        |     |               |          |             |                 |                    |
| 10. Sleep and wake          |     |               |          |             |                 |                    |
| 11. Power cut               |     |               |          |             |                 |                    |
| 12. Overnight               |     |               |          |             |                 |                    |
| 13. Settings lock (package) |     |               |          |             |                 |                    |
| 14. Clearing data blocked   |     |               |          |             |                 |                    |
| 15. Feel                    |     |               |          |             |                 |                    |

## Using the Google Play closed test

Google Play needs 12 testers for 14 days before launch. Ask each tester for their TV's make and model when they sign up, and give them a short version of the checks: 2 (permissions), 4 (app limit), 10 (sleep and wake), 11 (power cut) and 12 (overnight). That covers many more devices than we can buy, for free. A tester's device counts as "Tested" on the website only when they report every check in that short version.

## What changes after testing

- **A device passes every check:** set `tested: true` on its option in `docs/assets/device-check.js`, and change its pill from "Should work" to "Tested" in the full list in `docs/index.html`.
- **It passes with a catch** (for example, the permission screens are hidden): keep it a yes and add the catch to its result text and to the setup steps.
- **It fails a check that stops blocking** (4, 5, 7, 8, 11 or 12): fix it if the cause is in the app. Otherwise change it to "doesn't work" on the website before launch.
- **Settings uses another package:** add it to `TvSettingsLock.KNOWN_PACKAGES`, with a unit test.
- **Fire TV passes:** change its answer in the check from no to yes, and add it to the "Works" list.

## When to stop and decide

If two or more of the devices that must be tested before launch fail a blocking check for the same reason, stop. That points to a problem in the app, not one maker. Fix it before testing further devices.
