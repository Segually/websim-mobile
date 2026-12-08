package dev.segually.websim.ui.screens

import dev.segually.websim.ui.components.popIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import com.composables.icons.lucide.ChartBar
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.CircleDot
import com.composables.icons.lucide.Image as LucideImage
import com.composables.icons.lucide.Info
import com.composables.icons.lucide.Loader
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.X
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.WebsimApi
import dev.segually.websim.data.rememberImage
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.components.tapNoRipple
import dev.segually.websim.ui.components.enterToSubmit
import dev.segually.websim.ui.plainGlyphs
import kotlinx.coroutines.launch

/** What the site's `M0` composer needs beyond text: where uploads go, who a tip is for, and whether a poll can be attached. */
internal class ComposerExtras(
    val projectId: String,
    val version: Int,
    /** "@username" of whoever receives the tip. */
    val tipTarget: String,
    val allowPoll: Boolean,
    val services: AppServices,
    /** The site's `showTipButton` (false on the feed's "What's happening?" box). */
    val showTip: Boolean = true,
)

private const val MIN_TIP = 10
private const val MAX_ATTACHMENTS = 4
private val DURATIONS = listOf<Pair<String, Long?>>(
    "Never closes" to null, "Closes in 1 hour" to 3_600_000L, "Closes in 1 day" to 86_400_000L,
    "Closes in 3 days" to 3 * 86_400_000L, "Closes in 1 week" to 7 * 86_400_000L,
)

private fun tone(dark: Boolean): Color = if (dark) Color(0xFFF1F7FE).copy(alpha = 0.71f) else Color(0xFF000714).copy(alpha = 0.624f)

