package com.mediaflow.app.data.files

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import com.mediaflow.app.data.db.daos.MediaItemDao
import com.mediaflow.app.data.db.daos.SkipMarkerDao
import com.mediaflow.app.data.db.entities.MediaItemEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

enum class ColorMatrixOverride(val label: String) {
    AUTO("Auto"),
    BT_601("BT.601"),
    BT_709("BT.709"),
    BT_2020("BT.2020"),
}

data class VideoFileInfo(
    val mediaId: String,
    val displayName: String,
    val sourceUri: String,
    val sourceType: String,
    val folderName: String,
    val isNetwork: Boolean,
    val displayPath: String?,
    val container: String?,
    val videoCodec: String?,
    val width: Int,
    val height: Int,
    val displayAspectRatio: String?,
    val frameRate: Float,
    val bitDepth: Int?,
    val hdrType: String?,
    val colorPrimaries: String?,
    val colorTransfer: String?,
    val colorMatrixAndRange: String?,
    val bitrateBps: Long?,
    val durationMs: Long,
    val sizeBytes: Long,
    val audioTracksSummary: List<String>,
    val subtitleTracksSummary: List<String>,
    val chapterCount: Int?,
    val assumedColorMatrix709: Boolean?,
    val colorMatrixOverride: ColorMatrixOverride,
    val hasSkipMarkers: Boolean,
)

/**
 * Extracts media facts (container, codecs, resolution, DAR, HDR/color space, tracks) for S15
 * without exposing credentials or crashing on unreadable sources.
 */
