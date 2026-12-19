package com.chandra.notiq.data

import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Reads Markdown in the same shape Notiq exports: notes separated by `---`, each with `# Title`, an optional `#tag #tag` line,
 * the body, then optional `## Tasks` (`- [ ] text (due …)(remind …)(until …)`) and `## Transcript` sections.
 * Plain Markdown files (no title, no sections) import as a single note too.
 */
object MdImport {
    private val sep = Regex("(?m)^[ \\t]*---[ \\t]*$")
    private val tagLine = Regex("^(#[\\p{L}\\p{N}_-]+)(\\s+#[\\p{L}\\p{N}_-]+)*$")
    private val taskLine = Regex("^\\s*[-*] \\[( |x|X)] (.*)$")
    private val meta = Regex("\\((due|remind|until) ([^)]*)\\)\\s*$")
    private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

    fun parse(text: String): List<Note> = text.replace("\r\n", "\n").split(sep).map { it.trim('\n') }.filter { it.isNotBlank() }.mapNotNull { parseOne(it) }

    private fun parseOne(chunk: String): Note? {
        val lines = chunk.lines()
        var i = 0
        while (i < lines.size && lines[i].isBlank()) i++
        var title = ""
        if (i < lines.size && lines[i].startsWith("# ")) { title = lines[i].removePrefix("# ").trim(); i++ }
        var tags = emptyList<String>()
        var j = i
        while (j < lines.size && lines[j].isBlank()) j++
        if (j < lines.size && tagLine.matches(lines[j].trim())) { tags = lines[j].trim().split(Regex("\\s+")).map { it.removePrefix("#") }; i = j + 1 }
        val body = StringBuilder(); val tasks = mutableListOf<Task>(); val transcript = StringBuilder()
        var section = "body"
        for (k in i until lines.size) {
            val l = lines[k]
            when {
                l.trim() == "## Tasks" -> section = "tasks"
                l.trim() == "## Transcript" -> section = "transcript"
                section == "tasks" -> taskLine.find(l)?.let { m -> tasks += task(m.groupValues[2], m.groupValues[1] != " ") }
                section == "transcript" -> transcript.append(l).append('\n')
                else -> body.append(l).append('\n')
            }
        }
        var b = body.toString().trim('\n')
        if (title.isBlank()) {
            // no heading: use the first line as the title
            val first = b.lines().firstOrNull { it.isNotBlank() } ?: return if (tasks.isEmpty()) null else Note(title = "Imported tasks", kind = "todo", tasks = tasks)
            title = first.trimStart('#', ' ', '-', '*').take(60); b = b.lines().dropWhile { it.isBlank() }.drop(1).joinToString("\n").trim('\n')
        }
        val tr = transcript.toString().trim()
        val kind = when { tr.isNotEmpty() -> "voice"; tasks.isNotEmpty() && b.isBlank() -> "todo"; else -> "note" }
        return Note(kind = kind, title = title.ifBlank { "Untitled" }, body = b, tags = tags, tasks = tasks, transcript = tr)
    }

    private fun task(raw: String, done: Boolean): Task {
        var text = raw.trim(); var due = ""; var remind = 0L; var until = ""
        while (true) {
            val m = meta.find(text) ?: break
            val v = m.groupValues[2].trim()
            when (m.groupValues[1]) { "due" -> due = v; "until" -> until = v; else -> remind = runCatching { stamp.parse(v)!!.time }.getOrDefault(0L) }
            text = text.substring(0, m.range.first).trim()
        }
        return Task(text = text, done = done, due = due, remind = remind, until = until, doneAt = if (done) now() else 0L)
    }

    /** Same title and body as a live note already in the app. */
    fun isDuplicate(n: Note, existing: List<Note>) = existing.any { !it.isTrashed && it.title.trim() == n.title.trim() && it.body.trim() == n.body.trim() }
}
