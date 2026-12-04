package com.example.data.model

import androidx.annotation.Keep
import org.json.JSONObject
import java.net.URI
import java.util.Locale

@Keep
data class AppReleaseInfo(
    val versionCode: Int = 0,
    val versionName: String = "",
    val releaseNotes: String = "",
    val releaseUrl: String = "",
    val apkDownloadUrl: String = "",
    val apkFileName: String = "",
    val apkSizeBytes: Long = 0L,
    val publishedAt: String = "",
    val sourceLabel: String = "",
    val isMandatory: Boolean = false
) {
    val preferredDownloadUrl: String
        get() = apkDownloadUrl.takeIf { AppUpdateUtils.isValidHttpsUrl(it) } ?: releaseUrl
}

enum class ReleaseSourceKind {
    GITHUB_REPO,
    HTTPS_JSON_MANIFEST
}

data class ReleaseSourceSpec(
    val kind: ReleaseSourceKind,
    val displayInput: String,
    val endpointUrl: String,
    val sourceLabel: String
)

object AppUpdateUtils {
    private val GITHUB_SHORTHAND_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
    private val GITHUB_URL_REGEX = Regex(
        "^https://github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+?)(?:\\.git)?(?:/.*)?$",
        RegexOption.IGNORE_CASE
    )

