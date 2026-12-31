package com.opencardiag.ui.theme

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
import androidx.compose.ui.unit.em

/*
 * "Firouzeh & Saffron": Persian turquoise as the primary color, saffron as the accent, on ink surfaces with a
 * faint teal cast. Every text/background pair below meets WCAG AA (4.5:1) in its scheme.
 */

internal val LightColors =
    lightColorScheme(
        primary = Color(0xFF006A60),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF9CF2E6),
        onPrimaryContainer = Color(0xFF00201C),
        inversePrimary = Color(0xFF80D5C9),
        secondary = Color(0xFF4A635F),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFCDE8E2),
        onSecondaryContainer = Color(0xFF06201C),
        tertiary = Color(0xFF845400),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFDDB6),
        onTertiaryContainer = Color(0xFF2A1800),
        background = Color(0xFFF4FBF9),
        onBackground = Color(0xFF161D1C),
        surface = Color(0xFFF4FBF9),
        onSurface = Color(0xFF161D1C),
        surfaceVariant = Color(0xFFDAE5E1),
        onSurfaceVariant = Color(0xFF3F4947),
        surfaceTint = Color(0xFF006A60),
        inverseSurface = Color(0xFF2B3231),
        inverseOnSurface = Color(0xFFECF2F0),
        surfaceBright = Color(0xFFF4FBF9),
        surfaceDim = Color(0xFFD5DBD9),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFEEF5F3),
        surfaceContainer = Color(0xFFE8EFED),
        surfaceContainerHigh = Color(0xFFE3EAE8),
        surfaceContainerHighest = Color(0xFFDDE4E2),
        outline = Color(0xFF6F7977),
        outlineVariant = Color(0xFFBEC9C6),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        scrim = Color(0xFF000000),
    )

/** Night driving: deep ink, glowing turquoise values, no large bright surfaces. */
internal val DarkColors =
    darkColorScheme(
        primary = Color(0xFF4FD8CB),
        onPrimary = Color(0xFF003731),
        primaryContainer = Color(0xFF005048),
        onPrimaryContainer = Color(0xFF9CF2E6),
        inversePrimary = Color(0xFF006A60),
        secondary = Color(0xFFB1CCC7),
        onSecondary = Color(0xFF1C3531),
        secondaryContainer = Color(0xFF334B47),
        onSecondaryContainer = Color(0xFFCDE8E2),
        tertiary = Color(0xFFFFB95C),
        onTertiary = Color(0xFF462A00),
        tertiaryContainer = Color(0xFF643F00),
        onTertiaryContainer = Color(0xFFFFDDB6),
        background = Color(0xFF0B1215),
        onBackground = Color(0xFFDEE4E2),
        surface = Color(0xFF0B1215),
        onSurface = Color(0xFFDEE4E2),
        surfaceVariant = Color(0xFF3F4947),
        onSurfaceVariant = Color(0xFFBEC9C6),
        surfaceTint = Color(0xFF4FD8CB),
        inverseSurface = Color(0xFFDEE4E2),
        inverseOnSurface = Color(0xFF2B3231),
        surfaceBright = Color(0xFF30393C),
        surfaceDim = Color(0xFF0B1215),
        surfaceContainerLowest = Color(0xFF060C0F),
        surfaceContainerLow = Color(0xFF121A1E),
        surfaceContainer = Color(0xFF162024),
        surfaceContainerHigh = Color(0xFF1D282C),
        surfaceContainerHighest = Color(0xFF263236),
        outline = Color(0xFF889390),
        outlineVariant = Color(0xFF3F4947),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        scrim = Color(0xFF000000),
    )

/** Status colors that Material 3 has no role for. Always pair them with an icon and text, never color alone. */
@Immutable
data class StatusColors(
    val okContainer: Color,
    val onOkContainer: Color,
)

private val LightStatus = StatusColors(okContainer = Color(0xFFC6EFC9), onOkContainer = Color(0xFF002107))
private val DarkStatus = StatusColors(okContainer = Color(0xFF1E5128), onOkContainer = Color(0xFFC6EFC9))

val LocalStatusColors = staticCompositionLocalOf { LightStatus }

/** Brand logos keep their own colors, so they always sit on white, in the dark theme too. */
val LogoBackground = Color(0xFFFFFFFF)

/**
 * The colors of a car's warning lights. They sit on [cluster], dark like an instrument cluster in both themes, where
 * each has a contrast above 6:1. Always name the color in words too.
 */
object LampColors {
    val cluster = Color(0xFF11181B)
    val red = Color(0xFFFF6B5E)
    val amber = Color(0xFFFFB938)
    val green = Color(0xFF55D37A)
    val blue = Color(0xFF7DB2FF)

    /** For a light whose color no source names. */
    val unknown = Color(0xFFDDE4E6)
}

/** Soft, generous corners: cards read as instrument panels rather than paper. */
private val OcdShapes =
    Shapes(
        extraSmall = RoundedCornerShape(6.dp),
        small = RoundedCornerShape(10.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(24.dp),
        extraLarge = RoundedCornerShape(32.dp),
    )

/** Persian script needs taller lines than the Latin defaults; titles get a little more weight. */
private val OcdTypography: Typography =
    Typography().run {
        fun TextStyle.persian(weight: FontWeight? = null) =
            copy(lineHeight = PERSIAN_LINE_HEIGHT.em, fontWeight = weight ?: fontWeight)
        copy(
            headlineLarge = headlineLarge.persian(FontWeight.Bold),
            headlineMedium = headlineMedium.persian(FontWeight.Bold),
            headlineSmall = headlineSmall.persian(FontWeight.SemiBold),
            titleLarge = titleLarge.persian(FontWeight.SemiBold),
            titleMedium = titleMedium.persian(FontWeight.SemiBold),
            titleSmall = titleSmall.persian(FontWeight.SemiBold),
            bodyLarge = bodyLarge.persian(),
            bodyMedium = bodyMedium.persian(),
            bodySmall = bodySmall.persian(),
            labelLarge = labelLarge.persian(FontWeight.Medium),
            labelMedium = labelMedium.persian(FontWeight.Medium),
            labelSmall = labelSmall.persian(FontWeight.Medium),
        )
    }

private const val PERSIAN_LINE_HEIGHT = 1.6f

/** 4 dp spacing grid. */
object Spacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val maxContentWidth = 640.dp
}

/** Tabular figures so live numbers don't jitter as digits change. */
val LiveValueStyle: TextStyle
    @Composable get() =
        MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Medium)

/** The one number a page is about. */
val HeroValueStyle: TextStyle
    @Composable get() =
        MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Medium)

@Composable
fun OcdTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    palette: Palette = Palette.FIROUZEH,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scheme =
        when {
            palette == Palette.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }

            else -> {
                paletteScheme(palette, darkTheme)
            }
        }
    // The layout direction follows the app language (Persian right-to-left, English left-to-right).
    CompositionLocalProvider(LocalStatusColors provides if (darkTheme) DarkStatus else LightStatus) {
        MaterialTheme(
            colorScheme = scheme,
            typography = OcdTypography,
            shapes = OcdShapes,
            content = content,
        )
    }
}
