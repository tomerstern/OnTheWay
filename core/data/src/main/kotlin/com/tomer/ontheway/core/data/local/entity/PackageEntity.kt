package com.tomer.ontheway.core.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** A tracked shipment. Every entity carries [userId] even for the single-user phase 1 (SPEC.md section 11). */
@Entity(tableName = "packages")
data class PackageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: String,
    /** Null when nothing could be extracted - never the sender/store name or raw subject; the UI shows a placeholder instead. */
    val productName: String?,
    val storeId: String?,
    val orderNumber: String?,
    val productImageLocalPath: String?,
    val normalizedStatus: String,
    @ColumnInfo(defaultValue = "0") val isArchived: Boolean = false,
    @ColumnInfo(defaultValue = "0") val isStale: Boolean = false,
    val createdAtEpochMillis: Long,
    val lastUpdateAtEpochMillis: Long,
    val lastUpdateDescription: String?,
    val sourceEmailMessageId: String?,
    @ColumnInfo(defaultValue = "0") val isRegisteredForTracking: Boolean = false,
    /** A store's own tracking page, for a package with no real carrier tracking number (e.g. an Amazon order). */
    val externalTrackingUrl: String? = null,
    /**
     * When this package was archived - sort key for [com.tomer.ontheway.core.data.local.dao.PackageDao.observeArchived]
     * only, never shown in the UI. Deliberately separate from [lastUpdateAtEpochMillis], which means
     * "last real status update" and is displayed on the card - archiving must not touch that field,
     * or a later restore would show a fake recent update time and the package could jump to the top
     * of the active list it didn't earn. Null for a never-archived package, and for one archived
     * before this column existed (those sort after every freshly-archived one, oldest-first, via
     * `ORDER BY archivedAtEpochMillis DESC` putting SQLite's NULL last).
     */
    val archivedAtEpochMillis: Long? = null,
)
