package com.tomer.ontheway.core.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A low-confidence tracking-number candidate awaiting user approval (SPEC.md section 5.2).
 * Rejected suggestions are kept (status = REJECTED, not deleted) so the same value is never
 * suggested again.
 */
@Entity(
    tableName = "suggestions",
    indices = [Index(value = ["userId", "trackingNumberValue"], unique = true)],
)
data class SuggestionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: String,
    val trackingNumberValue: String,
    val carrier: String,
    val storeId: String?,
    val sourceEmailMessageId: String,
    val snippet: String,
    val status: String,
    val createdAtEpochMillis: Long,
)

object SuggestionStatus {
    const val PENDING = "PENDING"
    const val APPROVED = "APPROVED"
    const val REJECTED = "REJECTED"
}
