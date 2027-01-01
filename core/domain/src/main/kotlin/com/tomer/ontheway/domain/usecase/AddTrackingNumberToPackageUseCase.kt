package com.tomer.ontheway.domain.usecase

import com.tomer.ontheway.domain.detection.TestTrackingNumberFilter
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.ProviderQuotaRepository
import com.tomer.ontheway.domain.resolver.CarrierResolver
import com.tomer.ontheway.domain.tracking.TrackingProviderRegistry
import com.tomer.ontheway.domain.util.TimeProvider
import kotlin.coroutines.cancellation.CancellationException

/**
 * Lets the user attach an extra tracking number to a package they're already viewing in Details -
 * e.g. a second carrier's number they received by SMS instead of email, or one the scan's own
 * detection missed. Mirrors [AddPackageManuallyUseCase]'s validation (trim/uppercase, reject blank
 * or already-known values, resolve the carrier via [CarrierResolver]).
 *
 * Unlike a brand-new package, the package this number is attached to may already be past its own
 * one-time [RefreshTrackingUseCase] registration pass ([Package.isRegisteredForTracking] already
 * true) - that pass never runs again for the package, so without this, a number added afterward
 * would sit with no [com.tomer.ontheway.domain.model.TrackingNumberRecord.trackerId] forever and
 * never get a status. This registers *only the one new number* immediately when that's the case
 * (never re-registering sibling numbers already registered) - exactly one [TrackingProvider.register]
 * call for exactly one new shipment, consistent with the per-shipment quota model (SPEC.md
 * section 7) [RefreshTrackingUseCase] itself follows. If the package hasn't had its first
 * registration pass yet, nothing extra is needed here - that upcoming pass will pick up every
 * tracking number on the package, this new one included.
 */
class AddTrackingNumberToPackageUseCase(
    private val packageRepository: PackageRepository,
    private val carrierResolver: CarrierResolver,
    private val trackingProviderRegistry: TrackingProviderRegistry,
    private val providerQuotaRepository: ProviderQuotaRepository,
    private val timeProvider: TimeProvider,
) {
    /** [knownCarrier] is for a caller that already knows who carries it; otherwise it is worked out from the number. */
    suspend fun add(userId: String, pkg: Package, trackingNumber: String, knownCarrier: Carrier = Carrier.UNKNOWN): AddTrackingNumberResult {
        val normalized = trackingNumber.trim().uppercase()
        if (normalized.isBlank()) return AddTrackingNumberResult.InvalidInput
        if (packageRepository.trackingNumberExists(normalized)) return AddTrackingNumberResult.AlreadyExists

        val carrier = knownCarrier.takeIf { it != Carrier.UNKNOWN } ?: carrierResolver.resolve(normalized)
        val now = timeProvider.nowEpochMillis()
        packageRepository.addTrackingNumber(pkg.id, userId, normalized, carrier, now)

        if (pkg.isRegisteredForTracking &&
            pkg.normalizedStatus != NormalizedStatus.DELIVERED &&
            carrier !in RefreshTrackingUseCase.PROVIDER_UNSUPPORTED_CARRIERS &&
            !TestTrackingNumberFilter.looksLikeTestValue(normalized)
        ) {
            val chosenProviderId = trackingProviderRegistry.priorityOrder().firstOrNull { id ->
                val quota = providerQuotaRepository.getState(id, now)
                quota.limit == null || quota.used < quota.limit
            }
            if (chosenProviderId != null) {
                // The number is already saved. With no connection it simply stays on emails and texts.
                val registered = try {
                    trackingProviderRegistry.provider(chosenProviderId).register(listOf(normalized))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
                val trackerId = registered.firstOrNull { it.trackingNumber == normalized }?.trackerId
                if (trackerId != null) {
                    val trackingNumberId = packageRepository.findTrackingNumberId(normalized)
                    if (trackingNumberId != null) {
                        packageRepository.setTrackerId(trackingNumberId, chosenProviderId, trackerId)
                        providerQuotaRepository.recordRegistration(chosenProviderId, now)
                    }
                }
            }
        }
        return AddTrackingNumberResult.Added
    }
}

sealed interface AddTrackingNumberResult {
    data object Added : AddTrackingNumberResult
    data object AlreadyExists : AddTrackingNumberResult
    data object InvalidInput : AddTrackingNumberResult
}
