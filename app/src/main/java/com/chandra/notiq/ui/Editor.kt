package com.chandra.notiq.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.os.Build
import android.webkit.MimeTypeMap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.chandra.notiq.data.*
import com.chandra.notiq.data.Reminders
import com.chandra.notiq.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(store: NotiqStore, id: String, ctl: Ctl, onClose: () -> Unit) {
    val n = N
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val note = store.get(id) ?: run { LaunchedEffect(Unit) { onClose() }; return }
    val font = LocalNoteFont.current; val sc = LocalNoteScale.current
    var title by remember(id) { mutableStateOf(note.title) }
    var body by remember(id) { mutableStateOf(TextFieldValue(note.body)) }
    var tasksOpen by remember(id) { mutableStateOf(note.kind == "todo") }
    var sheet by remember { mutableStateOf<String?>(null) }
    var tagText by remember(id) { mutableStateOf("") }
    var viewing by remember { mutableStateOf<Att?>(null) }
    val busyOcr = remember { mutableStateListOf<String>() }
    val tint = NOTE_COLORS[note.color]?.takeIf { note.color.isNotEmpty() } ?: n.accent
    BackHandler { onClose() }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> scope.launch { uris.forEach { store.importUri(id, it) }; if (uris.isNotEmpty()) store.say("Attached") } }

    Column(Modifier.fillMaxSize().background(n.bg).background(Brush.verticalGradient(listOf(tint.copy(.22f), Color.Transparent), endY = 700f)).statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            IconBtn("back") { onClose() }
            Row(Modifier.padding(start = 4.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(if (store.saving) Color(0xFFFFB84D) else Color(0xFF3DDC97)))
                T(if (store.saving) "Saving…" else "Saved", 12.sp, n.tx3)
            }
            Spacer(Modifier.weight(1f))
            IconBtn("star", note.fav) { store.edit(id) { it.copy(fav = !it.fav) } }
            IconBtn("pin", note.pinned) { store.edit(id) { it.copy(pinned = !it.pinned) }; store.say(if (!note.pinned) "Pinned to top" else "Unpinned") }
            IconBtn("more") { sheet = "more" }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            // title
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                if (title.isEmpty()) T("Title", 28.sp * sc, n.tx3, FontWeight.Bold, font = font)
                BasicTextField(title, { title = it; store.edit(id) { n -> n.copy(title = it) } }, textStyle = TextStyle(color = n.tx, fontSize = 28.sp * sc, fontWeight = FontWeight.Bold, fontFamily = font), cursorBrush = SolidColor(n.accent), modifier = Modifier.fillMaxWidth())
            }
            // meta
            val folder = store.folders.firstOrNull { it.id == note.folder }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Pill(onClick = { sheet = "folder" }) { if (folder != null) T(folder.emoji, 13.sp) else NIcon("folder", 14.dp, tint = n.tx2); T(folder?.name ?: "No folder", 12.5.sp, n.tx2) }
                Pill(onClick = { sheet = "color" }) { Box(Modifier.size(14.dp).clip(CircleShape).border(2.dp, n.bd, CircleShape).background(NOTE_COLORS[note.color] ?: Color.Transparent)); T("Color", 12.5.sp, n.tx2) }
                note.tags.forEach { t -> Row(Modifier.height(30.dp).clip(CircleShape).background(n.accent.copy(.14f)).padding(start = 11.dp, end = 6.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { T("#$t", 12.5.sp, n.accent); Box(Modifier.size(20.dp).tap { store.edit(id) { it.copy(tags = it.tags - t) } }, Alignment.Center) { NIcon("x", 12.dp, tint = n.accent) } } }
                Pill { NIcon("tag", 14.dp, tint = n.tx2)
                    BasicTextField(tagText, { v -> if (v.endsWith(" ") || v.endsWith(",")) { addTag(store, id, v); tagText = "" } else tagText = v }, singleLine = true, textStyle = TextStyle(color = n.tx, fontSize = 12.5.sp), cursorBrush = SolidColor(n.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { addTag(store, id, tagText); tagText = "" }),
                        decorationBox = { inner -> Box(Modifier.width(80.dp)) { if (tagText.isEmpty()) T("Add tag", 12.5.sp, n.tx3); inner() } })
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                Chip("Checklist", icon = "checksq") { tasksOpen = true }
                Chip("Voice", icon = "mic") { ctl.voice(id) }
                Chip("Scan", icon = "scan") { ctl.scan(id) }
                Chip("Attach", icon = "clip") { pick.launch(arrayOf("*/*")) }
            }
            // tasks
            if (note.tasks.isNotEmpty() || tasksOpen) TasksBlock(note, store) { sheet = "task:$it" }
            // voice
            val audios = note.atts.filter { it.kind == "audio" }
            if (audios.isNotEmpty() || note.transcript.isNotBlank()) Block("mic", "Voice recording${if (audios.size > 1) "s" else ""}", "searchable") {
                audios.forEach { a ->
                    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(16.dp)).background(n.card).border(1.dp, n.bd, RoundedCornerShape(16.dp)).padding(12.dp)) {
                        AudioPlayer(store.attFile(a.id), a.dur)
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { T("${a.name} · ${fmtDur(a.dur)}", 12.5.sp, n.tx2, maxLines = 1, modifier = Modifier.weight(1f)); Btn("", "trash", danger = true) { store.removeAtt(id, a.id) } }
                    }
                }
                T("TRANSCRIPT", 11.sp, n.tx3, FontWeight.SemiBold, Modifier.padding(vertical = 6.dp))
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(n.s1).border(1.dp, n.bd, RoundedCornerShape(14.dp)).padding(11.dp).defaultMinSize(minHeight = 60.dp)) {
                    if (note.transcript.isEmpty()) T("Transcript appears here. You can edit it.", 14.sp, n.tx3)
                    BasicTextField(note.transcript, { v -> store.edit(id) { it.copy(transcript = v) } }, textStyle = TextStyle(color = n.tx, fontSize = 14.sp, lineHeight = 21.sp), cursorBrush = SolidColor(n.accent), modifier = Modifier.fillMaxWidth())
                }
                Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
                    Btn("Add to note", "note") { val t = note.transcript.trim(); body = body.insertAtEnd("\n\n$t"); store.edit(id) { it.copy(body = body.text) } }
                    Btn("Copy", "copy") { copyText(ctx, note.transcript); store.say("Copied") }
                }
            }
            // attachments
            val files = note.atts.filter { it.kind != "audio" }
            if (files.isNotEmpty()) Block("clip", "Attachments · ${files.size}") {
                files.forEach { a ->
                    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(16.dp)).background(n.card).border(1.dp, n.bd, RoundedCornerShape(16.dp))) {
                        if (a.kind == "image") { val bmp = rememberBitmap(store.attFile(a.id), 1000); Box(Modifier.fillMaxWidth().heightIn(max = 230.dp).background(n.s2).tap { viewing = a }) { if (bmp != null) androidx.compose.foundation.Image(bmp, null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth) } }
                        Row(Modifier.fillMaxWidth().padding(10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                            if (a.kind != "image") NIcon("file", tint = n.tx2)
                            T("${a.name} · ${if (a.size > 1_000_000) "%.1f MB".format(a.size / 1e6) else "${maxOf(1, a.size / 1000)} KB"}", 12.5.sp, n.tx2, maxLines = 1, modifier = Modifier.weight(1f))
                            if (a.kind == "image" && a.ocr.isBlank()) Btn(if (a.id in busyOcr) "Reading…" else "Extract text", "ocr") { if (a.id !in busyOcr) { busyOcr += a.id; scope.launch { val r = runOcr(store.attFile(a.id)); busyOcr -= a.id; if (r == null) store.say("Text recognition is unavailable on this device") else { store.setOcr(id, a.id, r); store.say(if (r.isBlank()) "No text found in image" else "Text extracted ✨") } } } }
                            if (a.kind != "image") Btn("Open") { openFile(ctx, store, a) }
                            Btn("", "trash", danger = true) { store.removeAtt(id, a.id) }
                        }
                        if (a.ocr.isNotBlank()) {
                            T(a.ocr, 13.sp, n.tx2, modifier = Modifier.padding(horizontal = 12.dp), lineHeight = 19.sp)
                            Row(Modifier.padding(12.dp), Arrangement.spacedBy(8.dp)) {
                                Btn("Add to note", "note", primary = true) { body = body.insertAtEnd("\n\n" + a.ocr); store.edit(id) { it.copy(body = body.text) }; store.say("Added to note") }
                                Btn("Copy", "copy") { copyText(ctx, a.ocr); store.say("Copied") }
                            }
                        }
                    }
                }
            }
            // body
            Spacer(Modifier.height(8.dp))
            BasicTextField(
                body, { nv -> val v = autoContinue(body, nv); body = v; store.edit(id) { it.copy(body = v.text) } },
                textStyle = TextStyle(color = n.tx, fontSize = 16.5.sp * sc, lineHeight = 26.sp * sc, fontFamily = font), cursorBrush = SolidColor(n.accent), visualTransformation = MdTransform(n),
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 260.dp),
                decorationBox = { inner -> Box(Modifier.padding(vertical = 8.dp)) { if (body.text.isEmpty()) T("Start writing… try “# ” for a heading or “- ” for a list", 16.5.sp * sc, n.tx3, font = font); inner() } },
            )
            Spacer(Modifier.height(40.dp))
        }
        // toolbar
        Row(Modifier.fillMaxWidth().background(n.glass).horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
            @Composable fun TB(label: String, bold: Boolean = true, f: (TextFieldValue) -> TextFieldValue) = Box(Modifier.defaultMinSize(38.dp, 38.dp).clip(RoundedCornerShape(11.dp)).tap { body = f(body); store.edit(id) { it.copy(body = body.text) } }, Alignment.Center) { T(label, 14.sp, n.tx2, if (bold) FontWeight.Bold else FontWeight.Normal, Modifier.padding(horizontal = 6.dp)) }
            TB("B") { it.wrap("**") }; TB("I") { it.wrap("*") }; TB("S") { it.wrap("~~") }; TB("</>") { it.wrap("`") }
            Box(Modifier.width(1.dp).height(22.dp).background(n.bd))
            TB("H1") { it.linePrefix("# ") }; TB("H2") { it.linePrefix("## ") }; TB("•") { it.linePrefix("- ") }; TB("1.") { it.linePrefix("1. ") }; TB("❝") { it.linePrefix("> ") }; TB("—") { it.insertAtCursor("\n---\n") }
        }
        val words = note.text.split(Regex("\\s+")).count { it.isNotBlank() }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 6.dp), Arrangement.SpaceBetween) {
            T("$words word${if (words == 1) "" else "s"}${if (note.tasks.isNotEmpty()) " · ${note.tasks.count { it.done }}/${note.tasks.size} tasks" else ""}", 11.5.sp, n.tx3)
            T("Created " + SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(note.created)), 11.5.sp, n.tx3)
        }
    }

    // ---- sheets ----
    when (val s = sheet) {
        "color" -> Sheet({ sheet = null }) {
            T("Note color", 18.sp, weight = FontWeight.Bold); Spacer(Modifier.height(14.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                NOTE_COLORS.forEach { (k, c) -> Box(Modifier.size(38.dp).clip(RoundedCornerShape(14.dp)).background(if (k.isEmpty()) n.s2 else c).then(if (note.color == k) Modifier.border(3.dp, n.tx, RoundedCornerShape(14.dp)) else Modifier).tap { store.edit(id) { it.copy(color = k) }; sheet = null }, Alignment.Center) { if (k.isEmpty()) NIcon("x", 16.dp, tint = n.tx2) } }
            }
        }
        "folder" -> Sheet({ sheet = null }) {
            T("Move to folder", 18.sp, weight = FontWeight.Bold)
            SheetRow("x", "No folder", if (note.folder == null) "✓" else null) { store.edit(id) { it.copy(folder = null) }; sheet = null }
            store.folders.forEach { f -> SheetRow(null, "${f.emoji}  ${f.name}", if (note.folder == f.id) "✓" else null) { store.edit(id) { it.copy(folder = f.id) }; sheet = null } }
            SheetRow("plus", "New folder…") { sheet = "newfolder" }
        }
        "newfolder" -> AskSheet("New folder", "Folder name", "Create", onDismiss = { sheet = null }) { v -> val f = store.addFolder(v); store.edit(id) { it.copy(folder = f.id) } }
        "more" -> Sheet({ sheet = null }) {
            T(note.title.ifBlank { "Untitled" }, 18.sp, weight = FontWeight.Bold, maxLines = 1)
            SheetRow("copy", "Duplicate") { sheet = null; store.duplicate(id) }
            SheetRow("download", "Export as Markdown") { sheet = null; val f = File(ctx.cacheDir, "share").apply { mkdirs() }.resolve((note.title.ifBlank { "note" }).replace(Regex("[^\\w\\- ]+"), "") + ".md"); f.writeText(store.exportMarkdown(note)); shareFile(ctx, f, "text/markdown") }
            SheetRow("note", "Copy text") { sheet = null; copyText(ctx, note.text); store.say("Copied") }
            SheetRow("trash", "Move to Recently deleted", danger = true) { sheet = null; store.trash(id); onClose() }
        }
        else -> if (s != null && s.startsWith("task:")) TaskSheet(store, id, s.removePrefix("task:")) { sheet = null }
    }
    viewing?.let { a -> ImageViewer(store.attFile(a.id), a.name) { viewing = null } }
}

