# PLAN – FitStep × Playtime Studio (Android, SDK v4.5.2)

Written after step 1 (research) and updated as the build went on. Sections 2,
3 and 8 are the ones to use for the docs audit.

## 1. What I read

| Source | Version | Notes |
| --- | --- | --- |
| v4 docs under `docs.adjoe.io/rewarded-solutions/sdks/4.x/studio/` | fetched 12 Dec 2026 | Intro, Android setup, Use the SDK, Error handling, Quick Start UI, SDK Models, Examples, Changelog, API Reference index |
| Kotlin API reference for 4.5.2 | `playtime-api-reference.adjoe.io/monetize/android/4.5.2/studio/` | `Playtime`, `PlaytimeStudio`, `PlaytimePermissions` pages |
| Official sample repo `adjoeio/Playtime-Test-Apps` | tag **`v4.3.0`** (commit `c42ef16`, 15 Apr 2026) | `main` is already on v5.0.0. v4.3.0 is the newest v4 version in the repo's history, so that is the one I used. It depends on SDK 4.3.0, not 4.5.2. |
| Compiled SDK `io.adjoe:adjoe-sdk-android:4.5.2` | AAR from `releases.adjoe.io/maven` | Read with `javap` (ships with Java). This is the source of truth for signatures and behaviour below. |

Things marked **(SDK)** below were first read from the compiled 4.5.2 SDK.
Most were then confirmed on the emulator: the implicit ToS acceptance, the
settings page behind `showPermissionsPrompt`, the return to the app after
granting, and the text format of init errors. `TESTING.md` says which ones
were seen live and which remain "read from the SDK only".

## 2. How ToS acceptance works in v4 on Android

Short version: **v4 has no "accept ToS" call for Studio. The publisher collects
consent in its own UI, and the SDK records acceptance by itself the first time
you request campaigns.**

Evidence:

- **Docs** (Android setup, step 5): "adjoe's Terms and Conditions are included
  within the partner's own T&C. You must update your sign-in and add in
  adjoe's T&C." No method is named.
- **Docs** (Best Practices → Setup & Configuration, question 3; found during
  step 3, this page is not in the reading list in `CLAUDE.md`): "there's no
  need to pass the user's ToS status to adjoe. The `getCampaigns()` SDK method
  assumes that the user has already accepted the Terms of Service." It offers
  two approaches: **Option A**, put adjoe's terms into the app's main terms;
  **Option B**, show an acceptance pop-up when the user first meets a Studio
  placement. FitStep uses Option B.
- The integration pages listed in `CLAUDE.md` do not mention ToS beyond the
  error table (`TOS_NOT_GIVEN`, code `93FE47CF-10`) and a changelog line about
  an "AutoAcceptTOS flag".
- **API reference 4.5.2**: only read-only checks exist:
  `Playtime.hasAcceptedTOS(context)` and
  `PlaytimeStudio.getPermissions(context, listener)` →
  `permissions.isTOSAccepted`.
- **(SDK)** `PlaytimeStudio.getCampaigns(...)` and `getInstalledCampaigns(...)`
  check the stored ToS flag. If it is false, the SDK sets it to true, saves
  the acceptance time and SDK version, re-initialises with adjoe's backend,
  and then fetches. If that fails, it sets the flag back to false and returns
  the error through `onError`.
- **(SDK)** `showAppDetails` and `showInstalledApps` do not accept ToS. They
  return `TOS_NOT_GIVEN` if the flag is still false.
- **Sample app v4.3.0**: shows its own two-step sheet ("By continuing you
  agree to our Terms and Conditions"), saves its own `tos_approved` boolean,
  then calls `showPermissionsPrompt`. It never calls an SDK ToS method.
  (Its `SharedPreferencesRepository` is the sample's own file, even though it
  is declared in the package `io.adjoe.sdk.internal`. That is easy to misread
  as an SDK API.)
- **v5 for comparison**: the v5.0.0 sample replaces the local flag with
  `PlaytimeStudio.updateTosConsent(TosConsentAction.ACCEPT)`. That call does
  not exist in 4.5.2.

What FitStep will do:

1. Show our own consent card ("needs ToS" state) with a link to adjoe's terms.
2. Save the user's choice in DataStore (our flag).
3. Only call `getCampaigns` / `getInstalledCampaigns` after consent, because
   in v4 that call is what makes the SDK record acceptance.
4. Log `getPermissions().isTOSAccepted` every time permissions are read, so
   the SDK's flag can be followed in logcat (false before the first fetch,
   true on the next visit).
