package com.tomer.ontheway.domain.repository

import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.Package
import kotlinx.coroutines.flow.Flow

/** Implemented by :core:data with Room (SPEC.md section 3). */
interface PackageRepository {
    fun observeActive(userId: String): Flow<List<Package>>
    fun observeArchived(userId: String): Flow<List<Package>>
    fun observeById(id: Long): Flow<Package?>

    /** One-shot snapshot of active, non-archived packages - used by [com.tomer.ontheway.domain.usecase.RefreshTrackingUseCase]. */
    suspend fun getAllActive(userId: String): List<Package>

    /**
     * Every package regardless of archived state - used by [com.tomer.ontheway.domain.usecase.BackfillEmailStatusUseCase],
     * since even an already-archived/delivered package (created straight from a "delivered" email,
     * so it was never registered with a tracking provider at all) can still gain a real email-derived
     * timeline by searching the mailbox for its tracking number.
     */
    suspend fun getAll(userId: String): List<Package>

    suspend fun findByOrderNumber(userId: String, storeId: String, orderNumber: String): Package?
    suspend fun findByTrackingNumber(value: String): Package?
    suspend fun trackingNumberExists(value: String): Boolean

    /** The numeric id of the tracking number row holding [value], or null if it doesn't exist - used to attach an email-derived [com.tomer.ontheway.domain.model.TrackingEvent] to the right tracking number right after it's added/created. */
    suspend fun findTrackingNumberId(value: String): Long?

    /** Active packages missing a product name or image - candidates for [com.tomer.ontheway.domain.usecase.EnrichPackageDetailsUseCase]. */
    suspend fun getIncomplete(userId: String): List<Package>

    suspend fun create(
        userId: String,
        productName: String?,
        storeId: String?,
        orderNumber: String?,
        productImageLocalPath: String?,
        sourceEmailMessageId: String?,
        createdAtEpochMillis: Long,
        initialTrackingNumber: String,
        initialCarrier: Carrier,
        initialNormalizedStatus: NormalizedStatus = NormalizedStatus.INFO_RECEIVED,
        externalTrackingUrl: String? = null,
    ): Long

    suspend fun addTrackingNumber(packageId: Long, userId: String, value: String, carrier: Carrier, addedAtEpochMillis: Long)

    /**
     * Records the tracking provider's id for an already-registered tracking number, together with
     * which provider issued it (SPEC.md section 7 / per-shipment quota conservation) - the pairing
     * is what lets a later provider switch in Settings not break status fetches for numbers already
     * registered with the previous provider.
     */
    suspend fun setTrackerId(trackingNumberId: Long, providerId: String, trackerId: String)

    /** Adopts a carrier the tracking provider identified, when our own pattern-based [com.tomer.ontheway.domain.resolver.CarrierResolver] couldn't. */
    suspend fun updateTrackingNumberCarrier(trackingNumberId: Long, carrier: Carrier)

    /** Fills in whichever of these are currently missing - never overwrites an existing non-null value with null. */
    suspend fun updateDetails(
        packageId: Long,
        productName: String?,
        storeId: String?,
        orderNumber: String?,
        productImageLocalPath: String?,
        externalTrackingUrl: String? = null,
    )

    /**
     * Deliberately clears an already-set product image, unlike [updateDetails] - used by
     * [com.tomer.ontheway.domain.usecase.PruneInvalidProductImagesUseCase] when an already-cached
     * image turns out, on re-validation, to not be a product photo (e.g. a store's brand logo that
     * slipped past [com.tomer.ontheway.domain.extraction.ProductImageShape]'s HTML-level guess
     * before it was downloaded - a case OkHttpImageCacheRepository now rejects for every *new*
     * download, but which doesn't retroactively fix images already stored). Clearing it makes the
     * package eligible for [com.tomer.ontheway.domain.usecase.EnrichPackageDetailsUseCase] again.
     */
    suspend fun clearProductImage(packageId: Long)

    suspend fun updateProductNameManually(packageId: Long, productName: String)

    /** Marks that [com.tomer.ontheway.domain.tracking.TrackingProvider.register] has been called - never called again for this package. */
    suspend fun markRegisteredForTracking(packageId: Long)

    suspend fun applyStatusUpdate(packageId: Long, normalizedStatus: NormalizedStatus, lastUpdateDescription: String?, lastUpdateAtEpochMillis: Long)

    /** No update for 365 days (SPEC.md section 7) - refreshing stops until [resumeTracking]. */
    suspend fun markStale(packageId: Long)
    suspend fun resumeTracking(packageId: Long)

    suspend fun archive(packageId: Long)
    suspend fun unarchive(packageId: Long)
    suspend fun delete(packageId: Long)
}