private fun addTag(store: NotiqStore, id: String, raw: String) {
    val t = raw.trim().trimStart('#').trim(',', ' ').lowercase(); if (t.isEmpty()) return
    store.edit(id) { if (t in it.tags) it else it.copy(tags = it.tags + t) }
}

fun TextFieldValue.insertAtEnd(s: String) = copy(text = text + s, selection = androidx.compose.ui.text.TextRange((text + s).length))

fun copyText(ctx: Context, s: String) { (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Notiq", s)) }

fun openFile(ctx: Context, store: NotiqStore, a: Att) {
    val mime = if (a.kind == "pdf") "application/pdf" else MimeTypeMap.getSingleton().getMimeTypeFromExtension(a.name.substringAfterLast('.', "").lowercase()) ?: "*/*"
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", store.attFile(a.id))
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { store.say("No app found to open this file") }
}

@Composable
private fun Pill(onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) {
    val n = N
    Row(Modifier.height(30.dp).clip(CircleShape).background(n.s1).border(1.dp, n.bd, CircleShape).then(if (onClick != null) Modifier.tap(onClick) else Modifier).padding(horizontal = 11.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically, content = content)
}

@Composable
private fun Block(icon: String, title: String, trailing: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val n = N
    Column(Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(20.dp)).background(n.s1).border(1.dp, n.bd, RoundedCornerShape(20.dp)).padding(14.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) { NIcon(icon, 16.dp, tint = n.accent); T(title, 13.sp, n.tx2, FontWeight.SemiBold) }
            if (trailing != null) T(trailing, 12.sp, n.tx3)
        }
        content()
    }
}

@Composable
private fun TasksBlock(note: Note, store: NotiqStore, onMore: (String) -> Unit) {
    val n = N
    var newTask by remember { mutableStateOf("") }
    var histOpen by remember { mutableStateOf(false) }
    val open = note.tasks.filter { !it.done }; val done = note.tasks.filter { it.done }
    val pct = if (note.tasks.isEmpty()) 0f else done.size.toFloat() / note.tasks.size
    Block("checksq", "Checklist", "${done.size}/${note.tasks.size} · ${(pct * 100).toInt()}%") {
        Bar(pct, Modifier.padding(bottom = 6.dp))
        @Composable fun Row1(t: Task) {
            var text by remember(t.id) { mutableStateOf(t.text) }
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                CheckBox(t.done) { store.toggleTask(note.id, t.id); if (note.tasks.all { it.done || it.id == t.id } && !t.done) store.say("All tasks done 🎉") }
                Column(Modifier.weight(1f)) {
                    BasicTextField(text, { text = it; store.edit(note.id) { nn -> nn.copy(tasks = nn.tasks.map { x -> if (x.id == t.id) x.copy(text = it) else x }) } }, textStyle = TextStyle(color = if (t.done) n.tx3 else n.tx, fontSize = 15.sp, textDecoration = if (t.done) TextDecoration.LineThrough else null), cursorBrush = SolidColor(n.accent), modifier = Modifier.fillMaxWidth())
                    if (!t.done) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        dueLabel(t.due)?.let { DueChip(it) }
                        if (t.remind > 0) DueChip(DueLabel(SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(t.remind)), ""), "bell")
                    } else if (t.doneAt > 0) T("Done ${ago(t.doneAt)} ago", 11.sp, n.tx3)
                }
                Box(Modifier.size(30.dp).tap { onMore(t.id) }, Alignment.Center) { NIcon("more", tint = n.tx3) }
            }
        }
        open.forEach { key(it.id) { Row1(it) } }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            NIcon("plus", tint = n.tx3)
            Box(Modifier.weight(1f).padding(vertical = 8.dp)) {
                if (newTask.isEmpty()) T("Add a task… try “pay rent friday”", 15.sp, n.tx3, maxLines = 1)
                BasicTextField(newTask, { newTask = it }, singleLine = true, textStyle = TextStyle(color = n.tx, fontSize = 15.sp), cursorBrush = SolidColor(n.accent), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), keyboardActions = KeyboardActions(onNext = { if (newTask.isNotBlank()) { store.addTask(note.id, newTask); newTask = "" } }), modifier = Modifier.fillMaxWidth())
            }
        }
        if (done.isNotEmpty()) {
            T("${if (histOpen) "▾" else "▸"} Completed · ${done.size}", 12.5.sp, n.tx3, modifier = Modifier.tap { histOpen = !histOpen }.padding(vertical = 8.dp))
            if (histOpen) done.forEach { key(it.id) { Row1(it) } }
        }
    }
}

