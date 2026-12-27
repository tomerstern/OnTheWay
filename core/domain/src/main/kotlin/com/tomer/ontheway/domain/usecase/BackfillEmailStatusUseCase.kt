package com.tomer.ontheway.domain.usecase

import com.tomer.ontheway.domain.detection.EmailStatusDetector
import com.tomer.ontheway.domain.mail.MailSource
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.EventSource
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.TrackingNumberRecord
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.TrackingEventRepository
import com.tomer.ontheway.domain.tracking.TrackingEventData
import com.tomer.ontheway.domain.util.TimeProvider
import kotlinx.coroutines.flow.first

/**
 * One-time (but safely re-runnable) catch-up for [EmailStatusDetector]: that detector only runs on
 * emails as they're scanned, so any status-bearing email already in the mailbox from *before* the
 * email-derived-status feature existed was never parsed into a [com.tomer.ontheway.domain.model.TrackingEvent].
 * This searches the mailbox (bounded to the last [RefreshTrackingUseCase.STALE_THRESHOLD_MILLIS] (1
 * year), same reasoning as [EnrichPackageDetailsUseCase]) for every existing package's tracking
 * number(s), re-detects a status from each matching email, and appends any not already recorded -
 * [TrackingEventRepository.appendEvents] is what makes a repeat run of this use case (and the normal
 * per-scan path) not create duplicate events.
 *
 * Runs over *every* package, including already-archived/delivered ones: a package created straight
 * from a "delivered" email was never registered with a tracking provider at all (SPEC.md section 7:
 * never register an already-delivered package), so email backfill is the only way it can ever gain a
 * real timeline.
 */
class BackfillEmailStatusUseCase(
    private val packageRepository: PackageRepository,
    private val mailSource: MailSource,
    private val trackingEventRepository: TrackingEventRepository,
    private val timeProvider: TimeProvider,
    private val logger: BackfillEmailStatusLogger = BackfillEmailStatusLogger.NONE,
) {
    suspend fun backfill(userId: String) {
        for (pkg in packageRepository.getAll(userId)) backfillPackage(userId, pkg)
    }

    private suspend fun backfillPackage(userId: String, pkg: Package) {
        var foundAnything = false
        for (trackingNumber in pkg.trackingNumbers.filterNot { it.carrier == Carrier.STORE_ORDER }) {
            if (backfillTrackingNumber(userId, pkg.id, trackingNumber)) foundAnything = true
        }
        if (!foundAnything) return

        // Recomputed from the package's complete, now-merged event list (old events plus whatever
        // was just backfilled) rather than compared against anything already applied: a backfilled
        // email is virtually always *older* than Package.lastUpdateAtEpochMillis, which starts out
        // as wall-clock creation time (same trap RefreshTrackingUseCase documents never gating on)
        // - picking the chronologically-latest event across the whole merged history is always
        // correct and never needs a regression guard the way comparing two different timestamps does.
        val latestEvent = trackingEventRepository.observeForPackage(pkg.id).first().maxByOrNull { it.timestampEpochMillis } ?: return
        packageRepository.applyStatusUpdate(pkg.id, latestEvent.normalizedStatus, latestEvent.description, latestEvent.timestampEpochMillis)
    }

    /** Returns true if at least one email-derived status was detected for this tracking number (whether or not it was already recorded). */
    private suspend fun backfillTrackingNumber(userId: String, packageId: Long, trackingNumber: TrackingNumberRecord): Boolean {
        val messageIds = mailSource.searchMessageIds(listOf(trackingNumber.value), timeProvider.nowEpochMillis() - RefreshTrackingUseCase.STALE_THRESHOLD_MILLIS)
        logger.onSearchResult(packageId, trackingNumber.value, messageIds)
        if (messageIds.isEmpty()) return false

        val newEvents = mailSource.fetchFullMessages(messageIds).mapNotNull { email ->
            EmailStatusDetector.detect(email)?.let { match ->
                TrackingEventData(email.receivedAtEpochMillis, null, match.description, match.normalizedStatus, source = EventSource.EMAIL)
            }
        }
        if (newEvents.isEmpty()) return false

        trackingEventRepository.appendEvents(trackingNumber.id, userId, newEvents)
        logger.onEventsFound(packageId, trackingNumber.value, newEvents.size)
        return true
    }
}

/** Pure logging seam (:core:domain has no Android dependency) - :core:data wires a real implementation for on-device debugging. */
interface BackfillEmailStatusLogger {
    fun onSearchResult(packageId: Long, trackingNumberValue: String, messageIds: List<String>)
    fun onEventsFound(packageId: Long, trackingNumberValue: String, count: Int)

    companion object {
        val NONE = object : BackfillEmailStatusLogger {
            override fun onSearchResult(packageId: Long, trackingNumberValue: String, messageIds: List<String>) = Unit
            override fun onEventsFound(packageId: Long, trackingNumberValue: String, count: Int) = Unit
        }
    }
}
