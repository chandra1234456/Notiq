package com.chandra.notiq.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chandra.notiq.data.Folder
import com.chandra.notiq.data.Note
import com.chandra.notiq.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Shape

val N @Composable get() = LocalN.current

fun Modifier.tap(onClick: () -> Unit): Modifier = composed { clickable(remember { MutableInteractionSource() }, null, onClick = onClick) }

@Composable
fun T(
    text: String, size: TextUnit = 15.sp, color: Color = N.tx, weight: FontWeight? = null, modifier: Modifier = Modifier,
    font: FontFamily? = null, maxLines: Int = Int.MAX_VALUE, decoration: TextDecoration? = null, lineHeight: TextUnit = TextUnit.Unspecified,
) = Text(text, modifier, color = color, fontSize = size, fontWeight = weight, fontFamily = font, maxLines = maxLines,
    overflow = if (maxLines < Int.MAX_VALUE) TextOverflow.Ellipsis else TextOverflow.Clip, textDecoration = decoration, lineHeight = lineHeight)

@Composable
fun SerifT(text: String, size: TextUnit = 34.sp, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) = T(text, size, N.tx, null, modifier, FontFamily.Serif, maxLines)

fun highlight(text: String, q: String, c: Color): AnnotatedString {
    val terms = q.trim().split(Regex("\\s+")).filter { it.isNotEmpty() && !it.startsWith("#") }
    if (terms.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        val lower = text.lowercase()
        terms.forEach { t -> var i = lower.indexOf(t.lowercase()); while (i >= 0) { addStyle(SpanStyle(background = c.copy(.35f)), i, i + t.length); i = lower.indexOf(t.lowercase(), i + t.length) } }
    }
}

@Composable
fun IconBtn(icon: String, on: Boolean = false, size: Dp = 40.dp, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val n = N
    Box(modifier.size(size).clip(RoundedCornerShape(14.dp)).background(if (on) n.accent.copy(.16f) else n.s1).border(1.dp, n.bd, RoundedCornerShape(14.dp)).tap(onClick), Alignment.Center) {
        NIcon(icon, tint = if (on) n.accent else n.tx)
    }
}

@Composable
fun Chip(label: String, on: Boolean = false, icon: String? = null, small: Boolean = false, onClick: () -> Unit) {
    val n = N
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.height(if (small) 28.dp else 34.dp).clip(shape).then(if (on) Modifier.background(n.grad) else Modifier.background(n.s1).border(1.dp, n.bd, shape)).tap(onClick)
            .padding(horizontal = if (small) 11.dp else 14.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
    ) {
        if (icon != null) NIcon(icon, size = 15.dp, tint = if (on) Color.White else n.accent)
        T(label, if (small) 12.sp else 13.sp, if (on) Color.White else n.tx2, FontWeight.Medium)
    }
}

@Composable
fun Btn(label: String, icon: String? = null, primary: Boolean = false, danger: Boolean = false, modifier: Modifier = Modifier, big: Boolean = false, onClick: () -> Unit) {
    val n = N
    val shape = RoundedCornerShape(if (big) 16.dp else 11.dp)
    Row(
        modifier.height(if (big) 50.dp else 34.dp).clip(shape).background(if (primary) n.grad else Brush.linearGradient(listOf(n.s2, n.s2))).tap(onClick).padding(horizontal = 13.dp),
        Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        if (icon != null) NIcon(icon, size = 15.dp, tint = if (primary) Color.White else if (danger) Color(0xFFFF6B7A) else n.tx)
        if (label.isNotEmpty()) T(label, if (big) 15.sp else 12.5.sp, if (primary) Color.White else if (danger) Color(0xFFFF6B7A) else n.tx, FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun Ring(pct: Int, size: Dp = 64.dp, stroke: Dp = 7.dp) {
    val n = N
    val p by animateFloatAsState(pct / 100f, label = "ring")
    Canvas(Modifier.size(size)) {
        val w = stroke.toPx()
        val tl = Offset(w / 2, w / 2); val sz = Size(this.size.width - w, this.size.height - w)
        drawArc(n.s2, 0f, 360f, false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
        drawArc(n.grad, -90f, 360f * p, false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
    }
}

@Composable
fun Bar(pct: Float, modifier: Modifier = Modifier) {
    val n = N
    val p by animateFloatAsState(pct.coerceIn(0f, 1f), label = "bar")
    Box(modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(n.s2)) { Box(Modifier.fillMaxWidth(p).fillMaxHeight().clip(CircleShape).background(n.grad)) }
}

@Composable
fun Aurora(modifier: Modifier = Modifier) {
    val n = N
    val a = if (n.dark) .32f else .2f
    Box(modifier.fillMaxSize().drawBehind {
        drawRect(Brush.radialGradient(listOf(n.accent.copy(a), Color.Transparent), Offset(size.width * .2f, size.height * .05f), size.width * .9f))
        drawRect(Brush.radialGradient(listOf(Color(0xFFFF6AC1).copy(a * .8f), Color.Transparent), Offset(size.width * .95f, size.height * .25f), size.width * .8f))
        drawRect(Brush.radialGradient(listOf(Color(0xFF2FD5C4).copy(a * .7f), Color.Transparent), Offset(size.width * .25f, size.height * .98f), size.width * .9f))
    })
}

@Composable
fun rememberBitmap(file: File, max: Int = 900): ImageBitmap? {
    val bmp by produceState<ImageBitmap?>(null, file.path, file.lastModified()) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, o)
                var s = 1; while (o.outWidth / (s * 2) >= max || o.outHeight / (s * 2) >= max) s *= 2
                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = s })?.asImageBitmap()
            }.getOrNull()
        }
    }
    return bmp
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onDismiss: () -> Unit, tall: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val n = N
    val st = rememberModalBottomSheetState(skipPartiallyExpanded = tall || true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = st, containerColor = n.sheet, contentColor = n.tx, shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding().then(if (tall) Modifier.fillMaxHeight(.9f) else Modifier), content = content)
    }
}