    fun isValidHttpsUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank() || trimmed.length > 1000) return false
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) return false
        return try {
            val uri = URI(trimmed)
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun normalizeReleaseSource(rawInput: String): ReleaseSourceSpec? {
        val trimmed = rawInput.trim().removeSuffix("/")
        if (trimmed.isBlank()) return null

        if (GITHUB_SHORTHAND_REGEX.matches(trimmed)) {
            return ReleaseSourceSpec(
                kind = ReleaseSourceKind.GITHUB_REPO,
                displayInput = trimmed,
                endpointUrl = "https://api.github.com/repos/$trimmed/releases/latest",
                sourceLabel = "GitHub Releases ($trimmed)"
            )
        }

        val ghMatch = GITHUB_URL_REGEX.matchEntire(trimmed)
        if (ghMatch != null) {
            val owner = ghMatch.groupValues[1]
            val repo = ghMatch.groupValues[2]
            val slug = "$owner/$repo"
            return ReleaseSourceSpec(
                kind = ReleaseSourceKind.GITHUB_REPO,
                displayInput = slug,
                endpointUrl = "https://api.github.com/repos/$slug/releases/latest",
                sourceLabel = "GitHub Releases ($slug)"
            )
        }

        if (isValidHttpsUrl(trimmed)) {
            return ReleaseSourceSpec(
                kind = ReleaseSourceKind.HTTPS_JSON_MANIFEST,
                displayInput = trimmed,
                endpointUrl = trimmed,
                sourceLabel = "HTTPS Release Feed"
            )
        }

        return null
    }

    fun isNewerVersion(
        currentCode: Int,
        currentName: String,
        remoteCode: Int,
        remoteName: String
    ): Boolean {
        if (remoteCode > 0 && currentCode > 0 && remoteCode != currentCode) {
            return remoteCode > currentCode
        }
        return compareSemanticVersions(remoteName, currentName) > 0
    }

    fun compareSemanticVersions(versionA: String, versionB: String): Int {
        val partsA = extractNumericVersionParts(versionA)
        val partsB = extractNumericVersionParts(versionB)
        if (partsA.isEmpty() || partsB.isEmpty()) return 0

        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val a = partsA.getOrElse(i) { 0 }
            val b = partsB.getOrElse(i) { 0 }
            if (a != b) return a.compareTo(b)
        }
        return 0
    }

    fun formatApkSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    private fun extractNumericVersionParts(raw: String): List<Int> {
        val cleaned = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore("-")
            .substringBefore("+")
        val match = Regex("\\d+(?:\\.\\d+)*").find(cleaned) ?: return emptyList()
        return match.value.split(".").mapNotNull { it.toIntOrNull() }
    }

    fun parseGitHubReleaseJson(rawJson: String, sourceLabel: String = "GitHub Releases"): AppReleaseInfo? {
        return try {
            val obj = JSONObject(rawJson)
            val tagName = obj.optString("tag_name").trim()
            val releaseName = obj.optString("name").trim().ifBlank { tagName }
            val htmlUrl = obj.optString("html_url").trim()
            val notes = obj.optString("body").trim()
            val publishedAt = obj.optString("published_at").trim().take(10)

            var apkName = ""
            var apkSize = 0L
            var apkUrl = ""

            val assets = obj.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name").trim()
                    val downloadUrl = asset.optString("browser_download_url").trim()
                    if (name.endsWith(".apk", ignoreCase = true) && isValidHttpsUrl(downloadUrl)) {
                        apkName = name
                        apkSize = asset.optLong("size", 0L).coerceAtLeast(0L)
                        apkUrl = downloadUrl
                        break
                    }
                }
            }

            val versionName = tagName.ifBlank { releaseName }
            val resolvedReleaseUrl = when {
                isValidHttpsUrl(htmlUrl) -> htmlUrl
                isValidHttpsUrl(apkUrl) -> apkUrl
                else -> ""
            }
            if (versionName.isBlank() || resolvedReleaseUrl.isBlank()) return null

            AppReleaseInfo(
                versionCode = 0,
                versionName = versionName,
                releaseNotes = notes.ifBlank { "New UniVault APK release published on GitHub." },
                releaseUrl = resolvedReleaseUrl,
                apkDownloadUrl = apkUrl.ifBlank { resolvedReleaseUrl },
                apkFileName = apkName,
                apkSizeBytes = apkSize,
                publishedAt = publishedAt,
                sourceLabel = sourceLabel,
                isMandatory = false
            )
        } catch (_: Exception) {
            null
        }
    }

    fun parseCustomReleaseJson(rawJson: String, sourceLabel: String = "HTTPS Release Feed"): AppReleaseInfo? {
        return try {
            val obj = JSONObject(rawJson)
            val versionCode = obj.optInt("versionCode", 0).coerceAtLeast(0)
            val versionName = obj.optString("versionName").trim()
                .ifBlank { obj.optString("version").trim() }
                .ifBlank { obj.optString("tag_name").trim() }
            val releaseNotes = obj.optString("releaseNotes").trim()
                .ifBlank { obj.optString("changelog").trim() }
                .ifBlank { obj.optString("notes").trim() }
            val apkUrl = obj.optString("apkUrl").trim()
                .ifBlank { obj.optString("downloadUrl").trim() }
            val releaseUrl = obj.optString("releaseUrl").trim()
                .ifBlank { obj.optString("updateUrl").trim() }
                .ifBlank { apkUrl }
                .ifBlank { obj.optString("url").trim() }
            val apkFileName = obj.optString("apkFileName").trim()
            val apkSizeBytes = obj.optLong("apkSizeBytes", 0L).coerceAtLeast(0L)
            val publishedAt = obj.optString("publishedAt").trim().take(16)
            val isMandatory = obj.optBoolean("isMandatory", false)

            val safeApkUrl = apkUrl.takeIf { isValidHttpsUrl(it) }.orEmpty()
            val safeReleaseUrl = releaseUrl.takeIf { isValidHttpsUrl(it) } ?: safeApkUrl

            if ((versionName.isBlank() && versionCode <= 0) || safeReleaseUrl.isBlank()) {
                return null
            }

            AppReleaseInfo(
                versionCode = versionCode,
                versionName = versionName.ifBlank { "Build $versionCode" },
                releaseNotes = releaseNotes.ifBlank { "A newer UniVault APK is available." },
                releaseUrl = safeReleaseUrl,
                apkDownloadUrl = safeApkUrl.ifBlank { safeReleaseUrl },
                apkFileName = apkFileName,
                apkSizeBytes = apkSizeBytes,
                publishedAt = publishedAt,
                sourceLabel = sourceLabel,
                isMandatory = isMandatory
            )
        } catch (_: Exception) {
            null
        }
    }
}
