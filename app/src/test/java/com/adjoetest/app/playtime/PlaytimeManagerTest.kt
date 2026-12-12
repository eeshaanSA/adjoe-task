package com.adjoetest.app.playtime

import android.app.Activity
import android.content.ContextWrapper
import com.adjoetest.app.fakes.FakeSdk
import com.adjoetest.app.fakes.FakeUserPrefs
import com.adjoetest.app.fakes.campaign
import com.adjoetest.app.fakes.campaignsResponse
import com.adjoetest.app.fakes.permissionsResponse
import com.adjoetest.app.fakes.sdkError
import com.adjoetest.app.fakes.sdkStatus
import com.adjoetest.app.playtime.PlaytimeFailure.Kind
import io.adjoe.sdk.PlaytimeCampaignsState
import io.adjoe.sdk.PlaytimeException
import io.adjoe.sdk.PlaytimeException.ErrorType
import io.adjoe.sdk.PlaytimeNotInitializedException
import io.adjoe.sdk.studio.PlaytimeCampaign.PlaytimeCampaignStatus
import io.adjoe.sdk.studio.PlaytimeEngagementType
import io.adjoe.sdk.studio.PlaytimeResponseError
import io.adjoe.sdk.studio.PlaytimeStudioException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * Tests [PlaytimeManager] against a fake SDK: what it sends to adjoe, and
 * how it translates every kind of answer.
 */
class PlaytimeManagerTest {

    private val sdk = FakeSdk()
    private val prefs = FakeUserPrefs(userId = "user-123")
    private val manager = PlaytimeManager(ContextWrapper(null), prefs, sdk)
    private val activity = Activity()

    // region Initialization

    @Test
    fun `initialize sends user id, sdk hash and placement`() = runTest {
        val result = manager.initialize()

        assertEquals(PlaytimeResult.Success(Unit), result)
        val options = sdk.initOptions.single()
        assertEquals("user-123", options.userId)
        assertEquals(PlaytimeConfig.SDK_HASH, options.sdkHash)
        assertEquals("Rest day shelf", options.getParams().placement)
    }

    @Test
    fun `initialize network error is recognised from the text and can be retried`() = runTest {
        // The exact text SDK 4.5.2 reported on a network that blocks adjoe's server.
        sdk.onInit = { it.onError("7E777BC8-18: Network connection failed") }

        val failure = manager.initialize().failure()

        assertEquals(Kind.NETWORK, failure.kind)
        assertEquals("7E777BC8-18", failure.code)
        assertTrue(failure.isRetryable)
    }

    @Test
    fun `initialize network error that adjoe marks as final cannot be retried`() = runTest {
        sdk.onInit = { it.onError("7E777BC8-17: SSL handshake failed") }

        val failure = manager.initialize().failure()

        assertEquals(Kind.NETWORK, failure.kind)
        assertFalse(failure.isRetryable)
    }

    @Test
    fun `initialize server error with a retryable code can be retried`() = runTest {
        sdk.onInit = { it.onError("7E777BC8-19: Server error") }

        val failure = manager.initialize().failure()

        assertEquals(Kind.INIT_FAILED, failure.kind)
        assertEquals("7E777BC8-19", failure.code)
        assertTrue(failure.isRetryable)
    }

    @Test
    fun `initialize error with a non-retryable code cannot be retried`() = runTest {
        sdk.onInit = { it.onError("7E777BC8-14: SDK hash does not match configured App ID") }

        val failure = manager.initialize().failure()

        assertEquals(Kind.INIT_FAILED, failure.kind)
        assertEquals("7E777BC8-14", failure.code)
        assertFalse(failure.isRetryable)
    }

    @Test
    fun `initialize error without a code is not retryable`() = runTest {
        sdk.onInit = { it.onError("something odd happened") }

        val failure = manager.initialize().failure()

        assertEquals(Kind.INIT_FAILED, failure.kind)
        assertNull(failure.code)
        assertFalse(failure.isRetryable)
    }

    @Test
    fun `initialize error caused by a VPN is reported as VPN`() = runTest {
        sdk.onInit = { it.onError("7E777BC8-10: Vpn usage was detected") }

        assertEquals(Kind.VPN, manager.initialize().failure().kind)
    }

