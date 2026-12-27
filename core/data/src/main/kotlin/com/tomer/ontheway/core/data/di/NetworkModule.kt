package com.tomer.ontheway.core.data.di

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.tomer.ontheway.core.data.auth.GmailAuthInterceptor
import com.tomer.ontheway.core.data.gmail.GmailApiService
import com.tomer.ontheway.core.data.tracking.seventeentrack.SeventeenTrackApiService
import com.tomer.ontheway.core.data.tracking.seventeentrack.SeventeenTrackAuthInterceptor
import com.tomer.ontheway.core.data.tracking.ship24.Ship24ApiService
import com.tomer.ontheway.core.data.tracking.ship24.Ship24AuthInterceptor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json { ignoreUnknownKeys = true }

    @Provides
    @Singleton
    fun provideGmailOkHttpClient(authInterceptor: GmailAuthInterceptor): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .build()

    @Provides
    @Singleton
    fun provideGmailRetrofit(okHttpClient: OkHttpClient, json: Json): Retrofit =
        Retrofit.Builder()
            .baseUrl("https://gmail.googleapis.com/gmail/v1/")
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

    @Provides
    @Singleton
    fun provideGmailApiService(retrofit: Retrofit): GmailApiService = retrofit.create(GmailApiService::class.java)

    @Provides
    @Singleton
    @Ship24Api
    fun provideShip24OkHttpClient(authInterceptor: Ship24AuthInterceptor): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .build()

    @Provides
    @Singleton
    @Ship24Api
    fun provideShip24Retrofit(@Ship24Api okHttpClient: OkHttpClient, json: Json): Retrofit =
        Retrofit.Builder()
            .baseUrl("https://api.ship24.com/")
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

    @Provides
    @Singleton
    fun provideShip24ApiService(@Ship24Api retrofit: Retrofit): Ship24ApiService = retrofit.create(Ship24ApiService::class.java)

    @Provides
    @Singleton
    @SeventeenTrackApi
    fun provideSeventeenTrackOkHttpClient(authInterceptor: SeventeenTrackAuthInterceptor): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .build()

    @Provides
    @Singleton
    @SeventeenTrackApi
    fun provideSeventeenTrackRetrofit(@SeventeenTrackApi okHttpClient: OkHttpClient, json: Json): Retrofit =
        Retrofit.Builder()
            .baseUrl("https://api.17track.net/")
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

    @Provides
    @Singleton
    fun provideSeventeenTrackApiService(@SeventeenTrackApi retrofit: Retrofit): SeventeenTrackApiService =
        retrofit.create(SeventeenTrackApiService::class.java)
}
