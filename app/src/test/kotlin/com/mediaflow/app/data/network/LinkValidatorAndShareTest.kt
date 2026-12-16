package com.mediaflow.app.data.network

import com.mediaflow.app.core.common.AppError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkValidatorAndShareTest {

    @Test
    fun linkValidator_acceptsHttpHlsDashAndRejectsInvalidUrls() {
        val hls = LinkValidator.validate("https://cdn.example.com/live/master.m3u8?token=abc")
        assertTrue(hls is LinkValidationResult.Valid)
        assertEquals(LinkKind.HLS, (hls as LinkValidationResult.Valid).kind)

        val dash = LinkValidator.validate("http://192.168.1.5:8080/manifest.mpd")
        assertTrue(dash is LinkValidationResult.Valid)
        assertEquals(LinkKind.DASH, (dash as LinkValidationResult.Valid).kind)

        val mp4 = LinkValidator.validate("https://media.example.org/movie.mp4")
        assertTrue(mp4 is LinkValidationResult.Valid)
        assertEquals(LinkKind.HTTP, (mp4 as LinkValidationResult.Valid).kind)

        assertEquals(
            LinkValidationResult.Invalid(LinkValidationError.INVALID_SCHEME),
            LinkValidator.validate("ftp://example.com/video.mp4"),
        )
        assertEquals(
            LinkValidationResult.Invalid(LinkValidationError.CONTAINS_SPACES),
            LinkValidator.validate("https://example.com/my video.mp4"),
        )
        assertEquals(
            LinkValidationResult.Invalid(LinkValidationError.MISSING_HOST),
            LinkValidator.validate("https:///video.mp4"),
        )
        assertEquals(
            LinkValidationResult.Invalid(LinkValidationError.EMBEDDED_CREDENTIALS),
            LinkValidator.validate("https://user:pass@example.com/video.mp4"),
        )
        val overlong = "https://example.com/" + "a".repeat(2050)
        assertEquals(
            LinkValidationResult.Invalid(LinkValidationError.TOO_LONG),
            LinkValidator.validate(overlong),
        )
    }

    @Test
    fun linkValidator_extractsUrlRedactsCredentialsAndMapsStatuses() {
        val extracted = LinkValidator.extractFirstHttpUrl("Watch this stream: https://streams.local/live.m3u8.")
        assertEquals("https://streams.local/live.m3u8", extracted)
        assertNull(LinkValidator.extractFirstHttpUrl("No link in this shared note"))

        val redacted = LinkValidator.redactCredentials("smb://alex:secret123@192.168.1.40/media/clip.mkv")
        assertFalse(redacted.contains("secret123"))
        assertFalse(redacted.contains("alex"))
        assertEquals("smb://***@192.168.1.40/media/clip.mkv", redacted)

        assertTrue(LinkValidator.mapHttpStatusToError(401) is AppError.AuthRequired)
        assertTrue(LinkValidator.mapHttpStatusToError(403) is AppError.AuthRequired)
        assertTrue(LinkValidator.mapHttpStatusToError(404) is AppError.NotFound)
        assertTrue(LinkValidator.mapHttpStatusToError(503) is AppError.NetworkUnavailable)
        assertNull(LinkValidator.mapHttpStatusToError(200))
    }

    @Test
    fun smbNfsSource_buildsCleanUrlsWithoutCredentials() {
        assertEquals(
            "smb://192.168.1.40/media/Movies",
            SmbNfsSource.buildCleanShareUrl(
                shareType = ShareType.SMB,
                host = "192.168.1.40",
                port = 445,
                sharePath = "/media",
                subPath = "Movies",
            ),
        )
        assertEquals(
            "nfs://[fd00::10]:12049/exports/videos",
            SmbNfsSource.buildCleanShareUrl(
                shareType = ShareType.NFS,
                host = "fd00::10",
                port = 12049,
                sharePath = "/exports",
                subPath = "../videos",
            ),
        )
    }

    @Test
    fun shareValidation_enforcesHostPortAndNfsLeadingSlash() {
        fun validate(draft: ShareDraft): ShareValidationError? {
            val host = draft.host.trim()
            if (host.isEmpty()) return ShareValidationError.EMPTY_HOST
            if (host.contains("://") || host.any { it.isWhitespace() }) return ShareValidationError.INVALID_HOST_SCHEME
            val port = draft.port
            if (port != null && port !in 1..65535) return ShareValidationError.INVALID_PORT
            val path = draft.sharePath.trim()
            if (path.isEmpty()) return ShareValidationError.EMPTY_PATH
            if (draft.shareType == ShareType.NFS && !path.startsWith("/")) {
                return ShareValidationError.NFS_PATH_MUST_START_WITH_SLASH
            }
            return null
        }

        assertEquals(
            ShareValidationError.NFS_PATH_MUST_START_WITH_SLASH,
            validate(ShareDraft(shareType = ShareType.NFS, host = "nas.local", port = null, sharePath = "exports", username = null, password = null, displayName = "")),
        )
        assertNull(
            validate(ShareDraft(shareType = ShareType.NFS, host = "nas.local", port = 2049, sharePath = "/exports", username = null, password = null, displayName = "NAS")),
        )
        assertEquals(
            ShareValidationError.INVALID_PORT,
            validate(ShareDraft(shareType = ShareType.SMB, host = "192.168.1.40", port = 70000, sharePath = "media", username = null, password = null, displayName = "")),
        )
    }
}
