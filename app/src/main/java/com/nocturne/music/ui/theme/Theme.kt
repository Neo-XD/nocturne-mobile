package com.nocturne.music.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nocturne.music.R
import com.nocturne.music.data.settings.AppColorScheme
import com.nocturne.music.data.settings.AppFont
import com.nocturne.music.data.settings.UiStyle

val LocalUiStyle = compositionLocalOf { UiStyle.DEFAULT }
val LocalCornerRadiusDp = compositionLocalOf { 5f }

object NocturneUiTokens {
    val Black = Color(0xFF070707)
    val BlackFg = Color(0xFF171717)
    val White = Color(0xFFF8F8F8)
    val BorderDark = Color(0xFF2B2B2B)
    val BorderLight = Color(0xFFCFCFCF)
    const val DEFAULT_RADIUS_DP = 5f
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val BricolageGrotesque = FontFamily(
    Font(
        resId = R.font.bricolage_grotesque,
        weight = FontWeight.W400,
        variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(
            androidx.compose.ui.text.font.FontVariation.weight(400),
        ),
    ),
    Font(
        resId = R.font.bricolage_grotesque,
        weight = FontWeight.W500,
        variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(
            androidx.compose.ui.text.font.FontVariation.weight(500),
        ),
    ),
    Font(
        resId = R.font.bricolage_grotesque,
        weight = FontWeight.W600,
        variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(
            androidx.compose.ui.text.font.FontVariation.weight(600),
        ),
    ),
    Font(
        resId = R.font.bricolage_grotesque,
        weight = FontWeight.W700,
        variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(
            androidx.compose.ui.text.font.FontVariation.weight(700),
        ),
    ),
    Font(
        resId = R.font.bricolage_grotesque,
        weight = FontWeight.W800,
        variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(
            androidx.compose.ui.text.font.FontVariation.weight(800),
        ),
    ),
)

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val InterFont = FontFamily(
    Font(
        resId = R.font.inter,
        weight = FontWeight.W400,
        variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(
            androidx.compose.ui.text.font.FontVariation.weight(400),
        ),
    ),
    Font(
        resId = R.font.inter,
        weight = FontWeight.W500,
        variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(
            androidx.compose.ui.text.font.FontVariation.weight(500),
        ),
    ),
    Font(
        resId = R.font.inter,
        weight = FontWeight.W600,
        variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(
            androidx.compose.ui.text.font.FontVariation.weight(600),
        ),
    ),
    Font(
        resId = R.font.inter,
        weight = FontWeight.W700,
        variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(
            androidx.compose.ui.text.font.FontVariation.weight(700),
        ),
    ),
)

private val NocturneDarkColors = darkColorScheme(
    primary = NocturneUiTokens.White,
    onPrimary = NocturneUiTokens.Black,
    primaryContainer = Color(0xFF262626),
    onPrimaryContainer = NocturneUiTokens.White,
    secondary = Color(0xFFD4D4D4),
    onSecondary = NocturneUiTokens.Black,
    secondaryContainer = Color(0xFF1F1F1F),
    onSecondaryContainer = NocturneUiTokens.White,
    background = NocturneUiTokens.Black,
    onBackground = NocturneUiTokens.White,
    surface = Color(0xFF0F0F0F),
    onSurface = NocturneUiTokens.White,
    surfaceVariant = NocturneUiTokens.BlackFg,
    onSurfaceVariant = Color(0xFF9A9A9A),
    surfaceContainerLow = Color(0xFF101010),
    surfaceContainer = Color(0xFF141414),
    surfaceContainerHigh = NocturneUiTokens.BlackFg,
    surfaceContainerHighest = Color(0xFF232323),
    outline = NocturneUiTokens.BorderDark,
)

private val NocturneLightColors = lightColorScheme(
    primary = NocturneUiTokens.Black,
    onPrimary = NocturneUiTokens.White,
    primaryContainer = Color(0xFFE2E2E2),
    onPrimaryContainer = NocturneUiTokens.Black,
    secondary = Color(0xFF2E2E2E),
    onSecondary = NocturneUiTokens.White,
    secondaryContainer = Color(0xFFE5E5E5),
    onSecondaryContainer = NocturneUiTokens.Black,
    background = NocturneUiTokens.White,
    onBackground = NocturneUiTokens.Black,
    surface = Color(0xFFF2F2F2),
    onSurface = NocturneUiTokens.Black,
    surfaceVariant = Color(0xFFEAEAEA),
    onSurfaceVariant = Color(0xFF5C5C5C),
    surfaceContainerLow = Color(0xFFF4F4F4),
    surfaceContainer = Color(0xFFEEEEEE),
    surfaceContainerHigh = Color(0xFFE6E6E6),
    surfaceContainerHighest = Color(0xFFDEDEDE),
    outline = NocturneUiTokens.BorderLight,
)

private val NocturneTypography = Typography(
    displayLarge = TextStyle(fontFamily = BricolageGrotesque, fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.6).sp),
    headlineLarge = TextStyle(fontFamily = BricolageGrotesque, fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = BricolageGrotesque, fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontFamily = BricolageGrotesque, fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.25).sp),
    titleMedium = TextStyle(fontFamily = BricolageGrotesque, fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = (-0.1).sp),
    bodyLarge = TextStyle(fontFamily = BricolageGrotesque, fontWeight = FontWeight.W500, fontSize = 15.5.sp),
    bodyMedium = TextStyle(fontFamily = BricolageGrotesque, fontWeight = FontWeight.W400, fontSize = 14.sp),
    bodySmall = TextStyle(fontFamily = InterFont, fontWeight = FontWeight.W400, fontSize = 12.sp),
    labelLarge = TextStyle(fontFamily = BricolageGrotesque, fontWeight = FontWeight.W700, fontSize = 13.5.sp),
    labelMedium = TextStyle(fontFamily = InterFont, fontWeight = FontWeight.W600, fontSize = 11.5.sp, letterSpacing = 0.2.sp),
    labelSmall = TextStyle(fontFamily = InterFont, fontWeight = FontWeight.W600, fontSize = 10.5.sp, letterSpacing = 0.35.sp),
)

