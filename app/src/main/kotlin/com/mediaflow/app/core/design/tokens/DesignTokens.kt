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
        val surfaceContainerLow = Color(0xFF0D0D10)
        val surfaceContainer = Color(0xFF141418)
        val surfaceContainerHigh = Color(0xFF1B1B20)
        val surfaceContainerHighest = Color(0xFF232329)
    }

    /** Minimal neutral monochrome preset (default). */
    object SunriseLight {
        val primary = Color(0xFF18181E)
        val onPrimary = Color(0xFFFAFAFC)
        val primaryContainer = Color(0xFFE6E6EE)
        val onPrimaryContainer = Color(0xFF18181E)
        val secondary = Color(0xFF475569)
        val onSecondary = Color(0xFFFFFFFF)
        val secondaryContainer = Color(0xFFE8ECF2)
        val onSecondaryContainer = Color(0xFF1E293B)
        val tertiary = Color(0xFF52525B)
        val onTertiary = Color(0xFFFFFFFF)
        val tertiaryContainer = Color(0xFFECECF0)
        val onTertiaryContainer = Color(0xFF27272A)
        val error = Color(0xFFB4233C)
        val onError = Color(0xFFFFFFFF)
        val errorContainer = Color(0xFFFDE8EC)
        val onErrorContainer = Color(0xFF6E0523)
        val surface = Color(0xFFFAFAFC)
        val onSurface = Color(0xFF18181D)
        val surfaceContainerLowest = Color(0xFFFFFFFF)
        val surfaceContainerLow = Color(0xFFF4F4F7)
        val surfaceContainer = Color(0xFFEEEEF2)
        val surfaceContainerHigh = Color(0xFFE7E7EC)
        val surfaceContainerHighest = Color(0xFFE0E0E6)
        val surfaceVariant = Color(0xFFE4E4EA)
        val onSurfaceVariant = Color(0xFF62626E)
        val outline = Color(0xFF888894)
        val outlineVariant = Color(0xFFDCDCE4)
        val inverseSurface = Color(0xFF121216)
        val inverseOnSurface = Color(0xFFF4F4F8)
    }

    object SunriseDark {
        val primary = Color(0xFFE8E8EF)
        val onPrimary = Color(0xFF111115)
        val primaryContainer = Color(0xFF26262F)
        val onPrimaryContainer = Color(0xFFF0F0F6)
        val secondary = Color(0xFFA0A8B8)
        val onSecondary = Color(0xFF14171F)
        val secondaryContainer = Color(0xFF1E2129)
        val onSecondaryContainer = Color(0xFFD6DCE8)
        val tertiary = Color(0xFFB4B4C2)
        val onTertiary = Color(0xFF16161B)
        val tertiaryContainer = Color(0xFF282832)
        val onTertiaryContainer = Color(0xFFE2E2EC)
        val error = Color(0xFFF47183)
        val onError = Color(0xFF490013)
        val errorContainer = Color(0xFF5C1524)
        val onErrorContainer = Color(0xFFFFB4BE)
        val surface = Color(0xFF0A0A0D)
        val onSurface = Color(0xFFECECF2)
        val surfaceContainerLowest = Color(0xFF000000)
        val surfaceContainerLow = Color(0xFF111115)
        val surfaceContainer = Color(0xFF17171C)
        val surfaceContainerHigh = Color(0xFF1E1E24)
        val surfaceContainerHighest = Color(0xFF26262E)
        val surfaceVariant = Color(0xFF22222A)
        val onSurfaceVariant = Color(0xFF9C9CA8)
        val outline = Color(0xFF585864)
        val outlineVariant = Color(0xFF26262E)
        val inverseSurface = Color(0xFFFAFAFC)
        val inverseOnSurface = Color(0xFF18181D)
    }

    /** Lagoon preset (muted slate teal, low saturation). */
    object LagoonLight {
        val primary = Color(0xFF1E5E6E)
        val onPrimary = Color(0xFFF6FCFE)
        val primaryContainer = Color(0xFFD9EDF2)
        val onPrimaryContainer = Color(0xFF103E49)
        val secondary = Color(0xFF36547A)
        val onSecondary = Color(0xFFF5F8FC)
        val secondaryContainer = Color(0xFFDFE7F2)
        val onSecondaryContainer = Color(0xFF1D3554)
        val tertiary = Color(0xFF2E6352)
        val onTertiary = Color(0xFFF4FCF9)
        val tertiaryContainer = Color(0xFFDCEEE8)
        val onTertiaryContainer = Color(0xFF163D30)
        val surface = Color(0xFFF7FAFB)
        val onSurface = Color(0xFF142126)
        val surfaceContainerLowest = Color(0xFFFFFFFF)
        val surfaceContainerLow = Color(0xFFF0F5F7)
        val surfaceContainer = Color(0xFFE8EFF2)
        val surfaceContainerHigh = Color(0xFFE0E9ED)
        val surfaceContainerHighest = Color(0xFFD8E3E8)
        val onSurfaceVariant = Color(0xFF52666E)
        val outline = Color(0xFF7B8E96)
    }

    object LagoonDark {
        val primary = Color(0xFF8CC4D4)
        val onPrimary = Color(0xFF0E2930)
        val primaryContainer = Color(0xFF1D333B)
        val onPrimaryContainer = Color(0xFFD0EBF2)
        val secondary = Color(0xFF96AEC9)
        val onSecondary = Color(0xFF152230)
        val tertiary = Color(0xFF94C4B4)
        val onTertiary = Color(0xFF122922)
        val surface = Color(0xFF090D0F)
        val onSurface = Color(0xFFE4EEF2)
        val surfaceVariant = Color(0xFF1A2429)
        val surfaceContainerLowest = Color(0xFF000000)
        val surfaceContainerLow = Color(0xFF0F1518)
        val surfaceContainer = Color(0xFF151C20)
        val surfaceContainerHigh = Color(0xFF1C2429)
        val surfaceContainerHighest = Color(0xFF232C32)
        val onSurfaceVariant = Color(0xFF8FA4AD)
        val outline = Color(0xFF495961)
    }

    /** Berry preset (muted rose-slate, low saturation). */
    object BerryLight {
        val primary = Color(0xFF6E355A)
        val onPrimary = Color(0xFFFDF8FB)
        val primaryContainer = Color(0xFFF0DCE9)
        val onPrimaryContainer = Color(0xFF471B37)
        val secondary = Color(0xFF5C4775)
        val onSecondary = Color(0xFFFAF8FC)
        val secondaryContainer = Color(0xFFE8E1F0)
        val onSecondaryContainer = Color(0xFF39284D)
        val tertiary = Color(0xFF755240)
        val onTertiary = Color(0xFFFCF9F7)
        val tertiaryContainer = Color(0xFFF0E4DC)
        val onTertiaryContainer = Color(0xFF472D20)
        val surface = Color(0xFFFAF8FA)
        val onSurface = Color(0xFF211A1F)
        val surfaceContainerLowest = Color(0xFFFFFFFF)
        val surfaceContainerLow = Color(0xFFF4EFF3)
        val surfaceContainer = Color(0xFFEDE6EC)
        val surfaceContainerHigh = Color(0xFFE6DEE5)
        val surfaceContainerHighest = Color(0xFFDFD6DE)
        val onSurfaceVariant = Color(0xFF665A63)
        val outline = Color(0xFF8C7E88)
    }

    object BerryDark {
        val primary = Color(0xFFD1A3C0)
        val onPrimary = Color(0xFF301627)
        val primaryContainer = Color(0xFF382230)
        val onPrimaryContainer = Color(0xFFF2DCEB)
        val secondary = Color(0xFFB5A6CC)
        val onSecondary = Color(0xFF231B30)
        val tertiary = Color(0xFFCBB09E)
        val onTertiary = Color(0xFF2E2017)
        val surface = Color(0xFF0C090C)
        val onSurface = Color(0xFFF0E8EE)
        val surfaceVariant = Color(0xFF241C23)
        val surfaceContainerLowest = Color(0xFF000000)
        val surfaceContainerLow = Color(0xFF141013)
        val surfaceContainer = Color(0xFF1B151A)
        val surfaceContainerHigh = Color(0xFF221B21)
        val surfaceContainerHighest = Color(0xFF2A2229)
        val onSurfaceVariant = Color(0xFFA898A4)
        val outline = Color(0xFF5C4E59)
    }
}
