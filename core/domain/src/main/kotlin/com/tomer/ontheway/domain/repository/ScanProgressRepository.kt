package com.tomer.ontheway.domain.repository

/**
 * Persists which message IDs from the *current* scan attempt still need a full fetch, so an
 * interrupted or rate-limited scan resumes where it left off instead of re-listing and
 * re-deciding everything from scratch (SPEC.md section 4). Implemented by :core:data with
 * DataStore. Empty/absent means there's no scan in progress.
 */
interface ScanProgressRepository {
    suspend fun getPendingMessageIds(userId: String): List<String>
    suspend fun setPendingMessageIds(userId: String, ids: List<String>)
    suspend fun removePendingMessageId(userId: String, id: String)

    suspend fun getTotalCount(userId: String): Int
    suspend fun setTotalCount(userId: String, total: Int)

    suspend fun clear(userId: String)
}
