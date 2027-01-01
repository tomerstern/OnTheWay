package com.tomer.ontheway.domain.usecase

import com.tomer.ontheway.domain.model.KnownStores
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.StoreCategory
import com.tomer.ontheway.domain.model.StoreOrderReference
import com.tomer.ontheway.domain.model.Suggestion
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.SuggestionRepository

/**
 * The other way to approve a [Suggestion]: its number joins a package the user picked instead of
 * opening a new one (SPEC.md section 5.2). Follows the same rules as adding a number in Details.
 */
class LinkSuggestionToPackageUseCase(
    private val addTrackingNumberToPackageUseCase: AddTrackingNumberToPackageUseCase,
    private val packageRepository: PackageRepository,
    private val suggestionRepository: SuggestionRepository,
) {
    suspend fun link(userId: String, suggestion: Suggestion, pkg: Package) {
        val added = addTrackingNumberToPackageUseCase.add(userId, pkg, suggestion.trackingNumberValue, suggestion.resolvedCarrier())
        if (added == AddTrackingNumberResult.Added) {
            // Only what the package is missing; nothing it already has is replaced.
            val orderNumber = StoreOrderReference.orderNumberOf(suggestion.trackingNumberValue).takeIf { pkg.orderNumber == null }
            val storeId = suggestion.storeId.takeIf { pkg.storeId == null && KnownStores.findById(it)?.category == StoreCategory.STORE }
            if (orderNumber != null || storeId != null) {
                packageRepository.updateDetails(pkg.id, productName = null, storeId = storeId, orderNumber = orderNumber, productImageLocalPath = null)
            }
        }
        suggestionRepository.markApproved(suggestion.id)
    }
}
