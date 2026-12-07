package dev.segually.websim.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp

/** Lucide icons are drawn with a 2px stroke; the site's bottom nav uses 1.5, so re-stroke a vector. */
fun ImageVector.withStrokeWidth(width: Float): ImageVector = restyled(width, false)

/** [withStrokeWidth] plus `fill="currentColor"` on every path (the site's liked heart). */
fun ImageVector.restyled(width: Float, fill: Boolean): ImageVector {
    val b = ImageVector.Builder(
        name = name,
        defaultWidth = defaultWidth,
        defaultHeight = defaultHeight,
        viewportWidth = viewportWidth,
        viewportHeight = viewportHeight,
        tintColor = tintColor,
        tintBlendMode = tintBlendMode,
        autoMirror = autoMirror,
    )
    fun copy(node: VectorNode) {
        when (node) {
            is VectorPath -> b.addPath(
                pathData = node.pathData,
                pathFillType = node.pathFillType,
                name = node.name,
                fill = if (fill) SolidColor(Color.Black) else node.fill,
                fillAlpha = node.fillAlpha,
                stroke = node.stroke,
                strokeAlpha = node.strokeAlpha,
                strokeLineWidth = if (node.stroke != null) width else node.strokeLineWidth,
                strokeLineCap = node.strokeLineCap,
                strokeLineJoin = node.strokeLineJoin,
                strokeLineMiter = node.strokeLineMiter,
            )
            is VectorGroup -> {
                b.addGroup(
                    name = node.name,
                    rotate = node.rotation,
                    pivotX = node.pivotX,
                    pivotY = node.pivotY,
                    scaleX = node.scaleX,
                    scaleY = node.scaleY,
                    translationX = node.translationX,
                    translationY = node.translationY,
                    clipPathData = node.clipPathData,
                )
                node.forEach { copy(it) }
                b.clearGroup()
            }
        }
    }
    root.forEach { copy(it) }
    return b.build()
}

/** Draws a Lucide (or any monochrome) vector tinted [color] at [size]. */
@Composable
fun LucideIcon(icon: ImageVector, size: Dp, color: Color, strokeWidth: Float? = null, modifier: Modifier = Modifier, filled: Boolean = false) {
    val v = if (strokeWidth != null || filled) remember(icon, strokeWidth, filled) { icon.restyled(strokeWidth ?: 2f, filled) } else icon
    Image(
        painter = rememberVectorPainter(v),
        contentDescription = null,
        colorFilter = ColorFilter.tint(color),
        modifier = modifier.size(size),
    )
}

private fun vector(name: String, viewport: Float, build: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(name, Dp(viewport), Dp(viewport), viewport, viewport).apply(build).build()

private fun ImageVector.Builder.fillPath(d: String, color: Color) =
    addPath(PathParser().parsePathString(d).toNodes(), fill = SolidColor(color))

/** Icons the site draws inline (not from Lucide). */
object WsIcons {
    /** Stat-pill play triangle (`polygon 5,3 19,12 5,21`). */
    val PlaySmall: ImageVector by lazy {
        vector("PlaySmall", 24f) { fillPath("M5 3L19 12L5 21Z", Color.Black) }
    }

    /** Stat-pill heart. */
    val Heart: ImageVector by lazy {
        vector("Heart", 24f) {
            fillPath(
                "M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z",
                Color.Black,
            )
        }
    }

    /** `lucide-play` as the site renders it on the Play button: filled, with a 2px round stroke. */
    val PlayFilled: ImageVector by lazy {
        vector("PlayFilled", 24f) {
            addPath(
                PathParser().parsePathString("M6 3L20 12L6 21Z").toNodes(),
                fill = SolidColor(Color.Black),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }

    /** The site's CreditsIcon (filled diamond). */
    val Credits: ImageVector by lazy {
        vector("Credits", 24f) { fillPath("M12 22L6 12L12 2L18 12Z", Color.Black) }
    }

    val Google: ImageVector by lazy { multiColor("Google", GlyphData.google) }
    val Discord: ImageVector by lazy { multiColor("Discord", GlyphData.discord) }

    private fun multiColor(name: String, paths: List<Pair<String, Long>>) =
        vector(name, 48f) { paths.forEach { (d, c) -> fillPath(d, Color(c)) } }
}

/** Draws a multi-colour glyph without tinting. */
@Composable
fun GlyphImage(icon: ImageVector, size: Dp, modifier: Modifier = Modifier) {
    Image(painter = rememberVectorPainter(icon), contentDescription = null, modifier = modifier.size(size))
}
