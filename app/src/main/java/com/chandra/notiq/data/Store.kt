package com.chandra.notiq.data

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chandra.notiq.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class Toast(val msg: String, val action: String? = null, val onAction: (() -> Unit)? = null, val id: Long = System.nanoTime())

class NotiqStore(private val app: Application) : AndroidViewModel(app) {
    val notes = mutableStateListOf<Note>()
    val folders = mutableStateListOf<Folder>()
    val recents = mutableStateListOf<String>()
    var activity by mutableStateOf<Set<String>>(emptySet())
    var prefs by mutableStateOf(Prefs())

    // ---- navigation / ui state ----
    var tab by mutableStateOf("notes")
    var view by mutableStateOf<String?>(null)
    var query by mutableStateOf("")
    var cat by mutableStateOf("all")
    var tagFilter by mutableStateOf<String?>(null)
    var dateFilter by mutableStateOf("any")
    var searching by mutableStateOf(false)
    var openId by mutableStateOf<String?>(null)
    var saving by mutableStateOf(false)
    var toast by mutableStateOf<Toast?>(null)

    private val legacyFile = File(app.filesDir, "notiq.json")
    val attDir = File(app.filesDir, "att").apply { mkdirs() }
    fun attFile(id: String) = File(attDir, id)
    private val dao = NotiqDb.get(app).dao()

    private val dirty = HashSet<String>()
    private val gone = HashSet<String>()

    init {
        val loaded = runBlocking { loadFromDb() }
        if (!loaded) {
            // first run on Room: migrate the old JSON file if present, otherwise start with demo content
            val ok = legacyFile.exists() && runCatching { loadFrom(JSONObject(legacyFile.readText())); true }.getOrDefault(false)
            if (ok) legacyFile.renameTo(File(app.filesDir, "notiq.json.migrated")) else { notes.clear(); folders.clear(); seed() }
            notes.forEach { dirty += it.id }
            runBlocking { flush() }
        }
        val cutoff = now() - 30L * 86_400_000
        notes.filter { it.deleted in 1 until cutoff }.forEach { purge(it.id) }
        notes.forEach { n -> if (!n.isTrashed) n.tasks.forEach { t -> Reminders.schedule(app, n, t) } }
        WidgetUpdater.refresh(app)
    }

    // ---------------- persistence (Room) ----------------
    private suspend fun loadFromDb(): Boolean {
        if (dao.noteCount() == 0 && dao.meta().isEmpty()) return false
        dao.resetDaily(com.chandra.notiq.widget.DayWindow.of(0).start)
        notes.clear(); folders.clear(); recents.clear()
        notes.addAll(assembleNotes(dao.notes(), dao.tasks(), dao.atts()))
        folders.addAll(dao.folders().map { Folder(it.id, it.name, it.emoji) })
        dao.meta().associate { it.key to it.value }.let { m ->
            m["prefs"]?.let { runCatching { prefs = prefsFrom(JSONObject(it)) } }
            m["recents"]?.let { runCatching { JSONArray(it).let { a -> recents.addAll((0 until a.length()).map { i -> a.getString(i) }) } } }
            m["activity"]?.let { runCatching { JSONArray(it).let { a -> activity = (0 until a.length()).map { i -> a.getString(i) }.toSet() } } }
        }
        return true
    }

    /** Re-read from the database (e.g. after the widget completed a task while the app was in the background). */
    fun reload() { if (dirty.isEmpty() && gone.isEmpty() && saveJob?.isActive != true) runCatching { runBlocking { loadFromDb() } } }

    private var saveJob: Job? = null
    fun save() {
        saving = true
        saveJob?.cancel()
        saveJob = viewModelScope.launch { delay(350); flush() }
    }

    private suspend fun flush() {
        val ids = dirty.toList(); val del = gone.toList()
        val rows = notes.filter { it.id in ids }.map { it.toRows() }
        val fr = folders.mapIndexed { i, f -> FolderRow(f.id, f.name, f.emoji, i) }
        val meta = listOf(MetaRow("prefs", prefs.toJson().toString()), MetaRow("recents", JSONArray(recents.toList()).toString()), MetaRow("activity", JSONArray(activity.toList()).toString()))
        withContext(Dispatchers.IO) { dao.saveAll(rows, del, fr, meta) }
        dirty.removeAll(ids.toSet()); gone.removeAll(del.toSet())
        saving = false
        WidgetUpdater.refresh(app)
    }

