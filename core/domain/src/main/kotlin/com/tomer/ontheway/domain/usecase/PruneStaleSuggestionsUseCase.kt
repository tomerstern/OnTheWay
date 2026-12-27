package com.tomer.ontheway.domain.usecase

import com.tomer.ontheway.domain.detection.ContextKeywords
import com.tomer.ontheway.domain.detection.StoreMatcher
import com.tomer.ontheway.domain.detection.TrackingNoiseFilter
import com.tomer.ontheway.domain.detection.TrackingPatterns
import com.tomer.ontheway.domain.repository.SuggestionRepository

/**
 * Re-evaluates already-stored pending suggestions against the current noise/attribution rules
 * ([TrackingNoiseFilter], [ContextKeywords], [StoreMatcher]) and corrects ones that no longer
 * match - needed because those rules tightened, or [com.tomer.ontheway.domain.model.KnownStores]
 * gained a new entry, after some suggestions were already created by an earlier scan; a code fix
 * alone doesn't change what a previous scan already persisted. Run after every scan
 * ([ScanMailboxUseCase]), same as [EnrichPackageDetailsUseCase]. Rejecting (not deleting) reuses
 * [SuggestionRepository.isRejected] so a pruned value is never re-suggested by a future scan
 * either.
 */
class PruneStaleSuggestionsUseCase(
    private val suggestionRepository: SuggestionRepository,
) {
    suspend fun prune(userId: String) {
        for (suggestion in suggestionRepository.getPending(userId)) {
            // An order awaiting approval isn't a number match, so none of the number rules apply to it.
            if (suggestion.carrier.isOrderReference) continue
            if (isNoise(suggestion.trackingNumberValue, suggestion.snippet, suggestion.storeId)) {
                suggestionRepository.markRejected(suggestion.id)
                continue
            }
            // A carrier (e.g. Bar Ltd) added to KnownStores after this suggestion was created -
            // its snippet already names the carrier, but storeId was never set retroactively.
            if (suggestion.storeId == null) {
                StoreMatcher.matchCarrierInText(suggestion.snippet)?.let { store ->
                    suggestionRepository.updateStoreId(suggestion.id, store.id)
                }
            }
        }
    }

    private fun isNoise(value: String, snippet: String, storeId: String?): Boolean {
        val pattern = TrackingPatterns.match(value) ?: return false
        val hasPositiveContext = ContextKeywords.containsPositive(snippet)
        if (TrackingNoiseFilter.isBareAmbiguousDigitNoise(value, pattern, hasPositiveContext)) return true
        // Same recognized-sender/mentioned-carrier exceptions as the live detector (see
        // DefaultTrackingNumberDetector.merge and TrackingNoiseFilter.isUnrecognizedLongNumericNoise) -
        // a known store's own ambiguous order number, and a snippet that already names a real
        // carrier, are both legitimate even with no formal tracking-context phrase nearby.
        val hasKnownSender = storeId != null
        val mentionsKnownCarrier = StoreMatcher.matchCarrierInText(snippet) != null
        val hasShippingSignal = hasPositiveContext || mentionsKnownCarrier
        if (TrackingNoiseFilter.isUnrecognizedLongNumericNoise(value, pattern, hasKnownSender, hasShippingSignal)) return true
        return ContextKeywords.containsNegative(snippet)
    }
}
