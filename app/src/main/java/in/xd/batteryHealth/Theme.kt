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

// ── Accent Presets (Curated unique palette + pure Monochrome) ────────────────
enum class AccentPreset(val id: Int, val label: String, val swatch: Color, val isMono: Boolean = false) {
    Sapphire(0, "Sapphire", Color(0xFF2E66E8)),
    Mono(1, "Mono", Color(0xFF26292E), isMono = true),
    Crimson(2, "Crimson", Color(0xFFC81D4E)),
    Lime(3, "Lime", Color(0xFF5D9212)),
    Iris(4, "Iris", Color(0xFF6D28D9)),
    Copper(5, "Copper", Color(0xFFC2410C)),
    Lagoon(6, "Lagoon", Color(0xFF0E7490));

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
    AccentPreset.Mono -> lightColorScheme(
        primary = Color(0xFF1B1D21), onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE2E4E8), onPrimaryContainer = Color(0xFF121316),
        secondary = Color(0xFF4C5057), onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFEAECEF), onSecondaryContainer = Color(0xFF181A1E),
        tertiary = Color(0xFF34373D), onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFDADDE2), onTertiaryContainer = Color(0xFF111214),
        background = Color(0xFFF7F7F8), onBackground = Color(0xFF141517),
        surface = Color(0xFFF7F7F8), onSurface = Color(0xFF141517),
        surfaceVariant = Color(0xFFE3E5E8), onSurfaceVariant = Color(0xFF484B52),
        surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF0F1F3),
        surfaceContainer = Color(0xFFEAECEF), surfaceContainerHigh = Color(0xFFE3E5E9),
        surfaceContainerHighest = Color(0xFFDCDFE4), outline = Color(0xFF71757D), outlineVariant = Color(0xFFC8CCD3)
    )
    AccentPreset.Crimson -> lightColorScheme(
        primary = Color(0xFFB81747), onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFD9E1), onPrimaryContainer = Color(0xFF3F0014),
        secondary = Color(0xFF74565D), onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFD9E0), onSecondaryContainer = Color(0xFF2B151B),
        tertiary = Color(0xFF7B5630), onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFDCC1), onTertiaryContainer = Color(0xFF2D1600),
        background = Color(0xFFFDF6F7), onBackground = Color(0xFF211518),
        surface = Color(0xFFFDF6F7), onSurface = Color(0xFF211518),
        surfaceVariant = Color(0xFFF3DDE2), onSurfaceVariant = Color(0xFF534146),
        surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF8EEF0),
        surfaceContainer = Color(0xFFF2E6E9), surfaceContainerHigh = Color(0xFFECE0E3),
        surfaceContainerHighest = Color(0xFFE6D9DC), outline = Color(0xFF847277), outlineVariant = Color(0xFFD8C2C7)
    )
    AccentPreset.Lime -> lightColorScheme(
        primary = Color(0xFF48790E), onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFC9F287), onPrimaryContainer = Color(0xFF142700),
        secondary = Color(0xFF586248), onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFDCE7C6), onSecondaryContainer = Color(0xFF161E0A),
        tertiary = Color(0xFF34675D), onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFB7ECE0), onTertiaryContainer = Color(0xFF00201A),
        background = Color(0xFFF8FAF3), onBackground = Color(0xFF171D11),
        surface = Color(0xFFF8FAF3), onSurface = Color(0xFF171D11),
        surfaceVariant = Color(0xFFE2E6D5), onSurfaceVariant = Color(0xFF454A3A),
        surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF1F5E9),
        surfaceContainer = Color(0xFFEBEEE2), surfaceContainerHigh = Color(0xFFE4E8DC),
        surfaceContainerHighest = Color(0xFFDEE2D5), outline = Color(0xFF747967), outlineVariant = Color(0xFFC6CBB8)
    )
    AccentPreset.Iris -> lightColorScheme(
        primary = Color(0xFF6D28D9), onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE9DDFF), onPrimaryContainer = Color(0xFF23005C),
        secondary = Color(0xFF615B71), onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFE7DEF9), onSecondaryContainer = Color(0xFF1D192B),
        tertiary = Color(0xFF814C78), onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFD6F4), onTertiaryContainer = Color(0xFF330A2E),
        background = Color(0xFFF9F6FD), onBackground = Color(0xFF1B1622),
        surface = Color(0xFFF9F6FD), onSurface = Color(0xFF1B1622),
        surfaceVariant = Color(0xFFE6DFF1), onSurfaceVariant = Color(0xFF494356),
        surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF2EEF9),
        surfaceContainer = Color(0xFFECE7F4), surfaceContainerHigh = Color(0xFFE5DFEE),
        surfaceContainerHighest = Color(0xFFDFD8E8), outline = Color(0xFF797287), outlineVariant = Color(0xFFCBC3D8)
    )
    AccentPreset.Copper -> lightColorScheme(
        primary = Color(0xFFB43E0E), onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDBCC), onPrimaryContainer = Color(0xFF3A0F00),
        secondary = Color(0xFF76574B), onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFDBCC), onSecondaryContainer = Color(0xFF2B160D),
        tertiary = Color(0xFF6D5D2E), onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFF7E0A5), onTertiaryContainer = Color(0xFF231B00),
        background = Color(0xFFFDF6F3), onBackground = Color(0xFF211612),
        surface = Color(0xFFFDF6F3), onSurface = Color(0xFF211612),
        surfaceVariant = Color(0xFFF3DDD4), onSurfaceVariant = Color(0xFF53423C),
        surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF7EEEA),
        surfaceContainer = Color(0xFFF1E7E3), surfaceContainerHigh = Color(0xFFEBE1DC),
        surfaceContainerHighest = Color(0xFFE5DAD5), outline = Color(0xFF84726A), outlineVariant = Color(0xFFD7C2B9)
    )
    AccentPreset.Lagoon -> lightColorScheme(
        primary = Color(0xFF0E7490), onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFB7EEFF), onPrimaryContainer = Color(0xFF001F29),
        secondary = Color(0xFF47626C), onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFCBE7F2), onSecondaryContainer = Color(0xFF031F27),
        tertiary = Color(0xFF4D5E91), onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFDCE1FF), onTertiaryContainer = Color(0xFF051A48),
        background = Color(0xFFF2F9FB), onBackground = Color(0xFF121D21),
        surface = Color(0xFFF2F9FB), onSurface = Color(0xFF121D21),
        surfaceVariant = Color(0xFFD8E6EB), onSurfaceVariant = Color(0xFF3E4A4E),
        surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFEBF4F7),
        surfaceContainer = Color(0xFFE4EEF1), surfaceContainerHigh = Color(0xFFDDE8EC),
        surfaceContainerHighest = Color(0xFFD6E2E6), outline = Color(0xFF6D7A7E), outlineVariant = Color(0xFFBCCAD0)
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
    AccentPreset.Mono -> darkColorScheme(
        primary = Color(0xFFE5E7EB), onPrimary = Color(0xFF121316),
        primaryContainer = Color(0xFF2B2E34), onPrimaryContainer = Color(0xFFF1F3F5),
        secondary = Color(0xFFC4C8CF), onSecondary = Color(0xFF23262B),
        secondaryContainer = Color(0xFF34383F), onSecondaryContainer = Color(0xFFE5E7EC),
        tertiary = Color(0xFFD3D6DC), onTertiary = Color(0xFF1E2024),
        tertiaryContainer = Color(0xFF383C43), onTertiaryContainer = Color(0xFFECEEF1),
        background = Color(0xFF0F1012), onBackground = Color(0xFFE8EAED),
        surface = Color(0xFF0F1012), onSurface = Color(0xFFE8EAED),
        surfaceVariant = Color(0xFF363940), onSurfaceVariant = Color(0xFFBFC3CA),
        surfaceContainerLowest = Color(0xFF08090A), surfaceContainerLow = Color(0xFF15171A),
        surfaceContainer = Color(0xFF1B1D21), surfaceContainerHigh = Color(0xFF24272C),
        surfaceContainerHighest = Color(0xFF2E3138), outline = Color(0xFF8A8E96), outlineVariant = Color(0xFF3B3F47),
        inverseSurface = Color(0xFFE8EAED), inverseOnSurface = Color(0xFF222428), inversePrimary = Color(0xFF1B1D21)
    )
    AccentPreset.Crimson -> darkColorScheme(
        primary = Color(0xFFFFB1C5), onPrimary = Color(0xFF660024),
        primaryContainer = Color(0xFF910A37), onPrimaryContainer = Color(0xFFFFD9E1),
        secondary = Color(0xFFE3BDC6), onSecondary = Color(0xFF422930),
        secondaryContainer = Color(0xFF5A3F46), onSecondaryContainer = Color(0xFFFFD9E0),
        tertiary = Color(0xFFEDBF8F), onTertiary = Color(0xFF462A08),
        tertiaryContainer = Color(0xFF5F3F1B), onTertiaryContainer = Color(0xFFFFDCC1),
        background = Color(0xFF160E11), onBackground = Color(0xFFEEE0E3),
        surface = Color(0xFF160E11), onSurface = Color(0xFFEEE0E3),
        surfaceVariant = Color(0xFF4D3C41), onSurfaceVariant = Color(0xFFD5C1C6),
        surfaceContainerLowest = Color(0xFF0E080A), surfaceContainerLow = Color(0xFF1E1518),
        surfaceContainer = Color(0xFF251B1E), surfaceContainerHigh = Color(0xFF2F2428),
        surfaceContainerHighest = Color(0xFF3A2E32), outline = Color(0xFF9E8A8F), outlineVariant = Color(0xFF503F44),
        inverseSurface = Color(0xFFEEE0E3), inverseOnSurface = Color(0xFF32272A), inversePrimary = Color(0xFFB81747)
    )
    AccentPreset.Lime -> darkColorScheme(
        primary = Color(0xFFAEE74F), onPrimary = Color(0xFF233F00),
        primaryContainer = Color(0xFF345B05), onPrimaryContainer = Color(0xFFC9F287),
        secondary = Color(0xFFC0CAAB), onSecondary = Color(0xFF2A331D),
        secondaryContainer = Color(0xFF404A31), onSecondaryContainer = Color(0xFFDCE7C6),
        tertiary = Color(0xFF9BD0C4), onTertiary = Color(0xFF003730),
        tertiaryContainer = Color(0xFF1A4F46), onTertiaryContainer = Color(0xFFB7ECE0),
        background = Color(0xFF10130C), onBackground = Color(0xFFE3E7D9),
        surface = Color(0xFF10130C), onSurface = Color(0xFFE3E7D9),
        surfaceVariant = Color(0xFF424838), onSurfaceVariant = Color(0xFFC5CBB7),
        surfaceContainerLowest = Color(0xFF090C06), surfaceContainerLow = Color(0xFF171B13),
        surfaceContainer = Color(0xFF1D2218), surfaceContainerHigh = Color(0xFF262B20),
        surfaceContainerHighest = Color(0xFF303629), outline = Color(0xFF8F9582), outlineVariant = Color(0xFF444A39),
        inverseSurface = Color(0xFFE3E7D9), inverseOnSurface = Color(0xFF2C3125), inversePrimary = Color(0xFF48790E)
    )
    AccentPreset.Iris -> darkColorScheme(
        primary = Color(0xFFD2BCFF), onPrimary = Color(0xFF3A0093),
        primaryContainer = Color(0xFF5414BC), onPrimaryContainer = Color(0xFFE9DDFF),
        secondary = Color(0xFFCBC2DC), onSecondary = Color(0xFF332D41),
        secondaryContainer = Color(0xFF494358), onSecondaryContainer = Color(0xFFE7DEF9),
        tertiary = Color(0xFFE6B5DD), onTertiary = Color(0xFF461E41),
        tertiaryContainer = Color(0xFF63345B), onTertiaryContainer = Color(0xFFFFD6F4),
        background = Color(0xFF120E19), onBackground = Color(0xFFE7E1F0),
        surface = Color(0xFF120E19), onSurface = Color(0xFFE7E1F0),
        surfaceVariant = Color(0xFF443E52), onSurfaceVariant = Color(0xFFCAC2D8),
        surfaceContainerLowest = Color(0xFF0B0811), surfaceContainerLow = Color(0xFF191522),
        surfaceContainer = Color(0xFF1F1A2A), surfaceContainerHigh = Color(0xFF292434),
        surfaceContainerHighest = Color(0xFF342E40), outline = Color(0xFF938BA2), outlineVariant = Color(0xFF484156),
        inverseSurface = Color(0xFFE7E1F0), inverseOnSurface = Color(0xFF2E2937), inversePrimary = Color(0xFF6D28D9)
    )
    AccentPreset.Copper -> darkColorScheme(
        primary = Color(0xFFFFB693), onPrimary = Color(0xFF5D1C00),
        primaryContainer = Color(0xFF8A2D05), onPrimaryContainer = Color(0xFFFFDBCC),
        secondary = Color(0xFFE6BEAE), onSecondary = Color(0xFF432A20),
        secondaryContainer = Color(0xFF5C4034), onSecondaryContainer = Color(0xFFFFDBCC),
        tertiary = Color(0xFFDAC48B), onTertiary = Color(0xFF3B2F04),
        tertiaryContainer = Color(0xFF534519), onTertiaryContainer = Color(0xFFF7E0A5),
        background = Color(0xFF160F0C), onBackground = Color(0xFFEEE0DA),
        surface = Color(0xFF160F0C), onSurface = Color(0xFFEEE0DA),
        surfaceVariant = Color(0xFF4E3D37), onSurfaceVariant = Color(0xFFD5C1B9),
        surfaceContainerLowest = Color(0xFF0E0907), surfaceContainerLow = Color(0xFF1E1613),
        surfaceContainer = Color(0xFF251C18), surfaceContainerHigh = Color(0xFF2F2521),
        surfaceContainerHighest = Color(0xFF3A2F2A), outline = Color(0xFF9E8B83), outlineVariant = Color(0xFF504039),
        inverseSurface = Color(0xFFEEE0DA), inverseOnSurface = Color(0xFF322824), inversePrimary = Color(0xFFB43E0E)
    )
    AccentPreset.Lagoon -> darkColorScheme(
        primary = Color(0xFF70D7EE), onPrimary = Color(0xFF003642),
        primaryContainer = Color(0xFF004E5F), onPrimaryContainer = Color(0xFFB7EEFF),
        secondary = Color(0xFFB0CBD6), onSecondary = Color(0xFF18343E),
        secondaryContainer = Color(0xFF304B55), onSecondaryContainer = Color(0xFFCBE7F2),
        tertiary = Color(0xFFB5C5FF), onTertiary = Color(0xFF1C2F60),
        tertiaryContainer = Color(0xFF344678), onTertiaryContainer = Color(0xFFDCE1FF),
        background = Color(0xFF0B1316), onBackground = Color(0xFFDEE7EB),
        surface = Color(0xFF0B1316), onSurface = Color(0xFFDEE7EB),
        surfaceVariant = Color(0xFF3A494E), onSurfaceVariant = Color(0xFFBCCAD0),
        surfaceContainerLowest = Color(0xFF070D0F), surfaceContainerLow = Color(0xFF121C20),
        surfaceContainer = Color(0xFF172226), surfaceContainerHigh = Color(0xFF212C31),
        surfaceContainerHighest = Color(0xFF2B373C), outline = Color(0xFF869499), outlineVariant = Color(0xFF3C4B50),
        inverseSurface = Color(0xFFDEE7EB), inverseOnSurface = Color(0xFF243236), inversePrimary = Color(0xFF0E7490)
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
val LocalHasNavRail = staticCompositionLocalOf { false }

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
    val displayScale = if (style == AppFontStyle.Mono) 0.80f else 1f
    val titleScale = if (style == AppFontStyle.Mono) 0.86f else 1f
    val bodyScale = if (style == AppFontStyle.Mono) 0.90f else 1f
    return Typography(
        displayLarge = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = (57f * displayScale).sp, lineHeight = (60f * displayScale).sp, letterSpacing = (-1.1).sp, fontFeatureSettings = "tnum"),
        displayMedium = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = (44f * displayScale).sp, lineHeight = (48f * displayScale).sp, letterSpacing = (-0.7).sp, fontFeatureSettings = "tnum"),
        displaySmall = TextStyle(fontFamily = display, fontWeight = FontWeight.SemiBold, fontSize = (36f * displayScale).sp, lineHeight = (40f * displayScale).sp, letterSpacing = (-0.4).sp, fontFeatureSettings = "tnum"),
        headlineLarge = TextStyle(fontFamily = display, fontWeight = FontWeight.SemiBold, fontSize = (32f * displayScale).sp, lineHeight = (36f * displayScale).sp, letterSpacing = (-0.25).sp),
        headlineMedium = TextStyle(fontFamily = display, fontWeight = FontWeight.SemiBold, fontSize = (26f * displayScale).sp, lineHeight = (32f * displayScale).sp, letterSpacing = (-0.15).sp),
        headlineSmall = TextStyle(fontFamily = display, fontWeight = FontWeight.SemiBold, fontSize = (22f * displayScale).sp, lineHeight = (28f * displayScale).sp),
        titleLarge = TextStyle(fontFamily = display, fontWeight = FontWeight.SemiBold, fontSize = (20f * titleScale).sp, lineHeight = (26f * titleScale).sp),
        titleMedium = TextStyle(fontFamily = body, fontWeight = FontWeight.SemiBold, fontSize = (16f * titleScale).sp, lineHeight = (22f * titleScale).sp, letterSpacing = 0.05.sp),
        titleSmall = TextStyle(fontFamily = body, fontWeight = FontWeight.SemiBold, fontSize = (14f * titleScale).sp, lineHeight = (20f * titleScale).sp, letterSpacing = 0.05.sp),
        bodyLarge = TextStyle(fontFamily = body, fontWeight = FontWeight.Normal, fontSize = (15f * bodyScale).sp, lineHeight = 22.sp, letterSpacing = 0.1.sp),
        bodyMedium = TextStyle(fontFamily = body, fontWeight = FontWeight.Normal, fontSize = (14f * bodyScale).sp, lineHeight = 20.sp, letterSpacing = 0.15.sp),
        bodySmall = TextStyle(fontFamily = body, fontWeight = FontWeight.Normal, fontSize = (12f * bodyScale).sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
        labelLarge = TextStyle(fontFamily = body, fontWeight = FontWeight.SemiBold, fontSize = (14f * bodyScale).sp, lineHeight = 18.sp, letterSpacing = 0.1.sp),
        labelMedium = TextStyle(fontFamily = body, fontWeight = FontWeight.SemiBold, fontSize = (12f * bodyScale).sp, lineHeight = 16.sp, letterSpacing = 0.3.sp),
        labelSmall = TextStyle(fontFamily = body, fontWeight = FontWeight.Medium, fontSize = (11f * bodyScale).sp, lineHeight = 14.sp, letterSpacing = 0.3.sp)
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
