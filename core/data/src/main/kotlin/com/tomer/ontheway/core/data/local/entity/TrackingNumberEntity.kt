package com.tomer.ontheway.core.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One tracking number linked to a [PackageEntity]. A package can hold several (carrier handoffs,
 * SPEC.md section 7), so this is a separate table rather than a column on the package.
 */
@Entity(
    tableName = "tracking_numbers",
    foreignKeys = [
        ForeignKey(
            entity = PackageEntity::class,
            parentColumns = ["id"],
            childColumns = ["packageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("packageId"), Index(value = ["value"], unique = true)],
)
data class TrackingNumberEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: String,
    val packageId: Long,
    val value: String,
    val carrier: String,
    val addedAtEpochMillis: Long,
    /** The tracking provider's own id for this number (SPEC.md section 7, per-shipment quota conservation) - null until [com.tomer.ontheway.domain.tracking.TrackingProvider.register] has been called for it. */
    val trackerId: String? = null,
    /** Which [com.tomer.ontheway.domain.tracking.TrackingProvider.id] issued [trackerId] - set together with it, never changed afterward (see [com.tomer.ontheway.domain.tracking.TrackingProviderRegistry]). */
    val trackingProviderId: String? = null,
)
