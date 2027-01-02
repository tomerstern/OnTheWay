package com.tomer.ontheway.core.data.auth

import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

class GmailAuthInterceptor @Inject constructor(
    private val tokenHolder: GmailAccessTokenHolder,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val token = tokenHolder.token
        val request = chain.request().let {
            if (token != null) it.newBuilder().addHeader("Authorization", "Bearer $token").build() else it
        }
        val response = chain.proceed(request)
        if (response.code == HTTP_UNAUTHORIZED) tokenHolder.rejectedToken = token
        return response
    }

    private companion object {
        const val HTTP_UNAUTHORIZED = 401
    }
}
