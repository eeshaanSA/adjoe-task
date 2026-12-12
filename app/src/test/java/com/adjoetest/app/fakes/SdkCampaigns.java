package com.adjoetest.app.fakes;

import io.adjoe.sdk.studio.PlaytimeCampaign;

/**
 * Creates adjoe's PlaytimeCampaign for tests.
 *
 * This one helper is written in Java because the SDK declares the
 * constructor as Kotlin "internal", which Kotlin code outside the SDK may
 * not call. Java does not know that restriction. Apps never need to create
 * campaigns themselves. Only tests do, to imitate what the SDK returns.
 */
final class SdkCampaigns {

    private SdkCampaigns() {
    }

    static PlaytimeCampaign create(
            String campaignUuid,
            String appName,
            String appId,
            String rewardingExpiresAt,
            PlaytimeCampaign.EventConfig eventConfig,
            String iconImage,
            PlaytimeCampaign.PlaytimePromotion promotion,
            boolean isCompleted,
            PlaytimeCampaign.PlaytimeCampaignStatus status) {
        return new PlaytimeCampaign(
                campaignUuid, appName, "A game", appId,
                null, null, null, rewardingExpiresAt, null,
                eventConfig, null, null, null, null, null, null,
                iconImage, promotion, isCompleted, status, false, 0f);
    }
}
