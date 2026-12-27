package com.tomer.ontheway.core.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.tomer.ontheway.core.data.local.entity.PackageEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PackageDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(packageEntity: PackageEntity): Long

    @Update
    suspend fun update(packageEntity: PackageEntity)

    @Query("SELECT * FROM packages WHERE userId = :userId AND isArchived = 0 ORDER BY lastUpdateAtEpochMillis DESC")
    fun observeActive(userId: String): Flow<List<PackageEntity>>

    // archivedAtEpochMillis DESC puts the most-recently-archived package first; SQLite sorts NULL
    // last in a DESC ordering, so a package archived before this column existed (archivedAtEpochMillis
    // still null) falls after every freshly-archived one, broken by lastUpdateAtEpochMillis DESC.
    @Query("SELECT * FROM packages WHERE userId = :userId AND isArchived = 1 ORDER BY archivedAtEpochMillis DESC, lastUpdateAtEpochMillis DESC")
    fun observeArchived(userId: String): Flow<List<PackageEntity>>

    @Query("SELECT * FROM packages WHERE id = :id")
    fun observeById(id: Long): Flow<PackageEntity?>

    @Query("SELECT * FROM packages WHERE id = :id")
    suspend fun getById(id: Long): PackageEntity?

    @Query("SELECT * FROM packages WHERE userId = :userId AND isArchived = 0")
    suspend fun getAllActive(userId: String): List<PackageEntity>

    @Query("SELECT * FROM packages WHERE userId = :userId")
    suspend fun getAll(userId: String): List<PackageEntity>

    @Query("SELECT * FROM packages WHERE userId = :userId AND storeId = :storeId AND orderNumber = :orderNumber LIMIT 1")
    suspend fun findByOrderNumber(userId: String, storeId: String, orderNumber: String): PackageEntity?

    @Query(
        """
        SELECT p.* FROM packages p
        INNER JOIN tracking_numbers t ON t.packageId = p.id
        WHERE t.value = :value
        LIMIT 1
        """,
    )
    suspend fun findByTrackingNumberValue(value: String): PackageEntity?

    @Query(
        """
        SELECT * FROM packages
        WHERE userId = :userId AND isArchived = 0
        AND ((productName IS NULL OR productName = '') OR productImageLocalPath IS NULL)
        """,
    )
    suspend fun getIncomplete(userId: String): List<PackageEntity>

    @Query("UPDATE packages SET productName = :productName WHERE id = :id")
    suspend fun updateProductName(id: Long, productName: String)

    @Query("UPDATE packages SET isRegisteredForTracking = 1 WHERE id = :id")
    suspend fun markRegisteredForTracking(id: Long)

    @Query("UPDATE packages SET normalizedStatus = :normalizedStatus, lastUpdateDescription = :lastUpdateDescription, lastUpdateAtEpochMillis = :lastUpdateAtEpochMillis WHERE id = :id")
    suspend fun applyStatusUpdate(id: Long, normalizedStatus: String, lastUpdateDescription: String?, lastUpdateAtEpochMillis: Long)

    @Query("UPDATE packages SET isStale = 1, normalizedStatus = 'STALE' WHERE id = :id")
    suspend fun markStale(id: Long)

    @Query("UPDATE packages SET isStale = 0 WHERE id = :id")
    suspend fun resumeTracking(id: Long)

    // Sets archivedAtEpochMillis (not lastUpdateAtEpochMillis - see PackageEntity.archivedAtEpochMillis
    // kdoc) so a just-archived package sorts to the top of observeArchived without touching the
    // "last real status update" field the card actually displays.
    @Query("UPDATE packages SET isArchived = 1, archivedAtEpochMillis = :archivedAtEpochMillis WHERE id = :id")
    suspend fun archive(id: Long, archivedAtEpochMillis: Long)

    @Query("UPDATE packages SET isArchived = 0, archivedAtEpochMillis = NULL WHERE id = :id")
    suspend fun unarchive(id: Long)

    @Query("DELETE FROM packages WHERE id = :id")
    suspend fun deleteById(id: Long)
}
