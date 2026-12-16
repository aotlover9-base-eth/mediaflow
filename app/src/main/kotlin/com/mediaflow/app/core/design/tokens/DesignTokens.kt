package com.mediaflow.app.core.design.tokens

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Exact design tokens extracted from design/tokens/design-system.md (Google Stitch exports).
 * Keep these values in sync with design/tokens/ rather than hard-coding colors or sizes in UI.
 */
object DesignTokens {

    object Spacing {
        val xs = 4.dp
        val sm = 8.dp
        val md = 16.dp
        val lg = 24.dp
        val xl = 32.dp
        val xxl = 48.dp
        val touchMin = 48.dp
        val screenMargin = 16.dp
    }

    object Radius {
        val sm = 8.dp
        val md = 12.dp
        val lg = 16.dp
        val miniPlayer = 20.dp
        val card = 24.dp
        val sheet = 28.dp
    }

    object MotionDurationMs {
        const val stateChange = 120
        const val sheetSpring = 360
        const val playerFade = 250
        const val gestureFlash = 150
    }

    object Amoled {
        val surface = Color(0xFF000000)
        val surfaceContainerLowest = Color(0xFF000000)
        val surfaceContainerLow = Color(0xFF09090B)
        val surfaceContainer = Color(0xFF0E0E10)
        val surfaceContainerHigh = Color(0xFF18181B)
        val surfaceContainerHighest = Color(0xFF202024)
    }

    /** Cobalt & Mint preset (Sunrise default). */
    object SunriseLight {
        val primary = Color(0xFF5B5A8B)
        val onPrimary = Color(0xFFFBF7FF)
        val primaryContainer = Color(0xFFBBB9F1)
        val onPrimaryContainer = Color(0xFF363564)
        val secondary = Color(0xFF006B62)
        val onSecondary = Color(0xFFE2FFF9)
        val secondaryContainer = Color(0xFF89F5E7)
        val onSecondaryContainer = Color(0xFF005C54)
        val tertiary = Color(0xFF8720DE)
        val onTertiary = Color(0xFFFFF6FF)
        val tertiaryContainer = Color(0xFFA347FB)
        val onTertiaryContainer = Color(0xFF000000)
        val error = Color(0xFFA8364B)
        val onError = Color(0xFFFFF7F7)
        val errorContainer = Color(0xFFF97386)
        val onErrorContainer = Color(0xFF6E0523)
        val surface = Color(0xFFFCF8FE)
        val onSurface = Color(0xFF32313B)
        val surfaceContainerLowest = Color(0xFFFFFFFF)
        val surfaceContainerLow = Color(0xFFF6F2FA)
        val surfaceContainer = Color(0xFFF0ECF6)
        val surfaceContainerHigh = Color(0xFFEAE6F1)
        val surfaceContainerHighest = Color(0xFFE4E1ED)
        val surfaceVariant = Color(0xFFE4E1ED)
        val onSurfaceVariant = Color(0xFF5F5E68)
        val outline = Color(0xFF7B7984)
        val outlineVariant = Color(0xFFB3B0BC)
        val inverseSurface = Color(0xFF0E0E12)
        val inverseOnSurface = Color(0xFF9E9CA2)
    }

    object SunriseDark {
        val primary = Color(0xFFC5C2EE)
        val onPrimary = Color(0xFF3D3C61)
        val primaryContainer = Color(0xFF504F74)
        val onPrimaryContainer = Color(0xFFE3E0FF)
        val secondary = Color(0xFF6BD8CB)
        val onSecondary = Color(0xFF004942)
        val secondaryContainer = Color(0xFF00443D)
        val onSecondaryContainer = Color(0xFF63D1C3)
        val tertiary = Color(0xFFC081FF)
        val onTertiary = Color(0xFF32005B)
        val tertiaryContainer = Color(0xFFA347FB)
        val onTertiaryContainer = Color(0xFF000000)
        val error = Color(0xFFF97386)
        val onError = Color(0xFF490013)
        val errorContainer = Color(0xFF871C34)
        val onErrorContainer = Color(0xFFFF97A3)
        val surface = Color(0xFF0E0E12)
        val onSurface = Color(0xFFE7E4F0)
        val surfaceContainerLowest = Color(0xFF000000)
        val surfaceContainerLow = Color(0xFF131318)
        val surfaceContainer = Color(0xFF191920)
        val surfaceContainerHigh = Color(0xFF1F1F26)
        val surfaceContainerHighest = Color(0xFF25252E)
        val surfaceVariant = Color(0xFF25252E)
        val onSurfaceVariant = Color(0xFFACA9B5)
        val outline = Color(0xFF76747F)
        val outlineVariant = Color(0xFF484750)
        val inverseSurface = Color(0xFFFCF8FE)
        val inverseOnSurface = Color(0xFF56545A)
    }

