package com.adjoetest.app.playtime

import android.app.Activity
import android.content.Context
import android.util.Log
import com.adjoetest.app.data.UserPrefs
import com.adjoetest.app.playtime.PlaytimeFailure.Kind
import io.adjoe.sdk.Playtime
import io.adjoe.sdk.PlaytimeCampaignsState
import io.adjoe.sdk.PlaytimeCatalogLaunchListener
import io.adjoe.sdk.PlaytimeException
import io.adjoe.sdk.PlaytimeOptions
import io.adjoe.sdk.PlaytimeOptionsListener
import io.adjoe.sdk.PlaytimeParams
import io.adjoe.sdk.PlaytimeStatus
import io.adjoe.sdk.studio.PlaytimeCampaign
import io.adjoe.sdk.studio.PlaytimeCampaign.PlaytimeCampaignStatus
import io.adjoe.sdk.studio.PlaytimeCampaignsListener
import io.adjoe.sdk.studio.PlaytimeCampaignsResponse
import io.adjoe.sdk.studio.PlaytimeDeeplinkListener
import io.adjoe.sdk.studio.PlaytimeEngagementType
import io.adjoe.sdk.studio.PlaytimeExecuteEngagementListener
import io.adjoe.sdk.studio.PlaytimeOpenInstalledCampaignListener
import io.adjoe.sdk.studio.PlaytimePermissionsListener
import io.adjoe.sdk.studio.PlaytimePermissionsResponse
import io.adjoe.sdk.studio.PlaytimeResponseError
import io.adjoe.sdk.studio.PlaytimeStudio
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.OffsetDateTime
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * The only file in FitStep that talks to adjoe's Playtime SDK (v4.5.2).
 *
 * It does three jobs:
 *
 * 1. **Callbacks become suspend functions.** The SDK answers through
 *    listeners. Each call here waits for its listener and returns a
 *    [PlaytimeResult], so the ViewModel reads top to bottom.
 * 2. **adjoe's models become ours.** A [PlaytimeCampaign] turns into a small
 *    [GameOffer] or [InstalledGame]. The original campaign is kept here,
 *    because the SDK wants it back for `showAppDetails` and similar calls.
 * 3. **adjoe's errors become [PlaytimeFailure]s** that say what the app can
 *    do: ask the user to turn off a VPN, offer Retry, or just log a code.
 *
 * Call order the SDK expects (see [com.adjoetest.app.ui.HomeViewModel]):
 * [initialize] → (terms accepted in our own UI) → [permissions] →
 * [status] → [loadOffers] and [loadInstalledGames].
 */
