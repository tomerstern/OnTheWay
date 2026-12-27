package com.tomer.ontheway.core.data.tracking.seventeentrack

import com.tomer.ontheway.core.data.security.SecureKeyStore
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

/** 17TRACK authenticates via a plain `17token` header (not `Authorization`), per the live docs. */
class SeventeenTrackAuthInterceptor @Inject constructor(
    private val secureKeyStore: SecureKeyStore,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val apiKey = secureKeyStore.getApiKey(SeventeenTrackProvider.PROVIDER_ID)
        val request = chain.request().let {
            if (apiKey != null) it.newBuilder().addHeader("17token", apiKey).build() else it
        }
        return chain.proceed(request)
    }
}
