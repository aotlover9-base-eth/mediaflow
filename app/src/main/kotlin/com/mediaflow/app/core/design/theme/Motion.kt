package com.mediaflow.app.core.design.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import com.mediaflow.app.core.design.tokens.DesignTokens

enum class MotionMode {
    EXPRESSIVE,
    SUBTLE,
    OFF,
}

/**
 * Motion parameters derived from design/tokens/design-system.md and user reduce-motion settings.
 */
@Immutable
data class MediaFlowMotion(
    val mode: MotionMode = MotionMode.EXPRESSIVE,
    val reduceMotion: Boolean = false,
) {
    val animationsEnabled: Boolean
        get() = !reduceMotion && mode != MotionMode.OFF

    val stateChangeMs: Int
        get() = if (animationsEnabled) DesignTokens.MotionDurationMs.stateChange else 0

    val sheetSpringMs: Int
        get() = if (animationsEnabled) DesignTokens.MotionDurationMs.sheetSpring else 0

    val playerFadeMs: Int
        get() = if (animationsEnabled) DesignTokens.MotionDurationMs.playerFade else 0

    val gestureFlashMs: Int
        get() = if (animationsEnabled) DesignTokens.MotionDurationMs.gestureFlash else 0

    val stateChangeEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val sheetSpringEasing: Easing = CubicBezierEasing(0.34f, 1.36f, 0.64f, 1f)

    fun <T> stateSpec(): FiniteAnimationSpec<T> =
        tween(durationMillis = stateChangeMs, easing = stateChangeEasing)

    fun <T> expressiveSpring(): FiniteAnimationSpec<T> = when {
        !animationsEnabled -> tween(durationMillis = 0)
        mode == MotionMode.SUBTLE -> tween(durationMillis = DesignTokens.MotionDurationMs.playerFade)
        else -> spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        )
    }
}
