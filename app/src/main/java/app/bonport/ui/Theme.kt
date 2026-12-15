package app.bonport.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.bonport.R

/** Design « clair et doux » : fond crème, cartes blanches, orange fluo pour les aplats. */
object Ancre {
    val Orange = Color(0xFFFF5E00)
    val OrangeSoft = Color(0xFFFFE2CF)
    val OrangeText = Color(0xFFB03E00) // orange lisible sur fond clair
    val Ink = Color(0xFF1A1A1A)
    val Muted = Color(0xFF6B6259)
    val Cream = Color(0xFFFBF7F2)
    val Line = Color(0xFFE3DBD1)
    val Red = Color(0xFFB3121F)
    val RedBorder = Color(0xFFD11A2A)
}

val Grotesk = FontFamily(
    Font(R.font.space_grotesk_medium, FontWeight.Medium),
    Font(R.font.space_grotesk_bold, FontWeight.Bold),
)

private val scheme = lightColorScheme(
    primary = Ancre.Ink,
    onPrimary = Color.White,
    primaryContainer = Ancre.OrangeSoft,
    onPrimaryContainer = Ancre.Ink,
    secondary = Ancre.OrangeText,
    onSecondary = Color.White,
    secondaryContainer = Ancre.OrangeSoft,
    onSecondaryContainer = Ancre.Ink,
    tertiaryContainer = Color(0xFFFFF0D6),
    onTertiaryContainer = Ancre.Ink,
    background = Ancre.Cream,
    onBackground = Ancre.Ink,
    surface = Ancre.Cream,
    onSurface = Ancre.Ink,
    onSurfaceVariant = Ancre.Muted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color.White,
    outline = Ancre.Line,
    outlineVariant = Ancre.Line,
    error = Ancre.Red,
    errorContainer = Color(0xFFFFE4E4),
    onErrorContainer = Ancre.Red,
)

private val base = Typography()
private val typography = Typography(
    headlineLarge = base.headlineLarge.copy(fontFamily = Grotesk, fontWeight = FontWeight.Bold),
    headlineMedium = base.headlineMedium.copy(fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 30.sp),
    headlineSmall = base.headlineSmall.copy(fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 24.sp),
    titleLarge = base.titleLarge.copy(fontFamily = Grotesk, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp),
)

private val shapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun AncreTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, shapes = shapes, content = content)
}
