package com.tomer.ontheway.domain.tracking

/**
 * Resolves which [TrackingProvider] implementation to use - either in preference order (for
 * registering a *new* tracking number: try the first whose quota isn't exhausted), or a specific one
 * by id (for fetching status on a tracking number already registered with that provider, regardless
 * of quota or preference). Implemented in :core:data, where the concrete providers (Ship24, 17TRACK)
 * live (SPEC.md section 7).
 */
interface TrackingProviderRegistry {
    /**
     * Ids of the providers the user has an API key for, in the order a *new* registration should
     * prefer them - Ship24 first, 17TRACK as fallback once Ship24's quota is exhausted. The order is
     * not user-configurable; it's a fact about which plan is cheaper. Empty when there is no key at
     * all: the app then runs on emails and text messages alone.
     */
    fun priorityOrder(): List<String>

    /** Whether the provider [provider] returns for [providerId] has an API key, so it can be called at all. */
    fun isAvailable(providerId: String?): Boolean

    /** The provider instance for [providerId] - falls back to the default provider for an unrecognized or null id (e.g. a tracking number registered before this id was ever persisted). */
    fun provider(providerId: String?): TrackingProvider
}
