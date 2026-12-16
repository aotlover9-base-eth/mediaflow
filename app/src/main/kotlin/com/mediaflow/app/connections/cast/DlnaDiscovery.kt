package com.mediaflow.app.connections.cast

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

data class DlnaDevice(
    val udn: String,
    val friendlyName: String,
    val locationUrl: String,
    val avTransportControlUrl: String,
)

/**
 * Discovers DLNA/UPnP MediaRenderer devices on the local Wi-Fi network via SSDP M-SEARCH
 * to 239.255.255.250:1900 while holding a MulticastLock only for the discovery window.
 */
@Singleton
class DlnaDiscovery @Inject constructor(
    @ApplicationContext private val context: Context,
    private val wifiManager: WifiManager?,
    private val dispatchers: DispatcherProvider,
) {
    private var multicastLock: WifiManager.MulticastLock? = null

    fun isOnWifi(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    suspend fun discoverRenderers(timeoutMs: Long = DISCOVERY_WINDOW_MS): AppResult<List<DlnaDevice>> =
        withContext(dispatchers.io) {
            if (!isOnWifi()) {
                return@withContext AppResult.Failure(
                    AppError.NetworkUnavailable("Connect to Wi-Fi to cast."),
                )
            }

            acquireMulticastLock()
            val locations = linkedSetOf<String>()
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket().apply {
                    soTimeout = SOCKET_POLL_TIMEOUT_MS
                    broadcast = true
                }
                val requestBytes = SSDP_SEARCH_PAYLOAD.toByteArray(Charsets.US_ASCII)
                val group = InetAddress.getByName(SSDP_MULTICAST_HOST)
                val packet = DatagramPacket(requestBytes, requestBytes.size, group, SSDP_PORT)
                socket.send(packet)

                val endAt = System.currentTimeMillis() + timeoutMs
                val buffer = ByteArray(4096)
                while (System.currentTimeMillis() < endAt) {
                    val response = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(response)
                        val text = String(response.data, 0, response.length, Charsets.UTF_8)
                        parseLocationHeader(text)?.let { locations.add(it) }
                    } catch (_: SocketTimeoutException) {
                        // Continue listening until discovery window ends.
                    }
                }
            } catch (t: Throwable) {
                LocalLog.w("DlnaDiscovery", "SSDP discovery failed", t)
                return@withContext AppResult.Failure(AppError.NetworkUnavailable(t.message))
            } finally {
                runCatching { socket?.close() }
                releaseMulticastLock()
            }

            val devices = locations.mapNotNull { loc -> fetchAndParseDescription(loc) }
                .distinctBy { it.udn.ifBlank { it.avTransportControlUrl } }
            AppResult.Success(devices)
        }

    fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        }
        multicastLock = null
    }

    private fun acquireMulticastLock() {
        runCatching {
            val lock = wifiManager?.createMulticastLock("mediaflow_dlna_ssdp")?.apply {
                setReferenceCounted(false)
                acquire()
            }
            multicastLock = lock
        }
    }

    private fun fetchAndParseDescription(locationUrl: String): DlnaDevice? = runCatching {
        val conn = (URL(locationUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = DESCRIPTION_TIMEOUT_MS
            readTimeout = DESCRIPTION_TIMEOUT_MS
        }
        val xml = try {
            if (conn.responseCode !in 200..299) return@runCatching null
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
        parseDeviceDescriptionXml(locationUrl, xml)
    }.getOrNull()

    companion object {
        private const val SSDP_MULTICAST_HOST = "239.255.255.250"
        private const val SSDP_PORT = 1900
        private const val DISCOVERY_WINDOW_MS = 3_000L
        private const val SOCKET_POLL_TIMEOUT_MS = 500
        private const val DESCRIPTION_TIMEOUT_MS = 2_500

        private const val AV_TRANSPORT_TYPE = "urn:schemas-upnp-org:service:AVTransport:1"

        private val SSDP_SEARCH_PAYLOAD = buildString {
            append("M-SEARCH * HTTP/1.1\r\n")
            append("HOST: 239.255.255.250:1900\r\n")
            append("MAN: \"ssdp:discover\"\r\n")
            append("MX: 2\r\n")
            append("ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n")
            append("\r\n")
        }

        internal fun parseLocationHeader(ssdpResponse: String): String? {
            return ssdpResponse.lineSequence()
                .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
                ?.substringAfter(':')
                ?.trim()
                ?.takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
        }

        internal fun parseDeviceDescriptionXml(locationUrl: String, xml: String): DlnaDevice? {
            val parser = XmlPullParserFactory.newInstance().newPullParser()
            parser.setInput(StringReader(xml))

            var friendlyName = ""
            var udn = ""
            var urlBase = ""
            var inService = false
            var currentServiceType = ""
            var currentControlUrl = ""
            var avTransportControlUrl: String? = null
            var currentTag = ""

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        currentTag = parser.name.orEmpty()
                        if (currentTag.equals("service", ignoreCase = true)) {
                            inService = true
                            currentServiceType = ""
                            currentControlUrl = ""
                        }
                    }
                    XmlPullParser.TEXT -> {
                        val text = parser.text?.trim().orEmpty()
                        if (text.isNotEmpty()) {
                            when {
                                currentTag.equals("friendlyName", ignoreCase = true) && friendlyName.isEmpty() ->
                                    friendlyName = text
                                currentTag.equals("UDN", ignoreCase = true) && udn.isEmpty() ->
                                    udn = text
                                currentTag.equals("URLBase", ignoreCase = true) && urlBase.isEmpty() ->
                                    urlBase = text
                                inService && currentTag.equals("serviceType", ignoreCase = true) ->
                                    currentServiceType = text
                                inService && currentTag.equals("controlURL", ignoreCase = true) ->
                                    currentControlUrl = text
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name.equals("service", ignoreCase = true)) {
                            if (currentServiceType == AV_TRANSPORT_TYPE && currentControlUrl.isNotEmpty()) {
                                avTransportControlUrl = resolveUrl(urlBase.ifEmpty { locationUrl }, currentControlUrl)
                            }
                            inService = false
                        }
                        currentTag = ""
                    }
                }
                eventType = parser.next()
            }

            val controlUrl = avTransportControlUrl ?: return null
            return DlnaDevice(
                udn = udn,
                friendlyName = friendlyName.ifBlank { URL(locationUrl).host },
                locationUrl = locationUrl,
                avTransportControlUrl = controlUrl,
            )
        }

        private fun resolveUrl(base: String, relative: String): String =
            runCatching { URL(URL(base), relative).toString() }.getOrDefault(relative)
    }
}
