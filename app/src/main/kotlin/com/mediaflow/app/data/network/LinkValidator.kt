package com.mediaflow.app.data.network

import com.mediaflow.app.core.common.AppError
import java.net.URI

enum class LinkKind(val label: String) {
    HTTP("HTTP/HTTPS"),
    HLS("HLS (.m3u8)"),
    DASH("DASH (.mpd)"),
}

sealed interface LinkValidationResult {
    data class Valid(
        val normalizedUrl: String,
        val kind: LinkKind,
        val host: String,
        val isHttps: Boolean,
    ) : LinkValidationResult

    data class Invalid(val reason: LinkValidationError) : LinkValidationResult
}

enum class LinkValidationError {
    EMPTY,
    TOO_LONG,
    CONTAINS_SPACES,
    INVALID_SCHEME,
    MISSING_HOST,
    EMBEDDED_CREDENTIALS,
}

/**
 * Validates direct stream URLs (HTTP, HTTPS, HLS, DASH), detects stream kind,
 * extracts links from shared text, and redacts credentials before logging or sharing.
 */
object LinkValidator {

    const val MAX_URL_LENGTH = 2048
    const val MAX_REDIRECTS = 5

    fun validate(rawUrl: String): LinkValidationResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return LinkValidationResult.Invalid(LinkValidationError.EMPTY)
        if (trimmed.length > MAX_URL_LENGTH) {
            return LinkValidationResult.Invalid(LinkValidationError.TOO_LONG)
        }
        if (trimmed.any { it.isWhitespace() }) {
            return LinkValidationResult.Invalid(LinkValidationError.CONTAINS_SPACES)
        }

        val parsed = runCatching { URI(trimmed) }.getOrNull()
            ?: return LinkValidationResult.Invalid(LinkValidationError.INVALID_SCHEME)

        val scheme = parsed.scheme?.lowercase().orEmpty()
        if (scheme != "http" && scheme != "https") {
            return LinkValidationResult.Invalid(LinkValidationError.INVALID_SCHEME)
        }

        if (!parsed.rawUserInfo.isNullOrEmpty()) {
            return LinkValidationResult.Invalid(LinkValidationError.EMBEDDED_CREDENTIALS)
        }

        val host = parsed.host?.trim().orEmpty()
        if (host.isEmpty()) {
            return LinkValidationResult.Invalid(LinkValidationError.MISSING_HOST)
        }

        return LinkValidationResult.Valid(
            normalizedUrl = trimmed,
            kind = detectKind(trimmed),
            host = host,
            isHttps = scheme == "https",
        )
    }

    fun detectKind(url: String): LinkKind {
        val withoutFragment = url.substringBefore('#')
        val pathOnly = withoutFragment.substringBefore('?').lowercase()
        val fullLower = withoutFragment.lowercase()
        return when {
            pathOnly.endsWith(".m3u8") || fullLower.contains(".m3u8") -> LinkKind.HLS
            pathOnly.endsWith(".mpd") || fullLower.contains(".mpd") -> LinkKind.DASH
            else -> LinkKind.HTTP
        }
    }

    /**
     * Extracts the first valid http/https URL from text shared by another app.
     */
    fun extractFirstHttpUrl(sharedText: String): String? {
        val regex = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)
        for (match in regex.findAll(sharedText)) {
            val candidate = match.value.trimEnd('.', ',', ';', ')', ']')
            if (validate(candidate) is LinkValidationResult.Valid) {
                return candidate
            }
        }
        return null
    }

    /**
     * Removes any userinfo component from URLs so credentials never appear in logs or shared text.
     */
    fun redactCredentials(raw: String): String =
        raw.replace(Regex("""([a-zA-Z][a-zA-Z0-9+.-]*://)([^/@\s]+)@"""), "$1***@")

    fun mapHttpStatusToError(statusCode: Int): AppError? = when {
        statusCode == 401 || statusCode == 403 ->
            AppError.AuthRequired("This link needs a login, which MediaFlow can't provide yet.")
        statusCode == 404 ->
            AppError.NotFound("File not found on the server.")
        statusCode in 500..599 ->
            AppError.NetworkUnavailable("Server error ($statusCode). Try again later.")
        statusCode in 300..399 ->
            AppError.NetworkUnavailable("Too many redirects.")
        statusCode >= 400 ->
            AppError.NetworkUnavailable("Request failed with HTTP $statusCode.")
        else -> null
    }
}
