package dev.pixelshade

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.materialkolor.dynamicColorScheme

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PixelShadeTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val settings = remember { PanelSettings(context) }
    var version by remember { mutableIntStateOf(0) }
    DisposableEffect(settings) {
        val listener = settings.onChange { version++ }
        onDispose { settings.stopObserving(listener) }
    }
    val colorScheme = remember(dark, version) {
        val seed = settings.accentColor
        if (settings.accent == Accent.CUSTOM && seed != null) {
            dynamicColorScheme(
                seedColor = Color(seed),
                isDark = dark,
                isAmoled = false,
                style = settings.style.paletteStyle,
                contrastLevel = settings.contrast.level,
            )
        } else {
            systemColorScheme(context, dark)
        }
    }
    MaterialExpressiveTheme(colorScheme = colorScheme, content = content)
}

fun systemColorScheme(context: Context, dark: Boolean): ColorScheme = runCatching {
    if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
}.getOrElse {
    if (dark) darkColorScheme() else lightColorScheme()
}
