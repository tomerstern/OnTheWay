package com.tomer.ontheway.core.data.cleanup

import com.tomer.ontheway.core.data.datastore.UserPreferences
import com.tomer.ontheway.domain.usecase.DeleteOldPackagesUseCase
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * One-time pass (gated by [UserPreferences.oldPackagesCleanedUp]) that deletes every package over
 * a year old, per an explicit one-off user request - not a recurring rule, so this never runs
 * again after the first successful pass. Runs from OnTheWayApplication.onCreate(), at most once
 * per install; does nothing until a user is signed in (userId is required to query packages).
 */
class OldPackageCleanup @Inject constructor(
    private val deleteOldPackagesUseCase: DeleteOldPackagesUseCase,
    private val userPreferences: UserPreferences,
) {
    suspend fun runIfNeeded() {
        if (userPreferences.oldPackagesCleanedUp.first()) return
        val userId = userPreferences.signedInEmail.first() ?: return
        deleteOldPackagesUseCase.deleteOlderThanOneYear(userId)
        userPreferences.setOldPackagesCleanedUp(true)
    }
}
