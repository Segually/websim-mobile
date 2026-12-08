package dev.segually.websim.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.segually.websim.theme.WsTheme

/**
 * Placeholders shown while content loads (the real items are only created once their data is in): plain grey shapes that
 * pulse together, laid out like what will replace them, so nothing jumps when it arrives.
 */
@Composable
private fun pulse(): Float {
    val t = rememberInfiniteTransition(label = "skeleton")
    val a by t.animateFloat(0.55f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "alpha")
    return a
}

@Composable
fun SkeletonBlock(modifier: Modifier, shape: Shape = RoundedCornerShape(4.dp)) {
    val bone = if (WsTheme.colors.dark) Color(0xFF27272A) else Color(0xFFE4E4E7)
    Box(modifier.alpha(pulse()).clip(shape).background(bone))
}

/** One comment: avatar, name bar, two text lines and two small pills (the reaction row). */
@Composable
fun CommentSkeleton(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SkeletonBlock(Modifier.size(32.dp), CircleShape)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SkeletonBlock(Modifier.fillMaxWidth(0.35f).height(12.dp))
            SkeletonBlock(Modifier.fillMaxWidth(0.95f).height(10.dp))
            SkeletonBlock(Modifier.fillMaxWidth(0.7f).height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SkeletonBlock(Modifier.width(40.dp).height(20.dp), CircleShape)
                SkeletonBlock(Modifier.width(40.dp).height(20.dp), CircleShape)
            }
        }
    }
}

/** A project card: 16:9 thumbnail, then avatar circle with title and handle bars. */
@Composable
fun ProjectCardSkeleton(modifier: Modifier = Modifier, avatar: Dp = 32.dp) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SkeletonBlock(Modifier.fillMaxWidth().aspectRatio(16 / 9f), RoundedCornerShape(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            SkeletonBlock(Modifier.size(avatar), CircleShape)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SkeletonBlock(Modifier.fillMaxWidth(0.8f).height(12.dp))
                SkeletonBlock(Modifier.fillMaxWidth(0.5f).height(10.dp))
            }
        }
    }
}

/** Rows of [ProjectCardSkeleton] laid out like the feed grid ([columns] per row, [gap] between). */
@Composable
fun ProjectGridSkeleton(columns: Int, rows: Int = 3, gap: Dp = 16.dp, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        repeat(rows) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                repeat(columns) { ProjectCardSkeleton(Modifier.weight(1f)) }
            }
        }
    }
}

/** Fills a project's frame until its page has loaded. */
@Composable
fun PlayerSkeleton(modifier: Modifier = Modifier) {
    val bg = if (WsTheme.colors.dark) Color(0xFF111113) else Color(0xFFF4F4F5)
    Box(modifier.background(bg)) { SkeletonBlock(Modifier.fillMaxSize(), RoundedCornerShape(0.dp)) }
}
