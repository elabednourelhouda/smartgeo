package ma.smartgeo.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// SmartGeo is always light (white background), like the web admin:
// no dark mode and no "dynamic colors" taken from the phone's wallpaper.
private val SmartGeoColors = lightColorScheme(
    primary              = BlueDeep,
    onPrimary            = Color.White,
    primaryContainer     = BluePale,
    onPrimaryContainer   = BlueDeep,

    secondary            = Raspberry,
    onSecondary          = Color.White,
    secondaryContainer   = BlushBg,
    onSecondaryContainer = RaspberryDeep,

    tertiary             = Violet,
    onTertiary           = Color.White,
    tertiaryContainer    = VioletPale,
    onTertiaryContainer  = VioletDeep,

    background           = PageWhite,
    onBackground         = Ink,
    surface              = PageWhite,
    onSurface            = Ink,
    surfaceVariant       = GreyPale,
    onSurfaceVariant     = Graphite,

    // Light greys instead of Material's default lavender tints
    surfaceContainerLowest  = PageWhite,
    surfaceContainerLow     = Color(0xFFFAFAFB),
    surfaceContainer        = Color(0xFFF7F8FA),
    surfaceContainerHigh    = Color(0xFFF2F3F6),
    surfaceContainerHighest = Color(0xFFEDEEF2),

    outline              = Silver,
    outlineVariant       = Line,
    error                = RaspberryDeep,
    onError              = Color.White
)

@Composable
fun SmartGeoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SmartGeoColors,
        typography = Typography,
        content = content
    )
}