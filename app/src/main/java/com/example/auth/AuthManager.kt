package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextPrimary
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class AuthUserSnapshot(
    val uid: String,
    val displayName: String,
    val email: String?,
)

fun FirebaseUser.toSnapshot(): AuthUserSnapshot = AuthUserSnapshot(
    uid = uid,
    displayName = displayName?.takeIf { it.isNotBlank() } ?: "Fighter",
    email = email,
)

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

class AuthManager(private val appContext: Context) {
    private val credentialManager: CredentialManager? by lazy {
        try {
            CredentialManager.create(appContext)
        } catch (e: Throwable) {
            Log.w(TAG, "CredentialManager unavailable: ${e.message}")
            null
        }
    }

    fun currentUser(): FirebaseUser? = try {
        Firebase.auth.currentUser
    } catch (e: Throwable) {
        Log.w(TAG, "FirebaseAuth unavailable: ${e.message}")
        null
    }

    private fun resolveWebClientId(): String? {
        return try {
            val resId = appContext.resources.getIdentifier(
                "default_web_client_id",
                "string",
                appContext.packageName,
            )
            if (resId == 0) {
                null
            } else {
                appContext.getString(resId).takeIf { it.isNotBlank() }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Unable to read default_web_client_id", e)
            null
        }
    }

    suspend fun attemptAutoSignIn(activityContext: Context): Result<AuthUserSnapshot?> {
        val existing = currentUser()
        if (existing != null) return Result.success(existing.toSnapshot())

        val activity = activityContext.findActivity() ?: return Result.success(null)
        val clientId = resolveWebClientId() ?: return Result.success(null)

        val cm = credentialManager ?: return Result.success(null)

        return try {
            val option = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(clientId)
                .setAutoSelectEnabled(true)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build()
            val response = cm.getCredential(activity, request)
            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
                val authResult = Firebase.auth.signInWithCredential(firebaseCred).await()
                Result.success(authResult.user?.toSnapshot())
            } else {
                Result.success(null)
            }
        } catch (_: NoCredentialException) {
            Result.success(null)
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Auto sign-in cancelled", e)
            Result.success(null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "Auto sign-in skipped: ${e.message}")
            Result.success(null)
        }
    }

    suspend fun onGoogleSignInClicked(activityContext: Context): Result<AuthUserSnapshot> {
        val activity = activityContext.findActivity()
            ?: return Result.failure(IllegalStateException("Google Sign-In requires an active screen context."))
        val clientId = resolveWebClientId()
            ?: return Result.failure(
                IllegalStateException("Missing default_web_client_id. Verify google-services.json configuration."),
            )

        val cm = credentialManager
            ?: return Result.failure(IllegalStateException("Google Sign-In is unavailable on this device."))

        return try {
            val signInOption = GetSignInWithGoogleOption.Builder(clientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()
            val response = cm.getCredential(activity, request)
            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
                val authResult = Firebase.auth.signInWithCredential(firebaseCred).await()
                val user = authResult.user
                    ?: return Result.failure(IllegalStateException("Firebase sign-in returned no user."))
                Result.success(user.toSnapshot())
            } else {
                Result.failure(IllegalStateException("Unsupported credential type returned by Credential Manager."))
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In cancelled by user", e)
            Result.failure(IllegalStateException("Sign-in cancelled."))
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google accounts available on device", e)
            Result.failure(
                IllegalStateException("No Google account found on this device. Add one in Android Settings first."),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.e(TAG, "Google Sign-In failed", e)
            Result.failure(Exception(e.message ?: "Google Sign-In failed.", e))
        }
    }

    suspend fun signOut() {
        withContext(NonCancellable) {
            try {
                credentialManager?.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to clear credential state", e)
            }
            try {
                Firebase.auth.signOut()
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to sign out from Firebase Auth", e)
            }
        }
    }

    private companion object {
        const val TAG = "AuthManager"
    }
}

@Composable
fun GoogleSignInButton(
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "SIGN IN WITH GOOGLE",
    testTag: String = "google_sign_in_button",
) {
    Button(
        onClick = onClick,
        enabled = !isLoading,
        colors = ButtonDefaults.buttonColors(
            containerColor = CyberCyan,
            disabledContainerColor = ObsidianElevated,
        ),
        border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.6f)),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag(testTag),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "CONNECTING…",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.AccountCircle,
                    contentDescription = null,
                    tint = ObsidianVoid,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = ObsidianVoid,
                )
            }
        }
    }
}
