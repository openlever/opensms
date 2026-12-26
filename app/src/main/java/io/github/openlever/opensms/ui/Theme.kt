package io.github.openlever.opensms.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class BridgeStatusColors(
    val positiveContainer: Color,
    val onPositiveContainer: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val neutralContainer: Color,
    val onNeutralContainer: Color,
)

private val LightStatusColors = BridgeStatusColors(
    positiveContainer = Color(0xFFD6F3EC),
    onPositiveContainer = Color(0xFF0A4F48),
    warningContainer = Color(0xFFFEF0D1),
    onWarningContainer = Color(0xFF6B4700),
    neutralContainer = Color(0xFFE7ECEA),
    onNeutralContainer = Color(0xFF42514E),
)

private val DarkStatusColors = BridgeStatusColors(
    positiveContainer = Color(0xFF134842),
    onPositiveContainer = Color(0xFF9CEADF),
    warningContainer = Color(0xFF4D3808),
    onWarningContainer = Color(0xFFFFD885),
    neutralContainer = Color(0xFF283331),
    onNeutralContainer = Color(0xFFBCCAC7),
)

val LocalBridgeStatusColors = staticCompositionLocalOf { LightStatusColors }

private val BridgeLightColors = lightColorScheme(
    primary = Color(0xFF0F6B64),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCCEFE9),
    onPrimaryContainer = Color(0xFF00201D),
    secondary = Color(0xFF47635F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD7EAE6),
    onSecondaryContainer = Color(0xFF0B201D),
    tertiary = Color(0xFF3E617C),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD1E5F8),
    onTertiaryContainer = Color(0xFF081E2E),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFCE2E0),
    onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFF6FAF8),
    onBackground = Color(0xFF161D1C),
    surface = Color(0xFFF6FAF8),
    onSurface = Color(0xFF161D1C),
    surfaceVariant = Color(0xFFDBE5E2),
    onSurfaceVariant = Color(0xFF404E4B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEFF5F3),
    surfaceContainer = Color(0xFFE8F0ED),
    surfaceContainerHigh = Color(0xFFE0EAE7),
    surfaceContainerHighest = Color(0xFFD8E4E0),
    outline = Color(0xFF6E7D7A),
    outlineVariant = Color(0xFFC0CDCA),
)

private val BridgeDarkColors = darkColorScheme(
    primary = Color(0xFF7DD8CC),
    onPrimary = Color(0xFF003733),
    primaryContainer = Color(0xFF00504A),
    onPrimaryContainer = Color(0xFFB6F3EA),
    secondary = Color(0xFFB1CCC7),
    onSecondary = Color(0xFF1B3531),
    secondaryContainer = Color(0xFF314B47),
    onSecondaryContainer = Color(0xFFCDE8E3),
    tertiary = Color(0xFFA8CAE7),
    onTertiary = Color(0xFF0F334B),
    tertiaryContainer = Color(0xFF264963),
    onTertiaryContainer = Color(0xFFCDE5FF),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    background = Color(0xFF0E1514),
    onBackground = Color(0xFFDEE4E2),
    surface = Color(0xFF0E1514),
    onSurface = Color(0xFFDEE4E2),
    surfaceVariant = Color(0xFF3B4946),
    onSurfaceVariant = Color(0xFFBCC9C6),
    surfaceContainerLowest = Color(0xFF09100F),
    surfaceContainerLow = Color(0xFF151E1D),
    surfaceContainer = Color(0xFF1A2422),
    surfaceContainerHigh = Color(0xFF232E2C),
    surfaceContainerHighest = Color(0xFF2C3936),
    outline = Color(0xFF869491),
    outlineVariant = Color(0xFF3B4946),
)

private val BridgeShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

private val BaseTypography = Typography()
private val BridgeTypography = BaseTypography.copy(
    titleLarge = BaseTypography.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = BaseTypography.titleMedium.copy(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = BaseTypography.titleSmall.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = BaseTypography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = BaseTypography.bodySmall.copy(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = BaseTypography.labelLarge.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelMedium = BaseTypography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = BaseTypography.labelSmall.copy(fontSize = 11.sp, lineHeight = 15.sp),
)

internal fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

@Composable
fun BridgeTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = if (Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(LocalContext.current) else dynamicLightColorScheme(LocalContext.current)
    } else if (dark) {
        BridgeDarkColors
    } else {
        BridgeLightColors
    }
    val statusColors = if (dark) DarkStatusColors else LightStatusColors
    CompositionLocalProvider(LocalBridgeStatusColors provides statusColors) {
        MaterialTheme(
            colorScheme = colors,
            shapes = BridgeShapes,
            typography = BridgeTypography,
            content = content,
        )
    }
}