@Singleton
class FileInfoReader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaItemDao: MediaItemDao,
    private val skipMarkerDao: SkipMarkerDao,
    private val dispatchers: DispatcherProvider,
) {
    private val prefs by lazy {
        context.getSharedPreferences("mediaflow_color_overrides", Context.MODE_PRIVATE)
    }

    suspend fun readVideoInfo(
        mediaId: String,
        fallbackUri: String? = null,
        fallbackTitle: String? = null,
        fallbackMime: String? = null,
        liveAudioTracks: List<String> = emptyList(),
        liveSubtitleTracks: List<String> = emptyList(),
        liveChapterCount: Int? = null,
    ): VideoFileInfo = withContext(dispatchers.io) {
        val entity = mediaItemDao.getById(mediaId)
        val uri = entity?.sourceUri ?: fallbackUri.orEmpty()
        val displayName = entity?.displayName ?: fallbackTitle ?: "Unknown"
        val sourceType = entity?.sourceType ?: "mediastore"
        val isNetwork = FileOperations.isNetworkSource(sourceType, uri)
        val skipMarkers = skipMarkerDao.getForMedia(mediaId)

        val extracted = if (!isNetwork && uri.isNotBlank()) {
            extractLocalTrackFacts(Uri.parse(uri))
        } else {
            ExtractedFacts()
        }

        val width = extracted.width.takeIf { it > 0 } ?: (entity?.width ?: 0)
        val height = extracted.height.takeIf { it > 0 } ?: (entity?.height ?: 0)
        val durationMs = extracted.durationMs.takeIf { it > 0L } ?: (entity?.durationMs ?: 0L)
        val frameRate = extracted.frameRate.takeIf { it > 0f } ?: (entity?.frameRate ?: 0f)
        val videoCodec = extracted.videoCodec ?: entity?.videoCodec?.takeIf { it.isNotBlank() }
        val audioTracks = when {
            liveAudioTracks.isNotEmpty() -> liveAudioTracks
            extracted.audioTracks.isNotEmpty() -> extracted.audioTracks
            !entity?.audioCodec.isNullOrBlank() -> listOf(entity!!.audioCodec)
            else -> emptyList()
        }
        val subtitleTracks = when {
            liveSubtitleTracks.isNotEmpty() -> liveSubtitleTracks
            extracted.subtitleTracks.isNotEmpty() -> extracted.subtitleTracks
            else -> emptyList()
        }

        val hdrType = extracted.hdrType ?: entity?.hdrType?.takeIf { it.isNotBlank() }
        val inferred709 = if (extracted.colorMatrix == null && height > 0) {
            height >= 720
        } else {
            null
        }
        val matrixLabel = extracted.colorMatrix ?: when {
            height >= 720 -> "BT.709 (inferred)"
            height > 0 -> "BT.601 (inferred)"
            else -> null
        }
        val matrixAndRange = listOfNotNull(matrixLabel, extracted.colorRange)
            .joinToString(" ")
            .takeIf { it.isNotBlank() }

        val container = resolveContainerLabel(displayName, entity?.mimeType ?: fallbackMime)
        val safePath = if (isNetwork) null else resolveDisplayPath(entity, uri)

        VideoFileInfo(
            mediaId = mediaId,
            displayName = displayName,
            sourceUri = uri,
            sourceType = sourceType,
            folderName = entity?.folderName.orEmpty(),
            isNetwork = isNetwork,
            displayPath = safePath,
            container = container,
            videoCodec = videoCodec,
            width = width,
            height = height,
            displayAspectRatio = computeDisplayAspectRatio(width, height),
            frameRate = frameRate,
            bitDepth = extracted.bitDepth,
            hdrType = hdrType,
            colorPrimaries = extracted.colorPrimaries,
            colorTransfer = extracted.colorTransfer,
            colorMatrixAndRange = matrixAndRange,
            bitrateBps = extracted.bitrateBps,
            durationMs = durationMs,
            sizeBytes = entity?.sizeBytes ?: 0L,
            audioTracksSummary = audioTracks,
            subtitleTracksSummary = subtitleTracks,
            chapterCount = liveChapterCount,
            assumedColorMatrix709 = inferred709,
            colorMatrixOverride = getColorMatrixOverride(mediaId),
            hasSkipMarkers = skipMarkers != null,
        )
    }

    fun getColorMatrixOverride(mediaId: String): ColorMatrixOverride {
        val raw = prefs.getString(mediaId, null) ?: return ColorMatrixOverride.AUTO
        return ColorMatrixOverride.entries.firstOrNull { it.name == raw } ?: ColorMatrixOverride.AUTO
    }

    fun setColorMatrixOverride(mediaId: String, override: ColorMatrixOverride) {
        prefs.edit().putString(mediaId, override.name).apply()
    }

    private fun extractLocalTrackFacts(uri: Uri): ExtractedFacts {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            var width = 0
            var height = 0
            var durationMs = 0L
            var frameRate = 0f
            var videoCodec: String? = null
            var bitrateBps: Long? = null
            var bitDepth: Int? = null
            var hdrType: String? = null
            var colorPrimaries: String? = null
            var colorTransfer: String? = null
            var colorMatrix: String? = null
            var colorRange: String? = null
            val audioTracks = mutableListOf<String>()
            val subtitleTracks = mutableListOf<String>()

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                when {
                    mime.startsWith("video/") -> {
                        if (width == 0 && format.containsKey(MediaFormat.KEY_WIDTH)) {
                            width = format.getInteger(MediaFormat.KEY_WIDTH)
                        }
                        if (height == 0 && format.containsKey(MediaFormat.KEY_HEIGHT)) {
                            height = format.getInteger(MediaFormat.KEY_HEIGHT)
                        }
                        if (durationMs == 0L && format.containsKey(MediaFormat.KEY_DURATION)) {
                            durationMs = format.getLong(MediaFormat.KEY_DURATION) / 1000L
                        }
                        if (frameRate == 0f && format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                            frameRate = runCatching { format.getFloat(MediaFormat.KEY_FRAME_RATE) }
                                .getOrElse { format.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat() }
                        }
                        if (videoCodec == null) {
                            videoCodec = friendlyCodecName(mime)
                        }
                        if (bitrateBps == null && format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                            bitrateBps = format.getInteger(MediaFormat.KEY_BIT_RATE).toLong().takeIf { it > 0L }
                        }
                        if (format.containsKey(MediaFormat.KEY_COLOR_STANDARD)) {
                            val std = format.getInteger(MediaFormat.KEY_COLOR_STANDARD)
                            colorMatrix = mapColorStandard(std)
                            colorPrimaries = mapColorStandard(std)
                        }
                        if (format.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
                            val tr = format.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
                            colorTransfer = mapColorTransfer(tr)
                            if (hdrType == null) {
                                hdrType = inferHdrFromTransfer(tr, mime)
                            }
                        }
                        if (format.containsKey(MediaFormat.KEY_COLOR_RANGE)) {
                            colorRange = mapColorRange(format.getInteger(MediaFormat.KEY_COLOR_RANGE))
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                            format.containsKey("color-format")
                        ) {
                            bitDepth = bitDepth
                        }
                        if (hdrType != null && bitDepth == null) {
                            bitDepth = 10
                        }
                    }
                    mime.startsWith("audio/") -> {
                        val lang = format.getStringOrNull(MediaFormat.KEY_LANGUAGE)
                        val ch = format.getIntOrNull(MediaFormat.KEY_CHANNEL_COUNT)
                        val sr = format.getIntOrNull(MediaFormat.KEY_SAMPLE_RATE)
                        val parts = buildList {
                            add(friendlyCodecName(mime))
                            if (!lang.isNullOrBlank() && lang != "und") add(lang.uppercase(Locale.US))
                            if (ch != null && ch > 0) add("${ch}ch")
                            if (sr != null && sr > 0) add("${sr / 1000} kHz")
                        }
                        audioTracks.add(parts.joinToString(" • "))
                    }
                    mime.startsWith("text/") || mime.contains("sub") || mime.contains("cea") -> {
                        val lang = format.getStringOrNull(MediaFormat.KEY_LANGUAGE)
                        val subLabel = listOfNotNull(
                            lang?.takeIf { it.isNotBlank() && it != "und" }?.uppercase(Locale.US),
                            friendlyCodecName(mime),
                        ).joinToString(" ")
                        if (subLabel.isNotBlank()) subtitleTracks.add(subLabel)
                    }
                }
            }

            ExtractedFacts(
                width = width,
                height = height,
                durationMs = durationMs,
                frameRate = frameRate,
                videoCodec = videoCodec,
                bitrateBps = bitrateBps,
                bitDepth = bitDepth,
                hdrType = hdrType,
                colorPrimaries = colorPrimaries,
                colorTransfer = colorTransfer,
                colorMatrix = colorMatrix,
                colorRange = colorRange,
                audioTracks = audioTracks,
                subtitleTracks = subtitleTracks,
            )
        } catch (t: Throwable) {
            LocalLog.d("FileInfoReader", "MediaExtractor skipped for $uri: ${t.message}")
            ExtractedFacts()
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun resolveDisplayPath(entity: MediaItemEntity?, uri: String): String? {
        if (entity != null && entity.folderName.isNotBlank()) {
            return "${entity.folderName}/${entity.displayName}"
        }
        return uri.takeIf { it.isNotBlank() }?.let { FileOperations.sanitizeUrlForDisplayOrShare(it) }
    }

    private data class ExtractedFacts(
        val width: Int = 0,
        val height: Int = 0,
        val durationMs: Long = 0L,
        val frameRate: Float = 0f,
        val videoCodec: String? = null,
        val bitrateBps: Long? = null,
        val bitDepth: Int? = null,
        val hdrType: String? = null,
        val colorPrimaries: String? = null,
        val colorTransfer: String? = null,
        val colorMatrix: String? = null,
        val colorRange: String? = null,
        val audioTracks: List<String> = emptyList(),
        val subtitleTracks: List<String> = emptyList(),
    )

    companion object {
        fun computeDisplayAspectRatio(width: Int, height: Int): String? {
            if (width <= 0 || height <= 0) return null
            val g = gcd(width, height)
            val rw = width / g
            val rh = height / g
            val ratio = width.toFloat() / height.toFloat()
            val rounded = ((ratio * 100f).roundToInt() / 100f)
            return if (rw <= 32 && rh <= 32) {
                "$rw:$rh"
            } else {
                String.format(Locale.US, "%.2f:1", rounded)
            }
        }

        fun inferMatrixAssumption(height: Int): String? = when {
            height >= 720 -> "BT.709"
            height > 0 -> "BT.601"
            else -> null
        }

        private fun gcd(a: Int, b: Int): Int {
            var x = a
            var y = b
            while (y != 0) {
                val t = x % y
                x = y
                y = t
            }
            return x.coerceAtLeast(1)
        }

        private fun resolveContainerLabel(displayName: String, mimeType: String?): String? {
            val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
            return when (ext) {
                "mkv" -> "Matroska (MKV)"
                "mp4", "m4v" -> "MPEG-4 (MP4)"
                "webm" -> "WebM"
                "mov" -> "QuickTime (MOV)"
                "avi" -> "AVI"
                "ts", "m2ts" -> "MPEG-TS"
                else -> mimeType?.substringAfter('/')?.uppercase(Locale.US)?.takeIf { it.isNotBlank() }
            }
        }

        private fun friendlyCodecName(mime: String): String = when (mime.lowercase(Locale.US)) {
            "video/hevc" -> "HEVC (H.265)"
            "video/avc" -> "AVC (H.264)"
            "video/av01" -> "AV1"
            "video/x-vnd.on2.vp9" -> "VP9"
            "video/dolby-vision" -> "Dolby Vision"
            "audio/mp4a-latm" -> "AAC"
            "audio/ac3" -> "AC-3"
            "audio/eac3" -> "E-AC-3"
            "audio/opus" -> "Opus"
            "audio/flac" -> "FLAC"
            "application/x-subrip" -> "SRT"
            "text/vtt" -> "VTT"
            "text/x-ssa" -> "ASS/SSA"
            else -> mime.substringAfter('/').uppercase(Locale.US)
        }

        private fun mapColorStandard(value: Int): String? = when (value) {
            MediaFormat.COLOR_STANDARD_BT709 -> "BT.709"
            MediaFormat.COLOR_STANDARD_BT601_PAL,
            MediaFormat.COLOR_STANDARD_BT601_NTSC -> "BT.601"
            MediaFormat.COLOR_STANDARD_BT2020 -> "BT.2020"
            else -> null
        }

        private fun mapColorTransfer(value: Int): String? = when (value) {
            MediaFormat.COLOR_TRANSFER_SDR_VIDEO -> "SDR (BT.1886)"
            MediaFormat.COLOR_TRANSFER_ST2084 -> "PQ (ST 2084)"
            MediaFormat.COLOR_TRANSFER_HLG -> "HLG"
            MediaFormat.COLOR_TRANSFER_LINEAR -> "Linear"
            else -> null
        }

        private fun inferHdrFromTransfer(transfer: Int, mime: String): String = when {
            mime.equals("video/dolby-vision", ignoreCase = true) -> "Dolby Vision"
            transfer == MediaFormat.COLOR_TRANSFER_ST2084 -> "HDR10"
            transfer == MediaFormat.COLOR_TRANSFER_HLG -> "HLG"
            else -> "SDR"
        }

        private fun mapColorRange(value: Int): String? = when (value) {
            MediaFormat.COLOR_RANGE_FULL -> "Full"
            MediaFormat.COLOR_RANGE_LIMITED -> "Limited"
            else -> null
        }

        private fun MediaFormat.getStringOrNull(key: String): String? =
            if (containsKey(key)) runCatching { getString(key) }.getOrNull() else null

        private fun MediaFormat.getIntOrNull(key: String): Int? =
            if (containsKey(key)) runCatching { getInteger(key) }.getOrNull() else null
    }
}
