package com.tomer.ontheway.core.data.tracking.seventeentrack

import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.tracking.RegisteredTracker
import com.tomer.ontheway.domain.tracking.TrackingEventData
import com.tomer.ontheway.domain.tracking.TrackingProvider
import com.tomer.ontheway.domain.tracking.TrackingStatusResult
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import javax.inject.Inject

/**
 * Alternative tracking provider (SPEC.md section 7 Phase 7), switchable against Ship24 in
 * Settings. 17TRACK has no separate tracker-id concept (its v2.4 API's own "Unique Record Key" is
 * the tracking number itself, not an id it hands back) - [register] still only calls `POST
 * /track/v2.4/register` once per number (the per-shipment billing event, 1 quota per registered
 * number per the live docs), and [fetchStatus] always calls the read-only `POST
 * /track/v2.4/gettrackinfo` (the docs say it "does not initiate a new carrier fetch", i.e. it costs
 * no additional quota), passing the tracking number itself as the "trackerId" - this matches
 * [TrackingProvider]'s own documented escape hatch for a provider with no separate id concept.
 *
 * `carrier` is deliberately omitted on every request (always auto-detected) - see
 * [SeventeenTrackRegisterItem]'s doc comment for why.
 */
class SeventeenTrackProvider @Inject constructor(
    private val apiService: SeventeenTrackApiService,
) : TrackingProvider {

    override val id: String = PROVIDER_ID

    override suspend fun register(trackingNumbers: List<String>): List<RegisteredTracker> {
        if (trackingNumbers.isEmpty()) return emptyList()
        val response = apiService.register(trackingNumbers.map { SeventeenTrackRegisterItem(it) })
        val accepted = response.data?.accepted.orEmpty().map { it.number }.toSet()
        return trackingNumbers.filter { it in accepted }.map { RegisteredTracker(it, trackerId = it) }
    }

    override suspend fun fetchStatus(trackerId: String): TrackingStatusResult {
        val response = apiService.getTrackInfo(listOf(SeventeenTrackQueryItem(trackerId)))
        val accepted = response.data?.accepted.orEmpty().firstOrNull()
        val trackInfo = accepted?.track_info

        val providerEvents = trackInfo?.tracking?.providers.orEmpty()
        val events = providerEvents.flatMap { providerBlock ->
            providerBlock.events.map { event ->
                val parsed = parseDateTime(event)
                TrackingEventData(
                    timestampEpochMillis = parsed.epochMillis,
                    location = event.location,
                    description = event.description ?: "",
                    normalizedStatus = mapEventStatus(event),
                    hasTimeComponent = parsed.hasTimeComponent,
                )
            }
        }

        // A carrier handoff means more than one provider block can be present - prefer whichever
        // block's own events are the most recent, not just the first block in the list.
        val latestCourierKey = providerEvents
            .maxByOrNull { block -> block.events.maxOfOrNull { parseDateTime(it).epochMillis } ?: 0L }
            ?.provider?.key

        return TrackingStatusResult(
            trackingNumber = accepted?.number ?: trackerId,
            carrier = mapCarrier(latestCourierKey),
            normalizedStatus = mapLatestStatus(trackInfo?.latest_status?.status),
            events = events,
        )
    }

    /** Best-effort - 17TRACK's 9-value top-level status doesn't distinguish customs/destination-arrival from plain transit, unlike each event's own `stage`. */
    private fun mapLatestStatus(status: String?): NormalizedStatus = when (status) {
        "NotFound" -> NormalizedStatus.NOT_FOUND
        "InfoReceived" -> NormalizedStatus.INFO_RECEIVED
        "InTransit" -> NormalizedStatus.IN_TRANSIT
        "Expired" -> NormalizedStatus.EXCEPTION
        "AvailableForPickup" -> NormalizedStatus.READY_FOR_PICKUP
        "OutForDelivery" -> NormalizedStatus.OUT_FOR_DELIVERY
        "DeliveryFailure" -> NormalizedStatus.FAILED_ATTEMPT
        "Delivered" -> NormalizedStatus.DELIVERED
        "Exception" -> NormalizedStatus.EXCEPTION
        else -> NormalizedStatus.NOT_FOUND
    }

    /** Each event's own `stage` reuses the 9-stage milestone vocabulary - checked before the event description, which is only a fallback hint for CUSTOMS (17TRACK has no explicit customs stage). */
    private fun mapEventStatus(event: SeventeenTrackEvent): NormalizedStatus {
        if (event.description?.contains("customs", ignoreCase = true) == true) return NormalizedStatus.CUSTOMS
        return when (event.stage) {
            "InfoReceived" -> NormalizedStatus.INFO_RECEIVED
            "PickedUp", "Departure" -> NormalizedStatus.IN_TRANSIT
            "Arrival" -> NormalizedStatus.ARRIVED_IN_DESTINATION_COUNTRY
            "AvailableForPickup" -> NormalizedStatus.READY_FOR_PICKUP
            "OutForDelivery" -> NormalizedStatus.OUT_FOR_DELIVERY
            "Delivered" -> NormalizedStatus.DELIVERED
            "Returning", "Returned" -> NormalizedStatus.EXCEPTION
            else -> NormalizedStatus.IN_TRANSIT
        }
    }

    /** Best-effort - 17TRACK's full carrier dictionary (res.17track.net/asset/carrier/info/apicarrier.all.json) isn't vendored here; only codes confirmed against the live docs are mapped, everything else honestly falls back to UNKNOWN rather than guessing wrong. */
    private fun mapCarrier(carrierKey: Int?): Carrier = when (carrierKey) {
        100001 -> Carrier.DHL
        100002 -> Carrier.UPS
        100003 -> Carrier.FEDEX
        21051 -> Carrier.USPS
        9061 -> Carrier.ISRAEL_POST
        190271 -> Carrier.CAINIAO
        else -> Carrier.UNKNOWN
    }

    /** Date-only when `time_raw.time` is blank (mirrors Ship24Provider's Israel Post quirk) - the UI must not fabricate a misleading local time for these. */
    private fun parseDateTime(event: SeventeenTrackEvent): ParsedTimestamp {
        val raw = event.time_raw
        if (raw?.date != null && raw.time.isNullOrBlank()) {
            val dateOnly = runCatching { LocalDate.parse(raw.date) }.getOrNull()
            if (dateOnly != null) {
                return ParsedTimestamp(dateOnly.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), hasTimeComponent = false)
            }
        }
        val candidate = event.time_utc ?: event.time_iso
        if (candidate.isNullOrBlank()) return ParsedTimestamp(0L, hasTimeComponent = false)
        val epochMillis = runCatching { OffsetDateTime.parse(candidate).toInstant().toEpochMilli() }
            .recoverCatching { LocalDateTime.parse(candidate).toInstant(ZoneOffset.UTC).toEpochMilli() }
            .getOrDefault(0L)
        return ParsedTimestamp(epochMillis, hasTimeComponent = true)
    }

    private data class ParsedTimestamp(val epochMillis: Long, val hasTimeComponent: Boolean)

    companion object {
        const val PROVIDER_ID = "17track"

        /** The key page; it offers to sign in or register first, then returns to the key. */
        const val API_KEY_PAGE_URL = "https://admin.17track.net/api/settings"
    }
}
