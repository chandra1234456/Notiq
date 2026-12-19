package com.chandra.notiq.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.chandra.notiq.data.*
import com.chandra.notiq.ui.theme.*
import java.text.SimpleDateFormat
import java.util.*

class Ctl(val voice: (String?) -> Unit, val scan: (String?) -> Unit, val open: (String) -> Unit)

@Composable
private fun Field(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, ime: ImeAction = ImeAction.Done, onDone: () -> Unit = {}) {
    val n = N
    Box(modifier, Alignment.CenterStart) {
        if (value.isEmpty()) T(hint, 15.sp, n.tx3, maxLines = 1)
        BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(color = n.tx, fontSize = 15.sp), cursorBrush = SolidColor(n.accent),
            keyboardOptions = KeyboardOptions(imeAction = ime), keyboardActions = KeyboardActions(onAny = { onDone() }), modifier = Modifier.fillMaxWidth())
    }
}

// ======================================================= NOTES
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun NotesScreen(store: NotiqStore, ctl: Ctl) {
    val n = N
    val focus = LocalFocusManager.current
    val vt = viewTitle(store)
    val list = store.query()
    val q = store.query.trim()
    val filtering = q.isNotEmpty() || store.cat != "all" || store.tagFilter != null || store.dateFilter != "any" || store.view != null
    BackHandler(store.searching || store.view != null) {
        if (store.searching) { store.query = ""; store.searching = false; store.tagFilter = null; store.dateFilter = "any"; focus.clearFocus() }
        else { store.view = null; store.tab = "browse"; store.cat = "all" }
    }
    val grid = store.prefs.layout == "grid"
    LazyVerticalStaggeredGrid(
        StaggeredGridCells.Fixed(if (grid) 2 else 1), Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(18.dp, 18.dp, 18.dp, 140.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalItemSpacing = 12.dp,
    ) {
        item(span = StaggeredGridItemSpan.FullLine, key = "head") {
            Column {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
                    if (vt != null) Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        IconBtn("back") { store.view = null; store.tab = "browse"; store.cat = "all" }
                        SerifT(vt, if (vt.length > 14) 24.sp else 30.sp, Modifier.weight(1f, false), maxLines = 1)
                    } else Column {
                        T(SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date()).uppercase(), 12.sp, n.tx3, FontWeight.SemiBold)
                        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                        SerifT(when { h < 5 -> "Still up?"; h < 12 -> "Good morning"; h < 18 -> "Good afternoon"; else -> "Good evening" })
                    }
                    if (store.view == "trash") Btn("Empty", danger = true, modifier = Modifier.padding(start = 8.dp)) { store.emptyTrash(); store.say("Trash emptied") }
                    else if (vt == null) IconBtn(if (grid) "list" else "grid") { store.updatePrefs(store.prefs.copy(layout = if (grid) "list" else "grid")) }
                }
                Spacer(Modifier.height(14.dp))
                // search bar
                Row(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(16.dp)).background(n.s1).border(1.dp, if (store.searching) n.accent else n.bd, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    NIcon("search", tint = n.tx2)
                    Box(Modifier.weight(1f).onFocusChanged { if (it.isFocused) store.searching = true }) { Field(store.query, { store.query = it }, "Search notes, #tags, voice, scans…", ime = ImeAction.Search) { store.addRecent(store.query.trim()); focus.clearFocus() } }
                    if (store.searching) T("Cancel", 14.sp, n.accent, FontWeight.SemiBold, Modifier.tap { store.query = ""; store.searching = false; store.tagFilter = null; store.dateFilter = "any"; focus.clearFocus() })
                }
                if (vt == null && !store.searching) {
                    Spacer(Modifier.height(12.dp)); Capture(store, ctl)
                    Spacer(Modifier.height(12.dp)); StatsRow(store)
                }
                if (store.searching) {
                    Spacer(Modifier.height(12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("any" to "Any time", "today" to "Today", "7" to "7 days", "30" to "30 days")) { (k, l) -> Chip(l, store.dateFilter == k, "cal", small = true) { store.dateFilter = k } }
                    }
                    val tags = store.allTags().take(10)
                    if (tags.isNotEmpty()) { Spacer(Modifier.height(8.dp)); LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(tags) { (t, _) -> Chip("#$t", store.tagFilter == t, small = true) { store.tagFilter = if (store.tagFilter == t) null else t } } } }
                    if (q.isEmpty() && store.recents.isNotEmpty()) {
                        SectionLabel("Recent searches") { T("Clear", 13.sp, n.accent, modifier = Modifier.tap { store.recents.clear(); store.save() }) }
                        store.recents.toList().forEach { r -> Row(Modifier.fillMaxWidth().tap { store.query = r }.padding(vertical = 11.dp, horizontal = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { NIcon("clock", tint = n.tx3); T(r, 15.sp, n.tx2) } }
                    }
                }
                Spacer(Modifier.height(14.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("all" to "All", "text" to "Text", "tasks" to "Checklists", "voice" to "Voice", "scan" to "Scans")) { (k, l) -> Chip(l, store.cat == k) { store.cat = k } }
                    item { val lbl = mapOf("updated" to "Recent", "created" to "Newest", "title" to "A–Z")[store.prefs.sort] ?: "Recent"; Chip(lbl, icon = "sliders") { val o = listOf("updated", "created", "title"); store.updatePrefs(store.prefs.copy(sort = o[(o.indexOf(store.prefs.sort) + 1) % 3])) } }
                }
                if (store.view == "trash") T("Notes are permanently removed after 30 days.", 12.5.sp, n.tx3, modifier = Modifier.padding(top = 14.dp, start = 4.dp))
                if (q.isNotEmpty()) T("${list.size} result${if (list.size == 1) "" else "s"}", 12.5.sp, n.tx3, modifier = Modifier.padding(top = 14.dp, start = 4.dp))
            }
        }
        if (list.isEmpty()) item(span = StaggeredGridItemSpan.FullLine, key = "empty") {
            if (q.isNotEmpty()) Empty("🔍", "Nothing found", "Try another word, a #tag or a different filter.") else if (store.view == "trash") Empty("🗑️", "Trash is empty", "") else Empty("✨", "Nothing here yet", "Tap + to create your first note.")
        }
        else if (!filtering) {
            val pinned = list.filter { it.pinned }
            if (pinned.isNotEmpty()) { item(span = StaggeredGridItemSpan.FullLine, key = "ph") { SectionLabel("Pinned") }; items(pinned, key = { it.id }) { NoteCard(it, q, store.folders, store) { ctl.open(it.id) } } }
            item(span = StaggeredGridItemSpan.FullLine, key = "nh") { SectionLabel("Notes") }
            items(list.filter { !it.pinned }, key = { it.id }) { NoteCard(it, q, store.folders, store) { ctl.open(it.id) } }
        } else items(list, key = { it.id }) { NoteCard(it, q, store.folders, store) { ctl.open(it.id) } }
    }
}

