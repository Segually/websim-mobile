package dev.segually.websim.ui.screens

import com.composables.icons.lucide.CircleCheck
import com.composables.icons.lucide.Lucide
import dev.segually.websim.ui.LucideIcon
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.segually.websim.data.ApiException
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.FeedbackCategory
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.components.tapNoRipple
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Radix Themes values measured on the live dialog (light / dark).
private val Accent9 = Color(0xFF3E63DD)
private val Blue9 = Color(0xFF0090FF)

/**
 * "Send Feedback". Desktop: centred 600px Radix dialog (padding 24, radius 12). Mobile: bottom drawer with handle,
 * header, body and footer separated by 1px borders. Posts `POST /feedback`; toasts match the site's strings.
 */
@Composable
fun FeedbackDialog(services: AppServices, mobile: Boolean, onDismiss: () -> Unit) {
    dev.segually.websim.platform.ProjectOverlay.Cover() // an embedded project paints above Compose; step it aside while this is open
    val c = WsTheme.colors
    val dark = c.dark
    val scope = rememberCoroutineScope()
    var category by remember { mutableStateOf(FeedbackCategory.Other) }
    var text by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val ink = if (dark) Color(0xFFEDEEF0) else Color(0xFF1C2024)
    val gray = if (dark) Color(0xFFF1F7FE).copy(alpha = 0.71f) else Color(0xFF000714).copy(alpha = 0.624f)
    val softBg = if (dark) Color(0xFFDDEAF8).copy(alpha = 0.08f) else Color(0xFF000033).copy(alpha = 0.06f)
    val disabledText = if (dark) Color(0xFFF1F7FE).copy(alpha = 0.3f) else Color(0xFF000830).copy(alpha = 0.275f)
    val ring = if (dark) Color(0xFFD9EDFF).copy(alpha = 0.25f) else Color(0xFF00062E).copy(alpha = 0.196f)
    val fieldBg = if (dark) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.85f)
    val placeholder = if (dark) Color(0xFFE5EDFD).copy(alpha = 0.482f) else Color(0xFF00071B).copy(alpha = 0.498f)
    val focusRing = if (dark) Color(0xFF435DB1) else Color(0xFF8DA4EF)
    val divider = if (dark) Color(0xFF374151) else Color(0xFFE5E7EB)
    val canSend = !sending && text.isNotBlank()

    fun submit() {
        if (!canSend) return
        sending = true
        scope.launch {
            val result = runCatching { services.api.sendFeedback(category, text.trim(), "https://websim.com/") }
            sending = false
            result.onSuccess {
                services.showToast("Your response has been submitted. Replies will be sent over email.")
                onDismiss()
            }.onFailure {
                val tooMany = (it as? ApiException)?.status == 429
                services.showToast(if (tooMany) "Too many submissions. Please try again later." else "Failed to submit feedback. Please try again.")
            }
        }
    }

    @Composable
    fun Body() {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BasicText("We'd love to hear your thoughts, suggestions, or report any issues you've encountered.", style = wsText(14f, 20f, 400, gray))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FeedbackCategory.entries.forEach { cat ->
                    Row(Modifier.fillMaxWidth().height(20.dp).tapNoRipple { category = cat }, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val on = category == cat
                        Box(Modifier.size(16.dp).clip(CircleShape).background(if (on) Accent9 else fieldBg).then(if (on) Modifier else Modifier.border(1.dp, ring, CircleShape)), contentAlignment = Alignment.Center) {
                            if (on) Box(Modifier.size(6.dp).clip(CircleShape).background(Color.White))
                        }
                        BasicText(cat.wire, style = wsText(14f, 20f, 400, ink))
                    }
                }
            }
            val shape = RoundedCornerShape(4.dp)
            Box(
                Modifier.fillMaxWidth().height(132.dp).clip(shape).background(fieldBg)
                    .border(1.dp, ring, shape).then(if (focused) Modifier.border(2.dp, focusRing, shape) else Modifier),
            ) {
                BasicTextField(
                    text, { text = it }, enabled = !sending,
                    textStyle = wsText(14f, 20f, 400, ink), cursorBrush = SolidColor(ink),
                    modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp).focusRequester(focus).onFocusChanged { focused = it.isFocused },
                )
                if (text.isEmpty()) BasicText("Share your feedback...", modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp), style = wsText(14f, 20f, 400, placeholder))
            }
        }
    }

    @Composable
    fun Buttons() {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
            Box(Modifier.height(32.dp).clip(RoundedCornerShape(4.dp)).background(softBg).tapNoRipple { if (!sending) onDismiss() }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                BasicText("Cancel", style = wsText(14f, 20f, 500, gray))
            }
            Box(
                Modifier.height(32.dp).clip(RoundedCornerShape(4.dp)).background(if (canSend || sending) Blue9 else softBg).tapNoRipple { submit() }.padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(if (sending) "Submitting..." else "Submit Feedback", style = wsText(14f, 20f, 500, if (canSend || sending) Color.White else disabledText))
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (!mobile) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (dark) 0.6f else 0.4f)).tapNoRipple { if (!sending) onDismiss() })
            val shape = RoundedCornerShape(12.dp)
            Column(
                Modifier.align(Alignment.Center).padding(16.dp).widthIn(max = 600.dp).fillMaxWidth().clip(shape)
                    .background(if (dark) Color(0xFF18191B) else Color.White).tapNoRipple {}.padding(24.dp),
            ) {
                BasicText("Send Feedback", style = wsText(20f, 26f, 700, ink))
                Box(Modifier.height(12.dp))
                Body()
                Box(Modifier.height(16.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(divider))
                Box(Modifier.height(16.dp))
                Buttons()
            }
        } else {
            Box(Modifier.fillMaxSize().tapNoRipple { if (!sending) onDismiss() })
            val shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)
            val sheet = if (dark) Color(0xFF09090B) else Color.White
            val edge = if (dark) Color(0xFF27272A) else Color(0xFFE4E4E7)
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().clip(shape).background(sheet).border(1.dp, edge, shape).tapNoRipple {}) {
                Box(Modifier.padding(top = 8.dp).align(Alignment.CenterHorizontally).width(36.dp).height(4.dp).clip(CircleShape).background(if (dark) Color(0xFF27272A) else Color(0xFFF4F4F5)))
                Box(Modifier.fillMaxWidth().padding(16.dp)) { BasicText("Send Feedback", style = wsText(18f, 18f, 600, ink)) }
                Box(Modifier.fillMaxWidth().height(1.dp).background(divider))
                Box(Modifier.fillMaxWidth().padding(16.dp)) { Body() }
                Box(Modifier.fillMaxWidth().height(1.dp).background(divider))
                Box(Modifier.fillMaxWidth().padding(16.dp)) { Buttons() }
            }
        }
    }
}

