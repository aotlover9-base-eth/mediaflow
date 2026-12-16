package com.mediaflow.app.player.subtitles

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Supported subtitle character encodings from prompt.md §10.5.
 */
enum class SubtitleEncodingOption(val label: String, val charsetName: String, val mpvCodepage: String) {
    AUTO("Auto", "UTF-8", "auto"),
    UTF_8("UTF-8", "UTF-8", "utf-8"),
    UTF_16("UTF-16", "UTF-16", "utf-16"),
    WINDOWS_1252("Windows-1252", "windows-1252", "cp1252"),
    ISO_8859_1("ISO-8859-1", "ISO-8859-1", "iso-8859-1"),
}

data class DetectedSubtitleEncoding(
    val charset: Charset,
    val option: SubtitleEncodingOption,
    val hasBom: Boolean,
    val bomLength: Int,
)

/**
 * Detects BOM and decodes subtitle bytes safely (prompt.md §10.5):
 * 1. Check UTF-8, UTF-16 LE, or UTF-16 BE BOM first.
 * 2. Otherwise try strict UTF-8 decoding.
 * 3. Fall back to Windows-1252 if UTF-8 rejects invalid byte sequences.
 */
object SubtitleEncodingDetector {

    private val CHARSET_UTF8: Charset = Charsets.UTF_8
    private val CHARSET_UTF16_LE: Charset = Charsets.UTF_16LE
    private val CHARSET_UTF16_BE: Charset = Charsets.UTF_16BE
    private val CHARSET_WIN1252: Charset = Charset.forName("windows-1252")
    private val CHARSET_ISO8859_1: Charset = Charsets.ISO_8859_1

    fun detect(bytes: ByteArray): DetectedSubtitleEncoding {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return DetectedSubtitleEncoding(
                charset = CHARSET_UTF8,
                option = SubtitleEncodingOption.UTF_8,
                hasBom = true,
                bomLength = 3,
            )
        }
        if (bytes.size >= 2 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xFE.toByte()
        ) {
            return DetectedSubtitleEncoding(
                charset = CHARSET_UTF16_LE,
                option = SubtitleEncodingOption.UTF_16,
                hasBom = true,
                bomLength = 2,
            )
        }
        if (bytes.size >= 2 &&
            bytes[0] == 0xFE.toByte() &&
            bytes[1] == 0xFF.toByte()
        ) {
            return DetectedSubtitleEncoding(
                charset = CHARSET_UTF16_BE,
                option = SubtitleEncodingOption.UTF_16,
                hasBom = true,
                bomLength = 2,
            )
        }

        if (isValidUtf8(bytes)) {
            return DetectedSubtitleEncoding(
                charset = CHARSET_UTF8,
                option = SubtitleEncodingOption.UTF_8,
                hasBom = false,
                bomLength = 0,
            )
        }

        return DetectedSubtitleEncoding(
            charset = CHARSET_WIN1252,
            option = SubtitleEncodingOption.WINDOWS_1252,
            hasBom = false,
            bomLength = 0,
        )
    }

    fun decode(bytes: ByteArray, encoding: SubtitleEncodingOption = SubtitleEncodingOption.AUTO): String {
        if (bytes.isEmpty()) return ""
        return when (encoding) {
            SubtitleEncodingOption.AUTO -> {
                val detected = detect(bytes)
                val offset = detected.bomLength.coerceAtMost(bytes.size)
                String(bytes, offset, bytes.size - offset, detected.charset)
            }
            SubtitleEncodingOption.UTF_8 -> {
                val offset = if (hasUtf8Bom(bytes)) 3 else 0
                String(bytes, offset, bytes.size - offset, CHARSET_UTF8)
            }
            SubtitleEncodingOption.UTF_16 -> {
                String(bytes, Charsets.UTF_16)
            }
            SubtitleEncodingOption.WINDOWS_1252 -> {
                String(bytes, CHARSET_WIN1252)
            }
            SubtitleEncodingOption.ISO_8859_1 -> {
                String(bytes, CHARSET_ISO8859_1)
            }
        }
    }

    fun isValidUtf8(bytes: ByteArray): Boolean {
        val decoder = CHARSET_UTF8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return runCatching {
            decoder.decode(ByteBuffer.wrap(bytes))
            true
        }.getOrDefault(false)
    }

    private fun hasUtf8Bom(bytes: ByteArray): Boolean =
        bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
}