    private fun loadFrom(o: JSONObject) {
        val a = o.getJSONArray("notes"); notes.addAll((0 until a.length()).map { noteFrom(a.getJSONObject(it)) })
        val f = o.getJSONArray("folders"); folders.addAll((0 until f.length()).map { f.getJSONObject(it).let { x -> Folder(x.getString("id"), x.getString("name"), x.getString("emoji")) } })
        o.optJSONArray("recents")?.let { r -> recents.addAll((0 until r.length()).map { r.getString(it) }) }
        o.optJSONArray("activity")?.let { r -> activity = (0 until r.length()).map { r.getString(it) }.toSet() }
        o.optJSONObject("prefs")?.let { prefs = prefsFrom(it) }
    }

    private fun seed() {
        val h = 3_600_000L; val d = 24 * h; val t = now()
        folders.addAll(listOf(Folder("f1", "Personal", "🌿"), Folder("f2", "Work", "💼"), Folder("f3", "Ideas", "💡")))
        notes.addAll(listOf(
            Note(title = "Welcome to Notiq ✨", pinned = true, fav = true, color = "purple", folder = "f1", tags = listOf("welcome"), created = t - d, updated = t - 2 * h,
                body = "## Your personal space\nCapture anything in seconds. Everything **auto-saves** as you type.\n- Tap + for notes, checklists, voice & scans\n- Type # then space for a heading, or - for a list\n- Open Style to make Notiq yours\n> Make it yours — accent, font, icon, theme."),
            Note(kind = "todo", title = "Launch week checklist", color = "blue", folder = "f2", tags = listOf("work", "launch"), created = t - 2 * d, updated = t - 5 * h,
                tasks = listOf(
                    Task(text = "Finalize release notes", due = dstr(0)), Task(text = "Ship onboarding polish", due = dstr(1)), Task(text = "Reply to beta feedback", due = dstr(-1)),
                    Task(text = "Record demo walkthrough", due = dstr(3)),
                    Task(text = "Design app icon variants", done = true, doneAt = t - 3 * h, due = dstr(0)), Task(text = "Set up crash reporting", done = true, doneAt = t - d - h))),
            Note(title = "Weekend trip ideas", color = "orange", folder = "f1", tags = listOf("travel"), created = t - 3 * d, updated = t - 6 * h,
                body = "- Coorg coffee estates ☕\n- Hampi sunrise ride\n- Gokarna beach camping\n\nBook stays by Wednesday — prices jump on weekends."),
            Note(kind = "voice", title = "Voice memo · Product idea", color = "pink", folder = "f3", tags = listOf("idea"), created = t - 4 * h, updated = t - 4 * h,
                transcript = "Idea: what if Notiq could turn a voice memo into a clean summary and a list of follow up tasks automatically. Record while walking, review later at my desk."),
            Note(title = "Reading list", pinned = true, color = "green", folder = "f3", tags = listOf("reading"), created = t - 5 * d, updated = t - d,
                body = "1. Atomic Habits\n2. The Design of Everyday Things\n3. Deep Work"),
            Note(title = "Meeting notes — design sync", folder = "f2", tags = listOf("work"), created = t - 6 * d, updated = t - 2 * d,
                body = "### Decisions\nGo with the minimal card layout. Soft glass surfaces, one accent color. Revisit dark theme contrast next week."),
            Note(title = "Old grocery list", deleted = t - d, body = "Milk, eggs, coffee", created = t - 8 * d, updated = t - d),
        ))
        activity = (0..3).map { dstr(-it) }.toSet()
        recents.addAll(listOf("launch", "#travel"))
        save()
    }

    // ---------------- notes ----------------
    fun get(id: String?) = notes.firstOrNull { it.id == id }
    fun edit(id: String, f: (Note) -> Note) {
        val i = notes.indexOfFirst { it.id == id }; if (i < 0) return
        notes[i] = f(notes[i]).copy(updated = now()); dirty += id
        activity = activity + dstr(0); save()
    }
    fun create(kind: String = "note", init: (Note) -> Note = { it }): Note {
        val n = init(Note(kind = kind)); notes.add(0, n); dirty += n.id; activity = activity + dstr(0); save(); return n
    }
    fun trash(id: String) {
        val n = get(id) ?: return
        edit(id) { it.copy(deleted = now(), pinned = false) }
        n.tasks.forEach { Reminders.cancel(app, it) }
        say("Moved to Recently deleted", "Undo") { restore(id) }
    }
    fun restore(id: String) { edit(id) { it.copy(deleted = 0) }; get(id)?.let { n -> n.tasks.forEach { Reminders.schedule(app, n, it) } } }
    fun purge(id: String) { get(id)?.atts?.forEach { attFile(it.id).delete() }; notes.removeAll { it.id == id }; dirty -= id; gone += id; save() }
    fun emptyTrash() { notes.filter { it.isTrashed }.forEach { purge(it.id) } }
    fun duplicate(id: String) {
        val n = get(id) ?: return
        val atts = n.atts.map { a -> a.copy(id = uid()).also { na -> runCatching { attFile(a.id).copyTo(attFile(na.id)) } } }
        val dup = n.copy(id = uid(), title = (n.title.ifBlank { "Untitled" }) + " (copy)", pinned = false, created = now(), updated = now(), tasks = n.tasks.map { it.copy(id = uid()) }, atts = atts)
        notes.add(0, dup); dirty += dup.id; save(); say("Duplicated")
    }
    fun say(msg: String, action: String? = null, f: (() -> Unit)? = null) { toast = Toast(msg, action, f) }

