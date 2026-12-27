package com.tomer.ontheway.domain.tracking

import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.EventSource
import com.tomer.ontheway.domain.model.NormalizedStatus

/**
 * Registers tracking numbers with an external tracking service and fetches their status.
 * Implemented by Ship24Provider / SeventeenTrackProvider in :core:data, switchable in settings
 * (SPEC.md section 3/7). Kept abstract enough that a future BackendProvider (SPEC.md section 11)
 * can implement it without changing any caller.
 *
 * Per-shipment billing shape (Ship24's free tier - verified against its live API docs): a
 * tracking number is registered exactly once via [register], which hands back the provider's own
 * tracker id for it; every later status check goes through [fetchStatus] by that id, never by
 * re-posting the tracking number. A provider with no concept of a separate id (e.g. a future
 * per-call-only implementation) can still satisfy this by returning the tracking number itself as
 * its own "tracker id".
 */
interface TrackingProvider {
    val id: String

    /** One entry per tracking number that was actually registered - a number the provider rejected is simply absent, not thrown. */
    suspend fun register(trackingNumbers: List<String>): List<RegisteredTracker>

    suspend fun fetchStatus(trackerId: String): TrackingStatusResult
}

data class RegisteredTracker(
    val trackingNumber: String,
    val trackerId: String,
)

data class TrackingStatusResult(
    val trackingNumber: String,
    val carrier: Carrier,
    val normalizedStatus: NormalizedStatus,
    val events: List<TrackingEventData>,
    val linkedTrackingNumbers: List<String> = emptyList(),
)

data class TrackingEventData(
    val timestampEpochMillis: Long,
    val location: String?,
    val description: String,
    val normalizedStatus: NormalizedStatus,
    /** False when the provider only gave a date (e.g. Israel Post) - the UI must not display a fabricated time-of-day for these. */
    val hasTimeComponent: Boolean = true,
    val source: EventSource = EventSource.PROVIDER,
)