fun openExactAlarmSettings(ctx: android.content.Context) {
    if (Build.VERSION.SDK_INT >= 31) runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:" + ctx.packageName))) }
}

@Composable
private fun TaskSheet(store: NotiqStore, noteId: String, taskId: String, onDismiss: () -> Unit) {
    val n = N; val ctx = LocalContext.current
    val t = store.get(noteId)?.tasks?.firstOrNull { it.id == taskId } ?: run { onDismiss(); return }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun remind(ts: Long, until: String = "") {
        if (ts > 0 && Build.VERSION.SDK_INT >= 33 && !Reminders.canNotify(ctx)) perm.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        store.updateTask(noteId, taskId) { it.copy(remind = ts, until = until) }
        if (ts > 0 && !Reminders.canExact(ctx)) store.say("Allow exact alarms so alerts arrive on the minute", "Allow") { openExactAlarmSettings(ctx) }
    }
    fun pickDate(min: String = "", then: (String) -> Unit) {
        val c = Calendar.getInstance()
        DatePickerDialog(ctx, { _, y, m, d -> then("%04d-%02d-%02d".format(y, m + 1, d)) }, c[Calendar.YEAR], c[Calendar.MONTH], c[Calendar.DAY_OF_MONTH]).apply {
            parseDay(min)?.let { datePicker.minDate = it.time } ?: run { datePicker.minDate = System.currentTimeMillis() - 1000 }
        }.show()
    }
    /** Start date → End date → time of day: a daily reminder period. */
    fun pickPeriod() = pickDate { start -> pickDate(start) { end ->
        val c = Calendar.getInstance().apply { time = parseDay(start)!! }
        TimePickerDialog(ctx, { _, h, m -> remind(c.apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0) }.timeInMillis, if (end == start) "" else end) }, 9, 0, false).show()
    } }
    fun pickDateTime() = pickDate { day ->
        val d = parseDay(day)!!; val c = Calendar.getInstance().apply { time = d }
        TimePickerDialog(ctx, { _, h, m -> remind(c.apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0) }.timeInMillis) }, 9, 0, false).show()
    }
    fun nextMonday() = dstr(((8 - Calendar.getInstance()[Calendar.DAY_OF_WEEK] + 1) % 7).let { if (it == 0) 7 else it })
    Sheet(onDismiss) {
        T(t.text, 18.sp, weight = FontWeight.Bold, maxLines = 2)
        SectionLabel("Deadline")
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            Chip("Today", t.due == dstr(0), small = true) { store.updateTask(noteId, taskId) { it.copy(due = dstr(0)) } }
            Chip("Tomorrow", t.due == dstr(1), small = true) { store.updateTask(noteId, taskId) { it.copy(due = dstr(1)) } }
            Chip("Next Monday", t.due == nextMonday(), small = true) { store.updateTask(noteId, taskId) { it.copy(due = nextMonday()) } }
            Chip("Pick date…", icon = "cal", small = true) { pickDate { d -> store.updateTask(noteId, taskId) { it.copy(due = d) } } }
            Chip("None", t.due.isEmpty(), small = true) { store.updateTask(noteId, taskId) { it.copy(due = "") } }
        }
        SectionLabel("Reminder")
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            Chip("In 1 hour", small = true) { remind(System.currentTimeMillis() + 3_600_000) }
            Chip("This evening", small = true) { remind(Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 18); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis.let { if (it < System.currentTimeMillis()) it + 86_400_000 else it }) }
            Chip("Tomorrow 9am", small = true) { remind(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis) }
            Chip("Pick time…", icon = "bell", small = true) { pickDateTime() }
            Chip("None", t.remind == 0L, small = true) { remind(0) }
        }
        SectionLabel("Daily reminder period")
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            Chip("Start → End date…", t.until.isNotBlank(), icon = "cal", small = true) { pickPeriod() }
            if (t.remind > 0) Chip("Change end date", small = true) { pickDate(dstr(ts = t.remind)) { end -> remind(t.remind, if (end <= dstr(ts = t.remind)) "" else end) } }
            if (t.until.isNotBlank()) Chip("One-time only", small = true) { remind(t.remind, "") }
        }
        if (t.remind > 0) {
            val fmt = SimpleDateFormat("EEE, MMM d", Locale.getDefault()); val clock = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(t.remind))
            val range = if (t.until.isNotBlank()) "Every day ${fmt.format(Date(t.remind))} → ${fmt.format(parseDay(t.until) ?: Date(t.remind))} at $clock" else "Reminds ${fmt.format(Date(t.remind))} · $clock"
            T(range, 13.sp, n.accent, modifier = Modifier.padding(top = 10.dp))
            T("Alerts 30 · 20 · 10 · 5 min before, and at the time, with this note’s details", 12.sp, n.tx3, modifier = Modifier.padding(top = 2.dp))
            Reminders.nextAlert(t.remind, t.until, System.currentTimeMillis())?.let { nx ->
                T("Next alert: " + SimpleDateFormat("EEE h:mm a", Locale.getDefault()).format(Date(nx.at)) + if (nx.lead > 0) " (${nx.lead} min before)" else " (on time)", 12.sp, n.tx2, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Btn("Delete", "trash", danger = true, big = true, modifier = Modifier.weight(1f)) { store.deleteTask(noteId, taskId); onDismiss() }
            Btn("Done", primary = true, big = true, modifier = Modifier.weight(2f)) { onDismiss() }
        }
    }
}

