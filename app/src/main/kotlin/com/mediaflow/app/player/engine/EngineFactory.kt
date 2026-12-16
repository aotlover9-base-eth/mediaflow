package com.mediaflow.app.player.engine

import com.mediaflow.app.player.engine.libvlc.LibVlcEngine
import com.mediaflow.app.player.engine.mpv.LibMpvEngine
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * Instantiates the requested [PlaybackEngine] implementation on demand when opening media
 * or switching between libVLC and libmpv.
 */
@Singleton
class EngineFactory @Inject constructor(
    private val libVlcProvider: Provider<LibVlcEngine>,
    private val libMpvProvider: Provider<LibMpvEngine>,
) {
    fun create(type: EngineType): PlaybackEngine = when (type) {
        EngineType.LIBVLC -> libVlcProvider.get()
        EngineType.LIBMPV -> libMpvProvider.get()
    }
}