    @Test
    fun `a call whose listener is never called ends in a retryable timeout`() = runTest {
        sdk.onInit = { /* the SDK stays silent */ }

        val failure = manager.initialize().failure()

        assertEquals(Kind.TIMEOUT, failure.kind)
        assertTrue(failure.isRetryable)
    }

    @Test
    fun `an exception thrown by the SDK becomes a failure instead of a crash`() = runTest {
        sdk.onInit = { throw IllegalStateException("boom") }

        val failure = manager.initialize().failure()

        assertEquals(Kind.UNKNOWN, failure.kind)
        assertFalse(failure.isRetryable)
    }

    @Test
    fun `only the first callback of a call counts`() = runTest {
        sdk.onInit = {
            it.onSuccess()
            it.onError("late duplicate")
        }

        assertEquals(PlaytimeResult.Success(Unit), manager.initialize())
    }

    // endregion

    // region Status

    @Test
    fun `status READY`() {
        sdk.statusToReturn = sdkStatus(available = true, states = listOf(PlaytimeCampaignsState.READY))

        assertEquals(PlaytimeStatusSnapshot(true, CampaignAvailability.READY), manager.status())
    }

    @Test
    fun `status VPN_DETECTED`() {
        sdk.statusToReturn = sdkStatus(available = false, states = listOf(PlaytimeCampaignsState.VPN_DETECTED))

        assertEquals(CampaignAvailability.VPN_DETECTED, manager.status().availability)
    }

    @Test
    fun `status GEO_MISMATCH`() {
        sdk.statusToReturn = sdkStatus(available = false, states = listOf(PlaytimeCampaignsState.GEO_MISMATCH))

        assertEquals(CampaignAvailability.GEO_MISMATCH, manager.status().availability)
    }

    @Test
    fun `status BLOCKED`() {
        sdk.statusToReturn = sdkStatus(available = false, states = listOf(PlaytimeCampaignsState.BLOCKED))

        assertEquals(CampaignAvailability.BLOCKED, manager.status().availability)
    }

    @Test
    fun `with several reasons the VPN is reported, because the user can fix it`() {
        sdk.statusToReturn = sdkStatus(
            available = false,
            states = listOf(PlaytimeCampaignsState.BLOCKED, PlaytimeCampaignsState.GEO_MISMATCH, PlaytimeCampaignsState.VPN_DETECTED),
        )

        assertEquals(CampaignAvailability.VPN_DETECTED, manager.status().availability)
    }

    @Test
    fun `status not initialized`() {
        sdk.statusToReturn = sdkStatus(initialized = false)

        assertFalse(manager.status().isInitialized)
    }

    @Test
    fun `the fraud flag never hides offers`() {
        sdk.statusToReturn = sdkStatus(available = true, isFraud = true)

        assertEquals(CampaignAvailability.READY, manager.status().availability)
    }

    // endregion

    // region Offers

    @Test
    fun `offers keep adjoe's order`() = runTest {
        sdk.onCampaigns = {
            it.onReceived(
                campaignsResponse(
                    campaign(uuid = "c", name = "Third alphabetically, first by revenue", coinsPossible = 10),
                    campaign(uuid = "a", name = "A", coinsPossible = 9000),
                    campaign(uuid = "b", name = "B", coinsPossible = 500),
                )
            )
        }

        val offers = manager.loadOffers().value()

        assertEquals(listOf("c", "a", "b"), offers.map { it.id })
    }

    @Test
    fun `an offer without promotion has no crossed-out amount`() = runTest {
        sdk.onCampaigns = {
            it.onReceived(campaignsResponse(campaign(uuid = "id", name = "Game", icon = "https://x/i.png", coinsPossible = 1200)))
        }

        val offer = manager.loadOffers().value().single()

        assertEquals(GameOffer("id", "Game", "https://x/i.png", coins = 1200, originalCoins = null, boostFactor = null), offer)
    }

    @Test
    fun `a promoted offer shows the original amount and the boost`() = runTest {
        sdk.onCampaigns = {
            it.onReceived(campaignsResponse(campaign(coinsPossible = 2400, originalCoinsPossible = 1200, boostFactor = 2f)))
        }

        val offer = manager.loadOffers().value().single()

        assertEquals(2400, offer.coins)
        assertEquals(1200, offer.originalCoins)
        assertEquals(2f, offer.boostFactor)
    }

