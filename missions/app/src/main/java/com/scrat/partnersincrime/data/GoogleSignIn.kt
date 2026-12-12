package com.scrat.partnersincrime.data

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/** Google account picker via Credential Manager; returns an ID token for Firebase, or null if cancelled. */
object GoogleSignIn {
    suspend fun idToken(activityCtx: Context, webClientId: String): String? {
        val req = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(webClientId).build())
            .build()
        val res = try {
            CredentialManager.create(activityCtx).getCredential(activityCtx, req)
        } catch (e: GetCredentialCancellationException) { return null }
        val c = res.credential
        if (c is CustomCredential && c.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            return GoogleIdTokenCredential.createFrom(c.data).idToken
        }
        error("Unexpected credential type ${c.type}")
    }

    fun explain(e: Exception): String = when {
        e is NoCredentialException -> "No Google account on this phone. Add one in Settings > Accounts."
        e is GetCredentialException && (e.message ?: "").contains("10") ->
            "Google rejected the app (developer error). Check the SHA-1 fingerprint and package name in Firebase."
        (e.message ?: "").contains("CONFIGURATION_NOT_FOUND") || (e.message ?: "").contains("OPERATION_NOT_ALLOWED") ->
            "Google sign-in isn't enabled in Firebase Authentication > Sign-in method."
        else -> e.message ?: e.toString()
    }
}
