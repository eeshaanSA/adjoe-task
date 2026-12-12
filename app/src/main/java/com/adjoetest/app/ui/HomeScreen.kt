package com.adjoetest.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * FitCoins balance shown in the header. A fixed number on purpose.
 *
 * In a real app the phone never decides how many coins a user has. When a
 * user reaches a reward in a game, adjoe's server calls the publisher's
 * server (a "server-to-server" or S2S payout) with the user ID and the
 * amount. The publisher's server checks that the call is genuine, credits
 * the user's account, and the app simply displays the balance it gets from
 * that server.
 *
 * This demo has no server, so nothing here adds coins. Faking a reward on
 * the device would show something that cannot work in production.
 */
private const val PLACEHOLDER_FITCOINS_BALANCE = 1_250

private val ScreenPadding = 16.dp

/** Callbacks from the home screen. Grouped so previews can pass `HomeActions()`. */
class HomeActions(
    val onAcceptTerms: () -> Unit = {},
    val onAllowUsageAccess: () -> Unit = {},
    val onSkipUsageAccess: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onOfferSeen: (offerId: String) -> Unit = {},
    val onOfferClick: (offerId: String) -> Unit = {},
    val onPlayGame: (gameId: String) -> Unit = {},
    val onGameDetails: (gameId: String) -> Unit = {},
    val onSeeAllGames: () -> Unit = {},
    val onNoticeShown: () -> Unit = {},
)

/**
 * The whole app is this one screen. Playtime appears in three places:
 * the "Earn while you rest" shelf, "My games", and the "See all games" button.
 */
@Composable
fun HomeScreen(state: HomeUiState, actions: HomeActions, modifier: Modifier = Modifier) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.notice) {
        state.notice?.let {
            snackbar.showSnackbar(noticeText(it))
            actions.onNoticeShown()
        }
    }

    Scaffold(modifier = modifier, snackbarHost = { SnackbarHost(snackbar) }) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(vertical = ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Header(modifier = Modifier.padding(horizontal = ScreenPadding))
            RestDayCard(modifier = Modifier.padding(horizontal = ScreenPadding))

            SectionTitle("Earn while you rest")
            Shelf(state.shelf, state.visit, actions)

            if (state.myGames != MyGamesState.Hidden) {
                SectionTitle("My games")
                MyGames(state.myGames, actions, modifier = Modifier.padding(horizontal = ScreenPadding))
            }

            if (state.canOpenCatalog) {
                OutlinedButton(
                    onClick = actions.onSeeAllGames,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPadding),
                ) {
                    Text("See all games")
                }
            }
        }
    }
}

@Composable
private fun Header(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("FitStep", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier
                .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                text = "${formatCoins(PLACEHOLDER_FITCOINS_BALANCE)} FitCoins",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                text = "demo balance",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

/** Stands in for the fitness part of the app, to show where Playtime sits next to it. */
@Composable
private fun RestDayCard(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Today: Rest day", style = MaterialTheme.typography.titleMedium)
            Text(
                "No workout planned. Let your muscles recover. You can still earn FitCoins " +
                    "towards premium workouts by trying a game below.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(horizontal = ScreenPadding),
    )
}

@Composable
private fun Shelf(shelf: ShelfState, visit: Int, actions: HomeActions) {
    val cardModifier = Modifier.padding(horizontal = ScreenPadding)
    when (shelf) {
        ShelfState.Initializing -> LoadingCard("Getting things ready…", cardModifier)
        ShelfState.Loading -> LoadingCard("Finding games for you…", cardModifier)
        ShelfState.NeedsTerms -> TermsCard(actions.onAcceptTerms, cardModifier)
        ShelfState.NeedsUsageAccess ->
            UsageAccessCard(actions.onAllowUsageAccess, actions.onSkipUsageAccess, cardModifier)

        is ShelfState.Offers -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = ScreenPadding),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // The list is drawn exactly as received: adjoe puts the
                // best-earning game first.
                items(shelf.offers, key = { it.id }) { offer ->
                    OfferCard(
                        offer = offer,
                        visit = visit,
                        onSeen = { actions.onOfferSeen(offer.id) },
                        onClick = { actions.onOfferClick(offer.id) },
                    )
                }
            }
            shelf.shownDespite?.let { status ->
                Text(
                    text = "Debug build: adjoe reports $status for this device. " +
                        "These are test-user campaigns. A release build shows a message instead.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = cardModifier,
                )
            }
        }

        ShelfState.Empty -> EmptyCard(cardModifier)
        ShelfState.VpnDetected -> VpnCard(cardModifier)
        ShelfState.GeoMismatch -> GeoMismatchCard(cardModifier)
        ShelfState.Blocked -> BlockedCard(cardModifier)
        is ShelfState.Error -> ErrorCard(shelf, actions.onRetry, cardModifier)
    }
}

@Composable
private fun MyGames(myGames: MyGamesState, actions: HomeActions, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (myGames) {
            MyGamesState.Hidden -> Unit
            MyGamesState.Loading -> LoadingCard("Loading your games…")
            MyGamesState.Empty -> Text(
                "Games you install from the shelf appear here with your progress.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            is MyGamesState.Unavailable -> Text(
                "Your games couldn't be loaded right now." + myGames.code?.let { " (code $it)" }.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            is MyGamesState.Games -> myGames.games.forEach { game ->
                InstalledGameRow(
                    game = game,
                    onPlay = { actions.onPlayGame(game.id) },
                    onDetails = { actions.onGameDetails(game.id) },
                )
            }
        }
    }
}
