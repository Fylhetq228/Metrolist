package com.metrolist.music.geras.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import com.metrolist.music.R

/** Theme presets from the "Appearance" screen; [COVER] follows the playing track's artwork. */
enum class GerasThemePreset(val hue: Float, val saturation: Float) {
    /** Geras 2.0 default: black, white and greys only. */
    MONO(0f, 0f),
    COVER(25f, 0.35f),
    NEUTRAL(30f, 0.04f),
    AMOLED(30f, 0.03f),
    SKY(212f, 0.45f),
    MINT(158f, 0.38f),
    VIOLET(266f, 0.42f),
    BLOSSOM(338f, 0.45f),
    SAND(36f, 0.40f),
    AQUA(186f, 0.42f),
}

private fun g(v: Int, a: Float = 1f) = Color(v, v, v, (a * 255).toInt())

/**
 * Silver controls on cool graphite surfaces. Pure black remains available for OLED.
 */
private fun monoScheme(dark: Boolean, amoled: Boolean): ColorScheme =
    if (dark) {
        darkColorScheme(
            primary = g(245), onPrimary = g(8), primaryContainer = g(44), onPrimaryContainer = g(245),
            inversePrimary = g(30), secondary = g(200), onSecondary = g(10), secondaryContainer = g(34),
            onSecondaryContainer = g(235), tertiary = g(220), onTertiary = g(10), tertiaryContainer = g(40),
            onTertiaryContainer = g(235), background = if (amoled) Color.Black else Color(0xFF06080D),
            onBackground = g(245), surface = if (amoled) Color.Black else Color(0xFF06080D),
            onSurface = g(245), surfaceVariant = Color(0xFF20252F), onSurfaceVariant = Color(0xFFBEC8D8), surfaceTint = g(245),
            inverseSurface = g(240), inverseOnSurface = g(12), outline = g(90), outlineVariant = g(40),
            scrim = Color.Black, surfaceBright = g(38), surfaceDim = Color.Black, surfaceContainerLowest = g(6),
            surfaceContainerLow = Color(0xFF0E121A), surfaceContainer = Color(0xFF111621),
            surfaceContainerHigh = Color(0xFF191F2B), surfaceContainerHighest = Color(0xFF2A303C),
            error = Color(0xFFFF6B6B), onError = g(10),
        )
    } else {
        lightColorScheme(
            primary = g(12), onPrimary = g(250), primaryContainer = g(222), onPrimaryContainer = g(12),
            inversePrimary = g(230), secondary = g(60), onSecondary = g(250), secondaryContainer = g(228),
            onSecondaryContainer = g(20), tertiary = g(40), onTertiary = g(250), tertiaryContainer = g(220),
            onTertiaryContainer = g(20), background = g(250), onBackground = g(12), surface = g(250),
            onSurface = g(12), surfaceVariant = g(232), onSurfaceVariant = g(96), surfaceTint = g(12),
            inverseSurface = g(24), inverseOnSurface = g(245), outline = g(160), outlineVariant = g(215),
            scrim = Color.Black, surfaceBright = Color.White, surfaceDim = g(226), surfaceContainerLowest = Color.White,
            surfaceContainerLow = g(244), surfaceContainer = g(238), surfaceContainerHigh = g(232), surfaceContainerHighest = g(224),
        )
    }

// Static instances cut from the variable fonts: variation axes on resource fonts are not
// applied reliably on every Android build, which made text fall back to the thin default.
object GerasFonts {
    private fun family(r400: Int, r500: Int, r600: Int, r700: Int, r800: Int) = FontFamily(
        Font(r400, FontWeight.Normal),
        Font(r500, FontWeight.Medium),
        Font(r600, FontWeight.SemiBold),
        Font(r700, FontWeight.Bold),
        Font(r800, FontWeight.ExtraBold),
    )

    val manrope = family(R.font.geras_manrope_400, R.font.geras_manrope_500, R.font.geras_manrope_600, R.font.geras_manrope_700, R.font.geras_manrope_800)
    val onest = family(R.font.geras_onest_400, R.font.geras_onest_500, R.font.geras_onest_600, R.font.geras_onest_700, R.font.geras_onest_800)
    val inter = family(R.font.geras_inter_400, R.font.geras_inter_500, R.font.geras_inter_600, R.font.geras_inter_700, R.font.geras_inter_800)
    val interTight = FontFamily(
        Font(R.font.geras_intertight_400, FontWeight.Normal),
        Font(R.font.geras_intertight_500, FontWeight.Medium),
        Font(R.font.geras_intertight_600, FontWeight.SemiBold),
        Font(R.font.geras_intertight_700, FontWeight.Bold),
        Font(R.font.geras_intertight_800, FontWeight.ExtraBold),
        Font(R.font.geras_intertight_900, FontWeight.Black),
    )
    val montserrat = family(R.font.geras_montserrat_400, R.font.geras_montserrat_500, R.font.geras_montserrat_600, R.font.geras_montserrat_700, R.font.geras_montserrat_800)