private fun viewTitle(s: NotiqStore): String? {
    val v = s.view ?: return null
    return when {
        v == "pinned" -> "Pinned"; v == "fav" -> "Favorites"; v == "voice" -> "Voice notes"; v == "scan" -> "Scans"; v == "trash" -> "Recently deleted"; v == "imported" -> "Imported"
        v.startsWith("folder:") -> s.folders.firstOrNull { it.id == v.removePrefix("folder:") }?.let { it.emoji + " " + it.name } ?: "Folder"
        v.startsWith("tag:") -> "#" + v.removePrefix("tag:"); else -> ""
    }
}

@Composable
private fun Capture(store: NotiqStore, ctl: Ctl) {
    val n = N
    var text by remember { mutableStateOf("") }
    fun send() {
        val v = text.trim(); if (v.isEmpty()) return
        val note = store.create { it.copy(title = if (v.length > 60) v.take(57) + "…" else v, body = if (v.length > 60) v else "") }
        text = ""; store.say("Captured ✨", "Open") { ctl.open(note.id) }
    }
    val shape = RoundedCornerShape(20.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(listOf(lerpC(n.card, n.accent, .2f), n.card))).border(1.dp, lerpC(n.bd, n.accent, .3f), shape).padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Field(text, { text = it }, "Capture a thought…", Modifier.weight(1f), ImeAction.Send) { send() }
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(n.s2).tap { ctl.voice(null) }, Alignment.Center) { NIcon("mic") }
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(n.s2).tap { ctl.scan(null) }, Alignment.Center) { NIcon("scan") }
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(n.grad).tap { send() }, Alignment.Center) { NIcon("send", tint = Color.White) }
    }
}