@Composable
fun SheetRow(icon: String?, label: String, trailing: String? = null, danger: Boolean = false, onClick: () -> Unit) {
    val n = N
    Row(Modifier.fillMaxWidth().tap(onClick).padding(vertical = 14.dp, horizontal = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (icon != null) NIcon(icon, tint = if (danger) Color(0xFFFF6B7A) else n.accent)
        T(label, color = if (danger) Color(0xFFFF6B7A) else n.tx, modifier = Modifier.weight(1f))
        if (trailing != null) T(trailing, 14.sp, n.tx3)
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 22.dp, bottom = 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        T(text.uppercase(), 12.sp, N.tx3, FontWeight.SemiBold)
        trailing?.invoke()
    }
}

@Composable
fun Empty(emoji: String, title: String, sub: String) = Column(Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    T(emoji, 44.sp); Spacer(Modifier.height(8.dp)); T(title, 16.sp, N.tx2, FontWeight.SemiBold); T(sub, 13.sp, N.tx3)
}

fun fmtDur(sec: Long): String = "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"
fun ago(ts: Long): String {
    val m = (System.currentTimeMillis() - ts) / 60000
    return when { m < 1 -> "now"; m < 60 -> "${m}m"; m < 1440 -> "${m / 60}h"; m < 10080 -> "${m / 1440}d"
        else -> java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault()).format(java.util.Date(ts)) }
}

class DueLabel(val text: String, val kind: String)
fun dueLabel(d: String): DueLabel? {
    if (d.isEmpty()) return null
    val t = com.chandra.notiq.data.dstr(0)
    val f = java.text.SimpleDateFormat("EEE, MMM d", java.util.Locale.getDefault())
    val pretty = com.chandra.notiq.data.parseDay(d)?.let { f.format(it) } ?: d
    return when { d < t -> DueLabel("Overdue · $pretty", "over"); d == t -> DueLabel("Today", "today"); d == com.chandra.notiq.data.dstr(1) -> DueLabel("Tomorrow", ""); else -> DueLabel(pretty, "") }
}

