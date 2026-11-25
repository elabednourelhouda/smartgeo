package ma.smartgeo.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import ma.smartgeo.app.R

// DM Sans, the same font as the web admin
val DmSans = FontFamily(
    Font(R.font.dm_sans_regular, FontWeight.Normal),
    Font(R.font.dm_sans_medium, FontWeight.Medium),
    Font(R.font.dm_sans_bold, FontWeight.Bold)
)

// Start from Material's default sizes, apply DM Sans everywhere,
// bold for titles (700), regular for text (400), medium for labels (500)
private val base = Typography()

val Typography = Typography(
    displaySmall   = base.displaySmall.copy(fontFamily = DmSans, fontWeight = FontWeight.Bold),
    headlineLarge  = base.headlineLarge.copy(fontFamily = DmSans, fontWeight = FontWeight.Bold),
    headlineMedium = base.headlineMedium.copy(fontFamily = DmSans, fontWeight = FontWeight.Bold),
    headlineSmall  = base.headlineSmall.copy(fontFamily = DmSans, fontWeight = FontWeight.Bold),
    titleLarge     = base.titleLarge.copy(fontFamily = DmSans, fontWeight = FontWeight.Bold),
    titleMedium    = base.titleMedium.copy(fontFamily = DmSans, fontWeight = FontWeight.Bold),
    titleSmall     = base.titleSmall.copy(fontFamily = DmSans, fontWeight = FontWeight.Medium),
    bodyLarge      = base.bodyLarge.copy(fontFamily = DmSans, fontWeight = FontWeight.Normal),
    bodyMedium     = base.bodyMedium.copy(fontFamily = DmSans, fontWeight = FontWeight.Normal),
    bodySmall      = base.bodySmall.copy(fontFamily = DmSans, fontWeight = FontWeight.Normal),
    labelLarge     = base.labelLarge.copy(fontFamily = DmSans, fontWeight = FontWeight.Medium),
    labelMedium    = base.labelMedium.copy(fontFamily = DmSans, fontWeight = FontWeight.Medium),
    labelSmall     = base.labelSmall.copy(fontFamily = DmSans, fontWeight = FontWeight.Medium)
)