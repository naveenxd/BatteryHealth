package `in`.xd.batteryHealth

import android.app.Activity
import android.os.Build
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

// ── Spacing Tokens (M3 Expressive 8dp rhythm) ────────────────────────────────
object Spacing {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 20.dp
    val xl = 24.dp
    val xxl = 32.dp
    val bottomBarClearance = 104.dp
}

// ── Variable Google Sans Flex Type System ────────────────────────────────────
@OptIn(ExperimentalTextApi::class)
private fun flexFont(weight: FontWeight, roundness: Float, opticalSize: Float, width: Float = 100f) = Font(
    resId = R.font.google_sans_flex,
    weight = weight,
    variationSettings = FontVariation.Settings(
        FontVariation.weight(weight.weight),
        FontVariation.width(width),
        FontVariation.opticalSizing(opticalSize.sp),
        FontVariation.Setting("ROND", roundness)
    )
)

val GoogleSansDisplay = FontFamily(
    flexFont(FontWeight.Medium, roundness = 100f, opticalSize = 72f, width = 96f),
    flexFont(FontWeight.SemiBold, roundness = 100f, opticalSize = 72f, width = 96f),
    flexFont(FontWeight.Bold, roundness = 100f, opticalSize = 72f, width = 95f)
)

val GoogleSansHeadline = FontFamily(
    flexFont(FontWeight.Medium, roundness = 65f, opticalSize = 32f, width = 99f),
    flexFont(FontWeight.SemiBold, roundness = 65f, opticalSize = 32f, width = 98f),
    flexFont(FontWeight.Bold, roundness = 65f, opticalSize = 32f, width = 98f)
)

val GoogleSans = FontFamily(
    flexFont(FontWeight.Normal, roundness = 22f, opticalSize = 16f, width = 100f),
    flexFont(FontWeight.Medium, roundness = 28f, opticalSize = 16f, width = 100f),
    flexFont(FontWeight.SemiBold, roundness = 35f, opticalSize = 18f, width = 100f),
    flexFont(FontWeight.Bold, roundness = 40f, opticalSize = 18f, width = 100f)
)

@OptIn(ExperimentalTextApi::class)
private fun variableWeightFont(resId: Int, weight: FontWeight) = Font(
    resId = resId,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight))
)

val SpaceGroteskFont = FontFamily(
    variableWeightFont(R.font.space_grotesk, FontWeight.Normal),
    variableWeightFont(R.font.space_grotesk, FontWeight.Medium),
    variableWeightFont(R.font.space_grotesk, FontWeight.SemiBold),
    variableWeightFont(R.font.space_grotesk, FontWeight.Bold)
)

