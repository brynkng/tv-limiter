---
title: Android Phone and Tablet App - Plan
type: feat
date: 2026-11-29
artifact_contract: ce-unified-plan/v1
product_contract_source: ce-plan-bootstrap
execution: code
---

# Android Phone and Tablet App - Plan

## Goal Capsule

- **Objective:** A parent can put the same daily limits, bedtime, profiles and passkey they use on the family TV onto a child's Android phone or tablet, and, when signed in to TubeGuard, see what that device plays (YouTube and every other app that says what's playing) and have media over the child's limits blocked there. A child who switches off what the app needs is noticed and the parent is told.
- **Means:** a new `:phone` app module on top of the shared `:core` module, with touch screens and phone rules supplied through `HostApp` (KTD1, KTD3).
- **Authority:** Requirements (R-IDs) govern behavior. Key Technical Decisions (KTD-IDs) govern mechanism within them. Units cite both and override neither. The TubeGuard plan's requirements (R1, R12, R19 to R22, R34 to R41, A8, A10) still govern TubeGuard behavior; this plan states only the phone deltas.
- **Execution profile:** work on a feature branch in units U1 to U12, committed in logical chunks (feature commits, then tests, then docs, per `CLAUDE.md`) and pushed to `main` per the repo's local git notes. No PRs. Every push leaves the TV app building, tested and behaving as before, apart from R10's longer passkey lockout.
- **Stop conditions:**
  - Stop after U1 and report if the phone YouTube app's media session carries no title or channel for regular videos. The offline limits (R1 to R10) are still worth building, but the TubeGuard reporting units must be re-planned.
  - Stop and report if a block screen cannot be started over other apps from the foreground service on Android 15 or 16 with the overlay permission granted.
  - Stop before U9's device check until the TubeGuard backend changes under Dependencies are live.
- **Who finishes:** Claude builds and tests. The user runs U1 on a real phone, owns the Play Console, the closed test and the app name decision (Open Questions).

---

## Product Contract

### Summary

Build TV Limiter for Android phones and tablets as a second app from the same repository. Without an account it gives the same daily limits, bedtime, warnings, profiles, passkey, recovery codes and block screen as the TV, working offline. With TubeGuard it signs in as a phone or tablet, reports what plays in YouTube and in every other app that publishes what's playing (shows and films), and blocks media over a child's limits. Phone-only behavior covers what a phone does differently: touch input, a screen that turns off every minute, picture in picture and background playback, calls that must never be blocked, and a child who can reach Settings in two taps.

### Problem Frame

The TV app only covers the living room. Children watch most of their YouTube on phones and tablets, where the family's limits and TubeGuard's checks don't reach. The TubeGuard plan defers phones to a follow-up and asks for its own plan file before any code (see origin: tubeguard `docs/plans/2026-11-22-1946-feat-family-youtube-monitor-plan.md`, "Android phone and tablet app"). The feasibility spike found nothing in Android 14 to 16 or Play's rules that blocks the TV app's approach, with one fact left to prove on a real phone (see origin: tubeguard `docs/spikes/2026-11-30-android-phone-app-feasibility.md`). The shared code already lives in `:core` (commit `89eac72`), and the TV's bedtime, time warnings, recovery codes and Settings lock were added to it since (through `9bced5b`).

### Actors

- A1. Parent: sets limits, profiles and the passkey on the device or from the TubeGuard web app, and grants time or approves videos.
- A2. Child: uses the phone or tablet, often alone, and can open Settings.
- A3. Device app: counts time, covers apps, reports to TubeGuard.
- A4. TubeGuard backend: pairs devices, syncs settings, rates videos, tells the parent when a device goes quiet or loses a permission.

### Key Decisions

- **One family passkey in the same arrow form on every device.** A digit PIN would need a second stored form and a second reset screen in the web app. Governs R10.
- **Phone sessions end by time or a real lock, not by every screen off.** A phone screen sleeps every minute or two, so "until the TV sleeps" would end parent mode almost at once, while ending nothing would hand a child the parent's session. Governs R8, R9.
- **Mostly a monitor, with the TV's Settings lock as an option.** Without device admin, which Play restricts, a child can still turn permissions off from quick settings, force stop or uninstall. The app tells the parent when it can (TubeGuard), and the optional Settings lock closes the two-tap route. Without an account, nothing tells the parent, and the listing says so. Governs R14, R16.
- **Watch every app that says what's playing, not only YouTube.** Children watch shows and films in Netflix, Disney+ and Prime Video as much as YouTube. Shows and films have published ratings, which the backend's web lookup already reads (`backend/src/scoring/webLookup.ts`, 29 of 30 matched in `grading/web-scoring`). Governs R12, R17.
- **Remote "more time" waits.** Asking a parent who is away for more time needs a new backend flow and push messages. It is follow-up work (Scope Boundaries). Governs R7.

### Requirements

**Device and setup**

