package com.tomer.ontheway.core.data.di

import com.tomer.ontheway.domain.detection.TrackingNumberDetector
import com.tomer.ontheway.domain.mail.MailSource
import com.tomer.ontheway.domain.repository.ImageCacheRepository
import com.tomer.ontheway.domain.repository.PackageRepository
import com.tomer.ontheway.domain.repository.PickupPointRepository
import com.tomer.ontheway.domain.repository.ProviderQuotaRepository
import com.tomer.ontheway.domain.repository.ScanProgressRepository
import com.tomer.ontheway.domain.repository.ScannedEmailRepository
import com.tomer.ontheway.domain.repository.SuggestionRepository
import com.tomer.ontheway.domain.repository.SyncStateRepository
import com.tomer.ontheway.domain.repository.TrackingEventRepository
import com.tomer.ontheway.domain.resolver.CarrierResolver
import com.tomer.ontheway.domain.tracking.TrackingProviderRegistry
import com.tomer.ontheway.core.data.usecase.LogcatBackfillEmailStatusLogger
import com.tomer.ontheway.core.data.usecase.LogcatEnrichPackageDetailsLogger
import com.tomer.ontheway.domain.usecase.AddPackageManuallyUseCase
import com.tomer.ontheway.domain.usecase.AddTrackingNumberToPackageUseCase
import com.tomer.ontheway.domain.usecase.ApproveSuggestionUseCase
import com.tomer.ontheway.domain.usecase.AutoArchiveDeliveredPackagesUseCase
import com.tomer.ontheway.domain.usecase.BackfillAmazonOrdersUseCase
import com.tomer.ontheway.domain.usecase.BackfillEmailStatusUseCase
import com.tomer.ontheway.domain.usecase.BackfillStoreOrdersUseCase
import com.tomer.ontheway.domain.usecase.DeleteOldPackagesUseCase
import com.tomer.ontheway.domain.usecase.EnrichPackageDetailsLogger
import com.tomer.ontheway.domain.usecase.EnrichPackageDetailsUseCase
import com.tomer.ontheway.domain.usecase.LinkSuggestionToPackageUseCase
import com.tomer.ontheway.domain.usecase.PruneInvalidProductImagesUseCase
import com.tomer.ontheway.domain.usecase.PruneStaleSuggestionsUseCase
import com.tomer.ontheway.domain.usecase.RefreshTrackingUseCase
import com.tomer.ontheway.domain.usecase.ScanMailboxUseCase
import com.tomer.ontheway.domain.usecase.ScanSmsUseCase
import com.tomer.ontheway.domain.sms.SmsSource
import com.tomer.ontheway.domain.util.TimeProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** [ScanMailboxUseCase] has a plain constructor (:core:domain has no Dagger dependency), so it needs an explicit @Provides. */
@Module
@InstallIn(SingletonComponent::class)
object UseCaseModule {

    @Provides
    @Singleton
    fun provideScanMailboxUseCase(
        mailSource: MailSource,
        detector: TrackingNumberDetector,
        packageRepository: PackageRepository,
        suggestionRepository: SuggestionRepository,
        scannedEmailRepository: ScannedEmailRepository,
        syncStateRepository: SyncStateRepository,
        scanProgressRepository: ScanProgressRepository,
        imageCacheRepository: ImageCacheRepository,
        trackingEventRepository: TrackingEventRepository,
        timeProvider: TimeProvider,
    ): ScanMailboxUseCase = ScanMailboxUseCase(
        mailSource = mailSource,
        detector = detector,
        packageRepository = packageRepository,
        suggestionRepository = suggestionRepository,
        scannedEmailRepository = scannedEmailRepository,
        syncStateRepository = syncStateRepository,
        scanProgressRepository = scanProgressRepository,
        imageCacheRepository = imageCacheRepository,
        trackingEventRepository = trackingEventRepository,
        timeProvider = timeProvider,
    )

    @Provides
    @Singleton
    fun provideScanSmsUseCase(
        smsSource: SmsSource,
        packageRepository: PackageRepository,
        trackingEventRepository: TrackingEventRepository,
        pickupPointRepository: PickupPointRepository,
        timeProvider: TimeProvider,
    ): ScanSmsUseCase = ScanSmsUseCase(
        smsSource = smsSource,
        packageRepository = packageRepository,
        trackingEventRepository = trackingEventRepository,
        pickupPointRepository = pickupPointRepository,
        timeProvider = timeProvider,
    )

    @Provides
    @Singleton
    fun provideEnrichPackageDetailsUseCase(
        mailSource: MailSource,
        packageRepository: PackageRepository,
        imageCacheRepository: ImageCacheRepository,
        timeProvider: TimeProvider,
        logger: LogcatEnrichPackageDetailsLogger,
    ): EnrichPackageDetailsUseCase = EnrichPackageDetailsUseCase(
        mailSource = mailSource,
        packageRepository = packageRepository,
        imageCacheRepository = imageCacheRepository,
        timeProvider = timeProvider,
        logger = logger,
    )

    @Provides
    @Singleton
    fun provideBackfillEmailStatusUseCase(
        packageRepository: PackageRepository,
        mailSource: MailSource,
        trackingEventRepository: TrackingEventRepository,
        timeProvider: TimeProvider,
        logger: LogcatBackfillEmailStatusLogger,
    ): BackfillEmailStatusUseCase = BackfillEmailStatusUseCase(
        packageRepository = packageRepository,
        mailSource = mailSource,
        trackingEventRepository = trackingEventRepository,
        timeProvider = timeProvider,
        logger = logger,
    )

