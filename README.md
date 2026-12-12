# FitStep × adjoe Playtime Studio

A minimal Android demo that shows how a fitness app can integrate
[adjoe Playtime Studio](https://docs.adjoe.io/rewarded-solutions/sdks/4.x/studio/)
with its own UI.

FitStep is a made-up fitness app. Users earn **FitCoins** and spend them on
premium workouts. On a rest day there is no workout to open the app for, so
FitStep offers something else: "Rest day? Earn FitCoins by playing a game."

Built on **Playtime SDK v4.5.2** (`io.adjoe:adjoe-sdk-android:4.5.2`), to match
the v4 documentation linked in the task. See [Moving to v5](#moving-to-v5) for
what changes in the newer SDK.

## What the app shows

One screen, with Playtime in three places:

1. **Earn while you rest.** A horizontal shelf of game offers, in the order
   adjoe ranks them. Tapping a card opens adjoe's own detail and install
   screen.
2. **My games.** Games the user installed through Playtime, with progress and
   a "Play now" button.
3. **See all games.** A button that opens adjoe's full catalog, as a fallback.

The shelf always shows something deliberate. Its states are: starting up,
asking for terms consent, asking for usage access, loading, offers, no
offers, VPN detected, location mismatch, not available, and error (with a
Retry button only when the SDK says a retry can help).

## Screenshots

All taken on an Android 15 emulator with live data from adjoe.

| Terms consent | Usage access | Live shelf |
| --- | --- | --- |
| <img src="docs/screenshots/terms-consent.png" width="240" alt="Terms consent card"> | <img src="docs/screenshots/usage-access.png" width="240" alt="Usage access card"> | <img src="docs/screenshots/shelf-live-campaigns.png" width="240" alt="Shelf with live campaigns"> |

| adjoe's detail screen (after a tap) | adjoe's catalog ("See all games") | Network error with Retry |
| --- | --- | --- |
| <img src="docs/screenshots/adjoe-details.png" width="240" alt="adjoe detail screen"> | <img src="docs/screenshots/adjoe-catalog.png" width="240" alt="adjoe catalog"> | <img src="docs/screenshots/error-network-retry.png" width="240" alt="Network error with Retry"> |

| Location mismatch (release behaviour) | Usage access settings opened by the SDK |
| --- | --- |
| <img src="docs/screenshots/geo-mismatch.png" width="240" alt="Location mismatch message"> | <img src="docs/screenshots/usage-access-settings.png" width="240" alt="Android usage access settings"> |

Every state can also be seen without a device: open
`app/src/main/java/com/adjoetest/app/ui/Previews.kt` in Android Studio and
choose **Split** or **Design** at the top right of the editor.

## How to run

You need a Mac, Windows or Linux computer. No Android phone is required.

1. Install [Android Studio](https://developer.android.com/studio) and finish
   its setup wizard with the **Standard** option.
2. Get the code: `git clone <this repository>`.
3. In Android Studio choose **Open** and select the project folder. Wait until
   the status bar at the bottom stops showing "Gradle sync".
4. Create a virtual phone: **Device Manager → + → Create Virtual Device**.
   Pick a Pixel phone and a system image with **API 35** and **Google Play**.
   The SDK needs Google Play for the advertising ID.
5. Press the green **Run** button.

From a terminal instead of step 5:

```sh
./gradlew installDebug
adb shell am start -n com.adjoetest.app/.MainActivity
```

To see what the SDK is doing:

```sh
adb shell setprop log.tag.Playtime INFO     # switch on adjoe's SDK logs
adb logcat -s Playtime FitStepPlaytime      # adjoe's lines and this app's lines
```

To run the tests:

```sh
./gradlew testDebugUnitTest
```

Do not change the application ID `com.adjoetest.app`. The SDK hash only works
together with it.

## Where each SDK call lives

All SDK calls are in **one file**:
[`playtime/PlaytimeManager.kt`](app/src/main/java/com/adjoetest/app/playtime/PlaytimeManager.kt).
Nothing else in the app imports `io.adjoe`.

| What happens | SDK call | Method in `PlaytimeManager` |
| --- | --- | --- |
| Start the SDK with user ID, SDK hash, placement | `Playtime.setPlaytimeOptions` | `initialize()` |
| Read terms and usage-access state | `PlaytimeStudio.getPermissions` | `permissions()` |
| Open the usage-access settings | `PlaytimeStudio.showPermissionsPrompt` | `requestUsageAccess()` |
| Check whether offers are possible | `Playtime.getStatus` | `status()` |
| Load the shelf | `PlaytimeStudio.getCampaigns` | `loadOffers()` |
| Report a card as seen | `PlaytimeStudio.executeEngagement` (`DEFAULT`) | `trackOfferSeen()` |
| Open details and install flow | `PlaytimeStudio.showAppDetails` | `showDetails()` |
| Load My games | `PlaytimeStudio.getInstalledCampaigns` | `loadInstalledGames()` |
| "Play now" | `PlaytimeStudio.openInstalledCampaign` | `playInstalledGame()` |
| "See all games" | `Playtime.showCatalog` | `showAllGames()` |

The other files:

| File | Job |
| --- | --- |
| `playtime/PlaytimeConfig.kt` | SDK hash, placement names, log tag |
| `playtime/PlaytimeGateway.kt` | The small interface the UI uses, and the app's own models |
| `data/UserPrefs.kt` | Stable user ID and consent, stored with DataStore |
| `ui/HomeViewModel.kt` | Order of the steps and which screen state results |
| `ui/Visibility.kt` | The "at least 50% visible" check for offer cards |
| `ui/HomeScreen.kt`, `OfferCard.kt`, `InstalledGameRow.kt`, `ShelfMessages.kt` | The screen |
| `ui/Previews.kt` | One preview per state |

### Three things worth knowing about v4

- **Terms of service.** v4 has no "accept terms" call. adjoe expects its terms
  to be part of the app's terms, and the SDK records acceptance on the first
  `getCampaigns` call. FitStep therefore shows its own consent card and
  requests campaigns only after the user agrees.
- **Usage access.** `showPermissionsPrompt` opens Android's settings page. It
  only calls back if the user grants access within 30 seconds, so FitStep
  checks the permission again when the user returns to the app.
- **Errors.** Studio calls report errors through `onError`, with a stable
  `code`, an `errorType` and `isRetryable`. Initialization is the exception:
  it reports plain text such as `7E777BC8-18: Network connection failed`.

## Known limitations

- **Emulator.** adjoe recommends real devices. In our tests an API 35 Google
  Play emulator did receive campaigns. Installing a game needs a Google
  account on the device, so "My games" stays empty on a fresh emulator.
- **Location and test users.** Outside the countries this test app is set up
  for, `Playtime.getStatus()` reports `GEO_MISMATCH`. adjoe's rule is to show
  a message and not request campaigns then. adjoe still serves campaigns to
  test users in that state, so **debug builds request them anyway** and add a
  small note under the shelf. Release builds follow the rule. The switch is
  `PlaytimeConfig.REQUEST_CAMPAIGNS_WHEN_UNAVAILABLE`.
- **Notification prompt.** The SDK itself asks for the notification
  permission the first time one of its screens opens.
- **Filtered networks.** Some university and company networks block ad
  servers, including adjoe's `prod.adjoe.zone`. The app then shows
  "Can't reach the games" with code `7E777BC8-18`. Use another network, with
  no VPN. See [TESTING.md](TESTING.md) for what has been verified so far.
- **No backend, so no real rewards.** The FitCoins balance in the header is a
  fixed placeholder. In a real app, adjoe's server calls the publisher's
  server when a user earns a reward (a server-to-server, or S2S, payout). The
  call carries the user ID, the coin amount, a transaction ID and a signature
  (`sid`). The publisher's server checks the signature, credits the account
  once per transaction ID, and the app shows the balance from that server.
  The phone never adds coins by itself. See adjoe's
  [S2S payout guide](https://docs.adjoe.io/rewarded-solutions/setting-up-rewarding/server-to-server-payouts/).
- **Dashboard settings.** Studio itself, view tracking and pending installs
  are switched on per app by adjoe. For this SDK hash Studio is on and view
  tracking is off: the SDK logs `View Tracking feature is not enabled` and the
  app carries on. Other disabled features return a code such as
  `DISABLED_STUDIO_INTEGRATION` (`66FCFEA2-0`) or `ENGAGED_CLICKS_NOT_ALLOWED`
  (`66FCFEA2-8`). The app logs the code and keeps working.
- **User ID.** With no login, the user ID is a random ID per install. A real
  app would use its account ID.
- **One language, light theme only.**

## Versions

| Component | Version |
| --- | --- |
| adjoe Playtime SDK | 4.5.2 |
| Android Gradle Plugin | 9.5.3 |
| Gradle | 9.8.1 |
| Kotlin | 2.5.0 |
| compileSdk / targetSdk / minSdk | 35 / 35 / 24 |
| Jetpack Compose BOM | 2025.08.00 |

The AndroidX libraries are older releases on purpose. The latest ones
(for example Compose 1.13 and core 1.19) refuse to build with compileSdk 35
and ask for 36 or 37.

## Moving to v5

adjoe has released SDK v5. This demo stays on v4 on purpose. If you move it to
v5, these are the main changes, taken from adjoe's
[Studio migration guide for Android](https://docs.adjoe.io/rewarded-solutions/sdks/studio/migrate-to-v5-android/):

| Topic | v4 (this demo) | v5 |
| --- | --- | --- |
| Start the SDK | `Playtime.setPlaytimeOptions(options, listener)` | `Playtime.initPlaytime(context, InitOptions(sdkHash, userId), listener)`. Wait for it before any other call |
| Options | `PlaytimeOptions` + `PlaytimeParams` for everything | `InitOptions` for start-up, `CampaignOptions` and `InstalledCampaignOptions` per request |
| Placement | Free text, e.g. `"Rest day shelf"` | Typed, e.g. `StudioPlacement.Navbar` |
| Context argument | Passed to most Studio calls | Removed from most calls |
| Terms of service | Implicit on first `getCampaigns` | Explicit: `PlaytimeStudio.updateTosConsent(TosConsentAction.ACCEPT, listener)`. Campaigns stay unavailable until then |
| Permission state | `PlaytimeStudio.getPermissions(...)` | `Playtime.getStatus().isTosAccepted` and `.isUsagePermissionAccepted` |
| View tracking | `executeEngagement(context, campaign, PlaytimeEngagementType.DEFAULT, listener)` at 50% visible | `executeCampaignImpression(campaign, PlaytimeImpressionType.DEFAULT, listener)` at **100%** visible |
| Open details | `showAppDetails(activity, campaign, listener)` | `showCampaignDetails(activity, campaign, listener)` |
| Errors | `PlaytimeResponseError` wrapping an exception; init errors as text | `PlaytimeException` everywhere, with `code`, `errorType`, `isRetryable` |
| Dashboard flags | Needed for view tracking, pending installs and more | Those behaviours are on by default |

In this project the change would stay inside `PlaytimeManager.kt`, plus the
visibility threshold in `ui/Visibility.kt` and a call to `updateTosConsent`
when the user accepts the terms card.

## More

- [docs/INTEGRATION_GUIDE.md](docs/INTEGRATION_GUIDE.md): one-page guide for a fitness app team.
- [PLAN.md](PLAN.md): research notes, including where the v4 docs and the SDK disagree.
- [TESTING.md](TESTING.md): what was tested and how.
