package com.joymusic.android.widget

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.joymusic.shared.settings.ThemePaletteStyle
import com.joymusic.shared.ui.theme.themeColorScheme

internal fun musicWidgetColorScheme(
    artworkSeed: Color?,
    isDark: Boolean,
    systemScheme: () -> ColorScheme,
): ColorScheme = artworkSeed?.let { themeColorScheme(it, isDark, ThemePaletteStyle.TONAL_SPOT) } ?: systemScheme()