private fun shapesForRadius(radiusDp: Float): Shapes {
    val r = radiusDp.coerceIn(0f, 28f).dp
    val shape = RoundedCornerShape(r)
    return Shapes(
        extraSmall = shape,
        small = shape,
        medium = shape,
        large = shape,
        extraLarge = shape,
    )
}

// Apple Music's signature red. No longer the primary accent, but kept for the
// spots (Replay's rank badge) that want that specific red regardless of theme.
val AccentRed = Color(0xFFFA2D48)

private val DarkColors = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color(0xFF0D0D0F),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1C1C1E),
    onSurfaceVariant = Color(0xFF8E8E93),
    outline = Color(0xFF2C2C2E),
)

private val LightColors = lightColorScheme(
    primary = Color.Black,
    onPrimary = Color.White,
    background = Color.White,
    onBackground = Color.Black,
    surface = Color(0xFFF7F7F9),
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFF2F2F7),
    onSurfaceVariant = Color(0xFF6E6E73),
    outline = Color(0xFFE5E5EA),
)

/**
 * SF Pro Display, the face Apple Music itself is set in, drawn one weight
 * lighter than it is asked for.
 *
 * Measured against Apple Music's own screens, every weight here came out a
 * cut heavier than the same text there: its titles are Semibold where these
 * asked for Bold, its metadata Medium where these asked for Semibold. The
 * shift is made once, in the family, so it reaches the type scale and every
 * weight set in place alike and keeps the steps between them: Heavy draws
 * Bold, Bold draws Semibold, Semibold draws Medium, Medium draws Regular.
 * Regular stays Regular — no lighter cut is bundled, and Apple's body text is
 * Regular too. A FontWeight in this app therefore names the step it sits at in
 * the scale, not the cut it draws.
 *
 * Compose synthesises nothing, so a weight outside these falls back to the
 * nearest one listed.
 */
val SFProDisplay = FontFamily(
    Font(R.font.sf_pro_display_regular, FontWeight.W400),
    Font(R.font.sf_pro_display_regular, FontWeight.W500),
    Font(R.font.sf_pro_display_medium, FontWeight.W600),
    Font(R.font.sf_pro_display_semibold, FontWeight.W700),
    Font(R.font.sf_pro_display_bold, FontWeight.W800),
)

