package dev.segually.websim.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Bell
import com.composables.icons.lucide.House
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.SquarePlus
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.WsRadius
import dev.segually.websim.ui.LucideIcon

@Composable
private fun NavItem(icon: ImageVector, active: Boolean) {
    val c = WsTheme.colors
    Box(
        Modifier.size(56.dp).clip(RoundedCornerShape(WsRadius.Default)).then(if (active) Modifier.background(c.navActiveBg) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        LucideIcon(icon, 28.dp, if (active) c.navActiveIcon else c.navIcon, strokeWidth = 1.5f)
    }
}

/** Portrait bottom bar: Home / Create / Notifications. */
@Composable
fun BottomNav(bottomInset: Dp, modifier: Modifier = Modifier) {
    val c = WsTheme.colors
    Column(modifier.fillMaxWidth().background(c.navBg)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.navBorder))
        Row(Modifier.fillMaxWidth().height(56.dp), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
            NavItem(Lucide.House, active = true)
            NavItem(Lucide.SquarePlus, active = false)
            NavItem(Lucide.Bell, active = false)
        }
        Spacer(Modifier.height(bottomInset))
    }
}
