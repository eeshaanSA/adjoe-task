package com.adjoetest.app.ui

import com.adjoetest.app.fakes.FakePlaytimeGateway
import com.adjoetest.app.fakes.FakeUserPrefs
import com.adjoetest.app.fakes.failure
import com.adjoetest.app.fakes.offer
import com.adjoetest.app.playtime.CampaignAvailability
import com.adjoetest.app.playtime.InstallStatus
import com.adjoetest.app.playtime.InstalledGame
import com.adjoetest.app.playtime.PlaytimeFailure.Kind
import com.adjoetest.app.playtime.PlaytimePermissionState
import com.adjoetest.app.playtime.PlaytimeResult
import com.adjoetest.app.playtime.PlaytimeStatusSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Tests which screen state each Playtime outcome leads to, with a fake
 * [com.adjoetest.app.playtime.PlaytimeGateway]. No SDK and no device involved.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val playtime = FakePlaytimeGateway()
    private val prefs = FakeUserPrefs(termsAccepted = true)

    // Runs coroutines immediately, so the state is final when a call returns.
    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private var currentTime = 1_000_000L

    // Tests describe release behaviour unless they ask for the debug-only switch.
    private fun viewModel(requestWhenUnavailable: Boolean = false) =
        HomeViewModel(playtime, prefs, now = { currentTime }, requestWhenUnavailable = requestWhenUnavailable)

    private val HomeViewModel.shelf get() = state.value.shelf
    private val HomeViewModel.myGames get() = state.value.myGames

    // region Happy path

    @Test
    fun `offers are shown in the order received, with my games`() {
        playtime.offersResult = PlaytimeResult.Success(listOf(offer("c"), offer("a"), offer("b")))
        val game = installedGame("g")
        playtime.installedResult = PlaytimeResult.Success(listOf(game))

        val vm = viewModel()

        assertEquals(listOf("c", "a", "b"), (vm.shelf as ShelfState.Offers).offers.map { it.id })
        assertEquals(MyGamesState.Games(listOf(game)), vm.myGames)
        assertTrue(vm.state.value.canOpenCatalog)
    }

    @Test
    fun `an empty list shows the empty state and still loads my games`() {
        val vm = viewModel()

        assertEquals(ShelfState.Empty, vm.shelf)
        assertEquals(MyGamesState.Empty, vm.myGames)
        assertEquals(1, playtime.installedLoads)
        assertTrue("the catalog is the fallback when the shelf is empty", vm.state.value.canOpenCatalog)
    }

    // endregion

    // region Initialization

    @Test
    fun `init failure that can be retried shows Retry`() {
        playtime.initResult = failure(Kind.INIT_FAILED, code = "7E777BC8-16", retryable = true)

        val vm = viewModel()

        assertEquals(ShelfState.Error(Kind.INIT_FAILED, "7E777BC8-16", canRetry = true), vm.shelf)
        assertEquals(0, playtime.offerLoads)
    }

    @Test
    fun `init failure that cannot be retried shows no Retry`() {
        playtime.initResult = failure(Kind.INIT_FAILED, code = null, retryable = false)

        val vm = viewModel()

        assertEquals(ShelfState.Error(Kind.INIT_FAILED, null, canRetry = false), vm.shelf)
        assertFalse(vm.state.value.canOpenCatalog)
    }

    @Test
    fun `status not initialized shows an error and requests nothing`() {
        playtime.statusSnapshot = PlaytimeStatusSnapshot(isInitialized = false, availability = CampaignAvailability.READY)

        val vm = viewModel()

        assertEquals(ShelfState.Error(Kind.NOT_INITIALIZED, null, canRetry = false), vm.shelf)
        assertEquals(0, playtime.offerLoads)
        assertEquals(MyGamesState.Hidden, vm.myGames)
    }

    @Test
    fun `retry starts again from initialization`() {
        playtime.initResult = failure(Kind.INIT_FAILED, retryable = true)
        val vm = viewModel()
        playtime.initResult = PlaytimeResult.Success(Unit)
        playtime.offersResult = PlaytimeResult.Success(listOf(offer("a")))

        vm.onRetry()

        assertEquals(2, playtime.initCalls)
        assertTrue(vm.shelf is ShelfState.Offers)
    }

    // endregion

    // region Terms

    @Test
    fun `without consent the terms card is shown and no campaign is requested`() {
        prefs.termsAccepted = false

        val vm = viewModel()

        assertEquals(ShelfState.NeedsTerms, vm.shelf)
        // Important in SDK v4: a campaign request would mark the terms as accepted.
        assertEquals(0, playtime.offerLoads)
        assertEquals(0, playtime.installedLoads)
        assertEquals(MyGamesState.Hidden, vm.myGames)
    }

    @Test
    fun `accepting the terms saves the choice and continues`() {
        prefs.termsAccepted = false
        playtime.offersResult = PlaytimeResult.Success(listOf(offer("a")))
        val vm = viewModel()

        vm.onTermsAccepted()

        assertTrue(prefs.termsAccepted)
        assertTrue(vm.shelf is ShelfState.Offers)
    }

    @Test
    fun `terms not accepted from the SDK asks for consent again`() {
        playtime.offersResult = failure(Kind.TERMS_NOT_ACCEPTED, code = "93FE47CF-10")

        val vm = viewModel()

        assertEquals(ShelfState.NeedsTerms, vm.shelf)
        assertFalse(prefs.termsAccepted)
        assertEquals(MyGamesState.Hidden, vm.myGames)
    }

    // endregion

    // region Usage access

    @Test
    fun `missing usage access shows the explanation before any offers`() {
        playtime.permissionsResult = usageAccess(granted = false)

        val vm = viewModel()

        assertEquals(ShelfState.NeedsUsageAccess, vm.shelf)
        assertEquals(0, playtime.offerLoads)
    }

    @Test
    fun `not now continues with offers`() {
        playtime.permissionsResult = usageAccess(granted = false)
        playtime.offersResult = PlaytimeResult.Success(listOf(offer("a")))
        val vm = viewModel()

        vm.onUsageAccessSkipped()

        assertTrue(vm.shelf is ShelfState.Offers)
    }

    @Test
    fun `after not now the card does not come back when the screen resumes`() {
        playtime.permissionsResult = usageAccess(granted = false)
        playtime.offersResult = PlaytimeResult.Success(listOf(offer("a")))
        val vm = viewModel()
        vm.onUsageAccessSkipped()

        vm.onScreenResumed()

        assertTrue(vm.shelf is ShelfState.Offers)
    }

    @Test
    fun `not now is remembered across app starts for 30 days`() {
        playtime.permissionsResult = usageAccess(granted = false)
        playtime.offersResult = PlaytimeResult.Success(listOf(offer("a")))
        viewModel().onUsageAccessSkipped()

        currentTime += HomeViewModel.USAGE_ACCESS_ASK_AGAIN_AFTER_MS - 1
        val nextStart = viewModel()

        assertTrue(nextStart.shelf is ShelfState.Offers)
    }

    @Test
    fun `after 30 days the user is asked for usage access again`() {
        playtime.permissionsResult = usageAccess(granted = false)
        viewModel().onUsageAccessSkipped()

        currentTime += HomeViewModel.USAGE_ACCESS_ASK_AGAIN_AFTER_MS
        val nextStart = viewModel()

        assertEquals(ShelfState.NeedsUsageAccess, nextStart.shelf)
    }

    @Test
    fun `coming back from settings with access granted loads offers`() {
        playtime.permissionsResult = usageAccess(granted = false)
        playtime.offersResult = PlaytimeResult.Success(listOf(offer("a")))
        val vm = viewModel()

        playtime.permissionsResult = usageAccess(granted = true)
        vm.onScreenResumed()

        assertTrue(vm.shelf is ShelfState.Offers)
    }

    @Test
    fun `coming back from settings without granting keeps the card`() {
        playtime.permissionsResult = usageAccess(granted = false)
        val vm = viewModel()

        vm.onScreenResumed()

        assertEquals(ShelfState.NeedsUsageAccess, vm.shelf)
        assertEquals(0, playtime.offerLoads)
    }

    @Test
    fun `a failing permission check does not block offers`() {
        playtime.permissionsResult = failure(Kind.UNKNOWN)
        playtime.offersResult = PlaytimeResult.Success(listOf(offer("a")))

        val vm = viewModel()

        assertTrue(vm.shelf is ShelfState.Offers)
    }

    // endregion

    // region Status (campaignsState)

    @Test
    fun `status VPN_DETECTED shows the VPN message and requests nothing`() {
        playtime.statusSnapshot = status(CampaignAvailability.VPN_DETECTED)

        val vm = viewModel()

        assertEquals(ShelfState.VpnDetected, vm.shelf)
        assertEquals(0, playtime.offerLoads)
        assertEquals(MyGamesState.Hidden, vm.myGames)
    }

    @Test
    fun `status GEO_MISMATCH shows the location message`() {
        playtime.statusSnapshot = status(CampaignAvailability.GEO_MISMATCH)

        val vm = viewModel()

        assertEquals(ShelfState.GeoMismatch, vm.shelf)
        assertEquals(0, playtime.offerLoads)
    }

    @Test
    fun `status BLOCKED shows the not available message`() {
        playtime.statusSnapshot = status(CampaignAvailability.BLOCKED)

        val vm = viewModel()

        assertEquals(ShelfState.Blocked, vm.shelf)
        assertEquals(0, playtime.offerLoads)
    }

    @Test
    fun `debug switch - campaigns returned despite the status are shown and marked`() {
        playtime.statusSnapshot = status(CampaignAvailability.GEO_MISMATCH)
        playtime.offersResult = PlaytimeResult.Success(listOf(offer("a"), offer("b")))

        val vm = viewModel(requestWhenUnavailable = true)

        val shelf = vm.shelf as ShelfState.Offers
        assertEquals(listOf("a", "b"), shelf.offers.map { it.id })
        assertEquals(CampaignAvailability.GEO_MISMATCH, shelf.shownDespite)
        assertEquals(1, playtime.installedLoads)
    }

    @Test
    fun `debug switch - nothing returned shows the status message`() {
        playtime.statusSnapshot = status(CampaignAvailability.VPN_DETECTED)

        val vm = viewModel(requestWhenUnavailable = true)

        assertEquals(ShelfState.VpnDetected, vm.shelf)
        assertEquals(MyGamesState.Hidden, vm.myGames)
        assertEquals(1, playtime.offerLoads)
    }

    @Test
    fun `debug switch - no campaigns error shows the status message`() {
        playtime.statusSnapshot = status(CampaignAvailability.BLOCKED)
        playtime.offersResult = failure(Kind.NO_CAMPAIGNS, code = "D095BAB3-19")

        val vm = viewModel(requestWhenUnavailable = true)

        assertEquals(ShelfState.Blocked, vm.shelf)
    }

    @Test
    fun `debug switch - offers are not marked when the status is READY`() {
        playtime.offersResult = PlaytimeResult.Success(listOf(offer("a")))

        val vm = viewModel(requestWhenUnavailable = true)

        assertNull((vm.shelf as ShelfState.Offers).shownDespite)
    }

    @Test
    fun `status READY requests offers`() {
        playtime.statusSnapshot = status(CampaignAvailability.READY)

        viewModel()

        assertEquals(1, playtime.offerLoads)
    }

    // endregion

    // region Errors while loading offers

    @Test
    fun `VPN error from the request shows the VPN message`() {
        playtime.offersResult = failure(Kind.VPN, code = "7E777BC8-10")

        assertEquals(ShelfState.VpnDetected, viewModel().shelf)
    }

    @Test
    fun `country mismatch from the request shows the location message`() {
        playtime.offersResult = failure(Kind.GEO_MISMATCH, code = "7E777BC8-13")

        assertEquals(ShelfState.GeoMismatch, viewModel().shelf)
    }

    @Test
    fun `no campaigns error is the empty state, and my games still load`() {
        playtime.offersResult = failure(Kind.NO_CAMPAIGNS, code = "D095BAB3-19")

        val vm = viewModel()

        assertEquals(ShelfState.Empty, vm.shelf)
        assertEquals(1, playtime.installedLoads)
    }

    @Test
    fun `every other error kind shows the error card with the SDK's retry flag`() {
        val kinds = listOf(
            Kind.NETWORK, Kind.SERVER, Kind.BAD_RESPONSE, Kind.CONFIGURATION, Kind.UNKNOWN,
            Kind.NOT_INITIALIZED, Kind.FEATURE_DISABLED, Kind.TIMEOUT,
        )
        for (kind in kinds) {
            for (retryable in listOf(true, false)) {
                playtime.offersResult = failure(kind, code = "CODE-9", retryable = retryable)

                val vm = viewModel()

                assertEquals("$kind retryable=$retryable", ShelfState.Error(kind, "CODE-9", canRetry = retryable), vm.shelf)
                assertEquals("my games stay hidden after $kind", MyGamesState.Hidden, vm.myGames)
            }
        }
    }

    @Test
    fun `my games failing does not affect the shelf`() {
        playtime.offersResult = PlaytimeResult.Success(listOf(offer("a")))
        playtime.installedResult = failure(Kind.SERVER, code = "7E777BC8-19", retryable = true)

        val vm = viewModel()

        assertTrue(vm.shelf is ShelfState.Offers)
        assertEquals(MyGamesState.Unavailable("7E777BC8-19"), vm.myGames)
    }

    // endregion

    // region Coming back to the screen

    @Test
    fun `resuming refreshes offers and installed games`() {
        playtime.offersResult = PlaytimeResult.Success(listOf(offer("a")))
        val vm = viewModel()

        playtime.offersResult = PlaytimeResult.Success(listOf(offer("b"), offer("a")))
        vm.onScreenResumed()

        assertEquals(listOf("b", "a"), (vm.shelf as ShelfState.Offers).offers.map { it.id })
        assertEquals(2, playtime.installedLoads)
        assertEquals("a refresh does not restart the SDK", 1, playtime.initCalls)
    }

    @Test
    fun `resuming after an error starts again from initialization`() {
        playtime.offersResult = failure(Kind.NETWORK, retryable = true)
        val vm = viewModel()
        playtime.offersResult = PlaytimeResult.Success(listOf(offer("a")))

        vm.onScreenResumed()

        assertEquals(2, playtime.initCalls)
        assertTrue(vm.shelf is ShelfState.Offers)
    }

    @Test
    fun `resuming after the VPN was switched off shows offers`() {
        playtime.statusSnapshot = status(CampaignAvailability.VPN_DETECTED)
        val vm = viewModel()
        playtime.statusSnapshot = status(CampaignAvailability.READY)
        playtime.offersResult = PlaytimeResult.Success(listOf(offer("a")))

        vm.onScreenResumed()

        assertTrue(vm.shelf is ShelfState.Offers)
    }

    @Test
    fun `resuming on the terms card requests nothing`() {
        prefs.termsAccepted = false
        val vm = viewModel()

        vm.onScreenResumed()

        assertEquals(ShelfState.NeedsTerms, vm.shelf)
        assertEquals(0, playtime.offerLoads)
    }

    // endregion

    // region Seen tracking

    @Test
    fun `an offer is reported as seen once per visit`() {
        playtime.offersResult = PlaytimeResult.Success(listOf(offer("a"), offer("b")))
        val vm = viewModel()

        vm.onOfferSeen("a")
        vm.onOfferSeen("a")
        vm.onOfferSeen("b")
        vm.onOfferSeen("a")

        assertEquals(listOf("a", "b"), playtime.offersSeen)
    }

    @Test
    fun `a new visit reports the offer again`() {
        playtime.offersResult = PlaytimeResult.Success(listOf(offer("a")))
        val vm = viewModel()
        vm.onOfferSeen("a")
        val visitBefore = vm.state.value.visit

        vm.onScreenResumed()
        vm.onOfferSeen("a")

        assertEquals(listOf("a", "a"), playtime.offersSeen)
        assertEquals(visitBefore + 1, vm.state.value.visit)
    }

    // endregion

    // region Results of taps

    @Test
    fun `a successful tap shows nothing`() {
        val vm = viewModel()

        vm.onActionResult(PlaytimeResult.Success(Unit))

        assertNull(vm.state.value.notice)
    }

    @Test
    fun `a failed tap shows a notice once`() {
        playtime.offersResult = PlaytimeResult.Success(listOf(offer("a")))
        val vm = viewModel()

        vm.onActionResult(failure(Kind.NETWORK, code = "7E777BC8-18", retryable = true))

        assertEquals(ActionNotice(Kind.NETWORK, "7E777BC8-18"), vm.state.value.notice)
        assertTrue("the shelf stays as it was", vm.shelf is ShelfState.Offers)

        vm.onNoticeShown()
        assertNull(vm.state.value.notice)
    }

    @Test
    fun `a tap that fails because terms are missing goes back to the terms card`() {
        playtime.offersResult = PlaytimeResult.Success(listOf(offer("a")))
        val vm = viewModel()

        vm.onActionResult(failure(Kind.TERMS_NOT_ACCEPTED, code = "93FE47CF-10"))

        assertEquals(ShelfState.NeedsTerms, vm.shelf)
        assertFalse(prefs.termsAccepted)
        assertNull(vm.state.value.notice)
    }

    // endregion

    private fun usageAccess(granted: Boolean) =
        PlaytimeResult.Success(PlaytimePermissionState(termsAcceptedInSdk = false, usageAccessGranted = granted))

    private fun status(availability: CampaignAvailability) =
        PlaytimeStatusSnapshot(isInitialized = true, availability = availability)

    private fun installedGame(id: String) = InstalledGame(
        id = id, appName = "Installed $id", iconUrl = null, status = InstallStatus.INSTALLED,
        isCompleted = false, coinsCollected = 10, coinsPossible = 100, rewardsExpireAt = null,
    )
}