/*
 * Letter spacing measured off Apple Music's own screens: the spacing the
 * bundled Display cut needs, at the weight it draws, to set a line to the
 * width Apple sets it. Apple sets text under 20pt in SF Pro Text, which is
 * spaced looser than Display, so the small sizes open up — about +0.25 to
 * +0.4 at 12 to 14 — and the spacing closes as the size grows, to just under
 * nothing for semibold titles at 18 to 24. The large titles had nothing to
 * measure against and follow the same trend.
 */
private val BitChordTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.25).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = 0.05.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp, letterSpacing = 0.2.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp, letterSpacing = 0.3.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp, letterSpacing = 0.25.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp, letterSpacing = 0.3.sp),
).withFamily(SFProDisplay)

/**
 * SF Pro Display as the app first shipped it, before [SFProDisplay] moved every
 * weight a cut lighter: each weight draws its own cut, Heavy included. Kept for
 * [AppFont.LEGACY].
 */
val SFProDisplayLegacy = FontFamily(
    Font(R.font.sf_pro_display_regular, FontWeight.W400),
    Font(R.font.sf_pro_display_medium, FontWeight.W500),
    Font(R.font.sf_pro_display_semibold, FontWeight.W600),
    Font(R.font.sf_pro_display_bold, FontWeight.W700),
    Font(R.font.sf_pro_display_heavy, FontWeight.W800),
)

// Heavy, tight typography — the original scale [AppFont.LEGACY] restores.
private val LegacyTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.7).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = (-0.2).sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp),
).withFamily(SFProDisplayLegacy)

/** Applies [family] to every style in the scale, so nothing is left on Roboto. */
private fun Typography.withFamily(family: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

private val M3EDarkColors = darkColorScheme(
    primary = Color(0xFFD0BCFF),
    onPrimary = Color(0xFF381E72),
    primaryContainer = Color(0xFF4F378B),
    onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFFCCC2DC),
    onSecondary = Color(0xFF332D41),
    secondaryContainer = Color(0xFF4A4458),
    onSecondaryContainer = Color(0xFFE8DEF8),
    tertiary = Color(0xFFEFB8C8),
    onTertiary = Color(0xFF492532),
    background = Color(0xFF100E14),
    onBackground = Color(0xFFE6E0E9),
    surface = Color(0xFF141218),
    onSurface = Color(0xFFE6E0E9),
    surfaceVariant = Color(0xFF24212B),
    onSurfaceVariant = Color(0xFFCAC4D0),
    surfaceContainerLow = Color(0xFF1D1B20),
    surfaceContainer = Color(0xFF211F26),
    surfaceContainerHigh = Color(0xFF2B2930),
    surfaceContainerHighest = Color(0xFF36343B),
    outline = Color(0xFF49454F),
)

private val M3ELightColors = lightColorScheme(
    primary = Color(0xFF6750A4),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEADDFF),
    onPrimaryContainer = Color(0xFF21005D),
    secondary = Color(0xFF625B71),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8DEF8),
    onSecondaryContainer = Color(0xFF1D192B),
    tertiary = Color(0xFF7D5260),
    onTertiary = Color.White,
    background = Color(0xFFFEF7FF),
    onBackground = Color(0xFF1D1B20),
    surface = Color(0xFFFEF7FF),
    onSurface = Color(0xFF1D1B20),
    surfaceVariant = Color(0xFFE7E0EC),
    onSurfaceVariant = Color(0xFF49454F),
    surfaceContainerLow = Color(0xFFF7F2FA),
    surfaceContainer = Color(0xFFF3EDF7),
    surfaceContainerHigh = Color(0xFFECE6F0),
    surfaceContainerHighest = Color(0xFFE6E0E9),
    outline = Color(0xFF79747E),
)

private val M3EShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private val M3ETypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 36.sp, letterSpacing = (-0.6).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 32.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 24.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 21.sp, letterSpacing = (-0.1).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp, letterSpacing = 0.25.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp, letterSpacing = 0.25.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 14.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp, letterSpacing = 0.4.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp, letterSpacing = 0.4.sp),
).withFamily(SFProDisplay)