class PlaytimeManager internal constructor(
    private val appContext: Context,
    private val userPrefs: UserPrefs,
    private val sdk: Sdk,
) : PlaytimeGateway {

    constructor(appContext: Context, userPrefs: UserPrefs) :
        this(appContext.applicationContext, userPrefs, AdjoeSdk)

    // The campaigns behind the lists we last handed out, by our own ID.
    // Replaced as a whole on every load, so an ID from an older list is
    // simply not found instead of pointing at a stale campaign.
    @Volatile private var offerCampaigns: Map<String, PlaytimeCampaign> = emptyMap()
    @Volatile private var installedCampaigns: Map<String, PlaytimeCampaign> = emptyMap()

    // Set once adjoe tells us view tracking is not switched on for this app.
    @Volatile private var viewTrackingDisabled = false

    // region Initialization

    /**
     * `setPlaytimeOptions` is how v4 starts the SDK. Calling it again later
     * is fine and refreshes the SDK's configuration.
     *
     * Two quirks of this call in 4.5.2:
     * - A failure arrives as plain text, not as a [PlaytimeException], so
     *   the error type and the retry flag are not available here.
     * - If the failure has no message, the listener is not called at all.
     *   The timeout inside [awaitSdk] covers that case.
     */
    override suspend fun initialize(): PlaytimeResult<Unit> {
        val options = optionsFor(PlaytimeConfig.PLACEMENT_REST_DAY_SHELF)
        return awaitSdk("setPlaytimeOptions") { done ->
            sdk.setPlaytimeOptions(options, object : PlaytimeOptionsListener {
                override fun onSuccess() = done(PlaytimeResult.Success(Unit))
                override fun onError(error: String) = done(PlaytimeResult.Failure(initFailure(error)))
            })
        }
    }

    /**
     * Built fresh for every request, as adjoe's docs ask: the SDK does not
     * remember these values between calls.
     *
     * The user ID is what rewards are attributed to, so it must be the same
     * on every call. Only the placement changes from request to request, and
     * changing it does not restart the SDK.
     */
    private suspend fun optionsFor(placement: String): PlaytimeOptions =
        PlaytimeOptions()
            .setUserId(userPrefs.userId())
            .setSDKHash(PlaytimeConfig.SDK_HASH)
            .setParams(PlaytimeParams.Builder().setPlacement(placement).build())

    // endregion

    // region Permissions and terms

    /**
     * Reads both flags from the SDK without showing anything.
     *
     * About the terms flag: v4 has no "accept terms" call for Studio.
     * adjoe expects its terms to be part of the app's own terms, and the SDK
     * marks them accepted by itself on the first [loadOffers] or
     * [loadInstalledGames]. FitStep therefore asks for consent in its own UI
     * first, and only then makes those calls.
     */
    override suspend fun permissions(): PlaytimeResult<PlaytimePermissionState> =
        awaitSdk("getPermissions") { done ->
            sdk.getPermissions(appContext, object : PlaytimePermissionsListener {
                override fun onReceived(response: PlaytimePermissionsResponse) {
                    val state = PlaytimePermissionState(
                        termsAcceptedInSdk = response.permissions.isTOSAccepted,
                        usageAccessGranted = response.permissions.isUsagePermissionAccepted,
                    )
                    // Logged so the SDK's own terms flag can be followed in
                    // logcat: false before the first campaign request, true after.
                    Log.i(TAG, "Permissions: $state")
                    done(PlaytimeResult.Success(state))
                }

                override fun onError(error: PlaytimeResponseError) =
                    done(PlaytimeResult.Failure(error.toFailure()))
            })
        }

    /**
     * Opens Android's "Usage access" settings page through the SDK.
     *
     * This is deliberately not a suspend function. The SDK watches for the
     * permission for 30 seconds and stays silent if the user backs out or
     * takes longer, so waiting for the listener could wait forever. The
     * listener is used for logging only. The ViewModel calls [permissions]
     * again when the user comes back to the app.
     */
    override fun requestUsageAccess(activity: Activity) {
        sdk.showPermissionsPrompt(activity, object : PlaytimePermissionsListener {
            override fun onReceived(response: PlaytimePermissionsResponse) {
                Log.i(TAG, "Usage access prompt finished: ${response.permissions}")
            }

            override fun onError(error: PlaytimeResponseError) {
                val failure = error.toFailure()
                // The SDK reports "already granted" as an error. For us that is good news.
                if (failure.code == CODE_USAGE_PERMISSION_ALREADY_GIVEN) {
                    Log.i(TAG, "Usage access was already granted")
                } else {
                    logFailure("showPermissionsPrompt", failure)
                }
            }
        })
    }

    // endregion

    // region Status

    /**
     * A cheap, local check to run before asking for offers. It tells us
     * whether asking makes sense, and if not, why, so the UI can say
     * something useful such as "turn off your VPN".
     *
     * `details.isFraud` is ignored on purpose. adjoe's docs say it is for
     * information only and must not be used to hide offers; the SDK already
     * handles those users itself.
     */
    override fun status(): PlaytimeStatusSnapshot {
        val status = sdk.getStatus()
        val details = status.details
        val states = details.campaignsState
        val availability = when {
            details.campaignsAvailable -> CampaignAvailability.READY
            // VPN first: it is the one reason the user can fix on their own.
            PlaytimeCampaignsState.VPN_DETECTED in states -> CampaignAvailability.VPN_DETECTED
            PlaytimeCampaignsState.GEO_MISMATCH in states -> CampaignAvailability.GEO_MISMATCH
            else -> CampaignAvailability.BLOCKED
        }
        Log.i(TAG, "Status: initialized=${status.isInitialized}, available=${details.campaignsAvailable}, states=$states")
        return PlaytimeStatusSnapshot(status.isInitialized, availability)
    }

    // endregion

    // region Campaign lists

    /**
     * adjoe returns campaigns already ranked by expected revenue. The list
     * is mapped one to one and never sorted or filtered, so the best-paying
     * game stays in the first, most visible position.
     */
    override suspend fun loadOffers(): PlaytimeResult<List<GameOffer>> {
        val options = optionsFor(PlaytimeConfig.PLACEMENT_REST_DAY_SHELF)
        val result = awaitSdk<List<PlaytimeCampaign>>("getCampaigns") { done ->
            sdk.getCampaigns(appContext, options, campaignsListener(done))
        }
        return result.map { campaigns ->
            offerCampaigns = campaigns.associateBy { it.gameId }
            Log.i(TAG, "Received ${campaigns.size} offers")
            campaigns.map { it.toGameOffer() }
        }
    }

    /**
     * Besides feeding "My games", this call matters for another reason:
     * the SDK only knows a game is installed after this has run, and
     * `showAppDetails` relies on that to open the right screen.
     */
    override suspend fun loadInstalledGames(): PlaytimeResult<List<InstalledGame>> {
        val options = optionsFor(PlaytimeConfig.PLACEMENT_MY_GAMES)
        val result = awaitSdk<List<PlaytimeCampaign>>("getInstalledCampaigns") { done ->
            sdk.getInstalledCampaigns(appContext, options, campaignsListener(done))
        }
        return result.map { campaigns ->
            installedCampaigns = campaigns.associateBy { it.gameId }
            Log.i(TAG, "Received ${campaigns.size} installed games")
            campaigns.map { it.toInstalledGame() }
        }
    }

    private fun campaignsListener(done: (PlaytimeResult<List<PlaytimeCampaign>>) -> Unit) =
        object : PlaytimeCampaignsListener {
            override fun onReceived(response: PlaytimeCampaignsResponse) =
                done(PlaytimeResult.Success(response.campaigns))

            override fun onError(error: PlaytimeResponseError) =
                done(PlaytimeResult.Failure(error.toFailure()))
        }

    // endregion

    // region Actions on a single game

    /**
     * Sends the "default" engagement, adjoe's name for a view impression.
     * The caller decides when a card counts as seen (at least half visible).
     *
     * adjoe switches this feature on per app. If it is off, the SDK answers
     * `ENGAGED_CLICKS_NOT_ALLOWED`. That is a dashboard setting, not a bug
     * in this app, so we log the code once and stop sending for the rest of
     * the session. Everything else keeps working.
     */
    override suspend fun trackOfferSeen(offerId: String): PlaytimeResult<Unit> {
        if (viewTrackingDisabled) return PlaytimeResult.Success(Unit)
        val campaign = offerCampaigns[offerId] ?: return unknownGame(offerId)

        val result = awaitSdk("executeEngagement") { done ->
            sdk.executeEngagement(
                appContext,
                campaign,
                PlaytimeEngagementType.DEFAULT,
                object : PlaytimeExecuteEngagementListener {
                    override fun onFinished() = done(PlaytimeResult.Success(Unit))

                    // The SDK is still sending an earlier view of this same
                    // campaign. Nothing was lost, so this counts as success.
                    override fun onAlreadyEngaging() = done(PlaytimeResult.Success(Unit))

                    override fun onError(error: PlaytimeResponseError?) =
                        done(PlaytimeResult.Failure(error.toFailure()))
                },
            )
        }
        if (result is PlaytimeResult.Failure && result.failure.kind == Kind.FEATURE_DISABLED) {
            viewTrackingDisabled = true
            Log.w(TAG, "View tracking is not enabled for this app (${result.failure.code}). Not sending more views this session.")
        }
        return result
    }

    /**
     * Opens adjoe's ready-made detail screen, which also runs the install
     * flow. For a game the user already installed, the same call opens its
     * progress screen instead.
     */
    override suspend fun showDetails(activity: Activity, gameId: String): PlaytimeResult<Unit> {
        val campaign = offerCampaigns[gameId] ?: installedCampaigns[gameId] ?: return unknownGame(gameId)
        return awaitSdk("showAppDetails") { done ->
            sdk.showAppDetails(activity, campaign, object : PlaytimeDeeplinkListener {
                override fun onOpened() = done(PlaytimeResult.Success(Unit))
                override fun onError(error: PlaytimeResponseError?) =
                    done(PlaytimeResult.Failure(error.toFailure()))
            })
        }
    }

    /**
     * Going through the SDK, instead of launching the game ourselves, lets
     * adjoe keep tracking play time, which is what the rewards are based on.
     */
    override suspend fun playInstalledGame(activity: Activity, gameId: String): PlaytimeResult<Unit> {
        val campaign = installedCampaigns[gameId] ?: return unknownGame(gameId)
        return awaitSdk("openInstalledCampaign") { done ->
            sdk.openInstalledCampaign(activity, campaign, object : PlaytimeOpenInstalledCampaignListener {
                override fun onOpened() = done(PlaytimeResult.Success(Unit))
                override fun onError(error: PlaytimeResponseError?) =
                    done(PlaytimeResult.Failure(error.toFailure()))
            })
        }
    }

    /** adjoe's full, adjoe-designed catalog. Used as the "See all games" fallback. */
    override suspend fun showAllGames(activity: Activity): PlaytimeResult<Unit> {
        val options = optionsFor(PlaytimeConfig.PLACEMENT_SEE_ALL)
        return awaitSdk("showCatalog") { done ->
            sdk.showCatalog(activity, options, object : PlaytimeCatalogLaunchListener {
                override fun onCatalogLaunched() = done(PlaytimeResult.Success(Unit))

                // Unlike the Studio listeners, this one hands over the exception directly.
                override fun onError(error: PlaytimeException) =
                    done(PlaytimeResult.Failure(error.toFailure()))
            })
        }
    }

    private fun unknownGame(gameId: String): PlaytimeResult.Failure {
        val failure = PlaytimeFailure(Kind.UNKNOWN_GAME, code = null, isRetryable = false, "No campaign held for id $gameId")
        logFailure("lookup", failure)
        return PlaytimeResult.Failure(failure)
    }

    // endregion

    // region Callback and error plumbing

    /**
     * Runs one SDK call and suspends until its listener reports back.
     *
     * - [done] may be called from any thread, and only its first call counts.
     * - The try/catch is insurance. Studio calls report problems through
     *   `onError`, but nothing an SDK does should be able to crash the app.
     * - If no callback arrives in time we return [Kind.TIMEOUT]. We mark it
     *   retryable because nothing suggests a second attempt would fail too.
     */
    private suspend fun <T> awaitSdk(
        callName: String,
        call: (done: (PlaytimeResult<T>) -> Unit) -> Unit,
    ): PlaytimeResult<T> {
        val result: PlaytimeResult<T> = withTimeoutOrNull(PlaytimeConfig.CALLBACK_TIMEOUT_MS) {
            suspendCancellableCoroutine<PlaytimeResult<T>> { continuation ->
                val answered = AtomicBoolean(false)
                val done: (PlaytimeResult<T>) -> Unit = { result ->
                    if (answered.compareAndSet(false, true)) {
                        if (continuation.isActive) {
                            continuation.resume(result)
                        } else {
                            // We already gave up waiting. Keep the late answer in the log,
                            // because it usually carries the real reason.
                            Log.i(TAG, "$callName answered after the timeout: $result")
                        }
                    }
                }
                try {
                    call(done)
                } catch (e: Exception) {
                    done(PlaytimeResult.Failure(e.toFailure()))
                }
            }
        } ?: PlaytimeResult.Failure(
            PlaytimeFailure(
                Kind.TIMEOUT,
                code = null,
                isRetryable = true,
                "No callback within ${PlaytimeConfig.CALLBACK_TIMEOUT_MS} ms",
            )
        )
        if (result is PlaytimeResult.Failure) logFailure(callName, result.failure)
        return result
    }

    /**
     * Three of the Studio listeners (engagement, deeplink, open installed)
     * declare their error as nullable, so a missing error object is handled
     * here once instead of in every listener.
     */
    private fun PlaytimeResponseError?.toFailure(): PlaytimeFailure =
        this?.error?.toFailure()
            ?: PlaytimeFailure(Kind.UNKNOWN, code = null, isRetryable = false, "The SDK reported an error without details")

    /**
     * Since SDK 4.4.0 every [PlaytimeException] carries a stable `code`, an
     * `errorType` and `isRetryable`. We decide on those, never on the
     * message text, which may change between releases.
     *
     * A few codes are checked first because the app reacts to them in a
     * specific way that the broad error type would hide. For example,
     * "terms not accepted" is an `SDK_CONFIG` error, but the right reaction
     * is to show the consent card again.
     */
    private fun Exception.toFailure(): PlaytimeFailure {
        if (this !is PlaytimeException) {
            return PlaytimeFailure(Kind.UNKNOWN, code = null, isRetryable = false, toString())
        }
        val kind = when (code) {
            CODE_TOS_NOT_GIVEN -> Kind.TERMS_NOT_ACCEPTED
            CODE_SDK_NOT_INITIALIZED -> Kind.NOT_INITIALIZED
            CODE_COUNTRY_NOT_MATCHING -> Kind.GEO_MISMATCH
            CODE_NO_CAMPAIGN_AVAILABLE -> Kind.NO_CAMPAIGNS
            CODE_STUDIO_DISABLED, CODE_FEATURE_NOT_SUPPORTED, CODE_ENGAGED_CLICKS_NOT_ALLOWED -> Kind.FEATURE_DISABLED
            else -> when (errorType) {
                PlaytimeException.ErrorType.NETWORK -> Kind.NETWORK
                PlaytimeException.ErrorType.NETWORK_VPN -> Kind.VPN
                PlaytimeException.ErrorType.API -> Kind.SERVER
                PlaytimeException.ErrorType.RESPONSE_FORMAT -> Kind.BAD_RESPONSE
                PlaytimeException.ErrorType.SDK_CONFIG -> Kind.CONFIGURATION
                PlaytimeException.ErrorType.UNKNOWN -> Kind.UNKNOWN
            }
        }
        return PlaytimeFailure(kind, code, isRetryable, message ?: toString())
    }

    /**
     * Initialization is the one place where the SDK gives us only text,
     * for example "7E777BC8-18: Network connection failed". The text starts
     * with the error code, so we pull the code out and look up what adjoe's
     * error table says about it. Without a code we know nothing, so the
     * failure is treated as not retryable.
     */
    private fun initFailure(message: String): PlaytimeFailure {
        val code = ERROR_CODE_PATTERN.find(message)?.value
        val kind = when (code) {
            CODE_VPN_DETECTED, CODE_REQUEST_FAILED_DUE_TO_VPN -> Kind.VPN
            CODE_COUNTRY_NOT_MATCHING -> Kind.GEO_MISMATCH
            in NETWORK_CODES -> Kind.NETWORK
            else -> Kind.INIT_FAILED
        }
        return PlaytimeFailure(kind, code, isRetryable = code in RETRYABLE_CODES, message)
    }

    /** One line per failure, always with the code, under one tag. */
    private fun logFailure(callName: String, failure: PlaytimeFailure) {
        Log.w(
            TAG,
            "$callName failed: kind=${failure.kind}, code=${failure.code ?: "none"}, " +
                "retryable=${failure.isRetryable}, message=${failure.technicalMessage}",
        )
    }

    private inline fun <T, R> PlaytimeResult<T>.map(transform: (T) -> R): PlaytimeResult<R> = when (this) {
        is PlaytimeResult.Success -> PlaytimeResult.Success(transform(value))
        is PlaytimeResult.Failure -> this
    }

    // endregion

    // region Model mapping

    // campaignUUID can be null according to adjoe's model docs; appID never is.
    private val PlaytimeCampaign.gameId: String get() = campaignUUID ?: appID

    private fun PlaytimeCampaign.toGameOffer(): GameOffer {
        val coins = eventConfig?.totalCoinsPossible ?: 0
        // totalCoinsPossible already includes a running promotion. The
        // "original" value is only worth showing (crossed out) when it is
        // really lower. Without a promotion it is null or equal.
        val originalCoins = eventConfig?.totalOriginalCoinsPossible?.takeIf { it < coins }
        return GameOffer(
            id = gameId,
            appName = appName,
            iconUrl = iconImage,
            coins = coins,
            originalCoins = originalCoins,
            boostFactor = promotion?.boostFactor,
        )
    }

    private fun PlaytimeCampaign.toInstalledGame(): InstalledGame = InstalledGame(
        id = gameId,
        appName = appName,
        iconUrl = iconImage,
        status = when (status) {
            PlaytimeCampaignStatus.PENDING -> InstallStatus.PENDING
            PlaytimeCampaignStatus.FAILED -> InstallStatus.FAILED
            // INSTALLED, and also "available": that is what the SDK reports
            // when adjoe's pending-installs setting is off for the app.
            // Everything in this list was installed by the user, so it is
            // shown as installed.
            else -> InstallStatus.INSTALLED
        },
        isCompleted = isCompleted,
        coinsCollected = eventConfig?.totalCoinsCollected ?: 0,
        coinsPossible = eventConfig?.totalCoinsPossible,
        rewardsExpireAt = rewardingExpiresAt?.let(::parseTimestamp),
    )

    /** adjoe sends ISO 8601 text. A value we cannot read is treated as "no date". */
    private fun parseTimestamp(iso: String): Instant? =
        runCatching { OffsetDateTime.parse(iso).toInstant() }.getOrNull()

    // endregion

    /**
     * The SDK calls FitStep uses, with adjoe's exact v4.5.2 signatures.
     *
     * adjoe's API is a set of static methods, which cannot be replaced in a
     * unit test. Routing them through this interface lets the tests swap in
     * a fake and check everything above without a device or a network.
     */
    internal interface Sdk {
        fun setPlaytimeOptions(options: PlaytimeOptions, listener: PlaytimeOptionsListener)
        fun getStatus(): PlaytimeStatus
        fun getPermissions(context: Context, listener: PlaytimePermissionsListener)
        fun showPermissionsPrompt(activity: Activity, listener: PlaytimePermissionsListener)
        fun getCampaigns(context: Context, options: PlaytimeOptions, listener: PlaytimeCampaignsListener)
        fun getInstalledCampaigns(context: Context, options: PlaytimeOptions, listener: PlaytimeCampaignsListener)
        fun executeEngagement(
            context: Context,
            campaign: PlaytimeCampaign,
            type: PlaytimeEngagementType,
            listener: PlaytimeExecuteEngagementListener,
        )
        fun showAppDetails(activity: Activity, campaign: PlaytimeCampaign, listener: PlaytimeDeeplinkListener)
        fun openInstalledCampaign(
            context: Context,
            campaign: PlaytimeCampaign,
            listener: PlaytimeOpenInstalledCampaignListener,
        )
        fun showCatalog(activity: Activity, options: PlaytimeOptions, listener: PlaytimeCatalogLaunchListener)
    }

    /** The real SDK. Each method forwards to adjoe unchanged. */
    private object AdjoeSdk : Sdk {
        override fun setPlaytimeOptions(options: PlaytimeOptions, listener: PlaytimeOptionsListener) =
            Playtime.setPlaytimeOptions(options, listener)

        override fun getStatus(): PlaytimeStatus = Playtime.getStatus()

        override fun getPermissions(context: Context, listener: PlaytimePermissionsListener) =
            PlaytimeStudio.getPermissions(context, listener)

        override fun showPermissionsPrompt(activity: Activity, listener: PlaytimePermissionsListener) =
            PlaytimeStudio.showPermissionsPrompt(activity, listener)

        override fun getCampaigns(context: Context, options: PlaytimeOptions, listener: PlaytimeCampaignsListener) =
            PlaytimeStudio.getCampaigns(context, options, listener)

        override fun getInstalledCampaigns(
            context: Context,
            options: PlaytimeOptions,
            listener: PlaytimeCampaignsListener,
        ) = PlaytimeStudio.getInstalledCampaigns(context, options, listener)

        override fun executeEngagement(
            context: Context,
            campaign: PlaytimeCampaign,
            type: PlaytimeEngagementType,
            listener: PlaytimeExecuteEngagementListener,
        ) = PlaytimeStudio.executeEngagement(context, campaign, type, listener)

        override fun showAppDetails(
            activity: Activity,
            campaign: PlaytimeCampaign,
            listener: PlaytimeDeeplinkListener,
        ) = PlaytimeStudio.showAppDetails(activity, campaign, listener)

        override fun openInstalledCampaign(
            context: Context,
            campaign: PlaytimeCampaign,
            listener: PlaytimeOpenInstalledCampaignListener,
        ) = PlaytimeStudio.openInstalledCampaign(context, campaign, listener)

        override fun showCatalog(
            activity: Activity,
            options: PlaytimeOptions,
            listener: PlaytimeCatalogLaunchListener,
        ) = Playtime.showCatalog(activity, options, listener)
    }

    internal companion object {
        private const val TAG = PlaytimeConfig.LOG_TAG

        // Error codes from the table on adjoe's "Error handling" page.
        // The page calls them stable identifiers, so comparing them is safe.
        const val CODE_USAGE_PERMISSION_ALREADY_GIVEN = "93FE47CF-9"
        const val CODE_TOS_NOT_GIVEN = "93FE47CF-10"
        const val CODE_SDK_NOT_INITIALIZED = "2EB11739-0"
        const val CODE_NO_CAMPAIGN_AVAILABLE = "D095BAB3-19"
        const val CODE_VPN_DETECTED = "7E777BC8-10"
        const val CODE_COUNTRY_NOT_MATCHING = "7E777BC8-13"
        const val CODE_REQUEST_FAILED_DUE_TO_VPN = "7E777BC8-15"
        const val CODE_STUDIO_DISABLED = "66FCFEA2-0"
        const val CODE_FEATURE_NOT_SUPPORTED = "66FCFEA2-1"
        const val CODE_ENGAGED_CLICKS_NOT_ALLOWED = "66FCFEA2-8"

        // The two sets below are used only by initFailure(), which gets no
        // error type or retry flag from the SDK. They copy the same table:
        // the codes of type NETWORK, and the codes marked "Retryable: Yes".
        private val NETWORK_CODES = setOf(
            "D095BAB3-21", "7E777BC8-3", "7E777BC8-4", "7E777BC8-5", "7E777BC8-6",
            "7E777BC8-16", "7E777BC8-17", "7E777BC8-18",
        )
        private val RETRYABLE_CODES = setOf(
            "D095BAB3-21", "7E777BC8-4", "7E777BC8-5", "7E777BC8-16", "7E777BC8-18", "7E777BC8-19",
        )
        private val ERROR_CODE_PATTERN = Regex("[0-9A-F]{8}-\\d+")
    }
}
