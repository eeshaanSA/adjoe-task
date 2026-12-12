package com.adjoetest.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.adjoetest.app.playtime.CampaignAvailability
import com.adjoetest.app.playtime.GameOffer
import com.adjoetest.app.playtime.InstallStatus
import com.adjoetest.app.playtime.InstalledGame
import com.adjoetest.app.playtime.PlaytimeFailure.Kind
import com.adjoetest.app.ui.theme.FitStepTheme
import java.time.Duration
import java.time.Instant

/**
 * One preview per screen state, so every state can be checked in Android
 * Studio's Preview pane without a device, a network or live campaigns.
 *
 * The games below are made-up preview data. They exist only in this file and
 * are never shown in the running app.
 */

private val previewOffers = listOf(
    GameOffer("1", "Word Garden", iconUrl = null, coins = 2_400, originalCoins = 1_200, boostFactor = 2f),
    GameOffer("2", "Tile Kingdom", iconUrl = null, coins = 1_850, originalCoins = null, boostFactor = null),
    GameOffer("3", "Solitaire Trail", iconUrl = null, coins = 900, originalCoins = null, boostFactor = null),
)

private val previewGames = listOf(
    InstalledGame(
        "10", "Bubble Harbor", iconUrl = null, status = InstallStatus.INSTALLED, isCompleted = false,
        coinsCollected = 350, coinsPossible = 1_400,
        rewardsExpireAt = Instant.now().plus(Duration.ofDays(12)),
    ),
    InstalledGame(
        "11", "Merge Bakery", iconUrl = null, status = InstallStatus.PENDING, isCompleted = false,
        coinsCollected = 0, coinsPossible = 800, rewardsExpireAt = null,
    ),
    InstalledGame(
        "12", "Farm Sprint", iconUrl = null, status = InstallStatus.INSTALLED, isCompleted = true,
        coinsCollected = 600, coinsPossible = 600, rewardsExpireAt = null,
    ),
    InstalledGame(
        "13", "Chess Daily", iconUrl = null, status = InstallStatus.FAILED, isCompleted = false,
        coinsCollected = 0, coinsPossible = 500, rewardsExpireAt = null,
    ),
)

@Composable
private fun PreviewHome(shelf: ShelfState, myGames: MyGamesState = MyGamesState.Hidden) {
    FitStepTheme {
        HomeScreen(HomeUiState(shelf = shelf, myGames = myGames), HomeActions())
    }
}

@Preview(name = "1 Initializing", showBackground = true)
@Composable
private fun InitializingPreview() = PreviewHome(ShelfState.Initializing)

@Preview(name = "2 Needs terms", showBackground = true)
@Composable
private fun NeedsTermsPreview() = PreviewHome(ShelfState.NeedsTerms)

@Preview(name = "3 Needs usage access", showBackground = true)
@Composable
private fun NeedsUsageAccessPreview() = PreviewHome(ShelfState.NeedsUsageAccess)

@Preview(name = "4 Loading", showBackground = true)
@Composable
private fun LoadingPreview() = PreviewHome(ShelfState.Loading)

@Preview(name = "5 Campaigns + My games", showBackground = true, heightDp = 1100)
@Composable
private fun CampaignsPreview() =
    PreviewHome(ShelfState.Offers(previewOffers), MyGamesState.Games(previewGames))

@Preview(name = "6 Empty", showBackground = true)
@Composable
private fun EmptyPreview() = PreviewHome(ShelfState.Empty, MyGamesState.Empty)

@Preview(name = "7 VPN detected", showBackground = true)
@Composable
private fun VpnPreview() = PreviewHome(ShelfState.VpnDetected)

@Preview(name = "8 Geo mismatch", showBackground = true)
@Composable
private fun GeoMismatchPreview() = PreviewHome(ShelfState.GeoMismatch)

@Preview(name = "9 Blocked", showBackground = true)
@Composable
private fun BlockedPreview() = PreviewHome(ShelfState.Blocked)

@Preview(name = "10 Error, retryable", showBackground = true)
@Composable
private fun RetryableErrorPreview() =
    PreviewHome(ShelfState.Error(Kind.NETWORK, code = "7E777BC8-16", canRetry = true))

@Preview(name = "11 Error, not retryable", showBackground = true)
@Composable
private fun FinalErrorPreview() =
    PreviewHome(ShelfState.Error(Kind.FEATURE_DISABLED, code = "66FCFEA2-0", canRetry = false))

@Preview(name = "13 Debug: campaigns despite status", showBackground = true)
@Composable
private fun CampaignsDespiteStatusPreview() =
    PreviewHome(ShelfState.Offers(previewOffers, shownDespite = CampaignAvailability.GEO_MISMATCH), MyGamesState.Empty)

@Preview(name = "12 My games unavailable", showBackground = true)
@Composable
private fun MyGamesUnavailablePreview() =
    PreviewHome(ShelfState.Offers(previewOffers), MyGamesState.Unavailable(code = "7E777BC8-19"))
