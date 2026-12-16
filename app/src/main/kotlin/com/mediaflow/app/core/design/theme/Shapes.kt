package com.mediaflow.app.core.design.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import com.mediaflow.app.core.design.tokens.DesignTokens

/**
 * Material 3 shape tokens matching Stitch exports: 24dp cards, 28dp bottom sheets, 16dp tiles.
 */
val MediaFlowShapes = Shapes(
    extraSmall = RoundedCornerShape(DesignTokens.Radius.sm),
    small = RoundedCornerShape(DesignTokens.Radius.md),
    medium = RoundedCornerShape(DesignTokens.Radius.lg),
    large = RoundedCornerShape(DesignTokens.Radius.card),
    extraLarge = RoundedCornerShape(DesignTokens.Radius.sheet),
)

val MiniPlayerShape = RoundedCornerShape(DesignTokens.Radius.miniPlayer)
val BottomSheetTopShape = RoundedCornerShape(
    topStart = DesignTokens.Radius.sheet,
    topEnd = DesignTokens.Radius.sheet,
)