@Composable
private fun StatsRow(store: NotiqStore) {
    val n = N
    val st = store.todayStats()
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
        Row(Modifier.weight(1.25f).fillMaxHeight().clip(RoundedCornerShape(20.dp)).background(n.card).border(1.dp, n.bd, RoundedCornerShape(20.dp)).tap { store.tab = "tasks" }.padding(14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Ring(st.pct, 58.dp, 6.dp)
            Column { T("${st.pct}%", 22.sp, weight = FontWeight.Bold); T(if (st.total > 0) "${st.done}/${st.total} due today" else "${st.open} open tasks", 12.sp, n.tx3) }
        }
        Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(20.dp)).background(n.card).border(1.dp, n.bd, RoundedCornerShape(20.dp)).padding(14.dp), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { NIcon("flame", tint = Color(0xFFFF9D4D)); T("${store.streak()}", 22.sp, weight = FontWeight.Bold) }
            T("day streak", 12.sp, n.tx3)
        }
    }
}

// ======================================================= TASKS
@Composable
fun TasksScreen(store: NotiqStore, ctl: Ctl) {
    val n = N
    val st = store.todayStats()
    val all = store.notes.filter { !it.isTrashed }.flatMap { note -> note.tasks.map { note to it } }
    val t0 = dstr(0); val wk = dstr(7)
    val open = all.filter { !it.second.done }
    val done = all.filter { it.second.done }.sortedByDescending { it.second.doneAt }
    val groups = listOf(
        "Overdue" to open.filter { it.second.due.isNotEmpty() && it.second.due < t0 },
        "Today" to open.filter { it.second.due == t0 },
        "Next 7 days" to open.filter { it.second.due > t0 && it.second.due <= wk },
        "Later" to open.filter { it.second.due > wk },
        "Anytime" to open.filter { it.second.due.isEmpty() },
    ).map { (k, v) -> k to v.sortedBy { it.second.due } }
    var tcap by remember { mutableStateOf("") }
    fun add() {
        val v = tcap.trim(); if (v.isEmpty()) return
        val inbox = store.notes.firstOrNull { !it.isTrashed && it.title == "Inbox" && it.kind == "todo" } ?: store.create("todo") { it.copy(title = "Inbox", color = "teal") }
        store.addTask(inbox.id, v); tcap = ""
    }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(18.dp, 18.dp, 18.dp, 140.dp)) {
        item {
            T("SMART TO-DO", 12.sp, n.tx3, FontWeight.SemiBold); SerifT("Tasks"); Spacer(Modifier.height(14.dp))
            val shape = RoundedCornerShape(26.dp)
            Row(Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(listOf(lerpC(n.card, n.accent, .24f), n.card))).border(1.dp, lerpC(n.bd, n.accent, .3f), shape).padding(18.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center) { Ring(st.pct, 96.dp, 9.dp); T("${st.pct}%", 22.sp, weight = FontWeight.Bold) }
                Column {
                    T(if (st.pct >= 100) "All clear! 🎉" else if (st.total > 0) "Today’s progress" else "Stay on top of it", 18.sp, weight = FontWeight.Bold)
                    T(if (st.total > 0) "${st.done} of ${st.total} done today" else "${st.open} open task${if (st.open == 1) "" else "s"}", 13.sp, n.tx2, modifier = Modifier.padding(top = 4.dp))
                    Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { NIcon("flame", 16.dp, tint = Color(0xFFFF9D4D)); T("${store.streak()}-day streak", 13.sp, Color(0xFFFF9D4D)) }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(n.card).border(1.dp, n.bd, RoundedCornerShape(20.dp)).padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Field(tcap, { tcap = it }, "Add task… “call Sam tomorrow”", Modifier.weight(1f)) { add() }
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(n.grad).tap { add() }, Alignment.Center) { NIcon("plus", tint = Color.White) }
            }
        }
        groups.forEach { (title, rows) ->
            if (rows.isNotEmpty()) {
                item(key = "h$title") { SectionLabel("$title · ${rows.size}") }
                item(key = "c$title") { TaskCard(rows, store, ctl) }
            }
        }
        if (open.isEmpty()) item { Empty("🌤️", "No open tasks", "") }
        if (done.isNotEmpty()) {
            item { Spacer(Modifier.height(14.dp)); T("COMPLETED HISTORY · ${done.size}", 12.sp, n.accent, FontWeight.SemiBold, Modifier.padding(start = 4.dp, top = 12.dp)) }
            done.groupBy { dstr(0, it.second.doneAt) }.forEach { (day, rows) ->
                item(key = "d$day") {
                    SectionLabel(if (day == t0) "Today" else if (day == dstr(-1)) "Yesterday" else parseDay(day)?.let { SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(it) } ?: day)
                    TaskCard(rows, store, ctl)
                }
            }
        }
    }
}

