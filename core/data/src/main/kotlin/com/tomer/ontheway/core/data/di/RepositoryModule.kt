package com.tomer.ontheway.core.data.di

import com.tomer.ontheway.core.data.gmail.GmailMailSource
import com.tomer.ontheway.core.data.repository.DataStoreProviderQuotaRepository
import com.tomer.ontheway.core.data.repository.DataStoreScanProgressRepository
import com.tomer.ontheway.core.data.repository.DataStoreSyncStateRepository
import com.tomer.ontheway.core.data.repository.OkHttpImageCacheRepository
import com.tomer.ontheway.core.data.repository.RoomPackageRepository
import com.tomer.ontheway.core.data.repository.RoomPickupPointRepository
import com.tomer.ontheway.core.data.repository.RoomScannedEmailRepository
import com.tomer.ontheway.core.data.repository.RoomSuggestionRepository
import com.tomer.ontheway.core.data.repository.RoomTrackingEventRepository
import com.tomer.ontheway.core.data.sms.InboxSmsSource
import com.tomer.ontheway.core.data.util.SystemTimeProvider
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
import com.tomer.ontheway.domain.sms.SmsSource
import com.tomer.ontheway.domain.util.TimeProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindMailSource(impl: GmailMailSource): MailSource

    @Binds
    @Singleton
    abstract fun bindPackageRepository(impl: RoomPackageRepository): PackageRepository

    @Binds
    @Singleton
    abstract fun bindSuggestionRepository(impl: RoomSuggestionRepository): SuggestionRepository

    @Binds
    @Singleton
    abstract fun bindScannedEmailRepository(impl: RoomScannedEmailRepository): ScannedEmailRepository

    @Binds
    @Singleton
    abstract fun bindSyncStateRepository(impl: DataStoreSyncStateRepository): SyncStateRepository

    @Binds
    @Singleton
    abstract fun bindImageCacheRepository(impl: OkHttpImageCacheRepository): ImageCacheRepository

    @Binds
    @Singleton
    abstract fun bindTimeProvider(impl: SystemTimeProvider): TimeProvider

    @Binds
    @Singleton
    abstract fun bindScanProgressRepository(impl: DataStoreScanProgressRepository): ScanProgressRepository

    @Binds
    @Singleton
    abstract fun bindTrackingEventRepository(impl: RoomTrackingEventRepository): TrackingEventRepository

    @Binds
    @Singleton
    abstract fun bindProviderQuotaRepository(impl: DataStoreProviderQuotaRepository): ProviderQuotaRepository

    @Binds
    @Singleton
    abstract fun bindPickupPointRepository(impl: RoomPickupPointRepository): PickupPointRepository

    @Binds
    @Singleton
    abstract fun bindSmsSource(impl: InboxSmsSource): SmsSource
}
