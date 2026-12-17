package com.mediaflow.app.connections.auto

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService as AndroidXMediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.mediaflow.app.player.controller.PlaybackController
import com.mediaflow.app.player.session.MediaSessionPlayerAdapter
import com.mediaflow.app.player.session.PlaybackNotificationProvider
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * S28 Android Auto MediaLibraryService exposing the local video browse tree and sharing
 * PlaybackController's queue and audio-only transport controls with the car head unit.
 */
@AndroidEntryPoint
class MediaLibraryService : AndroidXMediaLibraryService() {

    @Inject lateinit var controller: PlaybackController
    @Inject lateinit var autoTree: AutoTree

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateJob: Job? = null
    private var playerAdapter: MediaSessionPlayerAdapter? = null
    private var mediaLibrarySession: MediaLibrarySession? = null

    private val libraryCallback = object : MediaLibrarySession.Callback {

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            return Futures.immediateFuture(LibraryResult.ofItem(autoTree.buildRootItem(), params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            serviceScope.launch {
                runCatching { autoTree.getChildren(parentId, page, pageSize) }
                    .onSuccess { children ->
                        future.set(LibraryResult.ofItemList(ImmutableList.copyOf(children), params))
                    }
                    .onFailure {
                        future.set(LibraryResult.ofError(LibraryResult.RESULT_ERROR_IO))
                    }
            }
            return future
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val future = SettableFuture.create<LibraryResult<MediaItem>>()
            serviceScope.launch {
                val item = runCatching { autoTree.getItem(mediaId) }.getOrNull()
                if (item != null) {
                    future.set(LibraryResult.ofItem(item, null))
                } else {
                    future.set(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
                }
            }
            return future
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            val future = SettableFuture.create<MutableList<MediaItem>>()
            serviceScope.launch {
                val ids = mediaItems.map { it.mediaId }
                val queueItems = autoTree.resolveQueueItems(ids)
                if (queueItems.isNotEmpty()) {
                    controller.openQueue(queueItems, startIndex = 0, startFromZero = false)
                }
                future.set(mediaItems)
            }
            return future
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val adapter = MediaSessionPlayerAdapter(mainLooper, controller)
        playerAdapter = adapter
        mediaLibrarySession = MediaLibrarySession.Builder(this, adapter, libraryCallback)
            .setId("mediaflow_library_session")
            .build()
        setMediaNotificationProvider(PlaybackNotificationProvider(this))

        stateJob = serviceScope.launch {
            controller.state.collect { state ->
                adapter.updateFromController(state)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaLibrarySession

    override fun onDestroy() {
        stateJob?.cancel()
        serviceScope.cancel()
        mediaLibrarySession?.release()
        mediaLibrarySession = null
        playerAdapter?.release()
        playerAdapter = null
        super.onDestroy()
    }
}
