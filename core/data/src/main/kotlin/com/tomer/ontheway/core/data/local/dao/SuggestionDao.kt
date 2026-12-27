package com.tomer.ontheway.core.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.tomer.ontheway.core.data.local.entity.SuggestionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SuggestionDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(suggestionEntity: SuggestionEntity): Long

    @Update
    suspend fun update(suggestionEntity: SuggestionEntity)

    @Query("SELECT * FROM suggestions WHERE userId = :userId AND status = 'PENDING' ORDER BY createdAtEpochMillis DESC")
    fun observePending(userId: String): Flow<List<SuggestionEntity>>

    @Query("SELECT * FROM suggestions WHERE userId = :userId AND status = 'PENDING' ORDER BY createdAtEpochMillis DESC")
    suspend fun getPending(userId: String): List<SuggestionEntity>

    @Query("SELECT * FROM suggestions WHERE id = :id")
    suspend fun getById(id: Long): SuggestionEntity?

    /** Every row regardless of status - used only by [com.tomer.ontheway.core.data.privacy.SnippetPrivacyCleanup]. */
    @Query("SELECT * FROM suggestions")
    suspend fun getAll(): List<SuggestionEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM suggestions WHERE userId = :userId AND trackingNumberValue = :value AND status = 'REJECTED')")
    suspend fun isRejected(userId: String, value: String): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM suggestions WHERE userId = :userId AND trackingNumberValue = :value AND status IN ('PENDING', 'APPROVED'))")
    suspend fun existsPendingOrApproved(userId: String, value: String): Boolean

    @Query("UPDATE suggestions SET status = 'APPROVED' WHERE id = :id")
    suspend fun markApproved(id: Long)

    @Query("UPDATE suggestions SET status = 'REJECTED' WHERE id = :id")
    suspend fun markRejected(id: Long)

    @Query("UPDATE suggestions SET storeId = :storeId WHERE id = :id")
    suspend fun updateStoreId(id: Long, storeId: String)
}
