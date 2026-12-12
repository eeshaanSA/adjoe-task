package com.adjoetest.app.playtime

import com.adjoetest.app.BuildConfig

/**
 * Every Playtime setting in one place.
 *
 * The SDK hash only works together with the application ID
 * `com.adjoetest.app` (set in app/build.gradle.kts). adjoe checks the pair
 * during initialization and refuses to start if they do not match.
 */
object PlaytimeConfig {

    /**
     * Identifies this app to adjoe. It ships inside every APK, so it is an
     * identifier, not a secret. A real project would still read it from
     * BuildConfig so that sandbox and production builds can differ.
     */
    const val SDK_HASH = "49002cfd24dbdb34ffbfe010a94b940d"

    // Placements tell adjoe where in the app a request came from, so that
    // revenue can be compared per entry point in the Monetize dashboard.
    const val PLACEMENT_REST_DAY_SHELF = "Rest day shelf"
    const val PLACEMENT_MY_GAMES = "My games"
    const val PLACEMENT_SEE_ALL = "See all games"

    /**
     * Whether to request campaigns even when `Playtime.getStatus()` says
     * none are available (VPN, location mismatch, blocked).
     *
     * adjoe's rule for real users is: do not request in that state, show a
     * helpful message instead. Release builds follow it.
     *
     * adjoe's docs also say that *test users* can still receive campaigns in
     * that state. That is what happens with this demo's SDK hash: from a
     * country the test app is not set up for, the status is `GEO_MISMATCH`,
     * yet a request returns campaigns. Debug builds therefore still ask, so
     * that developers and reviewers can see the shelf wherever they are. If
     * nothing comes back, the status message is shown as usual.
     */
    val REQUEST_CAMPAIGNS_WHEN_UNAVAILABLE: Boolean = BuildConfig.DEBUG

    /** All of our own Playtime logging uses this tag: `adb logcat -s FitStepPlaytime`. */
    const val LOG_TAG = "FitStepPlaytime"

    /**
     * How long we wait for an SDK callback before giving up. This only
     * protects the UI from waiting forever on a callback that never arrives.
     *
     * It is this long because the SDK retries on its own first. Measured on
     * a network that blocks adjoe: the SDK starts itself at app launch,
     * fails after about 20 seconds, then runs our own initialization, which
     * fails after another 20. A shorter timeout would hide the SDK's real
     * error code behind our generic one.
     */
    const val CALLBACK_TIMEOUT_MS = 60_000L
}
