package com.tomer.ontheway.domain.usecase

import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.util.TimeProvider

/**
 * Archives a DELIVERED package once the user's configured delay has passed (SPEC.md section 9 -
 * opt-in, off by default, superseding the original "never automatic" design per the user's own
 * request). [delayDays] is read fresh on every call rather than cached, since it's an always-
 * user-editable Settings value: null means the feature is off and this is a no-op; 0 means
 * archive immediately on delivery rather than after any delay.
 *
 * [Package.lastUpdateAtEpochMillis][com.tomer.ontheway.domain.model.Package.lastUpdateAtEpochMillis]
 * is used as "when delivered" rather than wall-clock time, since [RefreshTrackingUseCase] and
 * [BackfillEmailStatusUseCase] both already set it to the delivery event's own timestamp - not
 * whenever this device happened to see that status.
 */
class AutoArchiveDeliveredPackagesUseCase(
    private val packageRepository: PackageRepository,
    private val timeProvider: TimeProvider,
) {
    suspend fun run(userId: String, delayDays: Int?) {
        if (delayDays == null) return
        val now = timeProvider.nowEpochMillis()
        val thresholdMillis = delayDays * DAY_MILLIS
        for (pkg in packageRepository.getAllActive(userId)) {
            if (pkg.normalizedStatus != NormalizedStatus.DELIVERED) continue
            if (now - pkg.lastUpdateAtEpochMillis >= thresholdMillis) {
                packageRepository.archive(pkg.id)
            }
        }
    }

    private companion object {
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
    }
}
