package com.example.util

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val APP_CHECK_META_PREFS = "univault_appcheck_meta"
private const val VERIFIED_INTENT_TOKEN_KEY = "verified_intent_debug_token"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

internal enum class AppCheckProviderSelection {
    DEBUG_PROVIDER,
    RECAPTCHA_PROVIDER,
    NONE
}

internal data class AppCheckDecision(
    val provider: AppCheckProviderSelection,
    val credential: String? = null
)

@Volatile
private var installedDecision: AppCheckDecision? = null

internal fun resolveRecaptchaSiteKey(context: Context): String? {
    val primaryResId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
    val resId = if (primaryResId != 0) {
        primaryResId
    } else {
        context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", "com.example")
    }
    if (resId == 0) return null
    return context.getString(resId).trim().takeIf { it.isNotBlank() }
}

internal fun resolveAppCheckDecision(
    context: Context,
    intent: Intent?,
    isDebugBuild: Boolean,
    persistenceKey: String
): AppCheckDecision {
    val siteKey = resolveRecaptchaSiteKey(context)

    if (!isDebugBuild) {
        return if (!siteKey.isNullOrBlank()) {
            AppCheckDecision(AppCheckProviderSelection.RECAPTCHA_PROVIDER, siteKey)
        } else {
            AppCheckDecision(AppCheckProviderSelection.NONE)
        }
    }

    val debugPrefs = context.getSharedPreferences(
        "$DEBUG_STORE_PREFIX$persistenceKey",
        Context.MODE_PRIVATE
    )
    val metaPrefs = context.getSharedPreferences(
        APP_CHECK_META_PREFS,
        Context.MODE_PRIVATE
    )

    val intentDebugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.trim()
    if (!intentDebugToken.isNullOrEmpty()) {
        // CRITICAL: MUST use commit() instead of apply() so the secret is written
        // synchronously before DebugAppCheckProviderFactory reads it.
        debugPrefs.edit()
            .putString(DEBUG_SECRET_KEY, intentDebugToken)
            .commit()
        metaPrefs.edit()
            .putBoolean(VERIFIED_INTENT_TOKEN_KEY, true)
            .commit()
        return AppCheckDecision(AppCheckProviderSelection.DEBUG_PROVIDER, intentDebugToken)
    }

    val hasVerifiedIntentToken = metaPrefs.getBoolean(VERIFIED_INTENT_TOKEN_KEY, false)
    val storedSecret = debugPrefs.getString(DEBUG_SECRET_KEY, null)?.trim()
    if (hasVerifiedIntentToken && !storedSecret.isNullOrEmpty()) {
        return AppCheckDecision(AppCheckProviderSelection.DEBUG_PROVIDER, storedSecret)
    }

    // No registered debug token was supplied via launch intent (e.g., another person installed
    // the APK directly on their phone). Avoid DebugAppCheckProviderFactory generating a random
    // unregistered UUID; use reCAPTCHA Enterprise attestation instead.
    return if (!siteKey.isNullOrBlank()) {
        AppCheckDecision(AppCheckProviderSelection.RECAPTCHA_PROVIDER, siteKey)
    } else {
        AppCheckDecision(AppCheckProviderSelection.DEBUG_PROVIDER)
    }
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val decision = resolveAppCheckDecision(
            context = context,
            intent = intent,
            isDebugBuild = BuildConfig.DEBUG,
            persistenceKey = persistenceKey
        )

        if (installedDecision == decision && decision.provider != AppCheckProviderSelection.NONE) {
            Log.d(TAG, "App Check already configured with ${decision.provider}; skipping re-install.")
            return
        }

        when (decision.provider) {
            AppCheckProviderSelection.DEBUG_PROVIDER -> {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                installedDecision = decision
                Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            }
            AppCheckProviderSelection.RECAPTCHA_PROVIDER -> {
                val siteKey = decision.credential
                if (!siteKey.isNullOrBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    installedDecision = decision
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            }
            AppCheckProviderSelection.NONE -> {
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
