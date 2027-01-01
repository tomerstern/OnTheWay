package com.tomer.ontheway.domain.usecase

import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.EventSource
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.PickupPointRepository
import com.tomer.ontheway.domain.repository.TrackingEventRepository
import com.tomer.ontheway.domain.sms.ShipmentSmsParser
import com.tomer.ontheway.domain.sms.SmsMessage
import com.tomer.ontheway.domain.sms.SmsSource
import com.tomer.ontheway.domain.tracking.TrackingEventData
import com.tomer.ontheway.domain.util.TimeProvider

/**
 * Turns shipment text messages into status updates and pickup points (SPEC.md section 4.1). A
 * message counts when it names a number the app already follows; only Israel Post's, Cheetah's,
 * HFD's and Parcel Home's may open a new package. Everything else in the inbox is ignored and never stored.
 */
class ScanSmsUseCase(
    private val smsSource: SmsSource,
    private val packageRepository: PackageRepository,
    private val trackingEventRepository: TrackingEventRepository,
    private val pickupPointRepository: PickupPointRepository,
    private val timeProvider: TimeProvider,
) {
    data class Result(val packagesCreated: Int, val statusChanges: List<PackageStatusChange>)

    suspend fun scan(userId: String, sinceEpochMillis: Long): Result {
        var created = 0
        val createdIds = mutableSetOf<Long>()
        val changes = linkedMapOf<Long, PackageStatusChange>()
        for (message in smsSource.receivedSince(sinceEpochMillis).sortedBy { it.receivedAtEpochMillis }) {
            val match = ShipmentSmsParser.parse(message) ?: continue
            var number = match.candidateNumbers.firstOrNull { packageRepository.trackingNumberExists(it) }
                ?: match.collectedLink?.let { pickupPointRepository.trackingNumberByLink(userId, it) }
            if (number == null) {
                number = match.newPackageNumber ?: continue
                createdIds += packageRepository.create(
                    userId = userId,
                    productName = null,
                    storeId = match.storeId,
                    orderNumber = null,
                    productImageLocalPath = null,
                    sourceEmailMessageId = null,
                    createdAtEpochMillis = timeProvider.nowEpochMillis(),
                    initialTrackingNumber = number,
                    initialCarrier = match.courier ?: Carrier.UNKNOWN,
                    initialNormalizedStatus = match.status,
                )
                created++
            }
            apply(userId, number, message, match)?.let { if (it.packageId !in createdIds) changes[it.packageId] = it }
        }
        return Result(created, changes.values.toList())
    }

    /** Returns the status change, if the message really moved the package on. */
    private suspend fun apply(userId: String, number: String, message: SmsMessage, match: ShipmentSmsParser.Match): PackageStatusChange? {
        val pkg = packageRepository.findByTrackingNumber(number) ?: return null
        val record = pkg.trackingNumbers.firstOrNull { it.value == number } ?: return null
        // The sender settles which carrier handles a number whose shape alone doesn't (SPEC.md section 5.1).
        if (match.courier != null && record.carrier == Carrier.UNKNOWN) {
            packageRepository.updateTrackingNumberCarrier(record.id, match.courier)
        }
        // Compared with recorded events only: a package's own last-update time starts as the moment it was added.
        val latest = trackingEventRepository.latestEvent(pkg.trackingNumbers.map { it.id })
        trackingEventRepository.appendEvents(
            record.id,
            userId,
            listOf(TrackingEventData(message.receivedAtEpochMillis, null, match.description, match.status, source = EventSource.SMS)),
        )
        match.pickup?.let {
            pickupPointRepository.saveFromSms(userId, record.id, it, message.receivedAtEpochMillis)
        }
        if (latest != null && latest.timestampEpochMillis > message.receivedAtEpochMillis) return null
        packageRepository.applyStatusUpdate(pkg.id, match.status, match.description, message.receivedAtEpochMillis)
        if (pkg.normalizedStatus == match.status) return null
        val place = match.pickup?.let { listOfNotNull(it.name, it.address).joinToString(", ") }
        return PackageStatusChange(pkg.id, pkg.productName, pkg.storeId, match.status, pickupPlace = place)
    }

    companion object {
        /** How far back the first scan looks, same as the first email scan. */
        const val INITIAL_WINDOW_MILLIS = 30L * 24 * 60 * 60 * 1000
    }
}