val PlusJakartaFont = FontFamily(
    variableWeightFont(R.font.plus_jakarta_sans, FontWeight.Normal),
    variableWeightFont(R.font.plus_jakarta_sans, FontWeight.Medium),
    variableWeightFont(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    variableWeightFont(R.font.plus_jakarta_sans, FontWeight.Bold)
)

val JetBrainsMonoFont = FontFamily(
    variableWeightFont(R.font.jetbrains_mono, FontWeight.Normal),
    variableWeightFont(R.font.jetbrains_mono, FontWeight.Medium),
    variableWeightFont(R.font.jetbrains_mono, FontWeight.SemiBold),
    variableWeightFont(R.font.jetbrains_mono, FontWeight.Bold)
)

enum class AppFontStyle(val id: Int, val shortLabel: String, val fullLabel: String, val bodyFamily: FontFamily, val displayFamily: FontFamily) {
    Flex(0, "Flex", "Google Sans Flex", GoogleSans, GoogleSansDisplay),
    System(1, "System", "Device default", FontFamily.Default, FontFamily.Default),
    Grotesk(2, "Grotesk", "Space Grotesk", SpaceGroteskFont, SpaceGroteskFont),
    Jakarta(3, "Jakarta", "Plus Jakarta Sans", PlusJakartaFont, PlusJakartaFont),
    Mono(4, "Mono", "JetBrains Mono", JetBrainsMonoFont, JetBrainsMonoFont);

    companion object {
        fun fromId(id: Int): AppFontStyle = entries.firstOrNull { it.id == id } ?: Flex
    }
}

fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

// ── Accent Presets (Default: Sapphire Blue — clean, non-green) ───────────────
enum class AccentPreset(val id: Int, val label: String, val swatch: Color) {
    Sapphire(0, "Sapphire", Color(0xFF3367D6)),
    Indigo(1, "Indigo", Color(0xFF635BFF)),
    Coral(2, "Coral", Color(0xFFD95B43)),
    Amber(3, "Amber", Color(0xFFC97B10)),
    Teal(4, "Teal", Color(0xFF00796B));

    companion object {
        fun fromId(id: Int): AccentPreset = entries.firstOrNull { it.id == id } ?: Sapphire
    }
}

private fun staticLightScheme(preset: AccentPreset): ColorScheme = when (preset) {
    AccentPreset.Sapphire -> lightColorScheme(
        primary = Color(0xFF235BC7), onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD9E2FF), onPrimaryContainer = Color(0xFF001945),
        secondary = Color(0xFF535E78), onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD9E2FA), onSecondaryContainer = Color(0xFF101B32),
        tertiary = Color(0xFF6F5388), onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFF0DBFF), onTertiaryContainer = Color(0xFF281040),
        background = Color(0xFFF6F8FC), onBackground = Color(0xFF141821),
        surface = Color(0xFFF6F8FC), onSurface = Color(0xFF141821),
        surfaceVariant = Color(0xFFE0E4EE), onSurfaceVariant = Color(0xFF424857),
        surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFEEF1F8),
        surfaceContainer = Color(0xFFE8ECF4), surfaceContainerHigh = Color(0xFFE1E6F0),
        surfaceContainerHighest = Color(0xFFDAE0EC), outline = Color(0xFF717888), outlineVariant = Color(0xFFC3C9D8)
    )
    AccentPreset.Indigo -> lightColorScheme(
        primary = Color(0xFF534AE0), onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE2DFFF), onPrimaryContainer = Color(0xFF140066),
        secondary = Color(0xFF5B5972), onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFE0DCF8), onSecondaryContainer = Color(0xFF18162C),
        tertiary = Color(0xFF814C78), onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFD6F4), onTertiaryContainer = Color(0xFF330A2E),
        background = Color(0xFFF7F6FC), onBackground = Color(0xFF171620),
        surface = Color(0xFFF7F6FC), onSurface = Color(0xFF171620),
        surfaceVariant = Color(0xFFE4E1EF), onSurfaceVariant = Color(0xFF464456),
        surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF0EEF8),
        surfaceContainer = Color(0xFFEAE8F4), surfaceContainerHigh = Color(0xFFE3E1EE),
        surfaceContainerHighest = Color(0xFFDCD9E8), outline = Color(0xFF767486), outlineVariant = Color(0xFFC8C5D6)
    )
    AccentPreset.Coral -> lightColorScheme(
        primary = Color(0xFFB84531), onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDBD2), onPrimaryContainer = Color(0xFF3D0900),
        secondary = Color(0xFF76564F), onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFDAD2), onSecondaryContainer = Color(0xFF2B1510),
        tertiary = Color(0xFF6B5D2F), onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFF4E1A6), onTertiaryContainer = Color(0xFF231B00),
        background = Color(0xFFFBF6F5), onBackground = Color(0xFF1F1614),
        surface = Color(0xFFFBF6F5), onSurface = Color(0xFF1F1614),
        surfaceVariant = Color(0xFFF1DED9), onSurfaceVariant = Color(0xFF52433F),
        surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF5EEEC),
        surfaceContainer = Color(0xFFEEE6E4), surfaceContainerHigh = Color(0xFFE8DFDC),
        surfaceContainerHighest = Color(0xFFE1D7D4), outline = Color(0xFF83736E), outlineVariant = Color(0xFFD6C3BE)
    )
    AccentPreset.Amber -> lightColorScheme(
        primary = Color(0xFF9B5F00), onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDDB4), onPrimaryContainer = Color(0xFF311B00),
        secondary = Color(0xFF6E5B42), onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFF9DEBE), onSecondaryContainer = Color(0xFF261907),
        tertiary = Color(0xFF4C6545), onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFCEEBC3), onTertiaryContainer = Color(0xFF0B2008),
        background = Color(0xFFFBF8F2), onBackground = Color(0xFF1E1A13),
        surface = Color(0xFFFBF8F2), onSurface = Color(0xFF1E1A13),
        surfaceVariant = Color(0xFFEEE1CE), onSurfaceVariant = Color(0xFF4E4638),
        surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF5F0E7),
        surfaceContainer = Color(0xFFEEE8DE), surfaceContainerHigh = Color(0xFFE8E1D6),
        surfaceContainerHighest = Color(0xFFE1D9CD), outline = Color(0xFF7E7565), outlineVariant = Color(0xFFD2C5B2)
    )
    AccentPreset.Teal -> lightColorScheme(
        primary = Color(0xFF006A60), onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF9AF2E4), onPrimaryContainer = Color(0xFF00201C),
        secondary = Color(0xFF43645F), onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFC8EAE4), onSecondaryContainer = Color(0xFF05201C),
        tertiary = Color(0xFF2C5FA1), onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFD6E3FF), onTertiaryContainer = Color(0xFF001C3B),
        background = Color(0xFFF3F8F7), onBackground = Color(0xFF131D1B),
        surface = Color(0xFFF3F8F7), onSurface = Color(0xFF131D1B),
        surfaceVariant = Color(0xFFD9E5E2), onSurfaceVariant = Color(0xFF3E4947),
        surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFECF3F1),
        surfaceContainer = Color(0xFFE5EEEB), surfaceContainerHigh = Color(0xFFDEE8E5),
        surfaceContainerHighest = Color(0xFFD7E2DF), outline = Color(0xFF6E7976), outlineVariant = Color(0xFFBECAC7)
    )
}

