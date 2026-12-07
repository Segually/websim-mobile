package dev.segually.websim.ui.screens

import dev.segually.websim.ui.components.enterToSubmit
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.composables.core.DialogPanel
import com.composables.core.DialogProperties
import com.composables.core.Scrim
import com.composables.core.rememberDialogState
import dev.segually.websim.auth.AuthProvider
import dev.segually.websim.theme.WsColors
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.WsRadius
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.GlyphImage
import dev.segually.websim.ui.WsIcons
import dev.segually.websim.ui.components.Wordmark

/**
 * The site's login modal ("Create, remix, and save — free."). Portrait pins it near the top,
 * landscape centres it, matching the site at each size.
 */
@Composable
fun LoginDialog(
    visible: Boolean,
    landscape: Boolean,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onProvider: (AuthProvider) -> Unit,
    onImport: ((String) -> Unit)? = null,
) {
    val c = WsTheme.colors
    val state = rememberDialogState(initiallyVisible = visible)
    val dismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(visible) { state.visible = visible }
    LaunchedEffect(state.visible) { if (!state.visible && visible) dismiss() }

    com.composables.core.Dialog(state = state, properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true)) {
        Scrim(scrimColor = WsColors.Overlay, enter = fadeIn(), exit = fadeOut())
        Box(
            Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = if (landscape) 0.dp else 32.dp),
            contentAlignment = if (landscape) Alignment.Center else Alignment.TopCenter,
        ) {
            val shape = RoundedCornerShape(WsRadius.Default)
            DialogPanel(
                modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth().clip(shape).background(c.dialogBg)
                    .border(1.dp, c.dialogBorder, shape),
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.fillMaxWidth().height(52.dp).padding(top = 14.dp), contentAlignment = Alignment.TopCenter) {
                        Wordmark(30f, 36f, 0.2f, c.loginWordmark)
                    }
                    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        BasicText("Create, remix, and save — free.", style = wsText(16f, 24f, 500, c.dialogTitle, textAlign = TextAlign.Center))
                    }
                    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ProviderButton(AuthProvider.Google, busy, onProvider)
                        ProviderButton(AuthProvider.Discord, busy, onProvider)
                    }
                    if (onImport != null) SessionPaste(busy, onImport)
                    if (error != null) {
                        BasicText(error, style = wsText(13f, 18f, 400, WsColors.Red500, textAlign = TextAlign.Center), modifier = Modifier.fillMaxWidth())
                    }
                    Box(Modifier.padding(top = 16.dp, bottom = 32.dp).fillMaxWidth()) {
                        BasicText(termsText, style = wsText(12f, 16f, 400, c.terms, textAlign = TextAlign.Center), modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

private val termsText: AnnotatedString = buildAnnotatedString {
    val link = SpanStyle(textDecoration = TextDecoration.Underline)
    append("By logging in, you agree to the ")
    withStyle(link) { append("terms of service") }
    append(" and ")
    withStyle(link) { append("privacy policy") }
    append(".")
}

/** Matches the Supabase Auth UI button the site embeds. */
@Composable
private fun ProviderButton(provider: AuthProvider, busy: Boolean, onClick: (AuthProvider) -> Unit) {
    val c = WsTheme.colors
    val shape = RoundedCornerShape(WsRadius.AuthButton)
    Row(
        Modifier.fillMaxWidth().height(43.dp).alpha(if (busy) 0.6f else 1f).clip(shape).background(c.providerBg)
            .border(1.dp, c.providerBorder, shape)
            .clickable(interactionSource = MutableInteractionSource(), indication = null, enabled = !busy) { onClick(provider) }
            .padding(horizontal = 15.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlyphImage(if (provider == AuthProvider.Google) WsIcons.Google else WsIcons.Discord, 21.dp)
        BasicText(provider.label, style = wsText(14f, 21f, 400, c.providerText))
    }
}

/** Fallback where the embedded browser can't be used: paste the `sb-…-auth-token` cookie value from a signed-in browser. */
@Composable
private fun SessionPaste(busy: Boolean, onImport: (String) -> Unit) {
    val c = WsTheme.colors
    var text by remember { mutableStateOf("") }
    val shape = RoundedCornerShape(WsRadius.AuthButton)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText("Or paste a session (the sb-…-auth-token cookie)", style = wsText(12f, 16f, 400, c.terms, textAlign = TextAlign.Center), modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(43.dp).clip(shape).background(c.providerBg).border(1.dp, c.providerBorder, shape).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                BasicTextField(text, { text = it }, singleLine = true, textStyle = wsText(14f, 21f, 400, c.providerText), cursorBrush = SolidColor(c.providerText), modifier = Modifier.fillMaxWidth().enterToSubmit { if (!busy && text.isNotBlank()) onImport(text) })
            }
            Box(
                Modifier.height(43.dp).alpha(if (busy || text.isBlank()) 0.6f else 1f).clip(shape).background(c.providerBg).border(1.dp, c.providerBorder, shape)
                    .clickable(interactionSource = MutableInteractionSource(), indication = null, enabled = !busy && text.isNotBlank()) { onImport(text) }
                    .padding(horizontal = 15.dp),
                contentAlignment = Alignment.Center,
            ) { BasicText("Use", style = wsText(14f, 21f, 400, c.providerText)) }
        }
    }
}
