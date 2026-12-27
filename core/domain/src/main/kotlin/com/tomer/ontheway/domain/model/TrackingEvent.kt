package com.tomer.ontheway.domain.model

/** One status event in a package's merged history across all its tracking numbers (SPEC.md section 7). */
data class TrackingEvent(
    val id: Long,
    val trackingNumberId: Long,
    val trackingNumberValue: String,
    val timestampEpochMillis: Long,
    val location: String?,
    val description: String,
    val normalizedStatus: NormalizedStatus,
    /** False when the provider only gave a date (e.g. Israel Post) - the UI must not display a fabricated time-of-day for these. */
    val hasTimeComponent: Boolean = true,
    /** Whether this came from a provider poll or was parsed directly out of a scanned email (SPEC.md section 7). */
    val source: EventSource = EventSource.PROVIDER,
)
