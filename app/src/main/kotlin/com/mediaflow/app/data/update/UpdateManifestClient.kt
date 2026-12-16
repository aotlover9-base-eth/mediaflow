package com.mediaflow.app.data.update

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.mediaflow.app.BuildConfig
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fetches and validates update/latest.json from GitHub raw content with a 10-second timeout
 * and strict minSdk / arm64-v8a compatibility filtering (prompt.md §18).
 */
@Singleton
class UpdateManifestClient @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) {

    suspend fun checkForUpdate(
        manifestUrl: String = DEFAULT_MANIFEST_URL,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        currentVersionName: String = BuildConfig.VERSION_NAME,
    ): UpdateOutcome<UpdateCheckResult> = withContext(dispatchers.io) {
        if (!hasNetwork()) {
            return@withContext UpdateOutcome.Failure(UpdateError.NoNetwork)
        }

        val jsonText = try {
            val conn = (URL(manifestUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
            }
            try {
                if (conn.responseCode !in 200..299) {
                    return@withContext UpdateOutcome.Failure(UpdateError.ManifestUnreachable)
                }
                conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
        } catch (io: IOException) {
            LocalLog.w("UpdateManifestClient", "Manifest fetch failed", io)
            return@withContext UpdateOutcome.Failure(UpdateError.ManifestUnreachable)
        }

        when (val parsed = parseManifest(jsonText)) {
            is UpdateOutcome.Failure -> parsed
            is UpdateOutcome.Success -> {
                val manifest = parsed.data
                val supportedAbis = Build.SUPPORTED_ABIS.toList().ifEmpty { listOf(TARGET_ABI) }
                if (!isCompatible(manifest, Build.VERSION.SDK_INT, supportedAbis)) {
                    return@withContext UpdateOutcome.Success(UpdateCheckResult.UpToDate(currentVersionName))
                }
                if (isNewer(manifest, currentVersionCode)) {
                    UpdateOutcome.Success(UpdateCheckResult.UpdateAvailable(manifest))
                } else {
                    UpdateOutcome.Success(UpdateCheckResult.UpToDate(currentVersionName))
                }
            }
        }
    }

    fun hasNetwork(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    companion object {
        const val TARGET_ABI = "arm64-v8a"
        const val TIMEOUT_MS = 10_000
        const val DEFAULT_MANIFEST_URL =
            "https://raw.githubusercontent.com/aotlover9-base-eth/mediaflow/main/update/latest.json"

        private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")

        fun parseManifest(rawJson: String): UpdateOutcome<UpdateManifest> = runCatching {
            val obj = JSONObject(rawJson)
            val versionCode = obj.optInt("versionCode", -1)
            val versionName = obj.optString("versionName", "").trim()
            val publishedAt = obj.optString("publishedAt", "").trim()
            val minSdk = obj.optInt("minSdk", -1)
            val abi = obj.optString("abi", "").trim()
            val releaseNotes = obj.optString("releaseNotes", "").trim()
            val githubApkUrl = obj.optString("githubApkUrl", "").trim()
            val driveApkUrl = obj.optString("driveApkUrl", "").trim()
            val sha256 = obj.optString("sha256", "").trim()

            if (
                versionCode <= 0 ||
                versionName.isEmpty() ||
                publishedAt.isEmpty() ||
                minSdk <= 0 ||
                abi.isEmpty() ||
                releaseNotes.isEmpty() ||
                githubApkUrl.isEmpty() ||
                !SHA256_REGEX.matches(sha256)
            ) {
                return UpdateOutcome.Failure(UpdateError.InvalidManifest)
            }

            UpdateOutcome.Success(
                UpdateManifest(
                    versionCode = versionCode,
                    versionName = versionName,
                    publishedAt = publishedAt,
                    minSdk = minSdk,
                    abi = abi,
                    releaseNotes = releaseNotes,
                    githubApkUrl = githubApkUrl,
                    driveApkUrl = driveApkUrl,
                    sha256 = sha256,
                ),
            )
        }.getOrElse {
            UpdateOutcome.Failure(UpdateError.InvalidManifest)
        }

        fun isCompatible(
            manifest: UpdateManifest,
            deviceSdk: Int,
            deviceAbis: List<String>,
        ): Boolean = manifest.minSdk <= deviceSdk &&
            manifest.abi == TARGET_ABI &&
            deviceAbis.contains(TARGET_ABI)

        fun isNewer(
            manifest: UpdateManifest,
            currentVersionCode: Int,
        ): Boolean = manifest.versionCode > currentVersionCode
    }
}
