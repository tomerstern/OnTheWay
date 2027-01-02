package com.tomer.ontheway.core.data.auth

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

sealed interface GmailAuthorizationOutcome {
    data class Granted(val accessToken: String) : GmailAuthorizationOutcome
    data class ConsentRequired(val pendingIntent: PendingIntent) : GmailAuthorizationOutcome
    data class Failure(val message: String) : GmailAuthorizationOutcome
}

/**
 * Requests the `gmail.readonly` scope via [AuthorizationClient] (SPEC.md section 2), kept
 * separate from sign-in per Google's guidance. There is no backend server in this phase (SPEC.md
 * section 11), so this only ever asks for a short-lived access token - never offline/refresh-token
 * access, which would require a server to hold the refresh token securely.
 *
 * Once granted, [requestAccess] renews silently (no UI) on every call unless the user has revoked
 * access, in which case it returns [GmailAuthorizationOutcome.ConsentRequired] with a
 * [PendingIntent] that must be launched from an Activity to re-consent.
 *
 * Play services keeps the token in a cache and can go on returning it after the user revoked access in their
 * Google account. Gmail then answers 401, and no consent screen ever shows. Clearing that token from the cache
 * is what makes Play services ask Google again.
 */
@Singleton
class GmailAuthorizationManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val accessTokenHolder: GmailAccessTokenHolder,
) {
    /** [ignoreCachedToken] is for when the user connects Gmail: a revoked access has to show the consent screen right there. */
    suspend fun requestAccess(ignoreCachedToken: Boolean = false): GmailAuthorizationOutcome = try {
        var result = authorize()
        val token = result.accessToken
        if (!result.hasResolution() && token != null && (ignoreCachedToken || token == accessTokenHolder.rejectedToken)) {
            Identity.getAuthorizationClient(context).clearToken(ClearTokenRequest.builder().setToken(token).build()).awaitTask()
            accessTokenHolder.rejectedToken = null
            result = authorize()
        }
        if (result.hasResolution()) {
            GmailAuthorizationOutcome.ConsentRequired(requireNotNull(result.pendingIntent))
        } else {
            granted(requireNotNull(result.accessToken))
        }
    } catch (e: ApiException) {
        GmailAuthorizationOutcome.Failure(e.message ?: "Gmail authorization failed")
    }

    private suspend fun authorize(): AuthorizationResult {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(GMAIL_READONLY_SCOPE)))
            .build()
        return Identity.getAuthorizationClient(context).authorize(request).awaitTask()
    }

    /** Call from the Activity's result callback after launching the [GmailAuthorizationOutcome.ConsentRequired] intent. */
    fun handleConsentResult(data: Intent?): GmailAuthorizationOutcome = try {
        val result = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
        granted(requireNotNull(result.accessToken))
    } catch (e: ApiException) {
        GmailAuthorizationOutcome.Failure(e.message ?: "Gmail authorization failed")
    }

    private fun granted(accessToken: String): GmailAuthorizationOutcome.Granted {
        accessTokenHolder.token = accessToken
        return GmailAuthorizationOutcome.Granted(accessToken)
    }

    private companion object {
        const val GMAIL_READONLY_SCOPE = "https://www.googleapis.com/auth/gmail.readonly"
    }
}
