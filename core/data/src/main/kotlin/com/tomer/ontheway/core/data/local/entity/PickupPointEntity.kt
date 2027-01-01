package com.tomer.ontheway.core.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/** Where one tracking number is waiting to be collected (SPEC.md section 4.1). A newer message about the same number replaces it. */
@Entity(
    tableName = "pickup_points",
    foreignKeys = [
        ForeignKey(
            entity = TrackingNumberEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackingNumberId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class PickupPointEntity(
    @PrimaryKey val trackingNumberId: Long,
    val userId: String,
    val name: String,
    val address: String?,
    val shelfCode: String?,
    val notifiedAtEpochMillis: Long,
    /** The rest comes from Israel Post's website and is null until that page was read. "yyyy-MM-dd". */
    val collectBy: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    /** [com.tomer.ontheway.domain.model.OpeningHours.encode]. Parcel Home's comes with its text message. */
    val openingHours: String? = null,
    val detailsFetchedAtEpochMillis: Long? = null,
    /** From the text message, like [name] - the link that reports the package as collected. */
    val confirmUrl: String? = null,
    /** [com.tomer.ontheway.domain.model.Carrier] name of whoever sent the message. */
    @ColumnInfo(defaultValue = "ISRAEL_POST") val courier: String = "ISRAEL_POST",
)
