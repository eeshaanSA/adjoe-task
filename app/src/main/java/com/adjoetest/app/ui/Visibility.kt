package com.adjoetest.app.ui

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned

/** adjoe's rule: an offer counts as seen when at least half of its card is on screen. */
const val SEEN_THRESHOLD = 0.5f

/**
 * Which share of an element is really on screen, from 0 to 1.
 *
 * @param visibleWidth width of the part that is not scrolled away or cut off
 * @param fullWidth width of the whole element
 */
fun visibleFraction(visibleWidth: Float, visibleHeight: Float, fullWidth: Int, fullHeight: Int): Float {
    if (fullWidth <= 0 || fullHeight <= 0) return 0f
    val visibleArea = visibleWidth.coerceAtLeast(0f) * visibleHeight.coerceAtLeast(0f)
    return (visibleArea / (fullWidth.toFloat() * fullHeight)).coerceIn(0f, 1f)
}

/**
 * Calls [onSeen] when at least [SEEN_THRESHOLD] of this element is on screen.
 *
 * Why not simply call it when the card is first drawn? A horizontal list
 * also creates cards that are barely peeking in or still off screen, and the
 * whole shelf may sit below the visible part of the page. Counting those
 * would report views that never happened. So we measure:
 * `boundsInWindow()` is the card's rectangle after everything that hides it
 * (the list's edges, the scrolled page, the screen itself) has been cut away.
 *
 * It fires again when [visitKey] changes, so a card that is still on screen
 * when the user comes back counts as seen for the new visit.
 */
fun Modifier.onSeen(visitKey: Any?, onSeen: () -> Unit): Modifier = composed {
    var mostlyVisible by remember { mutableStateOf(false) }
    val currentOnSeen by rememberUpdatedState(onSeen)

    LaunchedEffect(visitKey, mostlyVisible) {
        if (mostlyVisible) currentOnSeen()
    }

    onGloballyPositioned { coordinates ->
        val visible = coordinates.boundsInWindow()
        mostlyVisible = coordinates.isAttached && visibleFraction(
            visibleWidth = visible.width,
            visibleHeight = visible.height,
            fullWidth = coordinates.size.width,
            fullHeight = coordinates.size.height,
        ) >= SEEN_THRESHOLD
    }
}
