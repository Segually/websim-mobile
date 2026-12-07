package dev.segually.websim.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import dev.segually.websim.resources.Res
import dev.segually.websim.resources.swirl
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wordmarkFontFamily
import org.jetbrains.compose.resources.painterResource

private class Letter(val ch: String, val rotation: Float, val dyRem: Float)

// Per-letter rotate()/translateY() taken from the site's inline styles.
private val letters = listOf(
    Letter("w", 0f, 0f),
    Letter("e", 5f, -0.2f),
    Letter("b", -5f, 0.1f),
    Letter("s", 10f, -0.1f),
    Letter("i", -10f, 0.2f),
    Letter("m", 5f, -0.1f),
)


/** The multicolour "websim" wordmark: bold comic face, each letter nudged and rotated. */
@Composable
fun Wordmark(
    sizeDp: Float,
    lineHeightDp: Float,
    letterSpacingEm: Float,
    colors: List<Color>,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val family = wordmarkFontFamily()
    // A logo, not body text: sized in dp so the system font scale can't distort it next to the swirl.
    val size = with(density) { sizeDp.dp.toSp() }
    val lineHeight = with(density) { lineHeightDp.dp.toSp() }
    val shadowPx = 0.04f * sizeDp * density.density
    Row(modifier, horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
        letters.forEachIndexed { i, l ->
            BasicText(
                text = l.ch,
                style = TextStyle(
                    color = colors[i],
                    fontSize = size,
                    lineHeight = lineHeight,
                    fontWeight = FontWeight.Bold,
                    fontFamily = family,
                    letterSpacing = letterSpacingEm.em,
                    shadow = Shadow(Color(0x40000000), Offset(shadowPx, shadowPx), shadowPx * 2f),
                ),
                modifier = Modifier.graphicsLayer {
                    rotationZ = l.rotation
                    translationY = l.dyRem * 16f * density.density
                },
            )
        }
    }
}

/** Header brand: swirl logo + wordmark (24px, 0.1em spacing). */
@Composable
fun BrandLockup(modifier: Modifier = Modifier) {
    Row(modifier.height(41.19.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Image(painterResource(Res.drawable.swirl), contentDescription = "websim", modifier = Modifier.size(32.dp).clip(androidx.compose.foundation.shape.CircleShape))
        Wordmark(24f, 36f, 0.1f, WsTheme.colors.headerWordmark)
    }
}