5. If any call returns `TOS_NOT_GIVEN`, go back to the "needs ToS" state.

## 3. How the usage permission works in v4 on Android

- **Docs**: call `PlaytimeStudio.showPermissionsPrompt(activity, listener)`
  early. It "will either show the system dialog, or simply send a successful
  response if that has been accepted already".
- **(SDK)** It needs the SDK to be initialised first. Otherwise `onError`
  gets `SDK_NOT_INITIALIZED`.
- **(SDK)** If the permission is already granted, the listener gets
  `onError` with `USAGE_PERMISSION_ALREADY_GIVEN` (`93FE47CF-9`), not a
  success. This disagrees with the docs sentence above.
- **(SDK)** It is not a dialog. It opens Android's "Usage access" settings
  page and watches for the change for **30 seconds**. If the user grants in
  that window, the SDK brings our app back and calls `onReceived`. If the
  user backs out or takes longer, **the listener is never called**.
- The SDK's own manifest already declares `PACKAGE_USAGE_STATS`, `AD_ID`,
  `INTERNET` and `POST_NOTIFICATIONS`. We do not add them.

What FitStep will do:

1. Initialise first, then ask `getPermissions` whether usage access is granted.
2. If not, show a short explanation card with "Allow" and "Not now".
3. "Allow" calls `showPermissionsPrompt`. We do not wait for its callback.
   When the user returns to the app we call `getPermissions` again.
4. "Not now" continues with fewer offers. The choice is remembered for 30
   days, because adjoe's Best Practices page says not to re-ask every session
   but "at a reasonable interval, such as once per month".

## 4. Order of SDK calls in the app

```text
app start
 └─ setPlaytimeOptions(userId, sdkHash, placement)      initializing
     └─ our ToS flag set?            no → needs ToS
         └─ getPermissions: usage?   no → needs permission (can skip)
             └─ getStatus()          not available → VPN / geo / blocked
                 └─ getCampaigns("Rest day shelf")      loading → campaigns / empty / error
                 └─ getInstalledCampaigns("My games")
card ≥50% visible → executeEngagement(DEFAULT), once per campaign per visit
card tap          → showAppDetails
Play now          → openInstalledCampaign
See all games     → Playtime.showCatalog
```

`PlaytimeOptions` is rebuilt for every request, as the docs ask.

## 5. Files

```text
app/src/main/java/com/adjoetest/app/
  FitStepApp.kt            Application: creates the two shared objects below
  MainActivity.kt          hosts Compose, passes the Activity to SDK calls that need one
  data/UserPrefs.kt        DataStore: stable generated userId + our ToS consent flag
  playtime/
    PlaytimeConfig.kt      package name note, SDK hash, placement names
    PlaytimeGateway.kt     small interface + plain Kotlin models (GameOffer, InstalledGame, PlaytimeFailure…)
    PlaytimeManager.kt     the ONLY file that imports io.adjoe.*; implements PlaytimeGateway
  ui/
    HomeViewModel.kt       UI state logic (no SDK types, no Activity)
    HomeUiState.kt         every state as a sealed type
    HomeScreen.kt          header + FitCoins placeholder, Rest day card, shelf, My games, See all
    OfferCard.kt           one shelf card (+ 50% visibility check)
    InstalledGameRow.kt    one My games row
    ShelfMessages.kt       cards for permission, ToS, empty, VPN, geo/blocked, error
    Visibility.kt          pure function: how much of a card is visible
    Previews.kt            one preview per UI state
    theme/Theme.kt
app/src/test/java/com/adjoetest/app/
  playtime/PlaytimeManagerTest.kt   with a fake SDK
  ui/HomeViewModelTest.kt           with a fake PlaytimeGateway
  ui/VisibilityTest.kt
README.md, TESTING.md, docs/INTEGRATION_GUIDE.md, docs/WHY_THIS_USE_CASE.md
```

Two design points:

- The UI never sees adjoe types. `PlaytimeManager` converts each
  `PlaytimeCampaign` into a small `GameOffer` / `InstalledGame` and keeps the
  original object so it can hand it back to `showAppDetails` and friends.
  This is what makes previews and tests possible without live data.