@Composable
fun DueChip(d: DueLabel, icon: String = "cal") {
    val (bg, fg) = when (d.kind) { "over" -> Color(0x29FF5D6C) to Color(0xFFFF6B7A); "today" -> Color(0x29FFB84D) to Color(0xFFF5A524); else -> N.s2 to N.tx2 }
    Row(Modifier.clip(RoundedCornerShape(9.dp)).background(bg).padding(horizontal = 8.dp, vertical = 2.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        NIcon(icon, size = 11.dp, tint = fg); T(d.text, 11.sp, fg)
    }
}

// ---------------- note card ----------------
@Composable
fun NoteCard(
    note: Note, query: String, folders: List<Folder>, store: com.chandra.notiq.data.NotiqStore, modifier: Modifier = Modifier, onOpen: () -> Unit,
) {
    val n = N
    val font = LocalNoteFont.current; val sc = LocalNoteScale.current
    val tint = NOTE_COLORS[note.color]?.takeIf { note.color.isNotEmpty() }
    val shape = RoundedCornerShape(22.dp)
    val bg = if (tint != null) Brush.linearGradient(listOf(lerpC(n.card, tint, .22f), lerpC(n.card, tint, .07f))) else Brush.linearGradient(listOf(n.card, n.card))
    val trash = note.isTrashed
    Column(modifier.fillMaxWidth().clip(shape).background(bg).border(1.dp, if (tint != null) lerpC(n.bd, tint, .38f) else n.bd, shape).tap { if (trash) store.say("Restore the note to edit it") else onOpen() }.padding(14.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                val kicon = when { note.kind == "scan" -> "scan"; note.kind == "voice" -> "mic"; note.kind == "todo" -> "checksq"; else -> "note" }
                NIcon(kicon, size = 15.dp, tint = n.tx3)
                if (note.atts.isNotEmpty()) NIcon("clip", size = 15.dp, tint = n.tx3)
                if (note.tasks.any { it.remind > 0 && !it.done }) NIcon("bell", size = 15.dp, tint = n.tx3)
            }
            if (!trash) Row {
                Box(Modifier.size(28.dp).tap { store.edit(note.id) { it.copy(fav = !it.fav) } }, Alignment.Center) { NIcon("star", size = 15.dp, tint = if (note.fav) n.accent else n.tx3) }
                Box(Modifier.size(28.dp).tap { store.edit(note.id) { it.copy(pinned = !it.pinned) } }, Alignment.Center) { NIcon("pin", size = 15.dp, tint = if (note.pinned) n.accent else n.tx3) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(if (note.title.isBlank()) AnnotatedString("Untitled") else highlight(note.title, query, n.accent), color = if (note.title.isBlank()) n.tx3 else n.tx, fontSize = 16.sp * sc, fontWeight = FontWeight.SemiBold, fontFamily = font, lineHeight = 20.sp * sc, maxLines = 3, overflow = TextOverflow.Ellipsis)
        val snippet = note.text.ifBlank { note.transcript.ifBlank { note.atts.firstOrNull { it.ocr.isNotBlank() }?.ocr ?: "" } }.replace("\n", " ")
        if (snippet.isNotBlank()) {
            val qi = query.trim().split(" ").firstOrNull()?.takeIf { it.isNotEmpty() && !it.startsWith("#") }?.let { snippet.lowercase().indexOf(it.lowercase()) } ?: -1
            val s = if (qi > 60) "…" + snippet.substring(qi - 30) else snippet
            Spacer(Modifier.height(5.dp))
            Text(highlight(s.take(170), query, n.accent), color = n.tx2, fontSize = 13.sp * sc, fontFamily = font, lineHeight = 18.sp * sc, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        if (note.tasks.isNotEmpty()) {
            val open = note.tasks.filter { !it.done }
            Spacer(Modifier.height(8.dp))
            open.take(3).forEach { t ->
                Row(Modifier.padding(vertical = 2.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
                    Box(Modifier.size(14.dp).border(1.6.dp, n.tx3, RoundedCornerShape(5.dp)))
                    Text(highlight(t.text, query, n.accent), color = n.tx2, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (open.size > 3) T("+${open.size - 3} more", 12.sp, n.tx3)
            Spacer(Modifier.height(7.dp)); Bar((note.tasks.size - open.size).toFloat() / note.tasks.size)
        }
        note.atts.firstOrNull { it.kind == "image" }?.let { a ->
            val bmp = rememberBitmap(store.attFile(a.id), 500)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(12.dp)).background(n.s2)) { if (bmp != null) Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        val au = note.atts.firstOrNull { it.kind == "audio" }
        if (au != null || note.kind == "voice") {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.height(18.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
                for (i in 0 until 22) Box(Modifier.width(3.dp).height((4 + kotlin.math.abs(kotlin.math.sin(i * 1.7 + note.created % 7)) * 13).dp).clip(CircleShape).background(n.accent.copy(.8f)))
                if (au != null) T(fmtDur(au.dur), 11.sp, n.tx3, modifier = Modifier.padding(start = 6.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            val f = folders.firstOrNull { it.id == note.folder }
            if (f != null) T("${f.emoji} ${f.name}", 11.sp, n.tx3, maxLines = 1, modifier = Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
            T(if (trash) "deleted ${ago(note.deleted)}" else ago(note.updated), 11.sp, n.tx3, maxLines = 1)
        }
        if (note.tags.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { note.tags.take(2).forEach { Box(Modifier.clip(CircleShape).background(n.s2).padding(horizontal = 8.dp, vertical = 2.dp)) { T("#$it", 11.sp, n.tx2, maxLines = 1) } } }
        }
        if (trash) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Restore", "restore") { store.restore(note.id) }
                Btn("Delete", "trash", danger = true) { store.purge(note.id); store.say("Deleted forever") }
            }
        }
    }
}

fun lerpC(a: Color, b: Color, f: Float) = androidx.compose.ui.graphics.lerp(a, b, f)

/** The "Folded N" app-icon glyph: an N whose corner is folded over like a notebook page, plus a capture spark. Drawn in the 108-unit icon grid. */
@Composable
fun AppGlyph(size: androidx.compose.ui.unit.Dp, dark: Boolean = false) {
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        val s = this.size.width / 66f   // the 66-unit adaptive-icon safe zone fills the box
        fun p(vararg xy: Float) = androidx.compose.ui.graphics.Path().apply { for (k in xy.indices step 2) { val x = (xy[k] - 21f) * s; val y = (xy[k + 1] - 21f) * s; if (k == 0) moveTo(x, y) else lineTo(x, y) }; close() }
        drawPath(p(33f, 78f, 33f, 30f, 45f, 30f, 63f, 58f, 63f, 30f, 75f, 30f, 75f, 66f, 63f, 78f, 45f, 50f, 45f, 78f), if (dark) Color(0xFF312E81) else Color.White)
        drawPath(p(75f, 66f, 63f, 78f, 63f, 66f), if (dark) Color(0xFFF59E0B) else Color(0xFFFBBF24))
        drawPath(p(79f, 20f, 81f, 27f, 88f, 29f, 81f, 31f, 79f, 38f, 77f, 31f, 70f, 29f, 77f, 27f), if (dark) Color(0xFFF59E0B) else Color(0xFFFDE68A))
    }
}
