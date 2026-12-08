package dev.segually.websim.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.Image
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Image as LucideImage
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Mic
import com.composables.icons.lucide.MicVocal
import com.composables.icons.lucide.Sparkles
import com.composables.icons.lucide.Square
import com.composables.icons.lucide.X
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.rememberImage
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.theme.wsText
import dev.segually.websim.ui.LucideIcon
import dev.segually.websim.ui.components.AnchoredPopup
import dev.segually.websim.ui.components.MenuSide
import dev.segually.websim.ui.components.popIn
import dev.segually.websim.ui.components.tapNoRipple

/**
 * The Assets panel's purple `button[aria-label="Create asset"]` tile and its menu (site bundle `ProjectAssetsPanel`): Image, Voice Line,
 * a divider, Blank Canvas, Record Audio.
 */
@Composable
internal fun AssetCreateTile(gridView: Boolean, creatingBlank: Boolean, onImage: () -> Unit, onVoice: () -> Unit, onBlank: () -> Unit, onRecord: () -> Unit) {
    val c = WsTheme.colors
    var open by remember { mutableStateOf(false) }
    val bg = if (c.dark) Color(0x33581C87) else Color(0xFFFAF5FF)
    val edge = if (c.dark) Color(0xFF7E22CE) else Color(0xFFD8B4FE)
    val ink = if (c.dark) Color(0xFFC084FC) else Color(0xFF9333EA)
    Box {
        if (gridView) Box(Modifier.size(100.dp).clip(RoundedCornerShape(12.dp)).background(bg).border(1.dp, edge, RoundedCornerShape(12.dp)).tapNoRipple { open = true }, contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LucideIcon(Lucide.Sparkles, 24.dp, ink)
                BasicText("Create", style = wsText(14f, 20f, 500, ink))
            }
        } else Row(Modifier.padding(vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(bg).border(1.dp, edge, RoundedCornerShape(8.dp)).tapNoRipple { open = true }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LucideIcon(Lucide.Sparkles, 20.dp, ink)
            BasicText("Create asset", style = wsText(14f, 20f, 500, ink))
        }
        if (open) AnchoredPopup(MenuSide.Start, { open = false }) {
            Column(Modifier.popIn().width(180.dp).clip(RoundedCornerShape(8.dp)).background(if (c.dark) Color(0xFF262626) else Color.White).border(1.dp, if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB), RoundedCornerShape(8.dp)).padding(4.dp)) {
                MenuRow(Lucide.LucideImage, "Image", true) { open = false; onImage() }
                MenuRow(Lucide.Mic, "Voice Line", true) { open = false; onVoice() }
                Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(1.dp).background(if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB)))
                MenuRow(Lucide.Square, if (creatingBlank) "Creating..." else "Blank Canvas", !creatingBlank) { open = false; onBlank() }
                MenuRow(Lucide.MicVocal, "Record Audio", true) { open = false; onRecord() }
            }
        }
    }
}

@Composable
private fun MenuRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, go: () -> Unit) {
    val c = WsTheme.colors
    Row(Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.5f).clip(RoundedCornerShape(4.dp)).tapNoRipple { if (enabled) go() }.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LucideIcon(icon, 16.dp, c.text)
        BasicText(label, style = wsText(14f, 20f, 400, c.text))
    }
}

