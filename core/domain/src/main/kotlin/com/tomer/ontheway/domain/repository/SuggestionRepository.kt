package com.tomer.ontheway.domain.repository

import com.tomer.ontheway.domain.model.Carrier
import kotlinx.coroutines.flow.Flow

/**
 * Implemented by :core:data with Room. Rejected suggestions are kept (not deleted) so
 * [isRejected] can prevent re-suggesting the same value (SPEC.md section 5.2).
 */
interface SuggestionRepository {
    fun observePending(userId: String): Flow<List<com.tomer.ontheway.domain.model.Suggestion>>

    /** One-shot fetch, for a use case (unlike [observePending]) that just needs the current list once. */
    suspend fun getPending(userId: String): List<com.tomer.ontheway.domain.model.Suggestion>

    suspend fun isRejected(userId: String, value: String): Boolean
    suspend fun existsPendingOrApproved(userId: String, value: String): Boolean

    /** For a notification's deep link / approve-reject actions, which only carry a suggestion id. */
    suspend fun getById(suggestionId: Long): com.tomer.ontheway.domain.model.Suggestion?

    /** Returns the new suggestion's id. */
    suspend fun create(
        userId: String,
        value: String,
        carrier: Carrier,
        storeId: String?,
        sourceEmailMessageId: String,
        snippet: String,
        createdAtEpochMillis: Long,
    ): Long

    /** Marks the suggestion approved - the caller is responsible for creating the resulting package (see [com.tomer.ontheway.domain.usecase.ApproveSuggestionUseCase]), never registering it with the tracking provider until this point (SPEC.md section 5.2). */
    suspend fun markApproved(suggestionId: Long)

    /** Marks the suggestion rejected - kept so [isRejected] can suppress it forever. */
    suspend fun markRejected(suggestionId: Long)

    /** Corrects a pending suggestion's store/carrier attribution after the fact (see [com.tomer.ontheway.domain.usecase.PruneStaleSuggestionsUseCase]) - a store added to [com.tomer.ontheway.domain.model.KnownStores] after this suggestion was created doesn't retroactively relabel it otherwise. */
    suspend fun updateStoreId(suggestionId: Long, storeId: String)
}