private fun staticDarkScheme(preset: AccentPreset): ColorScheme = when (preset) {
    AccentPreset.Sapphire -> darkColorScheme(
        primary = Color(0xFFAFC6FF), onPrimary = Color(0xFF002D6E),
        primaryContainer = Color(0xFF174399), onPrimaryContainer = Color(0xFFD9E2FF),
        secondary = Color(0xFFBAC6E3), onSecondary = Color(0xFF243047),
        secondaryContainer = Color(0xFF39465E), onSecondaryContainer = Color(0xFFD9E2FA),
        tertiary = Color(0xFFD4BAED), onTertiary = Color(0xFF3A244E),
        tertiaryContainer = Color(0xFF533B6A), onTertiaryContainer = Color(0xFFF0DBFF),
        background = Color(0xFF0D111A), onBackground = Color(0xFFE1E6F1),
        surface = Color(0xFF0D111A), onSurface = Color(0xFFE1E6F1),
        surfaceVariant = Color(0xFF3B4253), onSurfaceVariant = Color(0xFFC2C8DA),
        surfaceContainerLowest = Color(0xFF080B12), surfaceContainerLow = Color(0xFF141923),
        surfaceContainer = Color(0xFF1A1F2B), surfaceContainerHigh = Color(0xFF232936),
        surfaceContainerHighest = Color(0xFF2C3342), outline = Color(0xFF8B92A4), outlineVariant = Color(0xFF3E4556),
        inverseSurface = Color(0xFFE1E6F1), inverseOnSurface = Color(0xFF262C38), inversePrimary = Color(0xFF235BC7)
    )
    AccentPreset.Indigo -> darkColorScheme(
        primary = Color(0xFFC2C0FF), onPrimary = Color(0xFF22138A),
        primaryContainer = Color(0xFF392FC0), onPrimaryContainer = Color(0xFFE2DFFF),
        secondary = Color(0xFFC4C0DC), onSecondary = Color(0xFF2C2A42),
        secondaryContainer = Color(0xFF42405A), onSecondaryContainer = Color(0xFFE0DCF8),
        tertiary = Color(0xFFE6B5DD), onTertiary = Color(0xFF461E41),
        tertiaryContainer = Color(0xFF63345B), onTertiaryContainer = Color(0xFFFFD6F4),
        background = Color(0xFF0F0E17), onBackground = Color(0xFFE4E2EE),
        surface = Color(0xFF0F0E17), onSurface = Color(0xFFE4E2EE),
        surfaceVariant = Color(0xFF403E52), onSurfaceVariant = Color(0xFFC7C4D8),
        surfaceContainerLowest = Color(0xFF090810), surfaceContainerLow = Color(0xFF161520),
        surfaceContainer = Color(0xFF1C1B28), surfaceContainerHigh = Color(0xFF262433),
        surfaceContainerHighest = Color(0xFF302E3F), outline = Color(0xFF8E8BA1), outlineVariant = Color(0xFF434056),
        inverseSurface = Color(0xFFE4E2EE), inverseOnSurface = Color(0xFF2A2936), inversePrimary = Color(0xFF534AE0)
    )
    AccentPreset.Coral -> darkColorScheme(
        primary = Color(0xFFFFB4A3), onPrimary = Color(0xFF5F1406),
        primaryContainer = Color(0xFF8E2B19), onPrimaryContainer = Color(0xFFFFDBD2),
        secondary = Color(0xFFE4BEB6), onSecondary = Color(0xFF422923),
        secondaryContainer = Color(0xFF5A3F38), onSecondaryContainer = Color(0xFFFFDAD2),
        tertiary = Color(0xFFD9C58D), onTertiary = Color(0xFF3B2F06),
        tertiaryContainer = Color(0xFF52451A), onTertiaryContainer = Color(0xFFF4E1A6),
        background = Color(0xFF140F0E), onBackground = Color(0xFFEDE0DD),
        surface = Color(0xFF140F0E), onSurface = Color(0xFFEDE0DD),
        surfaceVariant = Color(0xFF4B3D39), onSurfaceVariant = Color(0xFFD3C1BC),
        surfaceContainerLowest = Color(0xFF0D0908), surfaceContainerLow = Color(0xFF1C1615),
        surfaceContainer = Color(0xFF231C1A), surfaceContainerHigh = Color(0xFF2D2522),
        surfaceContainerHighest = Color(0xFF382F2C), outline = Color(0xFF9C8B86), outlineVariant = Color(0xFF4E403C),
        inverseSurface = Color(0xFFEDE0DD), inverseOnSurface = Color(0xFF312826), inversePrimary = Color(0xFFB84531)
    )
    AccentPreset.Amber -> darkColorScheme(
        primary = Color(0xFFFFBA5C), onPrimary = Color(0xFF4A2B00),
        primaryContainer = Color(0xFF744500), onPrimaryContainer = Color(0xFFFFDDB4),
        secondary = Color(0xFFDAC3A4), onSecondary = Color(0xFF3B2D18),
        secondaryContainer = Color(0xFF54432C), onSecondaryContainer = Color(0xFFF9DEBE),
        tertiary = Color(0xFFB3CFA9), onTertiary = Color(0xFF1F361A),
        tertiaryContainer = Color(0xFF354D2F), onTertiaryContainer = Color(0xFFCEEBC3),
        background = Color(0xFF13100B), onBackground = Color(0xFFECE3D6),
        surface = Color(0xFF13100B), onSurface = Color(0xFFECE3D6),
        surfaceVariant = Color(0xFF494135), onSurfaceVariant = Color(0xFFD0C3B0),
        surfaceContainerLowest = Color(0xFF0D0A06), surfaceContainerLow = Color(0xFF1B1710),
        surfaceContainer = Color(0xFF221D15), surfaceContainerHigh = Color(0xFF2C261D),
        surfaceContainerHighest = Color(0xFF373026), outline = Color(0xFF998E7C), outlineVariant = Color(0xFF4B4337),
        inverseSurface = Color(0xFFECE3D6), inverseOnSurface = Color(0xFF302A21), inversePrimary = Color(0xFF9B5F00)
    )
    AccentPreset.Teal -> darkColorScheme(
        primary = Color(0xFF7AD8CA), onPrimary = Color(0xFF003732),
        primaryContainer = Color(0xFF005048), onPrimaryContainer = Color(0xFF9BF2E4),
        secondary = Color(0xFFAECDC8), onSecondary = Color(0xFF163531),
        secondaryContainer = Color(0xFF2C4C48), onSecondaryContainer = Color(0xFFC8EAE4),
        tertiary = Color(0xFFA8C8FF), onTertiary = Color(0xFF003063),
        tertiaryContainer = Color(0xFF0D468A), onTertiaryContainer = Color(0xFFD6E3FF),
        background = Color(0xFF0C1413), onBackground = Color(0xFFDEE7E5),
        surface = Color(0xFF0C1413), onSurface = Color(0xFFDEE7E5),
        surfaceVariant = Color(0xFF3B4946), onSurfaceVariant = Color(0xFFBDCAC7),
        surfaceContainerLowest = Color(0xFF070E0D), surfaceContainerLow = Color(0xFF131D1B),
        surfaceContainer = Color(0xFF182220), surfaceContainerHigh = Color(0xFF212C2A),
        surfaceContainerHighest = Color(0xFF2B3735), outline = Color(0xFF879491), outlineVariant = Color(0xFF3C4A47),
        inverseSurface = Color(0xFFDEE7E5), inverseOnSurface = Color(0xFF253230), inversePrimary = Color(0xFF006A60)
    )
}

