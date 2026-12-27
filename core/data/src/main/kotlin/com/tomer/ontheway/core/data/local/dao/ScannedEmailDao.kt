package com.tomer.ontheway.core.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.tomer.ontheway.core.data.local.entity.ScannedEmailEntity

@Dao
interface ScannedEmailDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(scannedEmailEntity: ScannedEmailEntity)

    @Query("SELECT EXISTS(SELECT 1 FROM scanned_emails WHERE messageId = :messageId)")
    suspend fun isScanned(messageId: String): Boolean
}
