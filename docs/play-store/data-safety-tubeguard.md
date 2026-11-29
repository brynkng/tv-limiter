# Data safety answers for the TubeGuard build (draft)

Draft, November 29, 2026. These replace the "collects no data" answers in [listing.md](listing.md) as soon as any build with a TubeGuard address is uploaded to Play, on any track. Play has one Data safety form per app, not per build, so the form has to describe the TubeGuard build even while the plain build is also on Play.

Check every answer against the code and [docs/privacy.md](../privacy.md) right before submitting. The in-app disclosure (`domain/MonitoringConsent.kt`) lists the same things, and the three must agree.

## Data collection and security

| Question | Answer |
| --- | --- |
| Does your app collect or share any of the required user data types? | **Yes** |
| Is all of the user data collected by your app encrypted in transit? | **Yes.** Release builds talk to TubeGuard only over HTTPS. |
| Do you provide a way for users to request that their data is deleted? | **Yes.** Signing out on the TV, or removing the TV in the TubeGuard parent app, stops reporting. Deleting the family's TubeGuard account deletes what TubeGuard holds. Uninstalling or clearing storage deletes what the TV holds. |

## Data types

Every type below is collected only after a parent signs the TV in to TubeGuard and agrees to the disclosure, so each one is **optional** ("users can choose whether this data is collected"). None is **shared**: it goes only to TubeGuard, the developer's own service. Services that process data for TubeGuard (Cloudflare for hosting, Google's AI for rating) are service providers, which Play does not count as sharing.

| Play category | Data type | What it is in TV Limiter | Purposes | Processed ephemerally? |
| --- | --- | --- | --- | --- |
| App activity | App interactions | Each YouTube video watched: title, channel, length, when, which parts were played, where the player is. Daily YouTube and ad time per child. Whether notification access is on. | App functionality | No |
| App activity | Installed apps | The names and package names of the apps on the TV, so a parent can set limits from the parent app. | App functionality | No |
| App activity | Other actions | A child's Ask a parent request, and a parent allowing a video on the TV. | App functionality | No |
| Photos and videos | Photos | One still picture (about 320 by 180) of each YouTube Short, taken from YouTube's player, never from the screen. Deleted once rated. | App functionality | See note 1 |
| Personal info | Name | The children's names on the TV's profiles, as the parent typed them. | App functionality | No |
| Personal info | Other info | Each profile's age group, the TV's limits, and whether a parent passkey is set (never the passkey). | App functionality | No |
| Device or other IDs | Device or other IDs | The device ID and token TubeGuard gives the TV when it signs in, and the TV's name. | App functionality, Account management | No |

Not collected: location (the TV's time zone is sent, but Play does not count a time zone as location), contacts, messages, audio, files, web browsing, health, financial info, crash logs, diagnostics, advertising IDs.

## Notes and open points

1. **Shorts pictures and "processed ephemerally".** Play allows that answer only when the data is held in memory just long enough to serve the request. TubeGuard may queue a picture before rating it, so the safe answer is **No** unless the backend can show it never writes the picture anywhere. Ask the backend owner before ticking it.
2. **"Collected" includes data that is deleted soon after.** That is why the Shorts pictures are listed at all.
3. **Data from children.** The listing targets 18 and over, but the data is about children. The form has no special question for that; the privacy policy and the in-app disclosure carry it. If Google ever moves the app into the Families program, these answers need another look.
4. **Account deletion.** Play requires a web link for deleting an account when an app lets people create one. Accounts are created in the TubeGuard web app, not on the TV, so this may not apply, but have a delete account page ready to link in case the reviewer asks.
5. **Privacy policy link.** The form needs it. Publish the updated docs/privacy.md first: the version live today says the app sends nothing.
