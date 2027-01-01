package com.tomer.ontheway.core.data.tracking

import com.tomer.ontheway.core.data.security.SecureKeyStore
import com.tomer.ontheway.core.data.tracking.ship24.Ship24Provider
import com.tomer.ontheway.core.data.tracking.seventeentrack.SeventeenTrackProvider
import com.tomer.ontheway.domain.tracking.TrackingProvider
import com.tomer.ontheway.domain.tracking.TrackingProviderRegistry
import javax.inject.Inject
import javax.inject.Singleton

/** Resolves providers by id; Ship24 is preferred, 17TRACK's one-time trial is the fallback once Ship24's quota is exhausted (SPEC.md section 7 Phase 7). */
@Singleton
class DefaultTrackingProviderRegistry @Inject constructor(
    private val ship24Provider: Ship24Provider,
    private val seventeenTrackProvider: SeventeenTrackProvider,
    private val secureKeyStore: SecureKeyStore,
) : TrackingProviderRegistry {

    override fun priorityOrder(): List<String> =
        listOf(Ship24Provider.PROVIDER_ID, SeventeenTrackProvider.PROVIDER_ID).filter(::isAvailable)

    override fun isAvailable(providerId: String?): Boolean =
        !secureKeyStore.getApiKey(provider(providerId).id).isNullOrBlank()

    override fun provider(providerId: String?): TrackingProvider = when (providerId) {
        SeventeenTrackProvider.PROVIDER_ID -> seventeenTrackProvider
        else -> ship24Provider
    }
}
