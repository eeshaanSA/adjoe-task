package com.adjoetest.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.adjoetest.app.data.UserPrefs
import com.adjoetest.app.playtime.CampaignAvailability
import com.adjoetest.app.playtime.PlaytimeConfig
import com.adjoetest.app.playtime.PlaytimeFailure
import com.adjoetest.app.playtime.PlaytimeFailure.Kind
import com.adjoetest.app.playtime.PlaytimeGateway
import com.adjoetest.app.playtime.PlaytimeResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Decides what the home screen shows. It knows the order of the Playtime
 * steps, but nothing about adjoe's classes or about Android screens.
 *
 * The steps, each of which can stop the flow with its own screen state:
 *
 * 1. Start the SDK.
 * 2. Make sure the user agreed to the terms (our own flag).
 * 3. Ask for usage access, unless granted or declined in the last 30 days.
 * 4. Check the SDK status: is this user able to get offers?
 * 5. Load the offers, then the installed games.
 */
class HomeViewModel(
    private val playtime: PlaytimeGateway,
    private val userPrefs: UserPrefs,
    private val now: () -> Long = System::currentTimeMillis,
    private val requestWhenUnavailable: Boolean = PlaytimeConfig.REQUEST_CAMPAIGNS_WHEN_UNAVAILABLE,
) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    // Only one run of the flow at a time. A new run replaces the old one.
    private var flowJob: Job? = null

    // Offers already reported as seen since the user last arrived here.
    private val offersSeenThisVisit = mutableSetOf<String>()

    init {
        runFlow { startFromBeginning() }
    }

    // region Events from the screen

    fun onTermsAccepted() = runFlow {
        userPrefs.setTermsAccepted(true)
        askForUsageAccessThenLoad()
    }

    fun onUsageAccessSkipped() = runFlow {
        userPrefs.setUsageAccessDeclinedAt(now())
        loadCampaigns(showSpinner = true)
    }

    fun onRetry() = runFlow { startFromBeginning() }

    /**
     * Called every time the screen comes to the front: at app start, after
     * adjoe's detail screen or the Play Store closes, and after the usage
     * access settings page. adjoe recommends refreshing at these moments,
     * because an install may have just happened.
     */
    fun onScreenResumed() {
        offersSeenThisVisit.clear()
        _state.update { it.copy(visit = it.visit + 1) }
        if (flowJob?.isActive == true) return

        when (state.value.shelf) {
            // The user may have just granted access in Settings.
            ShelfState.NeedsUsageAccess -> runFlow { askForUsageAccessThenLoad() }

            // Refresh quietly. The cards stay on screen while new data loads.
            is ShelfState.Offers, ShelfState.Empty -> runFlow { loadCampaigns(showSpinner = false) }

            // The cause may be gone (VPN off, network back), so try again from the start.
            is ShelfState.Error, ShelfState.VpnDetected, ShelfState.GeoMismatch, ShelfState.Blocked ->
                runFlow { startFromBeginning() }

            ShelfState.Initializing, ShelfState.Loading, ShelfState.NeedsTerms -> Unit
        }
    }

    /**
     * Called when at least half of an offer card is on screen. Each offer is
     * reported once per visit. The result is not shown anywhere: a lost
     * impression must never disturb the user. [PlaytimeGateway] logs it.
     */
    fun onOfferSeen(offerId: String) {
        if (!offersSeenThisVisit.add(offerId)) return
        viewModelScope.launch { playtime.trackOfferSeen(offerId) }
    }

    /** Result of opening details, a game or the catalog. Only failures matter here. */
    fun onActionResult(result: PlaytimeResult<Unit>) {
        if (result !is PlaytimeResult.Failure) return
        val failure = result.failure
        if (failure.kind == Kind.TERMS_NOT_ACCEPTED) {
            runFlow { showFailure(failure) }
        } else {
            _state.update { it.copy(notice = ActionNotice(failure.kind, failure.code)) }
        }
    }

    fun onNoticeShown() = _state.update { it.copy(notice = null) }

    // endregion

    // region The flow

    private fun runFlow(steps: suspend () -> Unit) {
        flowJob?.cancel()
        flowJob = viewModelScope.launch { steps() }
    }

    private suspend fun startFromBeginning() {
        _state.update { it.copy(shelf = ShelfState.Initializing, myGames = MyGamesState.Hidden) }

        val init = playtime.initialize()
        if (init is PlaytimeResult.Failure) {
            showFailure(init.failure)
            return
        }

        // In SDK v4 the first campaign request also records the terms as
        // accepted on adjoe's side. So no campaign request may happen
        // before the user has agreed here.
        if (!userPrefs.hasAcceptedTerms()) {
            setShelf(ShelfState.NeedsTerms)
            return
        }
        askForUsageAccessThenLoad()
    }

    private suspend fun askForUsageAccessThenLoad() {
        if (!recentlyDeclinedUsageAccess()) {
            val permissions = playtime.permissions()
            // If the check itself fails we carry on: usage access improves
            // the offers but is not required to show them.
            if (permissions is PlaytimeResult.Success && !permissions.value.usageAccessGranted) {
                setShelf(ShelfState.NeedsUsageAccess)
                return
            }
        }
        loadCampaigns(showSpinner = true)
    }

    /**
     * adjoe's guidance: do not ask on every session, because that annoys
     * users into leaving. Ask again after about a month.
     */
    private suspend fun recentlyDeclinedUsageAccess(): Boolean {
        val declinedAt = userPrefs.usageAccessDeclinedAt() ?: return false
        return now() - declinedAt < USAGE_ACCESS_ASK_AGAIN_AFTER_MS
    }

    private suspend fun loadCampaigns(showSpinner: Boolean) {
        val status = playtime.status()
        if (!status.isInitialized) {
            // Same meaning as adjoe's SDK_NOT_INITIALIZED, which is not retryable.
            showFailure(PlaytimeFailure(Kind.NOT_INITIALIZED, code = null, isRetryable = false, "status says not initialized"))
            return
        }
        // adjoe's advice: do not request campaigns when the status says
        // there are none. Tell the user why instead.
        val unavailable = when (status.availability) {
            CampaignAvailability.READY -> null
            CampaignAvailability.VPN_DETECTED -> ShelfState.VpnDetected
            CampaignAvailability.GEO_MISMATCH -> ShelfState.GeoMismatch
            CampaignAvailability.BLOCKED -> ShelfState.Blocked
        }
        // Debug builds ask anyway, because adjoe still serves test users in
        // that state. See PlaytimeConfig.REQUEST_CAMPAIGNS_WHEN_UNAVAILABLE.
        if (unavailable != null && !requestWhenUnavailable) {
            showUnavailable(unavailable)
            return
        }

        if (showSpinner) setShelf(ShelfState.Loading)
        when (val offers = playtime.loadOffers()) {
            is PlaytimeResult.Success -> when {
                offers.value.isNotEmpty() ->
                    setShelf(ShelfState.Offers(offers.value, shownDespite = status.availability.takeIf { unavailable != null }))

                // Nothing came back, so the status was right. Show its reason.
                unavailable != null -> {
                    showUnavailable(unavailable)
                    return
                }

                else -> setShelf(ShelfState.Empty)
            }

            is PlaytimeResult.Failure -> {
                if (unavailable != null && offers.failure.kind == Kind.NO_CAMPAIGNS) {
                    showUnavailable(unavailable)
                    return
                }
                showFailure(offers.failure)
                // "No campaigns" is an empty shelf, not a broken SDK, so My games still loads.
                if (offers.failure.kind != Kind.NO_CAMPAIGNS) return
            }
        }
        loadMyGames()
    }

    private fun showUnavailable(reason: ShelfState) =
        _state.update { it.copy(shelf = reason, myGames = MyGamesState.Hidden) }

    private suspend fun loadMyGames() {
        if (state.value.myGames == MyGamesState.Hidden) {
            _state.update { it.copy(myGames = MyGamesState.Loading) }
        }
        val myGames = when (val installed = playtime.loadInstalledGames()) {
            is PlaytimeResult.Success ->
                if (installed.value.isEmpty()) MyGamesState.Empty else MyGamesState.Games(installed.value)

            is PlaytimeResult.Failure -> MyGamesState.Unavailable(installed.failure.code)
        }
        _state.update { it.copy(myGames = myGames) }
    }

    /** Turns a failure into the shelf state that helps the user most. */
    private suspend fun showFailure(failure: PlaytimeFailure) {
        val shelf = when (failure.kind) {
            Kind.VPN -> ShelfState.VpnDetected
            Kind.GEO_MISMATCH -> ShelfState.GeoMismatch
            Kind.NO_CAMPAIGNS -> ShelfState.Empty
            Kind.TERMS_NOT_ACCEPTED -> {
                // The SDK has no record of consent, so ours is cleared too
                // and the user is asked again. Agreeing triggers a new
                // campaign request, which is what records it in the SDK.
                userPrefs.setTermsAccepted(false)
                ShelfState.NeedsTerms
            }
            else -> ShelfState.Error(failure.kind, failure.code, canRetry = failure.isRetryable)
        }
        if (shelf == ShelfState.Empty) {
            setShelf(shelf)
        } else {
            _state.update { it.copy(shelf = shelf, myGames = MyGamesState.Hidden) }
        }
    }

    private fun setShelf(shelf: ShelfState) = _state.update { it.copy(shelf = shelf) }

    // endregion

    companion object {
        const val USAGE_ACCESS_ASK_AGAIN_AFTER_MS = 30L * 24 * 60 * 60 * 1000

        fun factory(playtime: PlaytimeGateway, userPrefs: UserPrefs): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { HomeViewModel(playtime, userPrefs) }
            }
    }
}
