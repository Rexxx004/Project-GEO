package com.geozen.live.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geozen.live.R

val GeozenDisplayFont = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal),
    Font(R.font.space_grotesk, FontWeight.Medium),
    Font(R.font.space_grotesk, FontWeight.SemiBold),
    Font(R.font.space_grotesk, FontWeight.Bold)
)

val GeozenBodyFont = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold)
)

val GeozenMonoFont = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
    Font(R.font.jetbrains_mono, FontWeight.Bold)
)

val GeozenTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = GeozenDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = GeozenDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontFamily = GeozenDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = GeozenDisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    titleSmall = TextStyle(
        fontFamily = GeozenBodyFont,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = GeozenBodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = GeozenBodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodySmall = TextStyle(
        fontFamily = GeozenBodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = GeozenBodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = GeozenBodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.3.sp
    ),
    labelSmall = TextStyle(
        fontFamily = GeozenMonoFont,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.4.sp
    )
)

val GeozenShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Immutable
data class GeozenPalette(
    val dark: Boolean,
    val bg: Color,
    val panel: Color,
    val panelElevated: Color,
    val border: Color,
    val divider: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val danger: Color,
    val dangerContainer: Color
)

fun geozenAccentColor(name: String): Color = when (name) {
    "Blue" -> Color(0xFF4A90FF)
    "Violet" -> Color(0xFF9B6BFF)
    "Emerald" -> Color(0xFF1DB978)
    "Rose" -> Color(0xFFED5D8E)
    "Cyan" -> Color(0xFF12B1D4)
    "Coral" -> Color(0xFFF07358)
    "Indigo" -> Color(0xFF6976E8)
    "Lime" -> Color(0xFF8FB82E)
    "Silver" -> Color(0xFF94A3B8)
    else -> Color(0xFFE0B15A)
}

fun buildGeozenPalette(darkTheme: Boolean, accentColor: Color): GeozenPalette {
    val onAccent = if (accentColor.luminance() > 0.42f) Color(0xFF14110B) else Color.White
    return if (darkTheme) {
        GeozenPalette(
            dark = true,
            bg = Color(0xFF0A0E15),
            panel = Color(0xFF131A26),
            panelElevated = Color(0xFF1B2434),
            border = Color(0xFF283448),
            divider = Color(0xFF232E40),
            text = Color(0xFFF4F6FA),
            muted = Color(0xFF9AA6BA),
            accent = accentColor,
            onAccent = onAccent,
            success = Color(0xFF4AD991),
            successContainer = Color(0xFF122C22),
            warning = Color(0xFFFFC15E),
            warningContainer = Color(0xFF2E2414),
            danger = Color(0xFFFF6B73),
            dangerContainer = Color(0xFF31171B)
        )
    } else {
        GeozenPalette(
            dark = false,
            bg = Color(0xFFF2F5FA),
            panel = Color(0xFFFFFFFF),
            panelElevated = Color(0xFFE9EEF6),
            border = Color(0xFFD5DCE8),
            divider = Color(0xFFDFE5EF),
            text = Color(0xFF141D2B),
            muted = Color(0xFF566478),
            accent = accentColor,
            onAccent = onAccent,
            success = Color(0xFF128050),
            successContainer = Color(0xFFE1F5EC),
            warning = Color(0xFF9A6100),
            warningContainer = Color(0xFFFFF3DC),
            danger = Color(0xFFC52F3A),
            dangerContainer = Color(0xFFFCE8EA)
        )
    }
}

val LocalGeozenPalette = staticCompositionLocalOf {
    buildGeozenPalette(darkTheme = true, accentColor = Color(0xFFE0B15A))
}

@Composable
fun GeozenTheme(
    darkTheme: Boolean,
    accentColor: Color,
    content: @Composable () -> Unit
) {
    val palette = buildGeozenPalette(darkTheme, accentColor)
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.accent.copy(alpha = 0.18f),
            onPrimaryContainer = palette.accent,
            secondary = palette.accent,
            onSecondary = palette.onAccent,
            secondaryContainer = palette.panelElevated,
            onSecondaryContainer = palette.text,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.panel,
            onSurface = palette.text,
            surfaceVariant = palette.panelElevated,
            onSurfaceVariant = palette.muted,
            surfaceContainerLowest = palette.bg,
            surfaceContainerLow = palette.panel,
            surfaceContainer = palette.panel,
            surfaceContainerHigh = palette.panelElevated,
            surfaceContainerHighest = palette.panelElevated,
            outline = palette.border,
            outlineVariant = palette.divider,
            error = palette.danger,
            onError = Color.White,
            errorContainer = palette.dangerContainer,
            onErrorContainer = palette.danger
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.accent.copy(alpha = 0.16f),
            onPrimaryContainer = palette.text,
            secondary = palette.accent,
            onSecondary = palette.onAccent,
            secondaryContainer = palette.panelElevated,
            onSecondaryContainer = palette.text,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.panel,
            onSurface = palette.text,
            surfaceVariant = palette.panelElevated,
            onSurfaceVariant = palette.muted,
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = palette.panel,
            surfaceContainer = palette.panel,
            surfaceContainerHigh = palette.panelElevated,
            surfaceContainerHighest = palette.panelElevated,
            outline = palette.border,
            outlineVariant = palette.divider,
            error = palette.danger,
            onError = Color.White,
            errorContainer = palette.dangerContainer,
            onErrorContainer = palette.danger
        )
    }

    CompositionLocalProvider(LocalGeozenPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = GeozenTypography,
            shapes = GeozenShapes,
            content = content
        )
    }
}