- To test `PlaytimeManager` itself, the adjoe static calls sit behind a tiny
  `Sdk` interface nested inside `PlaytimeManager.kt`. The real implementation
  is a one-line pass-through per method. Tests swap in a fake.

## 6. Build setup

| Item | Value | Why |
| --- | --- | --- |
| Android Gradle Plugin | 9.5.3 | current stable on Google's Maven today |
| Gradle | 9.8.1 | AGP 9.5 needs 9.6.0 or newer; Kotlin 2.5.0 is fully supported up to 9.8.1. (9.9.4 is the newest Gradle, but it is outside Kotlin's tested range.) |
| Kotlin | 2.5.0 | current stable. Its compatibility table lists AGP up to 9.4.1, so 9.5.3 is one minor version past "fully supported". If that causes build warnings I will report them. |
| compileSdk / targetSdk / minSdk | 35 / 35 / 24 | your instruction |
| adjoe SDK | 4.5.2 | your decision |
| AndroidX / Compose | Compose BOM 2025.08.00, core-ktx 1.16.0, lifecycle 2.9.2 | The latest AndroidX releases need compileSdk 36 or 37 (confirmed with `checkDebugAarMetadata`), so these are older releases that accept 35. |
| Coil | 2.7.0 | loads the game icons from URLs (the v4 sample uses it too) |

## 7. Steps

1. ~~Research and plan~~ (this file).
2. ~~Project setup, add adjoe repo + 4.5.2, `./gradlew assembleDebug` green.~~
3. ~~Features one at a time, building after each.~~
4. ~~Unit tests, previews, emulator run with `log.tag.Playtime INFO`.~~ See
   `TESTING.md`.
5. ~~README, guide drafts, final clean check.~~

## 8. Where docs, sample and SDK disagree (for your audit)

"SDK" means the compiled 4.5.2 AAR. "Ref" means the 4.5.2 Kotlin API reference.

| # | Where | Docs say | What is actually true | Source |
| --- | --- | --- | --- | --- |
| 1 | Use the SDK → Step 1 imports | `io.adjoe.sdk.studio.data.PlaytimeCampaignsListener`, `…data.PlaytimeException`, `…data.PlaytimeOptions`, `…data.PlaytimeParams`, `…data.PlaytimeExtensions`, `…data.PlaytimeUserProfile`, `…data.PlaytimeGender` | No `studio.data` package exists. Real packages: `io.adjoe.sdk.PlaytimeOptions`, `PlaytimeParams`, `PlaytimeExtensions`, `PlaytimeUserProfile`, `PlaytimeGender`, `PlaytimeException`; `io.adjoe.sdk.studio.PlaytimeCampaignsListener`. Snippet cannot compile. | SDK, Ref |
| 2 | Use the SDK → Step 1 | uses `PlaytimeOptionsListener` | never imported (`io.adjoe.sdk.PlaytimeOptionsListener`). Also unused imports. | SDK |
| 3 | Use the SDK → Check SDK Status | `val campaigns = PlaytimeStudio.getCampaigns(options)` | No such overload. `getCampaigns(context, options, listener)` returns nothing; results arrive in the listener. | SDK, Ref |
| 4 | Use the SDK → Check SDK State | calls `getStatus()` on the line right after `setPlaytimeOptions(...)` | Init is asynchronous, so `isInitialized` is normally still false there. Status must be read inside `onSuccess`. | SDK |
| 5 | Use the SDK → engagement with token | listener has `onSuccess()` and `onError(error: PlaytimeError)` | `PlaytimeExecuteEngagementListener` has `onFinished()`, `onError(PlaytimeResponseError)`, `onAlreadyEngaging()`. `PlaytimeError` is an iOS type. | SDK |
| 6 | Quick Start UI → Android card | same `onSuccess()` / `PlaytimeError` on `PlaytimeDeeplinkListener` and `PlaytimeOpenInstalledCampaignListener` | both have `onOpened()` and `onError(PlaytimeResponseError)` | SDK |
| 7 | Quick Start UI → Android card | comment says "when at least 50% of the card enters the viewport", code uses `LaunchedEffect(campaign)` | That fires when the card is composed, not when it is 50% visible. The v4 sample does the same. | Docs, sample |
| 8 | Quick Start UI → Android card | `hasPromotion = totalCoins > originalCoins` with both defaulting to 0 | When `totalOriginalCoinsPossible` is null (no promotion), original becomes 0, so every card is treated as promoted and shows a struck-out "0". | Docs |
| 9 | Quick Start UI → Android rows | `context as Activity` from `LocalContext.current` | Can crash when the context is a wrapper. Also uses `Instant.parse`, which needs API 26 while the docs allow minSdk 21. | Docs |
| 10 | Use the SDK → usage permission | "simply send a successful response if that has been accepted already" | `onError` with `USAGE_PERMISSION_ALREADY_GIVEN` (`93FE47CF-9`). | SDK |
| 11 | Use the SDK → usage permission | "system dialog" | Opens the Usage access settings page. Listener is only called if the user grants within 30 seconds; otherwise never. Not documented. | SDK |
| 12 | Use the SDK → usage permission | "Call this method early on in the lifecycle" | Must come after a successful `setPlaytimeOptions`, or it returns `SDK_NOT_INITIALIZED`. | SDK |
| 13 | Android setup → step 5, all v4 pages | ToS: one sentence, no API named | See section 2. Acceptance is implicit on `getCampaigns`; `getPermissions` and `hasAcceptedTOS` exist but are not in the guides; `TOS_NOT_GIVEN` can come from `showAppDetails`. | SDK, Ref |
| 14 | Error handling → intro | "Handle errors gracefully using try/catch", "Always wrap SDK calls in try/catch" | Studio methods report errors through `onError`. The only throwing methods are the listener-less `showCatalog` / `getCatalogIntent` overloads. | SDK |
| 15 | Error handling → first snippet | `Log.e("PlaytimeSDK", "…", error)` | `error` is a `PlaytimeResponseError`, not a `Throwable`. Does not compile; needs `error.error`. | SDK |
| 16 | Error handling → properties | "all PlaytimeException instances expose code, errorType, isRetryable" | True for Studio listeners, but `setPlaytimeOptions` reports init failures as a plain `String` (`onError(error: String)`), so none of the three is available for init errors. | SDK |
| 17 | Use the SDK → init | (not mentioned) | If the init failure has no message, `PlaytimeOptionsListener.onError` is not called at all, so the app needs its own timeout. | SDK |
| 18 | SDK Models → PlaytimeCampaignStatus | `available` | Kotlin enum constant is spelled `AVAIlABLE` (lower-case L). Others are `PENDING`, `INSTALLED`, `FAILED`. | SDK |
| 19 | SDK Models → eventConfig | `totalCoinsCollected` is `int` | Nullable `Int?` on Android. | SDK |
| 20 | Use the SDK → options table | "SDKHash … Must match the App Bundle ID", "updated to nil" | iOS wording on the Android page. | Docs |
| 21 | Use the SDK → getCampaigns | `options: PlaytimeOptions` | `PlaytimeOptions?` (nullable) in Ref. | Ref |
| 22 | Changelog | newest entry is 4.5.2 | Maven also has `4.5.3` with no changelog entry. We stay on 4.5.2 as agreed. | Maven |
| 23 | Android setup → requirements | lists Gradle, minSdk, compileSdk only | Not a bug, but undocumented: the SDK brings in about 30 libraries of its own, including Material Components 1.8.0 + AppCompat 1.6.1, Play Services Auth, Play Integrity, WorkManager and Credentials. Checked in step 2 with `./gradlew :app:dependencies`. The app does not need to add AppCompat itself. | Gradle |
| 24 | Examples page | links to `tree/main/android-sample-app` from the v4 docs | `main` is v5.0.0, so v4 readers land on v5 code. The v4 code is only reachable through the `v4.3.0` tag. | GitHub |
| 25 | v4 sample `InstalledCampaign.kt` etc. | — | Declares its own class in package `io.adjoe.sdk.internal`; uses `GlobalScope`; sends the view engagement from `LaunchedEffect(true)`. Not patterns to copy. | sample |
| 26 | Use the SDK + Ref → listeners | `onError(error: PlaytimeResponseError)` everywhere | In `PlaytimeExecuteEngagementListener`, `PlaytimeDeeplinkListener` and `PlaytimeOpenInstalledCampaignListener` the parameter is nullable (`PlaytimeResponseError?`). A Kotlin override written as in the docs does not compile ("overrides nothing"). `PlaytimeCampaignsListener` and `PlaytimePermissionsListener` are non-null. | compiler |
| 27 | Migrate to v5 (Android) → "Before (v4)" snippets | `PlaytimeOptions.Builder(context, "YOUR_SDK_HASH")` and `EngagementType.DEFAULT` | Neither exists in 4.5.2. Options are built with `PlaytimeOptions().setUserId(…).setSDKHash(…)`, and the enum is `PlaytimeEngagementType`. | SDK |
| 28 | Best Practices → Setup, question 4 | "trigger the Android system dialog", "If already granted, the method returns a successful response immediately" | Same two errors as rows 10 and 11, repeated on a second page. | SDK |
| 29 | `docs.adjoe.io/sitemap.xml` | — | Every URL in the sitemap points to the host `test-docs.adjoe.zone`, which looks like a staging site, not to `docs.adjoe.io`. Bad for search engines. | sitemap |
| 30 | SDK Models / testing | — | `PlaytimeCampaign` has a Kotlin-`internal` constructor, so an app cannot create one for a unit test or a Compose preview. Not mentioned anywhere. We map to our own models instead (and use a small Java helper in tests). | compiler |
| 31 | Error handling → code table | `7E777BC8-3` "Could not resolve host for the request URL … malformed or missing host" | Seen on the emulator in airplane mode: the app gets `7E777BC8-3: A server error occurred (HTTP 702)`, not retryable. So a phone that is simply offline is reported as a "server error" that cannot be retried, and the docs describe the code as a malformed URL. | emulator |
| 32 | Use the SDK → init | "Initialize the SDK as early as possible" | The SDK also starts itself at process start through `androidx.startup` (`StartupInitializer`), before the app calls anything. On a network that blocks adjoe this first attempt took about 20 s, and our `setPlaytimeOptions` waited behind it for another 20 s. Not mentioned on the v4 pages. | emulator |
| 33 | Use the SDK → Check SDK Status | "Avoid calling getCampaigns if campaigns are not available" plus a note that test users can still get campaigns | Seen live: status `available=false, states=[GEO_MISMATCH]`, yet `getCampaigns` returned 13 campaigns for the test SDK hash. The docs do not say how an app can tell it is a test user, so an integrator who follows the best practice sees nothing while testing. | emulator |
| 34 | Use the SDK → Send an Engagement Event | "This feature is config enabled" | When it is not enabled, `executeEngagement(DEFAULT)` logs `View Tracking feature is not enabled` and still calls `onFinished`. No error code reaches the app (the error table only lists `ENGAGED_CLICKS_NOT_ALLOWED`). | emulator |
| 35 | v4 Android pages | (not mentioned) | The SDK requests the notification permission by itself the first time `showAppDetails` or `showCatalog` opens its screen. The v5 migration guide mentions that v5 stopped doing this by default. | emulator |

## 9. Open questions

For adjoe (I will work around each one, and note the result in `TESTING.md`):

1. Is Studio enabled for SDK hash `4900…940d`? If not, every Studio call
   returns `DISABLED_STUDIO_INTEGRATION` (`66FCFEA2-0`).
2. Are engagement events enabled for it? If not, `executeEngagement` returns
   `ENGAGED_CLICKS_NOT_ALLOWED` (`66FCFEA2-8`). We log it and stop sending
   for that session.
3. Is the "pending installs" config on? It decides whether
   `campaign.status` is meaningful in My games.
4. Will an emulator get any campaigns at all?

For you:

1. **ToS then permission, or permission then ToS?** I plan ToS first, then
   the usage permission, like the v4 sample. Your list had them the other way
   round. Tell me if you want that order instead.
2. **Should `CLAUDE.md` be part of the repo you send to adjoe?** I am leaving
   it out of git for now. It is your working brief, not part of the app.
3. The usage permission card has a "Not now" button, because the permission
   is optional in adjoe's docs. Say so if you want it mandatory.
4. The wording on the terms card is my draft. It names adjoe and says the
   advertising ID and device information are shared. Please review it, since
   consent text is your call.

## 10. What you need to do yourself

Done so far: you finished Android Studio's setup wizard (which installed the
Android SDK) and downloaded the API 35 Google Play system image. The build
then fetched Android 15 (API 35) by itself, and I created the emulator
`FitStep_API_35` from the downloaded image.

Still needed from you:

1. Answers to the "For you" questions in section 9.
2. Optional: a run on a real Android phone with a Google account, to see
   "My games" and "Play now" with an installed game.

The "For adjoe" questions in section 9 were answered by the live run: Studio
is enabled for the hash, view tracking is not, and an emulator does get
campaigns. See `TESTING.md`.
