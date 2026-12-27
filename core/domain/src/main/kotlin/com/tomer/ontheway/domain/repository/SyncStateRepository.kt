package com.tomer.ontheway.domain.repository

/**
 * Persists the Gmail History API's last-seen historyId and last sync time per user, so
 * [com.tomer.ontheway.domain.usecase.ScanMailboxUseCase] knows whether to run an incremental
 * or a full 30-day scan (SPEC.md section 4). Implemented by :core:data with DataStore.
 */
interface SyncStateRepository {
    suspend fun getLastHistoryId(userId: String): String?
    suspend fun setLastHistoryId(userId: String, historyId: String)
    suspend fun getLastSyncAtEpochMillis(userId: String): Long?
    suspend fun setLastSyncAtEpochMillis(userId: String, epochMillis: Long)
}
