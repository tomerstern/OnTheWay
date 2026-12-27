package com.tomer.ontheway.core.data.di

import com.tomer.ontheway.core.data.tracking.DefaultTrackingProviderRegistry
import com.tomer.ontheway.domain.tracking.TrackingProviderRegistry
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Ship24 and 17TRACK (SPEC.md section 7, Phases 4 and 7) are both bound as plain `@Inject`
 * classes (no separate `@Binds TrackingProvider` for either - nothing injects the bare interface
 * directly anymore). [DefaultTrackingProviderRegistry] is the only thing callers depend on; it
 * picks between the two concrete providers by id.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class TrackingModule {

    @Binds
    @Singleton
    abstract fun bindTrackingProviderRegistry(impl: DefaultTrackingProviderRegistry): TrackingProviderRegistry
}
