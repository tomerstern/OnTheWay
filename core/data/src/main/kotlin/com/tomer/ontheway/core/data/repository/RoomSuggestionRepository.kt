package com.tomer.ontheway.core.data.repository

import com.tomer.ontheway.core.data.local.dao.SuggestionDao
import com.tomer.ontheway.core.data.local.entity.SuggestionEntity
import com.tomer.ontheway.core.data.local.entity.SuggestionStatus
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.Suggestion
import com.tomer.ontheway.domain.repository.SuggestionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class RoomSuggestionRepository @Inject constructor(
    private val suggestionDao: SuggestionDao,
) : SuggestionRepository {

    override fun observePending(userId: String): Flow<List<Suggestion>> =
        suggestionDao.observePending(userId).map { entities -> entities.map { toDomain(it) } }

    override suspend fun getPending(userId: String): List<Suggestion> =
        suggestionDao.getPending(userId).map { toDomain(it) }

    override suspend fun isRejected(userId: String, value: String): Boolean = suggestionDao.isRejected(userId, value)

    override suspend fun existsPendingOrApproved(userId: String, value: String): Boolean =
        suggestionDao.existsPendingOrApproved(userId, value)

    override suspend fun getById(suggestionId: Long): Suggestion? = suggestionDao.getById(suggestionId)?.let { toDomain(it) }

    override suspend fun create(
        userId: String,
        value: String,
        carrier: Carrier,
        storeId: String?,
        sourceEmailMessageId: String,
        snippet: String,
        createdAtEpochMillis: Long,
    ): Long = suggestionDao.insert(
        SuggestionEntity(
            userId = userId,
            trackingNumberValue = value,
            carrier = carrier.name,
            storeId = storeId,
            sourceEmailMessageId = sourceEmailMessageId,
            snippet = snippet,
            status = SuggestionStatus.PENDING,
            createdAtEpochMillis = createdAtEpochMillis,
        ),
    )

    override suspend fun markApproved(suggestionId: Long) = suggestionDao.markApproved(suggestionId)

    override suspend fun markRejected(suggestionId: Long) = suggestionDao.markRejected(suggestionId)

    override suspend fun updateStoreId(suggestionId: Long, storeId: String) = suggestionDao.updateStoreId(suggestionId, storeId)

    private fun toDomain(entity: SuggestionEntity): Suggestion = Suggestion(
        id = entity.id,
        trackingNumberValue = entity.trackingNumberValue,
        carrier = runCatching { Carrier.valueOf(entity.carrier) }.getOrDefault(Carrier.UNKNOWN),
        storeId = entity.storeId,
        sourceEmailMessageId = entity.sourceEmailMessageId,
        snippet = entity.snippet,
        createdAtEpochMillis = entity.createdAtEpochMillis,
    )
}
