package com.adjoetest.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.adjoetest.app.playtime.PlaytimeGateway
import com.adjoetest.app.playtime.PlaytimeResult
import com.adjoetest.app.ui.HomeActions
import com.adjoetest.app.ui.HomeScreen
import com.adjoetest.app.ui.HomeViewModel
import com.adjoetest.app.ui.theme.FitStepTheme
import kotlinx.coroutines.launch

/**
 * The single screen of the app.
 *
 * Taps that make the SDK open one of its own screens are handled here and
 * not in the ViewModel, because the SDK needs the Activity for them and a
 * ViewModel must not hold on to one. The result goes back to the ViewModel,
 * which decides what to show.
 */
class MainActivity : ComponentActivity() {

    private val playtime: PlaytimeGateway by lazy { (application as FitStepApp).playtime }

    private val viewModel: HomeViewModel by viewModels {
        HomeViewModel.factory(playtime, (application as FitStepApp).userPrefs)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val actions = HomeActions(
            onAcceptTerms = viewModel::onTermsAccepted,
            onAllowUsageAccess = { playtime.requestUsageAccess(this) },
            onSkipUsageAccess = viewModel::onUsageAccessSkipped,
            onRetry = viewModel::onRetry,
            onOfferSeen = viewModel::onOfferSeen,
            onOfferClick = { offerId -> openWithSdk { playtime.showDetails(this, offerId) } },
            onPlayGame = { gameId -> openWithSdk { playtime.playInstalledGame(this, gameId) } },
            onGameDetails = { gameId -> openWithSdk { playtime.showDetails(this, gameId) } },
            onSeeAllGames = { openWithSdk { playtime.showAllGames(this) } },
            onNoticeShown = viewModel::onNoticeShown,
        )

        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()

            // Runs each time this screen comes to the front, including the
            // return from adjoe's screens, the Play Store or Settings.
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onScreenResumed() }

            FitStepTheme {
                HomeScreen(state, actions)
            }
        }
    }

    private fun openWithSdk(open: suspend () -> PlaytimeResult<Unit>) {
        lifecycleScope.launch { viewModel.onActionResult(open()) }
    }
}
