package com.mediaflow.app.player

import com.mediaflow.app.player.engine.MediaTrackInfo
import com.mediaflow.app.player.subtitles.SubtitleEncodingDetector
import com.mediaflow.app.player.subtitles.SubtitleEncodingOption
import com.mediaflow.app.player.subtitles.SubtitleFinder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class SubtitleEncodingAndFinderTest {

    @Test
    fun encodingDetector_readsUtf8AndUtf16Boms() {
        val utf8Bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            "Hello UTF-8".toByteArray(Charsets.UTF_8)
        val detected8 = SubtitleEncodingDetector.detect(utf8Bom)
        assertEquals(SubtitleEncodingOption.UTF_8, detected8.option)
        assertTrue(detected8.hasBom)
        assertEquals("Hello UTF-8", SubtitleEncodingDetector.decode(utf8Bom))

        val utf16LeBom = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            "Hi".toByteArray(Charsets.UTF_16LE)
        val detected16Le = SubtitleEncodingDetector.detect(utf16LeBom)
        assertEquals(SubtitleEncodingOption.UTF_16, detected16Le.option)
        assertEquals("Hi", SubtitleEncodingDetector.decode(utf16LeBom))

        val utf16BeBom = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) +
            "Hi".toByteArray(Charsets.UTF_16BE)
        val detected16Be = SubtitleEncodingDetector.detect(utf16BeBom)
        assertEquals(SubtitleEncodingOption.UTF_16, detected16Be.option)
        assertEquals("Hi", SubtitleEncodingDetector.decode(utf16BeBom))
    }

    @Test
    fun encodingDetector_fallsBackToWindows1252WhenInvalidUtf8() {
        val win1252 = Charset.forName("windows-1252")
        val bytes = "Café — naïve".toByteArray(win1252) // 0xE9 and 0x97 are invalid standalone UTF-8 bytes
        val detected = SubtitleEncodingDetector.detect(bytes)
        assertEquals(SubtitleEncodingOption.WINDOWS_1252, detected.option)
        assertFalse(detected.hasBom)
        assertEquals("Café — naïve", SubtitleEncodingDetector.decode(bytes))
    }

    @Test
    fun subtitleFinder_matchesSidecarsWithSupportedExtensionsOnly() {
        val candidates = listOf(
            "Movie.srt",
            "Movie.en.vtt",
            "Movie.ja.ass",
            "Movie.ssa",
            "Movie.sub", // image/unsupported extension
            "OtherMovie.srt",
            "MovieTrailer.srt",
        )
        val matched = SubtitleFinder.matchSidecarFileNames("Movie.mkv", candidates)
        assertEquals(
            listOf("Movie.en.vtt", "Movie.ja.ass", "Movie.srt", "Movie.ssa"),
            matched,
        )
        assertEquals("en", SubtitleFinder.extractLanguageHint("Movie.mkv", "Movie.en.vtt"))
        assertEquals("", SubtitleFinder.extractLanguageHint("Movie.mkv", "Movie.srt"))
    }

    @Test
    fun subtitleFinder_skipsImageTracksAndHonorsForcedPreference() {
        val tracks = listOf(
            MediaTrackInfo(id = 1, name = "English PGS", language = "en", codec = "hdmv_pgs_subtitle", isImageSubtitle = true),
            MediaTrackInfo(id = 2, name = "English Forced", language = "en", codec = "ass", isForced = true),
            MediaTrackInfo(id = 3, name = "Japanese", language = "ja", codec = "srt"),
        )
        assertTrue(SubtitleFinder.isImageSubtitleCodec("hdmv_pgs_subtitle"))
        assertTrue(SubtitleFinder.isImageSubtitleCodec("vobsub"))
        assertFalse(SubtitleFinder.isImageSubtitleCodec("ass"))

        val selected = SubtitleFinder.selectPreferredSubtitleTrack(
            tracks = tracks,
            preferredLanguage = "en",
            forcedSubsEnabled = true,
        )
        assertEquals(2, selected?.id)

        val noneSelected = SubtitleFinder.selectPreferredSubtitleTrack(
            tracks = tracks,
            preferredLanguage = "fr",
            forcedSubsEnabled = false,
        )
        assertNull(noneSelected)
    }
}
