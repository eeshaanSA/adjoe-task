# Adding Playtime to a Fitness App (Android)

## Product fit

Playtime gives users a reason to return to a fitness app on rest days and after workouts:

- Users can discover and play games to earn the app's in-app currency.
- The app can generate ad revenue on days that might otherwise have no activity.
- Users can unlock premium content without paying, increasing retention.
- Playtime Studio supports a native app experience as opposed to a separate ad wall.

## Placement recommendations

- **Rest day card on the home screen:** Display a horizontal shelf of game offers on rest days and after a completed workout. Do not display it during a workout.
- **My games:** Show installed games, their progress, and a **Play now** button to encourage return visits.
- **See all games:** Provide a call-to-action that opens adjoe's full game catalog.

## Integration

1. **Add the SDK**

   Add the adjoe Maven repository to `settings.gradle.kts`:

   ```kotlin
   maven { url = uri("https://releases.adjoe.io/maven") }
   ```

   Then add the SDK dependency to the app module:

   ```kotlin
   implementation("io.adjoe:adjoe-sdk-android:4.5.2")
   ```

2. **Initialize Playtime early**

   Call `Playtime.setPlaytimeOptions(options, listener)` with a stable `userId`, your `sdkHash`, and a `placement` name. Build a new options object for every request.

3. **Collect consent**

   Add adjoe's terms to the app's terms of use and present them to the user for acceptance. Complete this step before loading campaigns. SDK v4 records acceptance with the first campaign request.

4. **Request usage access**

   Explain the purpose of usage access, then call `PlaytimeStudio.showPermissionsPrompt(activity, listener)`. When the user returns to the app, verify the result with `getPermissions`.

   Allow users to skip the prompt, and consider asking again approximately once a month.

5. **Check Playtime availability**

   Call `Playtime.getStatus()`. If `campaignsAvailable` is `false`, display an appropriate message based on `campaignsState`, such as "Turn off your VPN."

   Do not suppress offers based on `isFraud`.

6. **Load game offers**

   Call `PlaytimeStudio.getCampaigns(context, options, listener)`. Present `iconImage`, `appName`, and `eventConfig.totalCoinsPossible`, and preserve the order returned by adjoe.

7. **Report offer views**

   When at least 50% of an offer card is visible, call:

   ```kotlin
   executeEngagement(context, campaign, PlaytimeEngagementType.DEFAULT, listener)
   ```

8. **Open campaign details**

   Call `showAppDetails(activity, campaign, listener)` when the user selects an offer. adjoe handles the task details and install flow.

9. **Display My games**

   Call `getInstalledCampaigns`, using `campaign.status` and `eventConfig.totalCoinsCollected` to show progress. Implement **Play now** with `openInstalledCampaign`.

10. **Process rewards on the server**

    adjoe sends a server-to-server (S2S) payout request to your server when a user earns coins. Verify the signature and credit the user's balance on the server. The app should display the balance but should not grant rewards directly.

## Error handling

- Receive errors through `onError`; SDK methods do not throw them as exceptions.
- Show a **Retry** action only when `isRetryable` is `true`.
- Log the error `code`, as adjoe Support may request it when investigating an issue.
- Refresh offer and installed-game lists when the user returns to the screen.

## Checklist

- Ask your adjoe account manager to enable Playtime Studio and engagement events.
- Test on a real device. Emulators and filtered networks may not return offers.
- Enable SDK logs with:

  ```shell
  adb shell setprop log.tag.Playtime INFO
  ```

## Example implementation

See [`PlaytimeManager.kt`](../app/src/main/java/com/adjoetest/app/playtime/PlaytimeManager.kt) for a complete example.
