# Handoff: test coverage (Robolectric and Kover)

Written 2026-11-29. Branch `feat/settings-passkey`.

None of this is on `main` yet. It was written for the single-module layout, and `main` now has the shared code in `:core` (TrackingService included, opening screens through `HostApp`). The first job is to carry the build setup and these tests over: Robolectric in core's build, and a fake `HostApp` in the tests.

## Done (committed)

- `014a588 chore(build)`: Kover 0.9.11 and Robolectric 4.18.1 (test only). `android.useAndroidX=true` in
  `gradle.properties`, only because Robolectric brings in androidx.test. The app itself still uses no androidx.
- `c8937ba test(service)`: `TrackingServiceTest` (11 tests), `BlockActivityTest` (12 tests), and
  `app/src/test/java/dev/tvlimiter/SharedState.kt`. The commit message says "work in progress, not rerun". That
  is out of date: both versions pass (536 tests each, 0 failed) on two clean `--rerun-tasks` runs.
- CLAUDE.md lists the coverage command and names `TrackingServiceTest` as the one to copy.

## Coverage now (github debug, lines)

| Package   | Lines |
| --------- | ----- |
| domain    | 98%   |
| data      | 77%   |
| service   | 29% (TrackingService.kt alone 87%) |
| detection | 20%   |
| ui        | 11% before BlockActivityTest, not yet measured after it |
| whole app | 44% before BlockActivityTest |

Run `./gradlew koverHtmlReportGithubDebug` and open `app/build/reports/kover/htmlGithubDebug/index.html`.

## What's next, in order

1. Measure again with the block screen tests and update the numbers above.
2. Robolectric tests for the other screens the service starts: `WhoActivity` (pick a child, a child's passkey,
   parent), `TvSettingsLockActivity` (right passkey unlocks, Back goes home), `PinGateActivity`. Copy
   `BlockActivityTest`: open with `Robolectric.buildActivity(...).setup()`, find views by their text, press
   arrows by calling `PinPadView.onKeyDown`, and wait for the passkey check with the `waitFor` loop.
3. `BootReceiver` (starts the service) and the time notice (`TimeUpNotice`), which needs
   `ShadowSettings.setCanDrawOverlays(true)`.
4. Repositories with no tests: `LimitsRepository`, `PinRepository`, `HistoryRepository`, `BlockCacheRepository`.
   These are plain JVM tests with a temp folder, like the existing repository tests.
5. Maybe later: a GitHub Actions workflow that runs both versions' tests and posts the Kover number. There is no
   CI today.

## Things that will bite

- `SharedState.reset()` clears the repositories' private singleton fields by reflection. Renaming `instance`,
  `instances` or `guards` in a repository fails every Robolectric test at once. Update `SharedState` to match.
- Don't use `app.sendBroadcast` in tests. Robolectric prints a line for each broadcast, and Gradle then sometimes
  fails with "Could not write XML test results". Call the receiver directly, as `TrackingServiceTest.screenChanges`
  does.
- The service's checks run on its own `HandlerThread`. Drive them with `shadowOf(looper).idle()` and
  `idleFor(2 s)`, as `TrackingServiceTest.tick` does. Usage events are stamped with the real wall clock.
- The passkey check runs on `PinPadView`'s worker thread, so tests must wait for the answer and not assert right
  after the last arrow.