private fun ColorScheme.withAmoledBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0B0C0F),
    surfaceContainer = Color(0xFF121419),
    surfaceContainerHigh = Color(0xFF1A1D24),
    surfaceContainerHighest = Color(0xFF232730),
    outlineVariant = Color(0xFF2F3440)
)

// ── Semantic Battery Status Colors (harmonized to light/dark/dynamic) ────────
@Immutable
data class BatterySemanticColors(
    val healthy: Color,
    val healthyContainer: Color,
    val onHealthyContainer: Color,
    val charging: Color,
    val chargingGlow: Color,
    val discharging: Color,
    val caution: Color,
    val cautionContainer: Color,
    val onCautionContainer: Color,
    val critical: Color,
    val criticalContainer: Color,
    val onCriticalContainer: Color,
    val deepSleep: Color,
    val screenOn: Color,
    val screenOff: Color,
    val tempCurve: Color
)

private fun buildSemanticColors(scheme: ColorScheme, isDark: Boolean): BatterySemanticColors {
    val baseHealthy = if (isDark) Color(0xFF66E2B0) else Color(0xFF007A56)
    val baseCaution = if (isDark) Color(0xFFFFC169) else Color(0xFFB36300)
    val baseCritical = scheme.error
    val baseCharging = if (isDark) Color(0xFF5FE8C2) else Color(0xFF007D60)
    val baseDischarging = if (isDark) Color(0xFF9AC5FF) else Color(0xFF245BA6)
    val baseTemp = if (isDark) Color(0xFFFFAD7A) else Color(0xFFC2531B)
    val baseDeep = if (isDark) Color(0xFF9FA8FF) else Color(0xFF4954B0)

    return BatterySemanticColors(
        healthy = lerp(baseHealthy, scheme.primary, 0.25f),
        healthyContainer = if (isDark) Color(0xFF0F3D2E) else Color(0xFFCBF5E4),
        onHealthyContainer = if (isDark) Color(0xFFA7F7D5) else Color(0xFF002116),
        charging = lerp(baseCharging, scheme.primary, 0.3f),
        chargingGlow = lerp(baseCharging, scheme.primaryContainer, 0.25f),
        discharging = lerp(baseDischarging, scheme.tertiary, 0.35f),
        caution = baseCaution,
        cautionContainer = if (isDark) Color(0xFF4A2E00) else Color(0xFFFFE5B8),
        onCautionContainer = if (isDark) Color(0xFFFFDCA3) else Color(0xFF2E1A00),
        critical = baseCritical,
        criticalContainer = scheme.errorContainer,
        onCriticalContainer = scheme.onErrorContainer,
        deepSleep = baseDeep,
        screenOn = scheme.primary,
        screenOff = if (isDark) Color(0xFF83968F) else Color(0xFF5C7269),
        tempCurve = baseTemp
    )
}

