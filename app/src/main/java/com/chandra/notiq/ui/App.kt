package com.chandra.notiq.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import com.chandra.notiq.data.*
import com.chandra.notiq.ui.theme.*
import kotlinx.coroutines.delay

private sealed interface Overlay {
    data class Voice(val noteId: String?) : Overlay
    data class Scan(val noteId: String?) : Overlay
    data object Templates : Overlay
}

@Composable
fun NotiqApp(store: NotiqStore, intentNoteId: String?) {
    val n = N
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    var dial by remember { mutableStateOf(false) }
    var lastOpen by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(intentNoteId) { if (intentNoteId != null && store.get(intentNoteId) != null) store.openId = intentNoteId }
    if (store.openId != null) lastOpen = store.openId

    fun closeEditor() {
        val id = store.openId ?: return
        store.get(id)?.let { nn -> if (!nn.isTrashed && nn.title.isBlank() && nn.body.isBlank() && nn.tasks.isEmpty() && nn.atts.isEmpty() && nn.transcript.isBlank()) store.purge(id) }
        store.openId = null
    }
    val ctl = remember { Ctl(voice = { overlay = Overlay.Voice(it) }, scan = { overlay = Overlay.Scan(it) }, open = { store.openId = it }) }

    Box(Modifier.fillMaxSize().background(n.bg)) {
        if (store.prefs.aurora) Aurora()
        when (store.tab) {
            "notes" -> NotesScreen(store, ctl)
            "tasks" -> TasksScreen(store, ctl)
            "browse" -> BrowseScreen(store)
            else -> StyleScreen(store)
        }
        AnimatedVisibility(dial, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(.55f)).tap { dial = false }) {
                Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 112.dp).width(230.dp), Arrangement.spacedBy(10.dp)) {
                    @Composable fun Opt(icon: String, label: String, f: () -> Unit) = Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(n.sheet).border(1.dp, n.bd, RoundedCornerShape(18.dp)).tap { dial = false; f() }.padding(horizontal = 16.dp, vertical = 13.dp),
                        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                    ) { NIcon(icon, tint = n.accent); T(label, weight = FontWeight.SemiBold) }
                    Opt("note", "Note") { store.openId = store.create("note").id }
                    Opt("checksq", "Checklist") { store.openId = store.create("todo").id }
                    Opt("mic", "Voice note") { overlay = Overlay.Voice(null) }
                    Opt("scan", "Scan & capture") { overlay = Overlay.Scan(null) }
                    Opt("layers", "From template") { overlay = Overlay.Templates }
                }
            }
            BackHandler { dial = false }
        }

        TabBar(store, dial) { dial = !dial }

        AnimatedVisibility(store.openId != null, enter = slideInVertically(tween(380)) { it }, exit = slideOutVertically(tween(300)) { it }) {
            lastOpen?.let { EditorScreen(store, it, ctl) { closeEditor() } }
        }

        when (val o = overlay) {
            is Overlay.Voice -> RecorderSheet(store, o.noteId, { overlay = null }) { store.openId = it }
            is Overlay.Scan -> ScanSheet(store, o.noteId, { overlay = null }) { store.openId = it }
            Overlay.Templates -> Sheet({ overlay = null }) {
                T("Start from a template", 18.sp, weight = FontWeight.Bold)
                TEMPLATES.forEach { t -> SheetRow(null, "${t.emoji}  ${t.name}") { overlay = null; store.openId = t.make(store).id } }
            }
            null -> {}
        }
        ToastHost(store)
    }
}

@Composable
private fun TabBar(store: NotiqStore, dialOpen: Boolean, onPlus: () -> Unit) {
    val n = N
    Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
        Box(Modifier.navigationBarsPadding().padding(start = 14.dp, end = 14.dp, bottom = 14.dp).fillMaxWidth().height(90.dp)) {
            // the bar itself is clipped; the raised + button lives outside the clip so it is never cut off
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(66.dp).shadow(14.dp, RoundedCornerShape(26.dp), ambientColor = Color.Black, spotColor = Color.Black)
                    .clip(RoundedCornerShape(26.dp)).background(n.glass.compositeOver(n.card)).border(1.dp, n.bd, RoundedCornerShape(26.dp)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                @Composable fun Tab(id: String, icon: String, label: String) {
                    val on = store.tab == id && store.view == null
                    Column(Modifier.weight(1f).fillMaxHeight().tap { store.tab = id; store.view = null; store.query = ""; store.searching = false; store.cat = "all"; store.tagFilter = null; store.dateFilter = "any" }, Arrangement.Center, Alignment.CenterHorizontally) {
                        NIcon(icon, tint = if (on) n.accent else n.tx3); T(label, 10.5.sp, if (on) n.accent else n.tx3, FontWeight.Medium)
                    }
                }
                Tab("notes", "home", "Notes"); Tab("tasks", "checksq", "Tasks")
                Spacer(Modifier.width(78.dp))
                Tab("browse", "folder", "Browse"); Tab("style", "palette", "Style")
            }
            Box(Modifier.align(Alignment.TopCenter).offset(y = 2.dp).size(58.dp).shadow(14.dp, RoundedCornerShape(21.dp), ambientColor = n.accent, spotColor = n.accent).clip(RoundedCornerShape(21.dp)).background(n.grad).tap(onPlus), Alignment.Center) {
                NIcon("plus", 28.dp, tint = Color.White, modifier = Modifier.rotate(if (dialOpen) 45f else 0f))
            }
        }
    }
}

@Composable
private fun ToastHost(store: NotiqStore) {
    val n = N
    val t = store.toast
    LaunchedEffect(t?.id) { if (t != null) { delay(if (t.action != null) 5200 else 2600); if (store.toast?.id == t.id) store.toast = null } }
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(14.dp), Alignment.TopCenter) {
        AnimatedVisibility(t != null, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
            val s = remember(t?.id) { t }
            if (s != null) Row(Modifier.fillMaxWidth().shadow(16.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(n.sheet).border(1.dp, n.bd, RoundedCornerShape(16.dp)).padding(14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                T(s.msg, 14.sp, modifier = Modifier.weight(1f))
                if (s.action != null) T(s.action, 14.sp, n.accent, FontWeight.SemiBold, Modifier.tap { s.onAction?.invoke(); store.toast = null })
            }
        }
    }
}

class Template(val emoji: String, val name: String, val make: (NotiqStore) -> Note)

val TEMPLATES = listOf(
    Template("📝", "Meeting notes") { s -> s.create("note") { it.copy(title = "Meeting · ${java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault()).format(java.util.Date())}", tags = listOf("meeting"), body = "### Attendees\n\n### Agenda\n- \n\n### Decisions\n") } },
    Template("🌅", "Daily journal") { s -> s.create("note") { it.copy(title = java.text.SimpleDateFormat("EEEE, MMMM d", java.util.Locale.getDefault()).format(java.util.Date()), tags = listOf("journal"), color = "orange", body = "### Today I’m grateful for\n\n### What happened\n\n### Tomorrow\n") } },
    Template("🛒", "Shopping list") { s -> s.create("todo") { it.copy(title = "Shopping list", color = "green", tasks = listOf("Fruits", "Vegetables", "Milk", "Coffee").map { t -> Task(text = t) }) } },
    Template("🚀", "Project plan") { s -> s.create("todo") { it.copy(title = "Project plan", color = "blue", tags = listOf("project"), body = "### Goal\n", tasks = listOf("Define scope", "Break into milestones", "Assign owners", "Set first review").mapIndexed { i, t -> Task(text = t, due = dstr(i * 2)) }) } },
)
