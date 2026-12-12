package com.adjoetest.app.fakes

import android.app.Activity
import android.content.Context
import com.adjoetest.app.playtime.PlaytimeManager
import io.adjoe.sdk.PlaytimeCampaignsState
import io.adjoe.sdk.PlaytimeCatalogLaunchListener
import io.adjoe.sdk.PlaytimeException
import io.adjoe.sdk.PlaytimeOptions
import io.adjoe.sdk.PlaytimeOptionsListener
import io.adjoe.sdk.PlaytimeStatus
import io.adjoe.sdk.PlaytimeStatusDetails
import io.adjoe.sdk.studio.PlaytimeCampaign
import io.adjoe.sdk.studio.PlaytimeCampaign.PlaytimeCampaignStatus
import io.adjoe.sdk.studio.PlaytimeCampaignsListener
import io.adjoe.sdk.studio.PlaytimeCampaignsResponse
import io.adjoe.sdk.studio.PlaytimeDeeplinkListener
import io.adjoe.sdk.studio.PlaytimeEngagementType
import io.adjoe.sdk.studio.PlaytimeExecuteEngagementListener
import io.adjoe.sdk.studio.PlaytimeOpenInstalledCampaignListener
import io.adjoe.sdk.studio.PlaytimePermissions
import io.adjoe.sdk.studio.PlaytimePermissionsListener
import io.adjoe.sdk.studio.PlaytimePermissionsResponse
import io.adjoe.sdk.studio.PlaytimeResponseError

/**
 * A scripted replacement for adjoe's static SDK methods.
 *
 * Each `on…` property decides how the fake answers that call. The defaults
 * describe a healthy SDK, so a test only overrides what it is about. Every
 * call is also recorded, so tests can check what was sent to the SDK.
 */
internal class FakeSdk : PlaytimeManager.Sdk {

    var onInit: (PlaytimeOptionsListener) -> Unit = { it.onSuccess() }
    var statusToReturn: PlaytimeStatus = sdkStatus()
    var onPermissions: (PlaytimePermissionsListener) -> Unit = { it.onReceived(permissionsResponse()) }
    var onPermissionsPrompt: (PlaytimePermissionsListener) -> Unit = { it.onReceived(permissionsResponse(usage = true)) }
    var onCampaigns: (PlaytimeCampaignsListener) -> Unit = { it.onReceived(PlaytimeCampaignsResponse(emptyList())) }
    var onInstalledCampaigns: (PlaytimeCampaignsListener) -> Unit = { it.onReceived(PlaytimeCampaignsResponse(emptyList())) }
    var onEngagement: (PlaytimeExecuteEngagementListener) -> Unit = { it.onFinished() }
    var onShowDetails: (PlaytimeDeeplinkListener) -> Unit = { it.onOpened() }
    var onOpenInstalled: (PlaytimeOpenInstalledCampaignListener) -> Unit = { it.onOpened() }
    var onShowCatalog: (PlaytimeCatalogLaunchListener) -> Unit = { it.onCatalogLaunched() }

    val initOptions = mutableListOf<PlaytimeOptions>()
    val campaignOptions = mutableListOf<PlaytimeOptions>()
    val installedOptions = mutableListOf<PlaytimeOptions>()
    val catalogOptions = mutableListOf<PlaytimeOptions>()
    val engagements = mutableListOf<Pair<PlaytimeCampaign, PlaytimeEngagementType>>()
    val detailsShown = mutableListOf<PlaytimeCampaign>()
    val gamesOpened = mutableListOf<PlaytimeCampaign>()
    var permissionPrompts = 0

    override fun setPlaytimeOptions(options: PlaytimeOptions, listener: PlaytimeOptionsListener) {
        initOptions += options
        onInit(listener)
    }

    override fun getStatus(): PlaytimeStatus = statusToReturn

    override fun getPermissions(context: Context, listener: PlaytimePermissionsListener) = onPermissions(listener)

    override fun showPermissionsPrompt(activity: Activity, listener: PlaytimePermissionsListener) {
        permissionPrompts++
        onPermissionsPrompt(listener)
    }

    override fun getCampaigns(context: Context, options: PlaytimeOptions, listener: PlaytimeCampaignsListener) {
        campaignOptions += options
        onCampaigns(listener)
    }

    override fun getInstalledCampaigns(
        context: Context,
        options: PlaytimeOptions,
        listener: PlaytimeCampaignsListener,
    ) {
        installedOptions += options
        onInstalledCampaigns(listener)
    }

    override fun executeEngagement(
        context: Context,
        campaign: PlaytimeCampaign,
        type: PlaytimeEngagementType,
        listener: PlaytimeExecuteEngagementListener,
    ) {
        engagements += campaign to type
        onEngagement(listener)
    }

    override fun showAppDetails(activity: Activity, campaign: PlaytimeCampaign, listener: PlaytimeDeeplinkListener) {
        detailsShown += campaign
        onShowDetails(listener)
    }

    override fun openInstalledCampaign(
        context: Context,
        campaign: PlaytimeCampaign,
        listener: PlaytimeOpenInstalledCampaignListener,
    ) {
        gamesOpened += campaign
        onOpenInstalled(listener)
    }

    override fun showCatalog(activity: Activity, options: PlaytimeOptions, listener: PlaytimeCatalogLaunchListener) {
        catalogOptions += options
        onShowCatalog(listener)
    }
}

// Builders for adjoe's real model classes, so tests exercise the same types the SDK returns.

internal fun sdkStatus(
    initialized: Boolean = true,
    available: Boolean = true,
    states: List<PlaytimeCampaignsState> = listOf(PlaytimeCampaignsState.READY),
    isFraud: Boolean = false,
) = PlaytimeStatus(initialized, PlaytimeStatusDetails(isFraud, available, states, null))

internal fun permissionsResponse(tos: Boolean = false, usage: Boolean = false) =
    PlaytimePermissionsResponse(PlaytimePermissions(tos, usage))

internal fun campaignsResponse(vararg campaigns: PlaytimeCampaign) = PlaytimeCampaignsResponse(campaigns.toList())

internal fun sdkError(
    code: String,
    type: PlaytimeException.ErrorType,
    retryable: Boolean = false,
    message: String = "test error",
) = PlaytimeResponseError(PlaytimeException(message, null, type, retryable, code))

internal fun campaign(
    uuid: String? = "uuid-1",
    appId: String = "com.example.game",
    name: String = "Example Game",
    icon: String? = "https://example.com/icon.png",
    coinsPossible: Int? = 1000,
    originalCoinsPossible: Int? = null,
    coinsCollected: Int? = null,
    boostFactor: Float? = null,
    hasEventConfig: Boolean = true,
    isCompleted: Boolean = false,
    status: PlaytimeCampaignStatus = PlaytimeCampaignStatus.INSTALLED,
    rewardingExpiresAt: String? = null,
): PlaytimeCampaign {
    val eventConfig = if (!hasEventConfig) null else PlaytimeCampaign.EventConfig(
        emptyList(), emptyList(), emptyList(), emptyList(),
        coinsCollected, coinsPossible, null, originalCoinsPossible,
        null, emptyList(), null, null, null, null,
    )
    val promotion = boostFactor?.let {
        PlaytimeCampaign.PlaytimePromotion("Promo", "Double rewards", it, null, null, null)
    }
    return SdkCampaigns.create(uuid, name, appId, rewardingExpiresAt, eventConfig, icon, promotion, isCompleted, status)
}
