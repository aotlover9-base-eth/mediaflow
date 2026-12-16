package com.mediaflow.app.player.subtitles

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.mediaflow.app.core.logging.LocalLog
import com.mediaflow.app.player.engine.MediaTrackInfo
import java.io.File
import java.util.Locale

data class DiscoveredSubtitle(
    val uri: Uri,
    val fileName: String,
    val extension: String,
    val languageHint: String,
)

/**
 * Discovers sidecar subtitle files (.srt, .vtt, .ass, .ssa) sharing the video's base name
 * and resolves preferred audio/subtitle track selection (prompt.md §10.5-10.6).
 */
object SubtitleFinder {

    val SUPPORTED_EXTENSIONS: Set<String> = setOf("srt", "vtt", "ass", "ssa")

    private val IMAGE_SUBTITLE_CODECS: Set<String> = setOf(
        "pgs",
        "hdmv_pgs_subtitle",
        "s_hdmv/pgs",
        "vobsub",
        "dvd_subtitle",
        "dvdsub",
        "s_vobsub",
        "dvb_subtitle",
        "dvbsub",
        "xsub",
        "arib",
    )

    fun isSupportedSubtitleFile(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        return ext in SUPPORTED_EXTENSIONS
    }

    fun isImageSubtitleCodec(codecOrFormat: String): Boolean {
        val normalized = codecOrFormat.trim().lowercase(Locale.US)
        if (normalized.isEmpty()) return false
        return IMAGE_SUBTITLE_CODECS.any { normalized.contains(it) }
    }

    /**
     * Matches files in [candidateFileNames] that share [videoFileName]'s base name
     * (exact match or `<base>.<lang>.<ext>`).
     */
    fun matchSidecarFileNames(videoFileName: String, candidateFileNames: List<String>): List<String> {
        val videoBase = videoFileName.substringBeforeLast('.', videoFileName)
        if (videoBase.isBlank()) return emptyList()
        return candidateFileNames.filter { candidate ->
            if (!isSupportedSubtitleFile(candidate)) return@filter false
            val candidateNoExt = candidate.substringBeforeLast('.')
            candidateNoExt.equals(videoBase, ignoreCase = true) ||
                candidateNoExt.startsWith("$videoBase.", ignoreCase = true)
        }.sorted()
    }

    fun extractLanguageHint(videoFileName: String, subtitleFileName: String): String {
        val videoBase = videoFileName.substringBeforeLast('.', videoFileName)
        val subNoExt = subtitleFileName.substringBeforeLast('.')
        if (subNoExt.length <= videoBase.length) return ""
        val suffix = subNoExt.substring(videoBase.length).trimStart('.')
        return suffix.substringBefore('.').takeIf { it.length in 2..8 }.orEmpty()
    }

    /**
     * Scans the parent directory of a `file://` URI or queries MediaStore siblings for a `content://` URI.
     */
    fun findMatchingSubtitles(context: Context, videoUri: Uri, videoDisplayName: String): List<DiscoveredSubtitle> {
        return runCatching {
            when (videoUri.scheme?.lowercase(Locale.US)) {
                "file" -> findInLocalDirectory(videoUri, videoDisplayName)
                "content" -> findInMediaStoreDirectory(context, videoUri, videoDisplayName)
                else -> emptyList()
            }
        }.onFailure { err ->
            LocalLog.w("SubtitleFinder", "Sidecar subtitle scan failed: ${err.message}")
        }.getOrDefault(emptyList())
    }

    private fun findInLocalDirectory(videoUri: Uri, videoDisplayName: String): List<DiscoveredSubtitle> {
        val path = videoUri.path ?: return emptyList()
        val videoFile = File(path)
        val parent = videoFile.parentFile ?: return emptyList()
        if (!parent.exists() || !parent.isDirectory) return emptyList()
        val targetName = videoDisplayName.ifBlank { videoFile.name }
        val fileNames = parent.listFiles()?.filter { it.isFile }?.map { it.name }.orEmpty()
        val matched = matchSidecarFileNames(targetName, fileNames)
        return matched.map { name ->
            val file = File(parent, name)
            DiscoveredSubtitle(
                uri = Uri.fromFile(file),
                fileName = name,
                extension = name.substringAfterLast('.', "").lowercase(Locale.US),
                languageHint = extractLanguageHint(targetName, name),
            )
        }
    }