@Composable
private fun TaskCard(rows: List<Pair<Note, Task>>, store: NotiqStore, ctl: Ctl) {
    val n = N
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(n.card).border(1.dp, n.bd, RoundedCornerShape(20.dp)).padding(horizontal = 14.dp)) {
        rows.forEachIndexed { i, (note, t) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                CheckBox(t.done) { store.toggleTask(note.id, t.id) }
                Column(Modifier.weight(1f).tap { ctl.open(note.id) }) {
                    T(t.text, 15.sp, if (t.done) n.tx3 else n.tx, decoration = if (t.done) TextDecoration.LineThrough else null)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        T(note.title.ifBlank { "Untitled" }, 11.sp, n.tx3, maxLines = 1, modifier = Modifier.weight(1f, false))
                        if (!t.done) dueLabel(t.due)?.let { DueChip(it) }
                        if (!t.done && t.remind > 0) NIcon("bell", 12.dp, tint = n.tx3)
                    }
                }
            }
            if (i < rows.size - 1) Box(Modifier.fillMaxWidth().height(1.dp).background(n.bd))
        }
    }
}

@Composable
fun CheckBox(done: Boolean, onClick: () -> Unit) {
    val n = N
    val shape = RoundedCornerShape(9.dp)
    Box(Modifier.size(24.dp).clip(shape).then(if (done) Modifier.background(n.grad) else Modifier.border(2.dp, n.tx3, shape)).tap(onClick), Alignment.Center) { if (done) NIcon("check", 14.dp, tint = Color.White) }
}

