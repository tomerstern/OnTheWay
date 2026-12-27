package com.tomer.ontheway.domain.usecase

import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.util.TimeProvider

/**
 * Permanently deletes every package (active or archived) whose [Package.lastUpdateAtEpochMillis]
 * is older than [RefreshTrackingUseCase.STALE_THRESHOLD_MILLIS] (1 year) - the same age threshold
 * [RefreshTrackingUseCase] already uses to mark a package STALE, reused here as the "how old is
 * this package" proxy. Unlike [RefreshTrackingUseCase.STALE_THRESHOLD_MILLIS]'s own STALE marking
 * (which keeps the package, just stops refreshing it), this removes the row entirely - a one-time,
 * explicitly user-requested cleanup, not a recurring rule: nothing calls this automatically.
 */
class DeleteOldPackagesUseCase(
    private val packageRepository: PackageRepository,
    private val timeProvider: TimeProvider,
) {
    suspend fun deleteOlderThanOneYear(userId: String): Int {
        val now = timeProvider.nowEpochMillis()
        val old = packageRepository.getAll(userId)
            .filter { now - it.lastUpdateAtEpochMillis > RefreshTrackingUseCase.STALE_THRESHOLD_MILLIS }
        for (pkg in old) packageRepository.delete(pkg.id)
        return old.size
    }
}