/**
 * The generate dialog the Create menu opens (`mr` in the bundle): a bottom sheet over the panel titled "Create Image" / "Create Voice Line",
 * a prompt box, then Transparent + reference image (image) or the voice to clone (voice), and a full-width Create button.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AssetGenSheet(
    voice: Boolean, services: AppServices, files: List<Pair<String, String>>, busy: Boolean,
    onClose: () -> Unit, onCreate: (prompt: String, transparent: Boolean, reference: String?, voiceSample: String?) -> Unit,
) {
    val c = WsTheme.colors
    var prompt by remember { mutableStateOf("") }
    var transparent by remember { mutableStateOf(true) }
    var reference by remember { mutableStateOf<String?>(null) }
    var sample by remember { mutableStateOf<String?>(null) }
    var allRefs by remember { mutableStateOf(false) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } } // site: the prompt box has autoFocus
    val images = files.filter { it.first.substringAfterLast('.', "").lowercase() in setOf("png", "jpg", "jpeg", "gif", "webp", "avif", "bmp") }
    val sounds = files.filter { it.first.substringAfterLast('.', "").lowercase() in setOf("mp3", "wav", "ogg", "m4a", "aac", "flac") }
    val line = if (c.dark) Color(0xFF404040) else Color(0xFFE5E7EB)
    val muted = if (c.dark) Color(0xFFA3A3A3) else Color(0xFF737373)
    fun url(key: String) = "https://project-assets.websim.com/$key"
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.2f)).tapNoRipple { onClose() })
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 480.dp).clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)).background(if (c.dark) Color(0xFF171717) else Color.White).tapNoRipple { }.verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                BasicText("Create " + if (voice) "Voice Line" else "Image", style = wsText(14f, 20f, 600, c.text))
                Box(Modifier.clip(RoundedCornerShape(6.dp)).tapNoRipple { onClose() }.padding(6.dp)) { LucideIcon(Lucide.X, 18.dp, c.text) }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(line))
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxWidth().heightIn(min = 80.dp).clip(RoundedCornerShape(6.dp)).border(1.dp, if (c.dark) Color(0xFF525252) else Color(0xFFD1D5DB), RoundedCornerShape(6.dp)).padding(horizontal = 12.dp, vertical = 8.dp)) {
                    if (prompt.isEmpty()) BasicText(if (voice) "Hello, welcome!" else "A pixel art character...", style = wsText(14f, 20f, 400, muted))
                    BasicTextField(prompt, { prompt = it }, textStyle = wsText(14f, 20f, 400, c.text), cursorBrush = SolidColor(c.text), modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).androidx_focus(focus))
                }
                if (!voice) {
                    Row(Modifier.tapNoRipple { transparent = !transparent }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(16.dp).clip(RoundedCornerShape(4.dp)).background(if (transparent) Color(0xFF2563EB) else Color.Transparent).border(1.dp, if (transparent) Color(0xFF2563EB) else Color(0xFFD1D5DB), RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
                            if (transparent) BasicText("✓", style = wsText(11f, 12f, 700, Color.White))
                        }
                        BasicText("Transparent", style = wsText(14f, 20f, 400, c.text))
                    }
                    if (images.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        BasicText("Reference Image:", style = wsText(14f, 20f, 400, muted))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            (if (allRefs) images else images.take(18)).forEach { (path, key) ->
                                val on = reference == key
                                Box(Modifier.size(32.dp).clip(RoundedCornerShape(4.dp)).border(2.dp, if (on) Color(0xFF3B82F6) else Color.Transparent, RoundedCornerShape(4.dp)).tapNoRipple { reference = if (on) null else key }) {
                                    val img = rememberImage(services.images, url(key))
                                    if (img != null) Image(img, path, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                }
                            }
                            if (!allRefs && images.size > 18) Box(Modifier.size(32.dp).clip(RoundedCornerShape(4.dp)).border(2.dp, Color(0xFFD1D5DB), RoundedCornerShape(4.dp)).tapNoRipple { allRefs = true }, contentAlignment = Alignment.Center) {
                                BasicText("+${images.size - 18}", style = wsText(12f, 16f, 400, Color(0xFF9CA3AF)))
                            }
                        }
                    }
                } else if (sounds.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    BasicText("Voice to clone (optional — defaults to narrator):", style = wsText(14f, 20f, 400, muted))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        sounds.forEach { (path, key) ->
                            val on = sample == key
                            BasicText(path, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp).clip(RoundedCornerShape(4.dp)).background(if (on) (if (c.dark) Color(0x331E3A8A) else Color(0xFFEFF6FF)) else Color.Transparent).border(1.dp, if (on) Color(0xFF3B82F6) else line, RoundedCornerShape(4.dp)).tapNoRipple { sample = if (on) null else key }.padding(horizontal = 8.dp, vertical = 4.dp), style = wsText(12f, 16f, 400, c.text))
                        }
                    }
                }
                val ready = prompt.isNotBlank() && !busy
                Box(Modifier.fillMaxWidth().height(36.dp).alpha(if (ready) 1f else 0.5f).clip(RoundedCornerShape(6.dp)).background(Color(0xFF2563EB)).tapNoRipple { if (ready) onCreate(prompt.trim(), transparent, reference?.let(::url), sample?.let(::url)) }, contentAlignment = Alignment.Center) {
                    BasicText(if (busy) "Creating..." else "Create", style = wsText(14f, 20f, 500, Color.White))
                }
            }
        }
    }
}

/** Site's `Re`: the generated file's name, the prompt reduced to `[a-z0-9 ]`, dashed and cut at 40, in the current folder. */
internal fun generatedAssetName(prompt: String, ext: String, folder: String?): String {
    val stem = prompt.trim().lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it.isWhitespace() }.replace(Regex("\\s+"), "-").take(40)
    return (if (folder != null) "$folder/" else "") + "$stem.$ext"
}