    /** Default text font; kept for code that needs a family outside the theme. */
    val text = interTight
    /** Headlines: the same Inter Tight, heavy (Geras 2.0 dropped the wide Unbounded). */
    val display = FontFamily(
        Font(R.font.geras_intertight_800, FontWeight.Bold),
        Font(R.font.geras_intertight_900, FontWeight.Black),
    )

    /** Ids stored in GerasFontKey, in the order shown on the Appearance screen. */
    val choices: List<Pair<String, FontFamily>> = listOf(
        "INTER_TIGHT" to interTight,
        "MANROPE" to manrope,
        "ONEST" to onest,
        "INTER" to inter,
        "MONTSERRAT" to montserrat,
        "SYSTEM" to FontFamily.Default,
    )

    fun byId(id: String): FontFamily = choices.firstOrNull { it.first == id }?.second ?: interTight
}

private fun hsl(h: Float, s: Float, l: Float): Color =
    Color(ColorUtils.HSLToColor(floatArrayOf(((h % 360f) + 360f) % 360f, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))))

/** Pulls any seed towards a warm, muted version of itself (same idea as the player palette). */
fun seedFromColor(color: Color): Pair<Float, Float> {
    val out = FloatArray(3)
    ColorUtils.colorToHSL(color.toArgb(), out)
    var diff = 25f - out[0]
    if (diff > 180f) diff -= 360f
    if (diff < -180f) diff += 360f
    return ((out[0] + diff * 0.15f + 360f) % 360f) to (out[1] * 0.7f).coerceIn(0.08f, 0.5f)
}

fun gerasColorScheme(hue: Float, sat: Float, dark: Boolean, amoled: Boolean, mono: Boolean = false): ColorScheme {
    if (mono) return monoScheme(dark, amoled)
    val h = hue
    val s = sat
    val accentSat = (s + 0.25f).coerceIn(0.2f, 0.75f)
    return if (dark) {
        val base = if (amoled) 0.0f else 0.075f
        fun surf(l: Float) = if (amoled) hsl(h, s * 0.35f, l * 0.75f) else hsl(h, s * 0.5f, l)
        darkColorScheme(
            primary = hsl(h, accentSat, 0.80f),
            onPrimary = hsl(h, 0.45f, 0.14f),
            primaryContainer = hsl(h, s * 0.8f, 0.28f),
            onPrimaryContainer = hsl(h, accentSat, 0.90f),
            inversePrimary = hsl(h, accentSat, 0.40f),
            secondary = hsl(h, s * 0.7f, 0.76f),
            onSecondary = hsl(h, s * 0.5f, 0.15f),
            secondaryContainer = hsl(h, s * 0.6f, 0.22f),
            onSecondaryContainer = hsl(h, s * 0.6f, 0.88f),
            tertiary = hsl(h + 35f, accentSat * 0.8f, 0.78f),
            onTertiary = hsl(h + 35f, 0.4f, 0.15f),
            tertiaryContainer = hsl(h + 35f, s * 0.6f, 0.26f),
            onTertiaryContainer = hsl(h + 35f, 0.5f, 0.9f),
            background = if (amoled) Color.Black else hsl(h, s * 0.5f, base),
            onBackground = hsl(h, 0.12f, 0.93f),
            surface = if (amoled) Color.Black else hsl(h, s * 0.5f, base),
            onSurface = hsl(h, 0.12f, 0.93f),
            surfaceVariant = surf(0.17f),
            onSurfaceVariant = hsl(h, 0.10f, 0.70f),
            surfaceTint = hsl(h, accentSat, 0.80f),
            inverseSurface = hsl(h, 0.1f, 0.92f),
            inverseOnSurface = hsl(h, s * 0.4f, 0.12f),
            outline = hsl(h, s * 0.3f, 0.42f),
            outlineVariant = hsl(h, s * 0.4f, 0.24f),
            scrim = Color.Black,
            surfaceBright = surf(0.20f),
            surfaceDim = if (amoled) Color.Black else hsl(h, s * 0.5f, 0.06f),
            surfaceContainerLowest = if (amoled) Color.Black else hsl(h, s * 0.5f, 0.055f),
            surfaceContainerLow = surf(0.095f),
            surfaceContainer = surf(0.115f),
            surfaceContainerHigh = surf(0.14f),
            surfaceContainerHighest = surf(0.17f),
        )
    } else {
        lightColorScheme(
            primary = hsl(h, accentSat, 0.42f),
            onPrimary = Color.White,
            primaryContainer = hsl(h, accentSat, 0.86f),
            onPrimaryContainer = hsl(h, 0.5f, 0.15f),
            inversePrimary = hsl(h, accentSat, 0.80f),
            secondary = hsl(h, s * 0.6f, 0.38f),
            onSecondary = Color.White,
            secondaryContainer = hsl(h, s * 0.6f, 0.88f),
            onSecondaryContainer = hsl(h, s * 0.5f, 0.15f),
            tertiary = hsl(h + 35f, accentSat * 0.8f, 0.40f),
            onTertiary = Color.White,
            tertiaryContainer = hsl(h + 35f, s * 0.6f, 0.88f),
            onTertiaryContainer = hsl(h + 35f, 0.5f, 0.15f),
            background = hsl(h, s * 0.5f, 0.965f),
            onBackground = hsl(h, 0.2f, 0.10f),
            surface = hsl(h, s * 0.5f, 0.965f),
            onSurface = hsl(h, 0.2f, 0.10f),
            surfaceVariant = hsl(h, s * 0.5f, 0.90f),
            onSurfaceVariant = hsl(h, 0.12f, 0.35f),
            surfaceTint = hsl(h, accentSat, 0.42f),
            inverseSurface = hsl(h, 0.15f, 0.15f),
            inverseOnSurface = hsl(h, 0.1f, 0.94f),
            outline = hsl(h, s * 0.3f, 0.55f),
            outlineVariant = hsl(h, s * 0.4f, 0.82f),
            scrim = Color.Black,
            surfaceBright = hsl(h, s * 0.5f, 0.985f),
            surfaceDim = hsl(h, s * 0.5f, 0.90f),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = hsl(h, s * 0.5f, 0.945f),
            surfaceContainer = hsl(h, s * 0.5f, 0.925f),
            surfaceContainerHigh = hsl(h, s * 0.5f, 0.905f),
            surfaceContainerHighest = hsl(h, s * 0.5f, 0.885f),
        )
    }
}

