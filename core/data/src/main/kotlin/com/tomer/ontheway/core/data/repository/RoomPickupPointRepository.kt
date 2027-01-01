package com.tomer.ontheway.core.data.repository

import com.tomer.ontheway.core.data.local.dao.PickupPointDao
import com.tomer.ontheway.core.data.local.dao.PickupPointWithNumber
import com.tomer.ontheway.core.data.local.entity.PickupPointEntity
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.OpeningHours
import com.tomer.ontheway.domain.model.PickupPoint
import com.tomer.ontheway.domain.model.PickupPointDetails
import com.tomer.ontheway.domain.repository.PickupPointRepository
import com.tomer.ontheway.domain.sms.ShipmentSmsParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class RoomPickupPointRepository @Inject constructor(
    private val dao: PickupPointDao,
) : PickupPointRepository {

    override fun observeForPackage(packageId: Long): Flow<PickupPoint?> = dao.observeForPackage(packageId).map { it?.toDomain() }

    override suspend fun saveFromSms(
        userId: String,
        trackingNumberId: Long,
        pickup: ShipmentSmsParser.Pickup,
        notifiedAtEpochMillis: Long,
    ) {
        val existing = dao.get(trackingNumberId)
        if (existing != null && existing.notifiedAtEpochMillis > notifiedAtEpochMillis) return
        val samePlace = existing != null && existing.name == pickup.name && existing.address == pickup.address
        val base = existing?.takeIf { samePlace } ?: PickupPointEntity(
            trackingNumberId = trackingNumberId,
            userId = userId,
            name = pickup.name,
            address = pickup.address,
            shelfCode = pickup.shelfCode,
            notifiedAtEpochMillis = notifiedAtEpochMillis,
        )
        dao.upsert(
            base.copy(
                shelfCode = pickup.shelfCode,
                confirmUrl = pickup.confirmUrl,
                courier = pickup.courier.name,
                openingHours = pickup.hours?.encode() ?: base.openingHours,
                notifiedAtEpochMillis = notifiedAtEpochMillis,
            ),
        )
    }

    override suspend fun trackingNumberByLink(userId: String, link: String): String? = dao.trackingNumberByLink(userId, link)

    override suspend fun saveDetails(trackingNumberId: Long, details: PickupPointDetails, fetchedAtEpochMillis: Long) {
        val existing = dao.get(trackingNumberId) ?: return
        dao.upsert(
            existing.copy(
                collectBy = details.collectBy ?: existing.collectBy,
                latitude = details.latitude ?: existing.latitude,
                longitude = details.longitude ?: existing.longitude,
                openingHours = details.hours?.encode() ?: existing.openingHours,
                detailsFetchedAtEpochMillis = fetchedAtEpochMillis,
            ),
        )
    }

    private fun PickupPointWithNumber.toDomain() = PickupPoint(
        trackingNumberId = point.trackingNumberId,
        trackingNumberValue = trackingNumberValue,
        name = point.name,
        address = point.address,
        shelfCode = point.shelfCode,
        notifiedAtEpochMillis = point.notifiedAtEpochMillis,
        confirmUrl = point.confirmUrl,
        // Hours without a fetch time came with the text message.
        details = if (point.detailsFetchedAtEpochMillis != null || point.openingHours != null) {
            PickupPointDetails(point.collectBy, point.latitude, point.longitude, point.openingHours?.let(OpeningHours::decode))
        } else {
            null
        },
        detailsFetchedAtEpochMillis = point.detailsFetchedAtEpochMillis,
        courier = Carrier.entries.firstOrNull { it.name == point.courier } ?: Carrier.ISRAEL_POST,
    )
}
