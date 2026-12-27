package com.tomer.ontheway.domain.usecase

import com.tomer.ontheway.domain.model.KnownStores
import com.tomer.ontheway.domain.model.StoreOrderReference
import com.tomer.ontheway.domain.model.Suggestion
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.SuggestionRepository
import com.tomer.ontheway.domain.util.TimeProvider

/**
 * Turns an approved [Suggestion] into a package - this is the only path by which a low-confidence
 * candidate is ever registered with the tracking provider (SPEC.md section 5.2: "goes to
 * Suggestions and awaits user approval"). A suggestion is never registered while pending.
 */
class ApproveSuggestionUseCase(
    private val packageRepository: PackageRepository,
    private val suggestionRepository: SuggestionRepository,
    private val timeProvider: TimeProvider,
) {
    suspend fun approve(userId: String, suggestion: Suggestion) {
        if (packageRepository.findByTrackingNumber(suggestion.trackingNumberValue) == null) {
            packageRepository.create(
                userId = userId,
                productName = null,
                storeId = suggestion.storeId,
                orderNumber = StoreOrderReference.orderNumberOf(suggestion.trackingNumberValue),
                productImageLocalPath = null,
                sourceEmailMessageId = suggestion.sourceEmailMessageId,
                createdAtEpochMillis = timeProvider.nowEpochMillis(),
                initialTrackingNumber = suggestion.trackingNumberValue,
                // Re-derived from storeId, not trusted from the suggestion's own (possibly stale)
                // carrier field - a suggestion created before its courier was added to KnownStores
                // (see PruneStaleSuggestionsUseCase) only ever gets storeId backfilled, never
                // carrier, so this is the one place that re-resolves the real carrier at the point
                // it actually matters: a package's tracking number carrier gates provider quota
                // conservation in RefreshTrackingUseCase.
                initialCarrier = suggestion.carrier.takeIf { it.isOrderReference }
                    ?: KnownStores.findById(suggestion.storeId)?.carrier ?: suggestion.carrier,
            )
        }
        suggestionRepository.markApproved(suggestion.id)
    }
}
