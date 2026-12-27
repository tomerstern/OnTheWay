package com.tomer.ontheway.domain.repository

/** Implemented by :core:data with Room. An already-scanned message is never scanned again (SPEC.md section 4). */
interface ScannedEmailRepository {
    suspend fun isScanned(messageId: String): Boolean
    suspend fun markScanned(messageId: String, userId: String, scannedAtEpochMillis: Long)
}