    @Test
    fun `an original amount equal to the current one is not shown as a promotion`() = runTest {
        sdk.onCampaigns = {
            it.onReceived(campaignsResponse(campaign(coinsPossible = 1200, originalCoinsPossible = 1200)))
        }

        assertNull(manager.loadOffers().value().single().originalCoins)
    }

    @Test
    fun `missing reward data and missing uuid do not break an offer`() = runTest {
        sdk.onCampaigns = {
            it.onReceived(campaignsResponse(campaign(uuid = null, appId = "com.game.app", icon = null, hasEventConfig = false)))
        }

        val offer = manager.loadOffers().value().single()

        assertEquals("com.game.app", offer.id)
        assertEquals(0, offer.coins)
        assertNull(offer.iconUrl)
    }

    @Test
    fun `an empty campaign list is a success with no offers`() = runTest {
        sdk.onCampaigns = { it.onReceived(campaignsResponse()) }

        assertEquals(emptyList<GameOffer>(), manager.loadOffers().value())
    }

    @Test
    fun `options are rebuilt for every request with the same user id`() = runTest {
        manager.loadOffers()
        manager.loadOffers()

        val (first, second) = sdk.campaignOptions
        assertNotSame(first, second)
        assertEquals("user-123", first.userId)
        assertEquals("user-123", second.userId)
        assertEquals(PlaytimeConfig.SDK_HASH, second.sdkHash)
        assertEquals("Rest day shelf", second.getParams().placement)
    }

    // endregion

    // region Errors

    @Test
    fun `each SDK error type maps to its own kind`() = runTest {
        val expected = mapOf(
            ErrorType.NETWORK to Kind.NETWORK,
            ErrorType.NETWORK_VPN to Kind.VPN,
            ErrorType.API to Kind.SERVER,
            ErrorType.RESPONSE_FORMAT to Kind.BAD_RESPONSE,
            ErrorType.SDK_CONFIG to Kind.CONFIGURATION,
            ErrorType.UNKNOWN to Kind.UNKNOWN,
        )
        // If adjoe adds an error type, this test must be extended.
        assertEquals(ErrorType.entries.toSet(), expected.keys)

        for ((type, kind) in expected) {
            sdk.onCampaigns = { it.onError(sdkError(code = "TEST-1", type = type)) }

            val failure = manager.loadOffers().failure()

            assertEquals("for $type", kind, failure.kind)
            assertEquals("TEST-1", failure.code)
        }
    }

    @Test
    fun `the retry flag is passed through unchanged`() = runTest {
        sdk.onCampaigns = { it.onError(sdkError("7E777BC8-16", ErrorType.NETWORK, retryable = true)) }
        assertTrue(manager.loadOffers().failure().isRetryable)

        sdk.onCampaigns = { it.onError(sdkError("7E777BC8-3", ErrorType.NETWORK, retryable = false)) }
        assertFalse(manager.loadOffers().failure().isRetryable)
    }

    @Test
    fun `terms not accepted is recognised by its code`() = runTest {
        sdk.onCampaigns = { it.onError(sdkError(PlaytimeManager.CODE_TOS_NOT_GIVEN, ErrorType.SDK_CONFIG)) }

        assertEquals(Kind.TERMS_NOT_ACCEPTED, manager.loadOffers().failure().kind)
    }

    @Test
    fun `not initialized is recognised by its code`() = runTest {
        sdk.onCampaigns = { it.onError(sdkError(PlaytimeManager.CODE_SDK_NOT_INITIALIZED, ErrorType.SDK_CONFIG)) }

        assertEquals(Kind.NOT_INITIALIZED, manager.loadOffers().failure().kind)
    }

    @Test
    fun `country mismatch is recognised by its code`() = runTest {
        sdk.onCampaigns = { it.onError(sdkError(PlaytimeManager.CODE_COUNTRY_NOT_MATCHING, ErrorType.API)) }

        assertEquals(Kind.GEO_MISMATCH, manager.loadOffers().failure().kind)
    }

    @Test
    fun `no campaign available is recognised by its code`() = runTest {
        sdk.onCampaigns = { it.onError(sdkError(PlaytimeManager.CODE_NO_CAMPAIGN_AVAILABLE, ErrorType.API)) }

        assertEquals(Kind.NO_CAMPAIGNS, manager.loadOffers().failure().kind)
    }