    private fun findInMediaStoreDirectory(
        context: Context,
        videoUri: Uri,
        videoDisplayName: String,
    ): List<DiscoveredSubtitle> {
        val baseName = videoDisplayName.substringBeforeLast('.', videoDisplayName)
        if (baseName.isBlank()) return emptyList()

        val relativePath = queryRelativePath(context, videoUri) ?: return emptyList()
        val filesUri = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
        )
        val selection = "${MediaStore.Files.FileColumns.RELATIVE_PATH} = ? AND ${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?"
        val selectionArgs = arrayOf(relativePath, "$baseName%")

        val found = mutableListOf<DiscoveredSubtitle>()
        context.contentResolver.query(filesUri, projection, selection, selectionArgs, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idIdx)
                val name = cursor.getString(nameIdx) ?: continue
                if (matchSidecarFileNames(videoDisplayName, listOf(name)).isNotEmpty()) {
                    found.add(
                        DiscoveredSubtitle(
                            uri = Uri.withAppendedPath(filesUri, id.toString()),
                            fileName = name,
                            extension = name.substringAfterLast('.', "").lowercase(Locale.US),
                            languageHint = extractLanguageHint(videoDisplayName, name),
                        ),
                    )
                }
            }
        }
        return found
    }

    private fun queryRelativePath(context: Context, videoUri: Uri): String? {
        val projection = arrayOf(MediaStore.MediaColumns.RELATIVE_PATH)
        return context.contentResolver.query(videoUri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    }

    /**
     * Selects the preferred subtitle track per prompt.md §10.5:
     * - Skip image-based tracks.
     * - Pick first track matching [preferredLanguage] (unless "none").
     * - If none chosen and [forcedSubsEnabled] is true, pick a forced track matching language or any forced track.
     */
    fun selectPreferredSubtitleTrack(
        tracks: List<MediaTrackInfo>,
        preferredLanguage: String,
        forcedSubsEnabled: Boolean,
    ): MediaTrackInfo? {
        val supported = tracks.filter { !it.isImageSubtitle && it.id >= 0 }
        if (supported.isEmpty()) return null

        val lang = preferredLanguage.trim().lowercase(Locale.US)
        if (lang.isNotEmpty() && lang != "none") {
            val fullMatch = supported.firstOrNull { !it.isForced && matchesLanguage(it, lang) }
            if (fullMatch != null) return fullMatch
        }

        if (forcedSubsEnabled) {
            if (lang.isNotEmpty() && lang != "none") {
                val forcedLangMatch = supported.firstOrNull { it.isForced && matchesLanguage(it, lang) }
                if (forcedLangMatch != null) return forcedLangMatch
            }
            val anyForced = supported.firstOrNull { it.isForced }
            if (anyForced != null) return anyForced
        }
        return null
    }

    fun selectPreferredAudioTrack(
        tracks: List<MediaTrackInfo>,
        preferredLanguage: String,
    ): MediaTrackInfo? {
        val valid = tracks.filter { it.id >= 0 }
        if (valid.isEmpty()) return null
        val lang = preferredLanguage.trim().lowercase(Locale.US)
        if (lang.isEmpty() || lang == "none") return null
        return valid.firstOrNull { matchesLanguage(it, lang) }
    }

    private fun matchesLanguage(track: MediaTrackInfo, preferredLang: String): Boolean {
        val trackLang = track.language.trim().lowercase(Locale.US)
        val trackName = track.name.trim().lowercase(Locale.US)
        return trackLang == preferredLang ||
            trackLang.startsWith(preferredLang) ||
            preferredLang.startsWith(trackLang).takeIf { trackLang.isNotEmpty() } == true ||
            trackName.contains(preferredLang)
    }
}
