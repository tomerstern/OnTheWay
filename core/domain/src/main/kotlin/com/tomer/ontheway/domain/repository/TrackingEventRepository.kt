package com.tomer.ontheway.domain.repository

import com.tomer.ontheway.domain.model.EventSource
import com.tomer.ontheway.domain.model.TrackingEvent
import com.tomer.ontheway.domain.tracking.TrackingEventData
import kotlinx.coroutines.flow.Flow

/** Implemented by :core:data with Room. Events are never deleted - history is append-only (SPEC.md section 7). */
interface TrackingEventRepository {
    fun observeForPackage(packageId: Long): Flow<List<TrackingEvent>>

    /** Inserts any of [events] not already stored for this tracking number (dedup by timestamp+description). */
    suspend fun appendEvents(trackingNumberId: Long, userId: String, events: List<TrackingEventData>)

    /** The most recent event timestamp of [source] across any of [trackingNumberIds], or null if there is none - used by [com.tomer.ontheway.domain.usecase.RefreshTrackingUseCase] to decide whether a package is still covered by email updates. */
    suspend fun latestEventTimestamp(trackingNumberIds: List<Long>, source: EventSource): Long?

    /**
     * The single most recent event (any source) across any of [trackingNumberIds], or null if
     * there is none. [com.tomer.ontheway.domain.usecase.RefreshTrackingUseCase] uses this - not
     * just the events a single provider fetch just returned - to pick the package's displayed
     * status, so an EMAIL-sourced event already recorded as newer (SPEC.md section 7's zero-quota
     * email updates) is never regressed back to a staler status by a provider whose own fetched
     * history hasn't caught up yet.
     */
    suspend fun latestEvent(trackingNumberIds: List<Long>): TrackingEventData?
}
