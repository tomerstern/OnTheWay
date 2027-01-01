package com.tomer.ontheway.domain.repository

import com.tomer.ontheway.domain.model.PickupPoint
import com.tomer.ontheway.domain.model.PickupPointDetails
import com.tomer.ontheway.domain.sms.ShipmentSmsParser
import kotlinx.coroutines.flow.Flow

/** Implemented by :core:data with Room. */
interface PickupPointRepository {
    /** The latest pickup point announced for any of the package's tracking numbers. */
    fun observeForPackage(packageId: Long): Flow<PickupPoint?>

    /** Stores what a text message said. Website details already stored are kept while the place stays the same. */
    suspend fun saveFromSms(userId: String, trackingNumberId: Long, pickup: ShipmentSmsParser.Pickup, notifiedAtEpochMillis: Long)

    /** The tracking number whose pickup message carried [link]. */
    suspend fun trackingNumberByLink(userId: String, link: String): String?

    suspend fun saveDetails(trackingNumberId: Long, details: PickupPointDetails, fetchedAtEpochMillis: Long)
}
