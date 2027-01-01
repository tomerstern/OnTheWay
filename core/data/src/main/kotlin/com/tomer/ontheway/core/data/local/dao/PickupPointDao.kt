package com.tomer.ontheway.core.data.local.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import androidx.room.Upsert
import com.tomer.ontheway.core.data.local.entity.PickupPointEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PickupPointDao {
    @Query(
        """
        SELECT p.*, t.value AS trackingNumberValue FROM pickup_points p
        INNER JOIN tracking_numbers t ON t.id = p.trackingNumberId
        WHERE t.packageId = :packageId
        ORDER BY p.notifiedAtEpochMillis DESC LIMIT 1
        """,
    )
    fun observeForPackage(packageId: Long): Flow<PickupPointWithNumber?>

    @Query("SELECT * FROM pickup_points WHERE trackingNumberId = :trackingNumberId")
    suspend fun get(trackingNumberId: Long): PickupPointEntity?

    @Query(
        """
        SELECT t.value FROM pickup_points p INNER JOIN tracking_numbers t ON t.id = p.trackingNumberId
        WHERE p.userId = :userId AND p.confirmUrl = :link LIMIT 1
        """,
    )
    suspend fun trackingNumberByLink(userId: String, link: String): String?

    @Upsert
    suspend fun upsert(entity: PickupPointEntity)
}

data class PickupPointWithNumber(
    @Embedded val point: PickupPointEntity,
    val trackingNumberValue: String,
)
