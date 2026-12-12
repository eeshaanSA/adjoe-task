package com.adjoetest.app.playtime

import android.app.Activity
import java.time.Instant

/**
 * Everything the rest of the app needs from Playtime, and nothing else.
 *
 * The UI and the ViewModel depend on this interface, never on adjoe's
 * classes. That keeps the SDK in one file ([PlaytimeManager]) and lets tests
 * and previews run with a fake instead of a live SDK.
 *
 * Methods that open a screen take the [Activity] the user is looking at,
 * because the SDK needs one to launch its own screens.
 */
interface PlaytimeGateway {

    /** Starts the SDK. Must succeed before any other call. Safe to call again. */
    suspend fun initialize(): PlaytimeResult<Unit>

    /** What the SDK currently knows about the user's permissions. */
    suspend fun permissions(): PlaytimeResult<PlaytimePermissionState>

    /**
     * Opens Android's "Usage access" settings page. Returns immediately:
     * the SDK only reports back if the user grants access within 30 seconds,
     * so callers should re-check [permissions] when the user returns.
     */
    fun requestUsageAccess(activity: Activity)

    /** Whether the SDK is ready and whether this user can get offers at all. */
    fun status(): PlaytimeStatusSnapshot

    /** Offers for the Rest day shelf, in the order adjoe ranked them. */
    suspend fun loadOffers(): PlaytimeResult<List<GameOffer>>

    /** Games the user already installed through Playtime. */
    suspend fun loadInstalledGames(): PlaytimeResult<List<InstalledGame>>

    /** Tells adjoe that the user actually saw this offer card. */
    suspend fun trackOfferSeen(offerId: String): PlaytimeResult<Unit>

    /** Opens adjoe's own detail screen for an offer or an installed game. */
    suspend fun showDetails(activity: Activity, gameId: String): PlaytimeResult<Unit>

    /** Launches an installed game so the user can keep earning. */
    suspend fun playInstalledGame(activity: Activity, gameId: String): PlaytimeResult<Unit>

    /** Opens adjoe's full catalog. The fallback when the shelf is not enough. */
    suspend fun showAllGames(activity: Activity): PlaytimeResult<Unit>
}

/** Outcome of a Playtime call: a value, or a [PlaytimeFailure] to show and log. */
sealed interface PlaytimeResult<out T> {
    data class Success<T>(val value: T) : PlaytimeResult<T>
    data class Failure(val failure: PlaytimeFailure) : PlaytimeResult<Nothing>
}

/**
 * An SDK error, translated into what the app can do about it.
 *
 * @property code adjoe's stable error code, for example `7E777BC8-16`. Quote
 *   it when contacting adjoe support. Null when the SDK gave us no code.
 * @property isRetryable taken from the SDK. The UI shows a Retry button only
 *   when this is true.
 */
data class PlaytimeFailure(
    val kind: Kind,
    val code: String?,
    val isRetryable: Boolean,
    val technicalMessage: String,
) {
    enum class Kind {
        /** Connection problem (SDK error type `NETWORK`). */
        NETWORK,

        /** A VPN is active (`NETWORK_VPN`). The user can fix this. */
        VPN,

        /** adjoe's server answered with an error (`API`). */
        SERVER,

        /** The server's answer could not be read (`RESPONSE_FORMAT`). */
        BAD_RESPONSE,

        /** The integration is set up wrongly (`SDK_CONFIG`), e.g. a wrong SDK hash. */
        CONFIGURATION,

        /** The SDK could not classify the error (`UNKNOWN`). */
        UNKNOWN,

        /** The request came from a different country than the user's profile. */
        GEO_MISMATCH,

        /** The SDK has no record that the user accepted the terms. */
        TERMS_NOT_ACCEPTED,

        /** A call was made before [PlaytimeGateway.initialize] succeeded. */
        NOT_INITIALIZED,

        /** Initialization failed. The SDK reports this as text only. */
        INIT_FAILED,

        /** adjoe has not switched this feature on for the app yet. */
        FEATURE_DISABLED,

        /** Not really an error: there is nothing to offer this user right now. */
        NO_CAMPAIGNS,

        /** The SDK never called back. Our own classification, not adjoe's. */
        TIMEOUT,

        /** We were asked about a game we no longer hold. The list was refreshed meanwhile. */
        UNKNOWN_GAME,
    }
}

data class PlaytimePermissionState(
    /** The SDK's own terms flag. It turns true on the first campaign request. */
    val termsAcceptedInSdk: Boolean,
    /** Android "Usage access". Without it users get fewer and smaller offers. */
    val usageAccessGranted: Boolean,
)

data class PlaytimeStatusSnapshot(
    val isInitialized: Boolean,
    val availability: CampaignAvailability,
)

/** Why offers can or cannot be shown, from `Playtime.getStatus()`. */
enum class CampaignAvailability { READY, VPN_DETECTED, GEO_MISMATCH, BLOCKED }

/** One card on the Rest day shelf. */
data class GameOffer(
    val id: String,
    val appName: String,
    val iconUrl: String?,
    /** The most the user can earn, including any running promotion. */
    val coins: Int,
    /** The amount without the promotion. Only set while a promotion raises [coins]. */
    val originalCoins: Int?,
    /** Promotion multiplier such as 2.0 for "2x". Null without a promotion. */
    val boostFactor: Float?,
)

/** One row in "My games". */
data class InstalledGame(
    val id: String,
    val appName: String,
    val iconUrl: String?,
    val status: InstallStatus,
    /** True once every reward of this game has been collected. */
    val isCompleted: Boolean,
    val coinsCollected: Int,
    val coinsPossible: Int?,
    /** After this moment the game no longer pays rewards. */
    val rewardsExpireAt: Instant?,
)

enum class InstallStatus {
    /** The user tapped install and adjoe is still confirming it. */
    PENDING,

    /** Confirmed. Playing earns rewards. */
    INSTALLED,

    /** adjoe could not confirm the install, so it earns nothing. */
    FAILED,
}