private val AmoledDarkColors = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF1F1F24),
    onPrimaryContainer = Color.White,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color(0xFF060608),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF141418),
    onSurfaceVariant = Color(0xFF9A9AA2),
    surfaceContainerLow = Color(0xFF08080A),
    surfaceContainer = Color(0xFF0E0E11),
    surfaceContainerHigh = Color(0xFF16161B),
    surfaceContainerHighest = Color(0xFF1E1E24),
    outline = Color(0xFF242429),
)

private val CatppuccinDarkColors = darkColorScheme(
    primary = Color(0xFFCBA6F7),
    onPrimary = Color(0xFF11111B),
    primaryContainer = Color(0xFF312446),
    onPrimaryContainer = Color(0xFFEBD9FF),
    secondary = Color(0xFFF5C2E7),
    onSecondary = Color(0xFF11111B),
    background = Color(0xFF1E1E2E),
    onBackground = Color(0xFFCDD6F4),
    surface = Color(0xFF181825),
    onSurface = Color(0xFFCDD6F4),
    surfaceVariant = Color(0xFF313244),
    onSurfaceVariant = Color(0xFFA6ADC8),
    surfaceContainerLow = Color(0xFF1B1B29),
    surfaceContainer = Color(0xFF232334),
    surfaceContainerHigh = Color(0xFF2B2C3E),
    surfaceContainerHighest = Color(0xFF35364A),
    outline = Color(0xFF45475A),
)

private val CatppuccinLightColors = lightColorScheme(
    primary = Color(0xFF8839EF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE7D8FB),
    onPrimaryContainer = Color(0xFF3B1278),
    secondary = Color(0xFFEA76CB),
    onSecondary = Color.White,
    background = Color(0xFFEFF1F5),
    onBackground = Color(0xFF4C4F69),
    surface = Color(0xFFE6E9EF),
    onSurface = Color(0xFF4C4F69),
    surfaceVariant = Color(0xFFCCD0DA),
    onSurfaceVariant = Color(0xFF6C6F85),
    surfaceContainerLow = Color(0xFFE9ECF2),
    surfaceContainer = Color(0xFFE1E5ED),
    surfaceContainerHigh = Color(0xFFD7DCE6),
    surfaceContainerHighest = Color(0xFFCCD0DA),
    outline = Color(0xFFBCC0CC),
)

private val TokyoNightDarkColors = darkColorScheme(
    primary = Color(0xFF7AA2F7),
    onPrimary = Color(0xFF15161E),
    primaryContainer = Color(0xFF253252),
    onPrimaryContainer = Color(0xFFD6E2FF),
    secondary = Color(0xFFBB9AF7),
    onSecondary = Color(0xFF15161E),
    background = Color(0xFF1A1B26),
    onBackground = Color(0xFFC0CAF5),
    surface = Color(0xFF16161E),
    onSurface = Color(0xFFC0CAF5),
    surfaceVariant = Color(0xFF24283B),
    onSurfaceVariant = Color(0xFF9AA5CE),
    surfaceContainerLow = Color(0xFF191B24),
    surfaceContainer = Color(0xFF1F2230),
    surfaceContainerHigh = Color(0xFF262A3C),
    surfaceContainerHighest = Color(0xFF2F344A),
    outline = Color(0xFF414868),
)

private val TokyoNightLightColors = lightColorScheme(
    primary = Color(0xFF2E7DE9),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E4FA),
    onPrimaryContainer = Color(0xFF133A73),
    secondary = Color(0xFF7847BD),
    onSecondary = Color.White,
    background = Color(0xFFE1E2E7),
    onBackground = Color(0xFF3760BF),
    surface = Color(0xFFD5D6DB),
    onSurface = Color(0xFF343B58),
    surfaceVariant = Color(0xFFC4C8DA),
    onSurfaceVariant = Color(0xFF6172B0),
    surfaceContainerLow = Color(0xFFDADBE2),
    surfaceContainer = Color(0xFFD1D3DC),
    surfaceContainerHigh = Color(0xFFC8CBD6),
    surfaceContainerHighest = Color(0xFFBEC2D1),
    outline = Color(0xFFA8AECB),
)