/** The site's comment box: one line until focused, then a taller box with attachments, poll, tip and Cancel / submit (measured live). */
@Composable
internal fun CommentComposer(
    placeholder: String, line: Color, busy: Boolean, submit: suspend (String) -> Boolean,
    label: String = "Comment", bare: Boolean = false, textSize: Float = 16f, extras: ComposerExtras? = null,
    submitFull: (suspend (text: String, credits: Int, poll: WebsimApi.PollDraft?) -> Boolean)? = null,
    initialText: String = "", autoFocus: Boolean = false,
    onDone: () -> Unit = {},
) {
    val c = WsTheme.colors
    val dark = c.dark
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(initialText) }
    var caret by remember { mutableStateOf(androidx.compose.ui.text.TextRange(initialText.length)) }
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { if (autoFocus) runCatching { focusRequester.requestFocus() } }
    var focused by remember { mutableStateOf(false) }
    val attachments = remember { mutableStateListOf<String>() }
    var uploading by remember { mutableStateOf(false) }
    var tipOpen by remember { mutableStateOf(false) }
    var tip by remember { mutableStateOf(0) }
    var balance by remember { mutableStateOf(0L) }
    var pollQuestion by remember { mutableStateOf<String?>(null) }
    val pollOptions = remember { mutableStateListOf("", "") }
    var pollDuration by remember { mutableStateOf(0) }
    var confirm by remember { mutableStateOf(false) }
    val poll = pollQuestion != null
    val shape = RoundedCornerShape(6.dp)
    val tipEnabled = extras != null && extras.showTip && !poll
    LaunchedEffect(tipOpen) { if (tipOpen && extras != null) { extras.services.peek<dev.segually.websim.data.Balances>("balances")?.let { balance = it.credit + it.subscriptionCredit }; extras.services.fetchCached("balances") { extras.services.api.balances() }?.let { balance = it.credit + it.subscriptionCredit } } }

    val expanded = focused || text.isNotEmpty() || attachments.isNotEmpty() || poll || tipOpen
    fun reset() { text = ""; caret = androidx.compose.ui.text.TextRange.Zero; attachments.clear(); tip = 0; tipOpen = false; pollQuestion = null; pollOptions.clear(); pollOptions.addAll(listOf("", "")); pollDuration = 0 }
    val pollDraft = if (poll) WebsimApi.PollDraft(
        pollQuestion!!.trim(), pollOptions.map { it.trim() }.filter { it.isNotEmpty() },
        DURATIONS[pollDuration].second?.let { (kotlin.time.Clock.System.now() + kotlin.time.Duration.parse("${it / 1000}s")).toString() },
    ) else null
    val pollValid = pollDraft != null && pollDraft.question.isNotEmpty() && pollDraft.options.size >= 2
    val canPost = if (poll) pollValid else (text.isNotBlank() || attachments.isNotEmpty() || tip >= MIN_TIP) && (tip == 0 || tip >= MIN_TIP) && !(tip > balance && tipOpen)
    val enabled = canPost && !busy && !uploading

    fun body(): String {
        var b = text
        if (attachments.isNotEmpty()) {
            if (b.trim().isNotEmpty()) b += "\n\n"
            b += attachments.joinToString(" ") { "[![]($it)]($it)" }
        }
        return b
    }
    fun send() = scope.launch {
        val ok = if (submitFull != null) {
            val t = body()
            submitFull(if (pollDraft != null && t.isBlank()) pollDraft.question else t, if (poll) 0 else tip, pollDraft)
        } else submit(body())
        if (ok) { reset(); onDone() }
    }
    fun attemptPost() {
        if (!enabled) return
        // High tips (> 1000 and over a quarter of the balance) ask first, like the site.
        if (!poll && tip > 1000 && balance > 0 && tip * 100.0 / balance > 25) confirm = true else send()
    }
    fun attach() {
        val ex = extras ?: return
        ex.services.api.platform.pickMedia { f ->
            if (f == null) return@pickMedia
            if (!(f.mime.startsWith("image/") || f.mime.startsWith("video/") || f.mime == "application/mp4")) { ex.services.showToast("Only images and videos can be attached"); return@pickMedia }
            scope.launch {
                uploading = true
                runCatching { ex.services.api.uploadBlob(ex.projectId, ex.version, f.name, f.mime, f.bytes) }
                    .onSuccess { attachments += it }.onFailure { ex.services.showToast("Couldn't upload that file") }
                uploading = false
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val big = maxWidth < 600.dp
        val btn = if (big) 32.dp else 24.dp
        val frame = if (bare) Modifier else Modifier.clip(shape)
            .background(if (dark) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.85f))
            .border(if (focused) 2.dp else 1.dp, if (focused) Color(0xFF3E63DD) else if (dark) Color(0xFFD9EDFF).copy(alpha = 0.25f) else line, shape)
        Column(Modifier.fillMaxWidth().then(frame)) {
            Box(Modifier.fillMaxWidth().heightIn(min = if (expanded || bare) 40.dp else 32.dp).padding(horizontal = if (bare) 0.dp else 11.dp, vertical = if (expanded) 8.dp else 4.dp), contentAlignment = Alignment.CenterStart) {
                BasicTextField(
                    androidx.compose.ui.text.input.TextFieldValue(text, caret), { text = it.text; caret = it.selection }, textStyle = wsText(textSize, textSize * 1.5f, 400, if (dark) Color(0xFFEDEEF0) else Color(0xFF1C2024)),
                    cursorBrush = SolidColor(if (dark) Color(0xFFEDEEF0) else Color(0xFF1C2024)),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).onFocusChanged { focused = it.isFocused }.enterToSubmit { attemptPost() },
                )
                if (text.isEmpty()) BasicText(if (poll) "Add a note (optional)…" else placeholder, style = wsText(textSize, textSize * 1.5f, 400, if (dark) Color(0xFF808089) else c.placeholder))
            }
            if (poll) PollDraftPanel(pollQuestion!!, { pollQuestion = it }, pollOptions, pollDuration, { pollDuration = it }) { pollQuestion = null }
            if (attachments.isNotEmpty()) FlowRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                attachments.toList().forEachIndexed { i, url ->
                    Box {
                        val video = url.substringBefore('?').lowercase().let { it.endsWith(".mp4") || it.endsWith(".webm") }
                        if (video) Box(Modifier.size(100.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black), contentAlignment = Alignment.Center) { LucideIcon(Lucide.CircleDot, 20.dp, Color.White) }
                        else {
                            val img = extras?.let { rememberImage(it.services.images, url) }
                            Box(Modifier.size(100.dp).clip(RoundedCornerShape(6.dp)).background(if (dark) Color(0xFF262626) else Color(0xFFF3F4F6))) {
                                if (img != null) Image(img, null, Modifier.size(100.dp), contentScale = ContentScale.Crop)
                            }
                        }
                        Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(20.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)).tapNoRipple { attachments.removeAt(i) }, contentAlignment = Alignment.Center) { LucideIcon(Lucide.X, 12.dp, Color.White) }
                    }
                }
            }
            if (tipEnabled && tipOpen) TipPanel(extras!!.tipTarget, balance, tip) { tip = it }
            if (expanded) Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 6.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (extras != null) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ToolButton(btn, false, attachments.size < MAX_ATTACHMENTS && !uploading, { attach() }) {
                        if (uploading) LucideIcon(Lucide.Loader, 16.dp, tone(dark)) else LucideIcon(Lucide.LucideImage, 16.dp, tone(dark))
                    }
                    if (extras.allowPoll) ToolButton(btn, poll, true, { if (poll) pollQuestion = null else { pollQuestion = ""; tip = 0; tipOpen = false } }) { LucideIcon(Lucide.ChartBar, 16.dp, if (poll) Color.White else tone(dark)) }
                    if (!poll && extras.showTip) ToolButton(btn, tipOpen, true, { if (tipOpen) tip = 0; tipOpen = !tipOpen }) { BasicText("♦".plainGlyphs(), style = wsText(16f, 16f, 400, if (tipOpen) Color.White else tone(dark))) }
                }
                Spacer(Modifier.weight(1f))
                Box(Modifier.height(btn).clip(RoundedCornerShape(4.5.dp)).tapNoRipple { reset(); onDone() }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    BasicText("Cancel", style = wsText(12f, 16f, 400, tone(dark)))
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.height(btn).clip(RoundedCornerShape(4.5.dp)).background(if (!enabled) (if (dark) Color(0x1EDDEAF8) else Color(0x0F000033)) else Color(0xFF3E63DD))
                        .tapNoRipple { attemptPost() }.padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { BasicText(if (poll) "Post poll" else label, style = wsText(12f, 16f, 500, if (enabled) Color.White else tone(dark).copy(alpha = 0.5f))) }
            }
        }
    }
    if (confirm) Dialog(onDismissRequest = { confirm = false }) {
        Column(Modifier.popIn().clip(RoundedCornerShape(8.dp)).background(if (dark) Color(0xFF212225) else Color.White).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BasicText("Confirm High Credit Tip", style = wsText(16f, 24f, 600, if (dark) Color(0xFFEDEEF0) else Color(0xFF1C2024)))
            val pct = if (balance > 0) dev.segually.websim.data.oneDecimal(tip * 100.0 / balance) else "0"
            val ink = wsText(14f, 20f, 400, if (dark) Color(0xFFEDEEF0) else Color(0xFF1C2024))
            BasicText("You are about to tip $tip${"♦".plainGlyphs()} to ${extras?.tipTarget}, which is $pct% of your total balance.", style = ink)
            BasicText("50% of the tip will go to ${extras?.tipTarget}, and 50% will be burned.", style = ink)
            BasicText("Beware scams as this transaction is irreversible.", style = wsText(14f, 20f, 400, if (dark) Color(0xFFFF9592) else Color(0xFFCE2C31)))
            BasicText("Are you sure you want to proceed?", style = ink)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.height(24.dp).clip(RoundedCornerShape(4.5.dp)).background(if (dark) Color(0x14DDEAF8) else Color(0x0F000033)).tapNoRipple { confirm = false }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) { BasicText("Cancel", style = wsText(12f, 16f, 500, tone(dark))) }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.height(24.dp).clip(RoundedCornerShape(4.5.dp)).background(Color(0xFF30A46C)).tapNoRipple { confirm = false; send() }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) { BasicText("Confirm Tip", style = wsText(12f, 16f, 500, Color.White)) }
            }
        }
    }
}

