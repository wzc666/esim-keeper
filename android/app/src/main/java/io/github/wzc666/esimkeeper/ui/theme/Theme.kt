package io.github.wzc666.esimkeeper.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.wzc666.esimkeeper.domain.Risk

/**
 * F · 深色座舱。
 * 暗色优先：黑灰画布、白色主操作、细边框、低饱和辅助文字。
 */
object CockpitColors {
    val Canvas = Color(0xFF101113)
    val CanvasDeep = Color(0xFF0B0C0E)
    val Card = Color(0xFF1A1B1E)
    val CardHigh = Color(0xFF232529)
    val Border = Color(0xFF2A2C31)
    val BorderStrong = Color(0xFF3A3C42)
    val Text = Color(0xFFF4F4F4)
    val Muted = Color(0xFF9B9EA4)
    val Red = Color(0xFFFF5A66)
    val Green = Color(0xFF73D7A4)
    val Amber = Color(0xFFF0B35A)
}

private val CockpitDark = darkColorScheme(
    primary = CockpitColors.Text,
    onPrimary = CockpitColors.Canvas,
    primaryContainer = Color(0xFF26282C),
    onPrimaryContainer = CockpitColors.Text,
    inversePrimary = CockpitColors.CanvasDeep,
    secondary = Color(0xFFA5A8AD),
    onSecondary = CockpitColors.Canvas,
    secondaryContainer = CockpitColors.CardHigh,
    onSecondaryContainer = Color(0xFFE8E8E8),
    tertiary = CockpitColors.Red,
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF3A1215),
    onTertiaryContainer = Color(0xFFFFD7D8),
    background = CockpitColors.Canvas,
    onBackground = CockpitColors.Text,
    surface = CockpitColors.Canvas,
    onSurface = CockpitColors.Text,
    surfaceVariant = CockpitColors.Card,
    onSurfaceVariant = CockpitColors.Muted,
    surfaceTint = CockpitColors.Text,
    inverseSurface = CockpitColors.Text,
    inverseOnSurface = CockpitColors.Canvas,
    error = CockpitColors.Red,
    onError = Color(0xFF2A0004),
    errorContainer = Color(0xFF4A1015),
    onErrorContainer = Color(0xFFFFD7D8),
    outline = CockpitColors.BorderStrong,
    outlineVariant = CockpitColors.Border,
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF2C2E33),
    surfaceDim = CockpitColors.CanvasDeep,
    surfaceContainer = CockpitColors.Card,
    surfaceContainerLow = CockpitColors.Card,
    surfaceContainerLowest = CockpitColors.CanvasDeep,
    surfaceContainerHigh = CockpitColors.CardHigh,
    surfaceContainerHighest = Color(0xFF2C2E33),
)

/** 风险色：暗色画布上的高可及版本。 */
object RiskPalette {
    val red = Color(0xFFFF5A66)
    val yellow = CockpitColors.Amber
    val green = CockpitColors.Green
    val gray = CockpitColors.Muted
}

@Composable
fun riskColor(risk: Risk): Color = when (risk) {
    Risk.RED -> RiskPalette.red
    Risk.YELLOW -> RiskPalette.yellow
    Risk.GREEN -> RiskPalette.green
    Risk.GRAY -> RiskPalette.gray
}

/** 风险色实底上的前景。 */
@Composable
fun onRiskColor(risk: Risk): Color = when (risk) {
    Risk.GRAY -> CockpitColors.Canvas
    else -> Color(0xFFFFFFFF)
}

/** 系统无衬线 + 明确字重，贴合深色座舱的仪表风格。 */
private val CockpitTypography = Typography(
    displaySmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 42.sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 17.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp),
)

@Composable
fun EsimTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CockpitDark,
        typography = CockpitTypography,
        content = content,
    )
}
