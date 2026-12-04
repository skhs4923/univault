package com.example.ui.viewmodel

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "AuthViewModel"

sealed interface AuthUiState {
    data object Unauthenticated : AuthUiState
    data object Loading : AuthUiState
    data class Authenticated(val user: FirebaseUser) : AuthUiState
    data class Error(val message: String) : AuthUiState
}

class AuthViewModel : ViewModel() {

    private val auth: FirebaseAuth = Firebase.auth
    private val _uiState = MutableStateFlow<AuthUiState>(AuthUiState.Loading)
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val user = firebaseAuth.currentUser
        if (user != null) {
            _uiState.value = AuthUiState.Authenticated(user)
        } else {
            // Preserve visible error or active sign-in loading state instead of silently wiping them.
            val current = _uiState.value
            if (current is AuthUiState.Authenticated) {
                _uiState.value = AuthUiState.Unauthenticated
            }
        }
    }

    init {
        val initialUser = auth.currentUser
        _uiState.value = if (initialUser != null) {
            AuthUiState.Authenticated(initialUser)
        } else {
            AuthUiState.Unauthenticated
        }
        auth.addAuthStateListener(authListener)
    }

    override fun onCleared() {
        super.onCleared()
        auth.removeAuthStateListener(authListener)
    }

    fun clearError() {
        if (_uiState.value is AuthUiState.Error) {
            _uiState.value = AuthUiState.Unauthenticated
        }
    }

    fun signInWithGoogle(context: Context) {
        val activity = context.findActivity()
        if (activity == null) {
            _uiState.value = AuthUiState.Error("Google Sign-In could not start because no active screen context was found. Please reopen the app and try again.")
            return
        }

        val clientId = try {
            context.getString(R.string.default_web_client_id).trim()
        } catch (e: Exception) {
            Log.e(TAG, "Missing default_web_client_id string resource", e)
            ""
        }
        if (clientId.isBlank()) {
            _uiState.value = AuthUiState.Error("Google Sign-In is not configured properly (missing Web Client ID). Check Firebase OAuth settings.")
            return
        }

        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading
            try {
                val credentialManager = CredentialManager.create(activity)
                val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(signInOption)
                    .build()

                val result = credentialManager.getCredential(activity, request)
                val credential = result.credential

                if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                    if (googleIdToken.isBlank()) {
                        _uiState.value = AuthUiState.Error("Google Sign-In returned an empty ID token. Please try again.")
                        return@launch
                    }
                    val authCredential = GoogleAuthProvider.getCredential(googleIdToken, null)
                    val authResult = auth.signInWithCredential(authCredential).await()
                    val user = authResult.user
                    if (user != null) {
                        _uiState.value = AuthUiState.Authenticated(user)
                    } else {
                        _uiState.value = AuthUiState.Error("Firebase sign-in completed without a user session. Please try again.")
                    }
                } else {
                    _uiState.value = AuthUiState.Error("Google Sign-In returned an unsupported credential type (${credential.type}). Please try again.")
                }
            } catch (e: GetCredentialCancellationException) {
                Log.w(TAG, "Sign in cancelled by user: ${e.message}")
                _uiState.value = AuthUiState.Unauthenticated
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "Google sign in error", e)
                _uiState.value = AuthUiState.Error(formatSignInError(e))
            }
        }
    }

    fun signOut(context: Context) {
        viewModelScope.launch {
            withContext(NonCancellable) {
                try {
                    val credentialManager = CredentialManager.create(context)
                    credentialManager.clearCredentialState(ClearCredentialStateRequest())
                } catch (e: Exception) {
                    Log.w(TAG, "Clear credential state warning: ${e.message}")
                } finally {
                    auth.signOut()
                    _uiState.value = AuthUiState.Unauthenticated
                }
            }
        }
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    companion object {
        fun formatSignInError(throwable: Throwable): String {
            val rawMessage = throwable.localizedMessage?.trim().orEmpty()
            return when (throwable) {
                is NoCredentialException ->
                    "No Google account is available on this device. Please add a Google account in device Settings and try again."
                is GetCredentialProviderConfigurationException ->
                    "Google Play Services credential provider is unavailable or misconfigured on this device. Ensure Google Play Services is updated."
                is GetCredentialUnsupportedException ->
                    "Google Credential Manager is not supported on this device or Android build."
                is GetCredentialInterruptedException ->
                    "Google Sign-In was interrupted. Please tap Sign in with Google to try again."
                is GoogleIdTokenParsingException ->
                    "Could not verify the Google ID token returned by your device. Please try signing in again."
                is FirebaseNetworkException ->
                    "Network error while contacting Firebase Authentication. Check your internet connection and try again."
                is FirebaseAuthException -> formatFirebaseAuthError(throwable.errorCode, rawMessage)
                is GetCredentialException -> {
                    val detail = rawMessage.ifBlank { "Google Credential Manager failed to sign you in." }
                    "Google Sign-In failed: $detail"
                }
                else -> {
                    if (rawMessage.isNotBlank()) {
                        "Sign-in failed: $rawMessage"
                    } else {
                        "Sign-in failed due to an unexpected error (${throwable::class.java.simpleName}). Please try again."
                    }
                }
            }
        }

        fun formatFirebaseAuthError(errorCode: String, fallbackMessage: String = ""): String {
            val detail = when (errorCode) {
                "ERROR_INVALID_CREDENTIAL", "ERROR_INVALID_ID_TOKEN" ->
                    "Google credential was rejected by Firebase. Make sure this build's SHA-1 fingerprint is registered in Firebase."
                "ERROR_USER_DISABLED" ->
                    "This Google account has been disabled in Firebase Authentication."
                "ERROR_OPERATION_NOT_ALLOWED" ->
                    "Google Sign-In is currently disabled in Firebase Authentication settings."
                "ERROR_NETWORK_REQUEST_FAILED" ->
                    "Network error while signing in to Firebase. Check your internet connection and try again."
                else -> fallbackMessage.trim().ifBlank { "Firebase Authentication failed." }
            }
            return if (errorCode.isNotBlank()) "$detail ($errorCode)" else detail
        }
    }
}
