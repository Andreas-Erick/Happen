package com.happen.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.happen.app.R

/** Accent colours a person can choose, each with a light and a dark version. */
enum class Accent(val label: Int, val light: Long, val dark: Long, val onDark: Long) {
    ROTKOHL(R.string.accent_rotkohl, 0xFF8C2F6E, 0xFFD97CBA, 0xFF2B0622),
    SENF(R.string.accent_senf, 0xFF805B00, 0xFFF0BE2E, 0xFF2A1E00),
    GURKE(R.string.accent_gurke, 0xFF2F6B3A, 0xFF8CCB7E, 0xFF0B2A10),
    RADIESCHEN(R.string.accent_radieschen, 0xFFB3243A, 0xFFFF8A92, 0xFF3B0009),
    BLAUBEERE(R.string.accent_blaubeere, 0xFF2A55A8, 0xFF8DB4FF, 0xFF001B45),
    KAROTTE(R.string.accent_karotte, 0xFF9E4300, 0xFFFF9D5C, 0xFF341300),
    AUBERGINE(R.string.accent_aubergine, 0xFF5F3F9E, 0xFFBFA3FF, 0xFF1F0A4D),
    PFEFFER(R.string.accent_pfeffer, 0xFF3D3A3C, 0xFFDCD7DA, 0xFF1C1A1B);

    companion object { fun of(name: String) = entries.find { it.name == name } ?: ROTKOHL }
}

object Neutral {
    const val LIGHT_CANVAS = 0xFFF3F2F4
    const val LIGHT_CARD = 0xFFFFFFFF
    const val LIGHT_WELL = 0xFFE6E3E6
    const val LIGHT_INK = 0xFF1D171B
    const val LIGHT_MUTED = 0xFF645A62
    const val DARK_CANVAS = 0xFF000000
    const val DARK_CARD = 0xFF161315
    const val DARK_WELL = 0xFF2A2529
    const val DARK_INK = 0xFFF3EFF2
    const val DARK_MUTED = 0xFFA99FA6
}

@Composable
fun HappenTheme(accent: Accent, content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) darkColorScheme(
        primary = Color(accent.dark), onPrimary = Color(accent.onDark),
        secondary = Color(Neutral.DARK_INK), secondaryContainer = Color(Neutral.DARK_WELL), onSecondaryContainer = Color(Neutral.DARK_INK),
        background = Color(Neutral.DARK_CANVAS), onBackground = Color(Neutral.DARK_INK),
        surface = Color(Neutral.DARK_CANVAS), onSurface = Color(Neutral.DARK_INK), onSurfaceVariant = Color(Neutral.DARK_MUTED),
        surfaceContainerLow = Color(Neutral.DARK_CARD), surfaceContainer = Color(Neutral.DARK_CARD),
        surfaceContainerHigh = Color(Neutral.DARK_CARD), surfaceContainerHighest = Color(Neutral.DARK_WELL),
        outline = Color(Neutral.DARK_MUTED), outlineVariant = Color(Neutral.DARK_WELL), error = Color(0xFFFF8A80),
    ) else lightColorScheme(
        primary = Color(accent.light), onPrimary = Color.White,
        secondary = Color(Neutral.LIGHT_INK), secondaryContainer = Color(Neutral.LIGHT_WELL), onSecondaryContainer = Color(Neutral.LIGHT_INK),
        background = Color(Neutral.LIGHT_CANVAS), onBackground = Color(Neutral.LIGHT_INK),
        surface = Color(Neutral.LIGHT_CANVAS), onSurface = Color(Neutral.LIGHT_INK), onSurfaceVariant = Color(Neutral.LIGHT_MUTED),
        surfaceContainerLow = Color(Neutral.LIGHT_CARD), surfaceContainer = Color(Neutral.LIGHT_CARD),
        surfaceContainerHigh = Color(Neutral.LIGHT_CARD), surfaceContainerHighest = Color(Neutral.LIGHT_WELL),
        outline = Color(Neutral.LIGHT_MUTED), outlineVariant = Color(Neutral.LIGHT_WELL), error = Color(0xFFB3261E),
    )
    MaterialTheme(
        colorScheme = colors,
        shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(26.dp)),
        content = content,
    )
}
