package com.tomer.ontheway.domain.model

/** Normalized shipment status, independent of any particular tracking provider's vocabulary. */
enum class NormalizedStatus {
    INFO_RECEIVED,
    IN_TRANSIT,
    ARRIVED_IN_DESTINATION_COUNTRY,
    CUSTOMS,
    OUT_FOR_DELIVERY,
    READY_FOR_PICKUP,
    DELIVERED,
    FAILED_ATTEMPT,
    EXCEPTION,
    NOT_FOUND,
    STALE,
}