private val GlassyDarkColors = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF082F49),
    primaryContainer = Color(0xFF0E3A5C),
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = Color(0xFF818CF8),
    onSecondary = Color(0xFF1E1B4B),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF111827),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLow = Color(0xFF0F172A),
    surfaceContainer = Color(0xFF152035),
    surfaceContainerHigh = Color(0xFF1C2A44),
    surfaceContainerHighest = Color(0xFF253554),
    outline = Color(0xFF334155),
)

private val GlassyLightColors = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFBAE6FD),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = Color(0xFF4F46E5),
    onSecondary = Color.White,
    background = Color(0xFFF0F9FF),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFE0F2FE),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFBAE6FD),
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLow = Color(0xFFE7F5FE),
    surfaceContainer = Color(0xFFDCF0FD),
    surfaceContainerHigh = Color(0xFFCDE9FC),
    surfaceContainerHighest = Color(0xFFBAE2FB),
    outline = Color(0xFF7DD3FC),
)

private val CaffeineDarkColors = darkColorScheme(
    primary = Color(0xFFE5A96D),
    onPrimary = Color(0xFF1C1410),
    primaryContainer = Color(0xFF3F2B1D),
    onPrimaryContainer = Color(0xFFFDE6C4),
    secondary = Color(0xFFD97706),
    onSecondary = Color(0xFF1C1410),
    background = Color(0xFF161210),
    onBackground = Color(0xFFFEF3C7),
    surface = Color(0xFF1C1714),
    onSurface = Color(0xFFFEF3C7),
    surfaceVariant = Color(0xFF29211C),
    onSurfaceVariant = Color(0xFFA89382),
    surfaceContainerLow = Color(0xFF1B1613),
    surfaceContainer = Color(0xFF231C18),
    surfaceContainerHigh = Color(0xFF2C231E),
    surfaceContainerHighest = Color(0xFF362B24),
    outline = Color(0xFF3E3129),
)

private val CaffeineLightColors = lightColorScheme(
    primary = Color(0xFF9A5B25),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF5DEC4),
    onPrimaryContainer = Color(0xFF45230A),
    secondary = Color(0xFFB45309),
    onSecondary = Color.White,
    background = Color(0xFFFBF7F4),
    onBackground = Color(0xFF2C1E16),
    surface = Color(0xFFF2EAE4),
    onSurface = Color(0xFF2C1E16),
    surfaceVariant = Color(0xFFE6D8CE),
    onSurfaceVariant = Color(0xFF6B5446),
    surfaceContainerLow = Color(0xFFF5EFEA),
    surfaceContainer = Color(0xFFEEE4DC),
    surfaceContainerHigh = Color(0xFFE7D9CE),
    surfaceContainerHighest = Color(0xFFDFCEC0),
    outline = Color(0xFFD4C1B3),
)

private val NeonDarkColors = darkColorScheme(
    primary = Color(0xFFF43F8E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF4A1430),
    onPrimaryContainer = Color(0xFFFFD6E8),
    secondary = Color(0xFFA855F7),
    onSecondary = Color.White,
    background = Color(0xFF0E0A14),
    onBackground = Color(0xFFFDF2F8),
    surface = Color(0xFF16101F),
    onSurface = Color(0xFFFDF2F8),
    surfaceVariant = Color(0xFF241A33),
    onSurfaceVariant = Color(0xFFC4A7D6),
    surfaceContainerLow = Color(0xFF140E1C),
    surfaceContainer = Color(0xFF1B1326),
    surfaceContainerHigh = Color(0xFF231932),
    surfaceContainerHighest = Color(0xFF2D2040),
    outline = Color(0xFF3B2A52),
)

private val NeonLightColors = lightColorScheme(
    primary = Color(0xFFDB2777),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFBCFE8),
    onPrimaryContainer = Color(0xFF5A0A2F),
    secondary = Color(0xFF9333EA),
    onSecondary = Color.White,
    background = Color(0xFFFFF5FA),
    onBackground = Color(0xFF2A0F24),
    surface = Color(0xFFFCE7F3),
    onSurface = Color(0xFF2A0F24),
    surfaceVariant = Color(0xFFFBCFE8),
    onSurfaceVariant = Color(0xFF831843),
    surfaceContainerLow = Color(0xFFFEEEF7),
    surfaceContainer = Color(0xFFFCE2F1),
    surfaceContainerHigh = Color(0xFFFAD5EB),
    surfaceContainerHighest = Color(0xFFF8C6E4),
    outline = Color(0xFFF9A8D4),
)