    @Test
    fun `disabled studio integration is a disabled feature, not a config bug`() = runTest {
        sdk.onCampaigns = { it.onError(sdkError(PlaytimeManager.CODE_STUDIO_DISABLED, ErrorType.SDK_CONFIG)) }

        val failure = manager.loadOffers().failure()

        assertEquals(Kind.FEATURE_DISABLED, failure.kind)
        assertEquals("66FCFEA2-0", failure.code)
    }

    @Test
    fun `an error that is not a PlaytimeException is unknown and not retryable`() = runTest {
        sdk.onCampaigns = { it.onError(PlaytimeResponseError(RuntimeException("plain"))) }

        val failure = manager.loadOffers().failure()

        assertEquals(Kind.UNKNOWN, failure.kind)
        assertNull(failure.code)
        assertFalse(failure.isRetryable)
    }

    @Test
    fun `the codes we compare against are the ones the SDK really uses`() {
        assertEquals(PlaytimeManager.CODE_TOS_NOT_GIVEN, PlaytimeException.Errors.TOS_NOT_GIVEN.getThrowable().code)
        assertEquals(
            PlaytimeManager.CODE_USAGE_PERMISSION_ALREADY_GIVEN,
            PlaytimeException.Errors.USAGE_PERMISSION_ALREADY_GIVEN.getThrowable().code,
        )
        assertEquals(
            PlaytimeManager.CODE_SDK_NOT_INITIALIZED,
            PlaytimeNotInitializedException.Errors.SDK_NOT_INITIALIZED.getThrowable().code,
        )
        assertEquals(
            PlaytimeManager.CODE_STUDIO_DISABLED,
            PlaytimeStudioException.Errors.DISABLED_STUDIO_INTEGRATION.getThrowable().code,
        )
        assertEquals(
            PlaytimeManager.CODE_FEATURE_NOT_SUPPORTED,
            PlaytimeStudioException.Errors.FEATURE_NOT_SUPPORTED.getThrowable().code,
        )
        assertEquals(
            PlaytimeManager.CODE_ENGAGED_CLICKS_NOT_ALLOWED,
            PlaytimeStudioException.Errors.ENGAGED_CLICKS_NOT_ALLOWED.getThrowable().code,
        )
    }

    // endregion

    // region Installed games

    @Test
    fun `installed games are mapped with progress, status and end date`() = runTest {
        sdk.onInstalledCampaigns = {
            it.onReceived(
                campaignsResponse(
                    campaign(
                        uuid = "g1", name = "Game One", coinsPossible = 1400, coinsCollected = 350,
                        status = PlaytimeCampaignStatus.INSTALLED, rewardingExpiresAt = "2026-12-24T10:00:00.000Z",
                    )
                )
            )
        }

        val game = manager.loadInstalledGames().value().single()

        assertEquals(
            InstalledGame(
                id = "g1", appName = "Game One", iconUrl = "https://example.com/icon.png",
                status = InstallStatus.INSTALLED, isCompleted = false,
                coinsCollected = 350, coinsPossible = 1400,
                rewardsExpireAt = Instant.parse("2026-12-24T10:00:00Z"),
            ),
            game,
        )
        assertEquals("My games", sdk.installedOptions.single().getParams().placement)
    }

    @Test
    fun `pending, failed and completed installs are told apart`() = runTest {
        sdk.onInstalledCampaigns = {
            it.onReceived(
                campaignsResponse(
                    campaign(uuid = "p", status = PlaytimeCampaignStatus.PENDING),
                    campaign(uuid = "f", status = PlaytimeCampaignStatus.FAILED),
                    campaign(uuid = "d", status = PlaytimeCampaignStatus.INSTALLED, isCompleted = true),
                )
            )
        }

        val games = manager.loadInstalledGames().value()

        assertEquals(listOf(InstallStatus.PENDING, InstallStatus.FAILED, InstallStatus.INSTALLED), games.map { it.status })
        assertEquals(listOf(false, false, true), games.map { it.isCompleted })
    }

    @Test
    fun `an unreadable end date is treated as no end date`() = runTest {
        sdk.onInstalledCampaigns = { it.onReceived(campaignsResponse(campaign(rewardingExpiresAt = "not a date"))) }

        assertNull(manager.loadInstalledGames().value().single().rewardsExpireAt)
    }

