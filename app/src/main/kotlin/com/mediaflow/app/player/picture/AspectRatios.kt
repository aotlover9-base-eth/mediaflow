package com.mediaflow.app.player.picture

import kotlin.math.max
import kotlin.math.min

/**
 * Video aspect and scaling modes defined in prompt.md §9.
 * Stretch is manual only and never the default.
 */
enum class AspectMode(val key: String, val ratio: Float?) {
    ORIGINAL("original", null),
    FIT("fit", null),
    FILL("fill", null),
    STRETCH("stretch", null),
    RATIO_1_1("1:1", 1f / 1f),
    RATIO_5_4("5:4", 5f / 4f),
    RATIO_4_3("4:3", 4f / 3f),
    RATIO_3_2("3:2", 3f / 2f),
    RATIO_16_10("16:10", 16f / 10f),
    RATIO_16_9("16:9", 16f / 9f),
    RATIO_1_85_1("1.85:1", 1.85f),
    RATIO_21_9("21:9", 21f / 9f),
    RATIO_2_35_1("2.35:1", 2.35f),
    RATIO_2_39_1("2.39:1", 2.39f),
    RATIO_9_16("9:16", 9f / 16f),
    CUSTOM("custom", null);

    companion object {
        fun fromKey(key: String): AspectMode =
            entries.firstOrNull { it.key.equals(key.trim(), ignoreCase = true) } ?: ORIGINAL
    }
}

/**
 * Custom W:H ratio validated to whole numbers from 1 to 99.
 */
data class CustomAspectRatio(
    val width: Int = 16,
    val height: Int = 9,
) {
    val ratio: Float
        get() = width.coerceIn(MIN_UNIT, MAX_UNIT).toFloat() / height.coerceIn(MIN_UNIT, MAX_UNIT).toFloat()

    fun clamped(): CustomAspectRatio = copy(
        width = width.coerceIn(MIN_UNIT, MAX_UNIT),
        height = height.coerceIn(MIN_UNIT, MAX_UNIT),
    )

    companion object {
        const val MIN_UNIT = 1
        const val MAX_UNIT = 99

        fun parse(widthText: String, heightText: String): CustomAspectRatio? {
            val w = widthText.trim().toIntOrNull() ?: return null
            val h = heightText.trim().toIntOrNull() ?: return null
            if (w !in MIN_UNIT..MAX_UNIT || h !in MIN_UNIT..MAX_UNIT) return null
            return CustomAspectRatio(w, h)
        }
    }
}

/**
 * Crop presets applied before fit/fill scaling.
 */
enum class CropMode(val key: String, val ratio: Float?) {
    NONE("none", null),
    CROP_16_9("16:9", 16f / 9f),
    CROP_4_3("4:3", 4f / 3f),
    CROP_21_9("21:9", 21f / 9f),
    CROP_1_1("1:1", 1f),
    CROP_2_35_1("2.35:1", 2.35f),
}

/**
 * Complete geometric transform pipeline state in exact order from prompt.md §9:
 * rotate -> flip -> crop -> fit or fill -> zoom (1x..4x) -> clamped pan.
 */
data class VideoTransformState(
    val rotationDegrees: Int = 0,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val cropMode: CropMode = CropMode.NONE,
    val aspectMode: AspectMode = AspectMode.ORIGINAL,
    val customAspectRatio: CustomAspectRatio = CustomAspectRatio(),
    val zoom: Float = MIN_ZOOM,
    val panX: Float = 0f,
    val panY: Float = 0f,
) {
    fun rotatedBy90(): VideoTransformState =
        copy(rotationDegrees = ((rotationDegrees + 90) % 360 + 360) % 360)

    fun withRotation(degrees: Int): VideoTransformState {
        val normalized = ((degrees % 360) + 360) % 360
        val snapped = when {
            normalized < 45 || normalized >= 315 -> 0
            normalized < 135 -> 90
            normalized < 225 -> 180
            else -> 270
        }
        return copy(rotationDegrees = snapped)
    }

    fun withZoom(newZoom: Float): VideoTransformState {
        val clampedZoom = newZoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        return if (clampedZoom <= 1.001f) {
            copy(zoom = MIN_ZOOM, panX = 0f, panY = 0f)
        } else {
            copy(zoom = clampedZoom)
        }
    }

    fun resetAll(): VideoTransformState = VideoTransformState()

    companion object {
        const val MIN_ZOOM = 1.0f
        const val MAX_ZOOM = 4.0f
    }
}

/**
 * Pure aspect, crop, zoom, and pan-clamping calculations.
 */
object AspectRatioMath {

    /**
     * Computes Display Aspect Ratio: (width * pixelAspectRatio) / height.
     */
    fun computeDisplayAspectRatio(
        width: Int,
        height: Int,
        sarNum: Int = 1,
        sarDen: Int = 1,
    ): Float {
        if (width <= 0 || height <= 0) return 16f / 9f
        val par = if (sarNum > 0 && sarDen > 0) sarNum.toFloat() / sarDen.toFloat() else 1f
        return (width.toFloat() * par) / height.toFloat()
    }

