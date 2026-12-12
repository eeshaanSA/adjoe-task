package com.adjoetest.app.ui

import com.adjoetest.app.playtime.CampaignAvailability
import com.adjoetest.app.playtime.GameOffer
import com.adjoetest.app.playtime.InstalledGame
import com.adjoetest.app.playtime.PlaytimeFailure

/** Everything the home screen draws. */
data class HomeUiState(
    val shelf: ShelfState = ShelfState.Initializing,
    val myGames: MyGamesState = MyGamesState.Hidden,
    /** A short message after a tap that did not work, shown once. */
    val notice: ActionNotice? = null,
    /**
     * Goes up by one each time the user comes back to this screen. Offer
     * cards use it to report "seen" again once per visit.
     */
    val visit: Int = 0,
) {
    /** The catalog is only useful once the SDK is running and terms are accepted. */
    val canOpenCatalog: Boolean
        get() = shelf is ShelfState.Offers || shelf == ShelfState.Empty
}

/**
 * What the "Earn while you rest" shelf shows. Exactly one of these at a
 * time, so every situation has a deliberate screen and none shows a blank.
 */
sealed interface ShelfState {
    /** The SDK is starting. */
    data object Initializing : ShelfState

    /** The user has not agreed to the terms yet. Nothing is requested before that. */
    data object NeedsTerms : ShelfState

    /** Asking for Android's usage access, with an explanation. Can be skipped. */
    data object NeedsUsageAccess : ShelfState

    /** Offers are being fetched. */
    data object Loading : ShelfState

    /**
     * Offers in adjoe's order.
     *
     * @property shownDespite set only in debug builds, when the SDK status
     *   said offers were unavailable but adjoe still returned some (test
     *   users). The screen then says so, to keep the demo honest.
     */
    data class Offers(
        val offers: List<GameOffer>,
        val shownDespite: CampaignAvailability? = null,
    ) : ShelfState

    /** Everything worked, but there is nothing to offer right now. */
    data object Empty : ShelfState

    /** A VPN is on. The user can fix this themselves. */
    data object VpnDetected : ShelfState

    /** The user's location does not match their profile country. */
    data object GeoMismatch : ShelfState

    /** Playtime is not available for this user. */
    data object Blocked : ShelfState

    /**
     * Something failed. [canRetry] comes straight from the SDK's
     * `isRetryable`, so Retry is only offered when adjoe says it can help.
     */
    data class Error(
        val kind: PlaytimeFailure.Kind,
        val code: String?,
        val canRetry: Boolean,
    ) : ShelfState
}

/** What the "My games" section shows. */
sealed interface MyGamesState {
    /** Not shown at all, e.g. before terms are accepted. */
    data object Hidden : MyGamesState
    data object Loading : MyGamesState
    data class Games(val games: List<InstalledGame>) : MyGamesState
    data object Empty : MyGamesState

    /** The list could not be loaded. The shelf above is not affected. */
    data class Unavailable(val code: String?) : MyGamesState
}

/** Why opening a game, its details or the catalog did not work. */
data class ActionNotice(val kind: PlaytimeFailure.Kind, val code: String?)