// ======================================================= BROWSE
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun BrowseScreen(store: NotiqStore) {
    val n = N
    val live = store.notes.filter { !it.isTrashed }
    var newFolder by remember { mutableStateOf(false) }
    fun go(v: String) { store.view = v; store.tab = "notes"; store.query = ""; store.cat = "all"; store.tagFilter = null; store.dateFilter = "any"; store.searching = false }
    @Composable fun Tile(v: String, icon: String, label: String, count: Int, c1: Color, c2: Color, m: Modifier) {
        Column(m.clip(RoundedCornerShape(20.dp)).background(n.card).border(1.dp, n.bd, RoundedCornerShape(20.dp)).tap { go(v) }.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(13.dp)).background(Brush.linearGradient(listOf(c1, c2))), Alignment.Center) { NIcon(icon, tint = Color.White) }
            Column { T(label, 15.sp, weight = FontWeight.SemiBold); T("$count note${if (count == 1) "" else "s"}", 12.sp, n.tx3) }
        }
    }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(18.dp, 18.dp, 18.dp, 140.dp)) {
        item {
            T("LIBRARY", 12.sp, n.tx3, FontWeight.SemiBold); SerifT("Browse"); Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("fav", "star", "Favorites", live.count { it.fav }, Color(0xFFF5C542), Color(0xFFFF9A4D), Modifier.weight(1f))
                Tile("pinned", "pin", "Pinned", live.count { it.pinned }, Color(0xFF8B7BFF), Color(0xFFFF6AC1), Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("voice", "mic", "Voice", live.count { it.hasVoice }, Color(0xFFFF6AC1), Color(0xFFFF5D6C), Modifier.weight(1f))
                Tile("scan", "scan", "Scans", live.count { it.hasScan }, Color(0xFF2FD5C4), Color(0xFF4D9BFF), Modifier.weight(1f))
            }
            SectionLabel("Folders & collections") { Row(Modifier.tap { newFolder = true }, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { NIcon("plus", 16.dp, tint = n.accent); T("New", 13.sp, n.accent) } }
        }
        items(store.folders.toList(), key = { it.id }) { f ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(16.dp)).background(n.card).border(1.dp, n.bd, RoundedCornerShape(16.dp)).tap { go("folder:${f.id}") }.padding(12.dp, 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(n.s2), Alignment.Center) { T(f.emoji, 18.sp) }
                T(f.name, 15.sp, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); T("${live.count { it.folder == f.id }}", 14.sp, n.tx3); NIcon("chev", tint = n.tx3)
            }
        }
        item {
            SectionLabel("Tags")
            val tags = store.allTags()
            if (tags.isEmpty()) T("Add tags inside any note", 14.sp, n.tx3, modifier = Modifier.padding(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { tags.forEach { (t, c) -> Chip("#$t  $c") { go("tag:$t") } } }
            SectionLabel("Safety net")
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(n.card).border(1.dp, n.bd, RoundedCornerShape(16.dp)).tap { go("trash") }.padding(12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(n.s2), Alignment.Center) { NIcon("trash") }
                T("Recently deleted", 15.sp, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); T("${store.notes.count { it.isTrashed }}", 14.sp, n.tx3); NIcon("chev", tint = n.tx3)
            }
        }
    }
    if (newFolder) AskSheet("New folder", "e.g. Recipes", "Create", onDismiss = { newFolder = false }) { store.addFolder(it) }
}

@Composable
fun AskSheet(title: String, hint: String, ok: String, initial: String = "", onDismiss: () -> Unit, onOk: (String) -> Unit) {
    val n = N
    var v by remember { mutableStateOf(initial) }
    Sheet(onDismiss) {
        T(title, 18.sp, weight = FontWeight.Bold); Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(15.dp)).background(n.s1).border(1.dp, n.bd, RoundedCornerShape(15.dp)).padding(horizontal = 14.dp), Alignment.CenterStart) { Field(v, { v = it }, hint) { if (v.isNotBlank()) { onOk(v.trim()); onDismiss() } } }
        Spacer(Modifier.height(14.dp))
        Btn(ok, primary = true, big = true, modifier = Modifier.fillMaxWidth()) { if (v.isNotBlank()) { onOk(v.trim()); onDismiss() } }
    }
}

// ======================================================= STYLE
val APP_ICONS = listOf(
    Triple("aurora", "Indigo", 0xFF6366F1 to 0xFF3730A3), Triple("ink", "Ink", 0xFF1B1B24 to 0xFF3D3D52), Triple("sunset", "Sunset", 0xFFFF9A4D to 0xFFFF4F7B),
    Triple("mint", "Mint", 0xFF2FD5C4 to 0xFF3D8BFF), Triple("paper", "Paper", 0xFFF6F1E7 to 0xFFE3D8C0), Triple("neon", "Neon", 0xFF171726 to 0xFF2A1F5E),
)

