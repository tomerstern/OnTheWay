package com.tomer.ontheway.domain.model

/** Where a [TrackingEvent] came from - a provider poll, or parsed directly out of a scanned email or text message (SPEC.md section 7, zero-quota coverage). */
enum class EventSource {
    PROVIDER,
    EMAIL,
    SMS,
}
