package com.mediaflow.app.connections.cast

import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class RendererTransportInfo(
    val transportState: String,
)

data class RendererPositionInfo(
    val positionMs: Long,
    val durationMs: Long,
)

/**
 * Sends SOAP 1.1 AVTransport actions to a discovered DLNA MediaRenderer TV.
 */
@Singleton
class DlnaRenderer @Inject constructor(
    private val dispatchers: DispatcherProvider,
) {

    suspend fun setAvTransportUri(
        controlUrl: String,
        mediaUrl: String,
        title: String,
        mimeType: String,
    ): AppResult<Unit> = soapCall(
        controlUrl = controlUrl,
        action = "SetAVTransportURI",
        bodyXml = buildString {
            val didl = buildDidlMetadata(mediaUrl, title, mimeType)
            append("<u:SetAVTransportURI xmlns:u=\"$AV_TRANSPORT_NS\">")
            append("<InstanceID>0</InstanceID>")
            append("<CurrentURI>${escapeXml(mediaUrl)}</CurrentURI>")
            append("<CurrentURIMetaData>${escapeXml(didl)}</CurrentURIMetaData>")
            append("</u:SetAVTransportURI>")
        },
    ).let { res ->
        when (res) {
            is AppResult.Success -> AppResult.Success(Unit)
            is AppResult.Failure -> res
        }
    }

    suspend fun play(controlUrl: String): AppResult<Unit> = soapCall(
        controlUrl = controlUrl,
        action = "Play",
        bodyXml = "<u:Play xmlns:u=\"$AV_TRANSPORT_NS\"><InstanceID>0</InstanceID><Speed>1</Speed></u:Play>",
    ).let { res ->
        when (res) {
            is AppResult.Success -> AppResult.Success(Unit)
            is AppResult.Failure -> res
        }
    }

    suspend fun pause(controlUrl: String): AppResult<Unit> = soapCall(
        controlUrl = controlUrl,
        action = "Pause",
        bodyXml = "<u:Pause xmlns:u=\"$AV_TRANSPORT_NS\"><InstanceID>0</InstanceID></u:Pause>",
    ).let { res ->
        when (res) {
            is AppResult.Success -> AppResult.Success(Unit)
            is AppResult.Failure -> res
        }
    }

    suspend fun stop(controlUrl: String): AppResult<Unit> = soapCall(
        controlUrl = controlUrl,
        action = "Stop",
        bodyXml = "<u:Stop xmlns:u=\"$AV_TRANSPORT_NS\"><InstanceID>0</InstanceID></u:Stop>",
    ).let { res ->
        when (res) {
            is AppResult.Success -> AppResult.Success(Unit)
            is AppResult.Failure -> res
        }
    }

    suspend fun seek(controlUrl: String, positionMs: Long): AppResult<Unit> = soapCall(
        controlUrl = controlUrl,
        action = "Seek",
        bodyXml = "<u:Seek xmlns:u=\"$AV_TRANSPORT_NS\"><InstanceID>0</InstanceID><Unit>REL_TIME</Unit><Target>${formatRelTime(positionMs)}</Target></u:Seek>",
    ).let { res ->
        when (res) {
            is AppResult.Success -> AppResult.Success(Unit)
            is AppResult.Failure -> res
        }
    }

    suspend fun getTransportInfo(controlUrl: String): AppResult<RendererTransportInfo> {
        return when (
            val res = soapCall(
                controlUrl = controlUrl,
                action = "GetTransportInfo",
                bodyXml = "<u:GetTransportInfo xmlns:u=\"$AV_TRANSPORT_NS\"><InstanceID>0</InstanceID></u:GetTransportInfo>",
            )
        ) {
            is AppResult.Success -> {
                val state = extractTagValue(res.data, "CurrentTransportState") ?: "STOPPED"
                AppResult.Success(RendererTransportInfo(state))
            }
            is AppResult.Failure -> res
        }
    }

    suspend fun getPositionInfo(controlUrl: String): AppResult<RendererPositionInfo> {
        return when (
            val res = soapCall(
                controlUrl = controlUrl,
                action = "GetPositionInfo",
                bodyXml = "<u:GetPositionInfo xmlns:u=\"$AV_TRANSPORT_NS\"><InstanceID>0</InstanceID></u:GetPositionInfo>",
            )
        ) {
            is AppResult.Success -> {
                val relTime = extractTagValue(res.data, "RelTime")
                val trackDur = extractTagValue(res.data, "TrackDuration")
                AppResult.Success(
                    RendererPositionInfo(
                        positionMs = parseRelTimeMs(relTime),
                        durationMs = parseRelTimeMs(trackDur),
                    ),
                )
            }
            is AppResult.Failure -> res
        }
    }

    private suspend fun soapCall(
        controlUrl: String,
        action: String,
        bodyXml: String,
    ): AppResult<String> = withContext(dispatchers.io) {
        val envelope = buildString {
            append("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
            append("<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">")
            append("<s:Body>")
            append(bodyXml)
            append("</s:Body>")
            append("</s:Envelope>")
        }

        var conn: HttpURLConnection? = null
        try {
            conn = (URL(controlUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = SOAP_TIMEOUT_MS
                readTimeout = SOAP_TIMEOUT_MS
                setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
                setRequestProperty("SOAPACTION", "\"$AV_TRANSPORT_NS#$action\"")
            }
            conn.outputStream.use { it.write(envelope.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val responseText = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()
                ?.use { it.readText() }
                .orEmpty()

            if (code in 200..299) {
                AppResult.Success(responseText)
            } else {
                AppResult.Failure(AppError.NetworkUnavailable("Lost connection to the TV."))
            }
        } catch (t: Throwable) {
            LocalLog.w("DlnaRenderer", "SOAP $action failed", t)
            AppResult.Failure(AppError.NetworkUnavailable("Lost connection to the TV."))
        } finally {
            conn?.disconnect()
        }
    }

    companion object {
        private const val AV_TRANSPORT_NS = "urn:schemas-upnp-org:service:AVTransport:1"
        private const val SOAP_TIMEOUT_MS = 4_000

        private fun buildDidlMetadata(mediaUrl: String, title: String, mimeType: String): String {
            val safeMime = mimeType.ifBlank { "video/mp4" }
            return buildString {
                append("<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" ")
                append("xmlns:dc=\"http://purl.org/dc/elements/1.1/\" ")
                append("xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">")
                append("<item id=\"0\" parentID=\"-1\" restricted=\"1\">")
                append("<dc:title>${escapeXml(title)}</dc:title>")
                append("<upnp:class>object.item.videoItem</upnp:class>")
                append("<res protocolInfo=\"http-get:*:${escapeXml(safeMime)}:*\">${escapeXml(mediaUrl)}</res>")
                append("</item></DIDL-Lite>")
            }
        }

        private fun escapeXml(raw: String): String = raw
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

        private fun formatRelTime(ms: Long): String {
            val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
            val h = totalSeconds / 3600L
            val m = (totalSeconds % 3600L) / 60L
            val s = totalSeconds % 60L
            return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
        }

        private fun parseRelTimeMs(text: String?): Long {
            if (text.isNullOrBlank()) return 0L
            val parts = text.trim().substringBefore('.').split(':')
            if (parts.size != 3) return 0L
            val h = parts[0].toLongOrNull() ?: return 0L
            val m = parts[1].toLongOrNull() ?: return 0L
            val s = parts[2].toLongOrNull() ?: return 0L
            return ((h * 3600L) + (m * 60L) + s) * 1000L
        }

        private fun extractTagValue(xml: String, tagName: String): String? {
            val regex = Regex("<$tagName>(.*?)</$tagName>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            return regex.find(xml)?.groupValues?.getOrNull(1)?.trim()
        }
    }
}
