package com.tomer.ontheway.core.data.di

import android.content.Context
import androidx.room.Room
import com.tomer.ontheway.core.data.local.AppDatabase
import com.tomer.ontheway.core.data.local.dao.PackageDao
import com.tomer.ontheway.core.data.local.dao.PickupPointDao
import com.tomer.ontheway.core.data.local.dao.ScannedEmailDao
import com.tomer.ontheway.core.data.local.dao.SuggestionDao
import com.tomer.ontheway.core.data.local.dao.TrackingEventDao
import com.tomer.ontheway.core.data.local.dao.TrackingNumberDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideAppDatabase(
        @ApplicationContext context: Context,
    ): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.DATABASE_NAME)
            // No fallbackToDestructiveMigration, anywhere, ever: a schema change with no matching
            // Migration in AppDatabase.ALL_MIGRATIONS must crash the app loudly, not silently wipe
            // real user data. See AppDatabase's own comment on why this is non-negotiable.
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .build()

    @Provides
    fun providePackageDao(database: AppDatabase): PackageDao = database.packageDao()

    @Provides
    fun provideTrackingNumberDao(database: AppDatabase): TrackingNumberDao = database.trackingNumberDao()

    @Provides
    fun provideTrackingEventDao(database: AppDatabase): TrackingEventDao = database.trackingEventDao()

    @Provides
    fun provideSuggestionDao(database: AppDatabase): SuggestionDao = database.suggestionDao()

    @Provides
    fun provideScannedEmailDao(database: AppDatabase): ScannedEmailDao = database.scannedEmailDao()

    @Provides
    fun providePickupPointDao(database: AppDatabase): PickupPointDao = database.pickupPointDao()
}
