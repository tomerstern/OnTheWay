package com.tomer.ontheway.core.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** One status event in a tracking number's history (SPEC.md section 7: "full history"). */
@Entity(
    tableName = "tracking_events",
    foreignKeys = [
        ForeignKey(
            entity = TrackingNumberEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackingNumberId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("trackingNumberId"),
        Index(value = ["trackingNumberId", "timestampEpochMillis", "description"], unique = true),
    ],
)
data class TrackingEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: String,
    val trackingNumberId: Long,
    val timestampEpochMillis: Long,
    val location: String?,
    val description: String,
    val normalizedStatus: String,
    @ColumnInfo(defaultValue = "1") val hasTimeComponent: Boolean = true,
    /** "PROVIDER" or "EMAIL" (SPEC.md section 7) - a provider poll vs. parsed directly out of a scanned email. */
    @ColumnInfo(defaultValue = "PROVIDER") val source: String = "PROVIDER",
)
