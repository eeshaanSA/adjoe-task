package com.adjoetest.app.fakes

import com.adjoetest.app.data.UserPrefs

/** In-memory stand-in for DataStore. */
class FakeUserPrefs(
    private val userId: String = "user-123",
    var termsAccepted: Boolean = true,
    var usageAccessDeclinedAt: Long? = null,
) : UserPrefs {
    override suspend fun userId(): String = userId
    override suspend fun hasAcceptedTerms(): Boolean = termsAccepted
    override suspend fun setTermsAccepted(accepted: Boolean) {
        termsAccepted = accepted
    }

    override suspend fun usageAccessDeclinedAt(): Long? = usageAccessDeclinedAt
    override suspend fun setUsageAccessDeclinedAt(epochMillis: Long) {
        usageAccessDeclinedAt = epochMillis
    }
}