/**
 * The 512×512 fully transparent PNG of the site's "Blank Canvas" (it draws `clearRect` on a canvas and uploads the PNG). Built by hand:
 * one deflate stream of zeros (a literal and 258-byte matches at distance 1), so no codec is needed.
 */
internal fun blankCanvasPng(): ByteArray {
    val w = 512; val h = 512
    val raw = h * (1 + w * 4) // every byte zero: filter 0, RGBA 0
    // deflate, one final fixed-Huffman block
    val bits = ArrayList<Int>()
    fun put(v: Int, n: Int) { for (i in 0 until n) bits.add((v shr i) and 1) }          // LSB first (extra bits, header)
    fun huff(code: Int, n: Int) { for (i in n - 1 downTo 0) bits.add((code shr i) and 1) } // MSB first (Huffman codes)
    put(1, 1); put(1, 2) // BFINAL, BTYPE=01
    huff(0x30, 8)        // literal 0
    var left = raw - 1
    while (left >= 258) { huff(0xC0 + (285 - 280), 8); huff(0, 5); left -= 258 }
    if (left >= 3) {
        // length 3..257 in fixed codes: find the code and extra bits
        val bases = intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227)
        val extra = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5)
        val k = bases.indexOfLast { it <= left }
        val code = 257 + k
        if (code <= 279) huff(code - 256, 7) else huff(0xC0 + (code - 280), 8)
        put(left - bases[k], extra[k]); huff(0, 5); left = 0
    }
    check(left == 0)
    huff(0, 7) // end of block
    val z = ArrayList<Byte>()
    z.add(0x78); z.add(0x01)
    var cur = 0; var n = 0
    for (b in bits) { cur = cur or (b shl n); n++; if (n == 8) { z.add(cur.toByte()); cur = 0; n = 0 } }
    if (n > 0) z.add(cur.toByte())
    val adlerB = raw % 65521
    // Adler-32 = (b << 16) | a, a = 1
    val adler = (adlerB shl 16) or 1
    for (s in intArrayOf(24, 16, 8, 0)) z.add(((adler shr s) and 0xFF).toByte())
    val crcTable = IntArray(256) { var cc = it; repeat(8) { cc = if (cc and 1 != 0) (cc ushr 1) xor 0xEDB88320.toInt() else cc ushr 1 }; cc }
    fun crc(bytes: ByteArray): Int { var cc = -1; for (b in bytes) cc = crcTable[(cc xor b.toInt()) and 0xFF] xor (cc ushr 8); return cc.inv() }
    val out = ArrayList<Byte>()
    fun u32(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    fun chunk(type: String, data: ByteArray) {
        val body = type.encodeToByteArray() + data
        out.addAll(u32(data.size).toList()); out.addAll(body.toList()); out.addAll(u32(crc(body)).toList())
    }
    out.addAll(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A).toList())
    chunk("IHDR", u32(w) + u32(h) + byteArrayOf(8, 6, 0, 0, 0))
    chunk("IDAT", z.toByteArray())
    chunk("IEND", ByteArray(0))
    return out.toByteArray()
}

private fun Modifier.androidx_focus(r: androidx.compose.ui.focus.FocusRequester) = this.then(Modifier.focusRequester(r))
