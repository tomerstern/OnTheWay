package com.tomer.ontheway.domain.model

/**
 * A tracked shipment, as used by use cases - distinct from :core:data's Room entity so this
 * module stays free of Room/Android annotations (SPEC.md section 3: domain must stay KMP-portable).
 */
data class Package(
    val id: Long,
    val userId: String,
    /** Null when nothing could be extracted - never falls back to the sender/store name or the raw email subject; show a placeholder in the UI instead. */
    val productName: String?,
    val storeId: String?,
    val orderNumber: String?,
    val productImageLocalPath: String?,
    val normalizedStatus: NormalizedStatus,
    val isArchived: Boolean,
    val isStale: Boolean,
    val createdAtEpochMillis: Long,
    val lastUpdateAtEpochMillis: Long,
    val lastUpdateDescription: String?,
    val sourceEmailMessageId: String?,
    /** Whether [com.tomer.ontheway.domain.tracking.TrackingProvider.register] has been called for
     * this package's tracking numbers yet - each registration consumes provider quota, so it must
     * happen at most once per package (SPEC.md section 7). Stays false for a package created
     * already-DELIVERED, since it's never registered at all. */
    val isRegisteredForTracking: Boolean = false,
    val trackingNumbers: List<TrackingNumberRecord> = emptyList(),
    /**
     * A store's own tracking page, for a package with no real carrier tracking number to show
     * instead (e.g. an Amazon order, see [Carrier.AMAZON_ORDER]) - the Details screen opens this
     * in a browser rather than showing a copyable tracking-number chip for it. Null for every
     * ordinary package (one with a real tracking number needs no substitute link).
     */
    val externalTrackingUrl: String? = null,
)

data class TrackingNumberRecord(
    val id: Long,
    val value: String,
    val carrier: Carrier,
    val addedAtEpochMillis: Long,
    /** The tracking provider's own id for this number, set once by [com.tomer.ontheway.domain.usecase.RefreshTrackingUseCase] after [com.tomer.ontheway.domain.tracking.TrackingProvider.register] - null until then. */
    val trackerId: String? = null,
    /**
     * Which [com.tomer.ontheway.domain.tracking.TrackingProvider.id] this number was registered
     * with, set at the same time as [trackerId] - pins [com.tomer.ontheway.domain.usecase.RefreshTrackingUseCase]
     * to fetching status from that same provider forever, even if the user later switches the
     * active provider in Settings (SPEC.md section 7). A [trackerId] is only ever meaningful
     * against the provider that issued it; routing a later fetch to a different provider by
     * mistake would send a garbage id to an unrelated API. Null until registered.
     */
    val providerId: String? = null,
)

data class Suggestion(
    val id: Long,
    val trackingNumberValue: String,
    val carrier: Carrier,
    val storeId: String?,
    val sourceEmailMessageId: String,
    val snippet: String,
    val createdAtEpochMillis: Long,
)
