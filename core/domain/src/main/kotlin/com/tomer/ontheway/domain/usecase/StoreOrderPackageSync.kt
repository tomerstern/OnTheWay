package com.tomer.ontheway.domain.usecase

import com.tomer.ontheway.domain.detection.StoreOrderEmailDetector
import com.tomer.ontheway.domain.extraction.ProductDetailsExtractors
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.EmailMessage
import com.tomer.ontheway.domain.model.EventSource
import com.tomer.ontheway.domain.model.KnownStores
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.StoreOrderReference
import com.tomer.ontheway.domain.repository.ImageCacheRepository
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.TrackingEventRepository
import com.tomer.ontheway.domain.tracking.TrackingEventData
import com.tomer.ontheway.domain.util.TimeProvider
import kotlinx.coroutines.flow.first

/**
 * Keeps a package for an order that has no tracking number yet (SPEC.md section 5.2.2), and joins it
 * with the real tracking number once one shows up. The counterpart of [AmazonOrderPackageSync] for
 * every other store.
 */
internal class StoreOrderPackageSync(
    private val packageRepository: PackageRepository,
    private val trackingEventRepository: TrackingEventRepository,
    private val imageCacheRepository: ImageCacheRepository,
    private val timeProvider: TimeProvider,
) {
    sealed interface Result {
        data object Created : Result
        data class Updated(val statusChange: PackageStatusChange?) : Result
        /** A new order from an unrecognized sender: the user decides (SPEC.md section 5.2). */
        data object NeedsApproval : Result
        /** An order email with nothing to do, e.g. "delivered" for an order that was never tracked. */
        data object Ignored : Result
    }

    suspend fun sync(userId: String, email: EmailMessage, match: StoreOrderEmailDetector.Match): Result {
        val existing = findPackage(userId, match)
        if (existing != null) return update(userId, email, match, existing)
        if (!match.opensOrder) return Result.Ignored
        val store = match.store ?: return Result.NeedsApproval

        val details = ProductDetailsExtractors.forStore(store).extract(email)
        val packageId = packageRepository.create(
            userId = userId,
            productName = details.productName,
            storeId = store.id,
            orderNumber = match.orderNumber,
            productImageLocalPath = details.imageUrl?.let { imageCacheRepository.downloadAndCache(it) },
            sourceEmailMessageId = email.id,
            createdAtEpochMillis = timeProvider.nowEpochMillis(),
            initialTrackingNumber = match.referenceValue,
            initialCarrier = Carrier.STORE_ORDER,
            initialNormalizedStatus = match.normalizedStatus,
            externalTrackingUrl = orderPageUrl(store.id, match.orderNumber),
        )
        appendEvent(userId, email, match)
        // The email's own time, not the creation time: otherwise the next email of the same scan
        // ("order shipped") would look older than the package and be ignored.
        packageRepository.applyStatusUpdate(packageId, match.normalizedStatus, match.description, email.receivedAtEpochMillis)
        return Result.Created
    }

    private suspend fun findPackage(userId: String, match: StoreOrderEmailDetector.Match): Package? =
        packageRepository.findByTrackingNumber(match.referenceValue)
            ?: match.store?.let { packageRepository.findByOrderNumber(userId, it.id, match.orderNumber) }

    private suspend fun update(userId: String, email: EmailMessage, match: StoreOrderEmailDetector.Match, existing: Package): Result {
        if (!packageRepository.trackingNumberExists(match.referenceValue)) {
            packageRepository.addTrackingNumber(existing.id, userId, match.referenceValue, Carrier.STORE_ORDER, timeProvider.nowEpochMillis())
        }
        appendEvent(userId, email, match)

        val details = ProductDetailsExtractors.forStore(match.store).extract(email)
        val newName = details.productName?.takeIf { existing.productName.isNullOrBlank() }
        val newImageUrl = details.imageUrl?.takeIf { existing.productImageLocalPath == null }
        if (newName != null || newImageUrl != null) {
            packageRepository.updateDetails(
                packageId = existing.id,
                productName = newName,
                storeId = null,
                orderNumber = null,
                productImageLocalPath = newImageUrl?.let { imageCacheRepository.downloadAndCache(it) },
            )
        }

        // Same regression guard as ScanMailboxUseCase.recordEmailDerivedStatus.
        if (email.receivedAtEpochMillis <= existing.lastUpdateAtEpochMillis) return Result.Updated(null)
        packageRepository.applyStatusUpdate(existing.id, match.normalizedStatus, match.description, email.receivedAtEpochMillis)
        val changed = match.normalizedStatus != existing.normalizedStatus
        return Result.Updated(
            if (changed) PackageStatusChange(existing.id, existing.productName, existing.storeId, match.normalizedStatus) else null,
        )
    }

    /** The package already opened for any of [storeId]'s [orderNumbers], if there is one. */
    suspend fun findByOrderNumbers(storeId: String, orderNumbers: List<String>): Package? =
        orderNumbers.firstNotNullOfOrNull { packageRepository.findByTrackingNumber(StoreOrderReference.value(storeId, it)) }

    /**
     * Records that [packageId] (which holds a real tracking number) carries [orderNumbers], so later
     * emails about those orders reach it. An order that already had its own package with no real
     * tracking number is folded into this one: several orders in one parcel are one package.
     */
    suspend fun linkOrders(userId: String, packageId: Long, storeId: String, orderNumbers: List<String>) {
        for (orderNumber in orderNumbers) {
            val target = packageRepository.observeById(packageId).first() ?: return
            val reference = StoreOrderReference.value(storeId, orderNumber)
            val holder = packageRepository.findByTrackingNumber(reference)
            if (holder?.id == packageId) continue
            // Already belongs to a different parcel of the same order - leave both alone.
            if (holder != null && holder.trackingNumbers.any { !it.carrier.isOrderReference }) continue

            val history = holder?.let { trackingEventRepository.observeForPackage(it.id).first() }.orEmpty()
            packageRepository.updateDetails(
                packageId = packageId,
                productName = holder?.productName?.takeIf { target.productName.isNullOrBlank() },
                storeId = storeId.takeIf { target.storeId == null },
                orderNumber = orderNumber.takeIf { target.orderNumber == null },
                productImageLocalPath = holder?.productImageLocalPath?.takeIf { target.productImageLocalPath == null },
                externalTrackingUrl = orderPageUrl(storeId, orderNumber).takeIf { target.externalTrackingUrl == null },
            )
            // Tracking-number values are unique, so the old package has to go before its reference moves.
            if (holder != null) packageRepository.delete(holder.id)
            packageRepository.addTrackingNumber(packageId, userId, reference, Carrier.STORE_ORDER, timeProvider.nowEpochMillis())
            if (history.isNotEmpty()) {
                val referenceId = packageRepository.findTrackingNumberId(reference) ?: continue
                trackingEventRepository.appendEvents(
                    referenceId,
                    userId,
                    history.map { TrackingEventData(it.timestampEpochMillis, it.location, it.description, it.normalizedStatus, it.hasTimeComponent, it.source) },
                )
            }
        }
    }

    private suspend fun appendEvent(userId: String, email: EmailMessage, match: StoreOrderEmailDetector.Match) {
        val referenceId = packageRepository.findTrackingNumberId(match.referenceValue) ?: return
        trackingEventRepository.appendEvents(
            referenceId,
            userId,
            listOf(TrackingEventData(email.receivedAtEpochMillis, null, match.description, match.normalizedStatus, source = EventSource.EMAIL)),
        )
    }

    private fun orderPageUrl(storeId: String, orderNumber: String): String? =
        if (storeId == KnownStores.ALIEXPRESS.id) "https://www.aliexpress.com/p/order/detail.html?orderId=$orderNumber" else null
}
