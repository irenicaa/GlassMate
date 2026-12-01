package pro.irenica.glass.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private object GlassMatePalette {
    val blue = Color(0xFF2563EB)
    val ice = Color(0xFFDCE8FF)
    val ink = Color(0xFF101820)
    val paper = Color(0xFFF8FAFC)
    val night = Color(0xFF0B1118)
    val nightPanel = Color(0xFF151D27)
}

private val DayScheme = lightColorScheme(
    primary = GlassMatePalette.blue, onPrimary = Color.White,
    primaryContainer = GlassMatePalette.ice, secondary = Color(0xFF476278),
    tertiary = Color(0xFF8A4B08), background = GlassMatePalette.paper,
    surface = Color.White, onBackground = GlassMatePalette.ink,
    onSurface = GlassMatePalette.ink, outline = Color(0xFF718096),
    error = Color(0xFFB42318),
)
private val NightScheme = darkColorScheme(
    primary = Color(0xFF9FC2FF), onPrimary = Color(0xFF082D69),
    secondary = Color(0xFFB9C9D8), tertiary = Color(0xFFFFC46B),
    background = GlassMatePalette.night, surface = GlassMatePalette.nightPanel,
    onBackground = Color(0xFFE5EDF5), onSurface = Color(0xFFE5EDF5),
    error = Color(0xFFFFB4AB),
)

@Composable
fun GlassMateTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    @Suppress("UNUSED_PARAMETER") dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) = MaterialTheme(
    colorScheme = if (darkTheme) NightScheme else DayScheme,
    typography = GlassMateTypography,
    content = content,
)
