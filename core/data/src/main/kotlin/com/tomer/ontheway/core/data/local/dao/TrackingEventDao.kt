package com.tomer.ontheway.core.data.local.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.tomer.ontheway.core.data.local.entity.TrackingEventEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackingEventDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(trackingEventEntity: TrackingEventEntity): Long

    @Query("SELECT * FROM tracking_events WHERE trackingNumberId = :trackingNumberId ORDER BY timestampEpochMillis DESC")
    suspend fun getForTrackingNumber(trackingNumberId: Long): List<TrackingEventEntity>

    @Query(
        """
        SELECT e.*, t.value AS trackingNumberValue FROM tracking_events e
        INNER JOIN tracking_numbers t ON t.id = e.trackingNumberId
        WHERE t.packageId = :packageId
        ORDER BY e.timestampEpochMillis DESC
        """,
    )
    fun observeForPackage(packageId: Long): Flow<List<TrackingEventWithNumber>>

    @Query("SELECT MAX(timestampEpochMillis) FROM tracking_events WHERE trackingNumberId IN (:trackingNumberIds) AND source = :source")
    suspend fun latestEventTimestamp(trackingNumberIds: List<Long>, source: String): Long?

    @Query("SELECT * FROM tracking_events WHERE trackingNumberId IN (:trackingNumberIds) ORDER BY timestampEpochMillis DESC LIMIT 1")
    suspend fun getLatestEvent(trackingNumberIds: List<Long>): TrackingEventEntity?
}

/** A [TrackingEventEntity] joined with the tracking-number value it belongs to, for the merged package timeline (SPEC.md section 10). */
data class TrackingEventWithNumber(
    @Embedded val event: TrackingEventEntity,
    val trackingNumberValue: String,
)
