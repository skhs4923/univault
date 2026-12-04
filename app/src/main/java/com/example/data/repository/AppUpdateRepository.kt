package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.BuildConfig
import com.example.R
import com.example.data.model.AppReleaseInfo
import com.example.data.model.AppUpdateUtils
import com.example.data.model.ReleaseSourceKind
import com.example.data.model.ReleaseSourceSpec
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

sealed interface AppUpdateCheckResult {
    data class UpdateAvailable(val release: AppReleaseInfo) : AppUpdateCheckResult
    data class UpToDate(val release: AppReleaseInfo?) : AppUpdateCheckResult
    data object NoReleaseFeedConfigured : AppUpdateCheckResult
    data class Error(val message: String) : AppUpdateCheckResult
}

class AppUpdateRepository(
    private val appContext: Context,
    private val db: FirebaseFirestore
) {
    constructor(context: Context) : this(
        context.applicationContext,
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val auth = Firebase.auth

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun getCurrentVersionName(): String = BuildConfig.VERSION_NAME

    fun getCurrentVersionCode(): Int = BuildConfig.VERSION_CODE

    fun getConfiguredReleaseSource(): String =
        prefs.getString(KEY_RELEASE_SOURCE, "").orEmpty()

    fun getLastCheckedAtMillis(): Long? {
        val value = prefs.getLong(KEY_LAST_CHECKED_AT, 0L)
        return if (value > 0L) value else null
    }

    fun saveReleaseSource(rawInput: String): Result<ReleaseSourceSpec> {
        val spec = AppUpdateUtils.normalizeReleaseSource(rawInput)
            ?: return Result.failure(
                IllegalArgumentException("Enter a GitHub repo (owner/repo) or a valid https:// release JSON URL.")
            )
        prefs.edit().putString(KEY_RELEASE_SOURCE, spec.displayInput).apply()
        return Result.success(spec)
    }

    fun clearReleaseSource() {
        prefs.edit().remove(KEY_RELEASE_SOURCE).apply()
    }

    suspend fun checkForUpdate(): AppUpdateCheckResult {
        val configuredRaw = getConfiguredReleaseSource()
        val configuredSpec = AppUpdateUtils.normalizeReleaseSource(configuredRaw)

        val fetchedRelease: AppReleaseInfo? = try {
            if (configuredSpec != null) {
                fetchFromHttpSource(configuredSpec)
            } else {
                fetchFromFirestoreReleaseConfig()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return AppUpdateCheckResult.Error(
                e.message?.takeIf { it.isNotBlank() }
                    ?: "Unable to reach the release server right now."
            )
        }

        prefs.edit().putLong(KEY_LAST_CHECKED_AT, System.currentTimeMillis()).apply()

        if (fetchedRelease == null) {
            return if (configuredSpec == null) {
                AppUpdateCheckResult.NoReleaseFeedConfigured
            } else {
                AppUpdateCheckResult.Error(
                    "No valid release metadata found at \"${configuredSpec.displayInput}\". Ensure the release includes a version and an https:// APK or release link."
                )
            }
        }

        val isNewer = AppUpdateUtils.isNewerVersion(
            currentCode = getCurrentVersionCode(),
            currentName = getCurrentVersionName(),
            remoteCode = fetchedRelease.versionCode,
            remoteName = fetchedRelease.versionName
        )

        return if (isNewer) {
            AppUpdateCheckResult.UpdateAvailable(fetchedRelease)
        } else {
            AppUpdateCheckResult.UpToDate(fetchedRelease)
        }
    }

    private suspend fun fetchFromHttpSource(spec: ReleaseSourceSpec): AppReleaseInfo? =
        withContext(Dispatchers.IO) {
            val requestBuilder = Request.Builder()
                .url(spec.endpointUrl)
                .header("Accept", "application/vnd.github+json, application/json")
                .header("User-Agent", "UniVault-Android/${BuildConfig.VERSION_NAME}")

            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    val hint = when (response.code) {
                        404 -> "Release feed or repository not found (HTTP 404). Make sure a published release exists."
                        403 -> "Access denied or rate-limited by the release host (HTTP 403)."
                        else -> "Release server returned HTTP ${response.code}."
                    }
                    throw IllegalStateException(hint)
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return@withContext null

                when (spec.kind) {
                    ReleaseSourceKind.GITHUB_REPO ->
                        AppUpdateUtils.parseGitHubReleaseJson(body, spec.sourceLabel)
                    ReleaseSourceKind.HTTPS_JSON_MANIFEST ->
                        AppUpdateUtils.parseCustomReleaseJson(body, spec.sourceLabel)
                }
            }
        }

    private suspend fun fetchFromFirestoreReleaseConfig(): AppReleaseInfo? {
        if (auth.currentUser == null) return null
        val snap = try {
            db.collection("app_config").document("latest_release").get().await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }

        if (!snap.exists()) return null

        val versionCode = snap.getLong("versionCode")?.toInt() ?: 0
        val versionName = snap.getString("versionName").orEmpty().trim()
        val releaseNotes = snap.getString("releaseNotes").orEmpty().trim()
        val apkUrl = snap.getString("apkUrl").orEmpty().trim()
        val releaseUrl = snap.getString("releaseUrl").orEmpty().trim()
        val apkFileName = snap.getString("apkFileName").orEmpty().trim()
        val apkSizeBytes = snap.getLong("apkSizeBytes") ?: 0L
        val isMandatory = snap.getBoolean("isMandatory") ?: false

        val safeApkUrl = apkUrl.takeIf { AppUpdateUtils.isValidHttpsUrl(it) }.orEmpty()
        val safeReleaseUrl = releaseUrl.takeIf { AppUpdateUtils.isValidHttpsUrl(it) } ?: safeApkUrl

        if ((versionName.isBlank() && versionCode <= 0) || safeReleaseUrl.isBlank()) {
            return null
        }

        return AppReleaseInfo(
            versionCode = versionCode,
            versionName = versionName.ifBlank { "Build $versionCode" },
            releaseNotes = releaseNotes.ifBlank { "Updated UniVault APK available." },
            releaseUrl = safeReleaseUrl,
            apkDownloadUrl = safeApkUrl.ifBlank { safeReleaseUrl },
            apkFileName = apkFileName,
            apkSizeBytes = apkSizeBytes.coerceAtLeast(0L),
            sourceLabel = "UniVault Cloud",
            isMandatory = isMandatory
        )
    }

    companion object {
        private const val PREFS_NAME = "univault_app_updater_prefs"
        private const val KEY_RELEASE_SOURCE = "custom_release_source"
        private const val KEY_LAST_CHECKED_AT = "last_checked_at_ms"

        /**
         * Opens the verified HTTPS APK download or release URL externally in the user's browser
         * via Intent.ACTION_VIEW without restricted install permissions or in-app binary sideloading.
         */
        fun openVerifiedReleaseUrl(context: Context, url: String): Boolean {
            if (!AppUpdateUtils.isValidHttpsUrl(url)) return false
            return try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
