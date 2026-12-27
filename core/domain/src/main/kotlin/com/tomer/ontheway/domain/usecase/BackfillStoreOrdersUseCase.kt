package com.tomer.ontheway.domain.usecase

import com.tomer.ontheway.domain.detection.StoreOrderEmailDetector
import com.tomer.ontheway.domain.detection.TrackingPatterns
import com.tomer.ontheway.domain.mail.MailSource
import com.tomer.ontheway.domain.model.EmailMessage
import com.tomer.ontheway.domain.model.KnownStores
import com.tomer.ontheway.domain.repository.ImageCacheRepository
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.TrackingEventRepository
import com.tomer.ontheway.domain.util.TimeProvider

/**
 * Catch-up for AliExpress orders whose emails were already scanned before [StoreOrderPackageSync]
 * existed. Only opens orders that are still on their way with no parcel yet: one that already
 * finished, or that a "Package RS...Y" email covers, is never re-created (its package may have been
 * deleted on purpose). Safe to run again.
 *
 * Decides from cheap metadata stubs and pays for full bodies only where it has to: one email per
 * parcel, plus the emails of the orders actually being opened (Gmail quota, SPEC.md section 4).
 */
class BackfillStoreOrdersUseCase(
    private val mailSource: MailSource,
    private val packageRepository: PackageRepository,
    trackingEventRepository: TrackingEventRepository,
    imageCacheRepository: ImageCacheRepository,
    private val timeProvider: TimeProvider,
) {
    private val sync = StoreOrderPackageSync(packageRepository, trackingEventRepository, imageCacheRepository, timeProvider)

    /** Returns how many packages were opened. */
    suspend fun backfill(userId: String): Int {
        val store = KnownStores.ALIEXPRESS
        val ids = mailSource.searchMessageIdsFromSenders(store.senderDomains, timeProvider.nowEpochMillis() - WINDOW_MILLIS)
        if (ids.isEmpty()) return 0
        val stubs = mailSource.fetchMessageStubs(ids)

        val covered = mutableSetOf<String>()
        val parcelEmailIds = stubs
            .mapNotNull { stub -> trackingNumberIn(stub.subject)?.let { it to stub } }
            .groupBy({ it.first }, { it.second })
            .map { (_, emails) -> emails.maxBy { it.receivedAtEpochMillis }.id }
        for (email in mailSource.fetchFullMessages(parcelEmailIds)) {
            val orderNumbers = StoreOrderEmailDetector.referencedOrderNumbers(email)
            covered += orderNumbers
            val pkg = trackingNumberIn(email.subject)?.let { packageRepository.findByTrackingNumber(it) } ?: continue
            sync.linkOrders(userId, pkg.id, store.id, orderNumbers)
        }

        val openOrderEmailIds = stubs
            .mapNotNull { stub -> StoreOrderEmailDetector.detect(stub)?.let { it to stub } }
            .groupBy { (match, _) -> match.orderNumber }
            .filter { (orderNumber, emails) -> orderNumber !in covered && emails.all { (match, _) -> match.opensOrder } }
            .flatMap { (_, emails) -> emails.map { (_, stub) -> stub.id } }
        var created = 0
        for (email in mailSource.fetchFullMessages(openOrderEmailIds).sortedBy(EmailMessage::receivedAtEpochMillis)) {
            val match = StoreOrderEmailDetector.detect(email) ?: continue
            if (sync.sync(userId, email, match) == StoreOrderPackageSync.Result.Created) created++
        }
        return created
    }

    private fun trackingNumberIn(subject: String): String? =
        tokenRegex.findAll(subject).map { it.value.uppercase() }.firstOrNull { token -> token.any(Char::isLetter) && TrackingPatterns.match(token) != null }

    private companion object {
        const val WINDOW_MILLIS = 60L * 24 * 60 * 60 * 1000
        val tokenRegex = Regex("[A-Za-z0-9]{8,34}")
    }
}