fun gerasTypography(textFamily: FontFamily = GerasFonts.manrope): Typography {
    val t = Typography()
    fun TextStyle.text(weight: FontWeight? = null) = copy(fontFamily = textFamily, fontWeight = weight ?: fontWeight)
    return Typography(
        displayLarge = t.displayLarge.copy(fontFamily = textFamily, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp),
        displayMedium = t.displayMedium.copy(fontFamily = textFamily, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        displaySmall = t.displaySmall.copy(fontFamily = textFamily, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
        headlineLarge = t.headlineLarge.text(FontWeight.ExtraBold),
        headlineMedium = t.headlineMedium.text(FontWeight.ExtraBold),
        headlineSmall = t.headlineSmall.text(FontWeight.Bold).copy(letterSpacing = (-0.65).sp),
        titleLarge = t.titleLarge.text(FontWeight.SemiBold).copy(letterSpacing = (-0.55).sp),
        titleMedium = t.titleMedium.text(FontWeight.SemiBold).copy(letterSpacing = (-0.2).sp),
        titleSmall = t.titleSmall.text(FontWeight.SemiBold),
        bodyLarge = t.bodyLarge.text(FontWeight.Medium),
        bodyMedium = t.bodyMedium.text(FontWeight.Medium),
        bodySmall = t.bodySmall.text(FontWeight.Medium),
        labelLarge = t.labelLarge.text(FontWeight.SemiBold),
        labelMedium = t.labelMedium.text(FontWeight.SemiBold),
        labelSmall = t.labelSmall.text(FontWeight.SemiBold),
    )
}

/** Softer, rounder corners everywhere Material components are still used. */
private val GerasShapes = androidx.compose.material3.Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(26.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(32.dp),
)

private val typographies = HashMap<String, Typography>()

private fun typographyFor(id: String): Typography = typographies.getOrPut(id) { gerasTypography(GerasFonts.byId(id)) }

/**
 * Replaces Metrolist's Material You theme: warm muted palette from the cover (or a preset),
 * Manrope for text and Unbounded for display titles. [coverColor] is the colour Metrolist
 * already extracts from the playing track.
 */
@Composable
fun GerasAppTheme(
    darkTheme: Boolean,
    pureBlack: Boolean,
    coverColor: Color,
    preset: GerasThemePreset,
    content: @Composable () -> Unit,
) {
    val (targetH, targetS) = remember(coverColor, preset) {
        if (preset == GerasThemePreset.COVER) seedFromColor(coverColor) else preset.hue to preset.saturation
    }
    // Animate along the shorter way round the colour wheel (350° -> 10° must not pass through green).
    val unwrapped = remember { floatArrayOf(targetH) }
    val target = remember(targetH) {
        var diff = targetH - (unwrapped[0] % 360f + 360f) % 360f
        if (diff > 180f) diff -= 360f
        if (diff < -180f) diff += 360f
        (unwrapped[0] + diff).also { unwrapped[0] = it }
    }
    val hue by animateFloatAsState(target, tween(800), label = "themeHue")
    val sat by animateFloatAsState(targetS, tween(800), label = "themeSat")
    val amoled = darkTheme && (pureBlack || preset == GerasThemePreset.AMOLED)
    val scheme = gerasColorScheme(hue, sat, darkTheme, amoled, mono = preset == GerasThemePreset.MONO)
    val font by com.metrolist.music.utils.rememberPreference(com.metrolist.music.geras.GerasFontKey, "INTER_TIGHT")
    MaterialTheme(colorScheme = scheme, typography = typographyFor(font), shapes = GerasShapes, content = content)
}
