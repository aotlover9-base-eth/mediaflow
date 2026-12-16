package com.mediaflow.app.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.interfaces.IMedia
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

enum class ShareType(val defaultPort: Int, val scheme: String) {
    SMB(445, "smb"),
    NFS(2049, "nfs"),
}

data class NetworkBrowseEntry(
    val name: String,
    val relativePath: String,
    val cleanUri: String,
    val isDirectory: Boolean,
    val mimeType: String,
)

data class ShareConnectionConfig(
    val shareId: Long,
    val shareType: ShareType,
    val host: String,
    val port: Int,
    val sharePath: String,
    val username: String?,
    val password: String?,
)

/**
 * Browses SMB and NFS shares via libVLC network directory parsing.
 * Credentials are passed only as libVLC media options, never embedded in URLs or logs,
 * with a 60-second listing cache and 2 retries for transient errors (prompt.md §11.3).
 */
@Singleton
class SmbNfsSource @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) {

    private data class CachedListing(
        val entries: List<NetworkBrowseEntry>,
        val cachedAtMs: Long,
    )

    private val listingCache = ConcurrentHashMap<String, CachedListing>()

    suspend fun listDirectory(
        config: ShareConnectionConfig,
        subPath: String = "",
        timeoutSeconds: Int = 10,
        forceRefresh: Boolean = false,
    ): AppResult<List<NetworkBrowseEntry>> = withContext(dispatchers.io) {
        if (!hasNetworkConnection()) {
            return@withContext AppResult.Failure(AppError.NetworkUnavailable())
        }

        val normalizedSub = normalizeSubPath(subPath)
        val cacheKey = "${config.shareId}::$normalizedSub"
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            val cached = listingCache[cacheKey]
            if (cached != null && now - cached.cachedAtMs < CACHE_TTL_MS) {
                return@withContext AppResult.Success(cached.entries)
            }
        }

