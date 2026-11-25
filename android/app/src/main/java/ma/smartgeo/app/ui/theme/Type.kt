package ma.smartgeo.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ma.smartgeo.app.R

// DM Sans, the same font as the web admin
val DmSans = FontFamily(
    Font(R.font.dm_sans_regular, FontWeight.Normal),
    Font(R.font.dm_sans_medium, FontWeight.Medium),
    Font(R.font.dm_sans_bold, FontWeight.Bold)
)

// Big, thick text for readability (emulator + projector):
// titles = Bold, normal text = Medium, small labels = Bold.
// "sp" sizes also follow the phone's own font size setting (accessibility).
private val base = Typography()

val Typography = Typography(
    displaySmall   = base.displaySmall.copy(fontFamily = DmSans, fontWeight = FontWeight.Bold),
    headlineLarge  = base.headlineLarge.copy(fontFamily = DmSans, fontWeight = FontWeight.Bold, fontSize = 35.sp, lineHeight = 43.sp),
    headlineMedium = base.headlineMedium.copy(fontFamily = DmSans, fontWeight = FontWeight.Bold, fontSize = 31.sp, lineHeight = 39.sp),
    headlineSmall  = base.headlineSmall.copy(fontFamily = DmSans, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 36.sp),
    titleLarge     = base.titleLarge.copy(fontFamily = DmSans, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 31.sp),
    titleMedium    = base.titleMedium.copy(fontFamily = DmSans, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 26.sp),
    titleSmall     = base.titleSmall.copy(fontFamily = DmSans, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 23.sp),
    bodyLarge      = base.bodyLarge.copy(fontFamily = DmSans, fontWeight = FontWeight.Medium, fontSize = 18.sp, lineHeight = 26.sp),
    bodyMedium     = base.bodyMedium.copy(fontFamily = DmSans, fontWeight = FontWeight.Medium, fontSize = 16.5.sp, lineHeight = 24.sp),
    bodySmall      = base.bodySmall.copy(fontFamily = DmSans, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 21.sp),
    labelLarge     = base.labelLarge.copy(fontFamily = DmSans, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 22.sp),
    labelMedium    = base.labelMedium.copy(fontFamily = DmSans, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 20.sp),
    labelSmall     = base.labelSmall.copy(fontFamily = DmSans, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 19.sp)
)