val LocalBatteryColors = staticCompositionLocalOf {
    buildSemanticColors(staticDarkScheme(AccentPreset.Sapphire), isDark = true)
}

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }
val LocalAnimatedVisibilityScope = staticCompositionLocalOf<androidx.compose.animation.AnimatedVisibilityScope?> { null }

val LocalFontStyle = staticCompositionLocalOf { AppFontStyle.Flex }

val displayFontFamily: FontFamily
    @Composable
    @ReadOnlyComposable
    get() = LocalFontStyle.current.displayFamily

val batteryColors: BatterySemanticColors
    @Composable
    @ReadOnlyComposable
    get() = LocalBatteryColors.current

// ── M3 Expressive Typography & Shapes ────────────────────────────────────────
private val AppTypography = Typography(
    displayLarge = TextStyle(fontFamily = GoogleSansDisplay, fontWeight = FontWeight.Bold, fontSize = 57.sp, lineHeight = 60.sp, letterSpacing = (-2.0).sp, fontFeatureSettings = "tnum"),
    displayMedium = TextStyle(fontFamily = GoogleSansDisplay, fontWeight = FontWeight.Bold, fontSize = 44.sp, lineHeight = 48.sp, letterSpacing = (-1.4).sp, fontFeatureSettings = "tnum"),
    displaySmall = TextStyle(fontFamily = GoogleSansDisplay, fontWeight = FontWeight.SemiBold, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-0.9).sp, fontFeatureSettings = "tnum"),
    headlineLarge = TextStyle(fontFamily = GoogleSansHeadline, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = (-0.6).sp),
    headlineMedium = TextStyle(fontFamily = GoogleSansHeadline, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontFamily = GoogleSansHeadline, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontFamily = GoogleSansHeadline, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.1).sp),
    titleMedium = TextStyle(fontFamily = GoogleSans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.05.sp),
    titleSmall = TextStyle(fontFamily = GoogleSans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontFamily = GoogleSans, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp, letterSpacing = 0.1.sp),
    bodyMedium = TextStyle(fontFamily = GoogleSans, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.15.sp),
    bodySmall = TextStyle(fontFamily = GoogleSans, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.25.sp),
    labelLarge = TextStyle(fontFamily = GoogleSans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontFamily = GoogleSans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp),
    labelSmall = TextStyle(fontFamily = GoogleSans, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.4.sp)
)

