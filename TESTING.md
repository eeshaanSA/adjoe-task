# Testing record

Last updated: 12 December 2026.

## Summary

| Layer | Result |
| --- | --- |
| `./gradlew assembleDebug` and `assembleRelease` | Pass, no compiler warnings |
| Unit tests (`./gradlew testDebugUnitTest`) | 100 of 100 pass |
| Android lint | No code issues. Only "newer version available" notes for versions pinned on purpose |
| Compose previews | 13 previews, one per screen state, in `ui/Previews.kt` |
| Emulator, live SDK | Init, terms, usage access, status, 13 live campaigns, view events, details, catalog and refresh all work |
| Not testable on the emulator | Installing a game (needs a Google account), so "My games" rows and "Play now" were not seen with live data |

## Test setup

- Emulator: Android 15 (API 35), Google Play system image, arm64.
- App: debug build, `com.adjoetest.app`, SDK `io.adjoe:adjoe-sdk-android:4.5.2`.
- SDK logs switched on with `adb shell setprop log.tag.Playtime INFO`.
- Logs read with `adb logcat`, filtered to the tags `Playtime` (adjoe's) and
  `FitStepPlaytime` (ours).
- Two networks, both without VPN:
  1. A university network that blocks adjoe's API host. Used for the error
     paths.
  2. A phone hotspot. Used for everything live. The public IP is in Australia.

## What adjoe's backend answered for this SDK hash

These answer the open questions from `PLAN.md`.

| Question | Answer seen on the emulator |
| --- | --- |
| Is Studio enabled? | Yes. `getCampaigns` returned 13 campaigns. No `DISABLED_STUDIO_INTEGRATION` |
| Does an emulator get campaigns? | Yes, 13 |
| What does `getStatus()` say? | `initialized=true, available=false, states=[GEO_MISMATCH]` from an Australian IP |
| Are campaigns returned despite that status? | Yes. adjoe's docs say test users can still get campaigns when `campaignsAvailable` is false |
| Is view tracking enabled? | No. SDK log: `[ExecuteEngagementManager] View Tracking feature is not enabled` |
| Installed campaigns | 0 (nothing installed on this device) |

Because of the fourth row, **debug builds request campaigns even when the
status says unavailable**, and mark the shelf with a note. Release builds
follow adjoe's rule and show the status message. See
`PlaytimeConfig.REQUEST_CAMPAIGNS_WHEN_UNAVAILABLE`.

## Checklist

Result is **pass**, **fail**, **blocked** or **not run**. "Unit" means covered
by an automated test with a fake SDK. "Emulator" means seen on the device.

### Setup and initialization

| # | Use case | Unit | Emulator | Notes |
| --- | --- | --- | --- | --- |
| 1 | App builds and starts without crashing | n/a | pass | No `FATAL EXCEPTION` in logcat in any run |
| 2 | adjoe dependency 4.5.2 resolves from adjoe's Maven repo | n/a | pass | |
| 3 | `setPlaytimeOptions` is called with user ID, SDK hash and placement | pass | pass | SDK log shows `userId=8ab6…` and `placement=Rest day shelf` |
| 4 | User ID is generated once and stays the same | pass | pass | Same ID across more than ten app starts |
| 5 | Initialization succeeds | pass | pass | `[Init] Initialized successfully`, about 1 second |
| 6 | Initialization fails, network unreachable | pass | pass | `7E777BC8-18: Network connection failed`. App shows "Can't reach the games", the code, and **Retry** |
| 7 | Initialization fails, device offline (airplane mode) | pass | pass | `7E777BC8-3: A server error occurred (HTTP 702)`, not retryable. Message and code, **no Retry** |
| 8 | Retry button starts initialization again | pass | pass | |
| 9 | Returning to the app after an error tries again by itself | pass | pass | |
| 10 | SDK never calls back → timeout instead of hanging | pass | pass | Seen once with the earlier 30 s limit; now 60 s |
| 11 | SDK throws an exception → no crash | pass | not run | Cannot be provoked on a device |

### Terms and usage access

| # | Use case | Unit | Emulator | Notes |
| --- | --- | --- | --- | --- |
| 12 | Terms card is shown before any campaign request | pass | pass | No `Fetching campaigns` line before the tap |
| 13 | "Agree and continue" saves consent and continues | pass | pass | |
| 14 | SDK reports `TOS_NOT_GIVEN` → terms card again | pass | not run | Did not occur |
| 15 | SDK's own terms flag turns true on the first campaign request | n/a | pass | `termsAcceptedInSdk=false` before, `true` on the next start. Confirms the v4 implicit acceptance |
| 16 | Usage access card with explanation, "Allow" and "Not now" | pass | pass | |
| 17 | "Allow" opens Android's Usage access settings for FitStep | n/a | pass | `Settings$AppUsageAccessSettingsActivity`. A settings page, not a dialog |
| 18 | Granting access returns to the app and loads offers | pass | pass | The SDK brought FitStep to the front and reported `isUsagePermissionAccepted=true` |
| 19 | "Not now" continues, and is remembered for 30 days | pass | not run | |
| 20 | Prompt when access is already granted returns `93FE47CF-9` | pass | not run | The app does not show the card when access is granted. Read from the compiled SDK only |

### Status and offers

| # | Use case | Unit | Emulator | Notes |
| --- | --- | --- | --- | --- |
| 21 | `getStatus` READY → offers requested | pass | blocked | This device always gets GEO_MISMATCH |
| 22 | `getStatus` VPN_DETECTED → VPN message | pass | not run | Would need a VPN |
| 23 | `getStatus` GEO_MISMATCH → location message, no request | pass | pass | Seen with the strict rule (release behaviour) |
| 24 | `getStatus` BLOCKED → not-available message | pass | not run | |
| 25 | Status says not initialized → error, no request | pass | not run | |
| 26 | `isFraud` never hides offers | pass | n/a | |
| 27 | `getCampaigns` success → cards in the order received | pass | pass | 13 campaigns with icon, name and reward |
| 28 | Empty list → "No games right now" | pass | not run | |
| 29 | Promotion → crossed-out original amount and boost badge | pass | not run | No promoted campaign among those seen |
| 30 | Options rebuilt for every request | pass | pass | Placement changes per request in the SDK log |
| 31 | Debug build: campaigns returned despite the status are shown with a note | pass | pass | Note reads "adjoe reports GEO_MISMATCH for this device" |
| 32 | Debug build: nothing returned → status message | pass | not run | |

### Errors from campaign requests

| # | Use case | Unit | Emulator | Notes |
| --- | --- | --- | --- | --- |
| 33 | Each error type (`NETWORK`, `NETWORK_VPN`, `API`, `RESPONSE_FORMAT`, `SDK_CONFIG`, `UNKNOWN`) | pass | not run | Only init errors occurred live |
| 34 | Retryable error → Retry shown; not retryable → no Retry | pass | pass | Rows 6 and 7 |
| 35 | `DISABLED_STUDIO_INTEGRATION` (`66FCFEA2-0`) | pass | n/a | Studio is enabled for this hash |
| 36 | `SDK_NOT_INITIALIZED`, country mismatch, no campaign available | pass | not run | |
| 37 | Error codes in adjoe's docs match the codes inside the SDK | pass | n/a | Compared against the SDK's own error enums |

### Engagement, taps, My games, catalog

| # | Use case | Unit | Emulator | Notes |
| --- | --- | --- | --- | --- |
| 38 | Card ≥ 50% visible → `executeEngagement(DEFAULT)` | pass | pass | Three calls on the first screen: two full cards and the third, which is about half visible. One more per card scrolled in |
| 39 | Sent once per campaign per screen visit, again on a new visit | pass | pass | No repeats while scrolling back; new calls after returning from the detail screen |
| 40 | View tracking not enabled → app keeps working | pass | pass | The SDK logs the reason and reports success to the listener. No error code is returned for `DEFAULT` |
| 41 | `ENGAGED_CLICKS_NOT_ALLOWED` (`66FCFEA2-8`) → logged once, sending stops | pass | not run | Did not occur; the app only sends `DEFAULT` |
| 42 | Tap on a card → `showAppDetails` | pass | pass | adjoe's detail screen for the tapped game; reward matches the card |
| 43 | `getInstalledCampaigns` → My games | pass | pass | Returned 0, so the "nothing installed yet" text shows |
| 44 | My games rows with status, progress, days left | pass | blocked | Needs an installed game |
| 45 | "Play now" → `openInstalledCampaign` | pass | blocked | Same |
| 46 | "Details" in My games → `showAppDetails` | pass | blocked | Same |
| 47 | "See all games" → `showCatalog` | pass | pass | `Playtime Catalog launched successfully` |
| 48 | A failed tap shows a short message with the code | pass | not run | No tap failed |
| 49 | Returning to the screen refreshes offers and My games | pass | pass | Both requests repeat after closing adjoe's screen |

## What was fixed because of emulator testing

1. **Timeout too short.** The SDK starts itself when the app process starts
   and our `setPlaytimeOptions` waits behind that attempt. On a blocked
   network each attempt takes about 20 seconds, so our 30-second limit fired
   before the SDK reported its real error. The limit is now 60 seconds.
2. **Wrong message for network errors during init.** Init errors arrive as
   text, so they were all shown as a "setup problem". Network error codes in
   that text are now recognised and shown as a connection problem.
3. **No way forward without Retry.** In airplane mode the SDK marks the error
   as not retryable, so there is no Retry button. The message now says that
   games load again when the user returns to the screen (which they do).
4. **Test users in an unsupported country saw no games.** Added the
   debug-only switch described above.

## adjoe-side observations

These are not problems in this app. They are recorded for the docs audit.

- `getStatus()` reports `GEO_MISMATCH` while `getCampaigns` returns 13
  campaigns. The docs mention this for "test users" but do not say how an
  app can tell that it is one. An integrator who follows "avoid calling
  getCampaigns if campaigns are not available" sees an empty app while testing.
- With view tracking disabled, `executeEngagement(DEFAULT)` logs
  `View Tracking feature is not enabled` and still calls `onFinished`. The app
  cannot tell that views are not being counted.
- The SDK asks for the notification permission by itself the first time one
  of its screens opens (`showAppDetails`, `showCatalog`). Not mentioned on the
  v4 pages.
- Offline is reported as `7E777BC8-3: A server error occurred (HTTP 702)`,
  not retryable. The docs describe this code as a malformed host.
- The SDK's own log only says `Initialization failed with backend exception.
  Status code: 702`. The public error code appears only in the text handed to
  `PlaytimeOptionsListener.onError`.
- On the very first start the SDK logs `Please make sure, user id is not an
  empty string in Adjoe.Options.setUserId`, before the app has had a chance
  to set one. `Adjoe.Options` is a class name from an older SDK.
- The SDK's automatic start at launch is not mentioned on the v4 pages.

## Network note

The first test network (a university network) blocks `prod.adjoe.zone` as
"web-advertisements". On such a network the app shows "Can't reach the games"
with code `7E777BC8-18`. The filter was not bypassed; live tests were run on a
phone hotspot instead. After switching the Mac's network, the emulator has to
be restarted, or it keeps the old network's DNS.

## Still open

1. "My games" rows, "Play now" and promotions with live data. They need a
   real device with a Google account, or a signed-in emulator.
2. Status `READY`, `VPN_DETECTED` and `BLOCKED` with live data.
