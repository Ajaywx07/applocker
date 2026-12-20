package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    AMOLED("AMOLED Black")
}

enum class AccentPreset(val label: String, val color: Color) {
    RUBY("Ruby", RubyPrimary),
    CYAN("Cyan", CyanPrimary),
    EMERALD("Emerald", EmeraldPrimary),
    AMBER("Amber", AmberPrimary),
    INDIGO("Indigo", IndigoPrimary)
}

val RubiVaultShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun RubiVaultTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    accentPreset: AccentPreset = AccentPreset.RUBY,
    content: @Composable () -> Unit
) {
    val accent = accentPreset.color
    val darkContainer = when (accentPreset) {
        AccentPreset.RUBY -> RubyContainer
        AccentPreset.CYAN -> CyanContainer
        AccentPreset.EMERALD -> EmeraldContainer
        AccentPreset.AMBER -> AmberContainer
        AccentPreset.INDIGO -> IndigoContainer
    }
    val darkOnContainer = when (accentPreset) {
        AccentPreset.RUBY -> RubyOnContainer
        AccentPreset.CYAN -> CyanOnContainer
        AccentPreset.EMERALD -> EmeraldOnContainer
        AccentPreset.AMBER -> AmberOnContainer
        AccentPreset.INDIGO -> IndigoOnContainer
    }

    val colorScheme = when (themeMode) {
        ThemeMode.LIGHT -> lightColorScheme(
            primary = accent,
            onPrimary = Color.White,
            primaryContainer = accent.copy(alpha = 0.14f),
            onPrimaryContainer = accent,
            secondary = AmberPrimary,
            onSecondary = Color.White,
            tertiary = EmeraldPrimary,
            onTertiary = Color.White,
            background = LightBg,
            onBackground = LightOnBg,
            surface = LightSurface,
            onSurface = LightOnBg,
            surfaceVariant = LightSurfaceVariant,
            onSurfaceVariant = LightOnSurfaceMuted,
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFF0F3F9),
            surfaceContainer = LightSurface,
            surfaceContainerHigh = LightSurfaceVariant,
            surfaceContainerHighest = LightSurfaceHigh,
            outline = LightOutline,
            outlineVariant = Color(0xFFDCE2EF),
            error = ErrorRed,
            onError = Color.White
        )

        ThemeMode.AMOLED -> darkColorScheme(
            primary = accent,
            onPrimary = Color.White,
            primaryContainer = darkContainer,
            onPrimaryContainer = darkOnContainer,
            secondary = AmberPrimary,
            onSecondary = Color(0xFF1A1200),
            tertiary = EmeraldPrimary,
            onTertiary = Color(0xFF00241A),
            background = AmoledBg,
            onBackground = ObsidianOnBg,
            surface = AmoledSurface,
            onSurface = ObsidianOnBg,
            surfaceVariant = AmoledSurfaceVariant,
            onSurfaceVariant = ObsidianOnSurfaceMuted,
            surfaceContainerLowest = AmoledBg,
            surfaceContainerLow = Color(0xFF06080C),
            surfaceContainer = AmoledSurface,
            surfaceContainerHigh = AmoledSurfaceVariant,
            surfaceContainerHighest = Color(0xFF1A202E),
            outline = ObsidianOutline,
            outlineVariant = Color(0xFF1D2433),
            error = ErrorRed,
            onError = Color.White
        )

        ThemeMode.DARK -> darkColorScheme(
            primary = accent,
            onPrimary = Color.White,
            primaryContainer = darkContainer,
            onPrimaryContainer = darkOnContainer,
            secondary = AmberPrimary,
            onSecondary = Color(0xFF1A1200),
            tertiary = EmeraldPrimary,
            onTertiary = Color(0xFF00241A),
            background = ObsidianBg,
            onBackground = ObsidianOnBg,
            surface = ObsidianSurface,
            onSurface = ObsidianOnBg,
            surfaceVariant = ObsidianSurfaceVariant,
            onSurfaceVariant = ObsidianOnSurfaceMuted,
            surfaceContainerLowest = Color(0xFF07090D),
            surfaceContainerLow = Color(0xFF10141E),
            surfaceContainer = ObsidianSurface,
            surfaceContainerHigh = ObsidianSurfaceVariant,
            surfaceContainerHighest = ObsidianSurfaceHigh,
            outline = ObsidianOutline,
            outlineVariant = Color(0xFF232C40),
            error = ErrorRed,
            onError = Color.White
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = RubiVaultTypography,
        shapes = RubiVaultShapes,
        content = content
    )
}
