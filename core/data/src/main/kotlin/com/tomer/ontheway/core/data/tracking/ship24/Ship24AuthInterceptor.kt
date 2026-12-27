package com.tomer.ontheway.core.data.tracking.ship24

import com.tomer.ontheway.core.data.security.SecureKeyStore
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

class Ship24AuthInterceptor @Inject constructor(
    private val secureKeyStore: SecureKeyStore,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val apiKey = secureKeyStore.getApiKey(Ship24Provider.PROVIDER_ID)
        val request = chain.request().let {
            if (apiKey != null) it.newBuilder().addHeader("Authorization", "Bearer $apiKey").build() else it
        }
        return chain.proceed(request)
    }
}
