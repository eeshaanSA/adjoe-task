package com.adjoetest.app.fakes

import android.app.Activity
import com.adjoetest.app.playtime.CampaignAvailability
import com.adjoetest.app.playtime.GameOffer
import com.adjoetest.app.playtime.InstalledGame
import com.adjoetest.app.playtime.PlaytimeFailure
import com.adjoetest.app.playtime.PlaytimeGateway
import com.adjoetest.app.playtime.PlaytimePermissionState
import com.adjoetest.app.playtime.PlaytimeResult
import com.adjoetest.app.playtime.PlaytimeStatusSnapshot

/**
 * A scripted Playtime for ViewModel tests. Defaults describe the happy path:
 * initialized, usage access granted, campaigns available, empty lists.
 */
class FakePlaytimeGateway : PlaytimeGateway {

    var initResult: PlaytimeResult<Unit> = PlaytimeResult.Success(Unit)
    var permissionsResult: PlaytimeResult<PlaytimePermissionState> =
        PlaytimeResult.Success(PlaytimePermissionState(termsAcceptedInSdk = false, usageAccessGranted = true))
    var statusSnapshot = PlaytimeStatusSnapshot(isInitialized = true, availability = CampaignAvailability.READY)
    var offersResult: PlaytimeResult<List<GameOffer>> = PlaytimeResult.Success(emptyList())
    var installedResult: PlaytimeResult<List<InstalledGame>> = PlaytimeResult.Success(emptyList())

    var initCalls = 0
    var offerLoads = 0
    var installedLoads = 0
    val offersSeen = mutableListOf<String>()

    override suspend fun initialize(): PlaytimeResult<Unit> {
        initCalls++
        return initResult
    }

    override suspend fun permissions() = permissionsResult

    override fun status() = statusSnapshot

    override suspend fun loadOffers(): PlaytimeResult<List<GameOffer>> {
        offerLoads++
        return offersResult
    }

    override suspend fun loadInstalledGames(): PlaytimeResult<List<InstalledGame>> {
        installedLoads++
        return installedResult
    }

    override suspend fun trackOfferSeen(offerId: String): PlaytimeResult<Unit> {
        offersSeen += offerId
        return PlaytimeResult.Success(Unit)
    }

    // The ViewModel never calls the methods below. MainActivity does, because they need an Activity.
    override fun requestUsageAccess(activity: Activity) = Unit
    override suspend fun showDetails(activity: Activity, gameId: String) = PlaytimeResult.Success(Unit)
    override suspend fun playInstalledGame(activity: Activity, gameId: String) = PlaytimeResult.Success(Unit)
    override suspend fun showAllGames(activity: Activity) = PlaytimeResult.Success(Unit)
}

fun failure(
    kind: PlaytimeFailure.Kind,
    code: String? = "TEST-1",
    retryable: Boolean = false,
) = PlaytimeResult.Failure(PlaytimeFailure(kind, code, retryable, "test failure"))

fun offer(id: String, coins: Int = 100) =
    GameOffer(id = id, appName = "Game $id", iconUrl = null, coins = coins, originalCoins = null, boostFactor = null)
