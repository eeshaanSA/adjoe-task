package com.adjoetest.app

import android.app.Application
import com.adjoetest.app.data.DataStoreUserPrefs
import com.adjoetest.app.data.UserPrefs
import com.adjoetest.app.playtime.PlaytimeGateway
import com.adjoetest.app.playtime.PlaytimeManager

/**
 * Holds the two objects the whole app shares. Created on first use.
 *
 * A larger app would use a dependency injection library here. For two
 * objects, plain properties are easier to follow.
 */
class FitStepApp : Application() {
    val userPrefs: UserPrefs by lazy { DataStoreUserPrefs(this) }
    val playtime: PlaytimeGateway by lazy { PlaytimeManager(this, userPrefs) }
}
