package dev.segually.websim.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import com.composables.icons.lucide.Ellipsis
import com.composables.icons.lucide.Lucide
import dev.segually.websim.data.ApiComment
import dev.segually.websim.data.AppServices
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.components.tapNoRipple
import kotlinx.coroutines.launch

/** The site's report reasons (`W9` in its bundle, hidden ones left out). */
private val ReportReasons = listOf(
    "multiplayer" to "Player content is inappropriate",
    "violent" to "Violent or repulsive content",
    "hateful" to "Hateful or abusive content",
    "harassment" to "Harassment or bullying",
    "harmful" to "Harmful or dangerous acts",
    "misinformation" to "Misinformation",
    "minor" to "Minor abuse",
    "terrorism" to "Promotes terrorism",
)

/** The "…" on a comment or post: copy link, report (others') or delete (own). */
@Composable
internal fun CommentMenu(comment: ApiComment, services: AppServices) {
    val c = WsTheme.colors
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var open by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    val mine = services.userId != null && comment.author?.id == services.userId
    val menuBg = if (c.dark) Color(0xFF1B1B1D) else Color.White
    Box {
        Box(Modifier.size(24.dp).tapNoRipple { open = true }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.Ellipsis, 16.dp, c.text) }
        if (open) Popup(alignment = Alignment.TopEnd, offset = IntOffset(0, 30), onDismissRequest = { open = false }) {
            val shape = RoundedCornerShape(8.dp)
            Column(Modifier.width(180.dp).shadow(10.dp, shape).clip(shape).background(menuBg).border(1.dp, if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB), shape).padding(4.dp)) {
                Item("Copy link", c.text) {
                    open = false
                    val pid = comment.projectId
                    clipboard.setText(AnnotatedString("https://websim.com/p/$pid?comment=${comment.id}"))
                    services.showToast("Comment link copied to clipboard")
                }
                if (mine) Item("Delete", Color(0xFFEF4444)) {
                    open = false
                    scope.launch {
                        val pid = comment.projectId ?: return@launch
                        runCatching { services.api.deleteComment(pid, comment.id) }
                            .onSuccess { services.deletedComments += comment.id }
                            .onFailure { services.showToast("Couldn't delete comment") }
                    }
                } else Item("Report", c.text) { open = false; reporting = true }
            }
        }
    }
    if (reporting) Dialog(onDismissRequest = { reporting = false }) {
        val shape = RoundedCornerShape(12.dp)
        Column(Modifier.width(320.dp).clip(shape).background(menuBg).padding(16.dp)) {
            BasicText("Report Comment", style = wsText(18f, 24f, 700, c.titleStrong))
            BasicText("Please select a reason for reporting this comment.", modifier = Modifier.padding(top = 4.dp, bottom = 8.dp), style = wsText(14f, 20f, 400, c.muted))
            ReportReasons.forEach { (key, label) ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).tapNoRipple {
                    reporting = false
                    scope.launch {
                        runCatching { services.api.reportComment(comment.id, key) }
                            .onSuccess { services.showToast("Comment reported") }
                            .onFailure { services.showToast("Failed to report comment") }
                    }
                }.padding(vertical = 10.dp, horizontal = 8.dp)) { BasicText(label, style = wsText(14f, 20f, 400, c.text)) }
            }
        }
    }
}

@Composable
private fun Item(label: String, color: Color, onClick: () -> Unit) {
    BasicText(label, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).tapNoRipple(onClick).padding(horizontal = 12.dp, vertical = 10.dp), style = wsText(14f, 20f, 400, color))
}
