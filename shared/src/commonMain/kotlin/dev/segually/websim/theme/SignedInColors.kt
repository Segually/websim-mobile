package dev.segually.websim.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

/** Extra tokens for the signed-in UI, from computed styles of websim.com (light / dark). */
@Immutable
class WsSignedInColors(
    val railBg: Color,
    val railBorder: Color,
    val railIcon: Color,
    val badge: Color,
    val badgeBorder: Color,
    val segBg: Color,
    val segBorder: Color,
    val segIndicatorBg: Color,
    val segActive: Color,
    val segInactive: Color,
    val chipBg: Color,
    val chipBorder: Color,
    val chipText: Color,
    val chipIcon: Color,
    val chipSelBg: Color,
    val chipSelBorder: Color,
    val chipSelText: Color,
    val chipSelIcon: Color,
    val blog: Color,
    val menuBgDesktop: Color,
    val menuBgMobile: Color,
    val menuBorderMobile: Color,
    val menuText: Color,
    val menuIcon: Color,
    val menuSub: Color,
)

private val Badge = Color(0xFFE5484D)
private val Blue500 = Color(0xFF3B82F6)

val LightSignedIn = WsSignedInColors(
    railBg = Color.White, railBorder = Color(0xFFE5E7EB), railIcon = Color(0xFF4B5563),
    badge = Badge, badgeBorder = Color.White.copy(alpha = 0.25f),
    segBg = Color(0xFFF3F4F6), segBorder = Color(0xFFD1D5DB), segIndicatorBg = Color.White,
    segActive = Color(0xFF2563EB), segInactive = Color(0xFF6B7280),
    chipBg = Color(0xFFF3F4F6), chipBorder = Color(0xFFD1D5DB), chipText = Color(0xFF374151), chipIcon = Color(0xFF9CA3AF),
    chipSelBg = Color(0xFFDBEAFE), chipSelBorder = Blue500, chipSelText = Color(0xFF1D4ED8), chipSelIcon = Blue500,
    blog = Color(0xFF4B5563),
    menuBgDesktop = Color.White, menuBgMobile = Color.White, menuBorderMobile = Color(0xFFE5E7EB),
    menuText = Color(0xFF111827), menuIcon = Color(0xFF4B5563), menuSub = Color(0xFF6B7280),
)

val DarkSignedIn = WsSignedInColors(
    railBg = Color(0xFF0F0F0F), railBorder = Color.White.copy(alpha = 0.2f), railIcon = Color.White.copy(alpha = 0.6f),
    badge = Badge, badgeBorder = Color.White.copy(alpha = 0.25f),
    segBg = Color(0xFF262626).copy(alpha = 0.7f), segBorder = Color(0xFF404040), segIndicatorBg = Color(0xFF171717),
    segActive = Color(0xFF60A5FA), segInactive = Color(0xFF9CA3AF),
    chipBg = Color(0xFF262626), chipBorder = Color(0xFF525252), chipText = Color(0xFFD1D5DB), chipIcon = Color(0xFF6B7280),
    chipSelBg = Color(0xFF1E3A8A).copy(alpha = 0.3f), chipSelBorder = Color(0xFF3B82F6), chipSelText = Color(0xFF93C5FD), chipSelIcon = Color(0xFF60A5FA),
    blog = Color(0xFF9CA3AF),
    menuBgDesktop = Color(0xFF18191B), menuBgMobile = Color(0xFF171717), menuBorderMobile = Color.White.copy(alpha = 0.2f),
    menuText = Color.White.copy(alpha = 0.9f), menuIcon = Color.White.copy(alpha = 0.7f), menuSub = Color.White.copy(alpha = 0.6f),
)

val WsTheme.signedIn: WsSignedInColors
    @Composable @ReadOnlyComposable get() = if (colors.dark) DarkSignedIn else LightSignedIn
