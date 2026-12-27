package com.tomer.ontheway.core.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Marks a Gmail message as already scanned so it's never processed twice (SPEC.md section 4). */
@Entity(tableName = "scanned_emails")
data class ScannedEmailEntity(
    @PrimaryKey val messageId: String,
    val userId: String,
    val scannedAtEpochMillis: Long,
)