    // ---------------- tasks ----------------
    fun addTask(noteId: String, raw: String) {
        val (text, due) = parseDue(raw.trim()); if (text.isBlank()) return
        edit(noteId) { it.copy(tasks = it.tasks + Task(text = text, due = due)) }
    }
    fun toggleTask(noteId: String, taskId: String) {
        edit(noteId) { n -> n.copy(tasks = n.tasks.map { if (it.id == taskId) it.copy(done = !it.done, doneAt = if (!it.done) now() else 0) else it }) }
        val n = get(noteId) ?: return
        n.tasks.firstOrNull { it.id == taskId }?.let { if (it.done && it.until.isBlank()) Reminders.cancel(app, it) }
    }
    fun updateTask(noteId: String, taskId: String, f: (Task) -> Task) {
        edit(noteId) { n -> n.copy(tasks = n.tasks.map { if (it.id == taskId) f(it) else it }) }
        val n = get(noteId) ?: return
        n.tasks.firstOrNull { it.id == taskId }?.let { Reminders.cancel(app, it); Reminders.schedule(app, n, it) }
    }
    fun deleteTask(noteId: String, taskId: String) {
        get(noteId)?.tasks?.firstOrNull { it.id == taskId }?.let { Reminders.cancel(app, it) }
        edit(noteId) { n -> n.copy(tasks = n.tasks.filter { it.id != taskId }) }
    }
    fun parseDue(text: String): Pair<String, String> {
        val m = Regex("\\b(today|tomorrow|mon|tue|wed|thu|fri|sat|sun)[a-z]*\\s*$", RegexOption.IGNORE_CASE).find(text) ?: return text to ""
        val w = m.groupValues[1].lowercase()
        val off = when (w) {
            "today" -> 0; "tomorrow" -> 1
            else -> {
                val idx = listOf("sun", "mon", "tue", "wed", "thu", "fri", "sat").indexOf(w)
                val today = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK) - 1
                ((idx - today + 7) % 7).let { if (it == 0) 7 else it }
            }
        }
        return (text.substring(0, m.range.first).trim().ifBlank { text }) to dstr(off)
    }

    class TodayStats(val done: Int, val total: Int, val pct: Int, val open: Int)
    fun todayStats(): TodayStats {
        val ts = notes.filter { !it.isTrashed }.flatMap { it.tasks }
        val t0 = dstr(0)
        val dt = ts.count { it.done && it.doneAt > 0 && dstr(0, it.doneAt) == t0 }
        val due = ts.count { !it.done && it.due.isNotEmpty() && it.due <= t0 }
        val tot = dt + due
        val pct = if (tot > 0) dt * 100 / tot else if (ts.isNotEmpty() && ts.all { it.done }) 100 else 0
        return TodayStats(dt, tot, pct, ts.count { !it.done })
    }
    fun streak(): Int { var o = if (dstr(0) in activity) 0 else -1; var c = 0; while (dstr(o) in activity) { c++; o-- }; return c }

    // ---------------- attachments ----------------
    suspend fun importUri(noteId: String, uri: Uri) = withContext(Dispatchers.IO) {
        val cr = app.contentResolver
        val mime = cr.getType(uri) ?: ""
        var name = "File"; var size = 0L
        cr.query(uri, null, null, null, null)?.use { c -> if (c.moveToFirst()) { c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) }; c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 }?.let { size = c.getLong(it) } } }
        val id = uid()
        cr.openInputStream(uri)?.use { i -> attFile(id).outputStream().use { o -> i.copyTo(o) } }
        val kind = when { mime.startsWith("image/") -> "image"; mime == "application/pdf" -> "pdf"; mime.startsWith("audio/") -> "audio"; else -> "file" }
        val att = Att(id, kind, name, attFile(id).length())
        withContext(Dispatchers.Main) { edit(noteId) { it.copy(atts = it.atts + att) } }
        att
    }
    fun removeAtt(noteId: String, attId: String) { attFile(attId).delete(); edit(noteId) { n -> n.copy(atts = n.atts.filter { it.id != attId }) } }
    fun setOcr(noteId: String, attId: String, text: String) = edit(noteId) { n -> n.copy(atts = n.atts.map { if (it.id == attId) it.copy(ocr = text) else it }) }

    // ---------------- folders / tags / prefs ----------------
    fun addFolder(name: String, emoji: String = listOf("📁", "🎯", "📚", "🎨", "🏡", "✈️", "🍳")[folders.size % 7]): Folder { val f = Folder(uid(), name, emoji); folders.add(f); save(); return f }
    fun allTags(): List<Pair<String, Int>> = notes.filter { !it.isTrashed }.flatMap { it.tags }.groupingBy { it }.eachCount().toList().sortedByDescending { it.second }
    fun updatePrefs(p: Prefs) { prefs = p; save() }
    fun addRecent(q: String) { if (q.isBlank()) return; recents.remove(q); recents.add(0, q); while (recents.size > 6) recents.removeAt(recents.size - 1); save() }
    fun resetDemo() { gone += notes.map { it.id }; dirty.clear(); notes.clear(); folders.clear(); recents.clear(); attDir.listFiles()?.forEach { it.delete() }; seed(); notes.forEach { dirty += it.id } }

    /** Notes brought in by the last Markdown import (shown as a collection until the user leaves it). */
    val importedIds = mutableStateListOf<String>()
    fun importNotes(list: List<Note>) {
        importedIds.clear()
        list.forEach { n ->
            val fresh = n.copy(id = uid(), tasks = n.tasks.map { it.copy(id = uid()) }, created = now(), updated = now())
            notes.add(0, fresh); dirty += fresh.id; importedIds += fresh.id
            fresh.tasks.forEach { Reminders.schedule(app, fresh, it) }
        }
        activity = activity + dstr(0); save()
    }

    fun exportMarkdown(n: Note): String = buildString {
        append("# ").append(n.title.ifBlank { "Untitled" }).append("\n\n")
        if (n.tags.isNotEmpty()) append(n.tags.joinToString(" ") { "#$it" }).append("\n\n")
        append(n.body.trim()).append("\n")
        if (n.tasks.isNotEmpty()) { append("\n## Tasks\n"); n.tasks.forEach { append("- [${if (it.done) "x" else " "}] ${it.text}${if (it.due.isNotEmpty()) " (due ${it.due})" else ""}${if (it.remind > 0) " (remind ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(it.remind))})" else ""}${if (it.until.isNotEmpty()) " (until ${it.until})" else ""}\n") } }
        if (n.transcript.isNotBlank()) append("\n## Transcript\n").append(n.transcript).append("\n")
    }

    // ---------------- querying ----------------
    fun query(): List<Note> {
        val v = view
        var l = if (v == "trash") notes.filter { it.isTrashed } else if (v == "imported") notes.filter { it.id in importedIds && !it.isTrashed } else notes.filter { !it.isTrashed }.let { all ->
            when {
                v == "pinned" -> all.filter { it.pinned }; v == "fav" -> all.filter { it.fav }
                v == "voice" -> all.filter { it.hasVoice }; v == "scan" -> all.filter { it.hasScan }
                v != null && v.startsWith("folder:") -> all.filter { it.folder == v.removePrefix("folder:") }
                v != null && v.startsWith("tag:") -> all.filter { v.removePrefix("tag:") in it.tags }
                else -> all
            }
        }
        l = when (cat) { "text" -> l.filter { it.text.isNotBlank() }; "tasks" -> l.filter { it.hasTasks }; "voice" -> l.filter { it.hasVoice }; "scan" -> l.filter { it.hasScan }; else -> l }
        tagFilter?.let { t -> l = l.filter { t in it.tags } }
        if (dateFilter != "any") {
            val lim = if (dateFilter == "today") java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0) }.timeInMillis else now() - dateFilter.toLong() * 86_400_000
            l = l.filter { it.updated >= lim }
        }
        val terms = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (terms.isNotEmpty()) l = l.filter { n ->
            val blob = (listOf(n.title, n.text, n.transcript) + n.tags.map { "#$it" } + n.tasks.map { it.text } + n.atts.map { it.name + " " + it.ocr } + listOf(folders.firstOrNull { f -> f.id == n.folder }?.name ?: "")).joinToString(" ").lowercase()
            terms.all { t -> if (t.startsWith("#")) n.tags.any { it.lowercase().startsWith(t.drop(1)) } else blob.contains(t) }
        }
        return when (prefs.sort) { "title" -> l.sortedBy { it.title.ifBlank { "~" }.lowercase() }; "created" -> l.sortedByDescending { it.created }; else -> l.sortedByDescending { it.updated } }
    }
}