    @Test
    fun `installed games error is reported`() = runTest {
        sdk.onInstalledCampaigns = { it.onError(sdkError("7E777BC8-19", ErrorType.API, retryable = true)) }

        val failure = manager.loadInstalledGames().failure()

        assertEquals(Kind.SERVER, failure.kind)
        assertTrue(failure.isRetryable)
    }

    // endregion

    // region Seen tracking (executeEngagement)

    @Test
    fun `seeing an offer sends a default engagement for that campaign`() = runTest {
        val first = campaign(uuid = "one")
        val second = campaign(uuid = "two")
        sdk.onCampaigns = { it.onReceived(campaignsResponse(first, second)) }
        manager.loadOffers()

        val result = manager.trackOfferSeen("two")

        assertEquals(PlaytimeResult.Success(Unit), result)
        val (sentCampaign, type) = sdk.engagements.single()
        assertSame(second, sentCampaign)
        assertEquals(PlaytimeEngagementType.DEFAULT, type)
    }

    @Test
    fun `already engaging counts as success`() = runTest {
        loadOneOffer("one")
        sdk.onEngagement = { it.onAlreadyEngaging() }

        assertEquals(PlaytimeResult.Success(Unit), manager.trackOfferSeen("one"))
    }

    @Test
    fun `when engagement is not enabled the code is reported once and sending stops`() = runTest {
        loadOneOffer("one")
        sdk.onEngagement = { it.onError(sdkError(PlaytimeManager.CODE_ENGAGED_CLICKS_NOT_ALLOWED, ErrorType.SDK_CONFIG)) }

        val first = manager.trackOfferSeen("one").failure()
        val second = manager.trackOfferSeen("one")

        assertEquals(Kind.FEATURE_DISABLED, first.kind)
        assertEquals("66FCFEA2-8", first.code)
        assertEquals(PlaytimeResult.Success(Unit), second)
        assertEquals("the SDK must not be called again", 1, sdk.engagements.size)
    }

    @Test
    fun `other engagement errors do not stop later sends`() = runTest {
        loadOneOffer("one")
        sdk.onEngagement = { it.onError(sdkError("7E777BC8-16", ErrorType.NETWORK, retryable = true)) }

        manager.trackOfferSeen("one")
        manager.trackOfferSeen("one")

        assertEquals(2, sdk.engagements.size)
    }

    @Test
    fun `an engagement error without details is still a failure`() = runTest {
        loadOneOffer("one")
        sdk.onEngagement = { it.onError(null) }

        assertEquals(Kind.UNKNOWN, manager.trackOfferSeen("one").failure().kind)
    }

    @Test
    fun `seeing an offer that is not in the current list does not reach the SDK`() = runTest {
        val failure = manager.trackOfferSeen("gone").failure()

        assertEquals(Kind.UNKNOWN_GAME, failure.kind)
        assertTrue(sdk.engagements.isEmpty())
    }

    // endregion

    // region Opening screens

    @Test
    fun `details open for an offer and for an installed game`() = runTest {
        val offer = campaign(uuid = "offer")
        val installed = campaign(uuid = "installed")
        sdk.onCampaigns = { it.onReceived(campaignsResponse(offer)) }
        sdk.onInstalledCampaigns = { it.onReceived(campaignsResponse(installed)) }
        manager.loadOffers()
        manager.loadInstalledGames()

        assertEquals(PlaytimeResult.Success(Unit), manager.showDetails(activity, "offer"))
        assertEquals(PlaytimeResult.Success(Unit), manager.showDetails(activity, "installed"))

        assertEquals(listOf(offer, installed), sdk.detailsShown)
    }

    @Test
    fun `details can report that terms are not accepted`() = runTest {
        loadOneOffer("one")
        sdk.onShowDetails = { it.onError(sdkError(PlaytimeManager.CODE_TOS_NOT_GIVEN, ErrorType.SDK_CONFIG)) }

        assertEquals(Kind.TERMS_NOT_ACCEPTED, manager.showDetails(activity, "one").failure().kind)
    }

