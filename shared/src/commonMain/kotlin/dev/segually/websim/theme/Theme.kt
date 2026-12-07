package dev.segually.websim.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.segually.websim.resources.Res
import dev.segually.websim.resources.comic_neue_bold
import org.jetbrains.compose.resources.Font

/** Design tokens read from websim.com (Tailwind palette + the site's own values). */
object WsColors {
    val White = Color(0xFFFFFFFF)
    val Body = Color(0xFF1C2024)
    val Zinc100 = Color(0xFFF4F4F5)
    val Gray100 = Color(0xFFF3F4F6)
    val Gray200 = Color(0xFFE5E7EB)
    val Gray300 = Color(0xFFD1D5DB)
    val Gray400 = Color(0xFF9CA3AF)
    val Gray500 = Color(0xFF6B7280)
    val Gray600 = Color(0xFF4B5563)
    val Gray800 = Color(0xFF1F2937)
    val Gray900 = Color(0xFF111827)
    val Blue100 = Color(0xFFDBEAFE)
    val Blue500 = Color(0xFF3B82F6)
    val Blue700 = Color(0xFF1D4ED8)
    val Red500 = Color(0xFFEF4444)
    val Yellow400 = Color(0xFFFACC15)
    val Green500 = Color(0xFF22C55E)

    val GoogleBlue = Color(0xFF4285F4)
    val GoogleRed = Color(0xFFEA4335)
    val GoogleYellow = Color(0xFFFBBC05)
    val GoogleGreen = Color(0xFF34A853)

    val AuthButtonBorder = Color(0xFFD3D3D3)
    val AuthButtonText = Color(0xFF808080)
    val Overlay = Color(0x80000000)
    val StatPill = Color(0xA6000000)
}


/**
 * Semantic palette. Values are the computed styles of websim.com in its light and dark
 * (`prefers-color-scheme`) modes; the app follows the system setting like the site does.
 */
@Immutable
class WsPalette(
    val dark: Boolean,
    val page: Color,
    val header: Color,
    val divider: Color,
    val text: Color,
    val title: Color,
    val titleStrong: Color,
    val muted: Color,
    val placeholder: Color,
    val searchBg: Color,
    val searchBorder: Color,
    val thumbBg: Color,
    val thumbBorder: Color,
    val heroBorder: Color,
    val heroSideBorder: Color,
    val avatarBorder: Color,
    val link: Color,
    val hotBg: Color,
    val hotText: Color,
    val hotIcon: Color,
    val navBg: Color,
    val navBorder: Color,
    val navActiveBg: Color,
    val navActiveIcon: Color,
    val navIcon: Color,
    val dialogBg: Color,
    val dialogBorder: Color,
    val dialogTitle: Color,
    val providerBg: Color,
    val providerBorder: Color,
    val providerText: Color,
    val terms: Color,
    val headerWordmark: List<Color>,
    val loginWordmark: List<Color>,
)

val LightPalette = WsPalette(
    dark = false,
    page = WsColors.White, header = WsColors.White, divider = WsColors.Gray200,
    text = WsColors.Body, title = WsColors.Gray800, titleStrong = WsColors.Gray900,
    muted = WsColors.Gray500, placeholder = WsColors.Gray400,
    searchBg = WsColors.Gray100, searchBorder = WsColors.Gray300,
    thumbBg = WsColors.Gray100, thumbBorder = WsColors.Gray300,
    heroBorder = WsColors.Gray300, heroSideBorder = WsColors.Gray300.copy(alpha = 0.6f),
    avatarBorder = WsColors.Gray200, link = WsColors.Blue500,
    hotBg = WsColors.Blue100, hotText = WsColors.Blue700, hotIcon = WsColors.Blue500,
    navBg = WsColors.Zinc100, navBorder = WsColors.Gray200,
    navActiveBg = WsColors.Gray300, navActiveIcon = WsColors.Gray900, navIcon = WsColors.Gray600,
    dialogBg = WsColors.White, dialogBorder = WsColors.Gray200.copy(alpha = 0.5f), dialogTitle = WsColors.Gray900,
    providerBg = WsColors.White, providerBorder = WsColors.AuthButtonBorder, providerText = WsColors.AuthButtonText,
    terms = WsColors.Gray500,
    headerWordmark = listOf(WsColors.Blue500, WsColors.Red500, WsColors.Yellow400, WsColors.Blue500, WsColors.Green500, WsColors.Red500),
    loginWordmark = listOf(WsColors.GoogleBlue, WsColors.GoogleRed, WsColors.GoogleYellow, WsColors.GoogleBlue, WsColors.GoogleGreen, WsColors.GoogleRed),
)

