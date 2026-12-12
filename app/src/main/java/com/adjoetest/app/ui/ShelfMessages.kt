package com.adjoetest.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.adjoetest.app.playtime.PlaytimeFailure.Kind

/**
 * The cards shown in place of the shelf when there are no offers to show.
 *
 * Every card answers two questions for the user: what is going on, and what
 * can I do about it. Technical detail is limited to the error code, which is
 * what adjoe support asks for.
 */

@Composable
fun LoadingCard(text: String, modifier: Modifier = Modifier) {
    MessageCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun TermsCard(onAccept: () -> Unit, modifier: Modifier = Modifier) {
    InfoCard(
        title = "Play games, earn FitCoins",
        body = "On rest days you can earn FitCoins by trying games from our partner adjoe. " +
            "To show you games and track your rewards, adjoe receives your advertising ID " +
            "and information about your device. By continuing you agree to the FitStep Terms, " +
            "which include adjoe's Terms of Service.",
        primaryLabel = "Agree and continue",
        onPrimary = onAccept,
        modifier = modifier,
    )
}

@Composable
fun UsageAccessCard(onAllow: () -> Unit, onSkip: () -> Unit, modifier: Modifier = Modifier) {
    InfoCard(
        title = "Earn more with usage access",
        body = "Some games pay FitCoins for the time you play. To measure that time, Android " +
            "needs your permission. Tap Allow, then switch on FitStep in the list that opens. " +
            "Without it you will see fewer and smaller offers.",
        primaryLabel = "Allow",
        onPrimary = onAllow,
        secondaryLabel = "Not now",
        onSecondary = onSkip,
        modifier = modifier,
    )
}

@Composable
fun EmptyCard(modifier: Modifier = Modifier) {
    InfoCard(
        title = "No games right now",
        body = "There are no offers for you at the moment. New games are added often, so check back later.",
        modifier = modifier,
    )
}

@Composable
fun VpnCard(modifier: Modifier = Modifier) {
    InfoCard(
        title = "Turn off your VPN to see offers",
        body = "Games are matched to your country, and a VPN hides it. Switch the VPN off and come back to this screen.",
        modifier = modifier,
    )
}

@Composable
fun GeoMismatchCard(modifier: Modifier = Modifier) {
    InfoCard(
        title = "Offers aren't available where you are",
        body = "Your current location doesn't match the country of your account, so we can't show games right now.",
        modifier = modifier,
    )
}

@Composable
fun BlockedCard(modifier: Modifier = Modifier) {
    InfoCard(
        title = "Games aren't available for your account",
        body = "Earning FitCoins with games isn't available for you at the moment. Your workouts and FitCoins are not affected.",
        modifier = modifier,
    )
}

@Composable
fun ErrorCard(error: ShelfState.Error, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val (title, body) = errorText(error.kind, error.canRetry)
    InfoCard(
        title = title,
        body = body,
        footnote = error.code?.let { "Error code: $it" },
        // No Retry unless the SDK said a retry can help. A button that
        // cannot work only teaches users to stop trusting buttons.
        primaryLabel = "Retry".takeIf { error.canRetry },
        onPrimary = onRetry,
        modifier = modifier,
    )
}

/**
 * Title and explanation for an error, in words a user can act on.
 *
 * Without a Retry button the text says how to try again anyway: the screen
 * reloads by itself whenever the user returns to it. This matters because
 * the SDK marks "no internet at all" as not retryable.
 */
fun errorText(kind: Kind, canRetry: Boolean): Pair<String, String> = when (kind) {
    Kind.NETWORK, Kind.TIMEOUT ->
        "Can't reach the games" to if (canRetry) {
            "Check your internet connection and try again."
        } else {
            "Check your internet connection. Games load again when you come back to this screen."
        }

    Kind.FEATURE_DISABLED ->
        "Games aren't switched on yet" to "This feature hasn't been enabled for the app. Nothing is wrong with your phone."

    Kind.CONFIGURATION, Kind.INIT_FAILED, Kind.NOT_INITIALIZED ->
        "Games are unavailable" to "There is a setup problem on our side. Please try again later."

    else ->
        "Something went wrong" to "We couldn't load games. Please try again later."
}

/** One sentence for the message bar after a tap that did not work. */
fun noticeText(notice: ActionNotice): String {
    val reason = when (notice.kind) {
        Kind.NETWORK, Kind.TIMEOUT -> "Check your internet connection and try again."
        Kind.VPN -> "Turn off your VPN and try again."
        Kind.UNKNOWN_GAME -> "This game is no longer on the list."
        else -> "Please try again later."
    }
    val code = notice.code?.let { " (code $it)" }.orEmpty()
    return "Couldn't open that. $reason$code"
}

@Composable
private fun InfoCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    footnote: String? = null,
    primaryLabel: String? = null,
    onPrimary: () -> Unit = {},
    secondaryLabel: String? = null,
    onSecondary: () -> Unit = {},
) {
    MessageCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium)
            if (footnote != null) {
                Text(
                    footnote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (primaryLabel != null || secondaryLabel != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (primaryLabel != null) Button(onClick = onPrimary) { Text(primaryLabel) }
                    if (secondaryLabel != null) TextButton(onClick = onSecondary) { Text(secondaryLabel) }
                }
            }
        }
    }
}

@Composable
private fun MessageCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) { content() }
    }
}