/** Sonner-style toast (bottom-right on desktop, 12px from the right; full-width pill-less card on mobile). */
@Composable
fun ToastHost(services: AppServices, mobile: Boolean, rightOffset: Dp, modifier: Modifier = Modifier) {
    val message = services.toast ?: return
    LaunchedEffect(message) { delay(4000); services.dismissToast(message) }
    val c = WsTheme.colors
    val dark = c.dark
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier.padding(end = if (mobile) 16.dp else 12.dp + rightOffset, start = if (mobile) 16.dp else 0.dp, bottom = if (mobile) 16.dp else 24.dp)
            .then(if (mobile) Modifier.fillMaxWidth() else Modifier.width(356.dp))
            .shadow(6.dp, shape, ambientColor = Color.Black.copy(alpha = 0.1f), spotColor = Color.Black.copy(alpha = 0.1f))
            .clip(shape).background(if (dark) Color(0xFF000000) else Color.White)
            .border(1.dp, if (dark) Color(0xFF333333) else Color(0xFFEDEDED), shape).padding(16.dp),
    ) {
        val ink = if (dark) Color(0xFFFCFCFC) else Color(0xFF171717)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (services.toastSuccess) LucideIcon(Lucide.CircleCheck, 16.dp, ink)
            BasicText(message, modifier = Modifier.weight(1f), style = wsText(13f, 16f, 400, if (dark) Color(0xFFFAFAFA) else Color(0xFF171717)))
            services.toastAction?.let { (label, run) ->
                BasicText(label, modifier = Modifier.height(24.dp).clip(RoundedCornerShape(4.dp)).background(ink).tapNoRipple { services.dismissToast(message); run() }.padding(horizontal = 8.dp).wrapContentHeight(Alignment.CenterVertically), style = wsText(12f, 16f, 500, if (dark) Color(0xFF000000) else Color.White))
            }
        }
    }
}