fun applyLauncherIcon(ctx: Context, id: String) {
    val pm = ctx.packageManager
    APP_ICONS.forEach { (k, _, _) ->
        val cn = ComponentName(ctx, "com.chandra.notiq.Icon" + k.replaceFirstChar { it.uppercase() })
        pm.setComponentEnabledSetting(cn, if (k == id) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun StyleScreen(store: NotiqStore) {
    val n = N; val p = store.prefs; val ctx = LocalContext.current
    var hueOpen by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<List<Note>?>(null) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
            val parsed = text?.let { MdImport.parse(it) }.orEmpty()
            if (parsed.isEmpty()) store.say("No notes found in that file") else preview = parsed
        }
    }
    val sample = remember { Note(title = "Your style, live", body = "This card updates instantly as you tweak the theme, accent and font below.", tags = listOf("preview"), color = "purple", pinned = true) }
    @Composable fun Seg(items: List<Triple<String, String, String>>, cur: String, on: (String) -> Unit) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(n.s1).border(1.dp, n.bd, RoundedCornerShape(16.dp)).padding(4.dp), Arrangement.spacedBy(4.dp)) {
            items.forEach { (k, i, l) -> Row(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(12.dp)).then(if (cur == k) Modifier.background(n.card) else Modifier).tap { on(k) }, Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { NIcon(i, 18.dp, tint = if (cur == k) n.tx else n.tx2); T(l, 13.sp, if (cur == k) n.tx else n.tx2, FontWeight.SemiBold) } }
        }
    }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(18.dp, 18.dp, 18.dp, 140.dp)) {
        item {
            T("PERSONALIZE", 12.sp, n.tx3, FontWeight.SemiBold); SerifT("Style"); Spacer(Modifier.height(14.dp))
            NoteCard(sample, "", emptyList(), store) {}
            SectionLabel("Theme"); Seg(listOf(Triple("dark", "moon", "Dark"), Triple("light", "sun", "Light"), Triple("auto", "auto", "Auto")), p.theme) { store.updatePrefs(p.copy(theme = it)) }
            SectionLabel("Accent color")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ACCENTS.forEach { c ->
                    val on = p.accent == c
                    Box(Modifier.size(38.dp).clip(RoundedCornerShape(14.dp)).background(Color(c.toInt())).then(if (on) Modifier.border(3.dp, n.tx, RoundedCornerShape(14.dp)) else Modifier).tap { store.updatePrefs(p.copy(accent = c)) }, Alignment.Center) { if (on) NIcon("check", 16.dp, tint = Color.White) }
                }
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(14.dp)).background(Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red))).then(if (p.accent !in ACCENTS) Modifier.border(3.dp, n.tx, RoundedCornerShape(14.dp)) else Modifier).tap { hueOpen = !hueOpen })
            }
            if (hueOpen) {
                var hue by remember { mutableFloatStateOf(0f) }
                Slider(hue, { hue = it; store.updatePrefs(p.copy(accent = 0xFF000000L or (Color.hsv(it, .6f, 1f).toArgbL() and 0xFFFFFFL))) }, valueRange = 0f..360f,
                    colors = SliderDefaults.colors(thumbColor = n.accent, activeTrackColor = n.accent))
            }
            SectionLabel("Font style")
            FONT_OPTS.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.spacedBy(10.dp)) {
                    row.forEach { f ->
                        val on = p.font == f.id
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(if (on) n.accent.copy(.1f) else n.s1).border(1.dp, if (on) n.accent else n.bd, RoundedCornerShape(16.dp)).tap { store.updatePrefs(p.copy(font = f.id)) }.padding(12.dp)) {
                            T("Aa Notes", 22.sp * f.scale, font = f.family); T("${f.name} · ${f.desc}", 11.sp, n.tx3, maxLines = 1)
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            SectionLabel("Layout"); Seg(listOf(Triple("grid", "grid", "Grid"), Triple("list", "list", "List")), p.layout) { store.updatePrefs(p.copy(layout = it)) }
            SectionLabel("App icon")
            APP_ICONS.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.spacedBy(12.dp)) {
                    row.forEach { (id, name, cols) ->
                        val on = p.icon == id
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).then(if (on) Modifier.background(n.accent.copy(.1f)).border(1.dp, n.accent, RoundedCornerShape(20.dp)) else Modifier).tap { store.updatePrefs(p.copy(icon = id)); applyLauncherIcon(ctx, id); store.say("Launcher icon changed — it may take a moment") }.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(58.dp).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(listOf(Color(cols.first), Color(cols.second)))), Alignment.Center) { AppGlyph(46.dp, dark = id == "paper") }
                            T(name, 12.sp, if (on) n.tx else n.tx2)
                        }
                    }
                }
            }
            SectionLabel("Ambience")
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                T("Aurora background glow"); Switch(p.aurora, { store.updatePrefs(p.copy(aurora = it)) }, colors = SwitchDefaults.colors(checkedTrackColor = n.accent))
            }
            SectionLabel("Home screen")
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(n.card).border(1.dp, n.bd, RoundedCornerShape(20.dp)).padding(horizontal = 14.dp)) {
                SheetRow("bell", "Add “Today” reminders widget") {
                    val m = android.appwidget.AppWidgetManager.getInstance(ctx)
                    if (m.isRequestPinAppWidgetSupported) m.requestPinAppWidget(ComponentName(ctx, com.chandra.notiq.widget.NotiqWidget::class.java), null, null)
                    else store.say("Long-press your home screen → Widgets → Notiq")
                }
                SheetRow("clock", "Exact alarms for on-time reminders", trailing = if (Reminders.canExact(ctx)) "On" else "Off") { if (Reminders.canExact(ctx)) store.say("Already allowed") else openExactAlarmSettings(ctx) }
            }
            SectionLabel("Your data")
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(n.card).border(1.dp, n.bd, RoundedCornerShape(20.dp)).padding(horizontal = 14.dp)) {
                SheetRow("download", "Export all notes (Markdown)") { exportAll(ctx, store) }
                SheetRow("upload", "Import notes (Markdown)") { picker.launch(arrayOf("text/markdown", "text/plain", "text/*", "application/octet-stream")) }
                SheetRow("restore", "Reset to demo data", danger = true) { store.resetDemo(); store.say("Demo data restored") }
            }
            preview?.let { list ->
                val fresh = list.filter { !MdImport.isDuplicate(it, store.notes) }
                Sheet({ preview = null }, tall = true) {
                    T("Import ${list.size} note${if (list.size == 1) "" else "s"}", 20.sp, weight = FontWeight.Bold)
                    T(if (fresh.size == list.size) "Review what will be added" else "${list.size - fresh.size} already in Notiq will be skipped", 13.sp, n.tx3, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
                    Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                        list.forEach { nt ->
                            val dup = nt !in fresh
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(n.card).border(1.dp, n.bd, RoundedCornerShape(16.dp)).padding(12.dp)) {
                                T(nt.title, 15.sp, if (dup) n.tx3 else n.tx, FontWeight.SemiBold, maxLines = 1)
                                val bits = buildList { if (nt.tags.isNotEmpty()) add(nt.tags.joinToString(" ") { "#$it" }); if (nt.tasks.isNotEmpty()) add("${nt.tasks.size} task${if (nt.tasks.size == 1) "" else "s"}"); if (nt.transcript.isNotBlank()) add("transcript"); if (dup) add("already exists — skipped") }
                                if (bits.isNotEmpty()) T(bits.joinToString(" · "), 12.sp, n.accent, modifier = Modifier.padding(top = 2.dp), maxLines = 1)
                                if (nt.text.isNotBlank()) T(nt.text.take(120), 12.sp, n.tx2, modifier = Modifier.padding(top = 4.dp), maxLines = 2)
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Btn("Cancel", big = true, modifier = Modifier.weight(1f)) { preview = null }
                        Btn(if (fresh.isEmpty()) "Nothing new" else "Import ${fresh.size}", primary = fresh.isNotEmpty(), big = true, modifier = Modifier.weight(2f)) {
                            if (fresh.isNotEmpty()) { store.importNotes(fresh); store.tab = "notes"; store.view = "imported"; store.say("Imported ${fresh.size} note${if (fresh.size == 1) "" else "s"}") }
                            preview = null
                        }
                    }
                }
            }
            T("Notiq · all data stays on this device", 12.sp, n.tx3, modifier = Modifier.fillMaxWidth().padding(top = 20.dp), weight = FontWeight.Normal)
        }
    }
}

private fun Color.toArgbL(): Long = this.toArgb().toLong() and 0xFFFFFFFFL

fun exportAll(ctx: Context, store: NotiqStore) {
    val dir = java.io.File(ctx.cacheDir, "share").apply { mkdirs() }
    val f = java.io.File(dir, "notiq-notes.md")
    f.writeText(store.notes.filter { !it.isTrashed }.joinToString("\n\n---\n\n") { store.exportMarkdown(it) })
    shareFile(ctx, f, "text/markdown")
}

fun shareFile(ctx: Context, f: java.io.File, mime: String) {
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Export"))
}
