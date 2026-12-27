package com.tomer.ontheway.domain.model

/** Where a [TrackingEvent] came from - a provider poll, or parsed directly out of a scanned email (SPEC.md section 7, zero-cost email coverage). */
enum class EventSource {
    PROVIDER,
    EMAIL,
}
