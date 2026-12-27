package com.tomer.ontheway.core.data.tracking.seventeentrack

import kotlinx.serialization.Serializable

/**
 * 17TRACK API v2.4 request/response shapes (SPEC.md section 7 Phase 7), verified against the live
 * docs at plus.17track.net/docs/api-reference/v2.4 - `carrier` is deliberately omitted on every
 * request here (always auto-detected): this project's own [com.tomer.ontheway.domain.resolver.CarrierResolver]
 * already does pattern-based detection independently, and guessing a wrong numeric carrier code
 * would make auto-detection *worse*, not better (the docs only document a handful of codes, not an
 * exhaustive list). Unlike Ship24, 17TRACK has no separate tracker id - the identity of a
 * registered shipment is the tracking number itself, so [SeventeenTrackProvider] uses the tracking
 * number as its own "tracker id" (the domain interface's documented escape hatch for exactly this case).
 */
@Serializable
data class SeventeenTrackRegisterItem(val number: String)

@Serializable
data class SeventeenTrackRegisterResponse(val code: Int = -1, val data: SeventeenTrackRegisterData? = null)

@Serializable
data class SeventeenTrackRegisterData(
    val accepted: List<SeventeenTrackAccepted> = emptyList(),
    val rejected: List<SeventeenTrackRejected> = emptyList(),
)

@Serializable
data class SeventeenTrackAccepted(val number: String, val carrier: Int? = null)

@Serializable
data class SeventeenTrackRejected(val number: String, val carrier: Int? = null, val error: SeventeenTrackError? = null)

@Serializable
data class SeventeenTrackError(val code: Int? = null, val message: String? = null)

@Serializable
data class SeventeenTrackQueryItem(val number: String)

@Serializable
data class SeventeenTrackGetTrackInfoResponse(val code: Int = -1, val data: SeventeenTrackTrackInfoData? = null)

@Serializable
data class SeventeenTrackTrackInfoData(
    val accepted: List<SeventeenTrackAcceptedTrack> = emptyList(),
    val rejected: List<SeventeenTrackRejected> = emptyList(),
)

@Serializable
data class SeventeenTrackAcceptedTrack(
    val number: String,
    val carrier: Int? = null,
    val track_info: SeventeenTrackTrackInfo? = null,
)

@Serializable
data class SeventeenTrackTrackInfo(
    val latest_status: SeventeenTrackLatestStatus? = null,
    val tracking: SeventeenTrackTracking? = null,
)

@Serializable
data class SeventeenTrackLatestStatus(val status: String? = null, val sub_status: String? = null)

@Serializable
data class SeventeenTrackTracking(val providers: List<SeventeenTrackProviderEvents> = emptyList())

@Serializable
data class SeventeenTrackProviderEvents(
    val provider: SeventeenTrackProviderInfo? = null,
    val events: List<SeventeenTrackEvent> = emptyList(),
)

@Serializable
data class SeventeenTrackProviderInfo(val key: Int? = null, val name: String? = null)

@Serializable
data class SeventeenTrackEvent(
    val time_iso: String? = null,
    val time_utc: String? = null,
    val time_raw: SeventeenTrackRawTime? = null,
    val description: String? = null,
    val location: String? = null,
    val stage: String? = null,
    val sub_status: String? = null,
)

@Serializable
data class SeventeenTrackRawTime(val date: String? = null, val time: String? = null, val timezone: String? = null)
