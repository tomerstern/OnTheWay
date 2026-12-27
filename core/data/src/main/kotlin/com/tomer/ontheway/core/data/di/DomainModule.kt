package com.tomer.ontheway.core.data.di

import com.tomer.ontheway.domain.detection.DefaultTrackingNumberDetector
import com.tomer.ontheway.domain.detection.TrackingNumberDetector
import com.tomer.ontheway.domain.resolver.CarrierResolver
import com.tomer.ontheway.domain.resolver.DefaultCarrierResolver
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Provides :core:domain's stateless detection classes so features can @Inject the interfaces.
 * :core:domain has no Dagger dependency (it must stay pure Kotlin/KMP-portable), so these are
 * plain @Provides methods rather than @Binds on an @Inject constructor.
 */
@Module
@InstallIn(SingletonComponent::class)
object DomainModule {

    @Provides
    @Singleton
    fun provideTrackingNumberDetector(): TrackingNumberDetector = DefaultTrackingNumberDetector()

    @Provides
    @Singleton
    fun provideCarrierResolver(): CarrierResolver = DefaultCarrierResolver()
}
