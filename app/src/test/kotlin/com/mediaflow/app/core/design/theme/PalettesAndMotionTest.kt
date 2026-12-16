package com.mediaflow.app.core.design.theme

import androidx.compose.ui.graphics.Color
import com.mediaflow.app.core.design.tokens.DesignTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PalettesAndMotionTest {

    @Test
    fun amoledDark_overridesSurfacesToPureBlack() {
        val scheme = MediaFlowPalettes.brandScheme(
            palette = BrandPalette.SUNRISE,
            isDark = true,
            amoledBlack = true,
        )
        assertEquals(Color(0xFF000000), scheme.surface)
        assertEquals(Color(0xFF000000), scheme.background)
        assertEquals(DesignTokens.Amoled.surfaceContainer, scheme.surfaceContainer)
    }

    @Test
    fun standardDark_keepsTintedSurface() {
        val scheme = MediaFlowPalettes.brandScheme(
            palette = BrandPalette.SUNRISE,
            isDark = true,
            amoledBlack = false,
        )
        assertEquals(DesignTokens.SunriseDark.surface, scheme.surface)
        assertNotEquals(Color(0xFF000000), scheme.surface)
    }

    @Test
    fun brandPresets_produceDistinctPrimaryColors() {
        val sunrise = MediaFlowPalettes.brandScheme(BrandPalette.SUNRISE, isDark = false, amoledBlack = false)
        val lagoon = MediaFlowPalettes.brandScheme(BrandPalette.LAGOON, isDark = false, amoledBlack = false)
        val berry = MediaFlowPalettes.brandScheme(BrandPalette.BERRY, isDark = false, amoledBlack = false)

        assertEquals(DesignTokens.SunriseLight.primary, sunrise.primary)
        assertEquals(DesignTokens.LagoonLight.primary, lagoon.primary)
        assertEquals(DesignTokens.BerryLight.primary, berry.primary)
    }

    @Test
    fun lagoonAndBerryDark_useTonedContainersAndMatchingSurfaceVariant() {
        val lagoon = MediaFlowPalettes.brandScheme(BrandPalette.LAGOON, isDark = true, amoledBlack = false)
        val berry = MediaFlowPalettes.brandScheme(BrandPalette.BERRY, isDark = true, amoledBlack = false)

        assertEquals(DesignTokens.LagoonDark.primaryContainer, lagoon.primaryContainer)
        assertEquals(DesignTokens.LagoonDark.surfaceVariant, lagoon.surfaceVariant)
        assertEquals(DesignTokens.BerryDark.primaryContainer, berry.primaryContainer)
        assertEquals(DesignTokens.BerryDark.surfaceVariant, berry.surfaceVariant)
    }

    @Test
    fun motionSpec_respectsReduceMotionAndOffMode() {
        val expressive = MediaFlowMotion(mode = MotionMode.EXPRESSIVE, reduceMotion = false)
        assertTrue(expressive.animationsEnabled)
        assertEquals(120, expressive.stateChangeMs)

        val reduced = MediaFlowMotion(mode = MotionMode.EXPRESSIVE, reduceMotion = true)
        assertFalse(reduced.animationsEnabled)
        assertEquals(0, reduced.stateChangeMs)
        assertEquals(0, reduced.sheetSpringMs)

        val off = MediaFlowMotion(mode = MotionMode.OFF, reduceMotion = false)
        assertFalse(off.animationsEnabled)
        assertEquals(0, off.playerFadeMs)
    }
}
