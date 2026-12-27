package com.tomer.ontheway.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.Suggestion
import com.tomer.ontheway.domain.repository.SuggestionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

private const val USER_ID = "user-1"

/**
 * Covers the retroactive cleanup pass that removes suggestions created before the noise rules in
 * [com.tomer.ontheway.domain.detection.TrackingNoiseFilter] existed - see the real-world Amazon
 * examples in [com.tomer.ontheway.domain.detection.DefaultTrackingNumberDetectorTest].
 */
class PruneStaleSuggestionsUseCaseTest {

    @Test
    fun `a bare 9-10 digit suggestion with no positive context in its snippet is rejected`() = runTest {
        val repo = FakeSuggestionRepository()
        repo.add(Suggestion(1L, "201889920", Carrier.UNKNOWN, null, "msg-1", "?ie=UTF8&nodeId=201889920&orderID=123", 0L))
        repo.add(Suggestion(2L, "5856181011", Carrier.DHL, null, "msg-2", "?node=5856181011&locale=en", 0L))

        PruneStaleSuggestionsUseCase(repo).prune(USER_ID)

        assertThat(repo.rejectedIds).containsExactly(1L, 2L)
    }

    @Test
    fun `a suggestion whose snippet has negative context is rejected`() = runTest {
        val repo = FakeSuggestionRepository()
        repo.add(Suggestion(3L, "981081226", Carrier.UNKNOWN, null, "msg-3", "Ship to: P.O. Box 8226, Seattle, WA 981081226", 0L))

        PruneStaleSuggestionsUseCase(repo).prune(USER_ID)

        assertThat(repo.rejectedIds).containsExactly(3L)
    }

    @Test
    fun `a suggestion with real tracking context in its snippet is left pending`() = runTest {
        val repo = FakeSuggestionRepository()
        repo.add(Suggestion(4L, "201889920", Carrier.UNKNOWN, null, "msg-4", "Your tracking number is 201889920.", 0L))

        PruneStaleSuggestionsUseCase(repo).prune(USER_ID)

        assertThat(repo.rejectedIds).isEmpty()
    }

    @Test
    fun `a distinctive-pattern suggestion is never pruned by the bare-digit rule`() = runTest {
        val repo = FakeSuggestionRepository()
        repo.add(Suggestion(5L, "TBA123456789012", Carrier.AMAZON_LOGISTICS, null, "msg-5", "no context at all", 0L))

        PruneStaleSuggestionsUseCase(repo).prune(USER_ID)

        assertThat(repo.rejectedIds).isEmpty()
    }

    @Test
    fun `a suggestion whose snippet names a carrier added to KnownStores after it was created gets its storeId corrected`() = runTest {
        // Anonymized from a real "בר הפצה" (Bar Ltd) suggestion created before that courier was
        // added to KnownStores: carrier was guessed FEDEX from the bare-digit shape and storeId was
        // left null, but the snippet already said "בר כל הארץ" - prune() must backfill storeId now.
        val repo = FakeSuggestionRepository()
        repo.add(Suggestion(6L, "104739285162", Carrier.FEDEX, null, "msg-6", " משלוח 104739285162 באמצעות חברת השליחויות בר כל הארץ ", 0L))

        PruneStaleSuggestionsUseCase(repo).prune(USER_ID)

        assertThat(repo.rejectedIds).isEmpty()
        assertThat(repo.updatedStoreIds).containsEntry(6L, "bar_ltd")
    }

    private class FakeSuggestionRepository : SuggestionRepository {
        private val pending = mutableListOf<Suggestion>()
        val rejectedIds = mutableListOf<Long>()
        val updatedStoreIds = mutableMapOf<Long, String>()

        fun add(suggestion: Suggestion) {
            pending += suggestion
        }

        override fun observePending(userId: String): Flow<List<Suggestion>> = flowOf(pending)
        override suspend fun getPending(userId: String): List<Suggestion> = pending.toList()
        override suspend fun isRejected(userId: String, value: String): Boolean = false
        override suspend fun existsPendingOrApproved(userId: String, value: String): Boolean = false
        override suspend fun getById(suggestionId: Long): Suggestion? = pending.find { it.id == suggestionId }

        override suspend fun create(
            userId: String,
            value: String,
            carrier: Carrier,
            storeId: String?,
            sourceEmailMessageId: String,
            snippet: String,
            createdAtEpochMillis: Long,
        ): Long = 0L

        override suspend fun markApproved(suggestionId: Long) = Unit

        override suspend fun markRejected(suggestionId: Long) {
            rejectedIds += suggestionId
        }

        override suspend fun updateStoreId(suggestionId: Long, storeId: String) {
            updatedStoreIds[suggestionId] = storeId
        }
    }
}