    /** Lagoon preset (Teal, Blue, Mint). */
    object LagoonLight {
        val primary = Color(0xFF006575)
        val onPrimary = Color(0xFFDCF7FF)
        val primaryContainer = Color(0xFF00DCFD)
        val onPrimaryContainer = Color(0xFF004955)
        val secondary = Color(0xFF0050D4)
        val onSecondary = Color(0xFFF1F2FF)
        val secondaryContainer = Color(0xFFC4D0FF)
        val onSecondaryContainer = Color(0xFF003EA9)
        val tertiary = Color(0xFF006947)
        val onTertiary = Color(0xFFC8FFE0)
        val tertiaryContainer = Color(0xFF69F6B8)
        val onTertiaryContainer = Color(0xFF005A3C)
        val surface = Color(0xFFECF8FF)
        val onSurface = Color(0xFF003342)
        val surfaceContainerLowest = Color(0xFFFFFFFF)
        val surfaceContainerLow = Color(0xFFDEF4FF)
        val surfaceContainer = Color(0xFFC9EEFF)
        val surfaceContainerHigh = Color(0xFFB9EAFF)
        val surfaceContainerHighest = Color(0xFFAAE6FF)
        val onSurfaceVariant = Color(0xFF2F6274)
        val outline = Color(0xFF4D7D91)
    }

    object LagoonDark {
        val primary = Color(0xFF7AE6FF)
        val onPrimary = Color(0xFF005360)
        val primaryContainer = Color(0xFF004F5C)
        val onPrimaryContainer = Color(0xFFAEEFFF)
        val secondary = Color(0xFF7799FF)
        val onSecondary = Color(0xFF001B55)
        val tertiary = Color(0xFF9BFFCE)
        val onTertiary = Color(0xFF006443)
        val surface = Color(0xFF001017)
        val onSurface = Color(0xFFC1ECFF)
        val surfaceVariant = Color(0xFF132E38)
        val surfaceContainerLowest = Color(0xFF000000)
        val surfaceContainerLow = Color(0xFF00161E)
        val surfaceContainer = Color(0xFF001D26)
        val surfaceContainerHigh = Color(0xFF00232E)
        val surfaceContainerHighest = Color(0xFF002A36)
        val onSurfaceVariant = Color(0xFF81B2C7)
        val outline = Color(0xFF4B7C8F)
    }

    /** Berry preset (Magenta, Violet, Peach). */
    object BerryLight {
        val primary = Color(0xFFA31D8E)
        val onPrimary = Color(0xFFFFEEF6)
        val primaryContainer = Color(0xFFFE70DE)
        val onPrimaryContainer = Color(0xFF4F0044)
        val secondary = Color(0xFF8329C8)
        val onSecondary = Color(0xFFFCEEFF)
        val secondaryContainer = Color(0xFFE7C5FF)
        val onSecondaryContainer = Color(0xFF6C00B0)
        val tertiary = Color(0xFF894C00)
        val onTertiary = Color(0xFFFFF0E6)
        val tertiaryContainer = Color(0xFFFF9724)
        val onTertiaryContainer = Color(0xFF4C2700)
        val surface = Color(0xFFFFF3FB)
        val onSurface = Color(0xFF412445)
        val surfaceContainerLowest = Color(0xFFFFFFFF)
        val surfaceContainerLow = Color(0xFFFFEBFC)
        val surfaceContainer = Color(0xFFFFDEFE)
        val surfaceContainerHigh = Color(0xFFFFD6FF)
        val surfaceContainerHighest = Color(0xFFFECDFF)
        val onSurfaceVariant = Color(0xFF715074)
        val outline = Color(0xFF8E6B91)
    }

    object BerryDark {
        val primary = Color(0xFFFF80E1)
        val onPrimary = Color(0xFF5B004E)
        val primaryContainer = Color(0xFF6B0059)
        val onPrimaryContainer = Color(0xFFFFD6F4)
        val secondary = Color(0xFFC57EFF)
        val onSecondary = Color(0xFF340058)
        val tertiary = Color(0xFFFFA854)
        val onTertiary = Color(0xFF572E00)
        val surface = Color(0xFF1D0322)
        val onSurface = Color(0xFFFFDAFE)
        val surfaceVariant = Color(0xFF331438)
        val surfaceContainerLowest = Color(0xFF000000)
        val surfaceContainerLow = Color(0xFF24062A)
        val surfaceContainer = Color(0xFF2C0B32)
        val surfaceContainerHigh = Color(0xFF34103B)
        val surfaceContainerHighest = Color(0xFF3C1543)
        val onSurfaceVariant = Color(0xFFC69EC7)
        val outline = Color(0xFF8D6A8F)
    }
}
