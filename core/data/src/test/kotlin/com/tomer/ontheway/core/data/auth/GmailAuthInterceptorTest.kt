package com.tomer.ontheway.core.data.auth

import com.google.common.truth.Truth.assertThat
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Test

class GmailAuthInterceptorTest {
    private val holder = GmailAccessTokenHolder().apply { token = "token-1" }

    /** Answers by itself, so nothing reaches the network. */
    private fun callAnsweredWith(code: Int): Request {
        val answer = Interceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("").body("".toResponseBody()).build()
        }
        val client = OkHttpClient.Builder().addInterceptor(GmailAuthInterceptor(holder)).addInterceptor(answer).build()
        return client.newCall(Request.Builder().url("https://gmail.test/").build()).execute().use { it.request }
    }

    @Test
    fun `remembers the token Gmail rejected`() {
        val sent = callAnsweredWith(401)

        assertThat(sent.header("Authorization")).isEqualTo("Bearer token-1")
        assertThat(holder.rejectedToken).isEqualTo("token-1")
    }

    @Test
    fun `other answers don't mark the token as rejected`() {
        callAnsweredWith(200)
        callAnsweredWith(403)

        assertThat(holder.rejectedToken).isNull()
    }
}
