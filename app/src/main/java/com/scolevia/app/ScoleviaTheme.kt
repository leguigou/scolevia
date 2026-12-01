package com.scolevia.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val Light = lightColorScheme(
    primary = Color(0xFF096653),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFBFE9DA),
    onPrimaryContainer = Color(0xFF0B3B30),
    secondaryContainer = Color(0xFFDCEFEA),
    onSecondaryContainer = Color(0xFF20594D),
    surface = Color(0xFFF3F8F5),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFCFEFD),
    surfaceContainer = Color(0xFFEAF4EF),
    surfaceContainerHigh = Color(0xFFD9F0E7),
    surfaceVariant = Color(0xFFE2EDE8),
    onSurface = Color(0xFF132D27),
    onSurfaceVariant = Color(0xFF48635B),
    outline = Color(0xFF6D857B),
    outlineVariant = Color(0xFFD0E4DC),
    errorContainer = Color(0xFFFBE4E5),
    onErrorContainer = Color(0xFF822D3D),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF42E1D2),
    onPrimary = Color(0xFF062F32),
    primaryContainer = Color(0xFF0E666D),
    onPrimaryContainer = Color(0xFFF1FFFE),
    secondaryContainer = Color(0xFF153C4A),
    onSecondaryContainer = Color(0xFFA8EDE6),
    surface = Color(0xFF0B2134),
    surfaceContainerLowest = Color(0xFF081C2D),
    surfaceContainerLow = Color(0xFF10293D),
    surfaceContainer = Color(0xFF123047),
    surfaceContainerHigh = Color(0xFF1B3B52),
    surfaceVariant = Color(0xFF19374C),
    onSurface = Color(0xFFEBF8FF),
    onSurfaceVariant = Color(0xFFADC6D5),
    outline = Color(0xFF6B8C9C),
    outlineVariant = Color(0xFF2C4E62),
    errorContainer = Color(0xFF482C3D),
    onErrorContainer = Color(0xFFFFC7CC),
)

internal enum class ThemeMode(val label: String) {
    System("Système"),
    Forest("Menthe et forêt"),
    Midnight("Bleu nuit et turquoise"),
}

internal data class BrandColors(
    val header: Color,
    val onHeader: Color,
    val headerDetail: Color,
    val waveBack: Color,
    val waveFront: Color,
    val bird: Color,
)

private val ForestBrand = BrandColors(
    header = Color(0xFF064B41),
    onHeader = Color(0xFFF5FFFC),
    headerDetail = Color(0xFFC7E9DE),
    waveBack = Color(0xFF0B806D),
    waveFront = Color(0xFF41BFA1),
    bird = Color(0xFFA3F3DF),
)

private val MidnightBrand = BrandColors(
    header = Color(0xFF06192C),
    onHeader = Color(0xFFF2FBFF),
    headerDetail = Color(0xFFBBDBE7),
    waveBack = Color(0xFF0A5266),
    waveFront = Color(0xFF078590),
    bird = Color(0xFF42E1D2),
)

internal val LocalBrand = staticCompositionLocalOf { ForestBrand }

@OptIn(ExperimentalTextApi::class)
private val Jakarta = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.Bold, FontWeight.ExtraBold).map { weight ->
        Font(R.font.plus_jakarta_sans, weight = weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
    },
)

private val AppTypography = Typography().let { base ->
    Typography(
        headlineLarge = base.headlineLarge.copy(fontFamily = Jakarta, fontWeight = FontWeight.ExtraBold),
        headlineMedium = base.headlineMedium.copy(fontFamily = Jakarta, fontWeight = FontWeight.ExtraBold),
        titleLarge = base.titleLarge.copy(fontFamily = Jakarta, fontWeight = FontWeight.Bold),
        titleMedium = base.titleMedium.copy(fontFamily = Jakarta, fontWeight = FontWeight.Bold),
        bodyLarge = base.bodyLarge.copy(fontFamily = Jakarta),
        bodyMedium = base.bodyMedium.copy(fontFamily = Jakarta),
        bodySmall = base.bodySmall.copy(fontFamily = Jakarta),
        labelLarge = base.labelLarge.copy(fontFamily = Jakarta, fontWeight = FontWeight.Bold),
    )
}

@Composable
internal fun ScoleviaTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Forest -> false
        ThemeMode.Midnight -> true
    }
    CompositionLocalProvider(LocalBrand provides if (dark) MidnightBrand else ForestBrand) {
        MaterialTheme(
            colorScheme = if (dark) Dark else Light,
            typography = AppTypography,
            shapes = Shapes(
                small = RoundedCornerShape(10.dp),
                medium = RoundedCornerShape(16.dp),
                large = RoundedCornerShape(24.dp),
            ),
            content = content,
        )
    }
}
