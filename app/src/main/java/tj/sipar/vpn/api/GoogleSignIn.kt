package tj.sipar.vpn.api

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import tj.sipar.vpn.BuildConfig

/** "Sign in with Google" through Android's Credential Manager. */
object GoogleSignIn {
    val configured: Boolean get() = BuildConfig.GOOGLE_CLIENT_ID.isNotBlank()

    /** Shows Google's account sheet; returns the ID token, or null if the user closed it. */
    suspend fun idToken(activity: Activity): String? {
        val option = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_CLIENT_ID).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val result = try {
            CredentialManager.create(activity).getCredential(activity, request)
        } catch (e: GetCredentialCancellationException) {
            return null
        }
        val cred = result.credential
        if (cred !is CustomCredential || cred.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            error("unexpected credential type")
        }
        return GoogleIdTokenCredential.createFrom(cred.data).idToken
    }
}
