package dev.segually.websim.ui.screens

import dev.segually.websim.ui.components.popIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.alpha
import com.composables.icons.lucide.X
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

/**
 * The "…" on a comment or post, as the site's: Pin/Unpin (the project's creator, on the project page), Copy link, Delete (the
 * comment's author or the project's creator) and Report (anyone else's comment).
 */
@Composable
internal fun CommentMenu(comment: ApiComment, services: AppServices, creatorId: String? = null, onPin: ((Boolean) -> Unit)? = null) {
    val c = WsTheme.colors
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var open by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    val mine = services.userId != null && comment.author?.id == services.userId
    val isCreator = services.userId != null && creatorId == services.userId
    val canPin = isCreator && onPin != null && comment.parentCommentId == null
    val canDelete = mine || isCreator
    val menuBg = if (c.dark) Color(0xFF1B1B1D) else Color.White
    Box {
        Box(Modifier.size(24.dp).tapNoRipple { open = true }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.Ellipsis, 16.dp, c.text) }
        if (open) dev.segually.websim.ui.components.AnchoredPopup(dev.segually.websim.ui.components.MenuSide.End, { open = false }) {
            val shape = RoundedCornerShape(8.dp)
            Column(Modifier.popIn().width(180.dp).shadow(10.dp, shape).clip(shape).background(menuBg).border(1.dp, if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB), shape).padding(4.dp)) {
                if (canPin) Item(if (comment.pinned) "Unpin" else "Pin", c.text) { open = false; onPin?.invoke(!comment.pinned) }
                Item("Copy link", c.text) {
                    open = false
                    val pid = comment.projectId
                    clipboard.setText(AnnotatedString("https://websim.com/p/$pid?comment=${comment.id}"))
                    services.showToast("Comment link copied to clipboard")
                }
                if (canDelete) Item("Delete", Color(0xFFEF4444)) {
                    open = false
                    val pid = comment.projectId
                    if (pid != null) {
                        services.deletedComments += comment.id
                        services.appScope.launch {
                            runCatching { services.api.deleteComment(pid, comment.id) }
                                .onFailure { services.deletedComments -= comment.id; services.showToast("Couldn't delete comment") }
                        }
                    }
                }
                if (!mine) Item("Report", c.text) { open = false; reporting = true }
            }
        }
    }
    if (reporting) Dialog(onDismissRequest = { reporting = false }) {
        val shape = RoundedCornerShape(12.dp)
        Column(Modifier.popIn().width(320.dp).clip(shape).background(menuBg).padding(16.dp)) {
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

/** The site's "Report <title>" dialog: pick a reason (radio list), then Report (disabled until one is chosen). */
@Composable
internal fun ReportProjectDialog(project: dev.segually.websim.data.ApiProject, services: AppServices, onDismiss: () -> Unit) {
    val c = WsTheme.colors
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf<String?>(null) }
    val shape = RoundedCornerShape(12.dp)
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.popIn().width(450.dp).clip(shape).background(if (c.dark) Color(0xFF1B1B1D) else Color.White).padding(24.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                BasicText("Report ${project.title?.takeIf { it.isNotBlank() } ?: "Untitled"}", modifier = Modifier.weight(1f), style = wsText(18f, 24f, 700, c.titleStrong))
                Box(Modifier.size(20.dp).tapNoRipple(onDismiss), contentAlignment = Alignment.Center) { LucideIcon(Lucide.X, 16.dp, c.text) }
            }
            BasicText("Please select a reason for reporting this project.", modifier = Modifier.padding(top = 4.dp, bottom = 12.dp), style = wsText(14f, 20f, 400, c.muted))
            ReportReasons.forEach { (key, label) ->
                Row(Modifier.fillMaxWidth().tapNoRipple { reason = key }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(20.dp).border(1.dp, if (reason == key) Color(0xFF3E63DD) else Color(0xFF9CA3AF), CircleShape), contentAlignment = Alignment.Center) {
                        if (reason == key) Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFF3E63DD)))
                    }
                    BasicText(label, modifier = Modifier.padding(start = 12.dp), style = wsText(16f, 24f, 400, c.text))
                }
            }
            val ready = reason != null
            Box(
                Modifier.padding(top = 24.dp).fillMaxWidth().height(40.dp).clip(RoundedCornerShape(6.dp))
                    .background(if (ready) Color(0xFF3E63DD) else if (c.dark) Color(0xFF262626) else Color(0xFFF0F0F3))
                    .tapNoRipple {
                        val r = reason ?: return@tapNoRipple
                        onDismiss()
                        scope.launch {
                            runCatching { services.api.reportProject(project.id, r) }
                                .onSuccess { services.showToast("Report submitted") }
                                .onFailure { services.showToast("Failed to submit report. Please try again later.") }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) { BasicText("Report", style = wsText(15f, 22f, 500, if (ready) Color.White else Color(0xFF9CA3AF))) }
        }
    }
}
