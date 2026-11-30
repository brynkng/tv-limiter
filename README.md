# TV Limiter

An Android TV app that sets daily time limits for each app and for the TV as a whole. Each limit can have a different value for every day of the week. When time runs out, the app is covered by a block screen, and only someone who knows the passkey can add more time.

TV Limiter is free and open source under the GPL-3.0 license. The versions you can download have no internet permission, so nothing they record ever leaves the TV. See the [privacy policy](https://brynkng.github.io/tv-limiter/privacy).

## Download

- **Google Play:** coming soon.
- **GitHub:** download `tv-limiter-<version>.apk` from the [latest release](https://github.com/brynkng/tv-limiter/releases/latest) and install it with `adb` as described under [Install on the TV](#install-on-the-tv).

## Support

TV Limiter is free. If it helps your family, you can leave a tip on [Venmo (@bk.ceramics)](https://venmo.com/u/bk.ceramics).

## What it does

- **App limits.** Pick any launchable app and give it a number of minutes for each weekday. Any day can be set to "no limit".
- **A whole-TV limit.** One limit for all viewing, with the same weekday table. It counts time in every app except the exempt ones listed below. It starts out turned off.
- **Bedtime.** A time each night when the TV locks, and a time the next morning when it unlocks, with the same weekday table as the limits (for example 8:00 PM to 7:00 AM on school nights and 9:30 PM to 8:00 AM on Friday). Any night can have no bedtime. It counts the same apps as the TV limit and starts out turned off. At bedtime the block screen says "It's bedtime" and when the TV turns back on. After the passkey, a parent can let the TV stay on for 15, 30 or 60 more minutes, or for the rest of the night. Each profile has its own bedtime, and a new profile starts with a copy of the first one's.
- **Warnings before time runs out.** A small note appears in the corner over the show 10, 5 and 1 minutes before a limit or bedtime covers the app, for example "5 minutes of YouTube left today" or "Bedtime in 1 minute". It takes no presses, so the show keeps playing. Opening an app with 3 minutes left warns right away, then again at 1 minute. Added time starts the warnings over. Warnings start out on and apply to every profile.
- **Finishing a show.** A parent can let the show that's on finish when time runs out, for up to 5, 10, 15, 20 or 30 minutes. The note says "Time's up. You can finish this show." and the TV locks when the show ends, when a different show or episode starts, when nothing has played for a minute, when the child leaves the app, or when the minutes run out, whichever comes first. Seeing when a show ends needs notification access, which only a TV signed in to TubeGuard has. In the downloads above, the show that's on simply gets the extra minutes, and the TV locks when they're up or when the child leaves the app. The settings screen and the note say which one applies. It works at bedtime too. It happens once each time a limit runs out, so reopening the app afterwards is covered at once, and the extra minutes count as time used. It starts out off and applies to every profile.
- **The tightest limit wins.** A minute in an app counts against that app's limit and against the TV limit. Whichever has less time left decides when to block.
- **A block screen that says why.** It names the limit that ran out: "YouTube is done for today" or "TV time is done for today". From there the child can only go home or ask a parent for more time. Leaving the block screen never resumes the blocked app.
- **Adding time.** After the passkey, the owner picks +15 min, +30 min, +60 min, or rest of today. The extra time goes only to the limit that ran out, and only for today.
- **Parent mode.** After the passkey, the block screen also offers **Parent mode until the TV sleeps**. Nothing is counted or blocked until the screensaver starts or the screen turns off, so a parent can watch without using up the child's time. It can also be started or ended early from the home screen. It is kept only in memory, so restarting the app always ends it. Starting or ending it also forgets who was watching, so the next app opened asks "Who's watching" again (unless the TV has a single profile with no passkey).
- **Profiles.** Every TV starts with one profile, "Kids", which works just like before: no picker and no extra presses. Add a profile for each child and a "Who's watching" screen covers the TV every time it starts or wakes. Each child picks their name and has their own limits, time used and history. A child's passkey is up to the parent at any age: a profile without one starts with one press, and a profile with one asks for it, so a child can't pick a sibling's more generous limits. The Parent tile always takes the parent passkey and starts parent mode, and it is the one selected when the screen comes up.
- **The TV's settings are locked.** Opening the TV's own Settings app brings up the parent passkey, so a child can't clear TV Limiter's data, force stop it or turn off its permissions there. After the passkey, Settings stays open until another app comes to the front or the screen turns off, and that time isn't counted. Parent mode skips the passkey, and so do the system screens TV Limiter's own settings open. Until a parent passkey exists, Settings opens freely, so first setup can grant permissions. A parent can turn the lock off under **Advanced**.
- **Daily reset.** Usage and grants reset at local midnight, and each day uses that weekday's value.
- **Survives reboots.** Tracking starts again after a reboot and keeps the time already used today.

An example: YouTube has 60 minutes on Tuesdays and the TV has 180. By the afternoon, YouTube has been on for 50 minutes and other apps for 120. Ten more minutes of YouTube uses up both limits at once. The block screen says "YouTube is done for today", and opening any other app then shows "TV time is done for today". If the owner grants YouTube +30 min, the block screen moves straight on to the TV limit's grant menu without asking for the passkey again, because both limits ran out together. Each grant is recorded for its own limit.

### Exempt apps

This app and the home launcher never count and are never blocked, so there is always a way back to the passkey. Everything else counts toward TV time, including the system Settings app when its lock is off.

## TubeGuard (optional)

TV Limiter can also pair with a TubeGuard family and tell the family's parent app which YouTube videos were watched on the TV. This is switched off in the downloads above: it only exists in a build made with a TubeGuard address, so those builds have no internet permission and nothing leaves the TV.

A TubeGuard family can have several children on one TV. Each TV Limiter profile can be linked to one of them: in the profile's editor (after the passkey), **TubeGuard child** lists the children TubeGuard has for this TV, plus **Not linked**. A video is then reported for the child of the profile that was picked when it started, and that child's TubeGuard settings decide the alerts and blocking. A profile that is not linked is reported with no child, and TubeGuard uses the strictest settings among the TV's children. A TV that has only the one "Kids" profile and one TubeGuard child links them on its own. While a profile is linked to a child the TV lists, its name is that child's TubeGuard name (the first 20 characters) and can't be changed on the TV: the editor shows it with a note to rename the child in the TubeGuard app, and the name follows any rename at the TV's next check-in. **Not linked** keeps the last name and makes it editable again. A TV that isn't connected to TubeGuard lets a parent rename profiles freely. If a parent removes a child from the TV in the parent app, the profile shows **Not linked** again after the TV's next check-in.

In a build that has one, a fresh TV first shows a welcome screen with **Sign in with TubeGuard** and **Use without an account**. Signing in first shows a screen that lists what the TV will send to TubeGuard, with **Agree and sign in** and **Not now**; nothing is sent until a parent agrees, and signing out means the next sign-in asks again. Then it shows a QR code and a short code: the parent scans the code with their phone (or types the code at the address shown), signs in to TubeGuard, taps the same picture the TV shows next to the code (one of six, so only someone looking at this TV can connect it), picks the children and approves, and the TV connects on its own within a few seconds. A wrong picture stops that code, and the TV shows a new one with a note saying why. The parent then chooses the passkey and allows notification access. A TV that is already set up has **Sign in with TubeGuard** on the settings screen (after the passkey). From then on, each YouTube video is sent with its title, channel, length and how long ago it was watched, within seconds of it starting (a video of a minute or more after 5 seconds of play, a short video other than a Short about 10 seconds after it ends). YouTube plays ads under the video's own title, so if the first length seen was an ad's, the TV sends the video's real length again a moment later as a correction for the same watch. The TV also tells TubeGuard which parts of the video were played, as start and end positions in seconds (for example 0 to 70 and 900 to 940) and where the player is right now, with the first report, then as soon as 10 seconds have been played (once), about every 30 seconds while the video plays, when a minute has been played, and when the watch ends. TubeGuard uses this to have only the parts a child actually watched checked, in 5 minute pieces, and to start checking a video only once 10 seconds of it have been played, so a video opened by mistake costs nothing and shows as not checked. The positions come from YouTube's player, and time spent on ads is left out. A short visit to a long video is checked for about as much as was played, not the whole video. Nothing is sent while parent mode is on. A small check-in goes out every few hours saying whether notification access is still on. With each check-in, and once a new day starts, the TV also sends today's and yesterday's YouTube time for each profile (with the child it is linked to, or none) and how much of that time was ads, so the parent app can show where the time went. While connected, the TV's ongoing notification says it is monitored by the family's TubeGuard parent app, and so does a line on the settings screen, the "who's watching" screen and the block screens, since many TVs hide ongoing notifications. **Sign out of TubeGuard** on the same screen stops it and deletes anything not yet sent. While signed in, the TV's profiles and limits are also kept in the TubeGuard account, so a parent can change them from the parent app. The TV sends its changes when a parent leaves Settings, picks up changes from the account every 2 minutes while the screen is on, and keeps enforcing its own copy with no network. It sends whether a parent passkey is set, never the passkey or its hash. A parent can send it a new parent passkey from the parent app (see Forgotten passkey). Signing out deletes the account's copy and leaves every setting on the TV as it was.

YouTube's Shorts show no title or channel, only a length and a still picture. An item with no title that has played for 5 seconds, and is 4 minutes long or less, is treated as a Short (a regular video is also untitled for a moment while it loads, so a short wait keeps those from counting). Each Short is sent about 5 seconds after it starts, not when it ends, with its length and a small still picture of it (a JPEG about 320 by 180). TubeGuard looks at that one picture to rate the Short, then deletes it. Only Shorts send a picture, nothing else on the screen is ever sent, and a Short of a family on the free plan is never rated, so its picture is not kept at all. If a child's Shorts setting is Block, the TV covers every Short as soon as it is recognized, using the setting TubeGuard last sent it, so it works even before TubeGuard answers. In Shorts the block screen says "Shorts are turned off." and the first button reads **Leave Shorts** ("Press Back to leave Shorts"); allowing a whole channel is not offered, since a Short has none.

When TubeGuard says a video is over one of the family's limits (a video or channel a parent blocked, a video like one a parent blocked, a topic that is switched off, a video rated for older kids than the child's age limit, a Short while Shorts are off, or a category over the child's limit), the TV pauses it and covers it with a block screen. The screen says why in plain words ("This video has a lot of scary or creepy parts.", "This channel is blocked.") and never shows what the parents see. A video rated above the child's age limit says "This video is for older kids (13+)." It offers **Pick another video** (the cover comes off the paused player and a note says to press Back), **Go home**, and **Ask a parent**, which sends the family's parents a notice with the video and the reason and waits on the screen ("Asked. Waiting for a parent.") for them to approve or say no. A parent in the room can instead choose **I'm a parent** and enter the passkey, then allow this video (kept as approved in TubeGuard), allow its channel until the TV sleeps, or start parent mode until the TV sleeps. Only a video that is over a limit is blocked: a video that is only close to one is just an alert, and parent mode blocks nothing. A video TubeGuard has not decided on yet keeps playing, and if TubeGuard can't be reached nothing is blocked. The TV remembers blocked videos for a day, so playing one again is covered at once. It checks with TubeGuard again each time, though, so a block that no longer holds (a parent unblocked it, a limit was loosened) is dropped, and a block whose reason changed shows the new reason.

```sh
./gradlew assembleGithubRelease -PtubeguardUrl=https://your-tubeguard-address
```

Debug builds default to `http://10.0.2.2:8787`, which an emulator uses to reach a TubeGuard backend running on the same computer.

## Build

You need Android Studio's bundled JDK 21 (the system default Java may be older).

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew assembleGithubDebug        # builds app/build/outputs/apk/github/debug/app-github-debug.apk
./gradlew :core:testDebugUnitTest testGithubDebugUnitTest    # runs the unit tests on your computer
```

There are two versions of the app. `github` has the donation button and `play` does not; otherwise they are the same.

To make signed release builds, create `keystore.properties` in the project folder (git ignores it):

```properties
storeFile=/absolute/path/to/upload-key.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

```sh
./gradlew assembleGithubRelease   # signed APK for GitHub releases
./gradlew bundlePlayRelease       # signed app bundle to upload to Google Play
```

The first build downloads a few Gradle plugins, so it needs network access.

## Install on the TV

1. On the TV, open Settings, find the build number (usually under Device Preferences > About), and press OK on it seven times to turn on developer options.
2. In developer options, turn on USB debugging or network debugging, and note the TV's IP address.
3. From your computer:

   ```sh
   adb connect <tv-ip>
   adb install -r tv-limiter-<version>.apk   # or app/build/outputs/apk/github/debug/app-github-debug.apk
   ```

   Accept the debugging prompt on the TV with the remote.

4. Grant the two permissions the app needs. Some TVs hide these screens in Settings, so `adb` is the reliable way:

   ```sh
   adb shell appops set io.github.brynkng.tvlimiter GET_USAGE_STATS allow
   adb shell appops set io.github.brynkng.tvlimiter SYSTEM_ALERT_WINDOW allow
   ```

   Usage access lets the app see which app is in front. "Display over other apps" lets it bring up the block screen.

5. **Turn off USB and network debugging, and developer options, when you are done.** While debugging is on, anyone on your network with an `adb` app can connect, accept the prompt with the remote, and clear or edit this app's data.

## First run

Open TV Limiter from the home screen. With no passkey set, it asks you to choose one (6 arrow presses), entered twice. If the two entries don't match, you start again.

After that, opening the app asks for the passkey and then shows the home screen:

- The whole-TV limit first, then each app limit. Each row has a bar for the time left today (mint while there is time, pink once it runs out) and notes any time added today.
- **When time runs out** turns the warnings on or off and picks how long a show may finish (or off).
- **Add an app** opens a grid of installed apps, using each app's TV banner where it has one.
- Choosing a limit opens its edit screen. It shows how today stands and has one row per weekday with a bar for that day's limit. Left and right change the value in 15-minute steps, up to 24 hours. Going below 0 sets the day to "no limit". There are buttons to copy Monday to every day, copy Monday to the other weekdays, copy Saturday to Sunday, turn the limit on or off, and delete it.
- **Remove added time.** When time was added to a limit today from the block screen, its edit screen says how much and offers **Remove added time**. That takes back all of today's added time for that limit, including "rest of today". If the limit is then used up, the app is blocked again within a couple of seconds.
- **See screen time history** shows a chart of TV time by day (last 7), week (last 8) or month (last 6). Left and right on the chart pick a bar; the list beside it shows the most used apps in that period. History starts the first night after this version is installed, and the last 400 days are kept in `history.json`.
- If a permission is missing, a card says which, why it's needed, and offers a button to the matching system screen and the `adb` command.
- **Advanced**, at the bottom, is closed each time the home screen opens. Opening it shows:
  - **Change passkey**, which asks for the current passkey, then the new one twice. Wrong current passkeys count toward the same 5-try lockout.
  - **Recovery codes**, for a forgotten passkey (see Forgotten passkey). It says how many are left, in pink when there are none.
  - **Lock the TV's settings**, on unless a parent turns it off.
  - "Tracking is on" when both permissions are granted, and whether YouTube videos are being reported.

The app locks again whenever it goes to the background, so returning to it from the recent apps list asks for the passkey.

## The passkey

The passkey works like an Xbox passkey: it's 6 presses of the remote's arrow buttons, for example up, up, left, down, right, up. That gives 4,096 possible passkeys, and after 5 wrong tries entry is locked for a minute.

- The screen shows only six circles that fill in as you press. Every arrow fills the next circle the same way, so someone watching the TV can't tell which arrows you pressed. Only someone watching your hand on the remote could.
- The passkey is checked as soon as the sixth press is in. There is no OK step. The number keys and holding an arrow down do nothing extra. OK does nothing either, except on the parent passkey screen of a TV with recovery codes, where it opens the screen for one.
- Back clears a partial entry. Back again leaves the screen.
- A wrong passkey clears the entry and shows how many tries are left. After 5 wrong tries in a row, entry is locked for 60 seconds with a countdown. The lockout is shared by every passkey prompt in the app and isn't reset by leaving the screen.

## What it does not protect against

- **Changing the clock.** Moving the TV's clock forward starts a new day's limits early.
- **The TV's own Settings, with its lock turned off.** In Settings > Apps > TV Limiter, anyone with the remote can press **Clear storage** (this deletes the limits and the passkey, and the next launch lets them set a new passkey), **Force stop** (tracking stops until the next reboot or until the app is opened), or revoke usage access or "display over other apps" (tracking or blocking silently stops). With the lock on, Settings can still show for up to 2 seconds before the passkey covers it, and a TV that opens parts of its settings from another app may not be covered.
- **Leaving debugging on.** See step 5 above.
- **Watching the remote** while the passkey is entered.
- **Picture-in-picture or background audio.** A blocked app that keeps playing in a small window or in the background is not stopped.
- **Uninstalling** the app.

## Forgotten passkey

On a TV signed in to TubeGuard, a parent can set a new parent passkey from the TV's settings page in the TubeGuard parent app, by pressing arrows twice. The phone sends the TV only a salted hash of the new passkey, never the passkey, and every parent in the family gets an email. The TV picks it up within a few minutes while it is on, clears any lockout, and says once in Settings that the passkey was changed in the TubeGuard app.

Any TV can also have recovery codes. Under **Advanced** on the settings screen, **Recovery codes** makes 5 codes of 12 arrow presses each, shown as arrows in groups of four (for example ↑↓←→  ↑↑↓↓  ←→←→). Write them down and keep them away from your child. They are shown only once: the TV keeps only a salted hash of each, so it can check a code but can't show it again. Making new codes stops the old ones from working.

If you forget the parent passkey, press OK on the passkey screen and enter one of the codes. Each code works once. A right code lets you either **Choose a new passkey** (entered twice, without the old one) or **Open settings** as if you had entered the passkey. Wrong codes have their own 5-try lockout, so a child who locked out the passkey can't also block a code. With 12 presses there are about 16 million possible codes, so guessing one at 5 tries a minute would take years.

On a TV that is not signed in and has no recovery codes left, turn debugging back on, connect with `adb`, and run:

```sh
adb shell pm clear io.github.brynkng.tvlimiter
```

This clears the passkey and all limits. Grant the two permissions again afterward, then set up a new passkey.

## Project layout

```text
core/src/main/java/dev/tvlimiter/   code any TV Limiter app can share
  domain/   limits, weekday tables, the tightest-limit evaluation, usage counting, passkey hashing, passkey entry state
  data/     JSON files for limits, today's usage and the passkey, written atomically
  service/  the tracking service, foreground app detection, boot start, TubeGuard
  ui/       the screens' logic (view models), which has no Android views
core/src/test/java/dev/tvlimiter/   unit tests that run on your computer
app/src/main/java/dev/tvlimiter/    the TV app
  ui/       settings screens, the block screen, passkey entry, the screen time report
docs/       privacy policy (served by GitHub Pages), Play Store listing, ideation and the implementation plan
```

## License

TV Limiter is licensed under the [GNU General Public License v3.0](LICENSE). You can use, study, change and share it; if you publish a changed version, it must use the same license and include its source.

## Fonts

The app uses [Lexend](https://www.lexend.com/), under the SIL Open Font License. The license is in `third_party/lexend/OFL.txt`.