@Composable
private fun ToolButton(size: androidx.compose.ui.unit.Dp, active: Boolean, enabled: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val dark = WsTheme.colors.dark
    Box(
        Modifier.size(size).clip(RoundedCornerShape(2.25.dp))
            .background(if (active) (if (dark) Color(0xFF696E77) else Color(0xFF8B8D98)) else (if (dark) Color(0x14DDEAF8) else Color(0x0F000033)))
            .then(if (enabled) Modifier.tapNoRipple(onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** `bg-gradient-to-r from-green-50 to-emerald-50` box with the amount input (site `M0`). */
@Composable
private fun TipPanel(target: String, balance: Long, tip: Int, onTip: (Int) -> Unit) {
    val dark = WsTheme.colors.dark
    val green = if (dark) Color(0xFF46FEA5).copy(alpha = 0.83f) else Color(0xFF00713F).copy(alpha = 0.87f)
    val shape = RoundedCornerShape(8.dp)
    val brush = if (dark) Brush.horizontalGradient(listOf(Color(20, 83, 45).copy(alpha = 0.2f), Color(6, 78, 59).copy(alpha = 0.2f)))
    else Brush.horizontalGradient(listOf(Color(240, 253, 244), Color(236, 253, 245)))
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(top = 4.dp).clip(shape).background(brush).border(1.dp, if (dark) Color(0xFF15803D) else Color(0xFFBBF7D0), shape).padding(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BasicText("Tip credits to $target", modifier = Modifier.weight(1f), style = wsText(12f, 15f, 400, green))
            var info by remember { mutableStateOf(false) }
            Box(Modifier.size(20.dp).tapNoRipple { info = !info }, contentAlignment = Alignment.Center) {
                LucideIcon(Lucide.Info, 12.dp, tone(dark))
                if (info) dev.segually.websim.ui.components.AnchoredPopup(dev.segually.websim.ui.components.MenuSide.End, { info = false }) {
                    Column(Modifier.clip(RoundedCornerShape(8.dp)).background(if (dark) Color(0xFF212225) else Color.White).border(1.dp, if (dark) Color(0xFF3A3F42) else Color(0xFFE0E1E6), RoundedCornerShape(8.dp)).width(280.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val st = wsText(12f, 15f, 400, green)
                        BasicText("Credit Tipping ♦".plainGlyphs(), style = wsText(12f, 15f, 700, green))
                        BasicText("Support projects by tipping credits", style = st)
                        BasicText("Your comment will be boosted on the list of comments", style = st)
                        BasicText("$target will receive 50%", style = st)
                        BasicText("Minimum tip amount is $MIN_TIP${"♦".plainGlyphs()} credits".replace("♦︎ credits", "♦︎ credits"), style = st)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText("Your Balance", style = wsText(12f, 16f, 400, green))
                BasicText("$balance${"♦".plainGlyphs()}", style = wsText(12f, 16f, 400, green))
            }
            val greenInk = Color(0xFF15803D)
            BasicTextField(
                if (tip == 0) "" else tip.toString(), { v -> onTip(((v.filter { it.isDigit() }.take(9).toLongOrNull() ?: 0L).coerceAtMost(balance)).toInt()) },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = wsText(18f, 24f, 400, greenInk).copy(textAlign = TextAlign.End), cursorBrush = SolidColor(greenInk),
                modifier = Modifier.width(134.dp),
                decorationBox = { inner -> Box(Modifier.fillMaxWidth().heightIn(min = 30.dp), contentAlignment = Alignment.CenterEnd) { if (tip == 0) BasicText("0", style = wsText(18f, 24f, 400, greenInk.copy(alpha = 0.5f)).copy(textAlign = TextAlign.End)); inner() } },
            )
            BasicText("♦".plainGlyphs(), modifier = Modifier.padding(start = 4.dp, end = 12.dp), style = wsText(16f, 24f, 400, greenInk))
            Box(Modifier.size(24.dp).clip(RoundedCornerShape(4.5.dp)).background(if (dark) Color(0x1E22FF99) else Color(0x1900A433)).tapNoRipple { onTip(minOf(balance, tip + 100L).toInt()) }, contentAlignment = Alignment.Center) {
                BasicText("+", style = wsText(12f, 16f, 500, green))
            }
        }
        if (tip > balance) BasicText("Insufficient credits! You have $balance credits.", modifier = Modifier.padding(top = 4.dp), style = wsText(12f, 16f, 400, if (dark) Color(0xFFFF9592) else Color(0xFFCE2C31)))
        if (tip in 1 until MIN_TIP) BasicText("Tip amount must be at least $MIN_TIP${"♦".plainGlyphs()}.", modifier = Modifier.padding(top = 4.dp), style = wsText(12f, 16f, 400, if (dark) Color(0xFFFF9592) else Color(0xFFCE2C31)))
    }
}

/** `data-testid="poll-composer"`: question, 2–10 options of up to 100 characters, and when it closes. */
@Composable
private fun PollDraftPanel(question: String, onQuestion: (String) -> Unit, options: MutableList<String>, duration: Int, onDuration: (Int) -> Unit, onRemove: () -> Unit) {
    val dark = WsTheme.colors.dark
    val line = if (dark) Color(0xFF404040) else Color(0xFFE5E7EB)
    val ink = if (dark) Color(0xFFF3F4F6) else Color(0xFF111827)
    val shape = RoundedCornerShape(8.dp)
    @Composable fun field(value: String, hint: String, max: Int, onChange: (String) -> Unit, mod: Modifier) {
        BasicTextField(value, { if (it.length <= max) onChange(it.replace("\n", "")) }, singleLine = true, textStyle = wsText(15f, 21f, 400, ink), cursorBrush = SolidColor(ink),
            modifier = mod.clip(RoundedCornerShape(2.8.dp)).background(if (dark) Color(0xFF171717) else Color.White).border(1.dp, line, RoundedCornerShape(2.8.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
            decorationBox = { inner -> Box { if (value.isEmpty()) BasicText(hint, style = wsText(15f, 21f, 400, Color(0xFF9CA3AF))); inner() } })
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(top = 4.dp).clip(shape).background(if (dark) Color(0x99262626) else Color(0xFFF9FAFB)).border(1.dp, line, shape).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            field(question, "Ask a question", 300, onQuestion, Modifier.weight(1f))
            Box(Modifier.size(22.dp).tapNoRipple(onRemove), contentAlignment = Alignment.Center) { LucideIcon(Lucide.X, 14.dp, tone(dark)) }
        }
        options.forEachIndexed { i, v ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                field(v, "Option ${i + 1}", 100, { options[i] = it }, Modifier.weight(1f))
                Box(Modifier.size(22.dp).then(if (options.size > 2) Modifier.tapNoRipple { options.removeAt(i) } else Modifier), contentAlignment = Alignment.Center) { if (options.size > 2) LucideIcon(Lucide.X, 14.dp, tone(dark)) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            val blue = if (dark) Color(0xFF60A5FA) else Color(0xFF2563EB)
            val full = options.size >= 10
            Row(Modifier.height(24.dp).clip(RoundedCornerShape(4.dp)).then(if (!full) Modifier.tapNoRipple { options += "" } else Modifier).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                LucideIcon(Lucide.Plus, 14.dp, if (full) Color(0xFF9CA3AF) else blue)
                BasicText("Add option", style = wsText(13f, 20f, 500, if (full) Color(0xFF9CA3AF) else blue))
            }
            var open by remember { mutableStateOf(false) }
            Box {
                Row(Modifier.height(24.dp).clip(RoundedCornerShape(4.dp)).tapNoRipple { open = true }.padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    BasicText(DURATIONS[duration].first, style = wsText(13f, 20f, 400, if (dark) Color(0xFFD1D5DB) else Color(0xFF4B5563)))
                    LucideIcon(Lucide.ChevronDown, 14.dp, if (dark) Color(0xFFD1D5DB) else Color(0xFF4B5563))
                }
                if (open) dev.segually.websim.ui.components.AnchoredPopup(dev.segually.websim.ui.components.MenuSide.End, { open = false }) {
                    Column(Modifier.clip(RoundedCornerShape(8.dp)).background(if (dark) Color(0xFF212225) else Color.White).border(1.dp, if (dark) Color(0xFF3A3F42) else Color(0xFFE0E1E6), RoundedCornerShape(8.dp)).padding(4.dp)) {
                        DURATIONS.forEachIndexed { i, d ->
                            Box(Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(6.dp)).tapNoRipple { onDuration(i); open = false }.padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                                BasicText(d.first, maxLines = 1, style = wsText(14f, 20f, if (i == duration) 600 else 400, ink))
                            }
                        }
                    }
                }
            }
        }
    }
}