@Composable
private fun AudioPlayer(file: File, durSec: Long) {
    val n = N
    val mp = remember { MediaPlayer() }
    var prepared by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var pos by remember { mutableFloatStateOf(0f) }
    val total = (durSec * 1000f).coerceAtLeast(1f)
    DisposableEffect(Unit) { onDispose { runCatching { mp.release() } } }
    LaunchedEffect(playing) { while (playing) { pos = mp.currentPosition.toFloat(); delay(150) } }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(n.grad).tap {
            runCatching {
                if (!prepared) { mp.setDataSource(file.path); mp.prepare(); mp.setOnCompletionListener { playing = false; pos = 0f }; prepared = true }
                if (playing) { mp.pause(); playing = false } else { mp.start(); playing = true }
            }
        }, Alignment.Center) { NIcon(if (playing) "pause" else "play", tint = Color.White) }
        Slider(pos.coerceIn(0f, total), { pos = it; if (prepared) mp.seekTo(it.toInt()) }, valueRange = 0f..total, modifier = Modifier.weight(1f), colors = SliderDefaults.colors(thumbColor = n.accent, activeTrackColor = n.accent, inactiveTrackColor = n.s2))
    }
}

@Composable
private fun ImageViewer(file: File, name: String, onDismiss: () -> Unit) {
    val bmp = rememberBitmap(file, 2000)
    androidx.compose.ui.window.Dialog(onDismiss, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(.92f)).tap(onDismiss), Alignment.Center) {
            if (bmp != null) androidx.compose.foundation.Image(bmp, name, Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit)
        }
    }
}