    @Test
    fun `details for an unknown game do not reach the SDK`() = runTest {
        assertEquals(Kind.UNKNOWN_GAME, manager.showDetails(activity, "nope").failure().kind)
        assertTrue(sdk.detailsShown.isEmpty())
    }

    @Test
    fun `play now opens the installed campaign`() = runTest {
        val installed = campaign(uuid = "g")
        sdk.onInstalledCampaigns = { it.onReceived(campaignsResponse(installed)) }
        manager.loadInstalledGames()

        assertEquals(PlaytimeResult.Success(Unit), manager.playInstalledGame(activity, "g"))
        assertSame(installed, sdk.gamesOpened.single())
    }

    @Test
    fun `play now only works for installed games`() = runTest {
        loadOneOffer("offer-only")

        assertEquals(Kind.UNKNOWN_GAME, manager.playInstalledGame(activity, "offer-only").failure().kind)
        assertTrue(sdk.gamesOpened.isEmpty())
    }

    @Test
    fun `play now error is reported`() = runTest {
        sdk.onInstalledCampaigns = { it.onReceived(campaignsResponse(campaign(uuid = "g"))) }
        manager.loadInstalledGames()
        sdk.onOpenInstalled = { it.onError(sdkError("66FCFEA2-4", ErrorType.SDK_CONFIG)) }

        val failure = manager.playInstalledGame(activity, "g").failure()

        assertEquals(Kind.CONFIGURATION, failure.kind)
        assertEquals("66FCFEA2-4", failure.code)
    }

    @Test
    fun `see all games opens the catalog with its own placement`() = runTest {
        assertEquals(PlaytimeResult.Success(Unit), manager.showAllGames(activity))

        val options = sdk.catalogOptions.single()
        assertEquals("See all games", options.getParams().placement)
        assertEquals("user-123", options.userId)
    }

    @Test
    fun `catalog error is reported`() = runTest {
        sdk.onShowCatalog = { it.onError(PlaytimeException("no catalog", null, ErrorType.SDK_CONFIG, false, "93FE47CF-7")) }

        val failure = manager.showAllGames(activity).failure()

        assertEquals(Kind.CONFIGURATION, failure.kind)
        assertEquals("93FE47CF-7", failure.code)
    }

    // endregion

    // region Permissions

    @Test
    fun `permissions are read from the SDK`() = runTest {
        sdk.onPermissions = { it.onReceived(permissionsResponse(tos = true, usage = false)) }

        assertEquals(
            PlaytimePermissionState(termsAcceptedInSdk = true, usageAccessGranted = false),
            manager.permissions().value(),
        )
    }

    @Test
    fun `permissions error is reported`() = runTest {
        sdk.onPermissions = { it.onError(sdkError(PlaytimeManager.CODE_SDK_NOT_INITIALIZED, ErrorType.SDK_CONFIG)) }

        assertEquals(Kind.NOT_INITIALIZED, manager.permissions().failure().kind)
    }

    @Test
    fun `asking for usage access returns at once, whatever the SDK answers`() {
        sdk.onPermissionsPrompt = { /* user backed out: the SDK never answers */ }
        manager.requestUsageAccess(activity)

        sdk.onPermissionsPrompt = {
            it.onError(sdkError(PlaytimeManager.CODE_USAGE_PERMISSION_ALREADY_GIVEN, ErrorType.SDK_CONFIG))
        }
        manager.requestUsageAccess(activity)

        sdk.onPermissionsPrompt = { it.onError(sdkError(PlaytimeManager.CODE_SDK_NOT_INITIALIZED, ErrorType.SDK_CONFIG)) }
        manager.requestUsageAccess(activity)

        assertEquals(3, sdk.permissionPrompts)
    }

    // endregion

    private suspend fun loadOneOffer(id: String) {
        sdk.onCampaigns = { it.onReceived(campaignsResponse(campaign(uuid = id))) }
        manager.loadOffers()
    }

    private fun <T> PlaytimeResult<T>.value(): T = when (this) {
        is PlaytimeResult.Success -> value
        is PlaytimeResult.Failure -> throw AssertionError("Expected success but got $failure")
    }

    private fun PlaytimeResult<*>.failure(): PlaytimeFailure = when (this) {
        is PlaytimeResult.Failure -> failure
        is PlaytimeResult.Success -> throw AssertionError("Expected failure but got $value")
    }
}
