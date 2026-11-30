# Handoff: bedtime and time warnings on main (2026-11-29)

## What landed on origin/main

On top of the TV Settings lock (7f12fa5), from branch `feat/bedtime-warnings-on-main` (worktree `../tv-limiter-time-warnings`):

- `feat(bedtime)`: a bedtime per profile with a weekday table, "It's bedtime" block screen, and stay-on choices for the parent.
- `feat(limits)`: warnings 10, 5 and 1 minutes before a limit or bedtime, and an optional "finish the show" grace (off by default).
- Tests for both, and README and plan doc updates.

Placement in the `:core` layout: `Bedtime.kt`, `BedtimeRepository.kt`, `BedtimeEditorState.kt`, `TimeUp.kt` and `MediaPeek.kt` are in core. `BedtimeEditorActivity` and `TimeUpNotice` are in app. Core shows the notice through a new `HostApp.showTimeNotice` member, which `TvLimiterApp` implements.

Core and app tests (both versions), lint and `assembleGithubDebug` passed before the push.

## Not on main yet

- **Robolectric and Kover test setup** (`chore(build)` 014a588 and `test(service)` c8937ba on `feat/settings-passkey`). It was written for the old single-module layout, where TrackingService was in app. On main, TrackingService is in core and opens screens through `HostApp`, so `TrackingServiceTest`, `BlockActivityTest` and `SharedState` need porting: Robolectric goes into core's build (and maybe app's), and the tests need a fake `HostApp`. The "Test coverage assessment" session reports these tests pass in the old layout (536 tests per version, two clean runs). The c8937ba message still says "work in progress, not rerun", which is out of date.
- **Old recovery codes copy** in the main checkout (six untracked files plus uncommitted lines in PasskeyState, PinPadView, PinGateActivity, PinSetupActivity, PasskeyStateTest, SettingsActivity, AndroidManifest and README). Main already has recovery codes in their final form, so this copy is a duplicate and can be deleted.

## Branches and worktrees to clean up (only on the user's say-so)

- `feat/settings-passkey` (main checkout): its feature commits are now on main in ported form. Don't merge it into main: it is in the old layout and would duplicate classes. Keep it until the Robolectric work is ported.
- `../tv-limiter-bedtime` (branch `feat/bedtime`): the bedtime session's uncommitted port, now redundant.
- `../tv-limiter-time-warnings` (branch `feat/bedtime-warnings-on-main`): the port used for this push.
- Local `main` in the main checkout is behind origin/main.

## Not checked

- Nothing from this push was tried on a real TV. Bedtime has not been tried on a device at all.
- Warnings and the finish-the-show note were checked on the emulator in the old layout. The `HostApp` route for the notice has not been run on a device.
- Finish the show ending on a new episode or after a minute with nothing playing needs notification access, which only TubeGuard builds have. Not tried on a device.