private fun buildFontTypography(style: AppFontStyle): Typography {
    if (style == AppFontStyle.Flex) return AppTypography
    val body = style.bodyFamily
    val display = style.displayFamily
    val monoScale = if (style == AppFontStyle.Mono) 0.92f else 1f
    return Typography(
        displayLarge = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = (57f * monoScale).sp, lineHeight = 60.sp, letterSpacing = (-1.1).sp, fontFeatureSettings = "tnum"),
        displayMedium = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = (44f * monoScale).sp, lineHeight = 48.sp, letterSpacing = (-0.7).sp, fontFeatureSettings = "tnum"),
        displaySmall = TextStyle(fontFamily = display, fontWeight = FontWeight.SemiBold, fontSize = (36f * monoScale).sp, lineHeight = 40.sp, letterSpacing = (-0.4).sp, fontFeatureSettings = "tnum"),
        headlineLarge = TextStyle(fontFamily = display, fontWeight = FontWeight.SemiBold, fontSize = (32f * monoScale).sp, lineHeight = 36.sp, letterSpacing = (-0.25).sp),
        headlineMedium = TextStyle(fontFamily = display, fontWeight = FontWeight.SemiBold, fontSize = (26f * monoScale).sp, lineHeight = 32.sp, letterSpacing = (-0.15).sp),
        headlineSmall = TextStyle(fontFamily = display, fontWeight = FontWeight.SemiBold, fontSize = (22f * monoScale).sp, lineHeight = 28.sp),
        titleLarge = TextStyle(fontFamily = display, fontWeight = FontWeight.SemiBold, fontSize = (20f * monoScale).sp, lineHeight = 26.sp),
        titleMedium = TextStyle(fontFamily = body, fontWeight = FontWeight.SemiBold, fontSize = (16f * monoScale).sp, lineHeight = 22.sp, letterSpacing = 0.1.sp),
        titleSmall = TextStyle(fontFamily = body, fontWeight = FontWeight.SemiBold, fontSize = (14f * monoScale).sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
        bodyLarge = TextStyle(fontFamily = body, fontWeight = FontWeight.Normal, fontSize = (15f * monoScale).sp, lineHeight = 22.sp, letterSpacing = 0.1.sp),
        bodyMedium = TextStyle(fontFamily = body, fontWeight = FontWeight.Normal, fontSize = (14f * monoScale).sp, lineHeight = 20.sp, letterSpacing = 0.15.sp),
        bodySmall = TextStyle(fontFamily = body, fontWeight = FontWeight.Normal, fontSize = (12f * monoScale).sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
        labelLarge = TextStyle(fontFamily = body, fontWeight = FontWeight.SemiBold, fontSize = (14f * monoScale).sp, lineHeight = 18.sp, letterSpacing = 0.1.sp),
        labelMedium = TextStyle(fontFamily = body, fontWeight = FontWeight.SemiBold, fontSize = (12f * monoScale).sp, lineHeight = 16.sp, letterSpacing = 0.35.sp),
        labelSmall = TextStyle(fontFamily = body, fontWeight = FontWeight.Medium, fontSize = (11f * monoScale).sp, lineHeight = 14.sp, letterSpacing = 0.35.sp)
    )
}

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BatteryTheme(
    themeMode: Int,
    dynamicColor: Boolean = true,
    amoledDark: Boolean = false,
    accentPreset: Int = 0,
    fontStyle: Int = 0,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        1 -> false
        2 -> true
        else -> systemDark
    }
    val preset = AccentPreset.fromId(accentPreset)
    val fallback = if (useDark) staticDarkScheme(preset) else staticLightScheme(preset)
    val baseScheme: ColorScheme = if (dynamicColor && Build.VERSION.SDK_INT >= 31) {
        try {
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } catch (_: Throwable) {
            fallback
        }
    } else {
        fallback
    }
    val scheme = if (amoledDark && useDark) baseScheme.withAmoledBlack() else baseScheme
    val semantics = buildSemanticColors(scheme, useDark || scheme.background.luminance() < 0.35f)
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !useDark
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !useDark
            }
        }
    }
    val resolvedFont = AppFontStyle.fromId(fontStyle)
    CompositionLocalProvider(
        LocalBatteryColors provides semantics,
        LocalFontStyle provides resolvedFont
    ) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            motionScheme = MotionScheme.expressive(),
            shapes = ExpressiveShapes,
            typography = buildFontTypography(resolvedFont),
            content = content
        )
    }
}
