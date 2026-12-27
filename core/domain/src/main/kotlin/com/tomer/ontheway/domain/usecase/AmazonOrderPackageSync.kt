package com.tomer.ontheway.domain.usecase

import com.tomer.ontheway.domain.detection.AmazonOrderEmailDetector
import com.tomer.ontheway.domain.detection.StoreMatcher
import com.tomer.ontheway.domain.extraction.ProductDetailsExtractors
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.EmailMessage
import com.tomer.ontheway.domain.model.EventSource
import com.tomer.ontheway.domain.model.KnownStores
import com.tomer.ontheway.domain.repository.ImageCacheRepository
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.TrackingEventRepository
import com.tomer.ontheway.domain.tracking.TrackingEventData
import com.tomer.ontheway.domain.util.TimeProvider

/**
 * Shared by [ScanMailboxUseCase] (as emails are scanned) and [BackfillAmazonOrdersUseCase] (a
 * one-time catch-up over the whole mailbox): turns an Amazon order-status email with no real
 * tracking number into a create-or-update against a package keyed by (order id, shipment id) -
 * see [AmazonOrderEmailDetector]'s doc for why such an email needs this separate path at all.
 *
 * One order can ship in several shipments (SPEC.md section 5.1 follow-up): each distinct
 * (order id, shipment id) pair gets its own pseudo tracking-number value ("AMZN-<order>-<shipment>"),
 * so [PackageRepository.findByTrackingNumber] can find the exact right package for a later email
 * about that same shipment - matching only by the bare order number would wrongly conflate two
 * different shipments under a multi-shipment order. A later email that lacks a shipment id (seen in
 * one real older-template sample) falls back to matching by bare order number instead, on the
 * assumption a single-shipment order is by far the common case - a documented simplification, not
 * a guarantee, for the rare multi-shipment order whose later email happens to omit the id.
 */
internal class AmazonOrderPackageSync(
    private val packageRepository: PackageRepository,
    private val trackingEventRepository: TrackingEventRepository,
    private val imageCacheRepository: ImageCacheRepository,
    private val timeProvider: TimeProvider,
) {
    /** Null if this wasn't a usable Amazon order-status email at all (wrong sender, or no order id/status found in it). */
    suspend fun sync(userId: String, email: EmailMessage): Result? {
        val store = StoreMatcher.match(email.senderEmail, email.senderName)
        if (store?.id != KnownStores.AMAZON.id) return null
        val match = AmazonOrderEmailDetector.detect(email) ?: return null

        val trackingValue = trackingValue(match.orderId, match.shipmentId)
        val externalUrl = match.shipmentId?.let { trackingUrl(match.orderId, it, match.packageIndex) }
        val existing = packageRepository.findByTrackingNumber(trackingValue)
            ?: packageRepository.findByOrderNumber(userId, KnownStores.AMAZON.id, match.orderId)

        if (existing != null) {
            if (!packageRepository.trackingNumberExists(trackingValue)) {
                packageRepository.addTrackingNumber(existing.id, userId, trackingValue, Carrier.AMAZON_ORDER, timeProvider.nowEpochMillis())
            }
            val trackingNumberId = packageRepository.findTrackingNumberId(trackingValue)
            if (trackingNumberId != null) {
                trackingEventRepository.appendEvents(
                    trackingNumberId,
                    userId,
                    listOf(TrackingEventData(email.receivedAtEpochMillis, null, match.description, match.normalizedStatus, source = EventSource.EMAIL)),
                )
            }
            // Same regression guard as ScanMailboxUseCase.recordEmailDerivedStatus - both sides are
            // genuine "latest known" markers here, so comparing against it is safe and necessary.
            var statusChange: PackageStatusChange? = null
            if (email.receivedAtEpochMillis > existing.lastUpdateAtEpochMillis) {
                val changed = match.normalizedStatus != existing.normalizedStatus
                packageRepository.applyStatusUpdate(existing.id, match.normalizedStatus, match.description, email.receivedAtEpochMillis)
                if (changed) statusChange = PackageStatusChange(existing.id, existing.productName, existing.storeId, match.normalizedStatus)
            }
            val details = ProductDetailsExtractors.forStore(store).extract(email)
            val newProductName = details.productName?.takeIf { existing.productName.isNullOrBlank() }
            val newImageUrl = details.imageUrl?.takeIf { existing.productImageLocalPath == null }
            val newExternalUrl = externalUrl?.takeIf { existing.externalTrackingUrl == null }
            if (newProductName != null || newImageUrl != null || newExternalUrl != null) {
                packageRepository.updateDetails(
                    packageId = existing.id,
                    productName = newProductName,
                    storeId = null,
                    orderNumber = null,
                    productImageLocalPath = newImageUrl?.let { imageCacheRepository.downloadAndCache(it) },
                    externalTrackingUrl = newExternalUrl,
                )
            }
            return Result.Linked(statusChange)
        }

        val details = ProductDetailsExtractors.forStore(store).extract(email)
        val localImagePath = details.imageUrl?.let { imageCacheRepository.downloadAndCache(it) }
        packageRepository.create(
            userId = userId,
            productName = details.productName,
            storeId = store.id,
            orderNumber = match.orderId,
            productImageLocalPath = localImagePath,
            sourceEmailMessageId = email.id,
            createdAtEpochMillis = timeProvider.nowEpochMillis(),
            initialTrackingNumber = trackingValue,
            initialCarrier = Carrier.AMAZON_ORDER,
            initialNormalizedStatus = match.normalizedStatus,
            externalTrackingUrl = externalUrl,
        )
        val trackingNumberId = packageRepository.findTrackingNumberId(trackingValue)
        if (trackingNumberId != null) {
            trackingEventRepository.appendEvents(
                trackingNumberId,
                userId,
                listOf(TrackingEventData(email.receivedAtEpochMillis, null, match.description, match.normalizedStatus, source = EventSource.EMAIL)),
            )
        }
        return Result.Created
    }

    /** [Linked.statusChange] is null unless this email actually moved [Package.normalizedStatus] to something new - a brand-new package's initial status is covered by the "new package" notification instead, never this one. */
    sealed interface Result {
        data object Created : Result
        data class Linked(val statusChange: PackageStatusChange?) : Result
    }

    private fun trackingValue(orderId: String, shipmentId: String?): String =
        if (shipmentId != null) "AMZN-$orderId-$shipmentId" else "AMZN-$orderId"

    private fun trackingUrl(orderId: String, shipmentId: String, packageIndex: Int?): String =
        "https://www.amazon.com/progress-tracker/package?_encoding=UTF8&orderId=$orderId&packageIndex=${packageIndex ?: 0}&shipmentId=$shipmentId"
}
