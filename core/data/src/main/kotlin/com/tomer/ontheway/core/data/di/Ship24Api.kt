package com.tomer.ontheway.core.data.di

import javax.inject.Qualifier

/** Distinguishes the Ship24 [retrofit2.Retrofit]/[okhttp3.OkHttpClient] bindings from Gmail's in NetworkModule. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class Ship24Api