    @Provides
    @Singleton
    fun provideDeleteOldPackagesUseCase(
        packageRepository: PackageRepository,
        timeProvider: TimeProvider,
    ): DeleteOldPackagesUseCase = DeleteOldPackagesUseCase(
        packageRepository = packageRepository,
        timeProvider = timeProvider,
    )

    @Provides
    @Singleton
    fun provideBackfillStoreOrdersUseCase(
        mailSource: MailSource,
        packageRepository: PackageRepository,
        trackingEventRepository: TrackingEventRepository,
        imageCacheRepository: ImageCacheRepository,
        timeProvider: TimeProvider,
    ): BackfillStoreOrdersUseCase = BackfillStoreOrdersUseCase(
        mailSource = mailSource,
        packageRepository = packageRepository,
        trackingEventRepository = trackingEventRepository,
        imageCacheRepository = imageCacheRepository,
        timeProvider = timeProvider,
    )

    @Provides
    @Singleton
    fun provideBackfillAmazonOrdersUseCase(
        mailSource: MailSource,
        packageRepository: PackageRepository,
        trackingEventRepository: TrackingEventRepository,
        imageCacheRepository: ImageCacheRepository,
        timeProvider: TimeProvider,
    ): BackfillAmazonOrdersUseCase = BackfillAmazonOrdersUseCase(
        mailSource = mailSource,
        packageRepository = packageRepository,
        trackingEventRepository = trackingEventRepository,
        imageCacheRepository = imageCacheRepository,
        timeProvider = timeProvider,
    )

    @Provides
    @Singleton
    fun providePruneStaleSuggestionsUseCase(
        suggestionRepository: SuggestionRepository,
    ): PruneStaleSuggestionsUseCase = PruneStaleSuggestionsUseCase(
        suggestionRepository = suggestionRepository,
    )

    @Provides
    @Singleton
    fun providePruneInvalidProductImagesUseCase(
        packageRepository: PackageRepository,
        imageCacheRepository: ImageCacheRepository,
    ): PruneInvalidProductImagesUseCase = PruneInvalidProductImagesUseCase(
        packageRepository = packageRepository,
        imageCacheRepository = imageCacheRepository,
    )

    @Provides
    @Singleton
    fun provideRefreshTrackingUseCase(
        trackingProviderRegistry: TrackingProviderRegistry,
        packageRepository: PackageRepository,
        trackingEventRepository: TrackingEventRepository,
        providerQuotaRepository: ProviderQuotaRepository,
        timeProvider: TimeProvider,
    ): RefreshTrackingUseCase = RefreshTrackingUseCase(
        trackingProviderRegistry = trackingProviderRegistry,
        packageRepository = packageRepository,
        trackingEventRepository = trackingEventRepository,
        providerQuotaRepository = providerQuotaRepository,
        timeProvider = timeProvider,
    )

    @Provides
    @Singleton
    fun provideApproveSuggestionUseCase(
        packageRepository: PackageRepository,
        suggestionRepository: SuggestionRepository,
        timeProvider: TimeProvider,
    ): ApproveSuggestionUseCase = ApproveSuggestionUseCase(
        packageRepository = packageRepository,
        suggestionRepository = suggestionRepository,
        timeProvider = timeProvider,
    )

    @Provides
    @Singleton
    fun provideAutoArchiveDeliveredPackagesUseCase(
        packageRepository: PackageRepository,
        timeProvider: TimeProvider,
    ): AutoArchiveDeliveredPackagesUseCase = AutoArchiveDeliveredPackagesUseCase(
        packageRepository = packageRepository,
        timeProvider = timeProvider,
    )

    @Provides
    @Singleton
    fun provideAddPackageManuallyUseCase(
        packageRepository: PackageRepository,
        carrierResolver: CarrierResolver,
        timeProvider: TimeProvider,
    ): AddPackageManuallyUseCase = AddPackageManuallyUseCase(
        packageRepository = packageRepository,
        carrierResolver = carrierResolver,
        timeProvider = timeProvider,
    )

    @Provides
    @Singleton
    fun provideLinkSuggestionToPackageUseCase(
        addTrackingNumberToPackageUseCase: AddTrackingNumberToPackageUseCase,
        packageRepository: PackageRepository,
        suggestionRepository: SuggestionRepository,
    ): LinkSuggestionToPackageUseCase = LinkSuggestionToPackageUseCase(
        addTrackingNumberToPackageUseCase = addTrackingNumberToPackageUseCase,
        packageRepository = packageRepository,
        suggestionRepository = suggestionRepository,
    )

    @Provides
    @Singleton
    fun provideAddTrackingNumberToPackageUseCase(
        packageRepository: PackageRepository,
        carrierResolver: CarrierResolver,
        trackingProviderRegistry: TrackingProviderRegistry,
        providerQuotaRepository: ProviderQuotaRepository,
        timeProvider: TimeProvider,
    ): AddTrackingNumberToPackageUseCase = AddTrackingNumberToPackageUseCase(
        packageRepository = packageRepository,
        carrierResolver = carrierResolver,
        trackingProviderRegistry = trackingProviderRegistry,
        providerQuotaRepository = providerQuotaRepository,
        timeProvider = timeProvider,
    )
}
