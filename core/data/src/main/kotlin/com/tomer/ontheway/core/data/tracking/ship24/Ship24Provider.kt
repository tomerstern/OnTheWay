package com.tomer.ontheway.core.data.tracking.ship24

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
 * Default tracking provider (SPEC.md section 7), built for Ship24's "per-shipment" plan (the free
 * tier the account is subscribed to - verified against the live OpenAPI spec, not assumed):
 * [register] only calls `POST /public/v1/trackers` to create the Tracker once and capture the
 * `trackerId` it returns; [fetchStatus] always fetches by that `trackerId` via
 * `GET /public/v1/trackers/{trackerId}/results`. Neither the combined "create and get results"
 * shortcut nor the separate per-call-only search endpoint is used - both would still work
 * functionally, but only this shape matches a per-shipment subscription's billing model, and
 * [com.tomer.ontheway.domain.usecase.RefreshTrackingUseCase] only ever calls [register] once per
 * package regardless (quota conservation must not depend on trusting the provider's own dedup).
 */
class Ship24Provider @Inject constructor(
    private val apiService: Ship24ApiService,
) : TrackingProvider {

    override val id: String = PROVIDER_ID

    override suspend fun register(trackingNumbers: List<String>): List<RegisteredTracker> =
        trackingNumbers.mapNotNull { trackingNumber ->
            val response = apiService.createTracker(Ship24TrackerCreateRequest(trackingNumber))
            response.data?.tracker?.trackerId?.let { trackerId -> RegisteredTracker(trackingNumber, trackerId) }
        }

    override suspend fun fetchStatus(trackerId: String): TrackingStatusResult {
        val response = apiService.getTrackerResults(trackerId)
        val tracking = response.data?.trackings?.firstOrNull()
        val shipment = tracking?.shipment
        val trackingNumber = tracking?.tracker?.trackingNumber
            ?: shipment?.trackingNumbers?.firstOrNull()?.tn
            ?: trackerId

        val events = tracking?.events.orEmpty().map { event ->
            val parsed = parseDateTime(event.occurrenceDatetime)
            TrackingEventData(
                timestampEpochMillis = parsed.epochMillis,
                location = event.location,
                description = event.status ?: "",
                normalizedStatus = mapNormalizedStatus(event.statusCode, event.statusMilestone),
                hasTimeComponent = parsed.hasTimeComponent,
            )
        }

        val linkedTrackingNumbers = shipment?.trackingNumbers.orEmpty()
            .map { it.tn }
            .filterNot { it.equals(trackingNumber, ignoreCase = true) }

        // courierCode is only ever exposed per-event (Ship24 has no single shipment-level field) -
        // and a carrier handoff means an older event's code can be stale, so prefer the most
        // recent event that actually has one, not just the first in the list.
        val latestCourierCode = tracking?.events.orEmpty()
            .sortedByDescending { parseDateTime(it.occurrenceDatetime).epochMillis }
            .firstNotNullOfOrNull { it.courierCode }

        return TrackingStatusResult(
            trackingNumber = trackingNumber,
            carrier = mapCarrier(latestCourierCode),
            normalizedStatus = mapNormalizedStatus(shipment?.statusCode, shipment?.statusMilestone),
            events = events,
            linkedTrackingNumbers = linkedTrackingNumbers,
        )
    }

    private fun mapNormalizedStatus(statusCode: String?, statusMilestone: String?): NormalizedStatus {
        if (statusCode == "destination_arrival") return NormalizedStatus.ARRIVED_IN_DESTINATION_COUNTRY
        if (statusCode?.startsWith("customs_") == true) return NormalizedStatus.CUSTOMS
        return when (statusMilestone) {
            "info_received" -> NormalizedStatus.INFO_RECEIVED
            "in_transit" -> NormalizedStatus.IN_TRANSIT
            "out_for_delivery" -> NormalizedStatus.OUT_FOR_DELIVERY
            "failed_attempt" -> NormalizedStatus.FAILED_ATTEMPT
            "available_for_pickup" -> NormalizedStatus.READY_FOR_PICKUP
            "delivered" -> NormalizedStatus.DELIVERED
            "exception" -> NormalizedStatus.EXCEPTION
            else -> NormalizedStatus.NOT_FOUND
        }
    }

    /** Best-effort - Ship24 doesn't publish an authoritative courierCode list; unmatched codes fall back to UNKNOWN rather than guessing wrong. */
    private fun mapCarrier(courierCode: String?): Carrier = when (courierCode?.lowercase()) {
        "ups" -> Carrier.UPS
        "fedex" -> Carrier.FEDEX
        "dhl", "dhl-express" -> Carrier.DHL
        "usps", "us-post" -> Carrier.USPS
        "amazon", "amazon-logistics" -> Carrier.AMAZON_LOGISTICS
        "cainiao", "cainiao-global" -> Carrier.CAINIAO
        "yanwen" -> Carrier.YANWEN
        "israel-post", "il-post" -> Carrier.ISRAEL_POST
        else -> Carrier.UNKNOWN
    }

    /** Israel Post (and some other couriers) return a bare date with no time-of-day - [ParsedTimestamp.hasTimeComponent] tells the UI not to fabricate one. */
    private fun parseDateTime(raw: String?): ParsedTimestamp {
        if (raw.isNullOrBlank()) return ParsedTimestamp(0L, hasTimeComponent = false)
        val dateOnly = runCatching { LocalDate.parse(raw) }.getOrNull()
        if (dateOnly != null) {
            return ParsedTimestamp(dateOnly.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), hasTimeComponent = false)
        }
        val epochMillis = runCatching { OffsetDateTime.parse(raw).toInstant().toEpochMilli() }
            .recoverCatching { LocalDateTime.parse(raw).toInstant(ZoneOffset.UTC).toEpochMilli() }
            .getOrDefault(0L)
        return ParsedTimestamp(epochMillis, hasTimeComponent = true)
    }

    private data class ParsedTimestamp(val epochMillis: Long, val hasTimeComponent: Boolean)

    companion object {
        const val PROVIDER_ID = "ship24"

        /** The sign-up form; the key itself appears after choosing a plan. */
        const val API_KEY_PAGE_URL = "https://dashboard.ship24.com/signup"
    }
}
