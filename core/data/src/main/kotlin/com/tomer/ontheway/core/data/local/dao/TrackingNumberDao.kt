package com.tomer.ontheway.core.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.tomer.ontheway.core.data.local.entity.TrackingNumberEntity

@Dao
interface TrackingNumberDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(trackingNumberEntity: TrackingNumberEntity): Long

    @Query("SELECT * FROM tracking_numbers WHERE packageId = :packageId")
    suspend fun getForPackage(packageId: Long): List<TrackingNumberEntity>

    @Query("SELECT * FROM tracking_numbers WHERE value = :value LIMIT 1")
    suspend fun getByValue(value: String): TrackingNumberEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM tracking_numbers WHERE value = :value)")
    suspend fun exists(value: String): Boolean

    @Query("UPDATE tracking_numbers SET trackerId = :trackerId, trackingProviderId = :providerId WHERE id = :id")
    suspend fun setTrackerId(id: Long, providerId: String, trackerId: String)

    @Query("UPDATE tracking_numbers SET carrier = :carrier WHERE id = :id")
    suspend fun updateCarrier(id: Long, carrier: String)
}
