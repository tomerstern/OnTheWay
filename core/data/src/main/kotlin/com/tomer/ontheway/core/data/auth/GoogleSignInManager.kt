package com.tomer.ontheway.core.data.auth

import android.content.Context
import android.util.Base64
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.tomer.ontheway.core.data.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

sealed interface GoogleSignInResult {
    data class Success(val email: String, val displayName: String?) : GoogleSignInResult
    data class Failure(val message: String) : GoogleSignInResult
}

/**
 * Sign-in via Credential Manager (SPEC.md section 2/10). This only authenticates the user - it
 * does not grant access to Gmail data; that's a separate step, see [GmailAuthorizationManager].
 */
@Singleton
class GoogleSignInManager @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val credentialManager = CredentialManager.create(context)

    suspend fun signIn(activityContext: Context): GoogleSignInResult {
        val option = GetSignInWithGoogleOption.Builder(serverClientId = BuildConfig.GOOGLE_WEB_CLIENT_ID)
            .setNonce(generateSecureRandomNonce())
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()

        return try {
            val response = credentialManager.getCredential(request = request, context = activityContext)
            val credential = response.credential
            if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                val email = googleIdTokenCredential.email
                if (email != null) {
                    GoogleSignInResult.Success(email = email, displayName = googleIdTokenCredential.displayName)
                } else {
                    GoogleSignInResult.Failure("Google account has no email address")
                }
            } else {
                GoogleSignInResult.Failure("Unexpected credential type returned")
            }
        } catch (e: GetCredentialException) {
            GoogleSignInResult.Failure(e.message ?: "Sign-in failed")
        } catch (e: GoogleIdTokenParsingException) {
            GoogleSignInResult.Failure("Could not parse the Google ID token")
        }
    }

    suspend fun signOut() {
        credentialManager.clearCredentialState(ClearCredentialStateRequest())
    }

    private fun generateSecureRandomNonce(byteLength: Int = 32): String {
        val randomBytes = ByteArray(byteLength)
        SecureRandom().nextBytes(randomBytes)
        return Base64.encodeToString(randomBytes, Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)
    }
}
