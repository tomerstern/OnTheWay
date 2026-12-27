package com.tomer.ontheway.domain.usecase

import com.tomer.ontheway.domain.mail.MailSource
import com.tomer.ontheway.domain.model.KnownStores
import com.tomer.ontheway.domain.repository.ImageCacheRepository
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.TrackingEventRepository
import com.tomer.ontheway.domain.util.TimeProvider

/**
 * One-time (but safely re-runnable) catch-up for [AmazonOrderPackageSync]: that logic only runs
 * on emails as they're scanned, so any Amazon order-status email already in the mailbox from
 * *before* this feature existed was never turned into a package. Searches the mailbox (bounded to
 * the last [RefreshTrackingUseCase.STALE_THRESHOLD_MILLIS] (1 year), same reasoning as
 * [EnrichPackageDetailsUseCase]/[BackfillEmailStatusUseCase]) for every email from Amazon, and
 * replays each chronologically through the same create-or-update logic the normal scan path uses
 * - [AmazonOrderPackageSync]'s own id-based matching (and [TrackingEventRepository.appendEvents]'s
 * own dedup) is what makes a repeat run of this use case not create duplicate packages or events.
 */
class BackfillAmazonOrdersUseCase(
    private val mailSource: MailSource,
    packageRepository: PackageRepository,
    trackingEventRepository: TrackingEventRepository,
    imageCacheRepository: ImageCacheRepository,
    private val timeProvider: TimeProvider,
) {
    private val sync = AmazonOrderPackageSync(packageRepository, trackingEventRepository, imageCacheRepository, timeProvider)

    suspend fun backfill(userId: String) {
        val sinceEpochMillis = timeProvider.nowEpochMillis() - RefreshTrackingUseCase.STALE_THRESHOLD_MILLIS
        val messageIds = mailSource.searchMessageIdsFromSenders(KnownStores.AMAZON.senderDomains, sinceEpochMillis)
        if (messageIds.isEmpty()) return
        val emails = mailSource.fetchFullMessages(messageIds).sortedBy { it.receivedAtEpochMillis }
        for (email in emails) sync.sync(userId, email)
    }
}
