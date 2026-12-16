package com.mediaflow.app.player.picture

/**
 * Color matrix options for video decoding/rendering accuracy (prompt.md §9).
 */
enum class ColorMatrixMode(val label: String, val mpvValue: String) {
    AUTO("Auto", "auto"),
    BT601("BT.601", "bt.601"),
    BT709("BT.709", "bt.709"),
    BT2020("BT.2020", "bt.2020"),
}

/**
 * Color range options (limited 16-235 vs full 0-255).
 */
enum class ColorRange(val label: String, val mpvValue: String) {
    AUTO("Auto", "auto"),
    LIMITED("Limited", "limited"),
    FULL("Full", "full"),
}

/**
 * Indicates where the active color matrix decision came from so File Info can explain assumptions.
 */
enum class ColorMatrixSource {
    STREAM_METADATA,
    USER_OVERRIDE,
    ASSUMED_HD_709,
    ASSUMED_SD_601,
}

data class ColorDescription(
    val matrix: ColorMatrixMode,
    val range: ColorRange,
    val primaries: String,
    val transfer: String,
    val source: ColorMatrixSource,
) {
    val isAssumed: Boolean
        get() = source == ColorMatrixSource.ASSUMED_HD_709 || source == ColorMatrixSource.ASSUMED_SD_601
}

/**
 * Resolves color matrix and range per prompt.md §9:
 * - User override wins if not [ColorMatrixMode.AUTO]
 * - Stream metadata is parsed when available
 * - Missing metadata falls back to BT.709 for height >= 720 and BT.601 for smaller files.
 */
object ColorMatrixResolver {

    fun resolve(
        overrideMode: ColorMatrixMode = ColorMatrixMode.AUTO,
        overrideRange: ColorRange = ColorRange.AUTO,
        streamMatrix: String = "",
        streamRange: String = "",
        streamPrimaries: String = "",
        streamTransfer: String = "",
        videoHeight: Int = 0,
    ): ColorDescription {
        val resolvedRange = resolveRange(overrideRange, streamRange)

        if (overrideMode != ColorMatrixMode.AUTO) {
            return ColorDescription(
                matrix = overrideMode,
                range = resolvedRange,
                primaries = streamPrimaries.ifBlank { defaultPrimariesFor(overrideMode) },
                transfer = streamTransfer.ifBlank { "bt.1886" },
                source = ColorMatrixSource.USER_OVERRIDE,
            )
        }

        val parsed = parseStreamMatrix(streamMatrix)
        if (parsed != null) {
            return ColorDescription(
                matrix = parsed,
                range = resolvedRange,
                primaries = streamPrimaries.ifBlank { defaultPrimariesFor(parsed) },
                transfer = streamTransfer.ifBlank { "bt.1886" },
                source = ColorMatrixSource.STREAM_METADATA,
            )
        }

        val isHd = videoHeight >= 720
        val assumed = if (isHd) ColorMatrixMode.BT709 else ColorMatrixMode.BT601
        val source = if (isHd) ColorMatrixSource.ASSUMED_HD_709 else ColorMatrixSource.ASSUMED_SD_601
        return ColorDescription(
            matrix = assumed,
            range = resolvedRange,
            primaries = streamPrimaries.ifBlank { defaultPrimariesFor(assumed) },
            transfer = streamTransfer.ifBlank { "bt.1886" },
            source = source,
        )
    }

    fun parseStreamMatrix(raw: String): ColorMatrixMode? {
        val normalized = raw.trim().lowercase()
        if (normalized.isEmpty() || normalized == "auto" || normalized == "unknown" || normalized == "reserved") {
            return null
        }
        return when {
            normalized.contains("2020") || normalized.contains("bt2020") -> ColorMatrixMode.BT2020
            normalized.contains("709") || normalized.contains("bt709") -> ColorMatrixMode.BT709
            normalized.contains("601") || normalized.contains("470") || normalized.contains("170m") -> ColorMatrixMode.BT601
            else -> null
        }
    }

    private fun resolveRange(overrideRange: ColorRange, streamRange: String): ColorRange {
        if (overrideRange != ColorRange.AUTO) return overrideRange
        val normalized = streamRange.trim().lowercase()
        return when {
            normalized.contains("full") || normalized == "jpeg" || normalized == "pc" -> ColorRange.FULL
            normalized.contains("limited") || normalized == "mpeg" || normalized == "tv" -> ColorRange.LIMITED
            else -> ColorRange.LIMITED
        }
    }

    private fun defaultPrimariesFor(mode: ColorMatrixMode): String = when (mode) {
        ColorMatrixMode.BT601 -> "bt.601"
        ColorMatrixMode.BT709, ColorMatrixMode.AUTO -> "bt.709"
        ColorMatrixMode.BT2020 -> "bt.2020"
    }
}
