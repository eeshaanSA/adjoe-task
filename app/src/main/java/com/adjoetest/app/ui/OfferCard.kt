package com.adjoetest.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.adjoetest.app.playtime.GameOffer
import java.util.Locale

/**
 * One game on the Rest day shelf: icon, name and what the user can earn.
 *
 * @param visit changes when the user returns to the screen, see [onSeen]
 * @param onSeen called when at least half of the card is on screen
 * @param onClick called on tap; the caller opens adjoe's detail screen
 */
@Composable
fun OfferCard(
    offer: GameOffer,
    visit: Int,
    onSeen: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        modifier = modifier
            .width(148.dp)
            .onSeen(visitKey = visit, onSeen = onSeen),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box {
                GameIcon(
                    url = offer.iconUrl,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                )
                val boost = offer.boostFactor
                if (boost != null && boost > 1f) {
                    Text(
                        text = "${formatBoost(boost)}x",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = offer.appName,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                // During a promotion, show the normal amount crossed out next to the boosted one.
                offer.originalCoins?.let { original ->
                    Text(
                        text = formatCoins(original),
                        style = MaterialTheme.typography.bodySmall,
                        textDecoration = TextDecoration.LineThrough,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "Up to ${formatCoins(offer.coins)}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "FitCoins",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A game icon loaded from adjoe's URL, with a plain tile while loading or if there is none. */
@Composable
fun GameIcon(url: String?, modifier: Modifier = Modifier) {
    AsyncImage(
        model = url,
        // Decorative: the game's name is always written next to the icon.
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

fun formatCoins(amount: Int): String = String.format(Locale.getDefault(), "%,d", amount)

/** 2.0 becomes "2", 1.5 stays "1.5". */
private fun formatBoost(factor: Float): String =
    if (factor % 1f == 0f) factor.toInt().toString() else factor.toString()
