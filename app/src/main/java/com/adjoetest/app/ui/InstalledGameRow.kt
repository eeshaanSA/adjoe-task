package com.adjoetest.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.adjoetest.app.playtime.InstallStatus
import com.adjoetest.app.playtime.InstalledGame
import java.time.Duration
import java.time.Instant

/**
 * One game the user installed through Playtime: progress, and a way back in.
 *
 * "Play now" is only offered while playing can still earn something:
 * the install is confirmed, rewards are left, and the reward period is open.
 */
@Composable
fun InstalledGameRow(
    game: InstalledGame,
    onPlay: () -> Unit,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
    now: Instant = Instant.now(),
) {
    val daysLeft = daysLeft(game.rewardsExpireAt, now)
    val expired = daysLeft != null && daysLeft < 0
    val canPlay = game.status == InstallStatus.INSTALLED && !game.isCompleted && !expired

    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GameIcon(url = game.iconUrl, modifier = Modifier.size(52.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = game.appName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = statusLine(game, daysLeft),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onDetails) { Text("Details") }
            }

            val possible = game.coinsPossible
            if (game.status == InstallStatus.INSTALLED && possible != null && possible > 0) {
                LinearProgressIndicator(
                    progress = { (game.coinsCollected.toFloat() / possible).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "${formatCoins(game.coinsCollected)} of ${formatCoins(possible)} FitCoins earned",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            if (canPlay) {
                Button(onClick = onPlay, modifier = Modifier.fillMaxWidth()) { Text("Play now") }
            }
        }
    }
}

/**
 * Whole days until rewards stop. Negative once they have stopped, and null
 * when adjoe sent no end date.
 */
fun daysLeft(rewardsExpireAt: Instant?, now: Instant): Long? {
    if (rewardsExpireAt == null) return null
    return if (rewardsExpireAt.isBefore(now)) -1 else Duration.between(now, rewardsExpireAt).toDays()
}

private fun statusLine(game: InstalledGame, daysLeft: Long?): String = when (game.status) {
    InstallStatus.PENDING -> "Checking your install…"
    InstallStatus.FAILED -> "This install can't earn rewards"
    InstallStatus.INSTALLED -> when {
        game.isCompleted -> "All rewards collected"
        daysLeft == null -> "Keep playing to earn"
        daysLeft < 0 -> "Reward period has ended"
        daysLeft == 0L -> "Last day to earn"
        daysLeft == 1L -> "1 day left to earn"
        else -> "$daysLeft days left to earn"
    }
}
