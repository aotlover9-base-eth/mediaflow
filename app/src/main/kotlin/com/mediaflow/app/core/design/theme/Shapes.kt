package com.mediaflow.app.core.design.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Shape
import com.mediaflow.app.core.design.tokens.DesignTokens
import kotlin.math.roundToInt

const val DEFAULT_CORNER_ROUNDNESS = 35

@Immutable
data class MediaFlowExtendedShapes(
    val cornerRoundness: Int = DEFAULT_CORNER_ROUNDNESS,
    val shapes: Shapes = shapesForRoundness(DEFAULT_CORNER_ROUNDNESS),
    val miniPlayer: Shape = miniPlayerShapeForRoundness(DEFAULT_CORNER_ROUNDNESS),
    val bottomSheetTop: Shape = bottomSheetTopShapeForRoundness(DEFAULT_CORNER_ROUNDNESS),
    val pill: Shape = pillShapeForRoundness(DEFAULT_CORNER_ROUNDNESS),
)

fun shapesForRoundness(roundnessPercent: Int): Shapes {
    val scale = roundnessPercent.coerceIn(0, 100) / 100f
    return Shapes(
        extraSmall = RoundedCornerShape(DesignTokens.Radius.sm * scale),
        small = RoundedCornerShape(DesignTokens.Radius.md * scale),
        medium = RoundedCornerShape(DesignTokens.Radius.lg * scale),
        large = RoundedCornerShape(DesignTokens.Radius.card * scale),
        extraLarge = RoundedCornerShape(DesignTokens.Radius.sheet * scale),
    )
}

fun miniPlayerShapeForRoundness(roundnessPercent: Int): Shape {
    val scale = roundnessPercent.coerceIn(0, 100) / 100f
    return RoundedCornerShape(DesignTokens.Radius.miniPlayer * scale)
}

fun bottomSheetTopShapeForRoundness(roundnessPercent: Int): Shape {
    val scale = roundnessPercent.coerceIn(0, 100) / 100f
    val radius = DesignTokens.Radius.sheet * scale
    return RoundedCornerShape(topStart = radius, topEnd = radius)
}

fun pillShapeForRoundness(roundnessPercent: Int): Shape {
    val cornerPercent = ((roundnessPercent.coerceIn(0, 100) / 100f) * 50f)
        .roundToInt()
        .coerceIn(0, 50)
    return RoundedCornerShape(percent = cornerPercent)
}

fun extendedShapesForRoundness(roundnessPercent: Int): MediaFlowExtendedShapes {
    val clamped = roundnessPercent.coerceIn(0, 100)
    return MediaFlowExtendedShapes(
        cornerRoundness = clamped,
        shapes = shapesForRoundness(clamped),
        miniPlayer = miniPlayerShapeForRoundness(clamped),
        bottomSheetTop = bottomSheetTopShapeForRoundness(clamped),
        pill = pillShapeForRoundness(clamped),
    )
}

val MediaFlowShapes = shapesForRoundness(DEFAULT_CORNER_ROUNDNESS)
