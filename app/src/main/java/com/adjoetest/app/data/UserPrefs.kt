package com.adjoetest.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.util.UUID

/** The few things FitStep remembers about a user. An interface so tests can fake it. */
interface UserPrefs {

    /**
     * The ID adjoe uses to attribute rewards. It must never change for a
     * user, so it is generated once and then always read back.
     */
    suspend fun userId(): String

    /** True once the user agreed to FitStep's terms, which include adjoe's. */
    suspend fun hasAcceptedTerms(): Boolean

    suspend fun setTermsAccepted(accepted: Boolean)

    /** When the user last chose "Not now" for usage access (epoch milliseconds), or null. */
    suspend fun usageAccessDeclinedAt(): Long?

    suspend fun setUsageAccessDeclinedAt(epochMillis: Long)
}

private val Context.fitStepDataStore by preferencesDataStore(name = "fitstep_prefs")

/**
 * Stores the values on the device with Jetpack DataStore.
 *
 * A real app with accounts would use its own account ID as [userId], so that
 * rewards follow the user to a new phone. This demo has no login, so a random
 * ID per install is the closest stable thing available.
 */
class DataStoreUserPrefs(context: Context) : UserPrefs {

    private val store = context.applicationContext.fitStepDataStore

    override suspend fun userId(): String {
        store.data.first()[USER_ID]?.let { return it }
        // The null check is repeated inside edit(), which runs one caller at
        // a time. Two simultaneous first calls can therefore never create
        // two different IDs.
        val updated = store.edit { prefs ->
            if (prefs[USER_ID] == null) prefs[USER_ID] = UUID.randomUUID().toString()
        }
        return checkNotNull(updated[USER_ID])
    }

    override suspend fun hasAcceptedTerms(): Boolean =
        store.data.first()[TERMS_ACCEPTED] ?: false

    override suspend fun setTermsAccepted(accepted: Boolean) {
        store.edit { it[TERMS_ACCEPTED] = accepted }
    }

    override suspend fun usageAccessDeclinedAt(): Long? =
        store.data.first()[USAGE_ACCESS_DECLINED_AT]

    override suspend fun setUsageAccessDeclinedAt(epochMillis: Long) {
        store.edit { it[USAGE_ACCESS_DECLINED_AT] = epochMillis }
    }

    private companion object {
        val USER_ID = stringPreferencesKey("playtime_user_id")
        val TERMS_ACCEPTED = booleanPreferencesKey("terms_accepted")
        val USAGE_ACCESS_DECLINED_AT = longPreferencesKey("usage_access_declined_at")
    }
}
