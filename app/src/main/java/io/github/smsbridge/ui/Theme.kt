package io.github.smsbridge.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

@Composable
fun BridgeTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = if (Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(LocalContext.current) else dynamicLightColorScheme(LocalContext.current)
    } else if (dark) darkColorScheme(primary = Color(0xFF83D5CA), secondary = Color(0xFFB4CCC7), background = Color(0xFF101918))
    else lightColorScheme(primary = Color(0xFF146B65), secondary = Color(0xFF4A635F), tertiary = Color(0xFF40647E),
        background = Color(0xFFF5F9F7), surface = Color(0xFFF5F9F7))
    MaterialTheme(colorScheme = colors, typography = Typography(), content = content)
}