    /**
     * Resolves the effective display aspect ratio after rotation and aspect mode selection.
     */
    fun resolveTargetAspectRatio(
        videoWidth: Int,
        videoHeight: Int,
        sarNum: Int = 1,
        sarDen: Int = 1,
        transform: VideoTransformState,
    ): Float? {
        val baseDar = computeDisplayAspectRatio(videoWidth, videoHeight, sarNum, sarDen)
        val rotatedDar = if (transform.rotationDegrees % 180 != 0 && baseDar > 0f) 1f / baseDar else baseDar

        return when (transform.aspectMode) {
            AspectMode.ORIGINAL, AspectMode.FIT -> transform.cropMode.ratio ?: rotatedDar
            AspectMode.FILL -> null // Fill uses viewport aspect by cropping overflow
            AspectMode.STRETCH -> null // Stretch fills viewport directly
            AspectMode.CUSTOM -> transform.customAspectRatio.ratio
            else -> transform.aspectMode.ratio ?: rotatedDar
        }
    }

    /**
     * Computes normalized rendered video box dimensions (width, height) inside a viewport
     * following the transform order: rotate -> crop -> fit/fill/stretch -> zoom.
     */
    fun computeRenderedSize(
        viewportWidth: Float,
        viewportHeight: Float,
        videoWidth: Int,
        videoHeight: Int,
        sarNum: Int = 1,
        sarDen: Int = 1,
        transform: VideoTransformState,
    ): Pair<Float, Float> {
        if (viewportWidth <= 0f || viewportHeight <= 0f) return 0f to 0f
        if (transform.aspectMode == AspectMode.STRETCH) {
            return (viewportWidth * transform.zoom) to (viewportHeight * transform.zoom)
        }

        val baseDar = computeDisplayAspectRatio(videoWidth, videoHeight, sarNum, sarDen)
        val rotatedDar = if (transform.rotationDegrees % 180 != 0 && baseDar > 0f) 1f / baseDar else baseDar
        val effectiveRatio = when (transform.aspectMode) {
            AspectMode.ORIGINAL, AspectMode.FIT, AspectMode.FILL -> transform.cropMode.ratio ?: rotatedDar
            AspectMode.CUSTOM -> transform.customAspectRatio.ratio
            else -> transform.aspectMode.ratio ?: rotatedDar
        }.coerceAtLeast(0.05f)

        val viewportRatio = viewportWidth / viewportHeight
        val isFill = transform.aspectMode == AspectMode.FILL

        val (fitW, fitH) = if (isFill) {
            if (effectiveRatio > viewportRatio) {
                (viewportHeight * effectiveRatio) to viewportHeight
            } else {
                viewportWidth to (viewportWidth / effectiveRatio)
            }
        } else {
            if (effectiveRatio > viewportRatio) {
                viewportWidth to (viewportWidth / effectiveRatio)
            } else {
                (viewportHeight * effectiveRatio) to viewportHeight
            }
        }

        val zoom = transform.zoom.coerceIn(VideoTransformState.MIN_ZOOM, VideoTransformState.MAX_ZOOM)
        return (fitW * zoom) to (fitH * zoom)
    }

    /**
     * Clamps pan offsets so the scaled video frame edges never pull inside the viewport.
     */
    fun clampPan(
        panX: Float,
        panY: Float,
        renderedWidth: Float,
        renderedHeight: Float,
        viewportWidth: Float,
        viewportHeight: Float,
    ): Pair<Float, Float> {
        val maxPanX = max(0f, (renderedWidth - viewportWidth) / 2f)
        val maxPanY = max(0f, (renderedHeight - viewportHeight) / 2f)
        return panX.coerceIn(-maxPanX, maxPanX) to panY.coerceIn(-maxPanY, maxPanY)
    }

    /**
     * Formats a VLC-compatible aspect ratio string (e.g. "16:9", "239:100") or null for default/auto.
     */
    fun toEngineAspectString(transform: VideoTransformState): String? {
        return when (transform.aspectMode) {
            AspectMode.ORIGINAL, AspectMode.FIT, AspectMode.FILL, AspectMode.STRETCH -> {
                transform.cropMode.ratio?.let { formatRatioPair(it) }
            }
            AspectMode.CUSTOM -> {
                val c = transform.customAspectRatio.clamped()
                "${c.width}:${c.height}"
            }
            AspectMode.RATIO_1_85_1 -> "185:100"
            AspectMode.RATIO_2_35_1 -> "235:100"
            AspectMode.RATIO_2_39_1 -> "239:100"
            else -> transform.aspectMode.key
        }
    }

    private fun formatRatioPair(ratio: Float): String {
        val scaled = min(999, max(1, (ratio * 100f).toInt()))
        return "$scaled:100"
    }
}
