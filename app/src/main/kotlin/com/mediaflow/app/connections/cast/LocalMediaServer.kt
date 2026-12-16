package com.mediaflow.app.connections.cast

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.logging.LocalLog
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedInputStream
import java.io.FileInputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Embedded HTTP/1.1 range server bound to the Wi-Fi IPv4 address on a free port in 8900..8999.
 * Every URL includes a per-session random token; requests without a matching token receive 404.
 */
@Singleton
class LocalMediaServer @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var executor: ExecutorService? = null
    @Volatile private var acceptThread: Thread? = null
    @Volatile private var activeToken: String = ""
    @Volatile private var activeUri: Uri? = null
    @Volatile private var activeMimeType: String = "video/mp4"
    @Volatile private var running = false

    private val lastRequestMs = AtomicLong(0L)
    private val random = SecureRandom()

    val lastRequestTimestampMs: Long
        get() = lastRequestMs.get()

    fun start(
        mediaUri: Uri,
        mimeType: String,
    ): AppResult<String> {
        stop()

        val wifiIp = findWifiIpv4Address()
            ?: return AppResult.Failure(AppError.NetworkUnavailable("Connect to Wi-Fi to cast."))

        val token = generateToken()
        val socket = openPortInRange(wifiIp)
            ?: return AppResult.Failure(AppError.NetworkUnavailable("No free casting port in 8900..8999."))

        activeToken = token
        activeUri = mediaUri
        activeMimeType = mimeType.ifBlank { "video/mp4" }
        serverSocket = socket
        running = true
        lastRequestMs.set(System.currentTimeMillis())

        val pool = Executors.newCachedThreadPool()
        executor = pool
        acceptThread = Thread({
            while (running && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    pool.execute { handleClient(client) }
                } catch (_: Throwable) {
                    if (running) LocalLog.d("LocalMediaServer", "Accept loop ended")
                    break
                }
            }
        }, "MediaFlowCastServer").apply {
            isDaemon = true
            start()
        }

        val hostAddress = wifiIp.hostAddress ?: return AppResult.Failure(AppError.NetworkUnavailable())
        return AppResult.Success("http://$hostAddress:${socket.localPort}/$token/media")
    }

    fun stop() {
        running = false
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread?.interrupt()
        acceptThread = null
        executor?.shutdownNow()
        executor = null
        activeUri = null
        activeToken = ""
    }

    private fun handleClient(client: Socket) {
        client.use { socket ->
            val reader = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) {
                writeStatus(socket.getOutputStream(), "400 Bad Request")
                return
            }
            val method = parts[0].uppercase()
            val path = parts[1].substringBefore('?')

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }

            val expectedPath = "/$activeToken/media"
            if (path != expectedPath) {
                writeStatus(socket.getOutputStream(), "404 Not Found")
                return
            }

            val targetUri = activeUri ?: run {
                writeStatus(socket.getOutputStream(), "404 Not Found")
                return
            }
            lastRequestMs.set(System.currentTimeMillis())

            if (method != "GET" && method != "HEAD") {
                writeStatus(socket.getOutputStream(), "405 Method Not Allowed")
                return
            }

            val pfd: ParcelFileDescriptor? = runCatching {
                context.contentResolver.openFileDescriptor(targetUri, "r")
            }.getOrNull()

            if (pfd == null) {
                writeStatus(socket.getOutputStream(), "404 Not Found")
                return
            }

            pfd.use { descriptor ->
                val totalLength = descriptor.statSize
                if (totalLength <= 0L) {
                    writeStatus(socket.getOutputStream(), "404 Not Found")
                    return
                }

                val rangeHeader = headers["range"]
                val range = parseRangeHeader(rangeHeader, totalLength)
                if (rangeHeader != null && range == null) {
                    val out = socket.getOutputStream()
                    out.write(
                        "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$totalLength\r\nConnection: close\r\n\r\n"
                            .toByteArray(Charsets.US_ASCII),
                    )
                    out.flush()
                    return
                }

                val start = range?.first ?: 0L
                val end = range?.last ?: (totalLength - 1L)
                val contentLength = end - start + 1L
                val statusLine = if (range != null) "206 Partial Content" else "200 OK"

                val out = socket.getOutputStream()
                val headerText = buildString {
                    append("HTTP/1.1 $statusLine\r\n")
                    append("Content-Type: $activeMimeType\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    append("Content-Length: $contentLength\r\n")
                    if (range != null) {
                        append("Content-Range: bytes $start-$end/$totalLength\r\n")
                    }
                    append("Connection: close\r\n\r\n")
                }
                out.write(headerText.toByteArray(Charsets.US_ASCII))

                if (method == "GET") {
                    FileInputStream(descriptor.fileDescriptor).use { fis ->
                        fis.channel.position(start)
                        val buffered = BufferedInputStream(fis, 32 * 1024)
                        val buffer = ByteArray(32 * 1024)
                        var remaining = contentLength
                        while (remaining > 0L && running) {
                            val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                            val read = buffered.read(buffer, 0, toRead)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                            remaining -= read
                        }
                    }
                }
                out.flush()
            }
        }
    }

    private fun writeStatus(out: OutputStream, status: String) {
        runCatching {
            out.write("HTTP/1.1 $status\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
            out.flush()
        }
    }

    private fun openPortInRange(address: InetAddress): ServerSocket? {
        for (port in PORT_MIN..PORT_MAX) {
            val socket = runCatching { ServerSocket(port, 8, address) }.getOrNull()
            if (socket != null) return socket
        }
        return null
    }

    private fun findWifiIpv4Address(): InetAddress? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        val network = cm.activeNetwork ?: return null
        val links = cm.getLinkProperties(network)?.linkAddresses.orEmpty()
        return links.mapNotNull { it.address as? Inet4Address }
            .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
            ?: links.mapNotNull { it.address as? Inet4Address }.firstOrNull { !it.isLoopbackAddress }
    }

    private fun generateToken(): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val PORT_MIN = 8900
        const val PORT_MAX = 8999

        internal fun parseRangeHeader(header: String?, totalLength: Long): LongRange? {
            if (header.isNullOrBlank() || totalLength <= 0L) return null
            val spec = header.trim()
            if (!spec.startsWith("bytes=", ignoreCase = true)) return null
            val rangePart = spec.substringAfter('=').substringBefore(',').trim()
            val dash = rangePart.indexOf('-')
            if (dash < 0) return null
            val startStr = rangePart.substring(0, dash).trim()
            val endStr = rangePart.substring(dash + 1).trim()
            return if (startStr.isEmpty()) {
                val suffix = endStr.toLongOrNull() ?: return null
                if (suffix <= 0L) return null
                val start = (totalLength - suffix).coerceAtLeast(0L)
                start until totalLength
            } else {
                val start = startStr.toLongOrNull() ?: return null
                if (start < 0L || start >= totalLength) return null
                val end = if (endStr.isEmpty()) {
                    totalLength - 1L
                } else {
                    (endStr.toLongOrNull() ?: return null).coerceAtMost(totalLength - 1L)
                }
                if (end < start) return null
                start..end
            }
        }
    }
}
