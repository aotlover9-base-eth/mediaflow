package com.mediaflow.app.connections.cast

import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.data.prefs.SettingsStore
import com.mediaflow.app.player.controller.QueueItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class CastState(
    val isScanning: Boolean = false,
    val wifiConnected: Boolean = true,
    val devices: List<DlnaDevice> = emptyList(),
    val hasScannedOnce: Boolean = false,
    val connectedDevice: DlnaDevice? = null,
    val castingItem: QueueItem? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val incompatibleWarningDevice: DlnaDevice? = null,
    val connectionLost: Boolean = false,
)

/**
 * Coordinates DLNA renderer discovery, LocalMediaServer lifecycle, AVTransport commands,
 * 2-second status polling, and idle timeout auto-stop (prompt.md §16).
 */
@Singleton
class CastController @Inject constructor(
    private val discovery: DlnaDiscovery,
    private val renderer: DlnaRenderer,
    private val localMediaServer: LocalMediaServer,
    private val settingsStore: SettingsStore,
    dispatchers: DispatcherProvider,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.main)

    private val _state = MutableStateFlow(CastState(wifiConnected = discovery.isOnWifi()))
    val state: StateFlow<CastState> = _state.asStateFlow()

    private var pollJob: Job? = null

    fun scanDevices() {
        val wifiOk = discovery.isOnWifi()
        _state.update {
            it.copy(
                wifiConnected = wifiOk,
                isScanning = wifiOk,
                incompatibleWarningDevice = null,
            )
        }
        if (!wifiOk) return

        scope.launch {
            when (val res = discovery.discoverRenderers()) {
                is AppResult.Success -> _state.update {
                    it.copy(
                        isScanning = false,
                        hasScannedOnce = true,
                        devices = res.data,
                    )
                }
                is AppResult.Failure -> _state.update {
                    it.copy(
                        isScanning = false,
                        hasScannedOnce = true,
                        wifiConnected = discovery.isOnWifi(),
                    )
                }
            }
        }
    }

    fun onSheetClosed() {
        discovery.releaseMulticastLock()
    }

    fun startCast(
        device: DlnaDevice,
        item: QueueItem,
        forceTryAnyway: Boolean = false,
    ) {
        if (!forceTryAnyway && !isLikelyDlnaSupported(item.mimeType, item.title)) {
            _state.update { it.copy(incompatibleWarningDevice = device, castingItem = item) }
            return
        }

        val scheme = item.uri.scheme?.lowercase()
        val mediaUrl = if (scheme == "http" || scheme == "https") {
            item.uri.toString()
        } else {
            when (val started = localMediaServer.start(item.uri, item.mimeType)) {
                is AppResult.Success -> started.data
                is AppResult.Failure -> {
                    _state.update { it.copy(wifiConnected = discovery.isOnWifi(), connectionLost = true) }
                    return
                }
            }
        }

        _state.update {
            it.copy(
                incompatibleWarningDevice = null,
                connectionLost = false,
                connectedDevice = device,
                castingItem = item,
            )
        }

        scope.launch {
            val setRes = renderer.setAvTransportUri(
                controlUrl = device.avTransportControlUrl,
                mediaUrl = mediaUrl,
                title = item.title,
                mimeType = item.mimeType,
            )
            if (setRes is AppResult.Failure) {
                _state.update { it.copy(connectionLost = true) }
                return@launch
            }
            if (renderer.play(device.avTransportControlUrl) is AppResult.Failure) {
                _state.update { it.copy(connectionLost = true) }
                return@launch
            }
            _state.update { it.copy(isPlaying = true, connectionLost = false) }
            startPolling(device)
        }
    }

    fun play() {
        val device = _state.value.connectedDevice ?: return
        scope.launch {
            if (renderer.play(device.avTransportControlUrl) is AppResult.Success) {
                _state.update { it.copy(isPlaying = true, connectionLost = false) }
            } else {
                _state.update { it.copy(connectionLost = true) }
            }
        }
    }

    fun pause() {
        val device = _state.value.connectedDevice ?: return
        scope.launch {
            if (renderer.pause(device.avTransportControlUrl) is AppResult.Success) {
                _state.update { it.copy(isPlaying = false, connectionLost = false) }
            } else {
                _state.update { it.copy(connectionLost = true) }
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val device = _state.value.connectedDevice ?: return
        scope.launch {
            renderer.seek(device.avTransportControlUrl, positionMs)
        }
    }

    fun reconnect() {
        val device = _state.value.connectedDevice ?: return
        val item = _state.value.castingItem ?: return
        startCast(device, item, forceTryAnyway = true)
    }

    fun stopCasting() {
        pollJob?.cancel()
        pollJob = null
        val device = _state.value.connectedDevice
        localMediaServer.stop()
        _state.update {
            it.copy(
                connectedDevice = null,
                isPlaying = false,
                connectionLost = false,
                incompatibleWarningDevice = null,
            )
        }
        if (device != null) {
            scope.launch {
                renderer.stop(device.avTransportControlUrl)
            }
        }
    }

    private fun startPolling(device: DlnaDevice) {
        pollJob?.cancel()
        pollJob = scope.launch {
            var sawPlaying = false
            while (true) {
                delay(POLL_INTERVAL_MS)
                val settings = settingsStore.settings.first()
                val idleLimitMs = settings.castIdleMinutes.coerceIn(1, 30) * 60_000L
                val lastReq = localMediaServer.lastRequestTimestampMs
                if (lastReq > 0L && System.currentTimeMillis() - lastReq > idleLimitMs && !_state.value.isPlaying) {
                    stopCasting()
                    break
                }

                when (val transport = renderer.getTransportInfo(device.avTransportControlUrl)) {
                    is AppResult.Success -> {
                        val tState = transport.data.transportState.uppercase()
                        val playingNow = tState == "PLAYING" || tState == "TRANSITIONING"
                        if (playingNow) sawPlaying = true
                        if (sawPlaying && tState == "STOPPED") {
                            stopCasting()
                            break
                        }
                        _state.update { it.copy(isPlaying = playingNow, connectionLost = false) }
                    }
                    is AppResult.Failure -> {
                        _state.update { it.copy(connectionLost = true) }
                    }
                }

                val pos = renderer.getPositionInfo(device.avTransportControlUrl)
                if (pos is AppResult.Success) {
                    _state.update {
                        it.copy(
                            positionMs = pos.data.positionMs,
                            durationMs = pos.data.durationMs,
                        )
                    }
                }
            }
        }
    }

    companion object {
        private const val POLL_INTERVAL_MS = 2_000L

        internal fun isLikelyDlnaSupported(mimeType: String, fileName: String): Boolean {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            return mimeType.equals("video/mp4", ignoreCase = true) ||
                mimeType.equals("video/x-matroska", ignoreCase = true) ||
                ext in setOf("mp4", "m4v", "mkv", "ts", "avi", "mov")
        }
    }
}
