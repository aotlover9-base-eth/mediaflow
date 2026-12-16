package com.mediaflow.app.player

import com.mediaflow.app.data.prefs.ToneMappingMode
import com.mediaflow.app.data.prefs.UpscalingMode
import com.mediaflow.app.player.picture.AspectMode
import com.mediaflow.app.player.picture.AspectRatioMath
import com.mediaflow.app.player.picture.ColorMatrixMode
import com.mediaflow.app.player.picture.ColorMatrixResolver
import com.mediaflow.app.player.picture.ColorMatrixSource
import com.mediaflow.app.player.picture.CustomAspectRatio
import com.mediaflow.app.player.picture.FilterPreset
import com.mediaflow.app.player.picture.FilterSettings
import com.mediaflow.app.player.picture.MotionSmoothingConfig
import com.mediaflow.app.player.picture.ToneMappingConfig
import com.mediaflow.app.player.picture.UpscalingConfig
import com.mediaflow.app.player.picture.VideoTransformState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AspectAndPictureTest {

    @Test
    fun popularAspectRatios_matchExpectedProportions() {
        assertEquals(1f, AspectMode.RATIO_1_1.ratio!!, 0.001f)
        assertEquals(1.25f, AspectMode.RATIO_5_4.ratio!!, 0.001f)
        assertEquals(4f / 3f, AspectMode.RATIO_4_3.ratio!!, 0.001f)
        assertEquals(1.5f, AspectMode.RATIO_3_2.ratio!!, 0.001f)
        assertEquals(1.6f, AspectMode.RATIO_16_10.ratio!!, 0.001f)
        assertEquals(16f / 9f, AspectMode.RATIO_16_9.ratio!!, 0.001f)
        assertEquals(1.85f, AspectMode.RATIO_1_85_1.ratio!!, 0.001f)
        assertEquals(21f / 9f, AspectMode.RATIO_21_9.ratio!!, 0.001f)
        assertEquals(2.35f, AspectMode.RATIO_2_35_1.ratio!!, 0.001f)
        assertEquals(2.39f, AspectMode.RATIO_2_39_1.ratio!!, 0.001f)
        assertEquals(9f / 16f, AspectMode.RATIO_9_16.ratio!!, 0.001f)
    }

    @Test
    fun customAspectRatio_validatesOneToNinetyNine() {
        assertNull(CustomAspectRatio.parse("0", "9"))
        assertNull(CustomAspectRatio.parse("16", "100"))
        assertNull(CustomAspectRatio.parse("abc", "9"))

        val valid = CustomAspectRatio.parse("21", "9")
        assertNotNull(valid)
        assertEquals(21f / 9f, valid!!.ratio, 0.001f)
    }

    @Test
    fun displayAspectRatio_accountsForAnamorphicSarAndRotation() {
        // 720x480 with 32:27 SAR -> 16:9 DAR
        val dar = AspectRatioMath.computeDisplayAspectRatio(720, 480, sarNum = 32, sarDen = 27)
        assertEquals(16f / 9f, dar, 0.01f)

        val rotated = VideoTransformState(rotationDegrees = 90)
        val rotatedDar = AspectRatioMath.resolveTargetAspectRatio(1920, 1080, transform = rotated)!!
        assertEquals(9f / 16f, rotatedDar, 0.001f)
    }

    @Test
    fun zoomAndPan_clampWithinBoundsAndResetClearsAll() {
        val zoomed = VideoTransformState().withZoom(6.0f)
        assertEquals(4.0f, zoomed.zoom, 0.001f)

        val (rw, rh) = AspectRatioMath.computeRenderedSize(
            viewportWidth = 1000f,
            viewportHeight = 500f,
            videoWidth = 1920,
            videoHeight = 1080,
            transform = zoomed,
        )
        val (clampedX, clampedY) = AspectRatioMath.clampPan(
            panX = 10_000f,
            panY = -10_000f,
            renderedWidth = rw,
            renderedHeight = rh,
            viewportWidth = 1000f,
            viewportHeight = 500f,
        )
        assertTrue(clampedX <= (rw - 1000f) / 2f + 0.01f)
        assertTrue(clampedY >= -((rh - 500f) / 2f + 0.01f))

        val reset = zoomed.rotatedBy90().copy(flipHorizontal = true).resetAll()
        assertEquals(VideoTransformState(), reset)
    }

    @Test
    fun filterPresetsAndRanges_matchSpec() {
        val vivid = FilterSettings.fromPreset(FilterPreset.VIVID)
        assertEquals(30, vivid.saturation)
        assertEquals(10, vivid.contrast)

        val cinematic = FilterSettings.fromPreset(FilterPreset.CINEMATIC)
        assertEquals(15, cinematic.contrast)
        assertEquals(-8, cinematic.saturation)
        assertEquals(-5, cinematic.gamma)

        val warm = FilterSettings.fromPreset(FilterPreset.WARM)
        assertEquals(8, warm.hue)
        assertEquals(5, warm.saturation)

        val cool = FilterSettings.fromPreset(FilterPreset.COOL)
        assertEquals(-8, cool.hue)
        assertEquals(5, cool.saturation)

        val extreme = FilterSettings(brightness = 250, sharpness = -10, hue = 100).clamped()
        assertEquals(100, extreme.brightness)
        assertEquals(0, extreme.sharpness)
        assertEquals(180f, extreme.hueDegrees, 0.01f)
    }

    @Test
    fun colorMatrixResolver_usesFallbackRuleWhenMissingMetadata() {
        val hd = ColorMatrixResolver.resolve(videoHeight = 1080)
        assertEquals(ColorMatrixMode.BT709, hd.matrix)
        assertEquals(ColorMatrixSource.ASSUMED_HD_709, hd.source)

        val sd = ColorMatrixResolver.resolve(videoHeight = 480)
        assertEquals(ColorMatrixMode.BT601, sd.matrix)
        assertEquals(ColorMatrixSource.ASSUMED_SD_601, sd.source)

        val overridden = ColorMatrixResolver.resolve(
            overrideMode = ColorMatrixMode.BT2020,
            streamMatrix = "bt709",
            videoHeight = 480,
        )
        assertEquals(ColorMatrixMode.BT2020, overridden.matrix)
        assertEquals(ColorMatrixSource.USER_OVERRIDE, overridden.source)
    }

    @Test
    fun toneMappingAndMotionSmoothing_respectBatterySaverAndHdrCapability() {
        val sdrDisplayTone = ToneMappingConfig(
            mode = ToneMappingMode.GENTLE,
            hdrOutputEnabled = true,
            deviceSupportsHdr = false,
        )
        assertTrue(sdrDisplayTone.shouldToneMapToSdr)
        assertEquals("spline", sdrDisplayTone.toMpvToneMappingAlgorithm())

        val motionBattery = MotionSmoothingConfig(
            requestedEnabled = true,
            batterySaverActive = true,
            supportedByEngine = true,
        )
        assertFalse(motionBattery.effectiveEnabled)

        val upscale = UpscalingConfig(mode = UpscalingMode.SHARPEN, sharpenStrength = 150)
        assertEquals(100, upscale.clampedStrength)
    }
}
