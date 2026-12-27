package com.tomer.ontheway.domain.usecase

import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.resolver.CarrierResolver
import com.tomer.ontheway.domain.util.TimeProvider

/** FAB "Add package" (SPEC.md section 6): tracking number required, product name/store optional. */
class AddPackageManuallyUseCase(
    private val packageRepository: PackageRepository,
    private val carrierResolver: CarrierResolver,
    private val timeProvider: TimeProvider,
) {
    suspend fun add(userId: String, trackingNumber: String, productName: String?, storeId: String?): AddPackageResult {
        val normalized = trackingNumber.trim().uppercase()
        if (normalized.isBlank()) return AddPackageResult.InvalidInput
        if (packageRepository.trackingNumberExists(normalized)) return AddPackageResult.AlreadyExists

        packageRepository.create(
            userId = userId,
            productName = productName?.takeIf { it.isNotBlank() },
            storeId = storeId,
            orderNumber = null,
            productImageLocalPath = null,
            sourceEmailMessageId = null,
            createdAtEpochMillis = timeProvider.nowEpochMillis(),
            initialTrackingNumber = normalized,
            initialCarrier = carrierResolver.resolve(normalized),
        )
        return AddPackageResult.Added
    }
}

sealed interface AddPackageResult {
    data object Added : AddPackageResult
    data object AlreadyExists : AddPackageResult
    data object InvalidInput : AddPackageResult
}
