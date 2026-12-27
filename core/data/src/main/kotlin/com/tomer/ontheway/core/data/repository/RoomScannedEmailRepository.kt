package com.tomer.ontheway.core.data.repository

import com.tomer.ontheway.core.data.local.dao.ScannedEmailDao
import com.tomer.ontheway.core.data.local.entity.ScannedEmailEntity
import com.tomer.ontheway.domain.repository.ScannedEmailRepository
import javax.inject.Inject

class RoomScannedEmailRepository @Inject constructor(
    private val scannedEmailDao: ScannedEmailDao,
) : ScannedEmailRepository {
    override suspend fun isScanned(messageId: String): Boolean = scannedEmailDao.isScanned(messageId)

    override suspend fun markScanned(messageId: String, userId: String, scannedAtEpochMillis: Long) {
        scannedEmailDao.insert(ScannedEmailEntity(messageId = messageId, userId = userId, scannedAtEpochMillis = scannedAtEpochMillis))
    }
}