private val BreezeDarkColors = darkColorScheme(
    primary = Color(0xFF34D399),
    onPrimary = Color(0xFF042F2E),
    primaryContainer = Color(0xFF0E3E31),
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = Color(0xFF2DD4BF),
    onSecondary = Color(0xFF042F2E),
    background = Color(0xFF0A1310),
    onBackground = Color(0xFFECFDF5),
    surface = Color(0xFF101D18),
    onSurface = Color(0xFFECFDF5),
    surfaceVariant = Color(0xFF1A2E26),
    onSurfaceVariant = Color(0xFF86B8A3),
    surfaceContainerLow = Color(0xFF0E1A16),
    surfaceContainer = Color(0xFF14241E),
    surfaceContainerHigh = Color(0xFF1B3028),
    surfaceContainerHighest = Color(0xFF233D33),
    outline = Color(0xFF28473B),
)

private val BreezeLightColors = lightColorScheme(
    primary = Color(0xFF059669),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFA7F3D0),
    onPrimaryContainer = Color(0xFF064E3B),
    secondary = Color(0xFF0D9488),
    onSecondary = Color.White,
    background = Color(0xFFF0FDF4),
    onBackground = Color(0xFF064E3B),
    surface = Color(0xFFDCFCE7),
    onSurface = Color(0xFF064E3B),
    surfaceVariant = Color(0xFFBBF7D0),
    onSurfaceVariant = Color(0xFF047857),
    surfaceContainerLow = Color(0xFFE7FCEF),
    surfaceContainer = Color(0xFFDAFBE6),
    surfaceContainerHigh = Color(0xFFCAF8DB),
    surfaceContainerHighest = Color(0xFFB7F4CE),
    outline = Color(0xFF86EFAC),
)

