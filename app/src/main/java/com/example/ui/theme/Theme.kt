package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import com.example.R

// --- LyricCut Color Tokens ---
val LyricBackground = Color(0xFFF2F2F7)
val LyricSurface = Color(0xFFFFFFFF)
val LyricSurfaceSubtle = Color(0xFFF2F2F7)
val LyricControlTrack = Color(0xFFE5E5EA)
val LyricTextPrimary = Color(0xFF111111)
val LyricTextSecondary = Color(0xFF6E6E73)
val LyricTextMuted = Color(0xFF8E8E93)
val LyricAccent = Color(0xFF5B4BDB)
val LyricAccentSoft = Color(0xFFECEAFB)
val LyricDivider = Color(0xFFE5E5EA)
val LyricSwitchGreen = Color(0xFF34C759)
val LyricSwitchOff = Color(0xFFC7C7CC)
val LyricDisabledButton = Color(0xFFC7C7CC)
val LyricVideoBlack = Color(0xFF000000)
val LyricVideoCharcoal = Color(0xFF181615)
val LyricVideoMidnight = Color(0xFF0B1120)
val LyricDarkButton = Color(0xFF1C1C1E)
val LyricWaveformInactive = Color(0xFF555558)
val LyricTrimYellow = Color(0xFFFFD60A)
val LyricError = Color(0xFFC62828)
val LyricErrorSoft = Color(0xFFFDECEC)

// --- Bundled Offline Font Families (Newsreader, Source Serif 4, Inter) ---
// Note: font-util bundles static single-weight TTF files in res/font/.
// Mapping weights ensures Compose uses the bundled typeface and never silently falls back.
val NewsreaderFamily = FontFamily(
    Font(R.font.newsreader, FontWeight.Normal),
    Font(R.font.newsreader, FontWeight.Medium),
    Font(R.font.newsreader, FontWeight.SemiBold),
    Font(R.font.newsreader, FontWeight.Bold)
)

val SourceSerif4Family = FontFamily(
    Font(R.font.source_serif_4, FontWeight.Normal),
    Font(R.font.source_serif_4, FontWeight.Medium),
    Font(R.font.source_serif_4, FontWeight.SemiBold),
    Font(R.font.source_serif_4, FontWeight.Bold)
)

val InterFamily = FontFamily(
    Font(R.font.inter, FontWeight.Normal),
    Font(R.font.inter, FontWeight.Medium),
    Font(R.font.inter, FontWeight.SemiBold),
    Font(R.font.inter, FontWeight.Bold)
)

// --- Single Source of Truth for All Text Styles ---
object LyricTextStyles {
    // Newsreader: headings & greeting
    val greeting = TextStyle(
        fontFamily = NewsreaderFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.5).sp
    )
    val screenHeading = TextStyle(
        fontFamily = NewsreaderFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.3).sp
    )
    val topBarTitle = TextStyle(
        fontFamily = NewsreaderFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 21.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.1).sp
    )

    // Source Serif 4: reading text (line height 1.4)
    val lyricLine = TextStyle(
        fontFamily = SourceSerif4Family,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        lineHeight = 23.8.sp
    )
    val helpText = TextStyle(
        fontFamily = SourceSerif4Family,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp
    )

    // Inter: interface controls, labels, buttons, times
    val uiRegular = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 21.sp
    )
    val uiMedium = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 21.sp
    )
    val uiSemiBold = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 21.sp
    )
    val smallMedium = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp
    )
    val smallRegular = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    )

    // Video preview overlay lyric lines (clean bold sans for video legibility)
    val previewCurrentLine = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 31.sp,
        letterSpacing = (-0.3).sp
    )
    val previewSecondaryLine = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        lineHeight = 23.sp
    )
}

private val LyricCutTypography = Typography(
    displaySmall = LyricTextStyles.greeting,
    headlineMedium = LyricTextStyles.screenHeading,
    titleLarge = LyricTextStyles.topBarTitle,
    titleMedium = LyricTextStyles.uiSemiBold,
    bodyLarge = LyricTextStyles.lyricLine,
    bodyMedium = LyricTextStyles.helpText,
    labelLarge = LyricTextStyles.uiMedium,
    labelMedium = LyricTextStyles.smallMedium,
    labelSmall = LyricTextStyles.smallRegular
)

private val LyricCutColorScheme = lightColorScheme(
    primary = LyricAccent,
    onPrimary = Color.White,
    primaryContainer = LyricAccentSoft,
    onPrimaryContainer = LyricAccent,
    secondary = LyricTextSecondary,
    onSecondary = Color.White,
    background = LyricBackground,
    onBackground = LyricTextPrimary,
    surface = LyricSurface,
    onSurface = LyricTextPrimary,
    surfaceVariant = LyricControlTrack,
    onSurfaceVariant = LyricTextSecondary,
    outline = LyricDivider,
    error = LyricError,
    errorContainer = LyricErrorSoft,
    onErrorContainer = LyricError
)

private val LyricCutShapes = androidx.compose.material3.Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp)
)

@Composable
fun LyricCutTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LyricCutColorScheme,
        typography = LyricCutTypography,
        shapes = LyricCutShapes,
        content = content
    )
}
