package com.tomer.ontheway.domain.tracking

/**
 * Resolves which [TrackingProvider] implementation to use - either in preference order (for
 * registering a *new* tracking number: try the first whose quota isn't exhausted), or a specific one
 * by id (for fetching status on a tracking number already registered with that provider, regardless
 * of quota or preference). Implemented in :core:data, where the concrete providers (Ship24, 17TRACK)
 * live (SPEC.md section 7).
 */
interface TrackingProviderRegistry {
    /** Provider ids in the order a *new* registration should prefer them - e.g. Ship24 first, 17TRACK as fallback once Ship24's quota is exhausted. Not user-configurable; it's a fact about which plan is cheaper/preferred, not a setting. */
    fun priorityOrder(): List<String>

    /** The provider instance for [providerId] - falls back to the default provider for an unrecognized or null id (e.g. a tracking number registered before this id was ever persisted). */
    fun provider(providerId: String?): TrackingProvider
}