- R1. The app runs on Android phones and tablets from Android 8 (API 26), as its own install from Google Play and from GitHub, separate from the TV app.
- R2. First-run setup walks the parent through the parent passkey and every permission the app needs: usage access, display over other apps, notifications, notification access (with the extra "allow restricted settings" step for the GitHub install on Android 13 and newer), unrestricted battery use, and the exemption from pausing unused apps. Each step re-checks when the parent comes back. Setup does not finish until every step Android can report is granted; steps Android cannot report (a phone maker's own battery settings) show instructions and count as done when the parent confirms them.
- R3. The device kind is phone or tablet, decided once from the screen size and used in wording and in TubeGuard sign-in. A device that can't grant display over other apps, or a Fire tablet, is told plainly at setup that it isn't supported.

**Time limits**

- R4. The same limits as the TV work on the phone, per profile and offline: a daily limit per app and one for the whole device, each with a weekday table, plus the TV's bedtime, the warnings before time runs out, and finishing a show.
- R5. The whole-device limit and bedtime never cover phone calls, emergency calls, the default texting app, the home screen or the app itself.
- R6. An app counts while it is on screen, and an app playing media also counts while it plays in picture in picture, beside another app, or in the background.
- R7. When a limit runs out for the app in front, it is covered by the block screen with the TV's choices (+15, +30, +60 minutes or rest of today with the parent passkey, and go home). When a limit runs out for an app playing media that is not in front, its playback is paused without covering what is in front, and the block screen covers it when it comes to the front. While an app is over its limit, its playback is paused again each time it resumes, including from the notification shade, the lock screen and picture in picture.

**Profiles, passkey and parent mode**

- R8. A device with one profile never shows "Who's watching". A device with several shows it when the device is unlocked after being locked for at least 15 minutes, and after a restart, but never over the phone app, the emergency dialer or a call in progress; it shows when the child leaves them.
- R9. Parent mode ends at the first of: one hour after it starts, the parent ending it, or the device staying locked for 5 minutes. A notification with an End button shows while it is on. "Allow this channel" lasts until midnight.
- R10. The parent and child passkeys are the same arrow codes as on the TV and in the TubeGuard web app, entered by touch on four arrow buttons. Wrong tries lock entry for 60 seconds after five misses, and each further round of five doubles the wait, up to one hour, on the TV and the phone alike, for passkeys and recovery codes. The lockout survives the app being closed or restarted.
- R16. The TV's Settings lock is offered on phones: when the parent turns it on, the system Settings app is covered by the passkey screen while parent mode is off.

**TubeGuard**

- R11. The consent screen and sign-in work as on the TV, plus a way to finish sign-in on the same device for a parent setting up their own tablet, which leaves no parent session signed in on that device. The device signs in as a phone or a tablet.
- R12. With TubeGuard, the phone reports YouTube watches with watched spans and blocks videos over a child's limits with the TV's choices (TubeGuard R12, R19, R20, R36, R38, R40). Shorts and youtube.com in Chrome are reported only as far as U1 shows the phone's media sessions allow (Assumptions).
- R17. With TubeGuard, the phone also reports shows and films from every other app that publishes a media session (Netflix, Disney+ and Prime Video, among others), with the app, the title, the show and the length, rated from their published ratings. Media from music apps, and audio-only media, is not reported. A show or film over a child's limits is paused and covered with the same choices as a blocked video.
- R13. Limits, profiles and passkeys set in the TubeGuard web app reach phones and tablets, as they reach TVs.
- R14. Each check-in says whether notification access, usage access and display over other apps are granted. Losing any of them sends a check-in at once while online, so the parent hears about it without waiting for TubeGuard's 24 hour silence notice (TubeGuard A8).

**Store rules**

- R18. Once shows and films are checked (R17), parents are told plainly that shows and films are always checked and never count toward the household's hours: on the marketing page, the web app's plan page and both store listings. Until then nothing advertises it. The same change updates every privacy text that says nothing comes from other apps.
- R15. The app meets Google Play's child monitoring rules for phones: the monitoring tool declaration, a notice that stays in the notification shade while the app runs, the consent screen before TubeGuard sign-in, a listing that says it monitors children and what it does not protect against, and wording that never suggests watching adults.

### Scope Boundaries

**Not built, considered**

- Remote "more time" for time limits. Asking for more time is not possible on a phone that is away from home today, and without an account the child waits until tomorrow. A new backend flow and push messages would be needed. Evidence that would change this: parents in the closed test ask for it.
- An overlay window instead of a block activity for split screen and freeform windows. The block activity plus pausing playback (R7) covers the playing case. Evidence that would change this: U10's split screen check on a Samsung tablet shows the activity leaves a blocked app usable.
- A log of when each permission was off. R14's immediate check-in tells the parent at the time; a history adds little until parents ask for it.
- Anchoring the day on TubeGuard's clock. The day resets at local midnight as on the TV, so changing the phone's clock still starts a new day early, as the README already says.
- Preventing uninstall, force stop or clearing storage. These reset the app; a paired device that comes back unpaired, or goes quiet, is what the parent sees. Force stop leaves the app stopped until someone opens it, so with TubeGuard the parent learns only from the 24 hour silence notice.

**Outside this plan**

- Android Go devices, which cannot grant display over other apps, and Fire tablets.
- Apps that publish no media session, which includes most games and browsers other than Chrome. Per-app time limits cover them; reports don't. TubeGuard A10's coverage statement to parents changes to say this.
- iPhones and iPads.

### Deferred to Follow-Up Work

- Remote "more time" with push messages (Not built, considered).
- Amending TubeGuard KTD12, which says device apps run no foreground service, in the TubeGuard plan.
- The TV reporting every app as well. `WatchListener` lives in `:core`, so U9's change reaches the TV too; the TV only needs a check on the real TV and the TubeGuard plan's R1 and A10 updated to match.
- The browser extension watching video sites other than youtube.com (TubeGuard repo, `extension/`).

### Dependencies

TubeGuard backend changes, in the tubeguard repository, must be live before U9's device check:

- Settings sync accepts `phone` and `tablet` devices. Today `backend/src/api/tvSettings.ts` returns 404 for any platform but `tv`, in both the device sync and the parent-side settings read. Sign-in already accepts both platforms (`backend/src/auth/device.ts`).
- The check-in accepts and stores usage access and display over other apps next to `listenerEnabled`, and the parent is told when either is off (R14).
- The approval page reached from a device sign-in link signs the browser out once the device is approved (R11), since a web session lasts 30 days (`backend/src/auth/session.ts`).
- The parent web app's device page handles a phone or tablet with several profiles (Open Questions).
- Reports accept any source app, not only `youtube` and `chrome` (`SOURCE_APPS` in `backend/src/api/reports.ts`), and rate non-YouTube titles through the web lookup in `backend/src/scoring/webLookup.ts` (R17).

U1 needs the user's own Android phone with YouTube signed in and USB debugging on.

### Success Criteria

- A child's phone in the closed test keeps its limits for a full week with no check-in gap or permission loss the parent didn't cause.
- On a Pixel on Android 16 and a Samsung tablet, every block path in R7 leaves YouTube paused.
- The TV app's tests, lint and behavior are unchanged by the shared code changes, apart from the longer passkey lockout (R10).

### Sources

- tubeguard `docs/spikes/2026-11-30-android-phone-app-feasibility.md` (branch `docs/phone-app-spike`): verdict, Android 14 to 16 table, Play rules, sizing.
- tubeguard `docs/plans/2026-11-22-1946-feat-family-youtube-monitor-plan.md` (branch `docs/android-phone-app`): the phone bullet, R1, R34 to R40, A8, A10, KTD12, KTD15.
- `core/src/main/java/dev/tvlimiter/service/HostApp.kt` and `app/src/main/java/dev/tvlimiter/TvLimiterApp.kt`: the seam the phone app implements.
- `core/src/main/java/dev/tvlimiter/service/MediaPeek.kt`: reads any app's media session from the tracking thread today.

---

## Planning Contract

### Key Technical Decisions

- KTD1. **A `:phone` app module in this repository, built on `:core`, with its own application ID and Play listing.** One test suite runs once for both apps, and the TV listing stays apart. (session-settled: user-directed, chosen over writing this plan or running the real-phone check before the split: the `:core` module is needed whatever the check finds, and it shipped in `89eac72`)
- KTD2. **The phone runs the same `specialUse` foreground service as the TV.** Enforcing limits needs a running timer and a way to start the block screen. Android 15 still lets `specialUse` start from boot and puts no daily cap on it (spike, section 2). This supersedes TubeGuard KTD12's "no foreground service" for every device app.
- KTD3. **`HostApp` grows to carry what differs per device: the device kind, a few wording nouns, the session rules (KTD4), and extra exempt packages (KTD9).** TV values reproduce today's behavior exactly. The device kind is tablet when the smallest screen width is at least 600 dp.
- KTD4. **Session rules are a pure core object, one for the TV and one for phones.** It answers when parent mode, a viewer, a channel allowance and a Settings unlock end, and when "Who's watching" asks. TV: all end at screen off or the screensaver, and the picker shows on screen on. Phone: R8 and R9, keyed on the unlock broadcast and the monotonic clock. `TrackingService` asks the rules instead of hard-coding screen off.
- KTD5. **Playing media counts as use on phones.** Each tick, `TrackingService` charges the foreground app plus any app whose media session is playing, read through `MediaPeek`. This closes the picture in picture, split screen and background gaps (R6). The TV keeps counting the foreground app only, through the session rules, until it is checked on a TV.
- KTD6. **Pausing follows the limit, not the block screen.** While any playing app is over its limit, the listener pauses its session and pauses it again on every change to playing. The block screen covers only the app in front. `WatchListener` already pauses YouTube for video blocks; this widens it to any package over its limit.
- KTD7. **The phone's notification listener runs in every build.** KTD5 and KTD6 need it even without TubeGuard. On the phone, the listener is declared unconditionally and its session following and pausing run whenever access is granted; only TubeGuard reporting stays behind `TubeGuard.enabled`. It reads only what is playing, on the device, so the offline build still asks for no internet permission.
- KTD8. **The passkey pad splits into a shared drawing view in `:core` and each app's input.** `PasskeyState`, `PinHasher` and the stored hash stay as they are, so a passkey set on any device or on the web works everywhere. The longer lockout (R10) lives in `PinGuard`, with its state saved next to the passkey file, and `RecoveryGuard` uses the same rule.
- KTD9. **Exemptions come from the phone's roles.** The phone app supplies the default dialer, the default texting app and the emergency dialer to `ExemptPackages` through `HostApp`, and the picker uses the same list (R8). The TV supplies none.
- KTD10. **The device platform comes from `HostApp`, not a constant.** `TubeGuardWire.deviceAuthBody` takes it as a parameter. Saved names stay as they are: `LimitScope.WholeTv` (`"tv"`), `Limit.WHOLE_TV_ID`, `DayUsage.tvSeconds`. Kotlin names may change; serialized names may not.
- KTD11. **Touch screens use programmatic Views with no AndroidX, like the TV app.** Activities map onto the TV's (Appendix), reusing the same core view models. Layout rules: touch targets at least 48 dp; one centered column below 600 dp and two panes for the app picker and schedule editor at 600 dp and up; partly entered passkey and editor state survive rotation; cover screens work in a small window; the four arrow buttons have spoken labels.
- KTD12. **The phone build mirrors the TV build:** `github` and `play` versions, the same `tubeguardUrl` property and release rule (no internet permission without a TubeGuard address), and release signing from the same properties file. The shared Gradle helper moves to one place both modules read.

### High-Level Technical Design

How the modules depend on each other:

```mermaid
flowchart TB
  subgraph core[":core (shared)"]
    D[domain: limits, bedtime, profiles, passkey, session rules]
    S[service: TrackingService, WatchListener, MediaPeek, TubeGuard]
    V[view models]
    H[HostApp interface]
  end
  TV[":app (TV)"] -->|implements| H
  PH[":phone"] -->|implements| H
  S -->|opens screens, reads kind, rules, exemptions| H
  TV --> V
  PH --> V
```

When "Who's watching" asks and parent mode ends on a phone or tablet with several profiles (R8, R9):

```mermaid
stateDiagram-v2
  [*] --> NoViewer: boot or app start
  NoViewer --> Picking: unlocked, not in a call
  Picking --> Watching: profile picked
  Picking --> ParentMode: parent passkey
  Watching --> Locked: screen off
  Locked --> Watching: unlocked within 15 min
  Locked --> NoViewer: locked 15 min or more
  ParentMode --> ParentLocked: screen off
  ParentLocked --> ParentMode: unlocked within 5 min
  ParentLocked --> NoViewer: locked 5 min or more
  ParentMode --> NoViewer: 1 hour passed or parent ends it
```

### Output Structure

```text
phone/
  build.gradle.kts
  proguard-rules.pro
  src/main/AndroidManifest.xml
  src/main/java/dev/tvlimiter/phone/
    PhoneLimiterApp.kt          the HostApp for phones
    PhoneRoles.kt               default dialer, texting and emergency packages
    ui/                         touch activities and views
  src/main/res/                 icon, phone wording overrides
  src/debug/                    debug manifest, recorder hookup
  src/test/java/dev/tvlimiter/phone/
docs/phone/media-session-check.md
docs/play-store/phone/
```

### Assumptions

These are bets made without the user's confirmation. Each is cheap to change before the unit that uses it.

- 15 minutes locked before "Who's watching" asks again; one hour of parent mode, ending after 5 minutes locked (R8, R9).
- A phone defaults to one profile, so a personal phone never shows the picker. A shared tablet is one with several profiles. The local profile count decides the picker; TubeGuard's shared flag (TubeGuard R34) decides which settings apply.
- Audio-only playback with the screen off counts toward that app's limit (R6).
- The Settings lock (R16) is off by default, as on the TV.
- Battery steps are written for stock Android and Samsung. Other makers get a link to the app's battery settings.
- Until U1 says otherwise: a Short on the phone app behaves as on the TV (untitled, a length, a still picture). If it doesn't, Shorts on phones are counted as YouTube time and blocked as a whole when the child's Shorts setting is off, but not reported one by one.
- Until U1 says otherwise: Chrome's media session doesn't name the site, so YouTube in Chrome counts as Chrome time and is not reported.
- Without an account, a child whose limit runs out with no parent nearby waits until tomorrow, as on the TV.

### Cost

Rating a show or film is one web search (about $0.007) plus one model call (about $0.0014 with GPT-OSS 120B), so about $0.008 per new title, measured in `grading/web-scoring`. Each title is rated once and shared by every family (TubeGuard R31), and nothing is paid for a watch under 10 seconds.

| Per hour of paid checking, before any sharing                                        | Cost           |
| ------------------------------------------------------------------------------------ | -------------- |
| YouTube (reviewed cost, tubeguard `docs/plans/2026-11-27-feat-cost-savings-plan.md`) | about $0.228   |
| Episodes (11 to 24 minutes each, so 2.5 to 5 new titles an hour)                     | $0.02 to $0.04 |
| Films (one title per 1.5 to 2 hours)                                                 | about $0.005   |

Margins for one kid at the planned $12.99 a month, on the cost savings plan's day-one terms (nothing shared yet, 41% today at 1.5 hours of YouTube a day):

| Case                                              | Monthly margin |
| ------------------------------------------------- | -------------- |
| Today, 1.5 hours of YouTube a day                 | 41%            |
| Plus 1 hour of shows a day on top                 | 32% to 36%     |
| Half of the 1.5 hours moves from YouTube to shows | about 64%      |
| All of it moves to shows                          | about 87%      |

- Shows cost about a tenth of YouTube an hour, so they lower margins only when they add hours on top, and raise them when they replace YouTube hours, which is how most families will use them.
- Popular shows are shared across families within days, so these costs fall toward zero as families grow.
- Show and film hours never count toward the household's pool of checked hours (user decision 2026-11-30, recorded in tubeguard `docs/plans/2026-11-27-feat-cost-savings-plan.md`). The pool exists to cap YouTube checking, and shows cost about a tenth as much.
- Device work and storage add nothing measurable.

### Open Questions

- What is the phone app called, and what is its application ID? Blocks U11's first Play upload, not the code. The ID can't change after the first upload, and "TV Limiter" reads oddly on a phone. Code uses `io.github.brynkng.tvlimiter.phone` until decided.
- Does TubeGuard's parent web app show a phone with several profiles like a TV (profiles linked to children) or like a phone (one child)? Blocks U9's device check. The backend's device page rules today allow several children only on TVs.

---

## Implementation Units

| U-ID | Title                                     | Key files                                                                 | Depends on          |
| ---- | ----------------------------------------- | ------------------------------------------------------------------------- | ------------------- |
| U12  | Recorder pause trigger                    | `app/src/debug/java/dev/tvlimiter/detection/DetectionListener.kt`         | none                |
| U1   | Real-phone media session check            | `docs/phone/media-session-check.md`                                       | U12                 |
| U2   | Device kind, wording and platform in core | `core/.../service/HostApp.kt`, `core/.../domain/TubeGuardWire.kt`         | none                |
| U3   | Session rules                             | `core/.../domain/SessionRules.kt`, `core/.../service/TrackingService.kt`  | U2                  |
| U4   | Counting and pausing playing media        | `core/.../service/WatchListener.kt`, `MediaPeek.kt`, `TrackingService.kt` | U3, U1              |
| U5   | Longer lockout and a shared pad           | `core/.../domain/PinGuard.kt`, `core/.../ui/PinPadDrawing.kt`             | none                |
| U6   | Phone module and build                    | `phone/build.gradle.kts`, `phone/.../PhoneLimiterApp.kt`                  | U2, U3              |
| U10  | Phone device tools and checks             | `.claude/skills/tv-device/`, `.claude/agents/tv-tester.md`                | U6                  |
| U7   | Setup and permissions walkthrough         | `phone/.../ui/SetupActivity.kt`, `core/.../domain/SetupSteps.kt`          | U5, U6              |
| U8   | Parent screens and cover screens          | `phone/.../ui/*Activity.kt`                                               | U4, U6, U7          |
| U11  | First closed test, without TubeGuard      | `docs/play-store/phone/`, `README.md`                                     | U8, U10             |
| U9   | TubeGuard on the phone                    | `phone/.../ui/SignInActivity.kt`, `core/.../service/TubeGuard.kt`         | U8, backend changes |
| U13  | Tell parents about shows and films        | `docs/index.html`, `docs/privacy.md`, `docs/play-store/`                  | U9                  |

U12 and U1 run first, and U1 gates U4's media assumptions and U9's reporting. U2, U3 and U5 change `:core`, the TV app's `TvLimiterApp.kt` wiring and the TV app's pad, and each leaves the TV behaving as before apart from R10. U10 starts as soon as U6 builds, so U7 and U8 can be checked on an emulator as they land. U11 starts Play's 14 day closed test with the build that needs no account, and U9 reaches the same testers later as an update. U13 goes out with U9, never before it.

### U12. Recorder pause trigger

**Goal:** Give U1 a way to send a pause from the listener and keep it paused, so the user can test it on their phone.

**Requirements:** R7; supports U1.

**Dependencies:** none.

**Files:**

- Modify: `app/src/debug/java/dev/tvlimiter/detection/DetectionListener.kt`
- Test: `app/src/testDebug/java/dev/tvlimiter/detection/` (only if the trigger adds logic beyond calling the session's pause)

**Approach:** a debug-only adb broadcast names a package; the recorder pauses that package's playing session and pauses it again on every change to playing until a second broadcast stops it, logging each pause.

**Test expectation:** none, a debug tool; U1 exercises it.

**Verification:** on the phone emulator, the broadcast pauses a playing video and a play pressed from the shade is paused again.

### U1. Real-phone media session check

**Goal:** Prove what the phone YouTube app and Chrome put in their media sessions, and that a pause holds, before anything is built on it.

**Requirements:** R2, R6, R7, R12; stop conditions.

**Dependencies:** U12; the user's phone.

**Files:**

- Create: `docs/phone/media-session-check.md`

**Approach:**

1. Download the TV debug build, which carries the YouTube recorder, in the phone's browser and install it from the Files app, so the "allow restricted settings" step appears as it does for a GitHub install. Record each step needed to grant notification access.
2. Play a regular video, a Short, a video in picture in picture, a video with the screen off, YouTube beside another app, a video on youtube.com in Chrome, and one video in YouTube Kids. Then an episode in each of Netflix, Disney+ and Prime Video, a film in one of them, and a song in a music app (to learn how to tell music apart and leave it out).
3. For each, record title, channel, length, still picture size and play state from the recorder and `dumpsys media_session`.
4. With U12's trigger, check that a pause holds when play is pressed in the notification shade, on the lock screen and in picture in picture.
5. Write the results and a go or stop call for each assumption in Assumptions.

**Test expectation:** none, a device check that produces a findings note.

**Verification:** the note answers each question above, and the plan's Assumptions are updated to match before U4 starts.

### U2. Device kind, wording and platform in core

**Goal:** Let core describe itself as a phone or tablet without changing anything the TV shows or saves.

**Requirements:** R3, R11, R15; KTD3, KTD10.

**Dependencies:** none.

**Files:**

- Modify: `core/src/main/java/dev/tvlimiter/service/HostApp.kt`, `app/src/main/java/dev/tvlimiter/TvLimiterApp.kt`
- Modify: `core/src/main/java/dev/tvlimiter/domain/TubeGuardWire.kt`, `core/src/main/java/dev/tvlimiter/service/TubeGuard.kt` (device name fallback)
- Modify: user-facing "TV" text in `core/.../ui/BlockViewModel.kt`, `SignInViewModel.kt`, `SyncNotice.kt`, `ProfileChildChoice.kt`, `core/.../domain/MonitoringConsent.kt`, `NotificationAccessGuide.kt`, and the bedtime and time warning text added on `main`
- Modify: `core/src/main/java/dev/tvlimiter/ui/PermissionStatus.kt` (Fire TV is the Fire TV feature only; a Fire tablet is its own "not supported" case)
- Test: `core/src/test/java/dev/tvlimiter/domain/DeviceSignInWireTest.kt`, `core/src/test/java/dev/tvlimiter/ui/BlockViewModelTest.kt`, `SignInViewModelTest.kt`, `SyncNoticeTest.kt`, `core/src/test/java/dev/tvlimiter/domain/MonitoringConsentTest.kt`

**Approach:**

1. Add a device kind (tv, phone, tablet) and a short device noun to `HostApp`. View models take the noun as a constructor value, so they stay free of Android.
2. `deviceAuthBody` takes the platform; the TV passes `tv`.
3. Consent and notification access text gain phone versions next to the TV text, chosen by device kind. The phone consent wording is drafted here and reviewed in U11.

**Patterns to follow:** view models built from lambdas and plain values, as in `BlockViewModelTest`.

**Test scenarios:**

- Sign-in body with platform `phone` carries `"platform":"phone"`; with `tv` it is byte for byte today's body.
- The block screen title for the whole-device limit reads "TV time is done for today" with the TV noun and "Phone time is done for today" with the phone noun.
- Sign-in, sync notice, child choice, bedtime and warning messages use the noun they are given.
- The phone consent text names the phone and never mentions a TV.
- A device whose maker is Amazon but has no Fire TV feature is reported as a Fire tablet, not a Fire TV.

**Verification:** all TV tests pass unchanged apart from the tests that now pass the TV noun.

### U3. Session rules

**Goal:** Make when parent mode, the viewer, channel allowances and the Settings unlock end, and when the picker asks, a choice of rules instead of screen off.

**Requirements:** R8, R9, R16; KTD4.

**Dependencies:** U2.

**Files:**

- Create: `core/src/main/java/dev/tvlimiter/domain/SessionRules.kt`
- Modify: `core/src/main/java/dev/tvlimiter/service/TrackingService.kt` (screen off, screen on and unlock handling, including today's `TvSettingsLock.shared.lock()` on screen off), `core/.../domain/ParentMode.kt`, `core/.../domain/Viewer.kt`, `Allowances` in `core/.../domain/BlockCache.kt` (cleared at screen off today), `HostApp.kt`, `TvLimiterApp.kt`
- Test: `core/src/test/java/dev/tvlimiter/domain/SessionRulesTest.kt`, `core/src/test/java/dev/tvlimiter/domain/ParentModeTest.kt`, `ViewerGateTest.kt`

**Approach:**

1. `SessionRules` is a pure decision on events (screen off, screen on, unlocked, boot, a time check, the app in front) with the monotonic time, returning what ends and whether to show the picker.
2. `TrackingService` registers for the unlock broadcast as well, feeds every event to the rules, and acts on the answer. The parent mode notification with its End button comes from the service on phone rules.
3. The TV rules return exactly what the service does today.

**Test scenarios:**

- TV rules: screen off ends parent mode, the viewer, allowances and the Settings unlock, and screen on asks for the picker when several profiles exist.
- Phone rules: screen off keeps the viewer; unlocked after 14 minutes keeps the viewer; unlocked after 15 minutes clears the viewer and asks for the picker.
- Phone rules with one profile never ask for the picker.
- Phone rules with the dialer or a call in front hold the picker until another app comes to the front.
- Phone parent mode ends 60 minutes after it starts, whether or not the screen went off; survives a 4 minute lock; ends after a 5 minute lock; ends at once when the parent ends it.
- A channel allowed at 23:50 is no longer allowed at 00:00.
- After a restart, phone rules ask for the picker on the first unlock when several profiles exist.

**Verification:** the TV app passes its tests and, on the TV emulator, still asks "Who's watching" after the screensaver and relocks Settings at screen off.

### U4. Counting and pausing playing media

**Goal:** Count and stop media that plays outside the full screen on phones.

**Requirements:** R5, R6, R7; KTD5, KTD6, KTD7.

**Dependencies:** U3, U1's findings.

**Files:**

- Modify: `core/src/main/java/dev/tvlimiter/service/MediaPeek.kt` (the playing packages), `core/.../service/WatchListener.kt` (session following and pausing outside `TubeGuard.enabled`, pause for any package), `core/.../service/TrackingService.kt`, `core/.../service/TickAccountant.kt`, `core/.../service/AndroidBlockActions.kt`, `SessionRules.kt` (whether playing media counts)
- Test: `core/src/test/java/dev/tvlimiter/service/TickAccountantTest.kt`, `core/src/test/java/dev/tvlimiter/service/PlayingMediaTest.kt`

**Approach:**

1. `MediaPeek` returns the packages whose session is playing, readable from the service thread.
2. On phone rules, each tick charges the foreground app and each playing package once, and the whole-device limit once in total.
3. Each tick also checks limits for every playing package that is not in front. One that is over is paused through the listener, and kept paused on every change to playing while it stays over, without starting the block screen (KTD6). The block screen covers it when it next comes to the front.

**Test scenarios:**

- YouTube in picture in picture over the home screen, playing for 10 seconds, adds 10 seconds to YouTube and 10 to the whole device.
- YouTube playing beside Chrome in split screen charges both apps, and the whole device once.
- Audio playing with the screen off charges that app.
- On TV rules, a playing app that is not in front is not charged.
- YouTube in picture in picture reaches its limit and is paused, with no block screen over the home screen.
- YouTube background audio runs out while the texting app is in front: YouTube is paused and the texting app stays uncovered.
- The whole-device limit runs out while background audio plays behind the home screen: the audio is paused.
- Play pressed from the shade on a paused over-limit app is paused again within one listener event.
- After a grant, nothing more is paused for that app.

**Verification:** on the phone emulator, running the release build with no TubeGuard address, picture in picture YouTube is counted and is paused when its limit runs out.

### U5. Longer lockout and a shared pad

**Goal:** Make guessing a passkey on a phone left alone take weeks instead of hours, and share the pad's drawing between TV and phone.

**Requirements:** R10; KTD8.

**Dependencies:** none.

**Files:**

- Create: `core/src/main/java/dev/tvlimiter/ui/PinPadDrawing.kt`
- Modify: `core/src/main/java/dev/tvlimiter/domain/PinGuard.kt`, the recovery guard in `core/.../domain/` (it reuses `PinGuard`'s lockout constants today), `core/src/main/java/dev/tvlimiter/data/PinRepository.kt`
- Modify: `app/src/main/java/dev/tvlimiter/ui/PinPadView.kt` (delegates drawing and feedback to `PinPadDrawing`, keeping its key mapping, longer codes and OK action)
- Test: `core/src/test/java/dev/tvlimiter/domain/PinGuardTest.kt`, the recovery guard's test, and a new `core/src/test/java/dev/tvlimiter/data/PinRepositoryTest.kt` (catches the saved lockout surviving a reload; misses real reboots, which the emulator checks cover)

**Approach:**

1. `PinGuard` counts rounds of five misses, doubles the wait from 60 seconds per round up to one hour, and resets on a right code. The recovery guard uses the same rule.
2. The round count and the end of the lockout are saved beside the passkey record, so closing the app keeps them. After a restart, where the monotonic clock starts again, the saved wall-clock end applies, never shorter than a full lockout.
3. The pad's circles, wave, shake, lockout text, longer codes and OK action move to `PinPadDrawing` so both apps draw the same thing.

**Test scenarios:**

- Five wrong codes lock for 60 seconds; five more after that lock for 120; the wait never passes one hour.
- A right code after a lockout ends resets the round count.
- Recovery code entry escalates the same way.
- A lockout saved, then the guard rebuilt from storage, still refuses codes until it ends.
- A lockout saved before a restart with the wall clock moved back still locks for at least the full wait.
- Existing passkey files with no lockout fields load as no lockout.

**Verification:** the TV pad, including 12-press recovery entry, looks and behaves as before on the TV emulator, apart from the longer waits.

### U6. Phone module and build

**Goal:** A `:phone` app that installs on a phone, starts the tracking service and covers an app when a limit runs out, before any polished screens.

**Requirements:** R1, R3, R5, R15; KTD1, KTD2, KTD7, KTD9, KTD12.

**Dependencies:** U2, U3.

**Files:**

- Create: `phone/build.gradle.kts`, `phone/proguard-rules.pro`, `phone/src/main/AndroidManifest.xml`, `phone/src/debug/AndroidManifest.xml`, `phone/src/main/java/dev/tvlimiter/phone/PhoneLimiterApp.kt`, `phone/src/main/java/dev/tvlimiter/phone/PhoneRoles.kt`, `phone/src/main/res/` (icon, phone wording overrides for core strings)
- Modify: `settings.gradle.kts`, `build.gradle.kts` or a shared Gradle file for the TubeGuard helper, `app/build.gradle.kts`
- Modify: `core/.../service/TickAccountant.kt` (`ExemptPackages` takes the host's extra packages)
- Test: `phone/src/test/java/dev/tvlimiter/phone/PhoneRolesTest.kt`, `core/src/test/java/dev/tvlimiter/service/TickAccountantTest.kt`

**Approach:**

1. The manifest repeats the TV's permissions, services, receiver, monitoring declaration and `specialUse` subtype, writing component names in full (`dev.tvlimiter.service.TrackingService`), since the phone's own package is `dev.tvlimiter.phone`. It has no leanback feature and no banner, and declares the notification listener unconditionally (KTD7).
2. `PhoneLimiterApp` implements every `HostApp` member on `main`, including the Settings lock screen and the time notice, plus the phone rules, the device kind and the exempt packages.
3. The debug build adds the YouTube recorder the same way the TV debug build does.

**Test scenarios:**

- The default dialer, default texting app and emergency dialer are exempt from the whole-device limit and bedtime, and so are the home screen and the app.
- With no default texting app set, only the others are exempt.
- On the TV, the exempt set is what it was.

**Verification:** `:phone` builds in both versions; the release APK without a TubeGuard address asks for no internet permission and still declares the notification listener; on the phone emulator a 1 minute app limit brings up a plain block screen.

### U10. Phone device tools and checks

**Goal:** Claude can install, drive and screenshot the phone app as it does the TV app, and the test hook and commands cover `:phone`.

**Requirements:** supports every unit's device check.

**Dependencies:** U6.

**Files:**

- Modify: `.claude/skills/tv-device/SKILL.md`, `.claude/skills/tv-device/scripts/device.sh` (a `phone` target), `.claude/agents/tv-tester.md` (phone checks), `.claude/hooks/tests-before-stop.sh`, `CLAUDE.md` (commands), `.claude/settings.json` (allow the phone target)

**Approach:**

1. The device script gains a phone emulator and a USB phone target with the phone package, and taps and swipes alongside remote keys.
2. The tester agent's phone checks cover portrait and landscape, a phone and a tablet size, KTD11's layout rules, and the R7 paths.

**Test expectation:** none, tooling. The scripts are exercised by U7 to U9's device checks.

**Verification:** the tester can install the phone debug build, finish setup and screenshot a block screen on the emulator, and the TV targets work as before.

### U7. Setup and permissions walkthrough

**Goal:** A parent can go from install to a working device by touch alone.

**Requirements:** R2, R3, R10, R15; KTD7, KTD8, KTD11.

**Dependencies:** U5, U6.

**Files:**

- Create: `phone/src/main/java/dev/tvlimiter/phone/ui/SetupActivity.kt`, `PasskeyActivity.kt`, `phone/src/main/java/dev/tvlimiter/phone/ui/Touch.kt` (buttons, rows, spacing), `core/src/main/java/dev/tvlimiter/domain/SetupSteps.kt`
- Modify: `core/.../domain/NotificationAccessGuide.kt` (phone steps, including the restricted settings step), `core/.../ui/PermissionStatus.kt` (battery, unused app pause, notifications)
- Test: `core/src/test/java/dev/tvlimiter/domain/NotificationAccessGuideTest.kt`, `core/src/test/java/dev/tvlimiter/domain/SetupStepsTest.kt`

**Approach:**

1. `SetupSteps` is a pure list that says which steps are needed and done, given what is granted, the install source, the Android version and the maker. Steps Android reports gate completion; a maker's battery step counts as done once the parent confirms it.
2. The setup screen shows one step at a time and re-checks on return.
3. The passkey pad shows four arrow buttons on `PinPadDrawing`.

**Test scenarios:**

- A GitHub install on Android 13 shows the restricted settings step before notification access; a Play install does not.
- On Android 12, there is no notifications step.
- A device that can't grant display over other apps, or a Fire tablet, ends setup with a plain "not supported" message.
- Setup is not done while any reported step is missing, and is done when all are granted and the Samsung battery step is confirmed.
- Coming back from Settings with usage access granted moves to the next step.

**Verification:** on the phone emulator, a fresh install reaches a working state through the screens alone.

### U8. Parent screens and cover screens

**Goal:** Every TV screen has a touch version on the phone.

**Requirements:** R4, R7, R8, R9, R10, R16; KTD11.

**Dependencies:** U4, U6, U7.

**Files:**

- Create in `phone/src/main/java/dev/tvlimiter/phone/ui/`: `HomeActivity.kt`, `PinGateActivity.kt`, `AppPickerActivity.kt`, `ScheduleEditorActivity.kt`, `BedtimeEditorActivity.kt`, `ReportActivity.kt`, `ProfileEditorActivity.kt`, `RecoveryActivity.kt`, `RecoveryCodesActivity.kt`, `BlockActivity.kt`, `WhoActivity.kt`, `SettingsLockActivity.kt`, `GuardedActivity.kt` (the base class that asks for the parent passkey before any parent screen, as the TV's does)
- Modify: `phone/src/main/AndroidManifest.xml`, `phone/.../PhoneLimiterApp.kt`
- Test: none new for the activities; view model coverage stays in `core/src/test`.

**Approach:**

1. Each activity uses the same core view model and repositories as its TV twin (Appendix), with touch layouts under KTD11.
2. The app picker lists apps by name with a search box at the top; the schedule editor shows the seven days with a minus and plus per day and "copy to all days", using `ScheduleEditorState`'s copy helpers.
3. Cover screens keep the TV's single-instance, out-of-recents setup, and Back goes home. The time warning shows through the host's time notice.
4. The usage chart and the QR drawing are copied from the TV app or moved to `:core` when both need them unchanged.

**Test expectation:** none for the views themselves; the logic they show is the core view models' and is already tested. Device checks in U10 cover the screens.

**Verification:** on the phone emulator, a parent sets an app limit, a schedule and a bedtime, adds a second profile, and the child sees "Who's watching" after a 15 minute lock and the block screen when time runs out, with each grant choice working.

### U11. First closed test, without TubeGuard

**Goal:** Start Play's 14 day closed test as early as possible with the build that needs no account.

**Requirements:** R1, R15.

**Dependencies:** U8, U10, the app name decision.

**Files:**

- Create: `docs/play-store/phone/listing.md`, `docs/play-store/phone/data-safety.md`, `docs/play-store/phone/reviewer-notes.md`, phone screenshots
- Modify: `docs/privacy.md`, `README.md` (a phone section, including what it does not protect against on a phone: clearing storage, force stop, quick settings, uninstall, guest mode, other browsers, and that without TubeGuard nothing tells the parent), `.claude/skills/tv-release/` (build and check both apps)

**Approach:**

1. The listing and reviewer notes explain the monitoring, the `specialUse` service, display over other apps, usage access and notification access in plain words a parent understands, with no em dashes.
2. The privacy policy covers the phone, and says what leaves the device only with TubeGuard.
3. TubeGuard (U9) reaches the same testers later as an update to this listing, with the data safety answers updated then.

**Test expectation:** none, docs and release tooling.

**Verification:** a signed release APK and Play bundle build for the phone, and the listing text passes a read by the user.

### U9. TubeGuard on the phone

**Goal:** A signed-in phone or tablet reports, syncs and blocks videos as a TV does.

**Requirements:** R11, R12, R13, R14, R15, R17.

**Dependencies:** U8, the backend changes (Dependencies).

**Files:**

- Create in `phone/src/main/java/dev/tvlimiter/phone/ui/`: `ConsentActivity.kt`, `SignInActivity.kt`, `VideoBlockActivity.kt`
- Modify: `core/src/main/java/dev/tvlimiter/service/TubeGuard.kt` (a check-in as soon as a permission is lost while online), `core/.../domain/TubeGuardWire.kt` (the check-in body carries the three permission states), `core/.../service/WatchListener.kt`
- Test: `core/src/test/java/dev/tvlimiter/ui/SignInViewModelTest.kt`, `core/src/test/java/dev/tvlimiter/domain/TubeGuardWireTest.kt`, `core/src/test/java/dev/tvlimiter/data/HeartbeatTriggerTest.kt`

**Approach:**

1. Sign-in shows the QR code and a button that opens the sign-in link on the same device. The backend signs that browser out after approval.
2. Each tick compares the three permissions with the last check-in; a loss queues one check-in for the next moment the device is online.
3. What U1 found decides whether Shorts and Chrome are reported; the assumptions' fallbacks apply otherwise.
4. The listener follows every app's media session, not only YouTube's (`YouTubePackages` stays for YouTube-only rules such as Shorts). A non-YouTube report carries the app package and the session's title, subtitle (show and episode, or artist) and length, in the same report queue.

**Test scenarios:**

- A phone signs in with platform `phone`, a tablet with `tablet`.
- The same-device button opens the sign-in link the backend returned.
- The check-in body carries notification access, usage access and display over other apps; a TV's body adds the two new fields without changing the old one.
- Losing display over other apps while online sends one check-in with it off; losing it twice before it returns still sends one.
- Losing usage access while offline sends the check-in when the connection returns.
- A video block on the phone offers the same choices as the TV's.
- A Netflix episode playing for 10 seconds queues one report with the Netflix package, the show and episode title and the length.
- A song playing in a music app queues no report.
- A Netflix episode rated over the child's limits is paused and covered.

**Verification:** against a local TubeGuard backend with the Dependencies changes, a phone emulator signs in as a phone, receives a limit set on the web, reports a watched video, blocks one over the child's limits, and turning off display over other apps shows on the parent side.

### U13. Tell parents about shows and films

**Goal:** Parents learn that shows and films are checked and never use their hours, at the moment it becomes true.

**Requirements:** R17, R18.

**Dependencies:** U9 shipped, and the per-kid pricing with its pool built in TubeGuard (cost savings plan, item 1).

**Files:**
- Modify: `docs/index.html` and `docs/assets/plans.js` (the marketing page, which still shows the old plans by TV; its plan table, its "what we collect" list and its "never gets anything from other apps" line), `docs/privacy.md`, `docs/play-store/listing.md`, `docs/play-store/phone/listing.md`, `docs/play-store/data-safety-tubeguard.md`
- Modify in the TubeGuard repo: the web app's plan page and pool display

**Approach:**
1. One sentence everywhere: "Shows and films are always checked and never count toward your hours."
2. The plan tables show the per-kid prices and hours from the cost savings plan, with shows and films as their own row marked unlimited.
3. The privacy texts and Data safety answers list what is sent for a show or film: the app, the title, the show and the length.
4. Wording follows `CLAUDE.md`: plain words a parent understands, no em dashes.

**Test expectation:** none, page and document text. The page's existing tests or checks, if any, keep passing.

**Verification:** the marketing page and both listings state the rule and match the prices in the cost savings plan, and no page still says nothing is read from other apps.

---

## Verification Contract

| Gate              | Command or check                                                                                                                | Applies to                                   |
| ----------------- | ------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------- |
| Unit tests        | `./gradlew :core:testDebugUnitTest testGithubDebugUnitTest testPlayDebugUnitTest` (the flavor tasks run in `:app` and `:phone`) | every unit that changes Kotlin               |
| Lint              | `./gradlew :core:lintDebug lintGithubDebug lintPlayDebug`                                                                       | every unit that changes Kotlin or a manifest |
| Builds            | `./gradlew assembleGithubDebug :phone:assembleGithubDebug`, and the release builds before U11                                   | U6 onward                                    |
| Offline release   | the phone release build with no TubeGuard address, installed on the emulator for U4's check                                     | U4, U6                                       |
| TV unchanged      | the `tv-tester` agent on the TV emulator: setup, block screen, "Who's watching", Settings lock, recovery entry                  | U2, U3, U4, U5                               |
| Phone on emulator | the `tv-tester` agent's phone checks                                                                                            | U6 to U9                                     |
| Real devices      | the user's phone (U1), then a Pixel on Android 16 and a Samsung tablet                                                          | U1, U4, U11                                  |

---

## Definition of Done

- Every unit's verification is met and every gate above passes.
- The TV app's behavior is unchanged apart from R10's longer lockout, checked on the TV emulator.
- The README, `CLAUDE.md` and Play documents describe the phone app.
- No code from abandoned approaches is left in the diff.

---

## Appendix

### TV screens and their phone twins

| TV activity (`app/`)                    | Phone activity (`phone/`)               | Shared core pieces                                          |
| --------------------------------------- | --------------------------------------- | ----------------------------------------------------------- |
| SettingsActivity                        | HomeActivity                            | LimitSummary, PermissionStatus, SignInViewModel, SyncNotice |
| PinSetupActivity                        | PasskeyActivity                         | PasskeyState, PinRepository, PinPadDrawing                  |
| PinGateActivity                         | PinGateActivity                         | SettingsUnlock                                              |
| GuardedActivity                         | GuardedActivity                         | SettingsUnlock                                              |
| WelcomeActivity                         | SetupActivity                           | FirstRun, OnboardingRepository, SetupSteps                  |
| AppPickerActivity                       | AppPickerActivity                       | InstalledApps, LimitsRepository                             |
| ScheduleEditorActivity                  | ScheduleEditorActivity                  | ScheduleEditorState                                         |
| BedtimeEditorActivity                   | BedtimeEditorActivity                   | bedtime domain and storage                                  |
| ReportActivity                          | ReportActivity                          | UsageReport, HistoryRepository                              |
| ProfileEditorActivity                   | ProfileEditorActivity                   | ProfileChildChoice                                          |
| RecoveryActivity, RecoveryCodesActivity | RecoveryActivity, RecoveryCodesActivity | recovery codes and their guard                              |
| TvSettingsLockActivity                  | SettingsLockActivity                    | TvSettingsLock                                              |
| TimeUpNotice                            | the host's time notice                  | time warnings                                               |
| TubeGuardActivity                       | ConsentActivity, SignInActivity         | SignInViewModel, MonitoringConsent                          |
| BlockActivity                           | BlockActivity                           | BlockViewModel                                              |
| WhoActivity                             | WhoActivity                             | WhoViewModel                                                |
| VideoBlockActivity                      | VideoBlockActivity                      | VideoBlockViewModel                                         |
