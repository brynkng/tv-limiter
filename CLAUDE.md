# TV Limiter

Android TV parental-controls app: daily limits per app and for the whole TV, protected by an arrow-key passkey. Kotlin with programmatic Views (no XML layouts, no androidx). Start with `README.md`; the Play Store text and steps are in `docs/play-store/listing.md`.

## Commands

Set `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"` before `./gradlew` (the system Java is too old).

| Task                      | Command                                                                           |
| ------------------------- | --------------------------------------------------------------------------------- |
| Unit tests, both versions | `./gradlew :core:testDebugUnitTest testGithubDebugUnitTest testPlayDebugUnitTest` |
| Coverage report (Kover)   | `./gradlew koverHtmlReportGithubDebug`                                            |
| Lint                      | `./gradlew :core:lintDebug lintGithubDebug lintPlayDebug`                         |
| Debug build               | `./gradlew assembleGithubDebug`                                                   |
| Signed APK / Play bundle  | `./gradlew assembleGithubRelease` / `bundlePlayRelease`                           |

There are two versions, `github` and `play`, built from the same code. Each store gets its own release file.

## Working here

- **Check on a device:** the `tv-device` skill. To check a UI change end to end, hand it to the `tv-tester` agent.
- **Release:** `/tv-release <version>`.
- **Code layout:** two Gradle modules. `:core` holds what a phone app will share: `domain/` (pure logic with unit tests), `data/` (JSON file storage), `service/` (the tracking service and TubeGuard) and the view models in `ui/`. `:app` is the TV app: its activities, its `TvLimiterApp`, and the debug YouTube recorder. Core reaches the TV screens and build settings only through `HostApp`, which `TvLimiterApp` implements.
- **Tests:** every domain or view model change gets a unit test. `app/src/test`'s `TrackingServiceTest` runs the real service on Robolectric; follow it for other Android classes. Tests run before Claude finishes whenever Kotlin files changed.
- **Commits:** only when asked. Feature commits first, then tests, then docs, in conventional commit format (`feat(scope): ...`).
- **Signing key:** never open, print, edit or commit `keystore.properties` or any `.jks` file. A hook blocks it.
- **Writing:** README and listing text use plain words a parent understands, with no em dashes.
