package com.tomer.ontheway.core.data.di

import javax.inject.Qualifier

/** Distinguishes the 17TRACK [retrofit2.Retrofit]/[okhttp3.OkHttpClient] bindings from Gmail's/Ship24's in NetworkModule. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SeventeenTrackApi