private val Neutral900 = Color(0xFF171717)
private val Neutral800 = Color(0xFF262626)
private val Neutral700 = Color(0xFF404040)
private val Yellow200 = Color(0xFFFEF08A)
private val Teal200 = Color(0xFF99F6E4)
private val Blue300 = Color(0xFF93C5FD)
private val Blue400 = Color(0xFF60A5FA)
private val Pink300 = Color(0xFFF9A8D4)
private val Sky400 = Color(0xFF38BDF8)

val DarkPalette = WsPalette(
    dark = true,
    page = Neutral900, header = Neutral900, divider = Color(0xFF374151),
    text = Color(0xFFEDEEF0), title = Color(0xFFF3F4F6), titleStrong = Color.White,
    muted = WsColors.Gray400, placeholder = WsColors.Gray400,
    searchBg = Neutral800, searchBorder = Neutral700,
    thumbBg = Neutral900, thumbBorder = Neutral700,
    heroBorder = Color(0xFF525252), heroSideBorder = Neutral700,
    avatarBorder = Neutral700, link = Blue400,
    hotBg = Color(0xFF1E3A8A).copy(alpha = 0.3f), hotText = Blue300, hotIcon = Blue400,
    navBg = Color(0xFF0F0F0F), navBorder = Color.White.copy(alpha = 0.2f),
    navActiveBg = Color(0xFF242424), navActiveIcon = Color.White.copy(alpha = 0.8f), navIcon = Color.White.copy(alpha = 0.6f),
    dialogBg = Neutral900, dialogBorder = Color(0xFFFAFAFA).copy(alpha = 0.2f), dialogTitle = Color(0xFFF9FAFB),
    providerBg = Neutral800, providerBorder = Color.Transparent, providerText = Color(0xFFF5F5F5),
    terms = WsColors.Gray500,
    headerWordmark = listOf(Yellow200, Teal200, Blue300, Yellow200, Pink300, Teal200),
    loginWordmark = listOf(Yellow200, Teal200, Sky400, Yellow200, Pink300, Teal200),
)

val LocalWsPalette = staticCompositionLocalOf { LightPalette }

object WsTheme {
    val colors: WsPalette
        @Composable @ReadOnlyComposable get() = LocalWsPalette.current
}

/** Radii used across the site (Tailwind with a 0.3rem base radius). */
object WsRadius {
    val Default = androidx.compose.ui.unit.Dp(4.8f)
    val Carousel = androidx.compose.ui.unit.Dp(2.8f)
    val Card = androidx.compose.ui.unit.Dp(8f)
    val AuthButton = androidx.compose.ui.unit.Dp(4f)
}

private val CssLineHeight = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

/**
 * Text style matching CSS `font-size/line-height` + weight + letter-spacing in em.
 * Body text uses the platform sans (Roboto on Android): the site's stack is
 * `Inter, -apple-system, ..., Roboto`, and Inter is not shipped by the site.
 */
@Composable
fun wsText(
    size: Float,
    lineHeight: Float,
    weight: Int = 400,
    color: Color = Color.Unspecified,
    letterSpacingEm: Float = 0f,
    family: FontFamily? = null,
    textAlign: TextAlign = TextAlign.Unspecified,
) = TextStyle(
    color = if (color.isSpecified) color else WsTheme.colors.text,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    fontWeight = FontWeight(weight),
    letterSpacing = letterSpacingEm.em,
    fontFamily = family,
    textAlign = textAlign,
    lineHeightStyle = CssLineHeight,
)

/** The wordmark face. The site uses Comic Sans MS Bold; Comic Neue (OFL) is the free stand-in. */
@Composable
fun wordmarkFontFamily(): FontFamily = FontFamily(Font(Res.font.comic_neue_bold, FontWeight.Bold))

/** The Settings theme select: "auto" (system), "light" or "dark". Held in memory only. */
object ThemeChoice {
    var mode: String by androidx.compose.runtime.mutableStateOf("auto")
}