        var attempt = 0
        var lastError: AppError = AppError.Unknown()
        while (attempt <= MAX_TRANSIENT_RETRIES) {
            val result = fetchOnce(config, normalizedSub, timeoutSeconds)
            when (result) {
                is AppResult.Success -> {
                    listingCache[cacheKey] = CachedListing(result.data, System.currentTimeMillis())
                    return@withContext result
                }
                is AppResult.Failure -> {
                    lastError = result.error
                    // Authentication and access errors are never retried.
                    if (lastError is AppError.AuthRequired || lastError is AppError.AccessDenied) {
                        return@withContext result
                    }
                    attempt++
                    if (attempt <= MAX_TRANSIENT_RETRIES) {
                        delay(RETRY_BACKOFF_MS)
                    }
                }
            }
        }
        AppResult.Failure(lastError)
    }

    fun invalidateShareCache(shareId: Long) {
        val prefix = "$shareId::"
        listingCache.keys.removeAll { it.startsWith(prefix) }
    }

    private suspend fun fetchOnce(
        config: ShareConnectionConfig,
        subPath: String,
        timeoutSeconds: Int,
    ): AppResult<List<NetworkBrowseEntry>> {
        val targetUrl = buildCleanShareUrl(
            shareType = config.shareType,
            host = config.host,
            port = config.port,
            sharePath = config.sharePath,
            subPath = subPath,
        )

        var libVlc: LibVLC? = null
        var media: Media? = null
        return try {
            val timeoutMs = timeoutSeconds.coerceIn(5, 30) * 1000L
            val options = arrayListOf(
                "--network-caching=1000",
                "--smb-domain=",
            )
            libVlc = LibVLC(context, options)
            media = Media(libVlc, Uri.parse(targetUrl))
            if (config.shareType == ShareType.SMB) {
                if (!config.username.isNullOrBlank()) {
                    media.addOption(":smb-user=${config.username}")
                }
                if (!config.password.isNullOrEmpty()) {
                    media.addOption(":smb-pwd=${config.password}")
                }
            }

            val parsedDeferred = CompletableDeferred<Int>()
            media.setEventListener { event ->
                if (event.type == IMedia.Event.ParsedChanged) {
                    parsedDeferred.complete(event.parsedStatus)
                }
            }
            media.parseAsync(IMedia.Parse.ParseNetwork, timeoutMs.toInt())

            val parsedStatus = withTimeoutOrNull(timeoutMs) { parsedDeferred.await() }
                ?: return AppResult.Failure(AppError.NetworkTimeout("Timed out connecting to ${config.host}"))

            if (parsedStatus == IMedia.ParsedStatus.Failed) {
                return AppResult.Failure(AppError.AccessDenied("Could not list ${config.host}. Check path or credentials."))
            }

            val subItems = media.subItems()
            val entries = buildList {
                if (subItems != null) {
                    for (i in 0 until subItems.count) {
                        val child = subItems.getMediaAt(i) ?: continue
                        try {
                            val childUri = child.uri?.toString().orEmpty()
                            val rawTitle = child.getMeta(IMedia.Meta.Title)
                                ?: Uri.parse(childUri).lastPathSegment
                                ?: "Item ${i + 1}"
                            val isDir = child.type == IMedia.Type.Directory
                            val childRelative = if (subPath.isEmpty()) rawTitle else "$subPath/$rawTitle"
                            val cleanChildUri = LinkValidator.redactCredentials(childUri)
                            add(
                                NetworkBrowseEntry(
                                    name = rawTitle,
                                    relativePath = childRelative,
                                    cleanUri = cleanChildUri,
                                    isDirectory = isDir,
                                    mimeType = if (isDir) "inode/directory" else guessMimeType(rawTitle),
                                ),
                            )
                        } finally {
                            child.release()
                        }
                    }
                    subItems.release()
                }
            }.sortedWith(compareByDescending<NetworkBrowseEntry> { it.isDirectory }.thenBy { it.name.lowercase() })

            AppResult.Success(entries)
        } catch (t: Throwable) {
            LocalLog.w("SmbNfsSource", "Share listing failed for ${config.host}", t)
            val msg = LinkValidator.redactCredentials(t.message.orEmpty())
            val error = if (msg.contains("auth", ignoreCase = true) || msg.contains("denied", ignoreCase = true)) {
                AppError.AuthRequired("Authentication failed for ${config.host}.")
            } else {
                AppError.NetworkUnavailable("Unable to connect to ${config.host}.")
            }
            AppResult.Failure(error)
        } finally {
            runCatching { media?.setEventListener(null) }
            runCatching { media?.release() }
            runCatching { libVlc?.release() }
        }
    }

    fun hasNetworkConnection(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    companion object {
        private const val CACHE_TTL_MS = 60_000L
        private const val MAX_TRANSIENT_RETRIES = 2
        private const val RETRY_BACKOFF_MS = 400L

        /**
         * Builds a canonical SMB or NFS URI without credentials.
         */
        fun buildCleanShareUrl(
            shareType: ShareType,
            host: String,
            port: Int,
            sharePath: String,
            subPath: String = "",
        ): String {
            val cleanHost = host.trim()
            val formattedHost = if (cleanHost.contains(':') && !cleanHost.startsWith("[")) {
                "[$cleanHost]"
            } else {
                cleanHost
            }
            val effectivePort = if (port in 1..65535) port else shareType.defaultPort
            val portPart = if (effectivePort == shareType.defaultPort) "" else ":$effectivePort"
            val basePath = sharePath.trim().trimStart('/').trimEnd('/')
            val sub = normalizeSubPath(subPath)
            val combinedPath = listOf(basePath, sub).filter { it.isNotEmpty() }.joinToString("/")
            return if (combinedPath.isEmpty()) {
                "${shareType.scheme}://$formattedHost$portPart/"
            } else {
                "${shareType.scheme}://$formattedHost$portPart/$combinedPath"
            }
        }

        fun normalizeSubPath(subPath: String): String =
            subPath.trim().trim('/').split('/').filter { it.isNotBlank() && it != "." && it != ".." }.joinToString("/")

        fun guessMimeType(fileName: String): String {
            return when (fileName.substringAfterLast('.', "").lowercase()) {
                "mp4", "m4v" -> "video/mp4"
                "mkv" -> "video/x-matroska"
                "webm" -> "video/webm"
                "mov" -> "video/quicktime"
                "avi" -> "video/x-msvideo"
                "ts", "m2ts" -> "video/mp2t"
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "webp" -> "image/webp"
                "gif" -> "image/gif"
                else -> "video/*"
            }
        }
    }
}
