package io.github.kursatkaankara.localllm.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Mint = Color(0xFF7FD1B9)
private val Navy = Color(0xFF1B2A41)

private val DarkColors = darkColorScheme(
    primary = Mint,
    onPrimary = Navy,
    primaryContainer = Color(0xFF2C4A5E),
    onPrimaryContainer = Color(0xFFD6F5EC),
    secondary = Color(0xFFA9C7E8),
    background = Color(0xFF10161F),
    surface = Color(0xFF10161F),
    surfaceVariant = Color(0xFF1F2A36),
    surfaceContainer = Color(0xFF18212C),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF00695C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEFE5),
    onPrimaryContainer = Color(0xFF00201A),
    secondary = Color(0xFF3A5F80),
)

@Composable
fun LocalLlmTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val ctx = LocalContext.current
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        }
        dark -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colors, content = content)
}
