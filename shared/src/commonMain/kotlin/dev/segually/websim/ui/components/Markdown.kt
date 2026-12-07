package dev.segually.websim.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.ClickableText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText

private sealed interface Block {
    class Para(val text: String) : Block
    class Heading(val level: Int, val text: String) : Block
    class Code(val text: String) : Block
    class Item(val marker: String, val text: String, val indent: Int) : Block
    class Quote(val text: String) : Block
    object Rule : Block
}

private fun parseBlocks(src: String): List<Block> {
    val out = ArrayList<Block>()
    val lines = src.replace("\r\n", "\n").split('\n')
    var i = 0
    val para = StringBuilder()
    fun flush() { if (para.isNotEmpty()) { out += Block.Para(para.toString().trimEnd()); para.clear() } }
    while (i < lines.size) {
        val line = lines[i]
        val t = line.trim()
        when {
            t.startsWith("```") -> {
                flush(); val code = StringBuilder(); i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) { if (code.isNotEmpty()) code.append('\n'); code.append(lines[i]); i++ }
                out += Block.Code(code.toString())
            }
            t.isEmpty() -> flush()
            Regex("^(-{3,}|\\*{3,}|_{3,})$").matches(t) -> { flush(); out += Block.Rule }
            Regex("^#{1,6} .*").matches(t) -> { flush(); val n = t.takeWhile { it == '#' }.length; out += Block.Heading(n, t.drop(n).trim()) }
            Regex("^[-*+] .*").matches(t) -> { flush(); out += Block.Item("•", t.drop(2), (line.length - line.trimStart().length) / 2) }
            Regex("^\\d+[.)] .*").matches(t) -> { flush(); val m = t.substringBefore(' '); out += Block.Item(m, t.substringAfter(' '), (line.length - line.trimStart().length) / 2) }
            t.startsWith(">") -> { flush(); out += Block.Quote(t.removePrefix(">").trim()) }
            else -> { if (para.isNotEmpty()) para.append('\n'); para.append(t) }
        }
        i++
    }
    flush()
    return out
}

/** Bold, italic, inline code and links. */
private fun inline(src: String, codeBg: Color, link: Color): AnnotatedString = buildAnnotatedString {
    var i = 0
    fun find(s: String, from: Int) = src.indexOf(s, from)
    while (i < src.length) {
        val c = src[i]
        when {
            c == '`' -> { val e = find("`", i + 1); if (e > i) { withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)) { append(src.substring(i + 1, e)) }; i = e + 1 } else { append(c); i++ } }
            src.startsWith("**", i) || src.startsWith("__", i) -> { val d = src.substring(i, i + 2); val e = find(d, i + 2); if (e > i + 2) { withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(inline(src.substring(i + 2, e), codeBg, link)) }; i = e + 2 } else { append(c); i++ } }
            (c == '*' || c == '_') && i + 1 < src.length && src[i + 1] != ' ' -> { val e = find(c.toString(), i + 1); if (e > i + 1 && (c == '*' || e + 1 >= src.length || !src[e + 1].isLetterOrDigit())) { withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(inline(src.substring(i + 1, e), codeBg, link)) }; i = e + 1 } else { append(c); i++ } }
            c == '[' -> {
                val close = find("](", i); val end = if (close > i) find(")", close + 2) else -1
                if (close > i && end > close) {
                    val url = src.substring(close + 2, end)
                    pushStringAnnotation("url", url); withStyle(SpanStyle(color = link, textDecoration = TextDecoration.Underline)) { append(inline(src.substring(i + 1, close), codeBg, link)) }; pop()
                    i = end + 1
                } else { append(c); i++ }
            }
            else -> { append(c); i++ }
        }
    }
}

/** Renders the agent's reply as markdown (CommonMark subset: headings, emphasis, code, lists, quotes, links). */
@Composable
fun MarkdownText(text: String, modifier: Modifier = Modifier, color: Color = WsTheme.colors.text) {
    val c = WsTheme.colors
    val blocks = remember(text) { parseBlocks(text) }
    val codeBg = if (c.dark) Color(0xFF27272A) else Color(0xFFF4F4F5)
    val link = if (c.dark) Color(0xFF60A5FA) else Color(0xFF2563EB)
    val uri = LocalUriHandler.current
    @Composable fun Rich(s: String, size: Float, lh: Float, weight: Int = 400, mod: Modifier = Modifier) {
        val a = remember(s, codeBg, link) { inline(s, codeBg, link) }
        ClickableText(a, modifier = mod, style = wsText(size, lh, weight, color), onClick = { off -> a.getStringAnnotations("url", off, off).firstOrNull()?.let { runCatching { uri.openUri(it.item) } } })
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { b ->
            when (b) {
                is Block.Para -> Rich(b.text, 15f, 24f)
                is Block.Heading -> Rich(b.text, when (b.level) { 1 -> 22f; 2 -> 19f; 3 -> 17f; else -> 15f }, when (b.level) { 1 -> 30f; 2 -> 26f; 3 -> 24f; else -> 24f }, 600, Modifier.padding(top = 4.dp))
                is Block.Code -> BasicText(b.text, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(codeBg).padding(12.dp), style = wsText(13f, 20f, 400, color, family = FontFamily.Monospace))
                is Block.Item -> Row(Modifier.padding(start = (b.indent * 16).dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicText(b.marker, modifier = Modifier.width(if (b.marker == "•") 12.dp else 22.dp), style = wsText(15f, 24f, 400, color))
                    Rich(b.text, 15f, 24f, mod = Modifier.weight(1f))
                }
                is Block.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
                    Box(Modifier.width(3.dp).fillMaxHeight().background(if (c.dark) Color(0xFF52525B) else Color(0xFFD4D4D8)))
                    Rich(b.text, 15f, 24f, mod = Modifier.padding(start = 10.dp))
                }
                Block.Rule -> Box(Modifier.fillMaxWidth().height(1.dp).background(if (c.dark) Color(0xFF3F3F46) else Color(0xFFE5E7EB)))
            }
        }
    }
}