@Composable
fun NocturneTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    font: AppFont = AppFont.DEFAULT,
    uiStyle: UiStyle = UiStyle.DEFAULT,
    colorScheme: AppColorScheme = AppColorScheme.MONOCHROME,
    accentColorHex: Long? = null,
    cornerRadiusDp: Float = NocturneUiTokens.DEFAULT_RADIUS_DP,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val baseColors = when (colorScheme) {
        AppColorScheme.MONOCHROME -> when (uiStyle) {
            UiStyle.M3E -> when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                    if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                }
                darkTheme -> M3EDarkColors
                else -> M3ELightColors
            }
            UiStyle.NOCTURNE -> if (darkTheme) NocturneDarkColors else NocturneLightColors
            UiStyle.DEFAULT -> if (darkTheme) DarkColors else LightColors
        }
        AppColorScheme.AMOLED -> if (darkTheme) AmoledDarkColors else LightColors
        AppColorScheme.CATPPUCCIN -> if (darkTheme) CatppuccinDarkColors else CatppuccinLightColors
        AppColorScheme.TOKYONIGHT -> if (darkTheme) TokyoNightDarkColors else TokyoNightLightColors
        AppColorScheme.GLASSY -> if (darkTheme) GlassyDarkColors else GlassyLightColors
        AppColorScheme.NATIVE -> when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }
            darkTheme -> M3EDarkColors
            else -> M3ELightColors
        }
        AppColorScheme.CAFFEINE -> if (darkTheme) CaffeineDarkColors else CaffeineLightColors
        AppColorScheme.NEON -> if (darkTheme) NeonDarkColors else NeonLightColors
        AppColorScheme.BREEZE -> if (darkTheme) BreezeDarkColors else BreezeLightColors
    }
    val resolvedColors = if (accentColorHex != null) {
        val isMono = accentColorHex == com.nocturne.music.data.settings.AppSettings.ACCENT_MONOCHROME
        val accent = if (isMono) {
            if (darkTheme) Color(0xFFF8F8F8) else Color(0xFF070707)
        } else {
            Color(accentColorHex)
        }
        val onAccent = if (accent.luminance() > 0.52f) Color(0xFF070707) else Color(0xFFF8F8F8)
        // Neutral base surfaces ensure picking Monochrome removes any residual theme tint behind boxes,
        // while colored accents softly tint containers, surfaces, and borders to match.
        val tintStrength = if (isMono) 0f else if (darkTheme) 0.10f else 0.08f
        val bgBase = if (darkTheme) Color(0xFF070707) else Color(0xFFF8F8F8)
        val surfBase = if (darkTheme) Color(0xFF0F0F0F) else Color(0xFFF2F2F2)
        val surfVarBase = if (darkTheme) Color(0xFF171717) else Color(0xFFEAEAEA)
        val cLowBase = if (darkTheme) Color(0xFF101010) else Color(0xFFF4F4F4)
        val cBase = if (darkTheme) Color(0xFF141414) else Color(0xFFEEEEEE)
        val cHighBase = if (darkTheme) Color(0xFF1B1B1B) else Color(0xFFE6E6E6)
        val cHighestBase = if (darkTheme) Color(0xFF232323) else Color(0xFFDEDEDE)
        val outlineBase = if (darkTheme) Color(0xFF2B2B2B) else Color(0xFFD4D4D4)
        baseColors.copy(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = if (isMono) {
                if (darkTheme) Color(0xFF262626) else Color(0xFFE2E2E2)
            } else {
                accent.copy(alpha = if (darkTheme) 0.24f else 0.16f)
            },
            onPrimaryContainer = accent,
            secondary = if (isMono) {
                if (darkTheme) Color(0xFFD4D4D4) else Color(0xFF2E2E2E)
            } else {
                accent
            },
            secondaryContainer = if (isMono) {
                if (darkTheme) Color(0xFF1F1F1F) else Color(0xFFE5E5E5)
            } else {
                lerp(surfVarBase, accent, if (darkTheme) 0.20f else 0.14f)
            },
            onSecondaryContainer = if (darkTheme) Color(0xFFF8F8F8) else Color(0xFF070707),
            background = lerp(bgBase, accent, tintStrength * 0.45f),
            surface = lerp(surfBase, accent, tintStrength * 0.65f),
            surfaceVariant = lerp(surfVarBase, accent, tintStrength),
            surfaceContainerLow = lerp(cLowBase, accent, tintStrength * 0.5f),
            surfaceContainer = lerp(cBase, accent, tintStrength * 0.7f),
            surfaceContainerHigh = lerp(cHighBase, accent, tintStrength * 0.9f),
            surfaceContainerHighest = lerp(cHighestBase, accent, tintStrength * 1.1f),
            outline = lerp(outlineBase, accent, tintStrength * 0.85f),
        )
    } else {
        baseColors
    }
    val typography = when {
        uiStyle == UiStyle.NOCTURNE -> NocturneTypography
        uiStyle == UiStyle.M3E -> M3ETypography
        font == AppFont.LEGACY -> LegacyTypography
        else -> BitChordTypography
    }
    val shapes = when {
        uiStyle == UiStyle.NOCTURNE -> shapesForRadius(cornerRadiusDp)
        uiStyle == UiStyle.M3E -> M3EShapes
        else -> shapesForRadius(cornerRadiusDp)
    }
    CompositionLocalProvider(
        LocalUiStyle provides uiStyle,
        LocalCornerRadiusDp provides cornerRadiusDp,
    ) {
        MaterialTheme(
            colorScheme = resolvedColors,
            typography = typography,
            shapes = shapes,
            content = content,
        )
    }
}

/**
 * Draws the status and navigation bar glyphs dark or light.
 *
 * `enableEdgeToEdge()` decides this from the *system* dark-mode setting, which
 * is the wrong input the moment the in-app theme disagrees with it: Light theme
 * on a phone in dark mode left white icons on a white bar, invisible. The bars
 * have to follow the content the app is actually painting. The player supplies
 * its own stable light-icon value and paints contrast behind it; every other
 * surface follows the theme. Hence a parameter rather than reading it here.
 */
@Composable
fun SystemBarIcons(dark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = findWindow(view) ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = dark
            isAppearanceLightNavigationBars = dark
        }
    }
}

