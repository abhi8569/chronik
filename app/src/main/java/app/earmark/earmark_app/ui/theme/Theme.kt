package app.earmark.earmark_app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.earmark.earmark_app.R

val Ink = Color(0xFF1B1A17)
val Paper = Color(0xFFF6F1E8)
val PaperBright = Color(0xFFFEFCF8)
val Tangerine = Color(0xFFE85D2A)
val TangerineInk = Color(0xFFC2410C)
val TangerineBright = Color(0xFFFF8A5E)
val Evergreen = Color(0xFF2E5A4F)

private val LightColors = lightColorScheme(
    primary = Ink,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFECE3D4),
    onPrimaryContainer = Ink,
    secondary = Color(0xFF5E5950),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFECE4D8),
    onSecondaryContainer = Color(0xFF211F1B),
    tertiary = TangerineInk,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFD9C7),
    onTertiaryContainer = Color(0xFF3A1103),
    background = Paper,
    onBackground = Ink,
    surface = PaperBright,
    onSurface = Ink,
    surfaceVariant = Color(0xFFE9E2D6),
    onSurfaceVariant = Color(0xFF5B564D),
    outline = Color(0xFF887F74),
    outlineVariant = Color(0xFFD4CCBF),
    scrim = Color.Black,
    inverseSurface = Color(0xFF302E2A),
    inverseOnSurface = Color(0xFFF6F1E8),
    inversePrimary = Color(0xFFD6CFC2),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    surfaceBright = PaperBright,
    surfaceDim = Color(0xFFDDD7CC),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFCF9F3),
    surfaceContainer = Color(0xFFF3EDE3),
    surfaceContainerHigh = Color(0xFFEDE6DB),
    surfaceContainerHighest = Color(0xFFE6DFD2)
)

private val WhiteColors = lightColorScheme(
    primary = Ink,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF0ECE6),
    onPrimaryContainer = Ink,
    secondary = Color(0xFF5E5950),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF1EEE9),
    onSecondaryContainer = Color(0xFF211F1B),
    tertiary = TangerineInk,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE4D7),
    onTertiaryContainer = Color(0xFF3A1103),
    background = Color.White,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = Color(0xFFF1F0EE),
    onSurfaceVariant = Color(0xFF5B564D),
    outline = Color(0xFF8B8781),
    outlineVariant = Color(0xFFE2DFDA),
    scrim = Color.Black,
    inverseSurface = Color(0xFF302E2A),
    inverseOnSurface = Color(0xFFF6F1E8),
    inversePrimary = Ink,
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFECEAE6),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFBFBFA),
    surfaceContainer = Color(0xFFF5F4F2),
    surfaceContainerHigh = Color(0xFFEFEEEC),
    surfaceContainerHighest = Color(0xFFE8E7E4)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF2EBDF),
    onPrimary = Ink,
    primaryContainer = Color(0xFF3C372F),
    onPrimaryContainer = Color(0xFFF7F0E4),
    secondary = Color(0xFFCBC4B8),
    onSecondary = Color(0xFF322F29),
    secondaryContainer = Color(0xFF48443C),
    onSecondaryContainer = Color(0xFFE8E1D5),
    tertiary = TangerineBright,
    onTertiary = Color(0xFF3B1205),
    tertiaryContainer = Color(0xFF6A2A10),
    onTertiaryContainer = Color(0xFFFFDBCC),
    background = Color(0xFF12110F),
    onBackground = Color(0xFFEDE7DC),
    surface = Color(0xFF171613),
    onSurface = Color(0xFFEDE7DC),
    surfaceVariant = Color(0xFF47433C),
    onSurfaceVariant = Color(0xFFCBC4B8),
    outline = Color(0xFF958E83),
    outlineVariant = Color(0xFF47433C),
    scrim = Color.Black,
    inverseSurface = Color(0xFFEDE7DC),
    inverseOnSurface = Color(0xFF322F2A),
    inversePrimary = Ink,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    surfaceBright = Color(0xFF3D3A34),
    surfaceDim = Color(0xFF12110F),
    surfaceContainerLowest = Color(0xFF0D0C0A),
    surfaceContainerLow = Color(0xFF1A1916),
    surfaceContainer = Color(0xFF1E1D1A),
    surfaceContainerHigh = Color(0xFF282621),
    surfaceContainerHighest = Color(0xFF33302A)
)

@OptIn(ExperimentalTextApi::class)
val InstrumentSans: FontFamily = FontFamily(
    Font(
        R.font.instrument_sans_variable,
        weight = FontWeight.Normal,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(400),
            FontVariation.width(100f)
        )
    ),
    Font(
        R.font.instrument_sans_variable,
        weight = FontWeight.Medium,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(500),
            FontVariation.width(100f)
        )
    ),
    Font(
        R.font.instrument_sans_variable,
        weight = FontWeight.SemiBold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(600),
            FontVariation.width(100f)
        )
    ),
    Font(
        R.font.instrument_sans_variable,
        weight = FontWeight.Bold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(700),
            FontVariation.width(100f)
        )
    )
)

@OptIn(ExperimentalTextApi::class)
val Newsreader: FontFamily = FontFamily(
    Font(
        R.font.newsreader_variable,
        weight = FontWeight.Normal,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400))
    ),
    Font(
        R.font.newsreader_variable,
        weight = FontWeight.Medium,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(500))
    ),
    Font(
        R.font.newsreader_variable,
        weight = FontWeight.SemiBold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))
    ),
    Font(
        R.font.newsreader_variable,
        weight = FontWeight.Bold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(700))
    ),
    Font(
        R.font.newsreader_italic_variable,
        weight = FontWeight.Normal,
        style = FontStyle.Italic,
        variationSettings = FontVariation.Settings(FontVariation.weight(400))
    )
)

private val EarmarkTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = Newsreader,
        fontWeight = FontWeight.SemiBold,
        fontSize = 56.sp,
        lineHeight = 58.sp,
        letterSpacing = (-1.6).sp
    ),
    displayMedium = TextStyle(
        fontFamily = Newsreader,
        fontWeight = FontWeight.SemiBold,
        fontSize = 46.sp,
        lineHeight = 49.sp,
        letterSpacing = (-1.1).sp
    ),
    displaySmall = TextStyle(
        fontFamily = Newsreader,
        fontWeight = FontWeight.SemiBold,
        fontSize = 38.sp,
        lineHeight = 42.sp,
        letterSpacing = (-0.8).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = Newsreader,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = Newsreader,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.3).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = Newsreader,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 29.sp
    ),
    titleLarge = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 21.sp,
        lineHeight = 27.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        lineHeight = 26.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 23.sp
    ),
    bodySmall = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    labelLarge = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.2.sp
    ),
    labelMedium = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp
    ),
    labelSmall = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.5.sp
    )
)

private val EarmarkShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(32.dp)
)

@Composable
fun EarmarkTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    whiteTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colors = when {
        whiteTheme && !darkTheme -> WhiteColors
        darkTheme -> DarkColors
        else -> LightColors
    }
    MaterialExpressiveTheme(
        colorScheme = colors,
        motionScheme = MotionScheme.expressive(),
        shapes = EarmarkShapes,
        typography = EarmarkTypography,
        content = content
    )
}

@Composable
fun rememberAccent(): Color = MaterialTheme.colorScheme.tertiary
