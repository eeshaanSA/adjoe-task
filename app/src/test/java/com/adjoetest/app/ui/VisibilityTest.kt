package com.adjoetest.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/** Tests the two small calculations behind the UI: "how much is visible" and "days left". */
class VisibilityTest {

    @Test
    fun `a fully visible card is 100 percent visible`() {
        assertEquals(1f, visibleFraction(200f, 300f, 200, 300), 0.001f)
    }

    @Test
    fun `a card half scrolled out sideways is 50 percent visible and counts as seen`() {
        val fraction = visibleFraction(100f, 300f, 200, 300)

        assertEquals(0.5f, fraction, 0.001f)
        assertTrue(fraction >= SEEN_THRESHOLD)
    }

    @Test
    fun `a card just under half visible does not count as seen`() {
        assertFalse(visibleFraction(99f, 300f, 200, 300) >= SEEN_THRESHOLD)
    }

    @Test
    fun `both directions are taken into account`() {
        // 60% of the width and 60% of the height is only 36% of the card.
        val fraction = visibleFraction(120f, 180f, 200, 300)

        assertEquals(0.36f, fraction, 0.001f)
        assertFalse(fraction >= SEEN_THRESHOLD)
    }

    @Test
    fun `a card that is off screen or has no size is not visible`() {
        assertEquals(0f, visibleFraction(0f, 300f, 200, 300), 0f)
        assertEquals(0f, visibleFraction(-20f, 300f, 200, 300), 0f)
        assertEquals(0f, visibleFraction(100f, 100f, 0, 0), 0f)
    }

    @Test
    fun `days left counts whole days until rewards end`() {
        val now = Instant.parse("2026-12-12T12:00:00Z")

        assertEquals(12L, daysLeft(now.plus(Duration.ofDays(12)).plusSeconds(60), now))
        assertEquals(0L, daysLeft(now.plus(Duration.ofHours(5)), now))
    }

    @Test
    fun `days left is negative after the end and null without an end date`() {
        val now = Instant.parse("2026-12-12T12:00:00Z")

        assertTrue(daysLeft(now.minusSeconds(1), now)!! < 0)
        assertNull(daysLeft(null, now))
    }
}
