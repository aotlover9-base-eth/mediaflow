package com.mediaflow.app.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import com.mediaflow.app.data.db.daos.NetworkLinkDao
import com.mediaflow.app.data.db.entities.NetworkLinkEntity
import com.mediaflow.app.data.prefs.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class SavedLink(
    val id: Long,
    val url: String,
    val displayName: String,
    val kind: LinkKind,
    val allowUntrustedCert: Boolean,
    val createdMs: Long,
)

data class LinkProbeResult(
    val finalUrl: String,
    val kind: LinkKind,
    val contentType: String?,
)

/**
 * Manages saved direct HTTP/HLS/DASH stream links and performs safe link probing
 * with redirect limits and explicit certificate verification rules (prompt.md §11.4).
 */
@Singleton
class LinkRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val networkLinkDao: NetworkLinkDao,
    private val settingsStore: SettingsStore,
    private val dispatchers: DispatcherProvider,
) {

    fun observeLinks(): Flow<List<SavedLink>> =
        networkLinkDao.observeAll().map { entities ->
            entities.map { it.toModel() }
        }

    suspend fun getLink(id: Long): SavedLink? = withContext(dispatchers.io) {
        networkLinkDao.getById(id)?.toModel()
    }

    suspend fun saveLink(
        url: String,
        displayName: String,
        allowUntrustedCert: Boolean,
        existingId: Long = 0L,
    ): AppResult<Long> = withContext(dispatchers.io) {
        when (val validation = LinkValidator.validate(url)) {
            is LinkValidationResult.Invalid -> {
                val error = when (validation.reason) {
                    LinkValidationError.EMBEDDED_CREDENTIALS ->
                        AppError.AuthRequired("This link needs a login, which MediaFlow can't provide yet.")
                    else ->
                        AppError.Unsupported("Invalid stream URL")
                }
                AppResult.Failure(error)
            }
            is LinkValidationResult.Valid -> {
                val settings = settingsStore.settings.first()
                val effectiveUntrusted = allowUntrustedCert && settings.allowUntrustedCerts
                val cleanName = displayName.trim().ifBlank {
                    validation.host
                }
                val entity = NetworkLinkEntity(
                    id = existingId,
                    url = validation.normalizedUrl,
                    displayName = cleanName,
                    linkKind = validation.kind.name,
                    allowUntrustedCert = effectiveUntrusted,
                    createdMs = System.currentTimeMillis(),
                )
                runCatching { networkLinkDao.upsert(entity) }
                    .fold(
                        onSuccess = { AppResult.Success(it) },
                        onFailure = { err ->
                            LocalLog.w("LinkRepository", "Failed saving link", err)
                            AppResult.Failure(AppError.Unknown(err.message))
                        },
                    )
            }
        }
    }

    suspend fun deleteLink(id: Long) = withContext(dispatchers.io) {
        networkLinkDao.deleteById(id)
    }

    suspend fun probeLink(
        url: String,
        allowUntrustedForThisLink: Boolean,
    ): AppResult<LinkProbeResult> = withContext(dispatchers.io) {
        if (!hasNetworkConnection()) {
            return@withContext AppResult.Failure(AppError.NetworkUnavailable())
        }
        val validation = LinkValidator.validate(url)
        if (validation !is LinkValidationResult.Valid) {
            return@withContext AppResult.Failure(AppError.Unsupported("Invalid link URL"))
        }

        val settings = settingsStore.settings.first()
        val timeoutMs = settings.networkTimeoutSeconds.coerceIn(5, 30) * 1000
        val permitUntrusted = settings.allowUntrustedCerts && allowUntrustedForThisLink

        var currentUrl = validation.normalizedUrl
        var redirects = 0

        try {
            while (redirects <= LinkValidator.MAX_REDIRECTS) {
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    requestMethod = "HEAD"
                    connectTimeout = timeoutMs
                    readTimeout = timeoutMs
                    setRequestProperty("User-Agent", "MediaFlow/1.0")
                    if (this is HttpsURLConnection && permitUntrusted) {
                        configureTrustAll(this)
                    }
                }

                try {
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val location = conn.getHeaderField("Location")
                        if (location.isNullOrBlank()) {
                            return@withContext AppResult.Failure(AppError.NetworkUnavailable("Broken redirect"))
                        }
                        val resolved = URL(URL(currentUrl), location).toString()
                        val redirectCheck = LinkValidator.validate(resolved)
                        if (redirectCheck !is LinkValidationResult.Valid) {
                            return@withContext AppResult.Failure(AppError.Unsupported("Invalid redirect target"))
                        }
                        currentUrl = redirectCheck.normalizedUrl
                        redirects++
                        continue
                    }

                    // Some servers disallow HEAD; accept 405 as reachable HTTP endpoint.
                    if (code == HttpURLConnection.HTTP_BAD_METHOD) {
                        return@withContext AppResult.Success(
                            LinkProbeResult(
                                finalUrl = currentUrl,
                                kind = LinkValidator.detectKind(currentUrl),
                                contentType = conn.contentType,
                            ),
                        )
                    }

                    val mappedError = LinkValidator.mapHttpStatusToError(code)
                    if (mappedError != null) {
                        return@withContext AppResult.Failure(mappedError)
                    }

                    return@withContext AppResult.Success(
                        LinkProbeResult(
                            finalUrl = currentUrl,
                            kind = LinkValidator.detectKind(currentUrl),
                            contentType = conn.contentType,
                        ),
                    )
                } finally {
                    conn.disconnect()
                }
            }
            AppResult.Failure(AppError.NetworkUnavailable("Too many redirects."))
        } catch (ssl: SSLException) {
            LocalLog.w("LinkRepository", "Certificate check failed for ${LinkValidator.redactCredentials(currentUrl)}", ssl)
            AppResult.Failure(AppError.CertificateUntrusted("The server certificate is not trusted."))
        } catch (timeout: SocketTimeoutException) {
            AppResult.Failure(AppError.NetworkTimeout(timeout.message))
        } catch (t: Throwable) {
            LocalLog.w("LinkRepository", "Probe failed", t)
            AppResult.Failure(AppError.NetworkUnavailable(t.message))
        }
    }

    fun hasNetworkConnection(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun configureTrustAll(conn: HttpsURLConnection) {
        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trustManager), SecureRandom())
        }
        conn.sslSocketFactory = sslContext.socketFactory
        conn.hostnameVerifier = HostnameVerifier { _, _ -> true }
    }

    private fun NetworkLinkEntity.toModel(): SavedLink {
        val parsedKind = LinkKind.entries.firstOrNull { it.name == linkKind }
            ?: LinkValidator.detectKind(url)
        return SavedLink(
            id = id,
            url = url,
            displayName = displayName,
            kind = parsedKind,
            allowUntrustedCert = allowUntrustedCert,
            createdMs = createdMs,
        )
    }
}
