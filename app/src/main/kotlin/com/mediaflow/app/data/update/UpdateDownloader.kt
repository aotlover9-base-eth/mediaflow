package com.mediaflow.app.data.update

import android.content.Context
import android.os.StatFs
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import com.mediaflow.app.data.prefs.UpdateSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

data class DownloadProgress(
    val bytesDownloaded: Long,
    val totalBytes: Long,
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Downloads update APKs to cache/updates with a 60-second read timeout, Drive HTML detection,
 * low-storage checks, and automatic cleanup on cancel or checksum mismatch (prompt.md §18).
 */
@Singleton
class UpdateDownloader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) {

    private val updatesDir: File
        get() = File(context.cacheDir, "updates").apply { mkdirs() }

    suspend fun download(
        manifest: UpdateManifest,
        source: UpdateSource,
        onProgress: (DownloadProgress) -> Unit,
    ): UpdateOutcome<File> = withContext(dispatchers.io) {
        val urlString = manifest.urlForSource(source)
        val targetFile = File(updatesDir, "mediaflow-${manifest.versionName}-arm64-v8a.apk")
        if (targetFile.exists()) targetFile.delete()

        var conn: HttpURLConnection? = null
        try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext UpdateOutcome.Failure(
                    if (source == UpdateSource.DRIVE) UpdateError.DriveConfirmationPage else UpdateError.GitHubUnavailable,
                )
            }

            val contentType = conn.contentType.orEmpty().lowercase()
            if (source == UpdateSource.DRIVE && contentType.contains("text/html")) {
                return@withContext UpdateOutcome.Failure(UpdateError.DriveConfirmationPage)
            }

            val totalBytes = conn.contentLengthLong
            if (totalBytes > 0L && !hasEnoughStorage(totalBytes + STORAGE_HEADROOM_BYTES)) {
                return@withContext UpdateOutcome.Failure(UpdateError.LowStorage)
            }

            val buffer = ByteArray(16 * 1024)
            var downloaded = 0L
            var checkedHeader = false

            conn.inputStream.use { input ->
                FileOutputStream(targetFile).use { output ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break

                        if (!checkedHeader) {
                            checkedHeader = true
                            val head = String(buffer, 0, minOf(read, 64), Charsets.UTF_8).trimStart().lowercase()
                            if (source == UpdateSource.DRIVE && (head.startsWith("<!doctype") || head.startsWith("<html"))) {
                                targetFile.delete()
                                return@withContext UpdateOutcome.Failure(UpdateError.DriveConfirmationPage)
                            }
                        }

                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(DownloadProgress(downloaded, totalBytes))
                    }
                    output.flush()
                }
            }
            UpdateOutcome.Success(targetFile)
        } catch (cancel: CancellationException) {
            targetFile.delete()
            throw cancel
        } catch (io: IOException) {
            targetFile.delete()
            LocalLog.w("UpdateDownloader", "Update download failed", io)
            val msg = io.message.orEmpty()
            val error = when {
                msg.contains("ENOSPC", ignoreCase = true) || msg.contains("space", ignoreCase = true) ->
                    UpdateError.LowStorage
                source == UpdateSource.GITHUB -> UpdateError.GitHubUnavailable
                else -> UpdateError.DriveConfirmationPage
            }
            UpdateOutcome.Failure(error)
        } catch (t: Throwable) {
            targetFile.delete()
            LocalLog.w("UpdateDownloader", "Unexpected update download error", t)
            UpdateOutcome.Failure(
                if (source == UpdateSource.GITHUB) UpdateError.GitHubUnavailable else UpdateError.DriveConfirmationPage,
            )
        } finally {
            conn?.disconnect()
        }
    }

    fun cleanupDownloads() {
        runCatching {
            updatesDir.listFiles()?.forEach { it.delete() }
        }
    }

    private fun hasEnoughStorage(requiredBytes: Long): Boolean = runCatching {
        val stat = StatFs(updatesDir.absolutePath)
        stat.availableBytes >= requiredBytes
    }.getOrDefault(true)

    companion object {
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 60_000
        private const val STORAGE_HEADROOM_BYTES = 16L * 1024L * 1024L
    }
}
